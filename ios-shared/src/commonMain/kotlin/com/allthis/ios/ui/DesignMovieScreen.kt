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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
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
internal fun DesignMovieScreen(id: String, pages: List<DesignPage>, from: Int, /** Solo cómo entra [from]: empieza un poco antes, y se para un poco después. */ entrance: Boolean = false, close: () -> Unit) {
    val starts = remember(pages) { DesignMovie.starts(pages) }; val end = remember(pages) { DesignMovie.long(pages) }; val laps = remember(pages) { DesignMovie.laps(pages) }
    /** Cuando la página [n] ya ha entrado del todo. */
    fun entered(n: Int) = starts.getOrElse(n) { 0L } + laps.getOrElse(n) { 0L }
    var at by remember(id) { mutableStateOf(if (entrance) (starts.getOrElse(from) { 0L } - VideoTime.SECOND).coerceAtLeast(0) else entered(from)) }; var playing by remember(id) { mutableStateOf(entrance) }
    var until by remember(id) { mutableStateOf(if (entrance) minOf(entered(from) + VideoTime.SECOND, /* Sin que asome la siguiente. */ starts.getOrNull(from + 1)?.minus(DesignMovie.FRAME) ?: end) else null) }
    val here = DesignMovie.at(pages, at); val ui = LocalUiContext.current
    fun go(t: Long) { playing = false; until = null; at = t.coerceIn(0, end) }
    OverrideBack { close() }
    LaunchedEffect(playing) { if (playing) withContext(ui) {
        var last = -1L
        while (playing) withFrameNanos { now ->
            // De la hora de los fotogramas: si uno tarda, no se atrasa.
            if (last >= 0) { at = (at + (now - last) * VideoTime.SECOND / 1_000_000_000L).coerceAtMost(until ?: end); if (at >= (until ?: end)) { playing = false; until = null } }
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
            var area by remember { mutableStateOf(IntSize.Zero) }; val wide = area.width; val sheets = remember(id) { mutableStateMapOf<Int, ImageBitmap>() }; val fonts = LocalFontFamilyResolver.current
            Box(Modifier.aspectRatio(pages[0].width.toFloat() / pages[0].height).background(Color.Black).onSizeChanged { area = it }.semantics(mergeDescendants = true) { contentDescription = "Página ${here + 1} de ${pages.size}" }.testTag("diseno-video-imagen")) {
                // La anterior y la siguiente están debajo, sin verse: así sus fotos ya están cuando hacen falta.
                for (n in listOf(here - 1, here + 1, here).filter { it in pages.indices }) key(pages[n].pid) { val p = pages[n]
                    val pics = rememberDesignPictures(id, p, wide)
                    DesignPreview(remember(p) { p.copy(background = p.background ?: 0xFFFFFFFF) }, pics.bitmaps::get, Modifier.fillMaxSize().alpha(if (n == here) 1f else 0f), slots = false)
                    // Para la transición hace falta cada página como un solo dibujo. Se hace antes, y otra vez si llegan sus fotos.
                    if (area.height > 0 && (laps[n] > 0 || laps.getOrElse(n + 1) { 0L } > 0)) { LaunchedEffect(p, area) { withContext(ui) { snapshotFlow { pics.bitmaps.toMap() }.collect { val was = sheets[p.pid]; sheets[p.pid] = PagePasses.sheet(p, area.width, area.height, it, fonts)
                        // La de antes pesa varios megas: se suelta cuando ya no se está dibujando.
                        if (was != null) { repeat(2) { withFrameNanos { } }; was.release() } } } }
                        DisposableEffect(p.pid) { onDispose { sheets.remove(p.pid)?.release() } } }
                }
                val step = DesignMovie.crossing(pages, here, at, pages[0].width / pages[0].height.toFloat()); val old = pages.getOrNull(here - 1)?.let { sheets[it.pid] }; val new = sheets[pages[here].pid]
                if (step != null && old != null && new != null) PageCrossing(old, new, step, Modifier.fillMaxSize().testTag("diseno-video-transicion"))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Página ${here + 1} de ${pages.size} · ${VideoTime.text(at)} / ${VideoTime.text(end)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { contentDescription = "Página ${here + 1} de ${pages.size}. Va por ${VideoTime.spoken(at)} de ${VideoTime.spoken(end)}"; if (!playing) liveRegion = LiveRegionMode.Polite }.testTag("diseno-video-tiempo"))
            Slider(at.toFloat(), { go(it.toLong()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = "Posición del vídeo"; stateDescription = VideoTime.spoken(at) }.testTag("diseno-video-posicion"), valueRange = 0f..end.toFloat(),
                colors = SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage, inactiveTrackColor = AllThisColors.Outline))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pages.size > 1) EditorAction(AllThisIcons.ChevronLeft, "Anterior", { go(entered((here - 1).coerceAtLeast(0))) }, Modifier.testTag("diseno-video-antes"), enabled = here > 0, says = "Página anterior")
                EditorAction(if (playing) AllThisIcons.Pause else AllThisIcons.Play, if (playing) "Parar" else "Reproducir", { if (playing) playing = false else { if (at >= end) at = 0; until = null; playing = true } }, Modifier.testTag("diseno-video-reproducir"))
                if (pages.size > 1) EditorAction(AllThisIcons.ChevronRight, "Siguiente", { go(entered((here + 1).coerceAtMost(pages.lastIndex))) }, Modifier.testTag("diseno-video-despues"), enabled = here < pages.lastIndex, says = "Página siguiente")
            }
        }
    }
}
