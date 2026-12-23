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
    suspend fun <T> one(block: suspend CoroutineScope.() -> T): T = lock.withLock { withContext(Dispatchers.Default, block) }
}

/** Lo que se ha pedido exportar, de una foto o de un diseño: reintentar repite exactamente esto. */
interface ExportAsk { val toPhotos: Boolean }

data class ExportRequest(override val toPhotos: Boolean = true, val size: ExportSize = ExportSize.FULL, val quality: ExportQuality = ExportQuality.HIGH) : ExportAsk

/** Lo que se dice durante una exportación: [ready] y [saved] reciben las medidas ya escritas. */
internal class ExportWords(val preparing: String, val ready: (String) -> String, val saved: (String) -> String)

/** Cómo va la exportación del proyecto [id]. */
sealed interface ExportState {
    val id: String
    data class Working(override val id: String, val text: String, val canCancel: Boolean) : ExportState
    /** Lista para la hoja de compartir: la abre el editor cuando está en pantalla (nunca encima de la pantalla de bloqueo). */
    data class Ready(override val id: String, val path: String, val text: String) : ExportState
    /** [shared]: se abrió la hoja de compartir; lo que se hiciera en ella no se sabe. */
    data class Done(override val id: String, val text: String, val shared: Boolean = false) : ExportState
    data class Failed(override val id: String, val text: String, val request: ExportAsk) : ExportState
}

/**
 * Exportación en marcha. Vive fuera de la pantalla: salir del editor o bloquear la app no la corta ni pierde el resultado. Todo salvo
 * el dibujo va en el hilo de la interfaz, el que se pasa en `ui`. Solo una a la vez.
 */
internal object PhotoExporter {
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
    private var lastShared: String? = null
    private var run: Run? = null
    /** Editores abiertos: apuntan ellos la exportación, para no pisar lo que se esté editando. */
    private val editors = mutableMapOf<String, (PhotoExportRecord) -> Unit>()

    fun attach(id: String, onRecord: (PhotoExportRecord) -> Unit) { editors[id] = onRecord }
    fun detach(id: String, onRecord: (PhotoExportRecord) -> Unit) { if (editors[id] === onRecord) editors.remove(id) }

    private val photoWords = ExportWords("Preparando la foto…", { "Foto preparada para compartir ($it)." }, { "Guardada en Fotos como una foto nueva ($it). La original no ha cambiado." })

    fun start(p: PhotoProject, r: ExportRequest, ui: CoroutineContext) = start(p.id, r, ui, photoWords, { made ->
        val rec = PhotoExportRecord(Store.now(), "Fotos", made.width, made.height, made.bytes)
        editors[p.id]?.invoke(rec) ?: PhotoProjects.addExport(p.id, rec)
    }) { cancelled -> PhotoExport.render(p, r.size, r.quality, cancelled) }

    /** Exporta lo que haga [make] (que deja un archivo temporal en una carpeta propia). [saved] se llama si ha llegado a Fotos. */
    fun start(id: String, r: ExportAsk, ui: CoroutineContext, words: ExportWords, saved: (ExportResult) -> Unit = {}, make: suspend (cancelled: () -> Boolean) -> ExportResult) {
        if (busy) return
        (_states.value[id] as? ExportState.Ready)?.let { PhotoExport.discard(it.path) }
        lastShared?.let(PhotoExport::discard); lastShared = null
        val me = Run(r); run = me
        put(ExportState.Working(id, words.preparing, canCancel = true))
        work.launch(ui) {
            val made = try { make { me.cancelled } } catch (e: Exception) {
                ExportResult(null, 0, 0, 0, "No se ha podido exportar. El proyecto no ha cambiado; puedes reintentarlo.")
            }
            val path = made.path
            // Cancelada: el estado ya lo dijo [cancel] y puede haber otra en marcha.
            if (me.cancelled) { path?.let(PhotoExport::discard); return@launch }
            if (path == null) { put(ExportState.Failed(id, made.error ?: "No se ha podido exportar.", r)); return@launch }
            val what = "${made.width} × ${made.height} · ${SizeFormat.bytes(made.bytes)}"; fun note() = made.note?.let { " $it" }.orEmpty() + if (me.outdated) " No lleva los cambios hechos mientras se exportaba." else ""
            if (!r.toPhotos) { put(ExportState.Ready(id, path, words.ready(what) + note())); return@launch }
            put(ExportState.Working(id, "Guardando en Fotos…", canCancel = false))
            val err = try {
                val bytes = withContext(Dispatchers.Default) { PhotoProjects.bytesOf(path) }
                if (bytes == null) "No se ha podido leer la foto exportada." else suspendCancellableCoroutine<String?> { c ->
                    MediaSave.toPhotos(bytes, video = false) { e -> if (c.isActive) c.resume(e) }
                }
            } catch (e: Exception) { "No se ha podido guardar en Fotos." } finally { PhotoExport.discard(path) }
            if (err == null) saved(made)
            // Si mientras tanto se borró el proyecto, ya no hay a quién decírselo.
            if (run === me) put(if (err != null) ExportState.Failed(id, err, r) else ExportState.Done(id, words.saved(what) + note()))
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
        lastShared = s.path; put(ExportState.Done(s.id, s.text, shared = true))
    }

    /** La edición de [id] ha cambiado: «guardada» daría a entender que incluye lo nuevo. */
    fun edited(id: String) { if (_states.value[id] is ExportState.Working) run?.outdated = true else clearDone(id) }

    /** Lo terminado ya se ha dicho. */
    fun clearDone(id: String) { if (_states.value[id] is ExportState.Done) drop(id) }

    /** El proyecto [id] se va a borrar: se para lo suyo y no se vuelve a escribir en su carpeta. */
    fun forget(id: String) {
        when (val s = _states.value[id]) {
            null -> return
            is ExportState.Working -> { run?.cancelled = true; run = null }
            is ExportState.Ready -> PhotoExport.discard(s.path)
            else -> Unit
        }
        drop(id)
    }
}
