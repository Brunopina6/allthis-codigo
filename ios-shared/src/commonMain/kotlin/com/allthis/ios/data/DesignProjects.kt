package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Un diseño guardado: su historial entero (lo que se ve es uno de sus pasos). [version] va siempre escrita. */
@Serializable
data class DesignProject(val id: String, val name: String, val createdAt: Long, val updatedAt: Long, val history: DesignHistory, val version: Int) {
    val pages: List<DesignPage> get() = history.pages
    /** La primera, que es la que lo representa en la lista. */
    val page: DesignPage get() = pages.first()
}

data class DesignEntry(val id: String, val project: DesignProject?, val problem: String?)

/** Una imagen ya copiada a la carpeta de un diseño. [cut]: qué parte se ve, si está recortada ([PhotoCuts]). */
@Serializable
data class DesignImage(val file: String, val width: Int, val height: Int, val cut: String? = null) {
    /** La misma foto entera y recortada son dos dibujos distintos. */
    val key: String get() = if (cut == null) file else "$file|$cut"
}

/**
 * Diseños en Documentos/disenos/<id>/: `proyecto.json` (guardado atómico) y `img-….<ext>`, copias exactas de las fotos añadidas. Mismas
 * garantías que [PhotoProjects]: uno que no se puede leer se enseña como dañado, nunca se toma por vacío ni se sobrescribe. Una imagen
 * que ya no se usa se queda en la carpeta hasta borrar el diseño: así deshacer siempre la encuentra.
 */
object DesignProjects {
    const val DIR = "disenos"
    const val FILE = "proyecto.json"
    /** 2 (D2): letras, degradados, separación y grupos. 3 (D3): huecos y encuadre de fotos y textos que encajan. 4 (D4): varias páginas. 5 (D5): letras propias. 6: dibujos, efectos, formas nuevas y fondos con motivo. 7: texto en curva. 8: lo que dura y cómo entra cada página en el vídeo. Los anteriores se abren igual. */
    const val VERSION = 8
    /** Un PNG o un WebP se abren enteros (para conservar la transparencia): 16 MP son 64 MB. Los demás formatos se abren ya reducidos. */
    const val MAX_ALPHA_PIXELS = 16_000_000L
    // Sin los valores por defecto: con 100 pasos de historial, el archivo ocupa la tercera parte. Cambiar un valor por defecto en
    // Design.kt cambiaría los diseños guardados: hace falta subir [VERSION].
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun root() = AppDisk.documents() + "/" + DIR
    fun dir(id: String) = root() + "/" + id
    fun path(id: String, file: String) = dir(id) + "/" + file
    private fun projectFile(id: String) = dir(id) + "/" + FILE
    private fun safeId(id: String) = id.startsWith("d") && id.all { it.isLetterOrDigit() || it == '-' }
    internal fun safeFile(f: String) = f.startsWith("img-") && f.substringAfterLast('.') in PhotoFormats.extensions && f.substringBeforeLast('.').all { it.isLetterOrDigit() || it == '-' }

    fun exists(id: String) = safeId(id) && AppDisk.exists(projectFile(id))

    fun create(name: String, width: Int, height: Int, now: Long = Store.now()): Result<DesignProject> = create(name, listOf(DesignPage(width, height)), now)

    fun create(name: String, page: DesignPage, now: Long = Store.now()): Result<DesignProject> = create(name, listOf(page), now)

    /** Empieza con [pages] (una plantilla). Es el primer paso: deshacer no las quita. */
    fun create(name: String, pages: List<DesignPage>, now: Long = Store.now()): Result<DesignProject> {
        pages.firstNotNullOfOrNull { Designs.sizeProblem(it.width, it.height) }?.let { return Result.failure(IllegalArgumentException(it)) }
        val p = fresh(name, pages, now)
        // Si no llega a escribirse, las letras ya copiadas no pueden quedar como un diseño que no se abre.
        return write(p).map { p }.onFailure { delete(p.id) }
    }

