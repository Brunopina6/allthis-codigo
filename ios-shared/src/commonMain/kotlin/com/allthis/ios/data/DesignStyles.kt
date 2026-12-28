package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Un aspecto guardado con nombre. Sirve para textos y para formas: cada uno toma lo que le corresponde. */
@Serializable
data class DesignStyle(
    val id: Int, val name: String, val kind: DesignKind, val color: Long, val color2: Long? = null, val gradient: Float = 0f, val opacity: Float = 1f,
    val font: DesignFont = DesignFont.SYSTEM, val bold: Boolean = false, val italic: Boolean = false, val align: DesignAlign = DesignAlign.CENTER, val spacing: Float = 0f, val line: Float = 0f, val own: DesignLetter? = null,
    val shadow: DesignShadow? = null, val edge: Float = 0f, val edgeColor: Long = 0xFFFFFFFF, val soft: Float = 0f,
    /** Guardado cuando ya había efectos. Uno anterior no sabe nada de ellos: no quita los que tenga el objeto. */
    val effects: Boolean = false,
) {
    /** El texto, el tamaño y el sitio no cambian. */
    fun on(i: DesignItem): DesignItem = look(if (i.kind == DesignKind.IMAGE || !effects && shadow == null && edge <= 0f && soft <= 0f) i else i.copy(shadow = shadow, edge = edge, edgeColor = edgeColor, soft = soft))
    private fun look(i: DesignItem): DesignItem = when (i.kind) {
        DesignKind.IMAGE -> i
        DesignKind.SHAPE -> if (i.painted) i.copy(color = color, color2 = color2, gradient = gradient, opacity = opacity) else i.copy(opacity = opacity)
        DesignKind.TEXT -> i.copy(color = color, color2 = color2, gradient = gradient, opacity = opacity).let { if (kind == DesignKind.TEXT) it.copy(font = font, own = own, bold = bold, italic = italic, align = align, spacing = spacing, line = line) else it }
    }
}

/**
 * Estilos reutilizables, en Documentos/disenos/estilos.json. Un archivo que no se puede leer no se toma por vacío: se dice y no se
 * escribe encima.
 */
object DesignStyles {
    const val MAX = 50
    private const val PROBLEM = "No se pueden leer tus estilos ahora. No se ha borrado nada."
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun path() = DesignProjects.root() + "/estilos.json"

    /** La lista, o el motivo por el que no se puede leer. */
    fun load(): Result<List<DesignStyle>> {
        if (!AppDisk.exists(path())) return Result.success(emptyList())
        return AppDisk.readText(path())?.let { t -> runCatching { json.decodeFromString<List<DesignStyle>>(t) }.getOrNull() }?.let { Result.success(it) } ?: Result.failure(IllegalStateException(PROBLEM))
    }

    private fun change(f: (List<DesignStyle>) -> Result<List<DesignStyle>>): Result<List<DesignStyle>> {
        val next = f(load().getOrElse { return Result.failure(it) }).getOrElse { return Result.failure(it) }
        return if (AppDisk.writeText(path(), json.encodeToString(next))) Result.success(next) else Result.failure(IllegalStateException("No se han podido guardar los estilos (¿falta espacio?)."))
    }

    /** Con la letra propia de [i], si la lleva: sin su copia, el estilo la perdería al borrar el diseño o la foto de donde sale. */
    fun add(name: String, i: DesignItem): Result<List<DesignStyle>> = change { l ->
        if (l.size >= MAX) Result.failure(IllegalStateException("Ya hay $MAX estilos. Quita alguno para guardar otro."))
        else if (i.own != null && !DesignLetters.keep(i.own)) Result.failure(IllegalStateException("No se ha podido guardar la letra «${i.own.name}» con el estilo (¿falta espacio?)."))
        else Result.success(l + DesignStyle((l.maxOfOrNull { it.id } ?: 0) + 1, Designs.cut(name.trim(), 40).ifBlank { "Estilo" }, i.kind, i.color, i.color2, i.gradient, i.opacity, i.font, i.bold, i.italic, i.align, i.spacing, i.line, i.own, i.shadow, i.edge, i.edgeColor, i.soft, effects = true))
    }.also { if (it.isFailure) i.own?.let(DesignLetters::drop) }

    fun remove(id: Int): Result<List<DesignStyle>> = load().getOrNull()?.firstOrNull { it.id == id }?.own.let { own -> change { l -> Result.success(l.filter { it.id != id }) }.also { if (it.isSuccess && own != null) DesignLetters.drop(own) } }
}
