package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

// Importar extractos del banco en Excel (.xlsx y .xls) y en Norma 43 (hoja de ruta 0.18, punto 5).
// Todo se lee en el iPhone, sin Internet ni librerías de terceros, y acaba en las mismas filas que el CSV ([CsvTx]): la misma revisión
// antes de añadir nada ([BankCsv.preview]) y la misma huella ([BankCsv.sources]), así lo que ya se importó no se repite.

/** Error al leer un archivo del banco, con el texto para la persona. */
class BankFileException(message: String) : Exception(message)

/** Qué tipo de archivo es (por su contenido, no por el nombre). */
enum class BankFileKind { Csv, Xlsx, Xls, Html, SpreadsheetXml, Norma43 }

object BankFiles {
    /** Tamaño máximo del archivo (20 MB): un extracto de varios años ocupa mucho menos. */
    internal val maxBytes = 20 * 1024 * 1024
    /** Tamaño máximo de cada parte descomprimida de un Excel (contra archivos trampa que se inflan al abrirlos). */
    internal val maxPart = 40 * 1024 * 1024
    /** Filas y columnas como mucho (lo demás se ignora). */
    internal val maxRows = 50_000
    internal val maxCols = 80

    fun kindOf(b: ByteArray): BankFileKind {
        if (b.size >= 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() && b[2] == 3.toByte() && b[3] == 4.toByte()) return BankFileKind.Xlsx
        if (b.size >= 8 && Cfb.isCfb(b)) return BankFileKind.Xls
        return textKind(decode(b))
    }

    fun textKind(t: String): BankFileKind = when {
        Norma43.looks(t) -> BankFileKind.Norma43
        t.contains("urn:schemas-microsoft-com:office:spreadsheet") -> BankFileKind.SpreadsheetXml
        Regex("<table[\\s>]", RegexOption.IGNORE_CASE).containsMatchIn(t.take(200_000)) -> BankFileKind.Html
        else -> BankFileKind.Csv
    }

    /** Lee un archivo elegido (CSV, Excel, Norma 43 o tabla HTML guardada como .xls). Nunca lanza: los fallos van en [CsvResult.error]. */
    fun read(b: ByteArray): CsvResult {
        if (b.isEmpty()) return CsvResult(emptyList(), 0, "El archivo está vacío.")
        if (b.size > maxBytes) return CsvResult(emptyList(), 0, "El archivo es demasiado grande (más de 20 MB). Exporta un periodo más corto desde tu banco.")
        return guard {
            when (kindOf(b)) {
                BankFileKind.Xlsx -> BankCsv.parseTable(Xlsx.table(b), excelDates = true).copy(format = "Excel")
                BankFileKind.Xls -> BankCsv.parseTable(Xls.table(b), excelDates = true).copy(format = "Excel")
                else -> readText(decode(b))
            }
        }
    }

    /** Lee un texto (pegado o compartido): Norma 43, tabla HTML, Excel XML de 2003 o CSV. */
    fun readText(t: String): CsvResult = guard {
        when (textKind(t)) {
            BankFileKind.Norma43 -> Norma43.parse(t)
            BankFileKind.Html -> BankCsv.parseTable(HtmlTable.table(t)).copy(format = "Excel")
            BankFileKind.SpreadsheetXml -> BankCsv.parseTable(SpreadsheetXml.table(t)).copy(format = "Excel")
            else -> BankCsv.parse(t).copy(format = "CSV")
        }
    }

    private fun guard(block: () -> CsvResult): CsvResult = try {
        block()
    } catch (e: BankFileException) {
        CsvResult(emptyList(), 0, e.message)
    } catch (e: Exception) {
        CsvResult(emptyList(), 0, "No se ha podido leer el archivo: puede que esté dañado o que no sea un extracto. Prueba a exportarlo otra vez desde tu banco.")
    }

    /** Bytes → texto, con las reglas de [TextBytes]. */
    fun decode(b: ByteArray): String = TextBytes.decode(b)
    internal fun cp1252Char(v: Int): Char = TextBytes.cp1252Char(v)
    internal fun cp1252(b: ByteArray, from: Int = 0, to: Int = b.size): String = TextBytes.cp1252(b, from, to)

    /** Número de Excel (fecha de serie) → AAAA-MM-DD. [mac1904]: libros con el calendario de 1904. null si no parece una fecha. */
    fun serialDate(v: Double, mac1904: Boolean = false): String? {
        if (v.isNaN() || v < 1 || v > 2_958_465) return null
        val base = if (mac1904) LocalDate(1904, 1, 1) else LocalDate(1899, 12, 30)
        return base.plus(floor(v).toInt(), DateTimeUnit.DAY).toString()
    }

    /** Número de una celda → texto que entiende [BankCsv.amount]: enteros tal cual y el resto con 2 decimales y punto. */
    fun numberText(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return ""
        if (v == floor(v) && abs(v) < 1e15) return v.toLong().toString()
        val cents = round(v * 100).toLong()
        val a = abs(cents)
        return (if (cents < 0) "-" else "") + (a / 100) + "." + (a % 100).toString().padStart(2, '0')
    }

    /** «AB» → 27 (columna base 0 de una referencia como «AB12»); -1 si no hay letras. */
    internal fun columnOf(ref: String): Int {
        var c = 0; var any = false
        for (ch in ref) { if (ch in 'A'..'Z') { c = c * 26 + (ch - 'A' + 1); any = true } else if (ch in 'a'..'z') { c = c * 26 + (ch - 'a' + 1); any = true } else break }
        return if (any) c - 1 else -1
    }

