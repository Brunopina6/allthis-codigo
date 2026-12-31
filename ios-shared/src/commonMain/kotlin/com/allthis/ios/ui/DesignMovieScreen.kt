package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.DesignMovie
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.keepAwake
import com.allthis.ios.data.lasts
import kotlinx.coroutines.withContext

/** Cómo queda el diseño de vídeo: las páginas, una detrás de otra, con lo que dura cada una. Las dibuja la pantalla, sin escribir ningún archivo. */
@Composable
internal fun DesignMovieScreen(id: String, pages: List<DesignPage>, from: Int, close: () -> Unit) {
    val starts = remember(pages) { DesignMovie.starts(pages) }; val end = remember(pages) { DesignMovie.long(pages) }
    var at by remember(id) { mutableStateOf(starts.getOrElse(from) { 0L }) }; var playing by remember(id) { mutableStateOf(false) }
    val here = DesignMovie.at(pages, at); val ui = LocalUiContext.current
    fun go(t: Long) { playing = false; at = t.coerceIn(0, end) }
    OverrideBack { close() }
    LaunchedEffect(playing) { if (playing) withContext(ui) {
        var last = -1L
        while (playing) withFrameNanos { now ->
            // De la hora de los fotogramas: si uno tarda, no se atrasa.
            if (last >= 0) { at = (at + (now - last) * VideoTime.SECOND / 1_000_000_000L).coerceAtMost(end); if (at >= end) playing = false }
            last = now
        }
    } }
    // Una página puede durar más de lo que el iPhone tarda en apagarse solo.
    if (playing) DisposableEffect(id) { val me = Any(); keepAwake(me, true); onDispose { keepAwake(me, false) } }
    Column(Modifier.fillMaxSize().testTag("diseno-video")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorAction(AllThisIcons.Back, "Volver", close, Modifier.testTag("diseno-video-volver"))
            Text("Así queda el vídeo", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { heading() })
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            var wide by remember { mutableStateOf(0) }
            Box(Modifier.aspectRatio(pages[0].width.toFloat() / pages[0].height).background(Color.Black).onSizeChanged { wide = it.width }.semantics(mergeDescendants = true) { contentDescription = "Página ${here + 1} de ${pages.size}" }.testTag("diseno-video-imagen")) {
                // La siguiente se prepara debajo, sin verse: al llegar a ella sus fotos ya están.
                for (n in listOf(here + 1, here)) pages.getOrNull(n)?.let { p -> key(p.pid) {
                    val pics = rememberDesignPictures(id, p, wide)
                    DesignPreview(remember(p) { p.copy(background = p.background ?: 0xFFFFFFFF) }, pics.bitmaps::get, Modifier.fillMaxSize().alpha(if (n == here) 1f else 0f), slots = false)
                } }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Página ${here + 1} de ${pages.size} · ${VideoTime.text(at)} / ${VideoTime.text(end)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { contentDescription = "Página ${here + 1} de ${pages.size}. Va por ${VideoTime.spoken(at)} de ${VideoTime.spoken(end)}"; if (!playing) liveRegion = LiveRegionMode.Polite }.testTag("diseno-video-tiempo"))
            Slider(at.toFloat(), { go(it.toLong()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = "Posición del vídeo"; stateDescription = VideoTime.spoken(at) }.testTag("diseno-video-posicion"), valueRange = 0f..end.toFloat(),
                colors = SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage, inactiveTrackColor = AllThisColors.Outline))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pages.size > 1) EditorAction(AllThisIcons.ChevronLeft, "Anterior", { go(starts[(here - 1).coerceAtLeast(0)]) }, Modifier.testTag("diseno-video-antes"), enabled = here > 0, says = "Página anterior")
                EditorAction(if (playing) AllThisIcons.Pause else AllThisIcons.Play, if (playing) "Parar" else "Reproducir", { if (playing) playing = false else { if (at >= end) at = 0; playing = true } }, Modifier.testTag("diseno-video-reproducir"))
                if (pages.size > 1) EditorAction(AllThisIcons.ChevronRight, "Siguiente", { go(starts[(here + 1).coerceAtMost(pages.lastIndex)]) }, Modifier.testTag("diseno-video-despues"), enabled = here < pages.lastIndex, says = "Página siguiente")
            }
        }
    }
}
