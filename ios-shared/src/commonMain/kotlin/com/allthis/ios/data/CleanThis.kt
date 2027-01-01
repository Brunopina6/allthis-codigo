package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// CleanThis: la limpieza que iOS permite. iOS no deja a ninguna app ver ni borrar los archivos de otras apps, así que
// aquí solo se revisan los archivos de AllThis: espacio del iPhone, desglose por tipo, archivos grandes, duplicados y
// temporales/caché regenerable. Nada se borra sin acción expresa: primero va a la papelera propia (Trash/) y desde ahí
// se puede restaurar. Los datos de AllThis (allthis.json, Bóveda, copias) están siempre protegidos.

/** Zona del contenedor de la app. Las rutas se guardan relativas a ella (el contenedor cambia de ruta entre versiones). */
enum class DiskArea(val key: String, val label: String) {
    DOCS("docs", "Documentos"), CACHES("caches", "Caché"), TMP("tmp", "Temporales");

    fun root(): String = when (this) { DOCS -> AppDisk.documents(); CACHES -> AppDisk.caches(); TMP -> AppDisk.temp() }
}

enum class FileGroup(val label: String) {
    IMAGES("Imágenes"), VIDEO("Vídeo"), AUDIO("Audio"), DOCS("Documentos y PDF"), ARCHIVES("Comprimidos"),
    PROGRAMS("Programas e instaladores"), DATA("Datos de AllThis"), OTHER("Otros")
}

data class CleanItem(
    val path: String,
    val area: DiskArea,
    /** Ruta relativa a [area]. */
    val rel: String,
    val size: Long,
    val modified: Long,
    val group: FileGroup,
    /** Motivo por el que no se puede seleccionar, o null. */
    val protectedReason: String?,
) {
    val name get() = rel.substringAfterLast('/')
    val selectable get() = protectedReason == null
}

object CleanThis {
    internal const val TRASH = "Trash"
    internal const val LARGE = 50L * 1024 * 1024

    /** Datos de AllThis que nunca se pueden seleccionar. */
    fun protectedReason(area: DiskArea, rel: String): String? {
        val r = rel.replace('\\', '/').trimStart('/')
        val lower = r.lowercase()
        val first = lower.substringBefore('/')
        val name = lower.substringAfterLast('/')
        // El modelo de IA local se borra desde el Asistente (así se libera antes de la memoria).
        if (area == DiskArea.CACHES && first == LocalAiModel.FOLDER) return "Modelo de IA: bórralo desde el Asistente"
        // Lo que se está compartiendo, exportando o descifrando: puede estar en uso, y si queda algo se quita solo al abrir la app.
        if (area == DiskArea.TMP && (first.startsWith(SharedTemp.folderPrefix) || first.startsWith(SharedTemp.vaultPrefix))) return "Se está compartiendo: se quita solo al volver a abrir AllThis"
        if (area != DiskArea.DOCS) return null
        return when {
            name == Store.FILE || name.startsWith(Store.FILE + ".") -> "Datos de AllThis"
            lower == "registro-tecnico.txt" || lower == "ultimo-cierre.txt" -> "Registro técnico de AllThis"
            name == DriveSync.FILE -> "Conexión con Google Drive"
            first in setOf("boveda", "bóveda", "vault") -> "Bóveda"
            first in setOf("copias", "backups", "copia") || name.endsWith(".allthis") -> "Copia de seguridad"
            first == TRASH.lowercase() -> "Papelera"
            first == PhotoProjects.DIR -> "Proyecto del editor de fotos: bórralo desde el editor"
            r.split('/').getOrNull(1)?.lowercase().let { first == DesignProjects.DIR && (it == KeptCuts.ID || it == DesignKit.ID) } -> "Lo que guardas en «Mi estilo»: quítalo desde ahí, en el inicio de AllEdit"
            first == DesignProjects.DIR -> "Diseño del estudio: bórralo desde el estudio de diseño"
            first == VideoProjects.DIR -> "Proyecto del editor de vídeo: bórralo desde el editor"
            name.endsWith(".json") && '/' !in r -> "Datos de AllThis"
            else -> null
        }
    }

    private val drafts = setOf("photos", "grabaciones", "escaneos", "pdf")
    /** Recién hecho y sin apuntar todavía en los datos: una foto de un formulario sin guardar, un audio que se está importando, un archivo recién elegido. */
    internal fun fresh(area: DiskArea, rel: String, modified: Long, now: Long): Boolean {
        val first = rel.replace('\\', '/').trimStart('/').substringBefore('/').lowercase(); val age = now - modified
        return when (area) {
            DiskArea.DOCS -> first in drafts && age < 24 * 3_600_000L
            DiskArea.TMP -> (first.startsWith("drive-") || first.startsWith("carpeta-") || first.endsWith("-inbox")) && age < 3_600_000L
            DiskArea.CACHES -> false
        }
    }

