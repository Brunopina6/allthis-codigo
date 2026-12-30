package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.*
import com.allthis.ios.ui.CaptionFiles
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Bloque 4s: escribir, corregir y colocar los subtítulos, y abrirlos y sacarlos en un archivo. Textos inventados. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SubtitulosPantallaTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-subtitulos").toFile().path); VideoEngine.fake = f; p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0)), "Mi viaje/2026", 1000).first.getOrThrow() }
    @After fun luego() { VideoEngine.fake = null; FileIo.picked = emptyList(); FileIo.slowPick = null; FileIo.sharedBytes = null }
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private fun va() = g.shownCaptions.joinToString(" ") { "${it.text.replace('\n', '+')}${it.from * 10 / S}-${it.to * 10 / S}" }
    private fun con(vararg l: Triple<Int, Int, String>) { p = p.copy(history = VideoHistory(listOf(p.edit.copy(captions = null).withCues(l.map { (a, b, t) -> SubtitleCue(a * S, b * S, t) }).first))); VideoProjects.save(p).getOrThrow() }
    private fun texto(t: String, nombre: String = "subtitulos.srt") = File(AppDisk.temp(), "elegido-${System.nanoTime()}/$nombre").also { it.parentFile.mkdirs(); it.writeText(t) }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store(); setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.baja(tag: String) { if (!hay(tag) || !hay("editor-panel")) return; val panel = onNodeWithTag("editor-panel"); val c = panel.fetchSemanticsNode().boundsInRoot; val n = onNodeWithTag(tag).fetchSemanticsNode(); val y = n.positionInRoot.y; val d = if (y < c.top) y - c.top else (y + n.size.height - c.bottom).coerceAtLeast(0f); if (d != 0f) runCatching { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, d) } }; waitForIdle() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        acercaA(tag); val n = onNodeWithTag(tag); if (tag.startsWith("editor-des") || tag.startsWith("editor-re")) return n; 
        // Las filas que se deslizan a los lados: primero se baja hasta ellas.
        baja(tag)
        runCatching { n.performScrollTo() }; waitForIdle(); return n
    }
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; if (hay("editor-panel") && runCatching { n.assertIsDisplayed() }.isFailure) lleva(t); n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.puede(t: String) = SemanticsProperties.Disabled !in onNodeWithTag(t).fetchSemanticsNode().config && onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription) != "No disponible"
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config.let { c -> (c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString() }
    private fun SkikoComposeUiTest.suena(t: Long) { runOnIdle { f.t.time(t) }; waitForIdle() }

    @Test fun escribirSeguidoYDeshacer() = en {
        toca("editor-grupo-subtitulos"); assertTrue(!hay("video-pista-subtitulos")); va(2 * S); toca("subtitulo-escribir"); assertTrue(!puede("subtitulo-listo") && !puede("subtitulo-siguiente"))
        onNodeWithTag("subtitulo-texto").performTextInput("Hola"); toca("subtitulo-siguiente"); assertEquals("Hola20-40", va()); assertTrue(hay("subtitulo-texto")); assertEquals("De 4 segundos a 6 segundos", onNodeWithTag("subtitulo-tiempo").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first())
        onNodeWithTag("subtitulo-texto").performTextInput("¿Qué tal?"); toca("subtitulo-listo"); assertEquals("Hola20-40 ¿Qué tal?40-60", va()); assertTrue(!hay("subtitulo-texto") && hay("video-pista-subtitulos") && hay("subtitulo-corregir")); assertEquals("Subtítulo: ¿Qué tal?", dice("video-subtitulo"))
        toca("editor-deshacer"); assertEquals("Hola20-40", va()); assertTrue(!hay("subtitulo-corregir")); toca("editor-deshacer"); assertNull(g.captions); toca("editor-rehacer"); assertEquals("Hola20-40", va())
        // Donde ya hay uno, se corrige ese.
        va(3 * S); assertTrue("Corregir el subtítulo que se ve" in dice("subtitulo-escribir")); toca("subtitulo-escribir"); onNodeWithTag("subtitulo-texto").performTextReplacement("Buenas"); toca("subtitulo-listo"); assertEquals("Buenas20-40", va())
        // Uno largo dura lo que se tarda en leerlo.
        va(8 * S); toca("editor-atras"); toca("editor-grupo-subtitulos"); toca("subtitulo-escribir"); onNodeWithTag("subtitulo-texto").performTextInput("a".repeat(45)); toca("subtitulo-listo"); assertEquals(3 * S, g.shownCaptions[1].let { it.to - it.from })
    }

    @Test fun volverAOirEseTrozo() { con(Triple(2, 4, "Uno"), Triple(6, 8, "Dos")); en {
        toca("editor-grupo-subtitulos"); toca("subtitulos-lista"); toca("subtitulo-fila-1"); toca("subtitulo-fila-corregir"); toca("subtitulo-oir"); assertTrue(f.t.suena); assertEquals(2 * S, f.t.sitios.last()); suena(3 * S); assertTrue(f.t.suena); suena(4 * S); assertTrue(!f.t.suena, "se para al acabar"); assertEquals(2 * S, f.t.sitios.last())
        // Corrigiendo, el siguiente es el que venga, aunque haya un hueco.
        toca("subtitulo-siguiente"); assertEquals("Uno20-40 Dos60-80", va()); onNodeWithTag("subtitulo-texto").assert(hasText("Dos")); toca("subtitulo-oir"); toca("subtitulo-cancelar"); assertTrue(!f.t.suena)
    } }

    /** Pasar al siguiente mientras suena no devuelve el vídeo al de antes; y con el último fotograma no se pone a sonar todo. */
    @Test fun siguienteMientrasSuena() { con(Triple(2, 4, "Uno"), Triple(6, 8, "Dos")); en {
        toca("editor-grupo-subtitulos"); toca("subtitulos-lista"); toca("subtitulo-fila-1"); toca("subtitulo-fila-corregir"); toca("subtitulo-oir"); suena(3 * S); toca("subtitulo-siguiente"); waitForIdle(); assertTrue(!f.t.suena); assertEquals(6 * S, f.t.sitios.last()); toca("subtitulo-listo"); assertEquals("Subtítulo: Dos", dice("video-subtitulo"))
    } }

    /** Un bloqueo con el selector de archivos abierto: lo elegido entra al desbloquear. */
    @Test fun elArchivoLlegaBloqueada() { con(Triple(1, 2, "Antes")); var llega: (() -> Unit)? = null; FileIo.slowPick = { llega = it }; val a = texto("1\n00:00:01,000 --> 00:00:02,000\nUno\n"); FileIo.picked = listOf(a.path)
        val b = Biometrics; val antes = b.available; b.available = "Face ID"; b.succeed = true
        try { runSkikoComposeUiTest(Size(390f, 844f), Density(1f)) { val store = Store().apply { update { it.copy(animationsOn = false, lockOn = true, lockAfterSeconds = 0) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle()
            toca("editor-grupo-subtitulos"); toca("subtitulos-archivo"); toca("subtitulos-abrir"); b.succeed = false; runOnIdle { b.background!!() }; waitForIdle(); assertTrue(hay("bloqueo"))
            runOnIdle { llega!!() }; waitUntil(timeoutMillis = 5_000) { !a.exists() }; waitForIdle(); assertTrue(!hay("subtitulos-si")); b.succeed = true; runOnIdle { b.foreground!!() }; waitForIdle()
            waitUntil(timeoutMillis = 5_000) { hay("subtitulos-si") }; toca("subtitulos-si"); assertEquals("Uno10-20", va()) } } finally { b.available = antes; b.succeed = true } }

    @Test fun laLista() { con(Triple(1, 3, "Hola amigo"), Triple(4, 6, "B"), Triple(9, 11, "C")); en {
        toca("editor-grupo-subtitulos"); toca("subtitulos-lista"); assertEquals("3 subtítulos", dice("subtitulos-cuantos")); assertEquals("Subtítulo 1 de 3, de 1 segundo a 3 segundos: Hola amigo", dice("subtitulo-fila-1").substringBefore(", 0:")); assertTrue(!hay("subtitulo-fila-quitar"))
        toca("subtitulo-fila-1"); assertEquals("Subtítulo: Hola amigo", dice("video-subtitulo")); toca("subtitulo-fila-dividir"); assertEquals("Hola10-18 amigo18-30 B40-60 C90-110", va(), "sin ir a un momento, el tiempo va con las letras"); toca("subtitulo-fila-juntar"); assertEquals("Hola+amigo10-30 B40-60 C90-110", va())
        toca("subtitulo-fila-2"); assertTrue(!puede("subtitulo-fila-dividir")); toca("subtitulo-fila-quitar"); assertEquals("Hola+amigo10-30 C90-110", va()); toca("subtitulo-fila-3"); assertTrue(!puede("subtitulo-fila-juntar"))
    } }

    /** Con el dedo en su fila y con los mandos: lo mismo. */
    @Test fun moverloYRecortarlo() { con(Triple(2, 4, "A"), Triple(7, 9, "B")); en {
        va(3 * S); assertTrue(hay("video-pista-subtitulos"), "se ve también desde el principio"); onNodeWithTag("video-pista-subtitulos").performTouchInput { click(center) }; waitForIdle(); assertTrue(hay("subtitulo-corregir"), "tocarla lo elige y lleva a sus herramientas")
        onNodeWithTag("video-pista-subtitulos").performTouchInput { down(center); advanceEventTime(700); repeat(5) { moveBy(Offset(12f, 0f)) }; up() }; waitForIdle(); val s = g.shownCaptions.first(); assertTrue(s.from > 2 * S && s.to - s.from == 2 * S && s.to <= 7 * S, va()); toca("editor-deshacer"); assertEquals("A20-40 B70-90", va())
        toca("subtitulo-cuando"); pon("subtitulo-desaparece", 5f * S); assertEquals("A20-50 B70-90", va()); pon("subtitulo-aparece", 0f); assertEquals("A0-50 B70-90", va()); pon("subtitulo-desaparece", 99f * S); assertEquals("A0-70 B70-90", va(), "no pisa al siguiente"); va(4 * S); toca("subtitulo-acabar"); assertEquals("A0-40 B70-90", va()); va(S); toca("subtitulo-empezar"); assertEquals("A10-40 B70-90", va())
    } }

    @Test fun comoSeVen() { en { toca("editor-grupo-subtitulos"); assertTrue(!puede("subtitulos-estilo")) }; con(Triple(0, 4, "A")); en {
        toca("editor-grupo-subtitulos"); toca("subtitulos-estilo"); toca("subtitulos-sitio-top"); toca("subtitulos-fondo-edge"); toca("subtitulos-negrita"); pon("subtitulos-tamano", 0.1f); toca("subtitulos-color-negro"); val s = g.captions!!.style
        assertEquals(CaptionPlace.TOP to CaptionBack.EDGE, s.place to s.back); assertTrue(!s.bold && s.size == 0.1f && s.ink != 0xFFFFFFFF, "$s"); repeat(5) { toca("editor-deshacer") }; assertEquals(CaptionStyle(), g.captions!!.style)
    } }

    @Test fun abrirUnArchivo() { en {
        toca("editor-grupo-subtitulos"); toca("subtitulos-archivo"); assertTrue(!puede("subtitulos-sacar-srt")); fun abre(a: File) { FileIo.picked = listOf(a.path); toca("subtitulos-abrir"); waitUntil(timeoutMillis = 10_000) { !a.exists() }; waitUntil(timeoutMillis = 10_000) { hay("subtitulos-aviso") || hay("subtitulos-si") }; waitForIdle() }
        abre(texto("1\n00:00:01,000 --> 00:00:02,000\nUno\n\n2\n00:00:03,000 --> 00:00:05,000\nDos\n\n3\n00:01:00,000 --> 00:01:05,000\nTarde\n")); assertEquals("Uno10-20 Dos30-50", va()); assertEquals("Puestos 2 subtítulos. 1 no se ha puesto: empieza cuando el vídeo ya ha acabado.", dice("subtitulos-aviso"))
        // Otro, en vez de los que hay: se pregunta.
        abre(texto("WEBVTT\n\n00:02.000 --> 00:04.000\nOtro\n", "b.vtt")); assertEquals("Uno10-20 Dos30-50", va()); toca("subtitulos-no"); assertEquals("Uno10-20 Dos30-50", va()); abre(texto("WEBVTT\n\n00:02.000 --> 00:04.000\nOtro\n", "b.vtt")); toca("subtitulos-si"); assertEquals("Otro20-40", va())
        // Lo que no vale no cambia nada, y se dice.
        abre(texto("Querido diario")); assertTrue("no hay subtítulos" in dice("subtitulos-aviso")); assertEquals("Otro20-40", va()); val grande = texto("x"); java.io.RandomAccessFile(grande, "rw").use { it.setLength(6_000_000) }; abre(grande); assertTrue("demasiado grande" in dice("subtitulos-aviso")); toca("editor-deshacer"); assertEquals("Uno10-20 Dos30-50", va())
        toca("subtitulos-quitar-todos"); toca("subtitulos-no"); assertNotNull(g.captions); toca("subtitulos-quitar-todos"); toca("subtitulos-si"); assertNull(g.captions); toca("editor-deshacer"); assertEquals("Uno10-20 Dos30-50", va())
    } }

    /** Si se cierra el editor con el selector abierto, la copia se borra y no se cambia nada. */
    @Test fun elArchivoLlegaTarde() { var llega: (() -> Unit)? = null; FileIo.slowPick = { llega = it }; val a = texto("1\n00:00:01,000 --> 00:00:02,000\nUno\n"); FileIo.picked = listOf(a.path)
        en { toca("editor-grupo-subtitulos"); toca("subtitulos-archivo"); toca("subtitulos-abrir"); toca("editor-listo"); toca("editor-atras"); toca("editor-volver"); assertTrue(!hay("video-linea")); runOnIdle { llega!!() }; waitUntil(timeoutMillis = 5_000) { !a.exists() }; assertNull(g.captions) } }

    @Test fun sacarlos() { con(Triple(1, 2, "Uno & dos"), Triple(3, 5, "Tres")); en {
        toca("editor-grupo-subtitulos"); toca("subtitulos-archivo"); fun saca(k: String): Pair<String, String> { toca("subtitulos-sacar-$k"); return FileIo.sharedBytes!!.let { it.first to it.second.decodeToString() } }
        val (n, srt) = saca("srt"); assertEquals("Mi viaje-2026.srt", n); assertTrue(srt.startsWith("1\r\n00:00:01,000 --> 00:00:02,000\r\nUno & dos\r\n")); assertEquals(g.cues, Subtitles.read(srt)!!.cues); assertEquals(g.cues, Subtitles.read(saca("vtt").second)!!.cues); assertEquals("Uno & dos\nTres\n", saca("txt").second)
    } }

    @Test fun loQueSeDiceAlAbrir() {
        fun l(n: Int) = List(n) { SubtitleCue(it * S, it * S + S, "x") }
        assertEquals("Puesto 1 subtítulo.", CaptionFiles.told(SubtitleFile(l(1)), 0)); assertEquals("No se ha puesto ninguno: todos empiezan cuando el vídeo ya ha acabado.", CaptionFiles.told(SubtitleFile(l(3)), 3))
        assertEquals("Puestos 4 subtítulos. 2 no se han puesto: empiezan cuando el vídeo ya ha acabado. 1 no se entendía. 2 pisaban a otros y se han ajustado. 1 era demasiado largo y se ha cortado. 7 no cabían: el tope es 1000.", CaptionFiles.told(SubtitleFile(l(6), 1, 2, 1, 7), 2)) }

    /** Al quitar un trozo se dice lo que se va con él. */
    @Test fun seVanConSuTrozo() { con(Triple(1, 2, "A"), Triple(3, 4, "B"), Triple(12, 13, "C")); en { toca("editor-grupo-montaje"); toca("video-quitar"); assertEquals("C20-30", va()); assertTrue("las 2 cosas" in dice("video-capas-idas")) } }

    /** Con mil, la fila solo lleva los de alrededor, y la lista los enseña todos. */
    @Test fun conMil() { p = p.copy(history = VideoHistory(listOf(p.edit.withCues(List(1000) { SubtitleCue(it * 3800L, it * 3800L + 3800, "Número $it") }).first))); VideoProjects.save(p).getOrThrow(); en {
        fun barras() = (1..1000).count { hay("video-subtitulo-$it") }
        toca("editor-grupo-subtitulos"); assertTrue(barras() in 100..400); va(8 * S); assertTrue(hay("video-subtitulo-505")); assertTrue(!hay("video-subtitulo-1")); assertTrue(!puede("subtitulo-escribir") || "Corregir" in dice("subtitulo-escribir"))
        toca("subtitulos-lista"); assertTrue(hay("subtitulo-fila-505"), "se abre por donde va el vídeo"); onNodeWithTag("editor-panel").performScrollToIndex(0); waitForIdle(); assertEquals("1000 subtítulos", dice("subtitulos-cuantos")); onNodeWithTag("editor-panel").performScrollToIndex(900); waitForIdle(); assertTrue(hay("subtitulo-fila-900"))
    } }

    /** Todo cabe y se lee, también con letra grande. */
    @Test fun capturas() {
        for ((n, w, h, l) in listOf(listOf("subs_320", 320, 568, 1f), listOf("subs_320_200", 320, 568, 2f), listOf("subs_430", 430, 932, 1f), listOf("subs_430_200", 430, 932, 2f), listOf("subs_ancho", 844, 390, 1f))) { con(Triple(1, 3, "Hola, esto es una prueba"), Triple(3, 5, "Y esto, otra algo más larga para ver dos líneas"), Triple(8, 10, "Fin")); en(w as Int, h as Int, l as Float, 2f) {
            fun foto(t: String) { waitForIdle(); if (System.getenv("SIN_CAPTURAS") == null) File(out, "${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            va(4 * S); foto("inicio"); toca("editor-grupo-subtitulos"); foto("fila"); toca("subtitulos-lista"); toca("subtitulo-fila-2"); foto("lista"); onNodeWithTag("subtitulo-fila-quitar").assertExists(); toca("editor-listo"); foto("elegido"); toca("subtitulo-cuando"); foto("cuando"); toca("editor-listo"); toca("subtitulos-estilo"); foto("estilo"); toca("editor-listo"); toca("subtitulos-archivo"); foto("archivo"); toca("editor-listo"); toca("subtitulo-corregir"); onNodeWithTag("subtitulo-siguiente").performScrollTo().assertIsDisplayed(); onNodeWithTag("subtitulo-listo").assertIsDisplayed()
            if (System.getenv("SIN_CAPTURAS") == null) { val r = onAllNodes(isRoot()); File(out, "${n}_escribir.png").writeBytes(Image.makeFromBitmap(r[r.fetchSemanticsNodes().lastIndex].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        } }
    }
}
