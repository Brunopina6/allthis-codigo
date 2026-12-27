package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Format
import com.allthis.ios.data.Geo
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.Location
import com.allthis.ios.data.MapPin
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.NearbyFilter
import com.allthis.ios.data.NearbyKind
import com.allthis.ios.data.NearbyList
import com.allthis.ios.data.NearbyOsm
import com.allthis.ios.data.NearbyPlace
import com.allthis.ios.data.NearbyRepo
import com.allthis.ios.data.NearbyResult
import com.allthis.ios.data.NearbySource
import com.allthis.ios.data.NearbyRow
import com.allthis.ios.data.OpenState
import com.allthis.ios.data.OpeningHours
import com.allthis.ios.data.PinTone
import com.allthis.ios.data.PlaceHit
import com.allthis.ios.data.PlaceSearch
import com.allthis.ios.data.Time
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val RADII = listOf(250, 500, 1000, 2000, 5000, 10_000)

private fun radiusLabel(m: Int) = if (m < 1000) "$m m" else "${m / 1000} km"

/**
 * A mi alrededor (17-dic): lugares cercanos con mapa y lista por distancia. La ubicación es opcional: también se puede escribir
 * una zona o mantener pulsado el mapa para buscar ahí. Se dice de quién son los datos (Mapas de Apple u OpenStreetMap); sin estrellas ni opiniones.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NearbyScreen(onBack: () -> Unit, onBat: () -> Unit) {
    // Lo escrito, lo buscado y lo que se está buscando siguen tras un bloqueo; al salir se corta.
    val scope = rememberScreenWork()
    val cards = rememberSaveableStateHolder()
    var center by rememberField(remember { NearbyRepo.saved()?.let { LatLon(it.lat, it.lon) } })
    // No se recuerda: al volver, el mapa se crea otra vez con el encuadre de lo buscado, no con el que se dejó.
    var movedTo by remember { mutableStateOf<LatLon?>(null) }
    var centerLabel by rememberField(if (center != null) "Última zona buscada" else "")
    var me by rememberField<LatLon?>(null)
    var filter by rememberField(NearbyFilter())
    var places by rememberField<List<NearbyPlace>>(emptyList())
    var status by rememberField<String?>(null)
    var loading by rememberField(false)
    var searched by rememberField(false)
    var query by rememberField("")
    var hits by rememberField<List<PlaceHit>>(emptyList())
    var selected by rememberField<String?>(null)
    // Lugar tocado en el mapa: su ficha se abre al pie (en la lista quedaría mucho más abajo, sin verse).
    var sheet by rememberField(false)

    var request by rememberField(0)
    var job by rememberField<Job?>(null)
    var source by rememberField<NearbySource?>(null)
    // Tipos y radio de lo que se enseña: si la persona los cambia después, hay que volver a buscar.
    var asked by rememberField<Pair<Set<NearbyKind>, Int>?>(null)
    var slow by rememberField(false)
    // Última elección de sitio (ubicación, zona, opción o mapa): una respuesta de ubicación o de zona que llegue después de otra
    // elección no cambia el centro ni busca.
    var pick by rememberField(0)
    // Zona escrita que el iPhone está buscando (21-dic: en GitHub no contestó en 16 s y la pantalla no decía nada). Se ve, tiene
    // plazo ([NearbyRepo.zoneMs]) y se puede cancelar; cualquier otra elección la corta y su respuesta tardía se descarta.
    var zoneAsked by rememberField<String?>(null)
    var zoneCancel by rememberField<(() -> Unit)?>(null)
    var zoneTimer by rememberField<Job?>(null)
    fun dropZone() {
        zoneTimer?.cancel(); zoneTimer = null
        val cancel = zoneCancel; zoneCancel = null; cancel?.invoke()
        zoneAsked = null
    }
    /**
     * Nueva elección de sitio: primero invalida la anterior y luego corta la zona pendiente. En ese orden porque cancelar puede
     * llamar al bloque de la petición cancelada (revisión de Codex): esa respuesta ya no es la última y se descarta.
     */
    fun newPick(): Int { val mine = ++pick; dropZone(); return mine }
    AtScreenEnd { pick++; dropZone(); scope.cancel() }
    // Aquí y no en su tarjeta: otra zona corta la descarga de horarios aunque la tarjeta no esté a la vista.
    val transit = rememberZoneLoad(center)

    /** Una búsqueda a la vez: la nueva corta la anterior, y solo la última toca la pantalla, también si acaba mal. */
    fun launchSearch(block: suspend (Long) -> NearbyResult) {
        job?.cancel()
        status = null
        loading = true
        slow = false
        val mine = ++request
        val wanted = filter.kinds to filter.radiusM
        job = scope.launch {
            try {
                val now = Time.millis(Format.nowLocal())
                val r = block(now)
                if (mine != request) return@launch
                places = r.places
                source = r.source
                asked = wanted
                searched = r.error == null || r.places.isNotEmpty()
                status = when {
                    r.error != null -> r.error
                    r.partial && r.source == NearbySource.APPLE -> "Mapas de Apple no ha contestado por todos los tipos: puede haber más lugares."
                    r.partial -> "OpenStreetMap respondió a medias: puede haber más lugares. Prueba con menos radio o menos tipos."
                    r.fromCache && r.savedAtMs != null -> {
                        val snap = NearbyRepo.saved()
                        "No responde ningún buscador: se enseña lo último guardado" + (snap?.let { s -> " (hace ${s.ageHours(now)} h)" + if (s.stale(now)) ". Puede estar desfasado." else "." } ?: ".")
                    }
                    else -> null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (mine == request) status = "No se ha podido buscar. Inténtalo de nuevo."
            } finally {
                if (mine == request) loading = false
            }
        }
    }

    fun run(c: LatLon) {
        newPick()
        movedTo = null
        sheet = false
        center = c
        places = emptyList()
        source = null
        searched = false
        launchSearch { now -> NearbyRepo.search(c, filter.radiusM, filter.kinds, now) { slow = true } }
    }

    fun stop() { request++; job?.cancel(); loading = false; status = "Búsqueda cancelada." }

    val now = Format.nowLocal()
    val rows = remember(places, center, filter, now.hour, now.minute) { center?.let { NearbyList.rows(places, it, filter, now) }.orEmpty() }
    // Un lugar que deja de verse (filtro, radio u otra búsqueda) se suelta: al quitar el filtro su ficha no vuelve a abrirse sola.
    LaunchedEffect(rows) { if (rows.none { it.place.id == selected }) { selected = null; sheet = false } }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("A mi alrededor", onBack, icon = AllThisIcons.Map)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("cerca-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("cerca-zona")) {
                    Text("¿Dónde buscar?", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
                    Text(if (center == null) "Usa tu ubicación, escribe una zona o mantén pulsado el mapa." else "Buscando alrededor de: ${centerLabel.ifBlank { "el punto elegido" }}.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("cerca-centro"))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Usar mi ubicación", {
                            status = null
                            val mine = newPick()
                            Location.current { pos, why ->
                                if (mine == pick) {
                                    if (pos == null) status = why ?: "No se ha podido saber dónde estás. Puedes escribir una zona o elegirla en el mapa."
                                    else { me = pos; centerLabel = "tu ubicación"; run(pos) }
                                }
                            }
                        }, Modifier.testTag("cerca-ubicacion"), icon = AllThisIcons.Map)
                    }
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("cerca-buscar-zona"),
                        label = { Text("Zona o dirección (p. ej. Vitoria-Gasteiz)") }, singleLine = true)
                    SubtleButton("Buscar zona", {
                        status = null
                        val mine = newPick()
                        val asked = query
                        hits = emptyList()
                        zoneAsked = asked
                        zoneTimer = scope.launch {
                            delay(NearbyRepo.zoneMs)
                            if (mine == pick) {
                                zoneTimer = null
                                pick++
                                dropZone()
                                status = "No se ha encontrado la zona en ${NearbyRepo.zoneMs / 1000} s. Comprueba la conexión y vuelve a pulsar «Buscar zona»."
                            }
                        }
                        val cancel = PlaceSearch.find(asked) { found ->
                            if (mine == pick) {
                                zoneTimer?.cancel(); zoneTimer = null; zoneCancel = null; zoneAsked = null
                                when {
                                    found == null -> status = "No se ha podido buscar la zona (sin conexión)."
                                    found.isEmpty() -> status = "No se ha encontrado «$asked»."
                                    found.size == 1 -> { centerLabel = found.single().label; run(found.single().position) }
                                    else -> hits = found.take(5)
                                }
                            }
                        }
                        // Si ya contestó (o se eligió otra cosa), no queda nada que cancelar.
                        if (mine == pick && zoneAsked != null) zoneCancel = cancel
                    }, Modifier.testTag("cerca-buscar-zona-boton"))
                    zoneAsked?.let { z ->
                        Text("Buscando la zona «$z»…", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                            modifier = Modifier.padding(top = 4.dp).testTag("cerca-zona-buscando").semantics { liveRegion = LiveRegionMode.Polite })
                        SubtleButton("Cancelar", { pick++; dropZone(); status = "Búsqueda de la zona cancelada." }, Modifier.testTag("cerca-zona-cancelar"))
                    }
                    hits.forEach { h -> SubtleButton(h.label, { centerLabel = h.label; hits = emptyList(); run(h.position) }, Modifier.testTag("cerca-zona-opcion")) }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("cerca-tipos")) {
                    items(NearbyKind.entries.toList(), key = { it.key }) { k ->
                        SoftChip(k.label, k in filter.kinds, Modifier.testTag("cerca-tipo-${k.key}")) {
                            filter = filter.copy(kinds = if (k in filter.kinds) filter.kinds - k else filter.kinds + k)
                        }
                    }
                }
            }
            item {
                Text("Radio", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp).testTag("cerca-radio")) {
                    items(RADII) { r -> SoftChip(radiusLabel(r), r == filter.radiusM, Modifier.testTag("cerca-radio-$r")) { filter = filter.copy(radiusM = r) } }
                }
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftChip("Abierto ahora", filter.openNow, Modifier.testTag("cerca-abierto")) { filter = filter.copy(openNow = !filter.openNow) }
                    SoftChip("Accesible", filter.accessible, Modifier.testTag("cerca-accesible")) { filter = filter.copy(accessible = !filter.accessible) }
                    SoftChip("Gratis", filter.freeOnly, Modifier.testTag("cerca-gratis")) { filter = filter.copy(freeOnly = !filter.freeOnly) }
                }
            }
            item {
                PrimaryButton(if (loading) "Buscando…" else "Buscar aquí", { center?.let(::run) }, Modifier.fillMaxWidth().testTag("cerca-buscar"),
                    enabled = center != null && !loading && filter.kinds.isNotEmpty())
                if (loading) {
                    if (slow) Text("Mapas de Apple no contesta. Probando con OpenStreetMap: puede tardar hasta un minuto.", style = MaterialTheme.typography.bodySmall,
                        color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp).testTag("cerca-lento").semantics { liveRegion = LiveRegionMode.Polite })
                    SubtleButton("Cancelar la búsqueda", ::stop, Modifier.testTag("cerca-cancelar"))
                }
            }
            item {
                val pins = rows.take(60).map { r -> MapPin(r.place.id, r.place.position, r.place.title, subtitle = r.place.nearbyKind?.one.orEmpty(), tone = PinTone.PLACE) }
                val frame = center?.let { c -> MapPins.frame(pins, c) ?: MapPins.frame(listOf(MapPin("centro", c, "Centro", radiusMeters = filter.radiusM)), null) }
                AllThisMap(pins, frame, selected, { selected = it; sheet = true }, Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(20.dp)).testTag("cerca-mapa"),
                    me = me, onPick = { p -> centerLabel = "el punto elegido en el mapa"; run(p) },
                    onMoved = { v -> movedTo = v.takeIf { NearbyList.movedEnough(it, frame?.center, filter.radiusM) } })
                // «Buscar aquí» (rediseño, orden 6): al mover el mapa lejos de lo buscado se ofrece buscar en el centro visible.
                movedTo?.let { v ->
                    PrimaryButton("Buscar en esta zona del mapa", { movedTo = null; centerLabel = "la zona del mapa"; run(v) },
                        Modifier.fillMaxWidth().padding(top = 6.dp).testTag("cerca-buscar-mapa"), enabled = !loading && filter.kinds.isNotEmpty(), icon = AllThisIcons.Search)
                }
                Text("Mantén pulsado el mapa para buscar en ese punto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp))
            }
            status?.let { s -> item { Text(s, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Danger, modifier = Modifier.testTag("cerca-estado")) } }
            val changed = asked?.let { (k, m) -> !k.containsAll(filter.kinds) || filter.radiusM > m } == true
            if (searched && !loading && changed) item {
                Text("Has cambiado los tipos o el radio. Pulsa «Buscar aquí» para actualizar la lista.", style = MaterialTheme.typography.bodyMedium,
                    color = AllThisColors.InkSoft, modifier = Modifier.testTag("cerca-cambiado"))
            }
            if (searched && rows.isEmpty() && !loading && !changed) item {
                Text(when {
                    places.isNotEmpty() -> "Ningún lugar cumple los filtros."
                    source == NearbySource.APPLE -> "Mapas de Apple no tiene lugares de estos tipos dentro del radio."
                    source == NearbySource.BOTH -> "Ni Mapas de Apple ni OpenStreetMap tienen lugares de estos tipos dentro del radio."
                    else -> "No hay lugares de estos tipos en OpenStreetMap dentro del radio."
                },
                    style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("cerca-vacio"))
            }
            // Apple no da horario, accesibilidad ni precio: se dice, y completar con OpenStreetMap lo decide la persona (tarda).
            if (searched && source == NearbySource.APPLE && !changed) item {
                Column {
                    Text((if (filter.openNow || filter.accessible || filter.freeOnly) "Con estos filtros hace falta OpenStreetMap. " else "") +
                        "Mapas de Apple no dice el horario, si es accesible ni si es gratis.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                        modifier = Modifier.testTag("cerca-sin-datos"))
                    if (!loading) SubtleButton("Completar con OpenStreetMap", {
                        center?.let { c -> val base = places; launchSearch { now -> NearbyRepo.complete(c, filter.radiusM, filter.kinds, now, base) } }
                    }, Modifier.testTag("cerca-completar"))
                    Text("Puede tardar hasta un minuto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
            if (rows.isNotEmpty()) item {
                Text("${rows.size} lugar${if (rows.size == 1) "" else "es"} · del más cercano al más lejano", style = MaterialTheme.typography.labelLarge,
                    color = AllThisColors.InkSoft, modifier = Modifier.testTag("cerca-cuantos"))
            }
            items(rows, key = { it.place.id }) { r -> PlaceRow(r, r.place.id == selected && !sheet) { selected = r.place.id; sheet = false } }
            card(cards, "transporte") { TransitSection(center, scope, transit) }
            item(key = "tarjetas") { TransitCardsCard(onBat) }
            // De dónde salen los lugares: solo cuando un buscador ha contestado (antes de buscar no se atribuye nada a nadie).
            source?.let { s -> item { Text(when (s) {
                NearbySource.APPLE -> "Lugares de Mapas de Apple. Puede no tenerlos todos. Sin valoraciones."
                NearbySource.BOTH -> "Lugares de Mapas de Apple. ${NearbyOsm.ATTRIBUTION}. Puede no tenerlos todos. Sin valoraciones."
                NearbySource.OSM -> NearbyOsm.ATTRIBUTION + ". Sin valoraciones: OpenStreetMap no las tiene."
            }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("cerca-fuente")) } }
        }
        rows.firstOrNull { sheet && it.place.id == selected }?.let { r ->
            // Cada lugar con su propia ficha: si no, la nueva se abriría desplazada como se dejó la anterior y sin verse el nombre.
            key(r.place.id) { PlaceSheet(r) { sheet = false } }
        }
    }
}

/** Ficha al pie del lugar tocado en el mapa: el mapa y la lista siguen a mano detrás; se cierra con la X. */
@Composable
private fun PlaceSheet(r: NearbyRow, onClose: () -> Unit) {
    HorizontalDivider(color = AllThisColors.Outline)
    Row(Modifier.fillMaxWidth().heightIn(max = 260.dp).testTag("cerca-ficha").semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 10.dp, bottom = 10.dp)) { PlaceInfo(r, true) }
        IconButton(onClose, Modifier.testTag("cerca-ficha-cerrar")) { Icon(AllThisIcons.Close, "Cerrar la ficha de ${r.place.title}", tint = AllThisColors.InkMuted) }
    }
}

