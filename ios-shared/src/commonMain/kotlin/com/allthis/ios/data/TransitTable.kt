package com.allthis.ios.data

/**
 * stop_times.txt en tablas de números (19-dic): los archivos reales tienen más de 200.000 filas y 20 MB de texto, y leerlos enteros en
 * cada consulta era lento. Las filas de cada viaje van seguidas y en orden de paso.
 */
internal class StopTimes(
    /** Dónde empieza cada viaje; hay uno más al final. */
    val first: IntArray,
    val stop: IntArray,
    val arrive: IntArray,
    val depart: IntArray,
    /** 1: no se puede subir. 2: no se puede bajar. */
    val limits: ByteArray,
) {
    fun canBoard(row: Int) = limits[row].toInt() and 1 == 0
    fun canLeave(row: Int) = limits[row].toInt() and 2 == 0

    private class Ints { var a = IntArray(1 shl 14); var n = 0; fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v } }

    companion object {
        /** Una fila sin viaje, parada u hora conocidos se salta. Sin las columnas obligatorias, null. */
        fun read(b: ByteArray, tripIndex: Map<String, Int>, stopIndex: Map<String, Int>): StopTimes? {
            var p = if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) 3 else 0
            fun lineEnd(from: Int): Int { var i = from; while (i < b.size && b[i] != '\n'.code.toByte()) i++; return i }
            var end = lineEnd(p)
            val head = GtfsCsv.split(b.decodeToString(p, end).trimEnd('\r')).map { it.trim() }
            fun col(n: String) = head.indexOf(n)
            val cTrip = col("trip_id"); val cStop = col("stop_id"); val cSeq = col("stop_sequence"); val cArr = col("arrival_time"); val cDep = col("departure_time"); val cUp = col("pickup_type"); val cOff = col("drop_off_type")
            if (cTrip < 0 || cStop < 0 || cArr < 0 && cDep < 0) return null
            val trip = Ints(); val stop = Ints(); val seq = Ints(); val arr = Ints(); val dep = Ints(); val lim = Ints()
            val from = IntArray(head.size); val to = IntArray(head.size)
            var lastTrip = ""; var lastIndex: Int? = null
            while (end < b.size) {
                p = end + 1; end = lineEnd(p)
                var stopAt = end
                if (stopAt > p && b[stopAt - 1] == '\r'.code.toByte()) stopAt--
                if (stopAt <= p) continue
                // Columnas de la fila, sin crear textos que no hagan falta.
                var c = 0; var i = p; var quoted = false; var s = p
                while (i <= stopAt && c < head.size) {
                    if (i == stopAt || b[i] == ','.code.toByte() && !quoted) { from[c] = s; to[c] = i; c++; s = i + 1 } else if (b[i] == '"'.code.toByte()) quoted = !quoted
                    i++
                }
                fun text(k: Int): String = if (k < 0 || k >= c) "" else b.decodeToString(from[k], to[k]).trim().let { if (it.startsWith('"')) GtfsCsv.split(it).first().trim() else it }
                val t = text(cTrip)
                if (t != lastTrip || lastIndex == null) { lastTrip = t; lastIndex = tripIndex[t] }
                val ti = lastIndex ?: continue
                val si = stopIndex[text(cStop)] ?: continue
                val a = Transit.seconds(text(cArr)); val d = Transit.seconds(text(cDep))
                if (a == null && d == null) continue
                trip.add(ti); stop.add(si); seq.add(text(cSeq).toIntOrNull() ?: trip.n); arr.add(a ?: d!!); dep.add(d ?: a!!)
                lim.add((if (text(cUp) == "1") 1 else 0) or (if (text(cOff) == "1") 2 else 0))
            }
            val n = trip.n
            var ordered = true
            for (i in 1 until n) if (trip.a[i] < trip.a[i - 1] || trip.a[i] == trip.a[i - 1] && seq.a[i] < seq.a[i - 1]) { ordered = false; break }
            val order = if (ordered) null else (0 until n).sortedWith(compareBy<Int> { trip.a[it] }.thenBy { seq.a[it] }).toIntArray()
            fun at(i: Int) = order?.get(i) ?: i
            val first = IntArray(tripIndex.size + 1)
            for (i in 0 until n) first[trip.a[i] + 1]++
            for (i in 1 until first.size) first[i] += first[i - 1]
            return StopTimes(first, IntArray(n) { stop.a[at(it)] }, IntArray(n) { arr.a[at(it)] }, IntArray(n) { dep.a[at(it)] }, ByteArray(n) { lim.a[at(it)].toByte() })
        }
    }
}

