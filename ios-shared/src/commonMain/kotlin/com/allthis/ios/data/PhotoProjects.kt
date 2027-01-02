package com.allthis.ios.data

import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.intOrNull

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
    /** La carpeta de [file], si no es la de un proyecto de foto: la de una foto puesta encima ([PhotoMends]). */
    @kotlinx.serialization.Transient val home: String? = null,
) {
    /** La versión más antigua que entiende todo lo que lleva. */
    val needs get() = if (history.states.any { e -> e.clones.isNotEmpty() || e.fx.fresh || e.zones.any { it.photo?.posed == true } || e.layers?.items.orEmpty().any { it.fresh } }) 5 else if (history.states.any { e -> e.layers?.items.orEmpty().any { it.file != null || it.own != null } }) 4 else if (history.states.any { it.layers != null }) 3 else if (history.states.any { it.fx != PhotoFx() || it.filter != null && it.filter !in PhotoFilters.first }) 2 else 1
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
    /** 2: luces, texturas, grano, marcos y los filtros de la segunda tanda. 3: textos, dibujos y formas encima. 4: también fotos y letras propias. Solo se escribe la que la foto necesita. */
    const val VERSION = 5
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
    internal fun folder(p: PhotoProject) = p.home ?: dir(p.id)
    fun original(p: PhotoProject) = folder(p) + "/" + p.file
    /** Copia reducida solo para la vista previa y las miniaturas. Va en Caché: iOS puede quitarla y se rehace. Nunca se exporta de ella. */
    fun proxy(id: String) = AppDisk.caches() + "/editor-copia-" + id + ".jpg"
    /** La de un RAW con su revelado; al lado, cuál es. La de [proxy] es la del revelado de la cámara. */
    private fun developed(id: String, ext: String = "jpg") = AppDisk.caches() + "/editor-copia-" + id + "-raw." + ext
    /** La de una foto de zona. */
    private fun proxy(id: String, file: String) = AppDisk.caches() + "/editor-copia-" + id + "-" + file.substringBeforeLast('.') + ".jpg"
    private fun safeFile(f: String) = f.startsWith("original.") && f.removePrefix("original.").let { it in PhotoFormats.extensions || it in PhotoFormats.raws }
    /** La miniatura lleva en el nombre qué edición enseña: una hecha tarde no pasa por la última. */
    fun thumb(p: PhotoProject) = dir(p.id) + "/" + THUMB + p.updatedAt + ".jpg"

    private fun safeId(id: String) = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' }

    /** Se puede leer y no es demasiado grande: serviría para un proyecto. */
    fun fits(path: String): Boolean = PhotoEngine.size(path)?.let { (w, h) -> w.toLong() * h <= MAX_PIXELS } == true

    /** SHA-256 leyendo a trozos (nunca la foto entera en memoria). */
    fun hashOf(path: String): String? = Digests.fileSha256(path)

    /**
     * Crea un proyecto moviendo [tempPath] (la copia que entrega el selector) a su carpeta, sin tocar sus bytes. Las medidas
     * se miran sin descodificar la foto entera.
     * La foto de la fototeca no se toca nunca.
     */
    fun create(tempPath: String, name: String, now: Long = Store.now()): Result<PhotoProject> {
        val (w, h) = PhotoEngine.size(tempPath) ?: return Result.failure(IllegalStateException(if (PhotoFormats.isRaw(tempPath)) "Este iPhone no puede revelar ese RAW. Prueba con su versión JPEG o HEIC." else "No se puede leer esa imagen."))
        if (w.toLong() * h > MAX_PIXELS) return Result.failure(IllegalStateException("Es demasiado grande (${w}×$h). Por ahora, hasta ${MAX_PIXELS / 1_000_000} megapíxeles."))
        val id = "p$now-" + (1000..9999).random()
        val file = "original." + (PhotoFormats.ofFile(tempPath) ?: "jpg")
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
        val text = json.encodeToString(PhotoProject.serializer(), p.copy(version = p.needs))
        return if (DesignLetters.settle(dir(p.id), listOfNotNull(p.history.current.layers), p.history.pages) && AppDisk.writeText(dir(p.id) + "/" + FILE, text)) Result.success(Unit)
        else Result.failure(IllegalStateException("No se pudo guardar (¿falta espacio?). Los cambios siguen aquí; vuelve a intentarlo."))
    }

    private const val NEWER = "Se hizo con una versión más nueva de AllThis; no se ha tocado"
    /** La versión, aunque lleve un efecto que aquí no existe y no se pueda leer lo demás. */
    private fun versionOf(text: String): Int? = runCatching { json.parseToJsonElement(text).jsonObject["version"]?.jsonPrimitive?.intOrNull }.getOrNull()

    fun load(id: String): ProjectEntry {
        if (!safeId(id)) return ProjectEntry(id, null, "Nombre de proyecto no válido")
        val text = AppDisk.readText(dir(id) + "/" + FILE) ?: return ProjectEntry(id, null, "No se puede leer el proyecto ahora")
        val p = runCatching { json.decodeFromString(PhotoProject.serializer(), text) }.getOrNull()
            ?: return ProjectEntry(id, null, if ((versionOf(text) ?: 0) > VERSION) NEWER else "El archivo del proyecto está dañado; no se ha tocado")
        if (p.version > VERSION) return ProjectEntry(id, null, NEWER)
        if (p.id != id) return ProjectEntry(id, null, "El proyecto no coincide con su carpeta")
        if (!safeFile(p.file) || p.history.states.any { e -> e.zones.any { it.photo?.safe == false } || e.layers?.let(PhotoLayers::safe) == false }) return ProjectEntry(id, null, "El archivo del proyecto está dañado; no se ha tocado")
        DesignLetters.saw(dir(id), DesignLetters.used(p.history.pages))
        if (!AppDisk.exists(original(p))) return ProjectEntry(id, p.copy(history = p.history.sane()), "Falta la copia de la foto")
        return ProjectEntry(id, p.copy(history = p.history.sane()), null)
    }

    /** Cambios que no se pudieron guardar y cuya pantalla se cerró sin preguntar (bloqueo de la app, un enlace). Solo en memoria e hilo de la interfaz. */
    private val unsaved = mutableMapOf<String, PhotoProject>()
    fun keepUnsaved(p: PhotoProject) { unsaved[p.id] = p }
    internal fun waiting(): List<PhotoProject> = unsaved.values.toList()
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

    /** Cambia el nombre, con lo que quedara sin guardar; sigue en su sitio de la lista. Null si ha ido bien, o el motivo. En el hilo de la interfaz. */
    fun rename(id: String, name: String): String? {
        val (e, err) = open(id); (err ?: e.problem)?.let { return it }
        return save((e.project ?: return "No se puede leer el proyecto ahora").copy(name = Designs.cut(name.trim(), 60).ifBlank { "Foto" })).exceptionOrNull()?.message
    }

    /** Otro proyecto como está [p] ahora, sin los pasos anteriores ni sus exportaciones. */
    fun duplicate(p: PhotoProject, now: Long = Store.now(), space: DiskSpace? = AppDisk.space()): Result<PhotoProject> {
        if (!safeId(p.id)) return Result.failure(IllegalArgumentException("Proyecto no válido"))
        val e = p.history.current; val c = p.copy(id = "p$now-" + (1000..9999).random(), name = ProjectCopy.name(p.name), createdAt = now, updatedAt = now, history = EditHistory(listOf(e)), exports = emptyList())
        ProjectCopy.make(dir(p.id), dir(c.id), listOf(p.file) + c.history.photos, true, space) { save(c).isSuccess }?.let { return Result.failure(IllegalStateException(it)) }
        renderThumb(c); return Result.success(c)
    }

    /** Los nombres de archivo que puede llevar un proyecto en su carpeta. */
    internal fun ours(f: String) = safeFile(f) || ZonePhoto(f, 1, 1).safe || PhotoCuts.safe(f) || DesignLetters.safeFile(f) || PhotoMends.safe(f)
    /** [p] como está ahora, para un archivo `.alledit`. */
    internal fun pack(p: PhotoProject): ProjectFile.Pack { val e = p.history.current; val c = p.copy(history = EditHistory(listOf(e)), exports = emptyList())
        val text = json.encodeToString(PhotoProject.serializer(), c.copy(version = c.needs))
        return ProjectFile.Pack(StudioKind.PHOTO, p.name, dir(p.id), text, c.needs, listOf(p.file) + c.history.photos, DesignLetters.used(listOfNotNull(e.layers))) { stop -> vet(text, dir(p.id), stop) } }
    /** El proyecto que dice [text], con sus archivos en [from], si se puede abrir y dibujar. Puede venir de fuera: nada se da por bueno. */
    private fun vet(text: String, from: String, stop: () -> Boolean): PhotoProject {
        val was = json.decodeFromString(PhotoProject.serializer(), text); val e = was.history.sane().current; val pages = listOfNotNull(e.layers)
        ProjectFile.vet(pages); ProjectFile.sure(was.version <= VERSION && safeFile(was.file) && e.zones.all { it.photo?.safe != false } && e.clones.all { it.patch?.safe != false } && pages.all(PhotoLayers::safe))
        val files = (listOf(was.file) + EditHistory(listOf(e)).photos).distinct(); ProjectFile.sure(files.all { ours(it) && AppDisk.exists("$from/$it") })
        val (w, h) = ProjectFile.main("$from/${was.file}", was.width, was.height, MAX_PIXELS); ProjectFile.halt(stop); ProjectFile.sure(hashOf("$from/${was.file}") == was.hash)
        ProjectFile.fit(e.zones.mapNotNull { z -> z.photo?.let { ProjectFile.Pic("$from/${it.file}", it.w, it.h, MAX_PIXELS) } } + e.clones.mapNotNull { c -> c.patch?.let { ProjectFile.Pic("$from/${it.file}", it.fileW, it.fileH, MAX_PIXELS) } } + pages.flatMap { it.items }.mapNotNull { i -> i.file?.let { ProjectFile.Pic("$from/$it", i.fileW, i.fileH, MAX_PIXELS) } } + PhotoMends.pics(from, pages) { MAX_PIXELS }, stop)
        // Medidas imposibles: mejor aquí que al abrir el editor.
        val edit = e.clamped(); val plan = PhotoGeometry.plan(w, h, edit); ProjectFile.sure(plan.width > 0 && plan.height > 0 && plan.width.toLong() * plan.height <= MAX_PIXELS * 4)
        return was.copy(width = w, height = h, history = EditHistory(listOf(edit)))
    }
    /** Un proyecto nuevo con el texto [text] de un `.alledit`, cuyos archivos esperan en [half]. */
    internal fun unpack(text: String, half: String, letters: Map<String, DesignFace>, now: Long, stop: () -> Boolean): PhotoProject {
        val was = vet(text, half, stop); val e = was.history.current
        val c = was.copy(id = "p$now-" + (1000..9999).random(), name = Designs.cut(was.name.trim(), 60).ifBlank { "Foto" }, createdAt = now, updatedAt = now, history = EditHistory(listOf(e.copy(layers = with(ProjectFile) { e.layers?.lettered(letters) }))), exports = emptyList())
        ProjectFile.settle(half, dir(c.id), listOf(c.file) + c.history.photos, letters.values, { save(c).isSuccess }, { load(c.id).problem }) { delete(c.id) }
        renderThumb(c); return c
    }

    /** Proyectos, los últimos tocados primero. */
    fun list(): List<ProjectEntry> = AppDisk.list(root()).map { it.path.removePrefix(root() + "/").substringBefore('/') }.distinct().filter(::safeId).map { load(it) }
        .sortedByDescending { it.project?.updatedAt ?: 0L }

    /** Borra el proyecto de AllThis (la copia de trabajo y su historial). La foto de Fotos no se toca. */
    fun delete(id: String): Boolean {
        if (!safeId(id)) return false
        // Primero lo de dentro (una carpeta con archivos no se borra de golpe en todos los sistemas).
        AppDisk.list(dir(id)).forEach { AppDisk.delete(it.path); it.path.substringAfterLast('/').let { f -> if (f.startsWith(ZonePhoto.PREFIX)) AppDisk.delete(proxy(id, f)) } }
        AppDisk.delete(dir(id)); AppDisk.delete(proxy(id)); AppDisk.delete(developed(id)); AppDisk.delete(developed(id, "txt")); DesignLetters.erased()
        return AppDisk.list(dir(id)).isEmpty()
    }

    /**
     * Dibuja [e] en pequeño para la pantalla. Una foto grande se dibuja desde su copia reducida, que da el mismo resultado con mucho
     * menos trabajo; si el recorte pide más detalle del que tiene la copia, se vuelve al original.
     */
    fun renderSmall(p: PhotoProject, e: PhotoEdit, side: Int, quality: Float, out: String): String? {
        return drawn { val (path, size) = smallSource(p, e, side); PhotoEngine.render(path, sourced(p, PhotoGeometry.plan(size.first, size.second, e, side, maxOf(p.width, p.height)), small = true), quality, out) }
    }

    /** De dónde se busca; prepara la copia reducida si hace falta, así que va en el turno de los dibujos. */
    fun findSource(p: PhotoProject): String = smallSource(p, PhotoEdit(), PREVIEW_SIDE).first

    /** Lo que se encuentra solo en la foto entera, sin recortes ni giros. [path]: lo que dio [findSource]; aquí no se escribe nada. */
    fun findArea(path: String, person: Boolean): Pair<ZoneArea?, String?> =
        runCatching { PhotoFinder.find(path, person) }.getOrElse { null to "No se ha podido analizar la foto." }

    /** Lo mismo, con cada objeto por separado. [go]: falso cuando ya se ha cancelado. */
    fun findThings(path: String, go: () -> Boolean): Pair<PhotoThings?, String?> =
        runCatching { PhotoFinder.things(path, go) }.getOrElse { null to "No se ha podido analizar la foto." }.let { (t, why) -> t?.takeIf { it.areas.isNotEmpty() } to why }

    /** El trozo [w] del resultado sin reducir, tal como se exportará. */
    fun renderClose(p: PhotoProject, e: PhotoEdit, w: PhotoWindow, out: String): String? =
        drawn { PhotoEngine.render(original(p), sourced(p, PhotoGeometry.plan(p.width, p.height, e).window(w.x, w.y, w.w, w.h)), 0.95f, out) }

    /** Un fallo inesperado al dibujar se dice; no puede cerrar la app ni dejar un proyecto sin poder abrirse. */
    private inline fun drawn(draw: () -> String?): String? = try { draw() } catch (e: Exception) { "No se ha podido dibujar la foto." }

    fun path(id: String, file: String) = dir(id) + "/" + file
    private fun freshFile(ext: String) = ZonePhoto.PREFIX + Store.now() + "-" + (1000..9999).random() + "." + ext

    /** Un relleno recién calculado: [png] sobre ese trozo de la foto. Null si no cabe. */
    fun addPatch(id: String, png: ByteArray, w: Int, h: Int, x: Float, y: Float, width: Float, height: Float): PhotoPatch? {
        if (!safeId(id) || !AppDisk.exists(dir(id) + "/" + FILE)) return null
        return patchIn(dir(id), png, w, h, x, y, width, height)
    }
    /** Lo mismo en la carpeta [to], que existe. */
    internal fun patchIn(to: String, png: ByteArray, w: Int, h: Int, x: Float, y: Float, width: Float, height: Float): PhotoPatch? {
        val f = freshFile("png"); if (!AppDisk.writeBytes("$to/$f", png)) { AppDisk.delete("$to/$f"); return null }
        return PhotoPatch(f, w, h, x, y, width, height)
    }

    /** Una copia propia del logo [l] de «Mi estilo» para ponerlo en [id]. */
    fun addLogo(id: String, l: DesignImage): Result<ZonePhoto> {
        if (!safeId(id) || !AppDisk.exists(dir(id) + "/" + FILE)) return Result.failure(IllegalStateException("Este proyecto ya no está."))
        return logoTo(dir(id), l)
    }
    /** Una copia propia del recorte [c]. */
    internal fun addCut(id: String, c: CutClip.Clip): Result<ZonePhoto> = if (!safeId(id) || !AppDisk.exists(dir(id) + "/" + FILE)) Result.failure(IllegalStateException("Este proyecto ya no está.")) else cutTo(dir(id), c)
    /** [to]: la carpeta de un proyecto que existe, de foto o de vídeo. */
    internal fun cutTo(to: String, c: CutClip.Clip, whole: Long = MAX_PIXELS): Result<ZonePhoto> = CutClip.bring(c, to, freshFile(c.item.file!!.substringAfterLast('.')), whole).map { ZonePhoto(it.file, it.width, it.height) }
    /** [to]: la carpeta de un proyecto que existe, de foto o de vídeo. */
    internal fun logoTo(to: String, l: DesignImage): Result<ZonePhoto> {
        val file = freshFile(l.file.substringAfterLast('.'))
        return if (AppDisk.copy(DesignProjects.path(DesignKit.ID, l.file), "$to/$file")) Result.success(ZonePhoto(file, l.width, l.height)) else Result.failure(IllegalStateException("No se ha podido copiar el logo (¿falta espacio?)."))
    }

    /** Trae la foto [tempPath] a la carpeta de [id] para ponerla en una zona o como capa. */
    fun bringBack(id: String, tempPath: String): Result<ZonePhoto> {
        // Un proyecto ya borrado no vuelve a tener carpeta.
        if (!safeId(id) || !AppDisk.exists(dir(id) + "/" + FILE)) return Result.failure(IllegalStateException("Este proyecto ya no está."))
        return bringTo(dir(id), tempPath)
    }
    /** [to]: la carpeta de un proyecto que existe, de foto o de vídeo. */
    internal fun bringTo(to: String, tempPath: String, /** Lo más que puede medir una de las que se abren enteras. */ whole: Long = MAX_PIXELS): Result<ZonePhoto> {
        fun no(t: String) = Result.failure<ZonePhoto>(IllegalStateException(t))
        val (w, h) = PhotoEngine.size(tempPath) ?: return no("No se puede leer esa imagen.")
        val ext = tempPath.substringAfterLast('.').lowercase().takeIf { it in PhotoFormats.extensions } ?: "jpg"; val max = if (DesignProjects.opensWhole(ext)) whole else MAX_PIXELS
        if (w.toLong() * h > max) return no("Es demasiado grande (${w}×$h). Por ahora, hasta ${max / 1_000_000} megapíxeles" + if (max < MAX_PIXELS) " en ${PhotoFormats.label(ext)}." else ".")
        val file = freshFile(ext)
        return if (AppDisk.move(tempPath, "$to/$file")) Result.success(ZonePhoto(file, w, h)) else no("No hay sitio para copiar la foto.")
    }
    /**
     * Quita de la carpeta las fotos de zona que ningún paso de [saved], lo que acaba de guardarse o leerse, usa ya. Nunca durante una
     * exportación ni mientras llega una foto; lo que entonces se quede se quita la próxima vez.
     */
    fun dropUnused(id: String, saved: EditHistory) {
        if (!safeId(id) || PhotoExporter.busy || PhotoBacks.state.value.adding == id) return
        val used = saved.photos + unsaved[id]?.history?.photos.orEmpty()
        AppDisk.list(dir(id)).map { it.path.substringAfterLast('/') }.filter { (it.startsWith(ZonePhoto.PREFIX) || PhotoCuts.spare(it) || PhotoMends.safe(it)) && it !in used && !PhotoMends.held(it) }.forEach { AppDisk.delete(dir(id) + "/" + it); AppDisk.delete(proxy(id, it)) }
    }
    /** Una que no se ha llegado a poner. */
    fun dropBack(id: String, f: ZonePhoto) { if (safeId(id) && f.safe) AppDisk.delete(dir(id) + "/" + f.file) }

    /** Dice de dónde se lee cada foto de zona. En pequeño, de una copia reducida si le sobra detalle. */
    fun sourced(p: PhotoProject, plan: RenderPlan, small: Boolean = false): RenderPlan = if (plan.photos.isEmpty() && plan.clones == null) plan else plan.copy(clones = plan.clones?.inside(folder(p)), photos = plan.photos.map { u ->
        val f = u.photo; val path = dir(p.id) + "/" + f.file; val less = PhotoGeometry.plan(f.w, f.h, PhotoEdit(), PROXY_SIDE); val copy = proxy(p.id, f.file)
        if (small && less.width < f.w && u.scale * f.w <= less.width && (PhotoEngine.size(copy) == less.width to less.height || AppDisk.exists(path) && PhotoEngine.render(path, less, 0.95f, copy) == null)) u.copy(path = copy, srcW = less.width, srcH = less.height)
        else u.copy(path = path)
    })

    private fun smallSource(p: PhotoProject, e: PhotoEdit, side: Int): Pair<String, Pair<Int, Int>> {
        val whole = original(p) to (p.width to p.height); val raw = PhotoFormats.isRaw(p.file)
        // Un RAW siempre necesita su copia: revelarlo en cada dibujo tardaría, y al buscar en la foto no se sabe leer.
        val k = minOf(1.0, PROXY_SIDE.toDouble() / maxOf(p.width, p.height))
        if (k >= 1 && !raw) return whole
        val f = PhotoGeometry.frame(p.width, p.height, e)
        // Con perspectiva, donde más se amplía manda.
        val seen = maxOf(f.cw, f.ch) / if (e.clamped().tilted) PhotoGeometry.plan(p.width, p.height, e).sharpest else PhotoGeometry.cover(f.fw, f.fh, e.clamped().straighten.toDouble())
        if (seen * k < minOf(side.toDouble(), seen)) return whole
        val look = if (raw) e.raw.clamped() else RawLook(); val own = look != RawLook()
        val plan = PhotoGeometry.plan(p.width, p.height, PhotoEdit(raw = look), PROXY_SIDE)
        val size = plan.width to plan.height
        if (own) {
            val copy = developed(p.id); val which = developed(p.id, "txt")
            if (AppDisk.readText(which) == look.toString() && PhotoEngine.size(copy) == size) return copy to size
            // Primero se quita el nombre: si se corta a medias, no pasa por la que no es.
            AppDisk.delete(which); if (PhotoEngine.render(original(p), plan, 0.95f, copy) == null) { AppDisk.writeText(which, look.toString()); return copy to size }
            return whole
        }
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
     * las que [SharedTemp] quita al abrir la app: iOS no avisa de cuándo ha terminado de usarla quien la recibe. [ink]: quien dibuja las
     * capas; hay que llamar desde el hilo de la interfaz. Sin él, una foto con capas no se exporta.
     */
    suspend fun render(p: PhotoProject, size: ExportSize, quality: ExportQuality, cancelled: () -> Boolean = { false }, now: Long = Store.now(), ink: PhotoInk? = null): ExportResult {
        // Antes de cambiar de hilo: las letras se miden en el de la interfaz.
        val (layers, why) = p.history.current.layers?.let { l -> ink?.ready(p.id, l) ?: (null to PhotoLayers.NO_INK) } ?: (null to null)
        return PhotoRenders.one {
            val plan = PhotoProjects.sourced(p, PhotoGeometry.plan(p.width, p.height, p.history.current, size.side))
            val free = AppDisk.space()?.free
            if (free != null && free < neededBytes(plan.width, plan.height)) return@one ExportResult(null, plan.width, plan.height, 0, "No hay espacio libre suficiente. El proyecto no ha cambiado: libera espacio y vuelve a intentarlo.")
            // Nunca un archivo sin el texto o los dibujos que lleva la foto.
            if (p.history.current.layers != null && layers == null) return@one ExportResult(null, plan.width, plan.height, 0, why ?: PhotoLayers.NO_INK)
            val stop = { cancelled() || !isActive }
            if (stop()) return@one ExportResult(null, plan.width, plan.height, 0, CANCELLED)
            // La copia de trabajo tiene que ser la que se importó: con otra, el recorte y el giro saldrían mal sin avisar.
            val hash = PhotoProjects.hashOf(PhotoProjects.original(p))
            if (hash != p.hash) return@one ExportResult(null, plan.width, plan.height, 0, if (hash == null) "No se puede leer la copia de la foto ahora. Vuelve a intentarlo." else "La copia de la foto ha cambiado desde que se importó y no se exporta. Tus ajustes siguen guardados.")
            val out = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "foto-$now/AllThis-${p.name.filter { it.isLetterOrDigit() }.take(30).ifBlank { "foto" }}-$now.${if (p.history.current.clears) "png" else "jpg"}"
            val inked = layers?.invoke(InkArea(plan.width, plan.height))
            if (layers != null && inked == null) return@one ExportResult(null, plan.width, plan.height, 0, "No se puede leer una de las fotos puestas encima, y sin ella no se exporta. El proyecto no ha cambiado.")
            val err = PhotoEngine.render(PhotoProjects.original(p), plan.copy(ink = inked?.parts), quality.q, out)
            if (stop()) { discard(out); return@one ExportResult(null, plan.width, plan.height, 0, CANCELLED) }
            if (err != null) { discard(out); return@one ExportResult(null, plan.width, plan.height, 0, "$err El proyecto no ha cambiado; puedes reintentarlo.") }
            // Comprobar el resultado: existe, no está vacío y tiene el tamaño pedido.
            val bytes = AppDisk.size(out) ?: 0
            val dims = PhotoEngine.size(out)
            if (bytes <= 0 || dims == null || dims != plan.width to plan.height) {
                discard(out)
                return@one ExportResult(null, plan.width, plan.height, 0, "El archivo exportado no ha salido bien. El proyecto no ha cambiado; puedes reintentarlo.")
            }
            ExportResult(out, plan.width, plan.height, bytes, null, inked?.note)
        }
    }
}
