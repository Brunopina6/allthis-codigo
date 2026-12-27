package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/*
 * «Foto a realidad» (orden 7 de Codex): de una foto (cámara, galería o compartida) a varias acciones editables.
 * Todo pasa en el iPhone: el texto lo lee Vision ([Ocr]) y aquí solo se proponen acciones. Nada se guarda hasta que la persona
 * pulsa «Organizar todo»; lo dudoso se pregunta (qué fila del cuadrante es la suya) y nada se inventa: sin fecha no hay cita.
 */

enum class PhotoActionKind(val label: String) { TASK("Recordatorio"), EVENT("Cita o viaje"), EXPENSE("Gasto"), SHOPPING("Compra"), SHIFT("Turno"), PANTRY("Despensa"), RECIPE("Receta") }

data class PhotoAction(
    val id: String,
    val kind: PhotoActionKind,
    val title: String,
    /** AAAA-MM-DD. */
    val date: String? = null,
    /** HH:MM. */
    val time: String? = null,
    val cents: Long? = null,
    val category: String = "Otros",
    val note: String = "",
    val checked: Boolean = true,
    /** Ya hay algo igual (no se marca para no duplicarlo). */
    val duplicate: String? = null,
    /** Coincide en día y hora con algo que ya hay (se avisa, pero se puede guardar). */
    val conflict: String? = null,
    /** Turno para el calendario de este empleo; null = se guarda como recordatorio (no hay empleo). */
    val jobId: String? = null,
    /** Turno: hora de salida, tipo de día ([WorkCalc.kinds]) y turno tipo. */
    val endTime: String? = null,
    val dayKind: String = WorkCalc.WORK,
    val typeId: String = "",
    /** Tique: productos leídos y si se guardan sus precios en el historial (para comparar tiendas). */
    val lines: List<ReceiptLine> = emptyList(),
    val keepPrices: Boolean = false,
    /** Factura del taller: vehículo en el que se apunta (null = solo en Finanzas) y kilómetros leídos. */
    val workshop: Boolean = false,
    val vehicleId: String? = null,
    val km: Double? = null,
    /** Despensa: dónde se guarda. Receta: ingredientes, uno por línea. */
    val detail: String = "",
    /** Despensa: cantidad y unidad. Receta: raciones y minutos. */
    val amount: Double? = null,
    val unit: String = "",
    val minutes: Double? = null,
)

/** Qué parece la foto, sus acciones y, si hace falta, la pregunta pendiente (filas candidatas de un cuadrante). */
data class PhotoReading(val looksLike: String, val actions: List<PhotoAction>, val rows: List<String> = emptyList(), val note: String = "")

object PhotoActions {
    private val travel = Regex("\\b(vuelo|tren|renfe|iryo|ouigo|vueling|iberia|ryanair|air europa|embarque|localizador|reserva de hotel|check-?in|booking)\\b")
    private val garage = Regex("\\b(taller|revision|neumatico|neumaticos|aceite|itv|pastillas de freno|matricula|mano de obra)\\b")
    private val shopLine = Regex("^(?:comprar|compra|falta|faltan|traer|coger)\\s*:?\\s+(.+)$")
    private val locator = Regex("\\b(?i:localizador|reserva|booking)\\s*:?\\s*([A-Z0-9]{5,8})\\b")
    /** «Mamá: …» al principio de una línea de chat (sin confundirlo con una hora como 17:30). */
    private val speaker = Regex("^[\\p{L} .'-]{1,25}:\\s+")
    private val km = Regex("\\b(\\d{1,3}(?:[.\\s]\\d{3})+|\\d{4,7})\\s*km\\b", RegexOption.IGNORE_CASE)
    private val range = Regex("^(\\d{1,2})(?::(\\d{2}))?-(\\d{1,2})(?::(\\d{2}))?$")
    private val shiftWords = mapOf("m" to "mañana", "t" to "tarde", "n" to "noche")
    private val offWords = setOf("l", "d", "x", "-", "lib", "libre", "desc", "v", "vac")

