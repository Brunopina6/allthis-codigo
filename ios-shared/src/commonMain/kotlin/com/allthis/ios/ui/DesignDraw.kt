package com.allthis.ios.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import com.allthis.ios.data.ThingsView
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.allthis.ios.data.Art
import com.allthis.ios.data.ArtKind
import com.allthis.ios.data.ArtPath
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignAdapt
import com.allthis.ios.data.DesignAlign
import com.allthis.ios.data.DesignArc
import com.allthis.ios.data.DesignBox
import com.allthis.ios.data.DesignCode
import com.allthis.ios.data.DesignFit
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignRun
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignTrace
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ItemLight
import com.allthis.ios.data.Lens
import com.allthis.ios.data.TopMix
import com.allthis.ios.data.bent
import com.allthis.ios.data.bulge
import com.allthis.ios.data.lens
import com.allthis.ios.data.reach
import com.allthis.ios.data.shadowOffset
import com.allthis.ios.data.spread
import com.allthis.ios.data.stretch
import com.allthis.ios.data.unit
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Antes de una línea con las esquinas redondas. Compose 1.9.3 cree que un pincel sin estrenar ya las hace así, y la primera saldría en punta: con
 * una vacía en punta por medio, se lo cree cuando es verdad. Sin esto, un contorno podía verse distinto en la pantalla y en lo exportado.
 */
internal fun DrawScope.roundJoins() = drawPath(Path(), Color.Transparent, style = Stroke(1f, join = StrokeJoin.Miter))

/**
 * Dibujo de un diseño. El lienzo de la pantalla y la exportación pasan por aquí, así que salen iguales. El texto se mide siempre en
 * píxeles del diseño, sin la letra grande del iPhone ni la densidad de la pantalla, y se escala el resultado: las líneas se parten por
 * el mismo sitio a cualquier tamaño.
 */
internal object DesignDraw {
    private val plain = Density(1f, 1f)

    /** El mismo texto, solo su contorno: se reconoce por el número en negativo. */
    fun rim(i: DesignItem) = i.copy(id = -maxOf(1, i.id), color = i.edgeColor, color2 = null, runs = i.runs.map { it.copy(color = null, mark = null) })

    /** Un texto en curva se dibuja letra a letra desde dos hojas, cada una con una letra sí y otra no: así se ven enteras las que se salen de su sitio (una «f» en cursiva). La hoja va en el número, como el contorno. */
    private const val SHEET = 100_000_000
    private fun sheet(i: DesignItem, n: Int) = i.copy(id = if (i.id < 0) i.id - n * SHEET else i.id + n * SHEET)

    /** Todo lo que hay que tener medido para dibujar [i]: con su contorno y sus hojas. */
    fun sheets(i: DesignItem): List<DesignItem> = if (i.kind != DesignKind.TEXT) emptyList() else (if (i.edge > 0) listOf(i, rim(i)) else listOf(i)).flatMap { if (i.bent) listOf(it, sheet(it, 1), sheet(it, 2)) else listOf(it) }

    /** Lo que mide de largo un texto puesto en una sola línea. */
    fun length(i: DesignItem, m: TextMeasurer): Float = layout(if (i.bent) i else i.copy(bend = 1f), m).let { it.getLineRight(0) - it.getLineLeft(0) }
    /** Dónde queda, desde el centro de su caja, la mitad de la línea por la que van las letras. */
    private fun spot(i: DesignItem, m: TextMeasurer): Offset { if (i.bent) return arc(i, m).let { Offset(0f, it.at(0f).second - it.h / 2) }
        val t = layout(i, m); val x = ((0 until t.lineCount).minOf(t::getLineLeft) + (0 until t.lineCount).maxOf(t::getLineRight) - i.w) / 2
        return Offset(if (i.mirror) -x else x, if (t.lineCount == 1) t.firstBaseline - i.fontSize * 0.35f - t.size.height / 2f else 0f) }

    /** El texto [i] curvado [amount] (de −1 a 1; 0, recto) sin que sus letras se vayan de donde están. [wide]: el ancho del lienzo, que recto no debe pasar. */
    fun bowed(i: DesignItem, amount: Float, wide: Int, m: TextMeasurer): DesignItem {
        val long = length(i, m); val b = DesignArc.bend(amount, long, i.fontSize); if (b == i.bend) return i
        // Entre recto y curvo cambia lo que mide su sitio (alto o largo): el que tenía ya no le vale.
        val n = if (b != 0f && i.bent) i.copy(bend = b) else i.copy(bend = b, room = 0f, roomFont = 0f, w = if (b == 0f) minOf(long * 1.02f + 2, maxOf(wide * 0.8f, i.fontSize)) else i.w)
        val sized = if (n.bent) arc(n, m).let { n.copy(w = it.w, h = it.h) } else n.copy(h = layout(n, m).size.height.toFloat())
        val d = spot(i, m) - spot(sized, m); val r = i.rotation * PI / 180
        return sized.copy(x = i.x + (d.x * cos(r) - d.y * sin(r)).toFloat(), y = i.y + (d.x * sin(r) + d.y * cos(r)).toFloat())
    }

    private fun arc(i: DesignItem, m: TextMeasurer) = DesignArc.of(i.bend, length(i, m), i.fontSize)

    fun layout(i: DesignItem, m: TextMeasurer): TextLayoutResult { val n = if (i.bent) abs(i.id) / SHEET else 0; if (n == 0) return layout(i, m, emptyList())
        val all = i.copy(id = i.id % SHEET); return layout(all, m, TextCuts.line(layout(all, m, emptyList())).filterIndexed { k, _ -> 1 + k % 2 != n }.map { it.third }) }

