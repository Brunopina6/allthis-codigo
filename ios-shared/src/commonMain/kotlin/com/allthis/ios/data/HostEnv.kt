package com.allthis.ios.data

// Modo doble (10-dic): AllThis puede ir dentro de LiveContainer o instalada directamente con SideStore. Aquí se decide qué
// funciona en cada modo; la detección real está en iosMain (HostAppIos.kt) y en las pruebas se fija a mano (desktopMain).

/** Cómo está instalada AllThis en este iPhone. */
enum class InstallMode { LIVECONTAINER, DIRECT, UNKNOWN }

/**
 * Lo que se sabe de la instalación. Nada personal: nombres de carpetas de apps, versiones y qué permisos declara la app que de
 * verdad se ejecuta (dentro de LiveContainer, su Info.plist; instalada directamente, el de AllThis).
 */
data class HostInfo(
    val mode: InstallMode,
    /** Nombre de la app que aloja a AllThis («LiveContainer»), si va dentro de otra. */
    val hostName: String? = null,
    /** Versión de esa app («3.8.0»), si se puede leer. */
    val hostVersion: String? = null,
    /** Carpeta .app de AllThis (lo que LiveContainer llama «bundle-name»). */
    val bundleName: String? = null,
    /** Carpeta de datos de AllThis dentro de LiveContainer («container-folder-name»), si se puede deducir. */
    val containerFolder: String? = null,
    /** Versión de iOS («27.0»). */
    val iosVersion: String = "",
    /** Claves de permiso (`NS…UsageDescription`) que declara la app que se ejecuta, de entre [InstallModes.keysOfInterest]. */
    val declared: Set<String> = emptySet(),
    /** Versión de AllThis instalada («0.14.0»); vacía si no se sabe. */
    val appVersion: String = "",
    /**
     * Dentro de LiveContainer, si AllThis tiene activado «Corregir notificaciones locales» (`fixLocalNotification`). Apagado, los avisos
     * se piden a nombre de una app que iOS no tiene instalada: ni sale la pregunta ni llega ninguno. Null si no se sabe o no hace falta.
     */
    val notifyFix: Boolean? = null,
)

/** Detección del modo de instalación (iOS: `LC_HOME_PATH` y la ruta de la app; escritorio: fijada en las pruebas). */
expect object HostEnv {
    fun info(): HostInfo
}

/** Una función y si se puede usar en el modo actual. */
data class InstallFeature(val key: String, val title: String, val state: FeatureState, val why: String)

/** [NOT_YET]: el modo lo permitiría, pero esta versión de AllThis todavía no lo trae (no se da por hecho lo que no hay). */
enum class FeatureState(val label: String) { YES("Sí"), PARTIAL("Con condiciones"), NOT_YET("Todavía no"), NO("No") }

/** Qué funciona en cada modo, con el porqué (y la fuente en docs/IOS_HOME_REVIEW.md). Lógica pura. */
object InstallModes {
    internal const val REMINDERS_KEY = "NSRemindersFullAccessUsageDescription"
    internal const val ALARMS_KEY = "NSAlarmKitUsageDescription"

    /** Claves que se miran en el Info.plist de la app que se ejecuta. */
    val keysOfInterest = listOf(
        REMINDERS_KEY, ALARMS_KEY, "NSCalendarsFullAccessUsageDescription", "NSSpeechRecognitionUsageDescription", "NSMotionUsageDescription",
        "NSLocationWhenInUseUsageDescription", "NSLocalNetworkUsageDescription", "NSPhotoLibraryUsageDescription", "NSCameraUsageDescription",
        "NSMicrophoneUsageDescription", "NSFaceIDUsageDescription", BatNfc.USAGE_KEY,
    )

