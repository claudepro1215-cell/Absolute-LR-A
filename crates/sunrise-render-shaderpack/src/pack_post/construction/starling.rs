//! Starling's part of construction.rs, out of Sunrise's file (tools/starling/move_out.py): what Starling
//! adds there lives here, so a sync with Sunrise meets only the `mod` line.
#![allow(clippy::wildcard_imports)]

#[allow(unused_imports)]
use super::*;

/// How many frames one shadow map serves: `SUNRISE_SHADER_SHADOW_EVERY`, else two on a phone. The
/// map costs the same wherever the player looks, and what casts shadows barely moves in a frame.
pub(super) fn shadow_every() -> u32 {
    std::env::var("SUNRISE_SHADER_SHADOW_EVERY")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(if cfg!(target_os = "android") { 2 } else { 1 })
        .max(1)
}

/// Whether the next pack draws terrain's depth first (`set_prepass`).
pub(super) static PREPASS: std::sync::atomic::AtomicBool =
    std::sync::atomic::AtomicBool::new(false);

/// The game's choice for the packs it loads from now on (`prepass_wanted`).
pub fn set_prepass(on: bool) {
    PREPASS.store(on, std::sync::atomic::Ordering::Relaxed);
}

static HALF: std::sync::atomic::AtomicU8 = std::sync::atomic::AtomicU8::new(0);

/// Absolute LR: which of a pack's programs compute their colours at half precision, for the packs
/// loaded from now on: none (0), terrain's (1) or all (2).
pub fn set_half(programs: u8) {
    HALF.store(programs, std::sync::atomic::Ordering::Relaxed);
}

/// The label of program `name`'s fragment module: `#half` at its end is what wgpu-hal's Vulkan
/// reads to relax its colour math (`vulkan/relaxed.rs`). Starling had this behind a variable while
/// it was measured and lost it in its merge with Sunrise's renderer, the relaxing still there.
pub(super) fn fragment_label(name: &str) -> std::borrow::Cow<'_, str> {
    let half = match HALF.load(std::sync::atomic::Ordering::Relaxed) {
        0 => false,
        1 => name.starts_with("gbuffers_terrain"),
        _ => true,
    };
    if half {
        format!("{name}#half").into()
    } else {
        name.into()
    }
}

/// The Auto profile, or `SUNRISE_SHADER_PACK_PREPASS=1`: solid terrain draws its depth first with
/// the program's own vertex stage and only the atlas' alpha test, then the program shades over it
/// (writing depth too, for the cutout edges the prepass left out), so a phone's GPU can drop what is hidden before running the pack's fragment
/// stage (grass and leaves stacked in front of each other otherwise run it once per layer).
pub fn prepass_wanted() -> bool {
    PREPASS.load(std::sync::atomic::Ordering::Relaxed)
        || std::env::var_os("SUNRISE_SHADER_PACK_PREPASS").is_some()
}

/// How much a pack's buffers of two sizes may take together, in bytes, for a change of size not
/// to wait for the GPU to be done with the old ones (`PackPost::resize`).
const TWO_SETS: u64 = 384 << 20;

/// Absolute LR: whether a pack's buffers of `old` bytes at size `from` and those it needs at
/// `to` fit beside each other for the frames the GPU still has to finish with the old ones.
pub fn both_sets_fit(old: u64, from: [u32; 2], to: [u32; 2]) -> bool {
    let pixels = |s: [u32; 2]| u64::from(s[0].max(1)) * u64::from(s[1].max(1));
    let new = u128::from(old) * u128::from(pixels(to)) / u128::from(pixels(from));
    u128::from(old) + new <= u128::from(TWO_SETS)
}

impl Targets {
    /// What its textures take, in bytes.
    pub fn bytes(&self) -> u64 {
        let of = |t: &wgpu::Texture| {
            let texel = u64::from(t.format().block_copy_size(None).unwrap_or(4));
            (0..t.mip_level_count())
                .map(|l| u64::from((t.width() >> l).max(1)) * u64::from((t.height() >> l).max(1)))
                .sum::<u64>()
                * texel
        };
        let sides = self.color.iter().flatten().map(|[a, b]| {
            of(a.texture())
                + if a.texture() == b.texture() {
                    0
                } else {
                    of(b.texture())
                }
        });
        let copies = self.scratch.iter().chain(&self.loaded).flatten();
        let depths = [&self.depth1, &self.depth2, &self.water_mask]
            .into_iter()
            .chain(&self.mod_depth)
            .chain(&self.mod_opaque_depth)
            .flatten();
        sides.sum::<u64>()
            + copies.map(|v| of(v.texture())).sum::<u64>()
            + depths.map(|d| of(&d.0)).sum::<u64>()
            + of(&self.depth_texture)
            + of(self.sink.texture())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn two_sets_overlap_while_they_fit() {
        let mib = |n: u64| n << 20;
        // 30% to 40% of a 2712 by 1220 screen.
        assert!(both_sets_fit(mib(90), [814, 366], [1085, 488]));
        assert!(!both_sets_fit(mib(200), [2712, 1220], [2441, 1098]));
        assert!(!both_sets_fit(mib(90), [814, 366], [2712, 1220]));
    }
}
