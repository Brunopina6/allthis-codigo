package com.allthis.ios.data

import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Los tres tipos de proyecto de AllEdit. */
enum class StudioKind(val label: String, val plural: String) { VIDEO("Vídeo", "Vídeos"), PHOTO("Foto", "Fotos"), DESIGN("Diseño", "Diseños") }

/**
 * Un proyecto de AllEdit en la lista común. [name] null: no se puede leer. [detail]: lo que dura, las páginas o la medida. [problem]: por qué
 * no se abre; se enseña siempre, para que nada desaparezca sin decirlo.
 */
data class StudioItem(val kind: StudioKind, val id: String, val name: String?, val changed: Long, val detail: String?, val problem: String?)

/**
 * AllEdit (28-dic): fotos, vídeos y diseños en una sola lista. Solo lee: cada proyecto sigue en su carpeta, con su identificador y su
 * formato, y lo guardan y borran [PhotoProjects], [VideoProjects] y [DesignProjects].
 */
object Studio {
    fun list(kind: StudioKind): List<StudioItem> = when (kind) {
        StudioKind.PHOTO -> PhotoProjects.list().map { e -> StudioItem(kind, e.id, e.project?.name, e.project?.updatedAt ?: born(e.id), null, e.problem) }
        StudioKind.VIDEO -> VideoProjects.list().map { e -> StudioItem(kind, e.id, e.project?.name, e.project?.updatedAt ?: born(e.id), e.project?.let { lasts(it.edit.duration) }, e.problem) }
        StudioKind.DESIGN -> DesignProjects.list().map { e -> StudioItem(kind, e.id, e.project?.name, e.project?.updatedAt ?: born(e.id), e.project?.let(::sheets), e.problem) }
    }

    /** Lo último que se ha tocado, primero; con la misma fecha, siempre en el mismo orden. */
    fun merge(lists: Collection<List<StudioItem>>): List<StudioItem> = lists.flatten().sortedWith(compareByDescending<StudioItem> { it.changed }.thenBy { it.kind }.thenBy { it.id })

    /** Cuándo se creó, por su identificador (letra, milisegundos, guion y número): es lo único que se sabe de uno que no se puede leer. 0 si no lo dice. */
    internal fun born(id: String): Long = id.drop(1).substringBefore('-').toLongOrNull()?.takeIf { it > 0 } ?: 0

    /** «0:16», «1:02:05»: sin décimas, como en un reproductor. */
    private fun lasts(t: Long) = VideoTime.text(t).substringBefore(',')
    private fun sheets(p: DesignProject) = if (p.pages.size > 1) "${p.pages.size} páginas" else "${p.page.width} × ${p.page.height}"

    /** «Hoy, 18:20», «Ayer, 9:05», «24 dic» o «24 dic 2025». Null si no se sabe. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun date(ms: Long, now: Long): String? {
        if (ms <= 0) return null
        fun local(t: Long) = Instant.fromEpochMilliseconds(t).toLocalDateTime(TimeZone.currentSystemDefault())
        val at = local(ms); val day = at.date; val today = local(now).date; val hour = "${at.hour}:${at.minute.toString().padStart(2, '0')}"
        return when (day.daysUntil(today)) {
            0 -> "Hoy, $hour"; 1 -> "Ayer, $hour"
            else -> Format.date(day.toString()).let { if (day.year == today.year) it.substringBeforeLast(' ') else it }
        }
    }
}
