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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.common.modules.HomeTiles
import com.allthis.core.common.modules.ModuleCatalog
import com.allthis.core.common.modules.NodeIds
import com.allthis.core.common.modules.NodeKind
import com.allthis.core.common.modules.NodeTree
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Demo
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeSections
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Store
import com.allthis.ios.data.moveHomeSection
import com.allthis.ios.data.moveTile
import com.allthis.ios.data.setHomeHidden
import com.allthis.ios.data.setModuleOn
import com.allthis.ios.data.setPinnedNode
import com.allthis.ios.data.setSimpleMode
import com.allthis.ios.data.setSimpleNode
import com.allthis.ios.data.setLightOn

/** Ajustes › Personalizar inicio: modo sencillo, tarjetas (orden y ocultas) y orden de los accesos. Nada de esto borra datos. */
@Composable
fun CustomizeHomeScreen(data: AppData, store: Store, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Personalizar inicio", onBack, icon = AllThisIcons.Tune)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Section("Modo sencillo") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SwitchRow("Modo sencillo", data.simpleMode, store::setSimpleMode, Modifier.testTag("modo-sencillo"),
                        subtitle = "El Inicio enseña solo los apartados básicos que elijas, cada uno a un toque. Todo lo demás sigue en su sitio y no se borra nada")
                    if (data.simpleMode) {
                        Text("Apartados en el Inicio", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                        HomeTiles.simpleChoices(data.disabledModules.toSet()).forEach { n ->
                            SwitchRow(n.name, n.id in data.simpleNodes, { on -> store.setSimpleNode(n.id, on) }, Modifier.testTag("sencillo-${n.id}"),
                                subtitle = if (n.id in com.allthis.ios.IosAvailability.ready) null else com.allthis.ios.IosAvailability.statusLabel(n.id))
                        }
                    }
                }
            }
            item { Section("Tarjetas del Inicio") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    val order = HomeSections.ordered(data.homeOrder)
                    order.forEachIndexed { i, key ->
                        BesideOrBelow({ m -> Column(m) {
                            SwitchRow(HomeSections.label(key), key !in data.homeHidden, { v -> store.setHomeHidden(key, !v) }, Modifier.testTag("tarjeta-$key"))
                        } }) {
                            Arrows(i > 0, i < order.lastIndex, "tarjeta-$key", { store.moveHomeSection(key, -1) }, { store.moveHomeSection(key, 1) })
                        }
                    }
                    Text("«Próximos eventos» muestra primero la cuenta atrás que destaques con la estrella.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    // 9-dic: tarjetas nuevas (sin flechas: «Seguir donde lo dejaste» va bajo el saludo y la luz tras las demás).
                    SwitchRow("Seguir donde lo dejaste", HomeSections.RECENT !in data.homeHidden, { v -> store.setHomeHidden(HomeSections.RECENT, !v) },
                        Modifier.testTag("tarjeta-${HomeSections.RECENT}"), subtitle = "Lo último que has abierto, bajo el saludo")
                    SwitchRow("Precio de la luz", data.lightOn, { v -> store.setLightOn(v); if (v) com.allthis.ios.data.Electricity.refresh(Format.nowLocal()) },
                        Modifier.testTag("tarjeta-luz"), subtitle = "PVPC de hoy por horas. Se descarga de Red Eléctrica (solo se envía la fecha)")
                }
            }
            if (!data.simpleMode) {
                item { Section("Orden de los accesos") }
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        val tiles = homeTiles(data)
                        val ids = tiles.map { it.id }
                        tiles.forEachIndexed { i, t ->
                            BesideOrBelow({ m -> WordText(t.node.name + if (t.pinned) " (fijado)" else "", m, MaterialTheme.typography.bodyLarge, AllThisColors.Ink) }, Modifier.padding(vertical = 2.dp)) {
                                if (t.pinned) IconButton({ store.setPinnedNode(t.id, false) }, Modifier.testTag("desfijar-${t.id}")) {
                                    Icon(AllThisIcons.Close, "Quitar de Inicio: ${t.node.name}", tint = AllThisColors.InkSoft)
                                }
                                Arrows(i > 0, i < tiles.lastIndex, "acceso-${t.id}", { store.moveTile(ids, t.id, -1) }, { store.moveTile(ids, t.id, 1) })
                            }
                        }
                        Text("Dentro de cada área puedes fijar un apartado en el Inicio con la chincheta. Para ocultar un área, apaga sus módulos en «Módulos».",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                }
            }
        }
    }
}

