package com.allthis.ios.data

import kotlinx.serialization.Serializable

/**
 * Comparador inteligente (Compras, 17-dic): código de barras → producto → precios de fuentes autorizadas. Aquí solo la lógica
 * sin red: validar el código, decidir qué ofertas se pueden comparar y resumirlas. Nunca se inventa un precio: lo que no llega
 * de una fuente se queda sin precio («Precio no disponible»).
 */
object Gtin {
    enum class Kind(val label: String) { EAN8("EAN-8"), UPCE("UPC-E"), UPCA("UPC-A"), EAN13("EAN-13"), GTIN14("GTIN-14") }

    /** Código válido: [gtin13] es la forma para buscar (13 cifras; el EAN-8 se queda en 8) y [kind] lo que se leyó. */
    data class Code(val raw: String, val canonical: String, val kind: Kind)

    sealed interface Check {
        data class Ok(val code: Code) : Check
        data class Bad(val reason: String) : Check
    }

    /** Dígito de control GS1 (módulo 10, pesos 3 y 1 desde la derecha) de las cifras sin el último. */
    fun checkDigit(body: String): Int {
        var sum = 0
        body.reversed().forEachIndexed { i, c -> sum += (c - '0') * if (i % 2 == 0) 3 else 1 }
        return (10 - sum % 10) % 10
    }

    /**
     * Acepta lo que da el lector o lo que se escribe a mano (con espacios o guiones). Conserva los ceros de la izquierda: un UPC-A
     * de 12 cifras es el mismo producto que su EAN-13 con un 0 delante, y un GTIN-14 que empieza por 0 es ese EAN-13.
     */
    fun check(input: String): Check {
        val digits = input.filter { !it.isWhitespace() && it != '-' }
        if (digits.isEmpty()) return Check.Bad("Escribe o escanea un código de barras.")
        if (!digits.all { it in '0'..'9' }) return Check.Bad("Un código de barras solo lleva números.")
        val kind = when (digits.length) { 8 -> Kind.EAN8; 12 -> Kind.UPCA; 13 -> Kind.EAN13; 14 -> Kind.GTIN14; else -> null }
            ?: return Check.Bad("Debe tener 8, 12, 13 o 14 cifras (tiene ${digits.length}).")
        if (checkDigit(digits.dropLast(1)) != digits.last() - '0') {
            // 8 cifras que no son un EAN-8 pueden ser un UPC-E (el lector del iPhone los da así): se amplía a UPC-A.
            upcEToUpcA(digits)?.let { a -> if (checkDigit(a.dropLast(1)) == a.last() - '0') return Check.Ok(Code(digits, "0$a", Kind.UPCE)) }
            return Check.Bad("El último número (de control) no cuadra: revisa el código.")
        }
        val canonical = when (kind) {
            Kind.EAN8, Kind.EAN13 -> digits
            Kind.UPCA -> "0$digits"
            Kind.UPCE -> "0" + (upcEToUpcA(digits) ?: digits)
            Kind.GTIN14 -> if (digits.startsWith("0")) digits.drop(1) else digits
        }
        return Check.Ok(Code(digits, canonical, kind))
    }

    /** UPC-E (8 cifras, sistema 0 o 1) a UPC-A de 12 cifras, según la regla GS1 del sexto dígito; null si no es un UPC-E. */
    fun upcEToUpcA(e: String): String? {
        if (e.length != 8 || !e.all { it in '0'..'9' } || e[0] !in "01") return null
        val d = e.substring(1, 7)
        val body = when (d[5]) {
            '0', '1', '2' -> d.substring(0, 2) + d[5] + "0000" + d.substring(2, 5)
            '3' -> d.substring(0, 3) + "00000" + d.substring(3, 5)
            '4' -> d.substring(0, 4) + "00000" + d[4]
            else -> d.substring(0, 5) + "0000" + d[5]
        }
        return e[0] + body + e[7]
    }

    /** Códigos internos de tienda (prefijos 20-29) o de cupones: no identifican un producto en otras tiendas. */
    fun isStoreInternal(code: Code): Boolean = code.canonical.length == 13 && code.canonical.take(2).toInt() in 20..29
}

