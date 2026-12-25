package com.allthis.ios.data

import kotlin.random.Random

// Cambios de Finanzas, Trabajo, Garaje, Compras y Hogar. Nunca se borra nada que la persona no haya pedido borrar.

/** Deja dicho que la persona encendió o apagó a propósito la función de un permiso ([PermissionFeatures]): apagada, no se vuelve a ofrecer sola. */
internal fun AppData.chose(key: String, on: Boolean): AppData = copy(featuresOff = if (on) featuresOff - key else (featuresOff + key).distinct())

internal fun newKey(): String = Store.now().toString(36) + Random.nextLong(0, Long.MAX_VALUE).toString(36).take(6)

// ---------------- Finanzas ----------------

fun Store.updateMovement(m: Movement) = update { d -> d.copy(movements = d.movements.map { if (it.id == m.id) m else it }) }

/**
 * Crea o actualiza el movimiento de un origen ([source]): un repostaje, un pedido, un cobro… Si ya existe uno con ese origen
 * (o con el id [linkedId], el que vino de Android), se actualiza en lugar de crear otro. Devuelve su id.
 */
fun Store.linkMovement(source: String, cents: Long, income: Boolean, category: String, note: String, date: String, linkedId: String? = null): String {
    var id = ""
    update { d ->
        val old = d.movements.firstOrNull { it.source == source } ?: linkedId?.let { l -> d.movements.firstOrNull { it.id == l } }
        if (old != null) {
            id = old.id
            d.copy(movements = d.movements.map { if (it.id == old.id) it.copy(cents = cents, income = income, date = date, note = note.trim(), source = source) else it })
        } else {
            id = newKey()
            d.copy(movements = d.movements + Movement(id, cents, income, category, note.trim(), date, Store.now(), source = source))
        }
    }
    return id
}

fun Store.movementFor(source: String, linkedId: String? = null): Movement? =
    data.value.movements.firstOrNull { it.source == source } ?: linkedId?.let { l -> data.value.movements.firstOrNull { it.id == l } }

/** Comprueba los presupuestos del mes y guarda los avisos nuevos (ReminderPlan los programa). Devuelve los nuevos. */
fun Store.checkBudgets(year: Int, month: Int): List<BudgetAlert> {
    val fresh = Budgets.newAlerts(data.value, year, month, Store.now())
    if (fresh.isNotEmpty()) update { d -> d.copy(budgetAlerts = (d.budgetAlerts + fresh).takeLast(200)) }
    return fresh
}

fun Store.addMerchantRule(concept: String, category: String) {
    val key = Merchant.key(concept).ifBlank { return }
    update { d -> d.copy(merchantRules = d.merchantRules.filter { it.key != key } + MerchantRule(key, category)) }
}

fun Store.deleteMerchantRule(key: String) = update { d -> d.copy(merchantRules = d.merchantRules.filter { it.key != key }) }

/** Añade las filas elegidas del extracto. Las que ya estaban (mismo origen) no se repiten. Devuelve cuántas se añadieron. */
fun Store.importCsv(rows: List<Pair<CsvPreview, String>>): Int {
    var added = 0
    update { d ->
        val have = d.movements.map { it.source }.toSet()
        val now = Store.now()
        val fresh = rows.filter { it.first.source !in have }.distinctBy { it.first.source }.map { (p, cat) -> BankCsv.toMovement(p, cat, newKey(), now) }
        added = fresh.size
        d.copy(movements = d.movements + fresh)
    }
    return added
}

// Suscripciones
fun Store.changeSubPrice(id: String, cents: Long, since: String) = update { d -> d.copy(records = d.records.map { if (it.id == id) Subs.changePrice(it, cents, since) else it }) }

/** Pone en pausa o reanuda una suscripción (estado «En pausa» de Android). No borra nada: precio, historial y fechas se quedan. */
fun Store.setSubPaused(id: String, paused: Boolean) {
    val r = data.value.records.firstOrNull { it.id == id && it.kind == "subscription" } ?: return
    if (SubMath.paused(r) == paused) return
    saveRec(r.copy(extra = if (paused) r.extra + (SubMath.PAUSED to "1") else r.extra - SubMath.PAUSED))
}

/** Apunta el cobro de [day] en Finanzas (una sola vez por día) y pasa la fecha al siguiente cobro. En pausa no se apunta (como Android). */
fun Store.registerSubCharge(id: String, day: String) {
    val r = data.value.records.firstOrNull { it.id == id } ?: return
    if (SubMath.paused(r)) return
    val cents = Subs.priceAt(r, day)
    linkMovement("sub:$id:$day", cents, false, SubMath.category(r), r.title, day)
    update { d ->
        d.copy(records = d.records.map { x ->
            if (x.id != id) x else {
                val entries = if (x.entries.any { it.note == Subs.CHARGE && it.date == day }) x.entries else x.entries + RecEntry(day, cents, note = Subs.CHARGE)
                val start = Days.parse(x.date)
                val next = if (start != null && x.date!! <= day) {
                    var n = 1; var nd = Subs.nth(start, x.status, n)
                    while (nd.toString() <= day && n < 5000) { n++; nd = Subs.nth(start, x.status, n) }
                    nd.toString()
                } else x.date
                x.copy(entries = entries, date = next)
            }
        })
    }
}

