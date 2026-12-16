package com.allthis.ios.data

import kotlinx.datetime.LocalDateTime

// Avisos automáticos (16-dic): con el permiso de iOS dado, AllThis avisa sin tener que encender nada más. Antes el permiso y el
// interruptor general iban por separado: se podía permitir en iOS y que no llegara ninguno.

/** Avisos que se programan aunque el interruptor general esté apagado: no demuestran que alguna vez estuviera encendido. */
private val FREE = listOf("timer.", "parking.", "place.", "daily.", "light.", WeekReview.ID, "watchdog", "prueba")

/**
 * ¿Estuvo encendido alguna vez el interruptor general? Las versiones anteriores no apuntaban si se apagó a propósito. Lo demuestran un
 * aviso ya pasado de los que solo salen con él encendido, o una hora general distinta de la de fábrica (solo se ve con él encendido).
 */
internal fun usedReminders(d: AppData, log: DeliveryJournal): Boolean =
    d.reminderHour != AppData().reminderHour || log.entries.any { e -> e.id.startsWith(ReminderPlan.PREFIX) && FREE.none { e.id.removePrefix(ReminderPlan.PREFIX).startsWith(it) } }

/**
 * iOS permite avisar: se enciende el interruptor general si nunca se apagó a propósito. Con datos que no se han podido leer o guardar no
 * se decide nada. Los avisos de cada cosa (tarea, cuenta atrás, resumen, ciclo…) siguen como los dejó la persona.
 */
internal fun Store.autoReminders() {
    if (!readable || !canSave) return
    val d = data.value
    if (d.remindersOn || "avisos" in d.featuresOff || !DeliveryLog.ready) return
    val off = usedReminders(d, DeliveryLog.log.value)
    setReminders(!off)
    TechLog.event("avisos", if (off) "apagados-por-la-persona" else "encendidos-con-el-permiso")
}

/**
 * Pide a iOS el permiso de avisos desde cualquier módulo. Al darlo se encienden los avisos y se programa otra vez lo pendiente: lo que se
 * creó mientras iOS preguntaba (un temporizador, por ejemplo) ya lo había rechazado, y no volvía a intentarse.
 */
internal fun Store.askNotify(onResult: (Boolean) -> Unit = {}) = Notifier.requestPermission { ok -> checkNotifyPermission(); onResult(ok) }

/** Comprueba, aviso a aviso, si una cuenta atrás va a avisar: lo que calcula AllThis y lo que iOS tiene guardado de verdad. */
internal object CountdownNotice {
    /** El próximo aviso de [e] según el plan (con las horas de descanso y el cupo), o null si no queda ninguno. */
    fun next(d: AppData, e: CountdownEvent, now: LocalDateTime): PlannedReminder? {
        val slots = ReminderTick.status.value.let { if (it.done) it.slots else ReminderQuota.slots(null) }
        return ReminderPlan.planFull(d, now, slots).list.filter { it.id.startsWith("${ReminderPlan.PREFIX}event.${e.id}.") }.minByOrNull { it.at }
    }

    private fun whenText(at: LocalDateTime) = "${Format.date(at.date.toString())} a las ${HourMin.text(at.time)}"

    /** Mientras se edita: cuándo avisará o por qué no. Con los avisos generales apagados o sin permiso lo cuenta [RemindersOffNote]. */
    fun preview(d: AppData, draft: CountdownEvent, now: LocalDateTime): Pair<Boolean, String> {
        if (!draft.alertsOn || draft.alerts?.isEmpty() == true) return false to "Esta cuenta atrás no avisará: no tiene avisos activos."
        val e = draft.copy(id = draft.id.ifBlank { "nueva" }, start = draft.start.ifBlank { now.date.toString() })
        val n = next(d.copy(remindersOn = true, events = listOf(e), calendar = emptyList(), tasks = emptyList(), records = emptyList()), e, now)
            ?: return false to "No avisará: la hora de sus avisos ya ha pasado."
        return true to "Próximo aviso: ${whenText(n.at)}."
    }

    /** Ya guardada: [pending] son los identificadores que iOS tiene pendientes (null: no contesta). */
    fun status(d: AppData, e: CountdownEvent, now: LocalDateTime, permission: Boolean?, pending: Set<String>?): Pair<Boolean, String> {
        if (!e.alertsOn || e.alerts?.isEmpty() == true) return preview(d, e, now)
        if (!d.remindersOn) return false to "No avisará: los avisos de AllThis están apagados."
        if (permission != true) return false to "No avisará: falta el permiso de avisos de iOS."
        val n = next(d, e, now) ?: return if (preview(d, e, now).first) false to "No avisará: no cabe entre los avisos que iOS guarda. Entrará al abrir AllThis cuando pasen otros."
            else preview(d, e, now)
        return when {
            pending == null -> false to "Debería avisar el ${whenText(n.at)}, pero iOS no ha contestado si lo tiene guardado."
            n.id in pending -> true to "iOS tiene guardado el aviso: ${whenText(n.at)}."
            else -> false to "iOS no tiene guardado el aviso del ${whenText(n.at)}. Pulsa «Volver a programar»."
        }
    }
}
