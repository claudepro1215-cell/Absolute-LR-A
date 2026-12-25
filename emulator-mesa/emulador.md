# Emulador · corrida 8 · 628afdb6699084251d6471967b756ce61d141585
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
iniciado en 100 s
Performing Streamed Install
Success
Android 16 | GLES 196609 | vulkan ranchu | Physical size: 1280x720
['DisplayCutout{insets=Rect(0, 128 - 0, 0) waterfall=Insets{left=0, top=0, right=0, bottom=0']
memoria del launcher: 58 MB
VULKAN VulkanInfo(major=1, minor=3, patch=0, extensions=[VK_KHR_incremental_present, VK_EXT_swapchain_maintenance1, VK_KHR_swapchain_mutable_format, VK_KHR_bind_memory2, VK_KHR_buffer_device_address, VK_KHR_create_renderpass2, VK_KHR_dedicated_allocation, VK_KHR_descriptor_update_template, VK_KHR_dynamic_rendering, VK_KHR_external_fence, VK_KHR_external_fence_fd, VK_KHR_external_memory, VK_KHR_external_semaphore, VK_KHR_external_semaphore_fd, VK_KHR_get_memory_requirements2, VK_KHR_image_format_list, VK_KHR_line_rasterization, VK_KHR_maintenance1, VK_KHR_maintenance2, VK_KHR_maintenance3, VK_K
instalar {'version': '26.4.1'}: INSTALADO 26.4.1 en 113564 ms

### 2641-vulkan: 26.4.1 {'renderer': 'VULKAN'}
hitos (ms desde el inicio del proceso): {'jvmStart': 1493, 'bootstrap': 13029, 'window': 13161, 'graphicsReady': 13645, 'firstFrame': 15103} | salida: None | gráficos: OpenGL, 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
memoria del launcher antes de jugar: 66 MB, durante: 74 MB; juego: None MB
    []
entrada al mundo: None
cuadros registrados: 648 bytes
   OpenGL ES Version: OpenGL ES 3.1 (310)
   EGLBridge: LWJGL-side Vulkan loader requested the Vulkan handle
   [14:40:54] [Render thread/INFO]: Setting user: Player
   [14:40:54] [Render thread/INFO]: Backend library: LWJGL version 3.4.1-snapshot+SNAPSHOT
   [14:40:54] [Render thread/ERROR]: Failed to create backend Vulkan
   com.mojang.renderpearl.api.device.BackendCreationException: No Vulkan capable devices
   	at com.mojang.renderpearl.backend.vulkan.VulkanBackend.findPhysicalDevice(VulkanBackend.java:274)
   	at com.mojang.renderpearl.backend.vulkan.VulkanBackend.createDevice(VulkanBackend.java:146)
   [14:40:54] [Render thread/INFO]: Using graphics backend OpenGL, using drivers: 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
   [14:40:54] [Render thread/INFO]: Using graphics device: Android Emulator OpenGL ES Translator (llvmpipe (LLVM 22.1.2, 256 bits)) | OpenGL ES 3.1 (SFPEW 26.11-dev) (Swung0x48, BZLZHH, Tungsten (SFPEW: MobileGL-Dev))
   [14:40:55] [Download-2/ERROR]: Failed to fetch user properties
   com.mojang.authlib.exceptions.InvalidCredentialsException: Status: 401
   	at com.mojang.authlib.exceptions.MinecraftClientHttpException.toAuthenticationException(MinecraftClientHttpException.java:67)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=ErrorResponse[path=/player/attributes, error=null, errorMessage=null, details=null]]
   	at com.mojang.authlib.minecraft.client.MinecraftClient.buildHttpException(MinecraftClient.java:186)
   [14:40:55] [Render thread/ERROR]: Error while loading the narrator
   com.mojang.text2speech.Narrator$InitializeException: flite returned code 1
   [14:40:55] [Render thread/INFO]: Reloading ResourceManager: vanilla, vanilla
   [14:40:56] [Download-2/INFO]: Could not authorize you against Realms server: java.lang.RuntimeException: Failed to parse into SignedJWT: 0
   [14:40:56] [Download-2/ERROR]: Failed to fetch Realms feature flags
   com.mojang.realmsclient.exception.RealmsServiceException: Realms authentication error with message 'java.lang.RuntimeException: Failed to parse into SignedJWT: 0'
   java.util.concurrent.CompletionException: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]
   	at java.base/java.util.concurrent.CompletableFuture.wrapInCompletionException(CompletableFuture.java:323)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]

### 2641-mobileglues: 26.4.1 {'renderer': 'MOBILEGLUES'}
hitos (ms desde el inicio del proceso): {'jvmStart': 2130, 'bootstrap': 13863, 'window': 14067, 'graphicsReady': 14461, 'firstFrame': 15853} | salida: None | gráficos: OpenGL, 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
memoria del launcher antes de jugar: None MB, durante: 47 MB; juego: None MB
    []
entrada al mundo: None
cuadros registrados: 592 bytes
   OpenGL ES Version: OpenGL ES 3.1 (310)
   EGLBridge: LWJGL-side Vulkan loader requested the Vulkan handle
   [14:46:38] [Render thread/INFO]: Setting user: Player
   [14:46:38] [Render thread/INFO]: Backend library: LWJGL version 3.4.1-snapshot+SNAPSHOT
   [14:46:38] [Render thread/INFO]: Using graphics backend OpenGL, using drivers: 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
   [14:46:38] [Render thread/INFO]: Using graphics device: Android Emulator OpenGL ES Translator (llvmpipe (LLVM 22.1.2, 256 bits)) | OpenGL ES 3.1 (SFPEW 26.11-dev) (Swung0x48, BZLZHH, Tungsten (SFPEW: MobileGL-Dev))
   [14:46:39] [Download-2/ERROR]: Failed to fetch user properties
   com.mojang.authlib.exceptions.InvalidCredentialsException: Status: 401
   	at com.mojang.authlib.exceptions.MinecraftClientHttpException.toAuthenticationException(MinecraftClientHttpException.java:67)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=ErrorResponse[path=/player/attributes, error=null, errorMessage=null, details=null]]
   	at com.mojang.authlib.minecraft.client.MinecraftClient.buildHttpException(MinecraftClient.java:186)
   [14:46:39] [Render thread/ERROR]: Error while loading the narrator
   com.mojang.text2speech.Narrator$InitializeException: flite returned code 1
   [14:46:40] [Render thread/INFO]: Reloading ResourceManager: vanilla, vanilla
   [14:46:40] [Download-1/INFO]: Could not authorize you against Realms server: java.lang.RuntimeException: Failed to parse into SignedJWT: 0
   [14:46:40] [Download-1/ERROR]: Failed to fetch Realms feature flags
   com.mojang.realmsclient.exception.RealmsServiceException: Realms authentication error with message 'java.lang.RuntimeException: Failed to parse into SignedJWT: 0'
   java.util.concurrent.CompletionException: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]
   	at java.base/java.util.concurrent.CompletableFuture.wrapInCompletionException(CompletableFuture.java:323)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]

