package com.allthis.ios

import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignHistory
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignSpot
import com.allthis.ios.data.Designs
import com.allthis.ios.data.PdfPages
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.blank
import com.allthis.ios.data.chosen
import com.allthis.ios.data.grouped
import com.allthis.ios.data.isGroup
import com.allthis.ios.data.locked
import com.allthis.ios.data.withBackground
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignFormat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Entrega D4: varias páginas en el historial, en el disco y al exportar. */
class DisenoPaginasTest {
    @get:Rule val rule = createComposeRule()
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-paginas").toFile().path); AppDisk.appendsLeft = null; AppDisk.fakeSpace = null }
    @After fun despues() { AppDisk.appendsLeft = null; AppDisk.fakeSpace = null }

    private val colores = listOf(0xFFCC2020, 0xFF20CC20, 0xFF2020CC)
    private fun hoja(n: Int) = DesignPage(200, 100, colores[n], pid = n)
    private fun tres() = DesignProjects.create("Tres", listOf(hoja(0), hoja(1), hoja(2)), 1000).getOrThrow()
    private val forma = DesignItem(0, DesignKind.SHAPE, 50f, 50f, 20f, 20f)
    private val DesignHistory.orden get() = pages.map { it.pid }

    @Test fun anadirOrdenarQuitarYDeshacer() {
        val h0 = DesignHistory(listOf(DesignPage(200, 100, 0xFFCC2020).plus(forma)))
        val h1 = h0.insert(0, h0.current.blank()); assertEquals(listOf(0, 1), h1.orden); assertEquals(1, h1.at); assertTrue(h1.pages[1].items.isEmpty()); assertEquals(0xFFCC2020, h1.pages[1].background)
        val h2 = h1.insert(0, h1.pages[0]); assertEquals(listOf(0, 2, 1), h2.orden); assertEquals(h2.pages[0].items, h2.pages[1].items)
        val h3 = h2.move(0, 1); assertEquals(listOf(2, 0, 1), h3.orden); assertEquals(1, h3.at); assertEquals(h3, h3.move(2, 1), "no se sale por el final"); assertEquals(h3, h3.move(0, -1))
        val h4 = h3.push(h3.pages[2].plus(forma), 2); assertEquals(1, h4.pages[2].items.size); assertEquals(h3.pages.take(2), h4.pages.take(2), "las demás no cambian")
        val h5 = h4.remove(1); assertEquals(listOf(2, 1), h5.orden); assertEquals(6, h5.size)
        // Deshacer hasta el principio y rehacer hasta el final pasa por los mismos sitios.
        var h = h5; listOf(h4, h3, h2, h1, h0).forEach { e -> h = h.undo(); assertEquals(e.pages, h.pages); assertEquals(e.at, h.at) }; assertFalse(h.canUndo); repeat(5) { h = h.redo() }; assertEquals(h5, h); assertFalse(h.canRedo)
        // Se enseña lo que cambia: la quitada que vuelve, la editada, la vecina de una que desaparece.
        assertEquals(0, h5.shows(h4)); assertEquals(1, h4.shows(h3)); assertEquals(0, h3.shows(h2)); assertEquals(0, h2.shows(h1)); assertEquals(2, h1.shows(h2)); assertTrue(h4.shows(h5) in h5.orden)
        assertEquals(h0, h0.remove(0), "la última no se quita"); assertNull(h0.steps.firstOrNull(), "con una sola página se guarda como antes")
        // Cada versión de una página se guarda una vez: 6 pasos con 3 páginas son 4 hojas.
        assertEquals(4, h5.states.size)
    }

