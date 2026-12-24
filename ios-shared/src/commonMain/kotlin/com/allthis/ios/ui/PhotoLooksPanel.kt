package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportSize
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoLook
import com.allthis.ios.data.PhotoLooks
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.RawLook
import com.allthis.ios.data.RenderPlan
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.random.Random

/** [base] es el cuadrado del centro de [p], reducido: su lado es el lado corto de la foto, y la nitidez y el ruido van a esa escala. */
internal fun samplePlan(base: Pair<Int, Int>, p: PhotoProject, e: PhotoEdit) = PhotoGeometry.plan(base.first, base.second, e, whole = maxOf(base.first, base.second, minOf(p.width, p.height)))

/** Muestras de unos ajustes sobre la propia foto, dibujadas a partir de una reducción (no de la foto entera cada vez). */
@Composable
internal fun rememberSamples(p: PhotoProject, retry: Int, looks: List<Pair<String, PhotoEdit>>, raw: RawLook = RawLook()): State<Map<String, ImageBitmap>> {
    return rememberSamplesOf(p.id, listOf(retry, raw), looks, { size, e -> samplePlan(size, p, e) }) { PhotoProjects.renderSmall(p, PhotoEdit(aspect = "1:1", raw = raw), 160, 0.85f, it) == null }
}

/** Las mismas muestras sobre cualquier imagen pequeña: [make] la escribe donde se le dice, fuera del hilo principal. [key]: cuándo hay que hacerla otra vez. */
@Composable
internal fun rememberSamplesOf(id: String, key: Any?, looks: List<Pair<String, PhotoEdit>>, plan: (Pair<Int, Int>, PhotoEdit) -> RenderPlan, make: (String) -> Boolean): State<Map<String, ImageBitmap>> {
    val ui = LocalUiContext.current
    return produceState(emptyMap(), id, key, looks) { withContext(ui) {
        if (looks.isEmpty()) return@withContext
        val base = AppDisk.caches() + "/editor-base-$id-${Random.nextInt(1_000_000)}.jpg"
        try {
            val size = PhotoRenders.one { if (make(base)) PhotoEngine.size(base) else null } ?: return@withContext
            looks.forEach { (key, e) ->
                val img = PhotoRenders.one {
                    val out = AppDisk.caches() + "/editor-muestra-$id.jpg"
                    val err = PhotoEngine.render(base, plan(size, e), 0.85f, out)
                    (if (err == null) PhotoProjects.bytesOf(out)?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } else null).also { AppDisk.delete(out) }
                }
                if (img != null) value = value + (key to img)
            }
        } finally { AppDisk.delete(base) }
    } }
}

/** Cómo está «Mis ajustes». Lo guarda la pantalla, para no perder lo que esté a medias. */
internal class LooksUi {
    var naming by mutableStateOf<String?>(null)
    /** Lo que se va a guardar: lo que había al pedirlo. Un vídeo puede seguir y pasar a otro trozo mientras se escribe el nombre. */
    var kept = PhotoEdit(); private set
    fun name(e: PhotoEdit) { kept = e; naming = "" }
    var toDelete by mutableStateOf<PhotoLook?>(null)
    var news by mutableStateOf<String?>(null)
    private val saved by lazy { mutableStateOf(PhotoLooks.load()) }
    /** Se leen al abrir la ficha por primera vez. */
    var looks: Result<List<PhotoLook>> get() = saved.value; set(v) { saved.value = v }
    fun done(r: Result<List<PhotoLook>>, ok: String) { news = r.exceptionOrNull()?.message ?: ok; if (r.isSuccess) looks = r }
}

/** Cómo se dicen las cosas según sea una foto o un vídeo. */
internal data class LooksWords(val copy: String, val copied: String, val empty: String)
private val photoLooks = LooksWords("Copiar los ajustes de esta foto", "Copiados. Abre otra foto y pégalos aquí.", "Guarda el color, el filtro y los efectos de esta foto para usarlos en otras. El recorte y las zonas no cambian.")

