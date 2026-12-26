package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Lo que llega desde fuera por un enlace `allthis://` (Atajos de Apple, otra app, Safari…). Nada se guarda sin que la persona lo
 * confirme, salvo el aparcamiento ([Park]), pensado para una automatización: se guarda solo si hay ubicación y siempre se enseña, con «Deshacer».
 */
sealed interface Incoming {
    /** `allthis://capturar?texto=…` → a la bandeja «Vaciar mi mente» (o a tarea, nota, cita o enlace). */
    data class Capture(val text: String) : Incoming
    /** `allthis://gasto?importe=12,50&comercio=…` → gasto rápido. [cents] es null si el importe no se entiende (se escribe a mano). */
    data class Expense(
        val cents: Long?, val merchant: String, val note: String = "", val date: String? = null, val rawAmount: String = "",
        /** Captura (10-dic): tarjeta, fuente («wallet-aviso», «transaccion», «kutxabank»…) y el texto del aviso, si venían. */
        val card: String = "", val origin: String = "", val title: String = "", val body: String = "",
        /** El aviso es una devolución («+30,00 €», «te han devuelto»): se guarda como devolución, no como gasto. */
        val refund: Boolean = false,
        /** Moneda que no es el euro («USD»): [cents] queda null y la persona escribe lo que le cobró el banco en euros. */
        val currency: String = "",
        /** Cuándo llegó (lo pone [IncomingLinks.handle]): sin fecha en el enlace, el gasto es de ese día aunque se confirme al siguiente. */
        val receivedAt: Long = 0,
    ) : Incoming
    /**
     * `allthis://aparcar[?nota=…]` → guardar dónde está aparcado el coche (p. ej. desde una automatización de Atajos al desconectar
     * CarPlay o el Bluetooth del coche). Se guarda solo si hay ubicación y se enseña siempre lo que ha pasado. [receivedAt]: cuándo
     * llegó (distingue dos enlaces iguales; lo pone [IncomingLinks.handle]).
     */
    data class Park(
        val note: String = "", val receivedAt: Long = 0,
        /** Ubicación que ya trae el enlace (`allthis://aparcar?lat=…&lon=…`, 10-dic): se guarda con ella sin pedir la del iPhone. */
        val lat: Double? = null, val lon: Double? = null,
    ) : Incoming
    /**
     * Evento del coche (10-dic, plan 3.5): `allthis://trayecto?evento=inicio|fin|ubicacion[&lat=…&lon=…]` (también `coche` y `car`) y
     * `allthis://recoger`. Se aplica con [CarLog] al momento, con la hora en que llegó ([receivedAt], lo pone [IncomingLinks.handle]);
     * «inicio» y «fin» sin ubicación piden la del iPhone (la app está abierta). Lo mismo, dentro del buzón «AllThis · Coche».
     */
    data class Car(val kind: CarEventKind, val lat: Double? = null, val lon: Double? = null, val accuracy: Int? = null, val receivedAt: Long = 0) : Incoming
    /**
     * Abrir una sección, como los accesos directos del icono de Android («Añadir», «Buscar», «Leer QR», «Traducir»):
     * `allthis://buscar`, `allthis://qr`, `allthis://traducir`, `allthis://nuevo` o `allthis://abrir?seccion=garage.fuel`.
     * [target] es el id de un nodo o «search»; no se guarda nada y las secciones protegidas siguen pidiendo Face ID.
     */
    data class Open(val target: String, val query: String = "") : Incoming
    /**
     * `allthis://fichar?accion=entrada|salida|pausa|alternar` (alias `allthis://clock`): fichar desde una automatización de Atajos
     * («Al llegar a», «Al salir de», NFC). Se aplica al momento con la hora real y se enseña con «Deshacer». [receivedAt]: cuándo
     * llegó (distingue dos enlaces iguales; lo pone [IncomingLinks.handle]).
     */
    data class Clock(val action: ClockAction, val receivedAt: Long = 0) : Incoming

