package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Editor de fotos, bloque 1 (plan en docs/IOS_EDITOR_MULTIMEDIA_PLAN.md): la edición es una descripción, nunca se toca el original.
 * Aquí está el modelo (qué se ha cambiado) y las cuentas que lo convierten en un plan de dibujo ([RenderPlan]) que siguen igual el
 * motor del iPhone (Core Image) y el del ordenador. Todas las cuentas están en Kotlin común para poder probarlas.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PhotoEdit(
    /** Giros de 90° en el sentido de las agujas del reloj (0–3). */
    val turns: Int = 0,
    /** Enderezar: grados (−45…45), con zoom para que no queden esquinas vacías. */
    val straighten: Float = 0f,
    val flip: Boolean = false,
    /** Proporción del recorte: null = la de la foto; si no, «1:1», «4:5», «3:4», «16:9», «9:16»… */
    val aspect: String? = null,
    /** Zoom del recorte (1 = lo más grande posible) y su centro (0–1 dentro de lo que queda tras girar). */
    val zoom: Float = 1f,
    val cx: Float = 0.5f,
    val cy: Float = 0.5f,
    /** Pasos de exposición (−2…2), y contraste, saturación y temperatura (−1…1). */
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    /** Filtro de [PhotoFilters] y su intensidad (0–1). */
    val filter: String? = null,
    val amount: Float = 1f,
    /** Color avanzado (bloque 2). */
    val tone: PhotoTone = PhotoTone(),
    /** Nitidez, ruido y viñeta (bloque 2). */
    val detail: PhotoDetail = PhotoDetail(),
    /** Ajustes solo en una parte (bloque 2). Van con esta foto, no con su color: copiar los ajustes a otra no las lleva. */
    val zones: List<PhotoZone> = emptyList(),
    /** Perspectiva: grados que se gira la cámara (−25…25), tal como se ve la foto. Positivo ensancha lo de arriba ([tiltV]) o lo de la derecha ([tiltH]). */
    val tiltV: Float = 0f,
    val tiltH: Float = 0f,
    /** Las cuatro esquinas de una hoja o un cuadro ([PhotoSheet]); vacío, la foto entera. */
    val corners: List<Float> = emptyList(),
    /** El revelado, si la foto es RAW ([PhotoRaw]). Es de esta foto: no se lleva a otra. */
    val raw: RawLook = RawLook(),
    /** Grano, luces, texturas y marco. */
    val fx: PhotoFx = PhotoFx(),
    /** Textos, dibujos y formas encima de la foto ya recortada ([PhotoLayers]). Null si no hay. Es de esta foto: no se lleva a otra. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) @Serializable(with = PhotoLayers::class) val layers: DesignPage? = null,
    /** Lo clonado con el pincel, en orden. Es de esta foto: no se lleva a otra. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val clones: List<PhotoClone> = emptyList(),
) {
    /** Recorta los valores a sus límites (un proyecto dañado o antiguo no puede pedir algo imposible). */
    fun clamped() = copy(
        turns = ((turns % 4) + 4) % 4, straighten = ok(straighten).coerceIn(-45f, 45f), aspect = aspect?.takeIf { PhotoGeometry.ratio(it) != null },
        zoom = ok(zoom, 1f).coerceIn(1f, 5f), cx = ok(cx, 0.5f).coerceIn(0f, 1f), cy = ok(cy, 0.5f).coerceIn(0f, 1f),
        exposure = ok(exposure).coerceIn(-2f, 2f), contrast = ok(contrast).coerceIn(-1f, 1f), saturation = ok(saturation).coerceIn(-1f, 1f),
        warmth = ok(warmth).coerceIn(-1f, 1f), filter = filter?.takeIf { PhotoFilters.byId(it) != null }, amount = ok(amount, 1f).coerceIn(0f, 1f), tone = tone.clamped(), detail = detail.clamped(),
        zones = zones.take(PhotoZone.LIMIT).map { it.clamped() }, tiltV = tilt(tiltV), tiltH = tilt(tiltH), corners = PhotoSheet.clean(corners), raw = raw.clamped(), fx = fx.clamped(), layers = PhotoLayers.clean(layers), clones = if (clones.isEmpty()) clones else clones.take(PhotoClone.LIMIT).map { it.clamped() }.filter { it.acts },
    )

    /** NaN no se deja recortar: vale lo de siempre. */
    private fun ok(v: Float, or: Float = 0f) = if (v.isNaN()) or else v

    /** Un cero negativo no es otro ajuste. */
    private fun tilt(v: Float) = ok(v).coerceIn(-PhotoTilt.MAX, PhotoTilt.MAX) + 0f
    /** Se coloca con perspectiva. */
    val tilted: Boolean get() = tiltV != 0f || tiltH != 0f || corners.isNotEmpty()

    val isOriginal: Boolean get() = clamped() == PhotoEdit()

    /** Un cuarto de vuelta de lo que se ve; el trozo elegido con el recorte gira con la foto. */
    fun turned(right: Boolean): PhotoEdit =
        if (right) copy(turns = turns + 1, cx = 1 - cy, cy = cx, tiltV = -tiltH, tiltH = tiltV).clamped() else copy(turns = turns - 1, cx = cy, cy = 1 - cx, tiltV = tiltH, tiltH = -tiltV).clamped()

    /** Espejo de izquierda a derecha de lo que se ve (también con la foto girada o enderezada). */
    fun mirrored(): PhotoEdit = copy(flip = !flip, turns = -turns, straighten = -straighten, cx = 1 - cx, tiltH = -tiltH).clamped()

    /** Lo mismo sin color, y al revés: para empezar de cero solo una parte. */
    fun withoutColor() = copy(exposure = 0f, contrast = 0f, saturation = 0f, warmth = 0f, tone = PhotoTone(), raw = RawLook())
    fun withoutShape() = PhotoEdit(exposure = exposure, contrast = contrast, saturation = saturation, warmth = warmth, filter = filter, amount = amount, tone = tone, detail = detail, zones = zones, raw = raw, fx = fx, layers = layers, clones = clones)
    /** Lo que se puede llevar a otra foto: el color, el filtro y los efectos, sin el recorte, las zonas ni las capas. */
    fun look() = withoutShape().copy(zones = emptyList(), raw = RawLook(), layers = null, clones = emptyList())
    /** Lo que se puede poner a un vídeo: solo el color y el filtro. Null si no cambia nada. */
    fun paint(): PhotoEdit? = look().copy(detail = PhotoDetail(), fx = PhotoFx(), amount = if (filter == null) 1f else amount).clamped().takeIf { it != PhotoEdit() }
    /** Esta misma foto, con su recorte, sus zonas y sus capas, y el color, el filtro y los efectos de [l]. */
    fun wearing(l: PhotoEdit) = l.clamped().copy(turns = turns, straighten = straighten, flip = flip, aspect = aspect, zoom = zoom, cx = cx, cy = cy, zones = zones, tiltV = tiltV, tiltH = tiltH, corners = corners, raw = raw, layers = layers, clones = clones)
    /** Tiene partes transparentes: se enseña sobre cuadros y se exporta en PNG. */
    val clears: Boolean get() = seenZones.any { it.clears }
    /** Las zonas que se notan. Con otra foto puesta en lugar de la entera, lo de antes queda tapado. */
    val seenZones: List<PhotoZone> get() = zones.drop(cover.coerceAtLeast(0)).filter { it.acts }
    /** Qué zona tapa la foto entera con otra: las anteriores no se notan. −1, ninguna. */
    val cover: Int get() = zones.indexOfLast { it.covers }
    /** Solo el recorte y los giros: el «antes» de una vista ampliada enseña el mismo trozo. */
    fun onlyShape() = PhotoEdit(turns, straighten, flip, aspect, zoom, cx, cy, tiltV = tiltV, tiltH = tiltH, corners = corners)
}

