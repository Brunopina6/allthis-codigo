package com.allthis.ios

import com.allthis.ios.data.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AllEdit, E2 (parte sin pantalla): poner nombre y duplicar proyectos de foto y de vídeo. */
class AllEditCopiarTest {
    private lateinit var raiz: File
    @Before fun antes() { raiz = kotlin.io.path.createTempDirectory("allthis-copiar").toFile(); System.setProperty("allthis.ios.dir", raiz.path); VideoEngine.fake = VideoFicticio() }
    @After fun luego() { VideoEngine.fake = null }

    private fun huella(d: String) = File(d).walkTopDown().filter { it.isFile }.associate { it.name to Digests.fileSha256(it.path.replace('\\', '/')) }
    private fun nombres(d: String) = File(d).list().orEmpty().toSet()
    private fun aMedias() = File(AppDisk.caches(), "proyecto-a-medias").walkTopDown().count { it.isFile }

    /** Con otra foto de fondo, un paso deshecho y una exportación apuntada. */
    private fun foto(): PhotoProject { val p = PhotoProjects.create(FotoFicticia.archivo(), "Lago", 1_000).getOrThrow(); val z = PhotoProjects.bringBack(p.id, FotoFicticia.archivo(200, 100)).getOrThrow()
        val e = PhotoEdit(contrast = 0.4f, zones = listOf(PhotoZone(ZoneKind.OVAL, photo = z))); val q = p.copy(history = p.history.push(e).push(e.copy(contrast = 0.9f)).undo(), updatedAt = 2_000).exported(PhotoExportRecord(1, "Fotos", 1, 1, 1))
        PhotoProjects.save(q).getOrThrow(); return PhotoProjects.load(p.id).project!! }

    private fun video(): VideoProject { val p = VideoProjects.create(listOf(VideoFicticio.archivo(9.0), VideoFicticio.archivo(4.0)), "Viaje", 1_000).first.getOrThrow()
        File(VideoProjects.dir(p.id), "audio-1.mp3").writeText("audio;${60 * VideoTime.SECOND}"); val q = VideoProjects.score(p, VideoAudio("audio-1.mp3", 60 * VideoTime.SECOND, "Mi canción"), now = 2_000)!!; VideoProjects.save(q).getOrThrow(); return VideoProjects.load(p.id).project!! }

    @Test fun laFotoSeDuplicaEnteraYAparte() {
        val p = foto(); val antes = huella(PhotoProjects.dir(p.id)); val c = PhotoProjects.duplicate(p, 5_000).getOrThrow()
        assertEquals(antes, huella(PhotoProjects.dir(p.id)), "el original no cambia"); assertNotEquals(p.id, c.id); assertEquals("Lago (copia)", c.name); assertEquals(5_000, c.createdAt)
        val l = PhotoProjects.load(c.id); assertNull(l.problem); assertEquals(p.history.current, l.project!!.history.current); assertFalse(l.project!!.history.canUndo); assertFalse(l.project!!.history.canRedo); assertTrue(l.project!!.exports.isEmpty())
        val z = p.history.current.zones[0].photo!!.file; val hay = huella(PhotoProjects.dir(c.id)); assertEquals(p.hash, hay[p.file]); assertEquals(antes[z], hay[z]); assertTrue(File(PhotoProjects.thumb(c)).exists())
        // Borrar o cambiar uno no afecta al otro.
        assertTrue(PhotoProjects.delete(p.id)); assertNull(PhotoProjects.load(c.id).problem); assertEquals(listOf(c.id), PhotoProjects.list().map { it.id }); assertEquals(0, aMedias())
    }

    @Test fun elVideoSeDuplicaSoloConLoQueUsa() {
        var p = video(); val segundo = p.sources[1].file
        p = p.copy(history = p.history.push(p.edit.remove(1))); VideoProjects.save(p).getOrThrow(); val antes = huella(VideoProjects.dir(p.id))
        val c = VideoProjects.duplicate(p, 5_000).getOrThrow(); assertEquals(antes, huella(VideoProjects.dir(p.id)), "el original no cambia")
        assertEquals("Viaje (copia)", c.name); assertEquals(setOf(p.sources[0].file, "audio-1.mp3", VideoProjects.FILE), nombres(VideoProjects.dir(c.id))); assertTrue(segundo !in c.sources.map { it.file })
        val l = VideoProjects.load(c.id); assertNull(l.problem); assertFalse(l.cut); assertEquals(p.edit, l.project!!.edit); assertFalse(l.project!!.history.canUndo); assertEquals(2, l.project!!.version, "con música, una versión anterior no debe abrirlo")
        assertTrue(VideoProjects.delete(p.id)); assertNull(VideoProjects.load(c.id).problem); assertEquals(0, aMedias())
    }

