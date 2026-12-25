package com.allthis.ios.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.DateTimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Pasa una copia `.allthis` de AllThis para Android a los datos del iPhone.
 *
 * - Lee el `data.json` de la copia (todas las tablas de Android) y coloca cada cosa en su sección del iPhone.
 * - Los identificadores son `a-<tabla>-<id>`: importar la misma copia dos veces no duplica nada, y nunca se borra lo que ya hay.
 * - Los datos de ejemplo de Android (`isDemo`) no se importan.
 * - Los archivos (escaneos, PDF, fotos, notas de voz) se devuelven aparte para guardarlos en la carpeta de la app.
 */
object AndroidImport {
    class Result(val data: AppData, val files: List<Pair<String, ByteArray>>, val counts: Map<String, Int>, val appVersion: String) {
        /** Ajustes de la app de Android (`prefs.json`), si la copia los trae; se aplican con [AndroidPrefs.apply]. */
        var prefs: JsonObject? = null

        /**
         * Documentos de la bóveda de Android (llegan descifrados dentro de la copia, que va cifrada entera). No se guardan en los
         * datos: solo se añaden a la bóveda del iPhone, cifrados, con [AndroidImport.saveVaultDocs] y la bóveda abierta.
         */
        var vaultDocs: List<AndroidVaultDoc> = emptyList()

        /** «12 notas, 30 tareas…» para mostrar antes de añadir nada. */
        val summary: String get() = counts.filterValues { it > 0 }.entries.joinToString(", ") { "${it.value} ${it.key}" }.ifBlank { "nada" }
    }

    /** Descifra, descomprime y convierte. Lanza [AndroidImportException] con un mensaje para el usuario. */
    fun read(bytes: ByteArray, password: String, newPath: (String) -> String = { "android/$it" }): Result =
        readZip(SecureStreamReader.decrypt(bytes, password), newPath)

    /** Copia cifrada de Android (ZIP dentro) o del iPhone (JSON dentro, las que se suben a Google Drive). */
    fun open(bytes: ByteArray, password: String): OpenedBackup {
        val plain = SecureStreamReader.decrypt(bytes, password)
        return when {
            plain.size >= 2 && plain[0] == 0x50.toByte() && plain[1] == 0x4B.toByte() ->
                if (IPhoneBackup.isIPhoneZip(plain)) IPhoneBackup.read(plain) else OpenedBackup.Android(readZip(plain) { "android/$it" })
            plain.isNotEmpty() && plain[0] == '{'.code.toByte() -> OpenedBackup.IPhone(plain.decodeToString())
            else -> throw AndroidImportException("La copia no tiene un formato conocido.")
        }
    }

    fun readZip(zip: ByteArray, newPath: (String) -> String): Result {
        val entries = Zip.entries(zip)
        val dataEntry = entries.firstOrNull { it.name == "data.json" } ?: throw AndroidImportException("La copia no tiene datos (falta data.json).")
        val manifest = entries.firstOrNull { it.name == "manifest.json" }?.let { runCatching { Json.parseToJsonElement(Zip.read(zip, it).decodeToString()).jsonObject }.getOrNull() }
        val format = manifest?.get("format")?.jsonPrimitive?.longOrNull ?: 1
        if (format > 2) throw AndroidImportException("La copia es de una versión más nueva de AllThis para Android.")
        val tables = parseTables(Zip.read(zip, dataEntry).decodeToString())
        val fileBytes: (String) -> ByteArray? = { rel -> entries.firstOrNull { it.name == "files/$rel" }?.let { Zip.read(zip, it) } }
        return Converter(tables, fileBytes, newPath).run(manifest?.get("appVersion")?.jsonPrimitive?.contentOrNull.orEmpty()).also { r ->
            r.prefs = entries.firstOrNull { it.name == "prefs.json" }?.let { e -> runCatching { AndroidPrefs.parse(Zip.read(zip, e).decodeToString()) }.getOrNull() }
        }
    }

    /** Fila de una tabla de Android: acceso por nombre de columna. */
    class Row(private val cols: Map<String, Int>, private val values: List<JsonElement>) {
        private fun v(c: String): JsonElement? = cols[c]?.let { values.getOrNull(it) }
        fun s(c: String): String = str(v(c)).orEmpty()
        fun so(c: String): String? = str(v(c))?.takeIf { it.isNotBlank() }
        fun l(c: String): Long? = (v(c) as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }
        fun d(c: String): Double? = (v(c) as? JsonPrimitive)?.doubleOrNull
        fun b(c: String): Boolean = (v(c) as? JsonPrimitive)?.let { it.longOrNull?.let { n -> n != 0L } ?: it.booleanOrNull } ?: false
        val id: Long get() = l("id") ?: 0
        /** ¿La copia trae esta columna? (las copias antiguas de Android no tienen las nuevas). */
        fun has(c: String): Boolean = c in cols

        private fun str(e: JsonElement?): String? = when (e) {
            null, JsonNull -> null
            is JsonPrimitive -> e.contentOrNull
            // Campo protegido en Android: va descifrado dentro de la copia (que está cifrada entera).
            is JsonObject -> (e["sec"] as? JsonPrimitive)?.contentOrNull
            else -> null
        }
    }

    fun parseTables(text: String): Map<String, List<Row>> {
        val root = Json.parseToJsonElement(text).jsonObject
        return root["tables"]?.jsonArray.orEmpty().associate { t ->
            val o = t.jsonObject
            val cols = o["columns"]?.jsonArray.orEmpty().mapIndexed { i, c -> c.jsonPrimitive.content to i }.toMap()
            val rows = o["rows"]?.jsonArray.orEmpty().map { r -> Row(cols, (r as? JsonArray).orEmpty()) }
            o["name"]!!.jsonPrimitive.content to rows.filterNot { it.b("isDemo") }
        }
    }

    private class Converter(val t: Map<String, List<Row>>, val fileBytes: (String) -> ByteArray?, val newPath: (String) -> String) {
        val records = mutableListOf<Rec>()
        val splitGroups = mutableListOf<SplitGroup>()
        val jobs = mutableListOf<Job>()
        val workShifts = mutableListOf<WorkShift>()
        val maintenance = mutableListOf<Maintenance>()
        val rules = mutableListOf<MerchantRule>()
        val held = mutableListOf<Movement>()
        val userCats = mutableListOf<UserCategory>()
        val shiftTypes = mutableListOf<ShiftType>()
        val prices = mutableListOf<PricePoint>()
        val docs = mutableListOf<DocItem>()
        val vaultDocs = mutableListOf<AndroidVaultDoc>()
        /** Precio por km de los trayectos (`DRIVE_SETTINGS`), en milésimas de euro. */
        var drivePrice: Long? = null
        val counts = linkedMapOf<String, Int>()
        fun rows(table: String) = t[table].orEmpty()
        fun count(label: String, n: Int) { if (n > 0) counts[label] = (counts[label] ?: 0) + n }
        fun rec(table: String, id: Long, kind: String, title: String, f: Rec.() -> Rec = { this }, created: Long = 0): Rec =
            Rec(id = "a-$table-$id", kind = kind, title = title.ifBlank { "Sin título" }, createdAt = created).f()

