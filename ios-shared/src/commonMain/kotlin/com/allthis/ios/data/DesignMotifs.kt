package com.allthis.ios.data

import kotlinx.serialization.Serializable

// Estudio de diseño: fondos con motivo y con textura. Se dibujan por cálculo (ui/MotifPaint.kt), sin imágenes de otros.

/** [random]: los trozos van sueltos y se pueden repartir de otra manera. */
@Serializable enum class DesignMotif(val label: String, val random: Boolean = false) {
    DOTS("Lunares"), STRIPES("Rayas"), DIAGONAL("Rayas en diagonal"), GRID("Cuadrícula"), GINGHAM("Cuadros"), CHECKER("Ajedrez"),
    WAVES("Ondas"), ZIGZAG("Zigzag"), SCALES("Escamas"), HEX("Panal"), TRIANGLES("Triángulos"), HEARTS("Corazones"), FLOWERS("Flores"),
    LEAVES("Hojas", true), STARS("Destellos", true), CONFETTI("Confeti", true), TERRAZZO("Terrazo", true), BUBBLES("Burbujas", true), BLOBS("Manchas", true), HILLS("Colinas", true),
    RAYS("Rayos"), RINGS("Círculos"), PAPER("Papel"), LINEN("Lino"), GRAIN("Grano"),
    // Los nuevos, siempre al final: su puesto decide la disposición de los que llevan azar.
    BRICKS("Ladrillos", true), HERRINGBONE("Espiga"), PLAID("Escocés"), LINES("Renglones"), WOOD("Madera", true), MARBLE("Mármol", true), CORK("Corcho"), DENIM("Vaquero"),
}

/** Lo que se dibuja sobre el color del fondo. [amount]: cuánto se nota; [size]: de menudo (0) a grande (1), en proporción al lienzo. */
@Serializable
data class DesignBack(val motif: DesignMotif, val color: Long, val amount: Float = 1f, val size: Float = 0.4f, val seed: Int = 1) {
    /** Un proyecto dañado no puede pedir algo imposible de dibujar. */
    fun sane() = copy(amount = ok(amount, 1f), size = ok(size, 0.4f))
    private fun ok(v: Float, or: Float) = if (v.isNaN()) or else v.coerceIn(0f, 1f)

    companion object {
        /** Un color que se distingue de [ground] sin estorbar a lo que se ponga encima. */
        fun tint(ground: Long?): Long { val g = ground ?: KitColors.WHITE; return KitColors.mix(g, if (Designs.dark(g)) KitColors.WHITE else 0xFF1B2F55, 0.16) }
    }
}

/** Un fondo guardado en «Mi estilo»: los colores y el motivo de una página. */
@Serializable
data class KitBack(val a: Long?, val b: Long? = null, val angle: Float = 90f, val back: DesignBack? = null) {
    fun on(p: DesignPage) = p.copy(background = a, background2 = b, gradient = if (b == null) p.gradient else angle, back = back)
    /** Cómo es, para quien no lo ve. */
    val says get() = listOfNotNull(a?.let(Designs::colorName) ?: "transparente", b?.let { "degradado a ${Designs.colorName(it)}" }, back?.motif?.label?.lowercase()).joinToString(", ")
    companion object { fun of(p: DesignPage) = KitBack(p.background, p.background2, if (p.background2 == null) 90f else p.gradient, p.back) }
}

/** Un fondo completo ya combinado: color o degradado y, si lleva, motivo. */
class ReadyBack internal constructor(val id: String, val name: String, private val a: Long, private val b: Long? = null, private val angle: Float = 90f, private val back: DesignBack? = null) {
    fun on(p: DesignPage) = p.copy(background = a, background2 = b, gradient = angle, back = back)

