package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.AutoBackupKeys
import com.allthis.ios.data.AutoBackupRunner
import com.allthis.ios.data.BackupFolder
import com.allthis.ios.data.BackupTarget
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.ReceivedFile
import com.allthis.ios.data.PhotoAccess
import com.allthis.ios.data.PhotoLibrary
import com.allthis.ios.data.PhotoMeta
import com.allthis.ios.data.Rec
import com.allthis.ios.data.SharedIntake
import com.allthis.ios.data.ShotInbox
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.Transcripts
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.VoiceImport
import com.allthis.ios.data.setNodeLocked
import kotlinx.coroutines.async
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/** La bandeja, lo que llega de fuera, las capturas y la grabadora no pierden lo escrito con un bloqueo ni ofrecen otra vez lo que ya se hizo (26-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, kotlin.time.ExperimentalTime::class)
class BloqueoBandejaTest {
    private lateinit var dir: File
    @Before fun antes() = limpio()
    @After fun luego() {
        Format.clock = kotlin.time.Clock.System; UndoCenter.reset(); Biometrics.succeed = true; Ocr.release(); Ocr.hold = false; Ocr.answer = null; Location.later = null; Location.fake = null
        Device.slowMic = null; Device.slowTranscribe = null; Device.slowPhotos = null; Device.transcript = "hola mundo"; Device.recording = false; Device.photos = emptyList(); Device.pickedPdfs = emptyList(); Device.pageCounts = emptyMap()
        Device.interrupted = false; Device.sharedMany = emptyList(); com.allthis.ios.data.LocalFiles.failWrites = false; AppDisk.beforeRead = null; FileIo.beforeRead = null; BackupFolder.beforeFetch = null; BackupFolder.reset(); PhotoLibrary.slowExport = null; PhotoLibrary.library = emptyList(); PhotoLibrary.access = PhotoAccess.NOT_ASKED; ShotInbox.set(emptyList())
        FileIo.slowPick = null; FileIo.picked = emptyList(); AutoBackupKeys.forget()
    }
    private fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-bandeja").toFile(); System.setProperty("allthis.ios.dir", dir.path)
        Transcripts.reset(); UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; Device.deleted.clear(); Device.created.clear()
    }
    private fun con(vararg r: Rec) = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false, lockOn = true, lockAfterSeconds = 0, records = r.toList()) } }
    private fun en(s: Store, inicio: Screen, alto: Float = 6000f, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.cambia(tag: String) { onNode(isToggleable() and hasAnyAncestor(hasTestTag(tag))).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pulsa(t: String) { onNodeWithText(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.siguen(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> assertEquals(1, hay(tag), "no está $tag"); assertEquals(t, escrito(tag), tag) }
    private fun SkikoComposeUiTest.hasta(que: String, si: () -> Boolean) = runCatching { waitUntil(timeoutMillis = 10_000) { si() } }.getOrElse { throw AssertionError("no llega: $que") }.also { waitForIdle() }
    /** Se sale de AllThis, se bloquea, pasa [entre] y se vuelve a entrar con Face ID. */
    private fun SkikoComposeUiTest.sale(entre: () -> Unit = {}) {
        Biometrics.succeed = false; runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(1, hay("bloqueo")); entre(); waitForIdle()
        Biometrics.succeed = true; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo"))
    }
    private fun Store.bandeja() = data.value.records.filter { it.kind == "inbox" }
    private fun Store.voces() = data.value.files.filter { it.kind == FileKind.VOICE }
    private val bandeja = Screen.Records("mind.inbox")

    // ───────────── Bandeja y dictado ─────────────

    @Test fun loQueSeApuntaEnLaBandeja() {
        val s = con()
        en(s, bandeja) {
            escribe("bandeja-texto" to "pan\nleche"); cambia("bandeja-separar"); assertEquals(1, dice("Se guardará 1 asunto")); sale(); siguen("bandeja-texto" to "pan\nleche"); assertEquals(1, dice("Se guardará 1 asunto"))
            toca("bandeja-apuntar"); assertEquals(1, s.bandeja().size); assertEquals("Apuntado en la bandeja.", texto("bandeja-mensaje")); sale(); siguen("bandeja-texto" to "")
        }
    }

    /** Con la lista movida, la tarjeta de arriba no está a la vista cuando se bloquea. */
    @Test fun laBandejaConLaListaMovida() {
        val s = con(*Array(30) { Rec(id = "a$it", kind = "inbox", title = "Apunte $it") })
        en(s, bandeja, alto = 700f) {
            escribe("bandeja-texto" to "pan"); onNodeWithTag("lista-registros").performScrollToNode(androidx.compose.ui.test.hasText("Apunte 25")); waitForIdle(); sale()
            onNodeWithTag("lista-registros").performScrollToNode(hasTestTag("bandeja-texto")); waitForIdle(); siguen("bandeja-texto" to "pan")
        }
    }

    /** Lo mismo sin el teclado puesto: un campo con el teclado se queda montado aunque no se vea. Y lo buscado en la lista sigue. */
    @Test fun laBandejaMovidaSinTeclado() {
        val s = con(*Array(30) { Rec(id = "a$it", kind = "inbox", title = "Apunte $it") }); val separar = isToggleable() and hasAnyAncestor(hasTestTag("bandeja-separar"))
        en(s, bandeja, alto = 700f) {
            assertEquals(androidx.compose.ui.state.ToggleableState.On, onNode(separar).fetchSemanticsNode().config[SemanticsProperties.ToggleableState]); onNode(separar).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitForIdle(); onNodeWithTag("lista-registros").performScrollToNode(androidx.compose.ui.test.hasText("Apunte 25")); waitForIdle(); assertEquals(0, hay("bandeja-separar")); sale()
            onNodeWithTag("lista-registros").performScrollToNode(hasTestTag("bandeja-separar")); waitForIdle(); assertEquals(androidx.compose.ui.state.ToggleableState.Off, onNode(separar).fetchSemanticsNode().config[SemanticsProperties.ToggleableState])
        }
        en(s, bandeja) { onNodeWithText("Buscar").performTextReplacement("Apunte 25"); waitForIdle(); assertEquals(0, dice("Apunte 7")); sale(); assertEquals(0, dice("Apunte 7")) }
    }

    /** Bloquearse a mitad de un dictado lo para y lo guarda; lo transcrito está al volver. */
    @Test fun dictadoCortadoPorElBloqueo() {
        val s = con(); var llega: (() -> Unit)? = null; Device.slowTranscribe = { llega = it }
        en(s, bandeja) {
            escribe("bandeja-texto" to "Lo mío"); toca("bandeja-dictar"); assertTrue(Device.recording); assertEquals(1, dice("Parar dictado"))
            sale { assertFalse(Device.recording); assertEquals(1, s.voces().size); llega!!() }
            siguen("bandeja-texto" to "Lo mío\nhola mundo"); assertEquals(1, dice("Dictar")); assertEquals("hola mundo", s.voces().single().text)
            cambia("bandeja-separar"); toca("bandeja-apuntar"); assertEquals(com.allthis.ios.data.InboxExtra.VOICE, s.bandeja().single().extra[com.allthis.ios.data.InboxExtra.VIA])
        }
    }

    /** Mientras se transcribe también se puede bloquear, y si no se entiende nada el audio ya está guardado. */
    @Test fun dictadoTranscribiendo() {
        val s = con(); var llega: (() -> Unit)? = null; Device.slowTranscribe = { llega = it }; Device.transcript = null
        en(s, bandeja) {
            toca("bandeja-dictar"); toca("bandeja-dictar"); assertEquals(1, dice("Transcribiendo…")); assertEquals(1, s.voces().size)
            sale(); assertEquals(1, dice("Transcribiendo…")); runOnIdle { llega!!() }; waitForIdle(); assertEquals(1, dice("Dictar")); assertTrue(texto("bandeja-mensaje").contains("está en la Grabadora")); assertEquals(1, s.voces().size)
        }
    }

    /** El permiso del micrófono llega cuando ya no se ve la pantalla: no se empieza a grabar sin que se note. */
    @Test fun permisoTarde() {
        for ((pantalla, boton) in listOf(bandeja to "bandeja-dictar", Screen.Recorder to "grabar")) {
            limpio(); val s = con(); var llega: (() -> Unit)? = null; Device.slowMic = { llega = it }
            en(s, pantalla) { toca(boton); sale { llega!!(); assertFalse(Device.recording, boton) }; assertEquals(0, s.voces().size); toca(boton); vuelve(); runOnIdle { llega!!() }; assertFalse(Device.recording, boton) }
        }
    }

    /** Sin tocar nada, el tipo propuesto es el del apunte: también después del bloqueo. */
    @Test fun convertirComoSePropone() {
        val s = con(Rec(id = "e", kind = "inbox", title = "https://ejemplo.es/receta"))
        en(s, Screen.RecordEdit("inbox", "e")) { assertEquals(0, dice("Fecha (opcional)")); sale(); assertEquals(0, dice("Fecha (opcional)")); toca("convertir"); assertEquals(emptyList(), s.data.value.tasks); assertEquals(1, hay("convertir-mensaje")) }
    }

    @Test fun convertirUnApunte() {
        val s = con(Rec(id = "a", kind = "inbox", title = "Llamar al taller"))
        en(s, Screen.RecordEdit("inbox", "a")) {
            escribe("convertir-titulo" to "Taller: pedir cita"); pulsa("Nota"); sale(); siguen("convertir-titulo" to "Taller: pedir cita")
            toca("convertir"); assertEquals(listOf("Taller: pedir cita"), s.data.value.notes.map { it.title }); assertEquals(1, hay("convertir-mensaje")); sale(); assertEquals(1, hay("convertir-mensaje")); assertEquals(1, dice("Ya procesado"))
        }
    }

    // ───────────── Lo que llega de fuera ─────────────

    @Test fun textoDeUnAtajo() {
        val s = con()
        en(s, Screen.Incoming(Incoming.Capture("Llamar"))) {
            escribe("entrante-texto" to "Llamar al dentista"); sale(); siguen("entrante-texto" to "Llamar al dentista"); toca("entrante-guardar"); assertEquals(1, hay("entrante-hecho")); sale()
            assertEquals(1, hay("entrante-hecho")); assertEquals(0, hay("entrante-guardar")); assertEquals(listOf("Llamar al dentista"), s.bandeja().map { it.title })
        }
    }

    /** Lo más fácil de repetir: pagar, guardar, guardar el iPhone y volver a AllThis. */
    @Test fun gastoRapidoNoSeGuardaDosVeces() {
        val s = con()
        en(s, Screen.Incoming(Incoming.Expense(1_250, "Panadería"))) {
            siguen("gasto-importe" to "12,50"); escribe("gasto-importe" to "13,00", "gasto-comercio" to "Horno"); pulsa("Ocio"); sale(); siguen("gasto-importe" to "13,00", "gasto-comercio" to "Horno")
            toca("gasto-guardar"); assertEquals(1, hay("gasto-hecho")); sale(); assertEquals(1, hay("gasto-hecho")); assertEquals(0, hay("gasto-guardar"))
            assertEquals(listOf(1_300L to "Ocio"), s.data.value.movements.map { it.cents to it.category })
        }
    }

    /** Pagado antes de medianoche y confirmado al día siguiente: es del día en que llegó. */
    @Test fun gastoRapidoAlDiaSiguiente() {
        val s = con(); val reloj = kotlin.time.Clock.System; val hoy = Format.today().toString()
        en(s, Screen.Home) {
            assertTrue(com.allthis.ios.data.IncomingLinks.handle("allthis://gasto?importe=5&comercio=Bar")); waitForIdle(); assertEquals(1, hay("gasto-importe"))
            sale { Format.clock = object : kotlin.time.Clock { override fun now() = reloj.now() + 24.hours } }; toca("gasto-guardar"); assertEquals(hoy, s.data.value.movements.single().date)
        }
        // Llega con AllThis bloqueada y no se abre hasta el día siguiente.
        limpio(); Format.clock = reloj; val u = con()
        en(u, Screen.Home) { sale { assertTrue(com.allthis.ios.data.IncomingLinks.handle("allthis://gasto?importe=5&comercio=Bar")); Format.clock = object : kotlin.time.Clock { override fun now() = reloj.now() + 24.hours } }; toca("gasto-guardar"); assertEquals(hoy, u.data.value.movements.single().date) }
        limpio(); val t = con(); en(t, Screen.Incoming(Incoming.Expense(500, "Bar", receivedAt = reloj.now().toEpochMilliseconds()))) { toca("gasto-guardar"); assertEquals(hoy, t.data.value.movements.single().date) }
    }

    @Test fun accionDeUnAtajoNoSeRepite() {
        val s = con()
        en(s, Screen.Incoming(Incoming.Action("movimiento", mapOf("importe" to "5"), 1))) {
            toca("auto_accion_hacer"); assertEquals(1, s.data.value.movements.size); sale(); assertEquals(0, hay("auto_accion_hacer")); assertEquals(1, hay("auto_accion_resultado"))
            toca("auto_accion_deshacer"); assertEquals(0, s.data.value.movements.size); val dicho = texto("auto_accion_mensaje"); sale(); assertEquals(dicho, texto("auto_accion_mensaje")); assertEquals(0, hay("auto_accion_deshacer") + hay("auto_accion_hacer"))
        }
    }

    /** Hecha la acción, lo que se leyó del enlace ya no se vuelve a comprobar: «no está en la lista» sería mentira. */
    @Test fun accionQueCambiaLoQueComprueba() {
        val s = con(); s.addShopping("leche", "")
        en(s, Screen.Incoming(Incoming.Action("comprado", mapOf("texto" to "leche"), 1))) {
            toca("auto_accion_hacer"); assertEquals(1, hay("auto_accion_resultado")); sale(); assertEquals(1, hay("auto_accion_resultado")); assertEquals(0, hay("auto_accion_no_valida"))
        }
    }

    /** Un recordatorio apuntado a su hora no pasa a «ya ha pasado» al volver más tarde. */
    @Test fun accionConFechaQueYaPaso() {
        val s = con(); val reloj = kotlin.time.Clock.System; val dia = kotlinx.datetime.LocalDate.fromEpochDays(Format.today().toEpochDays() + 1)
        en(s, Screen.Incoming(Incoming.Action("recordatorio", mapOf("texto" to "Pan", "fecha" to "$dia"), 1))) {
            toca("auto_accion_hacer"); assertEquals(1, s.data.value.tasks.size); sale { Format.clock = object : kotlin.time.Clock { override fun now() = reloj.now() + 72.hours } }; assertEquals(1, hay("auto_accion_resultado")); assertEquals(0, hay("auto_accion_no_valida"))
        }
    }

    @Test fun probarUnaAccion() {
        val s = con()
        en(s, Screen.Automations, alto = 9000f) {
            escribe("auto_buscar" to "gasto"); toca("auto_propio_accion-movimiento"); escribe("auto_prueba_importe" to "7", "auto_prueba_nota" to "Café"); sale(); siguen("auto_prueba_importe" to "7", "auto_prueba_nota" to "Café")
            toca("auto_probar"); sale(); toca("auto_prueba_hacer"); sale(); assertEquals(0, hay("auto_prueba_hacer")); assertEquals(1, hay("auto_accion_resultado")); assertEquals(listOf(700L), s.data.value.movements.map { it.cents })
            onNodeWithTag("auto_ficha_propia").assertExists(); vuelve(); siguen("auto_buscar" to "gasto")
        }
    }

    /** La ubicación tarda y llega con la app bloqueada. */
    @Test fun probarAparcarConLaUbicacionTarde() {
        val s = con(); var llega: ((LatLon?, String?) -> Unit)? = null; Location.later = { llega = it }
        en(s, Screen.Automations, alto = 9000f) {
            escribe("auto_buscar" to "aparcar"); toca("auto_propio_accion-aparcar"); toca("auto_probar"); assertEquals(1, dice("Buscando dónde estás")); sale { llega!!(LatLon(43.26, -2.93), null) }; assertEquals(0, dice("Buscando dónde estás")); assertEquals(1, hay("auto_prueba_hacer"))
        }
    }

    /** Sin ubicación a la primera; a la segunda sí: sale la vista previa, no el fallo de antes. */
    @Test fun probarAparcarOtraVez() {
        val s = con(); en(s, Screen.Automations, alto = 9000f) { escribe("auto_buscar" to "aparcar"); toca("auto_propio_accion-aparcar"); toca("auto_probar"); assertEquals(1, hay("auto_accion_resultado")); Location.fake = LatLon(43.26, -2.93); toca("auto_probar"); assertEquals(1, hay("auto_prueba_hacer")); assertEquals(0, hay("auto_accion_resultado")) }
    }

    /** Lo consultado con Finanzas abierta no se queda a la vista cuando Finanzas se cierra. */
    @Test fun saldoTapadoAlCerrarseSuSeccion() {
        val s = con(); s.setNodeLocked("finance.main", true); NodeLock.unlock("finance.main"); s.update { it.copy(movements = listOf(com.allthis.ios.data.Movement("m", 4_321, false, "Ocio", "Cena", Format.today().toString(), 1))) }
        en(s, Screen.Automations, alto = 9000f) {
            escribe("auto_buscar" to "saldo"); toca("auto_propio_accion-saldo"); toca("auto_probar"); assertTrue(texto("auto_accion_mensaje").contains("43,21")); sale(); assertEquals(0, dice("43,21")); assertEquals(1, hay("auto_accion_tapada")); NodeLock.unlock("finance.main"); waitForIdle(); assertEquals(1, hay("auto_accion_mensaje"))
            NodeLock.lockAll(); waitForIdle(); toca("auto_probar"); assertEquals(0, dice("43,21")); assertEquals(1, hay("auto_accion_mensaje"))
        }
    }

    @Test fun aparcarAquiUnaVez() {
        val s = con(); val pedidas = mutableListOf<(LatLon?, String?) -> Unit>(); Location.later = { pedidas += it }
        en(s, Screen.Records("garage.parking")) { toca("aparcar-aqui"); toca("aparcar-aqui"); sale(); assertEquals(1, hay("aparcar-mensaje")); toca("aparcar-aqui"); assertEquals(1, pedidas.size); runOnIdle { pedidas.single()(LatLon(43.26, -2.93), null) }; waitForIdle(); assertEquals(1, s.data.value.records.size); assertEquals(0, hay("aparcar-mensaje")); toca("aparcar-aqui"); assertEquals(2, pedidas.size) }
    }

    /** La copia sigue mientras la app está bloqueada y al volver dice cómo ha ido. */
    @Test fun copiaDeUnAtajoConElBloqueo() {
        val s = con(); AutoBackupKeys.save(clave); File(dir, "Grabaciones/v1.m4a").apply { parentFile.mkdirs(); writeText("AUDIO") }; s.addFile(StoredFile("v1", FileKind.VOICE, "Nota", "Grabaciones/v1.m4a", 1)); val sigue = retiene("v1.m4a")
        en(s, Screen.Incoming(Incoming.Backup(BackupTarget.FOLDER, true, 1))) { sale(); sigue.countDown(); hasta("la copia") { texto("copia-atajo-resultado").startsWith("Copia hecha") }; assertFalse(AutoBackupRunner.status.value.running) }
    }

    /** `allthis://copia` hace una copia, no una cada vez que se desbloquea. */
    @Test fun copiaDeUnAtajoUnaVez() {
        val s = con(); AutoBackupKeys.save("clave-ficticia-larga-123"); s.addFile(StoredFile("v1", FileKind.VOICE, "Nota", "Grabaciones/v1.m4a", 1))
        en(s, Screen.Incoming(Incoming.Backup(BackupTarget.FOLDER, true, 1))) {
            hasta("la copia") { texto("copia-atajo-resultado").let { it.isNotBlank() && !it.endsWith("…") } }; val dicho = texto("copia-atajo-resultado"); val preguntas = Biometrics.asked; val vez = AutoBackupRunner.state()
            sale(); Thread.sleep(300); waitForIdle(); assertEquals(dicho, texto("copia-atajo-resultado")); assertEquals(vez, AutoBackupRunner.state()); assertEquals(preguntas + 1, Biometrics.asked, "solo la del bloqueo")
        }
    }

    // ───────────── Recibido ─────────────

    private fun recibido(nombre: String, texto: String): ReceivedFile { val f = File(SharedIntake.dir(), "1797000000000-$nombre").apply { parentFile.mkdirs(); writeText(texto) }; return ReceivedFile(f.path.replace('\\', '/'), nombre, f.length()) }

    @Test fun enlaceCompartidoNoSeGuardaDosVeces() {
        val s = con()
        en(s, Screen.Incoming(Incoming.Shared(link = "https://ejemplo.com/a", receivedAt = 1))) { toca("recibido-enlace-bandeja"); sale(); assertEquals(1, hay("recibido-mensaje")); assertEquals(0, hay("recibido-enlace-bandeja")); assertEquals(1, s.bandeja().size) }
    }

    /** La lectura de un archivo se queda a medias hasta soltarla. */
    private fun retiene(que: String): java.util.concurrent.CountDownLatch { val l = java.util.concurrent.CountDownLatch(1); AppDisk.beforeRead = { if (it.contains(que)) l.await(20, java.util.concurrent.TimeUnit.SECONDS) }; return l }

    /** El archivo se está guardando cuando se bloquea: termina y lo dice. */
    @Test fun archivoCompartidoQueSeGuardaConElBloqueo() {
        val s = con(); val f = recibido("contrato.pdf", "%PDF-1.4 ficticio"); val sigue = retiene("contrato")
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) {
            toca("recibido-documentos"); assertEquals(1, dice("Un momento")); sale(); assertEquals(1, dice("Un momento")); assertEquals(0, hay("recibido-documentos")); sigue.countDown(); hasta("guardarlo") { hay("recibido-listo") == 1 }
            assertTrue(texto("recibido-mensaje").contains("Guardado en Documentos")); assertEquals(1, s.data.value.docs.size); assertTrue(s.data.value.docs.single().inInbox); assertEquals(0, hay("recibido-documentos")); sale(); assertEquals(1, hay("recibido-mensaje"))
        }
    }

    /** Una imagen recibida se edita sobre una copia igual; una que no se puede leer se queda en Recibido y se dice. */
    @Test fun imagenRecibidaAlEditor() {
        fun fotos() = com.allthis.ios.data.PhotoProjects.list()
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-recibida").toFile().path); val s = con(); val bytes = File(FotoFicticia.archivo(640, 480)).readBytes()
        val f = recibido("Playa ficticia.jpg", "x"); File(f.path).writeBytes(bytes)
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) { toca("recibido-alledit"); hasta("abrir el editor") { hay("editor-vista") == 1 } }
        val p = fotos().single().project!!; assertEquals("Playa ficticia", p.name); assertTrue(File(com.allthis.ios.data.PhotoProjects.original(p)).readBytes().contentEquals(bytes)); assertFalse(File(f.path).exists()); assertEquals(0, s.data.value.docs.size)
        val g = recibido("rota.png", "no es una imagen")
        en(s, Screen.Incoming(Incoming.Shared(file = g, receivedAt = 2))) { toca("recibido-alledit"); hasta("decirlo") { hay("recibido-mensaje") == 1 }; assertTrue("No se puede leer" in texto("recibido-mensaje")); assertEquals(1, hay("recibido-documentos")) }
        assertTrue(File(g.path).exists()); assertEquals(1, fotos().size); assertEquals(0, File(com.allthis.ios.data.AppDisk.temp()).listFiles().orEmpty().count { "recibida-" in it.name }, "sin restos")
        en(s, Screen.Incoming(Incoming.Shared(file = recibido("hoja.pdf", "%PDF-1.4 ficticio"), receivedAt = 3))) { assertEquals(0, hay("recibido-alledit")) }
    }

    /** Si se sale antes de que acabe, se guarda, pero no abre otra pantalla por su cuenta. */
    @Test fun leerComoNominaYSalirAntes() {
        val s = con(); val f = recibido("nomina.pdf", "%PDF-1.4 ficticio"); val sigue = retiene("nomina")
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) { toca("recibido-nomina"); vuelve(); sigue.countDown(); hasta("guardarlo") { s.data.value.docs.size == 1 && SharedIntake.working.value.isEmpty() }; assertEquals(0, hay("nomina-mano") + hay("recibido-abrir")) }
    }

    /** Con otra pantalla abierta encima no se pone la suya delante: se deja a un toque al volver. */
    @Test fun leerComoNominaConOtraEncima() {
        val s = con(); recibido("nomina.pdf", "%PDF-1.4 ficticio"); val sigue = retiene("nomina"); Ocr.hold = true
        en(s, bandeja) {
            toca("bandeja-recibido-ver"); toca("recibido-nomina"); runOnIdle { com.allthis.ios.data.IncomingLinks.handle("allthis://capturar?texto=Hola") }; waitForIdle(); assertEquals(1, hay("entrante-texto"))
            sigue.countDown(); hasta("guardarlo") { SharedIntake.working.value.isEmpty() }; assertEquals(1, hay("entrante-texto")); vuelve(); assertEquals(1, hay("recibido-mensaje")); toca("recibido-abrir"); assertEquals(1, dice("Leyendo"))
        }
    }

    /** Salir a mitad de importar y volver no deja repetirla, y dos veces el mismo ZIP o audio no duplica las notas. */
    @Test fun audioRecibidoNoSeImportaDosVeces() {
        val s = con(); recibido("Idea.zip", "").let { f -> File(f.path).outputStream().use { o -> java.util.zip.ZipOutputStream(o).use { z -> z.putNextEntry(java.util.zip.ZipEntry("Idea.m4a")); z.write("AUDIO".toByteArray()); z.closeEntry() } } }; val sigue = retiene("Idea.zip")
        en(s, bandeja) {
            toca("bandeja-recibido-ver"); toca("recibido-voz"); vuelve(); toca("bandeja-recibido-ver"); assertEquals(1, hay("recibido-archivo")); assertEquals(0, hay("recibido-voz")); assertEquals(1, dice("Un momento")); sigue.countDown(); hasta("importar") { s.voces().size == 1 && SharedIntake.working.value.isEmpty() }; assertEquals(0, hay("recibido-voz"))
        }
        val a = File(dir, "fuera/Otra.m4a").apply { parentFile.mkdirs(); writeText("AUDIO dos") }
        kotlinx.coroutines.runBlocking { val uno = async { VoiceImport.run(s, listOf(a.path)) }; val dos = async { VoiceImport.run(s, listOf(a.path)) }; assertEquals(listOf(1, 0), listOf(uno.await(), dos.await()).map { it.files.size }) }; assertEquals(2, s.voces().size); assertFalse(VoiceImport.running.value)
    }

    /** En la lista, lo hecho se ve hasta pulsar «Listo». */
    @Test fun loOrganizadoSeVeHastaListo() {
        val s = con(); recibido("nota.txt", "Comprar pan")
        en(s, Screen.Received) { toca("recibido-texto-bandeja"); assertEquals("Apuntado en la bandeja.", texto("recibido-mensaje")); sale(); assertEquals(1, hay("recibido-mensaje")); toca("recibido-listo"); assertEquals(0, hay("recibido-archivo")); assertEquals(1, dice("Nada pendiente")) }
    }

    private val clave = "clave-ficticia-larga-123"
    private fun copiaRecibida(d: ByteArray): ReceivedFile { val f = recibido("copia.allthis", ""); File(f.path).writeBytes(com.allthis.ios.data.SecureStreamWriter.encrypt(d, clave, com.allthis.ios.data.SecureBytes::next, iterations = 1000)); return f }

    /** Bloquearse mientras se añade una copia: se añade entera y lo dice; la contraseña y la copia abierta no se quedan. */
    @Test fun restaurarConElBloqueo() {
        val otro = Store("otro.json"); File(dir, "Grabaciones/v1.m4a").apply { parentFile.mkdirs(); writeText("AUDIO") }; otro.addFile(StoredFile("v1", FileKind.VOICE, "Nota", "Grabaciones/v1.m4a", 1)); AutoBackupKeys.save(clave)
        assertEquals("ok", kotlinx.coroutines.runBlocking { AutoBackupRunner.runNow(otro.data.value, BackupTarget.FOLDER, true, 1_797_000_000_000) }.code); File(dir, "Grabaciones/v1.m4a").delete()
        val f = recibido("copia.allthis", ""); File(AutoBackupRunner.internalPath()).copyTo(File(f.path), overwrite = true); val s = con()
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) {
            toca("recibido-restaurar"); val abre = retiene("copia.allthis"); escribe("restaurar-clave" to clave); toca("restaurar-abrir"); sale { abre.countDown() }; hasta("avisar") { dice("La copia se cerró mientras se abría") == 1 }
            AppDisk.beforeRead = null; escribe("restaurar-clave" to clave); toca("restaurar-abrir"); hasta("abrirla") { hay("restaurar-resumen") == 1 }; sale(); assertEquals(0, hay("restaurar-resumen")); siguen("restaurar-clave" to "")
            escribe("restaurar-clave" to clave); toca("restaurar-abrir"); hasta("abrirla otra vez") { hay("restaurar-resumen") == 1 }; val sigue = retiene("restaurar-"); toca("restaurar-confirmar"); toca("restaurar-cancelar"); assertEquals(1, hay("restaurar-resumen")); sale(); assertEquals(1, hay("restaurar-siguiendo")); sigue.countDown()
            hasta("añadirla") { hay("recibido-listo") == 1 }; assertEquals(listOf("v1"), s.voces().map { it.id }); assertFalse(File(f.path).exists()); assertEquals(0, File(com.allthis.ios.data.AppDisk.temp()).listFiles().orEmpty().count { it.name.startsWith("restaurar-") })
        }
    }

    /** Si la copia no vale, el archivo recibido no se quita y se puede volver a intentar. */
    @Test fun restaurarQueFallaNoQuitaLoRecibido() {
        val s = con(); val f = copiaRecibida("{esto no vale".encodeToByteArray())
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) {
            toca("recibido-restaurar"); escribe("restaurar-clave" to clave); toca("restaurar-abrir"); hasta("abrirla") { hay("restaurar-resumen") == 1 }; toca("restaurar-confirmar"); hasta("el fallo") { hay("recibido-mensaje") == 1 }
            assertTrue(texto("recibido-mensaje").contains("No se ha cambiado nada")); assertTrue(File(f.path).exists()); assertEquals(1, hay("recibido-restaurar")); assertEquals(0, hay("recibido-listo"))
        }
    }

    private fun copiaConAudio(): File {
        val otro = Store("otro.json"); File(dir, "Grabaciones/v1.m4a").apply { parentFile.mkdirs(); writeText("AUDIO") }; otro.addFile(StoredFile("v1", FileKind.VOICE, "Nota", "Grabaciones/v1.m4a", 1)); AutoBackupKeys.save(clave)
        assertEquals("ok", kotlinx.coroutines.runBlocking { AutoBackupRunner.runNow(otro.data.value, BackupTarget.FOLDER, true, 1_797_000_000_000) }.code); File(dir, "Grabaciones/v1.m4a").delete(); return File(AutoBackupRunner.internalPath())
    }

    /** Si algún archivo no se pudo guardar, la copia recibida se queda para repetirlo. */
    @Test fun restaurarAMediasNoQuitaLoRecibido() {
        val f = recibido("copia.allthis", ""); copiaConAudio().copyTo(File(f.path), overwrite = true); val s = con()
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) {
            toca("recibido-restaurar"); escribe("restaurar-clave" to clave); toca("restaurar-abrir"); hasta("abrirla") { hay("restaurar-resumen") == 1 }; AppDisk.beforeRead = { if (it.contains("restaurar-")) File(it).delete() }
            toca("restaurar-confirmar"); hasta("el resultado") { hay("recibido-mensaje") == 1 }; assertTrue(texto("recibido-mensaje").contains("1 archivo no se pudo guardar")); assertTrue(File(f.path).exists()); assertEquals(1, hay("recibido-restaurar"))
        }
    }

    /** La copia de la carpeta: se trae con la app bloqueada y sigue ahí, también si la contraseña se escribe mal a la primera. */
    @Test fun copiaDeLaCarpeta() {
        val carpeta = File(dir.parentFile, dir.name + "-carpeta").apply { mkdirs() }; val copia = "AllThis-iPhone-2026-12-26.allthis"; copiaConAudio().copyTo(File(carpeta, copia)); BackupFolder.chosen = carpeta; val s = con()
        val sigue = java.util.concurrent.CountDownLatch(1); BackupFolder.beforeFetch = { sigue.await(20, java.util.concurrent.TimeUnit.SECONDS) }
        en(s, Screen.AutoBackup, alto = 9000f) {
            toca("restaurar-carpeta"); hasta("la lista") { hay("restaurar-elegir-$copia") == 1 }; toca("restaurar-elegir-$copia"); assertEquals(1, hay("restaurar-trayendo")); sale { sigue.countDown(); Thread.sleep(200) }; hasta("traerla") { hay("restaurar-clave") == 1 }
            escribe("restaurar-clave" to "otra-clave-mala-456"); toca("restaurar-abrir"); hasta("el fallo") { dice("Abriendo la copia") == 0 }; assertEquals(0, hay("restaurar-resumen")); escribe("restaurar-clave" to clave); toca("restaurar-abrir"); hasta("abrirla") { hay("restaurar-resumen") == 1 }
            toca("restaurar-confirmar"); hasta("añadirla") { hay("restaurar-resultado") == 1 }; assertEquals(listOf("v1"), s.voces().map { it.id }); assertEquals(emptyList(), File(AppDisk.temp()).listFiles().orEmpty().map { it.name }.filter { "restaurar-" in it || "carpeta-" in it })
        }
    }

    /** Sin espacio para guardar los datos, lo recibido no se quita y no se ofrece repetirlo (se apuntaría dos veces): solo volver a guardar. */
    @Test fun sinGuardarNoSeQuitaLoRecibido() {
        val s = con(); val f = recibido("Idea.txt", "Comprar pan")
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) {
            com.allthis.ios.data.LocalFiles.failWrites = true; toca("recibido-texto-bandeja"); assertTrue(File(f.path).exists()); assertEquals(0, hay("recibido-texto-bandeja") + hay("recibido-listo") + hay("recibido-quitar")); assertTrue(texto("recibido-mensaje").contains("No se ha podido guardar"))
            sale(); toca("recibido-volver-a-guardar"); assertTrue(File(f.path).exists()); com.allthis.ios.data.LocalFiles.failWrites = false; toca("recibido-volver-a-guardar"); assertEquals(1, hay("recibido-listo")); assertFalse(File(f.path).exists()); assertEquals(1, s.bandeja().size); assertEquals(1, Store().bandeja().size)
        }
    }

    /** La foto que no cupo se pone al repetir la restauración; la de algo que ya se ha cambiado aquí no se toca. */
    @Test fun repetirUnaRestauracionTraeLasFotos() {
        val origen = Store("otro.json").also { o -> o.update { it.copy(events = listOf(com.allthis.ios.data.CountdownEvent("e", "Boda", "2026-01-01", "2027-05-01", photo = "photos/e.jpg"), com.allthis.ios.data.CountdownEvent("c", "Viaje", "2026-01-01", "2027-06-01", photo = "photos/c.jpg")), records = listOf(Rec("p", "parking", "Coche", extra = mapOf("photo" to "photos/p.jpg")))) } }
        val copia = kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(com.allthis.ios.data.AppData.serializer(), origen.data.value); val s = con(); fun foto(id: String) = s.data.value.events.single { it.id == id }.photo
        s.restoreIPhone(copia, preLost = 3); assertFalse(s.lastImportWhole); assertEquals("", foto("e")); s.update { d -> d.copy(events = d.events.map { if (it.id == "c") it.copy(title = "Viaje largo") else it }) }
        val dicho = s.restoreIPhone(copia, files = listOf("e", "c", "p").associate { "photos/$it.jpg" to "F$it".toByteArray() }); assertTrue(dicho.contains("Recuperadas 2 fotos"), dicho); assertTrue(s.lastImportWhole)
        assertEquals("photos/e.jpg", foto("e")); assertEquals("", foto("c")); assertEquals("photos/p.jpg", s.data.value.records.single { it.id == "p" }.extra["photo"]); assertFalse(s.restoreIPhone(copia).contains("Recuperada"))
    }

    /** En el ZIP venía algo más que audios buenos: se importa lo que se puede y el ZIP se queda. */
    @Test fun zipConOtrasCosasSeQueda() {
        val s = con(); val f = recibido("Todo.zip", ""); java.util.zip.ZipOutputStream(File(f.path).outputStream()).use { z -> for (n in listOf("Una.m4a", "contrato.pdf")) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write("AUDIO $n".toByteArray()); z.closeEntry() } }
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) { toca("recibido-voz"); hasta("importar") { hay("recibido-mensaje") == 1 }; assertEquals(1, s.voces().size); assertTrue(File(f.path).exists()); assertEquals(1, hay("recibido-documentos")); assertTrue(texto("recibido-mensaje").contains("1 archivo del ZIP no se ha importado")) }
    }

    /** Un ZIP del que no se pudo copiar todo se queda en Recibido; repetirlo no duplica lo que ya entró. */
    @Test fun audiosAMediasNoQuitanElZip() {
        val s = con(); val f = recibido("Notas.zip", ""); val z = java.io.ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z -> for (n in listOf("Una", "Dos")) { val b = "AUDIO $n".toByteArray(); z.putNextEntry(java.util.zip.ZipEntry("$n.m4a").apply { method = java.util.zip.ZipEntry.STORED; size = b.size.toLong(); crc = java.util.zip.CRC32().apply { update(b) }.value }); z.write(b); z.closeEntry() } } }.toByteArray()
        val bien = z.copyOf(); val donde = String(z, Charsets.ISO_8859_1).indexOf("AUDIO Dos"); z[donde + 7] = 'X'.code.toByte(); File(f.path).writeBytes(z)
        en(s, Screen.Incoming(Incoming.Shared(file = f, receivedAt = 1))) {
            toca("recibido-voz"); hasta("importar") { hay("recibido-mensaje") == 1 }; assertEquals(listOf("Una"), s.voces().map { it.name }); assertTrue(texto("recibido-mensaje").contains("dañado dentro del ZIP")); assertTrue(File(f.path).exists()); assertEquals(1, hay("recibido-voz"))
            File(f.path).writeBytes(bien); toca("recibido-voz"); hasta("repetirlo") { hay("recibido-listo") == 1 }; assertEquals(setOf("Una", "Dos"), s.voces().map { it.name }.toSet()); assertEquals(2, s.voces().size); assertFalse(File(f.path).exists())
        }
    }

    /** Con un archivo recibido se hace una cosa cada vez, aunque se pida otra antes de que se redibuje el botón. */
    @Test fun unTrabajoPorArchivo() = kotlinx.coroutines.runBlocking {
        val f = recibido("a.pdf", "A"); val g = recibido("b.pdf", "B"); val puerta = kotlinx.coroutines.CompletableDeferred<Unit>(); val hecho = mutableListOf<String>()
        val uno = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { SharedIntake.work(f) { puerta.await(); hecho += "uno" } }
        SharedIntake.work(f) { hecho += "otra vez" }; SharedIntake.work(g) { hecho += "otro archivo" }; puerta.complete(Unit); uno.await(); SharedIntake.work(f) { hecho += "después" }
        assertEquals(listOf("otro archivo", "uno", "después"), hecho); assertEquals(emptySet(), SharedIntake.working.value)
    }

    // ───────────── Capturas ─────────────

    @Test fun capturasEnRevision() {
        val s = con(); Device.photos = listOf("/tmp/c1.jpg", "/tmp/c2.jpg"); Ocr.hold = true; Ocr.answer = { if (it.contains("c1")) "Pago con tarjeta\nMercadona\nTotal 12,40 €" else "Llamar al fontanero" }
        en(s, Screen.Screenshots) {
            toca("capturas-elegir"); assertEquals(1, hay("captura-leyendo-0")); sale { Ocr.release(); Ocr.release() }; assertEquals(1, hay("captura-0")); assertEquals(1, hay("captura-1"))
            escribe("captura-importe-0" to "15", "captura-titulo-1" to "Fontanero"); cambia("captura-imagen-1"); sale(); siguen("captura-importe-0" to "15", "captura-titulo-1" to "Fontanero"); cambia("captura-imagen-1")
            toca("captura-guardar-0"); hasta("guardar la primera") { hay("captura-hecha-0") == 1 }; sale(); assertEquals(1, hay("captura-hecha-0")); toca("captura-guardar-1"); hasta("guardar la segunda") { hay("captura-hecha-1") == 1 }
            assertEquals(listOf(1_500L), s.data.value.movements.map { it.cents }); assertEquals(listOf("Fontanero"), s.data.value.tasks.map { it.title }); assertEquals(0, s.data.value.docs.size)
        }
    }

    /** Las fotos llegan (iCloud) con la app bloqueada; si ya se había salido, sus copias no se quedan. */
    @Test fun capturasQueLleganTarde() {
        val s = con(); var llega: (() -> Unit)? = null; Device.slowPhotos = { llega = it }; Device.photos = listOf("/tmp/c1.jpg"); Ocr.answer = { "Llamar al fontanero" }
        en(s, Screen.Screenshots) { toca("capturas-elegir"); sale { llega!!() }; assertEquals(1, hay("captura-0")); assertEquals(emptyList(), Device.deleted.toList()); vuelve(); assertEquals(listOf("/tmp/c1.jpg"), Device.deleted.toList()) }
        limpio(); val t = con(); Ocr.calls.clear()
        en(t, Screen.Screenshots) { toca("capturas-elegir"); vuelve(); runOnIdle { llega!!() }; assertEquals(listOf("/tmp/c1.jpg"), Device.deleted.toList()); assertEquals(emptyList(), Ocr.calls.toList()) }
    }

    /** «Leerlas» dos veces seguidas no mete la misma captura dos veces (la app se cerraba), y al volver no se ofrecen como nuevas las que ya se revisan. */
    @Test fun capturasNuevasUnaSolaVez() {
        val s = con(); s.update { it.copy(shotsAutoCheck = true, shotsSince = 1) }; PhotoLibrary.access = PhotoAccess.FULL; PhotoLibrary.library = (1..2).map { PhotoMeta("p$it", screenshot = true, created = 10L + it) }; ShotInbox.set(PhotoLibrary.library)
        val copias = mutableListOf<() -> Unit>(); PhotoLibrary.slowExport = { copias += it }; Ocr.answer = { "Llamar al fontanero" }
        en(s, Screen.Screenshots) {
            toca("capturas-leer-nuevas"); toca("capturas-leer-nuevas"); assertEquals(2, copias.size); runOnIdle { copias.toList().forEach { it() } }; waitForIdle(); assertEquals(1, hay("captura-0")); assertEquals(1, hay("captura-1")); assertEquals(0, hay("captura-2"))
            runOnIdle { ShotInbox.set(PhotoLibrary.library) }; waitForIdle(); assertEquals(0, hay("capturas-nuevas-cuantas"))
            // Lo descartado cuenta como visto: tampoco vuelve.
            toca("captura-descartar-0"); assertEquals(0, hay("capturas-nuevas-cuantas")); assertEquals(listOf("p1"), s.data.value.shotsSeen)
        }
    }

    /** Bloquearse mientras se guarda una captura: se guarda, y al volver lo dice. */
    @Test fun capturaQueSeGuardaConElBloqueo() {
        val s = con(); val f = File(dir, "c.jpg").apply { writeText("IMAGEN") }; Device.photos = listOf(f.path); Ocr.answer = { "Llamar al fontanero" }
        en(s, Screen.Screenshots) {
            toca("capturas-elegir"); hasta("leerla") { hay("captura-0") == 1 }; val sigue = java.util.concurrent.CountDownLatch(1); FileIo.beforeRead = { sigue.await(20, java.util.concurrent.TimeUnit.SECONDS) }
            cambia("captura-imagen-0"); toca("captura-guardar-0"); sale { sigue.countDown(); Thread.sleep(200) }; hasta("guardarla") { s.data.value.docs.size == 1 && s.data.value.tasks.size == 1 }; assertEquals(0, hay("captura-guardar-0"))
        }
    }

    // ───────────── Grabadora y PDF ─────────────

    @Test fun audiosElegidosConElBloqueo() {
        val s = con(); val a = File(dir, "fuera/Idea.m4a").apply { parentFile.mkdirs(); writeText("AUDIO") }; FileIo.picked = listOf(a.path); var llega: (() -> Unit)? = null; FileIo.slowPick = { llega = it }
        en(s, Screen.Recorder) { toca("voz-importar"); sale { llega!!() }; hasta("importar") { s.voces().size == 1 && hay("grabacion-guardada") == 1 }; assertEquals(0, hay("voz-importando")); sale(); assertEquals(1, hay("grabacion-guardada")) }
    }

    /** Una llamada corta la grabación o el dictado: se guarda lo grabado y se dice, sin seguir contando. */
    @Test fun grabacionCortadaPorUnaLlamada() {
        for ((pantalla, boton, aviso) in listOf(Triple(Screen.Recorder, "grabar", "mensaje-grabadora"), Triple(bandeja, "bandeja-dictar", "bandeja-mensaje"))) {
            limpio(); val s = con(); Device.slowTranscribe = { }
            en(s, pantalla) { toca(boton); mainClock.advanceTimeBy(3_000); assertEquals(0, s.voces().size, boton); Device.interrupted = true; mainClock.advanceTimeBy(1_500); waitForIdle(); assertEquals(1, s.voces().size, boton); assertTrue(texto(aviso).contains("ha cortado la grabación")); assertFalse(Device.recording); Device.interrupted = false }
        }
    }

    /** Se transcriben de una en una, y borrar una de la cola no deja las demás sin transcribir. */
    @Test fun transcribirDeUnaEnUna() {
        val s = con(); val cola = mutableListOf<() -> Unit>(); Device.slowTranscribe = { cola += it }; (1..3).forEach { s.addFile(StoredFile("v$it", FileKind.VOICE, "Nota $it", "Grabaciones/v$it.m4a", it.toLong())) }
        en(s, Screen.Recorder) {
            toca("voz-transcribir-faltan"); assertEquals(1, cola.size); onAllNodesWithTag("transcribir")[0].performClick(); waitForIdle(); assertEquals(1, cola.size)
            s.deleteFile("v2"); waitForIdle(); runOnIdle { cola.removeAt(0)() }; waitForIdle(); assertEquals(1, cola.size); runOnIdle { cola.removeAt(0)() }; waitForIdle(); assertEquals(listOf("hola mundo", "hola mundo"), s.voces().map { it.text }); assertTrue(texto("grabacion-guardada").contains("Transcritas 2"))
        }
        limpio(); val t = con(); (1..2).forEach { t.addFile(StoredFile("v$it", FileKind.VOICE, "Nota $it", "Grabaciones/v$it.m4a", it.toLong())) }
        en(t, Screen.Recorder) { onAllNodesWithTag("transcribir")[0].performClick(); waitForIdle(); onAllNodesWithTag("transcribir")[1].performClick(); toca("voz-transcribir-faltan"); assertEquals(1, cola.size) }
    }

    /** El turno es uno para toda la app: salir y volver, o dictar en la bandeja, no lanza otra transcripción a la vez. */
    @Test fun transcribirSigueAlSalir() {
        val s = con(); val cola = mutableListOf<() -> Unit>(); Device.slowTranscribe = { cola += it }; (1..2).forEach { s.addFile(StoredFile("v$it", FileKind.VOICE, "Nota $it", "Grabaciones/v$it.m4a", it.toLong())) }
        fun SkikoComposeUiTest.abre(seccion: String) { runOnIdle { com.allthis.ios.data.IncomingLinks.handle("allthis://abrir?seccion=$seccion") }; waitForIdle() }
        en(s, Screen.Recorder) {
            toca("voz-transcribir-faltan"); vuelve(); abre("mind.recorder"); assertEquals(1, hay("voz-importando")); toca("voz-transcribir-faltan"); onAllNodesWithTag("transcribir")[0].performClick(); waitForIdle(); assertEquals(1, cola.size)
            abre("mind.inbox"); toca("bandeja-dictar"); toca("bandeja-dictar"); assertEquals(1, cola.size); assertEquals(1, dice("Transcribiendo…"))
            repeat(3) { runOnIdle { cola.removeAt(0)() }; waitForIdle(); assertEquals(if (it == 2) 0 else 1, cola.size) }; siguen("bandeja-texto" to "hola mundo"); assertEquals(3, s.voces().count { it.text == "hola mundo" }); assertEquals(null, Transcripts.busy.value)
        }
    }

    /** Si iOS no contesta nunca, el turno no se queda cogido para siempre. */
    @Test fun turnoPerdido() {
        var hora = 1_000L; Transcripts.clock = { hora }; val cola = mutableListOf<() -> Unit>(); Device.slowTranscribe = { cola += it }; val oido = mutableListOf<String>()
        Transcripts.ask("a") { t, _ -> oido += "a $t" }; Transcripts.ask("b") { t, _ -> oido += "b $t" }; assertEquals(1, cola.size)
        hora += Transcripts.LOST_MS; Transcripts.ask("x") { t, _ -> oido += "x $t" }; assertEquals(1, cola.size); hora += 1; Transcripts.ask("c") { t, _ -> oido += "c $t" }; assertEquals(2, cola.size); assertEquals("b", Transcripts.busy.value)
        // La perdida ya se ha dicho: si contesta tarde no cambia nada ni quita el turno a la que está.
        cola[0](); assertEquals("b", Transcripts.busy.value); cola[1](); cola[2](); cola[3](); assertEquals(listOf("a null", "b hola mundo", "x hola mundo", "c hola mundo"), oido); assertEquals(null, Transcripts.busy.value)
    }

    /** En la Grabadora no hace falta pedir otra: la app suelta el turno perdido y los botones vuelven. */
    @Test fun turnoPerdidoEnLaGrabadora() {
        var hora = 1_000L; val s = con(); val cola = mutableListOf<() -> Unit>(); Device.slowTranscribe = { cola += it }; (1..2).forEach { s.addFile(StoredFile("v$it", FileKind.VOICE, "Nota $it", "Grabaciones/v$it.m4a", it.toLong())) }
        en(s, Screen.Recorder) {
            Transcripts.clock = { hora }; toca("voz-transcribir-faltan"); assertEquals(1, cola.size); hora += Transcripts.LOST_MS + 1; mainClock.advanceTimeBy(61_000); waitForIdle(); assertEquals(null, Transcripts.busy.value); assertEquals(1, dice("no ha contestado"))
            toca("voz-transcribir-faltan"); assertEquals(2, cola.size)
        }
    }

    /** Borrar la nota que espera su turno no para las demás. */
    @Test fun borrarLaQueEsperaTurno() {
        val s = con(); val cola = mutableListOf<() -> Unit>(); Device.slowTranscribe = { cola += it }; (1..2).forEach { s.addFile(StoredFile("v$it", FileKind.VOICE, "Nota $it", "Grabaciones/v$it.m4a", it.toLong())) }
        en(s, Screen.Recorder) {
            toca("voz-transcribir-faltan"); runOnIdle { s.update { d -> d.copy(files = d.files.filter { it.id != "v1" }) }; Device.transcript = null; cola.removeAt(0)() }; waitForIdle(); assertEquals(1, cola.size)
            runOnIdle { Device.transcript = "hola mundo"; cola.removeAt(0)() }; waitForIdle(); assertEquals("hola mundo", s.voces().single().text)
        }
    }

    /** Las fotos sin ubicación llegan con la app bloqueada: la hoja de compartir espera a que se desbloquee, y si ya se salió no se abre. */
    @Test fun compartirFotosNoSeAbreEncimaDelBloqueo() {
        val s = con(); var llega: (() -> Unit)? = null; Device.slowPhotos = { llega = it }; Device.photos = listOf("/tmp/f1.jpg"); Device.sharedMany = emptyList()
        en(s, Screen.PdfTools) {
            toca("foto-sin-ubicacion"); sale { llega!!(); waitForIdle(); assertEquals(emptyList(), Device.sharedMany) }; assertEquals(listOf("/tmp/f1.jpg"), Device.sharedMany); Device.sharedMany = emptyList(); sale(); assertEquals(emptyList(), Device.sharedMany)
            toca("foto-sin-ubicacion"); vuelve(); runOnIdle { llega!!() }; waitForIdle(); assertEquals(emptyList(), Device.sharedMany); assertEquals(listOf("/tmp/f1.jpg"), Device.deleted.toList())
        }
    }

    @Test fun grabacionCortadaPorElBloqueo() {
        val s = con()
        en(s, Screen.Recorder) { toca("grabar"); sale { assertFalse(Device.recording) }; assertEquals(1, s.voces().size); assertEquals(1, hay("grabacion-guardada")); assertEquals(1, hay("grabar")) }
    }

    @Test fun nombreDeUnaNotaDeVoz() {
        val s = con(); s.addFile(StoredFile("v", FileKind.VOICE, "Vieja", "Grabaciones/v.m4a", 1))
        en(s, Screen.Recorder) { pulsa("Renombrar"); escribe("renombrar" to "Idea del salón"); sale(); siguen("renombrar" to "Idea del salón"); pulsa("Guardar nombre"); assertEquals("Idea del salón", s.voces().single().name); pulsa("Renombrar"); siguen("renombrar" to "Idea del salón") }
    }

    @Test fun pdfAMedias() {
        val s = con(); Device.pickedPdfs = listOf("/tmp/a.pdf", "/tmp/b.pdf"); Device.pageCounts = mapOf("/tmp/a.pdf" to 3, "/tmp/b.pdf" to 2)
        en(s, Screen.PdfTools) {
            toca("unir-pdf"); toca("unir-bajar-0"); toca("elegir-pdf"); escribe("paginas" to "1-2"); toca("calidad-Minimum"); toca("elegir-firmar"); escribe("pagina-firma" to "2"); sale()
            siguen("paginas" to "1-2", "pagina-firma" to "2"); assertTrue(texto("unir-nombre-0").contains("b")); toca("unir-ahora"); assertEquals(listOf("/tmp/b.pdf", "/tmp/a.pdf"), Device.lastMerged); assertEquals(1, hay("mensaje-pdf")); sale(); assertEquals(1, hay("mensaje-pdf"))
            toca("comprimir"); assertEquals("Minimum", Device.compressQuality!!.name)
        }
    }
}
