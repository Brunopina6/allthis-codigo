package com.allthis.ios.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.spokenName
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.OverrideBack
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Format
import com.allthis.ios.data.OwnPage
import com.allthis.ios.data.PageBlock
import com.allthis.ios.data.Pages
import com.allthis.ios.data.Relations
import com.allthis.ios.data.Store
import com.allthis.ios.data.TrashKind
import com.allthis.ios.data.addToPage
import com.allthis.ios.data.cutFromPage
import com.allthis.ios.data.editPage
import com.allthis.ios.data.moveToTrash
import com.allthis.ios.data.newPage
import kotlinx.coroutines.delay

/** Mis páginas: la lista. [data]: ya sin lo protegido y cerrado. */
@Composable
internal fun PagesScreen(data: AppData, store: Store, go: (Screen) -> Unit, back: () -> Unit) {
    // Se conservan si la app o la sección se bloquean con el título a medio escribir.
    var naming by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    val stop = { naming = false; draft = "" }
    val pages = remember(data.pages) { Pages.sorted(data.pages) }
    val full = pages.size >= Pages.MAX_PAGES
    if (naming) NewPageDialog(draft, { draft = it }, { t -> store.newPage(t)?.let { stop(); go(Screen.PageEdit(it)) } }, stop)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Mis páginas", back, icon = AllThisIcons.Text) {
            if (!full) IconButton({ naming = true }, Modifier.testTag("pagina-nueva")) { Icon(AllThisIcons.Add, "Nueva página", tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.testTag("lista-paginas"), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalBottomNotice.current.space), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pages.isEmpty()) {
                item { EmptyState(AllThisIcons.Text, "Todavía no hay páginas", "Reúne en una página las tareas, notas, documentos y fichas de un mismo asunto, con tus apartados y tu texto. No se copian: si cambian, aquí también.") }
                item { PrimaryButton("Nueva página", { naming = true }, Modifier.fillMaxWidth().testTag("pagina-primera"), icon = AllThisIcons.Add) }
            }
            items(pages, key = { it.id }) { p ->
                AllThisCard(Modifier.fillMaxWidth().testTag("pagina-${p.id}"), onClick = { go(Screen.PageEdit(p.id)) }) {
                    Text(Pages.title(p), style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${Pages.count(p)} · ${Format.date(Format.dayOf(p.updatedAt))}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            if (full) item { Text("Has llegado a ${Pages.MAX_PAGES} páginas. Borra alguna para crear otra.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        }
    }
}

@Composable
private fun NewPageDialog(title: String, onTitle: (String) -> Unit, onCreate: (String) -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        title = { Text("Nueva página", color = AllThisColors.Ink) },
        text = { AllThisTextField(title, { onTitle(it.take(Pages.MAX_TITLE)) }, "Título", Modifier.fillMaxWidth().testTag("pagina-titulo-nuevo"), placeholder = "Reforma, viaje, declaración…") },
        confirmButton = { TextButton({ onCreate(title) }, Modifier.testTag("pagina-crear"), enabled = title.isNotBlank()) { Text("Crear", color = if (title.isNotBlank()) AllThisColors.SageDeep else AllThisColors.InkMuted) } },
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

/** Una página: se lee, y con «Editar» se escribe y se ordena. [data]: ya sin lo protegido y cerrado. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PageEditScreen(id: String, data: AppData, store: Store, go: (Screen) -> Unit, back: () -> Unit) {
    // Al borrarla aquí se sigue viendo mientras se cierra la pantalla.
    var gone by remember { mutableStateOf<OwnPage?>(null) }
    val page = data.pages.firstOrNull { it.id == id } ?: gone
    var editing by rememberSaveable { mutableStateOf(page?.blocks?.isEmpty() == true) }
    // Lo que se está escribiendo; lo demás se lee siempre de lo guardado.
    var title by remember { mutableStateOf<String?>(null) }
    var texts by remember { mutableStateOf(emptyMap<String, String>()) }
    var adding by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf<String?>(null) }
    val save = { if (title != null || texts.isNotEmpty()) { store.editPage(id) { Pages.write(it, title, texts) }; title = null; texts = emptyMap() } }
    val latest by rememberUpdatedState(save)
    // Se guarda solo: al parar de escribir y al salir.
    LaunchedEffect(title, texts) { if (title != null || texts.isNotEmpty()) { delay(800); store.editPage(id) { Pages.write(it, title, texts) } } }
    DisposableEffect(Unit) { onDispose { latest() } }
    if (page == null) {
        Column(Modifier.fillMaxSize()) { ScreenTopBar("Página", back); EmptyState(AllThisIcons.Text, "Esta página ya no existe", "Vuelve atrás. Si se borró, está en «Eliminados recientemente» (Ajustes).") }
        return
    }
    val shown = remember(data, page) { Pages.shown(data, page) }
    val list = rememberLazyListState()
    // Lo recién añadido va al final: se lleva a la vista y se escribe en ello, no en el campo de antes.
    val focus = LocalFocusManager.current
    val fresh = remember { FocusRequester() }
    val add = { type: String, ref: String -> focus.clearFocus(); save(); added = store.addToPage(id, type, ref) }
    LaunchedEffect(added, page.blocks.size) { val i = page.blocks.indexOfFirst { it.id == added }; if (i >= 0) { list.animateScrollToItem(i + 1); if (page.blocks[i].type != Pages.REF) runCatching { fresh.requestFocus() }; added = null } }
    OverrideBack(editing && page.blocks.isNotEmpty()) { save(); editing = false; adding = false }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (editing) "Editar página" else "Página", { if (editing && page.blocks.isNotEmpty()) { save(); editing = false; adding = false } else back() }) {
            if (editing) IconButton({ save(); gone = store.data.value.pages.firstOrNull { it.id == id }; store.moveToTrash(TrashKind.PAGE, id); back() }, Modifier.testTag("pagina-borrar")) { Icon(AllThisIcons.Delete, "Borrar página", tint = AllThisColors.Danger) }
            IconButton({ save(); editing = !editing; adding = false }, Modifier.testTag("pagina-editar")) { Icon(if (editing) AllThisIcons.Check else AllThisIcons.Edit, if (editing) "Terminar de editar" else "Editar página", tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.weight(1f).testTag("pagina-contenido"), list, contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalBottomNotice.current.space), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "titulo") {
                if (editing) AllThisTextField(title ?: page.title, { title = it.take(Pages.MAX_TITLE) }, "Título", Modifier.fillMaxWidth().testTag("pagina-titulo"), isError = title?.isBlank() == true, supporting = if (title?.isBlank() == true) "Sin título se queda el que tenía." else null)
                else Text(Pages.title(page), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() }.testTag("pagina-leer-titulo"))
            }
            itemsIndexed(shown, key = { _, s -> "b-${s.block.id}" }) { i, s ->
                if (!editing) ReadBlock(s, { go(it) }, { t -> store.toggleTask(t) })
                else AllThisCard(Modifier.fillMaxWidth().testTag("editar-${s.block.id}"), contentPadding = PaddingValues(12.dp)) {
                    val what = blockName(s)
                    when (s) {
                        is Pages.Words -> {
                            val now = texts[s.block.id] ?: s.block.text
                            val head = s.block.type == Pages.HEADING
                            AllThisTextField(now, { texts = texts + (s.block.id to it.take(Pages.MAX_TEXT)) }, if (head) "Apartado" else "Texto", Modifier.fillMaxWidth().then(if (s.block.id == added) Modifier.focusRequester(fresh) else Modifier).testTag("escribir-${s.block.id}"), singleLine = head, minLines = if (head) 1 else 3,
                                supporting = if (now.length >= Pages.MAX_TEXT) "Aquí no cabe más texto. Añade otro trozo." else null)
                        }
                        else -> ReadBlock(s, null, null)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton({ save(); store.editPage(id) { Pages.move(it, s.block.id, -1) } }, Modifier.testTag("subir-${s.block.id}"), enabled = i > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Subir $what", tint = if (i > 0) AllThisColors.SageDark else AllThisColors.InkMuted) }
                        IconButton({ save(); store.editPage(id) { Pages.move(it, s.block.id, 1) } }, Modifier.testTag("bajar-${s.block.id}"), enabled = i < shown.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Bajar $what", tint = if (i < shown.lastIndex) AllThisColors.SageDark else AllThisColors.InkMuted) }
                        IconButton({ save(); store.cutFromPage(id, s.block.id) }, Modifier.testTag("quitar-${s.block.id}")) { Icon(AllThisIcons.Close, "Quitar $what de la página", tint = AllThisColors.Danger) }
                    }
                }
            }
            if (editing) item(key = "anadir") {
                if (Pages.full(page)) Text("Una página admite ${Pages.MAX_BLOCKS} elementos. Quita alguno o crea otra.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("pagina-llena"))
                else if (adding) PickForPage(page, data, { r -> add(Pages.REF, r.key); adding = false }, { adding = false })
                else {
                    val tall = Modifier.heightIn(min = 48.dp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Apartado", { add(Pages.HEADING, "") }, tall.testTag("anadir-apartado"), icon = AllThisIcons.Add)
                        SubtleButton("Texto", { add(Pages.TEXT, "") }, tall.testTag("anadir-texto"), icon = AllThisIcons.Add)
                        SubtleButton("Tarea, nota, documento…", { focus.clearFocus(); adding = true }, tall.testTag("anadir-dato"), icon = AllThisIcons.Link)
                    }
                }
            }
            if (editing) item(key = "aviso") { Text("Se guarda solo. Lo que escribes aquí solo queda protegido si proteges «Mis páginas» en Ajustes; lo de una sección protegida no sale hasta que la abres.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        }
    }
}

/** Cómo se nombra un trozo en sus botones, para VoiceOver. */
private fun blockName(s: Pages.Shown): String = when (s) {
    is Pages.Words -> s.block.text.trim().take(40).ifBlank { if (s.block.type == Pages.HEADING) "apartado vacío" else "texto vacío" }.let { if (s.block.text.isBlank()) it else "«$it»" }
    is Pages.Live -> "«${s.item.title}»"
    is Pages.Missing, is Pages.Unknown -> "elemento no disponible"
}

@Composable
private fun ReadBlock(s: Pages.Shown, go: ((Screen) -> Unit)?, onTask: ((String) -> Unit)?) {
    when (s) {
        is Pages.Words -> if (s.block.text.isNotBlank()) Text(s.block.text, color = AllThisColors.Ink, modifier = Modifier.fillMaxWidth().then(if (s.block.type == Pages.HEADING) Modifier.padding(top = 10.dp).semantics { heading() } else Modifier).testTag("leer-${s.block.id}"),
            style = if (s.block.type == Pages.HEADING) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyLarge)
        is Pages.Live -> {
            val t = s.task
            val sub = listOfNotNull(s.item.section, t?.due?.let(Format::date), if (t?.done == true) "hecha" else null).joinToString(" · ")
            val body: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t != null && onTask != null) Checkbox(t.done, { onTask(t.id) }, Modifier.testTag("marcar-${s.block.id}").spokenName(t.title), colors = CheckboxDefaults.colors(checkedColor = AllThisColors.SageDeep))
                    Column(Modifier.weight(1f)) {
                        Text(s.item.title, style = MaterialTheme.typography.bodyLarge, color = if (t?.done == true) AllThisColors.InkMuted else AllThisColors.Ink, textDecoration = if (t?.done == true) TextDecoration.LineThrough else null)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    if (go != null) Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
                }
            }
            if (go == null) body() else AllThisCard(Modifier.fillMaxWidth().testTag("dato-${s.block.id}"), contentPadding = PaddingValues(14.dp), onClick = { searchTarget(DataSearch.Hit(s.item.section, s.item.title, "", s.item.ref.kind, s.item.ref.id, recKind = s.item.recKind))?.let(go) }) { body() }
        }
        is Pages.Missing -> Text("Elemento no disponible: está protegido o ya no existe.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("falta-${s.block.id}"))
        is Pages.Unknown -> Text("Esto lo ha creado una versión más nueva de AllThis. Se conserva.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("falta-${s.block.id}"))
    }
}

/** Buscar qué añadir, con el buscador de siempre. */
@Composable
private fun PickForPage(page: OwnPage, data: AppData, onPick: (Relations.Ref) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val found = remember(data, page, query) { if (query.trim().length < 2) emptyList() else Pages.candidates(data, page, query) }
    AllThisCard(Modifier.fillMaxWidth().testTag("pagina-buscador")) {
        AllThisTextField(query, { query = it }, "Buscar qué añadir", Modifier.fillMaxWidth().focusRequester(focus).testTag("pagina-buscar"), leading = AllThisIcons.Search)
        if (query.trim().length >= 2 && found.isEmpty()) Text("No hay nada con ese texto que se pueda añadir.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        found.forEach { c ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Añadir a la página") { onPick(c.ref) }.padding(vertical = 6.dp).testTag("pagina-poner-${c.ref.key}"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                    Text(c.section, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                Icon(AllThisIcons.Add, null, tint = AllThisColors.SageDark)
            }
        }
        SubtleButton("Cerrar", onClose, Modifier.heightIn(min = 48.dp).testTag("pagina-buscar-cerrar"))
    }
}
