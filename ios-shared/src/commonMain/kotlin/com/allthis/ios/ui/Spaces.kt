package com.allthis.ios.ui

import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.IosAvailability
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.HomeLogic
import com.allthis.core.common.modules.HomeTile

/** Columnas de «Mis espacios» según lo elegido y el tamaño de letra (rediseño, orden 6 de Codex). */
/**
 * Categorías plegables de Herramientas (rediseño, orden 6). Solo agrupan: el orden dentro de cada una es el del árbol y nada se
 * reordena solo. Lo que no está en ninguna (apartados nuevos o solo del iPhone) va a «Más herramientas».
 */
object ToolGroups {
    data class Group(val key: String, val title: String, val ids: List<String>)
    val groups = listOf(
        Group("imagen", "Fotos, vídeo y diseño", listOf(com.allthis.ios.data.OwnNodes.ALLEDIT, com.allthis.ios.data.OwnNodes.EDITOR, com.allthis.ios.data.OwnNodes.VIDEO, com.allthis.ios.data.OwnNodes.DESIGN)),
        Group("documentos", "Documentos y archivos", listOf("tools.qr", "tools.qrgen", "tools.pdf", "tools.finder", "tools.cleandroid")),
        Group("texto", "Texto, cálculo y tiempo", listOf("tools.translate", "tools.calc", "tools.timers")),
        Group("aparatos", "Aparatos y redes", listOf("tools.nfc", "tools.device", "tools.iptv", "tools.cyberlab")),
    )
    const val OTHER = "otras"

    /** Los apartados por categoría, en su orden; las vacías no salen. */
    fun <T> split(items: List<T>, id: (T) -> String): List<Pair<Group, List<T>>> {
        val known = groups.flatMap { it.ids }.toSet()
        val out = groups.map { g -> g to items.filter { id(it) in g.ids } } +
            (Group(OTHER, "Más herramientas", emptyList()) to items.filter { id(it) !in known })
        return out.filter { it.second.isNotEmpty() }
    }
}

object SpacesLayout {
    val choices = listOf(1, 2, 3)
    fun label(n: Int) = if (n == 1) "Lista" else "$n columnas"

    /** 1 = lista. Con letra al 130 % o más, como mucho 2; al 180 % o más, lista. */
    fun columns(chosen: Int, fontScale: Float): Int {
        val c = chosen.coerceIn(1, 3)
        return when {
            fontScale >= 1.8f -> 1
            fontScale >= 1.3f -> minOf(c, 2)
            else -> c
        }
    }

    /** Busca sin tildes ni mayúsculas en el nombre. */
    fun matches(name: String, query: String): Boolean {
        val q = SettingsSearch.plain(query.trim())
        return q.isEmpty() || SettingsSearch.plain(name).contains(q)
    }
}

/** Adónde lleva un acceso. Un área con un único apartado (Viajes, IA) lo abre directamente (rediseño, orden 6). */
internal fun spaceTarget(t: HomeTile): Screen {
    val direct = t.pinned || t.simple
    if (direct) return IosAvailability.ready[t.id] ?: Screen.Node(t.id)
    val only = com.allthis.ios.data.OwnNodes.children(t.id).singleOrNull()
    return only?.let { IosAvailability.ready[it.id] } ?: Screen.Area(t.id)
}

private fun open(t: HomeTile): Screen = spaceTarget(t)

/** Lista de espacios: nombres largos enteros, sin cortar (para letra grande o si se elige «Lista»). */
@Composable
internal fun SpacesList(cells: List<Any>, go: (Screen) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cells.forEach { cell ->
            val (id, styleId, name, target) = when (cell) {
                is IosSpace -> listOf(cell.id, cell.styleId, cell.label, cell.screen)
                else -> (cell as HomeTile).let { listOf(it.id, it.id, HomeLogic.tileLabel(it), open(it)) }
            }
            val st = nodeStyle(styleId as String)
            AllThisCard(Modifier.fillMaxWidth().testTag("acceso-$id"), onClick = { go(target as Screen) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(st.icon, st.container, st.accent, size = 40.dp)
                    WordText(name as String, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    if ((cell as? HomeTile)?.pinned == true) Icon(AllThisIcons.Pin, "Favorito", tint = st.accent)
                    Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
                }
            }
        }
    }
}

/**
 * «Mis espacios» (pestaña Espacios). Rediseño, orden 6 de Codex: buscador fijo arriba, favoritos (los fijados) y después
 * «Todos mis espacios»; vista en lista, 2 o 3 columnas, que se guarda. Ordenar y ocultar sigue en «Personalizar inicio»
 * (modo edición explícito): no se reordena nada solo.
 */
@Composable
fun AllAreasScreen(data: AppData, go: (Screen) -> Unit, back: () -> Unit, onColumns: (Int) -> Unit = {}) {
    var query by rememberSaveable { mutableStateOf("") }
    val tiles = homeTiles(data)
    val extras = if (data.simpleMode) emptyList() else IosSpaces.all
    val favs = tiles.filter { it.pinned && SpacesLayout.matches(HomeLogic.tileLabel(it), query) }
    val rest = tiles.filter { !it.pinned && SpacesLayout.matches(HomeLogic.tileLabel(it), query) }
    val more = extras.filter { SpacesLayout.matches(it.label, query) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Mis espacios", back, icon = AllThisIcons.Modules)
        AllThisTextField(query, { query = it }, "Buscar un espacio", Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("espacios-buscar"), leading = AllThisIcons.Search)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "vista") {
                Column(Modifier.testTag("espacios-vista")) {
                    ChoiceChips(SpacesLayout.choices, data.spacesColumns.coerceIn(1, 3), { SpacesLayout.label(it) }, onColumns)
                    SubtleButton("Editar: ordenar y ocultar", { go(Screen.CustomizeHome) }, Modifier.testTag("espacios-editar"), icon = AllThisIcons.Tune)
                }
            }
            if (favs.isNotEmpty()) {
                item(key = "fav-titulo") { Heading("Favoritos") }
                item(key = "fav") { SpacesGrid(favs, go, columns = data.spacesColumns) }
            }
            if (rest.isNotEmpty() || more.isNotEmpty()) {
                item(key = "todos-titulo") { Heading("Todos mis espacios") }
                item(key = "todos") { SpacesGrid(rest, go, more, columns = data.spacesColumns) }
            }
            if (favs.isEmpty() && rest.isEmpty() && more.isEmpty()) item(key = "nada") {
                Text(if (query.isBlank()) "No hay espacios que enseñar: puede que estén ocultos en «Personalizar inicio» o apagados en «Módulos»."
                    else "Ningún espacio se llama «${query.trim()}».",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("espacios-sin-resultados"))
            }
            item(key = "gestionar") {
                AllThisCard(Modifier.fillMaxWidth().testTag("modulos-gestionar"), onClick = { go(Screen.Modules) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AllThisIcons.Tune, null, tint = AllThisColors.SageDark)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("Activar o desactivar módulos", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                            Text("Desactivar no borra nada: solo lo oculta.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
