package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.SizeFormat
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoRequest
import com.allthis.ios.data.VideoSize
import com.allthis.ios.data.VideoSizes
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.VideoWeight
import kotlin.math.roundToInt

/** [ask]: el tamaño y la calidad elegidos; si con la forma de ahora ese tamaño no cabe, se usa el mayor que quepa, y se dice. */
@Composable
internal fun VideoExportPanel(desk: VideoDesk, state: ExportState?, busy: Boolean, ask: VideoRequest, onAsk: (VideoRequest) -> Unit, start: (VideoRequest) -> Unit) {
    val p = desk.project; val fit = remember(p.history) { VideoSizes.fitting(p.edit, p.sources) }
    val r = if (ask.size in fit) ask else ask.copy(size = fit.last()); val whole = remember(p.history) { VideoPlan.of(p.edit, p.sources) }; val plan = remember(p.history, r.size) { VideoPlan.of(p.edit, p.sources, exact = r.size.short) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExportStatus(state, busy) { start(it as? VideoRequest ?: r) }
        if (plan == null || whole == null) Text("No hay nada que exportar. Añade un vídeo.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
        else {
            val fps = (VideoTime.SECOND / plan.frame.toDouble()).roundToInt()
            Text("${plan.width} × ${plan.height} · ${VideoTime.text(plan.duration)} · $fps fotogramas por segundo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.semantics { contentDescription = "${plan.width} por ${plan.height} píxeles, dura ${VideoTime.spoken(plan.duration)}, $fps fotogramas por segundo" }.testTag("editor-medidas"))
            Text("Peso estimado: ${SizeFormat.bytes(VideoSizes.bytes(plan, r.weight, VideoSizes.sounds(plan, p.sources)))}. El real puede ser bastante distinto; se dice al terminar.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("video-peso"))
            VideoSizes.stretched(plan, whole, p.sources)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("video-ampliar")) }
        }
        PrimaryButton("Guardar en Fotos", { start(r.copy(toPhotos = true)) }, Modifier.fillMaxWidth().testTag("editor-a-fotos"), enabled = !busy && plan != null, icon = AllThisIcons.Video)
        SubtleButton("Compartir o guardar en Archivos", { start(r.copy(toPhotos = false)) }, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("editor-compartir"), icon = AllThisIcons.Share, enabled = !busy && plan != null)
        if (plan != null) {
            Pick("Tamaño", fit, r.size, { it.label }, { "video-tamano-${it.key}" }) { onAsk(r.copy(size = it)) }
            val out = VideoSize.entries - fit.toSet()
            if (out.isNotEmpty()) Text("Con esta forma no cabe en ${out.joinToString(" ni en ") { it.label }}: el lado largo pasaría de ${VideoPlan.SIDE} píxeles. Puedes cambiar la forma en Encuadre.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("video-tamano-falta"))
            Pick("Calidad y peso", VideoWeight.entries, r.weight, { it.label }, { "video-calidad-${it.key}" }) { onAsk(r.copy(weight = it)) }
            Text(r.weight.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("video-calidad-nota"))
        }
        Text("Deja AllThis abierta mientras exporta: si sales a otra app o bloqueas el iPhone, iOS puede cortarlo y habría que repetir. Dentro de AllThis puedes seguir haciendo otras cosas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text("Se crea un vídeo nuevo; los originales no cambian. Los vídeos HDR salen con color normal, y el sonido, en estéreo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}

/** Una opción entre varias, todas a la vista: con letra grande saltan de línea. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Pick(title: String, options: List<T>, selected: T, label: (T) -> String, tag: (T) -> String, onPick: (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { o -> Toggle(label(o), o == selected, tag(o), radio = true) { onPick(o) } } }
}
