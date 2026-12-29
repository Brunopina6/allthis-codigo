package com.allthis.ios.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.VoicePhase
import com.allthis.ios.data.VoiceSearch
import androidx.compose.runtime.collectAsState
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.clearSearchHistory
import com.allthis.ios.data.rememberSearch
import com.allthis.ios.data.saveQuery
import com.allthis.ios.data.deleteQuery
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.HitActions
import com.allthis.ios.data.Recent
import com.allthis.ios.data.clearRecent
import com.allthis.core.designsystem.component.SubtleButton
import androidx.compose.foundation.clickable
import com.allthis.core.designsystem.theme.ThemeState
import androidx.compose.foundation.layout.FlowRow

/** Lo último buscado: al volver de un resultado sigue ahí (el Inicio lo vacía al abrir el buscador). */
object SearchMemory {
    var query by mutableStateOf("")
    var group by mutableStateOf("Todo")
    fun clear() { query = ""; group = "Todo" }
}

/** Qué pantalla abre cada resultado. */
internal fun searchTarget(h: DataSearch.Hit): Screen? = when (h.kind) {
    DataSearch.Target.NOTE -> Screen.NoteEdit(h.id)
    DataSearch.Target.PAGE -> Screen.PageEdit(h.id)
    // 9-dic: se abre la tarea o la cuenta atrás encontrada (antes, solo la lista, y había que buscarla otra vez).
    DataSearch.Target.TASK -> if (h.id.isNotBlank()) Screen.TaskEdit(h.id) else Screen.Tasks
    DataSearch.Target.EVENT -> if (h.id.isNotBlank()) Screen.CountdownEdit(h.id) else Screen.Countdown
    DataSearch.Target.MOVEMENT -> Screen.Finance
    DataSearch.Target.SHOP -> Screen.Shopping
    DataSearch.Target.REC -> Screen.RecordEdit(h.recKind, h.id)
    DataSearch.Target.QR -> Screen.QrRead
    DataSearch.Target.FILE -> if (h.recKind == FileKind.VOICE) Screen.Recorder else Screen.Scanner
    DataSearch.Target.DOC -> Screen.Documents(h.id)
    else -> null
}

/** Pantalla de cada destino de «Ir a» ([GoTo]); null si ya no existe. Los apartados de Ajustes abren Ajustes en su sitio. */
internal fun goToScreen(key: String): Screen? {
    val (type, id) = key.substringBefore(':') to key.substringAfter(':')
    return when (type) {
        "nodo" -> com.allthis.ios.IosAvailability.ready[id]
        "ajuste" -> { SettingsAnchor.target = "sec-$id"; Screen.Settings }
        "pantalla" -> when (id) {
            "personalizar" -> Screen.CustomizeHome
            "modulos" -> Screen.Modules
            "diagnostico" -> Screen.Diagnostics
            "papelera" -> Screen.Trash
            "chequeo" -> Screen.SafetyCheck
            "luz" -> Screen.Electricity
            "boveda" -> Screen.Vault
            "nomina" -> Screen.Payslip
            "10t" -> Screen.Cert10T
            else -> null
        }
        else -> null
    }
}

/** Qué abre cada elemento de «Seguir donde lo dejaste» ([Recent]). */
internal fun recentScreen(s: Recent.Shown, data: AppData): Screen? = when (s.ref.kind) {
    Recent.NOTE -> Screen.NoteEdit(s.ref.id)
    Recent.PAGE -> Screen.PageEdit(s.ref.id)
    Recent.TASK -> Screen.TaskEdit(s.ref.id)
    Recent.EVENT -> Screen.CountdownEdit(s.ref.id)
    Recent.ENTRY -> Screen.EntryEdit(s.ref.id, null)
    Recent.DOC -> Screen.Documents(s.ref.id)
    Recent.REC -> data.records.firstOrNull { it.id == s.ref.id }?.let { Screen.RecordEdit(it.kind, it.id) }
    Recent.SECTION -> com.allthis.ios.IosAvailability.ready[s.ref.id]
    else -> null
}

/** Fila de «Seguir donde lo dejaste» (Inicio y buscador vacío): un toque abre cada uno. */
@Composable
internal fun RecentRow(shown: List<Recent.Shown>, data: AppData, go: (Screen) -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    AllThisCard(modifier.fillMaxWidth().testTag("seguir"), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Seguir donde lo dejaste", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
            SubtleButton("Borrar", onClear, Modifier.testTag("seguir-borrar"))
        }
        val gap = if (LocalFinish.current == Finish.RELIEF) 11.dp else 8.dp; val piece = finishPiece(18.dp, 3.dp, 1.2f); val large = androidx.compose.ui.platform.LocalDensity.current.fontScale >= com.allthis.core.designsystem.component.LARGE_FONT
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            shown.forEach { s ->
                val target = recentScreen(s, data)
                // 36 de alto y 8 de hueco: 44 para el dedo en cada fila.
                Pill(s.label, Modifier.heightIn(min = 36.dp).then(piece ?: Modifier).clickable(enabled = target != null, role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Abrir") { target?.let(go) }.testTag("seguir-${s.ref.kind}-${s.ref.id}"), container = if (piece != null) androidx.compose.ui.graphics.Color.Transparent else AllThisColors.SurfaceSubtle,
                    content = if (piece != null) AllThisColors.Ink else AllThisColors.InkSoft, icon = AllThisIcons.History, maxLines = if (large) 4 else 2, shape = RoundedCornerShape(18.dp))
            }
        }
    }
}

