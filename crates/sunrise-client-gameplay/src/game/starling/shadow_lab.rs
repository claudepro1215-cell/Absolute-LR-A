//! Absolute LR: the shadow test on the Diagnostics page. In the player's own world, with their
//! own pack and settings, it holds the camera at the player's shadow, at the same ground without
//! it, at the horizon and in a steady turn, and draws each with each way of keeping the pack's
//! shadow map (`ShadowMode`), interleaved so heat weighs on all of them alike. The frame times
//! and the CPU's and the GPU's own go to `performance/shadow-lab.json`, which the diagnostic ZIP
//! takes, and the figures onto the page.
//!
//! The scenes that answer the question are the first two: the same number of pixels of the same
//! ground, one with the player's shadow in it.
use super::Screen;
use super::perf_lab::folder;
use serde_json::{Value, json};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use sunrise_client::gfx::{ShadowMode, set_shadow_mode, shadow_mode};
use sunrise_client::{lang, text::Text};
use sunrise_gameplay_common::game::end_common::EndGameExt as _;

const FILE: &str = "shadow-lab.json";
/// Each step: the camera settles, then the frames count.
const SETTLE: Duration = Duration::from_millis(1000);
const MEASURE: Duration = Duration::from_millis(4000);
const ROUNDS: usize = 2;
/// The modes compared: Starling's on a phone, the new one, and all of it every frame.
const MODES: [ShadowMode; 3] = [ShadowMode::Half, ShadowMode::Apart, ShadowMode::Every];
/// How fast the turning scene turns, in degrees a second.
const TURN: f32 = 90.0;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Scene {
    Shadow,
    Ground,
    Horizon,
    Turning,
}

const SCENES: [Scene; 4] = [Scene::Shadow, Scene::Ground, Scene::Horizon, Scene::Turning];

impl Scene {
    fn name(self) -> &'static str {
        match self {
            Scene::Shadow => "shadow",
            Scene::Ground => "ground",
            Scene::Horizon => "horizon",
            Scene::Turning => "turning",
        }
    }

    /// The camera `t` seconds in, the player's shadow lying toward `away`.
    fn look(self, away: f32, t: f32) -> [f32; 2] {
        match self {
            Scene::Shadow => [away, 55.0],
            Scene::Ground => [away + 180.0, 55.0],
            Scene::Horizon => [away + 180.0, 5.0],
            Scene::Turning => [away + TURN * t, 30.0],
        }
    }
}

/// One stretch of frames: a scene drawn one way; `passes`: the GPU timer splits the frame into
/// passes, which costs some, so those frames are only for the passes.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
struct Step {
    mode: usize,
    scene: usize,
    passes: bool,
}

/// Every scene in every mode, forth and back, then each mode's passes at the player's shadow.
fn steps() -> Vec<Step> {
    let mut steps = Vec::new();
    for round in 0..ROUNDS {
        for scene in 0..SCENES.len() {
            for k in 0..MODES.len() {
                steps.push(Step {
                    mode: if round % 2 == 0 {
                        k
                    } else {
                        MODES.len() - 1 - k
                    },
                    scene,
                    passes: false,
                });
            }
        }
    }
    steps.extend((0..MODES.len()).map(|mode| Step {
        mode,
        scene: 0,
        passes: true,
    }));
    steps
}

/// A frame: its whole time, the CPU's and the GPU's, in milliseconds.
type Sample = (f32, f32, Option<f32>);

