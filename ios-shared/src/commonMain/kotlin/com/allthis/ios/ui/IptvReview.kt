package com.allthis.ios.ui

import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Badge
import com.allthis.ios.data.Channel
import com.allthis.ios.data.IptvHistory
import com.allthis.ios.data.IptvNorm
import com.allthis.ios.data.IptvQuery
import com.allthis.ios.data.IptvRules
import com.allthis.ios.data.IptvState
import com.allthis.ios.data.M3u
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetPath
import com.allthis.ios.data.Playlist
import com.allthis.ios.data.Secrets
import com.allthis.ios.data.Store
import com.allthis.ios.data.Tone
import com.allthis.ios.data.setPlaylistPermission
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

// Revisión de Herramientas (8-dic): la lista IPTV abierta como en Android (feature-iptv `IptvScreen`): buscador sin tildes,
// categorías con «Sin categoría», filtro por estado, orden, comprobación de 4 en 4 que se puede cancelar y se guarda,
// «es un equipo de mi red» y exportar con credenciales solo si se pide expresamente.

/** Resumen de la vista previa: duplicados fusionados, guías, credenciales. */
@Composable
internal fun IptvPreviewSummary(pv: M3u.Parsed) {
    val lines = listOfNotNull(
        pv.merged.takeIf { it > 0 }?.let { "$it duplicados fusionados (se guardan sus otros nombres y logotipos)" },
        pv.epg.size.takeIf { it > 0 }?.let { "Guía de programación (EPG): $it" },
        pv.withSecrets.takeIf { it > 0 }?.let { "$it con usuario, clave o token en el enlace: se ocultan en pantalla y se quitan al exportar" },
        pv.channels.count { IptvNorm.group(it.group) == null }.takeIf { it > 0 }?.let { "$it sin categoría" },
    )
    lines.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("resumen-iptv")) }
    // 9-dic, como Android: un #EXTINF al final sin su dirección indica que el archivo llegó cortado.
    if (pv.truncated) Text("El archivo parece cortado al final: falta la dirección de la última entrada.", style = MaterialTheme.typography.bodySmall,
        color = AllThisColors.Danger, modifier = Modifier.testTag("iptv-cortado"))
}

private const val BATCH = 30

