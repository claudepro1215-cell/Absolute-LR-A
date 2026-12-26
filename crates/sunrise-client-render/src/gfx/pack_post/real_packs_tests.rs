//! Absolute LR: packs as players have them, on a GPU: every profile built as the game builds it and
//! drawn, what the device refused, and how long a frame of the pack's own passes takes.
//!
//! ```text
//! ABSOLUTE_PACKS=DIR cargo test -p sunrise-client-render --lib real_packs_draw -- --ignored --nocapture
//!   ABSOLUTE_PACK=NAME    only this pack
//!   ABSOLUTE_PROFILE=NAME only this profile
//!   ABSOLUTE_SET=A=1,B=x  options changed over it
//!   ABSOLUTE_SIZE=WxH     the picture (default 640x360)
//!   ABSOLUTE_HALF=1|2     half precision for terrain or for every program
//!   ABSOLUTE_SHADOWS=apart|every|half  how the shadow map is drawn
//!   ABSOLUTE_OUT=DIR      keeps each picture as a PNG
//! ```
use super::*;
use crate::gfx::pack_atlas::{TerrainDraws, deviceless_game_inputs};
use crate::hud::HudBatch;
use sunrise_shaders::{Macros, Pack, Values};
use wgpu::TextureFormat as T;

fn var(name: &str) -> Option<String> {
    std::env::var(name).ok().filter(|v| !v.is_empty())
}

#[test]
#[ignore = "needs shader packs (ABSOLUTE_PACKS)"]
fn real_packs_draw() {
    let Some(folder) = var("ABSOLUTE_PACKS") else {
        return;
    };
    let _gpu = crate::gfx::test_gpu::lock();
    let adapter = crate::gfx::test_gpu::adapter().expect("a GPU");
    let size: [u32; 2] = var("ABSOLUTE_SIZE")
        .and_then(|s| {
            let (w, h) = s.split_once('x')?;
            Some([w.parse().ok()?, h.parse().ok()?])
        })
        .unwrap_or([640, 360]);
    let shadows = var("ABSOLUTE_SHADOWS").map(|m| ShadowMode::parse(&m).expect("a shadow mode"));
    set_shadow_mode(shadows.unwrap_or_default());
    set_half(var("ABSOLUTE_HALF").map_or(0, |v| v.parse().unwrap()));
    // The device a phone gives: 30 varyings where it takes 124 fragment input components, the
    // 16 samplers a stage of Adreno's driver takes, and the features the game asks for.
    let (device, queue) = pollster::block_on(adapter.request_device(&wgpu::DeviceDescriptor {
        required_features: adapter.features()
            & (wgpu::Features::TEXTURE_FORMAT_16BIT_NORM
                | wgpu::Features::TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES
                | wgpu::Features::RG11B10UFLOAT_RENDERABLE
                | wgpu::Features::SUBGROUP
                | wgpu::Features::SUBGROUP_BARRIER
                | wgpu::Features::VERTEX_WRITABLE_STORAGE
                | wgpu::Features::CLEAR_TEXTURE
                | wgpu::Features::TEXTURE_ATOMIC
                | wgpu::Features::DEPTH_CLIP_CONTROL
                | wgpu::Features::FLOAT32_FILTERABLE),
        required_limits: wgpu::Limits {
            max_inter_stage_shader_variables: 30,
            max_samplers_per_shader_stage: 16,
            ..adapter.limits()
        },
        ..Default::default()
    }))
    .expect("a device");
    let mut packs: Vec<_> = std::fs::read_dir(folder)
        .unwrap()
        .flatten()
        .filter(|e| e.path().join("shaders").is_dir())
        .map(|e| (e.file_name().to_string_lossy().into_owned(), e.path()))
        .filter(|(name, _)| var("ABSOLUTE_PACK").is_none_or(|only| only == *name))
        .collect();
    packs.sort();
    for (name, path) in packs {
        let read = |values: Option<Values>| {
            let mut pack = Pack::open(&path).unwrap();
            pack.set_values(values.unwrap_or_default());
            let mut macros = Macros::standard();
            macros.define_renderer(4);
            macros.set_identity(sunrise_shaders::asks_for_identity(&pack, &[]).is_some());
            let properties = sunrise_shaders::read_properties(&pack, &mut macros).0;
            (pack, macros, properties)
        };
        let (pack, _, properties) = read(None);
        let profiles = Values::profiles_by_cost(&properties, &sunrise_shaders::options(&pack));
        let wanted = std::iter::once(String::new()).chain(profiles.into_iter().map(|p| p.0));
        for profile in wanted.filter(|p| var("ABSOLUTE_PROFILE").is_none_or(|only| only == *p)) {
            let mut values = Values::profile(&properties, &profile).unwrap_or_default();
            values.parse_list(&var("ABSOLUTE_SET").unwrap_or_default());
            let (pack, macros, properties) = read(Some(values));
            let folder = sunrise_shaders::dimension_folder(&pack, 0);
            let mut inputs = deviceless_game_inputs(true, TerrainDraws::Pages);
            inputs.interface_limits = crate::core_shader::interface_limits(&device.limits());
            let post = sunrise_shaders::load_post(&pack, &folder, &properties, &macros, &inputs);
            let refused: Vec<String> = post.skipped.iter().map(|s| s.name.clone()).collect();
            let line = draw(
                &device,
                &queue,
                &adapter,
                post,
                size,
                &format!("{name}-{profile}"),
            );
            println!("REAL {name} | {profile} | untranslated {refused:?} | {line}");
        }
    }
}