/** Marco de la foto ya girada ([fw]×[fh]) y trozo que se queda ([cw]×[ch], con su esquina), en píxeles de la foto. */
data class CropFrame(val fw: Double, val fh: Double, val cw: Double, val ch: Double, val left: Double, val top: Double)

/**
 * Plan de dibujo: matriz afín (de un punto de la foto, origen arriba a la izquierda, a uno del resultado), tamaño del resultado y
 * matriz de color 4×5 por filas (R, G, B, A; cuatro factores y el desplazamiento, valores de 0 a 1). [tone]: lo que se hace después de
 * la matriz, con sus colores ya recortados entre 0 y 1. [zones] y [detail]: lo último, en este orden, sobre los píxeles del
 * resultado. [photos]: las fotos de las zonas que llevan una, en su orden. [p] y [q], con perspectiva: lo que da la matriz se divide por
 * [r] + p·x + q·y, que en el centro del resultado vale 1. [fx]: grano, luces, texturas y marco, encima de todo. [raw]: cómo se revela, si el archivo que se dibuja es RAW.
 * [clones]: lo clonado, lo primero de todo sobre el dibujo.
 * [ink]: las capas, ya a la medida de este dibujo; van después de todo, también de lo transparente.
 */
data class RenderPlan(val a: Double, val b: Double, val c: Double, val d: Double, val tx: Double, val ty: Double, val width: Int, val height: Int, val color: FloatArray, val tone: ToneMap? = null, val detail: DetailMap? = null, val zones: ZoneMap? = null, val photos: List<PhotoUnder> = emptyList(), val p: Double = 0.0, val q: Double = 0.0, val r: Double = 1.0, val raw: RawLook = RawLook(), val fx: FxMap? = null, val ink: List<InkPart>? = null, val clones: CloneMap? = null) {
    /** Lo que se hace píxel a píxel con el dibujo ya hecho. */
    val passes: List<PixelPass> get() = listOfNotNull(zones, detail, fx)
    /** Lo mismo, con las fotos de [photos] ya dibujadas, y al final lo transparente para el archivo [out]: solo un PNG lo guarda. */
    fun passes(out: String, multiplied: Boolean, pics: List<PixelRows>, copies: List<PixelRows> = emptyList()): List<PixelPass> { val z = zones?.with(pics); return listOfNotNull(clones?.pass(this, copies), z, detail, fx, z?.cut(png(out), multiplied)) }

