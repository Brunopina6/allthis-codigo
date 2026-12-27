package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Badge
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Channel
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.Links
import com.allthis.ios.data.M3u
import com.allthis.ios.data.Net
import com.allthis.ios.data.Playlist
import com.allthis.ios.data.Secrets
import com.allthis.ios.data.Store
import com.allthis.ios.data.StreamCheck
import com.allthis.ios.data.Tone
import com.allthis.ios.data.fetch
import com.allthis.ios.data.removeFinderFileFav
import com.allthis.ios.data.toggleFinderFileFav
import com.allthis.core.designsystem.component.pressable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

// ───────────────────────────── File Finder ─────────────────────────────

@Composable
fun FinderScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var q by rememberPlain()
    var shownFor by rememberField("")
    var repos by rememberField<List<GitHub.Repo>?>(null)
    var status by rememberField<String?>(null)
    var open by rememberField<String?>(null)
    var favMsg by rememberField<String?>(null)
    // Lo pedido sigue tras un bloqueo; al salir se corta.
    val favScope = rememberScreenWork()
    AtScreenEnd { favScope.cancel() }
    var asked by rememberField(0)
    // 9-dic: buscar también ARCHIVOS dentro de las publicaciones, como Android (por defecto, proyectos como antes).
    // 16-dic: se abre en «Archivos», que es lo que se viene a buscar y donde están todos los sitios. «Proyectos» es solo GitHub.
    var what by rememberField("Archivos")
    val files by rememberField(remember { FileSearchState() })
    androidx.compose.runtime.DisposableEffect(files) { onDispose { if (hasLogin(files.query)) files.query = "" } }
    fun search(text: String) {
        val t = text.trim()
        if (t.isBlank()) return
        GitHub.repoFromLink(t)?.let { open = it; return }
        store.addFinderSearch(t)
        status = "Buscando en GitHub…"; repos = null; shownFor = ""; val mine = ++asked
        Net.get(GitHub.searchUrl(t)) { body ->
            // La de otra búsqueda que contesta tarde no pisa a la última.
            if (mine != asked) return@get
            val r = body?.let(GitHub::repos)
            repos = r; shownFor = if (hasLogin(t)) "" else t
            status = when { r == null -> "GitHub no responde o se ha llegado al límite de búsquedas (10 por minuto sin cuenta). Espera un poco."; r.isEmpty() -> "Sin resultados."; else -> null }
        }
    }
    // Un enlace de GitHub compartido desde otra app (10-dic, plan 3.4): se abre como si se hubiera pegado aquí.
    androidx.compose.runtime.LaunchedEffect(Unit) { com.allthis.ios.data.SharedHandoff.takeGithub()?.let { what = "Proyectos"; q = it; search(it) } }
    open?.let { repo -> RepoScreen(repo, repo in data.finderFavs, { store.toggleFinderFav(repo) }, { open = null }, store, favScope, data.finderFileFavs); return }
    val pending = com.allthis.ios.data.FinderUpdates.pending(data).toMap()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("File Finder", onBack, icon = nodeStyle("tools.finder").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(listOf("Archivos", "Proyectos"), what, { it }, { what = it }, Modifier.testTag("buscar-que")) }
            if (what == "Archivos") fileSearchItems(files, data, store, favScope) { open = it } else item {
                AllThisTextField(q, { q = it }, "Programa, proyecto o enlace de GitHub", Modifier.fillMaxWidth().testTag("buscar-github"), leading = AllThisIcons.Search)
                Spacer(Modifier.height(8.dp))
                PrimaryButton("Buscar", { search(q) }, Modifier.fillMaxWidth().testTag("buscar"), enabled = q.isNotBlank())
            }
            if (data.finderFavs.isNotEmpty()) {
                item { Text("Favoritos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink) }
                items(data.finderFavs, key = { "fav-$it" }) { r ->
                    AllThisCard(Modifier.fillMaxWidth(), onClick = { open = r }) {
                        Text(r, color = AllThisColors.Ink)
                        pending[r]?.let { NewVersionBadge(it) }
                    }
                }
            }
            // Archivos favoritos (Android: pestaña «Favoritos» de File Finder), con descarga comprobada y quitar.
            if (data.finderFileFavs.isNotEmpty()) {
                item { Text("Archivos favoritos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("titulo-archivos-favoritos")) }
                items(data.finderFileFavs, key = { "favfile-" + it.url }) { f ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("archivo-favorito")) {
                        Text(f.name, color = AllThisColors.Ink, style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(f.from.label, f.repo.takeIf { it != f.from.label }, f.tag.ifBlank { null }, if (f.size > 0) GitHub.size(f.size) else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.pressable { if (f.from == com.allthis.ios.data.FinderSource.GITHUB) open = f.repo else Links.open(f.page) })
                        FlowRow {
                            SubtleButton("Descargar", { favScope.launch { favMsg = startDownload(store, f.repo, f.release(), f.asset()) } }, Modifier.testTag("descargar-favorito-${f.name}"), icon = AllThisIcons.Download)
                            SubtleButton("Quitar", { store.removeFinderFileFav(f.url) }, Modifier.testTag("quitar-favorito-${f.name}"))
                        }
                    }
                }
                favMsg?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-favorito")) } }
            }
            downloadItems(data, store) { com.allthis.ios.data.DownloadQueue.toTrash(store, it) }
            item { FinderSettings(data, store) }
            if (what == "Proyectos" && repos == null && status == null && data.finderHistory.isNotEmpty()) item {
                Text("Últimas búsquedas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                ChoiceChips(data.finderHistory.take(12), "", { it }, { q = it; search(it) })
                TextButton(onClick = { store.clearFinderSearches() }, modifier = Modifier.testTag("borrar-busquedas")) { Text("Borrar búsquedas recientes") }
            }
            status?.let { item { AllThisCard(Modifier.fillMaxWidth().testTag("estado-github")) { Text(it, color = AllThisColors.Ink) } } }
            // Se ha escrito otra cosa sin buscarla: se dice de qué son.
            if (what == "Proyectos" && shownFor.isNotBlank() && q.trim() != shownFor) item {
                Text("Esto es de «$shownFor»." + if (q.isBlank()) "" else " Pulsa «Buscar» para buscar lo escrito ahora.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("resultados-de"))
            }
            if (what == "Proyectos") items(repos.orEmpty(), key = { it.fullName }) { r ->
                AllThisCard(Modifier.fillMaxWidth().testTag("repo"), onClick = { open = r.fullName }) {
                    Text(r.fullName, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    if (r.description.isNotBlank()) Text(r.description, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull("★ ${r.stars}", r.language.ifBlank { null }, "actualizado ${r.updated}", if (r.archived) "archivado" else null).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
            if (what == "Proyectos" && repos == null && status == null && data.finderFavs.isEmpty() && data.finderFileFavs.isEmpty() && data.finderHistory.isEmpty()) item {
                EmptyState(AllThisIcons.Search, "Busca en GitHub", "Encuentra programas y sus versiones publicadas. También puedes pegar un enlace de GitHub.")
            }
        }
    }
}

@Composable
private fun RepoScreen(repo: String, fav: Boolean, onFav: () -> Unit, onBack: () -> Unit, store: Store, scope: CoroutineScope, fileFavs: List<com.allthis.ios.data.FinderFileFav> = emptyList()) {
    var releases by rememberField<List<GitHub.Release>?>(null, false, repo)
    var status by rememberField<String?>("Cargando versiones…", false, repo)
    var kind by rememberField("Todos", false, repo)
    var dlMsg by rememberField<String?>(null, false, repo)
    androidx.compose.runtime.LaunchedEffect(repo) {
        if (releases != null) return@LaunchedEffect // al volver de un bloqueo ya están
        val r = Net.fetch(GitHub.releasesUrl(repo))?.let(GitHub::releases)
        releases = r
        status = when { r == null -> "No se pudieron cargar las versiones (límite de GitHub o sin conexión)."; r.isEmpty() -> "Este proyecto no publica versiones descargables."; else -> null }
        // Abrir un favorito marca su última versión como vista (deja de salir como «nueva»).
        if (r != null && repo in store.data.value.finderFavs) com.allthis.ios.data.FinderUpdates.latestTag(r)?.let { com.allthis.ios.data.FinderUpdates.markSeen(store, repo, it) }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(repo.substringAfter('/'), onBack) {
            IconButton(onFav) { Icon(if (fav) AllThisIcons.Check else AllThisIcons.Add, if (fav) "Quitar de favoritos" else "Añadir a favoritos", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SubtleButton("Abrir en GitHub", { Links.open("https://github.com/$repo") }) }
            dlMsg?.let { item { AllThisCard(Modifier.fillMaxWidth()) { Text(it, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-descargar")) } } }
            items(com.allthis.ios.data.DownloadQueue.jobs.filter { it.repo == repo }, key = { "job-" + it.id }) { JobCard(it) }
            status?.let { item { AllThisCard(Modifier.fillMaxWidth().testTag("estado-versiones")) { Text(it, color = AllThisColors.Ink) } } }
            val kinds = listOf("Todos") + releases.orEmpty().flatMap { r -> r.assets.map { it.kind } }.distinct().sorted()
            if (kinds.size > 2) item { ChoiceChips(kinds, kind, { it }, { kind = it }) }
            items(releases.orEmpty(), key = { it.tag }) { r ->
                AllThisCard(Modifier.fillMaxWidth().testTag("version")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        if (r.prerelease) BadgePill(Badge("Prueba", Tone.WARN))
                    }
                    Text(r.date, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    val assets = r.assets.filter { kind == "Todos" || it.kind == kind }
                    if (assets.isEmpty()) Text("Sin archivos para este filtro.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    assets.forEach { a ->
                        SubtleButton("${a.name} · ${GitHub.size(a.size)} · ${a.kind}", { Links.open(a.url) }, color = ThemeState.current.accent)
                        Row {
                            SubtleButton("Descargar", { scope.launch { dlMsg = startDownload(store, repo, r, a) } }, Modifier.testTag("descargar-${a.name}"), icon = AllThisIcons.Download)
                            // Archivo favorito, como el botón «Favorito» de cada archivo en Android.
                            val isFav = com.allthis.ios.data.FinderFileFavs.isFav(fileFavs, a.url)
                            SubtleButton(if (isFav) "Quitar favorito" else "Favorito", { store.toggleFinderFileFav(repo, r.tag, a) },
                                Modifier.testTag("fav-archivo-${a.name}"), icon = if (isFav) AllThisIcons.StarFilled else AllThisIcons.Star)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── IPTV ─────────────────────────────

@Composable
fun IptvScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var openId by rememberField<String?>(null)
    var preview by rememberField<M3u.Parsed?>(null)
    var name by rememberField("")
    // Una lista pegada puede llevar usuario y clave en los enlaces: esa no se recuerda tras un bloqueo.
    // La vista previa sí sigue: tapa las claves, y al guardarla van con la lista, como hasta ahora.
    val private = { t: String -> hasLogin(t) || com.allthis.ios.data.IptvSecrets.secretRangesInText(t).isNotEmpty() }
    var paste by rememberPlain(private)
    val seen by rememberField(remember { booleanArrayOf(false) })
    androidx.compose.runtime.DisposableEffect(seen) { seen[0] = true; onDispose { seen[0] = false } }
    var msg by rememberField<String?>(null)
    var confirm by remember { mutableStateOf<Playlist?>(null) }
    var reading by rememberField(false)
    var ocrNote by rememberField<String?>(null)
    data.playlists.firstOrNull { it.id == openId }?.let { p -> PlaylistScreen(p, store, { openId = null }); return }
    fun load(text: String?) {
        if (text == null) return
        val p = M3u.parse(text)
        if (p.channels.isEmpty()) msg = "No hay canales en ese texto. Debe ser una lista M3U o enlaces http(s)."
        else { preview = p; msg = null }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("IPTV Analyzer", onBack, icon = nodeStyle("tools.iptv").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val pv = preview
            if (pv != null) {
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("vista-previa")) {
                        Text("Vista previa: ${pv.channels.size} canales" + if (pv.skipped > 0) " (${pv.skipped} líneas no válidas ignoradas)" else "", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                        IptvPreviewSummary(pv)
                        pv.channels.take(8).forEach { Text("• ${it.name} — ${Secrets.mask(it.url)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Spacer(Modifier.height(8.dp))
                        AllThisTextField(name, { name = it }, "Nombre de la lista", Modifier.fillMaxWidth().testTag("nombre-lista"))
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Guardar lista", { store.addPlaylist(name, pv.channels, pv.epg); preview = null; paste = ""; name = ""; ocrNote = null }, Modifier.fillMaxWidth().testTag("guardar-lista"))
                        SubtleButton("Descartar", { preview = null })
                    }
                }
            } else {
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Text("Importar una lista", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                        Text("Solo listas que tengas derecho a usar. Los usuarios y contraseñas de los enlaces se ocultan en pantalla y se quitan al exportar.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton("Abrir archivo M3U", { BackupFiles.pickText(::load) }, Modifier.fillMaxWidth().testTag("abrir-m3u"))
                        Spacer(Modifier.height(8.dp))
                        AllThisTextField(paste, { paste = it }, "O pega aquí la lista o los enlaces", Modifier.fillMaxWidth().testTag("pegar-m3u"), singleLine = false, minLines = 3)
                        FlowRow {
                            SubtleButton("Revisar lo pegado", { load(paste) }, Modifier.testTag("revisar"))
                            // Lista en una foto o captura: se lee con OCR y se deja en el cuadro para corregirla antes de revisarla y guardarla.
                            SubtleButton(if (reading) "Leyendo…" else "Leer de una foto", {
                                if (!reading) com.allthis.ios.data.Device.photoWithoutLocation { p, e ->
                                    if (p == null) { if (e != null) msg = e; return@photoWithoutLocation }
                                    reading = true
                                    com.allthis.ios.data.Ocr.recognize(p, com.allthis.ios.data.Docs.ocrLanguages, {}) { t, err ->
                                        reading = false
                                        runCatching { com.allthis.ios.data.Device.delete(p) }
                                        val fixed = t?.let(com.allthis.ios.data.IptvOcr::fix).orEmpty()
                                        if (fixed.isBlank()) { msg = err ?: "No se ha encontrado texto en la foto."; ocrNote = null }
                                        // Llega con la app bloqueada y lleva usuario o clave: no se guarda, y se dice.
                                        else if (!seen[0] && private(fixed)) { msg = "La foto lleva un usuario o una clave y la app se bloqueó mientras se leía: no se ha guardado. Vuelve a leerla."; ocrNote = null }
                                        // Debajo de lo que ya hubiera escrito, sin pisarlo.
                                        else { paste = if (paste.isBlank()) fixed else paste.trimEnd() + "\n" + fixed; msg = null; ocrNote = "Texto leído de la foto. Corrige lo que haga falta (sobre todo los enlaces) y pulsa «Revisar lo pegado»." }
                                    }
                                }
                            }, Modifier.testTag("iptv-foto"), icon = AllThisIcons.Photo)
                        }
                        ocrNote?.takeIf { paste.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("iptv-ocr-aviso")) }
                    }
                }
            }
            msg?.let { item { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("mensaje-iptv")) } }
            if (data.playlists.isEmpty() && pv == null) item { EmptyState(AllThisIcons.Search, "Sin listas", "Importa una lista M3U para ver sus canales, buscarlos y comprobar cuáles responden.") }
            items(data.playlists, key = { it.id }) { p ->
                AllThisCard(Modifier.fillMaxWidth().testTag("lista"), onClick = { openId = p.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                            Text("${p.channels.size} canales · ${p.channels.map { it.group }.filter { it.isNotBlank() }.distinct().size} grupos", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            // Como Android: se ve qué listas tienen marcada la comprobación autorizada.
                            if (p.permission) BadgePill(Badge("Comprobación autorizada", Tone.GOOD))
                        }
                        IconButton({ confirm = p }) { Icon(AllThisIcons.Delete, "Borrar lista", tint = AllThisColors.InkSoft) }
                    }
                }
            }
        }
    }
    confirm?.let { p -> ConfirmDelete("¿Borrar la lista «${p.name}»? No se puede deshacer.", { store.deletePlaylist(p.id); confirm = null }, { confirm = null }) }
}

// La lista abierta (PlaylistScreen): en IptvReview.kt (revisión de Herramientas, 8-dic).
