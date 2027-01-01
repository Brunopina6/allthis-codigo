package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Fotomontaje, bloque M4: clonar con pincel. Donde se pinta se ve la misma foto, desplazada: no se crea ningún archivo y la vista previa y
// lo exportado salen de la misma cuenta. Va sobre la foto sin recortar ni girar, con su color, y antes de las zonas y de las capas.

/** Lo pintado copiando desde la misma distancia: en cada sitio se ve lo que hay [dx] anchos a la derecha y [dy] altos más abajo en la foto original. */
@Serializable
data class PhotoClone(val dx: Float, val dy: Float, val strokes: List<ZoneStroke> = emptyList(), /** Solo en el archivo, como en [PhotoZone.marks]. */ val marks: List<Int> = emptyList(), /** Algo borrado: donde se pintó se ve esta imagen en vez de la foto desplazada. */ val patch: PhotoPatch? = null) {
    fun clamped(): PhotoClone { fun ok(v: Float) = if (v.isNaN()) 0f else v.coerceIn(-1f, 1f) + 0f
        return PhotoClone(if (patch == null) ok(dx) else 0f, if (patch == null) ok(dy) else 0f, strokes.take(ZoneStroke.LIMIT).map { it.clamped() }.filter { it.count > 0 }, patch = patch) }
    /** Cambia algo de la foto. */
    val acts: Boolean get() = (if (patch != null) patch.safe else far(dx, dy)) && strokes.any { !it.erase }

    companion object {
        /** Distancias por foto: cada una es otro dibujo de la foto al exportar. */
        const val LIMIT = 20
        /** Copiar de un sitio casi igual no se notaría. */
        fun far(dx: Float, dy: Float) = abs(dx) >= 0.002f || abs(dy) >= 0.002f
    }
}

/** La copia [file] de la carpeta del proyecto, con el hueco ya relleno: va sobre el trozo de la foto original que empieza en ([x], [y]) y mide [w] × [h], en partes de cada lado. */
@Serializable
data class PhotoPatch(val file: String, val fileW: Int, val fileH: Int, val x: Float, val y: Float, val w: Float, val h: Float) {
    val safe: Boolean get() = ZonePhoto(file, fileW, fileH).safe && listOf(x, y, w, h).all { it in 0f..1f } && w > 0 && h > 0
}

/** Con [l] pintado desde esa distancia. Null si no cabe. */
fun PhotoEdit.cloning(dx: Float, dy: Float, l: List<ZoneStroke>): PhotoEdit? {
    val c = clones.lastOrNull()
    return if (c != null && c.patch == null && c.dx == dx && c.dy == dy && c.strokes.size + l.size <= ZoneStroke.LIMIT) copy(clones = clones.dropLast(1) + c.copy(strokes = c.strokes + l))
    else if (clones.size < PhotoClone.LIMIT) copy(clones = clones + PhotoClone(dx, dy, l)) else null
}

/** Por donde pasa [l] vuelve a verse la foto. Null si en algún sitio no cabe. */
fun PhotoEdit.restoring(l: List<ZoneStroke>, w: Int, h: Int, /** Solo lo borrado, o solo lo clonado. */ fills: Boolean = false): PhotoEdit? { val at = CloneMask.box(l, w, h) ?: return this
    val erase = l.map { if (it.erase) it else it.copy(erase = true) }
    return copy(clones = clones.map { c -> if ((c.patch != null) != fills || CloneMask.box(c.strokes.filter { !it.erase }, w, h)?.meets(at) != true) c else if (c.strokes.size + l.size > ZoneStroke.LIMIT) return null else c.copy(strokes = c.strokes + erase) })
}

/** Lo que queda después de recuperar sobre [was]: sin los trazos que no han borrado nada ni las distancias borradas del todo. */
fun PhotoEdit.settled(was: PhotoEdit, w: Int, h: Int): PhotoEdit { val old = was.clamped().clones
    return copy(clones = clones.mapIndexedNotNull { n, c -> if (c.strokes.none { it.erase }) return@mapIndexedNotNull c
        val m = CloneMask.of(c, w, h); val o = old.getOrNull(n)?.takeIf { it.dx == c.dx && it.dy == c.dy && it.patch == c.patch && it != c && CloneMask.of(it, w, h, keep = false).same(m) }; (o ?: c).takeIf { m.seen } })
}

