package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

// Fotomontaje: proponer la luz de una foto puesta encima para que se parezca a la de debajo.

/**
 * Compara las dos fotos ENTERAS, también lo que el recorte esconde: así un jersey rojo no se toma por luz roja. Es una propuesta con los mandos de
 * siempre, no un arreglo seguro: en fotos con contenido muy distinto puede quedar peor, y se deshace.
 */
internal object LightMatch {
    /** Brillo medio y cuánto varía, de 0 a 1, y el color general de la luz. */
    class Look(val mean: Double, val spread: Double, val r: Double, val g: Double, val b: Double)

    /** [px]: 0xAARRGGBB sin multiplicar. Lo transparente no cuenta. Null si casi no hay nada que mirar. */
    fun look(px: IntArray): Look? {
        var n = 0; var sum = 0.0; var two = 0.0; var m = 0; val c = DoubleArray(3)
        for (p in px) { if (p ushr 24 < 128) continue; val r = (p shr 16 and 255) / 255.0; val g = (p shr 8 and 255) / 255.0; val b = (p and 255) / 255.0; val l = 0.2126 * r + 0.7152 * g + 0.0722 * b; n++; sum += l; two += l * l
            // Lo quemado y lo negro no dicen de qué color es la luz. Con la sexta potencia manda lo claro, que lo dice mejor.
            if (max(r, max(g, b)) < 0.97 && min(r, min(g, b)) > 0.02) { m++; c[0] += r.pow(6); c[1] += g.pow(6); c[2] += b.pow(6) } }
        if (n < 50) return null
        val mean = sum / n; fun tint(i: Int) = if (m < n * 0.02) 1.0 else (c[i] / m).pow(1 / 6.0)
        return Look(mean, sqrt(max(0.0, two / n - mean * mean)), tint(0), tint(1), tint(2))
    }

    /** Hasta dónde se corrige: todo sería pasarse, porque parte de la diferencia es lo que sale en cada foto. Medido con fotos reales partidas en dos. */
    private const val PART = 0.6
    /** Una diferencia de brillo menor que esta no se toca. */
    private const val NEAR = 0.06

    /** La luz para que [from] se parezca a [to]. Null si ya se parecen. */
    fun match(from: Look, to: Look): ItemLight? {
        val apart = to.mean - from.mean; val part = PART * ((abs(apart) - NEAR) / NEAR).coerceIn(0.0, 1.0)
        // La cuenta de PhotoColor: (v · luz − 0,5) · contraste + 0,5. Se buscan los dos para dar el brillo y la variación pedidos.
        val wide = sqrt(max(0.02, to.spread) / max(0.02, from.spread)); val mean = from.mean + apart * part
        val k = (1 + 2 * (wide * from.mean - mean)).coerceIn(0.55, 1.45); val gain = (((mean - 0.5) / k + 0.5) / max(0.02, from.mean)).coerceIn(0.35, 2.8)
        val q = to.r / to.b / (from.r / from.b); val z = to.g / sqrt(to.r * to.b) / (from.g / sqrt(from.r * from.b))
        fun near(v: Double, least: Double) = if (abs(v) < least) 0f else v.toFloat()
        return ItemLight(exposure = near(ln(gain) / ln(2.0), 0.05), contrast = near((k - 1) / 0.6, 0.05), warmth = near(((q - 1) / (0.12 * (q + 1)) * PART).coerceIn(-1.0, 1.0), 0.08), tint = near(((1 - z) / (0.08 + 0.06 * z) * PART).coerceIn(-1.0, 1.0), 0.08)).sane()
    }
}
