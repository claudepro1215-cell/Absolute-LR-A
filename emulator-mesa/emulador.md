# Emulador · corrida 7 · 9b89b8edac5546dd1a20bfdbceed633fc449c7e1
compilación: success / juego: success

    Max core profile version: 4.6
OpenGL renderer string: llvmpipe (LLVM 22.1.2, 256 bits)
OpenGL core profile version string: 4.6 (Core Profile) Mesa 26.2.4-1ubuntu1~26.04.1
'DISPLAY' environment variable not set... skipping surface info
	apiVersion         = 1.4.354
	deviceName         = llvmpipe (LLVM 22.1.2, 256 bits)
yes: standard output: Broken pipe

* daemon not running; starting now at tcp:5037
* daemon started successfully
iniciado en 91 s
Performing Streamed Install
Success
Android 14 | GLES 196609 | vulkan ranchu | Physical size: 1280x720
['DisplayCutout{insets=Rect(0, 128 - 0, 0) waterfall=Insets{left=0, top=0, right=0, bottom=0']
memoria del launcher: 53 MB
VULKAN VulkanInfo(major=1, minor=3, patch=0, extensions=[VK_KHR_incremental_present, VK_EXT_swapchain_maintenance1, VK_KHR_vulkan_memory_model, VK_KHR_buffer_device_address, VK_KHR_maintenance1, VK_KHR_maintenance2, VK_KHR_maintenance3, VK_KHR_bind_memory2, VK_KHR_dedicated_allocation, VK_KHR_get_memory_requirements2, VK_KHR_sampler_ycbcr_conversion, VK_KHR_shader_float16_int8, VK_KHR_shader_subgroup_extended_types, VK_EXT_subgroup_size_control, VK_EXT_provoking_vertex, VK_EXT_line_rasterization, VK_KHR_shader_terminate_invocation, VK_EXT_transform_feedback, VK_EXT_primitive_topology_list_rest
instalar {'version': '26.4.1'}: INSTALADO 26.4.1 en 109548 ms
instalar {'version': '1.21.11'}: INSTALADO 1.21.11 en 24213 ms
instalar {'version': '1.21.11', 'loader': 'fabric'}: INSTALADO 1.21.11 en 3907 ms

### 2641-vulkan: 26.4.1 {'renderer': 'VULKAN'}
hitos (ms desde el inicio del proceso): {'jvmStart': 897, 'bootstrap': 16131, 'window': 16383, 'graphicsReady': 16980, 'firstFrame': 18365} | salida: None | gráficos: OpenGL, 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
memoria del launcher antes de jugar: 74 MB, durante: 53 MB; juego: 947 MB
    ['frame=[0,128][1280,720]']
entrada al mundo: None
cuadros registrados: 880 bytes
   OpenGL ES Version: OpenGL ES 3.1 (310)
   EGLBridge: LWJGL-side Vulkan loader requested the Vulkan handle
   [14:13:54] [Render thread/INFO]: Setting user: Player
   [14:13:55] [Render thread/INFO]: Backend library: LWJGL version 3.4.1-snapshot+SNAPSHOT
   [14:13:55] [Render thread/ERROR]: Failed to create backend Vulkan
   com.mojang.renderpearl.api.device.BackendCreationException: Device missing capabilities
   	at com.mojang.renderpearl.backend.vulkan.VulkanBackend.checkDeviceSuitability(VulkanBackend.java:401)
   	at com.mojang.renderpearl.backend.vulkan.VulkanBackend.findPhysicalDevice(VulkanBackend.java:247)
   	at com.mojang.renderpearl.backend.vulkan.VulkanBackend.createDevice(VulkanBackend.java:146)
   [14:13:55] [Render thread/INFO]: Using graphics backend OpenGL, using drivers: 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
   [14:13:55] [Render thread/INFO]: Using graphics device: Android Emulator OpenGL ES Translator (llvmpipe (LLVM 22.1.2, 256 bits)) | OpenGL ES 3.1 (SFPEW 26.11-dev) (Swung0x48, BZLZHH, Tungsten (SFPEW: MobileGL-Dev))
   [14:13:55] [Download-2/ERROR]: Failed to fetch user properties
   com.mojang.authlib.exceptions.InvalidCredentialsException: Status: 401
   	at com.mojang.authlib.exceptions.MinecraftClientHttpException.toAuthenticationException(MinecraftClientHttpException.java:67)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=ErrorResponse[path=/player/attributes, error=null, errorMessage=null, details=null]]
   	at com.mojang.authlib.minecraft.client.MinecraftClient.buildHttpException(MinecraftClient.java:186)
   [14:13:56] [Render thread/ERROR]: Error while loading the narrator
   com.mojang.text2speech.Narrator$InitializeException: flite returned code 1
   [14:13:56] [Render thread/INFO]: Reloading ResourceManager: vanilla, vanilla
   [14:13:57] [Download-1/INFO]: Could not authorize you against Realms server: java.lang.RuntimeException: Failed to parse into SignedJWT: 0
   [14:13:57] [Download-1/ERROR]: Failed to fetch Realms feature flags
   com.mojang.realmsclient.exception.RealmsServiceException: Realms authentication error with message 'java.lang.RuntimeException: Failed to parse into SignedJWT: 0'
   java.util.concurrent.CompletionException: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]
   	at java.base/java.util.concurrent.CompletableFuture.wrapInCompletionException(CompletableFuture.java:323)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]

### 2641-mobileglues: 26.4.1 {'renderer': 'MOBILEGLUES'}
hitos (ms desde el inicio del proceso): {'jvmStart': 1052, 'bootstrap': 15151, 'window': 15314, 'graphicsReady': 15842, 'firstFrame': 17904} | salida: None | gráficos: OpenGL, 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
memoria del launcher antes de jugar: None MB, durante: 42 MB; juego: 1088 MB
    ['frame=[0,128][1280,720]']
