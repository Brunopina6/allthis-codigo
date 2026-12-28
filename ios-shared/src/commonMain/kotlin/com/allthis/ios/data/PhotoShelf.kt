package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

/**
 * Crear y borrar proyectos del editor. Vive fuera de la pantalla: el bloqueo de la app (que puede saltar con el selector de fotos
 * abierto) o salir de la lista no pierden la foto elegida ni dejan a medias un borrado ya confirmado.
 */
internal object PhotoShelf {
    /** [receiving]: hay foto elegida y se está trayendo. [created]: recién creado, para abrirlo si la lista sigue a la vista. [changes] sube cada vez que hay que volver a leer la lista. */
    data class State(val receiving: Boolean = false, val creating: Boolean = false, val deleting: Set<String> = emptySet(), val created: String? = null, val message: String? = null, val changes: Int = 0, val copying: Set<String> = emptySet())

    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun say(message: String?) = _state.update { it.copy(message = message) }
    /** Un proyecto ha cambiado desde fuera de la lista: hay que volver a leerla. */
    fun changed() = _state.update { it.copy(changes = it.changes + 1) }
    /** La lista ya ha abierto el proyecto nuevo, o ya no toca abrirlo. */
    fun seen() = _state.update { it.copy(created = null) }

    /** Elegir una foto y crear su proyecto. La respuesta del selector llega aunque la lista ya no esté. */
    fun pick(ui: CoroutineContext, name: () -> String) {
        if (!free()) return
        PhotoPicker.pick(true, { _state.update { it.copy(receiving = true) } }) { path, err ->
            _state.update { it.copy(receiving = false, message = err) }
            if (path != null) create(path, name(), ui, err)
        }
    }

    /** Lo mismo con un archivo de Archivos. */
    fun pickFile(ui: CoroutineContext, name: () -> String) { if (free()) PhotoPicker.pickFile { path, err -> say(err); if (path != null) create(path, name(), ui) } }

    private fun free(): Boolean {
        if (_state.value.receiving || _state.value.creating) return false
        if (DesignShelf.state.value.receiving || PhotoBacks.state.value.receiving) { say("Ya se está trayendo otra foto. Espera a que termine."); return false }
        say(null); return true
    }

    /** Un proyecto con una copia de [path], un archivo recibido de otra app, que no se toca. */
    suspend fun copyOf(path: String, name: String): Result<PhotoProject> {
        val now = Store.now(); val temp = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "recibida-$now/foto." + (PhotoFormats.ofFile(path) ?: return Result.failure(IllegalStateException("Ese tipo de imagen no se puede editar.")))
        return try {
            PhotoRenders.one { if (AppDisk.copy(path, temp)) PhotoProjects.create(temp, name) else Result.failure(IllegalStateException("No hay sitio para copiar la foto.")) }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { Result.failure(IllegalStateException("No se ha podido abrir esa foto.")) } finally { PhotoExport.discard(temp); changed() }
    }

    /** Con [note] no se abre solo: hay algo que leer antes. */
    fun create(path: String, name: String, ui: CoroutineContext, note: String? = null) {
        if (_state.value.creating) return
        _state.update { it.copy(creating = true, created = null, message = null) }
        work.launch(ui) {
            val r = try { PhotoRenders.one { PhotoProjects.create(path, name) } } catch (e: Exception) { Result.failure(IllegalStateException("No se ha podido abrir esa foto.")) }
            PhotoExport.discard(path)
            _state.update { it.copy(creating = false, created = r.getOrNull()?.id.takeIf { note == null }, message = r.exceptionOrNull()?.let { e -> e.message ?: "No se ha podido abrir esa foto." } ?: note, changes = it.changes + 1) }
        }
    }

    /** Con lo que quedara sin guardar. Va en la cola de los dibujos, como las demás copias. */
    fun duplicate(id: String, ui: CoroutineContext) {
        if (id in _state.value.copying || id in _state.value.deleting) return
        val (e, unsaved) = PhotoProjects.open(id); val p = e.project?.takeIf { e.problem == null } ?: return say(e.problem)
        if (unsaved != null) return say("Tiene cambios sin guardar, así que no se ha duplicado. $unsaved")
        _state.update { it.copy(copying = it.copying + id, message = null) }
        work.launch(ui) {
            val r = try { PhotoRenders.one { PhotoProjects.duplicate(p) } } catch (_: Exception) { Result.failure(IllegalStateException("No se ha podido duplicar. El original no ha cambiado.")) }
            _state.update { it.copy(copying = it.copying - id, message = r.fold({ c -> "Copia creada: ${c.name}." }, { x -> x.message }), changes = it.changes + 1) }
        }
    }

    /** Desde aquí el proyecto deja de salir en la lista. Va en la cola de los dibujos: uno a medias no puede volver a crear la carpeta. */
    fun delete(id: String, ui: CoroutineContext) {
        if (id in _state.value.deleting) return
        PhotoExporter.forget(id); PhotoLots.forget(id); PhotoBacks.forget(id); PhotoProjects.dropUnsaved(id)
        _state.update { it.copy(deleting = it.deleting + id, message = null) }
        work.launch(ui) {
            val ok = try { PhotoRenders.one { PhotoProjects.delete(id) } } catch (e: Exception) { false }
            if (!ok) PhotoLots.back(id)
            _state.update { it.copy(deleting = it.deleting - id, message = if (ok) it.message else "No se ha podido borrar del todo. Vuelve a intentarlo.", changes = it.changes + 1) }
        }
    }
}
