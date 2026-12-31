package com.allthis.ios

import com.allthis.ios.data.hole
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
    private fun SkikoComposeUiTest.toca(t: String) { if (t == "editor-anadir" || t.startsWith("editor-capa-")) irACapas() else if (t.startsWith("editor-grupo-") && !hay(t)) return irAFoto(t.removePrefix("editor-grupo-")); val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.escribe(t: String) { toca("editor-grupo-texto"); onNodeWithTag("diseno-escribir").performTextInput(t); toca("diseno-escribir-ok") }
    private fun SkikoComposeUiTest.forma(s: String) { toca("editor-anadir"); onNodeWithTag("editor-anadir-shapes").performClick(); espera("elemento-$s"); toca("elemento-$s"); espera("editor-vista") }
    private fun SkikoComposeUiTest.caja(t: String): Rect = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
    /** Dónde cae en la pantalla un punto de la página de capas. */
    private fun SkikoComposeUiTest.punto(x: Float, y: Float): Offset { val v = caja("editor-vista"); val l = h.current.layers!!; return Offset(v.left + x / l.width * v.width, v.top + y / l.height * v.height) }

    @Test fun ponerUnTextoCambiarloYDeshacer() = en {
        assertTrue(!hay("editor-capas-lienzo"), "sin capas no hay nada encima de la foto"); escribe("Verano en el lago")
        val t = capas.single(); assertEquals("Verano en el lago", t.text); assertEquals(0xFFFFFFFF, t.color); assertNotNull(t.shadow, "se tiene que leer sobre la foto"); assertEquals(2, h.states.size, "un paso")
        assertTrue(hay("editor-capa-${t.id}") && hay("diseno-h-font") && hay("editor-atras") && !hay("editor-seccion-look"), "se ven sus opciones")
        toca("diseno-h-size"); onNodeWithTag("editor-abierto-capa").assertTextEquals("Tamaño y giro"); pon("diseno-letra", 200f); assertEquals(200f, capas.single().fontSize); assertTrue(capas.single().h > t.h)
        toca("editor-listo"); toca("diseno-h-color"); toca("editor-listo"); toca("diseno-h-content"); toca("diseno-cambiar-texto"); onNodeWithTag("diseno-escribir").performTextReplacement("Otoño"); toca("diseno-escribir-ok"); assertEquals("Otoño", capas.single().text)
        toca("editor-deshacer"); assertEquals("Verano en el lago", capas.single().text); toca("editor-deshacer"); toca("editor-deshacer"); assertTrue(capas.isEmpty())
        assertTrue(!hay("editor-listo") && hay("editor-seccion-look"), "sin la capa, vuelven las herramientas de la foto"); toca("editor-rehacer"); assertEquals("Verano en el lago", capas.single().text); assertTrue(PhotoProjects.intact(p))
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
        toca("diseno-bloquear"); assertTrue(!capas.first { it.id == a }.locked); toca("editor-capa-foto"); assertTrue(hay("editor-seccion-look"))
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

    /** Una letra con un nombre de archivo raro o una foto que no está en el proyecto no se guardan, para que siempre se pueda abrir. */
    @Test fun loQueNoCabeEnElProyectoNoSeGuarda() { val t = Designs.text(PhotoLayers.page(800, 600), "Hola"); val propia = DesignLetter("Mía", listOf(DesignFace("letra.ttf"))); val l = PhotoLayers.page(800, 600).plus(t.copy(own = propia)).plus(Designs.image(PhotoLayers.page(800, 600), "foto.jpg", 10, 10))
        PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(layers = l)))).getOrThrow(); assertEquals("Hola", capas.single().text); assertNull(capas.single().own) }

    /** Elegir varias a mano: desde la foto o desde la fila, cambiarlas juntas y deshacerlo de una vez. */
    @Test fun elegirVariasCapas() = en {
        fun tocaFoto(i: com.allthis.ios.data.DesignItem) { val c = punto(i.x, i.y); onRoot().performTouchInput { down(c); up() }; waitForIdle(); Thread.sleep(350); waitForIdle() }
        forma("ellipse"); toca("editor-atras"); irACapas(); onNodeWithTag("editor-elegir-varias").performScrollTo().assertIsNotEnabled()
        forma("heart"); forma("rect"); val (a, b, c) = capas; val pasos = h.states.size; toca("editor-atras"); toca("editor-elegir-varias"); assertTrue(hay("editor-atras") && hay("editor-capas-fila") && !hay("editor-nav"))
        toca("editor-capa-${a.id}"); assertTrue(hay("diseno-h-size")); toca("editor-capa-${b.id}"); assertTrue(hay("editor-varios") && !hay("diseno-h-size")); toca("editor-capa-${b.id}"); assertTrue(hay("diseno-h-size"), "tocarla otra vez la quita"); toca("editor-capa-${a.id}")
        assertTrue(hay("editor-capas-fila") && hay("editor-elegir-varias") && !hay("diseno-duplicar"), "sin ninguna, se sigue eligiendo"); toca("editor-capa-${a.id}"); toca("editor-capa-${b.id}"); assertEquals(pasos, h.states.size, "elegir no es un cambio")
        toca("diseno-quitar"); assertEquals(listOf(c.id), capas.map { it.id }); toca("editor-deshacer"); assertEquals(3, capas.size, "un solo paso")
        // Al dejar de elegir varias, lo elegido sigue; tocar otra la elige sola.
        if (hay("editor-atras")) toca("editor-atras"); irACapas(); toca("editor-elegir-varias"); toca("editor-capa-${a.id}"); toca("editor-capa-${c.id}"); toca("editor-elegir-varias"); assertTrue(hay("editor-varios")); toca("editor-capa-${b.id}"); assertTrue(hay("diseno-h-size"))
        toca("editor-atras"); assertTrue(!hay("editor-atras") && hay("editor-seccion-layers"))
        // En la foto, tocar fuera no suelta lo elegido; volver, sí.
        toca("editor-elegir-varias"); tocaFoto(c); assertTrue(hay("diseno-h-size") || hay("editor-varios")); val v = caja("editor-vista"); onRoot().performTouchInput { down(Offset(v.right - 12, v.top + 12)); up() }; waitForIdle(); assertTrue(hay("diseno-quitar")); toca("editor-atras"); assertTrue(!hay("diseno-quitar"))
    }

    @Test fun unaLetraPropiaSeEligeSeDeshaceYSigueSiSeQuitaDeMiEstilo() { val l = LetraFicticia.enMiEstilo("Mía"); en {
        escribe("Hola"); toca("diseno-h-font"); val alto = capas.single().h; onNodeWithTag("diseno-letra-propia-0").performScrollTo(); toca("diseno-letra-propia-0"); assertEquals("Mía", capas.single().own!!.name); assertTrue(capas.single().h != alto, "se mide con ella")
        assertTrue(hay("letra-traer")); toca("editor-deshacer"); assertNull(capas.single().own); toca("editor-rehacer"); assertEquals("Mía", capas.single().own!!.name)
        assertNull(com.allthis.ios.data.DesignKit.removeLetter(l)); waitForIdle(); assertTrue(hay("diseno-letra-propia-0") && !hay("diseno-letra-falta"), "la foto lleva su copia") } }

    @Test fun laMedidaDeArribaEsLaDelArchivo() = en { onNodeWithTag("editor-medida").assertTextContains("800 × 600"); toca("editor-medida"); onNodeWithTag("editor-calidad-medium").performClick(); waitForIdle(); irAFoto("editar"); toca("editor-proporcion-1:1"); onNodeWithTag("editor-medida").assertTextContains("600 × 600"); irAFoto("exportar"); onNodeWithTag("editor-medidas").performScrollTo().assertTextContains("600 × 600", substring = true) }

    @Test fun volverVaPasoAPaso() = en { forma("rect"); toca("diseno-h-opacity")
        fun atras() { onRoot().performTouchInput { down(Offset(4f, 760f)); repeat(8) { moveBy(Offset(25f, 0f)) }; up() }; waitForIdle(); Thread.sleep(450); waitForIdle() }
        atras(); assertTrue(!hay("editor-listo") && hay("editor-atras"), "cierra el panel"); atras(); assertTrue(!hay("editor-atras") && hay("editor-vista"), "suelta la capa"); atras(); assertTrue(!hay("editor-vista"), "sale") }

    /** Todo lo que había sigue a mano, repartido en cinco secciones y sin repetirse. */
    @Test fun lasCincoSeccionesTienenTodo() = en { val vistas = mutableListOf<String>()
        for (s in com.allthis.ios.ui.PhotoSection.entries) { val t = "editor-seccion-${s.name.lowercase()}"; if (onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) != true) toca(t); vistas += onAllNodes(SemanticsMatcher("grupo") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("editor-grupo-") == true }).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag].removePrefix("editor-grupo-") }.filter { it != "exportar" } }
        assertEquals(vistas.size, vistas.toSet().size, "$vistas"); assertTrue(vistas.containsAll(listOf("filtros", "efectos", "marcos", "zonas", "detalle", "editar", "color", "perspectiva", "texto", "textos", "pegatinas", "iconos", "ilustraciones", "formas")), "$vistas")
        assertTrue(hay("editor-sin-capas") && hay("editor-anadir")); irAFoto("perspectiva"); assertTrue(hay("editor-perspectiva-v")); irAFoto("editar"); assertTrue(hay("editor-zoom")) }

    @Test fun laBandejaSeEscondeYElPanelCrece() = en { val t = "editor-seccion-adjust"; toca(t); assertTrue(!hay("editor-grupo-editar") && hay(t), "queda la barra"); toca(t); assertTrue(hay("editor-grupo-editar"))
        fun desliza(tag: String, dy: Float) { onNodeWithTag(tag).performTouchInput { down(center); repeat(6) { moveBy(Offset(0f, dy / 6)) }; up() }; waitForIdle() }
        toca("editor-seccion-look"); assertTrue(hay("editor-grupo-filtros")); irAFoto("editar"); assertTrue(hay("editor-zoom")); irAFoto("filtros"); assertTrue(!hay("editor-panel-alto"), "ya se ve entero"); irAFoto("zonas"); toca("editor-zona-nueva-oval"); val bajo = caja("editor-panel").height; toca("editor-panel-alto"); assertTrue(caja("editor-panel").height > bajo + 40); toca("editor-panel-alto"); assertEquals(bajo, caja("editor-panel").height, 1f)
        desliza("editor-abierto-zonas", -90f); assertTrue(caja("editor-panel").height > bajo + 40, "arriba, crece"); desliza("editor-abierto-zonas", 90f); assertEquals(bajo, caja("editor-panel").height, 1f); desliza("editor-abierto-zonas", 90f); assertTrue(!hay("editor-panel"), "abajo del todo, se cierra") }

    @Test fun elNombreSeCambiaDesdeArriba() = en { onNodeWithTag("editor-nombre").performClick(); waitForIdle(); onNodeWithTag("alledit-nombre-campo").performTextReplacement("Lago en calma"); onNodeWithTag("alledit-nombre-ok").performClick(); waitForIdle(); assertEquals("Lago en calma", PhotoProjects.load(p.id).project!!.name); assertTrue(!hay("alledit-nombre-campo")); assertEquals(1, h.states.size) }

    /** «Fondo» busca el sujeto él solo; si ya se encontró, va a esa zona sin buscar otra vez. */
    @Test fun fondoVaDirecto() { var veces = 0; val area = ZoneArea.of(800, 600) { x, y -> if (kotlin.math.hypot(x - 400f, y - 300f) < 200) 1f else 0f }!!; PhotoFinder.answer = { _, _ -> veces++; area to null }
        try { en { irAFoto("fondo"); espera("editor-zona-fondo-quitar"); toca("editor-zona-fondo-quitar"); assertTrue(h.current.zones.single().clears); toca("editor-listo"); irAFoto("fondo"); waitForIdle(); assertEquals(1, h.current.zones.size); assertEquals(1, veces) } } finally { PhotoFinder.answer = null } }

    /** Carbón neutro en todos los temas, y la foto con sus colores. */
    @Test fun elFondoEsCarbonYLaFotoNoSeTine() { for (t in IosThemes.all) en(tema = t.key) { val m = onRoot().captureToImage().toPixelMap(); val v = caja("editor-vista"); val f = m[(v.left / 2).toInt(), v.center.y.toInt()]; assertTrue(maxOf(f.red, f.green, f.blue) < 0.2f, "${t.key}: $f") // carbón, con la luz verde aprobada el 29-dic alrededor; dentro de la foto, nada
        val c = m[v.center.x.toInt(), v.center.y.toInt()]; assertTrue(abs(c.red - 0x70 / 255f) < 0.03f && abs(c.green - 0x90 / 255f) < 0.03f && abs(c.blue - 0xB0 / 255f) < 0.03f, "${t.key}: $c") } }

    // ---- otras fotos y logos encima (E7)
    private fun lisa(c: Int, w: Int = 300, alto: Int = 200): String { val i = BufferedImage(w, alto, BufferedImage.TYPE_INT_ARGB); for (y in 0 until alto) for (x in 0 until w) i.setRGB(x, y, c); return File(AppDisk.temp(), "otra-${System.nanoTime()}.png").also { ImageIO.write(i, "png", it) }.path.replace('\\', '/') }
    private fun SkikoComposeUiTest.centro() = caja("editor-vista").center.let { onRoot().captureToImage().toPixelMap()[it.x.toInt(), it.y.toInt()] }
    private fun SkikoComposeUiTest.hasta(que: () -> Boolean) { waitUntil(timeoutMillis = 15_000) { waitForIdle(); que() } }

    @Test fun otraFotoEncimaSeVeSeCambiaYSeDeshace() = en { Device.photo = lisa(0xFFD02020.toInt()); irAFoto("foto"); espera("editor-atras"); val a = capas.single(); assertEquals(DesignKind.IMAGE, a.kind); assertEquals(2, h.states.size, "un paso"); hasta { centro().red > 0.7f && centro().green < 0.25f }
        toca("diseno-h-content"); onNodeWithTag("editor-abierto-capa").assertTextEquals("Foto"); toca("diseno-marco-ellipse"); assertEquals(DesignShape.ELLIPSE, capas.single().shape); Device.photo = lisa(0xFF20C040.toInt()); toca("diseno-cambiar-foto"); hasta { capas.single().file != a.file }; assertEquals(a.w to a.h, capas.single().let { it.w to it.h }); hasta { centro().green > 0.6f && centro().red < 0.3f }
        toca("editor-listo"); toca("editor-deshacer"); assertEquals(a.file, capas.single().file); toca("editor-deshacer"); toca("editor-deshacer"); assertTrue(capas.isEmpty()); toca("editor-rehacer"); assertEquals(a, capas.single()); assertTrue(PhotoProjects.intact(p)) }

    /** Con el editor ya cerrado, la foto que llega tarde se pone en el proyecto guardado. */
    @Test fun laFotoLlegaConElEditorCerrado() { PhotoPicker.hold = true; try { en { Device.photo = lisa(0xFFD02020.toInt()); irAFoto("foto"); espera("editor-fondo-llegando"); assertTrue(hay("editor-fondo-cancelar")); onNodeWithTag("editor-grupo-foto").performScrollTo().assertIsNotEnabled(); toca("editor-volver"); assertTrue(!hay("editor-vista")); runOnIdle { PhotoPicker.deliver() }; hasta { capas.size == 1 }; assertEquals(DesignKind.IMAGE, capas.single().kind) } } finally { PhotoPicker.hold = false } }

    @Test fun cancelarLaFotoNoCambiaNada() { PhotoPicker.hold = true; try { en { Device.photo = lisa(0xFFD02020.toInt()); irAFoto("foto"); espera("editor-fondo-cancelar"); toca("editor-fondo-cancelar"); hasta { !hay("editor-fondo-llegando") }; assertTrue(capas.isEmpty()); assertEquals(1, h.states.size) } } finally { PhotoPicker.hold = false } }

    @Test fun unLogoDeMiEstiloVaALaEsquina() { en { toca("editor-seccion-elements"); assertTrue(!hay("editor-grupo-logo"), "sin logos no se ofrece") }
        assertNull(DesignKit.addLogo(DesignKit.bringLogo(lisa(0xFF2040D0.toInt(), 200, 200)).getOrThrow())); en { irAFoto("logo"); onNodeWithTag("editor-abierto-logos").assertTextEquals("Tus logos"); toca("editor-logo-0"); espera("editor-atras"); val i = capas.single(); val l = h.current.layers!!; assertTrue(i.x > l.width * 0.7f && i.y > l.height * 0.6f, "$i"); assertTrue(i.file!!.startsWith(ZonePhoto.PREFIX)) }
        // Quitarlo de «Mi estilo» no lo quita de la foto: es una copia.
        DesignKit.load().getOrThrow().logos.forEach { DesignKit.removeLogo(it.file) }; assertTrue(File(PhotoProjects.dir(p.id), capas.single().file!!).exists()) }

    @Test fun siFaltaLaFotoDeEncimaSeDice() { val f = PhotoProjects.bringBack(p.id, lisa(0xFFD02020.toInt())).getOrThrow(); PhotoProjects.save(p.copy(history = p.history.push(LayerPlace(DesignSpot(null, null)).put(PhotoEdit(), f, 800, 600)!!.first))).getOrThrow(); File(PhotoProjects.dir(p.id), f.file).delete()
        en { espera("editor-capas-aviso"); onNodeWithTag("editor-capas-aviso").assertTextContains("Sin ella no se exporta", substring = true); toca("editor-capa-${capas.single().id}"); toca("diseno-quitar"); hasta { !hay("editor-capas-aviso") } } }

    /** 320 y 430 de ancho y tumbado, con letra hasta el 200 %: foto visible, nombres a la vista y «Añadir» siempre alcanzable. */
    @Test fun cabeConLetraGrande() { val mal = mutableListOf<String>()
        for ((w, alto) in listOf(320 to 568, 430 to 932, 667 to 375)) for (l in listOf(1f, 1.5f, 2f)) en(w, alto, l) { val aqui = "$w letra $l"; escribe("Verano en el lago con toda la familia"); forma("heart")
            fun mira(donde: String) { val v = caja("editor-vista"); if (v.width < 110 || v.height < 90) mal += "$aqui/$donde: foto de ${v.width}×${v.height}"; for (t in listOf("editor-volver", "editor-medida", "editor-grupo-exportar", "editor-antes", "editor-deshacer", "editor-rehacer")) { val c = caja(t); val s = onNodeWithTag(t).fetchSemanticsNode().size; if (c.right > w || c.width < s.width - 1 || c.height < s.height - 1 || c.width < 43 || c.height < 43) mal += "$aqui/$donde: $t en $c" } }
            mira("capa"); caja("editor-anadir").let { if (it.right > w || it.width < 80 || it.height < 43) mal += "$aqui: añadir en $it" }; if (caja("editor-capas-fila").width < 110) mal += "$aqui: capas en ${caja("editor-capas-fila")}"
            for (n in listOf("Antes", "Deshacer", "Rehacer")) if (onAllNodesWithText(n, useUnmergedTree = true).fetchSemanticsNodes().isEmpty() && onAllNodesWithContentDescription(n).fetchSemanticsNodes().isEmpty()) mal += "$aqui: falta $n"
            toca("diseno-h-size"); mira("tamaño"); caja("editor-panel").let { if (it.height < 90) mal += "$aqui: panel de ${it.height}" }; toca("editor-listo"); toca("editor-grupo-capas"); mira("orden"); toca("editor-listo"); toca("editor-capa-foto")
            // Las cinco secciones, con su nombre entero y sin tapar la foto.
            for (s in com.allthis.ios.ui.PhotoSection.entries) { val t = "editor-seccion-${s.name.lowercase()}"; if (onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) != true) toca(t); mira(s.label); val c = caja(t); if (c.left < 0 || c.right > w || c.bottom > alto || c.height < 43) mal += "$aqui: $t en $c"
                val n = onAllNodes(hasText(s.label) and hasParent(hasTestTag(t)), useUnmergedTree = true).fetchSemanticsNodes().single(); if (n.size.width > c.width || n.boundsInRoot.width < n.size.width - 1) mal += "$aqui: «${s.label}» no cabe: ${n.size.width} en ${c.width}" } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    private fun paisaje(n: String): BufferedImage? = System.getenv("ALLTHIS_FOTOS_MUESTRA")?.let { File(it, "$n.png") }?.takeIf { it.exists() }?.let { val i = ImageIO.read(it); BufferedImage(i.width, i.height, BufferedImage.TYPE_INT_RGB).also { o -> val g = o.createGraphics(); g.drawImage(i, 0, 0, null); g.dispose() } }
    private fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(500); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    private fun SkikoComposeUiTest.pegatina(q: String) { toca("editor-anadir"); onNodeWithTag("editor-anadir-stickers").performClick(); espera("elementos-buscar"); onNodeWithTag("elementos-buscar").performTextInput(q); val m = SemanticsMatcher("dibujo") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("elemento-p") == true }; waitUntil(timeoutMillis = 15_000) { onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }; onAllNodes(m)[0].performClick(); espera("editor-vista"); waitForIdle() }

    /** Capturas de verdad con un paisaje calculado; solo si se piden. */
    private fun SkikoComposeUiTest.aPlantillas() { irAFoto("exportar"); onNodeWithTag("editor-plantilla").performScrollTo().performClick(); espera("plantillas-lista"); waitForIdle() }
    private fun disenos() = com.allthis.ios.data.DesignProjects.list()

    /** De la foto a una plantilla: solo las que tienen sitio, se ve con ella puesta y el diseño lleva una copia de lo que se ve, con sus capas. */
    @Test fun unaFotoEnUnaPlantilla() = en {
        escribe("Hola"); val antes = h; aPlantillas()
        onNodeWithTag("plantillas-buscar").performTextInput("mascota"); waitForIdle(); toca("plantilla-se-busca"); assertTrue(hay("plantilla-vista") && disenos().isEmpty(), "mirar no crea nada"); toca("plantilla-usar"); espera("diseno-lienzo")
        val d = disenos().single().project!!; val i = d.pages.flatMap { it.items }.single { it.file != null }; assertEquals(800 to 600, i.fileW to i.fileH); assertEquals(antes, h, "la foto no cambia")
        val im = ImageIO.read(File(com.allthis.ios.data.DesignProjects.path(d.id, i.file!!))); assertTrue((0 until 800 step 2).any { x -> (200 until 400 step 2).any { y -> im.getRGB(x, y) and 255 > 240 } }, "lleva el texto")
        assertEquals(0, File(AppDisk.temp()).listFiles().orEmpty().count { it.name.startsWith("compartir-foto") }, "sin restos"); assertEquals(null, com.allthis.ios.data.DesignShelf.state.value.made)
    }

    private val estante get() = DesignShelf.state.value
    private fun SkikoComposeUiTest.plantilla(q: String = "mascota", t: String = "plantilla-se-busca") { onNodeWithTag("plantillas-buscar").performTextReplacement(q); waitForIdle(); toca(t); espera("plantilla-vista") }

    /** El diseño aparece de una vez, ya con la foto: ni un momento sin ella. */
    @Test fun elDisenoNaceConLaFoto() {
        val t = com.allthis.ios.data.DesignTemplates.all.first { it.photos > 0 }; val f = File(AppDisk.temp(), "una.png"); ImageIO.write(BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB), "png", f)
        val d = com.allthis.ios.data.DesignProjects.createWith("Uno", t.pages(), f.path.replace('\\', '/')).getOrThrow(); assertEquals(1, d.history.size, "la foto no es un paso aparte"); val i = d.pages.flatMap { it.items }.single { it.file != null }
        assertTrue(File(com.allthis.ios.data.DesignProjects.path(d.id, i.file!!)).exists()); assertEquals(d.pages, disenos().single().project!!.pages)
        File(AppDisk.temp(), "mala.png").writeText("no es una foto"); assertTrue(com.allthis.ios.data.DesignProjects.createWith("Dos", t.pages(), AppDisk.temp() + "/mala.png").isFailure); assertEquals(1, disenos().size)
        val medias = File(com.allthis.ios.data.DesignProjects.root(), "copia-a-medias"); assertTrue(medias.listFiles().orEmpty().isEmpty())
    }

    /** Volver a la lista mientras se prepara: el fallo se dice allí, y no en otra plantilla ni en el estudio. */
    @Test fun elFalloSeDiceEnLaLista() = en {
        aPlantillas(); val s = DesignShelf; val hojas = com.allthis.ios.data.DesignTemplates.all.first { it.photos > 0 }.pages(); val tinta = object : com.allthis.ios.data.PhotoInk { override suspend fun ready(id: String, p: DesignPage) = null to null }
        PhotoEngine.failWith = "Fallo de prueba."; runOnUiThread { s.withPhoto(p.id, "Primera", hojas, kotlinx.coroutines.Dispatchers.Unconfined, tinta) }; waitUntil(timeoutMillis = 15_000) { estante.making == null }; PhotoEngine.failWith = null
        assertTrue(p.id !in estante.messages, "no sale en el estudio de diseño"); espera("plantillas-problema"); onNodeWithTag("plantillas-problema").assertTextContains("Fallo de prueba", substring = true); assertTrue(disenos().isEmpty())
        plantilla(); waitUntil(timeoutMillis = 15_000) { waitForIdle(); !hay("plantillas-problema") }; assertNull(estante.photoNews)
    }

    /** Lo que se estaba haciendo al salir no se abre solo después: queda en la lista y se dice. */
    @Test fun loAbandonadoNoSeAbreSolo() = en {
        val tinta = object : com.allthis.ios.data.PhotoInk { override suspend fun ready(id: String, p: DesignPage) = null to null }
        val hojas = com.allthis.ios.data.DesignTemplates.all.first { it.photos > 0 }.pages(); val s = com.allthis.ios.data.DesignShelf
        runOnUiThread { s.restart(); s.withPhoto(p.id, "Primera", hojas, kotlinx.coroutines.Dispatchers.Unconfined, tinta); s.restart() }
        waitUntil(timeoutMillis = 15_000) { estante.making == null }; assertNull(estante.made); assertEquals(1, disenos().size); assertTrue("Primera" in estante.listMessage.orEmpty()); runOnUiThread { s.sayList(null) }
    }

    /** Con partes transparentes, la vista previa deja ver el fondo de la plantilla, como el diseño que se crea. */
    @Test fun laVistaPreviaEsTransparente() = en {
        val a = ZoneArea.of(800, 600) { x, y -> if (kotlin.math.hypot(x - 400f, y - 300f) < 200) 1f else 0f }!!
        val q = p.copy(history = p.history.push(PhotoEdit(zones = listOf(com.allthis.ios.data.PhotoZone(ZoneKind.SUBJECT, area = a, invert = true, fill = com.allthis.ios.data.PhotoZone.CLEAR)))), updatedAt = 2000); assertTrue(q.history.current.clears)
        val r = androidx.compose.ui.text.font.createFontFamilyResolver(); val claro = kotlinx.coroutines.runBlocking { photoThumb(q, r, clear = true) }!!.toPixelMap(); assertEquals(0f, claro[3, 3].alpha); assertEquals(1f, claro[claro.width / 2, claro.height / 2].alpha)
        assertEquals(1f, kotlinx.coroutines.runBlocking { photoThumb(q, r) }!!.toPixelMap()[3, 3].alpha, "la de las listas sigue sin huecos")
    }

    /** Donde la foto es transparente, una capa que se mezcla se queda como es, igual que en el PNG: los cuadros grises y el blanco de la miniatura no cuentan. */
    @Test fun mezclarSobreLoTransparente() {
        val a = ZoneArea.of(800, 600) { x, y -> if (kotlin.math.hypot(x - 400f, y - 300f) < 200) 1f else 0f }!!; val l = PhotoLayers.page(800, 600); val i = Designs.shape(l, DesignShape.RECT).copy(x = l.width * 0.12f, y = l.height * 0.15f, w = l.width * 0.2f, h = l.height * 0.2f, color = 0xFFFFFFFF, color2 = null, mix = com.allthis.ios.data.TopMix.DIFFERENCE)
        val q = p.copy(history = p.history.push(PhotoEdit(layers = l.plus(i), zones = listOf(com.allthis.ios.data.PhotoZone(ZoneKind.SUBJECT, area = a, invert = true, fill = com.allthis.ios.data.PhotoZone.CLEAR)))), updatedAt = 2000); PhotoProjects.save(q).getOrThrow()
        val r = androidx.compose.ui.text.font.createFontFamilyResolver(); val mini = kotlinx.coroutines.runBlocking { photoThumb(q, r) }!!.toPixelMap(); val (mx, my) = (mini.width * 0.12f).toInt() to (mini.height * 0.15f).toInt(); assertTrue(mini[mx, my].let { it.red > 0.98f && it.alpha == 1f }, "${mini[mx, my]}"); assertEquals(1f, mini[2, mini.height - 3].let { minOf(it.red, it.alpha) })
        en { waitForIdle(); val b = onRoot().captureToImage().toPixelMap(); val c = punto(i.x, i.y); for (d in -12..12 step 4) assertTrue(b[c.x.toInt() + d, c.y.toInt()].red > 0.98f, "$d ${b[c.x.toInt() + d, c.y.toInt()]}")
            // Los cuadros se siguen viendo alrededor.
            val f = punto(l.width * 0.12f, l.height * 0.85f); assertTrue((-14..14).map { b[f.x.toInt() + it, f.y.toInt()].red }.let { v -> v.max() > 0.98f && v.min() in 0.8f..0.9f }) }
    }

    /** Eligiendo varias: un grupo a medias se completa, mover otra la suma, y quitar la última cierra su panel. */
    @Test fun variasConGruposYArrastre() {
        var l = PhotoLayers.page(800, 600); fun en(x: Float, y: Float) { l = l.plus(Designs.shape(l, DesignShape.RECT).copy(x = l.width * x, y = l.height * y, w = 300f, h = 300f)) }
        en(0.2f, 0.25f); en(0.8f, 0.25f); en(0.5f, 0.75f); val (a, b, c) = l.items; l = l.grouped(setOf(a.id, b.id)); PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(layers = l)))).getOrThrow()
        en {
            fun elegidas() = capas.map { it.id }.filter { onNodeWithTag("editor-capa-$it").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true }.toSet()
            fun quieta() { waitForIdle(); Thread.sleep(400); waitForIdle() }
            irACapas(); toca("editor-elegir-varias"); assertTrue(hay("editor-capas-aviso")); irAFoto("exportar"); assertTrue(!hay("editor-capas-aviso"), "el aviso no va a exportar"); irACapas()
            toca("editor-capa-${a.id}"); assertEquals(setOf(a.id, b.id), elegidas()); toca("editor-capa-${a.id}"); assertEquals(setOf(a.id), elegidas())
            toca("editor-elegir-varias"); toca("diseno-grupo-entero"); assertEquals(setOf(a.id, b.id), elegidas(), "completa el grupo"); toca("editor-capa-${a.id}"); assertEquals(emptySet(), elegidas())
            toca("editor-capa-${c.id}"); toca("diseno-h-size"); assertTrue(hay("editor-listo")); val q = punto(c.x, c.y); onRoot().performTouchInput { down(q); up() }; quieta(); assertEquals(emptySet(), elegidas())
            toca("editor-capa-${c.id}"); assertTrue(!hay("editor-listo"), "el panel no se abre solo")
            val d = punto(a.x, a.y); onRoot().performTouchInput { down(d); repeat(8) { moveBy(Offset(0f, 6f)) }; up() }; quieta(); assertEquals(setOf(a.id, b.id, c.id), elegidas(), "mover otra no suelta la que había"); assertTrue(capas.first { it.id == a.id }.y > a.y); assertEquals(c.y, capas.first { it.id == c.id }.y)
        }
    }

    /** Todas las que se ofrecen tienen hueco, y las demás no salen. */
    @Test fun soloPlantillasConSitio() { val (con, sin) = com.allthis.ios.data.DesignTemplates.all.partition { it.photos > 0 }; assertTrue(con.isNotEmpty() && sin.isNotEmpty()); con.forEach { t -> val (n, i) = t.pages().hole()!!; assertTrue(t.pages()[n].items.any { it.id == i.id && it.empty }) }
        en { aPlantillas(); onNodeWithTag("plantillas-buscar").performTextInput(sin.first().name); waitForIdle(); assertTrue(!hay("plantilla-${sin.first().id}")) } }

    /** Si la foto no se puede preparar, se dice y no queda un diseño a medias; después se puede repetir. */
    @Test fun siFallaNoQuedaUnDisenoAMedias() = en {
        aPlantillas(); onNodeWithTag("plantillas-buscar").performTextInput("mascota"); waitForIdle(); toca("plantilla-se-busca"); PhotoEngine.failWith = "Fallo de prueba."; toca("plantilla-usar"); espera("plantillas-problema"); assertTrue(disenos().isEmpty())
        PhotoEngine.failWith = null; toca("plantilla-usar"); espera("diseno-lienzo"); assertEquals(1, disenos().size)
    }

    @Test fun capturasDePlantilla() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null && System.getenv("ALLTHIS_FOTOS_MUESTRA") != null); nueva(pinta = paisaje("lago"))
        for ((w, alto, l) in listOf(Triple(430, 932, 1f), Triple(320, 568, 2f))) en(w, alto, l, px = 2f) { irAFoto("exportar"); onNodeWithTag("editor-plantilla").performScrollTo(); foto("exportar_plantilla_$w"); onNodeWithTag("editor-plantilla").performClick(); espera("plantillas-lista"); Thread.sleep(800); waitForIdle(); foto("plantillas_$w")
            onNodeWithTag("plantillas-buscar").performTextInput("mascota"); waitForIdle(); onNodeWithTag("plantillas-lista").performScrollToNode(hasTestTag("plantilla-se-busca")); toca("plantilla-se-busca"); foto("plantilla_vista_$w"); toca("plantilla-usar"); espera("diseno-lienzo"); Thread.sleep(800); waitForIdle(); foto("plantilla_diseno_$w") } }

    @Test fun capturasDeLetraYVarias() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null && System.getenv("ALLTHIS_FOTOS_MUESTRA") != null)
        nueva(pinta = paisaje("lago")); LetraFicticia.enMiEstilo("Manuscrita")
        en(430, 932, px = 2f) { escribe("Verano en el lago"); toca("diseno-h-font"); toca("diseno-letra-propia-0"); foto("letra_propia_430"); toca("editor-listo"); toca("diseno-h-place"); toca("diseno-pegar-3"); toca("editor-listo"); pegatina("sol"); toca("diseno-h-place"); toca("diseno-pegar-2"); toca("diseno-pegar-5"); toca("editor-listo") }
        for ((w, alto, l) in listOf(Triple(430, 932, 1f), Triple(320, 568, 2f))) en(w, alto, l, px = 2f) { irACapas(); toca("editor-elegir-varias"); foto("varias_empezar_$w"); capas.forEach { toca("editor-capa-${it.id}") }; foto("varias_$w") }
    }

    @Test fun capturas() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null && System.getenv("ALLTHIS_FOTOS_MUESTRA") != null)
        nueva(pinta = paisaje("lago"))
        en(430, 932, px = 2f) { foto("foto_430"); escribe("Verano en el lago"); toca("diseno-h-place"); toca("diseno-pegar-3"); toca("editor-listo"); pegatina("sol"); toca("diseno-h-place"); toca("diseno-pegar-2"); toca("diseno-pegar-5"); toca("editor-listo") }
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, alto, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; foto("inicio_$n"); val t = capas.first().id; toca("editor-capa-$t"); foto("texto_$n")
            for (g in listOf("font", "color", "size", "effects")) { toca("diseno-h-$g"); foto("texto_${g}_$n"); toca("editor-listo") }; toca("editor-capa-foto"); for (g in listOf("editar", "filtros", "color", "luces", "marcos", "zonas", "detalle", "capas", "exportar")) { irAFoto(g); foto("${g}_$n") } }
        en(844, 390, px = 2f) { foto("tumbado"); toca("editor-capa-${capas.first().id}"); toca("diseno-h-size"); foto("tumbado_tamano") }
        for (t in IosThemes.all) en(430, 932, tema = t.key, px = 2f) { toca("editor-capa-${capas.first().id}"); foto("tema_${t.key}") }
        for (s in com.allthis.ios.ui.PhotoSection.entries) for ((w, alto, l) in listOf(Triple(430, 932, 1f), Triple(320, 568, 2f))) en(w, alto, l, px = 2f) { if (s != com.allthis.ios.ui.PhotoSection.ADJUST) toca("editor-seccion-${s.name.lowercase()}"); foto("seccion_${s.name.lowercase()}_$w") }
        val otra = File(AppDisk.temp(), "tarde.png"); ImageIO.write(paisaje("tarde")!!, "png", otra); en(430, 932, px = 2f) { Device.photo = otra.path.replace('\\', '/'); irAFoto("foto"); espera("editor-atras"); foto("otra_foto"); toca("diseno-h-content"); toca("diseno-marco-ellipse"); foto("otra_foto_marco") }
    }
}