        fun run(appVersion: String): Result {
            // Notas con su color, carpeta, etiquetas y favorita (antes la carpeta y las etiquetas iban al final del texto).
            val notes = rows("notes").map { r ->
                Note("a-notes-${r.id}", r.s("title"), r.s("body"),
                    pinned = r.b("pinned"), createdAt = r.l("createdAt") ?: 0, updatedAt = r.l("updatedAt") ?: 0,
                    color = r.so("colorKey") ?: "sage", folder = r.s("folder").trim(), tags = tags(r.s("tags")), favorite = r.b("favorite"))
            }
            count("notas", notes.size)

            // Tareas del usuario (las que crean otros módulos para avisar, como caducidades, se generan solas en el iPhone).
            val tasks = rows("tasks").filter { it.so("ownerModule") == null }.map { r ->
                val dueAt = r.l("dueAt")
                // Título y notas tal cual (antes la primera línea de las notas se pegaba al título).
                TaskItem("a-tasks-${r.id}", r.s("title"),
                    due = dueAt?.let(::day), done = r.b("done"), createdAt = r.l("createdAt") ?: 0, doneAt = r.l("doneAt"),
                    // Campos nuevos (si la copia los trae): hora, prioridad, avisar e insistir (como mucho 10 veces en el iPhone).
                    time = if (dueAt != null && r.b("hasTime")) Time.hhmm(dueAt) else null,
                    priority = (r.l("priority") ?: 0).toInt().coerceIn(0, 2),
                    notes = r.s("notes").trim(),
                    remind = if (r.has("notify")) r.b("notify") else true,
                    nagMinutes = r.l("nagMinutes")?.toInt()?.takeIf { it > 0 },
                    nagMax = (r.l("nagMax") ?: 3).toInt().coerceIn(1, 10),
                    // Tarea o recordatorio, aviso por ubicación (el lugar se importa como «a-places-<id>») e insistencia en pausa.
                    reminder = r.s("kind") == "REMINDER",
                    placeId = r.l("placeId")?.let { "a-places-$it" }?.takeIf { id -> rows("places").any { "a-places-${it.id}" == id } },
                    placeLeave = r.s("placeTrigger") == "LEAVE",
                    nagPaused = r.b("nagPaused"))
            }
            count("tareas", tasks.size)

            // Avisos de cada cuenta atrás (tabla event_alerts): minutos, horas, días, semanas o meses antes.
            // Con la hora fija del día del aviso («1 día antes a las 09:00», `timeOfDayMinutes`) y el modo «Alarma».
            fun alertCode(r: Row): String? {
                val n = (r.l("amount") ?: return null).toInt().coerceAtLeast(0)
                val code = if (n == 0) "0" else when (r.s("unit")) { "MINUTES" -> "${n}min"; "HOURS" -> "${n}h"; "DAYS" -> "${n}d"; "WEEKS" -> "${n}w"; "MONTHS" -> "${n}m"; else -> null } ?: return null
                val tod = r.l("timeOfDayMinutes")?.toInt()?.takeIf { it in 0 until 24 * 60 }
                return Alerts.withTime(code, tod?.let { kotlinx.datetime.LocalTime(it / 60, it % 60) })
            }
            val enabledAlerts = rows("event_alerts").filter { r -> !r.has("enabled") || r.b("enabled") }.groupBy { it.l("eventId") ?: -1 }
            val alerts = enabledAlerts.mapValues { (_, l) -> l.mapNotNull(::alertCode).distinct() }
            val alarmAlerts = enabledAlerts.mapValues { (_, l) -> l.filter { it.s("mode") == "ALARM" }.mapNotNull(::alertCode).map(Alerts::base).distinct() }
            // Fotos de las cuentas atrás (`files/photos/…` en la copia de Android).
            val photoBytes = mutableListOf<Pair<String, ByteArray>>()
            // Historial de ciclos (tabla event_cycles, hueco 22): ordenado por la fecha del ciclo (`targetAt`), no por `cycleIndex`,
            // que Android reinicia al cambiar la regla. Uno por día.
            val cyclesOf = rows("event_cycles").filter { it.l("eventId") != null && it.l("targetAt") != null }.groupBy { it.l("eventId")!! }
                .mapValues { (_, l) ->
                    l.sortedBy { it.l("targetAt") }.map { c -> CycleLog(day(c.l("targetAt")!!), c.l("closedAt") ?: 0, c.so("reason") ?: CycleReason.AUTO) }
                        .let { CycleImportFix.merge(emptyList(), it) }
                }
            count("ciclos de cuentas atrás", cyclesOf.values.sumOf { it.size })
            val events = rows("events").map { r ->
                // anchorLocal: fecha y hora local original (la serie se cuenta desde ahí); si falta, la del objetivo.
                val anchor = r.so("anchorLocal")?.let { runCatching { kotlinx.datetime.LocalDateTime.parse(it) }.getOrNull() }
                val target = anchor ?: Time.local(r.l("targetAt") ?: 0)
                val time = if (r.has("anchorLocal") && (target.hour != 0 || target.minute != 0)) HourMin.text(target.time) else null
                val repeat = r.so("recurrenceType")?.takeIf { it in Repeat.all } ?: Repeat.NONE
                CountdownEvent("a-events-${r.id}", r.s("title"), start = day(r.l("startAt") ?: r.l("createdAt") ?: 0), date = target.date.toString(),
                    time = time, icon = r.so("iconKey") ?: "event", color = r.so("colorKey") ?: "sage", pinned = r.b("pinned"),
                    repeat = repeat, every = (r.l("recurrenceInterval") ?: 1).toInt().coerceIn(1, 999),
                    // «Avisos activos» apagado en Android: la lista se conserva y queda apagada (antes se perdía).
                    alerts = alerts[r.id] ?: if ("event_alerts" in t) emptyList() else null,
                    alertsOn = !(r.has("alarmsEnabled") && !r.b("alarmsEnabled")),
                    alarmAlerts = alarmAlerts[r.id].orEmpty(),
                    cycles = cyclesOf[r.id].orEmpty(),
                    note = r.s("description"), category = r.s("category").trim(),
                    photo = r.so("photoPath")?.let { rel ->
                        val bytes = fileBytes(rel) ?: return@let null
                        val path = newPath("event-${r.id}.${rel.substringAfterLast('.', "jpg").lowercase()}")
                        photoBytes += path to bytes
                        path
                    }.orEmpty())
            }
            count("cuentas atrás", events.size)

            val catName = rows("fin_categories").associate { it.s("key") to it.s("name") }
            // Todos los movimientos: los que cuentan van a Finanzas (con su tipo, estado, moneda y tarjeta); las transferencias
            // propias, los anulados y los posibles duplicados se guardan aparte («No cuentan»), para revisarlos sin que sumen.
            fun movement(r: Row): Movement {
                val type = r.s("type")
                val income = type == "INCOME" || type == "REFUND"
                return Movement("a-fin_transactions-${r.id}", kotlin.math.abs(r.l("amountCents") ?: 0), income,
                    category = catName[r.s("categoryKey")] ?: if (type == "TRANSFER") "Transferencias propias" else "Otros",
                    note = listOf(r.s("merchant"), r.s("note")).filter { it.isNotBlank() }.joinToString(" · "),
                    date = day(r.l("occurredAt") ?: 0), createdAt = r.l("createdAt") ?: 0, merchant = r.s("merchant"),
                    kind = when (type) { "REFUND" -> MoveKind.REFUND; "TRANSFER" -> MoveKind.TRANSFER; else -> "" },
                    status = when (r.s("status")) { "PENDING" -> MoveKind.PENDING; "REVIEW" -> MoveKind.REVIEW; "CANCELLED" -> MoveKind.CANCELLED; "DUPLICATE" -> MoveKind.DUPLICATE; else -> "" },
                    currency = r.s("currency").takeIf { it.isNotBlank() && it != "EUR" }.orEmpty(), card = r.s("cardLast4").filter(Char::isDigit).takeLast(4))
            }
            val allMoves = rows("fin_transactions").map(::movement)
            val movements = allMoves.filter { MoveKind.counts(it) }
            held += allMoves.filterNot { MoveKind.counts(it) }
            count("movimientos", movements.size); count("movimientos que no cuentan", held.size)
            userCats += rows("fin_categories").filter { r -> r.has("builtin") && !r.b("builtin") && r.s("name").isNotBlank() && !r.b("archived") }
                .map { UserCategory(it.s("name").trim(), it.b("income")) }

            val shopping = rows("shopping_items").filterNot { it.b("archived") }.map { r ->
                ShoppingItem("a-shopping_items-${r.id}", r.s("name"), r.s("quantity"), done = r.b("purchased"), aisle = AISLES[r.s("category")].orEmpty(), doneAt = r.l("purchasedAt"),
                    note = r.s("note"))
            }
            count("productos de la compra", shopping.size)
            // Revisión de compras (8-dic): lo comprado (también lo ya retirado de la lista, que antes se perdía) pasa al historial
            // con sus fechas, para sugerirlo al escribir y en «Quizá necesites», como hace Android.
            val shopHistory = rows("shopping_items").filter { it.b("purchased") && it.l("purchasedAt") != null && it.s("name").isNotBlank() }
                .groupBy { Norm.text(it.s("name")) }.map { (_, l) ->
                    val last = l.maxBy { it.l("purchasedAt")!! }
                    val dates = l.map { day(it.l("purchasedAt")!!) }.distinct().sorted().takeLast(Shop.MAX_DATES)
                    ShopHist(last.s("name").trim(), AISLES[last.s("category")].orEmpty(), l.size, last.l("purchasedAt")!!, dates)
                }
            count("productos en el historial de la compra", shopHistory.size)

            // Los lugares llegan sin avisos activados: se activan en el iPhone si se quieren.
            val places = rows("places").map { r ->
                Place("a-places-${r.id}", r.s("name"), r.d("latitude") ?: 0.0, r.d("longitude") ?: 0.0, (r.l("radiusMeters") ?: 150).toInt(),
                    onArrive = false, onLeave = false, enabled = false,
                    // Revisión del garaje (8-dic): el tipo (casa, trabajo, tienda) se perdía; la casa sirve para buscar «Desde casa».
                    kind = r.s("kind").takeIf { k -> Places.kinds.any { it.first == k } }.orEmpty())
            }
            count("lugares", places.size)

            // Gasolineras y puntos de recarga favoritos (`mob_favorites`): con el id del Ministerio o de OpenStreetMap, como en el iPhone.
            val favs = rows("mob_favorites").mapNotNull { r ->
                val kind = when (r.s("kind")) { "FUEL" -> MobilityFavs.fuel; "EV", "CHARGER" -> MobilityFavs.ev; else -> return@mapNotNull null }
                val lat = r.d("latitude") ?: return@mapNotNull null; val lon = r.d("longitude") ?: return@mapNotNull null
                r.so("externalId")?.let { MobilityFav(kind, it, r.s("name").ifBlank { "Favorito" }, r.s("address"), lat, lon, r.l("createdAt") ?: 0) }
            }.distinctBy { it.kind to it.id }
            count("gasolineras y recargas favoritas", favs.size)

            val qr = rows("qr_history").map { r ->
                QrItem("a-qr_history-${r.id}", r.s("raw"), if (r.s("source") == "GENERATED" || r.s("source") == "CREATED") "creado" else "leído",
                    r.l("createdAt") ?: 0, r.b("favorite"),
                    // Revisión de Herramientas (8-dic): antes se perdían el nombre puesto y el formato (EAN-13…).
                    label = r.s("label"), format = r.s("format").takeIf { it != "QR" }.orEmpty())
            }
            count("códigos QR", qr.size)

            val timers = rows("tool_timers").map { r ->
                val secs = (r.l("durationSec") ?: 0).toInt().coerceAtLeast(1)
                // Revisión de Herramientas (8-dic): los pomodoros llegan con su plan (antes salían como temporizador
                // de la duración simple). Todos llegan parados y al principio, como tras «Reiniciar».
                val work = (r.l("workMin") ?: 25).toInt(); val brk = (r.l("breakMin") ?: 5).toInt()
                val long = (r.l("longBreakMin") ?: 15).toInt(); val rounds = (r.l("rounds") ?: 4).toInt()
                if (r.s("kind") == "POMODORO" && Pomodoro.valid(work, brk, long, rounds))
                    TimerItem("a-tool_timers-${r.id}", r.s("label").ifBlank { "Pomodoro" }, work * 60, kind = "pomodoro",
                        workMin = work, breakMin = brk, longBreakMin = long, rounds = rounds)
                else TimerItem("a-tool_timers-${r.id}", r.s("label").ifBlank { "Temporizador" }, secs)
            }
            count("temporizadores", timers.size)

            val (clock, weekly) = lifeRecords()
            agenda(); finance(catName); work(); garage(); home(); family(); health(); documents(); inbox(); cycle()

            val files = storedFiles()
            count("archivos", files.first.size)
            return Result(
                AppData(notes = notes, tasks = tasks, movements = movements, events = events, shopping = shopping, shopHistory = shopHistory, records = records,
                    clock = clock, weeklyHours = weekly ?: 40.0, timers = timers, qr = qr, files = files.first, places = places,
                    splitGroups = splitGroups, jobs = jobs, workShifts = workShifts, maintenance = maintenance, merchantRules = rules,
                    heldMovements = held, userCategories = userCats.distinctBy { it.mergeKey() }, shiftTypes = shiftTypes, prices = prices,
                    docs = docs, mobilityFavs = favs, drivePriceMilli = drivePrice),
                files.second + photoBytes, counts, appVersion,
            ).also { it.vaultDocs = vaultDocs.toList() }
        }

