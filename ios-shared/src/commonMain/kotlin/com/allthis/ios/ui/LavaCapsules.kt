package com.allthis.ios.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.theme.EventPalette
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ── Cápsulas de cumpleaños con lámpara de lava (iPhone 0.14, 10-dic) ──
// Pedido del dueño: las cápsulas de los cumpleaños, igual que están (forma, tamaño, borde, cristal, brillo, colores y nivel de
// llenado), pero por dentro como una lámpara de lava. LavaPill y HorizontalLavaCapsule copian el dibujo de LiquidPill y de
// HorizontalCapsule (core-designsystem, código de Android que no se toca) y solo cambian el interior: en vez de la ola con
// burbujas o el destello, gotas grandes y blandas que suben, se estiran, se juntan, se separan y bajan (LavaLamp.kt).
// Una sola animación infinita (reloj en segundos); con las animaciones apagadas, las gotas quedan quietas en reposo.

/** Reloj de la lava en segundos (0..[LavaLamp.loopSeconds], cíclico). Quieto en el instante de reposo sin animaciones. */
@Composable
private fun rememberLavaClock(animate: Boolean): State<Float> {
    if (!animate) return remember { mutableFloatStateOf(LavaLamp.restSeconds) }
    val tr = rememberInfiniteTransition(label = "lava")
    return tr.animateFloat(
        0f, LavaLamp.loopSeconds,
        infiniteRepeatable(tween((LavaLamp.loopSeconds * 1000).toInt(), easing = LinearEasing), RepeatMode.Restart), label = "s",
    )
}

/**
 * Como [com.allthis.core.designsystem.capsule.LiquidPill] (misma firma, se cambia una por otra sin tocar nada más) pero con
 * una lámpara de lava dentro: el mismo cristal, borde, halo, reflejo, destellos al 100 % y nivel (que sube con [progress]);
 * dentro, un líquido algo más oscuro y translúcido con gotas de cera de [liquidTop]/[liquidBottom].
 */
@Composable
fun LavaPill(
    progress: Float,
    liquidTop: Color,
    liquidBottom: Color,
    look: PillLook,
    modifier: Modifier = Modifier,
    rim: Color = Color.White,
    glow: Color = rim,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val animate = LocalVisualPrefs.current.animationsEnabled
    val p = progress.coerceIn(0f, 1f)
    // Mismo nivel que LiquidPill: el líquido ocupa como mucho el 43 % inferior y el texto queda sobre el cristal.
    val target = 0.17f + 0.26f * p
    val level = remember { Animatable(if (animate) 0f else target) }
    LaunchedEffect(target, animate) {
        if (animate) level.animateTo(target, tween(1400, easing = FastOutSlowInEasing)) else level.snapTo(target)
    }
    val clock = rememberLavaClock(animate)
    Box(
        modifier
            .semantics { contentDescription = "${(p * 100).toInt()} % del camino" }
            // El reloj se lee al dibujar: cada fotograma solo se vuelve a pintar, no se recompone el contenido.
            .drawBehind { drawLavaPill(level.value, clock.value, animate, p, liquidTop, liquidBottom, look, rim, glow) },
        contentAlignment = contentAlignment,
        content = content,
    )
}

/**
 * [LavaPill] si [lava] (cumpleaños, ver [com.allthis.ios.data.Birthdays.isBirthday]) y si no la
 * [com.allthis.core.designsystem.capsule.LiquidPill] de siempre, con los mismos parámetros: así cambiar una por otra es una línea.
 */
@Composable
fun LavaOrLiquidPill(
    lava: Boolean,
    progress: Float,
    liquidTop: Color,
    liquidBottom: Color,
    look: PillLook,
    modifier: Modifier = Modifier,
    rim: Color = Color.White,
    glow: Color = rim,
    contentAlignment: Alignment = Alignment.Center,
    sparklesInLiquid: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    if (lava) LavaPill(progress, liquidTop, liquidBottom, look, modifier, rim, glow, contentAlignment, content)
    else com.allthis.core.designsystem.capsule.LiquidPill(progress, liquidTop, liquidBottom, look, modifier, rim, glow, contentAlignment, sparklesInLiquid, content)
}

/** [HorizontalLavaCapsule] si [lava] (cumpleaños) y si no la [com.allthis.core.designsystem.capsule.HorizontalCapsule] de siempre. */
@Composable
fun LavaOrLiquidCapsule(lava: Boolean, progress: Float, palette: EventPalette, modifier: Modifier = Modifier) {
    if (lava) HorizontalLavaCapsule(progress, palette, modifier)
    else com.allthis.core.designsystem.capsule.HorizontalCapsule(progress, palette, modifier)
}

private val trackLight = Color(0xFFECE9E2)
private val trackShade = Color(0xFFDCD7CC)

/**
 * Como [com.allthis.core.designsystem.capsule.HorizontalCapsule] (misma firma y misma forma: pista hundida, halo, sombra y brillo
 * superior), pero la parte llena es un líquido translúcido con gotas de lava pequeñas que se desplazan de un extremo a otro.
 */
