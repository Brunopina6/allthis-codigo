package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// Bloque 4h: cómo se pasa de un trozo al siguiente. Aquí está cada transición descrita con números; el iPhone la pinta con Core Image (VideoPaintIos.kt) y [PassPaint] la calcula
// punto a punto, para los dibujos del menú y para comprobar lo que sale del iPhone. Todas son propias.

/** Hacia dónde se mueve. */
@Serializable enum class PassWay(val label: String, internal val x: Int, internal val y: Int) { LEFT("A la izquierda", -1, 0), RIGHT("A la derecha", 1, 0), UP("Hacia arriba", 0, -1), DOWN("Hacia abajo", 0, 1) }

/** Las transiciones. [ways]: hacia dónde pueden ir; vacío si da igual. No se cambia el nombre de ninguna: va escrito en los proyectos. */
@Serializable
enum class PassKind(val label: String, val ways: List<PassWay> = emptyList()) {
    DISSOLVE("Disolver"), BLACK("Por negro"), WHITE("Destello"), BLUR("Desenfoque"),
    COVER("Cubrir", PassWay.entries), PUSH("Empujar", PassWay.entries), WHIP("Barrido", PassWay.entries), WIPE("Cortina", PassWay.entries),
    DOORS("Puertas", listOf(PassWay.LEFT, PassWay.UP)), BLINDS("Persianas", PassWay.entries), CIRCLE("Círculo"), ZOOM("Acercar"), SPIN("Girar"), PIXELS("Píxeles"), GLITCH("Interferencia"),
}

/** La transición con la que entra un trozo: los dos se ven a la vez durante [length], así que el vídeo dura ese tiempo menos. */
@Serializable
data class VideoPass(val kind: PassKind, val length: Long = FIRST, val way: PassWay = PassWay.LEFT) {
    fun clamped() = copy(length = length.coerceIn(SHORTEST, LONGEST), way = if (kind.ways.isEmpty() || way in kind.ways) way else kind.ways[0])
    /** Cómo está cuando ha pasado la parte [p], de 0 a 1. [aspect]: ancho entre alto. */
    fun step(p: Float, aspect: Float): PassStep = steps(kind, way, p.coerceIn(0f, 1f), aspect)

    companion object {
        const val FIRST = VideoTime.SECOND * 3 / 5
        const val SHORTEST = VideoTime.SECOND / 5; const val LONGEST = 3 * VideoTime.SECOND
        /** Con menos no se vería: el corte queda seco. */
        internal const val LEAST = VideoTime.SECOND / 15
    }
}

/** Un rectángulo de la imagen, en partes de ella, que se ve corrido ([dx], [dy]); [slip]: lo que corre la imagen por dentro sin mover el rectángulo. */
class PassBox(val l: Float, val t: Float, val r: Float, val b: Float, val dx: Float = 0f, val dy: Float = 0f, val slip: Float = 0f)
/** Cómo se ve uno de los dos trozos: corrido, ampliado y girado ([angle], en grados a la derecha) sobre el centro. [boxes]: solo esas partes. [ring]: solo un círculo; 1 llega a las esquinas. */
class PassSide(val dx: Float = 0f, val dy: Float = 0f, val scale: Float = 1f, val angle: Float = 0f, val alpha: Float = 1f, val boxes: List<PassBox>? = null, val ring: Float? = null)
/** Un momento de una transición. [under] y [over]: el de debajo y el de encima; [fresh], si el de encima es el trozo que entra. A todo junto, en este orden y en partes del ancho: [dots], cuadros; [blur], desenfoque; [smear], estela en la dirección de [way]; y [veil], de 0 a 1, un velo negro o, con [white], blanco. */
class PassStep(val under: PassSide?, val over: PassSide?, val fresh: Boolean = true, val dots: Float = 0f, val blur: Float = 0f, val smear: Float = 0f, val way: PassWay = PassWay.LEFT, val veil: Float = 0f, val white: Boolean = false)

private val WHOLE = PassSide()
private const val SLATS = 8; private const val SHREDS = 14
/** Arranca y frena suave. */
private fun soft(p: Float) = p * p * (3 - 2 * p)
private fun soft(p: Float, a: Float, b: Float) = soft(((p - a) / (b - a)).coerceIn(0f, 1f))
private fun hill(p: Float) = sin(p * PI).toFloat().coerceAtLeast(0f)
/** Siempre igual para los mismos números: la vista y el archivo tienen que coincidir. De 0 a 1. */
private fun chance(a: Int, b: Int): Float { var h = a * 374_761_393 + b * 668_265_263; h = (h xor (h ushr 13)) * 1_274_126_177; return ((h xor (h ushr 16)) and 0xFFFF) / 65_535f }