        // ---- life_records (registros personales de Android) ----
        fun lifeRecords(): Pair<List<ClockEntry>, Double?> {
            val all = rows("life_records")
            val logs = rows("life_record_logs").groupBy { it.l("recordId") }
            fun hist(r: Row) = logs[r.id].orEmpty().map { it.s("date") }.filter { it.isNotBlank() }.distinct().sorted()
            val children = all.filter { it.l("parentId") != null }.groupBy { it.l("parentId") }
            fun kids(r: Row, kind: String) = children[r.id].orEmpty().filter { it.s("kind") == kind }
            val clock = mutableListOf<ClockEntry>()
            var weekly: Double? = null
            var n = 0
            for (r in all.filter { it.l("parentId") == null }) {
                val c = r.l("createdAt") ?: 0
                val amount = r.l("amountCents")
                val made: Rec? = when (r.s("kind")) {
                    "LENT" -> rec("life_records", r.id, "lent", r.s("title"), { copy(person = r.s("person"), date = r.so("date"), endDate = r.so("endDate"), note = r.s("note"), done = r.b("done"), doneAt = r.so("doneAt")) }, c)
                    "STORED" -> rec("life_records", r.id, "stored", r.s("title"), { copy(place = r.s("place"), tags = tags(r.s("tags")), note = r.s("note")) }, c)
                    "PLANT" -> rec("life_records", r.id, "plant", r.s("title"), { copy(place = r.s("place"), everyDays = r.l("everyDays")?.toInt(), date = r.so("date") ?: hist(r).lastOrNull(), note = r.s("note"), history = hist(r)) }, c)
                    "PET" -> rec("life_records", r.id, "pet", r.s("title"), {
                        // Citas (vacuna, veterinario, desparasitación…) a su lista, con su aviso y si ya se hicieron.
                        PetEvents.withList(copy(status = r.s("status"), date = r.so("date"), person = r.s("person"), note = r.s("note")),
                            kids(r, "PET_EVENT").sortedBy { it.s("date") }.map { e ->
                                PetEvent("a${e.id}", mapOf("VACCINE" to "Vacuna", "VET" to "Veterinario", "DEWORM" to "Desparasitación")[e.s("status")] ?: "Otro",
                                    e.s("title").ifBlank { "Cita" }, e.so("date"), e.b("done"), !e.has("notify") || e.b("notify"), e.s("note"))
                            })
                    }, c)
                    "GIFT_PERSON" -> {
                        for (g in kids(r, "GIFT_IDEA")) {
                            records += rec("life_records", g.id, "gift", g.s("title"), { copy(person = r.s("title"), status = if (g.b("done")) "Comprado" else "Idea", amountCents = g.l("amountCents"), note = g.s("note")) }, g.l("createdAt") ?: 0)
                            n++
                        }
                        rec("life_records", r.id, "person", r.s("title"), { copy(status = if (r.so("date") != null) "Cumpleaños" else "Otro", date = r.so("date"), note = r.s("note")) }, c)
                    }
                    "DEBT" -> rec("life_records", r.id, "debt", r.s("title"), { copy(person = r.s("person"), status = if (r.s("direction") == "I_OWE") "Le debo" else "Me debe", amountCents = amount, date = r.so("date"), endDate = r.so("endDate"), note = r.s("note"), done = r.b("done"), doneAt = r.so("doneAt")) }, c)
                    // Repartos: a Gastos compartidos, con quién pagó y entre quiénes (para calcular quién paga a quién).
                    "SPLIT_GROUP" -> {
                        val exp = kids(r, "SPLIT_EXPENSE").sortedBy { it.s("date") }
                        val people = (tags(r.s("tags")) + exp.mapNotNull { it.so("person") } + exp.flatMap { tags(it.s("tags")) }).distinct()
                        splitGroups += SplitGroup("a-life_records-${r.id}", r.s("title").ifBlank { "Grupo" }, people,
                            exp.filter { (it.l("amountCents") ?: 0) > 0 }.map { e ->
                                SplitExpense("a-life_records-${e.id}", e.so("date") ?: day(e.l("createdAt") ?: c), e.s("title").ifBlank { "Gasto" }, e.l("amountCents")!!,
                                    e.so("person") ?: people.firstOrNull().orEmpty(), tags(e.s("tags")))
                            }, c)
                        count("grupos de gastos compartidos", 1)
                        null
                    }
                    "TRIP" -> rec("life_records", r.id, "trip", r.s("title"), {
                        // Equipaje con sus casillas e itinerario por día y hora, como en Android.
                        val base = copy(date = r.so("date"), endDate = r.so("endDate"), amountCents = amount, place = r.s("place"), note = r.s("note"))
                        TripPlan.withStops(TripPlan.withPack(base, kids(r, "PACK_ITEM").filter { it.s("title").isNotBlank() }.map { p -> PackItem(p.s("title"), p.b("done")) }),
                            kids(r, "ITINERARY").sortedBy { it.s("date") + it.s("unit") }.map { i ->
                                TripStop("a${i.id}", i.so("date"), TripPlan.parseTime(i.s("unit"))?.let { HourMin.text(it) }.orEmpty(), i.s("title").ifBlank { "Parada" }, i.s("place"), i.s("note"))
                            })
                    }, c)
                    "JOURNAL" -> rec("life_records", r.id, "journal", r.s("title"), { copy(date = r.so("date") ?: day(c), status = r.s("status"), note = r.s("note"), tags = tags(r.s("tags"))) }, c)
                    "HABIT" -> rec("life_records", r.id, "habit", r.s("title"), { copy(note = r.s("note"), history = hist(r)) }, c)
                    "GOAL" -> rec("life_records", r.id, "goal", r.s("title"), { copy(number = r.l("progress")?.toDouble(), target = r.l("target")?.toDouble(), unit = r.s("unit"), date = r.so("date"), note = r.s("note"), done = r.b("done")) }, c)
                    "PANTRY" -> rec("life_records", r.id, "pantry", r.s("title"), {
                        copy(status = mapOf("FRIDGE" to "Nevera", "FREEZER" to "Congelador", "PANTRY" to "Despensa")[r.s("status")] ?: "Despensa",
                            number = r.l("progress")?.toDouble(), unit = r.s("unit"), endDate = r.so("date"), done = r.b("done"), doneAt = r.so("doneAt").takeIf { r.b("done") },
                            // Gastado o tirado: lo dice el último apunte de su historial (sin apunte, gastado, como Android).
                            extra = if (!r.b("done")) emptyMap() else mapOf(PantryEnd.KEY to (logs[r.id].orEmpty().filter { it.s("note") == PantryEnd.USED || it.s("note") == PantryEnd.WASTED }
                                .maxByOrNull { it.s("date") + it.l("createdAt").toString().padStart(15, '0') }?.s("note") ?: PantryEnd.USED)))
                    }, c)
                    "WISH" -> rec("life_records", r.id, "wish", r.s("title"), { copy(place = r.s("note"), amountCents = amount, target = r.l("target")?.let { it / 100.0 }, done = r.b("done")) }, c)
                    "EMERGENCY" -> rec("life_records", r.id, "emergency", r.s("title"), {
                        copy(status = mapOf("BLOOD" to "Grupo sanguíneo", "ALLERGY" to "Alergia", "CONDITION" to "Enfermedad", "MEDICATION" to "Medicación",
                            "CONTACT" to "Contacto de emergencia", "DOCTOR" to "Médico", "OTHER" to "Otros datos")[r.s("status")] ?: "Seguro médico",
                            place = r.s("place"), person = r.s("person"), note = r.s("note"))
                    }, c)
                    "RECIPE" -> rec("life_records", r.id, "recipe", r.s("title"), { copy(number = r.l("progress")?.toDouble(), target = r.l("target")?.toDouble(), place = r.s("place"), note = r.s("note"), tags = tags(r.s("tags"))) }, c)
                    "MEAL" -> rec("life_records", r.id, "meal", r.s("title"), { copy(date = r.so("date"), status = if (r.s("status") == "DINNER") "Cena" else "Comida") }, c)
                    "SUPPLY" -> {
                        // Gas en kWh o en m³, como `SupplyType` de Android (GAS_M3, y lo que no se reconozca, en m³ como antes).
                        val type = mapOf("POWER" to "Luz", "WATER" to "Agua", "GAS_KWH" to "Gas (kWh)")[r.s("status")] ?: "Gas"
                        val price = r.l("target")?.let { it / 1_000_000.0 }
                        val readings = kids(r, "SUPPLY_READING").sortedBy { it.s("date") }
                        for (x in readings) {
                            records += rec("life_records", x.id, "supply", r.s("title").ifBlank { type }, { copy(status = type, date = x.so("date"), number = x.l("progress")?.let { it / 1000.0 }, target = price, amountCents = amount, note = lines(x.s("note"), listOfNotNull(r.so("person"))),
                                extra = if (x.s("status") == "METER_CHANGED") mapOf(MeterChange.KEY to "Sí") else emptyMap()) }, x.l("createdAt") ?: 0)
                            n++
                        }
                        if (readings.isEmpty()) rec("life_records", r.id, "supply", r.s("title").ifBlank { type }, { copy(status = type, target = price, amountCents = amount, note = lines(r.s("note"), listOfNotNull(r.so("person")))) }, c) else null
                    }
                    "CLOCK_ENTRY" -> {
                        val start = r.l("target")
                        if (start != null) {
                            val pauses = kids(r, "CLOCK_PAUSE").sumOf { p -> val a = p.l("target"); val b = p.l("progress"); if (a != null && b != null) (b - a) / 60_000 else 0 }
                            clock += ClockEntry("a-life_records-${r.id}", start, r.l("progress"), pauses.toInt(), r.s("note"))
                        }
                        null
                    }
                    "CLOCK_SETTINGS" -> { r.l("target")?.let { weekly = it / 60.0 }; null }
                    // Revisión del garaje (8-dic): como `Parking.toRecord()` de Android (hora en «target», fin del parquímetro en
                    // «progress», aviso en «everyDays» y dirección, precisión y foto en «unit» como clave=valor). Antes la nota iba a
                    // «Planta y plaza» y el texto clave=valor a la nota.
                    "PARKING" -> {
                        val kv = AndroidKeyValues.decode(r.s("unit"))
                        val at = r.l("target") ?: c
                        rec("life_records", r.id, "parking", kv["addr"]?.takeIf { it.isNotBlank() } ?: "Aparcado a las ${Time.hhmm(at)}", {
                            val ll = r.s("place").split(',').mapNotNull { it.trim().toDoubleOrNull() }
                            val meter = r.l("progress")
                            copy(date = r.so("date") ?: day(at), endDate = meter?.let(::day), note = r.s("note"), done = r.b("done"), doneAt = r.so("doneAt"),
                                lat = ll.getOrNull(0), lon = ll.getOrNull(1),
                                extra = listOfNotNull(
                                    meter?.let { ParkingMeter.KEY_END to it.toString() }, meter?.let { ParkingMeter.KEY_WARN to (r.l("everyDays") ?: 10).toString() },
                                    kv["acc"]?.let { "accuracy" to it }, if (r.s("status") == "BLUETOOTH") "source" to "bluetooth" else null,
                                    kv["addr"]?.takeIf { it.isNotBlank() }?.let { ParkingAddress.KEY to it },
                                ).toMap())
                        }, at)
                    }
                    // Como `DriveEntry.toRecord()` de Android: salida y llegada en ms («target», «progress»), tipo WORK/PERSONAL y los
                    // metros, el cuentakilómetros, el vehículo y cómo se detectó en «unit». Antes los km salían de la hora de llegada.
                    "DRIVE" -> {
                        val kv = AndroidKeyValues.decode(r.s("unit"))
                        val start = r.l("target")
                        val end = r.l("progress")
                        // También los archivados (ahora se traen marcados): el trayecto conserva su vehículo.
                        val veh = kv["veh"]?.toLongOrNull()?.takeIf { id -> rows("vehicles").any { it.id == id } }
                        rec("life_records", r.id, "drive", r.s("title").ifBlank { "Trayecto" }.let { if (it == "Trayecto" && start != null) "Trayecto de las ${Time.hhmm(start)}" else it }, {
                            copy(date = r.so("date") ?: start?.let(::day), number = kv["m"]?.toLongOrNull()?.let { it / 1000.0 },
                                status = if (r.s("status") == "WORK") "Laboral" else "Personal", person = r.s("person"), note = r.s("note"),
                                extra = listOfNotNull(
                                    start?.let { "start" to Time.hhmm(it) }, end?.let { "end" to Time.hhmm(it) },
                                    start?.takeIf { end != null && end > it }?.let { MotionTrips.KEY_START to it.toString() }, end?.takeIf { start != null && it > start }?.let { MotionTrips.KEY_END to it.toString() },
                                    kv["src"]?.let { "src" to it }, kv["odo0"]?.toLongOrNull()?.let { DriveKm.KEY_ODO_START to Trips.fmtMeters(it) },
                                    kv["odo1"]?.toLongOrNull()?.let { DriveKm.KEY_ODO_END to Trips.fmtMeters(it) }, veh?.let { "vehicle" to "a-vehicles-$it" },
                                    if (kv["auto"] == "1") "auto" to "1" else null,
                                ).toMap())
                        }, c)
                    }
                    "DRIVE_SETTINGS" -> { r.l("target")?.takeIf { it in 1..Trips.MAX_PRICE_MILLI }?.let { drivePrice = it }; null }
                    "PET_EVENT", "GIFT_IDEA", "PACK_ITEM", "ITINERARY", "SUPPLY_READING", "SPLIT_EXPENSE", "CLOCK_PAUSE" -> null
                    // Tipos que el iPhone no conoce: a la bandeja, para no perder nada.
                    else -> rec("life_records", r.id, "inbox", r.s("title"), { copy(note = lines(r.s("note"), listOfNotNull(r.so("place"), r.so("person"), r.so("date")))) }, c)
                }
                if (made != null) { records += made; n++ }
            }
            count("registros", n)
            count("fichajes", clock.size)
            return clock to weekly
        }

