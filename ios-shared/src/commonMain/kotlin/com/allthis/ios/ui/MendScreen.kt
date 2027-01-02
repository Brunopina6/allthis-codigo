package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BrushMask
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.ItemMend
import com.allthis.ios.data.PhotoClone
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoMends
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.files
import com.allthis.ios.data.mended
import com.allthis.ios.data.photoFile
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

// Fotomontaje: retocar una foto puesta encima, con los mismos pinceles que la foto principal.

internal enum class MendTab(val label: String) { ERASE("Borrar"), CLONE("Clonar") }

/** Los retoques a medias de [item], de [id]. Hasta «Usar los retoques» no cambia nada en el proyecto. */
@Stable
internal class MendDesk(val id: String, val item: DesignItem) {
    val folder = DesignImages.folder(id, item.image!!)
    val photo = PhotoMends.project(id, folder, item)
    private var start by mutableStateOf<PhotoEdit?>(null)
    var history by mutableStateOf(EditHistory()); private set
    private var live by mutableStateOf<PhotoEdit?>(null)
    var shot by mutableStateOf<ImageBitmap?>(null)
    /** Por qué no se puede retocar, o no se ve. [again]: reintentarlo puede servir. */
    var problem by mutableStateOf<String?>(null); var again by mutableStateOf(false); var tries by mutableStateOf(0)
    var tab by mutableStateOf(MendTab.ERASE); var clone by mutableStateOf(CloneView()); var wipe by mutableStateOf(EraseView())
    /** Ver la foto sin retocar. */
    var before by mutableStateOf(false)
    var saving by mutableStateOf(false); var note by mutableStateOf<String?>(null)
    /** Lo que se ha escrito aquí: lo que al final no se use, se quita. */
    private val made = mutableSetOf<String>()

    val ready get() = start != null
    val edit get() = live ?: history.current
    /** Hay algo distinto que usar. */
    val fresh get() = start.let { it != null && it.clones != edit.clones }
    /** Hay algo que se perdería al salir. */
    val changed get() = fresh || wipe.marked
    fun open(l: List<PhotoClone>) { val e = PhotoEdit(clones = l).clamped(); start = e; history = EditHistory(listOf(e)) }
    fun change(e: PhotoEdit) { if (!saving) { live = e; note = null } }
    fun commit() { live?.let { history = history.push(it); live = null } }
    fun undo() { commit(); history = history.undo(); note = null }
    fun redo() { commit(); history = history.redo(); note = null }
    fun writes(f: String) { made += f; PhotoMends.using(f) }
    /** Deja de verse, quizá solo mientras AllThis está bloqueada: lo hecho se conserva y la foto se vuelve a abrir. */
    fun rest() { commit(); saving = false; shot = null }
    /** Se ha acabado con él. [kept]: los archivos que se ha quedado el proyecto. */
    fun end(kept: Collection<String> = emptyList()) { (made - kept.toSet()).forEach { AppDisk.delete("$folder/$it") }; made.clear(); AppDisk.delete(PhotoProjects.proxy(photo.id))
        start = null; history = EditHistory(); live = null; wipe = EraseView(); clone = CloneView(); saving = false }
}

private const val SIDE = 800
private const val CLEAR = "Esta foto tiene partes transparentes y al retocarla se perderían. Por ahora solo se pueden retocar fotos sin transparencia."
private const val GONE = "No se puede leer lo que habías retocado. Con «Quitar los retoques» vuelves a la foto original y puedes empezar otra vez."
private const val UNREAD = "No se puede leer la foto ahora."

