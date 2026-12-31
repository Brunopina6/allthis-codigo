package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

// Bloque 5: cómo entran, se mueven y se van los textos y lo demás que va encima del vídeo. Las cuentas de aquí las usan la vista previa y el archivo.

/** De qué en qué se mueve un texto. Lo que no es un texto se mueve entero. */
enum class MovePart { LETTER, WORD, LINE }
/** Cómo entra una capa; [out], cómo se llama al irse. Con [part], solo para textos. */
enum class MotionKind(val label: String, val out: String = label, val part: MovePart? = null) {
    FADE("Aparecer", "Desvanecer"), RISE("Subir"), DROP("Bajar"), LEFT("Desde la izquierda", "Hacia la izquierda"), RIGHT("Desde la derecha", "Hacia la derecha"),
    GROW("Crecer"), SHRINK("Encoger"), POP("Rebote"), SPIN("Giro"), FLIP("Voltear"), WIPE("Cortina"),
    TYPE("Máquina de escribir", "Borrar letras", MovePart.LETTER), WORDS("Palabra a palabra", part = MovePart.WORD), LETTERS("Letra a letra", part = MovePart.LETTER), TUMBLE("Letras que caen", part = MovePart.LETTER), LINES("Línea a línea", part = MovePart.LINE),
}
/** Lo que hace mientras se ve, sin parar. */
enum class LoopKind(val label: String, val part: MovePart? = null) { PULSE("Latido"), SWING("Balanceo"), FLOAT("Flotar"), SPIN("Girar"), SHAKE("Temblor"), BLINK("Parpadeo"), WAVE("Ola", MovePart.LETTER) }

