package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FileTypeBadge
import com.allthis.core.designsystem.component.LockedPanel
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.Docs
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.ios.data.Store
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultItem
import com.allthis.ios.data.VaultMeta
import com.allthis.ios.data.LongText
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bóveda cifrada: notas y archivos con AES-256-GCM y la clave en el Llavero. Se abre con Face ID o el código y se cierra al salir
 * de la pantalla o al pasar la app a segundo plano.
 */
@Composable
fun VaultScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val unlocked by Vault.unlocked.collectAsState()
    var msg by remember { mutableStateOf<String?>(null) }
    // Al salir de la bóveda la clave se olvida.
    DisposableEffect(Unit) { onDispose { Vault.lock() } }

    if (!unlocked) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Bóveda", onBack, icon = AllThisIcons.Vault)
            Box(Modifier.weight(1f).testTag("boveda-cerrada")) {
                LockedPanel(
                    "Bóveda cerrada",
                    if (Vault.isSetUp(data)) "Lo que guardas aquí está cifrado. Se abre con Face ID o el código del iPhone."
                    else "Guarda notas y archivos cifrados (AES-256) con una clave que solo está en el Llavero de este iPhone. Se abre con Face ID o el código.",
                    onUnlock = { Vault.unlock(store) { e -> msg = e } },
                    error = msg,
                    buttonLabel = if (Vault.isSetUp(data)) "Abrir" else "Crear la bóveda",
                )
            }
            if (Vault.isKeyProblem(msg)) AllThisCard(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Lo guardado con la clave perdida se queda en la lista como «no se puede abrir» (no se borra). Puedes seguir con una clave nueva y recuperar después tu copia de la bóveda.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                SubtleButton("Seguir con una clave nueva", { Vault.startOver(store); Vault.unlock(store) { e -> msg = e } }, Modifier.testTag("boveda-clave-nueva"), icon = AllThisIcons.Key)
            }
        }
        return
    }
    VaultOpenScreen(data, store, onBack)
}

