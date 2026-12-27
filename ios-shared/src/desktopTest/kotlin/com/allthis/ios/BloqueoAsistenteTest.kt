package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.data.AiServer
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.Format
import com.allthis.ios.data.Http
import com.allthis.ios.data.LlmFile
import com.allthis.ios.data.LlmSpec
import com.allthis.ios.data.LocalAiModel
import com.allthis.ios.data.LocalLlmBridge
import com.allthis.ios.data.LocalLlmEngine
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.PermState
import com.allthis.ios.data.PermissionProbe
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Asistente, servidor propio, estudio de diseño, ciclo, captura del banco y equipos conservan lo escrito tras un bloqueo, sin enseñar lo protegido (27-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BloqueoAsistenteTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-asistente-b").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; limpia()
    }
    @After fun luego() = limpia()
    private fun limpia() { Http.handler = null; Http.slow = null; Http.log.clear(); LocalLlmBridge.engine = null; LocalAiModel.reset(); PermissionProbe.reset() }

    private fun con(f: (AppData) -> AppData = { it }) = Store().also { s -> s.update { f(it.copy(animationsOn = false, hapticsOn = false, lockOn = true, lockAfterSeconds = 0)) } }
    private fun en(s: Store, donde: Screen, alto: Float = 9000f, prueba: SkikoComposeUiTest.() -> Unit) = enUnHilo {
        runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { s.data.value.lockedNodes.forEach(NodeLock::unlock); setContent { EnHiloInterfaz { AllThisIosApp(s, donde) } }; waitForIdle(); prueba() }
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }
    private fun SkikoComposeUiTest.marcado(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ToggleableState] == ToggleableState.On
    private fun SkikoComposeUiTest.elegido(t: String) = onAllNodes(isSelected() and hasText(t)).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.chip(t: String) { onNode(hasText(t) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(tag: String, t: String) { onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.hasta(que: String, si: () -> Boolean) {
        val tope = System.currentTimeMillis() + 10_000
        while (true) { waitForIdle(); bombea(); mainClock.advanceTimeByFrame(); waitForIdle(); if (si()) return; if (System.currentTimeMillis() > tope) throw AssertionError("no llega: $que"); Thread.sleep(5) }
    }
    /** La prueba ocupa el hilo de Swing: aquí se le deja despachar lo que la app ha mandado al hilo principal. */
    private fun bombea() { val b = java.awt.Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop(); javax.swing.SwingUtilities.invokeLater { b.exit() }; b.enter() }
    private fun SkikoComposeUiTest.sale(entre: () -> Unit = {}) {
        Biometrics.succeed = false; runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(1, hay("bloqueo")); entre(); bombea(); waitForIdle()
        Biometrics.succeed = true; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo"))
    }

    // ───────────── Asistente ─────────────

    @Test fun organizarSigue() {
        val s = con()
        en(s, Screen.Assistant) {
            escribe("texto-organizar", "llamar al taller\ncomprar pilas"); sale(); assertEquals("llamar al taller\ncomprar pilas", escrito("texto-organizar"))
            toca("organizar"); toca("marcar-1"); toca("cambiar-tipo-0"); val tipo = texto("cambiar-tipo-0"); sale()
            assertEquals(1, hay("organizado-1")); assertTrue(marcado("marcar-0") && !marcado("marcar-1")); assertEquals(tipo, texto("cambiar-tipo-0")); assertTrue("1 asunto" in texto("guardar-organizado"))
            toca("guardar-organizado"); val dicho = texto("mensaje-asistente"); assertEquals("", escrito("texto-organizar")); sale(); assertEquals(dicho, texto("mensaje-asistente")); assertEquals(0, hay("organizado-0")); assertEquals(1, s.data.value.tasks.size + s.data.value.notes.size)
            chip("Preguntar"); escribe("pregunta", "taller"); sale(); assertEquals("taller", escrito("pregunta")); assertEquals(1, elegido("Preguntar"))
        }
    }

    /** Motor de mentira: contesta cuando la prueba lo dice. */
    private class Lento : LocalLlmEngine {
        var acaba: (() -> Unit)? = null; var trozo: ((String) -> Unit)? = null; private var hay = false
        override fun load(directory: String, done: (String?) -> Unit) { hay = true; done(null) }
        override fun generate(system: String, prompt: String, maxTokens: Int, onToken: (String) -> Unit, done: (String?) -> Unit) { trozo = onToken; acaba = { onToken("Vas bien de dinero."); done(null) } }
        override fun cancel() {}
        override fun unload() { hay = false }
        override fun isLoaded() = hay
    }
    private fun motor() = Lento().also { m ->
        LocalAiModel.reset(LlmSpec("prueba", "Modelo", "prueba/modelo", "abc", "Apache 2.0", listOf(LlmFile("config.json", 2, "x")))); File(LocalAiModel.dir()).mkdirs(); File(LocalAiModel.dir(), "config.json").writeText("{}"); LocalLlmBridge.engine = m; LocalAiModel.refresh()
    }

    /** El modelo se libera al taparse: se dice, y el texto sigue para volver a pedirlo. */
    @Test fun organizarConIaSeCorta() {
        val m = motor()
        en(con(), Screen.Assistant) {
            escribe("texto-organizar", "llamar al taller"); toca("organizar-ia"); hasta("que escriba") { m.acaba != null }; sale { m.acaba!!() }
            assertTrue("se detuvo" in texto("mensaje-asistente")); assertEquals("llamar al taller", escrito("texto-organizar")); assertEquals(0, hay("ia-escribiendo")); assertEquals(0, hay("organizado-0"))
            // Si iOS pide memoria también se corta. Lo que se organiza después con reglas no lleva ese aviso.
            m.acaba = null; toca("organizar-ia"); hasta("otra vez") { m.acaba != null }; runOnIdle { LocalAiModel.onMemoryWarning() }; waitForIdle(); assertTrue("se detuvo" in texto("mensaje-asistente")); chip("Organizar solo con reglas"); assertEquals(1, hay("organizado-0")); sale(); assertEquals(0, hay("mensaje-asistente"))
            m.acaba = null; toca("organizar-ia"); hasta("otra vez") { m.acaba != null }; toca("detener-ia"); sale(); assertEquals(0, hay("mensaje-asistente"), "detenida a propósito: no se avisa")
        }
    }

    /** Media respuesta no se enseña como si estuviera entera. */
    @Test fun respuestaCortadaPorElBloqueo() {
        val m = motor()
        en(con { it.copy(movements = listOf(Movement("m", 1250, false, "Comida", "", Format.today().toString(), 1))) }, Screen.Assistant) {
            chip("Mi día"); toca("resumir-ia"); hasta("que escriba") { m.trozo != null }; runOnIdle { m.trozo!!("Vas bien pero ") }; hasta("algo") { dice("Vas bien pero") > 0 }
            sale(); assertEquals(0, dice("Vas bien pero")); assertTrue("se detuvo" in texto("error-ia")); assertEquals(0, hay("detener-ia"))
        }
    }

    /** La respuesta sobre el día lleva gastos: con Finanzas otra vez protegida no se ve. */
    @Test fun respuestaConSeccionesCerradas() {
        val m = motor(); val hoy = Format.today().toString()
        en(con { it.copy(movements = listOf(Movement("m", 1250, false, "Comida", "", hoy, 1)), lockedNodes = listOf("finance.main")) }, Screen.Assistant) {
            chip("Mi día"); toca("resumir-ia"); hasta("que escriba") { m.acaba != null }; runOnIdle { m.acaba!!() }; hasta("la respuesta") { dice("Vas bien") > 0 }
            sale(); assertEquals(0, dice("Vas bien")); assertEquals(1, hay("respuesta-cerrada"))
            runOnIdle { NodeLock.unlock("finance.main") }; waitForIdle(); assertTrue(dice("Vas bien") > 0); assertEquals(0, hay("respuesta-cerrada"))
        }
    }

    // ───────────── Mi servidor ─────────────

    private val puesto = AiServer(true, "http://192.168.1.10:11434", "llama3.2")
    private fun contesta(t: String) { Http.handler = { _, _, _, _ -> 200 to """{"choices":[{"message":{"content":"$t"}}]}""".encodeToByteArray() } }

    @Test fun servidorSigue() {
        val s = con { it.copy(aiServer = puesto) }; contesta("Empieza por el taller."); var suelta: (() -> Unit)? = null; Http.slow = { suelta = it }
        en(s, Screen.Assistant) {
            chip("Mi servidor"); escribe("servidor-modelo", "otro"); escribe("servidor-pregunta", "¿Por dónde empiezo?"); toca("vista-previa-envio"); val cuerpo = texto("cuerpo-envio"); sale()
            assertEquals("otro", escrito("servidor-modelo")); assertEquals("¿Por dónde empiezo?", escrito("servidor-pregunta")); assertEquals(cuerpo, texto("cuerpo-envio"))
            toca("enviar-servidor"); sale { runOnIdle { suelta!!() } }; assertEquals("Empieza por el taller.", texto("respuesta-servidor")); assertEquals(1, Http.log.size); assertTrue("Enviar" in texto("enviar-servidor"))
            // Lo guardado por otro lado entra donde no se ha tocado.
            sale { runOnIdle { s.update { it.copy(aiServer = it.aiServer.copy(url = "http://192.168.1.20:1", model = "nuevo")) } } }; assertEquals("http://192.168.1.20:1", escrito("servidor-url")); assertEquals("otro", escrito("servidor-modelo"))
            escribe("servidor-url", "http://ana:secreta@192.168.1.5"); sale(); assertEquals("http://192.168.1.20:1", escrito("servidor-url"))
        }
    }

    @Test fun servidorAvisosYPestana() {
        val s = con { it.copy(aiServer = puesto) }
        en(s, Screen.Assistant) {
            chip("Mi servidor"); toca("vista-previa-envio"); val aviso = texto("error-servidor"); sale { runOnIdle { s.update { it.copy(aiServer = it.aiServer.copy(model = "nuevo")) } } }; assertEquals(aviso, texto("error-servidor")); assertEquals("nuevo", escrito("servidor-modelo"))
            escribe("servidor-pregunta", "Hola"); chip("Mi día"); chip("Mi servidor"); assertEquals("Hola", escrito("servidor-pregunta"))
        }
    }

    /** Con el resumen del día dentro, ni lo que se iba a enviar ni la respuesta se ven con la sección cerrada, y no se puede enviar sin volver a mirarlo. */
    @Test fun servidorConSeccionesCerradas() {
        contesta("Gastas poco."); val hoy = Format.today().toString()
        en(con { it.copy(aiServer = puesto, movements = listOf(Movement("m", 1250, false, "Comida", "", hoy, 1)), lockedNodes = listOf("finance.main")) }, Screen.Assistant) {
            chip("Mi servidor"); escribe("servidor-pregunta", "¿Qué tal?"); toca("incluir-resumen"); toca("vista-previa-envio"); assertTrue("12,50" in texto("cuerpo-envio"))
            sale(); assertTrue(marcado("incluir-resumen")); assertEquals(0, hay("cuerpo-envio")); assertEquals(0, hay("enviar-servidor")); assertEquals(0, dice("12,50")); toca("vista-previa-envio"); assertTrue("12,50" !in texto("cuerpo-envio"))
            runOnIdle { NodeLock.unlock("finance.main") }; waitForIdle(); assertEquals(0, hay("cuerpo-envio")); toca("vista-previa-envio"); toca("enviar-servidor"); assertEquals(1, hay("respuesta-servidor"))
            sale(); assertEquals(0, hay("respuesta-servidor")); assertEquals(1, hay("respuesta-cerrada")); runOnIdle { NodeLock.unlock("finance.main") }; waitForIdle(); assertEquals(1, hay("respuesta-servidor"))
        }
    }

    /** Enviado y con la vista previa ya retirada: se sigue diciendo que se espera. */
    @Test fun servidorEsperando() {
        contesta("Ya."); var suelta: (() -> Unit)? = null; Http.slow = { suelta = it }
        en(con { it.copy(aiServer = puesto, lockedNodes = listOf("finance.main")) }, Screen.Assistant) {
            chip("Mi servidor"); escribe("servidor-pregunta", "Hola"); toca("vista-previa-envio"); toca("enviar-servidor"); sale(); assertEquals(1, hay("servidor-esperando")); runOnIdle { suelta!!() }; waitForIdle()
            assertEquals(0, hay("servidor-esperando")); assertEquals("Ya.", texto("respuesta-servidor"), "sin el resumen del día no depende de las secciones")
        }
    }

    // ───────────── Estudio de diseño ─────────────

    @Test fun disenosSiguen() {
        en(con(), Screen.Designs) {
            toca("diseno-crear"); toca("diseno-tamano-propio"); escribe("diseno-propio-ancho", "3"); escribe("diseno-propio-alto", "500"); toca("diseno-crear-ok"); assertEquals(1, hay("diseno-tamano-problema")); sale()
            assertEquals("3", escrito("diseno-propio-ancho")); assertEquals("500", escrito("diseno-propio-alto")); assertEquals(1, hay("diseno-tamano-problema"))
        }
        val p = DesignProjects.create("Cartel", 300, 300).getOrThrow()
        en(con(), Screen.Designs) {
            hasta("la lista") { hay("diseno-renombrar-${p.id}") == 1 }
            toca("diseno-renombrar-${p.id}"); escribe("diseno-nombre", "Cartel de la feria"); sale(); assertEquals("Cartel de la feria", escrito("diseno-nombre")); toca("diseno-nombre-ok"); hasta("el nombre") { dice("Cartel de la feria") > 0 }; sale(); assertEquals(0, hay("diseno-nombre"))
        }
    }

    @Test fun plantillasYEstiloSiguen() {
        en(con(), Screen.DesignTemplates) {
            escribe("plantillas-buscar", "receta"); sale(); assertEquals("receta", escrito("plantillas-buscar")); escribe("plantillas-buscar", ""); toca("plantillas-favoritas"); sale(); assertEquals(1, hay("plantillas-vacio")); toca("plantillas-todas")
            toca("plantilla-${com.allthis.ios.data.DesignTemplates.all.first { it.count > 1 }.id}"); toca("plantilla-pagina-siguiente"); val pagina = texto("plantilla-pagina"); val otro = com.allthis.ios.data.Designs.palettes.last().first; val color = "plantilla-color-${com.allthis.ios.data.DesignTemplates.plain(otro).replace(' ', '-')}"; toca(color); sale()
            assertEquals(pagina, texto("plantilla-pagina")); assertEquals(true, onNodeWithTag(color).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
        }
        en(con(), Screen.DesignKit) { toca("mi-estilo-color-anadir"); escribe("mi-estilo-codigo", "#3F6"); sale(); assertEquals("#3F6", escrito("mi-estilo-codigo")) }
    }

    private fun SkikoComposeUiTest.puesta(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true

    /** Si las zonas han cambiado con el editor tapado, no se queda mandando sobre otra. */
    @Test fun zonaElegidaQueYaNoEs() {
        val z = listOf(0.2f, 0.4f, 0.6f).map { com.allthis.ios.data.PhotoZone(com.allthis.ios.data.ZoneKind.entries.first(), exposure = it) }; val nuevo = com.allthis.ios.data.PhotoProjects.create(FotoFicticia.archivo(), "Zonas", 1000).getOrThrow()
        fun pon(l: List<com.allthis.ios.data.PhotoZone>) { val p = com.allthis.ios.data.PhotoProjects.load(nuevo.id).project!!; com.allthis.ios.data.PhotoProjects.save(p.copy(history = p.history.push(p.history.current.copy(zones = l)))).getOrThrow() }
        pon(z)
        en(con(), Screen.PhotoProject(nuevo.id)) {
            toca("editor-grupo-zonas"); toca("editor-zona-2"); assertTrue(puesta("editor-zona-2")); sale(); assertTrue(puesta("editor-zona-2")); sale { pon(z.drop(1)) }; assertTrue(puesta("editor-zona-0"))
        }
    }

    /** Los editores vuelven a la pestaña y el objeto en que se estaba. */
    @Test fun editoresSiguenDondeEstaban() {
        val f = com.allthis.ios.data.PhotoProjects.create(FotoFicticia.archivo(), "Ficticia", 1000).getOrThrow()
        en(con(), Screen.PhotoProject(f.id)) { toca("editor-grupo-zonas"); assertTrue(puesta("editor-grupo-zonas")); sale(); assertTrue(puesta("editor-grupo-zonas")); toca("editor-grupo-exportar"); sale(); assertTrue(puesta("editor-grupo-exportar"))
            toca("editor-grupo-color"); toca("editor-color-split"); sale(); assertTrue(puesta("editor-color-split")); toca("editor-grupo-efectos"); toca("editor-efecto-vignette"); sale(); assertTrue(puesta("editor-efecto-vignette")) }
        val d = DesignProjects.create("Cartel", 300, 300).getOrThrow()
        en(con(), Screen.Design(d.id)) { toca("diseno-forma-${com.allthis.ios.data.DesignShape.entries.first().name.lowercase()}"); val quien = texto("diseno-elegido"); assertTrue(puesta("editor-grupo-objeto")); sale(); assertTrue(puesta("editor-grupo-objeto")); assertEquals(quien, texto("diseno-elegido"))
            toca("diseno-h-place"); sale(); assertTrue(puesta("diseno-h-place")) }
    }

    // ───────────── Ciclo ─────────────

    @Test fun cicloSigue() {
        val s = con()
        en(s, Screen.Cycle) {
            toca("ciclo-asistente-3"); toca("ciclo-asistente-siguiente"); toca("ciclo-asistente-ciclo-mas"); sale(); assertEquals(1, hay("ciclo-asistente-siguiente-2")); toca("ciclo-asistente-siguiente-2"); toca("ciclo-asistente-regla-mas"); sale(); toca("ciclo-asistente-empezar")
            assertEquals(29 to 6, s.data.value.cycleTypical to s.data.value.cyclePeriodTypical); assertEquals(1, s.data.value.records.size, "con el día elegido")
        }
        val t = con { it.copy(cycleSetupSkipped = true, records = emptyList()) }
        en(t, Screen.Cycle) { toca("ciclo-empezo-otro"); sale(); assertEquals(1, hay("ciclo-empezo-otro-guardar")); toca("ciclo-empezo-otro-guardar"); assertEquals(1, hay("ciclo-apuntado")); sale(); assertEquals(1, t.data.value.records.size); assertEquals(0, hay("ciclo-deshacer"), "no se deshace encima de lo que se haya cambiado en otro sitio") }
    }

    // ───────────── Captura del banco ─────────────

    @Test fun capturaSigue() {
        val s = con()
        en(s, Screen.BankCapture) {
            escribe("captura-atajo-enlace", "https://www.icloud.com/shortcuts/a medio"); chip("Kutxabank"); sale(); assertEquals("https://www.icloud.com/shortcuts/a medio", escrito("captura-atajo-enlace")); assertEquals(1, elegido("Kutxabank"))
            toca("captura-a-mano"); assertEquals(0, hay("captura-pasos")); toca("captura-atajo-guardar"); val dicho = texto("captura-mensaje"); sale(); assertEquals(0, hay("captura-pasos")); assertEquals(dicho, texto("captura-mensaje"))
            escribe("captura-atajo-enlace", "https://ana:secreta@ejemplo.org"); sale(); assertEquals("", escrito("captura-atajo-enlace"))
            val otro = "https://www.icloud.com/shortcuts/0123456789abcdef0123456789abcdef"; sale { runOnIdle { s.update { it.copy(capture = it.capture.copy(shortcutLink = otro)) } } }; assertEquals(otro, escrito("captura-atajo-enlace"))
            // El permiso de Recordatorios se vuelve a preguntar: no se da por aceptado.
            toca("captura-buzon-preparar"); assertEquals(1, hay("captura-buzon-seguir")); sale(); assertEquals(0, hay("captura-buzon-seguir"))
        }
    }

    // ───────────── Equipos ─────────────

    @Test fun equiposSiguen() {
        val s = con { it.copy(tvDevices = listOf(TvDevice("a", "Salón", "192.168.1.50"))) }
        en(s, Screen.DeviceTools) {
            escribe("devtools-alias", "Dormitorio"); escribe("devtools-ip", "8.8.8.8"); toca("devtools-guardar"); assertEquals(1, hay("devtools-error-ip")); toca("mas-Salón"); toca("editar-Salón"); escribe("editar-nombre", "Salón grande"); sale()
            assertEquals("Dormitorio", escrito("devtools-alias")); assertEquals("8.8.8.8", escrito("devtools-ip")); assertEquals(1, hay("devtools-error-ip")); assertEquals("Salón grande", escrito("editar-nombre")); toca("editar-guardar"); assertEquals("Salón grande", s.data.value.tvDevices.single().alias); assertEquals(0, hay("editar-nombre"))
            toca("editar-Salón grande"); escribe("editar-ip", "8.8.8.8"); toca("editar-guardar"); val motivo = dice("red local"); assertTrue(motivo > 1); sale(); assertEquals("8.8.8.8", escrito("editar-ip")); assertEquals(motivo, dice("red local"))
            escribe("editar-ip", "http://ana:secreta@192.168.1.9"); sale(); assertEquals("192.168.1.50:5555", escrito("editar-ip")); toca("editar-guardar")
            escribe("devtools-ip", "http://ana:secreta@192.168.1.9"); sale(); assertEquals("", escrito("devtools-ip")); assertEquals("Dormitorio", escrito("devtools-alias"))
        }
    }

    /** Con la tarjeta fuera de la vista al bloquearse. */
    @Test fun equipoAMediasFueraDeLaVista() {
        en(con { it.copy(tvDevices = (1..8).map { n -> TvDevice("$n", "TV $n", "192.168.1.5$n") }) }, Screen.DeviceTools, 700f) {
            fun baja(tag: String) { onNodeWithTag("devtools-lista").performScrollToNode(androidx.compose.ui.test.hasTestTag(tag)); waitForIdle() }
            baja("devtools-alias")
            // Sin el foco: un campo con foco no sale de la composición aunque se baje la lista.
            onNodeWithTag("devtools-alias").performSemanticsAction(SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("Dormitorio")) }; waitForIdle()
             toca("devtools-guardar"); assertEquals(1, hay("devtools-error-ip")); baja("devtools-red"); assertEquals(0, hay("devtools-error-ip")); sale(); baja("devtools-error-ip"); assertEquals("Dormitorio", escrito("devtools-alias"))
        }
    }

    // ───────────── Accesos y permisos ─────────────

    @Test fun accesosSiguen() {
        en(con(), Screen.Shortcuts, 20_000f) {
            val sitio = "acceso-sitio-${com.allthis.ios.data.AccessPlace.entries.first().name.lowercase()}"; toca(sitio); val pasos = hay("acceso-pasos"); toca("acceso-copiar-hoy"); val dicho = texto("accesos-mensaje"); sale()
            assertEquals(1, pasos); assertEquals(1, hay("acceso-pasos")); assertEquals(dicho, texto("accesos-mensaje"))
        }
    }

    @Test fun permisosSiguen() {
        en(con(), Screen.Permissions) {
            val pedir = "permiso-pedir-ubicacion"; PermissionProbe.answer = PermState.DENIED; toca(pedir); val r = "permiso-resultado-ubicacion"; assertEquals(1, hay(r)); sale(); assertEquals(1, hay(r))
            // Se cambia en Ajustes del iPhone: lo contestado antes ya no se enseña.
            sale { PermissionProbe.snapshot = PermissionProbe.snapshot.copy(location = PermState.GRANTED) }; assertEquals(0, hay(r)); assertEquals("Concedido", texto("permiso-estado-ubicacion"))
        }
        // Con la pregunta de iOS sin contestar no se ofrece otra; contestada, sí, aunque la respuesta no llegara a esta pantalla.
        PermissionProbe.reset()
        en(con(), Screen.Permissions) {
            val otra = "permiso-pedir-camara"; assertEquals(1, hay(otra)); PermissionProbe.answer = PermState.NOT_ASKED; PermissionProbe.hold = true; toca("permiso-pedir-ubicacion"); assertEquals(0, hay(otra))
            PermissionProbe.hold = false; sale(); assertEquals(0, hay(otra)); sale { PermissionProbe.snapshot = PermissionProbe.snapshot.copy(location = PermState.GRANTED) }; assertEquals(1, hay(otra))
        }
    }
}
