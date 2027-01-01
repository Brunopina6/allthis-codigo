package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Editor de vídeo: efectos que se mueven. Aquí se dice qué hace cada uno en cada momento; el iPhone lo dibuja con Core Image (VideoPaintIos.kt)
// y [FxPaint], punto a punto, para las muestras y para comprobar lo que sale. Las luces y texturas son las de las fotos ([PhotoOverlay]), propias.

enum class FxSort(val label: String) { LIGHT("Luces"), AIR("Ambiente"), PARTY("Fiesta"), FILM("Película"), SCREEN("Pantalla"), MOVE("Movimiento"), SHAPE("Espejos") }

/** [moves]: cambia con el tiempo, y se le puede cambiar el ritmo. [amounts]: tiene intensidad. [random]: tiene varias disposiciones. */
@Serializable
enum class FxKind(val label: String, val sort: FxSort, val moves: Boolean = true, val random: Boolean = false, val amounts: Boolean = true) {
    LEAK("Luz cálida", FxSort.LIGHT, random = true), PINK("Luz rosada", FxSort.LIGHT, random = true), SUN("Sol", FxSort.LIGHT, random = true), PRISM("Prisma", FxSort.LIGHT, random = true),
    BOKEH("Luces desenfocadas", FxSort.LIGHT, random = true), SPARKLE("Destellos", FxSort.LIGHT, random = true), DREAM("Sueño", FxSort.LIGHT, moves = false),
    FOG("Niebla", FxSort.AIR, random = true), SNOW("Nieve", FxSort.AIR, random = true), RAIN("Lluvia", FxSort.AIR, random = true),
    CONFETTI("Confeti", FxSort.PARTY, random = true), HEARTS("Corazones", FxSort.PARTY, random = true),
    OLD("Película vieja", FxSort.FILM, random = true), PAPER("Papel", FxSort.FILM, moves = false, random = true), CANVAS("Lienzo", FxSort.FILM, moves = false),
    SCAN("Televisor", FxSort.SCREEN), GLITCH("Señal rota", FxSort.SCREEN, random = true), SPLIT("Colores separados", FxSort.SCREEN), PIXELS("Mosaico", FxSort.SCREEN, moves = false),
    SHAKE("Temblor", FxSort.MOVE), PULSE("Latido", FxSort.MOVE), FLASH("Fogonazos", FxSort.MOVE),
    MIRROR("Espejo", FxSort.SHAPE, moves = false, amounts = false), TRIO("Tres iguales", FxSort.SHAPE, moves = false, amounts = false),
}

/** El efecto de un trozo. [pace]: el ritmo; 1, el normal. [grain] y [vignette] van aparte y se suman a cualquiera. */
@Serializable
data class VideoFx(val kind: FxKind? = null, val amount: Float = AMOUNT, val pace: Float = 1f, val seed: Int = 0, val grain: Float = 0f, val vignette: Float = 0f) {
    /** Lo que no se ve no cuenta. Null si no hace nada. */
    fun clamped(): VideoFx? { fun ok(v: Float, a: Float, b: Float, or: Float) = if (v.isNaN()) or else v.coerceIn(a, b)
        val k = kind
        return VideoFx(k, if (k?.amounts == true) ok(amount, LEAST, 1f, AMOUNT) else AMOUNT, if (k?.moves == true) ok(pace, SLOW, FAST, 1f) else 1f, if (k?.random == true) seed and 0xFFFF else 0, ok(grain, 0f, 1f, 0f), ok(vignette, 0f, 1f, 0f)).takeIf { it != VideoFx() } }
    fun with(k: FxKind?) = if (k == kind) this else copy(kind = k, amount = AMOUNT, pace = 1f, seed = 0)
    /** Con la imagen quieta, lo que se ve cambia igual: hay que pintar todos los fotogramas. */
    val moves: Boolean get() = kind?.moves == true || grain > 0f