    /** Llevar objetos a otra página: un solo paso, con su grupo, sin mezclar números ni tocar lo fijado. */
    @Test fun llevarAOtraPagina() {
        val p = hoja(0).plus(forma).plus(forma.copy(x = 90f)).plus(forma.copy(x = 130f)).grouped(setOf(1, 2)); val q = hoja(1).plus(forma.copy(y = 20f)).plus(forma.copy(y = 30f)).grouped(setOf(1, 2)); val h = DesignHistory(listOf(p)).insert(0, q)
        val (m, n) = h.carry(setOf(1, 2), 0, 1, copy = false); assertEquals(setOf(3, 4), n); assertEquals(h.size + 1, m.size); assertEquals(1, m.at); assertEquals(listOf(3), m.pages[0].items.map { it.id })
        assertEquals(listOf(50f, 90f), m.pages[1].chosen(n).map { it.x }, "en el mismo sitio"); assertEquals(listOf(1, 2, 3, 4), m.pages[1].items.map { it.id }); assertTrue(m.pages[1].isGroup(n) && m.pages[1].isGroup(setOf(1, 2)), "dos grupos distintos"); assertEquals(h.pages, m.undo().pages); assertEquals(m.pages, m.undo().redo().pages)
        // Uno solo de un grupo: allí va suelto y el que se queda también.
        h.carry(setOf(1), 0, 1, copy = false).let { (x, k) -> assertEquals(0, x.pages[1].item(k.single())!!.group); assertTrue(x.pages[0].items.none { it.group != 0 }) }
        // Copiar deja el original; a una nueva, con el mismo fondo y detrás.
        h.carry(setOf(3), 0, null, copy = true).let { (x, k) -> assertEquals(p.items, x.pages[0].items); assertEquals(3, x.pages.size); assertEquals(1, x.at); assertEquals(p.background, x.pages[1].background); assertEquals(setOf(1), k); assertEquals(3, x.orden.toSet().size); assertEquals(q.items, x.pages[2].items) }
        // Lo fijado no se mueve, pero se copia, y la copia se puede tocar.
        val f = h.push(p.locked(setOf(3), true), 0); assertEquals(f to emptySet(), f.carry(setOf(3), 0, 1, copy = false)); f.carry(setOf(3), 0, 1, copy = true).let { (x, k) -> assertTrue(x.pages[0].item(3)!!.locked && !x.pages[1].item(k.single())!!.locked) }
        // Lo imposible no hace nada.
        for ((ids, to) in listOf(setOf(1) to 0, setOf(1) to 7, setOf(99) to 1, emptySet<Int>() to 1)) assertEquals(h to emptySet(), h.carry(ids, 0, to, copy = false))
        var lleno = h; while (!lleno.full) lleno = lleno.insert(0, hoja(2)); assertEquals(lleno to emptySet(), lleno.carry(setOf(1), 0, null, copy = true))
    }

    @Test fun losTopes() {
        var h = DesignHistory(listOf(hoja(0))); repeat(80) { h = h.insert(h.pages.lastIndex, hoja(0).copy(background = it.toLong())) }
        assertEquals(DesignHistory.MAX_PAGES, h.pages.size); assertTrue(h.full); assertEquals(50, h.orden.toSet().size)
        // Con más de 100 pasos se van los primeros y las versiones que ya no usa nadie.
        repeat(130) { n -> h = h.push(h.pages[3].copy(background = 1000L + n), 3) }; assertEquals(DesignHistory.MAX, h.size); assertEquals(49 + 100, h.states.size); assertEquals(1129, h.pages[3].background)
        repeat(99) { h = h.undo() }; assertFalse(h.canUndo); assertEquals(1030, h.pages[3].background)
        // Tras deshacer una página nueva, la siguiente no hereda su número.
        val a = DesignHistory(listOf(hoja(0))).insert(0, hoja(0)); assertEquals(2, a.undo().insert(0, hoja(0)).orden.last())
        assertEquals(2, a.undo().let { it.push(it.current.plus(forma)) }.insert(0, hoja(0)).orden.last(), "tampoco si se ha cambiado algo en medio")
        // Deshacer un cambio en varias enseña una que cambia, no la de donde salió.
        val f = DesignHistory(listOf(hoja(0))).insert(0, hoja(1)).let { it.push(it.pages.withBackground(it.pages[0]), 0) }; assertEquals(1, f.shows(f.undo())); assertEquals(1, f.undo().shows(f))
        // 30 carteles A4 en PDF no piden gigas libres.
        val a4 = List(30) { DesignPage(2480, 3508, pid = it) }; assertTrue(DesignExport.neededBytes(a4, DesignExportRequest(format = DesignFormat.PDF)) < 400_000_000)
        assertEquals(listOf(0xFF2020CC, 0xFF2020CC), listOf(hoja(0).plus(forma), hoja(1)).withBackground(hoja(2)).map { it.background })
    }

    @Test fun seGuardaSeAbreYLoAntiguoSigueValiendo() {
        val p = tres(); val q = p.copy(history = p.history.move(0, 2).remove(0).undo()); DesignProjects.save(q).getOrThrow(); assertEquals(q, DesignProjects.load(p.id).project); assertEquals(3, p.pages.size); assertFalse(p.history.canUndo)
        val f = File(DesignProjects.path(p.id, DesignProjects.FILE)); val bien = f.readText()
        fun roto(t: String) { assertTrue(t != bien); f.writeText(t); DesignProjects.load(p.id).let { assertNull(it.project, t); assertTrue("dañado" in it.problem!!) }; assertEquals(t, f.readText(), "no se toca") }
        roto(bien.replace("[1,2,0]", "[1,2,9]")); roto(bien.replace("[1,2,0]", "[1,1,0]")); roto(bien.replace("[1,2,0]", "[]")); roto(bien.replace("\"index\":1", "\"index\":7"))
        // Un archivo de D3 (sin pasos ni números de página) se abre con todo su historial.
        val v = DesignProjects.create("Antiguo", 300, 200, 2000).getOrThrow(); val g = File(DesignProjects.path(v.id, DesignProjects.FILE))
        g.writeText("""{"id":"${v.id}","name":"Antiguo","createdAt":2000,"updatedAt":2000,"history":{"states":[{"width":300,"height":200},{"width":300,"height":200,"background":4278190335}],"index":1},"version":3}""")
        val w = DesignProjects.load(v.id).project!!; assertEquals(2, w.history.size); assertEquals(1, w.pages.size); assertEquals(4278190335, w.page.background); assertEquals(0xFFFFFFFF, w.history.undo().current.background)
        DesignProjects.save(w).getOrThrow(); assertTrue("\"version\":8" in g.readText()); assertFalse("steps" in g.readText())
    }

