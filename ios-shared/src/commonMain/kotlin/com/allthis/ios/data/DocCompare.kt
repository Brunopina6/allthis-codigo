package com.allthis.ios.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/** Una comparación hecha: cuál es la anterior, cuál la nueva y qué cambia. */
data class Compared(val oldId: String, val newId: String, val result: DocDiffResult)
/**
 * [docId]: el documento desde el que se empezó. [otherId]: el elegido para comparar. [work]: qué se está haciendo, o null.
 * [locked]: el documento que pide contraseña; [wrong]: la escrita no lo abre.
 */
data class CompareState(val docId: String = "", val otherId: String? = null, val work: String? = null, val say: String? = null, val locked: String? = null, val wrong: Boolean = false, val done: Compared? = null, /** La que se dijo que es la nueva. */ val newId: String? = null, /** Lo elegido llegó cuando ya se estaba en otra cosa, y no se ha usado. */ val late: Boolean = false,
    /** Cómo va la revisión: cambios ya vistos, grupos desplegados y el que se está mirando en los originales. */
    val checked: Set<Int> = emptySet(), val opened: Set<ChangeGroup> = emptySet(), val look: Int? = null, /** En los originales, la página tal como es, y no su texto. */ val asPage: Boolean = false, internal val held: Held = Held())
/** Lo que solo vive aquí. [turn]: cada orden de la persona lo sube, y lo que llega tarde de una anterior no cuenta. */
class Held internal constructor(internal val turn: Int = 0, internal val pages: Map<String, PagedDoc> = emptyMap(), internal val keys: List<String> = emptyList())

/**
 * Compara dos documentos guardados. Los archivos solo se leen, y lo leído y el resultado viven en la memoria mientras la comparación
 * está abierta: no se guardan en ningún sitio. Las contraseñas tampoco.
 */
object DocCompare {
    private val now = MutableStateFlow(CompareState()); val state: StateFlow<CompareState> get() = now
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private var stop: () -> Unit = {}
    /** Una orden nueva: para lo que hubiera en marcha. Devuelve su turno. */
    private fun order(change: (CompareState) -> CompareState): Int { stop(); stop = {}; now.update { c -> val n = change(c); n.copy(held = Held(c.held.turn + 1, n.held.pages, n.held.keys)) }; return now.value.held.turn }

    fun can(d: DocItem) = canRead(d.mime) && d.path.isNotBlank()
    /** De un TIFF o un GIF solo se vería la primera imagen. */
    fun canRead(mime: String) = mime == "application/pdf" || mime == "text/plain" || isPhoto(mime)
    private fun isPhoto(mime: String) = mime.startsWith("image/") && mime != "image/tiff" && mime != "image/gif"
    const val KINDS = "Se comparan los PDF, también escaneados, las fotos de un documento y los archivos .txt."
    const val SAME = "Es el mismo archivo: no hay nada que comparar."

    /** Los que se pueden comparar con [d]; primero los que más se le parecen por referencia, nombre y categoría. */
    fun others(docs: List<DocItem>, d: DocItem): List<DocItem> {
        fun words(s: String) = TextNorm.normalize(s).split(' ', '-', '_', '.', '(', ')').filter { it.length > 2 && it.any { c -> c.isLetter() } }.toSet()
        val mine = words(d.title)
        fun like(o: DocItem): Int { val ref = d.reference.isNotBlank() && o.reference.trim().equals(d.reference.trim(), ignoreCase = true); return (if (ref) 8 else 0) + 2 * (words(o.title) intersect mine).size + if (o.category == d.category && d.category != "Otros") 1 else 0 }
        return docs.filter { it.id != d.id && can(it) }.sortedWith(compareByDescending<DocItem> { like(it) }.thenByDescending { it.updatedAt })
    }

    /** La pantalla se abre para [docId]: si ya había algo suyo, sigue. */
    fun open(docId: String) { if (now.value.docId != docId) order { CompareState(docId) } }
    /** Olvida todo lo leído. */
    fun close() { order { CompareState() } }
    fun choose(other: DocItem?) { order { CompareState(it.docId, other?.id, held = it.held) } }
    fun check(i: Int) = now.update { it.copy(checked = if (i in it.checked) it.checked - i else it.checked + i) }
    fun unfold(g: ChangeGroup) = now.update { it.copy(opened = it.opened + g) }
    fun look(i: Int?) = now.update { it.copy(look = i) }
    fun view(asPage: Boolean) = now.update { it.copy(asPage = asPage) }
    fun say(text: String?) { order { it.copy(say = text, work = null) } }
    fun cancel() { order { it.copy(work = null, locked = null, wrong = false) } }

    /** Trae la otra versión, de la cámara, de Fotos o de Archivos ([source]). [from], [turn0]: el documento y el turno que había al pedirla. Va se guarda en Documentos, como cualquier otro. [main]: el hilo en el que se cambian los datos. */
    fun bring(store: Store, main: CoroutineContext, from: String, turn0: Int, p: String, given: String, source: String) {
        fun drop() { runCatching { Device.delete(p) } }
        // Una foto de iCloud puede llegar cuando la persona ya está en otra cosa: no se le quita lo que tiene delante, y se le dice.
        val c0 = now.value
        if (c0.docId != from || c0.held.turn != turn0 && (c0.otherId != null || c0.work != null)) { drop(); now.update { if (it.docId.isEmpty()) it else it.copy(late = true) }; return }; val id = now.value.docId; val name = given.substringAfterLast('/').substringAfterLast('\\')
        if (!canRead(Docs.mime(name))) { drop(); say(KINDS); return }
        if ((AppDisk.size(p) ?: 0) > Docs.MAX_BYTES) { drop(); say("El archivo es demasiado grande (más de 200 MB)."); return }
        val turn = order { it.copy(work = "Guardando la copia…", say = null) }
        // Si se cancela antes de guardarla, no se guarda.
        val work = scope.launch(main) {
            val bytes = withContext(Dispatchers.Default) { FileIo.readBytes(p) }; val r = Docs.import(store, bytes, name, source)
            val doc = when (r) { is Docs.Imported.Added -> { Docs.runOcr(store, r.doc.id); r.doc }; is Docs.Imported.Duplicate -> r.existing; is Docs.Imported.Failed -> null }
            now.update { c -> if (c.held.turn != turn) c else if (doc == null) c.copy(work = null, say = (r as Docs.Imported.Failed).reason) else if (doc.id == id) c.copy(work = null, say = SAME) else CompareState(id, doc.id, held = c.held) }
        }
        // También si se cancela antes de empezar.
        work.invokeOnCompletion { drop() }; stop = { work.cancel() }
    }

