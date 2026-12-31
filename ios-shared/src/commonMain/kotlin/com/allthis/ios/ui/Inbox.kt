package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.IosAvailability
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CaptureType
import com.allthis.ios.data.Categories
import com.allthis.ios.data.Classify
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InboxTarget
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.Time
import com.allthis.ios.data.Location
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.addQuickExpense
import com.allthis.ios.data.addRefund
import com.allthis.ios.data.parkAt
import com.allthis.ios.data.undoPark
import kotlinx.coroutines.flow.MutableStateFlow
import com.allthis.ios.data.captureInbox
import com.allthis.ios.data.inboxSuggestion
import com.allthis.ios.data.inboxTo
import com.allthis.ios.data.InboxExtra
import com.allthis.ios.data.captureInboxParts
import com.allthis.ios.data.inboxToDocLink
import com.allthis.ios.data.setDocInbox
import com.allthis.ios.data.setInboxArchived
import com.allthis.ios.data.Transcripts
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment

/** Dictado para la bandeja: graba con la grabadora de AllThis y transcribe en el iPhone. El audio queda en la Grabadora. */
@Composable
internal fun DictateButton(store: Store, tag: String, onText: (String) -> Unit, onProblem: (String) -> Unit, title: String = "Bandeja") {
    var path by remember { mutableStateOf<String?>(null) }
    var busy by rememberField(false)
    val shown = remember { booleanArrayOf(true) }
    fun stop(cut: Boolean = false) {
        val p = path ?: return
        path = null
        val secs = Device.stopRecording()
        if (secs == null) { Device.delete(p); onProblem("La grabación salió vacía."); return }
        busy = true
        if (cut) onProblem(RECORDING_CUT)
        // El audio se guarda antes de transcribirlo: si iOS corta la transcripción, sigue en la Grabadora.
        val id = store.addFile(StoredFile("", FileKind.VOICE, "$title ${Format.date(Format.today().toString())} ${Time.hhmm(Store.now())}", p, Store.now(), seconds = secs))
        Transcripts.ask(p) { text, err ->
            busy = false
            if (!text.isNullOrBlank()) { store.setFileText(id, text); onText(text.trim()) } else onProblem((err ?: "No se entendió nada.") + " La grabación está en la Grabadora.")
        }
    }
    // Salir o bloquearse a mitad de un dictado lo para y lo guarda, como en la Grabadora: si no, seguiría grabando sin botón para pararlo.
    DisposableEffect(Unit) { onDispose { shown[0] = false; stop() } }
    LaunchedEffect(path) { while (path != null) { delay(500); if (path != null && !Device.isRecording()) stop(cut = true) } }
    SubtleButton(
        when { busy -> "Transcribiendo…"; path != null -> "Parar dictado"; else -> "Dictar" },
        {
            if (busy) return@SubtleButton
            if (path == null) {
                Device.requestMic { ok ->
                    if (!shown[0]) return@requestMic
                    if (!ok) { onProblem("Sin permiso de micrófono. Actívalo en Ajustes del iPhone."); return@requestMic }
                    val np = store.newFileName("Grabaciones", "m4a")
                    if (Device.startRecording(np)) path = np else onProblem("No se pudo empezar a grabar.")
                }
            } else stop()
        },
        Modifier.testTag(tag), color = if (path != null) AllThisColors.Danger else AllThisColors.SageDark, icon = AllThisIcons.Mic,
    )
}