/** Hay algo que copiar para [l] en una foto de [w] × [h]: el origen no cae todo fuera. El grosor va en partes del lado mayor; los puntos, de cada lado. */
fun copies(dx: Float, dy: Float, l: List<ZoneStroke>, w: Int, h: Int): Boolean { val long = max(w, h).toFloat()
    return l.any { s -> val rx = s.size * long / w; val ry = s.size * long / h; (0 until s.count).any { val x = s.points[it * 2] / ZoneStroke.UNIT.toFloat() + dx; val y = s.points[it * 2 + 1] / ZoneStroke.UNIT.toFloat() + dy; x > -rx && y > -ry && x < 1 + rx && y < 1 + ry } }
}

/** De dónde sale lo que se ve en ([x], [y]), en partes de la foto original: si ahí ya se ha clonado, del sitio del que se copió. Si lo último ahí es algo borrado, de ahí mismo: se copia el relleno. */
fun PhotoEdit.origin(x: Float, y: Float, w: Int, h: Int): Pair<Float, Float> { val long = max(w, h).toDouble()
    val c = clones.lastOrNull { it.acts && CloneMask.of(it, w, h).at(x * w / long, y * h / long) > (if (it.patch != null) 0.05f else 0.5f) && x + it.dx in 0f..1f && y + it.dy in 0f..1f } ?: return x to y
    return x + c.dx to y + c.dy
}

/** Lo que se ha pintado para un [PhotoClone]: como [BrushMask], pero solo el trozo que ocupa. */
internal class CloneMask private constructor(private val w: Int, private val h: Int, private val b: Box, private val v: FloatArray) {
    /** Un rectángulo de cuadros, sin contar [e] ni [f]. */
    class Box(val l: Int, val t: Int, val e: Int, val f: Int) { fun meets(o: Box) = l < o.e && o.l < e && t < o.f && o.t < f }

