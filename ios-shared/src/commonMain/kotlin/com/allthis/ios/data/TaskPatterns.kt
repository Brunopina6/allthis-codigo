package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.abs

// Tareas atascadas y repeticiones que se pueden automatizar (9-dic). Reglas en el propio iPhone, sin IA ni red: solo proponen;
// nada cambia hasta tocar «Aplicar», y «No volver a sugerir» lo guarda en [AppData.taskHintsDismissed].

enum class TaskHintKind { STUCK, REPEAT, HOUR }

/**
 * Una propuesta para la lista de Tareas. [taskId]: la tarea a la que se aplica (null = se crea una nueva con [title]).
 * [repeat]/[every]/[due] para REPEAT y [time] para HOUR.
 */
data class TaskHint(
    val key: String,
    val kind: TaskHintKind,
    val text: String,
    val taskId: String?,
    val title: String,
    val repeat: String = Repeat.NONE,
    val every: Int = 1,
    val due: String? = null,
    val time: String? = null,
)

internal object TaskPatterns {
    /** Veces pospuesta a partir de las cuales se propone arreglarla. */
    const val STUCK_AFTER = 3
    /** Veces creada a mano (con fechas distintas) para proponer que se repita. */
    const val REPEAT_MIN = 3
    /** Veces completada para proponer la hora habitual. */
    const val HOUR_MIN = 3
    const val MAX_SHOWN = 3

    /** Copia hecha de una tarea que se repite («<id>-AAAA-MM-DD», ver [Tasks.toggle]). */
    private val copyId = Regex(""".+-\d{4}-\d{2}-\d{2}$""")

    fun hints(tasks: List<TaskItem>, dismissed: Collection<String>, today: LocalDate, local: (Long) -> LocalDateTime = Time::local): List<TaskHint> {
        val skip = dismissed.toSet()
        val out = stuck(tasks) + repeats(tasks, today, local) + hours(tasks, local)
        return out.filter { it.key !in skip }.distinctBy { it.key }.take(MAX_SHOWN)
    }

    /** «Has pospuesto “Llamar al seguro” 4 veces»: la partimos, otro día o la quitamos. */
    fun stuck(tasks: List<TaskItem>): List<TaskHint> = tasks.filter { !it.done && it.snoozeCount >= STUCK_AFTER }
        .sortedByDescending { it.snoozeCount }
        .map { t -> TaskHint("stuck.${t.id}", TaskHintKind.STUCK, "Has pospuesto «${t.title}» ${t.snoozeCount} veces: ¿la partimos, le ponemos otro día o la quitamos?", t.id, t.title) }

    /**
     * Tareas que se crean a mano una y otra vez con el mismo título (sin tildes ni mayúsculas) a intervalos regulares, con el método
     * de [SubDetect]: mediana de los huecos y casi todos cerca de ella. Propone la repetición que encaja.
     */
    fun repeats(tasks: List<TaskItem>, today: LocalDate, local: (Long) -> LocalDateTime = Time::local): List<TaskHint> {
        val repeating = tasks.filter { Repeat.isOn(it.repeat) }.map { TextNorm.normalize(it.title) }.toSet()
        return tasks.filter { !Repeat.isOn(it.repeat) && !copyId.matches(it.id) }
            .groupBy { TextNorm.normalize(it.title) }
            .filterKeys { it.isNotBlank() && it !in repeating }
            .mapNotNull { (norm, list) ->
                val days = list.mapNotNull { t -> Days.parse(t.due) ?: local(t.createdAt).date }.distinct().sorted()
                if (days.size < REPEAT_MIN) return@mapNotNull null
                val (repeat, every) = rule(days) ?: return@mapNotNull null
                val last = days.last()
                val pending = list.filter { !it.done }.maxByOrNull { it.due ?: "" }
                val step = Repeat.nth(last, repeat, every, 1)
                val due = pending?.due ?: (if (step >= today) step else today).toString()
                val title = (pending ?: list.maxBy { it.createdAt }).title
                TaskHint("repeat.$norm", TaskHintKind.REPEAT, "Creas «$title» ${Repeat.label(repeat, every).lowercase()} a mano: ¿la hago repetitiva?",
                    pending?.id, title, repeat, every, due)
            }
    }