/** Cabecera de la bandeja: apuntar escribiendo o dictando, y cómo mandar cosas desde Atajos. */
@Composable
fun InboxCaptureCard(store: Store, go: (Screen) -> Unit) {
    var text by rememberField("")
    var msg by rememberField<String?>(null)
    // «Separar en asuntos» de Android (activado por defecto): cada línea, viñeta o «;» es un apunte distinto.
    var split by rememberField(true)
    var dictated by rememberField(false)
    val count = com.allthis.ios.data.InboxExtra.parts(text, split).size
    AllThisCard(Modifier.fillMaxWidth().testTag("bandeja-captura")) {
        AllThisTextField(text, { text = it.take(IncomingLinks.MAX_TEXT) }, "¿Qué tienes en la cabeza?", Modifier.fillMaxWidth().testTag("bandeja-texto"), singleLine = false, minLines = 2)
        com.allthis.core.designsystem.component.SwitchRow("Separar en asuntos", split, { split = it }, Modifier.testTag("bandeja-separar"),
            subtitle = "Cada línea o viñeta será un elemento distinto")
        Text(when (count) { 0 -> "Nada que guardar todavía"; 1 -> "Se guardará 1 asunto"; else -> "Se guardarán $count asuntos" },
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("bandeja-cuantos"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton("Apuntar", {
                if (text.isNotBlank()) {
                    val n = store.captureInboxParts(text, split, dictated).size
                    text = ""; dictated = false
                    msg = if (n == 1) "Apuntado en la bandeja." else "$n asuntos apuntados en la bandeja."
                }
            }, Modifier.testTag("bandeja-apuntar"), icon = AllThisIcons.Add)
            DictateButton(store, "bandeja-dictar", { t -> text = com.allthis.ios.data.InboxDraft.appendDictation(text, t).take(IncomingLinks.MAX_TEXT); dictated = true; msg = "Revisa el texto dictado y pulsa «Apuntar»." }, { msg = it })
            SubtleButton("Desde Atajos ›", { go(Screen.Shortcuts) }, Modifier.testTag("bandeja-atajos"), icon = AllThisIcons.Link)
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("bandeja-mensaje")) }
    }
    // Lo compartido desde otras apps que aún está en Documents/Recibido (10-dic, plan 3.4).
    val received = remember(store.data.collectAsState().value) { com.allthis.ios.data.SharedIntake.pending() }
    if (received.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("bandeja-recibido")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Recibido sin organizar (${received.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            SubtleButton("Ver ›", { go(Screen.Received) }, Modifier.testTag("bandeja-recibido-ver"))
        }
    }
    // «Archivos recibidos» de Android: documentos que llegaron a la bandeja (de la copia de Android) y aún no se han organizado.
    val pendingDocs = store.data.collectAsState().value.docs.filter { it.inInbox }
    if (pendingDocs.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("bandeja-archivos")) {
        Text("Archivos recibidos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        pendingDocs.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOf(d.title, d.category).joinToString(" · "), color = AllThisColors.Ink, modifier = Modifier.weight(1f), maxLines = 2)
                SubtleButton("Abrir", { go(Screen.Documents(d.id)) })
                SubtleButton("Listo", { store.setDocInbox(d.id, false) }, Modifier.testTag("bandeja-archivo-listo"), icon = AllThisIcons.Check)
            }
        }
    }
}