    private fun cell(x: Int, y: Int) = if (x < b.l || x >= b.e || y < b.t || y >= b.f) 0f else v[(y - b.t) * (b.e - b.l) + x - b.l]
    /** En partes del lado mayor, igual que [BrushMask.at]. */
    fun at(u: Double, t: Double): Float {
        val x = (u * BrushMask.SIDE - 0.5).coerceIn(0.0, w - 1.0); val y = (t * BrushMask.SIDE - 0.5).coerceIn(0.0, h - 1.0); val x0 = min(x.toInt(), max(0, w - 2)); val y0 = min(y.toInt(), max(0, h - 2))
        if (x0 + 1 < b.l || x0 >= b.e || y0 + 1 < b.t || y0 >= b.f) return 0f
        val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1); val fx = (x - x0).toFloat(); val fy = (y - y0).toFloat(); val p = cell(x0, y0); val q = cell(x0, y1)
        return (p + (cell(x1, y0) - p) * fx) * (1 - fy) + (q + (cell(x1, y1) - q) * fx) * fy
    }
    /** Qué bloques de [BLOCK] × [BLOCK] cuadros del trozo llevan algo: entre dos sitios pintados lejos no hay nada que mirar. */
    private val busy by lazy { val n = (b.e - b.l + BLOCK - 1) / BLOCK; BooleanArray(n * ((b.f - b.t + BLOCK - 1) / BLOCK)).also { o -> val bw = b.e - b.l; for (i in v.indices) if (v[i] != 0f) o[i / bw / BLOCK * n + i % bw / BLOCK] = true } }
    /** [at] da cero en todo el segmento entre los dos puntos (en partes del lado mayor). Si dice que no, puede que también. */
    fun empty(u0: Double, t0: Double, u1: Double, t1: Double): Boolean {
        fun cell(p: Double, n: Int) = (p * BrushMask.SIDE - 0.5).coerceIn(0.0, n - 1.0).toInt()
        // Un cuadro de más a cada lado: [at] mezcla con el vecino.
        val x0 = max(cell(min(u0, u1), w) - 1, b.l) - b.l; val x1 = min(cell(max(u0, u1), w) + 2, b.e - 1) - b.l; val y0 = max(cell(min(t0, t1), h) - 1, b.t) - b.t; val y1 = min(cell(max(t0, t1), h) + 2, b.f - 1) - b.t
        if (x1 < x0 || y1 < y0) return true
        val n = (b.e - b.l + BLOCK - 1) / BLOCK; for (y in y0 / BLOCK..y1 / BLOCK) for (x in x0 / BLOCK..x1 / BLOCK) if (busy[y * n + x]) return false
        return true
    }
    /** Con los mismos trazos pintados, borrar no ha cambiado nada. */
    fun same(o: CloneMask) = v.contentEquals(o.v)
    /** Queda algo a la vista. */
    val seen: Boolean get() = v.any { it > 0.01f }
    /** Dónde puede haber algo, en partes del lado mayor: izquierda, arriba, derecha y abajo. */
    val reach: DoubleArray get() = doubleArrayOf(b.l - 1.0, b.t - 1.0, b.e + 1.0, b.f + 1.0).also { for (i in it.indices) it[i] /= BrushMask.SIDE }

    companion object {
        private const val BLOCK = 16
        private class Kept(val w: Int, val h: Int, val strokes: List<ZoneStroke>, val mask: CloneMask) { fun of(w: Int, h: Int, l: List<ZoneStroke>) = this.w == w && this.h == h && strokes == l }
        /** Las últimas, la más reciente delante, y lo que hay debajo del último trazo de cada una: al pintar solo se añade ese. Aparte de las de las zonas, para no echarlas. Se cambian las listas enteras: se pueden leer desde otro hilo. */
        @kotlin.concurrent.Volatile private var recent: List<Kept> = emptyList()
        @kotlin.concurrent.Volatile private var under: List<Kept> = emptyList()
        /** El trazo que se está pintando. Al recuperar es el mismo para todas las distancias que toca. */
        @kotlin.concurrent.Volatile private var line: BrushMask.Companion.Near? = null
        fun forget() { recent = emptyList(); under = emptyList(); line = null }
        /** Lo que hay guardado, en bytes. */
        internal val weight: Long get() = (recent + under).sumOf { it.mask.v.size * 4L }
        /** Cuadros guardados: caben todas las distancias de una foto aunque cada una la ocupe entera. Con menos, cada dibujo las echaría y las volvería a pintar. */
        private const val KEEP = PhotoClone.LIMIT * BrushMask.SIDE * BrushMask.SIDE
        /** Las primeras que caben en [cells] cuadros, y siempre una. */
        private fun List<Kept>.fit(cells: Int): List<Kept> { var sum = 0L; return take(PhotoClone.LIMIT).filterIndexed { n, k -> sum += k.mask.v.size; n == 0 || sum <= cells } }

        private fun sides(srcW: Int, srcH: Int): Pair<Int, Int> { val long = max(srcW, srcH).toFloat(); return max(1, (srcW / long * BrushMask.SIDE).roundToInt()) to max(1, (srcH / long * BrushMask.SIDE).roundToInt()) }
        /** Lo que ocupan unos trazos. Null si nada cae en la foto. */
        fun box(l: List<ZoneStroke>, srcW: Int, srcH: Int): Box? { val (w, h) = sides(srcW, srcH); var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (s in l) { val r = s.size * BrushMask.SIDE + 2; for (i in 0 until s.count) { val x = s.points[i * 2] / ZoneStroke.UNIT.toFloat() * w; val y = s.points[i * 2 + 1] / ZoneStroke.UNIT.toFloat() * h; x0 = min(x0, x - r); y0 = min(y0, y - r); x1 = max(x1, x + r); y1 = max(y1, y + r) } }
            if (x1 < x0) return null
            val b = Box(floor(x0).toInt().coerceIn(0, w), floor(y0).toInt().coerceIn(0, h), ceil(x1).toInt().coerceIn(0, w), ceil(y1).toInt().coerceIn(0, h)); return b.takeIf { it.e > it.l && it.f > it.t }
        }
        /** Sin [keep] no se guarda: es para mirarla una vez, sin echar las que se están usando. */
        fun of(c: PhotoClone, srcW: Int, srcH: Int, keep: Boolean = true): CloneMask {
            recent.firstOrNull { it.of(srcW, srcH, c.strokes) }?.let { k -> recent = listOf(k) + recent.filter { it !== k }; return k.mask }
            val all = BrushMask.joined(c.strokes); val n = all.size; val (w, h) = sides(srcW, srcH); val ready = under.firstOrNull { it.of(srcW, srcH, all) }?.mask
            /** [from], con los trazos de [l] desde el [at]. */
            fun paint(l: List<ZoneStroke>, from: CloneMask?, at: Int, live: Boolean): CloneMask { val b = box(l.filter { !it.erase }, srcW, srcH) ?: Box(0, 0, 0, 0); val bw = b.e - b.l; val v = FloatArray(bw * (b.f - b.t))
                if (from != null) for (y in from.b.t until from.b.f) { val fw = from.b.e - from.b.l; from.v.copyInto(v, (y - b.t) * bw + from.b.l - b.l, (y - from.b.t) * fw, (y - from.b.t + 1) * fw) }
                for (i in at until l.size) { val m = BrushMask.near(l[i], w, h, if (live) line else null); if (live) line = m; BrushMask.paint(v, l[i], m, b.l, b.t, bw, b.f - b.t) }
                return CloneMask(w, h, b, v) }
            if (!keep) return ready ?: paint(all, null, 0, false)
            if (ready != null) { recent = (listOf(Kept(srcW, srcH, c.strokes, ready)) + recent).fit(KEEP); return ready }
            val before = all.take(max(0, n - 1))
            val base = if (n < 2) null else (under.firstOrNull { it.of(srcW, srcH, before) } ?: Kept(srcW, srcH, before, recent.firstOrNull { it.of(srcW, srcH, before) }?.mask ?: paint(before, null, 0, false))).also { k -> under = (listOf(k) + under.filter { it !== k }).fit(4_000_000) }
            val k = Kept(srcW, srcH, c.strokes, paint(all, base?.mask, max(0, n - 1), true))
            // El mismo trazo a medias, con menos puntos, ya no sirve.
            fun stale(o: Kept): Boolean { val l = c.strokes; if (o.w != srcW || o.h != srcH || o.strokes.size > l.size || o.strokes.isEmpty() || l.isEmpty()) return false; val m = o.strokes.size - 1; val a = o.strokes[m]; val z = l[m]
                return o.strokes.subList(0, m) == l.subList(0, m) && a.size == z.size && a.soft == z.soft && a.erase == z.erase && a.points.size < z.points.size && z.points.subList(0, a.points.size) == a.points }
            recent = (listOf(k) + recent.filter { !stale(it) }).fit(KEEP); return k.mask
        }
    }
}

