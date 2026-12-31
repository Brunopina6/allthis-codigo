package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.Confirm
import com.allthis.ios.adb.DevTab
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.LinkState
import com.allthis.ios.adb.PadMode
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvHistory
import com.allthis.ios.adb.TvKey
import com.allthis.ios.adb.TvParsers
import com.allthis.ios.data.Haptics
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.Store
import com.allthis.ios.ui.LocalTestSafeArea
import com.allthis.ios.ui.LocalUiContext
import com.allthis.ios.ui.LocalTvBuzz
import com.allthis.ios.ui.TvBackdrop
import com.allthis.ios.ui.TvLook
import com.allthis.ios.ui.TvPush
import com.allthis.ios.ui.TvTool
import com.allthis.ios.ui.rememberTvPush
import com.allthis.ios.ui.tvTap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Device Tools con su diseño nuevo (31-dic): lo medido, el tacto, la ruleta, los tres fondos y que ninguna herramienta esté vacía. */
class DeviceToolsPantallaTest {
    @get:Rule val rule = createComposeRule()
    private var server: FakeAdbServer? = null
    private val vm get() = DeviceToolsController.lastCreated!!
    private val memoria = """
        Applications Memory Usage (in Kilobytes):
        Uptime: 1 Realtime: 1

        Total RSS by process:
            900,000K: com.netflix.ninja (pid 1 / activities)
            800,000K: org.videolan.vlc (pid 2)

        Total PSS by process:
            312,456K: com.netflix.ninja (pid 1 / activities)
            200,000K: com.android.systemui (pid 9)
             91,544K: com.netflix.ninja:remote (pid 3)
             88,000K: org.videolan.vlc (pid 2 / activities)
             70,000K: surfaceflinger (pid 4)

        Total PSS by OOM adjustment:
            500,000K: Native
    """.trimIndent()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-tv-pantalla").toFile().path)
        AdbKeyStore.keys.clear(); AdbKeyStore.refuse = false; Haptics.played.clear(); testReduceMotion.value = false
        NetProbe.fakeBrowse = null; NetProbe.fakeTcp = null; NetProbe.fakeInterfaces = emptyList()
    }
    @After fun cerrar() { server?.close(); AdbNet.redirect = null; NetProbe.fakeInterfaces = null; testReduceMotion.value = false; TvLook.backdrop = TvBackdrop.Sky }

    private fun tv() = FakeAdbServer().also { s -> server = s; s.meminfo = memoria; AdbNet.redirect = { _, _ -> "127.0.0.1" to s.port } }
    private fun datos(tema: String = "sage") = Store().also { s -> s.update { it.copy(themeKey = tema, tvDevices = listOf(TvDevice("a1", "Salón", "192.168.1.50", lastConnected = 1_000)), tvAutoSearch = false, animationsOn = false) } }
    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun texto(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""
    private fun toca(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun quieto() { rule.waitUntil(20_000) { vm.job?.isActive != true && !vm.state.value.measuring }; rule.waitForIdle() }
    private fun conectado(st: Store = datos(), srv: FakeAdbServer = tv()): FakeAdbServer {
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(1f, 1f), LocalTestSafeArea provides WindowInsets(0, 40, 0, 30)) { EnHiloInterfaz { AllThisIosApp(st, Screen.DeviceTools) } } }
        toca("tv-encontrado-Salón"); rule.waitUntil(15_000) { vm.state.value.connected && hay("tv-equipo") }; quieto()
        assertTrue(rule.onNodeWithTag("tv-equipo").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Heading), "VoiceOver salta aquí por encabezados")
        return srv
    }

    // ---------- Lo medido ----------

    @Test fun memoriaPorAplicacion() {
        val m = TvParsers.memoryByApp(memoria)!!
        assertEquals(listOf("com.netflix.ninja" to 404_000L, "com.android.systemui" to 200_000L, "org.videolan.vlc" to 88_000L), m.toList(), "PSS, con los procesos de una misma aplicación sumados")
        assertEquals(mapOf("com.a.b" to 66_031L), TvParsers.memoryByApp("Total PSS by process:\n   66031 kB: com.a.b (pid 12)\n\n  1 kB: com.no.cuenta (pid 3)\n"))
        assertNull(TvParsers.memoryByApp("Total RSS by process:\n  5K: com.a.b (pid 1)\n")); assertNull(TvParsers.memoryByApp("Permission Denial")); assertNull(TvParsers.memoryByApp(""))
    }

    @Test fun estadoEnsenaSoloLoMedido() {
        val srv = conectado(); toca("tv-seccion-State"); quieto()
        rule.waitUntil(10_000) { vm.state.value.use != null && hay("tv-detener-org.videolan.vlc") }
        val r = vm.state.value.monitor!!.reply!!; assertTrue(r in 0..5_000); assertEquals("Conectado · respondió en $r ms", texto("tv-conexion"))
        assertTrue(texto("tv-medido").let { it.startsWith("Medido: ") && it.endsWith("Abierta entonces: Netflix") }, texto("tv-medido"))
        assertEquals("com.a.b", TvParsers.openApp("  topResumedActivity=ActivityRecord{9 u0 com.a.b/.X t1}")); assertNull(TvParsers.openApp("mResumedActivity: null"))
        assertTrue(hay("tv-detener-com.netflix.ninja")); assertFalse(hay("tv-detener-com.android.systemui"), "lo que el TV necesita no se ofrece")
        // Detener y vaciar preguntan antes.
        rule.onNodeWithTag("tv-detener-org.videolan.vlc").performScrollTo().performClick(); assertEquals(Confirm.ForceStop("org.videolan.vlc"), vm.state.value.confirm); toca("cancelar")
        rule.onNodeWithTag("tv-vaciar").performScrollTo().performClick(); assertTrue(vm.state.value.confirm is Confirm.Ask); toca("cancelar")
        assertTrue(srv.commands.none { "force-stop" in it || "trim-caches" in it })
        rule.onNodeWithTag("tv-ver-todo").performScrollTo().performClick(); assertTrue(hay("devtools-monitor")); toca("tv-volver"); assertEquals(DevTab.Home, vm.state.value.tab)
    }

    @Test fun siElTvNoDejaLeerloSeDice() {
        val srv = tv(); srv.meminfo = null; conectado(srv = srv); toca("tv-seccion-State"); quieto()
        rule.waitUntil(10_000) { vm.state.value.use != null }
        assertNull(vm.state.value.use!!.memory); assertTrue(vm.state.value.connected)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("tv-uso").fetchSemanticsNodes().isNotEmpty() && rule.onAllNodes(androidx.compose.ui.test.hasText("El TV no deja leer lo que usa cada aplicación.")).fetchSemanticsNodes().isNotEmpty() }
    }

    // ---------- Tacto ----------

    @Test fun unaVibracionPorToqueYNingunaSiEstaApagada() {
        val st = datos(); st.update { it.copy(hapticsOn = true) }; val srv = conectado(st)
        for (k in listOf("Up", "Ok", "Home", "VolumeUp", "Mute", "PlayPause")) { Haptics.played.clear(); rule.onNodeWithTag("tv-tecla-$k").performScrollTo().performClick(); rule.waitForIdle(); assertEquals(1, Haptics.played.size, k) }
        // Con VoiceOver no se baja el dedo.
        Haptics.played.clear(); rule.onNodeWithTag("tv-tecla-Left").performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle(); assertEquals(1, Haptics.played.size)
        quieto(); assertEquals(1, srv.commands.count { it == "input keyevent 21" })
        st.update { it.copy(hapticsOn = false) }; rule.waitForIdle(); Haptics.played.clear(); toca("tv-tecla-Ok"); assertEquals(0, Haptics.played.size)
        quieto(); assertEquals(2, srv.commands.count { it == "input keyevent 23" })
    }

    /** Hundido mientras el dedo siga puesto; vuelve al soltar o si la lista se lleva el dedo, y entonces tampoco manda nada. */
    @Test fun sigueHundidoMientrasElDedoEstaPuesto() {
        var push: TvPush? = null; var veces = 0; var vibra = 0
        rule.setContent { CompositionLocalProvider(LocalTvBuzz provides { vibra++ }) {
            Column(Modifier.size(200.dp).verticalScroll(rememberScrollState()).testTag("lista")) {
                val p = rememberTvPush(true); push = p
                Box(Modifier.size(200.dp, 150.dp).testTag("boton").tvTap(p) { veces++ })
                Box(Modifier.size(200.dp, 900.dp))
            }
        } }
        val b = rule.onNodeWithTag("boton")
        b.performTouchInput { down(center) }; rule.mainClock.advanceTimeBy(600); rule.waitForIdle(); assertEquals(1f, push!!.depth.value, 0.01f, "hundido"); assertEquals(0, veces); assertEquals(1, vibra)
        b.performTouchInput { moveBy(Offset(1f, 1f)) }; rule.mainClock.advanceTimeBy(300); assertEquals(1f, push!!.depth.value, 0.01f, "un temblor del dedo no lo suelta")
        b.performTouchInput { up() }; rule.mainClock.advanceTimeBy(2_000); rule.waitForIdle(); assertEquals(0f, push!!.depth.value, 0.01f); assertEquals(1, veces); assertEquals(1, vibra)
        rule.onNodeWithTag("lista").performTouchInput { down(center); repeat(8) { moveBy(Offset(0f, -12f)) } }; rule.mainClock.advanceTimeBy(2_000); rule.waitForIdle(); assertEquals(0f, push!!.depth.value, 0.01f, "la lista se lo ha llevado")
        rule.onNodeWithTag("lista").performTouchInput { up() }; rule.waitForIdle(); assertEquals(1, veces)
    }

    @Test fun reducirMovimientoQuitaElHundimiento() {
        val st = datos(); st.update { it.copy(animationsOn = true) }; conectado(st)
        vm.setTab(DevTab.Settings); rule.waitUntil(5_000) { hay("tv-tacto") }
        fun dice(t: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
        rule.waitUntil(5_000) { dice("Hundimiento de la cruceta y del OK: activado") }
        testReduceMotion.value = true; rule.waitUntil(5_000) { dice("Hundimiento de la cruceta y del OK: desactivado") }
    }

    // ---------- Volumen ----------

    private fun pasos(srv: FakeAdbServer): Int = srv.commands.filter { it.startsWith("input keyevent 2") }.sumOf { c -> c.removePrefix("input keyevent ").split(' ').sumOf { if (it == "24") 1.toInt() else if (it == "25") -1 else 0 } }

    @Test fun laRuletaJuntaPasosSinPerderNinguno() {
        val srv = conectado()
        repeat(12) { vm.turn(TvKey.VolumeUp) }; quieto()
        assertEquals(12, pasos(srv)); assertTrue(srv.commands.count { it.startsWith("input keyevent 24") } < 12, "varios pasos en una orden: ${srv.commands.takeLast(5)}")
        repeat(3) { vm.turn(TvKey.VolumeDown) }; quieto(); assertEquals(9, pasos(srv))
        repeat(40) { vm.turn(TvKey.VolumeUp) }; repeat(5) { vm.turn(TvKey.VolumeDown) }; quieto(); assertEquals(44, pasos(srv), "tampoco si son muchos a la vez")
        // El dedo por la ruleta: hacia la derecha sube y hacia la izquierda baja.
        val antes = pasos(srv); val regla = rule.onNodeWithTag("tv-regla").performScrollTo()
        regla.performTouchInput { down(center); repeat(8) { moveBy(Offset(10f, 0f)) }; up() }; quieto(); val sube = pasos(srv) - antes; assertTrue(sube in 5..9, "$sube")
        regla.performTouchInput { down(center); repeat(8) { moveBy(Offset(-10f, 0f)) }; up() }; quieto(); assertEquals(antes, pasos(srv))
        // Sin conexión no queda nada guardado para el siguiente equipo.
        vm.disconnect(); vm.turn(TvKey.VolumeUp); assertEquals("Conecta primero un equipo", vm.state.value.message)
    }

    /** El panel empieza dentro de la franja del gesto de volver: usarlo no puede cerrar Device Tools. */
    @Test fun elTouchpadNoVuelveAtras() {
        conectado(); toca("tv-panel-Gestures"); val caja = rule.onNodeWithTag("panel-tactil").fetchSemanticsNode().boundsInRoot; assertTrue(caja.left < 30f, "$caja")
        rule.onNodeWithTag("panel-tactil").performTouchInput { down(Offset(5f, 80f)); repeat(10) { moveBy(Offset(20f, 0f)) }; up() }; rule.waitForIdle()
        assertTrue(hay("tv-secciones")); assertTrue(vm.state.value.connected)
        toca("tv-apps"); quieto(); val lista = rule.onNodeWithTag("devtools-lista")
        lista.performTouchInput { down(Offset(5f, 200f)); repeat(10) { moveBy(Offset(20f, 0f)) }; up() }; rule.waitForIdle(); assertEquals(DevTab.Remote, vm.state.value.tab, "fuera del panel, el gesto sigue volviendo")
    }

    /** Medir tarda, pero va aparte: el mando contesta mientras tanto, y al irse se deja de preguntar. */
    @Test fun medirNoHaceEsperarAlMando() {
        val srv = conectado(); srv.slowMeminfoMs = 3_000; toca("tv-seccion-State"); rule.waitUntil(15_000) { "dumpsys meminfo" in srv.commands }
        toca("tv-seccion-Remote"); val t = System.nanoTime(); toca("tv-tecla-Up"); rule.waitUntil(10_000) { "input keyevent 19" in srv.commands }
        assertTrue(System.nanoTime() - t < 2_000_000_000, "la tecla no espera a la medida"); assertFalse(vm.state.value.measuring); assertNull(vm.state.value.use)
        srv.slowMeminfoMs = 0; toca("tv-seccion-State"); rule.waitUntil(20_000) { vm.state.value.use?.memory != null }; assertTrue(vm.state.value.connected)
    }

    // ---------- Fondos ----------

    @Test fun tresFondosSinTocarElTemaDeAllThis() {
        val st = datos("neon"); conectado(st); assertTrue(ThemeState.current.isDark)
        vm.setTab(DevTab.Settings); rule.waitUntil(5_000) { hay("tv-fondo-White") }
        toca("tv-fondo-White"); assertEquals("blanco", st.data.value.tvBackdrop); assertFalse(ThemeState.current.isDark); assertFalse(TvLook.darkTop); assertEquals("neon", st.data.value.themeKey)
        toca("tv-fondo-Dusk"); assertEquals("atardecer", st.data.value.tvBackdrop); assertTrue(ThemeState.current.isDark); assertTrue(TvLook.darkTop)
        toca("tv-fondo-White"); toca("tv-volver"); toca("tv-seccion-Tools"); rule.onNodeWithTag("tv-Exit").performScrollTo().performClick(); rule.waitForIdle()
        assertFalse(hay("tv-secciones")); assertTrue(ThemeState.current.isDark, "fuera, el tema de siempre")
        assertEquals(TvBackdrop.Sky, TvBackdrop.of("otra cosa"))
    }

    // ---------- Herramientas ----------

    @Test fun ningunaHerramientaEstaVacia() {
        val st = datos(); st.update { it.copy(tvHistory = listOf(TvHistory("a1", 5_000, "com.android.egg", disable = true, ok = true), TvHistory("otro", 5_000, "com.de.otro", disable = true, ok = true))) }
        val srv = conectado(st); com.allthis.ios.data.FileIo.picked = emptyList()
        for (t in TvTool.entries - TvTool.Exit) {
            toca("tv-seccion-Tools"); rule.onNodeWithTag("tv-${t.name}").performScrollTo().performClick(); quieto(); val s = vm.state.value
            when (t) {
                TvTool.Reboot -> { assertEquals(Confirm.Reboot, s.confirm); toca("cancelar") }
                TvTool.ResetKey -> { assertTrue(s.confirm is Confirm.Revoke); toca("cancelar") }
                TvTool.Pair -> { assertEquals("a1", s.pair?.device?.id); toca("emparejar-cancelar") }
                else -> {
                    assertFalse(s.tab.section, t.name); val lista = rule.onNodeWithTag("devtools-lista").fetchSemanticsNode(); assertTrue(lista.children.isNotEmpty(), t.name)
                    if (t == TvTool.History) { assertTrue(hay("tv-historial")); assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("com.de.otro", substring = true)).fetchSemanticsNodes().isEmpty(), "solo lo de este TV") }
                    toca("tv-volver"); assertEquals(DevTab.Tools, vm.state.value.tab, t.name)
                }
            }
        }
        assertEquals(LinkState.Connected, vm.state.value.link); assertTrue(srv.commands.none { it == "reboot" || it.startsWith("pm uninstall") || "disable-user" in it })
    }

    @Test fun volverDesdeCadaSitio() {
        conectado(); toca("tv-apps"); assertEquals(DevTab.Apps, vm.state.value.tab); toca("tv-volver"); assertEquals(DevTab.Remote, vm.state.value.tab)
        toca("tv-equipo"); assertEquals(DevTab.Devices, vm.state.value.tab); quieto(); toca("devtools-desconectar"); assertEquals(null, vm.state.value.activeId); assertTrue(hay("devtools-lista"))
        toca("tv-volver"); assertTrue(hay("tv-entrada")); toca("tv-ajustes"); assertTrue(hay("tv-fondo-Sky")); toca("tv-volver"); assertTrue(hay("tv-entrada"))
    }

    // ---------- Capturas ----------

    /** Con datos inventados, solo si se pide con ALLTHIS_CAPTURAS_TV. Los tres fondos, con tema claro y oscuro. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun capturas() {
        val out = File(System.getenv("ALLTHIS_CAPTURAS_TV") ?: return).apply { mkdirs() }
        for (tema in listOf("sage", "neon")) for (fondo in TvBackdrop.entries) for ((ancho, alto, letra) in listOf(Triple(430, 932, 1f), Triple(320, 568, 1f), Triple(430, 932, 2f), Triple(320, 568, 2f))) {
            val srv = tv(); val st = datos(tema).also { s -> s.update { it.copy(tvBackdrop = fondo.key) } }
            val isla = alto > 800
            val scene = ImageComposeScene(ancho * 2, alto * 2, Density(2f, letra)) {
                CompositionLocalProvider(LocalTestSafeArea provides if (isla) WindowInsets(0, 108, 0, 68) else WindowInsets(0, 40, 0, 0), LocalUiContext provides HiloInterfaz) { AllThisIosApp(st, Screen.DeviceTools) }
            }
            var t = 0L
            fun espera(que: String, ok: () -> Boolean) { val fin = System.nanoTime() + 20_000_000_000; while (!ok()) { check(System.nanoTime() < fin) { "No ocurre: $que" }; javax.swing.SwingUtilities.invokeAndWait { }; scene.render(t); t += 16_000_000; Thread.sleep(5) } }
            fun foto(nombre: String) { repeat(25) { javax.swing.SwingUtilities.invokeAndWait { }; scene.render(t); t += 16_000_000; Thread.sleep(4) }
                val f = File(out, "${fondo.name}_${nombre}_${tema}_${ancho}_${(letra * 100).toInt()}.png"); f.writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes); assertTrue(f.length() > 8_000) }
            foto("1_entrada"); val c = vm
            c.connect(c.devices.single()); espera("conectar") { c.state.value.connected && c.job?.isActive != true }
            foto("3_mando"); c.setPad(PadMode.Gestures); foto("3_tactil"); c.setPad(PadMode.Mouse); foto("3_raton_apagado"); c.setPad(PadMode.Keys)
            c.setTab(DevTab.Home); espera("medir") { c.state.value.use != null && !c.state.value.measuring && c.job?.isActive != true }; foto("2_estado")
            c.setTab(DevTab.Tools); foto("4_herramientas"); c.setTab(DevTab.Settings); foto("5_ajustes")
            if (letra == 1f) { c.setTab(DevTab.Apps); espera("apps") { c.state.value.apps != null && c.job?.isActive != true }; foto("6_apps"); c.setTab(DevTab.Keyboard); foto("7_teclado"); c.setTab(DevTab.Devices); foto("8_equipos") }
            c.close(); scene.close(); srv.close()
        }
    }
}
