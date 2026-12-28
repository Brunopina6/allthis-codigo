package com.allthis.ios.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.roundToInt

/** Secciones de AllThis hechas con registros (mismo contenido que en Android). */
object RecordSpecs {
    private fun t(label: String = "Nombre") = FieldSpec(Field.TITLE, label, required = true)
    private fun f(field: Field, label: String, vararg options: String, multiline: Boolean = false) = FieldSpec(field, label, options.toList(), multiline)

    private fun money(c: Long?) = c?.let { Format.money(it) }.orEmpty()
    private fun num(d: Double?) = d?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString().replace('.', ',') }.orEmpty()
    private fun join(vararg parts: String) = parts.filter { it.isNotBlank() }.joinToString(" · ")

    /** Riego, mantenimiento, «última vez»: cada N días desde la última fecha. */
    private fun everyBadge(r: Rec, today: LocalDate, okWord: String, dueWord: String): Badge? {
        val next = Days.plus(r.date, r.everyDays)
        if (r.date == null) return if (r.everyDays != null) Badge(dueWord, Tone.WARN) else null
        val since = Days.since(r.date, today) ?: return null
        val left = Days.until(next, today)
        return when {
            left == null -> Badge("Hace $since días", Tone.INFO)
            left < 0 -> Badge("$dueWord (${-left} d de retraso)", Tone.BAD)
            left == 0 -> Badge("$dueWord hoy", Tone.WARN)
            left == 1 -> Badge("Mañana", Tone.INFO)
            else -> Badge("$okWord · en $left días", Tone.GOOD)
        }
    }

    /**
     * Aviso de lo que se repite cada N días. Lo atrasado se avisa hoy (no se pierde); lo que nunca se hizo y tiene
     * periodo, también hoy (como el riego de Android, que toca desde el día en que se apunta).
     */
    private fun everyReminder(r: Rec, today: LocalDate, text: String): Pair<String, String>? {
        val next = Days.plus(r.date, r.everyDays) ?: if (r.date == null && r.everyDays != null) today.toString() else return null
        return maxOf(next, today.toString()) to "$text: ${r.title}"
    }

    private fun ex(key: String, label: String, type: ExtraType = ExtraType.TEXT, options: List<String> = emptyList(), hint: String? = null) =
        FieldSpec(Field.EXTRA, label, options, key = key, extraType = type, hint = hint)

    // ---------------- Agenda ----------------
    val routines = KindSpec(
        "routine", "Rutinas", "Añadir rutina",
        listOf(t(), f(Field.STATUS, "Tipo", "Mañana", "Noche", "Trabajo", "Limpieza", "Estudio", "Deporte", "Otra"),
            ex(RoutineDays.DAYS, "Qué días", ExtraType.CHOICE, RoutineDays.options), ex(RoutineDays.TIME, "Hora del aviso (HH:MM, opcional)", hint = "Con hora, te aviso los días que toca si no la has hecho."),
            ex(RoutineSteps.NAG, "Si no la haces, insistir", ExtraType.CHOICE, RoutineSteps.nagOptions, hint = "Insiste como mucho 6 veces y nunca en tus horas de descanso. Al marcarla hecha, deja de insistir."),
            f(Field.NOTE, "Pasos (uno por línea)", multiline = true)),
        action = "Hecha hoy",
        badge = { r, today ->
            val streak = RoutineDays.streak(r, today)
            val s = if (streak > 1) " · racha de $streak" else ""
            val steps = RoutineSteps.steps(r).size
            val marked = RoutineSteps.done(r, today).size
            when {
                !RoutineDays.isDue(r, today) -> Badge("Hoy no toca$s", Tone.INFO)
                r.history.contains(today.toString()) -> Badge("Hecha hoy$s", Tone.GOOD)
                else -> Badge("Pendiente hoy" + (RoutineDays.time(r)?.let { " · ${HourMin.text(it)}" } ?: "") +
                    (if (marked > 0) " · $marked de $steps pasos" else "") + s, Tone.WARN)
            }
        },
        subtitle = { r -> join(r.status, r.x(RoutineDays.DAYS).takeIf { it.isNotBlank() && it != RoutineDays.options.first() }.orEmpty(),
            "${RoutineDays.steps(r)} pasos".takeIf { r.note.isNotBlank() }.orEmpty()) },
        sortKey = { r, today -> (if (RoutineDays.isDue(r, today)) "0" else "1") + (r.x(RoutineDays.TIME).ifBlank { "99" }) + r.title.lowercase() },
        summary = { l, today -> l.filter { RoutineDays.isDue(it, today) }.let { due -> "Hoy: ${due.count { it.history.contains(today.toString()) }} de ${due.size} hechas" } },
    )
    val errands = KindSpec(
        "errand", "Gestiones", "Añadir gestión",
        listOf(t("Gestión"), FieldSpec(Field.STATUS, "Estado", ErrandCalc.statuses), ex(ErrandCalc.PRIORITY, "Prioridad", ExtraType.CHOICE, ErrandCalc.priorities), f(Field.DATE, "Plazo"),
            f(Field.PERSON, "Contacto"), f(Field.PLACE, "Expediente o referencia"),
            ex(ErrandCalc.SENT, "Presentada o esperando desde", ExtraType.DATE, hint = "Se pone sola al pasar a «Presentada», «En trámite» o «Esperando respuesta». Puedes cambiarla."), ex(ErrandCalc.RESPONSE_DAYS, "Días para recibir respuesta", ExtraType.NUMBER, hint = "Pasados esos días te aviso de que no hay respuesta."),
            f(Field.NOTE, "Próxima acción", multiline = true)),
        doneLabel = "Resuelta",
        badge = { r, today -> ErrandCalc.badge(r, today) },
        subtitle = { r -> join(r.status, r.note.lineSequence().firstOrNull().orEmpty()) },
        sortKey = { r, _ -> (if (ErrandCalc.closed(r)) "1" else "0") + ErrandCalc.rank(r) + (r.date ?: "9999") },
        reminder = { r, _ -> if (!ErrandCalc.closed(r) && r.date != null) r.date to "Plazo de «${r.title}»" else null },
    )
    val lastTime = KindSpec(
        "lasttime", "Última vez", "Añadir actividad",
        listOf(t("Actividad"), f(Field.DATE, "Última vez"), f(Field.EVERY_DAYS, "Repetir cada (número, opcional)"),
            ex(LastTimeEvery.UNIT, "En", ExtraType.CHOICE, LastTimeEvery.units, hint = "Por ejemplo, 3 y «Meses» es cada 3 meses."),
            ex(Turns.KEY, "Turnos entre (opcional)", hint = "Nombres separados por comas, en orden. Cada vez que se marca hecha, le toca a la siguiente persona."), f(Field.NOTE, "Nota", multiline = true)),
        action = "Hecho hoy",
        badge = { r, today -> LastTimes.badge(r, today) },
        subtitle = { r ->
            val today = Format.today()
            r.date?.let { "Última: ${Format.date(it)} (${LastTimes.since(Days.parse(it), today).lowercase()})" + (LastTimeEvery.label(r)?.let { l -> " · $l" } ?: "") +
                (LastTimes.averageDays(r)?.let { a -> " · media: cada $a días" } ?: "") }.let { it ?: "Sin hacer todavía" } + (Turns.next(r)?.let { " · le toca a $it" } ?: "")
        },
        sortKey = { r, _ -> LastTimeEvery.next(r)?.toString() ?: r.date ?: "0000" },
        reminder = { r, today ->
            // Lo atrasado se avisa hoy; lo que nunca se hizo y tiene periodo, también hoy.
            val next = LastTimeEvery.next(r)?.toString() ?: if (r.date == null && r.everyDays != null) today.toString() else null
            next?.let { maxOf(it, today.toString()) to "Ya toca: ${r.title}" + (Turns.next(r)?.let { n -> " (le toca a $n)" } ?: "") }
        },
    )
    val habits = KindSpec(
        "habit", "Hábitos", "Añadir hábito",
        listOf(t("Hábito"), f(Field.NOTE, "Nota", multiline = true)),
        action = "Hecho hoy",
        badge = { r, today -> Days.streak(r.history, today).let { s -> if (s > 0) Badge("Racha: $s día${if (s == 1) "" else "s"}", Tone.GOOD) else Badge("Sin racha", Tone.INFO) } },
        subtitle = { r ->
            val today = Format.today()
            join("Hecho ${r.history.size} veces", HabitCalc.best(r.history).takeIf { it > 1 }?.let { "mejor racha: $it" }.orEmpty(),
                "${HabitCalc.doneInLast(r.history, today)} de los últimos 7 días")
        },
        summary = { l, today -> "Hoy: ${l.count { it.history.contains(today.toString()) }} de ${l.size} hábitos" },
    )
    val goals = KindSpec(
        "goal", "Objetivos", "Añadir objetivo",
        listOf(t("Objetivo"), f(Field.NUMBER, "Llevo"), f(Field.TARGET, "Meta"), f(Field.UNIT, "Unidad (km, €, libros…)"), f(Field.DATE, "Fecha límite"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Conseguido",
        badge = { r, today ->
            val p = r.number ?: 0.0
            val tg = r.target
            val left = Days.until(r.date, today)
            when {
                r.done || (tg != null && tg > 0 && p >= tg) -> Badge("¡Conseguido!", Tone.GOOD)
                left != null && left < 0 -> Badge("Pasó la fecha" + (if (tg != null && tg > 0) " · ${HabitCalc.percent(p, tg)} %" else ""), Tone.BAD)
                tg != null && tg > 0 -> Badge("${HabitCalc.percent(p, tg)} %" + (left?.let { " · ${Days.inDays(it)}" } ?: ""), if (left != null && left <= 7) Tone.WARN else Tone.INFO)
                else -> null
            }
        },
        subtitle = { r -> join("${num(r.number ?: 0.0)} de ${num(r.target)} ${r.unit}".takeIf { r.target != null }.orEmpty(), r.date?.let { "hasta ${Format.date(it)}" }.orEmpty()) },
    )

    // ---------------- Mi mente ----------------
    val journal = KindSpec(
        "journal", "Diario", "Escribir entrada",
        listOf(f(Field.DATE, "Día"), t("Título"), f(Field.STATUS, "Ánimo", "Muy bien", "Bien", "Normal", "Regular", "Mal"), f(Field.NOTE, "Qué pasó", multiline = true),
            f(Field.TAGS, "Etiquetas (separadas por comas)")),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.status, r.note.lineSequence().firstOrNull().orEmpty()) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, today ->
            val ago = listOf(1, 2, 5).mapNotNull { y -> l.filter { e -> Days.parse(e.date)?.let { it.month == today.month && it.day == today.day && it.year == today.year - y } == true }.takeIf { it.isNotEmpty() }?.let { "hace $y año${if (y == 1) "" else "s"}: ${it.first().title}" } }
            if (ago.isEmpty()) "${l.size} entradas" else "Un día como hoy, " + ago.joinToString("; ")
        },
    )
    val inbox = KindSpec(
        "inbox", "Bandeja", "Apuntar algo",
        listOf(t("Lo que tienes en la cabeza"), f(Field.NOTE, "Detalles", multiline = true)),
        doneLabel = "Procesado",
        // Como las pestañas de Android: pendientes primero, luego procesados y al final lo archivado (que no cuenta como pendiente).
        badge = { r, _ -> when { r.done -> Badge("Procesado", Tone.GOOD); InboxExtra.archived(r) -> Badge("Archivado", Tone.INFO); else -> null } },
        sortKey = { r, _ -> (when { InboxExtra.archived(r) && !r.done -> "2"; r.done -> "1"; else -> "0" }) + invert(r.createdAt.toString().padStart(15, '0')) },
        summary = { l, _ -> "${l.count(InboxExtra::pending)} sin procesar" + l.count { InboxExtra.archived(it) && !it.done }.let { if (it > 0) " · $it archivado${if (it == 1) "" else "s"}" else "" } },
    )

    // ---------------- Archivos ----------------
    val documents = KindSpec(
        "document", "Documentos", "Añadir documento",
        listOf(t("Documento"), f(Field.STATUS, "Categoría", "Identidad", "Coche", "Casa", "Salud", "Trabajo", "Banco", "Seguros", "Otros"),
            f(Field.PLACE, "Número o referencia"), f(Field.END_DATE, "Caduca"), f(Field.NOTE, "Dónde está o nota", multiline = true)),
        badge = { r, today -> Days.dueBadge(r.endDate, today, "Caduca", 30) },
        subtitle = { r -> join(r.status, r.place) },
        sortKey = { r, _ -> r.endDate ?: "9999" },
        reminder = { r, _ -> Days.plus(r.endDate, -30)?.let { it to "«${r.title}» caduca en 30 días" } },
    )
    /** Seguros (9-dic): las primas van en [Rec.entries] y los avisos por etapas los da [Insurance.reminders]. */
    val insurance = KindSpec(
        Insurance.KIND, "Seguros", "Añadir seguro",
        listOf(t("Nombre (p. ej. Seguro del hogar)"), FieldSpec(Field.STATUS, "Tipo", Insurance.types), ex(Insurance.COMPANY, "Compañía"),
            ex(Insurance.POLICY, "Número de póliza"), f(Field.END_DATE, "Vencimiento"),
            ex(Insurance.PAY, "Forma de pago", ExtraType.CHOICE, Insurance.payments),
            ex(Insurance.PHONE, "Teléfono de asistencia", hint = "Sale un botón «Llamar» en la ficha."),
            f(Field.NOTE, "Nota (coberturas, franquicia…)", multiline = true)),
        doneLabel = "Dado de baja",
        badge = { r, today -> Insurance.badge(r, today) },
        subtitle = { r -> join(r.status, Insurance.company(r), Insurance.policy(r).takeIf { it.isNotBlank() }?.let { "nº $it" }.orEmpty(), Insurance.premiumText(r).orEmpty()) },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + (r.endDate ?: "9999") },
        summary = { l, _ -> l.filter { !it.done }.let { a -> "${a.size} seguro${if (a.size == 1) "" else "s"} · ${Format.money(a.sumOf { Insurance.current(it) ?: 0 })} al año" } },
        dateStartsToday = false,
    )

    // ---------------- Finanzas ----------------
    val debts = KindSpec(
        "debt", "Préstamos", "Añadir préstamo",
        listOf(f(Field.PERSON, "Persona"), f(Field.STATUS, "Quién debe", "Me debe", "Le debo"), f(Field.AMOUNT, "Importe (€)"), t("Concepto"), f(Field.DATE, "Fecha"), f(Field.END_DATE, "Devolver antes de")),
        doneLabel = "Devuelto",
        badge = { r, today -> if (r.done) Badge("Devuelto", Tone.GOOD) else Days.dueBadge(r.endDate, today, "Vence", 3) ?: Badge(r.status, if (r.status == "Le debo") Tone.WARN else Tone.INFO) },
        subtitle = { r -> join(r.person, money(r.amountCents), r.status, if (Debts.paid(r) > 0 && !r.done) "queda ${Format.money(Debts.left(r))}" else "") },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + r.person.lowercase() },
        summary = { l, _ ->
            val open = l.filter { !it.done }
            val owed = open.filter { it.status != "Le debo" }.sumOf { Debts.left(it) }
            val owe = open.filter { it.status == "Le debo" }.sumOf { Debts.left(it) }
            val perPerson = open.groupBy { it.person.trim() }.map { (p, xs) -> p to xs.sumOf { Debts.left(it) * if (it.status == "Le debo") -1 else 1 } }
                .filter { it.second != 0L }.joinToString("\n") { (p, c) -> "${p.ifBlank { "Sin nombre" }}: " + if (c > 0) "te debe ${Format.money(c)}" else "le debes ${Format.money(-c)}" }
            "Te deben ${Format.money(owed)} · Debes ${Format.money(owe)}" + if (perPerson.isNotBlank()) "\n$perPerson" else ""
        },
        reminder = { r, _ -> if (!r.done && r.endDate != null) r.endDate to "Devolución: ${r.title} (${r.person})" else null },
    )
    val subscriptions = KindSpec(
        "subscription", "Suscripciones", "Añadir suscripción",
        listOf(t("Servicio"), f(Field.AMOUNT, "Precio (€)"), f(Field.STATUS, "Cada", "Mes", "Año", "Semana", "Trimestre"), f(Field.DATE, "Próximo cobro"),
            ex(SubMath.CATEGORY, "Categoría del cobro", ExtraType.CHOICE, Categories.expense, hint = "Sin elegir: «Suscripciones»."),
            ex(SubMath.SINCE, "Alta (desde)", ExtraType.DATE, hint = "Para calcular lo pagado desde el principio."),
            ex(SubMath.TRIAL, "Fin de la prueba gratis", ExtraType.DATE), ex(SubMath.REMIND, "Aviso", ExtraType.CHOICE, SubMath.remindOptions),
            f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Dada de baja",
        badge = { r, today ->
            val trial = Days.parse(r.extra[SubMath.TRIAL])?.takeIf { it >= today }
            when {
                r.done -> Badge("De baja", Tone.INFO)
                SubMath.paused(r) -> Badge("En pausa", Tone.INFO)
                trial != null -> Days.dueBadge(trial.toString(), today, "Fin de la prueba", 3) ?: Badge("En prueba", Tone.INFO)
                else -> Days.dueBadge(Subs.next(r, today)?.toString() ?: r.date, today, "Cobro", 3)
            }
        },
        subtitle = { r -> join(money(r.amountCents), r.status.ifBlank { "Mes" }.let { "al $it".lowercase() }, "${Format.money(SubMath.yearly(r))} al año") },
        summary = { l, _ ->
            // Las dadas de baja y las que están en pausa no suman (Android solo cuenta las activas y en prueba).
            val live = l.filter(SubMath::counts)
            val paused = l.count { !it.done && SubMath.paused(it) }
            "Unos ${Format.money(live.sumOf { Subs.monthly(it) })} al mes · ${Format.money(live.sumOf { SubMath.yearly(it) })} al año" +
                if (paused > 0) " · $paused en pausa" else ""
        },
        // Cobro (o fin de la prueba) el mismo día o 2 días antes, como el «Avisar antes» de Android.
        reminder = { r, today -> SubMath.reminder(r, today) },
    )
    val budgets = KindSpec(
        "budget", "Presupuestos", "Añadir presupuesto",
        listOf(FieldSpec(Field.TITLE, "Categoría", listOf(Budgets.ALL) + Categories.expense, required = true), f(Field.AMOUNT, "Límite al mes (€)"),
            ex(BudgetThresholds.KEY, "Avisar al (%)", hint = "Porcentajes separados por comas; vacío = 50, 80 y 100."),
            ex(Budgets.SINCE, "Acumular desde", ExtraType.DATE, hint = "Como un sobre: lo que sobre o falte pasa al mes siguiente, desde el mes de esta fecha y con el límite de ahora. Vacío = cada mes empieza de cero.")),
        subtitle = { r -> "Límite ${money(r.amountCents)} al mes · aviso al ${BudgetThresholds.of(r).joinToString(", ")} %" +
            (Days.parse(r.extra[Budgets.SINCE].orEmpty())?.let { " · acumula desde ${Format.month(it.year, it.month.ordinal + 1).lowercase()}" } ?: "") },
    )
    val loans = KindSpec(
        "loan", "Préstamos e hipotecas", "Añadir préstamo o hipoteca",
        listOf(t("Nombre"), f(Field.STATUS, "Tipo", "Préstamo", "Hipoteca"), f(Field.PERSON, "Banco o entidad"), f(Field.AMOUNT, "Capital prestado (€)"),
            f(Field.NUMBER, "Interés anual TIN (%)"), ex(LoanEvents.RATE_TYPE, "Tipo de interés", ExtraType.CHOICE, LoanEvents.rateTypes),
            f(Field.TARGET, "Plazo (meses)"), f(Field.DATE, "Primera cuota"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Cancelado",
        badge = { r, today ->
            val t = LoanCalc.of(r)
            when {
                r.done -> Badge("Cancelado", Tone.INFO)
                t == null -> Badge("Faltan datos para el cuadro", Tone.WARN)
                else -> t.next(today)?.let { n -> Badge("Cuota ${Format.money(n.payment)} · ${Days.inDays(Days.until(n.date.toString(), today) ?: 0)}", Tone.INFO) } ?: Badge("Pagado", Tone.GOOD)
            }
        },
        subtitle = { r -> join(r.person, money(r.amountCents), r.number?.let { "${num(it)} %" }.orEmpty(), r.target?.let { "${num(it)} meses" }.orEmpty()) },
        summary = { l, today ->
            val open = l.filter { !it.done }.mapNotNull { r -> LoanCalc.of(r)?.let { r to it } }
            if (open.isEmpty()) null else "Pendiente: ${Format.money(open.sumOf { (r, t) -> LoanInput.pending(r, t, today) })} · Cuotas al mes: ${Format.money(open.sumOf { it.second.payment })}"
        },
    )

    // ---------------- Trabajo ----------------
    val shifts = KindSpec(
        "shift", "Turnos", "Añadir día",
        listOf(f(Field.DATE, "Día"), f(Field.STATUS, "Turno", "Mañana", "Tarde", "Noche", "Partido", "Libre", "Vacaciones", "Baja", "Festivo"), f(Field.NUMBER, "Horas"),
            f(Field.TARGET, "Horas extra"), FieldSpec(Field.TITLE, "Nota corta"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "${num(it)} h" }.orEmpty(), r.target?.takeIf { it > 0 }?.let { "+${num(it)} h extra" }.orEmpty()) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, today ->
            val m = l.filter { it.date?.startsWith(today.toString().take(7)) == true }
            "Este mes: ${num(m.sumOf { it.number ?: 0.0 })} h · ${num(m.sumOf { it.target ?: 0.0 })} h extra · ${m.count { it.status == "Vacaciones" }} días de vacaciones"
        },
    )
    val payslips = KindSpec(
        "payslip", "Nóminas", "Añadir nómina",
        listOf(t("Mes"), f(Field.AMOUNT, "Neto (€)"), f(Field.TARGET, "Bruto (€)"), f(Field.DATE, "Fecha de cobro"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> join(money(r.amountCents), r.target?.let { "bruto ${num(it)} €" }.orEmpty(), if (r.extra["extraPay"] == "1") "paga extra" else "",
            if (WorkMore.payslipMismatch(r) != null) "bruto − deducciones no cuadra con el neto" else "") },
        sortKey = { r, _ -> invert(r.date ?: "") },
    )
    /** Certificados 10-T (11-dic): uno por año y empresa. Se listan aquí (y se protegen con Trabajo), pero «Añadir» y abrir uno llevan a la pantalla «Certificado 10-T» (App.kt), no al editor genérico. */
    val certs10t = KindSpec(
        Cert10TLogic.KIND, "Certificados 10-T", "Añadir certificado 10-T",
        listOf(t("Año y empresa"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> Cert10TLogic.subtitle(r) },
        sortKey = { r, _ -> invert(r.extra["year"] ?: "") },
    )

    // ---------------- Mi garaje ----------------
    val vehicles = KindSpec(
        "vehicle", "Vehículos", "Añadir vehículo",
        listOf(t("Vehículo"), f(Field.PLACE, "Matrícula"), f(Field.NUMBER, "Kilómetros"), f(Field.DATE, "Próxima ITV"), f(Field.END_DATE, "Vence el seguro"),
            f(Field.TARGET, "Próximo mantenimiento (km)"), f(Field.NOTE, "Nota", multiline = true)),
        badge = { r, today ->
            if (GarageMore.archived(r)) Badge("Archivado", Tone.INFO) else {
                val b = listOfNotNull(Days.dueBadge(r.date, today, "ITV", 30), Days.dueBadge(r.endDate, today, "Seguro", 30))
                b.minByOrNull { it.tone.ordinal.let { o -> when (it.tone) { Tone.BAD -> 0; Tone.WARN -> 1; else -> 2 } } }
            }
        },
        subtitle = { r -> join(r.place, r.number?.let { "${num(it)} km" }.orEmpty(), r.target?.let { "mantenimiento a ${num(it)} km" }.orEmpty()) },
        // Los archivados, al final (como `ORDER BY archived, name` de Android).
        sortKey = { r, _ -> (if (GarageMore.archived(r)) "1" else "0") + r.title.lowercase() },
        // Los avisos de ITV, seguro e impuesto van por etapas (Garaje), configurables.
    )
    val fuel = KindSpec(
        "refuel", "Repostajes", "Añadir repostaje",
        listOf(f(Field.DATE, "Día"), FieldSpec(Field.TITLE, "Vehículo"), f(Field.NUMBER, "Litros"), f(Field.AMOUNT, "Importe (€)"), f(Field.TARGET, "Kilómetros del coche"), f(Field.PLACE, "Gasolinera")),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "${num(it)} L" }.orEmpty(), money(r.amountCents),
            if (r.number != null && r.amountCents != null && r.number > 0) "${Format.money((r.amountCents / r.number).toLong())}/L" else "") },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, _ ->
            val withKm = l.filter { it.target != null && it.number != null }.sortedBy { it.target }
            val cons = if (withKm.size >= 2) {
                val km = withKm.last().target!! - withKm.first().target!!
                val litres = withKm.drop(1).sumOf { it.number!! }
                if (km > 0) "Consumo medio: ${num((litres * 1000 / km).toLong() / 10.0)} L/100 km" else null
            } else null
            listOfNotNull("Total: ${Format.money(l.sumOf { it.amountCents ?: 0 })}", cons).joinToString(" · ")
        },
    )
    /**
     * Multas de tráfico (9-dic): plazo orientativo del 50 % y de alegaciones ([Fines]). Se apuntan, se leen de la notificación
     * y se pagan desde la pestaña «Multas» del vehículo; los avisos (3 días antes y el último día) van en [MoreReminders].
     */
    val fines = KindSpec(
        Fines.KIND, "Multas", "Añadir multa",
        listOf(t("Concepto (p. ej. exceso de velocidad)"), FieldSpec(Field.DATE, "Fecha de notificación", hint = "El día en que la recibiste: el plazo de 20 días naturales empieza al día siguiente."),
            f(Field.AMOUNT, "Importe (€)"), f(Field.PLACE, "Expediente"), ex(Fines.KEY_AUTHORITY, "Organismo"), ex(Fines.KEY_PLATE, "Matrícula"),
            FieldSpec(Field.STATUS, "Estado", Fines.statuses), f(Field.NOTE, "Nota", multiline = true)),
        badge = { r, today -> Fines.badge(r, today) },
        subtitle = { r -> join(r.date?.let { "Notificada el ${Format.date(it)}" }.orEmpty(), money(r.amountCents), r.place) },
        sortKey = { r, _ -> (if (Fines.isOpen(r)) "0" else "1") + (Fines.deadline(r)?.toString() ?: "9999") },
    )
    val drives = KindSpec(
        "drive", "Trayectos", "Añadir trayecto",
        listOf(f(Field.DATE, "Día"), t("De dónde a dónde"), ex("start", "Salida (hh:mm)"), ex("end", "Llegada (hh:mm)", hint = "Si la llegada es antes que la salida, es del día siguiente."),
            f(Field.NUMBER, "Kilómetros"),
            // Revisión del garaje (8-dic): como Android, los km pueden salir del cuentakilómetros (finales − iniciales).
            ex(DriveKm.KEY_ODO_START, "Km iniciales (cuentakilómetros)", ExtraType.NUMBER, hint = "Si escribes los km iniciales y finales, los km salen de ahí cuando «Kilómetros» está vacío."),
            ex(DriveKm.KEY_ODO_END, "Km finales (cuentakilómetros)", ExtraType.NUMBER),
            f(Field.STATUS, "Tipo", "Personal", "Laboral"), f(Field.PERSON, "Vehículo"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), Trips.kmOf(r)?.let { "${num(it)} km" }.orEmpty(), r.status) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, today ->
            val m = l.filter { it.date?.startsWith(today.toString().take(7)) == true }
            "Este mes: ${num(m.sumOf { Trips.kmOf(it) ?: 0.0 })} km (${num(m.filter { Trips.isWork(it) }.sumOf { Trips.kmOf(it) ?: 0.0 })} laborales)"
        },
    )
    val parking = KindSpec(
        "parking", "Aparcamiento", "Apuntar dónde aparqué",
        listOf(FieldSpec(Field.TITLE, "Dónde (calle, parking…)", required = true), f(Field.PLACE, "Planta y plaza"), f(Field.DATE, "Día"), f(Field.END_DATE, "Fin del parquímetro (día)"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Coche recogido",
        badge = { r, _ -> if (r.done) Badge("Recogido", Tone.INFO) else Badge("Aparcado aquí", Tone.GOOD) },
        subtitle = { r -> join(r.place, r.date?.let(Format::date).orEmpty()) },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + invert(r.createdAt.toString().padStart(15, '0')) },
    )

    // ---------------- Hogar ----------------
    val inventory = KindSpec(
        "inventory", "Inventario", "Añadir objeto",
        listOf(t("Objeto"), ex(InventoryMore.CATEGORY, "Categoría", ExtraType.CHOICE, InventoryMore.categories), f(Field.PLACE, "Estancia"),
            ex(InventoryFields.BRAND, "Marca"), ex(InventoryFields.MODEL, "Modelo"), ex(InventoryFields.SERIAL, "Número de serie"),
            ex(InventoryFields.SHOP, "Tienda"), f(Field.AMOUNT, "Precio (€)"), ex(InventoryMore.BOUGHT, "Fecha de compra", ExtraType.DATE),
            ex(InventoryMore.WARRANTY_MONTHS, "Garantía (meses)", ExtraType.NUMBER, hint = "Con la fecha de compra y los meses calculo el fin de la garantía y te aviso 30 días antes."),
            f(Field.END_DATE, "Fin de garantía (si no pones compra y meses)"),
            // Los mantenimientos (varios, con plantilla, «cada», última vez y aviso) están en la ficha del objeto guardado.
            FieldSpec(Field.NOTE, "Reparaciones y notas", multiline = true,
                hint = "Los mantenimientos (caldera, filtros, detectores…) se añaden en la ficha, al abrir el objeto guardado.")),
        action = "Mantenimiento hecho",
        badge = { r, today -> InventoryMore.badge(r, today) },
        subtitle = { r -> join(r.place, r.x(InventoryMore.CATEGORY).takeIf { it != InventoryMore.categories.first() }.orEmpty(), InventoryFields.line(r), money(r.amountCents),
            InventoryMaint.subtitle(r)) },
        sortKey = { r, _ -> r.place.lowercase() + r.title.lowercase() },
        reminder = { r, today -> InventoryMore.reminder(r, today) },
    )
    val whereIs = KindSpec(
        "stored", "Dónde está", "Guardar algo",
        listOf(t("Qué"), f(Field.PLACE, "Dónde (armario, cajón, caja…)"), f(Field.TAGS, "Etiquetas (separadas por comas)"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> join(r.place, r.tags.joinToString(", ")) },
    )
    val lentItems = KindSpec(
        "lent", "Prestados", "Prestar algo",
        listOf(t("Qué"), f(Field.PERSON, "A quién"), f(Field.DATE, "Cuándo"), f(Field.END_DATE, "Devolver antes de"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Devuelto",
        badge = { r, today -> if (r.done) Badge("Devuelto", Tone.GOOD) else Days.dueBadge(r.endDate, today, "Vuelve", 3) ?: Badge("Prestado", Tone.INFO) },
        subtitle = { r -> join(r.person, r.date?.let { d -> "desde ${Format.date(d)}" + (Days.since(d, Format.today())?.takeIf { it > 0 && !r.done }?.let { " (hace $it días)" } ?: "") }.orEmpty()) },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + (r.endDate ?: "9999") },
        reminder = { r, _ -> if (!r.done && r.endDate != null) r.endDate to "${r.person} tiene que devolver ${r.title}" else null },
    )
    val supplies = KindSpec(
        "supply", "Suministros", "Añadir lectura",
        listOf(FieldSpec(Field.STATUS, "Suministro", SupplyKinds.types, hint = "«Gas» se mide en m³. Si tu contador o tu factura de gas van en kWh, elige «Gas (kWh)» (AllThis no convierte m³ en kWh: depende del poder calorífico de tu factura)."),
            f(Field.DATE, "Día de la lectura"), f(Field.NUMBER, "Lectura del contador"),
            ex(MeterChange.KEY, "Contador cambiado", ExtraType.CHOICE, MeterChange.options, hint = "Marca «Sí» si te han cambiado el contador: esta lectura empieza de cero y el tramo anterior no cuenta para la previsión."),
            FieldSpec(Field.TITLE, "Compañía"), f(Field.TARGET, "Precio por unidad (€/kWh o €/m³)"), f(Field.AMOUNT, "Cuota fija al mes (€)")),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "lectura ${num(it)} ${SupplyKinds.unit(r.status.ifBlank { "Luz" })}" }.orEmpty(), if (MeterChange.changed(r)) "contador cambiado" else "", r.title) },
        sortKey = { r, _ -> r.status + invert(r.date ?: "") },
        summary = { l, _ ->
            l.groupBy { it.status.ifBlank { "Luz" } }.mapNotNull { (type, rs) ->
                val s = rs.filter { it.number != null && it.date != null }.sortedBy { it.date }
                if (s.size < 2) return@mapNotNull null
                val a = s[s.size - 2]; val b = s.last()
                val used = b.number!! - a.number!!
                val days = Days.since(a.date, Days.parse(b.date)!!) ?: 0
                if (MeterChange.changed(b)) return@mapNotNull "$type: contador cambiado el ${Format.date(b.date!!)}; con la próxima lectura se calcula el consumo"
                if (used < 0) return@mapNotNull "$type: la última lectura es menor que la anterior. Revisa el número o, si te han cambiado el contador, marca «Contador cambiado»"
                val price = b.target ?: a.target
                val perDay = if (days > 0) used / days else 0.0
                val u = SupplyKinds.unit(type)
                // El mes, de 365/12 días (como Android), no de 30.
                "$type: ${num((used * 10).toLong() / 10.0)} $u en $days días" + (price?.let { " · ${Format.money(SupplyKinds.cents(used * it))}" } ?: "") +
                    " · ${num((perDay * SupplyKinds.MONTH_DAYS * 10).toLong() / 10.0)} $u al mes"
            }.joinToString("\n").ifBlank { null }
        },
    )
    val pantry = KindSpec(
        "pantry", "Despensa", "Añadir producto",
        listOf(t("Producto"), f(Field.STATUS, "Dónde", "Nevera", "Congelador", "Despensa"), f(Field.NUMBER, "Cantidad"), f(Field.UNIT, "Unidad (uds, kg, L…)"), f(Field.END_DATE, "Caduca")),
        doneLabel = "Gastado o tirado",
        badge = { r, today -> if (r.done) Badge(PantryEnd.of(r), Tone.INFO) else Days.dueBadge(r.endDate, today, "Caduca", 3) ?: Badge("Sin fecha", Tone.INFO) },
        subtitle = { r -> join(r.status, "${num(r.number)} ${r.unit}".trim(), if (r.done) listOfNotNull(PantryEnd.of(r).lowercase(), r.doneAt?.let { "el ${Format.date(it)}" }).joinToString(" ") else "") },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + (r.endDate ?: "9999") },
        reminder = { r, today -> if (r.done) null else Days.parse(r.endDate)?.takeIf { it >= today }?.let { e -> maxOf(e.plus(-1, kotlinx.datetime.DateTimeUnit.DAY), today).toString() to (if (e == today) "Hoy caduca: " else "Mañana caduca: ") + r.title } },
    )
    val recipes = KindSpec(
        "recipe", "Recetas", "Añadir receta",
        listOf(t("Receta"), f(Field.NUMBER, "Raciones"), f(Field.TARGET, "Minutos"), f(Field.PLACE, "Ingredientes (uno por línea)", multiline = true),
            f(Field.NOTE, "Pasos", multiline = true), f(Field.TAGS, "Etiquetas (separadas por comas)")),
        subtitle = { r -> join(r.number?.let { "${num(it)} raciones" }.orEmpty(), r.target?.let { "${num(it)} min" }.orEmpty(), r.tags.joinToString(", ")) },
    )
    val menu = KindSpec(
        "meal", "Menú semanal", "Añadir plato",
        listOf(f(Field.DATE, "Día"), f(Field.STATUS, "Comida", "Comida", "Cena", "Desayuno"), t("Plato")),
        subtitle = { r -> join(Days.parse(r.date)?.let(Format::longDate).orEmpty(), r.status) },
        sortKey = { r, _ -> (r.date ?: "9999") + r.status },
    )
    val plants = KindSpec(
        "plant", "Plantas", "Añadir planta",
        listOf(t("Planta"), f(Field.PLACE, "Dónde está"), f(Field.EVERY_DAYS, "Regar cada (días)"), f(Field.DATE, "Último riego"), f(Field.NOTE, "Cuidados", multiline = true)),
        action = "Regada hoy",
        badge = { r, today -> everyBadge(r, today, "Regada", "Toca regar") },
        subtitle = { r -> join(r.place, r.everyDays?.let { "cada $it días" }.orEmpty()) },
        sortKey = { r, _ -> Days.plus(r.date, r.everyDays) ?: "0000" },
        reminder = { r, today -> everyReminder(r, today, "Toca regar") },
    )

    // ---------------- Compras ----------------
    // Pedidos revisados frente a Android (8-dic): estados, transportista, seguimiento, fechas y plazos ([Orders]).
    val orders = KindSpec(
        "order", "Pedidos", "Añadir pedido",
        listOf(t("Qué"), f(Field.PLACE, "Tienda"), f(Field.AMOUNT, "Precio (€)"), ex(Orders.ORDER_NO, "Nº de pedido"),
            FieldSpec(Field.STATUS, "Estado", Orders.statuses, hint = "Al pasar a «Recibido» sin fecha de entrega, se pone la de hoy."),
            ex(Orders.BOUGHT, "Fecha del pedido", ExtraType.DATE), ex(Orders.EXPECTED, "Entrega prevista", ExtraType.DATE), ex(Orders.DELIVERED_ON, "Fecha de entrega", ExtraType.DATE),
            ex(Orders.CARRIER, "Transportista"), ex(Orders.TRACKING, "Nº de seguimiento"),
            ex(Orders.TRACKING_URL, "Enlace de seguimiento", hint = "Opcional. Se abre en Safari; AllThis no lo consulta."),
            ex(Orders.RETURN_DAYS, "Días para devolver", ExtraType.NUMBER), ex(Orders.WARRANTY_MONTHS, "Meses de garantía", ExtraType.NUMBER,
                hint = "Orientativo: 14 días desde la entrega y 36 meses de garantía legal en productos nuevos. Revisa las condiciones de la tienda."),
            FieldSpec(Field.DATE, "Fin del plazo de devolución", hint = "Con la fecha de entrega y los días para devolver se calcula solo (y te aviso 3 días antes). Sin días, escríbelo a mano."),
            FieldSpec(Field.END_DATE, "Fin de la garantía", hint = "Con los meses de garantía se calcula desde la entrega (o desde el pedido)."),
            f(Field.NOTE, "Notas", multiline = true)),
        badge = { r, today -> Orders.badge(r, today) },
        subtitle = { r -> Orders.subtitle(r) },
        sortKey = { r, _ -> Orders.sortKey(r) },
        summary = { l, _ -> Orders.summary(l) },
        reminder = { r, today -> Orders.reminder(r, today) },
        newExtra = { today -> Orders.newExtra(today) },
        dateStartsToday = false,
    )
    val wishes = KindSpec(
        "wish", "Deseos", "Añadir deseo",
        listOf(t("Qué"), f(Field.PLACE, "Tienda o enlace"), f(Field.AMOUNT, "Precio actual (€)"), f(Field.TARGET, "Precio objetivo (€)"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Comprado",
        badge = { r, _ ->
            when {
                r.done -> Badge("Comprado", Tone.INFO)
                r.amountCents != null && r.target != null && r.amountCents <= (r.target * 100).toLong() -> Badge("¡A tu precio!", Tone.GOOD)
                r.target != null -> Badge("Esperando ${num(r.target)} €", Tone.WARN)
                else -> null
            }
        },
        subtitle = { r -> join(money(r.amountCents), r.place) },
    )

    // ---------------- Familia ----------------
    /**
     * Personas de la familia (10-dic, plan 3.3). Se editan en la vista «Familia» (`ui/Family.kt`): al guardar se crea su cumpleaños como
     * cuenta atrás anual, que es la que avisa (este registro no avisa: así no llegan dos avisos).
     */
    val members = KindSpec(
        Family.KIND, "Familia", "Añadir persona",
        listOf(t("Nombre"), f(Field.STATUS, "Parentesco", *Family.relations.toTypedArray()), f(Field.DATE, "Fecha de nacimiento"), f(Field.NOTE, "Nota", multiline = true)),
        badge = { r, today ->
            Family.nextBirthday(r, today)?.let { n ->
                val days = today.daysUntil(n)
                Badge(Family.birthdayLine(r, today).orEmpty(), if (days == 0) Tone.GOOD else if (days <= 7) Tone.WARN else Tone.INFO)
            }
        },
        subtitle = { r -> Family.subtitle(r, Format.today()) },
        sortKey = { r, today -> (Family.nextBirthday(r, today)?.toString() ?: "9999") + r.title.lowercase() },
    )
    val people = KindSpec(
        "person", "Personas", "Añadir fecha",
        listOf(t("Persona o acontecimiento"), f(Field.STATUS, "Tipo", "Cumpleaños", "Aniversario", "Santo", "Cole", "Cita", "Otro"), f(Field.DATE, "Fecha"), f(Field.NOTE, "Nota", multiline = true)),
        badge = badge@{ r, today ->
            // Pasada a Familia (10-dic): ya avisa su cuenta atrás; esta fecha se conserva, sin aviso.
            if (r.x(Family.MOVED).isNotBlank()) return@badge Badge("En Familia", Tone.INFO)
            val n = FamilyCalc.next(r, today)?.let { today.daysUntil(it) }
            val turns = FamilyCalc.turning(r, today)?.let { if (r.status == "Cumpleaños") "Cumple $it · " else "$it años · " }.orEmpty()
            when {
                n == null -> null
                n < 0 -> null
                n == 0 -> Badge("¡Hoy!" + turns.removeSuffix(" · ").let { if (it.isBlank()) "" else " $it" }, Tone.GOOD)
                n <= 7 -> Badge(turns + Days.inDays(n), Tone.WARN)
                else -> Badge(turns + Days.inDays(n), Tone.INFO)
            }
        },
        subtitle = { r -> join(r.status, r.date?.let(Format::date).orEmpty(), age(r)) },
        sortKey = { r, today -> FamilyCalc.next(r, today)?.toString() ?: "9999" },
        reminder = { r, today -> if (r.x(Family.MOVED).isNotBlank()) null else FamilyCalc.next(r, today)?.let { n -> n.toString() to "${r.status.ifBlank { "Hoy" }}: ${r.title}" + (FamilyCalc.turning(r, today)?.let { " (cumple $it)" } ?: "") } },
    )
    val gifts = KindSpec(
        "gift", "Regalos", "Añadir idea",
        listOf(f(Field.PERSON, "Para quién"), t("Idea de regalo"), f(Field.STATUS, "Estado", "Idea", "Comprado", "Dado"), f(Field.AMOUNT, "Precio (€)"), f(Field.DATE, "Último contacto con la persona"), f(Field.NOTE, "Nota", multiline = true)),
        badge = { r, today ->
            when (r.status) {
                "Dado" -> Badge("Dado", Tone.GOOD)
                "Comprado" -> Badge("Comprado", Tone.INFO)
                else -> Days.since(r.date, today)?.takeIf { it > 30 }?.let { Badge("Sin contacto hace $it días", Tone.WARN) }
            }
        },
        subtitle = { r -> join(r.person, money(r.amountCents)) },
        sortKey = { r, _ -> r.person.lowercase() + r.title.lowercase() },
    )
    val pets = KindSpec(
        "pet", "Mascotas", "Añadir mascota",
        listOf(t("Nombre"), f(Field.STATUS, "Animal", "Perro", "Gato", "Pájaro", "Pez", "Conejo", "Otro"), f(Field.DATE, "Nacimiento"), f(Field.END_DATE, "Próxima vacuna o cita"),
            f(Field.PERSON, "Veterinario"), f(Field.NOTE, "Chip, alergias, comida…", multiline = true)),
        badge = { r, today -> PetEvents.badge(r, today) },
        subtitle = { r -> join(r.status, age(r), PetEvents.pending(r).size.takeIf { it > 0 }?.let { "$it cita${if (it == 1) "" else "s"} pendiente${if (it == 1) "" else "s"}" }.orEmpty()) },
        reminder = { r, _ -> r.endDate?.let { it to "Vacuna o cita de ${r.title}" } },
    )
    val contacts = KindSpec(
        "contact", "Contactos", "Añadir contacto",
        listOf(t(), f(Field.PLACE, "Teléfono"), f(Field.PERSON, "Correo"), f(Field.STATUS, "Grupo", "Familia", "Amigos", "Trabajo", "Médicos", "Servicios", "Otros"), f(Field.NOTE, "Dirección y notas", multiline = true)),
        subtitle = { r -> join(r.place, r.person, r.status) },
    )

    // ---------------- Salud ----------------
    val meds = KindSpec(
        "med", "Medicación", "Añadir medicamento",
        listOf(t("Medicamento"), f(Field.PLACE, "Dosis y horario"),
            ex(Doses.TIMES, "Horas de las tomas", hint = "Por ejemplo «8, 14:30 y 22h». Tal como te lo indicaron: AllThis solo te lo recuerda."),
            ex(Doses.NOTIFY, "Avisarme de cada toma", ExtraType.CHOICE, listOf("Sí", "No")),
            f(Field.DATE, "Desde"), f(Field.END_DATE, "Hasta"), f(Field.NOTE, "Nota", multiline = true)),
        action = "Tomada hoy",
        badge = { r, today -> medBadge(r, today, Format.nowLocal()) },
        subtitle = { r -> join(r.place, Doses.times(r).takeIf { it.isNotEmpty() }?.let { "tomas: ${Doses.format(it)}" }.orEmpty(), r.endDate?.let { "hasta ${Format.date(it)}" }.orEmpty()) },
    )

    /** Terminado, aún no empieza, tomada hoy o la próxima toma de hoy. [now] solo cuenta si es del mismo día que [today]. */
    internal fun medBadge(r: Rec, today: LocalDate, now: kotlinx.datetime.LocalDateTime): Badge {
        val start = Days.until(r.date, today)
        return when {
            Days.until(r.endDate, today)?.let { it < 0 } == true -> Badge("Terminado", Tone.INFO)
            start != null && start > 0 -> Badge("Empieza ${Days.inDays(start)}", Tone.INFO)
            r.history.contains(today.toString()) -> Badge("Tomada hoy", Tone.GOOD)
            else -> {
                val from = if (now.date == today) now else kotlinx.datetime.LocalDateTime(today, kotlinx.datetime.LocalTime(0, 0))
                val next = Doses.next(r, from)?.takeIf { it.date == today }
                Badge("Pendiente hoy" + (next?.let { " · próxima toma ${HourMin.text(it.time)}" } ?: ""), Tone.WARN)
            }
        }
    }
    val appointments = KindSpec(
        "appointment", "Citas", "Añadir cita",
        listOf(t("Motivo"), f(Field.DATE, "Día"), ex(Appointments.TIME, "Hora (HH:MM)", hint = "Con hora, el aviso llega con la antelación que elijas."),
            ex(Appointments.REMIND, "Aviso", ExtraType.LEAD, Appointments.remindOptions), f(Field.PLACE, "Centro"), f(Field.PERSON, "Médico"),
            f(Field.NOTE, "Notas e historial", multiline = true)),
        badge = { r, today ->
            val t = Appointments.time(r)?.let { " a las ${HourMin.text(it)}" }.orEmpty()
            Days.until(r.date, today)?.let { n -> if (n < 0) Badge("Pasada", Tone.INFO) else Badge(Days.inDays(n).replaceFirstChar { it.uppercase() } + t, if (n <= 2) Tone.WARN else Tone.INFO) }
        },
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), Appointments.time(r)?.let { HourMin.text(it) }.orEmpty(), r.place, r.person) },
        sortKey = { r, _ -> (r.date ?: "9999") + r.x(Appointments.TIME) },
        // El aviso, con su hora y antelación, va en [ListReminders] (con Salud protegida no dice de qué es).
    )
    val emergency = KindSpec(
        "emergency", "Ficha", "Añadir dato",
        // El orden de las opciones se mantiene (la primera es la de siempre); la lista se ordena como la ficha de Android.
        listOf(f(Field.STATUS, "Apartado", "Contacto de emergencia", "Grupo sanguíneo", "Alergia", "Enfermedad", "Medicación", "Médico", "Seguro médico", "Otros datos"), t("Dato"), f(Field.PLACE, "Teléfono")),
        subtitle = { r -> join(r.status, r.place) },
        sortKey = { r, _ -> EmergencyCard.order(r).toString().padStart(2, '0') + r.title.lowercase() },
    )
    val cycle = KindSpec(
        "period", "Ciclo", "Apuntar inicio de regla",
        listOf(f(Field.DATE, "Primer día"), f(Field.NUMBER, "Días de regla"), FieldSpec(Field.TITLE, "Síntomas o nota")),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "${num(it)} días" }.orEmpty()) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        // El resumen recibe también los días de «Días»: los días con sangrado cuentan en la previsión, como en Android.
        summaryKinds = setOf("cycleday"),
        summary = { l, today -> Cycle.summary(l, today) },
    )
    val cycleDays = KindSpec(
        "cycleday", "Días", "Anotar un día",
        listOf(f(Field.DATE, "Día"), FieldSpec(Field.STATUS, "Sangrado", CycleDays.flows),
            ex(CycleDays.SYMPTOMS, "Síntomas", ExtraType.MULTI, CycleDays.symptoms), ex(CycleDays.MOOD, "Ánimo", ExtraType.CHOICE, CycleDays.moods),
            ex(CycleDays.SEX, "Relaciones sexuales este día", ExtraType.CHOICE, CycleDays.sexOptions),
            ex(CycleDays.PROTECTION, "Protección (si hubo relaciones)", ExtraType.CHOICE, CycleDays.protections,
                hint = "Solo se guarda en este iPhone y en tus copias cifradas; no sale en el buscador, el Asistente ni los resúmenes."),
            f(Field.NOTE, "Nota", multiline = true),
            // 11-dic: lo que anota la pantalla nueva del ciclo también se ve aquí (al final, para no mover nada de lo anterior).
            ex(CycleDiary.mucusKey, "Flujo cervical", ExtraType.CHOICE, CycleDiary.mucusOptions),
            ex(CycleDiary.tempKey, "Temperatura basal (°C)", hint = "Por ejemplo 36,45. Solo se guarda y se muestra: no se usa para predecir.")),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.status.takeIf { it != CycleDays.flows.first() }.orEmpty(),
            CycleDays.symptomsOf(r).joinToString(", ").lowercase(), r.x(CycleDays.MOOD).takeIf { it.isNotBlank() && it != CycleDays.moods.first() }?.lowercase().orEmpty(),
            CycleDays.sexText(r)) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, today -> CycleDays.summary(l, today) },
    )

    // ---------------- Viajes ----------------
    val trips = KindSpec(
        "trip", "Viajes", "Añadir viaje",
        listOf(t("Destino"), f(Field.DATE, "Ida"), f(Field.END_DATE, "Vuelta"), f(Field.AMOUNT, "Presupuesto (€)"), f(Field.PLACE, "Alojamiento y transporte", multiline = true),
            f(Field.NOTE, "Reservas y notas", multiline = true),
            ex(TripPlan.REMIND, "Aviso antes de cada parada del itinerario", ExtraType.LEAD, TripPlan.remindOptions,
                hint = "Opcional. Solo las paradas con día y hora de las próximas 2 semanas (como mucho 6 por viaje). El equipaje y el itinerario se rellenan al abrir el viaje guardado.")),
        badge = { r, today ->
            val s = Days.until(r.date, today); val e = Days.until(r.endDate, today)
            when {
                s == null -> Badge("Sin fechas", Tone.INFO)
                s > 0 -> Badge("Faltan $s días", if (s <= 7) Tone.WARN else Tone.INFO)
                e == null || e >= 0 -> Badge("De viaje", Tone.GOOD)
                else -> Badge("Pasado", Tone.INFO)
            }
        },
        subtitle = { r ->
            val days = Days.since(r.date, Days.parse(r.endDate) ?: Days.parse(r.date) ?: LocalDate(2000, 1, 1))?.plus(1)
            join(listOfNotNull(r.date, r.endDate).joinToString(" – ") { Format.date(it) }, days?.takeIf { r.endDate != null }?.let { "$it días" }.orEmpty(),
                if (r.amountCents != null && days != null && days > 0 && r.endDate != null) "${Format.money(r.amountCents / days)}/día" else "",
                TripPlan.packText(r), TripPlan.stops(r).size.takeIf { it > 0 }?.let { "$it parada${if (it == 1) "" else "s"}" }.orEmpty())
        },
        sortKey = { r, _ -> r.date ?: "9999" },
        reminder = { r, _ -> Days.plus(r.date, -1)?.let { it to "Mañana empieza el viaje a ${r.title}" } },
    )

    // ---------------- Correo (sin conexión: apuntes manuales) ----------------
    // (No hay correo en iPhone todavía: se indica «En Android».)

    private fun invert(s: String) = s.map { c -> if (c.isDigit()) ('9' - (c - '0')) else c }.joinToString("")
    private fun age(r: Rec): String {
        val d = Days.parse(r.date) ?: return ""
        val today = Format.today()
        var y = today.year - d.year
        if (today.month.ordinal < d.month.ordinal || (today.month == d.month && today.day < d.day)) y--
        return if (r.status in setOf("Cumpleaños", "Perro", "Gato", "Pájaro", "Pez", "Conejo", "Otro", "") && y in 0..130) "$y años" else ""
    }

    val nodes: List<NodeSpec> = listOf(
        NodeSpec("agenda.routines", "Rutinas", listOf(routines), "Rutinas con sus pasos y marca de hecha cada día."),
        NodeSpec("agenda.errands", "Gestiones pendientes", listOf(errands), "Trámites con estado, plazo, expediente, contacto y próxima acción."),
        NodeSpec("agenda.lasttime", "¿Cuándo fue la última vez?", listOf(lastTime), "Cuántos días hace de cada cosa y aviso cuando toca."),
        NodeSpec("agenda.goals", "Objetivos y hábitos", listOf(habits, goals), "Hábitos con racha diaria y objetivos con progreso."),
        NodeSpec("mind.inbox", "Vaciar mi mente", listOf(inbox), "Apunta todo lo que tengas en la cabeza y procésalo después."),
        NodeSpec("mind.journal", "Diario y recuerdos", listOf(journal), "Entradas por día y qué pasó hace 1, 2 y 5 años."),
        NodeSpec("files.documents", "Documentos", listOf(documents, insurance), "Tus documentos con categoría, referencia y aviso antes de caducar, y tus seguros."),
        NodeSpec("finance.lent", "Dinero prestado", listOf(debts), "Quién te debe y a quién debes, con saldo por persona."),
        NodeSpec("finance.subscriptions", "Suscripciones y presupuestos", listOf(subscriptions, budgets, loans), "Lo que pagas cada mes, tus límites por categoría y tus préstamos con su cuadro de amortización."),
        NodeSpec("work.main", "Turnos, horas y nóminas", listOf(shifts, payslips, certs10t), "Calendario laboral, horas extra, ausencias, nóminas y certificados 10-T."),
        NodeSpec("garage.vehicles", "Vehículos", listOf(vehicles, fuel, fines), "Fichas con ITV, seguro y mantenimiento, repostajes con consumo y multas con su plazo."),
        NodeSpec("garage.parking", "Aparcamiento", listOf(parking), "Apunta dónde aparcaste, la planta y la plaza."),
        NodeSpec("garage.trips", "Trayectos", listOf(drives), "Trayectos con kilómetros, laborales o personales, y resumen del mes."),
        NodeSpec("home.inventory", "Inventario y mantenimiento", listOf(inventory), "Objetos por estancia, garantías, mantenimiento y reparaciones."),
        NodeSpec("home.whereis", "Dónde guardé las cosas", listOf(whereIs), "Busca por objeto o por sitio."),
        NodeSpec("home.lent", "Objetos prestados", listOf(lentItems), "Qué prestaste, a quién y cuándo tiene que volver."),
        NodeSpec("home.supplies", "Suministros", listOf(supplies), "Lecturas del contador, consumo, coste y previsión."),
        NodeSpec("home.pantry", "Despensa y caducidades", listOf(pantry), "Nevera, congelador y despensa ordenados por caducidad."),
        NodeSpec("home.recipes", "Recetas y menú semanal", listOf(recipes, menu), "Recetas con ingredientes y pasos, y el menú de la semana."),
        NodeSpec("home.plants", "Plantas y jardín", listOf(plants), "Riego cada N días con aviso y «Regada hoy»."),
        NodeSpec("shopping.orders", "Pedidos y garantías", listOf(orders), "Apunta tus compras en línea para seguir la entrega, el plazo de devolución y la garantía."),
        NodeSpec("shopping.prices", "Precios y deseos", listOf(wishes), "Lista de deseos con precio objetivo."),
        NodeSpec("family.people", "Personas y acontecimientos", listOf(members, people), "Cumpleaños, aniversarios, cole y citas con cuenta atrás."),
        NodeSpec("family.gifts", "Regalos y relaciones", listOf(gifts), "Ideas de regalo por persona y último contacto."),
        NodeSpec("family.pets", "Mascotas", listOf(pets), "Fichas y citas: veterinario, vacunas y desparasitación, con aviso."),
        NodeSpec("family.contacts", "Contactos", listOf(contacts), "Teléfonos y correos importantes."),
        NodeSpec("health.main", "Medicación, citas e historial", listOf(meds, appointments), "Medicación con marca diaria y citas médicas con aviso."),
        NodeSpec("health.emergency", "Ficha de emergencia", listOf(emergency), "Contactos, grupo sanguíneo, alergias y medicación."),
        NodeSpec("health.cycle", "Ciclo menstrual", listOf(cycle, cycleDays), "Registros de la sección Ciclo: inicios de regla y días anotados (sangrado, síntomas, ánimo, flujo cervical, temperatura y relaciones). En «Días», un calendario para anotar cada día. La vista principal, con el anillo del ciclo, la predicción y el historial, está en «Ciclo»."),
        NodeSpec("travel.trips", "Viajes", listOf(trips), "Viajes con fechas, presupuesto por día, alojamiento, equipaje con casillas e itinerario por día y hora."),
    )

    val byNode: Map<String, NodeSpec> = nodes.associateBy { it.nodeId }
    val allKinds: List<KindSpec> = nodes.flatMap { it.kinds }
    fun kind(k: String): KindSpec? = allKinds.firstOrNull { it.kind == k }
}

