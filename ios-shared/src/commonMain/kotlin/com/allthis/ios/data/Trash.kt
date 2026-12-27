package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * «Eliminados recientemente» (9-dic). Lo que se borra (nota, tarea, movimiento, producto de la compra, ficha, cita o cuenta atrás)
 * no se pierde: se guarda aquí, entero, para «Deshacer» al momento, agitar el iPhone o «Recuperar» desde Ajustes. Nunca se vacía
 * sola; solo «Borrar definitivamente» (con confirmación) lo quita de verdad.
 *
 * - [kind]: qué era ([TrashKind]); [json]: el elemento tal cual estaba; [section]: de qué sección; [label]: su título (para
 *   reconocerlo); [node]: nodo para el bloqueo por sección (lo protegido y cerrado no se enseña).
 * - La bóveda no pasa por aquí (tiene su propio borrado), ni los documentos con archivo.
 */
@Serializable
data class TrashedItem(
    val id: String,
    val kind: String,
    val json: String,
    val section: String,
    val label: String,
    val at: Long,
    val node: String = "",
    /** Era un dato de ejemplo («Añadir ejemplos»): «Eliminar ejemplos» también lo quita de aquí y la pantalla lo marca (9-dic). */
    val isDemo: Boolean = false,
)

object TrashKind {
    const val NOTE = "nota"
    const val TASK = "tarea"
    const val MOVEMENT = "movimiento"
    const val SHOP = "compra"
    const val REC = "registro"
    const val ENTRY = "cita"
    const val EVENT = "evento"
    const val PAGE = "pagina"
}

object DeletedItems {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** «Nota», «Tarea»… y si el nombre es femenino (para «borrada» o «borrado»). */
    private fun noun(kind: String): Pair<String, Boolean> = when (kind) {
        TrashKind.NOTE -> "Nota" to true
        TrashKind.TASK -> "Tarea" to true
        TrashKind.MOVEMENT -> "Movimiento" to false
        TrashKind.SHOP -> "Producto" to false
        TrashKind.REC -> "Ficha" to true
        TrashKind.ENTRY -> "Cita" to true
        TrashKind.EVENT -> "Cuenta atrás" to true
        TrashKind.PAGE -> "Página" to true
        else -> "Elemento" to false
    }

    fun what(kind: String): String = noun(kind).first

    /** «Nota borrada», «Movimiento borrado»… (la barra de «Deshacer»). */
    fun undoText(t: TrashedItem): String = noun(t.kind).let { (n, fem) -> "$n ${if (fem) "borrada" else "borrado"}" }

    /** «Nota recuperada», «Movimiento recuperado»… */
    fun restoredText(t: TrashedItem): String = noun(t.kind).let { (n, fem) -> "$n ${if (fem) "recuperada" else "recuperado"}" }

    /** Registros de salud: su título no se enseña nunca en la papelera (como en el buscador y el resumen). */
    fun isPrivate(t: TrashedItem): Boolean =
        t.kind == TrashKind.REC && runCatching { json.decodeFromString(Rec.serializer(), t.json) }.getOrNull()?.kind in DailySummary.sensitive

    /** Lo que se enseña de cada elemento: su título, salvo los de salud. */
    fun shownLabel(t: TrashedItem): String = if (isPrivate(t)) "Registro de salud" else t.label.ifBlank { "Sin título" }

    private fun <T> enc(s: KSerializer<T>, v: T) = json.encodeToString(s, v)

    /** Crea la entrada de la papelera de [id] (null si ya no está). Los datos de ejemplo llevan [TrashedItem.isDemo]. */
    internal fun entry(d: AppData, kind: String, id: String, now: Long, newId: String): TrashedItem? =
        build(d, kind, id, now, newId)?.let { t -> if (isDemoItem(d, kind, id)) t.copy(isDemo = true) else t }

