package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AlarmSupport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DeliveryLog
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.Nagging
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.NotifyCheck
import com.allthis.ios.data.ReminderQuota
import com.allthis.ios.data.ReminderTick
import com.allthis.ios.data.ScheduleFailures
import com.allthis.ios.data.Store
import com.allthis.ios.data.SystemAlarms
import com.allthis.ios.data.setRealAlarms
import com.allthis.ios.data.stopNagging

// Agenda: avisos fiables (plan 3.2, 10-dic). En Ajustes › Avisos y en Diagnóstico: comprobar de verdad que los avisos llegan
// («Fix Local Notification» dentro de LiveContainer), el cupo de iOS y el aviso de seguridad, y «Alarmas de verdad» (AlarmKit).
// En Tareas: la tarjeta «… sigue insistiendo · Dejar de insistir».

private fun host(): HostInfo = runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN)

@Composable
private fun CardTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = AllThisColors.InkSoft) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)
}

/** Ajustes › Avisos: las dos tarjetas nuevas, debajo del interruptor de avisos. */
internal fun LazyListScope.avisosFiablesSettings(data: AppData, store: Store) {
    item(key = "avisos-fiables") { AvisosFiablesCard(data, store) }
    item(key = "alarmas-de-verdad") { AlarmasRealesCard(data, store) }
}

/**
 * «Que los avisos lleguen»: aviso de prueba a +10 s comprobado con iOS, cuántos avisos caben (64 menos los de otras apps, uno de
 * seguridad), cuándo llegará «Abre AllThis…» y el enlace para la automatización «Hora del día» de Atajos.
 */
@Composable
fun AvisosFiablesCard(data: AppData, store: Store) {
    val info = remember { host() }
    val lc = info.mode == InstallMode.LIVECONTAINER
    val tick by ReminderTick.status.collectAsState()
    // El número de programados baja solo al llegar la hora de cada aviso.
    var now by remember(tick) { mutableStateOf(Store.now()) }
    androidx.compose.runtime.LaunchedEffect(tick, now) {
        val next = tick.nextChange(now) ?: return@LaunchedEffect
        kotlinx.coroutines.delay((next - Store.now()).coerceAtLeast(0) + 500); now = Store.now()
    }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var copied by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth().testTag("avisos-fiables")) {
        CardTitle("Que los avisos lleguen")
        Note(if (lc)
            "Dentro de LiveContainer los avisos llegan a nombre de LiveContainer y solo si AllThis tiene activado «Corregir notificaciones locales» («Fix Local Notifications») en sus ajustes de LiveContainer (no viene activado). Tocar un aviso abre LiveContainer."
            else "Los avisos llegan a nombre de AllThis. Pruébalo una vez para estar seguro.",
            Modifier.testTag("avisos-modo"))
        SubtleButton("Enviar un aviso de prueba", {
            result = null
            Notifier.sendTest(NotifyCheck.SECONDS) { p -> result = NotifyCheck.message(p, info); if (result?.first == true) DeliveryLog.onTest(NotifyCheck.SECONDS) }
        }, Modifier.testTag("avisos-probar"), icon = AllThisIcons.Bell)
        // Por el mismo camino que una cuenta atrás (hora de calendario): la de 10 s usa otro disparador y podía llegar una y la otra no.
        SubtleButton("Probar como una cuenta atrás de 1 minuto", {
            result = null
            Notifier.sendTest(NotifyCheck.MINUTE) { p -> result = NotifyCheck.message(p, info, NotifyCheck.MINUTE); if (result?.first == true) DeliveryLog.onTest(NotifyCheck.MINUTE) }
        }, Modifier.testTag("avisos-probar-minuto"), icon = AllThisIcons.Bell)
        result?.let { (ok, text) ->
            Note(text, Modifier.padding(top = 4.dp).testTag("avisos-prueba-resultado"), if (ok) AllThisColors.Ink else AllThisColors.Danger)
        }
        DeliveryNote(if (tick.done) tick.pending(now) else null)
        Spacer(Modifier.height(8.dp))
        // Cupo: lo que de verdad se programó en la última vuelta (cifras, nada del contenido).
        if (tick.done) {
            Note(ReminderTick.quotaText(tick, now), Modifier.testTag("avisos-cupo"), AllThisColors.Ink)
            // Lo que no cabe aunque se abra AllThis (lugares o repetitivos): se dice aparte, en rojo, con qué hacer (revisión del 10-dic).
            ReminderTick.fixedCutText(tick, lc)?.let { Note(it, Modifier.padding(top = 4.dp).testTag("avisos-no-caben"), AllThisColors.Danger) }
        }
        // 11-dic (hoja de ruta 0.14, punto 4): fallos al programar los avisos, cuándo y de qué tipo (sin datos de ningún aviso).
        ScheduleFailuresNote(lc)
        Note(tick.watchdogAt?.let { at ->
            "Si no abres AllThis antes del ${Format.date(at.date.toString())} a las ${com.allthis.ios.data.HourMin.text(at.time)}, te llegará «Abre AllThis» para que no se pierdan los siguientes."
        } ?: "Las tomas sin fecha de fin y las rutinas se repiten solas: siguen llegando aunque no abras AllThis. Lo demás se pone al día cada vez que la abres.",
            Modifier.padding(top = 4.dp).testTag("avisos-seguridad"))
        Spacer(Modifier.height(8.dp))
        // Automatización opcional «Hora del día» de Atajos que abre AllThis y reprograma (con el iPhone bloqueado puede no abrirse).
        val link = InstallModes.shortcutLink("allthis://reprogramar", info, data.lcLaunchUrl)
        Note("Opcional: en Atajos › Automatización › «Hora del día», «Abrir URL» con este enlace pone los avisos al día cada mañana (con el iPhone bloqueado puede no abrirse).")
        Text(link, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 2.dp).testTag("avisos-enlace-reprogramar"))
        SubtleButton(if (copied) "Copiado" else "Copiar el enlace", { Clipboard.copy(link); copied = true }, Modifier.testTag("avisos-copiar-enlace"), icon = AllThisIcons.Copy)
    }
}

