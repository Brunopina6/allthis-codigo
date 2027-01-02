package com.allthis.ios.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Capas de una foto (AllEdit, 28-dic): los objetos del estudio de diseño sobre la foto ya recortada, en una página sin fondo. Sus medidas no
 * dependen de los megapíxeles, así que la vista previa y el archivo llevan lo mismo. Van con el encuadre final: no siguen a un punto de la
 * foto si después se recorta o se gira. Textos, dibujos, formas y fotos (copias en la carpeta del proyecto, [ZonePhoto.PREFIX]). Las letras propias también se copian allí ([DesignLetters.settle]).
 *
 * Se escribe solo lo que cambia: el historial lo repite en cada paso. Si no se entiende, falla la lectura del proyecto entero y no se toca.
 */
object PhotoLayers : KSerializer<DesignPage> {
    /** Lado mayor de la página. */
    const val SIDE = 2048
    const val LIMIT = 100
    internal const val NO_INK = "Esta foto lleva textos o dibujos y no se han podido preparar. El proyecto no ha cambiado; puedes reintentarlo."

    private val json = Json { ignoreUnknownKeys = true }
    override val descriptor = PrimitiveSerialDescriptor("PhotoLayers", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: DesignPage) = encoder.encodeString(json.encodeToString(DesignPage.serializer(), value))
    override fun deserialize(decoder: Decoder): DesignPage = json.decodeFromString(DesignPage.serializer(), decoder.decodeString())

    /** Una página vacía con la forma de un resultado de [w] × [h]. */
    fun page(w: Int, h: Int): DesignPage {
        val k = SIDE / maxOf(w, h, 1).toDouble()
        return DesignPage((w * k).roundToInt().coerceIn(Designs.MIN_SIDE, SIDE), (h * k).roundToInt().coerceIn(Designs.MIN_SIDE, SIDE), background = null)
    }

    /** Las capas de [e], o una página vacía, con la forma del resultado de una foto de [w] × [h]. */
    fun of(e: PhotoEdit, w: Int, h: Int): DesignPage { val s = PhotoGeometry.plan(w, h, e.onlyShape()); return e.layers?.let { recast(it, s.width, s.height) } ?: page(s.width, s.height) }

    private fun DesignItem.fits() = if (kind == DesignKind.IMAGE) file != null && ZonePhoto(file, fileW, fileH).safe && cut?.let(PhotoCuts::safe) != false && mend?.safe != false else file == null

    /** Sin objetos no hay capas; con ellos, cada uno dentro de sus límites, sin nada que esté fuera del proyecto (no se abriría: [safe]) y la página siempre transparente. */
    fun clean(p: DesignPage?): DesignPage? = p?.items.orEmpty().map { if (it.kind == DesignKind.IMAGE) it else it.copy(file = null) }.filter { it.fits() }.take(LIMIT).map { Designs.sane(it).let { i -> if (i.own?.safe == false) i.copy(own = null) else i } }.takeIf { it.isNotEmpty() }?.let { p!!.copy(background = null, background2 = null, back = null, items = it) }

