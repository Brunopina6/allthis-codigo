package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasScrollToNodeAction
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
import com.allthis.ios.data.Insurance
import com.allthis.ios.data.InventoryMaint
import com.allthis.ios.data.LoanEvents
import com.allthis.ios.data.Maint
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.PetEvents
import com.allthis.ios.data.Rec
import com.allthis.ios.data.SharedHandoff
import com.allthis.ios.data.SinkingFund
import com.allthis.ios.data.SplitGroup
import com.allthis.ios.data.Store
import com.allthis.ios.data.TripPlan
import com.allthis.ios.data.TripStop
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.expenseCategories
import com.allthis.ios.data.setNodeLocked
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours

/** Finanzas y las tarjetas de las fichas tampoco pierden lo que se está escribiendo con un bloqueo, y una lectura que llega tarde no lo pisa (25-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, kotlin.time.ExperimentalTime::class)
class BloqueoFinanzasTest {
    private val hoy = Format.today().toString()
    @Before fun antes() = limpio()
    @After fun luego() { Format.clock = kotlin.time.Clock.System; NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true; Ocr.release(); Ocr.hold = false; Ocr.answer = null; Device.photo = null; FileIo.picked = emptyList(); FileIo.fake.clear() }
    private fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-bloqueo").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    private fun con(vararg r: Rec) = Store().also { s ->
        s.update { it.copy(animationsOn = false, hapticsOn = false, records = r.toList()) }
        (listOf("finance.main", "work.main") + r.mapNotNull { NodeLock.nodeOfKind(it.kind) }).distinct().forEach { s.setNodeLocked(it, true); NodeLock.unlock(it) }
    }
    private fun conGasto(vararg id: String) = con().also { s -> s.update { d -> d.copy(movements = id.map { Movement(it, 4_000, false, "Ocio", "Cena $it", hoy, 1) }) } }

    private fun en(s: Store, inicio: Screen, alto: Float = 6000f, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { s.data.value.lockedNodes.forEach(NodeLock::unlock); setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(t: String) { onNodeWithText(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.boton(t: String) { onNodeWithContentDescription(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(vararg v: Pair<String, String>) { v.forEach { (tag, t) -> onNodeWithTag(tag).performTextReplacement(t); waitForIdle() } }
    private fun SkikoComposeUiTest.siguen(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> assertEquals(1, hay(tag), "no está $tag"); assertEquals(t, escrito(tag), tag) }
    private fun SkikoComposeUiTest.cierraYAbre(s: Store, entre: () -> Unit = {}) {
        Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle(); assertEquals(1, hay("nodo-bloqueado")); entre(); waitForIdle()
        s.data.value.lockedNodes.forEach(NodeLock::unlock); waitForIdle(); assertEquals(0, hay("nodo-bloqueado")); Biometrics.succeed = true
    }
    /** Escribe, se bloquea, y sigue estando. */
    private fun SkikoComposeUiTest.aguantan(s: Store, vararg v: Pair<String, String>) { escribe(*v); cierraYAbre(s); siguen(*v) }
    private fun Store.ficha() = data.value.records.first()
    private fun Store.gastos() = data.value.movements
    private fun papel() { Device.photo = "/tmp/papel-ficticio.jpg"; FileIo.fake["/tmp/papel-ficticio.jpg"] = byteArrayOf(1, 2, 3) }

    @Test fun tique() {
        val s = con(); val campos = arrayOf("tique-comercio" to "Bar Pepe", "tique-total" to "12,50")
        en(s, Screen.Receipt) {
            toca("tique-mano"); escribe(*campos); texto("Ocio"); cierraYAbre(s); siguen(*campos); toca("tique-guardar")
            s.gastos().single().let { assertEquals(listOf<Any?>("Bar Pepe", 1_250L, "Ocio", hoy), listOf(it.merchant, it.cents, it.category, it.date)) }
            // El siguiente empieza vacío.
            toca("tique-mano"); siguen("tique-comercio" to "", "tique-total" to "")
        }
    }

    /** La lectura acaba con la sección cerrada: al abrirla está puesta, con las líneas, y no se queda en «Leyendo…». */
    @Test fun loLeidoConLaSeccionCerrada() {
        val s = con(); papel(); Ocr.hold = true; Ocr.answer = { Ficticios.tique }
        en(s, Screen.Receipt) {
            toca("tique-foto"); assertEquals(1, hay("tique-leyendo")); cierraYAbre(s) { waitUntil(timeoutMillis = 5_000) { Ocr.release(); s.data.value.docs.singleOrNull()?.ocr?.isNotBlank() == true } }
            waitUntil(timeoutMillis = 5_000) { hay("tique-total") == 1 }; siguen("tique-total" to "14,29"); toca("tique-linea-0-quitar"); assertEquals(1, hay("tique-aviso")); cierraYAbre(s); assertEquals(1, hay("tique-aviso"))
            toca("tique-guardar"); assertEquals("tique:${s.data.value.docs.single().id}", s.gastos().single().source)
        }
        for ((pantalla, prefijo, texto) in listOf(Triple(Screen.Payslip, "nomina-neto", FicticiosDiezT.nominaDesglosada), Triple(Screen.Cert10T, "diez-t-anio", FicticiosDiezT.aeat))) {
            limpio(); val t = con(); papel(); Ocr.answer = { texto }; val foto = prefijo.substringBeforeLast('-') + "-foto"
            en(t, pantalla) { toca(foto); cierraYAbre(t) { waitUntil(timeoutMillis = 5_000) { Ocr.release(); t.data.value.docs.singleOrNull()?.ocr?.isNotBlank() == true } }; waitUntil(timeoutMillis = 5_000) { hay(prefijo) == 1 }; assertEquals(true, escrito(prefijo).isNotBlank(), prefijo) }
        }
    }

    /** Se empieza a escribir a mano mientras se lee: lo leído no lo pisa y el papel queda enlazado. */
    @Test fun loLeidoTardeNoPisaLoEscrito() {
        for ((pantalla, p, campo) in listOf(Triple(Screen.Receipt, "tique", "tique-comercio"), Triple(Screen.Payslip, "nomina", "nomina-titulo"), Triple(Screen.Cert10T, "diez-t", "diez-t-empresa"))) {
            limpio(); val s = con(); papel(); Ocr.hold = true; Ocr.answer = { when (p) { "tique" -> Ficticios.tique; "nomina" -> FicticiosDiezT.nominaDesglosada; else -> FicticiosDiezT.aeat } }
            en(s, pantalla) {
                toca("$p-foto"); toca("$p-mano"); escribe(campo to "Lo mío"); waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("$p-mensaje") == 1 }; siguen(campo to "Lo mío"); assertEquals(1, dice("No he cambiado lo que has escrito"), p)
                if (p == "tique") escribe("tique-total" to "5"); if (p == "diez-t") escribe("diez-t-anio" to "2026"); toca("$p-guardar")
                val doc = s.data.value.docs.single().id; assertEquals(doc, if (p == "tique") s.gastos().single().source.removePrefix("tique:") else s.ficha().extra["doc"], p)
            }
        }
    }

    /** «Leer como nómina» de un documento que aún se está leyendo: un bloqueo mientras espera no lo deja a medias. */
    @Test fun leerComoConLaSeccionCerrada() {
        for (cert in listOf(false, true)) { limpio(); val s = con(); FileIo.fake["/tmp/papel.pdf"] = "%PDF-1.4 ficticio $cert".encodeToByteArray(); Ocr.hold = true; Ocr.answer = { if (cert) FicticiosDiezT.aeat else FicticiosDiezT.nominaDesglosada }
            val doc = kotlinx.coroutines.runBlocking { com.allthis.ios.data.Docs.import(s, FileIo.readBytes("/tmp/papel.pdf"), "papel.pdf", com.allthis.ios.data.DocSource.FILE) as com.allthis.ios.data.Docs.Imported.Added }.doc
            com.allthis.ios.data.Docs.runOcr(s, doc.id) {}; if (cert) SharedHandoff.putCertDoc(doc.id) else SharedHandoff.putPayslipDoc(doc.id)
            en(s, if (cert) Screen.Cert10T else Screen.Payslip) { assertEquals(1, dice("Leyendo")); cierraYAbre(s) { Ocr.release() }; waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay(if (cert) "diez-t-anio" else "nomina-neto") == 1 }; assertEquals(0, dice("Leyendo")) }
        }
    }

    @Test fun nominaYCertificado() {
        val s = con(); val nomina = arrayOf("nomina-titulo" to "Julio 2027", "nomina-empresa" to "Taller", "nomina-bruto" to "1500", "nomina-neto" to "12x")
        en(s, Screen.Payslip) { toca("nomina-mano"); aguantan(s, *nomina); escribe("nomina-neto" to "1200"); toca("nomina-guardar"); s.ficha().let { assertEquals("Julio 2027" to "Taller", it.title to it.extra["company"]) } }
        val cert = arrayOf("diez-t-anio" to "2026", "diez-t-empresa" to "Taller", "diez-t-nota" to "Revisar")
        en(s, Screen.Cert10T) { toca("diez-t-mano"); aguantan(s, *cert); toca("diez-t-guardar"); assertEquals(1, hay("diez-t-veredicto")); cierraYAbre(s); assertEquals(1, hay("diez-t-veredicto")); assertEquals("Revisar", s.data.value.records.first { it.kind == "cert10t" }.note) }
    }

    @Test fun extractoDelBanco() {
        val s = con(); val csv = "Fecha;Concepto;Importe\n01/12/2026;MERCADONA 123;-23,45\n02/12/2026;CINE;-9,00\n"
        en(s, Screen.CsvImport) {
            escribe("csv-texto" to csv); cierraYAbre(s); siguen("csv-texto" to csv); toca("csv-leer"); onNodeWithContentDescription("Hecha: CINE").performClick(); waitForIdle(); assertEquals(1, dice("Añadir 1 movimiento")); cierraYAbre(s); assertEquals(1, dice("Añadir 1 movimiento")); assertEquals(1, hay("csv-mensaje")); toca("csv-importar"); assertEquals(listOf(2_345L), s.gastos().map { it.cents }); assertEquals(1, dice("Añadir 0 movimientos"))
        }
    }

    @Test fun gastosCompartidos() {
        val s = con(); val grupo = arrayOf("grupo-nombre" to "Piso", "grupo-personas" to "Ana, Luis"); val gasto = arrayOf("gasto-que" to "Luz", "gasto-importe" to "30")
        en(s, Screen.Split) {
            aguantan(s, *grupo); toca("grupo-crear"); escribe(*gasto); texto("Luis"); cierraYAbre(s); siguen(*gasto); toca("gasto-anadir")
            s.data.value.splitGroups.single().expenses.single().let { assertEquals(listOf<Any>("Luz", 3_000L, "Luis", hoy), listOf(it.title, it.cents, it.payer, it.date)) }; siguen("gasto-que" to "")
            // Lo de un grupo no pasa a otro.
            escribe("gasto-que" to "Agua"); s.update { it.copy(splitGroups = it.splitGroups + SplitGroup("otro", "Viaje", listOf("Ana", "Eva"))) }; boton("Volver"); texto("Viaje"); siguen("gasto-que" to "")
        }
    }

    @Test fun suscripcionDeudaYPrestamo() {
        val sub = con(Rec("r", "subscription", "Luz", amountCents = 1_000, date = hoy)); en(sub, Screen.RecordEdit("subscription", "r")) { aguantan(sub, "nuevo-precio" to "12"); toca("guardar-precio"); assertEquals(true, sub.ficha().entries.any { it.cents == 1_200L }); siguen("nuevo-precio" to "") }
        limpio(); val deuda = con(Rec("r", "debt", "Ana", amountCents = 10_000, date = hoy)); en(deuda, Screen.RecordEdit("debt", "r")) { aguantan(deuda, "pago-importe" to "25"); toca("pago-apuntar"); assertEquals(listOf<Long?>(2_500), deuda.ficha().entries.map { it.cents }) }
        limpio(); val casa = con(Rec("r", "loan", "Casa", amountCents = 10_000_000, number = 2.5, target = 240.0, date = "2027-01-01")); en(casa, Screen.RecordEdit("loan", "r")) { texto("Amortizar (cuota)"); aguantan(casa, "prestamo-importe" to "5000"); toca("prestamo-anadir"); assertEquals(LoanEvents.EXTRA_PAYMENT to 500_000L, casa.ficha().entries.single().let { it.note to it.cents }) }
    }

    @Test fun huchas() {
        val s = con(); s.update { it.copy(sinkingFunds = (1..6).map { n -> SinkingFund("h$n", "Hucha $n", 60_000, "2027-12-01") }) }; val nueva = arrayOf("hucha-nueva-nombre" to "Reyes", "hucha-nueva-importe" to "300")
        en(s, Screen.SinkingFunds, alto = 700f) {
            val lista = onNode(hasScrollToNodeAction()); fun ve(tag: String) { lista.performScrollToNode(hasTestTag(tag)); waitForIdle() }
            ve("hucha-otra-h1"); escribe("hucha-otra-h1" to "7"); ve("hucha-nueva-crear"); escribe(*nueva); texto("Una sola vez"); cierraYAbre(s); ve("hucha-nueva-crear"); siguen(*nueva)
            // La que no estaba a la vista al bloquearse también conserva lo suyo.
            ve("hucha-otra-h1"); siguen("hucha-otra-h1" to "7"); toca("hucha-apuntar-h1"); assertEquals(listOf(700L), s.data.value.sinkingFunds.first().entries.map { it.cents })
            cierraYAbre(s); ve("hucha-nueva-crear"); siguen(*nueva); toca("hucha-nueva-crear"); s.data.value.sinkingFunds.last().let { assertEquals(Triple("Reyes", 30_000L, 0), Triple(it.label, it.targetCents, it.everyMonths)) }
        }
    }

    @Test fun aMedias() {
        val s = conGasto("a", "b")
        en(s, Screen.SharedSpend) {
            toca("medias-gasto-a"); escribe("medias-persona-a" to "Luis"); texto("Otra cantidad"); escribe("medias-cantidad-a" to "15"); cierraYAbre(s); siguen("medias-persona-a" to "Luis", "medias-cantidad-a" to "15")
            // Abrir otro gasto no borra lo del primero ni lo mezcla.
            toca("medias-gasto-b"); siguen("medias-persona-b" to ""); toca("medias-gasto-a"); siguen("medias-persona-a" to "Luis", "medias-cantidad-a" to "15"); toca("medias-guardar-a"); s.data.value.sharedExpenses.single().let { assertEquals(Triple("a", "Luis", 1_500L), Triple(it.movementId, it.person, it.owedCents)) }
        }
    }

    @Test fun previsionInformeYEstadisticas() {
        val s = conGasto("a"); en(s, Screen.Forecast) { escribe("prevision-saldo" to "120"); toca("prevision-saldo-negativo"); cierraYAbre(s); siguen("prevision-saldo" to "120"); toca("prevision-guardar-saldo"); assertEquals(-12_000L, s.data.value.forecastBalanceCents) }
        en(s, Screen.FinanceReport) { texto("Año entero"); val antes = onAllNodesWithText("${Format.today().year}").fetchSemanticsNodes().size; cierraYAbre(s); assertEquals(antes, onAllNodesWithText("${Format.today().year}").fetchSemanticsNodes().size); assertEquals(0, hay("informe-vista")); texto("Un mes"); toca("informe-pdf"); assertEquals(1, hay("informe-guardar")); cierraYAbre(s); assertEquals(1, hay("informe-guardar")) }
    }

    @Test fun finanzasCategoriaNueva() { val s = con(); en(s, Screen.Finance) { texto("+ Nueva categoría"); aguantan(s, "nombre-categoria" to "Perro"); texto("Crear"); assertEquals(true, "Perro" in s.data.value.expenseCategories()) } }

    @Test fun seguroViajeYMascota() {
        val poliza = con(Rec("r", Insurance.KIND, "Hogar", endDate = "2027-06-01")); en(poliza, Screen.RecordEdit(Insurance.KIND, "r")) { aguantan(poliza, "prima-importe" to "300"); toca("poliza-enlazar"); aguantan(poliza, "poliza-buscar" to "hogar"); toca("prima-apuntar"); assertEquals(listOf<Long?>(30_000), Insurance.premiums(poliza.ficha()).map { it.cents }) }
        limpio(); val viaje = con(TripPlan.withStops(Rec("r", "trip", "Roma", date = "2027-03-01"), listOf(TripStop("p", "2027-03-02", "09:30", "Museo")))); val parada = arrayOf("itinerario-hora" to "10:", "itinerario-que" to "Museo nuevo", "itinerario-lugar" to "Centro")
        en(viaje, Screen.RecordEdit("trip", "r")) {
            escribe("equipaje-nuevo" to "Cargador"); boton("Editar Museo"); aguantan(viaje, *parada); siguen("equipaje-nuevo" to "Cargador"); escribe("itinerario-hora" to "10:00"); toca("itinerario-anadir"); TripPlan.stops(viaje.ficha()).single().let { assertEquals(listOf<String?>("p", "2027-03-02", "10:00", "Museo nuevo", "Centro"), listOf(it.id, it.date, it.time, it.title, it.place)) }
            // La que se está cambiando y se borra por otro lado no vuelve al guardar.
            boton("Editar Museo nuevo"); cierraYAbre(viaje) { viaje.update { d -> d.copy(records = d.records.map { TripPlan.withStops(it, emptyList()) }) } }; siguen("itinerario-que" to ""); assertEquals(1, dice("Añadir parada"))
        }
        limpio(); val perro = con(Rec("r", "pet", "Luna")); en(perro, Screen.RecordEdit("pet", "r")) { aguantan(perro, "mascota-cita-titulo" to "Rabia"); toca("mascota-cita-anadir"); assertEquals("Rabia", PetEvents.list(perro.ficha()).single().title) }
    }

    @Test fun gestionEInventario() {
        val papeleo = con(Rec("r", "errand", "Padrón")); en(papeleo, Screen.RecordEdit("errand", "r")) { aguantan(papeleo, "gestion-historial-texto" to "Llamé"); toca("gestion-historial-anadir"); assertEquals(true, papeleo.ficha().entries.any { it.note == "Llamé" }) }
        limpio(); val caldera = con(InventoryMaint.withList(Rec("r", "inventory", "Caldera"), listOf(Maint("m", "Filtro", every = 6, last = "2026-01-10"))))
        fun m() = InventoryMaint.list(caldera.ficha()).single()
        val campos = arrayOf("mantenimiento-titulo" to "Filtro nuevo", "mantenimiento-cada" to "3", "mantenimiento-nota" to "Pepe")
        en(caldera, Screen.RecordEdit("inventory", "r")) {
            // «Hecho hoy» con el formulario abierto: guardar el resto no lo deshace.
            toca("mantenimiento-editar-0"); aguantan(caldera, *campos); toca("mantenimiento-hecho-0"); siguen(*campos); toca("mantenimiento-guardar"); m().let { assertEquals(listOf<Any?>("m", "Filtro nuevo", 3, "Pepe", hoy, true), listOf(it.id, it.title, it.every, it.note, it.last, hoy in it.history)) }
            toca("mantenimiento-editar-0"); cierraYAbre(caldera) { caldera.update { d -> d.copy(records = d.records.map { InventoryMaint.withList(it, emptyList()) }) } }; siguen("mantenimiento-titulo" to ""); assertEquals(1, dice("Nuevo mantenimiento"))
        }
    }

    /** La app abierta desde ayer: lo que no se ha tocado pasa a hoy; lo que está a medias conserva su día. */
    @Test fun alCambiarDeDia() {
        val ayer = Format.today(); fun manana(si: Boolean) { Format.clock = object : kotlin.time.Clock { override fun now() = kotlin.time.Clock.System.now() + (if (si) 24 else 0).hours } }
        fun prueba(medias: Boolean, s: Store, pantalla: Screen, campo: String, guardar: String, valor: String = "5", antes: SkikoComposeUiTest.() -> Unit = {}, fecha: (Store) -> String?) {
            en(s, pantalla) { antes(); if (medias) escribe(campo to "4"); cierraYAbre(s) { manana(true) }; escribe(campo to valor); toca(guardar); assertEquals((if (medias) ayer else Format.today()).toString(), fecha(s), "$pantalla $medias") }; manana(false); limpio()
        }
        for (medias in listOf(false, true)) {
            prueba(medias, con(), Screen.Receipt, "tique-total", "tique-guardar", antes = { toca("tique-mano") }) { it.gastos().single().date }
            prueba(medias, con().also { s -> s.update { it.copy(splitGroups = listOf(SplitGroup("g", "Piso", listOf("Ana", "Luis")))) } }, Screen.Split, "gasto-importe", "gasto-anadir", antes = { texto("Piso") }) { it.data.value.splitGroups.single().expenses.single().date }
            prueba(medias, con(Rec("r", "subscription", "Luz", amountCents = 1_000, date = "2027-06-01")), Screen.RecordEdit("subscription", "r"), "nuevo-precio", "guardar-precio") { it.ficha().entries.single { e -> e.cents == 500L }.date }
            prueba(medias, con(Rec("r", "debt", "Ana", amountCents = 10_000)), Screen.RecordEdit("debt", "r"), "pago-importe", "pago-apuntar") { it.ficha().entries.single().date }
            prueba(medias, con(Rec("r", "loan", "Casa", amountCents = 10_000_000, number = 2.5, target = 240.0, date = "2027-01-01")), Screen.RecordEdit("loan", "r"), "prestamo-importe", "prestamo-anadir") { it.ficha().entries.single().date }
            prueba(medias, con(Rec("r", "pet", "Luna")), Screen.RecordEdit("pet", "r"), "mascota-cita-titulo", "mascota-cita-anadir") { PetEvents.list(it.ficha()).single().date }
            prueba(medias, con(Rec("r", "errand", "Padrón")), Screen.RecordEdit("errand", "r"), "gestion-historial-texto", "gestion-historial-anadir") { it.ficha().entries.single().date }
        }
        // Un tique de ayer leído hoy conserva su fecha aunque pase el día.
        val s = con(); papel(); Ocr.answer = { "BAR FICTICIO\n${ayer.toString().split('-').reversed().joinToString("/")} 12:00\nTOTAL 9,00" }
        en(s, Screen.Receipt) { toca("tique-foto"); waitUntil(timeoutMillis = 5_000) { hay("tique-total") == 1 }; cierraYAbre(s) { manana(true) }; toca("tique-guardar"); assertEquals(ayer.toString(), s.gastos().single().date) }
        // También si el papel es de hoy y no trae nada más.
        manana(false); limpio(); val t = con(); papel(); Ocr.answer = { "${ayer.toString().split('-').reversed().joinToString("/")} 12:00" }
        en(t, Screen.Receipt) { toca("tique-foto"); waitUntil(timeoutMillis = 5_000) { hay("tique-total") == 1 }; siguen("tique-comercio" to "", "tique-total" to ""); cierraYAbre(t) { manana(true) }; escribe("tique-total" to "9"); toca("tique-guardar"); assertEquals(ayer.toString(), t.gastos().single().date) }
    }

    @Test fun finanzasAlCambiarDeDia() {
        val ayer = Format.today(); fun manana(si: Boolean) { Format.clock = object : kotlin.time.Clock { override fun now() = kotlin.time.Clock.System.now() + (if (si) 24 else 0).hours } }
        for (medias in listOf(false, true)) { limpio(); manana(false); val s = con(); en(s, Screen.Finance) { if (medias) escribe("importe" to "4"); cierraYAbre(s) { manana(true) }; escribe("importe" to "5"); toca("guardar-movimiento"); assertEquals((if (medias) ayer else Format.today()).toString(), s.gastos().single().date) } }
    }

    private class Lector(val pantalla: Screen, val p: String, val campo: String, val leido: String, val texto: String, val otro: Pair<String, String>?)
    private val lectores = listOf(Lector(Screen.Receipt, "tique", "tique-comercio", "tique-total", Ficticios.tique, "tique-total" to "5"), Lector(Screen.Payslip, "nomina", "nomina-titulo", "nomina-neto", FicticiosDiezT.nominaDesglosada, null), Lector(Screen.Cert10T, "diez-t", "diez-t-empresa", "diez-t-anio", FicticiosDiezT.aeat, "diez-t-anio" to "2026"))
    private fun Store.enlazados() = data.value.movements.count { it.source.removePrefix("tique:") in data.value.docs.map { d -> d.id } } + data.value.records.count { it.extra["doc"] != null }
    private fun Store.apuntes() = data.value.movements.size + data.value.records.size
    private fun SkikoComposeUiTest.rellena(l: Lector, t: String) { escribe(l.campo to t); l.otro?.let { escribe(it) } }
    /** Tras guardar: el 10-T enseña su cuadre; los demás ya están en la primera pantalla. */
    private fun SkikoComposeUiTest.alPrincipio(l: Lector) { if (l.p == "diez-t") boton("Volver") }

    /** El papel que acaba de leerse tarde solo es del primer formulario abierto mientras se leía; si puede ser de otro, se pregunta. */
    @Test fun elPapelNoSeEnlazaAOtro() {
        for (l in lectores) { limpio(); val s = con(); papel(); Ocr.hold = true; Ocr.answer = { l.texto }
            en(s, l.pantalla) {
                toca("${l.p}-foto"); toca("${l.p}-mano"); rellena(l, "Uno"); toca("${l.p}-guardar"); alPrincipio(l); toca("${l.p}-mano"); rellena(l, "Dos")
                waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("${l.p}-mensaje") == 1 }; siguen(l.campo to "Dos"); assertEquals(0, hay("${l.p}-quitar-papel"), l.p); toca("${l.p}-guardar"); alPrincipio(l); assertEquals(0 to 2, s.enlazados() to s.apuntes(), l.p)
                // Lo leído se puede revisar cuando se quiera.
                toca("${l.p}-revisar-leido"); assertEquals(true, escrito(l.leido).isNotBlank(), l.p); toca("${l.p}-guardar"); assertEquals(1 to 3, s.enlazados() to s.apuntes(), l.p)
            }
        }
    }

    /** Lo que se guardó a mano mientras se leía no vuelve a abrirse solo; y un papel enlazado por error se puede quitar. */
    @Test fun elPapelSePuedeDejarAparte() {
        for (l in lectores) { limpio(); val s = con(); papel(); Ocr.hold = true; Ocr.answer = { l.texto }
            en(s, l.pantalla) { toca("${l.p}-foto"); toca("${l.p}-mano"); rellena(l, "Uno"); toca("${l.p}-guardar"); if (l.p == "tique") cierraYAbre(s); waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("${l.p}-revisar-leido") == 1 }; assertEquals(0, hay(l.campo), l.p); assertEquals(1, s.apuntes()) }
            limpio(); val t = con(); papel(); Ocr.hold = true
            en(t, l.pantalla) { toca("${l.p}-foto"); toca("${l.p}-mano"); rellena(l, "Uno"); waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("${l.p}-quitar-papel") == 1 }; toca("${l.p}-quitar-papel"); siguen(l.campo to "Uno"); toca("${l.p}-guardar"); assertEquals(0 to 1, t.enlazados() to t.apuntes(), l.p) }
        }
    }

    @Test fun multaConPapelDeOtra() {
        val s = con(Rec("v", "vehicle", "Golf")); papel(); Ocr.hold = true; Ocr.answer = { "NOTIFICACIÓN DE DENUNCIA\nExpediente: 12-345678-9\nImporte: 200,00 €" }; fun multas() = s.data.value.records.filter { it.kind == "fine" }
        en(s, Screen.Vehicle("v", com.allthis.ios.ui.VEHICLE_TAB_FINES)) {
            toca("multa-foto"); toca("multa-mano"); escribe("multa-concepto" to "Uno"); toca("multa-guardar"); waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("multa-revisar-leido") == 1 }; assertEquals(0, hay("multa-form")); toca("multa-mano"); escribe("multa-concepto" to "Dos"); toca("multa-guardar")
            assertEquals(0, multas().count { it.extra["doc"] != null }); toca("multa-revisar-leido"); siguen("multa-importe" to "200,00"); toca("multa-guardar"); assertEquals(1 to 3, multas().count { it.extra["doc"] != null } to multas().size)
        }
    }

    /** El 10-T que se está cambiando y se borra no se vuelve a crear; si cambia, lo no tocado pasa a lo nuevo. */
    @Test fun certificadoCambiadoEnOtroSitio() {
        val s = con(Rec("c", "cert10t", "2026 · Taller", extra = mapOf("year" to "2026", "company" to "Taller", "doc" to "d")))
        fun cambia(f: (Rec) -> Rec) = s.update { d -> d.copy(records = d.records.map(f)) }
        en(s, Screen.Cert10T) {
            toca("diez-t-editar-c"); escribe("diez-t-empresa" to "Taller Sur"); cierraYAbre(s) { cambia { it.copy(note = "Nueva", extra = it.extra + ("year" to "2025")) } }; siguen("diez-t-empresa" to "Taller Sur", "diez-t-nota" to "Nueva", "diez-t-anio" to "2025"); toca("diez-t-guardar"); s.ficha().let { assertEquals(listOf<String?>("c", "Taller Sur", "Nueva", "d"), listOf(it.id, it.extra["company"], it.note, it.extra["doc"])) }
            toca("diez-t-editar"); cierraYAbre(s) { s.update { it.copy(records = emptyList()) } }; assertEquals(0, hay("diez-t-guardar")); assertEquals(1, hay("diez-t-mensaje")); assertEquals(0, s.data.value.records.size)
        }
    }

    /** El papel que llega mientras se cambia un 10-T guardado no se le engancha. */
    @Test fun elPapelNoEsDelCertificadoQueSeCambia() {
        val s = con(Rec("c", "cert10t", "2026 · Taller", extra = mapOf("year" to "2026", "company" to "Taller"))); papel(); Ocr.hold = true; Ocr.answer = { FicticiosDiezT.aeat }
        en(s, Screen.Cert10T) { toca("diez-t-foto"); toca("diez-t-editar-c"); escribe("diez-t-empresa" to "Taller Sur"); waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("diez-t-mensaje") == 1 }; siguen("diez-t-empresa" to "Taller Sur"); toca("diez-t-guardar"); assertEquals(null, s.ficha().extra["doc"]); boton("Volver"); assertEquals(1, hay("diez-t-revisar-leido")) }
    }

    /** El mismo archivo ya se estaba leyendo en Documentos: aquí se espera a que acabe, aunque mientras tanto se bloquee. */
    @Test fun elPapelQueYaSeEstabaLeyendo() {
        val s = con(); papel(); Ocr.hold = true; Ocr.answer = { Ficticios.tique }
        val doc = kotlinx.coroutines.runBlocking { com.allthis.ios.data.Docs.import(s, FileIo.readBytes("/tmp/papel-ficticio.jpg"), "papel.jpg", com.allthis.ios.data.DocSource.FILE) as com.allthis.ios.data.Docs.Imported.Added }.doc; com.allthis.ios.data.Docs.runOcr(s, doc.id) {}
        en(s, Screen.Receipt) { toca("tique-foto"); assertEquals(1, hay("tique-leyendo")); cierraYAbre(s) { Ocr.release() }; waitUntil(timeoutMillis = 5_000) { hay("tique-total") == 1 }; siguen("tique-total" to "14,29"); assertEquals(1, s.data.value.docs.size) }
    }

    @Test fun nominaConRetencionCero() { val s = con(); en(s, Screen.Payslip) { toca("nomina-mano"); escribe("nomina-titulo" to "Julio 2027", "nomina-irpf" to "0,00", "nomina-neto" to "900"); toca("nomina-guardar"); assertEquals("0", s.ficha().extra["irpf"]) } }

    /** Un papel pedido para leer que no llegó a abrirse (estaba bloqueado) no aparece otro día. */
    @Test fun loQueNoSeRecogioSeOlvida() {
        val s = con(); SharedHandoff.putPayslipDoc("d"); SharedHandoff.putCertDoc("d"); SharedHandoff.putCsv("x")
        en(s, Screen.Finance) { assertEquals(listOf<String?>(null, null, null), listOf(SharedHandoff.takePayslipDoc(), SharedHandoff.takeCertDoc(), SharedHandoff.takeCsv())) }
    }

    @Test fun saldoGuardadoEnOtroSitio() {
        val s = con(); s.update { it.copy(forecastBalanceCents = 50_000, forecastBalanceDate = hoy, forecastBalanceAt = 1) }; fun saldo(c: Long) = s.update { it.copy(forecastBalanceCents = c) }
        en(s, Screen.Forecast) {
            cierraYAbre(s) { saldo(-80_000) }; siguen("prevision-saldo" to "800,00"); assertEquals(1, dice("(−): sí")); escribe("prevision-saldo" to "120"); cierraYAbre(s) { saldo(70_000) }; siguen("prevision-saldo" to "120"); toca("prevision-saldo-negativo"); toca("prevision-guardar-saldo"); assertEquals(12_000L, s.data.value.forecastBalanceCents)
            // Guardado, vuelve a ir con lo guardado; el saldo del extracto es de otro día y no se copia al campo de hoy.
            cierraYAbre(s) { saldo(90_000) }; siguen("prevision-saldo" to "900,00"); toca("prevision-quitar-saldo"); siguen("prevision-saldo" to ""); s.update { it.copy(csvBalance = com.allthis.ios.data.CsvBalance(hoy, 33_000)) }; waitForIdle(); toca("prevision-usar-extracto"); assertEquals(33_000L, s.data.value.forecastBalanceCents); siguen("prevision-saldo" to "")
        }
    }

    @Test fun elPdfDelInformeEsElQueSeVe() { val s = conGasto("a"); en(s, Screen.FinanceReport) { boton("Mes siguiente"); toca("informe-pdf"); assertEquals(1, hay("informe-guardar")); cierraYAbre(s) { s.update { d -> d.copy(movements = d.movements + Movement("z", 9_900, false, "Ocio", "Otra", hoy, 2)) } }; assertEquals(0, hay("informe-guardar")); assertEquals(1, dice("crea el PDF otra vez")) } }

    /** Corregir un gasto antiguo no deja su fecha puesta para el siguiente. */
    @Test fun elGastoSiguienteEsDeHoy() {
        val s = con(); val antes = hoy.dropLast(2) + "01"; s.update { it.copy(movements = listOf(Movement("a", 4_000, false, "Ocio", "Vieja", antes, 1))) }
        en(s, Screen.Finance) { toca("movimiento-a"); escribe("importe" to "41"); toca("guardar-movimiento"); escribe("importe" to "5"); toca("guardar-movimiento"); assertEquals(mapOf(4_100L to antes, 500L to hoy), s.gastos().associate { it.cents to it.date }) }
    }

    /** Lo cambiado en otra ficha no se pisa con lo que había al empezar a editar. */
    @Test fun paradaYMantenimientoCambiadosEnOtroSitio() {
        val viaje = con(TripPlan.withStops(Rec("r", "trip", "Roma", date = "2027-03-01"), listOf(TripStop("p", "2027-03-02", "09:30", "Museo")))); fun p() = TripPlan.stops(viaje.ficha()).single()
        en(viaje, Screen.RecordEdit("trip", "r")) { boton("Editar Museo"); escribe("itinerario-lugar" to "Centro"); viaje.update { d -> d.copy(records = d.records.map { TripPlan.withStops(it, listOf(TripStop("p", "2027-03-05", "12:00", "Museo", "Norte", "Entradas"))) }) }; waitForIdle(); toca("itinerario-anadir"); assertEquals(TripStop("p", "2027-03-05", "12:00", "Museo", "Centro", "Entradas"), p()) }
        limpio(); val casa = con(InventoryMaint.withList(Rec("r", "inventory", "Caldera"), listOf(Maint("m", "Filtro", every = 6, unit = "Meses")))); fun m() = InventoryMaint.list(casa.ficha()).single()
        en(casa, Screen.RecordEdit("inventory", "r")) { toca("mantenimiento-editar-0"); escribe("mantenimiento-titulo" to "Filtro nuevo"); casa.update { d -> d.copy(records = d.records.map { InventoryMaint.withList(it, listOf(Maint("m", "Filtro", every = 12, unit = "Días", last = "2026-02-01", notify = false, note = "Pepe"))) }) }; waitForIdle(); toca("mantenimiento-guardar"); m().let { assertEquals(listOf<Any?>("Filtro nuevo", 12, "Días", "2026-02-01", false, "Pepe"), listOf(it.title, it.every, it.unit, it.last, it.notify, it.note)) } }
    }

    /** Sin ningún bloqueo: la pantalla se quedó abierta de ayer y al volver a la app lo que no se ha tocado es de hoy. */
    @Test fun otroDiaSinBloqueo() {
        fun manana(si: Boolean) { Format.clock = object : kotlin.time.Clock { override fun now() = kotlin.time.Clock.System.now() + (if (si) 24 else 0).hours } }
        fun prueba(s: Store, pantalla: Screen, campo: String, guardar: String, fecha: (Store) -> String?) { en(s, pantalla) { manana(true); runOnIdle { Biometrics.foreground!!() }; waitForIdle(); s.data.value.lockedNodes.forEach(NodeLock::unlock); waitForIdle(); escribe(campo to "5"); toca(guardar); assertEquals(Format.today().toString(), fecha(s), "$pantalla") }; manana(false); limpio() }
        prueba(con(), Screen.Finance, "importe", "guardar-movimiento") { it.gastos().single().date }
        prueba(con(Rec("r", "debt", "Ana", amountCents = 10_000)), Screen.RecordEdit("debt", "r"), "pago-importe", "pago-apuntar") { it.ficha().entries.single().date }
        prueba(con(Rec("r", "errand", "Padrón")), Screen.RecordEdit("errand", "r"), "gestion-historial-texto", "gestion-historial-anadir") { it.ficha().entries.single().date }
        prueba(con(Rec("v", "vehicle", "Golf")), Screen.Vehicle("v", 3), "otro-gasto-importe", "otro-gasto-guardar") { it.ficha().entries.single().date }
    }

    @Test fun primaConOtroVencimiento() {
        val s = con(Rec("r", Insurance.KIND, "Hogar", endDate = "2027-06-01")); en(s, Screen.RecordEdit(Insurance.KIND, "r")) { cierraYAbre(s) { s.update { d -> d.copy(records = d.records.map { it.copy(endDate = "2027-09-01") }) } }; escribe("prima-importe" to "300"); toca("prima-apuntar"); assertEquals("2026-09-01", Insurance.premiums(s.ficha()).single().date) }
    }

    /** Una foto que tarda en llegar de iCloud cuenta desde que se elige: lo que se guarda a mano mientras tanto no se apunta otra vez solo. */
    @Test fun laFotoQueTardaEnLlegar() {
        for (l in lectores) for (antes in listOf(true, false)) { limpio(); val s = con(); papel(); Ocr.hold = true; Ocr.answer = { l.texto }
            var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }
            try { en(s, l.pantalla) {
                toca("${l.p}-foto"); assertEquals(1, hay("${l.p}-esperando")); toca("${l.p}-mano"); rellena(l, "Uno"); if (!antes) { runOnIdle { llega!!() }; waitForIdle() }; toca("${l.p}-guardar"); if (antes) { runOnIdle { llega!!() }; waitForIdle() }
                waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("${l.p}-revisar-leido") == 1 }; assertEquals(0, hay(l.campo), l.p); assertEquals(1, s.apuntes())
            } } finally { Device.slowPhoto = null }
        }
    }

    /** Salir sin guardar el formulario al que se enlazó el papel no pierde lo leído. */
    @Test fun descartarLoEscritoDejaRevisarLoLeido() {
        for (l in lectores) { limpio(); val s = con(); papel(); Ocr.hold = true; Ocr.answer = { l.texto }
            en(s, l.pantalla) { toca("${l.p}-foto"); toca("${l.p}-mano"); rellena(l, "Uno"); waitUntil(timeoutMillis = 5_000) { Ocr.release(); hay("${l.p}-quitar-papel") == 1 }; boton("Volver"); toca("${l.p}-revisar-leido"); assertEquals(true, escrito(l.leido).isNotBlank(), l.p); assertEquals(false, escrito(l.campo) == "Uno", l.p) }
        }
    }

    /** A las doce con la app delante, sin salir de ella. */
    @Test fun medianocheConLaAppAbierta() {
        val s = con(); en(s, Screen.Finance) { Format.clock = object : kotlin.time.Clock { override fun now() = kotlin.time.Clock.System.now() + 24.hours }; mainClock.advanceTimeBy(61_000); waitForIdle(); escribe("importe" to "5"); toca("guardar-movimiento"); assertEquals(Format.today().toString(), s.gastos().single().date) }
    }
}