fn target(device: &wgpu::Device, [width, height]: [u32; 2], format: T) -> wgpu::TextureView {
    device
        .create_texture(&wgpu::TextureDescriptor {
            label: Some("real pack input"),
            size: wgpu::Extent3d {
                width,
                height,
                depth_or_array_layers: 1,
            },
            mip_level_count: 1,
            sample_count: 1,
            dimension: wgpu::TextureDimension::D2,
            format,
            usage: wgpu::TextureUsages::RENDER_ATTACHMENT
                | wgpu::TextureUsages::TEXTURE_BINDING
                | wgpu::TextureUsages::COPY_SRC,
            view_formats: &[],
        })
        .create_view(&Default::default())
}

/// Builds the pack and draws some frames of it over a plain world: how many programs run, what the
/// device refused, the median frame and the picture's mean colour.
fn draw(
    device: &wgpu::Device,
    queue: &wgpu::Queue,
    adapter: &wgpu::Adapter,
    post: sunrise_shaders::Post,
    size: [u32; 2],
    name: &str,
) -> String {
    let atlas = target(device, [1024, 1024], T::Rgba8Unorm);
    let buffers = crate::gfx::shader_pack::pack_terrain_buffers();
    let draws = TerrainDraws::Pages;
    let started = std::time::Instant::now();
    let built = PackPost::new(
        device,
        queue,
        adapter,
        post,
        T::Rgba8Unorm,
        World {
            atlas: Some((atlas, [1024, 1024])),
            material_maps: None,
            lightmap: target(device, [16, 16], T::Rgba8Unorm),
            terrain: Some(Geometry {
                buffers: &buffers[..crate::gfx::shader_pack::terrain_buffer_count(draws)],
                table: None,
                depth_write: true,
                atlas: None,
                material_maps: true,
                ids: None,
                cull: true,
                prepass: false,
                pages: draws.reads_pages(),
            }),
            block_ids: &[],
            sprite_rects: &[],
            celestial: None,
            gui_size: [1, 1],
            clouds: None,
            weather: false,
            hand: false,
        },
        &Default::default(),
    );
    let mut post = match built {
        Ok(post) => post,
        Err(refused) => return format!("REFUSED: {} {:?}", refused.reason, refused.notes),
    };
    let built_ms = started.elapsed().as_millis();
    let (programs, notes) = post.report();
    let refused: Vec<&String> = notes.iter().filter(|n| n.contains("skipped")).collect();
    let (colour, depth) = (
        target(device, size, T::Rgba8Unorm),
        target(device, size, T::Depth32Float),
    );
    let mut encoder = device.create_command_encoder(&Default::default());
    encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
        color_attachments: &[Some(wgpu::RenderPassColorAttachment {
            view: &colour,
            resolve_target: None,
            depth_slice: None,
            ops: wgpu::Operations {
                load: wgpu::LoadOp::Clear(wgpu::Color {
                    r: 0.4,
                    g: 0.5,
                    b: 0.3,
                    a: 1.0,
                }),
                store: wgpu::StoreOp::Store,
            },
        })],
        depth_stencil_attachment: Some(wgpu::RenderPassDepthStencilAttachment {
            view: &depth,
            depth_ops: Some(wgpu::Operations {
                load: wgpu::LoadOp::Clear(0.004),
                store: wgpu::StoreOp::Store,
            }),
            stencil_ops: None,
        }),
        ..Default::default()
    });
    queue.submit([encoder.finish()]);
    let hud = HudBatch::scratch(size);
    let frame = super::world_target_tests::frame(&hud);
    let screen = target(device, size, T::Rgba8Unorm);
    let mut times = Vec::new();
    for _ in 0..9 {
        device.poll(wgpu::PollType::wait_indefinitely()).unwrap();
        let start = std::time::Instant::now();
        let down = glam::Mat4::perspective_rh(1.2, 1.7, 0.05, 256.0)
            * glam::Mat4::look_to_rh(glam::Vec3::ZERO, glam::Vec3::NEG_Y, glam::Vec3::Z);
        post.shadow_view(&frame, down);
        let mut encoder = device.create_command_encoder(&Default::default());
        let ran = post.run(
            device,
            queue,
            &mut encoder,
            &colour,
            &depth,
            &screen,
            &frame,
            &Default::default(),
            Default::default(),
            size,
            size,
            &[],
            &mut |_, _, _, _| {},
            Default::default(),
            |_, _| false,
            &std::sync::atomic::AtomicBool::new(false),
            super::super::in_flight::poll_live,
        );
        if let Err(e) = ran {
            return format!("NOT DRAWN: {e}");
        }
        queue.submit([encoder.finish()]);
        device.poll(wgpu::PollType::wait_indefinitely()).unwrap();
        times.push(start.elapsed().as_secs_f64() * 1000.0);
    }
    times[2..].sort_by(f64::total_cmp);
    let median = times[2 + (times.len() - 2) / 2];
    let rgba = read_back(device, queue, &screen, size);
    if let Some(out) = var("ABSOLUTE_OUT") {
        let file = std::fs::File::create(format!("{out}/{name}.png")).unwrap();
        let mut png = png::Encoder::new(file, size[0], size[1]);
        png.set_color(png::ColorType::Rgba);
        png.write_header().unwrap().write_image_data(&rgba).unwrap();
    }
    let pixels = u64::from(size[0] * size[1]);
    let mean: Vec<u64> = (0..3)
        .map(|c| {
            rgba.iter()
                .skip(c)
                .step_by(4)
                .map(|&v| u64::from(v))
                .sum::<u64>()
                / pixels
        })
        .collect();
    let shadows = if post.has_shadow() {
        format!(
            "shadow map {} (terrain apart {}, fills images {})",
            post.shadow_targets.as_ref().map_or(0, |t| t.size),
            post.shadow_apart,
            post.shadow_fills_images
        )
    } else {
        "no shadows".into()
    };
    format!(
        "{} programs | {shadows} | built {built_ms} ms | frame {median:.1} ms | mean {mean:?} | device refused {refused:?}",
        programs.len()
    )
}