    /** Lee los dos y los compara. Lo que ya se había leído no se vuelve a leer. */
    fun start(old: DocItem, new: DocItem) {
        val base = CompareState(now.value.docId, if (old.id == now.value.docId) new.id else old.id, newId = new.id)
        if (old.sha256.isNotEmpty() && old.sha256 == new.sha256) { order { base.copy(say = SAME, held = it.held) }; return }
        val tried = now.value.locked; val turn = order { base.copy(work = "Abriendo los documentos…", held = it.held) }
        val work = scope.launch {
            val me = coroutineContext; val t0 = Store.now()
            fun put(s: CompareState) { me.ensureActive(); now.update { if (it.held.turn == turn) s.copy(held = it.held, late = it.late) else it } }
            try {
                for ((d, which) in listOf(old to "la anterior", new to "la nueva")) {
                    val held = now.value.held; if (held.turn != turn) return@launch; if (held.pages[d.id]?.pages?.none { it.failed } == true) continue
                    val r = read(d, held.keys, { n, all -> put(base.copy(work = "Leyendo $which: página $n de $all")) }) { me.ensureActive() }
                    when (r) {
                        is PagedRead.Ok -> if (r.doc.hasText) now.update { if (it.held.turn == turn) it.copy(held = Held(turn, it.held.pages + (d.id to r.doc), it.held.keys)) else it } else return@launch put(base.copy(say = if (r.doc.pages.any { it.failed }) "No se ha podido leer «${d.title}». Prueba otra vez." else "No se ha encontrado texto en «${d.title}». Si es una foto o un escaneo, prueba con otra más nítida, recta y con buena luz."))
                        PagedRead.Locked -> return@launch put(base.copy(locked = d.id, wrong = d.id == tried))
                        is PagedRead.Failed -> return@launch put(base.copy(say = "«${d.title}»: ${r.reason}"))
                    }
                }
                put(base.copy(work = "Comparando…")); val got = now.value.held.pages; val a = got[old.id] ?: return@launch; val b = got[new.id] ?: return@launch
                val r = DocDiff.compare(a, b) { me.ensureActive() }; put(base.copy(done = Compared(old.id, new.id, r)))
                TechLog.event("comparar", "hecho", "${a.pages.size} y ${b.pages.size} páginas, ${Store.now() - t0} ms")
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                TechLog.event("comparar", "error", e::class.simpleName.orEmpty()); put(base.copy(say = "No se ha podido comparar. Los documentos siguen como estaban."))
            }
        }
        stop = { work.cancel() }
    }

    /** Un .txt no tiene páginas que enseñar. */
    fun hasImage(d: DocItem) = d.mime != "text/plain"
    /** Tarda: fuera del hilo de la interfaz. No se guarda en ningún sitio. */
    fun image(d: DocItem, number: Int): ByteArray? { if (!FileIo.exists(d.path)) return null; val photo = isPhoto(d.mime); val keys = now.value.held.keys
        return PdfText.image(d.path, number, photo, keys) ?: if (photo) null else PdfPasswords.remembered()?.let { PdfText.image(d.path, number, false, PdfPasswords.candidates(it)) } }

    /** La contraseña del que la pide. Solo se usa mientras dura la comparación. */
    fun password(typed: String, old: DocItem, new: DocItem) { order { it.copy(held = Held(it.held.turn, it.held.pages, (PdfPasswords.candidates(typed) + it.held.keys).distinct())) }; start(old, new) }

    private fun read(d: DocItem, keys: List<String>, onPage: (Int, Int) -> Unit, check: () -> Unit): PagedRead {
        if (!FileIo.exists(d.path)) return PagedRead.Failed("no se encuentra el archivo en este iPhone.")
        if (isPhoto(d.mime)) return PdfText.picture(d.path, onPage, check)
        // Uno guardado sin su extensión se reconoce por dentro.
        if (d.mime == "application/pdf" || (d.mime != "text/plain" && FileIo.readBytes(d.path)?.let { it.size > 4 && it.decodeToString(0, 5) == "%PDF-" } == true)) {
            val r = PdfText.read(d.path, keys, onPage, check)
            // La del Llavero solo se saca si hace falta.
            return if (r != PagedRead.Locked) r else PdfPasswords.remembered()?.let { PdfText.read(d.path, PdfPasswords.candidates(it), onPage, check) } ?: r
        }
        if (d.size > DocPages.MAX_TEXT) return PagedRead.Failed("es un texto demasiado grande (más de 5 MB).")
        return FileIo.readBytes(d.path)?.let(DocPages::decode)?.let { PagedRead.Ok(PagedDoc.plain(it)) } ?: PagedRead.Failed("no se ha podido leer como texto.")
    }
}