        // ---- Agenda: última vez, gestiones y rutinas ----
        fun agenda() {
            val ltLogs = rows("last_time_logs").groupBy { it.l("itemId") }
            val lt = rows("last_time_items").filterNot { it.b("archived") }.map { r ->
                val h = ltLogs[r.id].orEmpty().map { it.s("date") }.filter { it.isNotBlank() }.distinct().sorted()
                rec("last_time_items", r.id, "lasttime", r.s("title"), {
                    // «Cada 3 meses» o «cada año» se guardan tal cual (número y unidad); días y semanas, en días (son exactos).
                    val cal = calendarEvery(r.so("every"))
                    copy(date = r.so("lastDone") ?: h.lastOrNull(), everyDays = cal?.first ?: everyDays(r.so("every")), note = r.s("note"), history = h,
                        extra = cal?.let { mapOf(LastTimeEvery.UNIT to it.second) } ?: emptyMap())
                }, r.l("createdAt") ?: 0)
            }
            val erLogs = rows("errand_logs").groupBy { it.l("errandId") }
            val er = rows("errands").map { r ->
                val st = r.s("status")
                rec("errands", r.id, "errand", r.s("title"), {
                    copy(status = mapOf("PENDING" to "Pendiente", "PREPARING" to "Pendiente", "SUBMITTED" to "Presentada", "IN_PROGRESS" to "En trámite", "WAITING" to "Esperando respuesta", "RESOLVED" to "Resuelta", "CANCELLED" to "Cancelada")[st] ?: "Pendiente",
                        extra = listOfNotNull(
                            mapOf("HIGH" to "Alta", "LOW" to "Baja")[r.s("priority")]?.let { ErrandCalc.PRIORITY to it },
                            r.so("waitingSince")?.let { ErrandCalc.SENT to it },
                            r.l("responseDays")?.takeIf { it > 0 }?.let { ErrandCalc.RESPONSE_DAYS to it.toString() },
                        ).toMap(),
                        date = r.so("deadline") ?: r.so("nextActionDate"), person = r.s("contact"), place = listOf(r.s("organism"), r.s("fileNumber")).filter { it.isNotBlank() }.joinToString(" · "),
                        note = listOf(r.s("nextAction"), r.s("note")).filter { it.isNotBlank() }.joinToString("\n"),
                        // Historial con su fecha, como `errand_logs` (antes iba al final de la nota).
                        entries = erLogs[r.id].orEmpty().sortedBy { it.l("at") }.filter { it.s("text").isNotBlank() }.map { RecEntry(day(it.l("at") ?: 0), note = it.s("text")) },
                        done = st == "RESOLVED" || st == "CANCELLED")
                }, r.l("createdAt") ?: 0)
            }
            val steps = rows("routine_steps").groupBy { it.l("routineId") }
            val runs = rows("routine_runs").groupBy { it.l("routineId") }
            val rt = rows("routines").filter { it.b("active") || !t.containsKey("routines") }.map { r ->
                val ordered = steps[r.id].orEmpty().sortedBy { it.l("sortOrder") }
                // Días que se dejaron a medias: los pasos hechos (por su texto, en el orden de la rutina), como `routine_runs.doneSteps`.
                val partial = runs[r.id].orEmpty().filter { it.l("completedAt") == null && Days.parse(it.so("date")) != null }.mapNotNull { run ->
                    val ids = run.s("doneSteps").split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()
                    ordered.filter { it.id in ids }.map { it.s("title").trim() }.filter { it.isNotEmpty() }.takeIf { it.isNotEmpty() }?.let { StepDay(run.s("date"), it) }
                }.distinctBy { it.date }.sortedBy { it.date }
                rec("routines", r.id, "routine", r.s("name"), {
                    copy(status = mapOf("MORNING" to "Mañana", "NIGHT" to "Noche", "WORK" to "Trabajo", "CLEANING" to "Limpieza", "STUDY" to "Estudio", "SPORT" to "Deporte")[r.s("kind")] ?: "Otra",
                        note = ordered.joinToString("\n") { it.s("title") },
                        // Días (máscara L..D) y hora del aviso; los días que no tienen opción en el iPhone quedan en «Todos los días».
                        extra = listOfNotNull(
                            mapOf(0b0011111L to "De lunes a viernes", 0b1100000L to "Fines de semana", 0b0010101L to "Lunes, miércoles y viernes", 0b0001010L to "Martes y jueves")[r.l("days")]?.let { RoutineDays.DAYS to it },
                            r.l("minute")?.takeIf { r.b("notify") || !r.has("notify") }?.let { RoutineDays.TIME to HourMin.ofMinutes(it.toInt()) },
                            mapOf(5L to "Cada 5 min", 15L to "Cada 15 min", 60L to "Cada hora")[r.l("persistMinutes")]?.let { RoutineSteps.NAG to it },
                            partial.takeIf { it.isNotEmpty() }?.let { RoutineSteps.LOG to ExtraJson.write(it, StepDay.serializer()) },
                        ).toMap(),
                        history = runs[r.id].orEmpty().filter { it.l("completedAt") != null }.map { it.s("date") }.distinct().sorted())
                }, r.l("createdAt") ?: 0)
            }
            records += lt + er + rt
            count("actividades de «última vez»", lt.size); count("gestiones", er.size); count("rutinas", rt.size)
        }

