package com.allthis.ios.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.VoicePlayback
import com.allthis.ios.data.VoiceNotesList
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.PageRanges
import com.allthis.ios.data.PdfCompress
import com.allthis.ios.data.PdfMergeList
import com.allthis.ios.data.PdfPick
import com.allthis.ios.data.PdfQuality
import com.allthis.ios.data.PhotoClean
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.Time
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.collectAsState
import com.allthis.ios.data.Transcripts
import kotlinx.coroutines.delay

@Composable
private fun FileRow(f: StoredFile, store: Store, extra: @Composable () -> Unit = {}) {
    var renaming by rememberField(false, false, f.id)
    var name by rememberField(f.name, false, f.id)
    var confirm by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth().testTag("archivo")) {
        if (renaming) {
            AllThisTextField(name, { name = it }, "Nombre", Modifier.fillMaxWidth().testTag("renombrar"))
            FlowRow { SubtleButton("Guardar nombre", { store.renameFile(f.id, name); renaming = false }); SubtleButton("Cancelar", { name = f.name; renaming = false }) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Text(listOfNotNull(Format.date(Format.dayOf(f.at)) + " " + Time.hhmm(f.at), f.seconds?.let { Time.clock((it * 1000).toLong()) },
                        f.pages?.let { "$it página${if (it == 1) "" else "s"}" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
                IconButton({ Device.share(f.path) }) { Icon(AllThisIcons.Share, "Compartir", tint = AllThisColors.SageDark) }
                IconButton({ confirm = true }) { Icon(AllThisIcons.Delete, "Borrar", tint = AllThisColors.InkSoft) }
            }
            extra()
            SubtleButton("Renombrar", { name = f.name; renaming = true })
        }
    }
    if (confirm) ConfirmDelete("¿Borrar «${f.name}»? Se borra también el archivo del iPhone.", { confirm = false; store.deleteFile(f.id) }, { confirm = false })
}

// ───────────────────────────── Grabadora ─────────────────────────────

internal const val RECORDING_CUT = "El iPhone ha cortado la grabación (una llamada, otra app o el bloqueo). Se ha guardado lo grabado hasta entonces."

@Composable
fun RecorderScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var path by remember { mutableStateOf<String?>(null) }
    var started by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(0L) }
    var level by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf<String?>(null) }
    var msg by rememberField<String?>(null)
    // La que se está transcribiendo, aunque se pidiera antes de salir y volver: de una en una.
    val turn by Transcripts.busy.collectAsState()
    var copied by remember { mutableStateOf<String?>(null) }
    var saved by rememberField<String?>(null)
    val shown = remember { booleanArrayOf(true) }
    val cards = rememberSaveableStateHolder()
    val importing = rememberField<String?>(null)
    // 9-dic: barra de progreso al reproducir y aviso de volumen bajo, como Android.
    var playProgress by remember { mutableFloatStateOf(0f) }
    var volumeMsg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(playing) {
        playProgress = 0f
        while (playing != null) { playProgress = Device.playbackProgress() ?: playProgress; delay(200) }
    }
    fun stop(cut: Boolean = false) {
        val p = path ?: return
        path = null
        val secs = Device.stopRecording()
        if (secs == null) { Device.delete(p); msg = "La grabación salió vacía."; saved = null }
        else {
            store.addFile(StoredFile("", FileKind.VOICE, "Nota de voz ${Format.date(Format.today().toString())} ${Time.hhmm(Store.now())}", p, Store.now(), seconds = secs))
            saved = "Nota de voz guardada (${Time.clock((secs * 1000).toLong())})."
            if (cut) msg = RECORDING_CUT
        }
    }
    // Si iOS corta la grabación (una llamada), se guarda lo grabado y se dice: el reloj no sigue corriendo como si nada.
    LaunchedEffect(path) { while (path != null) { if (!Device.isRecording()) { stop(cut = true); break }; now = Store.now(); level = Device.recordingLevel(); delay(100) } }
    // 9-dic: salir de la pantalla mientras graba guarda la grabación (como Android). Antes el micrófono seguía encendido y la
    // grabación se quedaba en el iPhone sin aparecer en la lista. También se para lo que esté sonando.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { shown[0] = false; stop(); if (playing != null) Device.stopPlaying() } }
    // Si se borra la nota que está sonando, deja de sonar.
    val voiceIds = data.files.filter { it.kind == FileKind.VOICE }.map { it.id }
    LaunchedEffect(voiceIds, playing) { if (playing != null && playing !in voiceIds) { Device.stopPlaying(); playing = null } }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Grabadora", onBack, icon = nodeStyle("mind.recorder").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    if (path != null) {
                        Text(Time.clock(now - started), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = AllThisColors.Danger, modifier = Modifier.testTag("tiempo-grabando"))
                        LinearProgressIndicator(progress = { level }, modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Parar y guardar", { stop() }, Modifier.fillMaxWidth().testTag("parar"))
                    } else {
                        PrimaryButton("Grabar", {
                            Device.stopPlaying(); playing = null
                            Device.requestMic { ok ->
                                if (!shown[0]) return@requestMic
                                if (!ok) { msg = "Sin permiso de micrófono. Actívalo en Ajustes del iPhone (en LiveContainer, si lo usas)."; return@requestMic }
                                val p = store.newFileName("Grabaciones", "m4a")
                                if (Device.startRecording(p)) { path = p; started = Store.now(); now = started; msg = null; saved = null } else msg = "No se pudo empezar a grabar."
                            }
                        }, Modifier.fillMaxWidth().testTag("grabar"))
                        Text("La grabación se queda en el iPhone. La transcripción se hace en el propio teléfono cuando iOS lo permite.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
            // «Importar audio» y «Transcribir las que faltan» (10-dic, plan 3.4): las notas de voz de Android (ZIP de «Exportar todas»)
            // o cualquier audio suelto, con su .txt como transcripción.
            if (path == null) card(cards, "importar") { VoiceImportCard(data, store, importing, { saved = it; msg = null }) { msg = it } }
            msg?.let { item { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("mensaje-grabadora")) } }
            saved?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDeep, modifier = Modifier.testTag("grabacion-guardada")) } }
            // Las más recientes primero, como en Android.
            val voices = VoiceNotesList.sorted(data.files)
            if (voices.isEmpty() && path == null) item { EmptyState(AllThisIcons.Search, "Sin notas de voz", "Pulsa «Grabar» para guardar una idea, una lista o un recordatorio.") }
            if (voices.isNotEmpty()) item { Text("Tus notas de voz (${voices.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("num-notas-voz")) }
            items(voices, key = { it.id }) { f -> cards.SaveableStateProvider(f.id) {
                FileRow(f, store) {
                    FlowRow {
                        SubtleButton(if (playing == f.id) "Parar" else "Escuchar", {
                            if (playing == f.id) { Device.stopPlaying(); playing = null; volumeMsg = null }
                            else if (Device.play(f.path) { playing = null; volumeMsg = null }) { playing = f.id; volumeMsg = VoicePlayback.volumeWarning(Device.outputVolume()) }
                            else msg = "No se pudo reproducir."
                        }, Modifier.testTag("escuchar"))
                        if (f.text.isBlank()) SubtleButton(if (turn == f.path) "Transcribiendo…" else "Transcribir", {
                            if (turn == null && importing.value == null) {
                                Transcripts.ask(f.path) { t, err -> if (t != null) store.setFileText(f.id, t) else msg = err }
                            }
                        }, Modifier.testTag("transcribir"))
                    }
                    if (playing == f.id) {
                        LinearProgressIndicator(progress = { playProgress }, modifier = Modifier.fillMaxWidth().testTag("progreso-reproduccion"), color = ThemeState.current.accent)
                        Text(VoicePlayback.position(playProgress, f.seconds), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("posicion-reproduccion"))
                        volumeMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("aviso-volumen")) }
                    }
                    if (f.text.isNotBlank()) {
                        Text("«${f.text}»", color = AllThisColors.Ink, modifier = Modifier.testTag("transcripcion"))
                        // Como Android: copiar o compartir el texto y volver a transcribir.
                        FlowRow {
                            SubtleButton("Copiar texto", { Clipboard.copy(f.text); msg = null; copied = f.id }, Modifier.testTag("copiar-transcripcion"), icon = AllThisIcons.Copy)
                            SubtleButton("Compartir texto", { BackupFiles.shareText(f.text) }, Modifier.testTag("compartir-transcripcion"), icon = AllThisIcons.Share)
                        }
                        SubtleButton(if (turn == f.path) "Transcribiendo…" else "Volver a transcribir", {
                            if (turn == null && importing.value == null) {
                                Transcripts.ask(f.path) { t, err -> if (t != null) store.setFileText(f.id, t) else msg = err }
                            }
                        }, Modifier.testTag("retranscribir"))
                        if (copied == f.id) Text("Texto copiado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            } }
        }
    }
}

// ───────────────────────────── Escáner ─────────────────────────────

@Composable
fun ScannerScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var msg by rememberField<String?>(null)
    val cards = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Escanear a PDF", onBack, icon = nodeStyle("files.scanner").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PrimaryButton("Escanear documento", {
                    val p = store.newFileName("Escaneos", "pdf")
                    Device.scanDocument(p) { pages, err ->
                        if (pages != null) { store.addFile(StoredFile("", FileKind.SCAN, "Escaneo ${Format.date(Format.today().toString())} ${Time.hhmm(Store.now())}", p, Store.now(), pages = pages)); msg = null }
                        else msg = err
                    }
                }, Modifier.fillMaxWidth().testTag("escanear-documento"))
                Text("Usa el escáner de iOS: recorta y endereza solo. Varias páginas van al mismo PDF.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            msg?.let { item { Text(it, color = AllThisColors.Danger) } }
            val scans = data.files.filter { it.kind == FileKind.SCAN || it.kind == FileKind.PDF || it.kind == FileKind.IMAGE || it.kind == FileKind.OTHER }
            if (scans.isEmpty()) item { EmptyState(AllThisIcons.Search, "Sin escaneos", "Escanea recibos, contratos o apuntes y compártelos como PDF.") }
            items(scans, key = { it.id }) { f -> cards.SaveableStateProvider(f.id) { FileRow(f, store) } }
        }
    }
}

