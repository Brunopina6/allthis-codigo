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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Comparison
import com.allthis.ios.data.FoodSearch
import com.allthis.ios.data.Format
import com.allthis.ios.data.Gtin
import com.allthis.ios.data.Links
import com.allthis.ios.data.OpenPrices
import com.allthis.ios.data.PriceCompare
import com.allthis.ios.data.PriceOffer
import com.allthis.ios.data.PriceSearchLinks
import com.allthis.ios.data.PriceSource
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.addShopText
import kotlinx.coroutines.launch

/**
 * Compras › Comparar precios (17-dic). Código por cámara, foto o a mano; o nombre con elección del producto exacto. Los precios
 * son de Open Prices (registrados en tiendas, con fecha): se dicen históricos. Lo que no da la fuente no se inventa.
 */
@Composable
fun PriceCompareScreen(store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    // Los mensajes informativos («Leyendo…», «He leído…») no van en rojo: el rojo queda para los errores.
    var infoText by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<FoodSearch.Candidate>>(emptyList()) }
    var code by remember { mutableStateOf<Gtin.Code?>(null) }
    var name by remember { mutableStateOf("") }
    var variant by remember { mutableStateOf("") }
    var offers by remember { mutableStateOf<List<PriceOffer>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf("") }
    // Lo que se puede haber visto en la foto, para que la persona elija.
    var seen by remember { mutableStateOf<List<String>>(emptyList()) }
    // Sin lo de las secciones protegidas: ni los precios de los tickets (Finanzas) ni los deseos salen aquí si están cerrados.
    val stored by store.data.collectAsState()
    val unlocked by com.allthis.ios.data.NodeLock.unlocked.collectAsState()
    val visible = remember(stored, unlocked) { com.allthis.ios.data.NodeLock.mask(stored, com.allthis.ios.data.NodeLock.locked(stored, unlocked)) }

    fun lookup(c: Gtin.Code, knownName: String = "", knownQty: String = "") {
        code = c; candidates = emptyList(); seen = emptyList(); offers = null; expanded = false; message = null
        name = knownName; variant = knownQty
        if (Gtin.isStoreInternal(c)) message = "Este código es interno de una tienda (peso o precio variable): no sirve para comparar en otras."
        loading = true
        scope.launch {
            val r = OpenPrices.lookup(c)
            loading = false
            if (name.isBlank()) name = r.productName.orEmpty()
            if (variant.isBlank()) variant = r.quantity
            offers = r.offers
            if (r.error != null) message = r.error
        }
    }

    fun accept(text: String?, err: String?) {
        if (text == null) { message = err ?: return; return }
        when (val ch = Gtin.check(text)) {
            is Gtin.Check.Ok -> { input = ch.code.raw; lookup(ch.code) }
            is Gtin.Check.Bad -> { input = text; message = "Se leyó «$text», pero no es un código de producto: ${ch.reason}" }
        }
    }

    /** Foto de un producto: código de barras, texto de la etiqueta y tipo de producto, todo en el iPhone; la foto temporal se borra. */
    fun readLabel() {
        com.allthis.ios.data.Device.photoWithoutLocation { path, err ->
            if (path == null) { if (err != null) message = err; return@photoWithoutLocation }
            message = "Mirando la foto en el iPhone…"; infoText = message; seen = emptyList()
            com.allthis.ios.data.ProductVision.look(path) { look -> com.allthis.ios.data.Ocr.recognize(path, com.allthis.ios.data.Docs.ocrLanguages, {}) { text, _ ->
                runCatching { com.allthis.ios.data.Device.delete(path) }
                val g = com.allthis.ios.data.ProductGuess.from(look, text.orEmpty())
                when {
                    g.code != null -> { input = g.code.raw; lookup(g.code) }
                    g.names.isNotEmpty() -> { seen = g.names; input = g.names.first(); message = "Puede ser «${g.names.first()}». Corrígelo si hace falta y pulsa «Buscar»."; infoText = message }
                    else -> message = "No he reconocido el producto. Prueba con la etiqueta más cerca o escribe el nombre."
                }
            } }
        }
    }

    fun search() {
        val t = input.trim()
        val digits = t.filter { !it.isWhitespace() && it != '-' }
        if (digits.isNotEmpty() && digits.all { it.isDigit() }) {
            when (val ch = Gtin.check(t)) { is Gtin.Check.Ok -> lookup(ch.code); is Gtin.Check.Bad -> message = ch.reason }
            return
        }
        loading = true; code = null; seen = emptyList(); offers = null; message = null
        scope.launch {
            val (l, err) = FoodSearch.find(t)
            loading = false
            candidates = l
            message = err
        }
    }

    val comparison: Comparison? = remember(offers, code) { code?.let { c -> offers?.let { PriceCompare.compare(it, c, PriceSource.HISTORIC) } } }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Comparar precios", onBack, icon = AllThisIcons.Cart)
        LazyColumn(Modifier.testTag("comparar-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "entrada") {
                AllThisCard(Modifier.fillMaxWidth().testTag("comparar-entrada")) {
                    // Escanear ancho y Foto al lado; en pantallas estrechas o con letra grande, uno debajo del otro (rediseño, orden 6).
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val narrow = maxWidth < 300.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
                        if (narrow) androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Escanear código", { QrDevice.scan(::accept) }, Modifier.fillMaxWidth().testTag("comparar-escanear"), icon = AllThisIcons.Qr)
                            PrimaryButton("Foto", { QrDevice.fromPhoto(::accept) }, Modifier.fillMaxWidth().testTag("comparar-foto"), icon = AllThisIcons.Image)
                        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Escanear código", { QrDevice.scan(::accept) }, Modifier.weight(1.6f).testTag("comparar-escanear"), icon = AllThisIcons.Qr)
                            PrimaryButton("Foto", { QrDevice.fromPhoto(::accept) }, Modifier.weight(1f).testTag("comparar-foto"), icon = AllThisIcons.Image)
                        }
                    }
                    SubtleButton("Reconocer un producto en una foto", { readLabel() }, Modifier.testTag("comparar-etiqueta"), icon = AllThisIcons.Scan)
                    AllThisTextField(input, { input = it }, "Nombre o código de barras", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("comparar-texto"),
                        supporting = "El código de barras (8 a 14 cifras) se puede escribir a mano, sin cámara.")
                    PrimaryButton(if (loading) "Buscando…" else "Buscar", ::search, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("comparar-buscar"),
                        enabled = input.isNotBlank() && !loading, icon = AllThisIcons.Search)
                }
            }
            message?.let { m -> item(key = "mensaje") { Text(m, style = MaterialTheme.typography.bodyMedium, color = if (m == infoText) AllThisColors.InkSoft else AllThisColors.Danger, modifier = Modifier.testTag("comparar-mensaje")) } }
            if (seen.size > 1 && code == null) item(key = "visto") {
                Column {
                    Text("También puede ser:", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { seen.filter { it != input }.forEach { s -> SubtleButton(s, { input = s; search() }, Modifier.testTag("comparar-visto")) } }
                }
            }
            val watched = com.allthis.ios.data.PriceAlerts.watched(visible)
            if (code == null && candidates.isEmpty() && watched.isNotEmpty()) item(key = "alertas") { PriceAlertsCard(watched, store) }
            if (candidates.isNotEmpty()) {
                item(key = "elige") {
                    Text("¿Cuál es? Elige el producto exacto (marca y tamaño):", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink,
                        modifier = Modifier.semantics { heading() })
                }
                items(candidates, key = { "c" + it.code }) { c ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("comparar-candidato"), onClick = {
                        (Gtin.check(c.code) as? Gtin.Check.Ok)?.let { lookup(it.code, c.name, c.quantity) }
                    }) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                        Text(listOf(c.brand, c.quantity, c.code).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
            }
            code?.let { c ->
                item(key = "producto") {
                    AllThisCard(Modifier.fillMaxWidth().testTag("comparar-producto")) {
                        Text("${c.kind.label} ${c.raw}", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                        AllThisTextField(name, { name = it }, "Producto", Modifier.fillMaxWidth().testTag("comparar-nombre"))
                        AllThisTextField(variant, { variant = it }, "Variante o cantidad (p. ej. 1 l, pack de 6)", Modifier.fillMaxWidth().testTag("comparar-variante"),
                            supporting = "Solo se comparan precios de este mismo código: otro tamaño o pack tiene otro código.")
                    }
                }
                comparison?.let { cmp -> comparisonItems(this, cmp, expanded, { expanded = true }) }
                // Lo que pagaste tú, de tus tickets (nombres parecidos; solo en el iPhone).
                val mine = com.allthis.ios.data.MyReceiptPrices.find(visible.prices, name)
                if (mine.isNotEmpty()) item(key = "tus-tickets") {
                    AllThisCard(Modifier.fillMaxWidth().testTag("comparar-tickets")) {
                        Text("En tus tickets", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
                        Text("Nombres parecidos de tus compras: puede ser otro tamaño o marca.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        mine.forEach { m ->
                            Text(m.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = AllThisColors.Ink,
                                modifier = Modifier.padding(top = 6.dp))
                            m.quotes.take(3).forEach { q ->
                                Text("${q.store.ifBlank { "Tienda sin nombre" }} · ${Format.money(q.cents)}${if (q.byUnit) " por kg o l" else ""} · ${Format.date(q.date)}",
                                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("comparar-ticket-precio"))
                            }
                        }
                    }
                }
                item(key = "acciones") {
                    AllThisCard(Modifier.fillMaxWidth().testTag("comparar-acciones")) {
                        val title = name.ifBlank { "Producto ${c.raw}" }
                        val min = comparison?.summary?.min
                        AllThisTextField(target, { target = it }, "Precio objetivo (€, opcional)", Modifier.fillMaxWidth().testTag("comparar-objetivo"), number = true,
                            supporting = "AllThis no vigila precios por su cuenta: guárdalo en deseos y pulsa «Actualizar precios» en esta pantalla para ver si ha bajado.")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            SubtleButton("Guardar en deseos", {
                                val t = target.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
                                store.saveRec(Rec("", "wish", listOf(title, variant).filter { it.isNotBlank() }.joinToString(" · "), place = min?.store.orEmpty(),
                                    amountCents = min?.priceCents, target = t, note = "Código ${c.kind.label} ${c.raw}" + (min?.let { "\nPrecio de ${it.date} en Open Prices" } ?: "")))
                                message = null
                                go(Screen.Records("shopping.prices"))
                            }, Modifier.testTag("comparar-guardar"), icon = AllThisIcons.Star)
                            SubtleButton("A la lista", { store.addShopText(title, "", null); message = null }, Modifier.testTag("comparar-a-lista"), icon = AllThisIcons.Cart)
                            if (comparison?.summary != null) SubtleButton("Compartir", { BackupFiles.shareText(PriceCompare.shareText(title, c, comparison)) },
                                Modifier.testTag("comparar-compartir"), icon = AllThisIcons.Share)
                        }
                    }
                }
                item(key = "enlaces") {
                    Text("Buscar en tiendas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
                    Text("Abren la búsqueda de este código en su web. No son precios comprobados ni enlaces de afiliado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Row(Modifier.testTag("comparar-enlaces"), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PriceSearchLinks.forCode(c).take(2).forEach { l -> SubtleButton(l.store, { Links.open(l.url) }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PriceSearchLinks.forCode(c).drop(2).forEach { l -> SubtleButton(l.store, { Links.open(l.url) }) }
                    }
                }
            }
            item(key = "fuente") {
                Text(OpenPrices.ATTRIBUTION + ". Nombres de producto de Open Food Facts (ODbL). Sin ofertas de tiendas en línea: no hay una fuente abierta y gratuita en España.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("comparar-fuente"))
            }
        }
    }
}

private val Good = Color(0xFF1B7F3B)
private val Bad = Color(0xFFB3261E)
private val Info = Color(0xFF1F5FAF)

private fun comparisonItems(scope: androidx.compose.foundation.lazy.LazyListScope, cmp: Comparison, expanded: Boolean, onMore: () -> Unit) = with(scope) {
    val s = cmp.summary
    if (s != null) item(key = "resumen") {
        AllThisCard(Modifier.fillMaxWidth().testTag("comparar-resumen")) {
            Text("Precios registrados en tiendas", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink,
                modifier = Modifier.semantics { heading() })
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Figure("Mínimo", Format.money(s.minCents), s.min.store, Good, Modifier.weight(1f).testTag("comparar-minimo"))
                Figure("Media", Format.money(s.meanCents), "${s.count} precio${if (s.count == 1) "" else "s"}", Info, Modifier.weight(1f).testTag("comparar-media"))
                Figure("Máximo", Format.money(s.maxCents), s.max.store, Bad, Modifier.weight(1f).testTag("comparar-maximo"))
            }
            if (s.diffCents > 0) Text("Diferencia: ${Format.money(s.diffCents)} entre la tienda más barata y la más cara.", style = MaterialTheme.typography.bodyMedium,
                color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("comparar-diferencia"))
            Text("Son precios que alguien apuntó en una tienda con su fecha (histórico), no ofertas actuales.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
    items(cmp.visible(expanded), key = { "o" + listOf(it.store, it.place, it.date, it.url, it.priceCents, it.shippingCents).joinToString("|") }) { o -> OfferRow(o, s) }
    if (cmp.hasMore && !expanded) item(key = "mas") { SubtleButton("Ver más (${cmp.offers.size - Comparison.VISIBLE})", onMore, Modifier.testTag("comparar-ver-mas")) }
    cmp.note?.let { n -> item(key = "nota") { Text(n, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("comparar-nota")) } }
    if (cmp.excluded.isNotEmpty()) item(key = "apartados") {
        Text("${cmp.excluded.size} precio${if (cmp.excluded.size == 1) "" else "s"} apartado${if (cmp.excluded.size == 1) "" else "s"} por no ser comparables: " +
            cmp.excluded.map { it.second }.distinct().joinToString("; ") + ".", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("comparar-apartados"))
    }
}

@Composable
private fun Figure(label: String, value: String, sub: String, color: Color, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = color)
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 2)
    }
}

@Composable
private fun OfferRow(o: PriceOffer, s: com.allthis.ios.data.PriceSummary?) {
    // Etiqueta con texto (no solo color): verde el más barato, rojo el más caro, azul el resto.
    val (tag, color) = when {
        s != null && o == s.min -> "Más barato" to Good
        s != null && o == s.max && s.count > 1 -> "Más caro" to Bad
        else -> o.priceSource.label to Info
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("comparar-oferta")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(o.store, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                Text(listOf(o.place, o.date.takeIf { it.isNotBlank() }?.let { Format.date(it) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(o.priceCents?.let { Format.money(it) } ?: "Precio no disponible", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                Text(tag, style = MaterialTheme.typography.labelMedium, color = color)
            }
        }
        o.unitPriceText()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        Text(when {
            o.priceSource == PriceSource.HISTORIC -> "Precio en tienda física (sin envío)."
            o.shippingCents == null -> "Envío no indicado por la tienda."
            o.shippingCents == 0L -> "Envío gratis · total ${Format.money(o.priceCents ?: 0)}"
            else -> "Envío ${Format.money(o.shippingCents)} · total ${Format.money((o.priceCents ?: 0) + o.shippingCents)}"
        } + when (o.inStock) { true -> " Disponible."; false -> " Sin existencias."; null -> "" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (o.url.isNotBlank()) SubtleButton("Ver precio", { Links.open(o.url) }, Modifier.testTag("comparar-ver-oferta"))
    }
}