    /** [hidden]: los signos que ocupan su sitio pero no se ven. */
    fun layout(i: DesignItem, m: TextMeasurer, hidden: List<IntRange>): TextLayoutResult = m.measure(
        buildAnnotatedString { append(i.text.ifEmpty { " " }.let { if (i.bent) it.replace('\n', ' ') else it }); i.runs.forEach { addStyle(style(i, it), it.from, it.to) }
            hidden.forEach { addStyle(SpanStyle(color = Color.Transparent), it.first, it.last + 1); addStringAnnotation(HIDDEN, "", it.first, it.last + 1) } },
        // La opacidad va ya en el color: cambiarla al dibujar obligaría a medir otra vez, y al exportar eso sería en otro hilo.
        // Con contorno, la opacidad se pone al conjunto: si no, se vería el contorno a través de la letra.
        TextStyle(color = ink(i, i.color), drawStyle = if (i.id < 0) Stroke(2 * i.edge * i.fontSize, join = StrokeJoin.Round) else null, fontSize = i.fontSize.sp, fontWeight = if (i.bold) FontWeight.Bold else FontWeight.Normal, fontStyle = if (i.italic) FontStyle.Italic else FontStyle.Normal, fontFamily = DesignFonts.family(i),
            letterSpacing = if (i.spacing == 0f) TextUnit.Unspecified else i.spacing.em, lineHeight = if (i.line == 0f) TextUnit.Unspecified else i.line.em,
            textAlign = when (i.align) { DesignAlign.LEFT -> TextAlign.Left; DesignAlign.CENTER -> TextAlign.Center; DesignAlign.RIGHT -> TextAlign.Right }),
        softWrap = !i.bent, maxLines = if (i.bent) 1 else Int.MAX_VALUE, constraints = if (i.bent) Constraints() else Constraints.fixedWidth(i.w.roundToInt().coerceAtLeast(1)), layoutDirection = LayoutDirection.Ltr, density = plain,
    )

    private fun ink(i: DesignItem, c: Long) = Color(c).let { if (i.edge > 0 || i.bent) it else it.copy(alpha = it.alpha * i.opacity) }
    /** Lo que cambia en unas palabras. */
    private fun style(i: DesignItem, r: DesignRun) = SpanStyle(color = r.color?.let { ink(i, it) } ?: Color.Unspecified, fontWeight = r.bold?.let { if (it) FontWeight.Bold else FontWeight.Normal }, fontStyle = r.italic?.let { if (it) FontStyle.Italic else FontStyle.Normal },
        textDecoration = if (r.line) TextDecoration.Underline else null)
    /** Marca las letras que en una media hoja no se ven: su resaltado tampoco. */
    private const val HIDDEN = "oculta"
    /** El resaltado de unas palabras. Va debajo de todo: así no tapa el contorno ni el degradado de las letras. */
    private fun DrawScope.marks(i: DesignItem, texts: (DesignItem) -> TextLayoutResult) { if (i.runs.none { it.mark != null }) return
        if (!i.bent) { val t = texts(i); val gone = t.layoutInput.text.getStringAnnotations(HIDDEN, 0, i.text.length); // El espacio con el que acaba una línea no se resalta: asomaría fuera de la caja.
            fun shown(n: Int) = gone.none { n >= it.start && n < it.end } && n < t.getLineEnd(t.getLineForOffset(n), visibleEnd = true)
            for (r in i.runs) { val c = ink(i, r.mark ?: continue); var at = r.from; while (at < r.to) { if (!shown(at)) { at++; continue }; val from = at; while (at < r.to && shown(at)) at++; drawPath(t.getPathForRange(from, at), c) } }
            return }
        along(i, texts(sheet(i, 1))) { n, l, line -> val signs = l[n].third; val r = i.runs.firstOrNull { signs.first >= it.from && signs.first < it.to && it.mark != null } ?: return@along
            // El hueco hasta la palabra siguiente también, si es del mismo trozo.
            val right = l.getOrNull(n + 1)?.takeIf { it.third.first < r.to }?.first ?: l[n].second; drawRect(ink(i, r.mark!!), Offset(l[n].first, line.first), Size(right - l[n].first, line.second - line.first)) }
    }
    /** Cada letra de un texto en curva en su sitio: [draw] recibe cuál es, todas ellas y de dónde a dónde va la línea de alto. */
    private fun DrawScope.along(i: DesignItem, t: TextLayoutResult, draw: DrawScope.(Int, List<Triple<Float, Float, IntRange>>, Pair<Float, Float>) -> Unit) {
        val l = TextCuts.line(t); val from = t.getLineLeft(0); val to = t.getLineRight(0); val arc = DesignArc.of(i.bend, to - from, i.fontSize); val line = t.firstBaseline - i.fontSize * 0.35f
        l.indices.forEach { n -> val mid = (l[n].first + l[n].second) / 2; val (x, y, turn) = arc.at(mid - (from + to) / 2); withTransform({ translate(x, y); rotate(turn, Offset.Zero); translate(-mid, -line) }) { draw(n, l, t.getLineTop(0) to t.getLineBottom(0)) } }
    }
    /** Los signos que ya llevan su color y a los que el degradado del texto no puede tapar. */
    private fun coloured(i: DesignItem): List<Int> = if (i.runs.isEmpty()) emojis(i.text) else (emojis(i.text) + i.runs.filter { it.color != null }.flatMap { it.from until it.to }).distinct()

