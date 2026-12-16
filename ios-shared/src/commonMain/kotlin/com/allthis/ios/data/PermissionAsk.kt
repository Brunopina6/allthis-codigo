package com.allthis.ios.data

/** Qué ha pasado al pedir un permiso, según lo que dice iOS después (no según lo que contestó la petición). */
internal data class PermAnswer(val state: PermState, val text: String) {
    val ok: Boolean get() = state == PermState.GRANTED || state == PermState.LIMITED
}

/**
 * Pedir un permiso y contar la verdad de lo que ha pasado. Caso real (16-dic): dentro de LiveContainer con «Corregir notificaciones
 * locales» apagado, «Pedir» en Avisos no enseñaba la pregunta, seguía «Sin pedir» y el porqué quedaba al final de la lista, sin verse.
 */
internal object PermissionAsk {
    /** Cuánto se espera antes de explicar qué puede pasar. No se cancela nada: la persona puede estar leyendo la pregunta de iOS. */
    const val SLOW_MS = 8_000L

    /** Pide [key] y, al contestar, vuelve a preguntar a iOS cómo ha quedado. */
    fun ask(key: String, store: Store, h: HostInfo, onAnswer: (PermAnswer, PermSnapshot) -> Unit) =
        PermissionManager.request(key, store, h) { msg ->
            Permissions.snapshot { s -> onAnswer(answer(key, Permissions.rows(s, h).firstOrNull { it.key == key }?.state ?: PermState.UNKNOWN, msg, h), s) }
        }

    fun answer(key: String, state: PermState, msg: String?, h: HostInfo): PermAnswer = PermAnswer(state, when (state) {
        PermState.GRANTED, PermState.LIMITED -> msg ?: "Permitido."
        PermState.NOT_ASKED -> notAsked(key, h, msg)
        else -> msg ?: "iOS dice: ${state.label.lowercase()}."
    })

    /** iOS ha contestado (o no), pero el permiso sigue sin decidir: la pregunta no ha llegado a salir. [error]: lo que dijo iOS, si dijo algo. */
    fun notAsked(key: String, h: HostInfo, error: String? = null): String =
        "iOS no ha enseñado la pregunta y el permiso sigue «Sin pedir». " + why(key, h) + (error?.let { CODE.find(it)?.value }?.let { " Código de iOS: $it." } ?: "")

    /** Pasados [SLOW_MS] sin respuesta. */
    fun slow(key: String, h: HostInfo): String =
        "iOS todavía no ha contestado. Si ves su pregunta, elige una opción. Si no ha salido ninguna: " + why(key, h).replaceFirstChar { it.lowercase() }

    private fun why(key: String, h: HostInfo): String {
        val lc = h.mode == InstallMode.LIVECONTAINER
        return when {
            key == "avisos" && lc && h.notifyFix == false -> "Es porque LiveContainer tiene apagado ese arreglo para AllThis. ${NotifyCheck.FIX_STEPS}"
            key == "avisos" && lc && h.notifyFix == true -> "${NotifyCheck.FIX} está activado. Si lo acabas de activar, cierra AllThis del todo y vuelve a abrirla. Si sigue igual, mira Ajustes del iPhone › Notificaciones › LiveContainer."
            key == "avisos" && lc -> "Suele ser porque LiveContainer tiene apagado ese arreglo. ${NotifyCheck.FIX_STEPS}"
            lc -> "Dentro de LiveContainer, iOS pregunta a nombre de LiveContainer: mira su permiso en Ajustes del iPhone › LiveContainer. Si no sale ahí, cierra AllThis del todo, ábrela y vuelve a intentarlo."
            else -> "Cierra AllThis del todo, ábrela y vuelve a intentarlo. Si sigue igual, mira Ajustes del iPhone › AllThis."
        }
    }

    /** Dominio y código de un `NSError` («UNErrorDomain 1»): nada personal. */
    private val CODE = Regex("""\b\w*ErrorDomain -?\d+""")
}