    /** La foto desplazada, una vez por cada distancia clonada. */
    val copies: List<CloneShot> get() = clones?.shots(this).orEmpty()

    companion object {
        fun png(out: String) = out.endsWith(".png")
        const val NO_PATCH = "No se puede leer un relleno de «Borrar». Deshaz ese paso o pulsa «Recuperar todo lo borrado»."
        const val NO_PHOTO = "No se puede leer la foto puesta en una zona. Quítala o elige otra."
    }

    /** Lo último: las capas. Aparte de [passes] porque necesita leer lo transparente. */
    fun inked(multiplied: Boolean): PixelPass? = ink?.let { InkPass(it, multiplied) }

    /** Solo la ventana de [w] × [h] que empieza en [x], [y], sin reducir. Las capas ([ink]) se piden aparte para esa ventana. */
    fun window(x: Int, y: Int, w: Int, h: Int) = copy(a = a - x * p, b = b - y * p, c = c - x * q, d = d - y * q, tx = tx - x * r, ty = ty - y * r, width = w, height = h, detail = detail?.window(x, y), zones = zones?.window(x, y), fx = fx?.window(x, y), photos = photos.map { it.window(x, y, w, h) }, ink = null)

    /** x' = a·x + c·y + tx; y' = b·x + d·y + ty (el mismo orden que CGAffineTransform y AffineTransform de Java). */
    fun map(x: Double, y: Double) = depth(x, y).let { Pair((a * x + c * y + tx) / it, (b * x + d * y + ty) / it) }
    /** Sin perspectiva, siempre 1. Por debajo de 0 está detrás de la cámara. */
    fun depth(x: Double, y: Double) = r + p * x + q * y
    val flat: Boolean get() = p == 0.0 && q == 0.0
    internal val lens: Lens get() = Lens(doubleArrayOf(a, c, tx, b, d, ty, p, q, r))
    /** Lo que más se amplía la foto en alguna esquina de este dibujo: con perspectiva no es igual en todas partes. */
    val sharpest: Double get() { val l = lens; val i = l.inverse(); return listOf(0 to 0, width to 0, 0 to height, width to height).maxOf { (x, y) -> i.map(x.toDouble(), y.toDouble()).let { (u, v) -> l.grows(u, v).second } } }

    /** La misma matriz, sin perspectiva, con el origen abajo a la izquierda (Core Image), para una foto de alto [srcH]. */
    fun bottomLeft(srcH: Int): RenderPlan {
        // F_out ∘ M ∘ F_in, con F(y) = H − y.
        return copy(b = -b, c = -c, tx = tx + c * srcH, ty = height - (ty + d * srcH))
    }
}

/** Trozo de una imagen, en píxeles. */
data class PhotoWindow(val x: Int, val y: Int, val w: Int, val h: Int)

object PhotoGeometry {
    /** Lo que se dibuja de más alrededor de la vista al 100 %: la nitidez y el ruido miran los píxeles vecinos, también los de fuera. */
    const val AROUND = 64