/** Predicción del ciclo con la media de los últimos ciclos (como `CycleMath` de Android): inicios apuntados y días con sangrado de «Días». */
object Cycle {
    internal const val DEFAULT_CYCLE = 28
    internal const val DEFAULT_PERIOD = 5
    internal const val LUTEAL_DAYS = 14
    /** Ciclos completos necesarios para usar la media propia en vez de 28 días. */
    internal const val MIN_CYCLES = 2

    /** Flujos de «Días» que cuentan como regla (como `CycleMath.bleeding`: el manchado no inicia una regla). */
    internal val bleedingFlows = setOf("Ligero", "Medio", "Abundante")
    /** Días entre dos días con sangrado que aún son la misma regla: un solo día sin anotar no la corta (como `CycleMath.periods`). */
    internal const val MAX_GAP = 2

    /** Una regla: del primer al último día con sangrado. [knownLength]: false si solo se sabe el primer día. */
    data class Span(val start: LocalDate, val end: LocalDate, val knownLength: Boolean) {
        val days: Int get() = start.daysUntil(end) + 1
    }

    /**
     * Reglas a partir de los inicios apuntados (primer día + duración) y de los días de «Días» con sangrado ligero, medio
     * o abundante, todo junto (como `CycleMath.periods` de Android): una regla empieza el primer día con sangrado tras 2 o
     * más días seguidos sin él. Los registros «cycleday» son días; los demás, inicios de regla.
     * 11-dic: un inicio apuntado sin duración cuenta como regla de [DEFAULT_PERIOD] días para unir los días con sangrado que se
     * anoten después (con «Ha empezado» el 1 y «Ligero» el 4 y el 5, la regla es del 1 al 5, no dos reglas).
     */
    fun spans(l: List<Rec>): List<Span> {
        val days = mutableMapOf<LocalDate, Boolean>()
        val bare = mutableSetOf<LocalDate>()
        l.forEach { r ->
            val d = Days.parse(r.date) ?: return@forEach
            if (r.kind == "cycleday") {
                if (r.status in bleedingFlows) days[d] = true
            } else {
                val n = r.number?.toInt()?.takeIf { it in 1..10 }
                if (n == null) { days[d] = days[d] ?: false; bare += d }
                else for (i in 0 until n) days[d.plus(i, kotlinx.datetime.DateTimeUnit.DAY)] = true
            }
        }
        val out = mutableListOf<Span>()
        var start: LocalDate? = null
        var end: LocalDate? = null
        var known = false
        for (d in days.keys.sorted()) {
            val e = end
            val s = start
            val ref = if (s != null && e != null && s in bare) maxOf(e, s.plus(DEFAULT_PERIOD - 1, kotlinx.datetime.DateTimeUnit.DAY)) else e
            if (s != null && ref != null && ref.daysUntil(d) <= MAX_GAP) { end = d; known = known || days[d] == true; continue }
            if (start != null && e != null) out += Span(start, e, known)
            start = d; end = d; known = days[d] == true
        }
        val e = end
        if (start != null && e != null) out += Span(start, e, known)
        return out
    }

