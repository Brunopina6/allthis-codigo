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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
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
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bloque 3a, editor de vídeo: las pantallas, con un motor ficticio. Reproducir y exportar de verdad solo se puede probar en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoPantallaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val f = VideoFicticio(); private lateinit var p: VideoProject

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-p").toFile().path); VideoEngine.fake = f; VideoPicker.choice = emptyList(); VideoPicker.error = null; VideoPicker.hold = false; MediaSave.refuse = null; MediaSave.saved.clear(); MediaSave.files.clear()
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, 1080, 1920, 25f, tono = 0.08f)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { VideoPicker.cancel(); PhotoExporter.forget(p.id); VideoShelf.say(null); VideoShelf.seen(); VideoEngine.fake = null }

    private fun en(s: Screen = Screen.VideoProject(p.id), w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { hay(tag) }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        acercaA(tag); val n = onNodeWithTag(tag); if (tag.startsWith("editor-des") || tag.startsWith("editor-re")) return n; runCatching { n.performScrollTo() }; waitForIdle(); return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag.also { acercaA(it) }).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.pon(tag: String, t: Long) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.ve(t: Long) = pon("video-linea", t)
    private fun SkikoComposeUiTest.estado() = onNodeWithTag("video-linea").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private val g get() = VideoProjects.load(p.id).project!!
    private val trozos get() = g.edit.clips.map { Triple(it.id, it.from, it.to) }

    @Test fun seVeYSeMueve() = en {
        assertEquals(1, f.tocadores.size); assertEquals(1920 to 1080, f.t.planes.single().first.let { it.width to it.height }); assertEquals("0:00,0 / 0:16,0", texto("video-tiempo")); assertTrue(estado().startsWith("Trozo 1 de 2")); lleva("video-corte-antes").assertIsNotEnabled(); onNodeWithTag("video-fotograma-antes").assertIsNotEnabled()
        toca("video-fotograma-despues"); assertEquals(8_000, f.t.sitios.last()); toca("video-corte-despues"); assertEquals(10 * S, f.t.sitios.last()); assertTrue(estado().startsWith("Trozo 2 de 2"), estado()); assertTrue("Trozo 2 de 2 · dura 0:06,0" in texto("video-trozo")); toca("video-fotograma-antes"); assertEquals(10 * S - 8_000, f.t.sitios.last()); assertTrue(estado().startsWith("Trozo 1"))
        toca("video-corte-antes"); assertEquals(0, f.t.sitios.last()); ve(4 * S + 1_234); assertEquals(4 * S, f.t.sitios.last(), "al principio del fotograma"); toca("video-corte-despues"); toca("video-corte-despues"); assertEquals(16 * S - 8_000, f.t.sitios.last(), "el último fotograma"); lleva("video-corte-despues").assertIsNotEnabled(); onNodeWithTag("video-fotograma-despues").assertIsNotEnabled()
        assertEquals(1, f.t.planes.size, "moverse no vuelve a preparar nada"); assertTrue(!g.history.canUndo)
    }

    @Test fun reproducirYParar() = en {
        toca("video-reproducir"); assertTrue(f.t.suena); runOnIdle { f.t.time(3 * S + 500) }; waitForIdle(); assertEquals("0:03,0 / 0:16,0", texto("video-tiempo")); toca("video-reproducir"); assertTrue(!f.t.suena); ve(0)
        // Acaba: al darle otra vez empieza desde el principio.
        toca("video-reproducir"); runOnIdle { f.t.time(16 * S - 9_000); f.t.end() }; waitForIdle(); onNodeWithTag("video-fotograma-despues").assertIsNotEnabled(); toca("video-reproducir"); assertEquals(0, f.t.sitios.last()); assertTrue(f.t.suena)
        // Lo que avise después de parar no mueve nada; cualquier cambio lo para.
        toca("video-reproducir"); runOnIdle { f.t.time(7 * S) }; waitForIdle(); assertTrue(texto("video-tiempo").startsWith("0:00,0")); toca("video-reproducir"); toca("video-duplicar"); assertTrue(!f.t.suena && hay("video-reproducir"))
        ve(0); toca("video-reproducir"); assertTrue(f.t.suena); runOnIdle { com.allthis.ios.data.Biometrics.background!!() }; waitForIdle(); assertTrue(!f.t.suena, "al salir de la app se para")
        // iOS lo ha parado a medias: sigue donde estaba.
        ve(0); toca("video-reproducir"); runOnIdle { f.t.time(2 * S); f.t.end() }; waitForIdle(); toca("video-reproducir"); assertTrue(texto("video-tiempo").startsWith("0:02,0")); assertTrue(f.t.suena)
    }

    /** Tras un bloqueo se vuelve a la misma pestaña. */
    @Test fun pestanaTrasElBloqueo() = runSkikoComposeUiTest(Size(390f, 844f)) {
        val b = com.allthis.ios.data.Biometrics; b.available = "Face ID"; b.succeed = true; val store = Store().apply { update { it.copy(animationsOn = false, lockOn = true, lockAfterSeconds = 0) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); fun puesta(t: String) = hay("editor-abierto-$t")
        irAlGrupo("encuadre"); b.succeed = false; runOnIdle { b.background!!() }; waitForIdle(); assertTrue(hay("bloqueo")); b.succeed = true; runOnIdle { b.foreground!!() }; waitForIdle(); assertTrue(puesta("encuadre"))
    }

    @Test fun siNoSePuedeVerSeReintenta() = en { runOnIdle { f.t.error("No se puede ver el montaje ahora.") }; waitForIdle(); val n = f.t.planes.size; assertTrue(hay("editor-vista-error")); onNodeWithText("Reintentar").performClick(); waitForIdle(); assertEquals(n + 1, f.t.planes.size); assertTrue(!hay("editor-vista-error")) }

    @Test fun lasHerramientasValenParaElTrozoQueSeVe() = en {
        lleva("video-dividir").assertIsNotEnabled(); lleva("video-mover-antes").assertIsNotEnabled(); ve(4 * S); toca("video-dividir"); assertEquals(listOf(Triple(1, 0L, 4 * S), Triple(3, 4 * S, 10 * S), Triple(2, 0L, 6 * S)), trozos); assertEquals(4 * S, f.t.planes.last().second); assertTrue(estado().startsWith("Trozo 2 de 3"))
        ve(6 * S); toca("video-empezar"); assertEquals(Triple(3, 6 * S, 10 * S), trozos[1]); assertEquals(4 * S, f.t.planes.last().second); ve(7 * S); toca("video-acabar"); assertEquals(Triple(3, 6 * S, 9 * S), trozos[1]); assertEquals(7 * S - 8_000, f.t.planes.last().second, "se queda en el último fotograma suyo")
        toca("video-mover-despues"); assertEquals(listOf(1, 2, 3), trozos.map { it.first }); assertTrue(estado().startsWith("Trozo 3 de 3"), "va con él"); lleva("video-mover-despues").assertIsNotEnabled(); toca("video-mover-antes"); assertEquals(listOf(1, 3, 2), trozos.map { it.first })
        toca("video-duplicar"); assertEquals(listOf(1, 3, 4, 2), trozos.map { it.first }); assertTrue(estado().startsWith("Trozo 3 de 4")); toca("video-quitar"); toca("video-quitar"); assertEquals(listOf(1, 3), trozos.map { it.first }); assertTrue(estado().startsWith("Trozo 2 de 2"))
        toca("video-quitar"); toca("video-quitar"); assertTrue(hay("video-sin-nada") && !hay("video-trozo")); for (t in listOf("video-quitar", "video-duplicar", "video-dividir", "video-mover-antes")) lleva(t).assertIsNotEnabled(); onNodeWithTag("video-reproducir").assertIsNotEnabled(); assertEquals(0, g.edit.clips.size)
        repeat(4) { onNodeWithTag("editor-deshacer").performClick(); waitForIdle() }; assertEquals(4, trozos.size); assertTrue("Trozo" in texto("video-trozo")); onNodeWithTag("editor-rehacer").performClick(); waitForIdle(); assertEquals(3, trozos.size)
    }

    @Test fun losDeslizadoresRecortanAlFotograma() = en {
        toca("video-principio-mas"); assertEquals(8_000, trozos[0].second); toca("video-principio-mas"); assertEquals(16_000, trozos[0].second); toca("video-principio-menos"); assertEquals(8_000, trozos[0].second); toca("video-final-menos"); assertEquals(10 * S - 8_000, trozos[0].third); assertEquals(5, g.history.states.size)
        // Mientras se arrastra se ve el archivo entero en el fotograma del borde; al soltar, el montaje otra vez.
        assertEquals(2, f.t.planes.last().first.parts.size); toca("video-principio-quitar"); assertEquals(0, trozos[0].second); toca("video-final-quitar"); assertEquals(10 * S, trozos[0].third); val solo = f.t.planes[f.t.planes.size - 2]; assertEquals(1, solo.first.parts.size); assertEquals(0L to 10 * S, solo.first.parts[0].let { it.from to it.to }); assertEquals(10 * S - 16_000, solo.second)
        ve(12 * S); toca("video-final-menos"); assertEquals(6 * S - 9_600, trozos[1].third, "cada uno con sus fotogramas"); assertTrue(estado().startsWith("Trozo 2"))
    }

    private fun SkikoComposeUiTest.linea(b: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) { onNodeWithTag("video-linea").performTouchInput(b); waitForIdle() }

    /** A 48 puntos por segundo y con el centro en 195. */
    @Test fun losDedosEnLaLinea() = en {
        val y = 50f; fun tiempo() = f.t.sitios.last()
        linea { down(Offset(300f, y)); moveBy(Offset(-20f, 0f)); repeat(12) { moveBy(Offset(-8f, 0f), 100) }; advanceEventTime(500); moveBy(Offset(0f, 0f), 100); up() }; assertTrue(abs(tiempo() - 2 * S) <= 8_000, "${tiempo()}"); assertEquals(1, f.t.planes.size)
        linea { click(Offset(195f + 48f, y)) }; assertTrue(abs(tiempo() - 3 * S) <= 8_000, "tocar lleva ahí: ${tiempo()}"); assertEquals(0, tiempo() % 8_000)
        // Con impulso sigue un poco, y nunca se sale.
        linea { down(Offset(300f, y)); repeat(6) { moveBy(Offset(-25f, 0f), 16) }; up() }; assertTrue(tiempo() > 6 * S, "${tiempo()}"); assertEquals(0, tiempo() % 8_000, "acaba en un fotograma"); linea { down(Offset(40f, y)); repeat(10) { moveBy(Offset(33f, 0f), 8) }; up() }; assertEquals(0, tiempo())
        // Desde el borde es el gesto de volver, y nada más.
        ve(8 * S); linea { down(Offset(12f, y)); repeat(4) { moveBy(Offset(15f, 0f), 50) }; up() }; assertEquals(8 * S, tiempo()); ve(0)
        // Reproduciendo, tocar para.
        toca("video-reproducir"); linea { click(Offset(300f, y)) }; assertTrue(!f.t.suena); assertEquals(0, tiempo())
    }

    @Test fun losBordesRecortan() = en { val y = 50f
        // Sin entrar en «Editar» los bordes no recortan: arrastrar desde ahí solo mueve.
        linea { down(Offset(198f, y)); moveBy(Offset(20f, 0f)); moveBy(Offset(28f, 0f)); up() }; assertTrue(!hay("video-queda")); assertEquals(1, g.history.states.size); irAlGrupo("montaje"); ve(0)
        // El borde izquierdo está en el centro: arrastrar 48 puntos quita un segundo. Es un solo paso.
        linea { down(Offset(198f, y)); moveBy(Offset(20f, 0f)); moveBy(Offset(14f, 0f)); moveBy(Offset(14f, 0f)) }; assertTrue(hay("video-queda")); assertEquals("Queda en 0:09,0", texto2("video-queda")); assertEquals(1, f.t.planes.last().first.parts.size); assertEquals(S, f.t.sitios.last()); assertTrue(!g.history.canUndo); runOnIdle { com.allthis.ios.data.Biometrics.background!!() }; waitForIdle(); assertTrue(g.history.canUndo, "al salir de la app se guarda lo recortado"); linea { up() }
        assertEquals(Triple(1, S, 10 * S), trozos[0]); assertEquals(2, g.history.states.size); assertTrue(!hay("video-queda")); assertEquals(2, f.t.planes.last().first.parts.size)
        // El derecho, alargándolo más allá del archivo: se queda en su final.
        toca("video-final-menos"); assertEquals(10 * S - 8_000, trozos[0].third); linea { down(Offset(196f, y)); moveBy(Offset(30f, 0f)); moveBy(Offset(60f, 0f)); up() }; assertEquals(10 * S, trozos[0].third)
        // Otro dedo que se queda puesto no mueve el borde.
        ve(0); val era = trozos[0]; linea { down(0, Offset(198f, y)); moveBy(0, Offset(20f, 0f)); moveBy(0, Offset(28f, 0f)); down(1, Offset(345f, y)); up(0); moveBy(1, Offset(-6f, 0f)); up(1) }; assertEquals(era.second + S, trozos[0].second); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); ve(0)
        // Tocar el borde sin arrastrar no recorta.
        val n = g.history.states.size; linea { click(Offset(196f, y)) }; assertEquals(n, g.history.states.size)
    }
    private fun SkikoComposeUiTest.texto2(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().let { n -> (n.config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString() ?: "") + n.children.joinToString("") { c -> c.config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString().orEmpty() } }

    @Test fun pellizcarAmpliaYLasMiniaturasLlegan() = en {
        waitUntil(timeoutMillis = 15_000) { f.pedidas.isNotEmpty() }; Thread.sleep(300); waitForIdle(); val antes = f.pedidas.toSet(); assertEquals(antes.size, f.pedidas.size, "ninguna dos veces"); assertTrue(antes.all { it.first == p.sources[0].file })
        linea { pinch(Offset(180f, 50f), Offset(170f, 50f), Offset(220f, 50f), Offset(370f, 50f)) }; waitUntil(timeoutMillis = 15_000) { f.pedidas.any { it !in antes } }; assertTrue(f.pedidas.map { it.second }.any { it % S != 0L }, "más de cerca, más juntas"); Thread.sleep(500); waitForIdle(); val ya = f.pedidas.size; repeat(6) { ve(it * S / 4); Thread.sleep(200); waitForIdle() }; assertEquals(f.pedidas.size, f.pedidas.toSet().size, "las que ya están no se vuelven a pedir ($ya)"); ve(0); assertTrue(!g.history.canUndo); assertTrue(texto("video-tiempo").startsWith("0:00,0"))
    }

    @Test fun anadirVaDetrasDelQueSeVe() {
        VideoPicker.choice = listOf(archivo(2.0), archivo(1.0)); VideoPicker.hold = true
        en { toca("video-anadir"); assertEquals("Trayendo 2 vídeos… Los que estén en iCloud tardan más.", texto("video-trayendo")); lleva("video-anadir").assertIsNotEnabled(); toca("video-duplicar"); runOnIdle { VideoPicker.deliver() }; waitUntil(timeoutMillis = 15_000) { trozos.size == 5 }; waitForIdle()
            // Se duplicó mientras llegaban: no se ha perdido.
            assertEquals(listOf(10 * S, 10 * S, 2 * S, S, 6 * S), g.edit.clips.map { it.length }); assertTrue(estado().startsWith("Trozo 3 de 5")); assertTrue(!hay("video-trayendo")); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(3, trozos.size); assertEquals(4, g.sources.size)
            VideoPicker.hold = false; VideoPicker.choice = listOf(roto()); toca("video-anadir-archivos"); espera("video-aviso-cerrar"); assertTrue("no puede leer" in texto("video-trayendo")); toca("video-aviso-cerrar"); assertTrue(!hay("video-trayendo"))
            VideoPicker.hold = true; VideoPicker.choice = listOf(archivo(2.0)); toca("video-anadir"); toca("video-cancelar"); assertTrue(!hay("video-trayendo")); assertEquals(3, trozos.size) }
        // Al volver a abrir, lo que ya no usa nadie sí se queda si rehacer lo alcanza.
        en { assertEquals(4, g.sources.size); toca("video-quitar"); assertEquals(4, g.sources.size) }; en { assertEquals(2, g.sources.size); assertEquals(3, File(VideoProjects.dir(p.id)).listFiles()!!.size) }
    }

    /** Se sale del editor mientras llegan: van al final del proyecto. */
    @Test fun loQueLlegaTardeNoSePierde() {
        VideoPicker.choice = listOf(archivo(2.0)); VideoPicker.hold = true; en { toca("video-anadir") }; en(Screen.VideoEditor) { assertTrue("a un proyecto" in texto("video-trayendo")); runOnIdle { VideoPicker.deliver() }; waitUntil(timeoutMillis = 15_000) { trozos.size == 3 }; assertEquals(2 * S, g.edit.clips.last().length) }
    }

    /** Mientras llegan se sigue montando y ya no caben todos: se dice, y no quedan copias sueltas. */
    @Test fun siYaNoCabenSeDice() {
        fun con(n: Int) { VideoProjects.save(p.copy(history = com.allthis.ios.data.VideoHistory(listOf(com.allthis.ios.data.VideoEdit(List(n) { VideoClip(it + 1, p.sources[it % 2].file, 0, S) }))))).getOrThrow() }
        fun copias() = File(VideoProjects.dir(p.id)).listFiles()!!.count { it.name.startsWith("video-") }
        con(197); VideoPicker.choice = listOf(archivo(2.0), archivo(1.0), archivo(1.0)); VideoPicker.hold = true
        en { toca("video-anadir"); toca("video-duplicar"); runOnIdle { VideoPicker.deliver() }; espera("video-aviso-cerrar"); assertEquals("Uno no se ha añadido: caben 200 trozos por proyecto.", texto("video-trayendo")); assertEquals(200, trozos.size); assertEquals(4, copias()) }
        VideoPicker.choice = listOf(archivo(2.0), archivo(1.0)); con(199); en { toca("video-anadir"); toca("video-duplicar"); runOnIdle { VideoPicker.deliver() }; espera("video-aviso-cerrar"); assertTrue("Uno no" in texto("video-trayendo")); assertEquals(200, trozos.size) }
        // Con el editor ya cerrado, igual.
        con(199); VideoPicker.choice = listOf(archivo(2.0)); en { toca("video-anadir"); toca("video-duplicar") }; val antes = copias(); en(Screen.VideoEditor) { runOnIdle { VideoPicker.deliver() }; waitUntil(timeoutMillis = 15_000) { !VideoShelf.state.value.busy }; assertEquals(200, trozos.size); assertEquals(antes, copias()); assertTrue("Uno no" in VideoShelf.state.value.note!!.second) }
    }

    /** Lo que usa una exportación en marcha no se quita al volver a abrir. */
    @Test fun exportandoNoSeQuitaNada() {
        val q = p.copy(history = com.allthis.ios.data.VideoHistory(listOf(p.edit.remove(1)))); VideoProjects.save(q).getOrThrow(); val paso = CountDownLatch(1); f.espera = { paso.await() }
        try { PhotoExporter.start(p.id, com.allthis.ios.data.VideoRequest(), kotlinx.coroutines.Dispatchers.Default, com.allthis.ios.data.VideoExport.words) { c, s -> com.allthis.ios.data.VideoExport.render(p, com.allthis.ios.data.VideoRequest(size = com.allthis.ios.data.VideoSize.P720), c, s) }; en { assertEquals(2, g.sources.size) } } finally { paso.countDown(); f.espera = null }
        val fin = System.nanoTime() + 15_000_000_000; while (PhotoExporter.busy && System.nanoTime() < fin) Thread.sleep(20); en { assertEquals(1, g.sources.size) }
    }

    /** Sin pantalla: lo que se ve mientras se recorta, y pasar de un borde a otro sin soltar. */
    @Test fun recortarPorUnLadoYPorElOtro() {
        val d = com.allthis.ios.ui.VideoDesk(p, null); d.seek(4 * S); d.trimTo(0, true, S); assertEquals(3 * S, d.seen, "el lado derecho se queda quieto"); assertEquals(4 * S, d.at); d.trimTo(0, true, 2 * S); assertEquals(2 * S, d.seen); assertTrue(!d.project.history.canUndo)
        d.trimTo(0, false, 9 * S); assertEquals(2 * S to 10 * S, trozos[0].let { it.second to it.third }); assertEquals(d.at, d.seen); d.settle(); assertEquals(2 * S to 9 * S, trozos[0].let { it.second to it.third }); assertEquals(3, g.history.states.size); assertEquals(7 * S - 8_000, d.at); d.release()
    }

    /** De entrada, los proyectos van en la copia del iPhone; dejarlos fuera se pregunta y no borra nada. */
    @Test fun laCopiaDelIPhone() {
        val d = com.allthis.ios.data.AppDisk; d.out.clear(); d.leaves = true
        try { en(Screen.VideoEditor) { fun pulsa(t: String) { onNodeWithTag(t).performClick(); waitForIdle() }
            fun baja(t: String) { onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasTestTag(t)); waitForIdle() }
            fun cambia() { baja("video-copia"); onNode(androidx.compose.ui.test.isToggleable()).performClick(); waitForIdle() }
            espera("video-proyecto-${p.id}"); baja("video-ocupan"); assertEquals("En total ocupan " + com.allthis.ios.data.SizeFormat.bytes(VideoProjects.bytes(p.id)), texto("video-ocupan")); val antes = File(VideoProjects.dir(p.id)).list()!!.sorted()
            cambia(); pulsa("video-copia-cancelar"); assertEquals(false, VideoProjects.leftOut()); cambia(); assertEquals(false, VideoProjects.leftOut(), "primero se pregunta"); pulsa("video-copia-fuera"); assertEquals(true, VideoProjects.leftOut()); assertEquals(setOf(VideoProjects.root()), d.out, "la carpeta, no otra cosa"); assertEquals(antes, File(VideoProjects.dir(p.id)).list()!!.sorted())
            // Volver a incluirlos no se pregunta. Si iOS no quiere, se dice y no se enseña lo que no es.
            cambia(); assertEquals(false, VideoProjects.leftOut()); d.leaves = false; cambia(); pulsa("video-copia-fuera"); assertEquals(false, VideoProjects.leftOut()); onNode(androidx.compose.ui.test.isToggleable()).assertIsOn(); baja("video-copia-no"); assertTrue(hay("video-copia-no")) }
        } finally { d.out.clear(); d.leaves = true }
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-n").toFile().path); assertEquals(null, VideoProjects.leftOut())
    }

    @Test fun quitarElUltimoLoCalla() = en { toca("video-quitar"); toca("video-reproducir"); assertTrue(f.t.suena); toca("video-quitar"); assertTrue(hay("video-sin-nada")); assertTrue(!f.t.suena) }

    /** Tras soltar con impulso, otro mando manda: ni se para lo que se reproduce ni se mueve lo que se acaba de elegir. */
    @Test fun elImpulsoNoPisaOtrosMandos() = en {
        fun lanza() { mainClock.autoAdvance = false; onNodeWithTag("video-linea").performTouchInput { down(Offset(300f, 50f)); repeat(6) { moveBy(Offset(-25f, 0f), 16) }; up() }; mainClock.advanceTimeBy(100) }
        fun sigue() { mainClock.advanceTimeBy(4000); mainClock.autoAdvance = true; waitForIdle() }
        fun pulsa(t: String) { onNodeWithTag(t).performSemanticsAction(SemanticsActions.OnClick) }
        lanza(); val n = f.t.sitios.size; mainClock.advanceTimeBy(100); assertTrue(f.t.sitios.size > n, "sigue solo"); pulsa("video-reproducir"); sigue(); assertTrue(f.t.suena); toca("video-reproducir"); ve(0)
        lanza(); val iba = f.t.sitios.last(); onNodeWithTag("video-linea").performTouchInput { click(Offset(300f, 50f)) }; sigue(); f.t.sitios.last().let { t -> assertTrue(abs(t - iba) < S, "se queda donde se para: $t, iba por $iba"); assertEquals(0, t % 8_000) }; ve(0)
        irAlGrupo("montaje"); lanza(); pulsa("video-corte-despues"); sigue(); assertEquals(10 * S, f.t.sitios.last()); ve(0)
        lanza(); pulsa("video-dividir"); val c = f.t.planes.last().second; sigue(); assertEquals(c, f.t.planes.last().second); assertTrue(texto("video-tiempo").startsWith(com.allthis.ios.data.VideoTime.text(c))); assertEquals(2, g.history.states.size)
    }

    /** Con fotogramas distintos, «Empezar aquí» conserva el que se ve, como «Dividir». */
    @Test fun empezarConservaElFotogramaQueSeVe() = en { ve(10 * S + 40 * 9_600 + 8_000); val k = f.t.sitios.last() - 10 * S; assertTrue(k % 9_600 > 4_800, "$k"); toca("video-empezar"); assertEquals(k / 9_600 * 9_600, trozos[1].second) }

    private fun rompe(): () -> Unit { val j = File(VideoProjects.dir(p.id), "proyecto.json"); j.delete(); File(j, "x").mkdirs(); return { j.deleteRecursively() } }
    @Test fun siNoSePuedeGuardarSeDice() {
        en { val arregla = rompe(); toca("video-duplicar"); assertTrue(hay("editor-sin-guardar")); VideoPicker.choice = listOf(archivo(2.0)); toca("video-anadir"); espera("video-aviso-cerrar"); assertTrue("no se puede guardar" in texto("video-trayendo")); assertEquals(emptyList(), File(VideoProjects.dir(p.id)).listFiles()!!.map { it.name }.filter { it.startsWith("video-") } - p.sources.map { it.file }.toSet(), "no deja copias sueltas")
            onNodeWithTag("editor-volver").performClick(); waitForIdle(); assertTrue(hay("editor-salir-reintentar")); arregla(); onNodeWithTag("editor-salir-reintentar").performClick(); waitForIdle(); assertEquals(3, trozos.size) }
        // La pantalla se cierra sola: al volver sigue ahí.
        var arregla = {}; en { arregla = rompe(); toca("video-quitar") }; en { assertTrue(hay("editor-sin-guardar")); assertTrue(estado().contains("de 2")); arregla(); onNodeWithTag("editor-guardar-otra-vez").performClick(); waitForIdle(); assertTrue(!hay("editor-sin-guardar")); assertEquals(2, trozos.size) }
        // Salir sin guardar vuelve a lo último guardado.
        en { val j = File(VideoProjects.dir(p.id), "proyecto.json"); val bien = j.readText(); val vuelve = rompe(); toca("video-quitar"); onNodeWithTag("editor-volver").performClick(); waitForIdle(); vuelve(); j.writeText(bien); onNodeWithTag("editor-salir-sin-guardar").performClick(); waitForIdle(); assertEquals(2, trozos.size) }; en { assertTrue(!hay("editor-sin-guardar")); assertEquals(2, trozos.size) }
    }

    @Test fun exportar() = en {
        irAlGrupo("exportar"); waitForIdle(); assertEquals("1920 × 1080 · 0:16,0 · 30 fotogramas por segundo", texto("editor-medidas")); assertTrue(!hay("video-linea"))
        toca("editor-a-fotos"); espera("editor-exportada"); assertTrue("Guardado en Fotos como un vídeo nuevo (1920 × 1080 · 0:16,0" in texto("editor-exportada"), texto("editor-exportada")); assertEquals(listOf(true), MediaSave.saved.map { it.second }); assertEquals(1, MediaSave.files.size, "por archivo, sin cargarlo en memoria"); assertTrue(!File(MediaSave.files[0]).exists())
        // Con un cambio, «guardado» daría a entender que lo lleva.
        irAlGrupo("montaje"); waitForIdle(); assertTrue(hay("editor-resultado")); toca("video-duplicar"); assertTrue(!hay("editor-resultado")); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); irAlGrupo("exportar"); waitForIdle(); assertTrue(!hay("editor-exportada"))
        val paso = CountDownLatch(1); f.espera = { paso.await() }; toca("editor-a-fotos"); espera("editor-cancelar"); waitUntil(timeoutMillis = 15_000) { f.exportados.size == 2 }; onNodeWithTag("editor-cancelar").performClick(); waitForIdle(); paso.countDown(); espera("editor-exportar-fallo"); f.espera = null; assertEquals(1, MediaSave.saved.size)
        f.falla = "El iPhone no ha podido."; waitUntil(timeoutMillis = 15_000) { !PhotoExporter.busy }; toca("editor-exportar-reintentar"); waitUntil(timeoutMillis = 15_000) { hay("editor-exportar-fallo") && "no ha podido" in texto("editor-exportar-fallo") }; irAlGrupo("montaje"); waitForIdle(); assertTrue("no ha podido" in texto("editor-resultado")); f.falla = null
    }

    @Test fun salirYVolverPorLaLista() = en(Screen.VideoEditor) {
        espera("video-proyecto-${p.id}"); toca("video-proyecto-${p.id}"); espera("video-linea"); toca("video-reproducir"); assertTrue(f.t.suena); onNodeWithTag("editor-volver").performClick(); waitForIdle(); assertTrue(f.t.soltado); espera("video-proyecto-${p.id}")
        VideoPicker.choice = listOf(archivo(2.0), roto()); toca("video-elegir"); espera("video-mensaje"); assertTrue(VideoPicker.choice.none { File(it).exists() }, "ni lo que no vale se queda en temporales"); assertTrue("Uno no se ha podido traer" in texto("video-mensaje")); waitUntil(timeoutMillis = 15_000) { VideoProjects.list().size == 2 }; assertTrue(!hay("video-linea"), "con algo que leer no se abre solo")
        VideoPicker.choice = listOf(archivo(2.0)); toca("video-archivos"); espera("video-linea"); assertTrue(estado().contains("Trozo 1 de 1")); assertEquals(3, VideoProjects.list().size); onNodeWithTag("editor-volver").performClick(); waitForIdle()
        espera("video-borrar-${p.id}"); onNodeWithTag("video-borrar-${p.id}").performScrollTo().performClick(); waitForIdle(); assertEquals(3, VideoProjects.list().size); onNodeWithTag("video-borrar-si").performClick(); waitUntil(timeoutMillis = 15_000) { VideoProjects.list().size == 2 }; waitUntil(timeoutMillis = 15_000) { !hay("video-proyecto-${p.id}") }
    }

    @Test fun estaEnHerramientasYEnElBuscador() {
        assertEquals(Screen.VideoEditor, IosAvailability.ready[OwnNodes.VIDEO]); assertTrue(OwnNodes.children(NodeIds.AREA_TOOLS).any { it.id == OwnNodes.VIDEO })
        listOf("editar vídeo", "cortar video", "montaje").forEach { q -> assertEquals("nodo:${OwnNodes.VIDEO}", GoTo.search(q, IosAvailability.ready.keys, emptyList()).first().key, q) }
    }

    /** Tocar un trozo lo elige y cambia la fila de abajo; volver deja otra vez todas. El gesto de volver va paso a paso. */
    @Test fun lasFilasYElGestoDeVolver() = en {
        assertTrue(hay("editor-grupo-montaje") && !hay("video-dividir") && !hay("editor-atras")); linea { click(Offset(300f, 50f)) }; assertTrue(hay("video-dividir") && hay("editor-atras")); toca("editor-atras"); assertTrue(hay("editor-grupo-montaje"))
        irAlGrupo("velocidad"); assertTrue(hay("editor-abierto-velocidad") && !hay("video-dividir")); toca("editor-listo"); assertTrue(!hay("editor-abierto-velocidad") && hay("video-dividir"))
        irAlGrupo("encuadre"); toca("video-completa"); assertTrue(!hay("video-linea") && !hay("editor-listo"))
        fun atras() { onRoot().performTouchInput { down(Offset(4f, 400f)); repeat(8) { moveBy(Offset(25f, 0f)) }; up() }; waitForIdle(); Thread.sleep(450) }
        atras(); assertTrue(hay("editor-abierto-encuadre"), "sale de pantalla completa"); atras(); assertTrue(!hay("editor-listo") && hay("video-dividir"), "cierra el panel"); atras(); assertTrue(hay("editor-grupo-montaje"), "vuelve a la fila de todo"); atras(); assertTrue(!hay("video-linea"), "y sale")
    }

    /** A pantalla completa se sigue por donde iba, sin volver a preparar el vídeo ni tocar el proyecto. */
    @Test fun pantallaCompleta() = en {
        fun alto() = onNodeWithTag("video-marco", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
        ve(3 * S); toca("video-reproducir"); val h = alto(); toca("video-completa"); assertTrue(f.t.suena, "sigue reproduciendo"); assertTrue(!hay("editor-volver") && !hay("editor-grupo-exportar") && hay("video-posicion")); assertTrue(alto() >= h); toca("video-reproducir"); pon("video-posicion", 5 * S); assertEquals(5 * S, f.t.sitios.last())
        toca("video-completa"); assertTrue(hay("video-linea") && hay("editor-volver")); assertTrue(texto("video-tiempo").startsWith("0:05,0")); assertEquals(1, f.t.planes.size); assertEquals(p, g)
    }

    /** El «+» de la línea de tiempo pone los vídeos al final aunque se esté viendo el primero. */
    @Test fun anadirAlFinal() { VideoPicker.choice = listOf(archivo(2.0)); en { ve(S); toca("video-anadir-final"); onNodeWithTag("video-final-fotos").performClick(); waitUntil(timeoutMillis = 15_000) { trozos.size == 3 }; waitForIdle(); assertEquals(listOf(10 * S, 6 * S, 2 * S), g.edit.clips.map { it.length }); assertTrue(estado().startsWith("Trozo 3 de 3"))
        // Después, «Añadir detrás» vuelve a ser detrás del que se ve.
        VideoPicker.choice = listOf(archivo(1.0)); ve(S); toca("video-anadir"); waitUntil(timeoutMillis = 15_000) { trozos.size == 4 }; assertEquals(listOf(10 * S, S, 6 * S, 2 * S), g.edit.clips.map { it.length }) } }

    /** Arriba se dice la medida de verdad, y es con la que se exporta. */
    @Test fun laMedidaDeArribaEsLaQueSale() = en {
        fun dice() = onNodeWithTag("video-medida").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
        assertTrue(dice().startsWith("Tamaño 1080p, calidad Alta"), dice()); toca("video-medida"); onNodeWithTag("video-medida-720").performClick(); waitForIdle(); toca("video-medida"); onNodeWithTag("video-medida-ligera").performClick(); waitForIdle(); assertTrue(dice().startsWith("Tamaño 720p, calidad Ligera"), dice())
        irAlGrupo("exportar"); assertTrue(texto("editor-medidas").startsWith("1280 × 720"), texto("editor-medidas"))
    }

    /** El carbón es de todo AllEdit: la lista y el editor llevan el mismo (al salir de AllEdit vuelve el tema elegido: AcabadoTest). El fondo es casi neutro y lo escrito se lee. */
    @Test fun elCarbonEsSoloDeAqui() { val t = com.allthis.core.designsystem.theme.ThemeState
        en(Screen.VideoEditor, tema = "blue") { val era = t.current; assertTrue(era.isDark && !IosThemes.byKey("blue").isDark); espera("video-proyecto-${p.id}"); toca("video-proyecto-${p.id}"); espera("video-linea"); assertTrue(t.current.isDark); assertEquals(t.current.background.red, t.current.background.blue, 0.02f, "neutro"); onNodeWithTag("editor-volver").performClick(); waitForIdle(); assertEquals(era, t.current) }
        val l = com.allthis.ios.ui.AllEditLook; for (x in IosThemes.all) { val e = com.allthis.ios.ui.StudioTheme.of(x); assertEquals(e.surface.red, e.surface.green, 0.02f); assertEquals(e.surface.red, e.surface.blue, 0.03f); for ((a, b) in listOf(e.accent to e.surface, e.accentDark to e.surface, e.accentDeep to e.accentContainer, e.onAccent to e.accent, e.ink to e.surface, e.inkSoft to e.surface, e.inkMuted to e.surface, androidx.compose.ui.graphics.Color.White to com.allthis.ios.ui.StudioTheme.button(e.accent))) assertTrue(l.contrast(a, b) >= 4.5, "${x.key}: ${l.contrast(a, b)}") }
    }

    @Test fun cabeYSeCaptura() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(700); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        VideoProjects.save(p.copy(history = p.history.push(p.edit.split(4 * S) { 8_000 }!!))).getOrThrow()
        fun SkikoComposeUiTest.mira(n: String, tags: List<String>) { val r = onRoot().fetchSemanticsNode().size; for (t in tags) { val c = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > r.width + 1 || c.bottom > r.height + 1 || c.height < 44 * 2 - 1 || c.width < 44 * 2 - 1) mal += "$n $t $c" } }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { val n = "${w}_letra${(l * 100).toInt()}"
            en(w = w, alto = a, letra = l, px = 2f) { ve(5 * S); mira(n, listOf("video-completa", "video-reproducir", "editor-deshacer", "editor-rehacer", "video-linea", "video-pista-audio", "video-anadir-final", "video-medida", "editor-grupo-montaje", "editor-grupo-exportar")); foto("video_inicio_$n"); for (t in listOf("video-dividir", "video-anadir", "video-quitar", "video-corte-antes", "video-corte-despues", "video-principio-mas")) { lleva(t); mira(n, listOf(t)) }; lleva("video-dividir"); foto("video_$n"); irAlGrupo("exportar"); foto("video_exportar_$n") }
            en(Screen.VideoEditor, w, a, l, px = 2f) { espera("video-elegir"); foto("video_lista_$n"); waitUntil(timeoutMillis = 15_000) { runCatching { onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasTestTag("video-copia")) }.isSuccess }; waitForIdle(); foto("video_copia_$n")
                val sw = onNode(androidx.compose.ui.test.isToggleable()); sw.performClick(); waitForIdle(); onNodeWithTag("video-copia-fuera").performClick(); waitForIdle(); assertEquals(true, VideoProjects.leftOut(), n); sw.performClick(); waitForIdle(); sw.performClick(); waitForIdle(); onAllNodes(androidx.compose.ui.test.isRoot())[1].let { d -> Thread.sleep(400); File(out, "video_copia_pregunta_$n.png").writeBytes(Image.makeFromBitmap(d.captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }; onNodeWithTag("video-copia-cancelar").performClick(); waitForIdle() } }
        en(w = 844, alto = 390, px = 2f) { ve(5 * S); foto("video_tumbado") }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { ve(5 * S); foto("video_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
