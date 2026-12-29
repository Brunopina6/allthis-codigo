package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoReserve
import com.allthis.ios.data.VideoRoom
import com.allthis.ios.data.VideoWaste
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoStrip
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4a, editor de vídeo: lo que tiene que aguantar antes de añadir pistas. El motor es ficticio. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoCimientosTest {
    private val f = VideoFicticio()
    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f)

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-4a").toFile().path); VideoEngine.fake = f }
    @After fun luego() { VideoEngine.fake = null }

    private fun crea() = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, 1080, 1920, 25f)), "Ficticio", 1000).first.getOrThrow()
    private fun en(p: VideoProject) = File(VideoProjects.dir(p.id))
    private fun VideoProject.json() = File(en(this), "proyecto.json")

    /** Un proyecto guardado el 24-dic-2026, antes del bloque 4: tiene que abrirse y guardarse igual siempre. */
    @Test fun elProyectoDeAntes() {
        val muestra = File("src/desktopTest/resources/video-proyecto-v1.json")
        val d = File(VideoProjects.dir("v1000-1234")).apply { mkdirs() }; listOf("video-a.mov", "video-b.mp4").forEach { File(d, it).writeText("x") }; val j = File(d, "proyecto.json"); j.writeText(muestra.readText())
        val e = VideoProjects.load("v1000-1234"); assertNull(e.problem); assertTrue(!e.cut); val p = e.project!!; assertEquals(3, p.edit.clips.size); assertEquals(2f, p.edit.clips[2].speed); assertEquals("vivo", p.edit.clips[0].color!!.filter); assertEquals("9:16", p.edit.shape); assertEquals(15 * S, p.edit.duration)
        j.delete(); VideoProjects.save(p).getOrThrow(); assertEquals(muestra.readText(), j.readText())
    }

    /** Un trozo que no se entiende se quita, pero lo que había se conserva: ni su vídeo ni cómo estaba el montaje se pierden, tampoco al volver a abrir. */
    @Test fun loQuitadoSeConserva() {
        val p = crea(); val b = p.sources[1]; val mal = p.json().readText().replace("\"to\":${6 * S}", "\"to\":0"); assertTrue(mal != p.json().readText()); p.json().writeText(mal)
        assertTrue(VideoProjects.load(p.id).cut); assertTrue(en(p).listFiles()!!.none { it.name.startsWith("antes-") }, "mirar la lista no escribe nada")
        // Sin poder conservarlo no se abre, y no se toca.
        val tapon = File(en(p), "antes-1000.json.tmp/x").apply { mkdirs() }; VideoProjects.open(p.id).first.let { assertNull(it.project); assertTrue("no hay sitio" in it.problem!!, it.problem) }; assertEquals(mal, p.json().readText()); tapon.parentFile.deleteRecursively()
        val q = VideoProjects.open(p.id).first.also { assertNull(it.problem); assertTrue(it.cut) }.project!!; assertEquals(1, q.edit.clips.size); assertEquals(mal, File(en(p), "antes-1000.json").readText())
        assertEquals(q, VideoProjects.tidy(q)); VideoProjects.save(q.copy(history = q.history.push(q.edit.duplicate(0)), updatedAt = 2000)).getOrThrow()
        // La vez siguiente ya no se quita nada: es cuando se habría borrado el vídeo.
        val r = VideoProjects.open(p.id).first.also { assertTrue(!it.cut) }.project!!; VideoProjects.tidy(r); assertTrue(File(en(p), b.file).exists()); assertEquals(mal, File(en(p), "antes-1000.json").readText())
        // Con lo conservado se vuelve a lo de antes, y borrar el proyecto se lo lleva todo.
        p.json().writeText(File(en(p), "antes-1000.json").readText().replace("\"to\":0", "\"to\":${6 * S}")); assertEquals(p, VideoProjects.load(p.id).project); assertTrue(VideoProjects.delete(p.id)); assertTrue(!en(p).exists())
    }

    /** Un archivo estropeado sin ningún paso, o sin historial, se abriría vacío: lo que había también se conserva. */
    @Test fun sinNingunPasoTampocoSePierde() {
        val p = crea(); val bien = p.json().readText()
        for (mal in listOf(bien.replace(Regex("\"history\":\\{.*\\},\"version\""), "\"history\":{\"states\":[],\"at\":0},\"version\""), bien.replace(Regex("\"history\":\\{.*\\},\"version\""), "\"version\""))) { assertTrue(mal != bien); p.json().writeText(mal); en(p).listFiles()!!.filter { it.name.startsWith("antes-") }.forEach { it.delete() }
            val q = VideoProjects.open(p.id).first.also { assertNull(it.problem); assertTrue(it.cut) }.project!!; val n = VideoProjects.take(p.id, 1, listOf(archivo(2.0))).first; VideoProjects.save(VideoProjects.place(q, n, -1)).getOrThrow()
            val r = VideoProjects.open(p.id).first.project!!; VideoProjects.tidy(r); assertTrue(p.sources.all { File(en(p), it.file).exists() }); assertEquals(mal, File(en(p), "antes-1000.json").readText()) }
        // Quitar todos los trozos a mano no es eso: se puede deshacer.
        p.json().writeText(bien); VideoProjects.save(p.copy(history = p.history.push(VideoEdit()))).getOrThrow(); assertTrue(!VideoProjects.load(p.id).cut)
    }

    /** Lo que quedó sin guardar deja de contar en cuanto se guarda algo más nuevo. */
    @Test fun loGuardadoManda() {
        val p = crea(); VideoProjects.keepUnsaved(p); val q = p.copy(history = p.history.push(p.edit.duplicate(0)), updatedAt = 2000); VideoProjects.save(q).getOrThrow(); assertEquals(q, VideoProjects.open(p.id).first.project)
    }

    /** Ir a Color y volver, con la pantalla pequeña, cambia la altura de la línea de tiempo y nada más. */
    @Test fun laLineaNoEmpiezaDeCero() {
        val p = crea(); runSkikoComposeUiTest(Size(320f, 568f), Density(1f)) { val store = Store(); setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); Thread.sleep(600); waitForIdle()
            irAlGrupo("montaje"); fun alto() = onNodeWithTag("video-linea").fetchSemanticsNode().size.height
            val h = alto(); val n = f.pedidas.count { it.first == p.sources[0].file }; assertTrue(n > 0)
            onNodeWithTag("video-linea").performTouchInput { pinch(center.copy(x = center.x - 20), center.copy(x = center.x - 60), center.copy(x = center.x + 20), center.copy(x = center.x + 60)) }; waitForIdle(); Thread.sleep(600); waitForIdle(); val foto = onNodeWithTag("video-linea").captureToImage().asSkiaBitmap().readPixels()!!
            for (g in listOf("color", "exportar")) { irAlGrupo(g); waitForIdle(); if (g == "color") assertTrue(alto() < h); irAlGrupo("montaje"); waitForIdle(); assertEquals(h, alto()); assertTrue(foto.contentEquals(onNodeWithTag("video-linea").captureToImage().asSkiaBitmap().readPixels()!!), "$g: misma ampliación y mismas miniaturas, sin esperar") }
            irAlGrupo("color"); waitForIdle(); val m = f.pedidas.size; onNodeWithTag("video-linea").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(12f * S) }; waitUntil(timeoutMillis = 15_000) { f.pedidas.drop(m).count { it.first == p.sources[1].file } > 1 }; assertEquals(1, f.lados.size, "también en la línea baja: si no, al volver se verían borrosas ${f.lados}") }
    }

    @Test fun losInicios() {
        val r = Random(4); val b = a.copy(file = "video-b.mov", fps = 25f)
        repeat(300) { var e = VideoEdit(); repeat(r.nextInt(1, 8)) { e = e.add(if (r.nextBoolean()) a else b); val i = r.nextInt(e.clips.size); val s = if (e.clips[i].file == a.file) a else b; e = e.trim(i, r.nextLong(0, 4 * S), 10 * S, s).speed(i, r.nextInt(5, 80) / 20f) }
            var t = 0L; val bien = e.clips.map { c -> t.also { t += c.length } }; assertEquals(bien, e.starts); assertEquals(t, e.duration); assertEquals(t, e.start(e.clips.size)); assertEquals(bien, VideoPlan.of(e, listOf(a, b))!!.parts.map { it.start }); assertEquals(t, VideoPlan.of(e, listOf(a, b))!!.duration)
            val v = VideoStrip(e, 0, 400f, 50f / S); bien.forEachIndexed { i, x -> assertEquals(v.x(x), v.span(i).first); assertEquals(i to 0L, e.at(x)) } }
        assertEquals(emptyList(), VideoEdit().starts); assertEquals(0, VideoEdit().start(0)); assertEquals(0, VideoEdit().start(-1))
    }

    /** Las tablas de color ocupan 4 MB cada una: al arrastrar un mando no se pueden ir juntando. */
    @Test fun laReservaTieneTope() {
        val hechas = mutableListOf<Int>(); val r = VideoReserve<Int, String>(4) { hechas += it; "$it" }; for (i in 0..99) { assertEquals("$i", r[i]); assertTrue(r.size <= 4); assertEquals("-1", r[-1]) }
        assertEquals(1, hechas.count { it == -1 }, "la que se sigue usando no se rehace"); assertEquals("99", r[99]); assertEquals(101, hechas.size); r[96]; assertEquals(102, hechas.size)
    }

    /** Se recoge cada cierta cantidad pintada, también con varios hilos a la vez, y no a cada fotograma. */
    @Test fun seRecogeCadaCiertaCantidad() {
        val w = VideoWaste(100); assertEquals(listOf(false, false, true, false, true, false), List(6) { w.add(40) }); assertTrue(w.add(1000)); assertTrue(!w.add(1))
        val m = VideoWaste(1000); val veces = java.util.concurrent.atomic.AtomicInteger(); List(8) { Thread { repeat(10_000) { if (m.add(1)) veces.incrementAndGet() } }.apply { start() } }.forEach { it.join() }; assertEquals(80, veces.get())
        val uhd = VideoWaste.frame(3840, 2160, 3L * 3840 * 2160); assertTrue(VideoWaste.MOST / uhd in 1..4, "$uhd"); assertTrue(VideoWaste.MOST / VideoWaste.frame(1920, 1080, 1920 * 1080) in 10..20)
    }

    /** Sin memoria se recoge y se espera; si vuelve a haber, se sigue, y si no, se para. Sin saber cuánta queda no se para nunca. */
    @Test fun sinMemoriaSeParaYSeDice() {
        var limpias = 0; var esperas = 0; var sigue = true
        fun con(libre: () -> Long) = VideoRoom(200, libre, { limpias++ }) { esperas++; sigue }
        con { 0 }.let { r -> repeat(5) { assertTrue(r.enough()) } }; assertEquals(0, limpias + esperas)
        var queda = 500L; val r = con { queda }; assertTrue(r.enough()); queda = 200; assertTrue(r.enough()); assertEquals(0, limpias + esperas)
        // Recoger devuelve sitio.
        val vuelve = VideoRoom(200, { queda }, { limpias++; if (limpias == 3) queda = 300 }) { esperas++; true }; queda = 10; assertTrue(vuelve.enough()); assertEquals(3 to 3, limpias to esperas)
        // No lo devuelve, ni agotada del todo: 0 después de haber sabido cuánta quedaba no es «no se sabe».
        for (poco in listOf(199L, 0L)) { limpias = 0; esperas = 0; queda = 300; val x = con { queda }; queda = poco; assertTrue(!x.enough()); assertEquals(VideoRoom.TRIES to VideoRoom.TRIES, limpias to esperas) }
        // Cancelar mientras se espera no se dice como falta de memoria.
        esperas = 0; sigue = false; queda = 300; val c = con { queda }; queda = 1; assertTrue(c.enough()); assertEquals(1, esperas)
        assertEquals(3840L * 2160 * 24, VideoRoom.need(3840, 2160)); assertEquals(150_000_000L, VideoRoom.need(1280, 720))
    }

    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()

    @Test fun seAvisaDeLoQuitado() {
        val p = crea(); p.json().writeText(p.json().readText().replace("\"to\":${6 * S}", "\"to\":0"))
        for (veces in 0..1) runSkikoComposeUiTest(Size(390f, 844f), Density(1f)) { val store = Store(); setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); assertEquals(veces == 0, hay("video-quitados")); if (veces == 0) { irAlGrupo("montaje"); onNodeWithTag("video-duplicar").performScrollTo().performClick(); waitForIdle() } }
        assertTrue(p.sources.all { File(en(p), it.file).exists() })
    }

    /** En la pantalla más pequeña y con la letra más grande, el primer mando de cada grupo se ve entero sin deslizar. */
    @Test fun elPrimerMandoSeVe() {
        val p = crea(); val mal = mutableListOf<String>()
        for (l in listOf(1f, 1.5f, 2f)) runSkikoComposeUiTest(Size(320f, 568f), Density(1f, l)) { val store = Store(); setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle()
            for ((g, t) in listOf("recortar" to "video-principio", "velocidad" to "video-velocidad-100", "sonido" to "video-volumen", "encuadre" to "video-entero", "color" to "editor-filtro-ninguno")) {
                irAlGrupo(g); waitForIdle(); val panel = onNodeWithTag("editor-panel").fetchSemanticsNode().boundsInRoot; val n = onNodeWithTag(t).fetchSemanticsNode(); val fin = n.positionInRoot.y + n.size.height
                if (fin > panel.bottom + 0.5f) mal += "letra $l, $t: acaba en $fin y se ve hasta ${panel.bottom}"
                val v = onNodeWithTag("video-marco", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot; if (v.height < 90f) mal += "letra $l, $g: el vídeo mide ${v.height}"
            } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
