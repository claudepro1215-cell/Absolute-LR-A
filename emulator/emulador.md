# Emulador · corrida 8 · 628afdb6699084251d6471967b756ce61d141585
compilación: success / juego: success

yes: standard output: Broken pipe

* daemon not running; starting now at tcp:5037
* daemon started successfully
iniciado en 87 s
Performing Streamed Install
Success
Android 14 | GLES 196608 | vulkan ranchu | Physical size: 1280x720
['DisplayCutout{insets=Rect(0, 128 - 0, 0) waterfall=Insets{left=0, top=0, right=0, bottom=0']
memoria del launcher: 54 MB
VULKAN VulkanInfo(major=1, minor=3, patch=0, extensions=[VK_KHR_incremental_present, VK_EXT_swapchain_maintenance1, VK_KHR_vulkan_memory_model, VK_KHR_maintenance1, VK_KHR_maintenance2, VK_KHR_maintenance3, VK_KHR_bind_memory2, VK_KHR_dedicated_allocation, VK_KHR_get_memory_requirements2, VK_KHR_sampler_ycbcr_conversion, VK_KHR_shader_subgroup_extended_types, VK_EXT_subgroup_size_control, VK_EXT_provoking_vertex, VK_EXT_line_rasterization, VK_KHR_shader_terminate_invocation, VK_EXT_primitive_topology_list_restart, VK_EXT_load_store_op_none, VK_EXT_image_robustness, VK_EXT_custom_border_color, 
instalar {'version': '1.8.9'}: INSTALADO 1.8.9 en 22961 ms
instalar {'version': '1.21.1'}: INSTALADO 1.21.1 en 59367 ms

### 189-gl4es: 1.8.9 {'renderer': 'GL4ES'}
hitos (ms desde el inicio del proceso): {'jvmStart': 745, 'bootstrap': 2578, 'window': 3592, 'firstFrame': 4771, 'resourcesLoaded': 5516} | salida: None | gráficos: None
memoria del launcher antes de jugar: 70 MB, durante: 58 MB; juego: 657 MB
    ['frame=[0,128][1280,720]']
entrada al mundo: 20089
cuadros registrados: 3952 bytes
   glGetError() always return GL_NOERROR
   Targeting OpenGL 2.1
   [14:39:21] [Client thread/INFO]: Setting user: Player
   java.lang.NullPointerException
   EGLBridge: Binding to OpenGL ES
   [14:39:23] [Client thread/INFO]: Reloading ResourceManager: Default
   [14:39:23] [Client thread/ERROR]: Couldn't initialize twitch stream
   [14:39:24] [Sound Library Loader/INFO]: Sound engine started
   kc: Invalid shaders/program/entity_sobel.fsh: Couldn't compile fragment program: ERROR: 0:60: 'texture2D' : no matching overloaded function found 
   ERROR: 0:60: 'assign' :  cannot convert from 'const mediump float' to '4-component vector of float'
   ERROR: 0:66: 'texture2D' : no matching overloaded function found 
   ERROR: 0:66: 'assign' :  cannot convert from 'const mediump float' to '4-component vector of float'
   ERROR: 0:72: 'texture2D' : no matching overloaded function found 
   ERROR: 0:72: 'assign' :  cannot convert from 'const mediump float' to '4-component vector of float'
   ERROR: 0:78: 'texture2D' : no matching overloaded function found 
   ERROR: 0:78: 'assign' :  cannot convert from 'const mediump float' to '4-component vector of float'
   ERROR: 0:84: 'texture2D' : no matching overloaded function found 
   ERROR: 0:84: 'assign' :  cannot convert from 'const mediump float' to '4-component vector of float'

### 1211-mobileglues: 1.21.1 {'renderer': 'MOBILEGLUES'}
hitos (ms desde el inicio del proceso): {'jvmStart': 749, 'bootstrap': 9813, 'window': 10016, 'firstFrame': 12185, 'resourcesLoaded': 16105} | salida: None | gráficos: None
memoria del launcher antes de jugar: None MB, durante: 41 MB; juego: 878 MB
    ['frame=[0,128][1280,720]']
entrada al mundo: 27388
cuadros registrados: 1712 bytes
   OpenGL ES Version: OpenGL ES 3.0 (300)
   [14:40:23] [Render thread/INFO]: Setting user: Player
   [14:40:23] [Render thread/INFO]: Backend library: LWJGL version 3.3.3-snapshot+SNAPSHOT
   EGLBridge: Binding to OpenGL ES
   [14:40:24] [Download-2/ERROR]: Failed to fetch user properties
   com.mojang.authlib.exceptions.InvalidCredentialsException: Status: 401
   	at com.mojang.authlib.exceptions.MinecraftClientHttpException.toAuthenticationException(MinecraftClientHttpException.java:59) ~[authlib-6.0.54.jar:?]
   Caused by: com.mojang.authlib.exceptions.MinecraftClientHttpException: Status: 401
   [14:40:25] [Render thread/ERROR]: Error while loading the narrator
   com.mojang.text2speech.Narrator$InitializeException: flite returned code 1
   [14:40:25] [Render thread/INFO]: Reloading ResourceManager: vanilla
   [14:40:29] [Render thread/INFO]: Sound engine started
   [14:40:32] [IO-Worker-1/INFO]: Could not authorize you against Realms server: java.lang.RuntimeException: Failed to parse into SignedJWT: 0
   [14:40:32] [IO-Worker-1/ERROR]: Couldn't connect to realms
   fdj: Realms authentication error with message 'java.lang.RuntimeException: Failed to parse into SignedJWT: 0'
archivo base {'version': '1.21.1'}: DUMP jre21 código null archivo 0 null

ildId: b6dc79e02101ea00827a3
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #48 pc 00000000003937a5  /apex/com.android.art/lib64/libart.so (ExecuteSwitchImplAsm+5) (BuildId: b6dc79e02101ea00827a35a55ab6597a)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #49 pc 00000000000076a0  <anonymous:797370e95000> (dev.absolutelr.mc.engine.ToolService.onBind$lambda$0+0)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #50 pc 0000000000566017  /apex/com.android.art/lib64/libart.so (art::interpreter::Execute(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame&, art::JValue, bool, bool) (.__uniq.
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #51 pc 000000000056d13e  /apex/com.android.art/lib64/libart.so (art::interpreter::ArtInterpreterToInterpreterBridge(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame*, art::JVa
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #52 pc 000000000056ddb6  /apex/com.android.art/lib64/libart.so (bool art::interpreter::DoCall<false>(art::ArtMethod*, art::Thread*, art::ShadowFrame&, art::Instruction const*, unsigned short,
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #53 pc 000000000039b0a1  /apex/com.android.art/lib64/libart.so (void art::interpreter::ExecuteSwitchImplCpp<false>(art::interpreter::SwitchImplContext*)+17169) (BuildId: b6dc79e02101ea00827a3
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #54 pc 00000000003937a5  /apex/com.android.art/lib64/libart.so (ExecuteSwitchImplAsm+5) (BuildId: b6dc79e02101ea00827a35a55ab6597a)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #55 pc 0000000000007368  <anonymous:797370e95000> (dev.absolutelr.mc.engine.ToolService.$r8$lambda$RZhyqLPcEe_7i4zGKJwov0BLmnI+0)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #56 pc 0000000000566017  /apex/com.android.art/lib64/libart.so (art::interpreter::Execute(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame&, art::JValue, bool, bool) (.__uniq.
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #57 pc 000000000056d13e  /apex/com.android.art/lib64/libart.so (art::interpreter::ArtInterpreterToInterpreterBridge(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame*, art::JVa
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #58 pc 000000000056ddb6  /apex/com.android.art/lib64/libart.so (bool art::interpreter::DoCall<false>(art::ArtMethod*, art::Thread*, art::ShadowFrame&, art::Instruction const*, unsigned short,
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #59 pc 000000000039b0a1  /apex/com.android.art/lib64/libart.so (void art::interpreter::ExecuteSwitchImplCpp<false>(art::interpreter::SwitchImplContext*)+17169) (BuildId: b6dc79e02101ea00827a3
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #60 pc 00000000003937a5  /apex/com.android.art/lib64/libart.so (ExecuteSwitchImplAsm+5) (BuildId: b6dc79e02101ea00827a35a55ab6597a)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #61 pc 0000000000006718  <anonymous:797370e95000> (dev.absolutelr.mc.engine.ToolService$$ExternalSyntheticLambda0.run+0)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #62 pc 0000000000566017  /apex/com.android.art/lib64/libart.so (art::interpreter::Execute(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame&, art::JValue, bool, bool) (.__uniq.
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #63 pc 000000000056d13e  /apex/com.android.art/lib64/libart.so (art::interpreter::ArtInterpreterToInterpreterBridge(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame*, art::JVa
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #64 pc 000000000056ddb6  /apex/com.android.art/lib64/libart.so (bool art::interpreter::DoCall<false>(art::ArtMethod*, art::Thread*, art::ShadowFrame&, art::Instruction const*, unsigned short,
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #65 pc 000000000039ae32  /apex/com.android.art/lib64/libart.so (void art::interpreter::ExecuteSwitchImplCpp<false>(art::interpreter::SwitchImplContext*)+16546) (BuildId: b6dc79e02101ea00827a3
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #66 pc 00000000003937a5  /apex/com.android.art/lib64/libart.so (ExecuteSwitchImplAsm+5) (BuildId: b6dc79e02101ea00827a35a55ab6597a)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #67 pc 000000000010ee0c  /apex/com.android.art/javalib/core-oj.jar (java.lang.Thread.run+0)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #68 pc 0000000000566017  /apex/com.android.art/lib64/libart.so (art::interpreter::Execute(art::Thread*, art::CodeItemDataAccessor const&, art::ShadowFrame&, art::JValue, bool, bool) (.__uniq.
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #69 pc 000000000091f056  /apex/com.android.art/lib64/libart.so (artQuickToInterpreterBridge+902) (BuildId: b6dc79e02101ea00827a35a55ab6597a)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #70 pc 0000000000391bdc  /apex/com.android.art/lib64/libart.so (art_quick_to_interpreter_bridge+140) (BuildId: b6dc79e02101ea00827a35a55ab6597a)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #71 pc 00000000003784c4  /apex/com.android.art/lib64/libart.so (art_quick_invoke_stub+756) (BuildId: b6dc79e02101ea00827a35a55ab6597a)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #72 pc 00000000003c535c  /apex/com.android.art/lib64/libart.so (art::ArtMethod::Invoke(art::Thread*, unsigned int*, unsigned int, art::JValue*, char const*)+204) (BuildId: b6dc79e02101ea00827
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #73 pc 0000000000853176  /apex/com.android.art/lib64/libart.so (art::Thread::CreateCallback(void*)+1510) (BuildId: b6dc79e02101ea00827a35a55ab6597a)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #74 pc 00000000000cd06a  /apex/com.android.runtime/lib64/bionic/libc.so (__pthread_start(void*)+58) (BuildId: fa337969c798946280caa45e2d71a2e7)
   12-25 14:41:17.331  7518  7518 F DEBUG   :       #75 pc 0000000000062d88  /apex/com.android.runtime/lib64/bionic/libc.so (__start_thread+56) (BuildId: fa337969c798946280caa45e2d71a2e7)

### archivo-de-clases: inicio de 1.21.1, 3 rondas alternadas
  ronda 0 sin archivo: {'jvmStart': 710, 'bootstrap': 7994, 'window': 8165, 'firstFrame': 9950, 'resourcesLoaded': 14071} memoria 926 MB salida 143
        -Dorg.lwjgl.system.SharedLibraryExtractPath=/data/user/0/dev.absolutelr.mc/cache/game
  ronda 0 solo Java: {'jvmStart': 795, 'bootstrap': 8162, 'window': 8323, 'firstFrame': 10282, 'resourcesLoaded': 14239} memoria 909 MB salida 143
        -Dorg.lwjgl.system.SharedLibraryExtractPath=/data/user/0/dev.absolutelr.mc/cache/game
  ronda 0 Java y juego: {'jvmStart': 795, 'bootstrap': 7990, 'window': 8217, 'firstFrame': 10267, 'resourcesLoaded': 14631} memoria 1022 MB salida 143
        -XX:+AutoCreateSharedArchive
        -XX:SharedArchiveFile=/data/user/0/dev.absolutelr.mc/cache/game/cds/1.21.1-jre21.jsa
        -Dorg.lwjgl.system.SharedLibraryExtractPath=/data/user/0/dev.absolutelr.mc/cache/game
      [0.043s][warning][cds] -XX:ArchiveClassesAtExit is unsupported when base CDS archive is not loaded. Run with -Xlog:cds for more info.
  archivos: total 16 | drwx--S--- 2 u0_a192 u0_a192_cache 4096 2026-12-25 14:39 . | drwx--S--- 3 u0_a192 u0_a192_cache 4096 2026-12-25 14:39 .. | 
  ronda 1 sin archivo: {'jvmStart': 766, 'bootstrap': 7900, 'window': 8131, 'firstFrame': 10105, 'resourcesLoaded': 13736} memoria 827 MB salida 143
        -Dorg.lwjgl.system.SharedLibraryExtractPath=/data/user/0/dev.absolutelr.mc/cache/game
  ronda 1 solo Java: {'jvmStart': 772, 'bootstrap': 7879, 'window': 8136, 'firstFrame': 9989, 'resourcesLoaded': 13783} memoria 796 MB salida 143
        -Dorg.lwjgl.system.SharedLibraryExtractPath=/data/user/0/dev.absolutelr.mc/cache/game
  ronda 1 Java y juego: {'jvmStart': 944, 'bootstrap': 9565, 'window': 9720, 'firstFrame': 11894, 'resourcesLoaded': 15547} memoria 741 MB salida 143
        -XX:+AutoCreateSharedArchive
        -XX:SharedArchiveFile=/data/user/0/dev.absolutelr.mc/cache/game/cds/1.21.1-jre21.jsa
        -Dorg.lwjgl.system.SharedLibraryExtractPath=/data/user/0/dev.absolutelr.mc/cache/game
      [0.032s][warning][cds] -XX:ArchiveClassesAtExit is unsupported when base CDS archive is not loaded. Run with -Xlog:cds for more info.
  archivos: total 16 | drwx--S--- 2 u0_a192 u0_a192_cache 4096 2026-12-25 14:39 . | drwx--S--- 3 u0_a192 u0_a192_cache 4096 2026-12-25 14:39 .. | 
  ronda 2 sin archivo: {'jvmStart': 800, 'bootstrap': 8101, 'window': 8273, 'firstFrame': 10252, 'resourcesLoaded': 14303} memoria 836 MB salida 143
  ronda 2 solo Java: {'jvmStart': 696, 'bootstrap': 8488, 'window': 8715, 'firstFrame': 10759, 'resourcesLoaded': 14969} memoria 734 MB salida 143
  ronda 2 Java y juego: {'jvmStart': 789, 'bootstrap': 7932, 'window': 8146, 'firstFrame': 10067, 'resourcesLoaded': 13549} memoria 766 MB salida 143
  archivos: total 16 | drwx--S--- 2 u0_a192 u0_a192_cache 4096 2026-12-25 14:39 . | drwx--S--- 3 u0_a192 u0_a192_cache 4096 2026-12-25 14:39 .. | 
  ronda 3 sin archivo: {'jvmStart': 762, 'bootstrap': 8059, 'window': 8217, 'firstFrame': 10224, 'resourcesLoaded': 13625} memoria 783 MB salida 143
  ronda 3 solo Java: {'jvmStart': 753, 'bootstrap': 8271, 'window': 8499, 'firstFrame': 10597, 'resourcesLoaded': 14630} memoria 892 MB salida 143
  ronda 3 Java y juego: {'jvmStart': 737, 'bootstrap': 8400, 'window': 8760, 'firstFrame': 10774, 'resourcesLoaded': 14929} memoria 917 MB salida 143
  archivos: total 16 | drwx--S--- 2 u0_a192 u0_a192_cache 4096 2026-12-25 14:39 . | drwx--S--- 3 u0_a192 u0_a192_cache 4096 2026-12-25 14:39 .. | 
  sin archivo            bootstrap        mediana    8059  todas [7900, 8059, 8101]
  sin archivo            firstFrame       mediana   10224  todas [10105, 10224, 10252]
  sin archivo            resourcesLoaded  mediana   13736  todas [13625, 13736, 14303]
  sin archivo            mem              mediana     827  todas [783, 827, 836]
  solo Java              bootstrap        mediana    8271  todas [7879, 8271, 8488]
  solo Java              firstFrame       mediana   10597  todas [9989, 10597, 10759]
  solo Java              resourcesLoaded  mediana   14630  todas [13783, 14630, 14969]
  solo Java              mem              mediana     796  todas [734, 796, 892]
  Java y juego           bootstrap        mediana    8400  todas [7932, 8400, 9565]
  Java y juego           firstFrame       mediana   10774  todas [10067, 10774, 11894]
  Java y juego           resourcesLoaded  mediana   14929  todas [13549, 14929, 15547]
  Java y juego           mem              mediana     766  todas [741, 766, 917]

