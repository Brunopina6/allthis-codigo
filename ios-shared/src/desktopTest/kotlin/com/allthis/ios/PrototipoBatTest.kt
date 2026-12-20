package com.allthis.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.BatDemo
import com.allthis.ios.data.BatNfc
import com.allthis.ios.data.CardKind
import com.allthis.ios.data.CardNfc
import com.allthis.ios.data.NfcEnv
import com.allthis.ios.data.NfcOutcome
import com.allthis.ios.data.Store
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Prototipo de la BAT (20-dic): diagnóstico NFC de verdad y demostración que no toca nada. */
class PrototipoBatTest {
    @get:Rule val rule = createComposeRule()
    private val compatible = NfcEnv(hardware = true, declared = true, signature = true)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-bat").toFile().path)
        CardNfc.reset()
    }
    @After fun fin() = CardNfc.reset()

    private fun perfil(entitlements: String) = "0\u0082\u0001basura<?xml version=\"1.0\"?>\n<plist version=\"1.0\"><dict><key>Name</key><string>Perfil de prueba</string>" +
        "<key>Entitlements</key><dict>$entitlements</dict></dict></plist>\u0000firma"

    // --- Firma y aparato ---

    @Test fun laFirmaSoloValeConElFormatoTag() {
        val key = "<key>com.apple.developer.nfc.readersession.formats</key>"
        assertEquals(true, BatNfc.profileAllows(perfil("<key>get-task-allow</key><true/>$key\n\t<array>\n<string>NDEF</string><string>TAG</string></array>")))
        assertEquals(false, BatNfc.profileAllows(perfil("<key>get-task-allow</key><true/>"))) // cuenta gratuita
        assertEquals(false, BatNfc.profileAllows(perfil("$key<array><string>NDEF</string></array>")))
        assertEquals(false, BatNfc.profileAllows(perfil("$key<array></array><key>otra</key><array><string>TAG</string></array>")))
        // Sin perfil, o con algo que no lo es, no se supone nada.
        for (t in listOf(null, "", "hola", "<plist><dict></dict></plist>", "<plist><key>Entitlements</key>")) assertNull(BatNfc.profileAllows(t), "$t")
    }

    @Test fun soloSeLeeSiConstanLasTresCosas() {
        assertTrue(BatNfc.canScan(compatible)); assertNull(BatNfc.blocked(compatible))
        for (e in listOf(compatible.copy(hardware = false), compatible.copy(declared = false), compatible.copy(signature = false), compatible.copy(signature = null))) {
            assertFalse(BatNfc.canScan(e), "$e"); assertNotNull(BatNfc.blocked(e), "$e")
            CardNfc.current = e
            CardNfc.detect { error("no debía abrirse: $e") }
        }
        assertEquals(0, CardNfc.opened)
        assertTrue("LiveContainer" in BatNfc.blocked(NfcEnv(true, true, false, liveContainer = true))!!)
        assertTrue("de pago" in BatNfc.blocked(compatible.copy(signature = false))!!)
    }

    @Test fun ningunMensajePrometeSaldoNiRecarga() {
        val todos = CardKind.entries.map { NfcOutcome.Detected(it) } + listOf(NfcOutcome.Cancelled, NfcOutcome.Timeout, NfcOutcome.Removed, NfcOutcome.Denied,
            NfcOutcome.SignatureBlocked, NfcOutcome.Unsupported, NfcOutcome.RadioOff, NfcOutcome.Busy, NfcOutcome.Failed)
        assertEquals(todos.size, todos.map { BatNfc.message(it) }.toSet().size)
        todos.filterIsInstance<NfcOutcome.Detected>().forEach { assertTrue("no confirma que sea una BAT ni dice su saldo" in BatNfc.message(it)) }
        assertEquals(setOf<NfcOutcome>(NfcOutcome.SignatureBlocked, NfcOutcome.Unsupported), todos.filterNot(BatNfc::canRetry).toSet())
    }

    // --- Demostración ---

    @Test fun elImporteVaDeCincoEnCinco() {
        for (ok in listOf("5", "10", " 25 ", "100", "20 €")) assertNull(BatDemo.problem(ok), ok)
        for (no in listOf("", "0", "3", "12", "12,50", "10.0", "-5", "105", "cinco", "99999999999", "٥")) assertNotNull(BatDemo.problem(no), no)
        assertTrue(BatDemo.quick.all { BatDemo.problem(it.toString()) == null })
    }

    @Test fun cadaCasoDiceQueNoSeHaCobradoYVaMarcado() {
        for (c in BatDemo.Case.entries) for (i in 1..2) {
            val r = BatDemo.run(20, c, i)
            assertTrue(r.isDemo, "$c"); assertEquals(20, r.euros)
            assertTrue("no se ha cobrado ni recargado nada" in r.detail.lowercase(), "$c: ${r.detail}")
            assertFalse("saldo" in r.detail.lowercase() || "saldo" in r.title.lowercase(), "$c")
        }
        assertFalse(BatDemo.run(20, BatDemo.Case.REMOVED, 1).done)
        assertTrue(BatDemo.run(20, BatDemo.Case.REMOVED, 2).done)
        assertFalse(BatDemo.run(20, BatDemo.Case.INCOMPATIBLE, 1).canRetry)
        assertTrue(runCatching { BatDemo.run(12, BatDemo.Case.OK, 1) }.isFailure)
    }

    // --- Pantalla ---

    private fun ver(tag: String) { rule.onNodeWithTag("bat-lista").performScrollToNode(hasTestTag(tag)); rule.waitForIdle() }
    private fun pulsar(tag: String) { ver(tag); rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun titulo(t: String) { ver("bat-titulo"); rule.onNodeWithTag("bat-titulo").assertTextContains(t) }
    private fun caso(c: BatDemo.Case, importe: String = "20") {
        ver("bat-importe"); rule.onNodeWithTag("bat-importe").performTextReplacement(importe)
        pulsar("bat-continuar"); ver("bat-casos"); rule.onNodeWithText(c.label).performClick(); pulsar("bat-probar")
    }

    @Test fun recorridoEnteroDesdeTransporteSinTocarLosDatos() {
        val store = Store()
        store.addTask("Algo mío", null)
        rule.setContent { AllThisIosApp(store, Screen.Nearby) }
        rule.waitForIdle()
        val antes = store.data.value // ya abierta: al arrancar, la app enciende sus avisos si iOS los permite
        rule.onNodeWithTag("cerca-lista").performScrollToNode(hasTestTag("tarjetas-transporte"))
        rule.onNodeWithTag("bat-prototipo").performClick(); rule.waitForIdle()
        assertTrue(hay("bat-aviso"))

        ver("bat-importe"); rule.onNodeWithTag("bat-continuar").assertIsNotEnabled()
        rule.onNodeWithTag("bat-importe").performTextReplacement("12")
        rule.onNodeWithText("Tiene que ser múltiplo de 5: 5, 10, 15…").assertExists()
        rule.onNodeWithTag("bat-continuar").assertIsNotEnabled()
        rule.onNodeWithTag("bat-importe").performTextReplacement("15")
        rule.onNodeWithTag("bat-continuar").assertIsEnabled()

        caso(BatDemo.Case.OK); titulo("Prueba terminada"); assertFalse(hay("bat-reintentar")); pulsar("bat-otra")
        caso(BatDemo.Case.CANCELLED); titulo("Prueba cancelada"); pulsar("bat-otra")
        caso(BatDemo.Case.DENIED); titulo("Permiso rechazado"); assertTrue(hay("bat-reintentar")); pulsar("bat-otra")
        caso(BatDemo.Case.INCOMPATIBLE); titulo("No disponible en este iPhone"); assertFalse(hay("bat-reintentar")); pulsar("bat-otra")
        // Retirar la tarjeta: se recupera con el mismo importe.
        caso(BatDemo.Case.REMOVED, "35"); titulo("Tarjeta retirada"); pulsar("bat-reintentar"); titulo("Prueba terminada")
        ver("bat-resultado"); rule.onNodeWithTag("bat-resultado").assertTextContains("35 €", substring = true)
        pulsar("bat-otra")
        // Cancelar en el repaso vuelve al importe sin perderlo.
        pulsar("bat-continuar"); pulsar("bat-cancelar"); ver("bat-importe"); rule.onNodeWithTag("bat-importe").assertTextContains("35")
        rule.onNodeWithText("No es una recarga real").assertExists()

        assertEquals(antes, store.data.value) // ni Finanzas ni nada
        assertEquals(antes.movements, Store().data.value.movements)
        assertEquals(0, CardNfc.opened) // la demostración nunca abre el lector
        rule.onNodeWithContentDescription("Volver").performClick(); rule.waitForIdle()
        assertTrue(hay("cerca-lista") && !hay("bat-lista"))
    }

    @Test fun conLaFirmaGratuitaSoloHayDiagnostico() {
        CardNfc.current = compatible.copy(signature = false)
        rule.setContent { AllThisIosApp(Store(), Screen.BatPrototype) }
        ver("bat-bloqueo")
        rule.onNodeWithTag("bat-hardware").assertTextContains("sí", substring = true)
        rule.onNodeWithTag("bat-firma").assertTextContains("no", substring = true)
        assertFalse(hay("bat-detectar"))
        caso(BatDemo.Case.OK); titulo("Prueba terminada") // la demostración sigue sirviendo
    }

    @Test fun lecturaCancelarRetirarYDetectar() {
        CardNfc.current = compatible
        rule.setContent { AllThisIosApp(Store(), Screen.BatPrototype) }
        fun dice(o: NfcOutcome) { ver("bat-lectura"); rule.onNodeWithTag("bat-lectura").assertTextContains(BatNfc.message(o)) }
        pulsar("bat-detectar"); assertTrue(hay("bat-cancelar-lectura")); assertFalse(hay("bat-detectar"))
        pulsar("bat-cancelar-lectura"); dice(NfcOutcome.Cancelled)
        for (o in listOf(NfcOutcome.Removed, NfcOutcome.Denied, NfcOutcome.Timeout, NfcOutcome.Busy, NfcOutcome.RadioOff, NfcOutcome.Failed, NfcOutcome.Detected(CardKind.MIFARE_DESFIRE))) {
            CardNfc.next.add(o); pulsar("bat-detectar"); dice(o)
        }
        // Si iOS rechaza la firma, no se ofrece repetir.
        CardNfc.next.add(NfcOutcome.SignatureBlocked); pulsar("bat-detectar"); dice(NfcOutcome.SignatureBlocked)
        assertFalse(hay("bat-detectar"))
    }

    @Test fun salirConElLectorAbiertoLoCierra() {
        CardNfc.current = compatible
        var dentro by mutableStateOf(true)
        rule.setContent { if (dentro) com.allthis.ios.ui.BatPrototypeScreen {} }
        pulsar("bat-detectar")
        dentro = false; rule.waitForIdle()
        assertEquals(1, CardNfc.cancelled)
    }

    /** A 320 y 430 pt, con letra normal y al 200 %: nada se sale por los lados. Con `allthis.capturas.dir`, guarda las imágenes. */
    @Test fun cabeEnPantallasEstrechasConLetraGrande() {
        var ancho by mutableStateOf(320); var letra by mutableStateOf(1f)
        CardNfc.current = compatible.copy(signature = false)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, letra)) {
                Box(Modifier.requiredSize(ancho.dp, 740.dp).background(AllThisColors.Background).testTag("todo")) { com.allthis.ios.ui.BatPrototypeScreen {} }
            }
        }
        for (a in listOf(320, 430)) for (l in listOf(1f, 2f)) {
            ancho = a; letra = l; rule.waitForIdle()
            for (tag in listOf("bat-oficial", "bat-bloqueo", "bat-no-real", "bat-importe", "bat-continuar")) {
                ver(tag)
                val caja = rule.onNodeWithTag("todo").fetchSemanticsNode().boundsInRoot
                val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                // Textos enteros: sin puntos suspensivos, sin líneas fuera de la caja y sin pasarse por la derecha.
                for (m in listOf(rule.onNodeWithTag(tag).fetchSemanticsNode()) + if (tag == "bat-no-real") listOf(rule.onNodeWithText("DEMOSTRACIÓN", substring = true).fetchSemanticsNode()) else emptyList()) {
                    val g = m.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) ?: continue
                    val t = ArrayList<androidx.compose.ui.text.TextLayoutResult>().also { g.action!!(it) }.single()
                    val caso = "$tag a $a pt, letra $l: ${t.size}, ${t.lineCount} líneas"
                    assertEquals(t.layoutInput.text.length, t.getLineEnd(t.lineCount - 1, visibleEnd = true), caso)
                    for (i in 0 until t.lineCount) assertTrue(t.getLineRight(i) <= t.size.width + 1f && !t.isLineEllipsized(i), caso)
                    assertTrue(t.getLineBottom(t.lineCount - 1) <= t.size.height + 1f, caso)
                }
                assertTrue(b.left >= caja.left && b.right <= caja.right && b.width > 0, "$tag a $a pt, letra $l: $b en $caja")
                System.getProperty("allthis.capturas.dir")?.let { dir ->
                    val img = rule.onNodeWithTag("todo").captureToImage()
                    val png = org.jetbrains.skia.Image.makeFromBitmap(img.asSkiaBitmap()).encodeToData()!!.bytes
                    File(dir).mkdirs(); File(dir, "bat_${a}_${(l * 100).toInt()}_$tag.png").writeBytes(png)
                }
            }
        }
    }
}
