package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Editor de fotos, bloque 2d: ajustes solo en una parte de la foto. Las zonas van ancladas a la foto (no al recorte): girarla o
// recortarla después no las mueve de sitio. La cuenta está aquí y la siguen igual el iPhone y el ordenador.

/** Algo que se hace sobre los píxeles ya dibujados, fila a fila. Se puede leer varias veces; cada fila, antes de escribirla. [read] y [write] pueden ir sobre la misma memoria. */
interface PixelPass { fun run(w: Int, h: Int, read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit) }

@Serializable
enum class ZoneKind(val label: String) {
    OVAL("Óvalo"), FADE("Degradado"), BRUSH("Pincel"), SUBJECT("Sujeto"), PERSON("Persona"), OBJECT("Objeto");
    /** La busca el iPhone; luego se corrige pintando. */
    val found get() = this == SUBJECT || this == PERSON || this == OBJECT
    /** Se pinta con el dedo. */
    val painted get() = this == BRUSH || found
}

@Serializable
data class PhotoZone(
    val kind: ZoneKind = ZoneKind.OVAL,
    /** El centro, en partes del ancho y del alto de la foto entera. */
    val x: Float = 0.5f, val y: Float = 0.5f,
    /** Medio ancho y medio alto del óvalo, en partes del lado mayor. En el degradado, [w] es la mitad de lo que ocupa el paso. */
    val w: Float = 0.25f, val h: Float = 0.25f,
    /** Grados, en el sentido de las agujas del reloj sobre la foto. El degradado actúa entero hacia arriba. */
    val angle: Float = 0f,
    /** Lo suave que es el borde del óvalo, de 0 a 1. */
    val soft: Float = 0.5f,
    val invert: Boolean = false,
    /** Lo que se cambia dentro, con las mismas medidas que en la foto entera. */
    val exposure: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f, val warmth: Float = 0f, val highlights: Float = 0f, val shadows: Float = 0f,
    /** De 0 a 1. */
    val blur: Float = 0f,
    /** Un color liso (0xFFRRGGBB) en lugar de lo que hay, o [CLEAR]: transparente. Entonces lo demás no se nota, pero se guarda por si se quita. */
    val fill: Long? = null,
    /** Lo pintado con el pincel, en orden. */
    val strokes: List<ZoneStroke> = emptyList(),
    /** Solo en el archivo: qué trazos lleva (los pone y los quita [HistorySerializer]). */
    val marks: List<Int> = emptyList(),
    /** Lo que encontró el iPhone; los trazos lo corrigen. En el archivo va aparte, y aquí solo su número. */
    val area: ZoneArea? = null,
    val areaAt: Int = -1,
    /** Otra foto en lugar de lo que hay; los mandos actúan sobre ella. */
    val photo: ZonePhoto? = null,
) {
    fun clamped(): PhotoZone {
        fun ok(v: Float, lo: Float, hi: Float, or: Float) = if (v.isNaN()) or else v.coerceIn(lo, hi)
        // Un pincel solo tiene trazos: su sitio es el de ellos.
        if (kind.painted) return PhotoZone(kind, invert = invert, area = area.takeIf { kind.found }, strokes = strokes.take(ZoneStroke.LIMIT).map { it.clamped() }.filter { it.count > 0 }).colored(this)
        val oval = kind == ZoneKind.OVAL
        val turn = if (angle.isNaN() || angle.isInfinite()) 0f else ((((angle + 180) % 360) + 360) % 360 - 180).let { if (it == -180f) 180f else it }
        // Lo que un degradado no usa queda siempre igual: dos zonas que se ven igual tienen que ser iguales.
        return PhotoZone(kind, ok(x, 0f, 1f, 0.5f), ok(y, 0f, 1f, 0.5f), ok(w, MIN, MAX, 0.25f), if (oval) ok(h, MIN, MAX, 0.25f) else 0.25f, turn, if (oval) ok(soft, 0f, 1f, 0.5f) else 0.5f, invert).colored(this)
    }

    private fun colored(z: PhotoZone): PhotoZone {
        fun ok(v: Float, m: Float = 1f) = if (v.isNaN()) 0f else v.coerceIn(-m, m)
        return copy(exposure = ok(z.exposure, 2f), contrast = ok(z.contrast), saturation = ok(z.saturation), warmth = ok(z.warmth), highlights = ok(z.highlights), shadows = ok(z.shadows), blur = ok(z.blur).coerceAtLeast(0f), photo = z.photo?.clamped(), fill = z.fill?.takeIf { z.photo == null }?.let { if (it == CLEAR) it else (it and 0xFFFFFF) or 0xFF000000 })
    }

    /** Solo su color, como una edición de la foto entera. */
    internal fun color() = PhotoEdit(exposure = exposure, contrast = contrast, saturation = saturation, warmth = warmth, tone = PhotoTone(highlights = highlights, shadows = shadows))
    val blurs: Boolean get() = blur > 0f && fill == null
    /** Pone otra cosa, en vez de cambiar lo que hay. */
    val replaces: Boolean get() = fill != null || photo != null
    /** Cambia del todo lo que hay en un lado de lo encontrado: al otro se le limpia el borde. */
    val cleans: Boolean get() = replaces && kind.found
    /** Mira lo que hay alrededor de cada píxel. */
    internal val spread: Float get() = max(if (cleans) BlurGrid.EDGE else 0f, if (blurs) blur else 0f)
    /** Otra foto en lugar de la foto entera; lo pintado recupera la de antes. */
    val ground: Boolean get() = kind == ZoneKind.BRUSH && invert && photo != null
    /** Lo mismo, sin nada recuperado de la de antes: la tapa del todo. */
    val covers: Boolean get() = ground && strokes.isEmpty()
    /** Deja ver lo que haya detrás de la foto. */
    val clears: Boolean get() = fill == CLEAR
    /** Tiene algún mando puesto. */
    val changes: Boolean get() = replaces || blur > 0f || color() != PhotoEdit()
    /** Cambia algo de la foto. */
    val acts: Boolean get() = changes && (if (kind.found) area?.readable == true else kind != ZoneKind.BRUSH || invert || strokes.isNotEmpty())

    companion object {
        const val MIN = 0.02f; const val MAX = 1.5f
        const val CLEAR = 0L
        /** Zonas por foto: cada una es otra pasada por todos los píxeles. */
        const val LIMIT = 8
    }
}