    /** Filas dispersas (fila → columna → texto) → tabla, sin las filas vacías. */
    internal fun toTable(cells: Map<Int, Map<Int, String>>): List<List<String>> =
        cells.keys.sorted().mapNotNull { r ->
            val row = cells.getValue(r)
            if (row.values.all { it.isBlank() }) return@mapNotNull null
            val width = (row.keys.maxOrNull() ?: -1) + 1
            List(width) { row[it].orEmpty().trim() }
        }

    /** ¿Es un formato de número de fecha? Los de serie 14–22, 27–36, 45–47 y 50–58, o uno propio con días o años. */
    internal fun isDateFormat(id: Int, code: String?): Boolean {
        if (id in 14..22 || id in 27..36 || id in 45..47 || id in 50..58) return true
        if (code == null) return false
        val plain = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\[[^\\]]*\\]"), "").replace(Regex("\\\\."), "").lowercase()
        return plain.any { it == 'd' || it == 'y' }
    }
}

// ---------------------------------------------------------------- XML mínimo y seguro

/**
 * Lector de XML mínimo para las partes de un Excel: etiquetas, atributos y texto. No procesa DTD ni entidades propias (un archivo
 * con `<!DOCTYPE` se rechaza: así no hay «bombas» de entidades ni lecturas de archivos externos); solo las cinco entidades de XML y
 * los caracteres numéricos («&#225;»). Los prefijos de espacio de nombres se quitan («x:row» → «row»).
 */
internal object MiniXml {
    interface Handler {
        fun start(name: String, attrs: Map<String, String>, empty: Boolean) {}
        fun end(name: String) {}
        fun text(t: String) {}
    }

    fun parse(s: String, h: Handler) {
        var i = 0
        val n = s.length
        while (i < n) {
            val lt = s.indexOf('<', i)
            if (lt < 0) { if (i < n) h.text(unescape(s.substring(i))); break }
            if (lt > i) h.text(unescape(s.substring(i, lt)))
            when {
                s.startsWith("<!--", lt) -> { val e = s.indexOf("-->", lt + 4); i = if (e < 0) n else e + 3 }
                s.startsWith("<![CDATA[", lt) -> { val e = s.indexOf("]]>", lt + 9); h.text(s.substring(lt + 9, if (e < 0) n else e)); i = if (e < 0) n else e + 3 }
                s.startsWith("<?", lt) -> { val e = s.indexOf("?>", lt + 2); i = if (e < 0) n else e + 2 }
                s.startsWith("<!", lt) -> throw BankFileException("El archivo tiene una definición de documento (DTD) y no se abre por seguridad.")
                s.startsWith("</", lt) -> {
                    val e = s.indexOf('>', lt + 2); if (e < 0) break
                    h.end(local(s.substring(lt + 2, e).trim())); i = e + 1
                }
                else -> {
                    val e = tagEnd(s, lt + 1); if (e < 0) break
                    var body = s.substring(lt + 1, e)
                    val empty = body.endsWith("/")
                    if (empty) body = body.dropLast(1)
                    val sp = body.indexOfFirst { it == ' ' || it == '\t' || it == '\n' || it == '\r' }
                    val name = local(if (sp < 0) body else body.substring(0, sp))
                    val attrs = if (sp < 0) emptyMap() else attrs(body.substring(sp))
                    h.start(name, attrs, empty)
                    if (empty) h.end(name)
                    i = e + 1
                }
            }
        }
    }

    /** Fin de una etiqueta de apertura, sin cortar en un «>» que esté dentro de comillas. */
    private fun tagEnd(s: String, from: Int): Int {
        var q: Char? = null
        var i = from
        while (i < s.length) {
            val c = s[i]
            if (q != null) { if (c == q) q = null } else if (c == '"' || c == '\'') q = c else if (c == '>') return i
            i++
        }
        return -1
    }

    private fun local(name: String) = name.substringAfter(':')

    private val attrRx = Regex("([A-Za-z_][\\w:.-]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')")
    private fun attrs(s: String): Map<String, String> = attrRx.findAll(s).associate { m ->
        local(m.groupValues[1]) to unescape(m.groups[3]?.value ?: m.groups[4]?.value.orEmpty())
    }

    fun unescape(s: String): String {
        if ('&' !in s) return s
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '&') {
                val semi = s.indexOf(';', i + 1)
                if (semi > i && semi - i <= 10) {
                    val ent = s.substring(i + 1, semi)
                    val rep: String? = when {
                        ent == "lt" -> "<"; ent == "gt" -> ">"; ent == "amp" -> "&"; ent == "quot" -> "\""; ent == "apos" -> "'"
                        ent.startsWith("#x") || ent.startsWith("#X") -> ent.substring(2).toIntOrNull(16)?.let(::codePoint)
                        ent.startsWith("#") -> ent.substring(1).toIntOrNull()?.let(::codePoint)
                        else -> null
                    }
                    if (rep != null) { out.append(rep); i = semi + 1; continue }
                }
            }
            out.append(c); i++
        }
        return out.toString()
    }

    internal fun codePoint(cp: Int): String? = when {
        cp in 0..0xD7FF || cp in 0xE000..0xFFFF -> cp.toChar().toString()
        cp in 0x10000..0x10FFFF -> { val v = cp - 0x10000; charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString() }
        else -> null
    }
}

// ---------------------------------------------------------------- Excel .xlsx (ZIP con XML)

