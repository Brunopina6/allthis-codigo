package com.allthis.ios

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

/** Bloque de postales, invitaciones, carteles y logos: texto en curva, modelos de logo y «Crear un logo». */
class DisenoLogosTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var m: TextMeasurer; private lateinit var letras: FontFamily.Resolver
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-logos").toFile().path); runBlocking { assertTrue(ArtShelf.load()) } }
    private fun medidor() { rule.setContent { m = rememberTextMeasurer(); letras = LocalFontFamilyResolver.current }; rule.waitForIdle() }

    private fun texto(t: String, curva: Float, f: Float = 60f) = DesignItem(1, DesignKind.TEXT, 500f, 500f, 800f, 80f, text = t, fontSize = f, bend = curva, color = 0xFF000000)
    private fun hoja(vararg i: DesignItem) = DesignPage(1000, 1000, null, i.mapIndexed { n, x -> x.copy(id = n + 1) })
    /** Dónde hay tinta: x, y y opacidad. */
    private fun tinta(p: DesignPage): List<Triple<Int, Int, Float>> { val b = DesignDraw.bitmap(p, 1000, 1000, false, { null }, m).toPixelMap(); return (0 until 1000 step 2).flatMap { x -> (0 until 1000 step 2).mapNotNull { y -> b[x, y].alpha.takeIf { it > 0.02f }?.let { Triple(x, y, it) } } } }

    @Test fun lasCuentasDelArco() {
        val a = DesignArc.of(300f, (300 * PI / 2).toFloat(), 50f); assertEquals(30f, a.band, 0.01f); assertEquals(330f, a.cy, 0.01f)
        a.at(0f).let { (x, y, g) -> assertEquals(a.w / 2, x, 0.01f); assertEquals(30f, y, 0.01f); assertEquals(0f, g) }; a.at((300 * PI / 4).toFloat()).let { (x, y, g) -> assertEquals(45f, g, 0.01f); assertEquals(a.w / 2 + 212.1f, x, 0.1f); assertEquals(330 - 212.1f, y, 0.1f) }
        val s = DesignArc.of(-300f, (300 * PI / 2).toFloat(), 50f); assertEquals(a.w, s.w); assertEquals(a.h, s.h, 0.01f); s.at((300 * PI / 4).toFloat()).let { (_, y, g) -> assertEquals(-45f, g, 0.01f); assertTrue(y < s.at(0f).second) }
        // Un texto que no cabe en su círculo lo agranda; nunca se junta el final con el principio.
        DesignArc.of(50f, 2000f, 40f).let { assertEquals(340.0, it.half * 2 * 180 / PI, 0.1); assertEquals(2 * (it.radius + it.band), it.w, 0.01f) }
        for (v in listOf(-1f, -0.4f, 0.03f, 0.5f, 1f)) assertEquals(v, DesignArc.amount(DesignArc.bend(v, 700f, 40f), 700f, 40f), 0.001f); assertEquals(0f, DesignArc.bend(0f, 700f, 40f)); assertEquals(0f, DesignArc.amount(0f, 700f, 40f))
        // En un texto corto el mando también llega hasta su tope sin tramos muertos.
        assertTrue(DesignArc.of(DesignArc.bend(0.9f, 100f, 60f), 100f, 60f).radius > DesignArc.of(DesignArc.bend(1f, 100f, 60f), 100f, 60f).radius)
    }

    @Test fun lasLetrasSiguenElCirculoYElCentroQuedaLibre() {
        medidor()
        for (curva in listOf(300f, -300f)) { val i = DesignDraw.fitted(texto("ABCDEFGHIJKLMNO", curva), m); val a = assertNotNull(DesignArc.of(i)); assertEquals(300f, a.radius, 1f)
            val cx = 500.0; val cy = i.y - i.h / 2.0 + a.cy; val l = tinta(hoja(i)); assertTrue(l.size > 500)
            assertTrue(l.all { (x, y, _) -> abs(hypot(x - cx, y - cy) - 300) <= 60 * 0.6 + 2 }, "toda la tinta, en la banda"); assertTrue(l.all { (x, y, _) -> abs(x - i.x) <= i.w / 2 + 3 && abs(y - i.y) <= i.h / 2 + 3 }, "y dentro de su caja")
            assertTrue(l.any { it.first < 300 } && l.any { it.first > 700 }); val borde = l.filter { abs(it.first - 500) < 40 }.map { it.second }.average(); val lado = l.filter { it.first < 300 }.map { it.second }.average(); assertTrue(if (curva > 0) borde < lado else borde > lado)
            // Se toca por las letras, no por el hueco de en medio.
            val p = hoja(i); assertNull(p.at(500f, cy.toFloat())); assertNotNull(p.at(500f, (cy - if (curva > 0) 300 else -300).toFloat())) }
        // Casi recto, ocupa lo mismo que recto.
        val r = tinta(hoja(DesignDraw.fitted(texto("Hola Ñandú", 0f), m))).size; val c = tinta(hoja(DesignDraw.fitted(texto("Hola Ñandú", 50_000f), m))).size; assertTrue(abs(r - c) < r * 0.05f, "$r $c")
    }

    @Test fun laOpacidadElDegradadoYLosEmojis() {
        medidor(); val f = DesignFont.SCRIPT
        val medio = tinta(hoja(DesignDraw.fitted(texto("Caligrafía unida", 260f, 90f).copy(opacity = 0.5f, font = f), m))); assertTrue(medio.maxOf { it.third } < 0.52f, "ninguna junta más oscura")
        val i = DesignDraw.fitted(texto("AAAA 🎈 AAAA", 260f, 90f).copy(color = 0xFF0000FF, color2 = 0xFF0000FF), m); val b = DesignDraw.bitmap(hoja(i), 1000, 1000, false, { null }, m).toPixelMap()
        val colores = (0 until 1000 step 3).flatMap { x -> (0 until 1000 step 3).map { y -> b[x, y] } }.filter { it.alpha > 0.9f }; assertTrue(colores.any { it.blue > 0.9f && it.red < 0.1f }); assertTrue(colores.any { it.red > 0.4f }, "el emoji conserva sus colores")
    }

    @Test fun alCambiarElTextoLaLineaNoSeMueve() {
        medidor(); fun linea(i: DesignItem) = DesignArc.of(i)!!.let { a -> i.y - i.h / 2 + a.at(0f).second }
        for (curva in listOf(200f, -200f)) { val corto = DesignDraw.fitted(texto("Hola", curva).copy(room = 600f, roomFont = 60f), m); val largo = DesignDraw.fitted(corto.copy(text = "Hola a todas las personas del barrio y alrededores"), m)
            assertTrue(largo.fontSize < 40f); assertTrue(DesignDraw.length(largo, m) <= 601f); assertEquals(linea(corto), linea(largo), 0.5f); assertEquals(corto.x, largo.x, 0.01f); assertEquals(200f, DesignArc.of(largo)!!.radius, 1f)
            assertEquals(60f, DesignDraw.fitted(largo.copy(text = "Hola"), m).fontSize); assertEquals(largo, DesignDraw.fitted(largo, m), "medirlo otra vez no lo mueve") }
        val i = DesignDraw.fitted(texto("Dos\nlíneas", 300f), m); assertEquals(1, DesignDraw.layout(i, m).lineCount)
        // Vacío no falla.
        DesignDraw.fitted(texto("", 300f), m).let { assertTrue(tinta(hoja(it)).isEmpty()) }; DesignDraw.fitted(texto("   ", 300f), m).let { assertTrue(tinta(hoja(it)).isEmpty()) }
    }

    /** Dónde está la mitad de la línea de las letras en el lienzo. */
    private fun medio(i: DesignItem): Pair<Double, Double> { val l = tinta(hoja(i)); return (l.minOf { it.first } + l.maxOf { it.first }) / 2.0 to l.filter { abs(it.first - 500) < 60 }.map { it.second }.average() }
    @Test fun rectoVuelveDondeEstaba() {
        medidor(); val i = DesignDraw.fitted(texto("AAAAAAAAAAAAA", 0f), m); var x = i; val a = medio(i)
        repeat(3) { for (v in listOf(0.5f, -0.7f, 0f)) { x = DesignDraw.fitted(Designs.sane(DesignDraw.bowed(x, v, 1000, m)), m); if (v != 0f) { val b = medio(x); assertEquals(a.first, b.first, 4.0, "$v"); assertEquals(a.second, b.second, 8.0, "$v") } } }
        assertEquals(i.y, x.y, 0.5f); assertEquals(i.x, x.x, 1.5f); assertEquals(i.h, x.h)
        // Girado también, y uno pegado a la izquierda se curva sobre sus letras, no sobre su caja.
        val g = i.copy(rotation = 90f); DesignDraw.bowed(DesignDraw.bowed(g, 0.5f, 1000, m), 0f, 1000, m).let { assertEquals(g.x, it.x, 1.5f); assertEquals(g.y, it.y, 1.5f) }
        val l = i.copy(text = "AAA", align = DesignAlign.LEFT, w = 900f); assertTrue(DesignDraw.bowed(l, 0.4f, 1000, m).x < 200f)
        // Un párrafo no vuelve en una línea que se salga.
        val p = DesignDraw.fitted(texto("Un párrafo bastante largo que ocupaba varias líneas en su sitio", 0f), m); DesignDraw.bowed(DesignDraw.bowed(p, 0.5f, 1000, m), 0f, 1000, m).let { assertTrue(it.w <= 801f && DesignDraw.layout(it, m).lineCount > 1) }
        Designs.sane(DesignDraw.bowed(p, 0.5f, 1000, m).copy(room = 900f, roomFont = 60f, text = "a ".repeat(90))).let { assertEquals(0f, it.bend); assertEquals(0f, it.room) }
    }

    /** Con 120 letras, contorno y sombra: lo que cuesta un fotograma en el PC. Orienta; en el iPhone hay que medirlo. */
    @Test fun loQueCuestaDibujarla() {
        medidor(); val i = DesignDraw.fitted(texto("abcdefghi ".repeat(12), 300f, 14f).copy(edge = 0.05f, shadow = DesignShadow()), m); val p = hoja(i); repeat(5) { DesignDraw.bitmap(p, 1000, 1000, false, { null }, m) }
        val t = System.nanoTime(); repeat(10) { DesignDraw.bitmap(p, 1000, 1000, false, { null }, m) }; val ms = (System.nanoTime() - t) / 1e7; println("DATO curva de 120 letras con contorno y sombra: $ms ms"); assertTrue(ms < 400, "$ms ms")
    }

    @Test fun cambiaDeTamanoSinPerderLaForma() {
        medidor(); val i = DesignDraw.fitted(texto("Curva con forma", 250f), m); fun vuelta(x: DesignItem) = DesignArc.of(DesignDraw.fitted(x, m))!!.half
        val v = vuelta(i); assertEquals(v, vuelta(Designs.scaled(i, 1.7f)), 0.01f)
        val p = hoja(i, DesignItem(2, DesignKind.SHAPE, 500f, i.y - i.h / 2 + 300f, 200f, 200f)); for (fit in DesignFit.entries) for ((w, h) in listOf(2000 to 1000, 600 to 1500)) { val q = DesignDraw.adapted(p, w, h, fit, m).item(1)!!; assertEquals(v, vuelta(q), 0.02f, "$fit $w"); assertTrue(q.x - q.w / 2 >= -1 && q.x + q.w / 2 <= w + 1) }
        assertEquals(v, vuelta(p.posed(setOf(1), VideoKey(0, size = 1.5f)).item(1)!!), 0.01f)
        assertEquals(0f, Designs.sane(i.copy(text = "a".repeat(DesignArc.LONGEST + 1))).bend); assertEquals(0f, Designs.sane(i.copy(bend = Float.NaN)).bend); assertEquals(0f, Designs.sane(DesignItem(1, DesignKind.SHAPE, 0f, 0f, 9f, 9f, bend = 40f)).bend); assertEquals(-1f, Designs.sane(i.copy(bend = -0.2f)).bend)
    }

    @Test fun exportaIgualQueSeVe() {
        medidor(); val todo = hoja(DesignDraw.fitted(texto("Contorno y sombra", 300f, 80f).copy(y = 200f, edge = 0.06f, edgeColor = 0xFFFF0000, shadow = DesignShadow(), opacity = 0.8f), m), DesignDraw.fitted(texto("Degradado 🎈", -300f, 80f).copy(y = 750f, color = 0xFF00AA00, color2 = 0xFF0000FF, rotation = 12f), m)).copy(background = 0xFFFFFFFF)
        val p0 = DesignProjects.create("Curva", 1000, 1000).getOrThrow(); val p = p0.copy(history = p0.history.push(todo)); DesignProjects.save(p).getOrThrow(); val q = DesignProjects.load(p.id).project!!; assertEquals(todo, q.page); assertEquals(p0.page, q.copy(history = q.history.undo()).page)
        assertTrue(Regex("\"version\"\\s*:\\s*7").containsMatchIn(File(DesignProjects.dir(p.id), DesignProjects.FILE).readText()))
        val r = runBlocking { DesignExport.render(q, DesignExportRequest(), q.pages.associate { it.pid to DesignExport.texts(it, letras) }) }; assertNull(r.error); val out = ImageIO.read(File(assertNotNull(r.path))); val ver = DesignDraw.bitmap(q.page, 1000, 1000, true, { null }, m).toPixelMap()
        var mal = 0; var tinta = 0; for (x in 0 until 1000 step 4) for (y in 0 until 1000 step 4) { val c = androidx.compose.ui.graphics.Color(out.getRGB(x, y)); val s = ver[x, y]; if (s.red + s.green + s.blue < 2.7f) tinta++; if (abs(c.red - s.red) + abs(c.green - s.green) + abs(c.blue - s.blue) > 0.06f) mal++ }; assertTrue(mal < 10 && tinta > 800, "$mal de $tinta")
    }

    @Test fun soloSubeDeVersionSiLoUsa() {
        val recto = texto("Hola", 0f); val curvo = texto("Hola", 200f); val f = PhotoProjects.create(FotoFicticia.archivo(300, 200), "Ficticia", 1_000).getOrThrow()
        assertEquals(3, f.copy(history = f.history.push(PhotoEdit(layers = hoja(recto)))).needs); assertEquals(5, f.copy(history = f.history.push(PhotoEdit(layers = hoja(curvo))).push(PhotoEdit())).needs, "también si se ha deshecho")
    }

    @Test fun rellenarUnLogo() {
        assertEquals("PA", DesignLogos.initials("Pan de la Abuela")); assertEquals("P", DesignLogos.initials("panadería")); assertEquals("LC", DesignLogos.initials("La Casa")); assertEquals("", DesignLogos.initials("🎈"))
        val t = DesignTemplates.get("logo-sello")!!; val p = DesignLogos.fill(t.page(), " Café Ñu ", "", ArtShelf.find("i-heart"), true)
        assertNull(p.background); assertEquals(listOf("CAFÉ ÑU"), p.items.filter { it.kind == DesignKind.TEXT }.map { it.text }); assertEquals("i-heart", p.items.single { it.art != null }.art)
        assertEquals(t.page(), DesignLogos.fill(t.page(), "", "Tu lema", null, false), "sin nada escrito se ve la muestra")
        assertEquals("🎈", DesignLogos.fill(DesignTemplates.get("logo-inicial")!!.page(), "🎈", "", null, false).items.first { it.kind == DesignKind.TEXT }.text)
        for (x in logoTemplates) { val l = x.page().items.filter { it.kind == DesignKind.TEXT }; val lleno = DesignLogos.fill(x.page(), "Zapatos Quique", "Hechos a mano", null, false).items.filter { it.kind == DesignKind.TEXT }; assertTrue(l.zip(lleno).all { (a, b) -> a.text != b.text }, "${x.id}: queda texto de muestra") }
        // Sin fondo se leen también sobre blanco los que iban sobre oscuro.
        for (c in Designs.palettes) for (x in logoTemplates) { val q = DesignLogos.fill(x.page(c.first), "Ficticio", "Lema propio", null, true); q.items.filter { it.kind == DesignKind.TEXT && it.bend == 0f && q.items.none { s -> s.kind == DesignKind.SHAPE && s.covers(it.x, it.y) } }.forEach { assertTrue(DesignTones.contrast(it.color, 0xFFFFFFFF) >= 3, "${x.id} ${c.first} ${it.text}") } }
        assertTrue(DesignLogos.icons.all { ArtShelf.find(it) != null })
    }

    @Test fun laCurvaConSuMando() {
        val p = DesignProjects.create("Prueba", 1000, 1000).getOrThrow().let { p -> p.copy(history = p.history.push(p.page.copy(items = listOf(texto("Panadería", 0f))))).also { DesignProjects.save(it).getOrThrow() } }; abre(Screen.Design(p.id)); fun yo() = DesignProjects.load(p.id).project!!.page.items.single()
        espera("diseno-lienzo"); toca("editor-grupo-capas"); toca("diseno-capa-1"); toca("editor-grupo-objeto"); fun pon(v: Float) { rule.onNodeWithTag("diseno-curva").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; rule.waitForIdle() }
        pon(0.5f); val i = yo(); assertTrue(i.bend > 0 && i.h > 90f); assertTrue(DesignArc.of(i)!!.half * 2 * 180 / PI in 120.0..180.0); assertTrue(rule.onAllNodesWithTag("diseno-alinear-left").fetchSemanticsNodes().isEmpty(), "en curva no hay lado que elegir")
        pon(-0.5f); assertTrue(yo().bend < 0); toca("diseno-deshacer"); assertEquals(i, yo()); pon(0f); yo().let { assertEquals(0f, it.bend); assertTrue(it.h < 100f, "vuelve a una línea") }
    }

    @Test fun crearUnLogoDePrincipioAFin() {
        abre(Screen.DesignLogo); espera("logo-nombre"); rule.onNodeWithTag("logo-nombre").performTextReplacement("Pan Ficticio"); rule.onNodeWithTag("logo-lema").performTextReplacement("Hecho hoy"); espera("logo-icono-i-bread"); rule.onNodeWithTag("logo-icono-i-bread").performScrollTo().performClick(); rule.onNodeWithTag("logo-sin-fondo").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithTag("logo-lista").performScrollToNode(hasTestTag("logo-modelo-logo-arco")); toca("logo-modelo-logo-arco"); espera("diseno-lienzo")
        val p = DesignProjects.list().single().project!!; assertEquals("Logo de Pan Ficticio", p.name); assertNull(p.page.background); assertEquals(setOf("Pan Ficticio", "Hecho hoy"), p.page.items.filter { it.kind == DesignKind.TEXT }.map { it.text }.toSet()); assertTrue(p.page.items.any { it.art == "i-bread" }); assertTrue(p.page.items.any { it.bent })
        toca("editor-grupo-exportar"); rule.onNodeWithTag("diseno-guardar-logo").performScrollTo().performClick(); rule.waitUntil(20_000) { DesignKit.load().getOrNull()?.logos?.size == 1 }
        val l = DesignKit.load().getOrThrow().logos.single(); assertEquals(2000 to 2000, l.width to l.height); rule.waitForIdle(); assertTrue(rule.onNodeWithTag("diseno-guardar-logo").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled), "no se guarda dos veces igual"); ImageIO.read(File(DesignProjects.path(DesignKit.ID, l.file))).let { b -> assertEquals(0, b.getRGB(5, 5) ushr 24, "sin fondo"); assertTrue((0 until 2000 step 10).any { x -> (0 until 2000 step 10).any { y -> b.getRGB(x, y) ushr 24 > 200 } }) }
    }

    @Test fun capturas() {
        if (System.getenv("SIN_CAPTURAS") != null) return
        medidor(); val dir = File("build/capturas-logos").apply { mkdirs() }
        for (t in logoTemplates + eventTemplates) for ((k, c) in listOf(t.palette, if (t.palette == "Noche") "Bosque" else "Noche").withIndex()) guarda(dir, "${t.id}_$k", DesignDraw.fitted(t.page(c), m))
        for (t in logoTemplates) { guarda(dir, "propio_${t.id}", DesignDraw.fitted(DesignLogos.fill(t.page(), "Pan Ficticio", "Hecho cada día", ArtShelf.find("i-bread"), false), m)); guarda(dir, "largo_${t.id}", DesignDraw.fitted(DesignLogos.fill(t.page(), "Asociación de Vecinos del Barrio Ficticio", "Un lema bastante largo para probar bien", null, false), m)) }
    }
    private fun guarda(dir: File, n: String, p: DesignPage) { val e = 460f / maxOf(p.width, p.height); val b = DesignDraw.bitmap(p, (p.width * e).toInt(), (p.height * e).toInt(), false, { null }, m); File(dir, "$n.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(b.asSkiaBitmap()).encodeToData()!!.bytes) }

    @Test fun pantallaA320() = pantalla(320, 1f)
    @Test fun pantallaA320ConLetraGrande() = pantalla(320, 2f)
    @Test fun pantallaA430() = pantalla(430, 1f)
    @Test fun pantallaA430ConLetraGrande() = pantalla(430, 2f)
    private fun pantalla(ancho: Int, letra: Float) {
        abre(Screen.DesignLogo, ancho, letra); espera("logo-nombre"); foto("crear_${ancho}_$letra"); for (t in logoTemplates) rule.onNodeWithTag("logo-lista").performScrollToNode(hasTestTag("logo-modelo-${t.id}")); foto("crear_fin_${ancho}_$letra")
        toca("logo-modelo-logo-mosaico"); espera("diseno-lienzo"); val id = DesignProjects.list().single().project!!.page.items.first { it.kind == DesignKind.TEXT }.id; toca("editor-grupo-capas"); rule.onNodeWithTag("diseno-capa-$id").performScrollTo().performClick(); toca("editor-grupo-objeto")
        rule.onNodeWithTag("diseno-curva").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(0.4f) }; rule.waitForIdle(); rule.onNodeWithTag("diseno-curva").performScrollTo(); foto("curva_${ancho}_$letra")
    }

    private fun foto(n: String) { if (System.getenv("SIN_CAPTURAS") != null) return; val dir = File("build/capturas-logos").apply { mkdirs() }; File(dir, "pantalla_$n.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(rule.onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes) }
    private fun abre(s: Screen, ancho: Int = 390, letra: Float = 1f) { val store = Store(); rule.setContent { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, letra)) { Box(Modifier.requiredSize(ancho.dp, 740.dp)) { EnHiloInterfaz { AllThisIosApp(store, s) } } } }; rule.waitForIdle() }
    private fun espera(t: String) = rule.waitUntil(15_000) { rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty() }
    private fun toca(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }
}
