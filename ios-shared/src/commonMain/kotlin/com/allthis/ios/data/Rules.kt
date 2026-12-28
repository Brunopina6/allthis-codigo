package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Reglas propias (27-dic): «cuando pase esto, si cumple esto, haz esto», solo con datos que ya están en AllThis. Se miran al abrir la
 * app y al volver a ella; con la app cerrada no se hace nada. Una regla nunca borra, paga, envía ni consulta internet: solo sabe crear una
 * tarea, apuntar en la lista de la compra, mover o subir de prioridad una tarea y ordenar una nota.
 */

/** Lo que hace una regla. [node]: la sección que cambia. */
internal enum class RuleThen(val code: String, val label: String, val node: String) {
    TASK("tarea", "Crear una tarea", "agenda.reminders"),
    SHOP("compra", "Apuntarlo en la compra", "shopping.list"),
    TODAY("hoy", "Pasarla a hoy", "agenda.reminders"),
    PRIORITY("prioridad", "Subir su prioridad", "agenda.reminders"),
    TAG("etiqueta", "Ponerle una etiqueta", "mind.notes"),
    FOLDER("carpeta", "Guardarla en una carpeta", "mind.notes");
    companion object { fun of(code: String) = entries.firstOrNull { it.code == code } }
}

/**
 * Lo que pone en marcha una regla. [node]: de qué sección lee. [fresh]: solo cuenta lo que llegue desde que se enciende (un gasto nuevo);
 * las demás miran cómo están las cosas ahora (un documento que caduca pronto).
 */
internal enum class RuleWhen(val code: String, val label: String, val node: String, val fresh: Boolean, val thens: List<RuleThen>) {
    EXPENSE("gasto", "Apunto un gasto", "finance.main", true, listOf(RuleThen.TASK, RuleThen.SHOP)),
    DOC("documento", "Un documento caduca", "files.documents", false, listOf(RuleThen.TASK)),
    PANTRY_DONE("acabado", "Se acaba algo de la despensa", "home.pantry", true, listOf(RuleThen.SHOP, RuleThen.TASK)),
    PANTRY_DATE("caducidad", "Algo de la despensa caduca", "home.pantry", false, listOf(RuleThen.TASK, RuleThen.SHOP)),
    LATE("atraso", "Una tarea se atrasa", "agenda.reminders", false, listOf(RuleThen.TODAY, RuleThen.PRIORITY)),
    NOTE("nota", "Creo una nota", "mind.notes", true, listOf(RuleThen.TAG, RuleThen.FOLDER, RuleThen.TASK));
    companion object { fun of(code: String) = entries.firstOrNull { it.code == code } }
}

/**
 * Una regla. [text], [category] y [minCents]: el «si» (vacío = da igual). [days]: con cuántos días de margen o de atraso.
 * [what]: la tarea, el producto, la etiqueta o la carpeta; admite {nombre}, {importe} y {fecha}. [max]: cuántas cosas hace cada vez.
 * [since]: desde cuándo cuenta lo nuevo (ms). [done]: lo que ya atendió, para no repetirlo.
 */
@Serializable
data class OwnRule(
    val id: String,
    val name: String = "",
    val on: Boolean = true,
    val whenCode: String,
    val text: String = "",
    val category: String = "",
    val minCents: Long = 0,
    val days: Int = 0,
    val thenCode: String,
    val what: String = "",
    val dueDays: Int = 0,
    val priority: Int = 0,
    val max: Int = 10,
    val since: Long = 0,
    val createdAt: Long = 0,
    val done: List<String> = emptyList(),
    /** Llegó con una copia y sigue apagada: la enciende la persona. */
    val fromBackup: Boolean = false,
)

/** Un cambio hecho por una regla: [type], [RuleThen.code]. [before] vacío: lo creó la regla. [undone]: este se deshizo. */
@Serializable
data class RuleStep(val type: String, val id: String, val before: String = "", val after: String = "", val undone: Boolean = false)

/** Lo que hizo una regla una vez. [nodes]: secciones que intervienen; si alguna está cerrada, no se enseña lo que hizo. */
@Serializable
data class RuleRun(
    val id: String, val at: Long, val ruleId: String, val name: String, val nodes: List<String>, val lines: List<String>, val steps: List<RuleStep>,
    val undoneAt: Long = 0,
) {
    val undone: Int get() = steps.count { it.undone }
}

