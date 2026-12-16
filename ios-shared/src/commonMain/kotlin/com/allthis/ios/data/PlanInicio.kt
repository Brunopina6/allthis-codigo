package com.allthis.ios.data

import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.ios.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

// Inicio y ajustes (plan 3.6, 10-dic): barra de pestañas, accesos rápidos, centro de permisos, pantalla privada, widget de
// Scriptable y tareas en segundo plano (solo instalada directamente). Aquí va la lógica pura; lo nativo está detrás de las
// interfaces de abajo (iOS: iosMain/InicioIos.kt; pruebas: desktopMain/InicioDesktop.kt).

// ───────────────────────────── 1. Barra de pestañas del tema ─────────────────────────────

/**
 * La barra inferior del tema en todas las pestañas, como `ThemedBottomBar` de Android: se ve cuando arriba hay la raíz de una
 * pestaña del tema elegido (o el Inicio) y se oculta en los detalles, con el teclado abierto, en una sección protegida y cerrada y
 * con la app bloqueada.
 */
object TabNav {
    /** Pantalla de cada pestaña (null = Inicio, que es la base de la pila). */
    fun screenOf(key: String): Screen? = when (key) {
        HomeLogic.TAB_AGENDA, HomeLogic.TAB_CALENDAR -> Screen.Calendar
        HomeLogic.TAB_MODULES -> Screen.AllAreas
        HomeLogic.TAB_NOTES -> Screen.Notes
        HomeLogic.TAB_TASKS -> Screen.Tasks
        HomeLogic.TAB_STATS -> Screen.HomeStats
        HomeLogic.TAB_MIND -> Screen.Area(com.allthis.core.common.modules.NodeIds.AREA_MIND)
        HomeLogic.TAB_COUNTDOWNS -> Screen.Countdown
        HomeLogic.TAB_PROFILE, HomeLogic.TAB_MORE -> Screen.Settings
        else -> null
    }

    /** Pestaña del tema [layout] cuya raíz es [s] ([HomeLogic.TAB_HOME] para el Inicio); null si [s] no es la raíz de ninguna. */
    fun tabOf(layout: HomeLayout, s: Screen): String? {
        if (s == Screen.Home) return HomeLogic.TAB_HOME
        return HomeLogic.tabs(layout).firstOrNull { it != HomeLogic.TAB_ADD && it != HomeLogic.TAB_HOME && screenOf(it) == s }
    }

    /** ¿Se ve la barra? Solo en la raíz de una pestaña y sin teclado, sin sección protegida cerrada y sin la app bloqueada. */
    fun barVisible(layout: HomeLayout, top: Screen, keyboardOpen: Boolean, guarded: Boolean, appLocked: Boolean): Boolean =
        !keyboardOpen && !guarded && !appLocked && tabOf(layout, top) != null

    /**
     * Pila al tocar la pestaña [key], como `navigateTab` de Android: «Inicio» vacía la pila (vuelve siempre a la pantalla de Inicio)
     * y las demás dejan el Inicio debajo y su raíz encima (sin apilar una pestaña sobre otra). Tocar la pestaña en la que ya se está
     * no cambia nada.
     */
    fun select(stack: List<Screen>, key: String): List<Screen> {
        if (key == HomeLogic.TAB_HOME) return listOf(Screen.Home)
        val root = screenOf(key) ?: return stack
        if (stack.lastOrNull() == root && stack.size == 2) return stack
        return listOf(Screen.Home, root)
    }

    /** Cambio de pestaña (fundido en vez de deslizar): las dos pilas son de raíces de pestaña y la pantalla de arriba cambia. */
    fun isTabSwitch(layout: HomeLayout, from: List<Screen>, to: List<Screen>): Boolean {
        val a = from.lastOrNull() ?: return false
        val b = to.lastOrNull() ?: return false
        return a != b && from.size <= 2 && to.size <= 2 && tabOf(layout, a) != null && tabOf(layout, b) != null
    }
}

// ───────────────────────────── 2. Accesos rápidos con atajos de Apple ─────────────────────────────

/** Un acceso que se puede poner en el Centro de control, la pantalla de inicio, «Tocar atrás» o Siri. */
data class QuickAccess(val key: String, val title: String, val url: String, val what: String)

/** Dónde se pone un atajo de Apple. */
enum class AccessPlace(val title: String) { CONTROL_CENTER("Centro de control y pantalla bloqueada"), HOME_SCREEN("Pantalla de inicio"), BACK_TAP("«Tocar atrás»"), SIRI("Siri") }

/**
 * Accesos rápidos (hueco 10): AllThis prepara el enlace (en LiveContainer, el de lanzamiento; instalada directamente, allthis://) y
 * la persona lo pone en un atajo «Abrir URLs». Los controles, «Tocar atrás» y Siri ejecutan ese atajo: AllThis no puede añadir sus
 * propios controles ni widgets (son extensiones; ver docs/IOS_HOME_REVIEW.md).
 */
object QuickAccesses {
    internal const val CREATE_SHORTCUT = "shortcuts://create-shortcut"

    val all = listOf(
        QuickAccess("nuevo", "Añadir", "allthis://nuevo", "Abre «¿Qué quieres añadir?» (nota, tarea, cuenta atrás, gasto…)."),
        QuickAccess("hoy", "Hoy", "allthis://hoy", "Abre el Inicio con lo de hoy, aunque estuvieras en otra pantalla."),
        QuickAccess("bandeja", "Vaciar mi mente", "allthis://abrir?seccion=mind.inbox", "Abre la bandeja para apuntar algo rápido."),
        QuickAccess("buscar", "Buscar", "allthis://buscar", "Abre el buscador de todo AllThis."),
        QuickAccess("tareas", "Tareas", "allthis://abrir?seccion=agenda.reminders", "Abre Tareas."),
        QuickAccess("qr", "Leer QR", "allthis://qr", "Abre el lector de códigos QR."),
    )

    /** Enlace para el atajo, según cómo está instalada AllThis ([InstallModes.shortcutLink]). */
    fun link(a: QuickAccess, h: HostInfo, pastedLaunchUrl: String): String = InstallModes.shortcutLink(a.url, h, pastedLaunchUrl)

