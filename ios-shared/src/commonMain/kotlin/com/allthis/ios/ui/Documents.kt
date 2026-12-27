package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FileTypeBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.Screen
import com.allthis.ios.data.countFailedUnlock
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Days
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DocSource
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.PdfPasswords
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.Store
import com.allthis.ios.data.TextNorm
import com.allthis.ios.data.Vault
import com.allthis.ios.data.deleteDoc
import com.allthis.ios.data.saveDoc
import com.allthis.ios.data.toggleDocFav
import com.allthis.ios.data.DocLots
import com.allthis.ios.data.LotEnd
import com.allthis.ios.data.LotReport
import com.allthis.ios.data.Feedback
import com.allthis.ios.data.HapticKind
import com.allthis.ios.data.categorizeDocs
import com.allthis.ios.data.favoriteDocs
import com.allthis.ios.data.organizeDocs
import com.allthis.ios.OverrideBack
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalFocusManager
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Links
import com.allthis.ios.data.saveLinkDoc
import com.allthis.ios.data.setDocInbox
import com.allthis.ios.data.LongText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.allthis.ios.data.UndoCenter
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Documentos: importar desde Archivos, Fotos o el escáner (se guarda una copia; el original no se toca), categorías, etiquetas,
 * favoritos, caducidad con aviso para renovar, texto OCR para buscar, vista previa y compartir. Las fichas antiguas sin archivo
 * (también las traídas de Android) se siguen viendo abajo.
 */
