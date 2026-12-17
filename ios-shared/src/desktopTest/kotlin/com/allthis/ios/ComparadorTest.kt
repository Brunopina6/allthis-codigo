package com.allthis.ios

import com.allthis.ios.data.Comparison
import com.allthis.ios.data.Condition
import com.allthis.ios.data.Gtin
import com.allthis.ios.data.PriceCompare
import com.allthis.ios.data.PriceOffer
import com.allthis.ios.data.PriceSearchLinks
import com.allthis.ios.data.PriceSource
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Comparador (17-dic): códigos de barras y comparación honesta de precios. Códigos y precios ficticios. */
class ComparadorTest {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createComposeRule()

    @org.junit.Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-comparador").toFile().path)
    }

    @org.junit.After fun red() {
        com.allthis.ios.data.OpenPrices.fetch = { null }
        com.allthis.ios.data.QrDevice.toScan = null
    }

    private fun precio(id: Int, tienda: String, ciudad: String, euros: String) =
        """{"id":$id,"product_code":"4006381333931","price":$euros,"currency":"EUR","date":"2026-11-0$id",""" +
            """"location":{"osm_name":"$tienda","osm_address_city":"$ciudad"},"product":{"product_name":"Rotulador de ejemplo","product_quantity":500,"product_quantity_unit":"g"}}"""

    @Test fun pantallaEscaneaYResume() {
        com.allthis.ios.data.OpenPrices.fetch = { url ->
            if ("/products/code/" in url) """{"product_name":"Rotulador de ejemplo","product_quantity":500,"product_quantity_unit":"g"}"""
            else """{"items":[${listOf(precio(1, "Tienda A", "Vitoria", "1.50"), precio(2, "Tienda B", "Bilbao", "1.80"), precio(3, "Tienda C", "Vitoria", "2.10"),
                precio(4, "Tienda D", "Donostia", "2.40"), precio(5, "Tienda E", "Vitoria", "2.95")).joinToString(",")}]}"""
        }
        com.allthis.ios.data.QrDevice.toScan = "4006381333931"
        rule.setContent { AllThisIosApp(com.allthis.ios.data.Store(), Screen.PriceCompare) }
        rule.onNodeWithTag("comparar-escanear").performClick()
        val lista = rule.onNodeWithTag("comparar-lista")
        rule.waitUntil(5_000) { runCatching { lista.performScrollToNode(hasTestTag("comparar-resumen")); true }.getOrDefault(false) }
        rule.onNodeWithTag("comparar-minimo").assertTextContains("1,50", substring = true)
        rule.onNodeWithTag("comparar-minimo").assertTextContains("Tienda A", substring = true)
        rule.onNodeWithTag("comparar-maximo").assertTextContains("2,95", substring = true)
        lista.performScrollToNode(hasTestTag("comparar-ver-mas"))
        rule.onNodeWithTag("comparar-ver-mas").assertTextContains("Ver más (1)")
    }

    @Test fun pantallaSinConexionLoDice() {
        com.allthis.ios.data.OpenPrices.fetch = { null }
        rule.setContent { AllThisIosApp(com.allthis.ios.data.Store(), Screen.PriceCompare) }
        rule.onNodeWithTag("comparar-texto").performTextInput("4006381333931")
        rule.onNodeWithTag("comparar-buscar").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("comparar-mensaje").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("comparar-mensaje").assertTextContains("conexión", substring = true)
        // Sin precios no hay resumen: no se inventa nada.
        assertEquals(0, rule.onAllNodesWithTag("comparar-resumen").fetchSemanticsNodes().size)
    }

    @Test fun comparadorJustoDetrasDeLaLista() {
        val ids = com.allthis.ios.data.OwnNodes.children(com.allthis.core.common.modules.NodeIds.AREA_SHOPPING).map { it.id }
        assertEquals(ids.indexOf("shopping.list") + 1, ids.indexOf("shopping.compare"))
        assertEquals(Screen.PriceCompare, IosAvailability.ready["shopping.compare"])
    }

    private fun ok(s: String) = assertIs<Gtin.Check.Ok>(Gtin.check(s), s).code
    private fun bad(s: String) = assertIs<Gtin.Check.Bad>(Gtin.check(s), s).reason

    @Test fun codigosValidosYErroneos() {
        // Dígito de control calculado a mano: 400638133393 → 1.
        assertEquals(1, Gtin.checkDigit("400638133393"))
        assertEquals(Gtin.Kind.EAN13, ok("4006381333931").kind)
        assertEquals("4006381333931", ok(" 4006-381-333931 ").canonical)
        assertEquals(Gtin.Kind.EAN8, ok("96385074").kind)
        // UPC-A: el mismo producto que su EAN-13 con un 0 delante (los ceros se conservan).
        val upc = ok("036000291452")
        assertEquals(Gtin.Kind.UPCA, upc.kind)
        assertEquals("0036000291452", upc.canonical)
        assertEquals(Gtin.Kind.GTIN14, ok("00036000291452").kind)
        assertEquals("0036000291452", ok("00036000291452").canonical)
        assertTrue(bad("4006381333932").contains("control"))
        // UPC-E 04252614 = UPC-A 042100005264 (ejemplo de la regla GS1).
        assertEquals("042100005264", Gtin.upcEToUpcA("04252614"))
        val e = ok("04252614")
        assertEquals(Gtin.Kind.UPCE, e.kind)
        assertEquals("0042100005264", e.canonical)
        assertTrue(bad("40063813339").contains("cifras"))
        assertTrue(bad("40063A1333931").contains("números"))
        assertTrue(bad("").isNotBlank())
        assertTrue(Gtin.isStoreInternal(ok("2012345678903")))
        assertEquals(false, Gtin.isStoreInternal(ok("4006381333931")))
    }

    private val code = Gtin.check("4006381333931").let { (it as Gtin.Check.Ok).code }
    private fun o(store: String, cents: Long?, gtin: String = "4006381333931", src: PriceSource = PriceSource.CURRENT, cond: Condition = Condition.NEW,
                  cur: String = "EUR", ship: Long? = 0, date: String = "2026-12-17", stock: Boolean? = null, place: String = "") =
        PriceOffer(src.name, store, cents, cur, gtin, "Producto de ejemplo", cond.name, ship, stock, date, place, url = "https://ejemplo.invalid/$store")

    @Test fun comparaSoloLoComparable() {
        val all = listOf(
            o("Tienda B", 5250), o("Tienda A", 4599), o("Tienda A", 4599), // duplicado
            o("Tienda C", 5900, ship = 499), o("Tienda D", 6890),
            o("Pack x2", 8000, gtin = "4006381333948"), // otra variante o pack: otro código
            o("Usado", 2000, cond = Condition.USED),
            o("Dólares", 4000, cur = "USD"),
            o("Sin precio", null),
            o("Ticket", 4100, src = PriceSource.HISTORIC),
            o("Tienda E", 7000),
        )
        val c = PriceCompare.compare(all, code, PriceSource.CURRENT)
        // Por total con envío: C cuesta 59 + 4,99 = 63,99.
        assertEquals(listOf("Tienda A", "Tienda B", "Tienda C", "Tienda D", "Tienda E"), c.offers.map { it.store })
        val s = assertNotNull(c.summary)
        assertEquals(4599, s.min.priceCents); assertEquals("Tienda A", s.min.store)
        assertEquals(7000, s.max.priceCents); assertEquals("Tienda E", s.max.store)
        assertEquals(Math.round((4599 + 5250 + 6399 + 6890 + 7000) / 5.0), s.meanCents)
        assertEquals(7000L - 4599, s.diffCents)
        assertEquals(4, c.visible(false).size)
        assertEquals(5, c.visible(true).size)
        assertTrue(c.hasMore)
        assertNull(c.note)
        val razones = c.excluded.map { it.second }
        assertTrue(razones.any { "variante" in it }); assertTrue(razones.any { "Estado" in it }); assertTrue(razones.any { "moneda" in it })
        assertTrue(razones.any { "no disponible" in it }); assertTrue(razones.any { "histórico" in it })
        assertEquals(6399, c.offers.first { it.store == "Tienda C" }.totalCents())
    }

    @Test fun ganaElTotalConEnvio() {
        // 10 € + 8 € de envío frente a 13 € con envío gratis: gana la de 13 €.
        val c = PriceCompare.compare(listOf(o("Barata sin envío", 1000, ship = 800), o("Envío gratis", 1300, ship = 0)), code, PriceSource.CURRENT)
        assertEquals("Envío gratis", c.summary!!.min.store)
        assertEquals(1300, c.summary!!.minCents)
        assertEquals(1800, c.summary!!.maxCents)
    }

    @Test fun desconocidosYAgotadosNoCuentan() {
        val all = listOf(
            o("Envío ?", 500, ship = null), o("Agotada", 400, stock = false), o("Con stock", 1200, stock = true),
            o("Sin moneda", 300, cur = ""), o("Sin código", 300, gtin = ""), o("Normal", 1000),
        )
        val c = PriceCompare.compare(all, code, PriceSource.CURRENT)
        assertEquals(listOf("Normal", "Con stock"), c.offers.map { it.store })
        assertEquals(listOf("Envío ?"), c.shippingUnknown.map { it.store })
        val razones = c.excluded.associate { it.first.store to it.second }
        assertEquals("Agotado", razones["Agotada"])
        assertTrue("moneda" in razones["Sin moneda"]!!)
        assertTrue("código" in razones["Sin código"]!!)
        // El histórico no se mezcla aunque sea más barato.
        assertEquals(1000, PriceCompare.compare(all + o("Ticket", 100, src = PriceSource.HISTORIC), code, PriceSource.CURRENT).summary!!.minCents)
    }

    @Test fun mediaRedondeadaYRepetidosPorLugar() {
        // (100 + 101 + 101) / 3 = 100,67 → 101 céntimos.
        val c = PriceCompare.compare(listOf(o("A", 100), o("B", 101), o("C", 101)), code, PriceSource.CURRENT)
        assertEquals(101, c.summary!!.meanCents)
        // Misma cadena en dos sitios: son dos precios. El mismo precio repetido de verdad, uno.
        val h = PriceCompare.compare(listOf(
            o("Súper", 150, src = PriceSource.HISTORIC, place = "Vitoria"), o("Súper", 150, src = PriceSource.HISTORIC, place = "Bilbao"),
            o("Súper", 150, src = PriceSource.HISTORIC, place = "Bilbao"),
        ), code, PriceSource.HISTORIC)
        assertEquals(2, h.offers.size)
        // Un repetido no válido no esconde al válido (se filtra antes de quitar repetidos).
        val d = PriceCompare.compare(listOf(o("X", 500, cur = "USD"), o("X", 500)), code, PriceSource.CURRENT)
        assertEquals(1, d.offers.size)
    }

    @Test fun ceroYUnaOferta() {
        val cero = PriceCompare.compare(emptyList(), code, PriceSource.CURRENT)
        assertNull(cero.summary)
        assertTrue(cero.note!!.startsWith("No hemos encontrado"))
        val una = PriceCompare.compare(listOf(o("Única", 1999)), code, PriceSource.CURRENT)
        assertEquals(0, una.summary!!.diffCents)
        assertEquals("No hay más ofertas disponibles para este producto.", una.note)
        assertTrue(PriceCompare.shareText("Producto de ejemplo", code, una).contains("Única"))
    }

    @Test fun historicoNoSeMezclaConActual() {
        val all = listOf(o("Súper 1", 189, src = PriceSource.HISTORIC, date = "2026-11-02"), o("Web", 250))
        val h = PriceCompare.compare(all, code, PriceSource.HISTORIC)
        assertEquals(listOf("Súper 1"), h.offers.map { it.store })
        assertEquals(PriceSource.HISTORIC, h.summary!!.min.priceSource)
    }

    @Test fun precioPorUnidadSoloSiSeSabeLaCantidad() {
        assertEquals(null, o("X", 250).unitPriceText())
        val kilo = o("X", 250).copy(quantity = 500.0, quantityUnit = "g").unitPriceText()!!
        assertTrue(kilo.endsWith("/kg") && kilo.startsWith("5"), kilo)
    }

    @Test fun enlacesDeBusquedaSinAfiliado() {
        val l = PriceSearchLinks.forCode(code)
        assertTrue(l.isNotEmpty())
        l.forEach { assertTrue("4006381333931" in it.url && "tag=" !in it.url && "affiliate" !in it.url, it.url) }
    }

    @Suppress("unused") private fun tipo(c: Comparison) = c
}