internal object Rules {
    const val NODE = "auto.rules"
    const val MAX_RULES = 30
    const val MAX_RUNS = 40
    const val MAX_STEPS = 20
    const val MAX_WHAT = 120
    /** Un gasto con fecha más vieja no cuenta como nuevo, aunque se acabe de importar del banco. */
    const val WINDOW = 31

    private val json = Json { ignoreUnknownKeys = true }

    /** Algo que cumple una regla ahora. [key]: para atenderlo una sola vez. */
    class Hit(val key: String, val id: String, val name: String, val amount: String = "", val date: String? = null)
    /** Un paso previsto, dicho para la persona ([line]) y cómo se aplica. */
    class Plan(val lines: List<String>, val steps: List<RuleStep>, val left: Int, val data: AppData, internal val done: List<String>)

    fun nodes(r: OwnRule): List<String> = listOfNotNull(RuleWhen.of(r.whenCode)?.node, RuleThen.of(r.thenCode)?.node).distinct()

    /** Secciones protegidas con Face ID que usa la regla: entonces no se hace nada, para no sacar de ahí ni un nombre. */
    fun protected(d: AppData, r: OwnRule): List<String> = nodes(r).filter { it in d.lockedNodes }

    /** Por qué no se puede guardar; null si está bien. */
    fun problem(r: OwnRule): String? {
        val w = RuleWhen.of(r.whenCode); val t = RuleThen.of(r.thenCode)
        return when {
            w == null || t == null || t !in w.thens -> "Esta regla es de una versión más nueva de AllThis."
            t in withText && r.what.isBlank() -> when (t) {
                RuleThen.TASK -> "Escribe qué tarea hay que crear."
                RuleThen.SHOP -> "Escribe qué hay que apuntar."
                RuleThen.TAG -> "Escribe la etiqueta."
                else -> "Escribe la carpeta."
            }
            else -> null
        }
    }

    val withText = setOf(RuleThen.TASK, RuleThen.SHOP, RuleThen.TAG, RuleThen.FOLDER)

    /** Texto con el que empieza [t] cuando pasa [w]. */
    fun suggested(w: RuleWhen, t: RuleThen): String = when (t) {
        RuleThen.TASK -> when (w) {
            RuleWhen.EXPENSE -> "Revisar el gasto de {nombre}: {importe}"
            RuleWhen.DOC -> "Renovar {nombre}"
            RuleWhen.PANTRY_DONE -> "Comprar {nombre}"
            RuleWhen.PANTRY_DATE -> "Gastar {nombre} antes del {fecha}"
            else -> "Mirar la nota {nombre}"
        }
        RuleThen.SHOP -> if (w == RuleWhen.EXPENSE) "" else "{nombre}"
        else -> ""
    }

    /** Ejemplos para empezar; se abren en el editor y no se guardan solos. */
    val samples: List<OwnRule> = listOf(
        OwnRule("reponer", whenCode = "acabado", thenCode = "compra", what = "{nombre}"),
        OwnRule("renovar", whenCode = "documento", days = 30, thenCode = "tarea", what = "Renovar {nombre}", priority = 1),
        OwnRule("arrastrar", whenCode = "atraso", days = 1, thenCode = "hoy"),
        OwnRule("gasto-grande", whenCode = "gasto", minCents = 10_000, thenCode = "tarea", what = "Revisar el gasto de {nombre}: {importe}"),
        OwnRule("aprovechar", whenCode = "caducidad", days = 2, thenCode = "tarea", what = "Gastar {nombre} antes del {fecha}"),
    )

    fun title(r: OwnRule): String = r.name.ifBlank { sentence(r) }

