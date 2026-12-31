package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lo que una foto deja en el suelo que pisa. El suelo es siempre horizontal, aunque la foto esté girada.
 * [shade]: fuerza de la sombra tumbada, que sale de su silueta; [lean], cuánto se va a un lado; [length], hacia dónde cae (por debajo de cero, hacia atrás; por encima, hacia quien mira), las dos en veces su altura; [blur], difuminado, en partes de [DesignItem.unit].
 * [contact]: fuerza de la sombra pegada a los pies. [mirror]: fuerza del reflejo, y [depth], hasta qué parte de su altura se ve. [lift]: cuánto sube el suelo, en partes de su altura.
 */
@Serializable
data class ItemFloor(val shade: Float = 0f, val lean: Float = LEAN, val length: Float = LENGTH, val blur: Float = BLUR, val contact: Float = 0f, val mirror: Float = 0f, val depth: Float = DEPTH, val lift: Float = 0f) {
    /** Hay algo que ver. Apagada del todo se conserva lo elegido, para volver a encenderla igual. */
    val acts get() = shade > 0 || contact > 0 || mirror > 0
    /** Justo en cero la sombra tumbada sería una raya sin grosor: se queda en muy fina. */
    internal val fall get() = if (abs(length) < THIN) THIN else length

    /** Dentro de sus límites, o null si está como al principio. */
    fun sane(): ItemFloor? {
        fun ok(v: Float, or: Float, from: Float, to: Float) = (if (v.isNaN() || v.isInfinite()) or else v).coerceIn(from, to)
        return ItemFloor(ok(shade, 0f, 0f, 1f), ok(lean, LEAN, -MOST, MOST), ok(length, LENGTH, -1f, 1f), ok(blur, BLUR, 0f, MAX_BLUR), ok(contact, 0f, 0f, 1f), ok(mirror, 0f, 0f, 1f), ok(depth, DEPTH, 0.05f, 1f), ok(lift, 0f, -HIGH, HIGH)).takeIf { it != ItemFloor() }
    }

    companion object { const val LEAN = 0.5f; const val LENGTH = -0.25f; const val BLUR = 0.03f; const val DEPTH = 0.5f; const val MOST = 1.5f; const val MAX_BLUR = 0.15f; const val HIGH = 0.3f; private const val THIN = 0.02f }
}

/** Dónde pisa un objeto, en alturas de la página contadas desde su centro. [foot]: lo más bajo de lo que se ve; [tall], lo que mide de alto; [base], el suelo. */
internal class Standing(val foot: Float, val tall: Float, val base: Float) {
    /** La sombra de apoyo sale de esta franja de abajo, aplastada sobre el suelo. Con el suelo más bajo que los pies, cae en el suelo igual. */
    val pivot get() = min(foot, base)
    val soft get() = tall * 0.012f
    companion object { const val BAND = 0.07f; const val FLAT = 0.35f }
}

/** Lo que se ve de la foto se toma como un óvalo: en una figura girada acierta más que la esquina de su caja. */
internal fun DesignItem.standing(f: ItemFloor): Standing {
    var l = 0f; var t = 0f; var r = w; var b = h
    // Un recorte lleva aire alrededor, y mucho si es pequeño: se pisa donde acaba lo recortado.
    shown?.let { s -> val (k, x, y) = crop(); val l1 = max(0f, x + s.left * fileW * k); val r1 = min(w, x + s.right * fileW * k); val t1 = max(0f, y + s.top * fileH * k); val b1 = min(h, y + s.bottom * fileH * k); if (r1 - l1 > 1f && b1 - t1 > 1f) { l = l1; r = r1; t = t1; b = b1 } }
    lens?.let { m -> val q = listOf(l to t, r to t, r to b, l to b).map { (x, y) -> m.map(x - w / 2.0, y - h / 2.0) }; l = q.minOf { it.first }.toFloat() + w / 2; r = q.maxOf { it.first }.toFloat() + w / 2; t = q.minOf { it.second }.toFloat() + h / 2; b = q.maxOf { it.second }.toFloat() + h / 2 }
    val turn = rotation * PI / 180; val si = sin(turn).toFloat(); val co = cos(turn).toFloat(); val mx = ((l + r - w) / 2).let { if (mirror) -it else it }; val my = (t + b - h) / 2; val p = (r - l) / 2 * si; val q = (b - t) / 2 * co
    val mid = mx * si + my * co; val half = sqrt(p * p + q * q) + edge * unit; return Standing(mid + half, 2 * half, mid + half - f.lift * 2 * half)
}