    /**
     * `allthis://hecho?registro=<id>[&nota=…]` → apuntar «Hecho hoy» («Regada hoy», «Tomada hoy»…) en un registro, desde un botón
     * de la pantalla de inicio o una pegatina NFC con Atajos (9-dic, 2.ª ronda). Se confirma antes y se puede deshacer; si ya estaba
     * hecho hoy no se duplica ([DoneLinks]). [receivedAt]: cuándo llegó (distingue dos enlaces iguales; lo pone [IncomingLinks.handle]).
     */
    data class Done(val recordId: String, val note: String = "", val receivedAt: Long = 0) : Incoming
    /**
     * Algo compartido con AllThis desde otra app (10-dic, plan 3.4 «Recibir lo compartido»): un enlace web ([link]) o un archivo ya
     * copiado a `Documents/Recibido` ([file]). Llega por «Abrir con…» (instalada directamente) o por la hoja de compartir de
     * LiveContainer. No se guarda nada hasta que la persona elige qué hacer en la pantalla «Recibido».
     */
    data class Shared(val link: String? = null, val file: ReceivedFile? = null, val receivedAt: Long = 0) : Incoming
    /**
     * `allthis://copia[?destino=carpeta|drive][&forzar=1]` (10-dic): hacer la copia automática ahora desde un atajo («Hora del día»).
     * Pasa por Face ID si hay bloqueo; sin `forzar=1` solo se hace si toca.
     */
    data class Backup(val target: BackupTarget, val force: Boolean, val receivedAt: Long = 0) : Incoming
    /**
     * `allthis://accion/<acción>?…` (también `allthis://accion?tipo=<acción>&…`, 10-dic): una acción propia de AllThis ([OwnActions]):
     * gasto o ingreso, saldo, recordatorio, cuenta atrás, horas extra, aparcamiento, compra, lista de la compra, nota, alarmas o copia.
     * Es lo que usa el modo LiveContainer en lugar de las App Intents. [params] van ya limpios; la pantalla los valida con los datos de
     * ese momento y pide confirmación antes de guardar nada (las consultas se enseñan sin más).
     */
    data class Action(val code: String, val params: Map<String, String>, val receivedAt: Long = 0) : Incoming
    /** Enlace de AllThis que no se puede usar (se explica por qué; no se hace nada). */
    data class Invalid(val reason: String) : Incoming
}

/**
 * Puente para los enlaces `allthis://`: Swift (`AllThisApp.swift`, `onOpenURL`) llama a [handle] con la URL; la app de Compose
 * escucha [pending] y abre la vista previa. Todo lo que llega se trata como texto ajeno: se limita su tamaño y se quitan
 * los caracteres de control.
 */
object IncomingLinks {
    internal const val SCHEME = "allthis"
    internal const val MAX_URL = 16_384
    internal const val MAX_TEXT = 4_000
    internal const val MAX_MERCHANT = 80
    internal const val MAX_NOTE = 500
    internal const val MAX_PARK_NOTE = 120
    /** Importe más alto que se acepta por un enlace (100.000 €). */
    internal const val MAX_CENTS = 10_000_000L
    /** Destino de [Incoming.Open] para el buscador. */
    const val OPEN_SEARCH = "search"
    /** Destino de `allthis://nuevo`: «¿Qué quieres añadir?» (plan 3.6, como el «+» de la barra y el acceso del icono de Android). */
    const val OPEN_QUICK_ADD = "quickadd"
    /** Destino de `allthis://hoy`: el Inicio (vacía la pila, como la pestaña «Inicio»). */
    const val OPEN_HOME = "home"
    /** Destino de `allthis://versiones`: comprobar ya las versiones de los favoritos de File Finder (plan 3.7). */
    const val OPEN_VERSIONS = "versions"
    /** Ids de nodo que se aceptan en `allthis://abrir` («garage.fuel», «tools.qr»…). */
    private val openTarget = Regex("^[a-z]{2,12}(\\.[a-z]{2,20})?$")

    private val _pending = MutableStateFlow<Incoming?>(null)
    val pending: StateFlow<Incoming?> = _pending

