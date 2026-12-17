package com.allthis.core.designsystem.capsule

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Acabado de la cápsula de Inicio según el tema. */
enum class PillLook {
    /** Cristal claro con borde blanco (Terracota, Azul). */
    GLASS,
    /** Cristal verde oscuro con borde dorado (Esmeralda). */
    EMERALD_GOLD,
    /** Cristal translúcido sobre fondo oscuro (Amatista). */
    DARK_GLASS,
    /** Cristal oscuro con borde y halo luminosos (Neón). */
    NEON,
}

/**
 * Cápsula de cristal con líquido vivo, con el mismo comportamiento que las cápsulas de siempre: al aparecer se llena
 * desde cero, la superficie ondula y «respira», las burbujas suben desde el fondo hasta la superficie con un leve
 * vaivén, y al llegar al 100 % brilla con un halo que late y destellos. El nivel sube conforme se acerca el
 * acontecimiento ([progress] de 0 a 1). Dibujo 100 % Canvas; con «reducir animaciones» el líquido queda quieto.
 */
@Composable
fun LiquidPill(
    progress: Float,
    liquidTop: Color,
    liquidBottom: Color,
    look: PillLook,
    modifier: Modifier = Modifier,
    rim: Color = Color.White,
    glow: Color = rim,
    contentAlignment: Alignment = Alignment.Center,
    /** true: los destellos del 100 % van dentro del líquido, por debajo del texto (temas de cristal del iPhone). Por defecto, como siempre. */
    sparklesInLiquid: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val prefs = LocalVisualPrefs.current
    val animate = prefs.animationsEnabled
    val p = progress.coerceIn(0f, 1f)
    // El líquido ocupa como mucho el 43 % inferior: el texto queda siempre sobre el cristal.
    val target = 0.17f + 0.26f * p
    val level = remember { Animatable(if (animate) 0f else target) }
    LaunchedEffect(target, animate) {
        if (animate) level.animateTo(target, tween(1400, easing = FastOutSlowInEasing)) else level.snapTo(target)
    }
    val clock = if (animate) {
        val tr = rememberInfiniteTransition(label = "liquid")
        tr.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart), label = "t").value
    } else 0.25f
    val bubbles = animate && prefs.bubblesEnabled
    Box(
        modifier
            .semantics { contentDescription = "${(p * 100).toInt()} % del camino" }
            .drawBehind { drawPill(level.value, clock, liquidTop, liquidBottom, look, rim, glow, bubbles, full = p >= 1f, sparklesInLiquid) },
        contentAlignment = contentAlignment,
        content = content,
    )
}