    fun group(name: String): FileGroup {
        val n = name.lowercase()
        val ext = n.substringAfterLast('.', "")
        return when {
            n == Store.FILE || n.endsWith(".allthis") || ext == "json" -> FileGroup.DATA
            ext in setOf("jpg", "jpeg", "png", "heic", "heif", "gif", "webp", "bmp", "tif", "tiff") -> FileGroup.IMAGES
            ext in setOf("mp4", "mov", "m4v", "mkv", "webm", "avi", "3gp") -> FileGroup.VIDEO
            ext in setOf("m4a", "mp3", "wav", "aac", "flac", "ogg", "opus", "caf") -> FileGroup.AUDIO
            ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "rtf", "odt", "ods", "pages", "numbers", "key", "epub", "ics", "vcf", "m3u", "m3u8") -> FileGroup.DOCS
            ext in setOf("zip", "7z", "rar", "gz", "tgz", "xz", "tar", "bz2") || n.endsWith(".tar.gz") -> FileGroup.ARCHIVES
            ext in setOf("ipa", "apk", "aab", "xapk", "exe", "msi", "dmg", "pkg", "deb", "rpm", "appimage", "jar") -> FileGroup.PROGRAMS
            else -> FileGroup.OTHER
        }
    }

    /**
     * Todos los archivos de AllThis (sin la papelera ni las descargas en curso). [inUse]: rutas relativas a Documentos que
     * usa alguna sección (notas de voz, escaneos, PDF…): se muestran pero se borran desde su sección.
     */
    fun scan(inUse: Set<String> = emptySet(), skip: Set<String> = DownloadQueue.activePaths() + LocalAiModel.activePaths() + SharedIntake.working.value, now: Long = Store.now()): List<CleanItem> = DiskArea.entries.flatMap { area ->
        val root = area.root().trimEnd('/')
        AppDisk.list(root).mapNotNull { e ->
            if (e.path in skip) return@mapNotNull null
            val rel = e.path.removePrefix(root).trimStart('/')
            if (area == DiskArea.DOCS && rel.substringBefore('/') == TRASH) return@mapNotNull null
            val reason = protectedReason(area, rel) ?: if (area == DiskArea.DOCS && AppDisk.composed(rel) in inUse) "En uso en AllThis: bórralo desde su sección" else if (fresh(area, rel, e.modified, now)) "Recién creado: puede estar en uso" else null
            CleanItem(e.path, area, rel, e.size, e.modified, group(rel), reason)
        }
    }

    /** Archivos que usan las secciones de AllThis (rutas relativas a Documentos): los mismos que lleva la copia de seguridad. */
    fun inUse(d: AppData): Set<String> = IPhoneBackup.filePaths(d).map { AppDisk.composed(it.trimStart('/')) }.toSet()

    internal const val COVERED = "Archivo de una sección protegida"
    /**
     * Cómo se enseña un archivo. Los de Documentos llevan su nombre de verdad, y los temporales (elegidos o compartidos) pueden llevar el de cualquier sección:
     * con ella cerrada ([locked]) no se dice. Los de la bóveda, nunca.
     */
    fun shownName(area: String, rel: String, locked: Set<String>): String {
        val r = rel.replace('\\', '/').trimStart('/'); val first = r.substringBefore('/')
        val covered = if (area == DiskArea.DOCS.key) first == Docs.DIR && "files.documents" in locked
            else area == DiskArea.TMP.key && (first.startsWith(SharedTemp.vaultPrefix) || locked.isNotEmpty())
        return if (covered) COVERED else r.substringAfterLast('/')
    }

    data class GroupTotal(val group: FileGroup, val count: Int, val bytes: Long)

    fun breakdown(items: List<CleanItem>): List<GroupTotal> =
        items.groupBy { it.group }.map { (g, l) -> GroupTotal(g, l.size, l.sumOf { it.size }) }.sortedByDescending { it.bytes }

    fun large(items: List<CleanItem>, min: Long = LARGE): List<CleanItem> = items.filter { it.size >= min }.sortedByDescending { it.size }

    /** Temporales y caché regenerable (solo tmp/ y Caches/ de la app). */
    fun regenerable(items: List<CleanItem>): List<CleanItem> = items.filter { it.area != DiskArea.DOCS && it.selectable }

    /**
     * Duplicados: primero por tamaño (sin leer nada) y luego por SHA-256 de los candidatos. Cada grupo va del más antiguo al
     * más reciente; la propuesta es conservar el primero. Los archivos vacíos no cuentan.
     */
    fun duplicates(items: List<CleanItem>, hash: (String) -> String? = { Digests.fileSha256(it) }): List<List<CleanItem>> =
        items.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }.flatMap { same ->
            same.mapNotNull { i -> hash(i.path)?.let { it to i } }.groupBy({ it.first }, { it.second }).values.filter { it.size > 1 }
        }.map { g -> g.sortedBy { it.modified } }.sortedByDescending { it.first().size * (it.size - 1) }

    /** Selección propuesta para un grupo de duplicados: todos menos el que se conserva, y nunca protegidos. */
    fun proposeDuplicates(group: List<CleanItem>): Set<String> {
        val keep = group.firstOrNull { !it.selectable } ?: group.first()
        return group.filter { it !== keep && it.selectable }.map { it.path }.toSet()
    }

    /** Lo que se puede liberar con una selección (los protegidos nunca cuentan). */
    fun total(items: List<CleanItem>, selected: Set<String>): Long = items.filter { it.selectable && it.path in selected }.sumOf { it.size }
}

