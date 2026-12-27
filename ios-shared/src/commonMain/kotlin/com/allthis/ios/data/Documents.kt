package com.allthis.ios.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Documento guardado en AllThis (equivale al `Document` de Android): una copia del archivo en la carpeta de la app
 * (`Documentos/…`), con su huella SHA-256 para no guardarlo dos veces. El archivo original (en Archivos, Fotos…) nunca se toca.
 *
 * Las fichas antiguas sin archivo (registros `Rec` de tipo «document», también las traídas de Android) se siguen viendo en la
 * misma pantalla; si se les adjunta un archivo, el documento nuevo apunta a la ficha con [recId] y la ficha se queda como estaba.
 */
@Serializable
data class DocItem(
    val id: String,
    val title: String,
    /** Nombre del archivo ya saneado («Contrato luz.pdf»). */
    val fileName: String,
    /** Ruta relativa a la carpeta de la app. */
    val path: String,
    val mime: String = "",
    val size: Long = 0,
    /** SHA-256 en hexadecimal del archivo guardado. */
    val sha256: String = "",
    /** De dónde vino: «archivo», «foto», «escaneo» o «allthis». */
    val source: String = DocSource.FILE,
    val category: String = "Otros",
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    /** Caducidad AAAA-MM-DD (DNI, carné, seguro…). */
    val expires: String? = null,
    /** Días antes de la caducidad en que avisa para renovarlo. */
    val remindDays: Int = 30,
    /** Número o referencia. */
    val reference: String = "",
    val note: String = "",
    /** Texto leído con OCR (o el texto del PDF), solo para buscar. */
    val ocr: String = "",
    val ocrState: String = OcrState.PENDING,
    /** Qué páginas faltan en [ocr], dicho para la persona ([OcrGap]); vacío si están todas o si se leyó antes de anotarlo. */
    val ocrGap: String = "",
    /** Ficha antigua («document») a la que se le adjuntó este archivo. */
    val recId: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    // ── Revisión de Documentos (8-dic), como el `Document` de Android ──
    /** Enlace guardado (documento sin archivo, el `DocumentKind.LINK` de Android): entonces [path] va vacío. */
    val url: String = "",
    /** «Sin aviso» de Android: tiene caducidad, pero no avisa para renovarlo. */
    val noReminder: Boolean = false,
    /** Llegó a la bandeja (en Android, archivos compartidos desde otras apps) y aún no se ha organizado. */
    val inInbox: Boolean = false,
)

object DocSource { const val FILE = "archivo"; const val PHOTO = "foto"; const val SCAN = "escaneo"; const val APP = "allthis"; const val LINK = "enlace" }
object OcrState { const val PENDING = ""; const val RUNNING = "leyendo"; const val DONE = "hecho"; const val EMPTY = "sin texto"; const val FAILED = "error" }
/**
 * Lo que falta por leer en un documento. Leer solo una parte sin decirlo hace creer que algo no está en él. [total]: las páginas que tiene.
 * [failed]: las que no se han podido leer. [partly]: las que llevan una imagen o un dibujo grande cuyo texto no se ha leído. [unlooked]: las
 * que no se ha podido mirar si lo llevan. [slipped]: de una imagen de [partly] se ha intentado leer el texto y ha fallado.
 */
class OcrGap(val total: Int, val failed: List<Int> = emptyList(), val partly: List<Int> = emptyList(), val unlooked: List<Int> = emptyList(), val slipped: Boolean = false) {
    /** Ha fallado algo que otra vez pudo salir bien. */
    val lost: Boolean get() = failed.isNotEmpty() || slipped
    val over: String get() = if (total > MAX) "Solo se leen las primeras $MAX páginas y tiene $total: lo que hay después no sale en el texto ni en el buscador." else ""
    /** Dicho para la persona; vacío si no falta nada. */
    val text: String get() = say(over, if (failed.isEmpty()) "" else "No se ha podido leer ${pages(failed)}.", if (partly.isEmpty()) "" else "En ${pages(partly)} hay una imagen o un dibujo que no se ha leído.",
        if (unlooked.isEmpty()) "" else "No se ha podido comprobar si en ${pages(unlooked)} hay alguna imagen con texto.")
    private fun pages(l: List<Int>) = (if (l.distinct().size == 1) "la página " else "las páginas ") + DocPages.ranges(l.distinct())