fn read_back(
    device: &wgpu::Device,
    queue: &wgpu::Queue,
    screen: &wgpu::TextureView,
    size: [u32; 2],
) -> Vec<u8> {
    let stride = (size[0] * 4).next_multiple_of(wgpu::COPY_BYTES_PER_ROW_ALIGNMENT);
    let read = device.create_buffer(&wgpu::BufferDescriptor {
        label: None,
        size: u64::from(stride * size[1]),
        usage: wgpu::BufferUsages::COPY_DST | wgpu::BufferUsages::MAP_READ,
        mapped_at_creation: false,
    });
    let mut encoder = device.create_command_encoder(&Default::default());
    encoder.copy_texture_to_buffer(
        screen.texture().as_image_copy(),
        wgpu::TexelCopyBufferInfo {
            buffer: &read,
            layout: wgpu::TexelCopyBufferLayout {
                offset: 0,
                bytes_per_row: Some(stride),
                rows_per_image: None,
            },
        },
        screen.texture().size(),
    );
    queue.submit([encoder.finish()]);
    read.slice(..).map_async(wgpu::MapMode::Read, |_| {});
    device.poll(wgpu::PollType::wait_indefinitely()).unwrap();
    read.slice(..)
        .get_mapped_range()
        .unwrap()
        .chunks_exact(stride as usize)
        .flat_map(|row| row[..size[0] as usize * 4].to_vec())
        .collect()
}
