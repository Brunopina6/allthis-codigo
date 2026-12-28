package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import androidx.compose.material.icons.outlined.ContentCut
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.feature.dashboard.TileStyle
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AutoCatalog
import com.allthis.ios.data.AutoCategory
import com.allthis.ios.data.AutoSort
import com.allthis.ios.data.AutoStatus
import com.allthis.ios.data.AutoText
import com.allthis.ios.data.AutomationConfig
import com.allthis.ios.data.AutomationInstall
import com.allthis.ios.data.AutomationItem
import com.allthis.ios.data.AutomationRanking
import com.allthis.ios.data.AutomationSearch
import com.allthis.ios.data.AutomationState
import com.allthis.ios.data.AutomationSync
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.ForumLink
import com.allthis.ios.data.ForumTopic
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.InstallState
import com.allthis.ios.data.LocalAiModel
import com.allthis.ios.data.askNotify
import com.allthis.ios.data.ServicesKind
import com.allthis.ios.data.OwnAutomation
import com.allthis.ios.data.OwnAutomations
import com.allthis.ios.data.OwnKind
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.ShortcutLinks
import com.allthis.ios.data.Store
import com.allthis.ios.data.setAutoAiButton
import com.allthis.ios.data.setAutoNotify
import com.allthis.ios.data.setAutoOwned
import com.allthis.ios.data.startAutoInstall
import com.allthis.ios.data.toggleAutoFavorite
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

// Centro de automatizaciones (10-dic): catálogo de atajos de Apple con autor y procedencia, buscador en español, recetas y atajos
// propios de AllThis. Todos los colores salen del tema (AllThisColors), así vale para los 7 temas y los que vengan.

/** Estilo de los nodos en las pantallas de área: los del árbol de Android y los que solo existen en el iPhone ([OwnNodes]). */
internal fun iosNodeStyle(id: String): TileStyle =
    if (id == OwnNodes.SHORTCUTS) TileStyle(AllThisIcons.Bolt, AllThisColors.YellowContainer, AllThisColors.Yellow) else if (id == OwnNodes.PAGES) TileStyle(AllThisIcons.Text, AllThisColors.SageContainer, AllThisColors.Sage) else if (id == OwnNodes.COMPARE) nodeStyle("shopping.prices") else if (id == OwnNodes.ALLEDIT) TileStyle(androidx.compose.material.icons.Icons.Outlined.ContentCut, AllThisColors.SageContainer, AllThisColors.SageDark) else if (id == OwnNodes.EDITOR) TileStyle(AllThisIcons.Photo, AllThisColors.LavenderContainer, AllThisColors.Lavender) else if (id == OwnNodes.VIDEO) TileStyle(AllThisIcons.Video, AllThisColors.SageContainer, AllThisColors.Sage) else if (id == OwnNodes.DESIGN) TileStyle(AllThisIcons.Image, AllThisColors.YellowContainer, AllThisColors.Yellow) else nodeStyle(id)

private data class Glyph(val icon: ImageVector, val container: Color, val tint: Color)

/** Glifo de cada categoría, con los colores del tema. */
private fun glyph(c: AutoCategory): Glyph {
    val k = AllThisColors
    return when (c) {
        AutoCategory.AI -> Glyph(AllThisIcons.AI, k.LavenderContainer, k.Lavender)
        AutoCategory.BATTERY -> Glyph(AllThisIcons.Diagnostics, k.TealContainer, k.Teal)
        AutoCategory.MEDIA -> Glyph(AllThisIcons.Download, k.BlueContainer, k.Blue)
        AutoCategory.PRODUCTIVITY -> Glyph(AllThisIcons.Tasks, k.SageContainer, k.SageDark)
        AutoCategory.FINANCE -> Glyph(AllThisIcons.Wallet, k.YellowContainer, k.Yellow)
        AutoCategory.SECURITY -> Glyph(AllThisIcons.Lock, k.PinkContainer, k.Pink)
        AutoCategory.PHOTO -> Glyph(AllThisIcons.Photo, k.PeachContainer, k.Peach)
        AutoCategory.MUSIC -> Glyph(AllThisIcons.Play, k.PinkContainer, k.Pink)
        AutoCategory.DOCUMENTS -> Glyph(AllThisIcons.Pdf, k.BlueContainer, k.Blue)
        AutoCategory.HOME -> Glyph(AllThisIcons.Home, k.TealContainer, k.Teal)
        AutoCategory.CAR -> Glyph(AllThisIcons.Car, k.BlueContainer, k.Blue)
        AutoCategory.TRAVEL -> Glyph(AllThisIcons.Flight, k.LavenderContainer, k.Lavender)
        AutoCategory.NFC -> Glyph(AllThisIcons.Scan, k.TealContainer, k.Teal)
        AutoCategory.CUSTOM -> Glyph(AllThisIcons.Tune, k.PeachContainer, k.Peach)
        AutoCategory.HEALTH -> Glyph(AllThisIcons.Health, k.PinkContainer, k.Pink)
        AutoCategory.WORK -> Glyph(AllThisIcons.Work, k.YellowContainer, k.Yellow)
        AutoCategory.SYSTEM -> Glyph(AllThisIcons.Tools, k.SageContainer, k.SageDark)
        AutoCategory.DEV -> Glyph(AllThisIcons.Build, k.LavenderContainer, k.Lavender)
    }
}

private fun dayOf(ms: Long): String = AutoText.date(Format.dayOf(ms))

private fun autoHost(): HostInfo = runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN)

