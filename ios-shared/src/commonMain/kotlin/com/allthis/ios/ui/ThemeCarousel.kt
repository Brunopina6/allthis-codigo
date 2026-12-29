package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/**
 * Selector de tema en carrusel (Bruno, 17-dic): se desliza de lado, se ven los vecinos, los puntos dicen dónde estás y nada cambia
 * hasta tocar «Aplicar». «Cancelar» vuelve al tema en uso. Con las animaciones apagadas, los saltos son directos.
 */
@Composable
internal fun ThemeCarousel(currentKey: String, onApply: (String) -> Unit) {
    val themes = remember { IosThemes.all }
    val inUse = themes.indexOfFirst { it.key == currentKey }.coerceAtLeast(0)
    val pager = rememberPagerState(inUse) { themes.size }
    val scope = rememberCoroutineScope()
    val animate = LocalVisualPrefs.current.animationsEnabled
    fun goTo(i: Int) = scope.launch { if (animate) pager.animateScrollToPage(i) else pager.scrollToPage(i) }
    // Si el tema cambia por otro camino (una copia restaurada), el carrusel se coloca en él.
    // Solo si hace falta: tras «Aplicar» ya se está en él (moverse en mitad del cambio de tema rompía la composición).
    LaunchedEffect(inUse) { if (pager.currentPage != inUse) pager.scrollToPage(inUse) }
    val shown = themes[pager.currentPage]

    AllThisCard(Modifier.fillMaxWidth().testTag("carrusel-temas"), contentPadding = PaddingValues(vertical = 16.dp)) {
        HorizontalPager(
            pager,
            contentPadding = PaddingValues(horizontal = 72.dp),
            pageSpacing = 14.dp,
            modifier = Modifier.fillMaxWidth().height(300.dp),
        ) { i ->
            val t = themes[i]
            val away = (pager.currentPage - i + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            ThemePreview(
                t, inUse = t.key == currentKey,
                modifier = Modifier.graphicsLayer { val s = 1f - 0.1f * away; scaleX = s; scaleY = s; alpha = 1f - 0.4f * away }
                    .pressable(role = Role.RadioButton) { if (i != pager.currentPage) goTo(i) }
                    .testTag("tema-${t.key}")
                    .semantics { selected = t.key == currentKey },
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            ArrowButton(left = true, enabled = pager.currentPage > 0) { goTo(pager.currentPage - 1) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(shown.name, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.testTag("tema-visto"))
                Text(themeKind(shown) + if (shown.key == currentKey) " · en uso" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            ArrowButton(left = false, enabled = pager.currentPage < themes.lastIndex) { goTo(pager.currentPage + 1) }
        }
        Dots(pager, themes.size)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (shown.key == currentKey) Text("Desliza para ver los demás temas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
            else {
                SubtleButton("Cancelar", { goTo(inUse) }, Modifier.weight(1f).testTag("tema-cancelar"))
                PrimaryButton("Aplicar ${shown.name}", { onApply(shown.key) }, Modifier.weight(1.4f).testTag("tema-aplicar"))
            }
        }
    }
}

private fun themeKind(t: AppTheme): String =
    (if (GlassThemes.isGlass(t.key)) "Cristal" else if (FinishThemes.of(t) == Finish.RELIEF) "Relieve" else "Clásico de AllThis") + if (t.isDark) " · oscuro" else " · claro"

@Composable
private fun ArrowButton(left: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(if (enabled) AllThisColors.SurfaceSubtle else Color.Transparent)
            .pressable(enabled, onClick = onClick).testTag(if (left) "tema-anterior" else "tema-siguiente")
            .clearAndSetSemantics { contentDescription = if (left) "Tema anterior" else "Tema siguiente"; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Icon(AllThisIcons.Arrow, null, tint = if (enabled) AllThisColors.Ink else AllThisColors.InkMuted.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp).graphicsLayer { if (left) rotationZ = 180f })
    }
}

@Composable
private fun Dots(pager: PagerState, count: Int) {
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { stateDescription = "Tema ${pager.currentPage + 1} de $count" }.testTag("tema-puntos"),
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(count) { i ->
            val on = i == pager.currentPage
            Box(Modifier.padding(horizontal = 3.dp).size(if (on) 16.dp else 6.dp, 6.dp).clip(CircleShape)
                .background(if (on) AllThisColors.Sage else AllThisColors.OutlineStrong))
        }
    }
}

/**
 * Inicio en pequeño con los colores del tema [t] (no del activo): fondo, marca, «Seguir donde lo dejaste», cápsula con su
 * líquido, las tres fichas y la barra. Son formas de muestra, sin datos de nadie.
 */
@Composable
private fun ThemePreview(t: AppTheme, inUse: Boolean, modifier: Modifier = Modifier) {
    val spec = GlassThemes.spec(t.key)
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier.fillMaxSize().clip(shape)
            .then(if (spec != null) Modifier.glassBackground(spec) else if (FinishThemes.of(t) == Finish.CLEAR) Modifier.clearBackground(t) else Modifier.background(Brush.verticalGradient(listOf(t.background, t.backgroundAlt))))
            .border(if (inUse) 2.5.dp else 1.dp, if (inUse) t.accent else t.outlineStrong, shape)
            .semantics(mergeDescendants = true) { contentDescription = "Vista previa del tema ${t.name}" },
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoMark(LocalLogo.current, 18.dp)
                Spacer(Modifier.width(5.dp))
                val name = spec?.name
                Text("AllThis", style = if (name != null && name.size > 1) TextStyle(brush = Brush.linearGradient(name), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    else TextStyle(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = name?.firstOrNull() ?: t.heading))
                Spacer(Modifier.weight(1f))
                repeat(3) { Box(Modifier.padding(start = 3.dp).size(14.dp).clip(CircleShape).background(t.surfaceSubtle.copy(alpha = if (spec != null) 0.35f else 1f)).border(0.6.dp, t.outlineStrong, CircleShape)) }
            }
            Text("Buenas tardes", style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = t.heading))
            MiniCard(t, spec, Modifier.fillMaxWidth().height(30.dp))
            // Cápsula con el líquido del tema.
            val pill = RoundedCornerShape(50)
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(pill)
                    .background(if (spec != null) Brush.verticalGradient(listOf(spec.cardTop, spec.cardBottom)) else Brush.verticalGradient(listOf(t.surface, t.surface)))
                    .then(if (spec != null) Modifier.glassPillOverlay(spec, 0.5f) else Modifier.border(1.dp, t.outline, pill)),
            ) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp).background(Brush.verticalGradient(listOf(t.liquidTop.copy(alpha = 0.85f), t.liquidBottom))))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(t.pastels.lavender, t.pastels.peach, t.pastels.teal).forEach { c -> MiniCard(t, spec, Modifier.weight(1f).height(40.dp), tint = c) }
            }
            Spacer(Modifier.weight(1f))
            MiniCard(t, spec, Modifier.fillMaxWidth().height(26.dp), round = true) {
                Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    repeat(5) { k -> Box(Modifier.size(if (k == 2) 14.dp else 8.dp).clip(CircleShape).background(if (k == 2) t.accent else t.inkSoft.copy(alpha = 0.6f))) }
                }
            }
        }
    }
}

@Composable
private fun MiniCard(t: AppTheme, spec: GlassSpec?, modifier: Modifier, tint: Color? = null, round: Boolean = false, content: @Composable () -> Unit = {}) {
    val shape = when {
        round -> RoundedCornerShape(50)
        spec?.cut == GlassCut.FACETED -> androidx.compose.foundation.shape.CutCornerShape(6.dp)
        else -> RoundedCornerShape(10.dp)
    }
    val decor = spec?.let { cardDecorOf(it, tint, 10.dp) }
    Box(
        if (decor != null) modifier.clip(shape).background(decor.fill).border(1.dp, decor.border, shape) else modifier.miniPiece(t, shape, tint),
    ) { content() }
}