/** Un dibujo de la foto desplazada, [plan], y el trozo de él que hace falta: el resto no hay por qué dibujarlo. */
class CloneShot(val plan: RenderPlan, val left: Int, val top: Int, val right: Int, val bottom: Int, /** De dónde se lee, si no es la misma foto. */ val path: String? = null)

/** Lo clonado sobre un dibujo concreto. [clones]: los que se notan, de una foto de [srcW] × [srcH] píxeles. */
class CloneMap private constructor(private val clones: List<PhotoClone>, private val srcW: Int, private val srcH: Int, /** La carpeta de los rellenos. */ private val dir: String = "") {
    fun inside(dir: String) = CloneMap(clones, srcW, srcH, dir)
    // A píxeles enteros: a medio píxel, la textura copiada saldría algo borrosa.
    private fun right(c: PhotoClone) = (c.dx * srcW).roundToInt().toDouble()
    private fun down(c: PhotoClone) = (c.dy * srcH).roundToInt().toDouble()
    /** Las columnas y filas del resultado que puede tocar [k]. Si algo queda detrás de la cámara, todas. */
    private fun area(d: Draw, of: RenderPlan): IntArray { val lens = of.lens; val long = max(srcW, srcH).toDouble(); val w = of.width; val h = of.height; var (l, t, e, f) = d.mask.reach
        // De un relleno que se copia, solo lo que cae en lo pintado.
        d.over?.reach?.let { o -> l = max(l, o[0] - d.dx / long); t = max(t, o[1] - d.dy / long); e = min(e, o[2] - d.dx / long); f = min(f, o[3] - d.dy / long) }
         val q = listOf(l to t, e to t, e to f, l to f).map { (x, y) -> x * long to y * long }
        if (q.any { (x, y) -> lens.w(x, y) < 0.02 }) return intArrayOf(0, 0, w, h)
        fun lo(v: Double, most: Int) = floor(v - 1).coerceIn(0.0, most.toDouble()).toInt()
        fun hi(v: Double, most: Int) = ceil(v + 1).coerceIn(0.0, most.toDouble()).toInt()
        val p = q.map { (x, y) -> lens.map(x, y) }; return intArrayOf(lo(p.minOf { it.first }, w), lo(p.minOf { it.second }, h), hi(p.maxOf { it.first }, w), hi(p.maxOf { it.second }, h))
    }
    /** Lo que se dibuja encima, en orden: la foto corrida [dx], [dy] píxeles, o el relleno [patch] igual de corrido, donde está pintado [mask]. [over]: no va por su cuenta, sino sobre el dibujo sin [over] que tiene delante, donde está ese relleno en el sitio del que se copia. */
    private class Draw(val mask: CloneMask, val dx: Double, val dy: Double, val patch: PhotoPatch? = null, val over: CloneMask? = null)
    /** Una vez por dibujo, aunque se miren dos veces. Lo copiado de un sitio ya borrado sale borrado, como se ve: si no, volvería lo que se quitó. */
    private val draws by lazy { val masks = clones.map { CloneMask.of(it, srcW, srcH) }; val long = max(srcW, srcH); clones.flatMapIndexed { n, c -> val x = right(c); val y = down(c)
        listOf(Draw(masks[n], x, y, c.patch)) + if (c.patch != null) emptyList() else (0 until n).mapNotNull { i -> val f = clones[i].patch ?: return@mapNotNull null; val a = masks[n].reach; val b = masks[i].reach
            if (a[0] + x / long >= b[2] || a[2] + x / long <= b[0] || a[1] + y / long >= b[3] || a[3] + y / long <= b[1]) null else Draw(masks[n], x, y, f, masks[i]) } } }