    private fun isShiftToken(t: String) = t.lowercase() in shiftWords || t.lowercase() in offWords || range.matches(t)

    /** Filas que parecen de un cuadrante: al menos 4 casillas de turno (M, T, N, L, 07-15…). */
    fun rotaRows(text: String): List<String> = text.lines().map { it.trim() }.filter { l ->
        l.split(Regex("[\\s|;\\t]+")).count { isShiftToken(it) } >= 4
    }

    /**
     * Lee el texto de una foto. [myRow]: la fila del cuadrante que la persona ha dicho que es la suya (null = preguntar si hay
     * varias; si solo una lleva su nombre, se usa esa y se dice). [jobId]: en qué empleo van los turnos (null = el primero activo).
     */
    fun read(text: String, now: LocalDateTime, d: AppData, myRow: String? = null, jobId: String? = null): PhotoReading {
        val clean = Docs.cleanOcr(text)
        val lines = clean.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return PhotoReading("Sin texto", emptyList(), note = "No se ha leído texto en la foto.")
        val norm = TextNorm.normalize(clean)
        var n = 0
        fun id() = "a${n++}"

        // 1. Cuadrante de turnos.
        val rows = rotaRows(clean)
        if (rows.size >= 2 || myRow != null) {
            val name = d.userName.trim()
            val mine = myRow ?: rows.singleOrNull { name.isNotEmpty() && TextNorm.normalize(it).contains(TextNorm.normalize(name)) }
                ?: return PhotoReading("Cuadrante de turnos", emptyList(), rows, "¿Cuál es tu fila? Elígela para ver tus turnos.")
            val days = header(lines)
            val month = monthOf(norm, now.date)
            val tokens = mine.split(Regex("[\\s|;\\t]+")).filter(::isShiftToken)
            if (days == null || days.size < tokens.size)
                return PhotoReading("Cuadrante de turnos", emptyList(), rows, "No se ve la fila de los días del mes: no se pueden poner fechas a los turnos sin inventarlas.")
            val job = d.jobs.filter { it.active }.let { l -> l.firstOrNull { it.id == jobId } ?: l.firstOrNull() }
            val types = d.shiftTypes.filter { it.jobId == job?.id }
            val acts = tokens.mapIndexedNotNull { i, t ->
                val day = runCatching { LocalDate(month.year, month.month, days[i]) }.getOrNull() ?: return@mapIndexedNotNull null
                val low = t.lowercase()
                val note = "Del cuadrante (fila: ${mine.take(40)})"
                Rota.offKind(low)?.let { k ->
                    return@mapIndexedNotNull if (job == null) null else PhotoAction(id(), PhotoActionKind.SHIFT, if (k == "Libre") "Día libre" else k, day.toString(), note = note, jobId = job.id, dayKind = k)
                }
                val r = range.matchEntire(t)
                // «24» es la medianoche: 16-24 acaba a las 00:00.
                fun hour(h: String, m: String) = if (h.toInt() > 24 || m.ifEmpty { "0" }.toInt() > 59) null else HourMin.text(kotlinx.datetime.LocalTime(h.toInt() % 24, m.ifEmpty { "0" }.toInt()))
                val type = if (r == null) Rota.type(t, types) else null
                val time = r?.let { hour(it.groupValues[1], it.groupValues[2]) } ?: type?.let { WorkCalc.clock(it.start) }
                val end = r?.let { hour(it.groupValues[3], it.groupValues[4]) } ?: type?.let { WorkCalc.clock(it.end) }
                val title = shiftWords[low]?.let { "Turno de $it" } ?: "Turno ${t}"
                PhotoAction(id(), PhotoActionKind.SHIFT, title, day.toString(), time, note = note, jobId = job?.id, endTime = if (job == null) null else end, typeId = type?.id.orEmpty())
            }
            return PhotoReading("Cuadrante de turnos", acts.map { check(it, d) }, rows,
                (if (myRow == null) "Uso la fila con tu nombre. " else "") + if (job == null) "Las horas de M, T y N no se inventan: pon la hora si la sabes. Se guardan como recordatorios: para apuntarlos en el calendario de Trabajo, crea allí tu empleo (o desbloquéalo, si está protegido)."
                else "Van al calendario de «${job.name}», con los días libres; los pluses y la alarma que tengas puestos allí cuentan solos." +
                    if (acts.any { it.dayKind == WorkCalc.WORK && it.time == null }) " Faltan horas: crea en Trabajo el turno tipo de mañana, tarde o noche y vuelve a leer la foto, o ponlas aquí." else "")
        }

        // Receta: antes que nada que pueda confundirse con sus números.
        PhotoMore.recipe(lines)?.let { return PhotoReading("Receta", listOf(check(it, d)), note = "Revisa las cantidades antes de guardarla.") }

        // 2. Reserva de viaje: cita con su fecha (si no hay fecha, no se propone cita).
        if (travel.containsMatchIn(norm)) {
            val o = lines.asSequence().map { Capture.classify(monthNames(TextNorm.normalize(it)), now) }.firstOrNull { it.due != null }
            val what = lines.firstOrNull { travel.containsMatchIn(TextNorm.normalize(it)) }?.take(60) ?: "Viaje"
            val code = locator.find(clean)?.groupValues?.get(1)
            val acts = if (o?.due == null) emptyList() else listOf(PhotoAction(id(), PhotoActionKind.EVENT, "Viaje: $what", o.due.toString(), o.time?.let(HourMin::text),
                note = code?.let { "Localizador: $it" }.orEmpty()))
            return PhotoReading("Reserva de viaje", acts.map { check(it, d) }, note = if (acts.isEmpty()) "Parece una reserva, pero no se ve la fecha." else "")
        }

        // 3. Factura de taller y 4. tique: el gasto con su total.
        val receipt = ReceiptParser.parse(clean)
        if (receipt.totalCents != null) {
            val isGarage = garage.containsMatchIn(norm)
            val kms = km.find(clean)?.groupValues?.get(1)?.filter(Char::isDigit)
            val merchant = receipt.merchant ?: lines.first().take(60)
            val note = listOfNotNull(kms?.let { "Kilómetros: $it" }, receipt.lines.takeIf { it.isNotEmpty() }?.let { "${it.size} productos en el tique" }).joinToString(" · ")
            val (car, carNote) = if (isGarage) PhotoMore.carOf(clean, d) else null to ""
            val exp = PhotoAction(id(), PhotoActionKind.EXPENSE, merchant, receipt.date ?: now.date.toString(), receipt.time, receipt.totalCents,
                if (isGarage) "Transporte" else Classify.category(merchant, false, d.merchantRules).takeIf { it in Categories.expense } ?: "Otros", note,
                // Si lo leído no suma el total, algún precio está mal leído: no se marcan solos.
                lines = if (isGarage) emptyList() else receipt.lines, keepPrices = !isGarage && receipt.lines.isNotEmpty() && receipt.consistent,
                workshop = isGarage, vehicleId = car, km = if (isGarage) kms?.toDoubleOrNull() else null)
            return PhotoReading(if (isGarage) "Factura de taller" else "Tique de compra", listOf(check(exp, d)),
                note = listOf(if (receipt.date == null) "No se ve la fecha del tique: he puesto hoy, cámbiala si no es." else "", carNote).filter { it.isNotBlank() }.joinToString(" "))
        }

        // 5. Captura de un chat o texto suelto: citas y recordatorios con fecha, y cosas que comprar.
        val acts = ArrayList<PhotoAction>()
        for (raw in lines.take(40)) {
            val l = raw.replace(speaker, "").trim()
            val nl = TextNorm.normalize(l)
            shopLine.find(nl)?.let { m ->
                // Se busca sin tildes, pero se apunta como está escrito («café», no «cafe»).
                val found = m.groupValues[1]
                val asWritten = if (nl.length == l.length && nl.endsWith(found)) l.takeLast(found.length).lowercase() else found
                asWritten.split(Regex(",| y ")).map { it.trim().trimEnd('.') }.filter { it.length >= 2 }.forEach { item ->
                    acts += PhotoAction(id(), PhotoActionKind.SHOPPING, item.replaceFirstChar { it.uppercase() })
                }
                continue
            }
            val o = Capture.classify(monthNames(nl), now)
            if (o.type == CaptureType.TASK && o.due != null) acts += PhotoAction(id(), PhotoActionKind.TASK, l.take(80), o.due.toString(), o.time?.let(HourMin::text))
        }
        return PhotoReading("Captura de texto", acts.map { check(it, d) }, note = if (acts.isEmpty()) "No hay fechas ni cosas que comprar en el texto." else "")
    }

