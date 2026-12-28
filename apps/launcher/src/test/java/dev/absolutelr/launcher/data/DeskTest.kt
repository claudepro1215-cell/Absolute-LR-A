package dev.absolutelr.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Where each piece of the desktop goes: on the screen where it was arranged, on another one, and when what is in it changes. */
class DeskTest {
    /** The 12T Pro, with its bars. */
    private val phone = Frame(406.7f, 904f, 38f, 24f)

    private val sizes = linkedMapOf(
        "clock" to Extent(210f, 96f), "info" to Extent(150f, 18f), "lr:GAMING" to Extent(151f, 56f), "lr:OPTIMIZER" to Extent(151f, 56f),
        "a:w" to Extent(160f, 51f), "a:x" to Extent(190f, 51f), "a:y" to Extent(120f, 51f), "column" to Extent(74f, 400f), "rail" to Extent(46f, 380f),
    )
    private val at = mapOf(
        "clock" to (46f to 330f), "info" to (46f to 430f), "lr:GAMING" to (36f to 460f), "lr:OPTIMIZER" to (197f to 460f),
        "a:w" to (40f to 530f), "a:x" to (40f to 587f), "a:y" to (40f to 644f), "column" to (270f to 40f), "rail" to (360.7f to 420f),
    )

    private fun desk(f: Frame = phone, rules: DeskRules = DeskRules()) = Desk(f.width, f.height, at.mapValues { (id, p) ->
        val e = sizes.getValue(id); val plot = Plot(p.first, p.second, e.w, e.h); val (s, x) = Spot.of(plot, f.width)
        Spot(s, x, p.second, nw = e.w, nh = e.h)
    }, rules)

    private fun apart(all: Map<String, Plot>) { val l = all.entries.toList(); for (i in l.indices) for (j in 0 until i) assertFalse("${l[i]} sobre ${l[j]}", l[i].value.hits(l[j].value)) }
    private fun inside(all: Map<String, Plot>, a: Plot) = all.forEach { (id, p) -> assertTrue("$id afuera: $p", p.x >= a.x - 1 && p.right <= a.right + 1 && p.y >= a.y - 1 && p.bottom <= a.bottom + 1) }

    @Test fun onTheSameScreenNothingMoves() {
        val out = desk().settle(phone, sizes)
        at.forEach { (id, p) -> assertEquals(id, p.first, out.getValue(id).x, 0.01f); assertEquals(id, p.second, out.getValue(id).y, 0.01f) }
        val again = Desk.decode(desk().encode())!!.settle(phone, sizes)
        assertEquals("lo guardado y vuelto a leer", out, again)
    }

    @Test fun onAnotherResolutionItIsTheSameDesktop() {
        // the same phone at another resolution or with a larger display size: fewer dp, the same shape
        val small = Frame(360f, 800f, 34f, 21f); val k = desk().shrink(small)
        assertEquals(360f / 406.7f, k, 0.01f)
        val out = desk().settle(small, sizes.mapValues { Extent(it.value.w * k, it.value.h * k) })
        apart(out); inside(out, DeskRules().area(small))
        at.forEach { (id, p) -> assertEquals(id, p.second * 800 / 904, out.getValue(id).y, 2f) }
        assertEquals("pegado a la derecha, sigue pegado", 360f, out.getValue("rail").right, 1f)
        // and with more room, nothing gets larger by itself
        val large = Frame(480f, 1066f, 38f, 24f); assertEquals(1f, desk().shrink(large)); apart(desk().settle(large, sizes)); assertEquals(480f, desk().settle(large, sizes).getValue("rail").right, 0.5f)
    }

    @Test fun lyingDownEverythingIsStillThereAndApart() {
        val wide = Frame(904f, 406.7f, 24f, 20f); val k = desk().shrink(wide)
        assertEquals(0.7f, k)
        val out = desk().settle(wide, sizes.mapValues { Extent(it.value.w * k, it.value.h * k) })
        assertEquals(sizes.keys, out.keys); apart(out); inside(out, DeskRules().area(wide))
        assertEquals("y al volver, todo a su lugar", desk().settle(phone, sizes), desk().settle(phone, sizes))
    }

