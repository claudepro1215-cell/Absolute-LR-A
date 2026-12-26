//! Absolute LR: a shader pack's shadow map in two parts, for phones.
//!
//! Starling drew the whole shadow map (terrain, then the player and the other entities over it)
//! every second frame on a phone. The player's own shadow then moved at half the frame rate, a
//! frame behind the player in every other frame, and the frames took turns: one paid for the
//! whole map, the next for nothing.
//!
//! Here solid terrain, which is what costs and what stays put, goes into a map of its own, a part
//! of its sections each frame (`PARTS`), so every frame pays the same. A finished terrain map
//! serves the frames until the next one is finished; each frame copies it into the pack's shadow
//! map and draws over it what moves: the player, the entities, the block entities, and the
//! translucent terrain and `shadowcomp` programs that need all of that. The shadow matrices the
//! pack reads are those the terrain map was drawn with, moved to this frame's camera
//! (`kept_shadow_view`), so the shadows of what moves are this frame's and stay in register with
//! the terrain's.
//!
//! A terrain map holds only the sections whose shadow can fall into a view somewhat wider than
//! the camera's (`widening`), and none that lie wholly under the lowest section the camera sees
//! (`shadow_floor`): light comes from above, so they shade nothing in the picture. The view's
//! volume runs on under the ground, and stretched toward the light it took in every cave below
//! and behind the player, most of all looking down away from the sun, at one's own shadow. A
//! frame whose view leaves its map, or whose light or place jumped, draws the terrain whole at
//! once instead of showing a gap.
//!
//! Packs whose terrain shadow program does more than draw (writes the pack's images, storage
//! buffers, or a buffer that builds up from frame to frame) can't have it drawn apart
//! (`PackPost::shadow_apart`): all of their shadow map is drawn every frame, as Iris does.

use std::sync::atomic::{AtomicU8, Ordering};

use glam::{DVec3, Mat4, Vec3};
use sunrise_render_core::UniformFrameView;
use sunrise_shaders::SHADOW_COLORS;

use super::construction::*;
use crate::pack_uniforms;

/// How often the shadow map is drawn.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
#[repr(u8)]
pub enum ShadowMode {
    /// `SUNRISE_SHADER_SHADOW_MODE` or `SUNRISE_SHADER_SHADOW_EVERY` when set; else `Apart` on a
    /// phone and `Every` elsewhere.
    #[default]
    Auto = 0,
    /// All of it, every frame, as Iris does.
    Every = 1,
    /// All of it, every second frame: Starling's way on a phone.
    Half = 2,
    /// Terrain in parts into a map of its own; what moves, every frame.
    Apart = 3,
}

impl ShadowMode {
    pub fn parse(name: &str) -> Option<Self> {
        Some(match name {
            "auto" => Self::Auto,
            "every" => Self::Every,
            "half" => Self::Half,
            "apart" => Self::Apart,
            _ => return None,
        })
    }

    pub fn name(self) -> &'static str {
        match self {
            Self::Auto => "auto",
            Self::Every => "every",
            Self::Half => "half",
            Self::Apart => "apart",
        }
    }
}

static MODE: AtomicU8 = AtomicU8::new(ShadowMode::Auto as u8);

/// The mode of every pack from the next frame on: the performance lab compares them in place.
pub fn set_shadow_mode(mode: ShadowMode) {
    MODE.store(mode as u8, Ordering::Relaxed);
}

/// The mode asked for (`set_shadow_mode`), with `Auto` still `Auto`.
pub fn shadow_mode() -> ShadowMode {
    match MODE.load(Ordering::Relaxed) {
        1 => ShadowMode::Every,
        2 => ShadowMode::Half,
        3 => ShadowMode::Apart,
        _ => ShadowMode::Auto,
    }
}

/// `SUNRISE_SHADER_SHADOW_MODE`, read once.
fn mode_from_env() -> Option<ShadowMode> {
    static ENV: std::sync::OnceLock<Option<ShadowMode>> = std::sync::OnceLock::new();
    *ENV.get_or_init(|| {
        let name = std::env::var("SUNRISE_SHADER_SHADOW_MODE").ok()?;
        ShadowMode::parse(&name).filter(|&m| m != ShadowMode::Auto)
    })
}

/// What `Auto` stands for on this device.
pub fn auto_mode() -> Option<ShadowMode> {
    mode_from_env().or_else(|| {
        (std::env::var_os("SUNRISE_SHADER_SHADOW_EVERY").is_none()).then_some(
            if cfg!(target_os = "android") {
                ShadowMode::Apart
            } else {
                ShadowMode::Every
            },
        )
    })
}

