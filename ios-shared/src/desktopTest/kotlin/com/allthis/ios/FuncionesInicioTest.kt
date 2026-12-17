package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.DeletedItems
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Electricity
import com.allthis.ios.data.ElectricityCache
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.Net
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Previews
import com.allthis.ios.data.Recent
import com.allthis.ios.data.RecentRef
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.RescheduleReport
import com.allthis.ios.data.SafetyCheck
import com.allthis.ios.data.SecurityProbe
import com.allthis.ios.data.ShakeBridge
import com.allthis.ios.data.Store
import com.allthis.ios.data.SummaryKind
import com.allthis.ios.data.SummarySection
import com.allthis.ios.data.TrashKind
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.addDemo
import com.allthis.ios.data.purgeTrashed
import com.allthis.ios.data.removeDemo
import com.allthis.ios.data.setLightNotify
import com.allthis.ios.data.setLightOn
import com.allthis.ios.data.restoreTrashed
import com.allthis.ios.data.stripDocLocations
import com.allthis.ios.data.touchRecent
import com.allthis.ios.data.undoLastDeletion
import com.allthis.ios.ui.SettingsAnchor
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Funciones nuevas del Inicio, el buscador, Ajustes y la seguridad (9-dic): deshacer al borrar y «Eliminados recientemente»,
 * «Ir a» en el buscador, precio de la luz (PVPC con una respuesta real de REE), «Seguir donde lo dejaste» y el chequeo de seguridad.
 * También el arreglo de «Reprogramar todos los avisos» (contaba lo planeado, no lo que iOS acepta).
 */
class FuncionesInicioTest {
    @get:Rule val rule = createComposeRule()