@Composable
fun HorizontalLavaCapsule(
    progress: Float,
    palette: EventPalette,
    modifier: Modifier = Modifier,
) {
    val animate = LocalVisualPrefs.current.animationsEnabled
    val target = progress.coerceIn(0f, 1f)
    val level = remember { Animatable(if (animate) 0f else target) }
    LaunchedEffect(target, animate) {
        if (animate) level.animateTo(target, tween(1400, easing = FastOutSlowInEasing)) else level.snapTo(target)
    }
    val clock = rememberLavaClock(animate && target > 0f)
    Canvas(
        modifier
            .size(width = 160.dp, height = 16.dp)
            .semantics { contentDescription = "Progreso ${(progress * 100).toInt()} %" },
    ) {
        val h = size.height
        val r = CornerRadius(h / 2)
        // Pista hundida (igual que HorizontalCapsule).
        drawRoundRect(Brush.verticalGradient(listOf(trackShade, trackLight, Color.White)), cornerRadius = r)
        drawRoundRect(Color.White.copy(alpha = 0.9f), cornerRadius = r, style = Stroke(1.dp.toPx()))
        val lv = level.value
        if (lv <= 0.001f) return@Canvas
        val inset = 1.5.dp.toPx()
        val fullW = size.width - inset * 2
        val fillW = max(h - inset * 2, fullW * lv)
        val fillH = h - inset * 2
        val tl = Offset(inset, inset)
        val fr = CornerRadius(fillH / 2)
        // Halo de color.
        drawRoundRect(
            palette.liquidBottom.copy(alpha = 0.18f),
            topLeft = Offset(tl.x - 1.dp.toPx(), tl.y - 1.dp.toPx() + 2.dp.toPx()),
            size = Size(fillW + 2.dp.toPx(), fillH + 2.dp.toPx()),
            cornerRadius = CornerRadius(fillH),
        )
        // Interior: líquido de fondo más oscuro y translúcido…
        val top = palette.liquidTop
        val bottom = palette.liquidBottom
        drawRoundRect(
            Brush.horizontalGradient(
                listOf(lerp(top, bottom, 0.55f).copy(alpha = 0.6f), lerp(bottom, Color.Black, 0.22f).copy(alpha = 0.78f)),
                startX = tl.x, endX = tl.x + fillW,
            ),
            topLeft = tl, size = Size(fillW, fillH), cornerRadius = fr,
        )
        // …y gotas de cera que se desplazan por la parte llena.
        val zone = LavaZone(tl.x, tl.y, tl.x + fillW, tl.y + fillH, ceiling = tl.y)
        val drops = LavaLamp.drops(clock.value, lv, zone, count = 4, rise = false, moving = animate, maxRadius = fillH * 0.4f)
        if (drops.isNotEmpty()) clipPath(Path().apply { addRoundRect(RoundRect(tl.x, tl.y, tl.x + fillW, tl.y + fillH, fr)) }) {
            drawLava(drops, top, bottom, fromY = tl.y, toY = tl.y + fillH, glowAlpha = 0.35f)
        }
        // Volumen: sombra inferior (igual que HorizontalCapsule).
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.10f)), startY = tl.y + fillH * 0.5f, endY = tl.y + fillH),
            topLeft = tl, size = Size(fillW, fillH), cornerRadius = fr,
        )
        // Brillo superior (igual que HorizontalCapsule).
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.65f), Color.White.copy(alpha = 0f)), startY = tl.y, endY = tl.y + fillH * 0.55f),
            topLeft = Offset(tl.x + fillH * 0.35f, tl.y + fillH * 0.12f),
            size = Size(max(0f, fillW - fillH * 0.7f), fillH * 0.38f),
            cornerRadius = CornerRadius(fillH * 0.2f),
        )
    }
}

/**
 * Gotas de cera: un halo blando alrededor de cada una, los puentes entre las cercanas y las gotas, todo con el mismo degradado
 * vertical (de [fromY] a [toY]) para que al juntarse no se note la costura; y un brillo pequeño arriba a la izquierda.
 */
private fun DrawScope.drawLava(drops: List<LavaDrop>, top: Color, bottom: Color, fromY: Float, toY: Float, glowAlpha: Float) {
    // Las colas no llevan halo propio: el de su gota ya las cubre (radio 1,9 r) y así hay la mitad de degradados por fotograma.
    drops.forEach { d ->
        if (d.tail) return@forEach
        val c = Offset(d.x, d.y)
        drawCircle(Brush.radialGradient(listOf(top.copy(alpha = glowAlpha), Color.Transparent), center = c, radius = d.r * 1.9f), d.r * 1.9f, c)
    }
    val wax = Brush.verticalGradient(listOf(top, lerp(top, bottom, 0.6f)), startY = fromY, endY = max(toY, fromY + 1f))
    for (i in drops.indices) for (j in i + 1 until drops.size) {
        val n = LavaLamp.neck(drops[i], drops[j]) ?: continue
        val bridge = Path().apply {
            moveTo(n.p1.x, n.p1.y)
            cubicTo(n.h1.x, n.h1.y, n.h3.x, n.h3.y, n.p3.x, n.p3.y)
            lineTo(n.p4.x, n.p4.y)
            cubicTo(n.h4.x, n.h4.y, n.h2.x, n.h2.y, n.p2.x, n.p2.y)
            close()
        }
        drawPath(bridge, wax)
    }
    drops.forEach { drawCircle(wax, it.r, Offset(it.x, it.y)) }
    drops.forEach { d ->
        if (d.tail) return@forEach
        val c = Offset(d.x - d.r * 0.3f, d.y - d.r * 0.35f)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), center = c, radius = d.r * 0.45f), d.r * 0.45f, c)
    }
}

