//! Absolute LR: a shader pack that takes the graphics driver down, found at the next start.
//!
//! A driver that dies compiling a pack's programs, or drawing its first frames, ends the process
//! where nothing here can catch it (Adreno's compiler does, #1399, #1413, #1428). The pack stays
//! picked, so every world after it ended the same way until the player turned the pack off from
//! the title screen, if they knew to. So a pack is on trial from the moment its programs are
//! handed to the driver until it has drawn [`FRAMES`] frames, and a file says so meanwhile. A start
//! that finds the file asks Android how that process ended:
//!
//! - in a crash, or killed for want of memory, once: the pack is tried again, without the
//!   compiled pipelines kept from before, which the driver may have died reading;
//! - twice: the pack is turned off, and the game names it. With Turn Off Heavy Packs off it stays.
//! - closed or swiped away: nothing happened.

use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::{Mutex, MutexGuard, PoisonError};
use std::time::SystemTime;

/// The file, beside the graphics settings: `trying` or `failed`, the times it failed, the pack.
const FILE: &str = "absolute-pack-trial";

/// The crashes that turn a pack off.
const CRASHES: u32 = 2;

/// The frames a pack draws before its trial is over: a pipeline the driver finishes on its first
/// use, and a frame too long for it, show within them.
const FRAMES: u32 = 60;

/// The folder where this process has a pack on trial: the file there is its own, not an earlier
/// process's.
static TRYING: Mutex<Option<PathBuf>> = Mutex::new(None);
/// The frames the pack on trial has left to draw; 0 while it is still built.
static LEFT: AtomicU32 = AtomicU32::new(0);
/// The pack the last start turned off, until the game says so.
static TURNED_OFF: Mutex<Option<String>> = Mutex::new(None);

/// How Android says the process that wrote a file at a time ended (`ApplicationExitInfo`'s
/// reason), `None` when it can't say. The platform sets it at the start.
pub static EXIT_REASON_AFTER: std::sync::OnceLock<fn(SystemTime) -> Option<i32>> =
    std::sync::OnceLock::new();

/// What a start does about the pack an earlier process had on trial.
#[derive(Debug, PartialEq, Eq)]
pub(super) enum After {
    Nothing,
    /// It crashed once: tried again with a clean cache.
    Again(String),
    /// It crashed again: off.
    Off(String),
}

fn lock<T>(of: &Mutex<T>) -> MutexGuard<'_, T> {
    of.lock().unwrap_or_else(PoisonError::into_inner)
}

fn read(dir: &Path) -> Option<(bool, u32, String)> {
    let text = fs::read_to_string(dir.join(FILE)).ok()?;
    let mut parts = text.splitn(3, '\n');
    let trying = parts.next()? == "trying";
    Some((
        trying,
        parts.next()?.parse().ok()?,
        parts.next()?.to_owned(),
    ))
}

fn write(dir: &Path, trying: bool, crashes: u32, name: &str) {
    let state = if trying { "trying" } else { "failed" };
    let _ = fs::write(dir.join(FILE), format!("{state}\n{crashes}\n{name}"));
}

/// Pack `name` is about to be handed to the driver.
pub fn begin(dir: &Path, name: &str) {
    let crashes = read(dir)
        .filter(|(_, _, tried)| tried == name)
        .map_or(0, |(_, crashes, _)| crashes);
    *lock(&TRYING) = Some(dir.to_owned());
    LEFT.store(0, Ordering::Relaxed);
    write(dir, true, crashes, name);
}

/// The driver built the pack on trial: it is over once it has drawn.
pub fn built() {
    if lock(&TRYING).is_some() {
        LEFT.store(FRAMES, Ordering::Relaxed);
    }
}

/// A frame was drawn with the pack that was built.
pub fn drew() {
    if LEFT.load(Ordering::Relaxed) > 0 && LEFT.fetch_sub(1, Ordering::Relaxed) == 1 {
        end();
    }
}