    /** Respuesta real de apidatos.ree.es para el 8-dic-2026 (PVPC id 1001, 24 horas, €/MWh). */
    private val reeJson: String = javaClass.getResource("/ree-pvpc-2026-12-08.json")!!.readText()
    private val dia = LocalDate(2026, 12, 8)
    private val originalSource = Electricity.source

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-inicio").toFile().path)
        UndoCenter.reset(); Electricity.resetStatus(); SecurityProbe.reset(); NodeLock.lockAll()
        Notifier.permissionState = true; Notifier.granted = true
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        BackupFiles.lastShared = null
        Net.fake = { null }
        SettingsAnchor.target = null
        com.allthis.ios.ui.SearchMemory.clear()
    }

    @After fun deshacer() {
        Electricity.source = originalSource
        Net.fake = null
        Notifier.permissionState = true
        Biometrics.succeed = true
        SecurityProbe.reset()
        FileIo.fake.clear()
    }

    private fun abrir(store: Store, start: Screen = Screen.Home) {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
    }

    private fun bajarHasta(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    // ───────────── Pendiente: «Reprogramar todos los avisos» ─────────────

    @Test fun mensajeDeReprogramarCuentaLoQueAceptaIos() {
        assertEquals("No hay avisos que programar.", RescheduleReport.message(0, 0, 0, true))
        assertTrue(RescheduleReport.message(3, 0, 3, false).contains("no tiene permiso"))
        assertEquals("iOS ha aceptado 2 de 3 avisos; 1 no se pudieron programar.", RescheduleReport.message(3, 2, 1, true))
        assertEquals("1 aviso programado de nuevo (comprobado con iOS).", RescheduleReport.message(1, 1, 0, true))
    }

    @Test fun reprogramarSinPermisoNoDiceQueSeProgramaron() {
        val store = Store()
        store.update { it.copy(dailyOn = true) }
        store.addTask("Pagar el seguro", Format.today().toString())
        assertTrue(ReminderPlan.plan(store.data.value, Format.nowLocal()).isNotEmpty())
        Notifier.permissionState = false
        abrir(store, Screen.Diagnostics)
        bajarHasta("reprogramar-avisos")
        rule.onNodeWithTag("reprogramar-avisos").performClick()
        rule.waitForIdle()
        bajarHasta("reprogramar-mensaje")
        val texto = rule.onNodeWithTag("reprogramar-mensaje").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString()
        assertFalse(texto.contains("programados de nuevo"), texto)
        assertTrue(texto.contains("no ha aceptado ninguno"), texto)
        // Con permiso, sí (y lo dice comprobado).
        Notifier.permissionState = true
        rule.onNodeWithTag("reprogramar-avisos").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("programados de nuevo (comprobado con iOS).", substring = true).assertExists()
    }

    // ───────────── 1. Deshacer al borrar y «Eliminados recientemente» ─────────────

    @Test fun borrarGuardaEnLaPapeleraYRecuperarLoDevuelve() {
        val store = Store()
        val id = store.saveNote(null, "Piso", "Llamar a la inmobiliaria")
        store.deleteNote(id)
        val d = store.data.value
        assertTrue(d.notes.isEmpty())
        val t = d.trash.single()
        assertEquals(TrashKind.NOTE, t.kind); assertEquals("Piso", t.label); assertEquals("mind.notes", t.node)
        assertEquals("Nota borrada", UndoCenter.notice.value?.text)
        assertTrue(store.restoreTrashed(t.id))
        assertEquals("Piso", store.data.value.notes.single().title)
        assertTrue(store.data.value.trash.isEmpty())
        assertEquals("Nota recuperada", UndoCenter.notice.value?.text)
        // Recuperar dos veces no duplica nada.
        assertFalse(store.restoreTrashed(t.id))
        assertEquals(1, store.data.value.notes.size)
    }

    @Test fun cadaTipoVuelveASuSitio() {
        val store = Store()
        store.addTask("Tarea", null); store.addMovement(1_250, false, "Ocio", "Cine", "2026-12-01")
        store.addShopping("Pan", "")
        store.saveEvent(null, "Viaje", "2027-01-10")
        val recId = store.saveRec(Rec("", "med", "Ibuprofeno"))
        val d0 = store.data.value
        store.deleteTask(d0.tasks.single().id); store.deleteMovement(d0.movements.single().id)
        store.deleteShopping(d0.shopping.single().id); store.deleteEvent(d0.events.single().id); store.deleteRec(recId)
        val d1 = store.data.value
        assertTrue(d1.tasks.isEmpty() && d1.movements.isEmpty() && d1.shopping.isEmpty() && d1.events.isEmpty() && d1.records.isEmpty())
        assertEquals(5, d1.trash.size)
        // Los registros de salud no enseñan su título en la papelera.
        assertEquals("Registro de salud", DeletedItems.shownLabel(d1.trash.first { it.kind == TrashKind.REC }))
        d1.trash.forEach { assertTrue(store.restoreTrashed(it.id)) }
        val d2 = store.data.value
        assertEquals(d0.tasks, d2.tasks); assertEquals(d0.movements, d2.movements); assertEquals(d0.shopping, d2.shopping)
        assertEquals(d0.events, d2.events); assertEquals(d0.records, d2.records)
    }

    @Test fun laFotoDeUnaCuentaAtrasSoloSeBorraAlBorrarDefinitivamente() {
        val store = Store()
        store.saveEvent(null, "Boda", "2027-05-01")
        val ev = store.data.value.events.single()
        store.update { d -> d.copy(events = d.events.map { it.copy(photo = "Fotos/boda.jpg") }) }
        Device.deleted.clear()
        store.deleteEvent(ev.id)
        assertFalse("Fotos/boda.jpg" in Device.deleted)
        store.purgeTrashed(store.data.value.trash.single().id)
        assertTrue("Fotos/boda.jpg" in Device.deleted)
        assertTrue(store.data.value.trash.isEmpty())
    }

    @Test fun loBorradoDeUnaSeccionProtegidaNoSeVe() {
        val store = Store()
        store.deleteNote(store.saveNote(null, "Secreto", "x"))
        val d = store.data.value
        assertTrue(NodeLock.mask(d, setOf("mind.notes")).trash.isEmpty())
        assertEquals(1, NodeLock.mask(d, emptySet()).trash.size)
    }

    @Test fun barraDeDeshacerYAgitarElIphone() {
        val store = Store()
        store.saveNote(null, "Piso", "x")
        abrir(store, Screen.Notes)
        rule.onNodeWithText("Piso").performClick()
        rule.onNodeWithContentDescription("Borrar nota").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.isEmpty())
        rule.onNodeWithTag("barra-deshacer").assertIsDisplayed()
        rule.onNodeWithText("Nota borrada").assertExists()
        rule.onNodeWithTag("deshacer").performClick()
        rule.waitForIdle()
        assertEquals("Piso", store.data.value.notes.single().title)
        rule.onNodeWithText("Nota recuperada").assertExists()
        // Agitar el iPhone devuelve lo último borrado.
        rule.onNodeWithText("Piso").performClick()
        rule.onNodeWithContentDescription("Borrar nota").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.isEmpty())
        ShakeBridge.shaken()
        rule.waitForIdle()
        assertEquals("Piso", store.data.value.notes.single().title)
        // Sin nada que deshacer, lo dice y no cambia nada.
        ShakeBridge.shaken()
        rule.waitForIdle()
        rule.onNodeWithText("No hay nada borrado que deshacer.").assertExists()
        assertEquals(1, store.data.value.notes.size)
    }

    @Test fun laBarraSeVaSola() {
        val store = Store()
        store.saveNote(null, "Piso", "x")
        rule.mainClock.autoAdvance = false
        abrir(store, Screen.Notes)
        rule.onNodeWithText("Piso").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithContentDescription("Borrar nota").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag("barra-deshacer").assertExists()
        rule.mainClock.advanceTimeBy(UndoCenter.SECONDS * 1000L + 500)
        rule.onNodeWithTag("barra-deshacer").assertDoesNotExist()
        // Lo borrado sigue en la papelera.
        assertEquals(1, store.data.value.trash.size)
    }

    @Test fun pantallaDeEliminadosRecientemente() {
        val store = Store()
        store.addTask("Renovar DNI", null); store.addTask("Llamar", null)
        store.data.value.tasks.forEach { store.deleteTask(it.id) }
        val (a, b) = store.data.value.trash
        abrir(store, Screen.Settings)
        bajarHasta("ir-papelera")
        rule.onNodeWithTag("ir-papelera").performClick()
        rule.onNodeWithTag("borrado-${a.id}").assertExists()
        rule.onNodeWithTag("recuperar-${a.id}").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.tasks.size)
        // Borrar definitivamente pide confirmación: cancelar no borra.
        rule.onNodeWithTag("borrar-definitivo-${b.id}").performClick()
        rule.onNodeWithText("Cancelar").performClick()
        assertEquals(1, store.data.value.trash.size)
        rule.onNodeWithTag("borrar-definitivo-${b.id}").performClick()
        rule.onNodeWithTag("confirmar-borrado-definitivo").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.trash.isEmpty())
        rule.onNodeWithTag("papelera-vacia").assertExists()
    }

    @Test fun laPapeleraVaEnLaCopia() {
        val store = Store()
        store.deleteNote(store.saveNote(null, "Copia", "x"))
        val json = com.allthis.ios.data.IPhoneBackup.dataJson(store.data.value)
        val back = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), json)
        assertEquals(store.data.value.trash, back.trash)
    }

    // ───────────── 2. «Ir a» en el buscador ─────────────

    private val ready = IosAvailability.ready.keys

    @Test fun irAEncuentraPantallasYAjustesAunqueHayaErratas() {
        assertEquals("nodo:garage.fuel", GoTo.search("gasolineras", ready, emptyList()).first().key)
        assertEquals("nodo:garage.fuel", GoTo.search("gasolinras", ready, emptyList()).first().key, "con una errata")
        assertEquals("ajuste:tema", GoTo.search("tema", ready, emptyList()).first().key)
        assertEquals("ajuste:copia", GoTo.search("copia", ready, emptyList()).first().key)
        assertTrue(GoTo.search("nómina", ready, emptyList()).map { it.key }.any { it == "pantalla:nomina" || it == "nodo:work.main" })
        assertEquals("nodo:tools.qr", GoTo.search("QR", ready, emptyList()).first().key)
        if ("garage.parking" in ready) assertEquals("nodo:garage.parking", GoTo.search("aparcar", ready, emptyList()).first().key)
        assertEquals("pantalla:luz", GoTo.search("precio de la luz", ready, emptyList()).first().key)
        assertTrue(GoTo.search("zzzzqqq", ready, emptyList()).isEmpty())
        // Los módulos apagados no salen.
        val mod = com.allthis.core.common.modules.NodeTree.byId("garage.fuel")?.moduleId
        if (mod != null) assertTrue(GoTo.search("gasolineras", ready, listOf(mod)).none { it.key == "nodo:garage.fuel" })
        // Cada destino abre algo.
        GoTo.catalog(ready, emptyList()).forEach { assertNotNull(com.allthis.ios.ui.goToScreen(it.key), it.key) }
        SettingsAnchor.target = null
    }

    @Test fun irAUnAjusteAbreAjustesEnSuSitio() {
        val store = Store()
        abrir(store, Screen.Search)
        rule.onNodeWithTag("buscar-todo").performTextInput("tema")
        rule.waitForIdle()
        rule.onNodeWithTag("ir-a").assertExists()
        rule.onNodeWithTag("ir-a-ajuste:tema").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("carrusel-temas").assertIsDisplayed()
        assertNull(SettingsAnchor.target)
    }

    @Test fun irAUnaHerramienta() {
        val store = Store()
        abrir(store, Screen.Search)
        rule.onNodeWithTag("buscar-todo").performTextInput("precio de la luz")
        rule.waitForIdle()
        rule.onNodeWithTag("ir-a-pantalla:luz").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("luz-dia").assertExists()
    }

    // ───────────── 3. Precio de la luz (PVPC) ─────────────

    @Test fun leeLaRespuestaRealDeRee() {
        val h = Electricity.parse(reeJson, "2026-12-08")!!
        assertEquals(24, h.size)
        assertEquals((0..23).toList(), h.map { it.hour })
        assertEquals(0.17130, h[12].eurKwh, 1e-6)
        assertEquals(listOf("12–13", "11–12", "13–14"), Electricity.cheapest(h).map { it.label })
        assertEquals("20–21", Electricity.mostExpensive(h)!!.label)
        assertEquals("0,171 €/kWh", Electricity.price(h[12].eurKwh))
        assertEquals(0, Electricity.level(h, h[12])); assertEquals(2, Electricity.level(h, h[20]))
        // Las horas siguen el reloj: de una en una.
        assertTrue(h.zipWithNext().all { (a, b) -> b.startMs - a.startMs == 3_600_000L })
        // Un día que REE aún no ha publicado (responde con «errors») o basura: no hay precios.
        assertNull(Electricity.parse("""{"errors":[{"code":502,"title":"Error","detail":"No hay datos"}]}""", "2026-12-09"))
        assertNull(Electricity.parse("<html>", "2026-12-08"))
        assertNull(Electricity.parse(reeJson, "2026-12-09"))
    }

    private fun diaReal() = Electricity.Day("2026-12-08", Electricity.parse(reeJson, "2026-12-08")!!, 0)

    @Test fun avisoDeLaHoraMasBarataYResumen() {
        val days = listOf(diaReal())
        val manana = LocalDateTime(2026, 12, 8, 7, 0)
        val d = AppData(lightOn = true, lightNotify = true)
        val r = Electricity.reminders(d, manana, days).single()
        assertEquals("allthis.light.2026-12-08", r.id)
        assertTrue(r.body.startsWith("De 12–13 h"), r.body)
        // Sin el interruptor, o si ya pasó, no hay aviso.
        assertTrue(Electricity.reminders(d.copy(lightNotify = false), manana, days).isEmpty())
        assertTrue(Electricity.reminders(d, LocalDateTime(2026, 12, 9, 0, 30), days).isEmpty())
        // Va en el plan de avisos aunque los recordatorios generales estén apagados.
        Electricity.source = { days }
        assertTrue(ReminderPlan.plan(d.copy(remindersOn = false), manana).any { it.id == "allthis.light.2026-12-08" })
        assertTrue(ReminderPlan.plan(d.copy(lightOn = false, lightNotify = false), manana).none { it.id.startsWith("allthis.light.") })
        // 9-dic: sin la tarjeta del Inicio el aviso sigue (son independientes).
        assertTrue(ReminderPlan.plan(d.copy(lightOn = false), manana).any { it.id == "allthis.light.2026-12-08" })
        // Resumen de la mañana.
        val block = DailySummary.build(d, SummaryKind.MORNING, dia).single { it.section == SummarySection.LIGHT }
        assertEquals("Más baratas: 11–12, 12–13, 13–14 (desde 0,171 €/kWh)", block.lines.first())
        assertEquals("Más cara: 20–21 (0,258 €/kWh)", block.lines[1])
        assertTrue(DailySummary.build(d.copy(lightOn = false, lightNotify = false), SummaryKind.MORNING, dia).none { it.section == SummarySection.LIGHT })
        assertTrue(DailySummary.build(d.copy(lightOn = false), SummaryKind.MORNING, dia).any { it.section == SummarySection.LIGHT })
    }

    @Test fun quitarLaTarjetaDeLaLuzNoApagaElAviso() {
        val store = Store()
        store.setLightOn(true); store.setLightNotify(true)
        store.setLightOn(false)
        assertTrue(store.data.value.lightNotify, "quitar la tarjeta no apaga el aviso")
        Electricity.source = { listOf(diaReal()) }
        assertTrue(ReminderPlan.plan(store.data.value, LocalDateTime(2026, 12, 8, 7, 0)).any { it.id == "allthis.light.2026-12-08" })
        assertTrue(DailySummary.build(store.data.value, SummaryKind.MORNING, dia).any { it.section == SummarySection.LIGHT })
        // El aviso se puede encender sin la tarjeta, y al volver a poner la tarjeta sigue como estaba.
        store.setLightNotify(false); store.setLightNotify(true)
        assertTrue(store.data.value.lightNotify)
        store.setLightOn(true)
        assertTrue(store.data.value.lightNotify)
        store.setLightOn(false); store.setLightNotify(false)
        assertTrue(ReminderPlan.plan(store.data.value, LocalDateTime(2026, 12, 8, 7, 0)).none { it.id.startsWith("allthis.light.") })
    }

    @Test fun descargaYGuardaEnCache() {
        Electricity.source = { ElectricityCache.all() }
        val urls = mutableListOf<String>()
        Net.fake = { url -> urls += url; if ("2026-12-08" in url) reeJson else null }
        Electricity.refresh(LocalDateTime(2026, 12, 8, 10, 0))
        assertEquals(1, urls.size)
        assertTrue(urls.single().startsWith("https://apidatos.ree.es/"), urls.single())
        assertEquals(24, ElectricityCache.all().single { it.date == "2026-12-08" }.hours.size)
        assertNull(Electricity.status.value.message)
        // Ya guardado: no se vuelve a pedir el mismo día.
        Electricity.refresh(LocalDateTime(2026, 12, 8, 11, 0))
        assertEquals(1, urls.size)
        // A las 21:00 se pide mañana; si REE aún no lo tiene, con «Actualizar» lo explica.
        Electricity.refresh(LocalDateTime(2026, 12, 8, 21, 0), force = true)
        assertTrue(Electricity.status.value.message!!.contains("aún no ha publicado"))
        // Sin conexión: lo dice.
        Electricity.refresh(LocalDateTime(2026, 12, 10, 9, 0))
        assertTrue(Electricity.status.value.message!!.contains("No se han podido descargar"))
    }

    @Test fun tarjetaDelInicioYPantallaDeLaLuz() {
        val hoy = Format.today().toString()
        val dayHoy = Electricity.Day(hoy, Electricity.parse(reeJson.replace("2026-12-08", hoy), hoy)!!, 0)
        Electricity.source = { listOf(dayHoy) }
        val store = Store()
        store.update { it.copy(lightOn = true) }
        abrir(store)
        bajarHasta("inicio-luz")
        rule.onNodeWithText("Más baratas hoy: 11–12, 12–13, 13–14 h").assertExists()
        rule.onNodeWithTag("inicio-luz").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("luz-tres-baratas").assertExists()
        rule.onNodeWithText("La más cara: 20–21 h (0,258 €/kWh)").assertExists()
        bajarHasta("luz-explicacion")
        rule.onNodeWithText("Solo se envía la fecha", substring = true).assertExists()
        // Ocultarla del Inicio no borra nada.
        bajarHasta("luz-inicio")
        rule.onAllNodes(androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("luz-inicio")) or
            (androidx.compose.ui.test.isToggleable() and hasTestTag("luz-inicio"))).onFirst().performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.lightOn)
    }

    // ───────────── 4. «Seguir donde lo dejaste» ─────────────

    @Test fun recientesSinRepetirNiLoPrivado() {
        var list = emptyList<RecentRef>()
        repeat(10) { i -> list = Recent.push(list, RecentRef(Recent.NOTE, "n$i", i.toLong())) }
        assertEquals(Recent.MAX, list.size)
        list = Recent.push(list, RecentRef(Recent.NOTE, "n5", 99))
        assertEquals("n5", list.first().id); assertEquals(Recent.MAX, list.size); assertEquals(1, list.count { it.id == "n5" })
        // Qué se anota al abrir cada pantalla.
        assertEquals(Recent.NOTE, recentRefOf(Screen.NoteEdit("a"), 1)?.kind)
        assertNull(recentRefOf(Screen.NoteEdit(null), 1), "una nota nueva aún no existe")
        assertNull(recentRefOf(Screen.Vault, 1)); assertNull(recentRefOf(Screen.Settings, 1)); assertNull(recentRefOf(Screen.Search, 1))
        assertNull(recentRefOf(Screen.RecordEdit("med", "x"), 1), "salud no")
        assertNull(recentRefOf(Screen.RecordEdit("parking", "x"), 1), "aparcamiento no")
        assertEquals(Recent.SECTION, recentRefOf(Screen.Shopping, 1)?.kind)
        // Lo borrado y lo protegido y cerrado no se enseña.
        val store = Store()
        val a = store.saveNote(null, "Piso", "x"); val b = store.saveNote(null, "Viaje", "y")
        store.touchRecent(RecentRef(Recent.NOTE, a, 1)); store.touchRecent(RecentRef(Recent.NOTE, b, 2))
        store.touchRecent(RecentRef(Recent.SECTION, "shopping.list", 3))
        assertEquals(listOf("Lista de la compra", "Nota: Viaje", "Nota: Piso"), Recent.shown(store.data.value, emptySet()).map { it.label })
        store.deleteNote(b)
        assertEquals(listOf("Lista de la compra", "Nota: Piso"), Recent.shown(store.data.value, emptySet()).map { it.label })
        assertEquals(listOf("Lista de la compra"), Recent.shown(store.data.value, setOf("mind.notes")).map { it.label })
    }

    @Test fun seguirDondeLoDejasteEnElInicioYEnElBuscador() {
        val store = Store()
        store.saveNote(null, "Piso", "x")
        abrir(store, Screen.Notes)
        rule.onNodeWithText("Piso").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        val id = store.data.value.notes.single().id
        rule.onNodeWithTag("seguir").assertExists()
        rule.onNodeWithTag("seguir-${Recent.NOTE}-$id").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("nota-titulo").assertExists()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        // En el buscador vacío también.
        store.update { it.copy(homeHidden = it.homeHidden + com.allthis.ios.data.HomeSections.RECENT) }
        rule.waitForIdle()
        rule.onNodeWithTag("seguir").assertDoesNotExist()
        rule.onNodeWithContentDescription("Buscar en todo").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("seguir").assertExists()
        rule.onNodeWithTag("seguir-borrar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.recent.isEmpty())
        assertEquals(1, store.data.value.notes.size, "borrar la lista no borra lo abierto")
    }

    // ───────────── 5. Chequeo de seguridad ─────────────

    private val todoBien = SafetyCheck.Probe(hasPasscode = true, previews = Previews.UNLOCKED, gpsPhotos = 0)

    @Test fun chequeoCuentaLoQueEstaEnOrden() {
        val now = Store.now(); val today = Format.today()
        val bien = AppData(lockOn = true, lockAfterSeconds = 60, hideInSwitcher = true)
        val checks = SafetyCheck.run(bien, todoBien, now, today)
        assertEquals("9 de 9 en orden", SafetyCheck.scoreText(checks))
        val mal = SafetyCheck.run(AppData(), SafetyCheck.Probe(false, Previews.ALWAYS, 0), now, today)
        val byKey = mal.associateBy { it.key }
        assertEquals(false, byKey["codigo"]!!.ok); assertEquals(SafetyCheck.Fix.IPHONE, byKey["codigo"]!!.fix)
        assertEquals(false, byKey["bloqueo"]!!.ok); assertEquals(SafetyCheck.Fix.SECURITY, byKey["bloqueo"]!!.fix)
        assertNull(byKey["rebloqueo"]!!.ok, "sin bloqueo no cuenta")
        assertEquals(false, byKey["avisos"]!!.ok)
        assertEquals("4 de 8 en orden", SafetyCheck.scoreText(mal))
        // Tiempo largo para volver a bloquear.
        assertEquals(false, SafetyCheck.run(bien.copy(lockAfterSeconds = 3600), todoBien, now, today).first { it.key == "rebloqueo" }.ok)
    }

    @Test fun chequeoDeDatosDelicadosCopiaEIdentidad() {
        val now = Store.now(); val today = Format.today()
        val d = AppData(
            movements = listOf(com.allthis.ios.data.Movement(id = "m", cents = 100, income = false, category = "Ocio", note = "Cine", date = "2026-12-01", createdAt = 0)),
            docs = listOf(DocItem("dni", "DNI de Ana", "dni.pdf", "Documentos/dni.pdf", expires = "2020-01-01")),
        )
        val c = SafetyCheck.run(d, todoBien, now, today).associateBy { it.key }
        assertEquals(false, c["secciones"]!!.ok); assertTrue(c["secciones"]!!.detail.contains("Finanzas"))
        assertEquals(false, c["copia"]!!.ok); assertEquals(SafetyCheck.Fix.BACKUP, c["copia"]!!.fix)
        assertEquals(false, c["identidad"]!!.ok); assertEquals(SafetyCheck.Fix.DOCS, c["identidad"]!!.fix)
        assertEquals(true, SafetyCheck.run(d.copy(lockedNodes = listOf("finance.main", "files.documents")), todoBien, now, today).first { it.key == "secciones" }.ok)
        // El informe no lleva títulos ni nada personal.
        val report = SafetyCheck.report(SafetyCheck.run(d, todoBien, now, today), now)
        assertTrue(report.contains("Chequeo de seguridad")); assertFalse(report.contains("Ana")); assertFalse(report.contains("Cine"))
    }

    @Test fun quitarLaUbicacionDeLasFotos() {
        val store = Store()
        val path = "Documentos/recibo.jpg"
        FileIo.fake[path] = "jpeg".encodeToByteArray()
        SecurityProbe.withGps += path
        store.update { it.copy(docs = listOf(DocItem("f", "Recibo", "recibo.jpg", path, mime = "image/jpeg"))) }
        Device.deleted.clear()
        assertEquals(1 to 0, store.stripDocLocations())
        val doc = store.data.value.docs.single()
        assertEquals("Documentos/recibo-sin-ubicacion.jpg", doc.path)
        assertTrue(doc.sha256.isNotBlank()); assertEquals("image/jpeg", doc.mime)
        assertTrue(path in Device.deleted, "la copia vieja de AllThis se quita")
        // Si no se puede limpiar, no se toca nada.
        SecurityProbe.withGps += doc.path
        SecurityProbe.stripWorks = false
        assertEquals(0 to 1, store.stripDocLocations())
        assertEquals(doc, store.data.value.docs.single())
    }

    @Test fun pantallaDelChequeoArreglarYCompartir() {
        val store = Store()
        abrir(store, Screen.Settings)
        bajarHasta("ir-chequeo")
        rule.onNodeWithTag("ir-chequeo").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("chequeo-nota").assertExists()
        rule.onNodeWithText("de 8 en orden", substring = true).assertExists()
        rule.onNodeWithTag("chequeo-compartir").performClick()
        assertTrue(BackupFiles.lastShared!!.second.contains("Chequeo de seguridad"))
        // «Arreglar» lleva a Ajustes › Seguridad.
        rule.onNodeWithTag("arreglar-bloqueo").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bloquear").assertIsDisplayed()
    }

    @Test fun losDesbloqueosFallidosSeCuentan() {
        val store = Store()
        store.update { it.copy(lockOn = true) }
        Biometrics.succeed = false
        abrir(store)
        rule.onNodeWithTag("bloqueo").assertExists()
        assertTrue(store.data.value.failedUnlocks >= 1)
        Biometrics.succeed = true
        rule.onNodeWithTag("desbloquear").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bloqueo").assertDoesNotExist()
        val n = store.data.value.failedUnlocks
        assertTrue(SafetyCheck.run(store.data.value, todoBien, Store.now(), Format.today()).first { it.key == "fallos" }.detail.startsWith("$n "))
    }

    // ───────────── Revisión (9-dic) ─────────────

    @Test fun elDiaQueTocaCopiaElChequeoTambienLoDice() {
        val now = com.allthis.ios.data.Time.millis(LocalDateTime(2026, 12, 9, 12, 0))
        val d = AppData(backupRemindDays = 7, backupLastAt = com.allthis.ios.data.Time.millis(LocalDateTime(2026, 12, 2, 12, 0)),
            notes = listOf(com.allthis.ios.data.Note("n", "Piso", "", createdAt = 1, updatedAt = 1)))
        assertTrue(com.allthis.ios.data.BackupReminder.due(d, now))
        assertEquals(false, SafetyCheck.run(d, todoBien, now, LocalDate(2026, 12, 9)).first { it.key == "copia" }.ok)
        // Un día antes, los dos dicen que está en orden.
        val ayer = com.allthis.ios.data.Time.millis(LocalDateTime(2026, 12, 8, 12, 0))
        assertFalse(com.allthis.ios.data.BackupReminder.due(d, ayer))
        assertEquals(true, SafetyCheck.run(d, todoBien, ayer, LocalDate(2026, 12, 8)).first { it.key == "copia" }.ok)
        // Sin «Recordarme hacer copia», a los 30 días.
        val sin = d.copy(backupRemindDays = 0, backupLastAt = com.allthis.ios.data.Time.millis(LocalDateTime(2026, 11, 9, 12, 0)))
        assertEquals(false, SafetyCheck.run(sin, todoBien, now, LocalDate(2026, 12, 9)).first { it.key == "copia" }.ok)
    }

    @Test fun losEjemplosBorradosSeQuitanConEliminarEjemplos() {
        val store = Store()
        store.saveNote(null, "Mía", "texto")
        store.addDemo()
        store.deleteNote("demo-note-1")
        store.deleteNote(store.data.value.notes.first { it.title == "Mía" }.id)
        assertEquals(2, store.data.value.trash.size)
        // En la papelera, el ejemplo se marca y lo del usuario no.
        val demo = store.data.value.trash.first { it.label == "Ideas para el salón" }
        val mia = store.data.value.trash.first { it.label == "Mía" }
        abrir(store, Screen.Trash)
        rule.onNodeWithTag("borrado-ejemplo-${demo.id}").assertExists()
        rule.onNodeWithTag("borrado-ejemplo-${mia.id}").assertDoesNotExist()
        store.removeDemo()
        assertFalse(com.allthis.ios.data.Demo.has(store.data.value), "no queda ningún ejemplo, tampoco en la papelera")
        assertEquals(listOf("Mía"), store.data.value.trash.map { it.label }, "lo del usuario sigue en la papelera")
    }

    @Test fun quitarLaUbicacionNoCambiaElFormatoNiConvierteLoQueNoSePuede() {
        val store = Store()
        val png = "Documentos/plano.png"
        val dng = "Documentos/foto.dng"
        val heic = "Documentos/ticket.heic"
        listOf(png, dng, heic).forEach { FileIo.fake[it] = "imagen".encodeToByteArray(); SecurityProbe.withGps += it }
        store.update { it.copy(docs = listOf(
            DocItem("p", "Plano", "plano.png", png, mime = "image/png"),
            DocItem("d", "Foto RAW", "foto.dng", dng, mime = "image/x-adobe-dng"),
            DocItem("h", "Ticket", "ticket.heic", heic, mime = "image/heic"),
        )) }
        // iOS puede quitar el GPS sin tocar la imagen: mismo formato, mismo nombre y tipo.
        assertEquals(3 to 0, store.stripDocLocations())
        val byId = store.data.value.docs.associateBy { it.id }
        assertEquals("Documentos/plano-sin-ubicacion.png", byId["p"]!!.path)
        assertEquals("plano.png", byId["p"]!!.fileName); assertEquals("image/png", byId["p"]!!.mime)
        assertEquals("foto.dng", byId["d"]!!.fileName); assertEquals("image/x-adobe-dng", byId["d"]!!.mime)
        // Si iOS no puede: la HEIC pasa a JPEG (y se dice en el tipo); PNG y RAW se quedan como estaban, sin borrar nada.
        val antes = store.data.value.docs.associateBy { it.id }
        antes.values.forEach { SecurityProbe.withGps += it.path }
        SecurityProbe.losslessWorks = false
        Device.deleted.clear()
        assertEquals(1 to 2, store.stripDocLocations())
        val despues = store.data.value.docs.associateBy { it.id }
        assertEquals(antes["p"], despues["p"]); assertEquals(antes["d"], despues["d"])
        assertEquals("ticket.jpg", despues["h"]!!.fileName); assertEquals("image/jpeg", despues["h"]!!.mime)
        assertEquals(listOf(antes["h"]!!.path), Device.deleted.toList())
    }
}
