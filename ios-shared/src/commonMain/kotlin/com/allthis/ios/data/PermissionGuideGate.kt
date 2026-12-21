package com.allthis.ios.data

/**
 * Cuándo sale solo el asistente de permisos y, si no sale, por qué (21-dic).
 *
 * Ejecución 50818565362 (iPhone 18 Pro Max con iOS 27.0 simulado): en la primera apertura el asistente no salió en 60 s y en la
 * segunda sí. La app tardó 13 s en pasar a activa. Una app con escenas, como esta (SwiftUI), arranca en segundo plano (Apple,
 * `UIApplication.applicationState`), y antes el asistente solo se volvía a mirar al volver del segundo plano. Ahora también cada
 * vez que la app pasa a activa (`rememberActivations`, en ui/PermissionGuide.kt). Las condiciones son las de siempre: datos leídos, sin bloqueo, delante,
 * en el Inicio y con algo por decidir ([PermissionManager.shouldGuide]). Que fuera esto lo que pasó en el simulador NO está
 * demostrado: por eso cada motivo queda en el registro técnico (solo el código, sin datos), una vez por cambio.
 *
 * iOS contesta la lectura de permisos cuando quiere. Esa respuesta solo vale para la evaluación que la pidió ([begin]) y, al
 * llegar, se vuelve a mirar todo con el estado de ese momento ([after]): bloqueo, primer plano, datos legibles y si ya se vio.
 */
object PermissionGuideGate {
    const val OPEN = "abre"

    /** Lo que se mira antes de leer los permisos. Null si toca leerlos. */
    fun before(d: AppData, readable: Boolean, locked: Boolean, inForeground: Boolean): String? = when {
        d.permGuide >= PermissionManager.GUIDE_VERSION -> "visto"
        !readable -> "ilegible"
        locked -> "bloqueado"
        !inForeground -> "detras"
        else -> null
    }

    private var turn = 0

    /** Empieza una evaluación. Las respuestas que lleguen para las anteriores ya no valen. */
    fun begin(): Int = ++turn

    /** La evaluación [t] terminó o se canceló: una respuesta suya que llegue después ya no vale. */
    fun end(t: Int) { if (t == turn) turn++ }

    /**
     * Con los permisos ya leídos, que pueden llegar tarde: todo se mira otra vez con el estado de ahora. [t]: la evaluación que
     * los pidió. [host] null: no se pudo saber cómo está instalada. [OPEN] si toca enseñarlo.
     */
    fun after(t: Int, d: AppData, readable: Boolean, locked: Boolean, inForeground: Boolean, atHome: Boolean, s: PermSnapshot, host: HostInfo?): String =
        if (t != turn) "anticuado" else before(d, readable, locked, inForeground) ?: when {
        host == null -> "sin-entorno"
        !atHome -> "no-inicio"
        !PermissionManager.shouldGuide(d, readable, s, host) -> "nada"
        else -> OPEN
    }

    private var last: String? = null

    /** Apunta el motivo si ha cambiado. «visto» es lo normal y no se apunta. */
    fun note(code: String) {
        if (code == "visto" || code == last) return
        last = code
        TechLog.event("asistente", code)
    }

    /** Pruebas: olvida el último motivo apuntado. */
    internal fun forget() { last = null }
}