/** En la ficha de un apunte: convertirlo en tarea, nota, cita o enlace (se marca como procesado, no se borra). */
@Composable
fun InboxConvertCard(r: Rec, store: Store) {
    val suggestion = remember(r.id, r.title, r.note) { inboxSuggestion(r, Format.nowLocal()) }
    var target by rememberField(when (suggestion.type) { CaptureType.LINK -> InboxTarget.LINK; CaptureType.TASK -> InboxTarget.TASK; CaptureType.NOTE -> InboxTarget.NOTE }, true, r.id)
    var title by rememberField(suggestion.title.lineSequence().first().ifBlank { r.title }, true, r.id)
    var date by rememberField(suggestion.due?.toString(), true, r.id)
    var time by rememberField(suggestion.time?.let(HourMin::text), true, r.id)
    var msg by rememberField<String?>(null, false, r.id)
    AllThisCard(Modifier.fillMaxWidth().testTag("bandeja-convertir")) {
        Text(if (r.done) "Ya procesado; puedes convertirlo otra vez" else "Convertir en…", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        ChoiceChips(InboxTarget.entries, target, { it.label }, { target = it }, Modifier.padding(top = 6.dp))
        AllThisTextField(title, { title = it.take(200) }, "Título", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("convertir-titulo"))
        if (target == InboxTarget.TASK || target == InboxTarget.EVENT) {
            DateField(if (target == InboxTarget.EVENT) "Día" else "Fecha (opcional)", date, { date = it }, Modifier.padding(top = 8.dp), allowClear = target == InboxTarget.TASK)
            TimeField("Hora (opcional)", time, { time = it }, Modifier.padding(top = 8.dp))
        }
        if (target == InboxTarget.LINK && suggestion.url == null) Hint("Este apunte no tiene ningún enlace (http:// o www.).")
        PrimaryButton("Convertir en ${target.label.lowercase()}", { msg = store.inboxTo(r.id, target, title, date, time) },
            Modifier.fillMaxWidth().padding(top = 8.dp).testTag("convertir"),
            enabled = title.isNotBlank() && (target != InboxTarget.EVENT || date != null) && (target != InboxTarget.LINK || suggestion.url != null))
        // Como Android: el enlace también se puede guardar en Documentos (categoría Enlaces).
        if (suggestion.url != null) SubtleButton("Guardar el enlace en Documentos", { msg = store.inboxToDocLink(r.id, title) },
            Modifier.testTag("convertir-enlace-documentos"), icon = AllThisIcons.Link)
        // Archivar (no cuenta como pendiente y nunca se borra) o devolverlo a pendientes.
        if (InboxExtra.archived(r) || r.done) SubtleButton("Volver a pendientes", { store.setInboxArchived(r.id, false); msg = "Vuelve a estar pendiente." },
            Modifier.testTag("bandeja-restaurar"), icon = AllThisIcons.Restore)
        else SubtleButton("Archivar", { store.setInboxArchived(r.id, true); msg = "Archivado: lo tienes al final de la bandeja; nunca se borra solo." },
            Modifier.testTag("bandeja-archivar"), icon = AllThisIcons.Archive)
        if (r.extra[InboxExtra.VIA] == InboxExtra.VOICE) Hint("Apuntado dictando.")
        msg?.let { Text(it, color = AllThisColors.SageDeep, modifier = Modifier.testTag("convertir-mensaje")) }
    }
}

/** Vista previa de lo que llega por un enlace `allthis://`: nada se guarda hasta que la persona lo confirma. */
@Composable
fun IncomingScreen(item: Incoming, data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    when (item) {
        is Incoming.Capture -> IncomingCapture(item, store, onBack)
        is Incoming.Expense -> QuickExpenseScreen(item, data, store, onBack)
        is Incoming.Park -> IncomingPark(item, store, go, onBack)
        // Eventos del coche (10-dic, plan 3.5): se aplican al momento y se enseña qué ha pasado (ui/CarAuto.kt).
        is Incoming.Car -> IncomingCarScreen(item, store, go, onBack)
        // Fichar desde Atajos (9-dic): se aplica al momento, con «Deshacer» (ui/FinanzasNuevas.kt).
        is Incoming.Clock -> IncomingClockScreen(item, store, { onBack(); go(Screen.Clock) }, onBack)
        // 9-dic (2.ª ronda): «Hecho hoy» desde un atajo o una pegatina NFC; se confirma y se puede deshacer.
        is Incoming.Done -> IncomingDoneScreen(item, store, go, onBack)
        // Los accesos rápidos no tienen vista previa: App.kt los manda a su sección. Por si acaso, se abre desde aquí.
        is Incoming.Open -> LaunchedEffect(item) { onBack(); go(IosAvailability.screenFor(item)) }
        // Lo compartido desde otras apps (10-dic, plan 3.4): se elige qué hacer (ui/Received.kt).
        is Incoming.Shared -> ReceivedScreen(item, data, store, go, onBack)
        // allthis://copia desde un atajo (ui/AutoBackup.kt).
        is Incoming.Backup -> IncomingBackupScreen(item, data, store, go, onBack)
        // Acciones propias de AllThis (10-dic, Centro de automatizaciones): vista previa y «Hacerlo» (ui/OwnActionsUi.kt).
        is Incoming.Action -> IncomingActionScreen(item, data, store, go, onBack)
        is Incoming.Invalid -> Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Enlace de AllThis", onBack)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AllThisCard(Modifier.fillMaxWidth().testTag("enlace-no-valido")) { Text(item.reason, color = AllThisColors.Ink) }
                SubtleButton("Cómo crear el atajo ›", { go(Screen.Shortcuts) })
            }
        }
    }
}

