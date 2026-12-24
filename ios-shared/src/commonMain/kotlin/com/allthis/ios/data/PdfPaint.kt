package com.allthis.ios.data

/**
 * Lo que pinta una página de un PDF, en orden: para saber si su texto es la capa que deja un escáner sobre la foto de la hoja (invisible, o
 * tapada por ella) o es el texto de verdad, aunque lleve un membrete a toda página. No dibuja nada; solo sigue las órdenes.
 * [left], [bottom], [width], [height]: la parte de la página que se ve, en sus medidas.
 */
class PdfPaint(private val left: Double, private val bottom: Double, private val width: Double, private val height: Double) {
    /** [alpha]: de 0, transparente, a 1. [mixed]: se mezcla con lo de debajo, sin taparlo. [out], [veil]: lo mismo, del dibujo que lo contiene. */
    private class State(val m: DoubleArray, val mode: Int = 0, val alpha: Double = 1.0, val mixed: Boolean = false, val out: Double = 1.0, val veil: Boolean = false) {
        fun with(m: DoubleArray = this.m, mode: Int = this.mode, alpha: Double = this.alpha, mixed: Boolean = this.mixed, out: Double = this.out, veil: Boolean = this.veil) = State(m, mode, alpha, mixed, out, veil)
        val solid get() = alpha * out > 0.98 && !mixed && !veil
    }
    private class Event(val letters: Int, val unseen: Boolean, val cells: BooleanArray?)
    private var now = State(doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)); private val saved = ArrayList<State>(); private val events = ArrayList<Event>(); private val over = BooleanArray(SIDE * SIDE); private var dots = 0.0

    fun save() { saved += now }
    fun restore() { if (saved.isNotEmpty()) now = saved.removeAt(saved.size - 1) }
    /** Lo que venga después, con estas medidas. */
    fun move(m: List<Double>) { if (m.size != 6 || m.any { !it.isFinite() }) return; val n = now.m
        now = now.with(doubleArrayOf(m[0] * n[0] + m[1] * n[2], m[0] * n[1] + m[1] * n[3], m[2] * n[0] + m[3] * n[2], m[2] * n[1] + m[3] * n[3], m[4] * n[0] + m[5] * n[2] + n[4], m[4] * n[1] + m[5] * n[3] + n[5])) }
    /** Cómo se pinta el texto: el modo 3 es invisible. */
    fun mode(n: Int) { now = now.with(mode = n) }
    /** Cuánto se transparenta lo que venga y si se mezcla con lo de debajo. Null: sigue como estaba. */
    fun fade(alpha: Double?, mixed: Boolean?) { now = now.with(alpha = alpha?.takeIf { it.isFinite() } ?: now.alpha, mixed = mixed ?: now.mixed) }
    fun text(letters: Int) { if (letters > 0) events += Event(letters, now.mode == 3 || now.alpha * now.out < 0.02, null) }
    /** Un dibujo hecho de otros: lo que cambie dentro no sale de él. */
    fun group(m: List<Double>, inside: () -> Unit) { save(); val depth = saved.size; now = now.with(alpha = 1.0, mixed = false, out = now.out * now.alpha, veil = now.veil || now.mixed); move(m); try { inside() } finally { while (saved.size > depth) saved.removeAt(saved.size - 1); restore() } }

    /** Una imagen, de [w] por [h] puntos. [solid]: tapa lo que tenga debajo. */
    fun image(w: Long, h: Long, solid: Boolean) {
        if (width <= 0 || height <= 0) return; val m = now.m; val xs = listOf(m[4], m[4] + m[0], m[4] + m[2], m[4] + m[0] + m[2]); val ys = listOf(m[5], m[5] + m[1], m[5] + m[3], m[5] + m[1] + m[3])
        val x0 = (xs.min() - left) / width * SIDE; val x1 = (xs.max() - left) / width * SIDE; val y0 = (ys.min() - bottom) / height * SIDE; val y1 = (ys.max() - bottom) / height * SIDE; var any = false
        val c = BooleanArray(SIDE * SIDE) { i -> val x = i % SIDE + 0.5; val y = i / SIDE + 0.5; (x in x0..x1 && y in y0..y1).also { if (it) { any = true; over[i] = true } } }
        if (any) { dots += w.toDouble() * h; if (solid && now.solid) events += Event(0, false, c) }
    }

    /** La mayor parte de su texto no se ve, y lo que se ve es la foto de la hoja. */
    val layer: Boolean get() {
        if (dots < DOTS || over.count { it } < over.size * 0.6) return false
        val top = BooleanArray(over.size); var hidden = 0L; var seen = 0L
        // Del final al principio: lo escrito antes de la foto queda debajo.
        for (e in events.asReversed()) if (e.cells != null) e.cells.forEachIndexed { i, on -> if (on) top[i] = true } else if (e.unseen || top.count { it } >= top.size * 0.8) hidden += e.letters else seen += e.letters
        return hidden > 0 && hidden >= seen
    }
    private companion object { const val SIDE = 20; const val DOTS = 360_000.0 }
}
