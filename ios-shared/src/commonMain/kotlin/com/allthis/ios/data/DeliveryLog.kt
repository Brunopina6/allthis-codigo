package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Programado no es entregado (fase 5, 15-dic). iOS no avisa a la app cuando entrega un aviso con ella cerrada. Solo consta la entrega si
// el aviso sigue en el Centro de notificaciones, si llega con AllThis abierta o si la persona lo toca. Lo demás se dice: sin comprobar.

/** Aviso que consta en iOS. [exact]: [at] es la hora para la que se programó (la lleva el propio aviso); si no, solo cuándo llegó. */
data class ShownNotice(val at: Long, val exact: Boolean)

/** Lo que iOS dice ahora de los avisos de AllThis, sin preguntar nada. null = iOS no lo dice. */
data class NotifyEnvironment(
    val permission: Boolean? = null,
    val banners: Boolean? = null,
    val sound: Boolean? = null,
    val lockScreen: Boolean? = null,
    val center: Boolean? = null,
    /** «Resumen programado» de iOS: los avisos normales esperan a su hora. */
    val summary: Boolean? = null,
    val lowPower: Boolean? = null,
    /** Avisos de AllThis que están en el Centro de notificaciones, por identificador. */
    val delivered: Map<String, ShownNotice> = emptyMap(),
)

/** Un aviso con hora: cuándo tocaba y, si consta, cuándo se comprobó su entrega (ms). Sin título ni texto. */
@Serializable
data class DeliveryEntry(val id: String, val at: Long, val confirmedAt: Long = 0)

@Serializable
data class DeliveryJournal(val entries: List<DeliveryEntry> = emptyList())

data class DeliveryCounts(val scheduled: Int, val confirmed: Int, val unknown: Int, val lastConfirmedAt: Long)

object DeliveryLog {
    internal const val fileName = "avisos-entrega.json"
    /** Avisos pasados que se recuerdan. */
    internal const val KEEP = 40
    /** Un aviso puede constar en iOS un momento antes de la hora apuntada. */
    private const val EARLY_MS = 5_000L
    /** Lo que puede tardar en constar un aviso del que solo se sabe cuándo llegó (los que se repiten y la prueba). */
    private const val LATE_MS = 120_000L
    /** Dato del aviso con la hora para la que se programó: distingue dos programaciones con el mismo identificador. */
    internal const val AT_KEY = "allthis.at"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _log = MutableStateFlow(DeliveryJournal())
    val log: StateFlow<DeliveryJournal> get() { ensureLoaded(); return _log }
    private var loaded = false
    /** ¿Se ha podido leer lo guardado? Si no (iPhone bloqueado), que esté vacío no significa nada. */
    internal val ready: Boolean get() { ensureLoaded(); return loaded }

    /** El plan nuevo sustituye a lo que aún no ha llegado; lo pasado se conserva. Los avisos por lugar no tienen hora y no entran. */
    internal fun planned(j: DeliveryJournal, list: List<DeliveryEntry>, now: Long): DeliveryJournal {
        // El aviso de prueba no es del plan: si aún no ha llegado, sigue pendiente en iOS y aquí.
        val test = j.entries.filter { it.id == NotifyCheck.TEST_ID && it.at > now && it.confirmedAt == 0L }
        val past = j.entries.filter { it.at <= now || it.confirmedAt > 0 }.sortedByDescending { it.at }.take(KEEP)
        val known = past.map { it.id to it.at }.toSet()
        return DeliveryJournal(past + test + list.filter { it.at > now && (it.id to it.at) !in known })
    }

    /**
     * Marca como entregada la ocurrencia de cada aviso de [shown]. Con hora programada, solo vale la misma hora, sin margen: mover un
     * aviso un minuto es otra programación. Si solo se sabe cuándo llegó, vale si cuadra con una única ocurrencia. Si no, no se marca.
     */
    internal fun confirmed(j: DeliveryJournal, shown: Map<String, ShownNotice>, now: Long): DeliveryJournal {
        if (shown.isEmpty()) return j
        val hit = shown.mapNotNull { (id, s) ->
            j.entries.filter { it.id == id && it.at <= now + EARLY_MS && if (s.exact) it.at == s.at else s.at - it.at in -EARLY_MS..LATE_MS }.singleOrNull()
        }.filter { it.confirmedAt == 0L }.toSet()
        return if (hit.isEmpty()) j else DeliveryJournal(j.entries.map { if (it in hit) it.copy(confirmedAt = now) else it })
    }

    fun counts(j: DeliveryJournal, now: Long): DeliveryCounts = DeliveryCounts(
        scheduled = j.entries.count { it.at > now && it.confirmedAt == 0L },
        confirmed = j.entries.count { it.confirmedAt > 0 },
        unknown = j.entries.count { it.at <= now && it.confirmedAt == 0L },
        lastConfirmedAt = j.entries.maxOfOrNull { it.confirmedAt } ?: 0,
    )

    fun onPlanned(list: List<PlannedReminder>, now: Long = Store.now()) =
        change { planned(it, list.filter { r -> r.place == null }.map { r -> DeliveryEntry(r.id, Time.millis(r.at)) }, now) }

