package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.CardDecor
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.HomeLayout

/**
 * Cómo se ven las piezas (elegido por Bruno el 29-dic). [PLAIN]: como siempre; los temas de cristal llevan además lo suyo ([LocalGlass]).
 * [CLEAR]: cristal claro sobre una luz del color del tema. [RELIEF]: relieve suave (Perla naranja). AllEdit va aparte, sobre carbón.
 */
internal enum class Finish { PLAIN, CLEAR, RELIEF }
internal val LocalFinish = staticCompositionLocalOf { Finish.PLAIN }

/** Los temas que este acabado cambia o añade en el iPhone. Android conserva los suyos. */
internal object FinishThemes {
    /** Esmeralda, en cristal menta. Los demás temas conservan sus colores. */
    val Mint = AppThemes.Emerald.copy(
        background = Color(0xFFE4F3EE), backgroundAlt = Color(0xFFCFE9E1), surface = Color(0xFFF7FCFA), surfaceSubtle = Color(0xFFEAF5F1), outline = Color(0xFFC9E0D9), outlineStrong = Color(0xFFA9CCC2),
        accent = Color(0xFF0F7F6C), accentDark = Color(0xFF0B6657), accentDeep = Color(0xFF084A40), accentLight = Color(0xFFBFE4DA), accentContainer = Color(0xFFCFEAE2), accentTop = Color(0xFF1FA48B),
        ink = Color(0xFF14233A), inkSoft = Color(0xFF41535F), inkMuted = Color(0xFF5F727C), heading = Color(0xFF101F38), shadow = Color(0xFF1E4A44),
    )
    /** Gris perla con relieve y naranja. Solo existe en el iPhone: en Android se ve el Clásico, como con cualquier tema desconocido. */
    val Pearl = AppThemes.Emerald.copy(
        key = "pearl-orange", name = "Perla naranja", layout = HomeLayout.EMERALD,
        background = Color(0xFFECEDF1), backgroundAlt = Color(0xFFE7E8ED), surface = Color(0xFFEFF0F4), surfaceSubtle = Color(0xFFE6E7EC), outline = Color(0xFFD9DBE2), outlineStrong = Color(0xFFBFC2CC),
        accent = Color(0xFFC2410C), accentDark = Color(0xFFA93A0C), accentDeep = Color(0xFF8F300A), accentLight = Color(0xFFFFD9C4), accentContainer = Color(0xFFF9E4D9), accentTop = Color(0xFFF0591F), onAccent = Color.White,
        ink = Color(0xFF16233B), inkSoft = Color(0xFF4A5568), inkMuted = Color(0xFF667085), heading = Color(0xFF16233B),
        liquidTop = Color(0xFFFF9A5A), liquidBottom = Color(0xFFF2551D), highlight = Color(0xFFFF6B35), shadow = Color(0xFF6B6D7A), liquidGlow = Color(0xFFFFB48A),
    )
    /** El acabado de un tema fuera de AllEdit. */
    /** Cuánta luz del acento lleva el fondo del cristal claro, y cuánto color de su tarjeta va debajo del cristal: lo justo para que lo escrito se lea en todos ([com.allthis.ios.AcabadoTest]). */
    fun glow(dark: Boolean) = if (dark) 0.20f else 0.24f
    fun base(t: AppTheme): Color = t.surface.copy(alpha = if (t.key == Mint.key && !t.isDark) 0f else if (t.isDark) 0.75f else 0.68f)
    fun of(t: AppTheme): Finish = if (GlassThemes.isGlass(t.key)) Finish.PLAIN else if (t.key == Pearl.key) Finish.RELIEF else Finish.CLEAR
}

/** Sombra solo por fuera: a través del cristal no se ve. Más densa junto a la pieza y se pierde al alejarse. */
internal fun Modifier.outerShadow(radius: Dp, color: Color, spread: Dp = 14.dp, down: Dp = 5.dp) = drawWithCache {
    val r = minOf(radius.toPx(), size.minDimension / 2); val hole = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r))) }; val n = 12; val tint = color.copy(alpha = color.alpha / n); val s = spread.toPx(); val dy = down.toPx()
    onDrawBehind { clipPath(hole, ClipOp.Difference) { for (i in 1..n) { val e = s * i * i / (n * n); drawRoundRect(tint, Offset(-e, dy - e), Size(size.width + 2 * e, size.height + 2 * e), CornerRadius(r + e)) } } }
}