    /** Dónde empieza lo que se ve de una imagen de [all] píxeles en un hueco de [room], mirando a [c]. Si cabe entera, centrada (negativo). */
    fun corner(c: Float, all: Int, room: Int): Int = if (all <= room) -(room - all) / 2 else (c * all - room / 2f).roundToInt().coerceIn(0, all - room)
    /** El punto que se mira tras avanzar [by] píxeles, sin salirse. */
    fun look(c: Float, by: Float, all: Int, room: Int): Float = (room / 2f / all).let { m -> if (m >= 0.5f) 0.5f else (c.coerceIn(m, 1 - m) + by / all).coerceIn(m, 1 - m) }
    /** Lo que hay que dibujar para llenar ese hueco, con su margen; [more], lo que pida un desenfoque ([ZoneMap.reach]). */
    fun around(x: Int, y: Int, w: Int, h: Int, allW: Int, allH: Int, more: Int = 0): PhotoWindow {
        val m = AROUND + more; val l = max(0, x - m); val t = max(0, y - m); return PhotoWindow(l, t, min(allW, x + w + m) - l, min(allH, y + h + m) - t)
    }

    val aspects = listOf("1:1", "4:5", "3:4", "2:3", "16:9", "9:16")

    fun ratio(a: String): Double? {
        val (w, h) = a.split(':').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return null
        // También lo que no es un número o sale tan alargado que no se puede dibujar: puede venir de un archivo de fuera.
        return if (w > 0 && h > 0) (w / h).takeIf { it in 0.001..1000.0 } else null
    }

    /** Zoom mínimo para que una foto de w×h girada [deg] grados cubra todo su marco. */
    fun cover(w: Double, h: Double, deg: Double): Double {
        val r = abs(deg) * PI / 180
        val c = cos(r); val s = sin(r)
        return max(c + s * h / w, c + s * w / h)
    }

    /** Recorte: el rectángulo más grande de esa proporción dentro del marco, dividido por el zoom y llevado a su sitio. */
    fun frame(w: Int, h: Int, e0: PhotoEdit): CropFrame {
        val e = e0.clamped()
        val odd = e.turns % 2 == 1
        val (bw, bh) = if (e.corners.isEmpty()) w.toDouble() to h.toDouble() else PhotoSheet.of(e.corners, w, h).let { it.w to it.h }
        val fw = if (odd) bh else bw
        val fh = if (odd) bw else bh
        val r = e.aspect?.let { ratio(it) } ?: (fw / fh)
        var cw = fw; var ch = fw / r
        if (ch > fh) { ch = fh; cw = fh * r }
        cw /= e.zoom; ch /= e.zoom
        return CropFrame(fw, fh, cw, ch, ((fw - cw) * e.cx).coerceIn(0.0, fw - cw), ((fh - ch) * e.cy).coerceIn(0.0, fh - ch))
    }

    /** Arrastrar la foto [dx], [dy] (partes del ancho y del alto que se ven): lo que se ve sigue al dedo hasta el borde. */
    fun moved(w: Int, h: Int, e: PhotoEdit, dx: Float, dy: Float): PhotoEdit {
        val f = frame(w, h, e)
        fun go(c: Float, d: Float, crop: Double, room: Double) = if (room < 0.5) c else (c - d * (crop / room)).toFloat()
        return e.copy(cx = go(e.cx, dx, f.cw, f.fw - f.cw), cy = go(e.cy, dy, f.ch, f.fh - f.ch)).clamped()
    }

