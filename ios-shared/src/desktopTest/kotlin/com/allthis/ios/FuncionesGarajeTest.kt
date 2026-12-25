package com.allthis.ios

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FineParser
import com.allthis.ios.data.Fines
import com.allthis.ios.data.Format
import com.allthis.ios.data.FuelTicket
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.KmPace
import com.allthis.ios.data.MaintInput
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.RefuelPrice
import com.allthis.ios.data.Shop
import com.allthis.ios.data.ShopSuggest
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.payFine
import com.allthis.ios.data.saveMaintenance
import com.allthis.ios.data.toggleShop
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Garaje, movilidad y compras, 9-dic (segunda ronda; docs/IOS_GARAGE_REVIEW.md y docs/IOS_SHOPPING_REVIEW.md):
 * los tres fallos pendientes de la revisión anterior (cada prueba falla con el código de antes) y las funciones nuevas
 * (mantenimiento por km con fecha prevista, repostaje desde la foto del tique y del cuentakilómetros, y multas con su plazo).
 * Todos los textos de tiques y notificaciones son ficticios.
 */
class FuncionesGarajeTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-funciones-garaje").toFile().path)
        Ocr.answer = null; Ocr.calls.clear(); Device.photo = null; Device.deleted.clear(); FileIo.picked = emptyList(); FileIo.fake.clear()
    }

    @After fun recoger() {
        rule.waitForIdle()
        Ocr.answer = null; Ocr.calls.clear(); Device.photo = null; FileIo.picked = emptyList(); FileIo.fake.clear()
    }

    private fun go(tag: String): SemanticsNodeInteraction {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag))
        return rule.onNodeWithTag(tag)
    }

    private fun vehicle(store: Store, km: Double = 50_000.0, plate: String = "1234BCD") =
        store.saveRec(Rec("", "vehicle", "Coche", place = plate, number = km, extra = mapOf("fuel" to "Diésel")))

    private fun ddmmyyyy(d: LocalDate) = "${d.day.toString().padStart(2, '0')}/${d.month.ordinal.plus(1).toString().padStart(2, '0')}/${d.year}"

    // ═════════════ Pendientes de la revisión anterior ═════════════

    @Test fun editarMantenimientoConDatoIlegibleNoBorraNada() {
        // Lógica: vacío vale; lo que no se entiende, no.
        assertTrue(MaintInput.kmOk("")); assertTrue(MaintInput.kmOk("45.000")); assertFalse(MaintInput.kmOk("45000a"))
        assertTrue(MaintInput.monthsOk("12")); assertFalse(MaintInput.monthsOk("12 meses")); assertFalse(MaintInput.monthsOk("0"))
        assertNull(MaintInput.problem("45000", "12", "15000"))
        assertNotNull(MaintInput.problem("", "", ""))
        val store = Store()
        val id = vehicle(store)
        val mid = store.saveMaintenance(Maintenance("", id, "Aceite", "2026-06-01", 45_000.0, 12, 15_000.0))
        val before = store.data.value.maintenance.single()
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Mantenimiento").performClick()
        go("mant-editar-Aceite").performClick()
        // «45000a» en los km: antes «Guardar cambios» seguía activo y se guardaba lastKm = null.
        go("mant-editar-ultima-km").performTextReplacement("45000a")
        go("mant-editar-guardar").assertIsNotEnabled()
        go("mant-editar-error").assertTextContains("Km la última vez", substring = true)
        go("mant-editar-ultima-km").performTextReplacement("45000")
        // «12 meses»: antes se guardaba everyMonths = null.
        go("mant-editar-meses").performTextReplacement("12 meses")
        go("mant-editar-guardar").assertIsNotEnabled()
        assertEquals(before, store.data.value.maintenance.single { it.id == mid }) // nada se ha tocado
        go("mant-editar-meses").performTextReplacement("24")
        go("mant-editar-guardar").assertIsEnabled().performClick()
        rule.waitForIdle()
        val after = store.data.value.maintenance.single()
        assertEquals(45_000.0, after.lastKm); assertEquals(24, after.everyMonths); assertEquals(15_000.0, after.everyKm)
    }

    @Test fun dosComprasElMismoDiaYDeshacerUnaConservaLaOtra() {
        val store = Store()
        store.update { it.copy(shopping = listOf(ShoppingItem("s1", "Leche"))) }
        store.toggleShop("s1") // comprada de verdad
        store.update { it.copy(shopping = it.shopping + ShoppingItem("s2", "Leche")) }
        store.toggleShop("s2"); store.toggleShop("s2") // marcada y desmarcada por error
        val h = store.data.value.shopHistory.single()
        val today = Format.today().toString()
        assertEquals(1, h.count)
        assertEquals(listOf(today), h.dates) // antes quedaba vacío
        assertTrue(h.last > 0)                 // antes 0
        assertEquals(listOf(today), ShopSuggest.history(store.data.value).map { it.date.toString() })
        // Y desmarcar también la primera la quita del todo.
        store.toggleShop("s1")
        assertTrue(store.data.value.shopHistory.isEmpty())
        // Juntar historiales conserva las dos compras de un día sin duplicar al importar dos veces.
        assertEquals(listOf("2026-11-01", "2026-11-01", "2026-11-08"), Shop.mergeDates(listOf("2026-11-01", "2026-11-01"), listOf("2026-11-01", "2026-11-08")))
    }

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))
    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    @Test fun reimportarQueSoloCompletaPreciosLoDice() {
        val tables = JsonArray(listOf(
            table("vehicles", listOf("id", "name", "energy", "odometerKm", "createdAt"), listOf(1, "Coche", "GASOLINE", 62_000, 1)),
            table("vehicle_logs", listOf("id", "vehicleId", "kind", "title", "date", "odometerKm", "amountCents", "quantityMilli", "unitPriceMilli", "fullTank", "createdAt"),
                listOf(1, 1, "FUEL", "", "2026-11-01", 61_600, 6_236, 40_000, 1_559, 1, 1)),
        ))
        val data = obj("tables" to tables).toString().encodeToByteArray()
        val manifest = obj("format" to 2, "app" to "AllThis", "appVersion" to "14.3.0").toString().encodeToByteArray()
        fun result() = AndroidImport.readZip(zip("data.json" to data, "prefs.json" to "{}".encodeToByteArray(), "manifest.json" to manifest)) { "android/$it" }
        val store = Store()
        // Ya estaba todo, pero el repostaje se trajo antes sin el precio por litro.
        val theirs = result().data
        store.update { d -> d.copy(records = theirs.records.map { if (it.kind == "refuel") it.copy(extra = it.extra - RefuelPrice.KEY) else it }, maintenance = theirs.maintenance) }
        val msg = store.importAndroid(result())
        assertEquals(1_559L, RefuelPrice.of(store.data.value.records.single { it.kind == "refuel" }))
        assertFalse(msg.startsWith("Ya estaba todo"), msg) // antes: «Ya estaba todo: la copia de Android no tenía nada nuevo.»
        assertTrue("1 registro traído antes se ha completado" in msg, msg)
        // Otra vez: ahora sí no hay nada que hacer.
        assertTrue(store.importAndroid(result()).startsWith("Ya estaba todo"))
    }

    // ═════════════ 1. Mantenimiento por km con fecha prevista ═════════════

    private val today = LocalDate(2026, 12, 9)

    /** Repostajes con 38 km al día desde el 12-jun hasta el 1-dic (cada 2 semanas). */
    private fun steady(v: Rec, from: LocalDate = LocalDate(2026, 6, 12), to: LocalDate = LocalDate(2026, 12, 1), km0: Double = 40_000.0, perDay: Double = 38.0): List<Rec> {
        val days = generateSequence(from) { it.plus(14, DateTimeUnit.DAY) }.takeWhile { it < to }.toList() + to
        return days.mapIndexed { i, d ->
            val n = (d.toEpochDays() - from.toEpochDays()).toDouble()
            Rec("r$i", "refuel", v.title, date = d.toString(), number = 40.0, target = km0 + perDay * n, extra = mapOf("vehicle" to v.id))
        }
    }

    @Test fun ritmoConstanteDaLaFechaPrevistaYAvisa() {
        val v = Rec("v1", "vehicle", "Coche", number = 46_536.0)
        val records = listOf(v) + steady(v)
        val pace = KmPace.of(v, records, emptyList(), today)!!
        assertEquals(38.0, pace.kmPerDay, 0.0001)
        assertEquals(1_160L, pace.kmPerMonth) // 38 × 30,44 = 1.156,7 → «1.160 km/mes»
        assertEquals(LocalDate(2026, 12, 1), pace.lastDate); assertEquals(46_536.0, pace.lastKm)
        // Aceite cada 15.000 km desde los 45.000: a los 60.000 km.
        val m = Maintenance("m1", "v1", "Aceite", "2026-03-01", 45_000.0, 24, 15_000.0)
        val expected = LocalDate(2026, 12, 1).plus(ceil((60_000 - 46_536) / 38.0).toInt(), DateTimeUnit.DAY)
        assertEquals(expected, KmPace.projectedDate(m, pace, today))
        assertEquals("Al ritmo actual (1.160 km/mes) llegarás a los 60.000 km de Aceite hacia el ${Format.date(expected.toString())}.", KmPace.text(m, pace, today))
        // Gana la fecha más cercana: con 24 meses (1-mar-2028) manda la de los km; con 6 meses (1-sep-2026… ya pasada) manda la de los meses.
        val due = GarageCalc.dueDates(v, listOf(m), records, today).single { it.key == "m1" }
        assertEquals("Aceite (previsto por km)", due.what); assertEquals(expected.toString(), due.date)
        val byMonths = m.copy(everyMonths = 6)
        assertEquals("Aceite" to "2026-09-01", GarageCalc.dueDates(v, listOf(byMonths), records, today).single { it.key == "m1" }.let { it.what to it.date })
        // Sin [records] ni [today] (como antes) solo cuenta la fecha.
        assertEquals("2028-03-01", GarageCalc.dueDates(v, listOf(m)).single { it.key == "m1" }.date)
        // Se avisa con las mismas etapas que la ITV, con la clave de siempre del mantenimiento.
        val d = AppData(records = records, maintenance = listOf(m), garageStages = listOf(7, 0))
        val plan = GarageCalc.reminders(d, 9, today)
        val week = plan.single { it.id.endsWith(".m1.7") }
        assertEquals("Aceite (previsto por km) de Coche: en una semana", week.body)
        assertEquals(expected.plus(-7, DateTimeUnit.DAY), week.at.date)
        // Y por la planificación completa de avisos (lo que llega a iOS).
        val all = com.allthis.ios.data.ReminderPlan.plan(d.copy(remindersOn = true), kotlinx.datetime.LocalDateTime(today, kotlinx.datetime.LocalTime(8, 0)))
        assertTrue(all.any { it.id.endsWith(".m1.0") && it.at.date == expected }, all.map { it.id }.toString())
    }

    @Test fun sinDatosOConDatosViejosNoHayPrevision() {
        val v = Rec("v1", "vehicle", "Coche", number = 46_000.0)
        assertNull(KmPace.of(v, listOf(v), emptyList(), today)) // sin lecturas
        val one = Rec("r1", "refuel", "Coche", date = "2026-12-01", target = 46_000.0, extra = mapOf("vehicle" to "v1"))
        assertNull(KmPace.of(v, listOf(v, one), emptyList(), today)) // una sola lectura
        // Menos de 2 meses entre lecturas.
        val close = listOf(one, one.copy(id = "r2", date = "2026-11-01", target = 45_000.0))
        assertNull(KmPace.of(v, listOf(v) + close, emptyList(), today))
        // Lecturas viejas: la última de hace más de 3 meses.
        assertNull(KmPace.of(v, listOf(v) + steady(v, LocalDate(2026, 1, 10), LocalDate(2026, 8, 20)), emptyList(), today))
        // Sin previsión, el mantenimiento con meses sigue con su fecha y el de solo km no tiene fecha (solo la insignia).
        val m = Maintenance("m1", "v1", "Neumáticos", "2026-01-01", 40_000.0, null, 40_000.0)
        assertTrue(GarageCalc.dueDates(v, listOf(m), listOf(v, one), today).none { it.key == "m1" })
        assertNotNull(GarageCalc.badge(m, v.number, today))
    }

    @Test fun unSaltoDelCuentakilometrosNoEstropeaElRitmo() {
        val v = Rec("v1", "vehicle", "Coche")
        fun r(id: String, date: String, km: Double) = Rec(id, "refuel", "Coche", date = date, target = km, extra = mapOf("vehicle" to "v1"))
        // Una cifra mal escrita (91.000 en vez de 41.500): no cuenta.
        val typo = listOf(r("a", "2026-06-10", 40_000.0), r("b", "2026-07-10", 41_000.0), r("c", "2026-08-10", 91_000.0),
            r("d", "2026-09-10", 42_000.0), r("e", "2026-11-30", 44_000.0))
        val p = KmPace.of(v, listOf(v) + typo, emptyList(), today)!!
        assertEquals(4_000.0 / 173, p.kmPerDay, 0.0001) // del 10-jun al 30-nov
        // Cuadro cambiado (de 80.000 a 500): se cuenta desde el cambio.
        val reset = listOf(r("a", "2026-06-10", 80_000.0), r("b", "2026-07-10", 81_000.0), r("c", "2026-08-10", 500.0),
            r("d", "2026-09-10", 1_500.0), r("e", "2026-11-28", 4_000.0))
        val q = KmPace.of(v, listOf(v) + reset, emptyList(), today)!!
        assertEquals(LocalDate(2026, 8, 10), q.fromDate); assertEquals(3_500.0 / 110, q.kmPerDay, 0.0001)
        // Los trayectos con cuentakilómetros también son lecturas (por id o por el nombre del vehículo).
        val drives = listOf(Rec("t1", "drive", "Casa-Trabajo", person = "coche", date = "2026-09-01", extra = mapOf("odo0" to "50000", "odo1" to "50030")),
            Rec("t2", "drive", "Casa-Trabajo", date = "2026-12-01", extra = mapOf("vehicle" to "v1", "odo0" to "53000", "odo1" to "53030")))
        val t = KmPace.of(v, listOf(v) + drives, emptyList(), today)!!
        assertEquals(3_030.0 / 91, t.kmPerDay, 0.0001)
    }

    @Test fun laTarjetaDelMantenimientoEnsenaLaPrevision() {
        val store = Store()
        val day0 = Format.today()
        val id = vehicle(store, km = 46_536.0)
        val v = store.data.value.records.single { it.id == id }
        val refuels = steady(v, day0.plus(-180, DateTimeUnit.DAY), day0.plus(-8, DateTimeUnit.DAY))
        store.update { it.copy(records = it.records + refuels) }
        store.saveMaintenance(Maintenance("", id, "Aceite", day0.plus(-200, DateTimeUnit.DAY).toString(), 45_000.0, 24, 15_000.0))
        store.saveMaintenance(Maintenance("", id, "Batería", day0.plus(-200, DateTimeUnit.DAY).toString(), null, 48, null))
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Mantenimiento").performClick()
        go("mant-prevision-Aceite").assertTextContains("Al ritmo actual (1.160 km/mes) llegarás a los 60.000 km de Aceite", substring = true)
        // Lo que no va por km no tiene previsión (solo su insignia).
        assertTrue(rule.onAllNodesWithTag("mant-prevision-Batería").fetchSemanticsNodes().isEmpty())
    }

    // ═════════════ 2. Repostaje desde la foto del tique y del cuentakilómetros ═════════════

    private val repsol = """
        REPSOL
        E.S. AVDA. FICTICIA 12
        CIF: A28000000
        FECHA: 05/12/2026  HORA: 18:32
        SURTIDOR: 3
        PRODUCTO: GASOLEO A
        LITROS: 42,15
        PRECIO/L: 1,459 €
        IMPORTE: 61,50 €
        BASE IMPONIBLE: 50,83
        IVA 21%: 10,67
        TOTAL: 61,50 €
    """.trimIndent()

    @Test fun tiquesDeGasolineras() {
        repsol.let(FuelTicket::parse).let { p ->
            assertEquals(42.15, p.litres); assertEquals(1_459L, p.priceMilli); assertEquals(6_150L, p.totalCents)
            assertEquals("Gasóleo A", p.product); assertEquals("Repsol", p.station); assertEquals("A28000000", p.nif)
            assertEquals("2026-12-05", p.date); assertEquals(true, p.checked)
        }
        FuelTicket.parse("CEPSA\nESTACION DE SERVICIO LA FICTICIA\nNIF B12345674\n06-12-26 09:15\nDIESEL STAR\n45,32 L x 1,389 €/L\nTOTAL EUR 62,95").let { p ->
            assertEquals(45.32, p.litres); assertEquals(1_389L, p.priceMilli); assertEquals(6_295L, p.totalCents)
            assertEquals("Gasóleo A", p.product); assertEquals("Cepsa", p.station); assertEquals("2026-12-06", p.date); assertEquals(true, p.checked)
        }
        FuelTicket.parse("bp\nBP OIL ESPAÑA (ficticia)\nUltimate Diesel\nVolumen 38,500 ltrs\nPrecio 1,599 EUR/l\nImporte 61,56\nTOTAL A PAGAR 61,56\n02/12/2026").let { p ->
            assertEquals(38.5, p.litres); assertEquals(1_599L, p.priceMilli); assertEquals(6_156L, p.totalCents)
            assertEquals("Gasóleo premium", p.product); assertEquals("BP", p.station); assertEquals(true, p.checked)
        }
        // Sin precio por litro en el tique: se calcula con litros y total (y se dice).
        FuelTicket.parse("BALLENOIL\nGasolinera automática\nSP95\nLitros 30,00\nTotal 49,47\n01/12/2026 20:05").let { p ->
            assertEquals(30.0, p.litres); assertEquals(4_947L, p.totalCents); assertEquals(1_649L, p.priceMilli)
            assertEquals(setOf("precio"), p.derived); assertNull(p.checked); assertEquals("Sin plomo 95", p.product); assertEquals("Ballenoil", p.station)
        }
        // Litros × precio que no da el total: se avisa (no se corrige solo).
        FuelTicket.parse("PLENOIL\nGASOLINA 95 E5\nCantidad: 40,00 L\nPrecio: 1,500 €/L\nImporte: 65,00 €").let { p ->
            assertEquals(40.0, p.litres); assertEquals(1_500L, p.priceMilli); assertEquals(6_500L, p.totalCents)
            assertEquals(false, p.checked); assertEquals("Plenoil", p.station); assertEquals("Sin plomo 95", p.product)
        }
        // GLP y 98, y un texto que no es un tique.
        assertEquals("GLP", FuelTicket.product("autogas glp 22,10 l"))
        assertEquals("Sin plomo 98", FuelTicket.product("efitec 98 neotech"))
        assertFalse(FuelTicket.parse("Hola, esto es una nota").foundAnything)
    }

    @Test fun cuentakilometrosSoloSiSuperaLaUltimaLecturaYSubeMenosDe2000() {
        val tablero = "ODO 46.250 km\nTRIP A 345.6 km\n18:32   21°C"
        assertEquals(46_250.0, FuelTicket.odometer(tablero, 45_000.0).km) // el parcial, la hora y la temperatura no cuentan
        assertNull(FuelTicket.odometer(tablero, 47_000.0).km)              // no supera la última lectura
        assertNull(FuelTicket.odometer(tablero, 44_000.0).km)              // sube más de 2.000 km
        assertTrue("entre 44.000 y 46.000" in FuelTicket.odometer(tablero, 44_000.0).message)
        FuelTicket.odometer(tablero, null).let { assertEquals(46_250.0, it.km); assertTrue("No hay lecturas anteriores" in it.message) }
        assertNull(FuelTicket.odometer("sin números", 45_000.0).km)
        // Última lectura: la mayor de la ficha, los repostajes, los trayectos y los gastos con km (sin el que se edita).
        val v = Rec("v1", "vehicle", "Coche", number = 45_000.0, entries = listOf(RecEntry("2026-11-01", 3_000, 45_200.0, "Peaje")))
        val r = Rec("r1", "refuel", "Coche", date = "2026-12-01", target = 45_900.0, extra = mapOf("vehicle" to "v1"))
        assertEquals(45_900.0, FuelTicket.lastReading(v, listOf(v, r), emptyList()))
        assertEquals(45_200.0, FuelTicket.lastReading(v, listOf(v, r), emptyList(), exceptId = "r1"))
    }

    @Test fun repostajeDesdeLaFotoDelTiqueYDelCuentakilometros() {
        val store = Store()
        val id = vehicle(store, km = 50_000.0)
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Repostajes").performClick()
        go("repostaje-leer-tique").performClick()
        Device.photo = "/tmp/tique-gasolinera-ficticio.jpg"; Ocr.answer = { repsol }; Ocr.gap = { com.allthis.ios.data.OcrGap(3, listOf(2)) }
        go("repostaje-tique-foto").performClick()
        rule.waitForIdle(); Ocr.gap = null
        go("repostaje-captura-mensaje").assertTextContains("No se ha podido leer la página 2.", substring = true)
        go("repostaje-captura-mensaje").assertTextContains("coincide con el total", substring = true)
        go("repostaje-litros").assertTextContains("42,15")
        go("repostaje-precio").assertTextContains("1,459")
        go("repostaje-importe").assertTextContains("61,50")
        go("repostaje-gasolinera").assertTextContains("Repsol")
        go("repostaje-producto").assertTextContains("Gasóleo A")
        assertTrue("/tmp/tique-gasolinera-ficticio.jpg" in Device.deleted) // la foto no se guarda
        // Cuentakilómetros: 50.420 km (la última lectura es la de la ficha, 50.000).
        go("repostaje-leer-km").performClick()
        Device.photo = "/tmp/tablero-ficticio.jpg"; Ocr.answer = { "50.420 km\nTRIP 12.4" }
        go("repostaje-odo-foto").performClick()
        rule.waitForIdle()
        go("repostaje-km").assertTextContains("50420")
        go("repostaje-captura-mensaje").assertTextContains("420 km desde la última lectura", substring = true)
        // Nada se ha guardado hasta pulsar «Añadir».
        assertTrue(store.data.value.records.none { it.kind == "refuel" })
        go("repostaje-guardar").performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single { it.kind == "refuel" }
        assertEquals(42.15, r.number); assertEquals(6_150L, r.amountCents); assertEquals(1_459L, RefuelPrice.of(r))
        assertEquals(50_420.0, r.target); assertEquals("Repsol", r.place); assertEquals("Gasóleo A", r.extra[FuelTicket.KEY_PRODUCT])
        assertEquals(1, store.data.value.movements.size) // a Finanzas, una vez
        assertEquals(6_150L, store.data.value.movements.single().cents)
        assertEquals(50_420.0, store.data.value.records.single { it.id == id }.number)
        // El producto entra en la copia (va en el registro).
        val back = Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), IPhoneBackup.read(IPhoneBackup.build(store.data.value, 1, FileIo::readBytes).zip).json)
        assertEquals("Gasóleo A", back.records.single { it.kind == "refuel" }.extra[FuelTicket.KEY_PRODUCT])
    }

    // ═════════════ 3. Multas ═════════════

    @Test fun plazoDelCincuentaPorCientoYDeAlegaciones() {
        assertEquals(LocalDate(2026, 4, 5), Fines.easter(2026)); assertEquals(LocalDate(2027, 3, 28), Fines.easter(2027))
        assertEquals(LocalDate(2026, 12, 21), Fines.deadline(LocalDate(2026, 12, 1)))   // 20 días naturales, lunes
        assertEquals(LocalDate(2026, 12, 14), Fines.deadline(LocalDate(2026, 11, 23)))  // cae en domingo → lunes
        assertEquals(LocalDate(2026, 12, 9), Fines.deadline(LocalDate(2026, 11, 18)))   // 8-dic festivo → 9-dic
        assertEquals(LocalDate(2027, 3, 29), Fines.deadline(LocalDate(2027, 3, 6)))     // Viernes Santo y fin de semana → lunes
        assertEquals(10_000L, Fines.reducedCents(20_000)); assertEquals(5_001L, Fines.reducedCents(10_001))
        val r = Rec("f1", Fines.KIND, "Exceso de velocidad", amountCents = 20_000, date = "2026-12-01", status = Fines.PENDING, extra = mapOf(Fines.KEY_VEHICLE to "v1"))
        assertEquals("Quedan 12 días (hasta el 21 dic 2026) · pagas 100,00 € en vez de 200,00 €", Fines.line(r, LocalDate(2026, 12, 9)))
        assertEquals("Hoy es el último día · pagas 100,00 € en vez de 200,00 €", Fines.line(r, LocalDate(2026, 12, 21)))
        assertTrue(Fines.line(r, LocalDate(2026, 12, 22))!!.startsWith("Plazo del 50 % y de alegaciones vencido"))
        // Avisos: 3 días antes y el último día; pagada o recurrida, ninguno.
        val d = AppData(records = listOf(Rec("v1", "vehicle", "Coche"), r))
        val plan = Fines.reminders(d, 9)
        assertEquals(listOf(LocalDate(2026, 12, 18), LocalDate(2026, 12, 21)), plan.map { it.at.date })
        assertTrue(plan.first().body.startsWith("Quedan 3 días para pagar la multa «Exceso de velocidad» de Coche con el 50 % (100,00 €)"), plan.first().body)
        assertTrue(Fines.reminders(d.copy(records = listOf(r.copy(status = Fines.PAID))), 9).isEmpty())
        assertTrue(Fines.reminders(d.copy(records = listOf(r.copy(status = Fines.APPEALED))), 9).isEmpty())
        // Por la planificación completa de avisos.
        val all = com.allthis.ios.data.ReminderPlan.plan(d.copy(remindersOn = true), kotlinx.datetime.LocalDateTime(LocalDate(2026, 12, 9), kotlinx.datetime.LocalTime(8, 0)))
        assertTrue(all.any { it.id == "allthis.garage.fine.f1.3" } && all.any { it.id == "allthis.garage.fine.f1.0" })
    }

    private fun dgt(notified: LocalDate) = """
        DIRECCIÓN GENERAL DE TRÁFICO
        JEFATURA PROVINCIAL DE TRÁFICO DE FICTICIA
        NOTIFICACIÓN DE DENUNCIA
        Expediente: 2812345678
        Fecha de la denuncia: 14/11/2026 10:32
        Matrícula: 1234 BCD
        Hecho denunciado: Circular a 72 km/h teniendo limitada la velocidad a 50 km/h
        Importe de la multa: 300,00 €
        Importe con reducción del 50 %: 150,00 €
        Fecha de notificación: ${ddmmyyyy(notified)}
    """.trimIndent()

    @Test fun notificacionesDeMultas() {
        FineParser.parse(dgt(LocalDate(2026, 12, 1))).let { p ->
            assertEquals("2026-12-01", p.notified); assertEquals("2026-11-14", p.infraction)
            assertEquals(30_000L, p.amountCents); assertEquals(15_000L, p.reducedCents)
            assertEquals("1234BCD", p.plate); assertEquals("2812345678", p.file)
            assertEquals("JEFATURA PROVINCIAL DE TRÁFICO DE FICTICIA", p.authority)
            assertEquals("Circular a 72 km/h teniendo limitada la velocidad a 50 km/h", p.concept)
        }
        FineParser.parse("AYUNTAMIENTO DE VILLAFICTICIA\nPolicía Local\nBoletín de denuncia nº 2026/00123\nVehículo matrícula M-1234-AB\nSanción: 200 euros\nPronto pago (reducción 50%): 100 euros").let { p ->
            assertEquals(20_000L, p.amountCents); assertEquals(10_000L, p.reducedCents); assertEquals("M-1234-AB", p.plate)
            assertEquals("2026/00123", p.file); assertEquals("AYUNTAMIENTO DE VILLAFICTICIA", p.authority); assertNull(p.notified)
        }
        // Solo el importe reducido: el total es el doble.
        assertEquals(20_000L, FineParser.parse("Importe reducido: 100,00 €").amountCents)
        assertFalse(FineParser.parse("Lista de la compra: leche y pan").foundAnything)
    }

    @Test fun pagarUnaMultaVaAFinanzasUnaVez() {
        val store = Store()
        val vid = vehicle(store)
        val fid = store.saveRec(Rec("", Fines.KIND, "Exceso de velocidad", amountCents = 20_000, date = Format.today().toString(), place = "281", status = Fines.PENDING,
            extra = mapOf(Fines.KEY_VEHICLE to vid)))
        assertTrue(store.payFine(fid, 10_000, true))
        assertFalse(store.payFine(fid, 10_000, true)) // ya pagada: no se repite
        val f = store.data.value.records.single { it.id == fid }
        assertEquals(Fines.PAID, f.status); assertEquals("10000", f.extra[Fines.KEY_PAID_CENTS])
        val v = store.data.value.records.single { it.id == vid }
        assertEquals("Multa: Exceso de velocidad · 281", v.entries.single().note); assertEquals(10_000L, v.entries.single().cents)
        assertEquals(1, store.data.value.movements.size)
        assertEquals(10_000L, store.data.value.movements.single().cents)
        assertTrue(Fines.reminders(store.data.value, 9).isEmpty())
    }

    @Test fun multaDesdeLaNotificacionHastaPagarla() {
        val store = Store()
        val id = vehicle(store)
        val notified = Format.today().plus(-2, DateTimeUnit.DAY)
        val path = "/tmp/multa-ficticia.jpg"
        FileIo.fake[path] = byteArrayOf(9, 8, 7, 6); Device.photo = path; Ocr.answer = { dgt(notified) }; Ocr.gap = { com.allthis.ios.data.OcrGap(3, listOf(2)) }
        rule.setContent { AllThisIosApp(store, Screen.Vehicle(id)) }
        rule.onNodeWithText("Multas").performClick()
        go("multa-foto").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("multa-form").fetchSemanticsNodes().isNotEmpty() }
        Ocr.gap = null; go("multa-mensaje").assertTextContains("No se ha podido leer la página 2.", substring = true)
        go("multa-mensaje").assertTextContains("guardada en Documentos", substring = true)
        go("multa-importe").assertTextContains("300,00")
        go("multa-expediente").assertTextContains("2812345678")
        go("multa-matricula").assertTextContains("1234BCD")
        assertTrue(rule.onAllNodesWithTag("multa-matricula-aviso").fetchSemanticsNodes().isEmpty()) // es la de este coche
        val end = Fines.deadline(notified)
        go("multa-plazo-previo").assertTextContains(Format.date(end.toString()), substring = true)
        go("multa-guardar").performClick()
        rule.waitForIdle()
        val f = store.data.value.records.single { it.kind == Fines.KIND }
        assertEquals(30_000L, f.amountCents); assertEquals(notified.toString(), f.date); assertEquals(id, f.extra[Fines.KEY_VEHICLE])
        assertEquals("Circular a 72 km/h teniendo limitada la velocidad a 50 km/h", f.title)
        // La notificación queda en Documentos, en «Coche», enlazada a la multa.
        val doc = store.data.value.docs.single()
        assertEquals(f.extra[Fines.KEY_DOC], doc.id); assertEquals(f.id, doc.recId); assertEquals("Coche", doc.category)
        go("multa-plazo-${f.id}").assertExists()
        // «Quedan N días (hasta el …) · pagas 150,00 € en vez de 300,00 €».
        rule.onNodeWithText(Fines.line(f, Format.today())!!).assertExists()
        assertTrue(Fines.line(f, Format.today())!!.endsWith("pagas 150,00 € en vez de 300,00 €"))
        // Pagada dentro del plazo: propone el 50 %.
        go("multa-pagada-${f.id}").performClick()
        go("multa-pago-importe-${f.id}").assertTextContains("150,00")
        go("multa-pagar-${f.id}").performClick()
        rule.waitForIdle()
        assertEquals(Fines.PAID, store.data.value.records.single { it.id == f.id }.status)
        assertEquals(15_000L, store.data.value.movements.single().cents)
        assertEquals("Multa: Circular a 72 km/h teniendo limitada la velocidad a 50 km/h · 2812345678", store.data.value.records.single { it.id == id }.entries.single().note)
    }

    @Test fun miGarajeEnsenaLasMultasPendientesYLlevaASuPestana() {
        val store = Store()
        val id = vehicle(store)
        store.saveRec(Rec("", Fines.KIND, "Aparcamiento", amountCents = 9_000, date = Format.today().toString(), status = Fines.PENDING, extra = mapOf(Fines.KEY_VEHICLE to id)))
        rule.setContent { AllThisIosApp(store, Screen.Garage) }
        go("multas-pendientes").assertExists()
        rule.onNodeWithText("pagas 45,00 € en vez de 90,00 €", substring = true).assertExists()
        go("multas-ir-Coche").performClick()
        rule.waitForIdle()
        go("multas").assertExists() // abre la pestaña «Multas» del vehículo
        // Con la matrícula de otro coche, avisa antes de guardar.
        go("multa-mano").performClick()
        go("multa-matricula").performTextReplacement("9999ZZZ")
        go("multa-matricula-aviso").assertExists()
    }
}
