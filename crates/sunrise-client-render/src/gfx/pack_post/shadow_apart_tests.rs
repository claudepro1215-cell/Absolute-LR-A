//! Absolute LR: the shadow map drawn in two parts (`shadow_apart`) against the whole one drawn
//! every frame, on a pack of our own whose `final` looks straight down at a plane of the world
//! and shows what shadows each point of it.
use super::destination_tests::{Fixture, fixture_frame};
use super::*;
use crate::gfx::HudBatch;
use glam::{DVec3, Mat4, Vec3};
use std::io::{Cursor, Write};
use wgpu::util::DeviceExt;

const SIZE: [u32; 2] = [64, 64];
/// The camera's height over the plane `final` looks at.
const HEIGHT: f64 = 20.0;

/// What a pack of the test does besides drawing its shadows.
#[derive(Clone, Copy, PartialEq)]
enum Kind {
    Plain,
    /// Its shadowcolor0 isn't cleared (`shadowcolor0Clear`), as Super Duper Vanilla's.
    Uncleared,
    /// Its shadow program fills an image that starts every frame empty.
    Images,
    /// Its shadow map is too large for two maps of terrain.
    Large,
}

impl Kind {
    fn resolution(self) -> u32 {
        if self == Kind::Large { 2560 } else { 512 }
    }
}

fn pack(kind: Kind) -> sunrise_shaders::Post {
    let images = kind == Kind::Images;
    let mut zip = zip::ZipWriter::new(Cursor::new(Vec::new()));
    let mut add = |name: &str, source: &str| {
        zip.start_file(
            format!("shaders/{name}"),
            zip::write::SimpleFileOptions::default(),
        )
        .unwrap();
        zip.write_all(source.as_bytes()).unwrap();
    };
    let side = kind.resolution();
    let mut settings =
        format!("const int shadowMapResolution={side};const float shadowDistance=64.0;\n");
    if kind == Kind::Uncleared {
        settings += "const bool shadowcolor0Clear=false;\n";
    }
    // `gl_Color` is the caster's: red terrain, green what moves.
    add(
        "shadow.vsh",
        "#version 430 compatibility\nuniform mat4 shadowModelView;uniform mat4 shadowProjection;\n\
         out vec4 tint;\nvoid main(){tint=gl_Color;\
         gl_Position=shadowProjection*(shadowModelView*vec4(gl_Vertex.xyz,1.0));}\n",
    );
    let (declared, stored) = if images {
        (
            "layout(rgba8) writeonly uniform image2D imgA;\n",
            "imageStore(imgA,ivec2(0),vec4(1.0));",
        )
    } else {
        ("", "")
    };
    add(
        "shadow.fsh",
        &format!(
            "#version 430 compatibility\n{settings}{declared}in vec4 tint;\n\
             void main(){{{stored}gl_FragData[0]=tint;}}\n"
        ),
    );
    add(
        "final.vsh",
        "#version 430 compatibility\nout vec2 uv;\nvoid main(){uv=gl_MultiTexCoord0.xy;gl_Position=ftransform();}\n",
    );
    let shown = if images {
        "gl_FragColor=vec4(texelFetch(texA,ivec2(0),0).r,0.0,0.0,1.0);"
    } else {
        // A point of the world (not of the player's space), its shadow map texel, and there the
        // caster's colour; blue where the map holds nothing.
        &format!(
            "vec3 world=vec3((uv.x-0.5)*40.0,0.0,(uv.y-0.5)*40.0);\
         vec4 p=shadowProjection*(shadowModelView*vec4(world-cameraPosition,1.0));\
         ivec2 t=ivec2(floor((p.xy*0.5+0.5)*{side}.0));\
         bool lit=texelFetch(shadowtex0,t,0).r==1.0;\
         gl_FragColor=lit?vec4(0.0,0.0,1.0,1.0):texelFetch(shadowcolor0,t,0);"
        )
    };
    let sampler = if images {
        "uniform sampler2D texA;\n"
    } else {
        ""
    };
    add(
        "final.fsh",
        &format!(
            "#version 430 compatibility\n{settings}uniform mat4 shadowModelView;\
             uniform mat4 shadowProjection;uniform vec3 cameraPosition;\n\
             uniform sampler2D shadowtex0;uniform sampler2D shadowcolor0;\n{sampler}in vec2 uv;\n\
             void main(){{{shown}}}\n"
        ),
    );
    if images {
        add(
            "shaders.properties",
            "image.imgA = texA RGBA RGBA8 UNSIGNED_BYTE true false 4 4\n",
        );
    }
    let pack = sunrise_shaders::Pack::from_zip_bytes(
        "original-shadow-apart",
        zip.finish().unwrap().into_inner(),
    )
    .unwrap();
    let mut macros = sunrise_shaders::Macros::standard();
    let (properties, _) = sunrise_shaders::read_properties(&pack, &mut macros);
    let inputs = sunrise_shaders::GameInputs {
        terrain: Some(sunrise_shaders::GbuffersInputs {
            parts: None,
            item_id_declared: false,
            prepass_uv: false,
            far_depth: false,
            paged_maps: false,
            water_mask: false,
            water_patches: false,
            declarations: "layout(location=0)in vec4 fixture_position;\n".into(),
            body: "hz_Vertex=vec4(fixture_position.xyz,1.0);\
                   hz_Color=fixture_position.w>0.5?vec4(0.0,1.0,0.0,1.0):vec4(1.0,0.0,0.0,1.0);\
                   hz_MultiTexCoord0=vec4(0.0);hz_MultiTexCoord1=vec4(240.0);\
                   hz_MultiTexCoord2=vec4(240.0);hz_Normal=vec3(0.0,1.0,0.0);\n"
                .into(),
            attributes: vec![],
            after: String::new(),
            alpha_test: None,
        }),
        ..Default::default()
    };
    sunrise_shaders::load_post(&pack, "", &properties, &macros, &inputs)
}