/** La animación de una capa: cómo entra, qué hace y cómo se va. [pace]: el ritmo de lo que hace; 1, el normal. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoMotion(val enter: MotionKind? = null, val enterLong: Long = SHORT, val leave: MotionKind? = null, val leaveLong: Long = SHORT, val loop: LoopKind? = null, val pace: Float = 1f, /** Por dónde pasa ([VideoKey]), en orden. */ @EncodeDefault(EncodeDefault.Mode.NEVER) val keys: List<VideoKey> = emptyList()) {
    /** Lo que no se usa no cuenta. Null si no hace nada. */
    fun clamped(): VideoMotion? = if (enter == null && leave == null && loop == null && keys.isEmpty()) null else VideoMotion(enter, if (enter == null) SHORT else enterLong.coerceIn(LEAST, MOST), leave, if (leave == null) SHORT else leaveLong.coerceIn(LEAST, MOST), loop, if (loop == null || pace.isNaN()) 1f else pace.coerceIn(SLOW, FAST), keys.tidyKeys())
    fun entering(k: MotionKind?) = if (k == enter) this else copy(enter = k, enterLong = usual(k))
    fun leaving(k: MotionKind?) = if (k == leave) this else copy(leave = k, leaveLong = usual(k))

    /** Lo que duran de verdad la entrada y la salida en una capa que se ve durante [length]: si no caben, se reparten el sitio. */
    fun times(length: Long): Pair<Long, Long> { val a = if (enter == null) 0 else enterLong; val b = if (leave == null) 0 else leaveLong; if (a + b <= length) return a to b
        val x = (length * (a / (a + b).toDouble())).roundToLong(); return x to length - x }
    /** Dónde deja de entrar y dónde empieza a irse, contando desde que aparece: entre medias, si no hace nada, está quieta. */
    fun edges(length: Long, frame: Long): List<Long> { val (a, b) = times(length); return listOfNotNull((a - frame / 2).takeIf { enter != null }, (length - b - frame / 2 + 1).takeIf { leave != null }) + if (keys.isEmpty()) emptyList() else listOf(keys.first().at + 1, keys.last().at) }
    /** En el fotograma [t] está moviéndose. */
    fun moves(t: Long, length: Long, frame: Long): Boolean { val (a, b) = times(length); return loop != null || keys.moves(t) || enter != null && t + frame / 2 < a || leave != null && t + frame / 2 > length - b }

    /** Cómo está en el fotograma [t], contando desde que aparece. [box]: lo que ocupa ella, o el conjunto que va con ella, en una página de [w] × [h]; [seen], con lo que dejan en el suelo. */
    fun step(t: Long, length: Long, frame: Long, box: DesignBox, w: Int, h: Int, seen: DesignBox = box): LayerStep { val (a, b) = times(length); val at = t + frame / 2
        // De 0, sin entrar, a 1, en su sitio; al irse, al revés.
        val inside = if (enter != null && at < a) (at / a.toFloat()).coerceIn(0f, 1f) else null; val away = if (leave != null && at > length - b) ((length - at) / b.toFloat()).coerceIn(0f, 1f) else null
        val k = if (away != null) leave!! else if (inside != null) enter!! else null; val p = away ?: inside ?: 1f; val out = away != null; val real = t / VideoTime.SECOND.toDouble() * pace
        // Lo que entra desde fuera cuenta con dónde lo dejan sus puntos y lo grande que es ahí.
        val key = keys.keyAt(t)?.takeIf { !it.rests }?.pose(w, h); val where = if (key == null) box else { val r = key.angle * PI / 180; val c = abs(cos(r)).toFloat(); val s = abs(sin(r)).toFloat(); val hw = (box.w * c + box.h * s) / 2 * key.sx; val hh = (box.w * s + box.h * c) / 2 * key.sy; DesignBox(box.x + key.dx - hw, box.y + key.dy - hh, box.x + key.dx + hw, box.y + key.dy + hh) }
        // Girada por sus puntos, la sombra puede asomar por cualquier lado.
        val before = box.left - seen.left; val after = seen.right - box.right; val most = maxOf(before, after, box.top - seen.top, seen.bottom - box.bottom); val turned = key != null && key.angle != 0f; val grown = if (key == null) 1f else max(key.sx, key.sy)
        val from = DesignBox(where.left - (if (turned) most else before) * grown, where.top, where.right + (if (turned) most else after) * grown, where.bottom)
        val whole = (k?.let { whole(it, p, out, from, w, h) } ?: LayerPose.REST).with(loop?.let { going(it, real, min(w, h).toFloat()) } ?: LayerPose.REST).with(key ?: LayerPose.REST)
        if (k?.part != null) return LayerStep(whole, k.part) { n, m, high, wide -> part(k, p, out, n, m, high, wide) }
        // Con la cortina a medias se corta el conjunto entero, no sus letras; la ola aún no ha empezado.
        if (loop?.part == null || k == MotionKind.WIPE) return LayerStep(whole)
        // La ola crece poco a poco: si no, al acabar de entrar letra a letra daría un salto.
        val since = if (enter != null) (at - a).toFloat() / EASE else 1f; val left = if (leave != null) (length - b - at).toFloat() / EASE else 1f; val much = min(since, left).coerceIn(0f, 1f)
        return LayerStep(whole, loop.part) { n, _, high, _ -> LayerPose(dy = high * 0.16f * much * sin(2 * PI * (real / 1.4 - n * 0.11)).toFloat()) }
    }

    companion object {
        const val SHORT = VideoTime.SECOND / 2; const val LONG = VideoTime.SECOND * 6 / 5
        const val LEAST = VideoTime.SECOND / 10; const val MOST = 3 * VideoTime.SECOND
        const val SLOW = 0.5f; const val FAST = 2f
        private const val EASE = VideoTime.SECOND * 3 / 10
        fun usual(k: MotionKind?) = if (k?.part == null) SHORT else LONG
        /** Frena al llegar; al irse, visto al revés, arranca suave. */
        private fun soft(p: Float) = 1 - (1 - p) * (1 - p) * (1 - p)
        /** Se pasa un poco y vuelve. */
        private fun back(p: Float): Float { val q = p - 1; return 1 + 2.7f * q * q * q + 1.7f * q * q }

        private fun whole(k: MotionKind, p: Float, out: Boolean, box: DesignBox, w: Int, h: Int): LayerPose { val e = soft(p); val far = 1 - e; val see = min(1f, p * 2); val short = min(w, h); val way = if (out) -1 else 1
            return when (k) {
                MotionKind.FADE -> LayerPose(alpha = p)
                MotionKind.RISE -> LayerPose(dy = far * short * 0.18f * way, alpha = see); MotionKind.DROP -> LayerPose(dy = -far * short * 0.18f * way, alpha = see)
                // Desde fuera de la imagen.
                MotionKind.LEFT -> LayerPose(dx = -far * max(0f, box.right)); MotionKind.RIGHT -> LayerPose(dx = far * max(0f, w - box.left))
                MotionKind.GROW -> if (out) LayerPose(sx = 1 + 0.6f * far, sy = 1 + 0.6f * far, alpha = p) else LayerPose(sx = e, sy = e, alpha = see)
                MotionKind.SHRINK -> if (out) LayerPose(sx = e, sy = e, alpha = see) else LayerPose(sx = 1 + 0.6f * far, sy = 1 + 0.6f * far, alpha = p)
                MotionKind.POP -> back(p).coerceAtLeast(0f).let { LayerPose(sx = it, sy = it, alpha = see) }
                MotionKind.SPIN -> (0.3f + 0.7f * e).let { LayerPose(sx = it, sy = it, angle = -180 * far * way, alpha = see) }
                MotionKind.FLIP -> LayerPose(sx = sin(e * PI / 2).toFloat())
                MotionKind.WIPE -> if (out) LayerPose(from = far) else LayerPose(to = e)
                else -> LayerPose.REST
            } }
        /** El trozo [n] de [m]; mide [high] de alto y el texto, [wide] de ancho. Las letras de [MotionKind.TYPE] no se mueven: están o no están. */
        private fun part(k: MotionKind, p: Float, out: Boolean, n: Int, m: Int, high: Float, wide: Float): LayerPose {
            if (k == MotionKind.TYPE) return if (n < ceil(p * m - 0.001f)) LayerPose.REST else LayerPose.GONE
            // Se van en el mismo orden en que se leen.
            val each = max(0.4f, 1f / m); val turn = if (out) m - 1 - n else n; val q = ((p - (if (m < 2) 0f else turn * (1 - each) / (m - 1))) / each).coerceIn(0f, 1f); if (q >= 1f) return LayerPose.REST; if (q <= 0f) return LayerPose.GONE
            val far = 1 - soft(q); val see = min(1f, q * 2); val way = if (out) -1 else 1
            return when (k) {
                MotionKind.WORDS -> LayerPose(dy = far * high * 0.6f * way, alpha = see)
                MotionKind.LETTERS -> back(q).coerceAtLeast(0f).let { LayerPose(sx = it, sy = it, alpha = see) }
                MotionKind.TUMBLE -> LayerPose(dy = -far * high * 1.3f * way, angle = -25 * far * way, alpha = see)
                else -> LayerPose(dx = -far * wide * 0.25f * way, alpha = see)
            }
        }
        /** Empieza y pasa siempre por su sitio. El parpadeo, a lo más rápido, no llega a tres veces por segundo. */
        private fun going(k: LoopKind, t: Double, short: Float): LayerPose { fun wave(every: Double) = sin(2 * PI * t / every).toFloat()
            return when (k) {
                LoopKind.PULSE -> (1 + 0.07f * wave(1.0)).let { LayerPose(sx = it, sy = it) }
                LoopKind.SWING -> LayerPose(angle = 7 * wave(1.6)); LoopKind.FLOAT -> LayerPose(dy = -0.02f * short * wave(2.4))
                LoopKind.SPIN -> LayerPose(angle = (t / 4 * 360 % 360).toFloat()); LoopKind.SHAKE -> LayerPose(dx = 0.007f * short * wave(0.27), dy = 0.005f * short * wave(0.19), angle = 1.5f * wave(0.23))
                LoopKind.BLINK -> LayerPose(alpha = 0.5f + 0.5f * kotlin.math.cos(2 * PI * t * 1.2).toFloat())
                LoopKind.WAVE -> LayerPose.REST
            } }
    }
}

