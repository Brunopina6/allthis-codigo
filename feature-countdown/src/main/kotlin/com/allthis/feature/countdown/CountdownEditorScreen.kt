@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.allthis.feature.countdown

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.alarms.Alarms
import com.allthis.core.common.time.DateText
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.data.model.AlertMode
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@Composable
fun CountdownEditorScreen(
    id: Long,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    vm: CountdownEditorViewModel = viewModel(key = "editor-$id") { CountdownEditorViewModel(id) },
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showDate by remember { mutableStateOf(false) }
    var showStart by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var showCustom by remember { mutableStateOf(false) }
    var soundFor by remember { mutableStateOf<String?>(null) }
    var exactDialog by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.importPhoto(context, it) } }
    val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val key = soundFor
        if (res.resultCode == Activity.RESULT_OK && key != null) {
            @Suppress("DEPRECATION")
            val uri: Uri? = res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            vm.updateAlert(key) { it.copy(soundUri = uri?.toString()) }
        }
        soundFor = null
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.save(onSaved) }

    fun trySave() {
        val needsExact = s.alerts.any { it.enabled }
        if (needsExact && !Alarms.canScheduleExact(context)) { exactDialog = true; return }
        if (Build.VERSION.SDK_INT >= 33 && s.alerts.any { it.enabled } &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.save(onSaved)
    }

    Column(Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding().imePadding()) {
        ScreenTopBar(if (s.id == 0L) "Nueva cuenta atrás" else "Editar", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            FormSection("Acontecimiento") {
                AllThisTextField(s.title, { v -> vm.update { it.copy(title = v) } }, "Nombre", placeholder = "Ej.: Viaje a Barcelona")
                Spacer(Modifier.height(10.dp))
                AllThisTextField(s.description, { v -> vm.update { it.copy(description = v) } }, "Descripción (opcional)", singleLine = false, minLines = 2)
                Spacer(Modifier.height(10.dp))
                AllThisTextField(s.category, { v -> vm.update { it.copy(category = v) } }, "Categoría (opcional)", placeholder = "Viajes, Familia, Trámites…")
            }
            FormSection("Fecha y hora") {
                PickerRow(AllThisIcons.CalendarToday, "Fecha", DateText.weekdayLong(s.date) + " de ${s.date.year}") { showDate = true }
                HorizontalDivider(color = AllThisColors.Outline)
                PickerRow(AllThisIcons.Alarm, "Hora", "%02d:%02d".format(s.time.hour, s.time.minute)) { showTime = true }
                HorizontalDivider(color = AllThisColors.Outline)
                PickerRow(AllThisIcons.Countdown, "Inicio de la cuenta atrás", s.startDate?.let { DateText.longDate(it) } ?: if (s.id == 0L) "Desde hoy" else "Sin cambios") { showStart = true }
                Text("La cápsula se llena desde la fecha de inicio hasta el acontecimiento.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
            FormSection("Repetición") {
                ChoiceChips(RecurrenceType.entries.toList(), s.recurrence, { it.label }, { v -> vm.update { it.copy(recurrence = v) } })
                if (s.recurrence == RecurrenceType.CUSTOM_DAYS) {
                    Spacer(Modifier.height(10.dp))
                    AllThisTextField(s.interval.toString(), { v -> vm.update { it.copy(interval = v.filter(Char::isDigit).take(4).toIntOrNull() ?: 1) } }, "Cada cuántos días")
                }
                if (s.recurrence != RecurrenceType.NONE) Text(
                    "Al detener la alarma (o 24 h después si no se atiende) la cápsula se vacía y empieza el siguiente ciclo, conservando los avisos. " +
                        "Si el día no existe en un mes (p. ej. 31 o 29 de febrero) se usa el último día de ese mes.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp),
                )
            }
            FormSection("Avisos") {
                s.alerts.forEach { a ->
                    AlertEditorRow(
                        a,
                        onToggle = { v -> vm.updateAlert(a.key) { it.copy(enabled = v) } },
                        onMode = { m -> vm.updateAlert(a.key) { it.copy(mode = m) } },
                        onVibrate = { v -> vm.updateAlert(a.key) { it.copy(vibrate = v) } },
                        onTime = { min -> vm.updateAlert(a.key) { it.copy(offset = it.offset.copy(timeOfDayMinutes = min)) } },
                        onSound = {
                            soundFor = a.key
                            soundPicker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, if (a.mode == AlertMode.ALARM) RingtoneManager.TYPE_ALARM else RingtoneManager.TYPE_NOTIFICATION)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Sonido del aviso")
                                a.soundUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) }
                            })
                        },
                        onRemove = if (a.preset) null else ({ vm.removeAlert(a.key) }),
                    )
                    HorizontalDivider(color = AllThisColors.Outline)
                }
                SubtleButton("Añadir aviso personalizado", { showCustom = true }, icon = AllThisIcons.Add)
            }
            FormSection("Apariencia") {
                Text("Icono", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val pal = EventPalettes.byKey(s.colorKey)
                    EventIcons.all.forEach { entry ->
                        val sel = entry.key == s.iconKey
                        Box(
                            Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (sel) pal.container else AllThisColors.SurfaceSubtle)
                                .border(if (sel) 2.dp else 0.dp, if (sel) pal.accent else AllThisColors.SurfaceSubtle, RoundedCornerShape(14.dp))
                                .pressable { vm.update { it.copy(iconKey = entry.key) } },
                            contentAlignment = Alignment.Center,
                        ) { Icon(entry.icon, entry.label, tint = if (sel) pal.accent else AllThisColors.InkSoft) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Color", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventPalettes.all.forEach { p -> ColorDot(p.liquidBottom, p.key == s.colorKey, { vm.update { it.copy(colorKey = p.key) } }) }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Fotografía", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                    if (s.photoPath != null) SubtleButton("Quitar", { vm.update { it.copy(photoPath = null) } }, color = AllThisColors.Danger)
                    SubtleButton(if (s.photoPath == null) "Elegir foto" else "Cambiar", {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, icon = AllThisIcons.Photo)
                }
                SwitchRow("Fijar en la pantalla principal", s.pinned, { v -> vm.update { it.copy(pinned = v) } })
                SwitchRow("Mostrar segundos", s.showSeconds, { v -> vm.update { it.copy(showSeconds = v) } }, subtitle = "Actualiza el detalle cada segundo (más consumo)")
            }
            s.error?.let { Text(it, color = AllThisColors.Danger, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().background(AllThisColors.Background).navigationBarsPadding().padding(16.dp)) {
            PrimaryButton(if (s.saving) "Guardando…" else "Guardar", ::trySave, Modifier.fillMaxWidth(), enabled = !s.saving && s.loaded, icon = AllThisIcons.Check)
        }
    }

    if (showDate || showStart) {
        val initial = if (showStart) (s.startDate ?: LocalDate.now()) else s.date
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { showDate = false; showStart = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        if (showStart) vm.update { it.copy(startDate = d) } else vm.update { it.copy(date = d) }
                    }
                    showDate = false; showStart = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton({ showDate = false; showStart = false }) { Text("Cancelar") } },
        ) { DatePicker(state) }
    }
    if (showTime) {
        val state = rememberTimePickerState(s.time.hour, s.time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = { TextButton({ vm.update { it.copy(time = LocalTime.of(state.hour, state.minute)) }; showTime = false }) { Text("Aceptar") } },
            dismissButton = { TextButton({ showTime = false }) { Text("Cancelar") } },
            text = { com.allthis.core.designsystem.component.AdaptiveTimePicker(state) },
        )
    }
    if (showCustom) CustomAlertDialog(onDismiss = { showCustom = false }, onAdd = { n, u -> vm.addCustomAlert(n, u); showCustom = false })
    if (exactDialog) {
        AlertDialog(
            onDismissRequest = { exactDialog = false },
            title = { Text("Permitir alarmas exactas") },
            text = { Text("Para que tus avisos suenen a la hora exacta, Android necesita que permitas «Alarmas y recordatorios» para AllThis. Sin este permiso los avisos pueden retrasarse unos minutos.") },
            confirmButton = {
                TextButton({
                    exactDialog = false
                    Alarms.exactAlarmSettingsIntent(context)?.let { runCatching { context.startActivity(it) } }
                }) { Text("Abrir ajustes") }
            },
            dismissButton = { TextButton({ exactDialog = false; vm.save(onSaved) }) { Text("Guardar igualmente") } },
        )
    }
}