    /** Repetición que encaja con los huecos entre [days] (ordenados), o null si no son regulares. */
    fun rule(days: List<LocalDate>): Pair<String, Int>? {
        val gaps = days.zipWithNext { a, b -> a.daysUntil(b) }.filter { it > 0 }
        if (gaps.size < REPEAT_MIN - 1) return null
        val med = gaps.sorted()[gaps.size / 2]
        val tol = maxOf(1, med / 8)
        // Casi todos los huecos cerca de la mediana (se perdona uno si hay 3 o más).
        if (gaps.count { abs(it - med) <= tol } < gaps.size - (if (gaps.size >= 3) 1 else 0)) return null
        return when {
            med == 1 -> Repeat.DAILY to 1
            med % 7 == 0 && med / 7 in 1..8 -> Repeat.WEEKLY to med / 7
            abs(med - 365) <= 5 -> Repeat.YEARLY to 1
            listOf(1, 2, 3, 4, 6).firstOrNull { abs(med - 30 * it) <= 2 * it } != null -> Repeat.MONTHLY to listOf(1, 2, 3, 4, 6).first { abs(med - 30 * it) <= 2 * it }
            med in 2..60 -> Repeat.DAYS to med
            else -> null
        }
    }

    /**
     * Hora a la que se suele completar: la mediana de la hora de [TaskItem.doneAt] de las tareas con el mismo título (también las
     * copias hechas de las que se repiten), redondeada a 5 minutos. Se propone para las pendientes con fecha y sin hora.
     */
    fun hours(tasks: List<TaskItem>, local: (Long) -> LocalDateTime = Time::local): List<TaskHint> {
        val doneBy = tasks.filter { it.done && it.doneAt != null }.groupBy { TextNorm.normalize(it.title) }
        return tasks.filter { !it.done && it.due != null && it.time == null }.mapNotNull { t ->
            val norm = TextNorm.normalize(t.title)
            val mins = doneBy[norm].orEmpty().map { local(it.doneAt!!).let { l -> l.hour * 60 + l.minute } }.sorted()
            if (mins.size < HOUR_MIN) return@mapNotNull null
            val med = mins[mins.size / 2]
            // Si se completan a horas muy distintas (más de 2 h de la mediana en la mitad o más), no hay hora habitual.
            if (mins.count { abs(it - med) <= 120 } * 2 <= mins.size) return@mapNotNull null
            val rounded = ((med + 2) / 5 * 5).coerceAtMost(23 * 60 + 55)
            val time = HourMin.ofMinutes(rounded)
            TaskHint("hour.$norm", TaskHintKind.HOUR, "Sueles completar «${t.title}» hacia las $time: ¿le pongo esa hora?", t.id, t.title, time = time)
        }
    }
}

/** Aplica una propuesta. Devuelve el mensaje para la persona. */
internal fun Store.applyTaskHint(h: TaskHint): String {
    val d = data.value
    return when (h.kind) {
        TaskHintKind.REPEAT -> {
            val t = h.taskId?.let { id -> d.tasks.firstOrNull { it.id == id } }
            if (t != null) saveTask(t.copy(due = t.due ?: h.due, repeat = h.repeat, every = h.every))
            else saveTask(TaskItem("", h.title, due = h.due, createdAt = 0, repeat = h.repeat, every = h.every))
            "«${h.title}» se repite ${Repeat.label(h.repeat, h.every).lowercase()} desde el ${Format.date(h.due ?: "")}."
        }
        TaskHintKind.HOUR -> {
            val t = d.tasks.firstOrNull { it.id == h.taskId } ?: return "La tarea ya no existe."
            saveTask(t.copy(time = h.time))
            "«${h.title}» avisará a las ${h.time}."
        }
        TaskHintKind.STUCK -> "Elige qué hacer con «${h.title}»."
    }
}

fun Store.dismissTaskHint(key: String) = update { d -> if (key in d.taskHintsDismissed) d else d.copy(taskHintsDismissed = d.taskHintsDismissed + key) }

/** «Partirla»: se apunta el primer paso para hoy y la tarea grande deja de contar como atascada (sigue en la lista). */
internal fun Store.splitTask(id: String, firstStep: String, today: LocalDate = Format.today()): Boolean {
    val t = data.value.tasks.firstOrNull { it.id == id } ?: return false
    if (firstStep.isBlank()) return false
    saveTask(TaskItem("", firstStep.trim(), due = today.toString(), createdAt = 0, notes = "Primer paso de «${t.title}»"))
    update { dd -> dd.copy(tasks = dd.tasks.map { if (it.id == id) it.copy(snoozeCount = 0) else it }) }
    return true
}
