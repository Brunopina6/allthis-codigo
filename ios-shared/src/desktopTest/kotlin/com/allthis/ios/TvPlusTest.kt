package com.allthis.ios

import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.AdbUnavailableException
import com.allthis.ios.adb.AppBundle
import com.allthis.ios.adb.Confirm
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.FreeShell
import com.allthis.ios.adb.ScrcpyControl
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvKey
import com.allthis.ios.adb.TvMirror
import com.allthis.ios.adb.TvNow
import com.allthis.ios.adb.TvPath
import com.allthis.ios.adb.TvPlusParsers
import com.allthis.ios.data.Haptics
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.Store
import com.allthis.ios.data.ZipWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Lo que faltaba frente a atvTools (19-dic), contra un TV simulado. Ninguna aplicación ni texto es de verdad. */
class TvPlusTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var srv: FakeAdbServer
    private lateinit var store: Store
    private lateinit var vm: DeviceToolsController
    private val dir = kotlin.io.path.createTempDirectory("allthis-plus").toFile()

    @Before fun montar() {
        System.setProperty("allthis.ios.dir", dir.path)
        AdbKeyStore.keys.clear(); AdbKeyStore.refuse = false
        TvMirror.retryMs = 5; TvMirror.clearMs = 20
        MediaSave.saved.clear(); MediaSave.copied = null; MediaSave.refuse = null; Haptics.played.clear()
        srv = FakeAdbServer()
        AdbNet.redirect = { _, _ -> "127.0.0.1" to srv.port }
        store = Store()
        val tv = TvDevice("tv1", "Salón", "192.168.1.50")
        store.update { it.copy(tvDevices = listOf(tv)) }
        vm = DeviceToolsController(store, scope) { 1_700_000_000_000 }
        vm.connect(tv); espera("conexión") { vm.state.value.connected && vm.state.value.info != null }
    }

    @After fun cerrar() { vm.close(); scope.cancel(); srv.close(); AdbNet.redirect = null; TvMirror.retryMs = 100; TvMirror.clearMs = 1_500 }

    private fun espera(que: String, ok: () -> Boolean) {
        val fin = System.nanoTime() + 20_000_000_000
        while (!ok()) { check(System.nanoTime() < fin) { "No ocurre: $que. Mensaje: ${vm.state.value.message}. Últimas: ${srv.commands.takeLast(6)}" }; Thread.sleep(10) }
    }
    private fun mensaje(m: String) = espera(m) { vm.state.value.message?.contains(m) == true }
    private fun archivo(nombre: String, vararg partes: Pair<String, ByteArray>) = File(dir, nombre).apply { writeBytes(ZipWriter.write(partes.toList())) }.path
    private fun b(n: Int, size: Int = 5000) = ByteArray(size) { n.toByte() }

    // ---------- Aplicaciones en varias partes ----------

    @Test fun xapkInstalaSoloLasPartesDelTvYSusDatos() {
        srv.props = "[ro.product.cpu.abilist]: [arm64-v8a,armeabi-v7a,armeabi]\n"
        vm.prepareInstall(archivo("juego.xapk", "manifest.json" to b(0, 3), "com.juego.prueba.apk" to b(1), "config.arm64_v8a.apk" to b(2), "config.armeabi_v7a.apk" to b(3),
            "config.x86.apk" to b(4), "config.es.apk" to b(5), "icon.png" to b(6), "Android/obb/com.juego.prueba/main.1.com.juego.prueba.obb" to b(7, 70_000)))
        assertTrue(vm.state.value.confirm is Confirm.Install); assertTrue(srv.commands.none { "install" in it }, "nada antes de confirmar")
        vm.confirm(); mensaje("Aplicación instalada")
        assertEquals(setOf(1, 2, 5), srv.installed!!.values.map { it[0].toInt() }.toSet())
        assertContentEquals(b(7, 70_000), srv.files["/sdcard/Android/obb/com.juego.prueba/main.1.com.juego.prueba.obb"])
        assertTrue(srv.files.keys.none { "allthis-instalar" in it }, "no quedan restos")
    }

    @Test fun unaParteRechazadaNoDejaNadaAMedias() {
        srv.failing["pm install-write -S 5000 77 1.apk /data/local/tmp/allthis-instalar-1.apk"] = "Error: no space\n" to 1
        vm.prepareInstall(archivo("a.apks", "base.apk" to b(1), "split_config.es.apk" to b(2)))
        vm.confirm(); mensaje("no space")
        assertNull(srv.installed); assertTrue("pm install-abandon 77" in srv.commands)
        assertTrue(srv.files.keys.none { "allthis-instalar" in it })
    }

    @Test fun paqueteParaOtroProcesadorODanado() {
        srv.props = "[ro.product.cpu.abilist]: [armeabi-v7a]\n"
        vm.prepareInstall(archivo("a.apkm", "base.apk" to b(1), "split_config.x86_64.apk" to b(2)))
        vm.confirm(); mensaje("procesador del TV")
        assertTrue(srv.commands.none { "install-create" in it })
        fun no(vararg p: Pair<String, ByteArray>) = assertFailsWith<AdbUnavailableException> { AppBundle.read(ZipWriter.write(p.toList()), 1_000_000) }.message!!
        assertTrue("ninguna aplicación" in no("info.json" to b(1)))
        assertTrue("bundletool" in no("toc.pb" to b(1), "splits/base-master.apk" to b(1)))
        assertTrue("no válidos" in no("base.apk" to b(1), "Android/obb/mal nombre/x.obb" to b(1)))
        assertTrue("varias" in no("base.apk" to b(1), "Android/obb/a.b/x.obb" to b(1), "Android/obb/a.c/x.obb" to b(1)))
        assertTrue("demasiado grande" in no("base.apk" to b(1, 1_000_001)))
        assertTrue("repetidas" in no("a/base.apk" to b(1), "b/base.apk" to b(1)))
        assertFailsWith<AdbUnavailableException> { AppBundle.read(ByteArray(40), 1_000_000) }
        // Una ruta que intenta salirse no es un dato de la aplicación: se ignora.
        assertTrue(AppBundle.read(ZipWriter.write(listOf("base.apk" to b(1), "Android/obb/a.b/../../x" to b(2))), 1_000_000).data.isEmpty())
    }

    // ---------- Texto ----------

    @Test fun textoConTildesSePegaYElPortapapelesQuedaVacio() {
        val f = FakeScrcpy(); srv.scrcpy = f
        assertNull(vm.sendText("Peñíscola 100 % 🎬"))
        espera("las dos órdenes") { f.control.size == 2 }
        val (uno, dos) = f.control
        assertEquals("Peñíscola 100 % 🎬", String(uno, 14, uno.size - 14)); assertEquals(1, uno[9].toInt())
        assertEquals(14, dos.size); assertEquals(0, dos[9].toInt())
        assertTrue("video=false" in f.command); assertTrue(srv.commands.none { it.startsWith("input text") })
        assertNull(vm.sendText("hola que tal")); espera("texto normal") { "input text hola%sque%stal" in srv.commands }
        assertNotNull(vm.sendText("dos\nlíneas")); assertNotNull(vm.sendText(""))
        espera("sin restos") { srv.files.keys.none { "scrcpy" in it } }
    }

    @Test fun siElProgramaNoArrancaSeDiceYElMandoSigue() {
        assertNull(vm.sendText("señal")); mensaje("No se ha podido escribir")
        assertTrue(vm.state.value.connected)
        vm.key(TvKey.Ok); espera("tecla") { "input keyevent 23" in srv.commands }
    }

    @Test fun leerYCambiarElTextoDelTv() {
        srv.field = "pelis & \"series\" " + "x".repeat(60)
        vm.plus.readText(); espera("leído") { vm.plus.state.value.field == srv.field }
        assertNull(vm.plus.replaceText("nuevo texto")); espera("cambiado") { srv.field == "nuevo texto" }
        assertTrue(srv.files.keys.none { "allthis-texto" in it }, "no queda lo leído en el TV")
        // Si entre tanto el campo es otro, no se borra nada.
        espera("cerrado") { vm.plus.state.value.field == null }
        vm.plus.readText(); espera("leído") { vm.plus.state.value.field == "nuevo texto" }
        srv.field = "otro campo"
        vm.plus.replaceText("z"); mensaje("No se ha borrado nada"); assertEquals("otro campo", srv.field)
    }

    @Test fun lasContrasenasNoSeLeen() {
        srv.field = "secreta"; srv.fieldPassword = "true"
        vm.plus.readText(); mensaje("contraseña"); assertNull(vm.plus.state.value.field)
        srv.field = null; vm.plus.readText(); mensaje("ningún campo")
    }

    // ---------- Multimedia, canales y salvapantallas ----------

    @Test fun queSuenaEnLosDosFormatosDeAndroid() {
        fun sesion(pkg: String, activa: Boolean, estado: String, meta: String) = "    X $pkg/X (userId=0)\n      ownerPid=1, ownerUid=2, userId=0\n      package=$pkg\n      active=$activa\n" +
            "      state=PlaybackState {state=$estado, position=10, buffered position=0, speed=1.0}\n      metadata: size=5, description=$meta\n"
        srv.media = "MEDIA SESSION SERVICE\n  Sessions Stack - have 4 sessions:\n" + sesion("com.pausa.app", true, "2", "Canción, Grupo, null") + sesion("com.video.app", true, "PLAYING(3)", "Película, null, null") +
            sesion("com.parada.app", true, "1", "Vieja, null, null") + sesion("com.apagada.app", false, "3", "Nada, null, null")
        vm.plus.loadNow(); espera("sesiones") { vm.plus.state.value.now != null }
        assertEquals(listOf(TvNow("com.video.app", true, "Película"), TvNow("com.pausa.app", false, "Canción · Grupo")), vm.plus.state.value.now)
        assertEquals(emptyList(), TvPlusParsers.now("basura"))
    }

    @Test fun canalesOrdenadosSinRecomendacionesYSalvapantallas() {
        srv.channelRows = "Row: 0 _id=12, display_number=10, display_name=Canal, con coma, type=TYPE_DVB_T\nRow: 1 _id=3, display_number=2, display_name=Dos, type=TYPE_DVB_T\n" +
            "Row: 2 _id=4, display_number=NULL, display_name=Para ti, type=TYPE_PREVIEW\n"
        vm.plus.loadChannels(); espera("canales") { vm.plus.state.value.channels != null }
        val l = vm.plus.state.value.channels!!
        assertEquals(listOf("2 Dos", "10 Canal, con coma"), l.map { "${it.number} ${it.name}" })
        vm.plus.openChannel(l[0]); espera("abrir") { "am start -a android.intent.action.VIEW -d content://android.media.tv/channel/3" in srv.commands }
        vm.plus.screensaver(); espera("salvapantallas") { srv.commands.any { "Somnambulator" in it } }
        srv.failing["am start -n com.android.systemui/.Somnambulator"] = "Error: Activity class does not exist.\n" to 0
        vm.plus.screensaver(); mensaje("salvapantallas")
    }

    // ---------- Consola libre y raíz ----------

    @Test fun laConsolaLibrePreguntaCadaOrdenYSeApagaAlDesconectar() {
        assertNotNull(vm.plus.askRun("ls")); assertNull(vm.state.value.confirm)
        vm.plus.askFreeConsole(); vm.confirm(); assertTrue(vm.plus.state.value.freeConsole)
        assertNull(vm.plus.askRun("ls; rm -r '/sdcard/x'"))
        val texto = (vm.state.value.confirm as Confirm.Ask).text
        assertTrue("ls; rm -r '/sdcard/x'" in texto && "no se podrá deshacer" in texto)
        Thread.sleep(100); assertTrue(srv.commands.none { it.startsWith("sh ") }, "nada antes de confirmar")
        vm.confirm(); espera("salida") { vm.plus.state.value.output != null }
        assertEquals("hecho: ls; rm -r '/sdcard/x'\n\n(código 3)", vm.plus.state.value.output!!.second)
        assertFalse(FreeShell.risky("dumpsys activity")); assertTrue(FreeShell.risky("echo a > /sdcard/b")); assertTrue(FreeShell.risky("pm clear a.b"))
        assertNotNull(FreeShell.problem("ls\nreboot"))
        vm.disconnect(); assertFalse(vm.plus.state.value.freeConsole); assertNull(vm.plus.state.value.output)
    }

    /** Lo que dice la pantalla al pulsar el botón de un aviso que se quedó abierto. */
    private fun pulsarViejo(viejo: Confirm) { vm.confirm(viejo); if (viejo is Confirm.Ask) vm.confirm() }

    /** Revisión de Codex: un aviso de antes no puede activar ni ejecutar nada en otra conexión. */
    @Test fun unaConfirmacionViejaNoValeTrasDesconectarOCambiarDeTv() {
        vm.plus.askFreeConsole(); val activar = vm.state.value.confirm!!
        vm.disconnect(); assertNull(vm.state.value.confirm); pulsarViejo(activar); assertFalse(vm.plus.state.value.freeConsole)
        // Otro TV, con otra conexión.
        val otro = TvDevice("tv2", "Cocina", "192.168.1.51"); store.update { it.copy(tvDevices = it.tvDevices + otro) }
        vm.connect(store.data.value.tvDevices[0]); espera("primero") { vm.state.value.connected }
        vm.plus.askFreeConsole(); vm.confirm(); vm.plus.askRun("borrar"); val orden = vm.state.value.confirm!!
        vm.askReboot(); val reinicio = vm.state.value.confirm!!
        vm.connect(otro); espera("segundo") { vm.state.value.connected && vm.state.value.activeId == "tv2" }
        assertNull(vm.state.value.confirm); assertFalse(vm.plus.state.value.freeConsole)
        srv.commands.clear()
        pulsarViejo(orden); pulsarViejo(reinicio); pulsarViejo(activar); Thread.sleep(200)
        assertFalse(vm.plus.state.value.freeConsole); assertTrue(srv.commands.none { it.startsWith("sh ") || it == "reboot" }, "${srv.commands}")
    }

    @Test fun unaConfirmacionViejaNoValeTrasReconectarSola() {
        DeviceToolsController.comeBackMs = 20
        try {
            vm.plus.askFreeConsole(); vm.confirm(); vm.plus.askRun("uno"); vm.confirm(); espera("salida") { vm.plus.state.value.output != null }
            vm.plus.askRun("dos"); val vieja = vm.state.value.confirm!!
            val antes = srv.events.size
            srv.dropOn = "input keyevent 3"; vm.key(TvKey.Home)
            espera("vuelve sola") { srv.events.size > antes && vm.state.value.connected }
            assertNull(vm.state.value.confirm); assertFalse(vm.plus.state.value.freeConsole, "hay que volver a autorizarla"); assertNull(vm.plus.state.value.output)
            pulsarViejo(vieja); Thread.sleep(200)
            assertTrue(srv.commands.none { "dos" in it }); assertNotNull(vm.plus.askRun("tres")); assertNull(vm.state.value.confirm)
        } finally { DeviceToolsController.comeBackMs = 1_500 }
    }

    /** Con la conexión ya caída y antes de volver, aceptar el aviso tampoco hace nada. */
    @Test fun conLaConexionCaidaNoSeActivaNada() {
        vm.plus.askFreeConsole(); val aviso = vm.state.value.confirm!!
        srv.dropOn = "input keyevent 3"; vm.key(TvKey.Home); espera("caída") { !vm.state.value.connected }
        pulsarViejo(aviso); assertFalse(vm.plus.state.value.freeConsole)
    }

    @Test fun siNoSeSabeSiEsContrasenaNoSeLeeNiSeCambia() {
        fun xml(vararg campos: String) = "<hierarchy>" + campos.joinToString("") { "<node text=\"hola\" class=\"android.widget.EditText\" focused=\"true\" $it />" } + "</hierarchy>"
        assertEquals("hola", TvPlusParsers.field(xml("password=\"false\""))!!.text)
        for (mal in listOf(xml(""), xml("password=\"\""), xml("password=\"FALSE?\""), xml("password=\"true\""), xml("password=\"false\" password=\"true\""),
            xml("password=\"false\" resource-id=\"com.x:id/user_password\""), xml("password=\"false\" resource-id=\"com.x:id/pin_entry\""),
            xml("password=\"false\"").replace("hola", "••••"), xml("password=\"false\"", "password=\"false\""))) {
            val f = TvPlusParsers.field(mal)!!
            assertTrue(f.secret, mal); assertEquals("", f.text)
        }
        // En la pantalla: ni se enseña ni se puede cambiar.
        srv.field = "hola"; srv.fieldPassword = null
        vm.plus.readText(); mensaje("no se lee"); assertNull(vm.plus.state.value.field); assertNotNull(vm.plus.replaceText("x"))
        // Y si deja de estar claro entre leer y cambiar, no se borra nada.
        srv.fieldPassword = "false"; vm.plus.readText(); espera("leído") { vm.plus.state.value.field == "hola" }
        srv.fieldPassword = null; vm.plus.replaceText("x"); mensaje("No se ha borrado nada"); assertEquals("hola", srv.field)
    }

    /** Lo que describe la pantalla del TV no se guarda en el iPhone ni queda en el TV, tampoco si se corta. */
    @Test fun elVolcadoDeLaPantallaNoSeGuarda() {
        srv.field = "textosecretoúnico"
        vm.plus.readText(); espera("leído") { vm.plus.state.value.field != null }
        srv.dropOn = "sh -c"; vm.plus.readText(); espera("corte") { !vm.state.value.connected }
        assertTrue(srv.files.none { (k, v) -> "allthis-texto" in k || "textosecreto" in String(v) }, "${srv.files.keys}")
        store.flush()
        assertTrue(dir.walk().filter { it.isFile }.none { "textosecreto" in it.readText() }); assertNull(vm.plus.state.value.field)
    }

    @Test fun elSistemaSoloSeMira() {
        srv.dirs += listOf("", "/system", "/system/etc"); srv.files["/system/build.txt"] = b(1, 9)
        vm.extras.openDir("/"); espera("raíz") { vm.extras.state.value.files.orEmpty().any { it.name == "system" } }
        vm.extras.openDir("/system"); espera("system") { vm.extras.state.value.files.orEmpty().any { it.name == "build.txt" } }
        val archivo = vm.extras.state.value.files!!.first { !it.dir }
        assertNotNull(vm.extras.makeDir("x")); assertNotNull(vm.extras.rename(archivo, "y"))
        vm.extras.askDelete(archivo); assertNull(vm.state.value.confirm)
        vm.sendFile(File(dir, "f.txt").apply { writeText("a") }.path); mensaje("solo se puede mirar")
        assertTrue(srv.commands.none { it.startsWith("mkdir") || it.startsWith("rm ") || it.startsWith("mv ") })
        vm.extras.up(); espera("subir") { vm.extras.state.value.dir == "/" }
        assertNull(TvPath.parent("/")); assertFalse(TvPath.canLook("/a/../b")); assertFalse(TvPath.canChange("/system/x"))
    }

    // ---------- Fotos y vibración ----------

    @Test fun guardarCopiarYVibrar() {
        vm.plus.savePhoto(b(1)); vm.plus.saveVideo(b(2)); vm.plus.copyPhoto(b(3))
        assertEquals(listOf(1 to false, 2 to true), MediaSave.saved.map { it.first[0].toInt() to it.second }); assertEquals(3, MediaSave.copied!![0].toInt())
        MediaSave.refuse = "Sin permiso"; vm.plus.savePhoto(b(1)); mensaje("Sin permiso")
        store.update { it.copy(hapticsOn = true) }; Haptics.played.clear(); vm.key(TvKey.Ok); assertEquals(1, Haptics.played.size)
        store.update { it.copy(hapticsOn = false) }; vm.key(TvKey.Ok); assertEquals(1, Haptics.played.size)
    }

    @Test fun elPortapapelesLlevaElFormatoDeScrcpy() =
        assertContentEquals(byteArrayOf(9, 0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 2, 0xC3.toByte(), 0xB1.toByte()), ScrcpyControl.setClipboard(1, "ñ", true))
}