    /** El alto de un texto es el que ocupa: al cambiar la letra, el ancho o las palabras, la caja se ajusta. */
    fun fitted(i: DesignItem, m: TextMeasurer, split: Boolean = false): DesignItem {
        if (i.kind != DesignKind.TEXT) return i
        val t = if (i.room <= 0f) i else i.copy(fontSize = fitting(i, m, split))
        val bow = if (i.bent) arc(t, m) else null
        val h = bow?.h ?: layout(t, m).size.height.toFloat(); if (!i.top && bow == null) return t.copy(h = h)
        // Un arco conserva su parte de arriba, y una sonrisa, la de abajo: ahí está el centro de las letras.
        // Si la letra encoge para caber, la línea por la que va no se mueve.
        val d = ((h - i.h) / 2 + if (bow == null) 0f else (i.fontSize - t.fontSize) * DesignArc.BAND) * (if (i.bend < 0) -1 else 1); val a = i.rotation * PI / 180
        return t.copy(w = bow?.w ?: t.w, h = h, x = i.x - (d * sin(a)).toFloat(), y = i.y + (d * cos(a)).toFloat())
    }

    fun fitted(p: DesignPage, m: TextMeasurer) = p.copy(items = p.items.map { fitted(it, m) })

    /** [p] llevada a [w] × [h], ya medida. En el hilo de la interfaz, como todo lo que mide. */
    fun adapted(p: DesignPage, w: Int, h: Int, fit: DesignFit, m: TextMeasurer) = DesignAdapt.release(p, DesignAdapt.page(p, w, h, fit) { letters(it, m) }.let { q -> q.copy(items = q.items.map { i ->
        // Una palabra que ya se partía se puede seguir partiendo: si no, la letra saldría mucho más pequeña.
        fitted(i, m, split = p.item(i.id)!!.let { it.kind == DesignKind.TEXT && !it.bent && it.room <= 0f && layout(it, m).multiParagraph.intrinsics.minIntrinsicWidth > it.w + 0.5f })
    }) })

    /** Lo que ocupan de ancho las letras de un texto sin girar; null en lo demás. */
    fun letters(i: DesignItem, m: TextMeasurer): DesignBox? {
        if (i.kind != DesignKind.TEXT || i.rotation != 0f || i.text.isBlank()) return null
        if (i.bent) return DesignBox(i.x - i.w / 2, i.y - i.h / 2, i.x + i.w / 2, i.y + i.h / 2)
        val t = layout(i, m); val l = i.x - i.w / 2
        return DesignBox(l + (0 until t.lineCount).minOf(t::getLineLeft), i.y - i.h / 2, l + (0 until t.lineCount).maxOf(t::getLineRight), i.y + i.h / 2)
    }

    /** La letra más grande, sin pasar de la suya, con la que el texto cabe en su sitio y ninguna palabra se parte (salvo con [split]). */
    private fun fitting(i: DesignItem, m: TextMeasurer, split: Boolean): Float {
        fun ok(f: Float) = if (i.bent) length(i.copy(fontSize = f), m) <= i.room + 0.5f else layout(i.copy(fontSize = f), m).let { it.size.height <= i.room + 0.5f && (split || it.multiParagraph.intrinsics.minIntrinsicWidth <= i.w + 0.5f) }
        val top = maxOf(i.roomFont, 6f); if (ok(top)) return top
        var lo = 6f; var hi = top
        repeat(12) { val f = (lo + hi) / 2; if (ok(f)) lo = f else hi = f }
        return lo
    }

    /** Pinta [p] ocupando [size]. [hole]: en la pantalla, color del hueco de una imagen que aún no está (al exportar no puede faltar ninguna). */
    fun DrawScope.page(p: DesignPage, images: (String) -> ImageBitmap?, m: TextMeasurer, hole: Color? = null, slots: Boolean = hole != null, poses: LayerPoses? = null, /** Encima de una foto: se mezcla con ella. */ over: Boolean = false) { val made = HashMap<Pair<Int, Int>, TextLayoutResult?>()
        // Una vez por texto en cada fotograma, no una por letra.
        page(p, images, hole, slots, poses, { i, n -> val k = i.id to n; if (k in made) made[k] else TextCuts.half(i, layout(i, m), n, m).also { made[k] = it } }, over) { layout(it, m) } }

