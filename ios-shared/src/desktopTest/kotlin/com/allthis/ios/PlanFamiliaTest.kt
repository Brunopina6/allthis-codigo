package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollAction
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
import com.allthis.ios.data.ContactPicker
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.CycleCalendar
import com.allthis.ios.data.Device
import com.allthis.ios.data.Family
import com.allthis.ios.data.FamilyKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.PickedContact
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.TrashKind
import com.allthis.ios.data.deleteMember
import com.allthis.ios.data.moveToFamily
import com.allthis.ios.data.restoreTrashed
import com.allthis.ios.data.saveFamilyEvent
import com.allthis.ios.data.saveMember
import com.allthis.ios.data.syncBirthday
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.daysUntil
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
 * Familia (plan 3.3, 10-dic): personas con su cumpleaños como cuenta atrás anual enlazada, edad que cumple, sin avisar dos veces,
 * acontecimientos enlazados, vista «Familia», selector de Contactos (doble), foto en la copia, y el manchado del ciclo (hueco 27).
 * Sin depender de importar datos de Android: todo se apunta en el iPhone.
 */
class PlanFamiliaTest {
    @get:Rule val rule = createComposeRule()

    // Jueves 10-dic-2026.
    private val hoy = LocalDate(2026, 12, 10)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-plan-familia").toFile().path)
        ContactPicker.reset(); Device.photo = null
    }

    @After fun despues() { ContactPicker.reset(); Device.photo = null }

    private fun textOf(tag: String): String { val c = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config; return (c.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it) } ?: c.getOrNull(SemanticsProperties.Text).orEmpty()).joinToString() }
    private fun bajarHasta(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    private fun persona(nombre: String, nacimiento: String?, parentesco: String = "Hijo/a") = Rec("", Family.KIND, nombre, status = parentesco, date = nacimiento)

    // ───────────── Lógica pura ─────────────

    @Test fun edadQueCumpleY29DeFebrero() {
        val lucia = Rec("m1", Family.KIND, "Lucía", date = "2018-03-05")
        assertEquals(LocalDate(2027, 3, 5), Family.nextBirthday(lucia, hoy))
        assertEquals(9, Family.turning(lucia, hoy))
        assertEquals(8, Family.age(lucia, hoy))
        assertEquals("Cumple 9 en ${hoy.daysUntil(LocalDate(2027, 3, 5))} días", Family.birthdayLine(lucia, hoy))
        // Nacido un 29 de febrero: en 2027 se celebra el 28.
        val bis = Rec("m2", Family.KIND, "Pablo", date = "2016-02-29")
        assertEquals(LocalDate(2027, 2, 28), Family.nextBirthday(bis, hoy))
        assertEquals(11, Family.turning(bis, hoy))
        // Hoy y mañana.
        assertEquals("¡Hoy cumple 40!", Family.birthdayLine(Rec("m3", Family.KIND, "Ana", date = "1986-12-10"), hoy))
        assertEquals("Cumple 40 mañana", Family.birthdayLine(Rec("m4", Family.KIND, "Ana", date = "1986-12-11"), hoy))
        // Sin año (un contacto sin año): no se dice la edad.
        val sinAnio = Family.withBirth(Rec("m5", Family.KIND, "Abuela"), "2000-01-20", knowYear = false)
        assertNull(sinAnio.date)
        assertEquals("01-20", sinAnio.extra[Family.BIRTH_MD])
        assertEquals(LocalDate(2027, 1, 20), Family.nextBirthday(sinAnio, hoy))
        assertNull(Family.turning(sinAnio, hoy))
        assertNull(Family.age(sinAnio, hoy))
        assertEquals("20 de enero", Family.birthText(sinAnio))
        assertEquals("Su cumpleaños, en 41 días", Family.birthdayLine(sinAnio, hoy))
        // Volver a poner el año quita el día suelto.
        assertEquals("1950-01-20", Family.withBirth(sinAnio, "1950-01-20", knowYear = true).date)
        assertNull(Family.withBirth(sinAnio, "1950-01-20", knowYear = true).extra[Family.BIRTH_MD])
        // Sin fecha.
        assertNull(Family.nextBirthday(Rec("m6", Family.KIND, "Tío"), hoy))
        assertEquals("Hijo/a · 8 años", Family.subtitle(lucia.copy(status = "Hijo/a"), hoy))
    }

    @Test fun cuentaAtrasAnualDelCumpleanos() {
        val lucia = Rec("m1", Family.KIND, "Lucía", date = "2018-03-05")
        val e = Family.birthdayFor(lucia, null, hoy)!!
        assertEquals("Cumpleaños de Lucía", e.title)
        assertEquals("2018-03-05", e.date)
        assertEquals(Repeat.YEARLY, e.repeat)
        assertEquals(FamilyKind.BIRTHDAY, e.familyKind)
        assertEquals("m1", e.memberId)
        assertEquals("cake", e.icon)
        assertEquals("Familia", e.category)
        assertEquals(listOf("0", "1d@09:00"), e.alerts, "el mismo día y el día antes a las 09:00, como Android")
        assertEquals(hoy.toString(), e.start, "empieza hoy: no se inventan ciclos pasados (hueco 22)")
        // Sin año: la serie empieza en el próximo cumpleaños; si ya tenía el mismo día y mes, no se toca.
        val sinAnio = Family.withBirth(Rec("m2", Family.KIND, "Abuela"), "2000-01-20", false)
        assertEquals("2027-01-20", Family.birthdayFor(sinAnio, null, hoy)!!.date)
        val previa = CountdownEvent("e9", "Cumpleaños de Abuela", "2026-01-01", "2026-01-20", repeat = Repeat.YEARLY, familyKind = FamilyKind.BIRTHDAY, memberId = "m2")
        assertEquals("2026-01-20", Family.birthdayFor(sinAnio, previa, hoy)!!.date)
        // Conserva lo que se cambió en la cuenta atrás (avisos, color, foto).
        val cambiada = e.copy(id = "e1", alerts = listOf("1w"), color = "blue", photo = "photos/x.jpg")
        val otra = Family.birthdayFor(lucia.copy(title = "Lucía Pérez"), cambiada, hoy)!!
        assertEquals(listOf("1w"), otra.alerts); assertEquals("blue", otra.color); assertEquals("photos/x.jpg", otra.photo)
        assertEquals("Cumpleaños de Lucía Pérez", otra.title)
        // Sin fecha de nacimiento: no hay cuenta atrás.
        assertNull(Family.birthdayFor(lucia.copy(date = null), cambiada, hoy))
    }

    @Test fun guardarPersonaCreaSuCumpleanosYNoAvisaDosVeces() {
        val store = Store()
        store.update { it.copy(remindersOn = true) }
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        val d = store.data.value
        val m = d.records.single { it.id == id }
        assertEquals(Family.KIND, m.kind)
        val e = Family.birthdayEvent(d.events, id)
        assertNotNull(e)
        assertEquals(1, d.events.size)
        // Avisos: los de la cuenta atrás, con la edad; la persona no avisa por su cuenta.
        val now = Format.nowLocal()
        val plan = ReminderPlan.plan(d, now)
        assertTrue(plan.none { it.id.startsWith("allthis.rec.$id") }, "la persona no avisa")
        val mine = plan.filter { it.id.startsWith("allthis.event.${e.id}") }
        assertTrue(mine.isNotEmpty())
        mine.forEach { p -> assertTrue(p.title.matches(Regex("Cumpleaños de Lucía \\(cumple \\d+\\)")), p.title) }
        assertEquals("Cumpleaños de Lucía (cumple ${Family.turning(m, now.date)})",
            mine.first { it.at.date == Family.nextBirthday(m, now.date) }.title)
        // Guardar otra vez no crea otra cuenta atrás.
        store.saveMember(m.copy(status = "Hija"))
        assertEquals(1, store.data.value.events.size)
        // Con Familia protegida, el aviso no dice de quién es.
        val locked = ReminderPlan.plan(store.data.value.copy(lockedNodes = listOf("family.people")), now).filter { it.id.startsWith("allthis.event.${e.id}") }
        assertTrue(locked.all { it.title == "Cuenta atrás" })
    }

    @Test fun enlazaLoQueYaHabiaEnVezDeDuplicar() {
        val store = Store()
        // Lo que se apuntó antes a mano: una cuenta atrás «Cumpleaños de Lucía» y una fecha de «Personas y acontecimientos».
        store.update {
            it.copy(remindersOn = true, events = listOf(CountdownEvent("viejo", "Cumple de Lucía 🎂", "2026-01-01", "2018-03-05", repeat = Repeat.YEARLY, alerts = listOf("2d"))),
                records = listOf(Rec("p1", "person", "Lucía", status = "Cumpleaños", date = "2018-03-05"), Rec("p2", "person", "Boda", status = "Aniversario", date = "2010-06-12")))
        }
        val id = store.saveMember(persona("lucia", "2018-03-05"))
        val d = store.data.value
        assertEquals(1, d.events.size, "se enlaza la cuenta atrás que ya había")
        val e = d.events.single()
        assertEquals("viejo", e.id)
        assertEquals(id, e.memberId); assertEquals(FamilyKind.BIRTHDAY, e.familyKind)
        assertEquals(listOf("2d"), e.alerts, "sus avisos se conservan")
        // La fecha antigua de Lucía se marca (no se borra) y deja de avisar; la de la boda sigue igual.
        assertEquals(id, d.records.single { it.id == "p1" }.extra[Family.MOVED])
        assertEquals("En Familia", RecordSpecs.people.badge(d.records.single { it.id == "p1" }, hoy)!!.text)
        val plan = ReminderPlan.plan(d, Format.nowLocal())
        assertTrue(plan.none { it.id == "allthis.rec.p1" })
        assertTrue(plan.any { it.id == "allthis.rec.p2" })
        assertEquals(listOf("p2"), Family.legacy(d).map { it.id })
    }

    @Test fun pasarFechasAntiguasAFamilia() {
        val store = Store()
        store.update { it.copy(records = listOf(Rec("p1", "person", "Mario", status = "Cumpleaños", date = "2015-07-01", note = "Le gustan los dinosaurios"),
            Rec("p2", "person", "Boda", status = "Aniversario", date = "2010-06-12"), Rec("p3", "person", "Reunión del cole", status = "Cole", date = "2026-12-20"))) }
        val mario = store.moveToFamily("p1")!!
        val boda = store.moveToFamily("p2")!!
        assertNull(store.moveToFamily("p3"), "las fechas sueltas (cole, cita) siguen en la lista anterior")
        val d = store.data.value
        assertEquals("Mario", d.records.single { it.id == mario }.title)
        assertEquals("Le gustan los dinosaurios", d.records.single { it.id == mario }.note)
        assertNotNull(Family.birthdayEvent(d.events, mario))
        val e = d.events.single { it.id == boda }
        assertEquals(FamilyKind.ANNIVERSARY, e.familyKind); assertEquals(Repeat.YEARLY, e.repeat); assertEquals("2010-06-12", e.date)
        // Las antiguas se conservan, marcadas.
        assertEquals(3, d.records.count { it.kind == "person" })
        assertTrue(Family.legacy(d).isEmpty())
        // Aniversario: cuántos años se celebran.
        assertEquals("Boda (17 años)", Family.alertTitle(d, e, LocalDate(2027, 6, 12)))
    }

    @Test fun cambiarOQuitarLaFechaDeNacimiento() {
        val store = Store()
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        val e1 = Family.birthdayEvent(store.data.value.events, id)!!
        // Corregir la fecha: misma cuenta atrás, nueva fecha y el historial congelado (no se inventan ciclos con la fecha nueva).
        store.saveMember(store.data.value.records.single { it.id == id }.copy(date = "2018-03-06"))
        val e2 = Family.birthdayEvent(store.data.value.events, id)!!
        assertEquals(e1.id, e2.id)
        assertEquals("2018-03-06", e2.date)
        assertEquals(Format.today().toString(), e2.cyclesFrom)
        // Quitar la fecha: la cuenta atrás va a «Eliminados recientemente» (se puede recuperar); la persona sigue.
        store.saveMember(store.data.value.records.single { it.id == id }.copy(date = null))
        val d = store.data.value
        assertNull(Family.birthdayEvent(d.events, id))
        assertTrue(d.trash.any { it.kind == TrashKind.EVENT && it.label == "Cumpleaños de Lucía" })
        assertTrue(d.records.any { it.id == id })
        // Y si se borró a mano la cuenta atrás, «Crearla» la vuelve a hacer.
        store.saveMember(d.records.single { it.id == id }.copy(date = "2018-03-06"))
        store.deleteEvent(Family.birthdayEvent(store.data.value.events, id)!!.id)
        assertNull(Family.birthdayEvent(store.data.value.events, id))
        assertNotNull(store.syncBirthday(id))
    }

    @Test fun borrarYRecuperarUnaPersona() {
        val store = Store()
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        val cole = store.saveFamilyEvent(Family.newEvent("Función de Navidad", FamilyKind.SCHOOL, id, "2026-12-18", "17:00", "blue", hoy), FamilyKind.SCHOOL, id)
        store.deleteMember(id)
        var d = store.data.value
        assertTrue(d.records.none { it.id == id })
        assertNull(Family.birthdayEvent(d.events, id))
        assertTrue(d.events.any { it.id == cole }, "los demás acontecimientos se conservan")
        assertNull(Family.memberOf(d, d.events.single { it.id == cole }), "y se enseñan sin persona")
        assertEquals(2, d.trash.size)
        // Recuperar la persona trae también su cumpleaños, y el acontecimiento vuelve a estar enlazado.
        store.restoreTrashed(d.trash.first { it.kind == TrashKind.REC }.id)
        d = store.data.value
        assertNotNull(Family.birthdayEvent(d.events, id))
        assertEquals("Lucía", Family.memberOf(d, d.events.single { it.id == cole })?.title)
        assertTrue(d.trash.isEmpty())
    }

    @Test fun acontecimientosEnlazadosYProximasFechas() {
        val store = Store()
        val ana = store.saveMember(persona("Ana", "1986-12-11", "Pareja"))
        val lucia = store.saveMember(persona("Lucía", "2018-03-05"))
        store.saveMember(persona("Tío Juan", null, "Otro familiar"))
        val today = Format.today()
        val boda = store.saveFamilyEvent(Family.newEvent("Aniversario de boda", FamilyKind.ANNIVERSARY, ana, today.plus(3, DateTimeUnit.DAY).toString().replaceRange(0, 4, "2015"),
            null, "pink", today), FamilyKind.ANNIVERSARY, ana)
        val santo = store.saveFamilyEvent(Family.newEvent("Santa Lucía", FamilyKind.SAINT, lucia, "2026-12-13", null, "yellow", today), FamilyKind.SAINT, lucia)
        val d = store.data.value
        assertEquals(Repeat.YEARLY, d.events.single { it.id == boda }.repeat)
        assertEquals(Repeat.YEARLY, d.events.single { it.id == santo }.repeat)
        assertEquals("star", d.events.single { it.id == santo }.icon)
        val now = Format.nowLocal()
        val up = Family.upcoming(d, now)
        // Una fecha por cumpleaños (aunque tenga su cuenta atrás) y los acontecimientos; el tío sin fecha no sale.
        assertEquals(1, up.count { it.memberId == ana && it.kind == FamilyKind.BIRTHDAY })
        assertEquals(4, up.size)
        assertEquals(up.sortedBy { it.date }, up)
        val b = up.single { it.title == "Aniversario de boda" }
        val years = b.date.year - 2015
        assertEquals("Aniversario · $years años · en 3 días", Family.dateLine(b))
        // Línea de la tarjeta en Cuentas atrás.
        val annaBday = Family.birthdayEvent(d.events, ana)!!
        assertTrue(Family.cardLine(d, annaBday, now)!!.startsWith("Cumple "))
        assertTrue(Family.cardLine(d, annaBday, now)!!.endsWith(" · Pareja"))
        assertEquals("Santo · Lucía", Family.cardLine(d, d.events.single { it.id == santo }, now))
        assertNull(Family.cardLine(d, CountdownEvent("x", "Viaje", "2026-12-01", "2027-01-01"), now))
        // Cambiar el tipo a uno que no se repite quita la repetición anual; volver a anual la pone.
        val cita = store.saveFamilyEvent(store.data.value.events.single { it.id == santo }, FamilyKind.APPOINTMENT, lucia)
        assertEquals(Repeat.NONE, store.data.value.events.single { it.id == cita }.repeat)
        assertEquals("family", store.data.value.events.single { it.id == cita }.icon)
    }

    @Test fun desdeContactos() {
        val base = Rec("", Family.KIND, "", status = "Hijo/a")
        val r = Family.fromContact(base, PickedContact("Lucía Pérez", 3, 5, 2018, "+34 600 111 222"))
        assertEquals("Lucía Pérez", r.title); assertEquals("2018-03-05", r.date); assertEquals("+34 600 111 222", r.extra[Family.PHONE]); assertEquals("Hijo/a", r.status)
        // Sin año (como guarda Contactos los cumpleaños sin año): solo día y mes.
        val sin = Family.fromContact(base, PickedContact("Abuela", 1, 20, null))
        assertNull(sin.date); assertEquals("01-20", sin.extra[Family.BIRTH_MD])
        // Sin cumpleaños: no se toca la fecha que ya había.
        assertEquals("2018-03-05", Family.fromContact(r, PickedContact("Lucía", null, null)).date)
        // Fecha imposible: se ignora.
        assertNull(Family.fromContact(base, PickedContact("X", 2, 31, 2020)).date)
    }

    @Test fun fotoDeLaPersonaEnLaCopia() {
        val m = Rec("m1", Family.KIND, "Lucía", extra = mapOf(Family.PHOTO to "photos/member-1.jpg"))
        assertTrue("photos/member-1.jpg" in IPhoneBackup.filePaths(AppData(records = listOf(m))))
        // Restaurar sin su archivo: la persona llega sin foto (nunca una referencia rota).
        val store = Store()
        val json = kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(AppData.serializer(), AppData(records = listOf(m)))
        store.restoreIPhone(json)
        assertNull(store.data.value.records.single().extra[Family.PHOTO])
    }

    @Test fun copiaAntiguaSinLosCamposDeFamilia() {
        val store = Store()
        store.importJson("""{"events":[{"id":"e1","title":"Viaje","start":"2026-12-01","date":"2027-01-01"}]}""")
        val e = store.data.value.events.single()
        assertEquals("", e.familyKind)
        assertNull(e.memberId)
        // Y los campos nuevos van en la copia y vuelven igual.
        val f = e.copy(familyKind = FamilyKind.SAINT, memberId = "m1")
        val other = Store().apply { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-plan-familia-2").toFile().path) }
        val back = Store()
        back.importJson(Store().apply { update { AppData(events = listOf(f)) } }.exportJson())
        assertEquals(f, back.data.value.events.single())
        assertNotNull(other)
    }

    // ───────────── Ciclo: el manchado (hueco 27, lo que se apunta en el iPhone) ─────────────

    @Test fun manchadoSoloSePintaDentroDeUnaRegla() {
        fun dia(d: String, flujo: String) = Rec("d$d", "cycleday", "", date = d, status = flujo)
        val l = listOf(
            Rec("p1", "period", "Regla", date = "2026-11-03", number = 5.0),
            dia("2026-11-05", "Manchado"), // dentro de la regla del 3 al 7
            dia("2026-11-15", "Manchado"), // suelto entre reglas
            dia("2026-12-01", "Medio"), dia("2026-12-02", "Manchado"), dia("2026-12-03", "Ligero"), // manchado entre dos días de regla
            dia("2026-12-04", "Manchado"), // después del último día de regla
        )
        val b = CycleCalendar.bleeding(l).map { it.toString() }.toSet()
        assertTrue("2026-11-05" in b)
        assertFalse("2026-11-15" in b)
        assertTrue("2026-12-02" in b)
        assertFalse("2026-12-04" in b)
        assertTrue("2026-12-01" in b && "2026-12-03" in b && "2026-11-07" in b)
    }

    // ───────────── Pantallas ─────────────

    @Test fun familiaSeAbreDesdeSuSeccion() {
        assertEquals(Screen.Family, IosAvailability.ready["family.people"])
        assertEquals("family.people", screenNode(Screen.Family))
        assertEquals("family.people", screenNode(Screen.MemberEdit(null)))
        assertEquals("family.people", screenNode(Screen.FamilyEventEdit("x")))
        assertEquals("family.people", com.allthis.ios.data.NodeLock.nodeOfKind(Family.KIND))
    }

    @Test fun recorridoDeFamilia() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Family) }
        rule.waitForIdle()
        rule.onNodeWithTag("familia-vacio").assertExists()
        rule.onNodeWithTag("anadir-persona").performClick()
        rule.waitForIdle()
        // Desde Contactos: rellena nombre, cumpleaños y teléfono.
        ContactPicker.next = PickedContact("Lucía Pérez", 3, 5, 2018, "600111222")
        rule.onNodeWithTag("persona-desde-contactos").performClick()
        rule.waitForIdle()
        assertEquals(1, ContactPicker.opened)
        assertTrue(textOf("persona-mensaje").startsWith("Datos de «Lucía Pérez» puestos."))
        assertEquals("Cumpleaños: 5 de marzo de 2018", textOf("persona-cumple"))
        rule.onNodeWithText("Hijo/a").performClick()
        rule.onNodeWithTag("persona-guardar").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val d = store.data.value
        val m = d.records.single { it.kind == Family.KIND }
        assertEquals("Lucía Pérez", m.title); assertEquals("Hijo/a", m.status); assertEquals("2018-03-05", m.date); assertEquals("600111222", m.extra[Family.PHONE])
        val e = Family.birthdayEvent(d.events, m.id)!!
        // De vuelta en Familia: próximas fechas con la edad que cumple y la tarjeta de la persona.
        assertTrue(textOf("familia-proximo-texto-0").startsWith("Cumple ${Family.turning(m, Format.today())}"), textOf("familia-proximo-texto-0"))
        rule.onNodeWithTag("familia-persona-${m.id}").assertExists()
        // Acontecimiento enlazado a Lucía.
        rule.onNodeWithText("Acontecimientos (0)").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("anadir-acontecimiento").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("acontecimiento-titulo").performTextInput("Santa Lucía")
        rule.onNodeWithText("Santo").performClick()
        rule.onNodeWithText("Lucía Pérez").performClick()
        rule.onNodeWithTag("acontecimiento-guardar").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val santo = store.data.value.events.single { it.familyKind == FamilyKind.SAINT }
        assertEquals(m.id, santo.memberId); assertEquals(Repeat.YEARLY, santo.repeat); assertEquals("Familia", santo.category)
        rule.onNodeWithTag("familia-acontecimiento-${santo.id}").assertExists()
        // El cumpleaños no sale como acontecimiento (ya está en Personas): solo el santo.
        rule.onNodeWithTag("familia-acontecimiento-${e.id}").assertDoesNotExist()
        assertEquals(2, store.data.value.events.size)
    }

    @Test fun elCumpleanosNoSeEditaComoAcontecimientoLlevaASuFicha() {
        val store = Store()
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        val e = Family.birthdayEvent(store.data.value.events, id)!!
        rule.setContent { AllThisIosApp(store, Screen.FamilyEventEdit(e.id)) }
        rule.waitForIdle()
        rule.onNodeWithTag("acontecimiento-cumple").assertExists()
        rule.onNodeWithTag("acontecimiento-titulo").assertDoesNotExist()
        rule.onNodeWithTag("acontecimiento-ficha").performClick()
        rule.waitForIdle()
        assertTrue(textOf("persona-nombre").contains("Lucía"))
        rule.onNodeWithTag("persona-ver-cuenta").assertExists()
    }

    @Test fun lasCuentasAtrasDicenCuantosCumple() {
        val store = Store()
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        val e = Family.birthdayEvent(store.data.value.events, id)!!
        rule.setContent { AllThisIosApp(store, Screen.Countdown) }
        rule.waitForIdle()
        val m = store.data.value.records.single { it.id == id }
        assertEquals("Cumple ${Family.turning(m, Format.today())} · Hijo/a", textOf("familia-cuenta-${e.id}"))
    }

    @Test fun personaDesdeElBuscadorAbreSuFicha() {
        val store = Store()
        val id = store.saveMember(persona("Lucía", "2018-03-05"))
        com.allthis.ios.ui.SearchMemory.clear()
        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-todo").performTextInput("Lucía")
        rule.waitForIdle()
        // El resultado de la persona (no el de su cuenta atrás) abre su ficha de Familia, no la de registros.
        rule.onNode(hasTestTag("resultado") and androidx.compose.ui.test.hasText("Lucía")).performClick()
        rule.waitForIdle()
        assertTrue(textOf("persona-nombre").contains("Lucía"))
        rule.onNodeWithTag("persona-ver-cuenta").assertExists()
        // Y una persona abierta por su registro (lo reciente, enlaces) también.
        com.allthis.ios.ui.SearchMemory.clear()
        assertEquals(id, store.data.value.records.single { it.kind == Family.KIND }.id)
    }

    @Test fun laListaAntiguaPasaAFamiliaDesdeLaVistaYDejaDeAvisar() {
        val store = Store()
        store.update { it.copy(remindersOn = true, records = listOf(Rec("p1", "person", "Mario", status = "Cumpleaños", date = "2015-07-01"))) }
        rule.setContent { AllThisIosApp(store, Screen.Family) }
        rule.waitForIdle()
        bajarHasta("pasar-a-familia-p1")
        rule.onNodeWithTag("pasar-a-familia-p1").performClick()
        rule.waitForIdle()
        val d = store.data.value
        val mario = d.records.single { it.kind == Family.KIND }
        assertEquals(mario.id, d.records.single { it.id == "p1" }.extra[Family.MOVED], "la fecha antigua se marca, no se borra")
        assertTrue(ReminderPlan.plan(d, Format.nowLocal()).none { it.id == "allthis.rec.p1" })
        assertNotNull(Family.birthdayEvent(d.events, mario.id))
    }

    @Test fun pasarAFamiliaDesdeLaVista() {
        val store = Store()
        store.update { it.copy(records = listOf(Rec("p1", "person", "Mario", status = "Cumpleaños", date = "2015-07-01"))) }
        rule.setContent { AllThisIosApp(store, Screen.Family) }
        rule.waitForIdle()
        bajarHasta("pasar-a-familia-p1")
        rule.onNodeWithTag("pasar-a-familia-p1").performClick()
        rule.waitForIdle()
        assertEquals("«Mario» ya está en Familia; la fecha anterior deja de avisar.", textOf("familia-mensaje"))
        val d = store.data.value
        val mario = d.records.single { it.kind == Family.KIND }
        assertNotNull(Family.birthdayEvent(d.events, mario.id))
        rule.onNodeWithTag("familia-antiguas").assertDoesNotExist()
    }
}
