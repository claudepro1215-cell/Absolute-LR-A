package dev.absolutelr.camera.capture

import android.hardware.camera2.CameraMetadata

enum class WbPreset(val label: String, val awb: Int) {
    AUTO("Auto", CameraMetadata.CONTROL_AWB_MODE_AUTO),
    DAYLIGHT("Día", CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT),
    CLOUDY("Nublado", CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT),
    SHADE("Sombra", CameraMetadata.CONTROL_AWB_MODE_SHADE),
    TUNGSTEN("Cálida", CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT),
    FLUORESCENT("Fluor.", CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT),
}

/** Manual controls. null = automatic. */
data class ProSettings(
    val iso: Int? = null,
    val shutterNs: Long? = null,
    val wb: WbPreset = WbPreset.AUTO,
    val focusDiopters: Float? = null,
    /** Also save the reference frame as DNG. */
    val dng: Boolean = false,
) {
    val manualExposure: Boolean get() = iso != null || shutterNs != null
}

enum class FlashSetting(val label: String) { OFF("Sin flash"), AUTO("Flash auto"), ON("Flash") }
