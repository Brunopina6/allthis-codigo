package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Device
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.M3u
import com.allthis.ios.data.ReceivedFile
import com.allthis.ios.data.SharedHandoff
import com.allthis.ios.data.SharedIntake
import com.allthis.ios.data.SharedKind
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.Transcripts
import com.allthis.ios.data.VoiceImport
import com.allthis.ios.data.captureInbox
import com.allthis.ios.data.saveLinkDoc
import com.allthis.ios.data.setDocInbox
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Recibir lo compartido (10-dic, plan 3.4). Nada se guarda en AllThis hasta que la persona elige qué hacer; «Quitar de Recibido»
// solo borra la copia que hizo AllThis al recibirlo (el original sigue en la app de la que vino).

/** Lo que llega de otra app (un enlace o un archivo): qué es y adónde puede ir. */
@Composable
fun ReceivedScreen(item: Incoming.Shared, data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val cards = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Recibido", onBack, icon = AllThisIcons.Inbox)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ReceivedHelp() }
            item.link?.let { l -> card(cards, "enlace") { ReceivedLinkCard(l, store, go, onBack) } }
            item.file?.let { f -> card(cards, "archivo") { ReceivedFileCard(f, data, store, go, onDone = onBack) } }
        }
    }
}

/** Bandeja › Recibido: los archivos compartidos que siguen sin organizar. */
@Composable
fun ReceivedListScreen(data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val cards = rememberSaveableStateHolder()
    // Lo ya organizado sigue a la vista, con lo que se ha hecho, hasta pulsar «Listo».
    var closed by rememberField<List<ReceivedFile>>(emptyList())
    val working by SharedIntake.working.collectAsState()
    val files = remember(closed, data, working) { (SharedIntake.pending() + closed).distinctBy { it.path }.sortedByDescending { it.path } }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Recibido", onBack, icon = AllThisIcons.Inbox)
        LazyColumn(Modifier.testTag("recibido-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ReceivedHelp() }
            if (files.isEmpty()) item { EmptyState(AllThisIcons.Inbox, "Nada pendiente", "Lo que compartas con AllThis desde otras apps aparecerá aquí hasta que lo organices.") }
            items(files, key = { it.path }) { f -> cards.SaveableStateProvider(f.path) { ReceivedFileCard(f, data, store, go, onFinished = { closed = closed + f }) { closed = closed - f } } }
        }
    }
}

