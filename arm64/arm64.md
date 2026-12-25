# ARM64 en Android que traduce ARM · corrida 12 · da30f6a043c7b87ded66aecc441f5a085551db5e
arquitecturas que acepta: x86_64,arm64-v8a
Performing Streamed Install
Success
    primaryCpuAbi=arm64-v8a
    versionName=0.9.3-lr.12
captura abierta-10: 54979 bytes
captura abierta-20: 54979 bytes
captura abierta-40: 54979 bytes
captura abierta-60: 54979 bytes
abierta: proceso 4462
## Caídas
## Registro del juego
## logcat
12-25 23:10:04.875  1806  1886 W MediaProvider: Failed to update quota type for /storage/emulated/0/AbsoluteLR/sunrise-touch.json.tmp
12-25 23:10:04.875  1806  1886 W MediaProvider: java.io.IOException: Failed to update quota type for /storage/emulated/0/AbsoluteLR/sunrise-touch.json.tmp
12-25 23:10:04.900  4462  4610 W starling: Sunrise renderer: trying OpenGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)))
12-25 23:10:04.937  4462  4610 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 23:10:05.230  4462  4610 W starling: Sunrise renderer: OpenGL has no conformant adapter (OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader))); asking again for the ones wgpu hides as non-conformant
12-25 23:10:05.277  4462  4610 I starling: [wgpu_hal::gles::egl] EGL says it can present to the window but not natively
12-25 23:10:05.359  4462  4610 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 23:10:05.378  4462  4610 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 23:10:05.381  4462  4610 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 23:10:05.393  4462  4610 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 23:10:05.396  4462  4610 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 23:10:05.397  4462  4610 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 23:10:05.397  4462  4610 W starling:     flags: DownlevelFlags(
12-25 23:10:05.397  4462  4610 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 23:10:05.397  4462  4610 W starling:     ),
12-25 23:10:05.397  4462  4610 W starling:     limits: DownlevelLimits,
12-25 23:10:05.397  4462  4610 W starling:     shader_model: Sm5,
12-25 23:10:05.397  4462  4610 W starling: }
12-25 23:10:05.499  4462  4610 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 219 MiB, address space 31747 MiB, device 5964 of 7947 MiB free
12-25 23:10:05.549  4462  4610 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 23:10:05.560  1521  4377 I FontLog : Package dev.absolutelr.game has no metadata [CONTEXT service_id=132 ]
12-25 23:10:05.761  1593  4143 I BlockstoreStorage: Clearing Blockstore Data for package dev.absolutelr.game [CONTEXT service_id=258 ]
12-25 23:10:07.010  4739  4739 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 23:10:07.076  4756  4756 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 23:10:07.387  4789  4789 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 23:10:07.765  4462  4610 D goldfish_vulkan: ensureSyncDeviceFd: created sync device for current Vulkan process: 86
12-25 23:10:07.857  1806  2088 I MediaProvider: Deleted 1 0 0 0 0 0 0 items on external_primary due to dev.absolutelr.game
12-25 23:10:07.921   549   568 W system_server: Failed to determine oat file name for dex location /data/app/~~ZmenE_i2RhoUzcqM8i1nEA==/dev.absolutelr.game-d5VoNdQ8Mh5ttcs2fxPKCQ==/base.apk: Dalvik cache directory does not exist
12-25 23:10:07.921   549   568 W ziparchive: Unable to open '/data/app/~~ZmenE_i2RhoUzcqM8i1nEA==/dev.absolutelr.game-d5VoNdQ8Mh5ttcs2fxPKCQ==/base.dm': No such file or directory
12-25 23:10:07.970   549   568 I ActivityTaskManager: Displayed dev.absolutelr.game/io.github.juanluci.starling.GameActivity for user 0: +6s628ms
12-25 23:10:07.974   549  2367 I ImeTracker: dev.absolutelr.game:8afb9da8: onRequestHide at ORIGIN_SERVER_HIDE_INPUT reason HIDE_UNSPECIFIED_WINDOW
12-25 23:10:07.974   549  2367 I ImeTracker: dev.absolutelr.game:8afb9da8: onCancelled at PHASE_SERVER_SHOULD_HIDE
12-25 23:10:07.993  1668  1668 I GoogleInputMethodService: GoogleInputMethodService.onStartInput():1877 onStartInput(EditorInfo{inputType=0x0(NULL) imeOptions=0x0 privateImeOptions=null actionName=UNSPECIFIED actionLabel=null actionId=0 initialSelStart=-1 initialSelEnd=-1 initialCapsMode=0x0 hintText=null label=null packageName=dev.absolutelr.game fieldId=0 fieldName=null extras=null}, false)
12-25 23:10:08.696   549   627 W InputManager-JNI: Input channel object 'c0d2d60 Splash Screen dev.absolutelr.game (client)' was disposed without first being removed with the input manager!
12-25 23:10:08.715   549  2034 D CoreBackPreview: Window{c0d2d60 u0 Splash Screen dev.absolutelr.game EXITING}: Setting back callback null
12-25 23:10:17.906   549   645 D ActivityManager: freezing 4385 dev.absolutelr.game:launcher
12-25 23:10:19.988   549   645 D ActivityManager: freezing 4532 dev.absolutelr.game:documents
12-25 23:10:24.000  5105  5105 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 23:10:25.318  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/saves/.nomedia
12-25 23:10:25.319  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/saves/.nomedia
12-25 23:10:25.320  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/backups/.nomedia
12-25 23:10:25.321  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/backups/.nomedia
12-25 23:10:25.321  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/resourcepacks/.nomedia
12-25 23:10:25.325  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/resourcepacks/.nomedia
12-25 23:10:25.326  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/datapacks/.nomedia
12-25 23:10:25.327  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/datapacks/.nomedia
12-25 23:10:25.327  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/shaderpacks/.nomedia
12-25 23:10:25.328  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/shaderpacks/.nomedia
12-25 23:10:25.329  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-mods/.nomedia
12-25 23:10:25.329  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-mods/.nomedia
12-25 23:10:25.330  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-native-mods/.nomedia
12-25 23:10:25.335  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-native-mods/.nomedia
12-25 23:10:25.336  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/assets/.nomedia
12-25 23:10:25.337  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/assets/.nomedia
12-25 23:10:25.344  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/downloads/.nomedia
12-25 23:10:25.345  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/downloads/.nomedia
12-25 23:10:25.348  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/skins/.nomedia
12-25 23:10:25.348  1806  2583 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/skins/.nomedia
12-25 23:10:53.678  5437  5437 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 23:10:55.175  5489  5489 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
