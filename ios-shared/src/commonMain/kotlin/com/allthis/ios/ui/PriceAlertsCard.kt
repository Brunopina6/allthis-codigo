package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Format
import com.allthis.ios.data.OpenPrices
import com.allthis.ios.data.PriceAlerts
import com.allthis.ios.data.Store
import com.allthis.ios.data.keepSeenPrice
import kotlinx.coroutines.launch

/** «Tus deseos»: mira de nuevo el precio de los que tienen código y destaca los que bajan o llegan al objetivo. Solo al pulsar. */
@Composable
internal fun PriceAlertsCard(watched: List<PriceAlerts.Watched>, store: Store) {
    // Sigue aunque la app se bloquee; si se sale del comparador, se para.
    val scope = rememberOpenScope()
    val here = LocalScreenHere.current
    val wanted = { here?.open != false }
    var busy by rememberField(false)
    var all by rememberField<List<PriceAlerts.Result>>(emptyList())
    // Los de deseos que se siguen viendo: con «Precios y deseos» cerrado no se enseña ninguno.
    val results = all.filter { r -> watched.any { it.rec.id == r.recId } }
    var finished by rememberField(false)
    var kept by rememberField<Set<String>>(emptySet())
    AllThisCard(Modifier.fillMaxWidth().testTag("precios-alertas")) {
        Text("Tus deseos", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
        Text("Busca precios nuevos de ${if (watched.size == 1) "tu deseo con código" else "tus ${watched.size} deseos con código"}" + (if (watched.size > PriceAlerts.MAX) " (los ${PriceAlerts.MAX} primeros)" else "") +
            ". Solo cuando lo pulsas: el iPhone no puede vigilar precios con AllThis cerrada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        PrimaryButton(if (busy) "Actualizando…" else "Actualizar precios", {
            busy = true; all = emptyList(); finished = false; kept = emptySet()
            scope.launch {
                try { PriceAlerts.refresh(watched, Format.today(), { OpenPrices.lookup(it, wanted) }, wanted) { r -> all = all + r }; finished = true } finally { busy = false }
            }
        }, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("precios-actualizar"), enabled = !busy, icon = AllThisIcons.Restore)
        val good = results.filter { it.kind == PriceAlerts.Kind.TARGET || it.kind == PriceAlerts.Kind.DROP }
        if (finished) Text(if (good.isEmpty()) "Ninguno ha bajado." else "${good.size} ${if (good.size == 1) "ha" else "han"} bajado o ${if (good.size == 1) "está" else "están"} a tu precio.",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).testTag("precios-resumen"))
        (good + (results - good.toSet())).forEach { r ->
            Column(Modifier.padding(top = 8.dp).testTag("precios-resultado")) {
                Text(r.title, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                Text(r.text, style = MaterialTheme.typography.bodySmall, color = when (r.kind) { PriceAlerts.Kind.TARGET, PriceAlerts.Kind.DROP -> AllThisColors.SageDeep; PriceAlerts.Kind.ERROR -> AllThisColors.Danger; else -> AllThisColors.InkSoft })
                if (r.offer != null) if (r.recId in kept) Text("Guardado en el deseo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                else SubtleButton("Guardar este precio", { store.keepSeenPrice(r); kept = kept + r.recId }, Modifier.testTag("precios-guardar-${r.recId}"))
            }
        }
        if (results.any { it.offer != null }) Text("Precios que alguien apuntó en una tienda con su fecha, no ofertas de ahora. Compruébalo antes de ir.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
    }
}