        // ---- Finanzas: suscripciones, préstamos y presupuestos ----
        fun finance(catName: Map<String, String>) {
            val prices = rows("fin_subscription_prices").groupBy { it.l("subscriptionId") }
            // Todas las suscripciones: las canceladas llegan como terminadas (antes se perdían) para que cuente lo pagado.
            val subs = rows("fin_subscriptions").map { r ->
                val st = r.s("status")
                rec("fin_subscriptions", r.id, "subscription", r.s("name"), {
                    copy(amountCents = r.l("amountCents"), status = when (r.s("period")) { "YEARLY", "ANNUAL" -> "Año"; "WEEKLY" -> "Semana"; "QUARTERLY" -> "Trimestre"; else -> "Mes" }, date = r.so("nextCharge"),
                        // «En pausa» ya es un estado propio (`SubMath.PAUSED`), no una nota.
                        note = lines(r.s("note"), listOfNotNull(r.so("currency")?.takeIf { it != "EUR" }?.let { "Moneda: $it" })),
                        done = st == "CANCELLED" || st == "ENDED",
                        // Historial de precios: desde qué día rige cada uno.
                        entries = prices[r.id].orEmpty().sortedBy { it.s("since") }.mapNotNull { p -> p.l("amountCents")?.let { RecEntry(p.s("since"), it, note = Subs.PRICE) } },
                        extra = listOfNotNull(
                            r.so("trialEnds")?.let { SubMath.TRIAL to it },
                            if (st == "PAUSED") SubMath.PAUSED to "1" else null,
                            r.so("startedOn")?.let { SubMath.SINCE to it },
                            r.so("categoryKey")?.let { catName[it] }?.takeIf { it.isNotBlank() && it != "Suscripciones" }?.let { SubMath.CATEGORY to it },
                            when { !r.has("remindDaysBefore") -> null; r.l("remindDaysBefore") == null -> SubMath.REMIND to "Sin aviso"; r.l("remindDaysBefore") == 0L -> SubMath.REMIND to "El día del cobro"; else -> SubMath.REMIND to "2 días antes" },
                        ).toMap())
                }, r.l("createdAt") ?: 0)
            }
            val events = rows("fin_loan_events").groupBy { it.l("loanId") }
            // Préstamos e hipotecas con su cuadro de amortización y todos sus eventos (amortizaciones, cambios de tipo, comisiones y
            // capital comunicado por el banco), como `LoanMath.schedule` de Android. Los ya cerrados llegan como terminados.
            val loans = rows("fin_loans").map { r ->
                rec("fin_loans", r.id, "loan", r.s("name"), {
                    copy(person = r.s("lender"), status = if (r.s("kind") == "MORTGAGE") "Hipoteca" else "Préstamo", amountCents = r.l("principalCents"), date = r.so("firstPayment"),
                        number = r.l("ratePpm")?.let { it / 10_000.0 }, target = r.l("termMonths")?.toDouble(), done = r.has("active") && !r.b("active"),
                        entries = events[r.id].orEmpty().sortedBy { it.s("date") }.mapNotNull { e ->
                            val c = e.l("amountCents")
                            when (e.s("kind")) {
                                "EXTRA_PAYMENT" -> c?.takeIf { it > 0 }?.let { RecEntry(e.s("date"), it, note = if (e.s("strategy") == "REDUCE_PAYMENT") LoanEvents.EXTRA_PAYMENT else LoanEvents.EXTRA) }
                                "RATE_CHANGE" -> e.l("newRatePpm")?.let { RecEntry(e.s("date"), number = it / 10_000.0, note = LoanEvents.RATE) }
                                "FEE" -> c?.takeIf { it > 0 }?.let { RecEntry(e.s("date"), it, note = LoanEvents.FEE) }
                                "BALANCE_CHECK" -> c?.let { RecEntry(e.s("date"), it, note = LoanEvents.CHECK) }
                                else -> null
                            }
                        },
                        note = lines(r.s("note"), listOfNotNull(r.l("openingFeeCents")?.takeIf { it > 0 }?.let { "Comisión de apertura ${Format.money(it)}" })),
                        extra = listOfNotNull(mapOf("FIXED" to "Fijo", "VARIABLE" to "Variable", "MIXED" to "Mixto")[r.s("rateType")]?.let { LoanEvents.RATE_TYPE to it }).toMap())
                }, r.l("createdAt") ?: 0)
            }
            rules += rows("fin_merchant_rules").filter { it.s("merchantKey").isNotBlank() }.map { MerchantRule(Merchant.key(it.s("merchantKey")).ifBlank { it.s("merchantKey") }, catName[it.s("categoryKey")] ?: "Otros") }
            // Presupuestos por categoría y el global (sin categoría = todo el gasto), con sus umbrales de aviso.
            val budgets = rows("fin_budgets").filter { it.b("active") || !it.has("active") }.map { r ->
                rec("fin_budgets", r.id, "budget", r.so("categoryKey")?.let { catName[it] ?: it } ?: Budgets.ALL, {
                    copy(amountCents = r.l("limitCents"), extra = listOfNotNull(r.so("thresholds")?.let { BudgetThresholds.KEY to BudgetThresholds.parse(it).joinToString(",") }).toMap())
                }, r.l("createdAt") ?: 0)
            }
            // Tiques con líneas: al historial de precios (comparador), enlazados a su movimiento si lo tienen.
            val items = rows("fin_receipt_items").groupBy { it.l("receiptId") }
            var receipts = 0
            for (r in rows("fin_receipts")) {
                val lines = items[r.id].orEmpty().mapNotNull { i ->
                    val total = i.l("totalCents") ?: return@mapNotNull null
                    ReceiptLine(i.s("name"), i.l("quantityMilli") ?: 1000, when (i.s("unit")) { "KG" -> QtyUnit.KG; "L" -> QtyUnit.L; else -> QtyUnit.UNIT }, i.l("unitPriceCents"), total, i.l("discountCents") ?: 0)
                }
                if (lines.isEmpty()) continue
                val link = r.l("transactionId")?.let { "a-fin_transactions-$it" } ?: "a-fin_receipts-${r.id}"
                this.prices += PriceHistory.points(lines, r.s("merchant").ifBlank { "Sin comercio" }, day(r.l("occurredAt") ?: r.l("createdAt") ?: 0), link)
                receipts++
            }
            records += subs + loans + budgets
            count("suscripciones", subs.size); count("préstamos", loans.size); count("presupuestos", budgets.size); count("tiques con precios", receipts)
        }

        // ---- Trabajo: días y turnos, horas extra, nóminas y ausencias ----
        fun work() {
            val types = rows("work_shift_types").associateBy { it.id }
            // Empleos con sus tarifas (las pone la persona; si faltan, no se estima).
            for (j in rows("work_jobs")) {
                jobs += Job("a-work_jobs-${j.id}", listOf(j.s("company"), j.s("position")).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Trabajo" },
                    weeklyHours = (j.l("weeklyMinutes") ?: 2400) / 60.0,
                    rates = listOf(WorkRate("Normal", j.l("hourlyRateCents")), WorkRate("Extra", j.l("overtimeRateCents")), WorkRate("Nocturna", j.l("nightRateCents")), WorkRate("Festiva", j.l("holidayRateCents"))),
                    active = j.b("active") || j.l("active") == null, createdAt = j.l("createdAt") ?: 0,
                    extraPayMonths = WorkMore.parseMonths(j.s("extraPayMonths")))
            }
            // Turnos tipo de cada empleo (para aplicarlos a varios días).
            for (s in rows("work_shift_types")) {
                val start = s.l("startMinute") ?: continue
                val end = s.l("endMinute") ?: continue
                shiftTypes += ShiftType("a-work_shift_types-${s.id}", "a-work_jobs-${s.l("jobId") ?: 0}", s.s("name").ifBlank { "Turno" }, start.toInt(), end.toInt(),
                    (s.l("breakMinutes") ?: 0).toInt(), s.so("colorKey") ?: "sage")
            }
            fun jobOf(id: Long?): String {
                if (id == null) return jobs.firstOrNull()?.id ?: "a-work_jobs-0".also { jobs += Job(it, "Trabajo") }
                val key = "a-work_jobs-$id"
                if (jobs.none { it.id == key }) jobs += Job(key, "Trabajo")
                return key
            }
            for (r in rows("work_days")) {
                val type = r.l("shiftTypeId")?.let { types[it] }
                val kind = when (r.s("kind")) { "OFF" -> "Libre"; "VACATION" -> "Vacaciones"; "HOLIDAY" -> "Festivo"; "ABSENCE" -> "Ausencia"; else -> WorkCalc.WORK }
                val work = kind == WorkCalc.WORK
                workShifts += WorkShift("a-work_days-${r.id}", jobOf(r.l("jobId")), r.s("date"), kind,
                    start = if (work) (r.l("startMinute") ?: type?.l("startMinute"))?.toInt() else null, end = if (work) (r.l("endMinute") ?: type?.l("endMinute"))?.toInt() else null,
                    breakMin = if (work) (r.l("breakMinutes")?.takeIf { it > 0 } ?: type?.l("breakMinutes") ?: 0).toInt() else 0,
                    rate = if (!work) "" else if (r.s("kind") == "HOLIDAY_WORKED") "Festiva" else "Normal",
                    note = lines(r.s("note"), listOfNotNull(type?.so("name")?.let { "Turno: $it" })),
                    typeId = type?.let { "a-work_shift_types-${it.id}" }.orEmpty())
            }
            // Horas extra con su tipo, compensación (cobro o descanso), si ya se liquidaron y el precio propio si lo tienen.
            for (r in rows("work_overtime")) {
                val time = r.s("compensation") == "TIME"
                workShifts += WorkShift("a-work_overtime-${r.id}", jobOf(r.l("jobId")), r.s("date"), minutes = (r.l("minutes") ?: 0).toInt(),
                    rate = when (r.s("kind")) { "NIGHT" -> "Nocturna"; "HOLIDAY" -> "Festiva"; else -> "Extra" },
                    note = lines(r.s("note"), listOfNotNull("Horas extra", if (time) "Se compensan con descanso" else null)),
                    overtime = true, comp = if (time) "time" else "", settled = r.b("settled"), rateCents = r.l("rateCentsOverride")?.takeIf { it > 0 })
            }
            // Ausencias con su motivo, justificante y documento; las de salud quedan protegidas como en Android.
            val absenceLabels = mapOf("ILLNESS" to "Enfermedad", "SICK_LEAVE" to "Baja médica", "MEDICAL_APPOINTMENT" to "Cita médica", "PAID_LEAVE" to "Permiso retribuido",
                "UNPAID_LEAVE" to "Permiso no retribuido", "PERSONAL" to "Asuntos personales", "JUSTIFIED" to "Ausencia justificada")
            val proofLabels = mapOf("NOT_REQUIRED" to "No requiere justificante", "PENDING" to "Justificante pendiente", "SUBMITTED" to "Justificante entregado", "ACCEPTED" to "Aceptado", "REJECTED" to "Rechazado")
            for (r in rows("work_absences")) {
                val reason = r.s("reason")
                val label = absenceLabels[reason] ?: r.s("customReason").trim()
                workShifts += WorkShift("a-work_absences-${r.id}", jobOf(r.l("jobId")), r.s("startDate"),
                    when { reason.contains("VACATION") -> "Vacaciones"; reason in setOf("SICK_LEAVE", "ILLNESS") -> "Baja"; reason in setOf("PAID_LEAVE", "UNPAID_LEAVE", "PERSONAL") -> "Permiso"; else -> "Ausencia" },
                    endDate = r.so("endDate")?.takeIf { it > r.s("startDate") }, note = listOf(r.s("customReason"), r.s("notes")).filter { it.isNotBlank() }.joinToString("\n"),
                    reason = label, proof = proofLabels[r.s("justification")].orEmpty(), docId = r.l("documentId")?.let { "a-documents-$it" }.orEmpty(),
                    sensitive = r.b("sensitive") || label in WorkMore.sensitiveReasons)
            }
            count("turnos tipo", shiftTypes.size)
            count("días de trabajo", workShifts.size); count("empleos", rows("work_jobs").size)
            // Nóminas oficiales: siguen siendo registros (el calendario las compara con la estimación).
            val pays = rows("work_payslips").map { r ->
                val y = r.l("year") ?: 0; val m = r.l("month") ?: 1
                rec("work_payslips", r.id, "payslip", "${MONTHS.getOrElse((m - 1).toInt()) { "Mes $m" }} $y", {
                    copy(amountCents = r.l("netCents"), target = r.l("grossCents")?.let { it / 100.0 }, date = "$y-${m.toString().padStart(2, '0')}-01",
                        note = lines(r.s("note"), listOfNotNull(r.so("company"), r.l("irpfCents")?.let { "IRPF ${Format.money(it)}" }, r.l("socialSecurityCents")?.let { "Seguridad Social ${Format.money(it)}" })),
                        // Desglose de la nómina (devengos y deducciones), con las mismas claves que al guardarla desde el iPhone.
                        extra = listOfNotNull(r.l("jobId")?.let { "job" to "a-work_jobs-$it" },
                            r.so("company")?.let { "company" to it }, r.l("grossCents")?.let { "gross" to it.toString() },
                            r.l("baseCents")?.let { "base" to it.toString() }, r.l("complementsCents")?.let { "complements" to it.toString() },
                            r.l("overtimeCents")?.let { "overtime" to it.toString() }, r.l("irpfCents")?.let { "irpf" to it.toString() },
                            r.l("socialSecurityCents")?.let { "ss" to it.toString() }, r.l("deductionsCents")?.let { "deductions" to it.toString() },
                            if (r.s("kind") == "EXTRA") "extraPay" to "1" else null,
                            r.l("documentId")?.let { "doc" to "a-documents-$it" }).toMap())
                }, r.l("createdAt") ?: 0)
            }
            records += pays
            count("nóminas", pays.size)
        }

