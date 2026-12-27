package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.CleanThis
import com.allthis.ios.data.DesignHistory
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.Designs
import com.allthis.ios.data.DiskArea
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignFormat
import com.allthis.ios.ui.DesignImages
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Diseños en el disco (guardar, leer, dañados, imágenes) y los archivos que se exportan. */
class DisenoProyectosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-diseno").toFile().path); AppDisk.fakeSpace = null; PhotoEngine.failWith = null }
    @After fun despues() { AppDisk.fakeSpace = null; PhotoEngine.failWith = null }

    private fun nuevo(w: Int = 400, h: Int = 300) = DesignProjects.create("Cartel de prueba", w, h, 1000).getOrThrow()
    private fun DesignProject.con(vararg i: DesignItem) = copy(history = history.push(i.fold(page) { p, x -> p.plus(x) }), updatedAt = updatedAt + 1)
    private fun json(p: DesignProject) = File(DesignProjects.path(p.id, DesignProjects.FILE))
    private val roja = DesignItem(0, DesignKind.SHAPE, 100f, 100f, 80f, 60f, color = 0xFFCC2020)

    /** Mitad izquierda azul opaca, mitad derecha transparente. */
    private fun png(w: Int = 200, h: Int = 100): String {
        val b = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); b.createGraphics().apply { color = Color(20, 60, 200); fillRect(0, 0, w / 2, h); dispose() }
        return File(AppDisk.temp(), "medio-${System.nanoTime()}.png").also { ImageIO.write(b, "png", it) }.path.replace('\\', '/')
    }

    @Test fun guardarYVolverAAbrirConservaTodoElHistorial() {
        val p = nuevo().con(roja).con(Designs.text(nuevo().page, "Hola\nmundo").copy(rotation = 12.5f, italic = true))
        val q = p.copy(history = p.history.undo())
        assertNull(DesignProjects.save(q).exceptionOrNull())
        val back = DesignProjects.load(p.id).project!!
        assertEquals(q, back); assertTrue(back.history.canRedo); assertEquals("Hola\nmundo", back.history.redo().current.items.last().text)
        // Fondo transparente: null tiene que sobrevivir aunque por defecto sea blanco.
        val t = back.copy(history = back.history.push(back.page.copy(background = null))); DesignProjects.save(t)
        assertNull(DesignProjects.load(p.id).project!!.page.background)
        assertTrue("\"version\":6" in json(p).readText())
    }

    @Test fun unoDanadoSeEnsenaYNoSeToca() {
        val p = nuevo().con(roja); DesignProjects.save(p); val ok = json(p).readText()
        fun prueba(text: String, why: String) {
            json(p).writeText(text)
            val e = DesignProjects.list().single(); assertNull(e.project, why); assertNotNull(e.problem, why)
            assertNotNull(DesignProjects.rename(p.id, "otro"), why)
            assertEquals(text, json(p).readText(), "$why: no se escribe encima")
        }
        prueba(ok.dropLast(20), "cortado"); prueba("", "vacío"); prueba(ok.replace("\"width\":400", "\"width\":400000"), "medida imposible")
        prueba(ok.replace("\"index\":1", "\"index\":9"), "paso que no existe"); prueba(ok.replace(p.id, "d1-1"), "otro identificador")
        prueba(ok.replace("\"version\":6", "\"version\":7"), "de una versión posterior")
        val fuera = DesignItem(1, DesignKind.IMAGE, 1f, 1f, 9f, 9f, file = "img-1.png", fileW = 10, fileH = 10)
        DesignProjects.save(p.con(fuera).also { json(p).writeText(ok) }); val conImagen = json(p).readText()
        assertNotNull(DesignProjects.load(p.id).project)
        prueba(conImagen.replace("img-1.png", "../../allthis.json"), "archivo de fuera de su carpeta")
    }

    @Test fun losValoresImposiblesSeRecortanAlLeer() {
        val p = nuevo().con(roja.copy(w = 1e9f, opacity = 7f, rotation = 725f)); DesignProjects.save(p)
        DesignProjects.load(p.id).project!!.page.items.single().let { assertEquals(20_000f, it.w); assertEquals(1f, it.opacity); assertEquals(5f, it.rotation, 0.01f) }
    }

    @Test fun borradoNoVuelveYLaLimpiezaNoLoToca() {
        val p = nuevo(); val img = DesignProjects.addImage(p.id, png()).getOrThrow()
        assertNotNull(CleanThis.protectedReason(DiskArea.DOCS, "disenos/${p.id}/${img.file}")); assertNotNull(CleanThis.protectedReason(DiskArea.DOCS, "disenos/${p.id}/proyecto.json"))
        assertTrue(CleanThis.scan().filter { "/disenos/" in it.path }.let { l -> l.size == 2 && l.none { it.selectable } })
        assertTrue(DesignProjects.delete(p.id)); assertTrue(DesignProjects.list().isEmpty())
        assertNotNull(DesignProjects.save(p).exceptionOrNull(), "guardar tarde no lo resucita"); assertTrue(DesignProjects.addImage(p.id, png()).isFailure)
        assertTrue(DesignProjects.list().isEmpty())
        assertFalse(DesignProjects.delete("../editor")); assertFalse(DesignProjects.delete(""))
    }

    @Test fun loQueNoSePudoGuardarSigueAlVolver() {
        val p = nuevo(); val q = p.con(roja)
        DesignProjects.keepUnsaved(q)
        val f = json(p); val bloqueo = File(f.path + ".tmp").apply { mkdirs(); File(this, "x").writeText("x") }
        DesignProjects.open(p.id).let { (e, err) -> assertEquals(q, e.project); assertNotNull(err) }
        assertEquals(p, DesignProjects.load(p.id).project, "el disco sigue como estaba")
        bloqueo.deleteRecursively()
        DesignProjects.open(p.id).let { (e, err) -> assertEquals(q, e.project); assertNull(err) }
        assertEquals(q, DesignProjects.load(p.id).project)
    }

    @Test fun laImagenSeCopiaExactaYConservaLaTransparencia() {
        val p = nuevo(); val src = png(); val bytes = File(src).readBytes()
        val img = DesignProjects.addImage(p.id, src).getOrThrow()
        assertEquals(DesignImage(img.file, 200, 100), img); assertContentEquals(bytes, File(DesignProjects.path(p.id, img.file)).readBytes())
        assertNull(DesignProjects.placeImage(p.id, img)); val i = DesignProjects.load(p.id).project!!.page.items.single()
        assertEquals(2f, i.w / i.h, 0.001f); assertEquals(img.file, i.file)
        val b = DesignImages.load(p.id, img, 50)!!; assertEquals(50, b.width); val px = IntArray(50 * 25).also { b.readPixels(it) }
        assertEquals(0, px[25 * 12 + 45 + 25 * 12] ushr 24, "derecha transparente"); assertEquals(255, px[50 * 12 + 5] ushr 24)
        assertTrue(DesignProjects.addImage(p.id, File(AppDisk.temp(), "no.png").apply { writeText("no soy una imagen") }.path).isFailure)
        assertTrue(DesignProjects.addImage(p.id, png(4100, 4000)).exceptionOrNull()!!.message!!.contains("16 megapíxeles"))
    }

    private fun fuentes(): FontFamily.Resolver { lateinit var f: FontFamily.Resolver; rule.setContent { f = LocalFontFamilyResolver.current }; rule.waitForIdle(); return f }
    private fun DesignProject.exporta(r: DesignExportRequest, f: FontFamily.Resolver, budget: Long = DesignExport.IMAGE_BUDGET, para: () -> Boolean = { false }) = runBlocking { DesignExport.render(this@exporta, r, pages.associate { it.pid to DesignExport.texts(it, f) }, para, budget = budget) }

    @Test fun exportaPngConTransparenciaJpegYPdf() {
        val f = fuentes(); var p = nuevo(); val img = DesignProjects.addImage(p.id, png()).getOrThrow()
        p = p.con(roja, DesignItem(0, DesignKind.IMAGE, 300f, 200f, 100f, 50f, file = img.file, fileW = 200, fileH = 100)).let { it.copy(history = it.history.push(it.page.copy(background = null))) }
        val png = p.exporta(DesignExportRequest(scale = 200), f); assertNull(png.error); assertEquals(800 to 600, png.width to png.height)
        ImageIO.read(File(png.path!!)).let { b ->
            assertEquals(800, b.width); assertEquals(0, b.getRGB(790, 10) ushr 24, "fondo transparente"); assertEquals(0xCC2020, b.getRGB(200, 200) and 0xFFFFFF)
            assertEquals(255, b.getRGB(520, 400) ushr 24); assertEquals(0, b.getRGB(680, 400) ushr 24, "la mitad transparente de la foto sigue transparente")
        }
        val jpg = p.exporta(DesignExportRequest(format = DesignFormat.JPEG), f)
        ImageIO.read(File(jpg.path!!)).let { b -> assertEquals(400, b.width); assertTrue((b.getRGB(390, 10) and 255) > 250, "en JPEG, lo transparente sale blanco"); assertTrue(abs((b.getRGB(100, 100) shr 16 and 255) - 0xCC) < 8) }
        val pdf = p.exporta(DesignExportRequest(toPhotos = false, format = DesignFormat.PDF), f); val t = File(pdf.path!!).readBytes().toString(Charsets.ISO_8859_1)
        assertTrue(t.startsWith("%PDF-1.4") && t.trimEnd().endsWith("%%EOF")); assertTrue("/MediaBox [0 0 96.00 72.00]" in t, "400 × 300 px a 300 ppp"); assertTrue(pdf.path!!.endsWith(".pdf"))
        PhotoExport.discard(png.path!!); assertFalse(File(png.path!!).parentFile.exists())
    }

    @Test fun siAlgoFaltaNoSeExportaAMedias() {
        val f = fuentes(); val p0 = nuevo(); val img = DesignProjects.addImage(p0.id, png()).getOrThrow(); val p = p0.con(Designs.image(p0.page, img.file, 200, 100))
        fun temporales() = AppDisk.list(AppDisk.temp()).filter { "compartir-diseno" in it.path }
        AppDisk.fakeSpace = DiskSpace(1000, 10, null); assertTrue("espacio" in p.exporta(DesignExportRequest(), f).error!!); AppDisk.fakeSpace = null
        assertEquals(PhotoExport.CANCELLED, p.exporta(DesignExportRequest(), f) { true }.error)
        // Cancelada en cada momento posible: nunca queda un archivo.
        for (n in 1..5) { var c = 0; val r = p.exporta(DesignExportRequest(), f) { ++c > n }; if (r.error != null) assertTrue(temporales().isEmpty(), "cancelada en $n") else PhotoExport.discard(r.path!!) }
        val chica = p.exporta(DesignExportRequest(), f, budget = 500); assertNull(chica.error); assertNotNull(chica.note, "se dice que se han reducido"); PhotoExport.discard(chica.path!!)
        assertNull(p.exporta(DesignExportRequest(), f).also { PhotoExport.discard(it.path!!) }.note)
        assertTrue(File(DesignProjects.path(p.id, img.file)).delete())
        val r = p.exporta(DesignExportRequest(), f); assertNull(r.path); assertTrue("una de las imágenes" in r.error!!); assertTrue(temporales().isEmpty())
    }

    /** Un emoji son dos unidades: cortado por la mitad, el iPhone no puede escribir el archivo. */
    @Test fun unEmojiNoSeParteAlRecortar() {
        fun entero(s: String) = s.indices.none { s[it].isHighSurrogate() && s.getOrNull(it + 1)?.isLowSurrogate() != true }
        assertEquals("aa", Designs.cut("aa😀", 3)); assertEquals("aa😀", Designs.cut("aa😀b", 4))
        assertTrue(entero(DesignProjects.cleanName("a".repeat(59) + "😀"))); assertTrue(entero(Designs.sane(Designs.text(nuevo().page, "a".repeat(Designs.MAX_TEXT - 1) + "😀")).text))
        assertTrue(entero(Designs.text(nuevo().page, "a".repeat(29) + "😀").title()))
    }

    /** Medidas impares al 50 %: el fondo llega hasta el borde y no se pierde ninguna franja. */
    @Test fun alReducirNoSobraNiFaltaUnaFranja() {
        val f = fuentes(); val p0 = DesignProjects.create("Impar", 333, 2001, 1).getOrThrow()
        val p = p0.con(DesignItem(0, DesignKind.SHAPE, 166.5f, 1991f, 333f, 20f, color = 0xFFCC2020))
        val r = p.exporta(DesignExportRequest(scale = 50), f); val b = ImageIO.read(File(r.path!!)); PhotoExport.discard(r.path!!)
        assertEquals(167 to 1001, b.width to b.height)
        for (x in listOf(0, 80, 166)) { assertEquals(0xFFCC2020.toInt(), b.getRGB(x, 1000), "última fila, $x"); assertEquals(0xFFCC2020.toInt(), b.getRGB(x, 992), "la franja empieza donde toca"); assertEquals(0xFFFFFFFF.toInt(), b.getRGB(x, 989), "encima de la franja") }
    }

    /** Si las imágenes no caben en la memoria prevista, se reducen de verdad hasta el tope. */
    @Test fun elTopeDeMemoriaSeCumple() {
        val p = nuevo(); val img = DesignProjects.addImage(p.id, png(1000, 500)).getOrThrow()
        assertEquals(816, DesignImages.load(p.id, img, 816)!!.width); assertEquals(1000, DesignImages.load(p.id, img, 1000)!!.width)
    }

    /** Un lienzo larguísimo cabe en los píxeles, pero ni los objetos ni un JPEG llegan tan lejos. */
    @Test fun unLadoDesmesuradoNoSeAdmite() {
        assertNotNull(Designs.sizeProblem(50_000, 300)); assertNotNull(Designs.sizeProblem(200, 70_000)); assertNull(Designs.sizeProblem(16_000, 900))
        assertEquals(listOf(50, 100), DesignExport.scales(nuevo(16_000, 100).page))
    }

    /** El texto semitransparente sale con su opacidad y ya va medido con ella (no se vuelve a medir al exportar). */
    @Test fun elTextoSemitransparenteConservaSuOpacidad() {
        val f = fuentes(); val base = nuevo().page.copy(background = null)
        fun fuerte(o: Float): Int { val p0 = nuevo(); val p = p0.copy(history = p0.history.push(base.plus(Designs.text(base, "MMMM").copy(fontSize = 90f, opacity = o)))); val r = p.exporta(DesignExportRequest(), f); val b = ImageIO.read(File(r.path!!)); PhotoExport.discard(r.path!!); return (0 until b.width).maxOf { x -> (0 until b.height).maxOf { y -> b.getRGB(x, y) ushr 24 } } }
        assertEquals(255, fuerte(1f)); assertTrue(abs(fuerte(0.5f) - 128) <= 3)
        assertEquals(0.5f, DesignExport.texts(base.plus(Designs.text(base, "x").copy(opacity = 0.5f)), f).values.single().layoutInput.style.color.alpha, 0.01f)
    }

    @Test fun losQueSeLlamanIgualSeDistinguen() {
        val p = nuevo().page.plus(roja).plus(Designs.text(nuevo().page, "Hola")).plus(roja)
        assertEquals(mapOf(1 to "Rectángulo, 1 de 2", 2 to "Texto: Hola", 3 to "Rectángulo, 2 de 2"), p.titles()); assertEquals(p.titles(), p.order(1, true).titles(), "el número no baila al ordenar")
    }

    @Test fun escalasColoresYTamanos() {
        assertEquals(listOf(50, 100, 200), DesignExport.scales(nuevo(1080, 1080).page)); assertEquals(listOf(50, 100), DesignExport.scales(nuevo(2480, 3508).page))
        assertEquals(0xFF3F6E46, Designs.parseHex(" 3f6e46")); assertEquals("#3F6E46", Designs.hex(0xFF3F6E46)); listOf("", "#12", "#GGGGGG", "+12345", "1234567").forEach { assertNull(Designs.parseHex(it), it) }
        assertEquals("Blanco", Designs.colorName(0xFFFFFFFF)); assertEquals(Designs.colors.size, Designs.colors.map { it.second }.toSet().size)
        assertEquals(0xFFFFFFFF, Designs.text(nuevo().page.copy(background = 0xFF1B2F55), "x").color, "sobre fondo oscuro, letra blanca")
        val t = Designs.text(nuevo().page, "x"); Designs.scaled(t, 2f).let { assertEquals(t.fontSize * 2, it.fontSize); assertEquals(t.w * 2, it.w) }
        Designs.scaled(roja, 0.0001f).let { assertEquals(80f / 60f, it.w / it.h, 0.01f, "al llegar al mínimo no se deforma"); assertEquals(8f, it.h, 0.01f) }
        val girada = roja.copy(rotation = 90f); Designs.placed(nuevo().page, girada, -1, 1).let { assertEquals(30f, it.x, 0.01f); assertEquals(260f, it.y, 0.01f) }
        assertEquals(100, (1..150).fold(DesignHistory(listOf(nuevo().page))) { h, n -> h.push(h.current.copy(background = n.toLong())) }.states.size)
        assertEquals(DesignShape.entries.size, DesignShape.entries.map { it.label }.toSet().size)
    }
}
