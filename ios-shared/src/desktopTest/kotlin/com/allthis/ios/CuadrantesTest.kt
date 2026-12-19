package com.allthis.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AlarmPlan
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.PayPlus
import com.allthis.ios.data.PhotoActionKind
import com.allthis.ios.data.PhotoActions
import com.allthis.ios.data.Pluses
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Rota
import com.allthis.ios.data.ShiftAlarms
import com.allthis.ios.data.ShiftType
import com.allthis.ios.data.Store
import com.allthis.ios.data.WorkCalc
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.applyPhotoActions
import com.allthis.ios.data.putRota
import com.allthis.ios.data.saveShift
import com.allthis.ios.data.undoPhotoBatch
import com.allthis.ios.data.undoRota
import com.allthis.ios.ui.WorkScreen
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Cuadrantes, pluses, alarmas de turno y días libres (encargo de Codex, 19-dic). Datos ficticios. */
class CuadrantesTest {
    @get:Rule val rule = createComposeRule()
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cuadrante").toFile().path) }

    private val tipos = listOf(ShiftType("tm", "j", "Mañana", 360, 840, 20), ShiftType("tt", "j", "Tarde", 840, 1320), ShiftType("tn", "j", "Noche", 1320, 360))
    private fun dia(s: String) = LocalDate.parse(s)
    private fun turno(id: String, dia: String, a: Int?, b: Int?, pausa: Int = 0, min: Int? = null, comp: String = "") =
        WorkShift(id, "j", dia, start = a, end = b, breakMin = pausa, minutes = min, comp = comp)
    private fun tienda(job: Job = Job("j", "Fábrica Ejemplo")) = Store().also { s -> s.update { it.copy(jobs = listOf(job), shiftTypes = tipos, workShifts = emptyList(), remindersOn = true) } }

    // ── Pluses ──
    @Test fun nocturnidadYDiaRealDeCadaHora() {
        val noche = PayPlus("p", "Nocturnidad", 250, from = 1320, to = 360)
        assertEquals(480, Pluses.minutes(noche, turno("1", "2026-12-21", 1320, 360), emptySet()))
        assertEquals(60, Pluses.minutes(noche, turno("1", "2026-12-21", 300, 840), emptySet()), "de 5 a 6")
        assertEquals(0, Pluses.minutes(noche, turno("1", "2026-12-21", 360, 840), emptySet()))
        // Sábado 26 de 22 a 6: dos horas son del sábado y seis del domingo.
        val sab = turno("1", "2026-12-26", 1320, 360)
        assertEquals(120, Pluses.minutes(PayPlus("p", "Sábado", 100, days = listOf(6)), sab, emptySet()))
        assertEquals(360, Pluses.minutes(PayPlus("p", "Domingo", 100, days = listOf(7)), sab, emptySet()))
        // Jueves 24 de 22 a 6, con el 25 festivo: solo lo del 25.
        assertEquals(360, Pluses.minutes(PayPlus("p", "Festivo", 100, holidays = true), turno("1", "2026-12-24", 1320, 360), setOf(dia("2026-12-25"))))
    }

    @Test fun pausaYHorasSueltas() {
        val todo = PayPlus("p", "Todo", 100); val noche = PayPlus("p", "Noche", 100, from = 1320, to = 360)
        assertEquals(450, Pluses.minutes(noche, turno("1", "2026-12-21", 1320, 360, pausa = 30), emptySet()), "nunca más que lo trabajado")
        assertEquals(120, Pluses.minutes(todo, turno("1", "2026-12-21", null, null, min = 120), emptySet()))
        assertEquals(0, Pluses.minutes(noche, turno("1", "2026-12-21", null, null, min = 120), emptySet()), "no se sabe a qué hora fueron")
    }

