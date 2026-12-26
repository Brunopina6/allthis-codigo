package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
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
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Categories
import com.allthis.ios.data.Classify
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocSource
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.ParsedReceipt
import kotlinx.coroutines.flow.first
import com.allthis.ios.data.PdfPasswords
import com.allthis.ios.data.PriceHistory
import com.allthis.ios.data.QtyUnit
import com.allthis.ios.data.ReceiptDraft
import com.allthis.ios.data.ReceiptLine
import com.allthis.ios.data.ReceiptParser
import com.allthis.ios.data.Store
import com.allthis.ios.data.receiptMovement
import com.allthis.ios.data.saveReceipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Importa una foto, un escaneo o un archivo como documento y lee su texto. (id del documento, texto, aviso) llega en el hilo principal. */
internal fun importAndRead(
    store: Store, scope: kotlinx.coroutines.CoroutineScope, path: String, name: String, source: String,
    onDone: (docId: String?, text: String, problem: String?) -> Unit,
) {
    scope.launch {
        val bytes = withContext(Dispatchers.Default) { FileIo.readBytes(path) }
        val doc = when (val r = Docs.import(store, bytes, name, source)) {
            is Docs.Imported.Added -> r.doc
            is Docs.Imported.Duplicate -> r.existing
            is Docs.Imported.Failed -> { onDone(null, "", r.reason); return@launch }
        }
        if (source != DocSource.FILE && source != DocSource.APP) runCatching { Device.delete(path) }
        // Un archivo repetido puede estar leyéndose todavía (recién importado en Documentos): se espera a que termine.
        Docs.reading.first { doc.id !in it }
        readDocText(store, doc.id, onDone)
    }
}

/** Varias frases seguidas; las que faltan no dejan hueco. Null si no hay ninguna. */
internal fun sentences(vararg s: String?): String? = s.filter { !it.isNullOrEmpty() }.joinToString(" ").ifEmpty { null }
/** Las páginas del papel que no se han leído: un dato vacío puede estar en ellas. Null si están todas. */
internal fun missingPages(store: Store, docId: String): String? = store.data.value.docs.firstOrNull { it.id == docId }?.ocrGap?.ifEmpty { null }

/**
 * Texto de un documento ya guardado (el leído antes o una lectura nueva). Si es un PDF con contraseña, prueba la recordada en el
 * Llavero (si la hay) y, si no vale, responde con [PdfPasswords.isLockedProblem] para que la pantalla pida la contraseña. Si se está
 * leyendo ahora mismo, responde [Docs.stillReading] (quien pueda, que espere antes a que acabe con `Docs.reading`).
 */
internal fun readDocText(store: Store, docId: String, onDone: (docId: String?, text: String, problem: String?) -> Unit) {
    val current = store.data.value.docs.firstOrNull { it.id == docId } ?: return onDone(null, "", "Ese documento ya no está.")
    if (current.ocr.isNotBlank()) return onDone(docId, current.ocr, null)
    if (docId in Docs.reading.value) return onDone(docId, "", Docs.stillReading)
    fun text() = store.data.value.docs.firstOrNull { it.id == docId }?.ocr.orEmpty()
    // Solo lo que dice la lectura: en el iPhone ya responde «protegido con contraseña» si PDFKit lo ve bloqueado (sin abrir otra vez el
    // PDF en el hilo principal).
    Docs.runOcr(store, docId) { err ->
        if (!(text().isBlank() && PdfPasswords.isLockedProblem(err))) return@runOcr onDone(docId, text(), err?.takeIf { text().isBlank() })
        PdfPasswords.openWithRemembered(store, docId) { ok, notice ->
            // Abierto con la contraseña guardada pero sin texto (un escaneo vacío): se dice eso, no que la contraseña no sirve.
            if (ok) onDone(docId, text(), if (text().isBlank()) "El PDF se abrió, pero no tiene texto que se pueda leer." else null)
            else onDone(docId, "", notice)
        }
    }
}

/** De qué pantallas hay una foto elegida que aún no ha llegado y se recogerá aunque se salga de ellas: al volver se sigue esperando. */
private val photosOnTheWay = mutableStateMapOf<String, Unit>()

