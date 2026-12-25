package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TaskLots
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Días que se ofrecen de un toque. El domingo, «Mañana» y «El lunes» son el mismo día: solo sale «Mañana». */
internal fun quickDays(today: LocalDate): List<Pair<String, String>> = listOf(
    today to "Hoy", today.plus(1, DateTimeUnit.DAY) to "Mañana", AgendaCalendar.weekStart(today).plus(7, DateTimeUnit.DAY) to "El lunes",
).distinctBy { it.first }.map { (d, name) -> d.toString() to name }

/** A qué día pasan las tareas elegidas. Nada cambia hasta «Cambiar». */
@Composable
internal fun TaskDateDialog(chosen: List<TaskItem>, today: LocalDate, onMove: (String) -> Unit, onCancel: () -> Unit) {
    var due by remember { mutableStateOf<String?>(null) }
    val days = quickDays(today)
    val past = due?.let { it < today.toString() } == true
    val open = chosen.filter { !it.done }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        title = { Text(open.singleOrNull()?.let { "Cambiar la fecha de «${it.title}»" } ?: "Cambiar la fecha de ${open.size} tareas", color = AllThisColors.Ink, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceChips(days.map { it.first }, due.orEmpty(), { d -> days.first { it.first == d }.second }, { due = it }, Modifier.testTag("elegir-dias"))
                DateField("Otro día", due, { due = it }, Modifier.testTag("elegir-fecha"))
                val said = when {
                    past -> listOf("Elige hoy o un día que venga.")
                    else -> listOfNotNull(if (open.any { it.due != null && it.time != null }) if (open.size == 1) "Conserva su hora." else "Las que tienen hora la conservan." else null) + due?.let { TaskLots.warnings(open, it) }.orEmpty()
                }
                said.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (past) AllThisColors.Danger else AllThisColors.InkSoft) }
            }
        },
        confirmButton = { TextButton({ due?.let(onMove) }, Modifier.testTag("elegir-cambiar"), enabled = due != null && !past) { Text("Cambiar", color = if (due != null && !past) AllThisColors.SageDeep else AllThisColors.InkMuted) } },
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

/** Muchas a la vez: se pregunta, porque más tarde solo se recuperan de una en una. */
@Composable
internal fun TaskTrashDialog(n: Int, what: String, onTrash: () -> Unit, onCancel: () -> Unit) = AlertDialog(
    onDismissRequest = onCancel,
    containerColor = AllThisColors.Surface,
    title = { Text("¿Borrar $n $what?", color = AllThisColors.Ink) },
    text = { Text("Puedes deshacerlo justo después. Más tarde se recuperan de una en una, en «Eliminados recientemente» (Ajustes).", color = AllThisColors.InkSoft) },
    confirmButton = { TextButton(onTrash, Modifier.testTag("elegir-borrar-si")) { Text("Borrar", color = AllThisColors.Danger) } },
    dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
)
