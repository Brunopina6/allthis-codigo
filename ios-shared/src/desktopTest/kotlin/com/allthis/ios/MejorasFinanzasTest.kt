package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Budgets
import com.allthis.ios.data.Field
import com.allthis.ios.data.FinStats
import com.allthis.ios.data.FinanceSpecs
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.LoanCalc
import com.allthis.ios.data.LoanEvents
import com.allthis.ios.data.LoanInput
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.PayslipParser
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.ShiftType
import com.allthis.ios.data.SplitExpense
import com.allthis.ios.data.SplitGroup
import com.allthis.ios.data.Store
import com.allthis.ios.data.SubMath
import com.allthis.ios.data.UserCategory
import com.allthis.ios.data.Vacations
import com.allthis.ios.data.WorkCalc
import com.allthis.ios.data.WorkMore
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.addDebtPayment
import com.allthis.ios.data.addSplitExpense
import com.allthis.ios.data.addUserCategory
import com.allthis.ios.data.expenseCategories
import com.allthis.ios.data.incomeCategories
import com.allthis.ios.data.saveJob
import com.allthis.ios.data.saveShift
import com.allthis.ios.data.saveShiftType
import com.allthis.ios.data.saveSplitGroup
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Mejoras de Finanzas y Trabajo del 9-dic (errores reales, paridad con Android y pulido), pulsando las pantallas reales con
 * datos ficticios. Cada prueba fallaba antes del cambio que describe.
 */
class MejorasFinanzasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-mejoras-fin").toFile().path)
    }

    private fun abrir(store: Store, start: Screen): Store {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
        return store
    }

    private fun go(tag: String): SemanticsNodeInteraction {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag))
        return rule.onNodeWithTag(tag)
    }

    private fun text(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private val today = Format.today()

    // ───────────── 1. Categoría nueva igual a una que ya existe ─────────────

    @Test fun categoriaNuevaIgualAUnaQueYaExisteUsaLaExistente() {
        val store = Store()
        // De serie: «comida» es «Comida»; propia: «mascotas» es «Mascotas».
        assertEquals("Comida", store.addUserCategory("comida", false))
        assertEquals("Mascotas", store.addUserCategory("Mascotas", false))
        assertEquals("Mascotas", store.addUserCategory("  mascotas ", false))
        assertEquals(listOf(UserCategory("Mascotas", false)), store.data.value.userCategories)
        // Una de ingreso puede llamarse igual que una de gasto (antes se negaba sin avisar).
        assertEquals("Mascotas", store.addUserCategory("Mascotas", true))
        assertTrue("Mascotas" in store.data.value.incomeCategories())
    }

    @Test fun crearCategoriaConOtrasMayusculasApuntaEnLaQueYaExiste() {
        val store = abrir(Store(), Screen.Finance)
        rule.onNodeWithTag("importe").performTextInput("12")
        rule.onNodeWithText("+ Nueva categoría").performScrollTo().performClick()
        rule.onNodeWithTag("nombre-categoria").performTextInput("transporte")
        rule.onNodeWithTag("crear-categoria").performClick()
        rule.onNodeWithTag("guardar-movimiento").performScrollTo().performClick()
        rule.waitForIdle()
        // Antes: el gasto quedaba en «transporte», una categoría fantasma que no sumaba con «Transporte».
        assertEquals("Transporte", store.data.value.movements.single().category)
        assertTrue(store.data.value.userCategories.isEmpty())
    }

    // ───────────── 2. Borrar el movimiento que se está editando ─────────────

    @Test fun borrarElMovimientoQueSeEditaVaciaElFormulario() {
        val store = Store()
        store.addMovement(4_200, false, "Ocio", "Cine", today.toString())
        val id = store.data.value.movements.single().id
        abrir(store, Screen.Finance)
        go("movimiento-$id").performClick()
        rule.onNodeWithText("Guardar cambios").assertExists()
        go("movimiento-$id")
        rule.onNodeWithContentDescription("Borrar movimiento").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.movements.isEmpty())
        // El formulario vuelve a «nuevo»: ni «Editando…» ni «Guardar cambios» de algo que ya no existe.
        rule.onNodeWithText("Guardar cambios").assertDoesNotExist()
        rule.onNodeWithText("Editando el movimiento", substring = true).assertDoesNotExist()
        rule.onNodeWithTag("guardar-movimiento").assertIsNotEnabled()
    }

    // ───────────── 3. Datos de ejemplo marcados ─────────────

    @Test fun movimientoDeEjemploSeMarcaComoEjemplo() {
        val store = Store()
        store.update { it.copy(movements = listOf(Movement("demo-mov-1", 2_340, false, "Comida", "Compra de ejemplo", today.toString(), 1, isDemo = true),
            Movement("m-real", 1_000, false, "Comida", "Pan", today.toString(), 2))) }
        abrir(store, Screen.Finance)
        go("movimiento-demo-mov-1")
        // Rediseño: el día va de título del grupo y la fila dice «Ejemplo».
        rule.onNodeWithTag("dia-$today").assertExists()
        rule.onNodeWithText("Ejemplo").assertExists()
        // El de verdad no lleva la marca.
        assertEquals(1, rule.onAllNodesWithText("Ejemplo", substring = true).fetchSemanticsNodes().size)
    }

    // ───────────── 4. Flechas del mes con nombre para VoiceOver ─────────────

    @Test fun flechasDelMesTienenNombreEnFinanzasEstadisticasYTrabajo() {
        val next = today.plus(1, DateTimeUnit.MONTH)
        val store = abrir(Store(), Screen.Finance)
        rule.onNodeWithContentDescription("Mes siguiente").performClick()
        assertEquals(Format.month(next.year, next.month.ordinal + 1), text("mes-finanzas"))
        rule.onNodeWithContentDescription("Mes anterior").performClick()
        rule.onNodeWithContentDescription("Mes anterior").performClick()
        val prev = today.plus(-1, DateTimeUnit.MONTH)
        assertEquals(Format.month(prev.year, prev.month.ordinal + 1), text("mes-finanzas"))
        assertTrue(store.data.value.movements.isEmpty())
    }

    @Test fun flechasConNombreEnEstadisticasYEnTrabajo() {
        val store = Store()
        store.saveJob(Job("", "Oficina"))
        rule.setContent { AllThisIosApp(store, Screen.FinanceStats) }
        rule.waitForIdle()
        rule.onNodeWithText("Año").performClick()
        rule.onNodeWithContentDescription("Año anterior").performClick()
        assertEquals("${today.year - 1}", text("periodo"))
    }

    @Test fun flechasConNombreEnTrabajo() {
        val store = Store()
        store.saveJob(Job("", "Oficina"))
        abrir(store, Screen.Work)
        rule.onNodeWithContentDescription("Mes siguiente").performClick()
        val next = today.plus(1, DateTimeUnit.MONTH)
        assertEquals(Format.month(next.year, next.month.ordinal + 1), text("mes-trabajo"))
    }

    // ───────────── 5. Estadísticas: número de movimientos del gráfico ─────────────

    @Test fun estadisticasCuentanSoloLosMovimientosDelGrafico() {
        val d = today.toString()
        val ms = listOf(Movement("a", 1_000, false, "Comida", "", d, 1), Movement("b", 2_000, false, "Ocio", "", d, 2),
            Movement("c", 90_000, true, "Nómina", "", d, 3), Movement("r", 500, true, "Comida", "", d, 4, kind = MoveKind.REFUND))
        assertEquals(2, FinStats.countIn(ms, false))
        assertEquals(1, FinStats.countIn(ms, true))
        val store = Store()
        store.update { it.copy(movements = ms) }
        abrir(store, Screen.FinanceStats)
        // Antes decía «4 movimientos» con solo 2 gastos en el gráfico.
        assertEquals("2 movimientos", text("num-movimientos"))
        rule.onNodeWithText("Ingresos").performClick()
        assertEquals("1 movimiento", text("num-movimientos"))
    }

    // ───────────── 6. Trabajo: borrar el apunte que se está editando ─────────────

    private fun conTurnoDeHoy(): Pair<Store, String> {
        val store = Store()
        val job = store.saveJob(Job("", "Tienda", rates = listOf(WorkRate("Normal", 1_000))))
        val id = store.saveShift(WorkShift("", job, today.toString(), start = 9 * 60, end = 17 * 60))
        return store to id
    }

    @Test fun borrarElTurnoQueSeEditaNoLoVuelveACrear() {
        val (store, _) = conTurnoDeHoy()
        abrir(store, Screen.Work)
        go("dia-trabajo")
        rule.onNodeWithText("09:00–17:00", substring = true).performClick()
        rule.onNodeWithText("Guardar cambios").assertExists()
        rule.onNodeWithContentDescription("Borrar Trabajo").performClick()
        // Se pide confirmación antes de borrar.
        assertEquals(1, store.data.value.workShifts.size)
        rule.onNodeWithText("¿Borrar este apunte de trabajo?").assertExists()
        rule.onNodeWithText("Borrar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.workShifts.isEmpty())
        // Antes el formulario seguía en «Guardar cambios» y al pulsarlo el turno borrado volvía a aparecer.
        rule.onNodeWithText("Guardar cambios").assertDoesNotExist()
        go("turno-guardar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.workShifts.isEmpty())
    }

    @Test fun cancelarElBorradoDeUnTurnoNoBorraNada() {
        val (store, _) = conTurnoDeHoy()
        abrir(store, Screen.Work)
        go("dia-trabajo")
        rule.onNodeWithContentDescription("Borrar Trabajo").performClick()
        rule.onNodeWithText("Cancelar").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.workShifts.size)
    }

    @Test fun borrarUnTurnoTipoPideConfirmacion() {
        val store = Store()
        val job = store.saveJob(Job("", "Fábrica"))
        store.saveShiftType(ShiftType("", job, "Noche", 22 * 60, 6 * 60))
        abrir(store, Screen.Work)
        go("turnos-tipo")
        rule.onNodeWithContentDescription("Borrar turno Noche").performClick()
        assertEquals(1, store.data.value.shiftTypes.size)
        rule.onNodeWithText("Borrar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.shiftTypes.isEmpty())
    }

    // ───────────── 7. Nómina oficial: bruto exacto y corregido a mano ─────────────

    @Test fun brutoDeLaNominaEnElInformeSinPerderUnCentimo() {
        val store = Store()
        store.saveJob(Job("", "Oficina"))
        val ym = "${today.year}-${(today.month.ordinal + 1).toString().padStart(2, '0')}"
        // Nómina apuntada a mano en la ficha: 1.024,35 € en «Bruto (€)» (1024.35 × 100 = 102434,99… en coma flotante).
        store.saveRec(Rec("", "payslip", "Este mes", amountCents = 80_000, target = 1024.35, date = "$ym-01"))
        abrir(store, Screen.Work)
        go("informe")
        rule.onNodeWithText("Nómina oficial (Este mes): neto 800,00 € · bruto 1.024,35 €").assertExists()
        rule.onNodeWithText("bruto 1.024,34 €", substring = true).assertDoesNotExist()
    }

    @Test fun brutoCorregidoEnLaFichaMandaSobreElLeido() {
        // Leída con 2.000 € y luego corregida a mano a 2.100 € en «Bruto (€)».
        val r = Rec("p", "payslip", "Julio 2027", amountCents = 160_000, target = 2100.0, extra = mapOf("gross" to "200000", "deductions" to "50000"))
        assertEquals(210_000L, WorkMore.payslipGross(r))
        // Bruto − deducciones = 1.600 € = neto: ya no avisa de que no cuadra.
        assertNull(WorkMore.payslipMismatch(r))
        // Si coincide, se usa el exacto; si la ficha no tiene bruto, el leído.
        assertEquals(200_000L, WorkMore.payslipGross(r.copy(target = 2000.0)))
        assertEquals(200_000L, WorkMore.payslipGross(r.copy(target = null)))
    }

    // ───────────── 8. Importes del trabajo como Android ─────────────

    @Test fun importeDeHorasConRedondeoBancarioComoAndroid() {
        // 90 min a 1,03 €/h = 154,5 céntimos: Android (HALF_EVEN) da 154; antes el iPhone daba 155.
        assertEquals(154L, WorkCalc.amount(90, 103))
        // 1 min a 15,90 €/h = 26,5 → 26; a 15,30 €/h = 25,5 → 26 (al par).
        assertEquals(26L, WorkCalc.amount(1, 1_590))
        assertEquals(26L, WorkCalc.amount(1, 1_530))
        assertEquals(1_200L, WorkCalc.amount(60, 1_200))
        assertEquals(0L, WorkCalc.amount(0, 1_200))
    }

    @Test fun csvDelMesConElMismoImporteQueElInforme() {
        val job = Job("j", "Hospital", rates = listOf(WorkRate("Normal", 1_200), WorkRate("Extra", 1_800)))
        val shifts = listOf(
            // Hora extra con precio propio de 20 €/h: 2 h = 40 €.
            WorkShift("1", "j", "2026-12-02", minutes = 120, rate = "Extra", overtime = true, rateCents = 2_000),
            // Horas extra que se compensan con descanso: no se cobran.
            WorkShift("2", "j", "2026-12-03", minutes = 60, rate = "Extra", overtime = true, comp = "time"),
            WorkShift("3", "j", "2026-12-04", start = 9 * 60, end = 13 * 60),
        )
        val lines = WorkCalc.csv(listOf(job), shifts, 2026, 12).trim().lines()
        assertEquals("40,00", lines[1].split(';')[8])
        assertEquals("", lines[2].split(';')[8])
        assertEquals("48,00", lines[3].split(';')[8])
        // Y suma lo mismo que el informe del mes.
        assertEquals(4_000L + 4_800L, WorkCalc.report(job, shifts, 2026, 12).estimateCents)
    }

    // ───────────── 9. Nómina: complementos, salario base y horas extra ─────────────

    @Test fun lectorDeNominasSacaLosComplementosComoAndroid() {
        val ocr = """
            EMPRESA: Ficticia SL
            NÓMINA JULIO 2027
            Salario base 1.500,00
            Horas extraordinarias 100,00
            TOTAL DEVENGADO 2.000,00
            TOTAL A DEDUCIR 400,00
            LÍQUIDO TOTAL A PERCIBIR 1.600,00
        """.trimIndent()
        val p = PayslipParser.parse(ocr)
        assertEquals(150_000L, p.baseCents)
        assertEquals(10_000L, p.overtimeCents)
        assertEquals(40_000L, p.complementsCents) // 2.000 − 1.500 − 100
        // Sin bruto ni base: la línea «Plus».
        assertEquals(12_050L, PayslipParser.parse("Plus transporte 120,50\nLíquido a percibir 1.000,00").complementsCents)
        // Nada que leer: vacío, nunca inventado.
        assertNull(PayslipParser.parse("Recibo de salarios").complementsCents)
    }

    @Test fun revisarNominaConDevengosYAvisoSiNoCuadra() {
        val store = abrir(Store(), Screen.Payslip)
        rule.onNodeWithTag("nomina-mano").performClick()
        rule.onNodeWithTag("nomina-titulo").performTextInput("Julio 2027")
        fun campo(tag: String) = rule.onNodeWithTag(tag).performScrollTo()
        campo("nomina-base").performTextInput("1.500")
        campo("nomina-complementos").performTextInput("400")
        campo("nomina-horas-extra").performTextInput("100")
        campo("nomina-bruto").performTextInput("2.000")
        campo("nomina-neto").performTextInput("1.500")
        campo("nomina-deducciones").performTextInput("400")
        // 2.000 − 400 = 1.600, no 1.500: se avisa al revisar, antes de guardar.
        campo("nomina-no-cuadra")
        rule.onNodeWithText("Bruto − deducciones (1.600,00 €) no coincide con el neto. Revisa los importes.").assertExists()
        rule.onNodeWithTag("nomina-guardar").performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single { it.kind == "payslip" }
        assertEquals("150000", r.extra["base"])
        assertEquals("40000", r.extra["complements"])
        assertEquals("10000", r.extra["overtime"])
    }

    // ───────────── 10. Presupuestos y suscripciones con categorías propias ─────────────

    @Test fun presupuestosYSuscripcionesOfrecenLasCategoriasPropias() {
        val data = AppData(userCategories = listOf(UserCategory("Mascotas", false), UserCategory("Freelance", true)))
        val budget = FinanceSpecs.adapt(RecordSpecs.kind("budget")!!, data, null)
        val options = budget.fields.first { it.field == Field.TITLE }.options
        assertEquals(Budgets.ALL, options.first())
        assertTrue("Mascotas" in options)
        assertTrue("Freelance" !in options) // de ingreso: no tiene presupuesto de gasto
        // Una categoría que ya traía el presupuesto (p. ej. de Android) también se ve.
        val imported = Rec("b", "budget", "Viajes de empresa", amountCents = 10_000)
        assertTrue("Viajes de empresa" in FinanceSpecs.adapt(RecordSpecs.kind("budget")!!, data, imported).fields.first { it.field == Field.TITLE }.options)
        val sub = FinanceSpecs.adapt(RecordSpecs.kind("subscription")!!, data, null)
        assertTrue("Mascotas" in sub.fields.first { it.key == SubMath.CATEGORY }.options)
        // Lo demás no cambia.
        assertEquals(RecordSpecs.kind("loan"), FinanceSpecs.adapt(RecordSpecs.kind("loan")!!, data, null))
    }

    @Test fun presupuestoDeUnaCategoriaPropiaDesdeLaFicha() {
        val store = Store()
        store.addUserCategory("Mascotas", false)
        abrir(store, Screen.RecordEdit("budget", null))
        rule.onNodeWithText("Mascotas").performScrollTo().performClick()
        rule.onNodeWithTag("campo-amount").performScrollTo().performTextInput("60")
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val b = store.data.value.records.single { it.kind == "budget" }
        assertEquals("Mascotas", b.title)
        assertEquals(6_000L, b.amountCents)
        assertTrue(store.data.value.expenseCategories().contains("Mascotas"))
    }

    // ───────────── 11. Vacaciones de más ─────────────

    @Test fun vacacionesDeMasNoDicenQuedanNegativo() {
        assertEquals("Vacaciones de 2026: 20 de 22 días (quedan 2)", Vacations.text(2026, 20, 22))
        assertEquals("Vacaciones de 2026: 25 de 22 días (te has pasado 3 días)", Vacations.text(2026, 25, 22))
        assertEquals("Vacaciones de 2026: 23 de 22 días (te has pasado 1 día)", Vacations.text(2026, 23, 22))
        val store = Store()
        val job = store.saveJob(Job("", "Tienda", vacationDays = 2))
        val first = kotlinx.datetime.LocalDate(today.year, today.month, 1)
        store.saveShift(WorkShift("", job, first.toString(), kind = "Vacaciones", endDate = first.plus(2, DateTimeUnit.DAY).toString()))
        abrir(store, Screen.Work)
        go("vacaciones")
        assertEquals("Vacaciones de ${today.year}: 3 de 2 días (te has pasado 1 día)", text("vacaciones"))
    }

    // ───────────── 12. Confirmar antes de borrar en gastos compartidos y préstamos ─────────────

    @Test fun borrarUnGastoCompartidoPideConfirmacion() {
        val store = Store()
        val g = store.saveSplitGroup(SplitGroup("", "Piso", listOf("Ana", "Luis")))
        store.addSplitExpense(g, SplitExpense("", today.toString(), "Luz", 6_000, "Ana"))
        abrir(store, Screen.Split)
        rule.onNodeWithText("Piso").performClick()
        rule.onNode(hasContentDescription("Borrar gasto Luz")).performScrollTo().performClick()
        assertEquals(1, store.data.value.splitGroups.single().expenses.size)
        rule.onNodeWithText("¿Borrar el gasto «Luz» de 60,00 €?").assertExists()
        rule.onNodeWithText("Borrar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.splitGroups.single().expenses.isEmpty())
    }

    // ───────────── 13. Préstamo: el banco dice que ya no queda nada ─────────────

    private fun prestamoConCapitalDelBancoACero(): Rec {
        val first = today.plus(-5, DateTimeUnit.DAY).plus(-3, DateTimeUnit.MONTH)
        return Rec("l", "loan", "Coche", amountCents = 1_200_000, number = 3.0, target = 12.0, date = first.toString(),
            entries = listOf(RecEntry(today.plus(-1, DateTimeUnit.DAY).toString(), 0, note = LoanEvents.CHECK)))
    }

    @Test fun capitalDelBancoACeroDejaElPrestamoPagado() {
        assertEquals(0L, LoanInput.cents(LoanEvents.CHECK, "0"))
        assertEquals(0L, LoanInput.cents(LoanEvents.CHECK, "0,00 €"))
        assertEquals(1_200L, LoanInput.cents(LoanEvents.CHECK, "12"))
        // Una amortización o una comisión de 0 € no tienen sentido: siguen sin admitirse.
        assertNull(LoanInput.cents(LoanEvents.EXTRA, "0"))
        assertNull(LoanInput.cents(LoanEvents.FEE, "0"))
        val r = prestamoConCapitalDelBancoACero()
        val t = LoanCalc.of(r)!!
        // El cuadro (igual que Android) se corta, pero su última cuota aún tenía capital pendiente…
        assertTrue(t.pending(today, 1_200_000) > 0)
        assertNull(t.next(today))
        // …y lo que se enseña es lo que dice el banco.
        assertEquals(0L, LoanInput.pending(r, t, today))
        val summary = RecordSpecs.kind("loan")!!.summary(listOf(r), today)
        assertTrue(summary!!.startsWith("Pendiente: 0,00 €"), summary)
    }

    @Test fun apuntarCapitalDelBancoDeCeroDesdeLaFicha() {
        val store = Store()
        val r = prestamoConCapitalDelBancoACero().copy(id = "", entries = emptyList())
        val id = store.saveRec(r)
        abrir(store, Screen.RecordEdit("loan", id))
        rule.onNodeWithText("Capital del banco").performScrollTo().performClick()
        rule.onNodeWithTag("prestamo-importe").performScrollTo().performTextInput("0")
        rule.onNodeWithTag("prestamo-anadir").performScrollTo().performClick()
        rule.waitForIdle()
        val e = store.data.value.records.single { it.id == id }.entries.single()
        assertEquals(LoanEvents.CHECK, e.note)
        assertEquals(0L, e.cents)
    }

    // ───────────── 14. Suscripción en pausa o de baja: sin «próximo cobro» ─────────────

    @Test fun suscripcionEnPausaODeBajaNoAnunciaElProximoCobro() {
        val store = Store()
        val id = store.saveRec(Rec("", "subscription", "Música", amountCents = 999, status = "Mes", date = today.plus(5, DateTimeUnit.DAY).toString(),
            extra = mapOf(SubMath.PAUSED to "1")))
        abrir(store, Screen.RecordEdit("subscription", id))
        rule.onNodeWithTag("sub-proximo").performScrollTo()
        assertEquals("En pausa: no hay próximos cobros hasta que la reanudes.", text("sub-proximo"))
        store.update { d -> d.copy(records = d.records.map { if (it.id == id) it.copy(extra = emptyMap(), done = true) else it }) }
        rule.waitForIdle()
        assertEquals("Dada de baja: no hay más cobros.", text("sub-proximo"))
        store.update { d -> d.copy(records = d.records.map { if (it.id == id) it.copy(done = false) else it }) }
        rule.waitForIdle()
        assertTrue(text("sub-proximo").startsWith("Próximo cobro: "))
    }

    // ───────────── 15. Calendario laboral: hoy y el día elegido para VoiceOver ─────────────

    @Test fun calendarioLaboralDiceHoyYElDiaElegido() {
        val store = Store()
        store.saveJob(Job("", "Oficina"))
        abrir(store, Screen.Work)
        rule.onNode(hasContentDescription("Día ${today.day}, hoy", substring = true)).assertIsSelected()
        val other = if (today.day == 1) 2 else 1
        rule.onNode(hasContentDescription("Día $other")).performClick()
        rule.onNode(hasContentDescription("Día $other")).assertIsSelected()
        rule.onNode(hasContentDescription("Día ${today.day}, hoy", substring = true)).assertIsNotSelected()
    }

    @Test fun quitarUnPagoDeUnaDeudaPideConfirmacion() {
        val store = Store()
        val id = store.saveRec(Rec("", "debt", "Cena", person = "Ana", status = "Me debe", amountCents = 5_000, date = today.toString()))
        store.addDebtPayment(id, 2_000, today.toString())
        abrir(store, Screen.RecordEdit("debt", id))
        rule.onNode(hasContentDescription("Quitar pago del ${Format.date(today.toString())}")).performScrollTo().performClick()
        assertEquals(1, store.data.value.records.single { it.id == id }.entries.size)
        rule.onNodeWithText("Borrar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.records.single { it.id == id }.entries.isEmpty())
    }
}