    /**
     * Lo nativo que de verdad trae esta versión de AllThis y depende del modo: «acciones» (App Intents en iosApp), «alarmas»
     * (AlarmKit, con `NSAlarmKitUsageDescription` en project.yml) y «segundo-plano» (BGAppRefreshTask, con UIBackgroundModes y
     * BGTaskSchedulerPermittedIdentifiers). Vacío en la base común (10-dic): la zona que añada cada una pone aquí su clave, en el
     * mismo cambio que el Swift y las claves de Info. Mientras falte, la tarjeta dice «Todavía no» en vez de «Sí».
     * 10-dic (Finanzas, plan 3.1): «acciones» = la acción «Registrar gasto en AllThis» (iosApp/AllThis/ExpenseIntent.swift), solo
     * si la app trae de verdad `Metadata.appintents` (se mira al ejecutarse: sin él Atajos no la enseña).
     */
    internal val built: Set<String> get() = buildSet {
        // Finanzas (10-dic): la acción «Registrar gasto en AllThis», solo si la app trae `Metadata.appintents`.
        if (runCatching { ExpenseDrop.actionMetadata() }.getOrDefault(false)) add("acciones")
        // Agenda (10-dic): AlarmKit con el puente iosApp/AllThis/AppleAlarms.swift, `NSAlarmKitUsageDescription` y `-weak_framework AlarmKit`.
        add("alarmas")
        // Inicio y ajustes (10-dic, plan 3.6): BGAppRefreshTask, solo si se registró de verdad al abrir (instalada directamente).
        if (runCatching { BgScheduler.registered() }.getOrDefault(false)) add("segundo-plano")
    }

    /** «27.0» → 27; null si no se entiende. */
    fun iosMajor(v: String): Int? = v.trim().substringBefore('.').toIntOrNull()

    /** Frase de cabecera: «Dentro de LiveContainer 3.8.0» o «Instalada directamente». */
    fun headline(h: HostInfo): String = when (h.mode) {
        InstallMode.LIVECONTAINER -> "Dentro de ${h.hostName ?: "LiveContainer"}" + (h.hostVersion?.let { " $it" } ?: " (versión desconocida)")
        InstallMode.DIRECT -> "Instalada directamente (como app propia, por ejemplo con SideStore)"
        InstallMode.UNKNOWN -> "No se ha podido saber cómo está instalada"
    }