/** Programado, entregado y sin comprobar ([DeliveryLog]), y lo que en iOS silencia o retrasa los avisos. Se mira al entrar y al volver. */
@Composable
private fun DeliveryNote(scheduled: Int?) {
    val flow = remember { DeliveryLog.log }
    val log by flow.collectAsState()
    var env by remember { mutableStateOf<com.allthis.ios.data.NotifyEnvironment?>(null) }
    var round by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(round) { DeliveryLog.check { env = it } }
    androidx.compose.runtime.DisposableEffect(Unit) { val stop = com.allthis.ios.data.Biometrics.onForeground { round++ }; onDispose { stop() } }
    val now = remember(log, round, scheduled) { Store.now() }
    Spacer(Modifier.height(6.dp))
    DeliveryLog.testText(log, now)?.let { (ok, text) -> Note(text, Modifier.testTag("avisos-prueba-entrega"), if (ok) AllThisColors.Ink else AllThisColors.Danger) }
    Note(DeliveryLog.summary(log, now, scheduled), Modifier.padding(top = 2.dp).testTag("avisos-entrega"), AllThisColors.Ink)
    env?.let { e -> DeliveryLog.warnings(e).forEachIndexed { i, w -> Note(w, Modifier.padding(top = 2.dp).testTag("avisos-ajuste-$i"), AllThisColors.Danger) } }
    Note(DeliveryLog.FOCUS, Modifier.padding(top = 2.dp).testTag("avisos-concentracion"))
    SubtleButton("Comprobar la entrega", { round++ }, Modifier.testTag("avisos-comprobar"), icon = AllThisIcons.Refresh)
}

/**
 * Fallos al programar los avisos ([ScheduleFailures]): el último arriba, si ya se resolvió y qué hacer; después los anteriores.
 * Solo cuándo y de qué tipo: nunca el título, el texto ni la hora de ningún aviso.
 */
