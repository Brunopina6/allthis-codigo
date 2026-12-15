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
            else -> d
        }
        return base.copy(trash = listOf(item) + base.trash)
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

/**
 * Barra «Deshacer» (la pinta App.kt durante unos segundos) y lo último borrado en esta sesión (para agitar el iPhone).
 * Estado en un MutableStateFlow: se escribe desde el hilo principal (los delete* del [Store]) y la pantalla lo lee con collectAsState.
 */
object UndoCenter {
    /** Lo que se enseña en la barra, con un texto de resultado si ya se ha deshecho. */
    data class Notice(val item: TrashedItem, val text: String, val undone: Boolean = false, val seq: Long = 0)

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice
    /** Lo último borrado en esta sesión (no se guarda: agitar no recupera algo de hace días). */
    internal var lastId: String? = null
        private set
    private var seq = 0L

    /** Segundos que se enseña la barra. */
    const val SECONDS = 8

    internal fun posted(t: TrashedItem) { lastId = t.id; _notice.value = Notice(t, DeletedItems.undoText(t), seq = ++seq) }
    internal fun restored(t: TrashedItem) { if (lastId == t.id) lastId = null; _notice.value = Notice(t, DeletedItems.restoredText(t), undone = true, seq = ++seq) }
    /** Agitar sin nada que deshacer: se dice, sin tocar nada. */
    internal fun nothing() { _notice.value = Notice(TrashedItem("", "", "", "", "", 0), "No hay nada borrado que deshacer.", undone = true, seq = ++seq) }
    fun dismiss() { _notice.value = null }
    /** Solo para las pruebas: empieza sin nada. */
    fun reset() { _notice.value = null; lastId = null }
}

/**
 * Puente con Swift para el gesto de agitar el iPhone (iosApp/AllThis/Shake.swift llama a [shaken] desde `motionEnded`).
 * App.kt escucha [shakes] y recupera lo último borrado en esta sesión.
 */
object ShakeBridge {
    private val _shakes = MutableStateFlow(0)
    val shakes: StateFlow<Int> = _shakes
    fun shaken() { _shakes.value = _shakes.value + 1 }
}

// ── Operaciones del Store ──

/** Mueve a «Eliminados recientemente» y enseña la barra de «Deshacer». Devuelve lo guardado (null si ya no estaba). */
fun Store.moveToTrash(kind: String, id: String): TrashedItem? {
    var saved: TrashedItem? = null
    update { d ->
        val t = DeletedItems.entry(d, kind, id, Store.now(), newKey()) ?: return@update d
        saved = t
        DeletedItems.remove(d, kind, id, t)
    }
    saved?.let(UndoCenter::posted)
    return saved
}

/** Devuelve a su sitio lo que estaba en la papelera. false si ya no estaba o no se pudo leer (no se cambia nada). */
fun Store.restoreTrashed(trashId: String): Boolean {
    val t = data.value.trash.firstOrNull { it.id == trashId } ?: return false
    var ok = false
    // Familia (revisión del 10-dic): la cuenta atrás de un cumpleaños que ya tiene otra vuelve sin enlazar y sin avisos (nunca dos avisos).
    update { d -> DeletedItems.restore(d, Family.withoutBirthdayClash(d, t))?.also { ok = true } ?: d }
    // Familia (10-dic): al recuperar una persona vuelve también su cuenta atrás de cumpleaños, si se borró con ella.
    if (ok) Family.birthdayInTrash(data.value, t)?.let { c -> update { d -> DeletedItems.restore(d, c) ?: d } }
    if (ok) UndoCenter.restored(t)
    return ok
}

/** Agitar el iPhone: recupera lo último borrado en esta sesión (si sigue en la papelera). */
fun Store.undoLastDeletion(): Boolean {
    val id = UndoCenter.lastId
    if (id == null || data.value.trash.none { it.id == id }) { UndoCenter.nothing(); return false }
    return restoreTrashed(id)
}

/**
 * «Borrar definitivamente» (la pantalla lo confirma antes). La foto de una cuenta atrás o de un aparcamiento se borra entonces, si
 * nada más la usa (ni las listas, ni Documentos, ni otra entrada de la papelera: nada de lo que lleva la copia de seguridad).
 */
fun Store.purgeTrashed(trashId: String) {
    val t = data.value.trash.firstOrNull { it.id == trashId } ?: return
    update { d -> d.copy(trash = d.trash.filterNot { it.id == trashId }) }
    DeletedItems.photoOf(t)?.let { p ->
        if (p !in IPhoneBackup.filePaths(data.value) && flush()) runCatching { Device.delete(p) }
    }
}

/** Borra definitivamente todo lo de [ids] (la pantalla lo confirma antes). */
fun Store.purgeAllTrashed(ids: Collection<String>) = ids.toList().forEach { purgeTrashed(it) }