        // ---- Garaje: vehículos y su historial ----
        fun garage() {
            // Todos, también los archivados (antes no se traían): llegan marcados como archivados, sin avisos, con su historial.
            val vehicles = rows("vehicles")
            val names = vehicles.associate { it.id to it.s("name").ifBlank { listOf(it.s("make"), it.s("model")).filter { s -> s.isNotBlank() }.joinToString(" ") } }
            val logs = rows("vehicle_logs")
            val v = vehicles.map { r ->
                val others = logs.filter { it.l("vehicleId") == r.id && !isFuel(it) }.sortedBy { it.s("date") }
                    .map { listOfNotNull(Format.date(it.s("date")), it.s("title").ifBlank { it.s("kind") }, it.l("odometerKm")?.let { k -> "$k km" }, it.l("amountCents")?.let(Format::money)).joinToString(" · ") }
                // Revisión del garaje (8-dic): ITV, seguros, reparaciones y otros gastos también como apuntes con importe (cuentan en «Costes»).
                val costs = logs.filter { it.l("vehicleId") == r.id && it.s("kind") in setOf("ITV", "INSURANCE", "REPAIR", "OTHER") && it.so("date") != null }.sortedBy { it.s("date") }
                    .map { RecEntry(it.s("date"), it.l("amountCents")?.takeIf { c -> c > 0 }, it.l("odometerKm")?.toDouble(),
                        if (it.s("kind") == "ITV" && (it.l("amountCents") ?: 0) <= 0) GarageMore.ITV_ENTRY else it.s("title").ifBlank { LOG_KINDS[it.s("kind")].orEmpty() }) }
                fun milli(c: String) = r.l(c)?.takeIf { it > 0 }?.let { GarageMore.numText(it / 1000.0) }
                rec("vehicles", r.id, "vehicle", names[r.id].orEmpty(), {
                    copy(place = r.s("plate"), number = r.l("odometerKm")?.toDouble(), date = r.so("itvDue"), endDate = r.so("insuranceRenewal"),
                        note = lines(r.s("note"), others), entries = costs,
                        extra = listOfNotNull(
                            ENERGY[r.s("energy")]?.let { "fuel" to it }, r.so("insurer")?.let { "insurer" to it }, r.so("policyNumber")?.let { "policy" to it },
                            r.l("insuranceCents")?.let { "insuranceCents" to it.toString() },
                            listOf(r.s("make"), r.s("model")).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() }?.let { "model" to it },
                            // Lo que antes se perdía: tipo (para la ITV), carburante, consumo, depósito, batería y matriculación.
                            r.so("kind")?.takeIf { k -> VehicleKind.entries.any { it.name == k } }?.let { GarageMore.KEY_KIND to it },
                            r.so("fuelProduct")?.takeIf { p -> FuelProduct.entries.any { it.name == p } }?.let { GarageMore.KEY_PRODUCT to it },
                            milli("consumptionMilli")?.let { GarageMore.KEY_CONS to it }, milli("electricConsumptionMilli")?.let { GarageMore.KEY_ECONS to it },
                            milli("tankMilli")?.let { GarageMore.KEY_TANK to it }, milli("batteryMilli")?.let { GarageMore.KEY_BATTERY to it },
                            r.so("registeredOn")?.takeIf { Days.parse(it) != null }?.let { GarageMore.KEY_REGISTERED to it },
                            if (r.b("archived")) GarageMore.KEY_ARCHIVED to "1" else null,
                        ).toMap())
                }, r.l("createdAt") ?: 0)
            }
            // Repostajes enlazados a su vehículo, con «lleno» para el consumo real y su movimiento de Finanzas (para no duplicarlo).
            val fuel = logs.filter(::isFuel).map { r ->
                rec("vehicle_logs", r.id, "refuel", names[r.l("vehicleId")].orEmpty().ifBlank { r.s("title").ifBlank { "Repostaje" } }, {
                    copy(date = r.so("date"), number = r.l("quantityMilli")?.let { it / 1000.0 }, amountCents = r.l("amountCents"), target = r.l("odometerKm")?.toDouble(),
                        place = r.s("placeName"), person = names[r.l("vehicleId")].orEmpty(), note = r.s("note"),
                        extra = listOfNotNull(r.l("vehicleId")?.takeIf { id -> vehicles.any { it.id == id } }?.let { "vehicle" to "a-vehicles-$it" }, "full" to if (r.l("fullTank") == null || r.b("fullTank")) "1" else "0",
                            r.l("transactionId")?.let { "movement" to "a-fin_transactions-$it" },
                            // Precio por litro o kWh (`unitPriceMilli`; antes se perdía), revisión 9-dic.
                            r.l("unitPriceMilli")?.takeIf { it > 0 }?.let { RefuelPrice.KEY to it.toString() },
                            // Recarga eléctrica (kWh): separa el consumo de los híbridos enchufables (revisión del garaje, 8-dic).
                            if (r.s("kind").contains("CHARGE")) GarageMore.KEY_CHARGE to "1" else null).toMap())
                }, r.l("createdAt") ?: 0)
            }
            // Mantenimientos: uno por vehículo y tipo (como «Próximos mantenimientos» de Android), con el último como referencia y todas
            // las veces en el historial. Los tipos de Android («oil»…) llegan con su nombre en español; sin próxima fecha ni km, con los
            // intervalos orientativos de Android. El id es el del último registro: importar otra vez no duplica.
            val maint = logs.filter { it.s("kind") == "MAINTENANCE" && vehicles.any { v -> v.id == it.l("vehicleId") } && it.so("date") != null }
                .groupBy { it.l("vehicleId") to GarageMore.maintLabel(it.s("title").ifBlank { "Revisión" }).lowercase() }.values.mapNotNull { group ->
                    val r = group.maxWith(compareBy({ it.s("date") }, { it.id }))
                    val key = r.s("title").ifBlank { "Revisión" }
                    val defaults = GarageMore.androidMaintenance[key]
                    val months = r.so("nextDate")?.let { n -> runCatching { (LocalDate.parse(n).let { it.year * 12 + it.month.ordinal } - LocalDate.parse(r.s("date")).let { it.year * 12 + it.month.ordinal }) }.getOrNull() }
                        ?: defaults?.second.takeIf { r.so("nextDate") == null && r.l("nextKm") == null }
                    val km = r.l("odometerKm")
                    val everyKm = r.l("nextKm")?.let { n -> km?.let { (n - it).toDouble() } } ?: defaults?.third.takeIf { r.so("nextDate") == null && r.l("nextKm") == null }
                    if ((months ?: 0) <= 0 && (everyKm ?: 0.0) <= 0.0) return@mapNotNull null
                    Maintenance("a-vehicle_logs-${r.id}", "a-vehicles-${r.l("vehicleId")}", GarageMore.maintLabel(key), r.so("date"), km?.toDouble(),
                        everyMonths = months?.takeIf { it > 0 }, everyKm = everyKm?.takeIf { it > 0 }, note = r.s("note"),
                        history = group.sortedBy { it.s("date") }.map { x -> RecEntry(x.s("date"), x.l("amountCents"), x.l("odometerKm")?.toDouble(), GarageMore.maintLabel(x.s("title"))) })
                }
            maintenance += maint
            records += v + fuel
            count("vehículos", v.size); count("repostajes", fuel.size); count("mantenimientos de vehículos", maint.size)
        }

        fun isFuel(r: Row) = r.s("kind").let { it.contains("FUEL") || it.contains("CHARGE") || it == "REFUEL" }

