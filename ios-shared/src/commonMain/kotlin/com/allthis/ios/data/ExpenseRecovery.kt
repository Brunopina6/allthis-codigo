package com.allthis.ios.data

import kotlin.math.abs

/** Un pago de un recordatorio ya completado que no está en Finanzas. Solo en memoria hasta que la persona lo añade. */
data class LostPayment(internal val input: CaptureInput, val at: Long, val cents: Long, val currency: String, val merchant: String, val refund: Boolean) {
    val id: String get() = input.msgId
}

/**
 * Pagos que se quedaron por el camino: hasta la 0.14 el buzón podía completar el recordatorio sin guardar el gasto (importe con espacio
 * duro, datos sin abrir, escritura fallida). Se buscan en la lista «AllThis · Gastos» y la persona elige cuáles añadir: nunca se añade
 * nada solo y en Recordatorios no se cambia nada.
 */
object ExpenseRecovery {
    internal const val DAYS = 365

    fun find(store: Store, onResult: (List<LostPayment>, String?) -> Unit) {
        if (!store.canSave) return onResult(emptyList(), Inboxes.NO_DATA)
        if (AppleReminders.status() != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(AppleReminders.status()))
        val list = Inboxes.resolveList(store, ExpenseCapture.inbox)
            ?: return onResult(emptyList(), "La lista «${ExpenseCapture.LIST_NAME}» no está preparada o ya no está en Recordatorios.")
        AppleReminders.completedSince(list, Store.now() - DAYS * 86_400_000L) { items, err ->
            if (err != null) onResult(emptyList(), err) else onResult(missing(store.data.value, items), null)
        }
    }

    /**
     * Los pagos de [items] que no están en [d]. Cada movimiento explica un solo recordatorio, así que de dos pagos iguales de los que
     * se guardó uno sale el otro. Lo que consta como guardado en el historial no sale aunque el gasto ya no esté: lo borró la persona.
     */
    internal fun missing(d: AppData, items: List<InboxItem>): List<LostPayment> {
        val savedAt = d.captureLog.filter { CaptureOutcome.isSaved(it.outcome) || it.outcome == CaptureOutcome.DECLINED_HELD }.map { it.source to it.at }.toSet()
        val lost = items.distinctBy { it.id }.mapNotNull { item ->
            val msg = (InboxParser.parse(item) as? InboxParse.Ok)?.msg?.takeIf { it.tipo in ExpenseCapture.inbox.accepts } ?: return@mapNotNull null
            val i = ExpenseCapture.inputOf(msg, CaptureVia.REMINDER)
            if (i.isDemo || i.source == CaptureSource.TEST || i.discarded.isNotBlank() || (i.source to i.at) in savedAt) return@mapNotNull null
            val p = CaptureTemplates.parse(i) as? CaptureParse.Payment ?: return@mapNotNull null
            if (p.declined) null else LostPayment(i, i.at, p.cents, p.currency, p.merchant, p.refund)
        }.sortedBy { it.at }
        val free = (d.movements + d.heldMovements).filter { !it.isDemo }.toMutableList()
        fun same(m: Movement, l: LostPayment) = m.cents == l.cents && m.currency.ifEmpty { "EUR" } == l.currency && (if (l.refund) m.income else !m.income)
        fun take(from: List<LostPayment>, match: (Movement, LostPayment) -> Boolean) = from.filter { l ->
            val m = free.firstOrNull { same(it, l) && match(it, l) }
            if (m != null) free.remove(m)
            m == null
        }
        // Primero el suyo exacto; después el mismo pago por otra vía y lo apuntado a mano o traído del banco (el mismo día o el siguiente).
        val step1 = take(lost) { m, l -> m.createdAt == l.at }
        // De la misma fuente y con otra hora es otro pago: esas nunca se juntan.
        val step2 = take(step1) { m, l -> CaptureMatch.sourceOf(m) != l.input.source && abs(m.createdAt - l.at) <= CaptureMatch.WINDOW_MS && CaptureMatch.merchantsCompatible(CaptureMatch.matchMerchant(m), l.merchant) }
        return take(step2) { m, l ->
            val a = Days.parse(m.date); val b = Days.parse(l.input.date ?: Format.dayOf(l.at))
            // Un gasto capturado es de su propio recordatorio: solo tapa a otro lo que entró por otro camino.
            CaptureMatch.sourceOf(m) !in captured && a != null && b != null && daysBetween(b, a) in 0..1 &&
                CaptureMatch.merchantsCompatible(CaptureMatch.matchMerchant(m), l.merchant)
        }.sortedByDescending { it.at }
    }

    private val captured = setOf(CaptureSource.WALLET, CaptureSource.TRANSACTION, CaptureSource.KUTXABANK, CaptureSource.BANK)

    /** Añade a Finanzas los elegidos, con su fecha de entonces. Devuelve el mensaje para la persona. */
    fun add(store: Store, chosen: List<LostPayment>): String {
        var n = 0
        for (l in chosen) if (CaptureOutcome.isSaved(ExpenseCapture.ingest(store, l.input, byHand = true).code)) n++
        TechLog.event("gastos", "recuperados", "$n")
        if (!store.flush()) return "No se han podido guardar ahora. Siguen en Recordatorios: vuelve a intentarlo."
        return if (n == 1) "1 pago añadido a Finanzas." else "$n pagos añadidos a Finanzas."
    }
}
