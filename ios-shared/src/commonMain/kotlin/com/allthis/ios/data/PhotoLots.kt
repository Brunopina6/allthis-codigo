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

/** Lo mismo en varias fotos: ponerles unos ajustes o exportarlas. Vive fuera de la pantalla: salir no lo deja a medias. */
internal object PhotoLots {
    /** Con este nombre va en la cola de exportación; los proyectos empiezan por «p» y los diseños por «d». */
    const val EXPORT = "lote"

    /** [undo]: cada foto cambiada y cómo quedó, para poder volver atrás de una vez. */
    data class State(val working: Boolean = false, val message: String? = null, val undo: Map<String, EditHistory> = emptyMap(), val changes: Int = 0)

    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    /** Se cierra el aviso, y con él la vuelta atrás. */
    fun clear() = _state.update { if (it.working) it else State(changes = it.changes) }
    /** Se deja la lista: lo que aún se puede deshacer espera; un aviso sin más, no. */
    fun left() { if (_state.value.undo.isEmpty()) clear() }

    /** Borradas mientras un lote estaba en marcha: ni se tocan ni se exportan ni cuentan como fallo. Todo en el hilo de la interfaz. */
    private val gone = mutableSetOf<String>()
    fun forget(id: String) { gone += id; _state.update { it.copy(undo = it.undo - id) } }
    /** No se pudo borrar: sigue ahí. */
    fun back(id: String) { gone -= id }

    private fun photos(n: Int) = if (n == 1) "1 foto" else "$n fotos"

    /** Pone [look] en cada foto, en un paso de su historial. El recorte y los giros de cada una se quedan. */
    fun dress(ids: List<String>, look: PhotoEdit, ui: CoroutineContext) { val was = _state.value.undo
        each(ids, ui, { p -> p.history.push(p.history.current.wearing(look)) }) { done, same, _, bad ->
            // Si no ha cambiado ninguna, lo de antes aún se puede deshacer.
            State(message = listOfNotNull(if (done.isNotEmpty()) "Ajustes puestos en ${photos(done.size)}." else null, if (same > 0) "${photos(same)} ya ${if (same == 1) "los tenía" else "los tenían"}." else null, bad).joinToString(" "), undo = done.ifEmpty { was })
        }
    }

    /** Vuelve atrás lo último puesto, menos en las fotos que se hayan editado después. Las que fallen se pueden reintentar. */
    fun undo(ui: CoroutineContext) { val was = _state.value.undo; if (was.isEmpty()) return
        each(was.keys.toList(), ui, { p -> if (was[p.id]?.let { it.at == p.history.at && it.states == p.history.states.take(it.at + 1) } == true) p.history.undo() else p.history }) { done, same, failed, bad ->
            State(message = listOfNotNull(if (done.isNotEmpty()) "${photos(done.size)} como antes." else null, if (same > 0) "${photos(same)} no ${if (same == 1) "cambia: la has" else "cambian: las has"} editado después." else null, bad).joinToString(" "), undo = was.filterKeys { it in failed })
        }
    }

    private fun each(ids: List<String>, ui: CoroutineContext, next: (PhotoProject) -> EditHistory, say: (done: Map<String, EditHistory>, same: Int, failed: Set<String>, bad: String?) -> State) {
        if (_state.value.working || ids.isEmpty()) return
        _state.update { it.copy(working = true, message = null) }
        work.launch(ui) {
            val done = mutableMapOf<String, EditHistory>(); val bad = mutableMapOf<String, String>(); var same = 0
            // Leer, cambiar y guardar va seguido en el hilo de la interfaz, como el editor y las exportaciones terminadas: nadie escribe
            // en medio. Y en la cola de los dibujos, como borrar: una foto borrada no vuelve a tener carpeta.
            for (id in ids) try {
                PhotoRenders.one { withContext(ui) {
                    if (id in gone) return@withContext
                    // Lo que quedó sin guardar en el editor también cuenta.
                    val (e, unsaved) = PhotoProjects.open(id); val p = e.project
                    if (p == null || e.problem != null || unsaved != null) { bad[id] = "${p?.name ?: "Una foto"}: ${e.problem ?: unsaved}"; return@withContext }
                    val h = next(p); if (h == p.history) { same++; return@withContext }
                    val err = PhotoProjects.save(p.copy(history = h, updatedAt = Store.now())).exceptionOrNull()?.message
                    if (err == null) { done[id] = h; PhotoExporter.edited(id); PhotoProjects.dropUnused(id, h) } else bad[id] = "${p.name}: $err"
                } }
            } catch (e: Exception) { bad[id] = "Una foto: no se ha podido cambiar" }
            val s = say(done, same, bad.keys, failed(bad.values)); _state.update { s.copy(message = s.message?.ifEmpty { null }, undo = s.undo - gone, changes = it.changes + 1) }
        }
    }

    /** Todas las que han fallado cuentan; se explican las dos primeras. */
    private fun failed(l: Collection<String>) = if (l.isEmpty()) null else "No se ha podido con ${photos(l.size)}. " + l.take(2).joinToString(" ") { it.trimEnd('.') + "." }

    private val words = ExportWords("Preparando las fotos…", { "Listas para compartir: $it." }, { "Guardadas en Fotos como fotos nuevas: $it. Las originales no han cambiado." })

    /** Exporta cada foto con lo que lleve puesto al empezar. Si una falla, las demás siguen y se dice cuál. */
    fun export(r: BatchRequest, ui: CoroutineContext, ink: PhotoInk? = null) {
        val made = mutableMapOf<String, Pair<String, ExportResult>>()
        PhotoExporter.start(EXPORT, r, ui, words, { _, kept -> kept.forEach { f -> made[f]?.let { (id, x) -> PhotoExporter.record(id, x) } } }, { f -> made[f]?.first in gone }) { cancelled, say ->
            val bad = mutableListOf<String>(); val at = Store.now()
            // Todas como están ahora, con lo que quedara sin guardar: lo que se cambie desde aquí se avisa.
            val chosen = r.ids.filter { it !in gone }.map { PhotoProjects.open(it).first }
            for ((n, e) in chosen.withIndex()) {
                if (cancelled()) break
                if (e.id in gone) continue
                say("Preparando la foto ${n + 1} de ${chosen.size}…")
                val p = e.project
                if (p == null || e.problem != null) { bad += "${p?.name ?: "Una foto"}: ${e.problem}"; continue }
                val x = try { PhotoExport.render(p, r.size, r.quality, cancelled, at + n, ink) } catch (t: Exception) { ExportResult(null, 0, 0, 0, "No se ha podido exportar.") }
                val f = x.path
                if (f != null) made[f] = e.id to x else if (e.id !in gone) bad += "${p.name}: ${x.error}"
            }
            if (cancelled()) { made.keys.forEach(PhotoExport::discard); return@start ExportResult(null, 0, 0, 0, PhotoExport.CANCELLED) }
            val (drop, paths) = made.keys.partition { made[it]?.first in gone }; drop.forEach(PhotoExport::discard)
            if (paths.isEmpty()) return@start ExportResult(null, 0, 0, 0, failed(bad) ?: "Las fotos elegidas ya no están.")
            val first = made.getValue(paths.first()).second
            ExportResult(first.path, first.width, first.height, first.bytes, null, failed(bad), paths.drop(1), what = { l -> "${photos(l.size)} · ${SizeFormat.bytes(l.sumOf { made[it]?.second?.bytes ?: 0L })}" })
        }
    }
}