    private fun isDemoItem(d: AppData, kind: String, id: String): Boolean = when (kind) {
        TrashKind.NOTE -> d.notes.any { it.id == id && it.isDemo }
        TrashKind.TASK -> d.tasks.any { it.id == id && it.isDemo }
        TrashKind.MOVEMENT -> d.movements.any { it.id == id && it.isDemo }
        TrashKind.SHOP -> d.shopping.any { it.id == id && it.isDemo }
        TrashKind.EVENT -> d.events.any { it.id == id && it.isDemo }
        else -> false
    }

    private fun build(d: AppData, kind: String, id: String, now: Long, newId: String): TrashedItem? = when (kind) {
        TrashKind.NOTE -> d.notes.firstOrNull { it.id == id }?.let { n ->
            TrashedItem(newId, kind, enc(Note.serializer(), n), "Notas", n.title.ifBlank { n.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(60) }, now, "mind.notes")
        }
        TrashKind.TASK -> d.tasks.firstOrNull { it.id == id }?.let { t -> TrashedItem(newId, kind, enc(TaskItem.serializer(), t), "Tareas", t.title, now, "agenda.reminders") }
        TrashKind.MOVEMENT -> d.movements.firstOrNull { it.id == id }?.let { m ->
            TrashedItem(newId, kind, enc(Movement.serializer(), m), "Finanzas",
                (if (m.income) "+" else "−") + Format.money(m.cents) + " · " + m.note.ifBlank { m.category }, now, "finance.main")
        }
        TrashKind.SHOP -> d.shopping.firstOrNull { it.id == id }?.let { s -> TrashedItem(newId, kind, enc(ShoppingItem.serializer(), s), "Lista de la compra", s.title, now, "shopping.list") }
        TrashKind.REC -> d.records.firstOrNull { it.id == id }?.let { r ->
            val node = NodeLock.nodeOfKind(r.kind).orEmpty()
            val section = RecordSpecs.byNode[node]?.title ?: RecordSpecs.kind(r.kind)?.tab ?: "Fichas"
            TrashedItem(newId, kind, enc(Rec.serializer(), r), section, r.title, now, node)
        }
        TrashKind.ENTRY -> d.calendar.firstOrNull { it.id == id }?.let { c -> TrashedItem(newId, kind, enc(CalendarEntry.serializer(), c), "Calendario", c.title, now, "agenda.calendar") }
        // Las de Familia (cumpleaños y acontecimientos enlazados) se ocultan con Familia protegida, como en el resto de la app.
        TrashKind.EVENT -> d.events.firstOrNull { it.id == id }?.let { e -> TrashedItem(newId, kind, enc(CountdownEvent.serializer(), e), "Cuentas atrás", e.title, now,
            if (e.familyKind.isNotBlank()) "family.people" else "agenda.countdown") }
        TrashKind.PAGE -> d.pages.firstOrNull { it.id == id }?.let { p -> TrashedItem(newId, kind, enc(OwnPage.serializer(), p), "Mis páginas", p.title, now, OwnNodes.PAGES) }
        else -> null
    }

    /** Quita [id] de su lista y lo guarda en la papelera (lo último borrado, primero). */
    internal fun remove(d: AppData, kind: String, id: String, item: TrashedItem): AppData {
        val base = when (kind) {
            TrashKind.NOTE -> d.copy(notes = d.notes.filterNot { it.id == id })
            TrashKind.TASK -> d.copy(tasks = d.tasks.filterNot { it.id == id })
            TrashKind.MOVEMENT -> d.copy(movements = d.movements.filterNot { it.id == id })
            TrashKind.SHOP -> d.copy(shopping = d.shopping.filterNot { it.id == id })
            TrashKind.REC -> d.copy(records = d.records.filterNot { it.id == id })
            TrashKind.ENTRY -> d.copy(calendar = d.calendar.filterNot { it.id == id })
            TrashKind.EVENT -> d.copy(events = d.events.filterNot { it.id == id })
            TrashKind.PAGE -> d.copy(pages = d.pages.filterNot { it.id == id })
            else -> d
        }
        return base.copy(trash = listOf(item) + base.trash)
    }