    /**
     * Empieza con [pages] y con la foto [tempPath] ya en su hueco. La foto va primero a una carpeta que la lista no mira y el proyecto se escribe
     * una sola vez, al final: nadie puede abrirlo ni cambiarlo a medio hacer. Fuera del hilo principal.
     */
    fun createWith(name: String, pages: List<DesignPage>, tempPath: String, now: Long = Store.now()): Result<DesignProject> {
        fun no(t: String) = Result.failure<DesignProject>(IllegalStateException(t))
        pages.firstNotNullOfOrNull { Designs.sizeProblem(it.width, it.height) }?.let { return no(it) }
        val (n, spot) = pages.hole() ?: return no("Esa plantilla no tiene sitio para una foto.")
        cleanHalf()
        val img = bring(HALF, tempPath).getOrElse { return Result.failure(it) }
        val p = fresh(name, pages.mapIndexed { m, q -> if (m == n) q.edit(spot.id) { it.with(img) } else q }, now)
        if (AppDisk.move(path(HALF, img.file), path(p.id, img.file)) && write(p).isSuccess) return Result.success(p)
        cleanHalf(); delete(p.id)
        return no("No se ha podido guardar el diseño (¿falta espacio?). La foto no ha cambiado.")
    }

    /**
     * Un diseño con las fotos [temps] repartidas según [look], y por qué no ha entrado cada una de las que faltan. Como [createWith]: se escribe una sola vez,
     * al final. Fuera del hilo principal.
     */
    fun collage(name: String, size: DesignSize, temps: List<String>, look: CollageLook = CollageLook(), now: Long = Store.now()): Result<Pair<DesignProject, List<String>>> {
        cleanHalf()
        val (got, bad) = temps.map { bring(HALF, it) }.partition { it.isSuccess }; val why = bad.map { it.exceptionOrNull()?.message ?: "No se puede leer esa imagen." }
        if (got.isEmpty()) return Result.failure(NoneFit(why))
        val photos = got.map { it.getOrThrow() }; val blank = DesignPage(size.width, size.height)
        val p = fresh(name, listOf(photos.fold(blank) { q, i -> q.plus(Designs.image(q, i.file, i.width, i.height)) }.spread(look)), now)
        if (photos.all { AppDisk.move(path(HALF, it.file), path(p.id, it.file)) } && write(p).isSuccess) return Result.success(p to why)
        cleanHalf(); delete(p.id)
        return Result.failure(IllegalStateException("No se ha podido guardar el collage (¿falta espacio?). Tus fotos no han cambiado."))
    }

    /** Ninguna foto ha servido. [why]: el motivo de cada una. */
    class NoneFit(val why: List<String>) : IllegalStateException(lostPhotos(why) ?: "No hay fotos.")

    /** Donde se junta lo que hace falta antes de escribir un diseño. */
    private const val HALF = "copia-a-medias"
    private fun cleanHalf() = AppDisk.list(dir(HALF)).forEach { AppDisk.delete(it.path) }

    private fun fresh(name: String, pages: List<DesignPage>, now: Long) = DesignProject("d$now-" + (1000..9999).random(), cleanName(name), now, now, DesignHistory(pages, steps = if (pages.size == 1) emptyList() else listOf(DesignStep(pages.indices.toList()))), VERSION)

    fun cleanName(name: String) = Designs.cut(name.trim(), 60).ifBlank { "Diseño" }

    private fun write(p: DesignProject): Result<Unit> =
        if (DesignLetters.settle(dir(p.id), p.pages, p.history.states) && AppDisk.writeText(projectFile(p.id), json.encodeToString(DesignProject.serializer(), p.copy(version = VERSION)))) Result.success(Unit)
        else Result.failure(IllegalStateException("No se pudo guardar (¿falta espacio?). Los cambios siguen aquí; vuelve a intentarlo."))

    /** Guardado atómico. No vuelve a crear un diseño que ya se borró. */
    fun save(p: DesignProject): Result<Unit> = when {
        !safeId(p.id) -> Result.failure(IllegalArgumentException("Diseño no válido"))
        !AppDisk.exists(projectFile(p.id)) -> Result.failure(IllegalStateException("Este diseño ya no está en el iPhone: no se puede guardar."))
        else -> write(p)
    }