/** Abre, dibuja y guarda, siempre fuera del hilo de la pantalla. */
@Composable
private fun MendWork(d: MendDesk, use: (String, ItemMend?) -> Unit) {
    val main = LocalUiContext.current; val put by rememberUpdatedState(use)
    LaunchedEffect(d, d.tries) { if (!d.ready) withContext(main) {
        val (l, why) = PhotoRenders.one {
            // Una copia retocada ya se miró la primera vez.
            val bare = d.item.copy(cut = null); val b = if (d.item.mend == null && DesignProjects.opensWhole(d.item.file!!)) DesignImages.load(d.id, bare.image!!, SIDE, "-retoque") ?: return@one null to UNREAD else null
            if (b != null) { val px = IntArray(b.width * b.height); b.readPixels(px); b.release(); if (px.any { it ushr 24 < 250 }) return@one null to CLEAR }
            PhotoMends.read(d.folder, d.item).let { it to if (it == null) GONE else null }
        }
        d.again = why == UNREAD; d.problem = why; if (l != null) d.open(l)
    } }
    // Si llegan varios trazos mientras se dibuja, solo cuenta el último.
    LaunchedEffect(d, d.tries) { withContext(main) { snapshotFlow { if (!d.ready) null else if (d.before) PhotoEdit() else d.edit }.conflate().collect { e ->
        if (e != null) { val (img, why) = shown("retoque", false) { PhotoProjects.renderSmall(d.photo, e, PhotoProjects.PREVIEW_SIDE, 0.9f, it) }; if (img != null) d.shot = img; d.again = why != null; d.problem = why }
    } } }
    LaunchedEffect(d, d.saving) { if (d.saving) withContext(main) {
        d.commit(); val l = d.history.current.clones; val from = d.item.photoFile!!
        if (l.isEmpty()) put(from, null) else {
            val plan = PhotoMends.planName(); val out = PhotoMends.copyName(from); d.writes(plan); d.writes(out)
            val why = PhotoRenders.one { /* Dibujar no se puede parar: si mientras tanto se ha dejado, lo escrito sobra. */ PhotoMends.bake(d.photo, l, plan, out).also { if (!isActive) { AppDisk.delete("${d.folder}/$plan"); AppDisk.delete("${d.folder}/$out") } } }
            if (why == null) put(out, ItemMend(from, plan, l.mapNotNull { it.patch?.file }.distinct())) else { d.note = why; d.saving = false }
        }
    } }
}

/** Clonar y borrar en la foto [item] del proyecto [id]. [use] recibe cómo cambia: la copia retocada, u otra vez la original. */
@Composable
internal fun MendScreen(id: String, item: DesignItem, onBack: () -> Unit, use: ((DesignItem) -> DesignItem) -> Unit) {
    // Sigue tras un bloqueo de AllThis, con lo que se llevara hecho.
    val d = rememberField(MendDesk(id, item), false, id, item.id, item.file).value; var ask by remember(d) { mutableStateOf(false) }
    // Si mientras tanto se ha puesto otra foto en ese sitio, estos retoques no son suyos.
    MendWork(d) { f, m -> var kept = emptyList<String>(); use { if (it.file == d.item.file) it.mended(f, m).also { n -> kept = n.files } else it }; d.end(kept) }
    DisposableEffect(d) { BrushMask.opened(); onDispose { d.rest(); BrushMask.closed() } }
    fun leave() { if (d.saving) d.saving = false else if (d.wipe.busy) d.wipe = d.wipe.copy(busy = false, asked = d.wipe.asked + 1, note = null) else if (d.changed) ask = true else { d.end(); onBack() } }
    OverrideBack { leave() }
    if (ask) AlertDialog({ ask = false }, title = { Text("¿Salir sin usar los retoques?") }, text = { Text("Lo que has hecho aquí se pierde. La foto se queda como estaba.") },
        confirmButton = { TextButton({ ask = false }, Modifier.testTag("retoque-seguir")) { Text("Seguir retocando") } }, dismissButton = { TextButton({ ask = false; d.end(); onBack() }, Modifier.testTag("retoque-salir")) { Text("Salir") } })
    Column(Modifier.fillMaxSize().testTag("retoque")) {
        ScreenTopBar("Retocar", ::leave)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth > maxHeight * 1.25f; val most = maxHeight * 0.44f
            val foot: @Composable () -> Unit = { MendFoot(d) }
            if (wide) Row(Modifier.fillMaxSize()) { MendCanvas(d, Modifier.weight(1f).fillMaxHeight()); Column(Modifier.weight(1f).fillMaxHeight()) { MendTools(d); MendPanel(d, Modifier.weight(1f)); foot() } }
            else Column(Modifier.fillMaxSize()) { MendCanvas(d, Modifier.weight(1f).fillMaxWidth()); MendTools(d); MendPanel(d, Modifier.heightIn(max = most)); foot() }
        }
    }
}

