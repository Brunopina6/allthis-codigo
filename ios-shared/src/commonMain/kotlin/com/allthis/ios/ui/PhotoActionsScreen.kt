package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Device
import com.allthis.ios.data.Docs
import com.allthis.ios.data.Format
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.PhotoAction
import com.allthis.ios.data.PhotoActionKind
import com.allthis.ios.data.PhotoActions
import com.allthis.ios.data.PhotoBatch
import com.allthis.ios.data.PhotoMore
import com.allthis.ios.data.PhotoReading
import com.allthis.ios.data.Store
import com.allthis.ios.data.applyPhotoActions
import com.allthis.ios.data.undoPhotoBatch

/**
 * «Foto a realidad» (orden 7 de Codex). Se elige una foto (o se hace con la cámara), el iPhone lee el texto, se ven las acciones
 * propuestas con casillas y campos editables y nada se guarda hasta «Organizar todo». Nunca se mira la galería en segundo plano
 * ni se envía la imagen fuera: la foto temporal se borra al leerla. [sharedPath]: imagen llegada por «Compartir».
 */
@Composable
fun PhotoActionsScreen(store: Store, onBack: () -> Unit, sharedPath: String? = null) {
    var text by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<PhotoReading?>(null) }
    var actions by remember { mutableStateOf<List<PhotoAction>>(emptyList()) }
    var done by remember { mutableStateOf<Set<String>>(emptySet()) }
    var failed by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // Cada tanda con el número de lectura en que se guardó: las acciones de otra foto vuelven a llamarse a0, a1…, y deshacer una
    // tanda anterior no debe marcar como «sin guardar» las de la foto que se ve ahora.
    var batches by remember { mutableStateOf<List<Pair<Int, PhotoBatch>>>(emptyList()) }
    var readingNo by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Apuntado en la app pero no escrito en el iPhone (sin espacio…): se puede volver a guardar sin repetir nada.
    var unsaved by remember { mutableStateOf(false) }

    // Fila del cuadrante y empleo elegidos, para poder cambiar uno sin perder el otro.
    var chosenRow by remember { mutableStateOf<String?>(null) }
    var jobId by remember { mutableStateOf<String?>(null) }
    var cars by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    /** Las hojas que no se han leído: siguen dichas mientras se vea lo que se propone. */
    var gap by remember { mutableStateOf<String?>(null) }

    fun propose(t: String, row: String? = null) {
        chosenRow = row
        val locked = com.allthis.ios.data.NodeLock.locked(store.data.value, com.allthis.ios.data.NodeLock.unlocked.value)
        // Con Trabajo protegido no se enseñan ni sus empleos ni sus horarios: los turnos van como recordatorios.
        val d = store.data.value.let { if ("work.main" in locked) it.copy(jobs = emptyList(), shiftTypes = emptyList()) else it }
            // Con el garaje protegido no se enseñan sus vehículos: la factura va solo a Finanzas.
            .let { if ("garage.vehicles" in locked) it.copy(records = it.records.filter { r -> r.kind != "vehicle" }) else it }
        cars = PhotoMore.cars(d).map { it.id to it.title }
        val r = PhotoActions.read(t, Format.nowLocal(), d, row, jobId)
        readingNo++
        reading = r; actions = PhotoActions.redact(r.actions, locked); done = emptySet(); failed = emptyMap()
        message = gap; result = null
    }

    /** [shared]: llegó por «Compartir» (su copia en Recibido se quita al leerla); si no, es la foto temporal del selector. */
    fun readPhoto(path: String, shared: Boolean) {
        busy = true; message = "Leyendo la foto en el iPhone…"
        gap = null; Ocr.recognize(path, Docs.ocrLanguages, { gap = it.text }) { t, err ->
            busy = false
            runCatching { if (shared) com.allthis.ios.data.SharedIntake.done(com.allthis.ios.data.ReceivedFile(path, "", 0)) else Device.delete(path) }
            if (t.isNullOrBlank()) { message = err ?: sentences(gap, "No se ha leído texto en la foto."); reading = null; actions = emptyList(); return@recognize }
            text = t; propose(t)
        }
    }

    androidx.compose.runtime.LaunchedEffect(sharedPath) { if (sharedPath != null && text == null) readPhoto(sharedPath, shared = true) }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Foto a realidad", onBack, icon = AllThisIcons.Scan)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("foto-lista")) {
            item(key = "entrada") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Un cuadrante, una reserva, una factura del taller, un tique, una receta o una captura de un chat: te propongo qué apuntar y tú decides.",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        PrimaryButton("Cámara", {
                            if (!busy) { val tmp = "tmp/foto-acciones-${Store.now()}.pdf"; Device.scanDocument(tmp) { pages, e -> if (pages != null) readPhoto(tmp, shared = false) else if (e != null) message = e } }
                        }, Modifier.weight(1f).testTag("foto-camara"), icon = AllThisIcons.Scan)
                        PrimaryButton("Galería", {
                            if (!busy) Device.photoWithoutLocation { p, e -> if (p != null) readPhoto(p, shared = false) else if (e != null) message = e }
                        }, Modifier.weight(1f).testTag("foto-galeria"), icon = AllThisIcons.Image)
                    }
                    Text("Solo se lee la foto que eliges, en el propio iPhone. No se envía a ningún sitio y la copia temporal se borra.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                }
            }
            message?.let { m -> item(key = "mensaje") { Text(m, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("foto-mensaje")) } }
            reading?.let { r ->
                item(key = "parece") {
                    Text("Parece: ${r.looksLike}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.testTag("foto-parece"))
                    if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("foto-nota"))
                }
                val into = r.actions.firstOrNull { it.jobId != null }?.jobId
                val jobs = store.data.value.jobs.filter { it.active }
                if (into != null && jobs.size > 1 && done.isEmpty()) item(key = "empleo") {
                    ChoiceChips(jobs, jobs.first { it.id == into }, { it.name }, { j -> jobId = j.id; text?.let { propose(it, chosenRow) } }, Modifier.testTag("foto-empleo"))
                }
                // Pregunta: qué fila del cuadrante es la tuya.
                if (r.rows.isNotEmpty() && r.actions.isEmpty()) items(r.rows, key = { "fila-$it" }) { row ->
                    SubtleButton(row.take(60), { text?.let { propose(it, row) } }, Modifier.testTag("foto-fila"))
                }
                if (actions.isNotEmpty()) item(key = "cuantas") {
                    Text("He encontrado ${actions.size} acci${if (actions.size == 1) "ón" else "ones"}", style = MaterialTheme.typography.titleSmall,
                        color = AllThisColors.Ink, modifier = Modifier.testTag("foto-cuantas"))
                }
            }
            items(actions, key = { it.id }) { a ->
                ActionCard(a, a.id in done, failed[a.id], cars, readingNo) { changed -> actions = actions.map { if (it.id == a.id) changed else it } }
                if (a.kind == PhotoActionKind.EXPENSE && a.lines.isNotEmpty() && actions.none { it.kind == PhotoActionKind.PANTRY }) SubtleButton("Elegir productos para la despensa", {
                    val locked = com.allthis.ios.data.NodeLock.locked(store.data.value, com.allthis.ios.data.NodeLock.unlocked.value)
                    actions = actions + PhotoActions.redact(PhotoMore.pantry(a, store.data.value), locked)
                }, Modifier.testTag("foto-despensa"))
            }
            val pending = actions.filter { it.checked && it.id !in done }
            if (actions.isNotEmpty() || unsaved) item(key = "organizar") {
                PrimaryButton(if (unsaved && pending.isEmpty()) "Volver a guardar" else if (failed.isNotEmpty()) "Reintentar (${pending.size})" else "Organizar todo (${pending.size})", {
                    val r = store.applyPhotoActions(actions, done)
                    val wasUnsaved = unsaved
                    done = r.done; failed = r.failed; unsaved = !r.saved
                    if (r.batch.created.isNotEmpty()) batches = batches + (readingNo to r.batch)
                    result = when {
                        !r.saved -> "Se ha apuntado, pero no se ha podido guardar en el iPhone. No cierres la app y pulsa «Volver a guardar»: no se repetirá nada."
                        wasUnsaved && r.batch.created.isEmpty() && r.failed.isEmpty() -> "Hecho: ya está guardado en el iPhone."
                        r.failed.isEmpty() -> "Hecho: ${r.batch.created.size} guardado${if (r.batch.created.size == 1) "" else "s"}."
                        else -> "${r.batch.created.size} guardados; ${r.failed.size} sin guardar (míralo abajo y reintenta)."
                    }
                }, Modifier.fillMaxWidth().testTag("foto-organizar"), enabled = pending.isNotEmpty() || unsaved, icon = AllThisIcons.Check)
            }
            result?.let { m -> item(key = "resultado") { Text(m, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("foto-resultado")) } }
            if (batches.isNotEmpty()) item(key = "deshacer") {
                SubtleButton("Deshacer lo último", {
                    val (of, b) = batches.last()
                    val (removed, kept) = store.undoPhotoBatch(b)
                    batches = batches.dropLast(1)
                    unsaved = !store.flush()
                    if (of == readingNo) { done = done - b.actionIds.toSet(); failed = emptyMap() }
                    result = "Deshecho: $removed quitado${if (removed == 1) "" else "s"}" + (if (b.created.all { it.first == PhotoActionKind.SHIFT }) "" else " (en «Eliminados recientemente»)") +
                        (if (kept > 0) "; $kept se queda${if (kept == 1) "" else "n"} porque lo editaste después." else ".") +
                        (if (unsaved) " No se ha podido escribir en el iPhone: pulsa «Volver a guardar»." else "")
                }, Modifier.testTag("foto-deshacer"), icon = AllThisIcons.Restore)
            }
        }
    }
}

