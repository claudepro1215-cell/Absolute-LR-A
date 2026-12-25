# Emulador · corrida 6 · 2156f5afe7aa12c662bdfff67a2b29c1fce51734
compilación: success / juego: success

yes: standard output: Broken pipe

* daemon not running; starting now at tcp:5037
* daemon started successfully
iniciado en 84 s
Performing Streamed Install
Success
Android 14 | GLES 196608 | vulkan ranchu | Physical size: 1280x720
['DisplayCutout{insets=Rect(0, 128 - 0, 0) waterfall=Insets{left=0, top=0, right=0, bottom=0']
memoria del launcher: 54 MB
VULKAN VulkanInfo(major=1, minor=3, patch=0, extensions=[VK_KHR_incremental_present, VK_EXT_swapchain_maintenance1, VK_KHR_vulkan_memory_model, VK_KHR_maintenance1, VK_KHR_maintenance2, VK_KHR_maintenance3, VK_KHR_bind_memory2, VK_KHR_dedicated_allocation, VK_KHR_get_memory_requirements2, VK_KHR_sampler_ycbcr_conversion, VK_KHR_shader_subgroup_extended_types, VK_EXT_subgroup_size_control, VK_EXT_provoking_vertex, VK_EXT_line_rasterization, VK_KHR_shader_terminate_invocation, VK_EXT_primitive_topology_list_restart, VK_EXT_load_store_op_none, VK_EXT_image_robustness, VK_EXT_custom_border_color, 
instalar {'version': '1.8.9'}: INSTALADO 1.8.9 en 44717 ms
instalar {'version': '26.4.1'}: INSTALADO 26.4.1 en 111855 ms
instalar {'version': '1.21.11'}: INSTALADO 1.21.11 en 22151 ms

### 189-gl4es: 1.8.9 {'renderer': 'GL4ES'}
hitos (ms desde el inicio del proceso): {'jvmStart': 653, 'bootstrap': 2675, 'window': 3865, 'resourcesLoaded': 5887, 'firstFrame': 5043} | salida: None
memoria del launcher antes de jugar: 69 MB, durante: 57 MB; juego: 675 MB
    ['frame=[0,128][1280,720]']
cuadros registrados: 4464 bytes
   glGetError() always return GL_NOERROR
   Targeting OpenGL 2.1
   [13:52:34] [Client thread/INFO]: Setting user: Player
   java.lang.NullPointerException
   EGLBridge: Binding to OpenGL ES
   [13:52:36] [Client thread/INFO]: Reloading ResourceManager: Default
   [13:52:37] [Client thread/ERROR]: Couldn't initialize twitch stream
   [13:52:37] [Sound Library Loader/INFO]: Sound engine started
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

### 2641-vulkan: 26.4.1 {'renderer': 'VULKAN'}
hitos (ms desde el inicio del proceso): {'jvmStart': 970, 'bootstrap': 12229, 'window': 12364, 'firstFrame': 14031} | salida: None
memoria del launcher antes de jugar: None MB, durante: 41 MB; juego: 803 MB
    ['frame=[0,128][1280,720]']
cuadros registrados: 800 bytes
   OpenGL ES Version: OpenGL ES 3.0 (300)
   EGLBridge: LWJGL-side Vulkan loader requested the Vulkan handle
   [13:53:47] [Render thread/INFO]: Setting user: Player
   [13:53:48] [Render thread/INFO]: Backend library: LWJGL version 3.4.1-snapshot+SNAPSHOT
   [13:53:48] [Render thread/WARN]: Device [SwiftShader Device (Subzero)] does not support required features from FeatureSet [Minecraft base required], missing: [VkPhysicalDeviceVertexAttributeDivisorFeaturesEXT.vertexAttri
   [13:53:48] [Render thread/ERROR]: Failed to create backend Vulkan
   com.mojang.renderpearl.api.device.BackendCreationException: Device missing capabilities
   	at com.mojang.renderpearl.backend.vulkan.VulkanBackend.checkDeviceSuitability(VulkanBackend.java:401)
   	at com.mojang.renderpearl.backend.vulkan.VulkanBackend.findPhysicalDevice(VulkanBackend.java:247)
   	at com.mojang.renderpearl.backend.vulkan.VulkanBackend.createDevice(VulkanBackend.java:146)
   [13:53:48] [Download-2/ERROR]: Failed to fetch user properties
   com.mojang.authlib.exceptions.InvalidCredentialsException: Status: 401
   	at com.mojang.authlib.exceptions.MinecraftClientHttpException.toAuthenticationException(MinecraftClientHttpException.java:67)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=ErrorResponse[path=/player/attributes, error=null, errorMessage=null, details=null]]
   	at com.mojang.authlib.minecraft.client.MinecraftClient.buildHttpException(MinecraftClient.java:186)
   [13:53:48] [Render thread/INFO]: Using graphics backend OpenGL, using drivers: 4.0.0 MobileGlues 2.0.1·Dev1 (with Simple FPE Wrapper 26.11-dev, GIT@3042d8a)
   [13:53:48] [Render thread/INFO]: Using graphics device: Android Emulator OpenGL ES Translator (Google SwiftShader) | OpenGL ES 3.0 (SFPEW 26.11-dev) (Swung0x48, BZLZHH, Tungsten (SFPEW: MobileGL-Dev))
   [13:53:49] [Render thread/ERROR]: Error while loading the narrator
   com.mojang.text2speech.Narrator$InitializeException: flite returned code 1
   [13:53:49] [Render thread/INFO]: Reloading ResourceManager: vanilla, vanilla
   [13:53:49] [Download-2/INFO]: Could not authorize you against Realms server: java.lang.RuntimeException: Failed to parse into SignedJWT: 0
   [13:53:49] [Download-2/ERROR]: Failed to fetch Realms feature flags
   com.mojang.realmsclient.exception.RealmsServiceException: Realms authentication error with message 'java.lang.RuntimeException: Failed to parse into SignedJWT: 0'
   java.util.concurrent.CompletionException: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]
   	at java.base/java.util.concurrent.CompletableFuture.wrapInCompletionException(CompletableFuture.java:323)
   Caused by: MinecraftClientHttpException[type=HTTP_ERROR, status=401, response=null]
   [13:53:53] [Render thread/ERROR]: Couldn't compile vertex shader for pipeline (minecraft:core/terrain): ERROR: 0:2: 'GL_EXT_texture_buffer' : extension is not supported
   ERROR: 0:54: 'usamplerBuffer' : Illegal use of reserved word 
   ERROR: 0:54: 'usamplerBuffer' : syntax error
   [13:53:53] [Render thread/ERROR]: Couldn't compile vertex shader for pipeline (minecraft:core/terrain): ERROR: 0:2: 'GL_EXT_texture_buffer' : extension is not supported
   ERROR: 0:54: 'usamplerBuffer' : Illegal use of reserved word 
   ERROR: 0:54: 'usamplerBuffer' : syntax error
   [13:53:53] [Render thread/ERROR]: Couldn't compile vertex shader for pipeline (minecraft:core/terrain): ERROR: 0:2: 'GL_EXT_texture_buffer' : extension is not supported
   ERROR: 0:54: 'usamplerBuffer' : Illegal use of reserved word 
   ERROR: 0:54: 'usamplerBuffer' : syntax error
   [13:53:53] [Render thread/ERROR]: Couldn't compile vertex shader for pipeline (minecraft:core/terrain): ERROR: 0:2: 'GL_EXT_texture_buffer' : extension is not supported
   ERROR: 0:54: 'usamplerBuffer' : Illegal use of reserved word 
   ERROR: 0:54: 'usamplerBuffer' : syntax error
   [13:53:54] [Render thread/ERROR]: Couldn't compile vertex shader for pipeline (minecraft:core/terrain): ERROR: 0:2: 'GL_EXT_texture_buffer' : extension is not supported
   ERROR: 0:54: 'usamplerBuffer' : Illegal use of reserved word 
   ERROR: 0:54: 'usamplerBuffer' : syntax error
   [13:53:54] [Render thread/ERROR]: Couldn't compile vertex shader for pipeline (minecraft:core/terrain): ERROR: 0:2: 'GL_EXT_texture_buffer' : extension is not supported
   ERROR: 0:54: 'usamplerBuffer' : Illegal use of reserved word 
   ERROR: 0:54: 'usamplerBuffer' : syntax error

### 12111-zink: 1.21.11 {'renderer': 'ZINK'}
hitos (ms desde el inicio del proceso): {'jvmStart': 815, 'bootstrap': 11000, 'window': 11408} | salida: -1
memoria del launcher antes de jugar: None MB, durante: 51 MB; juego: None MB
cuadros registrados: stat: 'files/sessions/20261225-135909/frames.bin': No such file or directory bytes
   [13:59:21] [Render thread/INFO]: Setting user: Player
   [13:59:21] [Render thread/INFO]: Backend library: LWJGL version 3.3.3-snapshot+SNAPSHOT
   java.lang.IllegalStateException: Can't getDevice() before it was initialized
   java.lang.IllegalArgumentException: No window pointer found: 0
   	Backend library: LWJGL version 3.3.3-snapshot+SNAPSHOT
   …últimas líneas:
      	Graphics card #0 VRAM (MiB): 0.00
      	Graphics card #0 deviceId: unknown
      	Graphics card #0 versionInfo: unknown
      	Virtual memory max (MiB): 9934.95
      	Virtual memory used (MiB): 2409.34
      	Swap memory total (MiB): 5960.97
      	Swap memory used (MiB): 142.25
      	Space in storage for jna.tmpdir (MiB): available: 9403.38, total: 11937.21
      	Space in storage for org.lwjgl.system.SharedLibraryExtractPath (MiB): available: 9403.38, total: 11937.21
      	Space in storage for io.netty.native.workdir (MiB): available: 9403.38, total: 11937.21
      	Space in storage for java.io.tmpdir (MiB): available: 9403.38, total: 11937.21
      	Space in storage for workdir (MiB): available: 9403.38, total: 11937.21
      	JVM Flags: 3 total; -Xbootclasspath/a:/data/user/0/dev.absolutelr.mc/files/runtime/caciocavallo17/cacio-agent.jar:/data/user/0/dev.absolutelr.mc/files/runtime/caciocavallo17/cacio-shared-1.19.1-SNAPSHOT.jar:/data/user/0/dev.absolutelr.mc/f
      	Debug Flags: 0 total; 
      	Launched Version: 1.21.11
      	Launcher name: absolute-lr
      	Backend library: LWJGL version 3.3.3-snapshot+SNAPSHOT
      	Backend API: Unknown
      	Window size: <not initialized>
      	GFLW Platform: x11
      	Render Extensions: ERR
      	GL debug messages: <no renderer available>
      	Is Modded: Probably not. Client jar signature and brand is untouched
      	Universe: 404
      	Type: Client (map_client.txt)
      	Locale: en_US
      	System encoding: UTF-8
      	File encoding: UTF-8
      	CPU: 4x ranchu
      #@!@# Game crashed! Crash report saved to: #@!@# /data/user/0/dev.absolutelr.mc/files/launcher/instances/auto-1.21.11/crash-reports/crash-2026-12-25_13.59.22-client.txt

