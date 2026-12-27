package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.ArtKind
import com.allthis.ios.data.ArtPath
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignKitData
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignStyle
import com.allthis.ios.data.Designs
import com.allthis.ios.data.Device
import com.allthis.ios.data.Licenses
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import com.allthis.ios.data.usedColors
import com.allthis.ios.ui.DesignDraw
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Catálogo creativo, entrega 1: formas nuevas, pegatinas, iconos e ilustraciones. */
class DisenoDibujosTest {
    @get:Rule val rule = createComposeRule()
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-dibujos").toFile().path)
        PhotoEngine.failWith = null; AppDisk.fakeSpace = null; MediaSave.saved.clear(); MediaSave.refuse = null; MediaSave.room = null; ArtShelf.broken = false; ArtShelf.forget()
    }
    @After fun despues() { ArtShelf.broken = false; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

    private fun carga() = runBlocking { assertTrue(ArtShelf.load()) }
    private fun pinta(vararg i: DesignItem, lado: Int = 200, fondo: Long? = 0xFFFFFFFF): ImageBitmap = ImageBitmap(lado, lado).also { b ->
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b), Size(lado.toFloat(), lado.toFloat())) { with(DesignDraw) { page(DesignPage(1000, 1000, fondo, i.toList()), { null }, null, false) { error("sin texto") } } }
    }

    // ---- Catálogo

    @Test fun todoElCatalogoSeLee() {
        carga(); val l = ArtShelf.all!!
        assertEquals(l.size, l.map { it.id }.toSet().size, "identificadores repetidos")
        ArtKind.entries.forEach { k -> val de = l.filter { it.kind == k }; println("${k.label}: ${de.size}"); assertTrue(de.size >= 30, k.label); assertEquals(de.size, de.map { it.name }.toSet().size, "nombres repetidos en ${k.label}: ${de.groupBy { it.name }.filter { it.value.size > 1 }.keys}") }
        l.forEach { a ->
            assertTrue(ArtShelf.valid(a.id), a.id); assertTrue(a.name.isNotBlank() && a.group.isNotBlank(), a.id); assertEquals(1500, maxOf(a.w, a.h), a.id); assertTrue(a.parts.isNotEmpty(), a.id)
            // Ningún punto se sale de su caja (con un margen para los tiradores de las curvas) y siempre se empieza moviendo.
            a.parts.forEach { p -> assertTrue(p.d.startsWith("m"), a.id); ArtPath.outlines(p.d).flatten().forEach { (x, y) -> assertTrue(x in -30f..a.w + 30f && y in -30f..a.h + 30f, "${a.id}: $x, $y de ${a.w} × ${a.h}") } }
            assertEquals(a.kind == ArtKind.ICON, a.parts.all { it.color == null }, a.id); if (a.kind == ArtKind.STICKER) assertTrue(a.parts.none { it.color == null }, a.id)
        }
    }

    /** Ningún dibujo sale vacío ni se come la casilla, y no hay dos iguales con distinto nombre. */
    @Test fun todosSeDibujanYSonDistintos() {
        carga(); val vistos = HashMap<Int, String>()
        ArtShelf.all!!.forEach { a -> val i = Designs.art(DesignPage(1000, 1000), a).let { val k = 960f / maxOf(it.w, it.h); it.copy(w = it.w * k, h = it.h * k) }
            val p = pinta(i, lado = 64, fondo = null).toPixelMap(); val llenos = p.buffer.count { it ushr 24 > 128 }; assertTrue(llenos in 60..4090, "${a.id}: $llenos puntos"); assertNull(vistos.put(p.buffer.contentHashCode(), a.id), "igual que ${a.id}") }
    }

    @Test fun seBuscaEnEspanolSinTildes() {
        carga()
        for ((k, q) in listOf(ArtKind.STICKER to "corazon", ArtKind.STICKER to "CUMPLEAÑOS", ArtKind.ICON to "telefono", ArtKind.ICON to "flecha", ArtKind.STICKER to "gato")) assertTrue(ArtShelf.search(k, q).isNotEmpty(), q)
        assertTrue(ArtShelf.search(ArtKind.ICON, "zzz").isEmpty()); assertTrue(ArtShelf.search(ArtKind.STICKER, "").size > ArtShelf.search(ArtKind.STICKER, "", "Amor").size)
    }

    @Test fun lasFuentesEstanEnLicencias() { listOf("Fluent Emoji", "Phosphor", "Open Doodles").forEach { n -> assertTrue(Licenses.libraries.any { n in it.name }, n) } }

    // ---- Objeto

    /** Lo que se pinta de cada forma y lo que se cuenta como dentro coinciden: de ahí sale el contraste de los textos. */
    @Test fun lasFormasSePintanDondeSeCuentan() {
        assertTrue(DesignShape.entries.size >= 38); assertEquals(DesignShape.entries.size, DesignShape.entries.map { it.label }.toSet().size)
        DesignShape.entries.forEach { s -> for (vuelta in listOf(false, true)) {
            val i = DesignItem(1, DesignKind.SHAPE, 500f, 500f, 800f, 600f, rotation = 20f, color = 0xFF000000, shape = s, mirror = vuelta); val m = pinta(i).toPixelMap(); var mal = 0; var dentro = 0
            for (x in 2 until 200 step 3) for (y in 2 until 200 step 3) { val r = m[x, y].red; val c = i.covers(x * 5f + 2.5f, y * 5f + 2.5f); if (c) dentro++; if (r < 0.1f && !c || r > 0.9f && c) mal++ }
            assertTrue(dentro > 150, "$s: $dentro"); assertTrue(mal <= 12, "$s, espejo $vuelta: $mal puntos no coinciden")
        } }
    }

    @Test fun espejoColorYOpacidad() {
        carga(); val flecha = ArtShelf.search(ArtKind.ICON, "flecha").first { a -> val m = pinta(Designs.art(DesignPage(1000, 1000), a).copy(w = 800f, h = 800f)).toPixelMap(); (0 until 200).any { x -> (0 until 200).any { y -> abs(m[x, y].red - m[199 - x, y].red) > 0.5f } } }
        val i = Designs.art(DesignPage(1000, 1000), flecha).copy(w = 800f, h = 800f, color = 0xFFFF0000); val a = pinta(i).toPixelMap(); val b = pinta(i.copy(mirror = true)).toPixelMap()
        var difs = 0; for (x in 0 until 200) for (y in 0 until 200) if (abs(a[x, y].green - b[199 - x, y].green) > 0.3f) difs++; assertTrue(difs < 60, "$difs")
        assertTrue(a.buffer.any { it == 0xFFFF0000.toInt() })
        // Los trozos se tapan: a media opacidad no se ve lo de debajo a través de otro trozo.
        val g = ArtShelf.all!!.first { it.kind == ArtKind.STICKER && it.parts.size > 6 }; val e = Designs.art(DesignPage(1000, 1000), g).copy(w = 900f, h = 900f)
        val lleno = pinta(e).toPixelMap(); val medio = pinta(e.copy(opacity = 0.5f)).toPixelMap()
        for (x in 0 until 200 step 5) for (y in 0 until 200 step 5) assertEquals((lleno[x, y].red + 1) / 2, medio[x, y].red, 0.02f, "$x, $y")
        // Una ilustración: detalles y líneas, cada uno con su color.
        val d = Designs.art(DesignPage(1000, 1000), ArtShelf.all!!.first { it.kind == ArtKind.DRAWING }).let { val k = 900 / maxOf(it.w, it.h); it.copy(w = it.w * k, h = it.h * k, color = 0xFF00FF00, ink = 0xFF0000FF) }
        val m = pinta(d).toPixelMap().buffer; assertTrue(m.any { it == 0xFF0000FF.toInt() }); assertTrue(m.any { it == 0xFF00FF00.toInt() }); assertFalse(m.any { it == 0xFF000000.toInt() })
    }

    @Test fun unaPegatinaConservaSusColores() {
        carga(); val g = Designs.art(DesignPage(1000, 1000), ArtShelf.all!!.first { it.kind == ArtKind.STICKER }); val p = DesignPage(1000, 1000, 0xFFFFFFFF, listOf(g.copy(id = 1)))
        assertEquals(listOf(0xFFFFFFFF), p.usedColors()); assertEquals(g.copy(id = 1), DesignKitData(listOf(0xFF7A1FA2, 0xFFF7D9FF)).on(listOf(p)).single().items.single())
        val e = DesignStyle(1, "x", DesignKind.SHAPE, 0xFF112233, opacity = 0.4f); assertEquals(g.copy(opacity = 0.4f), e.on(g)); assertFalse(g.covers(500f, 500f))
    }

    @Test fun seGuardaYLoRaroNoRompeNada() {
        carga(); val a = ArtShelf.all!!.first { it.kind == ArtKind.DRAWING }; val p = DesignProjects.create("X", 1000, 1000).getOrThrow(); val i = Designs.art(p.page, a).copy(mirror = true, ink = 0xFF123456)
        DesignProjects.save(p.copy(history = p.history.push(p.page.plus(i)))).getOrThrow(); assertEquals(i.copy(id = 1), DesignProjects.load(p.id).project!!.page.items.single())
        assertEquals("p-de-otra-version", Designs.sane(i.copy(art = "p-de-otra-version")).art, "un diseño de otra versión no se da por dañado"); listOf("", "../../x", "z-a", "p-", "p-A b").forEach { assertNull(Designs.sane(i.copy(art = it)).art, it) }
        assertNull(Designs.sane(i.copy(kind = DesignKind.TEXT, text = "a", fontSize = 20f)).art)
    }

    // ---- Pantalla

    private var letra by mutableStateOf(1f); private var medida by mutableStateOf(DpSize(390.dp, 740.dp))
    private fun abre(p: DesignProject) {
        val store = Store(); rule.setContent { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, letra)) { Box(Modifier.requiredSize(medida)) { EnHiloInterfaz { AllThisIosApp(store, Screen.Design(p.id)) } } } }
        rule.waitForIdle(); espera("diseno-lienzo")
    }
    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun espera(tag: String) = try { rule.waitUntil(15_000) { hay(tag) } } catch (e: Throwable) { throw AssertionError("No aparece $tag", e) }
    private fun toca(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun tocaPanel(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun elige(tag: String) { espera("elementos-lista"); rule.onNodeWithTag("elementos-lista").performScrollToNode(hasTestTag(tag)); toca(tag) }
    private fun con(vararg i: DesignItem): DesignProject { val p = DesignProjects.create("Prueba", 1000, 1000, 1000).getOrThrow(); return p.copy(history = p.history.push(i.fold(p.page) { a, b -> a.plus(b) })).also { DesignProjects.save(it).getOrThrow() } }
    private fun objetos(p: DesignProject) = DesignProjects.load(p.id).project!!.page.items

    @Test fun anadirCambiarVolverDeshacerYExportar() {
        val p = con(); abre(p); tocaPanel("diseno-elementos-pegatinas"); espera("elementos-lista")
        rule.onNodeWithTag("elementos-buscar").performTextReplacement("gato"); rule.waitForIdle()
        val gato = ArtShelf.search(ArtKind.STICKER, "gato").first(); elige("elemento-${gato.id}"); espera("diseno-lienzo")
        objetos(p).single().let { assertEquals(gato.id, it.art); assertEquals(gato.w.toFloat() / gato.h, it.w / it.h, 0.01f); assertEquals(500f, it.x) }
        rule.onNodeWithTag("diseno-elegido").assertTextContains(gato.name); assertFalse(hay("diseno-h-color"), "una pegatina lleva sus colores"); tocaPanel("diseno-espejo"); assertTrue(objetos(p).single().mirror)
        tocaPanel("diseno-cambiar-dibujo"); espera("elementos-lista"); toca("elementos-iconos"); val casa = ArtShelf.search(ArtKind.ICON, "casa").first(); rule.onNodeWithTag("elementos-buscar").performTextReplacement("casa"); elige("elemento-${casa.id}"); espera("diseno-lienzo")
        objetos(p).single().let { assertEquals(casa.id, it.art); assertTrue(it.mirror) }; assertTrue(hay("diseno-h-color"))
        toca("diseno-deshacer"); assertEquals(gato.id, objetos(p).single().art); toca("diseno-rehacer"); assertEquals(casa.id, objetos(p).single().art)
        toca("editor-grupo-exportar"); tocaPanel("diseno-a-fotos"); espera("editor-exportada")
        val sale = ImageIO.read(ByteArrayInputStream(MediaSave.saved.single().first)); val m = pinta(objetos(p).single(), lado = 1000).toPixelMap()
        var mal = 0; for (x in 0 until 1000 step 7) for (y in 0 until 1000 step 7) { val c = Color(sale.getRGB(x, y)); if (abs(c.red - m[x, y].red) + abs(c.green - m[x, y].green) + abs(c.blue - m[x, y].blue) > 0.1f) mal++ }; assertTrue(mal < 20, "$mal puntos distintos")
    }

    @Test fun buscarEnOtraColeccionGruposYFormas() {
        val p = con(); abre(p); tocaPanel("diseno-elementos-formas"); espera("elementos-lista"); rule.onNodeWithTag("elementos-buscar").performTextReplacement("gato"); espera("elementos-vacio"); toca("elementos-ir-pegatinas"); espera("elementos-lista")
        rule.onNodeWithTag("elementos-buscar").performTextReplacement(""); tocaPanel("elementos-grupo-amor"); val amor = ArtShelf.search(ArtKind.STICKER, "", "Amor"); assertTrue(hay("elemento-${amor.first().id}"))
        toca("elementos-formas"); elige("elemento-heart"); espera("diseno-lienzo"); assertEquals(DesignShape.HEART, objetos(p).single().shape); assertNull(objetos(p).single().art)
        tocaPanel("diseno-cambiar-cloud"); assertEquals(DesignShape.CLOUD, objetos(p).single().shape)
    }

    @Test fun siElCatalogoNoSeAbreSeDiceYNoSeExporta() {
        val p = con(DesignItem(0, DesignKind.SHAPE, 500f, 500f, 400f, 400f, art = "p-no-existe")); ArtShelf.broken = true; abre(p); espera("diseno-falta-dibujo")
        toca("editor-grupo-exportar"); tocaPanel("diseno-a-fotos"); espera("editor-exportar-fallo"); assertTrue(MediaSave.saved.isEmpty())
        toca("editor-grupo-anadir"); tocaPanel("diseno-elementos-iconos"); espera("elementos-problema"); ArtShelf.broken = false; toca("elementos-reintentar"); espera("elementos-lista"); toca("elementos-ilustraciones"); assertTrue(hay("elementos-lista"))
        val d = ArtShelf.search(ArtKind.DRAWING, "").first(); elige("elemento-${d.id}"); espera("diseno-lienzo"); rule.onNodeWithTag("diseno-falta-dibujo").assertTextContains("no está en esta versión", substring = true)
        toca("editor-grupo-exportar"); tocaPanel("diseno-a-fotos"); rule.waitForIdle(); espera("editor-exportar-fallo"); assertTrue(MediaSave.saved.isEmpty()); assertEquals("p-no-existe", objetos(p).first().art)
    }

    @Test fun lineasYDetallesDeUnaIlustracion() {
        carga(); val p = con(Designs.art(DesignPage(1000, 1000), ArtShelf.search(ArtKind.DRAWING, "").first())); abre(p); toca("editor-grupo-capas"); toca("diseno-capa-1"); toca("editor-grupo-objeto"); tocaPanel("diseno-h-color")
        tocaPanel("diseno-color-lineas"); val azul = Designs.colors.first { it.second != 0xFF000000 }; tocaPanel("diseno-linea-${azul.first.lowercase().replace(' ', '-')}"); assertEquals(azul.second, objetos(p).single().ink); assertEquals(0xFFEF6F6C, objetos(p).single().color)
    }

    @Test fun cabeEnPantallasPequenasConLetraGrande() {
        carga(); val p = con(); abre(p); val mal = mutableListOf<String>(); tocaPanel("diseno-elementos-pegatinas"); espera("elementos-lista")
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { medida = DpSize(w.dp, h.dp); letra = l; rule.waitForIdle()
            val s = rule.onNodeWithTag("elementos-lista").fetchSemanticsNode().size; if (s.height < 160 * rule.density.density) mal += "$w/$l: a la lista le quedan ${s.height}" }
        assertTrue(mal.isEmpty(), mal.joinToString())
    }
}