    /** La regla, dicha en una frase. */
    fun sentence(r: OwnRule): String {
        val w = RuleWhen.of(r.whenCode); val t = RuleThen.of(r.thenCode)
        if (w == null || t == null) return "Regla de una versión más nueva de AllThis"
        val word = if (r.text.isBlank()) "" else " con «${r.text.trim()}»"
        val cat = if (r.category.isBlank()) "" else " de ${r.category}"
        val head = when (w) {
            RuleWhen.EXPENSE -> "Cuando apunto un gasto$cat$word" + if (r.minCents > 0) " de ${Format.money(r.minCents)} o más" else ""
            RuleWhen.DOC -> "Cuando un documento$cat$word caduca ${soon(r.days)}"
            RuleWhen.PANTRY_DONE -> "Cuando se acaba algo de la despensa$word"
            RuleWhen.PANTRY_DATE -> "Cuando algo de la despensa$word caduca ${soon(r.days)}"
            RuleWhen.LATE -> "Cuando una tarea$word lleva ${TaskLots.n(late(r), "día", "días")} de atraso"
            RuleWhen.NOTE -> "Cuando creo una nota$word"
        }
        // Dicha para la persona: «Renovar (nombre)», sin las llaves del campo.
        val what = r.what.trim().replace('{', '(').replace('}', ')')
        return head + ", " + when (t) {
            RuleThen.TASK -> "crear la tarea «$what» ${dueText(r.dueDays)}"
            RuleThen.SHOP -> "apuntar «$what» en la compra"
            RuleThen.TODAY -> "pasarla a hoy"
            RuleThen.PRIORITY -> "ponerla en ${priorityName(raised(r))}"
            RuleThen.TAG -> "ponerle la etiqueta #${tag(what)}"
            RuleThen.FOLDER -> "guardarla en la carpeta «$what»"
        } + "."
    }

    private fun soon(days: Int) = if (days <= 0) "hoy" else "en ${TaskLots.n(days, "día", "días")} o menos"
    fun dueText(days: Int) = when (days) { 0 -> "para hoy"; 1 -> "para mañana"; else -> "para dentro de $days días" }
    fun priorityName(p: Int) = if (p >= 2) "urgente" else "prioridad alta"
    /** Una tarea está atrasada desde el día siguiente a su fecha. */
    private fun late(r: OwnRule) = r.days.coerceAtLeast(1)
    private fun raised(r: OwnRule) = r.priority.coerceIn(1, 2)
    fun tag(s: String) = s.trim().trimStart('#').trim()

    /** Lo que cumple [r]. [since]: desde cuándo cuenta lo nuevo. Los datos de ejemplo no cuentan nunca. */
    fun hits(d: AppData, r: OwnRule, today: LocalDate, since: Long = r.since): List<Hit> {
        val cat = r.category.trim()
        fun word(vararg s: String) = r.text.isBlank() || TextNorm.normalize(s.joinToString(" ")).contains(TextNorm.normalize(r.text))
        fun near(iso: String?) = Days.until(iso, today)?.let { it in 0..r.days.coerceAtLeast(0) } == true
        val from = today.minus(WINDOW, DateTimeUnit.DAY).toString()
        return when (RuleWhen.of(r.whenCode)) {
            RuleWhen.EXPENSE -> d.movements.filter { m ->
                m.createdAt > since && !m.isDemo && !m.income && m.kind.isBlank() && m.status !in notCounted && m.date >= from && m.cents >= r.minCents &&
                    (cat.isEmpty() || m.category.equals(cat, ignoreCase = true)) && word(m.merchant, m.note, m.category)
            }.map { m -> Hit(m.id, m.id, m.merchant.ifBlank { m.note }.ifBlank { m.category }, amount(m), m.date) }
            RuleWhen.DOC -> d.docs.filter { near(it.expires) && (cat.isEmpty() || it.category.equals(cat, ignoreCase = true)) && word(it.title, it.tags.joinToString(" ")) }
                .map { Hit("${it.id}_${it.expires}", it.id, it.title, date = it.expires) }
            RuleWhen.PANTRY_DONE -> d.records.filter { it.kind == "pantry" && it.done && it.doneAt != null && it.doneAt >= maxOf(from, Format.dayOf(since)) && word(it.title) }
                .map { Hit("${it.id}_${it.doneAt}", it.id, it.title, date = it.doneAt) }
            RuleWhen.PANTRY_DATE -> d.records.filter { it.kind == "pantry" && !it.done && near(it.endDate) && word(it.title) }
                .map { Hit("${it.id}_${it.endDate}", it.id, it.title, date = it.endDate) }
            RuleWhen.LATE -> d.tasks.filter { t -> !t.done && !t.isDemo && Days.since(t.due, today)?.let { it >= late(r) } == true && word(t.title, t.notes) }
                .map { Hit("${it.id}_${it.due}", it.id, it.title, date = it.due) }
            RuleWhen.NOTE -> d.notes.filter { it.createdAt > since && !it.isDemo && word(it.title, it.body, it.tags.joinToString(" ")) }
                .map { n -> Hit(n.id, n.id, n.title.ifBlank { n.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(60) }) }
            null -> emptyList()
        }
    }

