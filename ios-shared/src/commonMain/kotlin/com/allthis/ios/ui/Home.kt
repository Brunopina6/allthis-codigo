package com.allthis.ios.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.common.modules.HomeTile
import com.allthis.core.common.modules.HomeTiles
import com.allthis.ios.data.HomeSections
import org.jetbrains.compose.resources.decodeToImageBitmap
import com.allthis.core.designsystem.component.FitText
import com.allthis.core.designsystem.component.LARGE_FONT
import com.allthis.core.designsystem.capsule.HorizontalCapsule
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.component.AllThisBrand
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.feature.dashboard.themeDecor
import com.allthis.ios.IosAvailability
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Birthdays
import com.allthis.ios.data.CalKind
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.NextDay
import com.allthis.ios.data.NextEvent
import com.allthis.ios.data.TaskItem
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

/**
 * Inicio de iPhone con el estilo de cada tema de Android: adorno, saludo con el resumen del día, campana «Necesita tu atención»,
 * cápsula de líquido, próximos eventos, resumen del mes, hoy, notas, espacios y la barra inferior de cada tema.
 *
 * [data] llega ya sin las secciones protegidas y cerradas ([lockedNodes]); por eso nada protegido ni de la bóveda sale aquí.
 */
@Composable
fun HomeScreen(
    data: AppData,
    go: (Screen) -> Unit,
    onToggleTask: (String) -> Unit,
    lockedNodes: Set<String> = emptySet(),
    onDemo: () -> Unit = {},
    onUnlock: () -> Unit = {},
    /**
     * Aviso del plan «He perdido el iPhone» calculado con los datos completos (App.kt). [data] llega ya sin lo de los nodos
     * protegidos y, con la Ficha de emergencia bloqueada, sin sus contactos: con eso la huella nunca cuadraba y el aviso salía siempre.
     */
    lostPhoneWarn: Boolean? = null,
    onClearRecent: () -> Unit = {},
) {
    val theme = ThemeState.current
    val now = Format.nowLocal()
    val today = now.date
    val todayIso = today.toString()
    val pending = data.tasks.filter { !it.done }
    val dueToday = pending.filter { it.due != null && it.due <= todayIso }
    val doneToday = data.tasks.count { it.done && it.doneAt != null && Format.dayOf(it.doneAt) == todayIso }
    // «Este mes»: con las reglas de Finanzas (sin transferencias propias, anulados ni duplicados).
    val balance = HomeLogic.monthBalance(data.movements, today)
    val attention = remember(data.events, data.tasks, todayIso) { HomeLogic.attention(data.events, data.tasks, now) }
    val empty = HomeLogic.isEmpty(data, lockedNodes)
    var showAttention by remember { mutableStateOf(false) }
    val sections = HomeSections.visible(data)
    val (next, nextNow) = rememberNextDay(data, HomeSections.HERO in sections)

    val list = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(), list,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = homeTop, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "header") {
            Box(if (glowsAtRoot(theme.layout)) Modifier else Modifier.themeDecor(theme.layout, AllThisColors.Sage, AllThisColors.AccentTop, 18.dp)) {
                Header(data.avatarPath, attention.isNotEmpty(), onBell = { showAttention = !showAttention },
                    onAdd = { go(Screen.NoteEdit(null)) }, onSettings = { go(Screen.Settings) }, onSearch = { SearchMemory.clear(); go(Screen.Search) })
            }
        }
        if (showAttention) item(key = "atencion") { AttentionCard(attention, go) { showAttention = false } }
        item(key = "greeting") { Greeting(data.userName, HomeLogic.summary(data.tasks, data.events, now)) }
        // «Seguir donde lo dejaste» (9-dic): lo último abierto, sin lo borrado ni lo protegido y cerrado.
        val recents = if (HomeSections.RECENT in data.homeHidden) emptyList() else com.allthis.ios.data.Recent.shown(data, lockedNodes)
        if (recents.isNotEmpty()) item(key = "seguir") { RecentRow(recents, data, go, onClearRecent) }
        // Inicio vacío: bienvenida (en el sitio de la cápsula; si la cápsula está oculta, aquí arriba).
        if (empty && HomeSections.HERO !in sections) item(key = "bienvenida") { WelcomeCard(go, onDemo) }
        val pinned = data.notes.sortedWith(compareByDescending<com.allthis.ios.data.Note> { it.pinned }.thenByDescending { it.updatedAt }).take(2)
        // Cápsula principal: lo pendiente del día más próximo con algo en la Agenda ([NextDay]). Sin nada por delante, una tarea destacada
        // que se haya pasado de fecha o, si no, las tareas de hoy. Solo si la cápsula se ve: oculta, todo sigue en «Próximos eventos».
        val important = if (HomeSections.HERO in sections && !empty && next.isEmpty()) HomeLogic.important(data.events, data.tasks, now) else null
        val heroEvents = next.filter { it.kind == CalKind.EVENT }.map { it.id }.toSet()
        val heroEventId = heroEvents.firstOrNull() ?: important?.eventId
        val otherEvents = data.events.filterNot { it.id in heroEvents }
        // Tarjetas en el orden y con las ocultas de Ajustes › Personalizar inicio.
        for (section in sections) when (section) {
        HomeSections.HERO -> item(key = "hero") {
            when {
                next.size == 1 -> NextPill(next.single(), nextNow) { go(screenOf(next.single())) }
                next.size > 1 -> {
                    val h = heroLook()
                    NextDayBars(next, nextNow, BarInk(h.look, h.textColor, h.titleColor, h.iconTint, h.softAlpha)) { go(screenOf(it)) }
                }
                empty -> WelcomeCard(go, onDemo)
                // Lava solo si lo más importante es la cuenta atrás de un cumpleaños (0.14).
                important != null -> ImportantPill(important, lava = heroEventId?.let { id -> data.events.firstOrNull { it.id == id } }?.let(Birthdays::isBirthday) == true) { go(important.taskId?.let { Screen.TaskEdit(it) } ?: Screen.CountdownEdit(important.eventId)) }
                else -> TodayPill(dueToday.size, doneToday) { go(Screen.Tasks) }
            }
        }
        HomeSections.EVENTS -> item(key = "events") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeSectionTitle("Próximos eventos", "Ver todos", "Ver todas las cuentas atrás") { go(Screen.Countdown) }
                // Las destacadas (hasta 2) o, si no hay, la más próxima (las que se repiten cuentan su siguiente fecha), sin la de la cápsula grande.
                val featured = HomeLogic.featured(otherEvents, now, heroEventId)
                Column(Modifier.testTag("inicio-evento"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (featured.isEmpty() && heroEventId == null) AllThisCard(Modifier.fillMaxWidth(), onClick = { go(Screen.CountdownEdit(null)) }) {
                        Text("Sin acontecimientos próximos.", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodyLarge)
                        SubtleButton("Crear cuenta atrás", { go(Screen.CountdownEdit(null)) }, Modifier.testTag("crear-cuenta-atras"), icon = AllThisIcons.Add)
                    }
                    // Tocar una cuenta atrás abre su detalle (como `openEvent` de Android).
                    featured.forEach { e -> EventCard(e, now) { go(Screen.CountdownEdit(e.id)) } }
                }
                // Lista de Android (`UpcomingCard`): las 4 siguientes con lo que falta; sin repetir las de arriba.
                val rows = HomeLogic.upcomingRows(otherEvents, now, heroEventId = heroEventId)
                if (rows.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("inicio-proximos"), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    rows.forEachIndexed { i, e ->
                        if (i > 0) androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 62.dp), color = AllThisColors.Outline)
                        UpcomingRow(e, now) { go(Screen.CountdownEdit(e.id)) }
                    }
                }
                // Todo está ya en la cápsula de arriba: se dice, en vez de dejar el título sin nada debajo (visto en el iPhone).
                if (featured.isEmpty() && rows.isEmpty() && heroEventId != null) Text("Nada más por ahora: lo más próximo está arriba.",
                    color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("inicio-eventos-arriba"))
            }
        }
        HomeSections.STATS -> item(key = "stats") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val stats = @Composable { m: Modifier ->
                    Stat(pending.size.toString(), "Tareas", AllThisIcons.Reminders, AllThisColors.LavenderContainer, AllThisColors.Lavender, m.testTag("ir-tareas")) { go(Screen.Tasks) }
                    Stat(data.notes.size.toString(), "Notas", AllThisIcons.Notes, AllThisColors.YellowContainer, AllThisColors.Yellow, m.testTag("ir-notas")) { go(Screen.Notes) }
                    Stat(Format.moneyShort(balance), "Este mes", AllThisIcons.Finances, AllThisColors.SageContainer, AllThisColors.Sage, m.testTag("ir-finanzas")) { go(Screen.Finance) }
                }
                // Con letra grande, una debajo de otra: las tres juntas cortaban el saldo.
                if (largeFont()) stats(Modifier.fillMaxWidth()) else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { stats(Modifier.weight(1f)) }
                // «Tus finanzas» de Android: gasto neto del mes, cómo vas, el presupuesto más gastado y lo que está por revisar.
                // Con remember: la previsión detecta los recibos recorriendo todos los movimientos.
                val financeHidden = "finance.main" in lockedNodes
                remember(data, today, financeHidden) { HomeLogic.finance(data, today, financeHidden = financeHidden) }?.let { g -> FinanceGlanceCard(g) { go(Screen.Finance) } }
            }
        }
        HomeSections.TODAY -> item(key = "today") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeSectionTitle("Hoy", "Ver todo", "Ver todas las tareas") { go(Screen.Tasks) }
                AllThisCard(Modifier.fillMaxWidth().testTag("inicio-hoy"), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) { Column(Modifier.animateContentSize()) { // Dentro: por fuera recortaría la sombra.
                    val agenda = HomeLogic.agenda(data.tasks, todayIso)
                    // Tareas con casilla y, debajo, los recordatorios con campana (como `TodayCard` de Android).
                    val rows = agenda.taskRows.take(4)
                    val bells = agenda.reminders.take(3)
                    if (rows.isEmpty() && bells.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { go(Screen.TaskEdit(null)) }.padding(vertical = 8.dp)) {
                            Icon(AllThisIcons.Check, null, tint = AllThisColors.Sage, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Nada pendiente para hoy. ¡Disfruta!", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                        }
                    }
                    rows.forEach { t -> TaskLine(t, t.id in agenda.overdue, todayIso) { onToggleTask(t.id) } }
                    if (rows.isNotEmpty() && bells.isNotEmpty()) androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp), color = AllThisColors.Outline)
                    bells.forEach { r -> ReminderLine(r, todayIso) { go(Screen.Tasks) } }
                    // Recordatorios de Apple y Siri de hoy (si se activaron; no con Tareas protegida con Face ID).
                    if ("agenda.reminders" !in lockedNodes) HomeAppleReminders(data, todayIso)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        if (agenda.rows.size > rows.size + bells.size) Text("y ${agenda.rows.size - rows.size - bells.size} más", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
                        SubtleButton("Añadir", { go(Screen.TaskEdit(null)) }, Modifier.testTag("hoy-anadir"), icon = AllThisIcons.Add)
                    }
                } }
            }
        }
        HomeSections.NOTES -> if (pinned.isNotEmpty()) item(key = "notes") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeSectionTitle("Notas", "Ver todas", "Ver todas las notas") { go(Screen.Notes) }
                val large = largeFont()
                val notes = @Composable { m: Modifier ->
                    pinned.forEach { n ->
                        AllThisCard(m, onClick = { go(Screen.NoteEdit(n.id)) }, contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (n.pinned) Icon(AllThisIcons.Pin, null, tint = AllThisColors.Sage, modifier = Modifier.size(16.dp).padding(end = 4.dp))
                                Text(n.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = if (large) 4 else 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(n.body, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                if (large) notes(Modifier.fillMaxWidth().heightIn(min = 108.dp)) else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { notes(Modifier.weight(1f).height(108.dp)); if (pinned.size == 1) Spacer(Modifier.weight(1f)) }
            }
        }
        HomeSections.SPACES -> item(key = "spaces") {
            // Áreas (sin las de módulos apagados) y apartados fijados con la chincheta; en modo sencillo, solo los básicos elegidos.
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeSectionTitle(if (data.simpleMode) "Lo básico" else "Mis espacios", null) {}
                SpacesGrid(homeTiles(data), go, extras = if (data.simpleMode) emptyList() else IosSpaces.all, columns = data.spacesColumns)
            }
        }
        }
        // Precio de la luz (9-dic): solo si la persona lo activó (se descarga de REE).
        if (data.lightOn) item(key = "luz") { LightCard { go(Screen.Electricity) } }
        // Como Android: si hay secciones protegidas y cerradas, se dice que hay contenido oculto (sin decir qué ni cuánto).
        if (lockedNodes.isNotEmpty()) item(key = "protegido") {
            AllThisCard(Modifier.fillMaxWidth().testTag("inicio-protegido"), onClick = onUnlock) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AllThisIcons.Lock, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 40.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Contenido protegido oculto", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                        Text("Algunas secciones están protegidas. Toca para abrirlas con Face ID o el código.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Icon(AllThisIcons.LockOpen, null, tint = AllThisColors.SageDark)
                }
            }
        }
        // Recordatorio de copia al abrir la app si toca (iOS no deja hacer la copia automática con la app cerrada, como Android).
        if (com.allthis.ios.data.BackupReminder.due(data, com.allthis.ios.data.Store.now())) item(key = "copia") {
            AllThisCard(Modifier.fillMaxWidth().testTag("inicio-copia"), onClick = { go(Screen.Settings) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AllThisIcons.Lock, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 40.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Toca hacer una copia", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                        Text(com.allthis.ios.data.BackupReminder.status(data, com.allthis.ios.data.Store.now()) + " Toca para hacerla en Ajustes.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Icon(AllThisIcons.Arrow, null, tint = AllThisColors.SageDark)
                }
            }
        }
        // 9-dic: copia de la bóveda con cambios sin guardar (solo el número de cambios, nunca qué hay dentro) y plan del iPhone desactualizado.
        if (com.allthis.ios.data.VaultBackup.due(data, com.allthis.ios.data.Store.now())) item(key = "copia-boveda") {
            HomeNotice("inicio-copia-boveda", AllThisIcons.Vault, "Copia de la bóveda",
                com.allthis.ios.data.VaultBackup.text(data, com.allthis.ios.data.Store.now()) + " Toca para hacerla.") { go(Screen.Vault) }
        }
        if ((lostPhoneWarn ?: com.allthis.ios.data.LostPhonePlan.shouldWarn(data, com.allthis.ios.data.Store.now())) && "files.documents" !in lockedNodes) item(key = "plan-iphone") {
            HomeNotice("inicio-plan-iphone", AllThisIcons.Lock, "Plan «He perdido el iPhone»",
                com.allthis.ios.data.LostPhonePlan.stateText(data, com.allthis.ios.data.Store.now())) { go(Screen.LostPhone) }
        }
        item(key = "personalizar") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SubtleButton("Personalizar inicio", { go(Screen.CustomizeHome) }, Modifier.testTag("inicio-personalizar"), icon = AllThisIcons.Tune)
            }
        }
    }
    }
}