private fun steps(kind: PassKind, way: PassWay, p: Float, aspect: Float): PassStep { val e = soft(p); val x = way.x; val y = way.y
    /** La parte [q] de [a]..[b] que ya se ha descubierto yendo hacia [way]. */
    fun slat(a: Float, b: Float, q: Float): PassBox { val w = (b - a) * q; val (s, t) = if (x + y < 0) b - w to b else a to a + w; return if (x != 0) PassBox(s, 0f, t, 1f) else PassBox(0f, s, 1f, t) }
    return when (kind) {
        PassKind.DISSOLVE -> PassStep(WHOLE, PassSide(alpha = p))
        PassKind.BLACK, PassKind.WHITE -> PassStep(if (p < 0.5f) WHOLE else null, if (p < 0.5f) null else WHOLE, veil = 1 - abs(2 * p - 1), white = kind == PassKind.WHITE)
        PassKind.BLUR -> PassStep(WHOLE, PassSide(alpha = soft(p, 0.3f, 0.7f)), blur = 0.035f * hill(p))
        PassKind.COVER -> PassStep(WHOLE, PassSide(-x * (1 - e), -y * (1 - e)))
        PassKind.PUSH -> PassStep(PassSide(x * e, y * e), PassSide(-x * (1 - e), -y * (1 - e)))
        PassKind.WHIP -> { val f = if (p < 0.5f) 8 * p * p * p * p else (1 - p).let { 1 - 8 * it * it * it * it }; PassStep(PassSide(x * f, y * f), PassSide(-x * (1 - f), -y * (1 - f)), smear = 0.08f * hill(p), way = way) }
        PassKind.WIPE -> PassStep(WHOLE, PassSide(boxes = listOf(slat(0f, 1f, e))))
        PassKind.DOORS -> PassStep(WHOLE, PassSide(boxes = if (x != 0) listOf(PassBox(0f, 0f, 0.5f, 1f, dx = -e / 2), PassBox(0.5f, 0f, 1f, 1f, dx = e / 2)) else listOf(PassBox(0f, 0f, 1f, 0.5f, dy = -e / 2), PassBox(0f, 0.5f, 1f, 1f, dy = e / 2))), fresh = false)
        PassKind.BLINDS -> PassStep(WHOLE, PassSide(boxes = List(SLATS) { slat(it / SLATS.toFloat(), (it + 1) / SLATS.toFloat(), e) }))
        PassKind.CIRCLE -> PassStep(WHOLE, PassSide(ring = e))
        PassKind.ZOOM -> PassStep(PassSide(scale = 1 + 1.6f * p * p), PassSide(alpha = soft(p, 0.35f, 0.85f)))
        PassKind.SPIN -> { val g = if (p < 0.5f) 2 * p * p * 90 else -2 * (1 - p) * (1 - p) * 90; val a = abs(g) * PI / 180
            // Ampliado lo justo para que girando no asomen las esquinas.
            val s = PassSide(angle = g, scale = (cos(a) + max(aspect, 1 / aspect) * sin(a)).toFloat()); PassStep(if (p < 0.5f) s else null, if (p < 0.5f) null else s, blur = 0.012f * hill(p)) }
        PassKind.PIXELS -> PassStep(WHOLE, PassSide(alpha = soft(p, 0.35f, 0.65f)), dots = 0.07f * hill(p))
        PassKind.GLITCH -> { val beat = floor(p * 9).toInt(); val far = 0.22f * hill(p)
            fun shred(n: Int) = PassBox(0f, n / SHREDS.toFloat(), 1f, (n + 1) / SHREDS.toFloat(), slip = (chance(n, beat) - 0.5f) * 2 * far)
            val (new, old) = (0 until SHREDS).partition { chance(it + 100, beat) < soft(p, 0.15f, 0.85f) }; PassStep(PassSide(boxes = old.map(::shred)), PassSide(boxes = new.map(::shred))) }
    }
}

/**
 * [step] punto a punto. [old] y [new] dan el color (0xRRGGBB) de cada trozo en un punto, en partes del ancho y del alto; [aspect], ancho entre alto. Lo que nadie tapa es negro.
 * El desenfoque es una media de unos cuantos puntos: se parece al de Core Image, no es idéntico.
 */