/** Pantalla de cada clave de [OwnAutomation.screen]. */
private fun ownScreen(key: String?): Screen? = when (key) {
    "finance.capture" -> Screen.BankCapture
    "garage.carauto" -> Screen.CarAuto
    "work.clock" -> Screen.Clock
    "mind.screenshots" -> Screen.Screenshots
    "agenda.countdown" -> Screen.Countdown
    "system.autobackup" -> Screen.AutoBackup
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationsScreen(data: AppData, store: Store, back: () -> Unit, go: (Screen) -> Unit) {
    val catalog = remember { AutoCatalog.bundled }
    val st = data.automations
    val host = remember { autoHost() }
    var query by rememberField("")
    var category by rememberField<AutoCategory?>(null)
    var sort by rememberField<AutoSort?>(null)
    var detail by rememberField<String?>(null)
    var own by rememberField<String?>(null)
    var topic by rememberField<ForumTopic?>(null)
    var message by rememberField<String?>(null)
    var ask by remember { mutableStateOf<ShortcutLinks.Check.Ask?>(null) }
    val busy by AutomationSync.busy.collectAsState()
    val scope = rememberCoroutineScope()

    // Al entrar, solo si la caché ha caducado (RoutineHub cada 24 h por atajo, el foro cada 12 h).
    LaunchedEffect(Unit) {
        if (AutomationSync.stale(store.data.value.automations, Store.now())) message = runCatching { AutomationSync.refreshAll(store) }.getOrNull()
    }

    fun openLink(raw: String) {
        when (val c = ShortcutLinks.check(raw, catalog)) {
            is ShortcutLinks.Check.Icloud, is ShortcutLinks.Check.Trusted -> AutomationSync.opener.open(c.url)
            is ShortcutLinks.Check.Ask -> ask = c
            is ShortcutLinks.Check.Rejected -> message = "No se abre: ${c.reason}"
        }
    }
    val refresh: () -> Unit = { scope.launch { message = runCatching { AutomationSync.refreshAll(store) }.getOrNull() } }

    val item = detail?.let { catalog.byId(it) }
    val ownItem = own?.let { OwnAutomations.byId(it) }
    when {
        item != null -> {
            com.allthis.ios.OverrideBack { detail = null }
            AutoDetail(item, st, host, catalog, message, onBack = { detail = null; message = null }, store = store, openLink = ::openLink, setMessage = { message = it })
        }
        ownItem != null -> {
            com.allthis.ios.OverrideBack { own = null }
            OwnDetail(ownItem, host, data.lcLaunchUrl, onBack = { own = null }, go = go, openLink = ::openLink, data = data, store = store, openOwn = { own = it })
        }
        topic != null -> {
            com.allthis.ios.OverrideBack { topic = null }
            TopicDetail(topic!!, st, catalog, store, onBack = { topic = null }, openItem = { topic = null; detail = it }, openLink = ::openLink)
        }
        else -> Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Centro de automatizaciones", onBack = back, icon = AllThisIcons.Bolt) {
                IconButton(refresh, Modifier.testTag("auto_actualizar"), enabled = !busy) { Icon(AllThisIcons.Refresh, "Actualizar", tint = AllThisColors.SageDark) }
            }
            PullToRefreshBox(isRefreshing = busy, onRefresh = refresh, modifier = Modifier.weight(1f).fillMaxWidth()) {
                AutoList(data, st, catalog, query, { query = it }, category, { category = it }, sort, { sort = it }, message,
                    openItem = { detail = it; message = null }, openOwn = { own = it }, openTopic = { topic = it }, store = store)
            }
        }
    }

    ask?.let { a ->
        AlertDialog(
            onDismissRequest = { ask = null },
            containerColor = AllThisColors.Surface,
            title = { Text("¿Abrir un sitio desconocido?", color = AllThisColors.Ink) },
            text = { Text("El enlace lleva a «${a.host}», que no está entre las fuentes revisadas de AllThis. Ábrelo solo si te fías.", color = AllThisColors.Ink, modifier = Modifier.testTag("auto_host_desconocido")) },
            confirmButton = { TextButton({ ask = null; AutomationSync.opener.open(a.url) }, Modifier.testTag("auto_confirmar_host")) { Text("Abrir ${a.host}", color = AllThisColors.SageDeep) } },
            dismissButton = { TextButton({ ask = null }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
}

@Composable
private fun SectionTitle(text: String, sub: String? = null, tag: String? = null) {
    Column(Modifier.padding(top = 8.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}

@Composable
private fun AutoList(
    data: AppData, st: AutomationState, catalog: AutoCatalog,
    query: String, onQuery: (String) -> Unit, category: AutoCategory?, onCategory: (AutoCategory?) -> Unit,
    sort: AutoSort?, onSort: (AutoSort?) -> Unit, message: String?,
    openItem: (String) -> Unit, openOwn: (String) -> Unit, openTopic: (ForumTopic) -> Unit, store: Store,
) {
    val visible = remember(catalog) { catalog.visible }
    val filtered = remember(visible, category) { if (category == null) visible else visible.filter { it.category == category } }
    val searching = query.isNotBlank() || category != null || sort != null
    var aiOrder by remember(query, category) { mutableStateOf<List<String>?>(null) }
    var aiMsg by remember(query) { mutableStateOf<String?>(null) }
    val results = remember(query, filtered, sort, st.routinehub, aiOrder) {
        val base = AutomationSearch.search(query, filtered, max = 80)
        val sorted = if (sort != null) AutomationRanking.sort(base, sort, st.routinehub) else base
        aiOrder?.let { order -> val byId = sorted.associateBy { it.id }; order.mapNotNull { byId[it] } + sorted.filter { it.id !in order } } ?: sorted
    }
    val ownResults = remember(query, category) { AutomationSearch.ownFor(query, category) }
    val byId = remember(catalog) { catalog.visible.associateBy { it.id } }

    LazyColumn(Modifier.fillMaxSize().testTag("auto_lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "intro") {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Atajos de Apple revisados uno a uno, con su autor y de dónde salen. AllThis no instala nada por su cuenta: abre la vista previa de Atajos o la publicación original.",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                Text("Al actualizar (al entrar si los datos tienen más de un día o al deslizar hacia abajo) solo se consulta la versión publicada en RoutineHub de tus favoritos, de los que tienes o empezaste a instalar y de la ficha que abras, por su número (nunca el catálogo entero), y las listas públicas del foro de Automators. RoutineHub ve qué atajos se consultan (como si visitaras sus fichas) y tu dirección IP; no se envía tu nombre, tu cuenta ni ningún otro dato tuyo. Catálogo revisado el ${AutoText.date(catalog.consulted)}.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp).testTag("auto_que_consulta"))
                // Revisión del 10-dic: lo que no se puede hacer, dicho en la pantalla (docs/IOS_CENTRO_AUTOMATIZACIONES.md, «Lo que no hace»).
                Text("El catálogo no crece solo: ninguna fuente tiene una API de listados y las condiciones de RoutineHub, ShareShortcuts y Shortcuts Gallery no permiten leer sus listas automáticamente. Los atajos nuevos y las cifras llegan con cada versión de AllThis (son una instantánea con su fecha); los enlaces del foro se abren sueltos, sin entrar en el catálogo. El icono de cada atajo es el de su categoría: AllThis no descarga los iconos de los autores.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp).testTag("auto_no_crece"))
            }
        }
        if (st.lastError.isNotBlank()) item(key = "offline") {
            val lastOk = listOf(st.forum.fetchedAt, st.routinehub.values.maxOfOrNull { it.okAt } ?: 0L).max()
            val dataDate = if (lastOk > 0) dayOf(lastOk) else AutoText.date(catalog.consulted)
            val head = if (st.lastError.startsWith("Sin conexión")) "Sin conexión" else st.lastError.removeSuffix(".")
            Text("$head · datos del $dataDate", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("auto_sin_conexion"))
        }
        message?.let { m -> item(key = "msg") { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("auto_mensaje")) } }
        item(key = "buscar") {
            AllThisTextField(query, onQuery, "Buscar atajos", Modifier.testTag("auto_buscar"), leading = AllThisIcons.Search,
                placeholder = "Por ejemplo: quiero saber dónde aparqué")
        }
        item(key = "categorias") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("auto_categorias")) {
                item { CategoryChip("Todas", null, category == null) { onCategory(null) } }
                // Las 18 del encargo siempre (revisión del 10-dic: NFC no salía porque ningún atajo del catálogo es de NFC; su receta sí).
                items(AutoCategory.entries, key = { it.name }) { c ->
                    CategoryChip(c.label, c, category == c) { onCategory(if (category == c) null else c) }
                }
            }
        }
        item(key = "orden") {
            Column(Modifier.testTag("auto_orden")) {
                Text("Ordenar", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
                ChoiceChips(listOf<AutoSort?>(null) + AutoSort.entries, sort, { it?.label ?: if (query.isBlank()) "Secciones" else "Relevancia" }, onSort, Modifier.padding(top = 4.dp))
            }
        }
        if (searching) {
            if (ownResults.isNotEmpty()) {
                item(key = "own-head") { SectionTitle("De AllThis", "Acciones y recetas de AllThis para Atajos") }
                items(ownResults, key = { "own-r-" + it.id }) { a -> OwnCard(a) { openOwn(a.id) } }
            }
            if (category != null && results.isEmpty() && query.isBlank()) item(key = "cat-vacia") {
                Text("No hay atajos del catálogo en «${category.label}»${if (ownResults.isEmpty()) "." else "; arriba tienes lo de AllThis para esta categoría."}",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("auto_categoria_vacia"))
            }
            item(key = "res-head") {
                val sub = when (sort) {
                    null -> null
                    AutoSort.NAME -> "Por nombre"
                    AutoSort.PUBLISHED, AutoSort.UPDATED -> "Por fecha (la de RoutineHub si se ha consultado; si no, la del catálogo)"
                    AutoSort.RATING -> "Por valoración de la fuente que la publica (se indica cuál y la fecha del dato)."
                    else -> "Por ${sort.label.lowercase()} de la fuente principal de cada atajo (se indica cuál y la fecha del dato), en bloques por periodo: los totales no se comparan con las cifras de un mes o una semana, y nunca se suman plataformas."
                }
                SectionTitle(if (results.isEmpty()) "Sin resultados" else "${results.size} atajo${if (results.size == 1) "" else "s"}", sub, "auto_resultados")
            }
            if (st.aiButton && query.isNotBlank() && results.size > 1) item(key = "ia") {
                Column {
                    SubtleButton("Preguntar a la IA (solo reordena estos resultados)", {
                        val (sys, prompt) = AutomationSearch.aiPrompt(query, results)
                        aiMsg = "Preguntando a la IA local…"
                        LocalAiModel.run(sys, prompt, 40, {}) { text, err ->
                            if (text != null) { aiOrder = AutomationSearch.applyAiOrder(results, text).map { it.id }; aiMsg = "Orden propuesto por la IA local (los resultados son los mismos)." }
                            else aiMsg = err ?: "La IA no ha respondido."
                        }
                    }, Modifier.testTag("auto_preguntar_ia"), icon = AllThisIcons.AI)
                    aiMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
                }
            }
            // Por descargas o votos (revisión 10-dic): un bloque por periodo (totales, último mes, última semana, sin cifra) para que
            // nunca se comparen cifras de periodos distintos.
            val groups = if (sort == AutoSort.DOWNLOADS || sort == AutoSort.VOTES) AutomationRanking.periodGroups(results, sort)
                else listOf(com.allthis.ios.data.AutoPeriodGroup(null, "", results))
            groups.forEachIndexed { g, group ->
                if (group.title.isNotBlank() && groups.size > 1) item(key = "grupo-$g") {
                    Text(group.title, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp).testTag("auto_grupo_$g"))
                }
                items(group.items, key = { "r-" + it.id }) { i -> AutoCard(i, st, sortCaption(i, sort)) { openItem(i.id) } }
            }
            return@LazyColumn
        }

        // ── Secciones ──
        val dlSources = AutomationRanking.sources(visible, votes = false)
        if (dlSources.isNotEmpty()) item(key = "top-dl") { TopBySource("Más descargados", dlSources, visible, false, st, openItem, "auto_mas_descargados") }
        val voteSources = AutomationRanking.sources(visible, votes = true)
        if (voteSources.isNotEmpty()) item(key = "top-votes") { TopBySource("Más votados", voteSources, visible, true, st, openItem, "auto_mas_votados") }
        // Tendencias (revisión del 10-dic): el resumen mensual de gluebyte más reciente del catálogo (fuente local con fecha, siempre
        // disponible, también sin conexión) y, aparte, lo popular del foro de Automators. Los temas recientes ya no se hacen pasar por
        // tendencias: si no hay populares, salen con su propio título.
        val trend = AutomationRanking.trending(visible)
        item(key = "trend-head") {
            SectionTitle("Tendencias", trend?.let { "Descargas del último mes en el ${it.source.lowercase().removePrefix("routinehub (").removeSuffix(")").let { s -> "$s de RoutineHub" }} · dato del ${AutoText.date(it.dataDate)}. Es una instantánea del catálogo, no un dato en directo." }
                ?: "El catálogo no trae resúmenes mensuales.", "auto_tendencias")
        }
        trend?.items?.let { list -> items(list, key = { "tc-" + it.first.id }) { (i, s) ->
            AutoCard(i, st, if (AutomationConfig.figuresOn(s)) "${AutoText.short(s.downloads!!)} descargas en el mes · ${s.caption}" else s.caption) { openItem(i.id) }
        } }
        // Los temas guardados se vuelven a filtrar al enseñarlos (revisión 10-dic): si la lista de excluidos crece, los viejos tampoco salen.
        val hot = st.forum.hot.filterNot { com.allthis.ios.data.AutomationSafety.hiddenTopic(it.title, catalog) }.take(6)
        val recent = if (hot.isEmpty()) st.forum.latest.filterNot { com.allthis.ios.data.AutomationSafety.hiddenTopic(it.title, catalog) }.take(6) else emptyList()
        item(key = "forum-head") {
            SectionTitle(if (hot.isEmpty() && recent.isNotEmpty()) "Recientes en el foro" else "Populares en el foro",
                if (st.forum.fetchedAt > 0) "Estadísticas del foro de Automators (visitas, me gusta y respuestas; no son descargas) · dato del ${dayOf(st.forum.fetchedAt)}"
                else "Todavía no se ha consultado el foro de Automators: desliza hacia abajo para hacerlo.", "auto_foro")
        }
        items(hot.ifEmpty { recent }, key = { "t-" + it.id }) { t -> TopicCard(t) { openTopic(t) } }
        if (st.forum.top.isNotEmpty()) {
            item(key = "top-month-head") { SectionTitle("Más vistos del mes en el foro", "Estadísticas del foro de Automators · dato del ${dayOf(st.forum.fetchedAt)}") }
            items(st.forum.top.filterNot { com.allthis.ios.data.AutomationSafety.hiddenTopic(it.title, catalog) }.take(5), key = { "tm-" + it.id }) { t -> TopicCard(t) { openTopic(t) } }
        }
        item(key = "upd-head") { SectionTitle("Actualizados recientemente", "Por la fecha de su última versión (RoutineHub si se ha consultado; si no, la del catálogo)", "auto_actualizados") }
        items(AutomationRanking.recentlyUpdated(visible, st.routinehub, 6), key = { "u-" + it.first.id }) { (i, d) -> AutoCard(i, st, "Última versión del ${AutoText.date(d)}") { openItem(i.id) } }
        item(key = "new-head") { SectionTitle("Nuevos", "Por fecha de publicación", "auto_nuevos") }
        items(AutomationRanking.newest(visible, 6), key = { "n-" + it.first.id }) { (i, d) -> AutoCard(i, st, "Publicado el ${AutoText.date(d)}") { openItem(i.id) } }
        item(key = "rec-head") { SectionTitle("Recomendados", "Sin avisos de seguridad; primero los confirmados en iOS 27", "auto_recomendados") }
        items(AutomationRanking.recommended(visible, 8), key = { "rc-" + it.id }) { i -> AutoCard(i, st, null) { openItem(i.id) } }
        item(key = "fav-head") { SectionTitle("Favoritos", if (st.favorites.isEmpty()) "Pulsa «Añadir a favoritos» en la ficha de un atajo." else null, "auto_favoritos") }
        items(st.favorites.mapNotNull { byId[it] }, key = { "f-" + it.id }) { i -> AutoCard(i, st, null) { openItem(i.id) } }
        item(key = "hist-head") { SectionTitle("Historial de instalaciones iniciadas", if (st.installs.isEmpty()) "Todavía no has abierto ninguna instalación." else "Lo que abriste para instalar; AllThis no puede ver tu biblioteca de Atajos.", "auto_historial") }
        items(st.installs.reversed().take(10), key = { "h-" + it.id + it.at }) { h ->
            byId[h.id]?.let { i -> AutoCard(i, st, "Instalación iniciada el ${dayOf(h.at)}" + (h.version.takeIf { it.isNotBlank() }?.let { " · versión $it" } ?: "")) { openItem(i.id) } }
        }
        item(key = "own-head") { SectionTitle("Atajos propios de AllThis", "Acciones de AllThis para Atajos y recetas con los pasos para crearlas", "auto_propios") }
        items(OwnAutomations.all, key = { "o-" + it.id }) { a -> OwnCard(a) { openOwn(a.id) } }
        item(key = "opciones") {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Opciones", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                // Revisión del 10-dic: al encenderlo se pide el permiso de avisos (como en Captura de gastos o Descargas); sin él, el
                // aviso no llegaría y no se diría nada.
                var notifyMsg by remember { mutableStateOf<String?>(null) }
                SwitchRow("Avisar de versiones nuevas de mis favoritos", st.notifyFavorites, { on ->
                    store.setAutoNotify(on)
                    notifyMsg = null
                    if (on) runCatching { store.askNotify { ok -> if (!ok) notifyMsg = "iOS no deja a AllThis enviar avisos: actívalos en Ajustes del iPhone › Notificaciones (dentro de LiveContainer, en los de LiveContainer). Mientras tanto, las versiones nuevas se ven aquí con un punto." } }
                }, Modifier.testTag("auto_avisos"),
                    subtitle = "Como mucho una revisión al día: al abrir AllThis y, si está instalada directamente, también en segundo plano. Usa los avisos de AllThis. Para revisarlos se pide a RoutineHub la versión de cada favorito por su número (ve qué atajos se consultan, no quién eres).")
                notifyMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("auto_avisos_permiso")) }
                SwitchRow("Botón «Preguntar a la IA»", st.aiButton, { store.setAutoAiButton(it) }, Modifier.testTag("auto_ia"),
                    subtitle = "La IA local solo reordena los resultados del buscador; no busca fuera ni añade atajos.")
            }
        }
    }
}

