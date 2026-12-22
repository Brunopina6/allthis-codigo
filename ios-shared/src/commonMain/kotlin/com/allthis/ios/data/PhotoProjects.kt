package com.allthis.ios.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Motor de dibujo de cada plataforma: en el iPhone, Core Image; en el ordenador, Java2D (solo para pruebas y escritorio). */
expect object PhotoEngine {
    /** Ancho y alto ya orientados (EXIF), o null si no se puede leer. */
    fun size(path: String): Pair<Int, Int>?

    /** Dibuja [plan] sobre la foto [path] y escribe un JPEG en [out] (calidad 0–1). Devuelve null si ha ido bien, o el motivo. */
    fun render(path: String, plan: RenderPlan, quality: Float, out: String): String?
}

/** Proyecto del editor: la copia de trabajo de la foto (nunca se modifica), su huella y el historial de ediciones. */
@Serializable
data class PhotoProject(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    /** SHA-256 de la copia de trabajo al importarla: si cambia, algo la ha tocado y se dice. */
    val hash: String,
    val createdAt: Long,
    val updatedAt: Long,
    val history: EditHistory = EditHistory(),
    val exports: List<PhotoExportRecord> = emptyList(),
    val version: Int = 1,
)

@Serializable
data class PhotoExportRecord(val at: Long, val where: String, val width: Int, val height: Int, val bytes: Long)

/** Lo que se sabe de un proyecto al listarlos: o el proyecto o por qué no se puede abrir (sin borrar nada). */
data class ProjectEntry(val id: String, val project: PhotoProject?, val problem: String?)

/**
 * Proyectos en Documentos/editor/<id>/: `original.jpg` (copia de trabajo, solo lectura), `proyecto.json` (guardado atómico) y
 * `vista.jpg` (miniatura, se puede regenerar). Un proyecto que no se puede leer se enseña como dañado: nunca se toma por vacío ni se
 * sobrescribe.
 */
object PhotoProjects {
    const val DIR = "editor"
    const val ORIGINAL = "original.jpg"
    const val FILE = "proyecto.json"
    const val THUMB = "vista.jpg"
    /** Lado mayor de la vista previa y de la miniatura. */
    const val PREVIEW_SIDE = 1600
    const val THUMB_SIDE = 360
    /** Fotos más grandes no se abren hasta medir la memoria en el iPhone (48 MP ≈ 195 MB sin comprimir). */
    const val MAX_PIXELS = 50_000_000L
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    fun root() = AppDisk.documents() + "/" + DIR
    fun dir(id: String) = root() + "/" + id
    fun original(id: String) = dir(id) + "/" + ORIGINAL
    fun thumb(id: String) = dir(id) + "/" + THUMB

    private fun safeId(id: String) = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' }