    companion object {
        private fun m(motif: DesignMotif, color: Long, size: Float = 0.4f, amount: Float = 1f, seed: Int = 1) = DesignBack(motif, color, amount, size, seed)
        val all = listOf(
            ReadyBack("amanecer", "Amanecer", 0xFFFFE3C2, 0xFFF59A8B), ReadyBack("atardecer", "Atardecer", 0xFF3B1E54, 0xFFF08A5D),
            ReadyBack("laguna", "Laguna", 0xFFD9F4EE, 0xFF5FB8B2, 60f), ReadyBack("lavanda", "Lavanda", 0xFFF3ECFF, 0xFFB9A2E3, 45f),
            ReadyBack("melocoton", "Melocotón", 0xFFFFF0E5, 0xFFFFBE9B, 45f), ReadyBack("medianoche", "Medianoche", 0xFF0E1230, 0xFF37427F),
            ReadyBack("esmeralda", "Esmeralda", 0xFF0F3B33, 0xFF2F8F6F, 45f), ReadyBack("grafito", "Grafito", 0xFF1D1F24, 0xFF4A4F59, 45f),
            ReadyBack("papel", "Papel", 0xFFF8F2E6, back = m(DesignMotif.PAPER, 0xFFC8B48C, 0.5f, 0.8f)), ReadyBack("lino", "Lino", 0xFFEFE8DA, back = m(DesignMotif.LINEN, 0xFFB9A987, 0.5f, 0.8f)),
            ReadyBack("carton", "Cartón", 0xFFC79A6B, back = m(DesignMotif.PAPER, 0xFF7A5236, 0.8f, 0.7f)), ReadyBack("cuaderno", "Cuaderno", 0xFFFCFCF8, back = m(DesignMotif.GRID, 0xFFBFD3E6, 0.2f)),
            ReadyBack("lunares", "Lunares rosas", 0xFFFDE8EE, back = m(DesignMotif.DOTS, 0xFFFFFFFF, 0.45f)), ReadyBack("mantel", "Mantel", 0xFFFFFFFF, back = m(DesignMotif.GINGHAM, 0xFFD8574F, 0.3f, 0.8f)),
            ReadyBack("toldo", "Toldo", 0xFFFFF8EC, back = m(DesignMotif.STRIPES, 0xFFF6CF7E, 0.6f)), ReadyBack("caramelo", "Caramelo", 0xFFFFF5F7, back = m(DesignMotif.DIAGONAL, 0xFFF9C6D3, 0.35f)),
            ReadyBack("mar", "Mar en calma", 0xFFE3F3F8, 0xFFA9D8E6, back = m(DesignMotif.WAVES, 0xFFFFFFFF, 0.4f, 0.8f)), ReadyBack("escamas", "Escamas", 0xFF14505C, back = m(DesignMotif.SCALES, 0xFF3F8E92, 0.45f)),
            ReadyBack("fiesta", "Fiesta", 0xFFFFF9EE, back = m(DesignMotif.CONFETTI, 0xFFEE6A5F, 0.4f)), ReadyBack("terrazo", "Terrazo", 0xFFF5F0E8, back = m(DesignMotif.TERRAZZO, 0xFFB5651D, 0.4f, 0.8f)),
            ReadyBack("noche", "Noche estrellada", 0xFF12122B, 0xFF2E2A5A, back = m(DesignMotif.STARS, 0xFFE6C86E, 0.2f)), ReadyBack("jardin", "Jardín", 0xFFEFF3E6, back = m(DesignMotif.LEAVES, 0xFFA9C09A, 0.5f)),
            ReadyBack("margaritas", "Margaritas", 0xFFFFF2C9, back = m(DesignMotif.FLOWERS, 0xFFFFFFFF, 0.5f)), ReadyBack("carino", "Cariño", 0xFFF9DDE3, back = m(DesignMotif.HEARTS, 0xFFEFA9B8, 0.4f)),
            ReadyBack("sol", "Rayos de sol", 0xFFFFD873, back = m(DesignMotif.RAYS, 0xFFFFE9AE, 0.5f)), ReadyBack("organico", "Orgánico", 0xFFF7EFE5, back = m(DesignMotif.BLOBS, 0xFFE3BFA0, 0.5f)),
            ReadyBack("colinas", "Colinas", 0xFFFFE8D6, 0xFFFFF7EF, back = m(DesignMotif.HILLS, 0xFF6B8F5E, 0.5f)), ReadyBack("pizarra", "Pizarra", 0xFF26433A, back = m(DesignMotif.GRAIN, 0xFFFFFFFF, 0.6f, 0.35f)),
            ReadyBack("ladrillo", "Pared de ladrillo", 0xFFE9DDD0, back = m(DesignMotif.BRICKS, 0xFFC9826B, 0.45f)), ReadyBack("pared", "Ladrillo blanco", 0xFFDCDAD5, back = m(DesignMotif.BRICKS, 0xFFFFFFFF, 0.45f, 0.9f)),
            ReadyBack("tarima", "Tarima clara", 0xFFEBD3AE, back = m(DesignMotif.WOOD, 0xFF9A6B3F, 0.5f, 0.6f)), ReadyBack("nogal", "Nogal", 0xFF4A2F20, back = m(DesignMotif.WOOD, 0xFF1F120B, 0.5f, 0.75f)),
            ReadyBack("parque", "Parqué", 0xFFF0DFC4, back = m(DesignMotif.HERRINGBONE, 0xFFD3AE7C, 0.45f, 0.7f)), ReadyBack("marmol", "Mármol blanco", 0xFFF7F6F3, back = m(DesignMotif.MARBLE, 0xFF7D838C, 0.5f, 0.75f)),
            ReadyBack("marmolnegro", "Mármol negro", 0xFF17181C, back = m(DesignMotif.MARBLE, 0xFFC9A96A, 0.5f, 0.8f)), ReadyBack("corcho", "Tablón de corcho", 0xFFD9AE7B, back = m(DesignMotif.CORK, 0xFF7C4F2A, 0.35f, 0.85f)),
            ReadyBack("vaquero", "Vaquero", 0xFF2F4A6D, back = m(DesignMotif.DENIM, 0xFF9DB6D3, 0.3f, 0.7f)), ReadyBack("manta", "Manta escocesa", 0xFFF4E9DA, back = m(DesignMotif.PLAID, 0xFFB4463E, 0.7f, 0.65f)),
            ReadyBack("libreta", "Libreta", 0xFFFFFDF4, back = m(DesignMotif.LINES, 0xFF9DBBD8, 0.3f)),
        )
    }
}
