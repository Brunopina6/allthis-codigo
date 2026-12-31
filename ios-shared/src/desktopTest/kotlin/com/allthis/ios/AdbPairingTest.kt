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
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.adb.AdbCert
import com.allthis.ios.adb.AdbClient
import com.allthis.ios.adb.AdbCommands
import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.AdbPairing
import com.allthis.ios.adb.AdbTls
import com.allthis.ios.adb.AdbTlsIdentity
import com.allthis.ios.adb.AdbTlsUpgrade
import com.allthis.ios.adb.AdbUnavailableException
import com.allthis.ios.adb.Ed25519
import com.allthis.ios.adb.Hkdf
import com.allthis.ios.adb.KeychainSigner
import com.allthis.ios.adb.LoopbackRelayPolicy
import com.allthis.ios.adb.PairingAuth
import com.allthis.ios.adb.PairingPacket
import com.allthis.ios.adb.PeerInfo
import com.allthis.ios.adb.RsaPublic
import com.allthis.ios.adb.Spake2
import com.allthis.ios.adb.Sha512
import com.allthis.ios.data.Store
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun hex(s: String) = Spake2.hex(s)
private fun ByteArray.hex() = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

/** TLS 1.3 de Java para el lado del TV en las pruebas: clave RSA propia, certificado de [AdbCert] y sin comprobar al cliente. */
internal object TlsTestKit {
    fun rsa(): KeyPair = KeyPairGenerator.getInstance("RSA").run { initialize(2048); genKeyPair() }

    fun rsaPublic(kp: KeyPair) = (kp.public as RSAPublicKey).let { RsaPublic(it.modulus.toByteArray(), it.publicExponent.toInt()) }

    fun sha256Signer(kp: KeyPair): (ByteArray) -> ByteArray = { data -> Signature.getInstance("SHA256withRSA").run { initSign(kp.private); update(data); sign() } }

    fun serverContext(): SSLContext {
        val kp = rsa()
        val der = AdbCert.selfSigned(rsaPublic(kp), System.currentTimeMillis() / 1000, sha256Signer(kp))!!
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        val pass = "tv".toCharArray()
        val ks = KeyStore.getInstance("PKCS12").apply { load(null, null); setKeyEntry("tv", kp.private, pass, arrayOf(cert)) }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, pass) }
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLSv1.3").apply { init(kmf.keyManagers, arrayOf<TrustManager>(trustAll), null) }
    }
}

/**
 * Servidor de vinculación simulado (el papel de adbd en «Vincular con código»): TLS 1.3 de Java, SPAKE2 en el rol
 * de servidor (Bob) y PeerInfo cifrado. Java no exporta material de claves: las dos partes usan el mismo valor fijo.
 */
class FakePairingServer(private val code: String, private val exported: ByteArray, val guid: String = "adb-SK1TV-7f3a2c") : AutoCloseable {
    private val server = TlsTestKit.serverContext().serverSocketFactory.createServerSocket(0, 5, InetAddress.getLoopbackAddress()) as SSLServerSocket
    val port: Int get() = server.localPort
    val keyLines = CopyOnWriteArrayList<String>()
    val events = CopyOnWriteArrayList<String>()
    @Volatile var clientCertModulus: BigInteger? = null
    var onPaired: (String) -> Unit = {}