    /** Huecos entre reglas que cuentan en la media: los últimos 6 entre 15 y 60 días (un hueco de 10 o de 90 días no es un ciclo normal). */
    fun gaps(ps: List<Span>): List<Int> = ps.zipWithNext { a, b -> a.start.daysUntil(b.start) }.filter { it in 15..60 }.takeLast(6)

    /** Reglas ya terminadas (antes de ayer y con duración conocida): las que cuentan en la duración media de la regla. */
    fun finished(ps: List<Span>, today: LocalDate): List<Span> =
        ps.filter { it.knownLength && it.end < today.plus(-1, kotlinx.datetime.DateTimeUnit.DAY) }.takeLast(6)

    /**
     * Duración de la regla que se espera: la media de las últimas terminadas o, sin ninguna, [typicalPeriod] (si es de 1 a 10 días)
     * o 5. La regla en curso aún no ha terminado: su duración no cuenta en la media (como Android).
     */
    fun periodLength(ps: List<Span>, today: LocalDate, typicalPeriod: Int = 0): Int {
        val finished = finished(ps, today)
        return if (finished.isEmpty()) typicalPeriod.takeIf { it in 1..10 } ?: DEFAULT_PERIOD
            else finished.map { it.days }.average().roundToInt().coerceIn(1, 10)
    }

