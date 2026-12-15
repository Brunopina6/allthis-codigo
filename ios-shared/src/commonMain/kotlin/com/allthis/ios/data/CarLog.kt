package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

// Garaje: aparcar y trayectos automáticos (10-dic, plan 3.5). Es el `CarLogRepository` de Android (`onCarConnected` y
// `onCarDisconnected`) portado al iPhone, donde ninguna app puede saber sola cuándo se conecta o desconecta el coche: lo sabe Atajos
// (automatización CarPlay, Bluetooth o la Concentración «Conducción») y lo deja en el buzón «AllThis · Coche» de Recordatorios
// (los dos modos) o, con AllThis instalada directamente, con la acción «Evento del coche en AllThis» (iosApp/AllThis/AllThisCarIntents.swift).
// AllThis lo aplica al abrirse o al volver a ella, siempre con la hora del evento (la de creación del recordatorio), nunca con la
// de la lectura. Nada se borra: un aparcamiento anterior pasa a «Recogido» y un trayecto corto se queda.

/** Qué ha pasado en el coche. [code] es lo que se escribe en el atajo (`evento=…`). */
enum class CarEventKind(val code: String, val label: String) {
    START("inicio", "Empieza el trayecto"),
    END("fin", "Termina el trayecto"),
    LOCATION("ubicacion", "Ubicación"),
    PICK_UP("recoger", "Coche recogido");

    companion object {
        private val alias = mapOf(
            "inicio" to START, "empiezo" to START, "empieza" to START, "empezar" to START, "start" to START, "conecta" to START,
            "conectar" to START, "conectado" to START, "conectada" to START, "connected" to START, "connect" to START, "salgo" to START,
            "fin" to END, "final" to END, "termino" to END, "termina" to END, "terminar" to END, "end" to END, "desconecta" to END,
            "desconectar" to END, "desconectado" to END, "desconectada" to END, "disconnected" to END, "disconnect" to END,
            "aparcar" to END, "aparcado" to END, "aparco" to END, "llego" to END,
            "ubicacion" to LOCATION, "location" to LOCATION, "posicion" to LOCATION, "donde" to LOCATION, "gps" to LOCATION,
            "recoger" to PICK_UP, "recogido" to PICK_UP, "recojo" to PICK_UP, "pickup" to PICK_UP,
        )

        /** «fin», «Desconectado», «ubicación»… → el evento; null si no se entiende. */
        fun of(raw: String): CarEventKind? = alias[Norm.text(raw).replace(" ", "")]
    }
}

/** Por dónde llegó el evento. */
object CarVia {
    internal const val REMINDER = "recordatorio"
    internal const val ACTION = "accion"
    internal const val LINK = "enlace"

    fun label(v: String): String = when (v) {
        REMINDER -> "buzón de Recordatorios"
        ACTION -> "acción de Atajos"
        LINK -> "enlace"
        else -> v
    }
}

/** Un evento del coche ya leído. [pos]: ubicación válida (sin 0,0) o null. Todo con la hora del evento [at]. */
data class CarEvent(val kind: CarEventKind, val at: Long, val pos: LatLon? = null, val accuracy: Int? = null, val via: String = CarVia.REMINDER)

/** Ajustes de lo automático del coche (como «Aparcar al desconectar» y «Trayectos automáticos» de Android). */
@Serializable
data class CarAutoSettings(
    /** Guardar el aparcamiento al terminar el trayecto. */
    val parking: Boolean = true,
    /** Empezar y terminar trayectos con los eventos del coche. */
    val trips: Boolean = true,
)

/**
 * Una línea del historial del coche: qué evento, cuándo, por dónde, qué se hizo ([code], ver [CarOutcome]) y con qué registros.
 * Sin coordenadas: la posición está solo en el aparcamiento o el trayecto.
 */
@Serializable
data class CarLogEntry(
    val id: String,
    val at: Long,
    val evento: String,
    val via: String,
    val code: String,
    /** El evento ya tiene su ubicación (llegó con ella o se le unió después). */
    val located: Boolean = false,
    val driveId: String = "",
    val parkingId: String = "",
    val pickedUpId: String = "",
)

/**
 * Ubicación que llegó sin su evento (el atajo la mandó antes que el «fin», o el «fin» aún no ha llegado): se une al evento que
 * llegue a menos de [CarLog.PAIR_MS]. [at] = 0: no hay ninguna.
 */
@Serializable
data class CarPendingLoc(val at: Long = 0, val lat: Double = 0.0, val lon: Double = 0.0, val accuracy: Int = 0)

/** Lo que ha hecho un evento (para la pantalla, el historial y las pruebas). */
data class CarResult(
    val code: String,
    val driveId: String = "",
    val parkingId: String = "",
    val pickedUpId: String = "",
    val located: Boolean = false,
)

/** Códigos de lo que se hizo (para el historial y el registro técnico: nunca datos). */
object CarOutcome {
    internal const val STARTED = "trayecto-empezado"
    internal const val STARTED_LOST_END = "trayecto-empezado-sin-fin-anterior"
    internal const val LOST_END = "trayecto-sin-llegada"
    internal const val RESUMED = "trayecto-reanudado"
    internal const val ALREADY_OPEN = "trayecto-en-curso"
    internal const val LATE_START = "trayecto-tardio"
    internal const val STALE_START = "inicio-anterior"
    internal const val ENDED = "trayecto-terminado"
    internal const val PARKED = "aparcado"
    internal const val PARKED_AGAIN = "aparcado-repetido"
    internal const val PARKED_PAST = "aparcado-ya-recogido"
    internal const val STALE_END = "fin-anterior"
    internal const val NO_TRIP = "fin-sin-trayecto"
    internal const val LOC_JOINED = "ubicacion-unida"
    internal const val LOC_WAITING = "ubicacion-pendiente"
    internal const val NO_LOC = "sin-ubicacion"
    internal const val PICKED_UP = "recogido"
    internal const val NOTHING_TO_PICK = "nada-que-recoger"
    internal const val OFF = "apagado"
    internal const val UNKNOWN = "evento-desconocido"