    /** Lo que se dice al quedarse con el texto de antes, del que se sabía [old]. */
    fun kept(old: String): String = say(old.substringBefore(AGAIN).trim().let { if (it == ANDROID && total <= ANDROID_MAX) "" else it }.ifEmpty { over }, AGAIN + (if (failed.isEmpty()) "todo" else pages(failed)) + ": se conserva el texto de antes.")

    companion object {
        /** Más páginas no se leen: su texto se guarda con los demás datos. */
        const val MAX = 60
        /** Con menos texto propio, una página es una imagen. */
        const val BARE = 20
        /** Con menos, y algo grande dibujado, puede ser un escaneo con un sello o una firma de texto encima. */
        const val LITTLE = 300
        private const val ANDROID_MAX = 15
        /** AllThis de Android lee como mucho 15 páginas y no apunta cuántas tiene el PDF. */
        const val ANDROID = "Este texto se leyó en Android, que solo lee las $ANDROID_MAX primeras páginas. Si tiene más, vuelve a leerlo desde Documentos."
        private const val AGAIN = "Al volver a leerlo no se ha podido leer "
        private fun say(vararg s: String) = s.filter { it.isNotEmpty() }.joinToString(" ")

        private fun words(s: String) = s.split(Regex("\\s+")).map { w -> w.trim { !it.isLetterOrDigit() }.lowercase() }.filter { it.isNotEmpty() }
        /**
         * Los renglones de [a] que no están en [b], aunque vengan en otro orden. Si [exact], basta con que falte una palabra. Si viene de una imagen,
         * una palabra suelta puede ser la misma mal leída: hace falta media línea, una cifra, una palabra que cambie el sentido, como «no», o una larga que no se parezca a ninguna.
         */
        private fun missing(a: String, b: String, exact: Boolean): List<String> { val have = words(b).toSet(); return a.lines().filter { l -> val w = words(l); val gone = w.filter { it !in have }
            if (exact) gone.isNotEmpty() else gone.size * 2 > w.size || gone.any { x -> x.any { it.isDigit() } || DocValues.matters(x) || x.length > 3 && have.none { FinderQuery.distance(x, it, x.length / 4) <= x.length / 4 } } } }
        /** Todo lo de [old] está en [new], palabra por palabra. */
        fun covers(new: String, old: String): Boolean { val have = words(new).groupingBy { it }.eachCount(); return words(old).groupingBy { it }.eachCount().all { (w, n) -> (have[w] ?: 0) >= n } }

        /**
         * El texto propio del PDF y lo leído de su imagen, sin repetir y sin perder ninguno. En una página digital con un logotipo manda el propio,
         * que es exacto; en un escaneo con un sello encima, lo leído, y el sello va detrás.
         */
        fun join(own: String, read: String?): String {
            val r = read?.trim().orEmpty(); if (r.isEmpty() || own.isBlank()) return own.ifBlank { r }
            val digital = words(r).size < words(own).size * 2; val (first, then) = if (digital) own to r else r to own
            return (listOf(first) + missing(then, first, exact = !digital)).joinToString("\n")
        }
    }
}

/** Leer y elegir archivos de cualquier tipo, y verlos con la vista previa de iOS. */
expect object FileIo {
    /** Elegir uno o varios archivos de cualquier tipo en Archivos. iOS entrega copias temporales: el original no se toca. */
    fun pickAny(onPicked: (List<String>) -> Unit)
    /** Bytes de un archivo (ruta relativa a la carpeta de la app o absoluta), o null si no se puede leer. */
    fun readBytes(path: String): ByteArray?
    /** Solo archivos: una carpeta no cuenta. Si contara, un documento de una copia preparada podría señalar una y al borrarlo se iría entera. */
    fun exists(path: String): Boolean
    /** Vista previa de iOS (QuickLook) de un archivo guardado. */
    fun preview(path: String)
    /** Vista previa de unos bytes (archivo de la bóveda ya descifrado): se escriben en la carpeta temporal y se borran al cerrar. */
    fun previewBytes(bytes: ByteArray, fileName: String)
    /** Compartir unos bytes como archivo (copia de la bóveda): temporal que se borra al cerrar la hoja. */
    fun shareBytes(bytes: ByteArray, fileName: String)
    /**
     * Como [shareBytes], pero dice cómo acabó: [onDone] recibe true si la persona eligió dónde guardarlo o enviarlo y iOS dice que
     * terminó, y false si cerró la hoja sin hacer nada (o no se pudo abrir). En el hilo principal.
     */
    fun shareBytesThen(bytes: ByteArray, fileName: String, onDone: (Boolean) -> Unit)
}