    @Test fun laFotoVaASuPaginaYLaCopiaLasLlevaTodas() {
        val p = tres(); val img = DesignProjects.addImage(p.id, FotoFicticia.archivo(60, 30)).getOrThrow(); val otra = DesignProjects.addImage(p.id, FotoFicticia.archivo(50, 30)).getOrThrow()
        assertNull(DesignProjects.placeImage(p.id, img, DesignSpot(null, null, 2))); assertNull(DesignProjects.placeImage(p.id, otra, DesignSpot(null, null, 1)))
        val q = DesignProjects.load(p.id).project!!; assertEquals(listOf(null, otra.file, img.file), q.pages.map { it.items.firstOrNull()?.file })
        assertEquals(1, q.history.remove(1).photo(img, DesignSpot(null, null, 1), or = 0).first.pages[0].items.size, "si su página ya no está, va a la que se ve")
        // Una copia de la página lleva los mismos números y archivos: si se quita, la foto que esperaba no pisa la de la original.
        val conFoto = q.history; val doble = conFoto.insert(2, conFoto.pages[2]); val i = doble.pages[3].items.single(); val (tarde, donde) = doble.undo().photo(otra, DesignSpot(i.id, i.file, doble.pages[3].pid), or = 2); assertEquals(2, donde); assertEquals(listOf(img.file, otra.file), tarde.pages[2].items.map { it.file })
        val c = DesignProjects.duplicate(q).getOrThrow(); assertEquals(q.pages, c.pages); assertFalse(c.history.canUndo); assertTrue(DesignProjects.delete(q.id)); listOf(img, otra).forEach { assertTrue(AppDisk.exists(DesignProjects.path(c.id, it.file))) }; assertEquals(c, DesignProjects.load(c.id).project)
    }

    private fun fuentes(): FontFamily.Resolver { lateinit var f: FontFamily.Resolver; rule.setContent { f = LocalFontFamilyResolver.current }; rule.waitForIdle(); return f }
    private val dichos = mutableListOf<String>()
    private fun DesignProject.exporta(r: DesignExportRequest, f: FontFamily.Resolver, para: () -> Boolean = { false }) = runBlocking { DesignExport.render(this@exporta, r, pages.associate { it.pid to DesignExport.texts(it, f) }, para, say = { dichos += it }) }
    private fun temporales() = AppDisk.list(AppDisk.temp()).filter { "compartir-diseno" in it.path }
    /** Color del centro de cada JPEG que lleva el PDF. */
    private fun colores(pdf: ByteArray): List<Int> { val t = String(pdf, Charsets.ISO_8859_1); return Regex("/DCTDecode /Length (\\d+) >>\nstream\n").findAll(t).map { m -> val a = m.range.last + 1; ImageIO.read(ByteArrayInputStream(pdf, a, m.groupValues[1].toInt())).let { it.getRGB(it.width / 2, it.height / 2) } }.toList() }
    private fun parecido(a: Int, b: Long) = listOf(16, 8, 0).all { s -> abs((a shr s and 255) - ((b shr s) and 255).toInt()) < 12 }