/** De dónde sale un dato. Se enseñan por separado y nunca se mezclan en el mismo resumen sin decirlo. */
enum class PriceSource(val label: String) {
    /** Precio que alguien registró en una tienda física con fecha (Open Prices): histórico, no una oferta actual. */
    HISTORIC("Precio registrado (histórico)"),
    /** Oferta en venta ahora mismo en una tienda en línea con acceso autorizado. */
    CURRENT("Oferta actual"),
}

enum class Condition(val label: String) { NEW("Nuevo"), USED("Usado"), REFURBISHED("Reacondicionado"), UNKNOWN("Estado sin indicar") }

@Serializable
data class PriceOffer(
    val source: String,
    val store: String,
    /** Céntimos; null = la fuente no da precio. */
    val priceCents: Long?,
    /** Moneda que dice la fuente; vacía si no la dice (entonces no se compara: no se supone el euro). */
    val currency: String = "",
    /** El código del producto que dice la fuente (para no mezclar variantes ni packs). */
    val gtin: String,
    val productName: String = "",
    val condition: String = Condition.NEW.name,
    /** Envío en céntimos; null = la fuente no lo dice (se enseña aparte, no se suma como 0). */
    val shippingCents: Long? = null,
    /** true/false si la fuente lo dice; null si no se sabe. */
    val inStock: Boolean? = null,
    /** Fecha del precio (AAAA-MM-DD). */
    val date: String = "",
    val place: String = "",
    val url: String = "",
    /** Cantidad del envase en su unidad base (g, ml o unidades) para el precio por kilo, litro o unidad; null si no se sabe. */
    val quantity: Double? = null,
    val quantityUnit: String = "",
) {
    val priceSource get() = PriceSource.entries.firstOrNull { it.name == source } ?: PriceSource.HISTORIC
    val cond get() = Condition.entries.firstOrNull { it.name == condition } ?: Condition.UNKNOWN

    /**
     * Lo que cuesta de verdad: en tienda física, el precio; en línea, precio más envío. null si en línea no se sabe el envío
     * (no se cuenta como 0).
     */
    fun totalCents(): Long? {
        val p = priceCents ?: return null
        return if (priceSource == PriceSource.HISTORIC) p else shippingCents?.let { p + it }
    }

    /** Precio por kilo, litro o unidad («2,35 €/kg»), solo si se sabe la cantidad. */
    fun unitPriceText(): String? {
        val p = priceCents ?: return null
        val q = quantity?.takeIf { it > 0 } ?: return null
        val (per, unit) = when (quantityUnit) { "g" -> q / 1000 to "kg"; "ml" -> q / 1000 to "l"; "u" -> q to "unidad"; else -> return null }
        return Format.money((p / per).toLong()) + "/" + unit
    }
}

/** Resumen de las ofertas comparables: tienda del mínimo y del máximo, media y diferencia. */
data class PriceSummary(
    val count: Int,
    val min: PriceOffer,
    val max: PriceOffer,
    /** Totales (con envío si es en línea). */
    val minCents: Long,
    val maxCents: Long,
    /** Media redondeada al céntimo. */
    val meanCents: Long,
    val diffCents: Long,
)

data class Comparison(
    /** Comparables, de la más barata a la más cara. */
    val offers: List<PriceOffer>,
    /** Las que no se pueden comparar con estas (otro código, otro estado, otra moneda, sin precio). */
    val excluded: List<Pair<PriceOffer, String>>,
    val summary: PriceSummary?,
) {
    /** Ofertas en línea sin envío conocido: se enseñan aparte, fuera del mínimo, la media y el máximo. */
    val shippingUnknown: List<PriceOffer> get() = excluded.filter { it.second == SHIPPING_UNKNOWN }.map { it.first }

    fun visible(expanded: Boolean): List<PriceOffer> = if (expanded) offers else offers.take(VISIBLE)
    val hasMore get() = offers.size > VISIBLE

    /** Mensaje cuando hay pocas: lo pide Bruno («No hay más ofertas…», «No hemos encontrado…»). */
    val note: String? get() = when (offers.size) {
        0 -> "No hemos encontrado ofertas para este producto. Prueba con otro código o con el nombre."
        in 1 until VISIBLE -> "No hay más ofertas disponibles para este producto."
        else -> null
    }

    companion object {
        const val VISIBLE = 4
        const val SHIPPING_UNKNOWN = "Envío desconocido: se enseña aparte"
    }
}

