package dev.absolutelr.system

import dev.absolutelr.system.phone.Traits
import dev.absolutelr.system.phone.backstage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which notices are only the trace of something that works behind. The first ones are those of the capture of the 12T Pro. */
class BackstageTest {
    private val quiet = Traits("com.xiaomi.mi_connect_service", "networking", null, fixed = true, service = true, system = true, silent = true, acts = false, live = false, words = "Networking")
    private val earbuds = Traits("com.mi.earphone", "service", null, fixed = true, service = true, system = false, silent = false, acts = false, live = false, words = "Xiaomi Earbuds se está ejecutando en este momento")

    @Test fun `the ones that HyperOS keeps to itself`() {
        assertTrue("Mi Connect", backstage(quiet))
        assertTrue("Segundo espacio", backstage(quiet.copy(packageName = "com.miui.securitycore", service = false, silent = false, words = "Segundo espacio")))
        assertTrue("Servicios de interconectividad", backstage(quiet.copy(words = "Servicios de interconectividad del dispositivo se está ejecutando")))
        assertTrue("Modo rendimiento", backstage(quiet.copy(packageName = "com.miui.securitycenter", service = false)))
        assertTrue("Xiaomi Earbuds", backstage(earbuds))
        assertTrue("the one that LR itself causes", backstage(Traits("android", "com.android.server.wm.AlertWindowNotification - dev.absolutelr.system", null, true, false, true, true, true, false)))
    }

    @Test fun `what is for the person stays in sight`() {
        assertFalse("a message", backstage(Traits("com.whatsapp", "chat", "msg", false, false, false, false, true, false)))
        assertFalse("an update of the system, that can be dismissed", backstage(quiet.copy(fixed = false)))
        assertFalse("the recorder of Xiaomi, with its button to stop", backstage(quiet.copy(acts = true)))
        assertFalse("a download of the system", backstage(quiet.copy(live = true)))
        assertFalse("a call", backstage(quiet.copy(category = "call")))
        assertFalse("how the cable is used", backstage(quiet.copy(packageName = "android", channel = "USB")))
        assertFalse("a trip that makes a sound", backstage(earbuds.copy(words = "Tu viaje llega en 4 min")))
        assertFalse("the way of a map", backstage(earbuds.copy(silent = true, category = "navigation")))
        assertFalse("fixed by an app of the person, that is not a service", backstage(earbuds.copy(service = false)))
    }

    @Test fun `an app of the person that only says that it works`() = assertTrue(backstage(earbuds.copy(silent = true, words = "Buscando mensajes nuevos")))
}
