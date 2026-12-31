package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.adb.AdbClient
import com.allthis.ios.adb.AdbCommands
import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.BatteryInfo
import com.allthis.ios.adb.DevTab
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.DiskUsage
import com.allthis.ios.adb.KeychainSigner
import com.allthis.ios.adb.MonitorParsers
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.data.Store
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Device Tools › Monitor: analizadores de Android (`ParsersTest.memoriaCpuDiscoYTemperatura`), batería y pantalla. */
class DeviceMonitorTest {
    @get:Rule val rule = createComposeRule()
    private var server: FakeAdbServer? = null

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-monitor").toFile().path)
        AdbKeyStore.keys.clear()
        AdbKeyStore.refuse = false
        DeviceToolsController.cpuGapMs = 20
        DeviceToolsController.monitorEveryMs = 250
    }

    @After fun cerrar() {
        server?.close()
        AdbNet.redirect = null
        DeviceToolsController.cpuGapMs = 1_000
        DeviceToolsController.monitorEveryMs = 5_000
    }

    private fun arrancar(srv: FakeAdbServer): FakeAdbServer {
        server = srv
        AdbNet.redirect = { _, _ -> "127.0.0.1" to srv.port }
        return srv
    }

    /** Mismos casos que la prueba de Android. */
    @Test fun memoriaCpuDiscoYTemperaturaComoAndroid() {
        val mem = MonitorParsers.memInfo("MemTotal:        3906000 kB\nMemFree:          100000 kB\nMemAvailable:    1953000 kB\n")!!
        assertEquals(3906000L, mem.totalKb); assertEquals(0.5f, mem.usedFraction, 0.001f)
        assertNull(MonitorParsers.memInfo("permission denied"))
        // Sin MemAvailable (núcleos antiguos): libre + caché.
        assertEquals(400L, MonitorParsers.memInfo("MemTotal: 1000 kB\nMemFree: 100 kB\nCached: 300 kB\n")!!.availableKb)

        val a = MonitorParsers.cpuSample("cpu  100 0 100 700 100 0 0 0 0 0\ncpu0 1 2 3 4")!!
        val b = MonitorParsers.cpuSample("cpu  200 0 200 1300 100 0 0 0 0 0\n")!!
        assertEquals(800L, a.idle); assertEquals(1000L, a.total)
        assertEquals(25, MonitorParsers.cpuUsage(a, b))
        assertNull(MonitorParsers.cpuUsage(b, a))

        val df = MonitorParsers.df("Filesystem     1K-blocks    Used Available Use% Mounted on\n/dev/block/dm-5  25000000 5000000  20000000  20% /data\n")!!
        assertEquals(DiskUsage(25000000, 5000000, 20000000), df)
        assertEquals(DiskUsage(100, 40, 60), MonitorParsers.df("Filesystem 1K-blocks Used Available Use% Mounted on\n/dev/block/very/long/name\n 100 40 60 40% /data"))
        assertNull(MonitorParsers.df("df: /data: Permission denied"))

        val thermal = """
            Current temperatures from HAL:
            	Temperature{mValue=38.5, mType=3, mName=battery, mStatus=0}
            	Temperature{mValue=52.0, mType=0, mName=CPU, mStatus=0}
        """.trimIndent()
        assertEquals(52.0f, MonitorParsers.temperature(thermal, null)!!, 0.01f)
        assertEquals(41.5f, MonitorParsers.temperature("nada", "41500")!!, 0.01f)
        assertNull(MonitorParsers.temperature("Temperature{mValue=-273.0, mType=0, mName=CPU, mStatus=0}", "0"))
        assertNull(MonitorParsers.temperature(null, null))
    }

    @Test fun bateria() {
        val phone = "Current Battery Service state:\n  AC powered: false\n  USB powered: true\n  Wireless powered: false\n  status: 2\n  present: true\n  level: 87\n  scale: 100\n  temperature: 312\n"
        assertEquals(BatteryInfo(87, 31.2f, charging = true, plugged = true), MonitorParsers.battery(phone))
        // Escala distinta de 100 y sin cargar.
        assertEquals(BatteryInfo(50, null, charging = false, plugged = false), MonitorParsers.battery("  present: true\n  level: 128\n  scale: 256\n  status: 3\n"))
        // TV Box: sin batería.
        val box = FakeAdbServer.tvBoxBatteryText
        assertTrue(MonitorParsers.batteryAbsent(box))
        assertNull(MonitorParsers.battery(box))
        assertNull(MonitorParsers.battery("Can't find service: battery"))
        assertFalse(MonitorParsers.batteryAbsent("Can't find service: battery"))
        // Valores imposibles se descartan.
        assertNull(MonitorParsers.battery("  present: true\n  level: 900\n  scale: 100\n  temperature: 5000\n"))
    }

    @Test fun ordenesDeLecturaPorAdb() = runBlocking {
        val srv = arrancar(FakeAdbServer())
        val c = AdbClient.connect("192.168.1.50", 5555, KeychainSigner("mon1"))
        val a = MonitorParsers.cpuSample(c.shell(AdbCommands.cpuStat()).output)!!
        val b = MonitorParsers.cpuSample(c.shell(AdbCommands.cpuStat()).output)!!
        assertEquals(25, MonitorParsers.cpuUsage(a, b))
        assertEquals(500000L, MonitorParsers.memInfo(c.shell(AdbCommands.memInfo()).output)!!.availableKb)
        assertEquals(20000000L, MonitorParsers.df(c.shell(AdbCommands.storage()).output)!!.availableKb)
        assertEquals("cat /sys/class/thermal/thermal_zone0/temp", AdbCommands.thermalZone0().text)
        assertEquals("df -k /data", AdbCommands.storage().text)
        c.close()
        assertEquals(0, srv.badChecksums)
    }

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private fun scrollTo(tag: String) = rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag(tag))

    @Test fun pestanaMonitorConRefrescoSoloMientrasEstaAbierta() {
        val srv = arrancar(FakeAdbServer())
        srv.battery = FakeAdbServer.tvBoxBatteryText
        val store = Store()
        store.update { it.copy(tvDevices = listOf(TvDevice("mon-tv", "Salón", "192.168.1.50"))) }
        rule.setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.DeviceTools) } }
        rule.onNodeWithTag("tv-gestionar").performClick()
        scrollTo("conectar-Salón")
        rule.onNodeWithTag("conectar-Salón").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("tv-equipo").fetchSemanticsNodes().isNotEmpty() }

        // Al abrir la pestaña mide una vez.
        DeviceToolsController.lastCreated!!.setTab(DevTab.Monitor)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("devtools-monitor").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(15_000) { DeviceToolsController.lastCreated?.state?.value?.monitor != null }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("monitor-cpu").fetchSemanticsNodes().isNotEmpty() && textOf("monitor-cpu").endsWith("%") }
        assertEquals("25 %", textOf("monitor-cpu"))
        assertEquals("75 % usada de 1,91 GB", textOf("monitor-ram"))
        assertEquals("19,07 GB libres de 23,84 GB", textOf("monitor-disco"))
        assertEquals("52,0 °C", textOf("monitor-temperatura"))
        assertEquals("Sin batería (equipo enchufado)", textOf("monitor-bateria"))
        assertTrue(textOf("monitor-encendido").contains("up 3 days"))
        val first = srv.cpuReads
        assertEquals(2, first)

        // Actualizar a mano, ahora sin thermalservice: sale la de thermal_zone0.
        srv.thermalHal = false
        scrollTo("monitor-actualizar")
        rule.onNodeWithTag("monitor-actualizar").performClick()
        rule.waitUntil(10_000) { srv.cpuReads >= 4 && DeviceToolsController.lastCreated?.state?.value?.monitor?.tempC == 47f }
        rule.waitUntil(5_000) { textOf("monitor-temperatura") == "47,0 °C" }

        // Refresco automático: sigue midiendo mientras la pestaña está abierta.
        scrollTo("monitor-auto")
        rule.onNodeWithTag("monitor-auto").performClick()
        rule.waitUntil(10_000) { srv.cpuReads >= 10 }
        assertTrue(DeviceToolsController.lastCreated!!.state.value.monitorAuto)

        // Al cambiar de pestaña se para: no queda nada midiendo.
        DeviceToolsController.lastCreated!!.setTab(DevTab.Console)
        rule.waitUntil(5_000) { DeviceToolsController.lastCreated?.state?.value?.monitorAuto == false }
        rule.waitUntil(5_000) { DeviceToolsController.lastCreated?.job?.isActive != true }
        val stopped = srv.cpuReads
        Thread.sleep(800)
        assertEquals(stopped, srv.cpuReads)
        assertEquals(DevTab.Console, DeviceToolsController.lastCreated!!.state.value.tab)

        // Solo órdenes de lectura.
        val lectura = listOf("getprop", "echo ok", "cat /proc/net/dev", "cat /proc/stat", "cat /proc/meminfo", "df -k /data", "dumpsys thermalservice", "cat /sys/class/thermal/thermal_zone0/temp", "dumpsys battery", "uptime")
        srv.commands.forEach { c -> assertTrue(lectura.any { c.startsWith(it) }, c) }
        assertEquals(0, srv.badChecksums)
    }
}