/// What a mode's frames in a scene come to.
fn figures(frames: &[Sample]) -> Value {
    if frames.len() < 2 {
        return Value::Null;
    }
    let round = |v: f32| (f64::from(v) * 100.0).round() / 100.0;
    let mean = |v: &[f32]| v.iter().sum::<f32>() / v.len().max(1) as f32;
    let sorted = |mut v: Vec<f32>| {
        v.sort_by(f32::total_cmp);
        v
    };
    let at = |v: &[f32], share: f32| v[((v.len() as f32 * share) as usize).min(v.len() - 1)];
    // How far each frame is from the one before: what an uneven rhythm looks like.
    let swing = |v: &[f32]| {
        v.windows(2).map(|w| (w[1] - w[0]).abs()).sum::<f32>() / (v.len() - 1).max(1) as f32
    };
    let times: Vec<f32> = frames.iter().map(|f| f.0).collect();
    let gpu: Vec<f32> = frames.iter().filter_map(|f| f.2).collect();
    let cpu: Vec<f32> = frames.iter().map(|f| f.1).collect();
    let ordered = sorted(times.clone());
    let low = |share: f32| {
        let n = ((ordered.len() as f32 * share) as usize).max(1);
        1000.0 / mean(&ordered[ordered.len() - n..])
    };
    let mut out = json!({
        "frames": times.len(),
        "fps": round(1000.0 / mean(&times)),
        "low_1pct_fps": round(low(0.01)),
        "low_01pct_fps": round(low(0.001)),
        "frame_ms": round(mean(&times)),
        "frame_ms_p50": round(at(&ordered, 0.5)),
        "frame_ms_p90": round(at(&ordered, 0.9)),
        "frame_ms_p99": round(at(&ordered, 0.99)),
        "frame_ms_max": round(ordered[ordered.len() - 1]),
        "frame_ms_swing": round(swing(&times)),
        "cpu_ms": round(mean(&cpu)),
        "cpu_ms_p99": round(at(&sorted(cpu.clone()), 0.99)),
    });
    if gpu.len() > 1 {
        let ordered = sorted(gpu.clone());
        out["gpu_ms"] = json!(round(mean(&gpu)));
        out["gpu_ms_p50"] = json!(round(at(&ordered, 0.5)));
        out["gpu_ms_p90"] = json!(round(at(&ordered, 0.9)));
        out["gpu_ms_swing"] = json!(round(swing(&gpu)));
    }
    out
}

struct Run {
    steps: Vec<Step>,
    at: usize,
    since: Instant,
    /// The yaw the player's shadow lies toward.
    away: f32,
    /// Each mode's frames in each scene.
    frames: Vec<Sample>,
    kept: Vec<Vec<Vec<Sample>>>,
    passes: Vec<Value>,
    /// The mode and the camera to give back.
    before: ShadowMode,
    look: [f32; 2],
    started: Value,
    told: Option<Instant>,
}

#[derive(Default)]
pub(super) struct ShadowLab {
    run: Option<Run>,
    /// The last test's figures, as the page shows them.
    lines: Vec<String>,
}

impl ShadowLab {
    pub(super) fn running(&self) -> bool {
        self.run.is_some()
    }

    pub(super) fn lines(&self) -> &[String] {
        &self.lines
    }

    pub(super) fn button(&self) -> String {
        match &self.run {
            Some(run) => lang::tr("starling.shadow.stop", &[&(run.at + 1), &run.steps.len()]),
            None => {
                let each = (SETTLE + MEASURE).as_secs_f64();
                let seconds = (steps().len() as f64 * each).round() as u32;
                lang::tr(
                    "starling.shadow.start",
                    &[&format!("{}:{:02}", seconds / 60, seconds % 60)],
                )
            }
        }
    }
}