/** Primera hoja visible de un .xlsx como tabla de textos (las fechas, como AAAA-MM-DD). */
internal object Xlsx {
    fun table(z: ByteArray): List<List<String>> {
        val entries = try { Zip.entries(z) } catch (e: Exception) { throw BankFileException("El archivo Excel está dañado o incompleto.") }
        fun part(name: String): String? {
            val e = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return null
            if (e.size < 0 || e.size > BankFiles.maxPart) throw BankFileException("Una parte del Excel es demasiado grande para abrirla en el iPhone.")
            val bytes = try { Zip.read(z, e) } catch (ex: Exception) { throw BankFileException("El archivo Excel está dañado o usa una compresión que no se puede leer.") }
            return bytes.decodeToString()
        }
        if (entries.any { it.name.equals("EncryptedPackage", ignoreCase = true) }) throw BankFileException(locked)
        val workbook = part("xl/workbook.xml") ?: throw BankFileException("No parece un Excel (.xlsx): falta el libro. Si es de Numbers, expórtalo a Excel o CSV.")
        val book = workbookInfo(workbook)
        val rels = part("xl/_rels/workbook.xml.rels")?.let(::relations).orEmpty()
        val sheetPath = book.firstSheetRel?.let { rels[it] }?.let(::resolve)
            ?: entries.map { it.name }.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }.sortedWith(compareBy({ it.length }, { it })).firstOrNull()
            ?: throw BankFileException("El Excel no tiene ninguna hoja.")
        val shared = part("xl/sharedStrings.xml")?.let(::sharedStrings).orEmpty()
        val dateStyles = part("xl/styles.xml")?.let(::dateStyles).orEmpty()
        val sheet = part(sheetPath) ?: throw BankFileException("No se encuentra la hoja del Excel.")
        return BankFiles.toTable(cells(sheet, shared, dateStyles, book.mac1904))
    }

    internal const val locked = "El archivo está protegido con contraseña. Ábrelo en Excel o Numbers, quita la contraseña y vuelve a exportarlo."

    private fun resolve(target: String): String = when {
        target.startsWith("/") -> target.removePrefix("/")
        target.startsWith("xl/") -> target
        else -> "xl/" + target.removePrefix("./")
    }

    class Book(val firstSheetRel: String?, val mac1904: Boolean)

    private fun workbookInfo(xml: String): Book {
        var first: String? = null; var firstAny: String? = null; var mac = false
        MiniXml.parse(xml, object : MiniXml.Handler {
            override fun start(name: String, attrs: Map<String, String>, empty: Boolean) {
                if (name == "workbookPr") mac = attrs["date1904"].let { it == "1" || it == "true" }
                if (name == "sheet") {
                    val id = attrs["id"] ?: return
                    if (firstAny == null) firstAny = id
                    if (first == null && attrs["state"].let { it == null || it == "visible" }) first = id
                }
            }
        })
        return Book(first ?: firstAny, mac)
    }

    private fun relations(xml: String): Map<String, String> {
        val out = mutableMapOf<String, String>()
        MiniXml.parse(xml, object : MiniXml.Handler {
            override fun start(name: String, attrs: Map<String, String>, empty: Boolean) {
                if (name == "Relationship") { val id = attrs["Id"]; val t = attrs["Target"]; if (id != null && t != null) out[id] = t }
            }
        })
        return out
    }

    /** Textos compartidos: cada `<si>` junta sus `<t>` (también los de texto con formato), sin la guía fonética (`<rPh>`). */
    internal fun sharedStrings(xml: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var inSi = false; var inT = false; var phonetic = 0
        MiniXml.parse(xml, object : MiniXml.Handler {
            override fun start(name: String, attrs: Map<String, String>, empty: Boolean) {
                when (name) { "si" -> { inSi = true; cur.clear() }; "t" -> inT = true; "rPh" -> phonetic++ }
            }
            override fun end(name: String) {
                when (name) { "si" -> { inSi = false; out += cur.toString() }; "t" -> inT = false; "rPh" -> phonetic-- }
            }
            override fun text(t: String) { if (inSi && inT && phonetic == 0) cur.append(t) }
        })
        return out
    }

    /** Índices de estilo de celda (`cellXfs`) con formato de fecha. */
    internal fun dateStyles(xml: String): Set<Int> {
        val custom = mutableMapOf<Int, String>()
        val out = mutableSetOf<Int>()
        var inXfs = false; var idx = 0
        MiniXml.parse(xml, object : MiniXml.Handler {
            override fun start(name: String, attrs: Map<String, String>, empty: Boolean) {
                when (name) {
                    "numFmt" -> { val id = attrs["numFmtId"]?.toIntOrNull(); val code = attrs["formatCode"]; if (id != null && code != null) custom[id] = code }
                    "cellXfs" -> { inXfs = true; idx = 0 }
                    "xf" -> if (inXfs) {
                        val id = attrs["numFmtId"]?.toIntOrNull() ?: 0
                        if (BankFiles.isDateFormat(id, custom[id])) out += idx
                        idx++
                    }
                }
            }
            override fun end(name: String) { if (name == "cellXfs") inXfs = false }
        })
        return out
    }

    internal fun cells(xml: String, shared: List<String>, dateStyles: Set<Int>, mac1904: Boolean): Map<Int, Map<Int, String>> {
        val rows = LinkedHashMap<Int, MutableMap<Int, String>>()
        var row = -1; var nextCol = 0
        var col = 0; var type = ""; var style = 0
        var inCell = false; var inV = false; var inIs = false; var inT = false
        val v = StringBuilder()
        MiniXml.parse(xml, object : MiniXml.Handler {
            override fun start(name: String, attrs: Map<String, String>, empty: Boolean) {
                when (name) {
                    "row" -> { row = attrs["r"]?.toIntOrNull()?.minus(1) ?: (row + 1); nextCol = 0 }
                    "c" -> {
                        inCell = true; v.clear()
                        col = attrs["r"]?.let(BankFiles::columnOf)?.takeIf { it >= 0 } ?: nextCol
                        nextCol = col + 1
                        type = attrs["t"].orEmpty(); style = attrs["s"]?.toIntOrNull() ?: 0
                    }
                    "v" -> if (inCell) inV = true
                    "is" -> if (inCell) inIs = true
                    "t" -> if (inIs) inT = true
                }
            }
            override fun end(name: String) {
                when (name) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "is" -> inIs = false
                    "c" -> {
                        inCell = false
                        if (row in 0 until BankFiles.maxRows && col in 0 until BankFiles.maxCols) {
                            val raw = v.toString()
                            val text = when (type) {
                                "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                                "str", "inlineStr", "d" -> raw
                                "b" -> if (raw.trim() == "1") "VERDADERO" else "FALSO"
                                "e" -> ""
                                else -> raw.trim().toDoubleOrNull()?.let { d ->
                                    (if (style in dateStyles) BankFiles.serialDate(d, mac1904) else null) ?: BankFiles.numberText(d)
                                } ?: raw
                            }
                            if (text.isNotEmpty()) rows.getOrPut(row) { mutableMapOf() }[col] = text
                        }
                    }
                }
            }
            override fun text(t: String) { if (inV || inT) v.append(t) }
        })
        return rows
    }
}