    fun load(id: String): DesignEntry {
        if (!safeId(id)) return DesignEntry(id, null, "Nombre de diseño no válido")
        val text = AppDisk.readText(projectFile(id)) ?: return DesignEntry(id, null, "No se puede leer el diseño ahora")
        val p = runCatching { json.decodeFromString(DesignProject.serializer(), text) }.getOrNull() ?: return DesignEntry(id, null, if ((versionOf(text) ?: 0) > VERSION) NEWER else DAMAGED)
        if (p.id != id) return DesignEntry(id, null, "El diseño no coincide con su carpeta")
        // Uno de una versión posterior puede llevar cosas que aquí se perderían al guardar.
        if (p.version > VERSION) return DesignEntry(id, null, NEWER)
        val h = sane(p.history) ?: return DesignEntry(id, null, DAMAGED)
        DesignLetters.saw(dir(id), DesignLetters.used(h.states))
        return DesignEntry(id, p.copy(history = h), null)
    }

    private const val NEWER = "Este diseño se hizo con una versión más nueva de AllThis; no se ha tocado"
    /** Uno más nuevo puede llevar valores que aquí no se entienden: no es que esté dañado. */
    private fun versionOf(text: String): Int? = runCatching { json.parseToJsonElement(text).jsonObject["version"]?.jsonPrimitive?.intOrNull }.getOrNull()
    private const val DAMAGED = "El archivo del diseño está dañado; no se ha tocado"

    private fun sane(h: DesignHistory): DesignHistory? {
        if (h.states.isEmpty() || h.index !in 0 until h.size) return null
        // Cada paso lleva páginas que existen y con números distintos: por ellos se sabe cuál es cuál.
        if (h.steps.any { s -> s.at !in s.pages.indices || s.pages.any { it !in h.states.indices } || s.pages.map { h.states[it].pid }.let { it.toSet().size != it.size } }) return null
        val pages = h.states.map { p ->
            if (Designs.sizeProblem(p.width, p.height) != null || p.items.map { it.id }.let { ids -> ids.toSet().size != ids.size }) return null
            if (p.items.any { i -> i.kind == DesignKind.IMAGE && !i.empty && (!safeFile(i.file!!) || i.fileW <= 0 || i.fileH <= 0 || i.cut?.let(PhotoCuts::safe) == false || i.mend?.safe == false) }) return null
            if (p.items.any { it.own?.safe == false }) return null
            p.copy(items = p.items.map(Designs::sane), time = p.time?.coerceIn(DesignMovie.LEAST, DesignMovie.MOST), pass = p.pass?.clamped(), collage = p.collage?.sane())
        }
        return h.copy(states = pages)
    }

    /** Cambios que no se pudieron guardar y cuya pantalla se cerró sin preguntar. Solo en memoria e hilo de la interfaz. */
    private val unsaved = mutableMapOf<String, DesignProject>()
    fun keepUnsaved(p: DesignProject) { unsaved[p.id] = p }
    fun dropUnsaved(id: String) { unsaved.remove(id) }
    internal fun waiting(): List<DesignProject> = unsaved.values.toList()

    /** Abre [id] con lo que quedara sin guardar. El segundo valor dice por qué sigue sin poderse guardar. */
    fun open(id: String): Pair<DesignEntry, String?> {
        val p = unsaved[id] ?: return load(id) to null
        val err = save(p).exceptionOrNull()?.message
        if (err == null) dropUnsaved(id)
        return DesignEntry(id, p, null) to err
    }

    /** Copia exacta de la foto [tempPath] a la carpeta del diseño. Fuera del hilo principal. */
    fun addImage(id: String, tempPath: String): Result<DesignImage> {
        if (!safeId(id) || !AppDisk.exists(projectFile(id))) return Result.failure(IllegalStateException("Este diseño ya no está en el iPhone."))
        return bring(id, tempPath)
    }

