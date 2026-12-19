package com.allthis.ios

import com.allthis.ios.data.AppData
import com.allthis.ios.data.DailyCopies
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.Note
import com.allthis.ios.data.RescueKind
import com.allthis.ios.data.RescueSource
import com.allthis.ios.data.Store
import com.allthis.ios.data.dailyCopiesPaused
import com.allthis.ios.data.dropPhoto
import com.allthis.ios.data.recoverFrom
import com.allthis.ios.data.removeParkingPhoto
import com.allthis.ios.data.setAvatar
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Restaurar, importar y recuperar no pueden decir «Importado» si no se ha escrito en el archivo (sin espacio o datos sin abrir). */
class RestaurarSinGuardarTest {
    @Before fun carpeta() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-restaurar").toFile().path); bien() }
    @After fun bien() { LocalFiles.failReads = false; LocalFiles.failWrites = false; LocalFiles.failIf = null }

    private val copia = Json.encodeToString(AppData.serializer(), AppData(notes = listOf(Note("n9", "Nota de prueba", "", createdAt = 1, updatedAt = 1))))
    private val ics = "BEGIN:VCALENDAR\nBEGIN:VEVENT\nUID:u1\nDTSTART:20991201T100000\nSUMMARY:Cita de prueba\nEND:VEVENT\nEND:VCALENDAR"

    @Test fun sinEspacioSeDiceYNoSePierdeAlReintentar() {
        val s = Store()
        s.saveNote(null, "Mía", "")
        LocalFiles.failWrites = true
        for (m in listOf(s.restoreIPhone(copia), s.importIcs(ics))) assertTrue("no se ha podido guardar" in m, m)
        LocalFiles.failWrites = false
        assertTrue(s.flush())
        val otra = Store()
        assertEquals(setOf("Mía", "Nota de prueba"), otra.data.value.notes.map { it.title }.toSet())
        assertEquals("Cita de prueba", otra.data.value.calendar.single().title)
    }

    @Test fun conDatosSinAbrirNoSeCambiaNada() {
        Store().saveNote(null, "Mía", "")
        LocalFiles.failReads = true
        val s = Store()
        LocalFiles.failReads = false
        for (m in listOf(s.restoreIPhone(copia), s.importIcs(ics))) assertTrue("No se ha cambiado nada" in m, m)
        assertTrue(s.data.value.notes.isEmpty() && s.data.value.calendar.isEmpty())
        assertEquals("Mía", Store().data.value.notes.single().title)
    }

    /** Si lo recuperado no se guarda, las copias diarias siguen en pausa: si no, se reemplazarían por las de la app vacía. */
    @Test fun recuperarSinGuardarNoReanudaLasCopiasDiarias() {
        LocalFiles.write("allthis.json.diaria-1", copia)
        LocalFiles.write("allthis.json", "{estropeado")
        val s = Store()
        assertTrue(s.dailyCopiesPaused())
        val fuente = RescueSource("allthis.json.diaria-1", RescueKind.DAILY, 1)
        LocalFiles.failIf = { "Nota de prueba" in it }
        val m = s.recoverFrom(fuente)
        assertTrue("no se ha podido guardar" in m, m)
        assertTrue(s.dailyCopiesPaused())
        LocalFiles.failIf = null
        s.recoverFrom(fuente)
        assertTrue(!s.dailyCopiesPaused())
        assertEquals("Nota de prueba", Store().data.value.notes.single().title)
    }

    /** Sin espacio, la foto antigua no se borra: el archivo de datos todavía la señala. */
    @Test fun sinEspacioNoSeBorraLaFotoAntigua() {
        val s = Store()
        val foto = "photos/parking-1.jpg"
        val r = com.allthis.ios.data.Rec("p1", "parking", "Plaza de prueba", extra = mapOf(com.allthis.ios.data.ParkingPhoto.KEY to foto), createdAt = 1)
        s.saveRec(r)
        com.allthis.ios.data.Device.deleted.clear()
        LocalFiles.failWrites = true
        s.removeParkingPhoto(r.id)
        assertTrue(foto !in com.allthis.ios.data.Device.deleted)
        assertEquals(foto, com.allthis.ios.data.ParkingPhoto.of(Store().data.value.records.single()))
        LocalFiles.failWrites = false
        s.dropPhoto(foto)
        assertTrue(foto in com.allthis.ios.data.Device.deleted)
        assertEquals("", com.allthis.ios.data.ParkingPhoto.of(Store().data.value.records.single()))
    }

    /** Una foto que todavía usa otra cosa no se borra. */
    @Test fun noSeBorraUnaFotoEnUso() {
        val s = Store()
        s.setAvatar("profile/avatar-1.jpg")
        com.allthis.ios.data.Device.deleted.clear()
        s.dropPhoto("profile/avatar-1.jpg"); s.dropPhoto("")
        assertTrue(com.allthis.ios.data.Device.deleted.isEmpty())
    }

    /** Un índice estropeado no reanuda las copias ni pisa una copia que sigue en la carpeta. */
    @Test fun indiceEstropeadoNoPisaCopias() {
        LocalFiles.write(DailyCopies.copyName("allthis.json", 1), copia)
        LocalFiles.write(DailyCopies.indexName("allthis.json"), "{estropeado")
        DailyCopies.take("allthis.json", "nuevo", "2026-12-19", 5)
        assertEquals(copia, LocalFiles.read(DailyCopies.copyName("allthis.json", 1)))
    }
}
