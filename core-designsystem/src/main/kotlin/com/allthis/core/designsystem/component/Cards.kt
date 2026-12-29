package com.allthis.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import com.allthis.core.designsystem.theme.Radii

/** Sombra suave y cálida usada por tarjetas y teselas. */
fun Modifier.softShadow(elevation: Dp = 10.dp, shape: Shape = RoundedCornerShape(Radii.lg)): Modifier =
    this.shadow(
        elevation = elevation,
        shape = shape,
        ambientColor = AllThisColors.Shadow.copy(alpha = if (AllThisColors.isDark) 0.45f else 0.10f),
        spotColor = AllThisColors.Shadow.copy(alpha = if (AllThisColors.isDark) 0.6f else 0.16f),
    )

/** Clic con escala y háptica configurable. [role]: un botón, salvo que sea una casilla, una pestaña… Lo dice TalkBack; en el iPhone Compose solo traduce botón, lista, imagen e interruptor, así que el estado va además en `selected` o en la descripción. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, role: Role? = Role.Button, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val prefs = LocalVisualPrefs.current
    val haptics = LocalHapticFeedback.current
    val scale by animateFloatAsState(if (pressed && prefs.animationsEnabled) 0.97f else 1f, spring(stiffness = 700f), label = "press")
    return this
        .scale(scale)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = role) {
            if (prefs.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/** true dentro de una tarjeta: una tarjeta anidada se funde con la de fuera (sin doble borde ni doble sombra). */
val LocalInsideCard = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Acabado opcional de las tarjetas: relleno translúcido, borde de colores y forma propia (temas de cristal del iPhone, 17-dic).
 * Sin él (null, lo normal y siempre en Android) la tarjeta es la de siempre. [shadow] 0: sin sombra (se vería a través del cristal).
 */
@androidx.compose.runtime.Immutable
data class CardDecor(
    val fill: androidx.compose.ui.graphics.Brush,
    val border: androidx.compose.ui.graphics.Brush,
    val shape: Shape,
    val borderWidth: Dp = 1.dp,
    val shadow: Dp = 0.dp,
    /** El acabado entero, en vez de la sombra, el relleno y el borde (Inicio del iPhone, 29-dic). */
    val piece: Modifier? = null,
)

val LocalCardDecor = androidx.compose.runtime.staticCompositionLocalOf<CardDecor?> { null }

@Composable
fun AllThisCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val decor = LocalCardDecor.current
    if (decor != null && !LocalInsideCard.current) {
        Column(
            modifier
                .then(decor.piece ?: (if (decor.shadow > 0.dp) Modifier.softShadow(decor.shadow, decor.shape) else Modifier)
                    .clip(decor.shape)
                    .background(decor.fill)
                    .border(decor.borderWidth, decor.border, decor.shape))
                .then(if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier)
                .padding(contentPadding),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(LocalInsideCard provides true) { content() }
        }
        return
    }
    val shape = RoundedCornerShape(Radii.xl)
    if (LocalInsideCard.current) {
        Column(
            modifier.then(if (onClick != null) Modifier.clip(shape).pressable(onClick = onClick) else Modifier).padding(vertical = 4.dp),
            content = content,
        )
        return
    }
    Column(
        modifier
            .softShadow(8.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, AllThisColors.Outline.copy(alpha = 0.5f), shape)
            .then(if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier)
            .padding(contentPadding),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalInsideCard provides true) { content() }
    }
}

