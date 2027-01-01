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
    data class State(val adding: String? = null, val receiving: Boolean = false, val deleting: Set<String> = emptySet(), val copying: Set<String> = emptySet(), val messages: Map<String, String> = emptyMap(), val lettering: Boolean = false, val letterNews: String? = null, val listMessage: String? = null, val adapted: Pair<String, DesignProject>? = null, val changes: Int = 0,
        /** Foto con la que se está haciendo un diseño, y la foto y el diseño ya hecho, para abrirlo si su pantalla sigue ahí. */
        val making: String? = null, val made: Pair<String, String>? = null,
        /** La foto y por qué no se ha podido hacer un diseño con ella: se dice donde se eligen las plantillas. */
        val photoNews: Pair<String, String>? = null,
        /** Diseño cuya página se está guardando como logo, y lo último que se guardó de cada uno: la página y el archivo. */
        val keeping: String? = null, val kept: Map<String, Pair<DesignPage, String>> = emptyMap(),
        /** Cuántas fotos vienen para un collage, y el que se acaba de crear, para abrirlo si la pantalla sigue ahí. */
        val gathering: Int = 0, val created: String? = null) {
        val collaging: Boolean get() = adding == COLLAGE
    }
    /** Ocupa el sitio del diseño que espera foto mientras se hace un collage: ningún diseño se llama así. */
    private const val COLLAGE = "collage"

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

    /** Desde dónde se está viendo un diseño en otra medida: a ese sitio se vuelve. */
    enum class Look { LIST, EDITOR }
    /** Fuera de la pantalla, para seguir igual tras el bloqueo de la app. */
    private val looks = mutableMapOf<String, Look>()
    fun look(id: String, from: Look?) { choices.remove(id); if (from == null) looks.remove(id) else looks[id] = from }
    /** Lo elegido en esa vista. [size] null: la medida escrita en [own]. */
    data class Choice(val size: DesignSize?, val own: Pair<String, String>, val fit: DesignFit, val page: Int)
    private val choices = mutableMapOf<String, Choice>()
    fun choose(id: String, c: Choice) { if (id in looks) choices[id] = c }
    fun choice(id: String): Choice? = choices[id]
    fun looking(id: String): Look? = looks[id]

    fun attach(id: String, onImage: (DesignImage, DesignSpot?) -> Unit) { editors[id] = onImage }
    fun detach(id: String, onImage: (DesignImage, DesignSpot?) -> Unit) { if (editors[id] === onImage) editors.remove(id) }
    /** Se ha salido del editor a propósito: desde ya, aunque su pantalla tarde un momento en irse. */
    fun left(id: String) { editors.remove(id); look(id, null) }
    fun say(id: String, text: String?) = _state.update { it.copy(messages = if (text == null) it.messages - id else it.messages + (id to text)) }
    fun sayLetter(text: String?) = _state.update { it.copy(letterNews = text) }
    fun sayList(text: String?) = _state.update { it.copy(listMessage = text) }
    fun changed() = _state.update { it.copy(changes = it.changes + 1) }

    /** Diseños que se abren por «Repartir». */
    private val spreads = mutableSetOf<String>()
    fun takeSpread(id: String): Boolean = spreads.remove(id)
    fun seen() = _state.update { it.copy(created = null) }

    /** Se eligen varias fotos y se crea con ellas un diseño ya repartido. */
    fun collage(ui: CoroutineContext, name: () -> String) {
        if (_state.value.adding != null || _state.value.receiving || PhotoShelf.state.value.receiving || PhotoBacks.state.value.receiving) return sayList("Ya se está trayendo otra foto. Espera a que termine.")
        sayList(null)
        PhotoPicker.pickMany(Collages.MOST, { n -> _state.update { it.copy(adding = COLLAGE, receiving = true, gathering = n) } }) { paths, lost ->
            if (paths.isEmpty()) { _state.update { it.copy(adding = null, receiving = false, gathering = 0, listMessage = lostPhotos(lost)) }; return@pickMany }
            _state.update { it.copy(adding = COLLAGE, receiving = false) }
            work.launch(ui) {
                val r = try { PhotoRenders.one { DesignProjects.collage(name(), Designs.sizes[1], paths) } } catch (e: Exception) { Result.failure(IllegalStateException("No se ha podido hacer el collage. Tus fotos no han cambiado.")) }
                paths.forEach(PhotoExport::discard)
                val p = r.getOrNull()?.first; val x = r.exceptionOrNull(); val out = lostPhotos(lost + (r.getOrNull()?.second ?: (x as? DesignProjects.NoneFit)?.why).orEmpty())
                val one = if (p != null && p.page.items.size < 2) "Con una sola foto no hay nada que repartir: puedes poner más en «Añadir»." else null
                val news = listOfNotNull(out, one, x?.message.takeIf { x !is DesignProjects.NoneFit }).joinToString(" ").ifEmpty { null }
                if (p != null) { if (one == null) spreads += p.id; say(p.id, news) }
                _state.update { it.copy(adding = null, gathering = 0, created = p?.id, listMessage = if (p == null) news else listOfNotNull("Collage creado: ${p.name}.", out).joinToString(" "), changes = it.changes + 1) }
            }
        }
    }

    /** [into]: dónde va la foto. */
    fun pick(id: String, ui: CoroutineContext, into: DesignSpot? = null) {
        if (_state.value.receiving || _state.value.collaging || PhotoShelf.state.value.receiving || PhotoBacks.state.value.receiving) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null)
        PhotoPicker.pick(false, { _state.update { it.copy(adding = id, receiving = true) } }) { path, err ->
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

    /** Pone en la página [page] del diseño [id] una copia del recorte [c]. */
    fun paste(id: String, c: CutClip.Clip, page: Int, ui: CoroutineContext) {
        if (_state.value.adding != null) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null); _state.update { it.copy(adding = id, receiving = false) }
        work.launch(ui) { settle(id, DesignSpot(null, null, page, paste = c.item)) { DesignProjects.addCut(id, c) } }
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
        _state.update { it.copy(adding = it.adding.takeIf { a -> a != id }, changes = it.changes + 1) }
        // De un diseño ya borrado no hay nada que decir.
        if (problem != null && DesignProjects.exists(id)) say(id, problem)
    }

    /** Guarda en «Mi estilo», como logo, la imagen que hace [make] con el diseño [id]. */
    fun keepLogo(id: String, page: DesignPage, ui: CoroutineContext, make: suspend () -> Result<String>) {
        if (_state.value.keeping != null) return say(id, "Se está guardando otro logo. Espera a que termine.")
        say(id, null); _state.update { it.copy(keeping = id) }
        work.launch(ui) {
            val made = try { make() } catch (e: Exception) { Result.failure(e) }
            val r = made.mapCatching { path -> try { PhotoRenders.one { DesignKit.bringLogo(path) }.getOrThrow() } finally { PhotoExport.discard(path) } }
            val problem = r.fold({ DesignKit.addLogo(it) }, { it.message ?: "No se ha podido guardar el logo." }); val file = r.getOrNull()?.file.takeIf { problem == null }
            _state.update { it.copy(keeping = null, kept = if (file == null) it.kept else it.kept + (id to (page to file))) }; say(id, problem ?: "Guardado en Mi estilo. Lo tienes en «Añadir» para ponerlo en otros diseños.")
        }
    }

    /** Añade un logo a «Mi estilo». El aviso, si lo hay, va con el nombre de su carpeta. */
    fun pickLogo(ui: CoroutineContext) {
        val id = DesignKit.ID
        if (_state.value.adding != null || _state.value.receiving || PhotoShelf.state.value.receiving || PhotoBacks.state.value.receiving) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null)
        PhotoPicker.pick(false, { _state.update { it.copy(adding = id, receiving = true) } }) { path, err ->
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

    /** Copia de [p] con [pages], el mismo diseño en otra medida. Si su editor sigue abierto, [State.adapted] la lleva; si no, se dice donde se vaya a ver: en la vista previa, si espera tras el bloqueo, o en la lista. */
    fun adapt(p: DesignProject, pages: List<DesignPage>, what: String, ui: CoroutineContext) {
        if (p.id in _state.value.copying) return
        say(p.id, null); _state.update { it.copy(copying = it.copying + p.id) }
        work.launch(ui) {
            val r = try { PhotoRenders.one { DesignProjects.duplicate(p, pages = pages, what = Designs.cut(what, 30)) } } catch (e: Exception) { Result.failure(IllegalStateException("No se ha podido crear la copia. El original no ha cambiado.")) }
            val c = r.getOrNull(); val open = p.id in editors; val back = !open && looking(p.id) != null; val news = c?.let { "Copia creada: ${it.name}." } ?: r.exceptionOrNull()?.message
            _state.update { it.copy(copying = it.copying - p.id, adapted = if (c != null && open) p.id to c else it.adapted, listMessage = if (open || back) it.listMessage else news, changes = it.changes + 1) }
            if (back || open && c == null) say(p.id, news)
        }
    }
    fun opened() = _state.update { it.copy(adapted = null) }

    /** El diseño que se está esperando en la pantalla de plantillas. Solo en el hilo de la interfaz. */
    private var awaited = 0
    /** Se entra o se sale de elegir plantilla para una foto: lo que aún se esté haciendo ya no se abre solo; al acabar se dice en la lista. */
    fun restart() { awaited++; _state.update { it.copy(made = null, photoNews = null) } }
    fun forgetPhotoNews() = _state.update { it.copy(photoNews = null) }
    fun seenMade() = _state.update { it.copy(made = null) }

    /**
     * Un diseño nuevo con [pages] y la foto del proyecto [photo], tal como está ahora con todo lo que lleva encima, en su hueco ([hole]). Es una copia: cambiar
     * después la foto no cambia el diseño. Si algo falla no queda un diseño a medias.
     */
    fun withPhoto(photo: String, name: String, pages: List<DesignPage>, ui: CoroutineContext, ink: PhotoInk) {
        if (_state.value.making != null) return
        val turn = ++awaited; _state.update { it.copy(making = photo, made = null, photoNews = null) }
        work.launch(ui) {
            var temp: String? = null; var done: DesignProject? = null; var why: String? = null
            try {
                val (e, unsaved) = PhotoProjects.open(photo); val p = e.project?.takeIf { e.problem == null }
                if (p == null) why = e.problem else if (unsaved != null) why = "La foto tiene cambios sin guardar. $unsaved" else if (pages.hole() == null) why = "Esa plantilla no tiene sitio para una foto."
                else {
                    val r = PhotoExport.render(p, ExportSize.LARGE, ExportQuality.HIGH, ink = ink); temp = r.path; why = r.error
                    if (r.path != null) {
                        val d = PhotoRenders.one { DesignProjects.createWith(name, pages, r.path) }.getOrThrow(); done = d
                        d.pages.indexOfFirst { q -> q.items.any { it.file != null } }.takeIf { it >= 0 }?.let { see(d.id, d.pages[it].pid) }; r.note?.let { say(d.id, it) }
                    }
                }
            } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (x: Exception) { why = x.message }
            temp?.let(PhotoExport::discard)
            val d = done; val here = turn == awaited; val no = why ?: "No se ha podido hacer el diseño. La foto no ha cambiado."
            _state.update { s -> s.copy(making = null, made = if (here && d != null) photo to d.id else s.made, photoNews = if (here && d == null) photo to no else s.photoNews,
                listMessage = if (here) s.listMessage else if (d != null) "Diseño creado con tu foto: ${d.name}." else "No se ha podido hacer el diseño con tu foto. $no", changes = s.changes + 1) }
        }
    }

    fun delete(id: String, ui: CoroutineContext) {
        if (id in _state.value.deleting) return
        PhotoExporter.forget(id); DesignProjects.dropUnsaved(id); drafts.remove(id); seen.remove(id); look(id, null)
        _state.update { it.copy(deleting = it.deleting + id, messages = it.messages - id, listMessage = null) }
        work.launch(ui) {
            val ok = try { PhotoRenders.one { DesignProjects.delete(id) } } catch (e: Exception) { false }
            _state.update { it.copy(deleting = it.deleting - id, listMessage = if (ok) it.listMessage else "No se ha podido borrar del todo. Vuelve a intentarlo.", changes = it.changes + 1) }
        }
    }
}