/** Dónde está algo respecto a su sitio: corrido, ampliado y girado ([angle], en grados a la derecha) sobre su centro. [from] y [to]: qué parte de su ancho se ve. */
data class LayerPose(val dx: Float = 0f, val dy: Float = 0f, val sx: Float = 1f, val sy: Float = 1f, val angle: Float = 0f, val alpha: Float = 1f, val from: Float = 0f, val to: Float = 1f) {
    /** No se ve nada. */
    val gone get() = alpha <= 0.002f || sx < 0.002f || sy < 0.002f || to <= from
    /** Las dos a la vez, las dos sobre el mismo centro. */
    fun with(o: LayerPose) = if (o == REST) this else if (this == REST) o else LayerPose(dx + o.dx, dy + o.dy, sx * o.sx, sy * o.sy, angle + o.angle, alpha * o.alpha, max(from, o.from), min(to, o.to))
    companion object { val REST = LayerPose(); val GONE = LayerPose(alpha = 0f) }
}

/** Un trozo de una capa, contado desde su centro y sin su giro. [row]: su línea. [x], [y]: sobre dónde gira y se amplía; [high], lo que mide de alto: el recorte puede ser mayor. [half]: 0, se corta del dibujo entero; 1 o 2, de la hoja que solo lleva las letras alternas, y así no arrastra un pedazo de la de al lado. */
class LayerCut(val left: Float, val top: Float, val right: Float, val bottom: Float, val row: Int = 0, val half: Int = 0, val x: Float = (left + right) / 2, val y: Float = (top + bottom) / 2, val high: Float = bottom - top) {
    fun times(k: Float) = LayerCut(left * k, top * k, right * k, bottom * k, row, half, x * k, y * k, high * k)
}
/** Un trozo ([cut]; null, entera) y cómo está, sobre el centro de ese trozo y en los ejes de la capa. */
class LayerBit(val cut: LayerCut?, val pose: LayerPose)

