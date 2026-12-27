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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.Links
import com.allthis.ios.data.PermAnswer
import com.allthis.ios.data.PermRow
import com.allthis.ios.data.PermSnapshot
import com.allthis.ios.data.PermState
import com.allthis.ios.data.PermissionAsk
import com.allthis.ios.data.PermissionFeatures
import com.allthis.ios.data.PermissionManager
import com.allthis.ios.data.Permissions
import com.allthis.ios.data.Store
import com.allthis.ios.data.declineFeature
import com.allthis.ios.data.finishPermissionGuide

/**
 * Asistente de permisos: uno cada vez, con para qué sirve, y la pregunta de iOS solo al pulsar «Continuar». Si el permiso ya está dado
 * pero la función de AllThis que lo usa está apagada, ofrece encenderla ([PermissionFeatures]). Al final, el estado real de iOS y de
 * AllThis. Se puede dejar para luego y repetir desde el Centro de permisos. [auto]: ha salido solo al abrir la app.
 */
@Composable
fun PermissionGuideScreen(store: Store, auto: Boolean = false, onBack: () -> Unit) {
    val info = remember { runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN) }
    val data by store.data.collectAsState()
    var snap by remember { mutableStateOf<PermSnapshot?>(null) }
    var round by remember { mutableStateOf(0) }
    // Lo ya preguntado a iOS en esta vuelta (no se repite aunque iOS no llegue a decidir) y lo que ya está contestado del todo.
    var asked by remember { mutableStateOf(emptySet<String>()) }
    var done by remember { mutableStateOf(emptySet<String>()) }
    var total by remember { mutableStateOf(0) }
    // Se pidieron, pero iOS no llegó a enseñar la pregunta: no se pasa de largo como si estuviera resuelto.
    var stuck by remember { mutableStateOf(emptyMap<String, PermAnswer>()) }
    var busy by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(round) { Permissions.snapshot { s -> if (snap == null) total = PermissionManager.steps(store.data.value, s, info, auto).size; snap = s } }
    DisposableEffect(Unit) { val stop = Biometrics.onForeground { round++ }; onDispose { stop() } }
    val finish = { store.finishPermissionGuide(); onBack() }
    OverrideGuideBack(finish)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Preparar AllThis", finish, icon = AllThisIcons.Lock)
        val s = snap ?: return@Column
        val rows = Permissions.rows(s, info).associateBy { it.key }
        fun granted(key: String) = rows[key]?.let { PermissionFeatures.works(key, it.state) } == true
        val left = PermissionManager.steps(data, s, info, auto).filter { it !in done && (it !in asked || it in stuck || granted(it)) }
        val now = left.firstOrNull()?.let(rows::get)
        // Al acabar se vuelve a preguntar a iOS: el resumen no sale de lo que se cree que ha pasado.
        LaunchedEffect(now == null) { if (now == null) round++ }
        LazyColumn(Modifier.testTag("asistente-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (now != null) {
                val feature = PermissionFeatures.of(now.key)?.takeIf { granted(now.key) }
                item {
                    Text("Elige qué puede usar AllThis en este iPhone. Nada es obligatorio y puedes cambiarlo cuando quieras.",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("asistente-${now.key}")) {
                        Text("${(total - left.size + 1).coerceAtLeast(1)} de ${total.coerceAtLeast(left.size)}", style = MaterialTheme.typography.labelLarge,
                            color = AllThisColors.SageDeep, modifier = Modifier.testTag("asistente-cuenta"))
                        Text(feature?.title ?: now.title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Heading,
                            modifier = Modifier.padding(top = 4.dp))
                        if (feature != null) Text("iOS ya da el permiso de ${now.title}, pero esta función está apagada en AllThis.", style = MaterialTheme.typography.bodyMedium,
                            color = AllThisColors.Danger, modifier = Modifier.padding(top = 6.dp).testTag("asistente-apagada"))
                        Text(feature?.detail ?: (now.detail + if (now.key == "avisos") " Al permitirlos se encienden solos en AllThis." else ""),
                            style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                        if (feature != null) PrimaryButton("Activar", {
                            busy = true; msg = null
                            PermissionFeatures.enable(now.key, store, info) { err -> busy = false; msg = err; done = done + now.key }
                        }, Modifier.fillMaxWidth().testTag("asistente-activar"), enabled = !busy)
                        else PrimaryButton(if (now.key in stuck || slow) "Volver a intentarlo" else "Continuar", {
                            busy = true; slow = false; msg = null; stuck = stuck - now.key
                            PermissionAsk.ask(now.key, store, info) { a, fresh ->
                                // Cuenta lo que diga iOS ahora: si lo ha concedido y la función sigue apagada, se ofrece en este mismo paso; si la
                                // pregunta no ha salido, se queda aquí con el porqué.
                                snap = fresh; asked = asked + now.key; busy = false; slow = false
                                if (a.state == PermState.NOT_ASKED) stuck = stuck + (now.key to a) else { stuck = stuck - now.key; msg = a.text }
                            }
                        }, Modifier.fillMaxWidth().testTag("asistente-continuar"), enabled = !busy || slow)
                        if (busy && feature == null) PermWaiting(now.key, info, slow) { slow = true }
                        stuck[now.key]?.takeIf { feature == null }?.let { PermResult(now.key, it) }
                        SubtleButton(if (now.key in stuck || slow) "Seguir sin este permiso" else "Ahora no", {
                            msg = null; done = done + now.key; busy = false; slow = false
                            if (feature != null) store.declineFeature(now.key)
                        }, Modifier.testTag("asistente-saltar"))
                    }
                }
            } else {
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("asistente-final")) {
                        Text("Así queda AllThis", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Heading)
                        Text("Es lo que dicen iOS y AllThis ahora mismo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = 8.dp))
                        PermissionManager.order.mapNotNull(rows::get).forEach { r ->
                            Row(Modifier.padding(top = 5.dp)) {
                                WordText(r.title, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                                Text(r.state.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("asistente-estado-${r.key}"),
                                    color = when (r.state) { PermState.GRANTED -> AllThisColors.SageDeep; PermState.DENIED, PermState.RESTRICTED -> AllThisColors.Danger; else -> AllThisColors.InkSoft })
                            }
                            // Se pidió y la pregunta no llegó a salir: aquí sigue el porqué, para poder arreglarlo.
                            stuck[r.key]?.takeIf { r.state == PermState.NOT_ASKED }?.let { PermResult(r.key, it) }
                            FeatureLine(r, data, store, info) { msg = it; round++ }
                        }
                        if (PermissionManager.denied(s, info).isNotEmpty())
                            SubtleButton("Cambiar los denegados en Ajustes", { Links.open("app-settings:") }, Modifier.testTag("asistente-ajustes"), icon = AllThisIcons.Settings)
                        s.biometrics?.let {
                            Text("Para bloquear AllThis con $it: Ajustes › Seguridad. iOS lo preguntará al activarlo.", style = MaterialTheme.typography.bodySmall,
                                color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                        }
                        PrimaryButton("Terminar", finish, Modifier.fillMaxWidth().testTag("asistente-terminar"), icon = AllThisIcons.Check)
                    }
                }
            }
            msg?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("asistente-mensaje")) } }
        }
    }
}

