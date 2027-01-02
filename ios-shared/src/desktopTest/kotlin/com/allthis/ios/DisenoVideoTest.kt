package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.*
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignFormat
import com.allthis.ios.ui.DesignMovieExport
import com.allthis.ios.ui.DesignMovieInk
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** El diseño como vídeo: lo que dura cada página, cómo se ve y lo que se le pide al motor. Que iOS lo escriba bien solo lo dice el iPhone. */
class DisenoVideoTest {
    @get:Rule val rule = createComposeRule()
    private val s = VideoTime.SECOND; private val motor = VideoFicticio()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-disenovideo").toFile().path)
        VideoEngine.fake = motor; VideoEngine.painter = true; AppDisk.fakeSpace = null; MediaSave.saved.clear(); MediaSave.refuse = null; MediaSave.room = null; Device.shared = null; File(AppDisk.caches(), DesignMovie.CARRIER).delete()
    }
    @After fun despues() { PhotoExporter.states.value.keys.forEach(PhotoExporter::forget); VideoEngine.fake = null; VideoEngine.painter = true; AppDisk.fakeSpace = null; MediaSave.refuse = null; File(AppDisk.caches(), DesignMovie.CARRIER).delete() }

    private val tonos = listOf(0xFFCC2020, 0xFF20CC20, 0xFF2020CC)
    private fun hoja(n: Int, w: Int = 1080, h: Int = 1350, t: Long? = null) = DesignPage(w, h, tonos[n % 3], pid = n, time = t)
    private fun tres() = DesignProjects.create("Mi postal", listOf(hoja(0, t = 2 * s), hoja(1), hoja(2, t = s * 3 / 2)), 1000).getOrThrow()

    @Test fun lasCuentas() {
        val l = listOf(hoja(0, t = 2 * s), hoja(1), hoja(2, t = s * 3 / 2)); assertEquals(listOf(0, 2 * s, 7 * s), DesignMovie.starts(l)); assertEquals(8 * s + s / 2, DesignMovie.long(l))
        for ((t, n) in listOf(0L to 0, 2 * s - 1 to 0, 2 * s to 1, 7 * s - 1 to 1, 7 * s to 2, 99 * s to 2)) assertEquals(n, DesignMovie.at(l, t), "$t")
        val p = DesignMovie.plan(l, 1080)!!; assertEquals(1080 to 1350, p.width to p.height); assertEquals(DesignMovie.long(l), p.duration); assertEquals(30, (s / p.frame).toInt())
        // Seguidas y sin huecos, cada una con su capa y ninguna mezclada.
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), p.shots.map { it.ids }); assertEquals(DesignMovie.starts(l), p.shots.map { it.start }); assertTrue(p.parts.all { !it.sped && it.volume == 0f && it.to <= DesignMovie.MOST })
        assertTrue(p.parts.all { it.start % p.frame == 0L && it.length % p.frame == 0L }, "en fotogramas enteros"); assertFalse(p.dressed)
        // Medio segundo cada vez, entre 1 y 30; lo de siempre no se escribe.
        val h = hoja(0); assertEquals(null, h.lasting(5 * s).time); assertEquals(s, h.lasting(0).time); assertEquals(30 * s, h.lasting(999 * s).time); assertEquals(s * 5 / 2, h.lasting((2.6 * s).toLong()).time); assertEquals(5 * s, h.lasts)
        assertEquals(listOf(2 * s, 2 * s, 2 * s), l.withTime(l[0]).map { it.lasts }); assertEquals(2 * s, l[0].blank().lasts)
    }

    @Test fun lasMedidas() {
        fun mide(w: Int, h: Int, c: Int = 1080) = DesignMovie.size(DesignPage(w, h), c)
        assertEquals(1080 to 1920, mide(1080, 1920)); assertEquals(1280 to 720, mide(1920, 1080, 720)); assertEquals(1080 to 1080, mide(400, 400)); assertEquals(1528 to 1080, mide(3508, 2480)); assertEquals(3840 to 768, mide(5000, 1000)); assertNull(mide(5000, 100)); assertNull(DesignMovie.plan(emptyList(), 1080))
        for (w in 300..5000 step 137) for (h in 300..5000 step 211) for (c in DesignMovie.SHORTS) mide(w, h, c)?.let { (a, b) -> assertTrue(a % 2 == 0 && b % 2 == 0 && maxOf(a, b) <= VideoPlan.SIDE && minOf(a, b) <= c, "$w×$h → $a×$b"); assertEquals(DesignMovie.Box(0, 0, a, b), DesignMovie.box(DesignPage(w, h), a, b), "la primera lo llena: $w×$h → $a×$b") }
        assertEquals(DesignMovie.Box(0, 270, 1080, 540), DesignMovie.box(DesignPage(1000, 500), 1080, 1080)); assertTrue(DesignMovie.mixed(listOf(hoja(0), DesignPage(1000, 500)))); assertFalse(DesignMovie.mixed(listOf(hoja(0), hoja(1))))
    }

    @Test fun seGuardaYLoAntiguoSigueValiendo() {
        val p = tres(); assertEquals(p, DesignProjects.load(p.id).project); val f = File(DesignProjects.path(p.id, DesignProjects.FILE)); val bien = f.readText(); assertTrue("\"version\":8" in bien && "\"time\":480000" in bien)
        f.writeText(bien.replace("\"time\":480000", "\"time\":99")); assertEquals(DesignMovie.LEAST, DesignProjects.load(p.id).project!!.page.time)
        // De antes: sin duración, cinco segundos cada una.
        f.writeText(bien.replace(Regex(",\"time\":\\d+"), "").replace("\"version\":8", "\"version\":7")); DesignProjects.load(p.id).project!!.let { q -> assertTrue(q.pages.all { it.time == null && it.lasts == 5 * s }); DesignProjects.save(q).getOrThrow() }; assertTrue("time" !in f.readText().replace("createdAt", ""))
        val h = p.history; val c = h.push(h.pages[1].lasting(9 * s), 1); assertEquals(9 * s, c.pages[1].lasts); assertEquals(h.pages, c.undo().pages); assertEquals(9 * s, c.move(1, -1).pages[0].lasts); assertEquals(9 * s, c.insert(1, c.pages[1]).pages[2].lasts)
        assertEquals(p.pages, DesignProjects.duplicate(p).getOrThrow().pages)
    }

    private fun fuentes(): FontFamily.Resolver { lateinit var f: FontFamily.Resolver; rule.setContent { f = LocalFontFamilyResolver.current }; rule.waitForIdle(); return f }
    private fun DesignProject.saca(f: FontFamily.Resolver, r: DesignExportRequest = DesignExportRequest(format = DesignFormat.VIDEO), para: () -> Boolean = { false }) = runBlocking { DesignMovieExport.make(this@saca, r, f, para) { dichos += it } }
    private val dichos = mutableListOf<String>()
    private fun temporales() = AppDisk.list(AppDisk.temp()).filter { "compartir-video-" in it.path && "AllThis-" in it.path }
    /** El color de un punto del dibujo, tal como va al vídeo; null si ahí no hay nada. */
    private fun VideoStamp.en(px: Int, py: Int): Int? { if (px !in x until x + w || py !in y until y + h) return null; val o = ((py - y) * w + px - x) * 4; assertEquals(255, this.px[o + 3].toInt() and 255); return ((this.px[o + 2].toInt() and 255) shl 16) or ((this.px[o + 1].toInt() and 255) shl 8) or (this.px[o].toInt() and 255) }
    private fun tono(c: Long) = listOf(16, 8, 0).fold(0) { a, d -> (a shl 8) or VideoTone.table[((c shr d) and 255).toInt()] }

    @Test fun cadaPaginaSalePintadaEnSuSitio() {
        val f = fuentes(); val base = tres(); val img = DesignProjects.addImage(base.id, FotoFicticia.archivo(600, 300)).getOrThrow()
        val ancha = DesignPage(1000, 500, null, listOf(DesignItem(1, DesignKind.SHAPE, 250f, 250f, 500f, 500f, color = 0xFFCC20CC)), pid = 7); val foto = hoja(1).photo(img, null).copy(pid = 8)
        val p = base.copy(history = DesignHistory(listOf(hoja(0), ancha, foto), steps = listOf(DesignStep(listOf(0, 1, 2)))))
        val r = p.saca(f); assertNull(r.error); assertEquals(1080 to 1350, r.width to r.height); assertEquals(1, motor.negros); val v = motor.puestas
        assertEquals(tono(tonos[0]), v.getValue(listOf(0)).let { assertEquals(listOf(0, 0, 1080, 1350), listOf(it.x, it.y, it.w, it.h)); it.en(5, 5) })
        // Otra forma: centrada, con lo transparente en blanco y nada pintado alrededor.
        v.getValue(listOf(1)).let { assertEquals(listOf(0, 405, 1080, 540), listOf(it.x, it.y, it.w, it.h)); assertEquals(tono(0xFFCC20CC), it.en(200, 675)); assertEquals(0xFFFFFF, it.en(900, 675)); assertNull(it.en(200, 300)) }
        v.getValue(listOf(2)).let { assertEquals(tono(tonos[1]), it.en(3, 3)); assertTrue(it.en(540, 675) != it.en(3, 3), "la foto se ve") }
        assertTrue(File(r.path!!).name.startsWith("AllThis-Mipostal-")); assertTrue("0:15,0" in r.what!!(listOf(r.path!!)), r.what!!(emptyList())); assertTrue(dichos.any { "42 %" in it }); PhotoExport.discard(r.path!!)
        // El negro de debajo se hace una vez; si iOS lo ha quitado o está roto, otra.
        p.saca(f).let { PhotoExport.discard(it.path!!) }; assertEquals(1, motor.negros); File(AppDisk.caches(), DesignMovie.CARRIER).writeText("roto"); p.saca(f).let { assertNull(it.error); PhotoExport.discard(it.path!!) }; assertEquals(2, motor.negros)
        // Solo una, y en 720.
        val una = p.saca(f, DesignExportRequest(format = DesignFormat.VIDEO, all = false, page = 7, short = 720)); assertEquals(1440 to 720, una.width to una.height); assertEquals(5 * s, motor.exportados.last().duration); PhotoExport.discard(una.path!!); assertTrue(temporales().isEmpty())
        assertTrue("ya no está" in p.saca(f, DesignExportRequest(format = DesignFormat.VIDEO, all = false, page = 99)).error!!)
    }

    @Test fun siFallaNoQuedaNadaYElDisenoSigue() {
        val f = fuentes(); val p = tres(); val antes = File(DesignProjects.path(p.id, DesignProjects.FILE)).readText()
        fun mal(que: String) { val r = p.saca(f); assertNull(r.path); assertTrue(que in r.error!! && "El diseño no ha cambiado" in r.error!!, r.error); assertTrue("proyecto" !in r.error!!, r.error); assertTrue(temporales().isEmpty()) }
        motor.sinNegro = "No queda espacio en el iPhone para el vídeo."; mal("No queda espacio"); assertTrue(File(AppDisk.caches()).list()!!.none { DesignMovie.CARRIER in it }); motor.sinNegro = null
        motor.falla = "El iPhone no ha podido."; mal("no ha podido"); motor.falla = null
        motor.mal = { it.copy(duration = it.duration / 2) }; mal("no ha salido bien"); motor.mal = { it }
        AppDisk.fakeSpace = DiskSpace(10_000_000, 1_000_000, null); mal("espacio libre"); AppDisk.fakeSpace = null
        assertEquals(PhotoExport.CANCELLED, p.saca(f) { true }.error); var n = 0; assertEquals(PhotoExport.CANCELLED, p.saca(f) { ++n > 3 }.error); assertTrue(temporales().isEmpty())
        // Sin una de sus fotos no sale: habría un hueco sin avisar.
        val img = DesignProjects.addImage(p.id, FotoFicticia.archivo(60, 30)).getOrThrow(); val q = p.copy(history = p.history.photo(img, DesignSpot(null, null, 2)).first); val foto = File(DesignProjects.path(p.id, img.file)); val buena = foto.readBytes()
        // Al llegar a ella ya no está: se dice cuál, no que ha fallado el iPhone.
        motor.alLeer = { foto.delete() }; File(AppDisk.caches(), DesignMovie.CARRIER).delete(); q.saca(f).let { assertNull(it.path); assertTrue("de la página 3" in it.error!!, it.error) }; motor.alLeer = {}; foto.writeBytes(buena); q.saca(f).let { assertNull(it.error); PhotoExport.discard(it.path!!) }
        foto.delete(); val antesDe = motor.exportados.size; q.saca(f).let { assertNull(it.path); assertTrue("de la página 3" in it.error!!, it.error) }; assertEquals(antesDe, motor.exportados.size, "ni empieza"); assertTrue(temporales().isEmpty())
        val fina = DesignProjects.create("Fina", 5000, 100, 3000).getOrThrow(); assertEquals(DesignMovieExport.THIN, fina.saca(f).error)
        assertEquals(antes, File(DesignProjects.path(p.id, DesignProjects.FILE)).readText()); assertFalse(motor.juntos)
    }

    // --- En pantalla ---
    private var letra by mutableStateOf(1f); private var medida by mutableStateOf(DpSize(390.dp, 740.dp))
    private fun abre(p: DesignProject) { val store = Store(); rule.setContent { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, letra)) { Box(Modifier.requiredSize(medida)) { EnHiloInterfaz { AllThisIosApp(store, Screen.Design(p.id)) } } } }; espera("diseno-lienzo") }
    private fun hay(t: String) = rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun espera(t: String) { rule.waitUntil(15_000) { hay(t) }; rule.waitForIdle() }
    private fun toca(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }
    private fun tocaPanel(t: String) { rule.onNodeWithTag(t).performScrollTo().performClick(); rule.waitForIdle() }
    private fun disco(p: DesignProject) = DesignProjects.load(p.id).project!!

    @Test fun cambiarLaDuracionVerloYDeshacer() {
        val p = tres(); abre(p); toca("diseno-paginas"); rule.onNodeWithTag("diseno-duracion-valor").performScrollTo().assertTextContains("2 s")
        tocaPanel("diseno-duracion-mas"); assertEquals(s * 5 / 2, disco(p).pages[0].lasts); rule.onNodeWithTag("diseno-duracion-valor").assertTextContains("2,5 s")
        rule.onNodeWithTag("diseno-duracion").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(12.3f) }; rule.waitForIdle(); assertEquals(s * 25 / 2, disco(p).pages[0].lasts)
        tocaPanel("diseno-duracion-todas"); assertEquals(List(3) { s * 25 / 2 }, disco(p).pages.map { it.lasts }); rule.onNodeWithTag("diseno-duracion-todas").assertIsNotEnabled(); toca("diseno-deshacer"); assertEquals(5 * s, disco(p).pages[1].lasts); toca("diseno-deshacer"); toca("diseno-deshacer"); assertEquals(p.pages, disco(p).pages)
        rule.onNodeWithTag("diseno-duracion-quitar").performScrollTo().assertIsEnabled(); tocaPanel("diseno-duracion-quitar"); assertNull(disco(p).pages[0].time); toca("diseno-deshacer")
        // La vista: cada página a su hora, hasta el final, y vuelta a empezar.
        tocaPanel("diseno-ver-video"); espera("diseno-video"); fun dice(): String { return rule.onNodeWithTag("diseno-video-tiempo").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString() }; assertEquals("Página 1 de 3 · 0:00,0 / 0:08,5", dice())
        rule.mainClock.autoAdvance = false; rule.onNodeWithTag("diseno-video-reproducir").performClick(); fun pasa(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.runOnIdle { } }
        pasa(1_000); assertTrue("Página 1" in dice(), dice()); assertEquals(1, Awakened.size); pasa(2_000); assertTrue("Página 2" in dice(), dice()); pasa(5_000); assertTrue("Página 3" in dice(), dice()); pasa(2_000); assertEquals("Página 3 de 3 · 0:08,5 / 0:08,5", dice()); rule.mainClock.autoAdvance = true; rule.waitForIdle(); assertTrue(Awakened.isEmpty(), "acabado, la pantalla se puede apagar")
        toca("diseno-video-antes"); assertEquals("Página 2 de 3 · 0:02,0 / 0:08,5", dice()); toca("diseno-video-despues"); rule.onNodeWithTag("diseno-video-despues").assertIsNotEnabled(); toca("diseno-video-volver"); espera("diseno-lienzo"); assertTrue(motor.tocadores.isEmpty())
    }

    @Test fun exportarDesdeLaPantalla() {
        val p = tres(); abre(p); toca("editor-grupo-exportar"); tocaPanel("diseno-formato-mp4"); rule.onNodeWithTag("diseno-medidas").performScrollTo().assertTextContains("1080 × 1350 · 0:08,5"); tocaPanel("diseno-video-720"); rule.onNodeWithTag("diseno-medidas").assertTextContains("720 × 900 · 0:08,5")
        MediaSave.refuse = "Sin permiso para guardar en Fotos."; tocaPanel("diseno-a-fotos"); espera("editor-exportar-fallo"); MediaSave.refuse = null; tocaPanel("editor-exportar-reintentar"); espera("editor-exportada"); rule.onNodeWithTag("editor-exportada").assertTextContains("vídeo nuevo (720 × 900", substring = true); assertEquals(720, motor.exportados.last().width)
        tocaPanel("diseno-exportar-esta"); rule.onNodeWithTag("diseno-medidas").performScrollTo().assertTextContains("720 × 900 · 0:02,0"); tocaPanel("diseno-compartir"); rule.waitUntil(15_000) { Device.shared?.endsWith(".mp4") == true }; assertEquals(2 * s, motor.exportados.last().duration)
        // La vista de «Solo esta» lleva solo esa.
        tocaPanel("diseno-ver-video"); espera("diseno-video"); rule.onNodeWithTag("diseno-video-tiempo").assertTextContains("Página 1 de 1 · 0:00,0 / 0:02,0"); toca("diseno-video-volver"); espera("diseno-lienzo")
        // Lo que se cambia mientras se escribe no va, y se dice.
        val puerta = java.util.concurrent.CountDownLatch(1); motor.espera = { puerta.await(20, java.util.concurrent.TimeUnit.SECONDS) }
        try { tocaPanel("diseno-exportar-todas"); tocaPanel("diseno-a-fotos"); espera("editor-exportando"); toca("diseno-paginas"); tocaPanel("diseno-duracion-mas") } finally { puerta.countDown(); motor.espera = null }
        rule.waitUntil(15_000) { PhotoExporter.states.value[p.id] is ExportState.Done }; assertTrue("No lleva los cambios" in (PhotoExporter.states.value[p.id] as ExportState.Done).text)
        // Un PNG no lleva duración: cambiarla no lo da por viejo.
        val png = java.util.concurrent.CountDownLatch(1); PhotoEngine.written = { if ("AllThis-" in it) png.await(20, java.util.concurrent.TimeUnit.SECONDS) }
        try { toca("editor-grupo-exportar"); tocaPanel("diseno-formato-png"); tocaPanel("diseno-exportar-esta"); tocaPanel("diseno-a-fotos"); espera("editor-exportando"); toca("diseno-paginas"); tocaPanel("diseno-duracion-mas"); assertTrue(PhotoExporter.busy, "se ha cambiado mientras se exportaba") } finally { png.countDown(); PhotoEngine.written = {} }
        rule.waitUntil(15_000) { PhotoExporter.states.value[p.id] is ExportState.Done }; assertTrue("No lleva" !in (PhotoExporter.states.value[p.id] as ExportState.Done).text)
    }

    /** Donde no se puede escribir un vídeo no se ofrece nada de esto. */
    @Test fun sinMotorNoSale() { VideoEngine.painter = false; val p = tres(); abre(p); toca("diseno-paginas"); assertFalse(hay("diseno-duracion") || hay("diseno-ver-video")); toca("editor-grupo-exportar"); assertFalse(hay("diseno-formato-mp4")); assertTrue(hay("diseno-formato-pdf")) }

    @Test fun cabeYSeLee() {
        val base = tres(); val img = DesignProjects.addImage(base.id, FotoFicticia.archivo(600, 400)).getOrThrow()
        val p = base.copy(history = base.history.push(base.pages.mapIndexed { n, q -> q.photo(img, null).plus(Designs.text(q, listOf("Feliz verano", "Nos vemos en la playa", "Hasta pronto")[n])) }, 0)).also { DesignProjects.save(it).getOrThrow() }
        abre(p); val out = System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { File(it, "diseno-video").apply { mkdirs() } }; val mal = mutableListOf<String>()
        for ((w, h) in listOf(320 to 568, 430 to 760)) for (l in listOf(1f, 2f)) {
            medida = DpSize(w.dp, h.dp); letra = l; rule.waitForIdle(); val n = "$w-${(l * 100).toInt()}"
            fun foto(que: String) { if (out != null) File(out, "$que-$n.png").writeBytes(Image.makeFromBitmap(rule.onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            fun grande(t: String) { val b = rule.onNodeWithTag(t).fetchSemanticsNode(); val (x, y) = with(rule.density) { b.size.width.toDp() to b.size.height.toDp() }; if (minOf(x, y) < 43.5.dp) mal += "$n: $t mide $x × $y"; val r = b.boundsInRoot; if (r.left < -0.5f || r.width < b.size.width - 1) mal += "$n: $t se sale" }
            toca("diseno-paginas"); rule.onNodeWithTag("diseno-duracion").performScrollTo(); foto("paginas"); for (t in listOf("diseno-duracion-menos", "diseno-duracion-mas", "diseno-ver-video", "diseno-duracion-todas")) { rule.onNodeWithTag(t).performScrollTo(); grande(t) }
            tocaPanel("diseno-ver-video"); espera("diseno-video"); toca("diseno-video-despues"); Thread.sleep(300); rule.waitForIdle(); foto("vista"); for (t in listOf("diseno-video-volver", "diseno-video-antes", "diseno-video-reproducir", "diseno-video-despues", "diseno-video-posicion", "diseno-video-tiempo")) { rule.onNodeWithTag(t).assertIsDisplayed(); if (t != "diseno-video-tiempo") grande(t) }
            rule.onNodeWithTag("diseno-video-imagen").fetchSemanticsNode().size.let { z -> if (with(rule.density) { z.height.toDp() } < 180.dp) mal += "$n: la imagen mide ${with(rule.density) { z.height.toDp() }} de alto" }
            toca("diseno-video-volver"); espera("diseno-lienzo"); toca("editor-grupo-exportar"); tocaPanel("diseno-formato-mp4"); foto("exportar"); for (t in listOf("diseno-a-fotos", "diseno-compartir", "diseno-ver-video", "diseno-video-720", "diseno-video-1080")) { rule.onNodeWithTag(t).performScrollTo(); grande(t) }; rule.onNodeWithTag("diseno-nota").performScrollTo(); foto("exportar-abajo")
        }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