/// A square of the world, `half` blocks to each side of (`x`, `z`), `y` up, seen from `camera`.
fn square(camera: DVec3, [x, y, z]: [f64; 3], half: f64, moves: bool) -> [[f32; 4]; 6] {
    [[-1, -1], [1, -1], [1, 1], [-1, -1], [1, 1], [-1, 1]].map(|[i, k]| {
        let p = DVec3::new(x + f64::from(i) * half, y, z + f64::from(k) * half) - camera;
        [
            p.x as f32,
            p.y as f32,
            p.z as f32,
            if moves { 1.0 } else { 0.0 },
        ]
    })
}

/// What a run of frames draws: the pictures, and how many solid sections each drew.
struct Run {
    pictures: Vec<Vec<[u8; 4]>>,
    sections: Vec<usize>,
}

/// `frames` frames of `pack` in `mode`, the camera at `camera(frame)`, over a 5 by 5 field of
/// sections with a square of shade each and one more square that moves (`mover(frame)`).
fn run(
    gpu: &Fixture,
    mode: ShadowMode,
    kind: Kind,
    frames: usize,
    camera: impl Fn(usize) -> DVec3,
    mover: impl Fn(usize) -> [f64; 3],
) -> Run {
    run_with(gpu, mode, kind, frames, camera, mover, |_| {})
}

