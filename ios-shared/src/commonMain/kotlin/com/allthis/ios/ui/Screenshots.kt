package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Categories
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocSource
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.Screenshots
import com.allthis.ios.data.ShotDraft
import com.allthis.ios.data.ShotTarget
import com.allthis.ios.data.Store
import com.allthis.ios.data.saveShot
import com.allthis.ios.data.PhotoAccess
import com.allthis.ios.data.PhotoLibrary
import com.allthis.ios.data.ShotInbox
import com.allthis.ios.data.markShotsSeen
import com.allthis.ios.data.setShotsAuto
import androidx.compose.runtime.LaunchedEffect
import com.allthis.ios.data.setDocOcr
import com.allthis.ios.data.shotProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ShotState { READING, READY, SAVING, SAVED }

/** Una captura elegida: su archivo temporal (sin ubicación), el texto leído y la propuesta. */
internal data class ShotItem(val key: String, val path: String, val state: ShotState, val draft: ShotDraft? = null, val message: String? = null,
    /** Captura que llegó sola (capturas nuevas al abrir, plan 3.7): su `localIdentifier`, para no volver a proponerla. */
    val photoId: String? = null)

/**
 * Organizar capturas de pantalla (mind.screenshots): se eligen en Fotos, se leen con Vision en el iPhone y se propone qué hacer con
 * cada una. Solo se guarda al pulsar «Guardar»; la imagen va a Documentos si la persona lo elige. Los archivos temporales se borran
 * al guardar o descartar (la captura original sigue en Fotos).
 */