/// Whether the packs loaded now may ever draw their terrain apart: their shadow buffers are then
/// made so they can be copied into (`ShadowTargets::new`). A lab that switches modes over a pack
/// already loaded sets `SUNRISE_SHADER_SHADOW_LAB`.
pub fn may_draw_apart() -> bool {
    cfg!(target_os = "android")
        || shadow_mode() == ShadowMode::Apart
        || mode_from_env() == Some(ShadowMode::Apart)
        || std::env::var_os("SUNRISE_SHADER_SHADOW_LAB").is_some()
}

/// How many frames a terrain map takes to draw, a part of the sections in each.
const PARTS: u32 = 2;

/// The largest shadow map side with two terrain maps. Past it one map (drawn whole every second
/// frame) spares a phone the memory of the other: 128 MiB at 4096.
const TWO_MAPS_SIDE: u32 = 2048;

/// How far a view reaches past the frustum its terrain map was drawn for before the map stops
/// serving it, in blocks along the corners' rays.
const CORNER_REACH: f32 = 32.0;

/// How far under the lowest section in view a terrain map still holds sections, in blocks.
const FLOOR_MARGIN: f64 = 16.0;

/// The solid sections a frame's shadow lists hold.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum SolidPart {
    All,
    /// Part `.0` of `.1` (`SolidPart::holds`).
    Part(u32, u32),
    None,
}

impl SolidPart {
    /// Whether the section `key` is in this part: a 3D checkerboard, so each part has about as
    /// much as the others wherever the camera looks, and a section keeps its part.
    pub fn holds(self, key: (i32, i32, i32)) -> bool {
        match self {
            Self::All => true,
            Self::None => false,
            Self::Part(i, of) => {
                (key.0.wrapping_add(key.1).wrapping_add(key.2)).rem_euclid(of as i32) == i as i32
            }
        }
    }
}

/// Whose view the shadow lists' sections are picked for.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Casters {
    /// The camera's own.
    View,
    /// This view and projection's, camera-relative.
    Of(Mat4),
}

/// What the frame's shadow lists hold (`PackPost::shadow_step`).
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct ShadowStep {
    pub solid: SolidPart,
    pub casters: Casters,
    /// The height under which no section can shade what the camera sees, when it is known.
    pub floor: Option<f64>,
}

/// The view a terrain map was drawn for.
#[derive(Clone, Copy, Debug, PartialEq)]
struct Cover {
    /// The camera's view and projection, and how much wider the sections were picked.
    view: Mat4,
    wider: f32,
}

/// The directions through the corners of `view_proj`'s picture (camera-relative).
fn corners(view_proj: Mat4) -> [Vec3; 4] {
    let inverse = view_proj.inverse();
    [[-1.0, -1.0], [1.0, -1.0], [-1.0, 1.0], [1.0, 1.0]]
        .map(|[x, y]| inverse.project_point3(Vec3::new(x, y, 0.5)).normalize())
}

/// How much wider than `drawn`'s picture one must be to hold all of `now`'s, whose camera is
/// `moved` from it: 1 for the same view, infinite when it looks behind.
fn reach(drawn: Mat4, now: Mat4, moved: Vec3) -> f32 {
    corners(now).iter().fold(1.0, |most, corner| {
        let c = drawn * (*corner * CORNER_REACH + moved).extend(1.0);
        if !(c.w > 1e-3 && c.x.is_finite() && c.y.is_finite()) {
            return f32::INFINITY;
        }
        most.max(c.x.abs().max(c.y.abs()) / c.w)
    })
}

/// How much wider than the camera's view a terrain map begun now is drawn: a tenth at rest, more
/// the faster the view turns (`turned`: `reach` of a frame), since the map serves until the next
/// one is done. `None` in a flick, or a turn at a low frame rate: half of so wide a view costs
/// more than all of the camera's own, which each such frame draws instead.
fn widening(turned: f32) -> Option<f32> {
    let frames = (PARTS + 2) as f32;
    let k = 1.1 + (turned - 1.0) * frames;
    (k <= 2.0).then_some(k)
}

/// How much wider the map of a frame that draws all of its own view is: enough for the same view
/// again, however its numbers round.
const OWN_VIEW: f32 = 1.05;