    /** Lleva varios a la papelera de una vez, sin escribir nada. Devuelve los datos y la entrada de cada uno (los que ya no están se saltan). */
    internal fun trashIn(d: AppData, kind: String, ids: Collection<String>, now: Long, newId: () -> String): Pair<AppData, Map<String, String>> {
        var out = d
        val entries = mutableMapOf<String, String>()
        for (id in ids) {
            val t = entry(out, kind, id, now, newId()) ?: continue
            out = remove(out, kind, id, t)
            entries[id] = t.id
        }
        return out to entries
    }

    /**
     * Devuelve [t] a su lista y lo quita de la papelera. Si ya hay uno con el mismo identificador (p. ej. traído de una copia),
     * no se duplica: solo sale de la papelera. Si el texto guardado no se entiende, no se toca nada (null).
     */
    internal fun restore(d: AppData, t: TrashedItem): AppData? {
        val rest = d.trash.filterNot { it.id == t.id }
        fun <T> back(list: List<T>, s: KSerializer<T>, id: (T) -> String): List<T>? {
            val v = runCatching { json.decodeFromString(s, t.json) }.getOrNull() ?: return null
            return if (list.any { id(it) == id(v) }) list else list + v
        }
        return when (t.kind) {
            TrashKind.NOTE -> back(d.notes, Note.serializer()) { it.id }?.let { d.copy(notes = it, trash = rest) }
            TrashKind.TASK -> back(d.tasks, TaskItem.serializer()) { it.id }?.let { d.copy(tasks = it, trash = rest) }
            TrashKind.MOVEMENT -> back(d.movements, Movement.serializer()) { it.id }?.let { d.copy(movements = it, trash = rest) }
            TrashKind.SHOP -> back(d.shopping, ShoppingItem.serializer()) { it.id }?.let { d.copy(shopping = it, trash = rest) }
            TrashKind.REC -> back(d.records, Rec.serializer()) { it.id }?.let { d.copy(records = it, trash = rest) }
            TrashKind.ENTRY -> back(d.calendar, CalendarEntry.serializer()) { it.id }?.let { d.copy(calendar = it, trash = rest) }
            TrashKind.EVENT -> back(d.events, CountdownEvent.serializer()) { it.id }?.let { d.copy(events = it, trash = rest) }
            TrashKind.PAGE -> back(d.pages, OwnPage.serializer()) { it.id }?.let { d.copy(pages = it, trash = rest) }
            else -> null
        }
    }

    /**
     * Foto de lo que está en la papelera: la de una cuenta atrás o la de un aparcamiento. Se queda en el iPhone (y va en la copia de
     * seguridad, [IPhoneBackup.filePaths]) hasta que se borra definitivamente.
     */
    internal fun photoOf(t: TrashedItem): String? = when (t.kind) {
        TrashKind.EVENT -> runCatching { json.decodeFromString(CountdownEvent.serializer(), t.json) }.getOrNull()?.photo
        TrashKind.REC -> runCatching { json.decodeFromString(Rec.serializer(), t.json) }.getOrNull()?.takeIf { it.kind in ParkingPhoto.kinds }?.let(ParkingPhoto::of)
        else -> null
    }?.takeIf { it.isNotBlank() }

    /** Fotos de todo lo que hay en la papelera (las lleva la copia de seguridad). */
    internal fun photoPaths(trash: List<TrashedItem>): List<String> = trash.mapNotNull(::photoOf)

    /**
     * Al restaurar una copia: si la foto de [t] no ha llegado a este iPhone ([here] da false), la entrada se queda sin foto (como las
     * cuentas atrás y los aparcamientos de las listas), para que «Recuperar» no traiga una referencia a un archivo que no existe.
     */
    internal fun withoutMissingPhoto(t: TrashedItem, here: (String) -> Boolean): TrashedItem {
        val p = photoOf(t) ?: return t
        if (here(p)) return t
        return when (t.kind) {
            TrashKind.EVENT -> runCatching { json.decodeFromString(CountdownEvent.serializer(), t.json) }.getOrNull()
                ?.let { t.copy(json = enc(CountdownEvent.serializer(), it.copy(photo = ""))) } ?: t
            TrashKind.REC -> runCatching { json.decodeFromString(Rec.serializer(), t.json) }.getOrNull()
                ?.let { t.copy(json = enc(Rec.serializer(), it.copy(extra = it.extra - ParkingPhoto.KEY))) } ?: t
            else -> t
        }
    }

