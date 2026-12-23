package com.allthis.ios.data

import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Motor de dibujo de cada plataforma: en el iPhone, Core Image; en el ordenador, Java2D (solo para pruebas y escritorio). */
expect object PhotoEngine {
    /** Ancho y alto ya orientados (EXIF), o null si no se puede leer. */
    fun size(path: String): Pair<Int, Int>?

    /** Dibuja [plan] sobre la foto [path] y escribe un JPEG en [out] (calidad 0–1). Devuelve null si ha ido bien, o el motivo. */
    fun render(path: String, plan: RenderPlan, quality: Float, out: String): String?
}

/** Proyecto del editor: una copia exacta del archivo original (mismos bytes, nunca se modifica), su huella y el historial de ediciones. */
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
    /** Nombre de la copia exacta del original en su carpeta. Los primeros proyectos no lo llevaban: eran JPEG. */
    val file: String = PhotoProjects.ORIGINAL,
) {
    fun exported(r: PhotoExportRecord) = copy(exports = (exports + r).takeLast(20))
}

@Serializable
data class PhotoExportRecord(val at: Long, val where: String, val width: Int, val height: Int, val bytes: Long)

/** Lo que se sabe de un proyecto al listarlos: o el proyecto o por qué no se puede abrir (sin borrar nada). */
data class ProjectEntry(val id: String, val project: PhotoProject?, val problem: String?)

/**
 * Proyectos en Documentos/editor/<id>/: `original.<ext>` (los bytes de la foto elegida, con sus metadatos; solo lectura), `proyecto.json` (guardado atómico) y
 * `vista-<fecha del cambio>.jpg` (miniatura de esa edición, se puede regenerar). Un proyecto que no se puede leer se enseña como dañado: nunca se toma por vacío ni se
 * sobrescribe.
 */
object PhotoProjects {
    const val DIR = "editor"
    const val ORIGINAL = "original.jpg"
    const val FILE = "proyecto.json"
    const val THUMB = "vista-"
    /** Lado mayor de la vista previa y de la miniatura. */
    const val PREVIEW_SIDE = 1600
    const val THUMB_SIDE = 480
    const val PROXY_SIDE = 2400
    /** Lo más que se lee de golpe. Una exportación más grande pasa a Fotos como archivo. */
    const val MAX_READ = 80L * 1024 * 1024
    /** Fotos más grandes no se abren hasta medir la memoria en el iPhone (48 MP ≈ 195 MB sin comprimir). */
    const val MAX_PIXELS = 50_000_000L
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    fun root() = AppDisk.documents() + "/" + DIR
    fun dir(id: String) = root() + "/" + id
    fun original(p: PhotoProject) = dir(p.id) + "/" + p.file
    /** Copia reducida solo para la vista previa y las miniaturas. Va en Caché: iOS puede quitarla y se rehace. Nunca se exporta de ella. */
    fun proxy(id: String) = AppDisk.caches() + "/editor-copia-" + id + ".jpg"
    private fun safeFile(f: String) = f.startsWith("original.") && f.removePrefix("original.") in PhotoFormats.extensions
    /** La miniatura lleva en el nombre qué edición enseña: una hecha tarde no pasa por la última. */
    fun thumb(p: PhotoProject) = dir(p.id) + "/" + THUMB + p.updatedAt + ".jpg"

    private fun safeId(id: String) = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' }

    /** SHA-256 leyendo a trozos (nunca la foto entera en memoria). */
    fun hashOf(path: String): String? = Digests.fileSha256(path)

