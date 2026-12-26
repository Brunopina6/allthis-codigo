package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/**
 * Alertas de precio al actualizar (19-dic): la persona pulsa «Actualizar precios» y se mira en Open Prices cada deseo con código. iOS no
 * deja vigilar precios con la app cerrada y AllThis no tiene servidor, así que no hay avisos automáticos y la pantalla lo dice. Los
 * precios son registros de tiendas con su fecha, no ofertas de ahora: solo valen los de los últimos [RECENT_DAYS] días.
 */
object PriceAlerts {
    const val RECENT_DAYS = 90
    /** Como mucho, para no cargar un servicio gratuito. */
    const val MAX = 20

    enum class Kind { TARGET, DROP, OTHER, NONE, ERROR }
    data class Watched(val rec: Rec, val code: Gtin.Code)
    data class Result(val recId: String, val title: String, val kind: Kind, val text: String, val offer: PriceOffer? = null)

    private val noted = Regex("Código \\S+ (\\d{8,14})\\b")

    /** Deseos sin comprar cuyo código se guardó desde el comparador. */
    fun watched(d: AppData): List<Watched> = d.records.filter { it.kind == "wish" && !it.done }.mapNotNull { r ->
        val c = noted.find(r.note)?.groupValues?.get(1)?.let { Gtin.check(it) as? Gtin.Check.Ok } ?: return@mapNotNull null
        Watched(r, c.code)
    }

    fun judge(w: Watched, offers: List<PriceOffer>, today: LocalDate): Result {
        val from = today.minus(RECENT_DAYS, DateTimeUnit.DAY)
        fun result(k: Kind, text: String, o: PriceOffer? = null) = Result(w.rec.id, w.rec.title, k, text, o)
        // De cada tienda manda su último precio: uno anterior más bajo ya no está.
        val best = PriceCompare.compare(offers, w.code, PriceSource.HISTORIC).offers
            .filter { o -> Days.parse(o.date)?.let { it in from..today } == true }
            .groupBy { it.store to it.place }.values.map { l -> l.sortedWith(compareByDescending<PriceOffer> { it.date }.thenBy { it.priceCents }).first() }
            .minByOrNull { it.priceCents!! } ?: return result(Kind.NONE, "Sin precios apuntados en los últimos $RECENT_DAYS días.")
        val now = best.priceCents!!
        val seen = "${Format.money(now)} en ${best.store}, el ${Format.date(best.date)}"
        val target = w.rec.target?.let { kotlin.math.round(it * 100).toLong() }?.takeIf { it > 0 }
        val before = w.rec.amountCents
        return when {
            target != null && now <= target -> result(Kind.TARGET, "¡A tu precio! $seen (querías ${Format.money(target)}).", best)
            before != null && now < before -> result(Kind.DROP, "Ha bajado ${Format.money(before - now)}: $seen.", best)
            before == now -> result(Kind.OTHER, "Sigue igual: $seen.", best)
            before != null -> result(Kind.OTHER, "Más caro que el que guardaste (${Format.money(before)}): $seen.", best)
            else -> result(Kind.OTHER, "Último precio: $seen.", best)
        }
    }

    /** De uno en uno. Un fallo de red no es «sin precios»: se dice aparte. [each] recibe cada resultado según llega. */
    suspend fun refresh(list: List<Watched>, today: LocalDate, lookup: suspend (Gtin.Code) -> OpenPrices.Lookup = { OpenPrices.lookup(it) }, wanted: () -> Boolean = { true }, each: (Result) -> Unit) {
        for (w in list.take(MAX)) {
            if (!wanted()) return
            val l = lookup(w.code)
            each(if (l.error != null) Result(w.rec.id, w.rec.title, Kind.ERROR, l.error) else judge(w, l.offers, today))
        }
    }
}

/** Guarda en el deseo el precio visto, solo si la persona lo pide. El precio objetivo y lo demás no cambian. */
fun Store.keepSeenPrice(r: PriceAlerts.Result) {
    val o = r.offer ?: return
    update { d -> d.copy(records = d.records.map { if (it.id == r.recId && it.kind == "wish") it.copy(amountCents = o.priceCents, place = o.store) else it }) }
}