/// The trial is over without a crash: the pack drew, was refused, isn't wanted any more, or the
/// game itself panicked (the panic hook), which is not the driver's doing.
pub fn end() {
    if let Some(dir) = lock(&TRYING).take() {
        LEFT.store(0, Ordering::Relaxed);
        let _ = fs::remove_file(dir.join(FILE));
    }
}

/// The pack an earlier start turned off, once, for the game to say so.
pub fn take_turned_off() -> Option<String> {
    lock(&TURNED_OFF).take()
}

pub(super) fn note_turned_off(name: String) {
    *lock(&TURNED_OFF) = Some(name);
}

/// Whether the process that wrote a file at `written` ended for a pack's sake: a crash (Java 4,
/// native 5), a hang (6) or no memory left (3). Unknown counts, as for the other markers.
pub(super) fn ended_badly(written: SystemTime) -> bool {
    EXIT_REASON_AFTER
        .get()
        .and_then(|reason| reason(written))
        .is_none_or(|reason| (3..=6).contains(&reason))
}

/// What the pack an earlier process had on trial comes to, `crashed` telling how that one ended.
pub(super) fn settle(dir: &Path, crashed: impl FnOnce(SystemTime) -> bool) -> After {
    if lock(&TRYING).is_some() {
        return After::Nothing;
    }
    let Some((true, crashes, name)) = read(dir) else {
        return After::Nothing;
    };
    let path = dir.join(FILE);
    let written = fs::metadata(&path).and_then(|m| m.modified());
    if !written.is_ok_and(crashed) {
        write(dir, false, crashes, &name);
        return After::Nothing;
    }
    if crashes + 1 >= CRASHES {
        let _ = fs::remove_file(path);
        return After::Off(name);
    }
    write(dir, false, crashes + 1, &name);
    After::Again(name)
}

#[cfg(test)]
mod tests {
    use super::*;

    /// One test: the trial is the process's.
    #[test]
    fn a_pack_that_crashes_twice_is_turned_off_and_one_that_draws_is_not() {
        let dir = std::env::temp_dir().join(format!("pack-trial-{}", std::process::id()));
        fs::create_dir_all(&dir).unwrap();
        // The next process: nothing of this one's memory.
        let restart = || *lock(&TRYING) = None;
        let (bad, fine) = (|_| true, |_| false);

        // A crash while it is built, then another: off, and the third start knows nothing.
        begin(&dir, "BSL.zip");
        assert_eq!(settle(&dir, bad), After::Nothing, "its own file");
        restart();
        assert_eq!(settle(&dir, bad), After::Again("BSL.zip".into()));
        assert_eq!(settle(&dir, bad), After::Nothing, "told once");
        begin(&dir, "BSL.zip");
        built();
        drew();
        restart();
        assert_eq!(settle(&dir, bad), After::Off("BSL.zip".into()));
        assert_eq!(settle(&dir, bad), After::Nothing);

        // Swiped away while it was built, any number of times: nothing against it.
        for _ in 0..3 {
            begin(&dir, "BSL.zip");
            restart();
            assert_eq!(settle(&dir, fine), After::Nothing);
        }

        // A crash, then a start where it draws: the next crash is the first again.
        begin(&dir, "BSL.zip");
        restart();
        assert_eq!(settle(&dir, bad), After::Again("BSL.zip".into()));
        begin(&dir, "BSL.zip");
        built();
        for _ in 0..FRAMES {
            drew();
        }
        assert!(!dir.join(FILE).exists());
        begin(&dir, "BSL.zip");
        restart();
        assert_eq!(settle(&dir, bad), After::Again("BSL.zip".into()));

        // Another pack's crashes are its own.
        begin(&dir, "Photon");
        restart();
        assert_eq!(settle(&dir, bad), After::Again("Photon".into()));

        // A refused pack leaves nothing.
        begin(&dir, "Photon");
        end();
        assert!(!dir.join(FILE).exists());
        let _ = fs::remove_dir_all(dir);
    }
}
