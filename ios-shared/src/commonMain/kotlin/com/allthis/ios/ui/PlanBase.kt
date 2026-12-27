package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.FeatureState
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.Time
import com.allthis.ios.data.setLcLaunchUrl

// Tarjetas de la base común (10-dic): en Diagnóstico («Cómo está instalada AllThis», buzones y registro técnico) y en
// «Atajos de Apple» (buzón de la bandeja y enlace para LiveContainer).

private fun hostInfo(): HostInfo = runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN)

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = modifier)
}

/** «Cómo está instalada AllThis»: modo, versión de LiveContainer, qué funciona en cada modo y el enlace para Atajos. */
@Composable
fun InstallModeCard(store: Store) {
    val data by store.data.collectAsState()
    val info = remember { hostInfo() }
    var pasted by remember { mutableStateOf(data.lcLaunchUrl) }
    var msg by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("diagnostico-instalacion")) {
        Title("Cómo está instalada AllThis")
        Text(InstallModes.headline(info), color = AllThisColors.Ink, modifier = Modifier.testTag("instalacion-modo"))
        if (info.iosVersion.isNotBlank()) Small("iOS ${info.iosVersion}")
        Small(if (info.mode == InstallMode.LIVECONTAINER)
            "Para pasar a la instalación directa: haz una copia .allthis aquí, instala AllThis con SideStore, importa la copia y no borres esta hasta comprobar que la otra funciona."
            else "Qué se puede usar instalada así y qué no («Todavía no»: este modo lo permitiría, pero AllThis aún no lo trae). Dentro de LiveContainer cambia: se explica al abrirla allí.")
        InstallModes.features(info).forEach { f ->
            val color = when (f.state) {
                FeatureState.YES -> AllThisColors.Ink
                FeatureState.PARTIAL, FeatureState.NOT_YET -> AllThisColors.InkSoft
                FeatureState.NO -> AllThisColors.Danger
            }
            Column(Modifier.padding(top = 6.dp).testTag("instalacion-funcion-${f.key}")) {
                Text("${f.title}: ${f.state.label}", fontWeight = FontWeight.SemiBold, color = color, style = MaterialTheme.typography.bodyMedium)
                Small(f.why)
            }
        }
        if (info.mode == InstallMode.LIVECONTAINER || data.lcLaunchUrl.isNotBlank()) {
            Text("Enlace para abrir AllThis desde Atajos", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, modifier = Modifier.padding(top = 10.dp))
            Small("En LiveContainer, mantén pulsada AllThis › «Add to Home Screen» › «Copy Launch URL» y pégalo aquí (sirve para abrirla siempre en el mismo contenedor). Si no, se usa lo detectado.")
            AllThisTextField(pasted, { pasted = it.take(2_000) }, "Copy Launch URL de LiveContainer", Modifier.fillMaxWidth().testTag("instalacion-pegar"))
            Row {
                SubtleButton("Guardar", { msg = store.setLcLaunchUrl(pasted) ?: if (pasted.isBlank()) "Quitado: se usa lo detectado." else "Guardado." },
                    Modifier.testTag("instalacion-guardar"), icon = AllThisIcons.Check)
            }
            val example = InstallModes.shortcutLink("allthis://nuevo", info, data.lcLaunchUrl)
            Small(InstallModes.shortcutLinkKind(info, data.lcLaunchUrl), Modifier.testTag("instalacion-tipo-enlace"))
            Small("Ejemplo (abre «¿Qué quieres añadir?»):")
            SelectionContainer {
                Text(example, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink, modifier = Modifier.testTag("instalacion-enlace"))
            }
            Row { SubtleButton("Copiar", { Clipboard.copy(example); msg = "Enlace copiado. Ponlo en la acción «Abrir URLs» de Atajos." }, Modifier.testTag("instalacion-copiar"), icon = AllThisIcons.Copy) }
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("instalacion-mensaje")) }
    }
}

