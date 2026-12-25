package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.ios.data.Format
import com.allthis.ios.data.Note
import com.allthis.ios.data.NoteFilter
import com.allthis.ios.data.NoteMeta
import com.allthis.ios.data.NotesLogic
import com.allthis.ios.data.Time
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.Feedback
import com.allthis.ios.data.HapticKind
import com.allthis.ios.data.LotEnd
import com.allthis.ios.data.LotReport
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskLots
import com.allthis.ios.data.favoriteNotes
import com.allthis.ios.data.fileNotes
import com.allthis.ios.data.trashNotes
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalFocusManager

// ---------- Notas: color, carpeta, etiquetas, fijadas y favoritas, como en Android ----------

@Composable
fun NotesScreen(notes: List<Note>, onOpen: (String?) -> Unit, onPin: (String) -> Unit, onBack: () -> Unit, onFav: (String) -> Unit = {}, store: Store? = null) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<NoteFilter>(NoteFilter.All) }
    val folders = NotesLogic.folders(notes)
    // Si la carpeta elegida se queda vacía o ya no hay favoritas, se vuelve a «Todas», y del todo: si no, el filtro volvería solo al crearla otra vez.
    val current = filter.let { f -> if (f is NoteFilter.Folder && f.name !in folders || f == NoteFilter.Favorites && notes.none { it.favorite }) NoteFilter.All else f }
    if (current != filter) filter = current
    val shown = remember(notes, current, query) { NotesLogic.visible(notes, current, query) }
    // Elegir varias: carpeta, favoritas o borrar de una vez, con un solo «Deshacer».
    val pick = remember { PickState() }
    var filing by remember { mutableStateOf(false) }
    var trashing by remember { mutableStateOf(false) }
    val notice = LocalBottomNotice.current
    val scroll = rememberLazyListState()
    val focus = LocalFocusManager.current
    val ids = remember(shown) { shown.map { it.id } }
    val chosen = pick.now(ids).toSet().let { c -> shown.filter { it.id in c } }
    val show: (NoteFilter) -> Unit = { filter = it; pick.clear() }
    val act: ((Set<String>) -> LotReport) -> Unit = { change ->
        pick.run(ids) { some ->
            val r = change(some)
            if (r.end == LotEnd.DONE) { store?.let { Feedback.play(it.data.value, HapticKind.SUCCESS) }; null } else r.text
        }
    }
    OverrideBack(pick.on) { pick.stop() }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Notas", { if (pick.on) pick.stop() else onBack() }, icon = AllThisIcons.Notes) {
            if (!pick.on) IconButton({ onOpen(null) }) { Icon(AllThisIcons.Add, "Nueva nota", tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.weight(1f).testTag("lista-notas"), scroll, contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + if (pick.on) 0.dp else notice.space), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "buscar") { AllThisTextField(query, { query = it; pick.clear() }, "Buscar en las notas", Modifier.fillMaxWidth(), leading = AllThisIcons.Search) }
            if (notes.any { it.favorite } || folders.isNotEmpty()) item(key = "filtros") {
                Row(Modifier.horizontalScroll(rememberScrollState()).testTag("filtros-notas"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill("Todas", current == NoteFilter.All) { show(NoteFilter.All) }
                    FilterPill("Favoritas", current == NoteFilter.Favorites, AllThisIcons.StarFilled) { show(if (current == NoteFilter.Favorites) NoteFilter.All else NoteFilter.Favorites) }
                    folders.forEach { f ->
                        val sel = current == NoteFilter.Folder(f)
                        FilterPill(f, sel, AllThisIcons.Files) { show(if (sel) NoteFilter.All else NoteFilter.Folder(f)) }
                    }
                }
            }
            if (!pick.on && store != null && shown.isNotEmpty()) item(key = "elegir") {
                SubtleButton("Seleccionar", { focus.clearFocus(); pick.start(); scroll.requestScrollToItem(0) }, Modifier.heightIn(min = 48.dp).testTag("elegir-empezar"), icon = AllThisIcons.Check)
            }
            if (shown.isEmpty()) item(key = "vacio") {
                EmptyState(AllThisIcons.Notes, if (notes.isEmpty()) "Sin notas" else "Nada coincide", if (notes.isEmpty()) "Pulsa + para escribir la primera." else "Prueba con otras palabras o quita el filtro.")
            }
            items(shown, key = { it.id }) { n ->
                if (pick.on) PickRow(n.id in pick, { pick.toggle(n.id) }, Modifier.testTag("elegir-nota-${n.id}")) { NoteText(n) }
                else NoteRow(n, { onOpen(n.id) }, { onPin(n.id) }, { onFav(n.id) })
            }
        }
        if (pick.on && store != null) {
            val unfav = chosen.isNotEmpty() && chosen.all { it.favorite }
            PickBar(chosen.size, shown.size, "Toca las notas que quieras", pick.message, { pick.all(ids) }, { pick.stop() }, listOf(
                PickAction("Carpeta", AllThisIcons.Files, "elegir-carpeta") { filing = true },
                PickAction(if (unfav) "Quitar de favoritas" else "A favoritas", if (unfav) AllThisIcons.StarFilled else AllThisIcons.Star, "elegir-favoritas") { act { store.favoriteNotes(it, !unfav) } },
                PickAction("Borrar", AllThisIcons.Delete, "elegir-borrar", danger = true) { if (chosen.size >= TaskLots.ASK_FROM) trashing = true else act(store::trashNotes) },
            ))
        }
    }
    // Si lo elegido desaparece con la pregunta abierta, la pregunta se cierra.
    if (filing && store != null && pick.on && chosen.isNotEmpty()) NoteFolderDialog(chosen, folders, { f -> filing = false; act { store.fileNotes(it, f) } }) { filing = false }
    else filing = false
    if (trashing && store != null && pick.on && chosen.isNotEmpty()) TaskTrashDialog(chosen.size, "notas", { trashing = false; act(store::trashNotes) }) { trashing = false }
    else trashing = false
}