    @Test fun whatGrowsMovesInsteadOfCovering() {
        val more = LinkedHashMap(sizes).apply { put("info", Extent(320f, 40f)) }
        val out = desk().settle(phone, more); apart(out)
        assertEquals("los demás no se mueven", 530f, out.getValue("a:w").y, 0.01f); assertEquals(460f, out.getValue("lr:GAMING").y, 0.01f)
    }

    @Test fun whatWasPutOnTopOnPurposeStays() {
        val d = desk().let { it.copy(spots = it.spots + ("info" to it.spots.getValue("info").copy(y = 350f))) }
        assertEquals(350f, d.settle(phone, sizes).getValue("info").y, 0.01f)
    }

    @Test fun whatIsNewFindsAFreePlace() {
        val more = LinkedHashMap(sizes).apply { put("a:new", Extent(170f, 51f)); put("w:7", Extent(300f, 110f)) }
        val out = desk().settle(phone, more) { id, all -> if (id == "a:new") all.getValue("a:y").let { Plot(it.x, it.bottom + 6, 0f, 0f) } else null }
        apart(out); inside(out, DeskRules().area(phone)); assertEquals(701f, out.getValue("a:new").y, 0.01f)
        at.forEach { (id, p) -> assertEquals(id, p.second, out.getValue(id).y, 0.01f) }
    }

    @Test fun twentyFourAppsFitWithoutCovering() {
        val many = LinkedHashMap<String, Extent>().apply { put("clock", Extent(210f, 96f)); put("lr:GAMING", Extent(151f, 56f)); put("lr:OPTIMIZER", Extent(151f, 56f)); put("rail", Extent(46f, 380f)); repeat(24) { put("a:$it", Extent(130f + it % 5 * 8, 51f)) } }
        val out = Desk(phone.width, phone.height).settle(phone, many); apart(out); inside(out, DeskRules().area(phone))
    }

    @Test fun droppedOnAnotherOneItGoesBesideIt() {
        val area = DeskRules().area(phone); val others = desk().settle(phone, sizes).filterKeys { it != "a:x" }.values
        val p = Plot(50f, 470f, 190f, 51f); val q = Desk.nearest(p, others, area, 8f)!!
        assertTrue(others.none { q.hits(it, 8f) }); assertTrue("cerca de donde se soltó", abs(q.y - p.y) + abs(q.x - p.x) < 260)
        assertEquals("sobre nada, no se mueve", Plot(20f, 60f, 190f, 51f), Desk.nearest(Plot(20f, 60f, 190f, 51f), others, area, 0f))
        assertNull("no hay lugar", Desk.nearest(Plot(0f, 0f, 400f, 400f), others, area, 0f))
    }

    @Test fun theWholeSetGoesUpTogetherAndStopsAtTheEdge() {
        val all = desk().settle(phone, sizes).values.toList(); val area = DeskRules().area(phone)
        val (dx, dy) = Desk.hold(all.filter { it.h < 300 }, 0f, -900f, area)
        assertEquals(0f, dx, 0.01f); assertEquals(38f - 330f, dy, 0.01f)
    }

    @Test fun guidesAndGrid() {
        val area = DeskRules().area(phone); val o = Plot(40f, 500f, 160f, 51f)
        val s = Desk.snap(Plot(43f, 620f, 120f, 51f), listOf(o), area, phone, DeskRules()); assertEquals(-3f, s.dx, 0.01f); assertTrue(s.guides.any { it.vertical && it.at == 40f })
        val c = Desk.snap(Plot(406.7f / 2 - 62, 620f, 120f, 51f), emptyList(), area, phone, DeskRules()); assertEquals(2f, c.dx, 0.01f)
        val g = Desk.snap(Plot(101f, 137f, 60f, 60f), emptyList(), area, phone, DeskRules(grid = true, step = 16, guides = false)); assertEquals(96f, 101f + g.dx, 0.01f); assertEquals(38f + 96f, 137f + g.dy, 0.01f); assertTrue(g.guides.isEmpty())
        val none = Desk.snap(Plot(101f, 137f, 60f, 60f), listOf(o), area, phone, DeskRules(guides = false)); assertEquals(Snapped(0f, 0f), none)
    }

