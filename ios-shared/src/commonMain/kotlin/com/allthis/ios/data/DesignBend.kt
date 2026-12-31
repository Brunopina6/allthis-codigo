package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

// Estudio de diseño: texto en curva. Aquí, solo las cuentas del arco; las letras las coloca ui/DesignDraw.kt.

/**
 * El arco por el que va un texto: [radius] es el de la línea que pasa por media altura de las letras y [half], la mitad de su ángulo en
 * radianes. Con [arch], el centro queda debajo (las letras, por fuera, como en la parte de arriba de un sello); si no, encima. Las medidas
 * se cuentan desde la esquina de su caja.
 */
class DesignArc internal constructor(val arch: Boolean, val radius: Float, val half: Float, /** Media banda: lo que sube y baja una letra desde la línea. */ val band: Float) {
    private val outer = radius + band
    val w = 2 * if (half < PI / 2) outer * sin(half) else outer
    val h = outer - cos(half) * if (half < PI / 2) max(0f, radius - band) else outer
    /** Alto al que queda el centro del círculo; puede caer fuera de la caja. */
    val cy = if (arch) outer else h - outer

    /** Dónde va, y con qué giro en grados, el punto que en el texto recto está a [d] de su mitad. */
    fun at(d: Float): Triple<Float, Float, Float> { val a = d / radius; val turn = (a * 180 / PI).toFloat()
        return if (arch) Triple(w / 2 + radius * sin(a), cy - radius * cos(a), turn) else Triple(w / 2 + radius * sin(a), cy + radius * cos(a), -turn) }

    /** ¿Cae el punto en la banda de las letras? El hueco de en medio no es del texto: ahí suele ir un dibujo. */
    fun holds(x: Float, y: Float, slop: Float): Boolean { val dx = x - w / 2; val dy = if (arch) cy - y else y - cy
        return abs(hypot(dx, dy) - radius) <= band + slop && abs(atan2(dx, dy)) <= half + slop / radius }

    companion object {
        /** Más vuelta juntaría el principio con el final. */
        const val MOST = 340 * PI / 180
        /** Un texto más largo no se curva: ni se leería ni se dibujaría con soltura. */
        const val LONGEST = 120
        internal const val BAND = 0.6f

        /** Un texto de [length] de largo con la curva [bend]. Si no cabe en el círculo, el círculo crece. */
        fun of(bend: Float, length: Float, font: Float): DesignArc { val r = maxOf(abs(bend), least(length, font)); return DesignArc(bend > 0, r, length / r / 2, font * BAND) }

        /** El de un texto ya medido, sacado de su caja. */
        internal fun of(i: DesignItem): DesignArc? { if (!i.bent) return null
            val band = i.fontSize * BAND; val outer = maxOf(abs(i.bend) + band, i.fontSize * 0.9f + band, i.w / 2)
            return DesignArc(i.bend > 0, outer - band, (if (i.h > outer) acos((1 - i.h / outer).coerceIn(-1f, 1f)) else asin((i.w / 2 / outer).coerceIn(0f, 1f))), band) }

        /** El radio más pequeño que admite: con menos se juntarían los extremos o, si es corto, se pisarían las letras. */
        private fun least(length: Float, font: Float) = maxOf((length / MOST).toFloat(), font * 0.9f)
        /** De −1 a 1: cuánto se ha curvado un texto, para el mando. El 100 % es lo más que admite ese texto. */
        fun amount(bend: Float, length: Float, font: Float): Float = if (bend == 0f) 0f else (least(length, font) / bend).coerceIn(-1f, 1f)
        fun bend(amount: Float, length: Float, font: Float): Float = if (abs(amount) < 0.005f) 0f else least(length, font) / amount
    }
}

/** Texto en curva. */
val DesignItem.bent get() = kind == DesignKind.TEXT && bend != 0f