    /**
     * Dentro de LiveContainer sin «Copy Launch URL» pegado y sin la carpeta de datos detectada, el enlace solo abre bien si hay un
     * único contenedor: se ofrece pegarlo.
     */
    fun suggestPaste(h: HostInfo, pastedLaunchUrl: String): Boolean =
        h.mode == InstallMode.LIVECONTAINER && IncomingLinks.parseLaunchUrl(pastedLaunchUrl) == null && (h.bundleName == null || h.containerFolder == null)

    /** Pasos para crear el atajo con el enlace (una vez por acceso). */
    fun createSteps(h: HostInfo): List<String> = listOf(
        "Pulsa «Copiar» en el acceso que quieras.",
        "Pulsa «Crear atajo» (se abre Atajos con uno nuevo) y añade la acción «Abrir URLs». Pega el enlace en ella.",
        "Ponle un nombre corto y claro, por ejemplo «Añadir en AllThis»: es el que dirás a Siri.",
    ) + when (h.mode) {
        InstallMode.LIVECONTAINER -> listOf("Al probarlo, Atajos puede preguntar si dejas abrir LiveContainer: pulsa «Permitir siempre». Se abre AllThis aunque esté cerrada.")
        InstallMode.DIRECT -> listOf("Al probarlo, Atajos puede preguntar si dejas abrir AllThis: pulsa «Permitir siempre».")
        InstallMode.UNKNOWN -> emptyList()
    }

    /** Pasos para cada sitio (nombres de iOS 18 o posterior, en español). */
    fun placeSteps(p: AccessPlace): List<String> = when (p) {
        AccessPlace.CONTROL_CENTER -> listOf(
            "Abre el Centro de control (desliza desde la esquina de arriba a la derecha).",
            "Mantén pulsado un hueco vacío o pulsa «+» arriba a la izquierda › «Añadir un control».",
            "Busca «Atajo», añádelo y elige tu atajo de AllThis.",
            "Para la pantalla bloqueada: mantén pulsada la pantalla bloqueada › «Personalizar» › «Pantalla bloqueada» y cambia uno de los dos botones de abajo por el control «Atajo».",
            "Si al tocarlo se abre la app Atajos en vez de AllThis (pasaba en iOS 26), quita el control y vuelve a ponerlo.",
        )
        AccessPlace.HOME_SCREEN -> listOf(
            "En Atajos, mantén pulsado tu atajo › «Compartir» › «Añadir a pantalla de inicio».",
            "Puedes cambiar el nombre y el icono antes de pulsar «Añadir».",
        )
        AccessPlace.BACK_TAP -> listOf(
            "Ajustes del iPhone › Accesibilidad › Tocar › «Tocar atrás».",
            "Elige «Doble toque» o «Triple toque» y, abajo del todo, tu atajo de AllThis.",
            "Dar dos o tres golpecitos en la parte de atrás del iPhone lo abre.",
        )
        AccessPlace.SIRI -> listOf(
            "Di «Oye Siri» y el nombre del atajo, por ejemplo «Oye Siri, Añadir en AllThis».",
            "No hace falta Apple Intelligence: Siri ejecuta los atajos por su nombre. AllThis no tiene órdenes propias de Siri (necesitarían una cuenta de pago).",
        )
    }
}

// ───────────────────────────── 3. Centro de permisos ─────────────────────────────

/** Estado de un permiso, leído sin preguntar nada. */
enum class PermState(val label: String) {
    GRANTED("Concedido"), LIMITED("Limitado"), DENIED("Denegado"), NOT_ASKED("Sin pedir"), RESTRICTED("Restringido"),
    NOT_NEEDED("No hace falta"), UNAVAILABLE("No disponible"), UNKNOWN("iOS no lo dice"),
}

/** Qué se puede hacer desde la fila: nada, pedirlo ahora (solo si aún no se ha preguntado) o abrir Ajustes del iPhone. */
enum class PermAction { NONE, REQUEST, OPEN_SETTINGS }

/** Lo que dice iOS de cada permiso (null = no se ha podido leer). */
data class PermSnapshot(
    val notify: PermState = PermState.UNKNOWN,
    /** Avisos urgentes (time-sensitive): true activados, false desactivados, null si iOS no lo dice. */
    val timeSensitive: Boolean? = null,
    val location: PermState = PermState.UNKNOWN,
    /** Ubicación exacta (true) o aproximada (false); null si no hay permiso. */
    val precise: Boolean? = null,
    val camera: PermState = PermState.UNKNOWN,
    val microphone: PermState = PermState.UNKNOWN,
    val speech: PermState = PermState.UNKNOWN,
    val reminders: PermState = PermState.UNKNOWN,
    val calendar: PermState = PermState.UNKNOWN,
    val motion: PermState = PermState.UNKNOWN,
    val alarms: PermState = PermState.UNKNOWN,
    val photos: PermState = PermState.UNKNOWN,
    /** «Face ID», «Touch ID», «el código del iPhone» o null si el iPhone no tiene código. */
    val biometrics: String? = null,
)

data class PermRow(val key: String, val title: String, val state: PermState, val detail: String, val action: PermAction)

/**
 * Estado de los permisos que solo sabe iOS, sin preguntar: avisos (con los urgentes), ubicación (y si es exacta), cámara, micrófono y
 * voz. Los «request…» solo se llaman si iOS aún no ha preguntado y la app que se ejecuta declara la explicación ([Permissions]).
 * Los callbacks llegan en el hilo principal.
 */
expect object PermissionProbe {
    fun read(onResult: (PermSnapshot) -> Unit)
    fun requestLocation(onResult: (PermState) -> Unit)
    fun requestCamera(onResult: (PermState) -> Unit)
    fun requestMicrophone(onResult: (PermState) -> Unit)
    fun requestSpeech(onResult: (PermState) -> Unit)
}

/**
 * Centro de permisos (hueco 19): una fila por permiso con su estado real. No vuelve a preguntar nada: solo ofrece «Pedir» si iOS aún
 * no ha preguntado y la app que se ejecuta declara la explicación (dentro de LiveContainer, la de LiveContainer; si no, iOS
 * cerraría la app), y «Abrir Ajustes» si se denegó.
 */
object Permissions {
    /** Permisos que se pueden pedir desde aquí y desde el asistente ([PermissionManager.request]). */
    internal val requestable = PermissionManager.order.toSet()

