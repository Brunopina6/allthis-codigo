package com.allthis.ios.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

// «Importar audio» en la Grabadora (10-dic, plan 3.4 «Notas de voz», hueco 28). Las notas de voz de Android están en su carpeta
// privada y no van en la copia .allthis: Android las saca con «Exportar todas (ZIP)» (m4a + txt con la transcripción) y aquí se
// importan. También sirve para cualquier audio suelto (m4a, mp3, wav…) y su .txt. Dentro de LiveContainer el selector deja elegir
// cualquier archivo (LiveContainer, TweakLoader/DocumentPicker.m), así que se comprueba cada uno por su extensión y abriéndolo con
// el reproductor de iOS (AVAudioPlayer): lo que no se puede reproducir no se guarda.

/** ¿Se puede reproducir este audio? Su duración en segundos, o null si no (iPhone: AVAudioPlayer; escritorio: doble). */
expect object AudioProbe {
    fun duration(absPath: String): Double?
}

object VoiceImport {
    /**
     * Audios que se intentan importar (cada uno se comprueba después con AVAudioPlayer). FLAC entra: Core Audio lo lee desde iOS 11
     * (`kAudioFormatFLAC`; revisión del 10-dic, antes se rechazaba sin probarlo).
     */
    val audioExt = setOf("m4a", "mp3", "wav", "aac", "caf", "aif", "aiff", "flac")
    /** Formatos de WhatsApp y otros que iOS no reproduce con AVAudioPlayer: se rechazan diciéndolo. */
    val refusedExt = setOf("opus", "ogg", "oga", "webm", "amr", "3gp", "wma")
    internal const val MAX_ZIP = 500L * 1024 * 1024
    internal const val MAX_TEXT = 200_000
    internal const val DIR = "Grabaciones"

    enum class Kind { AUDIO, TEXT, ZIP, REFUSED, OTHER }

    fun kind(name: String): Kind = when (val e = name.substringAfterLast('.', "").lowercase()) {
        in audioExt -> Kind.AUDIO
        "txt" -> Kind.TEXT
        "zip" -> Kind.ZIP
        in refusedExt -> Kind.REFUSED
        else -> Kind.OTHER
    }

    /** Nombre sin carpeta ni extensión: «Grabaciones/Nota de voz 5-12-2026 18.30.m4a» → «Nota de voz 5-12-2026 18.30». */
    fun baseName(name: String): String = name.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')

    private val androidName = Regex("^Nota de voz (\\d{1,2})-(\\d{1,2})-(\\d{4}) (\\d{1,2})\\.(\\d{2})(?: \\(\\d+\\))?$")

    /**
     * Fecha del nombre que pone Android («Nota de voz d-M-yyyy HH.mm», con « (2)» si se repite), en la hora del iPhone. Null si el
     * nombre no es ese o la fecha no existe (nunca se inventa).
     */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun dateFromName(name: String, zone: TimeZone = TimeZone.currentSystemDefault()): Long? {
        val m = androidName.find(baseName(name).trim()) ?: return null
        val (d, mo, y, h, mi) = m.destructured
        return runCatching {
            LocalDateTime(LocalDate(y.toInt(), mo.toInt(), d.toInt()), LocalTime(h.toInt(), mi.toInt())).toInstant(zone).toEpochMilliseconds()
        }.getOrNull()
    }

    /** Un audio que entrará: de un archivo suelto ([path]) o de una entrada del ZIP ([zip] + [entry]); [size] en bytes si se sabe. */
    private class Candidate(val name: String, val path: String? = null, val zip: ZipFileReader? = null, val entry: ZipFileReader.Entry? = null, val size: Long? = null)

    /**
     * Lo preparado fuera del hilo principal: los archivos ya copiados y comprobados, para anotar con [apply]. [texted]: notas de voz que
     * ya estaban sin transcripción y reciben la del .txt (id → texto); [hadText]: .txt de notas que ya tenían una (no se pisa).
     */
    class Plan(val files: List<StoredFile>, val duplicates: Int, val refused: List<String>, val lonelyTexts: Int,
               val texted: List<Pair<String, String>> = emptyList(), val hadText: Int = 0,
               /** Audios que no se pudieron copiar (sin espacio o dañados dentro del ZIP): hace falta el original para repetirlo. */
               val notCopied: Int = 0,
               /** Lo que venía en el ZIP y no es un audio ni un texto que se pueda leer: no se ha importado. */
               val ignored: Int = 0) {
        val transcripts get() = files.count { it.text.isNotBlank() }
        /** ¿Se ha aprovechado todo? Si no, el archivo original hace falta. */
        val whole get() = notCopied == 0 && ignored == 0 && refused.isEmpty() && lonelyTexts == 0 && hadText == 0
        /** ¿Se ha hecho algo? (notas nuevas o transcripciones añadidas). */
        val changed get() = files.isNotEmpty() || texted.isNotEmpty()
    }