    /**
     * Plan para una foto de [w]×[h] (ya orientada) con [e], reducido para que el lado mayor no pase de [maxSide] (0 = sin límite).
     * [whole]: lado mayor de la foto de verdad, si [w]×[h] es una copia reducida.
     * Orden: cuatro esquinas → voltear → girar 90° → perspectiva → enderezar → recortar → reducir.
     */
    fun plan(w: Int, h: Int, e0: PhotoEdit, maxSide: Int = 0, whole: Int = max(w, h)): RenderPlan {
        val e = e0.clamped()
        val (fw, fh, cw, ch, left, top) = frame(w, h, e)
        val k = if (maxSide > 0) min(1.0, maxSide / max(cw, ch)) else 1.0
        val outW = max(1, (cw * k).roundToInt()); val outH = max(1, (ch * k).roundToInt())
        if (e.tilted) {
            var l = if (e.corners.isEmpty()) Lens.move(-w / 2.0, -h / 2.0) else PhotoSheet.of(e.corners, w, h).let { Lens.move(-it.w / 2, -it.h / 2) * it.lens }; if (e.flip) l = Lens.mirror * l
            // Los cuartos de vuelta, exactos: sin los restos de un coseno.
            repeat(e.turns) { l = Lens(doubleArrayOf(0.0, -1.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)) * l }
            l = Lens.scale(k) * Lens.move(fw / 2 - left, fh / 2 - top) * PhotoTilt.fill(fw, fh, e.tiltV.toDouble(), e.tiltH.toDouble(), e.straighten.toDouble()) * l
            // El centro de lo que se ve queda siempre delante de la cámara; una esquina de la foto, no.
            val one = l.inverse().map(outW / 2.0, outH / 2.0).let { (x, y) -> l.w(x, y) }; val m = DoubleArray(9) { l.m[it] / one }; val n = Lens(m)
            val size = n.inverse().map(outW / 2.0, outH / 2.0).let { (x, y) -> n.grows(x, y).first }
            return RenderPlan(m[0], m[3], m[1], m[4], m[2], m[5], outW, outH, PhotoColor.first(e), ToneMap.of(e), DetailMap.of(e, size * max(w, h) / whole, outW, outH), ZoneMap.of(e, w, h, m[0], m[3], m[1], m[4], m[2], m[5], m[6], m[7], m[8], size), under(e, outW, outH), m[6], m[7], m[8], e.raw, FxMap.of(e, outW, outH), clones = CloneMap.of(e, w, h))
        }
        val s = cover(fw, fh, e.straighten.toDouble())
        val th = (e.turns * 90.0 + e.straighten) * PI / 180
        val co = cos(th); val si = sin(th)
        // M = K · T(−left, −top) · T(fw/2, fh/2) · R(th) · S(s) · Flip · T(−w/2, −h/2)
        val fx = if (e.flip) -1.0 else 1.0
        // Parte lineal: K · R · S · Flip
        val a = k * co * s * fx; val b = k * si * s * fx
        val c = k * -si * s; val d = k * co * s
        // Desplazamiento: K · (R·S·Flip·(−w/2, −h/2) + (fw/2 − left, fh/2 − top))
        val px = -w / 2.0; val py = -h / 2.0
        val tx = k * (co * s * fx * px - si * s * py + fw / 2 - left)
        val ty = k * (si * s * fx * px + co * s * py + fh / 2 - top)
        // Que las cuentas no dejen −0.0 ni restos ínfimos que cambien un píxel.
        fun z(v: Double) = if (abs(v) < 1e-9) 0.0 else v
        return RenderPlan(z(a), z(b), z(c), z(d), z(tx), z(ty), outW, outH, PhotoColor.first(e), ToneMap.of(e), DetailMap.of(e, k * s * max(w, h) / whole, outW, outH), ZoneMap.of(e, w, h, a, b, c, d, tx, ty), under(e, outW, outH), raw = e.raw, fx = FxMap.of(e, outW, outH), clones = CloneMap.of(e, w, h))
    }
    private fun under(e: PhotoEdit, w: Int, h: Int) = e.seenZones.mapNotNull { z -> z.photo?.let { PhotoUnder(it, w, h, 0, 0, w, h) } }
}

