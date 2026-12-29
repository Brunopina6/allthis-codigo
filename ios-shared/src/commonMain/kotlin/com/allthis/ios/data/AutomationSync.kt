package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.toInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Centro de automatizaciones (10-dic): lo que se guarda en AppData, la red (solo las rutas permitidas por el director, con caché,
// límites de peticiones y reintentos) y la comprobación de favoritos en segundo plano. La red va detrás de [AutomationNet] (real:
// el cliente HTTP de siempre, [Http]; en las pruebas, un doble) y abrir enlaces detrás de [AutomationOpener] ([Links]).

// ───────────────────────────── Lo que se guarda (AppData.automations) ─────────────────────────────

/** Instalación iniciada desde AllThis: qué atajo, cuándo, qué versión se conocía y por dónde se abrió («icloud» o «ficha»). */
@Serializable
data class AutoInstall(val id: String, val at: Long, val version: String = "", val via: String = "")

/** «Ya lo tengo»: la persona dice que lo tiene en Atajos (AllThis no puede comprobarlo) y con qué versión. */
@Serializable
data class AutoOwned(val id: String, val at: Long, val version: String = "")

/**
 * Última versión de un atajo en RoutineHub (`versions/latest`): versión (texto libre), fecha de `Release` tal como llega, id de la
 * versión, cuándo se pidió por última vez (respondiera lo que respondiera), cuándo respondió bien y el último código HTTP. Las notas
 * del autor no se guardan (licencia): solo «Nueva versión X del <fecha>» y el enlace al historial oficial.
 */
@Serializable
data class RhLatest(val id: String, val version: String = "", val release: String = "", val versionId: String = "", val requestedAt: Long = 0, val okAt: Long = 0, val status: Int = 0)

/** Tema del foro de Automators: solo lo que permite la decisión del director (estadísticas del foro, no descargas). */
@Serializable
data class ForumTopic(val id: Long, val title: String, val author: String = "", val createdAt: String = "", val lastPostedAt: String = "",
                      val views: Long = 0, val likes: Long = 0, val replies: Long = 0)

/** Caché del foro: recientes, populares y más vistos del mes, con la fecha de la última actualización que respondió. */
@Serializable
data class ForumCache(val latest: List<ForumTopic> = emptyList(), val hot: List<ForumTopic> = emptyList(), val top: List<ForumTopic> = emptyList(), val fetchedAt: Long = 0)

/** Cambio de versión detectado (historial): atajo, versión nueva y anterior, fecha de `Release` y cuándo se vio. */
@Serializable
data class AutoChange(val id: String, val version: String, val release: String = "", val previous: String = "", val detectedAt: Long = 0)

/** Todo lo del Centro de automatizaciones (va en la copia de seguridad). */
@Serializable
data class AutomationState(
    val favorites: List<String> = emptyList(),
    /** Historial de instalaciones iniciadas (las últimas [AutomationSync.MAX_HISTORY]). */
    val installs: List<AutoInstall> = emptyList(),
    val owned: List<AutoOwned> = emptyList(),
    /** Versión que la persona tiene, por atajo (al pulsar «Ya lo tengo»). */
    val knownVersions: Map<String, String> = emptyMap(),
    /** Caché de RoutineHub por ID de RoutineHub. */
    val routinehub: Map<String, RhLatest> = emptyMap(),
    /** Última actualización de RoutineHub que llegó a preguntar (para «al entrar si la caché caducó»). */
    val rhCheckedAt: Long = 0,
    /** RoutineHub pidió esperar (429 / Retry-After): nada antes de esta hora. */
    val rhPausedUntil: Long = 0,
    val forum: ForumCache = ForumCache(),
    /** Último error de red, para enseñarlo con los datos guardados (sin datos personales). */
    val lastError: String = "",
    val lastErrorAt: Long = 0,
    /** Avisos de versiones nuevas de los favoritos (apagado por defecto). */
    val notifyFavorites: Boolean = false,
    /** Versión ya avisada por atajo (no se repite el aviso). */
    val notified: Map<String, String> = emptyMap(),
    /** Historial de cambios detectados (los últimos [AutomationSync.MAX_HISTORY]). */
    val changes: List<AutoChange> = emptyList(),
    /** Última revisión de favoritos sin la pantalla abierta (segundo plano o al abrir la app): como mucho una al día. */
    val favCheckedAt: Long = 0,
    /** Botón «Preguntar a la IA» (solo reordena los resultados locales). Apagado por defecto. */
    val aiButton: Boolean = false,
    // ── Revisión 10-dic (campos nuevos al final, con valor por defecto) ──
    /** Último intento del foro que recibió respuesta del servidor pero no los datos: no se vuelve a pedir antes de [AutomationSync.FORUM_RETRY]. */
    val forumTriedAt: Long = 0,
    /** El foro pidió esperar (429 / Retry-After): nada antes de esta hora. */
    val forumPausedUntil: Long = 0,
)

// ───────────────────────────── Configuración interna ─────────────────────────────

/**
 * Conmutadores internos (no se ven en la app). [showFigures]: enseñar las cifras de cada fuente (true de momento; el propietario
 * pedirá permiso a cada plataforma antes de vender AllThis). RSS de ShareShortcuts y Shortcuts Gallery: apagados hasta tener permiso
 * escrito (sus condiciones prohíben el uso automatizado o comercial); la lectura está hecha y probada, pero no se pide nada.
 */
object AutomationConfig {
    internal val showFigures: MutableMap<AutoSource, Boolean> = AutoSource.entries.associateWith { true }.toMutableMap()
    internal var rssShareShortcuts = false
    internal var rssShortcutsGallery = false
    internal const val RSS_SHARESHORTCUTS = "https://shareshortcuts.com/feed/"
    internal const val RSS_SHORTCUTSGALLERY = "https://shortcutsgallery.com/feed/?post_type=shortcuts"
    internal const val USER_AGENT = "AllThis"

    fun figuresOn(s: AutoStat): Boolean = showFigures[s.sourceKind] ?: true

    internal fun reset() { AutoSource.entries.forEach { showFigures[it] = true }; rssShareShortcuts = false; rssShortcutsGallery = false }
}

/** Rutas a las que puede llamar el Centro de automatizaciones. Cualquier otra se rechaza antes de salir del iPhone. */
object AutomationEndpoints {
    private val rh = Regex("^https://routinehub\\.co/api/v1/shortcuts/\\d{1,7}/versions/latest$")
    private val forumLists = setOf(
        "https://talk.automators.fm/c/shortcuts/14/l/latest.json",
        "https://talk.automators.fm/c/shortcuts/14/l/hot.json",
        "https://talk.automators.fm/c/shortcuts/14/l/top.json?period=monthly",
    )
    private val topic = Regex("^https://talk\\.automators\\.fm/t/\\d{1,9}\\.json$")

    fun allowed(url: String): Boolean = rh.matches(url) || url in forumLists || topic.matches(url) ||
        (url == AutomationConfig.RSS_SHARESHORTCUTS && AutomationConfig.rssShareShortcuts) ||
        (url == AutomationConfig.RSS_SHORTCUTSGALLERY && AutomationConfig.rssShortcutsGallery)

    val forum: List<String> get() = forumLists.toList()
    fun routinehub(id: String) = "https://routinehub.co/api/v1/shortcuts/$id/versions/latest"
    fun topic(id: Long) = "https://talk.automators.fm/t/$id.json"
    fun changelog(id: String) = "https://routinehub.co/shortcut/$id/changelog"
}

/** Red del Centro de automatizaciones (GET con User-Agent genérico). [onResult] en el hilo principal; código 0 = sin conexión. */
interface AutomationNet {
    fun get(url: String, onResult: (HttpReply) -> Unit)
}

/** La de verdad: el cliente HTTP de AllThis ([Http], URLSession en el iPhone), solo para [AutomationEndpoints]. */
object SystemAutomationNet : AutomationNet {
    override fun get(url: String, onResult: (HttpReply) -> Unit) {
        if (!AutomationEndpoints.allowed(url)) return onResult(HttpReply(-1, null))
        Http.requestFull("GET", url, mapOf("User-Agent" to AutomationConfig.USER_AGENT, "Accept" to "application/json, application/rss+xml;q=0.9"), null, onResult)
    }
}

/** Abrir enlaces fuera de AllThis (Atajos o el navegador). */
interface AutomationOpener {
    fun open(url: String)
}

object SystemAutomationOpener : AutomationOpener {
    override fun open(url: String) = Links.open(url)
}

// ───────────────────────────── Lectores ─────────────────────────────

/** Respuesta de `versions/latest` ya leída. */
data class RhParsed(val version: String, val release: String, val versionId: String)

object AutomationParsers {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    private fun JsonObject.l(k: String): Long = (this[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong() ?: 0

    /** `{"result":"success","id":…,"Version":"7.9","URL":…,"Notes":…,"Release":"November 26, 2026"}`; null si no trae versión. Las notas no se leen. */
    fun routinehub(body: String?): RhParsed? {
        val o = runCatching { json.parseToJsonElement(body ?: return null) as? JsonObject }.getOrNull() ?: return null
        val result = o.s("result")
        if (result != null && !result.equals("success", ignoreCase = true)) return null
        val v = o.s("Version") ?: o.s("version") ?: return null
        return RhParsed(v.take(40), (o.s("Release") ?: o.s("release")).orEmpty().take(40), (o.s("id")).orEmpty().take(20))
    }

    /** Lista de temas de Discourse (`topic_list.topics`, autor por `posters`/`users`). Sin fijados; como mucho [max]. */
    fun forumTopics(body: String?, catalog: AutoCatalog = AutoCatalog.bundled, max: Int = 30): List<ForumTopic>? {
        val o = runCatching { json.parseToJsonElement(body ?: return null) as? JsonObject }.getOrNull() ?: return null
        val list = (o["topic_list"] as? JsonObject)?.get("topics") as? JsonArray ?: return null
        val users = (o["users"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.associate { it.l("id") to (it.s("username") ?: "") }
        return list.mapNotNull { e ->
            val t = e as? JsonObject ?: return@mapNotNull null
            if (t.s("pinned") == "true" || t.s("pinned_globally") == "true") return@mapNotNull null
            val id = t.l("id").takeIf { it > 0 } ?: return@mapNotNull null
            val title = t.s("title") ?: return@mapNotNull null
            if (AutomationSafety.hiddenTopic(title, catalog)) return@mapNotNull null
            val op = (t["posters"] as? JsonArray)?.firstOrNull() as? JsonObject
            val replies = t.l("reply_count").takeIf { it > 0 } ?: (t.l("posts_count") - 1).coerceAtLeast(0)
            ForumTopic(id, title.take(160), op?.let { users[it.l("user_id")] }.orEmpty().take(40), t.s("created_at").orEmpty().take(24),
                t.s("last_posted_at").orEmpty().take(24), t.l("views"), t.l("like_count"), replies)
        }.take(max)
    }

    /** Enlaces de un tema (`/t/{id}.json`): los de `details.links` y los `href` de los mensajes. */
    fun topicLinks(body: String?): List<String> {
        val o = runCatching { json.parseToJsonElement(body ?: return emptyList()) as? JsonObject }.getOrNull() ?: return emptyList()
        val out = mutableListOf<String>()
        ((o["details"] as? JsonObject)?.get("links") as? JsonArray).orEmpty().forEach { (it as? JsonObject)?.s("url")?.let(out::add) }
        ((o["post_stream"] as? JsonObject)?.get("posts") as? JsonArray).orEmpty().forEach { p ->
            val cooked = (p as? JsonObject)?.s("cooked") ?: return@forEach
            Regex("href=\"([^\"]{8,400})\"").findAll(cooked).forEach { out += it.groupValues[1].replace("&amp;", "&") }
        }
        return out.distinct()
    }

    /** Elementos de un RSS 2.0 (título, enlace y fecha). Tolerante: lo que no se entiende se salta. */
    fun rss(xml: String?): List<RssEntry> {
        if (xml.isNullOrBlank()) return emptyList()
        fun tag(block: String, name: String): String? = Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(block)?.groupValues?.get(1)
            ?.replace(Regex("^<!\\[CDATA\\[(.*)]]>$", RegexOption.DOT_MATCHES_ALL), "$1")?.trim()?.takeIf { it.isNotEmpty() }
        return Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
            val b = m.groupValues[1]
            val title = tag(b, "title")?.replace("&amp;", "&") ?: return@mapNotNull null
            val link = tag(b, "link")?.let(ShortcutLinks::httpsOrNull) ?: return@mapNotNull null
            RssEntry(title.take(160), link, tag(b, "pubDate").orEmpty().take(40))
        }.take(50).toList()
    }

    private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
}

data class RssEntry(val title: String, val link: String, val pubDate: String)

/**
 * Lo que no se enseña nunca (decisión 3): los excluidos no obligatorios y la lista de bloqueo, también si llegan del foro. Revisión
 * 10-dic: antes se buscaba el nombre normalizado entero dentro del título y «Spotify to MP3» o «E-Sign No Revoke for iOS 27» se colaban;
 * ahora basta con que el título lleve todas las palabras que identifican al excluido, en cualquier orden y con cualquier unión.
 */
object AutomationSafety {
    /** Palabras sueltas o frases que bloquean un tema por sí solas («e-sign», «e sign» y «esign» son lo mismo). */
    private val blockedPatterns = listOf("apk", "unc0ver", "jailbreak", "mobilegestalt", "e ?sign", "signed installer", "sideloading", "sideload")
        .map { Regex("(^|[^a-z0-9])$it([^a-z0-9]|$)") }

    /** Palabras que no identifican a nadie («download», «to», «for», «ios»…): no cuentan al comparar nombres. */
    private val generic = setOf("download", "downloader", "downloads", "descargar", "descarga", "descargador", "to", "a", "the", "for", "de", "del",
        "para", "con", "y", "and", "no", "en", "shortcut", "shortcuts", "atajo", "atajos", "ios", "ipados", "iphone", "app", "new", "nuevo", "nueva",
        "updated", "update", "actualizado", "actualizada", "canceled", "cancelled", "cancelado", "version", "v", "free", "gratis", "by", "por")

    /** Minúsculas, sin tildes y con las uniones de una letra juntas («E-Sign» → «esign»). */
    private fun flat(s: String): String = TextNorm.normalize(s).replace(Regex("\\b([a-z])[-‐–]([a-z])"), "$1$2")

    /** Palabras que identifican un nombre: «Spotify ➤ MP3» → {spotify, mp3}; «download E-sign No Revoke» → {esign, revoke}. */
    fun significant(name: String): Set<String> = TextNorm.words(flat(name)).filter { it !in generic }.toSet()

    fun hiddenTopic(title: String, catalog: AutoCatalog): Boolean {
        val f = flat(title)
        val words = TextNorm.words(f).toSet()
        return catalog.hiddenTokenSets.any { words.containsAll(it) } || blockedPatterns.any { it.containsMatchIn(f) }
    }
}

/** Un enlace encontrado en un tema del foro, ya validado: iCloud, ficha de RoutineHub (y el atajo del catálogo, si es uno). */
data class ForumLink(val url: String, val icloud: Boolean, val routinehubId: String?, val catalogId: String?)

// ───────────────────────────── Sincronización ─────────────────────────────

object AutomationSync {
    internal const val DAY = 24L * 3600 * 1000
    internal const val FORUM_GAP = 12L * 3600 * 1000
    internal const val MAX_IDS = 25
    internal const val GAP_MS = 2_000L
    internal const val MAX_TRIES = 3
    internal const val MAX_RETRY_WAIT = 60_000L
    internal const val MAX_HISTORY = 200
    internal const val HOUR = 3600L * 1000
    /** Tras un intento del foro que el servidor contestó mal (5xx, 4xx…), espera mínima antes de otro (al entrar o al deslizar). */
    internal const val FORUM_RETRY = HOUR
    internal const val NOTICE_PREFIX = "atajos."

    /** Red y espera entre peticiones (las pruebas ponen un doble y una espera instantánea). */
    var net: AutomationNet = SystemAutomationNet
    var pause: suspend (Long) -> Unit = { delay(it) }
    var opener: AutomationOpener = SystemAutomationOpener
    /** Reloj para `Retry-After` con fecha y para la espera entre peticiones (las pruebas ponen uno de mentira). */
    var clock: () -> Long = { Store.now() }

    private val _busy = MutableStateFlow(false)
    /** Hay una actualización en curso (la pantalla enseña el indicador de deslizar). */
    val busy: StateFlow<Boolean> = _busy

    internal fun reset() { net = SystemAutomationNet; pause = { delay(it) }; opener = SystemAutomationOpener; clock = { Store.now() }; lastRhAt = 0; _busy.value = false }

    private suspend fun fetch(url: String): HttpReply = kotlinx.coroutines.suspendCancellableCoroutine { c ->
        net.get(url) { r -> if (c.isActive) c.resumeWith(Result.success(r)) }
    }

    /** Meses de las fechas HTTP (`Wed, 21 Oct 2015 07:28:00 GMT`, RFC 9110 §5.6.7). */
    private val httpMonths = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /**
     * `Retry-After` en milisegundos desde [now] (RFC 9110 §10.2.3): segundos («120») o fecha HTTP («Wed, 21 Oct 2026 07:28:00 GMT»;
     * también las formas antiguas RFC 850 y asctime). Una fecha ya pasada vale 0. Null si no se entiende (se usa la espera exponencial).
     * Revisión del 10-dic: antes solo se leían los segundos y con una fecha se reintentaba a los 2 s y a los 4 s.
     */
    internal fun retryAfterMs(h: String?, now: Long = clock()): Long? {
        val t = h?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        t.toLongOrNull()?.let { return it.takeIf { s -> s >= 0 }?.times(1000) }
        val m = Regex("(\\d{1,2})[ -]([A-Za-z]{3})[a-z]*[ -](\\d{2,4}) (\\d{2}):(\\d{2}):(\\d{2})").find(t)
            ?: Regex("([A-Za-z]{3}) +(\\d{1,2}) (\\d{2}):(\\d{2}):(\\d{2}) (\\d{4})").find(t)?.let { a ->
                val g = a.groupValues
                return httpDate(g[2], g[1], g[6], g[3], g[4], g[5])?.let { (it - now).coerceAtLeast(0) }
            } ?: return null
        val g = m.groupValues
        return httpDate(g[1], g[2], g[3], g[4], g[5], g[6])?.let { (it - now).coerceAtLeast(0) }
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    private fun httpDate(day: String, mon: String, year: String, hh: String, mm: String, ss: String): Long? {
        val month = httpMonths.indexOf(mon.lowercase()).takeIf { it >= 0 } ?: return null
        val y = year.toInt().let { if (it < 100) (if (it < 70) 2000 + it else 1900 + it) else it }
        return runCatching {
            kotlinx.datetime.LocalDateTime(y, month + 1, day.toInt(), hh.toInt(), mm.toInt(), ss.toInt())
                .toInstant(kotlinx.datetime.TimeZone.UTC).toEpochMilliseconds()
        }.getOrNull()
    }

    /**
     * Hora de la última petición a RoutineHub (en esta ejecución de la app). Revisión del 10-dic: la espera de [GAP_MS] solo se hacía
     * dentro de una misma vuelta; al abrir una ficha justo después de otra vuelta, o con la revisión de favoritos, la petición salía en
     * menos de 2 s. Ahora cualquier petición a RoutineHub espera lo que falte hasta 2 s desde la anterior, sea de la vuelta que sea.
     */
    private var lastRhAt = 0L

    /** Espera lo que falte para que pasen [GAP_MS] desde la última petición a RoutineHub y la apunta. */
    private suspend fun rhGap() {
        val since = clock() - lastRhAt
        if (lastRhAt > 0 && since < GAP_MS) pause(GAP_MS - since.coerceAtLeast(0))
    }

    /** GET con reintento exponencial (2 s, 4 s…) ante 429, 5xx o sin red, respetando `Retry-After` si no pasa de 60 s. */
    internal suspend fun fetchPolite(url: String): HttpReply {
        var wait = GAP_MS
        var last = HttpReply(0, null)
        for (attempt in 0 until MAX_TRIES) {
            last = fetch(url)
            val retry = last.status == 0 || last.status == 429 || last.status in 500..599
            if (!retry || attempt == MAX_TRIES - 1) return last
            val ra = retryAfterMs(last.headers["retry-after"])
            if (ra != null && ra > MAX_RETRY_WAIT) return last
            // Nunca menos de [GAP_MS] entre dos peticiones, aunque el servidor diga «0» o una fecha ya pasada.
            pause((ra ?: wait).coerceAtLeast(GAP_MS))
            wait *= 2
        }
        return last
    }

    /**
     * IDs de RoutineHub que se pueden pedir al actualizar (al entrar con la caché caducada o al deslizar): SOLO los que ha tocado la
     * persona (favoritos, los que tiene, los que empezó a instalar y la ficha abierta), nunca el resto del catálogo (decisión 1 del
     * director y estrategia de RoutineHub: «nunca recorrer el catálogo entero»). Revisión del 10-dic: antes se rellenaba con el resto
     * del catálogo instalable y dos deslizamientos el mismo día pedían la versión de todos los atajos.
     */
    fun candidates(st: AutomationState, catalog: AutoCatalog = AutoCatalog.bundled, opened: String? = null): List<String> {
        val byId = catalog.visible.associateBy { it.id }
        return (st.favorites + st.owned.map { it.id } + st.installs.map { it.id } + listOfNotNull(opened))
            .mapNotNull { byId[it]?.takeIf { i -> i.installable }?.routinehubId }.distinct()
    }

    /**
     * De [ids], los que llevan 24 h sin pedirse, primero los que nunca se pidieron y después los que hace más tiempo que se pidieron
     * (a igualdad, en el orden de [ids]), como mucho [MAX_IDS]. Revisión del 10-dic: con un orden fijo, si había más de 25 pendientes
     * se pedían cada día los mismos 25 y los demás nunca; así cada vuelta sigue por los que más tiempo llevan sin consultarse.
     */
    internal fun dueIds(ids: List<String>, st: AutomationState, now: Long): List<String> =
        ids.filter { it.isNotBlank() && it.length <= 7 && it.all(Char::isDigit) }.distinct()
            .filter { now - (st.routinehub[it]?.requestedAt ?: 0L) >= DAY }
            .withIndex().sortedWith(compareBy<IndexedValue<String>> { st.routinehub[it.value]?.requestedAt ?: 0L }.thenBy { it.index })
            .map { it.value }.take(MAX_IDS)

    /**
     * ¿Toca pedir el foro? Cada 12 h y, además (revisión 10-dic), nunca durante la pausa que pidió con 429 ni antes de una hora después
     * de un intento que el servidor contestó mal. Sin conexión no cuenta como intento (no llegó nada al servidor).
     */
    fun forumDue(st: AutomationState, now: Long): Boolean =
        now - st.forum.fetchedAt >= FORUM_GAP && now >= st.forumPausedUntil && now - st.forumTriedAt >= FORUM_RETRY

    /** ¿Toca actualizar al entrar? (RoutineHub cada 24 h, el foro cada 12 h si no está en pausa). */
    fun stale(st: AutomationState, now: Long): Boolean = now - st.rhCheckedAt >= DAY || forumDue(st, now)

    /** Resultado de una vuelta por RoutineHub. */
    data class RhReport(val asked: Int = 0, val ok: Int = 0, val changed: List<AutoChange> = emptyList(), val error: String? = null, val paused: Boolean = false, val due: Int = 0)

    /**
     * Pide `versions/latest` de [ids] que lleven 24 h sin pedirse, como mucho [MAX_IDS], con [GAP_MS] entre peticiones. Ante 429
     * se para y no vuelve a preguntar hasta `Retry-After` (o una hora); sin conexión, se queda con lo guardado.
     */
    suspend fun refreshRoutineHub(store: Store, ids: List<String>, now: Long = Store.now(), catalog: AutoCatalog = AutoCatalog.bundled, markChecked: Boolean = true): RhReport {
        val st0 = store.data.value.automations
        if (now < st0.rhPausedUntil) return RhReport(paused = true, error = "RoutineHub pidió esperar: se vuelve a consultar más tarde.")
        val due = dueIds(ids, st0, now)
        var asked = 0; var ok = 0; var error: String? = null; var pausedUntil = 0L
        val changes = mutableListOf<AutoChange>()
        for (id in due) {
            rhGap()
            val r = try { fetchPolite(AutomationEndpoints.routinehub(id)) } finally { lastRhAt = clock() }
            if (r.status <= 0) { error = "Sin conexión con RoutineHub."; break }
            asked++
            val parsed = if (r.status == 200) AutomationParsers.routinehub(r.body?.decodeToString()) else null
            if (parsed != null) ok++
            store.update { d ->
                val a = d.automations
                val old = a.routinehub[id]
                val item = catalog.byRoutinehub[id]
                val entry = if (parsed != null) RhLatest(id, parsed.version, parsed.release, parsed.versionId, now, now, r.status)
                    else (old ?: RhLatest(id)).copy(requestedAt = now, status = r.status)
                val previous = old?.version?.takeIf { it.isNotBlank() } ?: item?.baselineVersion.orEmpty()
                val change = if (parsed != null && previous.isNotBlank() && AutoText.normVersion(previous) != AutoText.normVersion(parsed.version) && item != null)
                    AutoChange(item.id, parsed.version, parsed.release, previous, now) else null
                if (change != null) changes += change
                // «Ya lo tengo» sin versión comprobada (revisión 10-dic): con la primera respuesta se decide cuál tiene. Si la versión
                // publicada salió el día que dijo tenerlo o antes, es la suya; si salió después, tiene la anterior (la del catálogo).
                val known = item?.let { i -> a.knownVersions[i.id]?.takeIf { it.isBlank() && parsed != null }?.let { _ ->
                    val ownedDay = a.owned.firstOrNull { it.id == i.id }?.at?.let { AutoText.firstIsoDate(Format.dayOf(it)) }
                    val release = AutoText.parseRelease(parsed!!.release)
                    val v = if (ownedDay != null && release != null && release > ownedDay) previous else parsed.version
                    i.id to v.ifBlank { parsed.version }
                } }
                d.copy(automations = a.copy(routinehub = a.routinehub + (id to entry),
                    knownVersions = if (known == null) a.knownVersions else a.knownVersions + known,
                    owned = if (known == null) a.owned else a.owned.map { o -> if (o.id == known.first && o.version.isBlank()) o.copy(version = known.second) else o },
                    changes = if (change == null) a.changes else (a.changes + change).takeLast(MAX_HISTORY)))
            }
            if (r.status == 429) {
                pausedUntil = now + (retryAfterMs(r.headers["retry-after"]) ?: HOUR).coerceAtLeast(HOUR)
                error = "RoutineHub pide esperar: se vuelve a consultar dentro de un rato."
                break
            }
            if (r.status in 500..599) { error = "RoutineHub no responde ahora (error ${r.status})."; break }
        }
        store.update { d ->
            val a = d.automations
            d.copy(automations = a.copy(
                rhCheckedAt = if (markChecked && (asked > 0 || due.isEmpty())) now else a.rhCheckedAt,
                rhPausedUntil = if (pausedUntil > 0) pausedUntil else a.rhPausedUntil,
                lastError = error ?: if (asked > 0) "" else a.lastError,
                lastErrorAt = if (error != null) now else a.lastErrorAt,
            ))
        }
        notifyChanges(store, changes, catalog)
        TechLog.event("atajos", "routinehub", "pedidos=$asked bien=$ok cambios=${changes.size}" + (error?.let { " error" } ?: ""))
        return RhReport(asked, ok, changes, error, due = due.size)
    }

    /** Avisa de las versiones nuevas de los favoritos (si la persona lo activó), una vez por versión. */
    private fun notifyChanges(store: Store, changes: List<AutoChange>, catalog: AutoCatalog) {
        val d = store.data.value
        val a = d.automations
        if (!a.notifyFavorites) return
        val fresh = changes.filter { it.id in a.favorites && a.notified[it.id] != it.version }
        if (fresh.isEmpty()) return
        val hidden = OwnNodes.SHORTCUTS in d.lockedNodes
        fresh.forEach { c ->
            val name = catalog.byId(c.id)?.name ?: c.id
            val date = AutoText.parseRelease(c.release)?.let { " del " + AutoText.date(it) }.orEmpty()
            runCatching {
                LocalNotice.post(NOTICE_PREFIX + c.id, if (hidden) "AllThis" else "Nueva versión: $name",
                    if (hidden) NodeLock.hiddenBody(OwnNodes.SHORTCUTS) else "Versión ${c.version}$date. Ábrela en el Centro de automatizaciones para verla.")
            }
        }
        store.update { x -> x.copy(automations = x.automations.copy(notified = x.automations.notified + fresh.associate { it.id to it.version })) }
    }

    /**
     * Actualiza el foro (recientes, populares y más vistos del mes) si toca ([forumDue]). Revisión 10-dic: como mucho 3 peticiones por
     * actualización de verdad (una por lista, sin reintentos: antes cada lista pasaba por [fetchPolite] y podían salir 9); ante un 429 se
     * para la tanda y no se vuelve a pedir hasta `Retry-After` (como mínimo una hora); sin conexión se para a la primera; y si el
     * servidor contesta mal, no se repite antes de [FORUM_RETRY] aunque se vuelva a entrar en el nodo.
     */
    suspend fun refreshForum(store: Store, now: Long = Store.now(), catalog: AutoCatalog = AutoCatalog.bundled): String? {
        val st0 = store.data.value.automations
        if (!forumDue(st0, now)) return null
        val got = mutableListOf<List<ForumTopic>?>()
        var offline = false
        var pausedUntil = 0L
        for ((i, url) in AutomationEndpoints.forum.withIndex()) {
            if (i > 0) pause(GAP_MS)
            val r = fetch(url)
            if (r.status <= 0) { offline = true; got += null; break }
            if (r.status == 429) {
                pausedUntil = now + (retryAfterMs(r.headers["retry-after"]) ?: HOUR).coerceAtLeast(HOUR)
                got += null; break
            }
            got += if (r.status == 200) AutomationParsers.forumTopics(r.body?.decodeToString(), catalog) else null
        }
        val any = got.any { it != null }
        val error = when {
            any -> null
            offline -> "Sin conexión con el foro de Automators."
            pausedUntil > 0 -> "El foro de Automators pide esperar: se vuelve a consultar más tarde."
            else -> "El foro de Automators no ha respondido bien."
        }
        store.update { d ->
            val a = d.automations
            val f = a.forum
            d.copy(automations = a.copy(
                forum = if (!any) f else ForumCache(got.getOrNull(0) ?: f.latest, got.getOrNull(1) ?: f.hot, got.getOrNull(2) ?: f.top, now),
                forumTriedAt = if (!any && !offline) now else a.forumTriedAt,
                forumPausedUntil = if (pausedUntil > 0) pausedUntil else a.forumPausedUntil,
                lastError = error ?: a.lastError.takeUnless { it.contains("foro") }.orEmpty(),
                lastErrorAt = if (error != null) now else a.lastErrorAt,
            ))
        }
        TechLog.event("atajos", "foro", if (any) "ok" else "error")
        return error
    }

    /** RSS de ShareShortcuts y Shortcuts Gallery: apagados por configuración; sin permiso escrito no se pide nada. */
    suspend fun rssNews(): List<RssEntry> {
        val urls = listOfNotNull(AutomationConfig.RSS_SHARESHORTCUTS.takeIf { AutomationConfig.rssShareShortcuts },
            AutomationConfig.RSS_SHORTCUTSGALLERY.takeIf { AutomationConfig.rssShortcutsGallery })
        val out = mutableListOf<RssEntry>()
        for ((i, u) in urls.withIndex()) {
            if (i > 0) pause(GAP_MS)
            val r = fetchPolite(u)
            if (r.status == 200) out += AutomationParsers.rss(r.body?.decodeToString())
        }
        return out
    }

    /**
     * Actualización completa (al entrar con la caché caducada o al deslizar): RoutineHub (según [candidates]) y el foro. Devuelve el
     * mensaje para la pantalla. Si ya hay una en curso, no empieza otra.
     */
    suspend fun refreshAll(store: Store, now: Long = Store.now(), opened: String? = null, catalog: AutoCatalog = AutoCatalog.bundled): String {
        if (_busy.value) return "Ya se está actualizando."
        _busy.value = true
        try {
            val rh = refreshRoutineHub(store, candidates(store.data.value.automations, catalog, opened), now, catalog)
            val forum = refreshForum(store, now, catalog)
            val errors = listOfNotNull(rh.error, forum)
            // El aviso de la pantalla es el de ESTA actualización (revisión 10-dic): antes un «Sin conexión» viejo se quedaba aunque
            // ahora todo hubiera ido bien (RoutineHub sin nada pendiente y el foro contestando).
            store.update { d -> d.copy(automations = d.automations.copy(lastError = errors.joinToString(" "),
                lastErrorAt = if (errors.isEmpty()) d.automations.lastErrorAt else now)) }
            return when {
                errors.isNotEmpty() -> errors.joinToString(" ") + " Se enseñan los datos guardados."
                rh.asked == 0 && rh.due == 0 && store.data.value.automations.forum.fetchedAt != now -> "Todo estaba al día (RoutineHub se consulta como mucho una vez al día por atajo)."
                rh.changed.isNotEmpty() -> "Actualizado: ${rh.changed.size} versión${if (rh.changed.size == 1) "" else "es"} nueva${if (rh.changed.size == 1) "" else "s"}."
                else -> "Actualizado."
            }
        } finally { _busy.value = false }
    }

    /**
     * Al abrir una ficha: su versión de RoutineHub si lleva más de 24 h sin consultarse (no cuenta como actualización completa). Si hay
     * otra actualización en curso (lo normal al entrar con la caché caducada), espera a que termine en vez de descartarse (revisión
     * 10-dic); si esa ya lo pidió, no se repite (como mucho una vez al día por atajo).
     */
    suspend fun refreshOne(store: Store, item: AutomationItem, now: Long = Store.now(), catalog: AutoCatalog = AutoCatalog.bundled): RhReport? {
        val id = item.routinehubId ?: return null
        if (!item.installable) return null
        while (_busy.value) _busy.first { !it }
        _busy.value = true
        try { return refreshRoutineHub(store, listOf(id), now, catalog, markChecked = false) } finally { _busy.value = false }
    }

    /** Lee un tema del foro (al abrirlo la persona) y devuelve sus enlaces de atajos ya validados; los bloqueados no salen. */
    suspend fun topicLinks(id: Long, catalog: AutoCatalog = AutoCatalog.bundled, now: Long = Store.now(), store: Store? = null): List<ForumLink>? {
        // Si el foro pidió esperar, tampoco se pide el tema (revisión 10-dic).
        if (store != null && now < store.data.value.automations.forumPausedUntil) return null
        val r = fetch(AutomationEndpoints.topic(id))
        if (r.status == 429 && store != null) {
            val until = now + (retryAfterMs(r.headers["retry-after"]) ?: HOUR).coerceAtLeast(HOUR)
            store.update { d -> d.copy(automations = d.automations.copy(forumPausedUntil = until)) }
        }
        if (r.status != 200) return null
        return AutomationParsers.topicLinks(r.body?.decodeToString()).mapNotNull { raw ->
            when (val c = ShortcutLinks.check(raw, catalog)) {
                // Deduplicación por ID de iCloud (revisión 10-dic): también con el enlace secundario. Si es un atajo del catálogo, se
                // lleva a su ficha (con su aviso y su publicación original) y nunca se abre ese enlace para instalar.
                is ShortcutLinks.Check.Icloud -> ForumLink(c.url, true, null, catalog.visible.firstOrNull { i ->
                    c.id == i.icloudUrl?.let(ShortcutLinks::icloudId) || c.id == i.icloudSecondary?.let(ShortcutLinks::icloudId)
                }?.id)
                is ShortcutLinks.Check.Trusted -> ShortcutLinks.routinehubIdOf(c.url)?.let { rid ->
                    ForumLink("https://routinehub.co/shortcut/$rid/", false, rid, catalog.byRoutinehub[rid]?.takeIf { it.status != AutoStatus.HIDDEN }?.id)
                }
                else -> null
            }
        }.distinctBy { it.url }.take(20)
    }

    /**
     * Favoritos sin la pantalla abierta (segundo plano en modo directo o al abrir la app en LiveContainer): como mucho una vez al día
     * y solo los favoritos. Devuelve si se lanza.
     */
    fun favoritesDue(st: AutomationState, now: Long): Boolean = st.favorites.isNotEmpty() && now - st.favCheckedAt >= DAY && now >= st.rhPausedUntil

    suspend fun checkFavorites(store: Store, now: Long = Store.now(), catalog: AutoCatalog = AutoCatalog.bundled): RhReport? {
        val st = store.data.value.automations
        if (!favoritesDue(st, now) || _busy.value) return null
        store.update { d -> d.copy(automations = d.automations.copy(favCheckedAt = now)) }
        val ids = st.favorites.mapNotNull { catalog.byId(it)?.takeIf { i -> i.installable }?.routinehubId }
        if (ids.isEmpty()) return null
        _busy.value = true
        try { return refreshRoutineHub(store, ids, now, catalog, markChecked = false) } finally { _busy.value = false }
    }
}

/**
 * Ganchos con la app: al abrir y al volver (los dos modos; en LiveContainer es la única forma) y en el rato en segundo plano de iOS
 * ([BackgroundRefresh.run] dispara [AppTrigger.BACKGROUND], solo con AllThis instalada directamente). Solo favoritos, una vez al día.
 */
object AutomationHooks {
    private val work = CoroutineScope(SupervisorJob() + MainPost)

    fun install(): () -> Unit = AppTriggers.add("atajos") { s, t ->
        if (t == AppTrigger.OPEN || t == AppTrigger.FOREGROUND || t == AppTrigger.BACKGROUND) start(s)
    }

    /** Lanza la revisión de favoritos si toca; devuelve si se lanzó. */
    internal fun start(store: Store, now: Long = Store.now()): Boolean {
        if (store.loadProblem != null || !AutomationSync.favoritesDue(store.data.value.automations, now)) return false
        work.launch {
            val bg = runCatching { ExtraTime.begin() }.getOrDefault(-1L)
            try { runCatching { AutomationSync.checkFavorites(store, now) } } finally { if (bg >= 0) runCatching { ExtraTime.end(bg) } }
        }
        return true
    }
}

// ───────────────────────────── Acciones de la persona ─────────────────────────────

/** Adónde lleva «Instalar»: el iCloud del autor (Atajos) o, si no hay, la publicación original en el navegador. */
data class InstallTarget(val url: String, val viaIcloud: Boolean)

object AutomationInstall {
    /** Null si el atajo no se puede instalar (bloqueado u obsoleto) o si ningún enlace pasa la validación. Nunca el iCloud secundario. */
    fun target(i: AutomationItem, catalog: AutoCatalog = AutoCatalog.bundled): InstallTarget? {
        if (!i.installable) return null
        i.icloudUrl?.let { u -> (ShortcutLinks.check(u, catalog) as? ShortcutLinks.Check.Icloud)?.let { return InstallTarget(it.url, true) } }
        return (ShortcutLinks.check(i.url, catalog) as? ShortcutLinks.Check.Trusted)?.let { InstallTarget(it.url, false) }
    }

    /**
     * «Ver publicación original»: la ficha revisada del catálogo. También para los obsoletos y bloqueados obligatorios (decisión 7: se
     * enseñan con su motivo y el enlace a la publicación, sin «Instalar»), aunque su ID de RoutineHub bloquee los enlaces que lleguen
     * del foro. Nunca para los ocultos ni para hosts fuera del catálogo.
     */
    fun originalPost(i: AutomationItem, catalog: AutoCatalog = AutoCatalog.bundled): String? {
        if (i.status == AutoStatus.HIDDEN) return null
        val url = ShortcutLinks.httpsOrNull(i.url) ?: return null
        val host = ShortcutLinks.hostOf(url) ?: return null
        return url.takeIf { host in catalog.catalogHosts }
    }
}

fun Store.toggleAutoFavorite(id: String) = update { d ->
    val a = d.automations
    d.copy(automations = a.copy(favorites = if (id in a.favorites) a.favorites - id else a.favorites + id))
}

/** Apunta «instalación iniciada» y abre el enlace. Devuelve adónde se fue (o null si no se abrió nada). */
fun Store.startAutoInstall(i: AutomationItem, now: Long = Store.now()): InstallTarget? {
    val t = AutomationInstall.target(i) ?: return null
    val version = AutomationRanking.latestVersion(i, data.value.automations.routinehub)
    update { d -> d.copy(automations = d.automations.copy(installs = (d.automations.installs + AutoInstall(i.id, now, version, if (t.viaIcloud) "icloud" else "ficha")).takeLast(AutomationSync.MAX_HISTORY))) }
    TechLog.event("atajos", "instalar", if (t.viaIcloud) "icloud" else "ficha")
    AutomationSync.opener.open(t.url)
    return t
}

/**
 * «Ya lo tengo» (o «ya no lo tengo»): solo lo que dice la persona. Revisión 10-dic: la versión se apunta solo si se sabe cuál publica
 * ahora el autor (RoutineHub respondió en las últimas 24 h, o el atajo no está en RoutineHub y solo existe la del catálogo). Si no, se
 * queda vacía y la decide la próxima respuesta de RoutineHub ([AutomationSync.refreshRoutineHub]); antes se apuntaba la del catálogo
 * y salía una «Actualización disponible» falsa cuando la persona ya había instalado la nueva.
 */
fun Store.setAutoOwned(i: AutomationItem, owned: Boolean, now: Long = Store.now()) = update { d ->
    val a = d.automations
    val version = AutomationRanking.verifiedVersion(i, a.routinehub, now)
    d.copy(automations = a.copy(
        owned = if (owned) a.owned.filter { it.id != i.id } + AutoOwned(i.id, now, version) else a.owned.filter { it.id != i.id },
        knownVersions = if (owned) a.knownVersions + (i.id to version) else a.knownVersions - i.id,
    ))
}

/**
 * Restaurar una copia (revisión 10-dic): [AutomationState] es un objeto, no un mapa, y [BackupMerge] solo lo tomaba de la copia si aquí
 * seguía como de fábrica; con entrar una vez en el nodo (un «Sin conexión» basta) se perdían los favoritos, las instalaciones y los
 * «Ya lo tengo» de la copia. Ahora se juntan campo a campo sin pisar nada de aquí: lo de la persona se une (lo de aquí gana si chocan),
 * las cachés se quedan con lo más reciente y lo que describe el estado de ESTE iPhone (pausas, últimos intentos, último error) no se toca.
 */
internal object AutomationBackup {
    /** Resultado: el estado unido y cuántos favoritos y «Ya lo tengo» nuevos llegaron de la copia. */
    class Merged(val state: AutomationState, val added: Int)

    fun merge(local: AutomationState, backup: AutomationState): Merged {
        // iPhone recién instalado: la copia entera, como el resto de ajustes que siguen de fábrica.
        if (local == AutomationState()) return Merged(backup, backup.favorites.size + backup.owned.size)
        val favs = local.favorites + backup.favorites.filter { it !in local.favorites }
        val owned = local.owned + backup.owned.filter { b -> local.owned.none { it.id == b.id } }
        val installs = (local.installs + backup.installs.filter { b -> local.installs.none { it.id == b.id && it.at == b.at } })
            .sortedBy { it.at }.takeLast(AutomationSync.MAX_HISTORY)
        val changes = (local.changes + backup.changes.filter { b -> local.changes.none { it.id == b.id && AutoText.normVersion(it.version) == AutoText.normVersion(b.version) } })
            .sortedBy { it.detectedAt }.takeLast(AutomationSync.MAX_HISTORY)
        val rh = backup.routinehub + local.routinehub.filter { (k, v) -> (backup.routinehub[k]?.requestedAt ?: -1L) <= v.requestedAt }
        val state = local.copy(
            favorites = favs,
            installs = installs,
            owned = owned,
            knownVersions = backup.knownVersions + local.knownVersions,
            routinehub = rh,
            forum = if (backup.forum.fetchedAt > local.forum.fetchedAt) backup.forum else local.forum,
            notifyFavorites = local.notifyFavorites || backup.notifyFavorites,
            notified = backup.notified + local.notified,
            changes = changes,
            aiButton = local.aiButton || backup.aiButton,
        )
        return Merged(state, (favs.size - local.favorites.size) + (owned.size - local.owned.size))
    }
}

fun Store.setAutoNotify(on: Boolean) = update { it.copy(automations = it.automations.copy(notifyFavorites = on)) }
fun Store.setAutoAiButton(on: Boolean) = update { it.copy(automations = it.automations.copy(aiButton = on)) }