/** Un nombre con sus botones al lado o, con la letra muy grande, debajo (si no, el nombre se queda sin sitio). */
@Composable
internal fun BesideOrBelow(name: @Composable (Modifier) -> Unit, modifier: Modifier = Modifier, buttons: @Composable () -> Unit) {
    if (com.allthis.core.designsystem.component.stacked()) Column(modifier.fillMaxWidth()) { name(Modifier.fillMaxWidth()); Row(Modifier.align(Alignment.End)) { buttons() } }
    else Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { name(Modifier.weight(1f)); buttons() }
}

@Composable
private fun Arrows(up: Boolean, down: Boolean, tag: String, onUp: () -> Unit, onDown: () -> Unit) {
    Row {
        IconButton(onUp, Modifier.testTag("subir-$tag"), enabled = up) { Icon(Icons.Outlined.KeyboardArrowUp, "Subir", tint = if (up) AllThisColors.Ink else AllThisColors.Outline) }
        IconButton(onDown, Modifier.testTag("bajar-$tag"), enabled = down) { Icon(Icons.Outlined.KeyboardArrowDown, "Bajar", tint = if (down) AllThisColors.Ink else AllThisColors.Outline) }
    }
}

/** Ajustes › Módulos: los mismos que en Android, por área. Apagar uno lo oculta del Inicio y de su área; nunca borra su información. */
@Composable
fun ModulesScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val areas = NodeTree.homeAreas + listOfNotNull(NodeTree.byId(NodeIds.AREA_SYSTEM))
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Módulos", onBack, icon = AllThisIcons.Star)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("Desactivar un módulo lo oculta, pero nunca borra su información.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
            areas.forEach { area ->
                val mods = ModuleCatalog.all.filter { (NodeTree.areaOfModule(it.id) ?: NodeIds.AREA_SYSTEM) == area.id }
                if (mods.isEmpty()) return@forEach
                item(key = "area-${area.id}") { Section(area.name) }
                items(mods, key = { it.id }) { m ->
                    val parts = NodeTree.nodesOfModule(m.id).filter { it.kind == NodeKind.SUBNODE }.map { it.name }
                    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        SwitchRow(m.name, m.id !in data.disabledModules, { v -> store.setModuleOn(m.id, v) }, Modifier.testTag("modulo-${m.id}"),
                            subtitle = (if (parts.size > 1) "Incluye: " + parts.joinToString(", ") else null)?.let { if (!m.canDisable) "$it · esencial" else it }
                                ?: if (!m.canDisable) "Esencial" else null,
                            enabled = m.canDisable)
                    }
                }
            }
        }
    }
}

/**
 * Ajustes › Diagnóstico: recuentos y próximos avisos programados por tipo y hora, sin títulos ni textos
 * (como el diagnóstico de Android, que tampoco enseña datos personales).
 */
