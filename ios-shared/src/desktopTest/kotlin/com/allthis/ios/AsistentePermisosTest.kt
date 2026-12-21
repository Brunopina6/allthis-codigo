package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AlarmAuth
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.MotionAccess
import com.allthis.ios.data.MotionActivity
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.PermSnapshot
import com.allthis.ios.data.PermState
import com.allthis.ios.data.PermissionAsk
import com.allthis.ios.data.PermissionFeatures
import com.allthis.ios.data.PermissionGuideGate
import com.allthis.ios.data.PermissionManager
import com.allthis.ios.data.PermissionProbe
import com.allthis.ios.data.PhotoAccess
import com.allthis.ios.data.PhotoLibrary
import com.allthis.ios.data.Links
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.Store
import com.allthis.ios.data.disableAppleReminders
import com.allthis.ios.data.setAppleCalendar
import com.allthis.ios.data.setMotionTrips
import com.allthis.ios.data.setRealAlarms
import com.allthis.ios.data.setShotsAuto
import com.allthis.ios.data.SystemAlarms
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Asistente de permisos (fase 4): sale una vez por iPhone, pregunta de uno en uno y enseña el estado real. */
class AsistentePermisosTest {
    @get:Rule val rule = createComposeRule()

    private val direct = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())
    private val nada = PermSnapshot(PermState.NOT_ASKED, null, PermState.NOT_ASKED, null, PermState.NOT_ASKED, PermState.NOT_ASKED, PermState.NOT_ASKED,
        PermState.NOT_ASKED, PermState.NOT_ASKED, PermState.NOT_ASKED, PermState.NOT_ASKED, PermState.NOT_ASKED, "Face ID")

    private fun reset() {
        HostEnv.reset(); PermissionProbe.reset(); AppleCalendar.reset(); AppleReminders.reset(); MotionActivity.reset(); PhotoLibrary.reset(); SystemAlarms.reset()
        Notifier.granted = true; Notifier.permissionState = true; Notifier.resetReliable()
        Biometrics.appInForeground = true; TechLogDisk.reset(); PermissionGuideGate.forget()
    }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-asistente").toFile().path)
        reset()
    }

    @After fun despues() = reset()

    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private val lc = HostInfo(InstallMode.LIVECONTAINER, "LiveContainer", "3.8.0", iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet() - InstallModes.ALARMS_KEY, notifyFix = false)

    /** iOS como en el iPhone de Bruno: contesta con un error, sin enseñar la pregunta, y el permiso sigue sin decidir. */
    private fun sinPregunta() { HostEnv.current = lc; Notifier.permissionState = null; Notifier.permissionError = "UNErrorDomain 1" }

    private fun texto(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }

    private fun abrir(store: Store) { rule.setContent { AllThisIosApp(store, guide = true) }; rule.waitForIdle() }

    @Test fun ordenYSoloLoQueFalta() {
        assertEquals(PermissionManager.order, PermissionManager.pending(nada, direct).map { it.key })
        assertEquals(listOf("fotos"), PermissionManager.pending(PermSnapshot(notify = PermState.DENIED, photos = PermState.NOT_ASKED, location = PermState.GRANTED), direct).map { it.key })
        // Lo que no declara la app que se ejecuta no se pide: iOS la cerraría.
        assertFalse("camara" in PermissionManager.pending(nada, direct.copy(declared = direct.declared - "NSCameraUsageDescription")).map { it.key })
    }

    @Test fun cuandoToca() {
        assertTrue(PermissionManager.shouldGuide(AppData(), true, nada, direct))
        // Con datos que no se han podido leer no se decide nada.
        assertFalse(PermissionManager.shouldGuide(AppData(), false, nada, direct))
        assertFalse(PermissionManager.shouldGuide(AppData(permGuide = PermissionManager.GUIDE_VERSION), true, nada, direct))
        assertFalse(PermissionManager.shouldGuide(AppData(remindersOn = true), true, PermSnapshot(notify = PermState.GRANTED), direct))
    }

    @Test fun pideDeUnoEnUnoYEnsenaElEstadoReal() {
        val store = Store()
        abrir(store)
        rule.onNodeWithTag("asistente-avisos").assertIsDisplayed()
        assertEquals(0, SystemAlarms.asked + AppleCalendar.requests + AppleReminders.requests + PermissionProbe.asked + MotionActivity.requests)
        PhotoLibrary.grant = PhotoAccess.LIMITED
        AppleReminders.grantOnRequest = false
        PermissionProbe.snapshot = PermissionProbe.snapshot.copy(notify = PermState.GRANTED) // lo que iOS dirá tras aceptar
        rule.onNodeWithTag("asistente-continuar").performClick(); rule.waitForIdle()
        for (k in PermissionManager.order.drop(1)) {
            assertTrue(hay("asistente-$k"), "falta $k")
            rule.onNodeWithTag("asistente-lista").performScrollToNode(hasTestTag("asistente-$k"))
            rule.onNodeWithTag("asistente-continuar").performClick(); rule.waitForIdle()
            // Concedido con la función apagada: se ofrece en el mismo paso, sin encenderla por su cuenta.
            if (hay("asistente-activar")) {
                assertFalse(PermissionFeatures.of(k)!!.isOn(store.data.value))
                rule.onNodeWithTag("asistente-activar").performClick(); rule.waitForIdle()
                assertTrue(PermissionFeatures.of(k)!!.isOn(store.data.value), k)
            }
        }
        assertTrue(hay("asistente-final"))
        store.data.value.let { d ->
            assertTrue(d.realAlarmsOn && d.appleCalendarOn && d.motionTripsOn)
            // Recordatorios se denegó y Fotos quedó limitado: no se ofrecen.
            assertFalse(d.appleRemindersOn || d.shotsAutoCheck)
        }
        assertEquals(CalAccess.GRANTED, AppleCalendar.access)
        assertEquals(CalAccess.DENIED, AppleReminders.access)
        assertEquals(PhotoAccess.LIMITED, PhotoLibrary.access)
        assertEquals(MotionAccess.GRANTED, MotionActivity.access)
        // Lo denegado se enseña como denegado, con su salida.
        assertTrue(hay("asistente-ajustes"))
        // El permiso de avisos enciende también el interruptor de AllThis.
        assertTrue(store.data.value.remindersOn)
        rule.onNodeWithTag("asistente-lista").performScrollToNode(hasTestTag("asistente-terminar"))
        rule.onNodeWithTag("asistente-terminar").performClick(); rule.waitForIdle()
        assertFalse(hay("asistente-lista"))
        assertEquals(PermissionManager.GUIDE_VERSION, store.data.value.permGuide)
    }

    @Test fun ahoraNoNoPreguntaYNoVuelveASalir() {
        Notifier.permissionState = null
        val store = Store()
        abrir(store)
        repeat(PermissionManager.order.size) { rule.onNodeWithTag("asistente-saltar").performClick(); rule.waitForIdle() }
        assertTrue(hay("asistente-final"))
        assertEquals(0, SystemAlarms.asked + AppleCalendar.requests + AppleReminders.requests + PermissionProbe.asked + MotionActivity.requests)
        assertFalse(store.data.value.remindersOn)
        rule.onNodeWithTag("asistente-lista").performScrollToNode(hasTestTag("asistente-terminar"))
        rule.onNodeWithTag("asistente-terminar").performClick(); rule.waitForIdle()
        assertEquals(PermissionManager.GUIDE_VERSION, Store().data.value.permGuide)
    }

    @Test fun noSaleSiYaSeVio() {
        val store = Store().apply { update { it.copy(permGuide = PermissionManager.GUIDE_VERSION) } }
        abrir(store)
        assertFalse(hay("asistente-lista"))
    }

    // ───────────── Primera apertura (21-dic, ejecución 50818565362) ─────────────
    // iPhone 18 Pro Max con iOS 27.0 simulado: en la primera apertura el asistente no salió en 60 s (la app tardó 13 s en pasar a
    // activa) y en la segunda sí. Una app con escenas, como esta (SwiftUI), arranca en segundo plano (`applicationState`, documentación
    // de Apple): si el asistente se evalúa entonces, no sale, y no se volvía a mirar hasta una vuelta del segundo plano.

    private fun activa() { rule.runOnIdle { Biometrics.appInForeground = true; Biometrics.active?.invoke() }; rule.waitForIdle() }

    @Test fun saleCuandoLaAppPasaAActivaTrasArrancarDetras() {
        Biometrics.appInForeground = false
        abrir(Store())
        assertFalse(hay("asistente-lista"))
        // El motivo queda en el registro técnico, solo el código.
        assertTrue("asistente · detras" in TechLogDisk.read(), TechLogDisk.read())
        activa()
        assertTrue(hay("asistente-lista"))
        assertTrue("asistente · abre" in TechLogDisk.read(), TechLogDisk.read())
        assertEquals(1, rule.onAllNodesWithTag("asistente-lista").fetchSemanticsNodes().size)
        // Otra activación con el asistente delante (p. ej. tras la pregunta de iOS) no lo abre dos veces.
        activa()
        assertEquals(1, rule.onAllNodesWithTag("asistente-lista").fetchSemanticsNodes().size)
    }

    @Test fun siNoSePudoLeerElEntornoSeVuelveAMirarAlActivarse() {
        HostEnv.failures = 1
        abrir(Store())
        assertFalse(hay("asistente-lista"))
        assertTrue("asistente · sin-entorno" in TechLogDisk.read(), TechLogDisk.read())
        activa()
        assertTrue(hay("asistente-lista"))
    }

    // ───────────── Respuesta de iOS que llega tarde (revisión de Codex, 21-dic) ─────────────
    // La lectura de permisos contesta cuando iOS quiere. Si entretanto la app pasó detrás, se bloqueó o empezó otra evaluación,
    // esa respuesta ya no puede abrir el asistente.

    private fun abiertoSegunRegistro() = "asistente · abre" in TechLogDisk.read()

    @Test fun respuestaTardiaNoLoAbreSiLaAppPasoDetras() {
        PermissionProbe.hold = true
        abrir(Store())
        assertEquals(1, PermissionProbe.waiting)
        rule.runOnIdle { Biometrics.appInForeground = false; PermissionProbe.release() }
        rule.waitForIdle()
        assertFalse(hay("asistente-lista"))
        assertFalse(abiertoSegunRegistro(), TechLogDisk.read())
        assertTrue("asistente · detras" in TechLogDisk.read(), TechLogDisk.read())
        // Al volver a estar activa se mira de nuevo y entonces sí sale.
        PermissionProbe.hold = false
        activa()
        assertTrue(hay("asistente-lista"))
    }

    @Test fun respuestaTardiaNoLoAbreSiSeBloqueo() {
        PermissionProbe.hold = true
        val store = Store()
        abrir(store)
        assertEquals(1, PermissionProbe.waiting)
        // Se activa el bloqueo, la app sale y vuelve: queda cerrada hasta Face ID (Face ID no se toca: no se contesta).
        rule.runOnIdle { store.update { it.copy(lockOn = true) } }
        rule.waitForIdle()
        rule.runOnIdle { Biometrics.appInForeground = false; Biometrics.background?.invoke() }
        rule.waitForIdle()
        rule.runOnIdle { Biometrics.appInForeground = true; Biometrics.foreground?.invoke() }
        rule.waitForIdle()
        assertTrue("asistente · bloqueado" in TechLogDisk.read(), TechLogDisk.read())
        rule.runOnIdle { PermissionProbe.release(1) }
        rule.waitForIdle()
        assertFalse(abiertoSegunRegistro(), TechLogDisk.read())
    }

    @Test fun respuestaTardiaDeOtraEvaluacionNoLoAbre() {
        PermissionProbe.hold = true
        abrir(Store())
        activa() // otra evaluación: la primera respuesta ya no vale
        assertEquals(2, PermissionProbe.waiting)
        rule.runOnIdle { PermissionProbe.release(1) }
        rule.waitForIdle()
        assertFalse(hay("asistente-lista"))
        assertFalse(abiertoSegunRegistro(), TechLogDisk.read())
        // La de la evaluación vigente sí lo abre (y la pantalla del asistente lee los permisos sin esperar).
        rule.runOnIdle { PermissionProbe.hold = false; PermissionProbe.release() }
        rule.waitForIdle()
        assertTrue(abiertoSegunRegistro(), TechLogDisk.read())
        assertEquals(1, rule.onAllNodesWithTag("asistente-lista").fetchSemanticsNodes().size, TechLogDisk.read() + " espera=" + PermissionProbe.waiting)
    }

    @Test fun respuestaTardiaNoLoAbreSiYaSeVio() {
        PermissionProbe.hold = true
        val store = Store()
        abrir(store)
        rule.runOnIdle { store.update { it.copy(permGuide = PermissionManager.GUIDE_VERSION) }; PermissionProbe.release() }
        rule.waitForIdle()
        assertFalse(hay("asistente-lista"))
        assertFalse(abiertoSegunRegistro(), TechLogDisk.read())
    }

    @Test fun respuestaDeUnaEvaluacionAnteriorNoVale() {
        val a = PermissionGuideGate.begin()
        val b = PermissionGuideGate.begin()
        assertEquals("anticuado", PermissionGuideGate.after(a, AppData(), true, false, true, true, nada, direct))
        assertEquals(PermissionGuideGate.OPEN, PermissionGuideGate.after(b, AppData(), true, false, true, true, nada, direct))
        PermissionGuideGate.end(b)
        assertEquals("anticuado", PermissionGuideGate.after(b, AppData(), true, false, true, true, nada, direct))
        // Al llegar se vuelve a mirar todo: detrás, bloqueada, datos sin leer o ya visto.
        val c = PermissionGuideGate.begin()
        assertEquals("detras", PermissionGuideGate.after(c, AppData(), true, false, false, true, nada, direct))
        assertEquals("bloqueado", PermissionGuideGate.after(c, AppData(), true, true, true, true, nada, direct))
        assertEquals("ilegible", PermissionGuideGate.after(c, AppData(), false, false, true, true, nada, direct))
        assertEquals("visto", PermissionGuideGate.after(c, AppData(permGuide = PermissionManager.GUIDE_VERSION), true, false, true, true, nada, direct))
    }

    @Test fun activarseNoLoSacaSiYaSeVio() {
        val store = Store().apply { update { it.copy(permGuide = PermissionManager.GUIDE_VERSION) } }
        abrir(store)
        activa()
        assertFalse(hay("asistente-lista"))
    }

    // ───────────── Permiso concedido y función apagada (16-dic) ─────────────

    @Test fun alActualizarOfreceSoloLoApagadoConPermiso() {
        val d = AppData(permGuide = 1)
        val s = nada.copy(notify = PermState.GRANTED, calendar = PermState.GRANTED)
        // Ya contestó a los demás en la versión anterior: no se le repiten.
        // Los avisos se encienden solos con el permiso: no hay nada que ofrecer.
        assertEquals(listOf("calendario"), PermissionManager.steps(d, s, direct, auto = true))
        assertTrue(PermissionManager.shouldGuide(d, true, s, direct))
        assertFalse(PermissionManager.shouldGuide(d, true, nada, direct))
        // Lo que apagó o rechazó no se ofrece solo; si abre el asistente a propósito, sí.
        val no = d.copy(featuresOff = listOf("avisos", "calendario"))
        assertFalse(PermissionManager.shouldGuide(no, true, s, direct))
        assertTrue("avisos" in PermissionManager.steps(no, s, direct, auto = false))
    }

    @Test fun lasFuncionesApagadasSeOfrecenYSeEncienden() {
        val store = Store().apply { update { it.copy(permGuide = 1) } }
        PermissionProbe.snapshot = PermSnapshot(notify = PermState.GRANTED, calendar = PermState.GRANTED)
        AppleCalendar.access = CalAccess.GRANTED
        abrir(store)
        // Los avisos ya están encendidos sin tocar nada; el calendario se ofrece.
        assertTrue(Store().data.value.remindersOn)
        assertTrue(hay("asistente-calendario") && hay("asistente-apagada"))
        rule.onNodeWithTag("asistente-activar").performClick(); rule.waitForIdle()
        assertTrue(Store().data.value.appleCalendarOn)
        assertTrue(hay("asistente-final"))
        assertTrue("encendido" in texto("funcion-estado-avisos"))
    }

    @Test fun ahoraNoAUnaFuncionSeRespeta() {
        val store = Store().apply { update { it.copy(permGuide = 1) } }
        PermissionProbe.snapshot = PermSnapshot(notify = PermState.GRANTED, calendar = PermState.GRANTED)
        AppleCalendar.access = CalAccess.GRANTED
        abrir(store)
        rule.onNodeWithTag("asistente-saltar").performClick(); rule.waitForIdle()
        assertFalse(store.data.value.appleCalendarOn)
        assertEquals(listOf("calendario"), Store().data.value.featuresOff)
        // El resumen no lo esconde: dice que está apagado y deja cambiar de idea.
        assertTrue("apagado" in texto("funcion-estado-calendario"))
        rule.onNodeWithTag("asistente-lista").performScrollToNode(hasTestTag("funcion-activar-calendario"))
        rule.onNodeWithTag("funcion-activar-calendario").performClick(); rule.waitForIdle()
        assertTrue(store.data.value.appleCalendarOn)
        assertTrue(store.data.value.featuresOff.isEmpty())
    }

    @Test fun apagarAPropositoSeRecuerda() {
        val store = Store()
        store.setReminders(true); store.setReminders(false)
        store.setAppleCalendar(true); store.setAppleCalendar(false)
        store.setMotionTrips(false); store.setRealAlarms(false); store.setShotsAuto(false); store.disableAppleReminders()
        assertEquals(PermissionFeatures.all.map { it.key }.toSet(), Store().data.value.featuresOff.toSet())
        assertTrue("featuresOff" in com.allthis.ios.data.BackupMerge.never)
    }

    // ───────────── La pregunta de iOS no llega a salir (16-dic) ─────────────

    @Test fun diceLaCausaSegunLaInstalacion() {
        val off = PermissionAsk.notAsked("avisos", lc, "iOS ha respondido con un error (UNErrorDomain 1).")
        assertTrue("Corregir notificaciones locales" in off && "vuelve a abrirla" in off && "UNErrorDomain 1" in off)
        assertTrue("está activado" in PermissionAsk.notAsked("avisos", lc.copy(notifyFix = true)))
        assertTrue("Suele ser" in PermissionAsk.notAsked("avisos", lc.copy(notifyFix = null)))
        // En los demás permisos, y fuera de LiveContainer, no se culpa a ese ajuste.
        assertFalse("Corregir notificaciones" in PermissionAsk.notAsked("recordatorios", lc))
        assertFalse("LiveContainer" in PermissionAsk.notAsked("avisos", direct))
    }

    @Test fun pedirAvisosSinPreguntaLoExplicaJuntoAlBoton() {
        sinPregunta()
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Permissions) }; rule.waitForIdle()
        rule.onNodeWithTag("permisos-lista").performScrollToNode(hasTestTag("permiso-pedir-avisos"))
        rule.onNodeWithTag("permiso-pedir-avisos").performClick(); rule.waitForIdle()
        assertEquals("Sin pedir", texto("permiso-estado-avisos"))
        assertTrue("Corregir notificaciones locales" in texto("permiso-resultado-avisos"))
        // Dentro de la tarjeta de Avisos, no al final de la lista.
        rule.onNode(hasTestTag("permiso-resultado-avisos") and hasAnyAncestor(hasTestTag("permiso-avisos"))).assertExists()
        assertFalse(store.data.value.remindersOn)
        // Arreglado en LiveContainer, «Volver a intentarlo» funciona.
        HostEnv.current = lc.copy(notifyFix = true); Notifier.permissionError = null; Notifier.permissionState = true
        PermissionProbe.snapshot = PermissionProbe.snapshot.copy(notify = PermState.GRANTED)
        rule.onNodeWithTag("permiso-pedir-avisos").performClick(); rule.waitForIdle()
        assertEquals("Concedido", texto("permiso-estado-avisos"))
    }

    @Test fun asistenteNoPasaDeLargoSiNoSaleLaPregunta() {
        sinPregunta()
        val store = Store()
        abrir(store)
        rule.onNodeWithTag("asistente-continuar").performClick(); rule.waitForIdle()
        assertTrue(hay("asistente-avisos"))
        assertTrue("Corregir notificaciones locales" in texto("permiso-resultado-avisos"))
        assertFalse(store.data.value.remindersOn)
        // Se puede seguir; no cuenta como haber rechazado los avisos, y el resumen sigue diciendo el porqué.
        while (!hay("asistente-final")) { rule.onNodeWithTag("asistente-saltar").performClick(); rule.waitForIdle() }
        assertTrue(hay("permiso-resultado-avisos"))
        assertFalse("avisos" in store.data.value.featuresOff)
    }

    @Test fun mientrasIosNoContestaSeVeYSePuedeRepetir() {
        Notifier.silent = true; Notifier.permissionState = null
        val store = Store()
        abrir(store)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("asistente-continuar").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertTrue(hay("permiso-esperando-avisos"))
        assertFalse(hay("permiso-tarda-avisos"))
        rule.mainClock.advanceTimeBy(PermissionAsk.SLOW_MS + 500)
        assertTrue(hay("permiso-tarda-avisos"))
        rule.onNodeWithTag("asistente-lista").performScrollToNode(hasTestTag("asistente-continuar"))
        rule.onNodeWithTag("asistente-continuar").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(2, Notifier.asked)
        // La respuesta, aunque llegue tarde, vale.
        PermissionProbe.snapshot = PermissionProbe.snapshot.copy(notify = PermState.GRANTED)
        Notifier.permissionState = true
        rule.runOnUiThread { Notifier.reply() }
        rule.mainClock.advanceTimeBy(500)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(store.data.value.remindersOn)
        assertFalse(hay("permiso-esperando-avisos"))
    }

    @Test fun todosLosPermisosExplicanSiNoSaleLaPregunta() {
        HostEnv.current = direct
        // iOS contesta, pero sigue sin decidir.
        PermissionProbe.answer = PermState.NOT_ASKED
        val got = mutableMapOf<String, String>()
        for (k in listOf("ubicacion", "camara", "microfono", "voz")) PermissionAsk.ask(k, Store(), direct) { a, _ -> assertFalse(a.ok); got[k] = a.text }
        assertEquals(4, got.size)
        assertTrue(got.values.all { "sigue «Sin pedir»" in it })
        for (k in PermissionManager.order) assertTrue("Sin pedir" in PermissionAsk.answer(k, PermState.NOT_ASKED, null, direct).text, k)
    }

    // ───────────── Arreglarlo desde el editor ─────────────

    @Test fun elEditorActivaLosAvisosSinPerderLoEscrito() {
        // Apagados a propósito: el editor lo dice y deja encenderlos.
        val store = Store().apply { setReminders(false) }
        rule.setContent { AllThisIosApp(store, Screen.CountdownEdit(null)) }; rule.waitForIdle()
        rule.onNodeWithTag("evento-titulo").performTextInput("Viaje")
        rule.onNodeWithTag("avisos-activar-aqui").performScrollTo().performClick(); rule.waitForIdle()
        assertTrue(store.data.value.remindersOn)
        assertFalse(hay("avisos-apagados"))
        rule.onNodeWithText("Viaje").assertExists()
    }

    @Test fun elEditorMandaAAjustesSiIosLosDeniega() {
        Notifier.granted = false; Notifier.permissionState = false
        val store = Store().apply { setReminders(true) }
        rule.setContent { AllThisIosApp(store, Screen.CountdownEdit(null)) }; rule.waitForIdle()
        rule.onNodeWithTag("avisos-ajustes-aqui").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("app-settings:", Links.opened)
        assertFalse(hay("avisos-activar-aqui"))
    }
}
