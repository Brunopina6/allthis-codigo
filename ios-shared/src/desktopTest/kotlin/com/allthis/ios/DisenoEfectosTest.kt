package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.ArtKind
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignLook
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShadow
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignStyle
import com.allthis.ios.data.DesignStyles
import com.allthis.ios.data.Designs
import com.allthis.ios.data.Store
import com.allthis.ios.data.unit
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Catálogo creativo, entrega 2: sombra, resplandor, contorno y desenfoque de los objetos. */
class DisenoEfectosTest {
    @get:Rule val rule = createComposeRule()
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-efectos").toFile().path); AppDisk.fakeSpace = null; ArtShelf.broken = false }

    private lateinit var m: TextMeasurer; private lateinit var letras: FontFamily.Resolver
    private fun medidor() { rule.setContent { m = rememberTextMeasurer(); letras = LocalFontFamilyResolver.current }; rule.waitForIdle() }
    private fun pinta(vararg i: DesignItem, lado: Int = 200, fondo: Long? = 0xFFFFFFFF, foto: ImageBitmap? = null): PixelMap = DesignDraw.bitmap(DesignPage(1000, 1000, fondo, i.toList()), lado, lado, false, { foto }, m).toPixelMap()
    private val caja = DesignItem(1, DesignKind.SHAPE, 500f, 500f, 400f, 400f, color = 0xFFFF0000)
    private val dura = DesignShadow(color = 0xFF0000FF, alpha = 1f, blur = 0f, angle = 0f, distance = 0.25f)

    /** La sombra cae hacia donde se dice en el lienzo, también con el objeto girado o vuelto. */
    @Test fun laSombraCaeDondeToca() {
        medidor()
        for (giro in listOf(0f, 90f, 180f, -90f)) for (vuelto in listOf(false, true)) { val base = caja.copy(rotation = giro, mirror = vuelto)
            for ((a, x, y) in listOf(Triple(0f, 750, 500), Triple(90f, 500, 750), Triple(180f, 250, 500), Triple(-90f, 500, 250))) { val p = pinta(base.copy(shadow = dura.copy(angle = a))); val c = p[x / 5, y / 5]
                assertTrue(c.blue > 0.95f && c.red < 0.05f, "giro $giro, espejo $vuelto, hacia $a: $c"); assertTrue(p[(1000 - x) / 5, (1000 - y) / 5].let { it.red > 0.95f && it.blue > 0.95f }, "al otro lado no hay"); assertTrue(p[100, 100].red > 0.95f && p[100, 100].blue < 0.05f, "el objeto va encima") } }
    }

    @Test fun difuminarNoCortaLosBordes() {
        medidor(); val p = pinta(caja.copy(shadow = dura.copy(blur = 0.1f, distance = 0f)))
        val f = (0 until 60).map { p[it, 100].red }; assertTrue(f.zipWithNext().all { (a, b) -> b <= a + 0.01f }, "se apaga poco a poco"); assertTrue(f[0] > 0.98f && f[55] < 0.75f); assertTrue(f.zipWithNext().all { (a, b) -> a - b < 0.12f }, "sin un corte")
        val s = pinta(caja.copy(soft = 0.05f)); assertTrue(s[60, 100].green in 0.3f..0.7f, "en el borde, a medias"); assertTrue(s[53, 100].green in 0.02f..0.98f, "se sale de su caja"); assertEquals(1f, s[100, 100].red, 0.02f)
    }