/** Título, principio del texto, etiquetas, carpeta y fecha: lo mismo en la lista y al elegir varias. */
@Composable
private fun NoteText(n: Note) {
    Text(n.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
    if (n.tags.isNotEmpty()) Text(n.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium, color = EventPalettes.byKey(n.color).accent)
    val meta = listOfNotNull(n.folder.takeIf { it.isNotBlank() }?.let { "▸ $it" }, n.updatedAt.takeIf { it > 0 }?.let { Format.date(Time.local(it).date.toString()) })
    if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
}

@Composable
private fun FilterPill(text: String, selected: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Pill(text, Modifier.pressable(onClick = onClick).semantics { contentDescription = if (selected) "Filtro activo: $text" else "Filtrar: $text" },
        container = if (selected) AllThisColors.SageContainer else AllThisColors.Surface, content = if (selected) AllThisColors.SageDeep else AllThisColors.InkSoft, icon = icon)
}

@Composable
private fun NoteRow(n: Note, onOpen: () -> Unit, onPin: () -> Unit, onFav: () -> Unit) {
    val pal = EventPalettes.byKey(n.color)
    val buttons: @Composable () -> Unit = {
        IconButton(onFav) {
            Icon(if (n.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (n.favorite) "Quitar de favoritas: ${n.title.ifBlank { "Sin título" }}" else "Favorita: ${n.title.ifBlank { "Sin título" }}",
                tint = if (n.favorite) AllThisColors.Yellow else AllThisColors.InkMuted)
        }
        IconButton(onPin) {
            // Con el título: VoiceOver ya no lee una lista de «Fijar» iguales.
            Icon(AllThisIcons.Pin, (if (n.pinned) "Desfijar: " else "Fijar: ") + n.title.ifBlank { "Sin título" }, tint = if (n.pinned) AllThisColors.SageDark else AllThisColors.InkMuted)
        }
    }
    // Con letra grande los botones van debajo: al lado dejaban el título en cinco letras.
    val big = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.4f
    AllThisCard(Modifier.fillMaxWidth().testTag("nota"), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Marca del color de la nota (en Android, toda la tarjeta lleva ese color).
            androidx.compose.foundation.layout.Box(Modifier.size(6.dp, 40.dp).clip(RoundedCornerShape(3.dp)).background(pal.accent))
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) { NoteText(n) }
            if (!big) buttons()
        }
        if (big) Row(Modifier.fillMaxWidth(), Arrangement.End) { buttons() }
    }
}

