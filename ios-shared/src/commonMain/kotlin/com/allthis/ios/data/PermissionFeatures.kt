package com.allthis.ios.data

/**
 * Función de AllThis que depende de un permiso de iOS y tiene interruptor propio, apagado de fábrica. Con el permiso concedido y el
 * interruptor apagado no funciona nada y la persona cree que sí: es lo que pasaba con los avisos al actualizar (iOS ya los permitía,
 * el asistente no tenía nada que preguntar y el interruptor seguía apagado).
 */
internal class PermFeature(
    /** La clave de su permiso en [Permissions.rows]. */
    val key: String,
    val title: String,
    /** Qué pasa al encenderla, para decidir con conocimiento. */
    val detail: String,
    val isOn: (AppData) -> Boolean,
    /** La enciende comprobando antes lo que dice iOS. Contesta null o por qué no se ha podido. */
    val turnOn: (Store, HostInfo, (String?) -> Unit) -> Unit,
)

/**
 * Los interruptores ligados a cada permiso. No están: ubicación, cámara, micrófono y voz (se usan al tocar su botón, sin interruptor
 * general) ni «Mantener mi calendario «AllThis»» (escribe en el calendario: se enciende solo en Ajustes, con su propia explicación).
 */
internal object PermissionFeatures {
    val all = listOf(
        PermFeature("avisos", "Avisos de AllThis", "Tareas, cuentas atrás, citas, medicación y copias. Con esto apagado no llega ninguno, aunque iOS los permita.",
            { it.remindersOn }) { store, h, done -> store.enableReminders(h, done) },
        PermFeature("alarmas", "Alarmas de verdad", "Las cuentas atrás con «Alarma» y los temporizadores suenan como el despertador, también en silencio.",
            { it.realAlarmsOn }) { store, _, done -> SystemAlarms.requestPermission { err -> if (err == null) store.setRealAlarms(true); done(err) } },
        PermFeature("calendario", "Ver aquí los eventos del iPhone", "Salen en la Agenda de AllThis. Solo se leen: no se copian ni se cambian.",
            { it.appleCalendarOn }) { store, _, done ->
            val st = AppleCalendar.status()
            if (st == CalAccess.GRANTED) { store.setAppleCalendar(true); done(null) } else done(CalAccess.explain(st))
        },
        PermFeature("recordatorios", "Ver mis Recordatorios", "Salen en Tareas y en «Hoy». No se copian a AllThis y solo cambian si marcas uno como hecho.",
            { it.appleRemindersOn }) { store, _, done -> store.enableAppleReminders(done) },
        PermFeature("fotos", "Buscar capturas nuevas al abrir", "Propone qué hacer con las capturas de pantalla que hagas desde ahora. No toca tus fotos.",
            { it.shotsAutoCheck }) { store, _, done -> store.setShotsAuto(true); done(null) },
        PermFeature("movimiento", "Detectar trayectos con Movimiento", "Propone los tramos en coche de los últimos 7 días. Tú decides cuáles guardar.",
            { it.motionTripsOn }) { store, _, done ->
            val st = MotionActivity.status()
            if (st == MotionAccess.GRANTED) { store.setMotionTrips(true); done(null) } else done(MotionAccess.explain(st))
        },
    )

    fun of(key: String): PermFeature? = all.firstOrNull { it.key == key }

    /** ¿Basta lo que ha concedido iOS para que la función sirva? Los avisos, también en silencio (provisional). */
    fun works(key: String, st: PermState): Boolean = st == PermState.GRANTED || (key == "avisos" && st == PermState.LIMITED)

    /** Permiso concedido y función apagada. Los avisos se encienden solos ([autoReminders]): solo salen si se apagaron a propósito. [insist]: también lo que la persona apagó o rechazó a propósito (solo si lo pide ella). */
    fun off(d: AppData, s: PermSnapshot, h: HostInfo, insist: Boolean): List<String> =
        Permissions.rows(s, h).filter { r -> works(r.key, r.state) && of(r.key)?.isOn?.invoke(d) == false && (if (r.key == "avisos") insist && r.key in d.featuresOff else insist || r.key !in d.featuresOff) }.map { it.key }

    /** Enciende la función de [key] y comprueba que ha quedado encendida y guardada. [onResult]: null si es así; si no, por qué. */
    fun enable(key: String, store: Store, h: HostInfo, onResult: (String?) -> Unit) {
        val f = of(key) ?: return onResult(null)
        f.turnOn(store, h) { err ->
            onResult(when {
                err != null -> err
                !f.isOn(store.data.value) -> "No se ha podido encender «${f.title}»."
                !store.flush() -> "«${f.title}» está encendido, pero no se ha podido guardar. Vuelve a intentarlo."
                else -> null
            })
        }
    }
}

/** «Ahora no» a una función con el permiso ya dado: se respeta y no se vuelve a ofrecer sola. */
internal fun Store.declineFeature(key: String) = update { it.chose(key, false) }

/**
 * Enciende los avisos de AllThis si iOS los permite (lo pregunta si aún no lo ha hecho). Lo usan Ajustes, el asistente y los editores.
 * [onResult]: null si han quedado encendidos; si no, por qué.
 */
internal fun Store.enableReminders(h: HostInfo, onResult: (String?) -> Unit) = Notifier.requestPermissionDetailed { ok, err ->
    checkNotifyPermission()
    if (ok) setReminders(true)
    if (ok) onResult(null)
    // Si iOS ni siquiera ha llegado a preguntar, mandar a Ajustes del iPhone no sirve: allí no sale nada que activar.
    else Notifier.permission { p ->
        onResult(if (p == null) PermissionAsk.notAsked("avisos", h, err) else err?.let { NotifyCheck.permissionError(it, h) }
            ?: "El iPhone no deja avisar. Actívalo en Ajustes del iPhone › Notificaciones (si usas LiveContainer, en LiveContainer).")
    }
}