/** Una parada con todos sus andenes. */
data class TransitPlace(val name: String, val stops: List<TransitStop>)

/** Un tramo en el mismo vehículo. */
data class TransitLeg(val line: String, val headsign: String, val from: TransitStop, val to: TransitStop, val depart: kotlinx.datetime.LocalDateTime, val arrive: kotlinx.datetime.LocalDateTime, val stopsAfter: Int)
data class TransitJourney(val legs: List<TransitLeg>) {
    val changes: Int get() = legs.size - 1
    val minutes: Int get() = ((Transit.epoch(legs.last().arrive) - Transit.epoch(legs.first().depart)) / 60).toInt()
}

/** Paso por una parada en el recorrido de un viaje. */
data class TransitCall(val stop: TransitStop, val time: kotlinx.datetime.LocalDateTime)

/**
 * Rutas de un solo operador, con transbordo, según su horario: la que antes llega saliendo desde ahora (algoritmo «connection scan»).
 * Se cambia en la misma parada o estación, donde lo diga transfers.txt, o andando hasta 300 m en línea recta.
 */
internal class TransitPlanner(private val f: GtfsFeed) {
    private class Conn(val depart: Long, val arrive: Long, val row: Int, val ride: Int)
    private class Ride(val trip: Int, val start: Long)
    private class Step(val enter: Conn, val exit: Conn)

    /** A dónde se puede ir andando desde cada andén, y en cuánto (segundos). */
    private val walks: Array<List<Pair<Int, Int>>> by lazy {
        val stops = f.stops
        val forced = f.transfers.groupBy { it.from }
        val byLat = stops.indices.sortedBy { stops[it].lat }
        val place = IntArray(stops.size).also { byLat.forEachIndexed { k, s -> it[s] = k } }
        Array(stops.size) { i ->
            val out = HashMap<Int, Int>()
            out[i] = changeSec
            for (dir in intArrayOf(-1, 1)) {
                var k = place[i] + dir
                while (k in byLat.indices && kotlin.math.abs(stops[byLat[k]].lat - stops[i].lat) < 0.0028) {
                    val j = byLat[k]
                    val m = Geo.distanceMeters(LatLon(stops[i].lat, stops[i].lon), LatLon(stops[j].lat, stops[j].lon))
                    if (m <= walkMeters) out[j] = maxOf(changeSec, LeaveBy.walkMinutes(LatLon(stops[i].lat, stops[i].lon), stops[j]) * 60)
                    k += dir
                }
            }
            f.sameStation(i).forEach { j -> if (j != i) out[j] = minOf(out[j] ?: Int.MAX_VALUE, changeSec * 2) }
            // Lo que diga el operador manda: 3 = ahí no se puede cambiar.
            forced[i].orEmpty().forEach { t -> if (t.type == 3) out.remove(t.to) else out[t.to] = t.seconds ?: out[t.to] ?: (changeSec * 2) }
            out.toList()
        }
    }