private fun sortCaption(i: AutomationItem, sort: AutoSort?): String? = when (sort) {
    AutoSort.DOWNLOADS -> AutomationRanking.rankStat(i, false)?.takeIf { AutomationConfig.figuresOn(it) }?.let { "${AutoText.short(it.downloads!!)} descargas · ${it.caption}" }
    AutoSort.VOTES -> AutomationRanking.rankStat(i, true)?.takeIf { AutomationConfig.figuresOn(it) }?.let { "${AutoText.short(it.votes!!)} ${it.voteType.ifBlank { "votos" }} · ${it.caption}" }
    AutoSort.RATING -> i.rating?.takeIf { AutomationConfig.figuresOn(it) }?.let { "${it.voteType} · ${it.caption}" }
    else -> null
}

@Composable
private fun CategoryChip(label: String, c: AutoCategory?, selected: Boolean, onClick: () -> Unit) {
    val tag = "auto_categoria_" + (c?.name?.lowercase() ?: "todas")
    Pill(label, Modifier.clip(CircleShape).testTag(tag).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).semantics { this.selected = selected }.heightIn(min = 36.dp),
        container = if (selected) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle,
        content = if (selected) AllThisColors.SageDeep else AllThisColors.InkSoft,
        icon = c?.let { glyph(it).icon })
}