/** Accesos del Inicio con los ajustes de Android: módulos apagados, apartados fijados, orden y modo sencillo. */
internal fun homeTiles(data: AppData): List<HomeTile> {
    val off = data.disabledModules.toSet()
    return if (data.simpleMode) HomeTiles.simple(off, data.simpleNodes, data.pinnedNodes, data.tileOrder)
    else HomeTiles.build(off, data.pinnedNodes, data.tileOrder)
}

/** Rejilla de accesos (también la usa la pantalla «Módulos»). Los fijados y los del modo sencillo abren su pantalla directamente. */
@Composable
internal fun SpacesGrid(tiles: List<HomeTile>, go: (Screen) -> Unit, extras: List<IosSpace> = emptyList(), columns: Int = 3) {
    // Las áreas del árbol de módulos (compartido con Android) y, detrás, los espacios que solo tiene el iPhone ([IosSpaces]).
    val cells: List<Any> = tiles + extras
    // Con letra grande, menos columnas (hasta una), para que los nombres no se corten (rediseño, orden 6).
    val cols = SpacesLayout.columns(columns, androidx.compose.ui.platform.LocalDensity.current.fontScale)
    if (cols == 1) { SpacesList(cells, go); return }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cells.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { cell ->
                    if (cell is IosSpace) SpaceTile(cell.styleId, cell.label, true, false, Modifier.weight(1f).testTag("acceso-${cell.id}")) { go(cell.screen) }
                    else {
                    val t = cell as HomeTile
                    val direct = t.pinned || t.simple
                    SpaceTile(t.id, HomeLogic.tileLabel(t), if (direct) t.id in IosAvailability.ready else IosAvailability.areaHasReady(t.id), t.pinned, Modifier.weight(1f).testTag("acceso-${t.id}")) {
                        go(spaceTarget(t))
                    }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Header(avatarPath: String, hasAttention: Boolean, onBell: () -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onSearch: () -> Unit) {
    // La «A» suministrada por Bruno (17-dic) en todos los temas, antiguos y nuevos; el logo 1 o el 2 según Ajustes.
    val compact = ThemeState.current.layout == HomeLayout.SAGE || ThemeState.current.layout == HomeLayout.CLASSIC
    val mark = if (compact) 34.dp else 38.dp
    val size = if (compact) 26.sp else 30.sp
    // La marca se lee siempre entera a su tamaño (19-dic, Bruno): si con los cuatro botones no cabe en la línea, los botones bajan a la suya.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("cabecera")) {
        val actions: @Composable () -> Unit = { HeaderActions(avatarPath, hasAttention, onBell, onAdd, onSettings, onSearch) }
        if (brandWidth(mark, size) + HEADER_GAP + HEADER_ACTIONS <= maxWidth) Row(verticalAlignment = Alignment.CenterVertically) {
            LogoBrand(Modifier.weight(1f), markSize = mark, fontSize = size)
            actions()
        } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LogoBrand(Modifier.fillMaxWidth(), markSize = mark, fontSize = size)
            Row(Modifier.fillMaxWidth().testTag("cabecera-acciones"), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { actions() }
        }
    }
}

/** Cuatro botones de 44 pt (la zona táctil mínima de Apple) con 6 pt entre ellos. */
private val HEADER_ACTIONS = 44.dp * 4 + 6.dp * 3
private val HEADER_GAP = 8.dp

/** Buscar, avisos, nota rápida y Ajustes. */
@Composable
private fun HeaderActions(avatarPath: String, hasAttention: Boolean, onBell: () -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onSearch: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundButton(AllThisIcons.Search, "Buscar en todo", filled = false, onClick = onSearch)
        Spacer(Modifier.width(6.dp))
        // Campana de Android: el punto dice que hay algo que mirar; al tocarla se abre «Necesita tu atención».
        Box {
            RoundButton(if (hasAttention) AllThisIcons.BellActive else AllThisIcons.Bell, if (hasAttention) "Avisos pendientes" else "Sin avisos pendientes", filled = false, onClick = onBell, tag = "campana")
            if (hasAttention) Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp).size(9.dp).clip(CircleShape).background(AllThisColors.Sage).border(1.5.dp, AllThisColors.Background, CircleShape))
        }
        Spacer(Modifier.width(6.dp))
        // Rediseño (orden 6): lápiz, no «+», para no confundirlo con el «+» central que crea según el contexto.
        RoundButton(AllThisIcons.Edit, "Nota rápida", filled = true, onClick = onAdd)
        Spacer(Modifier.width(6.dp))
        // Con foto de perfil, la foto abre Ajustes (como el avatar del Inicio de Android).
        val photo = rememberAvatar(avatarPath)
        if (photo != null) Box(Modifier.size(44.dp).clip(CircleShape).pressable(onClick = onSettings).semantics { contentDescription = "Ajustes"; role = Role.Button }) {
            androidx.compose.foundation.Image(photo, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        } else RoundButton(AllThisIcons.Settings, "Ajustes", filled = false, onClick = onSettings)
    }
}

