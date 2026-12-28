package com.allthis.ios

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignFace
import com.allthis.ios.data.DesignFont
import com.allthis.ios.data.DesignHistory
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignKit
import com.allthis.ios.data.DesignLetter
import com.allthis.ios.data.DesignLetters
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignStyles
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.Designs
import com.allthis.ios.data.LetterFile
import com.allthis.ios.data.letterMissing
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignFonts
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Random
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** La letra manuscrita que ya lleva la app, con otro nombre o variante. */
object LetraFicticia {
    private val base by lazy { File("src/commonMain/composeResources/font/mrs_saint_delafield.ttf").readBytes() }
    private fun ByteArray.u16(at: Int) = ((this[at].toInt() and 255) shl 8) or (this[at + 1].toInt() and 255)
    private fun ByteArray.put(at: Int, v: Int, n: Int) { for (k in 0 until n) this[at + k] = (v ushr (8 * (n - 1 - k))).toByte() }
    private fun ByteArray.table(tag: String) = (0 until u16(4)).map { 12 + it * 16 }.first { decodeToString(it, it + 4) == tag }
    private fun ByteArray.at(tag: String) = table(tag).let { (u16(it + 8) shl 16) or u16(it + 10) }

    fun bytes(name: String? = "Prueba", weight: Int = 400, italic: Boolean = false): ByteArray {
        val chars = name.orEmpty().toByteArray(Charsets.UTF_16BE); val extra = 18 + chars.size; val at = (base.size + 3) / 4 * 4
        val b = base.copyOf(at + extra)
        if (name != null) { b.put(at + 2, 1, 2); b.put(at + 4, 18, 2); b.put(at + 6, 3, 2); b.put(at + 8, 1, 2); b.put(at + 10, 0x409, 2); b.put(at + 12, 1, 2); b.put(at + 14, chars.size, 2); chars.copyInto(b, at + 18); b.put(b.table("name") + 8, at, 4); b.put(b.table("name") + 12, extra, 4) }
        b.put(b.at("OS/2") + 4, weight, 2); b.put(b.at("OS/2") + 62, (if (italic) 1 else 0) or (if (weight >= 700) 32 else 0), 2); b.put(b.at("head") + 44, (if (italic) 2 else 0) or (if (weight >= 700) 1 else 0), 2)
        return b
    }
    /** Dice que es cursiva solo en una de las dos tablas. */
    fun cursivaA(tabla: String) = bytes(italic = true).also { it.put(if (tabla == "OS/2") it.at("head") + 44 else it.at("OS/2") + 62, 0, 2) }
    fun archivo(name: String? = "Prueba", weight: Int = 400, italic: Boolean = false): String = File.createTempFile("Letra", ".ttf").apply { deleteOnExit(); writeBytes(bytes(name, weight, italic)) }.path
    /** Ya en «Mi estilo». */
    fun enMiEstilo(name: String = "Prueba", weight: Int = 400): DesignLetter { val (l, _) = DesignKit.bringLetter(archivo(name, weight)).getOrThrow(); assertNull(DesignKit.addLetter(l)); return DesignKit.load().getOrThrow().letter(name)!! }
}

