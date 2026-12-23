package com.allthis.ios.data

import kotlinx.serialization.Serializable

// Editor de fotos, bloque 2g: fotos RAW. Un RAW es lo que ha visto el sensor, sin acabar: hay que revelarlo. El revelado va antes que todo lo
// demás y se hace desde el archivo original cada vez, así que subir la luz o cambiar la temperatura aquí conserva más detalle que después.

/** Cómo se revela un RAW. Lo que es null se deja como lo propone la cámara o el iPhone para esa foto. */
@Serializable
data class RawLook(
    /** Pasos de luz (−3…3). */
    val exposure: Float = 0f,
    /** Temperatura de la luz de la escena, en kelvin, y su tinte (de verde a magenta). */
    val temperature: Float? = null,
    val tint: Float? = null,
    /** Cuánto se aclaran las sombras (0…2; 1, lo normal). */
    val shadows: Float = 1f,
    /** De 0 a 1. */
    val tone: Float? = null,
    val noise: Float? = null,
    val colorNoise: Float? = null,
) {
    fun clamped() = RawLook(
        ok(exposure, 0f, -LIGHT, LIGHT), temperature.within(COLD, WARM), tint.within(-TINT, TINT), ok(shadows, 1f, 0f, 2f),
        tone.within(0f, 1f), noise.within(0f, 1f), colorNoise.within(0f, 1f),
    )
    private fun ok(v: Float, or: Float, a: Float, b: Float) = if (v.isNaN()) or else v.coerceIn(a, b) + 0f
    private fun Float?.within(a: Float, b: Float) = this?.takeIf { !it.isNaN() }?.let { it.coerceIn(a, b) + 0f }

    companion object {
        const val LIGHT = 3f; const val TINT = 150f
        /** Los límites de Core Image. */
        const val COLD = 2000f; const val WARM = 50000f
    }
}

/** De dónde parte el revelado de una foto. Null: esa foto no admite el ajuste. */
data class RawInfo(val temperature: Float, val tint: Float, val tone: Float?, val noise: Float?, val colorNoise: Float?)

/** El revelado de cada plataforma. En el ordenador no hay: solo uno ficticio para las pruebas. */
expect object PhotoRaw {
    /** Lee el archivo: fuera del hilo de la interfaz. Null si no se puede revelar aquí. */
    fun info(path: String): RawInfo?
}

/** El mismo dibujo para la foto reducida a [kx] de ancho y [ky] de alto (partes de la de verdad). */
fun RenderPlan.reduced(kx: Double, ky: Double) = copy(a = a / kx, b = b / kx, c = c / ky, d = d / ky, p = p / kx, q = q / ky)