/** Aviso del próximo periodo y si dice de qué es. */
fun Store.setCycleReminder(on: Boolean, say: Boolean) = update { it.copy(cycleReminder = on, cycleReminderSay = on && say) }

// Préstamos y deudas
fun Store.addRecEntry(id: String, e: RecEntry) = update { d -> d.copy(records = d.records.map { if (it.id == id) it.copy(entries = it.entries + e) else it }) }
fun Store.removeRecEntry(id: String, e: RecEntry) = update { d -> d.copy(records = d.records.map { if (it.id == id) it.copy(entries = it.entries - e) else it }) }

/** Pago parcial de una deuda; si queda saldada se marca como devuelta. */
fun Store.addDebtPayment(id: String, cents: Long, day: String) = update { d ->
    d.copy(records = d.records.map { r ->
        if (r.id != id) r else {
            val n = r.copy(entries = r.entries + RecEntry(day, cents, note = "Pago"))
            if (Debts.left(n) == 0L && (n.amountCents ?: 0) > 0) n.copy(done = true, doneAt = day) else n
        }
    })
}

// Gastos compartidos
fun Store.saveSplitGroup(g: SplitGroup): String {
    val id = g.id.ifBlank { newKey() }
    update { d -> val x = g.copy(id = id, createdAt = if (g.createdAt == 0L) Store.now() else g.createdAt); d.copy(splitGroups = if (d.splitGroups.any { it.id == id }) d.splitGroups.map { if (it.id == id) x else it } else d.splitGroups + x) }
    return id
}
fun Store.deleteSplitGroup(id: String) = update { d -> d.copy(splitGroups = d.splitGroups.filter { it.id != id }) }
fun Store.addSplitExpense(groupId: String, e: SplitExpense) = update { d ->
    d.copy(splitGroups = d.splitGroups.map { if (it.id == groupId) it.copy(expenses = it.expenses + e.copy(id = e.id.ifBlank { newKey() })) else it })
}
fun Store.deleteSplitExpense(groupId: String, expenseId: String) = update { d ->
    d.copy(splitGroups = d.splitGroups.map { if (it.id == groupId) it.copy(expenses = it.expenses.filter { e -> e.id != expenseId }) else it })
}

// ---------------- Trabajo ----------------

fun Store.saveJob(j: Job): String {
    val id = j.id.ifBlank { newKey() }
    update { d -> val x = j.copy(id = id, createdAt = if (j.createdAt == 0L) Store.now() else j.createdAt); d.copy(jobs = if (d.jobs.any { it.id == id }) d.jobs.map { if (it.id == id) x else it } else d.jobs + x) }
    return id
}
fun Store.saveShift(s: WorkShift): String {
    val id = s.id.ifBlank { newKey() }
    update { d -> val x = s.copy(id = id); d.copy(workShifts = if (d.workShifts.any { it.id == id }) d.workShifts.map { if (it.id == id) x else it } else d.workShifts + x) }
    return id
}
fun Store.deleteShift(id: String) = update { d -> d.copy(workShifts = d.workShifts.filter { it.id != id }) }

/** Pasa los fichajes del mes al calendario del empleo. Devuelve cuántos. */
fun Store.importClock(jobId: String, year: Int, month: Int): Int {
    var n = 0
    update { d ->
        val fresh = WorkCalc.fromClock(d.clock, d.workShifts, jobId, year, month, ::newKey)
        n = fresh.size
        d.copy(workShifts = d.workShifts + fresh)
    }
    return n
}

// ---------------- Garaje ----------------

fun Store.saveMaintenance(m: Maintenance): String {
    val id = m.id.ifBlank { newKey() }
    update { d -> val x = m.copy(id = id); d.copy(maintenance = if (d.maintenance.any { it.id == id }) d.maintenance.map { if (it.id == id) x else it } else d.maintenance + x) }
    return id
}
fun Store.deleteMaintenance(id: String) = update { d -> d.copy(maintenance = d.maintenance.filter { it.id != id }) }

/** Mantenimiento hecho: queda en el historial, se actualizan fecha y km, y el coste puede ir a Finanzas. */
fun Store.maintenanceDone(id: String, day: String, km: Double?, cents: Long?, toFinance: Boolean) {
    val m = data.value.maintenance.firstOrNull { it.id == id } ?: return
    val v = data.value.records.firstOrNull { it.id == m.vehicleId }
    update { d -> d.copy(maintenance = d.maintenance.map { if (it.id == id) it.copy(lastDate = day, lastKm = km ?: it.lastKm, history = it.history.filter { e -> e.date != day } + RecEntry(day, cents, km, GarageMore.maintLabel(m.type))) else it }) }
    if (km != null && v != null && (v.number ?: 0.0) < km) saveRec(v.copy(number = km))
    if (toFinance && cents != null && cents > 0) linkMovement("maint:$id:$day", cents, false, "Transporte", "${GarageMore.maintLabel(m.type)} · ${v?.title.orEmpty()}", day)
}

