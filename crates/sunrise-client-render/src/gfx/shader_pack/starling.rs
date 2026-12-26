//! Starling's part of shader_pack.rs, out of Sunrise's file (tools/starling/move_out.py): what Starling
//! adds there lives here, so a sync with Sunrise meets only the `mod` line.
#![allow(clippy::wildcard_imports)]

#[allow(unused_imports)]
use super::*;

impl Renderer {
    /// Whether the packs loaded from now on draw terrain's depth before shading it.
    pub fn set_pack_prepass(&self, on: bool) {
        pack_post::set_prepass(on);
    }

    /// Which programs of the packs loaded from now on compute colours at half precision.
    pub fn set_pack_half(&self, half: crate::graphics::PackHalf) {
        use crate::graphics::PackHalf;
        pack_post::set_half(match half {
            PackHalf::Off => 0,
            PackHalf::Terrain => 1,
            PackHalf::All => 2,
        });
    }

    /// Absolute LR: what the loaded pack's shadow map takes of the ways of drawing it
    /// (`pack_post::ShadowMode`); `None` without a pack that draws one.
    pub fn shader_pack_shadow_modes(&self) -> Option<serde_json::Value> {
        let post = self.pack_post.as_ref()?.1.as_ref()?;
        if !post.has_shadow() {
            return None;
        }
        Some(serde_json::json!({
            "map": post.shadow_targets.as_ref().map(|t| t.size),
            "distance": post.uniforms.shadow.distance,
            "terrain_can_be_apart": post.shadow_apart,
            "fills_its_own_images": post.shadow_fills_images,
            "terrain_drawn_whole_at_once": post.shadow_parts.redrawn,
            "sections": post.shadow_parts.listed[0],
            "solid_quads": post.shadow_parts.listed[1],
        }))
    }

    /// No shader pack, and none loaded or being made for any dimension: the next frame loads
    /// the chosen one.
    pub fn forget_shader_pack(&mut self) {
        let _ = self.set_shader_pack(0, None, &[]);
        self.pack_post = None;
    }

    /// Diagnostic distributions from the existing pass timers, without another profiler.
    pub fn diagnostic_pass_times(&self) -> serde_json::Value {
        let shader = match (&self.pack_post, &self.native) {
            (Some((_, Some(post))), _) => post.timing.as_ref(),
            (_, Some(native)) => native.timing.as_ref(),
            _ => None,
        };
        serde_json::json!({"world":self.own_timing.as_ref().map(pack_timing::PassTiming::distributions),
            "shader":shader.map(pack_timing::PassTiming::distributions)})
    }
}