    private val notCounted = setOf(MoveKind.CANCELLED, MoveKind.DUPLICATE)
    private fun amount(m: Movement) = Format.money(m.cents).let { if (m.currency.isBlank() || m.currency == "EUR") it else it.replace("€", m.currency) }

    private fun fill(what: String, h: Hit): String =
        what.replace("{nombre}", h.name).replace("{importe}", h.amount).replace("{fecha}", h.date?.let(Format::date).orEmpty()).replace(spaces, " ").trim().take(200)
    private val spaces = Regex("\\s+")

    /** Lo que ya existe, mirado una vez por pasada: con cientos de gastos recién importados no se recorre todo por cada uno. */
    private class Seen(d: AppData) {
        val tasks = d.tasks.associateBy { it.id }
        val notes = d.notes.associateBy { it.id }
        val made = (d.tasks.map { it.id } + d.shopping.map { it.id } + d.trash.flatMap { t -> if (t.kind == TrashKind.TASK || t.kind == TrashKind.SHOP) own.findAll(t.json).map { it.groupValues[1] }.toList() else emptyList() })
            .filterTo(HashSet()) { it.startsWith("regla-") }
        val listed = d.shopping.filter { !it.done }.mapTo(HashSet()) { TextNorm.normalize(it.title) }
        private companion object { val own = Regex("\"id\":\"(regla-[^\"]+)\"") }
    }

    /**
     * Siempre el mismo identificador: aunque se pierda la memoria de la regla (una copia antigua), no se crea dos veces. Lleva de dónde salió
     * ([RuleWhen.code]): así se sabe aunque la regla y su historial ya no estén.
     */
    private fun idOf(r: OwnRule, h: Hit) = "regla-${r.whenCode}-${r.id}-${h.key}"
    /** La sección de la que sale lo que creó una regla; null si no lo creó una regla. */
    private fun sourceOf(id: String): String? = if (id.startsWith("regla-")) RuleWhen.of(id.removePrefix("regla-").substringBefore('-'))?.node else null

    /** ¿Falta por hacer? No, si la tarea existe o se borró, el producto ya está apuntado, la nota ya tiene carpeta… */
    private fun needed(s: Seen, r: OwnRule, then: RuleThen, h: Hit, what: String): Boolean = when (then) {
        RuleThen.TASK -> what.isNotBlank() && idOf(r, h) !in s.made
        RuleThen.SHOP -> idOf(r, h) !in s.made && TextNorm.normalize(what).let { it.isNotBlank() && it !in s.listed }
        RuleThen.TODAY -> h.id in s.tasks
        RuleThen.PRIORITY -> s.tasks[h.id]?.let { it.priority < raised(r) } == true
        RuleThen.TAG -> s.notes[h.id]?.let { n -> tag(what).isNotBlank() && n.tags.none { TextNorm.normalize(it) == TextNorm.normalize(tag(what)) } } == true
        // La que ya está en una carpeta se queda donde la puso la persona.
        RuleThen.FOLDER -> s.notes[h.id]?.folder?.isBlank() == true && what.isNotBlank()
    }

