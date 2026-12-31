package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Bloque 5b: puntos clave. Se dice cómo está una capa en unos momentos, y va sola de uno a otro. Se suma a la entrada, a la salida y a lo que hace sin parar.

/** Cómo va de un punto al siguiente. */
enum class KeyPace(val label: String) { SOFT("Suave"), EVEN("Constante"), BRAKE("Frena al llegar"), RUSH("Acelera"), JUMP("De golpe");
    /** Cuánto lleva hecho cuando ha pasado [p] del tiempo. */
    fun at(p: Float): Float = when (this) { SOFT -> p * p * (3 - 2 * p); EVEN -> p; BRAKE -> 1 - (1 - p) * (1 - p) * (1 - p); RUSH -> p * p * p; JUMP -> if (p >= 1f) 1f else 0f }
}

/**
 * Cómo está una capa en el momento [at], contado desde que aparece: corrida ([x] y [y], en partes del ancho y del alto del vídeo), ampliada, girada (grados a la derecha) y lo que se ve de ella, respecto a como se puso.
 * [at] puede quedar fuera de lo que se ve, tras recortarla: así el camino sigue siendo el mismo. [pace]: cómo va hasta el siguiente.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoKey(val at: Long, @EncodeDefault(EncodeDefault.Mode.NEVER) val x: Float = 0f, @EncodeDefault(EncodeDefault.Mode.NEVER) val y: Float = 0f, @EncodeDefault(EncodeDefault.Mode.NEVER) val size: Float = 1f, @EncodeDefault(EncodeDefault.Mode.NEVER) val angle: Float = 0f, @EncodeDefault(EncodeDefault.Mode.NEVER) val alpha: Float = 1f, @EncodeDefault(EncodeDefault.Mode.NEVER) val pace: KeyPace = KeyPace.SOFT) {
    /** Como se puso, sin mover. */
    val rests get() = x == 0f && y == 0f && size == 1f && angle == 0f && alpha == 1f
    fun clamped(): VideoKey { fun ok(v: Float, or: Float, least: Float, most: Float) = if (v.isNaN()) or else v.coerceIn(least, most)
        return copy(at = at.coerceIn(-LONG, LONG), x = ok(x, 0f, -FAR, FAR), y = ok(y, 0f, -FAR, FAR), size = ok(size, 1f, SMALL, BIG), angle = ok(angle, 0f, -TURN, TURN), alpha = ok(alpha, 1f, 0f, 1f)) }
    /** En una página de [w] × [h]. */
    fun pose(w: Int, h: Int) = LayerPose(x * w, y * h, size, size, angle, alpha)

    companion object { /** Un día: más lejos no puede quedar de su capa, y las cuentas caben. */ const val LONG = 86_400 * VideoTime.SECOND; const val FAR = 2f; const val SMALL = 0.1f; const val BIG = 5f; const val TURN = 720f
        /** Más en una capa no se ha probado. */
        const val MOST = 40 }
}

/** En orden, sin dos en el mismo momento y dentro de lo permitido. */
internal fun List<VideoKey>.tidyKeys(): List<VideoKey> = map { it.clamped() }.sortedBy { it.at }.distinctBy { it.at }.take(VideoKey.MOST)
/** Cómo está en [t]: en un punto, como dice; antes del primero, como en él; después del último, igual. Null si no hay ninguno. */
fun List<VideoKey>.keyAt(t: Long): VideoKey? { if (isEmpty()) return null; val n = indexOfLast { it.at <= t }; if (n < 0) return first().copy(at = t); val a = this[n]; val b = getOrNull(n + 1); if (b == null || a.at == t) return a.copy(at = t)
    val p = a.pace.at(((t - a.at) / (b.at - a.at).toDouble()).toFloat()); fun mix(u: Float, v: Float) = u + (v - u) * p
    // El tamaño, en proporción: de la mitad al doble pasa por el normal a medio camino.
    return VideoKey(t, mix(a.x, b.x), mix(a.y, b.y), exp(mix(ln(a.size), ln(b.size))), mix(a.angle, b.angle), mix(a.alpha, b.alpha), a.pace) }