/// [`run`], the pack built changed by `change` before its first frame.
fn run_with(
    gpu: &Fixture,
    mode: ShadowMode,
    kind: Kind,
    frames: usize,
    camera: impl Fn(usize) -> DVec3,
    mover: impl Fn(usize) -> [f64; 3],
    change: impl FnOnce(&mut PackPost),
) -> Run {
    set_shadow_mode(mode);
    const ATTRS: [wgpu::VertexAttribute; 1] = wgpu::vertex_attr_array![0=>Float32x4];
    let layouts = [Some(wgpu::VertexBufferLayout {
        array_stride: 16,
        step_mode: wgpu::VertexStepMode::Vertex,
        attributes: &ATTRS,
    })];
    let mut post = gpu.build_with_terrain(
        pack(kind),
        Some(Geometry {
            prepass: false,
            material_maps: false,
            buffers: &layouts,
            table: None,
            depth_write: true,
            atlas: None,
            ids: None,
            cull: false,
            pages: false,
        }),
    );
    assert!(post.has_shadow(), "{:?}", post.notes);
    change(&mut post);
    let hud = HudBatch::scratch(SIZE);
    let mut out = Run {
        pictures: Vec::new(),
        sections: Vec::new(),
    };
    for i in 0..frames {
        let at = camera(i);
        let frame = Frame {
            camera: at,
            ..fixture_frame(&hud)
        };
        let down = Mat4::perspective_rh(1.2, 1.0, 0.05, 256.0)
            * Mat4::look_to_rh(Vec3::ZERO, Vec3::NEG_Y, Vec3::Z);
        let lists = post.shadow_view(&frame, down);
        let mut solid = Vec::new();
        if let Some(lists) = &lists {
            for x in -2..=2 {
                for z in -2..=2 {
                    if lists.step.solid.holds((x, 0, z)) {
                        let centre = [f64::from(x) * 8.0, 6.0, f64::from(z) * 8.0];
                        solid.extend(square(at, centre, 1.5, false));
                    }
                }
            }
        }
        let moving = square(at, mover(i), 1.0, true);
        let buffer = |contents: &[[f32; 4]]| {
            gpu.device
                .create_buffer_init(&wgpu::util::BufferInitDescriptor {
                    label: None,
                    contents: bytemuck::cast_slice(contents),
                    usage: wgpu::BufferUsages::VERTEX,
                })
        };
        let (count, solid) = (
            solid.len() as u32,
            buffer(&[&solid[..], &[[0.0; 4]]].concat()),
        );
        let moving = buffer(&moving);
        out.sections.push(count as usize / 6);
        out.pictures.push(gpu.render_as(
            &mut post,
            SIZE,
            &mut |rp, list, _, _| match list {
                TerrainList::ShadowSolid if lists.is_some() => {
                    rp.set_vertex_buffer(0, solid.slice(..));
                    rp.draw(0..count, 0..1);
                }
                TerrainList::ShadowTranslucent if lists.is_some() => {
                    rp.set_vertex_buffer(0, moving.slice(..));
                    rp.draw(0..6, 0..1);
                }
                _ => {}
            },
            &frame,
        ));
    }
    set_shadow_mode(ShadowMode::Auto);
    out
}

fn walking(i: usize) -> DVec3 {
    // 4.3 blocks a second at 60 frames a second, on both axes.
    DVec3::new(0.071 * i as f64, HEIGHT, 0.043 * i as f64)
}

fn moving(i: usize) -> [f64; 3] {
    [4.0 + 0.25 * i as f64, 6.0, 4.0]
}

/// How many pixels of `a` and `b` differ.
fn differ(a: &[[u8; 4]], b: &[[u8; 4]]) -> usize {
    a.iter().zip(b).filter(|(a, b)| a != b).count()
}

/// Where the green square's pixels are centred, in blocks along x.
fn mover_x(picture: &[[u8; 4]]) -> f64 {
    let green = picture
        .iter()
        .enumerate()
        .filter(|(_, p)| p[1] > 200)
        .map(|(i, _)| (i % SIZE[0] as usize) as f64 + 0.5);
    let (sum, count) = green.fold((0.0, 0), |(s, n), x| (s + x, n + 1));
    assert!(count > 0, "the mover's shadow is drawn");
    (sum / f64::from(count) / f64::from(SIZE[0]) - 0.5) * 40.0
}

/// The shadow of what moves is where it is in every frame, and terrain's where the whole map has
/// it, though each frame draws about half of terrain; with Starling's every second frame it
/// stands still in every other one.
#[test]
#[ignore = "daily"]
fn what_moves_shades_where_it_is_in_every_frame() {
    let _gpu = crate::gfx::test_gpu::lock();
    let Some(gpu) = Fixture::new() else { return };
    for kind in [Kind::Plain, Kind::Uncleared, Kind::Large] {
        moving_shadow(&gpu, kind);
    }
}