    /** [t] con su página cambiada por [change]; lo que no es una página, o no se puede leer, se queda igual. */
    internal fun withPage(t: TrashedItem, change: (OwnPage) -> OwnPage): TrashedItem = if (t.kind != TrashKind.PAGE) t
        else runCatching { json.decodeFromString(OwnPage.serializer(), t.json) }.getOrNull()?.let { t.copy(json = enc(OwnPage.serializer(), change(it))) } ?: t

    /** Identificador del dato que guarda [t]; vacío si no se puede leer. */
    internal fun idOf(t: TrashedItem): String =
        runCatching { ((json.parseToJsonElement(t.json) as kotlinx.serialization.json.JsonObject)["id"] as kotlinx.serialization.json.JsonPrimitive).content }.getOrDefault("")

    /** «hace 5 min», «hoy a las 10:30», «ayer», «el 3 dic 2026». */
    fun whenText(at: Long, now: Long): String {
        val mins = (now - at) / 60_000
        val day = Format.dayOf(at)
        val today = Format.dayOf(now)
        return when {
            mins < 1 -> "ahora mismo"
            mins < 60 -> "hace $mins min"
            day == today -> "hoy a las ${Time.hhmm(at)}"
            Days.until(day, Days.parse(today)!!) == -1 -> "ayer a las ${Time.hhmm(at)}"
            else -> "el ${Format.date(day)}"
        }
    }
}

/** Lo que se puede deshacer, con su sección ([node]): si está protegida y cerrada, no se deshace hasta abrirla. */
internal sealed interface Undoable {
    val node: String
    /** Un elemento borrado: vuelve de la papelera. */
    data class Trashed(val id: String, override val node: String) : Undoable
    /** Varios borrados a la vez: vuelven los que sigan en la papelera. */
    class Bin(val ids: Set<String>, override val node: String) : Undoable
    /** Un cambio en varias tareas a la vez (ver [LotUndo]). */
    class Tasks(val lot: LotUndo<TaskItem>) : Undoable { override val node get() = "agenda.reminders" }
    /** Un cambio en varias notas a la vez. */
    class Notes(val lot: LotUndo<Note>) : Undoable { override val node get() = "mind.notes" }
    /** Un trozo quitado de una página ([page]); vuelve a su sitio ([at]) aunque después se haya escrito en ella. */
    class PageCut(val page: String, val block: PageBlock, val at: Int) : Undoable { override val node get() = OwnNodes.PAGES }
    /** Un cambio de estado en el tablero de una sección de registros ([node]: la suya). */
    class Recs(val lot: LotUndo<Rec>, override val node: String) : Undoable
    /** Un cambio en varios documentos a la vez (ver [DocLotUndo]). */
    class Docs(val lot: DocLotUndo) : Undoable { override val node get() = "files.documents" }
}

/**
 * Barra «Deshacer» (la pinta App.kt) y lo último que se puede deshacer en esta sesión (para agitar el iPhone).
 * Estado en un MutableStateFlow: se escribe desde el hilo principal (los delete* del [Store]) y la pantalla lo lee con collectAsState.
 */
internal object UndoCenter {
    /**
     * Lo que se enseña en la barra. [undo] null: solo dice algo («Nota recuperada»). [sticky]: no se va sola, porque un temporizador se la
     * llevaría antes de poder leerla, y solo sale donde se hizo (Tareas y el repaso, Documentos, Notas o el tablero de su sección) y en el buscador; al volver sigue ahí hasta deshacer o cerrarla.
     */
    data class Notice(val text: String, val undo: Undoable? = null, val sticky: Boolean = false, val seq: Long = 0)

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice
    /** Lo último que se puede deshacer en esta sesión (no se guarda: agitar no recupera algo de hace días). */
    var last: Undoable? = null
        private set
    /** La barra que se queda, mientras otra dice algo unos segundos. */
    private var held: Notice? = null
    private var seq = 0L

