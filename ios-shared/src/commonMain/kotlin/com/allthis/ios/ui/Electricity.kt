package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Electricity
import com.allthis.ios.data.Format
import com.allthis.ios.data.askNotify
import com.allthis.ios.data.Store
import com.allthis.ios.data.setLightNotify
import com.allthis.ios.data.setLightOn
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

/** Color de cada hora: verde las baratas, amarillo las de en medio y rojo las caras (por tercios del día). */
private fun levelColor(level: Int): Color = when (level) { 0 -> AllThisColors.Sage; 1 -> AllThisColors.Yellow; else -> AllThisColors.Danger }

private fun levelWord(level: Int): String = when (level) { 0 -> "barata"; 1 -> "media"; else -> "cara" }

/** Barras de las horas del día (para el Inicio): una por hora, con su color. VoiceOver lee el resumen, no 24 barras. */
@Composable
private fun HourBars(day: Electricity.Day, nowMs: Long, modifier: Modifier = Modifier) {
    val max = day.hours.maxOf { it.eurKwh }.coerceAtLeast(0.001)
    val cur = Electricity.current(day, nowMs)
    Row(modifier.fillMaxWidth().height(44.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        day.hours.forEach { h ->
            val frac = (h.eurKwh / max).toFloat().coerceIn(0.15f, 1f)
            Box(Modifier.weight(1f).fillMaxHeight(frac).clip(RoundedCornerShape(3.dp))
                .background(levelColor(Electricity.level(day.hours, h)).copy(alpha = if (cur == null || cur == h) 1f else 0.55f)))
        }
    }
}

/** Tarjeta «Precio de la luz» del Inicio: la hora actual, barras del día y las 3 horas más baratas. */
@Composable
internal fun LightCard(onOpen: () -> Unit) {
    val status by Electricity.status.collectAsState()
    val days = remember(status.version) { Electricity.source() }
    val now = Format.nowLocal()
    val nowMs = com.allthis.ios.data.Time.millis(now)
    val today = days.firstOrNull { it.date == now.date.toString() }
    val tomorrow = days.firstOrNull { it.date == now.date.plus(1, DateTimeUnit.DAY).toString() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HomeSectionTitle("Precio de la luz", "Ver", "Ver el precio de la luz por horas", onOpen)
        AllThisCard(Modifier.fillMaxWidth().testTag("inicio-luz"), onClick = onOpen) {
            if (today == null || today.hours.isEmpty()) {
                Text(if (status.loading) "Descargando los precios de hoy…" else status.message ?: "Aún no hay precios de hoy. Toca para descargarlos.",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("luz-sin-precios"))
            } else {
                val cur = Electricity.current(today, nowMs)
                val cheap = Electricity.cheapest(today.hours)
                if (cur != null) Text("Ahora (${cur.label} h): ${Electricity.price(cur.eurKwh)} · ${levelWord(Electricity.level(today.hours, cur))}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.testTag("luz-ahora"))
                HourBars(today, nowMs, Modifier.padding(vertical = 6.dp))
                Text("Más baratas hoy: " + cheap.sortedBy { it.startMs }.joinToString(", ") { it.label } + " h",
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("luz-baratas"))
                if (tomorrow != null && tomorrow.hours.isNotEmpty()) Text("Mañana: más barata de ${Electricity.cheapest(tomorrow.hours, 1).first().label} h",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("luz-manana"))
            }
        }
    }
}

/**
 * Precio de la luz (PVPC) de hoy y de mañana, hora a hora, con las 3 más baratas, y los ajustes de la tarjeta y del aviso.
 * Explica qué se pide a REE (solo la fecha) y que los precios de mañana solo se cargan si se abre la app después de que se publiquen.
 */
@Composable
fun ElectricityScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val status by Electricity.status.collectAsState()
    val days = remember(status.version) { Electricity.source() }
    val now = remember { Format.nowLocal() }
    val nowMs = com.allthis.ios.data.Time.millis(now)
    var which by remember { mutableStateOf("Hoy") }
    var permissionMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val use = remember { LightUseState(scope) }
    LaunchedEffect(Unit) { Electricity.refresh(now) }
    val date = if (which == "Hoy") now.date else now.date.plus(1, DateTimeUnit.DAY)
    val day = days.firstOrNull { it.date == date.toString() }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Precio de la luz", onBack, icon = AllThisIcons.Bolt)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(listOf("Hoy", "Mañana"), which, { it }, { which = it }, Modifier.testTag("luz-dia")) }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("luz-resumen")) {
                    Text("${if (which == "Hoy") "Hoy" else "Mañana"}, ${Format.date(date.toString())}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
                    when {
                        day != null && day.hours.isNotEmpty() -> {
                            val cheap = Electricity.cheapest(day.hours)
                            val top = Electricity.mostExpensive(day.hours)!!
                            HourBars(day, nowMs, Modifier.padding(vertical = 8.dp))
                            Text("Las 3 más baratas: " + cheap.joinToString(", ") { "${it.label} h (${Electricity.price(it.eurKwh)})" },
                                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("luz-tres-baratas"))
                            Text("La más cara: ${top.label} h (${Electricity.price(top.eurKwh)})", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        status.loading -> Text("Descargando…", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        which == "Mañana" && now.hour * 60 + now.minute < Electricity.TOMORROW_FROM ->
                            Text("REE publica los precios de mañana hacia las 20:15. Abre AllThis después para verlos.", style = MaterialTheme.typography.bodyMedium,
                                color = AllThisColors.InkSoft, modifier = Modifier.testTag("luz-manana-pronto"))
                        else -> Text(status.message ?: "Sin precios para este día. Toca «Actualizar».", style = MaterialTheme.typography.bodyMedium,
                            color = AllThisColors.InkSoft, modifier = Modifier.testTag("luz-sin-precios"))
                    }
                    status.message?.takeIf { day != null }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
                    SubtleButton(if (status.loading) "Actualizando…" else "Actualizar", { Electricity.refresh(Format.nowLocal(), force = true) },
                        Modifier.testTag("luz-actualizar"), icon = AllThisIcons.Refresh)
                }
            }
            item { LightUseCard(use) }
            if (day != null) {
                val cheap = Electricity.cheapest(day.hours).toSet()
                items(day.hours, key = { it.startMs }) { h ->
                    val level = Electricity.level(day.hours, h)
                    val isNow = which == "Hoy" && Electricity.current(day, nowMs) == h
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag("luz-hora-${h.hour}")
                        .semantics(mergeDescendants = true) { contentDescription = "De ${h.label} horas: ${Electricity.price(h.eurKwh)}, ${levelWord(level)}" + (if (h in cheap) ", de las más baratas" else "") + (if (isNow) ", ahora" else "") },
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(RoundedCornerShape(6.dp)).background(levelColor(level)))
                        Spacer(Modifier.width(10.dp))
                        Text("${h.label} h", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isNow) FontWeight.Bold else FontWeight.Normal), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        if (h in cheap) Text("barata ", style = MaterialTheme.typography.labelMedium, color = AllThisColors.Sage)
                        Text(Electricity.price(h.eurKwh), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SwitchRow("Mostrar en el Inicio", data.lightOn, { store.setLightOn(it); if (it) Electricity.refresh(Format.nowLocal()) }, Modifier.testTag("luz-inicio"),
                        subtitle = "Tarjeta con el precio de ahora y las horas más baratas. Quitarla no apaga el aviso")
                    // 9-dic: el aviso ya no depende de la tarjeta (antes, al quitarla del Inicio, se apagaba también el aviso sin decirlo).
                    SwitchRow("Avisarme de la hora más barata", data.lightNotify, { on ->
                        if (!on) store.setLightNotify(false)
                        else store.askNotify { ok ->
                            if (ok) { store.setLightNotify(true); permissionMsg = null; Electricity.refresh(Format.nowLocal()) }
                            else permissionMsg = "iOS no deja avisar a AllThis: actívalo en Ajustes del iPhone."
                        }
                    }, Modifier.testTag("luz-aviso"),
                        subtitle = "Un aviso al empezar la hora más barata de cada día, fuera de tus horas de descanso, aunque no tengas la tarjeta en el Inicio. " +
                            "Solo con los precios ya descargados de Red Eléctrica al abrir la app (solo se envía la fecha)")
                    permissionMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
                }
            }
            item {
                Text("Precios del PVPC (tarifa regulada 2.0TD) en hora peninsular, sin impuestos, de Red Eléctrica (apidatos.ree.es). Solo se envía la fecha que se " +
                    "consulta; nada tuyo. Los de mañana se publican hacia las 20:15 y solo se cargan si abres AllThis después (iOS no deja descargarlos con la app cerrada). " +
                    "Si tienes tarifa de mercado libre, tu precio es otro.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("luz-explicacion"))
            }
        }
    }
}
