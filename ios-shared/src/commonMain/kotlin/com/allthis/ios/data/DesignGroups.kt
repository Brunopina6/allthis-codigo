package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// Estudio de diseño, entrega D2: lo que se hace con varios objetos a la vez. Si uno de los elegidos está fijado no se mueve ninguno:
// mover solo los demás desharía la composición sin avisar.

/** Rectángulo recto que contiene los objetos, ya girados. */
data class DesignBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val x get() = (left + right) / 2; val y get() = (top + bottom) / 2; val w get() = right - left; val h get() = bottom - top
}

private fun DesignItem.box(): DesignBox { val (hw, hh) = halfBounds(); return DesignBox(x - hw, y - hh, x + hw, y + hh) }

fun DesignPage.chosen(ids: Set<Int>) = items.filter { it.id in ids }

fun DesignPage.box(ids: Set<Int>): DesignBox? = chosen(ids).map { it.box() }.takeIf { it.isNotEmpty() }?.let { b -> DesignBox(b.minOf { it.left }, b.minOf { it.top }, b.maxOf { it.right }, b.maxOf { it.bottom }) }

/** Los de su grupo, o él solo. */
fun DesignPage.withGroup(id: Int): Set<Int> = item(id)?.let { i -> if (i.group == 0) setOf(id) else items.filter { it.group == i.group }.map { it.id }.toSet() }.orEmpty()

fun DesignPage.canMove(ids: Set<Int>) = chosen(ids).let { l -> l.isNotEmpty() && l.none { it.locked } }

private fun DesignPage.each(ids: Set<Int>, f: (DesignItem) -> DesignItem): DesignPage = if (!canMove(ids)) this else ids.fold(this) { p, id -> p.edit(id, f) }

/** Amplía [k] veces, gira [turn] grados y mueve todo el conjunto alrededor de su centro. Con un tope, ninguno se deforma ni se separa. */
fun DesignPage.transformed(ids: Set<Int>, k: Float, turn: Float, dx: Float, dy: Float): DesignPage {
    val b = box(ids) ?: return this
    // El que antes llega a su límite manda en todos.
    val l = chosen(ids); val reach = l.maxOf { hypot(it.x - b.x, it.y - b.y) }
    val real = l.map { Designs.scaled(it, k).w / it.w }.let { r -> if (k >= 1) minOf(r.min(), maxOf(1f, Designs.FAR / maxOf(reach, 1f))) else r.max() }
    val r = turn * PI / 180; val c = cos(r); val s = sin(r)
    fun at(i: DesignItem) = ((i.x - b.x) * real).let { ox -> val oy = (i.y - b.y) * real; (b.x + ox * c - oy * s).toFloat() to (b.y + ox * s + oy * c).toFloat() }
    // También en el sitio: si uno llega al borde de lo permitido, se paran todos.
    fun held(d: Float, at: List<Float>) = d.coerceAtMost(Designs.FAR - at.max()).coerceAtLeast(-Designs.FAR - at.min())
    val mx = held(dx, l.map { at(it).first }); val my = held(dy, l.map { at(it).second })
    return each(ids) { i -> val (x, y) = at(i); Designs.scaled(i, real).copy(x = x + mx, y = y + my, rotation = Designs.angle(i.rotation + turn)) }
}

/** Pega los elegidos a un lado de su propio conjunto, o los centra; −1, 0 o 1 en cada sentido. Un grupo dentro de la elección se mueve entero. */
fun DesignPage.aligned(ids: Set<Int>, across: Int? = null, down: Int? = null): DesignPage {
    if (!canMove(ids)) return this
    val all = box(ids) ?: return this
    fun shift(side: Int, lo: Float, hi: Float, from: Float, to: Float) = when (side) { -1 -> from - lo; 1 -> to - hi; else -> (from + to - lo - hi) / 2 }
    return units(ids).fold(this) { p, u ->
        val b = p.box(u)!!
        p.transformed(u, 1f, 0f, across?.let { shift(it, b.left, b.right, all.left, all.right) } ?: 0f, down?.let { shift(it, b.top, b.bottom, all.top, all.bottom) } ?: 0f)
    }
}

/** Mismo hueco entre todos; los dos de los extremos no se mueven. Hacen falta tres. */
fun DesignPage.distributed(ids: Set<Int>, across: Boolean): DesignPage {
    val l = units(ids).map { it to box(it)!! }.sortedBy { if (across) it.second.x else it.second.y }
    if (l.size < 3 || !canMove(ids)) return this
    fun lo(b: DesignBox) = if (across) b.left else b.top
    fun hi(b: DesignBox) = if (across) b.right else b.bottom
    val gap = (hi(l.last().second) - lo(l.first().second) - l.sumOf { (hi(it.second) - lo(it.second)).toDouble() }.toFloat()) / (l.size - 1)
    var at = hi(l.first().second) + gap
    return l.drop(1).dropLast(1).fold(this) { p, (u, b) -> val d = at - lo(b); at += hi(b) - lo(b) + gap; p.transformed(u, 1f, 0f, if (across) d else 0f, if (across) 0f else d) }
}

