package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M6: varias fotos repartidas solas. Las fotos son paisajes pintados aquí. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class CollageTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/collage" } ?: "build/capturas-collage").apply { mkdirs() }
    private fun limpia() { PhotoPicker.cancel(); PhotoPicker.many = emptyList(); PhotoPicker.lost = emptyList(); PhotoPicker.hold = false; Device.photo = null; AppDisk.fakeSpace = null; PhotoEngine.failWith = null; DesignShelf.seen(); DesignShelf.sayList(null) }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-collage").toFile().path); limpia() }
    @After fun luego() = limpia()

    private fun paisaje(w: Int, h: Int, n: Int): String { val b = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); val g = b.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON); val t = (n * 0.17f) % 1f
        g.paint = GradientPaint(0f, 0f, Color.getHSBColor(t, 0.55f, 0.95f), 0f, h * 0.7f, Color.getHSBColor(t + 0.12f, 0.25f, 1f)); g.fillRect(0, 0, w, h); g.color = Color(255, 246, 214); val s = minOf(w, h) / 5; g.fillOval(w / 4 + n * w / 20, h / 5, s, s)
        for (k in 0..2) { g.color = Color.getHSBColor(t + 0.45f, 0.5f, 0.6f - k * 0.16f); val y = h * (0.55 + k * 0.14); val x = IntArray(42) { if (it < 40) it * w / 39 else if (it == 40) w else 0 }; g.fillPolygon(x, IntArray(42) { if (it < 40) (y + sin(it * 0.35 + n + k * 2) * h * 0.06).toInt() else h }, 42) }
        g.dispose(); val d = File(AppDisk.temp(), "collage-${System.nanoTime()}").apply { mkdirs() }; return File(d, "foto.jpg").also { ImageIO.write(b, "jpg", it) }.path.replace('\\', '/') }
    private val medidas = listOf(800 to 600, 600 to 800, 900 to 600, 700 to 700, 600 to 900, 1000 to 560, 640 to 640, 560 to 1000)
    private fun fotos(n: Int) = List(n) { medidas[it % medidas.size].let { (w, h) -> paisaje(w, h, it) } }
    private fun foto(id: Int, w: Int, h: Int) = DesignItem(id, DesignKind.IMAGE, 300f, 300f, 200f, 200f * h / w, file = "img-$id.jpg", fileW = w, fileH = h)
    private fun hoja(vararg i: DesignItem) = DesignPage(1080, 1350, items = i.toList())
    /** Medio ancho y medio alto de lo que ocupa ya girado. */
    private fun CollageSpot.medio(): Pair<Double, Double> { val a = abs(turn) * PI / 180; return (w * cos(a) + h * sin(a)) / 2 to (w * sin(a) + h * cos(a)) / 2 }

    /** Cualquier número de fotos, medida y estilo: todas dentro, sin pisarse, y el margen el pedido. */
    @Test fun siempreCabenYNoSePisan() { val dado = Random(7)
        for (n in 1..Collages.MOST) for ((w, h) in listOf(1080 to 1350, 1080 to 1920, 1920 to 1080, 64 to 64, 4000 to 300)) for (s in CollageStyle.entries) { val g = dado.nextFloat(); val m = dado.nextFloat()
            val r = List(n) { if (dado.nextInt(8) == 0) listOf(0.001, 1000.0).random(dado) else dado.nextDouble(0.4, 2.4) }; val ways = Collages.ways(r, w, h, CollageLook(s, g, m)); val que = "$s $n $w×$h"
            assertTrue(ways.size in 1..6 && ways.map { it.first }.toSet().size == ways.size, que); val borde = minOf(w, h) * 0.08 * m
            for ((_, l) in ways) { assertEquals(n, l.size, que)
                for (p in l) { val (a, b) = p.medio(); assertTrue(p.w > 0 && p.h > 0 && p.w.isFinite() && p.h.isFinite(), "$que $p"); assertTrue(p.x - a >= borde - 0.1 && p.y - b >= borde - 0.1 && p.x + a <= w - borde + 0.1 && p.y + b <= h - borde + 0.1, "$que fuera: $p") }
                if (s != CollageStyle.LOOSE) for (i in l.indices) for (j in 0 until i) assertTrue(abs(l[i].x - l[j].x) >= (l[i].w + l[j].w) / 2 - 0.01 || abs(l[i].y - l[j].y) >= (l[i].h + l[j].h) / 2 - 0.01, "$que se pisan $i y $j") } } }

    @Test fun cadaEstiloHaceLoQueDice() { val r = listOf(1.5, 0.75, 1.0, 1.33, 0.66); fun ways(s: CollageStyle) = Collages.ways(r, 1080, 1350, CollageLook(s, 0f, 0f)).map { it.second }
        ways(CollageStyle.HERO).forEach { l -> assertTrue(l.drop(1).all { it.w * it.h * 1.49 < l[0].w * l[0].h }, "la primera no es la grande") }
        for (k in 1..9) for (l in Collages.ways(List(k) { 1.0 }, 1080, 1350, CollageLook(CollageStyle.GRID)).map { it.second }) assertEquals(1, l.map { Math.round(it.w) to Math.round(it.h) }.toSet().size)
        for (l in ways(CollageStyle.LOOSE)) l.forEachIndexed { n, p -> assertTrue(abs(p.turn) in 2.0..9.0); assertEquals(r[n], p.w / p.h, 0.001, "sueltas van enteras") }
        // Sin separación ni margen se llena la página.
        for (s in CollageStyle.entries - CollageStyle.LOOSE - CollageStyle.GRID) for (l in ways(s)) assertEquals(1080.0 * 1350, l.sumOf { it.w * it.h }, 1.0, "$s")
        // La primera manera es la que menos recorta: dos apaisadas, una sobre otra; dos verticales, una al lado de otra.
        assertEquals(1, Collages.ways(listOf(1.5, 1.5), 1080, 1350, CollageLook())[0].second.map { Math.round(it.x) }.toSet().size); assertEquals(1, Collages.ways(listOf(0.5, 0.5), 1080, 1080, CollageLook())[0].second.map { Math.round(it.y) }.toSet().size) }

    @Test fun repartirSoloCambiaElSitio() { val a = foto(1, 800, 600).copy(zoom = 1.4f, panX = 0.2f, opacity = 0.6f); val p = hoja(a, foto(2, 600, 800), foto(3, 700, 700).copy(locked = true), foto(4, 900, 600).copy(cut = "cut-x"), DesignItem(5, DesignKind.TEXT, 500f, 500f, 300f, 80f, text = "Hola"), foto(6, 500, 500))
        for (s in CollageStyle.entries) { val look = CollageLook(s, way = 2, shift = 1); val q = p.spread(look); assertEquals(q, q.spread(look), "$s: repetirlo no cambia nada"); assertEquals(p.items.map { it.id }, q.items.map { it.id })
            for (id in listOf(3, 4, 5)) assertEquals(p.item(id), q.item(id)); q.item(1)!!.let { assertEquals(Triple(1.4f, 0.2f, 0.6f), Triple(it.zoom, it.panX, it.opacity)) }; assertNotEquals(p.item(1)!!.w, q.item(1)!!.w) }
        // Solo las elegidas, si son dos o más; si no, todas.
        val solo = p.spread(CollageLook(), setOf(1, 2)); assertEquals(p.item(6), solo.item(6)); assertNotEquals(p.item(6), p.spread(CollageLook(), setOf(1)).item(6))
        // El papel de «Sueltas» se quita al cambiar; el borde que puso la persona, no.
        val mio = p.edit(2) { it.copy(edge = 0.05f, edgeColor = 0xFF00FF00) }.spread(CollageLook(CollageStyle.LOOSE)); assertTrue(mio.item(1)!!.edge > 0); assertEquals(0.05f, mio.item(2)!!.edge); val luego = mio.spread(CollageLook()); assertEquals(0f, luego.item(1)!!.edge); assertEquals(0.05f, luego.item(2)!!.edge); assertEquals(0f, luego.item(1)!!.rotation)
        // Cambiar de sitio da la vuelta entera.
        val sitios = (0..3).map { n -> hoja(foto(1, 700, 700), foto(2, 700, 700), foto(3, 700, 700)).spread(CollageLook(CollageStyle.HERO, shift = n)).items.maxBy { it.w * it.h }.id }; assertEquals(3, sitios.take(3).toSet().size); assertEquals(sitios[0], sitios[3]); assertEquals(DesignPage(1080, 1080), DesignPage(1080, 1080).spread(CollageLook())) }

    /** Separar las fotos no cambia cómo están colocadas: cada una sigue en la misma fila y columna. */
    @Test fun separarNoCambiaLaColocacion() { val dado = Random(3); /** Quiénes comparten fila y quiénes columna. */ fun orden(l: List<CollageSpot>) = l.indices.map { i -> l.indices.filter { abs(l[i].y - l[it].y) < 0.01 && abs(l[i].h - l[it].h) < 0.01 } to l.indices.filter { abs(l[i].x - l[it].x) < 0.01 && abs(l[i].w - l[it].w) < 0.01 } }
        for (v in 1..150) { val n = dado.nextInt(2, 9); val r = List(n) { listOf(4 / 3.0, 3 / 4.0, 1.0, 1.5).random(dado) }; for (s in CollageStyle.entries - CollageStyle.LOOSE) { val base = Collages.ways(r, 1080, 1350, CollageLook(s, 0f, 0f))
            for (k in 1..10) { val otras = Collages.ways(r, 1080, 1350, CollageLook(s, k / 10f, 1 - k / 10f)); assertEquals(base.map { it.first }, otras.map { it.first }, "$s $r"); base.zip(otras).forEach { (a, b) -> val x = orden(a.second); val y = orden(b.second); /* Dos de columnas distintas pueden quedar a la par por casualidad: basta con que uno de los dos repartos sea el mismo. */ assertTrue(x.map { it.first } == y.map { it.first } || x.map { it.second } == y.map { it.second }, "$s $r separación $k") } } } } }

    @Test fun lasEsquinasYLasQueNoSeTocan() { val p = hoja(foto(1, 800, 600), foto(2, 600, 800), foto(3, 700, 700).copy(tilt = ItemTilt(up = 20f))).spread(CollageLook()); assertEquals(listOf(1, 2), p.spreadable().map { it.id }); assertTrue(p.isSpread()); assertEquals(false, p.rounded())
        val q = p.rounded(true, emptySet()); assertEquals(true, q.rounded()); assertEquals(DesignShape.RECT, q.item(3)!!.shape); assertTrue(q.isSpread(), "redondear no las mueve"); val amor = p.edit(1) { it.copy(shape = DesignShape.HEART) }; assertEquals(DesignShape.HEART, amor.rounded(true, emptySet()).item(1)!!.shape); assertNull(p.edit(1) { it.copy(shape = DesignShape.ROUND) }.rounded()); assertNull(p.blank().collage); assertEquals(0, CollageLook(shift = -5).sane().shift); assertTrue(!p.edit(1) { it.copy(x = it.x + 5) }.isSpread())
        val muchas = hoja(*Array(Collages.MOST_SPREAD + 1) { foto(it + 1, 700, 700) }); assertEquals(muchas, muchas.spread(CollageLook())) }

    @Test fun seGuardaDeUnaVezConLasQueValen() { val l = fotos(3); val mala = File(AppDisk.temp(), "mala.jpg").apply { writeText("no es una foto") }.path; val bytes = l.map { File(it).readBytes() }
        val (p, mal) = DesignProjects.collage("Viaje ficticio", Designs.sizes[1], listOf(l[0], mala, l[1], l[2])).getOrThrow(); assertEquals(1, mal.size); val q = DesignProjects.load(p.id).project!!; assertEquals(p.pages, q.pages); assertEquals(3, q.page.items.size); assertTrue(!q.history.canUndo)
        q.page.items.forEachIndexed { n, i -> assertTrue(File(DesignProjects.path(p.id, i.file!!)).readBytes().contentEquals(bytes[n]), "la foto $n no es la misma") }; assertEquals(q.page, q.page.spread(CollageLook()))
        assertTrue(DesignProjects.collage("Nada", Designs.sizes[1], listOf(mala)).isFailure); assertEquals(1, DesignProjects.list().size); assertTrue(AppDisk.list(DesignProjects.dir("copia-a-medias")).isEmpty())
        assertEquals("2 fotos no han entrado. Uno. Dos.", lostPhotos(listOf("Uno.", "Dos."))); assertEquals("2 fotos no han entrado. Uno.", lostPhotos(listOf("Uno.", "Uno."))); assertNull(lostPhotos(emptyList())) }

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).performScrollTo().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.puesta(t: String) = onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.pide() { espera("alledit-inicio"); toca("alledit-mas"); toca("alledit-collage") }
    private fun uno() = DesignProjects.list().single().project!!

    @Test fun deLasFotosAlEditor() { PhotoPicker.many = fotos(4); PhotoPicker.lost = listOf("Motivo ficticio.")
        en(Screen.AllEdit) { pide(); espera("repartir-mosaic"); assertTrue(puesta("repartir-mosaic")); assertTrue(hay("diseno-mensaje")); val antes = uno().page; assertEquals(4, antes.items.size)
            toca("repartir-hero"); assertTrue(puesta("repartir-hero") && puesta("repartir-manera-0")); assertNotEquals(antes, uno().page); val hero = uno().page; toca("repartir-manera-1"); assertTrue(puesta("repartir-manera-1")); val otra = uno().page; assertNotEquals(hero, otra)
            toca("repartir-sitio"); assertNotEquals(otra, uno().page); pon("repartir-separacion", 1f); val ancha = uno().page; assertEquals(otra.collage!!.way, ancha.collage!!.way); assertEquals(1f, ancha.collage!!.gap); assertTrue(ancha.isSpread())
            onNodeWithTag("repartir-nota").performScrollTo(); toca("repartir-medida-0"); assertEquals(1080 to 1080, uno().page.let { it.width to it.height }); assertTrue(puesta("repartir-hero")); onNodeWithTag("diseno-deshacer").performClick(); waitForIdle(); assertEquals(ancha, uno().page)
            repeat(5) { if (uno().history.canUndo) { onNodeWithTag("diseno-deshacer").performClick(); waitForIdle() } }; assertEquals(antes, uno().page); assertTrue(!uno().history.canUndo)
            onNodeWithTag("editor-grupo-objeto").performClick(); espera("diseno-repartir"); toca("diseno-repartir"); espera("repartir-mosaic") } }

    /** El panel dice siempre lo que hay en la página: al deshacer, al volver a abrir y al mover algo a mano. */
    @Test fun elPanelDiceLaVerdad() { val p = DesignProjects.collage("Ficticio", Designs.sizes[1], fotos(4), CollageLook(CollageStyle.HERO)).getOrThrow().first; fun SkikoComposeUiTest.abre() { espera("editor-grupo-objeto"); onNodeWithTag("editor-grupo-objeto").performClick(); waitForIdle(); toca("diseno-repartir") }
        fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
        en(Screen.Design(p.id)) { abre(); assertTrue(puesta("repartir-hero")); assertTrue(!hay("repartir-tapa")); pon("repartir-margen", 1f); assertEquals("100 %", dice("repartir-margen-valor")); onNodeWithTag("diseno-deshacer").performClick(); waitForIdle(); assertEquals("25 %", dice("repartir-margen-valor")); assertTrue(puesta("repartir-hero"))
            val n = uno().history.index; toca("repartir-hero"); toca("repartir-manera-0"); assertEquals(n, uno().history.index, "tocar lo ya puesto no es un cambio"); toca("repartir-sitio"); assertEquals(CollageStyle.HERO, uno().page.collage!!.style); onNodeWithTag("repartir-nota").performScrollTo(); toca("repartir-esquinas-true"); assertTrue(puesta("repartir-esquinas-true") && uno().page.items.all { it.shape == DesignShape.ROUND }) }
        val q = uno(); DesignProjects.save(q.copy(history = q.history.push(q.page.edit(1) { it.copy(x = it.x + 40) }.plus(DesignItem(0, DesignKind.TEXT, 500f, 500f, 300f, 80f, text = "Hola"))))).getOrThrow()
        en(Screen.Design(p.id)) { abre(); assertTrue(hay("repartir-elige") && hay("repartir-tapa") && !hay("repartir-margen") && !hay("repartir-sitio") && !hay("repartir-medida-0") && !puesta("repartir-hero")); toca("repartir-hero"); assertTrue(hay("repartir-margen") && !hay("repartir-elige")); assertTrue(uno().page.isSpread()) } }

    @Test fun unaSolaFotoLoDice() { PhotoPicker.many = fotos(1); en(Screen.AllEdit) { pide(); espera("diseno-mensaje"); assertTrue(!hay("repartir-faltan") && hay("diseno-anadir-foto")) } }

    @Test fun seCancelaYNoQuedaNada() { PhotoPicker.many = fotos(3); PhotoPicker.hold = true
        en(Screen.AllEdit) { pide(); espera("alledit-trayendo"); assertTrue(DesignShelf.state.value.collaging); toca("alledit-cancelar"); waitUntil { !hay("alledit-trayendo") }; assertTrue(DesignProjects.list().isEmpty() && !DesignShelf.state.value.collaging) } }

    @Test fun desdeElEstudioYSinNingunaQueValga() { PhotoPicker.many = listOf(File(AppDisk.temp(), "mala.jpg").apply { writeText("x") }.path.replace('\\', '/'))
        en(Screen.Designs) { espera("diseno-collage"); onNodeWithTag("diseno-collage").performClick(); espera("diseno-lista-aviso"); assertTrue(DesignProjects.list().isEmpty())
            PhotoPicker.many = fotos(2); onNodeWithTag("diseno-collage").performClick(); espera("repartir-mosaic"); assertEquals(2, uno().page.items.size) } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.saca(n: String) { Thread.sleep(900); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { limpia(); PhotoPicker.many = fotos(6); val n = "${w}_${((letra as Float) * 100).toInt()}"
            en(Screen.AllEdit, w as Int, alto as Int, letra, tema as String, 2f) { pide(); espera("repartir-mosaic"); saca("mosaico_$n"); toca("repartir-hero"); saca("grande_$n"); toca("repartir-loose"); saca("sueltas_$n"); toca("repartir-grid"); onNodeWithTag("repartir-nota").performScrollTo(); saca("iguales_$n") } } }
}