    /** Cómo está en [t] (tiempo del resultado, para que dividir un trozo no dé un salto), en una imagen de [aspect] (ancho entre alto). */
    fun step(t: Long, aspect: Float): FxStep {
        val real = t / VideoTime.SECOND.toDouble(); val p = real * pace; val a = amount; fun wave(every: Double, from: Double = 0.0) = sin(2 * PI * (p / every + from)).toFloat()
        fun turn(v: Double) = (v - floor(v)).toFloat()
        val own = FxStep(grain = grain, vignette = vignette, turn = floor(real * 24).toInt())
        fun film(s: PhotoOverlay, alpha: Float, dx: Float = 0f, dy: Float = 0f, scale: Float = 1f, flip: Boolean = false, more: Int = 0) = FxFilm(s, (seed + more) and 0xFFFF, dx, dy, scale, flip, alpha)
        return when (kind) {
            null -> own
            FxKind.LEAK, FxKind.PINK -> own.copy(films = listOf(film(if (kind == FxKind.LEAK) PhotoOverlay.LEAK else PhotoOverlay.PINK, a * (0.78f + 0.22f * wave(4.0)), 0.09f * wave(11.0), 0.05f * wave(7.0), 1.25f)))
            FxKind.SUN -> own.copy(films = listOf(film(PhotoOverlay.SUN, a * (0.88f + 0.12f * wave(3.4)), 0.05f * wave(13.0), 0.03f * wave(9.0), 1.15f)))
            FxKind.PRISM -> own.copy(films = listOf(film(PhotoOverlay.PRISM, a * (0.8f + 0.2f * wave(5.0)), 0.1f * wave(9.0), 0f, 1.25f)))
            // Dos hojas que se turnan: parece que cada luz se enciende y se apaga.
            FxKind.BOKEH -> { val k = 0.4f * wave(3.6); listOf(film(PhotoOverlay.BOKEH, a * (0.6f + k), turn(p * 0.012), turn(-p * 0.03)), film(PhotoOverlay.BOKEH, a * (0.6f - k), turn(-p * 0.01), turn(-p * 0.02), more = 1)).let { own.copy(films = it) } }
            FxKind.SPARKLE -> own.copy(films = List(3) { n -> film(PhotoOverlay.SPARKLE, a * max(0f, wave(1.8, n / 3.0)), more = n) })
            FxKind.DREAM -> own.copy(glow = 0.75f * a)
            FxKind.FOG -> own.copy(films = listOf(film(PhotoOverlay.FOG, a * 0.8f, 0.15f * wave(26.0), 0f, 1.5f), film(PhotoOverlay.FOG, a * 0.6f, -0.15f * wave(19.0, 0.2), 0.05f * wave(15.0), 1.5f, true)))
            FxKind.SNOW -> own.copy(films = listOf(film(PhotoOverlay.SNOW, a, 0.012f * wave(4.5), turn(p * 0.09)), film(PhotoOverlay.SNOW, a, 0.02f * wave(3.7, 0.3), turn(p * 0.1), 1.7f, true, 1)))
            // Cae en la dirección en la que está dibujada cada raya.
            FxKind.RAIN -> { val lean = FxMap.lean(seed) / aspect; own.copy(films = listOf(film(PhotoOverlay.RAIN, a, turn(-lean * p * 1.5), turn(p * 1.5)), film(PhotoOverlay.RAIN, a, turn(-lean * p * 1.2 + 0.37), turn(p * 1.2 + 0.41), 1.7f))) }
            FxKind.CONFETTI -> own.copy(films = listOf(film(PhotoOverlay.CONFETTI, a, 0.012f * wave(2.6), turn(p * 0.22)), film(PhotoOverlay.CONFETTI, a, 0.015f * wave(2.1, 0.4), turn(p * 0.24), 1.6f, true, 1)))
            FxKind.HEARTS -> own.copy(films = listOf(film(PhotoOverlay.HEARTS, a, 0.015f * wave(3.2), turn(-p * 0.11)), film(PhotoOverlay.HEARTS, a, 0.02f * wave(2.7, 0.4), turn(-p * 0.12), 1.6f, true, 1)))
            // Ocho veces por segundo cambia de sitio lo que lleva pegado. La luz de toda la imagen, en cambio, sube y baja poco y despacio, a cualquier ritmo: deprisa sería un parpadeo.
            FxKind.OLD -> { val n = floor(p * 8).toInt(); val d = Dice(n * 7 + seed); val x = d.next(); val flip = d.next() < 0.5f
                own.copy(zoom = 1 + 0.02f * a, dy = d.of(-0.006f, 0.006f) * a, films = listOf(film(PhotoOverlay.DUST, a, x, 0f, 1f, flip)), shade = 0.06f * a * (0.5f + 0.5f * sway(real * 1.5, 4)), vignette = max(vignette, 0.55f * a)) }
            FxKind.PAPER -> own.copy(films = listOf(film(PhotoOverlay.PAPER, a)))
            FxKind.CANVAS -> own.copy(films = listOf(film(PhotoOverlay.CANVAS, a)))
            FxKind.SCAN -> own.copy(split = 0.0025f * a, lines = a, band = turn(p / 5) * 1.4f - 0.2f)
            // A ratos. Las franjas nunca suman más de la quinta parte de la imagen: moviéndose tan deprisa, más podría molestar.
            FxKind.GLITCH -> { val n = floor(p * 9).toInt(); val d = Dice(n * 13 + seed); val on = d.next() < 0.45f
                own.copy(split = (if (on) d.of(0.008f, 0.024f) else 0.003f) * a, slips = if (!on) emptyList() else List(4) { val y = d.next(); FxSlip(y, min(1f, y + d.of(0.012f, 0.05f)), d.of(-0.12f, 0.12f) * a) }) }
            FxKind.SPLIT -> own.copy(split = 0.014f * a * (0.6f + 0.4f * wave(1.3)))
            FxKind.PIXELS -> own.copy(dots = 0.01f + 0.05f * a)
            FxKind.SHAKE -> own.copy(zoom = 1 + 0.1f * a, dx = 0.025f * a * sway(p * 9, 1), dy = 0.025f * a * sway(p * 9, 2), angle = 1.1f * a * sway(p * 6, 3))
            FxKind.PULSE -> own.copy(zoom = 1 + 0.12f * a * exp(-5 * turn(p * 1.4)))
            // El primero llega al poco de empezar, no en el primer fotograma. Menos de dos por segundo aun con el ritmo al máximo: a partir de tres puede hacer daño a personas con epilepsia fotosensible.
            FxKind.FLASH -> own.copy(flash = 0.9f * a * exp(-6 * turn(p * 0.8 + 0.5)))
            FxKind.MIRROR -> own.copy(mirror = true)
            FxKind.TRIO -> own.copy(trio = true)
        }
    }