/** ¿Es un grupo entero, ni más ni menos? */
fun DesignPage.isGroup(ids: Set<Int>): Boolean = ids.size > 1 && ids == withGroup(ids.first())

/** Un grupo de uno no es un grupo: su último objeto queda suelto. */
fun DesignPage.tidy(): DesignPage {
    val alone = items.filter { it.group != 0 }.groupBy { it.group }.values.filter { it.size == 1 }.map { it.first().id }
    return if (alone.isEmpty()) this else copy(items = items.map { if (it.id in alone) it.copy(group = 0) else it })
}

/** Las piezas de una elección: cada grupo entero y cada objeto suelto. Si solo se ha elegido parte de un grupo, va objeto a objeto. */
fun DesignPage.units(ids: Set<Int>): List<Set<Int>> = chosen(ids).groupBy { if (it.group == 0 || !ids.containsAll(withGroup(it.id))) "o${it.id}" else "g${it.group}" }.values.map { l -> l.map { it.id }.toSet() }

/** Un objeto está en un solo grupo: agrupar dos grupos los une. Quedan seguidos en las capas, a la altura del de más adelante. */
fun DesignPage.grouped(ids: Set<Int>): DesignPage {
    if (chosen(ids).size < 2 || !canMove(ids)) return this
    val n = items.maxOf { it.group } + 1; val top = items.indexOfLast { it.id in ids }
    val (before, after) = items.take(top + 1).filter { it.id !in ids } to items.drop(top + 1)
    return copy(items = before + chosen(ids).map { it.copy(group = n) } + after).tidy()
}

fun DesignPage.ungrouped(ids: Set<Int>): DesignPage = if (!canMove(ids)) this else copy(items = items.map { if (it.id in ids) it.copy(group = 0) else it }).tidy()

/** Copia encima, un poco desplazada. Las copias de un grupo forman otro. Devuelve también sus números. */
fun DesignPage.duplicated(ids: Set<Int>): Pair<DesignPage, Set<Int>> {
    val l = chosen(ids); if (l.isEmpty()) return this to emptySet()
    val d = minOf(width, height) * 0.04f; val top = items.indexOfLast { it.id in ids }
    var id = items.maxOf { it.id }; val firstGroup = items.maxOf { it.group }
    val groups = l.map { it.group }.filter { it != 0 }.distinct().withIndex().associate { (n, g) -> g to firstGroup + 1 + n }
    val copies = l.map { it.copy(id = ++id, x = it.x + d, y = it.y + d, locked = false, group = groups[it.group] ?: 0) }
    return copy(items = items.take(top + 1) + copies + items.drop(top + 1)).tidy() to copies.map { it.id }.toSet()
}

/** [l], de otra página, encima de todo y en el mismo sitio. Cada grupo llega como un grupo propio. Devuelve también sus números. */
fun DesignPage.receive(l: List<DesignItem>): Pair<DesignPage, Set<Int>> {
    var id = items.maxOfOrNull { it.id } ?: 0; val first = items.maxOfOrNull { it.group } ?: 0
    val groups = l.map { it.group }.filter { it != 0 }.distinct().withIndex().associate { (n, g) -> g to first + 1 + n }
    val new = l.map { it.copy(id = ++id, locked = false, group = groups[it.group] ?: 0) }
    return copy(items = items + new).tidy() to new.map { it.id }.toSet()
}

fun DesignPage.without(ids: Set<Int>): DesignPage = if (!canMove(ids)) this else copy(items = items.filter { it.id !in ids }).tidy()
fun DesignPage.locked(ids: Set<Int>, on: Boolean): DesignPage = copy(items = items.map { if (it.id in ids) it.copy(locked = on) else it })

/** Los colores de todas las páginas; primero, los de la primera de la lista. */
fun List<DesignPage>.usedColors(): List<Long> = flatMap { it.usedColors() }.distinct().take(12)

/** Colores que ya lleva la página, los más usados primero. */
fun DesignPage.usedColors(): List<Long> = (items.filter { it.painted }.flatMap { i -> listOfNotNull(i.color, i.color2, i.ink) + i.runs.flatMap { listOfNotNull(it.color, it.mark) } } + listOfNotNull(background, background2, back?.color))
    .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(12)
