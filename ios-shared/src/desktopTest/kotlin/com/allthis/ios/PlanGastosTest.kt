package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.BankCsv
import com.allthis.ios.data.Budgets
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CaptureAmount
import com.allthis.ios.data.CaptureInput
import com.allthis.ios.data.CaptureMatch
import com.allthis.ios.data.CaptureOutcome
import com.allthis.ios.data.CaptureParse
import com.allthis.ios.data.CaptureSource
import com.allthis.ios.data.CaptureTemplates
import com.allthis.ios.data.CaptureVia
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.CsvPreview
import com.allthis.ios.data.CutKind
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.FeatureState
import com.allthis.ios.data.FinStats
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.Links
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Rec
import com.allthis.ios.data.SpendCuts
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.recategorizeCaptured
import com.allthis.ios.data.setCaptureNotify
import com.allthis.ios.data.setCapturePaused
import com.allthis.ios.data.setCaptureShortcutLink
import com.allthis.ios.data.setCaptureSource
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Captura automática de gastos con Apple Pay (10-dic, plan 3.1 y docs/IOS_CAPTURA_GASTOS_ENCARGO.md): lector de avisos por
 * plantillas, importes europeos, conciliación entre fuentes, clasificación que aprende, buzón de Recordatorios, archivos de la
 * acción «Registrar gasto en AllThis», «Probar», la pantalla y «Dónde puedes recortar». Datos ficticios.
 */
class PlanGastosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-plan-gastos").toFile().path)
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); TechLogDisk.reset(); TechLog.resetSession(); HostEnv.reset()
        ExpenseDrop.reset(); Clipboard.text = null; Links.opened = null
    }

    @After fun despues() { Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); AppleReminders.reset(); ExpenseDrop.reset() }

    /** Todo el texto del nodo y de sus hijos (las tarjetas y listas no juntan el texto de dentro). */
    private fun textOf(tag: String): String {
        fun all(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (if (n.config.contains(SemanticsProperties.Text)) n.config[SemanticsProperties.Text].map { it.text } else emptyList()) + n.children.flatMap { all(it) }
        return all(rule.onNodeWithTag(tag).fetchSemanticsNode()).joinToString(" ")
    }

    /** Buzón de gastos preparado (permiso concedido y lista creada). Devuelve el id de la lista. */
    private fun preparado(store: Store): String {
        AppleReminders.access = CalAccess.GRANTED
        var msg = ""
        Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { msg = it }
        assertTrue(msg.contains("AllThis · Gastos"), msg)
        return store.data.value.reminderListIds.getValue(ExpenseCapture.INBOX_KEY)
    }

    private fun json(vararg kv: Pair<String, String>) =
        "{\"v\":1,\"tipo\":\"gasto\"," + kv.joinToString(",") { (k, v) -> "\"$k\":\"" + v.replace("\"", "\\\"") + "\"" } + "}"

    private fun input(source: String, at: Long, title: String = "", subtitle: String = "", body: String = "", amount: String = "", merchant: String = "", card: String = "", id: String = "m$at") =
        CaptureInput(source, CaptureVia.REMINDER, title, subtitle, body, amount, merchant, card, at = at, msgId = id)

    private fun pay(i: CaptureInput) = assertIs<CaptureParse.Payment>(CaptureTemplates.parse(i))

    // ───────────── Importes europeos ─────────────

    @Test fun importesEuropeosEnCentimos() {
        assertEquals(1_250, CaptureAmount.find("12,50 €")!!.cents)
        assertEquals(123_456, CaptureAmount.find("Cargo de 1.234,56 EUR en tu tarjeta")!!.cents)
        assertEquals(1_250, CaptureAmount.find("12.50 EUR")!!.cents)
        assertEquals(480, CaptureAmount.find("€4.80 at Mercadona")!!.cents)
        assertEquals(480, CaptureAmount.find("4,80€")!!.cents)
        assertEquals(123_456, CaptureAmount.find("1 234,56 €")!!.cents)
        assertEquals(1_200, CaptureAmount.find("12 €")!!.cents)
        // 16-dic: con el iPhone en inglés, los miles van con coma. Antes: 1,23 € y 234,56 €.
        assertEquals(123_456, CaptureAmount.find("€1,234.56 at Ikea")!!.cents)
        assertEquals(123_456, CaptureAmount.find("You paid 1,234.56 €")!!.cents)
        assertEquals(123_456, CaptureAmount.field("$1,234.56")!!.cents)
        assertEquals(1_234_567, CaptureAmount.find("12.345,67 €")!!.cents)
        // El número de la tarjeta no se pega al importe. Antes: 321 100,00 €.
        assertEquals(10_000, CaptureAmount.find("Tarjeta 4321 100 €")!!.cents)
        assertEquals(480, CaptureAmount.find("Total: €4.80, gracias.")!!.cents)
        assertEquals("USD", CaptureAmount.find("$9.99")!!.currency)
        assertTrue(CaptureAmount.find("+12,34 €")!!.plus)
        assertTrue(CaptureAmount.find("-12,34 €")!!.minus)
        assertNull(CaptureAmount.find("Sin importe"))
        // El campo «Importe» de Atajos, con o sin símbolo.
        assertEquals(1_234, CaptureAmount.field("12,34 €")!!.cents)
        assertEquals(1_250, CaptureAmount.field("12.50")!!.cents)
        assertEquals(123_456, CaptureAmount.field("1.234,56")!!.cents)
        assertNull(CaptureAmount.field("0"))
        assertNull(CaptureAmount.field("doce"))
    }

    // ───────────── Plantillas ─────────────

    @Test fun plantillaDeWalletTarjetaComercioEImporte() {
        val p = pay(input(CaptureSource.WALLET, 1, title = "Kutxabank", subtitle = "Mercadona, Bilbao", body = "12,34 €"))
        assertEquals(1_234, p.cents); assertEquals("Mercadona", p.merchant); assertEquals("", p.status); assertFalse(p.refund)
        assertEquals("Café Iruña", CaptureTemplates.walletMerchant("Café Iruña · Bilbao"))
        assertEquals("Zara", CaptureTemplates.walletMerchant("Zara – Moda"))
        // «+» delante = devolución.
        assertTrue(pay(input(CaptureSource.WALLET, 1, title = "Kutxabank", subtitle = "Zara", body = "+5,00 €")).refund)
        // Sin comercio: por revisar.
        assertEquals(MoveKind.REVIEW, pay(input(CaptureSource.WALLET, 1, title = "Kutxabank", body = "7,00 €")).status)
        // Sin importe: no se guarda.
        assertEquals(CaptureParse.Skip("sin-importe"), CaptureTemplates.parse(input(CaptureSource.WALLET, 1, title = "Kutxabank", subtitle = "Mercadona")))
    }

    @Test fun plantillaDeTransaccionQuedaDetectada() {
        val p = pay(input(CaptureSource.TRANSACTION, 1, amount = "12,34 €", merchant = "MERCADONA", card = "Kutxabank Visa"))
        assertEquals(1_234, p.cents); assertEquals("MERCADONA", p.merchant); assertEquals(MoveKind.PENDING, p.status)
        assertFalse(pay(input(CaptureSource.TRANSACTION, 1, amount = "+3,00 €", merchant = "Zara")).refund, "Transacción no avisa de devoluciones")
    }

    @Test fun kutxabankGenericaYTolerante() {
        val p = pay(input(CaptureSource.KUTXABANK, 1, title = "Kutxabank", body = "Compra con tarjeta ****1234 en MERCADONA BILBAO por 23,45 €"))
        assertEquals(2_345, p.cents); assertEquals("MERCADONA BILBAO", p.merchant); assertEquals("1234", p.card); assertEquals("", p.status)
        // Sin palabras de pago ni comercio: si duda, por revisar (nunca inventa).
        assertEquals(MoveKind.REVIEW, pay(input(CaptureSource.KUTXABANK, 1, title = "Kutxabank", body = "23,45 €")).status)
        // Códigos, saldo e ingresos: fuera.
        assertEquals(CaptureParse.Skip("sensible", true), CaptureTemplates.parse(input(CaptureSource.KUTXABANK, 1, body = "Tu código de verificación es 123456 para la compra de 12,00 €")))
        assertEquals(CaptureParse.Skip("sensible", true), CaptureTemplates.parse(input(CaptureSource.KUTXABANK, 1, body = "OTP 556677: confirma el pago de 9,99 €")))
        assertEquals(CaptureParse.Skip("no-es-un-pago"), CaptureTemplates.parse(input(CaptureSource.KUTXABANK, 1, body = "Tu saldo disponible es 1.234,00 €")))
        assertEquals(CaptureParse.Skip("no-es-un-gasto"), CaptureTemplates.parse(input(CaptureSource.KUTXABANK, 1, body = "Has recibido una transferencia de 50,00 €")))
        assertTrue(pay(input(CaptureSource.KUTXABANK, 1, body = "Operación denegada con tarjeta ****1234 en ZARA por 20,00 €")).declined)
        assertEquals(MoveKind.PENDING, pay(input(CaptureSource.BANK, 1, body = "Compra pendiente en IKEA por 80,00 €")).status)
        // La fuente que dice el atajo, con alias.
        assertEquals(CaptureSource.KUTXABANK, CaptureSource.normalize("Kutxa", true, false))
        assertEquals(CaptureSource.TRANSACTION, CaptureSource.normalize("Transacción", false, true))
        assertEquals(CaptureSource.WALLET, CaptureSource.normalize("", true, false))
        assertEquals(CaptureSource.TRANSACTION, CaptureSource.normalize("", false, true))
    }

    // ───────────── Buzón de Recordatorios: importación y persistencia ─────────────

    @Test fun importaDesdeRecordatoriosYPersiste() {
        val store = Store()
        val list = preparado(store)
        val t = Store.now() - 60_000
        val id = AppleReminders.putInbox(list, "AT|gasto", json("fuente" to "wallet-aviso", "titulo" to "Kutxabank", "subtitulo" to "Mercadona, Bilbao", "cuerpo" to "12,34 €"), t)
        Inboxes.sync(store, AppTrigger.MANUAL)
        val m = store.data.value.movements.single()
        assertEquals(1_234, m.cents); assertEquals("Comida", m.category); assertEquals("Mercadona", m.merchant); assertEquals(t, m.createdAt)
        assertTrue(m.source.startsWith("auto:wallet-aviso:"))
        // Completado en Recordatorios, nunca borrado.
        assertTrue(id in AppleReminders.completed); assertTrue(AppleReminders.stored.any { it.id == id })
        val e = store.data.value.captureLog.single()
        assertEquals(CaptureOutcome.SAVED, e.outcome); assertEquals(m.id, e.movementId); assertEquals("titulo,subtitulo,cuerpo", e.fields)
        // Se guarda en el archivo: otra Store lo lee igual.
        val again = Store()
        assertEquals(listOf(m.id), again.data.value.movements.map { it.id })
        assertEquals(1, again.data.value.captureLog.size)
        // Si iCloud cambia el id del recordatorio, no se repite.
        AppleReminders.completed.clear()
        AppleReminders.changeId(id)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(1, store.data.value.movements.size)
        // El registro técnico no lleva importe ni comercio.
        val log = TechLog.lines().joinToString("\n")
        assertTrue(log.contains("gastos · guardado"), log)
        assertFalse(log.contains("Mercadona") || log.contains("12,34") || log.contains("Kutxabank"), log)
    }

    @Test fun formatosAntiguosDelBuzon() {
        val store = Store()
        val list = preparado(store)
        AppleReminders.putInbox(list, "AT|gasto|4,80|Panadería", "", Store.now() - 3_000)
        AppleReminders.putInbox(list, "Atajo", "allthis://gasto?importe=7,50&comercio=Farmacia%20Sol&origen=transaccion", Store.now() - 2_000)
        Inboxes.sync(store, AppTrigger.MANUAL)
        val ms = store.data.value.movements.sortedBy { it.createdAt }
        assertEquals(listOf(480L, 750L), ms.map { it.cents })
        assertEquals("Salud", ms[1].category); assertEquals(MoveKind.PENDING, ms[1].status)
    }

    @Test fun unGastoEnOtraListaEsperaAlBuzonDeGastos() {
        val store = Store()
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, "bandeja") { }
        val bandeja = store.data.value.reminderListIds.getValue("bandeja")
        val id = AppleReminders.putInbox(bandeja, "AT|gasto", json("importe" to "4,80", "comercio" to "Bar"), Store.now() - 1_000)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertTrue(store.data.value.movements.isEmpty())
        assertFalse(id in AppleReminders.completed, "se queda pendiente: el buzón de gastos pide su propio consentimiento")
        preparado(store)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(1, store.data.value.movements.size)
        assertTrue(id in AppleReminders.completed)
    }

    @Test fun buzonSinPermisoNoPideNadaYLoDice() {
        val store = Store()
        AppleReminders.access = CalAccess.UNKNOWN
        AppleReminders.grantOnRequest = false
        var msg = ""
        Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { msg = it }
        assertTrue(msg.contains("denegado"), msg)
        assertFalse(ExpenseCapture.INBOX_KEY in store.data.value.reminderListIds)
        // Dentro de LiveContainer sin la clave del permiso: ni se pide.
        AppleReminders.reset(); AppleReminders.blockedReason = "LiveContainer no declara el permiso de Recordatorios."
        Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { msg = it }
        assertEquals(0, AppleReminders.requests); assertTrue(msg.contains("LiveContainer"))
        // Preparado y después quitado en Ajustes: la revisión no lee nada ni falla.
        AppleReminders.reset()
        preparado(store)
        AppleReminders.access = CalAccess.DENIED
        Inboxes.sync(store, AppTrigger.FOREGROUND)
        assertNotNull(Inboxes.status.value.skipped)
        assertTrue(store.data.value.movements.isEmpty())
    }

    // ───────────── Duplicados y conciliación ─────────────

    @Test fun walletYTransaccionDelMismoPagoSeJuntan() {
        val store = Store()
        val t = Store.now() - 600_000
        // Primero Transacción (detectado) y después el aviso de Wallet: se confirma, no se duplica.
        assertEquals(CaptureOutcome.DETECTED, ExpenseCapture.ingest(store, input(CaptureSource.TRANSACTION, t, amount = "12,34 €", merchant = "MERCADONA", card = "Visa")).code)
        val r = ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t + 90_000, title = "Kutxabank", subtitle = "Mercadona, Bilbao", body = "12,34 €"))
        assertEquals(CaptureOutcome.MERGED, r.code)
        val m = store.data.value.movements.single()
        assertEquals("", m.status); assertEquals("Comida", m.category)
        assertEquals(setOf(CaptureSource.TRANSACTION, CaptureSource.WALLET), CaptureMatch.sourcesOf(store.data.value, m))
        // Y el aviso de Kutxabank del mismo pago también se junta.
        assertEquals(CaptureOutcome.MERGED, ExpenseCapture.ingest(store, input(CaptureSource.KUTXABANK, t + 120_000, body = "Compra con tarjeta ****1234 en MERCADONA BILBAO por 12,34 €")).code)
        assertEquals(1, store.data.value.movements.size)
        assertEquals("1234", store.data.value.movements.single().card)
        // Fuera de los 10 minutos ya es otro pago.
        assertEquals(CaptureOutcome.SAVED, ExpenseCapture.ingest(store, input(CaptureSource.KUTXABANK, t + 20 * 60_000, body = "Compra en MERCADONA BILBAO por 12,34 €")).code)
        assertEquals(2, store.data.value.movements.size)
    }

    @Test fun dosComprasIgualesDeVerdadNuncaSeBorran() {
        val store = Store()
        val t = Store.now() - 600_000
        ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, title = "Kutxabank", subtitle = "Café Iruña", body = "1,80 €"))
        ExpenseCapture.ingest(store, input(CaptureSource.TRANSACTION, t + 5_000, amount = "1,80 €", merchant = "CAFE IRUNA"))
        ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t + 60_000, title = "Kutxabank", subtitle = "Café Iruña", body = "1,80 €"))
        ExpenseCapture.ingest(store, input(CaptureSource.TRANSACTION, t + 65_000, amount = "1,80 €", merchant = "CAFE IRUNA"))
        val ms = store.data.value.movements
        assertEquals(2, ms.size, "dos cafés: dos gastos, cada uno con su Wallet y su Transacción")
        assertTrue(ms.all { it.status == "" })
        assertEquals(360, FinStats.sums(ms).first)
        assertTrue(store.data.value.heldMovements.isEmpty())
        // El mismo mensaje dos veces sí es repetido.
        val again = ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, title = "Kutxabank", subtitle = "Café Iruña", body = "1,80 €"))
        assertEquals(CaptureOutcome.REPEATED, again.code)
        assertEquals(2, store.data.value.movements.size)
    }

    @Test fun mismoImporteConOtroComercioEsPosibleDuplicado() {
        val store = Store()
        val t = Store.now() - 600_000
        ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, title = "Kutxabank", subtitle = "Bar Txoko", body = "5,00 €"))
        assertEquals(CaptureOutcome.DOUBT, ExpenseCapture.ingest(store, input(CaptureSource.TRANSACTION, t + 30_000, amount = "5,00 €", merchant = "ZARA")).code)
        assertEquals(1, store.data.value.movements.size)
        val held = store.data.value.heldMovements.single()
        assertEquals(MoveKind.DUPLICATE, held.status)
        // No cuenta en los totales hasta que la persona diga «Es distinto».
        assertEquals(500, FinStats.sums(store.data.value.movements + store.data.value.heldMovements).first)
    }

    @Test fun gastoApuntadoAManoSeCompletaConElAviso() {
        val store = Store()
        store.addMovement(2_000, false, "Otros", "", Format.today().toString())
        val t = store.data.value.movements.single().createdAt
        assertEquals(CaptureOutcome.MERGED, ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t + 60_000, title = "Kutxabank", subtitle = "Decathlon", body = "20,00 €")).code)
        val m = store.data.value.movements.single()
        assertEquals("Decathlon", m.merchant); assertEquals("Ropa", m.category)
    }

    // ───────────── Clasificación que aprende ─────────────

    @Test fun laClasificacionAprendeDeLasCorrecciones() {
        val store = Store()
        val t = Store.now() - 3_600_000
        val r = ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, title = "Kutxabank", subtitle = "Frutas Pepe", body = "3,00 €"))
        assertEquals("Otros", store.data.value.movements.single().category)
        store.recategorizeCaptured(r.movementId!!, "Comida")
        assertEquals("Comida", store.data.value.movements.single().category)
        assertTrue(store.data.value.merchantRules.any { it.key == "frutas pepe" && it.category == "Comida" })
        ExpenseCapture.ingest(store, input(CaptureSource.KUTXABANK, t + 3_600_000, body = "Compra en FRUTAS PEPE por 4,10 €"))
        assertEquals(listOf("Comida", "Comida"), store.data.value.movements.map { it.category })
    }

    // ───────────── Devoluciones y rechazados ─────────────

    @Test fun devolucionesRestanDelGasto() {
        val store = Store()
        val t = Store.now() - 3_600_000
        ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, title = "Kutxabank", subtitle = "Zara", body = "30,00 €"))
        assertEquals(CaptureOutcome.REFUND, ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t + 1_800_000, title = "Kutxabank", subtitle = "Zara", body = "+30,00 €")).code)
        val refund = store.data.value.movements.single { it.kind == MoveKind.REFUND }
        assertTrue(refund.income); assertEquals("Ropa", refund.category)
        assertEquals(0, FinStats.sums(store.data.value.movements).first)
    }

    @Test fun unPagoRechazadoNoCuenta() {
        val store = Store()
        val t = Store.now() - 600_000
        ExpenseCapture.ingest(store, input(CaptureSource.TRANSACTION, t, amount = "20,00 €", merchant = "ZARA"))
        assertEquals(1, ExpenseCapture.unconfirmed(store.data.value).size)
        val r = ExpenseCapture.ingest(store, input(CaptureSource.KUTXABANK, t + 20_000, body = "Operación denegada con tarjeta ****1234 en ZARA por 20,00 €"))
        assertEquals(CaptureOutcome.DECLINED_HELD, r.code)
        assertTrue(store.data.value.movements.isEmpty())
        assertEquals(MoveKind.CANCELLED, store.data.value.heldMovements.single().status, "pasa a «No cuentan», no se borra")
        // Un rechazado sin nada detectado no guarda nada.
        assertEquals(CaptureOutcome.DECLINED, ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, title = "Kutxabank", subtitle = "Ikea", body = "Pago rechazado 80,00 €")).code)
        assertTrue(store.data.value.movements.isEmpty())
    }

    // ───────────── Acción «Registrar gasto en AllThis» (archivos) y JSON roto ─────────────

    @Test fun archivosDeLaAccionYJsonRoto() {
        val store = Store()
        val t = Store.now() - 30_000
        ExpenseDrop.put("gasto-1.json", """{"v":1,"tipo":"gasto","fuente":"transaccion","importe":"8,90 €","comercio":"REPSOL","creado":"$t"}""", t)
        ExpenseDrop.put("gasto-2.json", """{"v":1,"tipo":"gasto","importe": 12,}""", t + 1)
        ExpenseDrop.put("gasto-3.json", """{"v":7,"tipo":"gasto","importe":"1,00"}""", t + 2)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        val m = store.data.value.movements.single()
        assertEquals(890, m.cents); assertEquals("Transporte", m.category); assertEquals(MoveKind.PENDING, m.status); assertEquals(t, m.createdAt)
        assertEquals(listOf("gasto-1.json"), ExpenseDrop.done)
        assertEquals(listOf("gasto-2.json", "gasto-3.json"), ExpenseDrop.failed, "lo ilegible se aparta (.error), no se borra")
        assertTrue(store.data.value.captureLog.any { it.outcome == CaptureOutcome.BROKEN && it.via == CaptureVia.ACTION })
        assertTrue(store.data.value.captureLog.any { it.outcome == "version-7" })
        // Volver a primer plano no repite nada.
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(1, store.data.value.movements.size)
        // Una carpeta que no se puede leer no rompe nada.
        ExpenseDrop.readFails = true
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(1, store.data.value.movements.size)
    }

    @Test fun enModoDirectoLasAccionesYaEstan() {
        val direct = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())
        assertEquals(FeatureState.YES, InstallModes.features(direct).first { it.key == "acciones" }.state)
        val lc = HostInfo(InstallMode.LIVECONTAINER, "LiveContainer", "3.8.0", "AllThis.app", null, "27.0", InstallModes.keysOfInterest.toSet())
        assertEquals(FeatureState.NO, InstallModes.features(lc).first { it.key == "acciones" }.state)
    }

    // ───────────── Ajustes: pausa, fuentes, aviso y enlace del atajo ─────────────

    @Test fun pausaFuentesAvisoYEnlace() {
        val store = Store()
        val t = Store.now() - 60_000
        store.setCapturePaused(true)
        assertEquals(CaptureOutcome.PAUSED, ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, subtitle = "Mercadona", body = "1,00 €")).code)
        store.setCapturePaused(false)
        store.setCaptureSource(CaptureSource.KUTXABANK, false)
        assertEquals(CaptureOutcome.SOURCE_OFF, ExpenseCapture.ingest(store, input(CaptureSource.KUTXABANK, t, body = "Compra en BAR por 1,00 €")).code)
        assertTrue(store.data.value.movements.isEmpty())
        store.setCaptureSource(CaptureSource.KUTXABANK, true)
        store.setCaptureNotify(true)
        assertTrue(ExpenseDrop.notifyFlag)
        val r = ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, subtitle = "Mercadona", body = "2,00 €"))
        val notice = store.data.value.financeNotices.single { it.id == "captura|${r.movementId}" }
        assertEquals("Gasto anotado", notice.title); assertTrue(notice.body.contains("2,00 €"))
        assertNotNull(store.setCaptureShortcutLink("https://ejemplo.com/atajo"))
        assertNull(store.setCaptureShortcutLink("https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef"))
        assertTrue(ExpenseCapture.importLink(store.data.value.capture.shortcutLink).startsWith("shortcuts://import-shortcut?url=https%3A%2F%2Fwww.icloud.com%2Fshortcuts%2F"))
        // Los ajustes nuevos van en la copia.
        val back = kotlinx.serialization.json.Json.decodeFromString(AppData.serializer(), kotlinx.serialization.json.Json.encodeToString(AppData.serializer(), store.data.value))
        assertEquals(store.data.value.capture, back.capture); assertEquals(store.data.value.captureLog, back.captureLog)
        // Al juntar una copia, el historial se junta sin contarse como elementos y no pasa del máximo.
        val mine = AppData(captureLog = (1..150).map { com.allthis.ios.data.CaptureEntry("a$it", it.toLong(), "wallet-aviso", "recordatorio", "guardado") })
        val theirs = AppData(captureLog = (1..150).map { com.allthis.ios.data.CaptureEntry("b$it", 1_000L + it, "transaccion", "accion", "detectado") })
        val merged = com.allthis.ios.data.BackupMerge.fill(mine, theirs)
        assertEquals(ExpenseCapture.MAX_LOG, merged.data.captureLog.size); assertEquals(0, merged.items)
        assertEquals(1_150L, merged.data.captureLog.last().at)
    }

    // ───────────── Extracto CSV, presupuestos y enlaces ─────────────

    @Test fun elExtractoNoDuplicaLoCapturadoYLosPresupuestosAvisan() {
        val store = Store()
        val day = LocalDate.parse(Format.today().toString())
        store.update { it.copy(records = it.records + Rec("b1", "budget", "Comida", amountCents = 10_000)) }
        val t = Store.now() - 60_000
        ExpenseCapture.ingest(store, input(CaptureSource.WALLET, t, title = "Kutxabank", subtitle = "Mercadona", body = "85,00 €"))
        val d = store.data.value.movements.single().date
        val next = LocalDate.parse(d).let { kotlinx.datetime.LocalDate.fromEpochDays(it.toEpochDays() + 1) }
        val csv = "Fecha;Concepto;Importe\n${next.day.toString().padStart(2, '0')}/${(next.month.ordinal + 1).toString().padStart(2, '0')}/${next.year};COMPRA TARJ MERCADONA;-85,00"
        val prev = BankCsv.preview(BankCsv.parse(csv).rows, store.data.value)
        assertEquals(CsvPreview.Status.MAYBE_DUPLICATE, prev.single().status)
        val alerts = Budgets.newAlerts(store.data.value, day.year, day.month.ordinal + 1, Store.now())
        assertEquals(listOf(80), alerts.map { it.level })
        assertEquals(Budgets.levels, listOf(50, 80, 100))
    }

    @Test fun enlaceDeAvisoRellenaLaVistaPrevia() {
        val e = assertIs<Incoming.Expense>(IncomingLinks.parse("allthis://aviso?app=Kutxabank&texto=Compra%20en%20MERCADONA%20por%2012,34%20%E2%82%AC"))
        assertEquals(1_234, e.cents); assertEquals("MERCADONA", e.merchant); assertEquals("Kutxabank", e.origin)
        val g = assertIs<Incoming.Expense>(IncomingLinks.parse("allthis://gasto?importe=4,80&comercio=Bar&tarjeta=1234&origen=transaccion"))
        assertEquals(480, g.cents); assertEquals("1234", g.card); assertEquals("transaccion", g.origin)
    }

    // ───────────── Probar ─────────────

    @Test fun probarSinBuzonYConBuzonNoDejaNada() {
        val store = Store()
        var msg = ""
        ExpenseCapture.selfTest(store) { msg = it }
        assertTrue(msg.contains("se ha quitado"), msg)
        assertTrue(store.data.value.movements.isEmpty())
        val list = preparado(store)
        ExpenseCapture.selfTest(store) { msg = it }
        assertTrue(msg.contains("Recordatorios"), msg)
        assertTrue(store.data.value.movements.isEmpty() && store.data.value.heldMovements.isEmpty())
        val r = AppleReminders.stored.last { it.listId == list }
        assertTrue(r.id in AppleReminders.completed, "el recordatorio de prueba queda completado, no borrado")
        // La prueba no sale en el historial (es de ejemplo).
        assertTrue(store.data.value.captureLog.all { it.isDemo })
    }

    // ───────────── Dónde puedes recortar ─────────────

    private var n = 0
    private fun mv(cents: Long, date: String, merchant: String, category: String = "Comida", demo: Boolean = false) =
        Movement("x${n++}", cents, false, category, merchant, date, n.toLong(), merchant = merchant, isDemo = demo)

    @Test fun dondePuedesRecortar() {
        val today = LocalDate(2026, 12, 20)
        val ms = mutableListOf<Movement>()
        listOf("2026-09", "2026-10", "2026-11").forEach { m -> ms += mv(10_000, "$m-05", "MERCADONA"); ms += mv(3_000, "$m-10", "CINES YELMO", "Ocio") }
        ms += mv(18_000, "2026-12-04", "MERCADONA"); ms += mv(1_000, "2026-12-06", "CINES YELMO", "Ocio")
        (0 until 7).forEach { ms += mv(180, "2026-12-${(10 + it).toString().padStart(2, '0')}", "CAFETERIA LUNA") }
        ms += mv(99_999, "2026-12-07", "DEMO", demo = true)
        val subs = listOf(
            Rec("s1", "subscription", "Netflix", status = "Mes", amountCents = 1_299, date = "2026-01-15"),
            Rec("s2", "subscription", "HBO Max", status = "Mes", amountCents = 999, date = "2026-01-20"),
            Rec("s3", "subscription", "Gimnasio Fit", status = "Mes", amountCents = 3_990, date = "2026-01-01"),
        )
        val r = SpendCuts.build(AppData(movements = ms, records = subs), today)
        assertEquals(3, r.monthsBack)
        assertEquals("Comida", r.categories.first().key)
        assertEquals(19_260, r.categories.first().now, "sin el gasto de ejemplo")
        assertEquals(10_000, r.categories.first().avg)
        assertEquals("+93 %", SpendCuts.change(r.categories.first()))
        assertEquals("Ocio", r.least.first().key)
        assertEquals("Mercadona", r.merchants.first().key)
        val kinds = r.tips.associateBy { it.key }
        assertEquals(CutKind.SUB_OVERLAP, kinds.getValue("solape:vídeo").kind); assertEquals(999, kinds.getValue("solape:vídeo").savingCents)
        assertEquals(3_990, kinds.getValue("cara:s3").savingCents)
        assertEquals(8_000, kinds.getValue("sube:mercadona").savingCents)
        assertEquals(630, kinds.getValue("poco:cafeteria luna").savingCents)
        assertTrue(r.totalSaving >= 999 + 3_990 + 8_000 + 630)
        assertEquals(r.tips.sortedByDescending { it.savingCents }, r.tips)
    }

    // ───────────── Pantallas ─────────────

    @Test fun pantallaDeCapturaPrepararProbarYCorregir() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.BankCapture) }
        rule.waitForIdle()
        assertTrue(textOf("captura-modo").contains("Instalada directamente"))
        assertTrue(textOf("captura-accion").startsWith("Disponible"))
        // Preparar el buzón: primero se explica qué hace y después se pide el permiso.
        rule.onNodeWithTag("captura-buzon-preparar").performScrollTo().performClick()
        rule.onNodeWithTag("captura-buzon-aviso").assertExists()
        assertEquals(0, AppleReminders.requests)
        rule.onNodeWithTag("captura-buzon-seguir").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(textOf("captura-buzon-estado").startsWith("Preparado"), textOf("captura-buzon-estado"))
        // Llega un aviso de Wallet y se revisa.
        val list = store.data.value.reminderListIds.getValue(ExpenseCapture.INBOX_KEY)
        AppleReminders.putInbox(list, "AT|gasto", json("fuente" to "wallet-aviso", "titulo" to "Kutxabank", "subtitulo" to "Frutas Pepe", "cuerpo" to "3,40 €"), Store.now() - 5_000)
        rule.onNodeWithTag("captura-revisar").performScrollTo().performClick()
        rule.waitForIdle()
        val e = store.data.value.captureLog.single()
        assertTrue(textOf("captura-fuente-ultimo-wallet-aviso").contains("3,40 €"))
        assertTrue(textOf("captura-diagnostico-ultimo").contains("titulo,subtitulo,cuerpo"))
        // Corregir la categoría desde el historial: aprende el comercio.
        rule.onNodeWithTag("captura-categoria-${e.id}").performScrollTo().performClick()
        rule.onAllNodesWithText("Ocio").onFirst().performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("Ocio", store.data.value.movements.single().category)
        rule.onNodeWithTag("captura-regla-frutas pepe").performScrollTo()
        // Probar: no deja nada.
        rule.onNodeWithTag("captura-probar").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(textOf("captura-mensaje").contains("se ha quitado"), textOf("captura-mensaje"))
        assertEquals(1, store.data.value.movements.size)
        // Pausar desde el interruptor.
        rule.onNodeWithTag("captura-activa").performScrollTo().onChildren().filterToOne(isToggleable()).performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.capture.paused)
        // El asistente cambia de automatización.
        rule.onNodeWithText("Kutxabank").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(textOf("captura-pasos").contains("Buzón › Configurar notificaciones › Tarjetas"))
        assertTrue(textOf("captura-pasos").contains("Registrar gasto en AllThis"), "instalada directamente, la receta usa la acción")
        // Enlace de iCloud y «Añadir el atajo».
        rule.onNodeWithTag("captura-atajo-enlace").performScrollTo().performTextReplacement("https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef")
        rule.onNodeWithTag("captura-atajo-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        // 0.14: se abre directamente el enlace de iCloud; shortcuts://import-shortcut queda como alternativa.
        rule.onNodeWithTag("captura-atajo-anadir").performScrollTo().performClick()
        assertEquals("https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef", Links.opened)
        rule.onNodeWithTag("captura-atajo-alternativa").performScrollTo().performClick()
        assertTrue(Links.opened!!.startsWith("shortcuts://import-shortcut?url="))
    }

    @Test fun pantallaDentroDeLiveContainerExplicaLoQueNoSePuede() {
        HostEnv.current = HostInfo(InstallMode.LIVECONTAINER, "LiveContainer", "3.8.0", "AllThis.app", null, "27.0", InstallModes.keysOfInterest.toSet() - InstallModes.ALARMS_KEY)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.BankCapture) }
        rule.waitForIdle()
        assertTrue(textOf("captura-accion").contains("LiveContainer #1567"))
        assertTrue(textOf("captura-pasos").contains("AllThis · Gastos"))
        assertTrue(textOf("captura-atajo-sin").contains("iOS no deja que una app cree atajos"))
    }

    @Test fun recortarDesdeFinanzas() {
        val store = Store()
        val today = Format.today()
        val ym = today.toString().take(7)
        store.update { it.copy(movements = listOf(Movement("a", 4_000, false, "Comida", "Mercadona", "$ym-01", 1, merchant = "MERCADONA"))) }
        rule.setContent { AllThisIosApp(store, Screen.Finance) }
        rule.waitForIdle()
        rule.onNodeWithTag("finanzas-mas").performClick()
        rule.onNodeWithText("Dónde puedes recortar ›").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("recortar-categoria-Comida").assertExists()
        rule.onNodeWithTag("recortar-comercio-Mercadona").assertExists()
        assertTrue(textOf("recortar-base").contains("ningún mes anterior"))
    }
}
