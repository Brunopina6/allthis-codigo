package com.allthis.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.allthis.core.data.prefs.UserPrefs
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeTints
import com.allthis.core.designsystem.theme.tinted
import java.io.File
import kotlinx.coroutines.delay

/** Tu nombre y tu foto (para el saludo y la cabecera de Inicio). Solo se guardan en este móvil. */
@Composable
internal fun ProfileSection(p: UserPrefs, vm: SettingsViewModel) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.setAvatar(context, it) } }
    var name by remember { mutableStateOf(p.userName) }
    LaunchedEffect(p.userName) { if (name.isBlank()) name = p.userName }
    LaunchedEffect(name) { delay(400); if (name.trim() != p.userName) vm.setUserName(name) }
    FormSection("Tu perfil") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val photo = p.avatarPath?.let(::File)?.takeIf { it.exists() }
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(AllThisColors.SageContainer).border(2.dp, AllThisColors.Outline, CircleShape)
                    .pressable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .semantics { contentDescription = "Elegir foto de perfil"; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                if (photo != null) AsyncImage(photo, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(AllThisIcons.Photo, null, tint = AllThisColors.SageDark, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                SubtleButton(if (photo != null) "Cambiar foto" else "Elegir foto", { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, icon = AllThisIcons.Photo)
                if (photo != null) SubtleButton("Quitar foto", { vm.removeAvatar(context) }, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            }
        }
        Spacer(Modifier.height(10.dp))
        AllThisTextField(name, { name = it.take(40) }, "Tu nombre", placeholder = "Para saludarte en Inicio", supporting = "Solo se guarda en este móvil")
    }
}

/** Selector de tema: cambia los colores de toda la app y la distribución de Inicio y de la barra inferior. */
@Composable
internal fun ThemeSection(p: UserPrefs, vm: SettingsViewModel) {
    FormSection("Tema") {
        Text("Cambia los colores de toda la app y el diseño de Inicio. Tus datos no cambian.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppThemes.all.filter { it.key != AppThemes.Classic.key }.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { t -> ThemeCard(ThemeTints.apply(t, p.themeTints), t.key == p.appTheme, Modifier.weight(1f)) { vm.setAppTheme(t.key) } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            // El diseño de siempre, en una fila propia: sus colores coinciden con Salvia, pero no su Inicio.
            ClassicRow(p.appTheme == AppThemes.Classic.key) { vm.setAppTheme(AppThemes.Classic.key) }
        }
        // Tonos del tema elegido: colores de la misma familia para el acento y el líquido de las cápsulas.
        val base = AppThemes.byKey(p.appTheme)
        val tints = ThemeTints.forTheme(base.key)
        if (tints.isNotEmpty()) {
            val chosen = ThemeTints.parse(p.themeTints)[base.key] ?: "orig"
            Spacer(Modifier.height(16.dp))
            Text("Tono de ${base.name}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Text("Cambia el color del acento y del líquido de las cápsulas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                tints.forEach { tint -> TintSwatch(base.tinted(tint), tint.name, tint.key == chosen) { vm.setThemeTint(p.themeTints, base.key, tint.key) } }
            }
        }
    }
}

/** Muestra de tono: una gota con el líquido de ese tono y su nombre. */
@Composable
private fun TintSwatch(t: AppTheme, name: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(74.dp).clip(RoundedCornerShape(16.dp)).pressable(role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { this.selected = selected; contentDescription = "Tono $name" }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp)) {
            Box(
                Modifier.size(50.dp).align(Alignment.Center).clip(CircleShape).border(if (selected) 3.dp else 1.dp, if (selected) t.accent else AllThisColors.Outline, CircleShape)
                    .padding(if (selected) 5.dp else 3.dp).clip(CircleShape).background(t.surface),
            ) { Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(22.dp).background(Brush.verticalGradient(listOf(t.liquidTop, t.liquidBottom)))) }
            // Insignia rellena, como la de las tarjetas de tema.
            if (selected) Box(
                Modifier.align(Alignment.TopEnd).size(21.dp).clip(CircleShape).background(AllThisColors.Surface).padding(2.dp).clip(CircleShape).background(t.accent),
                contentAlignment = Alignment.Center,
            ) { Icon(AllThisIcons.Check, null, tint = t.onAccent, modifier = Modifier.size(12.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = TextStyle(fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), color = AllThisColors.Ink, maxLines = 1)
    }
}

/** Miniatura del tema con sus propios colores (no con los del tema activo). */
@Composable
private fun ThemeCard(t: AppTheme, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.clip(shape).background(t.background).border(if (selected) 2.5.dp else 1.dp, if (selected) AllThisColors.Sage else AllThisColors.Outline, shape)
            .pressable(role = Role.RadioButton, onClick = onClick).semantics(mergeDescendants = true) { this.selected = selected; contentDescription = "Tema ${t.name}" + if (t.isDark) ", oscuro" else "" }
            .padding(12.dp),
    ) {
        // Mini cápsula con líquido.
        Box(Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(50)).background(t.surface).border(1.dp, t.outline, RoundedCornerShape(50))) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(13.dp).background(Brush.verticalGradient(listOf(t.liquidTop, t.liquidBottom))))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(t.accent, t.accentContainer, t.surface, t.ink).forEach { c -> Box(Modifier.size(14.dp).clip(CircleShape).background(c).border(0.5.dp, t.outline, CircleShape)) }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.name, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = t.ink, modifier = Modifier.weight(1f))
            if (selected) Box(Modifier.size(22.dp).clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
                Icon(AllThisIcons.Check, null, tint = t.onAccent, modifier = Modifier.size(14.dp))
            }
        }
        Text(if (t.isDark) "Oscuro" else "Claro", style = MaterialTheme.typography.labelSmall, color = t.inkSoft)
    }
}

/** Fila del diseño clásico: el Inicio de siempre con la letra manuscrita. */
@Composable
private fun ClassicRow(selected: Boolean, onClick: () -> Unit) {
    val t = AppThemes.Classic
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(t.background).border(if (selected) 2.5.dp else 1.dp, if (selected) AllThisColors.Sage else AllThisColors.Outline, shape)
            .pressable(role = Role.RadioButton, onClick = onClick).semantics(mergeDescendants = true) { this.selected = selected; contentDescription = "Diseño clásico" }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AllThisIcons.Home, null, tint = t.accentDark, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Clásico", style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = t.ink)
            Text("El diseño de siempre de AllThis", style = MaterialTheme.typography.labelSmall, color = t.inkSoft)
        }
        if (selected) Box(Modifier.size(22.dp).clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
            Icon(AllThisIcons.Check, null, tint = t.onAccent, modifier = Modifier.size(14.dp))
        }
    }
}