    @Test fun losPlusesSumanEnElInformeYElCsv() {
        val job = Job("j", "Fábrica", rates = listOf(WorkRate("Normal", 1_000)), pluses = listOf(PayPlus("a", "Nocturnidad", 250, from = 1320, to = 360), PayPlus("b", "Festivo", 3_000, PayPlus.SHIFT, holidays = true)))
        val turnos = listOf(turno("1", "2026-12-21", 1320, 360), turno("2", "2026-12-25", 360, 840), turno("3", "2026-12-28", 1320, 360, comp = "time"), WorkShift("f", "j", "2026-12-25", "Festivo"))
        val r = WorkCalc.report(job, turnos, 2026, 12)
        assertEquals(listOf("Nocturnidad" to 2_000L, "Festivo" to 3_000L), r.pluses.map { it.name to it.cents }, "lo compensado con descanso no se cobra")
        assertEquals(16_000L + 5_000L, r.estimateCents)
        val csv = WorkCalc.csv(listOf(job), turnos, 2026, 12).lines()
        assertTrue(csv[0].endsWith(";nota;pluses")); assertTrue(csv[1].endsWith(";20,00"), csv[1])
        assertFalse("pluses" in WorkCalc.csv(listOf(job.copy(pluses = emptyList())), turnos, 2026, 12))
        // Sin tarifa sigue sin haber estimación: un plus suelto no es el sueldo.
        assertNull(WorkCalc.report(job.copy(rates = listOf(WorkRate("Normal"))), turnos, 2026, 12).estimateCents)
    }

    // ── Cuadrante ──
    @Test fun patronQueSeRepite() {
        val (dias, falta) = Rota.repeat("2M 1N 2L", dia("2026-12-30"), dia("2027-01-05"), tipos)
        assertNull(falta); assertEquals(listOf("tm", "tm", "tn", null, null, "tm", "tm"), dias.map { it.type?.id }); assertEquals("Libre", dias[3].kind)
        assertEquals(dias, Rota.repeat("MMNLL", dia("2026-12-30"), dia("2027-01-05"), tipos).first)
        assertTrue("«Z»" in Rota.repeat("2M Z", dia("2026-12-30"), dia("2027-01-05"), tipos).second!!)
        assertNotNull(Rota.repeat("M", dia("2026-12-30"), dia("2026-12-01"), tipos).second); assertNotNull(Rota.repeat("M", dia("2026-01-01"), dia("2027-01-02"), tipos).second)
        assertNotNull(Rota.repeat("", dia("2026-12-30"), dia("2027-01-05"), tipos).second); assertNotNull(Rota.repeat("0M", dia("2026-12-30"), dia("2027-01-05"), tipos).second)
        // Dos turnos de mañana: no se adivina cuál.
        assertNull(Rota.type("M", tipos + ShiftType("x", "j", "Mañana corta", 360, 600)))
    }

    @Test fun apuntarNoPisaNadaYSeDeshaceSoloLoIntacto() {
        val s = tienda(); s.saveShift(WorkShift("v", "j", "2026-12-22", "Vacaciones", endDate = "2026-12-23"))
        val b = s.putRota("j", Rota.repeat("M", dia("2026-12-21"), dia("2026-12-25"), tipos).first)
        assertEquals(3, b.put.size); assertEquals(2, b.skipped); assertEquals(0, s.putRota("j", Rota.repeat("T", dia("2026-12-21"), dia("2026-12-25"), tipos).first).put.size)
        assertEquals(20, b.put[0].breakMin)
        s.saveShift(b.put[0].copy(note = "cambiado"))
        assertEquals(2 to 1, s.undoRota(b)); assertEquals(setOf("v", b.put[0].id), s.data.value.workShifts.map { it.id }.toSet())
    }

    @Test fun proximosDiasLibres() {
        val l = listOf(WorkShift("1", "j", "2026-12-20", "Libre"), WorkShift("2", "j", "2026-12-24", "Vacaciones", endDate = "2026-12-25"), WorkShift("3", "j", "2026-12-28", "Festivo"), turno("4", "2026-12-28", 360, 840), WorkShift("5", "j", "2026-12-29", "Baja"))
        assertEquals(listOf("2026-12-24", "2026-12-25"), Rota.nextOff(l, "j", dia("2026-12-21")).map { it.toString() })
    }

