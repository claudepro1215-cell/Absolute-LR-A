# com.android.camera 5.3.001580.0

- Tamaño: 204 MB · SHA-256 `19d2712949751950a666d91e352b64cb1b23b8796dc05204bf26fcc881c784ed`
- Firma: 1.2.840.113549.1.9.1=miui@xiaomi.com,CN=MIUI,OU=MIUI,O=Xiaomi,L=Beijing,ST=Beijing,C=CN · SHA-256 c9009d01ebf9f5d0302bc71b2fe9aa9a47a432bba17308a3111b75d7b2149025
- Identidad compartida con el sistema: no

## Permisos

58 en total.

- **Solo para apps del sistema (12):** CONTROL_DEVICE_STATE, CONTROL_DISPLAY_BRIGHTNESS, DEVICE_POWER, INJECT_EVENTS, INTERACT_ACROSS_USERS, INTERACT_ACROSS_USERS_FULL, LOG_COMPAT_CHANGE, READ_COMPAT_CHANGE_CONFIG, START_ACTIVITIES_FROM_BACKGROUND, SYSTEM_CAMERA, WRITE_MEDIA_STORAGE, WRITE_SECURE_SETTINGS
- **Propios del fabricante (14):** com.miui.bugreport.permission.DUMP_CACHED_LOG, com.miui.gallery.permission.BIND_SERVICE, com.miui.gallery.permission.MEDIA_SCANNER, com.miui.maintenancemode.model.MaintenanceModeProvider.read, com.miui.maintenancemode.model.MaintenanceModeProvider.write, com.miui.powerkeeper.permission.KILL_CAMERA, com.miui.security.permission.DETECT_TEXT, com.miui.securitycenter.permission.PERM_USE_INFO, com.miui.securitycenter.permission.SYSTEM_PERMISSION_DECLARE, com.xiaomi.mi_connect_service.permission.RECEIVE_ENDPOINT, com.xiaomi.permission.CLOUD_MANAGER, com.xiaomi.scanner.receiver.RECEIVER, miui.permission.BUGREPORT, miui.permission.DUMP_CACHED_LOG

## Puertas de entrada que otras apps pueden usar

- activity `Camera`: android.intent.action.MAIN, android.media.action.STILL_IMAGE_CAMERA_SECURE, com.android.camera.action.IDPHOTO, com.xiaomi.camera.action.VIDEO_CAST
- activity `OneShotCamera`: android.media.action.IMAGE_CAPTURE, android.media.action.IMAGE_CAPTURE_SECURE, android.media.action.VIDEO_CAPTURE
- activity `AssistantCamera`: android.media.action.STILL_IMAGE_CAMERA, android.media.action.STILL_IMAGE_CAMERA_SECURE
- activity `CameraPreferenceActivity`: android.intent.action.SEARCH, android.service.quicksettings.action.QS_TILE_PREFERENCES, miui.intent.action.APP_SETTINGS
- activity-alias `AgentCamera`: hyperos.action.AIACTION_ACTIVITY
- activity-alias `VideoCamera`: android.media.action.VIDEO_CAMERA
- activity-alias `VoiceCamera` (exige com.xiaomi.camera.AUX_CONTROL): android.media.action.VOICE_COMMAND
- service `RemoteControlService`: com.xiaomi.camera.REMOTE_CONTROL_SERVICE_BIND
- service `MIVIParallelService`
- service `VideoCastTileService` (exige android.permission.BIND_QUICK_SETTINGS_TILE): android.service.quicksettings.action.QS_TILE
- service `DocumentTileService` (exige android.permission.BIND_QUICK_SETTINGS_TILE): android.service.quicksettings.action.QS_TILE
- provider `CameraAgentProvider`: hyperos.action.AIACTION_PROVIDER
- provider `CameraSettingsSearchProvider`: miui.intent.action.SETTINGS_SEARCH_PROVIDER
- provider `SplashProvider` (exige com.android.camera.permission.SPLASH)
- provider `MiviInfoContentProvider`
- provider `ParallelProcessProvider`
- provider `DumpLogProvider` (exige com.miui.bugreport.permission.DUMP_CACHED_LOG): com.miui.bugreport.intent.ACTION_DUMP_CACHED_LOG
- receiver `SnapKeyReceiver` (exige com.xiaomi.camera.AUX_CONTROL): miui.intent.action.CAMERA_KEY_BUTTON
- receiver `CameraButtonIntentReceiver`: android.intent.action.CAMERA_BUTTON
- receiver `PreloadReceiver`: android.intent.action.BOOT_COMPLETED, miui.intent.action.POPUP_UPDOWN_FAILED
- receiver `PriorityStorageBroadcastReceiver`: miui.intent.action.PRIORITY_STORAGE
- receiver `ResetPreferenceBroadcastReceiver` (exige com.android.camera.permission.RESET_PREF): miui.intent.action.RESET_CAMERA_PREF
- receiver `CameraFiltersWidgetProvider`: android.appwidget.action.APPWIDGET_UPDATE
- receiver `CameraLensWidgetProvider`: android.appwidget.action.APPWIDGET_UPDATE
- receiver `CameraLens2WidgetProvider`: android.appwidget.action.APPWIDGET_UPDATE