/** Reconocimiento de texto (iPhone: Vision, en el propio teléfono). */
expect object Ocr {
    /**
     * Texto de una imagen o de las páginas de un PDF ([path] relativo a la carpeta de la app o absoluto). En los PDF con texto se
     * usa ese texto; en los escaneados, cada página se pasa por OCR. [onResult] recibe (texto, null) o (null, motivo) en el hilo principal.
     * [onGap] recibe antes, solo si falta algo por leer, qué falta: quien llama lo dice o lo guarda. En una foto suelta no falta nada.
     */
    fun recognize(path: String, languages: List<String>, onGap: (OcrGap) -> Unit, onResult: (String?, String?) -> Unit)

    /**
     * Segunda lectura para la zona MRZ del pasaporte o del reverso del DNI (9-dic): precisa y **sin corrección de idioma**, para
     * que Vision no «arregle» los `<<<` ni los números como si fueran palabras. Mismo formato de respuesta que [recognize].
     */
    fun recognizeExact(path: String, onResult: (String?, String?) -> Unit)
}

object Docs {
    /** Las del iPhone y, detrás, las de Android que faltaban (Contratos, Nóminas, Tickets, Garantías, Fotos y Enlaces). «Otros», al final. */
    val categories = listOf("Identidad", "Coche", "Casa", "Salud", "Trabajo", "Banco", "Seguros", "Estudios", "Facturas",
        "Contratos", "Nóminas", "Tickets", "Garantías", "Fotos", "Enlaces", "Otros")

    /** Categoría de Android (`DocumentCategory`) → la del iPhone. Las que no se conocen, «Otros» (como `DocumentCategory.of`). */
    fun fromAndroid(key: String?): String = mapOf(
        "IDENTITY" to "Identidad", "ID" to "Identidad", "VEHICLE" to "Coche", "CAR" to "Coche", "HOME" to "Casa", "HEALTH" to "Salud",
        "WORK" to "Trabajo", "BANK" to "Banco", "FINANCE" to "Banco", "INSURANCE" to "Seguros", "CONTRACTS" to "Contratos",
        "PAYROLL" to "Nóminas", "INVOICES" to "Facturas", "TICKETS" to "Tickets", "WARRANTIES" to "Garantías", "PHOTOS" to "Fotos",
        "LINKS" to "Enlaces",
    )[key?.trim()?.uppercase()] ?: "Otros"

    /** Días de aviso que ofrece Android («Sin aviso» aparte, con [DocItem.noReminder]). */
    val remindChoices = listOf(7, 15, 30, 60, 90)