    /**
     * Nombre con el que llegó el archivo: sin la carpeta y, si viene de «Recibido», sin el prefijo de hora que se le pone al copiarlo
     * («1797…-Nota de voz 5-12-2026 18.30.m4a» → «Nota de voz 5-12-2026 18.30.m4a»; revisión del 10-dic). Así la fecha del nombre y
     * el antiduplicado funcionan igual que al elegirlo con «Importar audio».
     */
    fun originalName(path: String): String {
        val p = path.replace('\\', '/')
        val n = p.substringAfterLast('/')
        return if (p.startsWith(SharedIntake.dir() + "/")) SharedIntake.displayName(n) else n
    }

    /**
     * Prepara la importación de [paths] (rutas absolutas que dio el selector o que llegaron a «Recibido»): abre los ZIP, empareja cada
     * audio con su .txt por el nombre y copia cada audio a `Grabaciones/`. Salta lo que ya estaba: mismo título y, o la misma fecha
     * del nombre de Android, o el mismo tamaño de archivo (los audios sin fecha en el nombre). Un .txt sin su audio se usa como
     * transcripción de la nota de voz que ya existe con ese nombre, si aún no tiene (nunca se pisa una). Fuera del hilo principal.
     */
    fun prepare(paths: List<String>, existing: List<StoredFile>, now: Long, zone: TimeZone = TimeZone.currentSystemDefault()): Plan {
        val docs = AppDisk.documents()
        val audios = ArrayList<Candidate>()
        val texts = HashMap<String, String>()
        val refused = ArrayList<String>()
        var ignored = 0
        fun refuse(name: String, why: String) { refused += "«${baseName(name)}.${name.substringAfterLast('.', "")}»: $why" }
        for (p in paths) {
            val name = originalName(p)
            when (kind(name)) {
                Kind.AUDIO -> audios += Candidate(name, path = p, size = AppDisk.size(p))
                Kind.TEXT -> AppDisk.readText(p)?.let { texts[baseName(name)] = it.take(MAX_TEXT).trim() }
                Kind.REFUSED -> refuse(name, "iOS no reproduce este formato (pasa con los audios de WhatsApp). Conviértelo a m4a o mp3.")
                Kind.OTHER -> refuse(name, "no es un audio ni un texto.")
                Kind.ZIP -> {
                    val size = AppDisk.size(p) ?: 0L
                    if (size > MAX_ZIP) { refuse(name, "el ZIP pasa de ${MAX_ZIP / (1024 * 1024)} MB. Expórtalo en varias partes."); continue }
                    val z = ZipFileReader(size) { off, len -> AppDisk.read(p, off, len) }
                    val entries = runCatching { z.entries() }.getOrElse { refuse(name, "el ZIP está dañado."); continue }
                    for (e in entries) {
                        val en = e.name.substringAfterLast('/')
                        if (e.name.endsWith("/") || en.startsWith(".") || e.name.startsWith("__MACOSX")) continue
                        when (kind(en)) {
                            Kind.AUDIO -> audios += Candidate(en, zip = z, entry = e, size = e.size)
                            Kind.TEXT -> {
                                val t = if (e.size <= MAX_TEXT * 4L) runCatching { z.readSmall(e).decodeToString() }.getOrNull() else null
                                if (t != null) texts[baseName(en)] = t.take(MAX_TEXT).trim() else ignored++
                            }
                            Kind.REFUSED -> refuse(en, "iOS no reproduce este formato (pasa con los audios de WhatsApp). Conviértelo a m4a o mp3.")
                            else -> ignored++
                        }
                    }
                }
            }
        }
        val voices = existing.filter { it.kind == FileKind.VOICE }
        val sizes = HashMap<String, Long?>()
        fun sizeOf(f: StoredFile) = sizes.getOrPut(f.path) { runCatching { AppDisk.size("$docs/${f.path}") }.getOrNull() }
        val out = ArrayList<StoredFile>()
        val texted = LinkedHashMap<String, String>()
        var dup = 0
        var notCopied = 0
        val used = HashSet<String>()
        audios.forEachIndexed { i, c ->
            val title = baseName(c.name).take(120)
            val dated = dateFromName(c.name, zone)
            val at = dated ?: now
            val size = c.size?.takeIf { it > 0 }
            val same = voices.firstOrNull { it.name == title && ((dated != null && it.at == dated) || (size != null && sizeOf(it) == size)) }
            if (same != null || !used.add(if (dated != null) "$title|$dated" else "$title|s$size")) {
                dup++
                // Ya estaba: si no tenía transcripción y llega su .txt, se le pone.
                val t = texts[baseName(c.name)]
                if (same != null && same.text.isBlank() && !t.isNullOrBlank()) texted[same.id] = t
                return@forEachIndexed
            }
            val ext = c.name.substringAfterLast('.').lowercase()
            val rel = "$DIR/importada-$now-$i.$ext"
            val abs = "$docs/$rel"
            var damaged = false
            val copied = when {
                c.path != null -> BackupDisk.copy(c.path, abs)
                c.zip != null && c.entry != null -> {
                    val partial = "$abs.partial"
                    BackupDisk.startFile(partial) && run {
                        val sink = FileSink(partial)
                        val crc = Crc32()
                        val ok = runCatching { c.zip.copy(c.entry, { b -> crc.update(b); sink(b) }) && sink.flush() }.getOrDefault(false) &&
                            (crc.value() == c.entry.crc).also { damaged = !it } && AppDisk.move(partial, abs)
                        if (!ok) runCatching { AppDisk.delete(partial) }
                        ok
                    }
                }
                else -> false
            }
            if (!copied) { notCopied++; refuse(c.name, if (damaged) "está dañado dentro del ZIP." else "no se pudo copiar (¿falta espacio?)."); return@forEachIndexed }
            val secs = runCatching { AudioProbe.duration(abs) }.getOrNull()
            if (secs == null) {
                // Lo que iOS no puede reproducir no se guarda: se quita la copia que acabamos de hacer (el original sigue donde estaba).
                runCatching { AppDisk.delete(abs) }
                refuse(c.name, "el iPhone no puede reproducirlo (archivo dañado o formato no compatible).")
                return@forEachIndexed
            }
            out += StoredFile("", FileKind.VOICE, title, rel, at, seconds = secs, text = texts[baseName(c.name)].orEmpty())
        }
        // Los .txt sin audio en este lote: transcripción de la nota de voz que ya existe con ese nombre (la más reciente sin texto).
        val matched = audios.map { baseName(it.name) }.toSet()
        var lonely = 0
        var hadText = 0
        for ((base, t) in texts) {
            if (base in matched || t.isBlank()) continue
            val same = voices.filter { it.name == base.take(120) }
            val target = same.filter { it.text.isBlank() && it.id !in texted }.maxByOrNull { it.at }
            when {
                target != null -> texted[target.id] = t
                same.isNotEmpty() -> hadText++
                else -> lonely++
            }
        }
        return Plan(out, dup, refused, lonely, texted.toList(), hadText, notCopied, ignored)
    }