/** Foto de perfil guardada (null si no hay o no se puede leer). */
@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
@Composable
internal fun rememberAvatar(path: String): androidx.compose.ui.graphics.ImageBitmap? = androidx.compose.runtime.remember(path) {
    if (path.isBlank()) null
    else runCatching { com.allthis.ios.data.FileIo.readBytes(path)?.decodeToImageBitmap() }.getOrNull()
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, filled: Boolean, onClick: () -> Unit, tag: String? = null) {
    // En relieve, también el principal va en relieve, con el icono en el color de acento.
    val sunk = LocalFinish.current == Finish.RELIEF; val piece = if (filled && !sunk) null else finishPiece(22.dp, 4.dp, 1.15f)
    if (piece != null) return Box(Modifier.size(44.dp).then(piece).pressable(onClick = onClick).then(if (tag != null) Modifier.testTag(tag) else Modifier), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (filled) AllThisColors.Sage else AllThisColors.Ink, modifier = Modifier.size(24.dp))
    }
    val bg = if (filled) Modifier.background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage)))
        else Modifier.background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, CircleShape)
    Box(Modifier.size(44.dp).clip(CircleShape).then(bg).pressable(onClick = onClick).then(if (tag != null) Modifier.testTag(tag) else Modifier), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (filled) AllThisColors.OnAccent else AllThisColors.Ink, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun Greeting(name: String, summary: String) {
    val theme = ThemeState.current
    Column(Modifier.padding(start = 2.dp)) {
        Text(
            // «Buenos días, Ana»: el nombre de pila de Ajustes › Tu perfil, como el «Hola, …» de Android.
            HomeLogic.hello(name, Format.hourNow()),
            modifier = Modifier.testTag("saludo"),
            style = if (theme.layout == HomeLayout.SAGE) TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
                else TextStyle(fontSize = 35.sp, lineHeight = 41.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
            color = AllThisColors.Heading, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        Text(theme.tagline ?: Format.longDate(Format.today()), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
            color = if (AllThisColors.isDark) AllThisColors.InkSoft else AllThisColors.Ink.copy(alpha = 0.82f))
        // Resumen del día en una frase (el saludo del Inicio de Android).
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= LARGE_FONT) 6 else 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp).testTag("resumen-dia"))
    }
}