    /** Clave de Info.plist de cada permiso (null = no necesita). */
    internal val infoKey = mapOf(
        "ubicacion" to "NSLocationWhenInUseUsageDescription", "camara" to "NSCameraUsageDescription", "microfono" to "NSMicrophoneUsageDescription",
        "voz" to "NSSpeechRecognitionUsageDescription", "recordatorios" to InstallModes.REMINDERS_KEY, "calendario" to "NSCalendarsFullAccessUsageDescription",
        "movimiento" to "NSMotionUsageDescription", "alarmas" to InstallModes.ALARMS_KEY, "faceid" to "NSFaceIDUsageDescription",
        "fotos" to "NSPhotoLibraryUsageDescription",
    )

    fun fromCal(status: String): PermState = when (status) {
        CalAccess.GRANTED -> PermState.GRANTED
        CalAccess.WRITE_ONLY -> PermState.LIMITED
        CalAccess.DENIED -> PermState.DENIED
        CalAccess.RESTRICTED -> PermState.RESTRICTED
        CalAccess.UNKNOWN -> PermState.NOT_ASKED
        else -> PermState.UNKNOWN
    }

    fun fromMotion(status: String): PermState = when (status) {
        MotionAccess.GRANTED -> PermState.GRANTED
        MotionAccess.DENIED -> PermState.DENIED
        MotionAccess.RESTRICTED -> PermState.RESTRICTED
        MotionAccess.UNAVAILABLE -> PermState.UNAVAILABLE
        MotionAccess.UNKNOWN -> PermState.NOT_ASKED
        else -> PermState.UNKNOWN
    }

    fun fromPhoto(a: PhotoAccess): PermState = when (a) {
        PhotoAccess.FULL -> PermState.GRANTED
        PhotoAccess.LIMITED -> PermState.LIMITED
        PhotoAccess.DENIED -> PermState.DENIED
        PhotoAccess.RESTRICTED -> PermState.RESTRICTED
        PhotoAccess.NOT_ASKED -> PermState.NOT_ASKED
    }

    fun fromAlarm(a: AlarmAuth): PermState = when (a) {
        AlarmAuth.AUTHORIZED -> PermState.GRANTED
        AlarmAuth.DENIED -> PermState.DENIED
        AlarmAuth.NOT_DETERMINED -> PermState.NOT_ASKED
        AlarmAuth.UNAVAILABLE -> PermState.UNAVAILABLE
    }

    /** ¿La app que se ejecuta declara la explicación de [key]? (Dentro de LiveContainer, la de LiveContainer.) */
    fun declared(key: String, h: HostInfo): Boolean = infoKey[key]?.let { it in h.declared } ?: true

    private fun action(key: String, s: PermState, h: HostInfo): PermAction = when {
        s == PermState.DENIED || s == PermState.LIMITED -> PermAction.OPEN_SETTINGS
        s == PermState.NOT_ASKED && key in requestable && declared(key, h) -> PermAction.REQUEST
        else -> PermAction.NONE
    }

    private fun row(key: String, title: String, s: PermState, usedFor: String, h: HostInfo, extra: String = ""): PermRow {
        val lc = h.mode == InstallMode.LIVECONTAINER
        val detail = buildString {
            append(usedFor)
            if (extra.isNotBlank()) append(' ').append(extra)
            when {
                s == PermState.NOT_ASKED && !declared(key, h) -> append(
                    if (lc) " Esta versión de LiveContainer no declara este permiso: AllThis no lo pedirá (iOS cerraría la app)."
                    else " AllThis no declara este permiso: no se pedirá.")
                s == PermState.NOT_ASKED && key !in requestable -> append(" Se pedirá la primera vez que uses esa función.")
                s == PermState.DENIED -> append(" Para cambiarlo: Ajustes del iPhone" + (if (lc) " › LiveContainer." else " › AllThis."))
                s == PermState.RESTRICTED -> append(" Lo impide una restricción del iPhone (Tiempo de uso o un perfil): AllThis no puede cambiarlo.")
            }
        }
        return PermRow(key, title, s, detail, action(key, s, h))
    }

    fun rows(s: PermSnapshot, h: HostInfo): List<PermRow> {
        val lc = h.mode == InstallMode.LIVECONTAINER
        val ts = when (s.timeSensitive) { true -> "Avisos urgentes: activados."; false -> "Avisos urgentes: desactivados."; null -> "" }
        val precise = when (s.precise) { true -> "Ubicación exacta."; false -> "Ubicación aproximada: el aparcamiento y los lugares pueden fallar por cientos de metros."; null -> "" }
        val alarmsState = if (lc && !declared("alarmas", h) && s.alarms == PermState.NOT_ASKED) PermState.UNAVAILABLE else s.alarms
        return listOf(
            row("avisos", "Avisos", s.notify, "Tareas, cuentas atrás, medicación y copias." + (if (lc) " Dentro de LiveContainer llegan a su nombre y solo con ${NotifyCheck.FIX} activado en los ajustes de AllThis." + (if (h.notifyFix == false) " Ahora está apagado: no llegará ninguno." else "") else ""), h, ts),
            row("ubicacion", "Ubicación", s.location, "«Cerca de mí», aparcar y los avisos por lugar. Solo mientras usas la app.", h, precise),
            row("camara", "Cámara", s.camera, "Leer códigos QR y escanear documentos.", h),
            row("microfono", "Micrófono", s.microphone, "Grabar notas de voz.", h),
            row("voz", "Reconocimiento de voz", s.speech, "Transcribir notas de voz.", h),
            row("recordatorios", "Recordatorios", s.reminders, "«Ver mis Recordatorios» y los buzones de Atajos.", h),
            row("calendario", "Calendarios", s.calendar, "Ver los eventos del iPhone y el calendario «AllThis».", h,
                if (s.calendar == PermState.LIMITED) "Solo puede añadir citas, no leerlas." else ""),
            row("movimiento", "Movimiento y forma física", s.motion, "Detectar trayectos en coche.", h),
            row("alarmas", "Alarmas", alarmsState, "«Alarmas de verdad» (AlarmKit, iOS 26 o posterior).", h),
            PermRow("faceid", "Face ID o código", if (s.biometrics == null) PermState.UNAVAILABLE else PermState.UNKNOWN,
                if (s.biometrics == null) "El iPhone no tiene código: no se puede bloquear AllThis."
                else "Bloquear AllThis y las secciones protegidas con ${s.biometrics}. iOS no dice si se ha denegado hasta que se usa: si falla, revísalo en Ajustes del iPhone.",
                PermAction.NONE),
            row("fotos", "Fotos", s.photos, "«Limpiar Fotos» y buscar capturas nuevas. Para elegir una foto suelta no hace falta.", h,
                if (s.photos == PermState.LIMITED) "Solo ve las fotos que elegiste." else ""),
            PermRow("contactos", "Contactos", PermState.NOT_NEEDED, "Se usa el selector de iOS: AllThis solo recibe el contacto que eliges.", PermAction.NONE),
            PermRow("bluetooth", "Bluetooth", PermState.NOT_NEEDED, "AllThis no usa Bluetooth. Lo del coche lo hace Atajos.", PermAction.NONE),
            PermRow("siri", "Siri y Atajos", PermState.NOT_NEEDED, "No hay permiso que dar: iOS pregunta en Atajos la primera vez que usas cada acción.", PermAction.NONE),
            PermRow("red-local", "Red local", PermState.UNKNOWN, "CyberLab y el asistente buscan equipos de tu red. iOS no deja consultar este permiso: lo pide la primera vez que buscas.", PermAction.NONE),
        )
    }

