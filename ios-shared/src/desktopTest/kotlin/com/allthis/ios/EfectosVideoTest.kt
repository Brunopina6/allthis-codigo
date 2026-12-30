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
import com.allthis.ios.ui.FxArt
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

/** Los efectos de vídeo. Sus cuentas, su dibujo calculado y la pantalla; lo que pinta Core Image lo prueba el iPhone simulado. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EfectosVideoTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-efectos").toFile().path); VideoEngine.fake = f; p = VideoProjects.create(listOf(archivo(5.0), archivo(4.0, tono = 0.1f)), "Mi viaje/2026", 1000).first.getOrThrow() }
    @After fun luego() { VideoEngine.fake = null }
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private fun plan(e: VideoEdit) = VideoPlan.of(e, p.sources)!!
    private fun VideoEdit.con(i: Int, k: FxKind) = dress(i) { it.copy(fx = VideoFx(k)) }
    /** Un degradado con dibujo, para que se note cualquier cambio. */
    private fun foto(u: Float, v: Float): Int { val on = (u * 8).toInt() % 2 == (v * 6).toInt() % 2; val r = (40 + 100 * u).toInt() + (if (on) 60 else 0); val b = (200 - 150 * v).toInt() + (if (on) 0 else 50); val g = if (on) 150 else 70; return (r shl 16) or (g shl 8) or b }
    private fun pinta(x: VideoFx, t: Long, w: Int = 160, h: Int = 90, alto: Boolean = false): IntArray { val (a, b) = if (alto) h to w else w to h; val k = FxPaint(x.step(t, a / b.toFloat()), a, b, img = ::foto); return IntArray(a * b) { i -> k.at((i % a + 0.5f) / a, (i / a + 0.5f) / b) } }
    private fun lejos(a: IntArray, b: IntArray) = a.indices.sumOf { i -> listOf(16, 8, 0).sumOf { kotlin.math.abs(((a[i] shr it) and 255) - ((b[i] shr it) and 255)) } } / (a.size * 3.0)

    /** Los veintitrés cambian la imagen, son distintos entre sí, y se mueven los que dicen que se mueven y solo esos. */
    @Test fun cadaUnoHaceLoSuyo() { val nada = pinta(VideoFx(), 0); val t = List(12) { it * S / 7 }
        for (alto in listOf(false, true)) { val limpio = pinta(VideoFx(), 0, alto = alto); for (k in FxKind.entries) { val l = t.map { pinta(VideoFx(k, 1f), it, alto = alto) }; assertTrue(l.maxOf { lejos(it, limpio) } > 1.0, "$k no se nota"); assertEquals(k.moves, l.any { lejos(it, l[0]) > 0.3 }, "$k") } }
        val una = FxKind.entries.associateWith { pinta(VideoFx(it, 1f), FxArt.moment(it)) }; for ((a, x) in una) for ((b, y) in una) if (a < b) assertTrue(lejos(x, y) > 1.0, "$a y $b se parecen demasiado"); assertTrue(una.values.all { lejos(it, nada) > 0.8 })
        for (k in FxKind.entries.filter { it.amounts }) assertTrue(t.maxOf { lejos(pinta(VideoFx(k, 0.2f), it), nada) } < t.maxOf { lejos(pinta(VideoFx(k, 1f), it), nada) }, "$k: la intensidad")
        for (k in FxKind.entries.filter { it.random }) assertTrue(t.maxOf { lejos(pinta(VideoFx(k, 1f, seed = 7), it), pinta(VideoFx(k, 1f), it)) } > 0.5, "$k: otra disposición")
    }

    /** En cualquier momento, también a la hora y media, los números son válidos y nada se pasa. */
    @Test fun siempreNumerosValidos() { for (k in FxKind.entries) for (aspect in listOf(9 / 16f, 1f, 16 / 9f)) for (n in 0..400) { val s = VideoFx(k, 1f, 2f, 40_000).step(n * 7_919L * 171, aspect)
        for (v in listOf(s.zoom, s.dx, s.dy, s.angle, s.split, s.glow, s.flash, s.shade, s.vignette, s.band) + s.films.flatMap { listOf(it.dx, it.dy, it.scale, it.alpha) }) assertTrue(!v.isNaN() && !v.isInfinite() && v in -3f..3f, "$k $n $v"); assertTrue(s.zoom >= 1f && s.films.all { it.alpha in 0f..1f && it.scale >= 1f })
        // Las que no se repiten nunca se corren más de lo que sobra al agrandarlas.
        for (q in s.films) if (!q.wraps) assertTrue(kotlin.math.abs(q.dx) <= (1 - 1 / q.scale) / 2 + 1e-4f && kotlin.math.abs(q.dy) <= (1 - 1 / q.scale) / 2 + 1e-4f, "$k: enseña el borde") } }

    /** Menos de tres fogonazos en cualquier segundo, aun con el ritmo al máximo. */
    @Test fun losFogonazosNoSonPeligrosos() { val l = (0L until 20 * 60).map { it * S / 60 }.map { VideoFx(FxKind.FLASH, 1f, VideoFx.FAST).step(it, 1f).flash }; val sube = (1..l.lastIndex).filter { l[it] - l[it - 1] > 0.1f }; assertTrue(sube.isNotEmpty()); assertTrue(l.indices.all { n -> sube.count { it in n until n + 60 } <= 2 }) }

    /** Lo mismo con todos: ni la imagen entera ni ninguno de sus cuartos parpadea más de tres veces en un segundo, aun al máximo y sobre blanco. Un parpadeo son dos cambios contrarios de una décima de la luz. */
    @Test fun ningunoParpadea() { val w = 24; val h = 14; fun luz(c: Int) = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (s, k) -> val v = ((c shr s) and 255) / 255.0; k * if (v <= 0.04) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
        fun peor(l: List<Double>): Int { val cambios = mutableListOf<Int>(); var ref = l[0]; var sube: Boolean? = null; l.forEachIndexed { i, v -> if (sube != true && v - ref >= 0.1) { cambios += i; sube = true; ref = v } else if (sube != false && ref - v >= 0.1) { cambios += i; sube = false; ref = v } else if (sube == true && v > ref || sube == false && v < ref) ref = v }
            return l.indices.maxOf { n -> cambios.count { it in n until n + 30 } } }
        assertTrue(peor(List(60) { if (it % 6 < 3) 1.0 else 0.5 }) > 6, "la propia medida lo nota")
        for (k in FxKind.entries.filter { it.moves }) for (seed in listOf(0, 7)) for (base in listOf(0xFFFFFF, 0xC0C0C0, 0x202020)) { val hojas = mutableMapOf<Pair<PhotoOverlay, Int>, FxMap.Sheet>(); val partes = List(5) { mutableListOf<Double>() }
            for (n in 0 until 30 * 12) { val x = FxPaint(VideoFx(k, 1f, VideoFx.FAST, seed).step(n * S / 30, w / h.toFloat()), w, h, { o, s -> hojas.getOrPut(o to s) { FxMap.film(o, s, 160, 94) } }) { _, _ -> base }; val l = List(w * h) { luz(x.at((it % w + 0.5f) / w, (it / w + 0.5f) / h)) }
                partes[4] += l.average(); for (q in 0..3) partes[q] += l.filterIndexed { i, _ -> (i % w >= w / 2) == (q % 2 == 1) && (i / w >= h / 2) == (q >= 2) }.average() }
            partes.forEachIndexed { q, l -> assertTrue(peor(l) <= 6, "$k, parte $q, base ${base.toString(16)}: ${peor(l) / 2.0} por segundo") } } }

    /** Las franjas de la señal rota se mueven deprisa: juntas ocupan menos de la cuarta parte. */
    @Test fun lasFranjasSonPocas() { for (n in 0..2000) { val s = VideoFx(FxKind.GLITCH, 1f, 2f, 3).step(n * S / 25, 1.5f); assertTrue(s.slips.sumOf { (it.b - it.t).toDouble() } <= 0.21) } }

    /** Al dar la vuelta, la nieve no deja una raya: a los dos lados de la unión hay lo mismo que en cualquier otro sitio. */
    @Test fun lasHojasSeRepitenSinUnion() { for (o in FxFilm.WRAPS - PhotoOverlay.DUST) { val s = FxMap.film(o, 3, 320, 180); fun fila(y: Int) = (0 until s.w).map { x -> s.px[(y * s.w + x) * 4] * s.px[(y * s.w + x) * 4 + 3].let { if (FxFilm(o, 0, 0f, 0f, 1f, false, 1f).way == FxWay.COVER) it else 1f } }
        fun salto(a: Int, b: Int) = fila(a).zip(fila(b)).sumOf { (x, y) -> kotlin.math.abs(x - y).toDouble() }
        val normal = (20 until 160).map { salto(it, it + 1) }.max(); assertTrue(salto(s.h - 1, 0) <= normal * 1.3 + 0.01, "$o: ${salto(s.h - 1, 0)} frente a $normal") } }

    /** El confeti y los demás que caen están repartidos: al bajar no quedan franjas vacías. */
    @Test fun sinFranjasVacias() { for (o in listOf(PhotoOverlay.SNOW, PhotoOverlay.RAIN, PhotoOverlay.CONFETTI, PhotoOverlay.HEARTS)) { val s = FxMap.film(o, 0, 320, 180); val l = List(3) { n -> (n * 60 until (n + 1) * 60).sumOf { y -> (0 until s.w).count { x -> s.px[(y * s.w + x) * 4].let { v -> v > 0.05f } } } }; assertTrue(l.min() > l.max() * 0.4, "$o $l") } }

    @Test fun seGuardaYSeAbre() {
        val e = p.edit.con(0, FxKind.SNOW); VideoProjects.save(p.copy(history = p.history.push(e))).getOrThrow(); val json = File(VideoProjects.dir(p.id), "proyecto.json"); assertTrue("\"version\":10" in json.readText()); assertEquals(e, g)
        // Deshecho aún se puede rehacer: sigue siendo de la versión nueva. Sin ninguno, como siempre.
        VideoProjects.save(p).getOrThrow(); assertTrue("\"version\":10" !in json.readText() && "\"fx\"" !in json.readText())
        // Lo que no se ve no se guarda, y los números raros se arreglan.
        assertNull(VideoFx().clamped()); assertNull(p.edit.dress(0) { it.copy(fx = VideoFx(pace = 2f, seed = 9)) }.clips[0].fx); assertEquals(VideoFx(FxKind.SNOW, 1f, VideoFx.SLOW), VideoFx(FxKind.SNOW, 9f, Float.NEGATIVE_INFINITY).clamped()); assertEquals(VideoFx(FxKind.MIRROR), VideoFx(FxKind.MIRROR, 0.3f, 2f, 5).clamped())
    }

    @Test fun alMontar() {
        val e = p.edit.con(0, FxKind.RAIN); assertEquals(FxKind.RAIN, plan(e).parts[0].fx!!.kind); assertTrue(plan(e).dressed && !plan(p.edit).dressed); assertNull(plan(e).bare().parts[0].fx); assertTrue(plan(e).sameCuts(plan(p.edit)), "cambiar el efecto no prepara nada de nuevo")
        // Dividido, los dos lados lo llevan y no hay salto: cuenta el tiempo del resultado. Y en todos.
        val x = e.split(2 * S) { S / 30 }!!; assertEquals(listOf(FxKind.RAIN, FxKind.RAIN, null), x.clips.map { it.fx?.kind }); assertEquals(listOf(FxKind.RAIN, FxKind.RAIN), e.fxAll(0).clips.map { it.fx?.kind }); assertEquals(p.edit, e.fxAll(1)); assertEquals(FxKind.RAIN, e.move(0, 1).clips[1].fx?.kind); assertEquals(FxKind.RAIN, e.duplicate(0).clips[1].fx?.kind)
        // Los de encima no llevan.
        assertNull(VideoTop(p.edit.clips[0].copy(fx = VideoFx(FxKind.RAIN)), 1, 0).clamped().clip.fx)
    }

    // --- La pantalla ---
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store(); setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction { acercaA(tag); val n = onNodeWithTag(tag)
        if (hay("editor-panel")) { val panel = onNodeWithTag("editor-panel"); val c = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y; val d = if (y < c.top) y - c.top else (y + s.size.height - c.bottom).coerceAtLeast(0f); if (d != 0f) runCatching { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, d) } }; waitForIdle() }
        runCatching { n.performScrollTo() }; waitForIdle(); return n }
    private fun SkikoComposeUiTest.toca(t: String) { if (t.startsWith("editor-des") || t.startsWith("editor-re")) onNodeWithTag(t).performClick() else lleva(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { lleva(t).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config.let { c -> (c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString() }
    private fun SkikoComposeUiTest.puede(t: String) = SemanticsProperties.Disabled !in onNodeWithTag(t).fetchSemanticsNode().config
    private fun SkikoComposeUiTest.suena(t: Long) { runOnIdle { f.t.time(t) }; waitForIdle() }

    @Test fun elegirCambiarDeshacerYExportar() = en {
        va(S); toca("editor-grupo-efecto"); assertTrue(!hay("efecto-intensidad") && hay("efecto-grano")); toca("efecto-leak"); assertEquals(VideoFx(FxKind.LEAK), g.clips[0].fx); assertTrue(f.t.suena, "los que se mueven se ven moviéndose"); toca("efecto-ver"); assertTrue(!f.t.suena)
        pon("efecto-intensidad", 0.5f); assertEquals(0.5f, g.clips[0].fx!!.amount); pon("efecto-ritmo", 1.5f); assertEquals(1.5f, g.clips[0].fx!!.pace); toca("efecto-otra"); assertEquals(7, g.clips[0].fx!!.seed); pon("efecto-bordes", 0.4f); assertEquals(0.4f, g.clips[0].fx!!.vignette)
        // Otro tipo, de otro grupo; el grano y los bordes se quedan.
        toca("efectos-shape"); assertTrue("Luz cálida" in dice("efecto-puesto")); toca("efecto-mirror"); assertEquals(VideoFx(FxKind.MIRROR, vignette = 0.4f), g.clips[0].fx); assertTrue(!hay("efecto-intensidad") && !hay("efecto-ritmo") && !f.t.suena)
        toca("efecto-todos"); assertEquals(List(2) { FxKind.MIRROR }, g.clips.map { it.fx?.kind }); toca("editor-deshacer"); assertNull(g.clips[1].fx); toca("editor-deshacer"); assertEquals(FxKind.LEAK, g.clips[0].fx!!.kind); toca("editor-rehacer")
        toca("efecto-ninguno"); assertEquals(VideoFx(vignette = 0.4f), g.clips[0].fx); toca("efecto-pixels".let { toca("efectos-screen"); it })
        toca("editor-listo"); while (hay("editor-atras-fila")) toca("editor-atras-fila"); toca("editor-grupo-exportar"); toca("editor-a-fotos"); waitUntil(timeoutMillis = 20_000) { f.exportados.isNotEmpty() }; assertEquals(FxKind.PIXELS, f.exportados.last().parts[0].fx!!.kind); assertEquals(9 * S, f.exportados.last().duration)
    }

    /** Probar efectos al final del último trozo, o cerca de un corte, no se va a otro trozo ni cambia el que no es. */
    @Test fun probarNoSaleDelTrozo() = en {
        va(8 * S + S / 2); toca("editor-grupo-efecto"); toca("efectos-air"); toca("efecto-snow"); assertTrue(f.t.suena); assertTrue(f.t.sitios.last() in 5 * S until 8 * S, "empieza algo antes, en su trozo"); suena(9 * S - S / 100); assertTrue(!f.t.suena, "se para antes de acabar"); assertEquals(8 * S + S / 2, f.t.sitios.last(), "vuelve a la marca")
        toca("efecto-rain"); assertEquals(listOf(null, FxKind.RAIN), g.clips.map { it.fx?.kind }); assertTrue(f.t.suena && f.t.sitios.last() >= 5 * S); toca("efecto-ver"); assertTrue(!f.t.suena)
        // Cerca del corte, en el primero.
        va(4 * S + S / 2); toca("efecto-fog"); suena(5 * S - S / 100); assertTrue(!f.t.suena); toca("efecto-snow"); assertEquals(listOf(FxKind.SNOW, FxKind.RAIN), g.clips.map { it.fx?.kind }); toca("efecto-ver")
        // Si lo ha puesto en marcha el usuario, cerrar el panel no lo para.
        toca("video-reproducir"); assertTrue(f.t.suena); toca("editor-listo"); assertTrue(f.t.suena)
    }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return; p = p.copy(history = VideoHistory(listOf(p.edit.con(0, FxKind.CONFETTI)))); VideoProjects.save(p).getOrThrow()
        for ((w, letra) in listOf(320 to 1f, 320 to 2f, 430 to 1f, 430 to 2f)) en(w, if (w == 320) 568 else 932, letra, 2f) { fun foto(n: String) { waitForIdle(); Thread.sleep(1500); waitForIdle(); File(out, "efectos-$n-$w-${(letra * 100).toInt()}.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            va(S); toca("editor-grupo-efecto"); foto("panel"); lleva("efecto-grano"); foto("mandos") }
        // Cada uno, en cuatro momentos.
        val a = 160; val b = 90; val k = FxKind.entries; val img = java.awt.image.BufferedImage(4 * a, k.size * b, java.awt.image.BufferedImage.TYPE_INT_RGB); k.forEachIndexed { n, x -> for (c in 0..3) img.setRGB(c * a, n * b, a, b, FxArt.pixels(VideoFx(x, 1f), FxArt.moment(x) + c * S / 6, a, b), 0, a) }; javax.imageio.ImageIO.write(img, "png", File(out, "efectos-lamina.png")) }
}