    /** Una copia propia del logo [l] para el diseño [id]. Fuera del hilo principal. */
    fun addLogo(id: String, l: DesignImage): Result<DesignImage> {
        if (!safeId(id) || !AppDisk.exists(projectFile(id))) return Result.failure(IllegalStateException("Este diseño ya no está en el iPhone."))
        val file = freshFile(l.file.substringAfterLast('.'))
        return if (AppDisk.copy(path(DesignKit.ID, l.file), path(id, file))) Result.success(l.copy(file = file)) else Result.failure(IllegalStateException("No se ha podido copiar el logo (¿falta espacio?)."))
    }

    /** Una copia propia del recorte [c]. Fuera del hilo principal. */
    internal fun addCut(id: String, c: CutClip.Clip): Result<DesignImage> = if (!safeId(id) || !AppDisk.exists(projectFile(id))) Result.failure(IllegalStateException("Este diseño ya no está en el iPhone.")) else CutClip.bring(c, dir(id), freshFile(c.item.file!!.substringAfterLast('.')), MAX_ALPHA_PIXELS)

    private fun freshFile(ext: String) = "img-${Store.now()}-${(1000..9999).random()}.$ext"

    /** Lleva la foto [tempPath] a la carpeta [folder], con los topes de tamaño. */
    internal fun bring(folder: String, tempPath: String): Result<DesignImage> {
        fun no(t: String) = Result.failure<DesignImage>(IllegalStateException(t))
        val (w, h) = PhotoEngine.size(tempPath) ?: return no("No se puede leer esa imagen.")
        val ext = tempPath.substringAfterLast('.').lowercase().takeIf { it in PhotoFormats.extensions } ?: "jpg"
        val max = if (opensWhole(ext)) MAX_ALPHA_PIXELS else PhotoProjects.MAX_PIXELS
        if (w.toLong() * h > max) return no("Es demasiado grande (${w}×$h). Por ahora, hasta ${max / 1_000_000} megapíxeles en ${PhotoFormats.label(ext)}.")
        val file = freshFile(ext)
        return if (AppDisk.move(tempPath, path(folder, file))) Result.success(DesignImage(file, w, h)) else no("No hay sitio para copiar la foto.")
    }

    /** Formatos con transparencia que se abren enteros, sin pasar por JPEG. */
    fun opensWhole(file: String) = file.substringAfterLast('.') in setOf("png", "webp")

    /** Pone una imagen en un diseño cuyo editor ya no está abierto. Devuelve el motivo si no se ha podido. */
    fun placeImage(id: String, img: DesignImage, into: DesignSpot? = null): String? {
        val e = open(id).first
        val p = e.project ?: return e.problem
        val next = p.copy(history = p.history.photo(img, into).first, updatedAt = Store.now())
        val err = save(next).exceptionOrNull()?.message
        if (err != null && AppDisk.exists(projectFile(id))) keepUnsaved(next)
        return err
    }

    /** Otro diseño igual, con sus propias copias de las fotos, o con [pages] (el mismo en otra medida). Empieza sin historial. Fuera del hilo principal. */
    fun duplicate(p: DesignProject, now: Long = Store.now(), pages: List<DesignPage> = p.pages, what: String = "copia"): Result<DesignProject> {
        // Primero las fotos, en una carpeta que la lista no mira; el proyecto se escribe al final. Si la app se cierra a mitad, no queda
        // un diseño al que le faltan fotos.
        val half = dir(HALF)
        cleanHalf()
        val copy = fresh(Designs.cut(p.name, 57 - what.length) + " ($what)", pages, now)
        val files = filesOf(pages)
        val ok = files.all { AppDisk.copy(path(p.id, it), "$half/$it") } && files.all { AppDisk.move("$half/$it", path(copy.id, it)) } && write(copy).isSuccess
        if (ok) return Result.success(copy)
        cleanHalf(); delete(copy.id)
        return Result.failure(IllegalStateException("No se ha podido copiar el diseño: falta espacio o una de sus fotos no se puede leer. El original no ha cambiado."))
    }

