package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Fotomontaje, bloque M6: recortes y fotos guardados para usarlos en otros montajes.

/**
 * En Documentos/disenos/mis-recortes/: `guardados.json` y una copia propia de cada foto y de cada máscara. Se ponen como un recorte copiado ([CutClip]), pero estos no
 * caducan. Lo que no se puede leer no se toma por vacío ni se pisa. Al lado hay una muestra pequeña de cada uno: abrir las fotos enteras para enseñar la lista llenaría la memoria. Cada proyecto lleva su copia: quitar uno de aquí no cambia ninguno.
 */
internal object KeptCuts {
    /** Nombre de la carpeta. No es un número de diseño: la lista no lo enseña. */
    const val ID = "mis-recortes"
    const val MOST = 40
    private const val FILE = "guardados.json"
    private const val PROBLEM = "No se puede leer lo que tienes guardado ahora. No se ha borrado nada."

    /** [item]: con su aspecto; sus archivos son los de la carpeta de aquí. [from]: el archivo de donde salió, para no guardar dos veces lo mismo. */
    @Serializable data class Kept(val id: Long, val item: DesignItem, val from: String) {
        fun clip() = CutClip.Clip(item, id, DesignProjects.dir(ID))
        /** Es esta foto con este aspecto. El tamaño y el sitio no cuentan. */
        fun same(i: DesignItem) = from == i.file && CutClip.alike(item, i)
    }
    @Serializable private data class Book(val list: List<Kept> = emptyList())
    /** [list] null: aún no se ha leído. [saving]: la foto que se está guardando. [news]: lo que hay que decir, y de qué foto (null: de la lista). */
    data class State(val list: List<Kept>? = null, val problem: String? = null, val saving: String? = null, val news: Pair<String?, String>? = null, /** Lo que ocupa todo lo guardado. */ val bytes: Long = 0)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private fun path(f: String = FILE) = DesignProjects.path(ID, f)

    /** Todo pasa por la cola de las fotos: leer, guardar, quitar y poner nunca se cruzan. */
    fun look() { work.launch { PhotoRenders.one { show(read()) } } }
    private fun show(r: Result<List<Kept>>) { val bytes = AppDisk.list(DesignProjects.dir(ID)).sumOf { it.size }; _state.update { it.copy(list = r.getOrNull(), problem = r.exceptionOrNull()?.message, bytes = bytes) } }
    /** La muestra de [k]. Se hace la primera vez que se enseña; si falta, se vuelve a hacer. */
    fun mini(k: Kept) = path(small(k.id))
    private fun small(id: Long) = "mini-$id.png"
    fun hush() = _state.update { it.copy(news = null) }

    private fun read(): Result<List<Kept>> {
        fun no() = Result.failure<List<Kept>>(IllegalStateException(PROBLEM))
        if (!AppDisk.exists(path())) return Result.success(emptyList())
        val l = runCatching { AppDisk.readText(path())?.let { json.decodeFromString(Book.serializer(), it).list } }.getOrNull() ?: return no()
        // Un nombre de archivo raro no puede llevar a otra carpeta.
        if (l.any { k -> val i = k.item; i.kind != DesignKind.IMAGE || i.file?.let(DesignProjects::safeFile) != true || i.fileW <= 0 || i.fileH <= 0 || i.cut?.let(PhotoCuts::safe) == false } || l.map { it.id }.toSet().size != l.size) return no()
        return Result.success(l.map { it.copy(item = Designs.sane(it.item)) })
    }
    private fun write(l: List<Kept>) = AppDisk.writeText(path(), json.encodeToString(Book.serializer(), Book(l)))
    /** Quita las copias que ya no son de ninguno: de uno quitado o de un guardado que se cortó a medias. */
    private fun clean(l: List<Kept>) { val used = l.flatMap { listOfNotNull(it.item.file, it.item.cut, small(it.id)) }.toSet()
        AppDisk.list(DesignProjects.dir(ID)).forEach { val n = it.path.replace('\\', '/').substringAfterLast('/'); if (n !in used && (DesignProjects.safeFile(n) || PhotoCuts.safe(n) || n.startsWith("mini-"))) AppDisk.delete(it.path) } }