// ---------------------------------------------------------------- Excel .xls (BIFF8 dentro de un archivo compuesto OLE)

/** Archivo compuesto de Microsoft (CFB/OLE2): solo lo justo para sacar el flujo «Workbook» de un .xls. */
internal object Cfb {
    private val magic = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
    private const val endOfChain = -2
    private const val freeSect = -1

    fun isCfb(b: ByteArray) = b.size >= 512 && (0 until 8).all { b[it] == magic[it] }

    private fun le16(b: ByteArray, o: Int): Int { check(o, 2, b); return (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) }
    private fun le32(b: ByteArray, o: Int): Int { check(o, 4, b); return le16(b, o) or (le16(b, o + 2) shl 16) }
    private fun check(o: Int, n: Int, b: ByteArray) { if (o < 0 || o + n > b.size) throw BankFileException(damaged) }
    private const val damaged = "El archivo .xls está dañado o incompleto."

    private class Dir(val name: String, val type: Int, val start: Int, val size: Long)

    /** Flujos por nombre (los que interesan: «Workbook», «Book» y «EncryptedPackage»). */
    fun streams(b: ByteArray, wanted: Set<String>): Map<String, ByteArray> {
        if (!isCfb(b)) throw BankFileException("No parece un archivo de Excel (.xls).")
        val shift = le16(b, 0x1E)
        if (shift != 9 && shift != 12) throw BankFileException(damaged)
        val secSize = 1 shl shift
        val miniShift = le16(b, 0x20).takeIf { it in 1..10 } ?: 6
        val nSectors = (b.size - secSize) / secSize + 1
        fun off(s: Int): Int { if (s < 0 || s >= nSectors) throw BankFileException(damaged); return (s + 1) * secSize }
        // FAT: sectores listados en la cabecera (109) y en la cadena DIFAT.
        val fatSectors = ArrayList<Int>()
        val numFat = le32(b, 0x2C)
        if (numFat < 0 || numFat > nSectors) throw BankFileException(damaged)
        for (i in 0 until minOf(109, numFat)) fatSectors += le32(b, 0x4C + i * 4)
        var difat = le32(b, 0x44); var guard = 0
        while (fatSectors.size < numFat && difat >= 0 && guard++ < nSectors) {
            val o = off(difat)
            for (i in 0 until secSize / 4 - 1) { if (fatSectors.size < numFat) fatSectors += le32(b, o + i * 4) }
            difat = le32(b, o + secSize - 4)
        }
        val fat = IntArray(fatSectors.size * (secSize / 4))
        fatSectors.forEachIndexed { k, s -> val o = off(s); for (i in 0 until secSize / 4) fat[k * (secSize / 4) + i] = le32(b, o + i * 4) }
        fun chain(start: Int, table: IntArray): List<Int> {
            val out = ArrayList<Int>()
            var s = start
            while (s != endOfChain && s != freeSect) {
                if (s < 0 || s >= table.size || out.size > table.size) throw BankFileException(damaged)
                out += s; s = table[s]
            }
            return out
        }
        fun read(start: Int, size: Long): ByteArray {
            if (size < 0 || size > BankFiles.maxBytes) throw BankFileException(damaged)
            val out = ByteArray(size.toInt()); var p = 0
            for (s in chain(start, fat)) { if (p >= out.size) break; val o = off(s); val n = minOf(secSize, out.size - p); check(o, n, b); b.copyInto(out, p, o, o + n); p += n }
            if (p < out.size) throw BankFileException(damaged)
            return out
        }
        // Directorio: entradas de 128 bytes.
        val dirStart = le32(b, 0x30)
        val dirSectors = chain(dirStart, fat)
        val dirs = ArrayList<Dir>()
        for (s in dirSectors) {
            val o = off(s)
            for (k in 0 until secSize / 128) {
                val e = o + k * 128
                val nameLen = le16(b, e + 64).coerceIn(0, 64)
                val name = CharArray(maxOf(0, nameLen / 2 - 1)) { i -> le16(b, e + i * 2).toChar() }.concatToString()
                dirs += Dir(name, b[e + 66].toInt() and 0xff, le32(b, e + 116), le32(b, e + 120).toLong() and 0xFFFFFFFFL)
            }
        }
        val root = dirs.firstOrNull { it.type == 5 } ?: throw BankFileException(damaged)
        val cutoff = le32(b, 0x38).toLong().takeIf { it > 0 } ?: 4096L
        val miniFat: IntArray by lazy {
            val start = le32(b, 0x3C)
            val secs = if (start < 0) emptyList() else chain(start, fat)
            IntArray(secs.size * (secSize / 4)).also { t -> secs.forEachIndexed { k, s -> val o = off(s); for (i in 0 until secSize / 4) t[k * (secSize / 4) + i] = le32(b, o + i * 4) } }
        }
        val miniStream: ByteArray by lazy { read(root.start, root.size) }
        val out = mutableMapOf<String, ByteArray>()
        for (d in dirs) {
            if (d.type != 2 || d.name !in wanted) continue
            out[d.name] = if (d.size < cutoff) {
                val ms = 1 shl miniShift
                if (d.size > BankFiles.maxBytes) throw BankFileException(damaged)
                val data = ByteArray(d.size.toInt()); var p = 0
                for (s in chain(d.start, miniFat)) {
                    if (p >= data.size) break
                    val o = s * ms; val n = minOf(ms, data.size - p)
                    if (o < 0 || o + n > miniStream.size) throw BankFileException(damaged)
                    miniStream.copyInto(data, p, o, o + n); p += n
                }
                if (p < data.size) throw BankFileException(damaged)
                data
            } else read(d.start, d.size)
        }
        return out
    }
}