    /** Lo que [r] haría ahora con [d], sin tocar nada: la vista previa y lo que se hace son lo mismo. */
    fun plan(d: AppData, r: OwnRule, today: LocalDate, now: Long, since: Long = r.since): Plan {
        val then = RuleThen.of(r.thenCode)
        val all = if (problem(r) != null || then == null || protected(d, r).isNotEmpty()) emptyList() else hits(d, r, today, since)
        val pending = all.filter { it.key !in r.done }
        val limit = r.max.coerceIn(1, MAX_STEPS)
        val lines = mutableListOf<String>(); val steps = mutableListOf<RuleStep>(); val seen = r.done.toMutableSet()
        var data = d; var left = 0
        val before = Seen(d)
        for (h in pending) {
            val what = fill(r.what, h)
            if (!needed(before, r, then!!, h, what)) { seen += h.key; continue }
            if (then == RuleThen.SHOP) before.listed += TextNorm.normalize(what)
            if (steps.size >= limit) { left++; continue }
            val (next, step, line) = change(data, r, then, h, what, today, now)
            data = next; steps += step; lines += line; seen += h.key
        }
        // Solo se recuerda lo que todavía cumple la regla: la lista no crece sin fin. De una tarea se recuerda el último mes y la última
        // fecha atendida, por vieja que sea y aunque esté hecha: si la persona la devuelve a su fecha (o lo deshace), la regla no se la vuelve
        // a llevar a hoy. Lo que está en la papelera puede volver: tampoco se olvida.
        val still = all.mapTo(HashSet()) { it.key }
        val from = today.minus(WINDOW, DateTimeUnit.DAY).toString()
        val late = r.whenCode == RuleWhen.LATE.code
        val binned by lazy { d.trash.mapTo(HashSet()) { DeletedItems.idOf(it) } }
        val last = if (late) seen.groupBy { it.substringBeforeLast('_') }.values.mapTo(HashSet()) { it.max() } else emptySet()
        fun kept(key: String): Boolean {
            if (key in still) return true
            if (late && key.substringBeforeLast('_') in before.tasks) return key.substringAfterLast('_') >= from || key in last
            return (key in binned || key.substringBeforeLast('_') in binned) && (!late || key in last)
        }
        return Plan(lines, steps, left, data, seen.filter(::kept))
    }

    private fun change(d: AppData, r: OwnRule, then: RuleThen, h: Hit, what: String, today: LocalDate, now: Long): Triple<AppData, RuleStep, String> {
        val id = idOf(r, h)
        fun <T> step(s: KSerializer<T>, before: T?, after: T) = RuleStep(then.code, if (before != null) h.id else id, before?.let { json.encodeToString(s, it) }.orEmpty(), json.encodeToString(s, after))
        fun task(change: (TaskItem) -> TaskItem, line: (TaskItem) -> String): Triple<AppData, RuleStep, String> {
            val t = d.tasks.first { it.id == h.id }; val n = change(t)
            return Triple(d.copy(tasks = d.tasks.map { if (it.id == t.id) n else it }), step(TaskItem.serializer(), t, n), line(n))
        }
        fun note(after: String, change: (Note) -> Note, line: String) = Triple(d.copy(notes = d.notes.map { if (it.id == h.id) change(it) else it }), RuleStep(then.code, h.id, after = after), line)
        return when (then) {
            RuleThen.TASK -> {
                // Nunca después de la caducidad de la que avisa.
                val end = h.date?.takeIf { r.whenCode == RuleWhen.DOC.code || r.whenCode == RuleWhen.PANTRY_DATE.code }
                val due = today.plus(r.dueDays.coerceIn(0, 365), DateTimeUnit.DAY).toString().let { if (end != null && end < it) end else it }
                val t = TaskItem(id, what, due, createdAt = now, priority = r.priority.coerceIn(0, 2))
                Triple(d.copy(tasks = d.tasks + t), step(TaskItem.serializer(), null, t), "Tarea «$what» para el ${Format.date(due)}")
            }
            RuleThen.SHOP -> ShoppingItem(id, what).let { Triple(d.copy(shopping = d.shopping + it), step(ShoppingItem.serializer(), null, it), "«$what» a la lista de la compra") }
            // Se conserva cuántas veces se ha pospuesto: si no, dejaría de salir en «Tareas atascadas».
            RuleThen.TODAY -> task({ Tasks.moved(it, today.toString()).copy(snoozeCount = it.snoozeCount) }) { "«${it.title}» pasa del ${Format.date(h.date!!)} a hoy" }
            RuleThen.PRIORITY -> task({ it.copy(priority = raised(r)) }) { "«${it.title}» pasa a ${priorityName(it.priority)}" }
            RuleThen.TAG -> tag(what).let { t -> note(t, { it.copy(tags = it.tags + t) }, "Nota «${h.name}»: etiqueta #$t") }
            RuleThen.FOLDER -> note(what, { it.copy(folder = what) }, "Nota «${h.name}» a la carpeta «$what»")
        }
    }