private fun DrawScope.drawPill(level: Float, t: Float, top: Color, bottom: Color, look: PillLook, rim: Color, glow: Color, bubbles: Boolean, full: Boolean, sparklesInLiquid: Boolean = false) {
    val w = size.width
    val h = size.height
    val r = min(w, h) / 2f
    val corner = CornerRadius(r)
    val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }
    val twoPi = 2f * PI.toFloat()
    val darkLook = look != PillLook.GLASS

    // Halo exterior luminoso (acabados oscuros) o sombra difusa de contacto (cristal claro).
    if (darkLook) {
        val strength = (if (look == PillLook.NEON) 0.022f else 0.014f) * (if (full) 0.8f + 0.5f * sin(t * twoPi) else 1f)
        for (i in 20 downTo 1) {
            val g = i * 1.3.dp.toPx()
            drawRoundRect(glow.copy(alpha = strength * (21 - i) / 10f), Offset(-g / 2, -g / 2), Size(w + g, h + g), CornerRadius(r + g / 2), style = Stroke(1.6.dp.toPx()))
        }
    } else {
        // Capas muy tenues que se ensanchan: una sombra sin bordes, desplazada hacia abajo.
        val baseW = w - 24.dp.toPx()
        val baseH = h * 0.55f
        val dy = 8.dp.toPx()
        for (i in 1..14) {
            val g = i * 1.7.dp.toPx()
            drawRoundRect(
                bottom.copy(alpha = 0.012f), Offset((w - baseW) / 2 - g / 2, h - baseH + dy - g / 2), Size(baseW + g, baseH + g), CornerRadius(baseH / 2 + g / 2),
            )
        }
        if (full) {
            val pulse = 0.55f + 0.45f * sin(t * twoPi)
            drawRoundRect(
                Brush.radialGradient(listOf(bottom.copy(alpha = 0.28f * pulse), Color.Transparent), center = Offset(w / 2, h / 2), radius = w * 0.6f),
                Offset(-12.dp.toPx(), -12.dp.toPx()), Size(w + 24.dp.toPx(), h + 24.dp.toPx()), CornerRadius(r + 12.dp.toPx()),
            )
        }
    }

    // Cuerpo del cristal.
    val body = when (look) {
        PillLook.GLASS -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.88f), Color.White.copy(alpha = 0.55f), top.copy(alpha = 0.22f)))
        PillLook.EMERALD_GOLD -> Brush.verticalGradient(listOf(Color(0xFF0E4A2E), Color(0xFF0A3B25), Color(0xFF062A1A)))
        PillLook.DARK_GLASS -> Brush.verticalGradient(listOf(Color(0xFF2E2147), Color(0xFF21173A), Color(0xFF1A1230)))
        PillLook.NEON -> Brush.verticalGradient(listOf(Color(0xFF0F2B42), Color(0xFF0A1F33), Color(0xFF071726)))
    }
    drawPath(shape, body)

    // Líquido: dos ondas que avanzan (la trasera desfasada) y cuya altura «respira», como en las cápsulas de siempre.
    if (level > 0.003f) clipPath(shape) {
        val phase = t * twoPi
        val amp = h * 0.045f * (0.6f + 0.4f * sin(phase))
        val y0 = h * (1f - level)
        fun surface(x: Float, shift: Float, k: Float, scale: Float) = y0 + amp * scale * sin((x / w) * k * twoPi + phase + shift)
        fun wave(shift: Float, k: Float, scale: Float): Path = Path().apply {
            moveTo(-2f, h + 2f)
            var x = -2f
            val step = w / 48f
            while (x <= w + 2f) { lineTo(x, surface(x, shift, k, scale)); x += step }
            lineTo(w + 2f, surface(w + 2f, shift, k, scale))
            lineTo(w + 2f, h + 2f); close()
        }
        drawPath(wave(PI.toFloat() * 0.8f, 1.1f, 0.8f), Brush.verticalGradient(listOf(top.copy(alpha = 0.55f), bottom.copy(alpha = 0.45f)), startY = y0 - amp * 2, endY = h))
        drawPath(wave(0f, 1.35f, 1f), Brush.verticalGradient(listOf(top, bottom), startY = y0 - amp, endY = h))
        // Sombra interior en el fondo del líquido.
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)), startY = h * 0.78f, endY = h))
        // Menisco: línea blanca fina en cristal claro; luminosa (con halo) en los acabados oscuros.
        val crest = Path().apply {
            var x = 0f
            moveTo(x, surface(x, 0f, 1.35f, 1f))
            while (x <= w) { lineTo(x, surface(x, 0f, 1.35f, 1f) + 1.2f * density); x += w / 48f }
        }
        if (darkLook) {
            drawPath(crest, glow.copy(alpha = 0.28f), style = Stroke(7.dp.toPx()))
            drawPath(crest, glow.copy(alpha = 0.95f), style = Stroke(2.dp.toPx()))
        } else drawPath(crest, Color.White.copy(alpha = 0.7f), style = Stroke(1.6.dp.toPx()))
        // Burbujas: suben desde el fondo hasta la superficie a distintas velocidades, con vaivén y creciendo al subir.
        val seeds = floatArrayOf(0.14f, 0.27f, 0.39f, 0.52f, 0.63f, 0.74f, 0.85f, 0.93f)
        val scale = (h / 120.dp.toPx()).coerceIn(0.75f, 1.3f)
        // Las burbujas viven dentro del cristal: recortadas a la forma interior (6 dp hacia dentro) y lejos de los bordes.
        val ins = 6.dp.toPx()
        val inner = Path().apply { addRoundRect(RoundRect(ins, ins, w - ins, h - ins, CornerRadius((r - ins).coerceAtLeast(1f)))) }
        clipPath(inner) {
            seeds.forEachIndexed { i, fx ->
                val speed = 0.6f + (i % 3) * 0.25f
                val pr = if (bubbles) ((t * speed) + i * 0.173f) % 1f else (0.25f + i * 0.09f) % 1f
                val span = if (w > h) 0.76f else 0.5f
                val bx = w * ((1f - span) / 2f + span * fx) + sin((pr * 6 + i) * PI.toFloat()) * 2.2f * density
                val surfaceY = surface(bx, 0f, 1.35f, 1f)
                val startY = h - 10.dp.toPx() - (if (w > h) 0f else r * 0.35f)
                val by = startY - (startY - surfaceY) * pr
                val br = (1.6f + (i % 4) * 1.3f).dp.toPx() * scale * (0.6f + 0.4f * pr)
                // Se desvanecen al acercarse a la superficie.
                val fade = ((by - br - surfaceY - 4.dp.toPx()) / 8.dp.toPx()).coerceIn(0f, 1f)
                if (fade > 0f) {
                    drawCircle(Color.White.copy(alpha = 0.16f * fade), br, Offset(bx, by))
                    drawCircle(Color.White.copy(alpha = 0.6f * fade), br, Offset(bx, by), style = Stroke(0.9.dp.toPx()))
                    drawCircle(Color.White.copy(alpha = 0.7f * fade), br * 0.28f, Offset(bx - br * 0.35f, by - br * 0.35f))
                }
            }
        }
    }

    // Reflejo: brillo suave arriba en el cristal claro (en los acabados oscuros, sin reflejo: el halo basta).
    if (!darkLook) drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0f)), startY = h * 0.06f, endY = h * 0.34f),
        Offset(r * 0.55f, h * 0.06f), Size((w - r * 1.1f).coerceAtLeast(1f), h * 0.26f), CornerRadius(h * 0.13f),
    )

    // Borde.
    val sw = 2.dp.toPx()
    when (look) {
        PillLook.GLASS -> {
            drawRoundRect(Color.White.copy(alpha = 0.95f), Offset(sw / 2, sw / 2), Size(w - sw, h - sw), CornerRadius(r - sw / 2), style = Stroke(sw))
            drawRoundRect(bottom.copy(alpha = 0.18f), style = Stroke(1.dp.toPx()), cornerRadius = corner)
        }
        PillLook.EMERALD_GOLD -> drawRoundRect(
            Brush.linearGradient(listOf(Color(0xFFF4DE9C), Color(0xFFB8892E), Color(0xFFF1D38A), Color(0xFF9C7221))),
            Offset(sw * 0.75f, sw * 0.75f), Size(w - sw * 1.5f, h - sw * 1.5f), CornerRadius(r - sw), style = Stroke(sw * 1.5f),
        )
        PillLook.DARK_GLASS -> drawRoundRect(
            Brush.verticalGradient(listOf(rim.copy(alpha = 0.95f), rim.copy(alpha = 0.35f), rim.copy(alpha = 0.8f))),
            Offset(sw / 2, sw / 2), Size(w - sw, h - sw), CornerRadius(r - sw / 2), style = Stroke(sw),
        )
        PillLook.NEON -> drawRoundRect(rim, Offset(sw / 2, sw / 2), Size(w - sw, h - sw), CornerRadius(r - sw / 2), style = Stroke(sw))
    }

    // Destellos al llegar al 100 %, como en las cápsulas de siempre.
    if (full) repeat(5) { i ->
        val a = (i / 5f + t * 0.15f) * twoPi
        // En el líquido: repartidos a lo ancho, entre la superficie y el fondo, lejos del texto de arriba.
        val c = if (sparklesInLiquid) Offset(w * (0.2f + 0.6f * ((i / 5f + t * 0.15f) % 1f)), h * (1f - level * (0.35f + 0.1f * ((i % 2).toFloat()))))
            else Offset(w / 2 + cos(a) * w * 0.42f, h / 2 + sin(a) * h * 0.42f)
        val s = (2.2f + 1.6f * sin((t * 2 + i * 0.37f) * twoPi)).coerceAtLeast(0.4f) * density
        drawRoundRect(Color.White.copy(alpha = 0.95f), Offset(c.x - s * 0.3f, c.y - s * 2f), Size(s * 0.6f, s * 4f), CornerRadius(s))
        drawRoundRect(Color.White.copy(alpha = 0.95f), Offset(c.x - s * 2f, c.y - s * 0.3f), Size(s * 4f, s * 0.6f), CornerRadius(s))
    }
}