@Composable
fun NoteEditScreen(
    note: Note?, isNew: Boolean, onSave: (id: String?, title: String, body: String, meta: NoteMeta?) -> String, onDelete: () -> Unit, onBack: () -> Unit,
    /** «Relacionado», al final: solo con la nota ya guardada. */
    footer: @Composable (Note) -> Unit = {},
) {
    var title by remember { mutableStateOf(note?.title.orEmpty()) }
    var body by remember { mutableStateOf(note?.body.orEmpty()) }
    var meta by remember { mutableStateOf(NoteMeta.of(note)) }
    // Como en Notas de iPhone: lo escrito se guarda solo al salir (con la flecha o deslizando); nada se pierde.
    var savedTitle by remember { mutableStateOf(note?.title.orEmpty()) }
    var savedBody by remember { mutableStateOf(note?.body.orEmpty()) }
    var savedMeta by remember { mutableStateOf(NoteMeta.of(note)) }
    // Agitar con la nota abierta deshace el cambio hecho a varias: lo que aquí no se ha tocado sigue a lo guardado. Si no, guardar el texto lo devolvería.
    val stored = NoteMeta.of(note)
    if (note != null && stored != savedMeta) { meta = meta.follow(savedMeta, stored); savedMeta = stored }
    var deleted by remember { mutableStateOf(false) }
    var noteId by remember { mutableStateOf(note?.id) }
    // Lo mismo con el título y el texto: puede estar abierta dos veces (nota → documento → la misma nota) o volver de la papelera.
    var seen by remember { mutableStateOf(note) }
    if (note != null && note != seen) {
        if (title == savedTitle) title = note.title
        if (body == savedBody) body = note.body
        savedTitle = note.title; savedBody = note.body; noteId = note.id; seen = note
    }
    val latestSave by rememberUpdatedState(onSave)
    val currentTitle by rememberUpdatedState(title)
    val currentBody by rememberUpdatedState(body)
    val currentMeta by rememberUpdatedState(meta)
    val saveIfChanged = {
        val textChanged = currentTitle.trim() != savedTitle.trim() || currentBody != savedBody
        val metaChanged = currentMeta != savedMeta
        val hasText = currentTitle.isNotBlank() || currentBody.isNotBlank()
        if (!deleted && (textChanged || metaChanged) && (hasText || !isNew)) {
            noteId = latestSave(noteId, currentTitle, currentBody, currentMeta)
            savedTitle = currentTitle; savedBody = currentBody; savedMeta = currentMeta
        }
    }
    DisposableEffect(Unit) { onDispose { saveIfChanged() } }
    if (!isNew && note == null && !deleted) {
        // La nota ya no existe (borrada desde otra pantalla).
        Column(Modifier.fillMaxSize()) { ScreenTopBar("Nota", onBack); EmptyState(AllThisIcons.Notes, "Esta nota ya no existe", "Vuelve a la lista de notas.") }
        return
    }
    val pal = EventPalettes.byKey(meta.color)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (isNew) "Nueva nota" else "Editar nota", onBack) {
            // Fijar desde el propio editor, como en Android (antes solo se podía desde la lista).
            val pinned = meta.pinned == true
            IconButton({ meta = meta.copy(pinned = !pinned) }, Modifier.testTag("nota-fijar")) {
                Icon(AllThisIcons.Pin, if (pinned) "Desfijar la nota" else "Fijar la nota", tint = if (pinned) AllThisColors.SageDark else AllThisColors.InkMuted)
            }
            IconButton({ meta = meta.copy(favorite = !meta.favorite) }) {
                Icon(if (meta.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (meta.favorite) "Quitar de favoritas" else "Marcar como favorita",
                    tint = if (meta.favorite) AllThisColors.Yellow else AllThisColors.InkMuted)
            }
            // 9-dic: se borra al momento; la barra «Nota borrada · Deshacer» y Eliminados recientemente la devuelven.
            if (!isNew) IconButton({ deleted = true; onDelete() }) { Icon(AllThisIcons.Delete, "Borrar nota", tint = AllThisColors.Danger) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisTextField(title, { title = it }, "Título", Modifier.fillMaxWidth().testTag("nota-titulo"))
            AllThisTextField(body, { body = it }, "Nota", Modifier.fillMaxWidth().testTag("nota-texto"), singleLine = false, minLines = 8)
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Carpeta, etiquetas y color", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(8.dp))
                AllThisTextField(meta.folder, { meta = meta.copy(folder = it) }, "Carpeta", Modifier.fillMaxWidth().testTag("nota-carpeta"), placeholder = "Casa", leading = AllThisIcons.Files)
                Spacer(Modifier.height(8.dp))
                AllThisTextField(meta.tags, { meta = meta.copy(tags = it) }, "Etiquetas (separadas por comas)", Modifier.fillMaxWidth().testTag("nota-etiquetas"), placeholder = "hogar, ideas")
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventPalettes.all.forEach { p -> ColorDot(p.accent, p.key == meta.color, { meta = meta.copy(color = p.key) }, Modifier.semantics { contentDescription = "Color de la nota ${p.label}" }) }
                }
                if (meta.tags.isNotBlank()) Text(NotesLogic.tags(meta.tags).joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium, color = pal.accent, modifier = Modifier.padding(top = 8.dp))
            }
            if (note != null) footer(note)
        }
        FormSaveBar {
            PrimaryButton("Guardar", { saveIfChanged(); onBack() }, Modifier.fillMaxWidth().testTag("guardar"), enabled = title.isNotBlank() || body.isNotBlank())
            Text("Se guarda también al volver atrás.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
}