    /**
     * [r] empieza a contar ahora: lo que ya había pasado no es nuevo. Los productos acabados solo llevan el día, así que los de hoy se
     * apuntan como atendidos, sin olvidar los que ya lo estaban (uno puede estar en la papelera y volver).
     */
    fun fromNow(d: AppData, r: OwnRule, today: LocalDate, now: Long): OwnRule = when {
        r.whenCode == RuleWhen.PANTRY_DONE.code -> r.copy(since = now, done = (r.done + hits(d, r, today, now).map { it.key }).distinct())
        else -> r.copy(since = now)
    }

    /** [r] tal como se guarda. Si cambia lo que mira o lo que hace, empieza de cero; si no, recuerda lo ya atendido. */
    fun prepared(d: AppData, r: OwnRule, today: LocalDate, now: Long): OwnRule {
        val old = d.ownRules.firstOrNull { it.id == r.id }
        val clean = r.copy(name = r.name.trim(), text = r.text.trim(), what = r.what.trim(), max = r.max.coerceIn(1, MAX_STEPS), on = old?.on ?: true, createdAt = old?.createdAt ?: now)
        val same = old != null && old.whenCode == clean.whenCode && old.thenCode == clean.thenCode && old.text == clean.text && old.category == clean.category && old.minCents == clean.minCents
        return if (same) clean.copy(since = old!!.since, done = old.done) else fromNow(d, clean.copy(done = emptyList()), today, now)
    }

    /** Una pasada por todas las reglas encendidas ([only]: solo esa). [used]: cuántos cambios ha hecho ya cada una en esta visita; cuentan para su tope. */
    fun run(d: AppData, today: LocalDate, now: Long, only: String? = null, used: Map<String, Int> = emptyMap()): AppData {
        if (d.rulesPaused) return d
        var data = d
        for (r in d.ownRules) {
            if (!r.on || only != null && r.id != only || protected(data, r).isNotEmpty()) continue
            val room = r.max.coerceIn(1, MAX_STEPS) - (used[r.id] ?: 0)
            if (room <= 0) continue
            val p = plan(data, r.copy(max = room), today, now)
            if (p.steps.isEmpty() && p.done == r.done) continue
            data = p.data.copy(ownRules = p.data.ownRules.map { if (it.id == r.id) it.copy(done = p.done) else it })
            if (p.steps.isNotEmpty()) data = data.copy(ruleRuns = (data.ruleRuns + RuleRun(newKey(), now, r.id, title(r), nodes(r), p.lines, p.steps)).takeLast(MAX_RUNS))
        }
        return data
    }

    /**
     * Quita del historial lo que habla de [id] (un dato o lo que se creó a partir de él): al borrarlo definitivamente o guardarlo en la
     * bóveda, su nombre no se queda aquí.
     */
    fun forget(d: AppData, id: String): AppData {
        if (id.isBlank() || d.ruleRuns.isEmpty()) return d
        fun about(s: RuleStep) = s.id == id || s.id.startsWith("regla-") && (s.id.endsWith("-$id") || "-${id}_" in s.id)
        if (d.ruleRuns.none { r -> r.steps.any(::about) }) return d
        return d.copy(ruleRuns = d.ruleRuns.mapNotNull { r ->
            val keep = r.steps.indices.filterNot { about(r.steps[it]) }
            if (keep.isEmpty()) null else r.copy(steps = keep.map { r.steps[it] }, lines = keep.mapNotNull { r.lines.getOrNull(it) })
        })
    }

    /** Lo que crearon reglas con datos de las secciones protegidas y sigue a la vista en otra que no lo está. */
    fun shownOutside(d: AppData): Int {
        if (d.lockedNodes.isEmpty()) return 0
        fun count(ids: List<String>, to: String) = if (to in d.lockedNodes) 0 else ids.count { id -> sourceOf(id).let { it != to && it in d.lockedNodes } }
        return count(d.tasks.map { it.id }, RuleThen.TASK.node) + count(d.shopping.map { it.id }, RuleThen.SHOP.node)
    }