    @Test fun sinSitioOSinUnArchivoNoQuedaNada() {
        val f = foto(); val v = video(); val poco = DiskSpace(1_000_000_000, 10_000_000, null)
        for (r in listOf(PhotoProjects.duplicate(f, space = poco), VideoProjects.duplicate(v, space = poco))) assertTrue("No hay espacio" in r.exceptionOrNull()!!.message!!)
        // Lo que iOS puede liberar cuenta como libre; si no se sabe, se intenta.
        assertNotNull(PhotoProjects.duplicate(f, space = DiskSpace(1_000_000_000, 0, 900_000_000)).getOrNull()?.also { PhotoProjects.delete(it.id) }); assertNotNull(VideoProjects.duplicate(v, space = null).getOrNull()?.also { VideoProjects.delete(it.id) })
        File(PhotoProjects.dir(f.id), f.history.current.zones[0].photo!!.file).delete(); File(VideoProjects.dir(v.id), "audio-1.mp3").delete()
        for (r in listOf(PhotoProjects.duplicate(f), VideoProjects.duplicate(v))) assertTrue("Falta uno" in r.exceptionOrNull()!!.message!!)
        assertEquals(setOf(f.id), nombres(PhotoProjects.root())); assertEquals(setOf(v.id), nombres(VideoProjects.root())); assertEquals(0, aMedias())
    }

    /** Lo que dejó una copia cortada a mitad no estorba a la siguiente ni aparece en la lista. */
    @Test fun trasUnaCopiaCortada() {
        val f = foto(); File(AppDisk.caches(), "proyecto-a-medias").mkdirs(); File(AppDisk.caches(), "proyecto-a-medias/${f.file}").writeText("a medias")
        assertEquals(1, PhotoProjects.list().size); val c = PhotoProjects.duplicate(f).getOrThrow(); assertEquals(f.hash, PhotoProjects.hashOf(PhotoProjects.original(c))); assertEquals(0, aMedias())
    }

    @Test fun elNombreCambiaSinMoverElProyecto() {
        val f = foto(); val v = video()
        assertNull(PhotoProjects.rename(f.id, "  Fiordo  ")); assertNull(VideoProjects.rename(v.id, "Verano")); val a = PhotoProjects.load(f.id).project!!; val b = VideoProjects.load(v.id).project!!
        assertEquals(f.copy(name = "Fiordo", version = a.version), a); assertEquals(v.copy(name = "Verano", version = b.version), b)
        assertNull(PhotoProjects.rename(f.id, " ")); assertEquals("Foto", PhotoProjects.load(f.id).project!!.name); assertNull(VideoProjects.rename(v.id, "x".repeat(59) + "😀")); assertEquals("x".repeat(59), VideoProjects.load(v.id).project!!.name)
        assertEquals("x".repeat(52) + " (copia)", VideoProjects.duplicate(VideoProjects.load(v.id).project!!).getOrThrow().name)
    }

    @Test fun loQueQuedoSinGuardarNoSePierdeYUnoDanadoNoSeToca() {
        val f = foto(); val nuevo = f.copy(history = f.history.push(PhotoEdit(contrast = -0.5f))); PhotoProjects.keepUnsaved(nuevo); assertNull(PhotoProjects.rename(f.id, "Otro"))
        PhotoProjects.load(f.id).project!!.let { assertEquals("Otro", it.name); assertEquals(-0.5f, it.history.current.contrast) }
        val v = video(); val j = File(VideoProjects.dir(v.id), VideoProjects.FILE); val fj = File(PhotoProjects.dir(f.id), PhotoProjects.FILE)
        for (x in listOf(j, fj)) x.writeText("{ roto"); assertNotNull(VideoProjects.rename(v.id, "No")); assertNotNull(PhotoProjects.rename(f.id, "No")); for (x in listOf(j, fj)) assertEquals("{ roto", x.readText())
    }
}
