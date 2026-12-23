package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Ajustes guardados con nombre: el color, el filtro y los efectos de una edición, sin su recorte ni sus giros. */
@Serializable
data class PhotoLook(val id: Int, val name: String, val edit: PhotoEdit)

/**
 * Ajustes propios, en Documentos/editor/ajustes.json. Un archivo que no se puede leer no se toma por vacío: se dice y no se escribe
 * encima.
 */
object PhotoLooks {
    const val MAX = 50
    private const val PROBLEM = "No se pueden leer tus ajustes guardados ahora. No se ha borrado nada."
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun path() = PhotoProjects.root() + "/ajustes.json"

    private val _copied = MutableStateFlow<PhotoEdit?>(null)
    /** Lo último copiado, para ponerlo en otra foto. Solo mientras la app está abierta. */
    val copied: StateFlow<PhotoEdit?> = _copied.asStateFlow()
    fun copy(e: PhotoEdit?) { _copied.value = e?.withoutShape()?.clamped() }

    fun load(): Result<List<PhotoLook>> {
        if (!AppDisk.exists(path())) return Result.success(emptyList())
        return AppDisk.readText(path())?.let { t -> runCatching { json.decodeFromString<List<PhotoLook>>(t) }.getOrNull() }?.let { l -> Result.success(l.map { it.copy(edit = it.edit.withoutShape().clamped()) }) } ?: Result.failure(IllegalStateException(PROBLEM))
    }

    private fun change(f: (List<PhotoLook>) -> Result<List<PhotoLook>>): Result<List<PhotoLook>> {
        val next = f(load().getOrElse { return Result.failure(it) }).getOrElse { return Result.failure(it) }
        return if (AppDisk.writeText(path(), json.encodeToString(next))) Result.success(next) else Result.failure(IllegalStateException("No se han podido guardar los ajustes (¿falta espacio?)."))
    }

    fun add(name: String, e: PhotoEdit): Result<List<PhotoLook>> = change { l ->
        if (l.size >= MAX) Result.failure(IllegalStateException("Ya hay $MAX ajustes guardados. Quita alguno para guardar otro."))
        else Result.success(l + PhotoLook((l.maxOfOrNull { it.id } ?: 0) + 1, Designs.cut(name.trim(), 40).ifBlank { "Ajustes" }, e.withoutShape().clamped()))
    }
    fun remove(id: Int): Result<List<PhotoLook>> = change { l -> Result.success(l.filter { it.id != id }) }
}

/** Qué exportar de un lote. */
data class BatchRequest(override val ids: List<String>, override val toPhotos: Boolean, val size: ExportSize, val quality: ExportQuality) : ExportAsk
