package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.ContactPicker
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Daily
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Device
import com.allthis.ios.data.Family
import com.allthis.ios.data.FamilyKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.OwnCalendar
import com.allthis.ios.data.PickedContact
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.SummaryKind
import com.allthis.ios.data.TrashKind
import com.allthis.ios.data.moveToFamily
import com.allthis.ios.data.restoreTrashed
import com.allthis.ios.data.saveMember
import com.allthis.ios.data.syncBirthday
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de Familia (dos revisores, 10-dic): la protección de Familia llega a sus cuentas atrás, qué cuenta atrás se enlaza (santos,
 * gemelos, de una sola vez), fechas antiguas que llegan después, nunca dos cuentas atrás del mismo cumpleaños, el 29 de febrero y «Sé el año».
 */
class PlanFamiliaRevisionTest {
    @get:Rule val rule = createComposeRule()

    private val hoy = LocalDate(2026, 12, 10)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-familia-revision").toFile().path)
        ContactPicker.reset(); Device.photo = null; Biometrics.available = "Face ID"; Biometrics.succeed = true; NodeLock.lockAll()
    }

    @After fun despues() { ContactPicker.reset(); Device.photo = null; Biometrics.succeed = true; NodeLock.lockAll() }

    private fun textOf(tag: String): String { val c = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config; return (c.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it) } ?: c.getOrNull(SemanticsProperties.Text).orEmpty()).joinToString() }
    private fun bajarHasta(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
    private fun persona(nombre: String, nacimiento: String?, parentesco: String = "Hijo/a") = Rec("", Family.KIND, nombre, status = parentesco, date = nacimiento)
    private fun cumples(d: AppData, id: String) = d.events.count { it.familyKind == FamilyKind.BIRTHDAY && it.memberId == id }

    // ───────────── Con Familia protegida, sus fechas no salen fuera ─────────────

    @Test fun familiaProtegidaNoSaleEnResumenCalendarioNiBuscador() {
        val store = Store()
        val today = Format.today()
        val manana = today.plus(1, DateTimeUnit.DAY)
        val id = store.saveMember(persona("Lucía", LocalDate(2018, manana.month, manana.day).toString()))
        store.saveCountdown(CountdownEvent("", "Viaje a Roma", today.toString(), today.plus(3, DateTimeUnit.DAY).toString()))
        val abierta = store.data.value.copy(ownCalKinds = listOf(OwnCalendar.COUNTDOWN))
        val protegida = abierta.copy(lockedNodes = listOf("family.people"))
        // Sin proteger, Lucía sale en el resumen, en el calendario «AllThis» y en el buscador (así la prueba compara algo real).
        assertTrue(DailySummary.build(abierta, SummaryKind.MORNING, today).toString().contains("Lucía"))
        assertTrue(OwnCalendar.items(abierta, today).any { it.toString().contains("Lucía") })
        assertTrue(DataSearch.search(abierta, "Lucía").any { it.title.contains("Lucía") })
        // Protegida: ni la persona ni su cuenta atrás; lo demás de Cuentas atrás sigue.
        val visible = NodeLock.mask(protegida, setOf("family.people"))
        assertTrue(visible.events.none { it.familyKind.isNotBlank() })
        assertTrue(visible.events.any { it.title == "Viaje a Roma" })
        assertFalse(DailySummary.build(visible, SummaryKind.MORNING, today).toString().contains("Lucía"))
        assertFalse(OwnCalendar.items(protegida, today).any { it.toString().contains("Lucía") })
        assertTrue(DataSearch.search(visible, "Lucía").isEmpty())
        // El aviso suelto de la cuenta atrás tampoco dice de quién es.
        val e = Family.birthdayEvent(protegida.events, id)!!
        assertTrue(ReminderPlan.plan(protegida, Format.nowLocal()).filter { it.id.startsWith("allthis.event.${e.id}") }.all { it.title == "Cuenta atrás" })
    }

    @Test fun cuentasAtrasNoEnsenaLasDeFamiliaProtegida() {
        val store = Store()
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        val viaje = store.saveCountdown(CountdownEvent("", "Viaje a Roma", Format.today().toString(), Format.today().plus(3, DateTimeUnit.DAY).toString()))
        store.update { it.copy(lockedNodes = listOf("family.people")) }
        val e = Family.birthdayEvent(store.data.value.events, id)!!
        rule.setContent { AllThisIosApp(store, Screen.Countdown) }
        rule.waitForIdle()
        rule.onNodeWithText("Cumpleaños de Lucía").assertDoesNotExist()
        rule.onNodeWithTag("familia-cuenta-${e.id}").assertDoesNotExist()
        rule.onNodeWithText("Viaje a Roma").assertExists()
        assertTrue(textOf("cuentas-familia-protegida").contains("1 fecha de Familia"), textOf("cuentas-familia-protegida"))
        assertNotNull(viaje)
    }

    // ───────────── Qué cuenta atrás se enlaza ─────────────

    @Test fun unSantoDelMismoDiaNoSeEnlaza() {
        val store = Store()
        store.update { it.copy(events = listOf(CountdownEvent("santo", "Santa Lucía", "2026-01-01", "2026-12-13", repeat = Repeat.YEARLY))) }
        val id = store.saveMember(persona("Lucía", "2018-12-13"))
        val d = store.data.value
        assertEquals("Santa Lucía", d.events.single { it.id == "santo" }.title, "el santo no se renombra")
        assertEquals("", d.events.single { it.id == "santo" }.familyKind)
        assertEquals(2, d.events.size)
        assertEquals("Cumpleaños de Lucía", Family.birthdayEvent(d.events, id)!!.title)
    }

    @Test fun gemelosCadaUnoConSuCuentaAtras() {
        val store = Store()
        store.update {
            it.copy(events = listOf(
                CountdownEvent("luisa", "Cumpleaños de Luisa", "2026-01-01", "2015-04-02", repeat = Repeat.YEARLY),
                CountdownEvent("luis", "Cumpleaños de Luis", "2026-01-01", "2015-04-02", repeat = Repeat.YEARLY),
            ))
        }
        val luis = store.saveMember(persona("Luis", "2015-04-02"))
        var d = store.data.value
        assertEquals("luis", Family.birthdayEvent(d.events, luis)!!.id)
        assertEquals("Cumpleaños de Luisa", d.events.single { it.id == "luisa" }.title)
        assertEquals(2, d.events.size)
        val luisa = store.saveMember(persona("Luisa", "2015-04-02"))
        d = store.data.value
        assertEquals("luisa", Family.birthdayEvent(d.events, luisa)!!.id)
        assertEquals(2, d.events.size)
        // Un apellido en la cuenta atrás también vale («Cumple de Ana García» para Ana García).
        assertTrue(Family.isBirthdayOf("Cumple de Ana García 🎂", "Ana García"))
        assertFalse(Family.isBirthdayOf("Santa Ana", "Ana"))
        assertFalse(Family.isBirthdayOf("Cumpleaños de Mariana", "Ana"))
    }

    @Test fun cuentaAtrasDeUnaSolaVezDelProximoCumpleanosSeEnlaza() {
        val store = Store()
        val today = Format.today()
        val proximo = today.plus(40, DateTimeUnit.DAY)
        store.update { it.copy(events = listOf(CountdownEvent("una", "Cumpleaños de Ana", today.toString(), proximo.toString(), alerts = listOf("2d")))) }
        val id = store.saveMember(persona("Ana", LocalDate(1990, proximo.month, proximo.day).toString(), "Pareja"))
        val d = store.data.value
        assertEquals(1, d.events.size, "no se crea otra: así no llegan dos avisos")
        val e = d.events.single()
        assertEquals("una", e.id); assertEquals(id, e.memberId); assertEquals(Repeat.YEARLY, e.repeat); assertEquals(listOf("2d"), e.alerts)
        // Una de una sola vez que ya pasó no se toca (no avisa): se crea la anual.
        val store2 = Store()
        store2.update { it.copy(events = listOf(CountdownEvent("vieja", "Cumpleaños de Ana", "2024-01-01", "2025-${proximo.toString().substring(5)}"))) }
        val id2 = store2.saveMember(persona("Ana", LocalDate(1990, proximo.month, proximo.day).toString()))
        assertEquals(2, store2.data.value.events.size)
        assertEquals("", store2.data.value.events.single { it.id == "vieja" }.familyKind)
        assertNotNull(Family.birthdayEvent(store2.data.value.events, id2))
    }

    // ───────────── Fechas antiguas que llegan después ─────────────

    @Test fun fechaAntiguaQueLlegaDespuesNoAvisaYSeEnlazaALaPersona() {
        val store = Store()
        store.update { it.copy(remindersOn = true) }
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        // Llega después (importada de Android o apuntada en la lista anterior), con el nombre completo.
        store.update { it.copy(records = it.records + Rec("p1", "person", "Lucía Pérez", status = "Cumpleaños", date = "2018-03-05") +
            Rec("p2", "person", "Ana", status = "Cumpleaños", date = "1990-03-05")) }
        val d = store.data.value
        val plan = ReminderPlan.plan(d, Format.nowLocal())
        assertTrue(plan.none { it.id == "allthis.rec.p1" }, "ya avisa la cuenta atrás de Lucía")
        assertTrue(plan.any { it.id == "allthis.rec.p2" }, "otra persona del mismo día sigue avisando")
        assertTrue(Daily.lines(d, LocalDate(2027, 3, 5)).none { it.startsWith("Cumpleaños: Lucía") })
        assertEquals(listOf("p2"), Family.legacy(d).filter { Family.memberForLegacy(d, it) == null }.map { it.id })
        // «Pasar a Familia» la enlaza a Lucía: ni otra persona ni otra cuenta atrás.
        assertEquals(id, store.moveToFamily("p1"))
        val d2 = store.data.value
        assertEquals(1, Family.members(d2).size)
        assertEquals(1, cumples(d2, id))
        assertEquals(id, d2.records.single { it.id == "p1" }.extra[Family.MOVED])
        // Si el año no coincide, es otra persona.
        assertNull(Family.memberForLegacy(d2, Rec("p3", "person", "Lucía", status = "Cumpleaños", date = "1950-03-05")))
    }

    // ───────────── Nunca dos cuentas atrás del mismo cumpleaños ─────────────

    @Test fun laCuentaAtrasBorradaVuelveDeLaPapeleraEnVezDeCrearOtra() {
        val store = Store()
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        val original = Family.birthdayEvent(store.data.value.events, id)!!
        store.saveCountdown(original.copy(color = "blue"))
        store.deleteEvent(original.id)
        assertNull(Family.birthdayEvent(store.data.value.events, id))
        // «Crearla» (o guardar la ficha) la recupera de «Eliminados recientemente», con su color.
        assertEquals(original.id, store.syncBirthday(id))
        val d = store.data.value
        assertEquals(1, cumples(d, id))
        assertEquals("blue", Family.birthdayEvent(d.events, id)!!.color)
        assertTrue(d.trash.none { it.kind == TrashKind.EVENT })
    }

    @Test fun recuperarOtraCuentaAtrasDelMismoCumpleanosNoAvisaDosVeces() {
        val store = Store()
        store.update { it.copy(remindersOn = true) }
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        val vieja = Family.birthdayEvent(store.data.value.events, id)!!
        store.deleteEvent(vieja.id)
        // Otra enlazada mientras la vieja está en la papelera (p. ej. traída de una copia).
        val m = store.data.value.records.single { it.id == id }
        val nueva = store.saveCountdown(Family.birthdayFor(m, null, Format.today())!!)
        assertTrue(store.restoreTrashed(store.data.value.trash.first { it.kind == TrashKind.EVENT }.id))
        val d = store.data.value
        assertEquals(1, cumples(d, id), "solo una enlazada")
        assertEquals(nueva, Family.birthdayEvent(d.events, id)!!.id)
        val recuperada = d.events.single { it.id == vieja.id }
        assertEquals("", recuperada.familyKind)
        assertFalse(recuperada.alertsOn, "vuelve sin avisos: si no, llegarían dos")
        val titulos = ReminderPlan.plan(d, Format.nowLocal()).filter { it.title.startsWith("Cumpleaños de Lucía") }
        assertEquals(titulos.map { it.at }.distinct().size, titulos.size, "un aviso por momento")
    }

    @Test fun dosEnlazadasDeUnaCopiaSoloAvisaUna() {
        val m = Rec("m1", Family.KIND, "Lucía", date = "2018-03-05")
        val e1 = Family.birthdayFor(m, null, hoy)!!.copy(id = "e1")
        val d = AppData(remindersOn = true, records = listOf(m), events = listOf(e1, e1.copy(id = "e2")))
        val plan = ReminderPlan.plan(d, LocalDateTime(2026, 12, 10, 8, 0))
        assertTrue(plan.any { it.id.startsWith("allthis.event.e1.") })
        assertTrue(plan.none { it.id.startsWith("allthis.event.e2.") })
    }

    // ───────────── 29 de febrero ─────────────

    @Test fun veintinueveDeFebreroSinAnioCoincideConLaVista() {
        val m = Family.withBirth(Rec("m1", Family.KIND, "Pablo"), "2000-02-29", knowYear = false)
        val e = Family.birthdayFor(m, null, hoy)!!
        // La serie se ancla en un 29 de febrero: el 28 en los años normales y el 29 en los bisiestos, como la vista.
        assertEquals("2024-02-29", e.date)
        assertEquals(LocalDate(2027, 2, 28), Countdowns.next(e, LocalDateTime(2027, 1, 1, 0, 0)))
        assertEquals(LocalDate(2028, 2, 29), Countdowns.next(e, LocalDateTime(2028, 1, 1, 0, 0)))
        assertEquals(LocalDate(2028, 2, 29), Family.nextBirthday(m, LocalDate(2028, 1, 1)))
        // Volver a guardar más tarde no cambia la serie (no congela el historial sin motivo).
        assertEquals(e.date, Family.birthdayFor(m, e.copy(id = "e1"), LocalDate(2027, 3, 1))!!.date)
    }

    @Test fun edadDeUnNacido29DeFebrero() {
        val pablo = Rec("m2", Family.KIND, "Pablo", status = "Hijo/a", date = "2016-02-29")
        assertEquals(10, Family.age(pablo, LocalDate(2027, 2, 27)))
        assertEquals(11, Family.age(pablo, LocalDate(2027, 2, 28)))
        assertEquals("Hijo/a · 11 años", Family.subtitle(pablo, LocalDate(2027, 2, 28)))
        assertEquals("¡Hoy cumple 11!", Family.birthdayLine(pablo, LocalDate(2027, 2, 28)))
        // En un bisiesto, el 28 aún no los ha cumplido.
        assertEquals(11, Family.age(pablo, LocalDate(2028, 2, 28)))
        assertEquals(12, Family.age(pablo, LocalDate(2028, 2, 29)))
    }

    // ───────────── «Sé el año» con un cumpleaños sin año ─────────────

    @Test fun seElAnioSinElegirLaFechaNoGuardaElAnio2000() {
        val store = Store()
        val id = store.saveMember(Family.withBirth(persona("Abuela", null, "Abuelo/a"), "2000-01-20", knowYear = false))
        rule.setContent { AllThisIosApp(store, Screen.MemberEdit(id)) }
        rule.waitForIdle()
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("persona-con-anio"))).performClick()
        rule.waitForIdle()
        assertTrue(textOf("persona-falta-anio").contains("elige otra vez la fecha"), textOf("persona-falta-anio"))
        assertEquals("Cumpleaños: 20 de enero", textOf("persona-cumple"))
        rule.onNodeWithTag("persona-guardar").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val m = store.data.value.records.single { it.id == id }
        assertNull(m.date, "nunca el año 2000 de relleno")
        assertEquals("01-20", m.extra[Family.BIRTH_MD])
        assertNull(Family.birthdayYears(store.data.value, Family.birthdayEvent(store.data.value.events, id)!!, LocalDate(2027, 1, 20)))
    }

    @Test fun contactoSinAnioYConFoto() {
        val store = Store()
        val foto = kotlin.io.path.createTempFile("contacto", ".jpg").toFile().apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        ContactPicker.next = PickedContact("Abuela Carmen", 1, 20, null, "600 111 222", foto.path)
        rule.setContent { AllThisIosApp(store, Screen.MemberEdit(null)) }
        rule.waitForIdle()
        rule.onNodeWithTag("persona-desde-contactos").performClick()
        rule.waitForIdle()
        assertTrue(textOf("persona-mensaje").contains("no tiene año"), textOf("persona-mensaje"))
        assertTrue(textOf("persona-mensaje").contains("Con su foto."), textOf("persona-mensaje"))
        // «Sé el año» queda apagado; si se enciende sin elegir la fecha, se avisa y se guarda sin año.
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("persona-con-anio"))).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("persona-falta-anio").assertExists()
        rule.onNodeWithTag("persona-guardar").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val m = store.data.value.records.single { it.kind == Family.KIND }
        assertEquals("Abuela Carmen", m.title)
        assertNull(m.date); assertEquals("01-20", m.extra[Family.BIRTH_MD])
        val rel = m.extra[Family.PHOTO]!!
        assertTrue(rel.startsWith("photos/member-"), rel)
        assertTrue(com.allthis.ios.data.FileIo.exists(rel), "la foto se copió dentro de AllThis")
    }
}