    companion object {
        const val AMOUNT = 0.8f; const val LEAST = 0.05f; const val SLOW = 0.5f; const val FAST = 2f
        /** De −1 a 1, sin saltos. */
        private fun sway(x: Double, seed: Int): Float { val n = floor(x).toInt(); val f = (x - n).toFloat(); val k = f * f * (3 - 2 * f); fun v(i: Int) = (Dice.hash(i, seed) ushr 8) / 8388608f - 1
            return v(n) * (1 - k) + v(n + 1) * k }
    }
}

/** El mismo en todos los trozos. */
fun VideoEdit.fxAll(i: Int): VideoEdit { val c = clips.getOrNull(i) ?: return this; return copy(clips = clips.map { it.copy(fx = c.fx) }) }

/** Una franja de [t] a [b] corrida [by] a la derecha; en partes de la imagen. */
class FxSlip(val t: Float, val b: Float, val by: Float)
/** Una hoja de luces o textura, agrandada [scale] desde el centro, corrida [dx] y [dy] (en partes de la hoja) y, con [flip], en espejo. */
data class FxFilm(val sheet: PhotoOverlay, val seed: Int, val dx: Float, val dy: Float, val scale: Float, val flip: Boolean, val alpha: Float) {
    /** Lo que sale por un lado entra por el otro. En las demás, el borde se prolonga. */
    val wraps: Boolean get() = sheet in WRAPS
    val way: FxWay get() = when (sheet) { PhotoOverlay.PAPER, PhotoOverlay.CANVAS, PhotoOverlay.WRINKLE, PhotoOverlay.WALL -> FxWay.DARK; PhotoOverlay.CONFETTI, PhotoOverlay.HEARTS, PhotoOverlay.FOG -> FxWay.COVER; else -> FxWay.LIGHT }
    companion object { val WRAPS = setOf(PhotoOverlay.BOKEH, PhotoOverlay.SPARKLE, PhotoOverlay.SNOW, PhotoOverlay.RAIN, PhotoOverlay.CONFETTI, PhotoOverlay.HEARTS, PhotoOverlay.DUST) }
}
/** Se suma sin quemar, oscurece o tapa. */
enum class FxWay { LIGHT, DARK, COVER }

