package com.allthis.ios

import com.allthis.ios.data.*
import androidx.compose.ui.text.font.createFontFamilyResolver
import com.allthis.ios.ui.InkRows
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.LayerInk
import com.allthis.ios.ui.marking
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** AllEdit, E4: textos, dibujos y formas dentro del proyecto de una foto, y en el archivo exportado. Aún no se añaden desde la pantalla. */
class FotoCapasTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-capas").toFile().path) }

    private val base = PhotoLayers.page(1200, 900)
    private val capas = base.plus(Designs.text(base, "Verano").copy(x = 500f, y = 300f)).plus(Designs.shape(base, DesignShape.STAR).copy(x = 1500f, y = 1000f, rotation = 20f, color = 0xFFF4C430))
    private fun proyecto() = PhotoProjects.create(FotoFicticia.archivo(1200, 900), "Ficticia", 1_000).getOrThrow()
    private fun PhotoProject.con(e: PhotoEdit) = copy(history = history.push(e)).also { PhotoProjects.save(it).getOrThrow() }
    private fun texto(p: PhotoProject) = File(PhotoProjects.dir(p.id), PhotoProjects.FILE)
    private fun version(p: PhotoProject) = Regex("\"version\"\\s*:\\s*(\\d+)").find(texto(p).readText())!!.groupValues[1].toInt()

    @Test fun seGuardanYVuelvenIguales() {
        val p = proyecto().con(PhotoEdit(exposure = 0.3f, layers = capas)); assertEquals(3, version(p)); val q = PhotoProjects.load(p.id)
        assertNull(q.problem); assertEquals(p.history, q.project!!.history); assertEquals(capas, q.project!!.history.current.layers); assertNull(q.project!!.history.undo().current.layers)
        // Deshacer no quita la versión: rehacer las necesita.
        PhotoProjects.save(p.copy(history = p.history.undo())).getOrThrow(); assertEquals(3, version(p)); assertEquals(capas, PhotoProjects.load(p.id).project!!.history.redo().current.layers)
    }

    /** Una foto sin capas se escribe como siempre: la IPA anterior la sigue abriendo. */
    @Test fun sinCapasElArchivoNoCambia() {
        val p = proyecto().con(PhotoEdit(exposure = 0.3f)); assertEquals(1, version(p)); assertTrue("layers" !in texto(p).readText())
        val q = p.con(PhotoEdit(fx = PhotoFx(grain = 0.2f))); assertEquals(2, version(q)); assertTrue("layers" !in texto(q).readText())
        val vacia = proyecto().con(PhotoEdit(exposure = 0.1f, layers = base)); assertEquals(1, version(vacia)); assertNull(vacia.history.current.layers); assertTrue(PhotoEdit(layers = base).isOriginal)
    }

    @Test fun quienLasConservaYQuienNo() {
        val e = PhotoEdit(turns = 1, zoom = 2f, exposure = 0.4f, layers = capas); assertTrue(!e.isOriginal)
        assertEquals(capas, e.withoutShape().layers); assertEquals(capas, e.withoutColor().layers); assertEquals(capas, e.wearing(PhotoEdit(warmth = 0.5f)).layers); assertEquals(capas, e.turned(true).layers); assertEquals(capas, e.mirrored().layers)
        assertNull(e.look().layers); assertNull(e.marking().layers); assertNull(e.onlyShape().layers); assertNull(e.paint()!!.layers)
        assertNull(PhotoEdit().wearing(e).layers, "las capas de una foto no pasan a otra")
    }

    /** Un proyecto que pide algo imposible se enseña como dañado y no se toca. */
    @Test fun loQueNoCuadraNoSeToca() {
        val malas = listOf(capas.copy(items = capas.items + capas.items), capas.copy(width = 0), base.copy(items = listOf(DesignItem(1, DesignKind.IMAGE, 1f, 1f, 9f, 9f, file = "../fuera.jpg", fileW = 9, fileH = 9))),
            base.copy(items = List(PhotoLayers.LIMIT + 1) { capas.items[0].copy(id = it + 1) }))
        for ((n, m) in malas.withIndex()) { assertTrue(!PhotoLayers.safe(m), "$n"); val p = proyecto().con(PhotoEdit(layers = capas)); val bien = kotlinx.serialization.json.Json.encodeToString(DesignPage.serializer(), capas); val f = texto(p)
            fun dentro(d: DesignPage) = kotlinx.serialization.json.Json.encodeToString(kotlinx.serialization.serializer<String>(), kotlinx.serialization.json.Json.encodeToString(DesignPage.serializer(), d))
            assertTrue(dentro(capas) in f.readText(), bien); f.writeText(f.readText().replace(dentro(capas), dentro(m))); val antes = f.readText(); val r = PhotoProjects.load(p.id)
            assertNull(r.project, "$n"); assertTrue("dañado" in r.problem!!); assertEquals(antes, f.readText()) }
        val p = proyecto().con(PhotoEdit(layers = capas)); val f = texto(p); f.writeText(f.readText().replace("\"version\":3", "\"version\":${PhotoProjects.VERSION + 1}")); assertTrue("más nueva" in PhotoProjects.load(p.id).problem!!)
    }

    @Test fun alCambiarDeFormaQuedanDondeEstaban() {
        assertEquals(2048 to 1536, base.width to base.height); assertSame(capas, PhotoLayers.recast(capas, 4000, 3000)); assertSame(capas, PhotoLayers.recast(capas, 1599, 1200), "un píxel de redondeo no es otra forma")
        for ((w, h) in listOf(1000 to 1000, 900 to 1600, 1600 to 900, 5000 to 500)) { val n = PhotoLayers.recast(capas, w, h); val a = PhotoLayers.place(capas, w, h); val b = PhotoLayers.place(n, w, h)
            assertNotEquals(capas, n); assertEquals(capas.items.map { it.id }, n.items.map { it.id })
            capas.items.zip(n.items).forEach { (i, j) -> val cerca = maxOf(w, h) / 400f
                assertTrue(abs(a.left + i.x * a.k - b.left - j.x * b.k) < cerca && abs(a.top + i.y * a.k - b.top - j.y * b.k) < cerca, "$w×$h"); assertTrue(abs(i.w * a.k - j.w * b.k) < cerca); if (i.kind == DesignKind.TEXT) assertTrue(abs(i.fontSize * a.k - j.fontSize * b.k) < cerca); assertEquals(i.rotation, j.rotation) } }
    }

    /** Sin quien las dibuje, exportar lo dice en vez de dar una foto sin el texto. */
    @Test fun noSeExportaSinEllas() = runBlocking {
        val p = proyecto().con(PhotoEdit(layers = capas)); val r = PhotoExport.render(p, ExportSize.entries.first(), ExportQuality.entries.first()); assertNull(r.path); assertEquals(PhotoLayers.NO_INK, r.error)
        assertTrue(File(AppDisk.temp()).walk().none { it.name.startsWith("AllThis-Ficticia") })
    }

    private val letras = createFontFamilyResolver()
    private val estrella = base.plus(Designs.shape(base, DesignShape.RECT).copy(x = 1024f, y = 768f, w = 600f, h = 400f, color = 0xFFF4C430))
    private fun exporta(p: PhotoProject, size: ExportSize = ExportSize.entries.first(), now: Long = 5) = runBlocking { PhotoExport.render(p, size, ExportQuality.HIGH, now = now, ink = LayerInk(letras)) }.also { assertNull(it.error) }.path!!.let { javax.imageio.ImageIO.read(File(it)) }
    private fun cerca(a: Int, b: Int, tope: Int = 12) = listOf(0, 8, 16).all { abs(((a shr it) and 255) - ((b shr it) and 255)) <= tope }

    /** El objeto, en su sitio y con su color; el resto de la foto, como sin capas. En todas las medidas. */
    @Test fun elArchivoLasLleva() {
        for (s in ExportSize.entries) { val con = exporta(proyecto().con(PhotoEdit(layers = estrella)), s, 5); val sin = exporta(proyecto(), s, 6); assertEquals(sin.width to sin.height, con.width to con.height); val k = con.width / 2048f
            for ((x, y) in listOf(1024 to 768, 740 to 580, 1310 to 955)) assertTrue(cerca(con.getRGB((x * k).toInt(), (y * k).toInt()), 0xF4C430), "$s $x,$y ${Integer.toHexString(con.getRGB((x * k).toInt(), (y * k).toInt()))}")
            for ((x, y) in listOf(100 to 100, 1900 to 1400, 1024 to 480, 680 to 768)) assertTrue(cerca(con.getRGB((x * k).toInt(), (y * k).toInt()), sin.getRGB((x * k).toInt(), (y * k).toInt())), "$s $x,$y") }
    }

    /** En un PNG con el fondo quitado se ven también sobre lo transparente, y a medias siguen siendo a medias. */
    @Test fun sobreLoTransparente() {
        val nada = PhotoZone(ZoneKind.OVAL, fill = PhotoZone.CLEAR); val media = estrella.copy(items = estrella.items.map { it.copy(opacity = 0.5f) })
        val sin = exporta(proyecto().con(PhotoEdit(zones = listOf(nada))), now = 7); val hueco = (0 until sin.height step 20).flatMap { y -> (0 until sin.width step 20).map { x -> x to y } }.first { (x, y) -> sin.getRGB(x, y) ushr 24 == 0 }
        val aqui = { d: DesignPage -> d.copy(items = d.items.map { it.copy(x = hueco.first * 2048f / sin.width, y = hueco.second * 2048f / sin.width) }) }
        val lleno = exporta(proyecto().con(PhotoEdit(zones = listOf(nada), layers = aqui(estrella))), now = 8).getRGB(hueco.first, hueco.second); assertEquals(0xFFF4C430.toInt(), lleno)
        val medio = exporta(proyecto().con(PhotoEdit(zones = listOf(nada), layers = aqui(media))), now = 9).getRGB(hueco.first, hueco.second); assertTrue(abs((medio ushr 24) - 128) <= 1 && cerca(medio, 0xF4C430, 2), Integer.toHexString(medio))
    }

    private fun filas(r: PixelRows, w: Int, h: Int) = IntArray(w * h).also { l -> val f = IntArray(w); for (y in 0 until h) { r.row(y, f); f.copyInto(l, y * w) } }

    /** A tiras, entero o solo una ventana: los mismos píxeles, también con sombra, borde suave, contorno y giro. */
    @Test fun aTirasSaleIgual() {
        assertTrue(runBlocking { ArtShelf.load() }); val t = Designs.text(base, "Verano 🌞").copy(x = 900f, y = 700f, rotation = 25f, edge = 0.05f, shadow = DesignShadow())
        val p = base.plus(t).plus(Designs.shape(base, DesignShape.STAR).copy(x = 1500f, y = 900f, soft = 0.1f, rotation = 12f)).plus(Designs.art(base, ArtShelf.find("p-red-heart")!!).copy(x = 400f, y = 400f)); val m = DesignExport.texts(p, letras)
        val todo = filas(InkRows(p, InkArea(1000, 750), m), 1000, 750); assertTrue(todo.count { it ushr 24 > 0 } > 20_000)
        // Skia suaviza el canto de un dibujo de otra manera si la tira lo corta: ahí se admite un pelo. Lo de dentro, igual; y nada que se junte en los cortes.
        fun igual(a: IntArray, b: IntArray, w: Int, que: String, corte: Int = 0) {
            fun lejos(i: Int): Int { val x = a[i]; val y = b[i]; val ax = x ushr 24; val ay = y ushr 24; return maxOf(abs(ax - ay), listOf(0, 8, 16).maxOf { abs(((x shr it) and 255) * ax - ((y shr it) and 255) * ay) / 255 }) }
            val malos = a.indices.filter { lejos(it) > 6 }; assertTrue(malos.size < a.size / 1000, "$que: ${malos.size}")
            fun por(c: Int, s: Int) = if (s == 24) c ushr 24 else ((c shr s) and 255) * (c ushr 24) / 255
            // Un canto: el color nuevo está entre los de alrededor.
            fun canto(i: Int) = listOf(0, 8, 16, 24).all { s -> val l = listOf(0, -1, 1, -w, w, -w - 1, -w + 1, w - 1, w + 1).mapNotNull { d -> a.getOrNull(i + d)?.let { por(it, s) } }; por(b[i], s) in l.min() - 6..l.max() + 6 }
            malos.firstOrNull { !canto(it) }?.let { throw AssertionError("$que: ${it % w},${it / w} no es un canto: ${Integer.toHexString(a[it])} y ${Integer.toHexString(b[it])}") }
            if (corte > 0 && malos.isNotEmpty()) { val junto = malos.count { (it / w) % corte in listOf(0, corte - 1) }; assertTrue(junto <= malos.size * 6 / corte + 6, "$que: $junto de ${malos.size} en los cortes") }
        }
        igual(todo, filas(InkRows(p, InkArea(1000, 750), m, most = 64_000), 1000, 750), 1000, "tiras", 64); igual(todo, filas(InkRows(p, InkArea(1000, 750), m, most = 1), 1000, 750), 1000, "una fila")
        val v = filas(InkRows(p, InkArea(1000, 750, 300, 200, 400, 300), m), 400, 300); igual(IntArray(400 * 300) { todo[(it / 400 + 200) * 1000 + it % 400 + 300] }, v, 400, "ventana")
    }

    /** Las dos formas de guardar la transparencia, la del iPhone y la del ordenador, dan lo mismo. */
    @Test fun lasDosCuentasCoinciden() {
        val n = 40; val azar = kotlin.random.Random(3); val capa = IntArray(n * n) { azar.nextInt() }; val foto = IntArray(n * n) { azar.nextInt() }
        fun por(c: Int): Int { val a = c ushr 24
            fun k(s: Int) = (((c shr s) and 255) * a + 127) / 255 shl s
            return (a shl 24) or k(16) or k(8) or k(0) }
        fun sale(de: IntArray, multiplied: Boolean) = de.copyOf().also { d -> InkPass(object : PixelRows { override fun row(y: Int, out: IntArray) { capa.copyInto(out, 0, y * n, y * n + n) } }, multiplied).run(n, n, { y, r -> d.copyInto(r, 0, y * n, y * n + n) }) { y, r -> r.copyInto(d, y * n) } }
        val pc = sale(foto, false); val iphone = sale(IntArray(foto.size) { por(foto[it]) }, true)
        for (i in pc.indices) { assertEquals(pc[i] ushr 24, iphone[i] ushr 24); assertTrue(cerca(por(pc[i]), iphone[i], 2), "$i"); assertTrue(listOf(0, 8, 16).all { ((iphone[i] shr it) and 255) <= (iphone[i] ushr 24) + 1 }) }
    }

    /** Un dibujo que esta versión no tiene: se dice y no se exporta. */
    @Test fun conUnDibujoDesconocidoNoSeExporta() = runBlocking {
        val p = proyecto().con(PhotoEdit(layers = estrella.copy(items = estrella.items.map { it.copy(art = "p-no-existe") }))); val r = PhotoExport.render(p, ExportSize.entries.first(), ExportQuality.HIGH, ink = LayerInk(letras)); assertNull(r.path); assertTrue("no está en esta versión" in r.error!!, r.error)
    }

    // ---- otras fotos encima (E7)

    private fun lisa(w: Int, h: Int, c: Int, tipo: String = "png"): String { val i = java.awt.image.BufferedImage(w, h, if (tipo == "png") java.awt.image.BufferedImage.TYPE_INT_ARGB else java.awt.image.BufferedImage.TYPE_INT_RGB); for (y in 0 until h) for (x in 0 until w) i.setRGB(x, y, c); return File(AppDisk.temp(), "lisa-${System.nanoTime()}.$tipo").also { javax.imageio.ImageIO.write(i, tipo, it) }.path.replace('\\', '/') }
    private fun PhotoProject.conFoto(path: String): PhotoProject { val f = PhotoProjects.bringBack(id, path).getOrThrow(); return con(LayerPlace(DesignSpot(null, null)).put(history.current, f, width, height)!!.first) }
    private fun fotos(p: PhotoProject) = File(PhotoProjects.dir(p.id)).list()!!.filter { it.startsWith(ZonePhoto.PREFIX) }.toSet()

    @Test fun otraFotoSeGuardaSeDuplicaYNoDejaRestos() {
        val p = proyecto().conFoto(lisa(300, 200, 0xFFD02020.toInt())); assertEquals(4, version(p)); val q = PhotoProjects.load(p.id); assertNull(q.problem); assertEquals(p.history, q.project!!.history)
        val i = p.history.current.layers!!.items.single(); assertEquals(setOf(i.file), p.history.photos); assertEquals(300 to 200, i.fileW to i.fileH); assertEquals(1.5f, i.w / i.h, 0.01f)
        PhotoProjects.dropUnused(p.id, p.history); assertEquals(setOf(i.file), fotos(p), "la usa un paso"); PhotoProjects.dropUnused(p.id, p.history.undo()); assertEquals(setOf(i.file), fotos(p), "rehacer la necesita")
        val c = PhotoProjects.duplicate(p, now = 9_000).getOrThrow(); assertEquals(setOf(i.file), fotos(c)); assertNull(PhotoProjects.load(c.id).problem)
        PhotoProjects.dropUnused(p.id, EditHistory()); assertTrue(fotos(p).isEmpty()); assertEquals(setOf(i.file), fotos(c), "la copia tiene la suya"); assertTrue(PhotoProjects.delete(c.id))
    }

    /** Ningún archivo de fuera de su carpeta, ni medidas imposibles; en lo demás, un nombre de archivo suelto se quita. */
    private fun letrasDe(p: PhotoProject) = File(PhotoProjects.dir(p.id)).list().orEmpty().filter { it.startsWith("letra-") }
    private fun PhotoProject.conLetra(l: com.allthis.ios.data.DesignLetter?): PhotoProject { val q = PhotoLayers.of(history.current, width, height); return copy(history = history.push(history.current.copy(layers = q.plus(Designs.text(q, "Hola mundo").copy(own = l))))) }

    @Test fun laLetraPropiaVaConLaFoto() {
        val l = LetraFicticia.enMiEstilo(); val f = l.faces.single().file; val p = proyecto().conLetra(l); assertTrue(letrasDe(p).isEmpty()); PhotoProjects.save(p).getOrThrow()
        assertEquals(listOf(f), letrasDe(p)); assertEquals(4, version(p)); assertNull(com.allthis.ios.data.DesignKit.removeLetter(l)); assertEquals(p.history, PhotoProjects.load(p.id).project!!.history)
        val c = PhotoProjects.duplicate(p, now = 2_000).getOrThrow(); assertEquals(listOf(f), letrasDe(c)); assertTrue(PhotoProjects.delete(p.id)); assertNotNull(com.allthis.ios.data.DesignLetters.bytes(f), "la de la copia"); assertNotNull(com.allthis.ios.ui.DesignFonts.family(l))
        assertTrue(PhotoProjects.delete(c.id)); assertNull(com.allthis.ios.data.DesignLetters.bytes(f)); assertNull(com.allthis.ios.ui.DesignFonts.family(l), "ni en el disco ni en la memoria")
    }

    /** También la de un paso que se puede rehacer y la de una foto que aún no se ha podido guardar. */
    @Test fun ningunPasoSeQuedaSinSuLetra() {
        val l = LetraFicticia.enMiEstilo(); val p = proyecto().conLetra(l); val atras = p.copy(history = p.history.undo()); PhotoProjects.save(atras).getOrThrow(); assertEquals(1, letrasDe(p).size); assertEquals(4, version(p))
        val m = LetraFicticia.enMiEstilo("Dos"); val q = PhotoProjects.create(FotoFicticia.archivo(1200, 900), "Otra", 3_000).getOrThrow().conLetra(m); PhotoProjects.keepUnsaved(q); assertNull(com.allthis.ios.data.DesignKit.removeLetter(m))
        assertTrue(letrasDe(q).isEmpty()); assertNull(PhotoProjects.open(q.id).second); assertEquals(1, letrasDe(q).size, "al quitarla de Mi estilo no se borró")
        // Guardada ya, no la retiene: quitarla otra vez no deja nada en Mi estilo.
        val n = LetraFicticia.enMiEstilo("Tres"); assertNull(com.allthis.ios.data.DesignKit.removeLetter(n)); assertNull(com.allthis.ios.data.DesignLetters.path(n.faces.single().file))
    }

    @Test fun unaRutaDeFueraNoPasaPorLetra() {
        val l = LetraFicticia.enMiEstilo(); val p = proyecto().conLetra(l); PhotoProjects.save(p).getOrThrow(); val malo = texto(p).readText().replace(l.faces.single().file, "../otra.ttf"); texto(p).writeText(malo)
        assertNotNull(PhotoProjects.load(p.id).problem); assertEquals(malo, texto(p).readText(), "no se toca")
    }

    @Test fun elArchivoSaleConSuLetraYSinEllaSeDice() {
        fun tinta(i: java.awt.image.BufferedImage, j: java.awt.image.BufferedImage) = (0 until i.width).sumOf { x -> (0 until i.height).count { y -> !cerca(i.getRGB(x, y), j.getRGB(x, y), 60) } }
        val l = LetraFicticia.enMiEstilo(); val base = proyecto(); val suya = base.conLetra(l); PhotoProjects.save(suya).getOrThrow(); val a = exporta(suya, now = 5); val b = exporta(base.conLetra(null), now = 6); assertTrue(tinta(a, b) > 500, "${tinta(a, b)}")
        assertNull(com.allthis.ios.data.DesignKit.removeLetter(l)); File(PhotoProjects.dir(base.id), l.faces.single().file).delete(); com.allthis.ios.data.DesignLetters.erased()
        val r = runBlocking { PhotoExport.render(suya, ExportSize.entries.first(), ExportQuality.HIGH, now = 7, ink = LayerInk(letras)) }; assertNull(r.error); assertTrue("letra del sistema" in r.note!!); assertTrue(tinta(b, javax.imageio.ImageIO.read(File(r.path!!))) < 50)
        assertTrue(PhotoProjects.save(suya).isSuccess, "sin el archivo se sigue pudiendo guardar")
    }

    @Test fun unaFotoDeFueraNoEntra() {
        val f = Designs.image(base, "fondo-1-1.jpg", 30, 20); assertTrue(PhotoLayers.safe(base.plus(f)))
        for (mala in listOf(f.copy(file = "../fondo-1.jpg"), f.copy(file = "fondo-../x.jpg"), f.copy(file = "original.jpg"), f.copy(file = "img-1.jpg"), f.copy(fileW = 0), f.copy(file = null))) { assertTrue(!PhotoLayers.safe(base.plus(mala)), "$mala"); assertNull(PhotoLayers.clean(base.plus(mala)), "$mala") }
        val s = Designs.shape(base, DesignShape.STAR).copy(file = "fondo-1-1.jpg"); assertTrue(!PhotoLayers.safe(base.plus(s))); assertNull(PhotoLayers.clean(base.plus(s))!!.items.single().file)
    }

    @Test fun elArchivoLlevaLaOtraFotoYRespetaLoTransparente() {
        val vacio = 0x00000000; val p = proyecto().conFoto(lisa(300, 300, 0xFFD02020.toInt())); val sin = exporta(proyecto(), now = 6); val con = exporta(p, now = 7)
        assertTrue(cerca(con.getRGB(600, 450), 0xD02020), Integer.toHexString(con.getRGB(600, 450))); assertTrue(cerca(con.getRGB(60, 60), sin.getRGB(60, 60)))
        val clara = exporta(proyecto().conFoto(lisa(300, 300, vacio)), now = 8); assertTrue(cerca(clara.getRGB(600, 450), sin.getRGB(600, 450)), "lo transparente deja ver la foto")
    }

    /** Si falta una de ellas no sale un archivo con un hueco: se dice y el proyecto sigue igual. */
    @Test fun sinUnaDeSusFotosNoSeExporta() {
        val p = proyecto().conFoto(lisa(300, 300, 0xFFD02020.toInt())); File(PhotoProjects.dir(p.id), fotos(p).single()).delete()
        val r = runBlocking { PhotoExport.render(p, ExportSize.FULL, ExportQuality.HIGH, now = 9, ink = LayerInk(letras)) }; assertNull(r.path); assertTrue("fotos puestas encima" in r.error!!, r.error); assertNull(PhotoProjects.load(p.id).problem, "se puede abrir para quitarla")
    }

    @Test fun conPocaMemoriaSeReduceYSeDice() {
        val p = proyecto().conFoto(lisa(900, 900, 0xFFD02020.toInt())); val r = runBlocking { PhotoExport.render(p, ExportSize.FULL, ExportQuality.HIGH, now = 10, ink = LayerInk(letras, budget = 10_000)) }
        assertNull(r.error); assertTrue("reducido" in r.note!!); assertTrue(cerca(javax.imageio.ImageIO.read(File(r.path!!)).getRGB(600, 450), 0xD02020))
    }

    @Test fun cambiarLaFotoDeUnMarcoYElTope() {
        val p = proyecto(); val f = ZonePhoto("fondo-1-1.jpg", 300, 200); val g = ZonePhoto("fondo-2-2.jpg", 100, 400); val (e, n) = LayerPlace(DesignSpot(null, null)).put(PhotoEdit(), f, p.width, p.height)!!
        val (e2, n2) = LayerPlace(DesignSpot(n, f.file)).put(e, g, p.width, p.height)!!; assertEquals(n, n2); val a = e.layers!!.items.single(); val b = e2.layers!!.items.single(); assertEquals(g.file, b.file); assertEquals(a.w to a.h, b.w to b.h, "el marco no cambia")
        // Si el marco ya no está, entra como capa nueva.
        assertEquals(2, LayerPlace(DesignSpot(n, "otra.jpg")).put(e, g, p.width, p.height)!!.first.layers!!.items.size)
        var l = base; repeat(PhotoLayers.LIMIT - 1) { l = l.plus(Designs.shape(base, DesignShape.RECT)) }; val lleno = LayerPlace(DesignSpot(null, null)).put(PhotoEdit(layers = l), f, 1200, 900)!!; assertNull(LayerPlace(DesignSpot(null, null)).put(lleno.first, g, 1200, 900)); assertTrue(LayerPlace(DesignSpot(lleno.second, f.file)).put(lleno.first, g, 1200, 900) != null)
    }
}