private val undated = setOf(PhotoActionKind.SHOPPING, PhotoActionKind.PANTRY, PhotoActionKind.RECIPE)

@Composable
private fun ActionCard(a: PhotoAction, saved: Boolean, error: String?, cars: List<Pair<String, String>>, reading: Int, onChange: (PhotoAction) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("foto-accion")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(a.checked, { onChange(a.copy(checked = it)) }, enabled = !saved, modifier = Modifier.testTag("foto-marcar-${a.id}"))
            Text(a.kind.label + if (saved) " · guardado" else "", style = MaterialTheme.typography.labelLarge, color = if (saved) AllThisColors.SageDeep else AllThisColors.InkSoft)
        }
        // Ya guardado: se enseña como texto. Cambiarlo aquí no cambiaría lo guardado, así que no parece editable.
        if (saved) {
            Text(a.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.testTag("foto-guardado-${a.id}"))
            val line = listOfNotNull(a.date?.takeIf { a.kind != PhotoActionKind.SHOPPING }?.let { Format.date(it) }, a.time?.let { t -> a.endTime?.let { "$t–$it" } ?: t }, a.cents?.takeIf { a.kind == PhotoActionKind.EXPENSE }?.let { Format.money(it) })
            if (line.isNotEmpty()) Text(line.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            if (a.note.isNotBlank()) Text(a.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            return@AllThisCard
        }
        val inJob = a.jobId != null
        if (inJob) Text(a.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.testTag("foto-titulo-${a.id}"))
        else AllThisTextField(a.title, { onChange(a.copy(title = it)) }, "Título", Modifier.fillMaxWidth().testTag("foto-titulo-${a.id}"))
        // Sin marcar solo se ve el nombre: un tique puede traer muchos productos.
        if (a.kind == PhotoActionKind.PANTRY && a.checked) {
            ChoiceChips(listOf("Despensa", "Nevera", "Congelador"), a.detail, { it }, { onChange(a.copy(detail = it)) }, Modifier.testTag("foto-donde-${a.id}"))
            DateField("Caduca (opcional)", a.date, { onChange(a.copy(date = it)) }, allowClear = true)
        }
        if (a.kind == PhotoActionKind.RECIPE) {
            AllThisTextField(a.detail, { onChange(a.copy(detail = it)) }, "Ingredientes (uno por línea)", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("foto-ingredientes-${a.id}"), singleLine = false)
            AllThisTextField(a.note, { onChange(a.copy(note = it)) }, "Pasos", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("foto-pasos-${a.id}"), singleLine = false)
        }
        if (a.kind !in undated) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            DateField("Fecha", a.date, { onChange(a.copy(date = it)) }, Modifier.weight(1f), allowClear = a.kind == PhotoActionKind.TASK)
            if (a.kind != PhotoActionKind.EXPENSE && !inJob) AllThisTextField(a.time.orEmpty(), { onChange(a.copy(time = it.ifBlank { null })) }, "Hora (HH:MM)", Modifier.weight(1f).testTag("foto-hora-${a.id}"))
        }
        if (inJob && a.dayKind == com.allthis.ios.data.WorkCalc.WORK) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            AllThisTextField(a.time.orEmpty(), { onChange(a.copy(time = it.ifBlank { null })) }, "Entrada (HH:MM)", Modifier.weight(1f).testTag("foto-hora-${a.id}"))
            AllThisTextField(a.endTime.orEmpty(), { onChange(a.copy(endTime = it.ifBlank { null })) }, "Salida (HH:MM)", Modifier.weight(1f).testTag("foto-salida-${a.id}"))
        }
        if (a.kind == PhotoActionKind.EXPENSE) {
            // Se guarda lo que se escribe tal cual: darle formato a cada tecla borraba el importe al poner la coma.
            var amount by remember(a.id, reading) { mutableStateOf(a.cents?.let { Format.money(it).removeSuffix(" €") }.orEmpty()) }
            AllThisTextField(amount, { amount = it; onChange(a.copy(cents = Format.parseMoney(it))) }, "Importe (€)", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("foto-importe-${a.id}"),
                number = true, isError = amount.isNotBlank() && a.cents == null)
            if (a.workshop && cars.isNotEmpty()) {
                Text("¿Apuntarlo también en un vehículo?", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
                ChoiceChips(listOf<Pair<String, String>?>(null) + cars, cars.firstOrNull { it.first == a.vehicleId }, { it?.second ?: "No" }, { onChange(a.copy(vehicleId = it?.first)) }, Modifier.testTag("foto-vehiculo-${a.id}"))
            }
        }
        if (a.lines.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(a.keepPrices, { onChange(a.copy(keepPrices = it)) }, modifier = Modifier.testTag("foto-precios-${a.id}"))
                Text("Guardar también los precios de ${if (a.lines.size == 1) "1 producto" else "${a.lines.size} productos"}, para comparar tiendas", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            }
            a.lines.take(6).forEach { l -> Text("${l.name}: ${Format.money(l.totalCents - l.discountCents)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
            if (a.lines.size > 6) Text("…y ${a.lines.size - 6} más", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            val sum = a.lines.sumOf { it.totalCents - it.discountCents }
            if (sum != a.cents) Text("Los productos leídos suman ${Format.money(sum)} y no cuadran con el total: puede haber precios mal leídos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("foto-no-cuadra"))
        }
        if (a.note.isNotBlank() && a.kind != PhotoActionKind.RECIPE) Text(a.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        a.duplicate?.let { Text(it + " No se marca para no repetirlo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("foto-repetido")) }
        a.conflict?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("foto-choque")) }
        (error ?: PhotoActions.problem(a)?.takeIf { a.checked })?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("foto-error")) }
    }
}