/** Entrada de la papelera de AllThis. */
@Serializable
data class TrashEntry(val id: String, val area: String, val rel: String, val stored: String, val size: Long, val at: Long)

/** Papelera propia: mover a Documentos/Trash y restaurar. Borrar de verdad solo desde aquí y con confirmación. */
object Trash {
    private const val INDEX = "index.json"
    private val json = Json { ignoreUnknownKeys = true }
    private fun dir() = AppDisk.documents() + "/" + CleanThis.TRASH
    private fun indexPath() = dir() + "/" + INDEX

    fun entries(): List<TrashEntry> = known().orEmpty()

    /** null si el índice existe pero no se puede leer: entonces no se escribe encima (lo que hay en la papelera dejaría de verse). */
    private fun known(): List<TrashEntry>? {
        val t = AppDisk.readText(indexPath()) ?: return if (AppDisk.exists(indexPath())) null else emptyList()
        return runCatching { json.decodeFromString(ListSerializer(TrashEntry.serializer()), t) }.getOrNull()
    }

    private fun save(list: List<TrashEntry>): Boolean = AppDisk.writeText(indexPath(), json.encodeToString(ListSerializer(TrashEntry.serializer()), list))

    data class Moved(val moved: Int, val refused: Int, val failed: Int)

    private fun locate(path: String): Pair<DiskArea, String>? {
        val p = path.replace('\\', '/')
        // La más específica primero (tmp o Caches pueden estar dentro del contenedor, nunca dentro de Documentos).
        return DiskArea.entries.sortedByDescending { it.root().length }.firstNotNullOfOrNull { a ->
            val root = a.root().replace('\\', '/').trimEnd('/') + "/"
            if (p.startsWith(root)) a to p.removePrefix(root) else null
        }
    }

    /** Mueve a la papelera. Rechaza lo protegido y lo que está fuera de la carpeta de la app. */
    fun move(paths: Collection<String>, inUse: Set<String> = emptySet()): Moved {
        val list = (known() ?: return Moved(0, 0, paths.size)).toMutableList()
        val batch = ArrayList<Pair<String, TrashEntry>>()
        var refused = 0; var failed = 0
        for (p in paths) {
            val loc = locate(p)
            if (loc == null) { refused++; continue }
            val (area, rel) = loc
            if (rel.isEmpty() || rel.split('/').any { it == ".." } || CleanThis.protectedReason(area, rel) != null || (area == DiskArea.DOCS && AppDisk.composed(rel) in inUse) ||
                (area == DiskArea.DOCS && rel.substringBefore('/') == CleanThis.TRASH)) { refused++; continue }
            val size = AppDisk.size(p)
            if (size == null) { failed++; continue }
            val id = Store.now().toString(36) + kotlin.random.Random.nextInt(0, 1 shl 24).toString(36)
            val stored = id + "-" + SafeName.sanitize(rel.substringAfterLast('/'))
            if (AppDisk.move(p, dir() + "/" + stored)) batch += p to TrashEntry(id, area.key, rel, stored, size, Store.now()) else failed++
        }
        if (batch.isNotEmpty() && !save(list + batch.map { it.second })) {
            // Sin índice no se podría restaurar: se devuelve todo a su sitio.
            batch.forEach { (p, e) -> AppDisk.move(dir() + "/" + e.stored, p) }
            return Moved(0, refused, failed + batch.size)
        }
        return Moved(batch.size, refused, failed)
    }

    /** Devuelve a su sitio; si ya hay otro archivo allí, lo deja al lado con «(restaurado)». */
    fun restore(id: String): Boolean {
        val list = entries().toMutableList()
        val e = list.firstOrNull { it.id == id } ?: return false
        val area = DiskArea.entries.firstOrNull { it.key == e.area } ?: return false
        var target = area.root().trimEnd('/') + "/" + e.rel
        if (AppDisk.exists(target)) {
            val stem = target.substringBeforeLast('.'); val ext = target.substringAfterLast('.', "").let { if (it.isEmpty() || '/' in it) "" else ".$it" }
            target = (if (ext.isEmpty()) target else stem) + " (restaurado)" + ext
        }
        if (!AppDisk.move(dir() + "/" + e.stored, target)) return false
        list.remove(e)
        save(list)
        return true
    }

    /** Borra de verdad (sin vuelta atrás). Solo se llama tras la confirmación de la persona. */
    fun purge(ids: Collection<String>): Int {
        val list = (known() ?: return 0).toMutableList()
        var n = 0
        list.filter { it.id in ids }.forEach { e ->
            val p = dir() + "/" + e.stored
            if (!AppDisk.exists(p) || AppDisk.delete(p)) { list.remove(e); n++ }
        }
        save(list)
        return n
    }

    fun size(): Long = entries().sumOf { it.size }
}
