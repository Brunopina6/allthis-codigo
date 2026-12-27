package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Capture
import com.allthis.ios.data.CaptureType
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.DaySummary
import com.allthis.ios.data.Format
import com.allthis.ios.data.LlmPhase
import com.allthis.ios.data.LlmPrompts
import com.allthis.ios.data.LlmStatus
import com.allthis.ios.data.LocalAiModel
import com.allthis.ios.data.Organized
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.LongText
import com.allthis.ios.data.saveOrganized
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.allthis.feature.dashboard.nodeStyle

/** Lo que devolvió la IA local en una acción («Preguntar» o «Mi día»): solo se muestra. */
/** [seen]: las secciones que estaban cerradas al pedirla. Lleva datos de las demás. */
private class AiAnswer(val action: String, val seen: Set<String>) {
    var text by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var done by mutableStateOf(false)
}

/**
 * Asistente del iPhone. Sin modelo (o sin motor) organiza un texto en tareas, notas y enlaces con reglas, busca en tus datos
 * y resume el día. Con el modelo de «IA en el iPhone» descargado, Organizar, Preguntar y Mi día pueden usarlo; todo se
 * procesa en el teléfono y lo que propone solo se guarda tras revisarlo y confirmarlo (el Asistente nunca actúa solo).
 * Al salir de la pantalla se libera el modelo de la memoria.
 */