/** Lo que ya se hizo con cada enlace `allthis://aparcar` (por si se vuelve a esta pantalla: no se guarda dos veces). */
internal object ParkLinks {
    sealed interface State {
        data object Locating : State
        data class Saved(val id: String, val previous: List<String>, val title: String, val lat: Double, val lon: Double) : State
        data class NoLocation(val reason: String) : State
        data object Undone : State
    }
    /** Estado de cada enlace recibido (se lee con collectAsState; la ubicación llega en el hilo principal). */
    val states = MutableStateFlow<Map<Incoming.Park, State>>(emptyMap())
    private fun put(item: Incoming.Park, s: State) { states.value = (if (states.value.size > 20) emptyMap() else states.value) + (item to s) }

    /** Pide la ubicación (una sola vez a la vez por enlace) y guarda el aparcamiento solo si la hay. */
    fun locate(item: Incoming.Park, store: Store) {
        if (states.value[item] == State.Locating) return
        put(item, State.Locating)
        // El enlace ya trae la ubicación (`allthis://aparcar?lat=…&lon=…`): no se pide la del iPhone.
        val given = item.lat?.let { la -> item.lon?.let { lo -> LatLon(la, lo).takeIf { it.valid } } }
        if (given != null) {
            val (id, previous) = store.parkAt(given.lat, given.lon, item.note, source = "atajo")
            put(item, State.Saved(id, previous, store.data.value.records.firstOrNull { it.id == id }?.title ?: "Aparcado", given.lat, given.lon))
            return
        }
        Location.current { p, err ->
            put(item, if (p == null) State.NoLocation(err ?: "No se pudo leer la ubicación.") else {
                val (id, previous) = store.parkAt(p.lat, p.lon, item.note, source = "atajo")
                State.Saved(id, previous, store.data.value.records.firstOrNull { it.id == id }?.title ?: "Aparcado", p.lat, p.lon)
            })
        }
    }

    fun undo(item: Incoming.Park, store: Store) {
        val s = states.value[item] as? State.Saved ?: return
        store.undoPark(s.id, s.previous)
        put(item, State.Undone)
    }

    fun clear() { states.value = emptyMap() }
}

/**
 * `allthis://aparcar`: pide la ubicación y, solo si la hay, guarda el aparcamiento. Siempre enseña lo que ha pasado: guardado (con
 * «Deshacer») o «no se ha guardado nada» con el motivo y «Reintentar». Volver a esta pantalla no lo guarda otra vez.
 */
@Composable
private fun IncomingPark(item: Incoming.Park, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val all by ParkLinks.states.collectAsState()
    val state = all[item] ?: ParkLinks.State.Locating
    LaunchedEffect(item) { if (ParkLinks.states.value[item] == null) ParkLinks.locate(item, store) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Aparcar", onBack, icon = AllThisIcons.Car)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (val s = state) {
                ParkLinks.State.Locating -> AllThisCard(Modifier.fillMaxWidth().testTag("aparcar-buscando")) { Text("Buscando dónde estás…", color = AllThisColors.Ink) }
                is ParkLinks.State.Saved -> {
                    AllThisCard(Modifier.fillMaxWidth().testTag("aparcar-guardado")) {
                        Text("Aparcamiento guardado", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                        Text("${s.title} · ${s.lat.toString().take(9)}, ${s.lon.toString().take(9)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        if (item.note.isNotBlank()) Text(item.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        if (s.previous.isNotEmpty()) Hint("El aparcamiento anterior ha pasado a «Recogido» (no se ha borrado).")
                    }
                    PrimaryButton("Ver aparcamiento", { go(Screen.Records("garage.parking")) }, Modifier.fillMaxWidth().testTag("aparcar-ver"))
                    SubtleButton("Deshacer", { ParkLinks.undo(item, store) }, Modifier.testTag("aparcar-deshacer"))
                }
                is ParkLinks.State.NoLocation -> {
                    AllThisCard(Modifier.fillMaxWidth().testTag("aparcar-sin-ubicacion")) {
                        Text("No se ha guardado nada", fontWeight = FontWeight.SemiBold, color = AllThisColors.Danger)
                        Text(s.reason, color = AllThisColors.Ink)
                    }
                    PrimaryButton("Reintentar", { ParkLinks.locate(item, store) }, Modifier.fillMaxWidth().testTag("aparcar-reintentar"))
                    SubtleButton("Volver", onBack)
                }
                ParkLinks.State.Undone -> {
                    AllThisCard(Modifier.fillMaxWidth().testTag("aparcar-deshecho")) { Text("Deshecho: no se ha guardado este aparcamiento.", color = AllThisColors.Ink) }
                    SubtleButton("Volver", onBack)
                }
            }
        }
    }
}