    /** Segundos que se enseña la barra que se va sola. */
    const val SECONDS = 8

    fun posted(t: TrashedItem, sticky: Boolean) =
        offer(Undoable.Trashed(t.id, t.node), if (sticky) "${DeletedItems.undoText(t)}: «${short(DeletedItems.shownLabel(t))}»" else DeletedItems.undoText(t), sticky)
    /** Un cambio en varios a la vez. */
    fun changed(u: Undoable, text: String, sticky: Boolean = true) = offer(u, text, sticky)
    fun restored(t: TrashedItem) { if ((last as? Undoable.Trashed)?.id == t.id) undone(DeletedItems.restoredText(t)) else say(DeletedItems.restoredText(t)) }
    /** Lo último ya está deshecho: un segundo toque o agitar no hacen nada más. */
    fun undone(text: String) { last = null; held = null; say(text) }
    /** Dice algo unos segundos, sin nada que deshacer. */
    fun tell(text: String) = say(text)
    /** Agitar sin nada que deshacer: se dice, sin tocar nada. */
    fun nothing() = undone("No hay nada que deshacer.")
    /** Se ha borrado definitivamente: ya no se puede ofrecer deshacerlo (los lotes se saltan solos lo que ya no está). */
    fun purged(id: String) { if ((last as? Undoable.Trashed)?.id == id) forget() }
    /** Lo último ya no se puede deshacer: se retira su barra sin decir nada. */
    fun forget() {
        last = null; held = null
        if (_notice.value?.undo != null) _notice.value = null
    }
    /** Agitar con la sección cerrada: no se toca nada y se puede deshacer al abrirla. */
    fun closed() = say("Abre la sección para deshacer.")
    /** Quita lo que se ve. Si era un aviso de paso, vuelve la barra que se queda. */
    fun dismiss() { if (_notice.value?.sticky == true) held = null; _notice.value = held }
    /** Al abrir una ventana nueva (y en las pruebas): empieza sin nada. */
    fun reset() { _notice.value = null; held = null; last = null }

    private fun offer(u: Undoable, text: String, sticky: Boolean) {
        last = u
        val n = Notice(text, u, sticky, ++seq)
        held = n.takeIf { sticky }
        _notice.value = n
    }
    private fun short(s: String) = if (s.length > 80) s.take(79).trimEnd() + "…" else s
    private fun say(text: String) { _notice.value = Notice(text, seq = ++seq) }
}

/**
 * Puente con Swift para el gesto de agitar el iPhone (iosApp/AllThis/Shake.swift llama a [shaken] desde `motionEnded`).
 * App.kt escucha [shakes] y deshace lo último de esta sesión ([undoLast]).
 */
object ShakeBridge {
    private val _shakes = MutableStateFlow(0)
    val shakes: StateFlow<Int> = _shakes
    fun shaken() { _shakes.value = _shakes.value + 1 }
}

// ── Operaciones del Store ──

/** Mueve a «Eliminados recientemente» y enseña la barra de «Deshacer». Devuelve lo guardado (null si ya no estaba). */
fun Store.moveToTrash(kind: String, id: String, sticky: Boolean = false): TrashedItem? {
    var saved: TrashedItem? = null
    update { d ->
        val t = DeletedItems.entry(d, kind, id, Store.now(), newKey()) ?: return@update d
        saved = t
        DeletedItems.remove(d, kind, id, t)
    }
    saved?.let { UndoCenter.posted(it, sticky) }
    return saved
}

