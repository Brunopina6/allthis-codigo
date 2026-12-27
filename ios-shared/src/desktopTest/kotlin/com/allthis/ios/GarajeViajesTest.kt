package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.Trips
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultKeys
import com.allthis.ios.data.parkAt
import com.allthis.ios.data.undoPark
import com.allthis.ios.ui.ParkLinks
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Garaje (resumen de trayectos, CSV y gráficas de consumo), enlace allthis://aparcar y sacar de la bóveda a Documentos. */
class GarajeViajesTest {
    @get:Rule val rule = createComposeRule()

    private val month = Format.today().toString().take(7)
    private fun day(d: Int) = "$month-${d.toString().padStart(2, '0')}"

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-garaje").toFile().path)
        IncomingLinks.consume(); ParkLinks.clear(); Location.fake = null
        Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        FileIo.fake.clear(); FileIo.picked = emptyList()
        Device.written.clear(); Device.deleted.clear()
        BackupFiles.lastShared = null
    }

    @After fun recoger() {
        rule.waitForIdle()
        IncomingLinks.consume(); ParkLinks.clear(); Location.fake = null
        Vault.lock(); FileIo.fake.clear()
    }

    /** Coche con dos llenos (500 km, 45,00 € → 9 cént/km), sus trayectos del mes y uno de otro mes y otro vehículo. */
    private fun garaje(): Store {
        val store = Store()
        val vid = store.saveRec(Rec("", "vehicle", "Coche"))
        store.saveRec(Rec("", "refuel", "Coche", date = "2026-10-03", number = 40.0, amountCents = 6_000, target = 10_000.0, extra = mapOf("vehicle" to vid, "full" to "1")))
        store.saveRec(Rec("", "refuel", "Coche", date = "2026-11-02", number = 30.0, amountCents = 4_500, target = 10_500.0, extra = mapOf("vehicle" to vid, "full" to "1")))
        store.saveRec(Rec("", "drive", "Casa - Oficina", date = day(2), number = 30.0, status = "Laboral", person = "Coche"))
        store.saveRec(Rec("", "drive", "Compra", date = day(3), number = 10.0, status = "Personal", person = "Coche", note = "súper; y farmacia"))
        store.saveRec(Rec("", "drive", "=HYPERLINK(\"x\")", date = day(4), number = 12.5, status = "Personal", person = "Moto"))
        store.saveRec(Rec("", "drive", "Sin km", date = day(5), status = "Laboral"))
        store.saveRec(Rec("", "drive", "Otro mes", date = Trips.shift(month, -1) + "-10", number = 99.0, status = "Laboral", person = "Coche"))
        return store
    }

    // ───────────── Datos: trayectos ─────────────

    @Test fun resumenDelMesPorTipoYVehiculo() {
        val s = Trips.month(garaje().data.value.records, month, 260)
        assertEquals(4, s.count)
        assertEquals(2, s.workCount); assertEquals(2, s.personalCount)
        assertEquals(30.0, s.workKm); assertEquals(22.5, s.personalKm)
        assertEquals(1, s.withoutKm)
        assertEquals(780L, s.workCostCents) // 30 km × 0,26 €
        assertEquals(585L, s.personalCostCents) // 22,5 km × 0,26 €
        assertEquals(1_365L, s.costCents)
        assertEquals(listOf("Coche", "Moto", Trips.NO_VEHICLE), s.byVehicle.map { it.vehicle })
        val coche = s.byVehicle.first()
        assertEquals(40.0, coche.km); assertEquals(30.0, coche.workKm); assertEquals(1_040L, coche.costCents)
        assertEquals(360L, coche.fuelCents) // 40 km × 9 cént/km según sus repostajes
        assertNull(s.byVehicle[1].fuelCents) // la moto no tiene repostajes
        // Sin precio no hay costes.
        assertNull(Trips.month(garaje().data.value.records, month, null).costCents)
        assertEquals("52,5 km", Trips.fmtKm(s.km))
        assertEquals("1.234 km", Trips.fmtKm(1_234.4))
    }

    @Test fun precioPorKm() {
        assertEquals(260L, Trips.parsePrice("0,26"))
        assertEquals(190L, Trips.parsePrice("0.19 €/km"))
        assertEquals(195L, Trips.parsePrice(" 0,195 € "))
        assertEquals(10_000L, Trips.parsePrice("10"))
        assertNull(Trips.parsePrice("11"))
        assertNull(Trips.parsePrice("0"))
        assertNull(Trips.parsePrice("0,1234"))
        assertNull(Trips.parsePrice("abc"))
        assertEquals("0,26 €/km", Trips.formatPrice(260))
        assertEquals("0,195 €/km", Trips.formatPrice(195))
        assertEquals("1,00 €/km", Trips.formatPrice(1_000))
        assertEquals("2026-01", Trips.shift("2025-12", 1))
        assertEquals("2025-12", Trips.shift("2026-01", -1))
    }

    @Test fun csvDelMesSinFormulasNiSeparadores() {
        val lines = Trips.csv(garaje().data.value.records, month, 260).trim().lines()
        assertEquals("fecha;trayecto;km;tipo;vehiculo;nota;coste_eur", lines[0])
        assertEquals(5, lines.size) // cabecera + 4 trayectos del mes (el del mes anterior no)
        assertEquals("${day(2)};Casa - Oficina;30;Laboral;Coche;;7,80", lines[1])
        assertEquals("${day(3)};Compra;10;Personal;Coche;súper, y farmacia;2,60", lines[2])
        assertTrue(lines[3].startsWith("${day(4)};\"'=HYPERLINK(\"\"x\"\")\";12,5;Personal;Moto;;3,25"), lines[3])
        assertEquals("${day(5)};Sin km;;Laboral;;;", lines[4])
        assertEquals("fecha;trayecto;km;tipo;vehiculo;nota", Trips.csv(emptyList(), month, null).trim())
    }

    @Test fun datosDeLasGraficasDeConsumo() {
        val r = listOf(
            Rec("a", "refuel", "Coche", date = "2026-10-03", number = 40.0, amountCents = 6_000, target = 10_000.0, extra = mapOf("vehicle" to "v")),
            Rec("b", "refuel", "Coche", date = "2026-11-02", number = 30.0, amountCents = 4_500, target = 10_500.0, extra = mapOf("vehicle" to "v")),
            Rec("c", "refuel", "Coche", date = "2026-12-01", number = 26.0, amountCents = 3_900, target = 10_900.0, extra = mapOf("vehicle" to "v")),
        )
        assertEquals(listOf("2026-11-02" to 60L, "2026-12-01" to 65L), GarageCalc.consumptionPoints(r))
        assertEquals(listOf("2026-10" to 6_000L, "2026-11" to 4_500L, "2026-12" to 3_900L), GarageCalc.monthlySpend(r, LocalDate(2026, 12, 7), 3))
        assertEquals(listOf("2026-01" to 0L, "2026-02" to 0L), GarageCalc.monthlySpend(r, LocalDate(2026, 2, 28), 2))
    }

    // ───────────── Enlace allthis://aparcar ─────────────

    @Test fun enlaceAparcar() {
        assertEquals(Incoming.Park(), IncomingLinks.parse("allthis://aparcar"))
        assertEquals(Incoming.Park(), IncomingLinks.parse("ALLTHIS://Parking/"))
        assertEquals(Incoming.Park("Planta -2, plaza 14"), IncomingLinks.parse("allthis://aparcar?nota=Planta%20-2,%20plaza%2014"))
        // La nota se limpia (sin caracteres de control) y se recorta.
        assertEquals(Incoming.Park("a b"), IncomingLinks.parse("allthis://aparcar?nota=a%0A%07b"))
        assertEquals(120, (IncomingLinks.parse("allthis://aparcar?nota=" + "x".repeat(500)) as Incoming.Park).note.length)
        assertTrue(IncomingLinks.handle("allthis://aparcar"))
        val p = assertIs<Incoming.Park>(IncomingLinks.pending.value)
        assertTrue(p.receivedAt > 0)
        IncomingLinks.consume()
        assertTrue((IncomingLinks.parse("allthis://otra") as Incoming.Invalid).reason.contains("allthis://aparcar"))
    }

    @Test fun aparcarPasaElAnteriorARecogidoYSePuedeDeshacer() {
        val store = Store()
        val old = store.saveRec(Rec("", "parking", "Ayer", lat = 1.0, lon = 1.0))
        val (id, previous) = store.parkAt(43.26, -2.93, "Planta -2", source = "atajo")
        assertEquals(listOf(old), previous)
        val d = store.data.value.records
        assertTrue(d.first { it.id == old }.done)
        val p = d.first { it.id == id }
        assertEquals(43.26, p.lat); assertEquals("Planta -2", p.note); assertEquals("atajo", p.extra["source"]); assertTrue(p.title.startsWith("Aparcado a las "))
        store.undoPark(id, previous)
        assertNull(store.data.value.records.firstOrNull { it.id == id })
        assertTrue(!store.data.value.records.first { it.id == old }.done)
    }

    @Test fun atajoDeAparcarGuardaYEnsenaLaConfirmacion() {
        val store = Store()
        Location.fake = LatLon(43.2627, -2.9350)
        rule.setContent { AllThisIosApp(store) }
        rule.runOnIdle { IncomingLinks.handle("allthis://aparcar?nota=Planta%20-2") }
        rule.waitForIdle()
        rule.onNodeWithTag("aparcar-guardado").assertExists(); rule.onNodeWithText("Aparcamiento guardado").assertExists()
        val saved = store.data.value.records.single { it.kind == "parking" }
        assertEquals(43.2627, saved.lat); assertEquals("Planta -2", saved.note)
        rule.onNodeWithTag("aparcar-deshacer").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("aparcar-deshecho").assertExists()
        assertTrue(store.data.value.records.none { it.kind == "parking" })
    }

    @Test fun sinUbicacionNoGuardaNadaYLoDice() {
        val store = Store()
        Location.fake = null
        rule.setContent { AllThisIosApp(store) }
        rule.runOnIdle { IncomingLinks.handle("allthis://aparcar") }
        rule.waitForIdle()
        rule.onNodeWithTag("aparcar-sin-ubicacion").assertExists(); rule.onNodeWithText("No se ha guardado nada").assertExists()
        assertTrue(store.data.value.records.none { it.kind == "parking" })
        // Con ubicación, «Reintentar» lo guarda (una sola vez).
        Location.fake = LatLon(40.4168, -3.7038)
        rule.onNodeWithTag("aparcar-reintentar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("aparcar-guardado").assertExists()
        assertEquals(1, store.data.value.records.count { it.kind == "parking" })
        rule.onNodeWithTag("aparcar-ver").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("aparcar-aqui").assertExists()
        // Volver a la pantalla del enlace no lo guarda otra vez.
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("aparcar-guardado").assertExists()
        assertEquals(1, store.data.value.records.count { it.kind == "parking" })
    }

    // ───────────── Pantallas del garaje ─────────────

    @Test fun resumenDeTrayectosConPrecioYCsv() {
        val store = garaje()
        rule.setContent { AllThisIosApp(store, Screen.Garage) }
        rule.onNodeWithTag("resumen-trayectos-ir").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("total-trayectos").assertTextContains("Total 52,5 km · 4 trayectos", substring = true)
        rule.onNodeWithTag("vehiculo-trayectos-Coche").assertExists()
        rule.onNodeWithTag("precio-km").performClick()
        rule.onNodeWithTag("precio-km-texto").performTextInput("0,26")
        rule.onNodeWithTag("precio-km-guardar").performClick()
        rule.waitForIdle()
        assertEquals(260L, store.data.value.drivePriceMilli)
        rule.onNodeWithTag("total-trayectos").assertTextContains("13,65", substring = true)
        rule.onNodeWithTag("exportar-trayectos").performClick()
        rule.waitForIdle()
        val (name, csv) = assertNotNull(BackupFiles.lastShared)
        assertEquals("trayectos-$month.csv", name)
        assertTrue(csv.startsWith("fecha;trayecto;km;tipo;vehiculo;nota;coste_eur"), csv)
        // El mes anterior tiene un trayecto; el siguiente, ninguno (no se comparte nada).
        rule.onNodeWithTag("mes-anterior").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("total-trayectos").assertTextContains("Total 99,0 km · 1 trayecto", substring = true)
        rule.onNodeWithTag("mes-siguiente").performClick(); rule.onNodeWithTag("mes-siguiente").performClick()
        rule.waitForIdle()
        BackupFiles.lastShared = null
        rule.onNodeWithTag("exportar-trayectos").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mensaje-trayectos").assertTextContains("No hay trayectos", substring = true)
        assertNull(BackupFiles.lastShared)
    }

    @Test fun graficasDeConsumoEnLosRepostajes() {
        val store = Store()
        val vid = store.saveRec(Rec("", "vehicle", "Coche"))
        val today = Format.today()
        val m0 = today.toString().take(7)
        listOf(Triple(10_000.0, 40.0, 6_000L), Triple(10_500.0, 30.0, 4_500L), Triple(10_900.0, 26.0, 3_900L)).forEachIndexed { i, (km, l, c) ->
            store.saveRec(Rec("", "refuel", "Coche", date = "$m0-0${i + 1}", number = l, amountCents = c, target = km, extra = mapOf("vehicle" to vid, "full" to "1")))
        }
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(vid)) }
        rule.onNodeWithText("Repostajes").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("grafica-consumo").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("6,0; ", substring = true).assertExists()
        rule.onNodeWithContentDescription("6,5", substring = true).assertExists()
        rule.onNodeWithTag("grafica-gasto").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("144,00 €", substring = true).assertExists() // 60 + 45 + 39 € en el mes actual
    }

    // ───────────── Bóveda → Documentos ─────────────

    private fun abierta(store: Store): Store { var err: String? = "sin respuesta"; Vault.unlock(store) { err = it }; assertNull(err); return store }

    @Test fun sacarUnArchivoDeLaBovedaADocumentos() = runBlocking {
        val store = abierta(Store())
        val id = Vault.addFile(store, "contrato firmado".encodeToByteArray(), "contrato.pdf")!!
        Vault.rename(store, store.data.value.vault.single(), "Contrato alquiler")
        val r = Vault.toDocuments(store, id)
        val doc = store.data.value.docs.single()
        assertEquals(doc.id, r.docId)
        assertEquals("Contrato alquiler", doc.title)
        assertEquals("contrato.pdf", doc.fileName)
        assertContentEquals("contrato firmado".encodeToByteArray(), FileIo.readBytes(doc.path))
        assertTrue(store.data.value.vault.isEmpty())
        assertTrue("Boveda/$id.bin" in Device.deleted)
        assertTrue(r.message.contains("Documentos"))
    }

    @Test fun sacarUnaNotaLaGuardaComoTexto() = runBlocking {
        val store = abierta(Store())
        val id = Vault.saveNote(store, null, "Wifi casa", "clave 1234")
        val r = Vault.toDocuments(store, id)
        val doc = store.data.value.docs.single { it.id == r.docId }
        assertEquals("Wifi casa", doc.title); assertEquals("Wifi casa.txt", doc.fileName)
        assertEquals("clave 1234", FileIo.readBytes(doc.path)?.decodeToString())
        assertEquals("clave 1234", doc.ocr); assertEquals(OcrState.DONE, doc.ocrState)
        assertTrue(store.data.value.vault.isEmpty())
    }

    @Test fun siLaCopiaNoSeComprueboSigueEnLaBoveda() = runBlocking {
        val store = abierta(Store())
        val bytes = "nómina secreta".encodeToByteArray()
        val id = Vault.addFile(store, bytes, "nomina.pdf")!!
        // Lo que se lee de Documentos no coincide con lo escrito (disco dañado, otro proceso…).
        FileIo.fake["${Docs.DIR}/${Docs.sha256(bytes).take(12)}-nomina.pdf"] = "otra cosa".encodeToByteArray()
        val r = Vault.toDocuments(store, id)
        assertNull(r.docId)
        assertTrue(r.message.contains("Sigue en la bóveda"), r.message)
        assertEquals(id, store.data.value.vault.single().id)
        assertContentEquals(bytes, Vault.fileBytes(store.data.value.vault.single()))
        assertTrue(store.data.value.docs.isEmpty())
        // Cerrada no se hace nada.
        Vault.lock()
        assertNull(Vault.toDocuments(store, id).docId)
        assertEquals(1, store.data.value.vault.size)
    }

    @Test fun siYaEstabaEnDocumentosNoLoDuplica() = runBlocking {
        val store = abierta(Store())
        val bytes = "factura".encodeToByteArray()
        val existing = (Docs.import(store, bytes, "factura.pdf", "archivo") as Docs.Imported.Added).doc
        val id = Vault.addFile(store, bytes, "otra-factura.pdf")!!
        val r = Vault.toDocuments(store, id)
        assertEquals(existing.id, r.docId)
        assertEquals(1, store.data.value.docs.size)
        assertTrue(store.data.value.vault.isEmpty())
        assertTrue(r.message.contains("Ya estaba"))
    }

    @Test fun sacarDesdeLaPantallaPideConfirmacion() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Vault) }
        rule.onNodeWithText("Crear la bóveda").performClick()
        rule.waitForIdle()
        rule.runOnIdle { Vault.addFile(store, "pasaporte".encodeToByteArray(), "pasaporte.jpg") }
        rule.waitForIdle()
        rule.onNodeWithTag("elemento-boveda").performClick()
        rule.onNodeWithTag("sacar-boveda").performClick()
        rule.waitForIdle()
        // Cancelar no cambia nada.
        rule.onNodeWithText("Cancelar").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.vault.size)
        rule.onNodeWithTag("sacar-boveda").performClick()
        rule.onNodeWithTag("confirmar-sacar").performClick()
        rule.waitUntil(5_000) { store.data.value.vault.isEmpty() }
        // El aviso llega un instante después de que cambien los datos.
        rule.waitUntil(15_000) { rule.onAllNodesWithText("está ahora en Documentos", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("pasaporte", store.data.value.docs.single().title)
        // Una nota, desde su pantalla.
        rule.onNodeWithTag("boveda-nota").performClick()
        rule.onNodeWithTag("boveda-titulo").performTextInput("Clave alarma")
        rule.onNodeWithTag("boveda-texto").performTextInput("9876")
        rule.onNodeWithTag("guardar-boveda").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Clave alarma").performClick()
        rule.onNodeWithTag("sacar-nota").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("confirmar-sacar").performClick()
        rule.waitUntil(5_000) { store.data.value.vault.isEmpty() }
        assertEquals(listOf("Clave alarma", "pasaporte"), store.data.value.docs.map { it.title }.sorted())
    }
}
