package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Fotomontaje: clonar y borrar en una foto puesta encima (en un diseño, en otra foto o en un vídeo). Lo que se ve es una copia ya retocada, del
// mismo tamaño, así que el recorte, el encuadre, la luz y la exportación no cambian. La foto original y lo pintado se guardan al lado.

/** Los retoques de una foto puesta encima. [file]: la foto sin retocar. [plan]: lo que se pintó ([MendPlan]). [patches]: los trozos rellenados. Todo, en la carpeta del proyecto. */
@Serializable
data class ItemMend(val file: String, val plan: String, val patches: List<String> = emptyList()) {
    val files: List<String> get() = listOf(file, plan) + patches
    internal val safe: Boolean get() = (ZonePhoto(file, 1, 1).safe || DesignProjects.safeFile(file)) && PhotoMends.safe(plan) && patches.size <= PhotoClone.LIMIT && patches.all { ZonePhoto(it, 1, 1).safe }
}

/** Lo pintado sobre una foto de [w] × [h]. Va en su archivo: dentro del proyecto se repetiría en cada paso del historial. */
@Serializable
data class MendPlan(val w: Int, val h: Int, val clones: List<PhotoClone>)

/** Todos los archivos de una foto puesta encima: la que se ve, su recorte y lo de sus retoques. */
val DesignItem.files: List<String> get() = listOfNotNull(file, cut) + mend?.files.orEmpty()
/** La foto sin retocar: dos con la misma son la misma foto. */
val DesignItem.photoFile: String? get() = mend?.file ?: file
/** Con la copia retocada [file], o con la original si [m] es null. Mide lo mismo: no cambia nada más. */
fun DesignItem.mended(file: String, m: ItemMend?) = copy(file = file, mend = m)

object PhotoMends {
    private const val PREFIX = "retoque-"
    private const val EXT = ".txt"
    private const val MOST = 8_000_000L
    private val json = Json { ignoreUnknownKeys = true }
    fun safe(f: String) = f.startsWith(PREFIX) && f.endsWith(EXT) && f.removeSuffix(EXT).all { it.isLetterOrDigit() || it == '-' }

    /** Lo escrito desde que se abrió AllThis: mientras se retoca, aún no está en ningún paso guardado y no sobra. */
    private val recent = MutableStateFlow(emptySet<String>())
    fun using(f: String) = recent.update { it + f }
    fun held(f: String) = f in recent.value

    /** La foto sin retocar de [i], de la carpeta [folder], como si fuera un proyecto: los pinceles y el relleno son los mismos. */
    internal fun project(id: String, folder: String, i: DesignItem): PhotoProject { val f = i.photoFile!!
        return PhotoProject(PREFIX + id + "-" + f.substringBeforeLast('.'), "", i.fileW, i.fileH, "", 0, 0, file = f, home = folder) }

    private fun stamp() = "${Store.now()}-${(1000..9999).random()}"
    internal fun planName() = PREFIX + stamp() + EXT
    /** El nombre de la copia retocada de [f]: con el mismo principio, que dice de qué proyecto es. */
    internal fun copyName(f: String) = (if (f.startsWith(ZonePhoto.PREFIX)) ZonePhoto.PREFIX else "img-") + stamp() + if (f.endsWith(".png")) ".png" else ".jpg"

    /** Lo pintado en [i]. Null si no está, no se entiende o no es de esa foto. */
    internal fun read(folder: String, i: DesignItem): List<PhotoClone>? { val m = i.mend ?: return emptyList(); val path = folder + "/" + m.plan
        if (!m.safe || (AppDisk.size(path) ?: Long.MAX_VALUE) > MOST) return null
        val p = AppDisk.readText(path)?.let { t -> runCatching { json.decodeFromString(MendPlan.serializer(), t) }.getOrNull() } ?: return null
        if (p.w != i.fileW || p.h != i.fileH || p.clones.size > PhotoClone.LIMIT || p.clones.any { it.patch?.let { a -> !a.safe || a.file !in m.patches } == true }) return null
        return p.clones.map { it.clamped() } }

    /** Escribe lo pintado y la copia retocada, desde la original. Devuelve por qué no se ha podido. Dentro de [PhotoRenders.one]. */
    internal fun bake(p: PhotoProject, clones: List<PhotoClone>, plan: String, out: String): String? { val dir = PhotoProjects.folder(p)
        fun no(why: String): String { AppDisk.delete("$dir/$plan"); AppDisk.delete("$dir/$out"); return why }
        val text = json.encodeToString(MendPlan.serializer(), MendPlan(p.width, p.height, clones)); if (text.length > MOST) return CROWDED
        if (!AppDisk.writeText("$dir/$plan", text)) return no(NO_ROOM)
        val e = PhotoEdit(clones = clones)
        val bad = try { PhotoEngine.render(PhotoProjects.original(p), PhotoProjects.sourced(p, PhotoGeometry.plan(p.width, p.height, e)), 0.95f, "$dir/$out") } catch (_: Exception) { NO_ROOM }
        return if (bad == null && PhotoEngine.size("$dir/$out") == p.width to p.height) null else no(NO_ROOM) }
    private const val CROWDED = "Hay demasiados trazos para guardarlos. Deshaz alguno."
    internal const val NO_ROOM = "No se han podido guardar los retoques (¿falta espacio?). Siguen aquí: puedes reintentarlo."

    /** Las fotos de los retoques de [pages], con sus archivos en [from], para comprobarlas. Falla si algo de lo pintado no se entiende. */
    internal fun pics(from: String, pages: List<DesignPage>, most: (String) -> Long): List<ProjectFile.Pic> = pages.flatMap { it.items }.filter { it.mend != null }.distinctBy { it.mend }.flatMap { i ->
        val l = read(from, i); ProjectFile.sure(l != null); val f = i.photoFile!!
        listOf(ProjectFile.Pic("$from/$f", i.fileW, i.fileH, most(f))) + l!!.mapNotNull { c -> c.patch?.let { ProjectFile.Pic("$from/${it.file}", it.fileW, it.fileH, PhotoProjects.MAX_PIXELS) } } }
}
