package com.allthis.ios.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Departure
import com.allthis.ios.data.Format
import com.allthis.ios.data.Geo
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.LeaveBy
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.Links
import com.allthis.ios.data.Transit
import com.allthis.ios.data.TransitCards
import com.allthis.ios.data.TransitIndex
import com.allthis.ios.data.TransitRepo
import com.allthis.ios.data.VehiclePos
import com.allthis.ios.ui.SpacesLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * «Transporte cerca» dentro de A mi alrededor (encargo 2 de Codex, parte 2): se elige el operador, se bajan sus horarios
 * oficiales de Moveuskadi y se ven las próximas salidas de las paradas cercanas. Cada salida dice si es «Horario» o «En directo».
 */
@Composable
internal fun TransitSection(center: LatLon?, scope: CoroutineScope = rememberScreenWork(), last: MutableState<Job?> = rememberZoneLoad(center)) {
    var feeds by rememberField<List<TransitIndex.Feed>?>(null)
    var query by rememberField("")
    var chosen by rememberField("")
    // Todo esto es de la zona buscada: al cambiar de centro se empieza de cero, y una descarga que llegue tarde de la zona anterior
    // escribe en el estado viejo, que ya no se enseña.
    var status by rememberField<String?>(null, false, center)
    var busy by rememberField(false, false, center)
    var deps by rememberField<List<Departure>>(emptyList(), false, center)
    var vehicles by rememberField<String?>(null, false, center)
    var vehiclesAt by rememberField<Long?>(null, false, center)
    /** Cuándo se dijo [vehicles], cuándo contestó por última vez el archivo de posiciones y a qué hora no había salidas: nada de eso vale para siempre. */
    var saidAt by rememberField<Long?>(null, false, center)
    var heardAt by rememberField<Long?>(null, false, center)
    var noneAt by rememberField<kotlinx.datetime.LocalDateTime?>(null, false, center)
    var request by rememberField(0, false, center)
    var feed by rememberField<com.allthis.ios.data.GtfsFeed?>(null, false, center)
    var open by rememberField<Departure?>(null, false, center)
    /** Vehículos en directo para el mapa (tal como llegan, sin mover), el operador cargado y si el refresco llegó a su tope. */
    var cars by rememberField<List<VehiclePos>>(emptyList(), false, center)
    var live by rememberField<TransitIndex.Feed?>(null, false, center)
    var stopped by rememberField(false, false, center)
    /** Trazado oficial de la salida abierta (vacío si no hay) y qué se dice de él. */
    var shape by remember(center) { mutableStateOf<List<LatLon>>(emptyList()) }
    var shapeNote by remember(center) { mutableStateOf<String?>(null) }
    /**
     * La carga en curso: «Cancelar», otro operador u otra zona la cortan, no solo la ignoran. La descarga también se corta: la de
     * Transporte cancela su petición de red (`TransitNet`, en el iPhone `URLSessionTask.cancel()`).
     */
    val loading by rememberField(remember(center) { mutableStateOf<Job?>(null) }, false, center)
    var rounds by rememberField(0, false, center)
    var showAll by rememberField(false)

    /** La lista de operadores solo se guarda si se ha podido leer: una vacía por falta de conexión se vuelve a pedir. */
    suspend fun index(): TransitRepo.IndexAnswer = feeds?.let { TransitRepo.IndexAnswer(it, false) } ?: TransitRepo.index().also { if (it.feeds.isNotEmpty()) feeds = it.feeds }
    fun noIndex(slow: Boolean) = if (slow) "Moveuskadi no responde: la lista de operadores no ha llegado en ${TransitRepo.limits.indexMs / 1000} s. Comprueba la conexión y vuelve a pulsar «Ver operadores»."
        else "No se ha podido leer la lista de operadores de Moveuskadi. Comprueba la conexión."

    /**
     * Escribe las posiciones recibidas ([pos], null si no se pudieron leer) a la hora [at]. Si fallan, las anteriores se quedan
     * hasta caducar (luego se quitan solas); nunca se mueven ni se inventan.
     */
    fun showCars(name: String, c: LatLon, f: TransitIndex.Feed, pos: List<VehiclePos>?, at: Long) {
        val fresh = pos?.filter { Transit.fresh(it.at, at) }
        if (fresh != null) cars = fresh
        // Posiciones que el operador no confirma no permiten decir «ninguno cerca».
        saidAt = at; if (pos != null && (pos.isEmpty() || !fresh.isNullOrEmpty())) heardAt = at
        vehiclesAt = fresh?.takeIf { it.isNotEmpty() }?.minOf { it.at!! }
        vehicles = when {
            f.positions == null -> "$name no publica posiciones en directo."
            fresh == null -> "No se han podido leer las posiciones en directo ahora."
            fresh.isEmpty() && pos.isNotEmpty() -> "$name no confirma que sus posiciones en directo estén al día."
            pos.isEmpty() -> "$name no está enviando posiciones en directo ahora."
            else -> fresh.count { Geo.distanceMeters(c, LatLon(it.lat, it.lon)) <= 1000 }.let { n ->
                if (n == 0) "Ningún vehículo de $name en directo a menos de 1 km." else "$n vehículo${if (n == 1) "" else "s"} de $name en directo a menos de 1 km."
            }
        }
    }

    /** Descarga, prepara y calcula las salidas de [name]. Solo escribe en pantalla mientras sea la carga vigente ([mine]). */
    suspend fun fetch(name: String, c: LatLon, mine: Int) {
        val all = index()
        val f = all.feeds.firstOrNull { it.name == name }
        if (mine != request) return
        if (f == null) { busy = false; status = if (all.feeds.isEmpty()) noIndex(all.slow) else "Ese operador ya no está en Moveuskadi."; return }
        val answer = TransitRepo.feed(f) { if (mine == request) status = "Preparando los horarios de $name…" }
        if (mine != request) return
        val got = answer.feed
        if (got == null) {
            busy = false
            status = when (answer.problem) {
                TransitRepo.Problem.SLOW_DOWNLOAD -> "La descarga de los horarios de $name ha tardado demasiado (más de ${TransitRepo.limits.zipMs / 1000} s). Comprueba la conexión y pulsa «Actualizar $name»."
                TransitRepo.Problem.SLOW_PREPARE -> "Preparar los horarios de $name está tardando más de ${TransitRepo.limits.prepareMs / 1000} s. Pulsa «Actualizar $name» para seguir esperando."
                TransitRepo.Problem.BROKEN -> "El archivo de horarios de $name ha llegado dañado o incompleto. Pulsa «Actualizar $name» para descargarlo otra vez."
                else -> "No se han podido descargar los horarios de $name. Comprueba la conexión y pulsa «Actualizar $name»."
            }
            return
        }
        feed = got
        val near = got.nearStops(c, 500)
        if (near.isEmpty()) { busy = false; status = "$name no tiene paradas a menos de 500 m de este punto."; return }
        val now = Transit.now()
        // Fuera del hilo de la pantalla: la primera vez hay que leer el horario entero.
        val list = TransitRepo.departures(got, near.map { it.first.id }.toSet(), now)
        if (mine != request) return
        if (list == null) { status = "Calcular las salidas de $name está tardando más de ${TransitRepo.limits.departuresMs / 1000} s. Pulsa «Actualizar $name»."; return }
        // Los horarios se ven ya. El tiempo real (hasta 20 s por archivo, los dos a la vez) llega después y, si falla, se quedan como «Horario».
        deps = list
        if (f.tripUpdates != null || f.positions != null) status = "Horarios listos. Consultando el tiempo real de $name…"
        val (rt, pos) = coroutineScope {
            val d = async { TransitRepo.delays(f, list) }
            val p = async { TransitRepo.positions(f) }
            d.await() to p.await()
        }
        if (mine != request) return
        deps = Transit.withDelays(list, rt)
        showCars(name, c, f, pos, Transit.clock())
        live = f
        busy = false
        // Si es que el horario no vale para hoy, eso no caduca en un rato.
        if (list.isEmpty() && got.validity?.let { now.date in it.first..it.second } == true) noneAt = now
        status = when {
            list.isEmpty() && got.validity.let { it == null || now.date !in it.first..it.second } -> "No hay salidas: ${Transit.validityText(got.validity, now.date).replaceFirstChar { it.lowercase() }}"
            list.isEmpty() -> "No hay salidas en las próximas 2 horas en las paradas cercanas."
            f.tripUpdates == null -> "$name no publica tiempo real: las horas son las del horario."
            rt == null -> "El tiempo real de $name no responde ahora: las horas son las del horario."
            rt.stale -> "$name no confirma que su tiempo real esté al día: las horas son las del horario."
            else -> null
        }
    }

    /** Corta la carga en curso; lo que llegue de ella ya no cuenta. */
    fun stop() { loading.value?.cancel(); loading.value = null; request++ }

    /**
     * Lanza [step] como la única carga en curso. Un error inesperado se dice en pantalla y nunca deja la carga a medias; la
     * cancelación (Cancelar, otro operador, otra zona) no se toma por un error.
     */
    fun start(failure: String, step: suspend (Int) -> Unit) {
        stop()
        val mine = request
        busy = true
        val j = scope.launch(start = CoroutineStart.LAZY) {
            try {
                step(mine)
            } catch (e: Throwable) {
                // Cortada por otra zona: al volver a esta no puede seguir diciendo «Descargando».
                if (e is CancellationException && mine == request) status = null
                if (e is CancellationException) ensureActive()
                TechLog.event("transporte", "fallo", e::class.simpleName ?: "")
                if (mine == request) status = failure
            } finally {
                if (mine == request) { busy = false; loading.value = null }
            }
        }
        loading.value = j; last.value = j; j.start()
    }

    fun load(name: String) {
        val c = center ?: run { status = "Elige primero una zona o usa tu ubicación."; return }
        status = "Descargando los horarios de $name…"; deps = emptyList(); vehicles = null; vehiclesAt = null; saidAt = null; heardAt = null; noneAt = null; feed = null; open = null
        cars = emptyList(); live = null; stopped = false; rounds = 0
        start("Algo ha fallado al leer los horarios de $name. Pulsa «Actualizar $name» para volver a intentarlo.") { mine -> fetch(name, c, mine) }
    }

    /*
     * Posiciones del mapa: se vuelven a pedir cada 20 s solo mientras esta tarjeta está en pantalla (al salir de ella, otra
     * carga u otra zona, se cancela), una petición detrás de otra (nunca dos a la vez) y como mucho 30 veces (10 min).
     */
    // [request] también manda: una carga tan rápida que no da tiempo a redibujar deja [feed] y [live] como estaban.
    LaunchedEffect(feed, live, request) {
        val f = live?.takeIf { it.positions != null } ?: return@LaunchedEffect
        val c = center ?: return@LaunchedEffect
        if (feed == null) return@LaunchedEffect
        // El tope cuenta entre bloqueos: volver a la app no lo empieza de nuevo.
        while (rounds < TransitRepo.limits.refreshRounds) {
            delay(TransitRepo.limits.refreshMs)
            if (busy) return@LaunchedEffect
            rounds++
            val mine = request
            val pos = TransitRepo.positions(f)
            if (mine != request || busy) return@LaunchedEffect
            showCars(f.name, c, f, pos, Transit.clock())
        }
        stopped = true
    }

    // Al abrir una salida se pide su trazado oficial (shapes.txt). Sin él no se dibuja nada: queda la lista de paradas.
    LaunchedEffect(open, feed) {
        shape = emptyList(); shapeNote = null
        val d = open ?: return@LaunchedEffect
        val g = feed ?: return@LaunchedEffect
        if (!g.hasShape(d.tripId)) { shapeNote = "$chosen no publica el trazado de este viaje: se ve solo la lista de paradas."; return@LaunchedEffect }
        shapeNote = "Cargando el trazado oficial…"
        val pts = try { TransitRepo.shape(g, d.tripId) } catch (e: Throwable) { if (e is CancellationException) throw e; null }
        shape = pts.orEmpty().takeIf { it.size >= 2 }.orEmpty()
        shapeNote = when {
            pts == null -> "El trazado está tardando demasiado: se ve solo la lista de paradas."
            shape.isEmpty() -> "No se ha podido leer el trazado de este viaje: se ve solo la lista de paradas."
            else -> "Trazado oficial de la línea ${d.line} en el mapa, según $chosen."
        }
    }

    fun cancel() {
        stop(); busy = false
        status = "Cancelado." + if (feeds != null && chosen.isNotBlank()) " Pulsa «Actualizar $chosen» para volver a intentarlo." else ""
    }

    AllThisCard(Modifier.fillMaxWidth().testTag("transporte")) {
        Text("Transporte público cerca", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("Autobús, metro, tren y tranvía de Euskadi. Se descargan los horarios del operador que elijas (hasta 25 MB) solo al pedirlo.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        AllThisTextField(query, { query = it }, "Operador (Tuvisa, BilboBus, Metro Bilbao…)", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("transporte-operador"))
        val list = feeds
        if (list == null) SubtleButton(if (busy) "Buscando operadores…" else "Ver operadores", {
            if (!busy) {
                status = "Buscando operadores en Moveuskadi…"
                start(noIndex(false)) { mine ->
                    val l = index()
                    if (mine == request) status = if (l.feeds.isEmpty()) noIndex(l.slow) else null
                }
            }
        }, Modifier.testTag("transporte-ver-operadores"), icon = AllThisIcons.Search)
        else {
            // Sin buscar se ven 6 de los 35 operadores; «Ver los N operadores» enseña la lista entera (Tuvisa no queda escondida).
            val matches = list.filter { SpacesLayout.matches(it.name, query) }
            val shown = if (query.isBlank() && !showAll) matches.take(6) else matches
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.forEach { f ->
                    SubtleButton(f.name + if (f.tripUpdates != null) " · directo" else "", { chosen = f.name; load(f.name) }, Modifier.testTag("transporte-op-${f.name}"))
                }
            }
            if (shown.size < matches.size) SubtleButton("Ver los ${matches.size} operadores", { showAll = true }, Modifier.testTag("transporte-ver-todos"))
        }
        if (busy) SubtleButton("Cancelar", { cancel() }, Modifier.testTag("transporte-cancelar"), icon = AllThisIcons.Close)
        if (chosen.isNotBlank() && !busy) SubtleButton("Actualizar $chosen", { load(chosen) }, Modifier.testTag("transporte-actualizar"), icon = AllThisIcons.Restore)
        // Cada 15 s, mientras se ve: la cuenta atrás avanza, se quitan las que ya han salido y lo caducado deja de ser «En directo».
        var tick by remember { mutableStateOf(0) }
        LaunchedEffect(deps, saidAt, noneAt) { while (deps.isNotEmpty() || saidAt != null || noneAt != null) { delay(15_000); tick++ } }
        val epoch = remember(tick, deps, vehiclesAt, saidAt, noneAt, cars) { Transit.clock() }
        val now = Transit.now()
        val old = noneAt?.takeIf { stale(it, now) }
        (if (old != null) "${calculated(old, now)} no había salidas en las 2 horas siguientes en las paradas cercanas. Pulsa «Actualizar $chosen»." else status)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp).testTag("transporte-estado")) }
        if (chosen.isNotBlank() && !busy && status == null && deps.isEmpty()) Text("Pulsa «Actualizar $chosen» para ver las salidas de esta zona.",
            style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp).testTag("transporte-zona"))
        val shown = Transit.current(deps, epoch)
        val expired = deps.any { it.live } && shown.none { it.live }
        if (expired || deps.isNotEmpty() && shown.isEmpty()) Text(
            if (shown.isEmpty()) "Estas salidas ya han pasado. Pulsa «Actualizar $chosen»." else "Los datos en directo han caducado: ahora ves el horario. Pulsa «Actualizar $chosen».",
            style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp).testTag("transporte-caducado"))
        if (shown.isNotEmpty() && center != null) Text("«Sal en…» cuenta andando desde el punto buscado (línea recta × 1,3, a 4,5 km/h y 1 min de margen): es una estimación, no una ruta.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp).testTag("transporte-sal-nota"))
        shown.groupBy { it.stop.id }.values.forEach { ofStop ->
            val s = ofStop.first().stop
            val dist = center?.let { Geo.distanceText(Geo.distanceMeters(it, LatLon(s.lat, s.lon))) }.orEmpty()
            Text("${s.name} · $dist", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 10.dp).testTag("transporte-parada"))
            ofStop.forEach { d ->
                val mine = open?.let { it.tripId == d.tripId && it.stop.id == d.stop.id && it.scheduled == d.scheduled } == true
                DepartureRow(d, Transit.minutesText(d, now), center?.let { LeaveBy.text(d, it, now) }) { open = if (mine) null else d }
                if (mine) feed?.let { g ->
                    TransitPath(remember(g, d.tripId, d.scheduled) { g.path(d) })
                    shapeNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(start = 12.dp, top = 2.dp).testTag("transporte-trazado")) }
                }
            }
        }
        vehicles?.takeIf { vehiclesAt?.let { t -> Transit.fresh(t, epoch) } ?: (live?.positions == null || Transit.fresh(saidAt, epoch)) }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp).testTag("transporte-vehiculos")) }
        feed?.let { g -> if (center != null && !busy) TransitMap(g, center, cars, epoch, chosen, live?.positions != null, stopped, shape, Transit.fresh(heardAt, epoch)) }
        feed?.let { g ->
            TransitPlanner(chosen, g, scope, center, now)
            Text(Transit.validityText(g.validity, now.date), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp).testTag("transporte-vigencia"))
        }
        Text(TransitIndex.SOURCE, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp).testTag("transporte-fuente"))
    }
}