/** Las zonas sobre un dibujo concreto: [a]…[ty], con [p], [q] y [r], es la matriz que lleva de la foto ([srcW] × [srcH]) al resultado, como en [RenderPlan]. [size]: lo que amplía, en su centro. */
class ZoneMap private constructor(private val zones: List<PhotoZone>, private val srcW: Int, private val srcH: Int, private val a: Double, private val b: Double, private val c: Double, private val d: Double, private val tx: Double, private val ty: Double, private val ox: Int = 0, private val oy: Int = 0, private val pics: List<PixelRows> = emptyList(), private val p: Double = 0.0, private val q: Double = 0.0, private val r: Double = 1.0, private val size: Double = sqrt(abs(a * d - b * c))) : PixelPass {
    fun window(x: Int, y: Int) = ZoneMap(zones, srcW, srcH, a - x * p, b - y * p, c - x * q, d - y * q, tx - x * r, ty - y * r, ox + x, oy + y, pics, p, q, r, size)
    /** [pics]: las fotos de las zonas que llevan una, dibujadas para este mismo trozo. */
    fun with(pics: List<PixelRows>) = ZoneMap(zones, srcW, srcH, a, b, c, d, tx, ty, ox, oy, pics, p, q, r, size)
    /** El lado mayor de la foto entera, en píxeles del resultado. */
    private val long = max(srcW, srcH) * size
    /** Con perspectiva, del resultado a la foto: cada píxel se calcula aparte. */
    private val back = if (p == 0.0 && q == 0.0) null else Lens(doubleArrayOf(a, c, tx, b, d, ty, p, q, r)).inverse()
    /** Lo que hay que dibujar alrededor de un trozo para que salga igual que en la imagen entera. */
    val reach: Int get() = zones.sumOf { BlurGrid.reach(it.spread, long) }