## Bibliotecas nativas

| Biblioteca | MB | Pide al sistema |
|---|---|---|
| libDocumentProcess.so | 9.73 | libOpenCL.so |
| libmiffmpeg.so | 7.06 | – |
| libbarhopper_v3.so | 4.42 | – |
| libijkffmpeg.so | 3.71 | – |
| libmulti-wakeup-engine.so | 3.51 | – |
| libMiVideoSDK.so | 2.19 | – |
| libcamera_requestutil_jni.so | 2.07 | – |
| libAIPOSE.so | 1.61 | – |
| libc++_shared.so | 0.91 | – |
| libc++.so | 0.84 | – |
| libcamera_memory_util_jni.so | 0.81 | – |
| libvideo_extra_interpolator.so | 0.53 | – |
| libijksdl.so | 0.49 | – |
| libturbojpeg.so | 0.47 | – |
| libyuv.so | 0.42 | – |
| libijkplayer.so | 0.37 | – |
| libjpeg.so | 0.37 | – |
| librender_engine.so | 0.33 | – |
| libmialgo_saliency.so | 0.18 | libOpenCL.so, libcdsprpc.so, libmialgo_ai_vision.so |
| libxcrash_dumper.so | 0.13 | – |
| libdmabufheap.so | 0.09 | – |
| libxcrash.so | 0.08 | – |
| libmialgo_saliency_jni.so | 0.07 | – |
| libmiocr_wrapper.so | 0.06 | libmiocr.so |
| libCameraEffectJNI.so | 0.05 | – |
| libcamera_mi_handgesture.so | 0.03 | – |
| libcamera_yuv_jni.so | 0.02 | – |
| libion.so | 0.02 | – |
| libcamera_video_mein_algo_jni.so | 0.01 | libxmi_slow_motion_mein.so, libmialgo_utils.so |
| libYuvWatermark.so | 0.01 | – |
| libvideo_extra_color_converter.so | 0.01 | – |

**Bibliotecas que no trae y pide al teléfono:** androidx.window.extensions, androidx.window.sidecar, libOpenCL.so, libSNPE.so, libcamera_algoup_jni.xiaomi.so, libcamera_imagecodec_jni.xiaomi.so, libcamera_ispinterface_jni.xiaomi.so, libcamera_jpegutil_jni.xiaomi.so, libcdsprpc.so, libmialgo_ai_vision.so, libmialgo_utils.so, libmiocr.so, libneuron_adapter.so, libneuron_adapter_mgvi.so, libneuronusdk_adapter.mtk.so, libxmi_slow_motion_mein.so, miui-cameraopt

## Parámetros privados de cámara que conoce

