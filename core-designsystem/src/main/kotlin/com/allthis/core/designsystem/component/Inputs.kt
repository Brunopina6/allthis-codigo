package com.allthis.core.designsystem.component

import androidx.compose.material.icons.automirrored.outlined.ArrowBack

import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import kotlinx.coroutines.delay

/**
 * Hora actual que se actualiza cada [intervalMs] SOLO mientras la pantalla está visible
 * (se suspende en segundo plano para ahorrar batería).
 */
@Composable
fun rememberNow(intervalMs: Long = 60_000L): State<Long> {
    val state = remember { mutableLongStateOf(nowMillis()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(intervalMs, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = nowMillis()
                state.longValue = now
                delay(intervalMs - (now % intervalMs) + 5)
            }
        }
    }
    return state
}

@Composable
fun AllThisTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    placeholder: String? = null,
    leading: ImageVector? = null,
    password: Boolean = false,
    supporting: String? = null,
    isError: Boolean = false,
    /** Teclado numérico para importes y cantidades. */
    number: Boolean = false,
    /** Botones a la derecha del campo (dictado, lector QR…). */
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = if (password) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false) else if (number) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal) else androidx.compose.foundation.text.KeyboardOptions.Default,
        supportingText = supporting?.let { { Text(it) } },
        isError = isError,
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = AllThisColors.InkMuted) } },
        leadingIcon = leading?.let { { Icon(it, null, tint = AllThisColors.InkSoft) } },
        trailingIcon = trailing,
        singleLine = singleLine,
        minLines = minLines,
        shape = RoundedCornerShape(Radii.md),
        modifier = modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AllThisColors.Sage,
            unfocusedBorderColor = AllThisColors.Outline,
            focusedContainerColor = AllThisColors.Surface,
            unfocusedContainerColor = AllThisColors.Surface,
            focusedLabelColor = AllThisColors.SageDark,
            cursorColor = AllThisColors.SageDark,
        ),
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val shape = RoundedCornerShape(Radii.lg)
    Button(
        onClick = onClick,
        enabled = enabled,
        // Altura mínima, no fija: con letra grande el texto ocupa dos líneas y antes se cortaba.
        modifier = modifier.heightIn(min = 54.dp)
            .then(
                if (enabled) Modifier
                    .shadow(6.dp, shape, ambientColor = AllThisColors.SageDeep.copy(alpha = 0.18f), spotColor = AllThisColors.SageDeep.copy(alpha = 0.28f))
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(AllThisColors.Sage, AllThisColors.SageDark)), shape)
                else Modifier,
            ),
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = AllThisColors.OnAccent),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 6.dp),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        WordText(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
fun SubtleButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = AllThisColors.SageDark, icon: ImageVector? = null, enabled: Boolean = true) {
    val tint = if (enabled) color else AllThisColors.InkMuted
    TextButton(onClick = onClick, modifier = modifier, enabled = enabled) {
        if (icon != null) { Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        WordText(text, color = tint, style = MaterialTheme.typography.labelLarge)
    }
}

/** Nombre que dicen VoiceOver y TalkBack en un control que no lleva su texto dentro (un interruptor al lado de su título). */
fun Modifier.spokenName(name: String): Modifier = semantics { contentDescription = name }

/** Fila de ajuste con interruptor. */
@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, subtitle: String? = null, enabled: Boolean = true) {
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            WordText(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) AllThisColors.Ink else AllThisColors.InkMuted)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.spokenName(title),
            colors = SwitchDefaults.colors(checkedTrackColor = AllThisColors.Sage, checkedThumbColor = AllThisColors.OnAccent, uncheckedBorderColor = AllThisColors.OutlineStrong),
        )
    }
}

/** Fila de selección tipo «chip» con varias opciones. */
@Composable
fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    // El margen separa dos grupos seguidos: cada opción conserva 44 puntos para el dedo.
    androidx.compose.foundation.layout.FlowRow(modifier.padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o == selected
            Box(
                Modifier.clip(RoundedCornerShape(Radii.pill))
                    .background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                    .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.pill))
                    .pressable { onSelect(o) }
                    // No solo por el color: el lector de pantalla dice cuál está elegida.
                    .semantics { this.selected = sel }
                    // 40 de alto y 8 entre filas: 48 puntos para el dedo sin que se pisen.
                    .heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { WordText(label(o), style = MaterialTheme.typography.labelLarge, color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft) }
        }
    }
}

@Composable
fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(40.dp).clip(CircleShape).background(color)
            .border(if (selected) 3.dp else 1.dp, if (selected) AllThisColors.SageDeep else Color.White, CircleShape)
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { if (selected) Icon(com.allthis.core.designsystem.icon.AllThisIcons.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
}

@Composable
fun FormSection(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp).semantics { heading() })
        AllThisCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) { content() }
    }
}

/** Queda poco alto (móvil pequeño con el teclado puesto): el título va en una línea para dejar sitio a lo que se escribe. */
val LocalLowScreen = androidx.compose.runtime.compositionLocalOf { false }

@Composable
fun ScreenTopBar(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, icon: ImageVector? = null, actions: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = if (onBack != null) 8.dp else 2.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(Modifier.size(44.dp).clip(CircleShape).pressable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowBack, "Volver", tint = AllThisColors.Ink)
            }
        }
        if (icon != null) { Icon(icon, null, tint = AllThisColors.SageDark, modifier = Modifier.size(28.dp)); Spacer(Modifier.width(10.dp)) }
        FitText(title, MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), AllThisColors.Ink, Modifier.weight(1f), oneLine = LocalLowScreen.current, heading = true)
        actions()
    }
}

/** Hora actual en milisegundos sin java (también la usa la app de iPhone). */
@OptIn(kotlin.time.ExperimentalTime::class)
internal fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