@Composable
private fun ReceivedHelp() = AllThisCard(Modifier.fillMaxWidth().testTag("recibido-ayuda")) {
    Text("Elige qué hacer con lo que has compartido. Hasta entonces no se guarda nada en tus datos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    Text("Instalada directamente: «Compartir › AllThis» o «Abrir con…». En LiveContainer: «Compartir › LiveContainer» con AllThis como app; " +
        "Fotos y Mail no lo ofrecen: guarda antes el archivo en Archivos y compártelo desde allí.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceivedLinkCard(link: String, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    var msg by rememberField<String?>(null, false, link)
    val github = remember(link) { SharedIntake.isGithub(link) }
    AllThisCard(Modifier.fillMaxWidth().testTag("recibido-enlace")) {
        Text("Enlace", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Text(link, color = AllThisColors.Ink, maxLines = 4, modifier = Modifier.testTag("recibido-enlace-texto"))
        if (msg == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton("Guardar en Documentos", {
                msg = if (store.saveLinkDoc(link, inInbox = true) != null) "Guardado en Documentos (queda en la bandeja hasta que lo organices)." else "La dirección no es válida."
            }, Modifier.testTag("recibido-enlace-documentos"), icon = AllThisIcons.Link)
            SubtleButton("Apuntar en la bandeja", { store.captureInbox(link); msg = "Apuntado en la bandeja." }, Modifier.testTag("recibido-enlace-bandeja"), icon = AllThisIcons.Inbox)
            if (github) SubtleButton("Abrir en File Finder", { SharedHandoff.putGithub(link); onBack(); go(Screen.Finder) }, Modifier.testTag("recibido-enlace-github"), icon = AllThisIcons.Search)
        }
        msg?.let { Text(it, color = AllThisColors.SageDeep, modifier = Modifier.testTag("recibido-mensaje")) }
    }
}

/** Un archivo recibido con lo que se puede hacer según su tipo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReceivedFileCard(f: ReceivedFile, data: AppData, store: Store, go: (Screen) -> Unit, onFinished: () -> Unit = {}, onDone: () -> Unit) {
    // Lo que se empezó acaba aunque se bloquee la app; si se salió de la pantalla se guarda igual, pero no se abre otra.
    val scope = rememberOpenScope()
    val here = LocalScreenHere.current
    val kind = remember(f.path) { SharedIntake.kindOf(f.name) }
    // Se conservan al ir a otra pantalla: al volver, el archivo ya está organizado.
    var msg by rememberField<String?>(null, false, f.path)
    val working by SharedIntake.working.collectAsState()
    val busy = f.path in working
    /** Se ha pedido no seguir abriendo un proyecto. */
    var halted by rememberField(false, false, f.path)
    /** Abrir la pantalla siguiente, si al acabar ya se estaba en otra: no se pone encima, se deja a un toque. */
    var next by rememberField<(() -> Unit)?>(null, false, f.path)
    fun open(go: () -> Unit) { if (here?.onTop != false) go() else next = go }
    fun work(job: suspend () -> Unit) { scope.launch { SharedIntake.work(f, job) } }
    var finished by rememberField(false, false, f.path)
    var restoring by rememberField(false, false, f.path)
    /** Hecho, pero no se ha podido escribir en el iPhone: lo recibido se queda y solo se ofrece volver a guardar (repetir lo hecho lo duplicaría). */
    var unsaved by rememberField<String?>(null, false, f.path)
    fun finish(text: String): Boolean {
        if (!store.flush()) { unsaved = text; msg = "No se ha podido guardar. Libera espacio y pulsa «Volver a guardar» sin cerrar AllThis. El archivo sigue aquí."; return false }
        unsaved = null; msg = text; finished = true; onFinished(); SharedIntake.done(f); return true
    }
    fun readText(): String? = if (f.size > 20L * 1024 * 1024) null else AppDisk.readText(f.path)
    AllThisCard(Modifier.fillMaxWidth().testTag("recibido-archivo")) {
        Text(f.name, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("recibido-nombre"))
        Text("${kind.label} · ${formatBytes(f.size)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("recibido-tipo"))
        if (busy) Text(if (halted) "Cancelando…" else "Un momento…", color = AllThisColors.InkSoft)
        if (busy && !halted && kind == SharedKind.ALLEDIT) SubtleButton("Cancelar", { halted = true }, Modifier.testTag("recibido-proyecto-cancelar"))
        unsaved?.let { t -> SubtleButton("Volver a guardar", { finish(t) }, Modifier.testTag("recibido-volver-a-guardar"), icon = AllThisIcons.Check) }
        if (!finished && !busy && !restoring && unsaved == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            when (kind) {
                SharedKind.BACKUP -> SubtleButton("Restaurar esta copia", { restoring = true }, Modifier.testTag("recibido-restaurar"), icon = AllThisIcons.Restore)
                SharedKind.ALLEDIT -> SubtleButton("Abrir en AllEdit", {
                    work { halted = false; com.allthis.ios.data.ProjectFiles.load(f.path) { halted }.fold({ p -> if (finish("Ya es un proyecto de AllEdit: «${p.name}».")) open { go(projectScreen(p.kind, p.id)) } }, { e -> msg = e.message }) }
                }, Modifier.testTag("recibido-proyecto"), icon = AllThisIcons.Image)
                SharedKind.PLAYLIST -> SubtleButton("Añadir a IPTV", {
                    val t = readText() ?: return@SubtleButton run { msg = "No se pudo leer la lista (o pasa de 20 MB)." }
                    val p = M3u.parse(t)
                    if (p.channels.isEmpty()) msg = "La lista no tiene canales que se puedan leer."
                    else { store.addPlaylist(VoiceImport.baseName(f.name).take(60), p.channels, p.epg); finish("Lista añadida a IPTV con ${p.channels.size} canales.") }
                }, Modifier.testTag("recibido-iptv"), icon = AllThisIcons.Tv)
                SharedKind.CALENDAR -> SubtleButton("Añadir al calendario", {
                    val t = readText() ?: return@SubtleButton run { msg = "No se pudo leer el calendario." }
                    val r = store.importIcs(t)
                    if (r.startsWith("Ese archivo no") || r.startsWith("El calendario no")) msg = r else finish(r)
                }, Modifier.testTag("recibido-ics"), icon = AllThisIcons.Calendar)
                SharedKind.CSV -> SubtleButton("Importar extracto", {
                    val t = readText() ?: return@SubtleButton run { msg = "No se pudo leer el CSV." }
                    // El CSV pasa a «Importar extracto», donde se ve todo antes de añadir nada. La copia recibida se queda aquí hasta
                    // que pulses «Quitar de Recibido».
                    SharedHandoff.putCsv(t); go(Screen.CsvImport)
                }, Modifier.testTag("recibido-csv"), icon = AllThisIcons.Bank)
                SharedKind.AUDIO, SharedKind.ZIP, SharedKind.TEXT -> SubtleButton(if (kind == SharedKind.TEXT) "Usar como transcripción" else "Importar como notas de voz", {
                    work {
                        val plan = VoiceImport.run(store, listOf(f.path))
                        if (plan.changed && plan.whole) finish(VoiceImport.message(plan)) else msg = VoiceImport.message(plan) + if (plan.changed) " El archivo sigue en Recibido." else ""
                    }
                }, Modifier.testTag("recibido-voz"), icon = AllThisIcons.Mic)
                SharedKind.PDF, SharedKind.IMAGE -> {
                    // «Leer como nómina» / «Leer como certificado 10-T» (11-dic): se guarda en Documentos y se abre la revisión del
                    // lector. Ninguna nómina ni certificado se guarda hasta que la persona revisa los datos y pulsa «Guardar».
                    fun readAs(cert: Boolean) {
                        if (f.size > Docs.MAX_BYTES) { msg = "Pasa de 200 MB: Documentos no lo admite."; return }
                        work {
                            val bytes = withContext(Dispatchers.Default) { AppDisk.read(f.path, 0, f.size.toInt()) }
                            val doc = when (val r = Docs.import(store, bytes, f.name, "compartido")) {
                                is Docs.Imported.Added -> r.doc
                                is Docs.Imported.Duplicate -> r.existing
                                is Docs.Imported.Failed -> { msg = r.reason; return@work }
                            }
                            val saved = finish(if (cert) "Guardado en Documentos para el lector del certificado 10-T. No se guarda nada más hasta que lo revises."
                                else "Guardado en Documentos para el lector de nóminas. La nómina no se guarda hasta que la revises.")
                            if (saved) open { if (cert) { SharedHandoff.putCertDoc(doc.id); go(Screen.Cert10T) } else { SharedHandoff.putPayslipDoc(doc.id); go(Screen.Payslip) } }
                        }
                    }
                    // «Foto a realidad» (orden 7): la imagen compartida se lee en el iPhone y se proponen acciones; nada se guarda sin confirmar.
                    if (kind == SharedKind.IMAGE) SubtleButton("Convertir en acciones", {
                        if (f.size > 30L * 1024 * 1024) { msg = "La imagen es demasiado grande para leerla."; return@SubtleButton }
                        msg = "Abierta en «Foto a realidad». No se guarda nada hasta que lo confirmes."; finished = true
                        go(Screen.PhotoActions(f.path))
                    }, Modifier.testTag("recibido-acciones"), icon = AllThisIcons.Scan)
                    SubtleButton("Leer como nómina", { readAs(false) }, Modifier.testTag("recibido-nomina"), icon = AllThisIcons.Payslip)
                    SubtleButton("Leer como certificado 10-T", { readAs(true) }, Modifier.testTag("recibido-10t"), icon = AllThisIcons.Payslip)
                }
                else -> Unit
            }
            // También un RAW, que aquí sale como «Archivo». Se trabaja sobre una copia igual, dentro del proyecto.
            if (com.allthis.ios.data.PhotoFormats.ofFile(f.name) != null) SubtleButton("Editar en AllEdit", {
                work { com.allthis.ios.data.PhotoShelf.copyOf(f.path, f.name.substringBeforeLast('.')).fold({ p -> if (finish("Ya es un proyecto de AllEdit: «${p.name}».")) open { go(Screen.PhotoProject(p.id)) } }, { e -> msg = e.message }) }
            }, Modifier.testTag("recibido-alledit"), icon = AllThisIcons.Image)
            if (kind == SharedKind.TEXT) SubtleButton("Apuntar en la bandeja", {
                val t = readText()?.trim()?.take(IncomingLinks.MAX_TEXT)
                if (t.isNullOrBlank()) msg = "El texto está vacío." else { store.captureInbox(t); finish("Apuntado en la bandeja.") }
            }, Modifier.testTag("recibido-texto-bandeja"), icon = AllThisIcons.Inbox)
            if (com.allthis.ios.data.DocCompare.canRead(Docs.mime(f.name)) && (kind == SharedKind.PDF || kind == SharedKind.TEXT || kind == SharedKind.IMAGE)) SubtleButton("Guardar y comparar con otra versión", {
                if (f.size > Docs.MAX_BYTES) { msg = "Pasa de 200 MB: Documentos no lo admite."; return@SubtleButton }
                work {
                    val bytes = withContext(Dispatchers.Default) { AppDisk.read(f.path, 0, f.size.toInt()) }
                    val r = Docs.import(store, bytes, f.name, "compartido")
                    val doc = when (r) { is Docs.Imported.Added -> { store.setDocInbox(r.doc.id, true); r.doc }; is Docs.Imported.Duplicate -> r.existing; is Docs.Imported.Failed -> { msg = r.reason; return@work } }
                    val saved = finish(if (r is Docs.Imported.Duplicate) "Ya estaba en Documentos: «${doc.title}»." else "Guardado en Documentos (en la bandeja hasta que lo organices).")
                    if (saved) open { go(Screen.DocCompare(doc.id)) }
                }
            }, Modifier.testTag("recibido-comparar"), icon = AllThisIcons.Compare)
            if (kind != SharedKind.BACKUP) SubtleButton("Guardar en Documentos", {
                if (f.size > Docs.MAX_BYTES) { msg = "Pasa de 200 MB: Documentos no lo admite."; return@SubtleButton }
                work {
                    val bytes = withContext(Dispatchers.Default) { AppDisk.read(f.path, 0, f.size.toInt()) }
                    val r = Docs.import(store, bytes, f.name, "compartido")
                    when (r) {
                        is Docs.Imported.Added -> { store.setDocInbox(r.doc.id, true); finish("Guardado en Documentos (en la bandeja hasta que lo organices).") }
                        is Docs.Imported.Duplicate -> finish("Ya estaba en Documentos: «${r.existing.title}».")
                        is Docs.Imported.Failed -> msg = r.reason
                    }
                }
            }, Modifier.testTag("recibido-documentos"), icon = AllThisIcons.Files)
            SubtleButton("Quitar de Recibido", { onFinished(); SharedIntake.done(f); TechLog.event("compartir", "descartado"); msg = "Quitado. El original sigue en la app de la que vino."; finished = true },
                Modifier.testTag("recibido-quitar"), color = AllThisColors.Danger)
        }
        if (restoring && !finished) BlockRestoreCard(store, folder = null, refresh = 0, presetPath = f.path, presetName = f.name) { r, path, whole ->
            // Solo se quita de Recibido si se ha restaurado esta copia entera: ni si falló, ni si faltó algo por guardar, ni si se eligió otra.
            if (path == f.path) { if (whole) finish(r) else { msg = r; restoring = false } }
        }
        msg?.let { Text(it, color = if (finished) AllThisColors.SageDeep else AllThisColors.Danger, modifier = Modifier.testTag("recibido-mensaje")) }
        next?.let { go -> if (finished) SubtleButton("Abrir ›", { next = null; go() }, Modifier.testTag("recibido-abrir"), icon = AllThisIcons.Arrow) }
        if (finished) SubtleButton("Listo", onDone, Modifier.testTag("recibido-listo"))
    }
}

/** En la Grabadora: importar audios (sueltos o en ZIP, con su .txt) y transcribir las notas que faltan. */
@Composable
internal fun VoiceImportCard(data: AppData, store: Store, transcribing: MutableState<String?>, onSaved: (String) -> Unit, onError: (String) -> Unit) {
    val scope = rememberOpenScope()
    var busy by transcribing
    val importing by VoiceImport.running.collectAsState()
    val turn by Transcripts.busy.collectAsState()
    val missing = remember(data.files) { VoiceImport.untranscribed(data.files) }
    // Transcribe una a una (iOS no deja varias a la vez); si una falla, se para y lo dice.
    fun transcribeNext(queue: List<String>, done: Int) {
        val id = queue.firstOrNull()
        val f = id?.let { i -> store.data.value.files.firstOrNull { it.id == i } }
        // Borrada mientras se transcribían las demás: se sigue con la siguiente.
        if (id != null && f == null) return transcribeNext(queue.drop(1), done)
        if (f == null) { busy = null; onSaved(if (done == 0) "No había nada que transcribir." else "Transcritas $done nota${if (done == 1) "" else "s"} de voz."); return }
        busy = "Transcribiendo ${done + 1} de ${done + queue.size}…"
        Transcripts.ask(f.path) { t, err ->
            if (t != null) { store.setFileText(f.id, t); transcribeNext(queue.drop(1), done + 1) }
            // Borrada mientras esperaba su turno: se sigue con las demás.
            else if (store.data.value.files.none { it.id == f.id }) transcribeNext(queue.drop(1), done)
            else { busy = null; onError((err ?: "No se pudo transcribir.") + if (done > 0) " ($done ya transcritas)." else "") }
        }
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("voz-importar-tarjeta")) {
        Text("Las notas de voz de Android: en Android, Grabadora › «Exportar todas (ZIP)», y aquí «Importar audio». También vale cualquier m4a, mp3, wav o flac; " +
            "un .txt con el mismo nombre se usa como transcripción (también de una nota que ya tengas sin transcribir).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        (busy ?: if (importing) "Importando…" else if (turn != null) "Transcribiendo…" else null)?.let { Text(it, color = AllThisColors.SageDark, modifier = Modifier.testTag("voz-importando")) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SubtleButton("Importar audio", {
                if (busy != null || importing) return@SubtleButton
                FileIo.pickAny { paths ->
                    if (paths.isEmpty()) return@pickAny
                    scope.launch {
                        val plan = VoiceImport.run(store, paths)
                        if (plan.changed) onSaved(VoiceImport.message(plan)) else onError(VoiceImport.message(plan))
                    }
                }
            }, Modifier.testTag("voz-importar"), icon = AllThisIcons.Download)
            if (missing.isNotEmpty()) SubtleButton("Transcribir las que faltan (${missing.size})", {
                if (busy == null && turn == null && !importing) transcribeNext(missing.map { it.id }, 0)
            }, Modifier.testTag("voz-transcribir-faltan"), icon = AllThisIcons.Text)
        }
    }
}