| Función | Cantidad | Ejemplos |
|---|---|---|
| Noche multicuadro | 22 | `com.xiaomi.camera.supportedfeatures.MfnrSupernight`, `com.xiaomi.capabilities.MIVISuperNightSupportMask`, `com.xiaomi.supernight.icon.mode`, `com.xiaomi.supernight.se.zoomRatio` |
| Fusión de cuadros | 25 | `com.mediatek.mfnrfeature.dozipwithbss`, `com.xiaomi.capabilities.mfnr_bokeh_supported`, `com.xiaomi.capturefusion.auxsensorId`, `com.xiaomi.capturefusion.isPipelineReady` |
| HDR | 33 | `com.mediatek.hdrfeature.availableHdrModesVideo`, `com.mediatek.hdrfeature.hdrMode`, `com.mediatek.streamingfeature.hdr10`, `com.mediatek.streamingfeature.hdrSpec` |
| Alta resolución y remosaico | 10 | `com.mediatek.control.capture.remosaicenable`, `com.xiaomi.camera.supportedfeatures.remosaicyuvlpnr`, `com.xiaomi.qcfa.customSizes`, `com.xiaomi.qcfa.expectSize` |
| Superresolución y zoom | 20 | `com.xiaomi.camera.supportedfeatures.fovCrop`, `com.xiaomi.camera.supportedfeatures.insensorzoom`, `com.xiaomi.scaler.availableSuperResolutionStreamConfigurations`, `org.codeaurora.qcamera3.platformCapabilities.ExtendedMaxZoom` |
| Reconocimiento de escena | 41 | `com.xiaomi.ai.asd.availableSceneMode`, `com.xiaomi.ai.misd.MiAlgoAsdVersion`, `xiaomi.ai.add.enabled`, `xiaomi.ai.add.lensDirtyDetected` |
| Retrato | 55 | `com.xiaomi.camera.bokehinfo.AvailableTargetFpsRanges`, `com.xiaomi.camera.bokehinfo.bokehApertureAbilityMap`, `com.xiaomi.camera.bokehinfo.bokehZoomRatio`, `com.xiaomi.camera.bokehinfo.bokehZoomRatioMap` |
| Belleza | 64 | `com.xiaomi.beauty.availableOptions`, `com.xiaomi.beauty.optionconfig.supported`, `com.xiaomi.camera.supportedfeatures.beautyMakeup`, `com.xiaomi.camera.supportedfeatures.beautyVersion` |
| Obturador inteligente | 7 | `com.xiaomi.aishutter.misc`, `com.xiaomi.aishutter.supported`, `xiaomi.aishutter.enabled`, `xiaomi.aishutter.existmotion` |
| Procesador de fotos del sistema (MIVI) | 18 | `com.xiaomi.algoup`, `com.xiaomi.camera.algoup.dualCalibrationData`, `com.xiaomi.camera.supportedfeatures.parallelCameraDevice`, `com.xiaomi.mivi2.exif` |
| Video | 71 | `com.xiaomi.camera.rcs.onVideoCastStateChanged`, `com.xiaomi.camera.supportedfeatures.AIEnhancementVideoSupportVersion`, `com.xiaomi.camera.supportedfeatures.dualVideo`, `com.xiaomi.camera.supportedfeatures.isDualVideoPreviewBypassFlushReq` |
| Otros | 388 | `com.mediatek.3afeature.aeMeteringMode`, `com.mediatek.3afeature.aishutCapture`, `com.mediatek.3afeature.aishutExposuretime`, `com.mediatek.3afeature.aishutISO` |

## Clases por paquete

com.google.android (5882), org.openxmlformats.schemas (3135), org.apache.poi (2320), com.android.camera (2173), com.google.common (1964), org.apache.xmlbeans (1491), com.xiaomi.ai (1421), io.reactivex.internal (1372), com.faceunity.core (925), com.android.camera2 (783), com.bumptech.glide (593), com.xiaomi.idm (400), com.google.protobuf (358), androidx.core.view (320), kotlinx.coroutines.flow (290), androidx.appcompat.widget (237), com.xiaomi.onetrack (230), androidx.recyclerview.widget (213), androidx.constraintlayout.core (198), com.google.mlkit (188), miuix.appcompat.internal (181), com.iqiyi.android (175), androidx.core.app (167), com.google.gson (165), androidx.fragment.app (153)