/** Devuelve a su sitio lo que estaba en la papelera. false si ya no estaba, no se pudo leer o no se pudo guardar (no se cambia nada). */
fun Store.restoreTrashed(trashId: String): Boolean {
    val t = data.value.trash.firstOrNull { it.id == trashId } ?: return false
    // Familia (revisión del 10-dic): la cuenta atrás de un cumpleaños que ya tiene otra vuelve sin enlazar y sin avisos (nunca dos avisos).
    val back = DeletedItems.restore(data.value, Family.withoutBirthdayClash(data.value, t)) ?: return false
    // Familia (10-dic): al recuperar una persona vuelve también su cuenta atrás de cumpleaños, si se borró con ella.
    val all = Family.birthdayInTrash(back, t)?.let { DeletedItems.restore(back, it) } ?: back
    if (!commit { all }) return false
    UndoCenter.restored(t)
    dropStaleUndo()
    return true
}

/** Lo que hacen el botón «Deshacer» y agitar el iPhone. False si no se ha deshecho nada. */
internal fun Store.undo(u: Undoable): Boolean = when (u) {
    is Undoable.Trashed -> if (data.value.trash.none { it.id == u.id }) { UndoCenter.nothing(); false } else restoreTrashed(u.id)
    is Undoable.Tasks -> undoTasks(u)
    is Undoable.Docs -> undoDocs(u)
    is Undoable.Notes -> undoNotes(u)
    is Undoable.Recs -> undoRecs(u)
    is Undoable.PageCut -> undoPageCut(u)
    is Undoable.Bin -> {
        val back = data.value.trash.filter { it.id in u.ids }
        val next = back.asReversed().fold(data.value) { d, t -> DeletedItems.restore(d, t) ?: d }
        when {
            back.isEmpty() -> { UndoCenter.nothing(); false }
            !commit { next } -> false
            else -> { UndoCenter.undone(if (back.size == 1) "1 vuelve a la lista." else "${back.size} vuelven a la lista."); true }
        }
    }
}

/** Tras cambiar algo de uno en uno: si del último lote ya no queda nada que deshacer, se retira su barra, que diría algo que ya no es verdad. */
internal fun Store.dropStaleUndo() {
    val left = when (val u = UndoCenter.last) {
        is Undoable.Tasks -> u.lot.revert(data.value.tasks, data.value.trash).undone
        is Undoable.Docs -> u.lot.revert(data.value.docs).undone
        is Undoable.Bin -> data.value.trash.count { it.id in u.ids }
        is Undoable.Notes -> u.lot.revert(data.value.notes, data.value.trash).undone
        is Undoable.Recs -> u.lot.revert(data.value.records, data.value.trash).undone
        is Undoable.PageCut -> if (u.fits(data.value)) 1 else 0
        else -> return
    }
    if (left == 0) UndoCenter.forget()
}

/** Agitar el iPhone: deshace lo último de esta sesión, salvo que su sección esté protegida y cerrada ([locked]). */
internal fun Store.undoLast(locked: Set<String>): Boolean {
    val u = UndoCenter.last
    if (u == null) { UndoCenter.nothing(); return false }
    if (u.node in locked) { UndoCenter.closed(); return false }
    return undo(u)
}

/**
 * «Borrar definitivamente» (la pantalla lo confirma antes). La foto de una cuenta atrás o de un aparcamiento se borra entonces, si
 * nada más la usa (ni las listas, ni Documentos, ni otra entrada de la papelera: nada de lo que lleva la copia de seguridad).
 */
fun Store.purgeTrashed(trashId: String) {
    val t = data.value.trash.firstOrNull { it.id == trashId } ?: return
    val inner = DeletedItems.idOf(t)
    update { d -> Rules.forget(d.copy(trash = d.trash.filterNot { it.id == trashId }), inner) }
    UndoCenter.purged(trashId)
    dropStaleUndo()
    DeletedItems.photoOf(t)?.let { p ->
        if (p !in IPhoneBackup.filePaths(data.value) && flush()) runCatching { Device.delete(p) }
    }
}

/** Borra definitivamente todo lo de [ids] (la pantalla lo confirma antes). */
fun Store.purgeAllTrashed(ids: Collection<String>) = ids.toList().forEach { purgeTrashed(it) }
