package com.allthis.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Device
import com.allthis.ios.data.Format
import com.allthis.ios.data.Gtin
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.OpenPrices
import com.allthis.ios.data.PhotoActions
import com.allthis.ios.data.PriceAlerts
import com.allthis.ios.data.PriceOffer
import com.allthis.ios.data.PricePoint
import com.allthis.ios.data.PriceSource
import com.allthis.ios.data.ProductGuess
import com.allthis.ios.data.ProductLook
import com.allthis.ios.data.ProductVision
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.applyPhotoActions
import com.allthis.ios.data.keepSeenPrice
import com.allthis.ios.data.undoPhotoBatch
import com.allthis.ios.ui.PriceCompareScreen
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reconocer un producto en una foto, alertas al actualizar y precios del tique (encargo de Codex, 19-dic). Datos ficticios. */
class ProductosYAlertasTest {
    @get:Rule val rule = createComposeRule()
    private val fetch = OpenPrices.fetch
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-productos").toFile().path); Device.deleted.clear(); Ocr.calls.clear(); OpenPrices.fetch = { null } }
    @After fun despues() { Device.photo = null; Ocr.answer = null; Ocr.hold = false; ProductVision.answer = null; OpenPrices.fetch = fetch; NodeLock.lockAll() }

    private val ean = "8410000000016".let { b -> b.dropLast(1) + Gtin.checkDigit(b.dropLast(1)) }
    private val code = (Gtin.check(ean) as Gtin.Check.Ok).code
    private val hoy = LocalDate(2026, 12, 19)
    private fun deseo(id: String = "w", cents: Long? = 500, target: Double? = null, done: Boolean = false) = Rec(id, "wish", "Aceite de prueba", place = "Antes", amountCents = cents, target = target, done = done, note = "Código EAN-13 $ean\nPrecio de 2026-10-01 en Open Prices")
    private fun oferta(tienda: String, cents: Long, fecha: String, gtin: String = ean, moneda: String = "EUR") = PriceOffer(PriceSource.HISTORIC.name, tienda, cents, moneda, gtin, date = fecha, place = "Vitoria")
    private fun juzgar(r: Rec, vararg o: PriceOffer) = PriceAlerts.judge(PriceAlerts.Watched(r, code), o.toList(), hoy)

    // ── Alertas ──
    @Test fun soloDeseosConCodigoYSinComprar() {
        val s = Store(); s.update { it.copy(records = listOf(deseo("a"), deseo("b", done = true), Rec("c", "wish", "Sin código"), Rec("d", "wish", "Mal", note = "Código EAN-13 8410000000019"))) }
        assertEquals(listOf("a"), PriceAlerts.watched(s.data.value).map { it.rec.id })
    }

    @Test fun mandaElUltimoPrecioDeCadaTiendaYSoloLosRecientes() {
        // En A hubo uno más bajo, pero ya subió; el de C es viejo, el de D del futuro y el de E es de otro producto.
        val r = juzgar(deseo(), oferta("A", 300, "2026-11-01"), oferta("A", 450, "2026-12-10"), oferta("B", 470, "2026-12-01"), oferta("C", 100, "2026-09-01"), oferta("D", 100, "2026-12-25"), oferta("E", 100, "2026-12-10", gtin = "4006381333931"), oferta("F", 100, "2026-12-10", moneda = "USD"))
        assertEquals(PriceAlerts.Kind.DROP, r.kind); assertEquals("A" to 450L, r.offer!!.store to r.offer!!.priceCents); assertTrue("0,50 €" in r.text && "10 dic" in r.text, r.text)
        assertEquals(PriceAlerts.Kind.NONE, juzgar(deseo(), oferta("C", 100, "2026-09-01")).kind)
    }

    @Test fun objetivoIgualYSubida() {
        assertEquals(PriceAlerts.Kind.TARGET, juzgar(deseo(target = 4.5), oferta("A", 450, "2026-12-10")).kind)
        assertEquals(PriceAlerts.Kind.OTHER, juzgar(deseo(target = 4.0), oferta("A", 500, "2026-12-10")).kind)
        assertTrue("Más caro" in juzgar(deseo(), oferta("A", 600, "2026-12-10")).text)
        assertEquals(PriceAlerts.Kind.OTHER, juzgar(deseo(cents = null), oferta("A", 600, "2026-12-10")).kind)
    }