/// A terrain map: where and for what it was drawn.
#[derive(Clone, Copy, Debug)]
pub struct Drawn {
    camera: DVec3,
    light: Vec3,
    view: Mat4,
    projection: Mat4,
    cover: Cover,
    /// The height under which it holds nothing (`shadow_floor`).
    floor: Option<f64>,
}

impl Drawn {
    fn casters(&self) -> Casters {
        let k = 1.0 / self.cover.wider;
        Casters::Of(Mat4::from_scale(Vec3::new(k, k, 1.0)) * self.cover.view)
    }

    /// Whether its terrain can still stand for the terrain `now` would draw, seen with
    /// `view_proj`.
    fn serves(&self, now: &Drawn, view_proj: Mat4) -> bool {
        let moved = (now.camera - self.camera).as_vec3();
        // Eight blocks in the two or three frames a map serves is an elytra at 30 frames a second.
        moved.length_squared() < 64.0
            // The light turns a third of a degree a second: half a degree at once is `/time set`,
            // or the moon taking over from the sun.
            && self.light.dot(now.light) > 0.99996
            && self.projection == now.projection
            && reach(self.cover.view, view_proj, moved) <= self.cover.wider
    }
}

/// What this frame draws of the terrain map (`PackPost::draw_shadow_pass`).
#[derive(Clone, Copy, Debug)]
pub struct Work {
    /// It draws some terrain, and with `clear` into an emptied map.
    draws: bool,
    clear: bool,
    /// The map is whole after it: the frame, and those after, use it.
    done: bool,
    /// The matrices of the terrain drawn, when they aren't the frame's.
    matrices: Option<(Mat4, Mat4)>,
}

/// Which map a frame is the first to draw into.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
enum Begins {
    #[default]
    None,
    Front,
    Back,
}

/// `PackPost`'s terrain maps between frames.
#[derive(Debug, Default)]
pub struct ShadowApart {
    /// The finished map, and the one being drawn.
    front: Option<Drawn>,
    back: Option<Drawn>,
    /// The part the next frame draws.
    next: u32,
    /// This frame's whole map as it would be drawn, until `shadow_floor` has seen it, and which
    /// of the two maps the frame begins.
    now: Option<Drawn>,
    begins: Begins,
    /// Which texture holds `front`.
    pub(super) map: usize,
    /// The last frame's view.
    seen: Option<Mat4>,
    /// Set for a frame that `draw_shadow_pass` has yet to draw.
    pub(super) work: Option<Work>,
    /// Frames that drew the whole terrain at once because no map served them.
    pub redrawn: u64,
    /// The sections and the solid quads of the last frame's shadow lists.
    pub listed: [u32; 2],
}

impl ShadowApart {
    /// As if `draw_shadow_pass` had drawn the frame's part, for tests of the steps alone.
    #[doc(hidden)]
    pub fn drawn_for_test(&mut self) {
        self.work = None;
    }
}

impl PackPost {
    /// How this frame's shadow map is drawn: the mode asked for, or what the pack allows of it.
    fn shadow_schedule(&self) -> Result<u32, ShadowMode> {
        let mode = match shadow_mode() {
            ShadowMode::Auto => match auto_mode() {
                Some(mode) => mode,
                None => return Ok(self.shadow_every),
            },
            mode => mode,
        };
        match mode {
            ShadowMode::Apart if self.shadow_apart => Err(ShadowMode::Apart),
            // A pack whose shadow programs do more than draw needs them every frame, as Iris
            // runs them. Its images start each frame empty: one without the shadow pass would
            // light with none of what that pass puts in them.
            ShadowMode::Every | ShadowMode::Apart => Ok(1),
            _ if self.shadow_fills_images => Ok(1),
            _ => Ok(2),
        }
    }

    /// What the frame's shadow lists must hold, seen by the camera of `view_proj`
    /// (camera-relative), or `None` when the last shadow map serves this frame whole. Called once
    /// a frame, before `run_frame`.
    pub fn shadow_step(
        &mut self,
        frame: &UniformFrameView<'_>,
        view_proj: Mat4,
    ) -> Option<ShadowStep> {
        match self.shadow_schedule() {
            Err(_) => Some(self.apart_step(frame, view_proj)),
            Ok(every) => {
                self.shadow_parts = ShadowApart::default();
                self.uniforms.keep_shadow =
                    every > 1 && self.shadow_wait > 0 && self.uniforms.shadow_near(frame.camera);
                if self.uniforms.keep_shadow {
                    self.shadow_wait -= 1;
                    return None;
                }
                self.shadow_wait = every - 1;
                Some(ShadowStep {
                    solid: SolidPart::All,
                    casters: Casters::View,
                    floor: None,
                })
            }
        }
    }