    fun label(code: String): String = when (code) {
        STARTED -> "Trayecto empezado"
        STARTED_LOST_END -> "Trayecto empezado; el anterior llevaba más de 3 h abierto (faltó su «fin») y queda sin llegada"
        LOST_END -> "El trayecto en curso llevaba más de 10 h abierto (faltó un evento): queda sin llegada y no se cierra con este «fin»"
        RESUMED -> "Trayecto anterior reanudado (pasaron menos de 3 min)"
        ALREADY_OPEN -> "Ya había un trayecto en curso"
        LATE_START -> "Trayecto apuntado tarde (el «fin» llegó antes)"
        STALE_START -> "Inicio antiguo: ya había un trayecto empezado después"
        ENDED -> "Trayecto terminado"
        PARKED -> "Aparcamiento guardado"
        PARKED_AGAIN -> "Mismo aparcamiento (dos avisos seguidos)"
        PARKED_PAST -> "Aparcamiento antiguo, guardado como recogido"
        STALE_END -> "Fin antiguo: el trayecto en curso empezó después"
        NO_TRIP -> "No había trayecto en curso"
        LOC_JOINED -> "Ubicación unida a su evento"
        LOC_WAITING -> "Ubicación a la espera de su evento"
        NO_LOC -> "Sin ubicación"
        PICKED_UP -> "Coche recogido"
        NOTHING_TO_PICK -> "No había coche aparcado"
        OFF -> "No se hizo nada: lo automático del coche está apagado"
        UNKNOWN -> "Evento que AllThis no entiende"
        else -> code
    }
}

/** Lo que entiende el buzón del coche y lo que hace con cada evento. Lógica pura sobre [Store]. */
object CarLog {
    internal const val INBOX_KEY = "coche"
    internal const val LIST_NAME = "AllThis · Coche"
    internal const val ACTION_NAME = "Evento del coche en AllThis"
    /** Si el coche se vuelve a conectar antes de esto, se continúa el mismo trayecto (cortes del Bluetooth), como `Drives.RESUME_MINUTES`. */
    internal const val RESUME_MS = 3 * 60_000L
    /** Dos aparcamientos a menos de esto son el mismo (`DUPLICATE_PARKING_MS`); y una ubicación se une a su evento si está a menos. */
    internal const val PAIR_MS = 2 * 60_000L
    /** Un «inicio» que llega después de su «fin» solo se une a él si están a menos de esto. */
    internal const val LATE_MS = 12 * 3_600_000L
    /**
     * Revisión del 10-dic: en iOS perder un «fin» es normal (la desconexión por Bluetooth no está documentada y algunas automatizaciones
     * no saltan con el iPhone bloqueado). Un «inicio» que llega más de esto después de abrir (o reanudar) el trayecto en curso es un
     * trayecto nuevo: el anterior queda «sin llegada» (no se inventa la hora ni el sitio). Un «inicio» repetido antes (CarPlay y
     * Bluetooth a la vez, un corte del Bluetooth sin «fin») sigue siendo el mismo trayecto.
     */
    internal const val MAX_OPEN_MS = 3 * 3_600_000L
    /** Un «fin» que llega más de esto después de abrir (o reanudar) el trayecto en curso no lo cierra: también queda sin llegada. */
    internal const val MAX_DRIVE_MS = 10 * 3_600_000L
    internal const val MAX_LOG = 100
    /** `extra["source"]` del aparcamiento guardado por el coche. */
    internal const val SOURCE = "coche"
    /** Marca de los trayectos que lleva este registro (los de Android o Movimiento no se tocan). */
    internal const val KEY_MINE = "carlog"
    internal const val KEY_OPEN = "open"
    internal const val KEY_FROM_LAT = "fromLat"
    internal const val KEY_FROM_LON = "fromLon"
    internal const val KEY_TO_LAT = "toLat"
    internal const val KEY_TO_LON = "toLon"
    internal const val KEY_LOST_END = "sinLlegada"
    /** Hora (ms) de la última reanudación del trayecto (corte del Bluetooth de menos de 3 min). */
    internal const val KEY_RESUMED = "reanudado"

    /** Buzón de Recordatorios «AllThis · Coche» (lo engancha [Inboxes]). */
    val inbox = InboxSpec(INBOX_KEY, LIST_NAME, "Trayectos y aparcamiento automáticos (CarPlay, Bluetooth o «Conducción»)",
        setOf("coche", "trayecto", "car", "aparcar", "recoger", InboxParser.TEXT)) { store, m -> handleInbox(store, m, CarVia.REMINDER) }

    // ── Lectura ──

    private val number = Regex("[-−]?\\d{1,3}(?:[.,]\\d+)?")

    /** «43,2630», «43.2630», «-2,935 º» → grados; null si no se entiende o se sale de [-limit, limit]. */
    fun coord(raw: String, limit: Double): Double? {
        val t = raw.plainSpaces().replace('−', '-').replace("º", "").replace("°", "").replace(" ", "")
        if (t.isEmpty() || t.length > 20) return null
        if (!Regex("^-?\\d{1,3}([.,]\\d{1,12})?$").matches(t)) return null
        val v = t.replace(',', '.').toDoubleOrNull() ?: return null
        return v.takeIf { it in -limit..limit }
    }

