package com.allthis.ios

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.AppFilter
import com.allthis.ios.adb.DevTab
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.PadMode
import com.allthis.ios.adb.Reach
import com.allthis.ios.adb.Scrcpy
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.Store
import com.allthis.ios.data.TcpOutcome
import com.allthis.ios.ui.LocalTestSafeArea
import com.allthis.ios.ui.LocalUiContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Entrada, mando y aplicaciones de Device Tools, como pidió Bruno el 19-dic. Todo con equipos inventados y un TV simulado. */
class TvEntradaTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var server: FakeAdbServer? = null

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-entrada").toFile().path)
        AdbKeyStore.keys.clear(); AdbKeyStore.refuse = false
        NetProbe.fakeBrowse = null; NetProbe.fakeTcp = null; NetProbe.tcpLog.clear()
        // Sin Wi-Fi: aquí solo se prueba Bonjour; el puerto 5555 está en TvRedLocalTest.
        NetProbe.fakeInterfaces = emptyList()
    }

    @After fun cerrar() {
        scope.cancel(); server?.close(); AdbNet.redirect = null
        NetProbe.fakeBrowse = null; NetProbe.fakeTcp = null; NetProbe.tcpLog.clear(); DeviceToolsController.searchMs = 20_000
        NetProbe.fakeInterfaces = null
    }

    private fun tv(): FakeAdbServer = FakeAdbServer().also { s -> server = s; AdbNet.redirect = { _, _ -> "127.0.0.1" to s.port } }
    private fun espera(que: String, ok: () -> Boolean) {
        val fin = System.nanoTime() + 20_000_000_000
        while (!ok()) { check(System.nanoTime() < fin) { "No ocurre: $que" }; Thread.sleep(10) }
    }
    private val red = listOf(
        BonjourService("Salon de prueba", "_adb._tcp.", null, 5555, "192.168.1.50"),
        BonjourService("Cocina de prueba", "_adb-tls-connect._tcp.", null, 41000, "192.168.1.51"),
    )
    private val salon = TvDevice("a1", "Salón", "192.168.1.50", lastConnected = 1_000)
    private val dormitorio = TvDevice("b2", "Dormitorio", "192.168.1.60", service = "Cocina de prueba")
    private fun guardados(auto: Boolean?) = Store().also { st -> st.update { it.copy(tvDevices = listOf(dormitorio, salon), tvAutoSearch = auto, animationsOn = false) } }

    // ---------- Búsqueda y estado ----------

    @Test fun sinPermisoNoSeBuscaYConPermisoSiAlEntrar() {
        NetProbe.fakeBrowse = red
        val st = guardados(null)
        val c = DeviceToolsController(st, scope)
        c.searchOnOpen()
        assertFalse(c.state.value.discovering); assertTrue(c.state.value.discovered.isEmpty())
        assertEquals(Reach.Unknown, c.state.value.reach(salon))
        c.allowSearch(true)
        assertEquals(2, c.state.value.discovered.size)
        assertEquals(Reach.Seen, c.state.value.reach(salon))
        assertEquals(Reach.Moved, c.state.value.reach(dormitorio))
        c.close()
        val otra = DeviceToolsController(st, scope)
        otra.searchOnOpen(); assertTrue(otra.state.value.discovering)
        otra.allowSearch(false); assertFalse(otra.state.value.discovering)
        DeviceToolsController(st, scope).let { it.searchOnOpen(); assertFalse(it.state.value.discovering) }
        // Sin Wi-Fi, buscar no abre conexiones ni prueba direcciones.
        assertTrue(NetProbe.tcpLog.isEmpty())
    }

    @Test fun elEstadoSoloDiceLoQueSeHaVisto() {
        DeviceToolsController.searchMs = 100
        NetProbe.fakeBrowse = emptyList()
        val c = DeviceToolsController(guardados(true), scope)
        c.search(); assertEquals(Reach.Searching, c.state.value.reach(salon))
        espera("fin de la búsqueda") { c.state.value.searched }
        assertEquals(Reach.NotSeen, c.state.value.reach(salon))
        NetProbe.fakeTcp = { h, _ -> TcpOutcome(h == "192.168.1.50", 1, null) }
        c.check(salon); c.check(dormitorio)
        assertEquals(Reach.Answers to Reach.Silent, c.state.value.reach(salon) to c.state.value.reach(dormitorio))
        // Solo los dos guardados, cada uno en su puerto.
        assertEquals(listOf("192.168.1.50" to 5555, "192.168.1.60" to 5555), NetProbe.tcpLog.toList())
        // Una búsqueda nueva no la corta el final de la anterior.
        DeviceToolsController.searchMs = 400; c.search(); Thread.sleep(150); c.search(); Thread.sleep(300)
        assertTrue(c.state.value.discovering)
    }

    // ---------- Nombres ----------

    @Test fun nombresComoLosEscribeScrcpy() {
        val largo = "Un reproductor con un nombre larguísimo"
        val out = "[server] INFO: Device: [X] x (Android 11)\nList of apps:\n * ${"Ajustes".padEnd(30)} com.android.settings\n - ${"VLC para Android".padEnd(30)} org.videolan.vlc\n - $largo\n   ${" ".repeat(30)} tv.ejemplo.largo\n - ${"Raro".padEnd(30)} no;vale\n"
        assertEquals(mapOf("com.android.settings" to "Ajustes", "org.videolan.vlc" to "VLC para Android", "tv.ejemplo.largo" to largo), Scrcpy.appNames(out))
        assertTrue(Scrcpy.appNames("Aborted").isEmpty())
        assertTrue(Scrcpy.listApps(1).text.endsWith("5.1 list_apps=true"))
    }

    @Test fun appsConNombreVersionYDelSistema() {
        val srv = tv()
        srv.appList = "List of apps:\n - ${"VLC para Android".padEnd(30)} org.videolan.vlc"
        val c = DeviceToolsController(Store(), scope)
        c.addDevice("Salón", "192.168.1.50"); c.connect(c.devices.single()); espera("conectar") { c.state.value.connected }
        c.setTab(DevTab.Apps); espera("apps") { c.state.value.apps != null && c.job?.isActive != true }
        c.extras.loadAppNames(); espera("nombres") { c.state.value.names.isNotEmpty() && c.job?.isActive != true }
        assertEquals("VLC para Android", c.state.value.nameOf("org.videolan.vlc"))
        assertTrue(c.state.value.apps!!.all { it.versionName != null })
        assertTrue(srv.files.keys.none { "scrcpy" in it }, "no deja el programa en el TV")
        c.setAppQuery("para andr"); assertEquals(listOf("org.videolan.vlc"), c.state.value.visibleApps.map { it.pkg })
        c.setAppQuery("")
        c.extras.setFilter(AppFilter.System); espera("sistema") { c.state.value.system != null && c.job?.isActive != true }
        val sis = c.extras.visible(c.state.value.visibleApps)
        assertTrue(sis.isNotEmpty() && sis.none { it.user } && sis.none { it.pkg == "org.videolan.vlc" })
        c.askUninstall(sis.first().pkg); assertEquals(null, c.state.value.confirm)
        // Si el programa no arranca, se dice y los nombres que había se quedan.
        srv.appList = null; c.extras.setFilter(AppFilter.All); c.extras.loadAppNames(); espera("aviso") { c.state.value.message?.contains("no ha dado los nombres") == true }
        assertEquals("VLC para Android", c.state.value.nameOf("org.videolan.vlc"))
    }

    // ---------- Pantalla ----------

    private fun textOf(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""
    private fun rotulo(tag: String, text: String) = rule.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun scrollTo(tag: String) = rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag(tag))
    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private val vm get() = DeviceToolsController.lastCreated!!

    private fun pantalla(st: Store) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f), LocalTestSafeArea provides WindowInsets(0, 40, 0, 30)) { EnHiloInterfaz { AllThisIosApp(st, Screen.DeviceTools) } }
        }
    }

    @Test fun entradaConUltimoDetectadosYGuardados() {
        NetProbe.fakeBrowse = red
        val st = guardados(true)
        tv()
        pantalla(st)
        rule.waitUntil(10_000) { vm.state.value.discovered.size == 2 }
        // La entrada enseña los guardados y los que se ven; para gestionarlos se abre la lista.
        assertTrue(hay("tv-encontrado-Salón") && hay("tv-encontrado-Dormitorio") && hay("tv-encontrado-Cocina de prueba")); assertEquals(null, vm.state.value.activeId)
        rule.onNodeWithTag("tv-gestionar").performScrollTo().performClick()
        rule.onNodeWithText("Último conectado").assertExists()
        assertTrue(rotulo("estado-Salón", "En la red"))
        scrollTo("encontrado-Cocina de prueba")
        scrollTo("estado-Dormitorio"); assertTrue(rotulo("estado-Dormitorio", "En otra dirección"))
        // Añadir desde la lista no conecta; conectar solo al pulsarlo.
        scrollTo("anadir-Cocina de prueba"); rule.onNodeWithTag("anadir-Cocina de prueba").performClick()
        assertEquals(3, st.data.value.tvDevices.size); assertEquals(null, vm.state.value.activeId)
        assertTrue(server!!.events.isEmpty())
        scrollTo("conectar-Salón"); rule.onNodeWithTag("conectar-Salón").performClick()
        rule.waitUntil(15_000) { vm.state.value.connected }
    }

    private fun conectado(): DeviceToolsController {
        val st = guardados(false); tv(); pantalla(st)
        rule.onNodeWithTag("tv-encontrado-Salón").performClick()
        rule.waitUntil(15_000) { vm.state.value.connected && hay("tv-equipo") }
        return vm
    }

    @Test fun mandoSiempreAManoSinTaparLaLista() {
        val c = conectado()
        assertFalse(hay("barra-mando"), "en la pestaña del mando sobra")
        c.setTab(DevTab.Apps); rule.waitUntil(15_000) { c.state.value.apps != null && c.job?.isActive != true && hay("barra-mando") }
        val lista = rule.onNodeWithTag("devtools-lista").fetchSemanticsNode().boundsInRoot
        val barra = rule.onNodeWithTag("barra-mando").fetchSemanticsNode().boundsInRoot
        assertTrue(lista.bottom <= barra.top + 0.5f, "la barra no tapa la lista")
        listOf("Back", "Home", "PlayPause", "VolumeDown", "VolumeUp").forEach { k ->
            val b = rule.onNodeWithTag("barra-$k").fetchSemanticsNode().boundsInRoot
            assertTrue(b.height >= 47.5f && b.width >= 43.5f, "$k ${b.size}")
        }
        rule.onNodeWithTag("barra-Home").performClick()
        rule.waitUntil(10_000) { "input keyevent 3" in server!!.commands }
        // El mando entero se abre encima y al cerrarlo se sigue en Apps.
        rule.onNodeWithTag("barra-abrir").performClick()
        rule.waitUntil(10_000) { hay("mando") }
        assertEquals(DevTab.Apps, c.state.value.tab)
        rule.onNodeWithTag("barra-abrir").performClick()
        rule.waitUntil(10_000) { !hay("mando") }
        scrollTo("app-org.videolan.vlc")
        rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag("devtools-buscar-app"))
        rule.onNodeWithTag("devtools-buscar-app").performTextInput("nada-coincide")
        rule.waitUntil(10_000) { textOf("apps-cuenta") == "0 aplicaciones" }
    }

    @Test fun gestosMandanTeclas() {
        val c = conectado()
        c.setPad(PadMode.Gestures); rule.waitUntil(10_000) { hay("panel-tactil") }
        val panel = rule.onNodeWithTag("panel-tactil")
        fun n(k: Int) = server!!.commands.count { it == "input keyevent $k" }
        fun vale(que: String, ok: () -> Boolean) = try { rule.waitUntil(10_000, ok) } catch (e: Throwable) {
            throw AssertionError("$que: ${server!!.commands.takeLast(8)}, panel ${panel.fetchSemanticsNode().boundsInRoot} de ${panel.fetchSemanticsNode().size}, modo ${c.state.value.pad}, enlace ${c.state.value.link}", e)
        }
        panel.performTouchInput { click(center) }; vale("toque") { n(23) == 1 }
        panel.performTouchInput { swipe(Offset(20f, 100f), Offset(150f, 104f), 200) }; vale("derecha") { n(22) == 2 }
        panel.performTouchInput { swipe(Offset(100f, 160f), Offset(100f, 90f), 200) }; vale("arriba") { n(19) == 1 }
        panel.performTouchInput { longClick(center, 900) }; vale("largo") { server!!.commands.any { "--longpress 23" in it } }
        rule.onNodeWithTag("panel-banda").performTouchInput { swipe(Offset(20f, 160f), Offset(20f, 100f), 200) }; vale("banda") { n(20) >= 1 }
        assertEquals(1, n(23), "deslizar y mantener no cuentan como OK")
    }

    /** Capturas con datos inventados: 320 con letra grande y 430, en tres temas. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun capturas() {
        NetProbe.fakeBrowse = red
        val srv = tv(); srv.appList = "List of apps:\n - ${"VLC para Android".padEnd(30)} org.videolan.vlc"
        val out = File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-rediseno").apply { mkdirs() }
        for (tema in listOf("sage", "neon")) for ((ancho, letra) in listOf(320 to 1.5f, 430 to 1f)) {
            val st = guardados(true).also { s -> s.update { it.copy(themeKey = tema) } }
            val scene = ImageComposeScene(ancho * 2, 1700, Density(2f, letra)) {
                CompositionLocalProvider(LocalTestSafeArea provides WindowInsets(0, 100, 0, 60), LocalUiContext provides HiloInterfaz) { AllThisIosApp(st, Screen.DeviceTools) }
            }
            fun foto(nombre: String) {
                var t = 0L; repeat(12) { javax.swing.SwingUtilities.invokeAndWait { }; scene.render(t); t += 16_000_000; Thread.sleep(5) }
                val f = File(out, "devtools-${nombre}_$tema-$ancho.png")
                f.writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes); assertTrue(f.length() > 10_000)
            }
            foto("entrada")
            val c = vm
            c.connect(c.devices.first { it.id == "a1" }); espera("conectar") { c.state.value.connected }
            foto("cruceta"); c.setPad(PadMode.Gestures); foto("gestos")
            fun baja(n: Float) = scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Scroll, Offset(ancho.toFloat(), 1500f), scrollDelta = Offset(0f, n))
            srv.media = "package=org.videolan.vlc\nactive=true\nstate=PlaybackState {state=3, position=1}\nmetadata: size=3, description=Vídeo de prueba, null, null\n"
            srv.field = "texto de prueba"; srv.channelRows = "Row: 0 _id=3, display_number=2, display_name=Canal de prueba, type=TYPE_DVB_T\n"
            c.plus.loadNow(); c.plus.readText(); c.plus.loadChannels(); espera("extras") { c.plus.state.value.channels != null && c.job?.isActive != true }
            c.setPad(PadMode.Keys); c.setTab(DevTab.Keyboard); foto("teclado"); c.setTab(DevTab.Keys); foto("mas-teclas"); baja(200f); foto("canales")
            c.setTab(DevTab.Console); c.plus.askFreeConsole(); c.confirm(); foto("consola"); baja(200f); foto("consola-libre")
            c.setTab(DevTab.Files); c.extras.openDir("/"); espera("raíz") { c.extras.state.value.dir == "/" && c.job?.isActive != true }; baja(6f); foto("sistema"); baja(-300f)
            c.setTab(DevTab.Apps); espera("apps") { c.state.value.apps != null && c.job?.isActive != true }
            c.extras.loadAppNames(); espera("nombres") { c.state.value.names.isNotEmpty() && c.job?.isActive != true }
            foto("apps"); c.close(); scene.close()
        }
    }
}
