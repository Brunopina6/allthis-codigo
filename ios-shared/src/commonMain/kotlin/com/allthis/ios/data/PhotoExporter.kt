package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume

/**
 * Los dibujos del editor, de uno en uno y fuera del hilo principal. El motor no se puede interrumpir a medias: sin esta cola, cancelar
 * y repetir dejaba varias fotos enteras en memoria a la vez, y dos dibujos podían escribir el mismo archivo.
 */
object PhotoRenders {
    private val lock = Mutex()
    /** Espera su turno y ejecuta [block] entero. Si se cancela esperando, no llega a empezar. */
    suspend fun <T> one(block: suspend CoroutineScope.() -> T): T = lock.withLock { try { withContext(Dispatchers.Default, block) } finally { BrushMask.tidy() } }

    private val looking = Mutex()
    /** Buscar en la foto: de una en una, pero sin parar los dibujos, que mientras tanto se sigue editando. */
    suspend fun <T> look(block: suspend CoroutineScope.() -> T): T = looking.withLock { withContext(Dispatchers.Default, block) }
}

/** Lo que se ha pedido exportar, de una foto o de un diseño: reintentar repite exactamente esto. */
interface ExportAsk {
    val toPhotos: Boolean
    /** La única página de un diseño que se exporta; null si es todo. */
    val only: Int? get() = null
    /** Los proyectos de un lote; vacío si es uno solo. */
    val ids: List<String> get() = emptyList()
    /** Un vídeo va siempre por archivo: puede ocupar gigas. */
    val video: Boolean get() = false
}

data class ExportRequest(override val toPhotos: Boolean = true, val size: ExportSize = ExportSize.FULL, val quality: ExportQuality = ExportQuality.HIGH) : ExportAsk

/** Lo que se dice durante una exportación: [ready] y [saved] reciben las medidas ya escritas. */
internal class ExportWords(val preparing: String, val ready: (String) -> String, val saved: (String) -> String)

/** Cómo va la exportación del proyecto [id]. */
sealed interface ExportState {
    val id: String
    data class Working(override val id: String, val text: String, val canCancel: Boolean) : ExportState
    /** [ids]: las fotos de un lote. Lista para la hoja de compartir: la abre el editor cuando está en pantalla (nunca encima de la pantalla de bloqueo). */
    data class Ready(override val id: String, val paths: List<String>, val text: String, val ids: List<String> = emptyList()) : ExportState
    /** [shared]: se abrió la hoja de compartir; lo que se hiciera en ella no se sabe. */
    data class Done(override val id: String, val text: String, val shared: Boolean = false) : ExportState
    data class Failed(override val id: String, val text: String, val request: ExportAsk) : ExportState
}

/**
 * Exportación en marcha. Vive fuera de la pantalla: salir del editor o bloquear la app no la corta ni pierde el resultado. Todo salvo
 * el dibujo va en el hilo de la interfaz, el que se pasa en `ui`. Solo una a la vez.
 */
internal object PhotoExporter {
    private const val OUTDATED = " No lleva los cambios hechos mientras se exportaba."
    private class Run(val request: ExportAsk) {
        @Volatile var cancelled = false
        /** Se ha seguido editando mientras se exportaba: el archivo no lleva lo último, y se dice. */
        var outdated = false
    }

    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Lo último de cada proyecto: exportar uno no borra lo que otro tenía pendiente. */
    private val _states = MutableStateFlow<Map<String, ExportState>>(emptyMap())
    val states: StateFlow<Map<String, ExportState>> = _states.asStateFlow()
    /** Lo último que se pasó a la hoja de compartir: se quita al exportar otra vez (iOS no dice cuándo se ha terminado de usar). */
    private var lastShared: List<String> = emptyList()
    private var run: Run? = null
    /** Lo más que se pasa a Fotos desde la memoria. Las pruebas lo bajan. */
    internal var whole = PhotoProjects.MAX_READ
    /** Lo que se está exportando es un vídeo. */
    val video: Boolean get() = run?.request?.video == true
    /** Editores abiertos: apuntan ellos la exportación, para no pisar lo que se esté editando. */
    private val editors = mutableMapOf<String, (PhotoExportRecord) -> Unit>()

