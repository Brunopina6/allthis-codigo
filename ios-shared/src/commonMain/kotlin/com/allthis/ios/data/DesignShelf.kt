package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/** Añadir fotos a un diseño y borrar diseños. Como [PhotoShelf], vive fuera de la pantalla: el bloqueo de la app no pierde la foto elegida. */
internal object DesignShelf {
    /** [adding]: diseño que espera una foto; [receiving]: ya está elegida y se está trayendo. [messages]: lo que hay que decir en cada diseño. */
    data class State(val adding: String? = null, val receiving: Boolean = false, val deleting: Set<String> = emptySet(), val copying: Set<String> = emptySet(), val messages: Map<String, String> = emptyMap(), val lettering: Boolean = false, val letterNews: String? = null, val listMessage: String? = null, val changes: Int = 0)

    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    /** Editores abiertos: la imagen la ponen ellos, para no pisar lo que se esté cambiando. */
    private val editors = mutableMapOf<String, (DesignImage, DesignSpot?) -> Unit>()

    /** Texto a medio escribir de un editor que se cerró solo (bloqueo de la app). [item]: null si era un texto nuevo; [page]: en qué página. */
    data class Draft(val item: Int?, val text: String, val page: Int = 0)
    private val drafts = mutableMapOf<String, Draft>()
    fun keepDraft(id: String, d: Draft) { drafts[id] = d }
    fun takeDraft(id: String): Draft? = drafts.remove(id)
    /** Página que se estaba viendo en cada diseño: al volver tras el bloqueo se sigue en ella. */
    private val seen = mutableMapOf<String, Int>()
    fun see(id: String, page: Int) { seen[id] = page }
    fun lastSeen(id: String): Int? = seen[id]

    fun attach(id: String, onImage: (DesignImage, DesignSpot?) -> Unit) { editors[id] = onImage }
    fun detach(id: String, onImage: (DesignImage, DesignSpot?) -> Unit) { if (editors[id] === onImage) editors.remove(id) }
    fun say(id: String, text: String?) = _state.update { it.copy(messages = if (text == null) it.messages - id else it.messages + (id to text)) }
    fun sayLetter(text: String?) = _state.update { it.copy(letterNews = text) }
    fun sayList(text: String?) = _state.update { it.copy(listMessage = text) }
    fun changed() = _state.update { it.copy(changes = it.changes + 1) }