@Composable
fun AssistantScreen(data: AppData, store: Store, onBack: () -> Unit, go: (com.allthis.ios.Screen) -> Unit = {}) {
    // Al volver de abrir uno de los datos de «Preguntar», la pregunta sigue ahí.
    val resume = remember { AssistantMemory.resume.also { AssistantMemory.resume = null } }
    var tab by rememberField(if (resume != null) "Preguntar" else "Organizar")
    var text by rememberField("")
    val items by rememberField(mutableStateListOf<Organized>())
    val keep by rememberField(mutableStateListOf<Boolean>())
    var question by rememberField(resume.orEmpty())
    var msg by rememberField<String?>(null)
    var partial by remember { mutableStateOf("") }
    var answer by rememberField<AiAnswer?>(null)
    var organizing by rememberField(false)
    val hidden = hiddenNow(data)
    val cards = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val st by LocalAiModel.status.collectAsState()

    DisposableEffect(Unit) {
        LocalAiModel.refresh()
        onDispose { LocalAiModel.release() }
    }

    fun stopAi() { LocalAiModel.cancel(); organizing = false; partial = ""; answer?.let { if (!it.done) { it.done = true; it.error = "Detenido." } } }

    fun organizeWithAi() {
        items.clear(); keep.clear(); msg = null; partial = ""
        val original = text
        if (original.isBlank()) { msg = "Escribe algo primero."; return }
        organizing = true
        LocalAiModel.run(LlmPrompts.organizeSystem, LlmPrompts.organizePrompt(original), LlmPrompts.ORGANIZE_TOKENS, { partial = it }) { out, err ->
            organizing = false; partial = ""
            val now = Time.local(Store.now())
            val result = if (out != null) LlmPrompts.parseOrganize(out, original, now) else Capture.organize(original, now)
            result.forEach { items += it; keep += true }
            msg = when {
                err != null -> "La IA no pudo responder ($err). Lo he organizado con las reglas de siempre."
                result.none { it.fromAi } -> "La respuesta de la IA no servía: lo he organizado con las reglas de siempre."
                else -> "Propuesta de la IA del iPhone: revisa antes de guardar (las fechas las calcula la app)."
            }
        }
    }

    fun askAi(hits: List<DataSearch.Hit>) {
        msg = null
        val a = AiAnswer("preguntar", hidden)
        answer = a
        // Sin resultados en tus datos no se llama al modelo (no hay nada en lo que basar la respuesta).
        val prompt = LlmPrompts.askOrNull(question, hits) ?: run { a.text = LlmPrompts.NOTHING; a.done = true; return }
        LocalAiModel.run(LlmPrompts.askSystem, prompt, LlmPrompts.ASK_TOKENS, { a.text = it }) { out, err ->
            a.done = true
            if (out != null) a.text = out.ifBlank { LlmPrompts.NOT_FOUND } else a.error = err
        }
    }

    fun summarizeDay(s: DaySummary) {
        msg = null
        val a = AiAnswer("dia", hidden)
        answer = a
        // Como Android (`summarize(emptyList())` = null): sin nada del día no se llama al modelo.
        if (!LlmPrompts.hasDayData(s)) { a.text = LlmPrompts.NOTHING_TODAY; a.done = true; return }
        LocalAiModel.run(LlmPrompts.daySystem, LlmPrompts.dayPrompt(LlmPrompts.dayLines(s)), LlmPrompts.DAY_TOKENS, { a.text = it }) { out, err ->
            a.done = true
            if (out != null) a.text = out else a.error = err
        }
    }

    val running = st.phase == LlmPhase.GENERATING || st.phase == LlmPhase.LOADING
    // Al taparse la pantalla, o si iOS pide memoria, el modelo se libera sin contestar: se dice que se ha cortado y no se enseña a medias como si estuviera entero.
    LaunchedEffect(running) {
        if (running) return@LaunchedEffect
        if (organizing) { organizing = false; partial = ""; msg = "La IA se detuvo antes de terminar. Tu texto sigue aquí: vuelve a pulsar." }
        answer?.let { if (!it.done) { it.done = true; it.error = "La IA se detuvo antes de terminar. Vuelve a pulsar." } }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Asistente", onBack, icon = nodeStyle("ai.assistant").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(listOf("Organizar", "Preguntar", "Mi día", "Mi servidor"), tab, { it }, { tab = it; msg = null; answer = null; partial = "" }) }
            if (tab != "Mi servidor") item { LocalAiCard(st, data.aiWifiOnly, { on -> store.update { it.copy(aiWifiOnly = on) } }, data, store) }
            when (tab) {
                "Organizar" -> {
                    item {
                        AllThisTextField(text, { text = it; items.clear(); keep.clear(); msg = null }, "Escribe o pega lo que tienes en la cabeza",
                            Modifier.fillMaxWidth().testTag("texto-organizar"), singleLine = false, minLines = 4,
                            supporting = "Una cosa por línea. Entiende «mañana», «el lunes», «12/05», «a las 18»…")
                    }
                    if (st.ready) item {
                        PrimaryButton(if (running) "La IA está trabajando…" else "Organizar con la IA del iPhone", { organizeWithAi() },
                            Modifier.fillMaxWidth().testTag("organizar-ia"), enabled = !st.busy, icon = AllThisIcons.AI)
                    }
                    item {
                        val rules = {
                            items.clear(); keep.clear()
                            val now = Time.local(Store.now())
                            Capture.organize(text, now).forEach { items += it; keep += true }
                            msg = if (items.isEmpty()) "Escribe algo primero." else null
                        }
                        if (st.ready) SubtleButton("Organizar solo con reglas", rules, Modifier.testTag("organizar"))
                        else PrimaryButton("Organizar", rules, Modifier.fillMaxWidth().testTag("organizar"))
                    }
                    if (running) item { AiLiveCard(partial) { stopAi() } }
                    itemsIndexed(items) { i, it ->
                        AllThisCard(Modifier.fillMaxWidth().testTag("organizado-$i")) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Con nombre para VoiceOver (antes solo decía «casilla», sin saber de qué asunto).
                                Checkbox(keep.getOrElse(i) { true }, { v -> if (i < keep.size) keep[i] = v },
                                    Modifier.testTag("marcar-$i").semantics { contentDescription = "Guardar «${LongText.bar(it.title, 60)}»" })
                                Column(Modifier.weight(1f)) {
                                    Text(it.title, color = AllThisColors.Ink)
                                    Text(listOfNotNull(it.type.label, it.due?.let { d -> Format.date(d.toString()) }, it.time?.let { t -> "${t.hour}:${t.minute.toString().padStart(2, '0')}" }, it.url, if (it.fromAi) "IA" else null).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                                }
                                // Como Android: cambiar entre tarea y nota antes de guardar.
                                if (it.type != CaptureType.LINK) {
                                    val other = if (it.type == CaptureType.TASK) CaptureType.NOTE else CaptureType.TASK
                                    SubtleButton(if (other == CaptureType.NOTE) "A nota" else "A tarea", { items[i] = it.copy(type = other) }, Modifier.testTag("cambiar-tipo-$i"))
                                }
                            }
                        }
                    }
                    if (items.isNotEmpty()) item {
                        // Como Android: «Guardar N asuntos», apagado si no hay nada marcado; los enlaces van a Documentos › Enlaces.
                        val n = items.indices.count { keep.getOrElse(it) { true } }
                        PrimaryButton(if (n == 1) "Guardar 1 asunto" else "Guardar $n asuntos", {
                            val saved = store.saveOrganized(items.filterIndexed { i, _ -> keep.getOrElse(i) { true } })
                            items.clear(); keep.clear(); text = ""
                            msg = saved.message()
                        }, Modifier.fillMaxWidth().testTag("guardar-organizado"), enabled = n > 0)
                    }
                }
                "Preguntar" -> {
                    item {
                        AllThisTextField(question, { question = it; answer = null }, "¿Qué buscas? (p. ej. «seguro del coche», «Ana»)", Modifier.fillMaxWidth().testTag("pregunta"), leading = AllThisIcons.Search)
                    }
                    val hits = LlmPrompts.askSources(data, question) // 9-dic: pregunta entera y palabras clave, como Android
                    if (st.ready && question.isNotBlank()) item {
                        PrimaryButton(if (running) "La IA está trabajando…" else "Responder con la IA del iPhone", { askAi(hits) },
                            Modifier.fillMaxWidth().testTag("preguntar-ia"), enabled = !st.busy, icon = AllThisIcons.AI)
                    }
                    answer?.takeIf { it.action == "preguntar" }?.let { a -> item { AiAnswerCard(a, hidden, running, "Con ${minOf(hits.size, LlmPrompts.MAX_FACTS)} resultados de tus datos (abajo).") { stopAi() } } }
                    if (question.isNotBlank() && hits.isEmpty()) item { Text("No he encontrado nada relacionado en tus datos.", color = AllThisColors.InkSoft) }
                    items(hits) { h ->
                        // 9-dic: cada dato en que se basa la respuesta se puede abrir (como un resultado del buscador).
                        val target = searchTarget(h)
                        AllThisCard(Modifier.fillMaxWidth().testTag("fuente-asistente"), onClick = target?.let { t -> { AssistantMemory.resume = question; go(t) } }) {
                            Text(h.title, color = AllThisColors.Ink)
                            Text(listOf(h.section, h.detail).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                }
                "Mi día" -> {
                    val s = DaySummary.of(data)
                    if (st.ready) item {
                        PrimaryButton(if (running) "La IA está trabajando…" else "Resumir con la IA del iPhone", { summarizeDay(s) },
                            Modifier.fillMaxWidth().testTag("resumir-ia"), enabled = !st.busy, icon = AllThisIcons.AI)
                    }
                    answer?.takeIf { it.action == "dia" }?.let { a -> item { AiAnswerCard(a, hidden, running, "Resumen de la lista de abajo, hecha por la app.") { stopAi() } } }
                    dayCards(s)
                }
                else -> card(cards, "servidor") { AiServerPanel(data, store) }
            }
            msg?.let { m -> item { Text(m, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-asistente")) } }
            item {
                Text(
                    if (st.ready) "IA local: el modelo trabaja en el iPhone y no envía tus datos a ningún sitio. Solo propone: nada se guarda sin que lo revises y lo confirmes. Puede equivocarse; las fechas las calcula la app."
                    else "Sin modelo de IA descargado: el Asistente organiza con reglas, busca en lo que tienes guardado y siempre te deja revisar antes de guardar. AllThis no envía tus datos fuera (salvo a tu propio servidor, si lo configuras en «Mi servidor» y lo envías tú).",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
            }
        }
    }
}

private fun LazyListScope.dayCards(s: DaySummary) {
    listOf(Triple("Hoy", s.today, s.todayLines), Triple("Mañana", s.tomorrow, s.tomorrowLines)).forEach { (name, day, lines) ->
        item {
            AllThisCard(Modifier.fillMaxWidth().testTag("dia-$name")) {
                Text("$name · ${Format.longDate(day)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                if (lines.isEmpty()) Text("Nada pendiente.", color = AllThisColors.InkSoft) else lines.forEach { Text("• $it", color = AllThisColors.Ink) }
            }
        }
    }
    item {
        AllThisCard(Modifier.fillMaxWidth().testTag("gastos-mes")) {
            Text("Este mes", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
            Text("Gastos: ${Format.money(s.monthSpent)} (${s.monthCount} movimientos)", color = AllThisColors.Ink, modifier = Modifier.testTag("gastos-total"))
            Text("Ingresos: ${Format.money(s.monthIncome)}", color = AllThisColors.InkSoft)
        }
    }
    item { SubtleButton("Compartir resumen", { com.allthis.ios.data.BackupFiles.shareText(s.text()) }, Modifier.testTag("compartir-resumen"), icon = AllThisIcons.Share) }
}

/** Texto que va escribiendo la IA mientras organiza, con «Detener». */
@Composable
private fun AiLiveCard(partial: String, onStop: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("ia-escribiendo")) {
        Text(if (partial.isEmpty()) "Preparando la IA del iPhone…" else "La IA del iPhone está escribiendo…", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
        if (partial.isNotEmpty()) Text(partial, color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
        SubtleButton("Detener", onStop, Modifier.testTag("detener-ia"), icon = AllThisIcons.Close)
    }
}

@Composable
private fun AiAnswerCard(a: AiAnswer, hidden: Set<String>, running: Boolean, source: String, onStop: () -> Unit) {
    if (!a.seen.containsAll(hidden)) { ClosedSince(); return }
    AllThisCard(Modifier.fillMaxWidth().testTag("respuesta-ia")) {
        Text("IA del iPhone (solo se muestra; no hace nada por su cuenta)", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
        when {
            a.error != null -> Text(a.error!!, color = AllThisColors.Danger, modifier = Modifier.testTag("error-ia"))
            !a.done && !running -> Text(a.text.ifEmpty { "Se interrumpió antes de terminar." }, color = AllThisColors.InkSoft, modifier = Modifier.testTag("texto-ia"))
            a.text.isEmpty() && !a.done -> Text("Pensando…", color = AllThisColors.InkSoft)
            else -> SelectionContainer { Text(a.text, color = AllThisColors.Ink, modifier = Modifier.testTag("texto-ia")) }
        }
        if (a.done && a.error == null) {
            Text(source, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            SubtleButton("Copiar", { Clipboard.copy(a.text) }, icon = AllThisIcons.Copy)
        }
        if (!a.done && running) SubtleButton("Detener", onStop, Modifier.testTag("detener-ia"), icon = AllThisIcons.Close)
    }
}

/** La pregunta de «Preguntar» mientras se mira uno de sus datos: se recupera al volver y se olvida en ese momento. */
internal object AssistantMemory {
    var resume: String? = null
    /** Se olvida la pregunta (al abrir el Asistente hacia delante o con una pila de pantallas nueva). */
    fun forget() { resume = null }
}

/** Una respuesta hecha con datos de una sección que ahora está cerrada. */
@Composable
internal fun ClosedSince() = Text("Hay una respuesta hecha con secciones que ahora están cerradas. Ábrelas para volver a verla.", color = AllThisColors.InkSoft, modifier = Modifier.testTag("respuesta-cerrada"))
