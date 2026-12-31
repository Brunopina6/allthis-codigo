package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.*
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignFormat
import com.allthis.ios.ui.DesignMovieExport
import com.allthis.ios.ui.PageCrossing
import com.allthis.ios.ui.PagePasses
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** De una página a otra en el vídeo de un diseño: las cuentas, lo que se le pide al motor, la vista y el panel. Cómo lo pinta iOS lo dicen el simulador y el iPhone. */
class DisenoTransicionesTest {
    @get:Rule val rule = createComposeRule()
    private val s = VideoTime.SECOND; private val motor = VideoFicticio()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-disenopasos").toFile().path)
        VideoEngine.fake = motor; VideoEngine.painter = true; AppDisk.fakeSpace = null; MediaSave.refuse = null; File(AppDisk.caches(), DesignMovie.CARRIER).delete()
    }
    @After fun despues() { PhotoExporter.states.value.keys.forEach(PhotoExporter::forget); VideoEngine.fake = null; VideoEngine.painter = true; File(AppDisk.caches(), DesignMovie.CARRIER).delete() }

    private val tonos = listOf(0xFFCC2020, 0xFF20CC20, 0xFF2020CC)
    private fun hoja(n: Int, t: Long = 2 * s, p: VideoPass? = null) = DesignPage(1080, 1350, tonos[n % 3], pid = n, time = t, pass = p)
    private fun paso(k: PassKind, t: Long = s / 2) = VideoPass(k, t)
    private fun tres(a: VideoPass? = null, b: VideoPass? = null) = DesignProjects.create("Mi postal", listOf(hoja(0), hoja(1, p = a), hoja(2, p = b)), 1000).getOrThrow()

    @Test fun lasCuentas() {
        // La de la primera no cuenta.
        val l = listOf(hoja(0, p = paso(PassKind.SPIN)), hoja(1, p = paso(PassKind.PUSH)), hoja(2)); assertEquals(listOf(0, s / 2, 0), DesignMovie.laps(l)); assertEquals(listOf(0, s * 3 / 2, s * 7 / 2), DesignMovie.starts(l)); assertEquals(s * 11 / 2, DesignMovie.long(l))
        val p = DesignMovie.plan(l, 1080)!!; assertEquals(DesignMovie.long(l), p.duration); assertEquals(listOf(null, paso(PassKind.PUSH), null), p.parts.map { it.pass }); assertEquals(listOf(0, 1, 2), p.over.map { it.part })
        // Mientras se cruzan están las dos, cada una pegada a su trozo y sin juntarse en un solo dibujo.
        assertEquals(listOf(listOf(0), listOf(0, 1), listOf(1), listOf(2)), p.shots.map { it.ids }); val x = p.shots[1]; assertTrue(x.cross); assertEquals(s * 3 / 2 to s / 2, x.start to x.length); assertEquals(mapOf(0 to 0, 1 to 1), x.owners); assertEquals(listOf(0 to listOf(0), 1 to listOf(1)), x.runs.map { it.part to it.ids })
        // Solo mientras se cruzan cambia la imagen; y un vídeo cualquiera nunca se da por quieto.
        assertEquals(listOf(true, false, true, true), p.shots.map { DesignMovie.still(p, it) }); p.copy(parts = p.parts.map { it.copy(file = "otro.mov") }).let { q -> assertTrue(q.shots.none { DesignMovie.still(q, it) }) }
        // Cómo va: nada antes ni después, y justo a la mitad.
        assertNull(DesignMovie.crossing(l, 0, 0, 1f)); assertNull(DesignMovie.crossing(l, 1, 2 * s, 1f)); assertNull(DesignMovie.crossing(l, 2, s * 7 / 2, 1f)); assertNotNull(DesignMovie.crossing(l, 1, s * 3 / 2, 1f)); assertEquals(0.5f, -DesignMovie.crossing(l, 1, s * 7 / 4 - DesignMovie.FRAME / 2, 1f)!!.under!!.dx, 0.001f)
        // No cabe: se acorta, siempre en fotogramas enteros, y cada página se ve un rato sola.
        for (a in listOf(s, 2 * s, 5 * s)) for (b in listOf(s, 3 * s / 2)) for (k in listOf(s / 5, s * 7 / 10, 3 * s)) { val m = listOf(hoja(0, a), hoja(1, b, paso(PassKind.WIPE, k)), hoja(2, a, paso(PassKind.WIPE, k))); val laps = DesignMovie.laps(m); assertTrue(laps.all { it % DesignMovie.FRAME == 0L && it <= k }); assertTrue(laps[1] + laps[2] < b && laps[1] < a, "$a $b $k: $laps"); assertEquals(DesignMovie.long(m), DesignMovie.plan(m, 720)!!.duration); assertEquals(DesignMovie.long(m), DesignMovie.starts(m).last() + m.last().lasts) }
        // Las del caso del simulador (VideoCutsCheck.movie): caben enteras y salen 105 fotogramas.
        listOf(hoja(0, s), hoja(1, s * 3 / 2, paso(PassKind.DISSOLVE)), hoja(2, s * 3 / 2, paso(PassKind.PUSH)), hoja(0, s, paso(PassKind.CIRCLE))).let { m -> assertEquals(listOf(0, s / 2, s / 2, s / 2), DesignMovie.laps(m)); assertEquals(105 * DesignMovie.FRAME, DesignMovie.long(m)) }
        assertEquals(listOf(null, paso(PassKind.PUSH), paso(PassKind.PUSH)), listOf(hoja(0), l[1], hoja(2)).withPass(l[1]).map { it.pass }); assertNull(l[1].blank().pass)
    }

    @Test fun seGuardaSeMueveYSeDeshace() {
        val p = tres(paso(PassKind.CIRCLE)); val f = File(DesignProjects.path(p.id, DesignProjects.FILE)); assertEquals(p, DesignProjects.load(p.id).project); val bien = f.readText(); assertTrue("\"kind\":\"CIRCLE\"" in bien)
        assertTrue("\"length\":${s / 2}" in bien); f.writeText(bien.replace("\"length\":${s / 2}", "\"length\":1")); assertEquals(VideoPass.SHORTEST, DesignProjects.load(p.id).project!!.pages[1].pass!!.length)
        // De antes: de golpe.
        val viejo = tres(); val g = File(DesignProjects.path(viejo.id, DesignProjects.FILE)); assertTrue("pass" !in g.readText()); g.writeText(g.readText().replace("\"version\":8", "\"version\":7")); assertTrue(DesignProjects.load(viejo.id).project!!.pages.all { it.pass == null })
        // Va con su página; si pasa a ser la primera se conserva, sin contar.
        val h = p.history.move(1, -1); assertEquals(paso(PassKind.CIRCLE), h.pages[0].pass); assertEquals(6 * s, DesignMovie.long(h.pages)); assertEquals(p.pages, h.undo().pages); assertEquals(p.pages, DesignProjects.duplicate(p).getOrThrow().pages)
    }

    @Test fun loQueRecibeElMotor() {
        lateinit var f: FontFamily.Resolver; rule.setContent { f = LocalFontFamilyResolver.current }; rule.waitForIdle()
        val r = runBlocking { DesignMovieExport.make(tres(paso(PassKind.DISSOLVE), paso(PassKind.BLACK)), DesignExportRequest(format = DesignFormat.VIDEO), f, { false }) { } }; assertNull(r.error); assertEquals(setOf(listOf(0), listOf(1), listOf(2)), motor.puestas.keys.toSet()); assertEquals(5 * s, motor.exportados.last().duration); assertTrue("0:05,0" in r.what!!(listOf(r.path!!)))
        PhotoExport.discard(r.path!!)
    }

    /** Lo que se ve en la vista es lo que dice la descripción, punto a punto; el archivo del iPhone se compara con esa misma descripción. */
    @Test fun laVistaEsLoDescrito() {
        fun viejo(u: Float, v: Float) = (0xE0 shl 16) or ((u * 90).toInt() shl 8) or (v * 90).toInt()
        fun nuevo(u: Float, v: Float) = ((v * 90).toInt() shl 16) or ((u * 90).toInt() shl 8) or 0xE0
        var paso by mutableStateOf(paso(PassKind.CIRCLE).step(0.5f, 1f)); var tam by mutableStateOf(400 to 200)
        fun img(w: Int, h: Int, de: (Float, Float) -> Int): ImageBitmap { return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { for (y in 0 until h) for (x in 0 until w) it.setRGB(x, y, de((x + 0.5f) / w, (y + 0.5f) / h)) }.toComposeImageBitmap() }
        val hechas = listOf(400 to 200, 240 to 300).associateWith { (w, h) -> img(w, h, ::viejo) to img(w, h, ::nuevo) }
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(1f)) { val (a, b) = hechas.getValue(tam); PageCrossing(a, b, paso, Modifier.requiredSize(tam.first.dp, tam.second.dp).testTag("cruce")) } }
        val mal = mutableListOf<String>()
        for ((w, h) in hechas.keys) for (k in PassKind.entries) for (way in k.ways.ifEmpty { listOf(PassWay.LEFT) }) for (p in listOf(0.03f, 0.3f, 0.5f, 0.62f, 0.97f)) { val a = w / h.toFloat(); val q = VideoPass(k, s, way).step(p, a); rule.runOnIdle { tam = w to h; paso = q }; val m = rule.onNodeWithTag("cruce").captureToImage().toPixelMap(); val d = PassPaint(q, a, ::viejo, ::nuevo); var peor = 0; var suma = 0L
            for (y in 0 until h) for (x in 0 until w) { val c = m[x, y].toArgb(); val e = d.at((x + 0.5f) / w, (y + 0.5f) / h); val dif = listOf(16, 8, 0).maxOf { abs(((c shr it) and 255) - ((e shr it) and 255)) }; suma += dif; if (dif > 24) peor++ }
            // Los bordes caen a medias en un píxel; lo desenfocado solo se parece.
            val borroso = q.blur > 0.001f || q.smear > 0.001f; val parte = peor * 100.0 / (w * h); val media = suma.toDouble() / (w * h); if (if (borroso) media > 14 else parte > 6 || media > 6) mal += "$w×$h ${k.label} ${way.name} $p: ${"%.1f".format(parte)} % mal, media ${"%.1f".format(media)}" }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }

    // --- En pantalla ---
    private var letra by mutableStateOf(1f); private var medida by mutableStateOf(DpSize(390.dp, 740.dp))
    private fun abre(p: DesignProject) { val store = Store(); rule.setContent { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, letra)) { Box(Modifier.requiredSize(medida)) { EnHiloInterfaz { AllThisIosApp(store, Screen.Design(p.id)) } } } }; espera("diseno-lienzo") }
    private fun hay(t: String) = rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun espera(t: String) { rule.waitUntil(15_000) { hay(t) }; rule.waitForIdle() }
    private fun toca(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }
    private fun tocaPanel(t: String) { rule.onNodeWithTag(t).performScrollTo().performClick(); rule.waitForIdle() }
    /** Una de la fila de transiciones: hay que bajar hasta la fila y luego ir de lado. */
    private fun elige(t: String) { rule.onNodeWithTag("transiciones").performScrollTo(); tocaPanel(t) }
    private fun otra(n: Int) { rule.onNodeWithTag("diseno-paginas-lista").performScrollTo(); tocaPanel("diseno-pagina-$n") }
    /** La imagen de la vista se lee como una sola cosa: lo de dentro se busca aparte. */
    private fun cruzan() = rule.onAllNodesWithTag("diseno-video-transicion", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun disco(p: DesignProject) = DesignProjects.load(p.id).project!!
    private fun dice(): String { return rule.onNodeWithTag("diseno-video-tiempo").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString() }

    @Test fun ponerlaCambiarlaVerlaYDeshacer() {
        val p = tres(); abre(p); toca("diseno-paginas"); assertFalse(hay("transiciones"), "la primera no entra detrás de ninguna"); otra(1); espera("transiciones"); assertFalse(hay("diseno-ver-entrada"))
        elige("transicion-push"); assertEquals(PassKind.PUSH, disco(p).pages[1].pass!!.kind); rule.onNodeWithTag("diseno-entrada-total").performScrollTo().assertTextContains("0:05,4", substring = true)
        tocaPanel("transicion-hacia-up"); assertEquals(PassWay.UP, disco(p).pages[1].pass!!.way)
        rule.onNodeWithTag("transicion-dura").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }; rule.waitForIdle(); assertEquals(s, disco(p).pages[1].pass!!.length); rule.onNodeWithTag("diseno-entrada-total").assertTextContains("0:05,0", substring = true)
        tocaPanel("diseno-entrada-todas"); assertEquals(listOf(null, VideoPass(PassKind.PUSH, s, PassWay.UP), VideoPass(PassKind.PUSH, s, PassWay.UP)), disco(p).pages.map { it.pass }); rule.onNodeWithTag("diseno-entrada-todas").assertIsNotEnabled(); toca("diseno-deshacer"); assertNull(disco(p).pages[2].pass); otra(1); rule.onNodeWithTag("diseno-paginas-lista").assertIsDisplayed()
        // Verla: empieza sola un segundo antes, se cruzan y se para un segundo después.
        rule.onNodeWithTag("diseno-ver-entrada").performScrollTo(); rule.waitForIdle(); rule.mainClock.autoAdvance = false; rule.onNodeWithTag("diseno-ver-entrada").performClick(); fun pasa(ms: Long) { repeat((ms / 100).toInt()) { rule.mainClock.advanceTimeBy(100); rule.runOnIdle { }; Thread.sleep(10) } }
        pasa(300); assertTrue(hay("diseno-video")); assertTrue("Página 1" in dice(), dice()); assertFalse(cruzan()); pasa(1_200); assertTrue("Página 2" in dice(), dice()); assertTrue(cruzan(), dice()); pasa(700); assertFalse(cruzan(), dice()); pasa(1_500); assertTrue(" / 0:05,0" in dice() && ("0:02,9" in dice() || "0:03,0" in dice()) && "Página 2" in dice(), dice()); assertTrue(Awakened.isEmpty()); rule.mainClock.autoAdvance = true; rule.waitForIdle()
        // De página en página se llega a cada una ya entera.
        toca("diseno-video-antes"); assertTrue("0:00,0" in dice()); toca("diseno-video-despues"); assertTrue("Página 2" in dice() && "0:02,0" in dice(), dice()); assertFalse(cruzan()); toca("diseno-video-volver"); espera("diseno-lienzo")
        elige("transicion-ninguna"); assertNull(disco(p).pages[1].pass); assertFalse(hay("diseno-ver-entrada")); toca("diseno-deshacer"); assertEquals(PassKind.PUSH, disco(p).pages[1].pass!!.kind)
    }

    @Test fun cabeYSeLee() {
        val base = tres(paso(PassKind.CIRCLE, s), paso(PassKind.PUSH, s)); val img = DesignProjects.addImage(base.id, FotoFicticia.archivo(600, 400)).getOrThrow()
        val p = base.copy(history = base.history.push(base.pages.mapIndexed { n, q -> q.photo(img, null).plus(Designs.text(q, listOf("Feliz verano", "Nos vemos en la playa", "Hasta pronto")[n])) }, 1)).also { DesignProjects.save(it).getOrThrow() }
        abre(p); val out = System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { File(it, "diseno-transiciones").apply { mkdirs() } }; val mal = mutableListOf<String>(); toca("diseno-paginas"); otra(1)
        for ((w, h) in listOf(320 to 568, 430 to 760)) for (l in listOf(1f, 2f)) {
            medida = DpSize(w.dp, h.dp); letra = l; rule.waitForIdle(); val n = "$w-${(l * 100).toInt()}"
            fun foto(que: String) { if (out != null) File(out, "$que-$n.png").writeBytes(Image.makeFromBitmap(rule.onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            rule.onNodeWithTag("transiciones").performScrollTo(); rule.waitForIdle(); foto("panel"); rule.onNodeWithTag("transicion-circle").assertIsDisplayed(); rule.onNodeWithTag("diseno-entrada-total").performScrollTo(); foto("panel-abajo")
            for (t in listOf("transicion-dura", "transicion-dura-quitar", "diseno-ver-entrada", "diseno-entrada-todas")) { val b = rule.onNodeWithTag(t).performScrollTo().fetchSemanticsNode(); val (x, y) = with(rule.density) { b.size.width.toDp() to b.size.height.toDp() }; if (minOf(x, y) < 43.5.dp) mal += "$n: $t mide $x × $y"; val r = b.boundsInRoot; if (r.left < -0.5f || r.width < b.size.width - 1) mal += "$n: $t se sale" }
            tocaPanel("diseno-ver-entrada"); espera("diseno-video"); toca("diseno-video-reproducir"); rule.onNodeWithTag("diseno-video-posicion").performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f * s) }; rule.waitForIdle(); rule.waitUntil(15_000) { rule.waitForIdle(); cruzan() }; Thread.sleep(400); rule.waitForIdle(); foto("vista"); toca("diseno-video-volver"); espera("diseno-lienzo")
        }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