    @Test fun elContornoVaPorFueraEnTodo() {
        medidor(); val b = pinta(caja.copy(edge = 0.1f, edgeColor = 0xFF00FF00)); assertTrue(b[55, 100].green > 0.95f && b[55, 100].red < 0.05f); assertTrue(b[63, 100].red > 0.95f && b[63, 100].green < 0.05f, "por dentro no se come nada"); assertTrue(b[53, 53].green > 0.95f && b[53, 53].red < 0.05f, "la esquina de un rectángulo es recta"); assertEquals(1f, b[50, 100].blue)
        for (s in DesignShape.entries) { val con = pinta(caja.copy(shape = s, edge = 0.05f, edgeColor = 0xFF00FF00)); val sin = pinta(caja.copy(shape = s)); var verdes = 0
            for (x in 0 until 200) for (y in 0 until 200) { if (con[x, y].green > 0.9f && con[x, y].red < 0.1f) verdes++; if (sin[x, y].green < 0.02f) assertTrue(con[x, y].red > 0.95f, "$s: el contorno tapa la forma") }; assertTrue(verdes > 100, "$s: $verdes") }
        runBlocking { assertTrue(ArtShelf.load()) }
        ArtKind.entries.forEach { k -> val a = Designs.art(DesignPage(1000, 1000), ArtShelf.search(k, "").first()); val p = pinta(a.copy(edge = 0.08f, edgeColor = 0xFF123456)); assertTrue(p.buffer.count { it == 0xFF123456.toInt() } > 100, k.label) }
        val foto = ImageBitmap(10, 10).also { val c = androidx.compose.ui.graphics.Canvas(it); c.drawRect(0f, 0f, 10f, 10f, androidx.compose.ui.graphics.Paint().apply { color = androidx.compose.ui.graphics.Color.Red }) }
        pinta(DesignItem(1, DesignKind.IMAGE, 500f, 500f, 400f, 400f, file = "f", fileW = 10, fileH = 10, shape = DesignShape.HEART, edge = 0.05f, edgeColor = 0xFF00FF00, shadow = dura), foto = foto).let { p -> assertTrue(p[100, 100].red > 0.9f); assertTrue(p.buffer.count { it == 0xFF00FF00.toInt() } > 100); assertTrue(p.buffer.count { it == 0xFF0000FF.toInt() } > 100) }
    }

    @Test fun textoConContornoYMediaOpacidad() {
        medidor(); val t = DesignDraw.fitted(DesignItem(1, DesignKind.TEXT, 500f, 500f, 900f, 100f, text = "HOLA", fontSize = 260f, bold = true, color = 0xFFFF0000), m)
        val sin = pinta(t); val con = pinta(t.copy(edge = 0.05f, edgeColor = 0xFF00FF00)); assertTrue(con.buffer.count { it == 0xFF00FF00.toInt() } > 200)
        for (x in 0 until 200) for (y in 0 until 200) if (sin[x, y].green < 0.02f) assertTrue(con[x, y].red > 0.95f && con[x, y].green < 0.1f, "la letra queda encima")
        val medio = pinta(t.copy(edge = 0.05f, edgeColor = 0xFF00FF00, opacity = 0.5f)); for (x in 0 until 200 step 3) for (y in 0 until 200 step 3) assertEquals((con[x, y].green + 1) / 2, medio[x, y].green, 0.03f, "$x, $y")
        // Con degradado también lleva contorno, y este no se tiñe.
        assertTrue(pinta(t.copy(color2 = 0xFF0000FF, edge = 0.05f, edgeColor = 0xFF00FF00)).buffer.count { it == 0xFF00FF00.toInt() } > 200)
    }

    @Test fun alAmpliarCreceConElObjeto() {
        val i = caja.copy(shadow = dura, edge = 0.1f); val g = Designs.scaled(i, 2f); assertEquals(i.shadow, g.shadow); assertEquals(2 * i.unit, g.unit, 0.01f)
        medidor(); val a = pinta(i); val b = pinta(i, lado = 400); var mal = 0; for (x in 0 until 200) for (y in 0 until 200) if (abs(a[x, y].blue - b[2 * x, 2 * y].blue) > 0.3f) mal++; assertTrue(mal < 400, "al 200 % sale igual: $mal")
    }

    @Test fun seGuardaSeLimitaYViajaEnUnEstilo() {
        val p = DesignProjects.create("X", 1000, 1000).getOrThrow(); val i = DesignLook.STICKER.on(caja).copy(soft = 0.01f); DesignProjects.save(p.copy(history = p.history.push(p.page.copy(items = listOf(i))))).getOrThrow(); assertEquals(i, DesignProjects.load(p.id).project!!.page.items.single())
        Designs.sane(caja.copy(edge = Float.NaN, soft = 9f, shadow = DesignShadow(alpha = 7f, blur = Float.POSITIVE_INFINITY, angle = 720f, distance = -3f))).let { assertEquals(0f, it.edge); assertEquals(DesignLook.MAX_SOFT, it.soft); assertEquals(DesignShadow(alpha = 1f, blur = 0f, angle = 0f, distance = 0f), it.shadow) }
        val e: DesignStyle = DesignStyles.add("Pegatina", i).getOrThrow().single(); val t = DesignItem(2, DesignKind.TEXT, 0f, 0f, 100f, 50f, text = "a"); e.on(t).let { assertEquals(i.shadow, it.shadow); assertEquals(i.edge, it.edge); assertEquals("a", it.text) }
        DesignLook.entries.forEach { l -> listOf(caja, t, caja.copy(color = 0xFFFFFFFF)).forEach { x -> assertEquals(l, DesignLook.of(l.on(x)), "$l"); assertEquals(DesignLook.NONE.on(x), DesignLook.NONE.on(l.on(x))); assertEquals(l.on(x), Designs.sane(l.on(x)).copy(fontSize = x.fontSize)) } }
    }