/** Estado de los buzones de Recordatorios, con «Revisar ahora», «Preparar» y «Probar». */
@Composable
fun ReminderInboxesCard(store: Store) {
    val status by Inboxes.status.collectAsState()
    var msg by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("diagnostico-buzones")) {
        Title("Buzones de Recordatorios")
        Small("Los atajos de Apple dejan un recordatorio en una lista «AllThis · …» y AllThis lo recoge al abrirse, al volver a ella o, si está abierta, en cuanto llega. Después lo marca como completado: nunca lo borra.")
        Inboxes.specs().forEach { spec -> InboxRow(store, spec.key) { msg = it } }
        if (status.lastRunAt > 0) Small("Última revisión: ${Time.hhmm(status.lastRunAt)}" + (status.skipped?.let { " · $it" } ?: ""), Modifier.testTag("buzones-ultima"))
        status.log.take(8).forEach { e ->
            Text("${Time.hhmm(e.at)}  ${e.key} · ${e.tipo} · ${e.outcome}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink)
        }
        Row {
            SubtleButton("Revisar ahora", {
                Inboxes.sync(store, com.allthis.ios.data.AppTrigger.MANUAL) { st ->
                    msg = st.skipped ?: "Revisado: ${st.lists.values.sumOf { it.saved }} nuevos, ${st.lists.values.sumOf { it.repeated }} repetidos."
                }
            }, Modifier.testTag("buzones-revisar"), icon = AllThisIcons.Refresh)
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("buzones-mensaje")) }
    }
}

/** Una fila de buzón: qué es, su estado, «Preparar» y «Probar». */
@Composable
private fun InboxRow(store: Store, key: String, onMessage: (String) -> Unit) {
    val data by store.data.collectAsState()
    Inboxes.status.collectAsState().value // vuelve a dibujar con cada revisión
    val spec = Inboxes.spec(key) ?: return
    var explain by remember(key) { mutableStateOf(false) }
    Column(Modifier.padding(top = 8.dp).testTag("buzon-$key")) {
        Text(spec.title, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Small(Inboxes.describe(data, key), Modifier.testTag("buzon-estado-$key"))
        val ready = key in data.reminderListIds
        if (explain && !ready) Column(Modifier.padding(top = 4.dp).testTag("buzon-aviso-$key")) {
            // Antes del aviso de iOS: su texto (project.yml) habla de «Ver mis Recordatorios»; aquí se dice lo que hace el buzón.
            Text(Inboxes.consentText(spec), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
            FlowRow {
                SubtleButton("Preparar", { explain = false; Inboxes.prepare(store, key, onMessage) }, Modifier.testTag("buzon-aviso-seguir-$key"), icon = AllThisIcons.Check)
                SubtleButton("Cancelar", { explain = false }, Modifier.testTag("buzon-aviso-cancelar-$key"))
            }
        } else FlowRow {
            SubtleButton(if (ready) "Preparar otra vez" else "Preparar", { if (ready) Inboxes.prepare(store, key, onMessage) else explain = true },
                Modifier.testTag("buzon-preparar-$key"), icon = AllThisIcons.Check)
            if (ready) SubtleButton("Probar", { Inboxes.test(store, key, onMessage) }, Modifier.testTag("buzon-probar-$key"), icon = AllThisIcons.Repeat)
        }
    }
}

/** En «Atajos de Apple»: apuntar en «Vaciar mi mente» desde Siri o un atajo a través de Recordatorios (sin abrir AllThis). */
@Composable
fun BandejaInboxCard(store: Store) {
    var msg by remember { mutableStateOf<String?>(null) }
    val spec = Inboxes.bandeja
    AllThisCard(Modifier.fillMaxWidth().testTag("atajo-buzon-bandeja")) {
        Text("Apuntar sin abrir AllThis (Siri y Recordatorios)", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Small("Funciona también dentro de LiveContainer. Pulsa «Preparar»: AllThis crea la lista «${spec.listName}» en Recordatorios. Después:")
        listOf(
            "Con Siri: «Oye Siri, añade comprar pilas a ${spec.listName}».",
            "Con un atajo: acción «Añadir recordatorio nuevo» en la lista «${spec.listName}». En las notas puedes poner un enlace allthis://capturar?texto=… o un diccionario {\"v\":1,\"tipo\":\"captura\",\"texto\":…}.",
            "Al abrir AllThis (o al volver a ella) el apunte aparece en «Vaciar mi mente» y el recordatorio se marca como completado. No se borra nada.",
        ).forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) }
        InboxRow(store, spec.key) { msg = it }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("atajo-buzon-mensaje")) }
    }
}