private val white = Color.White
private fun veil(dark: Boolean, k: Float): Brush { val w = { a: Float -> white.copy(alpha = (a * k).coerceAtMost(1f)) }; return if (dark) Brush.verticalGradient(listOf(w(0.07f), w(0.02f))) else Brush.linearGradient(listOf(w(0.80f), w(0.50f), w(0.68f))) }
private fun edge(dark: Boolean) = Brush.verticalGradient(if (dark) listOf(white.copy(alpha = 0.32f), white.copy(alpha = 0.07f)) else listOf(white, white.copy(alpha = 0.55f)))

/** Cristal sin desenfoque en vivo: detrás solo hay un degradado suave, así que no hace falta y no gasta. [tint]: el color propio de la pieza. */
@Composable
internal fun Modifier.clearGlass(radius: Dp, k: Float = 1f, tint: Color? = null, shadow: Float = 0.16f, spread: Dp = 14.dp): Modifier {
    val c = AllThisColors; val shape = RoundedCornerShape(radius)
    return outerShadow(radius, c.Shadow.copy(alpha = if (c.isDark) 0.40f else shadow), spread, spread / 3).clip(shape).background(FinishThemes.base(com.allthis.core.designsystem.theme.ThemeState.current)).then(if (tint != null) Modifier.background(tint) else Modifier).background(veil(c.isDark, k)).border(1.dp, edge(c.isDark), shape)
}

/** Relieve suave: la pieza es del color del fondo y se distingue por una luz arriba a la izquierda y una sombra abajo a la derecha. */
@Composable
internal fun Modifier.relief(shape: Shape, height: Dp = 6.dp, sunk: Boolean = false): Modifier {
    val base = AllThisColors.Background; val shade = AllEditLook.mix(base, AllThisColors.Ink, 0.34f).copy(alpha = 0.75f)
    return if (sunk) clip(shape).background(AllEditLook.mix(base, Color.Black, 0.03f)).innerShadow(shape, Shadow(radius = height, color = shade, offset = DpOffset(height / 2, height / 2))).innerShadow(shape, Shadow(radius = height, color = white, offset = DpOffset(-height / 2, -height / 2)))
    else dropShadow(shape, Shadow(radius = height * 1.6f, color = white, offset = DpOffset(-height * 0.7f, -height * 0.7f))).dropShadow(shape, Shadow(radius = height * 1.6f, color = shade, offset = DpOffset(height * 0.7f, height * 0.7f)))
        .clip(shape).background(Brush.linearGradient(listOf(AllEditLook.mix(base, white, 0.5f), AllEditLook.mix(base, Color.Black, 0.015f))))
        // Un canto fino: el relieve por sí solo no llega a distinguirse para todo el mundo.
        .border(1.dp, AllEditLook.mix(base, AllThisColors.Ink, 0.14f), shape)
}

/** Una pieza de la app con el acabado del tema; null si conserva el de siempre. */
@Composable
internal fun finishPiece(radius: Dp, height: Dp = 6.dp, k: Float = 1f, tint: Color? = null): Modifier? = when (LocalFinish.current) {
    Finish.CLEAR -> Modifier.clearGlass(radius, k, tint, if (height < 5.dp) 0.11f else 0.16f, height * 2.2f)
    Finish.RELIEF -> Modifier.relief(RoundedCornerShape(radius), height)
    else -> null
}

/** Las tarjetas con ese acabado. Se llama con [LocalFinish] ya puesto. Es el mismo mientras no cambie el tema: uno nuevo cada vez obligaría a rehacer la pantalla entera. */
@Composable
internal fun finishCards(): CardDecor? { val piece = finishPiece(26.dp) ?: return null
    return remember(LocalFinish.current, com.allthis.core.designsystem.theme.ThemeState.current) { CardDecor(SolidColor(Color.Transparent), SolidColor(Color.Transparent), RoundedCornerShape(26.dp), piece = piece) } }

