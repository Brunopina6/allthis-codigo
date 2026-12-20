package com.allthis.ios

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.ApkSource
import com.allthis.ios.adb.AppIcon
import com.allthis.ios.adb.AppIcons
import com.allthis.ios.adb.DevTab
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.RemoteApk
import com.allthis.ios.adb.TvCommands
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvFolders
import com.allthis.ios.data.Store
import com.allthis.ios.data.ZipWriter
import com.allthis.ios.ui.LocalUiContext
import com.allthis.ios.ui.appsTab
import com.allthis.ios.ui.tvFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Carpetas enteras e iconos de las aplicaciones (20-dic), contra un TV simulado. Los APK de `resources/iconos` están hechos con aapt2,
 * la herramienta oficial de Android, y solo llevan rectángulos de un color.
 */
class TvCarpetasEIconosTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var srv: FakeAdbServer
    private lateinit var store: Store
    private lateinit var vm: DeviceToolsController

    @Before fun montar() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-carpetas").toFile().path)
        AdbKeyStore.keys.clear(); AdbKeyStore.refuse = false
        srv = FakeAdbServer()
        AdbNet.redirect = { _, _ -> "127.0.0.1" to srv.port }
        store = Store()
        val tv = TvDevice("tv1", "Salón", "192.168.1.50")
        store.update { it.copy(tvDevices = listOf(tv)) }
        vm = DeviceToolsController(store, scope) { 1_700_000_000_000 }
        vm.connect(tv); espera("conexión") { vm.state.value.connected && vm.state.value.info != null }; idle()
    }

    @After fun cerrar() { vm.close(); scope.cancel(); srv.close(); AdbNet.redirect = null }

    private fun espera(que: String, ok: () -> Boolean) {
        val fin = System.nanoTime() + 20_000_000_000
        while (!ok()) { check(System.nanoTime() < fin) { "No ocurre: $que. Mensaje: ${vm.state.value.message}. Últimas: ${srv.commands.takeLast(6)}" }; Thread.sleep(10) }
    }
    private fun idle() = espera("terminar") { vm.state.value.busy == null && vm.job?.isActive != true }
    private val mensaje get() = vm.state.value.message.orEmpty()

    // ---------- Carpetas ----------

    private val origen = "/sdcard/Download/Viaje"
    private val destino = "/sdcard/Movies/Viaje"
    private val contenido = mapOf("a.jpg" to ByteArray(9_000) { (it % 251).toByte() }, "Día 1/b's.txt" to ByteArray(40) { 2 }, "Día 1/Viaje/c.mp4" to ByteArray(70_000) { 3 })

    /** Deja elegida la carpeta «Viaje» (con otra vacía y otra que se llama igual dentro) y abierta Movies. */
    private fun viajeHaciaMovies() {
        srv.dirs += listOf("/sdcard/Movies", origen, "$origen/Día 1", "$origen/Día 1/Viaje", "$origen/Vacía")
        contenido.forEach { (k, v) -> srv.files["$origen/$k"] = v }
        abrir("/sdcard/Download")
        vm.extras.pick(vm.extras.state.value.files!!.single { it.name == "Viaje" }); assertNotNull(vm.extras.state.value.picked)
        abrir("/sdcard/Movies")
    }
    private fun abrir(d: String) { vm.extras.openDir(d); idle() }
    private fun llevar(mover: Boolean) { vm.extras.place(move = mover); idle() }
    private fun entera(raiz: String) {
        contenido.forEach { (k, v) -> assertContentEquals(v, srv.files["$raiz/$k"], "$raiz/$k") }
        for (d in listOf("", "/Día 1", "/Día 1/Viaje", "/Vacía")) assertTrue(raiz + d in srv.dirs, raiz + d)
    }
    private fun sinRestos() = assertEquals(emptyList(), (srv.files.keys + srv.dirs).filter { "allthis-parcial" in it })
    private fun nadaEnDestino() { assertEquals(emptyList(), (srv.files.keys + srv.dirs).filter { it.startsWith("/sdcard/Movies/") }); sinRestos() }

    @Test fun copiarUnaCarpetaConTodoLoDeDentro() {
        viajeHaciaMovies(); llevar(false)
        entera(origen); entera(destino); sinRestos()
        assertTrue("copiada y comprobada (3 archivos)" in mensaje, mensaje)
        assertNull(vm.extras.state.value.picked); assertNull(vm.state.value.transfer)
        assertTrue(srv.commands.none { Regex("^(rm|cp|mv|ls) (-[a-zA-Z]+ )*-[a-zA-Z]*[rR]").containsMatchIn(it) }, "nunca una orden recursiva")
    }

    @Test fun moverBorraElOriginalSoloAlFinal() {
        viajeHaciaMovies(); llevar(true)
        entera(destino); sinRestos()
        assertTrue((srv.files.keys + srv.dirs).none { it.startsWith(origen) }); assertTrue("movida y comprobada" in mensaje, mensaje)
        val puesta = srv.commands.indexOfFirst { it.startsWith("mv ") }
        assertTrue(srv.commands.indexOfFirst { it.startsWith("rm") && origen in it } > puesta)
        // Cada archivo se compara con el definitivo justo antes de borrarlo.
        for (k in contenido.keys) {
            val i = srv.commands.indexOf(TvCommands.removeFile("$origen/$k").text)
            assertEquals(TvCommands.compare("$origen/$k", "$destino/$k").text, srv.commands[i - 1])
        }
    }

    @Test fun noEscribeEncimaNiDentroDeSiMisma() {
        viajeHaciaMovies()
        srv.dirs += "/sdcard/Movies/VIAJE"; srv.files["/sdcard/Movies/VIAJE/mio.txt"] = ByteArray(1)
        llevar(true)
        assertTrue("ya hay algo" in mensaje, mensaje); entera(origen); assertTrue(srv.commands.none { it.startsWith("mkdir") })
        abrir("$origen/Día 1"); vm.extras.place(move = false)
        assertTrue("dentro de ella misma" in mensaje, mensaje); assertTrue(srv.commands.none { it.startsWith("mkdir") })
        // Las carpetas de Android ni se eligen.
        vm.extras.dropPicked(); abrir("/sdcard")
        vm.extras.pick(vm.extras.state.value.files!!.single { it.name == "Download" }); assertNull(vm.extras.state.value.picked)
    }

    @Test fun sinSitioNoDejaNadaAMedias() {
        viajeHaciaMovies(); srv.diskFull = true; llevar(true)
        entera(origen); nadaEnDestino(); assertTrue("original sigue" in mensaje, mensaje)
        assertNotNull(vm.extras.state.value.picked, "se puede volver a intentar")
        srv.diskFull = false; llevar(true); entera(destino)
    }

    /** Aparece un archivo nuevo en el original mientras se copia: la copia ya no está completa, así que no se da por buena. */
    @Test fun siElOriginalCambiaMientrasSeCopiaNoSeDejaCopia() {
        viajeHaciaMovies()
        srv.beforeShell = { if (it.startsWith("cp")) srv.files["$origen/nuevo.txt"] = ByteArray(3) }
        llevar(true)
        entera(origen); assertTrue("$origen/nuevo.txt" in srv.files.keys); nadaEnDestino(); assertTrue("ha cambiado" in mensaje, mensaje)
    }

    /** Aparece algo en el original cuando ya se está borrando: eso se queda, y su carpeta también. */
    @Test fun loQueApareceAlBorrarNoSePierde() {
        viajeHaciaMovies()
        srv.beforeShell = { if (it.startsWith("rm -f") && origen in it) srv.files["$origen/Día 1/nuevo.txt"] = ByteArray(3) }
        llevar(true)
        entera(destino); assertTrue("$origen/Día 1/nuevo.txt" in srv.files.keys); assertTrue("no se ha podido quitar del todo" in mensaje, mensaje)
    }

    /** Un original cambia después de poner el nombre a la copia: ese no se borra. */
    @Test fun unOriginalCambiadoAlBorrarSeQueda() {
        viajeHaciaMovies()
        val nuevo = ByteArray(70_000) { 9 }
        srv.beforeShell = { if (it.startsWith("rm -f") && origen in it) srv.files["$origen/Día 1/Viaje/c.mp4"] = nuevo }
        llevar(true)
        assertContentEquals(nuevo, srv.files["$origen/Día 1/Viaje/c.mp4"]); entera(destino); assertTrue("no se ha borrado" in mensaje, mensaje)
    }

    /** Otra aplicación crea el destino justo antes de poner el nombre: no se pisa ni se toca lo suyo, y el original sigue. */
    @Test fun unDestinoQueApareceNoSePisa() {
        for (mover in listOf(true, false)) for (conMismaDentro in listOf(true, false)) {
            srv.beforeShell = null
            (srv.files.keys.filter { it.startsWith("/sdcard/") }).forEach { srv.files.remove(it) }
            srv.dirs.filter { it.startsWith("/sdcard/Movies/") }.forEach { srv.dirs -= it }
            vm.extras.dropPicked(); viajeHaciaMovies()
            srv.beforeShell = { if (it.startsWith("mv")) { srv.dirs += destino; srv.files["$destino/ajeno.txt"] = ByteArray(5) { 8 }; if (conMismaDentro) srv.dirs += "$destino/Viaje" } }
            llevar(mover)
            entera(origen); assertContentEquals(ByteArray(5) { 8 }, srv.files["$destino/ajeno.txt"]); sinRestos()
            assertTrue("original sigue" in mensaje, mensaje)
        }
    }

    @Test fun sinPoderCompararNoSeBorraNada() {
        srv.hasCmp = false; viajeHaciaMovies(); llevar(true)
        entera(origen); entera(destino); assertTrue("no deja comparar" in mensaje, mensaje)
    }

    @Test fun conEnlacesOCarpetasCerradasNoEmpieza() {
        viajeHaciaMovies()
        srv.closedDirs += "$origen/Vacía"; llevar(true)
        assertTrue("no deja leer" in mensaje, mensaje); entera(origen); nadaEnDestino()
        srv.closedDirs.clear(); srv.links += "$origen/Vacía"; llevar(true)
        assertTrue("acceso directo" in mensaje, mensaje); entera(origen); nadaEnDestino()
        srv.links.clear(); repeat(TvFolders.maxItems) { srv.files["$origen/Día 1/f$it"] = ByteArray(1) }; llevar(true)
        assertTrue("por partes" in mensaje, mensaje); entera(origen); nadaEnDestino()
        assertTrue(srv.commands.none { it.startsWith("mkdir") || it.startsWith("cp") })
    }

    @Test fun unCorteAMitadConservaElOriginal() {
        viajeHaciaMovies(); srv.dropOn = "cp"; llevar(true)
        entera(origen); assertFalse(destino in srv.dirs, "a medias no puede llevar el nombre bueno"); assertEquals(1, srv.commands.count { it.startsWith("cp") })
    }

    private fun borrados() = contenido.keys.filter { "$origen/$it" !in srv.files.keys }

    /** Se corta tras borrar 1, 2 o los 3 originales: la copia está entera, nada se pierde y se dice qué queda en cada sitio. */
    @Test fun unCorteAlBorrarDiceQueQuedaEnCadaSitio() {
        for (antes in 0..2) {
            srv.files.clear(); srv.dirs.removeAll { it.startsWith(origen) || it.startsWith("/sdcard/Movies") }; vm.consumeMessage()
            espera("conexión") { vm.state.value.connected }; viajeHaciaMovies()
            srv.dropOn = "rm -f"; srv.dropAfter = antes; llevar(true)
            entera(destino); sinRestos(); assertEquals(antes + 1, borrados().size)
            assertTrue("se quitaba la original" in mensaje && "está entera en /sdcard/Movies" in mensaje && "sigue además en /sdcard/Download" in mensaje, mensaje)
            assertTrue((if (antes == 0) "No se ha borrado ningún archivo" else "borrado $antes de 3 archivos") in mensaje && "quizá también «${borrados().single { "«$it»" in mensaje }}»" in mensaje, mensaje)
            assertFalse("original sigue donde estaba" in mensaje, mensaje)
            espera("volver a conectar") { vm.state.value.connected }; idle()
            assertTrue("se quitaba la original" in mensaje, "al volver la conexión no se pierde el aviso: $mensaje")
            vm.connect(TvDevice("tv1", "Salón", "192.168.1.50")); espera("conexión") { vm.state.value.connected }; idle()
        }
    }

    /** El mismo corte, pero con «Cancelar». */
    @Test fun cancelarAlBorrarTambienLoDice() {
        viajeHaciaMovies()
        var n = 0
        srv.beforeShell = { if (it.startsWith("rm -f") && origen in it && ++n == 2) vm.cancelBusy() }
        llevar(true); espera("el aviso") { "se quitaba la original" in mensaje }
        entera(destino); assertTrue("borrado 1 de 3 archivos" in mensaje, mensaje); assertTrue(borrados().size in 1..2)
    }

    @Test fun unCorteAlCopiarDiceDondeEstaLoDeAMedias() {
        viajeHaciaMovies(); srv.dropOn = "cp"; srv.dropAfter = 1; llevar(true)
        entera(origen); assertTrue("El original está entero en /sdcard/Download" in mensaje, mensaje)
        val resto = srv.dirs.single { "allthis-parcial" in it && it.count { c -> c == '/' } == 3 }.substringAfterLast('/')
        assertTrue("«$resto»" in mensaje, mensaje)
    }

    @Test fun unCorteAlPonerElNombreNoDaPorBuenaLaCopia() {
        viajeHaciaMovies(); srv.dropOn = "mv"; llevar(true)
        entera(origen); assertTrue("sin la última comprobación" in mensaje && "original está entero" in mensaje, mensaje)
    }

    /** El TV no deja borrar un archivo: se dice cuántos se han quitado, sin dar la carpeta por movida. */
    @Test fun siUnoNoSeDejaBorrarSeCuentanLosDemas() {
        viajeHaciaMovies(); srv.failing[TvCommands.removeFile("$origen/a.jpg").text] = "rm: denied" to 1; llevar(true)
        entera(destino); assertEquals(2, borrados().size); assertTrue("borrado 2 de 3 archivos" in mensaje && "no se ha podido quitar del todo" in mensaje, mensaje)
    }

    @Test fun unCorteAlMoverUnArchivoSueltoTambienSeExplica() {
        srv.dirs += "/sdcard/Movies"; srv.files["/sdcard/Download/v.mp4"] = ByteArray(50) { 7 }; abrir("/sdcard/Download")
        vm.extras.pick(vm.extras.state.value.files!!.single { it.name == "v.mp4" }); abrir("/sdcard/Movies")
        srv.dropOn = TvCommands.removeFile("/sdcard/Download/v.mp4").text; llevar(true)
        assertContentEquals(ByteArray(50) { 7 }, srv.files["/sdcard/Movies/v.mp4"]); assertTrue("está entera en /sdcard/Movies" in mensaje, mensaje)
    }

    // ---------- Iconos ----------

    private fun apk(n: String) = javaClass.getResourceAsStream("/iconos/$n.apk.bin")!!.use { it.readBytes() }
    private fun dentro(n: String, ruta: String): ByteArray = ZipInputStream(apk(n).inputStream()).use { z -> while (true) { val e = z.nextEntry ?: error("falta $ruta"); if (e.name == ruta) return z.readBytes() }; error("") }
    private fun fuente(b: ByteArray) = ApkSource(b.size.toLong()) { from, count -> val o = (from * RemoteApk.block).toInt(); b.copyOfRange(minOf(o, b.size), minOf(o + count * RemoteApk.block, b.size)) }
    private fun icono(vararg b: ByteArray): AppIcon? = runBlocking { AppIcons.find(b.map(::fuente)) }

    @Test fun sacaElCartelDeLaDensidadDelTv() {
        val cartel = dentro("banner", "res/drawable-xhdpi-v4/cartel.png")
        icono(apk("banner"))!!.let { assertFalse(it.layered); assertContentEquals(cartel, it.image) }
        // El mismo APK con los índices compactos de Android 14.
        assertContentEquals(cartel, icono(apk("ralo"))!!.image)
    }

    @Test fun iconoPorCapasConSuColorYLosDibujadosSeQuedanSinImagen() {
        icono(apk("capas"))!!.let {
            assertTrue(it.layered); assertContentEquals(dentro("capas", "res/mipmap-xhdpi-v4/frente.png"), it.image)
            assertEquals(0xFF123456.toInt(), it.color); assertNull(it.back)
        }
        assertNull(icono(apk("dibujo")))
    }

    @Test fun unApkRotoNoTiraNada() {
        val bueno = apk("banner")
        assertNull(icono()); assertNull(icono(ByteArray(0))); assertNull(icono(ByteArray(5_000)))
        assertNull(icono(ZipWriter.write(listOf("AndroidManifest.xml" to ByteArray(300) { -1 }, "resources.arsc" to ByteArray(300)))))
        for (n in 1 until bueno.size step 7) icono(bueno.copyOf(n))
        val azar = java.util.Random(7)
        repeat(3_000) { icono(bueno.copyOf().also { b -> repeat(4) { b[azar.nextInt(b.size)] = azar.nextInt().toByte() } }) }
    }

    private fun conApps() {
        srv.files["/data/app/com.netflix.ninja-1/base.apk"] = apk("banner"); srv.files["/data/app/org.videolan.vlc-1/base.apk"] = apk("dibujo")
        vm.setTab(DevTab.Apps); espera("apps") { vm.state.value.apps != null }; idle()
    }

    @Test fun losIconosSePidenSeLeenUnaVezYSeOlvidanAlDesconectar() {
        conApps(); assertTrue(srv.commands.none { "dd if=" in it }, "nada sin pedirlo")
        vm.extras.loadIcons(); idle()
        vm.extras.state.value.icons.let { assertNotNull(it["com.netflix.ninja"]); assertTrue("org.videolan.vlc" in it && it["org.videolan.vlc"] == null) }
        assertTrue("De 1 aplicación" in mensaje, mensaje)
        val n = srv.commands.count { "dd if=" in it }; assertTrue(n > 0)
        vm.extras.loadIcons(); idle(); assertEquals(n, srv.commands.count { "dd if=" in it })
        assertTrue(srv.commands.none { it.startsWith("cp") || it.startsWith("rm") }, "solo lectura")
        assertFailsWith<IllegalArgumentException> { TvCommands.readPart("/data/app/x;reboot/base.apk", 0, 1) }
        assertFailsWith<IllegalArgumentException> { TvCommands.readPart("/sdcard/base.apk", 0, 1) }
        assertFailsWith<IllegalArgumentException> { TvCommands.fileSize("/data/app/../x.apk") }
        vm.disconnect(); assertTrue(vm.extras.state.value.icons.isEmpty())
    }

    /** Los iconos se ven de verdad (se buscan sus colores en la imagen), y la tarjeta de la carpeta, a 320 con letra grande y a 430. */
    @Test fun enLaPantallaSeVenLosIconosYLaCarpeta() {
        conApps(); srv.files["/data/app/org.videolan.vlc-1/base.apk"] = apk("capas")
        vm.extras.loadIcons(); idle(); viajeHaciaMovies()
        val out = System.getProperty("allthis.capturas.dir")?.let { File(it).apply { mkdirs() } }
        for ((ancho, letra) in listOf(320 to 1.5f, 430 to 1f)) for (cual in listOf("iconos", "carpeta")) {
            val scene = ImageComposeScene(ancho * 2, 2400, Density(2f, letra)) {
                CompositionLocalProvider(LocalUiContext provides HiloInterfaz) {
                    val s by vm.state.collectAsState(); val x by vm.extras.state.collectAsState()
                    LazyColumn { if (cual == "iconos") appsTab(vm, s, x, store.data.value.tvDevices.first()) else tvFiles(vm, x) }
                }
            }
            var t = 0L; repeat(8) { javax.swing.SwingUtilities.invokeAndWait { }; scene.render(t); t += 16_000_000; Thread.sleep(5) }
            val image = scene.render(t)
            out?.let { File(it, "tv-$cual-$ancho.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            val b = Bitmap.makeFromImage(image)
            fun hay(color: Int) = (0 until b.height step 4).any { y -> (0 until b.width step 4).any { x -> b.getColor(x, y) == color } }
            if (cual == "iconos") { assertTrue(hay(0xFF00A000.toInt()), "cartel a $ancho"); assertTrue(hay(0xFFF0C800.toInt()), "capas a $ancho") }
            scene.close()
        }
    }
}
