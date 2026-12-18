package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.allthis.ios.data.Device
import com.allthis.ios.data.LabelText
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.Store
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Comparador: foto de la etiqueta sin código de barras → OCR en el teléfono → nombre o código para revisar (datos ficticios). */
class ComparadorEtiquetaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-etiqueta").toFile().path)
        Device.deleted.clear()
    }
    @After fun despues() { Device.photo = null; Ocr.answer = null }

    @Test fun adivinaCodigoONombre() {
        // Código EAN-13 válido escrito bajo las barras (con espacios, como suele salir).
        assertEquals("8410000000009", LabelText.guess("Ejemplo\n8 410000 000009").code?.raw)
        val g = LabelText.guess("1,25 €\nGalletas de ejemplo integrales\nIngredientes: harina\n500 g")
        assertNull(g.code)
        assertEquals("Galletas de ejemplo integrales", g.name)
        assertNull(LabelText.guess("12345\n€ 2,30").name)
        // Un número que no es un código válido no se toma por código.
        assertNull(LabelText.guess("Lote 1234567890123").code)
    }

    @Test fun pantallaPoneElNombreSinBuscarYBorraLaFoto() {
        Device.photo = "tmp/etiqueta.jpg"
        Ocr.answer = { "Galletas de ejemplo integrales\n1,25 €" }
        rule.setContent { AllThisIosApp(Store(), Screen.PriceCompare) }
        rule.onNodeWithTag("comparar-etiqueta").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("comparar-texto").assertTextContains("Galletas de ejemplo integrales", substring = true)
        rule.onNodeWithTag("comparar-mensaje").assertTextContains("Corrígelo", substring = true)
        assertTrue("tmp/etiqueta.jpg" in Device.deleted, "la foto temporal se borra")
    }

    /** Tickets (orden 4): lo que pagaste tú por nombres parecidos, sin confundir productos distintos. */
    @Test fun preciosDeTusTickets() {
        fun p(name: String, store: String, date: String, cents: Long) =
            com.allthis.ios.data.PricePoint(com.allthis.ios.data.PriceMath.productKey(name), name, store, date, cents)
        val pts = listOf(
            p("LECHE ENT PASCUAL", "Súper Uno", "2026-12-01", 115), p("LECHE ENT PASCUAL", "Súper Uno", "2026-12-10", 119),
            p("LECHE ENT PASCUAL", "Súper Dos", "2026-12-05", 109), p("PAN BARRA", "Súper Uno", "2026-12-10", 90),
            p("PASCUAL YOGUR FRESA", "Súper Uno", "2026-12-10", 250),
        )
        val m = com.allthis.ios.data.MyReceiptPrices.find(pts, "Leche entera Pascual 1 l")
        assertEquals("LECHE ENT PASCUAL", m.first().name)
        assertEquals(listOf(109L, 119L), m.first().quotes.map { it.cents }, "último precio de cada tienda, del más barato al más caro")
        assertTrue(m.none { it.name.startsWith("PAN") })
        assertTrue(m.none { it.name.startsWith("PASCUAL YOGUR") }, "una sola palabra en común no basta")
        assertTrue(com.allthis.ios.data.MyReceiptPrices.find(pts, "").isEmpty())
    }

    @Test fun sinTextoLoDice() {
        Device.photo = "tmp/vacia.jpg"
        Ocr.answer = { "" }
        rule.setContent { AllThisIosApp(Store(), Screen.PriceCompare) }
        rule.onNodeWithTag("comparar-etiqueta").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("comparar-mensaje").assertExists()
    }
}
