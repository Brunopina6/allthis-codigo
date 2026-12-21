package com.allthis.ios.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * Cuándo sale solo el asistente de permisos y, si no sale, por qué (21-dic).
 *
 * Ejecución 50818565362 (iPhone 18 Pro Max con iOS 27.0 simulado): en la primera apertura el asistente no salió en 60 s y en la
 * segunda sí. La app tardó 13 s en pasar a activa. Una app con escenas, como esta (SwiftUI), arranca en segundo plano (Apple,
 * `UIApplication.applicationState`), y antes el asistente solo se volvía a mirar al volver del segundo plano. Ahora también cada
 * vez que la app pasa a activa ([rememberActivations]). Las condiciones son las de siempre: datos leídos, sin bloqueo, delante,
 * en el Inicio y con algo por decidir ([PermissionManager.shouldGuide]). Que fuera esto lo que pasó en el simulador NO está
 * demostrado: por eso cada motivo queda en el registro técnico (solo el código, sin datos), una vez por cambio.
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

    /** Con los permisos ya leídos. [host] null: no se pudo saber cómo está instalada. [OPEN] si toca enseñarlo. */
    fun after(d: AppData, readable: Boolean, atHome: Boolean, s: PermSnapshot, host: HostInfo?): String = when {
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

/** Cuántas veces ha pasado la app a activa mientras se ve esta pantalla, también la primera tras abrirse. */
@Composable
fun rememberActivations(): Int {
    var n by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val stop = Biometrics.onActive { n++ }
        onDispose { stop() }
    }
    return n
}