/** Ajustes propios: copiar los de esta foto, pegarlos en otra o guardarlos con nombre. El recorte, los giros y las zonas no entran. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LooksPanel(p: PhotoProject, e: PhotoEdit, retry: Int, on: LooksUi, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    LookChoices(on, e.look().clamped(), { it }, photoLooks, { rememberSamples(p, retry, it, e.raw) }) { change(e.wearing(it)); commit() }
}

/** Falso si [l] no lleva nada de lo que se puede poner aquí: ponerlo solo quitaría lo que hay. */
private fun fits(l: PhotoEdit, fit: (PhotoEdit) -> PhotoEdit) = l == PhotoEdit() || fit(l) != PhotoEdit()
/** Las muestras que hacen falta: lo que se pondría de cada uno, no lo que lleva guardado. */
internal fun lookSamples(l: List<PhotoLook>, fit: (PhotoEdit) -> PhotoEdit) = l.filter { fits(it.edit, fit) }.map { "${it.id}" to fit(it.edit) }

/** [mine]: lo que lleva ahora. [fit]: lo que de verdad se pondría de unos ajustes guardados. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LookChoices(on: LooksUi, mine: PhotoEdit, fit: (PhotoEdit) -> PhotoEdit, words: LooksWords, samplesOf: @Composable (List<Pair<String, PhotoEdit>>) -> State<Map<String, ImageBitmap>>, put: (PhotoEdit) -> Unit) {
    val looks = on.looks
    val copied by PhotoLooks.copied.collectOnUi()
    val any = mine != PhotoEdit()
    fun none(l: PhotoEdit) = !fits(l, fit)
    fun wear(l: PhotoEdit) { on.news = null; put(fit(l)) }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Guardar estos ajustes", { on.name(mine) }, Modifier.heightIn(min = 48.dp).testTag("editor-ajustes-guardar"), icon = AllThisIcons.Add, enabled = any && looks.isSuccess)
        SubtleButton("Copiar", { PhotoLooks.copy(mine); on.news = words.copied }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = words.copy }.testTag("editor-ajustes-copiar"), icon = AllThisIcons.Copy, enabled = any)
        SubtleButton("Pegar", { copied?.let(::wear) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Pegar los ajustes copiados" }.testTag("editor-ajustes-pegar"), enabled = copied.let { it != null && !none(it) && fit(it) != mine })
    }
    looks.exceptionOrNull()?.message?.let { why ->
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(why, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-ajustes-problema"))
            SubtleButton("Reintentar", { on.news = null; on.looks = PhotoLooks.load() }, Modifier.heightIn(min = 48.dp).testTag("editor-ajustes-reintentar"))
        }
    }
    on.news?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-ajustes-aviso")) }
    val list = looks.getOrNull().orEmpty()
    if (list.isEmpty() && looks.isSuccess) Text(words.empty, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-ajustes-vacio"))
    val samples by samplesOf(remember(list) { lookSamples(list, fit) })
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        list.forEach { l -> val none = none(l.edit); val worn = !none && fit(l.edit) == mine
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.md)).background(if (worn) AllThisColors.SageContainer else AllThisColors.Surface).border(1.dp, if (worn) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.md)), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 56.dp).pressable(!none) { if (!worn) wear(l.edit) }.semantics(mergeDescendants = true) { role = Role.Button; selected = worn; contentDescription = "Poner los ajustes ${l.name}" }.padding(6.dp).testTag("editor-ajustes-${l.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(Radii.sm)).background(AllThisColors.SurfaceSubtle)) { samples["${l.id}"]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                    Column {
                        Text(l.name, style = MaterialTheme.typography.bodyLarge, color = if (worn) AllThisColors.SageDeep else if (none) AllThisColors.InkSoft else AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (none) Text("Solo para fotos", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
                Box(Modifier.size(48.dp).clip(CircleShape).pressable { on.toDelete = l }.semantics { contentDescription = "Borrar los ajustes ${l.name}"; role = Role.Button }.testTag("editor-ajustes-borrar-${l.id}"), contentAlignment = Alignment.Center) {
                    Icon(AllThisIcons.Delete, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** Los diálogos de «Mis ajustes». Van en la pantalla y no en el panel: al abrirse el teclado el panel puede cambiar de sitio, y el campo perdería el foco. */