@Composable
fun DocumentsScreen(data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit, openId: String? = null,
    /** Datos sin las secciones protegidas, para «Relacionado»; null = no se enseña. */
    related: AppData? = null) {
    // Se conserva al ir a otra pantalla: al volver de comparar sigue la ficha.
    var open by rememberField(openId)
    var msg by rememberField<String?>(null)
    // Cuántas importaciones hay en marcha: una foto puede llegar mientras se guarda otra cosa.
    var running by rememberField(0)
    val busy = running > 0
    var filter by rememberField("Todos")
    var q by rememberField("")
    var fromApp by rememberField(false)
    var attachTo by rememberField<String?>(null)
    // «Enlace» de Android: guardar una dirección como documento.
    var addLink by rememberField(false)
    var linkUrl by rememberField("")
    var linkTitle by rememberField("")
    // Elegir varios: categoría, favoritos, «Listo» o compartir de una vez, con un solo «Deshacer». Borrar no: se llevaría los archivos sin vuelta atrás.
    val pick = remember { PickState() }
    var sorting by remember { mutableStateOf(false) }
    val notice = LocalBottomNotice.current
    val scroll = rememberLazyListState()
    val focus = LocalFocusManager.current
    // Lo elegido se acaba de guardar aunque se bloquee la app o se salga de aquí.
    val scope = rememberOpenScope()
    val here = LocalScreenHere.current
    // El resultado de una importación llega por un flujo, como los datos del Store: la pantalla lo recoge en su hilo aunque el bucle termine en otro.
    val imported by rememberField(remember { MutableStateFlow<List<ImportDone>>(emptyList()) })
    val importDone by imported.collectAsState()
    LaunchedEffect(importDone) { importDone.forEach { r ->
        running--; imported.update { it - r }; if (r.msg != null) msg = listOfNotNull(msg, r.msg).joinToString("\n")
        // Con otra ficha abierta no se cambia: puede tener cosas sin guardar.
        if (r.open != null && !pick.on && open == null && !fromApp) open = r.open
    } }

    // Abierto desde el buscador: «Volver» regresa al buscador.
    data.docs.firstOrNull { it.id == open }?.let { d -> DocDetailScreen(d, store, onBack = { if (d.id == openId) onBack() else open = null }, go = go, data = related); return }

    /** Importa uno o varios archivos; [cleanup] borra las copias temporales (nunca el original). */
    fun importAll(paths: List<Pair<String, String>>, source: String, recId: String? = null, cleanup: Boolean = true) {
        if (paths.isEmpty()) return
        if (running == 0) msg = null
        running++
        scope.launch {
            var added: DocItem? = null; var count = 0
            val problems = mutableListOf<String>()
            for ((path, name) in paths) {
                val bytes = withContext(Dispatchers.Default) { FileIo.readBytes(path) }
                when (val r = Docs.import(store, bytes, name, source, recId)) {
                    is Docs.Imported.Added -> { count++; added = r.doc; Docs.runOcr(store, r.doc.id) }
                    is Docs.Imported.Duplicate -> problems += "«${Docs.safeName(name)}» ya estaba guardado como «${r.existing.title}»."
                    is Docs.Imported.Failed -> problems += "«${Docs.safeName(name)}»: ${r.reason}"
                }
                if (cleanup) runCatching { Device.delete(path) }
            }
            val text = (if (count > 1) listOf("Guardados $count documentos.") else emptyList<String>()).plus(problems).joinToString("\n").ifBlank { null }
            // Fuera ya de Documentos no hay dónde decirlo: lo que no se ha guardado se avisa abajo.
            if (here?.open == false) { if (problems.isNotEmpty()) UndoCenter.tell(text.orEmpty()) }
            else imported.update { it + ImportDone(text, if (count == 1 && problems.isEmpty()) added?.id else null, Store.newId()) }
        }
    }

    fun pickFiles(recId: String? = null) = FileIo.pickAny { list -> importAll(list.map { it to it.substringAfterLast('/') }, DocSource.FILE, recId) }

    if (fromApp) {
        com.allthis.ios.OverrideBack { fromApp = false }
        // Los escaneos son de «Escáner»: con esa sección cerrada, ni sus nombres.
        if (closedNode(data, "files.scanner")) return NodeLockScreen("files.scanner", com.allthis.ios.data.Biometrics.kind() ?: "el código", { fromApp = false }, onFail = { store.countFailedUnlock() })
        val files = data.files.filter { it.kind != FileKind.VOICE }
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Elegir de AllThis", { fromApp = false })
            LazyColumn(Modifier.testTag("de-allthis-lista"), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + notice.space), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (files.isEmpty()) item { EmptyState(AllThisIcons.Files, "Sin archivos", "Aquí salen los escaneos y PDF hechos con AllThis o traídos de Android.") }
                items(files, key = { it.id }) { f ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("de-allthis"), onClick = {
                        fromApp = false
                        // Se copia: el archivo de «Escanear a PDF» sigue donde estaba.
                        importAll(listOf(f.path to f.name + "." + f.path.substringAfterLast('.', "pdf")), DocSource.APP, attachTo, cleanup = false)
                        attachTo = null
                    }) {
                        Text(f.name, color = AllThisColors.Ink)
                        Text("${f.kind} · ${Format.date(Format.dayOf(f.at))}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
        }
        return
    }

    val today = Format.today()
    val linked = data.docs.mapNotNull { it.recId }.toSet()
    val legacy = data.records.filter { it.kind == "document" && it.id !in linked }.sortedBy { it.endDate ?: "9999" }
    // La categoría elegida sigue en los filtros aunque ya no le quede ningún documento (antes desaparecía el filtro marcado
    // y la lista se quedaba vacía sin ningún filtro seleccionado).
    val cats = (data.docs.map { it.category } + listOfNotNull(filter.takeIf { it in Docs.categories })).distinct().sorted()
    val shown = remember(data.docs, filter, q, today) { data.docs.filter { d ->
        when (filter) {
            "Todos" -> true
            "Favoritos" -> d.favorite
            "Caducan" -> Docs.expiringSoon(d, today)
            "Bandeja" -> d.inInbox
            else -> d.category == filter
        } && (q.isBlank() || TextNorm.matches(listOf(d.title, d.fileName, d.category, d.tags.joinToString(" "), d.reference, d.note, d.ocr, d.url).joinToString(" "), q))
    }.sortedWith(compareByDescending<DocItem> { it.favorite }.thenByDescending { it.updatedAt }) }
    val ids = remember(shown) { shown.map { it.id } }
    val chosen = pick.now(ids).toSet().let { c -> shown.filter { it.id in c } }
    val act: ((Set<String>) -> LotReport) -> Unit = { change ->
        pick.run(ids) { some ->
            val r = change(some)
            if (r.end == LotEnd.DONE) { Feedback.play(data, HapticKind.SUCCESS); null } else r.text
        }
    }
    OverrideBack(pick.on) { pick.stop() }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Documentos", { if (pick.on) pick.stop() else onBack() }, icon = nodeStyle("files.documents").icon) {
            if (!pick.on) IconButton({ go(Screen.Vault) }, Modifier.testTag("ir-boveda")) { Icon(AllThisIcons.Vault, "Bóveda", tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.weight(1f).testTag("documentos-lista"), scroll, contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + if (pick.on) 0.dp else notice.space), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!pick.on) item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Añadir documento", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Se guarda una copia en AllThis: el original no se toca. Si ya lo tenías, no se guarda dos veces.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(if (busy) "Guardando…" else "Desde Archivos", { if (!busy) pickFiles() }, Modifier.fillMaxWidth().testTag("doc-archivos"), icon = AllThisIcons.FolderOpen)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Fotos", {
                            if (!busy) Device.photoWithoutLocation { p, err ->
                                if (p != null) importAll(listOf(p to "Foto ${Format.today()}.jpg"), DocSource.PHOTO) else if (err != null) msg = err
                            }
                        }, Modifier.testTag("doc-foto"), icon = AllThisIcons.Photo)
                        SubtleButton("Escanear", {
                            if (!busy) {
                                val tmp = "tmp/escaneo-${Store.now()}.pdf"
                                Device.scanDocument(tmp) { pages, err ->
                                    if (pages != null) importAll(listOf(tmp to "Escaneo ${Format.today()}.pdf"), DocSource.SCAN) else if (err != null) msg = err
                                }
                            }
                        }, Modifier.testTag("doc-escanear"), icon = AllThisIcons.Scan)
                        SubtleButton("De AllThis", { attachTo = null; fromApp = true }, Modifier.testTag("doc-de-allthis"), icon = AllThisIcons.Files)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Enlace", { addLink = !addLink }, Modifier.testTag("doc-enlace"), icon = AllThisIcons.Link)
                        SubtleButton("Ficha sin archivo", { go(Screen.RecordEdit("document", null)) }, Modifier.testTag("doc-ficha"), icon = AllThisIcons.Add)
                    }
                    if (addLink) {
                        val normalized = Docs.normalizeUrl(linkUrl)
                        AllThisTextField(linkUrl, { linkUrl = it.take(2000) }, "Dirección (https://…)", Modifier.fillMaxWidth().testTag("enlace-direccion"), leading = AllThisIcons.Link,
                            isError = linkUrl.isNotBlank() && normalized == null)
                        Spacer(Modifier.height(6.dp))
                        AllThisTextField(linkTitle, { linkTitle = it.take(200) }, "Nombre (opcional)", Modifier.fillMaxWidth().testTag("enlace-nombre"))
                        Row {
                            PrimaryButton("Guardar enlace", {
                                val id = store.saveLinkDoc(linkUrl, linkTitle)
                                if (id != null) { addLink = false; linkUrl = ""; linkTitle = ""; open = id } else msg = "Esa dirección no vale: tiene que ser http o https."
                            }, Modifier.testTag("enlace-guardar"), enabled = normalized != null)
                            SubtleButton("Cancelar", { addLink = false; linkUrl = ""; linkTitle = "" })
                        }
                    }
                }
            }
            if (!pick.on) msg?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("mensaje-documentos")) { Text(m, color = AllThisColors.Ink) } } }
            // 9-dic: seguros con su plazo para no renovar y el plan por si se pierde el iPhone.
            if (!pick.on) item {
                val policies = com.allthis.ios.data.Insurance.active(data.records).size + com.allthis.ios.data.Insurance.cars(data).size
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton(if (policies > 0) "Seguros ($policies)" else "Seguros", { go(Screen.Insurance) }, Modifier.testTag("ir-seguros"), icon = AllThisIcons.Warranty)
                    SubtleButton("Si pierdes el iPhone", { go(Screen.LostPhone) }, Modifier.testTag("ir-plan-iphone"), icon = AllThisIcons.Lock)
                }
            }
            if (data.docs.isNotEmpty()) {
                item { AllThisTextField(q, { q = it; pick.clear() }, "Buscar en documentos (también su texto)", Modifier.fillMaxWidth().testTag("buscar-documentos"), leading = AllThisIcons.Search) }
                // Con cuántos hay, como Android («Todos (12)», «Caducan pronto (2)»).
                val expiring = data.docs.count { Docs.expiringSoon(it, today) }
                val inbox = data.docs.count { it.inInbox }
                val filters = listOf("Todos", "Favoritos") + (if (expiring > 0 || filter == "Caducan") listOf("Caducan") else emptyList()) +
                    (if (inbox > 0 || filter == "Bandeja") listOf("Bandeja") else emptyList()) + cats
                item {
                    ChoiceChips(filters, filter, { when (it) {
                        "Todos" -> "Todos (${data.docs.size})"; "Caducan" -> "Caducan pronto ($expiring)"; "Bandeja" -> "En la bandeja ($inbox)"; else -> it
                    } }, { filter = it; pick.clear() })
                }
                if (!pick.on && shown.isNotEmpty()) item {
                    SubtleButton("Seleccionar", { focus.clearFocus(); pick.start(); scroll.requestScrollToItem(0) }, Modifier.heightIn(min = 48.dp).testTag("elegir-empezar"), icon = AllThisIcons.Check)
                }
            }
            items(shown, key = { it.id }) { d -> if (pick.on) PickRow(d.id in pick, { pick.toggle(d.id) }, Modifier.testTag("elegir-doc-${d.id}")) { DocText(d, today) } else DocRow(d, today, { open = d.id }, { store.toggleDocFav(d.id) }) }
            if (data.docs.isNotEmpty() && shown.isEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("documentos-sin-resultados")) {
                    Text(if (q.isNotBlank()) "Ningún documento con «${LongText.bar(q, 30)}» en este filtro." else "Ningún documento con ese filtro.", color = AllThisColors.InkSoft)
                    SubtleButton("Ver todos", { filter = "Todos"; q = ""; pick.clear() }, Modifier.testTag("ver-todos-documentos"))
                }
            }
            if (data.docs.isEmpty() && legacy.isEmpty()) item {
                EmptyState(AllThisIcons.Files, "Sin documentos", "Guarda aquí el DNI, el seguro, contratos o facturas: con categoría, aviso antes de caducar y su texto para buscarlos.")
            }
            if (legacy.isNotEmpty() && !pick.on) {
                item { Text("Fichas sin archivo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp)) }
                items(legacy, key = { "rec-" + it.id }) { r ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("ficha-documento"), onClick = { go(Screen.RecordEdit("document", r.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                                RecordSpecs.documents.subtitle(r).takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                            }
                            RecordSpecs.documents.badge(r, today)?.let { BadgePill(it) }
                        }
                        FlowRow {
                            SubtleButton("Adjuntar archivo", { pickFiles(r.id) }, Modifier.testTag("adjuntar-${r.id}"), icon = AllThisIcons.Attach)
                            SubtleButton("De AllThis", { attachTo = r.id; fromApp = true })
                        }
                    }
                }
            }
        }
        if (pick.on) {
            val none = chosen.isEmpty()
            val unfav = !none && chosen.all { it.favorite }
            PickBar(chosen.size, shown.size, "Toca los documentos que quieras", pick.message, { pick.all(ids) }, { pick.stop() }, listOfNotNull(
                PickAction("Categoría", AllThisIcons.Label, "elegir-categoria") { sorting = true },
                PickAction(if (unfav) "Quitar de favoritos" else "A favoritos", if (unfav) AllThisIcons.StarFilled else AllThisIcons.Star, "elegir-favoritos") { act { store.favoriteDocs(it, !unfav) } },
                if (chosen.any { it.inInbox }) PickAction("Listo", AllThisIcons.Check, "elegir-listo") { act(store::organizeDocs) } else null,
                PickAction("Compartir", AllThisIcons.Share, "elegir-compartir") {
                    val out = DocLots.share(chosen, FileIo::exists)
                    if (out.files.size == 1) Device.share(out.files.first()) else if (out.files.isNotEmpty()) Device.shareMany(out.files) else if (out.text.isNotEmpty()) BackupFiles.shareText(out.text)
                    // Compartir no cambia nada: lo elegido sigue marcado, por si se quiere hacer algo más.
                    pick.say(out.left)
                },
            ), male = true)
        }
    }
    if (sorting && pick.on && chosen.isNotEmpty()) DocCategoryDialog(chosen, { c -> sorting = false; act { store.categorizeDocs(it, c) } }) { sorting = false }
    else sorting = false
}