    fun attach(id: String, onRecord: (PhotoExportRecord) -> Unit) { editors[id] = onRecord }
    fun detach(id: String, onRecord: (PhotoExportRecord) -> Unit) { if (editors[id] === onRecord) editors.remove(id) }

    /** Apunta que [id] ha llegado a Fotos: lo hace su editor si está abierto. */
    fun record(id: String, made: ExportResult) {
        val rec = PhotoExportRecord(Store.now(), "Fotos", made.width, made.height, made.bytes)
        editors[id]?.invoke(rec) ?: PhotoProjects.addExport(id, rec)
    }

    private val photoWords = ExportWords("Preparando la foto…", { "Foto preparada para compartir ($it)." }, { "Guardada en Fotos como una foto nueva ($it). La original no ha cambiado." })

    fun start(p: PhotoProject, r: ExportRequest, ui: CoroutineContext, ink: PhotoInk? = null) = start(p.id, r, ui, photoWords, { made, _ -> record(p.id, made) }) { cancelled, _ -> PhotoExport.render(p, r.size, r.quality, cancelled, ink = ink) }

    /** Exporta lo que haga [make] (que deja los archivos temporales en una carpeta propia y puede ir diciendo cómo va). [saved] recibe los archivos que han llegado a Fotos, aunque no sean todos; [skip] dice cuáles ya no hay que guardar. */
    fun start(id: String, r: ExportAsk, ui: CoroutineContext, words: ExportWords, saved: (ExportResult, List<String>) -> Unit = { _, _ -> }, skip: (String) -> Boolean = { false }, make: suspend (cancelled: () -> Boolean, say: (String) -> Unit) -> ExportResult) {
        if (busy) return
        (_states.value[id] as? ExportState.Ready)?.paths?.forEach(PhotoExport::discard)
        lastShared.forEach(PhotoExport::discard); lastShared = emptyList()
        val me = Run(r); run = me
        put(ExportState.Working(id, words.preparing, canCancel = true))
        work.launch(ui) {
            // Desde el hilo del dibujo: solo cambia el texto si esta exportación sigue en marcha.
            val say = { t: String -> _states.update { m -> if (run === me && !me.cancelled && (m[id] as? ExportState.Working)?.canCancel == true) m + (id to ExportState.Working(id, t, true)) else m } }
            val made = try { make({ me.cancelled }, say) } catch (e: Exception) {
                ExportResult(null, 0, 0, 0, "No se ha podido exportar. El proyecto no ha cambiado; puedes reintentarlo.")
            }
            val paths = made.paths
            // Cancelada: el estado ya lo dijo [cancel] y puede haber otra en marcha.
            if (me.cancelled) { paths.forEach(PhotoExport::discard); return@launch }
            if (made.path == null) { put(ExportState.Failed(id, made.error ?: "No se ha podido exportar.", r)); return@launch }
            fun what(l: List<String>) = made.what?.invoke(l) ?: ((if (made.pages > 1) "${made.pages} páginas · " else "") + "${made.width} × ${made.height} · ${SizeFormat.bytes(made.bytes)}")
            fun note() = made.note?.let { " $it" }.orEmpty() + if (me.outdated) OUTDATED else ""
            if (!r.toPhotos) { put(ExportState.Ready(id, paths, words.ready(what(paths)) + note(), r.ids)); return@launch }
            put(ExportState.Working(id, "Guardando en Fotos…", canCancel = false))
            var err: String? = null; var n = 0; val kept = mutableListOf<String>()
            try {
                while (err == null && n < paths.size && !me.cancelled) {
                    if (skip(paths[n])) { n++; continue }
                    // Varias: una detrás de otra y en orden, con una sola en memoria.
                    if (paths.size > 1 && run === me) put(ExportState.Working(id, "Guardando en Fotos: ${n + 1} de ${paths.size}…", canCancel = false))
                    // Un PNG de una foto grande puede pesar más de lo que conviene tener en memoria: ese lo lee Fotos del archivo.
                    val big = r.video || (AppDisk.size(paths[n]) ?: 0) > whole; val bytes = if (big) null else withContext(Dispatchers.Default) { PhotoProjects.bytesOf(paths[n]) }
                    err = if (bytes == null && !big) "No se ha podido leer la foto exportada." else suspendCancellableCoroutine<String?> { c ->
                        val done = { e: String? -> if (c.isActive) c.resume(e) }
                        if (bytes != null) MediaSave.toPhotos(bytes, video = false, done) else MediaSave.fileToPhotos(paths[n], r.video, done)
                    }
                    if (err == null) kept += paths[n++]
                }
            } catch (e: Exception) { err = "No se ha podido guardar en Fotos." } finally { paths.forEach(PhotoExport::discard) }
            if (err != null && kept.isNotEmpty()) err += (if (kept.size == 1) " La primera de ${paths.size} sí está" else " Las ${kept.size} primeras de ${paths.size} sí están") + " en Fotos; al reintentar se guardan todas otra vez."
            if (err != null) err += made.note?.let { " $it" }.orEmpty()
            // Se ha borrado el proyecto a mitad: lo que faltaba no se guarda.
            if (me.cancelled) return@launch
            if (kept.isNotEmpty()) saved(made, kept)
            // Si mientras tanto se borró el proyecto, ya no hay a quién decírselo.
            if (run === me) { if (err == null && kept.isEmpty()) drop(id) else put(if (err != null) ExportState.Failed(id, err, r) else ExportState.Done(id, words.saved(what(kept)) + note())) }
        }
    }