    init {
        server.needClientAuth = true
        server.enabledProtocols = arrayOf("TLSv1.3")
        thread(isDaemon = true, name = "vinculacion-simulada") {
            while (true) {
                val s = runCatching { server.accept() as SSLSocket }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { handle(s) }.onFailure { events += "corte" }; runCatching { s.close() } }
            }
        }
    }

    private fun handle(s: SSLSocket) {
        s.startHandshake()
        clientCertModulus = (s.session.peerCertificates.first().publicKey as RSAPublicKey).modulus
        val inp = DataInputStream(s.inputStream)
        val out = s.outputStream
        fun read(): Pair<Int, ByteArray> {
            val h = ByteArray(6).also { inp.readFully(it) }
            val (type, len) = PairingPacket.decodeHeader(h)
            return type to ByteArray(len).also { inp.readFully(it) }
        }
        val auth = PairingAuth(client = false, password = code.toByteArray() + exported)
        val (t1, theirs) = read()
        check(t1 == PairingPacket.typeSpake2)
        out.write(PairingPacket.encode(PairingPacket.typeSpake2, auth.message)); out.flush()
        check(auth.initCipher(theirs))
        val (t2, ct) = read()
        check(t2 == PairingPacket.typePeerInfo)
        val plain = auth.decrypt(ct)
        if (plain == null) { events += "codigo-incorrecto"; return } // adbd corta sin responder
        val (type, line) = PeerInfo.decode(plain)!!
        check(type == PeerInfo.typeRsaPublicKey)
        keyLines += line
        events += "emparejado"
        onPaired(line)
        out.write(PairingPacket.encode(PairingPacket.typePeerInfo, auth.encrypt(PeerInfo.encode(PeerInfo.typeDeviceGuid, guid.toByteArray())))); out.flush()
        runCatching { inp.read() }
    }

    override fun close() { runCatching { server.close() } }
}

/** Emparejamiento con código y TLS de la Depuración inalámbrica (Android 11+): vectores, protocolo y pantalla. */
class AdbPairingTest {
    @get:Rule val rule = createComposeRule()
    private val closeables = ArrayList<AutoCloseable>()