@Composable
private fun TopBySource(title: String, sources: List<com.allthis.ios.data.AutoRankSource>, items: List<AutomationItem>, votes: Boolean, st: AutomationState, openItem: (String) -> Unit, tag: String) {
    var source by remember(sources) { mutableStateOf(sources.first()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title, "Una clasificación por fuente y periodo (total, último mes o última semana); las cifras de fuentes o periodos distintos no se suman ni se comparan.", tag)
        // Cada ficha dice qué lista es (revisión 10-dic): antes salían tres «RoutineHub» iguales con clasificaciones distintas.
        if (sources.size > 1) ChoiceChips(sources, source, { it.title }, { source = it }, Modifier.testTag("${tag}_fuentes"))
        Text("Clasificación: ${source.title}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("${tag}_fuente"))
        AutomationRanking.topBySource(items, source, votes, 5).forEach { (i, s) ->
            val n = if (votes) s.votes else s.downloads
            AutoCard(i, st, if (n != null && AutomationConfig.figuresOn(s)) "${AutoText.short(n)} ${if (votes) s.voteType.ifBlank { "votos" } else "descargas"} · ${s.caption}" else s.caption) { openItem(i.id) }
        }
    }
}

@Composable
private fun AutoCard(i: AutomationItem, st: AutomationState, caption: String?, onClick: () -> Unit) {
    val g = glyph(i.category)
    val state = AutomationRanking.installState(i, st)
    val news = AutomationRanking.newVersion(i, st, Store.now())
    AllThisCard(Modifier.fillMaxWidth().testTag("auto_tarjeta_${i.id}"), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(g.icon, g.container, g.tint, size = 42.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(i.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    // Punto de versión nueva (revisión del 10-dic): también sin «Ya lo tengo», si RoutineHub dio una versión nueva.
                    if (news != null) Box(Modifier.padding(start = 6.dp).size(8.dp).clip(CircleShape).background(AllThisColors.Sage).testTag("auto_punto_${i.id}")
                        .semantics { contentDescription = "Versión nueva $news" })
                }
                // Autor y procedencia siempre (revisión del 10-dic: las tarjetas no decían el autor).
                Text("${i.category.label} · ${i.sourceLabel} · ${i.shortAuthor}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 2,
                    modifier = Modifier.testTag("auto_procedencia_${i.id}"))
                if (news != null && state != InstallState.UPDATE) Text("Nueva versión $news", style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, maxLines = 1)
                // Sin pie propio, la cifra de la fuente principal SIEMPRE con su fuente, su periodo y la fecha del dato (revisión 10-dic).
                val line = caption ?: i.primaryStat?.takeIf { AutomationConfig.figuresOn(it) }?.figuresLine
                line?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 2, modifier = Modifier.testTag("auto_cifra_tarjeta_${i.id}")) }
            }
            when {
                i.status == AutoStatus.BLOCKED || i.status == AutoStatus.OBSOLETE -> Pill(i.status.label, container = AllThisColors.SurfaceSubtle, content = AllThisColors.Danger)
                state != InstallState.NONE -> Pill(state.label, container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
                i.id in st.favorites -> Icon(AllThisIcons.StarFilled, "Favorito", tint = AllThisColors.Yellow)
            }
        }
    }
}