    /** Las dos coordenadas de un texto «43,263, -2,935» o «43.263,-2.935»; null si no hay exactamente dos. */
    fun pair(raw: String): LatLon? {
        val found = number.findAll(raw.take(80)).map { it.value }.toList()
        if (found.size != 2) return null
        val lat = coord(found[0], 90.0) ?: return null
        val lon = coord(found[1], 180.0) ?: return null
        return LatLon(lat, lon).takeIf { it.valid }
    }

    /** Ubicación de los campos (lat/lon por separado o juntos); null si falta, no se entiende, se sale de rango o es 0,0. */
    fun position(fields: Map<String, String>): LatLon? {
        fun get(vararg k: String) = k.firstNotNullOfOrNull { fields[it]?.takeIf { v -> v.isNotBlank() } }
        val lat = get("lat", "latitud", "latitude")
        val lon = get("lon", "lng", "long", "longitud", "longitude")
        if (lat != null && lon != null) {
            val a = coord(lat, 90.0) ?: return null
            val b = coord(lon, 180.0) ?: return null
            return LatLon(a, b).takeIf { it.valid }
        }
        return get("coordenadas", "coords", "ubicacion", "posicion", "location")?.let(::pair)
    }

    /** Precisión en metros (1–5.000), si viene. */
    fun accuracy(fields: Map<String, String>): Int? =
        listOf("precision", "exactitud", "accuracy").firstNotNullOfOrNull { fields[it] }?.trim()?.replace(',', '.')?.toDoubleOrNull()
            ?.toInt()?.takeIf { it in 1..5_000 }

    /**
     * Del mensaje del buzón (JSON `{"v":1,"tipo":"coche","evento":"fin",…}`, enlace `allthis://trayecto?evento=fin`, título
     * `AT|coche|fin|lat|lon` o el texto «fin») al evento; null si no dice qué evento es.
     */
    fun eventOf(m: InboxMessage, via: String): CarEvent? {
        val f = m.fields
        (m.link as? Incoming.Car)?.let { c ->
            return CarEvent(c.kind, timeOf(f, m.createdAt), c.lat?.let { la -> c.lon?.let { lo -> LatLon(la, lo) } }, c.accuracy, via)
        }
        val kind = when {
            m.tipo == "aparcar" -> CarEventKind.END
            m.tipo == "recoger" -> CarEventKind.PICK_UP
            m.format == InboxFormat.TITLE -> f["evento"]?.let(CarEventKind::of) ?: f["p1"]?.let(CarEventKind::of)
            m.format == InboxFormat.TEXT -> f["texto"]?.let(CarEventKind::of)
            else -> listOf("evento", "event", "e", "accion").firstNotNullOfOrNull { f[it] }?.let(CarEventKind::of)
        } ?: return null
        var fields = f
        if (m.format == InboxFormat.TITLE && f["lat"] == null) fields = f + listOfNotNull(f["p2"]?.let { "lat" to it }, f["p3"]?.let { "lon" to it })
        return CarEvent(kind, timeOf(f, m.createdAt), position(fields), accuracy(fields), via)
    }

    /**
     * La hora del evento: «momento» (ms, la fecha que pasa la acción) si cae en la semana anterior a la creación del mensaje; si no,
     * la creación del recordatorio o del archivo («creado»).
     */
    internal fun timeOf(f: Map<String, String>, createdAt: Long): Long {
        val created = f["creado"]?.toLongOrNull()?.takeIf { it > 0 } ?: createdAt.takeIf { it > 0 } ?: Store.now()
        return f["momento"]?.toLongOrNull()?.takeIf { it in (created - 7 * 86_400_000L)..(created + 300_000L) } ?: created
    }

    /** Lo que hace el buzón del coche con un mensaje. */
    internal fun handleInbox(store: Store, m: InboxMessage, via: String): InboxOutcome {
        // El buzón necesita su propio consentimiento («Preparar»): lo que llega por otra lista espera a que se prepare.
        if (via == CarVia.REMINDER && INBOX_KEY !in store.data.value.reminderListIds) return InboxOutcome.Keep("sin-buzon")
        val ev = eventOf(m, via) ?: run {
            log(store, CarLogEntry(newKey(), m.createdAt.takeIf { it > 0 } ?: Store.now(), "-", via, CarOutcome.UNKNOWN))
            return InboxOutcome.Discarded(CarOutcome.UNKNOWN)
        }
        val r = store.applyCarEvent(ev)
        // Las coordenadas no se quedan en Recordatorios ni en iCloud: ya están en el aparcamiento o el trayecto. Se vacían las notas y,
        // si van en el título (`AT|coche|fin|lat|lon` o un enlace), también se cambia el título (Inboxes.scrubbedTitle).
        val clear = ev.pos != null
        return when (r.code) {
            CarOutcome.OFF, CarOutcome.NO_LOC -> InboxOutcome.Discarded(r.code, clearNotes = clear)
            else -> InboxOutcome.Saved(r.code, clearNotes = clear)
        }
    }

    // ── Registros ──

