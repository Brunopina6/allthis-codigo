package com.allthis.ios

import androidx.compose.ui.unit.Density
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.Format
import com.allthis.ios.data.Store
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pruebas de la app de iPhone que se pueden hacer en Windows (lógica y capturas con el mismo código Compose). */
class IosAppTest {
    private fun freshDir(): File = kotlin.io.path.createTempDirectory("allthis-ios").toFile().also { System.setProperty("allthis.ios.dir", it.path) }

    @Test fun dinero() {
        assertEquals(1250L, Format.parseMoney("12,5"))
        assertEquals(1230L, Format.parseMoney("12.30"))
        assertEquals(123456L, Format.parseMoney("1.234,56"))
        assertEquals(100000L, Format.parseMoney("1.000"))
        assertNull(Format.parseMoney("0"))
        assertNull(Format.parseMoney("abc"))
        assertEquals("1.234,56 €", Format.money(123456))
        assertEquals("0,05 €", Format.money(5))
    }

    @Test fun fechas() {
        assertEquals("2026-12-07", Format.parseDate(" 2026-12-07 "))
        assertNull(Format.parseDate("7/12/2026"))
        assertEquals("7 dic 2026", Format.date("2026-12-07"))
    }

    @Test fun guardaYRecupera() {
        freshDir()
        val s = Store()
        s.saveNote(null, "Compra", "Leche")
        s.addTask("Llamar", "2026-12-08")
        s.addMovement(1250, false, "Comida", "", "2026-12-07")
        s.setTheme("neon")
        val again = Store().data.value
        assertEquals("Compra", again.notes.single().title)
        assertEquals("2026-12-08", again.tasks.single().due)
        assertEquals(1250L, again.movements.single().cents)
        assertEquals("neon", again.themeKey)
    }

    @Test fun archivoIlegibleNoSeBorra() {
        val dir = freshDir()
        File(dir, Store.FILE).writeText("{roto")
        val s = Store()
        assertTrue(s.loadProblem!!.contains("copia"))
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("${Store.FILE}.ilegible-") && it.readText() == "{roto" })
    }

    /** Icono de la app de iPhone: el mismo de Android (calendario con marca, salvia) a 1024 px, sin transparencia. */
    @Test fun icono() {
        val out = File("build/ios-capturas").apply { mkdirs() }
        val scene = Escena(1024, 1024, Density(1f)) {
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.size(1024.dp).background(Brush.linearGradient(listOf(Color(0xFFFBFAF6), Color(0xFFE9F2E7)))),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) { com.allthis.core.designsystem.component.AllThisMark(size = 500.dp, color = Color(0xFF3E6B45)) }
        }
        File(out, "icon-1024.png").writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }

    @Test fun capturas() {
        val out = File("build/ios-capturas").apply { mkdirs() }
        listOf("sage", "neon").forEach { theme ->
            freshDir()
            val store = Store()
            store.setTheme(theme)
            store.saveNote(null, "Ideas para el finde", "Ejemplo de prueba")
            store.addTask("Renovar el seguro", "2026-12-20")
            store.addMovement(4590, false, "Comida", "Mercado", Format.today().toString())
            store.addMovement(180000, true, "Nómina", "", Format.today().toString())
            // iPhone 13 Pro Max: 428 x 926 puntos, 3x
            mapOf("inicio" to Screen.Home, "notas" to Screen.Notes, "tareas" to Screen.Tasks, "nota" to Screen.NoteEdit(null), "finanzas" to Screen.Finance, "agenda" to Screen.Area("area.agenda"), "ajustes" to Screen.Settings).forEach { (name, screen) ->
                val scene = Escena(1284, 2778, Density(3f)) { AllThisIosApp(store, screen) }
                File(out, "${name}_$theme.png").writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
                scene.close()
            }
        }
    }
}