    fn apart_step(&mut self, frame: &UniformFrameView<'_>, view_proj: Mat4) -> ShadowStep {
        self.shadow_wait = 0;
        let shadow = &self.uniforms.shadow;
        let (view, projection) = pack_uniforms::shadow_view(frame, shadow);
        let two = self
            .shadow_targets
            .as_ref()
            .is_some_and(|t| t.size <= TWO_MAPS_SIDE);
        let parts = &mut self.shadow_parts;
        let turned = parts
            .seen
            .replace(view_proj)
            .map_or(1.0, |seen| reach(seen, view_proj, Vec3::ZERO));
        let widen = widening(turned);
        let now = Drawn {
            camera: frame.camera,
            light: pack_uniforms::shadow_light(frame, shadow),
            view,
            projection,
            cover: Cover {
                view: view_proj,
                wider: widen.unwrap_or(OWN_VIEW),
            },
            floor: None,
        };
        parts.now = Some(now);
        parts.begins = Begins::None;
        // The last frame's part was never drawn (the frame was given up): start over.
        if parts.work.take().is_some() {
            (parts.front, parts.back, parts.next) = (None, None, 0);
        }
        let part = parts.next;
        let last = part + 1 == PARTS;
        // The map this frame shows: the one its part finishes, or the finished one.
        let begun = if part == 0 { Some(now) } else { parts.back };
        let shown = if two && last { begun } else { parts.front };
        if let Some(shown) = shown.filter(|d| widen.is_some() && d.serves(&now, view_proj)) {
            let shift = |d: &Drawn| pack_uniforms::kept_shadow_view(d.view, d.camera, frame.camera);
            self.uniforms
                .set_shadow_drawn(shown.camera, shown.view, shown.projection);
            self.uniforms.keep_shadow = true;
            parts.next = (part + 1) % PARTS;
            if two {
                let drawn = begun.expect("a part before this one began the map");
                parts.work = Some(Work {
                    draws: true,
                    clear: part == 0,
                    done: last,
                    matrices: (!last).then(|| (shift(&drawn), drawn.projection)),
                });
                parts.back = Some(drawn).filter(|_| !last);
                if last {
                    parts.front = Some(drawn);
                }
                if part == 0 {
                    parts.begins = Begins::Back;
                }
                ShadowStep {
                    solid: SolidPart::Part(part, PARTS),
                    casters: drawn.casters(),
                    floor: drawn.floor,
                }
            } else if last {
                // One map: the frames that don't draw it whole only read it.
                parts.work = Some(Work {
                    draws: false,
                    clear: false,
                    done: false,
                    matrices: None,
                });
                ShadowStep {
                    solid: SolidPart::None,
                    casters: Casters::View,
                    floor: shown.floor,
                }
            } else {
                self.whole_step(now, 1)
            }
        } else {
            self.redraw(now, u32::from(!two))
        }
    }

    /// The frame's visible sections are known, the lowest of them from the height `lowest` up:
    /// the step `shadow_step` gave, with the floor its lists can be cut at. The terrain is drawn
    /// whole at once when the frame sees lower than its map reaches. `None` outside `Apart`.
    pub fn shadow_floor(&mut self, lowest: Option<f64>, step: ShadowStep) -> Option<ShadowStep> {
        let parts = &mut self.shadow_parts;
        let mut now = parts.now.take()?;
        // Light from below or along the ground could cast a deeper section's shadow up.
        let lowest = lowest.filter(|_| now.light.y > 0.01);
        // A section lower than what is seen now, so walking down a slope keeps its map.
        let floor = lowest.map(|y| y - FLOOR_MARGIN);
        now.floor = floor;
        let begins = std::mem::take(&mut parts.begins);
        match begins {
            Begins::Front => parts.front = parts.front.map(|d| Drawn { floor, ..d }),
            Begins::Back => parts.back = parts.back.map(|d| Drawn { floor, ..d }),
            Begins::None => {}
        }
        let held = parts.front.and_then(|d| d.floor);
        if held.is_some_and(|held| lowest.is_none_or(|y| y < held)) {
            let two = (self.shadow_targets.as_ref()).is_some_and(|t| t.size <= TWO_MAPS_SIDE);
            let step = self.redraw(now, u32::from(!two));
            self.shadow_parts.now = None;
            self.shadow_parts.begins = Begins::None;
            return Some(ShadowStep { floor, ..step });
        }
        Some(if begins == Begins::None {
            step
        } else {
            ShadowStep { floor, ..step }
        })
    }