    /** Una zona lista para usar. A lo largo de una fila, el sitio dentro de la zona avanza siempre lo mismo. */
    private inner class Worker(n: Int) {
        private val z = zones[n]; private val side = sides[n]
        val pic: PixelRows? = if (z.photo == null) null else pics[zones.take(n).count { it.photo != null }]; private var line = IntArray(0)
        private val m = PhotoColor.matrix(z.color())
        /** Luces y sombras: la misma curva en los tres canales, medida de antemano. */
        private val curve = ToneMap.of(z.color())?.let { t -> val o = FloatArray(3); FloatArray(STEPS + 1) { val v = it / STEPS.toFloat(); t.apply(v, v, v, o); o[0] } }
        private val mask = if (z.kind == ZoneKind.BRUSH || z.kind.found && z.strokes.isNotEmpty()) BrushMask.of(z.strokes, srcW, srcH, brushes) else null
        private val area = z.area?.takeIf { z.kind.found }
        /** Por dónde ha pasado el dedo, pintando o borrando: ahí lo encontrado deja sitio a lo pintado. */
        private val over = if (area == null || mask == null) null else if (z.strokes.none { it.erase }) mask else BrushMask.of(z.strokes.map { if (it.erase) it.copy(erase = false) else it }, srcW, srcH, brushes)
        /** Lo pintado y lo encontrado se miden desde la esquina de la foto. */
        private val x0 = if (z.kind.painted) 0f else z.x; private val y0 = if (z.kind.painted) 0f else z.y; private val ax = max(srcW, srcH) / srcW.toDouble(); private val ay = max(srcW, srcH) / srcH.toDouble()
        private fun drawn(u: Double, v: Double): Float { val k = area?.at(u * ax, v * ay) ?: return mask!!.at(u, v); return if (mask == null || over == null) k else k * (1 - over.at(u, v)) + mask.at(u, v) }
        private val co = cos(z.angle * PI / 180); private val si = sin(z.angle * PI / 180); private val long = max(srcW, srcH).toDouble(); private val det = a * d - b * c
        private fun tone(v: Float): Float { val l = curve ?: return v; val f = v * STEPS; val i = f.toInt().coerceIn(0, STEPS - 1); return l[i] + (l[i + 1] - l[i]) * (f - i) }

        private val fill = z.fill?.takeIf { !z.clears }?.let { c -> floatArrayOf(((c shr 16) and 255) / 255f, ((c shr 8) and 255) / 255f, (c and 255) / 255f) }
        /** Sin cambios de color. */
        private val plain = z.color() == PhotoEdit()

        /** Los mandos de la zona, sobre un color. */
        private fun look(c: FloatArray) { val cr = c[0]; val cg = c[1]; val cb = c[2]; for (n in 0..2) c[n] = tone((m[n * 5] * cr + m[n * 5 + 1] * cg + m[n * 5 + 2] * cb + m[n * 5 + 4]).coerceIn(0f, 1f)) }
        /** Una fila de su foto. */
        fun shot(y: Int, w: Int): IntArray { if (line.size != w) line = IntArray(w); pic!!.row(y, line); return line }

        /** Cuánto actúa en cada píxel de la fila [y]. */
        fun weights(y: Int, w: Int, k: FloatArray) {
            if (back != null) {
                for (x in 0 until w) {
                    val (sx, sy) = back.map(x + 0.5, y + 0.5); val dx = (sx - x0 * srcW) / long; val dy = (sy - y0 * srcH) / long; val u = co * dx + si * dy; val v = -si * dx + co * dy
                    k[x] = if (!z.kind.painted) weight(z, u, v) else drawn(u, v).let { if (z.invert) 1 - it else it }
                }
                return
            }
            // El centro del primer píxel, llevado a la foto y de ahí a los ejes de la zona.
            val vx = 0.5 - tx; val vy = y + 0.5 - ty
            val dx = ((d * vx - c * vy) / det - x0 * srcW) / long; val dy = ((-b * vx + a * vy) / det - y0 * srcH) / long; val sx = d / det / long; val sy = -b / det / long
            var u = co * dx + si * dy; var v = -si * dx + co * dy; val du = co * sx + si * sy; val dv = -si * sx + co * sy
            for (x in 0 until w) { k[x] = if (!z.kind.painted) weight(z, u, v) else drawn(u, v).let { if (z.invert) 1 - it else it }; u += du; v += dv }
        }

        /** De lo opaco que había ([a]), lo que queda a la vista fuera de esta zona. Con la misma forma que la que quitó, los bordes casan justos y no se cuentan dos veces. */
        private fun left(a: Float, k: Float) = when (side) { 0 -> a * (1 - k); 1 -> min(a, 1 - k); else -> max(0f, a - k) }
        /** Lo que queda de opaco en [al] después de esta zona: quitar resta y poner un color encima vuelve a tapar. */
        fun cover(w: Int, k: FloatArray, al: FloatArray) { if (z.replaces) for (x in 0 until w) al[x] = left(al[x], k[x]).let { if (z.clears) it else min(1f, it + k[x]) } }

        /** Cambia la fila [px] donde la zona actúa. [soft]: lo de alrededor, si desenfoca; [edge], si hay que limpiar el borde. [al]: lo opaco que han dejado las de antes, si alguna ha quitado algo. */
        fun row(y: Int, w: Int, px: FloatArray, k: FloatArray, soft: BlurGrid?, edge: BlurGrid.Edge?, al: FloatArray?) {
            weights(y, w, k); if (edge != null) for (x in 0 until w) if (fill == null || k[x] < 1f) edge.clean(x, y, k[x], px, x * 3)
            // Otra foto, con sus propios ajustes.
            if (pic != null) {
                val row = shot(y, w); val c = FloatArray(3)
                for (x in 0 until w) if (k[x] > 0f) {
                    if (soft == null || !soft.at(x, y, c)) { val p = row[x]; c[0] = ((p shr 16) and 255) / 255f; c[1] = ((p shr 8) and 255) / 255f; c[2] = (p and 255) / 255f }
                    if (!plain) look(c); val q = if (al == null) k[x] else k[x] / (left(al[x], k[x]) + k[x]); for (n in 0..2) { val i = x * 3 + n; px[i] += (c[n] - px[i]) * q }
                }
                al?.let { cover(w, k, it) }; return
            }
            // Un color sobre algo medio transparente: lo que ya no se ve no lo mancha.
            if (al != null && fill != null) { for (x in 0 until w) if (k[x] > 0f) { val under = left(al[x], k[x]); val q = k[x] / (under + k[x]); for (n in 0..2) { val i = x * 3 + n; px[i] += (fill[n] - px[i]) * q } }; cover(w, k, al); return }
            // Quitar no cambia más colores: lo transparente se pone al final ([cut]).
            if (z.clears) { al?.let { cover(w, k, it) }; return }
            val c = FloatArray(3); var i = 0
            for (x in 0 until w) {
                val q = k[x]
                if (q > 0f) {
                    val r = px[i]; val g = px[i + 1]; val bl = px[i + 2]
                    if (fill != null) { c[0] = fill[0]; c[1] = fill[1]; c[2] = fill[2] }
                    else {
                        if (soft == null || !soft.at(x, y, c)) { c[0] = r; c[1] = g; c[2] = bl }
                        if (!plain) look(c)
                    }
                    px[i] = r + (c[0] - r) * q; px[i + 1] = g + (c[1] - g) * q; px[i + 2] = bl + (c[2] - bl) * q
                }
                i += 3
            }
        }
    }