    /** Quita lo que quedara de unos retoques a medias (iOS cerró AllThis) y ningún paso de [p], que acaba de leerse y está guardado, usa. */
    fun dropMends(p: DesignProject) { if (!safeId(p.id) || waiting().any { it.id == p.id }) return; val used = filesOf(p.history.states).toSet()
        AppDisk.list(dir(p.id)).map { it.path.replace('\\', '/').substringAfterLast('/') }.filter { (PhotoMends.safe(it) || ZonePhoto(it, 1, 1).safe) && it !in used && !PhotoMends.held(it) }.forEach { AppDisk.delete(path(p.id, it)) } }

    /** Los nombres de archivo que puede llevar un diseño en su carpeta. */
    internal fun ours(f: String) = safeFile(f) || PhotoCuts.safe(f) || DesignLetters.safeFile(f) || PhotoMends.safe(f) || /* Los rellenos de una foto retocada. */ ZonePhoto(f, 1, 1).safe
    /** [p] como está ahora, para un archivo `.alledit`. */
    internal fun pack(p: DesignProject): ProjectFile.Pack { val c = fresh(p.name, p.pages, p.updatedAt)
        val text = json.encodeToString(DesignProject.serializer(), c)
        return ProjectFile.Pack(StudioKind.DESIGN, p.name, dir(p.id), text, VERSION, filesOf(p.pages), DesignLetters.used(p.pages)) { stop -> vet(text, dir(p.id), stop) } }
    private fun filesOf(pages: List<DesignPage>) = pages.flatMap { it.items }.flatMap { it.files }.distinct()
    /** El diseño que dice [text], con sus archivos en [from], si se puede abrir. Puede venir de fuera: nada se da por bueno. */
    private fun vet(text: String, from: String, stop: () -> Boolean): Pair<String, List<DesignPage>> {
        val was = json.decodeFromString(DesignProject.serializer(), text); val all = was.history.states; ProjectFile.vet(all)
        val pages = sane(was.history)?.pages.orEmpty(); ProjectFile.sure(was.version <= VERSION && pages.size in 1..DesignHistory.MAX_PAGES)
        ProjectFile.sure(filesOf(pages).all { ours(it) && AppDisk.exists("$from/$it") })
        fun most(f: String) = if (opensWhole(f)) MAX_ALPHA_PIXELS else PhotoProjects.MAX_PIXELS
        ProjectFile.fit(pages.flatMap { it.items }.mapNotNull { i -> i.file?.let { ProjectFile.Pic("$from/$it", i.fileW, i.fileH, most(it)) } } + PhotoMends.pics(from, pages, ::most), stop)
        return was.name to pages
    }
    /** Un diseño nuevo con el texto [text] de un `.alledit`, cuyos archivos esperan en [half]. */
    internal fun unpack(text: String, half: String, letters: Map<String, DesignFace>, now: Long, stop: () -> Boolean): DesignProject {
        val (name, pages) = vet(text, half, stop); val c = fresh(name, with(ProjectFile) { pages.map { it.lettered(letters) } }, now)
        ProjectFile.settle(half, dir(c.id), filesOf(c.pages), letters.values, { write(c).isSuccess }, { load(c.id).problem }) { delete(c.id) }
        return c
    }

    fun rename(id: String, name: String): String? {
        val e = open(id).first
        return save((e.project ?: return e.problem).copy(name = cleanName(name))).exceptionOrNull()?.message
    }

    fun list(): List<DesignEntry> = AppDisk.list(root()).map { it.path.removePrefix(root() + "/") }.filter { !it.substringAfterLast('/').startsWith("letra-") }.map { it.substringBefore('/') }.distinct().filter(::safeId).map { load(it) }
        .sortedByDescending { it.project?.updatedAt ?: 0L }

    /** Borra el diseño y las copias de sus imágenes. La fototeca no se toca. */
    fun delete(id: String): Boolean {
        if (!safeId(id)) return false
        AppDisk.list(dir(id)).forEach { AppDisk.delete(it.path) }
        AppDisk.delete(dir(id)); DesignLetters.erased()
        return AppDisk.list(dir(id)).isEmpty()
    }
}
