package com.allthis.ios.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignLook
import com.allthis.ios.data.DesignShadow
import kotlin.math.roundToInt

private enum class Effect(val label: String) { SHADOW("Sombra"), EDGE("Contorno"), SOFT("Desenfoque") }

/** Sombra, resplandor, contorno y desenfoque: aspectos ya hechos y, debajo, cada medida. [change] en vivo; [commit] lo apunta. */
@Composable
internal fun EffectsPanel(i: DesignItem, used: List<Long>, change: ((DesignItem) -> DesignItem) -> Unit, commit: () -> Unit) {
    fun set(f: (DesignItem) -> DesignItem) { change(f); commit() }
    fun pct(v: Float) = "${(v * 100).roundToInt()} %"
    ToolChips(DesignLook.entries, DesignLook.of(i), { it.label }, { "diseno-efecto-${it.name.lowercase()}" }, { l -> set(l::on) })
    var part by remember(i.id) { mutableStateOf(if (i.shadow == null && i.edge > 0) Effect.EDGE else if (i.shadow == null && i.soft > 0) Effect.SOFT else Effect.SHADOW) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Effect.entries.forEach { e -> Toggle(e.label, e == part, "diseno-parte-${e.name.lowercase()}", radio = true) { part = e } }
    }
    when (part) {
        Effect.SHADOW -> {
            val s = i.shadow
            fun shade(f: (DesignShadow) -> DesignShadow) = change { it.copy(shadow = f(it.shadow ?: DesignShadow())) }
            Row(Modifier.padding(horizontal = 16.dp)) { Toggle("Con sombra", s != null, "diseno-sombra") { set { it.copy(shadow = if (it.shadow == null) DesignShadow() else null) } } }
            if (s != null) {
                EditorSlider("Fuerza", s.alpha, 0f..1f, pct(s.alpha), 0.35f, "diseno-sombra-fuerza", { n -> shade { it.copy(alpha = n) } }, commit, reset = null, step = 0.05f)
                EditorSlider("Difuminado", s.blur, 0f..DesignLook.MAX_BLUR, pct(s.blur), 0.05f, "diseno-sombra-difuminado", { n -> shade { it.copy(blur = n) } }, commit, reset = null, step = 0.01f)
                EditorSlider("Distancia", s.distance, 0f..DesignLook.MAX_FAR, pct(s.distance), 0.05f, "diseno-sombra-distancia", { n -> shade { it.copy(distance = n) } }, commit, reset = null, step = 0.01f)
                if (s.distance > 0) EditorSlider("Dirección", s.angle, -179f..180f, "${s.angle.roundToInt()}°".replace('-', '−'), 60f, "diseno-sombra-direccion", { n -> shade { it.copy(angle = n) } }, commit, reset = null, step = 1f)
                Swatches(s.color, false, used, "diseno-sombra-color") { c -> if (c != null) { shade { it.copy(color = c) }; commit() } }
            }
        }
        Effect.EDGE -> {
            EditorSlider("Grosor", i.edge, 0f..DesignLook.MAX_EDGE, pct(i.edge), 0f, "diseno-contorno", { n -> change { it.copy(edge = n) } }, commit, step = 0.01f)
            if (i.edge > 0) Swatches(i.edgeColor, false, used, "diseno-contorno-color") { c -> if (c != null) set { it.copy(edgeColor = c) } }
        }
        Effect.SOFT -> EditorSlider("Desenfoque", i.soft, 0f..DesignLook.MAX_SOFT, pct(i.soft), 0f, "diseno-desenfoque", { n -> change { it.copy(soft = n) } }, commit, step = 0.01f)
    }
}
