# Recorrido · corrida 10 · Absolute-LR-0.9.3-lr.4-arm64-release.apk
Performing Streamed Install
Success
22:06:50 captura 1-nombre
22:06:54 captura 2-escrito
22:08:01 captura 3-preparando-1
22:09:02 captura 3-preparando-2
22:10:02 captura 3-preparando-3
22:11:02 captura 3-preparando-4
22:12:03 captura 3-preparando-5
22:13:03 captura 3-preparando-6
22:14:03 captura 3-preparando-7
22:15:04 captura 3-preparando-8
22:16:04 captura 3-preparando-9
22:17:05 captura 3-preparando-10
22:18:05 captura 3-preparando-11
22:19:05 captura 3-preparando-12
22:20:06 captura 3-preparando-13
22:21:06 captura 3-preparando-14
abierta: proceso 5119
## Caídas
## Registro del juego
/sdcard/AbsoluteLR/logs:
latest.log
== /sdcard/AbsoluteLR/logs/latest.log
[22:06:29] [unnamed/INFO]: Starling 0.9.3-lr.4 (Sunrise 0.1.0)
[22:06:29] [unnamed/INFO]: Sunrise: Android, game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files, arguments ["--resources", "/data/user/0/dev.absolutelr.game/files/resources"], environment []
[22:06:29] [unnamed/INFO]: Sunrise: Starling Visuals put in /storage/emulated/0/AbsoluteLR/shaderpacks
[22:06:29] [bedrock touch/INFO]: Sunrise: Bedrock's touch buttons not fetched: /data/user/0/dev.absolutelr.game/files/resources holds no resources
[22:06:29] [unnamed/INFO]: Sunrise: first start on a low tier device: render distance 6, resolution 100%
[22:06:29] [Narrator/ERROR]: Error while loading the narrator: Unsupported platform android
[22:06:29] [unnamed/ERROR]: Sunrise: /data/user/0/dev.absolutelr.game/files/resources: No such file or directory (os error 2)
[22:06:30] [load-panorama/WARN]: Sunrise: no title panorama (layer 0 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2); layer 1 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2)); prepare the game again in the launcher (or run sunrise-prepare panorama)
[22:06:30] [unnamed/WARN]: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
[22:06:30] [unnamed/WARN]: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
[22:06:30] [unnamed/INFO]: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
[22:06:30] [unnamed/WARN]: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
[22:06:30] [unnamed/INFO]: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
[22:06:30] [unnamed/INFO]: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
[22:06:30] [unnamed/INFO]: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
[22:06:30] [unnamed/INFO]: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
[22:06:30] [unnamed/WARN]: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
[22:06:30] [unnamed/WARN]: [wgpu_core::instance] DownlevelCapabilities {
    flags: DownlevelFlags(
        COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
    ),
    limits: DownlevelLimits,
    shader_model: Sm5,
}
[22:06:30] [unnamed/INFO]: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 296 MiB, address space 31622 MiB, device 5812 of 7947 MiB free
[22:06:30] [unnamed/WARN]: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
[22:06:30] [setup-skin/INFO]: Android control atlas: 0 original textures (root ResourceSource("Directory"), defaults ResourceSource("Directory"))
[22:06:31] [unnamed/INFO]: Sunrise: loading the title artwork after 2053 ms
[22:06:31] [unnamed/INFO]: Title panorama: uploading 1px faces (source 1px)
[22:06:31] [unnamed/INFO]: Sunrise: loading screen shown after 2766 ms
== /sdcard/AbsoluteLR/logs/launcher/latest.log
## logcat
12-25 22:06:05.626  4263  4376 I starling: Starling's launcher: game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files
12-25 22:06:06.624  4263  4376 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-25 22:06:06.811  4263  4376 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-25 22:06:06.842  4263  4376 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 22:06:06.908  4263  4376 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-25 22:06:06.917  4263  4376 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 22:06:07.040  4263  4376 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 22:06:07.060  4263  4376 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 22:06:07.063  4263  4376 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 22:06:07.084  4263  4376 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 22:06:07.084  4263  4376 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 22:06:07.085  4263  4376 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 22:06:07.085  4263  4376 W starling:     flags: DownlevelFlags(
12-25 22:06:07.085  4263  4376 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 22:06:07.085  4263  4376 W starling:     ),
12-25 22:06:07.085  4263  4376 W starling:     limits: DownlevelLimits,
12-25 22:06:07.085  4263  4376 W starling:     shader_model: Sm5,
12-25 22:06:07.085  4263  4376 W starling: }
12-25 22:06:07.160  4263  4376 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 219 MiB, address space 31576 MiB, device 5996 of 7947 MiB free
12-25 22:06:07.190  4263  4376 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 22:06:29.126  5119  5150 I starling: Starling 0.9.3-lr.4 (Sunrise 0.1.0)
12-25 22:06:29.157  5119  5150 I starling: Sunrise: Android, game folder /storage/emulated/0/AbsoluteLR, private files /data/user/0/dev.absolutelr.game/files, arguments ["--resources", "/data/user/0/dev.absolutelr.game/files/resources"], environment []
12-25 22:06:29.173  5119  5150 I starling: Sunrise: Starling Visuals put in /storage/emulated/0/AbsoluteLR/shaderpacks
12-25 22:06:29.187  5119  5214 I starling: Sunrise: Bedrock's touch buttons not fetched: /data/user/0/dev.absolutelr.game/files/resources holds no resources
12-25 22:06:29.350  5119  5150 I starling: Sunrise: first start on a low tier device: render distance 6, resolution 100%
12-25 22:06:29.583  5119  5232 E starling: Error while loading the narrator: Unsupported platform android
12-25 22:06:29.705  5119  5150 E starling: Sunrise: /data/user/0/dev.absolutelr.game/files/resources: No such file or directory (os error 2)
12-25 22:06:30.030  5119  5253 W starling: Sunrise: no title panorama (layer 0 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2); layer 1 assets/minecraft/textures/gui/title/background/panorama_1.png: No such file or directory (os error 2)); prepare the game again in the launcher (or run sunrise-prepare panorama)
12-25 22:06:30.065  5119  5150 W starling: Sunrise renderer: Vulkan has no conformant adapter (Vulkan: only a software adapter (SwiftShader Device (Subzero))); asking again for the ones wgpu hides as non-conformant
12-25 22:06:30.111  5119  5150 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-25 22:06:30.135  5119  5150 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 22:06:30.232  5119  5150 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-25 22:06:30.240  5119  5150 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 22:06:30.323  5119  5150 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 22:06:30.337  5119  5150 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 22:06:30.340  5119  5150 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 22:06:30.354  5119  5150 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 22:06:30.354  5119  5150 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 22:06:30.355  5119  5150 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 22:06:30.355  5119  5150 W starling:     flags: DownlevelFlags(
12-25 22:06:30.355  5119  5150 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 22:06:30.355  5119  5150 W starling:     ),
12-25 22:06:30.355  5119  5150 W starling:     limits: DownlevelLimits,
12-25 22:06:30.355  5119  5150 W starling:     shader_model: Sm5,
12-25 22:06:30.355  5119  5150 W starling: }
12-25 22:06:30.481  5119  5150 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 296 MiB, address space 31622 MiB, device 5812 of 7947 MiB free
12-25 22:06:30.514  5119  5150 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 22:06:30.595  5119  5239 I starling: Android control atlas: 0 original textures (root ResourceSource("Directory"), defaults ResourceSource("Directory"))
12-25 22:06:31.231  5119  5150 I starling: Sunrise: loading the title artwork after 2053 ms
12-25 22:06:31.825  5119  5150 I starling: Title panorama: uploading 1px faces (source 1px)
12-25 22:06:31.945  5119  5150 I starling: Sunrise: loading screen shown after 2766 ms
