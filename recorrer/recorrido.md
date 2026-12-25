# Recorrido · corrida 6 · Absolute-LR-0.9.3-lr.4-arm64-release.apk
Performing Streamed Install
Success
21:50:42 captura 1-inicio
21:50:47 captura 2-shaders
21:50:50 captura 3-biblioteca
21:50:52 captura 4-ajustes
21:50:55 captura 5-ajustes-abajo
21:51:08 captura 6-preparar-1
21:51:16 captura 6-preparar-2
21:51:25 captura 6-preparar-3
21:51:33 captura 6-preparar-4
21:51:41 captura 6-preparar-5
abierta: proceso 4631
## Caídas
## Registro del juego
== /sdcard/AbsoluteLR/logs/latest.log
== /sdcard/AbsoluteLR/logs/launcher/latest.log
## logcat
12-25 21:50:29.466  4631  4686 I starling: Starling's launcher: game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files
12-25 21:50:30.048  4631  4686 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-25 21:50:30.100  4631  4686 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-25 21:50:30.150  4631  4686 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 21:50:30.339  4631  4686 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-25 21:50:30.348  4631  4686 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 21:50:30.394  4631  4686 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 21:50:30.405  4631  4686 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 21:50:30.407  4631  4686 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 21:50:30.418  4631  4686 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 21:50:30.418  4631  4686 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 21:50:30.420  4631  4686 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 21:50:30.420  4631  4686 W starling:     flags: DownlevelFlags(
12-25 21:50:30.420  4631  4686 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 21:50:30.420  4631  4686 W starling:     ),
12-25 21:50:30.420  4631  4686 W starling:     limits: DownlevelLimits,
12-25 21:50:30.420  4631  4686 W starling:     shader_model: Sm5,
12-25 21:50:30.421  4631  4686 W starling: }
12-25 21:50:30.468  4631  4686 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 217 MiB, address space 31486 MiB, device 5855 of 7947 MiB free
12-25 21:50:30.513  4631  4686 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
