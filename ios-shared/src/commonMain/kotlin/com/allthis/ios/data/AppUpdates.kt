package com.allthis.ios.data

import kotlinx.serialization.Serializable

// Versiones nuevas de AllThis (15-dic, fase 8). iOS no deja que una app se instale a sí misma: AllThis busca la versión, la descarga,
// comprueba su huella y entrega el archivo con la hoja de iOS; la instala SideStore, LiveContainer o la app que se use.
// De dónde salen las versiones lo decide [AppUpdates.provider]: se puede cambiar sin tocar el resto. Sin claves ni tokens.

/** Una versión publicada. [sha256]: huella publicada; sin ella no se ofrece descargar. */
@Serializable
data class AppRelease(
    val version: String, val tag: String, val date: String, val notes: String, val fileName: String, val size: Long,
    val url: String, val page: String, val sha256: String = "",
)

/** Respuesta de un proveedor: [ok] falso si no se pudo consultar (sin conexión, límite de uso…). */
data class UpdateAnswer(val ok: Boolean, val release: AppRelease? = null)

interface UpdateProvider {
    /** Nombre para el registro de descargas («usuario/repo» en GitHub). */
    val source: String
    suspend fun latest(): UpdateAnswer
}

/** Publicaciones públicas de GitHub: etiquetas «ios-v1.2.3» con un archivo .ipa. */
class GitHubUpdates(override val source: String = "Brunopina6/allthis-android") : UpdateProvider {
    internal val listUrl = "${GitHub.API}/repos/$source/releases?per_page=30"

    override suspend fun latest(): UpdateAnswer {
        val list = Net.fetch(listUrl)?.let(GitHub::releases) ?: return UpdateAnswer(false)
        return UpdateAnswer(true, list.mapNotNull(::toRelease).maxWithOrNull { a, b -> AppUpdates.compare(a.version, b.version) })
    }

    internal fun toRelease(r: GitHub.Release): AppRelease? {
        val version = TAG.matchEntire(r.tag)?.groupValues?.get(1) ?: return null
        // Solo archivos de este repositorio: una dirección ajena en la respuesta no se descarga.
        val ipa = r.assets.firstOrNull { it.name.endsWith(".ipa", true) && it.url.startsWith("https://github.com/$source/releases/download/") } ?: return null
        return AppRelease(version, r.tag, r.date, r.notes.trim().take(4000), ipa.name, ipa.size, ipa.url, "https://github.com/$source/releases/tag/${r.tag}",
            Sums.fromDigest(ipa.digest).orEmpty())
    }

    private companion object { val TAG = Regex("""ios-v(\d+(?:\.\d+){1,3})""") }
}

enum class UpdateCheck { NEW, UP_TO_DATE, FAILED, TOO_SOON, OFF }

object AppUpdates {
    var provider: UpdateProvider = GitHubUpdates()
    internal const val INTERVAL = 24 * 60 * 60 * 1000L
    /** Si falla, se vuelve a intentar al cabo de una hora, no en cada apertura. */
    internal const val RETRY = 60 * 60 * 1000L
    internal const val MANUAL_GAP = 60 * 1000L
    private const val NOTICE = "allthis.version"
    private var lastManual = 0L

    /** Solo para las pruebas. */
    internal fun reset() { provider = GitHubUpdates(); lastManual = 0L }

    fun current(): String = runCatching { HostEnv.info().appVersion }.getOrDefault("")

    /** Pie de Ajustes: la versión instalada de verdad (antes era un texto fijo que se quedó en 0.14). */
    fun footer(version: String = current()): String = "AllThis para iPhone" + if (version.isBlank()) "" else " · versión $version"

    /** Por números: 0.14.0 es posterior a 0.9.22; «1.0» y «1.0.0» son iguales. */
    fun compare(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 }).let { if (it != 0) return it }
        return 0
    }

    /** La versión publicada, si es posterior a la instalada. */
    fun available(d: AppData, current: String = current()): AppRelease? = d.updateFound?.takeIf { current.isNotBlank() && compare(it.version, current) > 0 }

    /** Para enseñarla fuera de su pantalla: no si se eligió dejarla pasar. */
    fun toShow(d: AppData, current: String = current()): AppRelease? = available(d, current)?.takeIf { it.version != d.updateSkipped }

    /** [manual]: la persona lo pide. Solo, una vez al día como mucho. No toca nada si los datos no se pudieron leer. */
    suspend fun check(store: Store, manual: Boolean = false, now: Long = Store.now()): UpdateCheck {
        if (!store.readable) return UpdateCheck.OFF
        val d = store.data.value
        if (manual) { if (now - lastManual in 0 until MANUAL_GAP) return UpdateCheck.TOO_SOON; lastManual = now }
        else {
            if (!d.updateAuto) return UpdateCheck.OFF
            if (now - d.updateCheckedAt in 0 until INTERVAL) return UpdateCheck.TOO_SOON
        }
        val answer = runCatching { provider.latest() }.getOrElse { if (it is kotlin.coroutines.cancellation.CancellationException) throw it; UpdateAnswer(false) }
        if (!answer.ok) { store.update { it.copy(updateCheckedAt = now - INTERVAL + RETRY) }; return UpdateCheck.FAILED }
        val before = store.data.value.updateFound?.version
        store.update { it.copy(updateCheckedAt = now, updateFound = answer.release) }
        val found = available(store.data.value) ?: return UpdateCheck.UP_TO_DATE
        if (!manual && found.version != before && found.version != store.data.value.updateSkipped)
            LocalNotice.post(NOTICE, "AllThis ${found.version} disponible", "Mira las novedades en Ajustes › Versiones de AllThis.")
        return UpdateCheck.NEW
    }

    /** Pone la descarga en la cola, que comprueba la huella y borra lo que no coincide. Null si empieza; si no, por qué no. */
    fun download(store: Store, r: AppRelease): String? {
        if (r.sha256.isBlank()) return "Esta versión no tiene huella publicada: no se puede comprobar. Ábrela en la página oficial."
        if (job(r)?.finished == false) return null
        return DownloadQueue.enqueue(store, provider.source, r.tag, GitHub.Asset("AllThis-${r.version}.ipa", r.size, 0, r.url, "sha256:${r.sha256}"), r.sha256)
    }

    fun job(r: AppRelease): DownloadJob? = DownloadQueue.jobs.lastOrNull { it.repo == provider.source && it.tag == r.tag }

    /** El archivo ya descargado y comprobado con la huella publicada, si sigue en su sitio. */
    fun ready(d: AppData, r: AppRelease): FinderDownload? = d.finderDownloads.firstOrNull {
        it.repo == provider.source && it.tag == r.tag && it.verified == true && it.sha256.equals(r.sha256, true) && AppDisk.exists(AppDisk.documents() + "/" + it.path)
    }

    fun howTo(mode: InstallMode): String = when (mode) {
        InstallMode.LIVECONTAINER -> "En la hoja de iOS elige LiveContainer e instálala sobre la AllThis que ya tienes, con su misma carpeta de datos. No borres la actual antes."
        else -> "En la hoja de iOS elige la app con la que instalaste AllThis (por ejemplo, SideStore) y usa el mismo Apple ID. No borres la actual antes: se borrarían sus datos."
    }
}

fun Store.setUpdateAuto(on: Boolean) = update { it.copy(updateAuto = on) }
fun Store.skipUpdate(version: String) = update { it.copy(updateSkipped = version) }