    /** Lo llama Swift con la URL recibida. Devuelve false si no es un enlace de AllThis (se ignora). */
    fun handle(url: String): Boolean {
        // Lo compartido desde otras apps (10-dic): enlaces web y archivos. Se trata como texto ajeno.
        if (SharedIntake.receive(url) { _pending.value = it }) return true
        val r = parse(url) ?: return false
        // Registro técnico: solo el tipo de enlace y si es válido (nunca importes, comercios ni textos).
        runCatching { TechLog.link(r) }
        _pending.value = when (r) {
            is Incoming.Park -> r.copy(receivedAt = Store.now())
            is Incoming.Expense -> r.copy(receivedAt = Store.now())
            is Incoming.Clock -> r.copy(receivedAt = Store.now())
            is Incoming.Done -> r.copy(receivedAt = Store.now())
            is Incoming.Car -> r.copy(receivedAt = Store.now())
            is Incoming.Backup -> r.copy(receivedAt = Store.now())
            is Incoming.Action -> r.copy(receivedAt = Store.now())
            else -> r
        }
        return true
    }

    /**
     * Un enlace web que llega como actividad (`NSUserActivityTypeBrowsingWeb`), no por `onOpenURL`: es como LiveContainer entrega los
     * enlaces https compartidos desde su hoja de compartir (TweakLoader/UIKit+GuestHooks.m, `openUniversalLink`). Solo http y https;
     * lo demás se ignora. Si el mismo enlace llega dos veces seguidas (por la escena y por SwiftUI), cuenta una.
     */
    fun handleWeb(url: String): Boolean {
        val scheme = url.substringBefore(':', "").lowercase()
        if (scheme != "http" && scheme != "https") return false
        val at = Store.now()
        if (url == lastWeb && at - lastWebAt in 0 until WEB_REPEAT_MS) return true
        lastWeb = url; lastWebAt = at
        return handle(url)
    }

    private var lastWeb: String? = null
    private var lastWebAt = 0L
    private const val WEB_REPEAT_MS = 3_000L

    /** La app ya abrió la vista previa. */
    fun consume() { _pending.value = null }