@Composable
fun DiagnosticsScreen(data: AppData, onBack: () -> Unit, store: Store? = null) {
    val now = remember { Format.nowLocal() }
    val planned = remember(data) { runCatching { ReminderPlan.plan(data, now) }.getOrDefault(emptyList()) }
    val unlockedNodes by com.allthis.ios.data.NodeLock.unlocked.collectAsState()
    val cycleHidden = "health.cycle" in data.lockedNodes && "health.cycle" !in unlockedNodes
    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    // Como «Notificaciones: sí/NO» del diagnóstico de Android: lo que permite iOS ahora (null = aún no se ha preguntado).
    var permission by remember { mutableStateOf<Boolean?>(null) }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { com.allthis.ios.data.Notifier.permission { permission = it; asked = true } }
    var rescheduled by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Diagnóstico", onBack, icon = AllThisIcons.Diagnostics)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("diagnostico-sistema")) {
                    Text("Sistema", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    Text("Datos v${data.version} · tema ${data.themeKey} · bloqueo ${if (data.lockOn) "sí" else "no"} · secciones protegidas ${data.lockedNodes.size}", style = mono, color = AllThisColors.Ink)
                    Text("Avisos ${if (data.remindersOn) "sí" else "no"} · resumen ${if (data.dailyOn || data.eveningOn) "sí" else "no"} · descanso ${if (data.quietOn) "sí" else "no"}", style = mono, color = AllThisColors.Ink)
                    if (asked) Text("Permiso de avisos de iOS: " + when (permission) { true -> "sí"; false -> "NO"; null -> "sin pedir" }, style = mono,
                        color = if (permission == false) AllThisColors.Danger else AllThisColors.Ink, modifier = Modifier.testTag("diagnostico-permiso"))
                    Text("Tareas ${data.tasks.size} · notas ${data.notes.size} · cuentas atrás ${data.events.size} · citas ${data.calendar.size} · registros ${data.records.size}", style = mono, color = AllThisColors.Ink)
                    Text("Datos de ejemplo ${Demo.count(data)} · módulos apagados ${data.disabledModules.size}", style = mono, color = AllThisColors.Ink)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("diagnostico-avisos")) {
                    Text("Próximos avisos programados (${planned.size} de ${ReminderPlan.MAX} como mucho)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    if (planned.isEmpty()) Text("Ninguno", style = mono, color = AllThisColors.InkSoft)
                    planned.take(20).forEach { r ->
                        val kind = r.id.removePrefix(ReminderPlan.PREFIX).substringBefore('.')
                        // Con el ciclo protegido (y sin abrir), ni siquiera «ciclo»: las fechas dirían la regla prevista y la ventana fértil.
                        val label = if (kind == "cycle" && cycleHidden) "sección protegida" else kindLabel(kind)
                        Text("${r.at.date} ${com.allthis.ios.data.HourMin.text(r.at.time)}  $label${if (r.place != null) " (lugar)" else ""}", style = mono, color = AllThisColors.Ink)
                    }
                    Text("iOS guarda como mucho 64 avisos por app; AllThis deja los más próximos y los vuelve a programar al abrirse.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    // «Reprogramar todas las alarmas» de Android: borra los avisos pendientes de AllThis y vuelve a programar el plan.
                    // 9-dic: el mensaje cuenta lo que iOS ha aceptado de verdad (antes daba por hecho que se habían programado todos,
                    // también sin permiso, porque iOS responde más tarde y en silencio).
                    com.allthis.core.designsystem.component.SubtleButton("Reprogramar todos los avisos", {
                        rescheduled = "Programando…"
                        com.allthis.ios.data.Notifier.permission { perm ->
                            permission = perm; asked = true
                            // 10-dic: con el cupo real, el aviso de seguridad y las alarmas, como la app ([ReminderTick]).
                            runCatching {
                                com.allthis.ios.data.ReminderTick.runChecked(store?.data?.value ?: data, Format.nowLocal()) { n, ok, bad -> rescheduled = com.allthis.ios.data.RescheduleReport.message(n, ok, bad, perm) }
                            }.onFailure { rescheduled = "No se pudieron programar los avisos." }
                        }
                    }, Modifier.testTag("reprogramar-avisos"), icon = AllThisIcons.Repeat)
                    rescheduled?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("reprogramar-mensaje")) }
                }
            }
            // Base común (10-dic): cómo está instalada, buzones de Recordatorios y registro técnico.
            if (store != null) {
                // Tus datos (11-dic): versión, protección de archivos, copias diarias y «Recuperar datos».
                item { DatosSegurosCard(store) }
                // Avisos fiables (10-dic): aviso de prueba («Fix Local Notification» en LiveContainer), cupo y aviso de seguridad.
                item { AvisosFiablesCard(data, store) }
                item { InstallModeCard(store) }
                item { ReminderInboxesCard(store) }
                // Plan 3.6 (10-dic): BGAppRefreshTask (solo instalada directamente).
                item { BackgroundRefreshCard(data) }
            }
            item { TechLogCard() }
        }
    }
}

/** Tipo de aviso en palabras (antes salían en inglés los que faltaban: «backup», «vault»…). Nunca el título ni el texto. */
internal fun kindLabel(kind: String): String = when (kind) {
    "task" -> "tarea"
    "watchdog" -> "aviso de seguridad"
    "event" -> "cuenta atrás"
    "cal" -> "cita"
    "doc" -> "documento"
    "vault" -> "documento de la bóveda"
    "rec" -> "registro"
    "daily" -> "resumen"
    "timer" -> "temporizador"
    "place" -> "lugar"
    "backup" -> "copia de seguridad"
    "budget" -> "presupuesto"
    "warranty" -> "garantía o devolución"
    "garage" -> "garaje"
    "parking" -> "aparcamiento"
    "cycle" -> "ciclo"
    else -> "otro"
}