    /**
     * Crea un proyecto moviendo [tempPath] (la copia que entrega el selector) a su carpeta, sin tocar sus bytes. Las medidas
     * se miran sin descodificar la foto entera.
     * La foto de la fototeca no se toca nunca.
     */
    fun create(tempPath: String, name: String, now: Long = Store.now()): Result<PhotoProject> {
        val (w, h) = PhotoEngine.size(tempPath) ?: return Result.failure(IllegalStateException("No se puede leer esa imagen."))
        if (w.toLong() * h > MAX_PIXELS) return Result.failure(IllegalStateException("Es demasiado grande (${w}×$h). Por ahora, hasta ${MAX_PIXELS / 1_000_000} megapíxeles."))
        val id = "p$now-" + (1000..9999).random()
        val file = "original." + (tempPath.substringAfterLast('.').lowercase().takeIf { it in PhotoFormats.extensions } ?: "jpg")
        val target = dir(id) + "/" + file
        if (!AppDisk.move(tempPath, target)) return Result.failure(IllegalStateException("No hay sitio para copiar la foto."))
        val hash = hashOf(target) ?: run { delete(id); return Result.failure(IllegalStateException("No se pudo leer la copia.")) }
        val p = PhotoProject(id, name.trim().ifBlank { "Foto" }.take(60), w, h, hash, now, now, file = file)
        return save(p).fold({ renderThumb(p); Result.success(p) }, { delete(id); Result.failure(it) })
    }

    /** Guardado atómico: se escribe aparte y se cambia de golpe. Si falla, el proyecto anterior sigue intacto. */
    fun save(p: PhotoProject): Result<Unit> {
        if (!safeId(p.id)) return Result.failure(IllegalArgumentException("Proyecto no válido"))
        // Sin la foto no hay proyecto: guardar aquí volvería a crear la carpeta de uno ya borrado.
        if (!AppDisk.exists(original(p))) return Result.failure(IllegalStateException("Falta la copia de la foto: no se puede guardar."))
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
        if (!safeFile(p.file)) return ProjectEntry(id, null, "El archivo del proyecto está dañado; no se ha tocado")
        if (!AppDisk.exists(original(p))) return ProjectEntry(id, p.copy(history = p.history.sane()), "Falta la copia de la foto")
        return ProjectEntry(id, p.copy(history = p.history.sane()), null)
    }

    /** Cambios que no se pudieron guardar y cuya pantalla se cerró sin preguntar (bloqueo de la app, un enlace). Solo en memoria e hilo de la interfaz. */
    private val unsaved = mutableMapOf<String, PhotoProject>()
    fun keepUnsaved(p: PhotoProject) { unsaved[p.id] = p }
    fun dropUnsaved(id: String) { unsaved.remove(id) }

    /** Abre [id] para editar, con lo que quedara sin guardar. El segundo valor dice por qué sigue sin poderse guardar. */
    fun open(id: String): Pair<ProjectEntry, String?> {
        val p = unsaved[id] ?: return load(id) to null
        if (!AppDisk.exists(original(p))) return load(id) to null
        val err = save(p).exceptionOrNull()?.message
        if (err == null) dropUnsaved(id)
        return ProjectEntry(id, p, null) to err
    }

    /** Apunta una exportación terminada con el editor ya cerrado. Si el proyecto no está o no se puede leer, no se escribe nada. */
    fun addExport(id: String, r: PhotoExportRecord) {
        unsaved[id]?.let { unsaved[id] = it.exported(r) }
        val e = load(id)
        if (e.problem == null) e.project?.let { save(it.exported(r)) }
    }

    /** Proyectos, los últimos tocados primero. */
    fun list(): List<ProjectEntry> = AppDisk.list(root()).map { it.path.removePrefix(root() + "/").substringBefore('/') }.distinct().filter(::safeId).map { load(it) }
        .sortedByDescending { it.project?.updatedAt ?: 0L }

    /** Borra el proyecto de AllThis (la copia de trabajo y su historial). La foto de Fotos no se toca. */
    fun delete(id: String): Boolean {
        if (!safeId(id)) return false
        // Primero lo de dentro (una carpeta con archivos no se borra de golpe en todos los sistemas).
        AppDisk.list(dir(id)).forEach { AppDisk.delete(it.path) }
        AppDisk.delete(dir(id)); AppDisk.delete(proxy(id))
        return AppDisk.list(dir(id)).isEmpty()
    }