    private fun monthNames(n: String) = Screenshots.monthNamesToNumbers(n)

    /** Fila con los días del mes (1, 2, 3…): al menos 5 números seguidos entre 1 y 31, en orden. */
    private fun header(lines: List<String>): List<Int>? = lines.map { l -> l.split(Regex("[\\s|;\\t]+")).mapNotNull { it.toIntOrNull() }.filter { it in 1..31 } }
        .firstOrNull { it.size >= 5 && it.zipWithNext().all { (a, b) -> b == a + 1 } }

    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    /** Mes del cuadrante: el que se nombra en el texto (con su año si aparece) o el actual. */
    private fun monthOf(norm: String, today: LocalDate): LocalDate {
        val i = months.indexOfFirst { Regex("\\b$it\\b").containsMatchIn(norm) }
        if (i < 0) return LocalDate(today.year, today.month, 1)
        val year = Regex("\\b(20\\d{2})\\b").find(norm)?.groupValues?.get(1)?.toInt()
            ?: if (i + 1 < today.monthNumber - 6) today.year + 1 else today.year
        return LocalDate(year, i + 1, 1)
    }

    private fun sameTask(a: PhotoAction, t: String, d: AppData) = d.tasks.firstOrNull { TextNorm.normalize(it.title) == t && it.due == a.date }?.let { "Ya tienes «${it.title}» ese día." }