    internal fun mine(r: Rec) = r.kind == "drive" && r.extra[KEY_MINE] == "1"
    internal fun isOpen(r: Rec) = r.extra[KEY_OPEN] == "1"
    internal fun startOf(r: Rec): Long = r.extra[MotionTrips.KEY_START]?.toLongOrNull() ?: r.createdAt
    internal fun endOf(r: Rec): Long? = r.extra[MotionTrips.KEY_END]?.toLongOrNull()
    internal fun from(r: Rec): LatLon? = latLon(r.extra[KEY_FROM_LAT], r.extra[KEY_FROM_LON])
    internal fun to(r: Rec): LatLon? = latLon(r.extra[KEY_TO_LAT], r.extra[KEY_TO_LON])
    private fun latLon(a: String?, b: String?): LatLon? {
        val x = a?.toDoubleOrNull() ?: return null
        val y = b?.toDoubleOrNull() ?: return null
        return LatLon(x, y).takeIf { it.valid }
    }

    /** El trayecto en curso que empezó el coche, si hay. */
    fun openDrive(records: List<Rec>): Rec? = records.filter { mine(it) && isOpen(it) }.maxByOrNull(::startOf)

    /** Km en línea recta entre los dos puntos (como `Drives.resolve` de Android: «Aprox. en línea recta»). */
    internal fun withDistance(r: Rec): Rec {
        val a = from(r); val b = to(r)
        if (isOpen(r) || a == null || b == null) return r.copy(number = if (isOpen(r)) null else r.number, extra = r.extra + ("src" to "none"))
        val km = Geo.distanceMeters(a, b) / 1000.0
        return r.copy(number = kotlin.math.round(km * 10) / 10.0, extra = r.extra + ("src" to "line"))
    }

    private fun posExtra(prefix: String, p: LatLon): Map<String, String> =
        if (prefix == "from") mapOf(KEY_FROM_LAT to p.lat.toString(), KEY_FROM_LON to p.lon.toString())
        else mapOf(KEY_TO_LAT to p.lat.toString(), KEY_TO_LON to p.lon.toString())

    /** Trayecto nuevo del coche, con la hora del evento. Vehículo: solo si hay uno en el garaje (como Android). */
    internal fun newDrive(records: List<Rec>, start: Long, pos: LatLon?): Rec {
        val v = GarageMore.active(records).singleOrNull()
        val extra = buildMap {
            put("start", Time.hhmm(start)); put(MotionTrips.KEY_START, start.toString())
            put("auto", "1"); put(KEY_MINE, "1"); put(KEY_OPEN, "1"); put("src", "none")
            if (v != null) put("vehicle", v.id)
            if (pos != null) putAll(posExtra("from", pos))
        }
        return Rec(newKey(), "drive", "Trayecto de las ${Time.hhmm(start)}", person = v?.title.orEmpty(), status = "Personal",
            date = Format.dayOf(start), createdAt = start, extra = extra)
    }

    /** Cuándo se abrió por última vez el trayecto: la salida o, si se reanudó, la reanudación. */
    internal fun openedAt(r: Rec): Long = maxOf(startOf(r), r.extra[KEY_RESUMED]?.toLongOrNull() ?: 0L)

    /** Trayecto «sin llegada»: faltó su «fin». Deja de estar en curso, sin hora ni sitio de llegada (no se inventan) y sin km. */
    internal fun lose(r: Rec): Rec = r.copy(number = null, extra = r.extra - KEY_OPEN + mapOf(KEY_LOST_END to "1", "src" to "none"))

    /** Cierra [r] a la hora [end] (nunca antes de la salida), con la llegada [pos] y los km en línea recta. */
    internal fun close(r: Rec, end: Long, pos: LatLon?): Rec {
        val e = maxOf(end, startOf(r))
        val extra = r.extra - KEY_OPEN + mapOf("end" to Time.hhmm(e), MotionTrips.KEY_END to e.toString()) + (pos?.let { posExtra("to", it) } ?: emptyMap())
        return withDistance(r.copy(extra = extra))
    }

    // ── Historial ──

    internal fun log(store: Store, e: CarLogEntry) {
        store.update { d -> d.copy(carLog = (d.carLog + e).sortedBy { it.at }.takeLast(MAX_LOG)) }
        // Registro técnico: solo el evento, la vía y el código (nunca la hora exacta del aparcamiento ni coordenadas).
        TechLog.event("coche", e.code, "${e.evento} ${e.via}")
    }

    /** El último evento recibido (para «Estado» y «Diagnóstico»). */
    fun last(d: AppData): CarLogEntry? = d.carLog.maxByOrNull { it.at }

    /** «Lun 7 dic 18:42 · Termina el trayecto · por buzón de Recordatorios: Trayecto terminado (12,3 km) · Aparcamiento guardado». */
    fun describe(d: AppData, e: CarLogEntry): String {
        val kind = CarEventKind.entries.firstOrNull { it.code == e.evento }?.label ?: "Evento desconocido"
        val drive = d.records.firstOrNull { it.id == e.driveId }
        val parts = mutableListOf(CarOutcome.label(e.code))
        if (drive != null && !isOpen(drive) && e.code in setOf(CarOutcome.ENDED, CarOutcome.LATE_START)) parts[0] += " (" + (Trips.kmOf(drive)?.let(Trips::fmtKm) ?: "sin km: falta una de las dos ubicaciones") + ")"
        if (e.parkingId.isNotBlank() && e.code != CarOutcome.PARKED && e.code != CarOutcome.PARKED_AGAIN && e.code != CarOutcome.PARKED_PAST) parts += "aparcamiento guardado"
        if (e.pickedUpId.isNotBlank() && e.code != CarOutcome.PICKED_UP) parts += "coche recogido"
        if (e.evento in setOf("fin", "inicio") && !e.located) parts += "sin ubicación"
        return "${Format.date(Format.dayOf(e.at))} ${Time.hhmm(e.at)} · $kind · por ${CarVia.label(e.via)}: " + parts.joinToString(" · ")
    }