/** Debajo de un permiso: si su función de AllThis está encendida de verdad, y cómo encenderla si iOS ya la deja. */
@Composable
internal fun FeatureLine(r: PermRow, data: AppData, store: Store, info: HostInfo, onResult: (String?) -> Unit) {
    val f = PermissionFeatures.of(r.key) ?: return
    val on = f.isOn(data)
    val works = PermissionFeatures.works(r.key, r.state)
    // Sin permiso y apagada no hay nada que contar.
    if (!on && !works) return
    Text(
        when { on && works -> "«${f.title}»: encendido"; on -> "«${f.title}» está encendido, pero iOS no lo deja funcionar."; else -> "«${f.title}»: apagado en AllThis" },
        style = MaterialTheme.typography.bodySmall, color = if (on && works) AllThisColors.InkSoft else AllThisColors.Danger, modifier = Modifier.testTag("funcion-estado-${r.key}"),
    )
    if (!on) SubtleButton("Activar", { PermissionFeatures.enable(r.key, store, info, onResult) },
        Modifier.testTag("funcion-activar-${r.key}").semantics { contentDescription = "Activar «${f.title}»" }, icon = AllThisIcons.Check)
}

/** El gesto de volver también cuenta como visto: no reaparece en cada apertura. */
@Composable
private fun OverrideGuideBack(finish: () -> Unit) = com.allthis.ios.OverrideBack(onBack = finish)

/**
 * Cuántas veces ha pasado la app a activa mientras se ve esta pantalla, también la primera tras abrirse. El asistente se vuelve a
 * mirar con cada una ([com.allthis.ios.data.PermissionGuideGate]): una app con escenas arranca en segundo plano (21-dic).
 */
@Composable
fun rememberActivations(): Int {
    var n by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val stop = Biometrics.onActive { n++ }
        onDispose { stop() }
    }
    return n
}