    private fun put(s: ExportState) = _states.update { it + (s.id to s) }
    private fun drop(id: String) = _states.update { it - id }
    val busy: Boolean get() = _states.value.values.any { it is ExportState.Working }

    fun cancel() {
        val s = _states.value.values.firstNotNullOfOrNull { it as? ExportState.Working } ?: return
        if (!s.canCancel) return
        val r = run ?: return
        r.cancelled = true
        put(ExportState.Failed(s.id, PhotoExport.CANCELLED, r.request))
    }

    /** El editor va a abrir la hoja de compartir. */
    fun shared(s: ExportState.Ready) {
        if (_states.value[s.id] !== s) return
        lastShared = s.paths; put(ExportState.Done(s.id, s.text, shared = true))
    }

    /** La edición de [id] ha cambiado: «guardada» daría a entender que incluye lo nuevo. [pages]: las que han cambiado, si se sabe; exportando solo otra, el archivo sigue al día. */
    fun edited(id: String, pages: Set<Int>? = null) {
        // Si va en un lote, lo que se guarde o se haya guardado tampoco lleva lo nuevo.
        if (run?.request?.ids?.contains(id) == true) { run?.outdated = true; clearDone(PhotoLots.EXPORT) }
        // Preparado y esperando a que se vuelva a la lista para compartirlo.
        (_states.value[PhotoLots.EXPORT] as? ExportState.Ready)?.let { if (id in it.ids && OUTDATED !in it.text) put(it.copy(text = it.text + OUTDATED)) }
        if (_states.value[id] !is ExportState.Working) return clearDone(id)
        val only = run?.request?.only
        if (pages == null || only == null || only in pages) run?.outdated = true
    }

    /** Lo terminado ya se ha dicho. */
    fun clearDone(id: String) { if (_states.value[id] is ExportState.Done) drop(id) }

    /** Se quita el aviso de cómo acabó, también si falló. */
    fun dismiss(id: String) { val s = _states.value[id]; if (s is ExportState.Done || s is ExportState.Failed) drop(id) }

    /** El proyecto [id] se va a borrar: se para lo suyo y no se vuelve a escribir en su carpeta. */
    fun forget(id: String) {
        when (val s = _states.value[id]) {
            null -> return
            is ExportState.Working -> { run?.cancelled = true; run = null }
            is ExportState.Ready -> s.paths.forEach(PhotoExport::discard)
            else -> Unit
        }
        drop(id)
    }
}