    private val brushes = zones.sumOf { z -> if (z.kind == ZoneKind.BRUSH) 1 else if (z.kind.found && z.strokes.isNotEmpty()) 2 else 0 }
    /** Para cada zona, si tiene la misma forma que la última que quitó algo antes: 1, en el mismo lado; −1, en el contrario; 0, es otra. */
    private val sides = IntArray(zones.size) { i ->
        fun shape(z: PhotoZone) = PhotoZone(z.kind, z.x, z.y, z.w, z.h, z.angle, z.soft, strokes = z.strokes, area = z.area)
        val z = zones[i]; if (!z.replaces) 0 else zones.subList(0, i).lastOrNull { it.clears && shape(it) == shape(z) }?.let { if (it.invert == z.invert) 1 else -1 } ?: 0
    }
    /** Las zonas que quitan o tapan entre las [n] primeras; antes de quitar algo, todo es opaco. */
    private fun covers(n: Int) = (0 until n).dropWhile { !zones[it].clears }.filter { zones[it].replaces }.map { Worker(it) }
    private fun opaque(l: List<Worker>, y: Int, w: Int, k: FloatArray, al: FloatArray) { al.fill(1f); l.forEach { it.weights(y, w, k); it.cover(w, k, al) } }

    /**
     * Lo último, si alguna zona quita algo: pone lo transparente. Para un archivo que no lo admite ([keep] falso), blanco detrás.
     * [multiplied]: como lo pide Core Image, con el color ya multiplicado. Donde no queda nada tampoco queda el color: lo quitado no se
     * puede recuperar del archivo.
     */
    fun cut(keep: Boolean, multiplied: Boolean): PixelPass? = if (zones.none { it.clears }) null else object : PixelPass {
        override fun run(w: Int, h: Int, read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit) {
            val l = covers(zones.size); val row = IntArray(w); val k = FloatArray(w); val al = FloatArray(w)
            for (y in 0 until h) {
                read(y, row); opaque(l, y, w, k, al)
                for (x in 0 until w) {
                    val a = (al[x] * 255 + 0.5f).toInt(); val p = row[x]
                    fun mix(s: Int): Int { val v = (p shr s) and 255; return (if (!keep) (v * a + 255 * (255 - a) + 127) / 255 else if (multiplied) (v * a + 127) / 255 else if (a == 0) 0 else v) shl s }
                    row[x] = ((if (keep) a else 255) shl 24) or mix(16) or mix(8) or mix(0)
                }
                write(y, row)
            }
        }
    }

