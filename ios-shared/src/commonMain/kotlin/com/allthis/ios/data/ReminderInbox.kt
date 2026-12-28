package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

// Buzones de Recordatorios (10-dic, plan 3.0 B2). Un atajo de Apple (Wallet, CarPlay, Siri…) deja un recordatorio en una lista
// «AllThis · …» y AllThis lo recoge al abrirse, al volver a primer plano o, si está abierta, en cuanto cambia Recordatorios.
// Funciona dentro de LiveContainer (no hace falta abrir la app al pagar) y con la app instalada directamente.
//
// Para enganchar un buzón nuevo (gastos, coche…): crea un [InboxSpec] y añádelo a [Inboxes.builtIn]. El buzón recibe los
// mensajes ya leídos y sin repetir ([InboxMessage]) y devuelve qué ha pasado ([InboxOutcome]); marcar como completado, no repetir
// y el registro técnico los hace [Inboxes].

/** Un recordatorio pendiente de una lista-buzón, tal como llega de EventKit. No se guarda en AllThis. */
data class InboxItem(
    /** `calendarItemIdentifier` (puede cambiar con la sincronización de iCloud: por eso también se compara el contenido). */
    val id: String,
    val title: String,
    val notes: String,
    /** `creationDate` en ms (0 si iOS no la da): la hora real del pago o del aparcamiento. */
    val createdAt: Long,
    val listId: String,
)

/** Cómo venía escrito el mensaje. */
enum class InboxFormat { JSON, LINK, TITLE, TEXT }

/**
 * Un mensaje del buzón ya entendido. [tipo]: «gasto», «captura», «aparcar»…; [fields]: los campos (del JSON, de la consulta del
 * enlace o de las partes del título `AT|tipo|…`, como «p1», «p2»…); [link]: el enlace allthis:// leído, si venía uno.
 */
data class InboxMessage(
    val tipo: String,
    val fields: Map<String, String>,
    val format: InboxFormat,
    val createdAt: Long,
    val itemId: String,
    val link: Incoming? = null,
    /** Título y notas sin tocar, por si el buzón necesita leer un formato propio (nunca van al registro técnico). */
    val rawTitle: String = "",
    val rawNotes: String = "",
)

/** Resultado de leer un recordatorio. */
sealed interface InboxParse {
    data class Ok(val msg: InboxMessage) : InboxParse
    /** JSON de una versión más nueva que esta AllThis: se deja pendiente para cuando se actualice. */
    data class Unsupported(val version: Int) : InboxParse
    /**
     * JSON de AllThis (lleva «v» o «tipo») que esta versión no sabe repartir: sin «tipo» o con un tipo mal escrito («gasto rápido»).
     * Se deja pendiente, como lo que no se entiende, en vez de guardarlo como texto suelto. [code]: «sin-tipo» o «tipo-no-valido».
     */
    data class Unreadable(val code: String) : InboxParse
    /** Vacío o ilegible. */
    data object Empty : InboxParse
}

/** Lectura de los mensajes: JSON versionado en las notas, una línea allthis://, un título `AT|tipo|…` o texto suelto. */
object InboxParser {
    /** Versión más alta del JSON que entiende esta AllThis. */
    internal const val VERSION = 1
    private val json = Json { ignoreUnknownKeys = true; isLenient = false }
    private val tipoShape = Regex("^[a-z0-9-]{1,30}$")
    private const val MAX_FIELDS = 30
    private const val MAX_VALUE = 4_000

    /** Alias de los nombres de enlace (`allthis://<host>`) al tipo de mensaje. */
    private val hostTipo = mapOf(
        "capturar" to "captura", "capture" to "captura", "bandeja" to "captura", "apuntar" to "captura",
        "gasto" to "gasto", "expense" to "gasto", "pago" to "gasto",
        "aparcar" to "aparcar", "aparcamiento" to "aparcar", "parking" to "aparcar", "park" to "aparcar",
        "fichar" to "fichar", "fichaje" to "fichar", "clock" to "fichar",
        "hecho" to "hecho", "hecha" to "hecho", "done" to "hecho",
    )

    fun tipoOfHost(host: String): String {
        val h = host.lowercase()
        return hostTipo[h] ?: h.filter { it in 'a'..'z' || it in '0'..'9' || it == '-' }.take(30).ifEmpty { "desconocido" }
    }

