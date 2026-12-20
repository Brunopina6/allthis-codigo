package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Rec
import com.allthis.ios.data.SplitGroup
import com.allthis.ios.data.Store
import com.allthis.ios.ui.LocalTestSafeArea
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Formularios dentro de una tarjeta (Garaje, Trabajo, Finanzas y las fichas de Registros): en 320 puntos, con letra al 150 % y el teclado
 * puesto, se toca el campo, se escribe y se guarda sin desplazar nada.
 */
class FormulariosTarjetaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-tarjeta").toFile().path) }

    private val hoy = Format.today().toString()
    private val coche = Rec("v1", "vehicle", "Coche", number = 1_000.0)
    private var abajo by mutableStateOf(0)
    private var letra by mutableStateOf(1f)
    private lateinit var s: Store

    private fun abrir(screen: Screen, datos: (AppData) -> AppData) {
        s = Store(); s.update(datos)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, letra), LocalTestSafeArea provides WindowInsets(0, 20, 0, abajo)) {
                Box(Modifier.testTag("raiz").requiredSize(320.dp, 568.dp)) { AllThisIosApp(s, screen) }
            }
        }
        letra = 1.5f; rule.waitForIdle()
    }

    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun nodo(tag: String): SemanticsNodeInteraction {
        if (!hay(tag)) rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasTestTag(tag))
        return rule.onNodeWithTag(tag)
    }
    private fun tocar(tag: String) { nodo(tag).performScrollTo().performClick(); rule.waitForIdle() }

    /** Dentro de la pantalla, entero y por encima del teclado. */
    private fun entero(tag: String, que: String, hueco: Int = 1) {
        val b = rule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
        val raiz = rule.onNodeWithTag("raiz").fetchSemanticsNode().boundsInRoot
        assertTrue(b.boundsInRoot.bottom <= raiz.top + 568 - abajo + 1f && b.boundsInRoot.height >= b.size.height - hueco && b.size.height >= 43, "$que: ${b.boundsInRoot} de ${b.size}")
    }

    /** Toca [campo], sale el teclado, escribe y guarda con el botón que se ve: el fijo del pie o, si cabe, el de la tarjeta. */
    private fun escribirYGuardar(campo: String, texto: String, boton: String, cambiar: Boolean = false, hueco: Int = 1, guardado: (AppData) -> Boolean) {
        nodo(campo).performScrollTo().performClick(); abajo = 260; rule.waitForIdle()
        rule.onNodeWithTag(campo).assertIsFocused().let { if (cambiar) it.performTextReplacement(texto) else it.performTextInput(texto) }
        rule.waitForIdle()
        val fijo = hay("guardar-tarjeta")
        foto(campo)
        entero(if (fijo) "guardar-tarjeta" else boton, "$campo: botón")
        entero(campo, "$campo: el campo en el que se escribe", hueco)
        assertTrue(!guardado(s.data.value), "nada antes de pulsar")
        rule.onNodeWithTag(if (fijo) "guardar-tarjeta" else boton).performClick(); rule.waitForIdle()
        assertTrue(guardado(s.data.value), "$campo: no se ha guardado")
    }
    private fun foto(n: String) {
        val dir = System.getProperty("allthis.capturas.dir") ?: return
        File(dir).mkdirs(); File(dir, "tarjeta-$n.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(rule.onNodeWithTag("raiz").captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
    }

    // ---------- Garaje ----------

    private fun garaje(tab: Int) = abrir(Screen.Vehicle("v1", tab)) { it.copy(records = listOf(coche)) }
    @Test fun fichaDelVehiculo() { garaje(0); escribirYGuardar("vehiculo-nombre", " rojo", "vehiculo-guardar") { d -> d.records.single().title.contains("rojo") } }
    @Test fun mantenimientoNuevo() { garaje(1); escribirYGuardar("mant-ultima-km", "900", "mant-anadir", cambiar = true) { it.maintenance.singleOrNull()?.lastKm == 900.0 } }
    @Test fun repostaje() { garaje(2); escribirYGuardar("repostaje-importe", "50", "repostaje-guardar") { d -> d.records.any { it.kind == "refuel" && it.amountCents == 5_000L } } }
    @Test fun otroGastoDelCoche() { garaje(3); escribirYGuardar("otro-gasto-importe", "12", "otro-gasto-guardar") { d -> d.records.single().entries.any { it.cents == 1_200L } } }

    /** Al guardar, la tarjeta se encoge: su principio, con lo guardado, sigue en pantalla. */
    private fun alaVista(tag: String) {
        val b = rule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
        val raiz = rule.onNodeWithTag("raiz").fetchSemanticsNode().boundsInRoot
        assertTrue(b.boundsInRoot.top == b.positionInRoot.y && b.positionInRoot.y < raiz.top + 568 - abajo, "$tag: empieza en ${b.positionInRoot.y}, se ve ${b.boundsInRoot}")
    }
    private fun conAceite() = abrir(Screen.Vehicle("v1", 1)) { it.copy(records = listOf(coche), maintenance = listOf(com.allthis.ios.data.Maintenance("m1", "v1", "ACEITE", lastDate = hoy, lastKm = 900.0, everyMonths = 12))) }
    @Test fun mantenimientoHecho() {
        conAceite(); tocar("mant-hecho"); escribirYGuardar("mant-coste", "30", "mant-guardar") { it.maintenance.single().lastKm == 1_000.0 }
        alaVista("mant-ACEITE"); foto("mant-guardado")
    }
    @Test fun mantenimientoEditado() {
        conAceite(); tocar("mant-editar-ACEITE"); escribirYGuardar("mant-editar-km", "15000", "mant-editar-guardar") { it.maintenance.single().everyKm == 15_000.0 }
        alaVista("mant-ACEITE")
    }
    @Test fun multaNuevaYSuPago() {
        garaje(com.allthis.ios.ui.VEHICLE_TAB_FINES); tocar("multa-mano")
        escribirYGuardar("multa-importe", "100", "multa-guardar") { d -> d.records.any { it.kind == "fine" && it.amountCents == 10_000L } }
        val id = s.data.value.records.single { it.kind == "fine" }.id
        alaVista("multa-$id"); foto("multa-guardada")
        abajo = 0; rule.waitForIdle(); tocar("multa-pagada-$id")
        escribirYGuardar("multa-pago-importe-$id", "50", "multa-pagar-$id", cambiar = true) { d -> d.records.single { it.id == id }.status == com.allthis.ios.data.Fines.PAID }
        alaVista("multa-$id")
    }

    // ---------- Trabajo ----------

    private fun trabajo() = abrir(Screen.Work) { it.copy(jobs = listOf(Job("j1", "Prueba"))) }
    @Test fun empleoNuevo() { abrir(Screen.Work) { it }; escribirYGuardar("empleo-nombre", "Taller", "empleo-guardar") { d -> d.jobs.any { it.name == "Taller" } } }
    @Test fun horasDelDia() { trabajo(); escribirYGuardar("turno-horas", "8", "turno-guardar") { it.workShifts.size == 1 } }
    @Test fun plusNuevo() {
        trabajo(); tocar("plus-nuevo"); nodo("plus-nombre").performTextInput("Noche")
        escribirYGuardar("plus-importe", "2", "plus-guardar") { d -> d.jobs.single().pluses.any { it.name == "Noche" } }
        alaVista("pluses"); foto("plus-guardado")
    }
    @Test fun turnoTipo() {
        trabajo(); nodo("turno-tipo-guardar").assertIsNotEnabled(); nodo("turno-tipo-entrada").performTextInput("6:00"); nodo("turno-tipo-salida").performTextInput("14:00")
        escribirYGuardar("turno-tipo-nombre", "Mañana", "turno-tipo-guardar") { d -> d.shiftTypes.any { it.name == "Mañana" } }
    }

    @Test fun cuadranteQueSeRepite() {
        abrir(Screen.Work) { it.copy(jobs = listOf(Job("j1", "Prueba")), shiftTypes = listOf(com.allthis.ios.data.ShiftType("m", "j1", "Mañana", 360, 840, 0))) }
        tocar("cuadrante-abrir"); nodo("cuadrante-patron").performTextInput("2M 2L")
        for (f in listOf("cuadrante-desde", "cuadrante-hasta")) { tocar(f); rule.onNode(androidx.compose.ui.test.hasText("Aceptar")).performClick(); rule.waitForIdle() }
        // Quedan fuera 2 px del margen vacío de encima de la etiqueta; el campo se ve entero (captura revisada).
        escribirYGuardar("cuadrante-patron", "2M 2L", "cuadrante-apuntar", cambiar = true, hueco = 2) { it.workShifts.singleOrNull()?.date == hoy }
    }

    // ---------- Finanzas ----------

    @Test fun gastoRapido() { abrir(Screen.Incoming(com.allthis.ios.data.Incoming.Expense(null, "Bar"))) { it }; escribirYGuardar("gasto-importe", "7", "gasto-guardar") { d -> d.movements.any { it.cents == 700L } } }
    @Test fun gastoDeUnGrupo() {
        abrir(Screen.Split) { it.copy(splitGroups = listOf(SplitGroup("g", "Piso", listOf("Ana", "Luis")))) }
        rule.onNode(androidx.compose.ui.test.hasText("Piso")).performClick()
        escribirYGuardar("gasto-importe", "9", "gasto-anadir") { d -> d.splitGroups.single().expenses.any { it.cents == 900L } }
    }
    @Test fun grupoNuevo() {
        abrir(Screen.Split) { it }; nodo("grupo-nombre").performTextInput("Piso")
        escribirYGuardar("grupo-personas", "Ana, Luis", "grupo-crear") { d -> d.splitGroups.singleOrNull()?.name == "Piso" }
    }
    @Test fun huchaNueva() {
        abrir(Screen.SinkingFunds) { it }; nodo("hucha-nueva-nombre").performTextInput("Reyes")
        escribirYGuardar("hucha-nueva-importe", "300", "hucha-nueva-crear") { d -> d.sinkingFunds.size == 1 }
    }
    @Test fun gastoAMedias() {
        abrir(Screen.SharedSpend) { it.copy(movements = listOf(Movement("m1", 2_000, false, "Otros", "Cena", date = hoy, createdAt = 1))) }
        tocar("medias-gasto-m1"); escribirYGuardar("medias-persona-m1", "Ana", "medias-guardar-m1") { it.sharedExpenses.size == 1 }
    }

    // ---------- Fichas de Registros: el botón de la tarjeta ocupa el sitio del «Guardar» de la ficha ----------

    private fun ficha(r: Rec) = abrir(Screen.RecordEdit(r.kind, r.id)) { it.copy(records = listOf(r)) }
    @Test fun paradaDelViaje() { ficha(Rec("t1", "trip", "Playa", date = hoy)); escribirYGuardar("itinerario-que", "Museo", "itinerario-anadir") { d -> com.allthis.ios.data.TripPlan.stops(d.records.single()).any { it.title == "Museo" } } }
    @Test fun citaDeLaMascota() { ficha(Rec("p1", "pet", "Luna")); escribirYGuardar("mascota-cita-titulo", "Rabia", "mascota-cita-anadir") { d -> com.allthis.ios.data.PetEvents.list(d.records.single()).any { it.title == "Rabia" } } }
    @Test fun historialDeLaGestion() { ficha(Rec("e1", "errand", "Padrón")); escribirYGuardar("gestion-historial-texto", "Llamé", "gestion-historial-anadir") { d -> "Llamé" in d.records.single().toString() } }

    @Test fun pagoDeUnaDeuda() { ficha(Rec("d1", "debt", "Ana", amountCents = 10_000)); escribirYGuardar("pago-importe", "20", "pago-apuntar") { d -> d.records.single().entries.any { it.cents == 2_000L } } }
    @Test fun amortizacionDelPrestamo() {
        ficha(Rec("l1", "loan", "Hipoteca", amountCents = 10_000_000, date = hoy, number = 3.0, target = 120.0))
        // Los dos botones, el de la tarjeta y el del pie, obedecen a lo mismo.
        nodo("prestamo-anadir").assertIsNotEnabled()
        escribirYGuardar("prestamo-importe", "500", "prestamo-anadir") { d -> d.records.single().entries.any { it.cents == 50_000L } }
        nodo("prestamo-anadir").assertIsNotEnabled()
    }
    @Test fun mantenimientoDelInventario() { ficha(Rec("i1", "inventory", "Caldera")); escribirYGuardar("mantenimiento-titulo", "Revisión", "mantenimiento-guardar") { d -> "Revisión" in d.records.single().toString() } }

    /** Mientras se escribe en la tarjeta no hay dos «Guardar» a la vez, y al dejarla vuelve el de la ficha. */
    @Test fun nuncaHayDosBarras() {
        ficha(Rec("p1", "pet", "Luna")); assertTrue(hay("guardar-registro")); assertTrue(!hay("guardar-tarjeta"))
        nodo("mascota-cita-titulo").performScrollTo().performClick(); abajo = 260; rule.waitForIdle()
        assertEquals(hay("guardar-tarjeta"), !hay("guardar-registro"))
        assertTrue(hay("guardar-tarjeta"), "el botón de la tarjeta no cabe con el teclado")
        nodo("campo-title").performScrollTo().performClick(); rule.waitForIdle()
        assertTrue(hay("guardar-registro")); assertTrue(!hay("guardar-tarjeta"))
    }

    /** Sin escribir en la tarjeta, o si su botón se ve entero, no aparece nada nuevo. */
    @Test fun sinEscribirNoSaleLaBarra() {
        garaje(3); assertTrue(!hay("guardar-tarjeta"))
        letra = 1f; nodo("otro-gasto-importe").performScrollTo().performClick(); nodo("otro-gasto-guardar").performScrollTo(); rule.waitForIdle()
        assertTrue(!hay("guardar-tarjeta"))
    }

    /** Con un número mal escrito, el botón fijo no deja guardar y dice por qué. */
    @Test fun elBotonFijoDiceQueCorregir() {
        garaje(0); nodo("vehiculo-km").performScrollTo().performClick(); abajo = 260; rule.waitForIdle()
        rule.onNodeWithTag("vehiculo-km").performTextReplacement("12a"); rule.waitForIdle()
        rule.onNodeWithTag("guardar-tarjeta").performClick(); rule.waitForIdle()
        assertEquals(1_000.0, s.data.value.records.single().number)
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("Corrige los números", substring = true)).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag("vehiculo-km").performTextReplacement("1200"); rule.waitForIdle()
        rule.onNodeWithTag("guardar-tarjeta").performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle()
        assertEquals(1_200.0, s.data.value.records.single().number)
    }
}
