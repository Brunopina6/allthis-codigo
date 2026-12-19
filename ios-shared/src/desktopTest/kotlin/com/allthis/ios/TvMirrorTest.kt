package com.allthis.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbMux
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.AdbUnavailableException
import com.allthis.ios.adb.DevTab
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.H264
import com.allthis.ios.adb.MirrorMode
import com.allthis.ios.adb.Scrcpy
import com.allthis.ios.adb.ScrcpyControl
import com.allthis.ios.adb.ScrcpyEvent
import com.allthis.ios.adb.ScrcpyVideoParser
import com.allthis.ios.adb.TvKey
import com.allthis.ios.adb.TvMirror
import com.allthis.ios.adb.VideoSink
import com.allthis.ios.data.Licenses
import com.allthis.ios.data.Store
import com.allthis.ios.res.Res
import com.allthis.ios.ui.MirrorTab
import com.allthis.ios.ui.MousePad
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Pantalla en directo y ratón: protocolo de scrcpy 5.1 y conexión completa con un TV simulado. Sin televisor real. */
class TvMirrorTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var server: FakeAdbServer? = null

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-directo").toFile().path)
        AdbKeyStore.keys.clear(); AdbKeyStore.refuse = false
        TvMirror.retryMs = 10
    }

    @After fun cerrar() {
        scope.cancel(); server?.close(); segundo?.close(); AdbNet.redirect = null
        AdbMux.pingMs = 10_000; TvMirror.retryMs = 100; TvMirror.loadServer = null
    }

    private fun espera(que: String, ok: () -> Boolean) {
        val fin = System.nanoTime() + 20_000_000_000
        while (!ok()) { check(System.nanoTime() < fin) { "No ocurre: $que. Directo ${vm?.mirror?.state?.value}, eventos ${server?.events}, órdenes ${server?.commands}" }; Thread.sleep(10) }
    }

    private var vm: DeviceToolsController? = null

    private fun conectado(f: FakeScrcpy?, shellV2: Boolean = true): DeviceToolsController {
        val srv = FakeAdbServer(shellV2 = shellV2).also { it.scrcpy = f; server = it }
        AdbNet.redirect = { _, _ -> "127.0.0.1" to srv.port }
        val c = DeviceToolsController(Store(), scope)
        vm = c
        assertEquals(null, c.addDevice("Salón", "192.168.1.50"))
        c.connect(c.devices.single())
        espera("conectar") { c.state.value.connected }
        return c
    }

    private class Lienzo(private val ok: (Int) -> Boolean = { true }) : VideoSink {
        val seen = CopyOnWriteArrayList<String>()
        private var n = 0
        override fun config(sps: ByteArray, pps: ByteArray) { seen += "config ${sps.size} ${pps.size}" }
        override fun frame(avcc: ByteArray, key: Boolean): Boolean { seen += (if (key) "clave " else "cuadro ") + avcc.size; return ok(n++) }
    }

    private val sps = byteArrayOf(0x67, 1, 2, 3)
    private val pps = byteArrayOf(0x68, 9)
    private val config = byteArrayOf(0, 0, 0, 1) + sps + byteArrayOf(0, 0, 0, 1) + pps
    private fun nal(type: Int, n: Int) = byteArrayOf(0, 0, 0, 1, type.toByte()) + ByteArray(n - 1) { 7 }

    // ---------- Protocolo ----------

    @Test fun programaOficialYLicencia() = runBlocking {
        val b = Res.readBytes(Scrcpy.resource)
        assertEquals(734_514, b.size)
        assertTrue(Scrcpy.isOfficial(b))
        assertFalse(Scrcpy.isOfficial(b.copyOf().also { it[1000] = (it[1000] + 1).toByte() }))
        val l = assertNotNull(Licenses.libraries.firstOrNull { it.name.startsWith("scrcpy") })
        assertTrue("Romain Vimont" in l.copyright && "Genymobile" in l.copyright)
    }

    @Test fun ordenDeArranque() {
        assertEquals(
            "CLASSPATH=/data/local/tmp/allthis-scrcpy-0000002a.jar app_process / com.genymobile.scrcpy.Server 5.1 scid=0000002a log_level=info tunnel_forward=true audio=false video=false control=true clipboard_autosync=false",
            Scrcpy.start(42, video = false).text,
        )
        assertTrue("video=true" in Scrcpy.start(1, true).text && "video_codec=h264" in Scrcpy.start(1, true).text)
        assertEquals("localabstract:scrcpy_0000002a", Scrcpy.socket(42))
    }

    @Test fun videoCortadoDeCualquierForma() {
        val all = ByteArray(65) + FakeScrcpy.be { writeInt(0x68323634) } + FakeScrcpy.size(1280, 720) +
            FakeScrcpy.packet(true, false, 0, config) + FakeScrcpy.packet(false, true, 5_000_000_000, ByteArray(100_000) { it.toByte() }) + FakeScrcpy.size(720, 1280)
        for (step in listOf(1, 3, 13, 4096, all.size)) {
            val p = ScrcpyVideoParser(ScrcpyVideoParser.preambleSize)
            val e = (all.indices step step).flatMap { p.feed(all.copyOfRange(it, minOf(it + step, all.size))) }
            assertEquals(5, e.size, "de $step en $step")
            assertEquals(ScrcpyEvent.Codec(true), e[0])
            assertEquals(ScrcpyEvent.Size(1280, 720), e[1])
            (e[2] as ScrcpyEvent.Packet).let { assertTrue(it.config && !it.key); assertContentEquals(config, it.data) }
            (e[3] as ScrcpyEvent.Packet).let { assertTrue(!it.config && it.key); assertEquals(5_000_000_000, it.ptsUs); assertContentEquals(ByteArray(100_000) { i -> i.toByte() }, it.data) }
            assertEquals(ScrcpyEvent.Size(720, 1280), e[4])
        }
    }

    @Test fun videoImposibleSeRechaza() {
        fun tras(b: ByteArray) = ScrcpyVideoParser(0).feed(FakeScrcpy.be { writeInt(0x68323634) } + b)
        assertFailsWith<AdbUnavailableException> { tras(FakeScrcpy.be { writeLong(0); writeInt(Int.MAX_VALUE) }) }
        assertFailsWith<AdbUnavailableException> { tras(FakeScrcpy.be { writeLong(0); writeInt(-1) }) }
        assertFailsWith<AdbUnavailableException> { tras(FakeScrcpy.size(0, 720)) }
        assertFailsWith<AdbUnavailableException> { ScrcpyVideoParser(0).feed(ByteArray(4)) }
    }

    @Test fun h264ParaElIphone() {
        assertContentEquals(sps, H264.parameter(config, H264.sps))
        assertContentEquals(pps, H264.parameter(config, H264.pps))
        // Separador (9) y parámetros fuera; marcas de 3 y de 4 bytes.
        val b = byteArrayOf(0, 0, 0, 1, 9, 16) + config + byteArrayOf(0, 0, 0, 1, 0x65, 5, 6) + byteArrayOf(0, 0, 1, 0x65, 8)
        assertContentEquals(byteArrayOf(0, 0, 0, 3, 0x65, 5, 6, 0, 0, 0, 2, 0x65, 8), H264.avcc(b))
        assertEquals(0, H264.avcc(config).size)
        assertEquals(0, H264.avcc(ByteArray(3)).size)
    }

    @Test fun bytesDeLasOrdenes() {
        // Igual que ControlMessageReader de scrcpy 5.1: tipo, acción, dedo -2, x, y, ancho, alto, presión, botones.
        assertContentEquals(
            FakeScrcpy.be { writeByte(2); writeByte(0); writeLong(-2); writeInt(100); writeInt(200); writeShort(1280); writeShort(720); writeShort(0xFFFF); writeInt(0); writeInt(0) },
            ScrcpyControl.touch(ScrcpyControl.Touch.Down, 100, 200, 1280, 720),
        )
        assertContentEquals(byteArrayOf(13, 0, 2, 0, 4, 1, -5, 127, -1), ScrcpyControl.mouseInput(1, -5, 500, -1))
        val c = ScrcpyControl.mouseCreate()
        assertEquals(12, c[0].toInt())
        val n = c[7].toInt()
        assertEquals("AllThis", String(c, 8, n))
        assertEquals(c.size, 10 + n + c[9 + n])
    }

    // ---------- Conexión completa ----------

    @Test fun pantallaDePuntaAPunta() {
        val f = FakeScrcpy()
        val c = conectado(f)
        val lienzo = Lienzo()
        c.mirror.start(MirrorMode.Screen)
        c.mirror.state.value.session!!.feed.attach(lienzo)
        espera("imagen") { c.mirror.state.value.live }
        assertEquals(1280 to 720, c.mirror.state.value.let { it.width to it.height })
        assertEquals(Scrcpy.sha256, f.jarSha)
        f.send(true, false, 0, config)
        f.send(false, true, 1, nal(0x65, 20_000)) // más grande que un trozo de ADB
        f.send(false, false, 2, nal(0x41, 50))
        espera("cuadros") { lienzo.seen.size == 3 }
        assertEquals(listOf("config 4 2", "clave 20004", "cuadro 54"), lienzo.seen.toList())
        // El mando sigue funcionando por su conexión.
        c.key(TvKey.entries.first()); espera("mando") { server!!.commands.any { it.startsWith("input keyevent") } }
        c.mirror.state.value.session!!.touch(ScrcpyControl.Touch.Down, 0.5f, 0.5f); c.mirror.state.value.session!!.touch(ScrcpyControl.Touch.Up, 1f, 2f)
        espera("toques") { f.control.count { it[0].toInt() == 2 } == 2 }
        val t = f.control.filter { it[0].toInt() == 2 }
        assertContentEquals(ScrcpyControl.touch(ScrcpyControl.Touch.Down, 640, 360, 1280, 720), t[0])
        assertContentEquals(ScrcpyControl.touch(ScrcpyControl.Touch.Up, 1279, 719, 1280, 720), t[1])
        f.resize(720, 1280); espera("giro") { c.mirror.state.value.width == 720 }
        c.mirror.stop()
        assertEquals(null, c.mirror.state.value.mode)
        espera("limpieza") { server!!.commands.any { it.startsWith("rm -f /data/local/tmp/allthis-scrcpy-") && it.substringAfter("scrcpy-") == f.command.substringAfter("scrcpy-").substringBefore(' ') } }
        assertTrue(c.state.value.connected)
    }

    @Test fun trasUnFalloEsperaAlSiguienteCuadroCompleto() {
        val f = FakeScrcpy(); val c = conectado(f)
        val lienzo = Lienzo { it != 1 }
        c.mirror.start(MirrorMode.Screen); c.mirror.state.value.session!!.feed.attach(lienzo); espera("imagen") { c.mirror.state.value.live }
        f.send(true, false, 0, config); f.send(false, true, 1, nal(0x65, 10)); f.send(false, false, 2, nal(0x41, 20))
        espera("petición") { f.control.any { it[0].toInt() == 17 } }
        f.send(false, false, 3, nal(0x41, 30)); f.send(false, true, 4, nal(0x65, 40))
        espera("recuperado") { lienzo.seen.lastOrNull() == "clave 44" }
        assertFalse("cuadro 34" in lienzo.seen)
    }

    @Test fun ratonSinVideoYSinPerderMovimiento() {
        val f = FakeScrcpy(); val c = conectado(f, shellV2 = false)
        c.mirror.start(MirrorMode.Mouse); espera("ratón") { c.mirror.state.value.live }
        assertTrue("video=false" in f.command)
        assertEquals(1, f.openSockets)
        repeat(100) { c.mirror.state.value.session!!.mouseMove(7, -3) }
        c.mirror.state.value.session!!.mouseClick(); c.mirror.state.value.session!!.mouseClick(secondary = true); c.mirror.state.value.session!!.mouseWheel(-2)
        fun informes() = f.control.filter { it[0].toInt() == 13 }
        espera("rueda") { informes().lastOrNull()?.get(8)?.toInt() == -2 }
        val i = informes()
        assertEquals(12, f.control.first()[0].toInt())
        assertEquals(700 to -300, i.sumOf { it[6].toInt() } to i.sumOf { it[7].toInt() })
        assertEquals(listOf(1, 0, 2, 0), i.map { it[5].toInt() }.fold(listOf(0)) { a, b -> if (a.last() == b) a else a + b }.drop(1))
        c.mirror.stop()
    }

    @Test fun falloClaro() {
        val c = conectado(null)
        c.mirror.start(MirrorMode.Screen); espera("no arranca") { c.mirror.state.value.error != null }
        assertTrue("no deja abrir su pantalla" in c.mirror.state.value.error!!)
        server!!.scrcpy = FakeScrcpy(uhid = false)
        c.mirror.start(MirrorMode.Mouse); espera("sin ratón") { c.mirror.state.value.error == "Este TV no admite el ratón" }
        server!!.scrcpy = FakeScrcpy(codec = 1)
        c.mirror.start(MirrorMode.Screen); espera("sin vídeo") { c.mirror.state.value.error?.contains("no puede enviar la imagen") == true }
        val f = FakeScrcpy(); server!!.scrcpy = f
        c.mirror.start(MirrorMode.Screen); espera("imagen") { c.mirror.state.value.live }
        f.die(); espera("corte") { c.mirror.state.value.error != null }
        assertEquals(null, c.mirror.state.value.mode)
        assertTrue(c.state.value.connected)
    }

    @Test fun programaCambiadoNoSeEnvia() {
        val c = conectado(FakeScrcpy())
        TvMirror.loadServer = { ByteArray(10) }
        c.mirror.start(MirrorMode.Screen); espera("rechazo") { c.mirror.state.value.error?.contains("no es el original") == true }
        assertTrue(server!!.files.keys.none { "scrcpy" in it })
    }

    @Test fun pantallaQuietaNoSeCorta() {
        AdbMux.pingMs = 50
        val c = conectado(FakeScrcpy())
        c.mirror.start(MirrorMode.Screen); espera("imagen") { c.mirror.state.value.live }
        espera("preguntas") { server!!.events.count { it == "ping" } >= 5 }
        assertTrue(c.mirror.state.value.live)
    }

    @Test fun cambiarDePestanaODesconectarLoApaga() {
        val c = conectado(FakeScrcpy())
        c.setTab(DevTab.Mirror); c.mirror.start(MirrorMode.Screen); espera("imagen") { c.mirror.state.value.live }
        c.setTab(DevTab.Remote); assertEquals(null, c.mirror.state.value.mode)
        c.mirror.start(MirrorMode.Mouse); espera("ratón") { c.mirror.state.value.live }
        c.setTab(DevTab.Apps); assertEquals(null, c.mirror.state.value.mode)
        c.openRemote(true); c.mirror.start(MirrorMode.Mouse); espera("ratón") { c.mirror.state.value.live }
        c.openRemote(false); assertEquals(null, c.mirror.state.value.mode)
        // De ratón a pantalla sin apagar: cada uno con su archivo.
        c.mirror.start(MirrorMode.Mouse); c.setTab(DevTab.Mirror); c.mirror.start(MirrorMode.Screen); espera("imagen") { c.mirror.state.value.width > 0 }
        c.disconnect(); assertEquals(null, c.mirror.state.value.mode)
        c.mirror.start(MirrorMode.Screen); assertEquals(null, c.mirror.state.value.mode)
    }

    // ---------- Cambios rápidos (revisión de Codex, 19-dic) ----------

    private var segundo: FakeAdbServer? = null

    /** Dos televisores; cada dirección lleva al suyo. */
    private fun dos(a: FakeScrcpy, b: FakeScrcpy): DeviceToolsController {
        val c = conectado(a)
        val srvA = server!!
        val srvB = FakeAdbServer().also { it.scrcpy = b; segundo = it }
        AdbNet.redirect = { h, _ -> "127.0.0.1" to if (h == "192.168.1.51") srvB.port else srvA.port }
        assertEquals(null, c.addDevice("Cocina", "192.168.1.51"))
        return c
    }

    @Test fun loAtrasadoDeUnTvNoLlegaAlSiguiente() {
        val a = FakeScrcpy(); val b = FakeScrcpy(width = 1920, height = 1080)
        val c = dos(a, b)
        val atascado = java.util.concurrent.CountDownLatch(1); val dentro = java.util.concurrent.CountDownLatch(1)
        val viejo = Lienzo { dentro.countDown(); atascado.await(); true }
        c.mirror.start(MirrorMode.Screen); c.mirror.state.value.session!!.feed.attach(viejo); espera("primer TV") { c.mirror.state.value.live }
        val primera = c.mirror.state.value.session!!
        // En un solo trozo: un cuadro que se atasca al dibujar y, detrás, un tamaño y un cuadro más.
        a.raw(FakeScrcpy.packet(true, false, 0, config) + FakeScrcpy.packet(false, true, 1, nal(0x65, 10)) + FakeScrcpy.size(100, 100) + FakeScrcpy.packet(false, true, 2, nal(0x65, 77)))
        assertTrue(dentro.await(10, java.util.concurrent.TimeUnit.SECONDS))
        c.connect(c.devices.first { it.alias == "Cocina" }); espera("segundo TV") { c.state.value.connected && c.state.value.activeId != c.devices.first().id }
        c.mirror.start(MirrorMode.Screen); espera("su imagen") { c.mirror.state.value.width == 1920 }
        val nuevo = Lienzo(); c.mirror.state.value.session!!.feed.attach(nuevo)
        b.send(true, false, 0, config); b.send(false, true, 1, nal(0x65, 30)); espera("su cuadro") { "clave 34" in nuevo.seen }
        atascado.countDown(); a.die(); Thread.sleep(400)
        assertEquals(1920 to 1080, c.mirror.state.value.let { it.width to it.height }); assertTrue(c.mirror.state.value.live)
        assertEquals(listOf("config 4 2", "clave 34"), nuevo.seen.toList())
        c.mirror.state.value.session!!.touch(ScrcpyControl.Touch.Down, 0.5f, 0.5f)
        // Un gesto que empezó en el primero y acaba ahora no llega al segundo.
        primera.touch(ScrcpyControl.Touch.Down, 0.1f, 0.1f); primera.mouseMove(9, 9)
        espera("toque en el segundo") { b.control.any { it[0].toInt() == 2 } }
        Thread.sleep(200); assertEquals(1, b.control.count { it[0].toInt() in listOf(2, 13) })
        assertTrue(a.control.none { it[0].toInt() == 2 }, "el primero no recibe los gestos del segundo")
        c.mirror.stop()
    }

    @Test fun cambiosSeguidosDejanSoloElUltimo() {
        val a = FakeScrcpy(); val c = conectado(a)
        repeat(15) { i ->
            c.mirror.start(MirrorMode.Mouse); Thread.sleep((i * 7L) % 40); c.mirror.state.value.session!!.mouseHold(true); c.mirror.state.value.session!!.mouseMove(5, 5)
            c.mirror.start(MirrorMode.Screen); Thread.sleep((i * 11L) % 40)
        }
        espera("pantalla") { c.mirror.state.value.let { it.live && it.mode == MirrorMode.Screen } }
        Thread.sleep(400)
        assertEquals(listOf(true, MirrorMode.Screen, null, false), c.mirror.state.value.let { listOf(it.live, it.mode, it.error, it.holding) })
        c.mirror.stop(); Thread.sleep(400)
        assertEquals(null, c.mirror.state.value.mode); assertEquals(null, c.mirror.state.value.error)
        espera("sin restos en el TV") { server!!.files.keys.none { "scrcpy" in it } }
    }

    @Test fun alSalirSeSueltaElBotonYElDedo() {
        for (salir in listOf<(DeviceToolsController) -> Unit>({ it.mirror.stop() }, { it.setTab(DevTab.Apps) }, { it.setPad(com.allthis.ios.adb.PadMode.Gestures) }, { it.disconnect() }, { it.close() })) {
            server?.close(); limpio(); val f = FakeScrcpy(); val c = conectado(f)
            c.mirror.start(MirrorMode.Mouse); espera("ratón") { c.mirror.state.value.live }
            c.mirror.state.value.session!!.mouseHold(true); espera("apretado") { f.control.any { it[0].toInt() == 13 && it[5].toInt() == 1 } }
            salir(c); espera("suelta el botón") { f.control.last().let { it[0].toInt() == 13 && it[5].toInt() == 0 } }
        }
        server?.close(); limpio(); val f = FakeScrcpy(); val c = conectado(f)
        c.mirror.start(MirrorMode.Screen); espera("imagen") { c.mirror.state.value.live }
        c.mirror.state.value.session!!.touch(ScrcpyControl.Touch.Down, 0.5f, 0.5f); espera("dedo") { f.control.any { it[0].toInt() == 2 } }
        c.setTab(DevTab.Remote); espera("suelta el dedo") { f.control.last().let { it[0].toInt() == 2 && it[1].toInt() == 1 } }
    }

    @Test fun desplazarLaListaNoLoApagaYSalirSi() {
        val f = FakeScrcpy(); val c = conectado(f)
        val ver = androidx.compose.runtime.mutableStateOf(true)
        rule.setContent { EnHiloInterfaz { if (ver.value) MousePad(c) } }
        c.mirror.start(MirrorMode.Mouse); espera("ratón") { c.mirror.state.value.live }
        ver.value = false; rule.waitForIdle()
        assertTrue(c.mirror.state.value.live)
        c.close(); assertEquals(null, c.mirror.state.value.mode)
    }

    /** Capturas a 320 con letra grande y 430, solo con `-Dallthis.capturas.dir`. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test fun capturas() {
        val out = java.io.File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-rediseno").apply { mkdirs() }
        val c = conectado(FakeScrcpy())
        fun foto(nombre: String) {
            for ((ancho, letra) in listOf(320 to 1.5f, 430 to 1f)) {
                val scene = androidx.compose.ui.ImageComposeScene(ancho * 2, 1500, androidx.compose.ui.unit.Density(2f, letra)) {
                    androidx.compose.material3.MaterialTheme { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(com.allthis.core.designsystem.theme.AllThisColors.Background).fillMaxSize().padding(16.dp)) { MirrorTab(c.mirror) } }
                }
                var t = 0L; repeat(8) { scene.render(t); t += 16_000_000 }
                val png = java.io.File(out, "directo-${nombre}_$ancho.png")
                png.writeBytes(scene.render(t).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes); scene.close()
                assertTrue(png.length() > 5_000)
            }
        }
        foto("inicio")
        c.mirror.start(MirrorMode.Screen); espera("imagen") { c.mirror.state.value.live }; foto("pantalla"); c.mirror.stop()
    }

    // ---------- Pantalla ----------

    @OptIn(ExperimentalTestApi::class)
    @Test fun panelDelRatonYToquesEnLaImagen() {
        val f = FakeScrcpy(); val c = conectado(f)
        val raton = androidx.compose.runtime.mutableStateOf(true)
        rule.setContent { EnHiloInterfaz { androidx.compose.foundation.layout.Column { if (raton.value) MousePad(c) else MirrorTab(c.mirror) } } }
        rule.onNodeWithTag("raton-encender").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("panel-tactil").fetchSemanticsNodes().isNotEmpty() }
        fun informes() = f.control.filter { it[0].toInt() == 13 }
        rule.onNodeWithTag("panel-tactil").performTouchInput { swipe(Offset(50f, 50f), Offset(150f, 50f), 200) }
        espera("movimiento") { informes().sumOf { it[6].toInt() } > 50 }
        assertTrue(informes().all { it[5].toInt() == 0 }, "deslizar no hace clic")
        rule.onNodeWithTag("panel-tactil").performTouchInput { click(center) }
        espera("clic") { informes().any { it[5].toInt() == 1 } }
        val antes = informes().sumOf { it[8].toInt() }
        rule.onNodeWithTag("panel-tactil").performTouchInput {
            down(0, Offset(50f, 50f)); down(1, Offset(90f, 50f))
            repeat(10) { moveBy(0, Offset(0f, 12f)); moveBy(1, Offset(0f, 12f)) }
            up(0); up(1)
        }
        espera("rueda") { informes().sumOf { it[8].toInt() } > antes }
        // Arrastrar: el botón sigue apretado mientras se mueve.
        val n = informes().size
        rule.onNodeWithTag("raton-arrastrar").performClick()
        rule.onNodeWithTag("panel-tactil").performTouchInput { swipe(Offset(50f, 50f), Offset(150f, 50f), 200) }
        rule.onNodeWithTag("raton-arrastrar").performClick()
        espera("soltar") { informes().size > n + 1 && informes().last()[5].toInt() == 0 }
        assertTrue(informes().drop(n).dropLast(1).all { it[5].toInt() == 1 } && informes().drop(n).sumOf { it[6].toInt() } > 50)
        // La banda de al lado mueve la rueda.
        val rueda = informes().count { it[8].toInt() != 0 }
        rule.onNodeWithTag("panel-banda").performTouchInput { swipe(Offset(20f, 50f), Offset(20f, 150f), 200) }
        espera("banda") { informes().count { it[8].toInt() != 0 } > rueda }
        raton.value = false; rule.waitForIdle()
        rule.onNodeWithTag("directo-ver").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("directo-imagen").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("directo-imagen").assertIsDisplayed().performTouchInput { click(center) }
        espera("toque") { f.control.count { it[0].toInt() == 2 } >= 2 }
        val t = f.control.filter { it[0].toInt() == 2 }
        assertEquals(0 to 1, t.first()[1].toInt() to t.last()[1].toInt())
    }
}