/** Botones para elegir de dónde viene el papel: cámara (escáner de iOS), foto o archivo (PDF o imagen). */
@Composable
internal fun CaptureButtons(prefix: String, busy: Boolean, onPicked: (path: String, name: String, source: String) -> Unit, /** Qué decir si se eligen varios archivos y solo vale uno. Null: se usa el primero. */ onlyOne: String? = null, /** Lo que llegue se recoge aunque ya no se esté en esa pantalla. */ stays: Boolean = false, /** Para saber qué se escribió mientras llegaba la foto. */ late: LateRead? = null, onError: (String) -> Unit) {
    var here by rememberField(false); val waiting = here || prefix in photosOnTheWay
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Cámara", {
            if (!busy) {
                val tmp = "tmp/$prefix-${Store.now()}.pdf"
                Device.scanDocument(tmp) { pages, err -> if (pages != null) onPicked(tmp, "$prefix ${Format.today()}.pdf", DocSource.SCAN) else if (err != null) onError(err) }
            }
        }, Modifier.testTag("$prefix-camara"), icon = AllThisIcons.Scan)
        SubtleButton("Foto", {
            if (!busy && !waiting) Device.photoWithoutLocation({ late?.coming(); if (stays) photosOnTheWay[prefix] = Unit else here = true }) { p, err -> photosOnTheWay.remove(prefix); here = false; if (p == null) late?.notComing(); if (p != null) onPicked(p, "$prefix ${Format.today()}.jpg", DocSource.PHOTO) else if (err != null) onError(err) }
        }, Modifier.testTag("$prefix-foto"), icon = AllThisIcons.Photo)
        SubtleButton("Archivo", {
            // Solo se usa el primero; las copias temporales de los demás (iOS las hace con `asCopy`) se borran (revisión del garaje, 9-dic).
            if (!busy) FileIo.pickAny { l -> if (onlyOne != null && l.size > 1) { l.forEach { runCatching { Device.delete(it) } }; onError(onlyOne); return@pickAny }; l.drop(1).forEach { runCatching { Device.delete(it) } }; l.firstOrNull()?.let { onPicked(it, it.substringAfterLast('/'), DocSource.FILE) } }
        }, Modifier.testTag("$prefix-archivo"), icon = AllThisIcons.FolderOpen)
        if (waiting) Text("Trayendo la foto… Si está en iCloud puede tardar.", color = AllThisColors.InkSoft, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("$prefix-esperando"))
    }
}