fn moving_shadow(gpu: &Fixture, kind: Kind) {
    const FRAMES: usize = 24;
    let every = run(gpu, ShadowMode::Every, kind, FRAMES, walking, moving);
    let half = run(gpu, ShadowMode::Half, kind, FRAMES, walking, moving);
    let apart = run(gpu, ShadowMode::Apart, kind, FRAMES, walking, moving);
    let steps = |r: &Run| -> Vec<f64> {
        let at: Vec<f64> = r.pictures.iter().map(|p| mover_x(p)).collect();
        at.windows(2).map(|w| w[1] - w[0]).collect()
    };
    eprintln!("sections: every {:?}", every.sections);
    eprintln!("sections: half  {:?}", half.sections);
    eprintln!("sections: apart {:?}", apart.sections);
    eprintln!("steps: every {:.2?}", steps(&every));
    eprintln!("steps: half  {:.2?}", steps(&half));
    eprintln!("steps: apart {:.2?}", steps(&apart));
    for i in 0..FRAMES {
        let wrong = differ(&every.pictures[i], &apart.pictures[i]);
        // The map moves by whole texels, so only rounding at a texel's edge may differ.
        assert!(
            wrong <= every.pictures[i].len() / 100,
            "frame {i}: {wrong} pixels are not the whole map's"
        );
    }
    let still = |r: &Run| steps(r).iter().filter(|s| s.abs() < 0.05).count();
    assert_eq!(still(&every), still(&apart));
    assert!(still(&half) >= FRAMES / 2 - 1, "{:?}", steps(&half));
    if kind == Kind::Large {
        // One map: drawn whole every second frame, what moves in every one.
        assert_eq!(apart.sections, half.sections);
        return;
    }
    // The first frame draws all of terrain, the others a part.
    assert_eq!(apart.sections[0], 25);
    assert!(
        (apart.sections[1..].iter()).all(|&n| (12..=13).contains(&n)),
        "{:?}",
        apart.sections
    );
}

/// A jump (a teleport, `/time set`) draws all of terrain at once: no frame shows the old map.
#[test]
#[ignore = "daily"]
fn a_jump_draws_the_terrain_whole_at_once() {
    let _gpu = crate::gfx::test_gpu::lock();
    let Some(gpu) = Fixture::new() else { return };
    let camera = |i: usize| DVec3::new(if i < 5 { 0.0 } else { 12.0 }, HEIGHT, 0.0);
    let every = run(&gpu, ShadowMode::Every, Kind::Plain, 9, camera, moving);
    let apart = run(&gpu, ShadowMode::Apart, Kind::Plain, 9, camera, moving);
    eprintln!("sections: {:?}", apart.sections);
    assert_eq!(apart.sections[5], 25);
    for i in 0..9 {
        let wrong = differ(&every.pictures[i], &apart.pictures[i]);
        assert!(wrong <= every.pictures[i].len() / 100, "frame {i}: {wrong}");
    }
}

/// A pack that fills an image of its own in the shadow pass has it every frame: such an image
/// starts each frame empty, so a frame without the pass read nothing from it.
#[test]
#[ignore = "daily"]
fn a_packs_image_filled_by_the_shadow_pass_is_there_every_frame() {
    let _gpu = crate::gfx::test_gpu::lock();
    let features = wgpu::Features::TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES;
    let Some(gpu) = Fixture::with_features(features) else {
        return;
    };
    let red = |r: Run| -> Vec<u8> { r.pictures.iter().map(|p| p[0][0]).collect() };
    // As Starling had it: every other frame lights with an empty image.
    let before = red(run_with(
        &gpu,
        ShadowMode::Half,
        Kind::Images,
        6,
        walking,
        moving,
        |post| post.shadow_fills_images = false,
    ));
    eprintln!("before: {before:?}");
    assert_eq!(before, [255, 0, 255, 0, 255, 0]);
    for mode in [ShadowMode::Every, ShadowMode::Half, ShadowMode::Apart] {
        let red = red(run(&gpu, mode, Kind::Images, 6, walking, moving));
        eprintln!("{mode:?}: {red:?}");
        assert!(red.iter().all(|&v| v == 255), "{mode:?}: {red:?}");
    }
}