@Composable
private fun IncomingCapture(item: Incoming.Capture, store: Store, onBack: () -> Unit) {
    var text by rememberField(item.text, false, item)
    // Lo ya guardado se recuerda: al volver de un bloqueo no se ofrece guardarlo otra vez.
    var done by rememberField<String?>(null, false, item)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Apuntar en la bandeja", onBack, icon = AllThisIcons.Inbox)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint("Llegó desde otra app o un atajo. Revisa el texto antes de guardarlo.")
            AllThisTextField(text, { text = it.take(IncomingLinks.MAX_TEXT) }, "Texto", Modifier.fillMaxWidth().testTag("entrante-texto"), singleLine = false, minLines = 3)
            if (done == null) {
                PrimaryButton("Guardar en la bandeja", { store.captureInbox(text); done = "Guardado en «Vaciar mi mente». Desde allí lo conviertes en tarea, nota, cita o enlace." },
                    Modifier.fillMaxWidth().testTag("entrante-guardar"), enabled = text.isNotBlank())
                SubtleButton("Descartar", onBack, Modifier.testTag("entrante-descartar"))
            } else {
                AllThisCard(Modifier.fillMaxWidth().testTag("entrante-hecho")) { Text(done!!, color = AllThisColors.Ink) }
                SubtleButton("Volver", onBack)
            }
        }
    }
}

/** Gasto rápido (de `allthis://gasto` o a mano): vista previa con importe, comercio, categoría y fecha; se guarda solo al confirmar. */
@Composable
fun QuickExpenseScreen(item: Incoming.Expense?, data: AppData, store: Store, onBack: () -> Unit) {
    var amount by rememberField(item?.cents?.let { Format.money(it).removeSuffix(" €") }.orEmpty(), false, item)
    var merchant by rememberField(item?.merchant.orEmpty(), false, item)
    var note by rememberField(item?.note.orEmpty(), false, item)
    var done by rememberField<String?>(null, false, item)
    // Sin fecha en el enlace es el día en que llegó: un pago de las 23:50 no pasa a mañana por confirmarlo después.
    var date by rememberField(item?.date ?: item?.receivedAt?.takeIf { it > 0 }?.let(Format::dayOf) ?: Format.today().toString(), false, item)
    var category by rememberField(item?.merchant?.takeIf { it.isNotBlank() }?.let { Classify.category(it, false, data.merchantRules) }?.takeIf { it in Categories.expense } ?: "Otros", false, item)
    val cents = Format.parseMoney(amount)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Gasto rápido", onBack, icon = AllThisIcons.Wallet)
        CardSaveArea { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val refund = item?.refund == true
            val form = rememberCardForm()
            if (item != null) Hint("Llegó desde un atajo. Revisa los datos: no se guarda nada hasta que pulses «${if (refund) "Guardar devolución" else "Guardar gasto"}».")
            // Revisión del 10-dic: una devolución del aviso se guarda como devolución (resta del gasto), no como gasto.
            if (refund) Text("El aviso es una devolución: se guardará como devolución y restará del gasto de su categoría.", color = AllThisColors.Ink,
                modifier = Modifier.testTag("gasto-devolucion"))
            if (item != null && item.currency.isNotBlank()) Text("El aviso está en ${item.currency} (${item.rawAmount}). AllThis guarda en euros: escribe lo que te ha cobrado el banco en euros.",
                color = AllThisColors.Danger, modifier = Modifier.testTag("gasto-moneda"))
            else if (item != null && item.cents == null && item.rawAmount.isNotBlank()) Text("No se entiende el importe «${item.rawAmount}»: escríbelo.", color = AllThisColors.Danger, modifier = Modifier.testTag("gasto-importe-raro"))
            AllThisCard(Modifier.fillMaxWidth().cardForm(form)) {
                AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("gasto-importe"), number = true, isError = amount.isNotBlank() && cents == null)
                AllThisTextField(merchant, { merchant = it.take(IncomingLinks.MAX_MERCHANT) }, "Comercio", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("gasto-comercio"))
                AllThisTextField(note, { note = it.take(IncomingLinks.MAX_NOTE) }, "Nota (opcional)", Modifier.fillMaxWidth().padding(top = 8.dp))
                DateField("Fecha", date, { if (it != null) date = it }, Modifier.padding(top = 8.dp))
                Text("Categoría", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                ChoiceChips(Categories.expense, category, { it }, { category = it })
            }
            if (done == null) {
                CardSaveButton(form, if (refund) "Guardar devolución" else "Guardar gasto", {
                    if (refund) {
                        store.addRefund(cents!!, category, note.ifBlank { com.allthis.ios.data.Merchant.display(merchant) }.take(IncomingLinks.MAX_NOTE), date)
                        done = "Devolución guardada: ${Format.money(cents)} en $category."
                    } else {
                        store.addQuickExpense(cents!!, merchant, note, category, date)
                        done = "Guardado: ${Format.money(cents)} en $category."
                    }
                }, Modifier.fillMaxWidth().testTag("gasto-guardar"), enabled = cents != null && cents > 0 && Format.parseDate(date) != null)
                if (item != null) SubtleButton("Descartar", onBack, Modifier.testTag("gasto-descartar"))
            } else {
                AllThisCard(Modifier.fillMaxWidth().testTag("gasto-hecho")) { Text(done!!, color = AllThisColors.Ink) }
                SubtleButton("Volver", onBack)
            }
        } }
    }
}