@Composable
private fun VaultOpenScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var msg by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<Pair<String?, VaultMeta>?>(null) }
    var file by remember { mutableStateOf<VaultItem?>(null) }
    var confirm by remember { mutableStateOf<VaultItem?>(null) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var confirmOut by remember { mutableStateOf<VaultItem?>(null) }
    // «Rellenar» con lo leído en el documento: qué elemento se está revisando y los datos de antes para «Deshacer».
    var reviewing by remember { mutableStateOf<String?>(null) }
    var undo by remember { mutableStateOf<Pair<String, VaultMeta>?>(null) }
    // Resultado de «Sacar a Documentos» (pasa por Dispatchers.Default): llega por un flujo y se enseña en el hilo de Compose.
    val outResult = remember { MutableStateFlow<Vault.OutResult?>(null) }
    val out by outResult.collectAsState()
    LaunchedEffect(out) { out?.let { msg = it.message; busy = false; if (it.docId != null) file = null; outResult.value = null } }

    fun takeOut(item: VaultItem) {
        if (busy) return
        busy = true; msg = null
        scope.launch { outResult.value = Vault.toDocuments(store, item.id) }
    }

    // Lo que sigue a un trabajo de fondo (copiar, recuperar, añadir) pasa por un flujo y se hace en el hilo de Compose, como «Sacar».
    val afterFlow = remember { MutableStateFlow<(() -> Unit)?>(null) }
    val after by afterFlow.collectAsState()
    LaunchedEffect(after) { after?.let { afterFlow.value = null; it() } }

    /** [work] fuera del hilo principal y con su propia clave (pedida aquí, en el principal); [then], de vuelta en él. */
    fun <T> background(work: (Vault.Session) -> T, then: (Result<T>) -> Unit) {
        val s = try { Vault.session() } catch (e: IllegalStateException) { msg = e.message; return }
        busy = true
        scope.launch {
            val r = try { Result.success(withContext(Dispatchers.Default) { work(s) }) }
                catch (e: CancellationException) { throw e } catch (e: Throwable) { Result.failure(e) } finally { s.end() }
            afterFlow.value = { busy = false; then(r) }
        }
    }

    // 9-dic: «Comprobar copia» (descifra fuera del hilo principal; el resultado llega por un flujo).
    val verifyResult = remember { MutableStateFlow<Vault.Verified?>(null) }
    val verified by verifyResult.collectAsState()
    LaunchedEffect(verified) {
        verified?.let { v -> busy = false; msg = v.message; if (v.ok) Vault.markVerified(store); verifyResult.value = null }
    }
    // 9-dic: «Enseñar» un archivo de la bóveda a pantalla completa (descifrado solo en memoria).
    val showFlow = remember { MutableStateFlow<Pair<String, ShowContent>?>(null) }
    val showing by showFlow.collectAsState()
    showing?.let { (t, c) -> ShowScreen(t, c) { showFlow.value = null }; return }

    if (note == null) confirmOut?.let { item ->
        val m = Vault.meta(item)
        AlertDialog(
            onDismissRequest = { confirmOut = null },
            containerColor = AllThisColors.Surface,
            text = {
                Text("¿Sacar «${m?.title ?: "este elemento"}» de la bóveda a Documentos? Quedará sin cifrar (sale en la búsqueda y en la copia general). " +
                    "Se quita de la bóveda solo cuando la copia en Documentos se haya guardado y comprobado.", color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge)
            },
            confirmButton = { TextButton({ confirmOut = null; takeOut(item) }, Modifier.testTag("confirmar-sacar")) { Text("Sacar a Documentos", color = AllThisColors.Ink) } },
            dismissButton = { TextButton({ confirmOut = null }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }

    note?.let { (id, m) ->
        VaultNoteScreen(id, m, store, onToDocs = id?.let { i -> { note = null; confirmOut = store.data.value.vault.firstOrNull { it.id == i } } }) { note = null }
        return
    }

    fun addFiles(paths: List<Pair<String, String>>) {
        if (paths.isEmpty()) return
        // Leer y cifrar fuera del hilo principal; anotarlo en los datos, en el principal.
        background({ s ->
            try { Vault.prepareFiles(paths, s) }
            // Las copias temporales sin cifrar se borran siempre, también si se cierra la bóveda (los originales de Archivos o Fotos no se tocan).
            finally { paths.forEach { (p, _) -> runCatching { Device.delete(p) } } }
        }) { r ->
            r.onSuccess { list ->
                list.forEach { Vault.commitFile(store, it) }
                msg = if (list.size == paths.size) "Guardado cifrado en la bóveda." else "${paths.size - list.size} archivo(s) no se pudieron guardar."
            }.onFailure { msg = it.message ?: "No se pudo guardar en la bóveda." }
        }
    }

    val entries = data.vault.map { it to Vault.meta(it) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Bóveda", onBack, icon = AllThisIcons.Vault)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Nota", { note = null to VaultMeta(VaultMeta.NOTE, "") }, Modifier.testTag("boveda-nota"), icon = AllThisIcons.Note)
                        SubtleButton(if (busy) "Cifrando…" else "Archivo", { if (!busy) FileIo.pickAny { l -> addFiles(l.map { it to it.substringAfterLast('/') }) } }, Modifier.testTag("boveda-archivo"), icon = AllThisIcons.Attach)
                        SubtleButton("Foto", { if (!busy) Device.photoWithoutLocation { p, e -> if (p != null) addFiles(listOf(p to "Foto ${Format.today()}.jpg")) else if (e != null) msg = e } }, Modifier.testTag("boveda-foto"), icon = AllThisIcons.Photo)
                    }
                    SubtleButton("Cerrar la bóveda", { Vault.lock() }, Modifier.testTag("cerrar-boveda"), icon = AllThisIcons.Lock)
                }
            }
            msg?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("mensaje-boveda")) { Text(m, color = AllThisColors.Ink) } } }
            if (entries.isEmpty()) item { EmptyState(AllThisIcons.Vault, "Bóveda vacía", "Añade notas, fotos o archivos que quieras tener cifrados.") }
            items(entries, key = { it.first.id }) { (item, m) ->
                AllThisCard(Modifier.fillMaxWidth().testTag("elemento-boveda"), onClick = {
                    when {
                        m == null -> msg = "Este elemento no se puede abrir con la clave actual (se cifró con otra). No se ha borrado."
                        m.kind == VaultMeta.NOTE -> note = item.id to m
                        else -> file = item
                    }
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (m?.kind == VaultMeta.FILE) FileTypeBadge(m.mime) else FileTypeBadge("text/plain")
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(m?.title ?: "No se puede abrir", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(if (m?.kind == VaultMeta.FILE) formatBytes(m.size) else if (m?.url?.isNotBlank() == true) "Enlace" else "Nota",
                                m?.category?.ifBlank { null }, Format.date(Format.dayOf(item.at))).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            // Caducidad del documento (cifrada con él), como la pastilla de Android.
                            Docs.expiryText(m?.expires, Format.today())?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = AllThisColors.SageDark, modifier = Modifier.testTag("boveda-caducidad")) }
                        }
                    }
                    if (file?.id == item.id && m != null) {
                        listOfNotNull(m.reference.ifBlank { null }?.let { "Referencia: $it" }, m.tags.takeIf { it.isNotEmpty() }?.joinToString(", ") { "#$it" }, m.note.ifBlank { null })
                            .forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink) }
                        DateField("Caduca", m.expires, { Vault.setExpiry(store, item, it, m.remindDays, m.noReminder) }, Modifier.testTag("boveda-caduca"), allowClear = true)
                        if (m.expires != null) ChoiceChips(listOf(0) + Docs.remindChoices, if (m.noReminder) 0 else m.remindDays, { if (it == 0) "Sin aviso" else "$it días antes" },
                            { Vault.setExpiry(store, item, m.expires, if (it == 0) m.remindDays else it, it == 0) })
                    }
                    fun withPlain(use: (ByteArray) -> Unit) = scope.launch {
                        val s = Vault.session()
                        val b = try { withContext(Dispatchers.Default) { Vault.fileBytes(item, s) } } finally { s.end() }
                        // Se cerró mientras se descifraba (al salir de la app): ya no se enseña.
                        if (!s.open) return@launch
                        if (b != null) use(b) else msg = "El archivo falta o se ha modificado: no se puede descifrar."
                    }
                    if (file?.id == item.id && m != null) FlowRow {
                        SubtleButton("Ver", { withPlain { FileIo.previewBytes(it, m.fileName) } }, Modifier.testTag("ver-boveda"), icon = AllThisIcons.Visibility)
                        SubtleButton("Compartir", { withPlain { FileIo.shareBytes(it, m.fileName) } }, icon = AllThisIcons.Share)
                        SubtleButton("Borrar", { confirm = item }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                    }
                    if (file?.id == item.id && m != null && com.allthis.ios.data.ShowMode.canShow(m.mime))
                        SubtleButton("Enseñar", { withPlain { b -> com.allthis.ios.data.ScreenShow.pages(b, m.mime) { p, e -> if (p != null) showFlow.value = m.title to ShowContent.Pages(p) else msg = e } } },
                            Modifier.testTag("ensenar-boveda"), icon = AllThisIcons.Visibility)
                    // 9-dic: lo que se lee en su texto (DNI, pasaporte…). «Rellenar» enseña cada dato que cambiaría y no guarda nada
                    // hasta «Guardar cambios»; después se puede deshacer (vuelven los datos de antes, también cifrados).
                    if (file?.id == item.id && m != null && m.ocrGap.isNotEmpty()) Text(m.ocrGap, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("boveda-falta"))
                    if (file?.id == item.id && m != null && m.ocr.isNotBlank()) {
                        val f = remember(item.id, m.ocr) { com.allthis.ios.data.DocFields.extract(m.ocr, Format.today()) }
                        val diff = com.allthis.ios.data.DocFields.differences(f, m.category, m.reference, m.expires, if (m.noReminder) -1 else m.remindDays)
                        if (diff.isNotEmpty() && reviewing != item.id) {
                            Text("Encontrado en el documento: " + diff.filter { it.first != "Tipo" }.joinToString(" · ") { "${it.first.lowercase()} ${it.second}" },
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("boveda-encontrado"))
                            SubtleButton("Rellenar", { reviewing = item.id }, Modifier.testTag("boveda-rellenar"), icon = AllThisIcons.Check)
                        }
                        if (diff.isNotEmpty() && reviewing == item.id) Column(Modifier.testTag("boveda-revisar")) {
                            Text("Se cambiará (revísalo antes de guardar):", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            diff.forEach { (k, v) ->
                                val before = when (k) {
                                    "Categoría" -> m.category; "Número" -> m.reference; "Caduca" -> m.expires?.let(Format::date).orEmpty()
                                    "Aviso" -> if (m.noReminder || m.expires == null) "sin aviso" else "${m.remindDays} días antes"; else -> ""
                                }
                                Text("$k: $v" + if (before.isNotBlank() && k != "Tipo") " (ahora: $before)" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
                            }
                            FlowRow {
                                SubtleButton("Guardar cambios", {
                                    undo = item.id to m
                                    Vault.applyFound(store, item, f.number, f.expires, f.remindDays?.takeIf { f.expires != null }, f.category)
                                    reviewing = null
                                    msg = "Guardado y cifrado con el documento. Si algo no estaba bien, pulsa «Deshacer»."
                                }, Modifier.testTag("boveda-guardar-encontrado"), icon = AllThisIcons.Check)
                                SubtleButton("Cancelar", { reviewing = null }, Modifier.testTag("boveda-cancelar-encontrado"), color = AllThisColors.InkSoft)
                            }
                        }
                    }
                    if (file?.id == item.id) undo?.takeIf { it.first == item.id }?.let { (id, old) ->
                        SubtleButton("Deshacer lo rellenado", { Vault.restoreMeta(store, id, old); undo = null; msg = "Se han vuelto a poner los datos de antes." },
                            Modifier.testTag("boveda-deshacer"), icon = AllThisIcons.Restore)
                    }
                    if (file?.id == item.id && m != null) SubtleButton(if (busy) "Sacando…" else "Sacar a Documentos", { if (!busy) confirmOut = item },
                        Modifier.testTag("sacar-boveda"), icon = AllThisIcons.LockOpen)
                    if (m == null) SubtleButton("Borrar", { confirm = item }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Importante", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text(
                        "La clave solo está en el Llavero de este iPhone. Si se borra AllThis, se restablece el iPhone o cambias de teléfono, " +
                            "lo de la bóveda no se puede recuperar salvo con una copia de la bóveda. La copia general de Ajustes y Google Drive no la incluyen.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                    )
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Copia de la bóveda", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Se cifra con la contraseña que pongas (AES-256 y PBKDF2, el mismo formato .allthis de Android). Nunca se guarda en claro. Sin la contraseña no se puede abrir.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    // 9-dic: cuándo fue la última copia, cuántos cambios hay desde entonces y si se comprobó.
                    Text(com.allthis.ios.data.VaultBackup.status(data, Store.now()), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink,
                        modifier = Modifier.padding(top = 4.dp).testTag("boveda-copia-estado"))
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(password, { password = it }, "Contraseña de la copia (mín. ${Vault.MIN_PASSWORD})", Modifier.testTag("clave-copia-boveda"), password = true)
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(if (busy) "Cifrando…" else "Exportar copia cifrada", {
                        if (busy) return@PrimaryButton
                        if (password.length < Vault.MIN_PASSWORD) { msg = "La contraseña debe tener al menos ${Vault.MIN_PASSWORD} caracteres."; return@PrimaryButton }
                        val pw = password
                        // Se cifra fuera del hilo principal sin tocar los datos; la copia solo se anota (y se pone a cero el
                        // contador de cambios) cuando la hoja de compartir dice que se guardó. Si se cancela, no cuenta.
                        background({ s -> Vault.exportCopy(store, pw, s = s) }) { r ->
                            r.onSuccess { copy ->
                                password = ""
                                msg = "Copia de la bóveda preparada. Guárdala en Archivos o iCloud Drive y recuerda la contraseña."
                                FileIo.shareBytesThen(copy.bytes, "AllThis-boveda-${Format.today()}.allthis") { saved ->
                                    if (saved) { Vault.markSaved(store, copy); msg = "Copia de la bóveda guardada. Recuerda la contraseña: sin ella no se puede abrir." }
                                    else msg = "No se ha guardado la copia: la bóveda sigue sin copia de estos cambios."
                                }
                            }.onFailure { msg = it.message ?: "No se pudo preparar la copia." }
                        }
                    }, Modifier.fillMaxWidth().testTag("exportar-boveda"), icon = AllThisIcons.Backup)
                    // El resultado, también aquí: la tarjeta de arriba puede quedar fuera de la vista al pulsar este botón (16-dic).
                    msg?.let { Text(it, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).testTag("boveda-copia-resultado")) }
                    SubtleButton("Recuperar una copia", {
                        if (busy) return@SubtleButton
                        if (password.isEmpty()) { msg = "Escribe primero la contraseña de la copia."; return@SubtleButton }
                        val pw = password
                        BackupFiles.pickBytes { bytes ->
                            if (bytes == null) return@pickBytes
                            background({ s -> Vault.prepareImport(store, bytes, pw, s) }) { r ->
                                password = ""
                                msg = r.fold({ Vault.commitImport(store, it) }, { it.message ?: "No se pudo recuperar la copia. No se ha cambiado nada." })
                            }
                        }
                    }, Modifier.testTag("recuperar-boveda"), icon = AllThisIcons.Restore)
                    // «Comprobar copia»: abre una copia con su contraseña y mira que todo se puede abrir, sin añadir nada.
                    SubtleButton(if (busy) "Comprobando…" else "Comprobar una copia", {
                        if (busy) return@SubtleButton
                        if (password.isEmpty()) { msg = "Escribe primero la contraseña de la copia que quieres comprobar."; return@SubtleButton }
                        val pw = password
                        BackupFiles.pickBytes { bytes ->
                            if (bytes == null) return@pickBytes
                            busy = true; msg = null
                            scope.launch { verifyResult.value = withContext(Dispatchers.Default) { Vault.verifyBytes(bytes, pw) }; password = "" }
                        }
                    }, Modifier.testTag("comprobar-boveda"), icon = AllThisIcons.Check)
                    Text("Comprobar no cambia nada: solo dice si la copia se abre con esa contraseña y si está entera.",
                        style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                }
            }
        }
    }
    confirm?.let { item ->
        ConfirmDelete("¿Borrar «${Vault.meta(item)?.title ?: "este elemento"}» de la bóveda? No se puede deshacer.", { confirm = null; if (Vault.delete(store, item.id)) file = null else msg = Vault.NOT_SAVED }, { confirm = null })
    }
}