/**
 * Adónde lleva cada aviso de «Necesita tu atención», como `AttentionItem.open` de Android: una cuenta atrás abre su detalle
 * (antes, la lista de cuentas atrás) y una tarea vencida, Tareas.
 */
internal fun attentionScreen(a: HomeLogic.Attention): Screen = a.eventId?.let { Screen.CountdownEdit(it) } ?: Screen.Tasks

/** «Necesita tu atención» (la campana de Android): lo que llega hoy o mañana y lo vencido. */
@Composable
private fun AttentionCard(items: List<HomeLogic.Attention>, go: (Screen) -> Unit, onClose: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("atencion")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Necesita tu atención", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            SubtleButton("Cerrar", onClose)
        }
        if (items.isEmpty()) Text("Todo en orden. No hay nada urgente.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
        items.forEachIndexed { i, a ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).pressable { onClose(); go(attentionScreen(a)) }.padding(vertical = 8.dp).testTag("atencion-fila-$i"),
                verticalAlignment = Alignment.CenterVertically) {
                IconBadge(if (a.isTask) AllThisIcons.Reminders else AllThisIcons.Countdown, if (a.isTask) AllThisColors.PinkContainer else AllThisColors.SageContainer,
                    if (a.isTask) AllThisColors.Pink else AllThisColors.SageDark, size = 38.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(a.title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(a.subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
            }
        }
    }
}