/** Qué se está eligiendo de una animación. */
enum class MotionPart(val label: String) { ENTER("Entrada"), LOOP("Continua"), LEAVE("Salida"), KEYS("Puntos") }

/** Un momento de una animación: [whole], toda la capa, sobre el centro del conjunto; con [by], además cada trozo por su cuenta. */
class LayerStep(val whole: LayerPose, val by: MovePart? = null, private val part: (n: Int, of: Int, high: Float, wide: Float) -> LayerPose = { _, _, _, _ -> LayerPose.REST }) {
    fun bits(cuts: List<LayerCut>, halfW: Float, halfH: Float) = bits(cuts, LayerCut(-halfW, -halfH, halfW, halfH))
    /** Lo que hay que dibujar, sin lo que no se ve. [cuts]: los trozos del texto, en el orden en que se leen; vacío si no se puede partir. [area]: hasta dónde llega el dibujo desde su centro. Los que están quietos y seguidos van juntos: cuesta menos y no hay juntas. Los de media hoja, no: cada uno sale de la suya. */
    fun bits(cuts: List<LayerCut>, area: LayerCut): List<LayerBit> { val high = area.bottom - area.top; val wide = area.right - area.left
        if (whole.gone) return emptyList()
        if (whole.from > 0f || whole.to < 1f) return listOf(LayerBit(LayerCut(area.left + wide * whole.from, area.top, area.left + wide * whole.to, area.bottom), LayerPose.REST))
        if (by == null) return listOf(LayerBit(null, LayerPose.REST))
        if (cuts.size < 2) return part(0, 1, high, wide).let { if (it.gone) emptyList() else listOf(LayerBit(null, it)) }
        val out = mutableListOf<LayerBit>(); var still = 0
        cuts.forEachIndexed { n, c -> val p = part(n, cuts.size, c.high, wide); if (p.gone) return@forEachIndexed; val was = out.lastOrNull(); val o = was?.cut
            if (p == LayerPose.REST && c.half == 0) still++
            out += if (p == LayerPose.REST && was?.pose == LayerPose.REST && o != null && c.half == 0 && o.row == c.row && (abs(o.right - c.left) < 0.01f || abs(o.left - c.right) < 0.01f)) { out.removeAt(out.lastIndex); LayerBit(LayerCut(min(o.left, c.left), c.top, max(o.right, c.right), c.bottom, c.row), p) } else LayerBit(c, p) }
        return if (still == cuts.size) listOf(LayerBit(null, LayerPose.REST)) else out
    }
}