    /** Se puede dibujar tal cual: medidas posibles, cada objeto con su número y nada que esté fuera del proyecto. */
    fun safe(p: DesignPage): Boolean = Designs.sizeProblem(p.width, p.height) == null && p.items.size <= LIMIT && p.items.map { it.id }.let { it.toSet().size == it.size } &&
        p.items.all { it.fits() && it.own?.safe != false }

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

/** Trozo de [w] × [h] desde ([x], [y]) de un resultado de [fullW] × [fullH]. */
data class InkArea(val fullW: Int, val fullH: Int, val x: Int = 0, val y: Int = 0, val w: Int = fullW, val h: Int = fullH)

/**
 * Quien dibuja las capas: la pantalla, con el mismo código con el que se ven. [ready] se llama en el hilo de la interfaz, donde se miden las
 * letras; lo que devuelve da, ya en el turno de los dibujos, las filas (0xAARRGGBB, sin multiplicar por la opacidad), o null si no se puede leer una
 * de las fotos puestas en el proyecto [id]. Si no puede, dice por qué.
 */
interface PhotoInk { suspend fun ready(id: String, p: DesignPage): Pair<((InkArea) -> Inked?)?, String?> }
/** Unas capas ya dibujadas y cómo se juntan con lo de debajo. */
class InkPart(val rows: PixelRows, val mix: TopMix = TopMix.NORMAL)
/** [parts], de atrás hacia delante. [note]: lo que haya que saber del resultado. */
class Inked(val parts: List<InkPart>, val note: String? = null)

/** Cómo queda un color [s] sobre otro [b], los dos de 0 a 1: las fórmulas de siempre, que son también las de la pantalla. */
fun TopMix.of(s: Float, b: Float): Float = when (this) {
    TopMix.NORMAL -> s; TopMix.MULTIPLY -> s * b; TopMix.SCREEN -> s + b - s * b; TopMix.DARKEN -> minOf(s, b); TopMix.LIGHTEN -> maxOf(s, b); TopMix.DIFFERENCE -> abs(s - b)
    TopMix.OVERLAY -> if (b <= 0.5f) 2 * s * b else 1 - 2 * (1 - s) * (1 - b)
    TopMix.SOFT -> if (s <= 0.5f) b - (1 - 2 * s) * b * (1 - b) else b + (2 * s - 1) * ((if (b <= 0.25f) ((16 * b - 12) * b + 4) * b else sqrt(b)) - b)
}

/** Las capas encima de lo ya dibujado, lo último de todo. Donde la foto es transparente siguen viéndose. [multiplied]: lo que se lee y se escribe lleva el color multiplicado por la opacidad. */
class InkPass(private val parts: List<InkPart>, private val multiplied: Boolean) : PixelPass {
    constructor(ink: PixelRows, multiplied: Boolean) : this(listOf(InkPart(ink)), multiplied)
    override fun run(w: Int, h: Int, read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit) = parts.forEach { run(it.rows, it.mix, w, h, read, write) }
    private fun run(ink: PixelRows, mix: TopMix, w: Int, h: Int, read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit) {
        val row = IntArray(w); val top = IntArray(w)
        for (y in 0 until h) {
            ink.row(y, top); if (top.all { it ushr 24 == 0 }) continue
            read(y, row)
            for (x in 0 until w) { val t = top[x]; val a = t ushr 24; if (a != 0) row[x] = if (mix != TopMix.NORMAL) mixed(mix, t, a, row[x]) else if (a == 255) t else over(t, a, row[x]) }
            write(y, row)
        }
    }

    /** Donde no hay nada debajo, la capa se ve tal cual. */
    private fun mixed(m: TopMix, t: Int, a: Int, b: Int): Int {
        val ba = b ushr 24; if (ba == 0) return over(t, a, b); val sa = a / 255f; val da = ba / 255f; val all = sa + da - sa * da
        fun one(s: Int): Int { val c = ((t shr s) and 255) / 255f; val d = minOf(1f, ((b shr s) and 255) / 255f / (if (multiplied) da else 1f))
            val v = sa * (1 - da) * c + sa * da * m.of(c, d) + (1 - sa) * da * d; return ((if (multiplied) v else v / all) * 255).roundToInt().coerceIn(0, 255) shl s }
        return ((all * 255).roundToInt().coerceIn(0, 255) shl 24) or one(16) or one(8) or one(0)
    }

    private fun over(t: Int, a: Int, b: Int): Int {
        val ba = b ushr 24; val rest = (ba * (255 - a) + 127) / 255; val all = a + rest
        fun mix(s: Int): Int {
            val tc = (t shr s) and 255; val bc = (b shr s) and 255
            val v = if (multiplied) (tc * a + bc * (255 - a) + 127) / 255 else (tc * a + bc * rest + all / 2) / all
            return minOf(v, 255) shl s
        }
        return (all shl 24) or mix(16) or mix(8) or mix(0)
    }
}
