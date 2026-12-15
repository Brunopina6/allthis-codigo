package com.allthis.ios

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.allthis.ios.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fase 8: versiones nuevas. Nada se descarga sin huella ni desde otro sitio, y no se consulta de más. */
class VersionesTest {
    @get:Rule val rule = createComposeRule()
    private val sha = "a".repeat(64)
    private var asked = 0
    private fun rel(tag: String, name: String = "AllThis-ios.ipa", base: String = "https://github.com/Brunopina6/allthis-android/releases/download/$tag/", digest: String = "sha256:$sha") =
        """{"tag_name":"$tag","name":"x","published_at":"2026-12-11T10:00:00Z","prerelease":true,"draft":false,"body":"Novedades de $tag","html_url":"https://malo.example","assets":[{"name":"$name","size":100,"browser_download_url":"$base$name","digest":"$digest"}]}"""
    private fun responde(vararg r: String?) { Net.fake = { asked++; if (r.any { it == null }) null else "[" + r.joinToString(",") + "]" } }

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-versiones").toFile().path)
        AppUpdates.reset(); DownloadQueue.reset(); HostEnv.reset(); HostEnv.current = HostEnv.current.copy(appVersion = "0.14.0"); asked = 0
    }
    @After fun fin() { Net.fake = null; AppUpdates.reset(); DownloadQueue.reset(); HostEnv.reset() }

    @Test fun comparaPorNumeros() {
        assertTrue(AppUpdates.compare("0.14.0", "0.9.22") > 0); assertEquals(0, AppUpdates.compare("1.0", "1.0.0")); assertTrue(AppUpdates.compare("0.14.1", "0.15") < 0)
    }

    @Test fun eligeLaDeIphoneMasAlta() = runBlocking<Unit> {
        responde(rel("v0.99.0", "AllThis.apk"), rel("ios-v0.15.0"), rel("ios-v0.16.0"), rel("ios-v0.9.0"))
        val s = Store()
        assertEquals(UpdateCheck.NEW, AppUpdates.check(s, manual = true))
        val r = AppUpdates.available(s.data.value)!!
        assertEquals("0.16.0", r.version); assertEquals("Novedades de ios-v0.16.0", r.notes); assertEquals(sha, r.sha256)
        // La página se construye con el repositorio oficial, no con lo que diga la respuesta.
        assertTrue(r.page.startsWith("https://github.com/Brunopina6/"))
        s.skipUpdate("0.16.0")
        assertNull(AppUpdates.toShow(s.data.value)); assertNotNull(AppUpdates.available(s.data.value))
    }

    @Test fun noDescargaDeOtroSitioNiSinHuella() = runBlocking<Unit> {
        responde(rel("ios-v0.15.0", base = "https://malo.example/"))
        val s = Store()
        assertEquals(UpdateCheck.UP_TO_DATE, AppUpdates.check(s, manual = true))
        AppUpdates.reset(); responde(rel("ios-v0.15.0", digest = ""))
        assertEquals(UpdateCheck.NEW, AppUpdates.check(s, manual = true))
        assertNotNull(AppUpdates.download(s, AppUpdates.available(s.data.value)!!)); assertTrue(DownloadQueue.jobs.isEmpty())
    }

    @Test fun noConsultaDeMas() = runBlocking<Unit> {
        responde(rel("ios-v0.14.0")); val s = Store(); val t = 1_800_000_000_000L
        assertEquals(UpdateCheck.UP_TO_DATE, AppUpdates.check(s, now = t))
        assertEquals(UpdateCheck.TOO_SOON, AppUpdates.check(s, now = t + 1000)); assertEquals(1, asked)
        responde(null)
        assertEquals(UpdateCheck.FAILED, AppUpdates.check(s, now = t + AppUpdates.INTERVAL))
        // El fallo no borra lo que ya se sabía y se reintenta a la hora.
        assertNotNull(s.data.value.updateFound)
        assertEquals(UpdateCheck.TOO_SOON, AppUpdates.check(s, now = t + AppUpdates.INTERVAL + 1000))
        assertEquals(UpdateCheck.FAILED, AppUpdates.check(s, now = t + AppUpdates.INTERVAL + AppUpdates.RETRY)); assertEquals(3, asked)
        s.setUpdateAuto(false)
        assertEquals(UpdateCheck.OFF, AppUpdates.check(s, now = t + 9 * AppUpdates.INTERVAL)); assertEquals(3, asked)
    }

    @Test fun pantalla() {
        responde(rel("ios-v0.15.0")); val s = Store()
        rule.setContent { AllThisIosApp(s, Screen.AppUpdates) }
        rule.waitForIdle(); assertEquals(0, asked)
        rule.onNodeWithTag("version-instalada").assertTextContains("0.14.0", substring = true)
        rule.onNodeWithTag("buscar-version").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("versiones-lista").performScrollToNode(hasTestTag("version-nueva"))
        rule.onNodeWithTag("version-novedades").assertTextContains("Novedades", substring = true)
        rule.onNodeWithTag("version-actualizar").assertExists(); rule.onNodeWithTag("version-instalar").assertDoesNotExist()
    }
}