    /** Marca repetidos (sin marcar) y choques de hora (marcados, con aviso). */
    fun check(a: PhotoAction, d: AppData): PhotoAction {
        val t = TextNorm.normalize(a.title)
        val dup = when (a.kind) {
            PhotoActionKind.EXPENSE -> d.movements.firstOrNull { m ->
                !m.income && m.cents == a.cents && a.date != null && runCatching { kotlin.math.abs(LocalDate.parse(m.date).daysUntil(LocalDate.parse(a.date))) <= 1 }.getOrDefault(false)
            }?.let { "Ya hay un gasto de ${Format.money(it.cents)} el ${Format.date(it.date)}" + (if (it.source.startsWith("applepay") || it.source.startsWith("pay:")) " (de Apple Pay)" else "") + "." }
            PhotoActionKind.SHIFT -> if (a.jobId == null) sameTask(a, t, d) else d.workShifts.firstOrNull { s ->
                s.jobId == a.jobId && !WorkMore.isOvertime(s) && Days.parse(a.date) in Rota.days(s)
            }?.let { "Ese día ya tiene algo apuntado en Trabajo (${if (it.sensitive) "protegido" else it.kind.lowercase()})." }
            PhotoActionKind.TASK -> sameTask(a, t, d)
            PhotoActionKind.EVENT -> d.events.firstOrNull { TextNorm.normalize(it.title) == t && it.date == a.date }?.let { "Ya tienes «${it.title}» ese día." }
            PhotoActionKind.SHOPPING -> d.shopping.firstOrNull { !it.done && TextNorm.normalize(it.title) == t }?.let { "Ya está en la lista de la compra." }
            PhotoActionKind.PANTRY -> d.records.firstOrNull { it.kind == "pantry" && !it.done && TextNorm.normalize(it.title) == t }?.let { "Ya tienes «${it.title}» en la despensa." }
            PhotoActionKind.RECIPE -> d.records.firstOrNull { it.kind == "recipe" && TextNorm.normalize(it.title) == t }?.let { "Ya tienes la receta «${it.title}»." }
        }
        val clash = if (dup == null && a.date != null && a.time != null && (a.kind == PhotoActionKind.SHIFT || a.kind == PhotoActionKind.TASK || a.kind == PhotoActionKind.EVENT))
            d.tasks.firstOrNull { it.due == a.date && it.time == a.time && !it.done }?.let { "Coincide con «${it.title}» a las ${a.time}." }
                ?: d.events.firstOrNull { it.date == a.date && it.time == a.time }?.let { "Coincide con «${it.title}» a las ${a.time}." }
        else null
        return a.copy(checked = dup == null && a.checked, duplicate = dup, conflict = clash)
    }

