package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// Editor de fotos, bloque 2f: perspectiva. Es lo que se vería girando la cámara unos grados después de hacer la foto: las líneas rectas
// siguen rectas y las que se juntaban vuelven a ser paralelas. Va después del espejo y los cuartos de vuelta, y antes de enderezar.

/** Matriz de 3 × 3 por filas: lleva un punto (x, y, 1) a otro, dividiendo al final por el tercer valor. */
internal class Lens(val m: DoubleArray) {
    /** Primero [first] y después esta. */
    operator fun times(first: Lens) = Lens(DoubleArray(9) { i -> val r = i / 3 * 3; val c = i % 3; m[r] * first.m[c] + m[r + 1] * first.m[c + 3] + m[r + 2] * first.m[c + 6] })
    fun w(x: Double, y: Double) = m[6] * x + m[7] * y + m[8]
    fun map(x: Double, y: Double): Pair<Double, Double> { val w = w(x, y); return (m[0] * x + m[1] * y + m[2]) / w to (m[3] * x + m[4] * y + m[5]) / w }
    val det: Double get() = m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6])
    /** La que deshace esta (el tamaño de los tres valores da igual: se dividen). */
    fun inverse() = Lens(doubleArrayOf(
        m[4] * m[8] - m[5] * m[7], m[2] * m[7] - m[1] * m[8], m[1] * m[5] - m[2] * m[4],
        m[5] * m[6] - m[3] * m[8], m[0] * m[8] - m[2] * m[6], m[2] * m[3] - m[0] * m[5],
        m[3] * m[7] - m[4] * m[6], m[1] * m[6] - m[0] * m[7], m[0] * m[4] - m[1] * m[3],
    ))
    /** Cuánto crece algo pequeño que está en ([x], [y]): de media y en la dirección en que más. */
    fun grows(x: Double, y: Double): Pair<Double, Double> {
        val w = w(x, y); val (u, v) = map(x, y)
        val a = (m[0] - u * m[6]) / w; val b = (m[3] - v * m[6]) / w; val c = (m[1] - u * m[7]) / w; val d = (m[4] - v * m[7]) / w
        val j = abs(a * d - b * c); val s = a * a + b * b + c * c + d * d
        return sqrt(j) to sqrt((s + sqrt(max(0.0, s * s - 4 * j * j))) / 2)
    }

    companion object {
        fun move(x: Double, y: Double) = Lens(doubleArrayOf(1.0, 0.0, x, 0.0, 1.0, y, 0.0, 0.0, 1.0))
        fun scale(k: Double) = Lens(doubleArrayOf(k, 0.0, 0.0, 0.0, k, 0.0, 0.0, 0.0, 1.0))
        fun turn(rad: Double) = Lens(doubleArrayOf(cos(rad), -sin(rad), 0.0, sin(rad), cos(rad), 0.0, 0.0, 0.0, 1.0))
        val mirror get() = Lens(doubleArrayOf(-1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))
    }
}

internal object PhotoTilt {
    /** Grados, en cada sentido. Con más, lo de un lado saldría estirado y borroso. */
    const val MAX = 25f
    /** Distancia de la cámara, en lados mayores de la foto: la de la cámara principal de un móvil (unos 26 mm). */
    private const val FAR = 0.75

    /**
     * Girar la cámara. Con el centro de la foto en (0, 0) y su lado mayor como unidad: [v] positivo ensancha lo de arriba y [h], lo de la
     * derecha. Los dos a la vez son un solo giro: así da igual girar la foto antes o después.
     */
    fun camera(v: Double, h: Double): Lens {
        val deg = hypot(v, h); if (deg == 0.0) return Lens.scale(1.0)
        val ex = h / deg; val ey = -v / deg; val c = cos(deg * PI / 180); val s = sin(deg * PI / 180)
        return Lens(doubleArrayOf(1 + (c - 1) * ex * ex, (c - 1) * ex * ey, ex * FAR * s, (c - 1) * ex * ey, 1 + (c - 1) * ey * ey, ey * FAR * s, -s * ex / FAR, -s * ey / FAR, c))
    }

    /**
     * La cámara girada y la foto enderezada [lean] grados, ya ampliada y centrada para que llene un marco de [fw] × [fh] sin esquinas
     * vacías y perdiendo lo menos posible. Va de la foto al marco, los dos con el centro en (0, 0) y en píxeles.
     */
    fun fill(fw: Double, fh: Double, v: Double, h: Double, lean: Double): Lens {
        val long = max(fw, fh); val x = fw / 2 / long; val y = fh / 2 / long; val m = Lens.turn(lean * PI / 180) * camera(v, h)
        // Los cuatro lados de la foto ya inclinada, cada uno como «lo de dentro cumple n · p ≤ d», y lo que el marco ocupa hacia ese lado.
        val q = listOf(m.map(-x, -y), m.map(x, -y), m.map(x, y), m.map(-x, y))
        val sides = q.indices.map { i -> val (ax, ay) = q[i]; val (bx, by) = q[(i + 1) % 4]; val l = hypot(bx - ax, by - ay); val nx = (by - ay) / l; val ny = -(bx - ax) / l; doubleArrayOf(nx, ny, nx * ax + ny * ay, abs(nx) * x + abs(ny) * y) }
        /** Lo que hay que ampliar con el marco centrado en ([ox], [oy]); fuera de la foto, cada vez peor. */
        fun need(ox: Double, oy: Double) = sides.maxOf { (nx, ny, d, room) -> val left = d - nx * ox - ny * oy; if (left > 1e-3) room / left else 1e6 * (1 - left) }
        // Con la foto muy enderezada hay muchos sitios casi igual de buenos: tira hacia el centro lo bastante para no saltar de uno a otro al
        // mover el mando, aunque se amplíe una pizca más.
        fun cost(ox: Double, oy: Double) = need(ox, oy) + 0.3 * (ox * ox + oy * oy)
        fun best(lo0: Double, hi0: Double, f: (Double) -> Double): Double { var lo = lo0; var hi = hi0; repeat(45) { val a = lo + (hi - lo) / 3; val b = hi - (hi - lo) / 3; if (f(a) <= f(b)) hi = b else lo = a }; return (lo + hi) / 2 }
        val x0 = q.minOf { it.first }; val x1 = q.maxOf { it.first }; val y0 = q.minOf { it.second }; val y1 = q.maxOf { it.second }
        fun row(ox: Double) = best(y0, y1) { cost(ox, it) }
        val ox = best(x0, x1) { cost(it, row(it)) }; val oy = row(ox)
        return Lens.scale(need(ox, oy) * long) * Lens.move(-ox, -oy) * m * Lens.scale(1 / long)
    }
}
