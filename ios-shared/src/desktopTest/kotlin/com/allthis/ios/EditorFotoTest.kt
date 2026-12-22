package com.allthis.ios

import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.CleanThis
import com.allthis.ios.data.DiskArea
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportSize
import com.allthis.ios.data.PhotoColor
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoFormats
import com.allthis.ios.data.PhotoFilters
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.RenderPlan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotos ficticias para probar el editor: cuatro esquinas de colores distintos, para saber hacia dónde ha ido cada una. */
internal object FotoFicticia {
    fun archivo(w: Int = 400, h: Int = 300, nombre: String = "ficticia"): String {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.color = Color(200, 40, 40); g.fillRect(0, 0, w / 2, h / 2)
        g.color = Color(40, 180, 40); g.fillRect(w / 2, 0, w - w / 2, h / 2)
        g.color = Color(40, 40, 200); g.fillRect(0, h / 2, w / 2, h - h / 2)
        g.color = Color(220, 200, 40); g.fillRect(w / 2, h / 2, w - w / 2, h - h / 2)
        g.dispose()
        val f = File(AppDisk.temp(), "$nombre-${System.nanoTime()}.jpg")
        ImageIO.write(img, "jpg", f)
        return f.path.replace('\\', '/')
    }
}

/**
 * Editor de fotos, bloque 1: cuentas, color, historial, proyectos y exportación con el motor del ordenador. El del iPhone (Core Image)
 * recibe el mismo [RenderPlan], pero su resultado solo se puede comprobar en un simulador o un iPhone.
 */
class EditorFotoTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-editor").toFile().path)
        PhotoEngine.failWith = null; AppDisk.fakeSpace = null
    }
    @After fun despues() { PhotoEngine.failWith = null; AppDisk.fakeSpace = null }

    private fun near(a: Double, b: Double, eps: Double = 0.01) = assertTrue(abs(a - b) < eps, "$a no es $b")
    private fun RenderPlan.goes(x: Double, y: Double, tx: Double, ty: Double) { val (a, b) = map(x, y); near(a, tx); near(b, ty) }

    // ── Cuentas ──

    @Test fun sinCambiosLaFotoSaleIgual() {
        val p = PhotoGeometry.plan(400, 300, PhotoEdit())
        assertEquals(400 to 300, p.width to p.height)
        p.goes(0.0, 0.0, 0.0, 0.0); p.goes(400.0, 300.0, 400.0, 300.0)
        assertTrue(p.color.contentEquals(PhotoColor.identity), "sin color no se toca ningún píxel")
        assertTrue(PhotoEdit().isOriginal)
    }

    @Test fun girarCambiaLasMedidasYLlevaCadaEsquinaASuSitio() {
        val right = PhotoGeometry.plan(400, 300, PhotoEdit().turned(true))
        assertEquals(300 to 400, right.width to right.height)
        right.goes(0.0, 0.0, 300.0, 0.0)   // la de arriba a la izquierda pasa arriba a la derecha
        right.goes(0.0, 300.0, 0.0, 0.0)
        val left = PhotoGeometry.plan(400, 300, PhotoEdit().turned(false))
        left.goes(0.0, 0.0, 0.0, 400.0)    // …y girando a la izquierda, abajo a la izquierda
        var e = PhotoEdit(cx = 0.2f, cy = 0.9f, zoom = 2f)
        repeat(4) { e = e.turned(true) }
        assertEquals(0, e.turns); near(e.cx.toDouble(), 0.2); near(e.cy.toDouble(), 0.9)
    }

    /** Girar o hacer espejo mueve lo que se ve, no otro trozo de la foto: se compara punto a punto con lo que había. */
    @Test fun girarYEspejoConservanElTrozoElegido() {
        val base = PhotoEdit(turns = 1, straighten = 7f, zoom = 2f, cx = 0.2f, cy = 0.7f)
        val before = PhotoGeometry.plan(400, 300, base)
        val mirror = PhotoGeometry.plan(400, 300, base.mirrored())
        val turned = PhotoGeometry.plan(400, 300, base.turned(true))
        listOf(100.0 to 120.0, 210.0 to 60.0, 333.0 to 280.0).forEach { (x, y) ->
            val (a, b) = before.map(x, y)
            mirror.goes(x, y, before.width - a, b)
            turned.goes(x, y, before.height - b, a)
        }
        val twice = base.mirrored().mirrored()
        assertEquals(base, twice.copy(cx = base.cx)); near(twice.cx.toDouble(), 0.2)
    }

    @Test fun enderezarNoDejaEsquinasVacias() {
        listOf(400 to 300, 300 to 400, 1000 to 200).forEach { (w, h) ->
            listOf(-45f, -12f, 3f, 30f, 45f).forEach { deg ->
                val p = PhotoGeometry.plan(w, h, PhotoEdit(straighten = deg))
                // Se deshace la matriz: cada esquina del resultado tiene que caer dentro de la foto.
                val det = p.a * p.d - p.b * p.c
                listOf(0.0 to 0.0, p.width.toDouble() to 0.0, 0.0 to p.height.toDouble(), p.width.toDouble() to p.height.toDouble()).forEach { (ox, oy) ->
                    val x = (p.d * (ox - p.tx) - p.c * (oy - p.ty)) / det
                    val y = (-p.b * (ox - p.tx) + p.a * (oy - p.ty)) / det
                    assertTrue(x > -0.5 && x < w + 0.5 && y > -0.5 && y < h + 0.5, "$w×$h a $deg°: esquina en $x, $y")
                }
            }
        }
    }

    @Test fun recorteConProporcionZoomYSitio() {
        val sq = PhotoGeometry.plan(400, 300, PhotoEdit(aspect = "1:1"))
        assertEquals(300 to 300, sq.width to sq.height)
        sq.goes(50.0, 0.0, 0.0, 0.0) // centrado: sobran 50 a cada lado
        val left = PhotoGeometry.plan(400, 300, PhotoEdit(aspect = "1:1", cx = 0f))
        left.goes(0.0, 0.0, 0.0, 0.0)
        assertEquals(200 to 150, PhotoGeometry.plan(400, 300, PhotoEdit(zoom = 2f)).let { it.width to it.height })
        // Arrastrar: lo que está bajo el dedo lo sigue, y se para en el borde.
        val e = PhotoEdit(zoom = 2f)
        val a = PhotoGeometry.plan(400, 300, e).map(200.0, 150.0); val b = PhotoGeometry.plan(400, 300, PhotoGeometry.moved(400, 300, e, 0.25f, 0f)).map(200.0, 150.0)
        near(b.first - a.first, 50.0); near(b.second, a.second)
        assertEquals(0f, PhotoGeometry.moved(400, 300, e, 9f, 0f).cx)
        assertEquals(PhotoEdit(), PhotoGeometry.moved(400, 300, PhotoEdit(), 0.5f, 0.5f), "sin sitio que mover, nada cambia")
    }

    @Test fun reducirNuncaAgrandaYSiempreHayUnPixel() {
        assertEquals(200 to 150, PhotoGeometry.plan(400, 300, PhotoEdit(), 200).let { it.width to it.height })
        assertEquals(400 to 300, PhotoGeometry.plan(400, 300, PhotoEdit(), 5000).let { it.width to it.height })
        assertEquals(100 to 1, PhotoGeometry.plan(9000, 10, PhotoEdit(), 100).let { it.width to it.height })
    }

    /** Core Image cuenta desde abajo: el mismo punto, contado así en la foto y en el resultado, tiene que coincidir. */
    @Test fun laMatrizParaCoreImageLlevaAlMismoSitio() {
        val h = 300
        val p = PhotoGeometry.plan(400, h, PhotoEdit(turns = 1, straighten = 9f, flip = true, aspect = "4:5", zoom = 1.7f, cx = 0.3f, cy = 0.8f), 500)
        val q = p.bottomLeft(h)
        listOf(0.0 to 0.0, 400.0 to 0.0, 120.0 to 250.0).forEach { (x, y) ->
            val (ox, oy) = p.map(x, y)
            q.goes(x, h - y, ox, p.height - oy)
        }
    }

    @Test fun valoresImposiblesSeRecortan() {
        val e = PhotoEdit(turns = -1, straighten = 900f, aspect = "0:0", zoom = Float.NaN, cx = -3f, exposure = Float.NaN, contrast = 8f, filter = "no-existe", amount = 7f).clamped()
        assertEquals(PhotoEdit(turns = 3, straighten = 45f, cx = 0f, contrast = 1f), e)
        assertNull(PhotoGeometry.ratio("hola")); assertNull(PhotoGeometry.ratio("1:2:3")); assertNull(PhotoGeometry.ratio("-1:2"))
    }

    // ── Color ──

    private fun color(e: PhotoEdit, r: Float, g: Float, b: Float) = PhotoColor.apply(PhotoColor.matrix(e), r, g, b)

    @Test fun cadaAjusteDeColorHaceLoQueDice() {
        val (r, g, b) = color(PhotoEdit(saturation = -1f), 0.8f, 0.2f, 0.4f)
        assertTrue(abs(r - g) < 0.002f && abs(g - b) < 0.002f, "sin saturación es gris: $r $g $b")
        assertEquals(0.4f, color(PhotoEdit(exposure = 1f), 0.2f, 0.2f, 0.2f).first, 0.002f)
        assertEquals(1f, color(PhotoEdit(exposure = 2f), 0.9f, 0f, 0f).first)
        val dark = color(PhotoEdit(contrast = 0.5f), 0.2f, 0.5f, 0.8f)
        assertTrue(dark.first < 0.2f && abs(dark.second - 0.5f) < 0.002f && dark.third > 0.8f, "el contraste separa y deja el medio: $dark")
        val warm = color(PhotoEdit(warmth = 1f), 0.5f, 0.5f, 0.5f)
        assertTrue(warm.first > 0.5f && warm.third < 0.5f)
    }

    @Test fun filtrosPropiosConIntensidad() {
        assertEquals(PhotoFilters.all.size, PhotoFilters.all.map { it.id }.toSet().size)
        PhotoFilters.all.forEach { f ->
            assertEquals(20, f.matrix.size, f.id)
            assertTrue(PhotoColor.matrix(PhotoEdit(filter = f.id, amount = 0f)).contentEquals(PhotoColor.identity), "${f.id} al 0 % no cambia nada")
            // Ningún filtro toca la transparencia ni revienta el blanco o el negro hasta perder la foto.
            assertEquals(listOf(0f, 0f, 0f, 1f, 0f), f.matrix.drop(15), f.id)
            val black = color(PhotoEdit(filter = f.id), 0f, 0f, 0f).first; val white = color(PhotoEdit(filter = f.id), 1f, 1f, 1f).first
            assertTrue(white - black > 0.6f, "${f.id}: de $black a $white")
        }
        val full = color(PhotoEdit(filter = "byn"), 0.8f, 0.2f, 0.2f).first; val half = color(PhotoEdit(filter = "byn", amount = 0.5f), 0.8f, 0.2f, 0.2f).first
        assertEquals((0.8f + full) / 2, half, 0.002f)
    }

    // ── Historial ──

    @Test fun deshacerRehacerYRamaNueva() {
        var h = EditHistory()
        assertFalse(h.canUndo); assertEquals(h, h.undo())
        h = h.push(PhotoEdit(exposure = 1f)).push(PhotoEdit(exposure = 2f))
        assertEquals(h, h.push(PhotoEdit(exposure = 2f)), "lo mismo dos veces no es un paso")
        h = h.undo()
        assertEquals(1f, h.current.exposure); assertTrue(h.canRedo)
        assertEquals(2f, h.redo().current.exposure)
        h = h.push(PhotoEdit(flip = true))
        assertFalse(h.canRedo, "un cambio nuevo borra lo que se podía rehacer")
        assertEquals(3, h.states.size)
        repeat(300) { i -> h = h.push(PhotoEdit(cx = i / 300f)) }
        assertEquals(EditHistory.MAX, h.states.size); assertFalse(h.canRedo)
        assertEquals(PhotoEdit(), EditHistory(emptyList(), 7).sane().current)
        assertEquals(1, EditHistory(listOf(PhotoEdit(), PhotoEdit(flip = true)), 9).sane().at)
    }

    // ── Proyectos ──

    private fun nuevo(): PhotoProject = PhotoProjects.create(FotoFicticia.archivo(), "Playa ficticia", 1000).getOrThrow()

    @Test fun crearGuardarYReabrirConservaElHistorial() {
        val p = nuevo()
        assertEquals(400 to 300, p.width to p.height)
        val edited = p.copy(history = p.history.push(PhotoEdit(exposure = 1f)).push(PhotoEdit(turns = 1)).undo(), updatedAt = 2000)
        assertTrue(PhotoProjects.save(edited).isSuccess)
        val back = PhotoProjects.load(p.id)
        assertNull(back.problem); assertEquals(edited, back.project)
        assertTrue(back.project!!.history.canRedo, "lo que se podía rehacer sigue ahí tras cerrar")
        assertTrue(PhotoProjects.intact(edited), "la copia de trabajo no ha cambiado")
        val other = PhotoProjects.create(FotoFicticia.archivo(), "", 3000).getOrThrow()
        assertEquals(listOf(other.id, p.id), PhotoProjects.list().map { it.id }, "el último tocado, primero")
        assertEquals("Foto", other.name)
    }

    @Test fun unProyectoDanadoSeEnsenaYNoSeToca() {
        val p = nuevo()
        val f = File(PhotoProjects.dir(p.id), PhotoProjects.FILE)
        f.writeText("{ esto no es")
        val e = PhotoProjects.list().single()
        assertNull(e.project); assertTrue("dañado" in e.problem!!)
        assertEquals("{ esto no es", f.readText())
        assertTrue(File(PhotoProjects.original(p)).exists())
        f.delete()
        assertNotNull(PhotoProjects.load(p.id).problem, "sin archivo no es un proyecto vacío")
        assertNotNull(PhotoProjects.load("../../algo").problem); assertFalse(PhotoProjects.delete("../algo"))
        assertNotNull(PhotoProjects.load("no-existe").problem)
    }

    @Test fun siFaltaLaFotoSeDiceYLoDemasSigue() {
        val p = nuevo()
        File(PhotoProjects.original(p)).delete()
        val e = PhotoProjects.load(p.id)
        assertEquals(p.id, e.project?.id); assertTrue("Falta" in e.problem!!)
    }

    @Test fun loQueNoEsUnaFotoNoCreaNada() {
        val f = File(AppDisk.temp(), "texto.jpg").apply { writeText("no soy una foto") }
        assertTrue(PhotoProjects.create(f.path.replace('\\', '/'), "x").isFailure)
        assertTrue(PhotoProjects.list().isEmpty())
    }

    @Test fun borrarQuitaSoloEseProyecto() {
        val a = nuevo(); val b = PhotoProjects.create(FotoFicticia.archivo(), "Otra", 2000).getOrThrow()
        assertNotNull(PhotoProjects.thumbBytes(a))
        assertTrue(PhotoProjects.delete(a.id))
        assertFalse(File(PhotoProjects.dir(a.id)).exists())
        assertEquals(listOf(b.id), PhotoProjects.list().map { it.id })
    }

    /** Una miniatura hecha tarde, de una edición anterior, no pasa por la última; y un proyecto borrado no vuelve a aparecer. */
    @Test fun laMiniaturaEsSiempreLaDeSuEdicion() {
        val p = nuevo()
        val nueva = p.copy(history = p.history.push(PhotoEdit(turns = 1)), updatedAt = 2000).also { PhotoProjects.save(it).getOrThrow() }
        fun medidas(b: ByteArray?) = ImageIO.read(b!!.inputStream()).let { it.width > it.height }
        PhotoProjects.renderThumb(p) // termina después del cambio
        assertFalse(medidas(PhotoProjects.thumbBytes(nueva)), "tiene que salir girada")
        assertEquals(1, AppDisk.list(PhotoProjects.dir(p.id)).count { PhotoProjects.THUMB in it.path.substringAfterLast('/') }, "no se acumulan")
        // Si no se puede dibujar, no se enseña la de otra edición.
        PhotoEngine.failWith = "fallo"; assertNull(PhotoProjects.thumbBytes(nueva.copy(updatedAt = 3000))); PhotoEngine.failWith = null
        assertTrue(PhotoProjects.delete(p.id))
        assertNotNull(PhotoProjects.renderThumb(nueva)); assertNull(PhotoProjects.thumbBytes(nueva))
        assertFalse(File(PhotoProjects.dir(p.id)).exists()); assertTrue(PhotoProjects.list().isEmpty())
    }

    @Test fun loQueNoSePudoGuardarVuelveAlAbrir() {
        val p = nuevo(); val editado = p.copy(history = p.history.push(PhotoEdit(flip = true)), updatedAt = 2000)
        PhotoProjects.keepUnsaved(editado)
        PhotoProjects.addExport(p.id, com.allthis.ios.data.PhotoExportRecord(1, "Fotos", 1, 1, 1))
        val (e, err) = PhotoProjects.open(p.id)
        assertNull(err); assertTrue(e.project!!.history.current.flip); assertEquals(1, e.project!!.exports.size)
        assertEquals(e.project, PhotoProjects.load(p.id).project, "y queda guardado")
        PhotoProjects.addExport("no-existe", com.allthis.ios.data.PhotoExportRecord(1, "Fotos", 1, 1, 1))
        assertFalse(File(PhotoProjects.dir("no-existe")).exists())
    }

    @Test fun siCambiaLaCopiaDeLaFotoNoSeExporta() {
        val p = nuevo()
        File(FotoFicticia.archivo(200, 200, "otra")).copyTo(File(PhotoProjects.original(p)), overwrite = true)
        assertTrue("ha cambiado" in export(p).error!!); assertTrue(tmpExports().isEmpty())
    }

    /** iOS no avisa de cuándo se termina de usar lo compartido: lo quita la limpieza de temporales al abrir la app. */
    @Test fun loExportadoLoQuitaLaLimpiezaDeTemporales() {
        val r = export(nuevo())
        assertTrue(File(r.path!!).exists())
        assertEquals(1, com.allthis.ios.data.SharedTemp.sweep()); assertTrue(tmpExports().isEmpty())
    }

    /** CleanThis ve los archivos de Documentos: los del editor no se pueden elegir allí (dejarían un proyecto sin foto). */
    @Test fun laLimpiezaNoPuedeLlevarseUnProyecto() {
        val p = nuevo()
        assertNotNull(CleanThis.protectedReason(DiskArea.DOCS, "editor/${p.id}/original.jpg"))
        assertTrue(CleanThis.scan().filter { "/editor/" in it.path }.let { l -> l.isNotEmpty() && l.none { it.selectable } })
    }

    // ── Fidelidad ──

    /** Un PNG con la mitad transparente y otra de color, y un patrón grande para comparar vista previa y exportación. */
    private fun png(): String = File(AppDisk.temp(), "t-${System.nanoTime()}.png").also { f ->
        val i = java.awt.image.BufferedImage(200, 100, java.awt.image.BufferedImage.TYPE_INT_ARGB); val g = i.createGraphics()
        g.color = Color(200, 30, 30); g.fillRect(0, 0, 100, 100); g.dispose(); ImageIO.write(i, "png", f)
    }.path.replace('\\', '/')
    private fun patron(w: Int, h: Int): String = File(AppDisk.temp(), "p-${System.nanoTime()}.png").also { f ->
        val i = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until h) for (x in 0 until w) i.setRGB(x, y, Color(x * 255 / w, y * 255 / h, if ((x / 300 + y / 300) % 2 == 0) 60 else 190).rgb)
        ImageIO.write(i, "png", f)
    }.path.replace('\\', '/')

    @Test fun elOriginalSeGuardaByteABYteConSuFormato() {
        val f = png(); val antes = File(f).readBytes()
        val p = PhotoProjects.create(f, "Con transparencia", 1000).getOrThrow()
        assertEquals("original.png", p.file)
        val e = p.copy(history = p.history.push(PhotoEdit(turns = 1, exposure = 1f)), updatedAt = 2000).also { PhotoProjects.save(it).getOrThrow() }
        assertNull(export(e).error); assertNotNull(PhotoProjects.thumbBytes(e))
        assertTrue(antes.contentEquals(File(PhotoProjects.original(p)).readBytes()), "editar y exportar no cambia ni un byte")
        assertEquals("original.png", PhotoProjects.load(p.id).project!!.file)
        assertTrue(PhotoProjects.delete(p.id)); assertFalse(File(PhotoProjects.dir(p.id)).exists())
    }

    @Test fun losProyectosDeAntesSeAbrenYUnNombreRaroNo() {
        val p = nuevo(); val f = File(PhotoProjects.dir(p.id), PhotoProjects.FILE); val texto = f.readText()
        val viejo = texto.replace(Regex(",\"file\":\"[^\"]*\""), ""); assertFalse(viejo == texto); f.writeText(viejo)
        assertEquals(p, PhotoProjects.load(p.id).project); assertNull(PhotoProjects.load(p.id).problem)
        f.writeText(texto.replace("original.jpg", "../../otro.jpg"))
        assertTrue("dañado" in PhotoProjects.load(p.id).problem!!)
    }

    @Test fun seEligeElFormatoOriginalYNoSePrometeRaw() {
        assertEquals("public.heic" to "heic", PhotoFormats.choose(listOf("com.apple.live-photo-bundle", "public.heic", "public.jpeg")))
        assertEquals("public.jpeg" to "jpg", PhotoFormats.choose(listOf("com.adobe.raw-image", "public.jpeg")))
        assertNull(PhotoFormats.choose(listOf("com.adobe.raw-image"))); assertNull(PhotoFormats.choose(listOf("com.compuserve.gif")))
    }

    @Test fun loTransparenteSaleEnBlanco() {
        val p = PhotoProjects.create(png(), "Con transparencia", 1000).getOrThrow()
        listOf(ImageIO.read(File(export(p).path!!)), ImageIO.read(PhotoProjects.thumbBytes(p)!!.inputStream())).forEach { i ->
            val c = Color(i.getRGB(i.width * 3 / 4, i.height / 2)); assertTrue(minOf(c.red, c.green, c.blue) > 245, "$c")
            val r = Color(i.getRGB(i.width / 4, i.height / 2)); assertTrue(r.red > 180 && r.green < 60, "$r")
        }
    }

    /** La vista previa sale de la copia reducida; la exportación, del original. Tienen que enseñar lo mismo. */
    @Test fun laVistaPreviaYLaExportacionSonIguales() {
        val p = PhotoProjects.create(patron(3600, 2400), "Patrón", 1000).getOrThrow()
        val out = AppDisk.caches() + "/vista.jpg"
        listOf(PhotoEdit(), PhotoEdit(turns = 1, exposure = 0.4f, contrast = 0.3f), PhotoEdit(flip = true, straighten = 7f, aspect = "4:5", filter = "calido", amount = 0.8f),
            PhotoEdit(aspect = "1:1", zoom = 4f, cx = 0.2f, cy = 0.9f, saturation = -0.5f)).forEach { e ->
            assertNull(PhotoProjects.renderSmall(p, e, 1200, 0.95f, out))
            val a = ImageIO.read(File(out)); val x = export(p.copy(history = p.history.push(e)))
            assertNull(x.error); val b = ImageIO.read(File(x.path!!))
            val real = PhotoGeometry.plan(p.width, p.height, e, 1200)
            assertTrue(kotlin.math.abs(a.width - real.width) <= 1 && kotlin.math.abs(a.height - real.height) <= 1, "$e: la vista previa pierde detalle, ${a.width}×${a.height} y no ${real.width}×${real.height}")
            var peor = 0; var suma = 0L; var n = 0
            for (iy in 1..39) for (ix in 1..39) {
                val c = Color(a.getRGB(a.width * ix / 40, a.height * iy / 40)); val d = Color(b.getRGB(b.width * ix / 40, b.height * iy / 40))
                val m = maxOf(kotlin.math.abs(c.red - d.red), kotlin.math.abs(c.green - d.green), kotlin.math.abs(c.blue - d.blue)); suma += m; n++; if (m > 24) peor++
            }
            // Dos JPEG y dos reducciones distintas: 3 niveles de media de 255, y casi ningún punto suelto (justo en el borde de un cuadro).
            assertTrue(suma.toDouble() / n < 3.0, "$e: media ${suma.toDouble() / n}"); assertTrue(peor < n / 50, "$e: $peor de $n")
            PhotoExport.discard(x.path!!)
        }
        assertTrue(File(PhotoProjects.proxy(p.id)).exists())
        // Con la copia hecha, la vista previa ya no necesita volver a leer el original entero.
        File(PhotoProjects.original(p)).renameTo(File(AppDisk.temp(), "aparte.png"))
        assertNull(PhotoProjects.renderSmall(p, PhotoEdit(contrast = 0.2f), 1200, 0.9f, out))
        assertTrue(PhotoProjects.delete(p.id)); assertFalse(File(PhotoProjects.proxy(p.id)).exists())
    }

    @Test fun quitarUnTemporalNuncaSeLlevaLaCarpetaDeTodos() {
        // Una carpeta vacía salvo por el archivo: si se intentara borrar, en el ordenador también desaparecería.
        val comun = File(AppDisk.temp(), "comun").apply { mkdirs() }; val suelto = File(comun, "suelto.jpg").apply { writeText("x") }
        PhotoExport.discard(suelto.path.replace('\\', '/')); assertFalse(suelto.exists()); assertTrue(comun.exists())
        val propia = File(AppDisk.temp(), "compartir-editor-1/foto.heic").apply { parentFile.mkdirs(); writeText("x") }
        PhotoExport.discard(propia.path.replace('\\', '/')); assertFalse(propia.parentFile.exists())
    }

    // ── Exportar ──

    private fun export(p: PhotoProject, size: ExportSize = ExportSize.FULL, cancelled: () -> Boolean = { false }) =
        runBlocking { PhotoExport.render(p, size, ExportQuality.HIGH, cancelled, 5000) }
    private fun tmpExports() = AppDisk.list(AppDisk.temp()).filter { "AllThis-" in it.path }

    @Test fun exportarDaUnArchivoNuevoConLoEditadoYNoTocaElOriginal() {
        val p = nuevo().let { it.copy(history = it.history.push(PhotoEdit().turned(true))) }
        val r = export(p)
        assertNull(r.error); assertEquals(300 to 400, r.width to r.height)
        val img = ImageIO.read(File(r.path!!))
        assertEquals(300 to 400, img.width to img.height)
        assertEquals(File(r.path!!).length(), r.bytes)
        // Girada a la derecha: lo azul (abajo a la izquierda) queda arriba a la izquierda y lo rojo, arriba a la derecha.
        val tl = Color(img.getRGB(40, 40)); val tr = Color(img.getRGB(260, 40))
        assertTrue(tl.blue > 150 && tl.red < 90, "$tl"); assertTrue(tr.red > 150 && tr.blue < 90, "$tr")
        assertTrue(PhotoProjects.intact(p)); assertFalse(r.path == PhotoProjects.original(p))
    }

    @Test fun losBordesNoSalenOscurosAlEnderezar() {
        val p = nuevo().let { it.copy(history = it.history.push(PhotoEdit(straighten = 11f))) }
        val img = ImageIO.read(File(export(p).path!!))
        listOf(0 to 0, img.width - 1 to 0, 0 to img.height - 1, img.width - 1 to img.height - 1).forEach { (x, y) ->
            val c = Color(img.getRGB(x, y)); assertTrue(maxOf(c.red, c.green, c.blue) > 110, "esquina $x,$y casi negra: $c")
        }
    }

    @Test fun cancelarNoDejaRastroNiPierdeElProyecto() {
        val p = nuevo()
        assertEquals(PhotoExport.CANCELLED, export(p, cancelled = { true }).error)
        // Cancelar cuando ya se ha dibujado: el archivo a medias se borra.
        var asked = 0
        val r = export(p, cancelled = { asked++ > 0 })
        assertEquals(PhotoExport.CANCELLED, r.error); assertNull(r.path)
        assertTrue(tmpExports().isEmpty()); assertEquals(p, PhotoProjects.load(p.id).project)
    }

    @Test fun siFallaOSinSitioSePuedeReintentar() {
        val p = nuevo()
        PhotoEngine.failWith = "No se pudo escribir la imagen."
        assertTrue("reintentarlo" in export(p).error!!)
        PhotoEngine.failWith = null
        AppDisk.fakeSpace = DiskSpace(1000, 10, null)
        assertTrue("espacio" in export(p).error!!)
        AppDisk.fakeSpace = null
        assertTrue(tmpExports().isEmpty()); assertTrue(PhotoProjects.intact(p))
        assertNull(export(p, ExportSize.SMALL).error)
    }
}
