package com.allthis.ios.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Relations
import com.allthis.ios.data.Store
import com.allthis.ios.data.link
import com.allthis.ios.data.unlink

/**
 * «Relacionado» en la ficha de un dato: lo enlazado a mano y lo que la app deduce, cada uno con su motivo. Se abre con un toque;
 * un enlace propio se quita (con Deshacer) y una mención se convierte en enlace. «Enlazar con…» usa el buscador universal.
 * [data] llega ya sin las secciones protegidas (`NodeLock.mask`).
 */
@Composable
fun RelatedCard(me: Relations.Ref, data: AppData, store: Store, go: (Screen) -> Unit) {
    val list = remember(data, me) { Relations.related(data, me) }
    var adding by rememberField(false, false, me)
    var query by rememberField("", false, me)
    var undo by remember(me) { mutableStateOf<Relations.Related?>(null) }
    AllThisCard(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("relacionado")) {
        Text("Relacionado", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        if (list.isEmpty()) Text("Aún no hay nada relacionado. Enlaza este dato con una persona, un vehículo, un documento, un gasto, una nota o una tarea.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("relacionado-vacio"))
        list.forEach { r ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Abrir") { open(r, go) }.semantics(mergeDescendants = true) {}.testTag("relacionado-${r.ref.key}")) {
                    Text(r.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                    Text("${r.section} · ${r.reason}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                if (r.explicit) SubtleButton("Quitar", { store.unlink(me, r.ref); undo = r }, Modifier.testTag("relacionado-quitar-${r.ref.key}"))
                else if (r.ref.kind == DataSearch.Target.DOC || me.kind == DataSearch.Target.DOC) SubtleButton("Enlazar", { store.link(me, r.ref) }, Modifier.testTag("relacionado-fijar-${r.ref.key}"))
            }
        }
        // Si su sección se cierra mientras tanto, tampoco se dice aquí cómo se llama.
        undo?.takeIf { Relations.exists(data, it.ref) }?.let { u ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Enlace con «${u.title}» quitado. Los dos datos siguen guardados.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                SubtleButton("Deshacer", { store.link(me, u.ref); undo = null }, Modifier.testTag("relacionado-deshacer"), icon = AllThisIcons.Restore)
            }
        }
        if (!adding) SubtleButton("Enlazar con…", { adding = true }, Modifier.padding(top = 8.dp).testTag("relacionado-enlazar"), icon = AllThisIcons.Link)
        else {
            AllThisTextField(query, { query = it }, "Buscar qué enlazar", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("relacionado-buscar"), leading = AllThisIcons.Search)
            val found = remember(data, me, query) { if (query.trim().length < 2) emptyList() else Relations.candidates(data, me, query) }
            if (query.trim().length >= 2 && found.isEmpty()) Text("No hay nada con ese texto que se pueda enlazar.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            found.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                        Text(c.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                        Text(c.section, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    SubtleButton("Enlazar", { store.link(me, c.ref); undo = null; query = ""; adding = false }, Modifier.testTag("relacionado-candidato-${c.ref.key}"))
                }
            }
            SubtleButton("Cerrar", { adding = false; query = "" }, Modifier.testTag("relacionado-cerrar"))
        }
    }
}

private fun open(r: Relations.Related, go: (Screen) -> Unit) {
    searchTarget(DataSearch.Hit(r.section, r.title, "", r.ref.kind, r.ref.id, recKind = r.recKind))?.let(go)
}