impl crate::game::ClientGame<'_> {
    /// What the test needs: a world on screen and a pack that draws shadows.
    fn shadow_lab_blocked(&self) -> Option<&'static str> {
        if self.player.is_none() || self.client.title.0.is_some() {
            return Some("starling.shadow.needs_world");
        }
        let shadows = (self.client.renderer.0.as_ref())
            .is_some_and(|r| r.shader_pack_shadow_modes().is_some());
        (!shadows).then_some("starling.shadow.needs_pack")
    }

    /// The page's button: starts the test, or stops the one under way.
    pub(in crate::game) fn shadow_lab_button(&mut self) {
        if self.client.perf_lab.shadows.run.is_some() {
            self.shadow_lab_stop("stopped by the player");
            return;
        }
        if let Some(key) = self.shadow_lab_blocked() {
            self.client.perf_lab.shadows.lines = vec![lang::get(key)];
            return;
        }
        // The light's side: the sun's by day, the moon's by night. It rises over +X, so the
        // shadow lies toward -X (yaw 90) until noon and toward +X after.
        let angle = self
            .dim_environment()
            .sample(&sunrise_level::environment::Sample {
                day_time: self.common.world.day_time,
                ..Default::default()
            })
            .sun_angle
            .rem_euclid(360.0);
        let day = !(90.0..270.0).contains(&angle);
        let rising = (angle > 180.0) == day;
        let system = self.system_sample();
        self.client.perf_lab.shadows.lines.clear();
        self.client.perf_lab.shadows.run = Some(Run {
            steps: steps(),
            at: 0,
            since: Instant::now(),
            away: if rising { 90.0 } else { -90.0 },
            frames: Vec::with_capacity(2048),
            kept: vec![vec![Vec::new(); SCENES.len()]; MODES.len()],
            passes: vec![Value::Null; MODES.len()],
            before: shadow_mode(),
            look: [self.common.yaw, self.common.pitch],
            started: json!({"battery_c": system.battery_celsius, "gpu_c": system.gpu_celsius,
                "cpu_c": system.cpu_celsius, "thermal": system.thermal_status}),
            told: None,
        });
        log::info!("Absolute LR: shadow test started");
        self.shadow_lab_close_menus();
    }

    /// Back to the world, where the test runs: the options, then the pause menu behind them.
    fn shadow_lab_close_menus(&mut self) {
        for _ in 0..6 {
            if self.client.screen == Screen::Playing || !self.close_screen() {
                break;
            }
        }
    }

    fn shadow_lab_restore(&mut self, run: &Run) {
        set_shadow_mode(run.before);
        self.client.gpu_passes = false;
        self.common.yaw = run.look[0];
        self.common.pitch = run.look[1];
    }

    fn shadow_lab_stop(&mut self, why: &str) {
        if let Some(run) = self.client.perf_lab.shadows.run.take() {
            self.shadow_lab_restore(&run);
            log::info!("Absolute LR: shadow test stopped: {why}");
            self.client.perf_lab.shadows.lines = vec![lang::get("starling.shadow.stopped")];
            let line = Text::literal(lang::get("starling.shadow.stopped"));
            self.client.titles.set_overlay(line, false);
        }
    }

    /// Each frame, after it was drawn (`sample`: its time, CPU and GPU ms) or not.
    pub(super) fn shadow_lab_frame(&mut self, sample: Option<Sample>) {
        if self.client.perf_lab.shadows.run.is_none() {
            return;
        }
        // The camera is held and the fingers ignored: no idle frame cap (as Calibrate...).
        self.client.last_input = Instant::now();
        if self.player.is_none()
            || self.pause
            || !self.client.focused
            || self.client.screen != Screen::Playing
        {
            // The options are still closing in the first frames.
            let opening = (self.client.perf_lab.shadows.run.as_ref())
                .is_some_and(|run| run.at == 0 && run.since.elapsed() < SETTLE);
            if !opening {
                self.shadow_lab_stop("a menu, a pause or the game left");
            }
            return;
        }
        let run = self.client.perf_lab.shadows.run.as_mut().expect("checked");
        let step = run.steps[run.at];
        let t = run.since.elapsed();
        if t >= SETTLE
            && let Some(sample) = sample
        {
            run.frames.push(sample);
        }
        if t >= SETTLE + MEASURE {
            if step.passes {
                run.passes[step.mode] = (self.client.renderer.0.as_ref())
                    .map_or(Value::Null, |r| r.diagnostic_pass_times());
                run.frames.clear();
            } else {
                run.kept[step.mode][step.scene].append(&mut run.frames);
            }
            run.at += 1;
            run.since = Instant::now();
        }
        let Some(&step) = run.steps.get(run.at) else {
            self.shadow_lab_finish();
            return;
        };
        set_shadow_mode(MODES[step.mode]);
        self.client.gpu_passes = step.passes;
        let [yaw, pitch] = SCENES[step.scene].look(run.away, run.since.elapsed().as_secs_f32());
        self.common.yaw = yaw;
        self.common.pitch = pitch;
        if run
            .told
            .is_none_or(|t| t.elapsed() >= Duration::from_secs(1))
        {
            run.told = Some(Instant::now());
            let each = SETTLE + MEASURE;
            let left = each * (run.steps.len() - run.at) as u32 - run.since.elapsed().min(each);
            let left = left.as_secs();
            let line = lang::tr(
                "starling.shadow.running",
                &[
                    &(run.at + 1),
                    &run.steps.len(),
                    &format!("{}:{:02}", left / 60, left % 60),
                ],
            );
            self.client.titles.set_overlay(Text::literal(line), false);
        }
    }

    fn shadow_lab_finish(&mut self) {
        let Some(run) = self.client.perf_lab.shadows.run.take() else {
            return;
        };
        self.shadow_lab_restore(&run);
        let results: Vec<Vec<Value>> = (run.kept.iter())
            .map(|scenes| scenes.iter().map(|f| figures(f)).collect())
            .collect();
        let system = self.system_sample();
        let modes = MODES.iter().enumerate().map(|(m, mode)| {
            let scenes: serde_json::Map<_, _> = (SCENES.iter())
                .zip(&results[m])
                .map(|(s, r)| (s.name().to_owned(), r.clone()))
                .collect();
            json!({"mode": mode.name(), "scenes": scenes, "gpu_passes": run.passes[m]})
        });
        let report = json!({
            "written": SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_secs()),
            "note": "half: the whole shadow map every second frame (Starling's on a phone). \
                apart: terrain in parts into a map of its own, what moves every frame. every: \
                the whole map every frame. shadow and ground: the same view of the ground with \
                and without the player's shadow.",
            "setup": self.perf_lab_setup(),
            "device": self.perf_lab_device(),
            "shadows": self.client.renderer.0.as_ref().and_then(|r| r.shader_pack_shadow_modes()),
            "world_scale_percent": self.client.dynamic_resolution
                .scale(self.client.settings.sunrise.resolution_scale),
            "display_hz": display_hz(),
            "memory": sunrise_client::system_stats::memory_note(),
            "before": run.started,
            "after": {"battery_c": system.battery_celsius, "gpu_c": system.gpu_celsius,
                "cpu_c": system.cpu_celsius, "thermal": system.thermal_status},
            "modes": modes.collect::<Vec<_>>(),
        });
        log::info!("Absolute LR: shadow test: {report}");
        let dir = folder();
        let text = serde_json::to_vec_pretty(&report).unwrap_or_default();
        let written =
            std::fs::create_dir_all(&dir).and_then(|()| std::fs::write(dir.join(FILE), text));
        if let Err(e) = written {
            log::warn!("Absolute LR: shadow test: {e}");
        }
        let lines = lines(&results);
        for line in &lines {
            self.client_system_message(Text::literal(line.clone()));
        }
        self.client.perf_lab.shadows.lines = lines;
    }
}