        // ---- Hogar: inventario, mantenimiento y pedidos ----
        fun home() {
            val maint = rows("home_maintenance").groupBy { it.l("itemId") }
            val categories = mapOf("APPLIANCE" to "Electrodoméstico", "FURNITURE" to "Mueble", "TV" to "Televisor e imagen", "COMPUTER" to "Ordenador y móvil",
                "ELECTRONICS" to "Electrónica", "TOOL" to "Herramienta", "VALUABLE" to "Objeto de valor")
            // Días en que se hizo cada mantenimiento (`home_logs` con su `maintenanceId`).
            val done = rows("home_logs").filter { it.l("maintenanceId") != null && Days.parse(it.so("date")) != null }.groupBy { it.l("maintenanceId") }
            val items = rows("home_items").filterNot { it.b("archived") }.map { r ->
                // Todos sus mantenimientos, en la lista de la ficha (en meses, con su plantilla, última vez e historial).
                val maints = maint[r.id].orEmpty().sortedBy { it.id }.map { x ->
                    Maint("a${x.id}", x.s("title").trim(), InventoryMore.templateByKey(x.so("templateKey"))?.key.orEmpty(),
                        (x.l("intervalMonths") ?: 0).toInt().takeIf { it > 0 }, "Meses", Days.parse(x.so("lastDone"))?.toString(),
                        note = lines(x.s("note"), listOfNotNull(x.so("provider")?.let { "Empresa: $it" })),
                        history = (done[x.id].orEmpty().map { it.s("date") } + listOfNotNull(Days.parse(x.so("lastDone"))?.toString())).distinct().sorted())
                }
                val bought = r.so("purchaseDate")
                val months = r.l("warrantyMonths")?.toInt()?.takeIf { it > 0 }
                rec("home_items", r.id, "inventory", r.s("name"), {
                    val base = copy(place = r.s("room"), amountCents = r.l("priceCents"), note = r.s("note"),
                        extra = listOfNotNull(r.so("brand")?.let { InventoryFields.BRAND to it }, r.so("model")?.let { InventoryFields.MODEL to it },
                            r.so("serialNumber")?.let { InventoryFields.SERIAL to it }, r.so("store")?.let { InventoryFields.SHOP to it },
                            categories[r.s("category")]?.let { InventoryMore.CATEGORY to it },
                            // Fecha de compra y garantía en meses: el fin de la garantía se calcula igual que en Android.
                            bought?.let { InventoryMore.BOUGHT to it }, months?.let { InventoryMore.WARRANTY_MONTHS to it.toString() }).toMap())
                    if (maints.isEmpty()) base else InventoryMaint.withList(base, maints)
                }, r.l("createdAt") ?: 0)
            }
            // Mantenimientos sin objeto: como «última vez» con su frecuencia.
            val loose = maint[null].orEmpty().map { r ->
                rec("home_maintenance", r.id, "lasttime", r.s("title"), {
                    val months = (r.l("intervalMonths") ?: 0).toInt().takeIf { it > 0 }
                    copy(date = r.so("lastDone"), everyDays = months, note = lines(r.s("note"), listOfNotNull(r.so("provider"))),
                        extra = if (months != null) mapOf(LastTimeEvery.UNIT to "Meses") else emptyMap())
                }, r.l("createdAt") ?: 0)
            }
            // Revisión de compras (8-dic): llegan todos los estados (antes los cancelados se perdían y «Enviado», «En reparto» o
            // «Devolución en curso» se quedaban en «Pedido»), cada dato en su campo (transportista, seguimiento, fechas, plazos),
            // el plazo de devolución solo desde la entrega (como Android; antes se contaba desde el pedido) y el gasto y la
            // factura enlazados. Lo recibido no se marca como hecho, para que siga avisando del plazo.
            val orders = rows("orders").map { r ->
                val st = r.s("status")
                val status = ORDER_STATUS[st] ?: Orders.ORDERED
                val delivered = r.so("deliveredDate")
                val returnDays = r.l("returnDays")?.toInt()?.takeIf { it > 0 }
                val months = r.l("warrantyMonths")?.toInt()?.takeIf { it > 0 }
                rec("orders", r.id, "order", r.s("product"), {
                    copy(place = r.s("store"), amountCents = r.l("amountCents"), status = status,
                        date = delivered?.let { d -> returnDays?.let { plusDays(d, it) } },
                        endDate = (delivered ?: r.so("orderDate"))?.let { d -> months?.let { plusMonths(d, it) } },
                        note = r.s("note"),
                        done = status == Orders.RETURNED || status == Orders.CANCELLED,
                        extra = listOfNotNull(r.so("orderDate")?.let { Orders.BOUGHT to it }, r.so("orderNumber")?.let { Orders.ORDER_NO to it },
                            r.so("carrier")?.let { Orders.CARRIER to it }, r.so("trackingNumber")?.let { Orders.TRACKING to it },
                            r.so("trackingUrl")?.let { Orders.TRACKING_URL to it }, r.so("expectedDate")?.let { Orders.EXPECTED to it },
                            delivered?.let { Orders.DELIVERED_ON to it }, returnDays?.let { Orders.RETURN_DAYS to it.toString() },
                            months?.let { Orders.WARRANTY_MONTHS to it.toString() },
                            r.l("transactionId")?.let { "movement" to "a-fin_transactions-$it" }, r.l("documentId")?.let { "doc" to "a-documents-$it" }).toMap())
                }, r.l("createdAt") ?: 0)
            }
            records += items + loose + orders
            count("objetos del inventario", items.size); count("mantenimientos", loose.size + items.sumOf { InventoryMaint.list(it).size }); count("pedidos", orders.size)
        }

        // ---- Familia: fechas y contactos ----
        fun family() {
            var people = 0; var contacts = 0
            for (r in rows("family_members")) {
                if (r.so("birthDate") != null) {
                    records += rec("family_members", r.id, "person", r.s("name"), { copy(status = "Cumpleaños", date = r.so("birthDate"), note = r.s("relation")) }, r.l("createdAt") ?: 0); people++
                }
                if (r.so("phone") != null || r.so("email") != null || r.so("birthDate") == null) {
                    records += Rec("a-family_contact-${r.id}", "contact", r.s("name").ifBlank { "Sin nombre" }, place = r.s("phone"), person = r.s("email"),
                        status = "Familia", note = lines(r.s("note"), listOfNotNull(r.so("relation"))), createdAt = r.l("createdAt") ?: 0); contacts++
                }
            }
            count("fechas de personas", people); count("contactos", contacts)
        }

        // ---- Salud: medicación, citas e historial ----
        fun health() {
            val meds = rows("health_meds").map { r ->
                rec("health_meds", r.id, "med", r.s("name"), {
                    copy(place = listOf(r.s("dose"), r.s("times").replace(",", ", ")).filter { it.isNotBlank() }.joinToString(" · "), date = r.so("startDate"), endDate = r.so("endDate"),
                        note = listOf(r.s("instructions"), r.so("prescribedBy")?.let { "Recetado por $it" }.orEmpty(), r.s("note")).filter { it.isNotBlank() }.joinToString("\n"),
                        extra = listOfNotNull(r.s("times").takeIf { it.isNotBlank() }?.let { Doses.TIMES to it.replace(",", ", ") },
                            if (r.has("notify") && !r.b("notify")) Doses.NOTIFY to "No" else null).toMap())
                }, r.l("createdAt") ?: 0)
            }
            val apps = rows("health_appointments").map { r ->
                val at = r.l("at") ?: 0
                // Hora propia y aviso con la misma antelación que en Android (0 = sin aviso).
                // Cualquier antelación (45 min, 3 h, 4 días…), no solo las de los botones.
                val remind = r.l("remindMinutesBefore")?.let { m -> Appointments.remindText(m) }
                rec("health_appointments", r.id, "appointment", r.s("title"), {
                    copy(date = day(at), place = r.s("place"), person = r.s("professional"), note = r.s("note"),
                        extra = listOfNotNull(Appointments.TIME to Time.hhmm(at), remind?.let { Appointments.REMIND to it }).toMap())
                }, r.l("createdAt") ?: 0)
            }
            val hist = rows("health_records").map { r ->
                rec("health_records", r.id, "document", r.s("title"), { copy(status = "Salud", note = lines(r.s("note"), listOfNotNull(r.so("date")?.let { "Fecha: ${Format.date(it)}" }, r.so("kind")))) }, r.l("createdAt") ?: 0)
            }
            records += meds + apps + hist
            count("medicamentos", meds.size); count("citas médicas", apps.size); count("informes de salud", hist.size)
        }

        // ---- Documentos ----
        /** Archivos de la copia (`stored_files`), leídos una sola vez: id → ruta nueva, bytes, tipo y nombre. */
        val fileInfo: Map<Long, AndroidFile> by lazy {
            rows("stored_files").mapNotNull { r ->
                val rel = r.s("relativePath")
                val data = fileBytes(rel) ?: return@mapNotNull null
                val mime = r.s("mimeType")
                val name = r.s("originalName").ifBlank { rel.substringAfterLast('/') }
                val ext = name.substringAfterLast('.', "").lowercase().ifBlank { if (mime == "application/pdf") "pdf" else if (mime.startsWith("image/")) "jpg" else "bin" }
                r.id to AndroidFile(newPath("${r.id}.$ext"), data, mime, name, rel, r.l("createdAt") ?: 0)
            }.toMap()
        }

        /** Documentos de la bóveda de Android: nunca van a las fichas, a Documentos ni a los archivos (saldrían en el buscador). */
        val vaultRows: List<Row> by lazy { rows("documents").filter { it.b("vault") } }
        val vaultFileIds: Set<Long> by lazy { vaultRows.mapNotNull { it.l("fileId") }.toSet() }

        /**
         * La ficha (como antes) y, si tiene archivo o enlace, el documento con todo lo de Android: categoría, etiquetas,
         * favorito, caducidad y aviso («Sin aviso» incluido), descripción, texto leído, bandeja y tipo (escaneo, archivo o enlace).
         * Los de la bóveda se apartan en [vaultDocs] para cifrarlos con la clave del iPhone.
         */
        fun documents() {
            val plain = rows("documents").filterNot { it.b("vault") }
            val recs = plain.map { r ->
                rec("documents", r.id, "document", r.s("title"), {
                    copy(status = Docs.fromAndroid(r.s("category")),
                        endDate = r.l("expiresAt")?.let(::day), tags = tags(r.s("tags")),
                        note = listOf(r.s("description"), r.s("linkUrl"), r.l("fileId")?.let { "Archivo en «Escanear a PDF»" }.orEmpty()).filter { it.isNotBlank() }.joinToString("\n"))
                }, r.l("createdAt") ?: 0)
            }
            records += recs
            count("documentos", recs.size)
            for (r in plain) {
                val base = androidDoc(r) ?: continue
                val f = r.l("fileId")?.let { fileInfo[it] }
                val url = r.so("linkUrl")?.let(Docs::normalizeUrl)
                docs += when {
                    f != null -> base.copy(fileName = Docs.safeName(f.name), path = f.path, mime = f.mime.ifBlank { Docs.mime(f.name) }, size = f.bytes.size.toLong(),
                        sha256 = Docs.sha256(f.bytes), url = url.orEmpty(), ocrGap = androidGap(base, f.mime, f.name),
                        ocrState = when {
                            base.ocr.isNotBlank() -> OcrState.DONE
                            r.s("ocrState") in setOf("DONE", "UNSUPPORTED") || !Docs.canOcr(f.mime.ifBlank { Docs.mime(f.name) }) -> OcrState.EMPTY
                            else -> OcrState.PENDING
                        })
                    url != null -> base.copy(url = url, source = DocSource.LINK, ocrState = OcrState.EMPTY)
                    else -> continue
                }
            }
            for (r in vaultRows) {
                val base = androidDoc(r) ?: continue
                val f = r.l("fileId")?.let { fileInfo[it] }
                val m = VaultMeta(if (f != null) VaultMeta.FILE else VaultMeta.NOTE, base.title,
                    body = if (f == null) listOf(r.s("linkUrl"), base.note).filter { it.isNotBlank() }.joinToString("\n") else "",
                    fileName = f?.let { Docs.safeName(it.name) }.orEmpty(), mime = f?.mime.orEmpty(), size = f?.bytes?.size?.toLong() ?: 0,
                    category = base.category, tags = base.tags, note = base.note, expires = base.expires, remindDays = base.remindDays,
                    noReminder = base.noReminder, ocr = base.ocr, ocrGap = f?.let { androidGap(base, it.mime, it.name) }.orEmpty(), url = r.so("linkUrl")?.let(Docs::normalizeUrl).orEmpty())
                vaultDocs += AndroidVaultDoc("a-documents-${r.id}", m, f?.bytes, r.l("createdAt") ?: 0)
            }
            count("documentos de la bóveda", vaultDocs.size)
        }

