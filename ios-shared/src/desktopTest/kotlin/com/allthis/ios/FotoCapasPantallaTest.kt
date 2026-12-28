package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.IosThemes
import com.allthis.ios.ui.photoThumb
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Textos, pegatinas y formas sobre una foto, desde la pantalla: poner, mover, cambiar, ordenar, deshacer y exportar igual que se ve. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class FotoCapasPantallaTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/foto-real" } ?: "build/capturas-foto-capas").apply { mkdirs() }
    private lateinit var p: PhotoProject

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-capasp").toFile().path); PhotoEngine.failWith = null; MediaSave.saved.clear(); MediaSave.refuse = null; AppDisk.fakeSpace = null; nueva()
    }
    @After fun luego() { PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }
    private fun nueva(w: Int = 800, alto: Int = 600, pinta: BufferedImage? = null) { val im = pinta ?: BufferedImage(w, alto, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = java.awt.Color(0x7090B0); g.fillRect(0, 0, w, alto); g.dispose() }
        val f = File(AppDisk.temp(), "capas-${System.nanoTime()}.png"); ImageIO.write(im, "png", f); p = PhotoProjects.create(f.path.replace('\\', '/'), "Lago", 1000).getOrThrow() }

    private val h get() = PhotoProjects.load(p.id).let { assertNull(it.problem); it.project!!.history }
    private val capas get() = h.current.layers?.items.orEmpty()

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }; espera("editor-vista"); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.escribe(t: String) { toca("editor-grupo-texto"); onNodeWithTag("diseno-escribir").performTextInput(t); toca("diseno-escribir-ok") }
    private fun SkikoComposeUiTest.forma(s: String) { toca("editor-anadir"); onNodeWithTag("editor-anadir-shapes").performClick(); espera("elemento-$s"); toca("elemento-$s"); espera("editor-vista") }
    private fun SkikoComposeUiTest.caja(t: String): Rect = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
    /** Dónde cae en la pantalla un punto de la página de capas. */
    private fun SkikoComposeUiTest.punto(x: Float, y: Float): Offset { val v = caja("editor-vista"); val l = h.current.layers!!; return Offset(v.left + x / l.width * v.width, v.top + y / l.height * v.height) }

    @Test fun ponerUnTextoCambiarloYDeshacer() = en {
        assertTrue(!hay("editor-capas-lienzo"), "sin capas no hay nada encima de la foto"); escribe("Verano en el lago")
        val t = capas.single(); assertEquals("Verano en el lago", t.text); assertEquals(0xFFFFFFFF, t.color); assertNotNull(t.shadow, "se tiene que leer sobre la foto"); assertEquals(2, h.states.size, "un paso")
        assertTrue(hay("editor-capa-${t.id}") && hay("diseno-h-font") && hay("editor-atras") && !hay("editor-grupo-filtros"), "se ven sus opciones")
        toca("diseno-h-size"); onNodeWithTag("editor-abierto-capa").assertTextEquals("Tamaño y giro"); pon("diseno-letra", 200f); assertEquals(200f, capas.single().fontSize); assertTrue(capas.single().h > t.h)
        toca("editor-listo"); toca("diseno-h-color"); toca("editor-listo"); toca("diseno-h-content"); toca("diseno-cambiar-texto"); onNodeWithTag("diseno-escribir").performTextReplacement("Otoño"); toca("diseno-escribir-ok"); assertEquals("Otoño", capas.single().text)
        toca("editor-deshacer"); assertEquals("Verano en el lago", capas.single().text); toca("editor-deshacer"); toca("editor-deshacer"); assertTrue(capas.isEmpty())
        assertTrue(!hay("editor-listo") && hay("editor-grupo-filtros"), "sin la capa, vuelven las herramientas de la foto"); toca("editor-rehacer"); assertEquals("Verano en el lago", capas.single().text); assertTrue(PhotoProjects.intact(p))
    }

    @Test fun cancelarElTextoNoCambiaNada() = en { toca("editor-grupo-texto"); onNodeWithTag("diseno-escribir-ok").assertIsNotEnabled(); onNodeWithTag("diseno-escribir").performTextInput("No"); onNodeWithText("Cancelar").performClick(); waitForIdle(); assertEquals(1, h.states.size) }

    @Test fun unaPegatinaSeMueveConElDedoYEsUnPaso() = en {
        toca("editor-grupo-pegatinas"); espera("elementos-buscar"); waitUntil(timeoutMillis = 15_000) { onAllNodes(SemanticsMatcher("dibujo") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("elemento-p") == true }).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(SemanticsMatcher("dibujo") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("elemento-p") == true })[2].performClick(); espera("editor-capas-lienzo"); waitForIdle()
        val a = capas.single(); assertNotNull(a.art); val pasos = h.states.size; val c = punto(a.x, a.y); val v = caja("editor-vista")
        onRoot().performTouchInput { down(c); repeat(6) { moveBy(Offset(10f, 5f)) }; up() }; waitForIdle()
        val b = capas.single(); val k = h.current.layers!!.width / v.width; assertEquals(pasos + 1, h.states.size); assertEquals(a.x + 60 * k, b.x, 12f); assertEquals(a.y + 30 * k, b.y, 12f); assertEquals(a.w, b.w)
        // Tocar fuera la suelta, y tocarla la vuelve a elegir.
        onRoot().performTouchInput { down(Offset(v.right - 12, v.top + 12)); up() }; waitForIdle(); assertTrue(!hay("editor-atras")); onRoot().performTouchInput { down(punto(b.x, b.y)); up() }; waitForIdle(); assertTrue(hay("editor-atras"))
        toca("diseno-duplicar"); assertEquals(2, capas.size); toca("diseno-quitar"); assertEquals(listOf(b), capas)
    }

    /** Desde el borde de la foto se arrastra la capa; no se sale del editor. */
    @Test fun arrastrarJuntoAlBordeNoEsVolver() = en { forma("rect"); val i = capas.single(); toca("diseno-h-place"); toca("diseno-pegar-0"); toca("editor-listo"); val v = caja("editor-vista"); val y = punto(0f, capas.single().y).y; val pasos = h.states.size
        onRoot().performTouchInput { down(Offset(v.left + 4, y)); repeat(10) { moveBy(Offset(15f, 0f)) }; up() }; waitForIdle(); Thread.sleep(400); assertTrue(hay("editor-vista"), "sigue en el editor"); assertEquals(pasos + 1, h.states.size); assertTrue(capas.single().x > i.w / 2 + 100) }

    @Test fun losTextosConDisenoVanEnConjunto() = en {
        toca("editor-anadir"); onNodeWithTag("editor-anadir-texts").performClick(); espera("textos-lista"); val x = DesignTexts.all.first { it.sample(DesignPage(1000, 1000), DesignTones(Designs.palettes.first().second)).items.size > 1 }
        onNodeWithTag("textos-lista").performScrollToNode(hasTestTag("texto-${x.id}")); onNodeWithTag("texto-${x.id}").performClick(); espera("editor-capas-lienzo"); waitForIdle()
        val n = capas.size; assertTrue(n > 1); assertEquals(2, h.states.size); assertTrue(capas.none { it.own != null || it.kind == DesignKind.IMAGE }); toca("editor-varios"); assertTrue(hay("diseno-elegidos")); toca("diseno-varios-duplicar"); assertEquals(2 * n, capas.size)
        toca("diseno-varios-quitar"); assertEquals(n, capas.size); assertTrue(!hay("editor-listo")); val uno = capas.first(); toca("editor-capa-${uno.id}"); assertTrue(hay("editor-varios"), "primero, el conjunto"); toca("editor-capa-${uno.id}"); assertTrue(hay("diseno-h-size"), "después, solo esa"); toca("diseno-grupo-entero"); assertTrue(hay("editor-varios"))
    }

    @Test fun ordenarFijarYLaFila() = en {
        forma("rect"); forma("ellipse"); val (a, b) = capas.map { it.id }; toca("editor-grupo-capas"); toca("diseno-subir-$a"); assertEquals(listOf(b, a), capas.map { it.id }); toca("editor-listo"); toca("editor-capa-$a"); toca("diseno-bloquear"); assertTrue(capas.first { it.id == a }.locked)
        onNodeWithTag("diseno-quitar").performScrollTo().assertIsNotEnabled(); assertTrue(!hay("diseno-h-size")); val antes = h; val c = punto(capas.last().x, capas.last().y); onRoot().performTouchInput { down(c); repeat(5) { moveBy(Offset(12f, 0f)) }; up() }; waitForIdle(); assertEquals(antes, h, "fijada no se mueve")
        toca("diseno-bloquear"); assertTrue(!capas.first { it.id == a }.locked); toca("editor-capa-foto"); assertTrue(hay("editor-grupo-filtros"))
    }

    /** Lo que se ve encima de la foto es lo que sale en el archivo, también recortada después. */
    @Test fun seExportaIgualQueSeVe() = en(px = 2f) {
        forma("rect"); toca("diseno-h-color"); toca("editor-listo"); toca("editor-capa-foto"); irAFoto("editar"); toca("editor-proporcion-1:1"); assertTrue(hay("editor-capas-dibujo") && !hay("editor-capas-lienzo"), "recortando, el dedo mueve la foto"); toca("editor-listo")
        waitForIdle(); waitUntil(timeoutMillis = 15_000) { caja("editor-vista").let { abs(it.width - it.height) < 3 } }; Thread.sleep(300); waitForIdle(); val v = caja("editor-vista"); val ve = onRoot().captureToImage().toPixelMap()
        irAFoto("exportar"); toca("editor-a-fotos"); espera("editor-exportada"); val im = ImageIO.read(MediaSave.saved.single().first.inputStream()); assertEquals(600, im.width); assertEquals(600, im.height)
        fun verde(c: Int) = abs(((c shr 16) and 255) - 0x3F) < 14 && abs(((c shr 8) and 255) - 0x6E) < 14
        var mal = 0; var verdes = 0
        for (i in 2 until 60) for (j in 2 until 60) { val s = verde(im.getRGB(i * 10, j * 10)); val q = ve[(v.left + (i * 10 + 0.5f) / 600 * v.width).toInt(), (v.top + (j * 10 + 0.5f) / 600 * v.height).toInt()]; val e = verde((q.red * 255).toInt() shl 16 or ((q.green * 255).toInt() shl 8)); if (s) verdes++; if (s != e) mal++ }
        assertTrue(verdes > 200, "$verdes"); assertTrue(mal <= verdes / 25, "$mal puntos distintos de $verdes")
    }

    @Test fun antesLasEscondeYElColorNoLasTine() = en { forma("rect")
        fun color() = caja("editor-vista").center.let { c -> onRoot().captureToImage().toPixelMap()[c.x.toInt(), c.y.toInt()] }
        toca("editor-capa-foto"); val v = color(); assertTrue(v.green > v.red); toca("editor-antes"); assertTrue(!hay("editor-capas-lienzo")); assertTrue(abs(color().red - 0x70 / 255f) < 0.05f); toca("editor-antes"); irAFoto("color"); pon("editor-color", 1.5f); Thread.sleep(400); waitForIdle(); assertTrue(hay("editor-capas-dibujo")); assertEquals(v, color(), "el ajuste es de la foto") }

    @Test fun laLupaTambienLasEnsena() = en { forma("rect"); toca("editor-capa-foto"); irAFoto("detalle"); toca("editor-lupa"); espera("editor-vista-lupa"); val c = caja("editor-vista-lupa").center; waitUntil(timeoutMillis = 15_000) { onRoot().captureToImage().toPixelMap()[c.x.toInt(), c.y.toInt()].let { it.green > it.red + 0.1f && it.green > it.blue } } }

    @Test fun laMiniaturaLasLleva() { en { forma("rect") }; var ok: Boolean? = null
        runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { setContent { EnHiloInterfaz { val fonts = LocalFontFamilyResolver.current; androidx.compose.runtime.LaunchedEffect(Unit) { val im = photoThumb(PhotoProjects.load(p.id).project!!, fonts)!!; val c = im.toPixelMap()[im.width / 2, im.height / 2]; ok = abs(c.red - 0x3F / 255f) < 0.05f && abs(c.green - 0x6E / 255f) < 0.05f } } }; waitUntil(timeoutMillis = 15_000) { ok != null } }
        assertEquals(true, ok) }

    @Test fun alLlegarAlTopeSeDice() { val una = Designs.shape(DesignPage(2048, 1536, background = null), DesignShape.RECT); var l = PhotoLayers.page(800, 600); repeat(PhotoLayers.LIMIT - 1) { l = l.plus(una) }; PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(layers = l)))).getOrThrow()
        en { forma("ellipse"); assertEquals(PhotoLayers.LIMIT, capas.size); onNodeWithTag("editor-anadir").assertIsNotEnabled(); onNodeWithTag("diseno-duplicar").performScrollTo().assertIsNotEnabled() } }

    /** Una letra propia o una foto suelta aún no van en el proyecto de la foto: no se guardan, para que siempre se pueda abrir. */
    @Test fun loQueNoCabeEnElProyectoNoSeGuarda() { val t = Designs.text(PhotoLayers.page(800, 600), "Hola"); val propia = DesignLetter("Mía", listOf(DesignFace("letra.ttf"))); val l = PhotoLayers.page(800, 600).plus(t.copy(own = propia)).plus(Designs.image(PhotoLayers.page(800, 600), "foto.jpg", 10, 10))
        PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(layers = l)))).getOrThrow(); assertEquals("Hola", capas.single().text); assertNull(capas.single().own) }

    @Test fun laMedidaDeArribaEsLaDelArchivo() = en { onNodeWithTag("editor-medida").assertTextContains("800 × 600"); toca("editor-medida"); onNodeWithTag("editor-calidad-medium").performClick(); waitForIdle(); irAFoto("editar"); toca("editor-proporcion-1:1"); onNodeWithTag("editor-medida").assertTextContains("600 × 600"); irAFoto("exportar"); onNodeWithTag("editor-medidas").performScrollTo().assertTextContains("600 × 600", substring = true) }

    @Test fun volverVaPasoAPaso() = en { forma("rect"); toca("diseno-h-opacity")
        fun atras() { onRoot().performTouchInput { down(Offset(4f, 760f)); repeat(8) { moveBy(Offset(25f, 0f)) }; up() }; waitForIdle(); Thread.sleep(450); waitForIdle() }
        atras(); assertTrue(!hay("editor-listo") && hay("editor-atras"), "cierra el panel"); atras(); assertTrue(!hay("editor-atras") && hay("editor-vista"), "suelta la capa"); atras(); assertTrue(!hay("editor-vista"), "sale") }

    /** 320 y 430 de ancho y tumbado, con letra hasta el 200 %: foto visible, nombres a la vista y «Añadir» siempre alcanzable. */
    @Test fun cabeConLetraGrande() { val mal = mutableListOf<String>()
        for ((w, alto) in listOf(320 to 568, 430 to 932, 667 to 375)) for (l in listOf(1f, 1.5f, 2f)) en(w, alto, l) { val aqui = "$w letra $l"; escribe("Verano en el lago con toda la familia"); forma("heart")
            fun mira(donde: String) { val v = caja("editor-vista"); if (v.width < 110 || v.height < 90) mal += "$aqui/$donde: foto de ${v.width}×${v.height}"; for (t in listOf("editor-volver", "editor-medida", "editor-grupo-exportar", "editor-antes", "editor-deshacer", "editor-rehacer")) { val c = caja(t); val s = onNodeWithTag(t).fetchSemanticsNode().size; if (c.right > w || c.width < s.width - 1 || c.height < s.height - 1 || c.width < 43 || c.height < 43) mal += "$aqui/$donde: $t en $c" } }
            mira("capa"); caja("editor-anadir").let { if (it.right > w || it.width < 80 || it.height < 43) mal += "$aqui: añadir en $it" }; if (caja("editor-capas-fila").width < 110) mal += "$aqui: capas en ${caja("editor-capas-fila")}"
            for (n in listOf("Antes", "Deshacer", "Rehacer")) if (onAllNodesWithText(n, useUnmergedTree = true).fetchSemanticsNodes().isEmpty() && onAllNodesWithContentDescription(n).fetchSemanticsNodes().isEmpty()) mal += "$aqui: falta $n"
            toca("diseno-h-size"); mira("tamaño"); caja("editor-panel").let { if (it.height < 90) mal += "$aqui: panel de ${it.height}" }; toca("editor-listo"); toca("editor-grupo-capas"); mira("orden"); toca("editor-listo"); toca("editor-capa-foto"); mira("foto") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    private fun paisaje(n: String): BufferedImage? = System.getenv("ALLTHIS_FOTOS_MUESTRA")?.let { File(it, "$n.png") }?.takeIf { it.exists() }?.let { val i = ImageIO.read(it); BufferedImage(i.width, i.height, BufferedImage.TYPE_INT_RGB).also { o -> val g = o.createGraphics(); g.drawImage(i, 0, 0, null); g.dispose() } }
    private fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(500); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    private fun SkikoComposeUiTest.pegatina(q: String) { toca("editor-anadir"); onNodeWithTag("editor-anadir-stickers").performClick(); espera("elementos-buscar"); onNodeWithTag("elementos-buscar").performTextInput(q); val m = SemanticsMatcher("dibujo") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("elemento-p") == true }; waitUntil(timeoutMillis = 15_000) { onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }; onAllNodes(m)[0].performClick(); espera("editor-vista"); waitForIdle() }

    /** Capturas de verdad con un paisaje calculado; solo si se piden. */
    @Test fun capturas() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null && System.getenv("ALLTHIS_FOTOS_MUESTRA") != null)
        nueva(pinta = paisaje("lago"))
        en(430, 932, px = 2f) { foto("foto_430"); escribe("Verano en el lago"); toca("diseno-h-place"); toca("diseno-pegar-3"); toca("editor-listo"); pegatina("sol"); toca("diseno-h-place"); toca("diseno-pegar-2"); toca("diseno-pegar-5"); toca("editor-listo") }
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, alto, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; foto("inicio_$n"); val t = capas.first().id; toca("editor-capa-$t"); foto("texto_$n")
            for (g in listOf("font", "color", "size", "effects")) { toca("diseno-h-$g"); foto("texto_${g}_$n"); toca("editor-listo") }; toca("editor-capa-foto"); for (g in listOf("editar", "filtros", "color", "luces", "marcos", "zonas", "detalle", "capas", "exportar")) { irAFoto(g); foto("${g}_$n") } }
        en(844, 390, px = 2f) { foto("tumbado"); toca("editor-capa-${capas.first().id}"); toca("diseno-h-size"); foto("tumbado_tamano") }
        for (t in IosThemes.all) en(430, 932, tema = t.key, px = 2f) { toca("editor-capa-${capas.first().id}"); foto("tema_${t.key}") }
    }
}