/** Nombre, datos, caducidad y bandeja: lo mismo en la lista y al elegir varios. */
@Composable
private fun DocText(d: DocItem, today: kotlinx.datetime.LocalDate) {
    Text(d.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(listOfNotNull(d.category, d.reference.ifBlank { null }, if (Docs.isLink(d)) Docs.linkTitle(d.url) else formatBytes(d.size),
        d.createdAt.takeIf { it > 0 }?.let { Format.date(Format.dayOf(it)) }, d.tags.takeIf { it.isNotEmpty() }?.joinToString(", ") { "#$it" }).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Docs.badge(d, today)?.let { Spacer(Modifier.height(4.dp)); BadgePill(it, maxLines = 2) }
    if (d.inInbox) Text("En la bandeja", style = MaterialTheme.typography.labelSmall, color = AllThisColors.SageDark, modifier = Modifier.testTag("doc-en-bandeja"))
}

@Composable
private fun DocRow(d: DocItem, today: kotlinx.datetime.LocalDate, onOpen: () -> Unit, onFav: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("documento"), onClick = onOpen) {
        val star: @Composable () -> Unit = {
            IconButton(onFav) { Icon(if (d.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (d.favorite) "Quitar de favoritos" else "Marcar favorito", tint = AllThisColors.SageDark) }
        }
        // Con letra grande el texto va a todo lo ancho: entre los dos iconos partía las palabras.
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.4f) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { FileTypeBadge(d.mime, Docs.isLink(d)); star() }
            DocText(d, today)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            FileTypeBadge(d.mime, Docs.isLink(d))
            Column(Modifier.weight(1f).padding(start = 12.dp)) { DocText(d, today) }
            star()
        }
    }
}

