package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.data.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pasar un montaje a otro formato colocando cada trozo. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ReencuadreTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject
    private val out = File((System.getenv("ALLTHIS_CAPTURAS_ALLEDIT") ?: "build/capturas-editor") + "/reencuadre").apply { mkdirs() }
    private fun archivo(s: Double, w: Int = 1920, h: Int = 1080) = File.createTempFile("ficticio", ".mov").apply { writeText("$w;$h;${(s * S).toLong()};30;true"); deleteOnExit() }.path
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-reencuadre").toFile().path); VideoEngine.fake = f
        // Cuatro bandas de lado a lado y un punto arriba: se ve qué parte queda y si está girada o reflejada.
        f.pinta = { im -> im.createGraphics().apply { listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).forEachIndexed { i, c -> color = c; fillRect(im.width * i / 4, 0, im.width / 4 + 1, im.height) }; color = Color.WHITE; fillOval(im.width / 2 - im.height / 16, im.height / 10, im.height / 8, im.height / 8); dispose() } }
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, 1080, 1920), archivo(8.0)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { PhotoExporter.forget(p.id); VideoShelf.say(null); VideoShelf.seen(); VideoEngine.fake = null }
    private val g get() = VideoProjects.load(p.id).project!!
    private fun src(n: Int, w: Int, h: Int) = VideoSource("video-$n.mov", w, h, 10 * S, 30f)
    private fun parte(e: VideoEdit, l: List<VideoSource>, i: Int) = VideoPlan.of(e, l, 1920)!!.let { q -> q.parts[i].let { Triple((q.width / 2f - it.x) / it.w, (q.height / 2f - it.y) / it.h, it) } }

    /** Lo que estaba en el centro sigue en el centro en cualquier formato si cabe, y al volver queda igual. */
    @Test fun elCentroSeQueda() { val l = listOf(src(1, 1920, 1080), src(2, 1080, 1920), src(3, 1440, 1080)); val base = l.foldIndexed(VideoEdit()) { i, e, s -> e.add(s, i - 1) }
        for (de in listOf(null) + VideoEdit.SHAPES) for (a in listOf(null) + VideoEdit.SHAPES) for (t in 0..3) for (flip in listOf(false, true)) { val e = base.copy(shape = de, clips = base.clips.mapIndexed { i, c -> c.copy(fill = true, zoom = 1f + i * 0.3f, cx = 0.3f + 0.2f * i, cy = 0.6f, turns = if (i == 0) 0 else t, flip = flip) }); val q = VideoReframe(a).onto(e, l); assertEquals(a, q.shape); assertEquals(q, q.sane(l))
            for (i in 0..2) { val (u, v, antes) = parte(e, l, i); val (x, y, luego) = parte(q, l, i); val w = VideoPlan.of(q, l, 1920)!!.width; val h = VideoPlan.of(q, l, 1920)!!.height
                // Si no llega, se queda en el borde: nunca deja un hueco.
                fun va(u: Float, lado: Int, mide: Float) = u.coerceIn(minOf(0.5f, lado / 2f / mide), maxOf(0.5f, 1 - lado / 2f / mide))
                assertTrue(abs(x - va(u, w, luego.w)) < 0.004f && abs(y - va(v, h, luego.h)) < 0.004f, "$de → $a, trozo $i, giro $t: $u $v → $x $y")
                assertTrue(luego.x <= 1 && luego.y <= 1 && luego.x + luego.w >= w - 1 && luego.y + luego.h >= h - 1, "llena"); assertTrue(antes.w > 0) }
            if (de == a) assertEquals(e, q, "sin cambiar nada, tal cual") } }
    @Test fun enterosYLlenos() { val l = listOf(src(1, 1920, 1080), src(2, 1080, 1920)); val e = l.foldIndexed(VideoEdit()) { i, e, s -> e.add(s, i - 1) }; val q = VideoReframe("9:16"); assertEquals(e.clips, q.onto(e, l).clips, "enteros y centrados siguen así"); val lleno = q.all(e, l, true).onto(e, l); assertTrue(lleno.clips.all { it.fill && it.cx == 0.5f && it.cy == 0.5f })
        val mio = q.with(e.clips[0], ReframeShot("video-1.mov", true, 1f, 0.9f)); assertEquals(1f, mio.onto(e, l).clips[0].cx, 0.05f); assertEquals(mio.onto(e, l).clips[0].cx, mio.all(e, l, true).onto(e, l).clips[0].cx, "llenar todos no descoloca lo puesto"); assertEquals(e.clips, mio.all(e, l, false).onto(e, l).clips)
        // De otro archivo no vale: el trozo se ha cambiado mientras tanto.
        assertEquals(e.clips, q.with(e.clips[0], ReframeShot("video-9.mov", true)).onto(e, l).clips); assertEquals(VideoEdit(), q.onto(VideoEdit(), l)); assertNull(q.plan(e, emptyList())) }
    /** Pegado arriba, sin imagen en el centro: al ampliarse sigue arriba, no salta abajo. */
    @Test fun elBordeSeQueda() { val s = src(1, 1920, 1080); for ((y, va) in listOf(0f to 0f, 1f to 1f)) { val e = VideoEdit(shape = "9:16").add(s).dress(0) { it.copy(zoom = 1.5f, cy = y) }; val r = VideoReframe("16:9"); assertEquals(va, r.onto(e, listOf(s)).clips[0].cy)
            // Y al tocarla parte de donde se ve.
            val c = e.clips[0]; val was = r.plan(e, listOf(s), e.shape)!!; val now = r.plan(e, listOf(s))!!; val q = VideoReframe.drag(r.shot(c, s, was), c, s, now, 0f, if (y == 0f) -0.01f else 0.01f, 1f); assertEquals(va, r.with(c, q).onto(e, listOf(s)).clips[0].cy, 0.03f) } }
    /** Saber si algo cambia, sin rehacer el montaje, dice lo mismo que rehacerlo. */
    @Test fun cambiaONo() { val l = listOf(src(1, 1920, 1080), src(2, 1080, 1920)); val e = l.foldIndexed(VideoEdit()) { i, e, s -> e.add(s, i - 1) }; val r = VideoReframe(null); val b = r.before(e, l); for (q in listOf(r, r.copy(shape = "1:1"), r.all(e, l, true), r.all(e, l, false), r.with(e.clips[1], b.getValue(2)), r.with(e.clips[1], b.getValue(2).copy(zoom = 2f)), r.with(e.clips[0], ReframeShot("video-9.mov", true)))) assertEquals(q.onto(e, l) != e, q.changes(e, b), "$q") }
    /** Con el dedo, lo mismo que en el editor; en el borde se para, y al volver responde en el acto. */
    @Test fun arrastrar() { val s = src(1, 1920, 1080); val e = VideoEdit().add(s); val r = VideoReframe("9:16"); val now = r.plan(e, listOf(s))!!; val c = e.clips[0]; var q = ReframeShot(c.file, true); var d = c.copy(fill = true)
        for (dx in listOf(0.2f, -0.5f, 0.1f)) { q = VideoReframe.drag(q, c, s, now, dx, 0.3f, 1f); d = VideoFrames.drag(d, s, now, dx, 0.3f, 1f); assertEquals(d.cx, r.with(c, q).onto(e, listOf(s)).clips[0].cx, 0.002f) }
        q = VideoReframe.drag(q, c, s, now, 9f, 0f, 1f); assertEquals(0f, r.with(c, q).onto(e, listOf(s)).clips[0].cx, 0.001f); q = VideoReframe.drag(q, c, s, now, -0.1f, 0f, 1f); assertTrue(r.with(c, q).onto(e, listOf(s)).clips[0].cx > 0.01f); assertEquals(VideoClip.ZOOM, VideoReframe.drag(q, c, s, now, 0f, 0f, 99f).zoom)
        for (k in listOf(c, c.copy(from = 0, to = VideoClip.LEAST), c.copy(from = 9 * S))) assertTrue(VideoReframe.moments(k, s).let { m -> m.size == 3 && m == m.sorted() && m.all { it in k.from until k.to } }) }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, tema: String = "sage", block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); irAlGrupo("formato"); toca("video-reencuadrar"); waitForIdle(); Thread.sleep(150); waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.colores(y: Float = 0.6f): List<String> { waitForIdle(); Thread.sleep(250); waitForIdle(); val m = onNodeWithTag("reencuadre-vista").captureToImage().toPixelMap(); return listOf(0.04f, 0.5f, 0.96f).map { x -> m[(m.width * x).toInt(), (m.height * y).toInt()].let { c -> if (c.red > 0.6f && c.green > 0.6f) "amarillo" else if (c.red > 0.6f) "rojo" else if (c.green > 0.6f) "verde" else if (c.blue > 0.6f) "azul" else "negro" } } }

    /** Todo de una vez: se ve antes, se aplica en un paso y se deshace en otro. */
    @Test fun deTumbadoAVertical() = en { val antes = g.edit; onNodeWithTag("reencuadre-aplicar").assertIsNotEnabled(); toca("reencuadre-forma-9:16"); toca("reencuadre-llenar-todos"); assertEquals(antes, g.edit, "aún no cambia nada"); pon("reencuadre-x", 1f); assertEquals(listOf("azul", "amarillo", "amarillo"), colores())
        onNodeWithTag("reencuadre-trozo").performScrollTo(); toca("reencuadre-trozo-3"); assertTrue("3 de 3" in onNodeWithTag("reencuadre-trozo").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()); pon("reencuadre-x", 0f); assertEquals(listOf("rojo", "rojo", "verde"), colores()); onNodeWithTag("reencuadre-aplicar").assertIsEnabled(); toca("reencuadre-aplicar"); assertTrue(!hay("reencuadre-vista"))
        val q = g.edit; assertEquals("9:16", q.shape); assertTrue(q.clips.all { it.fill }); assertEquals(listOf(1f, 0.5f, 0f), q.clips.map { it.cx }); assertEquals(antes.copy(shape = "9:16", clips = antes.clips.mapIndexed { i, c -> c.copy(fill = true, cx = listOf(1f, 0.5f, 0f)[i]) }), q); assertEquals(2, g.history.states.size); toca("editor-deshacer"); assertEquals(antes, g.edit) }
    @Test fun conElDedo() = en { toca("reencuadre-forma-9:16"); toca("reencuadre-llenar"); val medio = colores(); onNodeWithTag("reencuadre-vista").performTouchInput { down(center); repeat(10) { moveBy(Offset(width * 0.1f, 0f), 1) }; up() }; waitForIdle(); assertTrue(colores() != medio && colores()[0] in listOf("rojo", "verde"), "${colores()}"); toca("reencuadre-aplicar"); assertTrue(abs(g.edit.clips[0].cx - 0.037f) < 0.005f, "${g.edit.clips[0].cx}"); assertEquals(false, g.edit.clips[2].fill) }
    /** Dos pasos del dedo sin volver a dibujar entre medias: cuentan los dos. */
    @Test fun nadaSePierde() { var r = VideoReframe("9:16"); val s = src(1, 1920, 1080); val e = VideoEdit().add(s).dress(0) { it.copy(fill = true) }; val c = e.clips[0]; val was = r.plan(e, listOf(s), null)!!; val now = r.plan(e, listOf(s))!!; repeat(2) { r = r.with(c, VideoReframe.drag(r.shot(c, s, was), c, s, now, 0.1f, 0f, 1.1f)) }; val q = r.shot(c, s, was); assertEquals(1.21f, q.zoom, 0.001f); assertTrue(q.u < 0.45f) }
    @Test fun avisaDelEfecto() { VideoProjects.save(p.copy(history = p.history.push(p.edit.dress(0) { it.copy(fx = VideoFx(FxKind.MIRROR)) }))); en { assertTrue("Espejo" in onNodeWithTag("reencuadre-efecto").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()); toca("reencuadre-trozo-2"); assertTrue(!hay("reencuadre-efecto")) } }
    /** Girado y en espejo se ve como saldrá. */
    @Test fun giradoYEnEspejo() { VideoProjects.save(p.copy(history = p.history.push(p.edit.dress(0) { it.copy(flip = true) }))); en { assertEquals("amarillo" to "rojo", colores().let { it[0] to it[2] }) }
        VideoProjects.save(p.copy(history = p.history.push(p.edit.copy(shape = "9:16").dress(0) { it.copy(turns = 1) }))); en { assertEquals("rojo", colores(0.1f)[1]); assertEquals("amarillo", colores(0.9f)[1]) } }
    /** Salir con algo a medias pregunta; sin nada, no. */
    @Test fun salir() = en { onNodeWithContentDescription("Volver").performClick(); waitForIdle(); assertTrue(!hay("reencuadre-vista")); toca("video-reencuadrar"); toca("reencuadre-forma-1:1"); onNodeWithContentDescription("Volver").performClick(); waitForIdle(); toca("reencuadre-seguir"); assertTrue(hay("reencuadre-vista")); toca("reencuadre-restablecer"); onNodeWithTag("reencuadre-aplicar").assertIsNotEnabled(); toca("reencuadre-forma-1:1"); onNodeWithContentDescription("Volver").performClick(); waitForIdle(); toca("reencuadre-salir"); assertTrue(!hay("reencuadre-vista")); assertEquals(p.edit, g.edit) }
    /** Un bloqueo en medio no pierde lo colocado. */
    @Test fun trasElBloqueo() = runSkikoComposeUiTest(Size(390f, 844f)) { val b = Biometrics; b.available = "Face ID"; b.succeed = true; val store = Store().apply { update { it.copy(animationsOn = false, lockOn = true, lockAfterSeconds = 0) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); irAlGrupo("formato"); toca("video-reencuadrar"); toca("reencuadre-forma-4:5"); toca("reencuadre-llenar")
        b.succeed = false; runOnIdle { b.background!!() }; waitForIdle(); assertTrue(hay("bloqueo") && !hay("reencuadre-vista")); b.succeed = true; runOnIdle { b.foreground!!() }; waitForIdle(); assertTrue(hay("reencuadre-vista")); toca("reencuadre-aplicar"); assertEquals("4:5", g.edit.shape); assertTrue(g.edit.clips[0].fill) }

    private fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(400); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((w, alto, letra) in listOf(Triple(320, 568, 1f), Triple(320, 568, 2f), Triple(430, 932, 1f), Triple(430, 932, 2f))) en(w, alto, letra, 2f, if (w == 430 && letra == 1f) "obsidian" else "sage") { toca("reencuadre-forma-9:16"); toca("reencuadre-llenar-todos"); onNodeWithTag("reencuadre-llenar-todos").performScrollTo(); foto("$w-${(letra * 100).toInt()}"); if (w == 430) { toca("reencuadre-forma-16:9"); onNodeWithTag("reencuadre-zoom").performScrollTo(); foto("abajo-$w-${(letra * 100).toInt()}") } } }
}