    /// The terrain whole at once, because no map serves the frame: a little wider than the view,
    /// to serve the next ones however it came to this.
    fn redraw(&mut self, mut now: Drawn, next: u32) -> ShadowStep {
        if now.cover.wider > OWN_VIEW {
            now.cover.wider = now.cover.wider.max(1.25);
        }
        self.shadow_parts.redrawn += 1;
        self.whole_step(now, next)
    }

    /// All of the terrain in this frame, whose map serves from now on; `next`: the part after.
    fn whole_step(&mut self, now: Drawn, next: u32) -> ShadowStep {
        self.uniforms.keep_shadow = false;
        let parts = &mut self.shadow_parts;
        parts.front = Some(now);
        parts.back = None;
        parts.begins = Begins::Front;
        parts.next = next;
        parts.work = Some(Work {
            draws: true,
            clear: true,
            done: true,
            matrices: None,
        });
        ShadowStep {
            solid: SolidPart::All,
            casters: now.casters(),
            floor: now.floor,
        }
    }

    /// `work`'s terrain into its map, then the finished map into the pack's shadow buffers, ready
    /// for what moves.
    pub(super) fn draw_shadow_terrain_apart(
        &mut self,
        device: &wgpu::Device,
        queue: &wgpu::Queue,
        encoder: &mut wgpu::CommandEncoder,
        size: [u32; 2],
        work: Work,
        draw: &mut TerrainDraw<'_>,
    ) {
        let Some(mut pass) = self.shadow_terrain.take() else {
            return;
        };
        let written = (pass.writes.iter())
            .filter(|w| w.1 < SHADOW_COLORS)
            .fold(0u16, |m, w| m | 1 << w.1);
        let targets = self.shadow_targets.as_mut().expect("shadow pass");
        let maps = if targets.size <= TWO_MAPS_SIDE { 2 } else { 1 };
        targets.make_terrain_maps(device, written, maps);
        let into = (self.shadow_parts.map + 1) % maps;
        if work.draws {
            let frame = (work.matrices)
                .map(|(view, projection)| self.uniforms.put_shadow(view, projection));
            let group = self.bind(device, queue, encoder, &mut pass, size);
            if let Some(values) = frame {
                self.uniforms.restore_shadow(values);
            }
            let targets = self.shadow_targets.as_ref().expect("shadow pass");
            let (colors, depth) = targets.terrain_attachments(into, &pass.writes, work.clear);
            let mut rp = encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
                label: Some(&pass.name),
                color_attachments: &colors,
                timestamp_writes: self.timing.as_mut().and_then(|t| t.writes(&pass.name)),
                depth_stencil_attachment: Some(depth),
                ..Default::default()
            });
            rp.set_pipeline(pass.render());
            rp.set_bind_group(0, &group, &[]);
            if pass.draw {
                self.draws.bind(&mut rp, "TERRAIN_SOLID");
            }
            let (groups, ids) = (&self.page_groups, pass.ids);
            let page = |rp: &mut wgpu::RenderPass<'_>, page: u32| {
                if let Some((_, _, group)) = groups.get(&page).filter(|_| ids) {
                    rp.set_bind_group(3, group, &[]);
                }
            };
            let geometry = (self.indices.as_ref())
                .filter(|_| pass.geometry > 0)
                .map(|indices| (pass.geometry, indices));
            draw(&mut rp, TerrainList::ShadowSolid, &page, geometry);
        }
        if work.done {
            self.shadow_parts.map = into;
        }
        let map = self.shadow_parts.map;
        let targets = self.shadow_targets.as_mut().expect("shadow pass");
        targets.show_terrain_map(encoder, map);
        self.shadow_terrain = Some(pass);
    }
}

/// Whether the terrain that `pass` draws into the shadow map can be drawn apart: it only draws,
/// into none of the buffers `kept`, whose contents build up from frame to frame.
pub(super) fn terrain_only_draws(pass: &Pass, kept: u16) -> bool {
    use super::types::Image;
    let stores = |p: &Pass| p.images.iter().any(|i| !matches!(i.1, Image::StandIn(..)));
    pass.compute.is_empty()
        && !stores(pass)
        && !pass.reads_buffers()
        && pass.shadow_copies == 0
        && pass.written & kept == 0
        && pass.flip == 0
}

#[cfg(test)]
#[path = "shadow_apart_tests.rs"]
mod tests;