object PriceCompare {
    /**
     * Solo se comparan precios del mismo código, en euros, con precio, del mismo origen (histórico con histórico, actuales con
     * actuales) y del mismo estado (nuevo con nuevo). Lo demás se aparta diciendo por qué. Sin envío conocido, el precio es el del
     * producto y así se dice (no se suma un envío inventado).
     */
    fun compare(all: List<PriceOffer>, code: Gtin.Code, source: PriceSource, condition: Condition = Condition.NEW): Comparison {
        val ok = ArrayList<PriceOffer>()
        val out = ArrayList<Pair<PriceOffer, String>>()
        val wanted = setOf(code.canonical, code.raw).map { it.trimStart('0') }.toSet()
        // Primero se filtra y después se quitan repetidos: un repetido no debe esconder a una oferta válida.
        all.forEach { o ->
            val why = when {
                o.priceSource != source -> "Otro tipo de dato (${o.priceSource.label})"
                o.gtin.isBlank() -> "La fuente no dice el código del producto"
                o.gtin.trimStart('0') !in wanted -> "Otro código: puede ser otra variante o un pack"
                o.priceCents == null || o.priceCents <= 0 -> "Precio no disponible"
                o.currency.isBlank() -> "La fuente no dice la moneda"
                o.currency != "EUR" -> "En otra moneda (${o.currency})"
                o.cond != condition -> "Estado distinto (${o.cond.label})"
                o.inStock == false -> "Agotado"
                o.totalCents() == null -> Comparison.SHIPPING_UNKNOWN
                else -> null
            }
            if (why == null) ok += o else out += o to why
        }
        val unique = ok.distinctBy { listOf(it.source, it.store, it.place, it.priceCents, it.shippingCents, it.date, it.url) }.sortedBy { it.totalCents() }
        val summary = if (unique.isEmpty()) null else {
            val totals = unique.map { it.totalCents()!! }
            val n = totals.size
            PriceSummary(n, unique.first(), unique.last(), totals.first(), totals.last(), (totals.sum() + n / 2) / n, totals.last() - totals.first())
        }
        return Comparison(unique, out, summary)
    }

    /** Lo más barato y lo más caro con su tienda, la media y la diferencia, en una frase para compartir. */
    fun shareText(productName: String, code: Gtin.Code, c: Comparison): String {
        val s = c.summary ?: return "$productName (${code.raw}): sin precios comparables."
        return buildString {
            append("$productName (${code.raw})\n")
            append("Mínimo: ${Format.money(s.minCents)} en ${s.min.store}\n")
            append("Media: ${Format.money(s.meanCents)} · Máximo: ${Format.money(s.maxCents)} en ${s.max.store}\n")
            append("Diferencia: ${Format.money(s.diffCents)} (${s.count} precio${if (s.count == 1) "" else "s"}, ${s.min.priceSource.label.lowercase()})")
        }
    }
}

/**
 * Enlaces de búsqueda: abren la búsqueda del código en la web de la tienda. No son precios ni ofertas comprobadas y se enseñan
 * aparte. Sin parámetros de afiliado ni seguimiento.
 */
object PriceSearchLinks {
    data class Link(val store: String, val url: String)

    fun forCode(code: Gtin.Code): List<Link> {
        val q = code.canonical
        return listOf(
            Link("Google Shopping", "https://www.google.com/search?tbm=shop&q=$q"),
            Link("Amazon.es", "https://www.amazon.es/s?k=$q"),
            Link("eBay.es", "https://www.ebay.es/sch/i.html?_nkw=$q"),
            Link("Open Food Facts", "https://es.openfoodfacts.org/producto/$q"),
        )
    }
}

/**
 * Open Prices (Open Food Facts): precios que la gente registra en tiendas, con fecha y lugar. Gratis y sin clave; datos ODbL.
 * Son históricos (no ofertas actuales) y en España hay pocos: si no hay, se dice.
 */
object OpenPrices {
    const val ATTRIBUTION = "Precios de Open Prices (Open Food Facts), licencia ODbL"
    private const val BASE = "https://prices.openfoodfacts.org/api/v1"

    /** Se puede cambiar en las pruebas (sin red). */
    var fetch: suspend (String) -> String? = { url -> kotlinx.coroutines.suspendCancellableCoroutine { c -> Net.get(url) { if (c.isActive) c.resumeWith(Result.success(it)) } } }