    /** Dirección normalizada como `DocumentsViewModel.saveLink` de Android: sin esquema se le pone https://. null si no parece una dirección. */
    fun normalizeUrl(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty() || !t.contains('.') || t.any { it.isWhitespace() }) return null
        val u = if (!t.contains("://")) "https://$t" else t
        val scheme = u.substringBefore("://").lowercase()
        return if (scheme == "http" || scheme == "https") u else null
    }

    /** Título por defecto de un enlace (como `createLink` de Android: sin esquema y como mucho 60 caracteres). */
    fun linkTitle(url: String): String = url.removePrefix("https://").removePrefix("http://").take(60)

    /** ¿Es un enlace guardado (sin archivo)? */
    fun isLink(d: DocItem) = d.url.isNotBlank() && d.path.isBlank()

    /** «Caducan pronto» de Android: 60 días o menos, o ya caducado. */
    fun expiringSoon(d: DocItem, today: kotlinx.datetime.LocalDate): Boolean = (Days.until(d.expires, today) ?: Int.MAX_VALUE) <= 60

    /** Texto de la caducidad como la pastilla de Android: «Caducado», «Caduca hoy», «Caduca en N días» (≤ 60) o «Caduca el …». */
    fun expiryText(expires: String?, today: kotlinx.datetime.LocalDate): String? {
        val days = Days.until(expires, today) ?: return null
        return when {
            days < 0 -> "Caducado"
            days == 0 -> "Caduca hoy"
            days <= 60 -> "Caduca en $days ${if (days == 1) "día" else "días"}"
            else -> "Caduca el " + Format.date(expires!!)
        }
    }
    val ocrLanguages = listOf("es-ES", "en-US")
    private val visionCodes = mapOf("es" to "es-ES", "en" to "en-US", "fr" to "fr-FR", "de" to "de-DE", "it" to "it-IT", "pt" to "pt-BR",
        "zh-Hans" to "zh-Hans", "zh-Hant" to "zh-Hant", "ja" to "ja-JP", "ko" to "ko-KR", "ru" to "ru-RU", "uk" to "uk-UA")

    /** Idiomas para el OCR: primero el del texto (si se sabe), después español e inglés. iOS ignora los que no sepa leer. */
    fun ocrLanguagesFor(code: String?): List<String> = (listOfNotNull(visionCodes[code]) + ocrLanguages).distinct()
    const val DIR = "Documentos"
    /** Tamaño máximo que se copia (se lee entero en memoria para calcular la huella). */
    const val MAX_BYTES = 200L * 1024 * 1024

    private val bad = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    /** Nombre de archivo seguro: sin rutas ni caracteres prohibidos, sin puntos al principio y como mucho 80 caracteres (con la extensión). */
    fun safeName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\').replace(bad, " ").replace(Regex("\\s+"), " ").trim().trimStart('.').trim()
        if (base.isBlank()) return "documento"
        val ext = base.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 8 && it != base }?.lowercase()
        val stem = (if (ext != null) base.dropLast(ext.length + 1) else base).trim().trimEnd('.').ifBlank { "documento" }
        val max = 80 - (ext?.length?.plus(1) ?: 0)
        return stem.take(max).trim() + (ext?.let { ".$it" } ?: "")
    }

    fun mime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "heic" -> "image/heic"; "gif" -> "image/gif"; "webp" -> "image/webp"; "tif", "tiff" -> "image/tiff"
        "txt", "md", "csv" -> "text/plain"
        "doc" -> "application/msword"; "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"; "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt", "pptx" -> "application/vnd.ms-powerpoint"
        "zip" -> "application/zip"
        "m4a", "mp3", "wav" -> "audio/" + name.substringAfterLast('.').lowercase()
        else -> "application/octet-stream"
    }

    /** ¿Se le puede pasar OCR (imagen o PDF)? */
    fun canOcr(mime: String) = mime == "application/pdf" || mime.startsWith("image/")

    fun hex(b: ByteArray): String = b.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    fun sha256(bytes: ByteArray): String = hex(Sha256.digest(bytes))

    /** Título a partir del nombre del archivo («Contrato_luz-2024.pdf» → «Contrato luz 2024»). */
    fun titleFrom(fileName: String): String = fileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').replace(Regex("\\s+"), " ").trim().ifBlank { "Documento" }

    /** Día en que avisa para renovarlo, o null si no caduca. */
    fun renewDay(d: DocItem): String? = if (d.noReminder) null else d.expires?.let { Days.plus(it, -d.remindDays.coerceIn(0, 365)) }

    fun badge(d: DocItem, today: kotlinx.datetime.LocalDate): Badge? = Days.dueBadge(d.expires, today, "Caduca", d.remindDays.coerceAtLeast(7))

    /** Texto limpio de OCR: sin espacios repetidos ni líneas vacías seguidas. */
    fun cleanOcr(text: String): String = text.lines().map { it.replace(Regex("[ \\t]+"), " ").trim() }
        .fold(mutableListOf<String>()) { acc, l -> if (!(l.isEmpty() && acc.lastOrNull()?.isEmpty() == true)) acc += l; acc }
        .joinToString("\n").trim()

    /** Resultado de importar un archivo. */
    sealed interface Imported {
        data class Added(val doc: DocItem) : Imported
        data class Duplicate(val existing: DocItem) : Imported
        data class Failed(val reason: String) : Imported
    }

    /**
     * Copia [bytes] a la carpeta de la app (con nombre saneado) y anota el documento. Si ya hay uno con la misma huella no copia nada.
     * El hash se calcula fuera del hilo principal.
     */
    /** [id]: el que tenía, si vuelve de la bóveda; vacío, uno nuevo. */
    suspend fun import(store: Store, bytes: ByteArray?, originalName: String, source: String, recId: String? = null, id: String = ""): Imported {
        if (bytes == null) return Imported.Failed("No se pudo leer el archivo.")
        if (bytes.isEmpty()) return Imported.Failed("El archivo está vacío.")
        if (bytes.size > MAX_BYTES) return Imported.Failed("El archivo es demasiado grande (más de 200 MB).")
        val hash = withContext(Dispatchers.Default) { sha256(bytes) }
        store.data.value.docs.firstOrNull { it.sha256 == hash }?.let { return Imported.Duplicate(it) }
        val name = safeName(originalName)
        val path = "$DIR/${hash.take(12)}-$name"
        if (!Device.writeBytes(path, bytes)) return Imported.Failed("No se pudo guardar la copia. Comprueba el espacio libre.")
        val rec = recId?.let { id -> store.data.value.records.firstOrNull { it.id == id } }
        val now = Store.now()
        val doc = DocItem(
            id = id, title = rec?.title ?: titleFrom(name), fileName = name, path = path, mime = mime(name), size = bytes.size.toLong(), sha256 = hash,
            source = source, category = rec?.status?.takeIf { it in categories } ?: "Otros", tags = rec?.tags.orEmpty(), expires = rec?.endDate,
            reference = rec?.place.orEmpty(), note = rec?.note.orEmpty(), ocrState = if (canOcr(mime(name))) OcrState.PENDING else OcrState.EMPTY,
            recId = recId, createdAt = now, updatedAt = now,
        )
        return Imported.Added(doc.copy(id = store.addDoc(doc)))
    }

    /** Lo que responde [runOcr] si ese documento ya se está leyendo. */
    val stillReading = "Ya se está leyendo el texto. Espera a que termine."

    /**
     * Guarda en [d] lo que se acaba de leer. «Volver a leer» que falla, no encuentra nada o esta vez se deja páginas no borra el texto que ya
     * se había leído (se usa en el buscador): entonces devuelve el aviso. Se mira el texto, no el estado: si la app se cerró a mitad de una
     * lectura, quedó guardado «leyendo» con el texto anterior, y la lectura siguiente que fallase lo borraría.
     */
    internal fun saveOcr(store: Store, d: DocItem, clean: String, gap: OcrGap?, failed: Boolean = false): String? {
        if (d.ocr.isNotBlank() && clean.isBlank()) { store.setDocOcr(d.id, d.ocr, OcrState.DONE, if (gap == null) d.ocrGap else gap.kept(d.ocrGap)); return "No se ha encontrado texto nuevo: se conserva el que ya estaba." }
        // Con las mismas páginas sin leer que antes no se pierde nada; con otras, solo si todo lo de antes sigue en lo nuevo.
        if (d.ocr.isNotBlank() && gap?.lost == true && gap.text != d.ocrGap && !OcrGap.covers(clean, d.ocr)) { store.setDocOcr(d.id, d.ocr, OcrState.DONE, gap.kept(d.ocrGap)); return "Esta vez no se ha podido leer todo: se conserva el texto de antes." }
        store.setDocOcr(d.id, clean, if (failed) OcrState.FAILED else if (clean.isBlank()) OcrState.EMPTY else OcrState.DONE, gap?.text.orEmpty()); return null
    }

    /** Lee el texto del documento guardado y lo anota para la búsqueda. */
    fun runOcr(store: Store, id: String, onDone: (String?) -> Unit = {}) {
        val d = store.data.value.docs.firstOrNull { it.id == id } ?: return
        if (!canOcr(d.mime)) { onDone(null); return }
        // Dos toques seguidos en «Leer texto» no lanzan dos lecturas a la vez (y el segundo lo dice, en vez de no hacer nada).
        if (id in readingNow.value) { onDone(stillReading); return }
        readingNow.value = readingNow.value + id
        store.setDocOcr(id, d.ocr, OcrState.RUNNING, d.ocrGap); var gap: OcrGap? = null
        Ocr.recognize(d.path, ocrLanguages, { gap = it }) { text, err ->
            // Primero se guarda el texto y después se da por acabada: quien espera a [reading] lo encuentra puesto y no lee otra vez.
            val kept = try { saveOcr(store, d, text?.let(::cleanOcr).orEmpty(), gap, err != null) } finally { readingNow.value = readingNow.value - id }
            onDone(err ?: kept)
        }
    }

    /** Documentos que se están leyendo ahora mismo (solo en memoria). */
    private val readingNow = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())

    /**
     * Lo mismo, para que la pantalla lo observe (9-dic, segunda ronda): antes la ficha leía el valor sin observarlo y, con una
     * lectura colgada, al pulsar «Leer texto» seguía diciendo «La lectura anterior no terminó» hasta que acababa la lectura nueva
     * (el estado guardado no cambiaba, así que nada la redibujaba).
     */
    val reading: kotlinx.coroutines.flow.StateFlow<Set<String>> get() = readingNow

    /**
     * ¿Se está leyendo de verdad? Un «leyendo» que quedó guardado porque la app se cerró a mitad de la lectura no cuenta: antes la
     * ficha se quedaba para siempre en «Leyendo el texto…» y sin el botón para volver a leerlo.
     */
    fun isReading(d: DocItem, now: Set<String> = readingNow.value): Boolean = d.ocrState == OcrState.RUNNING && d.id in now
}

