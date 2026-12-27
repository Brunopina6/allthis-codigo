package com.allthis.ios.ui

import com.allthis.core.designsystem.component.perRow
import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.Repeat

/** Campo de hora (HH:MM) con el reloj de Material; [hhmm] null = sin hora. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeField(label: String, hhmm: String?, onChange: (String?) -> Unit, modifier: Modifier = Modifier, allowClear: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, shape)
            .pressable { open = true }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AllThisIcons.Timer, null, tint = AllThisColors.SageDark, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        WordText(label, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
        Text(hhmm ?: "Sin hora", style = MaterialTheme.typography.bodyLarge, color = if (hhmm != null) AllThisColors.Ink else AllThisColors.InkMuted)
    }
    if (open) {
        val initial = HourMin.parse(hhmm)
        val state = rememberTimePickerState(initial?.hour ?: 9, initial?.minute ?: 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = AllThisColors.Surface,
            text = { TimePicker(state, colors = TimePickerDefaults.colors(clockDialColor = AllThisColors.SurfaceSubtle)) },
            confirmButton = { TextButton({ onChange(HourMin.text(kotlinx.datetime.LocalTime(state.hour, state.minute))); open = false }) { Text("Aceptar") } },
            dismissButton = {
                Row {
                    if (allowClear && hhmm != null) TextButton({ onChange(null); open = false }) { Text("Quitar hora", color = AllThisColors.Danger) }
                    TextButton({ open = false }) { Text("Cancelar") }
                }
            },
        )
    }
}

/** Chips de selección múltiple con el mismo aspecto que [ChoiceChips]. */
@Composable
internal fun <T> ToggleChips(options: List<T>, selected: Set<T>, label: (T) -> String, onToggle: (T) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o in selected
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                    .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(50))
                    .pressable { onToggle(o) }
                    .semantics { this.selected = sel }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (sel) { Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)) }
                    Text(label(o), style = MaterialTheme.typography.labelLarge, color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                }
            }
        }
    }
}

/** Elegir repetición y, si hace falta, cada cuántos. */
@Composable
internal fun RepeatPicker(repeat: String, every: Int, onChange: (String, Int) -> Unit) {
    ChoiceChips(Repeat.all, repeat, { Repeat.name(it) }, { onChange(it, if (it == Repeat.DAYS && every < 2) 2 else every) })
    if (Repeat.isOn(repeat)) {
        var text by remember(repeat) { mutableStateOf(every.toString()) }
        // Si cambia por otro lado se ve el número nuevo; vaciar el campo para escribir otro no cuenta.
        androidx.compose.runtime.LaunchedEffect(every) { if ((text.toIntOrNull() ?: every) != every) text = every.toString() }
        AllThisTextField(text, { v -> text = v.filter { it.isDigit() }.take(3); text.toIntOrNull()?.takeIf { it > 0 }?.let { onChange(repeat, it) } },
            when (repeat) { Repeat.WEEKLY -> "Cada cuántas semanas"; Repeat.MONTHLY -> "Cada cuántos meses"; Repeat.YEARLY -> "Cada cuántos años"; else -> "Cada cuántos días" },
            Modifier.fillMaxWidth().testTag("cada"), number = true, supporting = Repeat.label(repeat, every))
    }
}

/** Horas de descanso (en Ajustes › Avisos): los avisos que caen dentro llegan al terminar. */
@Composable
internal fun QuietHoursSetting(data: com.allthis.ios.data.AppData, store: com.allthis.ios.data.Store) {
    com.allthis.core.designsystem.component.SwitchRow(
        "Horas de descanso", data.quietOn, { store.setQuiet(it, data.quietFrom, data.quietTo) },
        Modifier.testTag("descanso"),
        subtitle = if (data.quietOn) com.allthis.ios.data.Quiet.label(data.quietFrom, data.quietTo) + ": lo que toque dentro avisa al terminar." else "No avisar de noche.",
    )
    if (data.quietOn) {
        FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeField("Desde", HourMin.ofMinutes(data.quietFrom), { t -> HourMin.parse(t)?.let { store.setQuiet(true, it.hour * 60 + it.minute, data.quietTo) } }, Modifier.weight(1f), allowClear = false)
            TimeField("Hasta", HourMin.ofMinutes(data.quietTo), { t -> HourMin.parse(t)?.let { store.setQuiet(true, data.quietFrom, it.hour * 60 + it.minute) } }, Modifier.weight(1f), allowClear = false)
        }
        Hint("Los temporizadores avisan siempre.")
    }
    Hint(iosNotice.substringBefore(" Para que lleguen"))
}

/** Texto pequeño y honesto sobre cómo avisa iOS. */
internal const val iosNotice = "El iPhone avisa con notificaciones normales: suenan si el móvil no está en silencio ni en un modo de concentración, y no son alarmas que suenen siempre. Para que lleguen, activa los avisos en Ajustes."

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = modifier)
}