// ───────────────────────────── PDF e imágenes ─────────────────────────────

@Composable
fun PdfToolsScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var msg by rememberField<String?>(null)
    var source by rememberField<String?>(null)
    var sourcePages by rememberField(0)
    var range by rememberField("")
    var mergeList by rememberField<List<PdfPick>>(emptyList())
    var quality by rememberField(PdfQuality.Good)
    val here = LocalScreenHere.current
    // La hoja de compartir solo se abre con esta pantalla a la vista: nunca encima del bloqueo ni de otra pantalla.
    var toShare by rememberField<List<String>>(emptyList())
    LaunchedEffect(toShare) { if (toShare.isNotEmpty()) { Device.shareMany(toShare); toShare = emptyList() } }
    val cards = rememberSaveableStateHolder()
    fun saved(name: String, path: String, pages: Int?) {
        store.addFile(StoredFile("", FileKind.PDF, name, path, Store.now(), pages = pages))
        msg = "Hecho: «$name». Está en la lista, listo para compartir."
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("PDF e imágenes", onBack, icon = nodeStyle("tools.pdf").icon)
        // Fuera de la lista: dentro quedaba bajo la pantalla y no se veía por qué no se hacía nada.
        msg?.let { Text(it, color = AllThisColors.Ink, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }.testTag("mensaje-pdf")) }
        LazyColumn(Modifier.testTag("pdf-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Unir varios PDF", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Elige los PDF; antes de unir puedes cambiar el orden o quitar alguno.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    mergeList.forEachIndexed { i, f ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().testTag("unir-fila-$i")) {
                            Text("${i + 1}. ${f.name} · ${f.pages} ${if (f.pages == 1) "página" else "páginas"}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink,
                                modifier = Modifier.weight(1f).testTag("unir-nombre-$i"), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (i > 0) IconButton({ mergeList = PdfMergeList.moveUp(mergeList, i) }, Modifier.testTag("unir-subir-$i")) { Icon(AllThisIcons.ArrowUp, "Subir ${f.name}", tint = AllThisColors.InkSoft) }
                            if (i < mergeList.lastIndex) IconButton({ mergeList = PdfMergeList.moveDown(mergeList, i) }, Modifier.testTag("unir-bajar-$i")) { Icon(androidx.compose.material.icons.Icons.Outlined.KeyboardArrowDown, "Bajar ${f.name}", tint = AllThisColors.InkSoft) }
                            IconButton({ mergeList = PdfMergeList.remove(mergeList, i) }, Modifier.testTag("unir-quitar-$i")) { Icon(AllThisIcons.Close, "Quitar ${f.name}", tint = AllThisColors.InkSoft) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SubtleButton(if (mergeList.isEmpty()) "Elegir PDF para unir" else "Añadir más", {
                            Device.pickPdfs(true) { list ->
                                val before = mergeList.size
                                mergeList = PdfMergeList.add(mergeList, list, Device::pdfPageCount)
                                if (list.isNotEmpty() && mergeList.size - before < list.size && mergeList.size >= PdfMergeList.max) msg = "Como mucho ${PdfMergeList.max} PDF en una unión."
                            }
                        }, Modifier.testTag("unir-pdf"))
                        if (mergeList.size >= 2) PrimaryButton("Unir ${mergeList.size} PDF", {
                            val p = store.newFileName("PDF", "pdf")
                            val n = Device.mergePdfs(mergeList.map { it.path }, p)
                            if (n != null) { saved("Unido ${Format.today()}", p, n); mergeList = emptyList() } else msg = "No se pudieron unir (¿alguno está protegido?)."
                        }, Modifier.testTag("unir-ahora"))
                    }
                    if (mergeList.size == 1) Text("Elige al menos dos PDF.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("unir-faltan"))
                    if (mergeList.size >= 2) Text("Total: ${PdfMergeList.totalPages(mergeList)} páginas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Sacar páginas o comprimir", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    SubtleButton(if (source == null) "Elegir un PDF" else "Elegir otro PDF", {
                        Device.pickPdfs(false) { l -> l.firstOrNull()?.let { source = it; sourcePages = Device.pdfPageCount(it); range = "" } }
                    }, Modifier.testTag("elegir-pdf"))
                    source?.let { src ->
                        Text("${src.substringAfterLast('/')} · $sourcePages páginas", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        AllThisTextField(range, { range = it }, "Páginas (p. ej. 1-3, 5)", Modifier.fillMaxWidth().testTag("paginas"),
                            isError = range.isNotBlank() && PageRanges.parse(range, sourcePages) == null)
                        FlowRow {
                            SubtleButton("Sacar páginas", {
                                val pages = PageRanges.parse(range, sourcePages)
                                if (pages == null) msg = "Escribe páginas entre 1 y $sourcePages."
                                else { val p = store.newFileName("PDF", "pdf"); val n = Device.extractPages(src, pages, p); if (n != null) saved("Páginas $range", p, n) else msg = "No se pudo crear el PDF." }
                            }, Modifier.testTag("sacar-paginas"))
                            SubtleButton("Comprimir", {
                                val p = store.newFileName("PDF", "pdf")
                                val before = Device.fileSize(src)
                                val size = Device.compressPdf(src, p, quality)
                                when {
                                    size == null -> msg = "No se pudo comprimir."
                                    // Como Android: si no pesa menos que el original, no se guarda nada.
                                    !PdfCompress.worthKeeping(before, size) -> { Device.delete(p); msg = PdfCompress.notWorthMessage(before!!, size) }
                                    else -> saved(PdfCompress.doneLabel(before, size), p, sourcePages)
                                }
                            }, Modifier.testTag("comprimir"))
                        }
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PdfQuality.entries.forEach { q ->
                                com.allthis.core.designsystem.component.Pill(
                                    if (q == quality) "✓ ${q.label}" else q.label,
                                    Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).clickable(role = androidx.compose.ui.semantics.Role.Button) { quality = q }.semantics { selected = q == quality }.heightIn(min = 40.dp).testTag("calidad-${q.name}"),
                                )
                            }
                        }
                        Text("Comprimir convierte cada página en imagen (${quality.dpi} ppp): ideal para escaneos y fotos; el texto deja de poder seleccionarse. Si no pesa menos que el original, no se guarda.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                }
            }
            card(cards, "firmar") { SignPdfCard(store) { msg = it } }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Quitar la ubicación de fotos", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Elige hasta ${PhotoClean.max} fotos: se crean copias sin GPS ni datos de la cámara y se abren juntas para compartirlas o guardarlas en Fotos. Las originales no se tocan.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    SubtleButton("Elegir fotos", {
                        Device.photosWithoutLocation(PhotoClean.max) { paths, err ->
                            if (here?.open == false) { paths.forEach { runCatching { Device.delete(it) } }; return@photosWithoutLocation }
                            if (paths.isNotEmpty()) toShare = paths
                            if (paths.isNotEmpty() || err != null) msg = PhotoClean.summary(paths.size, err)
                        }
                    }, Modifier.testTag("foto-sin-ubicacion"))
                }
            }
            items(data.files.filter { it.kind == FileKind.PDF }, key = { it.id }) { f -> cards.SaveableStateProvider(f.id) { FileRow(f, store) } }
        }
    }
}