@Composable
private fun VaultNoteScreen(id: String?, m: VaultMeta, store: Store, onToDocs: (() -> Unit)?, onBack: () -> Unit) {
    var title by remember { mutableStateOf(m.title) }
    var body by remember { mutableStateOf(m.body) }
    var confirm by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (id == null) "Nota cifrada" else LongText.bar(title.ifBlank { "Nota" }), onBack)
        // 9-dic: se desplaza; con una nota larga «Guardar cifrado» quedaba fuera de la pantalla y no se podía guardar.
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisTextField(title, { title = it.take(LongText.MAX_TITLE) }, "Título", Modifier.testTag("boveda-titulo"))
            AllThisTextField(body, { body = it }, "Texto", Modifier.testTag("boveda-texto"), singleLine = false, minLines = 6)
            if (onToDocs != null) SubtleButton("Sacar a Documentos (sin cifrar)", onToDocs, Modifier.testTag("sacar-nota"), icon = AllThisIcons.LockOpen)
            if (id != null) SubtleButton("Borrar", { confirm = true }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            problem?.let { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("nota-problema")) }
        }
        FormSaveBar {
            PrimaryButton("Guardar cifrado", { Vault.saveNote(store, id, title, body); onBack() }, Modifier.fillMaxWidth().testTag("guardar-boveda"), enabled = title.isNotBlank() || body.isNotBlank())
        }
    }
    if (confirm && id != null) ConfirmDelete("¿Borrar esta nota de la bóveda? No se puede deshacer.", { confirm = false; if (Vault.delete(store, id)) onBack() else problem = Vault.NOT_SAVED }, { confirm = false })
}