/** Lo que ocupa lo que deja en el suelo, en los ejes de la página y desde su centro. Null si nada. */
private fun DesignItem.ground(): DesignBox? { val f = floor?.takeIf { it.acts } ?: return null; val s = standing(f); val e = edge * unit + bulge; val (hx, hy) = copy(w = w + 2 * e, h = h + 2 * e).halfBounds(); val up = max(0f, s.base + hy)
    val all = buildList {
        if (f.shade > 0) { val z = 3 * min(f.blur * unit, 250f) + 2; val far = f.lean * up; val fall = f.fall * up; add(DesignBox(-hx + min(0f, far) - z, s.base + min(0f, fall) - z, hx + max(0f, far) + z, s.base + max(0f, fall) + z)) }
        if (f.mirror > 0) { val z = 3 * min(soft * unit, 250f) + 2; add(DesignBox(-hx - z, s.base - 2, hx + z, s.base + min(up + z, f.depth * s.tall) + 2)) }
        if (f.contact > 0) { val z = 3 * s.soft + 2; add(DesignBox(-hx - z, s.base - Standing.FLAT * Standing.BAND * s.tall - z, hx + z, s.base + max(0f, Standing.FLAT * (hy - s.pivot)) + z)) }
    }
    return DesignBox(all.minOf { it.left }, all.minOf { it.top }, all.maxOf { it.right }, all.maxOf { it.bottom }) }

/** Lo que ocupa todo su dibujo, en los ejes de la página y desde su centro: hacia cada lado lo suyo, que una sombra larga solo se sale por uno. */
internal val DesignItem.spread: DesignBox get() { val far = 2 * reach; val (a, b) = copy(w = w + far, h = h + far).halfBounds(); val g = ground() ?: return DesignBox(-a, -b, a, b); return DesignBox(min(-a, g.left), min(-b, g.top), max(a, g.right), max(b, g.bottom)) }

/** Lo mismo en los ejes de la capa, sin su giro: así se corta con la cortina. */
internal val DesignItem.span: LayerCut get() { val a = w / 2 + reach; val b = h / 2 + reach; val g = ground() ?: return LayerCut(-a, -b, a, b); val r = -rotation * PI / 180; val c = cos(r).toFloat(); val s = sin(r).toFloat()
    val at = listOf(g.left to g.top, g.right to g.top, g.left to g.bottom, g.right to g.bottom).map { (x, y) -> x * c - y * s to x * s + y * c }
    return LayerCut(min(-a, at.minOf { it.first }), min(-b, at.minOf { it.second }), max(a, at.maxOf { it.first }), max(b, at.maxOf { it.second })) }

/** Lo que se ve de la capa [id], con las de su conjunto: su caja, más lo que dejen en el suelo y las esquinas que se salgan. Para que al entrar desde fuera no asomen antes. */
internal fun DesignPage.seenOf(id: Int): DesignBox { val box = boxOf(id); val i = item(id)!!; val l = (if (i.group == 0) listOf(i) else items.filter { it.group == i.group }).flatMap { x -> listOfNotNull(x.ground(), x.sight.takeIf { x.tilt != null }).map { g -> DesignBox(x.x + g.left, x.y + g.top, x.x + g.right, x.y + g.bottom) } } + box
    return DesignBox(l.minOf { it.left }, l.minOf { it.top }, l.maxOf { it.right }, l.maxOf { it.bottom }) }
