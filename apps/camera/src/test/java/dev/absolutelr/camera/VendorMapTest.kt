package dev.absolutelr.camera

import dev.absolutelr.camera.phone.VendorMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VendorMapTest {
    @Test fun `names are sorted by what they are for`() {
        assertEquals("Noche multicuadro", VendorMap.functionOf("xiaomi.supernight.raw.enabled"))
        assertEquals("Fusión de cuadros (MFNR y otras)", VendorMap.functionOf("xiaomi.mfnr.frameNum"))
        assertEquals("HDR", VendorMap.functionOf("xiaomi.hdr.hdrChecker"))
        assertEquals("Alta resolución y remosaico", VendorMap.functionOf("org.codeaurora.qcamera3.quadra_cfa.activeArraySize"))
        assertEquals("Procesador de fotos del sistema (MIVI)", VendorMap.functionOf("com.xiaomi.mivi2.outputSize"))
        assertNull(VendorMap.functionOf("org.codeaurora.qcamera3.saturation.use_saturation"))
    }

    @Test fun `what belongs to Android is not of the manufacturer`() {
        val g = VendorMap.group(listOf("android.control.sceneMode", "xiaomi.supernight.enabled", "xiaomi.supernight.enabled", "xiaomi.remosaic.enabled"))
        assertEquals(listOf("xiaomi.supernight.enabled"), g["Noche multicuadro"])
        assertEquals(2, g.size)
        assertTrue(VendorMap.isVendor("xiaomi.x") && !VendorMap.isVendor("android.x"))
    }
}