/** Inicio vacío, como la bienvenida de Android: crear la primera cuenta atrás, ver ejemplos (marcados y eliminables) o traer la copia de Android. */
@Composable
private fun WelcomeCard(go: (Screen) -> Unit, onDemo: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("bienvenida")) {
        Text("Bienvenido a AllThis", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Heading)
        Text("Menos en tu mente, más en tu vida. Empieza creando una cuenta atrás o una tarea.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        PrimaryButton("Crear mi primera cuenta atrás", { go(Screen.CountdownEdit(null)) }, Modifier.fillMaxWidth().testTag("bienvenida-crear"), icon = AllThisIcons.Add)
        SubtleButton("Ver la app con datos de ejemplo (eliminables)", onDemo, Modifier.testTag("bienvenida-ejemplos"))
        SubtleButton("¿Vienes de Android? Trae tu copia en Ajustes ›", { go(Screen.Settings) }, Modifier.testTag("bienvenida-android"))
    }
}

/** Aspecto de la cápsula grande del Inicio en cada tema (cristal, borde y colores del texto). */
private class HeroLook(val look: PillLook, val textColor: Color, val softAlpha: Float, val iconTint: Color, val titleColor: Color)

@Composable
private fun heroLook(): HeroLook {
    val theme = ThemeState.current
    // Temas de cristal: el cristal claro u oscuro de siempre; el borde irisado y las facetas van encima ([glassPillOverlay]).
    val glass = LocalGlass.current
    val look = if (LocalFinish.current == Finish.RELIEF) PillLook.GLASS else if (glass != null) (if (theme.isDark) PillLook.DARK_GLASS else PillLook.GLASS) else when (theme.layout) {
        HomeLayout.EMERALD -> PillLook.EMERALD_GOLD
        HomeLayout.AMETHYST -> PillLook.DARK_GLASS
        HomeLayout.NEON -> PillLook.NEON
        else -> PillLook.GLASS
    }
    val darkText = look == PillLook.GLASS || look == PillLook.DARK_GLASS && !theme.isDark
    val textColor = if (look == PillLook.GLASS) AllThisColors.Ink else Color.White
    return HeroLook(
        look, textColor, if (darkText) 0.7f else 0.8f,
        iconTint = if (look == PillLook.GLASS) AllThisColors.SageDark else if (look == PillLook.NEON) AllThisColors.Sage else Color.White,
        titleColor = if (look == PillLook.NEON) AllThisColors.SageDeep else textColor,
    )
}

/**
 * Cápsula grande del Inicio (150 dp, con los colores líquidos del tema); [content] va arriba, sobre el cristal. [lava]: por dentro
 * como una lámpara de lava (cumpleaños, [LavaOrLiquidPill]).
 */
@Composable
private fun HeroPill(progress: Float, h: HeroLook, modifier: Modifier, onClick: () -> Unit, lava: Boolean = false, height: androidx.compose.ui.unit.Dp = heroHeight(), content: @Composable () -> Unit) {
    val theme = ThemeState.current
    LavaOrLiquidPill(
        lava = lava,
        progress = progress, liquidTop = theme.liquidTop, liquidBottom = theme.liquidBottom, look = h.look,
        rim = if (h.look == PillLook.NEON) AllThisColors.Sage else Color.White,
        glow = if (h.look == PillLook.GLASS) Color.White else theme.liquidGlow,
        modifier = modifier.fillMaxWidth().height(height)
            .then(LocalGlass.current?.let { Modifier.glassPillOverlay(it, progress) } ?: Modifier).pressable(onClick = onClick),
        contentAlignment = Alignment.TopCenter,
        sparklesInLiquid = LocalGlass.current != null,
    ) { content() }
}

/** Cápsula de líquido de Android: se llena con lo que llevas hecho hoy (cuando no hay nada destacado como «Lo más importante»). */
@Composable
private fun TodayPill(left: Int, done: Int, onClick: () -> Unit) {
    val total = left + done
    val progress = if (total == 0) 1f else done.toFloat() / total
    val detail = if (done > 0) "$done hecha${if (done == 1) "" else "s"} hoy" else "Toca para ver tus tareas"
    PillContent(AllThisIcons.Today, "", if (left == 0) "Todo al día" else "Para hoy", detail, left.toString(), "", progress, false, onClick, "inicio-hoy-capsula",
        compact = if (left == 0) detail else "$left por hacer · $detail")
}

/** Una sola cosa ese día: la cápsula entera, con lo que falta, la fecha y el progreso del último año. */
@Composable
private fun NextPill(e: NextEvent, now: Long, onClick: () -> Unit) {
    val progress = NextDay.progress(e, now)
    val (big, caption) = NextDay.big(e, now)
    PillContent(iconOf(e), "Lo próximo · ${NextDay.percent(progress)}", e.title, NextDay.detail(e, now), big, caption, progress.toFloat(), e.birthday, onClick)
}