/** Lo mismo en pequeño y sin sombras, para la vista previa de un tema que no es el que está puesto. */
internal fun Modifier.miniPiece(t: AppTheme, shape: Shape, tint: Color?): Modifier = clip(shape).then(
    if (FinishThemes.of(t) == Finish.CLEAR) Modifier.background(FinishThemes.base(t)).then(if (tint != null) Modifier.background(tint.copy(alpha = 0.22f)) else Modifier).background(veil(t.isDark, 1f)).border(1.dp, edge(t.isDark), shape)
    else Modifier.background(tint?.copy(alpha = 0.18f) ?: t.surface).border(1.dp, t.outline, shape))

/** El fondo del cristal claro: una luz suave del color del tema; en Esmeralda, varias manchas menta que se funden. */
internal fun Modifier.clearBackground(t: AppTheme): Modifier = background(Brush.verticalGradient(listOf(t.background, t.backgroundAlt))).then(
    if (t.key == FinishThemes.Mint.key && t.accent == FinishThemes.Mint.accent) Modifier.drawWithCache { val m = mesh(MINT, size); val p = Paint(); onDrawBehind { drawIntoCanvas { it.drawVertices(m, BlendMode.Dst, p) } } }
    else Modifier.drawBehind { val a = FinishThemes.glow(t.isDark)
        glow(1.0f, 0.06f, 0.95f, t.accentTop, a); glow(0.0f, 0.40f, 0.85f, t.accent, a * 0.7f); glow(1.0f, 0.86f, 0.95f, t.accent, a * 0.8f) })