    fun parse(item: InboxItem): InboxParse {
        val title = item.title.trim()
        val notes = item.notes.trim()
        // 1) JSON versionado en las notas (la acción «Diccionario» de Atajos lo escapa todo sin codificar la URL).
        val start = notes.indexOf('{')
        val end = notes.lastIndexOf('}')
        if (start >= 0 && end > start) {
            val obj = runCatching { json.parseToJsonElement(notes.substring(start, end + 1)) as? JsonObject }.getOrNull()
            if (obj != null && ("tipo" in obj || "v" in obj)) {
                val v = (obj["v"] as? JsonPrimitive)?.intOrNull ?: (obj["v"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 1
                if (v > VERSION) return InboxParse.Unsupported(v)
                val tipo = (obj["tipo"] as? JsonPrimitive)?.content?.trim()?.lowercase().orEmpty()
                if (tipoShape.matches(tipo)) {
                    val fields = linkedMapOf<String, String>()
                    for ((k, e) in obj.entries.take(MAX_FIELDS)) {
                        val p = e as? JsonPrimitive ?: continue
                        if (k == "v" || k == "tipo") continue
                        fields[k.lowercase().take(30)] = IncomingLinks.clean(p.content, MAX_VALUE, multiline = true)
                    }
                    return InboxParse.Ok(InboxMessage(tipo, fields, InboxFormat.JSON, item.createdAt, item.id, rawTitle = title, rawNotes = notes))
                }
                // Es un mensaje de AllThis, pero sin un tipo que se pueda repartir: pendiente, nunca como texto suelto.
                return InboxParse.Unreadable(if (tipo.isEmpty()) "sin-tipo" else "tipo-no-valido")
            }
        }
        // 2) Una línea allthis:// en las notas o en el título (compatibilidad con los atajos de antes).
        val line = (notes.lines() + title).map { it.trim() }.firstOrNull { it.startsWith("allthis:", ignoreCase = true) }
        if (line != null) {
            val parsed = IncomingLinks.parse(line)
            if (parsed != null) {
                val rest = line.substringAfter(':').removePrefix("//")
                val host = rest.substringBefore('?').trim('/').substringBefore('/')
                val fields = IncomingLinks.params(rest.substringBefore('#').substringAfter('?', "")).mapValues { IncomingLinks.clean(it.value, MAX_VALUE, multiline = true) }
                return InboxParse.Ok(InboxMessage(tipoOfHost(host), fields, InboxFormat.LINK, item.createdAt, item.id, parsed, title, notes))
            }
        }
        // 3) Título `AT|tipo|parte1|parte2…`.
        if (title.startsWith("AT|", ignoreCase = true)) {
            val parts = title.split('|')
            val tipo = parts.getOrNull(1)?.trim()?.lowercase().orEmpty()
            if (tipoShape.matches(tipo)) {
                val fields = parts.drop(2).take(MAX_FIELDS).mapIndexed { i, p -> "p${i + 1}" to IncomingLinks.clean(p, MAX_VALUE, multiline = false) }.toMap()
                return InboxParse.Ok(InboxMessage(tipo, fields + ("notas" to IncomingLinks.clean(notes, MAX_VALUE, true)), InboxFormat.TITLE, item.createdAt, item.id, rawTitle = title, rawNotes = notes))
            }
        }
        // 4) Texto suelto (p. ej. «Oye Siri, añade comprar pilas a AllThis · Bandeja»).
        val text = IncomingLinks.clean(listOf(title, notes).filter { it.isNotBlank() }.joinToString("\n"), IncomingLinks.MAX_TEXT, multiline = true)
        if (text.isBlank()) return InboxParse.Empty
        return InboxParse.Ok(InboxMessage(TEXT, mapOf("texto" to text), InboxFormat.TEXT, item.createdAt, item.id, rawTitle = title, rawNotes = notes))
    }

    /** Tipo del texto suelto: solo lo atiende el buzón de su propia lista. */
    internal const val TEXT = "texto"
    /** Tipo de la prueba de «Probar el buzón»: no guarda nada. */
    internal const val TEST = "prueba"
}

/** Qué ha hecho el buzón con un mensaje. */
sealed interface InboxOutcome {
    /** Guardado (también «por revisar»). [code]: código corto para el historial y el registro técnico (sin datos). */
    data class Saved(val code: String = "guardado", val clearNotes: Boolean = false) : InboxOutcome
    /** Descartado a propósito (vacío, sensible, de prueba…): se completa igual. */
    data class Discarded(val code: String, val clearNotes: Boolean = false) : InboxOutcome
    /** Ya estaba (p. ej. el mismo pago por dos vías): se completa sin guardar. */
    data object Repeated : InboxOutcome
    /** No se puede tratar ahora (tipo desconocido, versión nueva, error): se deja pendiente en Recordatorios. */
    data class Keep(val code: String) : InboxOutcome
}

/**
 * Un buzón: la lista [listName] de Recordatorios y los tipos de mensaje que entiende ([accepts]). [handle] se llama en el hilo
 * principal con cada mensaje nuevo (nunca dos veces el mismo) y no debe pedir permisos ni enseñar pantallas.
 */
class InboxSpec(
    val key: String,
    val listName: String,
    /** Para qué sirve, en una línea («Apuntes para «Vaciar mi mente»»). */
    val title: String,
    val accepts: Set<String>,
    val handle: (Store, InboxMessage) -> InboxOutcome,
)

/** Una línea del historial (sin contenido: el buzón, el tipo y qué pasó). */
data class InboxLogEntry(val at: Long, val key: String, val tipo: String, val outcome: String)

/** Recuento de una lista en la última revisión. */
data class InboxListReport(val saved: Int = 0, val repeated: Int = 0, val discarded: Int = 0, val kept: Int = 0, val error: String? = null) {
    val total get() = saved + repeated + discarded + kept
}

/** Última revisión de los buzones. */
data class InboxStatus(
    val lastRunAt: Long = 0,
    val trigger: AppTrigger? = null,
    val lists: Map<String, InboxListReport> = emptyMap(),
    /** Por qué no se ha leído nada (sin permiso, ninguno preparado…), o null. */
    val skipped: String? = null,
    val log: List<InboxLogEntry> = emptyList(),
)

/** Los buzones y su lectura. Todo en el hilo principal (los callbacks de EventKit llegan ahí). */
object Inboxes {
    internal const val MAX_SEEN = 500
    private const val MAX_LOG = 30
    internal const val NOT_READY = "Ningún buzón preparado todavía."
    /** Los datos no se han podido abrir (o son de una versión más nueva): no se recoge nada, todo espera donde está. */
    internal const val NO_DATA = "Tus datos no se pueden guardar ahora: lo que haya llegado sigue pendiente y no se pierde."
    /** Código de lo que se leyó pero no se pudo escribir en el archivo: el recordatorio sigue pendiente y se reintenta. */
    internal const val NOT_SAVED = "sin-guardar"

    /** Bandeja «Vaciar mi mente»: lo que se dicta a Siri o deja un atajo en «AllThis · Bandeja». */
    val bandeja = InboxSpec("bandeja", "AllThis · Bandeja", "Apuntes para «Vaciar mi mente» (Siri, Atajos)", setOf("captura", InboxParser.TEXT)) { store, m ->
        val text = (m.link as? Incoming.Capture)?.text
            ?: listOf(m.fields["texto"] ?: m.fields["text"], m.fields["url"] ?: m.fields["enlace"]).filter { !it.isNullOrBlank() }.joinToString("\n")
        val clean = IncomingLinks.clean(text, IncomingLinks.MAX_TEXT, multiline = true)
        if (clean.isBlank()) InboxOutcome.Discarded("vacio")
        else { store.captureInbox(clean); InboxOutcome.Saved("apuntado") }
    }

    /**
     * Buzones de la app. Las zonas siguientes añaden aquí el suyo (gastos, coche…), una línea cada una. El orden importa solo
     * para repartir un tipo que no es de la lista donde llegó: gana el primero que lo acepta.
     */
    private val builtIn: MutableList<InboxSpec> = mutableListOf(bandeja, ExpenseCapture.inbox, CarLog.inbox)

    fun specs(): List<InboxSpec> = builtIn.toList()
    fun spec(key: String): InboxSpec? = builtIn.firstOrNull { it.key == key }

    /** Registra (o cambia) un buzón en tiempo de ejecución. */
    fun register(spec: InboxSpec) { builtIn.removeAll { it.key == spec.key }; builtIn += spec }

    private val _status = MutableStateFlow(InboxStatus())
    val status: StateFlow<InboxStatus> = _status

    private var running = false
    private var again: AppTrigger? = null
    /** Quien pidió una revisión mientras otra estaba en marcha: recibe el resultado de la vuelta siguiente. */
    private val waiting = mutableListOf<(InboxStatus) -> Unit>()
    /** Solo en memoria: id del recordatorio → tipo, de los últimos tratados en esta sesión (para que «Probar» mire la suya). */
    private val handled = LinkedHashMap<String, String>()
    private const val MAX_HANDLED = 50

    // ── Huellas para no repetir ──

    private fun hash(s: String): String = Sha256.digest(s.encodeToByteArray()).take(6).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** «huella del id:huella del contenido». Sin fecha de creación, el contenido no cuenta (dos iguales serían el mismo). */
    fun fingerprint(item: InboxItem): String {
        val idKey = hash("i|" + item.id)
        val contentKey = if (item.createdAt > 0) hash("c|" + Norm.text(item.title) + "|" + Norm.text(item.notes) + "|" + item.createdAt / 1000) else "-"
        return "$idKey:$contentKey"
    }

    /**
     * Marca que se añade a la huella («…:c») cuando el buzón pidió vaciar las notas: si la primera vez no se pudo completar, al
     * volver a salir se vacían igual (lo sensible no se queda en Recordatorios ni en iCloud).
     */
    internal const val CLEAR_MARK = "c"

    /** La huella guardada que coincide (el id **o**, con fecha, el contenido y la hora de creación), o null si es nuevo. */
    fun seenEntry(seen: Collection<String>, item: InboxItem): String? {
        val (i, c) = fingerprint(item).split(':')
        return seen.lastOrNull { s -> val parts = s.split(':'); parts[0] == i || (c != "-" && parts.getOrElse(1) { "-" } == c) }
    }

    /** ¿Ya se procesó? */
    fun seen(seen: Collection<String>, item: InboxItem): Boolean = seenEntry(seen, item) != null

    /** ¿Esa huella pedía vaciar las notas? */
    internal fun wantsClear(entry: String): Boolean = entry.split(':').getOrNull(2) == CLEAR_MARK

    /**
     * Título sin datos para un recordatorio que se completa vaciándolo (revisión del 10-dic): `AT|coche|fin|43,26|-2,93`, un enlace
     * `allthis://…?lat=…` o un texto suelto en el título llevan los datos ahí, no en las notas, y se quedarían en Recordatorios y en
     * iCloud. Se cambian por `AT|<tipo>`. Null si el título no lleva nada (p. ej. `AT|coche` con el JSON en las notas).
     */
    internal fun scrubbedTitle(item: InboxItem): String? {
        val t = item.title.trim()
        if (t.isEmpty()) return null
        val msg = (InboxParser.parse(item) as? InboxParse.Ok)?.msg
        val tipo = msg?.tipo ?: t.split('|').getOrNull(1)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it.length <= 30 } ?: "mensaje"
        val carries = msg?.format == InboxFormat.TEXT || "://" in t || t.startsWith("allthis:", ignoreCase = true) ||
            (t.startsWith("AT|", ignoreCase = true) && t.split('|').size > 2)
        return "AT|$tipo".takeIf { carries && it != t }
    }

    // ── Preparar, probar y leer ──

    /**
     * «Preparar»: pide el permiso de Recordatorios (solo aquí, nunca al volver a primer plano), busca o crea la lista y la guarda.
     * Dentro de LiveContainer sin la clave del permiso no se pide (iOS cerraría la app) y se explica.
     */
    fun prepare(store: Store, key: String, onResult: (String) -> Unit) {
        val spec = spec(key) ?: return onResult("Ese buzón no existe.")
        AppleReminders.blocked()?.let { return onResult(it) }
        when (AppleReminders.status()) {
            CalAccess.GRANTED -> Unit
            CalAccess.UNKNOWN -> return AppleReminders.requestAccess { ok, why ->
                if (ok) prepare(store, key, onResult) else onResult(why ?: RemindersText.explain(AppleReminders.status()))
            }
            else -> return onResult(RemindersText.explain(AppleReminders.status()))
        }
        val (list, err) = AppleReminders.ensureList(spec.listName, store.data.value.reminderListIds[key], create = true)
        if (list == null) { TechLog.event("buzon", "preparar-error", key); return onResult(err ?: "No se pudo preparar la lista «${spec.listName}».") }
        store.update { it.copy(reminderListIds = it.reminderListIds + (key to list.id)) }
        TechLog.event("buzon", "preparado", key)
        onResult("Lista «${list.title}» preparada en Recordatorios. Lo que se añada ahí entra en AllThis al abrirla o al volver a ella.")
        sync(store, AppTrigger.MANUAL)
    }

    /**
     * Lo que se enseña antes de «Preparar» la primera vez (y antes del aviso de iOS, cuyo texto habla de «Ver mis Recordatorios»):
     * qué copia el buzón a AllThis y qué hace con el recordatorio.
     */
    fun consentText(spec: InboxSpec): String =
        "Al preparar este buzón, AllThis crea la lista «${spec.listName}» en Recordatorios. Cada vez que abras AllThis o vuelvas a ella, " +
            "copiará a AllThis el título y las notas de lo que llegue a esa lista (${spec.title.replaceFirstChar { it.lowercase() }}) y lo marcará como " +
            "completado en Recordatorios, sin borrarlo. El buzón no lee ni cambia tus otras listas. Si aún no has dado el permiso de Recordatorios, iOS te lo " +
            "pedirá ahora: su texto habla de «Ver mis Recordatorios», pero el mismo permiso sirve para el buzón."

    /** Deja de leer el buzón (la lista y sus recordatorios se quedan en Recordatorios). */
    fun forget(store: Store, key: String) { store.update { it.copy(reminderListIds = it.reminderListIds - key) } }

    /**
     * «Probar»: crea en la lista un recordatorio `{"v":1,"tipo":"prueba"}` y lo lee. No guarda nada en AllThis; el recordatorio
     * queda completado en Recordatorios (no se borra).
     */
    fun test(store: Store, key: String, onResult: (String) -> Unit) {
        val spec = spec(key) ?: return onResult("Ese buzón no existe.")
        if (key !in store.data.value.reminderListIds) return onResult("Primero pulsa «Preparar».")
        if (AppleReminders.status() != CalAccess.GRANTED) return onResult(RemindersText.explain(AppleReminders.status()))
        // Primero se comprueba que la lista existe (otro iPhone, copia restaurada, lista borrada): con un id que no está, iOS
        // dejaría la prueba en la lista por defecto de la persona, que el buzón no lee.
        val listId = resolveList(store, spec)
            ?: return onResult("La lista «${spec.listName}» ya no está en Recordatorios. Pulsa «Preparar otra vez» antes de probar.")
        // «n»: la hora en ms, para que dos pruebas seguidas no parezcan la misma (la huella compara el contenido y el segundo).
        val (id, err) = AppleReminders.add(listId, "Prueba de AllThis", null, null, """{"v":1,"tipo":"prueba","n":"${Store.now()}"}""")
        if (id == null) return onResult(err ?: "No se pudo crear el recordatorio de prueba.")
        sync(store, AppTrigger.MANUAL) { st ->
            // Solo cuenta esta prueba (por su id), no una de antes que siga en el historial. «-»: llegó como repetida y se completó.
            val ok = handled[id] == InboxParser.TEST || handled[id] == "-"
            onResult(if (ok) "La prueba ha llegado desde «${spec.listName}» y se ha marcado como completada en Recordatorios. No se ha guardado nada en AllThis."
                else st.lists[key]?.error ?: "La prueba no ha llegado todavía. Vuelve a intentarlo en unos segundos.")
        }
    }

    /**
     * Lee los buzones preparados. Sin permiso concedido no pide nada: solo lee si ya se concedió. Si ya se está leyendo, se vuelve a
     * leer al terminar (p. ej. al volver a primer plano y cambiar Recordatorios a la vez).
     */
    fun sync(store: Store, trigger: AppTrigger, onDone: ((InboxStatus) -> Unit)? = null) {
        // Ya se está leyendo: se lee otra vez al terminar y quien espera recibe el resultado de esa vuelta, no el de antes.
        if (running) { again = trigger; onDone?.let { waiting += it }; return }
        val d = store.data.value
        val targets = builtIn.filter { it.key in d.reminderListIds }
        val skip = when {
            !store.canSave -> NO_DATA
            targets.isEmpty() -> NOT_READY
            AppleReminders.status() != CalAccess.GRANTED -> RemindersText.explain(AppleReminders.status())
            else -> null
        }
        if (skip != null) {
            _status.value = _status.value.copy(lastRunAt = Store.now(), trigger = trigger, skipped = skip)
            onDone?.invoke(_status.value); return
        }
        running = true
        val reports = linkedMapOf<String, InboxListReport>()
        val log = mutableListOf<InboxLogEntry>()
        fun finish() {
            running = false
            val before = _status.value.lists
            // Solo si ha pasado algo: lo que se queda pendiente (sin buzón todavía) no escribe una línea en cada revisión.
            val changed = reports.any { (k, r) -> r.saved + r.repeated + r.discarded > 0 || r.error != null || r.kept != (before[k]?.kept ?: 0) }
            if (changed) TechLog.event("buzon", "revisado",
                "${trigger.code} " + reports.entries.joinToString(" ") { (k, r) -> "$k=${r.saved}/${r.repeated}/${r.discarded}/${r.kept}" + (if (r.error != null) "!" else "") })
            _status.value = InboxStatus(Store.now(), trigger, reports, null, (log.reversed() + _status.value.log).take(MAX_LOG))
            onDone?.invoke(_status.value)
            val t = again ?: return
            again = null
            val waiters = waiting.toList(); waiting.clear()
            sync(store, t) { st -> waiters.forEach { runCatching { it(st) } } }
        }
        fun next(i: Int) {
            if (i >= targets.size) return finish()
            val spec = targets[i]
            val listId = resolveList(store, spec) ?: run {
                reports[spec.key] = InboxListReport(error = "La lista «${spec.listName}» ya no está en Recordatorios. Pulsa «Preparar» para crearla otra vez.")
                return next(i + 1)
            }
            AppleReminders.pending(listId) { items, err ->
                reports[spec.key] = if (err != null) InboxListReport(error = err)
                else runCatching { process(store, spec, items, log) }.getOrElse { InboxListReport(error = "No se pudo leer el buzón.").also { _ -> TechLog.event("buzon", "error", spec.key) } }
                next(i + 1)
            }
        }
        runCatching { next(0) }.onFailure {
            running = false; again = null; TechLog.event("buzon", "error", "sync")
            val waiters = waiting.toList(); waiting.clear()
            (listOfNotNull(onDone) + waiters).forEach { w -> runCatching { w(_status.value) } }
        }
    }

    /** Id de la lista; si el guardado ya no existe (otro iPhone, copia restaurada), se busca por título sin crear nada. */
    internal fun resolveList(store: Store, spec: InboxSpec): String? {
        val known = store.data.value.reminderListIds[spec.key] ?: return null
        val (list, _) = AppleReminders.ensureList(spec.listName, known, create = false)
        if (list != null && list.id != known) store.update { it.copy(reminderListIds = it.reminderListIds + (spec.key to list.id)) }
        return list?.id
    }

    private fun route(spec: InboxSpec, tipo: String): InboxSpec? = when {
        tipo in spec.accepts -> spec
        tipo == InboxParser.TEXT -> null
        else -> builtIn.firstOrNull { tipo in it.accepts }
    }

    private fun process(store: Store, spec: InboxSpec, items: List<InboxItem>, log: MutableList<InboxLogEntry>): InboxListReport {
        var saved = 0; var repeated = 0; var discarded = 0; var kept = 0
        for (item in items.sortedBy { it.createdAt }) {
            val now = Store.now()
            val already = seenEntry(store.data.value.inboxSeen, item)
            if (already != null) {
                // Ya se trató (quizá no se pudo completar, o iCloud le cambió el id): se completa sin volver a guardar y, si la
                // primera vez se pidió vaciar las notas, se vacían ahora.
                // Antes, que esté en el archivo: la huella puede estar solo en memoria si la primera escritura falló.
                if (!store.flush()) { kept++; log += InboxLogEntry(now, spec.key, "-", NOT_SAVED); continue }
                val again = wantsClear(already)
                AppleReminders.complete(item.id, clearNotes = again, title = if (again) scrubbedTitle(item) else null)?.let { TechLog.event("buzon", "completar-error", spec.key) }
                noteHandled(item.id, "-")
                repeated++; log += InboxLogEntry(now, spec.key, "-", "repetido"); continue
            }
            val outcome: InboxOutcome
            var tipo = "-"
            when (val p = InboxParser.parse(item)) {
                InboxParse.Empty -> outcome = InboxOutcome.Discarded("vacio")
                is InboxParse.Unsupported -> outcome = InboxOutcome.Keep("version-${p.version.coerceIn(0, 999)}")
                is InboxParse.Unreadable -> outcome = InboxOutcome.Keep(p.code)
                is InboxParse.Ok -> {
                    tipo = p.msg.tipo
                    outcome = if (tipo == InboxParser.TEST) InboxOutcome.Discarded("prueba")
                    else {
                        val target = route(spec, tipo)
                        if (target == null) InboxOutcome.Keep("sin-buzon")
                        else runCatching { target.handle(store, p.msg) }.getOrElse { InboxOutcome.Keep("error") }
                    }
                }
            }
            val clear = (outcome as? InboxOutcome.Saved)?.clearNotes == true || (outcome as? InboxOutcome.Discarded)?.clearNotes == true
            if (outcome !is InboxOutcome.Keep) {
                val fp = fingerprint(item) + if (clear) ":$CLEAR_MARK" else ""
                store.update { d -> d.copy(inboxSeen = (d.inboxSeen + fp).takeLast(MAX_SEEN)) }
                // Solo se completa lo que ya está en el archivo, con su huella. Si no se pudo escribir, el recordatorio sigue pendiente:
                // en la próxima revisión la huella evita repetirlo y, si iOS cerró AllThis entretanto, se vuelve a leer entero.
                if (!store.flush()) {
                    kept++; log += InboxLogEntry(now, spec.key, tipo, NOT_SAVED); noteHandled(item.id, tipo)
                    TechLog.event("buzon", NOT_SAVED, spec.key)
                    continue
                }
            }
            val code = when (outcome) {
                is InboxOutcome.Saved -> { saved++; outcome.code }
                is InboxOutcome.Discarded -> { discarded++; outcome.code }
                InboxOutcome.Repeated -> { repeated++; "repetido" }
                is InboxOutcome.Keep -> { kept++; outcome.code }
            }
            log += InboxLogEntry(now, spec.key, tipo, code)
            noteHandled(item.id, tipo)
            if (outcome is InboxOutcome.Keep) continue
            AppleReminders.complete(item.id, clearNotes = clear, title = if (clear) scrubbedTitle(item) else null)?.let { TechLog.event("buzon", "completar-error", spec.key) }
        }
        return InboxListReport(saved, repeated, discarded, kept)
    }

    private fun noteHandled(id: String, tipo: String) {
        handled.remove(id); handled[id] = tipo
        while (handled.size > MAX_HANDLED) handled.remove(handled.keys.first())
    }

    /**
     * ¿Es una lista-buzón? Por el id guardado o por el título (tras restaurar una copia el id puede ser de otro iPhone). Tareas y el
     * Inicio no las enseñan: sus recordatorios son mensajes para AllThis, no tareas, y marcarlos ahí los perdería.
     */
    fun isInboxList(d: AppData, listId: String, listTitle: String): Boolean =
        listId in d.reminderListIds.values || builtIn.any { it.listName == listTitle }

    /** Pruebas: vuelve al estado inicial (sin buzones registrados de más). */
    internal fun reset() {
        running = false; again = null; waiting.clear(); handled.clear(); _status.value = InboxStatus()
        builtIn.clear(); builtIn += bandeja; builtIn += ExpenseCapture.inbox; builtIn += CarLog.inbox
    }

    /** Estado de un buzón para la pantalla. */
    fun describe(d: AppData, key: String): String {
        val spec = spec(key) ?: return ""
        if (key !in d.reminderListIds) return "Sin preparar: pulsa «Preparar» para crear la lista «${spec.listName}» en Recordatorios."
        val r = _status.value.lists[key]
        return when {
            r?.error != null -> r.error
            r == null -> "Preparado: lista «${spec.listName}»."
            r.total == 0 -> "Preparado: lista «${spec.listName}». En la última revisión no había nada nuevo."
            else -> "Preparado: lista «${spec.listName}». Última revisión: ${r.saved} guardados, ${r.repeated} repetidos, ${r.discarded} descartados, ${r.kept} pendientes."
        }
    }
}

/** Qué pone en marcha una revisión. */
enum class AppTrigger(val code: String) { OPEN("abrir"), FOREGROUND("primer-plano"), REMINDERS_CHANGED("recordatorios"), MANUAL("manual"),
    /** Un rato en segundo plano que da iOS (BGAppRefreshTask, solo instalada directamente; plan 3.6). */
    BACKGROUND("segundo-plano") }

/**
 * Lo que se hace al abrir AllThis, al volver a primer plano y cuando cambia Recordatorios con la app abierta (plan 3.0 B3).
 * Primero los buzones ([Inboxes.sync]) y después los oyentes de cada zona ([add]: copia automática, recálculo de avisos…), cada uno
 * aislado: si uno falla, los demás siguen y queda un código en el registro técnico.
 */
object AppTriggers {
    private val hooks = mutableListOf<Pair<String, (Store, AppTrigger) -> Unit>>()

