//! Absolute LR: what the graphics device refuses while a shader pack draws.
//!
//! A pack's programs are checked one by one as they are made, and one the device refuses is left
//! out. Some of what a pack asks for is refused only while a frame is recorded or handed over: a
//! texture bound two ways in one dispatch, a buffer there is no memory for. wgpu ends the process
//! at an error nobody listens for, so the game closed at the pack's first frame, and at the first
//! frame of every start after it. Here the error is kept, whole, in the log, and the game turns
//! the pack off and says which it was (`ClientGame::shader_pack_trial_frame`). Without a pack
//! nothing changes: the error is a fault of the game's own, and ends it as before.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, PoisonError};

static PACK_DRAWS: AtomicBool = AtomicBool::new(false);
static REFUSED: Mutex<Option<String>> = Mutex::new(None);

/// Hears the errors of `device` that no scope takes.
pub(super) fn listen(device: &wgpu::Device) {
    device.on_uncaptured_error(Arc::new(|error: wgpu::Error| heard(&error.to_string())));
}

fn heard(error: &str) {
    assert!(PACK_DRAWS.load(Ordering::Relaxed), "wgpu error: {error}");
    let mut first = REFUSED.lock().unwrap_or_else(PoisonError::into_inner);
    // The rest of the frame is refused with it: only the first says why.
    if first.is_none() {
        log::error!("Sunrise renderer: a frame of the shader pack was refused: {error}");
        *first = Some(error.to_owned());
    }
}

/// Whether the frame about to be drawn has a shader pack in it.
pub fn pack_draws(on: bool) {
    PACK_DRAWS.store(on, Ordering::Relaxed);
}

/// Why the device refused a frame of the pack, once.
pub fn take() -> Option<String> {
    REFUSED
        .lock()
        .unwrap_or_else(PoisonError::into_inner)
        .take()
}

#[cfg(test)]
mod tests {
    #[test]
    fn a_frame_the_device_refuses_is_the_packs_failure_not_the_games_end() {
        let _gpu = crate::gfx::test_gpu::lock();
        let Some((_, device, queue)) = crate::gfx::test_gpu::optional_device() else {
            return;
        };
        super::listen(&device);
        let texture = device.create_texture(&wgpu::TextureDescriptor {
            label: Some("itself"),
            size: wgpu::Extent3d {
                width: 4,
                height: 4,
                depth_or_array_layers: 1,
            },
            mip_level_count: 1,
            sample_count: 1,
            dimension: wgpu::TextureDimension::D2,
            format: wgpu::TextureFormat::Rgba8Unorm,
            usage: wgpu::TextureUsages::COPY_SRC,
            view_formats: &[],
        });
        // Copied onto itself: refused as the encoder finishes, and again as it is handed
        // over.
        let refused = || {
            let mut encoder = device.create_command_encoder(&Default::default());
            encoder.copy_texture_to_texture(
                texture.as_image_copy(),
                texture.as_image_copy(),
                texture.size(),
            );
            queue.submit([encoder.finish()]);
        };
        super::pack_draws(true);
        refused();
        super::pack_draws(false);
        let error = super::take().expect("kept");
        assert!(error.contains("same texture"), "{error}");
        assert_eq!(super::take(), None);
        assert!(
            std::panic::catch_unwind(std::panic::AssertUnwindSafe(refused)).is_err(),
            "without a pack the game ends, as it did"
        );
    }
}
