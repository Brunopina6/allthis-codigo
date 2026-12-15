package com.allthis.ios.data

/**
 * Único sitio que pide permisos desde el asistente inicial y el Centro de permisos. Solo pregunta lo que iOS aún no ha preguntado y lo
 * que declara la app que se ejecuta ([Permissions.rows] lo decide); el resultado que se enseña sale siempre de volver a leer a iOS.
 */
object PermissionManager {
    /** Sube al añadir un permiso nuevo: el asistente vuelve a salir una vez, solo con lo que falte. */
    const val GUIDE_VERSION = 1

    /** Orden del asistente: primero lo que más se usa. */
    val order = listOf("avisos", "alarmas", "calendario", "recordatorios", "ubicacion", "camara", "fotos", "microfono", "voz", "movimiento")

    /** Lo que iOS todavía no ha preguntado y se puede pedir, en orden. */
    fun pending(s: PermSnapshot, h: HostInfo): List<PermRow> =
        Permissions.rows(s, h).filter { it.action == PermAction.REQUEST && it.key in order }.sortedBy { order.indexOf(it.key) }

    /** Lo denegado: iOS no deja volver a preguntar, solo se cambia en Ajustes del iPhone. */
    fun denied(s: PermSnapshot, h: HostInfo): List<PermRow> =
        Permissions.rows(s, h).filter { it.state == PermState.DENIED }

    /**
     * ¿Toca el asistente? También a quien actualiza desde una versión anterior. Nunca si los datos no se han podido leer (no se sabe si
     * ya se vio) ni si no queda nada por decidir.
     */
    fun shouldGuide(d: AppData, readable: Boolean, s: PermSnapshot, h: HostInfo): Boolean =
        readable && d.permGuide < GUIDE_VERSION && pending(s, h).isNotEmpty()

    /**
     * Pide [key]. [onResult] llega en el hilo principal, con una frase si hay algo que contar. [turnOn] (asistente): al conceder los
     * avisos se enciende también el interruptor de AllThis, apagado de fábrica; con el permiso de iOS solo no llegaría ninguno.
     */
    fun request(key: String, store: Store, h: HostInfo, turnOn: Boolean = false, onResult: (String?) -> Unit) {
        when (key) {
            "avisos" -> Notifier.requestPermissionDetailed { ok, err ->
                store.checkNotifyPermission()
                if (ok && turnOn) store.setReminders(true)
                onResult(if (ok) "Avisos permitidos." else err?.let { NotifyCheck.permissionError(it, h) } ?: "iOS no deja avisar.")
            }
            "alarmas" -> SystemAlarms.requestPermission { err -> onResult(err ?: "Alarmas permitidas.") }
            "calendario" -> AppleCalendar.requestAccess { ok, why -> onResult(if (ok) "Calendarios permitidos." else why) }
            "recordatorios" -> AppleReminders.requestAccess { ok, why -> onResult(if (ok) "Recordatorios permitidos." else why) }
            "ubicacion" -> PermissionProbe.requestLocation { onResult("Ubicación: ${it.label.lowercase()}.") }
            "camara" -> PermissionProbe.requestCamera { onResult("Cámara: ${it.label.lowercase()}.") }
            "fotos" -> PhotoLibrary.requestAccess { onResult("Fotos: ${it.label.lowercase()}.") }
            "microfono" -> PermissionProbe.requestMicrophone { onResult("Micrófono: ${it.label.lowercase()}.") }
            "voz" -> PermissionProbe.requestSpeech { onResult("Reconocimiento de voz: ${it.label.lowercase()}.") }
            "movimiento" -> MotionActivity.requestAccess { ok, why -> onResult(if (ok) "Movimiento permitido." else why) }
            else -> onResult(null)
        }
    }

    /** Por qué dos iPhone pueden enseñar listas distintas en Ajustes del iPhone › AllThis. */
    const val WHY_DIFFERENT = "Ajustes del iPhone solo enseña los permisos que AllThis ya ha pedido alguna vez en ese iPhone. Por eso dos iPhone " +
        "pueden tener listas distintas: en el que se han usado menos funciones salen menos."
}

/** Asistente visto en este iPhone (no viaja en la copia: en otro iPhone vuelve a salir). */
fun Store.finishPermissionGuide() = update { it.copy(permGuide = PermissionManager.GUIDE_VERSION) }