    /** Un dibujo por cada uno de [draws], con su color y sin nada encima. */
    fun shots(of: RenderPlan): List<CloneShot> = draws.map { d -> val a = area(d, of); val x = d.dx; val y = d.dy
        val far = of.copy(tx = of.tx - of.a * x - of.c * y, ty = of.ty - of.b * x - of.d * y, r = of.r - of.p * x - of.q * y, detail = null, zones = null, photos = emptyList(), fx = null, ink = null, clones = null)
        val f = d.patch ?: return@map CloneShot(far, a[0], a[1], a[2], a[3]); val kx = f.w.toDouble() * srcW / f.fileW; val ky = f.h.toDouble() * srcH / f.fileH; val px = f.x.toDouble() * srcW; val py = f.y.toDouble() * srcH
        CloneShot(far.copy(a = far.a * kx, b = far.b * kx, c = far.c * ky, d = far.d * ky, tx = far.tx + far.a * px + far.c * py, ty = far.ty + far.b * px + far.d * py, p = far.p * kx, q = far.q * ky, r = far.r + far.p * px + far.q * py, raw = RawLook()), a[0], a[1], a[2], a[3], "$dir/${f.file}") }

    /** [pics]: los dibujos de [shots], en su orden; de cada uno solo se lee su trozo. */
    fun pass(of: RenderPlan, pics: List<PixelRows>): PixelPass = object : PixelPass {
        override fun run(w: Int, h: Int, read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit) {
            val m = of.lens.inverse().m; val long = max(srcW, srcH).toDouble(); val row = IntArray(w); val areas = draws.map { area(it, of) }
            // Hasta dónde llegan los rellenos de cada uno, y una fila para él y para cada relleno.
            val lasts = draws.indices.map { n -> var i = n; while (i + 1 < draws.size && draws[i + 1].over != null) i++; i }; val lines = Array(draws.indices.maxOf { lasts[it] - it } + 1) { IntArray(w) }
            for (y in 0 until h) { var open = false
                for (n in draws.indices) { if (draws[n].over != null) continue; val a = areas[n]; if (y < a[1] || y >= a[3]) continue; val c = draws[n]; val dx = c.dx; val dy = c.dy; val k = c.mask; val last = lasts[n]; var drawn = false
                    var until = a[0]; var x = a[0] - 1
                    while (++x < a[2]) {
                        // De tramo en tramo: una fila del resultado es una recta en la foto, también con perspectiva si no pasa por detrás de la cámara.
                        if (x == until) { until = min(x + RUN, a[2]); val t = y + 0.5; val p = x + 0.5; val e = until - 0.5; val z0 = m[6] * p + m[7] * t + m[8]; val z1 = m[6] * e + m[7] * t + m[8]
                            if (z0 > 0 && z1 > 0 && k.empty((m[0] * p + m[1] * t + m[2]) / z0 / long, (m[3] * p + m[4] * t + m[5]) / z0 / long, (m[0] * e + m[1] * t + m[2]) / z1 / long, (m[3] * e + m[4] * t + m[5]) / z1 / long)) { x = until - 1; continue } }
                        val px = x + 0.5; val py = y + 0.5; val z = m[6] * px + m[7] * py + m[8]; val sx = (m[0] * px + m[1] * py + m[2]) / z; val sy = (m[3] * px + m[4] * py + m[5]) / z
                        // Fuera de la foto no hay nada que copiar: ahí se queda lo que había.
                        if (sx + dx < 0 || sy + dy < 0 || sx + dx > srcW || sy + dy > srcH) continue
                        var q = k.at(sx / long, sy / long); if (q <= 0f) continue
                        // Lo borrado se tapa entero aunque el pincel acabe suave: asomaría lo que se quería quitar. Alrededor, el relleno es la misma foto.
                        if (c.patch != null) q = min(1f, q * SOLID)
                        if (!open) { read(y, row); open = true }; if (!drawn) { for (i in n..last) if (y >= areas[i][1] && y < areas[i][3]) pics[i].row(y, lines[i - n]); drawn = true }
                        // Primero, lo que se ve en el sitio del que se copia, con lo borrado ya tapado; y eso, de una vez, con la fuerza del pincel. En dos veces asomaría con un pincel suave.
                        var g = lines[0][x]; for (i in n + 1..last) { val r = areas[i]; if (x < r[0] || x >= r[2] || y < r[1] || y >= r[3]) continue; val s = min(1f, draws[i].over!!.at((sx + dx) / long, (sy + dy) / long) * SOLID); if (s > 0f) g = mixed(g, lines[i - n][x], s) }
                        row[x] = mixed(row[x], g, q)
                    } }
                if (open) write(y, row) }
        }
    }

    companion object {
        private const val RUN = 32
        private const val SOLID = 10f
        /** De [o] a [g], opaco. */
        private fun mixed(o: Int, g: Int, q: Float): Int { val r = (o shr 16) and 255; val v = (o shr 8) and 255; val b = o and 255
            return (0xFF shl 24) or ((r + (((g shr 16) and 255) - r) * q + 0.5f).toInt() shl 16) or ((v + (((g shr 8) and 255) - v) * q + 0.5f).toInt() shl 8) or (b + ((g and 255) - b) * q + 0.5f).toInt() }
        /** Null si no hay nada que se note: tampoco si otra foto la tapa entera. */
        fun of(e: PhotoEdit, w: Int, h: Int): CloneMap? = if (e.cover >= 0) null else e.clones.filter { it.acts }.takeIf { it.isNotEmpty() }?.let { CloneMap(it, w, h) }
    }
}
