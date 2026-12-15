package com.allthis.ios.data

/** En el ordenador no hay Recordatorios: las listas, los recordatorios y el permiso se fijan en las pruebas. */
actual object AppleReminders {
    var access = CalAccess.UNKNOWN
    var grantOnRequest = true
    /** Motivo para no pedir el permiso (como dentro de LiveContainer sin la clave); null = se puede pedir. */
    var blockedReason: String? = null
    val listsStored = mutableListOf(ReminderListInfo("l1", "Recordatorios"), ReminderListInfo("l2", "Compras"))
    val stored = mutableListOf<AppleReminder>()
    val completed = mutableListOf<String>()
    var requests = 0
    private var seq = 0

    /** Notas y fecha de creación de cada recordatorio (para los buzones), las notas vaciadas y quién escucha los cambios. */
    val notesOf = mutableMapOf<String, String>()
    val createdOf = mutableMapOf<String, Long>()
    val clearedNotes = mutableListOf<String>()
    private val changed = mutableListOf<() -> Unit>()
    /** En las pruebas: lo que dice ensureList si no puede crear la lista (como sin cuenta de Recordatorios). */
    var createFails: String? = null
    private var listSeq = 0
    /** En las pruebas: lo que dice complete si no puede guardar (como un conflicto de iCloud); null = funciona. */
    var completeFails: String? = null
    /** En las pruebas: pending no contesta hasta [flushPending] (como fetchReminders, que tarda), para ver revisiones solapadas. */
    var holdPending = false
    private val held = mutableListOf<() -> Unit>()

    /** Pruebas: contesta los pending retenidos, también los que se pidan al contestar. Devuelve cuántos. */
    fun flushPending(): Int {
        var n = 0
        while (held.isNotEmpty()) { val f = held.removeAt(0); n++; f() }
        return n
    }

    fun reset() {
        completeFails = null; holdPending = false; held.clear()
        notesOf.clear(); createdOf.clear(); clearedNotes.clear(); changed.clear(); createFails = null; listSeq = 0
        access = CalAccess.UNKNOWN; grantOnRequest = true; blockedReason = null; stored.clear(); completed.clear(); requests = 0; seq = 0
        listsStored.clear(); listsStored += listOf(ReminderListInfo("l1", "Recordatorios"), ReminderListInfo("l2", "Compras"))
    }

    actual fun status(): String = access
    actual fun blocked(): String? = blockedReason?.takeIf { access == CalAccess.UNKNOWN }

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        blocked()?.let { return onResult(false, it) }
        requests++
        if (access == CalAccess.UNKNOWN) access = if (grantOnRequest) CalAccess.GRANTED else CalAccess.DENIED
        onResult(access == CalAccess.GRANTED, if (access == CalAccess.GRANTED) null else RemindersText.explain(access))
    }

    actual fun lists(): List<ReminderListInfo> = if (access == CalAccess.GRANTED) listsStored.toList() else emptyList()

    actual fun incomplete(listIds: List<String>, onResult: (List<AppleReminder>, String?) -> Unit) {
        if (access != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(access))
        onResult(stored.filter { it.id !in completed && (listIds.isEmpty() || it.listId in listIds) }, null)
    }

    actual fun complete(id: String): String? {
        if (access != CalAccess.GRANTED) return RemindersText.explain(access)
        if (stored.none { it.id == id }) return "Ese recordatorio ya no está en Recordatorios."
        completed += id
        return null
    }

    actual fun add(listId: String?, title: String, due: String?, time: String?, notes: String): Pair<String?, String?> {
        if (access != CalAccess.GRANTED && access != CalAccess.WRITE_ONLY) return null to RemindersText.explain(access)
        val list = listsStored.firstOrNull { it.id == listId } ?: listsStored.first()
        val id = "r-${++seq}"
        stored += AppleReminder(id, title, due, time, list.title, list.id)
        notesOf[id] = notes; createdOf[id] = Store.now()
        return id to null
    }

    /** Pruebas: un recordatorio que ha dejado un atajo en [listId], con su hora de creación. */
    fun putInbox(listId: String, title: String, notes: String, createdAt: Long): String {
        val id = "r-${++seq}"
        stored += AppleReminder(id, title, null, null, listsStored.firstOrNull { it.id == listId }?.title.orEmpty(), listId)
        notesOf[id] = notes; createdOf[id] = createdAt
        return id
    }

    /** Pruebas: iCloud cambia el identificador de un recordatorio (mismo contenido y misma hora). */
    fun changeId(old: String): String {
        val r = stored.first { it.id == old }
        val id = "r-${++seq}"
        stored.remove(r); stored += r.copy(id = id)
        notesOf[id] = notesOf.remove(old).orEmpty(); createdOf[id] = createdOf.remove(old) ?: 0L
        return id
    }

    actual fun ensureList(name: String, knownId: String?, create: Boolean): Pair<ReminderListInfo?, String?> {
        if (access != CalAccess.GRANTED) return null to RemindersText.explain(access)
        listsStored.firstOrNull { it.id == knownId }?.let { return it to null }
        listsStored.firstOrNull { it.title == name }?.let { return it to null }
        if (!create) return null to "No está la lista «$name»."
        createFails?.let { return null to it }
        val l = ReminderListInfo("lista-${++listSeq}", name)
        listsStored += l
        return l to null
    }

    actual fun pending(listId: String, onResult: (List<InboxItem>, String?) -> Unit) {
        if (access != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(access))
        if (listsStored.none { it.id == listId }) return onResult(emptyList(), "La lista ya no está en Recordatorios.")
        val answer = { onResult(stored.filter { it.listId == listId && it.id !in completed }.map { InboxItem(it.id, it.title, notesOf[it.id].orEmpty(), createdOf[it.id] ?: 0L, listId) }, null) }
        if (holdPending) held += answer else answer()
    }

    actual fun completedSince(listId: String, since: Long, onResult: (List<InboxItem>, String?) -> Unit) {
        if (access != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(access))
        onResult(stored.filter { it.listId == listId && it.id in completed && (createdOf[it.id] ?: 0L) >= since }
            .map { InboxItem(it.id, it.title, notesOf[it.id].orEmpty(), createdOf[it.id] ?: 0L, listId) }, null)
    }

    actual fun complete(id: String, clearNotes: Boolean, title: String?): String? {
        completeFails?.let { return it }
        val err = complete(id)
        if (err == null && clearNotes) { notesOf[id] = ""; clearedNotes += id }
        if (err == null && title != null) stored.replaceAll { if (it.id == id) it.copy(title = title) else it }
        return err
    }

    /** Pruebas: el título que tiene ahora el recordatorio. */
    fun titleOf(id: String): String? = stored.firstOrNull { it.id == id }?.title

    actual fun onChanged(f: () -> Unit): () -> Unit { changed += f; return { changed.remove(f) } }
    /** Pruebas: Recordatorios ha cambiado (lo que hace EKEventStoreChangedNotification con la app abierta). */
    fun fireChanged() { changed.toList().forEach { it() } }
    val listening: Int get() = changed.size
}