object PhotoColor {
    val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)

    /** Producto de matrices de color 4×5 (primero [m], después [n]). */
    fun then(m: FloatArray, n: FloatArray): FloatArray {
        val out = FloatArray(20)
        for (i in 0 until 4) {
            for (j in 0 until 4) out[i * 5 + j] = (0 until 4).sumOf { k -> (n[i * 5 + k] * m[k * 5 + j]).toDouble() }.toFloat()
            out[i * 5 + 4] = n[i * 5 + 4] + (0 until 4).sumOf { k -> (n[i * 5 + k] * m[k * 5 + 4]).toDouble() }.toFloat()
        }
        return out
    }

    fun mix(a: FloatArray, b: FloatArray, t: Float) = FloatArray(20) { a[it] + (b[it] - a[it]) * t }

    private fun scale(r: Float, g: Float, b: Float, off: Float = 0f) = floatArrayOf(r, 0f, 0f, 0f, off, 0f, g, 0f, 0f, off, 0f, 0f, b, 0f, off, 0f, 0f, 0f, 1f, 0f)

    /** Saturación con luminancia Rec. 709 (s = 0: gris, 1: igual, 2: doble). */
    fun saturation(s: Float): FloatArray {
        val lr = 0.2126f; val lg = 0.7152f; val lb = 0.0722f
        val i = 1 - s
        return floatArrayOf(
            lr * i + s, lg * i, lb * i, 0f, 0f,
            lr * i, lg * i + s, lb * i, 0f, 0f,
            lr * i, lg * i, lb * i + s, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /** La matriz con la que empieza el motor: toda la edición, o todo menos el filtro si detrás va un [ToneMap], que ya lo lleva. */
    fun first(e: PhotoEdit) = matrix(if (ToneMap.of(e) == null) e else e.copy(filter = null))

    /** Exposición, contraste, saturación, temperatura, tinte y filtro con su intensidad en una sola matriz. */
    fun matrix(e: PhotoEdit): FloatArray {
        val gain = pow2(e.exposure)
        var m = scale(gain, gain, gain)
        val c = 1 + e.contrast * 0.6f
        m = then(m, scale(c, c, c, 0.5f * (1 - c)))
        m = then(m, saturation(1 + e.saturation))
        m = then(m, scale(1 + 0.12f * e.warmth, 1f, 1 - 0.12f * e.warmth))
        if (e.tone.tint != 0f) m = then(m, scale(1 + 0.06f * e.tone.tint, 1 - 0.08f * e.tone.tint, 1 + 0.06f * e.tone.tint))
        e.filter?.let(PhotoFilters::byId)?.let { f -> m = then(m, mix(identity, f.matrix, e.amount)) }
        return m
    }

    private fun pow2(x: Float): Float = kotlin.math.exp(x * kotlin.math.ln(2f))

    /** Aplica la matriz a un color (0–1), recortando al final: lo que hace cada motor por píxel. */
    fun apply(m: FloatArray, r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        fun row(i: Int) = (m[i * 5] * r + m[i * 5 + 1] * g + m[i * 5 + 2] * b + m[i * 5 + 3] + m[i * 5 + 4]).coerceIn(0f, 1f)
        return Triple(row(0), row(1), row(2))
    }
}

enum class FilterGroup(val label: String) { NATURAL("Naturales"), CINE("Cine"), RETRO("Retro"), MONO("Blanco y negro"), DUO("Dos colores") }

/** Filtro propio: una matriz de color con nombre y, si hace falta, curvas y tintes ([tone]), que van después. Sin LUT ni preajustes de terceros. */
data class PhotoFilter(val id: String, val name: String, val matrix: FloatArray, val group: FilterGroup = FilterGroup.NATURAL, val tone: PhotoTone = PhotoTone())

object PhotoFilters {
    /** Los de antes de la versión 2 del formato ([PhotoProjects.VERSION]). */
    internal val first = setOf("calido", "frio", "vivo", "suave", "byn", "byn-contraste", "sepia", "mate")
    private fun m(vararg v: Float) = floatArrayOf(*v)
    /** Lo oscuro pasa a [dark] y lo claro a [light], con los intermedios mezclados. */
    private fun duo(dark: Long, light: Long) = FloatArray(20).also { o -> for (i in 0..2) { val a = ((dark shr (16 - 8 * i)) and 255) / 255f; val b = ((light shr (16 - 8 * i)) and 255) / 255f; o[i * 5] = 0.2126f * (b - a); o[i * 5 + 1] = 0.7152f * (b - a); o[i * 5 + 2] = 0.0722f * (b - a); o[i * 5 + 4] = a }; o[18] = 1f }
    val all: List<PhotoFilter> = listOf(
        PhotoFilter("calido", "Cálido", m(1.08f, 0.02f, 0f, 0f, 0.02f, 0f, 1.02f, 0f, 0f, 0.01f, 0f, 0f, 0.88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("frio", "Frío", m(0.9f, 0f, 0f, 0f, 0f, 0f, 1.0f, 0.03f, 0f, 0.01f, 0f, 0.02f, 1.1f, 0f, 0.02f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("vivo", "Vivo", PhotoColor.then(PhotoColor.saturation(1.35f), m(1.06f, 0f, 0f, 0f, -0.03f, 0f, 1.06f, 0f, 0f, -0.03f, 0f, 0f, 1.06f, 0f, -0.03f, 0f, 0f, 0f, 1f, 0f))),
        PhotoFilter("suave", "Suave", PhotoColor.then(PhotoColor.saturation(0.85f), m(0.86f, 0f, 0f, 0f, 0.08f, 0f, 0.86f, 0f, 0f, 0.08f, 0f, 0f, 0.86f, 0f, 0.09f, 0f, 0f, 0f, 1f, 0f))),
        PhotoFilter("byn", "Blanco y negro", PhotoColor.saturation(0f), FilterGroup.MONO),
        PhotoFilter("byn-contraste", "B/N con contraste", PhotoColor.then(PhotoColor.saturation(0f), m(1.3f, 0f, 0f, 0f, -0.15f, 0f, 1.3f, 0f, 0f, -0.15f, 0f, 0f, 1.3f, 0f, -0.15f, 0f, 0f, 0f, 1f, 0f)), FilterGroup.MONO),
        PhotoFilter("sepia", "Sepia", m(0.393f, 0.769f, 0.189f, 0f, 0f, 0.349f, 0.686f, 0.168f, 0f, 0f, 0.272f, 0.534f, 0.131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f), FilterGroup.RETRO),
        PhotoFilter("mate", "Mate", m(0.82f, 0.04f, 0.02f, 0f, 0.1f, 0.03f, 0.82f, 0.03f, 0f, 0.1f, 0.02f, 0.04f, 0.8f, 0f, 0.12f, 0f, 0f, 0f, 1f, 0f), FilterGroup.RETRO),
        // Con curvas y tintes (27-dic).
        PhotoFilter("retrato", "Retrato", m(1.03f, 0.01f, 0f, 0f, 0.015f, 0f, 1.01f, 0f, 0f, 0.01f, 0f, 0f, 0.98f, 0f, 0.01f, 0f, 0f, 0f, 1f, 0f), tone = PhotoTone(shadows = 0.35f, highlights = -0.25f, bands = mapOf(HueBand.RED to BandShift(0.1f, -0.12f, 0.1f), HueBand.ORANGE to BandShift(0f, -0.08f, 0.18f)))),
        PhotoFilter("comida", "Comida", PhotoColor.then(PhotoColor.saturation(1.12f), m(1.06f, 0f, 0f, 0f, 0.01f, 0f, 1.03f, 0f, 0f, 0.01f, 0f, 0f, 0.95f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)), tone = PhotoTone(vibrance = 0.4f, curve = CurveStart.SOFT.points, bands = mapOf(HueBand.GREEN to BandShift(-0.15f, 0.2f, 0f), HueBand.RED to BandShift(0f, 0.15f, 0f)))),
        PhotoFilter("bosque", "Bosque", PhotoColor.saturation(0.9f), tone = PhotoTone(curve = CurveStart.SOFT.points, bands = mapOf(HueBand.YELLOW to BandShift(0.5f, -0.15f, -0.1f), HueBand.GREEN to BandShift(0.25f, -0.2f, -0.3f)), inShadows = ToneTint(165f, 0.35f))),
        PhotoFilter("playa", "Playa", PhotoColor.saturation(1.08f), tone = PhotoTone(whites = 0.3f, shadows = 0.4f, vibrance = 0.35f, bands = mapOf(HueBand.BLUE to BandShift(-0.45f, 0.15f, 0.2f), HueBand.AQUA to BandShift(-0.1f, 0.3f, 0.2f)), inLights = ToneTint(45f, 0.2f))),
        PhotoFilter("atardecer", "Atardecer", m(1.1f, 0.03f, 0f, 0f, 0.02f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0.86f, 0f, 0.02f, 0f, 0f, 0f, 1f, 0f), tone = PhotoTone(vibrance = 0.3f, inShadows = ToneTint(285f, 0.45f), inLights = ToneTint(32f, 0.55f))),
        PhotoFilter("cine", "Cine", PhotoColor.saturation(0.95f), FilterGroup.CINE, PhotoTone(curve = CurveStart.SOFT.points, inShadows = ToneTint(190f, 0.55f), inLights = ToneTint(32f, 0.4f))),
        PhotoFilter("cine-noche", "Noche azul", PhotoColor.then(PhotoColor.saturation(0.75f), m(0.86f, 0f, 0f, 0f, 0f, 0f, 0.95f, 0f, 0f, 0f, 0f, 0f, 1.08f, 0f, 0.015f, 0f, 0f, 0f, 1f, 0f)), FilterGroup.CINE, PhotoTone(highlights = -0.4f, curve = CurveStart.SOFT.points, inShadows = ToneTint(222f, 0.6f))),
        PhotoFilter("neon", "Neón", PhotoColor.saturation(1.25f), FilterGroup.CINE, PhotoTone(curve = CurveStart.STRONG.points, bands = mapOf(HueBand.RED to BandShift(-0.6f, 0.2f, 0f), HueBand.BLUE to BandShift(-0.2f, 0.4f, 0.1f)), inShadows = ToneTint(265f, 0.8f), inLights = ToneTint(185f, 0.4f))),
        PhotoFilter("desierto", "Desierto", PhotoColor.then(PhotoColor.saturation(0.7f), m(1.08f, 0.03f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0.82f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)), FilterGroup.CINE, PhotoTone(curve = CurveStart.STRONG.points, inLights = ToneTint(42f, 0.35f))),
        PhotoFilter("pelicula", "Película", PhotoColor.saturation(0.92f), FilterGroup.RETRO, PhotoTone(curve = CurveStart.FADED.points, inShadows = ToneTint(150f, 0.3f), inLights = ToneTint(40f, 0.3f))),
        PhotoFilter("setenta", "Años 70", PhotoColor.then(PhotoColor.saturation(0.85f), m(1.06f, 0.05f, 0f, 0f, 0.03f, 0.02f, 0.97f, 0f, 0f, 0.02f, 0f, 0.05f, 0.7f, 0f, 0.05f, 0f, 0f, 0f, 1f, 0f)), FilterGroup.RETRO, PhotoTone(curve = CurveStart.FADED.points, inShadows = ToneTint(15f, 0.35f))),
        PhotoFilter("ochenta", "Años 80", PhotoColor.saturation(1.1f), FilterGroup.RETRO, PhotoTone(curve = CurveStart.FADED.points, inShadows = ToneTint(275f, 0.6f), inLights = ToneTint(335f, 0.35f))),
        PhotoFilter("pastel", "Pastel", PhotoColor.then(PhotoColor.saturation(0.8f), m(0.78f, 0f, 0f, 0f, 0.2f, 0f, 0.78f, 0f, 0f, 0.19f, 0f, 0f, 0.78f, 0f, 0.21f, 0f, 0f, 0f, 1f, 0f)), FilterGroup.RETRO, PhotoTone(vibrance = 0.4f, inLights = ToneTint(330f, 0.2f))),
        PhotoFilter("noir", "Cine negro", PhotoColor.then(floatArrayOf(0.45f, 0.45f, 0.1f, 0f, 0f, 0.45f, 0.45f, 0.1f, 0f, 0f, 0.45f, 0.45f, 0.1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f), PhotoColor.identity), FilterGroup.MONO, PhotoTone(blacks = -0.6f, curve = CurveStart.STRONG.points)),
        PhotoFilter("plata", "Plata", PhotoColor.saturation(0f), FilterGroup.MONO, PhotoTone(curve = CurveStart.FADED.points, inShadows = ToneTint(215f, 0.25f), inLights = ToneTint(45f, 0.12f))),
        PhotoFilter("cianotipo", "Cianotipo", duo(0xFF0A2A55, 0xFFF2F6F2), FilterGroup.DUO), PhotoFilter("fuego", "Fuego", duo(0xFF3B0A45, 0xFFFFC24A), FilterGroup.DUO), PhotoFilter("menta", "Menta", duo(0xFF14403C, 0xFFD9FBE4), FilterGroup.DUO), PhotoFilter("uva", "Uva", duo(0xFF2B1370, 0xFFFFB3D1), FilterGroup.DUO),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }
}

/**
 * Deshacer y rehacer: la lista de estados y en cuál se está. Un cambio nuevo borra lo que se podía rehacer. Se guarda con el proyecto,
 * así que sobrevive a cerrar la app. Como mucho [MAX] estados (se olvidan los más antiguos).
 */
@Serializable(with = HistorySerializer::class)
data class EditHistory(val states: List<PhotoEdit> = listOf(PhotoEdit()), val at: Int = 0) {
    val current: PhotoEdit get() = states.getOrNull(at) ?: PhotoEdit()
    val canUndo: Boolean get() = at > 0
    val canRedo: Boolean get() = at < states.size - 1

    fun push(e: PhotoEdit): EditHistory {
        val next = e.clamped()
        if (next == current) return this
        val kept = states.take(at + 1) + next
        var trimmed = kept.takeLast(MAX)
        while (trimmed.size > DesignHistory.LEAST && trimmed.sumOf { it.layers?.weight ?: 0 } > DesignHistory.HEAVY) trimmed = trimmed.drop(1)
        return EditHistory(trimmed, trimmed.size - 1)
    }

    /** Las fotos puestas en zonas o como capas que usa algún paso. */
    /** Las capas de cada paso que las lleve. */
    internal val pages: List<DesignPage> get() = states.mapNotNull { it.layers }
    val photos: Set<String> get() = states.flatMapTo(mutableSetOf()) { e -> e.zones.mapNotNull { it.photo?.file } + e.clones.mapNotNull { it.patch?.file } + e.layers?.items.orEmpty().flatMap { listOfNotNull(it.file, it.cut) } }

    fun undo() = if (canUndo) copy(at = at - 1) else this
    fun redo() = if (canRedo) copy(at = at + 1) else this

    /** Un historial leído de disco que no cuadra se arregla sin perder los estados. */
    fun sane(): EditHistory = if (states.isEmpty()) EditHistory() else copy(at = at.coerceIn(0, states.size - 1))

    companion object { const val MAX = 100 }
}