@Composable
private fun DocDetailScreen(d: DocItem, store: Store, onBack: () -> Unit, go: (Screen) -> Unit = {}, data: AppData? = null) {
    // La barra de «Deshacer» de la lista espera a volver a ella: aquí taparía el final, y en «Enseñar» la vería otra persona.
    HoldUndoBar()
    // PDF con contraseña (11-dic): «Leer texto» la pide en vez de decir solo que no se pudo leer.
    // Se guarda el texto que tenía al pedirla: si el PDF se abre en otra pantalla (el lector de nóminas), ya no hace falta.
    var askedWith by rememberField<String?>(null, false, d.id)
    val askPassword = askedWith == d.ocr
    var passwordTriedSaved by rememberField(false, false, d.id)
    // Un PDF con contraseña importado aquí: la lectura automática falla y la ficha decía solo «No se pudo leer el texto». Se mira
    // en segundo plano si está bloqueado (sin abrir el PDF en el hilo principal) y, si lo está, se pide la contraseña directamente.
    var lockedPdf by remember(d.id) { mutableStateOf(false) }
    var lockedDismissed by rememberField(false, false, d.id)
    LaunchedEffect(d.id, d.ocrState) {
        lockedPdf = d.ocrState == OcrState.FAILED && d.mime == "application/pdf" && withContext(Dispatchers.Default) { com.allthis.ios.data.PdfLock.isLocked(d.path) }
    }
    // Con la ficha abierta, los datos pueden cambiar en otro sitio («Deshacer» agitando): cada campo los sigue, salvo que ya se haya tocado.
    var title by rememberField(d.title, true, d.id)
    var category by rememberField(d.category, true, d.id)
    var tags by rememberField(d.tags.joinToString(", "), true, d.id)
    var reference by rememberField(d.reference, true, d.id)
    var expires by rememberField(d.expires, true, d.id)
    // Días de antelación y «Sin aviso»: van juntos.
    var notice by rememberField(d.remindDays to d.noReminder, true, d.id)
    val (remind, noReminder) = notice
    var note by rememberField(d.note, true, d.id)
    var msg by rememberField<String?>(null, false, d.id)
    var confirm by remember { mutableStateOf(false) }
    var confirmUrl by remember { mutableStateOf(false) }
    // El texto leído (puede ser un DNI) se vuelve a tapar con cada bloqueo.
    var showText by remember(d.id) { mutableStateOf(false) }
    LaunchedEffect(askPassword) { if (askedWith != null && !askPassword) { askedWith = null; msg = null } }
    val cards = rememberSaveableStateHolder()
    val vaultOpen by Vault.unlocked.collectAsState()
    val isLink = Docs.isLink(d)
    val changed = title != d.title || category != d.category || tags != d.tags.joinToString(", ") || reference != d.reference || expires != d.expires ||
        remind != d.remindDays || noReminder != d.noReminder || note != d.note
    // 9-dic: salir con cambios sin guardar pregunta antes (se perdían sin avisar) y mover a la bóveda pide confirmación, como Android.
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmVault by remember { mutableStateOf(false) }
    // Adónde se va al contestar: atrás, o a comparar.
    var compare by remember { mutableStateOf(false) }
    fun leave() { if (compare) go(Screen.DocCompare(d.id)) else onBack() }
    val back: () -> Unit = { compare = false; if (changed && title.isNotBlank()) { confirmLeave = true } else onBack() }
    // Deslizar desde el borde (o Esc) hace lo mismo que la flecha: vuelve a la lista y, con cambios sin guardar, pregunta antes.
    com.allthis.ios.OverrideBack(onBack = back)
    fun edited() = d.copy(title = title, category = category, tags = tags.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.distinct(),
        reference = reference.trim(), expires = expires, remindDays = remind, noReminder = noReminder, note = note)

    /** Los campos, como está guardado: al guardar (sin espacios de más; si no, parecería que falta algo) y al descartar. */
    fun fill(s: DocItem) { title = s.title; category = s.category; tags = s.tags.joinToString(", "); reference = s.reference; expires = s.expires; notice = s.remindDays to s.noReminder; note = s.note }
    fun save() { store.saveDoc(edited()); store.data.value.docs.firstOrNull { it.id == d.id }?.let(::fill) }

    // 9-dic: «Enseñar» a pantalla completa. Las páginas llegan por un flujo (el renderizado de iOS responde en el hilo principal).
    val showFlow = remember(d.id) { MutableStateFlow<ShowContent?>(null) }
    val showing by showFlow.collectAsState()
    showing?.let { c -> ShowScreen(d.title, c) { showFlow.value = null }; return }
    fun show() {
        val bytes = FileIo.readBytes(d.path) ?: run { msg = "No se encuentra el archivo en este iPhone."; return }
        com.allthis.ios.data.ScreenShow.pages(bytes, d.mime) { pages, err -> if (pages != null) showFlow.value = ShowContent.Pages(pages) else msg = err }
    }

    // 9-dic: lo que se lee en el documento (DNI, pasaporte, carné, tarjeta sanitaria, póliza). Si la zona MRZ no cuadra, una segunda
    // lectura exacta de Vision (sin corrección de idioma); llega por un flujo, como los demás resultados que no son de Compose.
    val exactFlow = remember(d.id) { MutableStateFlow<String?>(null) }
    val exact by exactFlow.collectAsState()
    val today = Format.today()
    val found = remember(d.ocr, exact) { com.allthis.ios.data.DocFields.extract(listOfNotNull(d.ocr, exact).joinToString("\n"), today) }
    LaunchedEffect(d.id, d.ocr) {
        if (exact == null && d.ocr.isNotBlank() && Docs.canOcr(d.mime) && com.allthis.ios.data.DocFields.extract(d.ocr, today).mrzSuspect)
            com.allthis.ios.data.Ocr.recognizeExact(d.path) { t, _ -> exactFlow.value = t.orEmpty() }
    }
    var foundDismissed by rememberField(false, false, d.id)
    var savedMsg by rememberField<String?>(null, false, d.id)
    val foundDiff = com.allthis.ios.data.DocFields.differences(found, category, reference, expires, if (noReminder) -1 else remind)

    Column(Modifier.fillMaxSize()) {
        // El nombre entero está en el campo «Nombre»; en la barra va recortado para que no ocupe media pantalla.
        ScreenTopBar(LongText.bar(d.title), back) {
            IconButton({ store.toggleDocFav(d.id) }) { Icon(if (d.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (d.favorite) "Quitar de favoritos" else "Marcar favorito", tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.weight(1f).testTag("doc-ficha-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Llegó a la bandeja (archivo compartido en Android): revisar nombre y categoría y marcarlo como organizado.
            if (d.inInbox) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("doc-bandeja")) {
                    Text("Está en tu bandeja. Revisa el nombre y la categoría y márcalo como organizado.", color = AllThisColors.Ink)
                    SubtleButton("Listo", { store.setDocInbox(d.id, false); msg = "Organizado." }, Modifier.testTag("doc-listo"), icon = AllThisIcons.Check)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FileTypeBadge(d.mime, isLink)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            if (isLink) Text(d.url, color = AllThisColors.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("doc-url"))
                            else Text(d.fileName, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text((if (isLink) "Enlace" else "${formatBytes(d.size)} · ${d.source}") + " · ${Format.date(Format.dayOf(d.createdAt))}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                    if (isLink) FlowRow {
                        // Como Android: un enlace solo se abre después de confirmarlo.
                        SubtleButton("Abrir enlace", { confirmUrl = true }, Modifier.testTag("abrir-enlace"), icon = AllThisIcons.OpenExternal)
                        SubtleButton("Compartir", { BackupFiles.shareText(listOf(d.title, d.url).filter { it.isNotBlank() }.distinct().joinToString("\n")) }, Modifier.testTag("compartir-documento"), icon = AllThisIcons.Share)
                    } else FlowRow {
                        SubtleButton("Ver", { if (FileIo.exists(d.path)) FileIo.preview(d.path) else msg = "No se encuentra el archivo en este iPhone." }, Modifier.testTag("ver-documento"), icon = AllThisIcons.Visibility)
                        // Como «Ver»: si el archivo ya no está (copia restaurada sin archivos, por ejemplo) se dice, en vez de abrir una hoja vacía.
                        SubtleButton("Compartir", { if (FileIo.exists(d.path)) Device.share(d.path) else msg = "No se encuentra el archivo en este iPhone: no se puede compartir." },
                            Modifier.testTag("compartir-documento"), icon = AllThisIcons.Share)
                    }
                    if (com.allthis.ios.data.DocCompare.can(d)) SubtleButton("Comparar con otra versión", { compare = true; if (changed && title.isNotBlank()) confirmLeave = true else leave() },
                        Modifier.testTag("comparar-documento"), icon = AllThisIcons.Compare)
                    if (!isLink && com.allthis.ios.data.ShowMode.canShow(d.mime))
                        SubtleButton("Enseñar", ::show, Modifier.testTag("ensenar-documento"), icon = AllThisIcons.Visibility)
                    if (!isLink) Text("«Compartir» también sirve para guardarlo en Archivos o abrirlo con otra app. «Enseñar» lo pone a pantalla completa, con el brillo al máximo, y para salir pide Face ID.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
            // Encontrado en el texto: se propone, y solo se rellena (sin guardar) si la persona pulsa «Rellenar».
            if (!foundDismissed && foundDiff.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("doc-encontrado")) {
                    Text("Encontrado en el documento" + (found.kind?.let { " ($it)" } ?: ""), fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    foundDiff.filter { it.first != "Tipo" }.forEach { (k, v) -> Text("$k: $v", color = AllThisColors.Ink, modifier = Modifier.testTag("encontrado-dato")) }
                    found.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                    Text("Revísalo: la lectura automática puede equivocarse. No se guarda nada hasta que pulses «Guardar cambios».",
                        style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                    FlowRow {
                        SubtleButton("Rellenar", {
                            found.category?.let { category = it }
                            found.number?.let { reference = it }
                            found.expires?.let { expires = it; notice = (found.remindDays ?: remind) to false }
                            foundDismissed = true
                            msg = "Rellenado. Revisa los datos y pulsa «Guardar cambios»."
                        }, Modifier.testTag("rellenar-campos"), icon = AllThisIcons.Check)
                        SubtleButton("Ahora no", { foundDismissed = true }, Modifier.testTag("rellenar-no"))
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it.take(LongText.MAX_TITLE) }, "Nombre", Modifier.testTag("doc-nombre"))
                    Spacer(Modifier.height(8.dp))
                    Text("Categoría", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    ChoiceChips(Docs.categories, category, { it }, { category = it })
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(tags, { tags = it }, "Etiquetas (separadas por comas)", Modifier.testTag("doc-etiquetas"))
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(reference, { reference = it }, "Número o referencia", Modifier.testTag("doc-referencia"))
                    Spacer(Modifier.height(8.dp))
                    DateField("Caduca", expires, { expires = it }, Modifier.testTag("doc-caduca"), allowClear = true)
                    if (expires != null) {
                        Docs.expiryText(expires, Format.today())?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark, modifier = Modifier.testTag("doc-caducidad")) }
                        Spacer(Modifier.height(6.dp))
                        Text("Avisar para renovarlo", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        // 0 = «Sin aviso» (como Android); se guarda aparte para no perder los días elegidos.
                        ChoiceChips(listOf(0) + Docs.remindChoices, if (noReminder) 0 else remind, { if (it == 0) "Sin aviso" else "$it días antes" },
                            { notice = if (it == 0) remind to true else it to false })
                    }
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(note, { note = it }, "Nota", Modifier.testTag("doc-nota"), singleLine = false, minLines = 2)
                }
            }
            msg?.let { m -> item { Text(m, color = AllThisColors.InkSoft, modifier = Modifier.testTag("mensaje-documento")) } }
            if (!isLink) item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Texto del documento", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    // Se observa: así, al pulsar «Leer texto» con una lectura colgada, la ficha pasa enseguida a «Leyendo el texto…».
                    val readingIds by Docs.reading.collectAsState()
                    val reading = Docs.isReading(d, readingIds)
                    val state = when (d.ocrState) {
                        // Un «leyendo» que quedó de antes (la app se cerró a mitad) ya no está en marcha: se puede volver a leer.
                        OcrState.RUNNING -> if (reading) "Leyendo el texto…" else "La lectura anterior no terminó (se cerró la app). Pulsa «Leer texto» para intentarlo otra vez."
                        OcrState.DONE -> "${d.ocr.length} caracteres leídos. Se usan para encontrarlo en el buscador."
                        OcrState.EMPTY -> if (d.ocrGap.isNotEmpty()) "No se ha encontrado texto en lo que se ha podido leer." else if (Docs.canOcr(d.mime)) "No se ha encontrado texto." else "Este tipo de archivo no se puede leer con OCR."
                        OcrState.FAILED -> if (lockedPdf) "Este PDF tiene contraseña: escríbela para leer su texto." else "No se pudo leer el texto."
                        else -> "Aún sin leer."
                    }
                    Text(state, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("estado-ocr"))
                    if (!reading && d.ocrGap.isNotEmpty()) Text(d.ocrGap, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("falta-ocr"))
                    // Con letra grande no caben los tres en una línea.
                    androidx.compose.foundation.layout.FlowRow {
                        if (Docs.canOcr(d.mime) && !reading) SubtleButton(if (d.ocrState == OcrState.DONE) "Volver a leer" else "Leer texto", {
                            Docs.runOcr(store, d.id) { e ->
                                if (!PdfPasswords.isLockedProblem(e)) { if (e != null) msg = e; return@runOcr }
                                // Primero la contraseña guardada en el Llavero (si la hay); solo si no sirve se pide.
                                PdfPasswords.openWithRemembered(store, d.id) { ok, notice ->
                                    when {
                                        ok -> { askedWith = null; msg = notice ?: "PDF abierto con la contraseña guardada en el Llavero: texto leído." }
                                        PdfPasswords.isLockedProblem(notice) -> { askedWith = store.data.value.docs.firstOrNull { it.id == d.id }?.ocr; passwordTriedSaved = PdfPasswords.triedSaved(notice); msg = notice }
                                        else -> msg = notice
                                    }
                                }
                            }
                        }, Modifier.testTag("leer-texto"), icon = AllThisIcons.Text)
                        if (d.ocr.isNotBlank()) SubtleButton(if (showText) "Ocultar" else "Ver texto", { showText = !showText }, Modifier.testTag("ver-texto"))
                        if (d.ocr.isNotBlank()) SubtleButton("Copiar texto", { msg = com.allthis.ios.data.SensitiveClip.copy(d.ocr, store.data.value.clipboardSeconds, "Texto copiado") + ". No pasa al Mac ni al iPad." }, Modifier.testTag("copiar-texto"), icon = AllThisIcons.Copy)
                    }
                    if (showText) SelectionContainer { Text(d.ocr, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("texto-ocr")) }
                    if (d.ocrState == OcrState.DONE) Text("Lectura automática en el iPhone: puede contener errores.", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                }
            }
            if (!isLink && (askPassword || lockedPdf && !lockedDismissed)) card(cards, "clave") {
                PdfPasswordCard(d.id, store, "documento", onOpened = { notice -> askedWith = null; lockedDismissed = true; msg = notice ?: "PDF abierto: texto leído." },
                    onCancel = { askedWith = null; lockedDismissed = true }, triedSaved = passwordTriedSaved)
            }
            // «Leer como nómina» y «Leer como certificado 10-T» (11-dic): abren el lector con este archivo; nada se guarda sin revisarlo.
            if (!isLink && Docs.canOcr(d.mime)) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("documento-leer-como")) {
                    Text("Leer como…", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Pasa este archivo al lector y revisa los datos antes de guardar nada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    // Si aún se está leyendo, el lector espera a que termine (antes abría la revisión vacía).
                    val readingNow by Docs.reading.collectAsState()
                    if (Docs.isReading(d, readingNow)) Text("Se está leyendo el texto: el lector esperará a que termine.", style = MaterialTheme.typography.bodySmall,
                        color = AllThisColors.InkSoft, modifier = Modifier.testTag("documento-leer-como-espera"))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Nómina", { com.allthis.ios.data.SharedHandoff.putPayslipDoc(d.id); go(Screen.Payslip) }, Modifier.testTag("documento-leer-nomina"), icon = AllThisIcons.Payslip)
                        SubtleButton("Certificado 10-T", { com.allthis.ios.data.SharedHandoff.putCertDoc(d.id); go(Screen.Cert10T) }, Modifier.testTag("documento-leer-10t"), icon = AllThisIcons.Payslip)
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Más privado", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("En la bóveda se guarda cifrado con su categoría, caducidad y notas, solo se abre con Face ID o el código y no sale en el buscador. Si caduca, el aviso solo dice «Renovar un documento de la bóveda».", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    SubtleButton("Mover a la bóveda", { confirmVault = true }, Modifier.testTag("mover-boveda"), icon = AllThisIcons.Vault)
                }
            }
            // Relaciones con registros, gastos, notas… (con el motivo de cada una).
            data?.let { all -> card(cards, "relacionado") { RelatedCard(com.allthis.ios.data.Relations.Ref(com.allthis.ios.data.DataSearch.Target.DOC, d.id), all, store, go) } }
            item { SubtleButton("Borrar de AllThis", { confirm = true }, Modifier.testTag("borrar-documento"), color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
        }
        // Solo con algo que guardar: al consultar un documento no hace falta la barra. Lo guardado se dice en el mismo sitio.
        if (changed) FormSaveBar {
            PrimaryButton("Guardar cambios", {
                save()
                savedMsg = if (expires != null && !noReminder) "Guardado. Te avisará ${remind} días antes de que caduque (si los avisos están activados en Ajustes)." else "Guardado."
            }, Modifier.fillMaxWidth().testTag("guardar-documento"), enabled = title.isNotBlank())
        } else savedMsg?.let { m -> FormSaveBar { Text(m, color = AllThisColors.Ink, modifier = Modifier.testTag("documento-guardado").semantics { liveRegion = LiveRegionMode.Polite }) } }
    }
    if (confirm) ConfirmDelete(if (isLink) "¿Borrar el enlace «${d.title}» de AllThis?" else "¿Borrar «${d.title}» de AllThis? Se borra la copia guardada aquí; el original (en Archivos, Fotos…) no se toca.",
        { confirm = false; if (store.deleteDoc(d.id)) onBack() else msg = "No se ha podido borrar: sigue en Documentos. Vuelve a intentarlo." }, { confirm = false })
    if (confirmUrl) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmUrl = false },
        containerColor = AllThisColors.Surface,
        title = { Text("¿Abrir este enlace?", color = AllThisColors.Ink) },
        text = { Text(d.url, color = AllThisColors.Ink, fontWeight = FontWeight.Medium) },
        confirmButton = { androidx.compose.material3.TextButton({ confirmUrl = false; Links.open(d.url) }, Modifier.testTag("confirmar-abrir-enlace")) { Text("Abrir", color = AllThisColors.Ink) } },
        dismissButton = { androidx.compose.material3.TextButton({ confirmUrl = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
    // «¿Mover a la bóveda?» de Android. Los cambios de la ficha que aún no se habían guardado van también (antes se perdían).
    if (confirmVault) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmVault = false },
        containerColor = AllThisColors.Surface,
        title = { Text("¿Mover a la bóveda?", color = AllThisColors.Ink) },
        text = {
            Text((if (isLink) "El enlace" else "El archivo") + ", su categoría, caducidad, notas y el texto leído se cifrarán con la clave de este iPhone. " +
                "Dejará de salir en Documentos y en el buscador, y para verlo se pedirá Face ID o el código." +
                (if (changed && title.isNotBlank()) " Se guardan también los cambios que aún no habías guardado." else ""), color = AllThisColors.Ink)
        },
        confirmButton = {
            androidx.compose.material3.TextButton({
                confirmVault = false
                val doc = if (changed && title.isNotBlank()) edited().also { save() } else d
                fun move() { val e = Vault.moveDoc(store, store.data.value.docs.firstOrNull { it.id == doc.id } ?: doc); if (e == null) { Vault.lock(); onBack() } else msg = e }
                if (vaultOpen) move() else Vault.unlock(store) { e -> if (e == null) move() else msg = e }
            }, Modifier.testTag("confirmar-mover-boveda")) { Text("Mover y cifrar", color = AllThisColors.Ink) }
        },
        dismissButton = { androidx.compose.material3.TextButton({ confirmVault = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
    if (confirmLeave) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmLeave = false },
        containerColor = AllThisColors.Surface,
        title = { Text("¿Salir sin guardar?", color = AllThisColors.Ink) },
        text = { Text("Has cambiado datos de «${LongText.bar(d.title)}» que aún no están guardados.", color = AllThisColors.Ink) },
        confirmButton = {
            androidx.compose.material3.TextButton({ confirmLeave = false; save(); leave() }, Modifier.testTag("salir-guardando")) { Text("Guardar y salir", color = AllThisColors.Ink) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton({ confirmLeave = false; fill(d); leave() }, Modifier.testTag("salir-sin-guardar")) { Text("Salir sin guardar", color = AllThisColors.Danger) }
        },
    )
}

/** Lo que deja una importación de documentos: el aviso, el documento que abrir y cuál es (dos resultados iguales cuentan como dos). */
private data class ImportDone(val msg: String?, val open: String?, val id: String)