    @Test fun separationAndMargins() {
        val st = Desk.stack(mapOf("b" to Plot(0f, 90f, 50f, 40f), "a" to Plot(0f, 10f, 50f, 50f), "c" to Plot(0f, 100f, 50f, 20f)), 12f)
        assertEquals(listOf(10f, 72f, 124f), listOf("a", "b", "c").map { st.getValue(it).y })
        val all = desk().settle(phone, sizes); val r = DeskRules(top = 40, sides = 20, bottom = 30); val fit = Desk.fit(all, r.area(phone), false)
        apart(fit); inside(fit, r.area(phone))
        assertEquals(0f, DeskRules(edge = true).area(phone).y); assertEquals(904f, DeskRules(edge = true).area(phone).bottom, 0.01f)
    }

    @Test fun anotherAppInItsPlace() {
        val d = desk().replace({ it == "x" }, "z"); assertFalse("a:x" in d.spots); assertEquals(587f, d.spots.getValue("a:z").y)
        assertEquals(d, d.replace({ it == "x" }, "z"))
    }

    @Test fun savedAndReadBack() {
        val d = desk(rules = DeskRules(true, 24, false, true, 10, 12, 14, 8, true)).let { it.copy(spots = it.spots + ("a:com.x/com.x.Main\$Ñ,;=|#10" to Spot(Side.CENTER, -3.25f, 77.123f, 1.4f, 120f, 80f, true, NameAt.NONE, 60f, 61f))) }
        assertFalse("en una línea y sin signos que otros usan", d.encode().any { it in "=\n\u001E\u001F" }); assertEquals(d, Desk.decode(d.encode()))
        for (t in listOf("", "hola", "1;0;0;", "2;400;900;0,16,1,0,0,0,0,0,0", "1;NaN;900;0,16,1,0,0,0,0,0,0")) assertNull(t, Desk.decode(t))
        val hurt = Desk.decode("1;400.0;900.0;0,16,1,0,0,0,0,0,0;clock,LEFT,10.0,20.0,1.0,0.0,0.0,0,AUTO,0.0,0.0;info,LEFT,x"); assertNotNull(hurt); assertEquals(setOf("clock"), hurt!!.spots.keys)
    }

    // ------------------------------------------------------------------ the floating column

    @Test fun iconsChosenByPlace() {
        val p = IconPicks().set(IconPlace.FLOATING, "a/.A#0", IconPick.OfApp("b/.B#0")).set(IconPlace.HOME, "a/.A#0", IconPick.Drawing("Star")).set(IconPlace.DOCK, "c;,=/.C#0", IconPick.Picture("ab.webp"))
        assertEquals(p, IconPicks.decode(p.encode())); assertEquals(IconPick.OfApp("b/.B#0"), p.of(IconPlace.FLOATING, "a/.A#0")); assertNull(p.of(IconPlace.DOCK, "a/.A#0")); assertEquals(setOf("ab.webp"), p.pictures)
        val back = p.without(IconPlace.FLOATING); assertFalse(back.any(IconPlace.FLOATING)); assertTrue(back.any(IconPlace.HOME))
        assertEquals(IconPick.Drawing("Star"), p.replace({ it.startsWith("a/") }, "z/.Z#0").of(IconPlace.HOME, "z/.Z#0"))
        assertEquals(IconPicks(), IconPicks.decode("")); assertEquals(IconPicks(), IconPicks.decode("zzz;,;Lx,?"))
    }

    @Test fun orderOfTheColumn() {
        val l = HomeLayout(floating = listOf("a", "gone", "b", "c"))
        assertEquals(listOf("c", "a", "b", "gone"), l.arrangeFloating(listOf("a", "b", "c"), listOf("c", "a", "b")).floating)
        assertEquals(listOf("a", "c", "gone"), l.arrangeFloating(listOf("a", "b", "c"), listOf("a", "c")).floating)
        val d = HomeLayout(grid = listOf(HomeItem.App("x")), dock = listOf("a", "b")).arrangeDock(listOf("a", "b"), listOf("x", "b", "a")); assertEquals(listOf("x", "b", "a"), d.dock); assertTrue(d.grid.isEmpty())
    }
}
