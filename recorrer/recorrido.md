# Recorrido · corrida 11 · Absolute-LR-0.9.3-lr.4-arm64-release.apk
Performing Streamed Install
Success
22:24:49 captura 1-escrito
22:24:56 captura 2-usar
22:25:56 captura 3-preparando-1
22:26:57 captura 3-preparando-2
22:27:57 captura 3-preparando-3
22:28:57 captura 3-preparando-4
22:29:58 captura 3-preparando-5
22:30:58 captura 3-preparando-6
22:31:59 captura 3-preparando-7
22:32:59 captura 3-preparando-8
22:33:59 captura 3-preparando-9
22:35:00 captura 3-preparando-10
22:36:00 captura 3-preparando-11
22:37:00 captura 3-preparando-12
22:38:01 captura 3-preparando-13
22:39:01 captura 3-preparando-14
22:40:01 captura 3-preparando-15
22:41:02 captura 3-preparando-16
22:42:02 captura 3-preparando-17
22:43:03 captura 3-preparando-18
22:44:03 captura 3-preparando-19
22:45:03 captura 3-preparando-20
22:46:04 captura 3-preparando-21
22:47:04 captura 3-preparando-22
22:48:04 captura 3-preparando-23
22:49:05 captura 3-preparando-24
abierta: proceso 4862
## Caídas
## Registro del juego
/sdcard/AbsoluteLR/logs:
latest.log
== /sdcard/AbsoluteLR/logs/latest.log
[22:24:15] [unnamed/INFO]: Starling 0.9.3-lr.4 (Sunrise 0.1.0)
[22:24:15] [unnamed/INFO]: Sunrise: Android, game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files, arguments ["--resources", "/data/user/0/dev.absolutelr.game/files/resources"], environment []
[22:24:15] [unnamed/INFO]: Sunrise: Starling Visuals put in /storage/emulated/0/AbsoluteLR/shaderpacks
[22:24:15] [bedrock touch/INFO]: Sunrise: Bedrock's touch buttons not fetched: /data/user/0/dev.absolutelr.game/files/resources holds no resources
[22:24:15] [unnamed/INFO]: Sunrise: first start on a low tier device: render distance 6, resolution 100%
[22:24:15] [Narrator/ERROR]: Error while loading the narrator: Unsupported platform android
[22:24:15] [unnamed/ERROR]: Sunrise: /data/user/0/dev.absolutelr.game/files/resources: No such file or directory (os error 2)
[22:24:15] [load-panorama/WARN]: Sunrise: no title panorama (layer 0 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2); layer 1 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2)); prepare the game again in the launcher (or run sunrise-prepare panorama)
[22:24:15] [unnamed/WARN]: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
[22:24:15] [unnamed/WARN]: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
[22:24:15] [unnamed/INFO]: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
[22:24:16] [unnamed/WARN]: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
[22:24:16] [unnamed/INFO]: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
[22:24:16] [unnamed/INFO]: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
[22:24:16] [unnamed/INFO]: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
[22:24:16] [unnamed/INFO]: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
[22:24:16] [unnamed/WARN]: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
[22:24:16] [unnamed/WARN]: [wgpu_core::instance] DownlevelCapabilities {
    flags: DownlevelFlags(
        COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
    ),
    limits: DownlevelLimits,
    shader_model: Sm5,
}
[22:24:16] [unnamed/INFO]: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 291 MiB, address space 31766 MiB, device 5955 of 7947 MiB free
[22:24:16] [unnamed/WARN]: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
[22:24:16] [setup-skin/INFO]: Android control atlas: 0 original textures (root ResourceSource("Directory"), defaults ResourceSource("Directory"))
[22:24:16] [unnamed/INFO]: Sunrise: loading the title artwork after 1070 ms
[22:24:17] [unnamed/INFO]: Title panorama: uploading 1px faces (source 1px)
[22:24:17] [unnamed/INFO]: Sunrise: loading screen shown after 1820 ms
== /sdcard/AbsoluteLR/logs/launcher/latest.log
## logcat
12-25 22:23:54.088  4173  4263 I starling: Starling's launcher: game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files
12-25 22:23:54.807  4173  4263 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-25 22:23:54.866  4173  4263 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-25 22:23:54.906  4173  4263 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 22:23:54.968  4173  4263 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-25 22:23:54.973  4173  4263 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 22:23:55.044  4173  4263 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 22:23:55.052  4173  4263 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 22:23:55.056  4173  4263 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 22:23:55.065  4173  4263 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 22:23:55.067  4173  4263 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 22:23:55.067  4173  4263 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 22:23:55.068  4173  4263 W starling:     flags: DownlevelFlags(
12-25 22:23:55.068  4173  4263 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 22:23:55.068  4173  4263 W starling:     ),
12-25 22:23:55.068  4173  4263 W starling:     limits: DownlevelLimits,
12-25 22:23:55.068  4173  4263 W starling:     shader_model: Sm5,
12-25 22:23:55.068  4173  4263 W starling: }
12-25 22:23:55.109  4173  4263 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 220 MiB, address space 31632 MiB, device 6007 of 7947 MiB free
12-25 22:23:55.153  4173  4263 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 22:24:15.514  4862  4886 I starling: Starling 0.9.3-lr.4 (Sunrise 0.1.0)
12-25 22:24:15.528  4862  4886 I starling: Sunrise: Android, game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files, arguments ["--resources", "/data/user/0/dev.absolutelr.game/files/resources"], environment []
12-25 22:24:15.537  4862  4886 I starling: Sunrise: Starling Visuals put in /storage/emulated/0/AbsoluteLR/shaderpacks
12-25 22:24:15.545  4862  4891 I starling: Sunrise: Bedrock's touch buttons not fetched: /data/user/0/dev.absolutelr.game/files/resources holds no resources
12-25 22:24:15.587  4862  4886 I starling: Sunrise: first start on a low tier device: render distance 6, resolution 100%
12-25 22:24:15.680  4862  4906 E starling: Error while loading the narrator: Unsupported platform android
12-25 22:24:15.722  4862  4886 E starling: Sunrise: /data/user/0/dev.absolutelr.game/files/resources: No such file or directory (os error 2)
12-25 22:24:15.800  4862  4916 W starling: Sunrise: no title panorama (layer 0 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2); layer 1 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2)); prepare the game again in the launcher (or run sunrise-prepare panorama)
12-25 22:24:15.932  4862  4886 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-25 22:24:15.958  4862  4886 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-25 22:24:15.972  4862  4886 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 22:24:16.018  4862  4886 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-25 22:24:16.023  4862  4886 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 22:24:16.073  4862  4886 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 22:24:16.078  4862  4886 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 22:24:16.080  4862  4886 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 22:24:16.107  4862  4886 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 22:24:16.107  4862  4886 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 22:24:16.107  4862  4886 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 22:24:16.108  4862  4886 W starling:     flags: DownlevelFlags(
12-25 22:24:16.108  4862  4886 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 22:24:16.108  4862  4886 W starling:     ),
12-25 22:24:16.108  4862  4886 W starling:     limits: DownlevelLimits,
12-25 22:24:16.108  4862  4886 W starling:     shader_model: Sm5,
12-25 22:24:16.108  4862  4886 W starling: }
12-25 22:24:16.133  4862  4886 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 291 MiB, address space 31766 MiB, device 5955 of 7947 MiB free
12-25 22:24:16.168  4862  4886 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 22:24:16.255  4862  4910 I starling: Android control atlas: 0 original textures (root ResourceSource("Directory"), defaults ResourceSource("Directory"))
12-25 22:24:16.612  4862  4886 I starling: Sunrise: loading the title artwork after 1070 ms
12-25 22:24:17.264  4862  4886 I starling: Title panorama: uploading 1px faces (source 1px)
12-25 22:24:17.362  4862  4886 I starling: Sunrise: loading screen shown after 1820 ms
