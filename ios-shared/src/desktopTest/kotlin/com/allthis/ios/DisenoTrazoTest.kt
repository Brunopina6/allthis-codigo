package com.allthis.ios

import com.allthis.ios.data.DesignTones
import com.allthis.ios.data.DesignKitData
import androidx.compose.ui.test.assertTextContains
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.*
import com.allthis.ios.ui.LayerInk
import com.allthis.ios.ui.ItemTool
import com.allthis.ios.ui.tools
import com.allthis.ios.ui.mixes
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import kotlin.test.assertNotEquals
import kotlin.test.assertSame

/** Mezclas entre capas, código QR, dibujo a mano y estilo por palabras, en diseños, fotos y vídeos. */
class DisenoTrazoTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var m: TextMeasurer; private lateinit var letras: FontFamily.Resolver
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-trazo").toFile().path); runBlocking { assertTrue(ArtShelf.load()) } }
    private fun medidor() { rule.setContent { m = rememberTextMeasurer(); letras = LocalFontFamilyResolver.current }; rule.waitForIdle() }

    private fun caja(c: Long, mix: TopMix = TopMix.NORMAL, x: Float = 100f, a: Float = 1f) = DesignItem(1, DesignKind.SHAPE, x, 100f, 100f, 100f, color = c, mix = mix, opacity = a)
    private fun hoja(vararg i: DesignItem, fondo: Long? = 0xFFFFFFFF, lado: Int = 200) = DesignPage(lado, lado, fondo, i.mapIndexed { n, x -> x.copy(id = n + 1) })
    private fun pinta(p: DesignPage, opaco: Boolean = false) = DesignDraw.bitmap(p, p.width, p.height, opaco, { null }, m).toPixelMap()
    private val abajo = 0xFF4080C0; private val encima = 0xFFC86432
    private fun canal(c: Long, s: Int) = ((c shr s) and 255) / 255f

    // ---- mezclas

    @Test fun cadaMezclaEnElDiseno() {
        medidor()
        for (x in TopMix.entries) for (a in listOf(1f, 0.5f)) { val c = pinta(hoja(caja(abajo), caja(encima, x, a = a)))[100, 100]
            for ((s, v) in listOf(16 to c.red, 8 to c.green, 0 to c.blue)) { val b = canal(abajo, s); assertEquals(b + (x.of(canal(encima, s), b) - b) * a, v, 0.012f, "$x $a $s") } }
        // Con sombra y contorno se mezcla todo junto: el contorno no se mezcla con la propia forma.
        val c = pinta(hoja(caja(encima, TopMix.MULTIPLY).copy(edge = 0.1f, edgeColor = 0xFF000000, shadow = DesignShadow())))[100, 100]; assertEquals(canal(encima, 16), c.red, 0.012f)
    }

    /** Sin fondo, lo que se mezcla solo cuenta con lo del diseño: igual en un PNG que en un JPEG, que lleva blanco debajo. */
    @Test fun sinFondoNoSeMezclaConElBlanco() {
        medidor(); val p = hoja(caja(encima, TopMix.DIFFERENCE), fondo = null); val png = pinta(p)[100, 100]; val jpg = pinta(p, true)[100, 100]
        for ((s, v) in listOf(16 to png.red, 8 to png.green, 0 to png.blue)) assertEquals(canal(encima, s), v, 0.012f); assertEquals(png.red, jpg.red, 0.012f); assertEquals(png.blue, jpg.blue, 0.012f); assertEquals(1f, pinta(p, true)[5, 5].red)
    }

    private val azar = kotlin.random.Random(9)
    private fun filas(l: IntArray, n: Int) = object : PixelRows { override fun row(y: Int, out: IntArray) { l.copyInto(out, 0, y * n, y * n + n) } }
    /** Con el color multiplicado por la opacidad (iPhone) y sin multiplicar (PC) sale lo mismo. */
    @Test fun lasDosCuentasCoincidenMezclando() {
        val n = 40; val capa = IntArray(n * n) { azar.nextInt() }; val foto = IntArray(n * n) { if (it % 7 == 0) azar.nextInt() and 0xFFFFFF else azar.nextInt() }
        fun por(c: Int): Int { val a = c ushr 24; fun k(s: Int): Int { return (((c shr s) and 255) * a + 127) / 255 shl s }; return (a shl 24) or k(16) or k(8) or k(0) }
        for (x in TopMix.entries) { fun sale(de: IntArray, multiplied: Boolean) = de.copyOf().also { d -> InkPass(listOf(InkPart(filas(capa, n), x), InkPart(filas(capa, n))), multiplied).run(n, n, { y, r -> d.copyInto(r, 0, y * n, y * n + n) }) { y, r -> r.copyInto(d, y * n) } }
            val pc = sale(foto, false); val iphone = sale(IntArray(foto.size) { por(foto[it]) }, true); for (i in pc.indices) { assertTrue(abs((pc[i] ushr 24) - (iphone[i] ushr 24)) <= 1, "$x"); val p = por(pc[i]); assertTrue(listOf(0, 8, 16).all { abs(((p shr it) and 255) - ((iphone[i] shr it) and 255)) <= 6 }, "$x ${Integer.toHexString(p)} ${Integer.toHexString(iphone[i])}") } }
    }

    private fun foto() = PhotoProjects.create(FotoFicticia.archivo(1200, 900), "Ficticia", 1_000).getOrThrow()
    private fun PhotoProject.con(l: DesignPage) = copy(history = history.push(PhotoEdit(layers = l))).also { PhotoProjects.save(it).getOrThrow() }
    private fun exporta(p: PhotoProject, now: Long) = runBlocking { PhotoExport.render(p, ExportSize.entries.first(), ExportQuality.HIGH, now = now, ink = LayerInk(letras)) }.also { assertNull(it.error) }.path!!.let { ImageIO.read(File(it)) }

    /** Sobre una foto, la capa se mezcla con la foto de verdad en el archivo, no solo en la pantalla. */
    @Test fun enElArchivoDeUnaFoto() {
        medidor(); val base = PhotoLayers.page(1200, 900); val sin = exporta(foto(), 3); val k = sin.width / 2048f
        for ((n, x) in listOf(TopMix.MULTIPLY, TopMix.SCREEN, TopMix.DIFFERENCE, TopMix.SOFT).withIndex()) { val i = DesignItem(1, DesignKind.SHAPE, 1024f, 768f, 900f, 600f, color = encima, mix = x); val con = exporta(foto().con(base.copy(items = listOf(i))), 10L + n)
            for ((px, py) in listOf(1024 to 768, 700 to 560, 1300 to 900)) { fun de(c: Int, s: Int) = ((c shr s) and 255) / 255f
                // La media de un cuadro: en un solo píxel, el JPEG se nota más que la mezcla.
                for (s in listOf(16, 8, 0)) { var sale = 0f; var toca = 0f; for (dx in -8..7) for (dy in -8..7) { toca += x.of(canal(encima, s), de(sin.getRGB((px * k).toInt() + dx, (py * k).toInt() + dy), s)); sale += de(con.getRGB((px * k).toInt() + dx, (py * k).toInt() + dy), s) }; assertEquals(toca / 256, sale / 256, 0.02f, "$x $px,$py $s") } } }
        val l = base.copy(items = listOf(caja(1), caja(2), caja(3, TopMix.SCREEN), caja(4), caja(5, TopMix.SOFT), caja(6, TopMix.SOFT)).mapIndexed { n, i -> i.copy(id = n + 1) }).mixes()
        assertEquals(listOf(2, 1, 1, 1, 1), l.map { it.first.size }); assertEquals(listOf(TopMix.NORMAL, TopMix.SCREEN, TopMix.NORMAL, TopMix.SOFT, TopMix.SOFT), l.map { it.second }); assertTrue(l.all { (i, _) -> i.all { it.mix == TopMix.NORMAL } })
    }

    // ---- código QR

    @Test fun elCodigoSaleComoDebe() {
        medidor(); val base = DesignPage(1000, 1000)
        for (t in listOf("https://example.org/una-pagina?x=1", "Hola, Ñandú 🎈", QrMake.wifi(WifiInfo("Casa; rural", "cla:ve\\1", "WPA"))!!, "a".repeat(DesignCode.MAX))) { val q = Designs.sane(DesignCode.item(base, t).copy(w = 733f, h = 700f)); assertEquals(q.w, q.h)
            val z = assertNotNull(DesignCode.matrix(t)); val n = z.size + 8; for (giro in listOf(0f, 90f)) { val b = pinta(DesignPage(1000, 1000, 0xFF3F6E46, listOf(q.copy(id = 1, rotation = giro)))); val s = q.w / n
                for (y in 0 until n) for (x in 0 until n) { val lx = (x + 0.5f) * s - q.w / 2; val ly = (y + 0.5f) * s - q.h / 2; val (px, py) = if (giro == 0f) lx to ly else -ly to lx; val c = b[(500 + px).toInt(), (500 + py).toInt()].red; val negro = z.getOrNull(y - 4)?.getOrNull(x - 4) == true; assertTrue(if (negro) c < 0.2f else c > 0.8f, "$t $x,$y $c") }
                // Entre dos cuadros negros seguidos no queda una raya clara.
                for (y in 0 until z.size - 1) for (x in z.indices) if (giro == 0f && z[y][x] && z[y + 1][x]) assertTrue(b[(500 + (x + 4.5f) * s - q.w / 2).toInt(), (500 + (y + 5) * s - q.h / 2).toInt()].red < 0.25f, "raya en $x,$y") }
        }
        assertNull(DesignCode.matrix("a".repeat(DesignCode.MAX + 1))); assertNull(DesignCode.matrix(" ")); assertNotNull(DesignCode.matrix("ñ".repeat(DesignCode.MAX)))
        System.getenv("ALLTHIS_QR")?.let { d -> File(d).mkdirs(); listOf("https://example.org/una-pagina?x=1", "Hola, Ñandú 🎈", QrMake.wifi(WifiInfo("Casa; rural", "cla:ve\\1", "WPA"))!!, "a".repeat(DesignCode.MAX)).forEachIndexed { n, t -> guarda(File(d), "qr_$n", DesignPage(1000, 1000, 0xFF3F6E46, listOf(DesignCode.item(base, t).copy(id = 1, w = 700f, h = 700f, rotation = n * 17f, color = 0xFF1B2F55)))) ; File(d, "qr_$n.txt").writeText(t) } }
    }

    @Test fun loQueDiceYSusAvisos() {
        assertEquals("https://example.org", DesignCode.written(" example.org ")); assertEquals("Hola a todos", DesignCode.written("Hola a todos ")); assertEquals("Abrirá example.org", DesignCode.says("https://example.org/a")); assertEquals("Conectará a la red «Mi red»", DesignCode.says(QrMake.wifi(WifiInfo("Mi red", "12345678", "WPA"))!!)); assertEquals("Enseñará el texto", DesignCode.says("Hola"))
        val i = DesignCode.item(DesignPage(1000, 1000), "Hola"); assertNull(DesignCode.doubt(i)); for (mal in listOf(i.copy(color = 0xFFCCCCCC), i.copy(color = 0xFFFFFFFF, ink = 0xFF000000), i.copy(soft = 0.05f), i.copy(opacity = 0.4f), i.copy(mix = TopMix.OVERLAY), i.copy(w = 60f, h = 60f))) assertNotNull(DesignCode.doubt(mal))
        val s = Designs.sane(i.copy(mirror = true, color2 = 1, art = "i-heart", shape = DesignShape.STAR)); assertEquals(i.copy(), s); assertTrue(!i.painted && !i.covers(i.x, i.y) && i.hits(i.x, i.y)); assertNull(Designs.sane(i.copy(kind = DesignKind.TEXT)).code)
        // Ni «Mi estilo» ni cambiar varios colores a la vez lo dejan ilegible, y al cambiar de medida sigue cuadrado.
        val p = DesignPage(1000, 1000, items = listOf(i.copy(id = 1))); for (fit in DesignFit.entries) DesignAdapt.page(p, 1080, 1920, fit) { null }.items.single().let { assertEquals(it.w, it.h, "$fit") }; assertTrue(p.usedColors().none { it == i.color })
    }

    // ---- dibujo a mano

    private fun onda(n: Int = 200) = List(n) { t -> 200f + t * 3f to 500f + 120f * kotlin.math.sin(t / 15f) }
    @Test fun elTrazoPasaPorDondeElDedo() {
        medidor(); val i = assertNotNull(DesignTrace.item(listOf(onda()), 20f, 0xFF000000, 1f)); val b = pinta(DesignPage(1000, 1000, null, listOf(i.copy(id = 1)))); assertTrue(i.trace!!.sound)
        for ((x, y) in onda()) { assertTrue(b[x.toInt(), y.toInt()].alpha > 0.95f, "$x,$y") }
        // A menos de un píxel de lo dibujado y con muchos menos puntos.
        val fino = pinta(DesignPage(1000, 1000, null, listOf(DesignTrace.item(listOf(onda()), 4f, 0xFF000000, 1f)!!.copy(id = 1)))); for (x in 0 until 1000 step 2) for (y in 0 until 1000 step 2) if (fino[x, y].alpha > 0.3f) assertTrue(onda().zipWithNext().any { (p, q) -> hypot(p.first - x, p.second - y) + hypot(q.first - x, q.second - y) < hypot(p.first - q.first, p.second - q.second) + 9 }, "$x,$y")
        assertTrue(DesignTrace.thin(onda()).size < 60, "${DesignTrace.thin(onda()).size}")
        // Un zigzag conserva sus esquinas; un toque es un punto.
        val z = listOf(100f to 100f, 300f to 100f, 100f to 300f, 300f to 300f); val e = pinta(DesignPage(400, 400, null, listOf(DesignTrace.item(listOf(z), 6f, 0xFF000000, 1f)!!.copy(id = 1)))); for ((x, y) in z) assertTrue(e[x.toInt(), y.toInt()].alpha > 0.9f); assertTrue(e[200, 90].alpha < 0.05f && e[200, 100].alpha > 0.9f)
        val punto = pinta(DesignPage(400, 400, null, listOf(DesignTrace.item(listOf(listOf(200f to 200f)), 40f, 0xFF000000, 1f)!!.copy(id = 1)))); assertTrue(punto[200, 200].alpha > 0.9f && punto[214, 200].alpha > 0.9f && punto[226, 200].alpha < 0.05f)
        assertNull(DesignTrace.item(emptyList(), 5f, 0, 1f))
    }

    @Test fun seTocaSuLineaYSeEstiraConSuCaja() {
        medidor(); val i = Designs.sane(DesignTrace.item(listOf(listOf(200f to 200f, 800f to 200f, 800f to 800f)), 20f, 0xFF000000, 1f)!!.copy(id = 1)); assertTrue(i.hits(500f, 205f)); assertTrue(!i.hits(400f, 600f)); assertTrue(i.hits(400f, 230f, 25f)); assertTrue(i.holds(400f, 600f)); assertTrue(!i.covers(500f, 200f))
        val v = i.copy(mirror = true); assertTrue(v.hits(200f, 600f) && !v.hits(800f, 600f)); val d = Designs.scaled(i, 2f); assertTrue(d.hits(i.x, i.y - 600f)); val b = pinta(DesignPage(1000, 1000, null, listOf(Designs.scaled(i, 0.5f)))); assertTrue(b[500, 350].alpha > 0.9f)
        // El subrayador no se oscurece donde se cruza consigo mismo.
        val x = pinta(DesignPage(1000, 1000, null, listOf(DesignTrace.item(listOf(listOf(200f to 200f, 800f to 800f), listOf(800f to 200f, 200f to 800f)), 60f, 0xFF000000, 0.45f)!!.copy(id = 1)))); assertEquals(0.45f, x[500, 500].alpha, 0.02f); assertEquals(0.45f, x[300, 300].alpha, 0.02f)
        // Contorno por fuera.
        val c = pinta(DesignPage(1000, 1000, null, listOf(i.copy(edge = 0.02f, edgeColor = 0xFFFF0000)))); assertTrue(c[500, 200].red < 0.1f && c[500, 200].alpha > 0.9f); assertTrue(c[500, 216].red > 0.8f, "${c[500, 216]}")
        for (mal in listOf(i.trace!!.copy(w = 0), i.trace!!.copy(lines = emptyList()), i.trace!!.copy(lines = listOf("mz")), i.trace!!.copy(lines = listOf("m1 2z")), i.trace!!.copy(lines = listOf("m1 2l3")), i.trace!!.copy(lines = listOf("m1 2m3 4")), i.trace!!.copy(lines = listOf("l1 2")), i.trace!!.copy(lines = listOf("m1 99999999999")), i.trace!!.copy(lines = listOf("")), i.trace!!.copy(lines = listOf("x1 2")), i.trace!!.copy(lines = List(DesignTrace.MOST + 1) { "m1 1l0 0" }))) { val x = Designs.sane(i.copy(trace = mal)); assertEquals(mal, x.trace, "no se pierde"); assertTrue(!x.hits(x.x, x.y) && x.spill == 0f); assertEquals(0f, pinta(DesignPage(1000, 1000, null, listOf(x.copy(id = 1))))[x.x.toInt(), x.y.toInt()].alpha, "no tapa nada") }
    }

    @Test fun losTrazosSonUnSoloPaso() {
        val h = DesignHistory(listOf(DesignPage(1000, 1000))); fun put(a: DesignHistory, i: DesignItem): DesignHistory? { return a.push(a.current.plus(i)) }; val pen = Pen(); var s: Sketch<DesignHistory>? = null; var now = h
        repeat(3) { n -> s = Sketch.add(s, now, 0, pen, 12f, listOf(100f to 100f * n, 400f to 100f * n + 50), ::put); now = s!!.made }
        assertEquals(2, now.size); assertEquals(3, now.current.items.single().trace!!.lines.size); assertEquals(h.pages, now.undo().pages); val menos = Sketch.less(s!!, 12f, ::put); assertEquals(2, menos.made.current.items.single().trace!!.lines.size); val cero = Sketch.less(Sketch.less(menos, 12f, ::put), 12f, ::put); assertTrue(cero.made === cero.from && cero.strokes.isEmpty() && cero.gone.size == 3); val vuelve = Sketch.more(Sketch.more(Sketch.more(cero, 12f, ::put), 12f, ::put), 12f, ::put); assertEquals(s!!.made.current, vuelve.made.current); assertTrue(vuelve.gone.isEmpty()); assertTrue(Sketch.add(menos, menos.made, menos.page, menos.pen, 12f, listOf(1f to 1f, 9f to 9f), ::put)!!.gone.isEmpty(), "un trazo nuevo borra lo que se podía rehacer")
        // Otro color, otra página u otro cambio por medio: empieza otro dibujo y no se pierde nada.
        val rojo = Sketch.add(s, now, 0, pen.copy(color = 0xFFFF0000), 12f, listOf(1f to 1f, 9f to 9f), ::put)!!; assertEquals(2, rojo.made.current.items.size); assertSame(now, rojo.from); val otro = now.push(now.current.copy(background = 1)); val t = Sketch.add(s, otro, 0, pen, 12f, listOf(1f to 1f, 9f to 9f), ::put)!!; assertEquals(1L, t.made.current.background); assertEquals(2, t.made.current.items.size); assertNull(Sketch.add(null, h, 0, pen, 12f, listOf(1f to 1f)) { _, _ -> null })
        // Uno que pesa mucho se parte en dos objetos.
        val r = kotlin.random.Random(1); s = null; now = h; repeat(60) { s = Sketch.add(s, now, 0, pen, 4f, List(300) { r.nextFloat() * 900 to r.nextFloat() * 900 }, ::put); now = s!!.made }; assertTrue(now.current.items.size > 1); assertEquals(60, now.current.items.sumOf { it.trace!!.lines.size }); assertTrue(now.current.items.all { it.trace!!.weight <= DesignTrace.HEAVY }); assertTrue(now.current.items.all { it.trace!!.sound })
        // El historial no crece sin fin con dibujos grandes, y siempre quedan pasos para deshacer.
        repeat(120) { n -> now = now.push(now.current.edit(1) { it.copy(x = n * 5f) }) }; assertTrue(now.size in DesignHistory.LEAST..60, "${now.size}"); assertTrue(now.states.sumOf { p -> p.items.sumOf { it.trace?.weight ?: 0 } } <= DesignHistory.HEAVY || now.size == DesignHistory.LEAST); repeat(5) { now = now.undo() }; assertTrue(now.canRedo)
    }

    // ---- estilo por palabras

    private fun texto(t: String) = DesignItem(1, DesignKind.TEXT, 500f, 500f, 900f, 100f, text = t, fontSize = 80f, color = 0xFF000000)
    @Test fun lasCuentasDeLasPalabras() {
        val i = texto("Hola a  todos\nhoy"); assertEquals(listOf(0..3, 5..5, 8..12, 14..16), DesignWords.of(i.text)); val r = DesignWords.on(i, setOf(0, 2)) { it.copy(color = 1) }; assertEquals(listOf(DesignRun(0, 4, 1), DesignRun(8, 13, 1)), r.runs)
        assertEquals(listOf(DesignRun(0, 13, 1)), DesignWords.on(i, setOf(0, 1, 2)) { it.copy(color = 1) }.runs, "seguidas llevan también el hueco"); val n = DesignWords.on(r, setOf(2, 3)) { it.copy(bold = true) }; assertEquals(listOf(DesignRun(0, 4, 1), DesignRun(8, 13, 1, true), DesignRun(13, 17, null, true)), n.runs)
        assertEquals(emptyList(), DesignWords.on(r, setOf(0, 1, 2, 3)) { DesignRun(it.from, it.to) }.runs); assertEquals(i, DesignWords.on(i, emptySet()) { it.copy(color = 1) }); assertTrue(DesignWords.at(r, setOf(0)).all { it.color == 1L }); assertTrue(DesignWords.at(r, setOf(0, 1)).any { it.color == null })
        // Al escribir, lo que no se toca conserva lo suyo.
        assertEquals("todos", DesignWords.write(r, "Muy buenas, Hola a  todos\nhoy").let { x -> x.text.substring(x.runs[1].from, x.runs[1].to) }); DesignWords.write(r, "Hola a  todas\nhoy").let { x -> assertEquals("todas", x.text.substring(x.runs[1].from, x.runs[1].to)) }; DesignWords.write(r, "Hola a  hoy").let { assertEquals(listOf(DesignRun(0, 4, 1)), it.runs) }; assertEquals(emptyList(), DesignWords.write(r, "").runs)
        assertEquals("Adiós", DesignWords.write(r, "Adiós a  todos\nhoy").let { x -> x.text.substring(x.runs[0].from, x.runs[0].to) })
        // Nada que se salga o se pise.
        assertEquals(listOf(DesignRun(0, 6, 1), DesignRun(6, 9, 2)), DesignWords.sane(listOf(DesignRun(4, 40, 2), DesignRun(-3, 6, 1), DesignRun(2, 2, 3), DesignRun(1, 5)), "x".repeat(9))); assertEquals(emptyList(), Designs.sane(caja(1).copy(runs = r.runs)).runs)
    }

    private fun colores(i: DesignItem): Map<String, Int> { val b = pinta(DesignPage(1000, 1000, null, listOf(DesignDraw.fitted(i, m)))); val out = mutableMapOf<String, Int>()
        for (x in 0 until 1000 step 2) for (y in 0 until 1000 step 2) { val c = b[x, y]; if (c.alpha > 0.95f) { val k = if (c.red > 0.8f && c.green < 0.3f) "rojo" else if (c.green > 0.8f && c.red > 0.8f) "amarillo" else if (c.blue > 0.8f && c.red < 0.3f) "azul" else if (c.red < 0.2f && c.blue < 0.2f) "negro" else "otro"; out[k] = (out[k] ?: 0) + 1 } }; return out }
    @Test fun cadaPalabraConSuColor() {
        medidor(); val i = DesignWords.on(texto("MMMM MMMM"), setOf(1)) { it.copy(color = 0xFFFF0000) }; colores(i).let { assertTrue(it["rojo"]!! > 500 && abs(it["rojo"]!! - it["negro"]!!) < it["negro"]!! * 0.1, "$it") }
        // En curva, con degradado y resaltada también.
        colores(i.copy(bend = 300f)).let { assertTrue(it["rojo"]!! > 400 && it["negro"]!! > 400, "$it") }; for (b in listOf(0f, 300f)) colores(i.copy(bend = b, color = 0xFF0000FF, color2 = 0xFF0000FF)).let { assertTrue(it["rojo"]!! > 400 && it["azul"]!! > 400 && (it["negro"] ?: 0) == 0, "$b $it") }
        val a = colores(i).values.sum(); colores(DesignWords.on(i, setOf(1)) { it.copy(mark = 0xFFFFFF00) }).let { assertTrue(it["amarillo"]!! > 500 && it["rojo"]!! > 500, "$it") }; assertTrue(colores(DesignWords.on(i, setOf(0)) { it.copy(line = true) }).values.sum() > a + 100); assertTrue(colores(DesignWords.on(i, setOf(0)) { it.copy(bold = true) }).values.sum() > a + 200)
        // El contorno es de un color para todas.
        colores(i.copy(edge = 0.08f, edgeColor = 0xFF0000FF)).let { assertTrue(it["azul"]!! > 500 && it["rojo"]!! > 400, "$it") }
    }

    // ---- guardado

    @Test fun seGuardaYVuelveIgual() {
        val t = DesignTrace.item(listOf(onda()), 12f, 0xFF0000FF, 0.45f)!!; val todo = DesignPage(1000, 1000, items = listOf(caja(encima, TopMix.SCREEN), DesignCode.item(DesignPage(1000, 1000), "https://example.org"), t, DesignWords.on(texto("Hola a todos"), setOf(1)) { it.copy(color = 5, mark = 6, line = true, bold = false, italic = true) }).mapIndexed { n, i -> Designs.sane(i.copy(id = n + 1)) })
        val p0 = DesignProjects.create("Todo", 1000, 1000).getOrThrow(); val p = p0.copy(history = p0.history.push(todo)); DesignProjects.save(p).getOrThrow(); assertEquals(todo, DesignProjects.load(p.id).project!!.page)
        for (i in todo.items) { val l = PhotoLayers.page(1200, 900).copy(items = listOf(i)); val f = foto().con(l); assertEquals(5, f.needs, i.title()); assertEquals(l, PhotoProjects.load(f.id).project!!.history.current.layers) }; assertEquals(3, foto().con(PhotoLayers.page(1200, 900).copy(items = listOf(caja(1)))).needs)
        assertEquals(listOf("Rectángulo", "Código QR", "Dibujo a mano"), todo.items.take(3).map { it.title() })
    }

    // ---- lo que encontró la revisión

    private fun tras(antes: String, r: DesignRun, despues: String) = DesignWords.write(texto(antes).copy(runs = listOf(r)), despues).runs.map { despues.substring(it.from, it.to) }
    @Test fun elEstiloNoParteUnEmojiNiSeContagia() {
        val r = DesignRun(0, 2, color = 5)
        for (n in listOf("😁 adiós", "😁 hola!", "😁 hola", "😀 hola!", "😀😁 hola")) tras("😀 hola", r, n).forEach { t -> assertTrue(!t.first().isLowSurrogate() && !t.last().isHighSurrogate(), "$n $t") }
        assertEquals(listOf("😀"), tras("😀 hola", r, "😀 hola!")); assertEquals(listOf(DesignRun(0, 2, 5)), DesignWords.sane(listOf(DesignRun(0, 1, 5)), "😀 hola")); assertEquals(listOf(DesignRun(0, 2, 5)), DesignWords.sane(listOf(DesignRun(1, 2, 5)), "😀 hola"))
        val o = DesignRun(5, 11, color = 5); assertEquals(listOf("oferta"), tras("Gran oferta", o, "Gran oferta hoy")); assertEquals(listOf("oferta"), tras("Gran oferta", o, "Gran super oferta")); assertEquals(listOf("ofertas"), tras("Gran oferta", o, "Gran ofertas")); assertEquals(listOf("superoferta"), tras("Gran oferta", o, "Gran superoferta"))
        assertEquals(listOf("ganga"), tras("Gran oferta", o, "Gran ganga")); assertEquals(listOf("oferta"), tras("Gran oferta", o, "oferta")); assertEquals(emptyList(), tras("Gran oferta", o, "Gran "))
    }

    @Test fun engordadoOConCurvasAnchasNoSeCorta() {
        medidor(); val raya = DesignTrace.item(listOf(listOf(300f to 500f, 700f to 500f)), 40f, 0xFF000000, 0.45f)!!.copy(id = 1); val gordo = raya.copy(trace = raya.trace!!.copy(width = 100 * DesignTrace.UNIT))
        for (x in listOf(gordo, gordo.copy(opacity = 1f, mix = TopMix.MULTIPLY), gordo.copy(shadow = null, mirror = true))) { val b = pinta(DesignPage(1000, 1000, 0xFFFFFFFF.takeIf { x.mix != TopMix.NORMAL }, listOf(x))); val solo = b[500, 500]; for (y in listOf(455, 545)) assertEquals(solo, b[500, y], "$y"); assertTrue(b[500, 440] != solo) }
        val rueda = List(13) { val a = it * Math.PI / 6; (500 + 200 * Math.cos(a)).toFloat() to (500 + 200 * Math.sin(a)).toFloat() }; assertEquals(0f, DesignTrace.item(listOf(rueda), 20f, 0xFF000000, 1f)!!.trace!!.spill)
        // Un hexágono hecho deprisa tiene lados rectos.
        val seis = List(7) { val a = it * Math.PI / 3; (500 + 300 * Math.cos(a)).toFloat() to (500 + 300 * Math.sin(a)).toFloat() }; val h = pinta(DesignPage(1000, 1000, null, listOf(DesignTrace.item(listOf(seis), 10f, 0xFF000000, 1f)!!.copy(id = 1)))); assertTrue(h[500, 760].alpha > 0.9f); assertEquals(0f, h[500, 775].alpha)
    }

    @Test fun loQueNoEsUnaWebVaTalCual() { for (t in listOf("mailto:ana@example.org", "geo:40.4,-3.7", "ana@example.org", "3.14", "tel:+34600000000", "Hola")) assertEquals(t, DesignCode.written(t)); assertEquals("https://example.org:8080/a", DesignCode.written("example.org:8080/a")); assertEquals("https://192.168.1.1", DesignCode.written("192.168.1.1")); assertEquals("https://example.org/@ana", DesignCode.written("example.org/@ana")); assertEquals("http://example.org", DesignCode.written("http://example.org")) }

    @Test fun unCodigoVacioNoSeVuelveUnRectangulo() { medidor(); val i = Designs.sane(DesignCode.item(DesignPage(1000, 1000), "x").copy(id = 1, code = "")); assertEquals("", i.code); assertEquals(0f, pinta(DesignPage(1000, 1000, null, listOf(i)))[500, 500].alpha) }

    @Test fun elTextoEnCurvaElegidoDejaCogerLoDeDentro() { medidor(); val c = DesignDraw.bowed(texto("Un sello con texto en círculo"), 1f, 1000, m); assertTrue(!c.holds(c.x, c.y)); val t = DesignTrace.item(listOf(listOf(200f to 200f, 800f to 800f)), 20f, 0xFF000000, 1f)!!; assertTrue(t.holds(700f, 300f) && !t.hits(700f, 300f)) }

    @Test fun elResaltadoNoTapaElContornoNiQuitaElDegradado() {
        medidor(); val base = texto("HOLA").copy(fontSize = 200f, w = 900f, bold = true, color = 0xFFFFFFFF, edge = 0.06f, edgeColor = 0xFFFF0000); fun rojos(i: DesignItem): Int { val b = pinta(DesignPage(1000, 1000, 0xFF000000, listOf(DesignDraw.fitted(i, m)))); return (0 until 1000 step 2).sumOf { x -> (0 until 1000 step 2).count { y -> b[x, y].let { it.red > 0.9f && it.green < 0.1f && it.blue < 0.1f } } } }
        val sin = rojos(base); val con = rojos(base.copy(runs = listOf(DesignRun(0, 4, mark = 0xFF0000FF)))); assertTrue(sin > 500 && con > sin * 0.9, "$sin $con")
        val g = texto("HOLA").copy(fontSize = 200f, w = 900f, bold = true, color = 0xFFFF0000, color2 = 0xFF00FF00, gradient = 0f); fun tonos(i: DesignItem): Int { val b = pinta(DesignPage(1000, 1000, 0xFFFFFFFF, listOf(DesignDraw.fitted(i, m)))); return (0 until 1000 step 2).flatMap { x -> (0 until 1000 step 4).map { y -> b[x, y] }.filter { it.blue < 0.02f }.map { (it.green * 10).toInt() } }.toSet().size }
        assertTrue(tonos(g.copy(runs = listOf(DesignRun(0, 4, mark = 0xFF0000FF)))) > 4)
        // Al partirse en dos líneas, el espacio del final no asoma.
        val dos = texto("Uno dos").copy(fontSize = 100f, w = 200f, runs = listOf(DesignRun(0, 7, mark = 0xFF0000FF))); val f = DesignDraw.fitted(dos, m); val d = pinta(DesignPage(1000, 1000, null, listOf(f))); val t = DesignDraw.layout(f, m); assertEquals(2, t.lineCount); val fin = f.x - f.w / 2 + t.getBoundingBox(2).right; val alto = f.y - f.h / 2 + (t.getLineTop(0) + t.getLineBottom(0)) / 2; assertTrue(d[(fin - 3).toInt(), (alto - 40).toInt()].alpha > 0.9f); assertEquals(0f, d[(fin + 4).toInt(), alto.toInt()].alpha)
        // En curva, igual.
        val curva = DesignDraw.bowed(texto("HOLA A TODOS").copy(fontSize = 80f, runs = listOf(DesignRun(0, 4, mark = 0xFF0000FF))), 0.5f, 1000, m); val b = pinta(DesignPage(1000, 1000, null, listOf(curva))); assertTrue((0 until 1000 step 2).any { x -> (0 until 1000 step 2).any { y -> b[x, y].let { it.blue > 0.9f && it.red < 0.1f && it.alpha > 0.9f } } })
    }

    @Test fun conMiEstiloLasPalabrasSeSiguenLeyendo() {
        val k = DesignKitData(colors = listOf(0xFF2F6FDE, 0xFFF4C430)); val p = DesignPage(1000, 1000, 0xFFFFFFFF, listOf(texto("Hola a todos los que venís").copy(id = 1, runs = listOf(DesignRun(0, 4, color = 0xFFEEEEEE, mark = 0xFFDDDDDD), DesignRun(7, 12, color = 0xFFF0F0F0), DesignRun(13, 16, mark = 0xFF101010)))))
        val q = k.on(listOf(p)).single(); val i = q.items.single(); for (r in i.runs) { val on = r.mark ?: q.background!!; assertTrue(DesignTones.contrast(r.color ?: i.color, on) >= 3.0, "$r sobre ${Designs.hex(on)}") }
    }

    @Test fun lasDosOpcionesSeVenConLetraGrande() {
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) { Box(Modifier.requiredSize(272.dp, 400.dp)) { com.allthis.ios.ui.OneOfTwo("Enlace o texto", "Wi-Fi", false, "uno", "dos") {} } } }
        val uno = rule.onNodeWithTag("uno").fetchSemanticsNode().boundsInRoot; val dos = rule.onNodeWithTag("dos").fetchSemanticsNode().boundsInRoot; assertTrue(dos.top >= uno.bottom && dos.width >= 48f && dos.height >= 48f, "$uno $dos")
    }

    // ---- recorridos

    private fun yo(id: String) = DesignProjects.load(id).project!!.page
    private fun traza(t: String, vararg p: Pair<Float, Float>) { rule.onNodeWithTag(t).performTouchInput { val l = p.map { Offset(width * it.first, height * it.second) }; down(l[0]); l.drop(1).forEach { moveTo(it) }; up() }; rule.waitForIdle() }

    @Test fun dibujarEnUnDiseno() {
        val p = DesignProjects.create("Prueba", 1000, 1000).getOrThrow(); abre(Screen.Design(p.id)); espera("diseno-lienzo"); toca("diseno-dibujar"); espera("lapiz-lienzo")
        traza("lapiz-lienzo", 0.3f to 0.4f, 0.4f to 0.5f, 0.6f to 0.4f); traza("lapiz-lienzo", 0.3f to 0.6f, 0.6f to 0.6f); assertEquals(2, yo(p.id).items.single().trace!!.lines.size); assertEquals(2, DesignProjects.load(p.id).project!!.history.size)
        toca("diseno-deshacer"); assertEquals(1, yo(p.id).items.single().trace!!.lines.size); toca("diseno-deshacer"); assertEquals(0, yo(p.id).items.size); rule.onNodeWithTag("lapiz-listo").assertTextContains("Dejar de dibujar", substring = true)
        toca("diseno-rehacer"); toca("diseno-rehacer"); assertEquals(2, yo(p.id).items.single().trace!!.lines.size); toca("diseno-deshacer"); traza("lapiz-lienzo", 0.3f to 0.7f, 0.6f to 0.7f); color("lapiz-color", "rojo"); traza("lapiz-lienzo", 0.5f to 0.3f, 0.5f to 0.8f); assertEquals(listOf(0xFF1A1A1A, 0xFFC62828), yo(p.id).items.map { it.color })
        // Dos dedos no pintan.
        rule.onNodeWithTag("lapiz-lienzo").performTouchInput { down(0, Offset(100f, 100f)); down(1, Offset(200f, 200f)); moveTo(0, Offset(120f, 130f)); up(0); up(1) }; rule.waitForIdle(); assertEquals(2, yo(p.id).items.size)
        rule.onNodeWithTag("lapiz-listo").performScrollTo().performClick(); rule.waitForIdle(); rule.onNodeWithTag("diseno-trazo-grosor").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }; rule.waitForIdle(); yo(p.id).items.last().let { assertEquals(40f * DesignTrace.UNIT, it.trace!!.width.toFloat(), 3f) }
        toca("diseno-deshacer"); toca("diseno-deshacer"); assertEquals(1, yo(p.id).items.size); toca("diseno-deshacer"); assertEquals(0, yo(p.id).items.size); toca("diseno-rehacer"); assertEquals(2, yo(p.id).items.single().trace!!.lines.size)
    }

    @Test fun ponerYCambiarUnCodigo() {
        val p = DesignProjects.create("Prueba", 1000, 1000).getOrThrow(); abre(Screen.Design(p.id)); espera("diseno-lienzo"); toca("diseno-anadir-qr"); espera("qr-diseno-escribir"); rule.onNodeWithTag("qr-diseno-escribir").performTextReplacement("example.org"); rule.waitForIdle(); toca("qr-diseno-ok"); assertEquals("https://example.org", yo(p.id).items.single().code)
        toca("diseno-cambiar-qr"); toca("qr-diseno-wifi"); rule.onNodeWithTag("qr-diseno-red").performTextReplacement("Casa rural"); rule.onNodeWithTag("qr-diseno-clave").performTextReplacement("12345678"); rule.waitForIdle(); toca("qr-diseno-ok"); assertEquals("WIFI:T:WPA;S:Casa rural;P:12345678;;", yo(p.id).items.single().code)
        toca("diseno-cambiar-qr"); toca("qr-diseno-ok"); assertEquals("WIFI:T:WPA;S:Casa rural;P:12345678;;", yo(p.id).items.single().code, "abrirlo y aceptar no lo cambia"); color("diseno-qr-tinta", "gris-claro"); assertEquals(1, rule.onAllNodesWithTag("diseno-qr-aviso").fetchSemanticsNodes().size); toca("diseno-deshacer"); assertEquals(0, rule.onAllNodesWithTag("diseno-qr-aviso").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithTag("diseno-h-color").fetchSemanticsNodes().size)
    }

    @Test fun palabrasYMezclaDesdeElPanel() {
        val p = DesignProjects.create("Prueba", 1000, 1000).getOrThrow().let { p -> p.copy(history = p.history.push(p.page.copy(items = listOf(texto("Hola a todos"))))).also { DesignProjects.save(it).getOrThrow() } }; abre(Screen.Design(p.id)); espera("diseno-lienzo"); toca("editor-grupo-capas"); toca("diseno-capa-1"); toca("editor-grupo-objeto"); desliza("diseno-h-words"); toca("diseno-palabra-2")
        desliza("diseno-palabras-negrita"); color("diseno-palabras-color", "rojo"); assertEquals(listOf(DesignRun(7, 12, 0xFFC62828, true)), yo(p.id).items.single().runs); desliza("diseno-palabras-quitar"); assertEquals(emptyList(), yo(p.id).items.single().runs); toca("diseno-deshacer"); assertEquals(1, yo(p.id).items.single().runs.size)
        rule.onNodeWithTag("diseno-elegido").performScrollTo(); desliza("diseno-h-mix"); desliza("diseno-mezcla-multiply"); assertEquals(TopMix.MULTIPLY, yo(p.id).items.single().mix)
    }

    @Test fun enUnaFoto() {
        val p = foto(); abre(Screen.PhotoProject(p.id)); espera("editor-vista"); fun capas(): List<DesignItem> { return PhotoProjects.load(p.id).project!!.history.current.layers?.items.orEmpty() }; toca("editor-seccion-elements"); desliza("editor-grupo-dibujar"); espera("lapiz-lienzo")
        traza("lapiz-lienzo", 0.3f to 0.4f, 0.6f to 0.5f); traza("lapiz-lienzo", 0.3f to 0.6f, 0.6f to 0.7f); assertEquals(2, capas().single().trace!!.lines.size); toca("editor-deshacer"); assertEquals(1, capas().single().trace!!.lines.size); toca("editor-deshacer"); assertEquals(0, capas().size); toca("editor-rehacer"); assertEquals(1, capas().single().trace!!.lines.size); toca("editor-deshacer"); traza("lapiz-lienzo", 0.3f to 0.4f, 0.6f to 0.5f)
        rule.onNodeWithTag("lapiz-listo").performScrollTo().performClick(); rule.waitForIdle(); desliza("diseno-h-mix"); desliza("diseno-mezcla-screen"); assertEquals(TopMix.SCREEN, capas().single().mix); toca("editor-deshacer"); assertEquals(TopMix.NORMAL, capas().single().mix)
    }

    @Test fun enUnVideoNoSeOfreceMezclar() { val i = caja(1); assertTrue(ItemTool.MIX in i.tools()); assertTrue(ItemTool.MIX !in i.tools(mixes = false)); assertTrue(ItemTool.WORDS in texto("a").tools(mixes = false) && ItemTool.WORDS !in i.tools()) }

    // ---- capturas

    @Test fun pantallaA320() = pantalla(320, 1f)
    @Test fun pantallaA320ConLetraGrande() = pantalla(320, 2f)
    @Test fun pantallaA430() = pantalla(430, 1f)
    @Test fun pantallaA430ConLetraGrande() = pantalla(430, 2f)
    private fun pantalla(ancho: Int, letra: Float) {
        val t = DesignWords.on(DesignWords.on(texto("Vuelve la fiesta del barrio ficticio").copy(y = 250f, h = 200f), setOf(2)) { it.copy(color = 0xFFEF6F6C, bold = true) }, setOf(4, 5)) { it.copy(mark = 0xFFF4C430) }
        val p = DesignProjects.create("Prueba", 1000, 1000).getOrThrow().let { p -> p.copy(history = p.history.push(p.page.copy(background = 0xFFFAF1DD, items = listOf(t, DesignCode.item(p.page, "https://example.org").copy(id = 2, x = 780f, y = 780f, color = 0xFF1B2F55))))).also { DesignProjects.save(it).getOrThrow() } }
        val s = "${ancho}_$letra"; abre(Screen.Design(p.id), ancho, letra); espera("diseno-lienzo"); toca("editor-grupo-anadir"); captura("anadir_$s"); desliza("diseno-dibujar"); espera("lapiz-lienzo"); traza("lapiz-lienzo", 0.2f to 0.55f, 0.25f to 0.7f, 0.4f to 0.6f, 0.5f to 0.8f); captura("lapiz_$s"); rule.onNodeWithTag("lapiz-color-nombre").performScrollTo(); captura("lapiz2_$s"); desliza("lapiz-listo"); captura("trazo_$s")
        toca("editor-grupo-capas"); desliza("diseno-capa-2"); toca("editor-grupo-objeto"); captura("qr_$s"); desliza("diseno-cambiar-qr"); toca("qr-diseno-wifi"); captura("qrwifi_$s"); rule.onNodeWithTag("qr-diseno-texto").performClick(); rule.waitForIdle(); rule.onNodeWithTag("qr-diseno-ok").performClickSeguro(); toca("editor-grupo-capas"); desliza("diseno-capa-1"); toca("editor-grupo-objeto"); desliza("diseno-h-words"); desliza("diseno-palabra-2"); captura("palabras_$s"); desliza("diseno-palabras-negrita"); captura("palabras2_$s"); rule.onNodeWithTag("diseno-elegido").performScrollTo(); desliza("diseno-h-mix"); captura("mezcla_$s")
    }
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performClickSeguro() { performClick(); rule.waitForIdle() }

    private fun guarda(dir: File, n: String, p: DesignPage) { val b = DesignDraw.bitmap(p, p.width, p.height, false, { null }, m); File(dir, "$n.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(b.asSkiaBitmap()).encodeToData()!!.bytes) }
    private fun captura(n: String) { if (System.getenv("SIN_CAPTURAS") != null) return; val dir = File("build/capturas-trazo").apply { mkdirs() }; for ((k, x) in rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().indices.withIndex()) File(dir, "$n${if (k == 0) "" else "_$k"}.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(rule.onAllNodes(androidx.compose.ui.test.isRoot())[x].captureToImage().asSkiaBitmap()).encodeToData()!!.bytes) }
    private fun abre(s: Screen, ancho: Int = 390, letra: Float = 1f) { val store = Store(); rule.setContent { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, letra)) { Box(Modifier.requiredSize(ancho.dp, 740.dp)) { EnHiloInterfaz { AllThisIosApp(store, s) } } } }; rule.waitForIdle() }
    private fun espera(t: String) = rule.waitUntil(15_000) { rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty() }
    private fun toca(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }
    /** Los colores están en una fila que corre de lado dentro de un panel que sube y baja: primero uno y luego el otro. */
    private fun color(t: String, n: String) { rule.onNodeWithTag("$t-nombre").performScrollTo(); desliza("$t-$n") }
    private fun desliza(t: String) { rule.onNodeWithTag(t).performScrollTo().performClick(); rule.waitForIdle() }
}