    /** Sección (nodo) en la que se guarda cada tipo: si está protegida, los avisos no enseñan lo que ya hay. */
    fun nodeOf(k: PhotoActionKind) = when (k) {
        PhotoActionKind.EXPENSE -> "finance.main"
        PhotoActionKind.TASK, PhotoActionKind.SHIFT -> "agenda.reminders"
        PhotoActionKind.EVENT -> "agenda.countdown"
        PhotoActionKind.SHOPPING -> "shopping.list"
        PhotoActionKind.PANTRY -> "home.pantry"
        PhotoActionKind.RECIPE -> "home.recipes"
    }

    /**
     * Con secciones protegidas sin desbloquear, el aviso de repetido o de choque no dice importes ni títulos (se sigue
     * detectando, para no duplicar). Los choques se miran en tareas y cuentas atrás: se ocultan si cualquiera está protegida.
     */
    fun redact(list: List<PhotoAction>, locked: Set<String>): List<PhotoAction> = list.map { a ->
        val family = "family.people" in locked // sus cumpleaños y acontecimientos también son cuentas atrás
        val dupHidden = (if (a.jobId != null) "work.main" else nodeOf(a.kind)) in locked || (family && a.kind == PhotoActionKind.EVENT)
        val clashHidden = "agenda.reminders" in locked || "agenda.countdown" in locked || family
        a.copy(
            duplicate = a.duplicate?.let { if (dupHidden) "Puede que ya esté apuntado (la sección está protegida)." else it },
            conflict = a.conflict?.let { if (clashHidden) "Puede coincidir con algo de tu agenda (está protegida)." else it },
        )
    }

    /** Lo marcado que se ha apuntado por otro lado desde que se leyó la foto ([d]: los datos de ahora) queda sin marcar y con su aviso. */
    fun again(list: List<PhotoAction>, done: Set<String>, d: AppData): List<PhotoAction> = list.map { a ->
        if (!a.checked || a.id in done || a.duplicate != null) a else check(a, d).takeIf { it.duplicate != null } ?: a
    }

    /** Sus textos nombran un empleo o un vehículo de una sección protegida. */
    fun covers(a: PhotoAction, locked: Set<String>): Boolean = (a.jobId != null && "work.main" in locked) || (a.workshop && "garage.vehicles" in locked)

    /** [a] para enseñarla cuando sus secciones se han vuelto a proteger: sin nombres, horas ni notas de ellas. Lo que se guarda es [a]. */
    fun cover(a: PhotoAction, locked: Set<String>): PhotoAction = redact(listOf(a), locked).first().let {
        if (!covers(a, locked)) it else if (a.jobId != null) it.copy(title = "Turno (Trabajo está protegido)", time = null, endTime = null, note = "") else it.copy(note = "")
    }