/// The rate the screen refreshes at while the test ran: frames past it are drawn and not shown.
fn display_hz() -> Option<f32> {
    #[cfg(target_os = "android")]
    return crate::android::current_refresh_rate();
    #[cfg(not(target_os = "android"))]
    None
}

/// The figures as the page and the chat show them: a scene a line, each mode's frame rate, the
/// one of its slowest 1% and the GPU's time.
fn lines(results: &[Vec<Value>]) -> Vec<String> {
    let of = |r: &Value| {
        let n = |key: &str| {
            r[key]
                .as_f64()
                .map_or("—".to_owned(), |v| format!("{v:.0}"))
        };
        let gpu = r["gpu_ms"]
            .as_f64()
            .map_or("—".to_owned(), |v| format!("{v:.1}"));
        format!("{} ({}) {gpu} ms", n("fps"), n("low_1pct_fps"))
    };
    let mut lines = vec![lang::get("starling.shadow.result")];
    for (s, scene) in SCENES.iter().enumerate() {
        let name = lang::get(&format!("starling.shadow.scene.{}", scene.name()));
        lines.push(lang::tr(
            "starling.shadow.line",
            &[
                &name,
                &of(&results[0][s]),
                &of(&results[1][s]),
                &of(&results[2][s]),
            ],
        ));
    }
    lines.push(lang::get("starling.shadow.share"));
    lines
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_mode_draws_every_scene_as_often_and_its_passes_once() {
        let steps = steps();
        for mode in 0..MODES.len() {
            for scene in 0..SCENES.len() {
                let times = steps
                    .iter()
                    .filter(|s| (s.mode, s.scene, s.passes) == (mode, scene, false))
                    .count();
                assert_eq!(times, ROUNDS);
            }
            let passes = steps.iter().filter(|s| s.passes && s.mode == mode).count();
            assert_eq!(passes, 1);
        }
        // Two minutes and a bit.
        assert!((SETTLE + MEASURE) * steps.len() as u32 <= Duration::from_secs(140));
    }

    #[test]
    fn an_uneven_rhythm_shows_though_the_frame_rate_is_the_same() {
        let even: Vec<Sample> = vec![(12.0, 4.0, Some(9.0)); 200];
        let uneven: Vec<Sample> = (0..200)
            .map(|i| {
                let ms = if i % 2 == 0 { 8.0 } else { 16.0 };
                (ms, 4.0, Some(ms - 3.0))
            })
            .collect();
        let (even, uneven) = (figures(&even), figures(&uneven));
        assert_eq!(even["fps"], uneven["fps"]);
        assert_eq!(even["frame_ms_swing"], 0.0);
        assert_eq!(uneven["frame_ms_swing"], 8.0);
        assert_eq!(uneven["low_1pct_fps"], 62.5);
        assert_eq!(figures(&[]), Value::Null);
    }

    #[test]
    fn the_first_two_scenes_are_the_same_ground_on_either_side() {
        let [yaw, pitch] = Scene::Shadow.look(90.0, 1.0);
        let [other, down] = Scene::Ground.look(90.0, 1.0);
        assert_eq!((other - yaw).rem_euclid(360.0), 180.0);
        assert_eq!(pitch, down);
    }
}