/** Cómo mandar texto, enlaces y gastos a AllThis con Atajos de Apple. */
@Composable
fun ShortcutsScreen(onBack: () -> Unit, store: com.allthis.ios.data.Store? = null) {
    var copied by remember { mutableStateOf<String?>(null) }
    val capture = "allthis://capturar?texto=Llamar%20al%20dentista"
    val expense = "allthis://gasto?importe=12,50&comercio=Panader%C3%ADa"
    val park = "allthis://aparcar"
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Atajos de Apple", onBack, icon = AllThisIcons.Link)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisCard(Modifier.fillMaxWidth().testTag("atajo-bandeja")) {
                Text("Apuntar en la bandeja desde cualquier sitio", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                Steps(listOf(
                    "Abre la app Atajos y pulsa «+» para crear un atajo nuevo.",
                    "Añade la acción «Dictar texto» (o «Solicitar entrada» para escribir). Si quieres usarlo desde «Compartir» en Safari u otras apps, activa «Mostrar en la hoja para compartir» y usa la «Entrada del atajo».",
                    "Añade «Codificar URL» con ese texto.",
                    "Añade «URL» con: allthis://capturar?texto= y, justo detrás, la variable «Texto codificado».",
                    "Añade «Abrir URLs». Ponle un nombre como «Apuntar en AllThis»: también se puede lanzar con Siri.",
                ))
                Example(capture) { Clipboard.copy(it); copied = "Copiado: $it" }
            }
            // Base común (10-dic): la bandeja también por Recordatorios (Siri, atajos), sin abrir AllThis.
            if (store != null) BandejaInboxCard(store)
            AllThisCard(Modifier.fillMaxWidth().testTag("atajo-gasto")) {
                Text("Gasto rápido al pagar con Apple Pay", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                Steps(listOf(
                    "En Atajos, crea un atajo › Automatización › «Transacción» (en iOS 26 o anterior: pestaña «Automatización» › «+»). Elige tus tarjetas de Wallet y «Ejecutar inmediatamente».",
                    "Añade «Codificar URL» con el «Importe» y otra con el «Comercio» de la transacción.",
                    "Añade «URL» con: allthis://gasto?importe=[importe codificado]&comercio=[comercio codificado].",
                    "Añade «Abrir URLs». Al pagar, AllThis enseña el gasto y solo lo guarda si pulsas «Guardar gasto».",
                ))
                Hint("Ojo: solo funciona con los pagos con Apple Pay de las tarjetas que elijas. No detecta los pagos con la tarjeta física, las domiciliaciones ni las transferencias.")
                // Captura automática (10-dic): sin abrir AllThis al pagar, con el buzón de Recordatorios o la acción propia.
                Hint("Para que se guarde solo, sin abrir AllThis al pagar (con el aviso de Wallet, «Transacción» o Kutxabank): Finanzas › «Captura automática de gastos». El atajo deja en la lista «AllThis · Gastos» de Recordatorios un JSON como este:")
                CaptureJsonExample { copied = it }
                Example(expense) { Clipboard.copy(it); copied = "Copiado: $it" }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("atajo-aparcar")) {
                Text("Guardar dónde aparcas al bajar del coche", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                Steps(listOf(
                    "En Atajos, crea un atajo › Automatización › «CarPlay» y elige «Se desconecta» (en iOS 26 o anterior: pestaña «Automatización» › «+»). Si tu coche no tiene CarPlay, elige «Bluetooth», escoge el del coche y «Se desconecta».",
                    "Marca «Ejecutar inmediatamente» (si no, iOS pregunta cada vez).",
                    "Añade la acción «Abrir URLs» con: allthis://aparcar",
                    "Al desconectar el coche se abre AllThis, lee la ubicación y guarda el aparcamiento. Siempre enseña lo que ha hecho, con «Deshacer». Si no hay ubicación, no guarda nada y lo dice.",
                ))
                Hint("La primera vez iOS pedirá permiso de ubicación. Puedes añadir una nota: allthis://aparcar?nota=Planta%20-2. El aparcamiento anterior pasa a «Recogido» (no se borra).")
                Example(park) { Clipboard.copy(it); copied = "Copiado: $it" }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("atajo-accesos")) {
                Text("Accesos rápidos en la pantalla de inicio", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                Hint("Si AllThis está instalada como app, mantén pulsado su icono. Si no (por ejemplo, en LiveContainer), crea un atajo con «Abrir URLs» y uno de estos enlaces, y añádelo a la pantalla de inicio desde «Compartir» › «Añadir a la pantalla de inicio».")
                listOf("allthis://nuevo" to "Añadir («¿Qué quieres añadir?»)", "allthis://hoy" to "Inicio (Hoy)", "allthis://buscar" to "Buscar en AllThis", "allthis://qr" to "Leer un código QR",
                    "allthis://traducir" to "Traductor", "allthis://abrir?seccion=garage.fuel" to "Cualquier sección por su id (aquí, Gasolineras)").forEach { (url, what) ->
                    Text(what, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Example(url) { Clipboard.copy(it); copied = "Copiado: $it" }
                }
            }
            // Plan 3.6 (10-dic): accesos en el Centro de control, la pantalla de inicio, «Tocar atrás» y Siri con el enlace de este modo.
            if (store != null) QuickAccessCard(store)
            NfcStickerCard { copied = it }
            AllThisCard(Modifier.fillMaxWidth().testTag("atajo-livecontainer")) {
                Text("Si AllThis está dentro de LiveContainer", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                Hint("iOS solo conoce los enlaces de las apps instaladas de verdad, así que allthis:// no abre nada mientras AllThis vive dentro de LiveContainer. " +
                    "Lo mejor es el enlace de lanzamiento de LiveContainer (livecontainer://livecontainer-launch?…&open-url=), que abre AllThis aunque esté cerrada; AllThis lo prepara abajo. " +
                    "En un atajo propio: «Codificar en Base64» con el enlace allthis:// y «Saltos de línea: Ninguno».")
                if (store != null) LaunchLinkHint(store, capture) { copied = it }
                Hint("Plan B (si no se sabe la carpeta de AllThis): livecontainer://open-url?url=[enlace en Base64]. Solo funciona con AllThis abierta en LiveContainer.")
                Example(IncomingLinks.viaLiveContainer(capture)) { Clipboard.copy(it); copied = "Copiado el enlace para LiveContainer." }
            }
            copied?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("atajo-copiado")) }
        }
    }
}

@Composable
private fun Steps(steps: List<String>) {
    steps.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) }
}

@Composable
private fun Example(link: String, copy: (String) -> Unit) {
    Text("Ejemplo:", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
    SelectionContainer { Text(link, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink) }
    Row { SubtleButton("Copiar", { copy(link) }, icon = AllThisIcons.Copy) }
}