    @Test fun unFalloDeRedNoEsSinPreciosYNoSePasaDelTope() = runBlocking {
        var n = 0; val out = ArrayList<PriceAlerts.Result>()
        PriceAlerts.refresh(List(30) { PriceAlerts.Watched(deseo("w$it"), code) }, hoy, { n++; OpenPrices.Lookup(null, "", emptyList(), if (n == 1) "Sin conexión" else null) }) { out += it }
        assertEquals(PriceAlerts.MAX, n); assertEquals(PriceAlerts.Kind.ERROR, out[0].kind); assertEquals(PriceAlerts.Kind.NONE, out[1].kind)
    }

    @Test fun guardarElPrecioVistoSoloCambiaPrecioYTienda() {
        val s = Store(); val w = deseo(target = 4.5); s.update { it.copy(records = listOf(w, w.copy(id = "otro"))) }
        s.keepSeenPrice(juzgar(w, oferta("A", 450, "2026-12-10")))
        assertEquals(listOf(w.copy(amountCents = 450, place = "A"), w.copy(id = "otro")), s.data.value.records)
    }

    // ── Reconocimiento ──
    @Test fun mandaElCodigoLuegoLaEtiquetaYLuegoElTipo() {
        assertEquals(ean, ProductGuess.from(ProductLook(ean, listOf("banana")), "PLATANOS").code?.raw)
        assertNull(ProductGuess.from(ProductLook("8410000000019", emptyList()), "").code, "un código mal leído no vale")
        assertEquals(listOf("ACEITE DE OLIVA", "plátano"), ProductGuess.from(ProductLook(null, listOf("table", "banana", "indoor")), "ACEITE DE OLIVA\nPeso neto 1 l").names)
        assertTrue(ProductGuess.from(ProductLook(null, listOf("table")), "").names.isEmpty(), "lo que no es un producto no se propone")
    }