/**
 * Cápsula grande con lo más importante (10-dic): la cuenta atrás o la tarea destacada más próxima, con su icono, lo que falta, la
 * fecha y el número grande de días. El líquido sube conforme se acerca. Tocarla abre su editor.
 */
@Composable
private fun ImportantPill(i: HomeLogic.Important, lava: Boolean = false, onClick: () -> Unit) {
    val (big, caption) = HomeLogic.importantDays(i)
    PillContent(if (i.isTask) AllThisIcons.Reminders else EventIcons.byKey(i.icon), "Lo más importante", i.title, "${i.remaining} · ${i.whenText}", big, caption, i.progress, lava, onClick)
}

@Composable
private fun largeFont() = androidx.compose.ui.platform.LocalDensity.current.fontScale >= LARGE_FONT

/** Alto de siempre de la cápsula grande (más con letra grande). */
@Composable
private fun heroHeight() = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= LARGE_FONT) 190.dp else 150.dp

/**
 * Parte de la cápsula, desde arriba, que queda seca con ese progreso, contando lo más alto de la ola ([com.allthis.core.designsystem.capsule.LiquidPill]
 * y [LavaPill]). Los textos se quedan en ella, y a [HERO_GAP], para que el líquido ni los cruce ni los roce.
 */
internal fun heroDry(progress: Float): Float = 1f - (0.17f + 0.26f * progress.coerceIn(0f, 1f)) - 0.045f
internal val HERO_GAP = 3.dp

/**
 * Los textos se miden antes: si el nombre no cabe en dos líneas al lado del número (o con letra grande, en una), el número se va y lo
 * que falta pasa a la línea pequeña ([compact], si no vale la de siempre); así el nombre usa todo el ancho a su tamaño. El alto crece lo justo para que el líquido no cruce el texto.
 */
@Composable
private fun PillContent(icon: ImageVector, label: String, title: String, detail: String, big: String, caption: String, progress: Float, lava: Boolean, onClick: () -> Unit, tag: String = "inicio-importante", compact: String? = null) {
    val h = heroLook()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val large = density.fontScale >= LARGE_FONT
    // Con la letra grande el número crece menos: lo que hay que leer es el título.
    val number = if (large) LARGE_FONT / density.fontScale * 0.85f else 1f
    val labelStyle = TextStyle(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp)
    val titleStyle = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    val detailStyle = TextStyle(fontSize = 14.sp, lineHeight = 18.sp)
    val bigStyle = TextStyle(fontSize = (if (big.length > 3) 34.sp else 44.sp) * number, lineHeight = 40.sp * number, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp)
    val captionStyle = TextStyle(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold)
    // «Hoy» en grande y otra vez en el detalle: se deja una sola vez, con la hora si la hay.
    val parts = detail.split(" · ")
    val rest = if (caption.isEmpty()) parts.filterNot { it.equals(big, ignoreCase = true) }.joinToString(" · ") else detail
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fullPx = with(density) { (maxWidth - (28.dp * 2 + 36.dp + 14.dp)).roundToPx() }.coerceAtLeast(1)
        fun wide(t: String, st: TextStyle) = measurer.measure(t, st, softWrap = false, maxLines = 1).size.width
        fun tall(t: String, st: TextStyle, width: Int, max: Int) = if (t.isEmpty()) 0 else measurer.measure(t, st, overflow = TextOverflow.Ellipsis, maxLines = max, constraints = androidx.compose.ui.unit.Constraints(maxWidth = width)).size.height
        val besidePx = fullPx - with(density) { 10.dp.roundToPx() } - maxOf(wide(big, bigStyle), if (caption.isEmpty()) 0 else wide(caption, captionStyle))
        val roomy = besidePx > 0 && title.split(' ').all { wide(it, titleStyle) <= besidePx } &&
            measurer.measure(title, titleStyle, constraints = androidx.compose.ui.unit.Constraints(maxWidth = besidePx)).lineCount <= (if (large) 1 else 2)
        val small = if (roomy) label else compact ?: (label.substringBefore(" · ") + " · " + detail)
        // Con letra grande y sin sitio para el número, el icono va arriba y lo escrito debajo, centrado: más ancho, y lejos de la curva de la cápsula.
        val stacked = large && !roomy
        val textPx = if (roomy) besidePx else if (stacked) with(density) { (maxWidth - 48.dp).roundToPx() }.coerceAtLeast(1) else fullPx
        val rows = if (large) 6 else 2
        val under = tall(title, titleStyle, textPx, if (roomy) 2 else if (large) 6 else 3) + (if (roomy) tall(rest, detailStyle, textPx, rows) else 0)
        // Lo más alto de las tres columnas: los textos, el número con «días» o el icono.
        // Una línea sola mide lo que pida la letra, bastante más que la cifra: el número lleva su hueco fijo.
        val figure = with(density) { bigStyle.lineHeight.toDp() }
        val count = if (roomy) with(density) { figure.roundToPx() } + tall(caption, captionStyle, fullPx, 1) else 0
        val highest = if (label.isEmpty()) HERO_TOP + 6.dp else HERO_TOP
        val texts = with(density) { maxOf(tall(small, labelStyle, if (stacked) (textPx - 20.dp.roundToPx()).coerceAtLeast(1) else textPx, rows) + under, count).toDp() }
        val needDp = if (stacked) texts + 44.dp else maxOf(texts, 36.dp)
        // Antes de crecer, cede hasta 6 dp del margen de arriba: con un nombre corto la cápsula mide lo de siempre.
        val top = (heroHeight() * heroDry(progress) - HERO_GAP - needDp).coerceIn(HERO_TOP - 6.dp, highest)
        val height = ((needDp + top + HERO_GAP) / heroDry(progress)).coerceAtLeast(heroHeight())
        HeroPill(progress, h, Modifier.testTag(tag).semantics(mergeDescendants = true) { role = Role.Button }, onClick, lava, height) {
            val words = @Composable { modifier: Modifier ->
                val align = if (stacked) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start
                val line = if (stacked) Modifier.fillMaxWidth() else Modifier
                Column(modifier, horizontalAlignment = if (stacked) Alignment.CenterHorizontally else Alignment.Start) {
                    if (small.isNotEmpty()) Text(small, style = labelStyle, textAlign = align, color = h.textColor.copy(alpha = h.softAlpha), maxLines = rows, overflow = TextOverflow.Ellipsis,
                        // Sin el número, VoiceOver sigue diciendo el porcentaje.
                        modifier = line.padding(horizontal = if (stacked) 10.dp else 0.dp).testTag("importante-etiqueta").then(if (roomy || compact != null) Modifier else Modifier.semantics { contentDescription = "$label · $detail" }))
                    Text(title, style = titleStyle, textAlign = align, color = h.titleColor, maxLines = if (roomy) 2 else if (large) 6 else 3, overflow = TextOverflow.Ellipsis, modifier = line.testTag("importante-titulo"))
                    if (roomy && rest.isNotEmpty()) Text(rest, style = detailStyle, color = h.textColor.copy(alpha = h.softAlpha), maxLines = rows, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("importante-detalle"))
                }
            }
            if (stacked) Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = top), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, tint = h.iconTint, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                words(Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = top), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = h.iconTint, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(14.dp))
                words(Modifier.weight(1f))
                if (roomy) {
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(big, style = bigStyle, color = h.textColor, maxLines = 1, softWrap = false, modifier = Modifier.height(figure).wrapContentHeight(unbounded = true).testTag("importante-dias"))
                        if (caption.isNotEmpty()) Text(caption, style = captionStyle, color = h.textColor.copy(alpha = h.softAlpha), maxLines = 1, softWrap = false, modifier = Modifier.testTag("importante-unidad"))
                    }
                }
            }
        }
    }
}