@Composable
fun SectionHeader(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconTint: androidx.compose.ui.graphics.Color = AllThisColors.SageDark,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(30.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 22.sp), color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Píldora de contexto (p. ej. «Vie, 24 de ene» o «En 4 días»). */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = AllThisColors.SurfaceSubtle,
    content: Color = AllThisColors.InkSoft,
    icon: ImageVector? = null,
    maxLines: Int = 1,
) {
    Row(
        modifier.clip(RoundedCornerShape(Radii.pill)).background(container).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = content, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = content, maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** Tesela de acceso a módulo con fondo pastel (rejilla del menú principal). */
@Composable
fun ModuleTile(
    label: String,
    icon: ImageVector,
    container: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Radii.lg)
    Box(
        modifier
            .softShadow(5.dp, shape)
            .clip(shape)
            .background(container)
            .border(1.dp, AllThisColors.Surface.copy(alpha = 0.7f), shape)
            .pressable(onClick = onClick)
            .padding(vertical = 16.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(34.dp))
            // Se encoge en vez de cortarse con «…» cuando el tamaño de letra del sistema es grande.
            BasicText(
                label, style = MaterialTheme.typography.labelLarge.copy(color = AllThisColors.Ink), maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize),
            )
        }
        if (badge != null) {
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall,
                color = AllThisColors.InkSoft,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-10).dp).clip(RoundedCornerShape(Radii.pill)).background(AllThisColors.Surface.copy(alpha = 0.8f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** Icono dentro de un contenedor pastel redondeado (listas de eventos). */
@Composable
fun IconBadge(icon: ImageVector, container: Color, tint: Color, modifier: Modifier = Modifier, size: Dp = 46.dp) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(Radii.md)).background(container),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.55f)) }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        IconBadge(icon, AllThisColors.SageContainer, AllThisColors.SageDark, size = 64.dp)
        WordText(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action?.invoke()
    }
}

/** Insignia por tipo de archivo (PDF, imagen, enlace, otros) con colores pastel. */
@Composable
fun FileTypeBadge(mime: String?, isLink: Boolean = false, modifier: Modifier = Modifier, size: Dp = 46.dp) {
    val (icon, container, tint) = when {
        isLink -> Triple(com.allthis.core.designsystem.icon.AllThisIcons.Link, AllThisColors.BlueContainer, AllThisColors.Blue)
        mime == "application/pdf" -> Triple(com.allthis.core.designsystem.icon.AllThisIcons.Pdf, AllThisColors.PinkContainer, AllThisColors.Pink)
        mime?.startsWith("image/") == true -> Triple(com.allthis.core.designsystem.icon.AllThisIcons.Image, AllThisColors.TealContainer, AllThisColors.Teal)
        mime?.startsWith("text/") == true -> Triple(com.allthis.core.designsystem.icon.AllThisIcons.Text, AllThisColors.YellowContainer, AllThisColors.Yellow)
        else -> Triple(com.allthis.core.designsystem.icon.AllThisIcons.Attach, AllThisColors.LavenderContainer, AllThisColors.Lavender)
    }
    IconBadge(icon, container, tint, modifier, size)
}

/** Tamaño legible en español: «1,2 MB». */
fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> decimalEs(bytes / 1024.0, 0) + " KB"
    bytes < 1024L * 1024 * 1024 -> decimalEs(bytes / 1048576.0, 1) + " MB"
    else -> decimalEs(bytes / 1073741824.0, 2) + " GB"
}

/** Número con [decimals] decimales y coma decimal, redondeando como String.format (mitad hacia arriba). Sin java: también lo usa iPhone. */
internal fun decimalEs(value: Double, decimals: Int): String {
    var factor = 1L
    repeat(decimals) { factor *= 10 }
    val scaled = kotlin.math.floor(value * factor + 0.5).toLong()
    if (decimals == 0) return scaled.toString()
    return "${scaled / factor},${(scaled % factor).toString().padStart(decimals, '0')}"
}


/**
 * Panel de contenido bloqueado (app, módulo protegido o bóveda). No muestra nada del contenido protegido.
 */
@Composable
fun LockedPanel(title: String, message: String, onUnlock: () -> Unit, modifier: Modifier = Modifier, error: String? = null, buttonLabel: String = "Desbloquear") {
    // Centrado si cabe y, si no (móvil pequeño con la letra grande), se desplaza: antes el botón de desbloquear quedaba fuera de la pantalla.
    Box(modifier.fillMaxSize().background(AllThisColors.Background), contentAlignment = Alignment.Center) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AllThisMark(size = 64.dp)
        Spacer(Modifier.height(24.dp))
        IconBadge(com.allthis.core.designsystem.icon.AllThisIcons.Lock, AllThisColors.SageContainer, AllThisColors.SageDark, size = 56.dp)
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(error, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Danger, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Spacer(Modifier.height(28.dp))
        PrimaryButton(buttonLabel, onUnlock, icon = com.allthis.core.designsystem.icon.AllThisIcons.Fingerprint)
    }
    }
}
