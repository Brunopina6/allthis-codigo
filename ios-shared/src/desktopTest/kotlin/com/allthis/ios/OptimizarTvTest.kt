package com.allthis.ios

import com.allthis.ios.adb.AdbClient
import com.allthis.ios.adb.AdbKeyStore
import com.allthis.ios.adb.AdbNet
import com.allthis.ios.adb.AdbParsers
import com.allthis.ios.adb.AppFilter
import com.allthis.ios.adb.Confirm
import com.allthis.ios.adb.DebloatCatalog
import com.allthis.ios.adb.DebloatClass
import com.allthis.ios.adb.DebloatClassifier
import com.allthis.ios.adb.DebloatPlanner
import com.allthis.ios.adb.DebloatRunner
import com.allthis.ios.adb.DevTab
import com.allthis.ios.adb.DeviceInfo
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.LinkState
import com.allthis.ios.adb.RemotePath
import com.allthis.ios.adb.TvCommands
import com.allthis.ios.adb.TvCompat
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvExtras
import com.allthis.ios.adb.TvFacts
import com.allthis.ios.adb.TvHistory
import com.allthis.ios.adb.TvLocator
import com.allthis.ios.adb.TvParsers
import com.allthis.ios.adb.TvPath
import com.allthis.ios.adb.TvSetting
import com.allthis.ios.adb.TvSettingBackup
import com.allthis.ios.adb.TvTweak
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

/**
 * Device Tools ampliado y «Optimizar mi TV» contra un TV simulado (ningún TV real): archivos, permisos, grabación, reconexión,
 * consentimiento por cambio, copia previa de los ajustes y marcha atrás si el TV pierde su pantalla de inicio.
 */
class OptimizarTvTest {
    private lateinit var srv: FakeAdbServer
    private lateinit var store: Store
    private lateinit var vm: DeviceToolsController
    private val scope = CoroutineScope(Job() + Dispatchers.Default)
    private val tv = TvDevice("tv1", "Salón", "192.168.1.50")

