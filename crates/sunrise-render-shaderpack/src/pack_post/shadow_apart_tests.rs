use super::*;

fn view(yaw: f32, pitch: f32) -> Mat4 {
    let (yaw, pitch) = (yaw.to_radians(), pitch.to_radians());
    let look = Vec3::new(
        -yaw.sin() * pitch.cos(),
        -pitch.sin(),
        yaw.cos() * pitch.cos(),
    );
    Mat4::perspective_rh(70f32.to_radians(), 2.2, 0.05, 512.0)
        * Mat4::look_to_rh(Vec3::ZERO, look, Vec3::Y)
}

#[test]
fn a_still_view_reaches_no_further_than_itself() {
    let v = view(30.0, 20.0);
    assert!((reach(v, v, Vec3::ZERO) - 1.0).abs() < 1e-3);
    assert_eq!(widening(1.0), Some(1.1));
}

#[test]
fn a_turned_view_needs_a_wider_one_and_the_opposite_one_everything() {
    let (still, turned) = (view(0.0, 0.0), view(4.0, 0.0));
    let r = reach(still, turned, Vec3::ZERO);
    assert!(r > 1.05 && r < 1.6, "{r}");
    assert_eq!(reach(still, view(180.0, 0.0), Vec3::ZERO), f32::INFINITY);
    assert_eq!(widening(f32::INFINITY), None);
}

/// Turning at a steady speed, the map begun in a frame holds what the frames it serves see.
#[test]
fn the_widening_covers_a_steady_turn_until_the_next_map() {
    for speed in [0.0f32, 0.5, 1.0, 2.0, 4.0, 8.0, 20.0] {
        let turned = reach(view(0.0, 10.0), view(speed, 10.0), Vec3::ZERO);
        let begun = view(speed, 10.0);
        let Some(k) = widening(turned) else { continue };
        for frame in 1..=PARTS {
            let later = view(speed * (1 + frame) as f32, 10.0);
            let r = reach(begun, later, Vec3::ZERO);
            assert!(r <= k, "{speed} degrees a frame, {frame} later: {r} of {k}");
        }
    }
}

#[test]
fn the_parts_hold_every_section_once_and_about_as_many_each() {
    let mut held = [0; PARTS as usize];
    for x in -5..5 {
        for y in -2..14 {
            for z in -5..5 {
                let of: Vec<_> = (0..PARTS)
                    .filter(|&i| SolidPart::Part(i, PARTS).holds((x, y, z)))
                    .collect();
                assert_eq!(of.len(), 1);
                held[of[0] as usize] += 1;
            }
        }
    }
    assert!(held.iter().all(|&n| n == held[0]), "{held:?}");
}