    override fun run(w: Int, h: Int, read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit) {
        if (zones.all { it.clears && !it.cleans }) return
        val row = IntArray(w); val px = FloatArray(w * 3); val k = FloatArray(w)
        fun load(y: Int) { read(y, row); for (x in 0 until w) { val p = row[x]; px[x * 3] = ((p shr 16) and 255) / 255f; px[x * 3 + 1] = ((p shr 8) and 255) / 255f; px[x * 3 + 2] = (p and 255) / 255f } }
        // Una detrás de otra y sin redondear entre medias. La que desenfoca o limpia un borde mira alrededor lo que han hecho las anteriores: empieza otra tanda.
        var from = 0; val hole = zones.indexOfFirst { it.clears }
        while (from < zones.size) {
            var to = from + 1; while (to < zones.size && zones[to].spread == 0f) to++
            val work = (from until to).map { Worker(it) }
            // Lo que ya es transparente solo importa a los colores y a los desenfoques que vienen después.
            val al = if (hole in 0 until to && zones.subList(minOf(hole + 1, to), to).any { it.spread > 0f || it.replaces && !it.clears }) FloatArray(w) else null; val before = if (al == null) emptyList() else covers(from)
            fun grid(blur: Float) = BlurGrid.of(blur, long, w, h, ox, oy)
            val soft = if (zones[from].blurs) grid(zones[from].blur) else null; val edge = if (zones[from].cleans) BlurGrid.Edge(grid(BlurGrid.EDGE), grid(BlurGrid.EDGE)) else null
            if (soft != null || edge != null) {
                val rest = FloatArray(w)
                for (y in 0 until h) {
                    load(y); if (al != null) opaque(before, y, w, k, al); work[0].weights(y, w, k)
                    for (x in 0 until w) { val o = al?.get(x) ?: 1f; rest[x] = (1 - k[x]) * o; k[x] *= o }
                    // El desenfoque de una foto puesta es el suyo: nada de lo que había entra en él.
                    if (soft != null && work[0].pic == null) soft.add(y, w, px, k)
                    // Para limpiar un borde hace falta el color de cada lado sin mezclar: lo mezclado cuenta todavía menos.
                    if (edge != null) { for (x in 0 until w) { rest[x] *= rest[x] * rest[x]; k[x] *= k[x] * k[x] }; edge.goes.add(y, w, px, k); edge.stays.add(y, w, px, rest) }
                    if (soft != null && work[0].pic != null) { val r = work[0].shot(y, w); rest.fill(1f); for (x in 0 until w) { val p = r[x]; px[x * 3] = ((p shr 16) and 255) / 255f; px[x * 3 + 1] = ((p shr 8) and 255) / 255f; px[x * 3 + 2] = (p and 255) / 255f }; soft.add(y, w, px, rest) }
                }
                soft?.finish(); edge?.goes?.finish(); edge?.stays?.finish()
            }
            for (y in 0 until h) {
                load(y); if (al != null) opaque(before, y, w, k, al); work.forEachIndexed { n, it -> it.row(y, w, px, k, if (n == 0) soft else null, if (n == 0) edge else null, al) }
                for (x in 0 until w) row[x] = (0xFF shl 24) or ((px[x * 3] * 255 + 0.5f).toInt() shl 16) or ((px[x * 3 + 1] * 255 + 0.5f).toInt() shl 8) or (px[x * 3 + 2] * 255 + 0.5f).toInt()
                write(y, row)
            }
            from = to
        }
    }