/**
 * Lo que se hace a la imagen en un momento, en este orden: [mirror] o [trio]; moverla ([zoom], [dx], [dy] y [angle] en grados, a la derecha); cuadros de [dots] del ancho;
 * separar el rojo y el azul [split] del ancho a cada lado; correr franjas ([slips]); el brillo difuso ([glow]); las hojas ([films]); [lines], [band] y [shade], que oscurecen por filas;
 * [flash], blanco; [vignette]; y [grain], que cambia con [turn].
 */
data class FxStep(val zoom: Float = 1f, val dx: Float = 0f, val dy: Float = 0f, val angle: Float = 0f, val mirror: Boolean = false, val trio: Boolean = false, val dots: Float = 0f, val split: Float = 0f, val slips: List<FxSlip> = emptyList(), val glow: Float = 0f,
    val films: List<FxFilm> = emptyList(), val lines: Float = 0f, val band: Float = -1f, val shade: Float = 0f, val flash: Float = 0f, val vignette: Float = 0f, val grain: Float = 0f, val turn: Int = 0) {
    /** Se ha movido o girado. */
    val moved: Boolean get() = zoom != 1f || dx != 0f || dy != 0f || angle != 0f
    val rows: Boolean get() = lines > 0f || shade > 0f
    /** Por cuánto se multiplica la fila [y] de [h], en una imagen con [long] píxeles en el lado mayor. */
    fun row(y: Int, h: Int, long: Int): Float { val v = (y + 0.5f) / h; val step = max(3f, long / 260f); val line = 1 - lines * 0.4f * (0.5f + 0.5f * cos((y + 0.5f) / step * 2 * PI.toFloat())); val q = (v - band) / 0.07f; return line * (1 - lines * 0.22f * exp(-q * q)) * (1 - shade) }

    companion object {
        /** La viñeta: entre estas partes de media diagonal pasa de no hacer nada a lo más oscuro, y cuánto oscurece ahí. */
        const val INNER = 0.45f; const val OUTER = 1.05f; const val DEEP = 0.85f
        /** El brillo difuso: lo que se extiende, en partes del ancho. */
        const val GLOW = 0.02f
        /** Cuánto se aparta del gris el grano más fuerte. */
        const val GRAIN = 0.3f
        /** Lo que mide el cuadro que se repite del grano, y el lado de cada grano en una imagen con [long] de lado mayor. */
        const val TILE = 256
        fun cell(long: Int) = max(1f, long / 1000f)
        /** Cuánto se corre el grano en el cambio [turn], para que no se vea quieto. */
        fun shift(turn: Int): Pair<Int, Int> = ((Dice.hash(turn, 31) ushr 4) and (TILE - 1)) to ((Dice.hash(turn, 32) ushr 4) and (TILE - 1))
    }
}

/** El mismo efecto, punto a punto, sobre una imagen de [w] × [h] cuyo color en cada sitio (de 0 a 1) da [img]. */
class FxPaint(private val s: FxStep, private val w: Int, private val h: Int, private val sheet: (PhotoOverlay, Int) -> FxMap.Sheet = { o, n -> FxMap.film(o, n, w, h) }, private val img: (Float, Float) -> Int) {
    private val aspect = w / h.toFloat(); private val long = max(w, h); private val films = s.films.map { it to sheet(it.sheet, it.seed) }