    fun pricesUrl(code: Gtin.Code, countryEs: Boolean = true) =
        "$BASE/prices?product_code=${code.canonical}&order_by=-date&size=50" + if (countryEs) "&location__osm_address_country_code=ES" else ""

    fun productUrl(code: Gtin.Code) = "$BASE/products/code/${code.canonical}"

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    private fun kotlinx.serialization.json.JsonObject.str(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString || it.toString() != "null" }?.content?.takeIf { it != "null" }
    private fun kotlinx.serialization.json.JsonObject.obj(k: String) = this[k] as? kotlinx.serialization.json.JsonObject

    /** null si la respuesta no se entiende; lista vacía si no hay precios. */
    fun parsePrices(text: String, code: Gtin.Code): List<PriceOffer>? = runCatching {
        val root = json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject ?: return null
        val items = root["items"] as? kotlinx.serialization.json.JsonArray ?: return null
        items.mapNotNull { e ->
            val o = e as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val price = o.str("price")?.toDoubleOrNull() ?: return@mapNotNull null
            val loc = o.obj("location")
            val product = o.obj("product")
            val store = loc?.str("osm_name") ?: loc?.str("osm_display_name")?.substringBefore(',') ?: "Tienda sin nombre"
            val city = loc?.str("osm_address_city").orEmpty()
            val qty = product?.str("product_quantity")?.toDoubleOrNull()
            val unit = when (product?.str("product_quantity_unit")) { "g" -> "g"; "ml" -> "ml"; else -> "" }
            PriceOffer(
                source = PriceSource.HISTORIC.name, store = store, priceCents = kotlin.math.round(price * 100).toLong(),
                currency = o.str("currency").orEmpty(), gtin = o.str("product_code").orEmpty(),
                productName = product?.str("product_name").orEmpty(), condition = Condition.NEW.name,
                date = o.str("date").orEmpty().take(10), place = city,
                url = o.str("id")?.let { "https://prices.openfoodfacts.org/prices/$it" }.orEmpty(),
                quantity = qty?.takeIf { unit.isNotEmpty() }, quantityUnit = unit,
            )
        }
    }.getOrNull()

    /** Nombre y cantidad del producto, si Open Prices lo conoce. */
    fun parseProduct(text: String): Pair<String, String>? = runCatching {
        val o = json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject ?: return null
        val name = o.str("product_name") ?: return null
        name to listOfNotNull(o.str("product_quantity"), o.str("product_quantity_unit")).joinToString(" ")
    }.getOrNull()

    data class Lookup(val productName: String?, val quantity: String, val offers: List<PriceOffer>, val error: String?)

    /** [wanted]: si ya no hace falta (se buscó otra cosa o se salió), no se piden los precios. */
    suspend fun lookup(code: Gtin.Code, wanted: () -> Boolean = { true }): Lookup {
        val product = runCatching { fetch(productUrl(code)) }.getOrNull()?.let(::parseProduct)
        if (!wanted()) return Lookup(product?.first, product?.second.orEmpty(), emptyList(), null)
        val text = runCatching { fetch(pricesUrl(code)) }.getOrNull()
            ?: return Lookup(product?.first, product?.second.orEmpty(), emptyList(), "Necesitas conexión a internet para comparar precios.")
        val offers = parsePrices(text, code)
            ?: return Lookup(product?.first, product?.second.orEmpty(), emptyList(), "Open Prices no está disponible ahora. Prueba más tarde.")
        return Lookup(product?.first ?: offers.firstOrNull { it.productName.isNotBlank() }?.productName, product?.second.orEmpty(), offers, null)
    }
}

/**
 * Búsqueda por nombre en Open Food Facts (alimentación, sin clave, límite de 10 búsquedas por minuto): da candidatos con su
 * código para que la persona elija el producto exacto antes de comparar. Nunca se elige uno solo si hay varios.
 */
object FoodSearch {
    data class Candidate(val code: String, val name: String, val brand: String, val quantity: String)

    var fetch: suspend (String) -> String? = { url -> OpenPrices.fetch(url) }

