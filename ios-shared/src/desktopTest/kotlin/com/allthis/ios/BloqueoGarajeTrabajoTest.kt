package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.PayPlus
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.ui.VEHICLE_TAB_FINES
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours

/** Garaje y trabajo tampoco pierden lo que se está escribiendo con un bloqueo, al cambiar de pestaña ni al abrir otra tarjeta (25-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, kotlin.time.ExperimentalTime::class)
class BloqueoGarajeTrabajoTest {
    private val garaje = "garage.vehicles"; private val trabajo = "work.main"; private val hoy = Format.today().toString()
    @Before fun antes() = limpio()
    @After fun luego() { NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true; Ocr.release(); Ocr.hold = false; Ocr.answer = null; Device.photo = null; FileIo.picked = emptyList(); FileIo.fake.clear() }
    private fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-bloqueo").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    private fun protegida() = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false) }; listOf(garaje, trabajo).forEach { s.setNodeLocked(it, true); NodeLock.unlock(it) } }
    private fun conCoche() = protegida().also { s -> s.update { it.copy(records = listOf(Rec("v", "vehicle", "Golf", number = 50_000.0, extra = mapOf("fuel" to "Gasolina", "insurer" to "Vieja")),
        Rec("r", "refuel", "Golf", date = hoy, number = 40.0, amountCents = 6_000, target = 49_000.0, extra = mapOf("vehicle" to "v", "full" to "1"))), maintenance = listOf(Maintenance("m", "v", "Bujías", hoy, 40_000.0, 24, 30_000.0))) } }
    private fun conEmpleo() = protegida().also { s -> s.update { it.copy(jobs = listOf(Job("j", "Fábrica", pluses = listOf(PayPlus("p", "Noche", 200))))) } }

    private var foco: androidx.compose.ui.focus.FocusManager? = null
    private fun en(s: Store, inicio: Screen, alto: Float = 6000f, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { s.data.value.lockedNodes.forEach(NodeLock::unlock); setContent { foco = androidx.compose.ui.platform.LocalFocusManager.current; AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(t: String) { onNodeWithText(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(vararg v: Pair<String, String>) { v.forEach { (tag, t) -> onNodeWithTag(tag).performTextReplacement(t); waitForIdle() } }
    private fun SkikoComposeUiTest.siguen(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> assertEquals(1, hay(tag), "no está $tag"); assertEquals(t, escrito(tag), tag) }
    private fun SkikoComposeUiTest.cierraYAbre(entre: () -> Unit = {}) { Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle(); assertEquals(1, hay("nodo-bloqueado")); entre(); waitForIdle(); listOf(garaje, trabajo).forEach(NodeLock::unlock); waitForIdle(); assertEquals(0, hay("nodo-bloqueado")); Biometrics.succeed = true }

    @Test fun vehiculoNuevo() {
        val s = protegida(); val campos = arrayOf("vehiculo-nombre" to "Golf", "vehiculo-km" to "12x", "vehiculo-seguro" to "300", "vehiculo-econsumo" to "15,5")
        en(s, Screen.Garage) {
            texto("Eléctrico"); escribe(*campos); cierraYAbre(); siguen(*campos); escribe("vehiculo-km" to "1200"); toca("vehiculo-guardar")
            s.data.value.records.single().let { assertEquals(listOf("Golf", "Eléctrico", 1200.0, "30000"), listOf(it.title, it.extra["fuel"], it.number, it.extra["insuranceCents"])) }
            // La siguiente alta empieza vacía, y la que se cierra sin guardar también.
            onNodeWithContentDescription("Volver").performClick(); waitForIdle(); repeat(2) { onNodeWithContentDescription("Añadir vehículo").performClick(); waitForIdle(); siguen("vehiculo-nombre" to "", "vehiculo-km" to ""); escribe("vehiculo-nombre" to "Otro"); onNodeWithContentDescription("Añadir vehículo").performClick(); waitForIdle(); assertEquals(0, hay("vehiculo-nombre")) }
        }
    }

    @Test fun fichaDelVehiculo() {
        val s = conCoche(); en(s, Screen.Vehicle("v")) {
            escribe("vehiculo-nombre" to "Golf gris", "vehiculo-impuesto" to "80"); cierraYAbre { s.update { d -> d.copy(records = d.records.map { if (it.id == "v") it.copy(number = 51_000.0, extra = it.extra + ("insurer" to "Nueva")) else it }) } }
            siguen("vehiculo-nombre" to "Golf gris", "vehiculo-impuesto" to "80", "vehiculo-km" to "51000"); texto("Costes"); texto("Ficha"); siguen("vehiculo-nombre" to "Golf gris"); toca("vehiculo-archivar"); siguen("vehiculo-nombre" to "Golf gris"); toca("vehiculo-guardar")
            s.data.value.records.first { it.id == "v" }.let { assertEquals(listOf("Golf gris", "Nueva", 51_000.0, "8000"), listOf(it.title, it.extra["insurer"], it.number, it.extra["taxCents"])) }
        }
    }

    @Test fun repostaje() {
        val s = conCoche(); val campos = arrayOf("repostaje-litros" to "30", "repostaje-precio" to "1,5", "repostaje-km" to "50500", "repostaje-gasolinera" to "Centro")
        fun repostajes() = s.data.value.records.filter { it.kind == "refuel" }
        en(s, Screen.Vehicle("v", 2)) {
            escribe(*campos); cierraYAbre(); siguen(*campos); texto("Costes"); texto("Repostajes"); siguen(*campos); toca("repostaje-guardar")
            repostajes().single { it.id != "r" }.let { assertEquals(listOf(30.0, 4_500L, "Centro"), listOf(it.number, it.amountCents, it.place)) }; siguen("repostaje-litros" to "", "repostaje-gasolinera" to "")
            // Al editar uno: sigue siendo ese, y si se borró mientras tanto no vuelve.
            onNodeWithText("40 L", substring = true).performClick(); waitForIdle(); escribe("repostaje-litros" to "41"); cierraYAbre(); assertEquals(1, onAllNodesWithText("Editar repostaje").fetchSemanticsNodes().size); toca("repostaje-guardar"); assertEquals(2, repostajes().size); assertEquals(41.0, repostajes().single { it.id == "r" }.number)
            onNodeWithText("41 L", substring = true).performClick(); waitForIdle(); cierraYAbre { s.update { d -> d.copy(records = d.records.filter { it.id != "r" }) } }; assertEquals(0, onAllNodesWithText("Editar repostaje").fetchSemanticsNodes().size); siguen("repostaje-litros" to ""); assertEquals(1, repostajes().size)
        }
    }

    /** La lectura del tique acaba con la sección cerrada: al abrirla los datos están puestos y no se queda en «Leyendo…». */
    @Test fun loLeidoConLaSeccionCerrada() {
        val s = conCoche(); Device.photo = "/tmp/tique-ficticio.jpg"; Ocr.hold = true; Ocr.answer = { "50.420 km\nTRIP 12.4" }
        en(s, Screen.Vehicle("v", 2)) {
            toca("repostaje-leer-km"); toca("repostaje-odo-foto"); assertEquals(1, hay("repostaje-leyendo")); cierraYAbre { Ocr.release() }
            assertEquals(0, hay("repostaje-leyendo")); assertEquals(1, hay("repostaje-captura-mensaje")); siguen("repostaje-km" to "50420")
        }
        FileIo.picked = listOf("/tmp/multa-ficticia.pdf"); FileIo.fake["/tmp/multa-ficticia.pdf"] = "%PDF-1.4 multa ficticia".encodeToByteArray(); Ocr.answer = { "NOTIFICACIÓN DE DENUNCIA\nExpediente: 12-345678-9\nImporte: 200,00 €" }
        en(s, Screen.Vehicle("v", VEHICLE_TAB_FINES)) {
            toca("multa-archivo"); cierraYAbre { waitUntil(timeoutMillis = 5_000) { s.data.value.docs.isNotEmpty() }; Ocr.release() }; waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("multa-form") == 1 }
            assertEquals(0, hay("multa-leyendo")); siguen("multa-importe" to "200,00"); assertEquals(1, s.data.value.docs.size)
        }
    }

    @Test fun mantenimiento() {
        val s = conCoche(); fun m(id: String) = s.data.value.maintenance.single { it.id == id }
        en(s, Screen.Vehicle("v", 1)) {
            texto("Otro"); escribe("mant-otro-nombre" to "Correa", "mant-ultima-km" to "45000", "mant-meses" to "36"); toca("mant-editar-Bujías"); escribe("mant-editar-nombre" to "Bujías nuevas", "mant-editar-meses" to "18"); cierraYAbre { s.update { d -> d.copy(maintenance = d.maintenance.map { it.copy(everyKm = 20_000.0) }) } }
            siguen("mant-otro-nombre" to "Correa", "mant-ultima-km" to "45000", "mant-meses" to "36", "mant-editar-nombre" to "Bujías nuevas", "mant-editar-meses" to "18", "mant-editar-km" to "20000"); toca("mant-editar-guardar"); assertEquals(Triple("Bujías nuevas", 18, 20_000.0), m("m").let { Triple(it.type, it.everyMonths, it.everyKm) })
            toca("mant-anadir"); s.data.value.maintenance.single { it.id != "m" }.let { assertEquals(Triple("Correa", 45_000.0, 36), Triple(it.type, it.lastKm, it.everyMonths)); s.update { d -> d.copy(maintenance = d.maintenance.filter { x -> x.id == "m" }) } }; waitForIdle()
            toca("mant-hecho"); escribe("mant-coste" to "90"); cierraYAbre(); siguen("mant-coste" to "90"); toca("mant-guardar"); assertEquals(listOf<Long?>(9_000), m("m").history.map { it.cents })
        }
    }

    @Test fun otrosGastosYMultas() {
        val s = conCoche(); fun multa() = s.data.value.records.single { it.kind == "fine" }
        en(s, Screen.Vehicle("v", 3)) { texto("Peaje"); escribe("otro-gasto-concepto" to "AP-8", "otro-gasto-importe" to "12"); cierraYAbre(); siguen("otro-gasto-concepto" to "AP-8", "otro-gasto-importe" to "12"); toca("otro-gasto-guardar"); assertEquals(listOf("Peaje: AP-8"), s.data.value.records.first { it.id == "v" }.entries.map { it.note }) }
        en(s, Screen.Vehicle("v", VEHICLE_TAB_FINES)) {
            toca("multa-mano"); escribe("multa-concepto" to "Velocidad", "multa-importe" to "200", "multa-expediente" to "12-3"); cierraYAbre(); siguen("multa-concepto" to "Velocidad", "multa-importe" to "200", "multa-expediente" to "12-3"); toca("multa-guardar"); assertEquals("Velocidad" to 20_000L, multa().title to multa().amountCents)
            val id = multa().id; toca("multa-pagada-$id"); escribe("multa-pago-importe-$id" to "101"); cierraYAbre(); siguen("multa-pago-importe-$id" to "101"); toca("multa-pagada-$id")
            toca("multa-editar-$id"); escribe("multa-concepto" to "Radar"); cierraYAbre(); siguen("multa-concepto" to "Radar"); toca("multa-guardar"); assertEquals("Radar", multa().title)
            toca("multa-editar-$id"); cierraYAbre { s.update { d -> d.copy(records = d.records.filter { it.kind != "fine" }) } }; assertEquals(0, hay("multa-form")); assertEquals(1, hay("multa-mano")); assertEquals(0, s.data.value.records.count { it.kind == "fine" })
        }
    }

    @Test fun empleo() {
        val nuevo = arrayOf("empleo-nombre" to "Taller", "empleo-sueldo" to "1500", "tarifa-Normal" to "12"); val s = protegida()
        en(s, Screen.Work) { escribe(*nuevo); cierraYAbre(); siguen(*nuevo); toca("empleo-guardar"); s.data.value.jobs.single().let { assertEquals(Triple("Taller", 150_000L, 1_200L), Triple(it.name, it.baseMonthlyCents, it.rates.first { r -> r.name == "Normal" }.cents)) }
            texto("Editar"); escribe("empleo-nombre" to "Taller Sur"); cierraYAbre { s.update { d -> d.copy(jobs = d.jobs.map { it.copy(vacationDays = 23) }) } }; siguen("empleo-nombre" to "Taller Sur", "empleo-vacaciones" to "23"); toca("empleo-guardar"); s.data.value.jobs.single().let { assertEquals("Taller Sur" to 23, it.name to it.vacationDays) }
            // Lo que se cierra sin guardar no reaparece en otro empleo.
            repeat(2) { texto("+ Empleo"); siguen("empleo-nombre" to "", "empleo-sueldo" to ""); escribe("empleo-nombre" to "Bar"); texto("Cerrar"); assertEquals(0, hay("empleo-nombre")) }
            texto("Editar"); siguen("empleo-nombre" to "Taller Sur") }
    }

    @Test fun diaDeTrabajo() {
        val s = conEmpleo(); val dia = Format.today().let { if (it.day == 10) 11 else 10 }; val campos = arrayOf("turno-entrada" to "08:00", "turno-salida" to "15:0", "turno-pausa" to "20")
        en(s, Screen.Work) {
            onNodeWithContentDescription("Día $dia").performClick(); waitForIdle(); escribe(*campos); cierraYAbre(); siguen(*campos); texto("+ Empleo"); siguen(*campos); texto("Cerrar"); siguen(*campos); escribe("turno-salida" to "15:00"); toca("turno-guardar")
            s.data.value.workShifts.single().let { assertEquals(listOf<Any?>(dia, 480, 900, 20), listOf(it.date.takeLast(2).toInt(), it.start, it.end, it.breakMin)) }
            // Un apunte que se está cambiando y se borra por otro lado no vuelve al guardar.
            onNodeWithText("08:00–15:00", substring = true).performClick(); waitForIdle(); siguen("turno-entrada" to "08:00"); cierraYAbre { s.update { it.copy(workShifts = emptyList()) } }; siguen("turno-entrada" to ""); assertEquals(1, onAllNodesWithText("Nada apuntado este día.").fetchSemanticsNodes().size)
        }
    }

    /** Las flechas del mes, también al pasar de año, y el mes elegido sigue tras un bloqueo. */
    @Test fun losMeses() {
        val h = Format.today(); fun nombre(mas: Int) = (h.year * 12 + h.month.ordinal + mas).let { Format.month(it / 12, it % 12 + 1) }
        en(conEmpleo(), Screen.Work) { fun mes(n: Int) = onNodeWithTag("mes-trabajo").assertTextContains(nombre(n))
            mes(0); for (n in 1..13) { onNodeWithContentDescription("Mes siguiente").performClick(); waitForIdle(); mes(n) }; cierraYAbre(); mes(13); for (n in 12 downTo -13) { onNodeWithContentDescription("Mes anterior").performClick(); waitForIdle(); mes(n) } }
    }

    /** Lo visto con Face ID de una ausencia protegida se vuelve a tapar en la lista. */
    @Test fun laAusenciaProtegidaSeVuelveATapar() {
        val s = conEmpleo(); s.update { it.copy(workShifts = listOf(WorkShift("a", "j", hoy, "Baja", reason = "Ficticio secreto", sensitive = true))) }
        en(s, Screen.Work) { fun enLista() = onAllNodesWithText("Baja · Ficticio secreto", substring = true).fetchSemanticsNodes().size
            assertEquals(0, enLista()); onAllNodesWithText("Baja", substring = true)[0].performClick(); waitForIdle(); assertEquals(1, enLista()); onNodeWithTag("turno-nota").performTextReplacement("Nota mía"); waitForIdle(); cierraYAbre(); assertEquals(0, enLista())
            // Ni en el formulario: lo escrito espera a otro Face ID.
            fun algo() = listOf("Ficticio secreto", "Nota mía").sumOf { onAllNodesWithText(it, substring = true).fetchSemanticsNodes().size }
            assertEquals(0, algo()); assertEquals(0, hay("turno-guardar")); Biometrics.succeed = false; toca("ausencia-ver"); assertEquals(0, algo()); Biometrics.succeed = true; toca("ausencia-ver"); siguen("turno-nota" to "Nota mía"); toca("turno-guardar"); s.data.value.workShifts.single().let { assertEquals(listOf<Any?>("a", "Nota mía", "Ficticio secreto", true), listOf(it.id, it.note, it.reason, it.sensitive)) } }
    }

    @Test fun turnosTipoPlusesYCuadrante() {
        val s = conEmpleo(); val campos = arrayOf("turno-tipo-nombre" to "Mañana", "turno-tipo-entrada" to "06:00", "turno-tipo-salida" to "14:0", "plus-nombre" to "Noches", "plus-importe" to "3", "plus-de" to "22:00", "cuadrante-patron" to "2M 2L")
        en(s, Screen.Work) {
            toca("plus-cambiar-p"); toca("cuadrante-abrir"); escribe(*campos); cierraYAbre(); siguen(*campos); escribe("plus-a" to "06:00"); toca("plus-guardar"); s.data.value.jobs.single().pluses.single().let { assertEquals(listOf<Any?>("p", "Noches", 300L), listOf(it.id, it.name, it.cents)) }
            escribe("turno-tipo-salida" to "14:00"); toca("turno-tipo-guardar"); assertEquals(listOf("Mañana"), s.data.value.shiftTypes.map { it.name }); siguen("turno-tipo-nombre" to "", "cuadrante-patron" to "2M 2L")
            toca("plus-cambiar-p"); cierraYAbre { s.update { d -> d.copy(jobs = d.jobs.map { it.copy(pluses = emptyList()) }) } }; assertEquals(0, hay("plus-nombre"))
        }
    }

    /** Al cambiar de empleo con una tarjeta fuera de la vista, lo de uno no pasa al otro. */
    @Test fun loDeUnEmpleoNoPasaAOtro() {
        val s = conEmpleo(); s.update { it.copy(jobs = it.jobs + Job("k", "Bar")) }
        en(s, Screen.Work, alto = 700f) { val lista = onNodeWithTag("trabajo-lista"); fun ve(tag: String) { lista.performScrollToNode(hasTestTag(tag)); waitForIdle() }
            ve("turno-entrada"); escribe("turno-entrada" to "07:30"); ve("cuadrante-abrir"); toca("cuadrante-abrir"); ve("cuadrante-patron"); escribe("cuadrante-patron" to "2M"); ve("plus-nuevo"); toca("plus-nuevo"); ve("plus-nombre"); escribe("plus-nombre" to "Noche A"); ve("turno-tipo-nombre"); escribe("turno-tipo-nombre" to "Tarde")
            runOnIdle { foco!!.clearFocus() }; waitForIdle(); ve("mes-trabajo"); for (t in listOf("turno-tipo-nombre", "plus-nombre")) assertEquals(0, hay(t), "a la vista $t"); texto("Bar")
            ve("turno-entrada"); siguen("turno-entrada" to ""); ve("turno-tipo-nombre"); siguen("turno-tipo-nombre" to ""); ve("pluses"); assertEquals(0, hay("plus-nombre")); ve("cuadrante"); assertEquals(0, hay("cuadrante-patron"))
        }
    }

    /** Lo que ya no se ofrece no se guarda, y lo ya guardado vuelve a seguir a los datos. */
    @Test fun loQueCambiaEnOtraPestana() {
        val s = conCoche(); fun v() = s.data.value.records.first { it.id == "v" }
        en(s, Screen.Vehicle("v")) {
            escribe("vehiculo-km" to "50.000"); toca("vehiculo-guardar"); assertEquals(50_000.0, v().number); s.update { d -> d.copy(records = d.records.map { if (it.id == "v") it.copy(title = "Golf dos", number = 51_000.0) else it }) }; waitForIdle(); siguen("vehiculo-km" to "51000", "vehiculo-nombre" to "Golf dos")
            texto("Mantenimiento"); toca("mant-hecho"); onAllNodesWithTag("mant-km")[1].performTextReplacement("500000"); waitForIdle(); toca("mant-cancelar"); toca("mant-hecho"); assertEquals("51000", onAllNodesWithTag("mant-km")[1].fetchSemanticsNode().config[SemanticsProperties.EditableText].text); toca("mant-cancelar")
            texto("Ficha"); texto("Eléctrico"); toca("vehiculo-guardar"); texto("Mantenimiento"); toca("mant-anadir"); val ofrece = com.allthis.ios.data.GarageMore.maintenanceTypesFor(v()); assertEquals(ofrece.first(), s.data.value.maintenance.single { it.id != "m" }.type)
        }
    }

    /** Con el garaje vacío el formulario ya está abierto: «Añadir vehículo» no lo vacía. */
    @Test fun anadirConElGarajeVacioNoBorra() {
        en(protegida(), Screen.Garage) { escribe("vehiculo-nombre" to "Golf"); onNodeWithContentDescription("Añadir vehículo").performClick(); waitForIdle(); siguen("vehiculo-nombre" to "Golf") }
    }

    /** Si mientras se lee la notificación se empieza otra a mano, la lectura no la pisa: queda enlazada. */
    @Test fun laLecturaNoPisaLoEscrito() {
        val s = conCoche(); FileIo.picked = listOf("/tmp/multa-ficticia.pdf"); FileIo.fake["/tmp/multa-ficticia.pdf"] = "%PDF-1.4 multa ficticia".encodeToByteArray(); Ocr.hold = true; Ocr.answer = { "NOTIFICACIÓN DE DENUNCIA\nExpediente: 12-345678-9\nImporte: 200,00 €" }
        en(s, Screen.Vehicle("v", VEHICLE_TAB_FINES)) {
            toca("multa-archivo"); toca("multa-mano"); escribe("multa-concepto" to "Aparcar", "multa-importe" to "60"); waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("multa-leyendo") == 0 }
            siguen("multa-concepto" to "Aparcar", "multa-importe" to "60"); onNodeWithTag("multa-mensaje").assertTextContains("Documentos", substring = true); toca("multa-guardar"); s.data.value.records.single { it.kind == "fine" }.let { assertEquals(listOf<Any?>("Aparcar", 6_000L, s.data.value.docs.single().id), listOf(it.title, it.amountCents, it.extra[com.allthis.ios.data.Fines.KEY_DOC])) }
        }
    }

    /** La app abierta desde ayer: lo que no se ha tocado pasa a hoy; lo que está a medias conserva su día. */
    @Test fun alCambiarDeDia() {
        val ayer = Format.today(); fun manana(si: Boolean) { Format.clock = object : kotlin.time.Clock { override fun now() = kotlin.time.Clock.System.now() + (if (si) 24 else 0).hours } }
        try { for (medias in listOf(false, true)) { limpio()
            var s = conCoche(); fun dia() = (if (medias) ayer else Format.today()).toString()
            manana(false)
            en(s, Screen.Vehicle("v", 2)) { if (medias) escribe("repostaje-km" to "50100"); cierraYAbre { manana(true) }; escribe("repostaje-litros" to "30"); toca("repostaje-guardar"); assertEquals(dia(), s.data.value.records.single { it.kind == "refuel" && it.id != "r" }.date) }
            manana(false); en(s, Screen.Vehicle("v", 3)) { if (medias) escribe("otro-gasto-km" to "50100"); cierraYAbre { manana(true) }; escribe("otro-gasto-importe" to "5"); toca("otro-gasto-guardar"); assertEquals(dia(), s.data.value.records.first { it.id == "v" }.entries.single().date) }
            manana(false); en(s, Screen.Vehicle("v", 1)) { if (medias) escribe("mant-meses" to "36"); cierraYAbre { manana(true) }; toca("mant-anadir"); assertEquals(dia(), s.data.value.maintenance.single { it.id != "m" }.lastDate)
                // Tras añadir, el formulario vuelve a ir con el día.
                if (!medias) { manana(false); s.update { d -> d.copy(maintenance = emptyList()) }; escribe("mant-meses" to "36"); toca("mant-anadir"); s.update { d -> d.copy(maintenance = emptyList()) }; cierraYAbre { manana(true) }; toca("mant-anadir"); assertEquals(dia(), s.data.value.maintenance.single().lastDate) } }
            manana(false); s = conEmpleo(); en(s, Screen.Work) { if (medias) escribe("turno-horas" to "2"); cierraYAbre { manana(true) }; if (medias) siguen("turno-horas" to "2"); escribe("turno-horas" to "2"); toca("turno-guardar"); assertEquals(dia(), s.data.value.workShifts.single().date) }
        } } finally { Format.clock = kotlin.time.Clock.System }
    }

    /** El papel ya estaba en Documentos y aún se leía: la espera no se corta con el bloqueo. */
    @Test fun esperaALaLecturaConLaSeccionCerrada() {
        val s = conCoche(); val pdf = "%PDF-1.4 multa ficticia".encodeToByteArray(); FileIo.picked = listOf("/tmp/multa-ficticia.pdf"); FileIo.fake["/tmp/multa-ficticia.pdf"] = pdf; Ocr.hold = true; Ocr.answer = { "NOTIFICACIÓN DE DENUNCIA\nExpediente: 12-345678-9\nImporte: 200,00 €" }
        val doc = kotlinx.coroutines.runBlocking { com.allthis.ios.data.Docs.import(s, pdf, "multa-ficticia.pdf", com.allthis.ios.data.DocSource.FILE) as com.allthis.ios.data.Docs.Imported.Added }.doc; com.allthis.ios.data.Docs.runOcr(s, doc.id) {}
        en(s, Screen.Vehicle("v", VEHICLE_TAB_FINES)) {
            toca("multa-archivo"); assertEquals(1, hay("multa-leyendo")); cierraYAbre { Ocr.release() }; waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("multa-leyendo") == 0 }
            siguen("multa-importe" to "200,00"); assertEquals(1, s.data.value.docs.size)
        }
    }

    /** El bloqueo llega con la tarjeta fuera de la vista, por moverse en la lista o por estar en otra pestaña. */
    @Test fun bloqueoConLaTarjetaFueraDeLaVista() {
        en(conEmpleo(), Screen.Work, alto = 700f) { val lista = { tag: String -> onNodeWithTag("trabajo-lista").performScrollToNode(hasTestTag(tag)); waitForIdle() }
            lista("turno-entrada"); escribe("turno-entrada" to "07:30"); lista("turno-tipo-nombre"); escribe("turno-tipo-nombre" to "Tarde"); runOnIdle { foco!!.clearFocus() }; waitForIdle(); lista("exportar-csv"); assertEquals(0, hay("turno-entrada")); cierraYAbre(); lista("mes-trabajo"); assertEquals(0, hay("turno-tipo-nombre")); cierraYAbre()
            lista("turno-entrada"); siguen("turno-entrada" to "07:30"); lista("turno-tipo-nombre"); siguen("turno-tipo-nombre" to "Tarde") }
        limpio(); en(conCoche(), Screen.Vehicle("v")) {
            escribe("vehiculo-nombre" to "Golf gris"); texto("Mantenimiento"); texto("Otro"); escribe("mant-otro-nombre" to "Correa"); toca("mant-editar-Bujías"); escribe("mant-editar-nombre" to "Bujías nuevas"); texto("Repostajes"); escribe("repostaje-litros" to "30"); texto("Costes"); repeat(2) { cierraYAbre() }
            texto("Ficha"); siguen("vehiculo-nombre" to "Golf gris"); texto("Mantenimiento"); siguen("mant-otro-nombre" to "Correa", "mant-editar-nombre" to "Bujías nuevas"); texto("Repostajes"); siguen("repostaje-litros" to "30") }
    }

    /** Abrir de nuevo la ausencia que se estaba cambiando, desde su fila, tampoco tira lo escrito. */
    @Test fun reabrirLaAusenciaDesdeSuFila() {
        val s = conEmpleo(); s.update { it.copy(workShifts = listOf(WorkShift("a", "j", hoy, "Baja", reason = "Ficticio secreto", sensitive = true))) }
        en(s, Screen.Work) { fun fila() { onAllNodesWithText("Baja", substring = true)[0].performClick(); waitForIdle() }; fila(); escribe("turno-nota" to "Nota mía"); cierraYAbre(); fila(); siguen("turno-nota" to "Nota mía") }
    }

    /** Con la lista larga: ir abajo y volver no vacía el campo de arriba. */
    @Test fun alMoverLaListaSigue() {
        val s = conEmpleo(); en(s, Screen.Work, alto = 700f) { val lista = onNodeWithTag("trabajo-lista"); fun ve(tag: String) { lista.performScrollToNode(hasTestTag(tag)); waitForIdle() }
            ve("turno-entrada"); escribe("turno-entrada" to "07:30"); ve("turno-tipo-nombre"); escribe("turno-tipo-nombre" to "Tarde"); ve("exportar-csv"); assertEquals(0, hay("turno-entrada")); ve("turno-entrada"); siguen("turno-entrada" to "07:30") }
    }
}