    /** Material «exportado» fijo para las dos puntas (Java 17 no tiene exportador TLS). */
    private val exported = ByteArray(64) { (it * 3 + 1).toByte() }
    private val labels = CopyOnWriteArrayList<String>()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-pairing").toFile().path)
        AdbKeyStore.keys.clear()
        AdbKeyStore.refuse = false
        AdbTls.exporterForTests = { label, len -> labels += label.hex(); exported.copyOf(len) }
    }

    @After fun cerrar() {
        closeables.forEach { runCatching { it.close() } }
        AdbNet.redirect = null
        AdbTls.exporterForTests = null
    }

    // ---------- Curva y SPAKE2 ----------

    @Test fun ed25519ConVectoresPublicados() {
        // Punto base (RFC 8032) y orden: l·B es el neutro.
        assertEquals("5866666666666666666666666666666666666666666666666666666666666666", Ed25519.encode(Ed25519.base).hex())
        assertEquals("01" + "00".repeat(31), Ed25519.encode(Ed25519.scalarMult(Ed25519.base, Ed25519.order)).hex())
        // RFC 8032 §7.1, prueba 1: clave pública a partir de la secreta.
        val h = Sha512.digest(hex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60"))
        val a = h.copyOf(32).also { it[0] = (it[0].toInt() and 248).toByte(); it[31] = ((it[31].toInt() and 127) or 64).toByte() }
        assertEquals("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a", Ed25519.encode(Ed25519.scalarMult(Ed25519.base, a)).hex())
        // Tabla precalculada de BoringSSL (spake25519.cc): N en afines y N·2^64.
        val (nx, ny) = Ed25519.affine(Spake2.pointN)
        assertEquals("201bc5b343177110441e73b3ae3fbf9ff544c8138fd101c28a1a6dea4d005d6e", nx.hex())
        assertEquals("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778", ny.hex())
        val (mx, _) = Ed25519.affine(Spake2.pointM)
        assertEquals("c8a663c597f1ee40ab6242ee256f326c752ca7d3bd323b1e119cbd04a9786f45", mx.hex())
        val k64 = ByteArray(32).also { it[8] = 1 }
        val (x64, y64) = Ed25519.affine(Ed25519.scalarMult(Spake2.pointN, k64))
        assertEquals("93f157976ef06e45374af40b1851f54f673cdcec84edd0ebcafbdbff7feba823", x64.hex())
        assertEquals("688713646a10f745e00f3221597c0e50ad56d712697b58f8b93ba5bb4d1b871c", y64.hex())
        // Codificar y decodificar es reversible; reducir módulo l deja l en 0.
        val p = Ed25519.scalarMult(Ed25519.base, ByteArray(32) { (it + 5).toByte() }.also { it[31] = 0x0f })
        assertContentEquals(Ed25519.encode(p), Ed25519.encode(Ed25519.decode(Ed25519.encode(p))!!))
        assertContentEquals(ByteArray(32), Ed25519.reduce(Ed25519.order + ByteArray(32)))
    }

    private val ra = ByteArray(64) { it.toByte() }
    private val rb = ByteArray(64) { ((it * 7 + 3) and 255).toByte() }
    private val pw = "123456".toByteArray() + ByteArray(64) { 0xAA.toByte() }

    /** Vectores calculados con una implementación independiente (BigInt, afines) validada con la tabla de BoringSSL y RFC 8032. */
    @Test fun spake2ComoBoringSsl() {
        val alice = Spake2(true, PairingAuth.clientName, PairingAuth.serverName, pw) { ra }
        val bob = Spake2(false, PairingAuth.serverName, PairingAuth.clientName, pw) { rb }
        assertEquals("6afd82e207475a7c740eaf5e5f260cddb36114713fa060965ca02ccf5035e9a9", alice.message.hex())
        assertEquals("bf23919fd2f9816ceaf6ba41f8d03723c8579bbc3ae221813705a1acd250d4ca", bob.message.hex())
        val key = "c3452df9cc792c893a16465d324cf4a007a5de325717889579cffc0daadb37d695e3072582f328d77ed03a0badd314554b61c4088eb5b084d07cb5498f64c6ac"
        assertEquals(key, alice.process(bob.message)!!.hex())
        assertEquals(key, bob.process(alice.message)!!.hex())
        // Nombres con su NUL (sizeof en adb).
        assertEquals(16, PairingAuth.clientName.size)
        assertEquals(0, PairingAuth.clientName.last().toInt())
    }

    @Test fun spake2AleatorioCodigoYNombres() {
        repeat(5) {
            val a = Spake2(true, PairingAuth.clientName, PairingAuth.serverName, pw)
            val b = Spake2(false, PairingAuth.serverName, PairingAuth.clientName, pw)
            assertContentEquals(a.process(b.message), b.process(a.message))
        }
        val a = Spake2(true, PairingAuth.clientName, PairingAuth.serverName, pw)
        val b = Spake2(false, PairingAuth.serverName, PairingAuth.clientName, "654321".toByteArray() + ByteArray(64))
        assertFalse(a.process(b.message).contentEquals(b.process(a.message)), "Con otro código no puede salir la misma clave")
        val c = Spake2(true, PairingAuth.clientName, "otro".toByteArray(), pw)
        val d = Spake2(false, PairingAuth.serverName, PairingAuth.clientName, pw)
        assertFalse(c.process(d.message).contentEquals(d.process(c.message)), "Con otros nombres no puede salir la misma clave")
        // Mensajes estropeados: o no son un punto o no dan la misma clave.
        val e = Spake2(true, PairingAuth.clientName, PairingAuth.serverName, pw)
        val f = Spake2(false, PairingAuth.serverName, PairingAuth.clientName, pw)
        for (bit in listOf(0, 9, 100, 200, 254)) {
            val bad = e.message.copyOf().also { it[bit / 8] = (it[bit / 8].toInt() xor (1 shl (bit % 8))).toByte() }
            val kf = f.process(bad)
            assertTrue(kf == null || !kf.contentEquals(e.process(f.message)))
        }
        assertNull(f.process(ByteArray(31)))
    }

    @Test fun hkdfYCifradoDelEmparejamiento() {
        // RFC 5869, caso 1.
        val okm = Hkdf.sha256(ByteArray(22) { 0x0b }, hex("000102030405060708090a0b0c"), hex("f0f1f2f3f4f5f6f7f8f9"), 42)
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865", okm.hex())
        // PairingAuth: clave HKDF y AES-128-GCM con contador como nonce (vectores de Node/OpenSSL con la misma clave).
        val c = PairingAuth(true, pw) { ra }
        val s = PairingAuth(false, pw) { rb }
        assertTrue(c.initCipher(s.message)); assertTrue(s.initCipher(c.message))
        val ct0 = c.encrypt("hola".toByteArray())
        val ct1 = c.encrypt("hola".toByteArray())
        assertEquals("7cfd3b3fcf30280f8b57d2d5c157c1347906d934", ct0.hex())
        assertEquals("9f9275ad1f9c011abee41fb6fd5745687814e388", ct1.hex())
        assertEquals("hola", s.decrypt(ct0)!!.decodeToString())
        assertEquals("hola", s.decrypt(ct1)!!.decodeToString())
        // Fuera de orden o manipulado: no se descifra.
        assertNull(s.decrypt(ct0))
        val t = PairingAuth(false, pw) { rb }.also { it.initCipher(c.message) }
        assertNull(t.decrypt(ct0.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }))
    }

    @Test fun paquetesYPeerInfo() {
        val p = PairingPacket.encode(PairingPacket.typeSpake2, ByteArray(32) { 7 })
        assertEquals("010000000020", p.copyOf(6).hex())
        assertEquals(PairingPacket.typeSpake2 to 32, PairingPacket.decodeHeader(p.copyOf(6)))
        assertFailsWith<AdbUnavailableException> { PairingPacket.decodeHeader(hex("020000000020")) }
        assertFailsWith<AdbUnavailableException> { PairingPacket.decodeHeader(hex("010000000000")) }
        assertFailsWith<AdbUnavailableException> { PairingPacket.decodeHeader(hex("010100008000")) }
        val info = PeerInfo.encode(PeerInfo.typeRsaPublicKey, "QUFB allthis@iphone".toByteArray())
        assertEquals(8192, info.size)
        assertEquals(PeerInfo.typeRsaPublicKey to "QUFB allthis@iphone", PeerInfo.decode(info))
        assertTrue(AdbPairing.validCode("012345"))
        assertFalse(AdbPairing.validCode("12345")); assertFalse(AdbPairing.validCode("12a456")); assertFalse(AdbPairing.validCode("1234567"))
        assertEquals("6164622d6c6162656c00", AdbPairing.exportLabel.hex()) // «adb-label» con NUL, como sizeof en adb
    }

    @Test fun certificadoAutofirmadoValidoParaJava() {
        val pub = AdbKeyStore.publicKey("tv1", create = true)!!
        val der = AdbTlsIdentity.forDevice("tv1", 1_765_000_000L)!!.certDer
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        cert.verify(cert.publicKey) // firma SHA-256 con RSA y la clave del propio equipo
        assertEquals(3, cert.version)
        assertEquals(BigInteger.ONE, cert.serialNumber)
        assertEquals("SHA256withRSA", cert.sigAlgName)
        assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
        assertTrue(cert.subjectX500Principal.name.contains("CN=Adb") && cert.subjectX500Principal.name.contains("O=Android"))
        assertEquals(BigInteger(1, pub.modulus), (cert.publicKey as RSAPublicKey).modulus)
        assertTrue(cert.basicConstraints >= 0, "CA:TRUE como el certificado de adb")
        assertTrue(cert.keyUsage[0] && cert.keyUsage[5] && cert.keyUsage[6])
        assertTrue("2.5.29.19" in cert.criticalExtensionOIDs && "2.5.29.15" in cert.criticalExtensionOIDs)
        assertTrue(cert.notAfter.time - cert.notBefore.time > 3600L * 24 * 365 * 10 * 1000)
        // Más allá de 2049 se usa GeneralizedTime.
        assertEquals(0x18, AdbCert.time(2_600_000_000L)[0].toInt())
        assertEquals(0x17, AdbCert.time(1_765_000_000L)[0].toInt())
        AdbKeyStore.refuse = true
        assertNull(AdbTlsIdentity.forDevice("otro", 1_765_000_000L))
    }

    // ---------- Emparejamiento y conexión por TLS ----------

    private suspend fun pairWith(srv: FakePairingServer, code: String, id: String = "tv1"): AdbPairing.Result {
        AdbNet.redirect = { _, _ -> "127.0.0.1" to srv.port }
        val identity = AdbTlsIdentity.forDevice(id, System.currentTimeMillis() / 1000)!!
        val s = AdbTls.connect("192.168.1.50", 37001, identity, 5_000)
        try {
            return AdbPairing.pair(s, s.exportKeyingMaterial(AdbPairing.exportLabel, 64)!!, code, KeychainSigner(id).publicKeyLine())
        } finally { s.close() }
    }

    @Test fun emparejarConCodigo() = runBlocking {
        val srv = FakePairingServer("482916", exported).also { closeables += it }
        val r = pairWith(srv, "482916")
        assertEquals("adb-SK1TV-7f3a2c", r.deviceGuid)
        assertEquals(listOf("6164622d6c6162656c00"), labels.toList())
        val line = srv.keyLines.single()
        assertTrue(line.endsWith(" allthis@iphone"))
        // La clave enviada y la del certificado TLS son la misma (la que adbd guardará como autorizada).
        assertEquals(srv.clientCertModulus, FakeAdbServer().use { it.modulusOf(line) })
    }

    @Test fun codigoIncorrectoSeExplica() = runBlocking {
        val srv = FakePairingServer("482916", exported).also { closeables += it }
        val e = assertFailsWith<AdbUnavailableException> { pairWith(srv, "111111") }
        assertEquals(AdbPairing.wrongCode, e.message)
        assertTrue(srv.events.contains("codigo-incorrecto"))
        assertTrue(srv.keyLines.isEmpty())
    }

    @Test fun sinExportadorTlsNoSeEmpareja() = runBlocking {
        AdbTls.exporterForTests = null
        val srv = FakePairingServer("482916", exported).also { closeables += it }
        AdbNet.redirect = { _, _ -> "127.0.0.1" to srv.port }
        val s = AdbTls.connect("192.168.1.50", 37001, AdbTlsIdentity.forDevice("tv1", 1_765_000_000L)!!, 5_000)
        assertNull(s.exportKeyingMaterial(AdbPairing.exportLabel, 64))
        s.close()
    }

    private fun tlsUpgrade(id: String) = AdbTlsUpgrade { plain -> AdbTls.upgrade(plain, AdbTlsIdentity.forDevice(id, System.currentTimeMillis() / 1000)!!, 5_000) }

    @Test fun conexionTlsTrasEmparejar() = runBlocking {
        val adb = FakeAdbServer(tls = TlsTestKit.serverContext()).also { closeables += it }
        val pairing = FakePairingServer("482916", exported).also { closeables += it }
        pairing.onPaired = { line -> adb.authorized += adb.modulusOf(line) }
        pairWith(pairing, "482916")
        AdbNet.redirect = { _, _ -> "127.0.0.1" to adb.port }
        val c = AdbClient.connect("192.168.1.50", 41234, KeychainSigner("tv1"), tlsUpgrade = tlsUpgrade("tv1"))
        assertTrue(c.tls)
        assertEquals(listOf("stls", "tls-aceptado"), adb.events.toList())
        assertEquals("SK1", c.props["ro.product.model"])
        val r = c.shell(AdbCommands.getprop())
        assertEquals(0, r.exitCode)
        assertTrue(r.output.contains("Ugoos"))
        // Captura binaria por el canal cifrado.
        adb.png = ByteArray(300_000) { (it % 251).toByte() }
        assertContentEquals(adb.png, c.exec(AdbCommands.screencap()))
        c.close()
        assertEquals(0, adb.badChecksums)
    }

    @Test fun tlsSinEmparejarOSinSoporte() = runBlocking {
        val adb = FakeAdbServer(tls = TlsTestKit.serverContext()).also { closeables += it }
        AdbNet.redirect = { _, _ -> "127.0.0.1" to adb.port }
        // Clave no emparejada: el TV corta tras el apretón TLS.
        val e = assertFailsWith<AdbUnavailableException> { AdbClient.connect("192.168.1.50", 41234, KeychainSigner("tv9"), tlsUpgrade = tlsUpgrade("tv9")) }
        assertEquals(AdbClient.tlsRejected, e.message)
        assertTrue("tls-rechazado" in adb.events)
        // Sin capacidad TLS (cliente clásico): se explica qué hacer.
        val e2 = assertFailsWith<AdbUnavailableException> { AdbClient.connect("192.168.1.50", 41234, KeychainSigner("tv9")) }
        assertEquals(AdbClient.noTls, e2.message)
    }

    @Test fun relevoLocalSoloAceptaLaConexionPropia() {
        // Solo 127.0.0.1 y solo la primera.
        assertTrue(LoopbackRelayPolicy.acceptPeer("127.0.0.1", alreadyAccepted = false))
        assertFalse(LoopbackRelayPolicy.acceptPeer("127.0.0.1", alreadyAccepted = true))
        assertFalse(LoopbackRelayPolicy.acceptPeer("192.168.1.20", alreadyAccepted = false))
        assertFalse(LoopbackRelayPolicy.acceptPeer("127.0.0.2", alreadyAccepted = false))
        assertFalse(LoopbackRelayPolicy.acceptPeer(null, alreadyAccepted = false))
        // El puerto de origen aceptado tiene que ser el local del NWConnection propio.
        assertTrue(LoopbackRelayPolicy.sameConnection(52311, 52311))
        assertFalse(LoopbackRelayPolicy.sameConnection(52311, 52312))
        assertFalse(LoopbackRelayPolicy.sameConnection(null, 52311))
        assertFalse(LoopbackRelayPolicy.sameConnection(0, null))
        // Si iOS no da el puerto local, vale solo porque el saludo TLS ya se completó por esa conexión.
        assertTrue(LoopbackRelayPolicy.sameConnection(52311, null))
    }

    // ---------- Pantalla ----------

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private fun scrollTo(tag: String) = rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag(tag))

    @Test fun flujoDeEmparejamientoEnPantalla() {
        val adb = FakeAdbServer(tls = TlsTestKit.serverContext()).also { closeables += it }
        val pairing = FakePairingServer("305718", exported).also { closeables += it }
        pairing.onPaired = { line -> adb.authorized += adb.modulusOf(line) }
        AdbNet.redirect = { _, p -> "127.0.0.1" to (if (p == 37001) pairing.port else adb.port) }
        val store = Store()
        rule.setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.DeviceTools) } }
        rule.onNodeWithTag("tv-ayuda").performClick()
        rule.onNodeWithTag("devtools-ayuda-inalambrica").assertExists()

        scrollTo("devtools-ip")
        rule.onNodeWithTag("devtools-alias").performTextInput("Google TV")
        rule.onNodeWithTag("devtools-ip").performTextInput("192.168.1.60:41234")
        rule.onNodeWithTag("devtools-guardar").performClick()
        assertEquals(41234, store.data.value.tvDevices.single().port)

        scrollTo("emparejar-Google TV")
        rule.onNodeWithTag("emparejar-Google TV").performClick()
        // Datos no válidos: se explica sin conectar.
        rule.onNodeWithTag("emparejar-puerto").performTextInput("37001")
        rule.onNodeWithTag("emparejar-codigo").performTextInput("3057")
        rule.onNodeWithTag("emparejar-confirmar").performClick()
        assertTrue(textOf("emparejar-error").startsWith("El código son las 6 cifras"))
        rule.onNodeWithTag("emparejar-codigo").performTextInput("18")
        rule.onNodeWithTag("emparejar-confirmar").performClick()
        rule.waitUntil(15_000) { store.data.value.tvDevices.single().paired }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("emparejar-codigo").fetchSemanticsNodes().isEmpty() }
        assertEquals(listOf("emparejado"), pairing.events.toList())
        val vm = com.allthis.ios.adb.DeviceToolsController.lastCreated!!
        rule.waitUntil(15_000) { vm.state.value.message != null }
        assertTrue(vm.state.value.message!!.startsWith("Emparejado con Google TV"), vm.state.value.message)
        rule.onNodeWithTag("emparejado-Google TV").assertExists()

        scrollTo("conectar-Google TV")
        rule.onNodeWithTag("conectar-Google TV").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("tv-equipo").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("tv-equipo").performClick()
        rule.onNodeWithTag("devtools-modelo").assertExists()
        rule.onNodeWithText("Conectado").assertExists()
        assertTrue("tls-aceptado" in adb.events)
        assertNotNull(store.data.value.tvDevices.single().lastConnected)
    }
}
