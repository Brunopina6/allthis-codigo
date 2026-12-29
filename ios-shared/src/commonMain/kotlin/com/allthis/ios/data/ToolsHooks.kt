package com.allthis.ios.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

// Herramientas al abrir AllThis y al volver a ella (plan 3.7, 10-dic): se cuelgan de [AppTriggers] (base común) para no tocar el
// arranque de la app. Cada uno va aislado: si falla, AppTriggers lo apunta en el registro técnico y los demás siguen.
object ToolsHooks {
    /**
     * Revisión (10-dic): las comprobaciones que escriben en [Store] (versiones de File Finder) corren en el hilo principal, como antes
     * desde el LaunchedEffect: [Store.update] no está sincronizado y, desde Dispatchers.Default, podía pisar una edición hecha a la vez
     * en pantalla. La red no bloquea (`Net.get` contesta por callback), así que el hilo principal no se queda esperando.
     */
    private val work = CoroutineScope(SupervisorJob() + MainPost)

    /**
     * - «descargas» (al abrir): vuelve a enganchar las descargas en segundo plano del modelo de IA y de File Finder, también las
     *   que terminaron con AllThis cerrada.
     * - «capturas» (al abrir y al volver): capturas de pantalla nuevas, si está activado, hay permiso y la sección no está cerrada con Face ID.
     * - «versiones» (al volver): versiones nuevas de los favoritos de File Finder (como al abrir: cada 6 h como mucho).
     */
    fun install(): () -> Unit {
        val stops = listOf(
            AppTriggers.add("descargas") { s, t -> if (t == AppTrigger.OPEN || t == AppTrigger.FOREGROUND) restoreDownloads(s) },
            AppTriggers.add("capturas") { s, t ->
                if (t == AppTrigger.OPEN || t == AppTrigger.FOREGROUND) ShotInbox.check(s, locked = ShotInbox.NODE in lockedNow(s.data.value))
            },
            AppTriggers.add("versiones") { s, t -> if (t == AppTrigger.FOREGROUND) checkVersions(s, force = false) },
        )
        return { stops.forEach { it() } }
    }

    private fun lockedNow(d: AppData): Set<String> = runCatching { NodeLock.locked(d, NodeLock.unlocked.value, Biometrics.kind() != null) }.getOrDefault(emptySet())

    fun restoreDownloads(store: Store) {
        if (!BgQueue.available()) return
        // Revisión (10-dic): AppTriggers lanza OPEN antes del LaunchedEffect que aplica el modelo guardado; sin esto, en un arranque en
        // frío se miraban las descargas del modelo ligero y no las del elegido.
        runCatching { store.data.value.let { LocalAiModel.configure(it.aiModelId, it.aiEnabled) } }
        LocalAiModel.restore()
        DownloadQueue.restore(store)
        BgQueue.restore()
    }

    /** `allthis://versiones`: comprueba ya (sin esperar las 6 h) los favoritos de File Finder. */
    fun checkVersionsNow(store: Store) {
        checkVersions(store, force = true)
    }

    /**
     * Con un rato de iOS (`beginBackgroundTask`, plan 3.7): si la persona sale de AllThis a mitad de la consulta, termina en vez de
     * quedarse congelada hasta la próxima vez.
     */
    private fun checkVersions(store: Store, force: Boolean) {
        work.launch {
            val bg = runCatching { ExtraTime.begin() }.getOrDefault(-1L)
            try { runCatching { FinderUpdates.check(store, force) } } finally { if (bg >= 0) runCatching { ExtraTime.end(bg) } }
        }
    }
}

/** Despachador que ejecuta en el hilo principal con [MainThread.post] (iOS: cola principal; ordenador: hilo de Swing). */
internal object MainPost : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) = MainThread.post { block.run() }
}
