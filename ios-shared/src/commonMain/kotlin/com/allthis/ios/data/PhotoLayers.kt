package com.allthis.ios.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Capas de una foto (AllEdit, 28-dic): los objetos del estudio de diseño sobre la foto ya recortada, en una página sin fondo. Sus medidas no
 * dependen de los megapíxeles, así que la vista previa y el archivo llevan lo mismo. Van con el encuadre final: no siguen a un punto de la
 * foto si después se recorta o se gira. De momento, textos, dibujos y formas; con fotos o letras propias hará falta otra versión del proyecto.
 *
 * Se escribe solo lo que cambia: el historial lo repite en cada paso. Si no se entiende, falla la lectura del proyecto entero y no se toca.
 */
object PhotoLayers : KSerializer<DesignPage> {
    /** Lado mayor de la página. */
    const val SIDE = 2048
    const val LIMIT = 100
    internal const val NOT_YET = "Esta foto lleva textos o dibujos y esta versión todavía no los puede exportar. El proyecto no ha cambiado."

    private val json = Json { ignoreUnknownKeys = true }
    override val descriptor = PrimitiveSerialDescriptor("PhotoLayers", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: DesignPage) = encoder.encodeString(json.encodeToString(DesignPage.serializer(), value))
    override fun deserialize(decoder: Decoder): DesignPage = json.decodeFromString(DesignPage.serializer(), decoder.decodeString())

    /** Una página vacía con la forma de un resultado de [w] × [h]. */
    fun page(w: Int, h: Int): DesignPage {
        val k = SIDE / maxOf(w, h, 1).toDouble()
        return DesignPage((w * k).roundToInt().coerceIn(Designs.MIN_SIDE, SIDE), (h * k).roundToInt().coerceIn(Designs.MIN_SIDE, SIDE), background = null)
    }

    /** Sin objetos no hay capas; con ellos, cada uno dentro de sus límites y la página siempre transparente. */
    fun clean(p: DesignPage?): DesignPage? = p?.takeIf { it.items.isNotEmpty() }?.copy(background = null, background2 = null, back = null, items = p.items.take(LIMIT).map(Designs::sane))

    /** Se puede dibujar tal cual: medidas posibles, cada objeto con su número y nada que esté fuera del proyecto. */
    fun safe(p: DesignPage): Boolean = Designs.sizeProblem(p.width, p.height) == null && p.items.size <= LIMIT && p.items.map { it.id }.let { it.toSet().size == it.size } &&
        p.items.none { it.kind == DesignKind.IMAGE || it.file != null || it.own != null }

    /** Dónde cae la página en un resultado de [w] × [h]: entera, centrada y sin deformarse. */
    data class Fit(val k: Float, val left: Float, val top: Float)
    fun place(p: DesignPage, w: Int, h: Int): Fit { val k = minOf(w / p.width.toFloat(), h / p.height.toFloat()); return Fit(k, (w - p.width * k) / 2, (h - p.height * k) / 2) }

    /**
     * Las capas para seguir editándolas con la forma de un resultado de [w] × [h]: se ven donde estaban ([place]). Con la misma forma devuelve
     * [p] sin tocar. Solo se guarda al cambiar una capa: hasta entonces, volver al recorte de antes lo deja todo exacto.
     */
    fun recast(p: DesignPage, w: Int, h: Int): DesignPage {
        val n = page(w, h); if (abs(n.width - p.width) <= 1 && abs(n.height - p.height) <= 1) return p
        val at = place(p, n.width, n.height)
        return p.copy(width = n.width, height = n.height, items = p.items.map { i -> Designs.scaled(i, at.k).copy(x = at.left + i.x * at.k, y = at.top + i.y * at.k) })
    }
}