    /**
     * Lee todo sin preguntar nada: lo nativo de [PermissionProbe] (avisos, ubicación, cámara, micrófono, voz) y lo que ya saben otras
     * partes (Recordatorios, Calendarios, Movimiento, alarmas y Face ID). [onResult] llega en el hilo principal.
     */
    fun snapshot(onResult: (PermSnapshot) -> Unit) {
        PermissionProbe.read { base ->
            onResult(base.copy(
                reminders = runCatching { fromCal(AppleReminders.status()) }.getOrDefault(PermState.UNKNOWN),
                calendar = runCatching { fromCal(AppleCalendar.status()) }.getOrDefault(PermState.UNKNOWN),
                motion = runCatching { fromMotion(MotionActivity.status()) }.getOrDefault(PermState.UNKNOWN),
                alarms = runCatching { fromAlarm(SystemAlarms.authorization()) }.getOrDefault(PermState.UNKNOWN),
                photos = runCatching { fromPhoto(PhotoLibrary.status()) }.getOrDefault(PermState.UNKNOWN),
                biometrics = runCatching { Biometrics.kind() }.getOrNull(),
            ))
        }
    }

    /** Avisos para LiveContainer (solo en el modo A) y sobre quitar permisos. */
    fun notes(h: HostInfo): List<String> = buildList {
        add(PermissionManager.WHY_DIFFERENT)
        if (h.mode == InstallMode.LIVECONTAINER) {
            add("Dentro de LiveContainer, iOS da los permisos a LiveContainer, no a AllThis: se cambian en Ajustes del iPhone › LiveContainer y valen para todas sus apps.")
            add("Si quitas un permiso en Ajustes, iOS cierra LiveContainer (lo hace con cualquier app). Vuelve a abrir AllThis después.")
        } else add("Si quitas un permiso en Ajustes, iOS cierra AllThis (lo hace con cualquier app). Vuelve a abrirla después.")
    }

    /** Guía de LiveContainer para que funcionen avisos y archivos (modo A). */
    fun liveContainerGuide(): List<String> = listOf(
        "En LiveContainer, mantén pulsada AllThis › «Settings» (ajustes de la app).",
        "Activa «Corregir selector de archivos» («Fix File Picker») y ${NotifyCheck.FIX}. Sin el segundo no se puede dar el permiso de avisos ni llega ninguno; sin el primero, algunos selectores de archivos no devuelven nada.",
        "Deja apagado «(Legacy) Fix File Picker»: copia cada archivo elegido a una carpeta de AllThis y no deja usar una carpeta tuya (copias, widget).",
        "Cierra AllThis del todo y vuelve a abrirla: los cambios solo se aplican al abrirla. Después, aquí, «Pedir» en Avisos.",
    )
}

// ───────────────────────────── 4. Pantalla privada ─────────────────────────────

/** Qué tapa la app: nada, el desenfoque del selector de apps o la tapa opaca de la pantalla privada. */
enum class CoverMode { NONE, BLUR, OPAQUE }

/**
 * Pantalla privada (hueco 21): mientras iOS graba o duplica la pantalla (`sceneCaptureState == .active`), una tapa opaca en una
 * ventana propia por encima de todo (también de los diálogos). El desenfoque del selector de apps es aparte («Ocultar en el
 * selector de apps»). Las capturas de pantalla no se pueden bloquear: iOS solo avisa después.
 */
object PrivacyCoverLogic {
    fun mode(privateOn: Boolean, hideInSwitcher: Boolean, inactive: Boolean, captured: Boolean): CoverMode = when {
        privateOn && captured -> CoverMode.OPAQUE
        hideInSwitcher && inactive -> CoverMode.BLUR
        else -> CoverMode.NONE
    }

    internal const val COVER_TEXT = "AllThis está oculta mientras se graba o se duplica la pantalla."
    internal const val HONEST = "iOS no deja bloquear las capturas de pantalla: solo las detecta después. La tapa sirve para grabaciones y para duplicar la pantalla (AirPlay)."
}

/** Si ahora se está grabando o duplicando la pantalla (lo pone iosMain; en las pruebas, a mano). */
object ScreenCaptureState {
    internal val _captured = MutableStateFlow(false)
    val captured: StateFlow<Boolean> = _captured
}

/** Tapa opaca de la pantalla privada. */
expect object ScreenGuard {
    /** Activa o quita la pantalla privada. Al activarla, empieza a escuchar los cambios de grabación. */
    fun set(on: Boolean)
}

fun Store.setPrivateScreen(on: Boolean) = update { it.copy(privateScreen = on) }

// ───────────────────────────── 5. Widget con Scriptable ─────────────────────────────