    /** Ya está escrita [l]: se quita lo que sobra y luego se enseña, para que lo que ocupa sea verdad. */
    private fun tidy(l: List<Kept>) { try { clean(l) } finally { show(Result.success(l)) } }

    /** Guarda [i], con su aspecto y una copia de sus archivos, que están en [folder]. */
    fun add(folder: String, i: DesignItem) {
        val photo = i.file ?: return; if (_state.value.saving != null) return
        _state.update { it.copy(saving = photo, news = null) }
        work.launch {
            val why = try { PhotoRenders.one { keep(folder, i, photo) } } catch (e: Exception) { NO_ROOM }
            _state.update { it.copy(saving = null, news = photo to (why ?: "Guardado. Lo tienes en «Guardados», donde se añaden cosas a una foto, un vídeo o un diseño." + if (big(i)) " Es un ${PhotoFormats.label(photo.substringAfterLast('.'))} muy grande (${i.fileW}×${i.fileH}): por ahora solo cabe en una foto, no en un vídeo ni en un diseño." else "")) }
        }
    }
    private fun big(i: DesignItem) = DesignProjects.opensWhole(i.file!!) && i.fileW.toLong() * i.fileH > DesignProjects.MAX_ALPHA_PIXELS
    private const val NO_ROOM = "No se ha podido guardar: falta espacio o su foto no se puede leer. No ha cambiado nada."
    private fun keep(folder: String, i: DesignItem, photo: String): String? {
        val now = read().getOrElse { show(Result.failure(it)); return it.message }
        if (now.any { it.same(i) }) { show(Result.success(now)); return "Ya lo tenías guardado." }
        if (now.size >= MOST) return "Ya hay $MOST guardados. Quita alguno en «Mi estilo» para guardar otro."
        val id = maxOf(Store.now(), (now.maxOfOrNull { it.id } ?: 0) + 1); val file = "img-$id-${(1000..9999).random()}." + photo.substringAfterLast('.')
        // El mismo recorte puede estar ya, con otro aspecto: la máscara no se repite.
        val cut = i.cut; if (cut != null && PhotoCuts.load("$folder/$cut") == null) return NO_ROOM
        // Una copia dañada se cambia por la buena, que se acaba de leer, cuando la foto ya está copiada.
        val had = cut != null && PhotoCuts.load(path(cut)) != null; fun mask(f: String): Boolean { if (AppDisk.exists(path(f))) AppDisk.delete(path(f)); return AppDisk.copy("$folder/$f", path(f)) }
        val next = now + Kept(id, i.copy(id = 0, file = file, /* Se guarda la foto ya retocada. */ mend = null, locked = false, group = 0), photo)
        // La lista se escribe al final: a medias, vale la de antes.
        if (AppDisk.copy("$folder/$photo", path(file)) && (cut == null || had || mask(cut)) && write(next)) { tidy(next); return null }
        AppDisk.delete(path(file)); if (cut != null && !had) AppDisk.delete(path(cut))
        return NO_ROOM
    }

    fun remove(id: Long) { work.launch { val why = try { PhotoRenders.one {
        val now = read().getOrElse { show(Result.failure(it)); return@one it.message }; val next = now.filter { it.id != id }
        // Primero deja de contar y luego se borra: si algo falla a mitad, no queda uno sin su foto.
        if (next.size == now.size) null else if (!write(next)) "No se ha podido quitar (¿falta espacio?)." else { tidy(next); null }
    } } catch (e: Exception) { "No se ha podido quitar." }; _state.update { it.copy(news = why?.let { w -> null to w }) } } }
}
