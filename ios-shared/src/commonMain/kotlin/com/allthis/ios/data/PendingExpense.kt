package com.allthis.ios.data

import kotlinx.serialization.Serializable

// Gastos que llegan de la acción de Atajos sin importe (16-dic). Antes se descartaban y solo quedaba un código en el historial: un pago
// de verdad se perdía. Ahora esperan aquí hasta que la persona escribe el importe o los quita. No son movimientos: no cuentan en ningún
// total, presupuesto ni estadística. Cifrado: el archivo que deja la acción va con la protección «hasta el primer desbloqueo» (tiene
// que poder escribirse con el iPhone bloqueado) y se vacía al entrar aquí; esta cola va con los demás datos, en el archivo con
// protección completa de iOS ([LocalFiles]) y en las copias con contraseña. Los códigos, claves, saldos e ingresos nunca llegan.

/** Un gasto sin importe, con lo que sí traía. [id]: huella del mensaje (el mismo no entra dos veces). */
@Serializable
data class PendingExpense(
    val id: String,
    val at: Long,
    val source: String,
    val via: String,
    val title: String = "",
    val subtitle: String = "",
    val body: String = "",
    val merchant: String = "",
    val card: String = "",
    val currency: String = "",
    val date: String? = null,
    val msgId: String = "",
    val isDemo: Boolean = false,
) {
    /** Lo que ayuda a reconocerlo. */
    val label: String get() = merchant.ifBlank { subtitle }.ifBlank { title }.ifBlank { body.lineSequence().firstOrNull().orEmpty() }.ifBlank { "Pago sin datos" }

    internal fun input(amount: String) = CaptureInput(source, via, title, subtitle, body, amount, merchant, card, date, at, msgId, isDemo, currency)
}

object PendingExpenses {
    /** ¿Este mensaje sin importe se guarda para revisar? Solo los de la acción: el de Recordatorios sigue a la vista en su lista. */
    internal fun keeps(i: CaptureInput, code: String) = code == CaptureOutcome.NO_AMOUNT && i.via == CaptureVia.ACTION && i.discarded.isBlank()

    internal fun add(store: Store, i: CaptureInput): String {
        val id = ExpenseCapture.hash("${i.via}|${i.msgId}|${i.at}")
        store.update { d ->
            if (d.pendingExpenses.any { it.id == id }) d
            else d.copy(pendingExpenses = d.pendingExpenses + PendingExpense(id, i.at, i.source, i.via, i.title, i.subtitle, i.body, i.merchant, i.card, i.currency, i.date, i.msgId, i.isDemo))
        }
        return id
    }
}

/**
 * La persona escribe el importe que faltaba: entra en Finanzas con su fecha, conciliado como cualquier otro (si ya había llegado por otra
 * vía, se junta). Devuelve (hecho, mensaje). Si no se puede, sigue en la cola.
 */
fun Store.completePendingExpense(id: String, amount: String): Pair<Boolean, String> {
    val p = data.value.pendingExpenses.firstOrNull { it.id == id } ?: return false to "Ese gasto ya no está pendiente."
    if (!canSave) return false to Inboxes.NO_DATA
    if (CaptureAmount.field(amount) == null) return false to "Escribe el importe, por ejemplo 12,50."
    val i = p.input(amount)
    // Si por el texto no parecía un pago, manda la persona: ha dicho que lo es.
    val r = ExpenseCapture.ingest(this, if (CaptureTemplates.parse(i) is CaptureParse.Payment) i else i.copy(source = CaptureSource.MANUAL), byHand = true)
    if (r.code == CaptureOutcome.DECLINED || r.code == CaptureOutcome.DECLINED_HELD) return false to "El aviso dice que el pago se rechazó: no se ha apuntado. Si no hace falta, quítalo."
    if (!CaptureOutcome.isSaved(r.code) && r.code != CaptureOutcome.REPEATED) return false to CaptureOutcome.label(r.code) + "."
    // El importe lo ha puesto la persona: no hace falta que otro aviso lo confirme.
    if (r.code == CaptureOutcome.DETECTED) r.movementId?.let { confirmCaptured(it) }
    update { d -> d.copy(pendingExpenses = d.pendingExpenses.filterNot { it.id == id }) }
    if (!flush()) return false to "No se ha podido guardar ahora. Vuelve a intentarlo: no se duplicará."
    return true to when (r.code) {
        CaptureOutcome.MERGED, CaptureOutcome.REPEATED -> "Ese pago ya estaba en Finanzas: no se ha duplicado."
        CaptureOutcome.DOUBT -> "Parece repetido: está en «No cuentan» para que lo revises."
        else -> "Añadido a Finanzas."
    }
}

/** La persona lo quita de la cola (no era un gasto, o ya lo apuntó). */
fun Store.dismissPendingExpense(id: String) = update { d -> d.copy(pendingExpenses = d.pendingExpenses.filterNot { it.id == id }) }