/** El fotograma que le toca a un punto, contado desde el primero en que se ve su capa: el más cercano. Tras cambiar la velocidad, el recorte o los fotogramas por segundo puede haber quedado entre dos, y tiene que ser siempre el mismo. */
fun keySpot(at: Long, frame: Long): Long { val f = max(1, frame); return (at + (f - 1) / 2).floorDiv(f) * f }
/** El que está en el fotograma [t]; si hay varios, el más cercano. */
fun List<VideoKey>.keyOn(t: Long, frame: Long): VideoKey? { val n = keySpot(t, frame); return filter { keySpot(it.at, frame) == n }.minByOrNull { abs(it.at - t) } }

/** Pone [k], o cambia el que hay en su fotograma. Si no cabe otro, igual que estaba. */
fun VideoMotion.keyed(k: VideoKey, frame: Long): VideoMotion { val was = keys.keyOn(k.at, frame); return if (was == null && keys.size >= VideoKey.MOST) this else copy(keys = (keys - setOfNotNull(was) + k.copy(at = was?.at ?: k.at)).tidyKeys()) }
fun VideoMotion.unkeyed(t: Long, frame: Long) = copy(keys = keys - setOfNotNull(keys.keyOn(t, frame)))
/** Los puntos, cuando la capa empieza [by] más tarde: siguen en la misma imagen. */
internal fun VideoMotion.later(by: Long) = if (keys.isEmpty() || by == 0L) this else copy(keys = keys.map { it.copy(at = it.at - by) })
/** Se mueve por los puntos en [t], o no está como se puso. */
internal fun List<VideoKey>.moves(t: Long) = isNotEmpty() && if (t <= first().at) !first().rests else if (t >= last().at) !last().rests else any { !it.rests }

/** Lo más grande que se ve cada capa por sus puntos, si se amplía: se dibuja a esa medida para que no salga borrosa. */
val VideoEdit.swollen: Map<Int, Float> get() = layers?.spans.orEmpty().mapNotNull { s -> s.motion?.keys?.maxOfOrNull { it.size }?.takeIf { it > 1f }?.let { s.item to min(it, 3f) } }.toMap()

/** Las capas [ids], como están en [k], para verlas y cogerlas ahí. Aunque en ese punto no se vean, se deja una sombra: si no, no se podrían tocar. */
fun DesignPage.posed(ids: Set<Int>, k: VideoKey): DesignPage { if (k.rests) return this
    // Sin los topes que hay al ampliar con el dedo: en el archivo tampoco los hay.
    val c = chosen(ids).takeIf { it.isNotEmpty() }?.let(::framesOf) ?: return this; val r = k.angle * PI / 180; val s = k.size; val co = cos(r) * s; val si = sin(r) * s
    return copy(items = items.map { i -> if (i.id !in ids) i else { val ox = i.x - c.x; val oy = i.y - c.y
        i.copy(x = (c.x + ox * co - oy * si).toFloat() + k.x * width, y = (c.y + ox * si + oy * co).toFloat() + k.y * height, w = i.w * s, h = i.h * s, fontSize = i.fontSize * s, room = i.room * s, roomFont = i.roomFont * s, bend = i.bend * s, rotation = Designs.angle(i.rotation + k.angle), opacity = i.opacity * max(0.15f, k.alpha)) } }) }
/** Al revés: el punto en el que las capas [ids] de esta página se verían con [now] donde está. [was]: el de antes, de donde salen lo demás y las vueltas. Null si no es de aquí. */
fun DesignPage.keyFrom(ids: Set<Int>, now: DesignItem, was: VideoKey): VideoKey? { val i = item(now.id)?.takeIf { it.id in ids } ?: return null; val c = framesOf(chosen(ids)); val size = now.w / i.w
    val turn = (now.rotation - i.rotation - was.angle).let { d -> was.angle + d - 360 * (d / 360).roundToInt() }; val r = turn * PI / 180; val ox = (i.x - c.x) * size; val oy = (i.y - c.y) * size
    return was.copy(x = ((now.x - c.x - (ox * cos(r) - oy * sin(r))) / width).toFloat(), y = ((now.y - c.y - (ox * sin(r) + oy * cos(r))) / height).toFloat(), size = size, angle = turn).clamped() }