/** Ajustes del widget de este iPhone (no se restauran en otro: el marcador de la carpeta es de este iPhone). */
@Serializable
data class WidgetSettings(
    val on: Boolean = false,
    /** Marcador de la carpeta elegida (Base64), para volver a escribir en ella. */
    val folderBookmark: String = "",
    /** Nombre de la carpeta, para enseñarlo. */
    val folderName: String = "",
    /** Huella del último contenido escrito (para no reescribir si no cambia). */
    val lastHash: String = "",
    val lastWrittenAt: Long = 0,
    /** Último fallo al escribir (para la persona; sin rutas completas). */
    val lastError: String = "",
)

/** Carpeta elegida: marcador y nombre. */
data class FolderPick(val bookmark: String, val name: String)

/** Resultado de escribir: [bookmark] nuevo si iOS dijo que el anterior estaba caducado. */
data class FolderWrite(val ok: Boolean, val bookmark: String? = null, val error: String? = null)

/** Elegir una carpeta (con marcador) y escribir un archivo dentro. Los callbacks, en el hilo principal. */
expect object WidgetFolder {
    fun pick(onResult: (FolderPick?, String?) -> Unit)
    fun write(bookmark: String, fileName: String, text: String): FolderWrite
}

/**
 * Widget (hueco 9) sin extensión propia: AllThis escribe `allthis-widget.json` en una carpeta que eliges (lo mejor, la de Scriptable
 * en iCloud Drive o «En mi iPhone») y un script de Scriptable lo enseña. Nunca lleva importes, notas, salud, ciclo, nada de una sección
 * protegida ni datos de ejemplo; con el bloqueo de AllThis activado, ni siquiera títulos (solo cuántas cosas hay).
 */
object WidgetFeed {
    internal const val FILE = "allthis-widget.json"
    private val json = Json { prettyPrint = false }

    /** Contenido sin la hora de creación (para la huella) y con ella (lo que se escribe). */
    data class Built(val body: JsonObject, val text: String, val hash: String)

    /**
     * Días por delante que lleva el archivo (revisión del 10-dic): cuántas tareas vencen cada día y la fecha de cada cuenta atrás, para
     * que el script calcule «hoy», «mañana» o «en 3 días» con la fecha del momento en que se enseña. Los textos ya hechos («valor»,
     * «lineas») siguen para el script de la primera versión, pero solo valen el día en que se escribió el archivo.
     */
    internal const val AHEAD_DAYS = 7

    fun build(d: AppData, now: LocalDateTime, h: HostInfo): Built {
        val locked = d.lockedNodes.toSet()
        val titles = !d.lockOn
        fun link(url: String) = InstallModes.shortcutLink(url, h, d.lcLaunchUrl)
        val today = now.date.toString()
        val tomorrow = now.date.plus(1, DateTimeUnit.DAY).toString()
        val lastDay = now.date.plus(AHEAD_DAYS, DateTimeUnit.DAY).toString()
        val body = buildJsonObject {
            put("v", 2)
            put("titulo", "AllThis")
            put("abrir", link("allthis://hoy"))
            put("anadir", link("allthis://nuevo"))
            put("titulos", titles)
            // Día al que se refieren los datos: el script avisa si no es hoy. Va dentro de la huella: el archivo se reescribe al cambiar de día.
            put("dia", today)
            put("hasta", lastDay)
            putJsonArray("bloques") {
                if ("agenda.reminders" !in locked) {
                    val open = d.tasks.filter { !it.done && !it.isDemo && it.due != null && it.due <= lastDay }
                    val pend = open.filter { it.due!! <= today }.sortedWith(compareBy({ it.due }, { it.time ?: "99" }))
                    add(buildJsonObject {
                        put("id", "hoy"); put("titulo", "Hoy")
                        put("valor", countText(pend.size))
                        putJsonArray("lineas") { if (titles) pend.take(3).forEach { add(clip(it.title)) } }
                        // Las atrasadas cuentan como de hoy (siguen pendientes cualquier día que se mire).
                        put("porDia", buildJsonObject {
                            open.groupingBy { maxOf(it.due!!, today) }.eachCount().entries.sortedBy { it.key }.forEach { (day, n) -> put(day, n) }
                        })
                        // Títulos solo de lo de hoy y mañana (lo que el widget puede necesitar si no se abre AllThis por la noche).
                        putJsonArray("tareas") {
                            if (titles) open.filter { it.due!! <= tomorrow }.sortedWith(compareBy({ maxOf(it.due!!, today) }, { it.time ?: "99" })).take(6).forEach { t ->
                                add(buildJsonObject { put("t", clip(t.title)); put("fecha", maxOf(t.due!!, today)) })
                            }
                        }
                        put("abrir", link("allthis://abrir?seccion=agenda.reminders"))
                    })
                }
                if ("agenda.countdown" !in locked) {
                    val familyLocked = "family.people" in locked
                    val ev = HomeLogic.upcoming(d.events.filter { !it.isDemo && !(familyLocked && (it.familyKind.isNotBlank() || it.memberId != null)) }, now).take(3)
                    add(buildJsonObject {
                        put("id", "cuentas"); put("titulo", "Cuentas atrás")
                        put("valor", ev.firstOrNull()?.let { e -> HomeLogic.daysTo(e, now)?.let(::daysText) } ?: "Sin próximas")
                        putJsonArray("lineas") {
                            ev.forEach { e -> val days = HomeLogic.daysTo(e, now)?.let(::daysText) ?: ""; add(if (titles) "${clip(e.title)} · $days" else days) }
                        }
                        // Fecha de la próxima vez de cada una (las que se repiten, la siguiente): el script cuenta los días.
                        putJsonArray("fechas") {
                            ev.forEach { e ->
                                val next = Countdowns.next(e, now) ?: return@forEach
                                add(buildJsonObject { put("t", if (titles) clip(e.title) else ""); put("fecha", next.toString()) })
                            }
                        }
                        put("abrir", link("allthis://abrir?seccion=agenda.countdown"))
                    })
                }
                if ("shopping.list" !in locked) {
                    val n = d.shopping.count { !it.done && !it.isDemo }
                    add(buildJsonObject {
                        put("id", "compra"); put("titulo", "Compra")
                        put("valor", when (n) { 0 -> "Lista vacía"; 1 -> "1 producto"; else -> "$n productos" })
                        putJsonArray("lineas") {}
                        put("abrir", link("allthis://abrir?seccion=shopping.list"))
                    })
                }
            }
        }
        val hash = Digests.sha256(json.encodeToString(JsonObject.serializer(), body).encodeToByteArray()).take(16)
        val full = JsonObject(body + ("generado" to kotlinx.serialization.json.JsonPrimitive(now.toString().take(16))))
        return Built(body, json.encodeToString(JsonObject.serializer(), full), hash)
    }