// ── Cambios en los datos (documentos) ──

fun Store.addDoc(d: DocItem): String {
    val id = d.id.ifBlank { "d" + Store.now().toString(36) + kotlin.random.Random.nextLong(0, Long.MAX_VALUE).toString(36).take(6) }
    update { it.copy(docs = listOf(d.copy(id = id)) + it.docs) }
    return id
}

fun Store.saveDoc(d: DocItem) { update { a -> a.copy(docs = a.docs.map { if (it.id == d.id) d.copy(title = d.title.trim().ifBlank { it.title }, updatedAt = Store.now()) else it }) }; dropStaleUndo() }
fun Store.toggleDocFav(id: String) { update { a -> a.copy(docs = a.docs.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }) }; dropStaleUndo() }
fun Store.setDocOcr(id: String, text: String, state: String, gap: String = "") = update { a -> a.copy(docs = a.docs.map { if (it.id == id) it.copy(ocr = text, ocrState = state, ocrGap = gap) else it }) }

/**
 * Borra la copia de AllThis (el original de Archivos o Fotos sigue donde estaba). False si no se ha podido guardar el cambio o quitar el
 * archivo: entonces el documento sigue en la lista, para verlo y poder repetirlo.
 */
fun Store.deleteDoc(id: String): Boolean = removeDoc(id) { it } == DocRemoval.DONE

