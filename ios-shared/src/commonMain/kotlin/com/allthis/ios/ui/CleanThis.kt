package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CleanDupes
import com.allthis.ios.data.DupeReview
import com.allthis.ios.data.CleanHistory
import com.allthis.ios.data.CleanItem
import com.allthis.ios.data.CleanRecord
import com.allthis.ios.data.CleanThis
import com.allthis.ios.data.DiskArea
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.MagicBytes
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.Trash
import com.allthis.ios.data.TrashEntry
import com.allthis.ios.data.formatMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class CleanTab(val label: String) { SUMMARY("Resumen"), LARGE("Grandes"), DUPES("Duplicados"), TEMP("Temporales"), TRASH("Papelera") }

private val sizes = listOf(10L, 50L, 100L)

/**
 * CleanThis: la limpieza que iOS permite. Solo archivos de AllThis; revisión manual con selección desmarcable, confirmación y
 * papelera propia antes de borrar de verdad. Los datos de AllThis nunca se pueden seleccionar.
 */
@Composable
fun CleanThisScreen(data: AppData, store: Store, onBack: () -> Unit) {
    // Lo elegido, lo encontrado y lo que se está buscando siguen tras un bloqueo; las confirmaciones de mover y borrar, no. Al salir se corta.
    val scope = rememberScreenWork()
    var tab by rememberField(CleanTab.SUMMARY)
    var space by rememberField<DiskSpace?>(null)
    var items by rememberField<List<CleanItem>?>(null)
    var scanning by rememberField(false)
    var dupes by rememberField<List<List<CleanItem>>?>(null)
    // Duplicados como Android (9-dic): ≥ 64 KB, límites, ilegibles y cancelable. El trabajo publica en MutableStateFlow.
    val dupeSearch by rememberField(remember { com.allthis.ios.data.DupeSearch(scope) })
    /** El resultado que ya se ha pasado a la pantalla: al volver no se marca otra vez lo que se desmarcó. */
    var taken by rememberField<com.allthis.ios.data.DupeScanResult?>(null)
    AtScreenEnd { dupeSearch.cancel(); scope.cancel() }
    val hashing by dupeSearch.running.collectAsState()
    val dupeProgress by dupeSearch.progress.collectAsState()
    val dupeResult by dupeSearch.result.collectAsState()
    var selected by rememberField(setOf<String>())
    var minMb by rememberField(50L)
    var trash by remember { mutableStateOf(Trash.entries()) }
    var trashSel by rememberField(setOf<String>())
    var confirmMove by remember { mutableStateOf(false) }
    var confirmPurge by remember { mutableStateOf(false) }
    var confirmHistory by remember { mutableStateOf(false) }
    var msg by rememberField<String?>(null)
    var keep by rememberField(CleanDupes.Keep.OLDEST)
    // Revisión de duplicados uno a uno (como `ReviewSwiper` de Android); null = no se está revisando.
    var review by rememberField<DupeReview?>(null)
    val inUse = CleanThis.inUse(data)
    val open by NodeLock.unlocked.collectAsState()
    val locked = NodeLock.locked(data, open, Biometrics.kind() != null)

    /** Apunta la limpieza en el historial con el espacio libre MEDIDO antes y después (sin rutas ni nombres). */
    fun record(kind: String, count: Int, bytes: Long, before: DiskSpace?) {
        val after = AppDisk.space()
        space = after
        store.addCleanRecord(CleanRecord(Store.now(), kind, count, bytes, before?.free ?: -1, after?.free ?: -1))
    }

    fun scan() {
        scanning = true
        scope.launch {
            val r = withContext(Dispatchers.Default) { CleanThis.scan(inUse) }
            items = r; dupes = null; scanning = false; review = null; dupeSearch.clear()
            selected = selected.filter { p -> r.any { it.path == p && it.selectable } }.toSet()
            space = AppDisk.space(); trash = Trash.entries()
        }
    }
    LaunchedEffect(Unit) {
        space = AppDisk.space()
        if (items == null) { if (!scanning) scan() } else trashSel = trashSel.filter { id -> trash.any { it.id == id } }.toSet()
    }
    // El resultado llega por el StateFlow; aquí (hilo principal) se pasa a la pantalla.
    LaunchedEffect(dupeResult) {
        val r = dupeResult ?: return@LaunchedEffect
        if (r === taken) return@LaunchedEffect
        taken = r
        if (r.cancelled) { msg = "Búsqueda de duplicados cancelada."; return@LaunchedEffect }
        dupes = r.groups
        selected = selected + r.groups.flatMap { CleanDupes.propose(it, keep) }
        if (r.groups.isEmpty()) msg = "No hay duplicados."
    }

    val all = items.orEmpty()
    val visible: List<CleanItem> = when (tab) {
        CleanTab.LARGE -> CleanThis.large(all, minMb * 1024 * 1024)
        CleanTab.TEMP -> all.filter { it.area != DiskArea.DOCS }
        CleanTab.DUPES -> dupes.orEmpty().flatten()
        else -> emptyList()
    }
    val chosen = all.filter { it.selectable && it.path in selected }

    // Limpiar Fotos (plan 3.7, 10-dic): la fototeca sí se puede revisar con permiso (PhotoKit).
    var photos by rememberField(false)
    if (photos) { PhotoSweepScreen { photos = false }; return }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("CleanThis", onBack, icon = AllThisIcons.CleanDroid)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("explicacion-ios")) {
                    Text("Qué se puede limpiar en iPhone", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                    Text("iOS no deja a ninguna app ver ni borrar los archivos de otras apps (fotos, WhatsApp, descargas de Safari…). Para eso, ve a Ajustes › General › Almacenamiento del iPhone. Aquí se revisan solo los archivos de AllThis.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Text("Nada se borra sin que lo confirmes: primero va a la papelera de AllThis y desde ahí puedes restaurarlo. Tus datos, la Bóveda y las copias están protegidos.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            item { SpaceCard(space, all.sumOf { it.size }, Trash.size()) }
            item { ChoiceChips(CleanTab.entries.toList(), tab, { it.label }, { tab = it; msg = null; if (it == CleanTab.TRASH) trash = Trash.entries() }, Modifier.testTag("pestanas-limpieza")) }
            msg?.let { m -> item { Text(m, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-limpieza")) } }
            if (scanning) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = ThemeState.current.accent) }
            when (tab) {
                CleanTab.SUMMARY -> {
                    val groups = CleanThis.breakdown(all)
                    if (!scanning && all.isEmpty()) item { EmptyState(AllThisIcons.CleanDroid, "Nada que revisar", "AllThis aún no tiene archivos en este iPhone.") }
                    items(groups, key = { it.group.name }) { g ->
                        AllThisCard(Modifier.fillMaxWidth().testTag("grupo")) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(g.group.label, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                                Text("${g.count} · ${MagicBytes.size(g.bytes)}", color = AllThisColors.InkSoft)
                            }
                        }
                    }
                    val prot = all.count { !it.selectable }
                    if (prot > 0) item { Text("$prot archivos protegidos o en uso (no se pueden seleccionar).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("protegidos")) }
                    item { SubtleButton("Volver a analizar", { scan() }, Modifier.testTag("analizar"), icon = AllThisIcons.Refresh) }
                    item {
                        AllThisCard(Modifier.fillMaxWidth().testTag("limpiar-fotos"), onClick = { photos = true }) {
                            Text("Limpiar Fotos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                            Text("Duplicados, fotos parecidas, ráfagas, capturas antiguas y vídeos grandes de tu fototeca. Necesita el permiso de Fotos; nada se borra sin tu confirmación y la de iOS.",
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                    if (data.cleanHistory.isNotEmpty()) {
                        item { Text("Últimas limpiezas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink) }
                        items(data.cleanHistory.take(10), key = { "h-${it.at}-${it.kind}" }) { r ->
                            Text("${formatMillis(r.at)} · ${CleanHistory.line(r)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("limpieza"))
                        }
                        // 9-dic: se pide confirmación (un toque sin querer borraba todo el historial).
                        item { SubtleButton("Borrar el historial de limpiezas", { confirmHistory = true }, Modifier.testTag("borrar-historial-limpieza")) }
                    }
                }
                CleanTab.LARGE -> {
                    item { ChoiceChips(sizes, minMb, { "≥ $it MB" }, { minMb = it }) }
                    if (visible.isEmpty() && !scanning) item { Text("No hay archivos de AllThis de $minMb MB o más.", color = AllThisColors.InkSoft) }
                    items(visible, key = { "g-" + it.path }) { ItemRow(it, locked, it.path in selected) { on -> selected = if (on) selected + it.path else selected - it.path } }
                }
                CleanTab.DUPES -> {
                    item {
                        if (hashing) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val p = dupeProgress
                            Text(if (p == null || p.total == 0) "Comparando huellas…" else "Comparando contenido: ${p.done} de ${p.total}",
                                color = AllThisColors.Ink, modifier = Modifier.testTag("progreso-duplicados"))
                            if (p != null && p.total > 0) LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(Modifier.fillMaxWidth())
                            SubtleButton("Cancelar", { dupeSearch.cancel() }, Modifier.testTag("cancelar-duplicados"), icon = AllThisIcons.Close)
                        } else SubtleButton("Buscar duplicados", {
                            msg = null; dupes = null; review = null
                            dupeSearch.start(all)
                        }, Modifier.testTag("buscar-duplicados"), icon = AllThisIcons.Duplicate)
                    }
                    item { Text("Se comparan los de 64 KB o más, primero por tamaño y después por SHA-256 (como mucho 4000 archivos y 8 GB). Se propone conservar el más antiguo de cada grupo; puedes desmarcar lo que quieras.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                    dupeResult?.takeIf { !it.cancelled }?.let { r -> item {
                        Text(r.note + (if (r.tooSmall > 0) " · ${r.tooSmall} de menos de 64 KB sin mirar" else ""), style = MaterialTheme.typography.bodySmall,
                            color = if (r.unreadable > 0 || r.truncated) AllThisColors.Danger else AllThisColors.InkSoft, modifier = Modifier.testTag("nota-duplicados"))
                    } }
                    dupes?.takeIf { it.isNotEmpty() }?.let { g ->
                        item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${g.size} grupos · se pueden liberar ${MagicBytes.size(CleanDupes.reclaimable(g))} conservando una copia de cada uno.", color = AllThisColors.Ink, modifier = Modifier.testTag("liberable-duplicados"))
                            ChoiceChips(CleanDupes.Keep.entries.toList(), keep, { "Conservar: " + it.label.lowercase() }, { k ->
                                keep = k
                                val paths = g.flatten().map { it.path }.toSet()
                                selected = selected - paths + g.flatMap { CleanDupes.propose(it, k) }
                            }, Modifier.testTag("conservar-duplicados"))
                            if (review == null) SubtleButton("Revisar uno a uno", { review = DupeReview.of(g, keep); msg = null }, Modifier.testTag("revisar-uno-a-uno"), icon = AllThisIcons.Check)
                        } }
                    }
                    review?.let { rv -> item(key = "revision-uno-a-uno") {
                        DupeReviewCard(rv, locked, { review = it }, onMove = { chosen ->
                            // Lo elegido pasa a la selección y se pide la misma confirmación de siempre (nada se mueve sin ella).
                            val reviewed = rv.items.map { it.path }.toSet()
                            selected = selected - reviewed + chosen.map { it.path }
                            review = null
                            if (chosen.isNotEmpty()) confirmMove = true
                        }) { review = null }
                    } }
                    if (review == null) dupes.orEmpty().forEachIndexed { gi, g ->
                        item(key = "dg-$gi") { Text("Grupo ${gi + 1}: ${g.size} copias de ${MagicBytes.size(g.first().size)}", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, modifier = Modifier.testTag("grupo-duplicados")) }
                        items(g, key = { "d-$gi-" + it.path }) { ItemRow(it, locked, it.path in selected) { on -> selected = if (on) selected + it.path else selected - it.path } }
                    }
                }
                CleanTab.TEMP -> {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SubtleButton("Marcar todo", { selected = selected + CleanThis.regenerable(all).map { it.path } }, Modifier.testTag("marcar-temporales"))
                            SubtleButton("Desmarcar", { selected = selected - visible.map { it.path }.toSet() })
                        }
                    }
                    item { Text("Temporales y caché de AllThis (tmp/ y Caches/): se pueden volver a generar.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                    if (visible.isEmpty() && !scanning) item { Text("No hay temporales.", color = AllThisColors.InkSoft) }
                    items(visible, key = { "t-" + it.path }) { ItemRow(it, locked, it.path in selected) { on -> selected = if (on) selected + it.path else selected - it.path } }
                }
                CleanTab.TRASH -> {
                    if (trash.isEmpty()) item { EmptyState(AllThisIcons.Delete, "Papelera vacía", "Lo que muevas aquí desde CleanThis o File Finder se puede restaurar.") }
                    items(trash, key = { "p-" + it.id }) { e -> TrashRow(e, locked, e.id in trashSel, { on -> trashSel = if (on) trashSel + e.id else trashSel - e.id }) {
                        val ok = Trash.restore(e.id)
                        if (ok) store.addCleanRecord(CleanRecord(Store.now(), CleanRecord.RESTORED, 1, e.size))
                        msg = if (ok) "Restaurado: ${CleanThis.shownName(e.area, e.rel, data.lockedNodes.toSet())}" else "No se pudo restaurar."
                        trash = Trash.entries(); trashSel = trashSel - e.id; scan()
                    } }
                    if (trash.isNotEmpty()) item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SubtleButton("Marcar todo", { trashSel = trash.map { it.id }.toSet() })
                            SubtleButton("Borrar definitivamente (${trashSel.size})", { if (trashSel.isNotEmpty()) confirmPurge = true }, Modifier.testTag("borrar-definitivo"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                        }
                    }
                }
            }
        }
        if (tab != CleanTab.TRASH && tab != CleanTab.SUMMARY) {
            Column(Modifier.fillMaxWidth().padding16()) {
                PrimaryButton("Mover a la papelera (${chosen.size} · ${MagicBytes.size(chosen.sumOf { it.size })})", { if (chosen.isNotEmpty()) confirmMove = true },
                    Modifier.fillMaxWidth().testTag("mover-papelera"), enabled = chosen.isNotEmpty(), icon = AllThisIcons.Delete)
            }
        }
    }
    if (confirmMove) ConfirmDialog(
        "¿Mover ${chosen.size} archivos (${MagicBytes.size(chosen.sumOf { it.size })}) a la papelera de AllThis? Podrás restaurarlos desde «Papelera».",
        "Mover", { confirmMove = false },
    ) {
        confirmMove = false
        val before = AppDisk.space()
        val bytesBefore = Trash.size()
        val alone = CleanDupes.orphans(dupes.orEmpty(), chosen.map { it.path }.toSet()) { AppDisk.size(it.path) == it.size }
        val r = Trash.move(chosen.map { it.path } - alone, inUse)
        record(CleanRecord.TRASHED, r.moved, (Trash.size() - bytesBefore).coerceAtLeast(0), before)
        msg = "Movidos a la papelera: ${r.moved}" + (if (r.refused > 0) " · protegidos (no se tocan): ${r.refused}" else "") + (if (r.failed > 0) " · no se pudieron mover: ${r.failed}" else "") +
            (if (alone.isNotEmpty()) " · sin mover: ${alone.size}, porque la copia que se iba a conservar ya no está. Vuelve a buscar duplicados" else "")
        selected = emptySet(); dupes = null; scan()
    }
    if (confirmHistory) ConfirmDialog(
        "¿Borrar el historial de limpiezas (${data.cleanHistory.size})? Solo se borran las cifras del historial: no se toca ningún archivo ni la papelera.",
        "Borrar", { confirmHistory = false },
    ) { confirmHistory = false; store.clearCleanHistory(); msg = "Historial de limpiezas borrado." }
    if (confirmPurge) ConfirmDialog(
        "¿Borrar definitivamente ${trashSel.size} archivos de la papelera? Esto no se puede deshacer.",
        "Borrar", { confirmPurge = false },
    ) {
        confirmPurge = false
        val before = AppDisk.space()
        val bytes = trash.filter { it.id in trashSel }.sumOf { it.size }
        val n = Trash.purge(trashSel)
        record(CleanRecord.PURGED, n, if (n == trashSel.size) bytes else (bytes - Trash.entries().filter { it.id in trashSel }.sumOf { it.size }).coerceAtLeast(0), before)
        msg = "Borrados definitivamente: $n"
        trashSel = emptySet(); trash = Trash.entries(); space = AppDisk.space()
    }
}

private fun Modifier.padding16() = this.padding(16.dp)

@Composable
private fun SpaceCard(space: DiskSpace?, mine: Long, inTrash: Long) {
    AllThisCard(Modifier.fillMaxWidth().testTag("espacio")) {
        Text("Espacio del iPhone", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
        if (space == null || space.total <= 0) Text("No se pudo leer el espacio.", color = AllThisColors.InkSoft)
        else {
            val used = (space.total - space.free).coerceAtLeast(0)
            LinearProgressIndicator(progress = { (used.toFloat() / space.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
            Text("Libre: ${MagicBytes.size(space.free)} de ${MagicBytes.size(space.total)}", color = AllThisColors.Ink, modifier = Modifier.testTag("espacio-libre"))
            space.important?.takeIf { it > space.free }?.let { Text("Disponible si iOS libera lo prescindible: ${MagicBytes.size(it)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        }
        Text("Archivos de AllThis: ${MagicBytes.size(mine)}" + if (inTrash > 0) " · en la papelera: ${MagicBytes.size(inTrash)}" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("espacio-allthis"))
    }
}

@Composable
private fun ItemRow(it: CleanItem, locked: Set<String>, checked: Boolean, onCheck: (Boolean) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag(if (it.selectable) "archivo-limpiable" else "archivo-protegido")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Los protegidos no tienen casilla: nunca se pueden seleccionar.
            if (it.selectable) Checkbox(checked, onCheck, modifier = Modifier.testTag("marcar-${it.name}"))
            Column(Modifier.weight(1f)) {
                Text(CleanThis.shownName(it.area.key, it.rel, locked), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${it.area.label} · ${it.rel.substringBeforeLast('/', "").ifBlank { "carpeta principal" }} · ${MagicBytes.size(it.size)} · ${formatMillis(it.modified)}",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                it.protectedReason?.let { r -> Text("Protegido: $r", style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark) }
            }
        }
    }
}

@Composable
private fun TrashRow(e: TrashEntry, locked: Set<String>, checked: Boolean, onCheck: (Boolean) -> Unit, onRestore: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("en-papelera")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked, onCheck, modifier = Modifier.testTag("marcar-papelera-${e.rel.substringAfterLast('/')}"))
            Column(Modifier.weight(1f)) {
                Text(CleanThis.shownName(e.area, e.rel, locked), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${MagicBytes.size(e.size)} · movido ${formatMillis(e.at)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            SubtleButton("Restaurar", onRestore, Modifier.testTag("restaurar-${e.rel.substringAfterLast('/')}"), icon = AllThisIcons.Restore)
        }
    }
}

@Composable
private fun ConfirmDialog(text: String, action: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        text = { Text(text, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onConfirm, Modifier.testTag("confirmar")) { Text(action, color = AllThisColors.Danger) } },
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

/** Tarjeta de la revisión uno a uno de duplicados: la copia actual, cuál se conserva, decidir y deshacer. */
@Composable
private fun DupeReviewCard(rv: DupeReview, locked: Set<String>, onChange: (DupeReview) -> Unit, onMove: (List<CleanItem>) -> Unit, onClose: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("revision-duplicados")) {
        Text("Revisar uno a uno", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
        val total = rv.items.size
        LinearProgressIndicator(progress = { if (total == 0) 1f else rv.reviewed.toFloat() / total }, modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
        Text("${rv.reviewed} de $total revisados · ${rv.toTrash.size} para la papelera (${MagicBytes.size(rv.toTrashBytes)})",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("progreso-revision"))
        val cur = rv.current
        if (cur != null) {
            fun name(i: CleanItem) = CleanThis.shownName(i.area.key, i.rel, locked)
            Text(name(cur), style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("revision-actual"))
            Text("${MagicBytes.size(cur.size)} · ${formatMillis(cur.modified)} · ${cur.area.label}/${cur.rel.substringBeforeLast('/', "")}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            rv.keptFor[cur.path]?.let { k -> Text("Se conserva la copia «${name(k)}» (${formatMillis(k.modified)}).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Conservar", { onChange(rv.keep()) }, Modifier.weight(1f).testTag("revisar-conservar"), icon = AllThisIcons.Check)
                SubtleButton("A la papelera", { onChange(rv.trash()) }, Modifier.weight(1f).testTag("revisar-papelera"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            }
        } else {
            Text("Revisión terminada. Todavía no se ha movido nada: lo elegido irá a la papelera de AllThis, desde donde se puede restaurar.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("revision-terminada"))
            PrimaryButton(if (rv.toTrash.isEmpty()) "Nada elegido para la papelera" else "Mover ${rv.toTrash.size} a la papelera", { onMove(rv.toTrash) },
                Modifier.fillMaxWidth().testTag("revision-mover"), enabled = rv.toTrash.isNotEmpty(), icon = AllThisIcons.Delete)
        }
        if (rv.canUndo) SubtleButton("Deshacer la última decisión", { onChange(rv.undo()) }, Modifier.testTag("revisar-deshacer"), icon = AllThisIcons.Undo)
        SubtleButton("Salir sin mover nada", onClose, Modifier.testTag("revisar-salir"))
    }
}
