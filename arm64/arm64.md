# ARM64 en Android que traduce ARM · corrida 4 · 8142dec60ce501ba024c12e5a7df4ab8f92559f4
arquitecturas que acepta: x86_64,arm64-v8a
Performing Streamed Install
Success
    primaryCpuAbi=arm64-v8a
    versionName=0.9.3-lr.4
captura abierta-10: 56723 bytes
captura abierta-20: 56723 bytes
captura abierta-40: 56723 bytes
captura abierta-60: 56723 bytes
abierta: proceso 4252
## Caídas
## Registro del juego
## logcat
12-25 21:43:20.916  4252  4340 I starling: Sunrise renderer: SwiftShader Device (Subzero) offers no ray queries; driver lacks VK_KHR_deferred_host_operations, VK_KHR_acceleration_structure, VK_KHR_buffer_device_address, VK_KHR_ray_query. The Ray Tracing switch stays off
12-25 21:43:20.918  4252  4340 I starling: Sunrise renderer: requesting the device (driver SwiftShader driver) with features [TEXTURE_FORMAT_16BIT_NORM | TEXTURE_ADAPTER_SPECIFIC_FORMAT_FEATURES | TIMESTAMP_QUERY_INSIDE_ENCODERS | TIMESTAMP_QUERY_INSIDE_PASSES | MAPPABLE_PRIMARY_BUFFERS | VERTEX_WRITABLE_STORAGE | CLEAR_TEXTURE | TEXTURE_ATOMIC | SHADER_EARLY_DEPTH_TEST | SUBGROUP | SUBGROUP_BARRIER | DEPTH_CLIP_CONTROL | TIMESTAMP_QUERY | INDIRECT_FIRST_INSTANCE | RG11B10UFLOAT_RENDERABLE | FLOAT32_FILTERABLE | FLOAT32_BLENDABLE] and the adapter's limits (buffers up to 1073741824 bytes, storage bindings up to 1073741824 bytes, 2048 texture layers)
12-25 21:43:20.932  4252  4340 W starling: [wgpu_core::instance] Missing downlevel flags: DownlevelFlags(SURFACE_VIEW_FORMATS)
12-25 21:43:20.932  4252  4340 W starling: The underlying API or device in use does not support enough features to be a fully compliant implementation of WebGPU. A subset of the features can still be used. If you are running this program on native and not in a browser and wish to limit the features you use to the supported subset, call Adapter::downlevel_properties or Device::downlevel_properties to get a listing of the features the current platform supports.
12-25 21:43:20.933  4252  4340 W starling: [wgpu_core::instance] DownlevelCapabilities {
12-25 21:43:20.933  4252  4340 W starling:     flags: DownlevelFlags(
12-25 21:43:20.933  4252  4340 W starling:         COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE | INDIRECT_EXECUTION | BASE_VERTEX | READ_ONLY_DEPTH_STENCIL | NON_POWER_OF_TWO_MIPMAPPED_TEXTURES | CUBE_ARRAY_TEXTURES | COMPARISON_SAMPLERS | INDEPENDENT_BLEND | VERTEX_STORAGE | ANISOTROPIC_FILTERING | FRAGMENT_STORAGE | MULTISAMPLED_SHADING | DEPTH_TEXTURE_AND_BUFFER_COPIES | WEBGPU_TEXTURE_FORMAT_SUPPORT | BUFFER_BINDINGS_NOT_16_BYTE_ALIGNED | UNRESTRICTED_INDEX_BUFFER | FULL_DRAW_INDEX_UINT32 | DEPTH_BIAS_CLAMP | VIEW_FORMATS | UNRESTRICTED_EXTERNAL_TEXTURE_COPIES | NONBLOCKING_QUERY_RESOLVE | SHADER_F16_IN_F32 | MSL2_1 | TEXTURE_COMPRESSION,
12-25 21:43:20.933  4252  4340 W starling:     ),
12-25 21:43:20.933  4252  4340 W starling:     limits: DownlevelLimits,
12-25 21:43:20.933  4252  4340 W starling:     shader_model: Sm5,
12-25 21:43:20.933  4252  4340 W starling: }
12-25 21:43:20.992  4252  4340 I starling: Sunrise renderer: device ready; configuring the surface (1280x592 Rgba8Unorm, Fifo); memory: process 240 MiB, address space 31584 MiB, device 5972 of 7947 MiB free
12-25 21:43:21.032  4252  4340 W starling: Sunrise renderer: the chosen graphics API gave no GPU (No Vulkan or OpenGL graphics driver found: Sunrise needs the Vulkan loader (libvulkan.so.1) and a Vulkan driver for your GPU (Mesa's, or NVIDIA's), or OpenGL through EGL (Vulkan: only a software adapter (SwiftShader Device (Subzero)); OpenGL: only a software adapter (Android Emulator OpenGL ES Translator (Google SwiftShader)))); rendering on the CPU, which is slow
12-25 21:43:21.261  1754  1754 I AiAiEcho: AppFetcherImplV2 updateApps package:[dev.absolutelr.game], userId:[0], reason:[package is added.].
12-25 21:43:21.674  1754  1754 I AiAiEcho: AppFetcherImpl onPackageChanged dev.absolutelr.game.
12-25 21:43:21.679  1754  3482 I AiAiEcho: AppIndexer Package:[dev.absolutelr.game] UserProfile:[0] Enabled:[true].
12-25 21:43:21.680  1754  3482 I AiAiEcho: AppFetcherImplV2 updateApps package:[dev.absolutelr.game], userId:[0], reason:[package is updated.].
12-25 21:43:22.006  4252  4340 D goldfish_vulkan: ensureSyncDeviceFd: created sync device for current Vulkan process: 87
12-25 21:43:22.021  1757  2163 I MediaProvider: Deleted 1 0 0 0 0 0 0 items on external_primary due to dev.absolutelr.game
12-25 21:43:22.111   544   563 W system_server: Failed to determine oat file name for dex location /data/app/~~hX25IxQWYirH6DrFgEnSdg==/dev.absolutelr.game-75-ARapWNcmCWTIO40wdUg==/base.apk: Dalvik cache directory does not exist
12-25 21:43:22.111   544   563 W ziparchive: Unable to open '/data/app/~~hX25IxQWYirH6DrFgEnSdg==/dev.absolutelr.game-75-ARapWNcmCWTIO40wdUg==/base.dm': No such file or directory
12-25 21:43:22.198   544  2182 I ImeTracker: dev.absolutelr.game:b57c43d5: onRequestHide at ORIGIN_SERVER_HIDE_INPUT reason HIDE_UNSPECIFIED_WINDOW
12-25 21:43:22.199   544  2182 I ImeTracker: dev.absolutelr.game:b57c43d5: onCancelled at PHASE_SERVER_SHOULD_HIDE
12-25 21:43:22.210  1661  1661 I GoogleInputMethodService: GoogleInputMethodService.onStartInput():1877 onStartInput(EditorInfo{inputType=0x0(NULL) imeOptions=0x0 privateImeOptions=null actionName=UNSPECIFIED actionLabel=null actionId=0 initialSelStart=-1 initialSelEnd=-1 initialCapsMode=0x0 hintText=null label=null packageName=dev.absolutelr.game fieldId=0 fieldName=null extras=null}, false)
12-25 21:43:22.222   544   563 I ActivityTaskManager: Displayed dev.absolutelr.game/io.github.juanluci.starling.GameActivity for user 0: +4s51ms
12-25 21:43:22.696   544  2254 D CoreBackPreview: Window{bd98195 u0 Splash Screen dev.absolutelr.game EXITING}: Setting back callback null
12-25 21:43:22.696   544  1068 W InputManager-JNI: Input channel object 'bd98195 Splash Screen dev.absolutelr.game (client)' was disposed without first being removed with the input manager!
12-25 21:43:23.512  4590  4590 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 21:43:23.541  4582  4582 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 21:43:23.805  4640  4640 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 21:43:24.714  1520  3682 I FontLog : Package dev.absolutelr.game has no metadata [CONTEXT service_id=132 ]
12-25 21:43:24.744  1569  3928 I BlockstoreStorage: Clearing Blockstore Data for package dev.absolutelr.game [CONTEXT service_id=258 ]
12-25 21:43:32.096   544   640 D ActivityManager: freezing 4134 dev.absolutelr.game:launcher
12-25 21:43:33.844  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/saves/.nomedia
12-25 21:43:33.845  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/saves/.nomedia
12-25 21:43:33.846  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/backups/.nomedia
12-25 21:43:33.846  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/backups/.nomedia
12-25 21:43:33.847  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/resourcepacks/.nomedia
12-25 21:43:33.848  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/resourcepacks/.nomedia
12-25 21:43:33.849  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/datapacks/.nomedia
12-25 21:43:33.849  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/datapacks/.nomedia
12-25 21:43:33.849  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/shaderpacks/.nomedia
12-25 21:43:33.850  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/shaderpacks/.nomedia
12-25 21:43:33.850  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-mods/.nomedia
12-25 21:43:33.851  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-mods/.nomedia
12-25 21:43:33.852  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-native-mods/.nomedia
12-25 21:43:33.852  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/sunrise-native-mods/.nomedia
12-25 21:43:33.852  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/assets/.nomedia
12-25 21:43:33.853  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/assets/.nomedia
12-25 21:43:33.854  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/downloads/.nomedia
12-25 21:43:33.855  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/downloads/.nomedia
12-25 21:43:33.855  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/skins/.nomedia
12-25 21:43:33.855  1757  2496 I MediaProvider: Observed non-standard /storage/emulated/0/AbsoluteLR/skins/.nomedia
12-25 21:43:39.168  4996  4996 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 21:43:39.202   544   640 D ActivityManager: freezing 4234 dev.absolutelr.game:documents
12-25 21:43:48.135  5161  5161 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 21:43:55.468  5322  5322 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 21:44:08.899  5562  5562 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 21:44:09.919  5643  5643 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
12-25 21:44:11.115  5762  5762 D nativeloader: InitLlndkLibrariesProduct: libEGL.so:libGLESv1_CM.so:libGLESv2.so:libGLESv3.so:libRS.so:libandroid_net.so:libbinder_ndk.so:libc.so:libcgrouprc.so:libclang_rt.asan-x86_64-android.so:libcom.android.tethering.connectivity_native.so:libdl.so:libft2.so:liblog.so:libm.so:libmediandk.so:libnativewindow.so:libneuralnetworks.so:libselinux.so:libsync.so:libvndksupport.so:libvulkan.so