    /**
     * [typicalCycle] y [typicalPeriod] (11-dic): lo que la persona dijo en el asistente de la pantalla del ciclo. Solo se usan
     * mientras no hay historial propio (menos de 2 ciclos o ninguna regla terminada) y si son razonables (15–60 y 1–10 días);
     * si no, 28 y 5 como siempre. Con los valores por defecto (0) el resultado es el de antes.
     */
    fun forecast(l: List<Rec>, today: LocalDate, typicalCycle: Int = 0, typicalPeriod: Int = 0): CycleForecast? {
        val ps = spans(l).filter { it.start <= today }
        if (ps.isEmpty()) return null
        val gaps = gaps(ps)
        val fromHistory = gaps.size >= MIN_CYCLES
        val avg = if (fromHistory) gaps.average().roundToInt() else typicalCycle.takeIf { it in 15..60 } ?: DEFAULT_CYCLE
        val periodLen = periodLength(ps, today, typicalPeriod)
        val last = ps.last().start
        val expected = last.plus(avg, kotlinx.datetime.DateTimeUnit.DAY)
        val late = if (expected < today) expected.daysUntil(today) else 0
        val next = if (late > 0) today else expected
        val ovulation = next.plus(-LUTEAL_DAYS, kotlinx.datetime.DateTimeUnit.DAY)
        return CycleForecast(avg, periodLen, fromHistory, last, next, expected, late, last.daysUntil(today) + 1,
            ovulation.plus(-5, kotlinx.datetime.DateTimeUnit.DAY), ovulation.plus(1, kotlinx.datetime.DateTimeUnit.DAY))
    }