/** Primera hoja de un .xls (Excel 97–2003, BIFF8) como tabla de textos. */
internal object Xls {
    fun table(file: ByteArray): List<List<String>> {
        val s = Cfb.streams(file, setOf("Workbook", "Book", "EncryptedPackage"))
        if ("EncryptedPackage" in s) throw BankFileException(Xlsx.locked)
        val wb = s["Workbook"] ?: if ("Book" in s) throw BankFileException("Es un Excel muy antiguo (anterior a 1997). Ábrelo y guárdalo como .xlsx o CSV.")
            else throw BankFileException("El archivo .xls no tiene ningún libro de Excel dentro.")
        return parse(wb)
    }

    private fun u16(b: ByteArray, o: Int): Int { if (o < 0 || o + 2 > b.size) throw BankFileException(bad); return (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) }
    private fun u32(b: ByteArray, o: Int): Int = u16(b, o) or (u16(b, o + 2) shl 16)
    private fun f64(b: ByteArray, o: Int): Double {
        if (o < 0 || o + 8 > b.size) throw BankFileException(bad)
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (b[o + i].toLong() and 0xff)
        return Double.fromBits(v)
    }
    private const val bad = "El libro de Excel (.xls) está dañado."

    /** Número RK de BIFF (entero de 30 bits o los 30 bits altos de un double, quizá dividido entre 100). */
    internal fun rk(v: Int): Double {
        val d = if (v and 2 != 0) (v shr 2).toDouble() else Double.fromBits((v.toLong() and 0xFFFFFFFCL) shl 32)
        return if (v and 1 != 0) d / 100 else d
    }

    /** Lector de cadenas que pueden seguir en registros CONTINUE (cada trozo de caracteres empieza con su propio byte de opciones). */
    private class Segs(val segs: List<ByteArray>) {
        var k = 0; var p = 0
        private fun cur(): ByteArray { while (k < segs.size && p >= segs[k].size) { k++; p = 0 }; if (k >= segs.size) throw BankFileException(bad); return segs[k] }
        fun u8(): Int { val s = cur(); return s[p++].toInt() and 0xff }
        fun u16(): Int = u8() or (u8() shl 8)
        fun u32(): Int = u16() or (u16() shl 16)
        fun skip(n: Int) { var left = n; while (left > 0) { val s = cur(); val t = minOf(left, s.size - p); p += t; left -= t } }
        fun chars(count: Int, high0: Boolean): String {
            val out = StringBuilder(count); var high = high0; var left = count
            while (left > 0) {
                if (k < segs.size && p >= segs[k].size) { k++; p = 0; if (k >= segs.size) throw BankFileException(bad); high = (segs[k][p++].toInt() and 1) != 0; continue }
                val s = cur()
                if (high) { if (p + 2 > s.size) throw BankFileException(bad); out.append(((s[p].toInt() and 0xff) or ((s[p + 1].toInt() and 0xff) shl 8)).toChar()); p += 2 }
                else { out.append(BankFiles.cp1252Char(s[p].toInt() and 0xff)); p += 1 }
                left--
            }
            return out.toString()
        }
    }

    /** Cadena Unicode de BIFF8 con longitud de 16 bits (LABEL, FORMAT, STRING). */
    private fun xlString(b: ByteArray, o: Int, len16: Boolean = true): String {
        val cch = if (len16) u16(b, o) else (b[o].toInt() and 0xff)
        val fo = o + if (len16) 2 else 1
        if (fo >= b.size) return ""
        val flags = b[fo].toInt() and 0xff
        var p = fo + 1
        if (flags and 8 != 0) p += 2
        if (flags and 4 != 0) p += 4
        val high = flags and 1 != 0
        val n = minOf(cch, (b.size - p) / (if (high) 2 else 1))
        return if (high) CharArray(n) { i -> u16(b, p + 2 * i).toChar() }.concatToString() else BankFiles.cp1252(b, p, p + n)
    }