    /** [into]: dónde va la foto. */
    fun pick(id: String, ui: CoroutineContext, into: DesignSpot? = null) {
        if (_state.value.receiving || PhotoShelf.state.value.receiving) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null)
        PhotoPicker.pick({ _state.update { it.copy(adding = id, receiving = true) } }) { path, err ->
            if (path == null) { _state.update { it.copy(adding = null, receiving = false) }; say(id, err); return@pick }
            _state.update { it.copy(adding = id, receiving = false) }
            work.launch(ui) { settle(id, into) { DesignProjects.addImage(id, path) }; PhotoExport.discard(path) }
        }
    }

    /** Pone en el diseño [id], en la página de [into], una copia del logo [l] de «Mi estilo». */
    fun logo(id: String, l: DesignImage, into: DesignSpot, ui: CoroutineContext) {
        if (_state.value.adding != null) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null); _state.update { it.copy(adding = id, receiving = false) }
        work.launch(ui) { settle(id, into) { DesignProjects.addLogo(id, l) } }
    }

    /** Copia la imagen con [bring] y la pone: el editor, si está abierto; si no, en el archivo. */
    private suspend fun settle(id: String, into: DesignSpot?, bring: () -> Result<DesignImage>) {
        val r = try { PhotoRenders.one { bring() } } catch (e: Exception) { Result.failure(IllegalStateException("No se ha podido abrir esa foto.")) }
        val img = r.getOrNull()
        val editor = editors[id]
        val problem = when {
            img == null -> r.exceptionOrNull()?.message ?: "No se ha podido abrir esa foto."
            editor != null -> { editor(img, into); null }
            else -> { PhotoExporter.edited(id); DesignProjects.placeImage(id, img, into) }
        } ?: img?.takeIf { it.file.endsWith(".tif") }?.let { "Si ese TIFF tiene partes transparentes, salen en blanco. Para conservarlas, usa un PNG." }
        _state.update { it.copy(adding = null, changes = it.changes + 1) }
        // De un diseño ya borrado no hay nada que decir.
        if (problem != null && DesignProjects.exists(id)) say(id, problem)
    }

    /** Añade un logo a «Mi estilo». El aviso, si lo hay, va con el nombre de su carpeta. */
    fun pickLogo(ui: CoroutineContext) {
        val id = DesignKit.ID
        if (_state.value.adding != null || PhotoShelf.state.value.receiving) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null)
        PhotoPicker.pick({ _state.update { it.copy(adding = id, receiving = true) } }) { path, err ->
            if (path == null) { _state.update { it.copy(adding = null, receiving = false) }; say(id, err); return@pick }
            _state.update { it.copy(adding = id, receiving = false) }
            work.launch(ui) {
                val r = try { PhotoRenders.one { DesignKit.bringLogo(path) } } catch (e: Exception) { Result.failure(IllegalStateException("No se ha podido abrir esa foto.")) }
                val problem = r.fold({ DesignKit.addLogo(it) }, { it.message })
                PhotoExport.discard(path); _state.update { it.copy(adding = null) }; say(id, problem)
            }
        }
    }

    /** Añade a «Mi estilo» los archivos de letra que se elijan. Su aviso va aparte: a la vez puede estar llegando un logo. */
    fun pickLetters(ui: CoroutineContext) {
        if (_state.value.lettering) return
        sayLetter(null)
        LetterPicker.pick { paths ->
            if (paths.isEmpty()) return@pick
            _state.update { it.copy(lettering = true) }
            work.launch(ui) {
                val news = paths.mapNotNull { p ->
                    val r = withContext(Dispatchers.Default) { try { DesignKit.bringLetter(p) } catch (e: Exception) { Result.failure(IllegalStateException("No se ha podido abrir esa letra.")) } finally { AppDisk.delete(p) } }
                    r.fold({ (l, missing) -> DesignKit.addLetter(l) ?: if (missing.isEmpty()) null else "A «${l.name}» le faltan estos signos: ${missing.toList().joinToString(" ")}. Saldrán con otra letra." }, { it.message })
                }.distinct()
                _state.update { it.copy(lettering = false, letterNews = news.joinToString("\n").ifEmpty { null }) }
            }
        }
    }

    /** Quita un logo de «Mi estilo». El archivo se borra en la misma cola que las copias: la que ya se hubiera pedido para un diseño sale bien. */
    fun removeLogo(l: DesignImage, ui: CoroutineContext): String? = DesignKit.removeLogo(l.file) { path -> work.launch(ui) { PhotoRenders.one { AppDisk.delete(path) } } }

    fun duplicate(id: String, ui: CoroutineContext) {
        if (id in _state.value.copying) return
        // Con lo que quedara sin guardar: si no, la copia saldría sin los últimos cambios.
        val (e, unsaved) = DesignProjects.open(id)
        val p = e.project ?: return sayList(e.problem)
        if (unsaved != null) return sayList("Este diseño tiene cambios sin guardar, así que no se ha duplicado. $unsaved")
        _state.update { it.copy(copying = it.copying + id, listMessage = null) }
        work.launch(ui) {
            val r = try { PhotoRenders.one { DesignProjects.duplicate(p) } } catch (e: Exception) { Result.failure(IllegalStateException("No se ha podido duplicar el diseño. El original no ha cambiado.")) }
            _state.update { it.copy(copying = it.copying - id, listMessage = r.fold({ c -> "Copia creada: ${c.name}." }, { e -> e.message }), changes = it.changes + 1) }
        }
    }

    fun delete(id: String, ui: CoroutineContext) {
        if (id in _state.value.deleting) return
        PhotoExporter.forget(id); DesignProjects.dropUnsaved(id); drafts.remove(id); seen.remove(id)
        _state.update { it.copy(deleting = it.deleting + id, messages = it.messages - id, listMessage = null) }
        work.launch(ui) {
            val ok = try { PhotoRenders.one { DesignProjects.delete(id) } } catch (e: Exception) { false }
            _state.update { it.copy(deleting = it.deleting - id, listMessage = if (ok) it.listMessage else "No se ha podido borrar del todo. Vuelve a intentarlo.", changes = it.changes + 1) }
        }
    }
}