    fun parse(url: String): Incoming? {
        val colon = url.indexOf(':')
        if (colon <= 0 || !url.substring(0, colon).equals(SCHEME, ignoreCase = true)) return null
        if (url.length > MAX_URL) return Incoming.Invalid("El enlace es demasiado largo; no se ha guardado nada.")
        var rest = url.substring(colon + 1).removePrefix("//")
        rest = rest.substringBefore('#')
        // «allthis://abrir/garage.fuel»: el nombre es lo de antes de la primera barra.
        val host = rest.substringBefore('?').trim('/').substringBefore('/').lowercase()
        val query = params(rest.substringAfter('?', ""))
        fun get(vararg names: String): String? = names.firstNotNullOfOrNull { n -> query[n]?.takeIf { it.isNotBlank() } }
        return when (host) {
            "capturar", "capture", "bandeja", "apuntar" -> {
                val text = listOfNotNull(get("texto", "text", "t"), get("url", "enlace", "link")).joinToString("\n")
                val clean = clean(text, MAX_TEXT, multiline = true)
                if (clean.isBlank()) Incoming.Invalid("No llegó ningún texto. El atajo debe abrir allthis://capturar?texto= seguido del texto.") else Incoming.Capture(clean)
            }
            "gasto", "expense", "pago", "aviso" -> {
                var raw = get("importe", "amount", "cantidad").orEmpty()
                var merchant = clean(get("comercio", "merchant", "tienda").orEmpty(), MAX_MERCHANT, multiline = false)
                val note = clean(get("nota", "concepto", "note").orEmpty(), MAX_NOTE, multiline = false)
                val date = get("fecha", "date")?.let { BankCsv.date(it.take(30)) }
                val card = clean(get("tarjeta", "card").orEmpty(), 40, multiline = false)
                val origin = clean(get("origen", "fuente", "app").orEmpty(), 30, multiline = false)
                val title = clean(get("titulo", "title").orEmpty(), 200, multiline = false)
                val subtitle = clean(get("subtitulo", "subtitle").orEmpty(), 200, multiline = false)
                val body = clean(get("cuerpo", "texto", "mensaje", "body").orEmpty(), 1_000, multiline = true)
                // Moneda (revisión del 10-dic): la del importe («$9.99») o la que venga aparte («moneda=USD»). El gasto rápido guarda en
                // euros: con otra moneda no se rellena el importe (se escribe lo que cobró el banco en euros).
                val given = CaptureAmount.currencyOf(get("moneda", "currency").orEmpty())
                var currency = CaptureAmount.field(raw)?.let { if (it.explicit) it.currency else given.ifBlank { "EUR" } } ?: given
                var refund = false
                // Captura (10-dic): un aviso del banco o de Wallet sin importe suelto se lee con las plantillas para rellenar la vista previa.
                if ((raw.isBlank() || merchant.isBlank()) && (title.isNotBlank() || subtitle.isNotBlank() || body.isNotBlank())) {
                    val src = CaptureSource.normalize(origin.ifBlank { if (host == "aviso") CaptureSource.BANK else "" }, true, raw.isNotBlank())
                    when (val r = CaptureTemplates.parse(CaptureInput(src, CaptureVia.LINK, title, subtitle, body, raw, merchant, card, at = 0, currency = given))) {
                        is CaptureParse.Payment -> {
                            // Un pago rechazado o anulado no es un gasto; una devolución se guarda como devolución.
                            if (r.declined) return Incoming.Invalid("El aviso dice que el pago se rechazó o se anuló: no hay gasto que guardar.")
                            refund = r.refund
                            if (raw.isBlank()) { raw = Format.money(r.cents).removeSuffix(" €") + if (r.currency == "EUR") "" else " ${r.currency}"; currency = r.currency }
                            if (merchant.isBlank()) merchant = r.merchant
                        }
                        is CaptureParse.Skip -> if (raw.isBlank() && r.code in setOf("sensible", "no-es-un-pago", "no-es-un-gasto"))
                            return Incoming.Invalid("${CaptureOutcome.label(r.code)}. No hay gasto que guardar.")
                    }
                }
                val foreign = currency.isNotBlank() && currency != "EUR"
                Incoming.Expense(if (foreign) null else amount(raw), merchant, note, date, clean(raw, 40, multiline = false), card, origin, title, body,
                    refund = refund, currency = if (foreign) currency else "")
            }
            "aparcar", "aparcamiento", "parking", "park" -> {
                val p = CarLog.position(query)
                Incoming.Park(clean(get("nota", "note", "texto").orEmpty(), MAX_PARK_NOTE, multiline = false), lat = p?.lat, lon = p?.lon)
            }
            // Coche (10-dic, plan 3.5): inicio y fin de trayecto, ubicación y recoger. Coma o punto decimal; fuera de rango o 0,0 no vale.
            "trayecto", "coche", "car", "recoger" -> {
                val raw = if (host == "recoger") "recoger" else get("evento", "event", "e", "accion").orEmpty()
                val kind = CarEventKind.of(raw)
                val p = CarLog.position(query)
                when {
                    kind == null -> Incoming.Invalid("«${clean(raw, 30, false)}» no es un evento del coche. Usa evento=inicio, fin o ubicacion.")
                    kind == CarEventKind.LOCATION && p == null -> Incoming.Invalid("Falta la ubicación (lat y lon) o no es válida; no se ha guardado nada.")
                    else -> Incoming.Car(kind, p?.lat, p?.lon, CarLog.accuracy(query))
                }
            }
            // Fichar desde Atajos (9-dic): entrada, salida, pausa o alternar; sin acción, alterna.
            "fichar", "fichaje", "clock" -> {
                val raw = get("accion", "acción", "action", "a")
                ClockLinks.parseAction(raw)?.let { Incoming.Clock(it) }
                    ?: Incoming.Invalid("«${clean(raw.orEmpty(), 30, false)}» no es una acción de fichaje. Usa accion=entrada, salida, pausa o alternar.")
            }
            "hecho", "hecha", "done" -> {
                val id = get("registro", "id", "record").orEmpty().trim()
                when {
                    id.isEmpty() -> Incoming.Invalid("Falta el registro. Copia el enlace desde la ficha de la planta, rutina o pastilla (botón «Crear atajo para esto»).")
                    !DoneLinks.idShape.matches(id) -> Incoming.Invalid("El enlace no apunta a ningún registro de AllThis; no se ha apuntado nada.")
                    else -> Incoming.Done(id, clean(get("nota", "note", "texto").orEmpty(), MAX_PARK_NOTE, multiline = false))
                }
            }
            // Accesos rápidos (los del icono en Android y en el iPhone, o un atajo de la pantalla de inicio).
            // 10-dic (plan 3.7): allthis://buscar?q=… abre el buscador con esa búsqueda (solo texto, recortado).
            "buscar", "search" -> Incoming.Open(OPEN_SEARCH, clean(get("q", "texto", "query").orEmpty(), 80, multiline = false))
            // Capturas nuevas (plan 3.7): el activador «Captura de pantalla» de Atajos (iOS 27) abre allthis://capturas?nuevas=1.
            "capturas", "screenshots" -> Incoming.Open(ShotInbox.NODE, if (get("nuevas", "new") != null) "nuevas" else "")
            // Versiones de File Finder (plan 3.7): comprueba ya los favoritos y abre File Finder.
            "versiones", "updates" -> Incoming.Open(OPEN_VERSIONS)
            "qr", "leerqr", "leer-qr" -> Incoming.Open("tools.qr")
            "traducir", "translate" -> Incoming.Open("tools.translate")
            // 10-dic (plan 3.6): «Añadir» abre «¿Qué quieres añadir?», como en Android; la bandeja sigue en allthis://abrir?seccion=mind.inbox.
            "nuevo", "anadir", "añadir", "add" -> Incoming.Open(OPEN_QUICK_ADD)
            "hoy", "inicio", "today", "home" -> Incoming.Open(OPEN_HOME)
            // Automatización «Hora del día» de Atajos (plan 3.2 b, 10-dic): abrir AllThis ya pone los avisos al día (al abrir y al volver a
            // primer plano se recalculan); se abre Tareas, donde se ve lo que sigue insistiendo.
            "reprogramar", "reschedule" -> Incoming.Open("agenda.reminders")
            // Copia automática desde un atajo (10-dic, plan 3.4).
            "copia", "backup" -> {
                val raw = get("destino", "target", "a").orEmpty().trim().lowercase()
                val target = when (raw) { "", "todo", "all" -> BackupTarget.ALL; "carpeta", "folder" -> BackupTarget.FOLDER; "drive", "google" -> BackupTarget.DRIVE; else -> null }
                val force = get("forzar", "force")?.trim()?.lowercase() in setOf("1", "si", "sí", "true")
                if (target == null) Incoming.Invalid("«${clean(raw, 30, false)}» no es un destino de copia. Usa destino=carpeta o destino=drive (o nada, para los dos).")
                else Incoming.Backup(target, force)
            }
            // Acciones propias de AllThis (10-dic, Centro de automatizaciones): las mismas que las App Intents.
            "accion", "acción", "action", "acciones" -> {
                val path = rest.substringBefore('?').trim('/').substringAfter('/', "")
                val raw = path.ifBlank { get("tipo", "accion", "acción", "action").orEmpty() }
                val code = OwnActions.codeOf(raw)
                if (code == null) Incoming.Invalid(if (raw.isBlank()) "Falta la acción. Ejemplo: allthis://accion/nota?texto=Hola" else "«${clean(raw, 30, false)}» no es una acción de AllThis. Las que hay: ${OwnActions.codes.joinToString(", ")}.")
                else {
                    // Se guarda también el nombre con el que llegó («ingreso» dice el tipo de movimiento si no viene tipo=).
                    // Con la acción en «tipo=», ese parámetro es la acción y no el tipo de movimiento.
                    val p = query.filterKeys { path.isNotBlank() || it !in setOf("tipo", "accion", "acción", "action") }.mapValues { (_, v) -> clean(v, MAX_TEXT, multiline = true) }.filterValues { it.isNotBlank() }
                    Incoming.Action(code, if (Norm.text(raw) == "ingreso" && "tipo" !in p) p + ("tipo" to "ingreso") else p)
                }
            }
            "abrir", "open", "ir" -> {
                val target = (get("seccion", "sección", "section", "nodo") ?: rest.substringBefore('?').trim('/').substringAfter('/', "")).trim().lowercase()
                if (target.isEmpty()) Incoming.Invalid("Falta la sección. Ejemplo: allthis://abrir?seccion=garage.fuel")
                else if (!openTarget.matches(target)) Incoming.Invalid("«${clean(target, 40, false)}» no es una sección de AllThis.")
                else Incoming.Open(target)
            }
            else -> Incoming.Invalid("AllThis no sabe qué hacer con «${clean(host, 40, false)}». Usa allthis://capturar, allthis://gasto, allthis://aparcar, allthis://trayecto, allthis://fichar, allthis://hecho, allthis://buscar, allthis://qr, allthis://traducir, allthis://nuevo, allthis://copia, allthis://accion/…, allthis://hoy o allthis://abrir?seccion=….")
        }
    }