        private fun androidGap(d: DocItem, mime: String, name: String) = if (d.ocr.isNotBlank() && mime.ifBlank { Docs.mime(name) } == "application/pdf") OcrGap.ANDROID else ""

        /** Lo común de un documento de Android (sin archivo todavía). */
        fun androidDoc(r: Row): DocItem? {
            val expires = r.l("expiresAt")?.let(::day)
            val remind = r.l("remindDaysBefore")?.toInt()
            return DocItem(
                id = "a-documents-${r.id}", title = r.s("title").ifBlank { "Documento" }, fileName = "", path = "",
                source = if (r.s("kind") == "SCAN") DocSource.SCAN else DocSource.FILE, category = Docs.fromAndroid(r.s("category")),
                tags = tags(r.s("tags")), favorite = r.b("favorite"), expires = expires, remindDays = (remind ?: 30).coerceIn(0, 365),
                noReminder = expires != null && remind == null && r.has("remindDaysBefore"), note = r.s("description"), ocr = r.s("ocrText").let(Docs::cleanOcr),
                recId = "a-documents-${r.id}", inInbox = r.b("inInbox"), createdAt = r.l("createdAt") ?: 0, updatedAt = r.l("updatedAt") ?: r.l("createdAt") ?: 0,
            )
        }

        /**
         * Bandeja «Vaciar mi mente»: también lo archivado y lo ya organizado (antes no se traía). Organizado → procesado (con a qué
         * se convirtió); archivado → archivado; lo dictado conserva su marca de voz.
         */
        fun inbox() {
            val items = rows("inbox_items").map { r ->
                val status = r.s("status")
                val organized = status in setOf("DONE", "ORGANIZED")
                val made = mapOf("TASK" to "Tarea", "NOTE" to "Nota", "DOCUMENT" to "Enlace")[r.s("organizedType")]
                rec("inbox_items", r.id, "inbox", r.s("text").lineSequence().first(), {
                    copy(note = (r.s("text").lines().drop(1).joinToString("\n").trim() + if (organized && made != null) "\n→ $made" else "").trim(),
                        done = organized, doneAt = if (organized) (r.l("updatedAt") ?: r.l("createdAt"))?.let(::day) else null,
                        extra = listOfNotNull(if (status in setOf("ARCHIVED", "DISCARDED")) InboxExtra.ARCHIVED to "1" else null,
                            if (r.s("kind") == "VOICE") InboxExtra.VIA to InboxExtra.VOICE else null).toMap())
                }, r.l("createdAt") ?: 0)
            }
            records += items
            count("ideas de la bandeja", items.size)
        }

        /** Ciclo: cada racha de días con regla pasa a ser un inicio de regla con su duración. */
        fun cycle() {
            val flowDays = rows("cycle_days").filter { it.s("flow").let { f -> f.isNotBlank() && f != "NONE" } }.mapNotNull { r -> runCatching { LocalDate.parse(r.s("date")) }.getOrNull()?.let { it to r } }.sortedBy { it.first }
            var start: Pair<LocalDate, Row>? = null; var prev: LocalDate? = null; var len = 0; var made = 0
            fun close() { start?.let { (d, r) -> records += Rec("a-cycle_days-${r.id}", "period", "Regla", date = d.toString(), number = len.toDouble(), createdAt = r.l("createdAt") ?: 0); made++ } }
            for ((d, r) in flowDays) {
                if (prev != null && d == prev.plus(1, DateTimeUnit.DAY)) len++ else { close(); start = d to r; len = 1 }
                prev = d
            }
            close()
            count("ciclos", made)
            // Días con síntomas, ánimo o nota: a «Días» del ciclo (los que solo tienen sangrado ya están en los inicios de regla).
            val flowName = mapOf("NONE" to "Sin sangrado", "SPOTTING" to "Manchado", "LIGHT" to "Ligero", "MEDIUM" to "Medio", "HEAVY" to "Abundante")
            val symptomName = mapOf("CRAMPS" to "Dolor abdominal", "HEADACHE" to "Dolor de cabeza", "BLOATING" to "Hinchazón", "BREASTS" to "Pecho sensible", "ACNE" to "Acné",
                "BACKACHE" to "Dolor de espalda", "NAUSEA" to "Náuseas", "TIRED" to "Cansancio", "CRAVINGS" to "Antojos")
            val moodName = mapOf("GOOD" to "Bien", "CALM" to "Tranquila", "SENSITIVE" to "Sensible", "IRRITABLE" to "Irritable", "SAD" to "Triste", "ANXIOUS" to "Ansiosa")
            // También los días con relaciones (y su protección), como `CycleDay.sex` y `protection` de Android.
            val days = rows("cycle_days").filter { it.so("date") != null && (it.so("symptoms") != null || it.so("mood") != null || it.so("note") != null || it.b("sex")) }.map { r ->
                val symptoms = r.s("symptoms").split(',').mapNotNull { symptomName[it.trim()] }
                Rec("a-cycle_day-${r.id}", "cycleday", "", date = r.s("date"), status = flowName[r.s("flow")] ?: "Sin sangrado", note = r.s("note"),
                    extra = listOfNotNull(symptoms.takeIf { it.isNotEmpty() }?.let { CycleDays.SYMPTOMS to it.joinToString(", ") }, moodName[r.s("mood")]?.let { CycleDays.MOOD to it },
                        if (r.b("sex")) CycleDays.SEX to "Sí" else null,
                        if (r.b("sex")) mapOf("PROTECTED" to "Con protección", "UNPROTECTED" to "Sin protección")[r.s("protection")]?.let { CycleDays.PROTECTION to it } else null).toMap(),
                    createdAt = r.l("createdAt") ?: 0)
            }
            records += days
            count("días del ciclo anotados", days.size)
        }

        /** Archivos guardados en Android: PDF y escaneos, imágenes y audio. */
        fun storedFiles(): Pair<List<StoredFile>, List<Pair<String, ByteArray>>> {
            val docTitle = rows("documents").filter { it.l("fileId") != null && !it.b("vault") }.associate { it.l("fileId") to it.s("title") }
            val list = mutableListOf<StoredFile>(); val bytes = mutableListOf<Pair<String, ByteArray>>()
            for ((id, f) in fileInfo) {
                // Los archivos de la bóveda de Android no se guardan sin cifrar: van en [vaultDocs].
                if (id in vaultFileIds || f.rel.startsWith("vault/")) continue
                val ext = f.path.substringAfterLast('.')
                val kind = when { f.mime == "application/pdf" || ext == "pdf" -> FileKind.PDF; f.mime.startsWith("audio/") -> FileKind.VOICE; f.mime.startsWith("image/") -> FileKind.IMAGE; else -> FileKind.OTHER }
                list += StoredFile("a-stored_files-$id", kind, docTitle[id] ?: f.name.substringBeforeLast('.'), f.path, f.createdAt)
                bytes += f.path to f.bytes
            }
            return list to bytes
        }
    }

    private val ENERGY = mapOf("GASOLINE" to "Gasolina", "PETROL" to "Gasolina", "DIESEL" to "Diésel", "ELECTRIC" to "Eléctrico", "HYBRID" to "Híbrido", "PHEV" to GarageMore.plugIn, "LPG" to "GLP")
    /** Tipos de gasto de un vehículo en Android (`VehicleLogKind`). */
    private val LOG_KINDS = mapOf("ITV" to "ITV", "INSURANCE" to "Seguro", "REPAIR" to "Reparación", "OTHER" to "Otro gasto")
    private val AISLES = mapOf("FRUIT" to "Fruta y verdura", "BAKERY" to "Panadería", "DAIRY" to "Lácteos y huevos", "MEAT" to "Carne y pescado", "FISH" to "Carne y pescado",
        "PANTRY" to "Despensa", "FROZEN" to "Congelados", "DRINKS" to "Bebidas", "CLEANING" to "Limpieza", "HYGIENE" to "Higiene", "PETS" to "Bebé y mascotas", "OTHER" to "Otros")
    /** `OrderStatus` de Android → estado del pedido en el iPhone. */
    private val ORDER_STATUS = mapOf("ORDERED" to Orders.ORDERED, "SHIPPED" to Orders.SHIPPED, "OUT_FOR_DELIVERY" to Orders.OUT_FOR_DELIVERY, "DELIVERED" to Orders.DELIVERED,
        "RETURN_REQUESTED" to Orders.RETURN_REQUESTED, "RETURNED" to Orders.RETURNED, "CANCELLED" to Orders.CANCELLED)
    private val MONTHS = listOf("Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre")
    private fun day(ms: Long): String = Time.local(ms).date.toString()
    private fun tags(s: String) = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    private fun lines(first: String, rest: List<String>) = (listOf(first) + rest).filter { it.isNotBlank() }.joinToString("\n")
    private fun plusDays(d: String, n: Int) = runCatching { LocalDate.parse(d).plus(n, DateTimeUnit.DAY).toString() }.getOrNull()
    private fun plusMonths(d: String, n: Int) = runCatching { LocalDate.parse(d).plus(n, DateTimeUnit.MONTH).toString() }.getOrNull()

    /** «Cada» de Android, guardado como «3:MONTHS», en días. */
    /** «3:MONTHS» → (3, «Meses»); «1:YEARS» → (1, «Años»). Días y semanas: null (se guardan en días). */
    fun calendarEvery(s: String?): Pair<Int, String>? {
        val (a, u) = s?.split(':')?.takeIf { it.size == 2 } ?: return null
        val n = a.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
        return when (u.trim()) { "MONTHS" -> n to "Meses"; "YEARS" -> n to "Años"; else -> null }
    }

    fun everyDays(s: String?): Int? {
        val (a, u) = s?.split(':')?.takeIf { it.size == 2 } ?: return null
        val n = a.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
        return n * when (u.trim()) { "DAYS" -> 1; "WEEKS" -> 7; "MONTHS" -> 30; "YEARS" -> 365; else -> return null }
    }
}