    /**
     * Dibuja [e] en pequeño para la pantalla. Una foto grande se dibuja desde su copia reducida, que da el mismo resultado con mucho
     * menos trabajo; si el recorte pide más detalle del que tiene la copia, se vuelve al original.
     */
    fun renderSmall(p: PhotoProject, e: PhotoEdit, side: Int, quality: Float, out: String): String? {
        val (path, size) = smallSource(p, e, side)
        return PhotoEngine.render(path, PhotoGeometry.plan(size.first, size.second, e, side, maxOf(p.width, p.height)), quality, out)
    }

    /** De dónde se busca; prepara la copia reducida si hace falta, así que va en el turno de los dibujos. */
    fun findSource(p: PhotoProject): String = smallSource(p, PhotoEdit(), PREVIEW_SIDE).first

    /** Lo que se encuentra solo en la foto entera, sin recortes ni giros. [path]: lo que dio [findSource]; aquí no se escribe nada. */
    fun findArea(path: String, person: Boolean): Pair<ZoneArea?, String?> =
        runCatching { PhotoFinder.find(path, person) }.getOrElse { null to "No se ha podido analizar la foto." }

    /** El trozo [w] del resultado sin reducir, tal como se exportará. */
    fun renderClose(p: PhotoProject, e: PhotoEdit, w: PhotoWindow, out: String): String? =
        PhotoEngine.render(original(p), PhotoGeometry.plan(p.width, p.height, e).window(w.x, w.y, w.w, w.h), 0.95f, out)

    private fun smallSource(p: PhotoProject, e: PhotoEdit, side: Int): Pair<String, Pair<Int, Int>> {
        val whole = original(p) to (p.width to p.height)
        val k = PROXY_SIDE.toDouble() / maxOf(p.width, p.height)
        if (k >= 1) return whole
        val f = PhotoGeometry.frame(p.width, p.height, e)
        val seen = maxOf(f.cw, f.ch) / PhotoGeometry.cover(f.fw, f.fh, e.clamped().straighten.toDouble())
        if (seen * k < minOf(side.toDouble(), seen)) return whole
        val plan = PhotoGeometry.plan(p.width, p.height, PhotoEdit(), PROXY_SIDE)
        val size = plan.width to plan.height
        if (PhotoEngine.size(proxy(p.id)) == size || PhotoEngine.render(original(p), plan, 0.95f, proxy(p.id)) == null) return proxy(p.id) to size
        return whole
    }

    /** Dibuja la miniatura de esta edición y quita las anteriores. Un proyecto ya borrado no vuelve a tener carpeta. */
    fun renderThumb(p: PhotoProject): String? {
        if (!AppDisk.exists(original(p))) return "Falta la copia de la foto"
        renderSmall(p, p.history.current, THUMB_SIDE, 0.8f, thumb(p))?.let { return it }
        AppDisk.list(dir(p.id)).filter { it.path.substringAfterLast('/').startsWith(THUMB) && it.path.substringAfterLast('/') != thumb(p).substringAfterLast('/') }.forEach { AppDisk.delete(it.path) }
        return null
    }

    /** La miniatura de esta edición, hecha ahora si falta; null si no se puede (nunca la de otra edición). */
    fun thumbBytes(p: PhotoProject): ByteArray? {
        if (!AppDisk.exists(thumb(p)) && renderThumb(p) != null) return null
        return bytesOf(thumb(p))
    }

    /** Un JPEG pequeño entero (vistas y miniaturas; nunca la foto original). */
    fun bytesOf(path: String): ByteArray? = AppDisk.size(path)?.takeIf { it in 1..MAX_READ }?.let { AppDisk.read(path, 0, it.toInt()) }

    /** Comprueba que la copia de trabajo sigue igual que al importarla. */
    fun intact(p: PhotoProject): Boolean = hashOf(original(p)) == p.hash
}

/** Tamaños de exportación: el lado mayor en píxeles (0 = el de la foto). */
enum class ExportSize(val label: String, val side: Int) { FULL("Original", 0), LARGE("Grande · 2048", 2048), SMALL("Para enviar · 1080", 1080) }

enum class ExportQuality(val label: String, val q: Float) { HIGH("Alta", 0.92f), MEDIUM("Media", 0.8f) }