private val HERO_TOP = 20.dp

/** Cuenta atrás del Inicio (como la fila de «Próximos eventos» de Android): icono y color propios, lo que falta y su cápsula. */
@Composable
private fun EventCard(e: com.allthis.ios.data.CountdownEvent, now: kotlinx.datetime.LocalDateTime, onClick: () -> Unit) {
    val pal = EventPalettes.byKey(e.color)
    val progress = Countdowns.progress(e, now)
    AllThisCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(EventIcons.byKey(e.icon), pal.container, pal.accent, size = 42.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WordText(e.title, color = AllThisColors.Ink, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (e.pinned) Icon(AllThisIcons.Pin, "Destacada", tint = AllThisColors.InkMuted, modifier = Modifier.padding(start = 6.dp).size(14.dp))
                }
                Text("${Countdowns.remainingText(e, now)} · ${Countdowns.whenText(e, now)}", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // 10-dic: cápsula el doble de gorda (28 dp, antes 14) con la misma longitud (mismo peso y el mismo % al lado, centrado a su altura).
        // [HomeCapsule]: relleno proporcional al % y pista acorde al tema (también en Amatista y Neón).
        Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(28.dp), verticalAlignment = Alignment.CenterVertically) {
            // 0.14: los cumpleaños, con la lámpara de lava por dentro (mismo progreso, paleta y grosor).
            if (Birthdays.isBirthday(e)) HorizontalLavaCapsule(progress, pal, Modifier.weight(1f).height(28.dp))
            else HomeCapsule(progress, pal, Modifier.weight(1f).height(28.dp))
            Text("${Countdowns.percent(progress)} %", style = MaterialTheme.typography.labelMedium, color = AllThisColors.Ink, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Fila de «Próximos eventos» de Android (`UpcomingRow`): franja de color, icono, nombre, día, lo que falta y cápsula con %. */
@Composable
private fun UpcomingRow(e: com.allthis.ios.data.CountdownEvent, now: kotlinx.datetime.LocalDateTime, onClick: () -> Unit) {
    val pal = EventPalettes.byKey(e.color)
    val progress = Countdowns.progress(e, now)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = onClick).padding(vertical = 8.dp).testTag("proximo-${e.id}"),
        verticalAlignment = Alignment.CenterVertically) {
        // La franja de color acompaña a la fila, que ahora es más alta por la cápsula doble (10-dic).
        Box(Modifier.width(4.dp).height(50.dp).clip(RoundedCornerShape(2.dp)).background(pal.accent))
        Spacer(Modifier.width(8.dp))
        IconBadge(EventIcons.byKey(e.icon), pal.container, pal.accent, size = 38.dp)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            WordText(e.title, color = AllThisColors.Ink, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(Countdowns.whenText(e, now), color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.width(96.dp).padding(start = 8.dp)) {
            Text(Countdowns.remainingText(e, now), color = AllThisColors.Ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // 10-dic: cápsula el doble de gorda (24 dp, antes 12) con el mismo ancho; el % centrado a su altura. Con [HomeCapsule] el
            // relleno no tiene mínimo: en esta columna estrecha un 5 % se ve como un 5 %, no como un tercio.
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                if (Birthdays.isBirthday(e)) HorizontalLavaCapsule(progress, pal, Modifier.weight(1f).height(24.dp))
                else HomeCapsule(progress, pal, Modifier.weight(1f).height(24.dp))
                Text("${Countdowns.percent(progress)} %", style = MaterialTheme.typography.labelSmall, color = AllThisColors.Ink, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

/** «Tus finanzas» del Inicio de Android (FinanceGlanceCard). */
@Composable
private fun FinanceGlanceCard(g: HomeLogic.FinanceGlance, onOpen: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("inicio-finanzas"), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Finances, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 40.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Gastado este mes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                Text(Format.money(g.spentCents), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            }
            if (g.toReview > 0) com.allthis.core.designsystem.component.Pill("${g.toReview} por revisar", container = AllThisColors.PeachContainer, content = AllThisColors.Peach)
        }
        g.sentence?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
        // Previsión del mes (estimación por el ritmo de los últimos 90 días y los pagos que se repiten).
        if (g.forecast.isNotEmpty()) Text("Previsión: " + g.forecast.joinToString(" "), Modifier.padding(top = 8.dp).testTag("inicio-prevision"),
            style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        g.budget?.let { b ->
            Text("Presupuesto · ${g.budgetName} · ${b.percent} %", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            // Verde hasta el 75 %, amarillo hasta el 100 % y melocotón al pasarse (pasteles, como Android).
            val f = b.fraction
            HorizontalCapsule(f.coerceAtMost(1f), when { f < 0.75f -> EventPalettes.Sage; f <= 1f -> EventPalettes.Yellow; else -> EventPalettes.Peach }, Modifier.fillMaxWidth().height(22.dp))
        }
    }
}

@Composable
private fun Stat(value: String, label: String, icon: ImageVector, container: Color, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    // Con un tema de cristal, cada ficha lleva el cristal teñido de su color (como en las referencias).
    val glass = LocalGlass.current
    val decor = glass?.let { cardDecorOf(it, tint, 22.dp) } ?: com.allthis.core.designsystem.component.LocalCardDecor.current
    androidx.compose.runtime.CompositionLocalProvider(com.allthis.core.designsystem.component.LocalCardDecor provides decor) {
    AllThisCard(modifier, onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)) {
        val badge = @Composable { Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(container), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        } }
        // La cantidad se achica lo justo para verse entera, con su «€».
        val words = @Composable { m: Modifier ->
            androidx.compose.foundation.text.BasicText(value, m.heightIn(min = with(androidx.compose.ui.platform.LocalDensity.current) { 29.sp.toDp() }).testTag("ficha-valor"), TextStyle(fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp, color = AllThisColors.Ink), maxLines = 1, softWrap = false,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(11.sp, 21.sp, 0.5.sp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1)
        }
        if (largeFont()) Row(verticalAlignment = Alignment.CenterVertically) { badge(); Column(Modifier.weight(1f).padding(start = 12.dp)) { words(Modifier) } }
        else { badge(); words(Modifier.padding(top = 10.dp)) }
    }
    }
}

@Composable
internal fun HomeSectionTitle(text: String, action: String?, actionDescription: String? = null, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Para VoiceOver el título es un encabezado (se salta de uno a otro con el rotor).
        WordText(text, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp), color = AllThisColors.Heading,
            modifier = Modifier.weight(1f).semantics { heading() })
        // «Ver todos» a secas no dice qué abre: VoiceOver lee [actionDescription] («Ver todas las cuentas atrás») y que es un botón.
        if (action != null) Text(action, style = MaterialTheme.typography.labelLarge, color = AllThisColors.Sage,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable(onClick = onAction).padding(6.dp)
                .semantics { role = Role.Button; if (actionDescription != null) contentDescription = actionDescription })
    }
}

@Composable
private fun TaskLine(t: TaskItem, overdue: Boolean, todayIso: String, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            // El círculo mide 24; lo que se toca, 44 de alto (con las tareas seguidas costaba acertar).
            Modifier.width(36.dp).height(44.dp).pressable(role = Role.Checkbox, onClick = onToggle)
                .semantics { contentDescription = if (t.done) "Marcar como pendiente: ${t.title}" else "Marcar como hecha: ${t.title}" },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(if (t.done) AllThisColors.Sage else Color.Transparent)
                .border(2.dp, if (overdue) AllThisColors.Danger else AllThisColors.Sage, CircleShape), contentAlignment = Alignment.Center) {
                if (t.done) Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(16.dp))
            }
        }
        Text(t.title, style = MaterialTheme.typography.bodyLarge, color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            textDecoration = if (t.done) TextDecoration.LineThrough else null)
        HomeLogic.agendaTime(t, overdue, todayIso)?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = if (overdue) AllThisColors.Danger else AllThisColors.InkSoft)
        }
    }
}