entrada al mundo: None
cuadros registrados: 816 bytes
   OpenGL ES Version: OpenGL ES 3.1 (310)
   EGLBridge: LWJGL-side Vulkan loader requested the Vulkan handle
   [14:20:44] [Render thread/INFO]: Setting user: Player
   [14:20:44] [Render thread/INFO]: Backend library: LWJGL version 3.4.1-snapshot+SNAPSHOT
   [14:20:45] [Render thread/INFO]: Using graphics backend OpenGL, using drivers: 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
   [14:20:45] [Render thread/INFO]: Using graphics device: Android Emulator OpenGL ES Translator (llvmpipe (LLVM 22.1.2, 256 bits)) | OpenGL ES 3.1 (SFPEW 26.11-dev) (Swung0x48, BZLZHH, Tungsten (SFPEW: MobileGL-Dev))
   [14:20:45] [Download-2/ERROR]: Failed to fetch user properties
   com.mojang.authlib.exceptions.InvalidCredentialsException: Status: 401
   	at com.mojang.authlib.exceptions.MinecraftClientHttpException.toAuthenticationException(MinecraftClientHttpException.java:67)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=ErrorResponse[path=/player/attributes, error=null, errorMessage=null, details=null]]
   	at com.mojang.authlib.minecraft.client.MinecraftClient.buildHttpException(MinecraftClient.java:186)
   [14:20:46] [Render thread/ERROR]: Error while loading the narrator
   com.mojang.text2speech.Narrator$InitializeException: flite returned code 1
   [14:20:46] [Render thread/INFO]: Reloading ResourceManager: vanilla, vanilla
   [14:20:46] [Download-2/INFO]: Could not authorize you against Realms server: java.lang.RuntimeException: Failed to parse into SignedJWT: 0
   [14:20:46] [Download-2/ERROR]: Failed to fetch Realms feature flags
   com.mojang.realmsclient.exception.RealmsServiceException: Realms authentication error with message 'java.lang.RuntimeException: Failed to parse into SignedJWT: 0'
   java.util.concurrent.CompletionException: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]
   	at java.base/java.util.concurrent.CompletableFuture.wrapInCompletionException(CompletableFuture.java:323)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]

### 12111-fabric: 1.21.11 {'loader': 'fabric', 'renderer': 'MOBILEGLUES'}
hitos (ms desde el inicio del proceso): {'jvmStart': 912, 'bootstrap': 27669, 'window': 29255, 'graphicsReady': 30574, 'firstFrame': 33018, 'resourcesLoaded': 41951} | salida: None | gráficos: None
memoria del launcher antes de jugar: None MB, durante: 49 MB; juego: 1118 MB
    ['frame=[0,128][1280,720]']
entrada al mundo: 55933
cuadros registrados: 2384 bytes
   OpenGL ES Version: OpenGL ES 3.1 (310)
   [14:27:34] [main/WARN]: Sodium has applied one or more workarounds to prevent crashes or other issues on your system: [NO_ERROR_CONTEXT_UNSUPPORTED]
   [14:27:46] [Render thread/INFO]: Setting user: Player
   [14:27:47] [Download-2/ERROR]: Failed to fetch user properties
   com.mojang.authlib.exceptions.InvalidCredentialsException: Status: 401
   	at knot//com.mojang.authlib.exceptions.MinecraftClientHttpException.toAuthenticationException(MinecraftClientHttpException.java:59)
   Caused by: com.mojang.authlib.exceptions.MinecraftClientHttpException: Status: 401
   [14:27:47] [Render thread/INFO]: Backend library: LWJGL version 3.3.3-snapshot
   EGLBridge: Binding to OpenGL ES
   [14:27:49] [Render thread/INFO]: OpenGL Vendor: Swung0x48, BZLZHH, Tungsten (SFPEW: MobileGL-Dev)
   [14:27:49] [Render thread/INFO]: OpenGL Renderer: Android Emulator OpenGL ES Translator (llvmpipe (LLVM 22.1.2, 256 bits)) | OpenGL ES 3.1 (SFPEW 26.11-dev)
   [14:27:49] [Render thread/INFO]: OpenGL Version: 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
   [14:27:50] [Render thread/INFO]: GPU: Android Emulator OpenGL ES Translator (llvmpipe (LLVM 22.1.2, 256 bits)) | OpenGL ES 3.1 (SFPEW 26.11-dev) (Supports OpenGL 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.1
   [14:27:50] [Render thread/ERROR]: Error while loading the narrator
   com.mojang.text2speech.Narrator$InitializeException: flite returned code 1
   [14:27:50] [Render thread/INFO]: Reloading ResourceManager: vanilla, fabric-api, fabric-api-base, fabric-api-lookup-api-v1, fabric-biome-api-v1, fabric-block-api-v1, fabric-block-view-api-v2, fabric-command-api-v2, fabri
   [14:27:51] [Download-1/INFO]: Could not authorize you against Realms server: java.lang.RuntimeException: Failed to parse into SignedJWT: 0
   [14:27:51] [Download-1/ERROR]: Failed to fetch Realms feature flags
   net.minecraft.class_4355: Realms authentication error with message 'java.lang.RuntimeException: Failed to parse into SignedJWT: 0'
   [14:28:00] [Render thread/INFO]: Sound engine started
   [14:28:06] [IO-Worker-1/INFO]: Could not authorize you against Realms server: java.lang.RuntimeException: Failed to parse into SignedJWT: 0
   [14:28:06] [IO-Worker-1/ERROR]: Couldn't connect to realms
   net.minecraft.class_4355: Realms authentication error with message 'java.lang.RuntimeException: Failed to parse into SignedJWT: 0'