    /** «12,50», «12.50 €», «€12.50», «EUR 1.234,56», «-12,50» → céntimos positivos; null si no se entiende o es absurdo. */
    private val amountShape = Regex("^[-+−]?(\\d{1,3}(\\.\\d{3})+(,\\d{1,2})?|\\d{1,3}(,\\d{3})+(\\.\\d{1,2})?|\\d+([.,]\\d{1,2})?)$")

    internal fun amount(raw: String): Long? {
        val t = raw.take(40).replace("€", "").replace("EUR", "", ignoreCase = true).replace("$", "").replace("£", "")
            .replace(" ", "").replace(" ", "").replace(" ", "").trim()
        // Solo formas claras: «12», «12,5», «1.234,56», «1,234.56» (con signo delante si acaso).
        if (!amountShape.matches(t)) return null
        val cents = BankCsv.amount(t) ?: return null
        val a = if (cents < 0) -cents else cents
        return a.takeIf { it in 1..MAX_CENTS }
    }

    /** Parámetros de la consulta ya descodificados (el primero de cada nombre). */
    internal fun params(q: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        if (q.isEmpty()) return out
        for (part in q.split('&').take(50)) {
            if (part.isEmpty()) continue
            val k = decode(part.substringBefore('=')).lowercase().take(30)
            val v = decode(part.substringAfter('=', ""))
            if (k !in out) out[k] = v
        }
        return out
    }