    companion object {
        private const val STEPS = 1024

        fun of(e: PhotoEdit, w: Int, h: Int, a: Double, b: Double, c: Double, d: Double, tx: Double, ty: Double, p: Double = 0.0, q: Double = 0.0, r: Double = 1.0, size: Double = sqrt(abs(a * d - b * c))): ZoneMap? =
            e.seenZones.takeIf { it.isNotEmpty() }?.let { ZoneMap(it, w, h, a, b, c, d, tx, ty, p = p, q = q, r = r, size = size) }

        /** Cuánto actúa [z] en un punto de sus ejes (partes del lado mayor, desde su centro), de 0 a 1. */
        fun weight(z: PhotoZone, u: Double, v: Double): Float {
            val t = when (z.kind) {
                ZoneKind.OVAL -> { val r = sqrt((u / z.w) * (u / z.w) + (v / z.h) * (v / z.h)); (1 - r) / max(0.01, z.soft.toDouble()) }
                ZoneKind.FADE -> 0.5 - v / (2 * z.w)
                else -> 0.0
            }.coerceIn(0.0, 1.0)
            val k = (t * t * (3 - 2 * t)).toFloat(); return if (z.invert) 1 - k else k
        }
    }
}

/** Las zonas tal como se ven y se tocan en la foto ya recortada y girada: los sitios van en partes de lo que se ve. */
class ZoneView(private val w: Int, private val h: Int, private val e: PhotoEdit) {
    private val p = PhotoGeometry.plan(w, h, e.copy(zones = emptyList())); private val det = p.a * p.d - p.b * p.c; private val long = max(w, h).toFloat()
    /** Con perspectiva. */
    private val lens = if (p.flat) null else p.lens; private val inverse = lens?.inverse()
    /** Lo que se amplía la foto en su centro, o en un punto de ella (en píxeles). */
    private val size = lens?.let { l -> inverse!!.map(p.width / 2.0, p.height / 2.0).let { (x, y) -> l.grows(x, y).first } } ?: sqrt(abs(det))
    private fun back(x: Double, y: Double) = Pair((p.d * x - p.c * y) / det, (-p.b * x + p.a * y) / det)

    fun toView(x: Float, y: Float): Pair<Float, Float> = p.map(x.toDouble() * w, y.toDouble() * h).let { (a, b) -> (a / p.width).toFloat() to (b / p.height).toFloat() }
    fun toPhoto(x: Float, y: Float): Pair<Float, Float> = (inverse?.let { ahead(it, x.toDouble() * p.width, y.toDouble() * p.height) } ?: back(x * p.width - p.tx, y * p.height - p.ty)).let { (a, b) -> (a / w).toFloat() to (b / h).toFloat() }

    /** Fuera de lo que se ve puede estar el horizonte: se vuelve hacia el centro lo justo para no pasarlo. */
    private fun ahead(i: Lens, x: Double, y: Double): Pair<Double, Double> {
        val cx = p.width / 2.0; val cy = p.height / 2.0; val here = i.w(cx, cy); val there = i.w(x, y) / here; if (there >= NEAR) return i.map(x, y)
        val k = (1 - NEAR) / (1 - there); return i.map(cx + (x - cx) * k, cy + (y - cy) * k)
    }