    /** Añade un oyente; devuelve cómo quitarlo. [name] es un código corto para el registro técnico («copia», «avisos»…). */
    fun add(name: String, hook: (Store, AppTrigger) -> Unit): () -> Unit {
        val entry = name to hook
        hooks += entry
        return { hooks.remove(entry) }
    }

    /** ¿Hay un oyente con ese nombre? (p. ej. «copia», para saber si la copia automática corre en segundo plano). */
    fun has(name: String): Boolean = hooks.any { it.first == name }

    /** «modo=livecontainer lc=3.8.0 ios=27.0» de este proceso (no cambia mientras la app está abierta), para el registro técnico. */
    private var hostDetail = ""

    /** El detalle de la instalación para el registro: modo y versiones (que [TechLog.scrub] deja tal cual). */
    internal fun hostDetail(h: HostInfo): String =
        "modo=" + h.mode.name.lowercase() + (h.hostVersion?.let { " lc=$it" } ?: "") + (h.iosVersion.takeIf { it.isNotBlank() }?.let { " ios=$it" } ?: "")

    /**
     * [onInboxes] llega cuando los buzones han terminado de leerse (es asíncrono: Recordatorios contesta después). Lo usa el rato en
     * segundo plano para recalcular los avisos y el widget con lo que haya entrado (revisión del 10-dic).
     */
    fun fire(store: Store, trigger: AppTrigger, onInboxes: ((InboxStatus) -> Unit)? = null) {
        if (trigger == AppTrigger.OPEN || trigger == AppTrigger.FOREGROUND) visits++
        if (trigger != AppTrigger.REMINDERS_CHANGED) TechLog.event("app", trigger.code, if (trigger == AppTrigger.FOREGROUND) hostDetail else "")
        // Con el iPhone ya desbloqueado: leer los datos que no se pudieron abrir y escribir lo que se quedó solo en memoria.
        runCatching { store.retryIfUnreadable(); store.flush() }
        val done: (InboxStatus) -> Unit = { st ->
            onInboxes?.invoke(st)
            if ((trigger == AppTrigger.OPEN || trigger == AppTrigger.FOREGROUND) && st.skipped == null) runCatching { afterInbox?.invoke(store) }
        }
        runCatching { Inboxes.sync(store, trigger, done) }.onFailure {
            TechLog.event("app", "fallo", "buzones")
            onInboxes?.let { cb -> runCatching { cb(Inboxes.status.value) } }
        }
        // Gastos de la acción «Registrar gasto en AllThis» (instalada directamente): archivos que dejó en segundo plano (plan 3.1).
        if (trigger != AppTrigger.REMINDERS_CHANGED) runCatching { ExpenseCapture.syncDrop(store) }.onFailure { TechLog.event("app", "fallo", "gastos") }
        // Eventos del coche de la acción «Evento del coche en AllThis» (instalada directamente, plan 3.5).
        if (trigger != AppTrigger.REMINDERS_CHANGED) runCatching { CarLog.syncDrop(store) }.onFailure { TechLog.event("app", "fallo", "coche") }
        // Tareas y el Inicio enseñan los Recordatorios: si cambian con la app abierta, se vuelven a leer.
        if (trigger == AppTrigger.REMINDERS_CHANGED && store.data.value.appleRemindersOn) runCatching { AppleRemindersFeed.refresh(store.data.value) }
        for ((name, hook) in hooks.toList()) runCatching { hook(store, trigger) }.onFailure { TechLog.event("app", "fallo", name) }
    }

    /**
     * Lo llama la app una vez al abrir su ventana: revisa ya y escucha la vuelta a primer plano y los cambios de Recordatorios.
     * Devuelve cómo dejar de escuchar.
     */
    fun start(store: Store): () -> Unit {
        runCatching { hostDetail = hostDetail(HostEnv.info()); TechLog.event("app", "inicio", hostDetail) }
        fire(store, AppTrigger.OPEN)
        val stopFg = Biometrics.onForeground { fire(store, AppTrigger.FOREGROUND) }
        val stopChanged = runCatching { AppleReminders.onChanged { fire(store, AppTrigger.REMINDERS_CHANGED) } }.getOrDefault({})
        return { stopFg(); stopChanged() }
    }

    /**
     * Al abrir o al volver, cuando los buzones han terminado: llega después que los demás oyentes. También si esta vuelta no guardó nada: pudo
     * guardarlo la de justo antes, que empezó porque cambió Recordatorios.
     */
    internal var afterInbox: ((Store) -> Unit)? = null
    /** Cuántas veces se ha abierto o se ha vuelto: lo que llega después sabe si sigue en la misma visita. */
    internal var visits = 0
        private set

    internal fun reset() { hooks.clear(); afterInbox = null; hostDetail = "" }
}
