package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.over
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.PixelRows
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoExport
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoLayers
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoRequest
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSpan
import com.allthis.ios.data.VideoTone
import com.allthis.ios.data.duplicateLayers
import com.allthis.ios.data.endOf
import com.allthis.ios.data.layerLanes
import com.allthis.ios.data.paged
import com.allthis.ios.data.placeLayer
import com.allthis.ios.data.shots
import com.allthis.ios.data.shownAt
import com.allthis.ios.data.startOf
import com.allthis.ios.data.trimLayer
import com.allthis.ios.data.units
import com.allthis.ios.data.wholeLayer
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4f: textos, pegatinas y formas encima del vídeo. El vídeo es de mentira; lo que se dibuja encima, de verdad. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoCapasTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-capas").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, tono = 0.1f)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.heard(p.id); VideoEngine.fake = null; VideoEngine.painter = true }

    // --- Las cuentas ---
    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f); private val b = VideoSource("video-b.mov", 1920, 1080, 6 * S, 30f); private val dos = listOf(a, b)
    private val solo = VideoEdit().add(a).add(b)
    private fun forma(id: Int, grupo: Int = 0) = DesignItem(id, DesignKind.SHAPE, 500f, 500f, 200f, 200f, group = grupo)
    private fun hoja(vararg i: DesignItem) = DesignPage(2048, 1152, background = null, items = i.toList())
    private fun VideoEdit.con(id: Int, t: Long, dura: Long = VideoSpan.FIRST): VideoEdit { val q = layers?.page ?: hoja(); val e = paged(q.copy(items = q.items + forma(id)), t); return if (dura == VideoSpan.FIRST) e else e.trimLayer(id, false, t + dura) }
    private fun VideoEdit.va(id: Int) = layers!!.span(id)!!.let { startOf(it) to endOf(it) }

    @Test fun vaConSuImagen() {
        val e = solo.con(1, 4 * S); assertEquals(4 * S to 7 * S, e.va(1))
        // Recortar por delante, acelerar o mover el trozo: sigue apareciendo en la misma imagen.
        assertEquals(2 * S to 5 * S, e.trim(0, 2 * S, 10 * S, a).va(1)); assertEquals(2 * S to 5 * S, e.speed(0, 2f).va(1)); assertEquals(10 * S to 13 * S, e.move(0, 1).va(1))
        // Si su imagen se recorta por delante, empieza en el borde que queda; por detrás, acaba con su trozo.
        assertEquals(0L to 3 * S, e.trim(0, 6 * S, 10 * S, a).va(1)); assertEquals(0L to 3 * S, e.trim(0, 0, 2 * S, a).va(1)); assertEquals(S / 2 to 7 * S / 2, e.trim(0, 0, 7 * S / 2, a).va(1)); assertEquals(4 * S to 7 * S, e.trim(0, 0, 5 * S, a).va(1))
        // Al dividir va con su lado; al quitar ese lado se va, y con el otro, no.
        val c = e.split(3 * S) { 8000 }!!; assertEquals(4 * S to 7 * S, c.va(1)); assertEquals(c.clips[1].id, c.layers!!.spans[0].clip); assertNull(c.remove(1).layers); assertEquals(S to 4 * S, c.remove(0).va(1))
        val d = e.split(5 * S) { 8000 }!!; assertEquals(d.clips[0].id, d.layers!!.spans[0].clip); assertEquals(1, e.duplicate(0).layers!!.spans.size); assertEquals(4 * S, e.duplicate(0).va(1).first)
        // Quitar un trozo duplicado no la pasa al otro.
        assertNull(e.duplicate(0).remove(0).layers)
    }

    /** «Todo el vídeo» no depende de ningún trozo. */
    @Test fun todoElVideoSigueSiendoTodo() {
        val e = solo.con(1, 4 * S).wholeLayer(1); assertEquals(VideoSpan.WHOLE, e.layers!!.spans[0].clip)
        for (o in listOf(e.move(0, 1), e.split(3 * S) { 8000 }!!.move(0, 2), e.trim(0, 2 * S, 5 * S, a), e.speed(0, 2f))) assertEquals(0L to o.duration, o.va(1))
        assertEquals(0L to 6 * S, e.remove(0).va(1)); assertNull(e.remove(0).remove(0).layers)
        val q = p.edit.con(1, 4 * S).wholeLayer(1); guarda(q); assertEquals(q.layers, VideoProjects.load(p.id).project!!.edit.layers)
        // Con menos que todo, vuelve a ir con su trozo.
        val c = e.trimLayer(1, false, 5 * S); assertEquals(e.clips[0].id, c.layers!!.spans[0].clip); assertEquals(0L to 5 * S, c.va(1)); assertEquals(6 * S to 11 * S, c.move(0, 1).va(1)); assertEquals(2 * S to 16 * S, e.trimLayer(1, true, 2 * S).va(1))
    }

    /** Un corte casi nunca cae justo en un fotograma: lo puesto ahí es del trozo que empieza. */
    @Test fun enUnCorteQueNoCaeEnUnFotograma() {
        val r = VideoEdit().add(a.copy(duration = 2_404_800)).add(b); val t = r.start(1); assertEquals(2_404_800, t); assertEquals(2_408_000, r.shownAt(t, 8000)); assertEquals(2_400_000, r.shownAt(t - 1, 8000)); assertEquals(2_408_000, r.shownAt(2_409_000, 8000))
        val e = r.con(1, r.shownAt(t, 8000)); assertEquals(r.clips[1].id, e.layers!!.spans[0].clip); assertEquals(2_408_000, e.over(8000).single().start); assertEquals(1, e.remove(0).layers!!.page.items.size); assertNull(e.remove(1).layers)
    }

    /** Muy pocos fotogramas por segundo y muy corta: se ve en uno. */
    @Test fun ningunaSePierdeEntreDosFotogramas() { val f5 = S / 5; for (t in listOf(S + 1000, 16 * S - 30_000)) { val o = solo.con(1, t, VideoClip.LEAST).over(f5).single(); assertTrue(o.length > 0 && o.start % f5 == 0L && o.start + o.length <= 16 * S, "$t") } }

    /** Al juntar dos con tiempos distintos van a la vez, en una sola barra. */
    @Test fun unConjuntoVaALaVez() {
        val e = solo.con(1, S).con(2, 8 * S); assertEquals(2, e.units.size); val g = e.paged(e.layers!!.page.let { q -> q.copy(items = q.items.map { it.copy(group = 4) }) }, 0); assertEquals(1, g.units.size); assertEquals(g.va(1), g.va(2)); assertEquals(S to 4 * S, g.va(2))
    }

    @Test fun cuandoSeVe() {
        val e = solo.con(1, 4 * S); assertEquals(12 * S to 15 * S, e.placeLayer(1, 12 * S).va(1)); assertEquals(5 * S to 7 * S, e.trimLayer(1, true, 5 * S).va(1)); assertEquals(4 * S to 9 * S, e.trimLayer(1, false, 9 * S).va(1))
        // Llevada al final se queda pegada a él; ninguna se pierde detrás.
        val todo = e.trimLayer(1, false, 16 * S); assertEquals(VideoSpan.ENDLESS, todo.layers!!.spans[0].length); assertEquals(4 * S to 20 * S, todo.add(VideoSource("video-c.mov", 1920, 1080, 4 * S)).va(1))
        assertEquals(0L to 16 * S, e.wholeLayer(1).va(1)); assertTrue(e.placeLayer(1, 99 * S).va(1).let { it.first < 16 * S && it.second == 16 * S }); assertTrue(e.trimLayer(1, true, 99 * S).va(1).let { it.second - it.first > 0 })
        // Un conjunto se mueve entero y es una sola barra; una copia lleva su mismo tiempo.
        val g = solo.paged(hoja(forma(1, 5), forma(2, 5), forma(3)), S); assertEquals(listOf(setOf(1, 2), setOf(3)), g.units.map { it.ids }); val h = g.placeLayer(2, 5 * S); assertEquals(listOf(5 * S, 5 * S, S), listOf(1, 2, 3).map { h.va(it).first }); assertEquals(mapOf(1 to 0, 3 to 1), g.layerLanes())
        val (i, nuevas) = h.duplicateLayers(h.layers!!.page, setOf(1, 2)); assertEquals(2, nuevas.size); assertTrue(nuevas.all { i.va(it) == h.va(1) }); assertEquals(3, i.units.size)
        assertEquals(VideoLayers.LIMIT, solo.paged(hoja(*Array(60) { forma(it + 1) }), 0).layers!!.page.items.size)
    }

    /** Los tramos cubren el vídeo entero sin huecos, y cada fotograma lleva las capas que le tocan. */
    @Test fun losTramos() {
        for (v in listOf(1f, 0.7f, 1.5f, 0.25f)) {
            val e = solo.speed(0, v).con(1, S).con(2, 3 * S).con(3, solo.speed(0, v).start(1) - S, 2 * S).con(4, 0, VideoSpan.ENDLESS); val plan = VideoPlan.of(e, dos)!!; val l = plan.shots
            var t = 0L; for (s in l) { assertEquals(t, s.start); assertTrue(s.length > 0); t += s.length; val q = plan.parts[s.part]; assertTrue(s.start >= q.start && s.start + s.length <= q.start + q.length) }; assertEquals(plan.duration, t)
            for (n in 0 until plan.duration / plan.frame) { val x = n * plan.frame; val s = l.last { it.start <= x }; assertEquals(plan.over.filter { x >= it.start && x < it.start + it.length }.map { it.id }, s.ids, "$v, fotograma $n") }
            // Puesta en un fotograma, empieza en ese: ni antes ni uno después.
            val m = 40 * plan.frame; val o = VideoPlan.of(solo.speed(0, v).con(9, m), dos)!!.over.single(); assertEquals(m to 3 * S, o.start to o.length, "$v")
        }
        assertEquals(2, VideoPlan.of(solo, dos)!!.shots.size)
    }

    // --- El dibujo que se entrega al iPhone ---
    @Test fun elSello() {
        // Un punto rojo opaco y otro blanco a medias en un cuadro de 8 × 6.
        val filas = object : PixelRows { override fun row(y: Int, out: IntArray) { out.fill(0); if (y == 2) out[3] = 0xFFFF0000.toInt(); if (y == 4) out[5] = 0x80FFFFFF.toInt() } }
        val s = VideoTone.stamp(filas, 8, 6); assertEquals(listOf(3, 2, 3, 3), listOf(s.x, s.y, s.w, s.h)); assertEquals(36, s.px.size); fun px(x: Int, y: Int) = List(4) { s.px[(y * 3 + x) * 4 + it].toInt() and 255 }
        // Azul, verde, rojo y opacidad, multiplicados por ella.
        assertEquals(listOf(0, 0, 255, 255), px(0, 0)); assertEquals(listOf(128, 128, 128, 128), px(2, 2)); assertEquals(listOf(0, 0, 0, 0), px(1, 1))
        assertEquals(0, VideoTone.stamp(object : PixelRows { override fun row(y: Int, out: IntArray) = out.fill(0) }, 8, 6).px.size)
        // Los extremos no cambian y todo sube seguido.
        assertEquals(0 to 255, VideoTone.table[0] to VideoTone.table[255]); assertTrue(VideoTone.table.toList().zipWithNext().all { (x, y) -> x <= y }); assertTrue(VideoTone.table[128] in 110..122)
    }

    // --- Guardar ---
    private val json get() = File(VideoProjects.dir(p.id), "proyecto.json")
    private fun guarda(e: VideoEdit) = p.copy(history = VideoHistory(listOf(p.edit, e), 1)).also { VideoProjects.save(it).getOrThrow() }

    @Test fun seGuardaYSeLee() {
        assertTrue("layers" !in json.readText()); assertTrue("\"version\":1" in json.readText())
        val e = p.edit.con(1, 4 * S); val q = guarda(e); assertTrue("\"version\":6" in json.readText()); assertEquals(q.history, VideoProjects.load(p.id).project!!.history)
        // Una capa sin su tiempo o de un trozo que no está no se inventa: se quita, y se avisa.
        guarda(e.copy(layers = VideoLayers(hoja(forma(1), forma(2), forma(3)), e.layers!!.spans + VideoSpan(3, 77, 0)))); VideoProjects.load(p.id).let { assertTrue(it.cut); assertEquals(listOf(1), it.project!!.edit.layers!!.page.items.map { i -> i.id }) }
        // Una imagen de otro sitio no entra.
        assertNull(VideoLayers.clean(hoja(forma(1).copy(kind = DesignKind.IMAGE, file = "../fuera.jpg", fileW = 10, fileH = 10)), listOf(VideoSpan(1, 1, 0))))
        val c = VideoProjects.duplicate(q).getOrThrow(); assertEquals(e.layers, VideoProjects.load(c.id).project!!.edit.layers)
    }

    @Test fun sinQuienDibujeNoSeExporta() {
        val q = guarda(p.edit.con(1, 4 * S)); VideoExport.render(q, VideoRequest(), { false }, {}).let { assertTrue("no se han podido preparar" in it.error!!, it.error); assertNull(it.path) }; assertTrue(f.exportados.isEmpty())
        // Sin nada encima no hace falta.
        assertNull(VideoExport.render(guarda(p.edit), VideoRequest(), { false }, {}).error)
    }

    // --- En la pantalla ---
    private val g get() = VideoProjects.load(p.id).project!!; private val capas get() = g.edit.layers
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Long) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.escribe(t: String) { toca("editor-grupo-texto"); onNodeWithTag("diseno-escribir").performTextInput(t); toca("diseno-escribir-ok") }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()

    @Test fun unTextoDePrincipioAFin() = en {
        va(4 * S); escribe("Hola verano"); val c = capas!!; assertEquals("Hola verano", c.page.items.single().text); assertEquals(4 * S to 7 * S, g.edit.va(1)); assertEquals(2048 to 1152, c.page.width to c.page.height)
        // Elegido, con sus herramientas y su barra; el reproductor no se vuelve a preparar.
        assertEquals(1, f.t.planes.size); assertTrue(f.t.aspectos.isEmpty()); assertTrue(hay("diseno-h-font") && hay("video-capas-lienzo")); assertTrue("se ve de 4 segundos a 7 segundos" in dice("video-capa-1"), dice("video-capa-1"))
        // Se arrastra sobre la imagen, y es un solo paso.
        val antes = c.page.items.single(); onNodeWithTag("video-capas-lienzo").performTouchInput { down(center); repeat(6) { moveBy(Offset(0f, 8f)) }; up() }; waitForIdle(); val y = capas!!.page.items.single().y; assertTrue(y > antes.y + 50, "$y"); toca("editor-deshacer"); assertEquals(antes, capas!!.page.items.single()); toca("editor-rehacer")
        // Cuándo se ve, sin arrastrar.
        toca("capa-tiempo"); pon("capa-aparece", 5 * S); pon("capa-desaparece", 9 * S); assertEquals(5 * S to 9 * S, g.edit.va(1)); va(2 * S); toca("capa-marca"); assertEquals(2 * S to 6 * S, g.edit.va(1)); va(3 * S); toca("capa-acabar"); assertEquals(2 * S to 3 * S, g.edit.va(1)); toca("capa-todo"); assertEquals(0L to 16 * S, g.edit.va(1))
        toca("editor-listo"); toca("diseno-duplicar"); assertEquals(2, capas!!.page.items.size); assertEquals(g.edit.va(1), g.edit.va(2)); toca("diseno-quitar"); assertEquals(1, capas!!.page.items.size); toca("editor-deshacer"); toca("editor-deshacer"); assertEquals(1, capas!!.page.items.size)
    }

    @Test fun soloSeVeEnSuTiempo() = en {
        va(4 * S); escribe("Hola"); toca("editor-atras"); assertTrue(hay("video-capas-lienzo")); va(8 * S); assertTrue(!hay("video-capas-lienzo")); va(5 * S); assertTrue(hay("video-capas-lienzo"))
        // Tocar su barra lleva a donde se ve.
        va(8 * S); toca("editor-grupo-encima"); toca("video-capa-1"); assertTrue(hay("video-capas-lienzo") && hay("diseno-quitar"))
        // Al reproducir aparece y desaparece sola, sin parar.
        va(3 * S); toca("video-reproducir"); assertTrue(!hay("video-capas-lienzo")); runOnUiThread { f.t.time(5 * S) }; waitForIdle(); assertTrue(hay("video-capas-lienzo") && f.t.suena); runOnUiThread { f.t.time(7 * S) }; waitForIdle(); assertTrue(!hay("video-capas-lienzo") && f.t.suena); toca("video-reproducir")
        // Quitar el trozo se la lleva, y deshacer trae los dos.
        va(S); toca("editor-atras"); if (hay("editor-atras")) toca("editor-atras"); toca("editor-grupo-montaje"); toca("video-quitar"); assertNull(capas); assertTrue(hay("video-capas-idas")); toca("editor-deshacer"); assertEquals(1, capas!!.page.items.size); assertEquals(2, g.edit.clips.size); assertTrue(!hay("video-capas-idas"))
        // Quitar un trozo sin nada encima no avisa.
        va(12 * S); toca("video-quitar"); assertEquals(1, g.edit.clips.size); assertEquals(1, capas!!.page.items.size); assertTrue(!hay("video-capas-idas"))
    }

    @Test fun pegatinasFormasYTextosConDiseno() = en {
        toca("editor-grupo-pegatinas"); waitUntil(timeoutMillis = 15_000) { hay("elementos-lista") }; onNodeWithTag("elementos-lista").performTouchInput { click(Offset(40f, 40f)) }; waitForIdle(); assertTrue(capas!!.page.items.single().art != null)
        toca("editor-atras"); toca("editor-grupo-encima"); toca("editor-grupo-textos"); waitUntil(timeoutMillis = 15_000) { hay("textos-lista") }; onNodeWithTag("textos-lista").performTouchInput { click(Offset(60f, 60f)) }; waitForIdle(); assertTrue(capas!!.page.items.size > 1)
        // Sin compositor propio no saldría en el archivo: no se ofrece.
        assertEquals(1, f.t.planes.size)
    }

    @Test fun sinCompositorNoSeOfrece() { VideoEngine.painter = false; en { assertTrue(!hay("editor-grupo-texto") && !hay("editor-grupo-encima")) } }

    /** Lo que sale en el archivo es lo que se ve: el sello del texto cae donde está en la página. */
    @Test fun seExportaLoQueSeVe() = en {
        va(4 * S); escribe("Hola"); toca("editor-atras"); if (hay("editor-atras")) toca("editor-atras"); toca("editor-grupo-exportar"); toca("editor-a-fotos"); waitUntil(timeoutMillis = 20_000) { f.exportados.isNotEmpty() && f.puestas.isNotEmpty() }
        val plan = f.exportados.last(); val s = f.puestas.values.single(); assertEquals(listOf(listOf(), listOf(1), listOf(), listOf()), plan.shots.map { it.ids }); val i = capas!!.page.items.single(); val k = plan.width / 2048f
        assertTrue(abs(s.x + s.w / 2f - i.x * k) < 30 && abs(s.y + s.h / 2f - i.y * k) < 40, "${s.x} ${s.y} ${s.w} ${s.h}"); assertTrue(s.px.any { it.toInt() and 255 > 230 }); assertNotEquals(plan.width, s.w)
    }

    /** Todo cabe y se lee, también con letra grande. */
    @Test fun capturas() {
        for ((n, w, h, l) in listOf(listOf("capas_320", 320, 568, 1f), listOf("capas_320_200", 320, 568, 2f), listOf("capas_430", 430, 932, 1f), listOf("capas_430_200", 430, 932, 2f))) { VideoProjects.save(p).getOrThrow(); en(w as Int, h as Int, l as Float, 2f) {
            fun foto(t: String) { waitForIdle(); if (System.getenv("SIN_CAPTURAS") == null) File(out, "${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            va(2 * S); foto("inicio"); escribe("Vacaciones 2026"); foto("texto"); onNodeWithTag("diseno-h-content").performScrollTo(); onNodeWithTag("video-capas-lienzo").assertExists(); toca("capa-tiempo"); onNodeWithTag("capa-aparece").performScrollTo(); foto("tiempo"); toca("editor-listo"); toca("diseno-h-color"); foto("color"); toca("editor-listo"); toca("editor-atras"); if (hay("editor-atras")) toca("editor-atras"); assertTrue(!hay("diseno-quitar")); foto("encima"); toca("editor-grupo-montaje"); toca("video-quitar"); assertTrue(hay("video-capas-idas")); foto("idas"); toca("editor-deshacer")
            assertTrue(hay("video-pista-capas"))
        } }
    }
}