@Composable
internal fun PlaylistScreen(p: Playlist, store: Store, onBack: () -> Unit) {
    var q by rememberField("", false, p.id)
    var group by rememberField("Todos", false, p.id)
    var status by rememberField("Cualquier estado", false, p.id)
    var sort by rememberField("Importación", false, p.id)
    var checking by remember { mutableStateOf<Job?>(null) }
    var askCreds by remember { mutableStateOf(false) }
    var renaming by rememberField(false, false, p.id)
    var openChannel by rememberField<String?>(null, false, p.id)
    val scope = rememberCoroutineScope()
    val groups = IptvQuery.groups(p.channels)
    val statusFilters = linkedMapOf("Cualquier estado" to null, "Responden" to IptvState.OK, "Sin permiso" to IptvState.AUTH, "No existen" to IptvState.MISSING,
        "Error" to IptvState.ERROR, "No responden" to IptvState.NO_ANSWER, "Bloqueados" to IptvState.BLOCKED,
        "Sin DNS" to IptvState.DNS, "Redirecciones" to IptvState.TOO_MANY_REDIRECTS, "Sin comprobar" to "")
    val shown = IptvQuery.apply(
        p.channels, q,
        group = group.takeIf { it != "Todos" && it != "Favoritos" },
        status = statusFilters[status]?.takeIf { it.isNotEmpty() },
        onlyFavorites = group == "Favoritos", onlyUnchecked = status == "Sin comprobar", sort = sort,
    )
    suspend fun probe(c: Channel) {
        val pre = IptvState.precheck(c.url, p.localNetwork)
        if (pre != null) { store.setChannelCheck(p.id, c.url, pre, -1); return }
        val t0 = Store.now()
        // 10-dic (plan 3.7): DNS antes de conectar (5 s como mucho) y cada redirección comprobada otra vez (anti-SSRF), 5 como mucho.
        val out = com.allthis.ios.data.IptvCheck.run(c.url, p.localNetwork)
        store.setChannelCheck(p.id, c.url, out.state, Store.now() - t0)
    }
    // 9-dic: aviso (sin permiso o sin conexión), confirmación del permiso y progreso de la pasada, como Android.
    var notice by rememberField<String?>(null, false, p.id)
    var askPermission by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0 to 0) }
    // Con la app en pausa iOS corta la red: seguir marcaría como caídos canales que funcionan.
    StoppedByLock({ checking != null }, { checking?.cancel(); checking = null }) { notice = "$STOPPED_BY_LOCK Los canales ya comprobados se han guardado." }
    fun check(list: List<Channel>) {
        // Como Android: sin «Tengo permiso» no se hace ninguna petición, y sin conexión se avisa en vez de marcar todo «No responde».
        IptvRules.blockReason(p, NetPath.current())?.let { notice = it; return }
        notice = null
        // Cada pasada comprueba los siguientes 30 sin comprobar (o, si ya están todos, vuelve a empezar), de 4 en 4.
        val todo = list.filter { it.lastState.isBlank() }.ifEmpty { list }.take(BATCH)
        if (todo.isEmpty()) return
        progress = 0 to todo.size
        checking = scope.launch {
            try { todo.chunked(4).forEach { chunk -> coroutineScope { chunk.map { c -> async { probe(c) } }.awaitAll() }; progress = (progress.first + chunk.size) to todo.size } }
            finally { checking = null }
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(p.name, onBack) {
            IconButton({ renaming = true }) { Icon(AllThisIcons.Edit, "Cambiar el nombre", tint = AllThisColors.SageDark) }
            // Nombre de archivo como Android (sin «/» ni signos que impidan escribirlo) y con la guía de la lista.
            IconButton({ BackupFiles.share(IptvRules.fileName(p.name), M3u.export(p, epg = p.epg)) }) { Icon(AllThisIcons.Share, "Exportar sin credenciales", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { AllThisTextField(q, { q = it }, "Buscar canal o categoría", Modifier.fillMaxWidth().testTag("buscar-canal"), leading = AllThisIcons.Search) }
            if (groups.size > 1 || p.channels.any { it.favorite }) item {
                Column {
                    ChoiceChips(listOf("Todos", "Favoritos") + groups.take(40).map { it.first }, group, { it }, { group = it })
                    Text(groups.take(40).joinToString(" · ") { "${it.first} ${it.second}" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (p.channels.any { it.lastState.isNotBlank() }) item { ChoiceChips(statusFilters.keys.toList(), status, { it }, { status = it }) }
            item { ChoiceChips(IptvQuery.SORTS, sort, { "Orden: $it" }, { sort = it }) }
            item {
                val checked = p.channels.filter { it.lastState.isNotBlank() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (checked.isEmpty()) "${shown.size} de ${p.channels.size} canales" else "Comprobados ${checked.size}: ${checked.count { it.lastState == IptvState.OK }} responden",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f).testTag("diagnostico"))
                    if (checking == null) SubtleButton("Comprobar (hasta $BATCH)", { check(shown) })
                    else SubtleButton("Cancelar", { checking?.cancel(); checking = null }, Modifier.testTag("cancelar-comprobacion"))
                }
                if (checking != null) Text("Comprobando ${progress.first} de ${progress.second} (máximo 4 a la vez)", style = MaterialTheme.typography.bodySmall,
                    color = AllThisColors.InkSoft, modifier = Modifier.testTag("progreso-iptv"))
                notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("aviso-comprobar")) }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tengo permiso para comprobar esta lista", color = AllThisColors.Ink)
                        Text("Es mía, es pública y autorizada o mi proveedor me da acceso legítimo. Sin esto no se conecta con ningún servidor.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Switch(p.permission, { on -> if (on) askPermission = true else store.setPlaylistPermission(p.id, false) },
                        colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag("permiso-iptv").spokenName("Tengo permiso para comprobar esta lista"))
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Es un equipo de mi red", color = AllThisColors.Ink)
                        Text("Permite comprobar enlaces a tu red local o a este teléfono. Si no, no se conecta con ellos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Switch(p.localNetwork, { store.setPlaylistLocal(p.id, it) }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag("red-local").spokenName("Es un equipo de mi red"))
                }
            }
            // Claves únicas aunque una lista antigua tenga dos canales iguales (con claves repetidas la pantalla se cerraba).
            val page = shown.take(500)
            val keys = IptvRules.keys(page)
            itemsIndexed(page, key = { i, _ -> keys[i] }) { i, c ->
                val key = keys[i]
                AllThisCard(Modifier.fillMaxWidth().testTag("canal"), onClick = { openChannel = if (openChannel == key) null else key }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(c.group.ifBlank { null }, Secrets.mask(c.url), c.latencyMs.takeIf { it >= 0 && c.lastState == IptvState.OK }?.let { "$it ms" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (c.altNames.isNotEmpty()) Text("También: " + c.altNames.take(3).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (c.lastState.isNotBlank()) BadgePill(Badge(IptvState.label(c.lastState), if (c.lastState == IptvState.OK) Tone.GOOD else Tone.BAD))
                        IconButton({ store.toggleChannelFav(p.id, c.url) }) { Icon(if (c.favorite) AllThisIcons.StarFilled else AllThisIcons.Star, if (c.favorite) "Quitar de favoritos" else "Añadir a favoritos", tint = if (c.favorite) favoriteTint() else AllThisColors.InkMuted) }
                    }
                    if (openChannel == key) Column(Modifier.testTag("historial-canal")) {
                        Text("HISTORIAL (últimas ${IptvHistory.max})", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                        val lines = IptvHistory.lines(c)
                        if (lines.isEmpty()) Text(if (c.lastState.isNotBlank()) "Última: " + IptvState.label(c.lastState) else "Aún no se ha comprobado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("historial-linea")) }
                    }
                }
            }
            if (shown.size > 500) item { Text("Mostrando 500 de ${shown.size}. Usa el buscador o los grupos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
            item { SubtleButton("Exportar con usuario y clave…", { askCreds = true }, Modifier.testTag("exportar-con-credenciales"), color = AllThisColors.InkSoft) }
            // Como Android: se avisa de que, sin credenciales, esos canales salen con «USUARIO/CLAVE» y no funcionarán tal cual.
            IptvRules.withSecrets(p).takeIf { it > 0 }?.let { n -> item {
                Text("$n ${if (n == 1) "canal lleva" else "canales llevan"} usuario, clave o token: al exportar sin credenciales salen con «USUARIO/CLAVE» y no funcionarán en un reproductor hasta que pongas tus datos.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("aviso-exportar"))
            } }
            item {
                Text("Comprobar que un enlace responde no garantiza que se pueda ver, ni que tengas derecho a verlo. Usa solo listas legítimas.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
    if (askCreds) AlertDialog(
        onDismissRequest = { askCreds = false },
        containerColor = AllThisColors.Surface,
        title = { Text("¿Exportar con credenciales?", color = AllThisColors.Ink) },
        text = { Text("El archivo llevará tu usuario y tu contraseña en claro. Quien lo reciba podrá usar tu cuenta. Compártelo solo con un reproductor o una persona de confianza.", color = AllThisColors.Ink) },
        confirmButton = { TextButton({ BackupFiles.share(IptvRules.fileName(p.name), M3u.export(p, includeCredentials = true, epg = p.epg)); askCreds = false }, Modifier.testTag("confirmar-credenciales")) { Text("Exportar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ askCreds = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
    if (askPermission) AlertDialog(
        onDismissRequest = { askPermission = false },
        containerColor = AllThisColors.Surface,
        title = { Text("¿Tienes permiso?", color = AllThisColors.Ink) },
        text = {
            Text("Confirma que esta lista es tuya, es pública y autorizada o que tu proveedor te da acceso legítimo. AllThis solo pedirá a cada servidor la cabecera (HEAD), " +
                "como mucho 4 a la vez, y nunca probará otros usuarios ni contraseñas. Las direcciones http viajan sin cifrar: quien controle la red podría ver la dirección y los datos de acceso que lleve.",
                color = AllThisColors.Ink)
        },
        confirmButton = { TextButton({ store.setPlaylistPermission(p.id, true); notice = null; askPermission = false }, Modifier.testTag("confirmar-permiso")) { Text("Tengo permiso", color = AllThisColors.SageDark) } },
        dismissButton = { TextButton({ askPermission = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
    if (renaming) {
        var name by rememberField(p.name)
        AlertDialog(
            onDismissRequest = { renaming = false },
            containerColor = AllThisColors.Surface,
            title = { Text("Nombre de la lista", color = AllThisColors.Ink) },
            text = { AllThisTextField(name, { name = it.take(60) }, "Nombre", Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ store.renamePlaylist(p.id, name); renaming = false }) { Text("Guardar", color = AllThisColors.SageDark) } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
}