/** Entrega D5: archivos de letra propios. */
class DisenoLetrasTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-letras").toFile().path); DesignKit.load(); AppDisk.fakeSpace = null }
    private fun kit() = DesignKit.load().getOrThrow()
    private fun enDisco(id: String) = AppDisk.list(DesignProjects.dir(id)).map { it.path.substringAfterLast('/') }.filter { it.startsWith("letra-") }

    @Test fun leeLoQueDiceElArchivo() {
        assertEquals(LetterFile("Mi Letra ñ", 700, true, false, "ttf"), LetterFile.read(LetraFicticia.bytes("Mi Letra ñ", 700, true), "x")); assertTrue("Delafield" in LetterFile.read(LetraFicticia.bytes(null), "x")!!.name)
        listOf("OS/2", "head").forEach { assertTrue(LetterFile.read(LetraFicticia.cursivaA(it), "x")!!.italic, it) }
        assertEquals("x", LetterFile.read(LetraFicticia.bytes("   "), "x")!!.name, "sin nombre: el del archivo"); assertNull(LetterFile.read(ByteArray(0), "x")); assertNull(LetterFile.read("no es una letra, es un texto".toByteArray(), "x")); assertNull(letterMissing(ByteArray(400), "a")); assertEquals("", letterMissing(LetraFicticia.bytes(), "abc")); assertEquals("字", letterMissing(LetraFicticia.bytes(), "a字"))
        // Cortado o estropeado: o se lee o se rechaza, pero nunca falla.
        val b = LetraFicticia.bytes(); for (n in 0 until b.size step 97) LetterFile.read(b.copyOf(n), "x"); val azar = Random(5)
        repeat(400) { val c = b.copyOf(); repeat(8) { c[if (it < 5) azar.nextInt(300) else azar.nextInt(c.size)] = azar.nextInt().toByte() }; LetterFile.read(c, "x") }
        val variable = File("C:/Windows/Fonts/bahnschrift.ttf"); if (variable.exists()) assertTrue(LetterFile.read(variable.readBytes(), "x")!!.axis)
    }

    @Test fun lasVariantesSeJuntanYSePuedenQuitar() {
        LetraFicticia.enMiEstilo("Una", 400); val dos = LetraFicticia.enMiEstilo("Una", 700); assertEquals(listOf(400, 700), dos.faces.map { it.weight }); assertEquals(1, kit().letters.size); assertEquals(2, enDisco(DesignKit.ID).size)
        val (otra, _) = DesignKit.bringLetter(LetraFicticia.archivo("Una", 700)).getOrThrow(); assertTrue("ya está" in DesignKit.addLetter(otra)!!); assertEquals(2, enDisco(DesignKit.ID).size, "la repetida no se queda")
        val temp = File.createTempFile("nota", ".ttf").apply { writeText("hola") }; assertTrue(".ttf u .otf" in DesignKit.bringLetter(temp.path).exceptionOrNull()!!.message!!); temp.writeBytes(ByteArray(10_000_001)); assertTrue("10 MB" in DesignKit.bringLetter(temp.path).exceptionOrNull()!!.message!!); temp.delete()
        assertNull(DesignKit.font(true, null, dos)); assertNull(DesignKit.font(false, DesignFont.GEORGIA)); assertEquals("Una", kit().titleOwn); assertTrue(kit().dresses)
        assertNull(DesignKit.removeLetter(dos)); assertEquals(null, kit().titleOwn); assertEquals(DesignFont.GEORGIA, kit().body); assertTrue(enDisco(DesignKit.ID).isEmpty()); assertNull(DesignLetters.path(dos.faces[0].file))
        repeat(10) { LetraFicticia.enMiEstilo("L$it") }; assertTrue("10" in DesignKit.addLetter(DesignKit.bringLetter(LetraFicticia.archivo("Once")).getOrThrow().first)!!); assertEquals(10, enDisco(DesignKit.ID).size)
    }

    @Test fun cadaDisenoLlevaSuCopia() {
        val l = LetraFicticia.enMiEstilo(); DesignKit.font(true, null, l); val p = DesignProjects.create("Con letra", kit().on(DesignTemplates.get("cena")!!)).getOrThrow(); assertTrue(p.page.items.any { it.own == l } && p.page.items.any { it.kind == DesignKind.TEXT && it.own == null })
        assertEquals(l.faces.map { it.file }, enDisco(p.id)); DesignKit.removeLetter(l); assertEquals(p, DesignProjects.load(p.id).project); assertNotNull(DesignLetters.bytes(l.faces[0].file), "la del diseño sigue")
        val c = DesignProjects.duplicate(p).getOrThrow(); assertEquals(1, enDisco(c.id).size); DesignProjects.delete(p.id); assertNotNull(DesignLetters.bytes(l.faces[0].file)); assertNotNull(DesignProjects.load(c.id).project)
        // Si el archivo desaparece, el diseño se abre y se guarda igual.
        AppDisk.delete(DesignProjects.path(c.id, l.faces[0].file)); assertNull(DesignLetters.bytes(l.faces[0].file)); assertTrue(DesignProjects.save(c).isSuccess); assertNotNull(DesignProjects.load(c.id).project)
    }

    @Test fun loQueNoSePuedeCopiarOLeerSeDice() {
        val l = LetraFicticia.enMiEstilo(); val p = DesignProjects.create("X", 500, 500).getOrThrow(); val q = p.copy(history = p.history.push(p.page.plus(Designs.text(p.page, "Hola").copy(own = l))))
        val f = File(DesignProjects.path(DesignKit.ID, l.faces[0].file)); val b = f.readBytes(); f.delete(); f.mkdirs(); File(f, "x").writeText("x"); if (AppDisk.exists(f.path)) { assertTrue(DesignProjects.save(q).isFailure, "sin su letra no se da por guardado"); assertEquals(p, DesignProjects.load(p.id).project) }
        f.deleteRecursively(); f.writeBytes(b); assertTrue(DesignProjects.save(q).isSuccess); val json = File(DesignProjects.path(p.id, DesignProjects.FILE)); json.writeText(json.readText().replace(l.faces[0].file, "../../allthis.json")); assertNull(DesignProjects.load(p.id).project); assertNull(DesignLetters.path("../../allthis.json"))
        val e = File(DesignProjects.root(), "mi-estilo/estilo.json"); val malo = e.readText().replace(l.faces[0].file, "../datos.ttf"); e.writeText(malo); assertTrue(DesignKit.load().isFailure); assertNotNull(DesignKit.font(true, DesignFont.DIDOT)); assertEquals(malo, e.readText())
    }

    /** Un archivo de letra se borra solo cuando nadie lo necesita. */
    @Test fun quitarLaLetraNoDejaANadieSinElla() {
        val l = LetraFicticia.enMiEstilo(); val f = l.faces[0].file; val i = DesignItem(1, DesignKind.TEXT, 50f, 50f, 90f, 20f, text = "Hola", own = l); val s = DesignStyles.add("Mío", i).getOrThrow().single()
        assertNull(DesignKit.removeLetter(l)); assertTrue(kit().letters.isEmpty()); assertNotNull(DesignLetters.path(f), "la usa un estilo"); val b = DesignProjects.create("B", DesignPage(300, 300, items = listOf(s.on(i.copy(own = null))))).getOrThrow(); assertEquals(listOf(f), enDisco(b.id))
        assertNotNull(DesignFonts.family(l)); DesignStyles.remove(s.id).getOrThrow(); assertTrue(enDisco(DesignKit.ID).isEmpty(), "ya no la usa nadie"); DesignProjects.delete(b.id); assertNull(DesignFonts.family(l), "lo que ya no está en el disco no se da por bueno")
        // Un diseño que no se pudo guardar también cuenta, y un archivo de estilos que no se lee no se toma por vacío.
        val m = LetraFicticia.enMiEstilo("Dos"); val p = DesignProjects.create("C", 300, 300).getOrThrow(); DesignProjects.keepUnsaved(p.copy(history = p.history.push(p.page.plus(i.copy(own = m))))); DesignKit.removeLetter(m); assertNotNull(DesignLetters.path(m.faces[0].file)); assertNull(DesignProjects.open(p.id).second); assertEquals(1, enDisco(p.id).size)
        val n = LetraFicticia.enMiEstilo("Tres"); File(DesignProjects.root(), "estilos.json").writeText("{roto"); DesignKit.removeLetter(n); assertNotNull(DesignLetters.path(n.faces[0].file))
    }

    @Test fun unDisenoQueNoSeCreaNoDejaRestos() {
        val l = LetraFicticia.enMiEstilo(); val mala = l.copy(faces = l.faces + DesignFace("letra-9-9.ttf", 700)); val dir = File(DesignProjects.path(DesignKit.ID, "letra-9-9.ttf")).apply { mkdirs(); File(this, "x").writeText("x") }
        if (AppDisk.exists(dir.path)) { assertTrue(DesignProjects.create("X", DesignPage(300, 300, items = listOf(DesignItem(1, DesignKind.TEXT, 50f, 50f, 90f, 20f, text = "Hola", own = mala)))).isFailure); assertTrue(DesignProjects.list().isEmpty()); assertEquals(listOf("mi-estilo"), File(DesignProjects.root()).walk().filter { it.isFile }.map { it.relativeTo(File(DesignProjects.root())).path.replace('\\', '/').substringBefore('/') }.distinct().toList()) }
        // Cierre a mitad: una carpeta con solo una letra no es un diseño.
        File(DesignProjects.root(), "d1-1").mkdirs(); File(DesignProjects.root(), "d1-1/letra-1-1.ttf").writeText("x"); assertTrue(DesignProjects.list().isEmpty())
    }

    /** Un paso que se puede rehacer también conserva su letra. */
    @Test fun lasLetrasDelHistorialTambienSeCopian() {
        val l = LetraFicticia.enMiEstilo(); val p = DesignProjects.create("X", 300, 300).getOrThrow(); val q = p.copy(history = p.history.push(p.page.plus(DesignItem(1, DesignKind.TEXT, 50f, 50f, 90f, 20f, text = "Hola", own = l))).undo())
        assertTrue(DesignProjects.save(q).isSuccess); assertEquals(1, enDisco(p.id).size)
    }

    /** Un estilo sacado de un diseño que trae su propia letra la conserva aunque se borre ese diseño; si no se puede copiar, no se guarda. */
    @Test fun unEstiloConservaLaLetraDeUnDisenoBorrado() {
        val l = LetraFicticia.enMiEstilo(); val f = l.faces[0].file; val i = DesignItem(1, DesignKind.TEXT, 50f, 50f, 90f, 20f, text = "Hola", own = l); val d = DesignProjects.create("X", DesignPage(300, 300, items = listOf(i))).getOrThrow()
        assertNull(DesignKit.removeLetter(l)); assertTrue(enDisco(DesignKit.ID).isEmpty()); val s = DesignStyles.add("Mío", i).getOrThrow().single(); assertEquals(listOf(f), enDisco(DesignKit.ID))
        DesignProjects.delete(d.id); assertNotNull(DesignLetters.path(f), "la guarda el estilo"); DesignStyles.remove(s.id).getOrThrow(); assertNull(DesignLetters.path(f))
        // Si el estilo no se llega a escribir, su letra no se queda suelta.
        val m = LetraFicticia.enMiEstilo("Dos"); DesignProjects.create("Y", DesignPage(300, 300, items = listOf(i.copy(own = m)))).getOrThrow(); DesignKit.removeLetter(m); val lista = File(DesignProjects.root(), "estilos.json"); lista.delete(); File(lista, "x").mkdirs()
        assertTrue(DesignStyles.add("No", i.copy(own = m)).isFailure); lista.deleteRecursively(); DesignLetters.drop(m); assertTrue(enDisco(DesignKit.ID).isEmpty())
    }

    @Test fun unEstiloGuardadoLlevaLaLetra() {
        val l = LetraFicticia.enMiEstilo(); val i = DesignItem(1, DesignKind.TEXT, 50f, 50f, 90f, 20f, text = "Hola", own = l); val s = DesignStyles.add("Mío", i).getOrThrow().single(); assertEquals(s, DesignStyles.load().getOrThrow().single()); assertEquals(l, s.on(i.copy(own = null)).own); assertNull(s.copy(own = null).on(i).own, "un estilo con letra del sistema quita la propia")
    }

    /** Lo que se exporta lleva la letra, su negrita de verdad si está y una simulada si no. */
    @Test fun seDibujaYSeExporta() {
        val r = createFontFamilyResolver(); val m = TextMeasurer(r, Density(1f), LayoutDirection.Ltr)
        fun tinta(i: DesignItem): Int {
            val p = DesignProject("d1-1", "X", 1, 1, DesignHistory(listOf(DesignPage(900, 300, 0xFFFFFFFF, listOf(com.allthis.ios.ui.DesignDraw.fitted(i, m))))), DesignProjects.VERSION)
            val out = runBlocking { DesignExport.render(p, DesignExportRequest(), p.pages.associate { it.pid to DesignExport.texts(it, r) }, { false }, say = {}) }; assertNull(out.error)
            val im = ImageIO.read(File(out.path!!)); return (0 until im.width).sumOf { x -> (0 until im.height).count { y -> im.getRGB(x, y) and 255 < 128 } }
        }
        val sola = LetraFicticia.enMiEstilo("Sola"); val doble = LetraFicticia.enMiEstilo("Doble").let { LetraFicticia.enMiEstilo("Doble", 700) }
        val t = DesignItem(1, DesignKind.TEXT, 450f, 150f, 850f, 200f, color = 0xFF000000, text = "Hola mundo", fontSize = 120f); val sistema = tinta(t); val propia = tinta(t.copy(own = sola)); assertTrue(propia > 200 && kotlin.math.abs(propia - sistema) > 500, "$sistema $propia")
        val simulada = tinta(t.copy(own = sola, bold = true)); assertTrue(simulada > propia * 1.1, "$propia $simulada"); assertEquals(propia, tinta(t.copy(own = doble, bold = true)), "la negrita es la de su archivo, que aquí se dibuja igual")
        assertNotNull(DesignFonts.family(sola)); val rota = DesignLetter("Rota", listOf(DesignFace("letra-1-1.ttf"))); File(DesignProjects.path(DesignKit.ID, "letra-1-1.ttf")).writeBytes(ByteArray(5000)); assertNull(DesignFonts.family(rota)); assertEquals(sistema, tinta(t.copy(own = rota)))
        File("C:/Windows/Fonts/bahnschrift.ttf").takeIf { it.exists() }?.let { f -> val c = File.createTempFile("variable", ".ttf"); f.copyTo(c, true); val (v, _) = DesignKit.bringLetter(c.path).getOrThrow(); DesignKit.addLetter(v); assertEquals(listOf(400, 700), (DesignFonts.family(v) as FontListFontFamily).fonts.map { it.weight.weight }, "su negrita, no una simulada"); assertTrue(tinta(t.copy(own = v, bold = true)) > tinta(t.copy(own = v)) * 1.1) }
    }
}