    private fun daysText(n: Int) = when { n < 0 -> "pasada"; n == 0 -> "hoy"; n == 1 -> "mañana"; else -> "en $n días" }
    private fun countText(n: Int) = when (n) { 0 -> "Nada pendiente"; 1 -> "1 tarea"; else -> "$n tareas" }

    /** Huella del archivo neutro (widget apagado o carpeta que se deja). */
    internal const val OFF_HASH = "apagado"

    /**
     * Archivo neutro (revisión del 10-dic): sin bloques ni títulos, para que el widget deje de enseñar lo último que se escribió al
     * apagar «Escribir el archivo del widget», al cambiar de carpeta o al olvidarla. No se borra el archivo: AllThis no borra nada
     * fuera de su carpeta y así el script puede decir que está apagado.
     */
    fun neutral(d: AppData, h: HostInfo): String {
        fun link(url: String) = InstallModes.shortcutLink(url, h, d.lcLaunchUrl)
        return json.encodeToString(JsonObject.serializer(), buildJsonObject {
            put("v", 2); put("titulo", "AllThis"); put("apagado", true)
            put("abrir", link("allthis://hoy")); put("anadir", link("allthis://nuevo"))
            putJsonArray("bloques") {}
        })
    }

    /** Títulos cortos y en una línea (el widget no tiene sitio y así no se cuela nada largo). */
    private fun clip(s: String): String = s.replace(Regex("\\s+"), " ").trim().let { if (it.length > 40) it.take(39) + "…" else it }

    private fun hostNow(): HostInfo = runCatching { HostEnv.info() }.getOrElse { HostInfo(InstallMode.UNKNOWN) }

    /**
     * Escribe el archivo si el widget está activado, hay carpeta y el contenido cambió (o [force]). Apagado y con carpeta, deja el
     * archivo neutro una vez ([neutral]). Devuelve un código para el registro técnico: «apagado», «vaciado», «sin-carpeta», «igual»,
     * «escrito» o «error».
     */
    fun refresh(store: Store, now: LocalDateTime = Format.nowLocal(), h: HostInfo = hostNow(), force: Boolean = false): String {
        val w = store.data.value.widget
        if (w.folderBookmark.isBlank()) return if (w.on) "sin-carpeta" else "apagado"
        if (!w.on && !force && w.lastHash == OFF_HASH && w.lastError.isBlank()) return "apagado"
        val (hash, text) = if (w.on) build(store.data.value, now, h).let { it.hash to it.text } else OFF_HASH to neutral(store.data.value, h)
        if (!force && hash == w.lastHash && w.lastError.isBlank()) return "igual"
        val r = runCatching { WidgetFolder.write(w.folderBookmark, FILE, text) }.getOrElse { FolderWrite(false, error = "No se pudo escribir el archivo.") }
        store.update { d ->
            d.copy(widget = d.widget.copy(
                folderBookmark = r.bookmark ?: d.widget.folderBookmark,
                lastHash = if (r.ok) hash else d.widget.lastHash,
                lastWrittenAt = if (r.ok) Store.now() else d.widget.lastWrittenAt,
                lastError = if (r.ok) "" else (r.error ?: "No se pudo escribir el archivo."),
            ))
        }
        val code = if (!r.ok) "error" else if (w.on) "escrito" else "vaciado"
        TechLog.event("widget", code)
        return code
    }

    /**
     * Cambia de carpeta ([p]) u olvida la elegida (null). Antes deja neutro el archivo de la carpeta anterior, para que no se quede con
     * títulos que ya no se ponen al día. Devuelve true si se vació, false si no se pudo y null si no había carpeta.
     */
    fun changeFolder(store: Store, p: FolderPick?, h: HostInfo = hostNow()): Boolean? {
        val old = store.data.value.widget.folderBookmark
        val cleared = if (old.isBlank() || old == p?.bookmark) null
            else runCatching { WidgetFolder.write(old, FILE, neutral(store.data.value, h)).ok }.getOrDefault(false)
        if (cleared != null) TechLog.event("widget", if (cleared) "carpeta-vaciada" else "carpeta-sin-vaciar")
        store.setWidgetFolder(p)
        return cleared
    }

