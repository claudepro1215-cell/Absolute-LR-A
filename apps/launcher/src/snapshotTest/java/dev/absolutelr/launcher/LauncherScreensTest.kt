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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import com.android.resources.Density
import com.android.resources.NightMode
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AccentPreset
import dev.absolutelr.launcher.data.Backdrop
import dev.absolutelr.launcher.data.BoxTab
import dev.absolutelr.launcher.data.ClockAlign
import dev.absolutelr.launcher.data.ClockStyle
import dev.absolutelr.launcher.data.Desk
import dev.absolutelr.launcher.data.DeskRules
import dev.absolutelr.launcher.data.DrawerStyle
import dev.absolutelr.launcher.data.EcoStyle
import dev.absolutelr.launcher.data.FontChoice
import dev.absolutelr.launcher.data.Frame
import dev.absolutelr.launcher.data.Hand
import dev.absolutelr.launcher.data.LrApp
import dev.absolutelr.launcher.data.LrAppState
import dev.absolutelr.launcher.data.LrSlot
import dev.absolutelr.launcher.data.DrawerIndex
import dev.absolutelr.launcher.data.FloatingSide
import dev.absolutelr.launcher.data.HomeLayout
import dev.absolutelr.launcher.data.IconPick
import dev.absolutelr.launcher.data.IconPicks
import dev.absolutelr.launcher.data.IconPlace
import dev.absolutelr.launcher.data.IconShape
import dev.absolutelr.launcher.data.IconShaper
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.NameAt
import dev.absolutelr.launcher.data.Side
import dev.absolutelr.launcher.data.Spot
import dev.absolutelr.launcher.ui.AlphabetRail
import dev.absolutelr.launcher.ui.AppBox
import dev.absolutelr.launcher.ui.BarActions
import dev.absolutelr.launcher.ui.BarContent
import dev.absolutelr.launcher.ui.Before
import dev.absolutelr.launcher.ui.BoxActions
import dev.absolutelr.launcher.ui.BoxState
import dev.absolutelr.launcher.ui.ClockFace
import dev.absolutelr.launcher.ui.CustomizeCallbacks
import dev.absolutelr.launcher.ui.CustomizeScreen
import dev.absolutelr.launcher.ui.CustomizeTab
import dev.absolutelr.launcher.ui.DeskEditor
import dev.absolutelr.launcher.ui.DeskSurface
import dev.absolutelr.launcher.ui.DeskTools
import dev.absolutelr.launcher.ui.DrawerController
import dev.absolutelr.launcher.ui.FreeParts
import dev.absolutelr.launcher.ui.HoleLink
import dev.absolutelr.launcher.ui.HoleStill
import dev.absolutelr.launcher.ui.HomeContent
import dev.absolutelr.launcher.ui.HomeMenuContent
import dev.absolutelr.launcher.ui.LauncherTheme
import dev.absolutelr.launcher.ui.LauncherWidgets
import dev.absolutelr.launcher.ui.LeaveContent
import dev.absolutelr.launcher.ui.LrTroubleContent
import dev.absolutelr.launcher.ui.PickIconContent
import dev.absolutelr.launcher.ui.PieceAppContent
import dev.absolutelr.launcher.ui.Space
import dev.absolutelr.launcher.ui.ToolActions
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
        // the Xiaomi 12T Pro: 1220 × 2712 at 480 dpi
        deviceConfig = DeviceConfig.PIXEL_6.copy(screenWidth = 1220, screenHeight = 2712, xdpi = 446, ydpi = 446, density = Density.XXHIGH, nightMode = NightMode.NIGHT, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
        maxPercentDifference = 100.0,
    )

    private val me = Process.myUserHandle()
    private fun app(label: String) = AppEntry(
        key = "test/.$label#0", label = label, searchKey = dev.absolutelr.launcher.data.AppSearch.normalize(label), component = ComponentName("test", ".$label"),
        user = me, isGame = false, isWorkProfile = false, autoCategory = "other",
    )

    private val palette = mapOf(
        "Calculadora" to 0xFF2E3A46, "Calendario" to 0xFF1A73E8, "Cámara" to 0xFF30343A, "Chrome" to 0xFFF2F2F2,
        "Clash Royale" to 0xFF2C6BD8, "Configuración" to 0xFF5F6B76, "Fotos" to 0xFFFFFFFF, "Gmail" to 0xFFFFFFFF,
        "Instagram" to 0xFFC13584, "LR Camera" to 0xFF0E1318, "Maps" to 0xFF34A853, "Mensajes" to 0xFF1E88E5,
        "Spotify" to 0xFF191414, "Teléfono" to 0xFF0F9D58, "WhatsApp" to 0xFF25D366, "YouTube" to 0xFFFF0000,
        "Administrador de archivos" to 0xFFFFC107, "AnTuTu Benchmark" to 0xFFD32F2F, "AliExpress" to 0xFFFF2850, "Brave" to 0xFFFB542B, "Billetera" to 0xFF34A853,
        "Batería: Vida y Salud" to 0xFF50D0A0, "Mercado Pago" to 0xFF00B1EA, "TikTok" to 0xFF111111,
    )
    private val legacy = listOf("Galería", "Notas", "Reloj")
    private val apps = (palette.keys + legacy + "LR Optimizer" + "LR Gaming").sortedBy { it.lowercase() }.map(::app)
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

    private fun vectors(vararg ids: Int, px: Int = 288): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val inset = px / 4
        ids.forEach { id -> paparazzi.context.getDrawable(id)!!.apply { setBounds(-inset, -inset, px + inset, px + inset); draw(c) } }
        return b
    }

    private fun drawableFor(e: AppEntry): Drawable {
        val res = paparazzi.context.resources
        return when (e.label) {
            // the real vectors, cropped like the platform does
            "LR Gaming" -> BitmapDrawable(res, vectors(R.drawable.lr_gaming_ground, R.drawable.lr_gaming_mark))
            "LR Optimizer" -> BitmapDrawable(res, vectors(R.drawable.lr_optimizer_ground, R.drawable.lr_optimizer_mark))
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

    private val favorites = listOf("WhatsApp", "Mercado Pago", "Spotify", "TikTok", "Chrome", "LR Camera")
    private val both = listOf(LrSlot(LrApp.GAMING, LrAppState.Ready(byName("LR Gaming"))), LrSlot(LrApp.OPTIMIZER, LrAppState.Ready(byName("LR Optimizer"))))
    private val letters = apps.groupBy { DrawerIndex.letterOf(it.searchKey) }.toList().sortedBy { it.first }
    private val az = DrawerIndex.sectioned(apps, { it.searchKey }, { it.key })
    private val model = HomeModel(
        favorites = favorites.map { HomeCell.AppCell(byName(it)) },
        dock = listOf("Cámara", "Fotos", "Maps", "Configuración").map(::byName),
        floating = listOf("Gmail", "Calendario", "YouTube", "Instagram", "Notas").map(::byName),
    )
    private val box = BoxModel(
        all = DrawerContent.Alphabetical(az), letters = az, total = apps.size,
        favorites = favorites.map(::byName), recents = listOf("Brave", "WhatsApp", "LR Gaming", "Fotos", "Maps", "Gmail").map(::byName), games = listOf(byName("Clash Royale")),
    )

    /** What is behind: the still picture of the hole (the live one needs a GPU) or the stand-in for a wallpaper. */
    @Composable
    private fun Behind(settings: LauncherSettings) = when (settings.backdrop) {
        Backdrop.HOLE -> HoleStill()
        Backdrop.BLACK -> Box(Modifier.fillMaxSize().background(Color.Black))
        Backdrop.WALLPAPER -> Wallpaper { }
    }

    private fun home(settings: LauncherSettings, slots: List<LrSlot> = both, cells: HomeModel = model.copy(dock = emptyList()), pinned: Int = -1) {
        val r = repo()
        paparazzi.snapshot {
            LauncherTheme(settings) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    Behind(settings)
                    HomeContent(cells, settings, slots, r, { _, _ -> }, {}, {}, {}, { _, _ -> }, null, preview = true)
                    if (settings.showAlphabetRail) AlphabetRail(letters.map { it.first }, settings.hand, settings.railWave, maxHeight, {}, {}, {}, enabled = false, pinned = pinned)
                }
            }
        }
    }

    @Test fun home_default() = home(LauncherSettings())

    /** Only what goes on top, over plain black: to see it over any hole. */
    @Test fun home_overBlack() = home(LauncherSettings(backdrop = Backdrop.BLACK))
    @Test fun home_floating_overBlack() = home(LauncherSettings(backdrop = Backdrop.BLACK, showFloating = true), cells = model.copy(favorites = emptyList(), dock = emptyList(), ready = true))

    @Test fun home_leftHand_rows_dock() = home(LauncherSettings(hand = Hand.LEFT, eco = EcoStyle.ROWS, font = FontChoice.ROUND), cells = model)

    @Test fun home_lrAppsMissingAndOff() = home(LauncherSettings(accent = AccentPreset.AMBER), slots = listOf(LrSlot(LrApp.GAMING, LrAppState.Missing), LrSlot(LrApp.OPTIMIZER, LrAppState.Off)))

    @Test fun home_bigTextContrast() = home(LauncherSettings(textScale = 1.4f, boldText = true, highContrast = true, lessTransparency = true, font = FontChoice.READABLE, backdrop = Backdrop.BLACK))

    @Test fun home_floating_wallpaper() = home(LauncherSettings(showFloating = true, floatingSide = FloatingSide.RIGHT, backdrop = Backdrop.WALLPAPER, clockAlign = ClockAlign.CENTER, clockStyle = ClockStyle.STACKED))

    /** Nobody has put anything on home: the only home that explains how. */
    @Test fun home_untouched() = home(LauncherSettings(showFloating = true), cells = HomeModel(ready = true, untouched = true))

    /** Apps only in the floating column: nothing to explain. */
    @Test fun home_onlyFloating() = home(LauncherSettings(showFloating = true), cells = model.copy(favorites = emptyList(), dock = emptyList(), ready = true))

    // ------------------------------------------------------------------ the free desktop

    /** Everything moved up and to where one likes, with other icons and another order in the floating bar. */
    private val mine = Desk(
        1220 / 3f, 904f, mapOf(
            Desk.CLOCK to Spot(Side.LEFT, 24f, 300f, 0.8f), Desk.INFO to Spot(Side.RIGHT, 20f, 52f), Desk.LR + "GAMING" to Spot(Side.LEFT, 24f, 408f, w = 170f), Desk.LR + "OPTIMIZER" to Spot(Side.LEFT, 24f, 474f, w = 170f),
            "a:test/.WhatsApp#0" to Spot(Side.LEFT, 24f, 560f, 1.4f, name = NameAt.BELOW), "a:test/.Spotify#0" to Spot(Side.LEFT, 130f, 560f, 1.4f, name = NameAt.BELOW), "a:test/.Mercado Pago#0" to Spot(Side.LEFT, 24f, 690f),
            "a:test/.TikTok#0" to Spot(Side.LEFT, 24f, 746f, locked = true), "a:test/.Chrome#0" to Spot(Side.LEFT, 200f, 746f, name = NameAt.NONE), "a:test/.LR Camera#0" to Spot(Side.LEFT, 260f, 746f, name = NameAt.NONE),
            Desk.COLUMN to Spot(Side.RIGHT, 14f, 330f), Desk.RAIL to Spot(Side.LEFT, 0f, 40f, 0.6f),
        ),
    )
    private val changed = IconPicks().set(IconPlace.FLOATING, "test/.Gmail#0", IconPick.Drawing("mail")).set(IconPlace.FLOATING, "test/.YouTube#0", IconPick.Drawing("hole")).set(IconPlace.FLOATING, "test/.Notas#0", IconPick.Drawing("heart"))
        .set(IconPlace.HOME, "test/.LR Camera#0", IconPick.Drawing("camera"))
    private val moved = LauncherSettings(desk = mine, showFloating = true, icons = changed)

    private fun desk(settings: LauncherSettings, editor: DeskEditor? = null) {
        val r = repo()
        paparazzi.snapshot {
            LauncherTheme(settings) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    Behind(settings)
                    HomeContent(model.copy(dock = emptyList(), ready = true), settings, both, r, { _, _ -> }, {}, {}, {}, { _, _ -> }, null, preview = true, free = FreeParts(editor, letters = letters.map { it.first }, rail = true))
                    if (editor != null) {
                        val f = Frame(maxWidth.value, maxHeight.value)
                        DeskSurface(editor, f); DeskTools(editor, f, ToolActions({}, {}, {}, {}, {}, { true }))
                    }
                }
            }
        }
    }

    @Test fun desk_free() = desk(moved)
    @Test fun desk_editing() = desk(moved, DeskEditor(mine.copy(rules = DeskRules(grid = true, sides = 12)), Before(HomeLayout(), moved), Desk.CLOCK))
    @Test fun desk_editingNothingChosen() = desk(moved, DeskEditor(mine, Before(HomeLayout(), moved)))
    @Test fun desk_bar() = sheet(moved) { r -> BarContent(IconPlace.FLOATING, model.floating, r, moved, {}, BarActions(restore = {})) }
    @Test fun desk_icon() = sheet(moved) { r -> PickIconContent(byName("YouTube"), IconPlace.FLOATING, apps, r, {}, {}) }
    @Test fun desk_iconFromApps() = sheet(moved.copy(icons = IconPicks().set(IconPlace.HOME, "test/.YouTube#0", IconPick.OfApp("test/.Maps#0")))) { r -> PickIconContent(byName("YouTube"), IconPlace.HOME, apps, r, {}, {}) }
    @Test fun desk_piece() = sheet(moved) { PieceAppContent("WhatsApp", NameAt.BELOW, {}, {}, null, {}); LeaveContent({}, {}, {}) }
    @Test fun customize_home_bars() = customize(CustomizeTab.HOME, moved)

    private fun box(settings: LauncherSettings, search: SearchModel = SearchModel(), content: BoxModel = box, pinned: Int = -1, set: BoxState.() -> Unit = {}) {
        val r = repo()
        paparazzi.snapshot {
            LauncherTheme(settings) {
                val scope = rememberCoroutineScope()
                val drawer = remember { DrawerController(scope).also { it.snapOpen() } }
                val state = remember { BoxState(settings.boxTab).also(set) }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    Behind(settings)
                    Box(Modifier.fillMaxSize().background(Space.Void.copy(alpha = if (settings.lessTransparency) 1f else settings.boxOpacity)))
                    AppBox(content, { search }, settings, r, drawer, state, remember { FocusRequester() }, BoxActions(), loaded = true)
                    if (!state.searching) AlphabetRail(letters.map { it.first }, settings.hand, settings.railWave, maxHeight, {}, {}, {}, enabled = false, pinned = pinned)
                }
            }
        }
    }

    @Test fun box_all() = box(LauncherSettings())

    @Test fun box_letterUnderTheFinger() = box(LauncherSettings(), pinned = 3) { focus = 'C' }

    @Test fun box_favorites_leftHand() = box(LauncherSettings(hand = Hand.LEFT)) { tab = BoxTab.FAVORITES }

    @Test fun box_games_empty() = box(LauncherSettings(), content = box.copy(games = emptyList())) { tab = BoxTab.GAMES }

    @Test fun box_grid() = box(LauncherSettings(drawerStyle = DrawerStyle.GRID, iconShape = IconShape.LR))

    @Test fun box_search() = box(LauncherSettings(), SearchModel("ca", listOf("Calculadora", "Calendario", "Cámara", "LR Camera").map(::byName))) { searching = true; text.write("ca") }

    @Test fun box_searchBefore() = box(LauncherSettings(), SearchModel(history = listOf("whats", "banco"), recents = box.recents)) { searching = true }

    private fun sheet(settings: LauncherSettings = LauncherSettings(), content: @Composable androidx.compose.foundation.layout.ColumnScope.(AppRepository) -> Unit) {
        val r = repo()
        paparazzi.snapshot {
            LauncherTheme(settings) {
                Column(Modifier.fillMaxSize().background(Space.Slate).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content(r) }
            }
        }
    }

    @Test fun lr_whenItDoesNotOpen() = sheet { r ->
        listOf(LrAppState.Missing, LrAppState.Off, both[0].state).forEach { st ->
            LrTroubleContent(LrProblem(LrApp.GAMING, st), LrSlot(LrApp.GAMING, st), r, {}, {}, {})
        }
    }

    @Test fun home_menu() = sheet { r -> HomeMenuContent({}, {}, {}, both, r, {}, {}, orphan = byName("LR Camera").copy(label = "LR Launcher prueba")) }

    @Test fun customize_backups() = customize(CustomizeTab.BACKUPS)

    private fun customize(first: CustomizeTab, settings: LauncherSettings = LauncherSettings()) {
        val r = repo()
        paparazzi.snapshot {
            LauncherTheme(settings) {
                Box(Modifier.fillMaxSize()) {
                    HoleStill()
                    CustomizeScreen(
                        first, settings, model, apps, letters, emptyList(), both, HoleLink(), box, emptyList(), emptyList(), emptyList(), LauncherWidgets(paparazzi.context), r, { null },
                        CustomizeCallbacks({}, { _, _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}),
                    )
                }
            }
        }
    }

    @Test fun customize_home() = customize(CustomizeTab.HOME)

    @Test fun customize_backdrop() = customize(CustomizeTab.BACKDROP)

    @Test fun customize_look() = customize(CustomizeTab.LOOK)

    @Test fun customize_access() = customize(CustomizeTab.ACCESS)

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