    /**
     * Las reglas que trae una copia ([from]) a un iPhone con datos llegan apagadas: nadie ha visto aquí lo que harían. Las de aquí siguen como
     * estaban, sin la pausa de la copia, y recuerdan también lo que ya atendieron allí: lo que vuelva con la copia no se hace otra vez.
     */
    fun arrived(before: AppData, now: AppData, from: AppData): AppData {
        if (!BackupReminder.hasData(before) && before.ownRules.isEmpty()) return now
        val mine = before.ownRules.mapTo(HashSet()) { it.id }; val there = from.ownRules.associateBy { it.id }
        return now.copy(rulesPaused = if (mine.isEmpty()) now.rulesPaused else before.rulesPaused, ownRules = now.ownRules.map { r ->
            if (r.id !in mine) r.copy(on = false, fromBackup = true)
            else there[r.id]?.done?.let { d -> r.copy(done = (r.done + d).distinct()) } ?: r
        })
    }

    /** Al quitar la protección de [node]: lo que pasó mientras las reglas estaban paradas no cuenta. */
    fun opened(d: AppData, node: String, today: LocalDate, now: Long): AppData =
        if (d.ownRules.none { node in nodes(it) }) d else d.copy(ownRules = d.ownRules.map { if (node in nodes(it) && protected(d, it).isEmpty()) fromNow(d, it, today, now) else it })

    /** Deshace lo que siga como lo dejó la regla; lo que se haya cambiado después se queda. Devuelve los datos y qué pasos se han deshecho. */
    fun revert(d: AppData, run: RuleRun): Pair<AppData, Set<Int>> {
        var data = d; val gone = mutableSetOf<Int>()
        // Lo que la persona ya ha enlazado o puesto en una página es suyo: quitarlo dejaría enlaces a nada.
        val used = (d.links.flatMap { listOf(it.a, it.b) } + d.pages.flatMap { p -> p.blocks.map { it.ref } }).mapTo(HashSet()) { it.substringAfter(':') }
        for (i in run.steps.indices.reversed()) {
            val s = run.steps[i]
            if (s.before.isEmpty() && s.id.startsWith("regla-") && s.id in used) continue
            fun <T : Any> back(list: List<T>, ser: KSerializer<T>, id: (T) -> String): List<T>? {
                val after = runCatching { json.decodeFromString(ser, s.after) }.getOrNull() ?: return null
                if (list.none { id(it) == s.id && it == after }) return null
                if (s.before.isEmpty()) return list.filterNot { id(it) == s.id }
                val before = runCatching { json.decodeFromString(ser, s.before) }.getOrNull() ?: return null
                return list.map { if (id(it) == s.id) before else it }
            }
            fun note(ok: (Note) -> Boolean, change: (Note) -> Note) = if (data.notes.none { it.id == s.id && ok(it) }) null else data.copy(notes = data.notes.map { if (it.id == s.id) change(it) else it })
            val next = when (RuleThen.of(s.type)) {
                RuleThen.TASK, RuleThen.TODAY, RuleThen.PRIORITY -> back(data.tasks, TaskItem.serializer()) { it.id }?.let { data.copy(tasks = it) }
                RuleThen.SHOP -> back(data.shopping, ShoppingItem.serializer()) { it.id }?.let { data.copy(shopping = it) }
                RuleThen.TAG -> note({ s.after in it.tags }) { it.copy(tags = it.tags - s.after) }
                RuleThen.FOLDER -> note({ it.folder == s.after }) { it.copy(folder = "") }
                null -> null
            } ?: continue
            data = next; gone += i
        }
        return data to gone
    }
}

// ── Operaciones del Store ──

/** Lo que se hace al abrir AllThis y al volver a ella. Una sola escritura: o queda guardado todo o no cambia nada. */
internal fun Store.runRules(today: LocalDate = Format.today(), now: Long = Store.now(), only: String? = null, used: Map<String, Int> = emptyMap()): Int {
    val d = data.value
    if (!readable || !canSave || d.ownRules.isEmpty()) return 0
    val next = Rules.run(d, today, now, only, used)
    if (next === d || !commit { next }) return 0
    val known = d.ruleRuns.mapTo(HashSet()) { it.id }
    return next.ruleRuns.filter { it.id !in known }.sumOf { it.steps.size }
}