fun Store.setGarageStages(stages: List<Int>) = update { it.copy(garageStages = stages.distinct().sortedDescending()) }

/** Guarda un repostaje y, si se pide, su gasto en Finanzas (siempre el mismo movimiento para el mismo repostaje). */
fun Store.saveRefuel(r: Rec, toFinance: Boolean, vehicleName: String): String {
    val id = saveRec(r)
    val saved = data.value.records.first { it.id == id }
    if (toFinance && (saved.amountCents ?: 0) > 0 && saved.date != null) {
        val mid = linkMovement("rec:$id", saved.amountCents!!, false, "Transporte", "Repostaje · $vehicleName", saved.date, saved.extra["movement"])
        if (saved.extra["movement"] != mid) saveRec(saved.copy(extra = saved.extra + ("movement" to mid)))
    }
    // El km del coche sube si el repostaje lo supera.
    val vid = saved.extra["vehicle"]
    val v = data.value.records.firstOrNull { it.id == vid }
    if (v != null && saved.target != null && (v.number ?: 0.0) < saved.target) saveRec(v.copy(number = saved.target))
    return id
}

/** Gasto de un registro (pedido, objeto…) a Finanzas, sin duplicar. */
fun Store.recToFinance(id: String, category: String): String? {
    val r = data.value.records.firstOrNull { it.id == id } ?: return null
    val cents = r.amountCents?.takeIf { it > 0 } ?: return null
    val day = r.extra["bought"] ?: Format.dayOf(r.createdAt.takeIf { it > 0 } ?: Store.now())
    val mid = linkMovement("rec:$id", cents, false, category, listOf(r.title, r.place).filter { it.isNotBlank() }.joinToString(" · "), day, r.extra["movement"])
    if (r.extra["movement"] != mid) saveRec(r.copy(extra = r.extra + ("movement" to mid)))
    return mid
}

// ---------------- Compras ----------------

fun Store.addShop(title: String, quantity: String, aisle: String) = update { d ->
    require(title.isNotBlank())
    d.copy(shopping = d.shopping + ShoppingItem(newKey(), title.trim(), quantity.trim(), aisle = aisle.ifBlank { Shop.aisle(title, d.shopHistory) }))
}

/**
 * Añade varios productos (faltantes de recetas o del menú, favoritos…) sin repetir los que ya están pendientes. Devuelve cuántos.
 * Revisión 9-dic: cada línea se lee como lo escrito en la lista («200 g de harina» → Harina, 200 g) y se compara por producto
 * (sin plurales ni tamaños), así «2 huevos» no se añade si ya está «Huevos»; antes se añadía la línea tal cual y se repetía.
 */
fun Store.addShopMany(titles: List<String>): Int {
    var n = 0
    update { d ->
        val pending = d.shopping.filter { !it.done }.map { ShopText.key(it.title) }.toMutableSet()
        val fresh = titles.mapNotNull { ShopText.parse(it) }.filter { pending.add(ShopText.key(it.name)) }
            .map { ShoppingItem(newKey(), it.name, it.quantity, aisle = Shop.aisle(it.name, d.shopHistory)) }
        n = fresh.size
        d.copy(shopping = d.shopping + fresh)
    }
    return n
}

/**
 * Marca o desmarca; al comprarlo pasa al historial (para sugerirlo después). Revisión 9-dic: desmarcar deshace esa compra en
 * el historial ([Shop.forget]) y los productos de ejemplo (`isDemo`) no entran en el historial (no se mezclan con los tuyos).
 */
fun Store.toggleShop(id: String) = update { d ->
    val now = Store.now()
    var hist = d.shopHistory
    val list = d.shopping.map {
        if (it.id != id) it
        else {
            val done = !it.done
            if (!it.isDemo) hist = if (done) Shop.remember(hist, it, now) else Shop.forget(hist, it)
            it.copy(done = done, doneAt = if (done) now else null)
        }
    }
    d.copy(shopping = list, shopHistory = hist)
}
fun Store.setShopAisle(id: String, aisle: String) = update { d -> d.copy(shopping = d.shopping.map { if (it.id == id) it.copy(aisle = aisle) else it }) }
fun Store.toggleShopFav(name: String) = update { d ->
    val n = Norm.text(name)
    d.copy(shopFavs = if (d.shopFavs.any { Norm.text(it) == n }) d.shopFavs.filter { Norm.text(it) != n } else d.shopFavs + name.trim())
}
/** Quita de la lista lo ya comprado (sigue en el historial para sugerirlo). Va a «Eliminados recientemente» y se puede deshacer. */
fun Store.clearBought() {
    val ids = data.value.shopping.filter { it.done }.map { it.id }
    val (next, entries) = DeletedItems.trashIn(data.value, TrashKind.SHOP, ids, Store.now(), ::newKey)
    if (ids.isEmpty() || !commit { next }) return
    UndoCenter.changed(Undoable.Bin(entries.values.toSet(), "shopping.list"), if (ids.size == 1) "1 producto quitado" else "${ids.size} productos quitados", sticky = false)
}