    private val one = Mutex()
    private val _running = MutableStateFlow(false)
    /** Hay una importación en marcha, se pidiera donde se pidiera (sigue aunque se salga de esa pantalla). */
    val running: StateFlow<Boolean> = _running

    /** Prepara y anota [paths]. De una en una: la segunda ya ve lo que trajo la primera y no lo repite. */
    suspend fun run(store: Store, paths: List<String>): Plan = one.withLock {
        _running.value = true
        try {
            val existing = store.data.value.files
            withContext(Dispatchers.Default) { prepare(paths, existing, Store.now()) }.also { apply(store, it) }
        } finally { _running.value = false }
    }

    /** En el hilo principal: anota las notas de voz preparadas y las transcripciones (solo si la nota sigue sin ninguna). */
    fun apply(store: Store, plan: Plan) {
        plan.files.forEach { store.addFile(it) }
        plan.texted.forEach { (id, t) -> if (store.data.value.files.any { it.id == id && it.text.isBlank() }) store.setFileText(id, t) }
    }

    fun message(plan: Plan): String = buildString {
        val n = plan.files.size
        val k = plan.texted.size
        append(when {
            n > 0 -> "Importada${if (n == 1) "" else "s"} $n nota${if (n == 1) "" else "s"} de voz" + if (plan.transcripts > 0) " (${plan.transcripts} con su transcripción)." else "."
            k > 0 -> ""
            else -> "No se ha importado ninguna nota de voz."
        })
        if (k > 0) append((if (n > 0) " " else "") + "Añadida la transcripción a $k nota${if (k == 1) "" else "s"} de voz que ya tenías.")
        if (plan.duplicates > 0) append(" ${plan.duplicates} ya estaba${if (plan.duplicates == 1) "" else "n"}.")
        if (plan.hadText > 0) append(" ${plan.hadText} texto${if (plan.hadText == 1) "" else "s"} no se ha${if (plan.hadText == 1) "" else "n"} usado: esa nota ya tenía transcripción y no se cambia.")
        if (plan.lonelyTexts > 0) append(" ${plan.lonelyTexts} texto${if (plan.lonelyTexts == 1) "" else "s"} sin su audio no se ha${if (plan.lonelyTexts == 1) "" else "n"} usado (no hay ninguna nota de voz con ese nombre).")
        if (plan.ignored > 0) append(" ${plan.ignored} archivo${if (plan.ignored == 1) "" else "s"} del ZIP no se ha${if (plan.ignored == 1) "" else "n"} importado: no ${if (plan.ignored == 1) "es" else "son"} audio ni texto que se pueda leer.")
        if (plan.refused.isNotEmpty()) append("\nNo se importó:\n" + plan.refused.take(10).joinToString("\n") { "• $it" } +
            if (plan.refused.size > 10) "\n… y ${plan.refused.size - 10} más." else "")
    }.trim()

    /** Notas de voz sin transcribir (para «Transcribir las que faltan»), las más antiguas primero. */
    fun untranscribed(files: List<StoredFile>): List<StoredFile> = files.filter { it.kind == FileKind.VOICE && it.text.isBlank() }.sortedBy { it.at }
}
