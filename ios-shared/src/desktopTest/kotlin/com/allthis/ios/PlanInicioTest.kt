package com.allthis.ios

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.BackgroundRefresh
import com.allthis.ios.data.BackupMerge
import com.allthis.ios.data.BgRefreshState
import com.allthis.ios.data.BgScheduler
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.CoverMode
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.Links
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.PermAction
import com.allthis.ios.data.PermSnapshot
import com.allthis.ios.data.PermState
import com.allthis.ios.data.PermissionProbe
import com.allthis.ios.data.Permissions
import com.allthis.ios.data.PrivacyCoverLogic
import com.allthis.ios.data.QuickAccesses
import com.allthis.ios.data.ScreenCaptureState
import com.allthis.ios.data.ScreenGuard
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.TabNav
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.WidgetFeed
import com.allthis.ios.data.WidgetFolder
import com.allthis.ios.data.WidgetSettings
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.setPrivateScreen
import com.allthis.ios.data.setWidgetFolder
import com.allthis.ios.data.setWidgetOn
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Inicio y ajustes (plan 3.6, 10-dic): barra de pestañas, accesos, permisos, pantalla privada, widget y segundo plano. */
class PlanInicioTest {
    @get:Rule val rule = createComposeRule()

    private val lc = HostInfo(InstallMode.LIVECONTAINER, hostName = "LiveContainer", hostVersion = "3.8.0", bundleName = "AllThis.app",
        containerFolder = "ABCD-1234", iosVersion = "26.1", declared = setOf("NSLocationWhenInUseUsageDescription", "NSFaceIDUsageDescription"))
    private val direct = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-inicio").toFile().path)
        HostEnv.reset(); PermissionProbe.reset(); WidgetFolder.reset(); BgScheduler.reset()
        ScreenGuard.set(false); ScreenGuard.capture(false)
        Biometrics.available = "Face ID"; Biometrics.succeed = true; Biometrics.asked = 0
        NodeLock.lockAll()
        IncomingLinks.consume()
        Links.opened = null; Clipboard.text = null
    }

    @After fun recoger() {
        rule.waitForIdle()
        IncomingLinks.consume()
        HostEnv.reset()
        ScreenGuard.capture(false)
    }

    private fun esperar(tag: String) = rule.waitUntil(5000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun noEsta(tag: String) = rule.waitUntil(5000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }
    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
    private fun toggle(tag: String) { scrollTo(tag); rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag(tag))).performClick(); rule.waitForIdle() }

    // ───────────── 1. Barra de pestañas ─────────────

    @Test fun pestanasYPila() {
        val sage = HomeLayout.SAGE
        // Raíces de pestaña del tema y detalles.
        assertEquals(HomeLogic.TAB_HOME, TabNav.tabOf(sage, Screen.Home))
        assertEquals(HomeLogic.TAB_AGENDA, TabNav.tabOf(sage, Screen.Calendar))
        assertEquals(HomeLogic.TAB_MORE, TabNav.tabOf(sage, Screen.Settings))
        assertNull(TabNav.tabOf(sage, Screen.Notes), "Notas no es pestaña de Salvia")
        assertEquals(HomeLogic.TAB_NOTES, TabNav.tabOf(HomeLayout.TERRACOTTA, Screen.Notes))
        assertNull(TabNav.tabOf(sage, Screen.Permissions))
        // Visible solo en la raíz, sin teclado, sin sección protegida y sin la app bloqueada.
        assertTrue(TabNav.barVisible(sage, Screen.Calendar, false, false, false))
        assertFalse(TabNav.barVisible(sage, Screen.Calendar, true, false, false))
        assertFalse(TabNav.barVisible(sage, Screen.Calendar, false, true, false))
        assertFalse(TabNav.barVisible(sage, Screen.Calendar, false, false, true))
        assertFalse(TabNav.barVisible(sage, Screen.NoteEdit(null), false, false, false))
        // «Inicio» vacía la pila; las demás dejan el Inicio debajo; repetir no cambia nada.
        val hondo = listOf(Screen.Home, Screen.Settings, Screen.Permissions)
        assertEquals(listOf(Screen.Home), TabNav.select(hondo, HomeLogic.TAB_HOME))
        assertEquals(listOf(Screen.Home, Screen.Calendar), TabNav.select(hondo, HomeLogic.TAB_AGENDA))
        val enAgenda = listOf(Screen.Home, Screen.Calendar)
        assertTrue(TabNav.select(enAgenda, HomeLogic.TAB_AGENDA) === enAgenda)
        // Fundido solo entre raíces de pestaña.
        assertTrue(TabNav.isTabSwitch(sage, listOf(Screen.Home), enAgenda))
        assertTrue(TabNav.isTabSwitch(sage, enAgenda, listOf(Screen.Home, Screen.Settings)))
        assertFalse(TabNav.isTabSwitch(sage, enAgenda, enAgenda + Screen.Permissions))
        assertFalse(TabNav.isTabSwitch(sage, listOf(Screen.Home, Screen.Settings, Screen.Permissions), listOf(Screen.Home, Screen.Settings)))
    }

    @Test fun barraEnTodasLasPestanas() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        esperar("barra-inferior")
        rule.onNodeWithTag("pestana-home").assertIsSelected()
        rule.onNodeWithTag("pestana-agenda").performClick()
        rule.waitForIdle()
        // La barra sigue (una sola) y marca la pestaña nueva.
        assertEquals(1, rule.onAllNodesWithTag("barra-inferior").fetchSemanticsNodes().size)
        rule.onNodeWithTag("pestana-agenda").assertIsSelected()
        rule.onNodeWithTag("pestana-home").assertIsNotSelected()
        rule.onNodeWithTag("pestana-more").performClick()
        esperar("avisos")
        rule.onNodeWithTag("pestana-more").assertIsSelected()
        // De una pestaña a otra no se apilan: «Volver» lleva al Inicio, no a Agenda.
        rule.onAllNodesWithContentDescription("Volver").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        rule.onNodeWithTag("pestana-home").performClick()
        esperar("saludo")
        rule.onNodeWithTag("pestana-home").assertIsSelected()
        // Un detalle («¿Qué quieres añadir?» desde el «+») quita la barra; al volver, sale otra vez.
        rule.onNodeWithTag("barra-anadir").performClick()
        esperar("rapido-note")
        noEsta("barra-inferior")
        rule.onAllNodesWithContentDescription("Volver").onFirst().performClick()
        esperar("barra-inferior")
    }

    @Test fun inicioVaciaLaPilaDesdeUnEnlace() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        esperar("avisos")
        rule.runOnIdle { assertTrue(IncomingLinks.handle("allthis://hoy")) }
        esperar("saludo")
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithContentDescription("Volver").fetchSemanticsNodes().isEmpty(), "allthis://hoy deja solo el Inicio")
        rule.runOnIdle { IncomingLinks.handle("allthis://nuevo") }
        esperar("rapido-note")
    }

    @Test fun seccionProtegidaSinBarra() {
        Biometrics.succeed = false
        val store = Store().apply { setTheme("terracotta"); setNodeLocked("mind.notes", true) }
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        esperar("pestana-notes")
        rule.onNodeWithTag("pestana-notes").performClick()
        // Mientras pide Face ID, la barra no se ve (no se puede saltar a otra pestaña por encima del candado a medias).
        noEsta("barra-inferior")
    }

    // ───────────── 2. Accesos rápidos ─────────────

    @Test fun enlacesDeLosAccesosSegunElModo() {
        val nuevo = QuickAccesses.all.first { it.key == "nuevo" }
        assertEquals("allthis://nuevo", QuickAccesses.link(nuevo, direct, ""))
        val enLc = QuickAccesses.link(nuevo, lc, "")
        assertTrue(enLc.startsWith("livecontainer://livecontainer-launch?bundle-name=AllThis.app"), enLc)
        assertFalse(QuickAccesses.suggestPaste(lc, ""))
        assertTrue(QuickAccesses.suggestPaste(lc.copy(containerFolder = null), ""))
        assertFalse(QuickAccesses.suggestPaste(direct, ""))
        // Todos los enlaces se entienden (ninguno abre algo que no existe).
        QuickAccesses.all.forEach { a ->
            val p = IncomingLinks.parse(a.url)
            assertTrue(p is Incoming.Open, "${a.key}: $p")
            assertFalse(IosAvailability.screenFor(p) is Screen.Incoming, "${a.key} abre una pantalla")
        }
        assertEquals(Screen.QuickAdd, IosAvailability.screenFor(Incoming.Open(IncomingLinks.OPEN_QUICK_ADD)))
        assertEquals(Screen.Home, IosAvailability.screenFor(Incoming.Open(IncomingLinks.OPEN_HOME)))
        assertTrue(QuickAccesses.createSteps(lc).any { "LiveContainer" in it })
        assertTrue(QuickAccesses.placeSteps(com.allthis.ios.data.AccessPlace.BACK_TAP).any { "Tocar atrás" in it })
    }

    @Test fun tarjetaDeAccesos() {
        HostEnv.current = lc
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Shortcuts) }
        esperar("atajo-pantalla-inicio")
        rule.onNodeWithTag("acceso-copiar-hoy").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(Clipboard.text!!.startsWith("livecontainer://livecontainer-launch?"), Clipboard.text)
        rule.onNodeWithTag("accesos-crear-atajo").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("shortcuts://create-shortcut", Links.opened)
        rule.onNodeWithTag("acceso-sitio-control_center").performScrollTo().performClick()
        esperar("acceso-pasos")
    }

    // ───────────── 3. Centro de permisos ─────────────

    @Test fun filasDePermisos() {
        val s = PermSnapshot(notify = PermState.DENIED, timeSensitive = false, location = PermState.NOT_ASKED, camera = PermState.NOT_ASKED,
            microphone = PermState.GRANTED, speech = PermState.RESTRICTED, alarms = PermState.NOT_ASKED, biometrics = "Face ID")
        val rows = Permissions.rows(s, lc).associateBy { it.key }
        assertEquals(PermAction.OPEN_SETTINGS, rows.getValue("avisos").action)
        assertTrue("urgentes: desactivados" in rows.getValue("avisos").detail)
        assertTrue("› LiveContainer" in rows.getValue("avisos").detail)
        assertEquals(PermAction.REQUEST, rows.getValue("ubicacion").action)
        // LiveContainer no declara la cámara: no se pide (iOS cerraría la app) y se explica.
        assertEquals(PermAction.NONE, rows.getValue("camara").action)
        assertTrue("no declara" in rows.getValue("camara").detail)
        assertEquals(PermAction.NONE, rows.getValue("microfono").action)
        assertEquals(PermAction.NONE, rows.getValue("voz").action)
        assertEquals(PermState.UNAVAILABLE, rows.getValue("alarmas").state)
        // Fotos dice lo que hay: «Limpiar Fotos» sí necesita el permiso.
        assertEquals(PermState.NOT_ASKED, Permissions.rows(s.copy(photos = PermState.NOT_ASKED), direct).first { it.key == "fotos" }.state)
        for (k in listOf("contactos", "bluetooth", "siri")) assertEquals(PermState.NOT_NEEDED, rows.getValue(k).state)
        // Instalada directamente sí se puede pedir la cámara.
        assertEquals(PermAction.REQUEST, Permissions.rows(s, direct).first { it.key == "camara" }.action)
        assertTrue(Permissions.notes(lc).any { "cierra LiveContainer" in it })
        assertTrue(Permissions.liveContainerGuide().any { "Corregir notificaciones locales" in it && "Fix Local Notifications" in it })
    }

    @Test fun centroDePermisosNoVuelveAPedir() {
        HostEnv.current = lc
        PermissionProbe.snapshot = PermSnapshot(notify = PermState.DENIED, location = PermState.NOT_ASKED, camera = PermState.NOT_ASKED,
            microphone = PermState.NOT_ASKED, speech = PermState.NOT_ASKED)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Permissions) }
        rule.waitForIdle()
        rule.onNodeWithTag("permisos-lista").performScrollToNode(hasTestTag("permiso-ubicacion"))
        esperar("permiso-avisos")
        assertTrue(hay("permiso-ajustes-avisos"))
        assertFalse(hay("permiso-pedir-avisos"))
        assertFalse(hay("permiso-pedir-camara"))
        rule.onNodeWithTag("permiso-pedir-ubicacion").performClick()
        rule.waitForIdle()
        assertEquals(1, PermissionProbe.asked)
        // Ya decidido: desaparece «Pedir» y no se vuelve a preguntar.
        noEsta("permiso-pedir-ubicacion")
        assertEquals(1, PermissionProbe.asked)
        rule.onNodeWithTag("permisos-lista").performScrollToNode(hasTestTag("permisos-livecontainer"))
        esperar("permisos-livecontainer")
        rule.onNodeWithTag("permisos-lista").performScrollToNode(hasTestTag("permisos-abrir-ajustes"))
        rule.onNodeWithTag("permisos-abrir-ajustes").performClick()
        rule.waitForIdle()
        assertEquals("app-settings:", Links.opened)
    }

    // ───────────── 4. Pantalla privada ─────────────

    @Test fun pantallaPrivada() {
        assertEquals(CoverMode.OPAQUE, PrivacyCoverLogic.mode(true, false, false, true))
        assertEquals(CoverMode.NONE, PrivacyCoverLogic.mode(false, false, false, true))
        assertEquals(CoverMode.BLUR, PrivacyCoverLogic.mode(false, true, true, false))
        assertEquals(CoverMode.OPAQUE, PrivacyCoverLogic.mode(true, true, true, true))
        assertTrue("capturas" in PrivacyCoverLogic.HONEST)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        esperar("avisos")
        toggle("pantalla-privada")
        assertTrue(store.data.value.privateScreen)
        rule.waitUntil(5000) { ScreenGuard.on }
        assertFalse(ScreenGuard.covered)
        ScreenGuard.capture(true)
        assertTrue(ScreenGuard.covered)
        esperar("pantalla-privada-grabando")
        ScreenGuard.capture(false)
        assertFalse(ScreenGuard.covered)
        rule.runOnIdle { store.setPrivateScreen(false) }
        rule.waitUntil(5000) { !ScreenGuard.on }
        ScreenGuard.capture(true)
        assertFalse(ScreenGuard.covered, "apagada no tapa")
    }

    // ───────────── 5. Widget ─────────────

    private val ahora = LocalDateTime(2026, 12, 10, 9, 30)

    private fun datosWidget(): AppData {
        val hoy = ahora.date
        return AppData(
            tasks = listOf(
                TaskItem("t1", "Pagar la luz", hoy.toString(), createdAt = 0),
                TaskItem("t2", "Tarea de ejemplo", hoy.toString(), createdAt = 0, isDemo = true),
                TaskItem("t3", "Mañana", hoy.plus(1, DateTimeUnit.DAY).toString(), createdAt = 0),
            ),
            events = listOf(
                CountdownEvent("e1", "Viaje a Lisboa", hoy.toString(), hoy.plus(3, DateTimeUnit.DAY).toString()),
                CountdownEvent("e2", "Ejemplo", hoy.toString(), hoy.plus(1, DateTimeUnit.DAY).toString(), isDemo = true),
            ),
            shopping = listOf(ShoppingItem("s1", "Pan"), ShoppingItem("s2", "Leche", done = true)),
        )
    }

    @Test fun contenidoDelWidget() {
        val b = WidgetFeed.build(datosWidget(), ahora, direct)
        val j = Json.parseToJsonElement(b.text).jsonObject
        assertEquals("allthis://hoy", j["abrir"]!!.jsonPrimitive.content)
        assertEquals("allthis://nuevo", j["anadir"]!!.jsonPrimitive.content)
        val bloques = j["bloques"]!!.jsonArray.associateBy { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertEquals("1 tarea", bloques.getValue("hoy").jsonObject["valor"]!!.jsonPrimitive.content)
        assertTrue("Pagar la luz" in b.text)
        assertFalse("ejemplo" in b.text.lowercase(), "nunca datos de ejemplo")
        assertTrue("Viaje a Lisboa · en 3 días" in b.text)
        assertEquals("1 producto", bloques.getValue("compra").jsonObject["valor"]!!.jsonPrimitive.content)
        assertFalse("Pan" in b.text, "de la compra solo cuántos")
        // Con el bloqueo de AllThis: sin títulos. Sección protegida: fuera.
        val bloqueado = WidgetFeed.build(datosWidget().copy(lockOn = true), ahora, direct)
        assertFalse("Pagar la luz" in bloqueado.text); assertFalse("Lisboa" in bloqueado.text)
        val sinTareas = WidgetFeed.build(datosWidget().copy(lockedNodes = listOf("agenda.reminders")), ahora, direct)
        assertFalse("\"hoy\"" in sinTareas.text.substringAfter("bloques"))
        // La huella no depende de la hora de creación; en LiveContainer, los enlaces son de lanzamiento.
        assertEquals(b.hash, WidgetFeed.build(datosWidget(), LocalDateTime(2026, 12, 10, 9, 31), direct).hash)
        assertTrue(WidgetFeed.build(datosWidget(), ahora, lc).text.contains("livecontainer://livecontainer-launch"))
        assertTrue("FileManager.iCloud()" in WidgetFeed.script && "Script.setWidget" in WidgetFeed.script)
        assertFalse("http" in WidgetFeed.script.replace("allthis", ""), "el script no usa la red")
    }

    @Test fun escribirElWidget() {
        val store = Store()
        store.addTask("Pagar la luz", Format.today().toString())
        assertEquals("apagado", WidgetFeed.refresh(store, ahora, direct))
        store.setWidgetOn(true)
        assertEquals("sin-carpeta", WidgetFeed.refresh(store, ahora, direct))
        store.setWidgetFolder(com.allthis.ios.data.FolderPick("marca", "Scriptable"))
        assertEquals("escrito", WidgetFeed.refresh(store, ahora, direct))
        assertNotNull(WidgetFolder.written["marca/allthis-widget.json"])
        assertEquals("igual", WidgetFeed.refresh(store, ahora, direct))
        // Marcador caducado: se guarda el nuevo.
        WidgetFolder.renewTo = "marca2"
        assertEquals("escrito", WidgetFeed.refresh(store, ahora, direct, force = true))
        assertEquals("marca2", store.data.value.widget.folderBookmark)
        // Fallo: se guarda el motivo y se reintenta la próxima vez aunque no cambie nada.
        WidgetFolder.renewTo = null; WidgetFolder.failWith = "sin permiso"
        assertEquals("error", WidgetFeed.refresh(store, ahora, direct, force = true))
        assertEquals("sin permiso", store.data.value.widget.lastError)
        WidgetFolder.failWith = null
        assertEquals("escrito", WidgetFeed.refresh(store, ahora, direct))
        assertEquals("", store.data.value.widget.lastError)
    }

    @Test fun pantallaDelWidget() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Widget) }
        esperar("widget-nunca")
        toggle("widget-activar")
        assertTrue(store.data.value.widget.on)
        scrollTo("widget-elegir"); rule.onNodeWithTag("widget-elegir").performClick()
        rule.waitForIdle()
        assertEquals("Scriptable", store.data.value.widget.folderName)
        assertTrue(WidgetFolder.written.keys.any { it.endsWith("/allthis-widget.json") })
        scrollTo("widget-copiar-script"); rule.onNodeWithTag("widget-copiar-script").performClick()
        rule.waitForIdle()
        assertEquals(WidgetFeed.script, Clipboard.text)
    }

    // ───────────── 6. Segundo plano y copia ─────────────

    @Test fun segundoPlano() {
        assertEquals("livecontainer", BackgroundRefresh.canRegister(lc, listOf(BackgroundRefresh.ID), listOf("fetch")))
        assertEquals("sin-identificador", BackgroundRefresh.canRegister(direct, emptyList(), listOf("fetch")))
        assertEquals("sin-modo-fetch", BackgroundRefresh.canRegister(direct, listOf(BackgroundRefresh.ID), emptyList()))
        assertNull(BackgroundRefresh.canRegister(direct, listOf(BackgroundRefresh.ID), listOf("fetch")))
        assertTrue("LiveContainer" in BackgroundRefresh.status(lc, BgRefreshState(), false, "livecontainer"))
        assertTrue("simulador" in BackgroundRefresh.status(direct, BgRefreshState(), false, "simulador"))
        assertTrue("todavía" in BackgroundRefresh.status(direct, BgRefreshState(), true, null))
        // InstallModes: «segundo plano» solo cuenta como hecho si la tarea se registró.
        assertFalse("segundo-plano" in InstallModes.built)
        BgScheduler.isRegistered = true
        assertTrue("segundo-plano" in InstallModes.built)
        assertEquals(null, BgScheduler.schedule(5))
        // Un rato en segundo plano: corre lo enganchado, recalcula y pone al día el widget; lo cuenta sin datos personales.
        val store = Store()
        store.addTask("Llamar al banco", Format.today().toString())
        store.setWidgetOn(true); store.setWidgetFolder(com.allthis.ios.data.FolderPick("m", "Scriptable"))
        var visto: AppTrigger? = null
        val stop = AppTriggers.add("prueba-fondo") { _, t -> visto = t }
        try {
            var r = ""
            BackgroundRefresh.run(store, ahora) { r = it }
            assertEquals(AppTrigger.BACKGROUND, visto)
            assertTrue("avisos" in r && "widget=escrito" in r, r)
            assertFalse("banco" in r.lowercase())
            assertEquals(1, store.data.value.bgRefresh.runs)
        } finally { stop() }
    }

    @Test fun laCopiaNoLlevaLoDeEsteIphone() {
        val local = AppData()
        val copia = AppData(widget = WidgetSettings(on = true, folderBookmark = "otro-iphone"), bgRefresh = BgRefreshState(1, "x", 3))
        val r = BackupMerge.fill(local, copia)
        assertEquals(WidgetSettings(), r.data.widget)
        assertEquals(BgRefreshState(), r.data.bgRefresh)
    }
}
