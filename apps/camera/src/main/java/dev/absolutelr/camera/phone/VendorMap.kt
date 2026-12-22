package dev.absolutelr.camera.phone

/**
 * What the manufacturer's part of the camera can do, told by the names of the parameters that this phone publishes to an ordinary
 * app. Reading names changes nothing. A name is a hint, not a proof: that a function works is only shown by a picture.
 */
object VendorMap {
    private val FUNCTIONS = listOf(
        "Noche multicuadro" to listOf("supernight", "super.night", "nightmotion"),
        "Fusión de cuadros (MFNR y otras)" to listOf("mfnr", "swmf", "hht", "multiframe", "capturefusion"),
        "HDR" to listOf(".hdr", "hdrvideo", "mfhdr", "xdr", "ae_bracket"),
        "Alta resolución y remosaico" to listOf("remosaic", "quadra_cfa", "qcfa", "ultrapixel"),
        "Superresolución y zoom" to listOf("superresolution", ".sat.", "hdr.sr", "insensorzoom", "extendedmaxzoom", "fovcrop"),
        "Reconocimiento de escena" to listOf(".asd", ".misd", "ai.add", "scene"),
        "Retrato" to listOf("bokeh", "portrait", "depurple"),
        "Belleza" to listOf("beauty", "softlight", "protraitrepair"),
        "Obturador inteligente" to listOf("aishutter", "motiondetection", "motioncapture"),
        "Procesador de fotos del sistema (MIVI)" to listOf("mivi", "algoup", "snapshotalgo", "parallel"),
        "Video" to listOf("video", "hfr", "eis"),
    )

    fun functionOf(key: String): String? { val k = key.lowercase(); return FUNCTIONS.firstOrNull { (_, words) -> words.any { it in k } }?.first }
    fun isVendor(key: String) = !key.startsWith("android.") && !key.startsWith("com.google.")

    /** function → names, in the order of [FUNCTIONS]. */
    fun group(keys: Collection<String>): Map<String, List<String>> {
        val by = keys.filter { isVendor(it) }.distinct().mapNotNull { k -> functionOf(k)?.let { it to k } }.groupBy({ it.first }, { it.second })
        return FUNCTIONS.mapNotNull { (n, _) -> by[n]?.let { n to it.sorted() } }.toMap()
    }
}