/** El dibujo de LiquidPill (halo, cristal, reflejo, borde y destellos idénticos) con la lava en lugar de la ola con burbujas. */
private fun DrawScope.drawLavaPill(
    level: Float, seconds: Float, moving: Boolean, progress: Float,
    top: Color, bottom: Color, look: PillLook, rim: Color, glow: Color,
) {
    val w = size.width
    val h = size.height
    val r = min(w, h) / 2f
    val corner = CornerRadius(r)
    val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, corner)) }
    val twoPi = 2f * PI.toFloat()
    val darkLook = look != PillLook.GLASS
    val full = progress >= 1f
    // Reloj del halo y los destellos como en LiquidPill (ciclo de 3,75 s, que divide el bucle de la lava); 0,25 sin animaciones.
    val t = if (moving) (seconds / 3.75f) % 1f else 0.25f

    // Halo exterior luminoso (acabados oscuros) o sombra difusa de contacto (cristal claro).
    if (darkLook) {
        val strength = (if (look == PillLook.NEON) 0.022f else 0.014f) * (if (full) 0.8f + 0.5f * sin(t * twoPi) else 1f)
        for (i in 20 downTo 1) {
            val g = i * 1.3.dp.toPx()
            drawRoundRect(glow.copy(alpha = strength * (21 - i) / 10f), Offset(-g / 2, -g / 2), Size(w + g, h + g), CornerRadius(r + g / 2), style = Stroke(1.6.dp.toPx()))
        }
    } else {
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

    // Interior: lámpara de lava.
    if (level > 0.003f) clipPath(shape) {
        // La superficie sigue ondulando y «respirando», pero despacio (ciclo de 8 s), a juego con la cera.
        val phase = (seconds / 8f) * twoPi
        val amp = h * LavaLamp.surfaceAmp * (0.6f + 0.4f * sin(phase))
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
        // Líquido de fondo: el de la paleta, algo más oscuro y translúcido, para que la cera destaque.
        drawPath(wave(PI.toFloat() * 0.8f, 1.1f, 0.8f), Brush.verticalGradient(listOf(top.copy(alpha = 0.30f), bottom.copy(alpha = 0.28f)), startY = y0 - amp * 2, endY = h))
        val front = wave(0f, 1.35f, 1f)
        drawPath(
            front,
            Brush.verticalGradient(listOf(lerp(top, bottom, 0.55f).copy(alpha = 0.45f), lerp(bottom, Color.Black, 0.22f).copy(alpha = 0.62f)), startY = y0 - amp, endY = h),
        )
        // Gotas de cera: dentro del cristal (6 dp hacia dentro, como las burbujas) y siempre por debajo de la superficie. El techo
        // va bajo el valle más hondo posible de la ola (no el de este instante), para que las gotas no latan con ella.
        val zone = LavaLamp.pillZone(w, h, level, inset = 6.dp.toPx(), margin = 1.5.dp.toPx())
        val drops = LavaLamp.drops(seconds, progress, zone, count = 6, rise = true, moving = moving, maxRadius = h * 0.12f)
        if (drops.isNotEmpty()) clipPath(front) {
            drawLava(drops, top, bottom, fromY = zone.ceiling, toY = zone.bottom, glowAlpha = if (darkLook) 0.55f else 0.45f)
        }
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
    }

    // Reflejo: brillo suave arriba en el cristal claro.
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

    // Destellos al llegar al 100 %, como en LiquidPill.
    if (full) repeat(5) { i ->
        val a = (i / 5f + t * 0.15f) * twoPi
        val c = Offset(w / 2 + cos(a) * w * 0.42f, h / 2 + sin(a) * h * 0.42f)
        val s = (2.2f + 1.6f * sin((t * 2 + i * 0.37f) * twoPi)).coerceAtLeast(0.4f) * density
        drawRoundRect(Color.White.copy(alpha = 0.95f), Offset(c.x - s * 0.3f, c.y - s * 2f), Size(s * 0.6f, s * 4f), CornerRadius(s))
        drawRoundRect(Color.White.copy(alpha = 0.95f), Offset(c.x - s * 2f, c.y - s * 0.3f), Size(s * 4f, s * 0.6f), CornerRadius(s))
    }
}
