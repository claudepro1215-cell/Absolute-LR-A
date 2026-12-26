//! Starling's part of pack_uniforms.rs, out of Sunrise's file (tools/starling/move_out.py): what Starling
//! adds there lives here, so a sync with Sunrise meets only the `mod` line.
#![allow(clippy::wildcard_imports)]

#[allow(unused_imports)]
use super::*;

/// The view of a shadow map drawn with `view` from `drawn`, seen from `camera`. A pack gives it
/// player space, which moves with the camera; the map stays where it was drawn.
pub fn kept_shadow_view(view: Mat4, drawn: DVec3, camera: DVec3) -> Mat4 {
    view * Mat4::from_translation((camera - drawn).as_vec3())
}

/// Where `NAMES` has `shadowModelView`, its inverse, `shadowProjection` and its inverse.
static SHADOW_MATRICES: std::sync::LazyLock<[usize; 4]> = std::sync::LazyLock::new(|| {
    [
        "shadowModelView",
        "shadowModelViewInverse",
        "shadowProjection",
        "shadowProjectionInverse",
    ]
    .map(|name| index(name).expect("a built-in uniform"))
});

impl FrameUniforms {
    /// Whether the shadow map was drawn near `camera`, so a frame may keep it: a teleport draws
    /// it again at once.
    pub fn shadow_near(&self, camera: DVec3) -> bool {
        self.shadow_drawn
            .is_some_and(|(drawn, ..)| drawn.distance_squared(camera) < 16.0 * 16.0)
    }

    /// Absolute LR: the shadow map this frame reads was drawn from `camera` with `view` and
    /// `projection` (with `keep_shadow`, `update` gives the pack those).
    pub fn set_shadow_drawn(&mut self, camera: DVec3, view: Mat4, projection: Mat4) {
        self.shadow_drawn = Some((camera, view, projection));
    }

    /// Absolute LR: the frame's shadow matrices replaced by `view` and `projection` for the
    /// programs bound until `restore_shadow` puts back what this returns: terrain drawn into a
    /// shadow map that isn't the one the frame reads.
    pub fn put_shadow(&mut self, view: Mat4, projection: Mat4) -> [(usize, Value); 4] {
        let matrices = [view, view.inverse(), projection, projection.inverse()];
        std::array::from_fn(|k| {
            let at = SHADOW_MATRICES[k];
            let value = Value::F(matrices[k].to_cols_array());
            (at, std::mem::replace(&mut self.values[at], value))
        })
    }

    pub fn restore_shadow(&mut self, values: [(usize, Value); 4]) {
        for (at, value) in values {
            self.values[at] = value;
        }
    }
}
