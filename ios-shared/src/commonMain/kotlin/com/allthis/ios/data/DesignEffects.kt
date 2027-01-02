package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sombra o resplandor de un objeto. [blur] (difuminado) y [distance], en partes de la medida del objeto ([DesignItem.unit]): al ampliarlo crecen con él.
 * [angle]: hacia dónde cae en el lienzo (0 = derecha, 90 = abajo), aunque el objeto esté girado.
 */
@Serializable
data class DesignShadow(val color: Long = 0xFF000000, val alpha: Float = 0.35f, val blur: Float = 0.05f, val angle: Float = 60f, val distance: Float = 0.05f)

/** Luz y color de una foto puesta encima, con las mismas cuentas que la de debajo ([PhotoColor]): para que parezcan hechas a la vez. Solo cambia cómo se dibuja, nunca su archivo. */
@Serializable
data class ItemLight(
    val exposure: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f, val warmth: Float = 0f, val tint: Float = 0f,
    val highlights: Float = 0f, val shadows: Float = 0f, val whites: Float = 0f, val blacks: Float = 0f,
    /** Como en [PhotoTone]: vacía = recta. */
    val curve: List<CurvePoint> = emptyList(), val red: List<CurvePoint> = emptyList(), val green: List<CurvePoint> = emptyList(), val blue: List<CurvePoint> = emptyList(),
) {
    /** Dentro de sus límites, o null si no cambia nada. */
    fun sane(): ItemLight? {
        // Tres pasos arriba y tres abajo no dejan un cero exacto.
        fun ok(v: Float, max: Float = 1f) = if (v.isNaN() || v.isInfinite() || v in -0.001f..0.001f) 0f else v.coerceIn(-max, max)
        return ItemLight(ok(exposure, EXPOSURE), ok(contrast), ok(saturation), ok(warmth), ok(tint), ok(highlights), ok(shadows), ok(whites), ok(blacks), ToneCurve.sane(curve), ToneCurve.sane(red), ToneCurve.sane(green), ToneCurve.sane(blue)).takeIf { it != ItemLight() }
    }
    /** Lo mismo, dicho como se le diría a la foto de debajo. */
    fun edit() = PhotoEdit(exposure = exposure, contrast = contrast, saturation = saturation, warmth = warmth, tone = tone())
    /** Lo que la matriz no puede hacer, con el tinte. */
    fun tone() = PhotoTone(highlights, shadows, whites, blacks, tint, curve = curve, red = red, green = green, blue = blue)
    fun with(t: PhotoTone) = copy(highlights = t.highlights, shadows = t.shadows, whites = t.whites, blacks = t.blacks, tint = t.tint, curve = t.curve, red = t.red, green = t.green, blue = t.blue)
    /** Altas luces, sombras, blancos, negros o curvas: lo que va después de la matriz. */
    val curved: Boolean get() = tone().copy(tint = 0f) != PhotoTone()
    fun matrix() = PhotoColor.matrix(edit())
    /** Para el rojo, el verde y el azul que salen de la matriz, en qué se queda cada valor de 0 a 255; null si en lo mismo. */
    fun lines(): List<ByteArray>? = if (curved) ToneMap.of(edit())?.let { m -> List(3, m::line) } else null

    companion object { const val EXPOSURE = 2f }
}

/** Un aspecto ya preparado, para no empezar de cero. */
enum class DesignLook(val label: String) {
    NONE("Sin efecto"), SOFT("Sombra suave"), FLOAT("Flotando"), HARD("Sombra dura"), GLOW("Resplandor"), STICKER("Pegatina"), OUTLINE("Contorno"), BLUR("Desenfocado");

    fun on(i: DesignItem): DesignItem {
        val clean = i.copy(shadow = null, edge = 0f, edgeColor = 0xFFFFFFFF, soft = 0f)
        // En un texto o un icono, el contorno blanco sobre papel blanco no se vería: se elige el que contrasta con su color.
        val against = if (i.painted && !Designs.dark(i.color)) 0xFF1A1A1A else 0xFFFFFFFF
        return when (this) {
            NONE -> clean
            SOFT -> clean.copy(shadow = DesignShadow())
            FLOAT -> clean.copy(shadow = DesignShadow(alpha = 0.3f, blur = 0.12f, angle = 90f, distance = 0.16f))
            HARD -> clean.copy(shadow = DesignShadow(alpha = 1f, blur = 0f, angle = 45f, distance = 0.07f, color = if (i.painted && Designs.dark(i.color)) 0xFFF4C430 else 0xFF1A1A1A))
            GLOW -> clean.copy(shadow = DesignShadow(color = if (i.painted) i.color else 0xFFFFD23F, alpha = 0.9f, blur = 0.12f, distance = 0f))
            STICKER -> clean.copy(edge = 0.05f, edgeColor = 0xFFFFFFFF, shadow = DesignShadow(alpha = 0.4f, blur = 0.04f, angle = 90f, distance = 0.03f))
            OUTLINE -> clean.copy(edge = 0.03f, edgeColor = against)
            BLUR -> clean.copy(soft = 0.04f)
        }
    }

    companion object {
        const val MAX_EDGE = 0.2f; const val MAX_SOFT = 0.2f; const val MAX_BLUR = 0.4f; const val MAX_FAR = 0.6f
        /** El que lleva [i], o null si se ha retocado. */
        fun of(i: DesignItem) = entries.firstOrNull { it.on(i) == i }
    }
}

/** Con qué se miden los efectos: la letra de un texto; en lo demás, un lado intermedio (una línea fina también puede llevar sombra). */
val DesignItem.unit get() = if (kind == DesignKind.TEXT) fontSize else sqrt(w * h)

/** Hacia dónde cae la sombra, en los ejes del propio objeto (girado y quizá vuelto). */
internal fun DesignItem.shadowOffset(s: DesignShadow): Pair<Float, Float> {
    val a = (s.angle - rotation) * PI / 180; val d = s.distance * unit
    return (cos(a) * d).toFloat() * (if (mirror) -1 else 1) to (sin(a) * d).toFloat()
}