    /** Qué falta para guardar una acción (null = se puede). */
    fun problem(a: PhotoAction): String? = when {
        a.title.isBlank() -> "Falta el título."
        a.kind == PhotoActionKind.EXPENSE && (a.cents == null || a.cents <= 0) -> "Falta el importe."
        a.kind in setOf(PhotoActionKind.EXPENSE, PhotoActionKind.EVENT, PhotoActionKind.SHIFT) && Format.parseDate(a.date.orEmpty()) == null -> "Falta la fecha."
        listOfNotNull(a.time, a.endTime).any { HourMin.parse(it) == null } -> "La hora no es válida."
        a.jobId != null && a.dayKind == WorkCalc.WORK && (a.time == null || a.endTime == null) -> "Faltan la entrada y la salida."
        a.jobId != null && a.dayKind == WorkCalc.WORK && a.time == a.endTime -> "La entrada y la salida son iguales."
        else -> null
    }
}

/** Lo creado de una vez, para poder deshacerlo: tipo, id y cómo quedó (si después se edita, no se deshace). */
data class PhotoBatch(val created: List<Triple<PhotoActionKind, String, String>>, val actionIds: List<String> = emptyList(),
    /** Por gasto creado, lo apuntado además en un vehículo. */
    val cars: Map<String, CarUndo> = emptyMap())

data class PhotoApply(val done: Set<String>, val failed: Map<String, String>, val batch: PhotoBatch, val saved: Boolean)

/**
 * Guarda las acciones marcadas que aún no estaban hechas ([already]): así reintentar no duplica. Cada una por separado: si una
 * falla, las demás siguen. Si lo apuntado no llegó al disco, llamar otra vez con las mismas [already] solo reintenta escribirlo. [write] solo se cambia en las pruebas (para simular un fallo de escritura).
 */
fun Store.applyPhotoActions(actions: List<PhotoAction>, already: Set<String> = emptySet(), write: (PhotoAction) -> Pair<PhotoActionKind, String> = { savePhotoAction(it) }): PhotoApply {
    val done = HashSet(already)
    val failed = LinkedHashMap<String, String>()
    val created = ArrayList<Triple<PhotoActionKind, String, String>>()
    val ids = ArrayList<String>()
    val cars = LinkedHashMap<String, CarUndo>()
    for (a in actions.filter { it.checked && it.id !in already }) {
        PhotoActions.problem(a)?.let { failed[a.id] = it; continue }
        runCatching { write(a) }
            .onSuccess { (k, id) -> done += a.id; ids += a.id; snapshot(k, id)?.let { created += Triple(k, id, it) }; if (k == PhotoActionKind.EXPENSE && a.vehicleId != null) addCarCost(a)?.let { cars[id] = it } }
            .onFailure { failed[a.id] = it.message ?: "No se ha podido guardar." }
    }
    return PhotoApply(done, failed, PhotoBatch(created, ids, cars), saved = flush())
}

private fun Store.snapshot(k: PhotoActionKind, id: String): String? = data.value.let { d ->
    when (k) {
        PhotoActionKind.TASK -> d.tasks.firstOrNull { it.id == id }?.toString()
        PhotoActionKind.SHIFT -> (d.workShifts.firstOrNull { it.id == id } ?: d.tasks.firstOrNull { it.id == id })?.toString()
        PhotoActionKind.EVENT -> d.events.firstOrNull { it.id == id }?.toString()
        PhotoActionKind.EXPENSE -> d.movements.firstOrNull { it.id == id }?.toString()
        PhotoActionKind.SHOPPING -> d.shopping.firstOrNull { it.id == id }?.toString()
        PhotoActionKind.PANTRY, PhotoActionKind.RECIPE -> d.records.firstOrNull { it.id == id }?.toString()
    }
}