    fun url(text: String): String {
        val q = text.trim().encodeURLComponent()
        return "https://world.openfoodfacts.org/cgi/search.pl?search_terms=$q&search_simple=1&json=1&page_size=12&fields=code,product_name,brands,quantity&tagtype_0=countries&tag_contains_0=contains&tag_0=spain"
    }

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    /** null si la respuesta no se entiende. Solo candidatos con código válido y nombre; sin repetir código. */
    fun parse(text: String): List<Candidate>? = runCatching {
        val root = json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject ?: return null
        val items = root["products"] as? kotlinx.serialization.json.JsonArray ?: return null
        items.mapNotNull { e ->
            val o = e as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            fun s(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it != "null" }.orEmpty().trim()
            val code = s("code")
            val name = s("product_name")
            if (name.isBlank() || Gtin.check(code) !is Gtin.Check.Ok) null else Candidate(code, name, s("brands").substringBefore(','), s("quantity"))
        }.distinctBy { it.code }
    }.getOrNull()

    suspend fun find(text: String): Pair<List<Candidate>, String?> {
        if (text.trim().length < 3) return emptyList<Candidate>() to "Escribe al menos 3 letras."
        val body = runCatching { fetch(url(text)) }.getOrNull() ?: return emptyList<Candidate>() to "Necesitas conexión a internet para buscar por nombre."
        val l = parse(body) ?: return emptyList<Candidate>() to "Open Food Facts no está disponible ahora. Prueba más tarde."
        return l to if (l.isEmpty()) "No hemos encontrado «${text.trim()}». Prueba con la marca o escanea el código." else null
    }
}

private fun String.encodeURLComponent(): String = buildString {
    this@encodeURLComponent.encodeToByteArray().forEach { b ->
        val c = b.toInt().toChar()
        if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.~") append(c) else append('%' + (b.toInt() and 0xff).toString(16).uppercase().padStart(2, '0'))
    }
}

/**
 * Etiqueta leída con OCR (en el iPhone) cuando la foto no trae código de barras: si en el texto hay un código válido se usa;
 * si no, se propone el nombre más probable para que la persona lo revise antes de buscar. Nunca se busca solo.
 */
/**
 * Lo que pagaste tú (orden 4, tickets): busca en el historial de precios de tus tickets nombres parecidos al producto. Los tickets
 * abrevian («LECHE ENT PASCUAL»), así que se compara por comienzo de palabra (3 letras o más) y se pide que casen al menos dos
 * palabras del ticket (o la única que tenga). Se presenta como «parecido»: puede ser otro tamaño o marca, nunca el mismo código.
 */
object MyReceiptPrices {
    data class Match(val name: String, val quotes: List<StoreQuote>)

    fun find(points: List<PricePoint>, product: String, max: Int = 3): List<Match> {
        val want = TextNorm.words(product).filter { it.length >= 3 && !it.all(Char::isDigit) }
        if (want.isEmpty()) return emptyList()
        fun hit(w: String) = want.any { it.startsWith(w) || w.startsWith(it) }
        return points.groupBy { it.key }.mapNotNull { (k, l) ->
            val kw = k.split(' ').filter { it.length >= 3 }
            if (kw.isEmpty()) return@mapNotNull null
            val n = kw.count(::hit)
            if (n < minOf(2, kw.size)) null else Triple(k, l.maxBy { it.date }.name, n.toDouble() / kw.size)
        }.sortedByDescending { it.third }.take(max).map { (k, name, _) -> Match(name, PriceHistory.latestByStore(points, k)) }
    }
}

object LabelText {
    data class Guess(val code: Gtin.Code?, val name: String?)

    private val noise = listOf("€", "kcal", "kj", "ingredientes", "ingredients", "lote", "consumir", "caducidad", "peso neto", "www.", "http", "@")

    fun guess(ocr: String): Guess {
        val lines = ocr.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val code = Regex("\\d[\\d -]{6,18}\\d").findAll(ocr).map { it.value.filter(Char::isDigit) }
            .filter { it.length in 8..14 }
            .mapNotNull { (Gtin.check(it) as? Gtin.Check.Ok)?.code }.firstOrNull()
        val name = lines.filter { l ->
            val letters = l.count { it.isLetter() }
            letters >= 3 && letters * 2 >= l.length && noise.none { l.lowercase().contains(it) }
        }.maxByOrNull { l -> l.count { it.isLetter() }.coerceAtMost(40) }?.take(60)
        return Guess(code, name)
    }
}
