package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.datetime.toLocalDateTime
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Datos de la app en el iPhone: un JSON en la carpeta de la app que se guarda tras cada cambio. */
class Store(internal val fileName: String = FILE, private val appBuild: Int = runCatching { AppBuild.number() }.getOrDefault(0)) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Aviso para el usuario (datos ilegibles o que no se pudieron guardar). Nunca se borra nada. */
    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem
    val loadProblem: String? get() = _problem.value

    /**
     * Si el archivo existe pero no se pudo leer ni copiar, no se escribe encima: así nunca se pierden
     * los datos anteriores por guardar una lista vacía.
     */
    private var savingBlocked = false

    /** El archivo existía pero iOS no dejó leerlo (p. ej. AllThis arrancó en segundo plano con el iPhone bloqueado). */
    private var unreadable = false

    /** false mientras iOS no deje leer el archivo de datos: entonces no se sabe si el bloqueo con Face ID está activado ([AppLockGate]). */
    val readable: Boolean get() = !unreadable

    /**
     * 11-dic (hoja de ruta 0.14, punto 5): los datos los guardó una versión más nueva de AllThis ([DataVersion]). Se enseñan, pero no
     * se guarda nada encima hasta que la persona lo decida ([keepNewerAndContinue]).
     */
    private val _newerData = MutableStateFlow(false)
    /** Para la pantalla (Diagnóstico › Tus datos): cambia al pulsar «Usar los datos con esta versión». */
    val newerData: StateFlow<Boolean> = _newerData
    val isNewerData: Boolean get() = _newerData.value

    /** Ahora se guardan los cambios (no con datos que iOS no dejó leer, ilegibles sin copia aparte o de una versión más nueva). */
    internal val canSave: Boolean get() = !savingBlocked

    /** Día (AAAA-MM-DD) de la última copia diaria hecha o comprobada en esta sesión ([DailyCopies]). */
    private var dailyDay: String? = null

    /** El archivo de datos existe y se ha leído o escrito bien en esta sesión. */
    private var onDisk = false

    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data

    /**
     * Último permiso de avisos que ha dicho iOS (no se guarda; null hasta la primera consulta). Se consulta al abrir la app,
     * al volver del segundo plano y al abrir Ajustes: así el aviso rojo de Ajustes se va en cuanto se da el permiso en
     * Ajustes del iPhone, y los avisos se vuelven a programar (App.kt).
     */
    private val _notifyPermission = MutableStateFlow<NotifyPermission?>(null)
    val notifyPermission: StateFlow<NotifyPermission?> = _notifyPermission

    /** Pregunta a iOS qué permite ahora (sin pedir nada). Si deja avisar, los avisos se encienden solos ([autoReminders]). */
    fun checkNotifyPermission() = Notifier.permission { _notifyPermission.value = NotifyPermission(it); if (it == true) autoReminders() }

    private fun load(): AppData {
        val text = try {
            LocalFiles.read(fileName) ?: return AppData()
        } catch (e: Exception) {
            savingBlocked = true
            unreadable = true
            _problem.value = "No se pudieron abrir tus datos (¿iPhone bloqueado?). Cierra AllThis y vuelve a abrirla; no se ha borrado nada."
            return AppData()
        }
        // 11-dic: antes de abrirlos, que no sean de una versión más nueva (una IPA más vieja instalada encima). Si lo son, se enseñan
        // (lo que se pueda leer) pero no se guarda nada encima: la versión vieja perdería lo que no entiende. Ni copia «ilegible».
        val header = DataVersion.header(text)
        if (DataVersion.newer(header, appBuild)) {
            savingBlocked = true
            _newerData.value = true
            _problem.value = DataVersion.newerMessage(header, appBuild)
            runCatching { TechLog.event("datos", "version-nueva", "formato=${header.version} build=${header.build} app=$appBuild") }
            return runCatching { migrate(json.decodeFromString(AppData.serializer(), text)) }.getOrNull()
                ?: DataRescue.salvage(text)?.data?.let { migrate(it) } ?: AppData()
        }
        return try {
            migrate(json.decodeFromString(AppData.serializer(), text)).also { onDisk = true; takeDailyCopy(text) }
        } catch (e: Exception) {
            val copy = DataRescue.unreadableName(fileName, now())
            val copied = runCatching { LocalFiles.keepCopy(fileName, copy) }.isSuccess
            // Las copias diarias buenas de antes no se reemplazan por las de la app vacía hasta recuperar o decir que no hace falta.
            DailyCopies.pause(fileName, now())
            runCatching { TechLog.event("datos", "ilegible", if (copied) "copia=si" else "copia=no") }
            if (copied) {
                _problem.value = "No se pudieron leer los datos guardados. Se ha guardado una copia aparte y se empieza de cero. " +
                    "Para intentar recuperarlos: Ajustes › Diagnóstico › Tus datos › Recuperar datos."
            } else {
                savingBlocked = true
                _problem.value = "No se pudieron leer los datos guardados. No se guardará nada nuevo para no tocarlos."
            }
            AppData()
        }
    }

    /** Arreglos de datos de versiones anteriores al abrir. No borran nada. */
    private fun migrate(d: AppData): AppData {
        // Pasa a su campo lo que estaba en la nota sin duda (n.º de serie, hora de la cita, equipaje…). No borra nada.
        val fixed = d.records.map(RecordMigrations::apply)
        val withRecs = if (fixed == d.records) d else d.copy(records = fixed)
        // Notas traídas de Android antes de tener carpeta y etiquetas: «Carpeta: …» y «#…» al final pasan a su campo.
        val notes = withRecs.notes.map(NotesLogic::fromImportedBody)
        return if (notes == withRecs.notes) withRecs else withRecs.copy(notes = notes)
    }

    /** Copia diaria del archivo bueno que se acaba de leer o guardar ([DailyCopies]); una vez al día como mucho. Nunca falla. */
    private fun takeDailyCopy(text: String) {
        val today = runCatching { Format.today().toString() }.getOrNull() ?: return
        if (dailyDay == today) return
        DailyCopies.take(fileName, text, today, now())
        // Aunque no se haya hecho (ya había una de hoy, en pausa o iPhone bloqueado), no se vuelve a mirar hasta mañana.
        if (DailyCopies.readIndex(fileName) != null) dailyDay = today
    }

    /**
     * «Usar los datos con esta versión» (Diagnóstico › Tus datos): guarda aparte una copia del archivo tal cual lo dejó la versión
     * nueva y desde entonces guarda con normalidad. Lo que solo entiende la versión nueva no se ve aquí, pero sigue en esa copia
     * (se puede recuperar desde «Recuperar datos»). Si la copia no se puede guardar, no cambia nada.
     */
    fun keepNewerAndContinue(): String {
        if (!_newerData.value) return "Tus datos ya se guardan con normalidad."
        val copy = DataRescue.newerName(fileName, now())
        if (runCatching { LocalFiles.keepCopy(fileName, copy) }.isFailure)
            return "No se pudo guardar aparte la copia de los datos de la versión nueva. No se ha cambiado nada."
        _newerData.value = false
        savingBlocked = false
        _problem.value = null
        runCatching { TechLog.event("datos", "version-nueva-aceptada") }
        // Se guarda aunque no cambie nada: el archivo pasa a ser de esta versión.
        unsaved = true
        update { it }
        return "Hecho. Se ha guardado aparte una copia de tus datos tal como los dejó la versión nueva, por si vuelves a ella " +
            "(está en «Recuperar datos»). Desde ahora AllThis guarda tus cambios con normalidad."
    }

    /**
     * 10-dic: si iOS arrancó AllThis en segundo plano con el iPhone bloqueado (tarea en segundo plano, acción de Atajos, botón
     * de un aviso), el archivo no se pudo leer y el almacén quedó vacío y sin guardar. Al abrir la app o volver a primer plano
     * (ya desbloqueado) se vuelve a leer: si ahora se puede, se recuperan los datos y se vuelve a guardar con normalidad.
     * Lo cambiado en memoria mientras tanto no se había guardado (savingBlocked) y se descarta. Devuelve true si se recuperó.
     */
    fun retryIfUnreadable(): Boolean {
        if (!unreadable) return false
        unreadable = false
        savingBlocked = false
        _problem.value = null
        val fresh = load()
        if (unreadable) return false
        _data.value = fresh
        unsaved = false
        return true
    }

    fun update(change: (AppData) -> AppData) {
        val next = change(_data.value)
        // Nada ha cambiado y todo está ya en el archivo: no se vuelve a escribir entero.
        if (onDisk && !unsaved && next == _data.value) return
        _data.value = next
        unsaved = true
        write(next)
    }

    /**
     * Todo o nada: aplica el cambio solo si queda escrito en el archivo. Si no se puede, la memoria se queda como estaba y devuelve false.
     * Para lo que no se puede dar por hecho a medias (mover algo a la bóveda, borrar un documento).
     */
    fun commit(change: (AppData) -> AppData): Boolean {
        if (savingBlocked) return false
        val next = change(_data.value)
        if (write(next)) { _data.value = next; return true }
        // iOS puede fallar al final de la escritura: lo de memoria se vuelve a escribir en la próxima ocasión.
        unsaved = true
        return false
    }

    /** Hay cambios en memoria que todavía no están en el archivo. */
    private var unsaved = false

    /**
     * ¿Está en el archivo todo lo que hay en memoria? Si la última escritura falló (iPhone bloqueado, sin espacio), lo reintenta.
     * Quien vaya a deshacerse del original de un dato (completar un recordatorio del buzón, vaciar un archivo de una acción) tiene que
     * preguntarlo antes: [update] cambia la memoria aunque no se pueda escribir. False también si ahora no se puede guardar.
     */
    fun flush(): Boolean {
        if (savingBlocked) return false
        if (unsaved) write(_data.value)
        return !unsaved
    }

    private fun write(next: AppData): Boolean {
        if (savingBlocked) return false
        try {
            // Con la compilación delante ([DataVersion]): así una versión más vieja sabe que no debe guardar encima.
            val text = DataVersion.stamp(json.encodeToString(AppData.serializer(), next), appBuild)
            LocalFiles.write(fileName, text)
            unsaved = false
            onDisk = true
            if (_problem.value?.startsWith(SAVE_ERROR) == true) _problem.value = null
            runCatching { takeDailyCopy(text) }.onFailure { TechLog.event("datos", "copia-diaria", "fallo") }
            return true
        } catch (e: Exception) {
            // Sin cerrar la app: el cambio queda en pantalla y se reintenta en el próximo cambio o en [flush].
            _problem.value = "$SAVE_ERROR Comprueba que el iPhone tiene espacio libre."
            return false
        }
    }

    fun dismissProblem() { if (!savingBlocked) _problem.value = null }

    // Notas
    /** Guarda título y texto; con [meta], también color, carpeta, etiquetas y favorita (como en Android). */
    fun saveNote(id: String?, title: String, body: String, meta: NoteMeta? = null): String {
        val noteId = id ?: newId()
        update { d ->
            val t = now()
            fun Note.withMeta() = if (meta == null) this else copy(color = meta.color, folder = meta.folder.trim(), tags = NotesLogic.tags(meta.tags), favorite = meta.favorite,
                pinned = meta.pinned ?: pinned)
            if (d.notes.none { it.id == noteId }) d.copy(notes = d.notes + Note(noteId, title.trim(), body, createdAt = t, updatedAt = t).withMeta())
            else d.copy(notes = d.notes.map { if (it.id == noteId) it.copy(title = title.trim(), body = body, updatedAt = t).withMeta() else it })
        }
        dropStaleUndo()
        return noteId
    }
    fun togglePin(id: String) { update { d -> d.copy(notes = d.notes.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }) }; dropStaleUndo() }
    fun toggleNoteFav(id: String) { update { d -> d.copy(notes = d.notes.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }) }; dropStaleUndo() }
    /** Va a «Eliminados recientemente» (se puede deshacer o recuperar; ver [Trash]). */
    fun deleteNote(id: String) { moveToTrash(TrashKind.NOTE, id) }

    // Tareas
    fun addTask(title: String, due: String?, time: String? = null) = update { d -> d.copy(tasks = d.tasks + TaskItem(newId(), title.trim(), due, createdAt = now(), time = time?.takeIf { due != null })) }
    /** Marca o desmarca. Si se repite, avanza al siguiente ciclo y deja una copia hecha (ver [Tasks.toggle]). */
    fun toggleTask(id: String) {
        update { d -> d.copy(tasks = Tasks.toggleIn(d.tasks, id, Format.today(), now())) }
        dropStaleUndo()
    }
    /** [sticky]: la barra de «Deshacer» se queda hasta cerrarla (ver [UndoCenter]). */
    fun deleteTask(id: String, sticky: Boolean = false) { moveToTrash(TrashKind.TASK, id, sticky) }

    /**
     * Crea o edita una tarea completa. Si cambian la fecha, la hora o la repetición, se quita lo pospuesto; si cambian la fecha o
     * la repetición, la serie empieza en la nueva fecha.
     */
    fun saveTask(t: TaskItem): String {
        require(t.title.isNotBlank())
        val id = t.id.ifBlank { newId() }
        update { d ->
            val old = d.tasks.firstOrNull { it.id == id }
            val moved = old == null || old.due != t.due || old.time != t.time || old.repeat != t.repeat || old.every != t.every
            // La serie solo empieza de nuevo si cambian la fecha o la regla: ponerle una hora no mueve el ancla (si estaba en un
            // 31 recortado al 28-feb, la serie seguiría en los 28).
            val reanchor = old == null || old.due != t.due || old.repeat != t.repeat || old.every != t.every
            val clean = t.copy(
                id = id, title = t.title.trim(), notes = t.notes.trim(), createdAt = old?.createdAt ?: now(),
                every = t.every.coerceIn(1, 999), nagMax = t.nagMax.coerceIn(1, 10), priority = t.priority.coerceIn(0, 2),
                anchor = if (reanchor) t.due?.takeIf { Repeat.isOn(t.repeat) } else old?.anchor ?: t.due?.takeIf { Repeat.isOn(t.repeat) },
                snoozeUntil = if (moved) null else t.snoozeUntil,
                // Con otra fecha, las veces que se pospuso dejan de contar (era la propuesta de «Tareas atascadas»).
                snoozeCount = if (old != null && old.due != t.due) 0 else old?.snoozeCount ?: t.snoozeCount,
                repeat = if (t.due == null) Repeat.NONE else t.repeat,
            )
            if (old == null) d.copy(tasks = d.tasks + clean) else d.copy(tasks = d.tasks.map { if (it.id == id) clean else it })
        }
        return id
    }

    /** Pospone el aviso (10 min, 1 h o mañana) sin cambiar la fecha ni avanzar la repetición. */
    internal fun snoozeTask(id: String, s: Snooze, at: kotlinx.datetime.LocalDateTime = Format.nowLocal()) = update { d ->
        d.copy(tasks = d.tasks.map { if (it.id == id && !it.done) Tasks.snooze(it, s, at, d.reminderHour, d.snoozeMinutes) else it })
    }

    fun clearSnooze(id: String) = update { d -> d.copy(tasks = d.tasks.map { if (it.id == id) it.copy(snoozeUntil = null) else it }) }

    // Horas de descanso
    fun setQuiet(on: Boolean, from: Int, to: Int) = update { it.copy(quietOn = on, quietFrom = from.mod(24 * 60), quietTo = to.mod(24 * 60)) }

    // Finanzas
    fun addMovement(cents: Long, income: Boolean, category: String, note: String, date: String) = update { d ->
        d.copy(movements = d.movements + Movement(newId(), cents, income, category, note.trim(), date, now()))
    }
    fun deleteMovement(id: String) { moveToTrash(TrashKind.MOVEMENT, id) }

    fun saveEvent(id: String?, title: String, date: String) = update { d ->
        require(title.isNotBlank() && Format.parseDate(date) != null)
        val old = d.events.firstOrNull { it.id == id }
        // Al editar se conservan el inicio (progreso) y lo demás (hora, icono, avisos…). Si cambia la fecha, el historial de ciclos se
        // congela antes ([Countdowns.freeze], hueco 22).
        val event = old?.let { o -> (if (o.date != date) Countdowns.freeze(o, Format.nowLocal()) else o).copy(title = title.trim(), date = date) }
            ?: CountdownEvent(newId(), title.trim(), Format.today().toString(), date)
        d.copy(events = d.events.filterNot { it.id == event.id } + event)
    }
    /**
     * Va a «Eliminados recientemente» (9-dic). Su foto se queda en el iPhone hasta que se borra definitivamente desde la papelera
     * ([purgeTrashed]); antes se borraba al momento, como en Android, y no había forma de deshacerlo.
     */
    fun deleteEvent(id: String) { moveToTrash(TrashKind.EVENT, id) }

    /**
     * Crea o edita una cuenta atrás completa. Editar conserva el día de inicio ([CountdownEvent.start]) para no vaciar
     * la cápsula por accidente; solo una nueva empieza a contar hoy.
     */
    fun saveCountdown(e: CountdownEvent, now: kotlinx.datetime.LocalDateTime = Format.nowLocal()): String {
        require(e.title.isNotBlank() && Format.parseDate(e.date) != null)
        val id = e.id.ifBlank { newId() }
        update { d ->
            val old = d.events.firstOrNull { it.id == id }
            // Si cambia la regla (fecha, hora, repetición o intervalo), primero se congela el historial de ciclos con la regla de antes
            // (hueco 22, 10-dic): así la nueva no inventa ciclos pasados ni se pierden los que ya había.
            val frozen = old?.takeIf { Countdowns.ruleChanged(it, e) }?.let { Countdowns.freeze(it, now) }
            // Los ciclos guardados nunca se pierden al editar (el editor trae los de cuando se abrió).
            val base = e.copy(cycles = CycleImportFix.merge((frozen ?: old)?.cycles.orEmpty(), e.cycles), cyclesFrom = frozen?.cyclesFrom ?: e.cyclesFrom ?: old?.cyclesFrom)
            val clean = base.copy(
                id = id, title = e.title.trim(), note = e.note.trim(), start = e.start.takeIf { isoDate(it) != null } ?: old?.start ?: Format.today().toString(),
                time = HourMin.parse(e.time)?.let(HourMin::text), every = e.every.coerceIn(1, 999),
                alerts = e.alerts?.filter { Alerts.parse(it) != null }?.distinct(),
            )
            if (old == null) d.copy(events = d.events + clean) else d.copy(events = d.events.map { if (it.id == id) clean else it })
        }
        return id
    }

    fun togglePinEvent(id: String) = update { d -> d.copy(events = d.events.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }) }

    // Calendario
    fun saveEntry(c: CalendarEntry): String {
        require(c.title.isNotBlank() && Format.parseDate(c.date) != null)
        val id = c.id.ifBlank { newId() }
        update { d ->
            val old = d.calendar.firstOrNull { it.id == id }
            val clean = c.copy(id = id, uid = c.uid.ifBlank { "allthis-ios-$id" }, title = c.title.trim(), note = c.note.trim(), place = c.place.trim(),
                time = HourMin.parse(c.time)?.let(HourMin::text), endTime = HourMin.parse(c.endTime)?.let(HourMin::text),
                every = c.every.coerceIn(1, 999), createdAt = old?.createdAt ?: now())
            if (old == null) d.copy(calendar = d.calendar + clean) else d.copy(calendar = d.calendar.map { if (it.id == id) clean else it })
        }
        return id
    }

    fun deleteEntry(id: String) { moveToTrash(TrashKind.ENTRY, id) }

    /** Borra solo la ocurrencia del día [date] (AAAA-MM-DD) de una cita que se repite: se añade como excepción (EXDATE). */
    fun deleteOccurrence(id: String, date: String) = update { d ->
        require(isoDate(date) != null)
        d.copy(calendar = d.calendar.map { c -> if (c.id == id) c.copy(exdates = (c.exdates + date).distinct().sorted(), rdates = c.rdates - date) else c })
    }

    /** Calendario en .ics con todo lo que tiene fecha (tareas, cuentas atrás y citas), menos lo de las secciones [closed]. */
    @OptIn(ExperimentalTime::class)
    fun exportIcs(zone: kotlinx.datetime.TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault(), closed: Set<String> = emptySet()): String =
        Ics.write(Ics.fromData(NodeLock.mask(_data.value, closed)), zone, Clock.System.now().toLocalDateTime(kotlinx.datetime.TimeZone.UTC))

    /**
     * Importa un .ics sin borrar nada: los VEVENT pasan a citas y los VTODO a tareas. Lo que ya está (mismo UID y fecha)
     * no se repite. Devuelve el mensaje para la persona.
     */
    fun importIcs(text: String, zone: kotlinx.datetime.TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault()): String {
        if (!text.contains("BEGIN:VCALENDAR", ignoreCase = true)) return "Ese archivo no es un calendario (.ics). No se ha cambiado nada."
        val items = Ics.parse(text, zone)
        if (items.isEmpty()) return "El calendario no tiene eventos que se puedan leer. No se ha cambiado nada."
        if (!canSave) return CANNOT_IMPORT
        var added = 0
        var dup = 0
        update { d ->
            val keys = Ics.existingKeys(d).toMutableSet()
            val entries = mutableListOf<CalendarEntry>()
            val tasks = mutableListOf<TaskItem>()
            items.forEach { it ->
                if (!keys.add(Ics.key(it.uid, it.start.toString()))) { dup++; return@forEach }
                val id = newId()
                if (it.todo) tasks += TaskItem(id, it.summary, it.start.toString(), done = it.completed, createdAt = now(), doneAt = if (it.completed) now() else null,
                    time = it.startTime?.let(HourMin::text), notes = it.description, repeat = it.repeat, every = it.every, anchor = it.start.toString().takeIf { _ -> Repeat.isOn(it.repeat) })
                else entries += CalendarEntry(id, it.uid, it.summary, it.start.toString(), it.startTime?.let(HourMin::text), it.end?.toString(), it.endTime?.let(HourMin::text),
                    it.repeat, it.every, it.until?.toString(), it.description, it.location, createdAt = now(),
                    rule = it.rule, exdates = it.exdates.map { d -> d.toString() }, rdates = it.rdates.map { d -> d.toString() })
                added++
            }
            d.copy(calendar = d.calendar + entries, tasks = d.tasks + tasks)
        }
        val simplified = items.count { it.simplified }
        return savedOr(buildString {
            append(if (added == 0) "Ya estaba todo: no se ha añadido nada." else "Importado: $added elemento${if (added == 1) "" else "s"} del calendario.")
            if (dup > 0) append(" $dup ya estaba${if (dup == 1) "" else "n"}.")
            if (simplified > 0) append(" $simplified repetici${if (simplified == 1) "ón tiene" else "ones tienen"} partes que no se usan para calcular las fechas (por horas, por número de semana…); en las citas se conservan al exportar.")
            append(" No se ha borrado nada.")
        })
    }
    fun addShopping(title: String, quantity: String) = update { d ->
        require(title.isNotBlank())
        d.copy(shopping = d.shopping + ShoppingItem(newId(), title.trim(), quantity.trim()))
    }
    fun toggleShopping(id: String) = update { d -> d.copy(shopping = d.shopping.map { if (it.id == id) it.copy(done = !it.done) else it }) }
    fun deleteShopping(id: String) { moveToTrash(TrashKind.SHOP, id) }

    // Registros
    fun saveRec(r: Rec): String {
        val rec = if (r.id.isBlank()) r.copy(id = newId(), createdAt = now()) else r
        update { d ->
            val prev = d.records.firstOrNull { it.id == rec.id }
            // Gestiones: «Creada» y los cambios de estado quedan en su historial (como Android);
            // y, al pasar a un estado de espera, «Presentada o esperando desde» se rellena sola.
            // Pedidos: fecha de entrega al recibirlo y plazos calculados como en Android (revisión de compras, 8-dic).
            val saved = RecordBoard.saved(prev, rec, Format.today())
            if (prev != null) d.copy(records = d.records.map { if (it.id == saved.id) saved else it }) else d.copy(records = d.records + saved)
        }
        dropStaleUndo()
        return rec.id
    }
    fun deleteRec(id: String) { moveToTrash(TrashKind.REC, id) }
    /** Acción rápida («Regada hoy», «Hecho hoy»…): fecha de hoy y al historial; otra vez el mismo día la deshace. */
    fun recAction(id: String) = update { d ->
        val today = Format.today().toString()
        d.copy(records = d.records.map { r ->
            // Inventario con mantenimientos: se apunta hoy el más urgente (o se deshace lo de hoy).
            val maint = if (r.id == id && r.kind == "inventory") InventoryMaint.quickToggle(r, Format.today()) else null
            if (r.id != id) r
            else if (maint != null) maint
            // Medicación: la fecha es «Desde» (el inicio del tratamiento, que usa la etiqueta); la toma solo va al historial.
            else if (r.kind == "med") r.copy(history = if (today in r.history) r.history - today else r.history + today)
            // Al deshacer, los pasos marcados hoy de una rutina también se desmarcan.
            else if (today in r.history) r.copy(history = r.history - today, date = r.history.filter { it != today }.maxOrNull() ?: r.date.takeIf { it != today },
                extra = if (r.x(RoutineSteps.DONE).startsWith("$today:")) r.extra - RoutineSteps.DONE else r.extra)
            else r.copy(history = r.history + today, date = today)
        })
    }
    fun toggleRecDone(id: String) = update { d -> d.copy(records = d.records.map {
        // Un producto que vuelve a la despensa deja de estar «gastado» o «tirado».
        if (it.id == id) it.copy(done = !it.done, doneAt = if (it.done) null else Format.today().toString(), extra = if (it.done && it.kind == "pantry") it.extra - PantryEnd.KEY else it.extra) else it
    }) }.also { dropStaleUndo() }

    // Fichaje
    fun clockIn() = update { d -> if (d.clock.any { it.end == null }) d else d.copy(clock = d.clock + ClockEntry(newId(), now())) }
    /** Ficha la salida; si había una pausa abierta ([ClockEntry.pauseFrom]), la cierra y suma sus minutos. */
    fun clockOut() = update { d ->
        val n = now()
        d.copy(clock = d.clock.map { e ->
            if (e.end != null) e else e.copy(end = n, pauseFrom = null, pauseMinutes = e.pauseMinutes + (e.pauseFrom?.let { ((n - it) / 60_000).toInt().coerceAtLeast(0) } ?: 0))
        })
    }
    fun saveClock(e: ClockEntry) = update { d -> if (d.clock.any { it.id == e.id }) d.copy(clock = d.clock.map { if (it.id == e.id) e else it }) else d.copy(clock = d.clock + e.copy(id = newId())) }
    fun deleteClock(id: String) = update { d -> d.copy(clock = d.clock.filterNot { it.id == id }) }
    fun setWeeklyHours(h: Double) = update { it.copy(weeklyHours = h) }

    // Temporizadores
    fun addTimer(label: String, seconds: Int, start: Boolean = true): String {
        require(seconds > 0)
        val t = TimerItem(newId(), label.trim().ifBlank { Time.clock(seconds * 1000L) }, seconds)
        update { d -> d.copy(timers = d.timers + if (start) t.copy(endsAt = now() + seconds * 1000L) else t) }
        return t.id
    }
    private fun timer(id: String, f: (TimerItem, Long) -> TimerItem) = update { d -> val n = now(); d.copy(timers = d.timers.map { if (it.id == id) f(it, n) else it }) }
    fun startTimer(id: String) = timer(id) { t, n -> if (t.running) t else t.copy(endsAt = n + (if (t.leftMs > 0) t.leftMs else t.totalSec * 1000L)) }
    fun pauseTimer(id: String) = timer(id) { t, n -> if (!t.running) t else t.copy(endsAt = null, leftMs = t.left(n)) }
    fun resetTimer(id: String) = timer(id) { t, _ -> t.copy(endsAt = null, leftMs = t.totalSec * 1000L) }
    fun plusMinute(id: String) = timer(id) { t, n -> if (t.running) t.copy(endsAt = maxOf(t.endsAt!!, n) + 60_000) else t.copy(leftMs = t.leftMs + 60_000) }
    fun deleteTimer(id: String) = update { d -> d.copy(timers = d.timers.filterNot { it.id == id }) }
    /** Pomodoro como en Android: empieza por la concentración de la ronda 1. */
    fun addPomodoro(label: String, work: Int, brk: Int, long: Int, rounds: Int, start: Boolean = true): String {
        require(Pomodoro.valid(work, brk, long, rounds))
        val t = TimerItem(newId(), label.trim().ifBlank { "Pomodoro" }, work * 60, kind = "pomodoro", workMin = work, breakMin = brk, longBreakMin = long, rounds = rounds)
        update { d -> d.copy(timers = d.timers + if (start) t.copy(endsAt = now() + work * 60_000L) else t) }
        return t.id
    }
    /** Cambiar nombre y duración (o plan del pomodoro) de un temporizador parado, como «Editar» en Android. */
    fun editTimer(id: String, label: String, seconds: Int, work: Int = 25, brk: Int = 5, long: Int = 15, rounds: Int = 4) = timer(id) { t, _ ->
        if (t.pomodoro) {
            if (!Pomodoro.valid(work, brk, long, rounds)) t
            // Solo el nombre: lo que esté contando sigue.
            else if (work == t.workMin && brk == t.breakMin && long == t.longBreakMin && rounds == t.rounds) t.copy(label = label.trim().ifBlank { "Pomodoro" })
            else t.copy(label = label.trim().ifBlank { "Pomodoro" }, workMin = work, breakMin = brk, longBreakMin = long, rounds = rounds, phase = Pomodoro.WORK, round = 1,
                totalSec = work * 60, endsAt = null, leftMs = work * 60_000L)
        } else if (seconds !in 1..TimerMath.MAX_SECONDS) t
        else if (seconds == t.totalSec) t.copy(label = label.trim().ifBlank { Time.clock(seconds * 1000L) })
        else t.copy(label = label.trim().ifBlank { Time.clock(seconds * 1000L) }, totalSec = seconds, endsAt = null, leftMs = seconds * 1000L)
    }
    /** Pomodoro: pasar a la fase siguiente y ponerla en marcha. */
    fun nextPhase(id: String) = timer(id) { t, n ->
        if (!t.pomodoro) t else {
            val (p, r) = Pomodoro.next(t.phase, t.round, t.rounds)
            val secs = Pomodoro.minutes(t, p) * 60
            t.copy(phase = p, round = r, totalSec = secs, endsAt = n + secs * 1000L, leftMs = secs * 1000L)
        }
    }
    /** Pomodoro: «Terminar» vuelve a la concentración de la ronda 1, parado. */
    fun resetPomodoro(id: String) = timer(id) { t, _ -> if (!t.pomodoro) t else t.copy(phase = Pomodoro.WORK, round = 1, totalSec = t.workMin * 60, endsAt = null, leftMs = t.workMin * 60_000L) }

    // IPTV
    fun addPlaylist(name: String, channels: List<Channel>, epg: List<String> = emptyList()): String {
        require(channels.isNotEmpty())
        val id = newId()
        update { d -> d.copy(playlists = d.playlists + Playlist(id, name.trim().ifBlank { "Lista ${d.playlists.size + 1}" }, channels, now(), epg = epg)) }
        return id
    }
    fun deletePlaylist(id: String) = update { d -> d.copy(playlists = d.playlists.filterNot { it.id == id }) }
    fun toggleChannelFav(playlistId: String, url: String) = update { d ->
        d.copy(playlists = d.playlists.map { p -> if (p.id != playlistId) p else p.copy(channels = p.channels.map { if (it.url == url) it.copy(favorite = !it.favorite) else it }) })
    }

    /** Guardar el resultado de una comprobación y apuntarlo en el historial del canal (las [IptvHistory.max] últimas, como Android). */
    fun setChannelCheck(playlistId: String, url: String, state: String, latencyMs: Long) = update { d ->
        val n = now()
        d.copy(playlists = d.playlists.map { p -> if (p.id != playlistId) p else p.copy(checkedAt = n, channels = p.channels.map { if (it.url == url) IptvHistory.record(it, ChannelCheck(n, state, latencyMs)) else it }) })
    }
    fun setPlaylistLocal(playlistId: String, on: Boolean) = update { d -> d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(localNetwork = on) else it }) }
    fun renamePlaylist(playlistId: String, name: String) = update { d -> d.copy(playlists = d.playlists.map { if (it.id == playlistId && name.isNotBlank()) it.copy(name = name.trim()) else it }) }

    // File Finder
    fun toggleFinderFav(repo: String) = update { d -> d.copy(finderFavs = if (repo in d.finderFavs) d.finderFavs - repo else d.finderFavs + repo) }
    /** Búsquedas recientes como Android: sin repetir aunque cambien mayúsculas, hasta 50. */
    fun addFinderSearch(q: String) = update { d -> val t = q.trim(); if (t.isBlank() || QrInfo.hasLogin(t)) d else d.copy(finderHistory = (listOf(t) + d.finderHistory.filter { !it.equals(t, ignoreCase = true) }).take(50)) }
    fun clearFinderSearches() = update { it.copy(finderHistory = emptyList()) }
    fun addCleanRecord(r: CleanRecord) = update { it.copy(cleanHistory = CleanHistory.add(it.cleanHistory, r)) }
    fun clearCleanHistory() = update { it.copy(cleanHistory = emptyList()) }

    // Códigos QR
    fun addQr(text: String, origin: String, label: String = "") = update { d ->
        val old = d.qr.firstOrNull { it.text == text }
        d.copy(qr = listOf(QrItem(old?.id ?: newId(), text, origin, now(), old?.favorite ?: false, label.trim().take(60).ifBlank { old?.label.orEmpty() }, old?.format.orEmpty())) +
            d.qr.filter { it.text != text }.take(199))
    }
    fun renameQr(id: String, label: String) = update { d -> d.copy(qr = d.qr.map { if (it.id == id) it.copy(label = label.trim().take(60)) else it }) }
    /** Vaciar el historial como en Android: los favoritos se quedan. Devuelve cuántos se borran. */
    fun clearQrHistory(): Int { val n = data.value.qr.count { !it.favorite }; update { d -> d.copy(qr = d.qr.filter { it.favorite }) }; return n }
    fun toggleQrFav(id: String) = update { d -> d.copy(qr = d.qr.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }) }
    fun deleteQr(id: String) = update { d -> d.copy(qr = d.qr.filterNot { it.id == id }) }

    // Archivos (grabadora, escáner, PDF)
    fun addFile(f: StoredFile): String { val id = f.id.ifBlank { newId() }; update { d -> d.copy(files = listOf(f.copy(id = id)) + d.files) }; return id }
    fun renameFile(id: String, name: String) = update { d -> d.copy(files = d.files.map { if (it.id == id && name.isNotBlank()) it.copy(name = name.trim()) else it }) }
    fun setFileText(id: String, text: String) = update { d -> d.copy(files = d.files.map { if (it.id == id) it.copy(text = text) else it }) }
    fun deleteFile(id: String) {
        // Si un documento (traído de Android) usa el mismo archivo, el archivo se queda: solo se quita de esta lista.
        val path = data.value.files.firstOrNull { it.id == id }?.path
        update { d -> d.copy(files = d.files.filterNot { it.id == id }) }
        if (path != null && data.value.docs.none { it.path == path } && data.value.files.none { it.path == path } && flush()) runCatching { Device.delete(path) }
    }
    fun newFileName(prefix: String, ext: String) = "$prefix/${newId()}.$ext"

    // Lugares y bloqueo
    fun savePlace(p: Place): String { val id = p.id.ifBlank { newId() }; update { d -> val q = p.copy(id = id); d.copy(places = if (d.places.any { it.id == id }) d.places.map { if (it.id == id) q else it } else d.places + q) }; return id }
    fun deletePlace(id: String) = update { d -> d.copy(places = d.places.filterNot { it.id == id }) }
    fun setLock(on: Boolean) = update { it.copy(lockOn = on) }

    // Resumen diario
    fun setDaily(on: Boolean) = update { it.copy(dailyOn = on) }
    fun setDailyHour(h: Int) = update { it.copy(dailyHour = h.coerceIn(0, 23)) }
    fun setMorningTime(h: Int, m: Int) = update { it.copy(dailyHour = h.coerceIn(0, 23), dailyMinute = m.coerceIn(0, 59)) }
    fun setEvening(on: Boolean) = update { it.copy(eveningOn = on) }
    fun setEveningTime(h: Int, m: Int) = update { it.copy(eveningHour = h.coerceIn(0, 23), eveningMinute = m.coerceIn(0, 59)) }
    fun setSummarySection(name: String, on: Boolean) = update { d ->
        d.copy(summaryOff = if (on) d.summaryOff - name else (d.summaryOff + name).distinct())
    }

    fun setTheme(key: String) = update { it.copy(themeKey = key) }
    fun setSpacesColumns(n: Int) = update { it.copy(spacesColumns = n.coerceIn(1, 3)) }
    fun setLogo(logo: Int) = update { it.copy(logo = AppLogo.normalized(logo)) }
    fun setReminders(on: Boolean) = update { it.copy(remindersOn = on).chose("avisos", on) }
    fun setReminderHour(hour: Int) = update { it.copy(reminderHour = hour.coerceIn(0, 23)) }

    // Copia de seguridad
    /** Copia general (también la de Google Drive): la bóveda no va aquí; tiene su propia copia con contraseña ([Vault.exportBytes]). */
    fun exportJson(): String = json.encodeToString(AppData.serializer(), _data.value.copy(vault = emptyList(), vaultCheck = ""))

    /**
     * Importa una copia sin borrar nada: añade solo lo que aún no está (por identificador).
     * Devuelve el mensaje para la persona.
     */
    fun importJson(text: String): String = restoreIPhone(text)

    /** La última restauración o importación entró entera y quedó guardada. Si no, su copia hace falta para repetirla. */
    var lastImportWhole = false
        private set

    /** [message] tras importar, avisando delante si no ha quedado escrito en el archivo. Repetir la importación no duplica nada. */
    internal fun savedOr(message: String, whole: Boolean = true): String =
        if (flush().also { lastImportWhole = it && whole }) message else "Ojo: no se ha podido guardar. Libera espacio y vuelve a intentarlo sin cerrar AllThis. $message"

    /**
     * Restaura una copia del iPhone (JSON suelto o la completa de [IPhoneBackup], ya comprobada) sin borrar nada:
     * 1) guarda sus archivos que aún no estén aquí (nunca sobrescribe uno que ya exista);
     * 2) solo anota los archivos, documentos, fotos y descargas cuyo archivo está ya en este iPhone;
     * 3) añade lo que falta con [mergeIn] y [BackupMerge] (ajustes solo si aquí siguen como vienen de fábrica);
     * 4) si algo cambió, guarda cómo estaba todo antes para «Deshacer la última restauración».
     * La bóveda nunca va en la copia general. Devuelve el mensaje para la persona.
     */
    fun restoreIPhone(text: String, files: Map<String, ByteArray> = emptyMap(), preSaved: Set<String> = emptySet(), preLost: Int = 0): String {
        lastImportWhole = false
        val other = try { json.decodeFromString(AppData.serializer(), text) } catch (e: Exception) { return "Ese archivo no es una copia de AllThis para iPhone. No se ha cambiado nada." }
        if (!canSave) return CANNOT_IMPORT
        val before = _data.value
        val snapshot = json.encodeToString(AppData.serializer(), before)
        // [preSaved]/[preLost]: archivos que ya guardó la restauración por bloques (BlockRestore, 10-dic) antes de llegar aquí.
        val available = HashSet<String>(preSaved)
        var lost = preLost
        for ((path, bytes) in files) {
            if (!IPhoneBackup.safePath(path)) { lost++; continue }
            val ok = runCatching { FileIo.exists(path) || Device.writeBytes(path, bytes) }.getOrDefault(false)
            if (ok) available += path else lost++
        }
        fun here(p: String) = p in available || IPhoneBackup.safePath(p) && runCatching { FileIo.exists(p) }.getOrDefault(false)
        val located = Relations.withDocsOf(before, other)
        val filtered = located.copy(
            vault = emptyList(), vaultCheck = "",
            files = other.files.filter { here(it.path) },
            docs = other.docs.filter { Docs.isLink(it) || here(it.path) },
            events = other.events.map { e -> if (e.photo.isBlank() || here(e.photo)) e else e.copy(photo = "") },
            avatarPath = other.avatarPath.takeIf { it.isBlank() || here(it) }.orEmpty(),
            // Foto del aparcamiento (y de las personas de Familia): si su archivo no llegó, se trae igual, sin foto.
            records = other.records.map { r -> ParkingPhoto.of(r).let { p -> if (r.kind !in ParkingPhoto.kinds || p.isBlank() || here(p)) r else r.copy(extra = r.extra - ParkingPhoto.KEY) } },
            finderDownloads = other.finderDownloads.filter { here(it.path) },
            // 9-dic: lo de «Eliminados recientemente» con foto (cuenta atrás, aparcamiento) también: sin su archivo, se trae sin foto.
            trash = located.trash.map { t -> DeletedItems.withoutMissingPhoto(t, ::here) },
        )
        val added = mergeIn(filtered)
        val photos = fillPhotos(filtered)
        val rest = BackupMerge.fill(_data.value, filtered)
        val settled = Rules.arrived(before, rest.data, other)
        val sleeping = settled.ownRules.count { r -> r.fromBackup && before.ownRules.none { it.id == r.id } }
        if (settled != _data.value) update { settled }
        val items = added + rest.items
        val undo = _data.value != before && runCatching { LocalFiles.write(undoFile, snapshot) }.isSuccess
        val trashed = rest.trashed
        val pl = if (trashed == 1) "" else "s"
        val trashText = "$trashed elemento$pl borrado$pl en «Eliminados recientemente» (por si quieres recuperarlo$pl)"
        val trashTail = if (trashed == 0) "" else " Además, $trashText."
        val head = when {
            items == 0 && rest.settings == 0 && trashed == 0 && photos > 0 -> "No había elementos nuevos."
            items == 0 && rest.settings == 0 && trashed == 0 -> "La copia no tenía nada nuevo: ya estaba todo."
            items == 0 && rest.settings == 0 -> "Importado: $trashText. No se ha borrado nada."
            items == 0 -> "Importado${if (rest.settings == 1) "" else "s"} ${rest.settings} ajuste${if (rest.settings == 1) "" else "s"} que aquí seguía${if (rest.settings == 1) "" else "n"} como de fábrica. No se ha borrado nada."
            else -> "Importado: $items elemento${if (items == 1) "" else "s"} nuevo${if (items == 1) "" else "s"}. No se ha borrado nada." +
                if (rest.settings > 0) " También ${rest.settings} ajuste${if (rest.settings == 1) "" else "s"} que aquí seguía${if (rest.settings == 1) "" else "n"} como de fábrica." else ""
        }
        val rulesTail = if (sleeping == 0) "" else if (sleeping == 1) " 1 regla llega apagada: enciéndela en Automatizaciones › Reglas si la quieres." else " $sleeping reglas llegan apagadas: enciéndelas en Automatizaciones › Reglas si las quieres."
        return savedOr(head + rulesTail + (if (items == 0 && rest.settings == 0) "" else trashTail) + photosText(photos) + (if (lost > 0) " $lost archivo${if (lost == 1) "" else "s"} no se pudo guardar." else "") +
            (if (_data.value != before && !undo) " (No se pudo guardar el estado anterior para deshacer.)" else ""), whole = lost == 0)
    }

    /**
     * Aplica [clean] a las copias internas que hace la propia app (diarias y la de deshacer una restauración). Devuelve cuántas quedan
     * sin limpiar: ilegibles o de una versión más nueva, que no se tocan.
     */
    internal fun scrubCopies(clean: (AppData) -> AppData): Int {
        var left = LocalFiles.names("$fileName.").count { DataRescue.unreadableTag in it || DataRescue.newerTag in it }
        for (name in (1..DailyCopies.keep).map { DailyCopies.copyName(fileName, it) } + undoFile) {
            val text = try { LocalFiles.read(name) } catch (e: Exception) { left++; continue }
            if (text.isNullOrBlank()) continue
            val h = DataVersion.header(text)
            val old = if (DataVersion.newer(h, appBuild)) null else runCatching { json.decodeFromString(AppData.serializer(), text) }.getOrNull()
            if (old == null || runCatching { LocalFiles.write(name, DataVersion.stamp(json.encodeToString(AppData.serializer(), clean(old)), h.build)) }.isFailure) left++
        }
        return left
    }

    /** Estado de antes de la última restauración (para deshacerla). */
    private val undoFile get() = "$fileName.antes-de-restaurar"

    fun canUndoRestore(): Boolean = runCatching { !LocalFiles.read(undoFile).isNullOrBlank() }.getOrDefault(false)

    /**
     * Vuelve a los datos de justo antes de la última restauración (lo de Android «Deshacer la última restauración»). Lo cambiado
     * después de restaurar también se pierde: la pantalla lo pide confirmar. La bóveda se queda como está. Los archivos guardados
     * al restaurar no se borran.
     */
    fun undoRestore(): String {
        val text = runCatching { LocalFiles.read(undoFile) }.getOrNull()
        if (text.isNullOrBlank()) return "No hay ninguna restauración que deshacer."
        val old = runCatching { json.decodeFromString(AppData.serializer(), text) }.getOrNull() ?: return "No se pudo leer el estado anterior. No se ha cambiado nada."
        // Lo de este iPhone (bóveda y datos del chequeo de seguridad) no viene de ninguna copia: se queda como está.
        update { cur -> old.copy(vault = cur.vault, vaultCheck = cur.vaultCheck, failedUnlocks = cur.failedUnlocks, lastVaultOpenAt = cur.lastVaultOpenAt, lcLaunchUrl = cur.lcLaunchUrl,
            // Deshacer no quita protecciones: el bloqueo y los módulos con Face ID siguen como están ahora.
            lockOn = cur.lockOn, lockAfterSeconds = cur.lockAfterSeconds, lockedNodes = (cur.lockedNodes + old.lockedNodes).distinct()) }
        if (!flush()) return "AllThis no ha podido guardar el cambio. La copia para deshacer sigue ahí: vuelve a intentarlo."
        runCatching { LocalFiles.write(undoFile, "") }
        return "Restauración deshecha: has vuelto a los datos de antes."
    }

    /** Anota que se acaba de preparar una copia (para el recordatorio). */
    fun markBackup(at: Long = now()) = update { it.copy(backupLastAt = at) }
    fun setBackupRemindDays(days: Int) = update { it.copy(backupRemindDays = days.coerceIn(0, 365)) }

    /**
     * Añade los datos de una copia de Android ya leída ([AndroidImport.read]): primero guarda sus archivos en la carpeta de la app y
     * solo anota los que se han guardado bien. Importarla otra vez no duplica nada.
     */
    fun importAndroid(r: AndroidImport.Result): String {
        lastImportWhole = false
        if (!canSave) return CANNOT_IMPORT
        val before = _data.value
        val snapshot = json.encodeToString(AppData.serializer(), before)
        val bytes = r.files.toMap()
        val saved = r.data.files.filter { f -> bytes[f.path]?.let { Device.writeBytes(f.path, it) } == true }
        // Fotos de las cuentas atrás: solo se anotan las que se han guardado (sin foto si no se pudo; la cuenta atrás se trae igual).
        val events = r.data.events.map { e -> if (e.photo.isBlank() || bytes[e.photo]?.let { Device.writeBytes(e.photo, it) } == true) e else e.copy(photo = "") }
        val lost = r.data.files.size - saved.size + events.count { it.photo.isBlank() } - r.data.events.count { it.photo.isBlank() }
        // Documentos con archivo: solo si su archivo se ha guardado (los enlaces no tienen archivo).
        val savedPaths = saved.map { it.path }.toSet()
        val docs = r.data.docs.filter { Docs.isLink(it) || it.path in savedPaths }
        val recordsBefore = _data.value.records.associateBy { it.id }
        val cyclesBefore = _data.value.events.associate { it.id to it.cycles.size }
        val traido = r.data.copy(files = saved, events = events, docs = docs)
        val added = mergeIn(traido)
        val photos = fillPhotos(traido)
        // Ciclos añadidos a cuentas atrás que ya estaban (hueco 22): se dicen aunque no haya ningún elemento nuevo.
        val cyclesAdded = _data.value.events.sumOf { e -> cyclesBefore[e.id]?.let { (e.cycles.size - it).coerceAtLeast(0) } ?: 0 }
        // 9-dic (segunda ronda): lo ya traído antes que se completa o se arregla al volver a importar (precio por litro de los
        // repostajes, trayectos, aparcamientos y pedidos mal importados). Antes no contaba y el mensaje decía «nada nuevo».
        val completed = _data.value.records.count { n -> recordsBefore[n.id]?.let { it != n } == true }
        if (data.value.weeklyHours == 40.0 && r.data.weeklyHours != 40.0) update { it.copy(weeklyHours = r.data.weeklyHours) }
        // Precio por km de los trayectos: el de Android solo si aquí aún no hay uno.
        if (data.value.drivePriceMilli == null && r.data.drivePriceMilli != null) update { it.copy(drivePriceMilli = r.data.drivePriceMilli) }
        // Ajustes de Android: solo los que aquí siguen como vienen de fábrica.
        var prefs = 0
        r.prefs?.let { p -> if (AndroidPrefs.apply(data.value, p).second > 0) update { d -> AndroidPrefs.apply(d, p).also { prefs = it.second }.first } }
        // Como al restaurar una copia del iPhone: se puede deshacer.
        if (_data.value != before) runCatching { LocalFiles.write(undoFile, snapshot) }
        val fixed = if (completed == 0) "" else "$completed registro${if (completed == 1) "" else "s"} traído${if (completed == 1) "" else "s"} antes se ha${if (completed == 1) "" else "n"} completado con datos que faltaban (p. ej. el precio por litro)."
        val cyclesText = if (cyclesAdded == 0) "" else " Añadido${if (cyclesAdded == 1) "" else "s"} $cyclesAdded ciclo${if (cyclesAdded == 1) "" else "s"} al historial de cuentas atrás que ya estaban."
        val head = when {
            added == 0 && completed == 0 && cyclesAdded > 0 -> "No había elementos nuevos.$cyclesText No se ha borrado nada."
            added == 0 && completed == 0 && photos > 0 -> "No había elementos nuevos."
            added == 0 && completed == 0 -> "Ya estaba todo: la copia de Android no tenía nada nuevo."
            added == 0 -> "No había elementos nuevos, pero $fixed No se ha borrado nada.$cyclesText"
            else -> "Traído de Android: $added elemento${if (added == 1) "" else "s"} (${r.summary}). No se ha borrado nada." + (if (completed > 0) " Además, $fixed" else "") + cyclesText
        }
        return savedOr(head + (if (prefs > 0) " También $prefs ajuste${if (prefs == 1) "" else "s"} de Android (los que aquí no habías cambiado)." else "") + photosText(photos) +
            (if (lost > 0) " $lost archivo${if (lost == 1) "" else "s"} no se pudo guardar." else "") +
            (if (r.vaultDocs.isNotEmpty()) " La copia trae ${r.vaultDocs.size} documento${if (r.vaultDocs.size == 1) "" else "s"} de la bóveda: no se han guardado sin cifrar; pulsa «Guardar en la bóveda» para cifrarlos aquí." else ""), whole = lost == 0 && r.vaultDocs.isEmpty())
    }

    private fun fillPhotos(other: AppData): Int { var n = 0; if (BackupMerge.photos(_data.value, other).second > 0) update { d -> BackupMerge.photos(d, other).also { n = it.second }.first }; return n }
    private fun photosText(n: Int) = if (n == 0) "" else " Recuperada${if (n == 1) "" else "s"} $n foto${if (n == 1) "" else "s"} que faltaba${if (n == 1) "" else "n"}."

    /** Añade lo que no esté ya (por identificador). Nunca borra ni cambia lo que hay. Devuelve cuántos elementos se añadieron. */
    fun mergeIn(other: AppData): Int {
        var added = 0
        update { d ->
            fun <T> merge(mine: List<T>, theirs: List<T>, id: (T) -> String): List<T> {
                val have = mine.map(id).toSet()
                val extra = theirs.filter { id(it) !in have }
                added += extra.size
                return mine + extra
            }
            d.copy(
                notes = merge(d.notes, other.notes) { it.id },
                tasks = merge(d.tasks, other.tasks) { it.id },
                movements = merge(d.movements, other.movements) { it.id },
                // Ciclos de `event_cycles` de las cuentas atrás ya traídas que falten (hueco 22): se unen por fecha, sin contar como nuevos.
                events = merge(CycleImportFix.repair(d.events, other.events), other.events) { it.id },
                shopping = merge(d.shopping, other.shopping) { it.id },
                // Trayectos y aparcamientos traídos de Android con el fallo de las importaciones anteriores: se cambian por los buenos.
                records = merge(RefuelImportFix.repair(OrderImportFix.repair(GarageImportFix.repair(d.records, other.records), other.records), other.records), other.records) { it.id },
                clock = merge(d.clock, other.clock) { it.id },
                playlists = merge(d.playlists, other.playlists) { it.id },
                qr = merge(d.qr, other.qr) { it.id },
                places = merge(d.places, other.places) { it.id },
                calendar = merge(d.calendar, other.calendar) { it.id },
                timers = merge(d.timers, other.timers) { it.id },
                files = merge(d.files, other.files) { it.id },
                docs = merge(d.docs, other.docs.filter { o -> d.docs.none { it.sha256.isNotEmpty() && it.sha256 == o.sha256 } }) { it.id },
                finderFavs = d.finderFavs + other.finderFavs.filter { it !in d.finderFavs },
                splitGroups = merge(d.splitGroups, other.splitGroups) { it.id },
                jobs = merge(d.jobs, other.jobs) { it.id },
                workShifts = merge(d.workShifts, other.workShifts) { it.id },
                maintenance = merge(d.maintenance, other.maintenance) { it.id },
                // Reglas, favoritos e historial: se añaden sin contar como elementos nuevos.
                merchantRules = d.merchantRules + other.merchantRules.filter { r -> d.merchantRules.none { it.key == r.key } },
                shopFavs = d.shopFavs + other.shopFavs.filter { it !in d.shopFavs },
                shopHistory = ShopHistMerge.merge(d.shopHistory, other.shopHistory),
                mobilityFavs = MobilityFavs.merge(d.mobilityFavs, other.mobilityFavs),
                heldMovements = merge(d.heldMovements, other.heldMovements.filter { o -> d.movements.none { it.id == o.id } }) { it.id },
                shiftTypes = merge(d.shiftTypes, other.shiftTypes) { it.id },
                // Por nombre y tipo: «Propinas» de gasto y «Propinas» de ingreso son dos categorías distintas.
                userCategories = d.userCategories + other.userCategories
                    .filter { c -> d.userCategories.none { it.mergeKey() == c.mergeKey() } }.distinctBy { it.mergeKey() },
                prices = d.prices + other.prices.filter { p -> d.prices.none { it.key == p.key && it.store == p.store && it.date == p.date && it.movementId == p.movementId } },
            )
        }
        return added
    }

    companion object {
        const val FILE = "allthis.json"
        private const val CANNOT_IMPORT = "Ahora AllThis no puede guardar cambios (mira el aviso de Ajustes). Cierra AllThis y vuelve a abrirla con el iPhone desbloqueado. No se ha cambiado nada."
        private const val SAVE_ERROR = "No se pudo guardar el último cambio."
        @OptIn(ExperimentalTime::class)
        fun now(): Long = Clock.System.now().toEpochMilliseconds()
        internal fun newId(): String = now().toString(36) + Random.nextLong(0, Long.MAX_VALUE).toString(36).take(6)
    }
}

/** Borra el archivo de una foto que se ha cambiado o quitado: solo con el cambio ya escrito y si nada más la usa. */
fun Store.dropPhoto(old: String) {
    if (old.isNotBlank() && flush() && old !in IPhoneBackup.filePaths(data.value)) runCatching { Device.delete(old) }
}

/** Lo que dijo iOS del permiso de avisos: true si deja, false si no y null si aún no se ha preguntado. */
data class NotifyPermission(val allowed: Boolean?)