    /** Script de Scriptable: lee el archivo de su carpeta (iCloud Drive o «En mi iPhone») o de un marcador llamado «AllThis». */
    val script: String = """
// AllThis · widget (Scriptable). Lee allthis-widget.json; no envía nada a ningún sitio.
const NOMBRE = "allthis-widget.json"
async function leer() {
  const sitios = []
  try { const fm = FileManager.iCloud(); sitios.push([fm, fm.joinPath(fm.documentsDirectory(), NOMBRE)]) } catch (e) {}
  const local = FileManager.local()
  sitios.push([local, local.joinPath(local.documentsDirectory(), NOMBRE)])
  if (local.bookmarkExists("AllThis")) sitios.push([local, local.joinPath(local.bookmarkedPath("AllThis"), NOMBRE)])
  for (const [fm, ruta] of sitios) {
    if (!fm.fileExists(ruta)) continue
    if (fm.isFileStoredIniCloud(ruta)) await fm.downloadFileFromiCloud(ruta)
    return JSON.parse(fm.readString(ruta))
  }
  return null
}
// Los días se cuentan con la fecha de hoy: el archivo solo cambia cuando AllThis lo escribe y puede ser de otro día.
const ahora = new Date()
const dos = (n) => String(n).padStart(2, "0")
const HOY = ahora.getFullYear() + "-" + dos(ahora.getMonth() + 1) + "-" + dos(ahora.getDate())
function dias(iso) {
  const [a, m, d] = iso.split("-").map(Number)
  return Math.round((Date.UTC(a, m - 1, d) - Date.UTC(ahora.getFullYear(), ahora.getMonth(), ahora.getDate())) / 86400000)
}
const cuando = (n) => n === 0 ? "hoy" : n === 1 ? "mañana" : "en " + n + " días"
function alDia(b, datos) {
  if (b.id === "hoy" && b.porDia) {
    if (datos.hasta && datos.hasta < HOY) return { valor: "abre AllThis", lineas: [] }
    let n = 0
    for (const f in b.porDia) if (f <= HOY) n += b.porDia[f]
    const lineas = (b.tareas || []).filter((x) => x.fecha <= HOY).map((x) => x.t)
    return { valor: n === 0 ? "Nada pendiente" : n === 1 ? "1 tarea" : n + " tareas", lineas }
  }
  if (b.id === "cuentas" && b.fechas) {
    const prox = b.fechas.filter((x) => dias(x.fecha) >= 0)
    if (prox.length === 0) return { valor: b.fechas.length ? "abre AllThis" : "Sin próximas", lineas: [] }
    return { valor: cuando(dias(prox[0].fecha)), lineas: prox.map((x) => (x.t ? x.t + " · " : "") + cuando(dias(x.fecha))) }
  }
  return { valor: b.valor, lineas: b.lineas || [] }
}
const datos = await leer()
const w = new ListWidget()
const grande = config.widgetFamily !== "small"
if (!datos) {
  w.addText("AllThis").font = Font.boldSystemFont(14)
  w.addText("Activa el widget en AllThis › Ajustes › Widget y elige la carpeta de Scriptable.").font = Font.systemFont(11)
} else if (datos.apagado) {
  w.url = datos.abrir
  w.addText("AllThis").font = Font.boldSystemFont(14)
  w.addText("El widget está apagado en AllThis.").font = Font.systemFont(11)
} else {
  w.url = datos.abrir
  const t = w.addText(datos.titulo); t.font = Font.boldSystemFont(14)
  const dia = datos.dia || String(datos.generado || "").slice(0, 10)
  if (dia !== HOY) {
    const v = w.addText(dia ? "Datos del " + dia.slice(8, 10) + "/" + dia.slice(5, 7) + " · abre AllThis" : "Abre AllThis para ponerlo al día")
    v.font = Font.systemFont(10); v.textColor = new Color("#8E8E93")
  }
  w.addSpacer(4)
  for (const b of datos.bloques.slice(0, grande ? 3 : 2)) {
    const x = alDia(b, datos)
    const s = w.addStack(); s.layoutVertically(); if (grande) s.url = b.abrir
    const c = s.addText(b.titulo + ": " + x.valor); c.font = Font.semiboldSystemFont(12)
    if (grande) for (const l of x.lineas.slice(0, 2)) { const y = s.addText("· " + l); y.font = Font.systemFont(11); y.lineLimit = 1 }
    w.addSpacer(3)
  }
  if (grande) { const a = w.addText("＋ Añadir"); a.font = Font.semiboldSystemFont(12); a.url = datos.anadir }
}
w.refreshAfterDate = new Date(Date.now() + 15 * 60 * 1000)
Script.setWidget(w)
Script.complete()
""".trimIndent()

    /** Pasos de la guía. */
    fun steps(h: HostInfo): List<String> = listOf(
        "Instala Scriptable (gratis, App Store) y ábrelo una vez: crea su carpeta en iCloud Drive (o en «En mi iPhone» si no usas iCloud).",
        "Aquí, pulsa «Elegir carpeta» y elige la carpeta «Scriptable». AllThis escribirá en ella el archivo $FILE.",
        "Pulsa «Copiar el script», crea un script nuevo en Scriptable y pégalo. Ponle de nombre «AllThis».",
        "Mantén pulsada la pantalla de inicio › «Editar» › «Añadir widget» › Scriptable. Mantén pulsado el widget › «Editar widget» › Script: «AllThis». «Al interactuar»: «Ejecutar script» no hace falta; tocarlo abre AllThis.",
        "El archivo solo cambia cuando AllThis lo escribe: al abrirla, al volver a ella y al salir" +
            (if (h.mode == InstallMode.DIRECT) ", y a veces en segundo plano (cuando iOS deja, sin hora fija)." else " (dentro de LiveContainer no hay segundo plano).") +
            " Scriptable vuelve a dibujar el widget cada rato, pero con el mismo archivo: cuenta los días con la fecha de hoy (las tareas que vencen y «mañana» o «en 3 días») y, si el archivo es de otro día, lo pone en gris («Datos del…»). Lo completado o añadido después no sale hasta que abras AllThis.",
        "Si ya tenías el script de antes, cópialo otra vez: el nuevo es el que cuenta los días.",
    ) + (if (h.mode == InstallMode.LIVECONTAINER) listOf("Dentro de LiveContainer, tocar el widget abre LiveContainer y este abre AllThis (el enlace ya va preparado).") else emptyList())

    /** Lo que nunca sale en el widget (para la pantalla y la prueba). */
    internal const val NEVER = "Nunca salen importes, notas, salud, ciclo, documentos, nada de una sección protegida con Face ID ni los datos de ejemplo. Con el bloqueo de AllThis activado, solo cuántas cosas hay, sin títulos."

    /** Lo que pasa al apagar el interruptor (para la pantalla). */
    internal const val OFF_NOTE = "Al apagarlo, AllThis deja el archivo vacío (sin tareas ni cuentas atrás) y el widget dice que está apagado. El archivo no se borra."
}

/** Al apagarlo, la próxima [WidgetFeed.refresh] deja el archivo neutro (la pantalla la llama en el momento). */
fun Store.setWidgetOn(on: Boolean) = update { it.copy(widget = it.widget.copy(on = on, lastHash = "", lastError = "")) }
fun Store.setWidgetFolder(p: FolderPick?) = update {
    it.copy(widget = it.widget.copy(folderBookmark = p?.bookmark ?: "", folderName = p?.name ?: "", lastHash = "", lastError = ""))
}

// ───────────────────────────── 6. Tareas en segundo plano (modo B) ─────────────────────────────

/** Última vez que iOS dejó a AllThis un rato en segundo plano (de este iPhone: no se restaura en otro). */
@Serializable
data class BgRefreshState(val lastAt: Long = 0, val lastResult: String = "", val runs: Int = 0)

/** Programar las tareas de iOS (BGTaskScheduler). En las pruebas, un doble. */
expect object BgScheduler {
    /** ¿Se registró la tarea al abrir la app? */
    fun registered(): Boolean
    /** Por qué no se registró (null si se registró). */
    fun reason(): String?
    /** Pide la próxima vez no antes de [earliestMs]. Null si iOS la aceptó; si no, por qué. */
    fun schedule(earliestMs: Long): String?
}