    // ── En pantalla ──
    private fun abrir(s: Store, ancho: Int = 320, letra: Float = 1.5f) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(2f, letra)) { Box(Modifier.width(ancho.dp).height(380.dp).background(AllThisColors.Background).testTag("todo")) { PriceCompareScreen(s, {}, {}) } }
    }
    private fun ver(tag: String) = rule.onNodeWithTag("comparar-lista").performScrollToNode(hasTestTag(tag))
    private fun captura(n: String) {
        val dir = System.getProperty("allthis.capturas.dir") ?: return
        File(dir).mkdirs(); File(dir, "precios-$n.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(rule.onNodeWithTag("todo").captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
    }

    private fun alertas(ancho: Int, letra: Float) {
        val s = Store(); s.update { it.copy(records = listOf(deseo())) }
        val ayer = Format.today().minus(1, DateTimeUnit.DAY)
        OpenPrices.fetch = { u -> if ("/prices?" in u) """{"items":[{"id":1,"price":4.2,"currency":"EUR","date":"$ayer","product_code":"$ean","location":{"osm_name":"Tienda Prueba","osm_address_city":"Vitoria"}}]}""" else "{}" }
        abrir(s, ancho, letra); ver("precios-alertas"); rule.onNodeWithTag("precios-actualizar").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("precios-resumen").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("precios-resumen").assertTextContains("1 ha bajado", substring = true); ver("precios-alertas"); captura("alertas-$ancho")
        assertEquals(500L, s.data.value.records.single().amountCents, "sin pulsar no se cambia nada")
        rule.onNodeWithTag("precios-guardar-w").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!.invoke(); rule.waitForIdle()
        assertEquals(420L to "Tienda Prueba", s.data.value.records.single().let { it.amountCents to it.place })
    }
    @Test fun alertasEnPantalla320() = alertas(320, 1.5f)
    @Test fun alertasEnPantalla430() = alertas(430, 1f)

    @Test fun reconocerEnUnaFotoDejaElegirYBorraLaFoto() {
        Device.photo = "tmp/producto.jpg"; Ocr.answer = { "GALLETAS PRUEBA" }; Ocr.hold = true; ProductVision.answer = { ProductLook(null, listOf("cookie", "chocolate")) }
        abrir(Store()); ver("comparar-etiqueta"); rule.onNodeWithTag("comparar-etiqueta").performClick(); rule.waitForIdle()
        // Como en el iPhone: Vision contesta más tarde, y entre tanto se dice qué está pasando.
        ver("comparar-mensaje"); rule.onNodeWithTag("comparar-mensaje").assertTextContains("Mirando la foto", substring = true); assertTrue(Device.deleted.isEmpty())
        // Y en el hilo de la pantalla, como el principal del iPhone: desde otro hilo, los cambios se cruzan con el dibujado y alguno se pierde.
        rule.runOnUiThread { Ocr.release() }
        rule.waitForIdle(); ver("comparar-mensaje")
        rule.onNodeWithTag("comparar-mensaje").assertTextContains("GALLETAS PRUEBA", substring = true)
        assertEquals(2, rule.onAllNodesWithTag("comparar-visto").fetchSemanticsNodes().size); assertTrue(Device.deleted.any { "producto.jpg" in it }); captura("reconocer-320")
    }

    /** Con Finanzas o los deseos protegidos, el comparador no enseña los precios de los tickets ni los deseos. */
    @Test fun loProtegidoNoSaleEnElComparador() {
        val s = Store(); s.update { it.copy(records = listOf(deseo()), lockedNodes = listOf("finance.main", "shopping.prices"), prices = listOf(PricePoint("aceite prueba", "ACEITE PRUEBA", "Tienda Secreta", "2026-12-01", 100))) }
        OpenPrices.fetch = { u -> if ("/prices?" in u) """{"items":[]}""" else """{"product_name":"Aceite prueba"}""" }
        abrir(s, 430, 1f); assertEquals(0, rule.onAllNodesWithTag("precios-alertas").fetchSemanticsNodes().size)
        rule.onNodeWithTag("comparar-texto").let { n -> n.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString(ean)) }
        rule.waitForIdle(); ver("comparar-buscar"); rule.onNodeWithTag("comparar-buscar").performClick(); rule.waitForIdle(); ver("comparar-acciones")
        assertEquals(0, rule.onAllNodesWithTag("comparar-tickets").fetchSemanticsNodes().size)
        NodeLock.unlock("finance.main"); rule.waitForIdle(); ver("comparar-tickets")
    }

    // ── Precios del tique ──
    private val ahora = LocalDateTime(2026, 12, 19, 12, 0)
    private val tique = "MERCADONA\n18/12/2026 10:15\nLECHE ENTERA 1L 0,95\nPAN DE MOLDE 1,45\nTOTAL 2,40"

    @Test fun elTiqueGuardaSusPreciosYSeDeshacen() {
        val s = Store(); s.update { it.copy(prices = listOf(PricePoint("x", "X", "Y", "2026-01-01", 1, movementId = "m"))) }
        val a = PhotoActions.read(tique, ahora, s.data.value).actions.single()
        assertEquals(2, a.lines.size); assertTrue(a.keepPrices)
        val p = s.applyPhotoActions(listOf(a.copy(title = "Súper del barrio")))
        val nuevos = s.data.value.prices.filter { it.movementId != "m" }
        assertEquals(listOf(95L, 145L), nuevos.map { it.cents }); assertEquals(setOf("Súper del barrio"), nuevos.map { it.store }.toSet())
        s.undoPhotoBatch(p.batch); assertEquals(listOf("x"), s.data.value.prices.map { it.key })
    }

    @Test fun siNoCuadraNoSeMarcaSolo() {
        val a = PhotoActions.read(tique.replace("1,45", "7,45"), ahora, Store().data.value).actions.single()
        assertFalse(a.keepPrices); val s = Store(); s.applyPhotoActions(listOf(a)); assertTrue(s.data.value.prices.isEmpty()); assertEquals(240L, s.data.value.movements.last().cents)
    }
}