    @Before fun montar() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-tv").toFile().path)
        AdbKeyStore.keys.clear(); AdbKeyStore.refuse = false
        NetProbe.fakeBrowse = null
        FileIo.sharedBytes = null
        TvExtras.tapGapMs = 1; TvLocator.waitMs = 400; DeviceToolsController.comeBackMs = 20
        srv = FakeAdbServer()
        AdbNet.redirect = { _, _ -> "127.0.0.1" to srv.port }
        store = Store()
        store.update { it.copy(tvDevices = listOf(tv)) }
        vm = DeviceToolsController(store, scope) { 1_700_000_000_000 }
    }

    @After fun cerrar() {
        vm.disconnect(); scope.cancel(); srv.close()
        AdbNet.redirect = null; NetProbe.fakeBrowse = null
        TvExtras.tapGapMs = 700; TvLocator.waitMs = 6_000; DeviceToolsController.comeBackMs = 1_500
    }

    private fun until(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!ok()) { if (System.currentTimeMillis() > end) throw AssertionError("No ocurre: $what. Estado: ${vm.state.value.copy(apps = null, inventory = null)}; órdenes: ${srv.commands.takeLast(6)}"); Thread.sleep(10) }
    }
    private fun idle() = until("terminar") { vm.state.value.busy == null && vm.job?.isActive != true }
    private fun conectar() { vm.connect(store.data.value.tvDevices.first()); until("conectar") { vm.state.value.connected }; idle() }
    private fun inventario() { vm.setTab(DevTab.Optimize); until("inventario") { vm.state.value.inventory != null }; idle() }
    private fun planear(vararg pkgs: String) { pkgs.forEach(vm::toggleSelected); vm.makePlan() }
    private fun confirmar() { assertNotNull(vm.state.value.confirm); vm.confirm(); idle() }
    private val cambios get() = srv.commands.filter { c -> listOf("pm disable-user", "pm enable", "settings put", "settings delete", "pm grant", "pm revoke", "pm clear", "pm trim", "rm ", "rmdir", "mv", "mkdir").any { c.startsWith(it) } }

    // ---------- Reglas ----------

    @Test fun rutasNombresYOrdenesCerradas() {
        for (ok in listOf("/sdcard", "/sdcard/Download/a b.txt", "/storage/1A2B-3C4D/Cine")) assertTrue(TvPath.isValid(ok), ok)
        for (mal in listOf("/", "/data", "/sdcard/../data", "/sdcard//a", "/sdcard/./a", "/sdcardx", "/storage/emulated/0", "/storage/self/primary", "/system/app", "/sdcard/a\nb", "sdcard")) assertFalse(TvPath.isValid(mal), mal)
        for (no in listOf("/sdcard", "/sdcard/Download", "/sdcard/Android/data/x", "/storage/1A2B-3C4D", "/data/x")) assertFalse(TvPath.canChange(no), no)
        for (si in listOf("/sdcard/Download/a.txt", "/sdcard/Mis cosas", "/storage/1A2B-3C4D/peli.mkv")) assertTrue(TvPath.canChange(si), si)
        assertNull(TvPath.nameProblem("Fotos 2026"))
        for (mal in listOf("", " a", "..", "a/b", "a*b")) assertNotNull(TvPath.nameProblem(mal), mal)
        assertEquals("rm -f '/sdcard/it'\\''s; reboot'", TvCommands.removeFile("/sdcard/it's; reboot").text)
        assertFailsWith<IllegalArgumentException> { TvCommands.removeFile("/data/local/tmp/x") }
        assertFailsWith<IllegalArgumentException> { TvCommands.permission("com.x.y", "a; reboot", true) }
        assertFailsWith<IllegalArgumentException> { TvCommands.putSetting(TvSetting.WindowAnimation, "1; reboot") }
        assertFailsWith<IllegalArgumentException> { TvCommands.secure("adb_enabled") }
        assertFailsWith<IllegalArgumentException> { TvCommands.record(999) }
        assertEquals("foto-3.jpg", RemotePath.free("foto.jpg", listOf("FOTO.jpg", "foto-2.jpg")))
        assertEquals("nuevo.txt", RemotePath.free("nuevo.txt", emptyList()))
    }

    @Test fun lectoresDeSalidasReales() {
        assertEquals(listOf("com.a.b", "com.c.d"), TvParsers.components("2 activities found:\n  priority=0 match=0x0\n  com.a.b/.Main\n  priority=0\n  com.c.d/com.c.d.X\ncom.a.b/.Otra"))
        assertEquals(emptyList(), TvParsers.components("android/com.android.internal.app.ResolverActivity"))
        assertEquals(emptyMap(), TvParsers.appSizes("Package Names: [\"a.b\",\"c.d\"]\nApp Sizes: [1]\nApp Data Sizes: [1,2]\nCache Sizes: [1,2]"))
        assertEquals(listOf("/data/app/~~x==/a.b-1/base.apk"), TvParsers.apkPaths("package:/data/app/~~x==/a.b-1/base.apk\npackage:/data/data/a.b/x.apk\npackage:/data/app/../x.apk"))
        assertEquals(listOf("/storage/1A2B-3C4D"), TvParsers.usb("1A2B-3C4D\nemulated\nself\n"))
        assertNull(TvParsers.net("basura"))
    }

    @Test fun compatibilidadPorModelo() {
        val ok = TvFacts("a.b", checked = true)
        fun of(sdk: Int?, marca: String = "Sony", user: String? = "0", facts: TvFacts = ok, features: String? = "feature:android.software.leanback", props: Map<String, String> = emptyMap()) =
            TvCompat.of(DeviceInfo(marca, "X", "11", sdk, "x"), props, features, user, facts)
        assertEquals(TvCompat.Level.Full, of(30).level)
        assertTrue(TvCompat.untested in of(30).notes)
        assertEquals(TvCompat.Level.None, of(null).level)
        assertEquals(TvCompat.Level.None, of(19).level)
        assertEquals(TvCompat.Level.None, of(30, user = "10").level)
        assertEquals(TvCompat.Level.Limited, of(30, marca = "Amazon").level)
        assertEquals(TvCompat.Level.Limited, of(30, facts = TvFacts()).level)
        assertEquals(TvCompat.Level.Limited, of(30, features = null).level)
        assertTrue(of(30, props = mapOf("ro.adb.secure" to "0")).notes.any { it.startsWith("Seguridad") })
    }

    @Test fun loQueElTvUsaNuncaSeOfrece() {
        val facts = TvFacts("a.home", mapOf("com.android.egg" to "Es el salvapantallas activo"), setOf("com.netflix.ninja", "com.android.systemui"), checked = true)
        val c = DebloatClassifier(DebloatCatalog.builtIn, facts)
        assertEquals(DebloatClass.InUse, c.classify("com.android.egg").klass)
        assertEquals(DebloatClass.Preinstalled, c.classify("com.netflix.ninja").klass)
        assertEquals(DebloatClass.Protected, c.classify("com.android.systemui").klass)
        assertEquals(DebloatClass.Unknown, c.classify("com.vendor.raro").klass)
        // Sin poder comprobarlo todo, lo preinstalado deja de ofrecerse.
        assertEquals(DebloatClass.Unknown, DebloatClassifier(DebloatCatalog.builtIn, facts.copy(checked = false)).classify("com.netflix.ninja").klass)
        val plan = DebloatPlanner.plan(listOf("com.android.egg", "com.netflix.ninja"), c, mapOf("com.android.egg" to true, "com.netflix.ninja" to true))
        assertEquals(listOf("com.netflix.ninja"), plan.steps.map { it.pkg })
    }

    // ---------- Optimizar ----------

    @Test fun consentimientoPorCambioYRestauracion() {
        srv.system["com.disney.disneyplus"] = true; srv.system["com.marca.tele"] = true
        srv.icons = listOf("com.disney.disneyplus", "com.marca.tele"); srv.inputs = listOf("com.marca.tele")
        conectar(); inventario()
        val clases = vm.state.value.inventory!!.associate { it.pkg to it.c.klass }
        assertEquals(DebloatClass.Preinstalled, clases["com.disney.disneyplus"])
        assertEquals(DebloatClass.InUse, clases["com.marca.tele"])
        assertEquals(TvCompat.Level.Full, vm.state.value.compat!!.level)
        planear("com.disney.disneyplus", "com.android.egg", "com.marca.tele")
        assertEquals(2, vm.state.value.plan!!.steps.size)
        // Nada aceptado: no hay nada que confirmar.
        vm.askApplyPlan(); assertNull(vm.state.value.confirm)
        vm.toggleAccepted("com.disney.disneyplus"); vm.toggleAccepted("com.vendor.raro")
        vm.askApplyPlan(); assertTrue(cambios.isEmpty())
        confirmar()
        assertEquals(false, srv.system["com.disney.disneyplus"])
        assertEquals(true, srv.system["com.android.egg"]) // en el plan, pero sin aceptar
        assertEquals(1, vm.unrestored("tv1"))
        vm.askRestore(listOf("com.disney.disneyplus")); confirmar()
        assertEquals(true, srv.system["com.disney.disneyplus"])
        assertEquals(0, vm.unrestored("tv1"))
    }

    @Test fun siSePierdeLaPantallaDeInicioSeDeshaceYSePara() {
        srv.breaksHome = "com.android.egg"
        conectar(); inventario()
        planear("com.android.egg", "com.android.traceur")
        val orden = vm.state.value.plan!!.steps.map { it.pkg }
        orden.forEach(vm::toggleAccepted); vm.askApplyPlan(); confirmar()
        assertEquals(true, srv.system["com.android.egg"])
        // Lo que iba detrás de la que falló no se toca.
        orden.drop(orden.indexOf("com.android.egg") + 1).forEach { assertEquals(true, srv.system[it], it) }
        assertTrue(vm.state.value.message!!.contains("pantalla de inicio"), vm.state.value.message)
        assertTrue(store.data.value.tvHistory.any { it.pkg == "com.android.egg" && !it.disable && it.ok })
    }

    @Test fun siElTvCambiaEntreElPlanYAplicarNoSeTocaNada() {
        conectar(); inventario(); planear("com.android.egg"); vm.toggleAccepted("com.android.egg"); vm.askApplyPlan()
        srv.secure["screensaver_components"] = "com.android.egg/.Sueño".replace("ñ", "n")
        confirmar()
        assertTrue(cambios.isEmpty())
        assertTrue(vm.state.value.message!!.startsWith("No se ha cambiado nada"), vm.state.value.message)
    }

    @Test fun sinComprobacionesSoloQuedaElCatalogo() {
        srv.answersQueries = false
        srv.system["com.disney.disneyplus"] = true; srv.icons = listOf("com.disney.disneyplus")
        conectar(); inventario()
        assertEquals(TvCompat.Level.Limited, vm.state.value.compat!!.level)
        assertEquals(DebloatClass.Unknown, vm.state.value.inventory!!.first { it.pkg == "com.disney.disneyplus" }.c.klass)
    }

    @Test fun corteAMitadQuedaApuntadoParaRestaurar() {
        conectar(); inventario(); planear("com.android.egg"); vm.toggleAccepted("com.android.egg"); vm.askApplyPlan()
        srv.dropOn = "pm disable-user" // el TV lo hace, pero la respuesta no llega
        vm.confirm()
        until("apuntarlo") { store.data.value.tvHistory.any { it.note == DebloatRunner.LOST } }
        // Vuelve a conectar solo, una vez, y sin repetir la orden.
        until("volver") { srv.events.count { it == "firma-aceptada" } == 1 && vm.state.value.inventory != null && vm.job?.isActive != true }
        assertTrue(vm.state.value.connected)
        assertTrue(vm.state.value.message!!.startsWith("com.android.egg: Conexión perdida"), vm.state.value.message) // se sigue viendo qué pasó
        assertEquals(1, srv.commands.count { it.startsWith("pm disable-user") })
        assertEquals(listOf("com.android.egg"), vm.pendingRestore("tv1"))
        assertEquals(DevTab.Optimize, vm.state.value.tab)
        assertNotNull(vm.state.value.inventory) // y vuelve a leer lo que se estaba viendo
        assertTrue(store.data.value.tvHistory.none { it.note == DebloatRunner.STARTED })
    }

    /** Las formas en que un TV puede no contestar bien a una lista. Ninguna es «no hay ninguna». */
    private val fallos = listOf("" to 1, "Error: Could not access the Package Manager\n" to 0, "cmd: Can't find service: package\n" to 0, "Failure calling service package: Broken pipe (32)\n" to 0)

    @Test fun unaConsultaFallidaNoEsUnaListaVacia() {
        // Ya estaba desactivada antes de AllThis: si la consulta falla, no puede pasar por activa ni acabar en «Restaurar».
        srv.system["com.android.egg"] = false
        conectar()
        for (orden in listOf("pm list packages -d", "pm list packages -s")) for (f in fallos) {
            srv.failing[orden] = f
            vm.loadInventory(); idle()
            assertNull(vm.state.value.inventory, "$orden $f"); assertNull(vm.state.value.plan)
            assertTrue(vm.state.value.message!!.startsWith("El TV no ha dado la lista"))
            srv.failing.clear()
        }
        vm.loadInventory(); idle()
        assertFalse(vm.state.value.inventory!!.single { it.pkg == "com.android.egg" }.enabled)
        vm.toggleSelected("com.android.egg"); assertTrue(vm.state.value.selected.isEmpty())
        assertTrue(cambios.isEmpty()); assertTrue(vm.pendingRestore("tv1").isEmpty())
    }

    @Test fun siFallaLaConsultaAlAplicarNoSeTocaNada() {
        conectar()
        for (orden in listOf("pm list packages -d", "pm list packages -s", "pm list packages -d com.android.egg")) for (f in fallos) {
            srv.system["com.android.egg"] = true
            vm.loadInventory(); idle(); planear("com.android.egg"); vm.toggleAccepted("com.android.egg"); vm.askApplyPlan()
            srv.system["com.android.egg"] = false // alguien la desactiva con el mando mientras se lee el plan
            // La del ejecutor es la última barrera: se prueba con la lista general dando un estado viejo.
            if (orden.endsWith("egg")) srv.failing["pm list packages -d"] = "" to 0
            srv.failing[orden] = f
            confirmar()
            assertTrue(vm.state.value.message!!.startsWith("No se ha"), "$orden $f: ${vm.state.value.message}")
            assertTrue(cambios.isEmpty(), "$orden $f"); assertTrue(store.data.value.tvHistory.isEmpty())
            srv.failing.clear()
        }
    }

    @Test fun loYaDesactivadoNoSeApuntaComoDeAllThis() {
        conectar(); vm.setTab(DevTab.Apps); until("apps") { vm.state.value.apps != null }; idle()
        srv.userDisabled += "org.videolan.vlc"
        vm.extras.askDisable("org.videolan.vlc"); confirmar()
        assertTrue(vm.state.value.message!!.contains("ya estaba desactivada"), vm.state.value.message)
        assertTrue(cambios.isEmpty()); assertTrue(vm.pendingRestore("tv1").isEmpty())
        // Y el filtro «Desactivadas» no finge una lista vacía.
        srv.failing["pm list packages -d"] = "" to 1
        vm.extras.setFilter(AppFilter.Disabled); idle()
        assertEquals(AppFilter.All, vm.extras.state.value.filter); assertTrue(vm.state.value.message!!.contains("no ha dado esa lista"))
    }

    @Test fun corteEnCadaConsultaPreviaNoCambiaNada() {
        for (orden in listOf("cmd package resolve-activity", "pm list packages -s", "pm list packages -d", "pm list packages -d com.android.egg")) {
            conectar(); inventario(); planear("com.android.egg"); vm.toggleAccepted("com.android.egg"); vm.askApplyPlan()
            val antes = srv.events.size
            srv.dropOn = orden
            vm.confirm()
            until("reconectar tras $orden") { srv.dropOn == null && srv.events.size > antes && vm.state.value.inventory != null && vm.job?.isActive != true }
            assertTrue(cambios.isEmpty(), orden); assertTrue(store.data.value.tvHistory.isEmpty(), orden)
            assertNull(vm.state.value.plan) // hay que volver a aceptar: el plan no se reintenta solo
        }
    }

    @Test fun siNoSePuedeApuntarNoSeTocaElTv() = kotlinx.coroutines.runBlocking {
        val c = AdbClient.connect("192.168.1.50", 5555, com.allthis.ios.adb.KeychainSigner("tv1")) {}
        val visto = mutableListOf<TvHistory>()
        val r = DebloatRunner(c, "tv1", { 1 }, null, {}, { visto += it; false }).disable("com.android.egg")
        assertNotNull(r.error); assertEquals(DebloatRunner.STARTED, visto.single().note); assertTrue(cambios.isEmpty())
        // Si AllThis se cerró justo después de apuntarlo, se ofrece restaurar.
        assertEquals(listOf("com.android.egg"), DebloatPlanner.pendingRestore(visto))
        val e = com.allthis.ios.adb.TvTuner(c, "tv1") { 1 }.apply(TvTweak.NoAnimations, emptyList()) { false }
        assertTrue(e!!.startsWith("No se ha cambiado nada")); assertTrue(cambios.isEmpty())
        c.close()
    }

    @Test fun ajustesConCopiaPreviaYVueltaExacta() {
        srv.global["window_animation_scale"] = "1.0"; srv.global["animator_duration_scale"] = "0.75"
        conectar(); inventario()
        vm.extras.askTweak(TvTweak.FastAnimations); assertTrue(cambios.isEmpty()); confirmar()
        assertEquals(setOf("0.5"), srv.global.values.toSet()); assertEquals(3, srv.global.size)
        // Un segundo cambio no pisa la copia del original.
        vm.extras.askTweak(TvTweak.NoAnimations); confirmar()
        assertEquals(listOf("1.0", null, "0.75"), listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale").map { k -> store.data.value.tvSettings.single { it.key == k }.before })
        // La copia está en el disco: sobrevive a cerrar la app.
        assertEquals(3, Store().data.value.tvSettings.size)
        vm.extras.restoreSettings(); idle()
        assertEquals(mapOf("window_animation_scale" to "1.0", "animator_duration_scale" to "0.75"), srv.global.toMap())
        assertTrue(store.data.value.tvSettings.isEmpty())
    }

    @Test fun ajusteRaroNoSeTocaYLaCopiaVaAntesDelCambio() {
        srv.global["window_animation_scale"] = "raro"
        conectar()
        vm.extras.askTweak(TvTweak.NoAnimations); confirmar()
        assertTrue(cambios.isEmpty()); assertTrue(store.data.value.tvSettings.isEmpty())
        srv.global.clear(); srv.dropOn = "settings put"
        vm.extras.askTweak(TvTweak.NoAnimations); vm.confirm()
        until("guardar la copia") { store.data.value.tvSettings.size == 3 }
    }

    // ---------- Archivos ----------

    @Test fun archivosVerTraerCrearRenombrarYBorrar() {
        srv.files["/sdcard/Download/foto.jpg"] = ByteArray(150_000) { (it % 251).toByte() }
        srv.files["/sdcard/Download/otra.jpg"] = ByteArray(3)
        conectar(); vm.setTab(DevTab.Files); until("leer") { vm.extras.state.value.files != null }; idle()
        assertEquals(listOf("/sdcard", "/storage/1A2B-3C4D"), vm.extras.state.value.roots)
        assertEquals(listOf("Android", "Download"), vm.extras.state.value.files!!.map { it.name })
        vm.extras.openDir("/sdcard/Download"); idle()
        val foto = vm.extras.state.value.files!!.single { it.name == "foto.jpg" }
        assertEquals(150_000L, foto.size)
        vm.extras.download(foto); until("traer") { FileIo.sharedBytes != null }
        assertContentEquals(srv.files["/sdcard/Download/foto.jpg"], FileIo.sharedBytes!!.second); idle()

        assertNotNull(vm.extras.rename(foto, "a/b"))
        assertNull(vm.extras.rename(foto, "OTRA.jpg")); idle()
        assertEquals(3, srv.files["/sdcard/Download/otra.jpg"]!!.size) // no se pisa
        assertTrue("/sdcard/Download/foto.jpg" in srv.files.keys)
        assertNull(vm.extras.rename(foto, "playa.jpg")); idle()
        assertTrue("/sdcard/Download/playa.jpg" in srv.files.keys)

        assertNotNull(vm.extras.makeDir("playa.jpg"))
        assertNull(vm.extras.makeDir("Cine")); idle()
        assertTrue("/sdcard/Download/Cine" in srv.dirs)
        srv.files["/sdcard/Download/Cine/peli.mkv"] = ByteArray(1)
        vm.extras.askDelete(vm.extras.state.value.files!!.single { it.name == "Cine" }); confirmar()
        assertTrue("/sdcard/Download/Cine" in srv.dirs); assertTrue(vm.state.value.message!!.contains("cosas dentro"))
        vm.extras.askDelete(vm.extras.state.value.files!!.single { it.name == "otra.jpg" })
        assertTrue("/sdcard/Download/otra.jpg" in srv.files.keys) // hasta confirmar, nada
        confirmar(); assertFalse("/sdcard/Download/otra.jpg" in srv.files.keys)
        assertTrue(srv.commands.none { it.startsWith("rm -r") })
    }

    @Test fun copiarYMoverEntreCarpetas() {
        val foto = ByteArray(9_000) { (it % 251).toByte() }
        srv.files["/sdcard/Download/foto.jpg"] = foto; srv.files["/sdcard/Download/otra.jpg"] = ByteArray(5)
        srv.files["/sdcard/Movies/otra.jpg"] = ByteArray(3)
        srv.dirs += listOf("/sdcard/Movies", "/storage/1A2B-3C4D")
        fun en(dir: String) { vm.extras.openDir(dir); idle() }
        fun elegir(n: String) = vm.extras.pick(vm.extras.state.value.files!!.single { it.name == n })
        fun parciales() = provisionales()
        conectar(); en("/sdcard/Download")
        // En la misma carpeta no hace nada; en las de Android tampoco.
        elegir("foto.jpg"); vm.extras.place(move = false); assertTrue(vm.state.value.message!!.contains("Ya está"))
        en("/sdcard/Android"); vm.extras.place(move = true); assertTrue(vm.state.value.message!!.contains("la usa Android"))
        assertTrue(srv.commands.none { it.startsWith("cp") || it.startsWith("mv") })
        // Copiar: el original sigue y el contenido es el mismo.
        en("/sdcard/Movies"); vm.extras.place(move = false); idle()
        assertContentEquals(foto, srv.files["/sdcard/Movies/foto.jpg"]); assertTrue("/sdcard/Download/foto.jpg" in srv.files.keys)
        assertNull(vm.extras.state.value.picked); assertTrue(parciales().isEmpty())
        // Ya existe algo con ese nombre: no se pisa.
        en("/sdcard/Download"); elegir("otra.jpg"); en("/sdcard/Movies"); vm.extras.place(move = true); idle()
        assertEquals(3, srv.files["/sdcard/Movies/otra.jpg"]!!.size); assertEquals(5, srv.files["/sdcard/Download/otra.jpg"]!!.size)
        // Sin sitio en el USB: el original sigue, no queda nada a medias y se dice.
        srv.diskFull = true; en("/storage/1A2B-3C4D"); vm.extras.place(move = true); idle()
        assertEquals(5, srv.files["/sdcard/Download/otra.jpg"]!!.size); assertTrue(srv.files.keys.none { it.startsWith("/storage/") })
        assertTrue(vm.state.value.message!!.contains("original sigue"))
        // Con sitio, se mueve; el original se borra lo último.
        srv.diskFull = false; vm.extras.place(move = true); idle()
        assertEquals(5, srv.files["/storage/1A2B-3C4D/otra.jpg"]!!.size); assertFalse("/sdcard/Download/otra.jpg" in srv.files.keys)
        assertEquals(TvCommands.removeFile("/sdcard/Download/otra.jpg").text, srv.commands.last { it.startsWith("rm") || it.startsWith("mv") })
        assertTrue(parciales().isEmpty()); assertTrue(vm.state.value.message!!.contains("Movido"))
    }

    /** Lo que deje a medias una copia: archivos y carpetas. */
    private fun provisionales() = (srv.files.keys + srv.dirs).filter { "allthis-parcial" in it }

    /** Otro proceso crea justo el provisional después de listar: no se usa, no se borra y no se toca el original. */
    @Test fun provisionalAjenoNoSeBorra() {
        for (mover in listOf(true, false)) {
            val foto = ByteArray(9_000) { 1 }; val ajeno = ByteArray(9_000) { 2 }
            if (!vm.state.value.connected) fotoHaciaMovies(foto)
            var suyo = ""
            srv.beforeShell = { c ->
                val ruta = c.substringAfterLast(' ')
                if (suyo.isEmpty() && "allthis-parcial" in ruta) {
                    if (c.startsWith("mkdir")) { srv.dirs += ruta; suyo = "$ruta/foto.jpg"; srv.files[suyo] = ajeno } else if (c.startsWith("cp")) { suyo = ruta; srv.files[suyo] = ajeno }
                }
            }
            vm.extras.place(move = mover); idle()
            assertTrue(suyo.isNotEmpty())
            assertContentEquals(ajeno, srv.files[suyo], "lo ajeno, mover=$mover")
            assertContentEquals(foto, srv.files["/sdcard/Download/foto.jpg"], "original, mover=$mover")
            assertFalse("/sdcard/Movies/foto.jpg" in srv.files.keys, "mover=$mover")
            assertTrue(vm.state.value.message!!.contains("original sigue"), vm.state.value.message)
        }
        assertEquals(2, srv.commands.filter { it.startsWith("mkdir") }.distinct().size, "un provisional distinto cada vez")
    }

    /** Después de poner el nombre, otro proceso cambia el destino por algo del mismo tamaño: el original no se borra. */
    @Test fun destinoSustituidoDespuesDeRenombrarNoBorraElOriginal() {
        val foto = ByteArray(9_000) { 1 }; val ajeno = ByteArray(9_000) { 2 }
        fotoHaciaMovies(foto)
        var renombrado = false
        srv.beforeShell = { if (renombrado) srv.files["/sdcard/Movies/foto.jpg"] = ajeno; if (it.startsWith("mv")) renombrado = true }
        vm.extras.place(move = true); idle()
        assertContentEquals(foto, srv.files["/sdcard/Download/foto.jpg"]); assertContentEquals(ajeno, srv.files["/sdcard/Movies/foto.jpg"])
        assertTrue(provisionales().isEmpty()); assertTrue(vm.state.value.message!!.contains("ha cambiado"), vm.state.value.message)
    }

    /** Aparece una carpeta con ese nombre: `mv` metería el archivo dentro; no se da por movido. */
    @Test fun destinoQueResultaSerCarpetaNoBorraElOriginal() {
        fotoHaciaMovies(ByteArray(4_096) { 1 }) // lo que ocupa una carpeta en el listado
        srv.beforeShell = { if (it.startsWith("mv")) srv.dirs += "/sdcard/Movies/foto.jpg" }
        vm.extras.place(move = true); idle()
        assertTrue("/sdcard/Download/foto.jpg" in srv.files.keys); assertTrue(vm.state.value.message!!.contains("original sigue"), vm.state.value.message)
    }

    /** Deja elegida la foto de Download y abierta la carpeta Movies. */
    private fun fotoHaciaMovies(foto: ByteArray) {
        srv.files["/sdcard/Download/foto.jpg"] = foto; srv.dirs += "/sdcard/Movies"
        conectar(); vm.extras.openDir("/sdcard/Download"); idle()
        vm.extras.pick(vm.extras.state.value.files!!.single { it.name == "foto.jpg" }); vm.extras.openDir("/sdcard/Movies"); idle()
    }

    /** Otra aplicación crea un archivo con el mismo nombre y tamaño justo antes de poner el nombre: ni se pisa ni se borra el original. */
    @Test fun destinoCreadoEntretantoNoSePisaNiBorraElOriginal() {
        for (mover in listOf(true, false)) {
            val foto = ByteArray(9_000) { 1 }; val ajeno = ByteArray(9_000) { 2 }
            if (!vm.state.value.connected) fotoHaciaMovies(foto) else {
                srv.files.remove("/sdcard/Movies/foto.jpg"); vm.extras.openDir("/sdcard/Movies"); idle()
            }
            srv.beforeShell = { if (it.startsWith("mv")) srv.files["/sdcard/Movies/foto.jpg"] = ajeno }
            vm.extras.place(move = mover); idle()
            assertContentEquals(foto, srv.files["/sdcard/Download/foto.jpg"], "original, mover=$mover")
            assertContentEquals(ajeno, srv.files["/sdcard/Movies/foto.jpg"], "lo ajeno, mover=$mover")
            assertTrue(provisionales().isEmpty(), "provisional, mover=$mover")
            assertTrue(vm.state.value.message!!.contains("original sigue"), vm.state.value.message)
            assertNotNull(vm.extras.state.value.picked, "se puede volver a intentar")
        }
    }

    /** El original cambia sin cambiar de tamaño mientras se copia: no se borra y la copia vieja no se queda con el nombre bueno. */
    @Test fun originalCambiadoDuranteLaCopiaNoSeBorra() {
        val nuevo = ByteArray(9_000) { 5 }
        fotoHaciaMovies(ByteArray(9_000) { 1 })
        var copiado = false
        srv.beforeShell = { if (copiado) srv.files["/sdcard/Download/foto.jpg"] = nuevo; if (it.startsWith("cp")) copiado = true }
        vm.extras.place(move = true); idle()
        assertContentEquals(nuevo, srv.files["/sdcard/Download/foto.jpg"])
        assertTrue(srv.files.keys.none { it.startsWith("/sdcard/Movies/") }, "${srv.files.keys}")
        assertTrue(vm.state.value.message!!.contains("ha cambiado"), vm.state.value.message)
    }

    /** Cambia después de compararlo, justo al poner el nombre: la copia queda, pero el original no se borra. */
    @Test fun originalCambiadoAlFinalNoSeBorra() {
        val nuevo = ByteArray(9_000) { 5 }
        fotoHaciaMovies(ByteArray(9_000) { 1 })
        srv.beforeShell = { if (it.startsWith("mv")) { srv.files["/sdcard/Download/foto.jpg"] = nuevo; srv.modified["/sdcard/Download/foto.jpg"] = 1_700_000_050 } }
        vm.extras.place(move = true); idle()
        assertContentEquals(nuevo, srv.files["/sdcard/Download/foto.jpg"])
        assertTrue(srv.commands.none { it == TvCommands.removeFile("/sdcard/Download/foto.jpg").text })
        assertTrue(vm.state.value.message!!.contains("ha cambiado"), vm.state.value.message)
    }

    /** Si el TV no puede comparar, se copia, se dice, y al mover el original se queda. */
    @Test fun sinPoderCompararNoSeBorraElOriginal() {
        srv.hasCmp = false
        fotoHaciaMovies(ByteArray(9_000) { 1 })
        vm.extras.place(move = true); idle()
        assertTrue("/sdcard/Download/foto.jpg" in srv.files.keys); assertTrue("/sdcard/Movies/foto.jpg" in srv.files.keys)
        assertTrue(vm.state.value.message!!.contains("no deja comparar"), vm.state.value.message)
    }

    @Test fun moverConCorteConservaElOriginal() {
        srv.files["/sdcard/Download/foto.jpg"] = ByteArray(9_000); srv.dirs += "/sdcard/Movies"
        conectar(); vm.extras.openDir("/sdcard/Download"); idle()
        vm.extras.pick(vm.extras.state.value.files!!.single { it.name == "foto.jpg" }); vm.extras.openDir("/sdcard/Movies"); idle()
        srv.dropOn = "cp"
        vm.extras.place(move = true); idle()
        assertEquals(9_000, srv.files["/sdcard/Download/foto.jpg"]!!.size)
        assertFalse("/sdcard/Movies/foto.jpg" in srv.files.keys, "a medias no puede llevar el nombre bueno")
        assertEquals(1, srv.commands.count { it.startsWith("cp") }, "no se repite la orden sola")
    }

    @Test fun tocarBorrarDatosYVaciarTemporales() {
        conectar(); vm.setTab(DevTab.Apps); until("apps") { vm.state.value.apps != null }; idle()
        vm.extras.tap(640, 360); idle()
        val orden = srv.commands.toList()
        assertTrue(orden.indexOf("input tap 640 360") in 0 until orden.lastIndexOf("exec:screencap -p"), "primero toca y después mira")
        assertFailsWith<IllegalArgumentException> { TvCommands.tap(-1, 5) }
        vm.extras.askClearData("org.videolan.vlc"); assertTrue(srv.commands.none { it.startsWith("pm clear") }); confirmar()
        assertEquals(1, srv.commands.count { it == "pm clear org.videolan.vlc" }); assertEquals("Datos borrados", vm.state.value.message)
        vm.extras.askTrimCaches(); assertTrue(srv.commands.none { it.startsWith("pm trim") }); confirmar()
        assertEquals(1, srv.commands.count { it.startsWith("pm trim-caches") })
        // El TV simulado no gana espacio: no se presume de haber liberado nada.
        assertTrue(vm.state.value.message!!.contains("Apenas"), vm.state.value.message)
    }

    @Test fun enviarNoPisaLoQueHabia() {
        val f = File(kotlin.io.path.createTempDirectory("envio").toFile(), "nota.txt").apply { writeText("nueva") }
        srv.files["/sdcard/Download/nota.txt"] = "vieja".toByteArray()
        conectar(); vm.sendFile(f.path); until("enviar") { vm.state.value.transfer?.done == true }; idle()
        assertEquals("vieja", String(srv.files["/sdcard/Download/nota.txt"]!!))
        assertEquals("nueva", String(srv.files["/sdcard/Download/nota-2.txt"]!!))
    }

    // ---------- Apps, permisos, grabación, mando ----------

    @Test fun aplicacionesPermisosYApk() {
        conectar(); vm.setTab(DevTab.Apps); until("apps") { vm.state.value.apps != null }; idle()
        vm.extras.setFilter(AppFilter.Running); idle()
        assertEquals(listOf("com.netflix.ninja"), vm.extras.visible(vm.state.value.visibleApps).map { it.pkg })
        assertEquals(3L * 1024 * 1024, vm.extras.state.value.sizes["com.netflix.ninja"]!!.total)
        vm.extras.openDetail("org.videolan.vlc"); idle()
        val cam = vm.extras.state.value.detail!!.permissions.single { it.short == "CAMERA" }
        assertFalse(cam.granted); assertEquals(2, vm.extras.state.value.detail!!.permissions.size)
        vm.extras.askPermission("org.videolan.vlc", cam); assertTrue(cambios.isEmpty()); confirmar()
        assertTrue(vm.extras.state.value.detail!!.permissions.single { it.short == "CAMERA" }.granted)

        vm.extras.askDisable("org.videolan.vlc"); confirmar()
        assertTrue("org.videolan.vlc" in srv.userDisabled); assertEquals(listOf("org.videolan.vlc"), vm.pendingRestore("tv1"))
        vm.askRestore(listOf("org.videolan.vlc")); confirmar(); assertTrue(srv.userDisabled.isEmpty())
        // Las del sistema no se pueden vaciar ni desactivar desde aquí.
        vm.extras.askClearData("com.android.systemui"); assertNull(vm.state.value.confirm)
        vm.extras.askDisable("com.android.systemui"); assertNull(vm.state.value.confirm)

        srv.files["/data/app/org.videolan.vlc-1/base.apk"] = byteArrayOf(1, 2, 3)
        vm.extras.extractApk("org.videolan.vlc"); until("apk") { FileIo.sharedBytes != null }; idle()
        assertEquals("org.videolan.vlc.apk", FileIo.sharedBytes!!.first)
        FileIo.sharedBytes = null
        srv.files["/data/app/org.videolan.vlc-1/split_config.es.apk"] = byteArrayOf(4)
        vm.extras.extractApk("org.videolan.vlc"); idle()
        until("las partes") { FileIo.sharedBytes != null }
        val (nombre, zip) = FileIo.sharedBytes!!
        assertEquals("org.videolan.vlc.apks", nombre)
        assertEquals(setOf("base.apk" to listOf<Byte>(1, 2, 3), "split_config.es.apk" to listOf<Byte>(4)), com.allthis.ios.data.Zip.entries(zip).map { it.name to com.allthis.ios.data.Zip.read(zip, it).toList() }.toSet())
    }

    @Test fun grabacionSeTraeYNoDejaRestos() {
        conectar()
        vm.extras.record(10); idle()
        assertEquals(5000, vm.extras.state.value.video!!.size)
        assertFalse(TvCommands.recordTemp in srv.files.keys)
        vm.extras.dropVideo(); srv.recordFails = true
        vm.extras.record(10); idle()
        assertNull(vm.extras.state.value.video); assertTrue(vm.state.value.message!!.contains("no permite grabar"))
    }

    // ---------- Equipos y reconexión ----------

    @Test fun editarFavoritoYOlvidarConCambiosPendientes() {
        vm.toggleFavorite(tv); assertTrue(store.data.value.tvDevices.single().favorite)
        assertNotNull(vm.editDevice(tv, "X", "8.8.8.8"))
        assertNull(vm.editDevice(tv, "Cocina", "192.168.1.51:5556"))
        assertEquals(Triple("Cocina", "192.168.1.51", 5556), store.data.value.tvDevices.single().let { Triple(it.alias, it.host, it.port) })
        store.update { it.copy(tvHistory = listOf(TvHistory("tv1", 1, "a.b", true, true)), tvSettings = listOf(TvSettingBackup("tv1", "window_animation_scale", "1"))) }
        assertEquals(2, vm.unrestored("tv1"))
    }

    /** El TV guardado ya no escucha en su puerto: hay que encontrarlo por su anuncio. */
    private fun elTvSeHaMovido(host: String, port: Int) {
        val cerrado = java.net.ServerSocket(0).use { it.localPort }
        AdbNet.redirect = { h, p -> "127.0.0.1" to (if (h == host && p == port) srv.port else cerrado) }
        store.update { it.copy(tvDevices = listOf(tv.copy(authorized = true, service = "adb-salon"))) }
    }

    @Test fun cambioDePuertoSeArreglaSolo() {
        elTvSeHaMovido("192.168.1.50", 41999)
        NetProbe.fakeBrowse = listOf(BonjourService("adb-salon", "_adb-tls-connect._tcp.", null, 41999, "192.168.1.50"))
        vm.connect(store.data.value.tvDevices.first()); until("reconectar") { vm.state.value.connected }
        assertEquals(41999, store.data.value.tvDevices.single().port)
    }

    @Test fun cambioDeIpSePregunta() {
        elTvSeHaMovido("192.168.1.77", 5555)
        NetProbe.fakeBrowse = listOf(BonjourService("adb-vecino", "_adb._tcp.", null, 5555, "192.168.1.80"), BonjourService("adb-salon", "_adb._tcp.", null, 5555, "192.168.1.77"))
        vm.connect(store.data.value.tvDevices.first()); until("preguntar") { vm.state.value.confirm is Confirm.Moved }
        assertEquals("192.168.1.50", store.data.value.tvDevices.single().host)
        assertEquals(LinkState.Error, vm.state.value.link); assertTrue(srv.events.isEmpty())
        vm.confirm(); until("conectar") { vm.state.value.connected }
        assertEquals("192.168.1.77", store.data.value.tvDevices.single().host)
    }

    @Test fun redMedidaYCopiasAntiguasCompatibles() {
        conectar(); vm.setTab(DevTab.Monitor); until("medir") { vm.state.value.monitor != null }; idle()
        val net = vm.state.value.monitor!!.net!!
        assertTrue(net.rx > 0 && net.tx > 0 && net.rx >= net.tx)
        // Un equipo guardado por la 0.15.0 (sin los campos nuevos) se sigue leyendo.
        val d = kotlinx.serialization.json.Json.decodeFromString(TvDevice.serializer(), """{"id":"x","alias":"A","host":"192.168.1.2"}""")
        assertFalse(d.favorite); assertEquals("", d.service); assertTrue(d.favApps.isEmpty())
    }
}