/**
 * Instalada directamente (modo B), iOS deja pedir un rato en segundo plano con `BGAppRefreshTask`, sin hora garantizada. Se usa para
 * tareas ligeras: leer los buzones de Recordatorios, recalcular los avisos (lo pasado sale y entra lo siguiente), poner al día el
 * widget y lo que hayan enganchado otras zonas (la copia automática, con [AppTriggers.add] y [AppTrigger.BACKGROUND]). Dentro de
 * LiveContainer no existe: LiveContainer no registra las tareas de la app invitada.
 */
object BackgroundRefresh {
    internal const val ID = "com.allthis.ios.refresh"
    /** No antes de 4 h (iOS decide; lo normal es menos a menudo). */
    internal const val GAP_MS = 4L * 3600 * 1000

    /** Null si se puede registrar; si no, el código del motivo. */
    fun canRegister(h: HostInfo, permitted: List<String>, backgroundModes: List<String>): String? = when {
        h.mode == InstallMode.LIVECONTAINER -> "livecontainer"
        h.mode != InstallMode.DIRECT -> "modo-desconocido"
        ID !in permitted -> "sin-identificador"
        "fetch" !in backgroundModes -> "sin-modo-fetch"
        else -> null
    }

    fun reasonText(code: String?): String = when (code) {
        null -> ""
        "livecontainer" -> "Dentro de LiveContainer no hay tareas en segundo plano: LiveContainer no las registra ni vuelve a abrir AllThis."
        "modo-desconocido" -> "No se ha podido saber cómo está instalada AllThis: no se registra nada en segundo plano."
        "sin-identificador", "sin-modo-fetch" -> "Esta compilación de AllThis no declara la tarea en su Info.plist: no se registra."
        "simulador" -> "En el simulador o en el ordenador no hay tareas en segundo plano."
        else -> "iOS no ha aceptado la tarea ($code)."
    }

    /** Resumen cuando no se hace nada: el iPhone está bloqueado o los datos no se han podido abrir. */
    internal const val SKIP_LOCKED = "omitido=iphone-bloqueado"
    internal const val SKIP_NO_DATA = "omitido=datos-sin-abrir"

    /**
     * Entrada del rato que da iOS (revisión del 10-dic). Los datos se guardan cifrados hasta desbloquear el iPhone
     * (`NSFileProtectionComplete`), e iOS suele dar estos ratos con el iPhone bloqueado (de noche, cargando). Si [dataReadable] es
     * false no se hace nada y **ni siquiera se crea el almacén** ([store] no se llama): empezaría vacío y sin poder guardar, y se
     * quedaría así en el proceso hasta que la persona abriera AllThis. Devuelve [run] (o nada si no se hace nada).
     */
    fun start(dataReadable: Boolean, store: () -> Store, now: LocalDateTime = Format.nowLocal(), onDone: (String) -> Unit = {}): () -> Unit {
        if (!dataReadable) {
            TechLog.event("fondo", "omitido", "iphone-bloqueado")
            onDone(SKIP_LOCKED)
            return {}
        }
        return run(store(), now, onDone)
    }

    /**
     * Lo que se hace en cada rato que da iOS, en este orden: los buzones (Recordatorios contesta de forma asíncrona) y, **cuando
     * terminan**, los avisos y el widget con lo que haya entrado. [onDone] recibe el resumen para el registro (sin datos personales).
     * Devuelve cómo seguir sin esperar más a los buzones (si Recordatorios no contesta a tiempo); llamarlo después no hace nada.
     *
     * Si los datos no se han podido abrir o guardar ([Store.loadProblem]), no se hace nada: con el almacén vacío se quitarían todos los
     * avisos y alarmas pendientes, y los gastos y eventos del coche que dejó la acción de Atajos se marcarían como leídos sin guardarse.
     *
     * La copia no se hace aquí: si otra zona engancha su oyente con [AppTriggers.add], corre con [AppTrigger.BACKGROUND]; si no, solo
     * queda programado el aviso «Toca hacer una copia».
     */
    fun run(store: Store, now: LocalDateTime = Format.nowLocal(), onDone: (String) -> Unit = {}): () -> Unit {
        if (store.loadProblem != null) {
            TechLog.event("fondo", "omitido", "datos-sin-abrir")
            onDone(SKIP_NO_DATA)
            return {}
        }
        val parts = mutableListOf<String>()
        var finished = false
        fun rest(inboxes: String) {
            if (finished) return
            finished = true
            parts += inboxes
            runCatching { store.tickReminders(now); parts += "avisos" }.onFailure { parts += "avisos!" }
            parts += "widget=" + runCatching { WidgetFeed.refresh(store, now) }.getOrDefault("error")
            if (BackupReminder.due(store.data.value, Store.now()) && !AppTriggers.has("copia")) parts += "copia-pendiente"
            val result = parts.joinToString(" ")
            store.update { d -> d.copy(bgRefresh = BgRefreshState(Store.now(), result, d.bgRefresh.runs + 1)) }
            TechLog.event("fondo", "ejecutado", result)
            onDone(result)
        }
        runCatching { AppTriggers.fire(store, AppTrigger.BACKGROUND) { st -> rest(if (st.skipped != null) "buzones=sin-leer" else "buzones") } }
            .onFailure { rest("buzones!") }
        return { rest("buzones=sin-respuesta") }
    }

    /** Texto de la tarjeta de Diagnóstico. */
    fun status(h: HostInfo, s: BgRefreshState, registered: Boolean, reason: String?): String = when {
        h.mode == InstallMode.LIVECONTAINER -> reasonText("livecontainer")
        !registered -> reasonText(reason ?: "modo-desconocido")
        s.lastAt <= 0 -> "Registrada. iOS todavía no le ha dado ningún rato (decide él cuándo: puede tardar días si casi no usas AllThis)."
        else -> "Registrada. Última vez: ${Format.date(Format.dayOf(s.lastAt))} a las ${Time.local(s.lastAt).time.toString().take(5)} (${s.runs} en total). Hizo: ${s.lastResult}."
    }
}