/** Guarda la regla ([Rules.prepared]). Null si no se ha podido guardar. */
internal fun Store.saveRule(r: OwnRule, today: LocalDate = Format.today(), now: Long = Store.now()): String? {
    if (Rules.problem(r) != null) return null
    val old = data.value.ownRules.firstOrNull { it.id == r.id }
    if (old == null && data.value.ownRules.size >= Rules.MAX_RULES) return null
    val clean = Rules.prepared(data.value, r, today, now).let { if (old == null) it.copy(id = newKey()) else it }
    return clean.id.takeIf { commit { d -> d.copy(ownRules = if (old == null) d.ownRules + clean else d.ownRules.map { if (it.id == old.id) clean else it }) } }
}

/** Al encenderla otra vez, lo que pasó mientras estaba apagada no cuenta. */
internal fun Store.setRuleOn(id: String, on: Boolean, today: LocalDate = Format.today(), now: Long = Store.now()) =
    update { d -> d.copy(ownRules = d.ownRules.map { if (it.id != id || it.on == on) it else if (on) Rules.fromNow(d, it.copy(on = true, fromBackup = false), today, now) else it.copy(on = false) }) }

/** Pausa de todas a la vez. Al quitarla, lo de mientras tanto tampoco cuenta. */
internal fun Store.pauseRules(on: Boolean, today: LocalDate = Format.today(), now: Long = Store.now()) =
    update { d -> if (d.rulesPaused == on) d else d.copy(rulesPaused = on, ownRules = if (on) d.ownRules else d.ownRules.map { Rules.fromNow(d, it, today, now) }) }

/** Quita la regla. Lo que hizo se queda, y en el historial también. */
internal fun Store.deleteRule(id: String) = update { d -> d.copy(ownRules = d.ownRules.filterNot { it.id == id }) }

/** Deshace una vez de una regla. Null si no se ha podido guardar (no cambia nada). */
internal fun Store.undoRun(id: String, now: Long = Store.now()): Int? {
    val run = data.value.ruleRuns.firstOrNull { it.id == id && it.undoneAt == 0L } ?: return 0
    val (next, gone) = Rules.revert(data.value, run)
    // Si todo ha cambiado después, no hay nada que deshacer y la entrada se queda como estaba.
    if (gone.isEmpty()) return 0
    if (!commit { next.copy(ruleRuns = next.ruleRuns.map { r -> if (r.id == id) r.copy(undoneAt = now, steps = r.steps.mapIndexed { i, s -> if (i in gone) s.copy(undone = true) else s }) else r }) }) return null
    dropStaleUndo()
    return gone.size
}

/** Vacía el historial. Lo que hicieron se queda; lo que se vacía ya no se puede deshacer. */
internal fun Store.clearRuleRuns() = update { it.copy(ruleRuns = emptyList()) }

/** Se engancha a [AppTriggers]: al abrir y al volver. El aviso solo dice cuántos cambios, sin nombres. */
internal object RuleHooks {
    /** Lo que ha hecho cada regla en la visita [visit]: se miran al llegar y otra vez al acabar el buzón, con un solo tope y un solo aviso. */
    private var visit = -1; private val used = mutableMapOf<String, Int>()

    fun install(): () -> Unit {
        val stop = AppTriggers.add("reglas") { s, t -> if (t == AppTrigger.OPEN || t == AppTrigger.FOREGROUND) run(s) }
        // El buzón de Recordatorios contesta después: los gastos que acaban de entrar también cuentan en esta vuelta.
        AppTriggers.afterInbox = ::run
        return { stop(); AppTriggers.afterInbox = null }
    }

    private fun run(s: Store) {
        if (visit != AppTriggers.visits) { visit = AppTriggers.visits; used.clear() }
        val known = s.data.value.ruleRuns.mapTo(HashSet()) { it.id }
        val now = s.runRules(used = used)
        if (now == 0) return
        s.data.value.ruleRuns.forEach { r -> if (r.id !in known) used[r.ruleId] = (used[r.ruleId] ?: 0) + r.steps.size }
        val n = used.values.sum()
        TechLog.event("reglas", "hecho", "cambios=$now")
        // Sin tapar un «Deshacer» de la persona.
        if (UndoCenter.notice.value?.undo == null) UndoCenter.tell("Tus reglas han hecho ${TaskLots.n(n, "cambio", "cambios")}. Está en Automatizaciones › Reglas.")
    }
}