@Composable
private fun MendFoot(d: MendDesk) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
    d.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("retoque-nota")) }
    // Lo marcado no cuenta hasta borrarlo: se dice antes de darlo por hecho.
    if (d.fresh && d.wipe.marked && !d.wipe.busy) Text("Lo marcado en rojo aún no se ha borrado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).testTag("retoque-marcado"))
    PrimaryButton(if (d.saving) "Guardando…" else "Usar los retoques", { d.note = null; d.saving = true }, Modifier.fillMaxWidth().testTag("retoque-usar"), enabled = d.fresh && !d.saving && !d.wipe.busy && d.shot != null)
}

/** Deshacer y comparar: siempre a mano, debajo de la foto. */
@Composable
private fun MendTools(d: MendDesk) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
    val free = d.ready && !d.saving && !d.wipe.busy
    EditorAction(AllThisIcons.Undo, "Deshacer", d::undo, Modifier.testTag("retoque-deshacer"), enabled = free && d.history.canUndo)
    EditorAction(AllThisIcons.Undo, "Rehacer", d::redo, Modifier.testTag("retoque-rehacer"), enabled = free && d.history.canRedo, mirrored = true)
    Toggle("Ver la original", d.before, "retoque-original", enabled = free) { d.before = !d.before }
}

@Composable
private fun MendPanel(d: MendDesk, modifier: Modifier) = Column(modifier.verticalScroll(key(d.tab) { rememberScrollState() }).padding(vertical = 6.dp).testTag("retoque-panel"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    d.problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("retoque-error"))
        if (d.again) SubtleButton("Reintentar", { d.tries++ }, Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp).testTag("retoque-reintentar")) }
    if (!d.ready || d.saving) return@Column
    if (d.before) return@Column Text("Estás viendo la foto sin retocar. Quita «Ver la original» para seguir.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("retoque-viendo"))
    if (!d.wipe.busy) ToolChips(MendTab.entries, d.tab, { it.label }, { "retoque-${it.name.lowercase()}" }, { d.commit(); d.tab = it })
    when (d.tab) {
        MendTab.ERASE -> ErasePanel(d.photo, d.edit, d.wipe, { d.wipe }, { d.wipe = it }, d::change, d::commit) { marks ->
            // Mientras rellena se puede deshacer o pintar: lo hecho después manda.
            d.commit(); val h = d.history; val r = eraseFrom(d.photo, h.current, marks)
            if (d.history != h || d.edit != h.current) CHANGED else r.fold({ b -> val f = b.put(d.photo); if (f == null) NO_ROOM else { d.writes(f.file); d.change(h.current.copy(clones = h.current.clones + PhotoClone(0f, 0f, marks, patch = f)).clamped()); d.commit(); null } }, { it.message })
        }
        MendTab.CLONE -> ClonePanel(d.photo, d.edit, d.clone, { d.clone = it }, d::change, d::commit, alone = true)
    }
}

@Composable
private fun MendCanvas(d: MendDesk, modifier: Modifier) = Box(modifier.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
    val img = d.shot
    if (img == null) { if (d.problem == null) CircularProgressIndicator(Modifier.size(36.dp).testTag("retoque-cargando"), color = AllThisColors.Sage); return@Box }
    Box(Modifier.aspectRatio(img.width.toFloat() / img.height, matchHeightConstraintsFirst = false)) {
        Image(img, if (d.before) "La foto sin retocar" else "La foto que se retoca", Modifier.fillMaxSize().testTag("retoque-vista"), contentScale = ContentScale.Fit)
        if (!d.ready || d.before || d.saving) return@Box
        if (d.tab == MendTab.ERASE) EraseOverlay(d.photo, d.edit, img, d.wipe, { d.wipe = it }, { d.edit }, d::change, d::commit, Modifier.fillMaxSize())
        else CloneOverlay(d.photo, d.edit, img, d.clone, { d.clone = it }, { d.edit }, d::change, d::commit, Modifier.fillMaxSize())
    }
}