    internal fun parse(wb: ByteArray): List<List<String>> {
        val sst = ArrayList<String>()
        val xfFormat = ArrayList<Int>()
        val formats = mutableMapOf<Int, String>()
        var mac1904 = false
        val sheets = ArrayList<Triple<Int, Int, Int>>() // posición, visibilidad, tipo
        var pos = 0
        // Globales: hasta el primer EOF.
        var sstParts: MutableList<ByteArray>? = null
        fun flushSst() {
            val parts = sstParts ?: return
            sstParts = null
            val r = Segs(parts)
            r.skip(4)
            val unique = r.u32()
            for (i in 0 until unique.coerceIn(0, 2_000_000)) {
                if (r.k >= parts.size) break
                val cch = r.u16(); val flags = r.u8()
                val runs = if (flags and 8 != 0) r.u16() else 0
                val ext = if (flags and 4 != 0) r.u32() else 0
                sst += r.chars(cch, flags and 1 != 0)
                r.skip(runs * 4 + ext.coerceAtLeast(0))
            }
        }
        while (pos + 4 <= wb.size) {
            val type = u16(wb, pos); val len = u16(wb, pos + 2)
            val d = pos + 4
            if (d + len > wb.size) break
            val data = wb.copyOfRange(d, d + len)
            if (type != 0x003C && sstParts != null) flushSst()
            when (type) {
                0x002F -> throw BankFileException(Xlsx.locked) // FILEPASS
                0x0022 -> mac1904 = len >= 2 && u16(data, 0) == 1
                0x041E -> if (len >= 3) formats[u16(data, 0)] = xlString(data, 2)
                0x00E0 -> if (len >= 4) xfFormat += u16(data, 2)
                0x0085 -> if (len >= 6) sheets += Triple(u32(data, 0), data[4].toInt() and 3, data[5].toInt() and 0xff)
                0x00FC -> sstParts = mutableListOf(data)
                0x003C -> sstParts?.add(data)
                0x000A -> { pos = d + len; break }
            }
            pos = d + len
        }
        flushSst()
        val sheet = sheets.firstOrNull { it.third == 0 && it.second == 0 } ?: sheets.firstOrNull { it.third == 0 } ?: throw BankFileException("El Excel no tiene ninguna hoja con datos.")
        fun isDate(xf: Int): Boolean { val f = xfFormat.getOrNull(xf) ?: return false; return BankFiles.isDateFormat(f, formats[f]) }
        fun num(v: Double, xf: Int): String = (if (isDate(xf)) BankFiles.serialDate(v, mac1904) else null) ?: BankFiles.numberText(v)
        val cells = LinkedHashMap<Int, MutableMap<Int, String>>()
        fun put(r: Int, c: Int, t: String) { if (r in 0 until BankFiles.maxRows && c in 0 until BankFiles.maxCols && t.isNotEmpty()) cells.getOrPut(r) { mutableMapOf() }[c] = t }
        pos = sheet.first
        var pendingFormula: Pair<Int, Int>? = null
        if (pos < 0 || pos + 4 > wb.size || u16(wb, pos) != 0x0809) throw BankFileException(bad)
        pos += 4 + u16(wb, pos + 2)
        while (pos + 4 <= wb.size) {
            val type = u16(wb, pos); val len = u16(wb, pos + 2)
            val d = pos + 4
            if (d + len > wb.size) break
            when (type) {
                0x000A -> break
                0x00FD -> if (len >= 10) put(u16(wb, d), u16(wb, d + 2), sst.getOrNull(u32(wb, d + 6)).orEmpty())
                0x0203 -> if (len >= 14) put(u16(wb, d), u16(wb, d + 2), num(f64(wb, d + 6), u16(wb, d + 4)))
                0x027E -> if (len >= 10) put(u16(wb, d), u16(wb, d + 2), num(rk(u32(wb, d + 6)), u16(wb, d + 4)))
                0x00BD -> if (len >= 6) {
                    val r = u16(wb, d); val c0 = u16(wb, d + 2)
                    val n = (len - 6) / 6
                    for (i in 0 until n) put(r, c0 + i, num(rk(u32(wb, d + 4 + i * 6 + 2)), u16(wb, d + 4 + i * 6)))
                }
                0x0204, 0x00D6 -> if (len >= 9) put(u16(wb, d), u16(wb, d + 2), xlString(wb.copyOfRange(d + 6, d + len), 0))
                0x0006 -> if (len >= 14) {
                    val r = u16(wb, d); val c = u16(wb, d + 2); val xf = u16(wb, d + 4)
                    val special = (wb[d + 12].toInt() and 0xff) == 0xFF && (wb[d + 13].toInt() and 0xff) == 0xFF
                    if (!special) put(r, c, num(f64(wb, d + 6), xf))
                    else if (wb[d + 6].toInt() == 0) pendingFormula = r to c
                }
                0x0207 -> pendingFormula?.let { (r, c) -> put(r, c, xlString(wb.copyOfRange(d, d + len), 0)); pendingFormula = null }
            }
            pos = d + len
        }
        return BankFiles.toTable(cells)
    }
}

// ---------------------------------------------------------------- Tablas HTML y Excel XML de 2003 (los «.xls» que no son .xls)

/** Muchos bancos dan un «.xls» que en realidad es una página con una tabla: se leen sus filas (`<tr>`) y celdas (`<td>`, `<th>`). */
internal object HtmlTable {
    private val tr = Regex("<tr[\\s>][\\s\\S]*?(?=<tr[\\s>]|</table>|$)", RegexOption.IGNORE_CASE)
    private val td = Regex("<t[dh](?=[\\s>])[^>]*>([\\s\\S]*?)(?=<t[dh][\\s>]|</tr>|$)", RegexOption.IGNORE_CASE)
    private val tags = Regex("<[^>]*>")
    private val named = mapOf("nbsp" to " ", "euro" to "€", "aacute" to "á", "eacute" to "é", "iacute" to "í", "oacute" to "ó", "uacute" to "ú",
        "Aacute" to "Á", "Eacute" to "É", "Iacute" to "Í", "Oacute" to "Ó", "Uacute" to "Ú", "ntilde" to "ñ", "Ntilde" to "Ñ", "uuml" to "ü",
        "Uuml" to "Ü", "ordm" to "º", "ordf" to "ª", "ccedil" to "ç", "Ccedil" to "Ç", "iexcl" to "¡", "iquest" to "¿", "middot" to "·")