    fun plan(from: TransitPlace, to: TransitPlace, now: kotlinx.datetime.LocalDateTime, options: Int = 3): List<TransitJourney> {
        val start = Transit.epoch(now)
        val (conns, rides) = connections(now)
        val a = from.stops.mapNotNull { f.stopIndex[it.id] }; val b = to.stops.mapNotNull { f.stopIndex[it.id] }.toSet()
        if (a.isEmpty() || b.isEmpty() || a.any { it in b }) return emptyList()
        val out = ArrayList<TransitJourney>()
        var after = start
        while (out.size < options) {
            val j = one(conns, rides, a, b, after, start + hours * 3600) ?: break
            // Si otra sale más tarde y llega igual de pronto, la anterior sobra.
            if (out.lastOrNull()?.legs?.last()?.arrive == j.legs.last().arrive) out.removeAt(out.lastIndex)
            out += j
            after = Transit.epoch(j.legs.first().depart) + 1
        }
        return out
    }

    private fun connections(now: kotlinx.datetime.LocalDateTime): Pair<List<Conn>, List<Ride>> {
        val t = f.table ?: return emptyList<Conn>() to emptyList()
        val from = Transit.epoch(now); val until = from + hours * 3600
        val conns = ArrayList<Conn>(); val rides = ArrayList<Ride>()
        for (day in f.serviceDays(now.date)) {
            val zero = Transit.serviceStart(day)
            f.tripList.forEachIndexed { i, trip ->
                val a = t.first[i]; val z = t.first[i + 1]
                if (z - a < 2 || zero + t.depart[a] > until || zero + t.arrive[z - 1] < from || !f.runs(trip.serviceId, day)) return@forEachIndexed
                rides += Ride(i, zero)
                for (r in a until z - 1) if (zero + t.depart[r] >= from && t.arrive[r + 1] >= t.depart[r]) conns += Conn(zero + t.depart[r], zero + t.arrive[r + 1], r, rides.lastIndex)
            }
        }
        // A igual hora, en el orden del viaje: si no, un tramo de duración cero se perdería.
        conns.sortWith(compareBy<Conn> { it.depart }.thenBy { it.ride }.thenBy { it.row })
        return conns to rides
    }

    private fun one(conns: List<Conn>, rides: List<Ride>, a: List<Int>, b: Set<Int>, start: Long, until: Long): TransitJourney? {
        val t = f.table ?: return null
        // Se sube como mucho en [hours] horas; una vez dentro, el viaje sigue hasta donde haga falta.
        val ready = LongArray(f.stops.size) { Long.MAX_VALUE }
        val how = arrayOfNulls<Step>(f.stops.size)
        a.forEach { ready[it] = start }
        val enter = arrayOfNulls<Conn>(rides.size)
        var best: Step? = null
        for (c in conns) {
            if (best != null && c.depart >= best.exit.arrive) break
            val here = t.stop[c.row]
            if (enter[c.ride] == null) { if (c.depart in start..until && ready[here] <= c.depart && t.canBoard(c.row)) enter[c.ride] = c else continue }
            if (!t.canLeave(c.row + 1)) continue
            val there = t.stop[c.row + 1]
            val step = Step(enter[c.ride]!!, c)
            if (there in b && (best == null || c.arrive < best.exit.arrive)) best = step
            for ((q, w) in walks[there]) if (c.arrive + w < ready[q]) { ready[q] = c.arrive + w; how[q] = step }
        }
        val legs = ArrayList<TransitLeg>()
        var s = best
        while (s != null && legs.size < 8) {
            val trip = f.tripList[rides[s.enter.ride].trip]
            legs += TransitLeg(f.lineOf(trip.routeId), trip.headsign, f.stops[t.stop[s.enter.row]], f.stops[t.stop[s.exit.row + 1]], Transit.localOf(s.enter.depart), Transit.localOf(s.exit.arrive), s.exit.row - s.enter.row + 1)
            s = how[t.stop[s.enter.row]]
        }
        return legs.takeIf { it.isNotEmpty() && it.size < 8 }?.let { TransitJourney(it.reversed()) }
    }

    private companion object {
        /** Cambiar de vehículo en el mismo andén: dos minutos. */
        const val changeSec = 120
        const val walkMeters = 300.0
        const val hours = 5
    }
}
