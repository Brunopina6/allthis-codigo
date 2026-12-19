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

// ---------- Notas: color, carpeta, etiquetas, fijadas y favoritas, como en Android ----------

@Composable
fun NotesScreen(notes: List<Note>, onOpen: (String?) -> Unit, onPin: (String) -> Unit, onBack: () -> Unit, onFav: (String) -> Unit = {}) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<NoteFilter>(NoteFilter.All) }
    val folders = NotesLogic.folders(notes)
    // Si la carpeta elegida se queda vacía, se vuelve a «Todas».
    val current = filter.let { f -> if (f is NoteFilter.Folder && f.name !in folders) NoteFilter.All else f }
    val shown = NotesLogic.visible(notes, current, query)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Notas", onBack, icon = AllThisIcons.Notes) {
            IconButton({ onOpen(null) }) { Icon(AllThisIcons.Add, "Nueva nota", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "buscar") { AllThisTextField(query, { query = it }, "Buscar en las notas", Modifier.fillMaxWidth(), leading = AllThisIcons.Search) }
            if (notes.any { it.favorite } || folders.isNotEmpty()) item(key = "filtros") {
                Row(Modifier.horizontalScroll(rememberScrollState()).testTag("filtros-notas"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill("Todas", current == NoteFilter.All) { filter = NoteFilter.All }
                    FilterPill("Favoritas", current == NoteFilter.Favorites, AllThisIcons.StarFilled) { filter = if (current == NoteFilter.Favorites) NoteFilter.All else NoteFilter.Favorites }
                    folders.forEach { f ->
                        val sel = current == NoteFilter.Folder(f)
                        FilterPill(f, sel, AllThisIcons.Files) { filter = if (sel) NoteFilter.All else NoteFilter.Folder(f) }
                    }
                }
            }
            if (shown.isEmpty()) item(key = "vacio") {
                EmptyState(AllThisIcons.Notes, if (notes.isEmpty()) "Sin notas" else "Nada coincide", if (notes.isEmpty()) "Pulsa + para escribir la primera." else "Prueba con otras palabras o quita el filtro.")
            }
            items(shown, key = { it.id }) { n -> NoteRow(n, { onOpen(n.id) }, { onPin(n.id) }, { onFav(n.id) }) }
        }
    }
}

@Composable
private fun FilterPill(text: String, selected: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Pill(text, Modifier.pressable(onClick = onClick).semantics { contentDescription = if (selected) "Filtro activo: $text" else "Filtrar: $text" },
        container = if (selected) AllThisColors.SageContainer else AllThisColors.Surface, content = if (selected) AllThisColors.SageDeep else AllThisColors.InkSoft, icon = icon)
}

@Composable
private fun NoteRow(n: Note, onOpen: () -> Unit, onPin: () -> Unit, onFav: () -> Unit) {
    val pal = EventPalettes.byKey(n.color)
    AllThisCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Marca del color de la nota (en Android, toda la tarjeta lleva ese color).
            androidx.compose.foundation.layout.Box(Modifier.size(6.dp, 40.dp).clip(RoundedCornerShape(3.dp)).background(pal.accent))
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) {
                Text(n.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (n.tags.isNotEmpty()) Text(n.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium, color = pal.accent)
                val meta = listOfNotNull(n.folder.takeIf { it.isNotBlank() }?.let { "▸ $it" }, n.updatedAt.takeIf { it > 0 }?.let { Format.date(Time.local(it).date.toString()) })
                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
            }
            IconButton(onFav) {
                Icon(if (n.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (n.favorite) "Quitar de favoritas: ${n.title}" else "Favorita: ${n.title}",
                    tint = if (n.favorite) AllThisColors.Yellow else AllThisColors.InkMuted)
            }
            IconButton(onPin) {
                // Con el título: VoiceOver ya no lee una lista de «Fijar» iguales.
                Icon(AllThisIcons.Pin, (if (n.pinned) "Desfijar: " else "Fijar: ") + n.title.ifBlank { "Sin título" }, tint = if (n.pinned) AllThisColors.SageDark else AllThisColors.InkMuted)
            }
        }
    }
}

@Composable
fun NoteEditScreen(
    note: Note?, isNew: Boolean, onSave: (id: String?, title: String, body: String, meta: NoteMeta?) -> String, onDelete: () -> Unit, onBack: () -> Unit,
) {
    var title by remember { mutableStateOf(note?.title.orEmpty()) }
    var body by remember { mutableStateOf(note?.body.orEmpty()) }
    var meta by remember { mutableStateOf(NoteMeta.of(note)) }
    // Como en Notas de iPhone: lo escrito se guarda solo al salir (con la flecha o deslizando); nada se pierde.
    var savedTitle by remember { mutableStateOf(note?.title.orEmpty()) }
    var savedBody by remember { mutableStateOf(note?.body.orEmpty()) }
    var savedMeta by remember { mutableStateOf(NoteMeta.of(note)) }
    var deleted by remember { mutableStateOf(false) }
    var noteId by remember { mutableStateOf(note?.id) }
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
        }
        FormSaveBar {
            PrimaryButton("Guardar", { saveIfChanged(); onBack() }, Modifier.fillMaxWidth().testTag("guardar"), enabled = title.isNotBlank() || body.isNotBlank())
            Text("Se guarda también al volver atrás.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
}