    @Test fun elPdfLlevaTodasEnOrden() {
        val f = fuentes(); val p = tres().let { it.copy(history = it.history.move(0, 2)) }; val r = p.exporta(DesignExportRequest(format = DesignFormat.PDF), f)
        assertNull(r.error); assertEquals(3, r.pages); assertEquals(1, r.paths.size); val b = File(r.path!!).readBytes(); assertEquals(b.size.toLong(), r.bytes); val t = String(b, Charsets.ISO_8859_1)
        assertTrue("/Count 3" in t); colores(b).let { l -> assertEquals(3, l.size); listOf(1, 2, 0).forEachIndexed { n, c -> assertTrue(parecido(l[n], colores[c]), "página ${n + 1}") } }
        // El índice apunta de verdad a cada objeto.
        val x = t.substringAfterLast("startxref\n").substringBefore("\n").toInt(); assertTrue(t.startsWith("xref", x)); Regex("(\\d{10}) 00000 n").findAll(t.substring(x)).forEachIndexed { n, m -> assertTrue(t.startsWith("${n + 1} 0 obj", m.groupValues[1].toInt()), "objeto ${n + 1}") }
        assertEquals(listOf(1, 2, 3).map { "Preparando la página $it de 3…" }, dichos); PhotoExport.discard(r.path!!)
        val una = p.exporta(DesignExportRequest(format = DesignFormat.PDF, all = false, page = 2), f); assertEquals(1, una.pages); assertTrue(parecido(colores(File(una.path!!).readBytes()).single(), colores[2])); PhotoExport.discard(una.path!!); assertTrue(temporales().isEmpty())
        // Escrito a trozos o de una vez, sale lo mismo.
        val hojas = List(3) { PdfPages.Page(ByteArray(10) { n -> n.toByte() }, 1, 1, 10.0 + it, 20.0) }; val trozos = java.io.ByteArrayOutputStream(); PdfPages.Writer(3) { trozos.write(it); true }.apply { hojas.forEach(::page); end() }; assertTrue(PdfPages.build(hojas).contentEquals(trozos.toByteArray()))
    }

    @Test fun lasImagenesSalenUnaPorPagina() {
        val f = fuentes(); val p = tres(); val r = p.exporta(DesignExportRequest(all = true, scale = 200), f); assertEquals(3, r.paths.size); assertEquals(3, r.pages); assertEquals(r.paths, r.paths.sorted()); assertEquals(r.paths.sumOf { File(it).length() }, r.bytes)
        r.paths.forEachIndexed { n, s -> ImageIO.read(File(s)).let { assertEquals(400 to 200, it.width to it.height); assertEquals(colores[n].toInt(), it.getRGB(5, 5)) } }; r.paths.forEach(PhotoExport::discard); assertTrue(temporales().isEmpty())
        val una = p.exporta(DesignExportRequest(page = 1), f); assertEquals(1, una.paths.size); assertEquals(colores[1].toInt(), ImageIO.read(File(una.path!!)).getRGB(5, 5)); PhotoExport.discard(una.path!!)
        assertTrue("ya no está" in p.exporta(DesignExportRequest(page = 9), f).error!!)
    }

    @Test fun siUnaFallaNoQuedaNada() {
        val f = fuentes(); val p0 = tres(); val img = DesignProjects.addImage(p0.id, FotoFicticia.archivo(60, 30)).getOrThrow(); val p = p0.copy(history = p0.history.photo(img, DesignSpot(null, null, 2)).first)
        for (formato in DesignFormat.entries - DesignFormat.VIDEO) {
            for (n in 0..16) { var c = 0; val r = p.exporta(DesignExportRequest(format = formato, all = true), f) { ++c > n }; if (r.error != null) assertEquals(PhotoExport.CANCELLED, r.error) else r.paths.forEach(PhotoExport::discard); assertTrue(temporales().isEmpty(), "$formato cancelada en $n") }
        }
        // El disco se llena a mitad del PDF, en cualquier trozo.
        val pdf = DesignExportRequest(format = DesignFormat.PDF)
        for (n in listOf(0, 3, 9, 20, 30)) { AppDisk.appendsLeft = n; val r = p.exporta(pdf, f); assertNull(r.path, "con $n trozos"); assertTrue("espacio" in r.error!!); assertTrue(temporales().isEmpty()) }; AppDisk.appendsLeft = null
        // Lo que hace falta libre cuenta todas las páginas.
        AppDisk.fakeSpace = com.allthis.ios.data.DiskSpace(10_000_000, PhotoExport.neededBytes(200, 100) + 50_000, null); assertTrue("espacio" in p.exporta(pdf, f).error!!); assertNull(p.exporta(DesignExportRequest(), f).also { it.paths.forEach(PhotoExport::discard) }.error); AppDisk.fakeSpace = null
        // Un fallo inesperado (aquí, un texto sin medir en la segunda) tampoco deja nada.
        val t = p.copy(history = p.history.push(p.pages[1].plus(Designs.text(p.pages[1], "x")), 1)); assertTrue(runCatching { runBlocking { DesignExport.render(t, DesignExportRequest(all = true), t.pages.associate { it.pid to emptyMap() }) } }.isFailure); assertTrue(temporales().isEmpty())
        assertTrue(File(DesignProjects.path(p.id, img.file)).delete()); assertTrue("de la página 3" in p.exporta(pdf, f).error!!); assertTrue(temporales().isEmpty()); assertNotNull(p.exporta(DesignExportRequest(page = 0), f).also { it.paths.forEach(PhotoExport::discard) }.path, "las demás se pueden exportar")
    }
}
