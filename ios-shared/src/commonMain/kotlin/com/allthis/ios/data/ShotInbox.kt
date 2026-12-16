package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Capturas nuevas al abrir (plan 3.7, hueco 11; 10-dic). Con «Buscar capturas nuevas al abrir» activado y el permiso de Fotos, al
// abrir AllThis o volver a ella se miran (PhotoKit) las capturas de pantalla hechas desde que se activó y que aún no se han
// propuesto; la pantalla de Capturas las lee con OCR y propone qué hacer con cada una, como si se hubieran elegido a mano. iOS no
// deja vigilar el carrete en segundo plano: se mira solo al abrir. En iOS 27 también se puede crear un atajo con el activador
// «Captura de pantalla» que abra allthis://capturas?nuevas=1 (https://support.apple.com/en-us/149045).

/** Lógica pura y estado observable de las capturas nuevas. */
object ShotInbox {
    /** Como mucho, identificadores recordados (los más recientes). */
    const val MAX_SEEN = 300
    /** Como mucho, capturas nuevas que se proponen de una vez (cada una pasa por OCR). */
    const val MAX_NEW = Screenshots.MAX
    const val NODE = "mind.screenshots"

    private val flow = MutableStateFlow<List<PhotoMeta>>(emptyList())
    /** Capturas nuevas sin revisar (la pantalla y la tarjeta las recogen con collectAsState). */
    val pending: StateFlow<List<PhotoMeta>> = flow.asStateFlow()
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Las que hay que proponer: capturas después de [since], no vistas, de la más antigua a la más reciente, [MAX_NEW] como mucho. */
    fun fresh(list: List<PhotoMeta>, since: Long, seen: Collection<String>): List<PhotoMeta> {
        val s = seen.toSet()
        return list.filter { it.screenshot && !it.video && it.created > since && it.id !in s }.sortedBy { it.created }.take(MAX_NEW)
    }

    /** Añade [ids] a los vistos y deja los [MAX_SEEN] últimos. */
    fun remember(seen: List<String>, ids: Collection<String>): List<String> = (seen.filterNot { it in ids } + ids.distinct()).takeLast(MAX_SEEN)

    /** Null si se puede mirar; si no, por qué (para la tarjeta de ajustes de Capturas). */
    fun why(d: AppData, access: PhotoAccess, blocked: String?): String? = when {
        !d.shotsAutoCheck -> "Desactivado."
        blocked != null -> blocked
        access == PhotoAccess.DENIED || access == PhotoAccess.RESTRICTED -> "Sin permiso de Fotos: actívalo en Ajustes del iPhone › AllThis (o LiveContainer) › Fotos."
        access == PhotoAccess.NOT_ASKED -> "Falta dar el permiso de Fotos."
        else -> null
    }

    /**
     * Mira las capturas nuevas (al abrir y al volver a primer plano). No pide el permiso: solo lee si ya está concedido. No hace nada
     * si la sección está bloqueada con Face ID y cerrada ([locked]).
     */
    fun check(store: Store, locked: Boolean = false) {
        val d = store.data.value
        if (locked || !d.shotsAutoCheck) return
        val access = runCatching { PhotoLibrary.status() }.getOrDefault(PhotoAccess.NOT_ASKED)
        if (access != PhotoAccess.FULL && access != PhotoAccess.LIMITED) return
        if (runCatching { PhotoLibrary.blocked() }.getOrNull() != null) return
        work.launch {
            val list = runCatching { PhotoLibrary.screenshotsSince(d.shotsSince, MAX_NEW * 3) }.getOrDefault(emptyList())
            val fresh = fresh(list, d.shotsSince, store.data.value.shotsSeen)
            flow.value = fresh
            if (fresh.isNotEmpty()) TechLog.event("capturas", "nuevas", fresh.size.toString())
        }
    }

    /** Quita [ids] de las pendientes (ya se leyeron, guardaron o descartaron). */
    fun drop(ids: Collection<String>) { val s = ids.toSet(); flow.value = flow.value.filterNot { it.id in s } }

    /** Solo para las pruebas. */
    internal fun set(list: List<PhotoMeta>) { flow.value = list }
}

/** Activa o desactiva «Buscar capturas nuevas al abrir». Al activarlo, solo cuentan las capturas hechas desde ahora. */
fun Store.setShotsAuto(on: Boolean, now: Long = Store.now()) =
    update { d -> d.copy(shotsAutoCheck = on, shotsSince = if (on && !d.shotsAutoCheck) now else d.shotsSince).chose("fotos", on) }

/** Apunta capturas como vistas (no se vuelven a proponer). No toca Fotos. */
fun Store.markShotsSeen(ids: Collection<String>) {
    if (ids.isEmpty()) return
    update { d -> d.copy(shotsSeen = ShotInbox.remember(d.shotsSeen, ids)) }
    ShotInbox.drop(ids)
}
