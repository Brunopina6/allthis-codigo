package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.allthis.core.common.modules.NodeIds
import com.allthis.core.common.modules.NodeTree
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppLockGate
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CaptureParse
import com.allthis.ios.data.CaptureSource
import com.allthis.ios.data.CaptureTemplates
import com.allthis.ios.data.CaptureVia
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.InboxItem
import com.allthis.ios.data.InboxParse
import com.allthis.ios.data.InboxParser
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.Links
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.ShortcutChoice
import com.allthis.ios.data.ShortcutLinks
import com.allthis.ios.data.Store
import com.allthis.ios.data.setCaptureShortcutLink
import com.allthis.ios.ui.CaptureGuide
import com.allthis.ios.ui.goToScreen
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Arreglos de la 0.14 (docs/IOS_HOJA_DE_RUTA.md): bloqueo con Face ID tras arrancar en segundo plano, «Gastos desde avisos del
 * banco» lleva a la captura real, ningún apartado dice «En Android», y el atajo de gastos compartido (iOS 27) con su receta a mano.
 * Datos ficticios.
 */
class Arreglos014Test {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-arreglos-014").toFile().path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0; Biometrics.appInForeground = true
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); ExpenseDrop.reset()
        Clipboard.text = null; Links.opened = null
    }

    @After fun despues() {
        Biometrics.appInForeground = true; Biometrics.succeed = true; Biometrics.available = "Face ID"
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); ExpenseDrop.reset()
    }

    private fun textOf(tag: String): String {
        fun all(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (if (n.config.contains(SemanticsProperties.Text)) n.config[SemanticsProperties.Text].map { it.text } else emptyList()) + n.children.flatMap { all(it) }
        return all(rule.onNodeWithTag(tag).fetchSemanticsNode()).joinToString(" ")
    }

    // ───────────── 4. Bloqueo con Face ID: la puerta ─────────────

    private val on = AppData(lockOn = true)

    @Test fun arrancadaEnSegundoPlanoSinDatosLegiblesEmpiezaCerrada() {
        val g = AppLockGate(inForeground = false)
        // Sin poder leer los datos no se sabe si el bloqueo está activado: se trata como activado.
        assertTrue(g.locked(AppData(), readable = false, canAuth = true))
        g.settle(AppData(), readable = false)
        assertFalse(g.open.value)
        // Pasa a primer plano y ya se leen: con el bloqueo activado, sigue cerrada hasta Face ID.
        g.foreground(on, readable = true, now = 1_000)
        assertTrue(g.locked(on, readable = true, canAuth = true))
        g.authenticated()
        assertFalse(g.locked(on, readable = true, canAuth = true))
    }

    @Test fun enSegundoPlanoNadaLaAbre() {
        val g = AppLockGate(inForeground = false)
        // Datos legibles y bloqueo apagado en segundo plano: no se da la sesión por abierta (no hay nadie delante).
        g.settle(AppData(), readable = true)
        assertFalse(g.open.value)
        assertTrue(g.locked(on, readable = true, canAuth = true))
        // iOS puede avisar de la salida justo al arrancar en segundo plano: volver antes de «Volver a bloquear tras» no abre nada.
        val five = on.copy(lockAfterSeconds = 300)
        g.background(five, readable = true, now = 10_000)
        g.foreground(five, readable = true, now = 70_000)
        assertTrue(g.locked(five, readable = true, canAuth = true))
        assertEquals(1, g.foregroundEntries.value)
    }

    @Test fun volverSinHaberVistoLaSalidaPideFaceId() {
        val g = AppLockGate(inForeground = true)
        g.authenticated()
        // Una vuelta a primer plano sin salida previa (la app nació en segundo plano en otro arranque): se cierra siempre.
        g.foreground(on.copy(lockAfterSeconds = 300), readable = true, now = 5_000)
        assertTrue(g.locked(on, readable = true, canAuth = true))
    }

    @Test fun avisoDeVueltaRepetidoAlAbrirNoPideFaceIdDosVeces() {
        // Abierta delante: iOS puede avisar de «vuelta a primer plano» también al abrir. La pantalla ya está pidiendo Face ID.
        val g = AppLockGate(inForeground = true)
        g.foreground(on, readable = true, now = 1_000)
        assertEquals(0, g.foregroundEntries.value)
        assertTrue(g.locked(on, readable = true, canAuth = true))
        g.authenticated()
        assertFalse(g.locked(on, readable = true, canAuth = true))
        // Con el bloqueo apagado, el aviso repetido deja la sesión abierta.
        val off = AppLockGate(inForeground = true)
        off.foreground(AppData(), readable = true, now = 1_000)
        assertFalse(off.locked(AppData(), readable = true, canAuth = true) || !off.open.value)
    }

    @Test fun salirYVolverSegunVolverABloquearTras() {
        val g = AppLockGate(inForeground = true)
        g.authenticated()
        // «Al salir»: se cierra en cuanto pasa a segundo plano.
        g.background(on, readable = true, now = 0)
        assertTrue(g.locked(on, readable = true, canAuth = true))
        g.foreground(on, readable = true, now = 1_000)
        assertTrue(g.locked(on, readable = true, canAuth = true))
        g.authenticated()
        // «5 min»: fuera 100 s sigue abierta; fuera 400 s, cerrada.
        val five = on.copy(lockAfterSeconds = 300)
        g.background(five, readable = true, now = 10_000)
        g.foreground(five, readable = true, now = 110_000)
        assertFalse(g.locked(five, readable = true, canAuth = true))
        g.background(five, readable = true, now = 200_000)
        g.foreground(five, readable = true, now = 600_000)
        assertTrue(g.locked(five, readable = true, canAuth = true))
    }

    @Test fun activarElBloqueoConLaAppDelanteNoLaCierraDeGolpe() {
        val g = AppLockGate(inForeground = true)
        g.settle(AppData(), readable = true)
        // Ajustes ya pide Face ID para activarlo: con la sesión abierta, activarlo no tapa la app.
        assertFalse(g.locked(on, readable = true, canAuth = true))
        // Sin código en el iPhone no se puede pedir nada: nunca se bloquea.
        assertFalse(AppLockGate(inForeground = true).locked(on, readable = true, canAuth = false))
    }

    // ───────────── 4. Bloqueo con Face ID: en la app ─────────────

    @Test fun arranqueEnSegundoPlanoNoEnsenaNadaSinFaceId() {
        val name = "arreglos-014-${System.nanoTime()}.json"
        Store(name).apply { setLock(true); saveNote(null, "Nota secreta", "No se debe ver") }
        val file = File(System.getProperty("allthis.ios.dir"), name)
        val texto = file.readText()
        // iPhone bloqueado: el archivo existe, pero no se puede leer (aquí, una carpeta en su lugar).
        file.delete(); file.mkdirs()
        Biometrics.appInForeground = false; Biometrics.succeed = false; Biometrics.asked = 0
        val store = Store(name)
        rule.setContent { AllThisIosApp(store) }
        rule.waitForIdle()
        // En segundo plano no se enseña nada y no se pide Face ID (iOS no lo enseñaría y contaría como fallo).
        rule.onNodeWithTag("bloqueo").assertExists()
        assertEquals(0, Biometrics.asked)
        // Se desbloquea el iPhone y la app pasa delante: los datos se leen y pide Face ID antes de enseñarlos.
        file.deleteRecursively(); file.writeText(texto)
        Biometrics.appInForeground = true
        rule.runOnIdle { Biometrics.foreground!!.invoke() }
        rule.waitForIdle()
        assertTrue(store.data.value.lockOn)
        rule.onNodeWithTag("bloqueo").assertExists()
        assertEquals(1, Biometrics.asked)
        assertTrue(rule.onAllNodesWithText("Nota secreta", substring = true).fetchSemanticsNodes().isEmpty())
        Biometrics.succeed = true
        rule.onNodeWithTag("desbloquear").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bloqueo").assertDoesNotExist()
    }

    @Test fun activarElBloqueoDesdeLaAppNoLaTapa() {
        val store = Store()
        rule.setContent { AllThisIosApp(store) }
        rule.waitForIdle()
        rule.runOnIdle { store.setLock(true) }
        rule.waitForIdle()
        rule.onNodeWithTag("bloqueo").assertDoesNotExist()
    }

    // ───────────── 2. «Gastos desde avisos del banco» ─────────────

    @Test fun gastosDesdeAvisosDelBancoLlevaALaCaptura() {
        assertEquals(Screen.BankCapture, IosAvailability.ready["finance.bank"])
        assertFalse("finance.bank" in IosAvailability.impossible)
        assertEquals("En iPhone", IosAvailability.statusLabel("finance.bank"))
        // Enlace allthis://abrir?seccion=finance.bank.
        val link = IncomingLinks.parse("allthis://abrir?seccion=finance.bank")
        assertIs<Incoming.Open>(link)
        assertEquals(Screen.BankCapture, IosAvailability.screenFor(link))
        // «Ir a» y el buscador.
        assertEquals("nodo:finance.bank", GoTo.search("captura de gastos", IosAvailability.ready.keys, emptyList()).first().key)
        assertTrue(GoTo.search("avisos del banco", IosAvailability.ready.keys, emptyList()).any { it.key == "nodo:finance.bank" })
        assertEquals(Screen.BankCapture, goToScreen("nodo:finance.bank"))
        // Sigue protegida con Finanzas.
        assertEquals("finance.main", screenNode(Screen.BankCapture))
        // Lo que se enseña de ella es lo del iPhone, no lo de Android.
        val f = OwnNodes.functionsOf(NodeTree.byId("finance.bank")!!)
        assertTrue(f.none { it.contains("Google Wallet") } && f.any { it.contains("Apple Pay") }, f.toString())
    }

    @Test fun laTarjetaDeFinanzasYaNoDiceQueNoSePuede() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Finance) }
        rule.waitForIdle()
        // La tarjeta está abajo, dentro de la lista: se baja hasta ella en la lista que la tenga.
        val scrollables = rule.onAllNodes(hasScrollToNodeAction())
        val found = (0 until scrollables.fetchSemanticsNodes().size).any { i ->
            runCatching { scrollables[i].performScrollToNode(hasTestTag("ir-captura")) }.isSuccess
        }
        assertTrue(found, "no se encontró la tarjeta de Finanzas con «Captura automática de gastos»")
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("no es posible", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("ir-captura").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("captura-pantalla").assertExists()
    }

    // ───────────── 3. Nada de «En Android» ─────────────

    @Test fun ningunApartadoDiceEnAndroid() {
        OwnNodes.everything.forEach { n -> assertNotEquals("En Android", IosAvailability.statusLabel(n.id), n.id) }
        // Los que ni siquiera existían en Android: «Previsto».
        listOf("auto.notifications", "family.shared", "tools.nfc").forEach { id ->
            assertTrue(NodeTree.byId(id) != null, id)
            assertEquals("Previsto", IosAvailability.statusLabel(id), id)
        }
        assertFalse(NodeInfoTexts.planned.contains("Android") || NodeInfoTexts.planned.contains("llegará", ignoreCase = true))
        assertFalse(NodeInfoTexts.functionsTitle.contains("Android"))
    }

    @Test fun fichaYAreaDicenPrevisto() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Area(NodeIds.AREA_AUTOMATIONS)) }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Previsto").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("En Android").fetchSemanticsNodes().isEmpty())
        // Las reglas ya funcionan (27-dic): el previsto de esta área es el historial de avisos.
        rule.onNodeWithText("Historial de notificaciones").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("Previsto", textOf("nodo-estado"))
        rule.onNodeWithText("• Buscar y convertir en tarea").assertExists()
        assertTrue(rule.onAllNodesWithText("Todavía solo en Android").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("Qué hace en Android").fetchSemanticsNodes().isEmpty())
    }

    // ───────────── 5. Atajo de gastos compartido y receta a mano ─────────────

    @Test fun elTituloDeRecordatoriosSeLeeComoImporteComercioYTarjeta() {
        val parsed = InboxParser.parse(InboxItem("r1", "AT|gasto|18,50 €|Mercadona|Visa", "", Store.now() - 60_000, "lista"))
        val msg = assertIs<InboxParse.Ok>(parsed).msg
        assertEquals("gasto", msg.tipo)
        val input = ExpenseCapture.inputOf(msg, CaptureVia.REMINDER)
        assertEquals("18,50 €", input.amount)
        assertEquals("Mercadona", input.merchant)
        assertEquals("Visa", input.card)
        // Sin «fuente»: con importe y sin aviso, es la automatización «Transacción».
        assertEquals(CaptureSource.TRANSACTION, input.source)
        val pay = assertIs<CaptureParse.Payment>(CaptureTemplates.parse(input))
        assertEquals(1_850, pay.cents)
        // Y llega a Finanzas.
        val store = Store()
        val r = ExpenseCapture.ingest(store, input)
        assertEquals(1_850, store.data.value.movements.single { it.id == r.movementId }.cents)
    }

    @Test fun enlaceDelAtajoPegadoODelDueno() {
        val pegado = "https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef"
        val dueno = "https://www.icloud.com/shortcuts/FEDCBA9876543210FEDCBA9876543210"
        // El del dueño está vacío hasta que lo comparta: no se inventa ninguno.
        assertEquals("", ExpenseCapture.sharedShortcutUrl)
        assertNull(ExpenseCapture.effectiveShortcutLink(""))
        assertEquals("AllThis · Gasto con Apple Pay", ExpenseCapture.sharedShortcutName)
        assertNotEquals(ExpenseCapture.SHORTCUT_NAME, ExpenseCapture.sharedShortcutName)
        // Primero el que pegó la persona; si no, el del dueño (normalizado).
        assertEquals(pegado, ExpenseCapture.effectiveShortcutLink(pegado, dueno))
        val duenoNormal = "https://www.icloud.com/shortcuts/fedcba9876543210fedcba9876543210"
        assertEquals(duenoNormal, ExpenseCapture.effectiveShortcutLink("", dueno))
        assertEquals(duenoNormal, ExpenseCapture.effectiveShortcutLink("no vale", dueno))
        // Orden de la tarjeta: enlace pegado › enlace del dueño › atajo incluido › a mano.
        val a = assertIs<ShortcutChoice.Link>(ExpenseCapture.shortcutChoice(pegado, hasBundled = true, shared = dueno))
        assertTrue(a.pasted); assertEquals(pegado, a.url)
        assertTrue(a.alternative.startsWith("shortcuts://import-shortcut?url=https%3A%2F%2Fwww.icloud.com%2Fshortcuts%2F"), a.alternative)
        assertTrue(a.alternative.contains("&name=AllThis"), a.alternative)
        val b = assertIs<ShortcutChoice.Link>(ExpenseCapture.shortcutChoice("", hasBundled = true, shared = dueno))
        assertFalse(b.pasted)
        assertEquals(ShortcutChoice.Bundled, ExpenseCapture.shortcutChoice("", hasBundled = true, shared = ""))
        assertEquals(ShortcutChoice.Manual, ExpenseCapture.shortcutChoice("", hasBundled = false, shared = ""))
    }

    @Test fun laValidacionEsLaDelCentroDeAutomatizaciones() {
        listOf(
            "https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef",
            "https://icloud.com/shortcuts/0123456789ABCDEF0123456789ABCDEF/",
            "https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef?x=1",
            "https://www.icloud.com/shortcuts/abcdefghijklmnopqrst",
            "http://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef",
            "https://ejemplo.com/shortcuts/0123456789abcdef0123456789abcdef",
            "",
        ).forEach { s -> assertEquals(ShortcutLinks.normalizeIcloud(s) != null, ExpenseCapture.validShortcutLink(s), s) }
        // Se guarda normalizado.
        val store = Store()
        assertNull(store.setCaptureShortcutLink("https://icloud.com/shortcuts/0123456789ABCDEF0123456789ABCDEF/"))
        assertEquals("https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef", store.data.value.capture.shortcutLink)
    }

    @Test fun pasosDeIos27YRecetaAMano() {
        val steps = ExpenseCapture.importSteps.joinToString("\n")
        listOf("Añadir atajo", "AllThis · Gastos", "Automatización", "interruptor", "Ejecutar inmediatamente", "ⓘ › Privacidad",
            "Permitir ejecución con el dispositivo bloqueado", "Permitir siempre").forEach { assertTrue(steps.contains(it), it) }
        // La receta a mano por Recordatorios usa el título AT|gasto|… con «Transacción».
        val manual = ExpenseCapture.recipe(CaptureSource.TRANSACTION, direct = false).joinToString("\n")
        assertTrue(manual.contains("AT|gasto|<Importe>|<Comercio>|<Tarjeta>"), manual)
        assertFalse(manual.contains("Diccionario"))
        // Sin la frase falsa ni la ruta vieja como única.
        CaptureSource.switchable.plus(CaptureSource.TRANSACTION).distinct().forEach { src ->
            val all = (CaptureGuide.steps(src, lc = false, action = false) + CaptureGuide.steps(src, lc = true)).joinToString("\n")
            assertFalse(all.contains("no recibe"), src)
            assertTrue(all.contains("› Automatización"), src)
            assertTrue(all.contains("Permitir ejecución con el dispositivo bloqueado"), src)
        }
    }

    @Test fun anadirElAtajoPreparaElBuzonYAbreElEnlace() {
        AppleReminders.access = CalAccess.GRANTED
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.BankCapture) }
        rule.waitForIdle()
        // Sin enlace: la receta a mano está abierta y no hay botón de añadir.
        rule.onNodeWithTag("captura-atajo-sin").assertExists()
        rule.onNodeWithTag("captura-pasos").assertExists()
        rule.onNodeWithTag("captura-atajo-enlace").performScrollTo().performTextReplacement("https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef")
        rule.onNodeWithTag("captura-atajo-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        // Con enlace: la receta a mano se pliega y salen los pasos de iOS 27.
        rule.onNodeWithTag("captura-pasos").assertDoesNotExist()
        assertTrue(textOf("captura-atajo-pasos").contains("Permitir siempre"))
        assertTrue(textOf("captura-atajo-buzon").contains("AllThis · Gastos"))
        assertFalse(ExpenseCapture.INBOX_KEY in store.data.value.reminderListIds)
        rule.onNodeWithTag("captura-atajo-anadir").performScrollTo().performClick()
        rule.waitForIdle()
        // Primero prepara el buzón y después abre el enlace de iCloud tal cual.
        assertTrue(ExpenseCapture.INBOX_KEY in store.data.value.reminderListIds)
        assertEquals("https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef", Links.opened)
        assertTrue(rule.onAllNodesWithText("no recibe", substring = true).fetchSemanticsNodes().isEmpty())
        // La receta a mano sigue a un toque.
        rule.onNodeWithTag("captura-a-mano").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("captura-pasos").assertExists()
    }
}