@Composable
private fun PlaceRow(r: NearbyRow, selected: Boolean, onSelect: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("cerca-lugar"), onClick = onSelect) { PlaceInfo(r, selected) }
}

/** Datos de un lugar y, si está abierto, sus rutas y contacto (lo usan la lista y la ficha del mapa). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceInfo(r: NearbyRow, selected: Boolean) {
    val p = r.place
    Column {
        Text(p.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
        Text(listOfNotNull(p.nearbyKind?.one, p.operator.takeIf { it.isNotBlank() && it != p.title }, Geo.distanceText(r.meters)).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text(OpeningHours.label(r.open), style = MaterialTheme.typography.bodySmall,
            color = when (r.open) { OpenState.OPEN -> AllThisColors.Sage; OpenState.CLOSED -> AllThisColors.Danger; OpenState.UNKNOWN -> AllThisColors.InkMuted },
            modifier = Modifier.testTag("cerca-abierto-${r.open.name.lowercase()}"))
        if (p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (selected) {
            if (p.hours.isNotBlank()) Text("Horario en OpenStreetMap: ${p.hours}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            if (p.fee != null) Text(if (p.fee) "De pago" else "Gratis", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SubtleButton("A pie", { Links.open(NearbyList.routeUrl(p, 'w')) }, Modifier.testTag("cerca-ruta-pie"))
                SubtleButton("Coche", { Links.open(NearbyList.routeUrl(p, 'd')) })
                SubtleButton("Transporte", { Links.open(NearbyList.routeUrl(p, 'r')) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (p.website.isNotBlank()) SubtleButton("Web", { Links.open(p.website) })
                if (p.phone.isNotBlank()) SubtleButton("Llamar", { Links.open("tel:" + p.phone.filter { it.isDigit() || it == '+' }) })
            }
        }
    }
}