/** Una mancha de luz redonda: sitio y tamaño, en partes del ancho y del alto. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.glow(x: Float, y: Float, r: Float, c: Color, a: Float) { val o = Offset(size.width * x, size.height * y); val far = size.width * r
    drawCircle(Brush.radialGradient(0f to c.copy(alpha = a), 0.5f to c.copy(alpha = a * 0.5f), 1f to c.copy(alpha = 0f), center = o, radius = far), far, o) }

/** Malla de colores: cada punto tiene el suyo y entre ellos se pasa sin líneas (B-spline cúbica). Se calcula una vez por tamaño. */
private fun mesh(colors: List<List<Color>>, size: Size): Vertices {
    val rows = colors.size; val cols = colors[0].size; val nx = 24; val ny = 36
    fun spline(t: Float) = floatArrayOf((1 - t) * (1 - t) * (1 - t) / 6, (3 * t * t * t - 6 * t * t + 4) / 6, (-3 * t * t * t + 3 * t * t + 3 * t + 1) / 6, t * t * t / 6)
    fun color(u: Float, v: Float): Color {
        val x = u * (cols - 1); val y = v * (rows - 1); val i = x.toInt().coerceAtMost(cols - 2); val j = y.toInt().coerceAtMost(rows - 2); val bx = spline(x - i); val by = spline(y - j); var r = 0f; var g = 0f; var b = 0f
        for (m in 0..3) for (n in 0..3) { val c = colors[(j + m - 1).coerceIn(0, rows - 1)][(i + n - 1).coerceIn(0, cols - 1)]; val w = by[m] * bx[n]; r += c.red * w; g += c.green * w; b += c.blue * w }
        return Color(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }
    val at = ArrayList<Offset>(); val tint = ArrayList<Color>(); val order = ArrayList<Int>()
    for (j in 0..ny) for (i in 0..nx) { val u = i / nx.toFloat(); val v = j / ny.toFloat(); at += Offset(u * size.width, v * size.height)
        // La onda va en qué color toca, no en el sitio: los bordes no se despegan.
        tint += color((u + 0.10f * kotlin.math.sin(v * 5.2f)).coerceIn(0f, 1f), (v + 0.07f * kotlin.math.sin(u * 4.6f)).coerceIn(0f, 1f)) }
    for (j in 0 until ny) for (i in 0 until nx) { val p = j * (nx + 1) + i; order += listOf(p, p + 1, p + nx + 1, p + 1, p + nx + 2, p + nx + 1) }
    return Vertices(VertexMode.Triangles, at, at, tint, order)
}
private val MINT = listOf(
    listOf(Color(0xFFF1F9F6), Color(0xFFE2F3ED), Color(0xFFBFE3D9), Color(0xFF9DD5C8)),
    listOf(Color(0xFFE4F4EE), Color(0xFFF3FAF7), Color(0xFFD3ECE4), Color(0xFFAFDDD1)),
    listOf(Color(0xFFA9DACD), Color(0xFFCDEAE1), Color(0xFFEFF8F5), Color(0xFFD9EFE8)),
    listOf(Color(0xFFC4E7D8), Color(0xFFE9F6F0), Color(0xFFCBE9E0), Color(0xFFA3D7CA)),
    listOf(Color(0xFFEAF6F1), Color(0xFFC9E8DC), Color(0xFFB3DED2), Color(0xFFD5EEE6)),
)

// ---- AllEdit, sobre carbón ----

/** Una tecla de cristal oscuro. [on]: la elegida, en el color de acento. */
@Composable
internal fun Modifier.studioKey(on: Boolean = false, radius: Dp = 14.dp): Modifier { val a = AllThisColors.Sage; val shape = RoundedCornerShape(radius)
    return (if (on) outerShadow(radius, a.copy(alpha = 0.30f), 9.dp, 0.dp) else this).clip(shape).background(Brush.verticalGradient(if (on) listOf(a.copy(alpha = 0.38f), a.copy(alpha = 0.22f)) else listOf(white.copy(alpha = 0.115f), white.copy(alpha = 0.05f))))
        .border(1.dp, Brush.verticalGradient(if (on) listOf(a, a.copy(alpha = 0.55f)) else listOf(white.copy(alpha = 0.26f), white.copy(alpha = 0.08f))), shape) }

/** Una bandeja de cristal oscuro con un reflejo del acento en el canto de arriba. */
@Composable
internal fun Modifier.studioTray(radius: Dp = 20.dp): Modifier { val a = AllThisColors.Sage; val shape = RoundedCornerShape(radius)
    return outerShadow(radius, Color.Black.copy(alpha = 0.5f)).clip(shape).background(Brush.verticalGradient(listOf(white.copy(alpha = 0.12f), white.copy(alpha = 0.055f))))
        .drawBehind { drawRect(Brush.radialGradient(listOf(a.copy(alpha = 0.24f), a.copy(alpha = 0f)), Offset(size.width * 0.42f, 0f), size.width * 0.5f)) }
        .border(1.dp, Brush.verticalGradient(listOf(white.copy(alpha = 0.30f), white.copy(alpha = 0.08f))), shape) }

/** Luz del acento alrededor de la foto o del vídeo: solo por fuera, lo que se edita no se tiñe. */
@Composable
internal fun Modifier.studioAura(): Modifier = outerShadow(2.dp, AllThisColors.Sage.copy(alpha = 0.24f), 34.dp, 0.dp)

/** El fondo del inicio de AllEdit: carbón con una luz muy baja del acento. */
internal fun Modifier.studioBackground(a: Color): Modifier = drawBehind { glow(1f, 0f, 0.9f, a, 0.20f); glow(0f, 0.55f, 0.8f, a, 0.11f); glow(1f, 1f, 0.8f, a, 0.13f) }

/** Lo principal: el acento con su resplandor, oscurecido lo justo para que la letra blanca se lea. */
@Composable
internal fun Modifier.studioMain(radius: Dp = 14.dp): Modifier { val a = AllThisColors.Sage; val low = StudioTheme.button(a); val shape = RoundedCornerShape(radius)
    return outerShadow(radius, a.copy(alpha = 0.30f), 10.dp, 1.dp).clip(shape).background(Brush.verticalGradient(listOf(low, AllEditLook.mix(low, Color.Black, 0.10f)))).border(1.dp, Brush.verticalGradient(listOf(AllEditLook.mix(a, white, 0.35f), a.copy(alpha = 0.35f))), shape) }