    /** Una zona nueva en medio de lo que se ve, ya con algo de luz para que se note dónde está. */
    fun start(kind: ZoneKind): PhotoZone {
        if (kind.painted) return PhotoZone(kind, exposure = 0.5f)
        val oval = kind == ZoneKind.OVAL; val (x, y) = toPhoto(0.5f, if (oval) 0.5f else 0.4f); val k = ((lens?.grows(x.toDouble() * w, y.toDouble() * h)?.first ?: size) * long).toFloat()
        val r = if (oval) 0.3f * min(p.width, p.height) / k else 0.15f * p.height / k
        val z = PhotoZone(kind, x, y, r, r, exposure = 0.5f)
        if (lens != null) return turn(z, 0f)
        val up = back(0.0, -1.0); return z.copy(angle = (atan2(up.first, -up.second) * 180 / PI).toFloat()).clamped()
    }

    /** El ancho entre el alto de lo que se ve. */
    val ratio: Float get() = p.width.toFloat() / p.height
    /** Un radio dado en partes del lado mayor, en partes del ancho de lo que se ve, en ese sitio; y un pincel de tamaño cómodo para lo que se ve. */
    fun radius(size: Float, x: Float = 0.5f, y: Float = 0.5f): Float { val k = lens?.let { l -> toPhoto(x, y).let { (a, b) -> l.grows(a.toDouble() * w, b.toDouble() * h).first } } ?: this.size; return (size * long * k / p.width).toFloat() }
    fun brush() = (0.09f * min(p.width, p.height) / (size * long)).toFloat().coerceIn(ZoneStroke.THIN, ZoneStroke.MAX)

    private val quarters = e.clamped().turns; private val lean = quarters * 90 + e.clamped().straighten
    /** El centro en la foto entera tal como se ve, ya en espejo y girada: la izquierda es la de la pantalla. Va de 0 a 1. */
    fun seen(z: PhotoZone): Pair<Float, Float> { var q = (if (e.flip) 1 - z.x else z.x) to z.y; repeat(quarters) { q = (1 - q.second) to q.first }; return q }
    /** Al revés: pone el centro donde se ve [x], [y]. */
    fun place(z: PhotoZone, x: Float, y: Float): PhotoZone { var q = x to y; repeat(quarters) { q = q.second to (1 - q.first) }; return z.copy(x = if (e.flip) 1 - q.first else q.first, y = q.second).clamped() }
    /** Con perspectiva, a cuántos grados se ve en [to] una línea que en ([x], [y]) está a [deg]. */
    private fun aim(to: Lens, x: Double, y: Double, deg: Float): Float {
        val r = deg * PI / 180; val (u, v) = to.map(x, y); val m = to.m; val sx = cos(r); val sy = sin(r); val k = if (e.flip) -to.w(x, y) else to.w(x, y)
        return (atan2(((m[3] - v * m[6]) * sx + (m[4] - v * m[7]) * sy) / k, ((m[0] - u * m[6]) * sx + (m[1] - u * m[7]) * sy) / k) * 180 / PI).toFloat()
    }
    /** El giro tal como se ve; 0 es recta en la pantalla. */
    fun seenAngle(z: PhotoZone): Float = (if (lens != null) z.copy(angle = aim(lens, z.x.toDouble() * w, z.y.toDouble() * h, z.angle)) else z.copy(angle = lean + if (e.flip) -z.angle else z.angle)).clamped().angle.let { if (abs(it) < 0.01f) 0f else if (it < -179.99f) 180f else it }
    fun turn(z: PhotoZone, seen: Float): PhotoZone = if (lens != null) lens.map(z.x.toDouble() * w, z.y.toDouble() * h).let { (x, y) -> z.copy(angle = aim(inverse!!, x, y, seen)).clamped() } else z.copy(angle = (seen - lean).let { if (e.flip) -it else it }).clamped()