    // ── Alarmas ──
    private val ahora = LocalDateTime(2026, 12, 21, 12, 0)

    @Test fun alarmaAntesDelTurnoTambienEnDescansoYNoEnDiasLibres() {
        val s = tienda(Job("j", "Fábrica", alarmMinutes = 60))
        s.update { it.copy(quietOn = true, quietFrom = 22, quietTo = 8, workShifts = listOf(turno("hoy", "2026-12-21", 360, 840), turno("a", "2026-12-22", 360, 840), turno("noche", "2026-12-23", 30, 400),
            turno("v", "2026-12-24", 360, 840), WorkShift("vac", "j", "2026-12-24", "Vacaciones"), turno("f", "2026-12-25", 360, 840), WorkShift("fes", "j", "2026-12-25", "Festivo"), turno("lejos", "2027-01-20", 360, 840), turno("sin", "2026-12-26", null, null, min = 60))) }
        val plan = ReminderPlan.plan(s.data.value, ahora).filter { it.id.startsWith("allthis.shift.") }
        assertEquals(listOf("a" to "2026-12-22T05:00", "noche" to "2026-12-22T23:30", "f" to "2026-12-25T05:00"), plan.map { it.id.removePrefix("allthis.shift.") to it.at.toString() })
        assertEquals("Turno a las 06:00", plan[0].title); assertTrue("Fábrica" in plan[0].body)
        assertTrue(AlarmPlan.mark(plan, ahora, true).all { it.alarm }); assertTrue(AlarmPlan.mark(plan, ahora, false).none { it.alarm })
        var ultimo: LocalDateTime? = null; ShiftAlarms.reminders(s.data.value, ahora) { ultimo = it }
        assertEquals("2026-12-25T05:00", ultimo.toString(), "después quedan turnos: hay que abrir AllThis antes")
        s.update { it.copy(remindersOn = false) }; assertTrue(ReminderPlan.plan(s.data.value, ahora).none { "shift" in it.id })
    }

    @Test fun conTrabajoProtegidoLaAlarmaNoDiceNada() {
        val s = tienda(Job("j", "Fábrica", alarmMinutes = 60)); s.update { it.copy(workShifts = listOf(turno("a", "2026-12-22", 360, 840)), lockedNodes = listOf("work.main")) }
        val r = ReminderPlan.plan(s.data.value, ahora).single { "shift" in it.id }
        assertFalse("Fábrica" in r.title + r.body || "06:00" in r.title + r.body, "${r.title} ${r.body}")
    }

    // ── Foto a realidad ──
    private val foto = "Cuadrante diciembre 2026\nDia 21 22 23 24 25 26\nAna M M T L N 16-24\nLuis T T M V L M"

    @Test fun laFotoDelCuadranteVaAlCalendarioDeTrabajo() {
        val s = tienda(); s.saveShift(turno("ya", "2026-12-22", 360, 840))
        val r = PhotoActions.read(foto, ahora, s.data.value, "Ana M M T L N 16-24")
        assertEquals(listOf("06:00-14:00", "06:00-14:00", "14:00-22:00", "null-null", "22:00-06:00", "16:00-00:00"), r.actions.map { "${it.time}-${it.endTime}" })
        assertFalse(r.actions[1].checked); assertNotNull(r.actions[1].duplicate)
        val p = s.applyPhotoActions(r.actions)
        assertTrue(p.failed.isEmpty(), "${p.failed}"); assertEquals(5, p.batch.created.size); assertTrue(s.data.value.tasks.none { "Turno" in it.title })
        val dia = s.data.value.workShifts.associateBy { it.date }
        assertEquals("Libre", dia["2026-12-24"]!!.kind); assertEquals("tn", dia["2026-12-25"]!!.typeId); assertEquals(480, WorkCalc.minutes(dia["2026-12-26"]!!)); assertEquals(20, dia["2026-12-21"]!!.breakMin)
        assertEquals(0, s.applyPhotoActions(r.actions, p.done).batch.created.size, "reintentar no repite")
        assertEquals(5 to 0, s.undoPhotoBatch(p.batch)); assertEquals(listOf("ya"), s.data.value.workShifts.map { it.id })
    }