@Composable
fun ScreenshotsScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val scope = rememberOpenScope()
    val here = LocalScreenHere.current
    val cards = rememberSaveableStateHolder()
    // Las capturas viven en un flujo: el OCR y el guardado pueden terminar en otro hilo y la pantalla lo recoge en el suyo.
    val items = rememberField(MutableStateFlow<List<ShotItem>>(emptyList())).value
    val list by items.collectAsState()
    var msg by rememberField<String?>(null)
    val reading = rememberField(booleanArrayOf(false)).value
    // Al salir de verdad se quitan las copias temporales de las que no se guardaron (las capturas siguen en Fotos). La que se está guardando la quita ella.
    AtScreenEnd { items.value.filter { it.state == ShotState.READING || it.state == ShotState.READY }.forEach { runCatching { Device.delete(it.path) } } }

    fun change(key: String, f: (ShotItem) -> ShotItem) = items.update { l -> l.map { if (it.key == key) f(it) else it } }

    // Se leen de una en una (Vision gasta memoria): al acabar una, la siguiente.
    fun readNext() {
        val next = items.value.firstOrNull { it.state == ShotState.READING }.takeIf { here?.open != false }
        if (next == null) { reading[0] = false; return }
        reading[0] = true
        Ocr.recognize(next.path, Docs.ocrLanguages, {}) { text, err ->
            val draft = Screenshots.propose(text.orEmpty(), Format.nowLocal(), store.data.value.merchantRules)
            change(next.key) { it.copy(state = ShotState.READY, draft = draft, message = err?.takeIf { text.isNullOrBlank() }?.let { e -> "No se ha podido leer el texto ($e)." }) }
            readNext()
        }
    }

    fun pick() {
        msg = null
        val free = Screenshots.MAX - items.value.count { it.state != ShotState.SAVED }
        if (free <= 0) { msg = "Termina antes con las capturas de la lista (como mucho ${Screenshots.MAX} a la vez)."; return }
        Device.photosWithoutLocation(free) { paths, err ->
            if (here?.open == false) { paths.forEach { runCatching { Device.delete(it) } }; return@photosWithoutLocation }
            if (paths.isEmpty()) { if (err != null) msg = err; return@photosWithoutLocation }
            if (err != null) msg = err
            val stamp = Store.now()
            items.update { l -> l + paths.mapIndexed { i, p -> ShotItem("$stamp-$i", p, ShotState.READING) } }
            if (!reading[0]) readNext()
        }
    }

    fun discard(item: ShotItem) {
        runCatching { Device.delete(item.path) }
        items.update { l -> l.filterNot { it.key == item.key } }
        // Solo se apunta como vista en AllThis: la captura sigue en Fotos.
        item.photoId?.let { store.markShotsSeen(listOf(it)) }
    }

    // Capturas nuevas al abrir (plan 3.7): se copian sin ubicación y pasan por el mismo OCR y propuesta que las elegidas a mano.
    // Las que ya están en la lista no son «nuevas sin revisar», aunque la búsqueda al volver las encuentre otra vez.
    val pending by ShotInbox.pending.collectAsState()
    val fresh = pending.filter { p -> list.none { it.photoId == p.id } }
    /** Las que se están copiando de Fotos: pulsar «Leerlas» otra vez no las repite. */
    val copying = rememberField(mutableSetOf<String>()).value
    var access by remember { mutableStateOf(runCatching { PhotoLibrary.status() }.getOrDefault(PhotoAccess.NOT_ASKED)) }
    val photoBlocked = remember { runCatching { PhotoLibrary.blocked() }.getOrNull() }
    LaunchedEffect(Unit) { ShotInbox.check(store) }

    fun readNew() {
        msg = null
        val inList = items.value.mapNotNull { it.photoId }.toSet() + copying
        val free = Screenshots.MAX - items.value.count { it.state != ShotState.SAVED } - copying.size
        if (free <= 0) { msg = "Termina antes con las capturas de la lista (como mucho ${Screenshots.MAX} a la vez)."; return }
        fresh.filter { it.id !in inList }.take(free).forEach { p ->
            copying += p.id
            PhotoLibrary.exportImage(p.id) { path, err ->
                copying -= p.id
                if (path == null) { msg = err ?: "No se pudo copiar una captura."; return@exportImage }
                if (here?.open == false) { runCatching { Device.delete(path) }; return@exportImage }
                items.update { l -> l + ShotItem("foto-${p.id}", path, ShotState.READING, photoId = p.id) }
                ShotInbox.drop(listOf(p.id))
                if (!reading[0]) readNext()
            }
        }
    }

    fun setAuto(on: Boolean) {
        msg = null
        if (!on) { store.setShotsAuto(false); return }
        photoBlocked?.let { msg = it; return }
        fun enable(a: PhotoAccess) {
            access = a
            if (a == PhotoAccess.FULL || a == PhotoAccess.LIMITED) { store.setShotsAuto(true); msg = "Activado: desde ahora, al abrir AllThis se buscan las capturas nuevas." }
            else msg = "Sin permiso de Fotos no se pueden buscar capturas nuevas. Actívalo en Ajustes del iPhone."
        }
        if (access == PhotoAccess.NOT_ASKED) PhotoLibrary.requestAccess(::enable) else enable(access)
    }

    fun save(item: ShotItem, draft: ShotDraft, keepImage: Boolean) {
        val withImage = keepImage || draft.target == ShotTarget.DOCUMENT
        shotProblem(draft, withImage)?.let { p -> change(item.key) { it.copy(message = p) }; return }
        change(item.key) { it.copy(state = ShotState.SAVING, message = null) }
        fun failed(why: String?) { change(item.key) { it.copy(state = ShotState.READY, message = why) }; if (here?.open == false) runCatching { Device.delete(item.path) } }
        scope.launch {
            var docId: String? = null
            if (withImage) {
                val bytes = withContext(Dispatchers.Default) { FileIo.readBytes(item.path) }
                when (val r = Docs.import(store, bytes, "Captura ${Format.today()}.jpg", DocSource.PHOTO)) {
                    is Docs.Imported.Added -> { docId = r.doc.id; store.setDocOcr(r.doc.id, draft.text, if (draft.text.isBlank()) OcrState.EMPTY else OcrState.DONE) }
                    is Docs.Imported.Duplicate -> docId = r.existing.id
                    is Docs.Imported.Failed -> { failed(r.reason); return@launch }
                }
            }
            val text = runCatching { store.saveShot(draft, docId) }.getOrElse { e -> failed(e.message); return@launch }
            runCatching { Device.delete(item.path) }
            item.photoId?.let { store.markShotsSeen(listOf(it)) }
            change(item.key) { it.copy(state = ShotState.SAVED, draft = draft, message = text + if (docId != null && draft.target != ShotTarget.DOCUMENT) " La imagen está en Documentos." else "") }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Capturas inteligentes", onBack, icon = AllThisIcons.Image)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Ordena tus capturas de pantalla", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Hint("Elige una o varias capturas de Fotos (hasta ${Screenshots.MAX}). Se leen en el propio iPhone (Vision) y AllThis propone qué hacer con cada una: " +
                        "tarea, nota, enlace, gasto o documento. Nada se guarda hasta que pulsas «Guardar», y puedes cambiar la propuesta.")
                    Hint("iOS no deja a las apps vigilar el carrete en segundo plano. Con «Buscar capturas nuevas al abrir», AllThis las mira cada vez que la abres o vuelves a ella; también puedes elegirlas aquí cuando quieras.",
                        Modifier.padding(top = 6.dp).testTag("capturas-aviso-ios"))
                    PrimaryButton(if (list.isEmpty()) "Elegir capturas" else "Elegir más capturas", ::pick, Modifier.fillMaxWidth().padding(top = 10.dp).testTag("capturas-elegir"), icon = AllThisIcons.Photo)
                    Hint("Las fotos se copian sin ubicación ni datos de la cámara; la captura original sigue en Fotos.", Modifier.padding(top = 6.dp))
                }
            }
            // Con capturas en la lista, la tarjeta solo sale si hay nuevas que leer (así no empuja hacia abajo las que se están revisando).
            if (list.isEmpty() || (data.shotsAutoCheck && fresh.isNotEmpty())) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("capturas-nuevas")) {
                    SwitchRow("Buscar capturas nuevas al abrir", data.shotsAutoCheck, ::setAuto, Modifier.testTag("capturas-auto"),
                        subtitle = "Con el permiso de Fotos, al abrir AllThis mira las capturas hechas desde que lo activas (solo lee: no borra ni cambia nada en Fotos).")
                    ShotInbox.why(data, access, photoBlocked)?.takeIf { data.shotsAutoCheck }?.let { Hint(it, Modifier.testTag("capturas-auto-motivo")) }
                    if (data.shotsAutoCheck && fresh.isNotEmpty()) {
                        Text("${fresh.size} ${if (fresh.size == 1) "captura nueva" else "capturas nuevas"} sin revisar", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink,
                            modifier = Modifier.padding(top = 6.dp).testTag("capturas-nuevas-cuantas"))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Leerlas", ::readNew, Modifier.testTag("capturas-leer-nuevas"), icon = AllThisIcons.Scan)
                            SubtleButton("Ahora no", { store.markShotsSeen(fresh.map { it.id }) }, Modifier.testTag("capturas-descartar-nuevas"))
                        }
                    }
                    if (data.shotsAutoCheck) Hint("En iOS 27 también puedes crear en Atajos una automatización con el activador «Captura de pantalla» que abra allthis://capturas?nuevas=1 (dentro de LiveContainer, con su enlace de lanzamiento).",
                        Modifier.padding(top = 6.dp))
                }
            }
            msg?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("capturas-mensaje")) { Text(m, color = AllThisColors.Ink) } } }
            itemsIndexed(list, key = { _, it -> it.key }) { i, item ->
                when (item.state) {
                    ShotState.READING -> AllThisCard(Modifier.fillMaxWidth().testTag("captura-leyendo-$i")) { Text("Leyendo la captura ${i + 1}…", color = AllThisColors.InkSoft) }
                    ShotState.SAVED -> AllThisCard(Modifier.fillMaxWidth().testTag("captura-hecha-$i")) {
                        Text(item.draft?.title.orEmpty().ifBlank { "Captura ${i + 1}" }, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.message.orEmpty(), color = AllThisColors.InkSoft)
                    }
                    else -> cards.SaveableStateProvider(item.key) { ShotCard(i, item, onSave = { d, keep -> save(item, d, keep) }, onDiscard = { discard(item) }) }
                }
            }
        }
    }
}