internal enum class DocRemoval { DONE, NOT_SAVED, FILE_LEFT }

/** Quita el documento y aplica [also] en la misma escritura; después borra su archivo y lo comprueba. */
internal fun Store.removeDoc(id: String, also: (AppData) -> AppData): DocRemoval = takeDoc(id) { also(Rules.forget(it, id)) }.also { if (it == DocRemoval.DONE) dropStaleUndo() }

private fun Store.takeDoc(id: String, also: (AppData) -> AppData): DocRemoval {
    val index = data.value.docs.indexOfFirst { it.id == id }
    val doc = data.value.docs.getOrNull(index); val runs = data.value.ruleRuns
    if (!commit { a -> also(a.copy(docs = a.docs.filterNot { it.id == id })) }) return DocRemoval.NOT_SAVED
    // Un enlace no tiene archivo; y si «Escanear a PDF» (o una copia de Android) usa el mismo archivo, tampoco se borra.
    val path = doc?.path.orEmpty()
    if (doc == null || path.isBlank() || data.value.docs.any { it.path == path } || data.value.files.any { it.path == path }) return DocRemoval.DONE
    if (runCatching { Device.delete(path) }.getOrDefault(false)) return DocRemoval.DONE
    // El archivo sigue ahí: el documento vuelve a su sitio. Si no, quedaría una copia sin cifrar que nadie ve.
    update { a -> a.copy(docs = a.docs.take(index) + doc + a.docs.drop(index), ruleRuns = runs) }
    return DocRemoval.FILE_LEFT
}

/**
 * Guarda un enlace en Documentos (el «Enlace» de Android: `createLink`). Sin título, la dirección sin esquema. Si ya hay un
 * documento con la misma dirección, no se repite: devuelve ese. null si la dirección no vale (solo http y https).
 */
fun Store.saveLinkDoc(rawUrl: String, title: String = "", category: String = "Enlaces", note: String = "", inInbox: Boolean = false, id: String = ""): String? {
    val url = Docs.normalizeUrl(rawUrl) ?: return null
    data.value.docs.firstOrNull { it.url.equals(url, ignoreCase = true) }?.let { return it.id }
    val now = Store.now()
    return addDoc(DocItem(id, title.trim().ifBlank { Docs.linkTitle(url) }, "", "", source = DocSource.LINK, category = category,
        note = note.trim(), ocrState = OcrState.EMPTY, url = url, inInbox = inInbox, createdAt = now, updatedAt = now))
}

/** «Listo» de Android: el documento deja de estar en la bandeja. */
fun Store.setDocInbox(id: String, inInbox: Boolean) { update { a -> a.copy(docs = a.docs.map { if (it.id == id) it.copy(inInbox = inInbox, updatedAt = Store.now()) else it }) }; dropStaleUndo() }
