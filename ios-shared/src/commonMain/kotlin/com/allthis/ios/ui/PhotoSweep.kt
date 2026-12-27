package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoAccess
import com.allthis.ios.data.PhotoCategory
import com.allthis.ios.data.PhotoLibrary
import com.allthis.ios.data.PhotoMeta
import com.allthis.ios.data.PhotoScan
import com.allthis.ios.data.PhotoSweep
import com.allthis.ios.data.SizeFormat
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.formatMillis
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap

/**
 * Limpiar Fotos (CleanThis, plan 3.7): duplicados exactos, parecidas, ráfagas, capturas antiguas y vídeos grandes de la fototeca.
 * Se revisa grupo a grupo; la que se propone conservar no se puede marcar. Al borrar, AllThis pide confirmación y después iOS
 * enseña su propia alerta; lo borrado va a «Eliminado» de Fotos (30 días). Si iOS no deja borrar (p. ej. dentro de otra app), se
 * pueden poner en el álbum «AllThis – revisar» para borrarlas desde Fotos.
 */
@Composable
fun PhotoSweepScreen(onBack: () -> Unit) {
    val st by PhotoScan.state.collectAsState()
    var access by remember { mutableStateOf(runCatching { PhotoLibrary.status() }.getOrDefault(PhotoAccess.NOT_ASKED)) }
    val blocked = remember { runCatching { PhotoLibrary.blocked() }.getOrNull() }
    var level by rememberField(PhotoSweep.Level.NORMAL)
    var category by rememberField<PhotoCategory?>(null)
    var selected by rememberField(remember(st.run) { st.result?.let(PhotoSweep::defaultSelection) ?: emptySet() }, false, st.run)
    var confirm by remember { mutableStateOf(false) }
    var failed by rememberField<List<String>?>(null)
    val byId = remember(st.items) { st.items.associateBy { it.id } }
    val result = st.result
    val toDelete = result?.let { PhotoSweep.safeToDelete(it, selected) }.orEmpty()

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Limpiar Fotos", onBack, icon = AllThisIcons.Photo)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("fotos-explicacion")) {
                    Text("Qué se busca", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text("Fotos repetidas (el mismo archivo), fotos casi iguales hechas seguidas, ráfagas, capturas de hace más de 30 días y vídeos grandes. Todo se analiza en el iPhone: no se envía nada.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Text("Nada se borra sin que lo elijas: AllThis te pregunta y después iOS enseña su propia alerta. Lo borrado va a «Eliminado» de Fotos y se puede recuperar durante 30 días.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            when {
                blocked != null -> item { Text(blocked, color = AllThisColors.Danger, modifier = Modifier.testTag("fotos-bloqueado")) }
                access == PhotoAccess.NOT_ASKED -> item {
                    PrimaryButton("Dar permiso de Fotos", {
                        PhotoLibrary.requestAccess { a -> access = a; TechLog.event("fotos", "permiso", a.name.lowercase()) }
                    }, Modifier.fillMaxWidth().testTag("fotos-permiso"), icon = AllThisIcons.Photo)
                }
                access == PhotoAccess.DENIED || access == PhotoAccess.RESTRICTED -> item {
                    Text("Sin permiso de Fotos. Actívalo en Ajustes del iPhone › AllThis (o LiveContainer, si AllThis va dentro) › Fotos › Todas las fotos.",
                        color = AllThisColors.Ink, modifier = Modifier.testTag("fotos-sin-permiso"))
                }
                else -> {
                    if (access == PhotoAccess.LIMITED) item {
                        Text("Solo puedes analizar las fotos que elegiste para AllThis. Para toda la fototeca: Ajustes del iPhone › Fotos › Todas las fotos.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("fotos-limitado"))
                    }
                    item {
                        Column {
                            Text("Fotos parecidas: cuánto tienen que parecerse", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                            ChoiceChips(PhotoSweep.Level.entries.toList(), level, { it.label }, { level = it }, Modifier.testTag("fotos-sensibilidad"))
                        }
                    }
                    if (st.running) item {
                        Column {
                            Text("${st.step}… ${if (st.total > 0) "${st.done} de ${st.total}" else ""}", color = AllThisColors.Ink, modifier = Modifier.testTag("fotos-progreso"))
                            LinearProgressIndicator(progress = { if (st.total > 0) st.done.toFloat() / st.total else 0f }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                            SubtleButton("Cancelar", { PhotoScan.cancel() }, Modifier.testTag("fotos-cancelar"), icon = AllThisIcons.Close)
                        }
                    } else item {
                        PrimaryButton(if (result == null) "Analizar la fototeca" else "Volver a analizar", { failed = null; category = null; PhotoScan.start(level) },
                            Modifier.fillMaxWidth().testTag("fotos-analizar"), icon = AllThisIcons.Refresh)
                    }
                }
            }
            st.message?.let { m -> item { Text(m, color = AllThisColors.Ink, modifier = Modifier.testTag("fotos-mensaje")) } }
            if (result != null && !st.running) {
                item {
                    Text(PhotoSweep.summary(result, st.items), color = AllThisColors.Ink, modifier = Modifier.testTag("fotos-resumen"))
                    if (result.unreadable > 0) Text("${result.unreadable} posibles duplicados no se pudieron comparar (están solo en iCloud: no se descargan).",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("fotos-ilegibles"))
                }
                val present = PhotoCategory.entries.filter { c -> result.of(c).isNotEmpty() }
                if (present.isNotEmpty()) item {
                    ChoiceChips(listOf<PhotoCategory?>(null) + present, category, { c -> c?.let { "${it.label} (${result.of(it).size})" } ?: "Todo" }, { category = it },
                        Modifier.testTag("fotos-categorias"))
                }
                val shown = result.groups.filter { category == null || it.category == category }
                items(shown, key = { g -> g.category.name + g.ids.first() }) { g ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("fotos-grupo-${g.category.name.lowercase()}")) {
                        Text(g.category.label + if (g.ids.size > 1) " · ${g.ids.size}" else "", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                        Text(g.category.help, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        g.ids.forEach { id ->
                            val meta = byId[id]
                            val keep = id == g.keep
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                if (keep) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.Icon(AllThisIcons.Check, "Se conserva", tint = AllThisColors.SageDark) }
                                else Checkbox(id in selected, { on -> selected = if (on) selected + id else selected - id }, modifier = Modifier.testTag("foto-$id"))
                                PhotoThumb(id)
                                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text(if (keep) "Se conserva" else describe(meta), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                                    if (keep) Text(describe(meta), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                                    // Ráfagas (revisión 10-dic): las otras que elegiste en la ráfaga no se marcan de partida.
                                    if (id in g.spare) Text("La elegiste en la ráfaga: no se marca sola", style = MaterialTheme.typography.bodySmall,
                                        color = AllThisColors.SageDark, modifier = Modifier.testTag("foto-elegida-$id"))
                                }
                            }
                        }
                    }
                }
                failed?.let { f ->
                    item {
                        AllThisCard(Modifier.fillMaxWidth().testTag("fotos-alternativa")) {
                            Text("iOS no ha dejado borrarlas desde AllThis. Puedes ponerlas en el álbum «${PhotoSweep.ALBUM}» y borrarlas tú desde Fotos.", color = AllThisColors.Ink)
                            SubtleButton("Poner ${f.size} en el álbum", {
                                PhotoLibrary.addToAlbum(f, PhotoSweep.ALBUM) { ok, err ->
                                    if (ok) { PhotoScan.removed(f.toSet()); PhotoScan.message("${f.size} en el álbum «${PhotoSweep.ALBUM}». Bórralas desde Fotos cuando quieras."); failed = null }
                                    else PhotoScan.message(err ?: "No se pudo crear el álbum.")
                                }
                            }, Modifier.testTag("fotos-album"), icon = AllThisIcons.Photo)
                        }
                    }
                }
            }
        }
        if (result != null && !st.running && result.groups.isNotEmpty()) {
            val free = PhotoSweep.reclaim(st.items, toDelete.toSet())
            PrimaryButton("Borrar ${toDelete.size}" + if (free > 0) " (≈ ${SizeFormat.bytes(free)})" else "", { if (toDelete.isNotEmpty()) confirm = true },
                Modifier.fillMaxWidth().padding(16.dp).testTag("fotos-borrar"), enabled = toDelete.isNotEmpty(), icon = AllThisIcons.Delete)
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = AllThisColors.Surface,
        text = {
            Text("¿Borrar ${toDelete.size} ${if (toDelete.size == 1) "elemento" else "elementos"} de Fotos? iOS te lo volverá a preguntar. Irán a «Eliminado» y podrás recuperarlos durante 30 días.",
                color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge)
        },
        confirmButton = {
            TextButton({
                confirm = false
                val ids = toDelete
                PhotoLibrary.delete(ids) { ok, err ->
                    TechLog.event("fotos", if (ok) "borradas" else "no-borradas", ids.size.toString())
                    if (ok) { PhotoScan.removed(ids.toSet()); PhotoScan.message("${ids.size} enviadas a «Eliminado» de Fotos."); failed = null }
                    else { PhotoScan.message(err ?: "No se han borrado."); failed = if (err == PhotoSweep.CANCELLED) null else ids }
                }
            }, Modifier.testTag("fotos-confirmar")) { Text("Borrar", color = AllThisColors.Danger) }
        },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

private fun describe(m: PhotoMeta?): String {
    if (m == null) return "Foto"
    val parts = mutableListOf<String>()
    parts += if (m.video) "Vídeo" else if (m.screenshot) "Captura" else "Foto"
    if (m.created > 0) parts += formatMillis(m.created)
    if (m.width > 0 && m.height > 0) parts += "${m.width}×${m.height}"
    if (m.bytes > 0) parts += SizeFormat.bytes(m.bytes)
    if (m.video && m.seconds > 0) parts += "${(m.seconds / 60).toInt()} min ${(m.seconds % 60).toInt()} s"
    if (m.favorite) parts += "favorita"
    return parts.joinToString(" · ")
}

/** Miniatura de Fotos (se pide al verla; en el ordenador no hay y se deja el hueco). */
@OptIn(ExperimentalResourceApi::class)
@Composable
private fun PhotoThumb(id: String) {
    val bitmap by produceState<ImageBitmap?>(null, id) {
        PhotoLibrary.thumbnail(id) { bytes -> value = bytes?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
    }
    val b = bitmap
    if (b != null) Image(b, null, Modifier.size(56.dp), contentScale = ContentScale.Crop)
    else Box(Modifier.size(56.dp).background(AllThisColors.SurfaceSubtle))
}
