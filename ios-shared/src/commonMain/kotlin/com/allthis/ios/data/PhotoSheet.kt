package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// Editor de fotos, bloque 2f: las cuatro esquinas de una hoja, un cuadro o una pantalla. Lo que hay entre ellas pasa a ser la foto, visto de
// frente; el espejo, los giros, la perspectiva y el recorte van después. Se guardan en partes de la foto original: x e y de la de arriba a la
// izquierda, la de arriba a la derecha, la de abajo a la derecha y la de abajo a la izquierda.

/** Lo que hay entre las cuatro esquinas, de frente: [lens] lleva la foto, en píxeles, a un rectángulo de [w] × [h]. */
internal class FlatSheet(val lens: Lens, val w: Double, val h: Double)

object PhotoSheet {
    /** La distancia de la cámara si las esquinas no la dicen, en lados mayores: la misma que en [PhotoTilt]. */
    private const val FAR = 0.75
    /** El lado lejano, como poco, a esta parte del cercano: más allá no queda detalle que estirar. */
    private const val STEEP = 0.12
    val whole = listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
    /** Con las que se empieza a marcar: algo hacia dentro, para que se vean y se puedan coger. */
    val start = listOf(0.12f, 0.12f, 0.88f, 0.12f, 0.88f, 0.88f, 0.12f, 0.88f)

    /** Del cuadrado de lado 1 a las cuatro esquinas; null si no forman un cuadrilátero sin cruces ni entrantes. */
    internal fun square(c: List<Double>): Lens? {
        for (i in 0..3) { fun x(j: Int) = c[(i + j) % 4 * 2]
            fun y(j: Int) = c[(i + j) % 4 * 2 + 1]
            if ((x(1) - x(0)) * (y(2) - y(1)) - (y(1) - y(0)) * (x(2) - x(1)) <= 0) return null }
        val dx1 = c[2] - c[4]; val dy1 = c[3] - c[5]; val dx2 = c[6] - c[4]; val dy2 = c[7] - c[5]; val sx = c[0] - c[2] + c[4] - c[6]; val sy = c[1] - c[3] + c[5] - c[7]
        val den = dx1 * dy2 - dx2 * dy1; val g = (sx * dy2 - dx2 * sy) / den; val h = (dx1 * sy - sx * dy1) / den
        return Lens(doubleArrayOf(c[2] - c[0] + g * c[2], c[6] - c[0] + h * c[6], c[0], c[3] - c[1] + g * c[3], c[7] - c[1] + h * c[7], c[1], g, h, 1.0))
    }

    /** Vale para enderezar: en su orden, sin cruzarse, ni diminuta ni vista casi de canto. */
    fun fits(c: List<Float>): Boolean {
        if (c.size != 8 || c.any { it.isNaN() || it < 0f || it > 1f }) return false
        val s = square(c.map { it.toDouble() }) ?: return false; val far = listOf(1.0, 1 + s.m[6], 1 + s.m[7], 1 + s.m[6] + s.m[7])
        return (0..3).all { i -> val j = (i + 1) % 4; hypot(c[j * 2] - c[i * 2], c[j * 2 + 1] - c[i * 2 + 1]) >= 0.05f } && far.min() >= STEEP * far.max()
    }
    /** Las que se guardan: ninguna si no valen o si son la foto entera. */
    fun clean(c: List<Float>) = if (c == whole || !fits(c)) emptyList() else c

    /**
     * El rectángulo de verdad de esas esquinas, en una foto de [w] × [h]. Sus proporciones salen de la propia perspectiva: si se ve inclinada en
     * los dos sentidos, también se sabe el objetivo con que se hizo; si no, se supone el normal de un móvil. No supera los píxeles de la foto.
     */
    internal fun of(c: List<Float>, w: Int, h: Int): FlatSheet {
        val long = max(w, h).toDouble(); val q = List(8) { if (it % 2 == 0) (c[it] - 0.5) * w / long else (c[it] - 0.5) * h / long }; val s = square(q)!!; val m = s.m
        val seen = -(m[0] * m[1] + m[3] * m[4]) / (m[6] * m[7]); val f2 = if (abs(m[6]) > 0.08 && abs(m[7]) > 0.08 && seen in 0.2..16.0) seen else FAR * FAR
        val ratio = sqrt((m[0] * m[0] + m[3] * m[3] + f2 * m[6] * m[6]) / (m[1] * m[1] + m[4] * m[4] + f2 * m[7] * m[7]))
        fun side(i: Int, j: Int) = hypot(q[j * 2] - q[i * 2], q[j * 2 + 1] - q[i * 2 + 1]) * long
        // Del tamaño del lado más cercano: ahí está el detalle.
        val rw = max(max(side(0, 1), side(3, 2)), max(side(0, 3), side(1, 2)) * ratio); val k = min(1.0, sqrt(w.toDouble() * h / (rw * rw / ratio))); val tw = rw * k; val th = tw / ratio
        return FlatSheet(Lens(doubleArrayOf(tw, 0.0, 0.0, 0.0, th, 0.0, 0.0, 0.0, 1.0)) * s.inverse() * Lens(doubleArrayOf(1 / long, 0.0, -w / 2 / long, 0.0, 1 / long, -h / 2 / long, 0.0, 0.0, 1.0)), tw, th)
    }
}

/**
 * El trozo de la foto que hace falta para un dibujo con perspectiva, para un motor que solo sabe llevar las cuatro esquinas de una imagen a otro
 * sitio. La foto se gira antes ([c] y [s]: coseno y seno; u = c·x + s·y, v = −s·x + c·y) para que ninguna de esas esquinas quede detrás de la
 * cámara; el trozo va de ([u], [v]) y mide [w] × [h]. [to]: dónde cae cada esquina, desde la de arriba a la izquierda y como las agujas del reloj.
 */
internal class Patch(val c: Double, val s: Double, val u: Double, val v: Double, val w: Double, val h: Double, val to: List<Pair<Double, Double>>)

/** [around]: píxeles de la foto que se cogen de más, para que el borde no se mezcle con lo vacío. */
internal fun RenderPlan.patch(around: Double): Patch {
    val back = lens.inverse(); val g = hypot(p, q); val turned = g * max(width, height) > 1e-9 && g > 0; val s = if (turned) -p / g else 0.0; val c = if (turned) q / g else 1.0
    val l = listOf(0 to 0, width to 0, width to height, 0 to height).map { (x, y) -> back.map(x.toDouble(), y.toDouble()) }.map { (x, y) -> c * x + s * y to -s * x + c * y }
    fun to(u: Double, v: Double) = map(c * u - s * v, s * u + c * v)
    // Lo más lejano está arriba: el margen no llega al horizonte.
    val u0 = l.minOf { it.first }; val v0 = l.minOf { it.second }; val m = if (turned) min(around, (r + g * v0) / (2 * g)) else around
    val x0 = u0 - m; val y0 = v0 - m; val x1 = l.maxOf { it.first } + m; val y1 = l.maxOf { it.second } + m
    return Patch(c, s, x0, y0, x1 - x0, y1 - y0, listOf(to(x0, y0), to(x1, y0), to(x1, y1), to(x0, y1)))
}