    /** [typicalCycle] y [typicalPeriod] (11-dic): los mismos que la pantalla nueva, para que las dos vistas digan lo mismo. */
    fun summary(l: List<Rec>, today: LocalDate, typicalCycle: Int = 0, typicalPeriod: Int = 0): String? {
        val f = forecast(l, today, typicalCycle, typicalPeriod) ?: return null
        val until = when {
            f.fromHistory -> ""
            typicalCycle in 15..60 -> " (con la duración que nos dijiste hasta tener 2 ciclos completos)"
            else -> " (28 días hasta tener 2 ciclos completos)"
        }
        val first = if (f.lateDays > 0) "Ciclo medio: ${f.cycleLength} días · La regla se retrasa ${f.lateDays} día${if (f.lateDays == 1) "" else "s"} (se esperaba el ${Format.date(f.expected.toString())})"
        else "Ciclo medio: ${f.cycleLength} días · Próxima regla: ${Format.date(f.nextStart.toString())} (${Days.inDays(today.daysUntil(f.nextStart))})"
        return listOf(
            first,
            "Día ${f.cycleDay} del ciclo · Regla de unos ${f.periodLength} días",
            "Días fértiles (estimado): ${Format.date(f.fertileStart.toString())} – ${Format.date(f.fertileEnd.toString())}",
            "Es una estimación con tus ciclos anteriores$until. No sirve como método anticonceptivo.",
        ).joinToString("\n")
    }
}
