package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.data.*
import com.allthis.ios.ui.VideoLayerInk
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Bloque 4s: los subtítulos dibujados, en la vista previa y para el archivo. Textos inventados. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SubtitulosDibujoTest {
    private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    private fun video(s: Double, w: Int, h: Int) = File.createTempFile("ficticio", ".mov").apply { writeText("$w;$h;${(s * S).toLong()};30;true"); deleteOnExit() }.path
    private fun nuevo(w: Int = 1920, h: Int = 1080) = VideoProjects.create(listOf(video(10.0, w, h)), "Ficticio", 1000).first.getOrThrow()
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-subtitulos-dibujo").toFile().path); VideoEngine.fake = VideoFicticio(); p = nuevo() }
    @After fun luego() { VideoEngine.fake = null }
    private fun VideoProject.con(e: VideoEdit) = copy(history = history.push(e))
    private fun VideoProject.dice(t: String, s: CaptionStyle = CaptionStyle()) = con(edit.withCues(listOf(SubtitleCue(S, 3 * S, t))).first.styleCaptions(s))
    /** Lo que se pondrá encima en [t], o null si nada. */
    private fun VideoProject.pinta(t: Long): VideoStamp? = runBlocking { val plan = VideoPlan.of(edit, sources)!!; val (d, no) = VideoLayerInk(createFontFamilyResolver()).ready(id, edit.sheet(plan), plan.width, plan.height, plan.shots.map { it.ids }.distinct(), edit.captionSheet); assertNull(no); plan.shots.last { it.start <= t }.ids.takeIf { it.isNotEmpty() }?.let { d!!(it, plan.width, plan.height)!! } }

    @Test fun cadaUnoEnSuSitio() {
        for ((w, h) in listOf(1920 to 1080, 1080 to 1920, 1080 to 1080)) { val q = nuevo(w, h)
            for (lugar in CaptionPlace.entries) for (fondo in CaptionBack.entries) for (texto in listOf("Hola", "Una frase bastante más larga que la anterior, de las que ocupan dos líneas", "Palabra ".repeat(60).trim())) {
                val s = q.dice(texto, CaptionStyle(back = fondo, place = lugar)).pinta(2 * S)!!; val que = "$w×$h $lugar $fondo ${texto.length}"
                assertTrue(s.w > 0 && s.x >= 0 && s.x + s.w <= w && s.y >= 0 && s.y + s.h <= h, "$que se sale: ${s.x},${s.y} ${s.w}×${s.h}"); assertTrue(abs(s.x + s.w / 2f - w / 2f) < w * 0.02f, "$que no está centrado")
                val medio = (s.y + s.h / 2f) / h; when (lugar) { CaptionPlace.BOTTOM -> assertTrue(medio > 0.6f && s.y + s.h > h * 0.88f, "$que $medio"); CaptionPlace.TOP -> assertTrue(medio < 0.4f && s.y < h * 0.12f, "$que $medio"); CaptionPlace.MIDDLE -> assertTrue(medio in 0.44f..0.56f, "$que $medio") } } }
    }

    /** Solo cuando toca, por fotogramas, y nunca dos a la vez aunque uno empiece donde acaba el otro. */
    @Test fun cuandoToca() {
        val e = p.edit.withCues(listOf(SubtitleCue(S + 1234, 2 * S + 777, "A"), SubtitleCue(2 * S + 777, 3 * S, "B"), SubtitleCue(5 * S, 5 * S + 9, "Un suspiro"))).first; val plan = VideoPlan.of(e, p.sources)!!; val f = plan.frame
        assertTrue(plan.over.all { it.start % f == 0L }); plan.over.zipWithNext { a, b -> assertTrue(a.start + a.length <= b.start) }; assertEquals(3, plan.over.size); assertTrue(plan.over.all { it.length >= f }); assertTrue(plan.shots.all { it.ids.size <= 1 })
        val q = p.con(e); assertNull(q.pinta(S)); assertNotNull(q.pinta(S + S / 2)); assertNull(q.pinta(4 * S)); assertTrue(!q.pinta(S + S / 2)!!.px.contentEquals(q.pinta(2 * S + S / 2)!!.px))
    }

    /** Va encima de los textos, y no cuenta como uno de ellos. */
    @Test fun conOtrosTextosEncima() {
        val plan = VideoPlan.of(p.edit, p.sources)!!; val caja = DesignItem(1, DesignKind.SHAPE, 960f, 950f, 1600f, 260f, color = 0xFFB3261E); val hoja = p.edit.sheet(plan).let { it.copy(items = listOf(caja.copy(x = it.width / 2f, y = it.height * 0.9f, w = it.width.toFloat(), h = it.height * 0.2f))) }
        val solo = p.con(p.edit.paged(hoja, 0).wholeLayer(1)); val dos = solo.dice("Encima", CaptionStyle(back = CaptionBack.NONE)); val a = solo.pinta(2 * S)!!; val b = dos.pinta(2 * S)!!; assertEquals(listOf(a.x, a.y, a.w, a.h), listOf(b.x, b.y, b.w, b.h)); assertTrue(!a.px.contentEquals(b.px))
        assertTrue((0 until b.w * b.h).any { i -> (0..2).all { b.px[i * 4 + it].toInt() and 255 > 240 } }, "las letras blancas se ven sobre lo rojo"); assertEquals(1, dos.edit.layers!!.page.items.size); assertTrue(solo.pinta(5 * S)!!.px.contentEquals(dos.pinta(5 * S)!!.px), "sin subtítulo queda igual")
    }

    /** Nunca sale un vídeo sin sus subtítulos. */
    @Test fun seExporta() {
        val q = p.dice("Hola"); VideoProjects.save(q).getOrThrow(); val r = runBlocking { VideoExport.one(q, VideoRequest(), { false }, {}, VideoLayerInk(createFontFamilyResolver())) }; assertNull(r.error); assertNotNull(r.path)
        val sin = runBlocking { VideoExport.one(q, VideoRequest(), { false }, {}) }; assertTrue(VideoInk.NONE in sin.error!!, sin.error); assertNull(runBlocking { VideoExport.one(p, VideoRequest(), { false }, {}) }.error)
    }

    @Test fun conMuchosNoTardaDemasiado() {
        val q = p.con(p.edit.withCues(List(1000) { SubtitleCue(it * 2300L, it * 2300L + 2300, "Subtítulo ficticio número $it, con algo más que decir") }).first); val t = System.nanoTime(); assertNotNull(q.pinta(5 * S)); val ms = (System.nanoTime() - t) / 1_000_000; println("mil subtítulos: $ms ms"); assertTrue(ms < 20_000, "$ms ms")
    }

    /** En la vista previa se ve el que toca, y se dice a VoiceOver. */
    @Test fun enLaVistaPrevia() {
        val q = p.con(p.edit.withCues(listOf(SubtitleCue(S, 3 * S, "Primero"), SubtitleCue(3 * S, 5 * S, "Segundo"))).first); VideoProjects.save(q).getOrThrow()
        runSkikoComposeUiTest(Size(390f, 844f), Density(1f)) { val store = Store(); setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(q.id)) } }; waitForIdle()
            fun va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
            for ((t, texto) in listOf(0L to null, 2 * S to "Primero", 3 * S to "Segundo", 6 * S to null)) { va(t); val n = onAllNodesWithTag("video-subtitulo").fetchSemanticsNodes(); assertEquals(if (texto == null) 0 else 1, n.size, "$t"); if (texto != null) onNodeWithTag("video-subtitulo").assertContentDescriptionEquals("Subtítulo: $texto") }
            va(2 * S); ImageIO.write(ImageIO.read(onRoot().captureToImage().asSkiaBitmap().let { org.jetbrains.skia.Image.makeFromBitmap(it).encodeToData()!!.bytes }.inputStream()), "png", File(out, "subtitulo-vista.png")) }
    }

    /** Muestras para mirarlas. */
    @Test fun muestras() { val l = listOf(CaptionStyle() to "Con fondo, como sale de entrada", CaptionStyle(back = CaptionBack.EDGE) to "Con borde y\nen dos líneas", CaptionStyle(back = CaptionBack.NONE, place = CaptionPlace.TOP) to "Sin nada, arriba", CaptionStyle(size = 0.09f, ink = 0xFF111111, place = CaptionPlace.MIDDLE) to "Grande y oscuro")
        val img = BufferedImage(960 * 2, 540 * 2, BufferedImage.TYPE_INT_RGB); val q = nuevo(960, 540)
        l.forEachIndexed { n, (s, t) -> val m = q.dice(t, s).pinta(2 * S)!!; val ox = n % 2 * 960; val oy = n / 2 * 540; for (y in 0 until 540) for (x in 0 until 960) { val v = 70 + x / 8; img.setRGB(ox + x, oy + y, (v shl 16) or ((v + 20) shl 8) or (200 - y / 5)) }
            for (y in 0 until m.h) for (x in 0 until m.w) { val o = (y * m.w + x) * 4; val a = m.px[o + 3].toInt() and 255; if (a == 0) continue; val was = img.getRGB(ox + m.x + x, oy + m.y + y); var c = 0; for (k in 0..2) c = c or (minOf(255, (m.px[o + k].toInt() and 255) + ((was shr (8 * k)) and 255) * (255 - a) / 255) shl (8 * k)); img.setRGB(ox + m.x + x, oy + m.y + y, c) } }
        ImageIO.write(img, "png", File(out, "subtitulos-muestras.png")) }
}