/// Dynamic Resolution's change of size leaves the GPU to finish the frames it has: making the
/// pack's buffers again takes a fraction of what waiting for it would add.
#[test]
#[ignore = "daily"]
fn a_change_of_size_does_not_wait_for_the_gpu() {
    let _gpu = crate::gfx::test_gpu::lock();
    let Some(gpu) = Fixture::new() else { return };
    let mut post = gpu.build_with_terrain(pack(Kind::Plain), None);
    gpu.render(&mut post, [64, 64]);
    let target = gpu.device.create_texture(&wgpu::TextureDescriptor {
        label: None,
        size: wgpu::Extent3d {
            width: 2048,
            height: 2048,
            depth_or_array_layers: 1,
        },
        mip_level_count: 1,
        sample_count: 1,
        dimension: wgpu::TextureDimension::D2,
        format: wgpu::TextureFormat::Rgba16Float,
        usage: wgpu::TextureUsages::RENDER_ATTACHMENT,
        view_formats: &[],
    });
    let view = target.create_view(&Default::default());
    let mut encoder = gpu.device.create_command_encoder(&Default::default());
    for _ in 0..200 {
        encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
            color_attachments: &[Some(wgpu::RenderPassColorAttachment {
                view: &view,
                depth_slice: None,
                resolve_target: None,
                ops: wgpu::Operations {
                    load: wgpu::LoadOp::Clear(wgpu::Color::RED),
                    store: wgpu::StoreOp::Store,
                },
            })],
            ..Default::default()
        });
    }
    gpu.queue.submit([encoder.finish()]);
    let start = std::time::Instant::now();
    post.resize(
        &gpu.device,
        [96, 96],
        &std::sync::atomic::AtomicBool::new(false),
        super::super::in_flight::poll_live,
    )
    .unwrap();
    let resized = start.elapsed();
    gpu.device
        .poll(wgpu::PollType::wait_indefinitely())
        .unwrap();
    let idle = start.elapsed() - resized;
    eprintln!("made again in {resized:.2?}; the GPU was busy {idle:.2?} more");
    assert!(resized < idle, "{resized:?} {idle:?}");
}

/// Turning the camera keeps to the parts: the wider view a map is drawn for takes the turn in,
/// and only its sudden start may draw the terrain whole. A flick draws each frame's own view.
#[test]
#[ignore = "daily"]
fn a_turn_does_not_draw_the_terrain_whole_over_and_over() {
    let _gpu = crate::gfx::test_gpu::lock();
    let Some(gpu) = Fixture::new() else { return };
    let hud = HudBatch::scratch(SIZE);
    for (speed, most) in [(0.5f32, 3), (2.0, 3), (4.0, 3), (12.0, 180)] {
        set_shadow_mode(ShadowMode::Apart);
        let mut post = gpu.build_with_terrain(pack(Kind::Plain), None);
        // Without the game's geometry the pack draws no terrain: the steps alone are asked for.
        post.shadow_apart = true;
        let mut whole = 0;
        for i in 0..240 {
            let yaw = (speed * (i as f32 - 60.0).max(0.0)).to_radians();
            let look = Vec3::new(-yaw.sin(), -0.3, yaw.cos()).normalize();
            let view = Mat4::perspective_rh(1.22, 2.2, 0.05, 512.0)
                * Mat4::look_to_rh(Vec3::ZERO, look, Vec3::Y);
            let frame = Frame {
                camera: DVec3::new(0.5, 80.0, 0.5),
                ..fixture_frame(&hud)
            };
            let step = post.shadow_step(&frame_view(&frame), view).unwrap();
            whole += u32::from(step.solid == SolidPart::All);
            // Drawn: the next frame goes on from it.
            post.shadow_parts.drawn_for_test();
        }
        eprintln!("{speed} degrees a frame: {whole} whole maps in 240 frames");
        assert!(whole <= most, "{speed}: {whole}");
    }
    set_shadow_mode(ShadowMode::Auto);
}
