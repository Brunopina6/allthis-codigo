package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.DesignMovie
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.SizeFormat
import com.allthis.ios.data.VideoPass
import com.allthis.ios.data.VideoSizes
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.VideoWeight
import com.allthis.ios.data.lasts
import com.allthis.ios.data.withPass

/** «5 s» o «2,5 s». */
internal fun seconds(t: Long): String { val d = t * 10 / VideoTime.SECOND; return "${d / 10}" + (if (d % 10 > 0) ",${d % 10}" else "") + " s" }

/** Cuánto se ve esta página cuando el diseño se guarda como vídeo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MovieTime(page: DesignPage, pages: List<DesignPage>, change: (Long) -> Unit, done: () -> Unit, all: () -> Unit, watch: () -> Unit) {
    val s = VideoTime.SECOND.toFloat()
    EditorSlider("Duración en el vídeo", page.lasts / s, DesignMovie.LEAST / s..DesignMovie.MOST / s, seconds(page.lasts), DesignMovie.PAGE / s, "diseno-duracion", { change((it * s).toLong()) }, done, step = DesignMovie.STEP / s, reset = "Normal", resetLabel = "Volver a ${seconds(DesignMovie.PAGE)}")
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (DesignMovie.size(pages[0], 1080) != null) SubtleButton("Ver el vídeo", watch, Modifier.heightIn(min = 48.dp).testTag("diseno-ver-video"), icon = AllThisIcons.Play)
        if (pages.size > 1) SubtleButton("La misma en todas", all, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Poner esta duración en todas las páginas" }.testTag("diseno-duracion-todas"), enabled = pages.any { it.lasts != page.lasts })
    }
}

/** Cómo entra esta página, la número [here], detrás de la anterior. [change]: mientras se mueve la duración; [done], al soltarla. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoviePass(page: DesignPage, pages: List<DesignPage>, here: Int, choose: (VideoPass?) -> Unit, change: (Long) -> Unit, done: () -> Unit, all: () -> Unit, watch: () -> Unit) {
    if (here == 0) { if (pages.size > 1) DesignHint("Para poner una transición, ve a la página que entra: la 2 o cualquiera de las siguientes."); return }
    val now = pages.mapIndexed { n, p -> if (n == here) page else p }; val lap = DesignMovie.laps(now)[here]; val p = page.pass
    Text("Cómo entra en el vídeo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() }.testTag("diseno-entrada"))
    PassChoices(p, choose, change, done)
    if (p != null) Aside((if (lap == 0L) "Aquí no cabe: una de las dos páginas dura muy poco. Entra de golpe." else if (lap < p.length - VideoTime.SECOND / 20) "Se queda en ${passSays(lap)}: las páginas duran poco." else "Las páginas $here y ${here + 1} se ven a la vez durante ${passSays(lap)}.") + " El vídeo entero dura ${VideoTime.text(DesignMovie.long(now))}.", "diseno-entrada-total")
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (lap > 0 && DesignMovie.size(pages[0], 1080) != null) SubtleButton("Ver la transición", watch, Modifier.heightIn(min = 48.dp).testTag("diseno-ver-entrada"), icon = AllThisIcons.Play)
        if (pages.size > 2) SubtleButton("Igual en todas", all, Modifier.heightIn(min = 48.dp).semantics { contentDescription = if (p == null) "Quitar las transiciones de todas las páginas" else "Poner la misma transición en todas las páginas" }.testTag("diseno-entrada-todas"), enabled = now.withPass(page) != now)
    }
}

/** Lo de Exportar cuando se ha elegido Vídeo. [pages]: las que van a salir. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.MovieExport(pages: List<DesignPage>, r: DesignExportRequest, busy: Boolean, onRequest: (DesignExportRequest) -> Unit, watch: () -> Unit, start: (DesignExportRequest) -> Unit) {
    val plan = DesignMovie.plan(pages, r.short)
    if (plan == null) { Text(DesignMovieExport.THIN, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("diseno-video-no")); return }
    PrimaryButton("Guardar en Fotos", { start(r.copy(toPhotos = true)) }, Modifier.fillMaxWidth().testTag("diseno-a-fotos"), enabled = !busy, icon = AllThisIcons.Video)
    SubtleButton("Compartir o guardar en Archivos", { start(r.copy(toPhotos = false)) }, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("diseno-compartir"), icon = AllThisIcons.Share, enabled = !busy)
    SubtleButton("Ver el vídeo", watch, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("diseno-ver-video"), icon = AllThisIcons.Play)
    Text("${plan.width} × ${plan.height} · ${VideoTime.text(plan.duration)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.semantics { contentDescription = "${plan.width} por ${plan.height} píxeles, dura ${VideoTime.spoken(plan.duration)}" }.testTag("diseno-medidas"))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Tamaño del vídeo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { DesignMovie.SHORTS.forEach { n -> Toggle("${n}p", r.short == n, "diseno-video-$n", radio = true) { onRequest(r.copy(short = n)) } } }
    }
    val holes = pages.sumOf { l -> l.items.count { it.empty } }
    Text(listOfNotNull(
        "Las páginas salen quietas, una detrás de otra y sin sonido. Lo que dura cada una y cómo entra se cambia en Páginas.",
        if (holes > 0) (if (holes == 1) "Queda un hueco sin foto: no sale en el vídeo." else "Quedan $holes huecos sin foto: no salen en el vídeo.") else null,
        if (DesignMovie.mixed(pages)) "La forma es la de la primera página; las que tienen otra salen enteras, con negro alrededor." else null,
        if (pages.any { it.background == null }) "Lo transparente sale en blanco." else null,
        "Peso estimado: ${SizeFormat.bytes(VideoSizes.bytes(plan, VideoWeight.HIGH, false))}. El real puede ser bastante distinto; se dice al terminar.",
        "Deja AllThis abierta mientras exporta: si sales a otra app o bloqueas el iPhone, iOS puede cortarlo.",
    ).joinToString(" "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("diseno-nota"))
}