/** [note]: algo que hay que saber del resultado aunque haya salido bien. [more]: los demás archivos si son varios (mismas carpeta y medidas); [pages]: páginas que lleva entre todos. [what]: cómo se cuentan los archivos que se digan, si no son varias páginas iguales. */
data class ExportResult(val path: String?, val width: Int, val height: Int, val bytes: Long, val error: String?, val note: String? = null, val more: List<String> = emptyList(), val pages: Int = 1, val what: ((List<String>) -> String)? = null) {
    val paths: List<String> get() = listOfNotNull(path) + more
}

object PhotoExport {
    const val CANCELLED = "Exportación cancelada."

    /** Quita un archivo temporal y su carpeta, solo si es una de las propias (en iOS, borrar una carpeta borra lo de dentro). */
    fun discard(path: String) {
        AppDisk.delete(path)
        val dir = path.substringBeforeLast('/')
        if (dir.substringAfterLast('/').startsWith(SharedTemp.folderPrefix)) AppDisk.delete(dir)
    }

    /** Megapíxeles × 4 bytes × 2 de margen: lo que hace falta libre para dibujar y escribir con seguridad. */
    fun neededBytes(w: Int, h: Int): Long = w.toLong() * h * 4 * 2

    /**
     * Dibuja el resultado a un archivo nuevo en la carpeta temporal (el original y el proyecto no se tocan). Fuera del hilo principal.
     * [cancelled] se mira antes y después de dibujar: si se cancela, el archivo se borra y no se entrega. Va en una carpeta propia de
     * las que [SharedTemp] quita al abrir la app: iOS no avisa de cuándo ha terminado de usarla quien la recibe.
     */
    suspend fun render(p: PhotoProject, size: ExportSize, quality: ExportQuality, cancelled: () -> Boolean = { false }, now: Long = Store.now()): ExportResult =
        PhotoRenders.one {
            val plan = PhotoGeometry.plan(p.width, p.height, p.history.current, size.side)
            val free = AppDisk.space()?.free
            if (free != null && free < neededBytes(plan.width, plan.height)) return@one ExportResult(null, plan.width, plan.height, 0, "No hay espacio libre suficiente. El proyecto no ha cambiado: libera espacio y vuelve a intentarlo.")
            val stop = { cancelled() || !isActive }
            if (stop()) return@one ExportResult(null, plan.width, plan.height, 0, CANCELLED)
            // La copia de trabajo tiene que ser la que se importó: con otra, el recorte y el giro saldrían mal sin avisar.
            val hash = PhotoProjects.hashOf(PhotoProjects.original(p))
            if (hash != p.hash) return@one ExportResult(null, plan.width, plan.height, 0, if (hash == null) "No se puede leer la copia de la foto ahora. Vuelve a intentarlo." else "La copia de la foto ha cambiado desde que se importó y no se exporta. Tus ajustes siguen guardados.")
            val out = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "foto-$now/AllThis-${p.name.filter { it.isLetterOrDigit() }.take(30).ifBlank { "foto" }}-$now.${if (p.history.current.clears) "png" else "jpg"}"
            val err = PhotoEngine.render(PhotoProjects.original(p), plan, quality.q, out)
            if (stop()) { discard(out); return@one ExportResult(null, plan.width, plan.height, 0, CANCELLED) }
            if (err != null) { discard(out); return@one ExportResult(null, plan.width, plan.height, 0, "$err El proyecto no ha cambiado; puedes reintentarlo.") }
            // Comprobar el resultado: existe, no está vacío y tiene el tamaño pedido.
            val bytes = AppDisk.size(out) ?: 0
            val dims = PhotoEngine.size(out)
            if (bytes <= 0 || dims == null || dims != plan.width to plan.height) {
                discard(out)
                return@one ExportResult(null, plan.width, plan.height, 0, "El archivo exportado no ha salido bien. El proyecto no ha cambiado; puedes reintentarlo.")
            }
            ExportResult(out, plan.width, plan.height, bytes, null)
        }
}