/** Hay alguna moviéndose en ese tramo. */
val VideoShot.lively get() = moving.isNotEmpty()
/** La animación de una capa del montaje: [box], lo que ocupa ella o su conjunto en una página de [w] × [h]; [seen], con lo que dejan en el suelo. */
data class LayerMove(val motion: VideoMotion, val box: DesignBox, val w: Int, val h: Int, val seen: DesignBox = box) {
    fun step(t: Long, length: Long, frame: Long) = motion.step(t, length, frame, box, w, h, seen)
}
/** Cómo está en el momento [t] del resultado; null si no lleva animación. */
fun VideoPlan.Over.step(t: Long, frame: Long): LayerStep? = move?.step(t - start, length, frame)
internal fun VideoPlan.Over.moves(t: Long, frame: Long) = move?.motion?.moves(t - start, length, frame) == true

/** Lo que ocupa la capa [id], con las de su conjunto. */
internal fun DesignPage.boxOf(id: Int): DesignBox { val i = item(id)!!; return framesOf(if (i.group == 0) listOf(i) else items.filter { it.group == i.group }) }
/** Lo que ocupan los marcos de [l], sin contar la perspectiva: su centro es el eje de los puntos clave, al editar y en el archivo. */
internal fun framesOf(l: List<DesignItem>): DesignBox {
    val h = l.map { it to it.halfBounds() }; return DesignBox(h.minOf { (x, b) -> x.x - b.first }, h.minOf { (x, b) -> x.y - b.second }, h.maxOf { (x, b) -> x.x + b.first }, h.maxOf { (x, b) -> x.y + b.second }) }

/** La animación de la capa [id], que es la de todo su conjunto. */
fun VideoEdit.motionOf(id: Int?): VideoMotion? = unitOf(id)?.span?.motion
/** Las demás capas llevan la misma animación que [id]. Los puntos no: cada una sigue por su camino. */
fun VideoEdit.motionAll(id: Int): VideoEdit { val l = layers ?: return this; val m = motionOf(id); return copy(layers = l.copy(spans = l.spans.map { it.copy(motion = (m ?: VideoMotion()).copy(keys = it.motion?.keys.orEmpty()).clamped()) })) }

/** Hasta dónde se sale el dibujo de su caja, por el contorno, el desenfoque, la sombra y las letras, que se salen un poco. Lo que deja en el suelo va aparte ([spread]). */
internal val DesignItem.reach: Float get() {
    fun haze(v: Float) = 3 * v.coerceIn(0f, 250f)
    val u = unit
    return edge * u + bulge + (if (kind == DesignKind.TEXT) fontSize else 2f + spill) + haze(soft * u) + (shadow?.takeIf { it.alpha > 0 }?.let { haze(it.blur * u) + it.distance * u } ?: 0f) }

/** Una capa dibujada sola, para moverla: [stamps], su dibujo entero, que puede salirse de la imagen, o las dos medias hojas de [LayerCut.half]; [scale], lo que hay que agrandarla para que mida lo suyo. [x], [y]: su centro, y [angle], su giro. [cuts], sus trozos, y [area], hasta dónde llega desde su centro y sin su giro; todo en píxeles del vídeo. */
class VideoPiece(val stamps: List<VideoStamp>, val scale: Float, val x: Float, val y: Float, val angle: Float, val cuts: List<LayerCut>, val area: LayerCut) { companion object { /** Cuál de los dibujos toca. */ fun sheet(c: LayerCut?) = maxOf(0, (c?.half ?: 0) - 1) } }

/** Lo que va encima en un tramo, de atrás hacia delante: las seguidas que están quietas, juntas; las que se mueven, de una en una. */
class LayerRun(val ids: List<Int>, val moving: Boolean, /** El trozo al que va pegada; null, encima de todo. */ val part: Int? = null)
val VideoShot.runs: List<LayerRun> get() { val out = mutableListOf<LayerRun>(); for (i in ids) { val was = out.lastOrNull(); val part = owners[i]; if (i in moving) out += LayerRun(listOf(i), true, part) else if (was != null && !was.moving && was.part == part) out[out.lastIndex] = LayerRun(was.ids + i, false, part) else out += LayerRun(listOf(i), false, part) }; return out }