@Composable
private fun OwnCard(a: OwnAutomation, onClick: () -> Unit) {
    val g = glyph(a.category)
    AllThisCard(Modifier.fillMaxWidth().testTag("auto_propio_${a.id}"), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(if (a.kind == OwnKind.INTENT) AllThisIcons.Bolt else g.icon, g.container, g.tint, size = 42.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(a.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 1)
                Text(a.kind.label, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                Text(a.whatFor, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 2)
            }
            Pill("AllThis", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
        }
    }
}

@Composable
private fun TopicCard(t: ForumTopic, onClick: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("auto_tema_${t.id}"), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Mail, AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 42.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(t.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2)
                Text("Foro de Automators" + (t.author.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (AutomationConfig.showFigures[com.allthis.ios.data.AutoSource.AUTOMATORS] != false)
                    Text("${AutoText.count(t.views)} visitas · ${AutoText.count(t.likes)} me gusta · ${AutoText.count(t.replies)} respuestas", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
}

@Composable
private fun DetailBlock(title: String, tag: String? = null, content: @Composable () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

@Composable
private fun Body(text: String, tag: String? = null, color: Color = AllThisColors.InkSoft) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = if (tag != null) Modifier.testTag(tag) else Modifier)

@Composable
private fun AutoDetail(
    i: AutomationItem, st: AutomationState, host: HostInfo, catalog: AutoCatalog, message: String?, onBack: () -> Unit, store: Store,
    openLink: (String) -> Unit, setMessage: (String?) -> Unit,
) {
    val g = glyph(i.category)
    val state = AutomationRanking.installState(i, st)
    val rh = i.routinehubId?.let { st.routinehub[it] }
    val latest = AutomationRanking.latestVersion(i, st.routinehub)
    val updated = AutomationRanking.effectiveUpdate(i, st.routinehub)
    val target = remember(i) { AutomationInstall.target(i, catalog) }
    // Al abrir la ficha: su versión de RoutineHub si lleva más de un día sin consultarse.
    LaunchedEffect(i.id) { runCatching { AutomationSync.refreshOne(store, i) } }
    Column(Modifier.fillMaxSize().testTag("auto_ficha")) {
        ScreenTopBar(i.name, onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(g.icon, g.container, g.tint, size = 52.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(i.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                        Text("${i.category.label} · ${i.sourceLabel}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        Text("Autor: ${i.author.ifBlank { "sin indicar" }}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("auto_autor"))
                    }
                }
                if (i.status != AutoStatus.NORMAL || state != InstallState.NONE) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (i.status == AutoStatus.BLOCKED || i.status == AutoStatus.OBSOLETE) Pill(i.status.label, Modifier.testTag("auto_estado"), container = AllThisColors.SurfaceSubtle, content = AllThisColors.Danger, icon = AllThisIcons.Warning)
                    if (i.status == AutoStatus.WARN) Pill(i.status.label, container = AllThisColors.YellowContainer, content = AllThisColors.Ink, icon = AllThisIcons.Info)
                    if (state != InstallState.NONE) Pill(state.label, Modifier.testTag("auto_instalacion"), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
                }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("auto_mensaje")) }

            if (!i.installable) DetailBlock(if (i.status == AutoStatus.OBSOLETE) "Obsoleto" else "Bloqueado por seguridad", "auto_motivo") {
                Body(i.riskNote ?: "AllThis no lo ofrece para instalar.", color = AllThisColors.Ink)
                Body("No se puede instalar desde AllThis. Puedes ver la publicación original para leer el contexto.")
            }
            DetailBlock("Qué hace") { Body(i.summary, "auto_resumen") }
            if (i.whatFor.isNotBlank()) DetailBlock("Para qué sirve") { Body(i.whatFor) }
            if (i.status == AutoStatus.WARN && !i.riskNote.isNullOrBlank()) DetailBlock("Aviso", "auto_aviso") { Body(i.riskNote, color = AllThisColors.Ink) }

            DetailBlock("Cifras por fuente", "auto_cifras") {
                val shown = i.stats.filter { AutomationConfig.figuresOn(it) }
                if (shown.isEmpty()) Body("Sin cifras publicadas.")
                shown.forEachIndexed { n, s ->
                    val nums = listOfNotNull(s.downloads?.let { "${AutoText.count(it)} descargas" }, s.votes?.let { "${AutoText.count(it)} ${s.voteType.ifBlank { "votos" }}" })
                        .ifEmpty { listOfNotNull(s.voteType.takeIf { it.isNotBlank() }) }
                    Column(Modifier.testTag("auto_cifra_$n")) {
                        if (nums.isNotEmpty()) Text(nums.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                        Text(s.caption, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                }
                Text("Cada cifra es de su fuente y de su fecha: no se suman ni se comparan entre plataformas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }

            DetailBlock("Versión", "auto_version") {
                Body(if (latest.isNotBlank()) "Versión $latest" else "Versión sin indicar")
                updated?.let { Body("Última actualización: ${AutoText.date(it)}") }
                if (rh != null && rh.version.isNotBlank()) {
                    val known = st.knownVersions[i.id]
                    val release = AutoText.parseRelease(rh.release)?.let { " del " + AutoText.date(it) }.orEmpty()
                    if (AutomationRanking.newVersion(i, st, Store.now()) != null || (known == null && AutoText.normVersion(rh.version) != AutoText.normVersion(i.baselineVersion) && i.baselineVersion.isNotBlank()))
                        Body("Nueva versión ${rh.version}$release", "auto_nueva_version", AllThisColors.Ink)
                    Text("Comprobado en RoutineHub el ${dayOf(rh.okAt.takeIf { it > 0 } ?: rh.requestedAt)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    SubtleButton("Historial de cambios en RoutineHub", { openLink(com.allthis.ios.data.AutomationEndpoints.changelog(rh.id)) }, Modifier.testTag("auto_historial_cambios"), icon = AllThisIcons.History)
                }
                val changes = st.changes.filter { it.id == i.id }.reversed()
                if (changes.isNotEmpty()) {
                    Text("Cambios detectados", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
                    changes.take(8).forEach { c ->
                        val d = AutoText.parseRelease(c.release)?.let { " del " + AutoText.date(it) }.orEmpty()
                        Text("Versión ${c.version}$d" + (c.previous.takeIf { it.isNotBlank() }?.let { " (antes $it)" } ?: "") + " · visto el ${dayOf(c.detectedAt)}",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }

            DetailBlock("Compatibilidad", "auto_compatibilidad") {
                Body(i.iosText.ifBlank { "Sin datos de compatibilidad." })
                if (!i.ios27Confirmed) Body("No está confirmado en iOS 27: puede que alguna acción no funcione.", "auto_ios27", AllThisColors.Ink)
                val old = updated?.let { d -> (Format.dayOf(Store.now()).take(4).toIntOrNull() ?: d.year) - d.year >= 2 } == true
                if (old) Body("Lleva tiempo sin actualizarse: revisa los comentarios de la publicación antes de instalarlo.", "auto_antiguo", AllThisColors.Ink)
            }
            if (i.permissions.isNotBlank() || i.needsAppleIntelligence) DetailBlock("Requisitos y permisos") {
                if (i.permissions.isNotBlank()) Body(i.permissions)
                if (i.needsAppleIntelligence) Body("Necesita Apple Intelligence (iPhone compatible y activada).")
            }
            val (servicesKind, servicesText) = AutomationRanking.services(i)
            if (servicesKind != ServicesKind.NONE) DetailBlock("Servicios externos", "auto_servicios") {
                Body(servicesText, "auto_servicios_texto", AllThisColors.Ink)
            }

            if (i.installable && target != null) DetailBlock("Instalar", "auto_bloque_instalar") {
                Body(if (target.viaIcloud) "Se abre Atajos con la vista previa del atajo del autor: revisa las acciones y pulsa «Añadir atajo»."
                    else "No hay enlace de iCloud revisado: se abre la publicación original en el navegador y la instalación se hace desde allí.")
                // Revisión 10-dic: qué hace Atajos con un nombre repetido no está documentado por Apple ni comprobado en iOS 27; no se
                // afirma nada y se dice cómo proteger un atajo modificado (Duplicar, guía de Apple).
                Body("AllThis no toca tu biblioteca de Atajos ni puede ver si ya lo tienes, así que nunca sobrescribe nada por su cuenta. Qué hace Atajos si ya tienes uno con el mismo nombre (añadirlo aparte o proponer sustituirlo) no está comprobado en iOS 27: si cambiaste tu atajo, duplícalo antes en Atajos (mantén pulsado › Duplicar) para no perder tus cambios.", "auto_aviso_duplicados")
                if (host.mode == InstallMode.LIVECONTAINER) Body("Dentro de LiveContainer, cuando termines vuelve a AllThis a mano (desde LiveContainer).", "auto_nota_livecontainer")
                PrimaryButton(if (target.viaIcloud) "Instalar en Atajos" else "Descargar desde la publicación", {
                    val t = store.startAutoInstall(i)
                    setMessage(if (t == null) "No se ha podido abrir el enlace." else "Instalación iniciada el ${dayOf(Store.now())}. Cuando lo tengas en Atajos, pulsa «Ya lo tengo».")
                }, Modifier.fillMaxWidth().testTag("auto_instalar"), icon = AllThisIcons.Download)
                // «Ya lo tengo» siempre (revisión del 10-dic): quien ya tenía el atajo lo dice sin pasar por Instalar ni apuntar una
                // instalación que no hizo.
                val owned = st.owned.any { it.id == i.id }
                SubtleButton(if (owned) "Ya no lo tengo" else "Ya lo tengo", {
                    store.setAutoOwned(i, !owned)
                    val v = store.data.value.automations.knownVersions[i.id].orEmpty()
                    setMessage(when {
                        owned -> "Quitado de los que tienes."
                        v.isNotBlank() -> "Apuntado: tienes la versión $v. AllThis avisará con un punto si sale otra."
                        else -> "Apuntado. La versión que tienes se comprobará en RoutineHub en la próxima actualización (no se sabe aún cuál publica ahora el autor)."
                    })
                }, Modifier.testTag("auto_ya_lo_tengo"), icon = AllThisIcons.Check)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val fav = i.id in st.favorites
                SubtleButton(if (fav) "Quitar de favoritos" else "Añadir a favoritos", { store.toggleAutoFavorite(i.id) }, Modifier.testTag("auto_favorito"),
                    icon = if (fav) AllThisIcons.StarFilled else AllThisIcons.Star)
            }
            SubtleButton("Ver publicación original", { AutomationInstall.originalPost(i, catalog)?.let { AutomationSync.opener.open(it) } ?: openLink(i.url) }, Modifier.testTag("auto_original"), icon = AllThisIcons.OpenExternal)
            SubtleButton("Volver", onBack, Modifier.testTag("auto_volver"), icon = AllThisIcons.Back)
        }
    }
}

@Composable
private fun OwnDetail(a: OwnAutomation, host: HostInfo, lcLaunchUrl: String, onBack: () -> Unit, go: (Screen) -> Unit, openLink: (String) -> Unit, data: AppData, store: Store, openOwn: (String) -> Unit) {
    var copied by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().testTag("auto_ficha_propia")) {
        ScreenTopBar(a.title, onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text(a.kind.label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark)
                Text(a.summary, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
                Text(OwnAutomations.modeNote(a, host), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp).testTag("auto_modo"))
            }
            if (a.whatFor.isNotBlank()) DetailBlock("Para qué sirve") { Body(a.whatFor) }
            // Acciones propias (10-dic): cómo se usa en cada modo, la frase del atajo de app y «Probar en AllThis».
            if (a.action != null) DetailBlock("Cómo usarla", "auto_como_usarla") {
                Body("Instalada directamente: acción «${a.intentName}» en la app Atajos" + if (a.phrase != null) ", y además sale sola como atajo de AllThis." else " (no sale sola: añádela a un atajo).")
                Body("Dentro de LiveContainer: con el enlace allthis:// de abajo (AllThis se abre y lo confirmas)" + (OwnAutomations.inboxText(a)?.let { " o con $it" } ?: "") + ".")
                a.phrase?.let { Body("Frase del atajo: «$it».", "auto_frase", AllThisColors.Ink) }
                Body(OwnAutomations.SIRI_NOTE)
            }
            if (a.triggers.isNotEmpty()) DetailBlock("Disparador") { a.triggers.forEach { Body("• $it") } }
            DetailBlock("Pasos", "auto_pasos") {
                val steps = (if (a.kind == OwnKind.RECIPE) OwnAutomations.ios27Steps else emptyList()) + a.steps
                steps.forEachIndexed { n, s -> Body("${n + 1}. $s") }
            }
            a.inbox?.let { DetailBlock("Buzón de Recordatorios") {
                Body("La lista «$it» hace de buzón: lo que entra ahí lo recoge AllThis al abrirse, también dentro de LiveContainer.")
                a.inboxNote?.let { n -> Body("Ojo: ${n.replaceFirstChar { c -> c.uppercase() }}.", "auto_buzon_diferente", AllThisColors.Ink) }
            } }
            if (a.links.isNotEmpty()) DetailBlock("Enlaces de AllThis para «Abrir URL»", "auto_enlaces") {
                Text(InstallModes.shortcutLinkKind(host, lcLaunchUrl), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                a.links.forEachIndexed { n, l ->
                    val url = InstallModes.shortcutLink(l.url, host, lcLaunchUrl)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                            Text(l.url, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                        }
                        IconButton({ Clipboard.copy(url); copied = l.label }, Modifier.testTag("auto_copiar_$n")) { Icon(AllThisIcons.Copy, "Copiar enlace: ${l.label}", tint = AllThisColors.SageDark) }
                    }
                }
                copied?.let { Text("Copiado: $it. Pégalo en la acción «Abrir URL».", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink) }
            }
            if (a.permissions.isNotBlank()) DetailBlock("Permisos") { Body(a.permissions) }
            if (a.iosText.isNotBlank()) DetailBlock("Compatibilidad") { Body(a.iosText) }
            a.riskNote?.takeIf { it.isNotBlank() }?.let { DetailBlock("Aviso") { Body(it, color = AllThisColors.Ink) } }
            a.action?.let { code -> OwnActionTester(code, data, store, go) }
            OwnAutomations.recipeFor(a)?.let { r -> SubtleButton("Receta relacionada: ${r.title}", { openOwn(r.id) }, Modifier.testTag("auto_receta_relacionada"), icon = AllThisIcons.Bolt) }
            // De la receta a sus acciones (revisión del 10-dic: el enlace solo iba de la acción a la receta).
            OwnAutomations.relatedActions(a).forEachIndexed { n, r ->
                SubtleButton("Acción de AllThis: ${r.title}", { openOwn(r.id) }, Modifier.testTag("auto_accion_relacionada_$n"), icon = AllThisIcons.Bolt)
            }
            ownScreen(a.screen)?.let { s -> PrimaryButton("Abrir en AllThis", { go(s) }, Modifier.fillMaxWidth().testTag("auto_abrir_allthis"), icon = AllThisIcons.Arrow) }
            if (a.sourceUrl.isNotBlank()) SubtleButton("Ver la guía original", { openLink(a.sourceUrl) }, Modifier.testTag("auto_guia"), icon = AllThisIcons.OpenExternal)
            SubtleButton("Volver", onBack, Modifier.testTag("auto_volver"), icon = AllThisIcons.Back)
        }
    }
}

@Composable
private fun TopicDetail(t: ForumTopic, st: AutomationState, catalog: AutoCatalog, store: Store, onBack: () -> Unit, openItem: (String) -> Unit, openLink: (String) -> Unit) {
    var links by rememberField<List<ForumLink>?>(null, false, t.id)
    var failed by rememberField(false, false, t.id)
    // Al abrir el tema (y solo entonces) se leen sus enlaces de atajos.
    LaunchedEffect(t.id) { if (links != null && !failed) return@LaunchedEffect; links = null; failed = false; val r = runCatching { AutomationSync.topicLinks(t.id, catalog, store = store) }.getOrNull(); currentCoroutineContext().ensureActive(); links = r.orEmpty(); failed = r == null }
    Column(Modifier.fillMaxSize().testTag("auto_ficha_tema")) {
        ScreenTopBar(t.title, onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text(t.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                Text("Foro de Automators" + (t.author.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (AutomationConfig.showFigures[com.allthis.ios.data.AutoSource.AUTOMATORS] != false)
                    Text("Estadísticas del foro: ${AutoText.count(t.views)} visitas · ${AutoText.count(t.likes)} me gusta · ${AutoText.count(t.replies)} respuestas · dato del ${dayOf(st.forum.fetchedAt.takeIf { it > 0 } ?: Store.now())}",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp))
            }
            DetailBlock("Enlaces de atajos del tema", "auto_enlaces_tema") {
                Body("Enlaces publicados por un usuario, no verificados. Revisa las acciones en la vista previa de Atajos antes de añadirlo.", "auto_no_verificados", AllThisColors.Ink)
                when {
                    links == null -> Body("Leyendo el tema…")
                    failed -> Body("No se ha podido leer el tema ahora.")
                    links!!.isEmpty() -> Body("El tema no tiene enlaces de atajos.")
                    else -> links!!.forEachIndexed { n, l ->
                        val name = l.catalogId?.let { catalog.byId(it)?.name }
                        SubtleButton(name?.let { "Ver «$it» en el catálogo" } ?: if (l.icloud) "Abrir en Atajos (iCloud)" else "Ver en RoutineHub",
                            { if (l.catalogId != null) openItem(l.catalogId) else openLink(l.url) }, Modifier.testTag("auto_enlace_$n"),
                            icon = if (l.catalogId != null) AllThisIcons.Arrow else AllThisIcons.OpenExternal)
                    }
                }
            }
            SubtleButton("Ver el tema en el foro", { openLink("https://talk.automators.fm/t/${t.id}") }, Modifier.testTag("auto_original"), icon = AllThisIcons.OpenExternal)
            SubtleButton("Volver", onBack, Modifier.testTag("auto_volver"), icon = AllThisIcons.Back)
        }
    }
}
