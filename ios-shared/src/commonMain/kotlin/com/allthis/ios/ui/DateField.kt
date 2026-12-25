package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Format
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Campo de fecha con calendario (en lugar de escribir AAAA-MM-DD). [iso] null = sin fecha. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalTime::class)
@Composable
fun DateField(label: String, iso: String?, onChange: (String?) -> Unit, modifier: Modifier = Modifier, allowClear: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, shape)
            .pressable { open = true }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AllThisIcons.Calendar, null, tint = AllThisColors.SageDark, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        val name: @Composable (Modifier) -> Unit = { Text(label, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = it) }
        val day: @Composable () -> Unit = { Text(iso?.let(Format::date) ?: "Sin fecha", style = MaterialTheme.typography.bodyLarge, color = if (iso != null) AllThisColors.Ink else AllThisColors.InkMuted) }
        // Con letra grande no caben en la misma línea: el nombre se partía por la mitad de una palabra.
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.4f) androidx.compose.foundation.layout.Column(Modifier.weight(1f)) { name(Modifier); day() }
        else { name(Modifier.weight(1f)); day() }
    }
    if (open) {
        val initial = iso?.let { runCatching { LocalDate.parse(it).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() }.getOrNull() }
            ?: Format.today().atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { ms -> onChange(Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.UTC).date.toString()) }
                    open = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                Row {
                    if (allowClear && iso != null) TextButton({ onChange(null); open = false }) { Text("Quitar fecha", color = AllThisColors.Danger) }
                    TextButton({ open = false }) { Text("Cancelar") }
                }
            },
            colors = DatePickerDefaults.colors(containerColor = AllThisColors.Surface),
        ) {
            DatePicker(state, showModeToggle = false, colors = DatePickerDefaults.colors(containerColor = AllThisColors.Surface))
        }
    }
}
