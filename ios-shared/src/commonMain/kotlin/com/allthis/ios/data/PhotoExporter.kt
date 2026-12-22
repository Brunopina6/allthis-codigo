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

/** Lo que se ha pedido exportar: reintentar repite exactamente esto. */
data class ExportRequest(val toPhotos: Boolean = true, val size: ExportSize = ExportSize.FULL, val quality: ExportQuality = ExportQuality.HIGH)

/** Cómo va la exportación del proyecto [id]. */
sealed interface ExportState {
    val id: String
    data class Working(override val id: String, val text: String, val canCancel: Boolean) : ExportState
    /** Lista para la hoja de compartir: la abre el editor cuando está en pantalla (nunca encima de la pantalla de bloqueo). */
    data class Ready(override val id: String, val path: String, val text: String) : ExportState
    /** [shared]: se abrió la hoja de compartir; lo que se hiciera en ella no se sabe. */
    data class Done(override val id: String, val text: String, val shared: Boolean = false) : ExportState
    data class Failed(override val id: String, val text: String, val request: ExportRequest) : ExportState
}

/**
 * Exportación en marcha. Vive fuera de la pantalla: salir del editor o bloquear la app no la corta ni pierde el resultado. Todo salvo
 * el dibujo va en el hilo de la interfaz, el que se pasa en `ui`. Solo una a la vez.
 */
internal object PhotoExporter {
    private class Run(val request: ExportRequest) { @Volatile var cancelled = false }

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

    fun start(p: PhotoProject, r: ExportRequest, ui: CoroutineContext) {
        if (busy) return
        (_states.value[p.id] as? ExportState.Ready)?.let { PhotoExport.discard(it.path) }
        lastShared?.let(PhotoExport::discard); lastShared = null
        val me = Run(r); run = me
        put(ExportState.Working(p.id, "Preparando la foto…", canCancel = true))
        work.launch(ui) {
            val made = try { PhotoExport.render(p, r.size, r.quality, { me.cancelled }) } catch (e: Exception) {
                ExportResult(null, 0, 0, 0, "No se ha podido exportar. El proyecto sigue guardado; puedes reintentarlo.")
            }
            val path = made.path
            // Cancelada: el estado ya lo dijo [cancel] y puede haber otra en marcha.
            if (me.cancelled) { path?.let(PhotoExport::discard); return@launch }
            if (path == null) { put(ExportState.Failed(p.id, made.error ?: "No se ha podido exportar.", r)); return@launch }
            val what = "${made.width} × ${made.height} · ${SizeFormat.bytes(made.bytes)}"
            if (!r.toPhotos) { put(ExportState.Ready(p.id, path, "Foto preparada para compartir ($what).")); return@launch }
            put(ExportState.Working(p.id, "Guardando en Fotos…", canCancel = false))
            val err = try {
                val bytes = withContext(Dispatchers.Default) { PhotoProjects.bytesOf(path) }
                if (bytes == null) "No se ha podido leer la foto exportada." else suspendCancellableCoroutine<String?> { c ->
                    MediaSave.toPhotos(bytes, video = false) { e -> if (c.isActive) c.resume(e) }
                }
            } catch (e: Exception) { "No se ha podido guardar en Fotos." } finally { PhotoExport.discard(path) }
            if (err == null) {
                val rec = PhotoExportRecord(Store.now(), "Fotos", made.width, made.height, made.bytes)
                editors[p.id]?.invoke(rec) ?: PhotoProjects.addExport(p.id, rec)
            }
            // Si mientras tanto se borró el proyecto, ya no hay a quién decírselo.
            if (run === me) put(if (err != null) ExportState.Failed(p.id, err, r) else ExportState.Done(p.id, "Guardada en Fotos como una foto nueva ($what). La original no ha cambiado."))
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

    /** Lo terminado ya se ha dicho, o la edición ha cambiado y «guardada» daría a entender que incluye lo nuevo. */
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