    /** El aviso de prueba, aceptado por iOS para dentro de [seconds] s. */
    fun onTest(seconds: Int, now: Long = Store.now()) =
        change { j -> DeliveryJournal(j.entries.filterNot { it.id == NotifyCheck.TEST_ID } + DeliveryEntry(NotifyCheck.TEST_ID, now + seconds * 1000L)) }

    fun onDelivered(shown: Map<String, ShownNotice>, now: Long = Store.now()) = change { confirmed(it, shown, now) }

    /** Pregunta a iOS qué hay en el Centro de notificaciones y lo apunta. */
    fun check(onResult: (NotifyEnvironment) -> Unit = {}) = Notifier.environment { e -> onDelivered(e.delivered); onResult(e) }

    private fun change(f: (DeliveryJournal) -> DeliveryJournal) {
        ensureLoaded()
        val next = f(_log.value)
        if (next == _log.value) return
        _log.value = next
        // Con el iPhone bloqueado no se pudo leer el archivo: no se escribe encima.
        if (loaded) runCatching { LocalFiles.write(fileName, json.encodeToString(DeliveryJournal.serializer(), next)) }
    }

    private fun ensureLoaded() {
        if (loaded) return
        val text = try { LocalFiles.read(fileName) } catch (e: Exception) { return }
        if (text.isNullOrBlank()) { loaded = true; return }
        val disk = runCatching { json.decodeFromString(DeliveryJournal.serializer(), text) }.getOrNull()
        if (disk == null) {
            // Ilegible: se aparta tal cual antes de empezar otro. Si no se puede apartar, no se escribe encima.
            if (runCatching { LocalFiles.keepCopy(fileName, "$fileName.ilegible-${Store.now()}") }.isSuccess) loaded = true
            TechLog.event("avisos", "registro-ilegible", if (loaded) "copia=si" else "copia=no")
            return
        }
        loaded = true
        val mem = _log.value.entries
        _log.value = DeliveryJournal(mem + disk.entries.filter { d -> mem.none { it.id == d.id && it.at == d.at } })
    }

    internal fun reset() { _log.value = DeliveryJournal(); loaded = false }

    // ── Textos (solo cifras y horas) ──

    private fun whenText(ms: Long) = "${Format.date(Format.dayOf(ms))} a las ${Time.hhmm(ms)}"

    /** [scheduled]: los que faltan según el plan ([TickStatus.pending]), para que toda la tarjeta diga el mismo número. */
    fun summary(j: DeliveryJournal, now: Long, scheduled: Int? = null): String {
        val c = counts(j, now)
        return "Programados: ${scheduled ?: c.scheduled}. Entrega comprobada: ${c.confirmed}" +
            (if (c.lastConfirmedAt > 0) " (la última, el ${whenText(c.lastConfirmedAt)})" else "") + ". Sin comprobar: ${c.unknown}." +
            (if (c.unknown > 0) " Sin comprobar no significa perdido: si quitaste el aviso de la pantalla, iOS ya no se lo dice a AllThis." else "")
    }

    /** Cómo fue la última prueba; null si no hay ninguna. */
    fun testText(j: DeliveryJournal, now: Long): Pair<Boolean, String>? {
        val t = j.entries.firstOrNull { it.id == NotifyCheck.TEST_ID } ?: return null
        return when {
            t.confirmedAt > 0 -> true to "Aviso de prueba: entrega comprobada el ${whenText(t.confirmedAt)}."
            t.at > now -> true to "Aviso de prueba: programado, todavía no ha llegado su hora."
            else -> false to "Aviso de prueba: no consta su entrega. Si lo viste y lo quitaste, funciona. Si no lo viste, mira los ajustes de abajo."
        }
    }

    /** Lo que ahora mismo silencia, esconde o retrasa los avisos. */
    fun warnings(e: NotifyEnvironment): List<String> = buildList {
        if (e.permission == false) { add("iOS no deja avisar a AllThis: no llegará ninguno."); return@buildList }
        if (e.permission == null) { add("Todavía no has dado permiso de avisos."); return@buildList }
        if (e.lockScreen == false) add("No salen en la pantalla bloqueada.")
        if (e.banners == false) add("Las tiras están apagadas: no verás el aviso mientras usas el iPhone.")
        if (e.center == false) add("No se quedan en el Centro de notificaciones: AllThis no podrá comprobar su entrega.")
        if (e.sound == false) add("Llegan sin sonido.")
        if (e.summary == true) add("Están en el «Resumen programado»: iOS los retrasa hasta la hora del resumen.")
        if (e.lowPower == true) add("El modo de bajo consumo está activado: los avisos ya programados llegan, pero AllThis no se pone al día en segundo plano.")
    }

    const val FOCUS = "AllThis no puede saber si tienes un modo de concentración. Si lo usas, añade AllThis a sus apps permitidas."
}

/**
 * Recalcula los avisos desde los datos guardados. Si no se han podido leer (iPhone bloqueado o archivo dañado) **no toca nada**: con el
 * almacén vacío, el plan sale vacío y se quitarían todos los avisos y alarmas pendientes. Devuelve si lo hizo.
 */
fun Store.tickReminders(now: LocalDateTime = Format.nowLocal(), sync: ReminderSync? = null, force: Boolean = false): Boolean {
    if (!readable || (!canSave && !isNewerData)) {
        TechLog.event("avisos", "conservados", "datos-sin-abrir")
        return false
    }
    ReminderTick.run(data.value, now, sync, force)
    return true
}