@Composable
internal fun LooksDialogs(on: LooksUi) {
    on.naming?.let { n ->
        AlertDialog(
            onDismissRequest = { if (n.isEmpty()) on.naming = null },
            title = { Text("Nombre de los ajustes") },
            text = { AllThisTextField(n, { on.naming = Designs.cut(it, 40) }, "Nombre", Modifier.testTag("editor-ajustes-nombre")) },
            confirmButton = { TextButton({ on.naming = null; on.done(PhotoLooks.add(n, on.kept), "Guardados. Los tienes en todas tus fotos y vídeos.") }, Modifier.testTag("editor-ajustes-nombre-ok"), enabled = n.isNotBlank()) { Text("Guardar") } },
            dismissButton = { TextButton({ on.naming = null }) { Text("Cancelar") } },
        )
    }
    on.toDelete?.let { l ->
        AlertDialog(
            onDismissRequest = { on.toDelete = null },
            title = { Text("¿Borrar los ajustes «${l.name}»?") },
            text = { Text("No se puede deshacer. Las fotos y los vídeos que ya los llevan no cambian.") },
            confirmButton = { TextButton({ on.toDelete = null; on.done(PhotoLooks.remove(l.id), "Borrados.") }, Modifier.testTag("editor-ajustes-borrar-si")) { Text("Borrar") } },
            dismissButton = { TextButton({ on.toDelete = null }) { Text("Cancelar") } },
        )
    }
}

/** Qué ajustes poner en [n] fotos. */
@Composable
internal fun BatchLooksDialog(n: Int, onPick: (PhotoEdit) -> Unit, onClose: () -> Unit) {
    val looks = remember { PhotoLooks.load() }; val copied by PhotoLooks.copied.collectOnUi()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (n == 1) "Ajustes para 1 foto" else "Ajustes para $n fotos") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Sustituyen el color, el filtro y los efectos de cada foto. El recorte y las zonas no cambian, y se puede deshacer.", style = MaterialTheme.typography.bodyMedium)
                looks.exceptionOrNull()?.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink) }
                copied?.let { c -> LookChoice("Los copiados", "lote-ajustes-copiados") { onPick(c) } }
                looks.getOrNull().orEmpty().forEach { l -> LookChoice(l.name, "lote-ajustes-${l.id}") { onPick(l.edit) } }
                LookChoice("Quitar los ajustes", "lote-ajustes-quitar") { onPick(PhotoEdit()) }
                if (copied == null && looks.getOrNull()?.isEmpty() == true) Text("Para poner otros, abre una foto y, en Efectos › Mis ajustes, cópialos o guárdalos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        },
        confirmButton = { TextButton(onClose) { Text("Cancelar") } },
    )
}

@Composable
private fun LookChoice(label: String, tag: String, onClick: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle).pressable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 14.dp, vertical = 8.dp).testTag(tag), contentAlignment = Alignment.CenterStart) {
    Text(label, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
}

/** Tamaño, calidad y destino de [n] fotos. */
@Composable
internal fun BatchExportDialog(n: Int, onExport: (ExportSize, ExportQuality, Boolean) -> Unit, onClose: () -> Unit) {
    var size by remember { mutableStateOf(ExportSize.FULL) }; var quality by remember { mutableStateOf(ExportQuality.HIGH) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (n == 1) "Exportar 1 foto" else "Exportar $n fotos") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tamaño", style = MaterialTheme.typography.titleSmall); ChoiceChips(ExportSize.entries, size, { it.label }, { size = it })
                Text("Calidad del JPEG", style = MaterialTheme.typography.titleSmall); ChoiceChips(ExportQuality.entries, quality, { it.label }, { quality = it })
                Text("Las que tengan partes transparentes se guardan en PNG.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                LookChoice("Guardar en Fotos", "lote-a-fotos") { onExport(size, quality, true) }
                LookChoice("Compartir o guardar en Archivos", "lote-compartir") { onExport(size, quality, false) }
                Text("Se crean fotos nuevas, sin la ubicación ni los datos de la cámara.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        },
        confirmButton = { TextButton(onClose) { Text("Cancelar") } },
    )
}
