package com.allthis.ios

import com.allthis.ios.data.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Carreras de la bóveda en la app (16-dic), no en las pruebas: se cierra (o cambian los datos) mientras otro hilo prepara una copia o la
 * recupera. Con el código anterior, 8 de 60 copias salían incompletas sin decirlo y se perdían cambios hechos a la vez.
 */
class BovedaCierreTest {
    private val pw = "contraseña larga"
    @Before fun limpio() { Biometrics.available = "Face ID"; Biometrics.succeed = true; LocalFiles.failWrites = false; nueva() }
    @After fun fin() { Vault.lock(); VaultKeys.key = null; Device.written.clear(); Device.deleted.clear(); LocalFiles.failWrites = false }

    /** Lo que hay en el disco de mentira, sin lo ya borrado. */
    private fun sueltos() = Device.written.keys - Device.deleted.toSet()

    private fun nueva(): Store {
        Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false; Device.written.clear(); Device.deleted.clear()
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-boveda-cierre").toFile().path)
        return Store().also { s -> Vault.unlock(s) { assertNull(it) } }
    }
    private fun llena(notas: Int): Store = nueva().also { s ->
        repeat(notas) { Vault.saveNote(s, null, "n$it", "texto $it") }; Vault.addFile(s, byteArrayOf(1, 2, 3), "foto.jpg")
    }

    @Test fun siSeCierraMientrasSeCopiaNuncaSaleIncompleta() {
        var cortadas = 0
        repeat(80) { n ->
            val s = llena(39); val ses = Vault.session()
            var r: Result<Vault.VaultCopy>? = null
            val t = thread { r = runCatching { Vault.exportCopy(s, pw, 1000, ses) } }
            Thread.sleep((n % 10).toLong()); Vault.lock(); t.join()
            r!!.onSuccess { val v = Vault.verifyBytes(it.bytes, pw); assertEquals(40, v.items); assertTrue(v.ok) }
                .onFailure { assertTrue(it is Vault.Closed, "$it"); cortadas++ }
            assertTrue(ses.key.all { it == 0.toByte() }, "la clave del trabajo se borra al acabar")
        }
        println("Copias cortadas por el cierre: $cortadas de 80")
        val s = llena(1); val ses = Vault.session(); Vault.lock()
        assertFailsWith<Vault.Closed> { Vault.exportCopy(s, pw, 1000, ses) }
        // Cerrada del todo tampoco da una copia vacía por buena.
        assertFailsWith<IllegalStateException> { Vault.exportCopy(s, pw, 1000) }
    }

    @Test fun recuperarNoPierdeLoQueCambiaALaVez() {
        repeat(8) {
            val bytes = Vault.exportCopy(llena(39), pw, 1000).bytes
            val b = nueva(); val ses = Vault.session()
            var listo: Vault.ImportReady? = null
            val t = thread { listo = Vault.prepareImport(b, bytes, pw, ses) }
            repeat(150) { n -> b.addTask("t$n", null); Thread.sleep(1) }
            t.join()
            assertTrue(b.data.value.vault.isEmpty(), "el trabajo de fondo no toca los datos")
            assertTrue(Vault.commitImport(b, listo!!).startsWith("Recuperado: 40"))
            assertEquals(150, b.data.value.tasks.size); assertEquals(40, b.data.value.vault.size); assertEquals(40, b.data.value.vaultChangesSinceBackup)
            assertTrue(b.data.value.vault.all { Vault.meta(it) != null }); assertEquals(40, Store().data.value.vault.size)
            assertNotNull(Vault.fileBytes(b.data.value.vault.single { it.path != null }))
        }
    }

    @Test fun siSeCierraMientrasSeRecuperaNoCambiaNadaNiQuedanRestos() {
        repeat(40) { n ->
            val bytes = Vault.exportCopy(llena(20), pw, 1000).bytes
            val b = nueva(); val ses = Vault.session()
            var r: Result<Vault.ImportReady>? = null
            val t = thread { r = runCatching { Vault.prepareImport(b, bytes, pw, ses) } }
            Thread.sleep((n % 8).toLong()); Vault.lock(); t.join()
            r!!.onSuccess { assertEquals(Vault.CLOSED, Vault.commitImport(b, it)) }.onFailure { assertTrue(it is Vault.Closed, "$it") }
            assertTrue(b.data.value.vault.isEmpty()); assertTrue(sueltos().none { it.startsWith(Vault.DIR) }, "${sueltos()}")
            // Se abre otra vez y sale entera.
            Vault.unlock(b) { assertNull(it) }
            assertTrue(Vault.importBytes(b, bytes, pw).startsWith("Recuperado: 21"))
        }
    }

    @Test fun siNoSePuedeGuardarLoRecuperadoNoQuedaAMedias() {
        val bytes = Vault.exportCopy(llena(2), pw, 1000).bytes
        val b = nueva(); LocalFiles.failWrites = true
        assertEquals(Vault.NOT_SAVED, Vault.importBytes(b, bytes, pw)); assertTrue(b.data.value.vault.isEmpty())
        LocalFiles.failWrites = false
        assertTrue(Vault.importBytes(b, bytes, pw).startsWith("Recuperado: 3"))
    }

    @Test fun loIlegibleSeSustituyeSoloAlAnotarlo() {
        val a = llena(1); val bytes = Vault.exportCopy(a, pw, 1000).bytes
        val viejo = a.data.value.vault.single { it.path != null }; val cifrado = FileIo.readBytes(viejo.path!!)!!
        // Se pierde la clave y se empieza con otra.
        Vault.lock(); VaultKeys.key = null; Vault.startOver(a); Vault.unlock(a) { assertNull(it) }
        assertNull(Vault.meta(viejo))
        val ses = Vault.session(); val listo = Vault.prepareImport(a, bytes, pw, ses)
        assertTrue(FileIo.readBytes(viejo.path!!)!!.contentEquals(cifrado), "hasta anotarlo, lo de antes sigue igual")
        assertTrue(Vault.commitImport(a, listo).startsWith("Recuperado: 2"))
        assertEquals(2, a.data.value.vault.size)
        assertTrue(Vault.fileBytes(a.data.value.vault.single { it.path != null })!!.contentEquals(byteArrayOf(1, 2, 3)))
    }

    @Test fun cifrarUnArchivoConLaBovedaCerradaNoLoDejaSuelto() {
        nueva(); val ses = Vault.session(); Vault.lock()
        assertFailsWith<Vault.Closed> { Vault.prepareFile(byteArrayOf(1), "a.jpg", s = ses) }
        assertTrue(sueltos().none { it.startsWith(Vault.DIR) }); assertFalse(ses.open)
        // La comprobación mira donde toca: con la bóveda abierta, el archivo sí aparece ahí.
        nueva(); assertNotNull(Vault.prepareFile(byteArrayOf(1), "a.jpg", s = Vault.session())); assertTrue(sueltos().any { it.startsWith(Vault.DIR) })
    }
}