    /** Su centro queda detrás de la cámara, fuera de la hoja marcada: no se ve ni hay dedo que seguir. */
    private fun behind(z: PhotoZone) = p.depth(z.x.toDouble() * w, z.y.toDouble() * h) <= NEAR
    /** Sigue al dedo: [dx], [dy], en partes de lo que se ve. El centro no sale de la foto. */
    fun move(z: PhotoZone, dx: Float, dy: Float): PhotoZone { if (lens != null) { if (behind(z)) return z; val (vx, vy) = toView(z.x, z.y); val (x, y) = toPhoto(vx + dx, vy + dy); return z.copy(x = x, y = y).clamped() }; val (x, y) = back((dx * p.width).toDouble(), (dy * p.height).toDouble()); return z.copy(x = z.x + (x / w).toFloat(), y = z.y + (y / h).toFloat()).clamped() }
    /** Dos dedos: más grande o más pequeña, y girada [deg] grados tal como se ve. */
    fun pinch(z: PhotoZone, zoom: Float, deg: Float) = if (behind(z)) z else if (lens != null) size(z, zoom).let { if (deg == 0f) it else turn(it, seenAngle(it) + deg) } else size(z, zoom).copy(angle = z.angle + if (e.flip) -deg else deg).clamped()
    /** Cambia el tamaño sin cambiar la forma, tampoco al llegar a un límite. */
    fun size(z: PhotoZone, zoom: Float): PhotoZone {
        val lo = if (z.kind == ZoneKind.OVAL) min(z.w, z.h) else z.w; val hi = if (z.kind == ZoneKind.OVAL) max(z.w, z.h) else z.w
        val k = zoom.coerceIn(PhotoZone.MIN / lo, max(PhotoZone.MIN / lo, PhotoZone.MAX / hi)); return z.copy(w = z.w * k, h = if (z.kind == ZoneKind.OVAL) z.h * k else z.h).clamped()
    }

    /** Las líneas que la enseñan. En el óvalo, donde acaba y donde ya actúa entera; en el degradado, dónde empieza, el medio y dónde acaba. */
    fun lines(z: PhotoZone): List<List<Pair<Float, Float>>> {
        val co = cos(z.angle * PI / 180); val si = sin(z.angle * PI / 180)
        /** El punto ([u], [v]). Con perspectiva, lo muy alejado puede quedar detrás de la cámara: se corta antes, yendo desde ([u0], [v0]). */
        fun at(u: Double, v: Double, u0: Double = 0.0, v0: Double = 0.0): Pair<Float, Float> {
            fun x(u: Double, v: Double) = (co * u - si * v) * long
            fun y(u: Double, v: Double) = (si * u + co * v) * long
            var x = x(u, v); var y = y(u, v)
            if (lens != null) { val x0 = x(u0, v0); val y0 = y(u0, v0)
                fun depth(x: Double, y: Double) = p.depth(z.x.toDouble() * w + x, z.y.toDouble() * h + y)
                val here = depth(x0, y0); val there = depth(x, y); if (there < NEAR && here > NEAR) { val k = (here - NEAR) / (here - there); x = x0 + (x - x0) * k; y = y0 + (y - y0) * k } }
            return toView((z.x + x / w).toFloat(), (z.y + y / h).toFloat()) }
        // Fuera de la hoja marcada puede quedar detrás de la cámara: no hay nada que enseñar.
        if (z.kind.painted || behind(z)) return emptyList()
        return if (z.kind == ZoneKind.OVAL) listOf(1.0, 1.0 - z.soft).filter { it > 0.02 }.distinct().map { r -> (0..72).map { val t = it * PI / 36; at(cos(t) * z.w * r, sin(t) * z.h * r) } }
        else listOf(-1.0, 0.0, 1.0).map { listOf(at(-FAR, it * z.w, v0 = it * z.w), at(FAR, it * z.w, v0 = it * z.w)) }
    }

    private companion object { const val FAR = 4.0; const val NEAR = 0.05 }
}

/** «Óvalo 1», «Degradado 1», «Óvalo 2»: cada clase lleva su cuenta. */
fun zoneNames(l: List<PhotoZone>) = l.mapIndexed { i, z -> if (z.ground) l.take(i + 1).count { it.ground }.let { if (it == 1) "Otra foto" else "Otra foto $it" } else "${z.kind.label} ${l.take(i + 1).count { it.kind == z.kind && !it.ground }}" }