@Composable
private fun PickerRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = AllThisColors.SageDark, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = AllThisColors.SageDeep)
    }
}

@Composable
private fun AlertEditorRow(
    a: AlertDraft,
    onToggle: (Boolean) -> Unit,
    onMode: (AlertMode) -> Unit,
    onVibrate: (Boolean) -> Unit,
    onTime: (Int?) -> Unit,
    onSound: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    var pickTime by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 4.dp)) {
        SwitchRow(a.offset.describe().replaceFirstChar { it.uppercase() }, a.enabled, onToggle)
        if (a.enabled) {
            ChoiceChips(listOf(AlertMode.NOTIFICATION, AlertMode.ALARM), a.mode, { if (it == AlertMode.ALARM) "Alarma sonora" else "Notificación" }, onMode)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                if (a.offset.amount > 0 && a.offset.unit in listOf(OffsetUnit.DAYS, OffsetUnit.WEEKS, OffsetUnit.MONTHS)) {
                    SubtleButton(a.offset.timeOfDayMinutes?.let { "A las %02d:%02d".format(it / 60, it % 60) } ?: "A la hora del evento", { pickTime = true }, icon = AllThisIcons.Alarm)
                }
                SubtleButton(if (a.soundUri == null) "Sonido predeterminado" else "Sonido personalizado", onSound, icon = AllThisIcons.Bell)
            }
            SwitchRow("Vibración", a.vibrate, onVibrate)
            if (onRemove != null) SubtleButton("Quitar aviso", onRemove, color = AllThisColors.Danger, icon = AllThisIcons.Delete)
        }
    }
    if (pickTime) {
        val m = a.offset.timeOfDayMinutes ?: (9 * 60)
        val state = rememberTimePickerState(m / 60, m % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { TextButton({ onTime(state.hour * 60 + state.minute); pickTime = false }) { Text("Aceptar") } },
            dismissButton = { TextButton({ onTime(null); pickTime = false }) { Text("Hora del evento") } },
            text = { com.allthis.core.designsystem.component.AdaptiveTimePicker(state) },
        )
    }
}

@Composable
private fun CustomAlertDialog(onDismiss: () -> Unit, onAdd: (Int, OffsetUnit) -> Unit) {
    var amount by remember { mutableStateOf("3") }
    var unit by remember { mutableStateOf(OffsetUnit.DAYS) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Aviso personalizado") },
        text = {
            Column {
                AllThisTextField(amount, { amount = it.filter(Char::isDigit).take(4) }, "Cantidad")
                Spacer(Modifier.height(12.dp))
                ChoiceChips(OffsetUnit.entries.toList(), unit, { it.plural.replaceFirstChar { c -> c.uppercase() } }, { unit = it })
                Text("antes del acontecimiento", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton({ amount.toIntOrNull()?.takeIf { it > 0 }?.let { onAdd(it, unit) } }) { Text("Añadir") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}
