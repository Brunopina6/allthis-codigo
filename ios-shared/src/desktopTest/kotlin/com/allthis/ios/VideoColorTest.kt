package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.VideoFicticio.Companion.roto
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.ui.IosThemes
import com.allthis.core.common.modules.NodeIds
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.requiredSize
import org.junit.Test
import com.allthis.ios.data.CurvePoint
import com.allthis.ios.data.HueBand
import com.allthis.ios.data.BandShift
import com.allthis.ios.data.PhotoDetail
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoLooks
import com.allthis.ios.data.PhotoTone
import com.allthis.ios.data.ToneTint
import com.allthis.ios.ui.VideoDesk
import com.allthis.ios.ui.lookSamples
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoSource
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 3b (2), editor de vídeo: el color. El motor es ficticio: cómo se pinta de verdad solo se puede ver en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoColorTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val f = VideoFicticio(); private lateinit var p: VideoProject
    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f)
    private val dos = VideoEdit().add(a).add(a)
    private val vivo = PhotoEdit(filter = "vivo", amount = 0.6f, exposure = 0.5f, tone = PhotoTone(shadows = 0.3f, curve = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.6f), CurvePoint(1f, 1f)), bands = mapOf(HueBand.BLUE to BandShift(sat = 0.4f))))

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-c").toFile().path); VideoEngine.fake = f; PhotoLooks.copy(null)
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, 1080, 1920, 25f, tono = 0.08f)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { PhotoExporter.forget(p.id); PhotoLooks.copy(null); VideoEngine.painter = true; VideoEngine.fake = null }

    // --- Cuentas ---
    @Test fun soloEntraElColor() {
        assertEquals(vivo, vivo.copy(turns = 1, zoom = 3f, aspect = "1:1", tiltV = 4f, detail = PhotoDetail(sharpen = 0.5f)).paint()); assertNull(PhotoEdit().paint()); assertNull(PhotoEdit(turns = 2, detail = PhotoDetail(sharpen = 1f)).paint()); assertNull(PhotoEdit(amount = 0.2f).paint(), "sin filtro, la intensidad no es nada")
        val e = dos.dress(0) { it.copy(color = vivo.copy(turns = 1)) }; assertEquals(vivo, e.clips[0].color); assertNull(e.clips[1].color); assertNull(e.dress(0) { it.copy(color = PhotoEdit()) }.clips[0].color); assertEquals(vivo, e.colorAll(0).clips[1].color); assertEquals(dos, e.colorAll(1))
        assertEquals(listOf(vivo, vivo), e.split(4 * S) { 8_000 }!!.clips.take(2).map { it.color }); assertNull(e.frameAll(0).clips[1].color); assertNull(e.soundAll(0).clips[1].color)
        val q = VideoPlan.of(e, listOf(a))!!; assertEquals(listOf(vivo, null), q.parts.map { it.color }); assertTrue(q.sameCuts(VideoPlan.of(dos, listOf(a))!!)); assertEquals(VideoPlan.of(dos, listOf(a)), q.bare())
    }

    @Test fun seGuardaCorto() {
        val e = p.edit.dress(0) { it.copy(color = vivo) }; VideoProjects.save(p.copy(history = VideoHistory(listOf(p.edit, e), 1))).getOrThrow(); assertEquals(e, VideoProjects.load(p.id).project!!.edit); val j = File(VideoProjects.dir(p.id), "proyecto.json"); assertTrue("straighten" !in j.readText() && "vivo" in j.readText())
        // Un proyecto de antes se abre igual; uno con un color que no se entiende no se toca.
        val bien = j.readText(); j.writeText(bien.replace(Regex(",\"color\":(null|\"(\\\\.|[^\"])*\")"), "")); assertTrue("\"color\"" !in j.readText()); assertNull(VideoProjects.load(p.id).project!!.edit.clips[0].color)
        val mal = bien.replace("BLUE", "OTRO"); assertTrue(mal != bien); j.writeText(mal); VideoProjects.load(p.id).let { assertNull(it.project); assertTrue("no se ha tocado" in it.problem!!) }; assertEquals(mal, j.readText())
        // Lo imposible se corrige al leer.
        assertEquals(PhotoEdit(exposure = 2f), dos.copy(clips = dos.clips.map { it.copy(color = PhotoEdit(exposure = 9f, filter = "no-existe", turns = 2)) }).sane(listOf(a)).clips[0].color)
    }

    private fun en(s: Screen = Screen.VideoProject(p.id), w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { hay(tag) }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag); if (!hay("editor-panel") || tag.startsWith("editor-des") || tag == "editor-rehacer") return n;
        // Las filas que se deslizan a los lados: primero se baja hasta ellas.
        baja(tag)
        runCatching { n.performScrollTo() }; waitForIdle(); return n
    }
    private fun SkikoComposeUiTest.baja(tag: String) { if (!hay(tag)) return; val panel = onNodeWithTag("editor-panel"); val c = panel.fetchSemanticsNode().boundsInRoot; val n = onNodeWithTag(tag).fetchSemanticsNode(); val y = n.positionInRoot.y; val d = if (y < c.top) y - c.top else (y + n.size.height - c.bottom).coerceAtLeast(0f); if (d != 0f) runCatching { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, d) } }; waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.pon(tag: String, t: Number) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.ve(t: Long) = pon("video-linea", t)
    private fun SkikoComposeUiTest.estado() = onNodeWithTag("video-linea").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private val g get() = VideoProjects.load(p.id).project!!
    private val trozos get() = g.edit.clips.map { Triple(it.id, it.from, it.to) }
    private val c0 get() = g.edit.clips[0]
    private fun SkikoComposeUiTest.grupo(t: String) { onNodeWithTag("editor-grupo-$t").performClick(); waitForIdle() }

    // --- Pantallas ---
    @Test fun filtrosEnUnTrozo() = en {
        grupo("color"); espera("editor-filtro-vivo"); waitUntil(timeoutMillis = 15_000) { f.pedidas.any { it.first == c0.file } }; toca("video-reproducir"); val n = f.t.planes.size; toca("editor-filtro-vivo"); assertEquals(PhotoEdit(filter = "vivo"), c0.color); assertNull(g.edit.clips[1].color); assertTrue(f.t.suena, "sin parar"); assertEquals(n, f.t.planes.size); assertEquals(c0.color, f.t.aspectos.last().parts[0].color)
        pon("editor-intensidad", 0.5f); assertTrue(c0.color!!.amount < 1f); toca("video-color-todos"); assertEquals(c0.color, g.edit.clips[1].color); lleva("video-color-todos").assertIsNotEnabled(); toca("editor-filtro-ninguno"); assertNull(c0.color); assertTrue(g.edit.clips[1].color != null)
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals("vivo", c0.color!!.filter); assertEquals("vivo", f.t.aspectos.last().parts[0].color!!.filter)
    }

    @Test fun ajustesFinos() = en {
        grupo("color"); toca("video-color-color"); assertTrue(!hay("editor-color-raw")); pon("editor-color", 1f); assertTrue(c0.color!!.exposure > 0f); assertTrue(hay("video-linea")); toca("editor-color-curves"); assertTrue(!hay("video-linea"), "la curva necesita sitio"); toca("video-color-filters"); assertTrue(hay("video-linea"), "solo con la curva delante"); toca("video-color-color"); toca("editor-color-basic"); assertTrue(hay("video-linea")); toca("editor-restablecer-color"); assertNull(c0.color)
    }

    @Test fun verloSinColor() = en {
        grupo("color"); assertTrue(!hay("video-color-comparar")); toca("editor-filtro-byn"); val n = g.history.states.size; toca("video-color-comparar"); assertNull(f.t.aspectos.last().parts[0].color); assertEquals("byn", c0.color!!.filter); assertEquals(n, g.history.states.size, "comparar no es un cambio"); toca("video-color-comparar"); assertEquals("byn", f.t.aspectos.last().parts[0].color!!.filter)
        // Tocar algo, o irse a otro grupo, vuelve a enseñarlo como queda.
        toca("video-color-comparar"); pon("editor-intensidad", 0.5f); assertTrue(f.t.aspectos.last().parts[0].color != null); toca("video-color-comparar"); grupo("montaje"); assertTrue(f.t.aspectos.last().parts[0].color != null)
        grupo("color"); toca("video-color-comparar"); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(1f, f.t.aspectos.last().parts[0].color!!.amount); toca("video-color-comparar"); grupo("montaje"); toca("video-duplicar"); assertTrue(f.t.planes.last().first.parts[0].color != null)
        // También si se va a exportar por el aviso de arriba.
        grupo("exportar"); toca("editor-a-fotos"); espera("editor-exportada"); grupo("color"); toca("video-color-comparar"); assertNull(f.t.aspectos.last().parts[0].color); onNodeWithTag("editor-resultado-ver").performClick(); waitForIdle(); assertEquals("byn", f.t.aspectos.last().parts[0].color?.filter); f.exportados.clear()
        // Y lo exportado lleva su color, se esté viendo como se esté viendo.
        grupo("color"); toca("video-color-comparar"); grupo("exportar"); toca("editor-a-fotos"); waitUntil(timeoutMillis = 15_000) { f.exportados.isNotEmpty() }; espera("editor-exportada"); assertEquals(listOf("byn", "byn", null), f.exportados.single().parts.map { it.color?.filter })
    }

    @Test fun misAjustesValenParaFotosYVideos() {
        PhotoLooks.add("De una foto", vivo.copy(detail = PhotoDetail(sharpen = 0.5f))).getOrThrow()
        en { grupo("color"); toca("video-color-looks"); assertTrue(hay("video-color-aparte")); val id = PhotoLooks.load().getOrThrow().single().id; toca("editor-ajustes-$id"); assertEquals(vivo, c0.color); toca("editor-ajustes-copiar"); assertEquals(vivo, PhotoLooks.copied.value); assertTrue("otro trozo" in texto("editor-ajustes-aviso")); lleva("editor-ajustes-pegar").assertIsNotEnabled(); ve(12 * S); toca("editor-ajustes-pegar"); assertEquals(vivo, g.edit.clips[1].color)
            toca("editor-ajustes-guardar"); onNodeWithTag("editor-ajustes-nombre").performTextInput("De un vídeo"); waitForIdle(); onNodeWithTag("editor-ajustes-nombre-ok").performClick(); waitForIdle(); assertEquals(vivo, PhotoLooks.load().getOrThrow().single { it.name == "De un vídeo" }.edit) }
    }

    /** El nombre se escribe con el vídeo en marcha: se guarda lo del trozo donde se pidió. */
    @Test fun seGuardaLoQueSePidio() = en {
        grupo("color"); toca("editor-filtro-vivo"); toca("video-color-looks"); toca("video-reproducir"); toca("editor-ajustes-guardar"); f.t.time(12 * S); waitForIdle(); onNodeWithTag("editor-ajustes-nombre").performTextInput("Mío"); waitForIdle()
        assertTrue("Trozo 2" in estado(), estado()); onNodeWithTag("editor-ajustes-nombre-ok").performClick(); waitForIdle(); assertEquals(PhotoEdit(filter = "vivo"), PhotoLooks.load().getOrThrow().single().edit)
    }

    /** Tocar algo con la comparación puesta la quita ya, sin esperar a soltar. */
    @Test fun tocarQuitaLaComparacion() {
        val d = VideoDesk(p, null); d.tune { it.copy(color = vivo) }; d.settle(); d.compare(true); assertNull(f.t.aspectos.last().parts[0].color)
        d.trimTo(0, false, 10 * S); assertTrue(!d.bare); assertEquals(vivo, f.t.planes.last().first.parts.single().color); d.settle(); assertEquals(vivo, f.t.planes.last().first.parts[0].color, "soltado donde estaba")
        d.compare(true); d.tune { it.copy(color = vivo.copy(exposure = 1f)) }; assertTrue(!d.bare); assertEquals(1f, f.t.aspectos.last().parts[0].color!!.exposure); d.settle(); d.release()
    }

    /** Unos ajustes sin color ni filtro no se pueden poner a un vídeo: solo quitarían lo que hay. */
    @Test fun losDeSoloFotos() {
        val id = PhotoLooks.add("Viñeta", PhotoEdit(detail = PhotoDetail(vignette = -0.5f))).getOrThrow().single().id; PhotoLooks.copy(PhotoEdit(detail = PhotoDetail(vignette = -0.5f)))
        val mezcla = PhotoLooks.load().getOrThrow().single().copy(id = id + 1, edit = vivo.copy(detail = PhotoDetail(sharpen = 1f))); assertEquals(listOf("${id + 1}" to vivo), lookSamples(PhotoLooks.load().getOrThrow() + mezcla) { it.paint() ?: PhotoEdit() }, "la muestra enseña lo que se va a poner")
        en { grupo("color"); toca("video-color-looks"); val n = lleva("editor-ajustes-$id"); n.assertIsNotEnabled(); n.assertIsNotSelected(); onNodeWithText("Solo para fotos", useUnmergedTree = true).assertExists()
            toca("video-color-filters"); toca("editor-filtro-vivo"); toca("video-color-looks"); lleva("editor-ajustes-pegar").assertIsNotEnabled(); toca("editor-ajustes-$id"); assertEquals("vivo", c0.color?.filter) }
    }

    /** Un tinte que pasa por cero sin soltar no pierde su tono; al soltar en cero, no queda nada. */
    @Test fun elTinteNoPierdeSuTono() {
        fun tinte(v: Float): (VideoClip) -> VideoClip = { c -> val e = c.color ?: PhotoEdit(); c.copy(color = e.copy(tone = e.tone.copy(inShadows = e.tone.inShadows.copy(amount = v)))) }
        val d = VideoDesk(p, null); d.tune { it.copy(color = PhotoEdit(tone = PhotoTone(inShadows = ToneTint(220f, 0.6f)))) }; d.settle(); d.tune(tinte(0f)); assertNull(f.t.aspectos.last().parts[0].color, "al motor va recortado"); d.tune(tinte(0.3f)); d.settle(); assertEquals(ToneTint(220f, 0.3f), d.edit.clips[0].color!!.tone.inShadows)
        d.tune(tinte(0f)); d.settle(); assertNull(d.edit.clips[0].color); d.release()
    }

    /** Donde no se puede pintar no se ofrece. */
    @Test fun sinPintorNoHayColor() { VideoEngine.painter = false; en { assertTrue(!hay("editor-grupo-color") && hay("editor-grupo-encuadre")) } }

    /** Las muestras son de un fotograma del trozo que se ve, y no se repiten al moverse por él. */
    @Test fun lasMuestras() = en {
        ve(12 * S); grupo("color"); val b = p.sources[1].file; waitUntil(timeoutMillis = 15_000) { f.pedidas.any { it == b to 2 * S } }; waitForIdle(); Thread.sleep(800); waitForIdle(); val n = f.muestras.get(); ve(13 * S); Thread.sleep(500); waitForIdle(); assertEquals(n, f.muestras.get()); ve(3 * S); waitUntil(timeoutMillis = 15_000) { f.muestras.get() > n }
    }

    @Test fun cabeYSeCaptura() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val mal = mutableListOf<String>(); PhotoLooks.add("Atardecer cálido", vivo).getOrThrow(); PhotoLooks.add("Solo viñeta oscura", PhotoEdit(detail = PhotoDetail(vignette = -0.5f))).getOrThrow()
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(1200); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun SkikoComposeUiTest.mira(n: String, t: String) { val r = onRoot().fetchSemanticsNode().size; val c = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > r.width + 1 || c.bottom > r.height + 1 || c.height < 44 * 2 - 1 || c.width < 44 * 2 - 1) mal += "$n $t $c" }
        for ((w, alto) in listOf(320 to 568, 430 to 932, 844 to 390)) for (l in listOf(1f, 1.5f, 2f)) en(w = w, alto = alto, letra = l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; grupo("color"); foto("video_color_filtros_$n"); for (t in listOf("montaje", "velocidad", "sonido", "encuadre", "color", "exportar")) mira(n, "editor-grupo-$t"); if (w < 800) toca("editor-filtro-vivo") else onNodeWithTag("editor-filtro-vivo").performSemanticsAction(SemanticsActions.OnClick)
            if (w < 800) for (x in listOf("video-color-looks", "video-color-comparar", "editor-filtro-vivo")) { lleva(x); mira(n, x) }; onNodeWithTag("video-color-color").performSemanticsAction(SemanticsActions.OnClick); foto("video_color_ajustar_$n"); onNodeWithTag("editor-color-curves").performSemanticsAction(SemanticsActions.OnClick); foto("video_color_curva_$n"); onNodeWithTag("video-color-looks").performSemanticsAction(SemanticsActions.OnClick); foto("video_color_mis_$n") }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { grupo("color"); foto("video_color_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
