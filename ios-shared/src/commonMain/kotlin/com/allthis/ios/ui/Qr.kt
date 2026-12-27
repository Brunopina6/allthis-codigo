package com.allthis.ios.ui

import com.allthis.core.designsystem.component.perRow
import androidx.compose.foundation.layout.FlowRow
import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.SensitiveClip
import com.allthis.ios.data.Format
import com.allthis.ios.data.Links
import com.allthis.ios.data.QrCode
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.QrHistory
import com.allthis.ios.data.QrInfo
import com.allthis.ios.data.QrItem
import com.allthis.ios.data.QrKinds
import com.allthis.ios.data.QrMake
import com.allthis.ios.data.QrPayload
import com.allthis.ios.data.Store
import com.allthis.ios.data.WifiInfo
import com.allthis.ios.data.captureInbox
import com.allthis.ios.data.setQrHistory
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Dibujo del QR con su margen blanco (se lee también con el tema oscuro). */
@Composable
fun QrImage(m: Array<BooleanArray>, modifier: Modifier = Modifier) {
    Box(modifier.background(Color.White).padding(14.dp).semantics { contentDescription = "Código QR" }) {
        Canvas(Modifier.size(240.dp)) {
            val cell = size.width / m.size
            for (y in m.indices) for (x in m.indices) if (m[y][x]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

private fun parseTime(t: String): LocalTime? = Regex("""^(\d{1,2})[:.h]?(\d{2})$""").find(t.trim())?.let { m ->
    val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
    if (h < 24 && mi < 60) LocalTime(h, mi) else null
}

/**
 * Crear códigos como en Android (revisión de Herramientas, 8-dic): Wi-Fi con tipo de seguridad, contacto con empresa,
 * evento con hora de inicio y fin o de día completo, y avisos cuando un dato no vale (correo, teléfono, enlace que no es web…).
 */
@Composable
fun QrGenScreen(store: Store, onBack: () -> Unit, initial: String? = null) {
    val types = listOf("Web", "Texto", "Wi-Fi", "Contacto", "Correo", "Teléfono", "SMS", "Evento")
    var type by rememberField(if (initial != null) "Texto" else "Web")
    var open by rememberField(initial.orEmpty())
    var hiddenText by remember { mutableStateOf("") }
    val a = hiddenText.ifEmpty { open }
    fun setA(t: String) { val hide = QrInfo.isPrivate(t); hiddenText = if (hide) t else ""; open = if (hide) "" else t }
    var b by rememberField("")
    // La contraseña de la red, como lo escrito arriba si lleva una clave, no se recuerda si se bloquea.
    var wifiKey by remember { mutableStateOf("") }
    var c by rememberField("")
    var d4 by rememberField("")
    var hidden by rememberField(false)
    var security by rememberField("WPA")
    var day by rememberField<String?>(Format.today().toString())
    var allDay by rememberField(false)
    var start by rememberField("10:00")
    var end by rememberField("11:00")
    var saved by remember { mutableStateOf(false) }

    val payload: String? = when (type) {
        "Web" -> QrMake.url(a)
        "Texto" -> QrMake.text(a)
        "Wi-Fi" -> QrMake.wifi(WifiInfo(a.trim(), wifiKey, security, hidden))
        "Contacto" -> QrMake.contact(a, b, c, d4)
        "Correo" -> QrMake.email(a, b, c)
        "Teléfono" -> QrMake.phone(a)
        "SMS" -> QrMake.sms(a, b)
        else -> day?.let { iso ->
            val st = parseTime(start); val en = parseTime(end)
            if (!allDay && (st == null || en == null)) null
            else QrMake.event(a, LocalDate.parse(iso), if (allDay) null else st, if (allDay) null else en, b, allDay)
        }
    }
    // 9-dic: modo «Enseñar» del código creado (los datos del formulario se conservan al volver).
    var showing by remember { mutableStateOf<String?>(null) }
    showing?.let { t -> ShowScreen("Código QR", ShowContent.Code(t)) { showing = null }; return }
    // Nombre con el que se guarda (se puede cambiar luego en el historial), como propone Android.
    val defaultLabel = when (type) { "Wi-Fi" -> "Wi-Fi ${a.trim()}"; "Contacto", "Evento" -> a.trim(); else -> "" }
    val matrix = remember(payload) { payload?.takeIf { it.length <= QrMake.MAX_CHARS }?.let { QrCode.encode(it) } }
    // Los mismos avisos que Android cuando falta o no vale un dato.
    val hint: String? = when {
        payload == null -> when (type) {
            "Web" -> if (a.isBlank()) null else "Escribe una dirección web (por ejemplo, example.org). Solo se admiten enlaces http y https."
            "Wi-Fi" -> if (a.isBlank()) null else if (security != "nopass" && wifiKey.isEmpty()) "Falta la contraseña de la red." else null
            "Correo" -> if (a.isBlank()) null else "Revisa la dirección de correo."
            "Teléfono", "SMS" -> if (a.isBlank()) null else "Revisa el número de teléfono."
            "Evento" -> if (a.isBlank()) null else if (!allDay && (parseTime(start) == null || parseTime(end) == null)) "Escribe las horas como 10:00." else "La hora de fin no puede ser anterior a la de inicio."
            else -> null
        }
        matrix == null -> "Hay demasiado texto para un código QR que se pueda leer bien (máximo ${QrMake.MAX_CHARS} caracteres)."
        else -> null
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Generar QR", onBack, icon = nodeStyle("tools.qrgen").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(types, type, { it }, { type = it; setA(""); b = ""; wifiKey = ""; c = ""; d4 = ""; saved = false }) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val labels = when (type) {
                        "Web" -> listOf("Dirección web"); "Texto" -> listOf("Texto")
                        "Wi-Fi" -> if (security == "nopass") listOf("Nombre de la red (SSID)") else listOf("Nombre de la red (SSID)", "Contraseña")
                        "Contacto" -> listOf("Nombre", "Teléfono", "Correo", "Empresa (opcional)")
                        "Correo" -> listOf("Para", "Asunto (opcional)", "Mensaje (opcional)"); "Teléfono" -> listOf("Número de teléfono")
                        "SMS" -> listOf("Número de teléfono", "Mensaje (opcional)"); else -> listOf("Título", "Lugar (opcional)")
                    }
                    labels.forEachIndexed { i, l ->
                        val v = when (i) { 0 -> a; 1 -> if (type == "Wi-Fi") wifiKey else b; 2 -> c; else -> d4 }
                        AllThisTextField(v, { s -> saved = false; when (i) { 0 -> setA(s); 1 -> if (type == "Wi-Fi") wifiKey = s else b = s; 2 -> c = s; else -> d4 = s } }, l, Modifier.fillMaxWidth().testTag("qr-campo-$i"),
                            singleLine = !(type == "Texto" || l.startsWith("Mensaje")), minLines = if (type == "Texto") 3 else 1, password = l.startsWith("Contraseña"))
                    }
                    if (type == "Wi-Fi") {
                        ChoiceChips(QrMake.SECURITIES.map { it.first }, security, { k -> QrMake.SECURITIES.first { it.first == k }.second }, { security = it; saved = false })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Red oculta", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                            Switch(hidden, { hidden = it }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.spokenName("Red oculta"))
                        }
                    }
                    if (type == "Evento") {
                        DateField("Día", day, { day = it })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Todo el día", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                            Switch(allDay, { allDay = it }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag("qr-todo-el-dia").spokenName("Todo el día"))
                        }
                        if (!allDay) FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AllThisTextField(start, { start = it }, "Empieza (HH:MM)", Modifier.weight(1f).testTag("qr-inicio"), isError = parseTime(start) == null)
                            AllThisTextField(end, { end = it }, "Termina (HH:MM)", Modifier.weight(1f).testTag("qr-fin"), isError = parseTime(end) == null)
                        }
                    }
                    hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("qr-aviso")) }
                }
            }
            item {
                if (matrix != null && payload != null) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    QrImage(matrix, Modifier.testTag("qr"))
                    Spacer(Modifier.height(8.dp))
                    Text(if (type == "Wi-Fi" && security != "nopass") "Quien lo escanee podrá conectarse a «${a.trim()}» sin escribir la contraseña."
                        else "Pruébalo con la cámara de otro móvil antes de imprimirlo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(10.dp))
                    FlowRow {
                        SubtleButton("Compartir imagen", { QrDevice.shareImage(matrix, "QR-${Format.today()}.png") }, icon = AllThisIcons.Share)
                        SubtleButton(if (saved) "Guardado" else "Guardar en el historial", { store.addQr(payload, "creado", defaultLabel); saved = true }, Modifier.testTag("guardar-qr"))
                    }
                    SubtleButton("Enseñar a pantalla completa", { showing = payload }, Modifier.testTag("ensenar-qr"), icon = AllThisIcons.Visibility)
                } else if (hint == null) Text("Rellena los datos y el código aparece aquí.", color = AllThisColors.InkSoft)
            }
            item {
                Text("El código se crea en el iPhone, sin conexión. Si contiene una contraseña, cualquiera que lo vea podrá leerla: compártelo solo con quien quieras.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
}

/**
 * Leer códigos con historial como en Android: filtros Todo, Favoritos, Leídos y Creados, búsqueda, nombre propio,
 * borrar uno (con confirmación), vaciar (los favoritos se quedan) y el interruptor para no guardar lo leído.
 */
@Composable
fun QrReadScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var asQr by rememberField(false)
    // Lo leído sigue tras un bloqueo, salvo que lleve una contraseña.
    var plain by rememberField<String?>(null)
    var secret by remember { mutableStateOf<String?>(null) }
    val current = secret ?: plain
    fun see(t: String?) { val hide = t != null && QrInfo.isPrivate(t); secret = t.takeIf { hide }; plain = t.takeIf { !hide }; asQr = false }
    var msg by rememberField<String?>(null)
    var filter by rememberField("Todo")
    var query by rememberField("")
    var renaming by rememberField<String?>(null)
    var deleting by remember { mutableStateOf<QrItem?>(null) }
    var clearing by remember { mutableStateOf(false) }
    // Lo leído puede llegar con la pantalla tapada por el bloqueo: espera aquí solo hasta que se vuelve a ver.
    var arrived by rememberField<Pair<String?, String?>?>(null)
    LaunchedEffect(arrived) { arrived?.let { (t, err) -> arrived = null; if (t != null) { see(t); msg = null } else msg = err } }
    // 9-dic: modo «Enseñar» del código que se está viendo. Después de lo de arriba: lo que llegue mientras se enseña no se pierde.
    var showing by remember { mutableStateOf<String?>(null) }
    showing?.let { t -> ShowScreen(QrPayload.parse(t).title, ShowContent.Code(t)) { showing = null }; return }
    fun got(text: String?, err: String?) {
        if (text == null && err == null) return
        if (text != null && store.data.value.qrHistory) store.addQr(text, "leído")
        arrived = text to err
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Leer códigos", onBack, icon = nodeStyle("tools.qr").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PrimaryButton("Escanear con la cámara", { QrDevice.scan(::got) }, Modifier.fillMaxWidth().testTag("escanear"))
                SubtleButton("Leer desde una foto", { QrDevice.fromPhoto(::got) }, Modifier.fillMaxWidth().testTag("desde-foto"))
                Text("QR y códigos de barras. Verás lo que contiene antes de abrir nada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            msg?.let { item { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("mensaje-qr")) } }
            current?.let { t ->
                item { QrPreview(t, asQr, { asQr = !asQr }, clipSeconds = data.clipboardSeconds, keep = { note -> store.captureInbox(t, note); msg = null; see(null) }, show = { showing = t }) }
            }
            val all = data.qr
            if (all.isNotEmpty()) {
                item { ChoiceChips(QrHistory.FILTERS, filter, { it }, { filter = it }) }
                if (all.size > 5) item { AllThisTextField(query, { query = it }, "Buscar en el historial", Modifier.fillMaxWidth().testTag("buscar-qr")) }
            }
            val list = QrHistory.filter(all, filter, query)
            if (list.isEmpty()) item {
                EmptyState(AllThisIcons.Search, if (all.isEmpty()) "Sin códigos todavía" else "Nada por aquí", when {
                    all.isEmpty() && !data.qrHistory -> "El historial está desactivado: los códigos que leas no se guardan."
                    all.isEmpty() -> "Lo que leas o crees aparece aquí. Nada se abre sin que lo pidas."
                    filter == "Favoritos" -> "Pulsa la estrella de un código para tenerlo a mano."
                    else -> "Prueba con otro filtro o búsqueda."
                })
            }
            items(list, key = { it.id }) { q -> QrRow(q, { see(q.text) }, { store.toggleQrFav(q.id) }, { renaming = q.id }, { deleting = q }) }
            if (all.any { !it.favorite }) item {
                SubtleButton("Vaciar historial (se quedan los favoritos)", { clearing = true }, Modifier.testTag("vaciar-qr"), color = AllThisColors.InkSoft, icon = AllThisIcons.Delete)
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Guardar los códigos que leo", color = AllThisColors.Ink)
                            Text("Se guardan solo en este iPhone. Los que creas se guardan solo si tú lo pides.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Switch(data.qrHistory, { store.setQrHistory(it) }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag("guardar-leidos").spokenName("Guardar los códigos que leo"))
                    }
                }
            }
            item {
                Text("Por seguridad, AllThis nunca abre enlaces, llama, envía mensajes ni se conecta a redes por su cuenta: lo decides tú en cada código.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
    renaming?.let { id -> data.qr.firstOrNull { it.id == id } }?.let { q ->
        var name by rememberField(q.label, false, q.id)
        AlertDialog(
            onDismissRequest = { renaming = null },
            containerColor = AllThisColors.Surface,
            title = { Text("Nombre del código", color = AllThisColors.Ink) },
            text = { AllThisTextField(name, { name = it.take(60) }, "Por ejemplo: Wi-Fi de casa", Modifier.fillMaxWidth().testTag("nombre-qr")) },
            confirmButton = { TextButton({ store.renameQr(q.id, name); renaming = null }, Modifier.testTag("confirmar-nombre-qr")) { Text("Guardar", color = AllThisColors.SageDark) } },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
    deleting?.let { q -> ConfirmDelete("¿Borrar este código del historial?", { store.deleteQr(q.id); if (current == q.text) see(null); deleting = null }, { deleting = null }) }
    if (clearing) ConfirmDelete("¿Vaciar el historial? Se borran los códigos leídos y creados que no estén en favoritos. Los favoritos se quedan.",
        { store.clearQrHistory(); clearing = false }, { clearing = false })
}

@Composable
private fun QrPreview(t: String, asQr: Boolean, toggle: () -> Unit, clipSeconds: Int, keep: (String) -> Unit, show: (() -> Unit)? = null) {
    val p = remember(t) { QrPayload.parse(t) }
    val kind = remember(t) { QrInfo.kindOf(t) }
    var showSecret by remember(t) { mutableStateOf(false) }
    var copied by remember(t) { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("vista-qr")) {
        Text(p.kind, style = MaterialTheme.typography.labelLarge, color = ThemeState.current.accent)
        Text(p.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
        p.details.forEach { (k, v) -> Text("$k: $v", style = MaterialTheme.typography.bodySmall, color = if (k == "Aviso") AllThisColors.Danger else AllThisColors.InkSoft) }
        p.secret?.let { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Contraseña: " + if (showSecret) s else "••••••••", color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("clave-wifi"))
                SubtleButton(if (showSecret) "Ocultar" else "Mostrar", { showSecret = !showSecret })
            }
        }
        if (QrInfo.safeUrl(t) == null && t.contains(":") && kind != "TEXT")
            Text("AllThis no ejecuta acciones de códigos: puedes copiar, compartir o guardar el contenido.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Row {
            // Solo enlaces web (http/https): la dirección completa ya se ve arriba antes de pulsar.
            p.url?.takeIf { QrInfo.safeUrl(t) != null }?.let { u -> SubtleButton("Abrir", { Links.open(u) }, Modifier.testTag("abrir-qr")) }
            // 9-dic (2.ª ronda): la clave Wi-Fi se copia solo en este iPhone y se borra sola (Ajustes › Seguridad › Portapapeles).
            SubtleButton("Copiar", {
                val s = p.secret
                if (s != null) copied = SensitiveClip.copy(s, clipSeconds, "Clave copiada") else { Clipboard.copy(t); copied = "Copiado" }
            }, Modifier.testTag("copiar-qr"))
            if (p.secret == null) SubtleButton("Compartir", { BackupFiles.shareText(t) }, Modifier.testTag("compartir-qr"))
        }
        copied?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("qr-copiado")) }
        // 9-dic: el código grande, a pantalla completa y con el brillo al máximo (entradas, tarjetas de embarque…).
        if (show != null && QrCode.encode(t) != null) SubtleButton("Enseñar en grande", show, Modifier.testTag("ensenar-qr-leido"), icon = AllThisIcons.Qr)
        FlowRow {
            if (kind != "PRODUCT" && QrCode.encode(t) != null) SubtleButton(if (asQr) "Ocultar QR" else "Ver como QR", toggle)
            if (p.secret == null) SubtleButton("Guardar en la bandeja", { keep(if (QrInfo.safeUrl(t) != null) "Enlace leído de un código" else "Texto leído de un código") }, Modifier.testTag("bandeja-qr"))
        }
        if (asQr) QrCode.encode(t)?.let { m ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                QrImage(m)
                SubtleButton("Compartir imagen", { QrDevice.shareImage(m, "QR-${Format.today()}.png") }, icon = AllThisIcons.Share)
            }
        }
    }
}

@Composable
private fun QrRow(q: QrItem, open: () -> Unit, fav: () -> Unit, rename: () -> Unit, delete: () -> Unit) {
    val kind = remember(q.text) { QrInfo.kindOf(q.text) }
    AllThisCard(Modifier.fillMaxWidth().testTag("codigo"), onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(q.label.ifBlank { QrInfo.preview(q.text, kind) }, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(QrKinds.label(kind), if (q.origin == "creado") "creado" else q.format.ifBlank { null }, Format.date(Format.dayOf(q.at))).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
            IconButton(fav) { Icon(if (q.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (q.favorite) "Quitar de favoritos" else "Añadir a favoritos", tint = if (q.favorite) favoriteTint() else AllThisColors.InkMuted) }
            IconButton(rename) { Icon(AllThisIcons.Edit, "Poner nombre", tint = AllThisColors.InkSoft) }
            IconButton(delete) { Icon(AllThisIcons.Delete, "Borrar del historial", tint = AllThisColors.InkSoft) }
        }
    }
}