/** La descarga de horarios en curso. Sigue tras un bloqueo y se corta al cambiar de zona ([center]); al salir la corta la pantalla. */
@Composable
internal fun rememberZoneLoad(center: LatLon?): MutableState<Job?> {
    var zone by rememberField(center)
    val load = rememberField<Job?>(null)
    LaunchedEffect(center) { if (zone != center) { load.value?.cancel(); load.value = null; zone = center } }
    return load
}

@Composable
private fun DepartureRow(d: Departure, whenText: String, leave: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Ver el recorrido", onClick = onClick).padding(top = 4.dp).testTag("transporte-salida").semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        // Un nombre largo (Metro Bilbao no usa números) va encima del destino: en una etiqueta no dejaba sitio para leerlo.
        val line = Transit.lineLabel(d.line); val long = line.length > 12
        if (!long) Pill(line, container = AllThisColors.SurfaceSubtle, content = AllThisColors.Ink)
        Column(Modifier.weight(1f).padding(start = if (long) 0.dp else 8.dp, end = 8.dp)) {
            if (long) Text(line, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            Text(if (d.headsign.isNotBlank()) "Hacia ${d.headsign}" else "Sin destino indicado", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
            val delay = d.delaySec?.let { s -> val m = s / 60; when { m > 0 -> " · +$m min"; m < 0 -> " · $m min"; else -> " · a su hora" } }.orEmpty()
            Text("${d.kindLabel}$delay", style = MaterialTheme.typography.bodySmall, color = if (d.live) AllThisColors.SageDeep else AllThisColors.InkSoft)
            leave?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("transporte-sal")) }
        }
        Text(whenText, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
    }
}

/** Tarjetas de transporte: solo enlaces oficiales; AllThis no recarga ni lee tarjetas. */
@Composable
fun TransitCardsCard(onBat: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("tarjetas-transporte")) {
        Text("Dónde recargar Barik, Mugi o BAT", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("AllThis no recarga ni lee tarjetas: son enlaces a las páginas oficiales.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        TransitCards.all.forEach { c ->
            Column(Modifier.padding(top = 8.dp)) {
                SubtleButton("${c.name} (${c.where})", { Links.open(c.url) }, Modifier.testTag("tarjeta-${c.name.lowercase()}"), icon = AllThisIcons.Link)
                Text(c.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 4.dp))
                if (c.name == "BAT") SubtleButton("Ver el prototipo de recarga (no recarga) ›", onBat, Modifier.testTag("bat-prototipo"))
            }
        }
    }
}
