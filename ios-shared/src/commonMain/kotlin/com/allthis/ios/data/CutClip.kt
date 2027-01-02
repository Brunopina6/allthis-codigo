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

// Fotomontaje, bloque M1: llevar un recorte de un proyecto a otro, sea de foto, de vídeo o de diseño.

/**
 * El último recorte copiado, con su propia copia de la foto y de la máscara: se puede pegar aunque el proyecto de donde salió cambie o se borre. No va al
 * portapapeles del iPhone: ninguna otra app lo ve. Está en una carpeta que iOS no guarda en sus copias, y pasado un día se quita al abrir AllThis o al ir a añadir algo.
 */
internal object CutClip {
    /** [item]: cómo estaba al copiarlo. Sus archivos son los de la carpeta de aquí. */
    /** [from]: la carpeta de sus archivos, si no es la de aquí ([KeptCuts]). */
    @Serializable data class Clip(val item: DesignItem, val at: Long, @kotlinx.serialization.Transient val from: String? = null, /** Los retoques que llevaba la foto ([ItemMend.plan]): con otros, ya no es lo copiado aunque el recorte sea el mismo. */ val plan: String? = null)
    /** [copying]: la máscara del recorte que se está copiando. [problem]: por qué no se ha podido, y de cuál. */
    data class State(val clip: Clip? = null, val copying: String? = null, val problem: Pair<String, String>? = null)

    const val KEEP = 24 * 3_600_000L
    private const val FILE = "recorte.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    fun dir() = AppDisk.caches() + "/copia-de-recorte"

    /** Vuelve a mirar qué hay copiado. Lo de otro día, lo dañado y lo que quedara de una copia a medias se quita. Si está y ahora no se puede leer (el iPhone bloqueado), no se toca. */
    fun look() { work.launch { PhotoRenders.one {
        val text = AppDisk.readText(dir() + "/" + FILE); if (text == null && AppDisk.exists(dir() + "/" + FILE)) return@one
        val c = text?.let { read(it) }; clean(c); _state.update { it.copy(clip = c) }
    } } }
    private fun read(text: String, now: Long = Store.now()): Clip? = text.let { t -> runCatching { json.decodeFromString(Clip.serializer(), t) }.getOrNull() }?.takeIf { c -> val i = c.item
        now - c.at in 0..KEEP && i.kind == DesignKind.IMAGE && i.fileW > 0 && i.fileH > 0 && i.file?.let { safe(it) && AppDisk.exists(dir() + "/" + it) } == true && i.cut?.let { PhotoCuts.safe(it) && AppDisk.exists(dir() + "/" + it) } == true }
    /** [i] es lo copiado y con el mismo aspecto. Moverlo o cambiarlo de tamaño no cuenta: al pegarlo va en el centro. */
    fun same(c: Clip?, i: DesignItem): Boolean = c != null && c.plan == i.mend?.plan && alike(c.item, i)
    internal fun alike(a: DesignItem, b: DesignItem): Boolean = a.look() == b.look() && kotlin.math.abs(a.w / a.h - b.w / b.h) < 0.001f
    private fun DesignItem.look() = copy(id = 0, x = 0f, y = 0f, w = 1f, h = 1f, file = null, mend = null, locked = false, group = 0)
    private fun safe(f: String) = f.startsWith("foto-") && f.substringAfterLast('.') in PhotoFormats.extensions && f.substringBeforeLast('.').all { it.isLetterOrDigit() || it == '-' }
    private fun clean(but: Clip?) = AppDisk.list(dir()).forEach { val n = it.path.substringAfterLast('/'); if (but == null || n != FILE && n != but.item.file && n != but.item.cut) AppDisk.delete(it.path) }

    /** Copia [i], recortado, con sus archivos de la carpeta [folder]. Si no se puede, sigue copiado el de antes. */
    fun copy(folder: String, i: DesignItem) {
        val cut = i.cut ?: return; val photo = i.file ?: return; if (_state.value.copying != null) return
        _state.update { it.copy(copying = cut, problem = null) }
        work.launch {
            val c = try { PhotoRenders.one { keep(folder, i, photo, cut) } } catch (e: Exception) { null }
            _state.update { if (c != null) it.copy(clip = c, copying = null) else it.copy(copying = null, problem = cut to "No se ha podido copiar el recorte: falta espacio o su foto no se puede leer. No ha cambiado nada.") }
        }
    }
    private fun keep(folder: String, i: DesignItem, photo: String, cut: String): Clip? {
        val now = Store.now(); val file = "foto-$now-${(1000..9999).random()}." + photo.substringAfterLast('.')
        val c = Clip(i.copy(id = 0, file = file, /* Se lleva la foto ya retocada. */ mend = null, locked = false, group = 0), now, plan = i.mend?.plan); val mask = dir() + "/" + cut; val had = AppDisk.exists(mask)
        // Lo que dice qué hay copiado se escribe al final: a medias, vale lo de antes.
        if (AppDisk.copy("$folder/$photo", dir() + "/" + file) && (had || AppDisk.copy("$folder/$cut", mask)) && AppDisk.writeText(dir() + "/" + FILE, json.encodeToString(Clip.serializer(), c))) { clean(c); return c }
        AppDisk.delete(dir() + "/" + file); if (!had) AppDisk.delete(mask)
        return null
    }

    /**
     * Deja en la carpeta [to], de un proyecto que existe, la foto con el nombre [file] y la máscara con el suyo, que no se repite: pegado dos veces, es la misma.
     * [whole]: lo más que puede medir allí una foto que se abre entera. Dentro de [PhotoRenders.one].
     */
    fun bring(c: Clip, to: String, file: String, whole: Long): Result<DesignImage> {
        fun no(t: String) = Result.failure<DesignImage>(IllegalStateException(t))
        val i = c.item; val from = c.from ?: dir(); val cut = i.cut
        if (!AppDisk.exists("$from/${i.file}") || cut != null && !AppDisk.exists("$from/$cut")) { if (c.from != null) { KeptCuts.look(); return no("Eso ya no está guardado o no se puede leer ahora.") }; look(); return no("Ese recorte ya no está copiado. Vuelve a copiarlo.") }
        if (DesignProjects.opensWhole(file) && i.fileW.toLong() * i.fileH > whole) return no("${if (cut == null) "Esa foto" else "La foto de ese recorte"} es demasiado grande para ponerla aquí (${i.fileW}×${i.fileH}). Por ahora, hasta ${whole / 1_000_000} megapíxeles en ${PhotoFormats.label(file.substringAfterLast('.'))}.")
        // Antes de copiarla, para que nadie la dé por sobrante.
        if (cut != null) PhotoCuts.using(cut)
        if (!AppDisk.copy("$from/${i.file}", "$to/$file")) return no(if (cut == null) "No hay sitio para poner esa foto." else "No hay sitio para pegar el recorte.")
        if (cut != null && !AppDisk.exists("$to/$cut") && !AppDisk.copy("$from/$cut", "$to/$cut")) { AppDisk.delete("$to/$file"); return no("No hay sitio para pegar el recorte.") }
        return Result.success(DesignImage(file, i.fileW, i.fileH, cut))
    }
}
