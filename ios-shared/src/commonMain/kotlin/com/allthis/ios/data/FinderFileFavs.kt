package com.allthis.ios.data

import kotlinx.serialization.Serializable

/**
 * Archivo favorito de File Finder (como `FinderData.favorites` de Android, que guarda el `FoundFile`): de qué proyecto y versión
 * es, su enlace de descarga (la clave, igual que `downloadUrl` en Android), tamaño y la huella SHA-256 publicada si la hay,
 * para descargarlo luego con la misma comprobación.
 */
@Serializable
data class FinderFileFav(
    val repo: String,
    val tag: String,
    val name: String,
    val url: String,
    val size: Long = 0,
    /** Huella que publica GitHub («sha256:…»), si la hay. */
    val digest: String = "",
    val addedAt: Long = 0,
    /** 16-dic: sitio ([FinderSource.name]) y su página. Vacíos = GitHub, como antes. */
    val source: String = "",
    val page: String = "",
) {
    val from: FinderSource get() = FinderSource.of(source) ?: FinderSource.GITHUB
    /** Para volver a pedir la descarga con [GitHub.Asset] (comprobación SHA-256 incluida). */
    fun asset(): GitHub.Asset = GitHub.Asset(name, size, 0, url, digest)
    fun release(): GitHub.Release = GitHub.Release(tag, tag, "", false, listOf(asset()), "")
}

object FinderFileFavs {
    fun isFav(favs: List<FinderFileFav>, url: String): Boolean = favs.any { it.url == url }

    /** Marca o desmarca (por enlace, como Android): el nuevo va el primero. */
    fun toggle(favs: List<FinderFileFav>, repo: String, tag: String, a: GitHub.Asset, now: Long, source: FinderSource = FinderSource.GITHUB, page: String = ""): List<FinderFileFav> =
        if (isFav(favs, a.url)) favs.filterNot { it.url == a.url }
        else listOf(FinderFileFav(repo, tag, a.name, a.url, a.size, a.digest, now, if (source == FinderSource.GITHUB) "" else source.name, if (source == FinderSource.GITHUB) "" else page)) + favs
}

fun Store.toggleFinderFileFav(repo: String, tag: String, a: GitHub.Asset, source: FinderSource = FinderSource.GITHUB, page: String = "") =
    update { d -> d.copy(finderFileFavs = FinderFileFavs.toggle(d.finderFileFavs, repo, tag, a, Store.now(), source, page)) }

fun Store.removeFinderFileFav(url: String) = update { d -> d.copy(finderFileFavs = d.finderFileFavs.filterNot { it.url == url }) }
