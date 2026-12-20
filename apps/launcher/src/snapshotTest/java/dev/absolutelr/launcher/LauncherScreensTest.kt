package dev.absolutelr.launcher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import dev.absolutelr.design.CenterMark
import dev.absolutelr.design.GamingMark
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.ClockStyle
import dev.absolutelr.launcher.data.DrawerIndex
import dev.absolutelr.launcher.data.FloatingSide
import dev.absolutelr.launcher.data.IconShape
import dev.absolutelr.launcher.data.IconShaper
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.ui.ClockFace
import dev.absolutelr.launcher.ui.DrawerActions
import dev.absolutelr.launcher.ui.DrawerController
import dev.absolutelr.launcher.ui.DrawerView
import dev.absolutelr.launcher.ui.EcosystemCards
import dev.absolutelr.launcher.ui.HomeContent
import dev.absolutelr.launcher.ui.LauncherTheme
import org.junit.Rule
import org.junit.Test

/**
 * Renders the real launcher composables to PNG for visual review (run with -Psnapshots
 * :apps:launcher:recordPaparazziDebug). App icons are synthetic: adaptive icons in plain colours plus
 * three legacy icons (full-bleed square, already round, irregular) to exercise the circular crop.
 */
class LauncherScreensTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
        maxPercentDifference = 100.0,
    )

    private val me = Process.myUserHandle()
    private fun app(label: String) = AppEntry(
        key = "test/.$label#0", label = label, searchKey = label.lowercase(), component = ComponentName("test", ".$label"),
        user = me, isGame = false, isWorkProfile = false, autoCategory = "other",
    )

    private val palette = mapOf(
        "Calculadora" to 0xFF2E3A46, "Calendario" to 0xFF1A73E8, "Cámara" to 0xFF30343A, "Chrome" to 0xFFF2F2F2,
        "Clash Royale" to 0xFF2C6BD8, "Configuración" to 0xFF5F6B76, "Fotos" to 0xFFFFFFFF, "Gmail" to 0xFFFFFFFF,
        "Instagram" to 0xFFC13584, "LR Camera" to 0xFF0E1318, "Maps" to 0xFF34A853, "Mensajes" to 0xFF1E88E5,
        "Spotify" to 0xFF191414, "Teléfono" to 0xFF0F9D58, "WhatsApp" to 0xFF25D366, "YouTube" to 0xFFFF0000,
    )
    private val legacy = listOf("Galería", "Notas", "Reloj")
    private val apps = (palette.keys + legacy + "LR Center").sortedBy { it.lowercase() }.map(::app)
    private fun byName(n: String) = apps.first { it.label == n }

    /** A glyph for a synthetic icon: the initial, or a simple disc if text can't be drawn here. */
    private fun letter(text: String, color: Int, px: Int = 216): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        runCatching {
            p.textSize = px * 0.26f; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD
            c.drawText(text, px / 2f, px / 2f - (p.descent() + p.ascent()) / 2, p)
        }.onFailure { c.drawCircle(px / 2f, px / 2f, px * 0.12f, p) }
        return b
    }

    /**
     * layoutlib can't construct AdaptiveIconDrawable (the system mask path is missing there), so the
     * adaptive cases are pre-composed exactly as the platform crops them (the middle 72 of 108 dp) and
     * go through IconShaper's full-bleed path; the three legacy icons go through their own paths.
     */
    private fun adaptive(bg: Int, fg: Bitmap, px: Int = 192): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(bg)
        val inset = px * 0.25f
        c.drawBitmap(fg, null, android.graphics.RectF(-inset, -inset, px + inset, px + inset), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun hexagon(px: Int = 288): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0DBD97.toInt() }
        val k = px / 108f * (64f / 512f) // same scale as the generated vector: 64 dp of 108 for 512 units
        val off = px / 2f - 256f * k
        listOf(Triple(119.2f, 31.1f, 119.9f), Triple(163.3f, 15.6f, 160.7f), Triple(210.6f, 7.8f, 191.2f)).forEach { (a, t, l) ->
            for (i in 0 until 6) {
                val ang = Math.toRadians(i * 60.0)
                val nx = Math.cos(ang).toFloat(); val ny = Math.sin(ang).toFloat()
                val path = android.graphics.Path()
                listOf(a - t / 2 to -l / 2, a + t / 2 to -l / 2, a + t / 2 to l / 2, a - t / 2 to l / 2).forEachIndexed { j, (u, v) ->
                    val x = off + (256f + nx * u - ny * v) * k; val y = off + (256f + ny * u + nx * v) * k
                    if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close(); c.drawPath(path, p)
            }
        }
        return b
    }

    private fun drawableFor(e: AppEntry): Drawable {
        val res = paparazzi.context.resources
        return when (e.label) {
            "LR Center" -> BitmapDrawable(res, adaptive(0xFF1A1A1A.toInt(), hexagon()))
            // legacy, full-bleed square artwork
            "Galería" -> BitmapDrawable(res, Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawColor(0xFFF4B400.toInt()); Canvas(it).drawBitmap(letter("G", 0xFF202124.toInt(), 192), 0f, 0f, null)
            })
            // legacy, already round
            "Notas" -> BitmapDrawable(res, Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also {
                val c = Canvas(it); c.drawCircle(96f, 96f, 96f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC107.toInt() })
                c.drawBitmap(letter("N", 0xFF3E2723.toInt(), 192), 0f, 0f, null)
            })
            // legacy, irregular transparent artwork
            "Reloj" -> BitmapDrawable(res, Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also {
                val c = Canvas(it); c.drawCircle(96f, 104f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0E0E0.toInt() })
                c.drawRect(80f, 20f, 112f, 50f, Paint().apply { color = 0xFFB0BEC5.toInt() })
            })
            else -> {
                val bg = palette.getValue(e.label).toInt()
                val light = (bg and 0xFFFFFF) > 0xB0B0B0
                BitmapDrawable(res, adaptive(bg, letter(e.label.take(1), if (light) 0xFF202124.toInt() else 0xFFFFFFFF.toInt(), 288)))
            }
        }
    }

    private fun repo(): AppRepository {
        val cache = HashMap<String, ImageBitmap>()
        return AppRepository(paparazzi.context).apply {
            iconSource = { e, px, shape -> cache.getOrPut("${e.key}|$px|$shape") { IconShaper.render(drawableFor(e), px, shape).asImageBitmap() } }
        }
    }

    @Composable
    private fun Wallpaper(content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1B2430), Color(0xFF0B0F14), Color(0xFF05070A))))) { content() }
    }

    private val favorites = listOf("Teléfono", "Mensajes", "LR Camera", "WhatsApp", "Spotify", "Chrome", "Clash Royale")

    private fun home(settings: LauncherSettings) {
        val r = repo()
        val model = HomeModel(
            favorites = favorites.map { HomeCell.AppCell(byName(it)) },
            dock = listOf("Cámara", "Fotos", "Maps", "Configuración").map(::byName),
            floating = listOf("Gmail", "Calendario", "YouTube", "Instagram", "Notas").map(::byName),
        )
        val letters = apps.groupBy { DrawerIndex.letterOf(it.searchKey) }.toList().sortedBy { it.first }
        paparazzi.snapshot {
            LauncherTheme(settings) {
                Wallpaper {
                    HomeContent(model, settings, letters, r, { _, _ -> }, {}, {}, {}, null, preview = true)
                }
            }
        }
    }

    @Test fun home_niagaraList() = home(LauncherSettings())

    @Test fun home_floatingColumnLeft() = home(LauncherSettings(showFloating = true))

    @Test fun home_floatingRightLabels_iconsLeft() = home(
        LauncherSettings(showFloating = true, floatingSide = FloatingSide.RIGHT, floatingLabels = true, iconSide = dev.absolutelr.launcher.data.IconSide.LEFT),
    )

    @Test fun drawer_list() {
        val r = repo()
        val settings = LauncherSettings()
        val model = DrawerIndex.sectioned(apps, { it.searchKey }, { it.key })
        val actions = DrawerActions({}, { _, _, _ -> }, {}, {}, {}, {}, { emptyList() }, { _, _ -> null }, {}, {})
        paparazzi.snapshot {
            LauncherTheme(settings) {
                val scope = rememberCoroutineScope()
                val drawer = remember { DrawerController(scope).also { it.snapOpen() } }
                Box(Modifier.fillMaxSize().background(Color(0xFF0B0F14))) {
                    DrawerView(DrawerContent.Alphabetical(model), SearchModel(), settings, r, drawer, remember { FocusRequester() }, actions, loaded = true)
                }
            }
        }
    }

    @Test fun clock_formatsAndWidths() {
        paparazzi.snapshot {
            LauncherTheme(LauncherSettings()) {
                Column(Modifier.fillMaxSize().background(Color(0xFF0B0F14)).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(320, 360, 411).forEach { w ->
                        Row(Modifier.fillMaxWidth()) {
                            Box(Modifier.width(w.dp).background(Color(0xFF16202A))) {
                                ClockFace(if (w == 320) "00:00" else if (w == 360) "23:59" else "12:45", "Domingo 20 de diciembre", ClockStyle.LARGE, {}, {})
                            }
                        }
                    }
                    Box(Modifier.width(300.dp).background(Color(0xFF16202A))) { ClockFace("9:05", "Miércoles 30 de septiembre", ClockStyle.LARGE, {}, {}) }
                    Row {
                        Box(Modifier.width(200.dp).background(Color(0xFF16202A))) { ClockFace("08:41", null, ClockStyle.STACKED, {}, {}) }
                        Box(Modifier.width(200.dp).background(Color(0xFF16202A))) { ClockFace("21:47", "Domingo 20", ClockStyle.COMPACT, {}, {}) }
                    }
                }
            }
        }
    }

    @Test fun ecosystem_cardsAndMarks() {
        paparazzi.snapshot {
            LauncherTheme(LauncherSettings()) {
                Column(Modifier.fillMaxSize().background(Color(0xFF0B0F14)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    EcosystemCards(interactive = false)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        listOf(0f, 0.35f, 0.7f).forEach { t ->
                            Box(Modifier.size(110.dp).background(Color(0xFF161616))) { CenterMark(Modifier.fillMaxSize().padding(8.dp), turn = t) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        listOf(0f, 0.5f, 1f).forEach { a ->
                            Box(Modifier.size(110.dp).background(Color(0xFF0A0838))) { GamingMark(Modifier.fillMaxSize().padding(8.dp), advance = a) }
                        }
                    }
                }
            }
        }
    }

    @Test fun icons_circularTreatment() {
        val r = repo()
        paparazzi.snapshot {
            LauncherTheme(LauncherSettings()) {
                Column(Modifier.fillMaxSize().background(Color(0xFF0B0F14)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LrText("Circular (adaptativos + 3 heredados: cuadrado, redondo, irregular)", style = Lr.type.caption)
                    apps.chunked(5).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            row.forEach { e ->
                                val px = 168
                                val bmp = remember(e.key) { IconShaper.render(drawableFor(e), px, IconShape.CIRCLE).asImageBitmap() }
                                Column {
                                    Image(bmp, null, Modifier.size(64.dp))
                                    LrText(e.label, style = Lr.type.caption, maxLines = 1, modifier = Modifier.width(64.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        r.hashCode()
    }
}