    @Test fun sinTurnoTipoSePidenLasHorasYNoSeInventan() {
        val s = tienda(); s.update { it.copy(shiftTypes = emptyList()) }
        val a = PhotoActions.read(foto, ahora, s.data.value, "Ana M M T L N 16-24").actions
        assertNull(a[0].time); assertNotNull(PhotoActions.problem(a[0])); assertNull(PhotoActions.problem(a[3])); assertNull(PhotoActions.problem(a[0].copy(time = "06:00", endTime = "14:00")))
        assertEquals(listOf(PhotoActionKind.SHIFT), a.map { it.kind }.distinct())
        // En otro empleo si se elige; horas imposibles no se aceptan.
        s.update { it.copy(jobs = it.jobs + Job("k", "Otro")) }
        assertTrue(PhotoActions.read(foto, ahora, s.data.value, "Ana M M T L N 16-24", "k").actions.all { it.jobId == "k" })
        assertNull(PhotoActions.read(foto, ahora, s.data.value, "Ana M M T L N 16-99").actions.last().endTime)
    }

    // ── En pantalla ──
    private fun abrir(s: Store, ancho: Int, letra: Float) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(2f, letra)) { Box(Modifier.width(ancho.dp).height(380.dp).background(AllThisColors.Background).testTag("todo")) { val d by s.data.collectAsState(); WorkScreen(d, s, {}, {}) } }
    }
    private fun ver(tag: String) = rule.onNodeWithTag(LISTA).performScrollToNode(hasTestTag(tag))
    private fun captura(n: String) {
        val dir = System.getProperty("allthis.capturas.dir") ?: return
        File(dir).mkdirs(); File(dir, "trabajo-$n.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(rule.onNodeWithTag("todo").captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
    }

    private fun recorrido(ancho: Int, letra: Float) {
        val hoy = Format.today()
        val s = tienda(Job("j", "Fábrica Ejemplo", alarmMinutes = 60)); s.update { it.copy(workShifts = listOf(turno("a", hoy.plus(2, DateTimeUnit.DAY).toString(), 360, 840), WorkShift("l", "j", hoy.plus(3, DateTimeUnit.DAY).toString(), "Libre"))) }
        abrir(s, ancho, letra)
        ver("cuadrante"); rule.onNodeWithTag("dias-libres").assertTextContains("Próximos días libres", substring = true); rule.onNodeWithTag("alarma-proxima").assertTextContains("05:00", substring = true)
        captura("cuadrante-$ancho")
        ver("pluses"); captura("pluses-$ancho")
        rule.onNodeWithTag("plus-nuevo").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("plus-nombre").performTextInput("Nocturnidad"); rule.onNodeWithTag("plus-guardar").assertIsNotEnabled()
        rule.onNodeWithTag("plus-importe").performTextInput("2,50"); rule.onNodeWithTag("plus-de").performTextInput("22:00"); rule.onNodeWithTag("plus-guardar").assertIsNotEnabled()
        rule.onNodeWithTag("plus-a").performTextInput("6:00"); rule.onNodeWithTag("plus-guardar").assertIsEnabled(); captura("plus-form-$ancho")
        rule.onNodeWithTag("plus-guardar").performSemantics()
        val p = s.data.value.jobs.single().pluses.single()
        assertEquals(listOf<Any?>("Nocturnidad", 250L, 1320, 360), listOf(p.name, p.cents, p.from, p.to)); assertEquals(60, s.data.value.jobs.single().alarmMinutes, "guardar un plus no quita la alarma")
        rule.onNodeWithText("Nocturnidad: 2,50 € por hora · de 22:00 a 06:00 · todos los días").assertExists()
    }
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performSemantics() { performSemanticsClick(); rule.waitForIdle() }
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performSemanticsClick() { fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!.invoke() }

    @Test fun pantalla320() = recorrido(320, 1.5f)
    @Test fun pantalla430() = recorrido(430, 1f)

    private companion object { const val LISTA = "trabajo-lista" }
}