    fun at(u: Float, v: Float): Int { val c = slid(u, v)
        if (s.glow > 0f) { val sum = FloatArray(3); var all = 0f; for (j in -3..3) for (i in -3..3) { val k = exp(-(i * i + j * j) / 4.5f); val x = slid(u + i * FxStep.GLOW * 0.667f, v + j * FxStep.GLOW * 0.667f * aspect); for (n in 0..2) sum[n] += x[n] * k; all += k }; for (n in 0..2) c[n] = 1 - (1 - c[n]) * (1 - s.glow * sum[n] / all) }
        val f = FloatArray(4); for ((q, p) in films) { read(q, p, u, v, f); val a = q.alpha; when (q.way) { FxWay.LIGHT -> for (n in 0..2) c[n] = 1 - (1 - c[n]) * (1 - a * f[n].coerceIn(0f, 1f)); FxWay.DARK -> for (n in 0..2) c[n] *= 1 - a * (1 - f[n].coerceIn(0f, 1f)); FxWay.COVER -> for (n in 0..2) c[n] += (f[n] - c[n]) * a * f[3] } }
        if (s.rows) { val k = s.row((v * h).toInt().coerceIn(0, h - 1), h, long); for (n in 0..2) c[n] *= k }
        if (s.flash > 0f) for (n in 0..2) c[n] += (1 - c[n]) * s.flash
        if (s.vignette > 0f) { val x = (u - 0.5f) * aspect; val y = v - 0.5f; val r = sqrt(x * x + y * y) / (sqrt(aspect * aspect + 1) / 2); val k = 1 - s.vignette * FxStep.DEEP * ((r - FxStep.INNER) / (FxStep.OUTER - FxStep.INNER)).coerceIn(0f, 1f); for (n in 0..2) c[n] *= k }
        if (s.grain > 0f) { val (ox, oy) = FxStep.shift(s.turn); val z = FxStep.cell(long); val g = 0.5f + FxMap.grit((u * w / z).toInt() + ox, (v * h / z).toInt() + oy) * s.grain * FxStep.GRAIN; for (n in 0..2) c[n] = if (c[n] < 0.5f) 2 * c[n] * g else 1 - 2 * (1 - c[n]) * (1 - g) }
        fun byte(x: Float) = (x.coerceIn(0f, 1f) * 255 + 0.5f).toInt()
        return (byte(c[0]) shl 16) or (byte(c[1]) shl 8) or byte(c[2]) }

    private fun slid(u: Float, v: Float): FloatArray { val x = u - (s.slips.lastOrNull { v >= it.t && v < it.b }?.by ?: 0f); val out = FloatArray(3)
        if (s.split == 0f) { val p = dot(x, v); for (n in 0..2) out[n] = ((p shr (16 - 8 * n)) and 255) / 255f } else for (n in 0..2) out[n] = ((dot(x + (n - 1) * s.split, v) shr (16 - 8 * n)) and 255) / 255f
        return out }
    private fun dot(u: Float, v: Float): Int { val a = u.coerceIn(0f, 1f); val b = v.coerceIn(0f, 1f); val d = s.dots; if (d <= 0f) return put(a, b); val e = d * aspect; return put(((floor((a - 0.5f) / d + 0.5f)) * d + 0.5f).coerceIn(0f, 1f), ((floor((b - 0.5f) / e + 0.5f)) * e + 0.5f).coerceIn(0f, 1f)) }
    private fun put(u: Float, v: Float): Int { var a = u; var b = v
        if (s.moved) { val x = (u - 0.5f - s.dx) * aspect; val y = v - 0.5f - s.dy; val r = -s.angle * PI / 180; val c = cos(r).toFloat(); val n = sin(r).toFloat(); a = ((x * c - y * n) / s.zoom / aspect + 0.5f).coerceIn(0f, 1f); b = ((x * n + y * c) / s.zoom + 0.5f).coerceIn(0f, 1f) }
        if (s.mirror && a > 0.5f) a = 1 - a
        // Tres filas si es alto y tres columnas si es ancho, cada una con el centro.
        if (s.trio) { if (aspect < 1) b = (1 + (b * 3).let { it - min(2f, floor(it)) }) / 3 else a = (1 + (a * 3).let { it - min(2f, floor(it)) }) / 3 }
        return img(a, b) }
    private fun read(q: FxFilm, p: FxMap.Sheet, u: Float, v: Float, out: FloatArray) { var x = (u - 0.5f) / q.scale + 0.5f - q.dx; val y = (v - 0.5f) / q.scale + 0.5f - q.dy; if (q.flip) x = 1 - x; p.at(x, y, q.wraps, q.way == FxWay.COVER, out) }
}
