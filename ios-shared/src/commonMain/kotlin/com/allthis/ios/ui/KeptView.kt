package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.CutClip
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.Designs
import com.allthis.ios.data.KeptCuts
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.SizeFormat
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap

/** Las muestras de lo guardado: de una en una, y la foto entera solo se abre la primera vez. */
internal object KeptMini {
    const val SIDE = 240
    /** Null si su foto o su recorte no se pueden leer. */
    suspend fun of(k: KeptCuts.Kept): ImageBitmap? = PhotoRenders.one { try { if (there(k)) open(k) ?: draw(k) else null } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } }
    /** Una muestra no puede tapar que falta lo que se va a poner. */
    private fun there(k: KeptCuts.Kept) = k.clip().let { c -> listOfNotNull(c.item.file, c.item.cut).all { AppDisk.exists(c.from + "/" + it) } }
    private fun open(k: KeptCuts.Kept): ImageBitmap? { val f = KeptCuts.mini(k); return if (!AppDisk.exists(f)) null else PhotoProjects.bytesOf(f)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() }?.takeIf { it.width == SIDE && it.height == SIDE } }
    private fun draw(k: KeptCuts.Kept): ImageBitmap? {
        val (a, b) = k.item.halfBounds(); val x = Designs.scaled(k.item, 180f / maxOf(a, b, 1f) / 2); val p = DesignPage(200, 200, null, listOf(x.copy(id = 1, x = 100f, y = 100f))); val f = p.items[0].image ?: return null
        val photo = DesignImages.load(KeptCuts.ID, f, DesignImages.sides(p, SIDE / 200f).getValue(f)) ?: return null
        val out = DesignDraw.bitmap(p, SIDE, SIDE, opaque = false, images = { photo }) { error("Una foto no lleva texto") }
        photo.release(); out.freeze()
        // Si no se puede escribir, se enseña igual y se hará otra vez.
        encodeImage(out, png = true, quality = 100)?.let { AppDisk.writeBytes(KeptCuts.mini(k), it) }
        return out
    }
}

/** Los recortes y las fotos guardados; se vuelven a leer al entrar en cada sitio. */
@Composable
internal fun rememberKept(): KeptCuts.State { LaunchedEffect(Unit) { KeptCuts.look() }; return KeptCuts.state.collectOnUi().value }

private val tile = DesignPage(200, 200, null, listOf(DesignItem(1, DesignKind.IMAGE, 100f, 100f, 200f, 200f, file = "mini", fileW = KeptMini.SIDE, fileH = KeptMini.SIDE)))

/** Uno guardado, entero y con cuadros donde es transparente. */
@Composable
internal fun KeptView(k: KeptCuts.Kept, modifier: Modifier) {
    var pic by remember(k) { mutableStateOf<ImageBitmap?>(null) }; var bad by remember(k) { mutableStateOf(false) }; val ui = LocalUiContext.current
    LaunchedEffect(k) { withContext(ui) { val b = KeptMini.of(k); pic = b; bad = b == null } }
    Box(modifier.clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, RoundedCornerShape(Radii.md)).padding(4.dp), contentAlignment = Alignment.Center) {
        if (bad) Icon(AllThisIcons.Warning, "No se puede leer", tint = AllThisColors.InkMuted) else DesignPreview(tile, { pic }, Modifier.fillMaxSize())
    }
}
internal fun KeptCuts.Kept.says(n: Int) = (if (item.cut == null) "foto guardada" else "recorte guardado") + " ${n + 1}"

/** No se puede leer la lista: se dice y se puede volver a intentar. */
@Composable
internal fun KeptProblem(text: String) {
    DesignHint(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("guardados-problema"))
    SubtleButton("Volver a leer lo guardado", { KeptCuts.look() }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("guardados-releer"))
}

/** Los guardados, para poner una copia. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeptPanel(enabled: Boolean, onPick: (CutClip.Clip) -> Unit) { val s = rememberKept()
    s.problem?.let { KeptProblem(it) }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        s.list.orEmpty().forEachIndexed { n, k -> KeptView(k, Modifier.size(76.dp).alpha(if (enabled) 1f else 0.5f).pressable(enabled) { onPick(k.clip()) }.semantics { role = Role.Button; contentDescription = "Poner ${k.says(n)}" }.testTag("editor-guardado-$n")) }
    }
    DesignHint("Se quitan en «Mi estilo», en el inicio de AllEdit.")
}

/** La parte de «Mi estilo» con los recortes y las fotos guardados. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeptSection() {
    val s = rememberKept(); var letGo by remember { mutableStateOf<Long?>(null) }
    DisposableEffect(Unit) { onDispose { KeptCuts.hush() } }
    Text("Recortes y fotos guardados", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })
    s.problem?.let { KeptProblem(it) } ?: s.news?.takeIf { it.first == null }?.let { DesignHint(it.second, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("mi-estilo-guardados-aviso")) }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        s.list.orEmpty().forEachIndexed { n, k ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                KeptView(k, Modifier.size(96.dp).semantics { contentDescription = k.says(n).replaceFirstChar(Char::uppercase) }.testTag("mi-estilo-guardado-$n"))
                SubtleButton("Quitar", { letGo = k.id }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar ${k.says(n)}" }.testTag("mi-estilo-guardado-quitar-$n"), icon = AllThisIcons.Delete)
            }
        }
    }
    if (!s.list.isNullOrEmpty()) DesignHint("${s.list.size} de ${KeptCuts.MOST} · ocupan ${SizeFormat.bytes(s.bytes)}", Modifier.testTag("mi-estilo-guardados-ocupan"))
    DesignHint("Para guardar uno, toca una foto puesta en un diseño, una foto o un vídeo y entra en «Recortar». Caben ${KeptCuts.MOST}. No van en las copias de AllThis.")
    letGo?.let { k ->
        AlertDialog(
            onDismissRequest = { letGo = null },
            title = { Text("¿Quitar de Guardados?") },
            text = { Text("No se puede deshacer. Los proyectos que ya lo llevan no cambian, y tu fototeca tampoco.") },
            confirmButton = { TextButton({ letGo = null; KeptCuts.remove(k) }, Modifier.testTag("mi-estilo-guardado-quitar-si")) { Text("Quitar") } },
            dismissButton = { TextButton({ letGo = null }) { Text("Cancelar") } },
        )
    }
}