    fun hashOf(path: String): String? {
        val size = AppDisk.size(path) ?: return null
        if (size > 200L * 1024 * 1024) return null
        val bytes = AppDisk.read(path, 0, size.toInt()) ?: return null
        return Sha256.digest(bytes).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    /**
     * Crea un proyecto moviendo [tempPath] (una copia ya preparada, p. ej. la del selector de fotos, sin ubicación) a su carpeta.
     * La foto de la fototeca no se toca nunca.
     */
    fun create(tempPath: String, name: String, now: Long = Store.now()): Result<PhotoProject> {
        val (w, h) = PhotoEngine.size(tempPath) ?: return Result.failure(IllegalStateException("No se puede leer esa imagen."))
        if (w.toLong() * h > MAX_PIXELS) return Result.failure(IllegalStateException("Es demasiado grande (${w}×$h). Por ahora, hasta ${MAX_PIXELS / 1_000_000} megapíxeles."))
        val id = "p$now-" + (1000..9999).random()
        val target = original(id)
        if (!AppDisk.move(tempPath, target)) return Result.failure(IllegalStateException("No hay sitio para copiar la foto."))
        val hash = hashOf(target) ?: run { AppDisk.delete(dir(id)); return Result.failure(IllegalStateException("No se pudo leer la copia.")) }
        val p = PhotoProject(id, name.trim().ifBlank { "Foto" }.take(60), w, h, hash, now, now)
        return save(p).fold({ renderThumb(p); Result.success(p) }, { AppDisk.delete(dir(id)); Result.failure(it) })
    }

    /** Guardado atómico: se escribe aparte y se cambia de golpe. Si falla, el proyecto anterior sigue intacto. */
    fun save(p: PhotoProject): Result<Unit> {
        if (!safeId(p.id)) return Result.failure(IllegalArgumentException("Proyecto no válido"))
        val text = json.encodeToString(PhotoProject.serializer(), p)
        return if (AppDisk.writeText(dir(p.id) + "/" + FILE, text)) Result.success(Unit)
        else Result.failure(IllegalStateException("No se pudo guardar (¿falta espacio?). Los cambios siguen aquí; vuelve a intentarlo."))
    }

    fun load(id: String): ProjectEntry {
        if (!safeId(id)) return ProjectEntry(id, null, "Nombre de proyecto no válido")
        val text = AppDisk.readText(dir(id) + "/" + FILE) ?: return ProjectEntry(id, null, "No se puede leer el proyecto ahora")
        val p = runCatching { json.decodeFromString(PhotoProject.serializer(), text) }.getOrNull()
            ?: return ProjectEntry(id, null, "El archivo del proyecto está dañado; no se ha tocado")
        if (p.id != id) return ProjectEntry(id, null, "El proyecto no coincide con su carpeta")
        if (!AppDisk.exists(original(id))) return ProjectEntry(id, p.copy(history = p.history.sane()), "Falta la copia de la foto")
        return ProjectEntry(id, p.copy(history = p.history.sane()), null)
    }

    /** Proyectos, los últimos tocados primero. */
    fun list(): List<ProjectEntry> = AppDisk.list(root()).map { it.path.removePrefix(root() + "/").substringBefore('/') }.distinct().filter(::safeId).map { load(it) }
        .sortedByDescending { it.project?.updatedAt ?: 0L }

    /** Borra el proyecto de AllThis (la copia de trabajo y su historial). La foto de Fotos no se toca. */
    fun delete(id: String): Boolean = safeId(id) && AppDisk.delete(dir(id))

    fun renderThumb(p: PhotoProject): String? =
        PhotoEngine.render(original(p.id), PhotoGeometry.plan(p.width, p.height, p.history.current, THUMB_SIDE), 0.8f, thumb(p.id))

    /** Comprueba que la copia de trabajo sigue igual que al importarla. */
    fun intact(p: PhotoProject): Boolean = hashOf(original(p.id)) == p.hash
}

/** Tamaños de exportación: el lado mayor en píxeles (0 = el de la foto). */
enum class ExportSize(val label: String, val side: Int) { FULL("Original", 0), LARGE("Grande · 2048", 2048), SMALL("Para enviar · 1080", 1080) }

enum class ExportQuality(val label: String, val q: Float) { HIGH("Alta", 0.92f), MEDIUM("Media", 0.8f) }

data class ExportResult(val path: String?, val width: Int, val height: Int, val bytes: Long, val error: String?)

object PhotoExport {
    /** Megapíxeles × 4 bytes × 2 de margen: lo que hace falta libre para dibujar y escribir con seguridad. */
    fun neededBytes(w: Int, h: Int): Long = w.toLong() * h * 4 * 2

    /**
     * Dibuja el resultado a un archivo nuevo en la carpeta temporal (el original y el proyecto no se tocan). Fuera del hilo principal.
     * [cancelled] se mira antes y después de dibujar: si se cancela, el archivo se borra y no se entrega.
     */
    suspend fun render(p: PhotoProject, size: ExportSize, quality: ExportQuality, cancelled: () -> Boolean = { false }, now: Long = Store.now()): ExportResult =
        withContext(Dispatchers.Default) {
            val plan = PhotoGeometry.plan(p.width, p.height, p.history.current, size.side)
            val free = AppDisk.space()?.free
            if (free != null && free < neededBytes(plan.width, plan.height)) return@withContext ExportResult(null, plan.width, plan.height, 0, "No hay espacio libre suficiente. El proyecto sigue guardado: libera espacio y vuelve a intentarlo.")
            if (cancelled()) return@withContext ExportResult(null, plan.width, plan.height, 0, "Cancelado")
            val out = AppDisk.temp() + "/AllThis-${p.name.filter { it.isLetterOrDigit() }.take(30).ifBlank { "foto" }}-$now.jpg"
            val err = PhotoEngine.render(PhotoProjects.original(p.id), plan, quality.q, out)
            if (cancelled()) { AppDisk.delete(out); return@withContext ExportResult(null, plan.width, plan.height, 0, "Cancelado") }
            if (err != null) { AppDisk.delete(out); return@withContext ExportResult(null, plan.width, plan.height, 0, "$err El proyecto sigue guardado; puedes reintentarlo.") }
            // Comprobar el resultado: existe, no está vacío y tiene el tamaño pedido.
            val bytes = AppDisk.size(out) ?: 0
            val dims = PhotoEngine.size(out)
            if (bytes <= 0 || dims == null || dims != plan.width to plan.height) {
                AppDisk.delete(out)
                return@withContext ExportResult(null, plan.width, plan.height, 0, "El archivo exportado no ha salido bien. El proyecto sigue guardado; puedes reintentarlo.")
            }
            ExportResult(out, plan.width, plan.height, bytes, null)
        }
}
