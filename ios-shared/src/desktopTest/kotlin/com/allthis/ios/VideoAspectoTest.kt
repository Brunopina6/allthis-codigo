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
import androidx.compose.ui.test.performClick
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
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.requiredSize
import org.junit.Test
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoFrames
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoSlope
import com.allthis.ios.data.VideoSizes
import com.allthis.ios.data.VideoWeight
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoTime
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 3b (1), editor de vídeo: velocidad, sonido y encuadre. El motor es ficticio: aquí se prueba lo que se le pide, no cómo queda en el iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoAspectoTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val f = VideoFicticio(); private lateinit var p: VideoProject
    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f); private val b = VideoSource("video-b.mov", 1080, 1920, 6 * S, 25f)
    private val dos = VideoEdit().add(a).add(b)

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-a").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, 1080, 1920, 25f, tono = 0.08f)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { com.allthis.ios.data.VideoPicker.hold = false; com.allthis.ios.data.VideoShelf.heard(p.id); PhotoExporter.forget(p.id); VideoEngine.fake = null }

    // --- Cuentas ---
    @Test fun lasFormas() {
        fun mide(forma: String?, lado: Int = 3840, e: VideoEdit = dos) = VideoPlan.of(e.copy(shape = forma), listOf(a, b), lado)!!.let { it.width to it.height }
        assertEquals(listOf(1920 to 1080, 1080 to 1920, 1080 to 1080, 1080 to 1350, 1920 to 1080, 1080 to 1440, 1080 to 1620), (listOf<String?>(null) + listOf("9:16", "1:1", "4:5", "16:9", "3:4", "2:3")).map { mide(it) }); assertEquals(720 to 1280, mide("9:16", 1280)); assertEquals(1920 to 1080, mide("16:9", e = dos.move(1, 0)), "no agranda el lado corto")
        assertEquals(1080 to 1920, mide(null, e = dos.dress(0) { it.copy(turns = 1) }), "girar el primero gira el resultado"); assertEquals(1920 to 1080, mide("rara")); assertEquals(1920 to 1080, mide("0:0")); assertTrue(VideoEdit.SHAPES.all { s -> mide(s).let { it.first % 2 == 0 && it.second % 2 == 0 } })
    }

    @Test fun enteroLlenoYColocado() {
        fun parte(e: VideoEdit, i: Int = 1) = VideoPlan.of(e, listOf(a, b))!!.parts[i]
        fun caja(k: VideoPlan.Part) = listOf(k.x, k.y, k.w, k.h).map { Math.round(it) }
        assertEquals(listOf(656, 0, 608, 1080), caja(parte(dos))); assertEquals(listOf(0, -1167, 1920, 3413), caja(parte(dos.dress(1) { it.copy(fill = true) }))); assertEquals(listOf(0, 0, 1920, 3413), caja(parte(dos.dress(1) { it.copy(fill = true, cy = 0f) }))); assertEquals(-2333, caja(parte(dos.dress(1) { it.copy(fill = true, cy = 1f) }))[1])
        assertEquals(listOf(0, 0, 608, 1080), caja(parte(dos.dress(1) { it.copy(cx = 0f) })), "si sobra sitio, dice dónde va"); assertEquals(listOf(-960, -540, 3840, 2160), caja(parte(dos.dress(0) { it.copy(zoom = 2f) }, 0)))
        // Girado un cuarto, el vertical llena el horizontal.
        parte(dos.dress(1) { it.copy(turns = 3, flip = true) }).let { assertEquals(listOf(0, 0, 1920, 1080), caja(it)); assertEquals(3 to true, it.turns to it.flip) }
        // Llenar no deja rayas negras en ninguna forma.
        for (s in VideoEdit.SHAPES) for (t in 0..3) for (v in listOf(a, b, a.copy(width = 1919, height = 1079))) VideoPlan.of(VideoEdit().add(v).dress(0) { it.copy(fill = true, turns = t) }.copy(shape = s), listOf(v), 1280)!!.let { q -> val k = q.parts[0]; assertTrue(k.x <= 0.01f && k.y <= 0.01f && k.x + k.w >= q.width - 0.01f && k.y + k.h >= q.height - 0.01f, "$s $t $k") }
    }

    @Test fun elDedoLlevaLaImagen() {
        val q = VideoPlan.of(dos, listOf(a, b))!!; fun x(c: VideoClip) = VideoPlan.of(VideoEdit(listOf(c)), listOf(a, b), like = q)!!.parts[0].let { it.x to it.y }
        for (c in listOf(dos.clips[0].copy(zoom = 2f), dos.clips[1], dos.clips[1].copy(fill = true, turns = 1, zoom = 1.5f))) { val s = if (c.file == a.file) a else b; val d = VideoFrames.drag(c, s, q, 0.1f, 0f, 1f); assertEquals(x(c).first + 192f, x(d).first, 0.5f, "$c"); assertEquals(x(c).second, x(d).second) }
        // Sin sitio no se mueve; nunca se sale; y ampliar tiene tope.
        assertEquals(dos.clips[0], VideoFrames.drag(dos.clips[0], a, q, 0.3f, 0.3f, 1f)); VideoFrames.drag(dos.clips[0].copy(zoom = 2f), a, q, 9f, -9f, 9f).let { assertEquals(listOf(0f, 1f, VideoClip.ZOOM), listOf(it.cx, it.cy, it.zoom)) }; assertEquals(1f, VideoFrames.drag(dos.clips[0], a, q, 0f, 0f, 0.1f).zoom); assertEquals(dos.clips[0], VideoFrames.drag(dos.clips[0], null, q, 1f, 1f, 2f))
    }

    @Test fun elSonidoSubeYBajaSinPisarse() {
        fun parte(e: VideoEdit) = VideoPlan.of(e, listOf(a, b))!!.parts[0].let { Triple(it.volume, it.fadeIn, it.fadeOut) }
        val e = dos.dress(0) { it.copy(volume = 0.4f, fadeIn = 3 * S, fadeOut = 2 * S) }; assertEquals(Triple(0.4f, 3 * S, 2 * S), parte(e)); assertEquals(Triple(0.4f, S * 12 / 5, S * 8 / 5), parte(e.trim(0, 0, 4 * S, a)), "si no caben, se reparten"); assertEquals(Triple(0.4f, 3 * S, 2 * S), parte(e.trim(0, 0, 5 * S, a)))
        assertEquals(VideoClip.FADE to 0L, dos.dress(0) { it.copy(fadeIn = 99 * S, fadeOut = -4) }.clips[0].let { it.fadeIn to it.fadeOut })
        // Al dividir, cada mitad se queda con lo suyo; en el corte no se nota nada.
        e.split(5 * S) { 8_000 }!!.clips.let { assertEquals(3 * S to 0L, it[0].fadeIn to it[0].fadeOut); assertEquals(0L to 2 * S, it[1].fadeIn to it[1].fadeOut); assertEquals(0.4f, it[1].volume) }
    }

    /** Dividir no cambia nada de lo que se oye, tampoco dentro de una subida o una bajada, ni dividiendo lo dividido. */
    /** iOS desliza el volumen entre dos puntos sueltos: los tramos tienen que cubrir cada trozo entero, sin pisarse, y dar lo mismo que [VideoClip.level]. */
    @Test fun elVolumenVaEnTramosQueLoCubrenTodo() {
        val r = kotlin.random.Random(7); fun t() = r.nextLong(0, 6 * S)
        repeat(400) {
            val i = r.nextInt(2); val e = dos.dress(i) { c -> c.copy(volume = r.nextFloat(), fadeIn = t(), fadeOut = t()) }.speed(i, listOf(0.25f, 1f, 1.7f, 4f).random(r)).let { x -> x.split(x.start(i) + r.nextLong(S / 2, S)) { S / 30 } ?: x }
            VideoPlan.of(e, listOf(a, b))!!.parts.forEachIndexed { n, q -> val l = q.ramps; val c = e.clips[n]
                assertEquals(0L, l.first().at); l.zipWithNext { x, y -> assertEquals(x.at + x.length, y.at) }; assertEquals(q.length, l.last().let { it.at + it.length }); assertTrue(l.all { it.length > 0 && it.a in 0f..1f && it.b in 0f..1f })
                for (k in 1..9) { val at = q.length * k / 10; val z = l.last { it.at <= at }; assertEquals(c.volume * c.level(at), z.a + (z.b - z.a) * ((at - z.at) / z.length.toFloat()), 0.01f) } }
        }
        val p = VideoPlan.of(dos.speed(0, 2f), listOf(a, b))!!; assertEquals(listOf(true, false), p.parts.map { it.sped })
        fun need(x: VideoPlan) = VideoSizes.room(x, VideoWeight.NORMAL, true) - 2 * (VideoSizes.bytes(x, VideoWeight.NORMAL, true) * 5 / 4)
        assertTrue(need(p) >= 50_000_000 + 15 * 192_000L, "el sonido que se prepara aparte también ocupa"); assertTrue(need(VideoPlan.of(dos, listOf(a, b))!!) <= 50_000_001)
    }
    /** iOS no hace caso del valor con el que empieza un tramo pegado a otro: no puede quedar ningún salto, y lo que cambia tiene que ser imperceptible. */
    @Test fun elVolumenNoTieneSaltos() {
        val r = kotlin.random.Random(5); fun List<VideoPlan.Ramp>.en(t: Long) = last { it.at <= t }.let { it.a + (it.b - it.a) * ((t - it.at) / it.length.toFloat()) }
        repeat(600) {
            var e = VideoEdit().add(a).add(b); repeat(r.nextInt(0, 4)) { e = e.split(r.nextLong(0, e.duration)) { S / 30 } ?: e }; for (i in e.clips.indices) e = e.dress(i) { it.copy(volume = listOf(0f, 1f, r.nextFloat()).random(r), fadeIn = r.nextLong(0, 3 * S), fadeOut = r.nextLong(0, 3 * S)) }
            val p = VideoPlan.of(e, listOf(a, b))!!; val raw = p.parts.flatMap { q -> q.ramps.map { it.copy(at = q.start + it.at) } }; val l = VideoPlan.joined(p.parts.map { it.start to it.ramps })
            assertEquals(0L, l.first().at); assertEquals(p.duration, l.last().let { it.at + it.length }); l.zipWithNext { x, y -> assertEquals(x.at + x.length, y.at); assertEquals(x.b, y.a, "$l") }; assertTrue(l.all { it.length > 0 && it.a in 0f..1f && it.b in 0f..1f })
            repeat(30) { val t = r.nextLong(0, p.duration); if (raw.none { t - it.at in 0..2 * VideoPlan.STEP }) assertEquals(raw.en(t), l.en(t), 0.002f) }
        }
        // Con un hueco en medio, el que viene empieza con lo suyo.
        // Lo que empieza a mitad ya lleva su volumen desde antes: iOS lo dejaba oír entero un instante.
        assertEquals(listOf(VideoPlan.Ramp(0, S, 0f, 0f), VideoPlan.Ramp(S, S, 0f, 1f)), VideoPlan.joined(listOf(S to listOf(VideoPlan.Ramp(0, S, 0f, 1f)))))
        assertEquals(listOf(VideoPlan.Ramp(0, S, 1f, 1f), VideoPlan.Ramp(S, 1000, 1f, 0f), VideoPlan.Ramp(S + 1000, S, 0f, 0f)), VideoPlan.joined(listOf(0L to listOf(VideoPlan.Ramp(0, S, 1f, 1f)), S + 1000 to listOf(VideoPlan.Ramp(0, S, 0f, 0f)))))
        assertEquals(listOf(VideoPlan.Ramp(0, S, 1f, 1f), VideoPlan.Ramp(S, VideoPlan.STEP, 1f, 0.5f), VideoPlan.Ramp(S + VideoPlan.STEP, S - VideoPlan.STEP, 0.5f, 0.5f), VideoPlan.Ramp(2 * S, S, 0.5f, 0.5f)), VideoPlan.joined(listOf(0L to listOf(VideoPlan.Ramp(0, S, 1f, 1f)), 2 * S to listOf(VideoPlan.Ramp(0, S, 0.5f, 0.5f)))))
    }
    @Test fun dividirSuenaIgual() {
        fun suena(e: VideoEdit, t: Long) = e.at(t)!!.let { (i, into) -> e.clips[i].let { it.volume * it.level(into) } }
        fun igual(antes: VideoEdit, luego: VideoEdit) { assertEquals(antes.duration, luego.duration); for (n in 0 until 100) { val t = antes.duration * n / 100 + 7; assertEquals(suena(antes, t), suena(luego, t), 0.001f, "en $t: ${luego.clips}") } }
        val base = VideoEdit().add(a)
        for ((up, down) in listOf(5 to 0, 0 to 5, 5 to 5, 3 to 2)) for (v in listOf(1f, 2f)) { val e = base.dress(0) { it.copy(volume = 0.8f, fadeIn = up * S, fadeOut = down * S) }.speed(0, v)
            for (en in 1..9) { val x = e.split(e.duration * en / 10) { 8_000 }!!; igual(e, x); igual(e, x.split(e.duration * 3 / 20) { 8_000 } ?: x); igual(e, x.split(e.duration * 17 / 20) { 8_000 } ?: x) } }
        val x = base.dress(0) { it.copy(fadeIn = 5 * S) }.split(2 * S) { 8_000 }!!; assertEquals(listOf(2 * S to 0.4f, 3 * S to 1f), x.clips.map { it.fadeIn to (it.slope?.b ?: 1f) }); assertEquals(0.4f, x.clips[1].slope!!.a); assertEquals(x.clips[1].slope, VideoPlan.of(x, listOf(a))!!.parts[1].slope)
        // Se guarda, y vuelve a ser entera al recortar, cambiar la velocidad o cambiarla a mano; no por tocar otra cosa.
        assertEquals(x, x.sane(listOf(a))); assertNull(x.trim(1, 3 * S, 10 * S, a).clips[1].slope); assertNull(x.speed(1, 2f).clips[1].slope); assertNull(x.dress(1) { it.copy(fadeIn = S) }.clips[1].slope); assertEquals(x, x.trim(1, 2 * S, 10 * S, a)); assertEquals(x, x.speed(1, 1f)); assertEquals(x.clips[1].slope, x.dress(1) { it.copy(volume = 0.5f, fadeOut = S) }.clips[1].slope); assertNull(x.soundAll(1).clips[0].slope); assertEquals(x.clips[1], x.soundAll(1).clips[1])
        // Tocar el otro extremo no estropea la unión, y por dentro nunca hay saltos.
        assertEquals(VideoSlope(a = 0.4f), x.trim(1, 2 * S, 9 * S, a).clips[1].slope); val y = base.dress(0) { it.copy(fadeOut = 5 * S) }.split(8 * S) { 8_000 }!!; assertEquals(0.4f, y.trim(0, S, 8 * S, a).clips[0].slope!!.d, 0.001f)
        fun liso(c: VideoClip) { var era = c.level(0); for (n in 1..500) { val l = c.level(c.length * n / 500); assertTrue(kotlin.math.abs(l - era) < 0.03f, "$c en $n"); era = l } }
        for (c in listOf(x.dress(0) { it.copy(fadeOut = S) }.clips[0], y.dress(1) { it.copy(fadeIn = S) }.clips[1], x.trim(0, 0, 6 * S, a).clips[0], y.trim(1, 4 * S, 10 * S, a).clips[1], x.trim(1, 2 * S, 3 * S, a).clips[1])) liso(c)
        assertEquals(VideoSlope(1f, 1f, 1f, 0f), x.copy(clips = listOf(x.clips[1].copy(slope = VideoSlope(4f, Float.NaN, 1f, -1f)))).sane(listOf(a)).clips[0].slope)
    }

    /** Con el espejo puesto, girar sigue siendo a la derecha y el espejo enseña lo mismo, al revés. */
    @Test fun espejoYGiro() {
        val q = VideoPlan.of(dos, listOf(a, b))!!; val c = dos.clips[0]; assertEquals(1, VideoFrames.turn(c).turns); assertEquals(3, VideoFrames.turn(c.copy(flip = true)).turns)
        VideoFrames.mirror(c.copy(zoom = 2f, cx = 0.1f), a, q).let { assertEquals(true to 0.9f, it.flip to it.cx) }; assertEquals(0.1f, VideoFrames.mirror(dos.clips[1].copy(cx = 0.1f), b, q).cx, "si sobra sitio, no se mueve de lado")
    }

    @Test fun igualEnTodosYLoGuardado() {
        val e = dos.speed(0, 2f).dress(0) { it.copy(volume = 0.5f, fadeIn = S, fill = true, zoom = 2f, cx = 0.2f, cy = 0.7f, turns = 1, flip = true) }.copy(shape = "1:1")
        e.soundAll(0).clips[1].let { assertEquals(Triple(0.5f, S, 0L), Triple(it.volume, it.fadeIn, it.fadeOut)); assertTrue(!it.framed && it.speed == 1f) }; e.frameAll(0).clips[1].let { assertEquals(e.clips[0].copy(id = 2, file = b.file, to = 6 * S, speed = 1f, volume = 1f, fadeIn = 0), it) }; assertEquals(listOf(2f, 2f), e.speedAll(0).clips.map { it.speed }); assertEquals("1:1", e.speedAll(0).shape)
        // El corto llega hasta donde puede.
        VideoEdit(listOf(VideoClip(1, a.file, 0, 4 * S, 4f), VideoClip(2, a.file, 0, VideoClip.LEAST * 2))).speedAll(0).clips.let { assertEquals(listOf(4f, 2f), it.map { c -> c.speed }) }
        assertEquals(e, e.sane(listOf(a, b)), "nada se pierde al leer"); e.copy(shape = "7:1", clips = e.clips.map { it.copy(volume = 7f, zoom = Float.NaN, cx = -2f, turns = -1, fadeIn = -5) }).sane(listOf(a, b)).let { assertNull(it.shape); assertEquals(listOf<Any>(1f, 1f, 0f, 3, 0L), it.clips[0].let { c -> listOf(c.volume, c.zoom, c.cx, c.turns, c.fadeIn) }) }
        VideoProjects.save(p.copy(history = VideoHistory(listOf(p.edit.dress(0) { it.copy(volume = 0.5f, turns = 1) }.copy(shape = "4:5"))))).getOrThrow(); VideoProjects.load(p.id).project!!.edit.let { assertEquals("4:5", it.shape); assertEquals(0.5f to 1, it.clips[0].let { c -> c.volume to c.turns }) }
        // Un proyecto de antes, sin nada de esto, se abre igual.
        val j = File(VideoProjects.dir(p.id), "proyecto.json"); VideoProjects.save(p).getOrThrow(); j.writeText(j.readText().replace(Regex(",\"(fadeIn|fadeOut|slope|fill|zoom|cx|cy|turns|flip|shape)\":[^,}\\]]+"), "")); assertTrue("fadeIn" !in j.readText() && "shape" !in j.readText()); assertEquals(p, VideoProjects.load(p.id).project)
        val q = VideoPlan.of(dos, listOf(a, b))!!; assertTrue(q.sameCuts(VideoPlan.of(e.speed(0, 1f), listOf(a, b))!!)); val corto = dos.trim(0, 0, 9 * S, a); assertTrue(!VideoPlan.of(corto, listOf(a, b))!!.sameCuts(VideoPlan.of(corto.copy(clips = corto.clips.map { if (it.id == 1) it.copy(from = S, to = 10 * S) else it }), listOf(a, b))!!), "lo mismo de largo, pero otro rato"); for (x in listOf(dos.speed(0, 2f), dos.move(0, 1), dos.remove(1), dos.trim(0, S, 10 * S, a))) assertTrue(!q.sameCuts(VideoPlan.of(x, listOf(a, b))!!))
    }

    private fun en(s: Screen = Screen.VideoProject(p.id), w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { hay(tag) }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        acercaA(tag); val n = onNodeWithTag(tag); if (tag.startsWith("editor-des") || tag.startsWith("editor-re")) return n; 
        // Las filas que se deslizan a los lados: primero se baja hasta ellas.
        baja(tag)
        runCatching { n.performScrollTo() }; waitForIdle(); return n
    }
    private fun SkikoComposeUiTest.baja(tag: String) { if (!hay(tag) || !hay("editor-panel")) return; val panel = onNodeWithTag("editor-panel"); val c = panel.fetchSemanticsNode().boundsInRoot; val n = onNodeWithTag(tag).fetchSemanticsNode(); val y = n.positionInRoot.y; val d = if (y < c.top) y - c.top else (y + n.size.height - c.bottom).coerceAtLeast(0f); if (d != 0f) runCatching { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, d) } }; waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag.also { acercaA(it) }).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.pon(tag: String, t: Number) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.ve(t: Long) = pon("video-linea", t)
    private fun SkikoComposeUiTest.estado() = onNodeWithTag("video-linea").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private val g get() = VideoProjects.load(p.id).project!!
    private val trozos get() = g.edit.clips.map { Triple(it.id, it.from, it.to) }
    private val c0 get() = g.edit.clips[0]
    private fun SkikoComposeUiTest.grupo(t: String) = irAlGrupo(t)

    // --- Pantallas ---
    @Test fun velocidad() = en {
        grupo("velocidad"); ve(4 * S); toca("video-velocidad-200"); assertEquals(2f, c0.speed); assertEquals(2 * S, f.t.planes.last().second, "se sigue viendo lo mismo"); assertEquals("0:02,0 / 0:11,0", texto("video-tiempo")); assertEquals("Dura 0:05,0, y a velocidad normal 0:10,0", texto("video-velocidad-dura")); assertTrue(!hay("video-velocidad-aviso")); assertEquals(5 * S, f.t.planes.last().first.parts[0].length)
        toca("video-velocidad-50"); assertTrue("a saltos" in texto("video-velocidad-aviso")); assertEquals(8 * S, f.t.planes.last().second); toca("video-velocidad-todos"); assertEquals(listOf(0.5f, 0.5f), g.edit.clips.map { it.speed }); lleva("video-velocidad-todos").assertIsNotEnabled(); assertEquals(8 * S, f.t.planes.last().second)
        toca("video-velocidad-mas"); assertEquals(0.55f, c0.speed, 0.001f); toca("video-velocidad-quitar"); assertEquals(1f, c0.speed); val n = g.history.states.size; toca("video-velocidad-100"); assertEquals(n, g.history.states.size, "lo mismo no es un paso")
        repeat(n - 1) { onNodeWithTag("editor-deshacer").performClick(); waitForIdle() }; assertEquals(p.edit, g.edit)
        // En el segundo trozo, la marca no se va al primero.
        ve(13 * S); toca("video-velocidad-400"); assertEquals(listOf(1f, 4f), g.edit.clips.map { it.speed }); assertTrue(estado().startsWith("Trozo 2 de 2"))
    }

    /** Un trozo muy corto no se deja acelerar hasta desaparecer. */
    @Test fun loCortoNoSeAceleraDeMas() { VideoProjects.save(p.copy(history = VideoHistory(listOf(VideoEdit(listOf(VideoClip(1, p.sources[0].file, 0, VideoClip.LEAST * 2))))))).getOrThrow(); en { grupo("velocidad"); assertTrue(hay("video-velocidad-200") && !hay("video-velocidad-300")); toca("video-velocidad-200"); assertEquals(VideoClip.LEAST, c0.length); toca("video-velocidad-25"); assertEquals(0.25f, c0.speed) } }

    @Test fun elSonidoSeCambiaSinParar() = en {
        grupo("sonido"); assertTrue(!hay("video-sonido-justo")); toca("video-reproducir"); val n = f.t.planes.size; toca("video-volumen-menos"); assertEquals(0.95f, c0.volume); assertTrue(f.t.suena, "sigue sonando"); assertEquals(n, f.t.planes.size, "sin preparar nada"); assertEquals(0.95f, f.t.aspectos.last().parts[0].volume); toca("video-silenciar"); assertEquals(0f, c0.volume); lleva("video-entrada").assertIsNotEnabled(); toca("video-silenciar"); assertEquals(1f, c0.volume)
        toca("video-entrada-mas"); toca("video-entrada-mas"); assertEquals(S / 5, c0.fadeIn); toca("video-salida-mas"); assertEquals(S / 10, c0.fadeOut); assertEquals(S / 5 to S / 10, f.t.aspectos.last().parts[0].let { it.fadeIn to it.fadeOut }); assertTrue(f.t.suena); assertEquals(1f, g.edit.clips[1].volume); toca("video-sonido-todos"); assertEquals(S / 5, g.edit.clips[1].fadeIn); assertTrue(f.t.suena)
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(0, g.edit.clips[1].fadeIn); assertTrue(f.t.suena, "deshacer un cambio de sonido tampoco para"); assertEquals(0, f.t.aspectos.last().parts[1].fadeIn)
    }

    @Test fun sinSonidoSeDice() { p = VideoProjects.create(listOf(archivo(4.0, sonido = false)), "Mudo", 2000).first.getOrThrow(); en { grupo("sonido"); assertTrue(hay("video-sin-sonido") && !hay("video-volumen")) } }

    @Test fun encuadre() = en {
        grupo("encuadre"); toca("video-forma-9:16"); assertEquals("9:16", g.edit.shape); assertEquals(1080 to 1920, f.t.aspectos.last().let { it.width to it.height }); assertEquals(1, f.t.planes.size); grupo("encuadre"); lleva("video-cx").assertIsNotEnabled(); toca("video-llenar"); assertTrue(c0.fill); lleva("video-cx").assertIsEnabled(); lleva("video-cy").assertIsNotEnabled()
        // El dedo sobre el vídeo: medio ancho a la derecha.
        val w = 3413.3f; onNodeWithTag("video-marco", useUnmergedTree = true).performTouchInput { down(Offset(width * 0.3f, height / 2f)); repeat(10) { moveBy(Offset(width * 0.05f, 0f)) }; up() }; waitForIdle(); assertEquals(0.5f - 0.5f * 1080 / (w - 1080), c0.cx, 0.01f); assertEquals(3, g.history.states.size - 1, "arrastrar es un paso")
        onNodeWithTag("video-marco", useUnmergedTree = true).performTouchInput { pinch(Offset(width * 0.4f, height / 2f), Offset(width * 0.2f, height / 2f), Offset(width * 0.6f, height / 2f), Offset(width * 0.8f, height / 2f)) }; waitForIdle(); assertTrue(c0.zoom > 1.5f, "${c0.zoom}"); val pasos = g.history.states.size; onNodeWithTag("video-marco", useUnmergedTree = true).performTouchInput { down(center); moveBy(Offset(2f, 1f)); up() }; waitForIdle(); assertEquals(pasos, g.history.states.size, "un toque que tiembla no es arrastrar"); toca("video-girar"); assertEquals(1, c0.turns); assertEquals(0.5f, c0.cx); toca("video-espejo"); assertTrue(c0.flip); toca("video-girar"); assertEquals(0, c0.turns); toca("video-girar"); assertEquals(3, c0.turns)
        toca("video-encuadre-todos"); assertEquals(3 to true, g.edit.clips[1].let { it.turns to it.flip }); lleva("video-encuadre-todos").assertIsNotEnabled(); toca("video-encuadre-quitar"); assertTrue(!c0.framed && g.edit.clips[1].framed); lleva("video-encuadre-quitar").assertIsNotEnabled(); toca("video-forma-primero"); assertNull(g.edit.shape)
        // Fuera de este grupo, arrastrar el vídeo no hace nada.
        val era = g; grupo("montaje"); onNodeWithTag("video-marco", useUnmergedTree = true).performTouchInput { down(Offset(width * 0.3f, height / 2f)); repeat(5) { moveBy(Offset(width * 0.05f, 0f)) }; up() }; waitForIdle(); assertEquals(era, g)
    }

    /** Colocar el vídeo desde el borde de la pantalla no cierra, además, el editor. */
    @Test fun colocarDesdeElBordeNoVuelve() = en(w = 430, alto = 932) {
        grupo("encuadre"); pon("video-zoom", 2f); val caja = onNodeWithTag("video-marco", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot; assertTrue(caja.left < 28f, "$caja"); onRoot().performTouchInput { down(Offset(28f, caja.center.y)); repeat(10) { moveBy(Offset(20f, 0f)) }; up() }; waitForIdle(); assertTrue(hay("editor-panel")); assertTrue(c0.cx < 0.3f, "${c0.cx}")
        // Y sin nada que colocar, sigue siendo volver.
        grupo("montaje"); onRoot().performTouchInput { down(Offset(28f, caja.center.y)); repeat(10) { moveBy(Offset(20f, 0f)) }; up() }; waitForIdle(); assertTrue(!hay("editor-panel"))
    }

    /** Con el dedo puesto, el trozo es el mismo aunque el vídeo pase al siguiente o lleguen otros. */
    @Test fun elGestoNoCambiaDeTrozo() = en {
        grupo("encuadre"); toca("video-llenar"); pon("video-zoom", 2f); val n = g.history.states.size; val marco = onNodeWithTag("video-marco", useUnmergedTree = true); ve(9 * S); onNodeWithTag("video-reproducir").performClick(); waitForIdle(); assertTrue(f.t.suena)
        marco.performTouchInput { down(center); moveBy(Offset(-40f, 0f)) }; waitForIdle(); runOnIdle { f.t.time(11 * S) }; waitForIdle(); assertTrue(estado().startsWith("Trozo 1 de 2"), estado()); marco.performTouchInput { moveBy(Offset(-40f, 0f)); up() }; waitForIdle()
        assertTrue(f.t.suena); assertTrue(c0.cx > 0.5f); assertEquals(0.5f, g.edit.clips[1].cx); assertEquals(n + 1, g.history.states.size, "un solo paso"); assertTrue(estado().startsWith("Trozo 2 de 2"))
        // Llega un vídeo a mitad: va detrás, y el dedo sigue con el suyo.
        com.allthis.ios.data.VideoPicker.choice = listOf(archivo(3.0)); com.allthis.ios.data.VideoPicker.hold = true; grupo("montaje"); toca("video-anadir"); grupo("encuadre"); ve(2 * S); marco.performTouchInput { down(center); moveBy(Offset(40f, 0f)) }; waitForIdle(); runOnIdle { com.allthis.ios.data.VideoPicker.deliver() }; waitUntil(timeoutMillis = 15_000) { g.edit.clips.size == 3 }; waitForIdle(); val era = c0.cx; marco.performTouchInput { moveBy(Offset(40f, 0f)); up() }; waitForIdle(); assertTrue(c0.cx < era); assertEquals(listOf(1, 3, 2), g.edit.clips.map { it.id }); assertTrue(!g.edit.clips[1].framed && estado().startsWith("Trozo 1 de 3"), estado())
    }

    /** Dos mandos con dos dedos: manda el último, sin llenar el historial. */
    @Test fun dosMandosALaVez() = en {
        grupo("encuadre"); pon("video-zoom", 2f); val n = g.history.states.size; val r = onNodeWithTag("video-linea").fetchSemanticsNode().boundsInRoot.center; val m = onNodeWithTag("video-marco", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        onRoot().performTouchInput { down(0, r); down(1, m); repeat(12) { moveBy(0, Offset(-10f, 0f)); moveBy(1, Offset(6f, 0f)) }; up(0); up(1) }; waitForIdle(); assertTrue(g.history.states.size <= n + 2, "${g.history.states.size - n} pasos")
    }

    /** Igual con un recorte: el deslizador y la línea de tiempo a la vez. */
    @Test fun recortarYMoverALaVez() = en {
        lleva("video-principio"); val n = g.history.states.size; val r = onNodeWithTag("video-linea").fetchSemanticsNode().boundsInRoot; val m = onNodeWithTag("video-principio").fetchSemanticsNode().boundsInRoot
        onRoot().performTouchInput { down(0, Offset(r.left + 60f, r.center.y)); down(1, Offset(m.left + 60f, m.center.y)); repeat(12) { moveBy(1, Offset(6f, 0f)); moveBy(0, Offset(6f, 0f)) }; up(0); up(1) }; waitForIdle(); assertTrue(c0.from > 0, "ha recortado"); assertTrue(g.history.states.size <= n + 2, "${g.history.states.size - n} pasos")
    }

    /** Al girar el iPhone con el dedo puesto, lo cambiado se queda y nada sigue a medias. */
    @Test fun girarConElDedoPuesto() = runSkikoComposeUiTest(Size(844f, 844f), Density(1f)) {
        val tumbado = androidx.compose.runtime.mutableStateOf(false); val store = Store().apply { update { it.copy(animationsOn = false) } }
        setContent { EnHiloInterfaz { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredSize(if (tumbado.value) 844.dp else 390.dp, if (tumbado.value) 390.dp else 844.dp)) { AllThisIosApp(store, Screen.VideoProject(p.id)) } } }; waitForIdle(); grupo("montaje")
        onNodeWithTag("video-linea").performTouchInput { down(Offset(center.x + 4f, center.y)); repeat(5) { moveBy(Offset(12f, 0f)) } }; waitForIdle(); assertTrue(hay("video-queda") && c0.from == 0L); runOnIdle { tumbado.value = true }; waitForIdle(); assertTrue(!hay("video-queda")); assertTrue(c0.from > 0)
    }

    /** Lo mismo con un deslizador. */
    @Test fun girarConUnDeslizador() = runSkikoComposeUiTest(Size(844f, 844f), Density(1f)) {
        val tumbado = androidx.compose.runtime.mutableStateOf(false); val store = Store().apply { update { it.copy(animationsOn = false) } }
        setContent { EnHiloInterfaz { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredSize(if (tumbado.value) 844.dp else 390.dp, if (tumbado.value) 390.dp else 844.dp)) { AllThisIosApp(store, Screen.VideoProject(p.id)) } } }; waitForIdle(); grupo("sonido")
        lleva("video-volumen").performTouchInput { down(Offset(width * 0.9f, height / 2f)); repeat(5) { moveBy(Offset(-width * 0.1f, 0f)) } }; waitForIdle(); assertEquals(1f, c0.volume); runOnIdle { tumbado.value = true }; waitForIdle(); assertTrue(c0.volume < 0.9f, "${c0.volume}")
    }

    /** Tras dividir dentro de una subida las mitades no son iguales, aunque los números lo parezcan. */
    @Test fun lasMitadesNoSonIguales() { VideoProjects.save(p.copy(history = VideoHistory(listOf(VideoEdit().add(p.sources[0]).dress(0) { it.copy(fadeIn = 4 * S) }.split(2 * S) { 8_000 }!!)))).getOrThrow(); en { grupo("sonido"); toca("video-sonido-todos"); assertNull(g.edit.clips[1].slope); lleva("video-sonido-todos").assertIsNotEnabled() } }

    /** Mover la copia de un trozo que solo cambia de aspecto lleva la marca con ella. */
    @Test fun moverLaCopia() = en {
        toca("video-duplicar"); grupo("encuadre"); toca("video-espejo"); assertEquals(listOf(false, true, false), g.edit.clips.map { it.flip }); grupo("montaje"); toca("video-mover-antes"); assertEquals(listOf(true, false, false), g.edit.clips.map { it.flip }); assertTrue(estado().startsWith("Trozo 1 de 3"), estado())
    }

    /** Un gesto sin soltar se guarda al cambiar de grupo, al salir y al ir a otra app. */
    @Test fun sinSoltarTambienSeGuarda() {
        for (como in listOf("grupo", "salir", "fondo")) en { grupo("encuadre"); toca("video-encuadre-quitar".takeIf { c0.framed } ?: "video-entero"); pon("video-zoom", 2f); val era = c0.cx
            onNodeWithTag("video-marco", useUnmergedTree = true).performTouchInput { down(center); moveBy(Offset(-60f, 0f)) }; waitForIdle(); assertEquals(era, c0.cx); when (como) { "grupo" -> onNodeWithTag("editor-listo").performSemanticsAction(SemanticsActions.OnClick); "salir" -> onNodeWithTag("editor-volver").performSemanticsAction(SemanticsActions.OnClick); else -> runOnIdle { com.allthis.ios.data.Biometrics.background!!() } }; waitForIdle(); assertTrue(c0.cx > era, como) }
    }

    /** A medias, la hora cuadra con lo que dura. */
    @Test fun laHoraCuadra() { VideoProjects.save(p.copy(history = VideoHistory(listOf(VideoEdit().add(p.sources[0]))))).getOrThrow(); val d = com.allthis.ios.ui.VideoDesk(VideoProjects.load(p.id).project!!, null); d.seek(9 * S); d.speedTo(4f); assertEquals(9 * S / 4, d.shown); d.settle(); assertEquals(d.at, d.shown); d.release() }

    /** Cada mando asienta lo que otro había dejado a medias. */
    @Test fun nadaSeQuedaAMedias() {
        val d = com.allthis.ios.ui.VideoDesk(p, null); d.seek(4 * S); d.speedTo(2f); assertEquals(2 * S, d.seen); assertEquals(4 * S, d.at); assertTrue(d.busy && !d.canSplit && d.canUndo); assertEquals(1, f.t.planes.size, "mientras tanto no se prepara nada"); d.speedTo(4f); d.tune { it.copy(volume = 0.5f) }; assertEquals(0.5f, f.t.aspectos.last().parts[0].volume, "se oye con el dedo puesto"); assertEquals(4f, d.project.edit.clips[0].speed, "lo anterior ya está"); d.trimTo(0, true, S); assertEquals(0.5f, d.project.edit.clips[0].volume); d.undo(); assertTrue(!d.busy); assertEquals(0, d.edit.clips[0].from); assertEquals(0.5f, d.edit.clips[0].volume); assertEquals(3, d.project.history.at + 1)
        d.speedTo(4f); d.settle(); assertTrue(!d.busy); assertEquals(3, d.project.history.at + 1)
        d.toggle(); assertTrue(d.playing && f.t.suena); d.speedTo(2f); assertTrue(!d.playing && !f.t.suena, "cambiar la velocidad para el vídeo"); d.release()
    }

    @Test fun seExportaIgualQueSeVe() = en { grupo("encuadre"); toca("video-forma-4:5"); grupo("encuadre"); toca("video-llenar"); toca("video-girar"); grupo("sonido"); toca("video-volumen-menos"); grupo("velocidad"); toca("video-velocidad-150"); grupo("exportar"); assertTrue(texto("editor-medidas").startsWith("1080 × 1350"), texto("editor-medidas")); toca("editor-a-fotos"); espera("editor-exportada"); val v = f.t.planes.last().first; val x = f.exportados.single(); assertEquals(v, x, "es el mismo plan"); assertEquals(1.5f, g.edit.clips[0].speed); assertTrue(x.parts[0].let { it.turns == 1 && it.volume == 0.95f }) }

    @Test fun cabeYSeCaptura() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(500); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun SkikoComposeUiTest.mira(n: String, t: String) { val r = onRoot().fetchSemanticsNode().size; val c = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > r.width + 1 || c.bottom > r.height + 1 || c.height < 44 * 2 - 1 || c.width < 44 * 2 - 1) mal += "$n $t $c" }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w = w, alto = a, letra = l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; ve(5 * S)
            for ((t, cosas) in listOf("velocidad" to listOf("video-velocidad-25", "video-velocidad-mas", "video-velocidad-todos"), "sonido" to listOf("video-sonido-todos", "video-silenciar", "video-salida-mas"), "encuadre" to listOf("video-entero", "video-girar", "video-cy-mas"))) { grupo(t); foto("video_${t}_$n"); mira(n, "editor-listo"); for (x in cosas) { lleva(x); mira(n, x) } } }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { grupo("sonido"); foto("video_sonido_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
