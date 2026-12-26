# Recorrido · corrida 16 · Absolute-LR-0.9.3-lr.16-arm64.apk
Performing Streamed Install
Success
03:57:43 captura 1-inicio
03:57:52 captura 2-shaders
03:57:55 captura 3-ajustes
03:57:59 captura 4-graficos
03:58:22 captura 5-preparar
abierta: proceso 5456
## Caídas
## Registro del juego
/sdcard/AbsoluteLR/logs:
latest.log
== /sdcard/AbsoluteLR/logs/latest.log
[03:58:09] [unnamed/INFO]: Starling 0.9.3-lr.16 (Sunrise 0.1.0)
[03:58:09] [unnamed/INFO]: Sunrise: Android, game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files, arguments ["--resources", "/data/user/0/dev.absolutelr.game/files/resources"], environment []
[03:58:09] [unnamed/INFO]: Sunrise: Starling Visuals put in /storage/emulated/0/AbsoluteLR/shaderpacks
[03:58:09] [unnamed/INFO]: Sunrise: first start on a low tier device: render distance 6, resolution 100%
[03:58:09] [Narrator/ERROR]: Error while loading the narrator: Unsupported platform android
[03:58:09] [unnamed/ERROR]: Sunrise: /data/user/0/dev.absolutelr.game/files/resources: No such file or directory (os error 2)
[03:58:09] [load-panorama/WARN]: Sunrise: no title panorama (layer 0 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2); layer 1 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2)); prepare the game again in the launcher (or run sunrise-prepare panorama)
[03:58:09] [unnamed/WARN]: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
[03:58:10] [unnamed/WARN]: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
[03:58:10] [unnamed/INFO]: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
[03:58:10] [unnamed/WARN]: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
[03:58:10] [unnamed/INFO]: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
[03:58:10] [unnamed/INFO]: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
[03:58:10] [unnamed/INFO]: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
[03:58:10] [unnamed/INFO]: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
[03:58:10] [unnamed/WARN]: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
[03:58:10] [unnamed/WARN]: [wgpu_core::instance] DownlevelCapabilities {
    flags: DownlevelFlags(
        COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
    ),
    limits: DownlevelLimits,
    shader_model: Sm5,
}
[03:58:10] [unnamed/INFO]: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 287 MiB, address space 31789 MiB, device 5836 of 7947 MiB free
[03:58:10] [unnamed/WARN]: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
[03:58:10] [setup-skin/INFO]: Android control atlas: 0 original textures (root ResourceSource("Directory"), defaults ResourceSource("Directory"))
[03:58:11] [unnamed/INFO]: Sunrise: loading the title artwork after 2064 ms
[03:58:11] [unnamed/INFO]: Title panorama: uploading 1px faces (source 1px)
[03:58:12] [unnamed/INFO]: Sunrise: loading screen shown after 2852 ms
== /sdcard/AbsoluteLR/logs/launcher/latest.log
## logcat
12-26 03:57:30.289  4406  4471 I starling: Starling's launcher: game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files
12-26 03:57:31.026  4406  4471 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-26 03:57:31.053  4406  4471 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-26 03:57:31.072  4406  4471 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-26 03:57:31.119  4406  4471 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-26 03:57:31.125  4406  4471 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-26 03:57:31.215  4406  4471 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-26 03:57:31.231  4406  4471 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-26 03:57:31.248  4406  4471 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-26 03:57:31.283  4406  4471 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-26 03:57:31.283  4406  4471 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-26 03:57:31.288  4406  4471 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-26 03:57:31.288  4406  4471 W starling:     flags: DownlevelFlags(
12-26 03:57:31.288  4406  4471 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-26 03:57:31.288  4406  4471 W starling:     ),
12-26 03:57:31.288  4406  4471 W starling:     limits: DownlevelLimits,
12-26 03:57:31.288  4406  4471 W starling:     shader_model: Sm5,
12-26 03:57:31.288  4406  4471 W starling: }
12-26 03:57:31.333  4406  4471 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 220 MiB, address space 31641 MiB, device 5958 of 7947 MiB free
12-26 03:57:31.356  4406  4471 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-26 03:58:09.106  5456  5501 I starling: Starling 0.9.3-lr.16 (Sunrise 0.1.0)
12-26 03:58:09.130  5456  5501 I starling: Sunrise: Android, game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files, arguments ["--resources", "/data/user/0/dev.absolutelr.game/files/resources"], environment []
12-26 03:58:09.141  5456  5501 I starling: Sunrise: Starling Visuals put in /storage/emulated/0/AbsoluteLR/shaderpacks
12-26 03:58:09.255  5456  5501 I starling: Sunrise: first start on a low tier device: render distance 6, resolution 100%
12-26 03:58:09.403  5456  5520 E starling: Error while loading the narrator: Unsupported platform android
12-26 03:58:09.566  5456  5501 E starling: Sunrise: /data/user/0/dev.absolutelr.game/files/resources: No such file or directory (os error 2)
12-26 03:58:09.800  5456  5542 W starling: Sunrise: no title panorama (layer 0 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2); layer 1 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2)); prepare the game again in the launcher (or run sunrise-prepare panorama)
12-26 03:58:09.988  5456  5501 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-26 03:58:10.058  5456  5501 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-26 03:58:10.073  5456  5501 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-26 03:58:10.168  5456  5501 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-26 03:58:10.185  5456  5501 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-26 03:58:10.262  5456  5501 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-26 03:58:10.289  5456  5501 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-26 03:58:10.294  5456  5501 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-26 03:58:10.311  5456  5501 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-26 03:58:10.311  5456  5501 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-26 03:58:10.312  5456  5501 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-26 03:58:10.312  5456  5501 W starling:     flags: DownlevelFlags(
12-26 03:58:10.312  5456  5501 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-26 03:58:10.312  5456  5501 W starling:     ),
12-26 03:58:10.312  5456  5501 W starling:     limits: DownlevelLimits,
12-26 03:58:10.312  5456  5501 W starling:     shader_model: Sm5,
12-26 03:58:10.312  5456  5501 W starling: }
12-26 03:58:10.372  5456  5501 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 287 MiB, address space 31789 MiB, device 5836 of 7947 MiB free
12-26 03:58:10.400  5456  5501 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-26 03:58:10.687  5456  5533 I starling: Android control atlas: 0 original textures (root ResourceSource("Directory"), defaults ResourceSource("Directory"))
12-26 03:58:11.230  5456  5501 I starling: Sunrise: loading the title artwork after 2064 ms
12-26 03:58:11.892  5456  5501 I starling: Title panorama: uploading 1px faces (source 1px)
12-26 03:58:12.017  5456  5501 I starling: Sunrise: loading screen shown after 2852 ms