    // ── Archivos de la acción «Evento del coche en AllThis» (instalada directamente) ──

    private val _lastDrop = MutableStateFlow<String?>(null)
    /** Lo que pasó en la última lectura de los archivos de la acción, o null si no había ninguno. */
    val lastDrop: StateFlow<String?> = _lastDrop
    internal const val MAX_DONE_FILES = 200

    /**
     * Lee los archivos que deja la acción en «Application Support/BuzonCoche» ([CarDrop]) y los marca como tratados (vaciados: la
     * ubicación ya está en el aparcamiento o el trayecto). Lo llama [AppTriggers] al abrir AllThis y al volver a ella.
     */
    fun syncDrop(store: Store): Int {
        if (!store.canSave) return 0
        val files = runCatching { CarDrop.pending() }.getOrElse { TechLog.event("coche", "accion-error", "leer"); return 0 }
        var n = 0
        for (f in files.sortedBy { it.createdAt }) {
            val item = InboxItem("coche:" + f.name, "", f.text, f.createdAt, "accion")
            val ok: Boolean
            if (Inboxes.seen(store.data.value.inboxSeen, item)) ok = true
            else {
                val msg = (InboxParser.parse(item) as? InboxParse.Ok)?.msg
                if (msg == null || msg.format == InboxFormat.TEXT || msg.tipo !in inbox.accepts) {
                    log(store, CarLogEntry(newKey(), f.createdAt.takeIf { it > 0 } ?: Store.now(), "-", CarVia.ACTION, CarOutcome.UNKNOWN))
                    ok = false
                } else {
                    handleInbox(store, msg, CarVia.ACTION)
                    store.update { d -> d.copy(inboxSeen = (d.inboxSeen + Inboxes.fingerprint(item)).takeLast(Inboxes.MAX_SEEN)) }
                    ok = true
                }
            }
            // Como en los gastos: no se vacía hasta que el evento y su huella están escritos.
            if (!store.flush()) { TechLog.event("coche", Inboxes.NOT_SAVED, "accion"); break }
            CarDrop.finish(f.name, ok, scrub = ok)?.let { TechLog.event("coche", "accion-error", "marcar") }
            n++
        }
        if (n > 0) runCatching { CarDrop.prune(MAX_DONE_FILES) }.onFailure { TechLog.event("coche", "accion-error", "limpiar") }
        _lastDrop.value = if (n == 0) _lastDrop.value else "Leídos $n archivo${if (n == 1) "" else "s"} de la acción."
        return n
    }

    // ── Asistente ──

    /** Automatizaciones posibles. */
    internal const val GUIDE_CARPLAY = "carplay"
    internal const val GUIDE_BLUETOOTH = "bluetooth"
    internal const val GUIDE_FOCUS = "conduccion"

