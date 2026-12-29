package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.core.common.modules.NodeIds
import com.allthis.ios.data.*
import com.allthis.ios.ui.AllEditLook
import com.allthis.ios.ui.IosThemes
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import androidx.compose.ui.graphics.asSkiaBitmap
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AllEdit, E1 y E2: el inicio de verdad, con sus accesos, sus herramientas y la lista común. Las fotos de las capturas son paisajes calculados o cuadros de color. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AllEditPantallaTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/inicio-real" } ?: "build/capturas-alledit").apply { mkdirs() }
    private val f = VideoFicticio()
    private fun paisaje(n: String, w: Int, h: Int): BufferedImage? { val a = System.getenv("ALLTHIS_FOTOS_MUESTRA")?.let { File(it, "$n.png") }?.takeIf { it.exists() } ?: return null; val i = ImageIO.read(a); val k = maxOf(w / i.width.toDouble(), h / i.height.toDouble())
        return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC); val x = (i.width * k).toInt(); val y = (i.height * k).toInt(); g.drawImage(i, (w - x) / 2, (h - y) / 2, x, y, null); g.dispose() } }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-alledit-p").toFile().path)
        VideoEngine.fake = object : VideoFake by f { override fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) { val i = paisaje("alta", 240, 240) ?: return f.frames(path, times, side, go, each); val b = ByteArrayOutputStream().also { ImageIO.write(i, "jpg", it) }.toByteArray(); times.forEach { each(it, b) } } }
        VideoPicker.choice = emptyList(); VideoPicker.error = null; VideoPicker.hold = false; Device.photo = null; PhotoPicker.hold = false; PhotoPicker.offer = null; PhotoFinder.answer = null; NodeLock.lockAll(); Biometrics.available = null
        for (s in listOf(PhotoShelf::seen, VideoShelf::seen)) s(); PhotoShelf.say(null); VideoShelf.say(null); DesignShelf.sayList(null)
    }
    @After fun luego() { VideoPicker.cancel(); PhotoPicker.cancel(); VideoEngine.fake = null; PhotoFinder.answer = null; Device.photo = null; Biometrics.available = null; PhotoShelf.seen(); VideoShelf.seen(); PhotoShelf.say(null); VideoShelf.say(null) }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.AllEdit) } }; waitForIdle(); espera("alledit-inicio"); block()
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { hay(tag) }
    private fun SkikoComposeUiTest.ve(tag: String) { if (!hay(tag)) onNodeWithTag("alledit-inicio").performScrollToNode(hasTestTag(tag)); waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { ve(tag); onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.puesta(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
    private fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(500); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }

    private fun unaFoto(n: String, t: Long, w: Int = 400, h: Int = 300, img: String = "tarde") = PhotoProjects.create(paisaje(img, 1200, 900)?.let { i -> File(AppDisk.temp(), "p-${System.nanoTime()}.jpg").also { ImageIO.write(i, "jpg", it) }.path.replace('\\', '/') } ?: FotoFicticia.archivo(w, h), n, t).getOrThrow().id
    private fun unVideo(n: String, t: Long) = VideoProjects.create(listOf(VideoFicticio.archivo(13.0, 1080, 1920)), n, t).first.getOrThrow().id
    private fun unDiseno(n: String, t: Long): String { val p = DesignProjects.create(n, 1080, 1350, t).getOrThrow(); return p.id }

    /** Ninguna palabra partida ni cortada en los accesos, en los anchos de iPhone y con letra algo mayor de lo normal. */
    @Test fun losAccesosNoPartenPalabras() { val mal = mutableListOf<String>()
        for (w in listOf(320, 360, 375, 390, 393, 402, 414, 430, 440)) for (l in listOf(1f, 1.12f, 1.23f, 1.35f, 1.4f, 2f)) en(w, 844, l) {
            for (t in listOf("alledit-video", "alledit-foto", "alledit-diseno", "alledit-plantillas")) { ve(t); val c = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
                for (n in onAllNodes(hasAnyAncestor(hasTestTag(t)) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
                    val r = mutableListOf<androidx.compose.ui.text.TextLayoutResult>().also { n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(it) }.single(); val x = r.layoutInput.text.text
                    if ((0 until r.lineCount - 1).any { val e = r.getLineEnd(it); x[e - 1].isLetter() && x[e].isLetter() }) mal += "$w letra $l: «$x» partido"
                    if ((0 until r.lineCount).any { r.getLineRight(it) - r.getLineLeft(it) > minOf(r.size.width.toFloat(), c.width) + 1 } || r.multiParagraph.height > n.size.height + 2 || r.isLineEllipsized(r.lineCount - 1)) mal += "$w letra $l: «$x» cortado"
                } } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    @Test fun vacioEnseñaPorDondeEmpezar() = en {
        espera("alledit-vacio"); for (t in listOf("alledit-video", "alledit-foto", "alledit-diseno", "alledit-plantillas", "alledit-recortar", "alledit-mas").map { if (it == "alledit-recortar") "alledit-crop" else it }) assertTrue(hay(t), t)
        assertTrue(!hay("alledit-lupa"), "sin proyectos no hay nada que buscar"); assertTrue(!hay("alledit-filtro"))
        toca("alledit-diseno"); espera("diseno-crear-ok"); onNodeWithTag("diseno-crear-ok").performClick(); espera("diseno-volver"); assertEquals(1, DesignProjects.list().size)
    }

    @Test fun lasPlantillasYMiEstiloSeAbren() { en { toca("alledit-plantillas"); espera("plantillas-buscar") }; en { toca("alledit-mas"); toca("alledit-estilo"); espera("mi-estilo-color-anadir") } }

    /** Cada herramienta abre el selector y, al llegar la foto o el vídeo, el editor ya en su grupo. */
    @Test fun lasHerramientasAbrenElEditorEnSuSitio() {
        val casos = listOf("crop" to "editar", "filters" to "efectos", "effects" to "efectos", "frames" to "efectos", "color" to "color", "tilt" to "editar", "detail" to "efectos", "zones" to "zonas", "speed" to "velocidad", "music" to "sonido", "join" to "montaje", "shape" to "formato", "grade" to "color", "text" to "texto", "stickers" to "pegatinas")
        for ((t, grupo) in casos) { Device.photo = FotoFicticia.archivo(); VideoPicker.choice = listOf(VideoFicticio.archivo(3.0))
            en { if (t !in listOf("crop", "filters", "effects", "frames", "speed") && !hay("alledit-$t")) toca("alledit-mas"); toca("alledit-$t"); if (t == "text") { espera("diseno-escribir"); assertTrue(hay("editor-grupo-texto")) } else if (t == "stickers") espera("elementos-buscar") else if (t in listOf("speed", "shape", "grade")) espera("editor-abierto-$grupo") else if (t == "join") espera("video-dividir") else if (t == "music") espera("video-anadir-musica") else espera("editor-abierto-$grupo")
                val dentro = mapOf("effects" to "Luces y texturas", "filters" to "Filtros", "tilt" to "Perspectiva", "crop" to "Recortar")[t]; mapOf("frames" to "Marcos", "detail" to "Detalle")[t]?.let { onNodeWithTag("editor-abierto-efectos").assertTextEquals(it) }; if (dentro != null) assertTrue(onAllNodes(hasText(dentro, substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).fetchSemanticsNodes().isNotEmpty(), t) } }
        // Sin elegir herramienta se entra por donde siempre.
        Device.photo = FotoFicticia.archivo(); en { toca("alledit-foto"); espera("editor-grupo-editar"); assertTrue(!hay("editor-listo"), "sin elegir nada no se abre ningún panel") }
    }

    /** Solo donde el sistema sabe encontrar el sujeto; y entonces lo busca solo. */
    @Test fun quitarFondoSoloSiSePuede() {
        en { ve("alledit-zones"); assertTrue(!hay("alledit-cutout")) }
        var veces = 0; PhotoFinder.answer = { _, _ -> veces++; null to "No se ha encontrado nada." }; Device.photo = FotoFicticia.archivo()
        en { toca("alledit-cutout"); espera("editor-zona-buscar-error"); assertTrue(hay("editor-abierto-zonas")); assertEquals(1, veces) }
    }

    @Test fun mientrasLlegaNoSePideOtroYSePuedeCancelar() { Device.photo = FotoFicticia.archivo(); PhotoPicker.hold = true
        en { toca("alledit-filters"); espera("alledit-trayendo"); onNodeWithTag("alledit-video").assertIsNotEnabled(); onNodeWithTag("alledit-crop").assertIsNotEnabled(); onNodeWithTag("alledit-plantillas").assertIsEnabled(); toca("alledit-cancelar"); waitUntil { !hay("alledit-trayendo") }; onNodeWithTag("alledit-video").assertIsEnabled(); assertTrue(PhotoProjects.list().isEmpty())
            // La herramienta cancelada no vale para la siguiente.
            PhotoPicker.hold = false; toca("alledit-foto"); espera("editor-grupo-editar"); assertTrue(!hay("editor-listo"), "sin elegir nada no se abre ningún panel") } }

    @Test fun losTresJuntosConNombreDuplicarYBorrar() { val a = unaFoto("Lago", 1_000); val b = unVideo("Viaje", 2_000); val c = unDiseno("Cartel", 3_000)
        en { waitUntil(timeoutMillis = 15_000) { runCatching { ve("alledit-proyecto-$a") }.isSuccess }
            for ((id, kind) in listOf(a to StudioKind.PHOTO, b to StudioKind.VIDEO, c to StudioKind.DESIGN)) {
                toca("alledit-opciones-$id"); onNodeWithTag("alledit-nombre").performClick(); waitForIdle(); onNodeWithTag("alledit-nombre-campo").performTextReplacement("Nuevo ${kind.label}"); onNodeWithTag("alledit-nombre-ok").performClick()
                waitUntil(timeoutMillis = 15_000) { Studio.list(kind).single().name == "Nuevo ${kind.label}" && !hay("alledit-nombre-campo") }
                toca("alledit-opciones-$id"); assertEquals(kind == StudioKind.DESIGN, hay("alledit-otro-tamano")); onNodeWithTag("alledit-duplicar").performClick()
                waitUntil(timeoutMillis = 15_000) { Studio.list(kind).size == 2 }; val copia = Studio.list(kind).first { it.id != id }; assertEquals("Nuevo ${kind.label} (copia)", copia.name)
                waitUntil(timeoutMillis = 15_000) { runCatching { ve("alledit-opciones-$id") }.isSuccess && onAllNodesWithText("Duplicando…").fetchSemanticsNodes().isEmpty() }
                toca("alledit-opciones-$id"); onNodeWithTag("alledit-borrar").performClick(); waitForIdle(); assertEquals(2, Studio.list(kind).size, "antes pregunta"); onNodeWithTag("alledit-borrar-si").performClick()
                waitUntil(timeoutMillis = 15_000) { Studio.list(kind).singleOrNull()?.id == copia.id }
            } }
    }

    @Test fun buscarFiltrarYAbrir() { val a = unaFoto("Montaña", 1_000); val b = unVideo("Viaje", 2_000); unDiseno("Cartel", 3_000)
        en { waitUntil(timeoutMillis = 15_000) { hay("alledit-lupa") }; toca("alledit-lupa"); ve("alledit-buscar"); onNodeWithTag("alledit-buscar").performTextInput("montana"); waitForIdle(); ve("alledit-proyecto-$a"); assertTrue(!hay("alledit-proyecto-$b")); onNodeWithTag("alledit-buscar").performTextReplacement("nada así"); waitForIdle(); ve("alledit-vacio")
            onNodeWithTag("alledit-inicio").performScrollToIndex(0); toca("alledit-lupa"); toca("alledit-filtro"); onNodeWithTag("alledit-filtro-video").performClick(); waitForIdle(); ve("alledit-proyecto-$b"); assertTrue(!hay("alledit-proyecto-$a")); toca("alledit-proyecto-$b"); espera("editor-grupo-montaje") }
    }

    @Test fun unoDanadoSeEnsenaYSoloSePuedeBorrar() { val a = unaFoto("Roto", 1_000); File(PhotoProjects.dir(a), PhotoProjects.FILE).writeText("{ roto")
        en { waitUntil(timeoutMillis = 15_000) { runCatching { ve("alledit-opciones-$a") }.isSuccess }; onNodeWithText("dañado", substring = true).assertExists(); toca("alledit-opciones-$a"); assertTrue(!hay("alledit-duplicar") && !hay("alledit-nombre")); assertTrue(hay("alledit-borrar")); assertEquals("{ roto", File(PhotoProjects.dir(a), PhotoProjects.FILE).readText()) } }

    @Test fun unaSolaEntradaQueSePuedeProteger() {
        assertEquals(Screen.AllEdit, IosAvailability.ready[OwnNodes.ALLEDIT]); assertEquals(OwnNodes.ALLEDIT, screenNode(Screen.AllEdit)); assertTrue(OwnNodes.ALLEDIT in NodeLock.protectable); assertTrue(OwnNodes.children(NodeIds.AREA_TOOLS).any { it.id == OwnNodes.ALLEDIT })
        assertEquals("nodo:${OwnNodes.ALLEDIT}", GoTo.search("alledit", IosAvailability.ready.keys, emptyList()).first().key)
        unaFoto("Privada", 1_000); Biometrics.available = "Face ID"; Biometrics.succeed = false
        try { runSkikoComposeUiTest(Size(390f, 844f)) { val store = Store().apply { update { it.copy(animationsOn = false, lockedNodes = listOf(OwnNodes.ALLEDIT)) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.AllEdit) } }; waitForIdle(); assertTrue(!hay("alledit-inicio")); assertEquals(0, onAllNodesWithText("Privada", substring = true).fetchSemanticsNodes().size) } } finally { Biometrics.succeed = true }
    }

    /** Lo escrito en los accesos se lee en todos los temas: blanco sobre el verde del principal y sobre las teclas. */
    @Test fun losAccesosSeLeenEnTodosLosTemas() { for (t in IosThemes.all) { val e = com.allthis.ios.ui.StudioTheme.of(t); val key = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.115f)
        assertTrue(AllEditLook.contrast(com.allthis.ios.ui.StudioTheme.button(e.accent), androidx.compose.ui.graphics.Color.White) >= AllEditLook.LEAST, t.key)
        for (c in listOf(AllEditLook.mix(e.background, key.copy(alpha = 1f), key.alpha), AllEditLook.mix(e.background, e.accent, 0.38f))) assertTrue(AllEditLook.contrast(c, e.ink) >= AllEditLook.LEAST, "${t.key} ${AllEditLook.contrast(c, e.ink)}") } }

    @Test fun capturas() {
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, h, l, px = 2f) { espera("alledit-video"); foto("vacio_${w}_letra${(l * 100).toInt()}") }
        unaFoto("Lago de mañana", Store.now() - 4 * 86_400_000L, img = "lago"); DesignTemplates.all.first { it.photos == 0 && it.width < it.height }.let { t -> val p = DesignProjects.create("Cartel de la fiesta", t.width, t.height, Store.now() - 86_400_000L).getOrThrow(); DesignProjects.save(p.copy(history = p.history.push(t.page()))).getOrThrow() }; unaFoto("Atardecer", Store.now() - 7_200_000); unVideo("Paseo por el fiordo", Store.now() - 60_000)
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) en(w, h, l, px = 2f) { waitUntil(timeoutMillis = 15_000) { hay("alledit-lupa") }; foto("inicio_${w}_letra${(l * 100).toInt()}"); if (l == 2f) { ve("alledit-filtro"); foto("proyectos_${w}_letra200") } }
        en(430, 932, px = 2f) { waitUntil(timeoutMillis = 15_000) { hay("alledit-lupa") }; toca("alledit-mas"); foto("herramientas_430") }
        for (t in IosThemes.all) en(430, 932, tema = t.key, px = 2f) { waitUntil(timeoutMillis = 15_000) { hay("alledit-lupa") }; foto("tema_${t.key}") }
    }
}