/** Propuesta editable de una captura. */
@Composable
private fun ShotCard(i: Int, item: ShotItem, onSave: (ShotDraft, Boolean) -> Unit, onDiscard: () -> Unit) {
    val d = item.draft ?: return
    var target by rememberField(d.target, false, item.key)
    var title by rememberField(d.title, false, item.key)
    var date by rememberField(d.date, false, item.key)
    var time by rememberField(d.time, false, item.key)
    var amount by rememberField(d.cents?.let { Format.money(it).removeSuffix(" €") }.orEmpty(), false, item.key)
    var merchant by rememberField(d.merchant, false, item.key)
    var category by rememberField(d.category, false, item.key)
    var docCategory by rememberField(d.docCategory, false, item.key)
    var url by rememberField(d.url.orEmpty(), false, item.key)
    var keepImage by rememberField(false, false, item.key)
    // 9-dic, revisión: el número y la caducidad leídos solo se guardan si la persona lo deja marcado (se ven antes de guardar).
    var fillFound by rememberField(true, false, item.key)
    val saving = item.state == ShotState.SAVING
    val draft = d.copy(
        target = target, title = title, url = url.trim().ifBlank { null }, merchant = merchant, category = category, docCategory = docCategory,
        date = if (target == ShotTarget.EXPENSE) date ?: Format.today().toString() else date, time = time, cents = Format.parseMoney(amount),
    ).let { if (fillFound) it else it.copy(docReference = "", docExpires = null, docRemindDays = null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("captura-$i")) {
        Text("Captura ${i + 1}", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        if (d.reason.isNotBlank()) Hint("Propuesta: ${d.target.label.lowercase()}. ${d.reason}", Modifier.testTag("captura-motivo-$i"))
        Text(d.text.ifBlank { "Sin texto." }.take(300) + if (d.text.length > 300) "…" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
            maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 6.dp))
        ChoiceChips(ShotTarget.entries, target, { it.label }, { target = it }, Modifier.testTag("captura-tipo-$i"))
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(title, { title = it.take(120) }, if (target == ShotTarget.EXPENSE) "Concepto" else "Título", Modifier.fillMaxWidth().testTag("captura-titulo-$i"))
            when (target) {
                ShotTarget.TASK -> {
                    DateField("Fecha (opcional)", date, { date = it }, allowClear = true)
                    TimeField("Hora (opcional)", time, { time = it })
                }
                ShotTarget.EXPENSE -> {
                    val cents = Format.parseMoney(amount)
                    AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("captura-importe-$i"), number = true,
                        isError = amount.isNotBlank() && cents == null, supporting = if (d.cents == null) "No se ha leído el importe: escríbelo." else null)
                    AllThisTextField(merchant, { merchant = it.take(80) }, "Comercio", Modifier.fillMaxWidth())
                    DateField("Fecha", date ?: Format.today().toString(), { if (it != null) date = it })
                    ChoiceChips(Categories.expense, category, { it }, { category = it })
                }
                ShotTarget.LINK -> AllThisTextField(url, { url = it.trim() }, "Dirección web", Modifier.fillMaxWidth().testTag("captura-url-$i"))
                ShotTarget.DOCUMENT -> {
                    ChoiceChips(Docs.categories, docCategory, { it }, { docCategory = it })
                    // 9-dic: lo leído en el documento se rellena en su ficha (se puede cambiar después).
                    listOfNotNull(d.docReference.ifBlank { null }?.let { "número $it" }, d.docExpires?.let { "caducidad ${Format.date(it)}" }).takeIf { it.isNotEmpty() }?.let { found ->
                        SwitchRow("Rellenar ${found.joinToString(" y ")}", fillFound, { on -> fillFound = on }, Modifier.testTag("captura-rellenar-$i"),
                            subtitle = "Leído en la captura. Si no está bien, desmárcalo; luego se puede cambiar en Documentos.")
                    }
                }
                ShotTarget.NOTE -> Hint("Se guarda una nota con todo el texto leído.")
            }
            SwitchRow("Guardar también la imagen en Documentos", keepImage || target == ShotTarget.DOCUMENT, { keepImage = it },
                Modifier.testTag("captura-imagen-$i"), enabled = target != ShotTarget.DOCUMENT,
                subtitle = if (target == ShotTarget.DOCUMENT) "Un documento siempre guarda la imagen (con su texto para buscarla)." else "Con su texto, para encontrarla en el buscador.")
        }
        item.message?.let { Text(it, color = AllThisColors.Danger, modifier = Modifier.padding(top = 4.dp).testTag("captura-problema-$i")) }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(if (saving) "Guardando…" else "Guardar", { if (!saving) onSave(draft, keepImage) }, Modifier.weight(1f).testTag("captura-guardar-$i"), enabled = !saving)
            SubtleButton("Descartar", { if (!saving) onDiscard() }, Modifier.testTag("captura-descartar-$i"))
        }
    }
}