    fun features(h: HostInfo, have: Set<String> = built): List<InstallFeature> {
        val lc = h.mode == InstallMode.LIVECONTAINER
        val major = iosMajor(h.iosVersion)
        val out = mutableListOf<InstallFeature>()
        out += if (!lc) InstallFeature("recordatorios", "Buzón de Recordatorios (Atajos → AllThis)", FeatureState.YES,
            "AllThis pide el permiso de Recordatorios con su propia explicación.")
        else if (REMINDERS_KEY in h.declared) InstallFeature("recordatorios", "Buzón de Recordatorios (Atajos → AllThis)", FeatureState.YES,
            "LiveContainer declara el permiso de Recordatorios. Lo que deja un atajo entra al abrir AllThis o al volver a ella.")
        else InstallFeature("recordatorios", "Buzón de Recordatorios (Atajos → AllThis)", FeatureState.NO,
            "Esta versión de LiveContainer no declara el permiso de Recordatorios: pedirlo cerraría la app. Actualiza LiveContainer.")
        out += if (lc) InstallFeature("avisos", "Avisos", FeatureState.PARTIAL,
            "Llegan a nombre de LiveContainer y solo con «Corregir notificaciones locales» («Fix Local Notifications») activado en los ajustes de AllThis en LiveContainer. Tocar un aviso abre LiveContainer, no AllThis.")
        else InstallFeature("avisos", "Avisos", FeatureState.YES, "Llegan a nombre de AllThis y tocarlos abre AllThis en su pantalla.")
        out += if (lc) InstallFeature("enlaces", "Enlaces allthis:// desde Atajos", FeatureState.PARTIAL,
            "iOS no conoce allthis:// mientras AllThis vive en LiveContainer. Usa el enlace de lanzamiento de LiveContainer (abajo): abre AllThis aunque esté cerrada.")
        else InstallFeature("enlaces", "Enlaces allthis:// desde Atajos", FeatureState.YES, "iOS abre AllThis con allthis:// directamente.")
        val acciones = "Acciones propias de AllThis en Atajos (App Intents)"
        out += when {
            lc -> InstallFeature("acciones", acciones, FeatureState.NO, "LiveContainer no puede registrarlas (LiveContainer #1567). Se usa el buzón de Recordatorios.")
            "acciones" !in have -> InstallFeature("acciones", acciones, FeatureState.NOT_YET,
                "Instalada así iOS las registraría, pero esta versión de AllThis todavía no trae ninguna. Mientras, usa el buzón de Recordatorios o los enlaces allthis://.")
            else -> InstallFeature("acciones", acciones, FeatureState.YES, "Salen en la app Atajos al buscar «AllThis».")
        }
        val alarmas = "Alarmas de verdad (AlarmKit)"
        out += when {
            major != null && major < 26 -> InstallFeature("alarmas", alarmas, FeatureState.NO, "AlarmKit necesita iOS 26 o posterior.")
            lc && ALARMS_KEY !in h.declared -> InstallFeature("alarmas", alarmas, FeatureState.NO,
                "Esta versión de LiveContainer no declara el permiso de alarmas (la 3.8.0 no lo hace; la nightly 3.8.7 o posterior, sí).")
            "alarmas" !in have -> InstallFeature("alarmas", alarmas, FeatureState.NOT_YET,
                "Este modo lo permitiría (iOS 26 o posterior), pero esta versión de AllThis todavía no trae alarmas de AlarmKit. Los avisos siguen siendo notificaciones normales.")
            lc -> InstallFeature("alarmas", alarmas, FeatureState.PARTIAL,
                "LiveContainer declara el permiso de alarmas: suenan con el botón «Parar» del sistema, sin botones propios.")
            ALARMS_KEY !in h.declared -> InstallFeature("alarmas", alarmas, FeatureState.NO,
                "Esta AllThis no declara el permiso de alarmas: pedirlo cerraría la app.")
            else -> InstallFeature("alarmas", alarmas, FeatureState.YES, "Instalada directamente, iOS 26 o posterior.")
        }
        val fondo = "Tareas en segundo plano"
        out += when {
            lc -> InstallFeature("segundo-plano", fondo, FeatureState.NO,
                "LiveContainer no registra las tareas de la app invitada ni la vuelve a abrir. Todo se pone al día al abrir AllThis.")
            "segundo-plano" !in have -> InstallFeature("segundo-plano", fondo, FeatureState.NOT_YET,
                "Instalada así iOS dejaría pedir un rato en segundo plano (sin hora garantizada), pero esta versión de AllThis todavía no lo usa. Todo se pone al día al abrirla.")
            else -> InstallFeature("segundo-plano", fondo, FeatureState.PARTIAL,
                "iOS deja un rato en segundo plano (buzones de Recordatorios, avisos y widget), pero decide él cuándo: sin hora garantizada.")
        }
        out += InstallFeature("llavero", "Claves en el Llavero", FeatureState.YES, if (lc)
            "LiveContainer separa el Llavero por contenedor: si abres AllThis en otro contenedor o pasas a la instalación directa, las claves guardadas no pasan y hay que volver a guardarlas."
            else "Solo en este iPhone, no van a iCloud.")
        out += InstallFeature("extensiones", "Widget propio y «Compartir con AllThis»", FeatureState.NO, if (lc)
            "LiveContainer no carga las extensiones de la app invitada. En su lugar: accesos con Atajos y widget con Scriptable (Ajustes › «Widget en la pantalla de inicio»)."
            else "No en esta versión: cada extensión gasta un identificador de app de la cuenta gratuita. En su lugar: accesos con Atajos y widget con Scriptable.")
        out += InstallFeature("de-pago", "Avisos push, iCloud, Siri propio y FinanceKit", FeatureState.NO,
            "Necesitan permisos que una firma gratuita no da.")
        if (!lc && h.mode == InstallMode.DIRECT) out += InstallFeature("renovar", "Renovación", FeatureState.PARTIAL,
            "SideStore la renueva cada 7 días y ocupa una de las 3 apps de la cuenta gratuita.")
        return out
    }

