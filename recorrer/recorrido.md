# Recorrido · corrida 7 · Absolute-LR-0.9.3-lr.4-arm64-release.apk
Performing Streamed Install
Success
21:55:07 captura 1-preparar-1
21:55:15 captura 1-preparar-2
21:55:24 captura 1-preparar-3
21:55:32 captura 1-preparar-4
abierta: proceso 5047
## Caídas
## Registro del juego
/sdcard/AbsoluteLR/logs:
latest.log
== /sdcard/AbsoluteLR/logs/latest.log
[21:54:59] [unnamed/INFO]: Starling 0.9.3-lr.4 (Sunrise 0.1.0)
[21:54:59] [unnamed/INFO]: Sunrise: Android, game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files, arguments ["--resources", "/data/user/0/dev.absolutelr.game/files/resources"], environment []
[21:54:59] [unnamed/INFO]: Sunrise: Starling Visuals put in /storage/emulated/0/AbsoluteLR/shaderpacks
[21:54:59] [bedrock touch/INFO]: Sunrise: Bedrock's touch buttons not fetched: /data/user/0/dev.absolutelr.game/files/resources holds no resources
[21:54:59] [unnamed/INFO]: Sunrise: first start on a low tier device: render distance 6, resolution 100%
[21:55:00] [Narrator/ERROR]: Error while loading the narrator: Unsupported platform android
[21:55:00] [unnamed/ERROR]: Sunrise: /data/user/0/dev.absolutelr.game/files/resources: No such file or directory (os error 2)
[21:55:00] [load-panorama/WARN]: Sunrise: no title panorama (layer 0 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2); layer 1 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2)); prepare the game again in the launcher (or run sunrise-prepare panorama)
[21:55:00] [unnamed/WARN]: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
[21:55:00] [unnamed/WARN]: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
[21:55:00] [unnamed/INFO]: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
[21:55:00] [unnamed/WARN]: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
[21:55:00] [unnamed/INFO]: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
[21:55:00] [unnamed/INFO]: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
[21:55:00] [unnamed/INFO]: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
[21:55:00] [unnamed/INFO]: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
[21:55:00] [unnamed/WARN]: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
[21:55:00] [unnamed/WARN]: [wgpu_core::instance] DownlevelCapabilities {
    flags: DownlevelFlags(
        COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
    ),
    limits: DownlevelLimits,
    shader_model: Sm5,
}
[21:55:00] [unnamed/INFO]: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 296 MiB, address space 31746 MiB, device 5819 of 7947 MiB free
[21:55:01] [unnamed/WARN]: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
[21:55:01] [setup-skin/INFO]: Android control atlas: 0 original textures (root ResourceSource("Directory"), defaults ResourceSource("Directory"))
[21:55:01] [unnamed/INFO]: Sunrise: loading the title artwork after 1921 ms
[21:55:02] [unnamed/INFO]: Title panorama: uploading 1px faces (source 1px)
[21:55:02] [unnamed/INFO]: Sunrise: loading screen shown after 2596 ms
== /sdcard/AbsoluteLR/logs/launcher/latest.log
## logcat
12-25 21:54:38.076  4212  4293 I starling: Starling's launcher: game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files
12-25 21:54:38.956  4212  4293 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-25 21:54:38.982  4212  4293 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-25 21:54:39.003  4212  4293 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 21:54:39.068  4212  4293 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-25 21:54:39.073  4212  4293 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 21:54:39.148  4212  4293 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 21:54:39.158  4212  4293 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 21:54:39.163  4212  4293 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 21:54:39.174  4212  4293 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 21:54:39.174  4212  4293 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 21:54:39.175  4212  4293 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 21:54:39.175  4212  4293 W starling:     flags: DownlevelFlags(
12-25 21:54:39.175  4212  4293 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 21:54:39.175  4212  4293 W starling:     ),
12-25 21:54:39.175  4212  4293 W starling:     limits: DownlevelLimits,
12-25 21:54:39.175  4212  4293 W starling:     shader_model: Sm5,
12-25 21:54:39.175  4212  4293 W starling: }
12-25 21:54:39.264  4212  4293 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 220 MiB, address space 31621 MiB, device 5943 of 7947 MiB free
12-25 21:54:39.299  4212  4293 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 21:54:59.801  5047  5081 I starling: Starling 0.9.3-lr.4 (Sunrise 0.1.0)
12-25 21:54:59.818  5047  5081 I starling: Sunrise: Android, game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files, arguments ["--resources", "/data/user/0/dev.absolutelr.game/files/resources"], environment []
12-25 21:54:59.839  5047  5081 I starling: Sunrise: Starling Visuals put in /storage/emulated/0/AbsoluteLR/shaderpacks
12-25 21:54:59.872  5047  5098 I starling: Sunrise: Bedrock's touch buttons not fetched: /data/user/0/dev.absolutelr.game/files/resources holds no resources
12-25 21:54:59.925  5047  5081 I starling: Sunrise: first start on a low tier device: render distance 6, resolution 100%
12-25 21:55:00.078  5047  5117 E starling: Error while loading the narrator: Unsupported platform android
12-25 21:55:00.167  5047  5081 E starling: Sunrise: /data/user/0/dev.absolutelr.game/files/resources: No such file or directory (os error 2)
12-25 21:55:00.271  5047  5127 W starling: Sunrise: no title panorama (layer 0 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2); layer 1 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2)); prepare the game again in the launcher (or run sunrise-prepare panorama)
12-25 21:55:00.638  5047  5081 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-25 21:55:00.711  5047  5081 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-25 21:55:00.722  5047  5081 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 21:55:00.783  5047  5081 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-25 21:55:00.789  5047  5081 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 21:55:00.844  5047  5081 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 21:55:00.853  5047  5081 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 21:55:00.855  5047  5081 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 21:55:00.861  5047  5081 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 21:55:00.861  5047  5081 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 21:55:00.862  5047  5081 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 21:55:00.862  5047  5081 W starling:     flags: DownlevelFlags(
12-25 21:55:00.862  5047  5081 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 21:55:00.862  5047  5081 W starling:     ),
12-25 21:55:00.862  5047  5081 W starling:     limits: DownlevelLimits,
12-25 21:55:00.862  5047  5081 W starling:     shader_model: Sm5,
12-25 21:55:00.862  5047  5081 W starling: }
12-25 21:55:00.964  5047  5081 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 296 MiB, address space 31746 MiB, device 5819 of 7947 MiB free
12-25 21:55:01.025  5047  5081 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 21:55:01.106  5047  5124 I starling: Android control atlas: 0 original textures (root ResourceSource("Directory"), defaults ResourceSource("Directory"))
12-25 21:55:01.782  5047  5081 I starling: Sunrise: loading the title artwork after 1921 ms
12-25 21:55:02.359  5047  5081 I starling: Title panorama: uploading 1px faces (source 1px)
12-25 21:55:02.457  5047  5081 I starling: Sunrise: loading screen shown after 2596 ms