/** Tique con la cámara, una foto o un PDF → gasto en Finanzas, con vista previa editable y el archivo guardado en Documentos. */
@Composable
fun ReceiptScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val scope = rememberOpenScope()
    var busy by rememberField(false)
    var msg by rememberField<String?>(null)
    var review by rememberField(false)
    var docId by rememberField<String?>(null)
    var parsed by rememberField<ParsedReceipt?>(null)
    var merchant by rememberField("")
    var total by rememberField("")
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var date by rememberField(Format.today().toString(), parsed?.date == null && merchant.isBlank() && total.isBlank())
    var category by rememberField("Otros")
    var keepPrices by rememberField(true)
    val lines by rememberField(mutableStateListOf<ReceiptLine>())

    val late by rememberField(LateRead())

    fun start(p: ParsedReceipt?, doc: String?) {
        late.opened(); parsed = p; docId = doc
        merchant = p?.merchant.orEmpty()
        date = p?.date ?: Format.today().toString()
        total = p?.totalCents?.let { Format.money(it).removeSuffix(" €") }.orEmpty()
        category = if (merchant.isNotBlank()) Classify.category(merchant, false, store.data.value.merchantRules).takeIf { it in Categories.expense } ?: "Otros" else "Otros"
        lines.clear(); p?.lines?.let { lines.addAll(it) }
        review = true
    }

    fun handle(id: String?, text: String, problem: String?) {
            busy = false
            val already = id?.let { store.data.value.receiptMovement(it) }
            when {
                id == null -> msg = problem ?: "No se pudo guardar el archivo."
                already != null -> msg = "Este tique ya está guardado: gasto de ${Format.money(already.cents)} del ${Format.date(already.date)}."
                // Se empezó a escribir a mano mientras se leía: no se pisa ([LateRead]).
                review -> { val link = late.whileTyping(id, docId == null); if (link) docId = id; msg = LateRead.typing(link) }
                late.afterSaving(id) -> msg = LateRead.SAVED
                else -> {
                    val p = ReceiptParser.parse(text)
                    start(p, id)
                    msg = sentences(missingPages(store, id), when {
                        text.isBlank() -> "No se ha podido leer texto${problem?.let { " ($it)" }.orEmpty()}. El archivo está guardado: rellena los datos a mano."
                        !p.foundAnything -> "No se reconoce el tique. Revisa y escribe los datos."
                        else -> null
                    })
                }
            }
    }

    fun picked(path: String, name: String, source: String) {
        busy = true; msg = null; late.reading()
        importAndRead(store, scope, path, name, source, ::handle)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (review) "Revisar tique" else "Tique a gasto", { if (review) { late.left(docId); review = false; msg = null } else onBack() }, icon = AllThisIcons.Receipt)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!review) {
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Text("Haz una foto del tique o elige un PDF", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                        Hint("Se lee en el propio iPhone (Vision). Antes de guardar ves el comercio, la fecha, el total y las líneas, y puedes corregirlos. El archivo se guarda en Documentos enlazado al gasto.")
                        CaptureButtons("tique", busy, ::picked, late = late) { msg = it }
                        SubtleButton("Apuntarlo a mano", { start(null, null); msg = null }, Modifier.testTag("tique-mano"), icon = AllThisIcons.Edit)
                        if (busy) Text("Leyendo el tique…", color = AllThisColors.InkSoft, modifier = Modifier.testTag("tique-leyendo"))
                        LateReadOffer(late, "tique") { readDocText(store, it, ::handle) }
                    }
                }
                msg?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("tique-mensaje")) { Text(m, color = AllThisColors.Ink) } } }
                val products = PriceHistory.products(data.prices).take(12)
                if (products.isNotEmpty()) item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("historial-precios")) {
                        Text("Precios de tus tiques", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                        Hint("El último precio visto en cada tienda, con su fecha (un precio antiguo puede haber cambiado).")
                        products.forEach { (key, name) ->
                            val quotes = PriceHistory.latestByStore(data.prices, key)
                            Text(name, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
                            Text(quotes.joinToString(" · ") { q -> "${q.store}: ${Format.money(q.cents)}${if (q.byUnit) " (kg o l)" else ""} (${Format.date(q.date)})" },
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        // Cesta de productos comunes, como Android: solo si hay al menos 3 con precio en todas las tiendas.
                        val basket = PriceHistory.cheapestBasket(data.prices)
                        if (basket.size > 1) {
                            Text("Cesta de productos comunes (ESTIMACIÓN con el último precio visto en cada tienda)", style = MaterialTheme.typography.bodySmall,
                                color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 10.dp))
                            basket.forEach { b ->
                                Text("${b.store}: ${Format.money(b.totalCents)} · ${b.covered} productos · desde el ${Format.date(b.oldestDate)}", style = MaterialTheme.typography.bodySmall,
                                    color = if (b == basket.first()) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.testTag("cesta-${b.store}"))
                            }
                        }
                    }
                }
            } else {
                msg?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("tique-mensaje")) { Text(m, color = AllThisColors.Ink) } } }
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        AllThisTextField(merchant, { merchant = it.take(80) }, "Comercio", Modifier.fillMaxWidth().testTag("tique-comercio"))
                        LateReadUnlink(late, docId, "tique") { docId = null; msg = LateRead.UNLINKED }
                        parsed?.nif?.let { Hint("NIF del comercio: $it") }
                        DateField("Fecha", date, { if (it != null) date = it }, Modifier.padding(top = 8.dp))
                        parsed?.time?.let { Hint("Hora del tique: $it") }
                        val cents = Format.parseMoney(total)
                        AllThisTextField(total, { total = it }, "Total (€)", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("tique-total"), number = true,
                            isError = total.isNotBlank() && cents == null, supporting = if (parsed != null && parsed?.totalCents == null) "No se encontró el total: escríbelo." else null)
                        Text("Categoría", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                        ChoiceChips(Categories.expense, category, { it }, { category = it })
                    }
                }
                if (lines.isNotEmpty()) item {
                    val sum = lines.sumOf { it.totalCents - it.discountCents }
                    val cents = Format.parseMoney(total)
                    AllThisCard(Modifier.fillMaxWidth().testTag("tique-lineas")) {
                        Text("Productos (${lines.size})", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                        lines.forEachIndexed { i, l ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(l.name, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
                                    val qty = when (l.unit) { QtyUnit.UNIT -> if (l.quantityMilli != 1000L) "${l.quantityMilli / 1000} ud · " else ""; else -> "${l.quantityMilli / 1000},${(l.quantityMilli % 1000).toString().padStart(3, '0')} ${l.unit.label} · " }
                                    Text(qty + Format.money(l.totalCents) + if (l.discountCents > 0) " − ${Format.money(l.discountCents)} dto." else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                                }
                                IconButton({ lines.removeAt(i) }, Modifier.size(40.dp).testTag("tique-linea-$i-quitar")) { Icon(AllThisIcons.Close, "Quitar ${l.name}", tint = AllThisColors.InkSoft) }
                            }
                        }
                        Text("Suma de las líneas: ${Format.money(sum)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                        if (cents != null && cents != sum) Text("No coincide con el total (${Format.money(cents)}): revisa el total o quita las líneas mal leídas.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("tique-aviso"))
                        SwitchRow("Guardar el precio de cada producto", keepPrices, { keepPrices = it }, subtitle = "Para comparar precios entre tiendas más adelante.")
                    }
                }
            }
        }
        if (review) FormSaveBar {
                    val cents = Format.parseMoney(total)
                    PrimaryButton("Guardar gasto", {
                        val id = store.saveReceipt(ReceiptDraft(merchant, date, cents!!, category, lines.toList(), docId, parsed?.nif, keepPrices))
                        review = false; late.saved()
                        msg = "Guardado: gasto de ${Format.money(cents)} en $category" + (if (docId != null) ", con el tique en Documentos." else ".")
                        if (id.isBlank()) msg = "No se pudo guardar."
                    }, Modifier.fillMaxWidth().testTag("tique-guardar"), enabled = cents != null && Format.parseDate(date) != null)
        }
    }
}
