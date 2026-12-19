package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Place
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import kotlinx.datetime.LocalDateTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Avisos por lugar y bloqueo con Face ID. */
class PlacesLockTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-lugares").toFile().path)
        Location.fake = null; Notifier.granted = true; Notifier.scheduled = emptyList()
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0
    }

    private val now = LocalDateTime(2026, 12, 7, 20, 0)

    @Test fun avisoAlSalirConLaCompra() {
        val casa = Place("c", "Casa", 42.85, -2.67, shopping = true)
        val sin = AppData(places = listOf(casa))
        assertTrue(ReminderPlan.plan(sin, now).isEmpty()) // nada pendiente: no avisa
        val con = sin.copy(shopping = listOf(ShoppingItem("1", "Leche", "", false), ShoppingItem("2", "Pan", "", true)))
        val r = ReminderPlan.plan(con, now).single()
        assertEquals("allthis.place.c.out", r.id)
        assertEquals("Compra: Leche", r.body)
        assertEquals(false, r.place!!.onEntry)
        val llegar = ReminderPlan.plan(AppData(places = listOf(casa.copy(onArrive = true, onLeave = false, shopping = false, note = "Regar"))), now).single()
        assertEquals(true, llegar.place!!.onEntry)
        assertEquals("Regar", llegar.body)
        assertTrue(ReminderPlan.plan(AppData(places = listOf(casa.copy(enabled = false))), now).isEmpty())
    }

    @Test fun anadirLugarDondeEstoy() {
        Location.fake = LatLon(42.85, -2.67)
        val store = Store().apply { addShopping("Leche", "") }
        rule.setContent { AllThisIosApp(store, Screen.Places) }
        rule.onNodeWithTag("anadir-lugar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("guardar-lugar").performClick()
        rule.waitForIdle()
        val p = Store().data.value.places.single()
        assertEquals("Casa", p.name)
        assertTrue(p.shopping && p.onLeave)
        rule.waitUntil(3000) { Notifier.scheduled.any { it.id == "allthis.place.${p.id}.out" } }
    }

    @Test fun bloqueoAlAbrir() {
        Store().apply { setLock(true) }
        Biometrics.succeed = false
        rule.setContent { AllThisIosApp(Store()) }
        rule.waitForIdle()
        rule.onNodeWithTag("bloqueo").assertExists()
        Biometrics.succeed = true
        rule.onNodeWithTag("desbloquear").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bloqueo").assertDoesNotExist()
    }

    @Test fun activarElBloqueoPideFaceId() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("bloquear"))
        rule.onNodeWithTag("bloquear").performClick()
        rule.waitForIdle()
        assertEquals(1, Biometrics.asked)
        assertTrue(Store().data.value.lockOn)
    }
}

class LockBackgroundTest {
    @get:Rule val rule = createComposeRule()
    @Test fun alVolverDelSegundoPlanoSeBloquea() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-bloqueo").toFile().path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        Store().apply { setLock(true) }
        rule.setContent { AllThisIosApp(Store()) }
        rule.waitForIdle()
        rule.onNodeWithTag("bloqueo").assertDoesNotExist() // se desbloqueó al abrir
        Biometrics.succeed = false
        rule.runOnIdle { Biometrics.background!!.invoke() }
        rule.waitForIdle()
        rule.onNodeWithTag("bloqueo").assertExists()
    }
}
