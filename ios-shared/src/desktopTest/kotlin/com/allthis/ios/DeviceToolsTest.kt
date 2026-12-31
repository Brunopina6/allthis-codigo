package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.adb.AdbClient
import com.allthis.ios.adb.AdbCommands
import com.allthis.ios.adb.AdbExecutor
import com.allthis.ios.adb.AdbKeyFormat
import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbMessage
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.AdbParsers
import com.allthis.ios.adb.AdbUnavailableException
import com.allthis.ios.adb.AdbWire
import com.allthis.ios.adb.DebloatCatalog
import com.allthis.ios.adb.DebloatClass
import com.allthis.ios.adb.DebloatClassifier
import com.allthis.ios.adb.DebloatPlanner
import com.allthis.ios.adb.DebloatRunner
import com.allthis.ios.adb.DiagCommand
import com.allthis.ios.adb.KeychainSigner
import com.allthis.ios.adb.LanAddress
import com.allthis.ios.adb.Md5
import com.allthis.ios.adb.PackageName
import com.allthis.ios.adb.PackageScope
import com.allthis.ios.adb.ShellCommand
import com.allthis.ios.adb.ShellQuote
import com.allthis.ios.adb.ShellResult
import com.allthis.ios.adb.TextInput
import com.allthis.ios.adb.TvHistory
import com.allthis.ios.adb.TvKey
import com.allthis.ios.adb.UserAppGuard
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Store
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Device Tools en el iPhone: protocolo ADB, claves, reglas de seguridad, optimización reversible y pantalla. */
class DeviceToolsTest {
    @get:Rule val rule = createComposeRule()
    private var server: FakeAdbServer? = null

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-devicetools").toFile().path)
        AdbKeyStore.keys.clear()
        AdbKeyStore.refuse = false
    }

    @After fun cerrar() {
        server?.close()
        AdbNet.redirect = null
    }

    private fun arrancar(srv: FakeAdbServer): FakeAdbServer {
        server = srv
        AdbNet.redirect = { _, _ -> "127.0.0.1" to srv.port }
        return srv
    }

    // ---------- Mensajes ----------

    @Test fun codificacionDeMensajes() {
        val data = "host::features=shell_v2\u0000".toByteArray()
        val b = AdbWire.encode(AdbMessage(AdbWire.cmdCnxn, AdbWire.version, AdbWire.maxData, data))
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(24 + data.size, b.size)
        assertEquals("CNXN", String(b, 0, 4))
        assertEquals(0x01000001, bb.getInt(4))
        assertEquals(256 * 1024, bb.getInt(8))
        assertEquals(data.size, bb.getInt(12))
        assertEquals(data.sumOf { it.toInt() and 0xFF }, bb.getInt(16))
        assertEquals(AdbWire.cmdCnxn.inv(), bb.getInt(20))
        assertContentEquals(data, b.copyOfRange(24, b.size))
        listOf(AdbWire.cmdOpen to "OPEN", AdbWire.cmdOkay to "OKAY", AdbWire.cmdWrte to "WRTE", AdbWire.cmdClse to "CLSE", AdbWire.cmdAuth to "AUTH", AdbWire.cmdSync to "SYNC", AdbWire.cmdStls to "STLS")
            .forEach { (c, n) -> assertEquals(n, AdbWire.name(c)) }
        // Suma con bytes altos (sin signo) y cabecera de vuelta.
        assertEquals(255 * 3 + 1, AdbWire.checksum(byteArrayOf(-1, -1, -1, 1)))
        val h = AdbWire.decodeHeader(b.copyOfRange(0, 24))
        assertEquals(AdbWire.cmdCnxn, h.command); assertEquals(data.size, h.length)
        // Mágico incorrecto o longitud absurda: se rechaza.
        val bad = b.copyOfRange(0, 24).also { it[20] = 0 }
        assertFailsWith<AdbUnavailableException> { AdbWire.decodeHeader(bad) }
        val huge = AdbWire.encode(AdbMessage(AdbWire.cmdWrte, 1, 2)).copyOfRange(0, 24).also { AdbWire.putLe(it, 12, 50 * 1024 * 1024) }
        assertFailsWith<AdbUnavailableException> { AdbWire.decodeHeader(huge) }
    }

    // ---------- Claves ----------

    /** La estructura de Android (core-devicetools AdbKeys.adbStruct) calculada con BigInteger. */
    private fun javaStruct(pub: RSAPublicKey): ByteArray {
        val r32 = BigInteger.ONE.shiftLeft(32)
        var n = pub.modulus
        var rr = BigInteger.ONE.shiftLeft(64 * 32).modPow(BigInteger.valueOf(2), n)
        val n0inv = n.mod(r32).modInverse(r32)
        val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(64); buf.putInt(n0inv.negate().toInt())
        val nW = IntArray(64); val rrW = IntArray(64)
        for (i in 0 until 64) {
            var d = rr.divideAndRemainder(r32); rr = d[0]; rrW[i] = d[1].toInt()
            d = n.divideAndRemainder(r32); n = d[0]; nW[i] = d[1].toInt()
        }
        nW.forEach { buf.putInt(it) }; rrW.forEach { buf.putInt(it) }
        buf.putInt(pub.publicExponent.toInt())
        return buf.array()
    }

    @Test fun clavePublicaAdbIgualQueJava() {
        repeat(4) {
            val pub = KeyPairGenerator.getInstance("RSA").run { initialize(2048); genKeyPair() }.public as RSAPublicKey
            val mine = AdbKeyFormat.parseDer(pub.encoded)!!
            assertEquals(pub.modulus, BigInteger(1, mine.modulus))
            assertEquals(65537, mine.exponent)
            val expected = javaStruct(pub)
            assertContentEquals(expected, AdbKeyFormat.struct(mine))
            val line = AdbKeyFormat.publicKeyLine(mine)
            assertEquals(Base64.getEncoder().encodeToString(expected) + " allthis@iphone", line)
            val md5 = MessageDigest.getInstance("MD5").digest(expected).joinToString(":") { "%02X".format(it) }
            assertEquals(md5, AdbKeyFormat.fingerprint(mine))
        }
        // PKCS#1 (lo que entrega el Llavero de iOS): SEQUENCE { INTEGER n, INTEGER e }.
        val pub = KeyPairGenerator.getInstance("RSA").run { initialize(2048); genKeyPair() }.public as RSAPublicKey
        fun derInt(v: BigInteger): ByteArray { val b = v.toByteArray(); return byteArrayOf(0x02) + derLen(b.size) + b }
        val body = derInt(pub.modulus) + derInt(pub.publicExponent)
        val pkcs1 = byteArrayOf(0x30) + derLen(body.size) + body
        val p = AdbKeyFormat.parseDer(pkcs1)!!
        assertEquals(pub.modulus, BigInteger(1, p.modulus))
        assertNull(AdbKeyFormat.parseDer(byteArrayOf(1, 2, 3)))
    }

    private fun derLen(n: Int): ByteArray = when {
        n < 0x80 -> byteArrayOf(n.toByte())
        n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
        else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
    }

    @Test fun md5IgualQueJava() {
        val r = Random(7)
        listOf(0, 1, 55, 56, 57, 63, 64, 65, 119, 120, 524, 1000).forEach { n ->
            val b = r.nextBytes(n)
            assertContentEquals(MessageDigest.getInstance("MD5").digest(b), Md5.digest(b), "longitud $n")
        }
    }

    // ---------- Intercambio completo contra el servidor simulado ----------

    @Test fun primeraConexionPideAutorizacionYLuegoFirma() = runBlocking {
        val srv = arrancar(FakeAdbServer())
        var esperando = false
        val c = AdbClient.connect("192.168.1.50", 5555, KeychainSigner("tv1")) { esperando = true }
        assertTrue(esperando, "Debe avisar de que el TV muestra «¿Permitir la depuración?»")
        assertEquals(listOf("firma-rechazada", "clave-publica"), srv.events.toList())
        assertTrue(srv.keyLine!!.endsWith(" allthis@iphone"))
        assertEquals("host::features=shell_v2,cmd", srv.clientBanner)
        assertTrue("shell_v2" in c.features)
        assertEquals("SK1", c.props["ro.product.model"])
        // Shell v2: salida y código de salida.
        val r = c.shell(AdbCommands.getprop())
        assertEquals(0, r.exitCode)
        assertEquals("Ugoos", AdbParsers.getprop(r.output)["ro.product.manufacturer"])
        val bad = c.shell(DiagCommand.Free.command)
        assertEquals(127, bad.exitCode); assertFalse(bad.ok)
        c.close()
        // Segunda vez: el TV ya conoce la clave y basta con la firma del token.
        srv.events.clear()
        val c2 = AdbClient.connect("192.168.1.50", 5555, KeychainSigner("tv1"))
        assertEquals(listOf("firma-aceptada"), srv.events.toList())
        assertTrue(c2.shell(AdbCommands.echoOk()).ok)
        c2.close()
        assertEquals(0, srv.badChecksums)
    }

    @Test fun sinPermitirEnElTvSeExplica() = runBlocking {
        arrancar(FakeAdbServer(autoApprove = false))
        val e = assertFailsWith<AdbUnavailableException> { AdbClient.connect("192.168.1.50", 5555, KeychainSigner("tv2"), authWait = 800) }
        assertEquals(AdbClient.unauthorized, e.message)
    }

    @Test fun revocarClaveObligaAPermitirOtraVez() = runBlocking {
        val srv = arrancar(FakeAdbServer())
        AdbClient.connect("192.168.1.50", 5555, KeychainSigner("tv3")).close()
        assertTrue(AdbKeyStore.delete("tv3"))
        srv.events.clear()
        AdbClient.connect("192.168.1.50", 5555, KeychainSigner("tv3")).close()
        assertEquals(listOf("firma-rechazada", "clave-publica"), srv.events.toList())
        assertEquals(2, srv.authorized.size)
    }

    @Test fun shellSinV2CapturaPushYTrozos() = runBlocking {
        val srv = arrancar(FakeAdbServer(shellV2 = false, maxData = 4096))
        val c = AdbClient.connect("192.168.1.50", 5555, KeychainSigner("tv4"))
        assertFalse("shell_v2" in c.features)
        val r = c.shell(AdbCommands.listPackages(PackageScope.User))
        assertEquals(0, r.exitCode)
        assertEquals(listOf("com.netflix.ninja", "org.videolan.vlc"), AdbParsers.packages(r.output).map { it.name })
        assertEquals(127, c.shell(DiagCommand.Battery.command).exitCode)
        // Captura PNG en binario por exec:, en varios WRTE de 4 KB.
        srv.png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + Random(1).nextBytes(20_000)
        assertContentEquals(srv.png, c.exec(AdbCommands.screencap()))
        // Envío por sync: más grande que maxdata y que un bloque DATA de 64 KB.
        val bytes = Random(2).nextBytes(150_000)
        var progress = 0L
        assertNull(c.push(bytes, "/sdcard/Download/prueba.bin", 1_700_000_000) { progress = it })
        assertContentEquals(bytes, srv.files["/sdcard/Download/prueba.bin"])
        assertEquals(150_000L, progress)
        // Sigue funcionando después del sync.
        assertTrue(c.shell(AdbCommands.echoOk()).ok)
        c.close()
        assertEquals(0, srv.badChecksums)
    }

    @Test fun conexionRechazadaOCortada() = runBlocking {
        AdbNet.redirect = { _, _ -> "127.0.0.1" to 1 }
        assertFailsWith<AdbUnavailableException> { AdbClient.connect("192.168.1.50", 5555, KeychainSigner("tv5")) }
        AdbKeyStore.refuse = true
        val srv = arrancar(FakeAdbServer())
        assertFailsWith<AdbUnavailableException> { AdbClient.connect("192.168.1.50", 5555, KeychainSigner("tv6")) }
        assertTrue(srv.events.isEmpty() || srv.events.none { it == "clave-publica" })
    }

    // ---------- Reglas de seguridad ----------

    @Test fun comandosNoPermitidosSeRechazan() {
        assertFailsWith<IllegalArgumentException> { AdbCommands.forceStop("com.x;reboot") }
        assertFailsWith<IllegalArgumentException> { AdbCommands.uninstallUserApp("com.x && rm -rf /") }
        assertFailsWith<IllegalArgumentException> { AdbCommands.launch("\$(reboot)", true) }
        assertFailsWith<IllegalArgumentException> { AdbCommands.disableUser("../../x") }
        assertFailsWith<IllegalArgumentException> { AdbCommands.inputText("ñandú") }
        assertFailsWith<IllegalArgumentException> { AdbCommands.inputText("50%") }
        assertNotNull(TextInput.problem("a".repeat(TextInput.max + 1)))
        // El texto del teclado va entre comillas: ni ; ni $() ni ` encadenan nada.
        val t = AdbCommands.inputText("hola; reboot \$(id) `x` 'q'")
        assertEquals(listOf("input", "text", "hola;%sreboot%s\$(id)%s`x`%s'q'"), t.argv)
        assertEquals("input text 'hola;%sreboot%s\$(id)%s`x`%s'\\''q'\\'''", t.text)
        assertEquals("'a b'", ShellQuote.quote("a b"))
        assertEquals("com.android.egg", ShellQuote.quote("com.android.egg"))
        assertEquals("input keyevent 19", AdbCommands.keyEvent(TvKey.Up).text)
        // La consola solo tiene órdenes de lectura.
        val lectura = setOf("getprop", "uptime", "df", "free", "dumpsys", "pm")
        DiagCommand.entries.forEach { d ->
            assertTrue(d.argv.first() in lectura, d.name)
            assertFalse(d.argv.any { it in setOf("uninstall", "disable-user", "enable", "reboot", "rm", "install") }, d.name)
        }
        // Solo se desinstalan apps de usuario.
        assertTrue(UserAppGuard.canUninstall("org.videolan.vlc", setOf("org.videolan.vlc")))
        assertFalse(UserAppGuard.canUninstall("com.android.systemui", setOf("org.videolan.vlc")))
        // Solo IP privadas.
        assertTrue(LanAddress.parse("192.168.1.50") is LanAddress.Result.Ok)
        assertEquals(5555, (LanAddress.parse("10.0.0.7") as LanAddress.Result.Ok).endpoint.port)
        listOf("8.8.8.8:5555", "127.0.0.1", "tv.local", "192.168.1.255", "192.168.01.5", "192.168.1.5:0", "").forEach {
            assertTrue(LanAddress.parse(it) is LanAddress.Result.Error, it)
        }
        assertEquals("192.168.x.x", LanAddress.mask("192.168.1.50"))
        assertFalse(PackageName.isValid("com"))
    }

    // ---------- Analizadores ----------

    @Test fun analizadoresDeSalidas() {
        val pm = "package:/data/app/~~a==/org.videolan.vlc-1/base.apk=org.videolan.vlc\npackage:com.netflix.ninja versionCode:123\nWARNING: linker\npackage:com.x;rm\npackage:android\n"
        assertEquals(listOf("org.videolan.vlc", "com.netflix.ninja", "android"), AdbParsers.packages(pm).map { it.name })
        assertEquals(123L, AdbParsers.packages(pm)[1].versionCode)
        assertTrue(AdbParsers.containsPackage("package:com.android.egg2\npackage:com.android.egg\n", "com.android.egg"))
        assertFalse(AdbParsers.containsPackage("package:com.android.egg2\n", "com.android.egg"))
        val props = AdbParsers.getprop("[ro.product.model]: [SK1]\r\n[ro.build.version.release]: [11]\nbasura\n")
        assertEquals("SK1", props["ro.product.model"]); assertEquals("11", props["ro.build.version.release"])
        val d = AdbParsers.packageDetails("    versionCode=4011 minSdk=21\n    versionName=3.5.4\n    User 0: installed=true enabled=0\n")
        assertEquals("3.5.4", d.versionName); assertEquals(4011L, d.versionCode); assertEquals(0, d.enabledState)
        assertEquals("shell_v2,cmd", AdbParsers.banner("device::ro.product.model=SK1;features=shell_v2,cmd")["features"])
        assertTrue(AdbParsers.banner("basura").isEmpty())
        assertTrue(ShellResult(0, "Success").ok)
        assertFalse(ShellResult(0, "Error: Unknown package: x").ok)
        assertFalse(ShellResult(1, "").ok)
    }

    // ---------- Optimización reversible ----------

    private class FakeExec(val enabled: MutableMap<String, Boolean>, val rejects: Set<String> = emptySet()) : AdbExecutor {
        val log = mutableListOf<String>()
        override suspend fun shell(command: ShellCommand): ShellResult {
            log += command.text
            val a = command.argv
            val pkg = a.last()
            return when {
                a.take(2) == listOf("pm", "disable-user") -> change(pkg, false)
                a.take(2) == listOf("pm", "enable") -> change(pkg, true)
                a.take(4) == listOf("pm", "list", "packages", "-d") -> ShellResult(0, enabled.filter { !it.value && pkg in it.key }.keys.joinToString("\n") { "package:$it" })
                a.take(4) == listOf("pm", "list", "packages", "-e") -> ShellResult(0, enabled.filter { it.value && pkg in it.key }.keys.joinToString("\n") { "package:$it" })
                else -> ShellResult(127, "")
            }
        }
        private fun change(pkg: String, to: Boolean): ShellResult {
            if (pkg in rejects) return ShellResult(255, "java.lang.SecurityException")
            enabled[pkg] = to
            return ShellResult(0, "Package $pkg new state")
        }
    }

    @Test fun planDeOptimizacionYRestauracion() = runBlocking {
        val cat = DebloatCatalog.builtIn
        assertTrue(cat.version >= 1)
        assertEquals(DebloatClass.Candidate, cat.entries["com.android.egg"]?.klass)
        val classifier = DebloatClassifier(cat)
        // El catálogo nunca convierte en candidato algo protegido.
        assertEquals(DebloatClass.Protected, classifier.classify("com.google.android.tvlauncher").klass)
        assertEquals(DebloatClass.Protected, classifier.classify("com.droidlogic.otaupgrade").klass)
        assertEquals(DebloatClass.Unknown, classifier.classify("com.vendor.raro").klass)
        val state = mutableMapOf("com.android.egg" to true, "com.android.traceur" to false, "com.vendor.raro" to true, "com.android.systemui" to true, "com.android.printspooler" to true)
        val plan = DebloatPlanner.plan(listOf("com.android.egg", "com.android.traceur", "com.vendor.raro", "com.android.systemui", "com.android.retaildemo", "com.android.printspooler"), classifier, state)
        assertEquals(listOf("com.android.egg", "com.android.printspooler"), plan.steps.map { it.pkg })
        assertTrue(plan.steps.all { it.initiallyEnabled })
        assertEquals("pm disable-user --user 0 com.android.egg", plan.steps[0].command.text)
        assertEquals("pm enable com.android.egg", plan.steps[0].revert.text)
        val why = plan.rejected.toMap()
        assertTrue(why["com.android.traceur"]!!.startsWith("Ya está desactivado"))
        assertTrue(why["com.vendor.raro"]!!.startsWith("Desconocido"))
        assertTrue(why["com.android.systemui"]!!.startsWith("Protegido"))
        assertTrue(why["com.android.retaildemo"]!!.startsWith("No está instalado"))

        var t = 0L
        val exec = FakeExec(state)
        val report = DebloatRunner(exec, "tv", { ++t }).apply(plan)
        assertNull(report.error); assertEquals(2, report.done)
        assertEquals(false, state["com.android.egg"]); assertEquals(false, state["com.android.printspooler"])
        val history = report.entries.toMutableList<TvHistory>()
        assertEquals(listOf("com.android.printspooler", "com.android.egg"), DebloatPlanner.pendingRestore(history))
        val back = DebloatRunner(exec, "tv", { ++t }).restore(listOf("com.android.egg"))
        history += back.entries
        assertEquals(true, state["com.android.egg"])
        assertEquals(listOf("com.android.printspooler"), DebloatPlanner.pendingRestore(history))
        // Se para en el primer error: el siguiente paso no se ejecuta.
        val stateB = mutableMapOf("com.android.egg" to true, "com.android.printspooler" to true)
        val planB = DebloatPlanner.plan(listOf("com.android.egg", "com.android.printspooler"), classifier, stateB)
        val r2 = DebloatRunner(FakeExec(stateB, rejects = setOf("com.android.egg")), "tv", { ++t }).apply(planB)
        assertNotNull(r2.error); assertEquals(0, r2.done)
        assertEquals(true, stateB["com.android.printspooler"])
        // Un paquete protegido que llegue al ejecutor se rechaza sin enviar nada.
        val ex = FakeExec(mutableMapOf("com.android.systemui" to true))
        val r3 = DebloatRunner(ex, "tv", { ++t }).apply(com.allthis.ios.adb.DebloatPlan(plan.steps.map { it.copy(pkg = "com.android.systemui") }.take(1), emptyList()))
        assertEquals("Paquete rechazado por seguridad", r3.error)
        assertTrue(ex.log.isEmpty())
    }

    // ---------- Pantalla ----------

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private fun scrollTo(tag: String) = rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag(tag))

    /**
     * Espera a que acabe la operación y busca [tag] en la lista. Con desplazamiento: es una lista perezosa, y lo que queda fuera de la
     * vista no existe hasta llegar a él (lo que se ve al cambiar de pestaña depende de lo que tardó la operación anterior).
     */
    private fun waitTag(tag: String) {
        waitIdleAdb()
        fun there() = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        try { rule.waitUntil(15_000) { there() || runCatching { scrollTo(tag) }.isSuccess && there() } }
        catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            val s = com.allthis.ios.adb.DeviceToolsController.lastCreated?.state?.value
            throw AssertionError("No aparece «$tag»: pestaña ${s?.tab}, enlace ${s?.link}, ocupado ${s?.busy}, apps ${s?.apps?.size}, inventario ${s?.inventory?.size}, consola ${s?.console != null}", e)
        }
    }

    /**
     * Espera a que termine la operación ADB mirando el estado del controlador, que es la verdad.
     * En el ordenador, el entorno de pruebas de Compose a veces no redibuja un cambio de StateFlow hecho desde otro hilo
     * (comprobado: busy=null y sin trabajo activo mientras la pantalla seguía con «Aplicando el plan…»); en el iPhone el
     * hilo principal es real. Los pasos siguientes de la prueba siguen comprobando la pantalla pulsando en ella.
     */
    private fun waitIdleAdb() {
        val vm = com.allthis.ios.adb.DeviceToolsController.lastCreated
        try {
            rule.waitUntil(15_000) { vm != null && vm.state.value.busy == null && vm.job?.isActive != true }
        } catch (e: Throwable) {
            throw AssertionError("La operación ADB no termina: «${vm?.state?.value?.busy}», trabajo activo=${vm?.job?.isActive}, enlace=${vm?.state?.value?.link}; órdenes: ${server?.commands?.size}, respuestas completas: ${server?.served?.get()}, últimas: ${server?.commands?.takeLast(4)}", e)
        }
        rule.waitForIdle()
    }

    @Test fun flujoDePantalla() {
        val srv = arrancar(FakeAdbServer())
        val store = Store()
        rule.setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.DeviceTools) } }
        assertTrue("tools.device" in IosAvailability.ready && "tools.device" !in IosAvailability.impossible)
        rule.onNodeWithTag("tv-ayuda").performClick()
        rule.onNodeWithTag("devtools-ayuda").assertExists()

        // Una IP pública se rechaza; la privada se guarda.
        scrollTo("devtools-ip")
        rule.onNodeWithTag("devtools-alias").performTextInput("Ugoos salón")
        rule.onNodeWithTag("devtools-ip").performTextInput("8.8.8.8")
        rule.onNodeWithTag("devtools-guardar").performClick()
        assertTrue(textOf("devtools-error-ip").startsWith("Solo se admiten IP privadas"))
        assertTrue(store.data.value.tvDevices.isEmpty())
        rule.onNodeWithTag("devtools-ip").performTextReplacement("192.168.1.50")
        rule.onNodeWithTag("devtools-guardar").performClick()
        val dev = store.data.value.tvDevices.single()
        assertEquals("192.168.1.50", dev.host); assertEquals(5555, dev.port); assertEquals("Ugoos salón", dev.alias)

        // Conectar: el TV pide permiso (servidor simulado que lo concede) y se leen modelo y versión.
        scrollTo("conectar-Ugoos salón")
        rule.onNodeWithTag("conectar-Ugoos salón").performClick()
        waitIdleAdb(); rule.waitUntil(15_000) { rule.onAllNodesWithTag("tv-equipo").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Conectado", textOf("tv-conexion"))
        rule.onNodeWithTag("tv-equipo").performClick()
        rule.onNodeWithText("Conectado").assertExists()
        assertEquals("Ugoos SK1 · Android 11 (API 30)", textOf("devtools-modelo"))
        rule.onNodeWithTag("devtools-mas").performClick()
        assertTrue(textOf("devtools-huella").contains(":"))
        val saved = store.data.value.tvDevices.first()
        assertTrue(saved.authorized); assertEquals("SK1", saved.model); assertEquals("11", saved.androidVersion)

        // Mando y teclado.
        rule.onNodeWithTag("tv-volver").performClick()
        rule.onNodeWithTag("tv-tecla-Up").performClick()
        rule.onNodeWithTag("tv-tecla-Ok").performClick()
        rule.waitUntil(10_000) { "input keyevent 23" in srv.commands }
        assertTrue("input keyevent 19" in srv.commands)
        rule.onNodeWithTag("tv-teclado").performScrollTo().performClick()
        scrollTo("devtools-texto")
        rule.onNodeWithTag("devtools-texto").performTextInput("hola mundo")
        scrollTo("devtools-enviar-texto")
        rule.onNodeWithTag("devtools-enviar-texto").performClick()
        rule.waitUntil(10_000) { "input text hola%smundo" in srv.commands }

        // Apps: lista, versión y desinstalar con confirmación.
        abre("tv-Uninstall")
        waitTag("app-org.videolan.vlc")
        scrollTo("version-org.videolan.vlc")
        rule.onNodeWithTag("version-org.videolan.vlc").performClick()
        rule.waitUntil(10_000) { "dumpsys package org.videolan.vlc" in srv.commands }
        waitIdleAdb()
        scrollTo("desinstalar-org.videolan.vlc")
        rule.onNodeWithTag("desinstalar-org.videolan.vlc").performClick()
        assertTrue(textOf("devtools-confirmacion").contains("No se puede deshacer"))
        rule.onNodeWithTag("cancelar").performClick()
        assertTrue("pm uninstall org.videolan.vlc" !in srv.commands)
        rule.onNodeWithTag("desinstalar-org.videolan.vlc").performClick()
        rule.onNodeWithTag("confirmar").performClick()
        rule.waitUntil(10_000) { "org.videolan.vlc" !in srv.userApps }
        waitIdleAdb()

        // Consola: solo órdenes de la lista.
        abre("tv-Console")
        scrollTo("diag-Uptime")
        rule.onNodeWithTag("diag-Uptime").performClick()
        waitTag("devtools-salida")
        assertTrue(textOf("devtools-salida").contains("load average"))

        // Optimizar: solo candidatos seleccionables, plan, confirmación y restaurar.
        abre("tv-Optimize")
        waitTag("sel-com.android.egg")
        assertTrue(rule.onAllNodesWithTag("sel-com.vendor.raro").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag("sel-com.android.systemui").fetchSemanticsNodes().isEmpty())
        scrollTo("sel-com.android.egg")
        rule.onNodeWithTag("sel-com.android.egg").performClick()
        scrollTo("devtools-crear-plan")
        rule.onNodeWithTag("devtools-crear-plan").performClick()
        // Cada cambio se acepta por separado: sin aceptar, no hay nada que aplicar.
        scrollTo("devtools-aplicar")
        rule.onNodeWithTag("devtools-aplicar").performClick()
        assertTrue(rule.onAllNodesWithTag("devtools-confirmacion").fetchSemanticsNodes().isEmpty())
        scrollTo("aceptar-com.android.egg")
        rule.onNode(isToggleable() and (hasTestTag("aceptar-com.android.egg") or hasAnyAncestor(hasTestTag("aceptar-com.android.egg")))).performClick()
        scrollTo("devtools-aplicar")
        rule.onNodeWithTag("devtools-aplicar").performClick()
        assertTrue(textOf("devtools-confirmacion").contains("com.android.egg"))
        rule.onNodeWithTag("confirmar").performClick()
        rule.waitUntil(10_000) { srv.system["com.android.egg"] == false && store.data.value.tvHistory.isNotEmpty() }
        waitIdleAdb()
        assertEquals(TvHistory(saved.id, store.data.value.tvHistory[0].time, "com.android.egg", disable = true, ok = true), store.data.value.tvHistory[0])
        scrollTo("restaurar-com.android.egg")
        rule.onNodeWithTag("restaurar-com.android.egg").performClick()
        rule.onNodeWithTag("confirmar").performClick()
        rule.waitUntil(10_000) { srv.system["com.android.egg"] == true }
        waitIdleAdb()

        // Captura y compartir.
        srv.png = pngDePrueba()
        abre("tv-Capture")
        scrollTo("devtools-capturar")
        rule.onNodeWithTag("devtools-capturar").performClick()
        waitTag("devtools-compartir")
        rule.onNodeWithTag("devtools-imagen").assertExists()
        scrollTo("devtools-compartir")
        rule.onNodeWithTag("devtools-compartir").performClick()
        assertContentEquals(srv.png, FileIo.sharedBytes!!.second)

        // Archivos: enviar y APK con confirmación.
        val f = File.createTempFile("nota", ".txt").apply { writeText("hola TV") }
        val apk = File(f.parentFile, "app-prueba.apk").apply { writeBytes(byteArrayOf(0x50, 0x4B, 3, 4) + Random(3).nextBytes(9000)) }
        abre("tv-Files")
        FileIo.picked = listOf(f.path)
        scrollTo("devtools-enviar-archivo")
        rule.onNodeWithTag("devtools-enviar-archivo").performClick()
        rule.waitUntil(10_000) { srv.files.keys.any { it.startsWith("/sdcard/Download/nota") } }
        waitIdleAdb()
        FileIo.picked = listOf(apk.path)
        scrollTo("devtools-instalar")
        rule.onNodeWithTag("devtools-instalar").performClick()
        assertTrue(textOf("devtools-confirmacion").contains("SHA-256"))
        rule.onNodeWithTag("confirmar").performClick()
        rule.waitUntil(10_000) { "com.ejemplo.instalada" in srv.userApps }
        waitIdleAdb()
        assertTrue("rm -f /data/local/tmp/allthis-instalar.apk" in srv.commands)

        // Reiniciar pide confirmación.
        abre("tv-Reboot")
        assertTrue(textOf("devtools-confirmacion").contains("Reiniciar", true))
        rule.onNodeWithTag("cancelar").performClick()
        assertTrue("reboot" !in srv.commands)

        // Nunca se ejecutó nada fuera de la lista blanca.
        val permitidos = listOf("cmd package resolve-activity --brief", "cmd package query-", "pm list features", "am get-current-user", "settings get ", "ls /storage", "getprop", "input ", "pm list packages", "dumpsys package", "pm uninstall", "uptime", "pm disable-user", "pm enable", "pm install -r /data/local/tmp/allthis-instalar.apk", "rm -f /data/local/tmp/allthis-instalar.apk", "exec:screencap -p")
        srv.commands.forEach { c -> assertTrue(permitidos.any { c.startsWith(it) }, c) }
        assertEquals(0, srv.badChecksums)
    }

    /** Vuelve a la sección si hay algo abierto y abre una herramienta desde su sección, como haría la persona. */
    private fun abre(tag: String) {
        if (rule.onAllNodesWithTag("tv-volver").fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithTag("tv-volver").performClick()
        rule.onNodeWithTag("tv-seccion-Tools").performClick()
        rule.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun pngDePrueba(): ByteArray {
        val img = java.awt.image.BufferedImage(32, 18, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 32) for (y in 0 until 18) img.setRGB(x, y, 0x5A8F6B)
        return java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(img, "png", it) }.toByteArray()
    }
}