internal fun Store.savePhotoAction(a: PhotoAction): Pair<PhotoActionKind, String> = if (a.jobId != null) a.kind to savePhotoShift(a) else when (a.kind) {
    PhotoActionKind.TASK, PhotoActionKind.SHIFT -> a.kind to saveTask(TaskItem("", a.title, a.date, createdAt = Store.now(), time = a.time,
        notes = listOf(a.note, "Desde «Foto a realidad».").filter { it.isNotBlank() }.joinToString("\n")))
    PhotoActionKind.EVENT -> {
        val before = data.value.events.map { it.id }.toSet()
        saveEvent(null, a.title, a.date!!)
        val id = data.value.events.first { it.id !in before }.id
        if (a.time != null) update { d -> d.copy(events = d.events.map { if (it.id == id) it.copy(time = a.time) else it }) }
        PhotoActionKind.EVENT to id
    }
    PhotoActionKind.EXPENSE -> {
        val id = newKey()
        check(a.vehicleId == null || data.value.records.any { it.id == a.vehicleId && it.kind == "vehicle" }) { "Ese vehículo ya no existe." }
        // El mismo origen que usa el garaje: así no se duplica si se apunta también desde allí.
        val source = a.vehicleId?.let { "vcost:$it:${a.date}:${carEntry(a).note}:${a.cents}" }?.takeIf { s -> data.value.movements.none { it.source == s } } ?: "foto:$id"
        update { d -> d.copy(movements = d.movements + Movement(id, a.cents!!, false, a.category, listOf(a.title, a.note).filter { it.isNotBlank() }.joinToString(" · ").take(IncomingLinks.MAX_NOTE),
            a.date!!, Store.now(), source = source, merchant = a.title.take(IncomingLinks.MAX_MERCHANT)),
            prices = if (!a.keepPrices) d.prices else (d.prices + PriceHistory.points(a.lines, a.title, a.date, id)).takeLast(5_000)) }
        PhotoActionKind.EXPENSE to id
    }
    PhotoActionKind.SHOPPING -> {
        val before = data.value.shopping.map { it.id }.toSet()
        addShopping(a.title, "")
        PhotoActionKind.SHOPPING to data.value.shopping.first { it.id !in before }.id
    }
    PhotoActionKind.PANTRY -> a.kind to savePantry(a)
    PhotoActionKind.RECIPE -> a.kind to saveRecipe(a)
}

private fun Store.savePhotoShift(a: PhotoAction): String {
    check(data.value.jobs.any { it.id == a.jobId }) { "Ese empleo ya no existe." }
    val work = a.dayKind == WorkCalc.WORK
    val start = a.time?.takeIf { work }?.let(WorkCalc::parseTime); val end = a.endTime?.takeIf { work }?.let(WorkCalc::parseTime)
    // Si se han cambiado las horas a mano, ya no es ese turno tipo (ni su pausa).
    val type = data.value.shiftTypes.firstOrNull { it.id == a.typeId && it.start == start && it.end == end }
    return saveShift(WorkShift("", a.jobId!!, a.date!!, a.dayKind, start = start, end = end, breakMin = type?.breakMin ?: 0, rate = if (work) "Normal" else "",
        note = "Desde «Foto a realidad».", typeId = type?.id.orEmpty()))
}

/**
 * Deshace una tanda: quita (a «Eliminados recientemente») solo lo que creó y sigue igual. Lo editado después se queda y se dice;
 * lo de antes y los demás avisos no se tocan. Devuelve (quitados, conservados por estar editados).
 */
fun Store.undoPhotoBatch(b: PhotoBatch): Pair<Int, Int> {
    var removed = 0; var kept = 0
    for ((k, id, snap) in b.created) {
        val now = snapshot(k, id) ?: continue
        if (now != snap) { kept++; continue }
        when (k) {
            PhotoActionKind.TASK -> deleteTask(id)
            PhotoActionKind.SHIFT -> if (data.value.workShifts.any { it.id == id }) deleteShift(id) else deleteTask(id)
            PhotoActionKind.EVENT -> deleteEvent(id)
            PhotoActionKind.EXPENSE -> { deleteMovement(id); update { d -> d.copy(prices = d.prices.filterNot { it.movementId == id }) }; b.cars[id]?.let { undoCarCost(it) } }
            PhotoActionKind.SHOPPING -> deleteShopping(id)
            PhotoActionKind.PANTRY, PhotoActionKind.RECIPE -> deleteRec(id)
        }
        removed++
    }
    return removed to kept
}
