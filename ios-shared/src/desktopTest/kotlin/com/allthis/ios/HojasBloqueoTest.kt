package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.SystemSheets
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultKeys
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Un documento abierto en la vista previa de iOS, o en la hoja de compartir, no puede seguir a la vista tras bloquearse la app, una sección o
 * la bóveda (27-dic). Aquí se comprueba CUÁNDO se cierra; que iOS lo cierre de verdad lo mira SheetLockTests.swift en el simulador.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class HojasBloqueoTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-hojas").toFile().path)
        Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false; NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.hold = false; nada()
    }
    @After fun luego() { Vault.lock(); VaultKeys.key = null; NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.hold = false; Biometrics.answer(false); nada() }
    private fun nada() { SystemSheets.preview = null; SystemSheets.share = null }

    private fun con(f: (AppData) -> AppData) = Store().also { s -> s.update { f(it.copy(animationsOn = false, hapticsOn = false)) } }
    private fun en(s: Store, prueba: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(390f, 1200f), Density(1f, 1f)) { setContent { AllThisIosApp(s, Screen.Home) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.sale() { runOnIdle { Biometrics.background!!.invoke() }; waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle() }
    private fun abre() { FileIo.previewBytes(byteArrayOf(1), "Ficticio.pdf"); FileIo.shareBytes(byteArrayOf(1), "Ficticio.pdf") }

    @Test fun conLaAppBloqueadaLaVistaPreviaSeCierraAlSalirYLaDeCompartirAlVolver() = en(con { it.copy(lockOn = true) }) {
        abre(); Biometrics.succeed = false; sale()
        assertNull(SystemSheets.preview, "sigue a la vista en el selector de apps")
        assertEquals("Ficticio.pdf", SystemSheets.share, "cerrarla al salir puede cortar un guardado")
        vuelve(); assertEquals(1, hay("bloqueo")); assertNull(SystemSheets.share, "se podría mandar sin Face ID")
    }

    @Test fun conUnaSeccionProtegidaTambien() = en(con { it.copy(lockedNodes = listOf("files.documents")) }) {
        NodeLock.unlock("files.documents"); abre(); sale(); assertNull(SystemSheets.preview); vuelve(); assertNull(SystemSheets.share)
        // Solo cuenta la salida: lo que se abra después no se cierra solo.
        abre(); waitForIdle(); assertEquals("Ficticio.pdf", SystemSheets.preview)
    }

    @Test fun conLaBovedaAbiertaTambien() { val s = con { it }; Vault.unlock(s) { assertNull(it) }; en(s) { abre(); sale(); assertFalse(Vault.unlocked.value); assertNull(SystemSheets.preview); vuelve(); assertNull(SystemSheets.share) } }

    @Test fun conPlazoSeDecideAlVolver() {
        val s = con { it.copy(lockOn = true, lockAfterSeconds = 60) }
        en(s) {
            abre(); Biometrics.succeed = false; sale(); assertEquals("Ficticio.pdf", SystemSheets.preview)
            vuelve(); val cerrada = hay("bloqueo") == 1
            assertEquals(cerrada, SystemSheets.preview == null); assertEquals(cerrada, SystemSheets.share == null)
        }
    }

    @Test fun conElPlazoVencidoSeCierranLasDosAlVolver() {
        val s = con { it.copy(lockOn = true, lockAfterSeconds = 1) }
        en(s) { abre(); Biometrics.succeed = false; sale(); assertEquals("Ficticio.pdf", SystemSheets.preview); Thread.sleep(2200); vuelve(); assertEquals(1, hay("bloqueo")); assertNull(SystemSheets.preview); assertNull(SystemSheets.share) }
    }

    @Test fun sinNadaProtegidoNoSeCierraNada() = en(con { it }) { abre(); sale(); vuelve(); assertEquals("Ficticio.pdf", SystemSheets.preview); assertEquals("Ficticio.pdf", SystemSheets.share) }

    @Test fun sinCodigoEnElIphoneNoHayBloqueoYNoSeCierraNada() { Biometrics.available = null; en(con { it.copy(lockOn = true, lockedNodes = listOf("mind.notes")) }) { abre(); sale(); vuelve(); assertEquals("Ficticio.pdf", SystemSheets.preview) } }

    // ───────────── Face ID que responde cuando ya se ha salido ─────────────

    @Test fun unFaceIdTardioNoAbreLaBoveda() = en(con { it }.also { s -> Vault.unlock(s) {}; Vault.lock() }) {
        var dicho: String? = "nada"; Biometrics.hold = true
        runOnIdle { Vault.unlock(Store()) { dicho = it } }; sale(); runOnIdle { Biometrics.answer(true) }
        assertFalse(Vault.unlocked.value); assertTrue(dicho.orEmpty().isNotBlank() && dicho != "nada", "$dicho")
        vuelve(); assertFalse(Vault.unlocked.value)
    }

    @Test fun unFaceIdTardioNoAbreUnaSeccion() {
        Biometrics.hold = true
        runSkikoComposeUiTest(Size(390f, 1200f), Density(1f, 1f)) {
            setContent { AllThisIosApp(con { it.copy(lockedNodes = listOf("mind.notes")) }, Screen.Notes) }; waitForIdle(); assertTrue(Biometrics.waiting > 0)
            sale(); runOnIdle { Biometrics.answer(true) }; waitForIdle(); assertTrue(NodeLock.unlocked.value.isEmpty(), "${NodeLock.unlocked.value}")
            vuelve(); assertTrue(NodeLock.unlocked.value.isEmpty())
        }
    }

    @Test fun unFaceIdTardioNoAbreLaApp() {
        Biometrics.hold = true
        en(con { it.copy(lockOn = true) }) {
            assertEquals(1, hay("bloqueo")); assertTrue(Biometrics.waiting > 0); sale(); runOnIdle { Biometrics.answer(true) }; waitForIdle(); assertEquals(1, hay("bloqueo"))
            vuelve(); assertEquals(1, hay("bloqueo")); assertTrue(Biometrics.waiting > 0, "al volver se pide otra vez"); runOnIdle { Biometrics.answer(true) }; waitForIdle(); assertEquals(0, hay("bloqueo"), "y a tiempo, sí")
        }
    }
}