    /** El archivo exportado y la pantalla usan lo mismo, también con el contorno de un texto medido aparte. */
    @Test fun exportaIgual() {
        medidor(); val foto = FotoFicticia.archivo(80, 60); val p0 = DesignProjects.create("X", 1000, 1000).getOrThrow(); val f = DesignProjects.addImage(p0.id, foto).getOrThrow()
        val t = DesignDraw.fitted(DesignLook.OUTLINE.on(DesignItem(2, DesignKind.TEXT, 500f, 200f, 900f, 100f, text = "Fiesta", fontSize = 150f, opacity = 0.7f)), m)
        val p = p0.copy(history = p0.history.push(p0.page.copy(items = listOf(DesignLook.STICKER.on(caja), t, DesignLook.FLOAT.on(Designs.image(p0.page, f.file, 80, 60)).copy(id = 3, x = 750f, y = 800f, w = 320f, h = 240f), DesignLook.GLOW.on(caja.copy(id = 4, x = 200f, y = 800f, w = 200f, h = 200f, shape = DesignShape.HEART)))))); DesignProjects.save(p)
        val r = runBlocking { DesignExport.render(p, DesignExportRequest(), p.pages.associate { it.pid to DesignExport.texts(it, letras) }) }; assertNull(r.error); val out = ImageIO.read(File(assertNotNull(r.path)))
        val ver = DesignDraw.bitmap(p.page.copy(items = p.page.items.filter { it.kind != DesignKind.IMAGE }), 1000, 1000, true, { null }, m).toPixelMap(); var mal = 0
        for (x in 0 until 1000 step 5) for (y in 0 until 560 step 5) { val c = androidx.compose.ui.graphics.Color(out.getRGB(x, y)); if (abs(c.red - ver[x, y].red) + abs(c.green - ver[x, y].green) + abs(c.blue - ver[x, y].blue) > 0.06f) mal++ }; assertTrue(mal < 10, "$mal")
        assertTrue(java.awt.Color(out.getRGB(750, 940)).red < 250, "la sombra de la foto")
    }

    @Test fun elPanelLosPoneYSeDeshacen() {
        val p = DesignProjects.create("Prueba", 1000, 1000, 1000).getOrThrow().let { p -> p.copy(history = p.history.push(p.page.copy(items = listOf(caja)))).also { DesignProjects.save(it).getOrThrow() } }; val store = Store()
        rule.setContent { Box(Modifier.requiredSize(390.dp, 740.dp)) { EnHiloInterfaz { AllThisIosApp(store, Screen.Design(p.id)) } } }; rule.waitForIdle()
        fun toca(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }; fun panel(t: String) { rule.onNodeWithTag(t).performScrollTo().performClick(); rule.waitForIdle() }; fun pon(t: String, v: Float) { rule.onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; rule.waitForIdle() }
        fun yo() = DesignProjects.load(p.id).project!!.page.items.single()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("diseno-lienzo").fetchSemanticsNodes().isNotEmpty() }; toca("editor-grupo-capas"); toca("diseno-capa-1"); toca("editor-grupo-objeto"); panel("diseno-h-effects")
        panel("diseno-efecto-soft"); assertEquals(DesignShadow(), yo().shadow); pon("diseno-sombra-distancia", 0.3f); assertEquals(0.3f, yo().shadow!!.distance, 0.011f); panel("diseno-sombra"); assertNull(yo().shadow)
        panel("diseno-parte-edge"); pon("diseno-contorno", 0.1f); assertEquals(0.1f, yo().edge, 0.006f); rule.onNodeWithTag("diseno-contorno-color-nombre").performScrollTo(); panel("diseno-contorno-color-negro"); assertEquals(Designs.colors.first { it.first == "Negro" }.second, yo().edgeColor)
        rule.onNodeWithTag("diseno-elegido").performScrollTo(); panel("diseno-parte-soft"); pon("diseno-desenfoque", 0.05f); assertEquals(0.05f, yo().soft, 0.006f); rule.onNodeWithTag("diseno-elegido").performScrollTo(); panel("diseno-efecto-none"); assertEquals(DesignLook.NONE.on(yo()), yo()); assertEquals(0f, yo().edge); toca("diseno-deshacer"); assertEquals(0.05f, yo().soft, 0.006f)
    }
}
