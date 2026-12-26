package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.ios.data.AppData
import com.allthis.ios.data.ChargeFilters
import com.allthis.ios.data.ChargerFilter
import com.allthis.ios.data.MobilityFavs
import com.allthis.ios.data.setChargerFilter
import com.allthis.ios.data.setFuelOnlyFavs
import com.allthis.ios.data.setFuelPrefs
import com.allthis.ios.data.onlyFavs
import com.allthis.ios.data.toggleMobilityFav
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.Badge
import com.allthis.ios.data.Charger
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.load
import com.allthis.ios.data.Format
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.FuelCache
import com.allthis.ios.data.FuelProduct
import com.allthis.ios.data.Geo
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.Location
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.Net
import com.allthis.ios.data.Store
import com.allthis.ios.data.Tone

/** Lo descargado se guarda mientras la app está abierta (30 min), para no bajar 10 MB cada vez. */
internal object MobilityCache {
    var fuel: Fuel.Snapshot? = null
    var fuelAt = 0L
    var here: LatLon? = null
    /** Desde cuándo se está descargando el listado (0: no). Volver de un bloqueo espera a esa, no pide otra. */
    var asking = 0L
    val done = kotlinx.coroutines.flow.MutableStateFlow(0)
}

@Composable
fun FuelScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val favIds = remember(data.mobilityFavs) { data.mobilityFavs.filter { it.kind == MobilityFavs.fuel }.map { it.id }.toSet() }
    val onlyFavs = data.fuelOnlyFavs
    var snap by remember { mutableStateOf(MobilityCache.fuel.takeIf { Store.now() - MobilityCache.fuelAt < 30 * 60_000 }) }
    var status by remember { mutableStateOf(if (snap == null) "Descargando precios oficiales del Ministerio…" else "") }
    val product = FuelProduct.entries.firstOrNull { it.name == data.fuelProduct } ?: FuelProduct.G95E5
    var center by rememberField(MobilityCache.here)
    val radius = data.fuelRadiusKm
    var text by rememberField("")
    var sort by rememberField(Fuel.Sort.PRICE)
    var locMsg by rememberField<String?>(null)
    var showMap by rememberField(false)
    /** Si la búsqueda es alrededor de un punto elegido en el mapa (y no de dónde estás). */
    var picked by rememberField(false)
    // Revisión del garaje (8-dic): como Android, «Solo abiertas ahora», filtro por marca y buscar desde casa.
    var openOnly by rememberField(false)
    var brand by rememberField<String?>(null)
    var moreFilters by rememberField(false)
    var fromHome by rememberField(false)
    val home = com.allthis.ios.data.Places.home(data.places)
    // La última forma de decir dónde: una ubicación que llega después de elegir otro sitio no lo cambia.
    var where by rememberField(0)
    fun pickAt(p: LatLon) = Snapshot.withMutableSnapshot { where++; center = p; picked = true; fromHome = false; text = ""; locMsg = null }
    // Aviso si se enseña una descarga antigua (sin conexión), como Android.
    var staleNote by remember { mutableStateOf<String?>(null) }
    fun got(text: String, s: Fuel.Snapshot) {
        val t = Store.now()
        snap = s; MobilityCache.fuel = s; MobilityCache.fuelAt = t; status = ""; staleNote = null
        FuelCache.save(text, t) // en disco: al volver a abrir la app no se descarga otra vez (30 min)
    }
    fun failed() {
        // Sin conexión: la última descarga guardada, con su fecha.
        val c = FuelCache.load()
        if (c != null) { snap = c.snapshot; MobilityCache.fuel = c.snapshot; MobilityCache.fuelAt = c.downloadedAt; status = ""; staleNote = FuelCache.staleText(c.downloadedAt) }
        else if (snap == null) status = "No se pudieron descargar los precios. Comprueba la conexión y vuelve a intentarlo."
    }
    fun download() {
        if (snap == null) status = "Descargando precios oficiales del Ministerio…"
        if (Store.now() - MobilityCache.asking in 0 until 60_000) return
        val mine = Store.now(); MobilityCache.asking = mine
        fun end() { MobilityCache.asking = 0; MobilityCache.done.value++ }
        Net.get(Fuel.URL) { t1 ->
            val s1 = t1?.let(Fuel::parse)
            if (s1 != null) { got(t1, s1); end() }
            else {
                Net.get(Fuel.URL_OLD) { t2 ->
                    val s2 = t2?.let(Fuel::parse)
                    // Si falla y ya hay otra más nueva en marcha, manda esa. El fallo lo cuenta quien esté mirando (abajo).
                    if (s2 != null) { got(t2, s2); end() } else if (MobilityCache.asking == mine) end()
                }
            }
        }
    }
    // La descarga la pudo empezar esta pantalla antes de un bloqueo: al acabar se lee de la caché.
    val first = remember { MobilityCache.done.value }
    LaunchedEffect(Unit) {
        MobilityCache.done.collect { n ->
            if (n == first) return@collect
            val s = MobilityCache.fuel
            if (s != null && Store.now() - MobilityCache.fuelAt < 30 * 60_000) { snap = s; status = ""; staleNote = null } else failed()
        }
    }
    LaunchedEffect(Unit) {
        if (snap != null) return@LaunchedEffect
        // Como Android: la copia en disco de menos de 30 minutos se usa sin descargar.
        val c = FuelCache.load()
        if (c != null && c.fresh(Store.now())) { snap = c.snapshot; MobilityCache.fuel = c.snapshot; MobilityCache.fuelAt = c.downloadedAt; status = "" }
        else download()
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Gasolineras", onBack, icon = nodeStyle("garage.fuel").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(FuelProduct.entries.toList(), product, { it.label }, { store.setFuelPrefs(product = it) }, Modifier.testTag("carburante")) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton(if (center == null || picked) "Cerca de mí" else "Actualizar ubicación", {
                        locMsg = "Buscando dónde estás…"
                        val mine = ++where; val typed = text
                        Location.current { p, err -> Snapshot.withMutableSnapshot {
                            if (p != null) MobilityCache.here = p
                            if (mine == where) { if (p != null) { center = p; picked = false; fromHome = false; locMsg = null; if (text == typed) text = "" } else locMsg = err }
                        } }
                    }, Modifier.weight(1f).testTag("cerca"), icon = AllThisIcons.Refresh)
                    if (home != null) SubtleButton("Desde casa", {
                        Snapshot.withMutableSnapshot { where++; center = LatLon(home.lat, home.lon); picked = true; fromHome = true; text = ""; locMsg = null }
                    }, Modifier.testTag("desde-casa"), icon = AllThisIcons.Home)
                    // «Más filtros» en la misma fila (no empuja la lista hacia abajo); resaltado si hay alguno activo.
                    IconButton({ moreFilters = !moreFilters }, Modifier.testTag("mas-filtros")) {
                        Icon(AllThisIcons.Tune, if (moreFilters) "Menos filtros" else "Más filtros",
                            tint = if (openOnly || brand != null || moreFilters) AllThisColors.SageDeep else AllThisColors.InkMuted)
                    }
                }
            }
            // Fila fija: lo que cambia al pulsar se recompone dentro, sin rehacer la lista.
            item(key = "estado-origen") {
                Column {
                    locMsg?.let { Text(it, color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall) }
                    val c = center
                    if (picked && text.isBlank() && c != null) {
                        if (fromHome && home != null && c == LatLon(home.lat, home.lon)) Text("Buscando alrededor de «${home.name}».", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("origen-casa"))
                        else OriginText(c)
                    }
                }
            }
            item { AllThisTextField(text, { text = it }, "O busca municipio, código postal o marca", Modifier.fillMaxWidth().testTag("buscar-gasolinera"), leading = AllThisIcons.Search) }
            if (center != null && text.isBlank()) item { ChoiceChips(listOf(5, 10, 25, 50), radius, { "$it km" }, { store.setFuelPrefs(radiusKm = it) }, Modifier.testTag("radio-gasolineras")) }
            item { ChoiceChips(Fuel.Sort.entries.toList(), sort, { it.label }, { sort = it }) }
            if (moreFilters) item(key = "mas-filtros") {
                Column {
                    AllThisCard(Modifier.fillMaxWidth().testTag("panel-mas-filtros")) {
                        SwitchRow("Solo abiertas ahora", openOnly, { openOnly = it }, Modifier.testTag("solo-abiertas"),
                            subtitle = "Según el horario que publica el Ministerio (si no se entiende, se muestra)")
                        val s0 = snap
                        val near = if (s0 == null || (center == null && text.isBlank())) emptyList()
                            else Fuel.search(s0.stations, product, center, radius.toDouble(), text, Fuel.Sort.PRICE, null)
                        val brands = Fuel.brands(near)
                        if (brands.isNotEmpty() || brand != null) {
                            Text("Marca", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                            ChoiceChips(listOf<String?>(null) + (brands + listOfNotNull(brand)).distinct(), brand, { it ?: "Todas" }, { brand = it }, Modifier.testTag("filtro-marca"))
                        }
                    }
                }
            }
            item(key = "solo-favoritas") {
                SwitchRow("Solo mis favoritas", onlyFavs, { store.setFuelOnlyFavs(it) }, Modifier.testTag("solo-favoritas"),
                    subtitle = if (favIds.isEmpty()) "Marca gasolineras con la estrella para verlas aquí" else "Estén donde estén, con el precio de hoy")
            }
            if (snap != null) item { ChoiceChips(listOf(false, true), showMap, { if (it) "Mapa" else "Lista" }, { showMap = it }, Modifier.testTag("lista-o-mapa")) }
            // Favoritas arriba de la lista (como en Android), con el precio del producto elegido si está en el listado descargado.
            // Con «Solo mis favoritas» las favoritas son los resultados: no se repiten arriba.
            val favs = if (showMap || onlyFavs) emptyList() else MobilityFavs.section(data.mobilityFavs, MobilityFavs.fuel, center)
            if (favs.isNotEmpty()) {
                val byId = snap?.stations?.filter { it.id in favIds }?.associateBy { it.id }.orEmpty()
                item(key = "titulo-favoritos") { SectionTitle("Favoritas", "titulo-favoritos") }
                items(favs, key = { "fav-" + it.fav.id }) { e ->
                    FavRow(e, "favorita-gasolinera", byId[e.fav.id]?.prices?.get(product)?.let(Fuel::price)) { store.toggleMobilityFav(e.fav) }
                }
            }
            val s = snap
            if (s == null) {
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("estado-gasolineras")) {
                        Text(status, color = AllThisColors.Ink)
                        if (status.startsWith("No se")) SubtleButton("Reintentar", ::download)
                    }
                }
            } else {
                val results = if (onlyFavs) Fuel.onlyFavs(s.stations, favIds, product, center, sort, Format.nowLocal())
                    else if (center == null && text.isBlank()) emptyList()
                    else Fuel.search(s.stations, product, center, radius.toDouble(), text, sort, Format.nowLocal(), openOnly, brand)
                item { Text("Precios del ${s.date.ifBlank { "Ministerio" }} · ${s.stations.size} gasolineras en España", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
                staleNote?.let { n -> item(key = "precios-antiguos") {
                    AllThisCard(Modifier.fillMaxWidth().testTag("precios-antiguos")) {
                        Text(n, color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
                        SubtleButton("Reintentar", ::download)
                    }
                } }
                val searching = onlyFavs || center != null || text.isNotBlank()
                if (showMap) item(key = "mapa-gasolineras") {
                    val origin = if (picked && text.isBlank()) center else null
                    MapPanel(MapPins.withOrigin(MapPins.fuel(results), origin, radius), { p -> Geo.mapsUrl(p.position, p.title) }, Modifier.fillMaxWidth(),
                        me = if (origin == null) center else null, onPick = ::pickAt, fallback = MapPins.spain,
                        hint = if (results.isEmpty()) "Mantén pulsado el mapa para buscar gasolineras alrededor de ese punto."
                            else "Verde: las más baratas · amarillo: precio medio · rojo: las más caras. Toca un pin para ver la gasolinera o mantén pulsado el mapa para buscar en otro punto.")
                }
                if (!searching && !showMap) item { EmptyState(AllThisIcons.Car, "¿Dónde buscamos?", "Pulsa «Cerca de mí», escribe un municipio o código postal, o elige un punto en el mapa.") }
                else if (searching && results.isEmpty()) item {
                    EmptyState(AllThisIcons.Car, "Sin resultados", if (onlyFavs) "Ninguna favorita vende este producto. Marca gasolineras con la estrella o quita «Solo mis favoritas»."
                        else "Prueba con otro producto, más radio u otra búsqueda.")
                }
                else if (searching) {
                    val prices = results.map { it.price }
                    item {
                        AllThisCard(Modifier.fillMaxWidth().testTag("resumen-precios")) {
                            Text("Más barata ${Fuel.price(prices.min())} · media ${Fuel.price(prices.average().toLong())} · más cara ${Fuel.price(prices.max())}", color = AllThisColors.Ink)
                        }
                    }
                    if (!showMap) items(results, key = { it.station.id }) { r ->
                        val lvl = Fuel.level(prices, r.price)
                        AllThisCard(Modifier.fillMaxWidth().testTag("gasolinera"), onClick = { Links.open(Geo.mapsUrl(r.station.position, r.station.name)) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.station.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                                    Text("${r.station.address}, ${r.station.locality}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                                    Text(listOfNotNull(r.distance?.let(Geo::distanceText), when (r.open) { true -> "Abierta"; false -> "Cerrada ahora"; null -> null }, r.station.schedule.takeIf { it.isNotBlank() }).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = if (r.open == false) AllThisColors.Danger else AllThisColors.InkMuted)
                                }
                                BadgePill(Badge(Fuel.price(r.price), when (lvl) { 0 -> Tone.GOOD; 1 -> Tone.WARN; else -> Tone.BAD }))
                                FavStar(r.station.id in favIds, "estrella-${r.station.id}", r.station.name) { store.toggleMobilityFav(MobilityFavs.of(r.station)) }
                            }
                        }
                    }
                    if (!showMap) item { Text("Toca una gasolinera para ir con Mapas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
                }
            }
        }
    }
}

/** Aviso de que la búsqueda es alrededor del punto elegido en el mapa. */
@Composable
private fun OriginText(c: LatLon) =
    Text("Buscando alrededor del punto elegido en el mapa (${com.allthis.ios.data.Places.coords(c)}).", color = AllThisColors.InkSoft,
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("origen-mapa"))


/** Estrella para marcar o quitar un favorito (recarga o gasolinera). */
@Composable
private fun FavStar(on: Boolean, tag: String, name: String, onToggle: () -> Unit) {
    // VoiceOver (9-dic): dice que es un botón y de qué gasolinera o punto es (antes todas las estrellas sonaban igual).
    Box(Modifier.size(44.dp).clip(CircleShape).pressable(onClick = onToggle).testTag(tag)
        .semantics { role = androidx.compose.ui.semantics.Role.Button }, contentAlignment = Alignment.Center) {
        Icon(if (on) AllThisIcons.StarFilled else AllThisIcons.Star, (if (on) "Quitar de favoritos: " else "Añadir a favoritos: ") + name,
            tint = if (on) AllThisColors.Yellow else AllThisColors.InkMuted)
    }
}

/** Fila de la sección «Favoritos»: nombre, detalle, distancia si hay ubicación y, en gasolineras, el precio. */
@Composable
private fun FavRow(e: MobilityFavs.Entry, tag: String, price: String?, onToggle: () -> Unit) {
    val f = e.fav
    AllThisCard(Modifier.fillMaxWidth().testTag(tag), onClick = { Links.open(Geo.mapsUrl(f.position, f.name)) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                val line = listOfNotNull(f.detail.ifBlank { null }, e.distance?.let(Geo::distanceText)).joinToString(" · ")
                if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            price?.let { BadgePill(Badge(it, Tone.INFO)) }
            FavStar(true, "quitar-favorito-${f.id}", f.name, onToggle)
        }
    }
}

@Composable
private fun SectionTitle(text: String, tag: String) =
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink,
        modifier = Modifier.testTag(tag))

private const val LOOKING_FOR_CHARGERS = "Buscando puntos de recarga en OpenStreetMap…"

@Composable
fun ChargersScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var center by rememberField(MobilityCache.here)
    val radius = data.chargerFilter.radiusKm
    var list by rememberField<List<Charger>?>(null)
    // Lo de la ubicación y lo de los puntos van aparte: acabar uno no borra lo que diga el otro.
    var status by remember { mutableStateOf<String?>(null) }
    var locMsg by rememberField<String?>(null)
    var retry by rememberField(0)
    var showMap by rememberField(false)
    var showFilters by rememberField(false)
    /** Si la búsqueda es alrededor de un punto elegido en el mapa (y no de dónde estás). */
    var picked by rememberField(false)
    val filter = data.chargerFilter
    val favIds = remember(data.mobilityFavs) { data.mobilityFavs.filter { it.kind == MobilityFavs.ev }.map { it.id }.toSet() }
    fun setFilter(f: ChargerFilter) = store.setChargerFilter(f)
    // De dónde son los puntos de [list]: al volver de un bloqueo no se piden otra vez.
    var loaded by rememberField<Pair<LatLon, Int>?>(null)
    var where by rememberField(0)
    // Repetir el mismo sitio lo intenta otra vez, salvo que ya se esté buscando.
    fun again() { if (status != LOOKING_FOR_CHARGERS) retry++ }
    fun pickAt(p: LatLon) = Snapshot.withMutableSnapshot { where++; center = p; picked = true; locMsg = null; again() }
    LaunchedEffect(center, radius, retry) {
        val c = center ?: return@LaunchedEffect
        if (loaded == c to radius) { status = null; return@LaunchedEffect }
        status = LOOKING_FOR_CHARGERS
        val l = Chargers.load(c, radius * 1000)
        if (l != null) { list = l; loaded = c to radius; status = null } else status = "Los servidores de OpenStreetMap están saturados ahora. Prueba en un rato."
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Recarga eléctrica", onBack, icon = nodeStyle("garage.charge").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Column {
                PrimaryButton(if (center == null || picked) "Buscar cerca de mí" else "Actualizar ubicación", {
                    locMsg = "Buscando dónde estás…"
                    val mine = ++where
                    Location.current { p, err ->
                        Snapshot.withMutableSnapshot {
                            if (p != null) MobilityCache.here = p
                            if (mine == where) { locMsg = err.takeIf { p == null }; if (p != null) { center = p; picked = false; again() } }
                        }
                    }
                }, Modifier.fillMaxWidth().testTag("cerca"), icon = AllThisIcons.Refresh)
                // Revisión del garaje (8-dic): buscar alrededor de casa, como Android (sin pedir la ubicación).
                val home = com.allthis.ios.data.Places.home(data.places)
                if (home != null) SubtleButton("Desde casa", { pickAt(LatLon(home.lat, home.lon)) },
                    Modifier.testTag("desde-casa"), icon = AllThisIcons.Home)
            } }
            item(key = "estado-origen") {
                val c = center
                val home = com.allthis.ios.data.Places.home(data.places)
                if (picked && c != null) {
                    if (home != null && c == LatLon(home.lat, home.lon)) Text("Buscando alrededor de «${home.name}».", color = AllThisColors.InkSoft,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("origen-casa"))
                    else OriginText(c)
                }
            }
            item { ChoiceChips(ChargeFilters.radii, radius, { "$it km" }, { setFilter(filter.copy(radiusKm = it)) }, Modifier.testTag("radio-recarga")) }
            // Filtros (como en Android): se guardan y valen igual para la lista y para el mapa.
            item(key = "filtros") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ChargeFilters.summary(filter), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                            modifier = Modifier.weight(1f).testTag("resumen-filtros"))
                        SubtleButton(if (showFilters) "Ocultar filtros" else "Filtros", { showFilters = !showFilters }, Modifier.testTag("filtros"), icon = AllThisIcons.Tune)
                    }
                    if (showFilters) AllThisCard(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("panel-filtros")) {
                        Text("Conector", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                        ChoiceChips(listOf<String?>(null) + ChargeFilters.connectorOptions(list.orEmpty(), filter.connector), filter.connector,
                            { it ?: "Todos" }, { setFilter(filter.copy(connector = it)) }, Modifier.testTag("filtro-conector"))
                        Spacer(Modifier.height(8.dp))
                        Text("Potencia mínima", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                        ChoiceChips(ChargeFilters.powers, filter.minKw, { if (it <= 0) "Cualquiera" else "≥ $it kW" }, { setFilter(filter.copy(minKw = it)) },
                            Modifier.testTag("filtro-potencia"))
                        SwitchRow("Solo gratis", filter.freeOnly, { setFilter(filter.copy(freeOnly = it)) }, Modifier.testTag("solo-gratis"),
                            subtitle = "Los que OpenStreetMap marca como gratuitos")
                        SwitchRow("Ocultar acceso restringido", filter.hideRestricted, { setFilter(filter.copy(hideRestricted = it)) }, Modifier.testTag("sin-restringidos"),
                            subtitle = "Privados o solo para clientes")
                        SwitchRow("Ordenar por precio por kWh", filter.sortByPrice, { setFilter(filter.copy(sortByPrice = it)) }, Modifier.testTag("orden-precio"),
                            subtitle = "Solo cuando el punto publica su tarifa; los demás van detrás")
                        if (filter.active) SubtleButton("Quitar filtros", { setFilter(filter.cleared()) }, Modifier.testTag("quitar-filtros"))
                    }
                }
            }
            item { ChoiceChips(listOf(false, true), showMap, { if (it) "Mapa" else "Lista" }, { showMap = it }, Modifier.testTag("lista-o-mapa")) }
            listOfNotNull(locMsg, status).joinToString("\n").ifEmpty { null }?.let { item { AllThisCard(Modifier.fillMaxWidth().testTag("estado-recarga")) { Text(it, color = AllThisColors.Ink) } } }
            val c = center
            // Solo los de este sitio: los de otro, con el nombre y las distancias de este, engañarían.
            val found = list.takeIf { loaded?.first == c }
            val all = found.orEmpty()
            val shown = ChargeFilters.apply(all, filter, c)
            if (found != null && filter.active && all.isNotEmpty()) item(key = "cuenta-recarga") {
                Text("${shown.size} de ${all.size} puntos con estos filtros", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
                    modifier = Modifier.testTag("cuenta-recarga"))
            }
            if (showMap) item(key = "mapa-recarga") {
                val origin = if (picked) c else null
                MapPanel(MapPins.withOrigin(MapPins.chargers(shown, c, favIds), origin, radius), { p -> Geo.mapsUrl(p.position, p.title) },
                    Modifier.fillMaxWidth().testTag("mapa-recarga"), me = if (origin == null) c else null,
                    onPick = ::pickAt, fallback = MapPins.spain,
                    hint = if (shown.isEmpty()) "Mantén pulsado el mapa para buscar puntos de recarga alrededor de ese punto."
                        else "Morado: rápidos (50 kW o más) · turquesa: el resto. Toca un pin para ver el punto o mantén pulsado el mapa para buscar en otro sitio.")
            }
            // Favoritos arriba de la lista: no dependen de los filtros ni de la búsqueda.
            val favs = if (showMap) emptyList() else MobilityFavs.section(data.mobilityFavs, MobilityFavs.ev, c)
            if (favs.isNotEmpty()) {
                item(key = "titulo-favoritos") { SectionTitle("Favoritos", "titulo-favoritos") }
                items(favs, key = { "fav-" + it.fav.id }) { e -> FavRow(e, "favorito-recarga", null) { store.toggleMobilityFav(e.fav) } }
            }
            if (c == null && locMsg == null && status == null && !showMap) item { EmptyState(AllThisIcons.Car, "Puntos de recarga", "Datos abiertos de OpenStreetMap: potencia, conectores y precio cuando se conocen. Busca cerca de ti o elige un punto en el mapa.") }
            if (found != null && shown.isEmpty() && status == null) item {
                Column {
                    EmptyState(AllThisIcons.Car, "No hay puntos", if (filter.active) "Ningún punto cumple los filtros. Amplía el radio o quita algún filtro." else "Amplía el radio o busca en otro sitio.")
                    if (filter.active) SubtleButton("Quitar filtros", { setFilter(filter.cleared()) }, Modifier.testTag("quitar-filtros-vacio"))
                }
            }
            if (favs.isNotEmpty() && shown.isNotEmpty()) item(key = "titulo-cerca") { SectionTitle("Cerca", "titulo-cerca") }
            if (!showMap) items(shown, key = { it.id }) { p ->
                AllThisCard(Modifier.fillMaxWidth().testTag("punto-recarga"), onClick = { Links.open(Geo.mapsUrl(p.position, p.title)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                            if (p.operator.isNotBlank() && p.operator != p.title) Text(p.operator, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            Text(p.connectorText.ifBlank { "Conectores sin dato" },
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            Text(listOfNotNull(c?.let { Geo.distanceText(Geo.distanceMeters(it, p.position)) }, ChargeFilters.pricePerKwhMilli(p)?.let(ChargeFilters::priceText) ?: p.priceText.ifBlank { null }?.take(40) ?: when (p.fee) { false -> "Gratis"; true -> "De pago"; null -> "Precio sin dato" },
                                if (p.isPrivate) "Acceso restringido" else null, p.hours.ifBlank { null }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                        }
                        p.maxKw?.let { BadgePill(Badge("${com.allthis.ios.data.Calc.show(it, 0)} kW", if (it >= 50) Tone.GOOD else Tone.INFO)) }
                        FavStar(p.id in favIds, "estrella-${p.id}", p.name) { store.toggleMobilityFav(MobilityFavs.of(p)) }
                    }
                }
            }
        }
    }
}
