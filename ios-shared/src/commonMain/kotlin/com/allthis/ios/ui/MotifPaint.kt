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
import kotlin.math.exp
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
        val parts = ready[key] ?: build(key).also { ready = ready.entries.toList().takeLast(39).associate { (a, b) -> a to b } + (key to it) }
        parts.forEach { drawPath(it.path, c, alpha = it.alpha * b.amount, style = if (it.line > 0) Stroke(it.line, cap = StrokeCap.Butt, join = StrokeJoin.Miter) else Fill) }
    }

    private val TEXTURES = setOf(DesignMotif.PAPER, DesignMotif.LINEN, DesignMotif.GRAIN, DesignMotif.CORK, DesignMotif.DENIM)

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
            DesignMotif.BRICKS -> { val a = s * 1.7f; val b = s * 0.66f; val gap = s * 0.09f; lattice(w, h, a, b, true) { x, y, _, _ -> any[(d.next() * 2.99f).toInt()].rect(x - a / 2 + gap / 2, y - b / 2 + gap / 2, a - gap, b - gap) }; listOf(Part(one), Part(two, 0.84f), Part(three, 0.7f)) }
            // Tablas de tres por una, unas tumbadas y otras de pie, y el conjunto girado 45°.
            DesignMotif.HERRINGBONE -> { val c = s * 0.5f; val long = 3; val gap = c * 0.1f; val k = 0.70711f
                fun board(p: Path, l: Float, t: Float, r: Float, b: Float) { val mx = w / 2 + ((l + r) - (t + b)) / 2 * c * k; val my = h / 2 + ((l + r) + (t + b)) / 2 * c * k; if (mx < -c * long || my < -c * long || mx > w + c * long || my > h + c * long) return
                    listOf(l * c + gap / 2 to t * c + gap / 2, r * c - gap / 2 to t * c + gap / 2, r * c - gap / 2 to b * c - gap / 2, l * c + gap / 2 to b * c - gap / 2).forEachIndexed { i, (x, y) -> val px = w / 2 + (x - y) * k; val py = h / 2 + (x + y) * k; if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }; p.close() }
                // Solo los cuadros que caen en el lienzo: p va a lo ancho y q a lo alto.
                val np = ceil(w / 2 / (c * k)).toInt() + 2 * long; val nq = ceil(h / 2 / (c * k)).toInt() + 2 * long
                for (p in -np..np) { val m = p.mod(2 * long); if (m == 0 || m == 2 * long - 1) for (q in -nq..nq) if ((p + q) % 2 == 0) { val i = (q + p) / 2f; val j = (q - p) / 2f; if (m == 0) board(one, i, j, i + 3f, j + 1f) else board(two, i, j, i + 1f, j + 3f) } }
                listOf(Part(one), Part(two, 0.6f)) }
            // Franjas a lo ancho y a lo alto por separado: donde se cruzan se oscurece, como en la tela.
            DesignMotif.PLAID -> { val p = s * 2.2f; val thin = Path(); val cross = Path()
                lattice(w, h, p, p, false) { x, y, i, j -> if (j == 0) { one.rect(x - p * 0.24f, 0f, p * 0.48f, h); thin.rect(x - p * 0.02f, 0f, p * 0.04f, h); thin.rect(x + p * 0.4f, 0f, p * 0.03f, h); thin.rect(x + p * 0.5f, 0f, p * 0.03f, h) }
                    if (i == 0) { two.rect(0f, y - p * 0.24f, w, p * 0.48f); cross.rect(0f, y - p * 0.02f, w, p * 0.04f); cross.rect(0f, y + p * 0.4f, w, p * 0.03f); cross.rect(0f, y + p * 0.5f, w, p * 0.03f) } }
                listOf(Part(one, 0.34f), Part(two, 0.34f), Part(thin, 0.5f), Part(cross, 0.5f)) }
            DesignMotif.LINES -> { val t = maxOf(short * 0.0018f, s * 0.05f); lattice(0f, h, s, s, false) { _, y, i, _ -> if (i == 0) one.rect(0f, y - t / 2, w, t) }; listOf(Part(one)) }
            DesignMotif.WOOD -> wood(w, h, s, d)
            DesignMotif.MARBLE -> marble(w, h, k.size, d)
            DesignMotif.PAPER, DesignMotif.LINEN, DesignMotif.GRAIN, DesignMotif.CORK, DesignMotif.DENIM -> error("es una textura")
        }
    }

    /** Tablas de pie, cada una con su tono, su veta y, alguna, un nudo que aparta la veta. */
    private fun wood(w: Float, h: Float, s: Float, d: Dice): List<Part> {
        val wide = s * 2.6f; val n = ceil(w / 2 / wide).toInt(); val dy = s * 0.3f; val seam = maxOf(minOf(w, h) * 0.002f, s * 0.05f)
        val gaps = Path(); val vein = Path(); val fine = Path(); val dark = Path(); val mid = Path()
        for (i in -n..n) { val l = w / 2 + (i - 0.5f) * wide; val r = l + wide; gaps.rect(l - seam / 2, 0f, seam, h)
            // Las juntas de los extremos, a distinta altura en cada tabla.
            val long = s * 16; var top = -d.next() * long
            while (top < h) { val end = top + long; if (end < h) gaps.rect(l, end - seam / 2, wide, seam)
                val tone = d.next(); if (tone < 0.35f) dark.rect(l, maxOf(0f, top), wide, minOf(h, end) - maxOf(0f, top)) else if (tone < 0.7f) mid.rect(l, maxOf(0f, top), wide, minOf(h, end) - maxOf(0f, top))
                val kx = l + wide * d.of(0.3f, 0.7f); val ky = top + long * d.of(0.2f, 0.8f); val knot = if (d.next() < 0.45f) s * d.of(0.16f, 0.3f) else 0f; val sway = d.of(0.03f, 0.09f) * wide; val wave = d.of(0.1f, 0.22f) / s; val from = d.of(0f, 6f)
                if (knot > 0) for (z in listOf(1f, 0.6f, 0.25f)) fine.addOval(Rect(kx - knot * z * 0.7f, ky - knot * z, kx + knot * z * 0.7f, ky + knot * z))
                repeat(7) { q -> val x0 = l + wide * (q + d.of(0.25f, 0.75f)) / 7; val p = if (q % 3 == 1) vein else fine; var y = maxOf(top, 0f); var first = true; val stop = minOf(end, h)
                    while (true) { var x = x0 + sway * sin(y * wave + from) * (0.4f + 0.6f * sin(q * 0.5f + 0.6f))
                        if (knot > 0) { val o = x0 - kx; val v = (y - ky) / (knot * 2.2f); x += (if (o < 0) -1 else 1) * knot * 1.15f * exp(-v * v) * exp(-kotlin.math.abs(o) / (knot * 2.5f)) }
                        x = x.coerceIn(l + seam, r - seam); if (first) p.moveTo(x, y) else p.lineTo(x, y); first = false; if (y >= stop) break; y = minOf(y + dy, stop) } }
                top = end } }
        return listOf(Part(dark, 0.2f), Part(mid, 0.1f), Part(fine, 0.35f, s * 0.035f), Part(vein, 0.5f, s * 0.07f), Part(gaps, 0.9f))
    }

    /** Vetas que cruzan el lienzo más o menos en la misma dirección, con ramas finas y una mancha suave alrededor. */
    private fun marble(w: Float, h: Float, size: Float, d: Dice): List<Part> {
        val short = minOf(w, h); val step = short * 0.022f; val soft = Path(); val mid = Path(); val main = Path(); val thin = Path(); /** Las ramas, aparte: en el mismo trazo, la veta seguiría desde la punta de la rama. */ val twig = Path(); val lean = d.of(0.5f, 0.95f) * if (d.next() < 0.5f) 1 else -1
        // Cuánto hay que empezar antes del lienzo para que una veta inclinada llegue también a la esquina de abajo, y por tanto cuántas hacen falta.
        val slope = kotlin.math.tan(kotlin.math.abs(lean)); val back = if (w >= h) h / slope else w * slope; val span = (if (w >= h) w else h) + back
        val n = ((10 - 3 * size) * span / (short * 2f)).roundToInt().coerceIn(6, 220); val long = (if (w >= h) h / sin(kotlin.math.abs(lean)) else w / cos(lean)) * 1.35f
        fun run(x0: Float, y0: Float, turn: Float, most: Int, to: List<Path>, branch: Boolean) { var x = x0; var y = y0; var a = turn; to.forEach { it.moveTo(x, y) }
            repeat(most) { a += d.of(-0.42f, 0.42f); a += (turn - a) * 0.22f; x += cos(a) * step; y += sin(a) * step; to.forEach { it.lineTo(x, y) }; if (branch && d.next() < 0.07f) run(x, y, a + d.of(0.4f, 0.9f) * (if (d.next() < 0.5f) 1 else -1), d.of(6f, 26f).toInt(), listOf(twig), false); if (x < -short * 0.3f && cos(turn) < 0 || x > w + short * 0.3f && cos(turn) > 0) return } }
        repeat(n) { i -> val at = (i + d.of(0.25f, 0.75f)) / n * span; val turn = lean + d.of(-0.06f, 0.06f)
            val (x, y) = if (w >= h) at - back to (if (lean > 0) -step else h + step) else -step to (if (lean > 0) at - back else at)
            run(x, y, turn, (long / step).toInt(), if (i % 3 == 0) listOf(soft, mid, main) else if (i % 3 == 1) listOf(mid, thin) else listOf(thin), true) }
        return listOf(Part(soft, 0.10f, short * 0.075f), Part(mid, 0.14f, short * 0.022f), Part(main, 0.7f, short * 0.0055f), Part(thin, 0.5f, short * 0.0026f), Part(twig, 0.4f, short * 0.002f))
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
        /** El grano en el que cae el punto, de [cells] por lado, que también casa por los bordes: en [out], lo lejos que está de su orilla y su tono. */
        fun grains(x: Int, y: Int, cells: Int, out: FloatArray) {
            val f = (x + 0.5f) * cells / SIDE; val g = (y + 0.5f) * cells / SIDE; val i = f.toInt(); val j = g.toInt(); var a = 9f; var b = 9f
            for (q in j - 1..j + 1) for (p in i - 1..i + 1) { val u = p.mod(cells); val v = q.mod(cells); val dx = p + n(u, v, 21) - f; val dy = q + n(u, v, 22) - g; val d = sqrt(dx * dx + dy * dy); if (d < a) { b = a; a = d; out[1] = n(u, v, 23) } else if (d < b) b = d }
            out[0] = b - a
        }
        val at = FloatArray(2)
        val levels = Array(12) { ArrayList<Float>() }
        for (y in 0 until SIDE) for (x in 0 until SIDE) {
            val a = when (m) {
                DesignMotif.PAPER -> 0.5f * cloud(x, y, 8) * cloud(x, y, 40) + 0.35f * cloud(x, y, 90) * n(x, y, 1) + (if (n(x, y, 2) > 0.985f) 0.35f else 0f)
                // Hilos que pasan por encima y por debajo.
                DesignMotif.LINEN -> { val over = (x / 2 + y / 2) % 2 == 0; (if (over) 0.15f + 0.4f * n(y / 2, 0, 3) else 0.05f + 0.35f * n(x / 2, 0, 4)) + 0.15f * n(x, y, 5) }
                // Granos prensados, cada uno con su tono, y el hueco oscuro entre ellos.
                DesignMotif.CORK -> { grains(x, y, 30, at); val tone = at[1]; (if (tone > 0.88f) 0.62f else 0.08f + 0.26f * tone) + 0.34f * ((0.16f - at[0]) / 0.16f).coerceIn(0f, 1f) + 0.12f * n(x, y, 7) }
                // Sarga: el hilo claro baja en diagonal, con unas columnas más gastadas que otras.
                DesignMotif.DENIM -> { val t = (x + y).mod(4); (if (t < 2) 0.42f + 0.3f * n(x / 2, y / 2, 8) else 0.08f) * (0.7f + 0.6f * n(x, 0, 9)) + 0.1f * n(x, y, 10) }
                else -> n(x, y, 6).let { it * it * it * 0.9f }
            }
            val l = (a.coerceIn(0f, 1f) * levels.size).toInt(); if (l > 0) { levels[minOf(l, levels.size - 1)].add(x + 0.5f); levels[minOf(l, levels.size - 1)].add(y + 0.5f) }
        }
        val out = ImageBitmap(SIDE, SIDE); val canvas = Canvas(out)
        levels.forEachIndexed { l, dots -> if (dots.isNotEmpty()) canvas.drawRawPoints(PointMode.Points, dots.toFloatArray(), Paint().apply { color = Color.Black.copy(alpha = l / levels.size.toFloat()); isAntiAlias = false; strokeWidth = 1f; strokeCap = StrokeCap.Square; blendMode = BlendMode.Src }) }
        return out
    }
}
