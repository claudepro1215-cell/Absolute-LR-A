# ARM64 en Android que traduce ARM · corrida 8 · 6f044b8be750d40ad72729cf8bcc7d45a07ed2ed
arquitecturas que acepta: x86_64,arm64-v8a
Performing Streamed Install
Success
    primaryCpuAbi=arm64-v8a
    versionName=0.9.3-lr.8
captura abierta-10: 54962 bytes
captura abierta-20: 54962 bytes
captura abierta-40: 54962 bytes
captura abierta-60: 54962 bytes
abierta: proceso 4123
## Caídas
## Registro del juego
## logcat
12-25 22:27:24.489  4123  4203 I starling: Sunrise renderer: SwiftShader Device (Subzero) (Vulkan, Cpu)
12-25 22:27:24.507  4123  4203 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 22:27:24.513  4123  4203 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 22:27:24.597  4123  4203 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 22:27:24.597  4123  4203 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 22:27:24.598  4123  4203 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 22:27:24.598  4123  4203 W starling:     flags: DownlevelFlags(
12-25 22:27:24.598  4123  4203 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 22:27:24.598  4123  4203 W starling:     ),
12-25 22:27:24.598  4123  4203 W starling:     limits: DownlevelLimits,
12-25 22:27:24.598  4123  4203 W starling:     shader_model: Sm5,
12-25 22:27:24.598  4123  4203 W starling: }
12-25 22:27:24.649  4123  4203 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 221 MiB, address space 31486 MiB, device 5903 of 7947 MiB free
12-25 22:27:24.674  4123  4203 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 22:27:25.991  4123  4203 D goldfish_vulkan: ensureSyncDeviceFd: created sync device for current Vulkan process: 104
12-25 22:27:26.001  1755  3076 I MediaProvider: Deleted 1 0 0 0 0 0 0 items on external_primary due to dev.absolutelr.game
12-25 22:27:26.078   547   564 W system_server: Failed to determine oat file name for dex location /data/app/~~Lz5iebwUillhabrAwi8gwg==/dev.absolutelr.game-04jrWosWs9ihx00AwIkrPg==/base.apk: Dalvik cache directory does not exist
12-25 22:27:26.078   547   564 W ziparchive: Unable to open '/data/app/~~Lz5iebwUillhabrAwi8gwg==/dev.absolutelr.game-04jrWosWs9ihx00AwIkrPg==/base.dm': No such file or directory
12-25 22:27:26.102   547   564 I ActivityTaskManager: Displayed dev.absolutelr.game/io.github.juanluci.starling.GameActivity for user 0: +4s656ms
12-25 22:27:26.146   547   622 I ImeTracker: dev.absolutelr.game:a014f466: onRequestHide at ORIGIN_SERVER_HIDE_INPUT reason HIDE_UNSPECIFIED_WINDOW
12-25 22:27:26.146   547   622 I ImeTracker: dev.absolutelr.game:a014f466: onCancelled at PHASE_SERVER_SHOULD_HIDE
12-25 22:27:26.217  1687  1687 I GoogleInputMethodService: GoogleInputMethodService.onStartInput():1877 onStartInput(EditorInfo{inputType=0x0(NULL) imeOptions=0x0 privateImeOptions=null actionName=UNSPECIFIED actionLabel=null actionId=0 initialSelStart=-1 initialSelEnd=-1 initialCapsMode=0x0 hintText=null label=null packageName=dev.absolutelr.game fieldId=0 fieldName=null extras=null}, false)
12-25 22:27:26.563   547  2513 D CoreBackPreview: Window{e635b87 u0 Splash Screen dev.absolutelr.game EXITING}: Setting back callback null
12-25 22:27:26.563   547  2101 W InputManager-JNI: Input channel object 'e635b87 Splash Screen dev.absolutelr.game (client)' was disposed without first being removed with the input manager!
12-25 22:27:33.033  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/saves/.nomedia
12-25 22:27:33.034  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/saves/.nomedia
12-25 22:27:33.034  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/backups/.nomedia
12-25 22:27:33.035  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/backups/.nomedia
12-25 22:27:33.036  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/resourcepacks/.nomedia
12-25 22:27:33.036  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/resourcepacks/.nomedia
12-25 22:27:33.037  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/datapacks/.nomedia
12-25 22:27:33.037  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/datapacks/.nomedia
12-25 22:27:33.038  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/shaderpacks/.nomedia
12-25 22:27:33.039  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/shaderpacks/.nomedia
12-25 22:27:33.039  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-mods/.nomedia
12-25 22:27:33.040  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-mods/.nomedia
12-25 22:27:33.041  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-native-mods/.nomedia
12-25 22:27:33.041  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-native-mods/.nomedia
12-25 22:27:33.042  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/assets/.nomedia
12-25 22:27:33.042  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/assets/.nomedia
12-25 22:27:33.043  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/downloads/.nomedia
12-25 22:27:33.044  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/downloads/.nomedia
12-25 22:27:33.044  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/skins/.nomedia
12-25 22:27:33.046  1755  2615 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/skins/.nomedia
12-25 22:27:36.056   547   639 D ActivityManager: freezing 4053 dev.absolutelr.game:launcher
12-25 22:27:40.104   547   639 D ActivityManager: freezing 4236 dev.absolutelr.game:documents
12-25 22:27:41.438  4654  4654 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:27:42.154  1755  1755 I MediaProvider: Invalidating LocalCallingIdentity cache for package dev.absolutelr.game. Reason: package android.intent.action.PACKAGE_ADDED
12-25 22:27:42.357  1533  4737 I FontLog : Package dev.absolutelr.game has no metadata [CONTEXT service_id=132 ]
12-25 22:27:42.425  1590  4572 I BlockstoreStorage: Clearing Blockstore Data for package dev.absolutelr.game [CONTEXT service_id=258 ]
12-25 22:27:47.964   909   909 I SafetyLabelChangedBroadcastReceiver: received broadcast packageName: dev.absolutelr.game, current user: UserHandle{0}, packageChangeEvent: NEW_INSTALL, intent user: UserHandle{0}
12-25 22:27:52.860  4852  4852 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:27:53.395  4878  4878 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:27:57.862  5034  5034 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:27:58.145  5065  5065 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:27:58.322  5074  5074 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:28:00.197  5192  5192 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:28:13.448  5449  5449 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:28:13.849  5521  5521 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 22:28:15.469  5674  5674 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
