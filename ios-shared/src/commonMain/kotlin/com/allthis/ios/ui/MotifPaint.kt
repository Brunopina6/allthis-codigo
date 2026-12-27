package com.allthis.ios.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.FilterQuality
import com.allthis.ios.data.DesignBack
import com.allthis.ios.data.DesignMotif
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.Dice
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Los motivos y las texturas de un fondo. Las medidas salen del lado corto del lienzo: en otra medida del mismo diseño se ven igual de grandes. */
internal object MotifPaint {
    private class Part(val path: Path, val alpha: Float = 1f, val line: Float = 0f)
    private data class Key(val motif: DesignMotif, val size: Float, val seed: Int, val w: Float, val h: Float)
    /** Los últimos ya calculados. Se cambia la tabla entera, nunca por dentro: se pinta en la pantalla y, a la vez, al exportar. */
    @Volatile private var ready = emptyMap<Key, List<Part>>()
    @Volatile private var tiles = emptyMap<Pair<DesignMotif, Int>, ImageBitmap>()

    fun DrawScope.motif(back: DesignBack, w: Float, h: Float) {
        val b = back.sane(); if (b.amount <= 0) return
        val c = Color(b.color)
        if (b.motif in TEXTURES) {
            // Ampliada, se pasa antes a su tamaño: repetida tal cual, cada punto sería un cuadrito.
            val big = minOf(w, h) / 1100 * (0.7f + 2.3f * b.size); val n = ceil(big).toInt().coerceIn(1, 6); val k = big / n
            val tile = tiles[b.motif to n] ?: larger(tiles[b.motif to 1] ?: texture(b.motif), n).also { tiles = tiles.filterKeys { (m, z) -> z == 1 || m != b.motif } + ((b.motif to n) to it) }
            return scale(k, k, Offset.Zero) { drawRect(ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated)), Offset.Zero, Size(w / k, h / k), alpha = b.amount, colorFilter = ColorFilter.tint(c)) }
        }
        val key = Key(b.motif, b.size, if (b.motif.random) b.seed else 0, w, h)
        val parts = ready[key] ?: build(key).also { ready = (if (ready.size < 40) ready else emptyMap()) + (key to it) }
        parts.forEach { drawPath(it.path, c, alpha = it.alpha * b.amount, style = if (it.line > 0) Stroke(it.line, cap = StrokeCap.Butt, join = StrokeJoin.Miter) else Fill) }
    }

    private val TEXTURES = setOf(DesignMotif.PAPER, DesignMotif.LINEN, DesignMotif.GRAIN)

    private fun Path.rect(l: Float, t: Float, w: Float, h: Float) = addRect(Rect(l, t, l + w, t + h))
    private fun Path.dot(x: Float, y: Float, r: Float) = addOval(Rect(x - r, y - r, x + r, y + r))
    /** [s] de lado [side], centrada en [x], [y] y girada. */
    private fun Path.figure(s: DesignShape, x: Float, y: Float, side: Float, turn: Float) {
        val p = DesignDraw.outline(s, Size(side, side / s.ratio)); val m = Matrix(); m.translate(x, y); m.rotateZ(turn); m.translate(-side / 2, -side / s.ratio / 2); p.transform(m); addPath(p)
    }

    /** Puntos cada [dx], [dy] que cubren el lienzo, simétricos desde el centro; las filas impares, corridas medio hueco con [odd]. */
    private inline fun lattice(w: Float, h: Float, dx: Float, dy: Float, odd: Boolean, f: (Float, Float, Int, Int) -> Unit) {
        val nx = ceil(w / 2 / dx).toInt() + 1; val ny = ceil(h / 2 / dy).toInt() + 1
        for (j in -ny..ny) for (i in -nx..nx) f(w / 2 + i * dx + if (odd && j % 2 != 0) dx / 2 else 0f, h / 2 + j * dy, i, j)
    }

    /** Lo que mide el motivo. En un lienzo muy alargado, uno menudo pediría cientos de miles de figuras: el tope solo actúa ahí. */
    internal fun step(w: Float, h: Float, size: Float) = maxOf(minOf(w, h) * (0.03f + 0.13f * size), sqrt(w * h / 9000))

    private fun build(k: Key): List<Part> {
        val w = k.w; val h = k.h; val short = minOf(w, h); val s = step(w, h, k.size); val d = Dice(k.seed * 31 + k.motif.ordinal)
        val one = Path(); val two = Path(); val three = Path(); val any = listOf(one, two, three)
        fun shades() = listOf(Part(one), Part(two, 0.62f), Part(three, 0.34f))
        return when (k.motif) {
            DesignMotif.DOTS -> { lattice(w, h, s, s * 0.866f, true) { x, y, _, _ -> one.dot(x, y, s * 0.2f) }; listOf(Part(one)) }
            DesignMotif.STRIPES -> { lattice(w, 0f, s, s, false) { x, _, _, j -> if (j == 0) one.rect(x - s / 4, 0f, s / 2, h) }; listOf(Part(one)) }
            DesignMotif.DIAGONAL -> { val step = s * 1.414f; val n = ceil((w + h) / 2 / step).toInt() + 1
                for (i in -n..n) { val x = (w - h) / 2 + i * step; one.moveTo(x, h); one.lineTo(x + step / 2, h); one.lineTo(x + step / 2 + h, 0f); one.lineTo(x + h, 0f); one.close() }; listOf(Part(one)) }
            DesignMotif.GRID -> { val t = maxOf(short * 0.0015f, s * 0.05f); lattice(w, h, s, s, false) { x, y, i, j -> if (j == 0) one.rect(x - t / 2, 0f, t, h); if (i == 0) one.rect(0f, y - t / 2, w, t) }; listOf(Part(one)) }
            // Dos capas a media tinta: donde se cruzan sale el cuadro oscuro del mantel.
            DesignMotif.GINGHAM -> { lattice(w, h, s, s, false) { x, y, i, j -> if (j == 0) one.rect(x - s / 4, 0f, s / 2, h); if (i == 0) two.rect(0f, y - s / 4, w, s / 2) }; listOf(Part(one, 0.5f), Part(two, 0.5f)) }
            DesignMotif.CHECKER -> { lattice(w, h, s, s, false) { x, y, i, j -> if ((i + j) % 2 == 0) one.rect(x - s / 2, y - s / 2, s, s) }; listOf(Part(one)) }
            DesignMotif.WAVES -> { val nx = ceil(w / 2 / s).toInt() + 1
                lattice(0f, h, s, s * 0.6f, false) { _, y, i, _ -> if (i == 0) { one.moveTo(w / 2 - nx * s, y); repeat(nx * 2) { one.relativeQuadraticTo(s / 4, -s * 0.3f, s / 2, 0f); one.relativeQuadraticTo(s / 4, s * 0.3f, s / 2, 0f) } } }; listOf(Part(one, line = s * 0.11f)) }
            DesignMotif.ZIGZAG -> { val nx = ceil(w / 2 / s).toInt() + 1
                lattice(0f, h, s, s * 0.7f, false) { _, y, i, _ -> if (i == 0) { one.moveTo(w / 2 - nx * s, y); repeat(nx * 2) { one.relativeLineTo(s / 2, -s * 0.4f); one.relativeLineTo(s / 2, s * 0.4f) } } }; listOf(Part(one, line = s * 0.16f)) }
            DesignMotif.SCALES -> { lattice(w, h, s, s / 2, true) { x, y, _, _ -> for (r in listOf(0.5f, 0.28f)) one.addArc(Rect(x - s * r, y - s * r, x + s * r, y + s * r), 0f, 180f) }; listOf(Part(one, line = maxOf(s * 0.06f, short * 0.003f))) }
            DesignMotif.HEX -> { val r = s * 0.62f; lattice(w, h, r * 1.732f, r * 1.5f, true) { x, y, _, _ -> repeat(6) { n -> val a = (60 * n - 90) * PI / 180; val px = x + r * cos(a).toFloat(); val py = y + r * sin(a).toFloat(); if (n == 0) one.moveTo(px, py) else one.lineTo(px, py) }; one.close() }; listOf(Part(one, line = maxOf(s * 0.06f, short * 0.003f))) }
            DesignMotif.TRIANGLES -> { val t = s * 0.866f; lattice(w, h, s, t, true) { x, y, i, j -> val p = if ((i + 2 * j).mod(3) == 0) two else one; p.moveTo(x, y - t / 2); p.lineTo(x + s / 2, y + t / 2); p.lineTo(x - s / 2, y + t / 2); p.close() }; listOf(Part(one), Part(two, 0.5f)) }
            DesignMotif.HEARTS -> { lattice(w, h, s * 1.3f, s * 1.05f, true) { x, y, _, j -> one.figure(DesignShape.HEART, x, y, s * 0.5f, if (j % 2 == 0) -12f else 12f) }; listOf(Part(one)) }
            DesignMotif.FLOWERS -> { lattice(w, h, s * 1.4f, s * 1.2f, true) { x, y, i, j -> one.figure(DesignShape.FLOWER, x, y, s * 0.9f, (i * 24 + j * 40).toFloat()) }; listOf(Part(one)) }
            DesignMotif.LEAVES -> { lattice(w, h, s * 1.1f, s, true) { x, y, _, _ -> any[(d.next() * 2.99f).toInt()].figure(DesignShape.LEAF, x + d.of(-0.2f, 0.2f) * s, y + d.of(-0.2f, 0.2f) * s, s * d.of(0.45f, 0.75f), d.of(0f, 360f)) }; shades() }
            DesignMotif.STARS -> { lattice(w, h, s * 1.25f, s * 1.1f, true) { x, y, _, _ -> val cx = x + d.of(-0.45f, 0.45f) * s; val cy = y + d.of(-0.4f, 0.4f) * s; val p = any[(d.next() * 2.99f).toInt()]; val r = s * d.of(0.4f, 1.1f); if (d.next() < 0.6f) p.figure(DesignShape.SPARK, cx, cy, r, 0f) else p.dot(cx, cy, r * 0.12f) }; shades() }
            DesignMotif.CONFETTI -> { lattice(w, h, s * 0.9f, s * 0.8f, true) { x, y, _, _ -> val cx = x + d.of(-0.35f, 0.35f) * s; val cy = y + d.of(-0.3f, 0.3f) * s; val p = any[(d.next() * 2.99f).toInt()]
                when ((d.next() * 2.99f).toInt()) { 0 -> p.dot(cx, cy, s * 0.11f); 1 -> { val q = Path().apply { addRoundRect(RoundRect(Rect(-s * 0.2f, -s * 0.06f, s * 0.2f, s * 0.06f), CornerRadius(s * 0.06f))) }; val m = Matrix(); m.translate(cx, cy); m.rotateZ(d.of(0f, 180f)); q.transform(m); p.addPath(q) }; else -> p.figure(DesignShape.TRIANGLE, cx, cy, s * 0.24f, d.of(0f, 360f)) } }; shades() }
            DesignMotif.TERRAZZO -> { lattice(w, h, s * 0.8f, s * 0.7f, true) { x, y, _, _ -> val cx = x + d.of(-0.3f, 0.3f) * s; val cy = y + d.of(-0.25f, 0.25f) * s; val r = s * d.of(0.12f, 0.36f); val p = any[(d.next() * 2.99f).toInt()]; val n = 5 + (d.next() * 2.99f).toInt(); val turn = d.of(0f, 6.28f)
                repeat(n) { i -> val a = turn + i * 2 * PI / n; val q = r * d.of(0.6f, 1f); val px = cx + (q * cos(a)).toFloat(); val py = cy + (q * sin(a)).toFloat(); if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }; p.close() }; shades() }
            // Cada una por separado: si se pisan, se ve una a través de otra.
            DesignMotif.BUBBLES -> List((w * h / (s * s * 9)).roundToInt().coerceIn(8, 160)) { Part(Path().apply { dot(d.next() * w, d.next() * h, s * d.of(0.3f, 1.6f)) }, d.of(0.18f, 0.5f)) }
            DesignMotif.BLOBS -> { val at = listOf(0.05f to 0.05f, 0.98f to 0.12f, 0.03f to 0.95f, 0.95f to 0.98f, 0.5f to 0.02f); val kinds = listOf(DesignShape.BLOB1, DesignShape.BLOB2, DesignShape.BLOB3)
                at.mapIndexed { n, (x, y) -> Part(Path().apply { figure(kinds[(d.next() * 2.99f).toInt()], x * w + d.of(-0.06f, 0.06f) * short, y * h + d.of(-0.06f, 0.06f) * short, short * (0.25f + 0.5f * k.size) * d.of(0.7f, 1.25f), d.of(0f, 360f)) }, listOf(0.9f, 0.55f, 0.7f, 1f, 0.35f)[n]) } }
            DesignMotif.HILLS -> List(3) { n -> val top = h * (1 - (0.14f + 0.3f * k.size) * (1 - n * 0.28f)); val wide = w * d.of(0.45f, 0.8f); val up = short * d.of(0.05f, 0.1f); val from = -d.next() * wide * 2
                Part(Path().apply { moveTo(from, top); var x = from; while (x < w) { quadraticTo(x + wide / 2, top - up, x + wide, top); quadraticTo(x + wide * 1.5f, top + up, x + wide * 2, top); x += wide * 2 }; lineTo(x, h); lineTo(from, h); close() }, listOf(0.4f, 0.65f, 1f)[n]) }
            DesignMotif.RAYS -> { val n = (30 - 22 * k.size).roundToInt(); val r = hypot(w, h); repeat(n) { i -> val a = (i - 0.25) * 2 * PI / n - PI / 2; val e = a + PI / n; one.moveTo(w / 2, h / 2); one.lineTo(w / 2 + (r * cos(a)).toFloat(), h / 2 + (r * sin(a)).toFloat()); one.lineTo(w / 2 + (r * cos(e)).toFloat(), h / 2 + (r * sin(e)).toFloat()); one.close() }; listOf(Part(one)) }
            DesignMotif.RINGS -> { var r = s / 2; while (r < hypot(w, h) / 2 + s) { one.dot(w / 2, h / 2, r); r += s }; listOf(Part(one, line = s * 0.35f)) }
            DesignMotif.PAPER, DesignMotif.LINEN, DesignMotif.GRAIN -> error("es una textura")
        }
    }

    /** [t] a [n] veces su tamaño, suave y sin junta: se amplía con un margen de lo que sigue por cada lado. */
    private fun larger(t: ImageBitmap, n: Int): ImageBitmap {
        if (n == 1) return t
        val m = 4; val wide = ImageBitmap(SIDE + 2 * m, SIDE + 2 * m); val a = Canvas(wide); for (y in -1..1) for (x in -1..1) a.drawImage(t, Offset(m + x * SIDE.toFloat(), m + y * SIDE.toFloat()), Paint())
        return ImageBitmap(SIDE * n, SIDE * n).also { Canvas(it).drawImageRect(wide, dstOffset = IntOffset(-m * n, -m * n), dstSize = IntSize(wide.width * n, wide.height * n), paint = Paint().apply { filterQuality = FilterQuality.High }) }
    }

    private const val SIDE = 256
    /** Un cuadro que se repite sin que se note la junta. Solo lleva cuánta tinta hay en cada punto: el color se pone al pintar. */
    private fun texture(m: DesignMotif): ImageBitmap {
        fun n(x: Int, y: Int, salt: Int) = (Dice.hash(Dice.hash(x, y), salt) ushr 8) / 16777216f
        /** Ruido suave con [cells] cuadros por lado, que casa por los bordes. */
        fun cloud(x: Int, y: Int, cells: Int): Float {
            val f = x * cells / SIDE.toFloat(); val g = y * cells / SIDE.toFloat(); val i = f.toInt(); val j = g.toInt();
            fun e(t: Float) = t * t * (3 - 2 * t)
            val u = e(f - i); val v = e(g - j)
            fun at(a: Int, b: Int) = n(a % cells, b % cells, cells)
            return (at(i, j) * (1 - u) + at(i + 1, j) * u) * (1 - v) + (at(i, j + 1) * (1 - u) + at(i + 1, j + 1) * u) * v
        }
        val levels = Array(12) { ArrayList<Float>() }
        for (y in 0 until SIDE) for (x in 0 until SIDE) {
            val a = when (m) {
                DesignMotif.PAPER -> 0.5f * cloud(x, y, 8) * cloud(x, y, 40) + 0.35f * cloud(x, y, 90) * n(x, y, 1) + (if (n(x, y, 2) > 0.985f) 0.35f else 0f)
                // Hilos que pasan por encima y por debajo.
                DesignMotif.LINEN -> { val over = (x / 2 + y / 2) % 2 == 0; (if (over) 0.15f + 0.4f * n(y / 2, 0, 3) else 0.05f + 0.35f * n(x / 2, 0, 4)) + 0.15f * n(x, y, 5) }
                else -> n(x, y, 6).let { it * it * it * 0.9f }
            }
            val l = (a.coerceIn(0f, 1f) * levels.size).toInt(); if (l > 0) { levels[minOf(l, levels.size - 1)].add(x + 0.5f); levels[minOf(l, levels.size - 1)].add(y + 0.5f) }
        }
        val out = ImageBitmap(SIDE, SIDE); val canvas = Canvas(out)
        levels.forEachIndexed { l, at -> if (at.isNotEmpty()) canvas.drawRawPoints(PointMode.Points, at.toFloatArray(), Paint().apply { color = Color.Black.copy(alpha = l / levels.size.toFloat()); isAntiAlias = false; strokeWidth = 1f; strokeCap = StrokeCap.Square; blendMode = BlendMode.Src }) }
        return out
    }
}