    fun table(html: String): List<List<String>> {
        val noScripts = html.replace(Regex("<(script|style)[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), " ").replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
        return tr.findAll(noScripts).take(BankFiles.maxRows).map { row ->
            td.findAll(row.value).take(BankFiles.maxCols).map { cell(it.groupValues[1]) }.toList()
        }.filter { r -> r.any { it.isNotBlank() } }.toList()
    }

    private fun cell(raw: String): String {
        var t = raw.replace(tags, " ")
        t = Regex("&([A-Za-z]+);").replace(t) { m -> named[m.groupValues[1]] ?: m.value }
        return MiniXml.unescape(t).replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
    }
}

/** «Hoja de cálculo XML 2003» (Excel la abre como .xls): `<Row>`, `<Cell ss:Index>` y `<Data>` de la primera hoja. */
internal object SpreadsheetXml {
    fun table(xml: String): List<List<String>> {
        val cells = LinkedHashMap<Int, MutableMap<Int, String>>()
        var sheet = 0; var row = -1; var col = 0; var inData = false; var dataType = ""
        val v = StringBuilder()
        MiniXml.parse(xml, object : MiniXml.Handler {
            override fun start(name: String, attrs: Map<String, String>, empty: Boolean) {
                when (name) {
                    "Worksheet" -> sheet++
                    "Row" -> if (sheet == 1) { row = attrs["Index"]?.toIntOrNull()?.minus(1) ?: (row + 1); col = 0 }
                    "Cell" -> if (sheet == 1) { col = attrs["Index"]?.toIntOrNull()?.minus(1) ?: col }
                    "Data" -> if (sheet == 1) { inData = true; v.clear(); dataType = attrs["Type"].orEmpty() }
                }
            }
            override fun end(name: String) {
                when (name) {
                    "Data" -> if (inData) {
                        inData = false
                        val raw = v.toString().trim()
                        val text = if (dataType == "Number") raw.toDoubleOrNull()?.let(BankFiles::numberText) ?: raw else raw
                        if (row in 0 until BankFiles.maxRows && col in 0 until BankFiles.maxCols && text.isNotEmpty()) cells.getOrPut(row) { mutableMapOf() }[col] = text
                    }
                    "Cell" -> if (sheet == 1) col++
                }
            }
            override fun text(t: String) { if (inData) v.append(t) }
        })
        return BankFiles.toTable(cells)
    }
}

// ---------------------------------------------------------------- Norma 43 (cuaderno 43 de la AEB)

/**
 * Extracto en Norma 43 (lo da casi cualquier banco español en «Descargar movimientos › Norma 43» o «Cuaderno 43»): registros de 80
 * caracteres. 11 = cabecera de la cuenta (saldo inicial), 22 = movimiento, 23 = concepto ampliado del movimiento anterior (hasta 5),
 * 24 = equivalencia de divisa, 33 = final de la cuenta (totales y saldo final) y 88 = fin del archivo. Los totales del 33 sirven
 * para avisar si el archivo está incompleto.
 */
object Norma43 {
    private val codes = setOf("11", "22", "23", "24", "33", "88")

    /** Conceptos comunes de la AEB (posiciones 23–24 del registro 22). */
    private val common = mapOf(
        "01" to "Talón o reintegro", "02" to "Ingreso", "03" to "Recibo domiciliado", "04" to "Transferencia", "05" to "Amortización de préstamo",
        "06" to "Remesa de efectos", "07" to "Suscripción o canje", "08" to "Dividendos o cupones", "09" to "Operación de bolsa", "10" to "Cheque de gasolina",
        "11" to "Cajero automático", "12" to "Tarjeta", "13" to "Operación con el extranjero", "14" to "Devolución o impagado", "15" to "Nómina o seguros sociales",
        "16" to "Timbres y corretaje", "17" to "Intereses, comisiones e impuestos", "98" to "Anulación o corrección", "99" to "Varios",
    )

    fun commonConcept(code: String): String? = common[code]

    /** Registros de 80 caracteres: uno por línea o, si el archivo viene sin saltos de línea, cortado cada 80. */
    fun records(t: String): List<String> {
        val clean = t.removePrefix("\uFEFF")
        val lines = clean.split('\n').map { it.trimEnd('\r') }.filter { it.isNotBlank() }
        if (lines.size == 1 && lines[0].length > 80 && lines[0].length % 80 == 0) return lines[0].chunked(80)
        return lines
    }

    /** ¿Es Norma 43? La primera línea es una cabecera 11 y casi todas empiezan por un código de registro y miden unos 80 caracteres. */
    fun looks(t: String): Boolean {
        val r = records(t.take(400_000))
        if (r.isEmpty() || !r[0].startsWith("11") || r[0].length < 50 || r[0].length > 82) return false
        val sample = r.take(60)
        return sample.count { it.take(2) in codes && it.length in 40..82 } * 10 >= sample.size * 9 && sample.any { it.startsWith("22") || it.startsWith("33") }
    }

    private fun f(rec: String, from: Int, to: Int): String = if (from >= rec.length) "" else rec.substring(from, minOf(to, rec.length))

    /** «261130» → «2026-11-30». */
    internal fun date(yymmdd: String): String? {
        if (yymmdd.length != 6 || !yymmdd.all(Char::isDigit)) return null
        val yy = yymmdd.substring(0, 2).toInt()
        return runCatching { LocalDate((if (yy >= 80) 1900 else 2000) + yy, yymmdd.substring(2, 4).toInt(), yymmdd.substring(4, 6).toInt()).toString() }.getOrNull()
    }

    /** 14 dígitos con 2 decimales → céntimos. */
    private fun money(s: String): Long? = s.trim().takeIf { it.isNotEmpty() && it.length <= 14 && it.all(Char::isDigit) }?.toLong()

    private class Account(val last4: String, val from: String?, val to: String?, val opening: Long?) {
        var closing: Long? = null
        var debitCount = 0; var debitSum = 0L; var creditCount = 0; var creditSum = 0L
        var declared: IntArray? = null; var declaredSums: LongArray? = null
    }

    fun parse(t: String): CsvResult {
        val recs = records(t)
        val out = mutableListOf<CsvTx>()
        val notes = mutableListOf<String>()
        var skipped = 0
        val accounts = mutableListOf<Account>()
        var acc: Account? = null
        // Movimiento en curso: se cierra al llegar otro 22, un 33 o el final (sus 23 traen el concepto ampliado).
        var cur: Triple<Int, Pair<String, Long>, String>? = null // línea, (fecha, céntimos), texto propio
        val extra = StringBuilder()
        var ended = false; var declaredRecords: Int? = null
        fun close() {
            val c = cur ?: return
            val concept = extra.toString().replace(Regex("\\s+"), " ").trim().ifBlank { c.third }.take(140)
            out += CsvTx(c.second.first, concept, c.second.second, c.first)
            cur = null; extra.clear()
        }
        recs.forEachIndexed { i, raw ->
            val rec = raw.padEnd(80)
            when (rec.take(2)) {
                "11" -> {
                    close()
                    val sign = if (f(rec, 32, 33) == "1") -1 else 1
                    val a = Account(f(rec, 10, 20).trim().takeLast(4), date(f(rec, 20, 26)), date(f(rec, 26, 32)), money(f(rec, 33, 47))?.let { it * sign })
                    accounts += a; acc = a
                }
                "22" -> {
                    close()
                    val d = date(f(rec, 10, 16))
                    val cents = money(f(rec, 28, 42))
                    val dh = f(rec, 27, 28)
                    if (d == null || cents == null || cents == 0L || (dh != "1" && dh != "2")) { skipped++; return@forEachIndexed }
                    val signed = if (dh == "1") -cents else cents
                    acc?.let { a -> if (signed < 0) { a.debitCount++; a.debitSum += cents } else { a.creditCount++; a.creditSum += cents } }
                    val ref2 = f(rec, 64, 80).trim()
                    val fallback = ref2.takeIf { r -> r.count(Char::isLetter) >= 3 } ?: common[f(rec, 22, 24)] ?: "Movimiento"
                    cur = Triple(i + 1, d to signed, fallback)
                }
                "23" -> if (cur != null) {
                    extra.append(' ').append(f(rec, 4, 42).trim()).append(' ').append(f(rec, 42, 80).trim())
                }
                "24" -> {}
                "33" -> {
                    close()
                    acc?.let { a ->
                        val sign = if (f(rec, 58, 59) == "1") -1 else 1
                        a.closing = money(f(rec, 59, 73))?.let { it * sign }
                        val nd = f(rec, 20, 25).trim().toIntOrNull(); val nh = f(rec, 39, 44).trim().toIntOrNull()
                        val sd = money(f(rec, 25, 39)); val sh = money(f(rec, 44, 58))
                        if (nd != null && nh != null && sd != null && sh != null) { a.declared = intArrayOf(nd, nh); a.declaredSums = longArrayOf(sd, sh) }
                    }
                    acc = null
                }
                "88" -> { close(); ended = true; declaredRecords = f(rec, 20, 26).trim().toIntOrNull() }
                else -> skipped++
            }
        }
        close()
        if (accounts.isEmpty()) return CsvResult(emptyList(), recs.size, "No parece un archivo Norma 43: falta la cabecera de la cuenta.", format = "Norma 43")
        for (a in accounts) {
            val who = if (a.last4.isNotBlank()) "la cuenta acabada en ${a.last4}" else "la cuenta"
            val period = if (a.from != null && a.to != null) " (del ${Format.date(a.from)} al ${Format.date(a.to)})" else ""
            notes += "Norma 43: $who$period" + (a.closing?.let { " · saldo final ${Format.money(it)}" } ?: "") + "."
            val dec = a.declared; val sums = a.declaredSums
            if (dec != null && sums != null && (dec[0] != a.debitCount || dec[1] != a.creditCount || sums[0] != a.debitSum || sums[1] != a.creditSum))
                notes += "Ojo: el archivo dice ${dec[0]} cargos y ${dec[1]} abonos de $who, pero se han leído ${a.debitCount} y ${a.creditCount}. Puede que esté incompleto: vuelve a descargarlo."
            else if (dec == null) notes += "Ojo: falta el final de $who. Puede que el archivo esté cortado."
            else if (a.opening != null && a.closing != null && a.opening + a.creditSum - a.debitSum != a.closing)
                notes += "Ojo: el saldo inicial más los movimientos no da el saldo final de $who. Revisa que el archivo esté completo."
        }
        if (!ended) notes += "Ojo: falta el registro de fin de archivo. Puede que esté cortado."
        else declaredRecords?.let { n -> if (n != recs.size - 1 && n != recs.size) notes += "Ojo: el archivo dice tener $n registros y tiene ${recs.size - 1}." }
        // Saldo final del registro 33 en el último movimiento del día más reciente, para que la Previsión lo proponga como con un CSV.
        // Solo con una cuenta: si el archivo trae varias, sus saldos no se suman ni se elige uno.
        val closing = accounts.singleOrNull()?.closing
        if (closing != null && out.isNotEmpty()) {
            val lastDate = out.maxOf { it.date }
            val i = out.indexOfLast { it.date == lastDate }
            out[i] = out[i].copy(balance = closing)
        }
        return CsvResult(out, skipped, if (out.isEmpty()) "No hay movimientos en el archivo Norma 43." else null, format = "Norma 43", notes = notes)
    }
}