    /**
     * Descodifica %XX (UTF-8) y «+» como espacio si [plusIsSpace] (NSURLComponents, que usa LiveContainer, no lo hace). Las
     * secuencias rotas se dejan tal cual; los bytes no válidos se cambian por �.
     */
    internal fun decode(s: String, plusIsSpace: Boolean = true): String {
        if ('%' !in s && ('+' !in s || !plusIsSpace)) return s
        val bytes = ArrayList<Byte>(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '+' && plusIsSpace -> { bytes += ' '.code.toByte(); i++ }
                c == '%' && i + 2 < s.length && hex(s[i + 1]) >= 0 && hex(s[i + 2]) >= 0 -> {
                    bytes += ((hex(s[i + 1]) shl 4) or hex(s[i + 2])).toByte(); i += 3
                }
                else -> { c.toString().encodeToByteArray().forEach { bytes += it }; i++ }
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    private fun hex(c: Char): Int = when (c) { in '0'..'9' -> c - '0'; in 'a'..'f' -> c - 'a' + 10; in 'A'..'F' -> c - 'A' + 10; else -> -1 }

    /** Quita caracteres de control (salvo saltos de línea si [multiline]), compacta espacios y recorta a [max]. */
    internal fun clean(s: String, max: Int, multiline: Boolean): String {
        val t = s.replace("\r\n", "\n").replace('\r', '\n').filter { ch ->
            when {
                ch == '\n' -> true
                ch == '\t' -> true
                ch.isISOControl() -> false
                // Caracteres invisibles de dirección del texto (se usan para disfrazar enlaces).
                ch in '‪'..'‮' || ch in '⁦'..'⁩' || ch == '‎' || ch == '‏' -> false
                else -> true
            }
        }.replace('\t', ' ')
        val lines = (if (multiline) t.split('\n') else listOf(t.replace('\n', ' '))).map { it.replace(Regex(" {2,}"), " ").trim() }
        val joined = lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
        return if (joined.length > max) joined.take(max).trimEnd() else joined
    }

    /** Enlace de AllThis para abrir desde LiveContainer (`livecontainer://open-url?url=` + la URL en Base64). */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun viaLiveContainer(url: String): String {
        val b64 = kotlin.io.encoding.Base64.encode(url.encodeToByteArray())
        return "livecontainer://open-url?url=" + b64.replace("+", "%2B").replace("/", "%2F").replace("=", "%3D")
    }

    /**
     * Enlace de lanzamiento de LiveContainer (10-dic): abre AllThis aunque esté cerrada o haya otra app abierta en LiveContainer, y le
     * entrega [url]. Formato de LiveContainer (`LCSharedUtils.launchToGuestAppWithURL`, `UIKit+GuestHooks.m`):
     * `livecontainer://livecontainer-launch?bundle-name=…&container-folder-name=…&open-url=<Base64 estándar>`. LiveContainer lee
     * open-url con `NSURLComponents.queryItems` y `initWithBase64EncodedString:options:0`: Base64 estándar con «=» y sin saltos de
     * línea; aquí además van escapados «+», «/» y «=» (%2B, %2F, %3D). Nunca se añade `jit=true`.
     * [viaLiveContainer] (open-url) queda como plan B: entrega el enlace a la app que esté abierta en LiveContainer, sea cual sea.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun viaLiveContainerLaunch(url: String, bundleName: String, containerFolder: String? = null, scheme: String = LcLaunch.SCHEME): String {
        val b64 = kotlin.io.encoding.Base64.encode(url.encodeToByteArray())
        val folder = containerFolder?.takeIf { it.isNotBlank() }?.let { "&container-folder-name=" + encodeValue(it) }.orEmpty()
        return "$scheme://${LcLaunch.HOST}?bundle-name=${encodeValue(bundleName)}$folder&open-url=" +
            b64.replace("+", "%2B").replace("/", "%2F").replace("=", "%3D")
    }

    /**
     * Lee un enlace de lanzamiento pegado (el «Copy Launch URL» de LiveContainer, que no lleva open-url, o uno nuestro). Null si
     * no lo es. Se aceptan otros esquemas de LiveContainer («livecontainer2»…) y se conservan, para abrir siempre el mismo.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun parseLaunchUrl(pasted: String): LcLaunch? {
        val t = pasted.trim()
        if (t.length > MAX_URL || t.any { it.isISOControl() || it == ' ' }) return null
        val colon = t.indexOf("://")
        if (colon <= 0) return null
        val scheme = t.substring(0, colon).lowercase()
        if (!LcLaunch.schemeShape.matches(scheme)) return null
        val rest = t.substring(colon + 3)
        if (!rest.substringBefore('?').trim('/').equals(LcLaunch.HOST, ignoreCase = true)) return null
        val raw = linkedMapOf<String, String>()
        for (part in rest.substringAfter('?', "").split('&').take(20)) {
            if (part.isEmpty()) continue
            val k = decode(part.substringBefore('='), plusIsSpace = false).lowercase()
            if (k !in raw) raw[k] = decode(part.substringAfter('=', ""), plusIsSpace = false)
        }
        val bundle = raw["bundle-name"]?.trim().orEmpty()
        if (bundle.isEmpty() || bundle.length > 200 || bundle.contains("..") || bundle.any { it.isISOControl() }) return null
        val folder = raw["container-folder-name"]?.trim()?.takeIf { it.isNotEmpty() && it.length <= 200 && !it.contains("..") && it.none { c -> c.isISOControl() } }
        val open = raw["open-url"]?.let { v ->
            runCatching { kotlin.io.encoding.Base64.decode(v).decodeToString(throwOnInvalidSequence = true) }.getOrNull()
        }
        return LcLaunch(scheme, bundle, folder, open)
    }

    /** Escapa un valor de la consulta (todo salvo letras, números y «-._~»). */
    internal fun encodeValue(s: String): String = buildString {
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '.' || ch == '_' || ch == '~') append(ch)
            else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
        }
    }
}

/** Un enlace de lanzamiento de LiveContainer ya leído ([IncomingLinks.parseLaunchUrl]). */
data class LcLaunch(val scheme: String, val bundleName: String, val containerFolder: String?, val openUrl: String?) {
    companion object {
        internal const val SCHEME = "livecontainer"
        internal const val HOST = "livecontainer-launch"
        internal val schemeShape = Regex("^livecontainer[a-z0-9]{0,8}$")
    }
}