    /** [slots]: enseñar los huecos que esperan una foto. En el archivo exportado no salen. */
    fun DrawScope.page(p: DesignPage, images: (String) -> ImageBitmap?, hole: Color?, slots: Boolean, /** Las que se están moviendo. */ poses: LayerPoses? = null, /** Sus medias hojas; null, si no se sabe hacerlas. */ halves: ((DesignItem, Int) -> TextLayoutResult?)? = null, over: Boolean = false, texts: (DesignItem) -> TextLayoutResult) {
        // Cada sentido con su escala: al 50 %, una medida impar se redondea y con una sola escala sobraría o faltaría una franja.
        val k = size.width / p.width
        withTransform({ clipRect(0f, 0f, size.width, size.height); scale(k, size.height / p.height, Offset.Zero) }) {
            val all = Size(p.width.toFloat(), p.height.toFloat())
            p.background?.let { drawRect(brush(it, p.background2, p.gradient, all), Offset.Zero, all) }
            p.back?.let { with(MotifPaint) { motif(it, all.width, all.height) } }
            // Sin fondo, lo que se mezcla solo cuenta con lo del propio diseño: ni con los cuadros grises ni con el blanco de un JPEG.
            val apart = p.background == null && !over && p.items.any { it.mix != TopMix.NORMAL }; if (apart) drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, all), Paint()) }
            p.items.forEach { if (it.empty) { if (slots) slot(it) } else { val at = poses?.invoke(it); if (at == null) item(it, images, texts, k, hole) else moved(it, at.first, at.second, at.third, { texts(it) }, halves != null) { n -> item(it, images, if (n == 0) texts else { x -> halves?.invoke(x, n) ?: texts(x) }, k, hole) } } }
            if (apart) drawIntoCanvas { it.restore() }
        }
    }

    /** Solo los objetos, en la medida de la página y sin cortarlos en su borde: sobre una foto con otra forma pueden asomar. [k]: a cuánto se va a ver. */
    fun DrawScope.loose(p: DesignPage, k: Float, images: (String) -> ImageBitmap?, texts: (DesignItem) -> TextLayoutResult) = p.items.forEach { if (!it.empty) item(it, images, texts, k, null) }

    private fun DrawScope.place(i: DesignItem, draw: DrawScope.() -> Unit) = withTransform({ translate(i.x, i.y); rotate(i.rotation, Offset.Zero); if (i.mirror) scale(-1f, 1f, Offset.Zero); translate(-i.w / 2, -i.h / 2) }, draw)

    /** El hueco de una foto: gris, con un paisaje dibujado. */
    private fun DrawScope.slot(i: DesignItem) = place(i) {
        drawPath(outline(i.shape, Size(i.w, i.h)), Color(0xFFD5DBE1), alpha = i.opacity)
        val u = minOf(i.w, i.h) * 0.16f; val ink = Color(0xFF8593A0)
        translate(i.w / 2, i.h / 2) {
            drawPath(Path().apply { moveTo(-u, u * 0.7f); lineTo(-u * 0.3f, -u * 0.35f); lineTo(u * 0.15f, u * 0.3f); lineTo(u * 0.45f, -u * 0.05f); lineTo(u, u * 0.7f); close() }, ink)
            drawCircle(ink, u * 0.18f, Offset(u * 0.5f, -u * 0.5f))
        }
    }

    /** La perspectiva de una foto, desde la esquina de su marco; null si está de frente. */
    private fun lean(i: DesignItem): Matrix? { val l = i.lens ?: return null; val x = i.w / 2.0; val y = i.h / 2.0; val m = (Lens.move(x, y) * l * Lens.move(-x, -y)).m
        return Matrix().apply { values[Matrix.ScaleX] = m[0].toFloat(); values[Matrix.SkewX] = m[1].toFloat(); values[Matrix.TranslateX] = m[2].toFloat(); values[Matrix.SkewY] = m[3].toFloat(); values[Matrix.ScaleY] = m[4].toFloat(); values[Matrix.TranslateY] = m[5].toFloat()
            values[Matrix.Perspective0] = m[6].toFloat(); values[Matrix.Perspective1] = m[7].toFloat(); values[Matrix.Perspective2] = m[8].toFloat() } }
    /** Solo se inclina la foto: su contorno, la sombra y el desenfoque salen de ella ya inclinada, parejos por todos lados. */
    private fun DrawScope.leaned(i: DesignItem, draw: DrawScope.() -> Unit) { val m = lean(i) ?: return draw(); withTransform({ transform(m) }, draw) }

    private fun DrawScope.layer(area: Rect, paint: Paint, draw: DrawScope.() -> Unit) { drawIntoCanvas { it.saveLayer(area, paint) }; draw(); drawIntoCanvas { it.restore() } }

    /** Un objeto con sus efectos: lo que deja en el suelo, la sombra debajo, y encima el contorno y él. */
    private fun DrawScope.item(i: DesignItem, images: (String) -> ImageBitmap?, texts: (DesignItem) -> TextLayoutResult, k: Float, hole: Color?) {
        roundJoins(); val f = i.floor?.takeIf { it.acts } ?: return place(i) { inside(i, images, texts, k, hole) }
        val flat = i.copy(floor = null, mix = TopMix.NORMAL); val bare = flat.copy(shadow = null); val solid = bare.copy(opacity = 1f, soft = 0f)
        // Se mezcla todo junto, como con su sombra.
        if (i.mix != TopMix.NORMAL) drawIntoCanvas { it.saveLayer(i.spread.let { a -> Rect(i.x + a.left, i.y + a.top, i.x + a.right, i.y + a.bottom) }, Paint().apply { blendMode = blend(i.mix) }) }
        with(FloorPaint) { floor(i, f, { place(bare) { inside(bare, images, texts, k, hole) } }) { place(solid) { inside(solid, images, texts, k, hole) } } }
        place(flat) { inside(flat, images, texts, k, hole) }
        if (i.mix != TopMix.NORMAL) drawIntoCanvas { it.restore() }
    }

    private fun DrawScope.inside(i: DesignItem, images: (String) -> ImageBitmap?, texts: (DesignItem) -> TextLayoutResult, k: Float, hole: Color?) {
        // Las letras se salen un poco de su caja.
        val out = i.edge * i.unit + i.bulge + if (i.kind == DesignKind.TEXT) i.fontSize else 1f + i.spill; val area = Rect(-out, -out, i.w + out, i.h + out)
        fun DrawScope.whole() {
            // En curva las letras pueden pisarse: la opacidad se pone al conjunto, para que no se noten las juntas.
            if (i.edge <= 0 && (!i.bent || i.opacity >= 1)) { marks(i, texts); return leaned(i) { core(i, images, texts, k, hole) } }
            fun DrawScope.both(x: DesignItem) { marks(x, texts); if (x.edge > 0) rim(x, images, texts); leaned(x) { core(x, images, texts, k, hole) } }
            if (i.opacity < 1) layer(area, Paint().apply { alpha = i.opacity }) { both(i.copy(opacity = 1f)) } else both(i)
        }
        fun DrawScope.soft() = if (i.soft > 0) layer(area, blurPaint(sigma(i.soft * i.unit))) { whole() } else whole()
        // Con su sombra y su contorno, todo junto: así no se mezclan entre sí.
        if (i.mix != TopMix.NORMAL) drawIntoCanvas { it.saveLayer(Rect(-i.reach, -i.reach, i.w + i.reach, i.h + i.reach), Paint().apply { blendMode = blend(i.mix) }) }
        i.shadow?.takeIf { it.alpha > 0 }?.let { s -> val (dx, dy) = i.shadowOffset(s); layer(area.inflate(3 * sigma(i.soft * i.unit)), shadowPaint(dx, dy, sigma(s.blur * i.unit), Color(s.color).copy(alpha = s.alpha))) { soft() } }
        soft()
        if (i.mix != TopMix.NORMAL) drawIntoCanvas { it.restore() }
    }

    internal fun blend(m: TopMix) = when (m) { TopMix.NORMAL -> BlendMode.SrcOver; TopMix.MULTIPLY -> BlendMode.Multiply; TopMix.SCREEN -> BlendMode.Screen; TopMix.OVERLAY -> BlendMode.Overlay; TopMix.SOFT -> BlendMode.Softlight; TopMix.DARKEN -> BlendMode.Darken; TopMix.LIGHTEN -> BlendMode.Lighten; TopMix.DIFFERENCE -> BlendMode.Difference }

    /** Skia no difumina más allá de 532 puntos: con este tope, al 200 % sale igual que en la pantalla. */
    private fun sigma(v: Float) = v.coerceIn(0f, 250f)

    /** El contorno, por fuera: una línea del doble de ancho que luego se tapa por dentro. */
    private fun DrawScope.rim(i: DesignItem, images: (String) -> ImageBitmap?, texts: (DesignItem) -> TextLayoutResult) {
        val c = Color(i.edgeColor); val wide = 2 * i.edge * i.unit; val a = i.art?.let(ArtShelf::find)
        when {
            i.kind == DesignKind.TEXT -> words(rim(i), texts)
            a != null -> { val kx = i.w / a.w; val ky = i.h / a.h; scale(kx, ky, Offset.Zero) { parts(a).forEach { drawPath(it.path, c, style = Stroke(wide * 2 / (kx + ky), join = StrokeJoin.Round, cap = StrokeCap.Round)) } } }
            i.trace != null -> traced(i, i.trace) { drawPath(it, c, style = Stroke(i.trace.width + wide * 2 / (i.w / i.trace.w + i.h / i.trace.h), join = StrokeJoin.Round, cap = StrokeCap.Round)) }
            // Inclinada: la línea sigue el borde que se ve.
            i.tilt != null -> { val m = lean(i) ?: return; /* Un píxel de los que se ven, también por el lado lejano. */ val inset = maxOf(1f, minOf(i.w, i.h) * 0.004f) / i.stretch.first.coerceIn(0.2f, 1f); val line = Stroke(wide, join = StrokeJoin.Round, cap = StrokeCap.Round)
                if (i.cut != null) i.image?.key?.let(images)?.let { b -> val (s, x, y) = i.crop(); m.translate(x, y); m.scale(s, s); val flat = silhouette(i, i.cut, b, Rect(Offset(-x / s, -y / s), Size(i.w / s, i.h / s))); val key = listOf(flat, m.values.toList())
                    drawPath(tilted[key] ?: Path().apply { addPath(flat); fillType = PathFillType.EvenOdd; transform(m) }.also { tilted = (if (tilted.size < 12) tilted else emptyMap()) + (key to it) }, c, style = line) }
                else clipPath(Path().apply { addPath(outline(i.shape, Size(maxOf(1f, i.w - 2 * inset), maxOf(1f, i.h - 2 * inset))), Offset(inset, inset)); transform(m) }, ClipOp.Difference) { drawPath(outline(i.shape, Size(i.w, i.h)).apply { transform(m) }, c, style = line) } }
            // Recortada: la línea sigue la silueta.
            i.cut != null -> i.image?.key?.let(images)?.let { b -> val (s, x, y) = i.crop(); withTransform({ translate(x, y); scale(s, s, Offset.Zero) }) { drawPath(silhouette(i, i.cut, b, Rect(Offset(-x / s, -y / s), Size(i.w / s, i.h / s))), c, style = Stroke(wide / s, join = StrokeJoin.Round, cap = StrokeCap.Round)) } }
            // Una foto puede tener partes transparentes: la mitad de dentro de la línea se vería a través. Queda un píxel debajo para que no haya junta.
            i.kind == DesignKind.IMAGE -> clipPath(Path().apply { val m = maxOf(1f, minOf(i.w, i.h) * 0.004f); addPath(outline(i.shape, Size(maxOf(1f, i.w - 2 * m), maxOf(1f, i.h - 2 * m))), Offset(m, m)) }, ClipOp.Difference) { drawPath(outline(i.shape, Size(i.w, i.h)), c, style = Stroke(wide, join = if (i.shape == DesignShape.RECT) StrokeJoin.Miter else StrokeJoin.Round)) }
            i.art == null -> drawPath(outline(i.shape, Size(i.w, i.h)), c, style = Stroke(wide, join = if (i.shape == DesignShape.RECT || i.shape == DesignShape.LINE) StrokeJoin.Miter else StrokeJoin.Round))
        }
    }

    /** Las últimas siluetas, en puntos de su foto. Se cambia la tabla entera, como en [ready]. */
    @Volatile private var cuts = emptyMap<String, Path>()
    /** Las últimas ya inclinadas: mientras no cambien, no se vuelven a calcular en cada fotograma. */
    @Volatile private var tilted = emptyMap<Any, Path>()
    /** Y las últimas que se salen de su marco, ya cortadas por él. */
    @Volatile private var trimmed = emptyMap<Any, Path>()
    private fun silhouette(i: DesignItem, cut: String, b: ImageBitmap, frame: Rect): Path {
        val all = cuts[cut] ?: line(b, i.fileW.toFloat(), i.fileH.toFloat()).also { cuts = (if (cuts.size < 40) cuts else emptyMap()) + (cut to it) }
        if (i.shape == DesignShape.RECT) { val o = all.getBounds(); if (o.left >= frame.left - 1 && o.top >= frame.top - 1 && o.right <= frame.right + 1 && o.bottom <= frame.bottom + 1) return all }
        val key = listOf(cut, frame, i.shape); trimmed[key]?.let { return it }
        return Path.combine(PathOperation.Intersect, all, Path().apply { addPath(outline(i.shape, frame.size), frame.topLeft) }).also { trimmed = (if (trimmed.size < 12) trimmed else emptyMap()) + (key to it) }
    }
    /** El borde de lo que se ve de [b], a la medida de una foto de [w] × [h]. */
    private fun line(b: ImageBitmap, w: Float, h: Float): Path {
        val k = minOf(1f, 640f / maxOf(b.width, b.height)); val sw = (b.width * k).roundToInt().coerceAtLeast(1); val sh = (b.height * k).roundToInt().coerceAtLeast(1); val px = IntArray(sw * sh)
        val small = ImageBitmap(sw, sh); Canvas(small).drawImageRect(b, dstSize = IntSize(sw, sh), paint = Paint().apply { filterQuality = FilterQuality.Medium }); small.readPixels(px); small.release()
        return Path().apply { fillType = PathFillType.EvenOdd; ThingsView.outline(sw, sh) { x, y -> x in 0 until sw && y in 0 until sh && px[y * sw + x] ushr 24 >= 128 }.filter { it.size >= 24 }.forEach { l ->
            val n = l.size / 2
            fun x(j: Int) = l[j % n * 2] * w
            fun y(j: Int) = l[j % n * 2 + 1] * h
            // De mitad a mitad de cada tramo, en curva: sin escalones.
            moveTo((x(0) + x(1)) / 2, (y(0) + y(1)) / 2); for (j in 1..n) quadraticTo(x(j), y(j), (x(j) + x(j + 1)) / 2, (y(j) + y(j + 1)) / 2); close() } }
    }

    /** Las letras de [i], rectas o cada una en su sitio de la curva. [emoji]: solo los emojis o solo lo demás. */
    private fun DrawScope.words(i: DesignItem, texts: (DesignItem) -> TextLayoutResult, emoji: Boolean? = null) {
        if (!i.bent) return drawText(texts(i))
        val sheets = listOf(texts(sheet(i, 1)), texts(sheet(i, 2))); val t = sheets[0]; val l = TextCuts.line(t); val from = t.getLineLeft(0); val to = t.getLineRight(0)
        val arc = DesignArc.of(i.bend, to - from, i.fontSize); val line = t.firstBaseline - i.fontSize * 0.35f; val far = i.fontSize * 2
        val faces = if (emoji == null) emptyList() else coloured(i)
        fun mid(n: Int) = (l[n].first + l[n].second) / 2
        l.forEachIndexed { n, (_, _, signs) -> if (emoji != null && faces.any { it in signs } != emoji) return@forEachIndexed
            val (x, y, turn) = arc.at(mid(n) - (from + to) / 2)
            // Hasta la mitad de la letra de cada lado: en esta hoja no está.
            withTransform({ translate(x, y); rotate(turn, Offset.Zero); translate(-mid(n), -line); clipRect(if (n == 0) from - far else mid(n - 1), line - far, if (n == l.lastIndex) to + far else mid(n + 1), line + far) }) { drawText(sheets[n % 2]) } }
    }

    /** La cuarta columna de Compose va de 0 a 255; la nuestra, de 0 a 1. */
    private fun tinted(l: ItemLight): ColorFilter {
        lights[l]?.let { return it }
        val m = ColorFilter.colorMatrix(ColorMatrix(l.matrix().also { m -> for (r in 0..3) m[r * 5 + 4] *= 255f })); val (r, g, b) = l.lines() ?: return m
        return m.thenLines(r, g, b).also { lights = (if (lights.size < 20) lights else emptyMap()) + (l to it) }
    }
    /** Las últimas luces con curvas: sus tablas se hacen una vez, no en cada fotograma. */
    @Volatile private var lights = emptyMap<ItemLight, ColorFilter>()

    private fun DrawScope.core(i: DesignItem, images: (String) -> ImageBitmap?, texts: (DesignItem) -> TextLayoutResult, k: Float, hole: Color?) {
        val box = Size(i.w, i.h); val color = brush(i.color, i.color2, i.gradient, box)
        when (i.kind) {
            DesignKind.TEXT -> if (i.color2 == null) words(i, texts) else if (i.bent) {
                val m = i.fontSize; val area = Rect(-m, -m, i.w + m, i.h + m)
                layer(area, Paint()) { words(i, texts, emoji = false); drawRect(color, area.topLeft, area.size, blendMode = BlendMode.SrcIn) }
                words(i, texts, emoji = true)
            } else {
                // El degradado se pinta sobre las letras ya dibujadas: pedirlo al texto obligaría a medirlo otra vez al exportar.
                val m = i.fontSize; val area = Rect(-m, -m, i.w + m, i.h + m)
                drawIntoCanvas { it.saveLayer(area, Paint()) }
                val t = texts(i); drawText(t)
                // Los emojis ya llevan sus colores: el degradado los convertiría en una mancha.
                val keep = Path().apply { coloured(i).forEach { n -> addRect(t.getBoundingBox(n)) } }
                clipPath(keep, ClipOp.Difference) { drawRect(color, area.topLeft, area.size, blendMode = BlendMode.SrcIn) }
                drawIntoCanvas { it.restore() }
            }
            DesignKind.IMAGE -> i.image?.key?.let(images)?.let {
                // Reducir mucho con el filtro fino deja dientes de sierra; el medio promedia.
                val (s, x, y) = i.crop(); val w = i.fileW * s; val h = i.fileH * s
                // Inclinada, por el lado lejano se reduce más.
                val far = i.stretch.first
                val q = if (w * k * far < it.width * 0.7f) FilterQuality.Medium else FilterQuality.High
                val light = i.light?.let(::tinted)
                fun DrawScope.whole() = drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset.Zero, IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)), alpha = i.opacity, colorFilter = light, filterQuality = q)
                if (i.shape == DesignShape.RECT && w - i.w < 1 && h - i.h < 1) whole() else clipPath(outline(i.shape, box)) { translate(x, y) { whole() } }
            } ?: hole?.let { drawRect(it, size = box, alpha = i.opacity) }
            DesignKind.SHAPE -> if (i.code != null) code(i, i.code) else if (i.trace != null) {
                fun DrawScope.all() = traced(i, i.trace) { drawPath(it, brush(i.color, i.color2, i.gradient, Size(i.trace.w.toFloat(), i.trace.h.toFloat())), style = Stroke(i.trace.width.toFloat(), join = StrokeJoin.Round, cap = StrokeCap.Round)) }
                // Los trazos se cruzan: la opacidad se pone al conjunto.
                if (i.opacity < 1) layer(Rect(-i.spill - 1, -i.spill - 1, i.w + i.spill + 1, i.h + i.spill + 1), Paint().apply { alpha = i.opacity }) { all() } else all()
            } else if (i.art != null) ArtShelf.find(i.art)?.let { art(it, i, box) } ?: Unit else when (i.shape) {
                DesignShape.RECT, DesignShape.LINE -> drawRect(color, size = box, alpha = i.opacity)
                DesignShape.ROUND -> drawRoundRect(color, size = box, cornerRadius = CornerRadius(minOf(i.w, i.h) * 0.18f), alpha = i.opacity)
                DesignShape.ELLIPSE -> drawOval(color, size = box, alpha = i.opacity)
                DesignShape.TRIANGLE -> drawPath(Path().apply { moveTo(i.w / 2, 0f); lineTo(i.w, i.h); lineTo(0f, i.h); close() }, color, alpha = i.opacity)
                else -> drawPath(outline(i.shape, box), color, alpha = i.opacity)
            }
        }
    }

    /** Cada trazo de un dibujo a mano, estirado con su caja. */
    @Suppress("UNCHECKED_CAST")
    private fun DrawScope.traced(i: DesignItem, t: DesignTrace, draw: DrawScope.(Path) -> Unit) = if (!t.sound) Unit else scale(i.w / t.w, i.h / t.h, Offset.Zero) { (t.drawn.value as? List<Path> ?: t.lines.map { path(it, 1f, 1f) }.also { t.drawn.value = it }).forEach { draw(it) } }

    /** Los últimos códigos QR ya preparados: sus cuadros y cuántos hay por lado, con el margen. */
    @Volatile private var codes = emptyMap<String, Pair<Path, Int>>()
    private fun DrawScope.code(i: DesignItem, text: String) {
        val (squares, n) = codes[text] ?: DesignCode.matrix(text)?.let { m -> Path().apply { m.forEachIndexed { y, row -> var x = 0; while (x < row.size) { if (!row[x]) { x++; continue }; val from = x; while (x < row.size && row[x]) x++
            addRect(Rect(from + DesignCode.QUIET.toFloat(), y + DesignCode.QUIET.toFloat(), x + DesignCode.QUIET.toFloat(), y + 1f + DesignCode.QUIET)) } } } to m.size + 2 * DesignCode.QUIET }?.also { codes = (if (codes.size < 40) codes else emptyMap()) + (text to it) } ?: return
        fun DrawScope.all() { drawRect(Color(i.ink ?: 0xFFFFFFFF), size = Size(i.w, i.h)); scale(i.w / n, i.h / n, Offset.Zero) { drawPath(squares, Color(i.color)) } }
        if (i.opacity < 1) layer(Rect(0f, 0f, i.w, i.h), Paint().apply { alpha = i.opacity }) { all() } else all()
    }

    /** Dónde empieza cada emoji de [t]: los de los planos altos, los que se ven en color por sí solos y los que lo piden (U+FE0F). */
    fun emojis(t: String): List<Int> = t.indices.filter { n ->
        val c = t[n]; val after = t.getOrNull(n + 1)
        if (c.isHighSurrogate()) after != null && 0x10000 + (c.code - 0xD800) * 0x400 + (after.code - 0xDC00) in 0x1F000..0x1FBFF
        else after != '\uFE0E' && (after == '\uFE0F' || c in COLOURED)
    }

    /** Signos de siempre que el sistema dibuja como emoji (Emoji_Presentation de Unicode). */
    private const val COLOURED = "\u231A\u231B\u23E9\u23EA\u23EB\u23EC\u23F0\u23F3\u25FD\u25FE\u2614\u2615\u2648\u2649\u264A\u264B\u264C\u264D\u264E\u264F\u2650\u2651\u2652\u2653\u267F\u2693\u26A1\u26AA\u26AB\u26BD\u26BE\u26C4\u26C5\u26CE\u26D4\u26EA\u26F2\u26F3\u26F5\u26FA\u26FD\u2705\u270A\u270B\u2728\u274C\u274E\u2753\u2754\u2755\u2757\u2795\u2796\u2797\u27B0\u27BF\u2B1B\u2B1C\u2B50\u2B55"

    /** El borde de una forma de tamaño [s]: marco de las fotos. */
    fun outline(shape: DesignShape, s: Size) = when (shape) {
        DesignShape.RECT, DesignShape.LINE -> Path().apply { addRect(Rect(Offset.Zero, s)) }
        DesignShape.ROUND -> Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, s), CornerRadius(minOf(s.width, s.height) * 0.18f))) }
        DesignShape.ELLIPSE -> Path().apply { addOval(Rect(Offset.Zero, s)) }
        DesignShape.TRIANGLE -> Path().apply { moveTo(s.width / 2, 0f); lineTo(s.width, s.height); lineTo(0f, s.height); close() }
        DesignShape.STAR -> star(s)
        else -> path(shape.d!!, s.width / 1000, s.height / 1000)
    }

    private fun path(d: String, kx: Float, ky: Float) = Path().apply {
        ArtPath.each(d) { c, v -> when (c) {
            'm' -> moveTo(v[0] * kx, v[1] * ky); 'l' -> lineTo(v[0] * kx, v[1] * ky)
            'q' -> quadraticTo(v[0] * kx, v[1] * ky, v[2] * kx, v[3] * ky); 'c' -> cubicTo(v[0] * kx, v[1] * ky, v[2] * kx, v[3] * ky, v[4] * kx, v[5] * ky)
            else -> close()
        } }
    }

    private class Ready(val color: Long?, val path: Path)
    /** Los últimos dibujos ya preparados. Se cambia la tabla entera, nunca por dentro: se pinta en la pantalla y, a la vez, al exportar. */
    @Volatile private var ready = emptyMap<String, List<Ready>>()

    private fun parts(a: Art): List<Ready> = ready[a.id] ?: a.parts.map { p -> Ready(p.color, path(p.d, 1f, 1f).also { if (p.evenOdd) it.fillType = PathFillType.EvenOdd }) }
        .also { ready = (if (ready.size < 120) ready else emptyMap()) + (a.id to it) }

    /** Un dibujo del catálogo llenando [box]. Los trozos se tapan unos a otros: la opacidad se pone al conjunto, no a cada uno. */
    private fun DrawScope.art(a: Art, i: DesignItem, box: Size) {
        val see = i.opacity < 1; val own = brush(i.color, i.color2, i.gradient, Size(a.w.toFloat(), a.h.toFloat())); val drawing = a.kind == ArtKind.DRAWING
        if (see) drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, box), Paint().apply { alpha = i.opacity }) }
        scale(box.width / a.w, box.height / a.h, Offset.Zero) { parts(a).forEach { p -> if (p.color == null) drawPath(p.path, own) else drawPath(p.path, Color(if (drawing) i.ink ?: p.color else p.color)) } }
        if (see) drawIntoCanvas { it.restore() }
    }

    /** Un dibujo o una forma sueltos, para elegirlos: caben enteros y centrados. */
    fun DrawScope.sample(i: DesignItem, images: (String) -> ImageBitmap? = { null }) { val k = minOf(size.width / i.w, size.height / i.h); withTransform({ translate(size.width / 2, size.height / 2); scale(k, k, Offset.Zero) }) { item(i.copy(x = 0f, y = 0f, floor = null, tilt = null), images, { error("sin texto") }, k, null) } }

    /** Un color, o el paso de uno a otro de borde a borde de [s] en la dirección [angle]. */
    fun brush(a: Long, b: Long?, angle: Float, s: Size): Brush {
        if (b == null) return SolidColor(Color(a))
        val r = angle * PI / 180; val dx = cos(r); val dy = sin(r); val half = (abs(s.width * dx) + abs(s.height * dy)) / 2
        val d = Offset((dx * half).toFloat(), (dy * half).toFloat()); val c = Offset(s.width / 2, s.height / 2)
        return Brush.linearGradient(listOf(Color(a), Color(b)), c - d, c + d)
    }

    private fun star(s: Size) = Path().apply {
        Designs.star.forEachIndexed { n, (u, v) ->
            val x = (s.width * (0.5 + u)).toFloat(); val y = (s.height * (0.5 + v)).toFloat()
            if (n == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** El diseño a [w]×[h] píxeles. Con [opaque] (JPEG y PDF), lo transparente queda en blanco. */
    fun bitmap(p: DesignPage, w: Int, h: Int, opaque: Boolean, images: (String) -> ImageBitmap?, m: TextMeasurer): ImageBitmap = bitmap(p, w, h, opaque, images) { layout(it, m) }

    fun bitmap(p: DesignPage, w: Int, h: Int, opaque: Boolean, images: (String) -> ImageBitmap?, texts: (DesignItem) -> TextLayoutResult): ImageBitmap {
        val out = ImageBitmap(w, h); val canvas = Canvas(out); val size = Size(w.toFloat(), h.toFloat())
        if (opaque) canvas.drawRect(Rect(Offset.Zero, size), Paint().apply { color = Color.White })
        CanvasDrawScope().draw(plain, LayoutDirection.Ltr, canvas, size) { page(p, images, null, false, null, null, false, texts) }
        return out
    }
}