/** Recordatorio de «Hoy» con campana (sin casilla), como en Android; al tocarlo abre Tareas. */
@Composable
private fun ReminderLine(t: TaskItem, todayIso: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = onClick).heightIn(min = 44.dp).padding(vertical = 6.dp).testTag("recordatorio-${t.id}"),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(AllThisIcons.Bell, "Recordatorio", tint = AllThisColors.Bell, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(13.dp))
        Text(t.title, style = MaterialTheme.typography.bodyLarge, color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            textDecoration = if (t.done) TextDecoration.LineThrough else null)
        HomeLogic.agendaTime(t, false, todayIso)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft) }
    }
}

@Composable
private fun SpaceTile(id: String, name: String, ready: Boolean, pinned: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val st = nodeStyle(id)
    Column(
        modifier.heightIn(min = 104.dp).then(finishPiece(22.dp, 5.dp, 0.55f, st.container.copy(alpha = 0.85f)) ?: Modifier.clip(RoundedCornerShape(22.dp)).background(st.container)).pressable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(st.icon, null, tint = st.accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.weight(1f))
            if (pinned) Icon(AllThisIcons.Pin, "Fijado", tint = st.accent, modifier = Modifier.size(14.dp))
            else if (ready) Box(Modifier.size(8.dp).clip(CircleShape).background(AllThisColors.Sage))
        }
        WordText(name, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp), color = if (AllThisColors.isDark) Color.White else AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
