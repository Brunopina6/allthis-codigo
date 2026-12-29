package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import com.allthis.ios.data.AppDisk
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.ios.data.PhotoDetail
import com.allthis.ios.data.PhotoFx
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoProjects

/** Color de un trozo de vídeo: los mismos filtros, controles y ajustes guardados que en las fotos. */
internal enum class VideoColorPart(val label: String) { FILTERS("Filtros"), COLOR("Ajustar"), LOOKS("Mis ajustes") }

private val videoLooks = LooksWords("Copiar los ajustes de este trozo", "Copiados. Pégalos en otro trozo, o en una foto.", "Guarda el color y el filtro de este trozo para usarlos en otros vídeos y en tus fotos.")

@Composable
internal fun VideoColorPanel(desk: VideoDesk, part: VideoColorPart, onPart: (VideoColorPart) -> Unit, view: ColorView, onView: (ColorView) -> Unit, looks: LooksUi, room: Dp, /** El del vídeo de encima elegido, en vez del trozo. */ above: Boolean = false) {
    val c = (if (above) desk.top?.clip else desk.clip) ?: return Aside("Añade un vídeo para cambiar su color."); val e = c.color ?: PhotoEdit()
    val change: (PhotoEdit) -> Unit = { n -> if (above) desk.dressTop { it.copy(color = n) } else desk.tune { it.copy(color = n) } }
    ToolChips(VideoColorPart.entries, part, { it.label }, { "video-color-${it.name.lowercase()}" }, onPart)
    when (part) {
        VideoColorPart.FILTERS -> { val samples by videoSamples(desk, FILTER_SAMPLES, above); FilterChoices(samples, e, change, desk::settle) }
        VideoColorPart.COLOR -> ColorPanel(e, view, onView, room, change, desk::settle)
        VideoColorPart.LOOKS -> {
            LookChoices(looks, e, { it.paint() ?: PhotoEdit() }, videoLooks, { videoSamples(desk, it, above) }) { change(it); desk.settle() }
            if (looks.looks.getOrNull().orEmpty().any { it.edit.detail != PhotoDetail() || it.edit.fx != PhotoFx() }) Aside("De tus ajustes se ponen el color y el filtro. La nitidez, el ruido, la viñeta, las luces, las texturas y los marcos solo están en las fotos.", "video-color-aparte")
        }
    }
    if (!above) Whom(desk, "video-color", desk.edit.colorAll(desk.current) == desk.edit, { all, i -> all.colorAll(i) })
    if ((desk.edit.clips + desk.edit.tops.map { it.clip }).any { it.color != null }) SubtleButton(if (desk.bare) "Volver a verlo con color" else "Verlo sin el color", { desk.compare(!desk.bare) }, Modifier.padding(horizontal = 24.dp).heightIn(min = 48.dp).testTag("video-color-comparar"), icon = AllThisIcons.Compare)
}

/** Muestras sobre un fotograma del trozo que se ve: el que había al llegar a él. */
@Composable
private fun videoSamples(desk: VideoDesk, looks: List<Pair<String, PhotoEdit>>, above: Boolean) = (if (above) desk.top?.clip else desk.clip).let { c ->
    val file = c?.file.orEmpty(); val t = remember(desk.id, above, c?.id, file) { if (above && c != null) c.from + (c.to - c.from) / 3 else desk.moment }
    rememberSamplesOf(desk.id, listOf(above, c?.id, file, t), looks, { (w, h), e -> PhotoGeometry.plan(w, h, e) }) { out ->
        var ok = false; VideoEngine.frames(VideoProjects.dir(desk.id) + "/" + file, listOf(t), 240, { true }) { _, b -> ok = AppDisk.writeBytes(out, b) }; ok
    }
}