@Composable
private fun ScheduleFailuresNote(liveContainer: Boolean) {
    val flow = remember { ScheduleFailures.log }
    val log by flow.collectAsState()
    Spacer(Modifier.height(6.dp))
    val head = ScheduleFailures.headline(log)
    if (head == null) {
        Note(ScheduleFailures.okLine(log), Modifier.testTag("avisos-fallos-ninguno"))
        return
    }
    val solved = log.lastOkAt > (log.failures.firstOrNull()?.at ?: 0)
    Note(head, Modifier.testTag("avisos-fallos-resumen"), if (solved) AllThisColors.Ink else AllThisColors.Danger)
    ScheduleFailures.advice(log, liveContainer)?.let { Note(it, Modifier.padding(top = 2.dp).testTag("avisos-fallos-consejo")) }
    log.failures.take(5).forEachIndexed { i, f ->
        Note(ScheduleFailures.line(f), Modifier.padding(top = 2.dp).testTag("avisos-fallo-$i"), AllThisColors.Ink)
    }
    if (log.failures.size > 5) Note("Y ${log.failures.size - 5} más antiguos.")
    SubtleButton("Ocultar estos fallos", { ScheduleFailures.clear() }, Modifier.testTag("avisos-fallos-ocultar"))
}

/** «Alarmas de verdad (AlarmKit)»: interruptor y explicación según el modo (en LiveContainer 3.8.0 no se puede, y se dice). */
@Composable
fun AlarmasRealesCard(data: AppData, store: Store) {
    val info = remember { host() }
    var refresh by remember { mutableStateOf(0) }
    val auth = remember(refresh) { runCatching { SystemAlarms.authorization() }.getOrDefault(com.allthis.ios.data.AlarmAuth.UNAVAILABLE) }
    val available = remember(refresh) { runCatching { SystemAlarms.available() }.getOrDefault(false) }
    val status = AlarmSupport.status(info, available, auth)
    var msg by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("alarmas-reales-tarjeta")) {
        SwitchRow("Alarmas de verdad", data.realAlarmsOn, { on ->
            msg = null
            if (!on) { store.setRealAlarms(false); return@SwitchRow }
            SystemAlarms.requestPermission { err ->
                refresh++
                if (err == null) store.setRealAlarms(true) else msg = err
            }
        }, Modifier.testTag("alarmas-reales"), subtitle = "Cuentas atrás con «Alarma» y temporizadores", enabled = status.usable || data.realAlarmsOn)
        Note(status.text, Modifier.testTag("alarmas-explicacion"), if (status.usable) AllThisColors.InkSoft else AllThisColors.Danger)
        if (status.usable) Note("Las horas de descanso se respetan en las cuentas atrás (la alarma suena al acabar el descanso); los temporizadores suenan siempre. " +
            "El aparcamiento sigue con aviso normal.", Modifier.padding(top = 4.dp))
        msg?.let { Note(it, Modifier.padding(top = 4.dp).testTag("alarmas-mensaje"), AllThisColors.Danger) }
    }
}

/**
 * «"Llamar" sigue insistiendo · Dejar de insistir» (plan 3.2 c): según los datos (tarea pendiente que insiste y ya avisó), no según
 * los avisos entregados. Así vale también si se tocó el aviso con AllThis cerrada y la pulsación se perdió (LiveContainer).
 */
@Composable
fun NaggingCard(data: AppData, store: Store) {
    val now = remember(data) { Format.nowLocal() }
    val list = remember(data, now) { Nagging.active(data, now) }
    if (list.isEmpty()) return
    AllThisCard(Modifier.fillMaxWidth().testTag("insistiendo")) {
        list.take(3).forEach { t ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("«${t.title}» sigue insistiendo", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("insistiendo-${t.id}"))
                    Note("${com.allthis.ios.data.Tasks.nagLabel(t.nagMinutes)}. Si dejas de insistir, seguirá avisando a su hora, pero sin repetir.")
                }
                SubtleButton("Dejar de insistir", { store.stopNagging(t.id) }, Modifier.testTag("dejar-insistir-${t.id}"))
            }
        }
        if (list.size > 3) Note("Y ${list.size - 3} más.")
    }
}
