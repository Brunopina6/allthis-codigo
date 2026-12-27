package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.common.modules.NodeTree
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.NodeLock
import androidx.compose.runtime.collectAsState
import com.allthis.ios.data.Store
import com.allthis.ios.data.setNodeLocked

/** Nombre de un nodo para enseñarlo («Medicación, citas e historial»). */
internal fun nodeName(id: String): String = com.allthis.ios.data.RecordSpecs.byNode[id]?.title ?: com.allthis.ios.data.OwnNodes.byId(id)?.name ?: id

/** ¿Está protegida [nodeId] y sin abrir? Para lo suyo que se enseña desde otra sección. */
@Composable
internal fun closedNode(data: AppData, nodeId: String): Boolean {
    val open by NodeLock.unlocked.collectAsState()
    return nodeId in NodeLock.locked(data, open, Biometrics.kind() != null)
}

/** Lo mismo que [closedNode], mirado en este momento y no en lo último pintado. */
internal fun closedNow(data: AppData, nodeId: String): Boolean = nodeId in NodeLock.locked(data, NodeLock.unlocked.value, Biometrics.kind() != null)

/** Hace [action], que enseña algo de [nodeId]; si está protegida y sin abrir, antes pide Face ID. */
internal fun withNode(data: AppData, nodeId: String, action: () -> Unit) {
    if (!closedNow(data, nodeId)) return action()
    Biometrics.authenticate("Abrir ${nodeName(nodeId)}") { ok -> if (ok) { NodeLock.unlock(nodeId); action() } }
}

/** Pantalla de un nodo protegido: pide Face ID (o el código) al aparecer y con el botón. */
@Composable
fun NodeLockScreen(nodeId: String, method: String, onBack: () -> Unit, also: List<String> = emptyList(), onFail: () -> Unit = {}) {
    val name = nodeName(nodeId)
    var failed by remember { mutableStateOf(false) }
    // [also]: otros nodos protegidos que enseña la misma pantalla (se abren con el mismo Face ID).
    fun ask() = Biometrics.authenticate("Abrir $name") { ok -> if (ok) (listOf(nodeId) + also).forEach(NodeLock::unlock) else { failed = true; onFail() } }
    LaunchedEffect(nodeId) { ask() }
    Column(Modifier.fillMaxSize().testTag("nodo-bloqueado")) {
        ScreenTopBar("", onBack)
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$name está protegido", style = MaterialTheme.typography.headlineSmall, color = AllThisColors.Ink, textAlign = TextAlign.Center)
            Text("Confirma que eres tú para abrirlo.", color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Abrir con $method", ::ask, Modifier.testTag("desbloquear-nodo"), icon = AllThisIcons.LockOpen)
            if (failed) Text("No se ha podido comprobar. Inténtalo otra vez.", color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/**
 * Ajuste «Proteger secciones» (Ajustes › Seguridad), como «Proteger módulos con huella» de Android: activar no pide nada;
 * quitar la protección pide Face ID, para que nadie con el iPhone desbloqueado la quite sin ti.
 */
@Composable
internal fun NodeLockSettings(data: AppData, store: Store) {
    val method = Biometrics.kind()
    var open by remember { mutableStateOf(false) }
    val on = data.lockedNodes.filter { it in NodeLock.protectable }
    AllThisCard(Modifier.fillMaxWidth().testTag("proteger-secciones")) {
        Text("Proteger secciones", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
        Text(
            if (method == null) "Pon un código en el iPhone para poder proteger secciones."
            else "Piden $method al abrirlas, aunque AllThis esté desbloqueada. Hasta entonces no salen en el buscador, el Inicio, el asistente ni el resumen, " +
                "y sus avisos no enseñan el contenido en la pantalla bloqueada.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
        )
        if (on.isNotEmpty()) Text("Protegidas: " + on.joinToString(", ") { nodeName(it) }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp).testTag("secciones-protegidas"))
        // Lo que una regla sacó antes de proteger la sección está en Tareas o en la compra: AllThis no lo borra, pero lo dice.
        val out = remember(data) { com.allthis.ios.data.Rules.shownOutside(data) }
        if (out > 0) Text((if (out == 1) "1 tarea o producto que creó una regla con datos de una sección protegida sigue" else "$out tareas o productos que crearon tus reglas con datos de secciones protegidas siguen") +
            " a la vista en Tareas o en la compra. " + if (out == 1) "Bórralo si no quieres que se vea." else "Bórralos si no quieres que se vean.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("reglas-a-la-vista"))
        SubtleButton(if (open) "Ocultar la lista" else "Elegir secciones ›", { open = !open }, Modifier.testTag("elegir-secciones"))
        if (open) NodeLock.protectable.forEach { id ->
            val checked = id in data.lockedNodes
            SwitchRow(nodeName(id), checked, { v ->
                if (v) store.setNodeLocked(id, true)
                // Sin código en el iPhone no se puede comprobar nada: se deja quitar (la protección tampoco funcionaba).
                else if (method == null) store.setNodeLocked(id, false)
                else Biometrics.authenticate("Quitar la protección de ${nodeName(id)}") { ok -> if (ok) store.setNodeLocked(id, false) }
            }, Modifier.testTag("proteger-$id"), enabled = method != null || checked)
        }
    }
}