/**
 * Buscador universal: notas, tareas, eventos, movimientos, registros, compra, QR, archivos y documentos (también su texto OCR).
 * Sin tildes ni mayúsculas, con meses y fechas y perdonando alguna letra. La bóveda no entra.
 */
@Composable
fun SearchScreen(data: AppData, go: (Screen) -> Unit, onBack: () -> Unit, store: Store? = null, locked: Set<String> = emptySet()) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (SearchMemory.query.isEmpty()) runCatching { focus.requestFocus() } }
    val q = SearchMemory.query
    val group = SearchMemory.group
    val hits = remember(data, q, group) { if (q.isBlank()) emptyList() else DataSearch.search(data, q, max = 100, group = group.takeIf { it != "Todo" }, requireAll = true) }
    // Como Android: sin resultados exactos pero con uno tolerante a erratas, se propone la búsqueda corregida.
    val suggestion = remember(data, q, group) { if (q.isBlank()) null else DataSearch.didYouMean(data, q, group.takeIf { it != "Todo" }) }
    val completions = remember(data, q, group) { DataSearch.suggestions(data, q, group = group.takeIf { it != "Todo" }) }
    // «Ir a» (9-dic): pantallas, herramientas y ajustes que casan con lo escrito (solo en «Todo»).
    val dests = remember(data.disabledModules, q, group) { if (q.isBlank() || group != "Todo") emptyList() else GoTo.search(q, com.allthis.ios.IosAvailability.ready.keys, data.disabledModules) }
    val recents = remember(data, locked) { Recent.shown(data, locked) }
    val big = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.4f
    // El resultado del que se han pedido las acciones: qué es, no una copia de sus datos.
    var acting by remember { mutableStateOf<DataSearch.Hit?>(null) }
    var lockMsg by remember { mutableStateOf<String?>(null) }
    val voice by VoiceSearch.state.collectAsState()
    // Al salir del buscador se deja de escuchar.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { VoiceSearch.stop() } }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Buscar", onBack, icon = AllThisIcons.Search)
        LazyColumn(Modifier.testTag("lista-buscar"), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalBottomNotice.current.space), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                AllThisTextField(q, { SearchMemory.query = it }, "Buscar en AllThis", Modifier.fillMaxWidth().focusRequester(focus).testTag("buscar-todo"),
                    leading = AllThisIcons.Search, placeholder = "«nómina julio», «seguro coche», «15/7»…",
                    // Buscar por voz (plan 3.7): el texto aparece mientras hablas; se para solo o al volver a tocar.
                    trailing = {
                        androidx.compose.material3.IconButton({
                            if (voice.phase == VoicePhase.LISTENING) VoiceSearch.stop()
                            else VoiceSearch.start(DataSearch.vocabulary(data)) { SearchMemory.query = it }
                        }, Modifier.testTag("buscar-voz")) {
                            androidx.compose.material3.Icon(if (voice.phase == VoicePhase.LISTENING) AllThisIcons.Close else AllThisIcons.Mic,
                                if (voice.phase == VoicePhase.LISTENING) "Dejar de escuchar" else "Buscar por voz", tint = ThemeState.current.accent)
                        }
                    })
            }
            voice.message?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("buscar-voz-estado")) } }
            // Operadores: la búsqueda dicha en palabras, para ver que se ha entendido; y guardarla para repetirla de un toque.
            if (q.isNotBlank()) item {
                val explained = remember(q) { com.allthis.ios.data.SearchQuery.explain(q) }
                Column {
                    explained?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("buscar-explicacion")) }
                    if (store != null) {
                        val already = data.savedQueries.any { it.query == q.trim() }
                        SubtleButton(if (already) "Búsqueda guardada" else "Guardar esta búsqueda", { if (!already) store.saveQuery("", q) },
                            Modifier.testTag("buscar-guardar"), icon = AllThisIcons.Star)
                    }
                }
            }
            item { ChoiceChips(listOf("Todo") + DataSearch.groups, group, { it }, { SearchMemory.group = it }) }
            // Autocompletado (como Android): palabras de tus títulos que empiezan por lo último que has escrito.
            if (completions.isNotEmpty()) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("sugerencias")) {
                    completions.forEach { s ->
                        Pill(s, Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Buscar «$s»") { SearchMemory.query = "$s " }.testTag("sugerencia"), icon = AllThisIcons.Search)
                    }
                }
            }
            // Como Android: si hay secciones protegidas y cerradas no se buscan en ellas (sin decir si habría resultados); se pueden abrir aquí.
            if (locked.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("buscar-protegidas"), onClick = {
                    Biometrics.authenticate("Buscar también en las secciones protegidas") { ok ->
                        if (ok) { locked.forEach(NodeLock::unlock); lockMsg = null } else lockMsg = "No se han abierto."
                    }
                }) {
                    Text("Hay secciones protegidas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text(lockMsg ?: "No se busca en ellas hasta que las abras. Toca para usar Face ID o el código.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            if (dests.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("ir-a"), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Text("Ir a", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted)
                    dests.forEach { d ->
                        Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Abrir ${d.label}") { store?.rememberSearch(q); goToScreen(d.key)?.let(go) }
                            .padding(vertical = 8.dp).testTag("ir-a-${d.key}"), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.label, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                                if (d.sub.isNotBlank()) Text(d.sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            androidx.compose.material3.Icon(AllThisIcons.Arrow, null, tint = AllThisColors.InkMuted)
                        }
                    }
                }
            }
            if (q.isBlank()) {
                // 9-dic: lo último abierto, para volver de un toque (sin lo protegido y cerrado).
                if (recents.isNotEmpty() && store != null) item { RecentRow(recents, data, go, { store.clearRecent() }) }
                // Búsquedas guardadas: se repiten de un toque y se quitan aquí mismo.
                val saved = store?.let { data.savedQueries }.orEmpty()
                if (saved.isNotEmpty()) item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("busquedas-guardadas")) {
                        Text("Búsquedas guardadas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted)
                        saved.forEachIndexed { i, s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(s.name, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink,
                                    modifier = Modifier.weight(1f).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Buscar «${s.name}»") { SearchMemory.query = s.query }.padding(vertical = 8.dp).testTag("guardada-$i"))
                                SubtleButton("Quitar", { store?.deleteQuery(s.query) }, Modifier.testTag("quitar-guardada-$i"))
                            }
                        }
                    }
                }
                // Búsquedas recientes (solo en este iPhone), como Android; se borran aquí mismo.
                val history = store?.let { data.searchHistory }.orEmpty()
                if (history.isNotEmpty()) item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("busquedas-recientes")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Búsquedas recientes", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
                            SubtleButton("Borrar", { store?.clearSearchHistory() }, Modifier.testTag("borrar-historial"))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            history.forEach { h -> Pill(h, Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { SearchMemory.query = h }.testTag("reciente"), icon = AllThisIcons.History) }
                        }
                    }
                }
                item {
                    EmptyState(AllThisIcons.Search, "Busca en todo", "Notas, tareas, eventos, finanzas, fichas, compra, QR, archivos y documentos (también el texto leído con OCR). La bóveda no sale aquí. Para buscar por voz, toca el micrófono del campo.")
                }
            } else {
                if (suggestion != null) item {
                    Text("Quizá quisiste decir: $suggestion", style = MaterialTheme.typography.bodyMedium, color = ThemeState.current.accent,
                        modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { SearchMemory.query = suggestion }.testTag("quisiste-decir"))
                }
                if (hits.isEmpty()) item {
                    Text("Sin resultados para «$q»${if (group != "Todo") " en $group" else ""}.", color = AllThisColors.InkSoft, modifier = Modifier.testTag("sin-resultados"))
                } else item { Text("${hits.size} resultado${if (hits.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("num-resultados")) }
            }
            itemsIndexed(hits, key = { i, h -> "${h.kind}:${h.id}:$i" }) { _, h ->
                AllThisCard(Modifier.fillMaxWidth().testTag("resultado"), onClick = { store?.rememberSearch(q); searchTarget(h)?.let(go) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (h.detail.isNotBlank()) Text(h.detail, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            // Con letra grande la sección va debajo: al lado dejaba el título en tres letras por línea.
                            if (big) Pill(h.section, container = AllThisColors.SurfaceSubtle, content = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
                        }
                        if (!big) Pill(h.section, container = AllThisColors.SurfaceSubtle, content = AllThisColors.InkSoft, modifier = Modifier.padding(start = 8.dp))
                        if (store != null && HitActions.of(data, h.kind, h.id).isNotEmpty()) androidx.compose.material3.IconButton({ acting = h }, Modifier.size(48.dp).testTag("acciones-${h.kind}-${h.id}")) {
                            androidx.compose.material3.Icon(AllThisIcons.MoreHoriz, "Acciones de «${h.title}»", tint = AllThisColors.InkMuted)
                        }
                    }
                }
            }
        }
    }
    val h = acting
    if (h != null && store != null) HitPanel(h, data, store, { store.rememberSearch(q); searchTarget(h)?.let(go) }) { acting = null }
}