    /** El JSON que el atajo deja en las notas del recordatorio. */
    fun json(kind: CarEventKind, withLocation: Boolean = false): String =
        """{"v":1,"tipo":"coche","evento":"${kind.code}"""" + (if (withLocation) ""","lat":"…","lon":"…"""" else "") + "}"

    /** Pasos para crear las dos automatizaciones (al empezar y al terminar). [action]: la acción de AllThis existe (modo directo). */
    fun steps(guide: String, action: Boolean): List<String> {
        // Revisión de la 0.14: en iOS 27 la automatización va dentro de un atajo y las acciones son del atajo, así que el inicio y el
        // fin (con acciones distintas) van en dos atajos. Entre paréntesis, la ruta de iOS 26 o anterior (pestaña «Automatización» › «+»).
        val older = "(en iOS 26 o anterior: pestaña «Automatización» › «+»)"
        val two = "En iOS 27, cada una va en su propio atajo (por ejemplo, «AllThis · Coche: inicio» y «AllThis · Coche: fin»), porque llevan acciones distintas."
        val trigger = when (guide) {
            GUIDE_BLUETOOTH -> listOf(
                "En Atajos, crea un atajo › Automatización › «Bluetooth» $older › elige el dispositivo del coche (no «Cualquier dispositivo»).",
                "Marca «Se conecta» para la automatización de inicio. Para la de fin, crea otra igual con «Se desconecta» si tu iOS lo ofrece. $two",
                "Aviso: Apple solo documenta «Se conecta». La desconexión por Bluetooth hay que probarla en tu coche (aparca, apaga el coche y mira «Historial» aquí). Si no salta con el iPhone bloqueado, usa CarPlay o la Concentración «Conducción».",
            )
            GUIDE_FOCUS -> listOf(
                "En Ajustes › Concentración › Conducción › «Activar automáticamente», elige «Al conectarse al Bluetooth del coche» (o «Al conectarse a CarPlay»).",
                "En Atajos, crea un atajo › Automatización › «Concentración» $older › «Conducción» › «Al activarse» para el inicio; crea otra con «Al desactivarse» para el fin. $two",
                "Si eliges «Automáticamente» (por el movimiento), la Concentración puede activarse también en un autobús o un taxi: AllThis apuntaría esos trayectos.",
            )
            else -> listOf(
                "En Atajos, crea un atajo › Automatización › «CarPlay» $older.",
                "Marca «Se conecta» para la automatización de inicio. Para la de fin, crea otra con «Se desconecta» (Apple lo documenta para CarPlay). $two",
            )
        }
        val common = listOf("Marca «Ejecutar inmediatamente» (si no, iOS pregunta cada vez). En iOS 26 o anterior, pulsa después «Siguiente» › «Nueva automatización en blanco».")
        // Revisión del 10-dic: primero el evento y después la ubicación. Si «Obtener ubicación actual» falla (garaje sin cobertura),
        // Atajos detiene el atajo y no ejecuta lo que viene detrás: así el evento ya está guardado.
        val recipe = if (action) listOf(
            "Al conectar: añade «$ACTION_NAME» con Evento = «Empieza el trayecto» (deja Ubicación vacía).",
            "Después, en la misma automatización: «Obtener ubicación actual» y otra «$ACTION_NAME» con Evento = «Solo la ubicación» y Ubicación = «Ubicación actual». Va detrás para no perder el evento: si el GPS falla, Atajos se para ahí y el evento ya está guardado. AllThis une la ubicación si llega a menos de 2 minutos.",
            "Al desconectar: lo mismo con Evento = «Termina el trayecto y aparco».",
            "La acción no abre AllThis: el trayecto y el aparcamiento entran al abrirla.",
        ) else listOf(
            "Al conectar: «Añadir recordatorio nuevo» en la lista «$LIST_NAME» con título «AT|coche» y, en Notas, ${json(CarEventKind.START)}.",
            "Al desconectar: igual con ${json(CarEventKind.END)}.",
            "Después, en las dos: «Obtener ubicación actual», «Obtener detalles de ubicación» (Latitud y Longitud) y otro «Añadir recordatorio nuevo» en «$LIST_NAME» con ${json(CarEventKind.LOCATION, true)} (pon Latitud y Longitud donde están los «…»). Van en dos recordatorios para no perder el evento si falla el GPS; AllThis los une si están a menos de 2 minutos.",
            "No uses «Abrir URLs»: el evento entra en AllThis la próxima vez que la abras, sin abrirla en el coche.",
        )
        val end = listOf(
            "Comprueba que las dos automatizaciones están activadas (si te llegaron dentro de un atajo compartido, en iOS 27 llegan desactivadas) y ejecútalas una vez a mano para aceptar los permisos de Atajos.",
            "Haz un trayecto corto y abre AllThis: sale en «Historial» de esta pantalla, en Trayectos y en Aparcamiento.",
        )
        return trigger + common + recipe + end
    }

    /** Pruebas: vuelve al estado inicial. */
    internal fun reset() { _lastDrop.value = null }
}

/**
 * Aplica un evento del coche ([CarLog]): «inicio» recoge el coche aparcado antes y empieza (o reanuda) un trayecto; «fin» termina
 * el trayecto en curso y guarda el aparcamiento; «ubicacion» completa el evento que llegó a menos de 2 minutos; «recoger» pasa el
 * aparcamiento actual a recogido. Todo con la hora del evento y sin borrar nada. Lo deja en el historial y lo devuelve.
 */
fun Store.applyCarEvent(ev: CarEvent): CarResult {
    val s = data.value.carAuto
    val r = if (!s.parking && !s.trips && ev.kind != CarEventKind.LOCATION) CarResult(CarOutcome.OFF)
    else when (ev.kind) {
        CarEventKind.START -> carStart(ev, s)
        CarEventKind.END -> carEnd(ev, s)
        CarEventKind.LOCATION -> carLocation(ev)
        CarEventKind.PICK_UP -> pickUpParkingAt(ev.at)?.let { CarResult(CarOutcome.PICKED_UP, pickedUpId = it) } ?: CarResult(CarOutcome.NOTHING_TO_PICK)
    }
    CarLog.log(this, CarLogEntry(newKey(), ev.at, ev.kind.code, ev.via, r.code, r.located, r.driveId, r.parkingId, r.pickedUpId))
    return r
}

/** Recoge el aparcamiento actual si se aparcó antes de [at] (no uno posterior). Quita su parquímetro y su aviso. Devuelve su id. */
fun Store.pickUpParkingAt(at: Long): String? {
    val cur = ParkingMeter.current(data.value.records)?.takeIf { it.createdAt <= at } ?: return null
    saveRec(cur.copy(done = true, doneAt = Format.dayOf(maxOf(at, cur.createdAt)), extra = cur.extra - ParkingMeter.KEY_END - ParkingMeter.KEY_WARN))
    return cur.id
}

/** Ubicación de [ev] o, si no trae, la que esperaba a menos de 2 minutos (que se gasta). */
private fun Store.carPosition(ev: CarEvent): Pair<LatLon?, Int?> {
    if (ev.pos != null) return ev.pos to ev.accuracy
    val p = data.value.carPendingLoc
    if (p.at > 0 && kotlin.math.abs(p.at - ev.at) <= CarLog.PAIR_MS) {
        update { it.copy(carPendingLoc = CarPendingLoc()) }
        return LatLon(p.lat, p.lon) to p.accuracy.takeIf { it > 0 }
    }
    return null to null
}

private fun Store.carStart(ev: CarEvent, s: CarAutoSettings): CarResult {
    val at = ev.at
    val picked = if (s.parking || s.trips) pickUpParkingAt(at).orEmpty() else ""
    if (!s.trips) return CarResult(if (picked.isNotEmpty()) CarOutcome.PICKED_UP else CarOutcome.NOTHING_TO_PICK, pickedUpId = picked)
    var lost = false
    CarLog.openDrive(data.value.records)?.let { open ->
        if (CarLog.startOf(open) > at) return CarResult(CarOutcome.STALE_START, driveId = open.id, pickedUpId = picked)
        if (at - CarLog.openedAt(open) < CarLog.MAX_OPEN_MS) return CarResult(CarOutcome.ALREADY_OPEN, driveId = open.id, pickedUpId = picked)
        // Revisión del 10-dic: lleva más de 3 h abierto, así que se perdió su «fin». Queda sin llegada y este «inicio» empieza otro.
        saveRec(CarLog.lose(open)); lost = true
    }
    val records = data.value.records
    val mine = records.filter(CarLog::mine)
    val (pos, _) = carPosition(ev)
    // Reanudar: el coche se vuelve a conectar menos de 3 minutos después de terminar (cortes del Bluetooth).
    val last = mine.filter { CarLog.endOf(it) != null }.maxByOrNull { CarLog.endOf(it)!! }
    val lastEnd = last?.let(CarLog::endOf)
    if (last != null && lastEnd != null && at >= lastEnd && at - lastEnd < CarLog.RESUME_MS) {
        val reopened = last.copy(number = null, extra = last.extra - MotionTrips.KEY_END - "end" - CarLog.KEY_TO_LAT - CarLog.KEY_TO_LON + mapOf(CarLog.KEY_OPEN to "1", "src" to "none", CarLog.KEY_RESUMED to at.toString()))
        saveRec(reopened)
        return CarResult(CarOutcome.RESUMED, driveId = last.id, pickedUpId = picked, located = CarLog.from(last) != null)
    }
    // Llegó tarde: ya hay un «fin» posterior que no cerró ningún trayecto (p. ej. el recordatorio de inicio se sincronizó después).
    val lateEnd = data.value.carLog.filter { it.evento == CarEventKind.END.code && it.driveId.isBlank() && it.at > at && it.at - at <= CarLog.LATE_MS }.minByOrNull { it.at }
    val draft = CarLog.newDrive(records, at, pos)
    if (lateEnd != null) {
        val parking = records.firstOrNull { it.id == lateEnd.parkingId }
        val end = parking?.let { p -> p.lat?.let { la -> p.lon?.let { lo -> LatLon(la, lo).takeIf { it.valid } } } }
        val closed = CarLog.close(draft, lateEnd.at, end)
        saveRec(closed)
        update { d -> d.copy(carLog = d.carLog.map { if (it.id == lateEnd.id) it.copy(driveId = closed.id) else it }) }
        return CarResult(CarOutcome.LATE_START, driveId = closed.id, pickedUpId = picked, located = pos != null)
    }
    saveRec(draft)
    return CarResult(if (lost) CarOutcome.STARTED_LOST_END else CarOutcome.STARTED, driveId = draft.id, pickedUpId = picked, located = pos != null)
}

private fun Store.carEnd(ev: CarEvent, s: CarAutoSettings): CarResult {
    val at = ev.at
    val (pos, acc) = carPosition(ev)
    var code = CarOutcome.NO_TRIP
    var driveId = ""
    val records = data.value.records
    val open = CarLog.openDrive(records)
    if (s.trips && open != null) {
        when {
            CarLog.startOf(open) > at -> code = CarOutcome.STALE_END
            // Revisión del 10-dic: abierto hace más de 10 h, faltó algún evento. No se cierra con este «fin» (los minutos y los km
            // saldrían de todo el intervalo): queda sin llegada. El historial no lo enlaza, para que un «inicio» que llegue tarde
            // pueda cerrar con este «fin» su propio trayecto.
            at - CarLog.openedAt(open) >= CarLog.MAX_DRIVE_MS -> { saveRec(CarLog.lose(open)); code = CarOutcome.LOST_END }
            else -> {
                val closed = CarLog.close(open, at, pos)
                saveRec(closed); driveId = closed.id; code = CarOutcome.ENDED
            }
        }
    }
    var parkingId = ""
    if (s.parking) {
        val all = data.value.records.filter { it.kind == "parking" }
        // Dos desconexiones seguidas (dos aparatos del mismo coche, o el atajo y el enlace) no crean dos aparcamientos. Revisión del
        // 10-dic: si el coche arrancó entre los dos (un «inicio» entre medias, p. ej. la reanudación de un corte), ya no es el mismo
        // aparcamiento aunque estén a menos de 2 minutos: el primero está recogido y este es el bueno.
        val starts = data.value.carLog.filter { it.evento == CarEventKind.START.code }.map { it.at }
        fun movedBetween(a: Long, b: Long) = starts.any { it > minOf(a, b) && it < maxOf(a, b) }
        val dup = all.filter { kotlin.math.abs(it.createdAt - at) < CarLog.PAIR_MS && !movedBetween(it.createdAt, at) }.minByOrNull { kotlin.math.abs(it.createdAt - at) }
        if (dup != null) {
            parkingId = dup.id
            if (dup.lat == null && pos != null) saveRec(dup.copy(lat = pos.lat, lon = pos.lon, extra = dup.extra + (acc?.let { mapOf("accuracy" to it.toString()) } ?: emptyMap())))
            if (code == CarOutcome.NO_TRIP || code == CarOutcome.STALE_END) code = CarOutcome.PARKED_AGAIN
        } else {
            // Si ya hay un aparcamiento posterior, o el coche volvió a arrancar después, este ya está recogido.
            val later = all.any { it.createdAt > at } || data.value.records.any { CarLog.mine(it) && CarLog.startOf(it) > at }
            val extra = buildMap { put("source", CarLog.SOURCE); acc?.let { put("accuracy", it.toString()) } }
            val rec = Rec(newKey(), "parking", "Aparcado a las ${Time.hhmm(at)}", date = Format.dayOf(at), lat = pos?.lat, lon = pos?.lon,
                createdAt = at, done = later, doneAt = if (later) Format.dayOf(at) else null, extra = extra)
            if (!later) {
                val previous = all.filter { !it.done && it.createdAt <= at }.map { it.id }.toSet()
                update { d -> d.copy(records = d.records.map { if (it.id in previous) it.copy(done = true, doneAt = Format.dayOf(at), extra = it.extra - ParkingMeter.KEY_END - ParkingMeter.KEY_WARN) else it }) }
            }
            saveRec(rec); parkingId = rec.id
            if (code == CarOutcome.NO_TRIP || code == CarOutcome.STALE_END) code = if (later) CarOutcome.PARKED_PAST else CarOutcome.PARKED
        }
    }
    if (!s.trips && parkingId.isEmpty()) code = CarOutcome.OFF
    return CarResult(code, driveId, parkingId, located = pos != null)
}

private fun Store.carLocation(ev: CarEvent): CarResult {
    val pos = ev.pos ?: return CarResult(CarOutcome.NO_LOC)
    val at = ev.at
    val log = data.value.carLog
    // El evento al que pertenece: el «fin» o «inicio» sin ubicación más cercano a menos de 2 minutos (antes que después).
    val target = log.filter { (it.evento == CarEventKind.END.code || it.evento == CarEventKind.START.code) && !it.located && kotlin.math.abs(it.at - at) <= CarLog.PAIR_MS }
        .minWithOrNull(compareBy<CarLogEntry>({ if (it.at <= at) 0 else 1 }, { kotlin.math.abs(it.at - at) }))
    if (target == null) {
        update { it.copy(carPendingLoc = CarPendingLoc(at, pos.lat, pos.lon, ev.accuracy ?: 0)) }
        return CarResult(CarOutcome.LOC_WAITING)
    }
    val recs = data.value.records
    recs.firstOrNull { it.id == target.parkingId && it.kind == "parking" }?.let { p ->
        if (p.lat == null) saveRec(p.copy(lat = pos.lat, lon = pos.lon, extra = p.extra + (ev.accuracy?.let { mapOf("accuracy" to it.toString()) } ?: emptyMap())))
    }
    recs.firstOrNull { it.id == target.driveId && CarLog.mine(it) }?.let { d ->
        val key = if (target.evento == CarEventKind.START.code) "from" else "to"
        val has = if (key == "from") CarLog.from(d) else CarLog.to(d)
        // Revisión del 10-dic: solo si el trayecto sigue siendo el de ese evento. La salida, si ese «inicio» lo empezó (no uno repetido
        // ni una reanudación); la llegada, si ese «fin» lo cerró y no se ha reanudado después (si no, el punto del corte se quedaría
        // como llegada del trayecto reabierto y los km saldrían hasta ahí).
        val belongs = if (key == "from") CarLog.startOf(d) == target.at else !CarLog.isOpen(d) && CarLog.endOf(d) == target.at
        if (belongs && has == null) {
            val extra = d.extra + if (key == "from") mapOf(CarLog.KEY_FROM_LAT to pos.lat.toString(), CarLog.KEY_FROM_LON to pos.lon.toString())
                else mapOf(CarLog.KEY_TO_LAT to pos.lat.toString(), CarLog.KEY_TO_LON to pos.lon.toString())
            saveRec(CarLog.withDistance(d.copy(extra = extra)))
        }
    }
    update { d -> d.copy(carLog = d.carLog.map { if (it.id == target.id) it.copy(located = true) else it }) }
    return CarResult(CarOutcome.LOC_JOINED, target.driveId, target.parkingId, located = true)
}

/** Enciende o apaga el aparcamiento automático. */
fun Store.setCarAutoParking(on: Boolean) = update { it.copy(carAuto = it.carAuto.copy(parking = on)) }

/** Enciende o apaga los trayectos automáticos. */
fun Store.setCarAutoTrips(on: Boolean) = update { it.copy(carAuto = it.carAuto.copy(trips = on)) }

/** Un archivo que dejó la acción «Evento del coche en AllThis». */
data class CarDropFile(val name: String, val text: String, val createdAt: Long)

/**
 * Carpeta en la que la acción de Atajos (Swift, `iosApp/AllThis/AllThisCarIntents.swift`) deja cada evento como un archivo JSON, sin
 * abrir AllThis (iOS: «Application Support/BuzonCoche», protegida «hasta el primer desbloqueo»; escritorio: en memoria). Dentro de
 * LiveContainer la acción no existe y la carpeta está vacía.
 */
expect object CarDrop {
    /** Los archivos «.json» sin tratar (los más antiguos primero, como mucho 200). */
    fun pending(): List<CarDropFile>
    /** Marca un archivo como tratado («.hecho») o ilegible («.error»); con [scrub], antes lo vacía. Null si fue bien. */
    fun finish(name: String, ok: Boolean, scrub: Boolean): String?
    /** Quita los marcadores «.hecho» ya vaciados más antiguos, para dejar como mucho [keep]. Devuelve cuántos. */
    fun prune(keep: Int): Int
    /**
     * La app trae los datos de la acción del coche: `Metadata.appintents` nombra `EventoCocheIntent` (revisión del 10-dic: que exista
     * la carpeta no basta, la genera también la acción de gastos). Sin ellos Atajos no enseña la acción.
     */
    fun actionMetadata(): Boolean
}