class PassPaint(private val step: PassStep, private val aspect: Float, private val old: (Float, Float) -> Int, private val new: (Float, Float) -> Int) {
    fun at(u: Float, v: Float): Int { val s = step
        val spots = if (s.blur > 0.001f) (-2..2).flatMap { a -> (-2..2).map { b -> a * s.blur * 0.8f to b * s.blur * 0.8f * aspect } } else if (s.smear > 0.001f) (-5..5).map { it / 5f * s.smear }.map { if (s.way.x != 0) it to 0f else 0f to it * aspect } else listOf(0f to 0f)
        var r = 0f; var g = 0f; var b = 0f
        for ((a, c) in spots) { val x = dot((u + a).coerceIn(0f, 1f), (v + c).coerceIn(0f, 1f)); r += x[0]; g += x[1]; b += x[2] }
        fun end(c: Float) = (c / spots.size).let { it + ((if (s.white) 255f else 0f) - it) * s.veil }.roundToInt().coerceIn(0, 255)
        return (end(r) shl 16) or (end(g) shl 8) or end(b) }
    private fun dot(u: Float, v: Float): FloatArray { val d = step.dots; if (d < 0.002f) return two(u, v)
        val h = d * aspect; return two((0.5f + floor((u - 0.5f) / d + 0.5f) * d).coerceIn(0f, 1f), (0.5f + floor((v - 0.5f) / h + 0.5f) * h).coerceIn(0f, 1f)) }
    private fun two(u: Float, v: Float): FloatArray { val out = FloatArray(3)
        for ((q, img) in listOf(step.under to (if (step.fresh) old else new), step.over to (if (step.fresh) new else old))) { if (q == null) continue; val c = side(q, img, u, v) ?: continue; for (i in 0..2) out[i] += (((c shr (16 - 8 * i)) and 255) - out[i]) * q.alpha }
        return out }
    private fun side(q: PassSide, img: (Float, Float) -> Int, u: Float, v: Float): Int? {
        q.ring?.let { val x = (u - 0.5f) * aspect; val y = v - 0.5f; if (x * x + y * y > it * it * (aspect * aspect + 1) / 4) return null }
        q.boxes?.let { l -> val b = l.lastOrNull { u - it.dx >= it.l && u - it.dx < it.r && v - it.dy >= it.t && v - it.dy < it.b } ?: return null; return img((u - b.dx - b.slip).coerceIn(0f, 1f), v - b.dy) }
        val x = (u - 0.5f - q.dx) * aspect; val y = v - 0.5f - q.dy; val a = -q.angle * PI / 180; val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val su = (x * c - y * s) / q.scale / aspect + 0.5f; val sv = (x * s + y * c) / q.scale + 0.5f; return if (su < 0 || su > 1 || sv < 0 || sv > 1) null else img(su, sv) }
}

/** Lo que se ven a la vez cada trozo y el de antes, con las transiciones que piden; el primero, 0. Un trozo nunca está en dos a la vez, y siempre se ve un rato solo: si no caben, se acortan. */
internal fun lapsOf(clips: List<VideoClip>): List<Long> = lapsOf(clips.map { it.length }, clips.map { it.pass })
/** Lo mismo con lo que dura cada uno ([long]) y cómo entra. */
internal fun lapsOf(long: List<Long>, passes: List<VideoPass?>): List<Long> {
    fun want(i: Int) = if (i in 1..long.lastIndex) passes[i]?.length ?: 0L else 0L
    if (long.indices.all { want(it) == 0L }) return List(long.size) { 0L }
    fun part(i: Int): Double { val sum = want(i) + want(i + 1); return if (sum == 0L) 1.0 else min(1.0, max(0L, long[i] - VideoClip.LEAST) / sum.toDouble()) }
    return long.indices.map { i -> if (want(i) == 0L) 0L else (want(i) * min(part(i - 1), part(i))).toLong().let { if (it < VideoPass.LEAST) 0L else it } }
}

/** La transición con la que entra el trozo [i]; null, un corte seco. */
fun VideoEdit.passed(i: Int, p: VideoPass?): VideoEdit = if (i !in 1..clips.lastIndex) this else copy(clips = clips.mapIndexed { n, c -> if (n == i) c.copy(pass = p?.clamped()) else c })
/** La misma en todos los cortes. */
fun VideoEdit.passedAll(p: VideoPass?): VideoEdit = copy(clips = clips.mapIndexed { n, c -> if (n > 0 || c.pass != null) c.copy(pass = p?.clamped()) else c })
/** El corte más cercano a [t]: el número del trozo que entra. Null si solo hay un trozo. */
fun VideoEdit.nearCut(t: Long): Int? = (1..clips.lastIndex).minByOrNull { abs(start(it) + laps[it] / 2 - t) }
