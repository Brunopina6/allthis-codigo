package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.BackupDisk
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.Job
import com.allthis.ios.data.OwnActions
import com.allthis.ios.data.OwnAutomations
import com.allthis.ios.data.OwnParsed
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.UserCategory
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de las acciones propias (dos revisores, 10-dic): cada prueba falla con el código de antes y pasa con el arreglo.
 * Solo usa lo que ya existía (run, undo, parse, modeNote, la pantalla del enlace y el Swift), para poder pasarla contra los dos.
 */
class AccionesPropiasRevisionTest {
    @get:Rule val rule = createComposeRule()
    private val now = LocalDateTime(2026, 12, 10, 12, 0)
    private val today = LocalDate(2026, 12, 10)

    @Before fun preparar() {
        val dir = kotlin.io.path.createTempDirectory("allthis-acciones-rev").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        HostEnv.reset(); AppTriggers.reset(); IncomingLinks.consume(); BackupDisk.protected = true
    }

    @After fun recoger() { rule.waitForIdle(); HostEnv.reset(); AppTriggers.reset(); IncomingLinks.consume() }

    private fun store(d: AppData = AppData()) = Store("acciones-rev-${System.nanoTime()}.json").apply { update { d } }
    private fun run(s: Store, code: String, vararg p: Pair<String, String>) = OwnActions.run(s, code, mapOf(*p), now)
    private fun textOf(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    private fun swift(name: String): String {
        var d: File? = File(System.getProperty("user.dir")).absoluteFile
        while (d != null && !File(d, "iosApp/AllThis").isDirectory) d = d.parentFile
        return File(assertNotNull(d), "iosApp/AllThis/$name").readText()
    }

    // 1 y 7. «Apuntar un ingreso en AllThis» apuntaba un gasto: el tipo valía «gasto» por defecto y la frase no lo fijaba.
    @Test fun laFraseDelIngresoNoApuntaUnGasto() {
        val actions = swift("AllThisActionsIntents.swift")
        val intent = actions.substringAfter("struct ApuntarMovimientoIntent").substringBefore("func perform")
        val tipo = Regex("@Parameter\\(([^)]*)\\)\\s*var tipo").find(intent)?.groupValues?.get(1)
        assertNotNull(tipo, "Falta el parámetro tipo")
        assertFalse("default:" in tipo, "El tipo no puede tener valor por defecto: Atajos no lo preguntaría ($tipo)")
        // Las frases de ese atajo de app no dicen «gasto» ni «ingreso» a pelo: el tipo va como parámetro de la frase.
        val provider = swift("ExpenseIntent.swift").substringAfter("struct AllThisAtajos").substringBefore("enum BuzonGastos")
        val block = provider.substringAfter("intent: ApuntarMovimientoIntent()").substringBefore("shortTitle:")
        val phrases = Regex("\"([^\"]*)\"").findAll(block).map { it.groupValues[1] }.toList()
        assertTrue(phrases.isNotEmpty())
        phrases.forEach { p ->
            assertFalse(Regex("(?i)\\b(gasto|ingreso)\\b").containsMatchIn(p), "La frase «$p» fija un tipo que el atajo no pasa")
            assertTrue("\\(.applicationName)" in p, p)
        }
        assertTrue(phrases.any { "\\(\\.\$tipo)" in it }, "Una frase debe llevar el tipo como parámetro: $phrases")
        // Y Kotlin respeta el tipo que manda Swift.
        val s = store()
        run(s, "movimiento", "tipo" to "ingreso", "importe" to "1500")
        assertTrue(s.data.value.movements.single().income)
    }

    // 2. Una fecha de Atajos sin hora (00:00) avisaba a medianoche o se rechazaba si era hoy.
    @Test fun recordatorioConFechaSinHoraDeAtajosVaALaHoraGeneral() {
        val s = store(AppData(remindersOn = true, reminderHour = 9))
        val manana = Time.millis(LocalDateTime(2026, 12, 11, 0, 0)).toString()
        val r = run(s, "recordatorio", "texto" to "Cumple de Ana", "momento" to manana)
        assertTrue(r.ok, r.message)
        val t = s.data.value.tasks.single()
        assertEquals("2026-12-11", t.due); assertNull(t.time)
        assertTrue("hora general" in r.message, r.message)
        // Hoy, sin hora: se apunta (no «ya ha pasado»).
        val hoy = run(s, "recordatorio", "texto" to "Hoy", "momento" to Time.millis(LocalDateTime(2026, 12, 10, 0, 0)).toString())
        assertTrue(hoy.ok, hoy.message)
        // Con hora de verdad, la de Atajos.
        run(s, "recordatorio", "texto" to "Cita", "momento" to Time.millis(LocalDateTime(2026, 12, 11, 10, 15)).toString())
        assertEquals("10:15", s.data.value.tasks.last().time)
    }

    // 3. «Añadir recordatorio» guardaba una tarea con casilla, no un «Recordatorio» de la agenda.
    @Test fun anadirRecordatorioCreaUnRecordatorioDeLaAgenda() {
        val s = store(AppData(remindersOn = true))
        run(s, "recordatorio", "texto" to "Llamar al dentista", "fecha" to "mañana", "hora" to "10:00")
        assertTrue(s.data.value.tasks.single().reminder)
    }

    // 4 y 8. Deshacer horas extra decía «Eliminados recientemente» y el turno se borraba del todo.
    @Test fun deshacerHorasExtraDiceLaVerdad() {
        val s = store(AppData(jobs = listOf(Job("j", "Oficina"))))
        rule.setContent { AllThisIosApp(s, Screen.Incoming(Incoming.Action("horas-extra", mapOf("horas" to "1")))) }
        rule.waitForIdle()
        rule.onNodeWithTag("auto_accion_hacer").performClick()
        rule.waitForIdle()
        assertEquals(1, s.data.value.workShifts.size)
        rule.onNodeWithTag("auto_accion_deshacer").performClick()
        rule.waitForIdle()
        assertTrue(s.data.value.workShifts.isEmpty())
        val msg = textOf("auto_accion_mensaje")
        assertFalse("está en «Eliminados recientemente»" in msg, msg)
        assertTrue("no se puede recuperar" in msg, msg)
    }

    // 4 y 8. Deshacer el aparcamiento lo borraba del todo: ahora va a la papelera (es una ficha) y lo anterior vuelve.
    @Test fun deshacerAparcamientoLoMandaALaPapelera() {
        val s = store()
        val first = run(s, "aparcar", "lat" to "40.4168", "lon" to "-3.7038")
        val second = run(s, "aparcar", "lat" to "43.2630", "lon" to "-2.9350")
        OwnActions.undo(s, assertNotNull(second.undo))
        val d = s.data.value
        assertEquals(listOf(first.value), d.records.filter { it.kind == "parking" }.map { it.id })
        assertFalse(d.records.single { it.id == first.value }.done)
        assertTrue(d.trash.any { it.kind == "registro" && it.json.contains(second.value) }, d.trash.toString())
    }

    // 5. Cambiar la cantidad de lo que ya estaba: el mensaje decía «Ya estaba todo» y no se podía deshacer.
    @Test fun compraCambiaCantidadLoDiceYSeDeshace() {
        val s = store(AppData(shopping = listOf(ShoppingItem("x", "Leche", "1 l"))))
        val r = run(s, "compra", "texto" to "leche x3")
        assertEquals("3", s.data.value.shopping.single().quantity)
        assertFalse("Ya estaba todo" in r.message, r.message)
        assertTrue("cantidad" in r.message, r.message)
        OwnActions.undo(s, assertNotNull(r.undo, "Debe poder deshacerse"))
        assertEquals("1 l", s.data.value.shopping.single().quantity)
        assertEquals("Leche", s.data.value.shopping.single().title)
    }

    // 5. Con más de 30 productos el mensaje era falso (se recortaba la lista pero se añadía todo): ahora no se hace nada y se dice.
    @Test fun compraConMasDeTreintaProductosNoMiente() {
        val s = store()
        val text = (1..31).joinToString(", ") { "producto$it" }
        val r = run(s, "compra", "texto" to text)
        assertFalse(r.ok, r.message)
        assertTrue(s.data.value.shopping.isEmpty())
        assertTrue(run(s, "compra", "texto" to (1..30).joinToString(", ") { "cosa$it" }).ok)
        assertEquals(30, s.data.value.shopping.size)
    }

    // 9. Un producto real se fundía con el de ejemplo (y le cambiaba la cantidad): ahora va aparte, como producto de la persona.
    @Test fun compraNoSeMezclaConLosDeEjemplo() {
        val s = store(AppData(shopping = listOf(ShoppingItem("demo-shop-1", "Leche", "1 l", isDemo = true))))
        val r = run(s, "compra", "texto" to "2 l de leche")
        assertFalse("Ya estaba" in r.message, r.message)
        val demo = s.data.value.shopping.single { it.id == "demo-shop-1" }
        assertEquals("1 l", demo.quantity)
        val mine = s.data.value.shopping.single { !it.isDemo }
        assertEquals("Leche", mine.title); assertEquals("2 l", mine.quantity)
        assertEquals("Te falta 1: Leche (2 l).", run(s, "compras").message)
    }

    /** «Al salir de casa» lleva la lista de la compra en el texto: lo que se añade o se compra desde Siri, con la app cerrada, lo pone al día. */
    @Test fun laCompraDesdeSiriPoneAlDiaElAvisoDelLugar() {
        com.allthis.ios.data.Notifier.permissionState = true; com.allthis.ios.data.Notifier.scheduled = emptyList()
        val s = store(AppData(places = listOf(com.allthis.ios.data.Place("casa", "Casa de prueba", 42.85, -2.67, shopping = true))))
        fun aviso() = com.allthis.ios.data.Notifier.scheduled.firstOrNull { it.id.contains("place.casa.out") }?.body.orEmpty()
        fun siri(code: String, p: Map<String, String> = emptyMap()) = OwnActions.runExternal(code, p, readable = true, store = { s }, now = now).also { assertTrue(it.ok, it.message) }
        siri("compra", mapOf("texto" to "leche y pan"))
        assertTrue("leche" in aviso().lowercase() && "pan" in aviso().lowercase(), aviso())
        siri("comprado", mapOf("texto" to "leche"))
        assertTrue("leche" !in aviso().lowercase() && "pan" in aviso().lowercase(), aviso())
        // Una consulta no reprograma nada.
        val antes = com.allthis.ios.data.Notifier.schedules
        siri("compras")
        assertEquals(antes, com.allthis.ios.data.Notifier.schedules)
    }

    // 10. Con la lista protegida o el bloqueo general, la respuesta de una escritura no dice qué había ya.
    @Test fun lasEscriturasNoEnsenanLoProtegido() {
        val base = AppData(shopping = listOf(ShoppingItem("x", "Leche")), userCategories = listOf(UserCategory("Mascotas")))
        listOf(store(base.copy(lockedNodes = listOf("shopping.list", "finance.main"))), store(base.copy(lockOn = true))).forEach { s ->
            val d = s.data.value
            val shop = OwnActions.runExternal("compra", mapOf("texto" to "leche y pan"), readable = true, store = { s }, now = now)
            assertTrue(shop.ok, shop.message)
            assertFalse(Regex("(?i)ya estaba|añadidos? \\d").containsMatchIn(shop.message), shop.message)
            val same = OwnActions.runExternal("compra", mapOf("texto" to "leche"), readable = true, store = { s }, now = now)
            assertFalse("Ya estaba" in same.message, same.message)
            val mov = OwnActions.runExternal("movimiento", mapOf("importe" to "5", "categoria" to "Mascotas"), readable = true, store = { s }, now = now)
            val mov2 = OwnActions.runExternal("movimiento", mapOf("importe" to "5", "categoria" to "Inventada"), readable = true, store = { s }, now = now)
            assertTrue(mov.ok && mov2.ok)
            assertFalse("Mascotas" in mov.message || "no existe" in mov2.message || "Otros" in mov2.message, mov.message + " / " + mov2.message)
            assertTrue(d.lockOn || "finance.main" in d.lockedNodes)
        }
        // Sin protección se dice todo, como antes.
        val open = store(base)
        assertTrue("Ya estaba" in run(open, "compra", "texto" to "leche y pan").message)
        assertTrue("no existe" in run(open, "movimiento", "importe" to "5", "categoria" to "Inventada").message)
    }

    // 6. «2027-01-015» se tomaba como el 1 de enero sin avisar.
    @Test fun lasFechasConBasuraNoSeEntienden() {
        assertNull(OwnActions.parseDay("2027-01-015", today))
        assertNull(OwnActions.parseDay("2027-01-01x", today))
        assertIs<OwnParsed.Bad>(OwnActions.parse("cuenta-atras", mapOf("titulo" to "X", "fecha" to "2027-01-015"), AppData(), now))
        assertEquals(LocalDate(2027, 1, 1), OwnActions.parseDay("2027-01-01", today))
        // La fecha y hora ISO 8601 de «Formatear fecha» de Atajos sí vale.
        assertEquals(LocalDate(2027, 1, 1), OwnActions.parseDay("2027-01-01T10:00:00+01:00", today))
        assertEquals(LocalDate(2027, 1, 1), OwnActions.parseDay("2027-01-01T10:00Z", today))
    }

    // 11. Dentro de LiveContainer se ofrecían como iguales buzones que no hacen lo mismo.
    @Test fun losBuzonesQueNoHacenLoMismoLoDicen() {
        val lc = HostInfo(InstallMode.LIVECONTAINER)
        val gasto = OwnAutomations.modeNote(OwnAutomations.byId("accion-movimiento")!!, lc)
        assertTrue("AllThis · Gastos" in gasto && "ingresos" in gasto && "descartan" in gasto, gasto)
        val nota = OwnAutomations.byId("accion-nota")!!
        val notaModo = OwnAutomations.modeNote(nota, lc)
        assertTrue("Vaciar mi mente" in notaModo, notaModo)
        assertTrue(nota.steps.any { "no en Notas" in it }, nota.steps.toString())
        assertTrue("Vaciar mi mente" in OwnAutomations.modeNote(OwnAutomations.byId("accion-recordatorio")!!, lc))
    }
}