/** En la tarjeta de LiveContainer de «Atajos de Apple»: el enlace que de verdad hay que usar en este iPhone. */
@Composable
fun LaunchLinkHint(store: Store, url: String, onCopied: (String) -> Unit) {
    val data by store.data.collectAsState()
    val info = remember { hostInfo() }
    val link = InstallModes.shortcutLink(url, info, data.lcLaunchUrl)
    Column(Modifier.padding(top = 8.dp).testTag("atajo-enlace-lanzamiento")) {
        Small(InstallModes.shortcutLinkKind(info, data.lcLaunchUrl))
        SelectionContainer { Text(link, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink) }
        Row { SubtleButton("Copiar este", { Clipboard.copy(link); onCopied("Copiado el enlace para este iPhone.") }, Modifier.testTag("atajo-enlace-lanzamiento-copiar"), icon = AllThisIcons.Copy) }
        Small("Para pegar el «Copy Launch URL» de LiveContainer: Ajustes › Diagnóstico › «Cómo está instalada AllThis».")
    }
}

/** Registro técnico: últimas líneas, último cierre, Copiar, Compartir y Vaciar (con confirmación). */
@Composable
fun TechLogCard() {
    val version by TechLog.version.collectAsState()
    val lines = remember(version) { TechLog.lines() }
    val crash = remember(version) { TechLog.lastCrash() }
    var confirm by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    AllThisCard(Modifier.fillMaxWidth().testTag("diagnostico-registro")) {
        Title("Registro técnico")
        Small("Solo códigos técnicos (qué enlace llegó, si un buzón se revisó, si la app se cerró por un fallo): nunca importes, comercios, títulos ni textos tuyos. Se guarda 14 días en este iPhone y solo sale si lo copias o lo compartes.")
        Text("${lines.size} líneas", style = mono, color = AllThisColors.Ink, modifier = Modifier.testTag("registro-cuantas"))
        if (crash != null) Column(Modifier.padding(top = 6.dp).testTag("registro-cierre")) {
            Text("Último cierre", fontWeight = FontWeight.SemiBold, color = AllThisColors.Danger)
            Text(crash.lines().take(4).joinToString("\n"), style = mono, color = AllThisColors.Ink)
        }
        Column(Modifier.padding(top = 6.dp).testTag("registro-lineas"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (lines.isEmpty()) Text("Vacío", style = mono, color = AllThisColors.InkSoft)
            lines.takeLast(15).reversed().forEach { Text(it, style = mono, color = AllThisColors.Ink) }
        }
        FlowRow {
            SubtleButton("Copiar", { Clipboard.copy(TechLog.export(hostInfo())); msg = "Registro copiado." }, Modifier.testTag("registro-copiar"), icon = AllThisIcons.Copy)
            SubtleButton("Compartir", { BackupFiles.share("registro-tecnico.txt", TechLog.export(hostInfo())) }, Modifier.testTag("registro-compartir"), icon = AllThisIcons.Share)
        }
        if (!confirm) Row { SubtleButton("Vaciar", { confirm = true }, Modifier.testTag("registro-vaciar"), color = AllThisColors.Danger, icon = AllThisIcons.Delete) }
        else Column(Modifier.testTag("registro-vaciar-confirmar")) {
            Text("¿Vaciar el registro técnico y el último cierre? No se toca ningún dato tuyo.", color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
            FlowRow {
                SubtleButton("Vaciar", { TechLog.clear(); confirm = false; msg = "Registro vaciado." }, Modifier.testTag("registro-vaciar-si"), color = AllThisColors.Danger)
                SubtleButton("Cancelar", { confirm = false }, Modifier.testTag("registro-vaciar-no"))
            }
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("registro-mensaje")) }
    }
}