    /**
     * Enlace que hay que poner en Atajos para abrir [url] en AllThis: instalada directamente, el propio allthis:// **siempre** (un
     * «Copy Launch URL» que quedara de LiveContainer no cuenta); dentro de LiveContainer, el de lanzamiento (con el «Copy Launch
     * URL» pegado, si lo hay; si no, con lo detectado) y, si no se sabe la carpeta de la app, el de open-url (plan B: necesita
     * AllThis abierta en LiveContainer). Si no se sabe el modo, el pegado (la persona lo puso a propósito) o allthis://.
     */
    fun shortcutLink(url: String, h: HostInfo, pastedLaunchUrl: String): String {
        if (h.mode == InstallMode.DIRECT) return url
        IncomingLinks.parseLaunchUrl(pastedLaunchUrl)?.let { return IncomingLinks.viaLiveContainerLaunch(url, it.bundleName, it.containerFolder, it.scheme) }
        if (h.mode != InstallMode.LIVECONTAINER) return url
        val bundle = h.bundleName ?: return IncomingLinks.viaLiveContainer(url)
        return IncomingLinks.viaLiveContainerLaunch(url, bundle, h.containerFolder)
    }

    /** Qué enlace sale de [shortcutLink], dicho para la persona. */
    fun shortcutLinkKind(h: HostInfo, pastedLaunchUrl: String): String = when {
        h.mode == InstallMode.DIRECT -> "Instalada directamente: el enlace allthis:// tal cual" +
            (if (IncomingLinks.parseLaunchUrl(pastedLaunchUrl) != null) " (el «Copy Launch URL» guardado es de LiveContainer y aquí no se usa)." else ".")
        IncomingLinks.parseLaunchUrl(pastedLaunchUrl) != null -> "Enlace de lanzamiento con el «Copy Launch URL» que pegaste."
        h.mode != InstallMode.LIVECONTAINER -> "No se sabe cómo está instalada: el enlace allthis:// tal cual."
        h.bundleName != null -> "Enlace de lanzamiento de LiveContainer con la carpeta detectada" +
            (if (h.containerFolder == null) " (sin carpeta de datos: si tienes varios contenedores, pega el «Copy Launch URL»)." else ".")
        else -> "No se ha podido detectar la carpeta de AllThis: enlace open-url, que solo funciona con AllThis abierta en LiveContainer. Pega el «Copy Launch URL» para mejorarlo."
    }
}

/** Guarda el «Copy Launch URL» pegado (vacío = quitarlo). Devuelve el error para la persona, o null si se guardó. */
fun Store.setLcLaunchUrl(pasted: String): String? {
    val t = pasted.trim()
    if (t.isEmpty()) { update { it.copy(lcLaunchUrl = "") }; return null }
    val p = IncomingLinks.parseLaunchUrl(t)
        ?: return "Eso no es un enlace de lanzamiento de LiveContainer. En LiveContainer, mantén pulsada AllThis › «Add to Home Screen» › «Copy Launch URL» y pégalo aquí."
    // Se guarda sin open-url: solo hace falta saber qué app y qué contenedor abrir.
    val clean = "${p.scheme}://${LcLaunch.HOST}?bundle-name=${IncomingLinks.encodeValue(p.bundleName)}" +
        (p.containerFolder?.let { "&container-folder-name=" + IncomingLinks.encodeValue(it) } ?: "")
    update { it.copy(lcLaunchUrl = clean) }
    return null
}
