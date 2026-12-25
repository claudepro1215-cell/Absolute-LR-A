package dev.absolutelr.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinderTest {
    private fun door(id: String, title: String, place: Place, vararg words: String) = Door(id, title, place, words.toList(), emptyList())
    private val f = Finder(listOf(
        door("brightness", "Brillo", Place.SCREEN, "luz", "luminosidad"),
        door("auto", "Brillo automático", Place.SCREEN, "adaptable"),
        door("timeout", "Apagar la pantalla", Place.SCREEN, "tiempo de espera", "bloqueo automático"),
        door("font", "Tamaño de letra", Place.SCREEN, "texto", "fuente"),
        door("media", "Multimedia", Place.SOUND, "volumen", "música"),
        door("alarm", "Alarmas", Place.SOUND, "volumen", "despertador"),
        door("tone", "Tono de alarma", Place.SOUND, "melodía", "despertador"),
        door("wifi", "Wi‑Fi", Place.NETWORK, "internet", "red"),
        door("update", "Actualización del sistema", Place.SYSTEM, "ota"),
    ))
    private fun ids(q: String) = f.find(q).map { it.id }

    @Test fun by_its_name() { assertEquals(listOf("brightness", "auto"), ids("brillo").take(2)); assertEquals("font", ids("tamaño")[0]); assertEquals("font", ids("TAMANO DE LETRA")[0]) }
    @Test fun by_another_word() { assertEquals("timeout", ids("tiempo de espera")[0]); assertEquals("media", ids("musica")[0]); assertEquals("font", ids("fuente")[0]) }
    @Test fun with_two_words() { assertEquals("alarm", ids("volumen alarma")[0]); assertEquals("tone", ids("tono alarma")[0]); assertEquals("auto", ids("brillo auto")[0]) }
    @Test fun with_a_typo() { assertEquals("brightness", ids("brlilo")[0]); assertEquals("update", ids("actualisacion")[0]) }
    @Test fun with_or_without_the_dash() { assertEquals("wifi", ids("wifi")[0]); assertEquals("wifi", ids("wi-fi")[0]); assertEquals("wifi", ids("Wi‑Fi")[0]) }
    @Test fun from_the_first_letter() { assertTrue("brightness" in ids("b")); assertTrue(ids("br").first() == "brightness") }
    @Test fun nothing_for_nothing() { assertTrue(ids("").isEmpty()); assertTrue(ids("   ").isEmpty()); assertTrue(ids("xyzxyz").isEmpty()) }
}
