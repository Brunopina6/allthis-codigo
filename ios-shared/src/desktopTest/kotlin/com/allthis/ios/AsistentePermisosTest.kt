package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AlarmAuth
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.MotionAccess
import com.allthis.ios.data.MotionActivity
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.PermSnapshot
import com.allthis.ios.data.PermState
import com.allthis.ios.data.PermissionManager
import com.allthis.ios.data.PermissionProbe
import com.allthis.ios.data.PhotoAccess
import com.allthis.ios.data.PhotoLibrary
import com.allthis.ios.data.Store
import com.allthis.ios.data.SystemAlarms
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Asistente de permisos (fase 4): sale una vez por iPhone, pregunta de uno en uno y enseña el estado real. */
class AsistentePermisosTest {
    @get:Rule val rule = createComposeRule()

    private val direct = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())
    private val nada = PermSnapshot(PermState.NOT_ASKED, null, PermState.NOT_ASKED, null, PermState.NOT_ASKED, PermState.NOT_ASKED, PermState.NOT_ASKED,
        PermState.NOT_ASKED, PermState.NOT_ASKED, PermState.NOT_ASKED, PermState.NOT_ASKED, PermState.NOT_ASKED, "Face ID")

    private fun reset() {
        HostEnv.reset(); PermissionProbe.reset(); AppleCalendar.reset(); AppleReminders.reset(); MotionActivity.reset(); PhotoLibrary.reset(); SystemAlarms.reset()
        Notifier.granted = true; Notifier.permissionState = true; Notifier.resetReliable()
    }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-asistente").toFile().path)
        reset()
    }

    @After fun despues() = reset()

    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun abrir(store: Store) { rule.setContent { AllThisIosApp(store, guide = true) }; rule.waitForIdle() }

    @Test fun ordenYSoloLoQueFalta() {
        assertEquals(PermissionManager.order, PermissionManager.pending(nada, direct).map { it.key })
        assertEquals(listOf("fotos"), PermissionManager.pending(PermSnapshot(notify = PermState.DENIED, photos = PermState.NOT_ASKED, location = PermState.GRANTED), direct).map { it.key })
        // Lo que no declara la app que se ejecuta no se pide: iOS la cerraría.
        assertFalse("camara" in PermissionManager.pending(nada, direct.copy(declared = direct.declared - "NSCameraUsageDescription")).map { it.key })
    }

    @Test fun cuandoToca() {
        assertTrue(PermissionManager.shouldGuide(AppData(), true, nada, direct))
        // Con datos que no se han podido leer no se decide nada.
        assertFalse(PermissionManager.shouldGuide(AppData(), false, nada, direct))
        assertFalse(PermissionManager.shouldGuide(AppData(permGuide = PermissionManager.GUIDE_VERSION), true, nada, direct))
        assertFalse(PermissionManager.shouldGuide(AppData(), true, PermSnapshot(notify = PermState.GRANTED), direct))
    }

    @Test fun pideDeUnoEnUnoYEnsenaElEstadoReal() {
        val store = Store()
        abrir(store)
        rule.onNodeWithTag("asistente-avisos").assertIsDisplayed()
        assertEquals(0, SystemAlarms.asked + AppleCalendar.requests + AppleReminders.requests + PermissionProbe.asked + MotionActivity.requests)
        PhotoLibrary.grant = PhotoAccess.LIMITED
        AppleReminders.grantOnRequest = false
        PermissionProbe.snapshot = PermissionProbe.snapshot.copy(notify = PermState.GRANTED) // lo que iOS dirá tras aceptar
        rule.onNodeWithTag("asistente-continuar").performClick(); rule.waitForIdle()
        for (k in PermissionManager.order.drop(1)) {
            assertTrue(hay("asistente-$k"), "falta $k")
            rule.onNodeWithTag("asistente-lista").performScrollToNode(hasTestTag("asistente-$k"))
            rule.onNodeWithTag("asistente-continuar").performClick(); rule.waitForIdle()
        }
        assertTrue(hay("asistente-final"))
        assertEquals(CalAccess.GRANTED, AppleCalendar.access)
        assertEquals(CalAccess.DENIED, AppleReminders.access)
        assertEquals(PhotoAccess.LIMITED, PhotoLibrary.access)
        assertEquals(MotionAccess.GRANTED, MotionActivity.access)
        // Lo denegado se enseña como denegado, con su salida.
        assertTrue(hay("asistente-ajustes"))
        // El permiso de avisos enciende también el interruptor de AllThis.
        assertTrue(store.data.value.remindersOn)
        rule.onNodeWithTag("asistente-lista").performScrollToNode(hasTestTag("asistente-terminar"))
        rule.onNodeWithTag("asistente-terminar").performClick(); rule.waitForIdle()
        assertFalse(hay("asistente-lista"))
        assertEquals(PermissionManager.GUIDE_VERSION, store.data.value.permGuide)
    }

    @Test fun ahoraNoNoPreguntaYNoVuelveASalir() {
        val store = Store()
        abrir(store)
        repeat(PermissionManager.order.size) { rule.onNodeWithTag("asistente-saltar").performClick(); rule.waitForIdle() }
        assertTrue(hay("asistente-final"))
        assertEquals(0, SystemAlarms.asked + AppleCalendar.requests + AppleReminders.requests + PermissionProbe.asked + MotionActivity.requests)
        assertFalse(store.data.value.remindersOn)
        rule.onNodeWithTag("asistente-lista").performScrollToNode(hasTestTag("asistente-terminar"))
        rule.onNodeWithTag("asistente-terminar").performClick(); rule.waitForIdle()
        assertEquals(PermissionManager.GUIDE_VERSION, Store().data.value.permGuide)
    }

    @Test fun noSaleSiYaSeVio() {
        val store = Store().apply { update { it.copy(permGuide = PermissionManager.GUIDE_VERSION) } }
        abrir(store)
        assertFalse(hay("asistente-lista"))
    }
}
