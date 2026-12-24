package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.min
import kotlin.math.roundToLong

/** Un audio traído al proyecto: una copia exacta. [name], cómo se llamaba. */
@Serializable
data class VideoAudio(val file: String, val duration: Long, val name: String = "")

/** Un sonido añadido: de [from] a [to] de [file], desde el principio del vídeo. Nunca lo alarga: si dura más, se corta donde acaba. */
@Serializable
data class VideoSound(val id: Int, val file: String, val from: Long, val to: Long, val volume: Float = 1f, val fadeIn: Long = 0, val fadeOut: Long = 0) {
    fun clamped() = copy(volume = if (volume.isNaN()) 1f else volume.coerceIn(0f, 1f), fadeIn = fadeIn.coerceIn(0, VideoClip.FADE), fadeOut = fadeOut.coerceIn(0, VideoClip.FADE))
    /** Cuánto suena en un vídeo que dura [total]. */
    fun length(total: Long): Long = min(to - from, total)
    /** Lo que se oye. La bajada acaba donde deja de sonar, aunque el archivo siga; si la subida y la bajada no caben, se reparten el sitio en proporción. */
    fun heard(total: Long): VideoPlan.Heard? {
        val long = length(total); if (long <= 0) return null
        val sum = fadeIn + fadeOut; val up = if (sum <= long) fadeIn else (long * (fadeIn.toDouble() / sum)).roundToLong(); val down = if (sum <= long) fadeOut else long - up
        return VideoPlan.Heard(file, 0, long, from, from + long, listOf(VideoPlan.Ramp(0, up, 0f, volume), VideoPlan.Ramp(up, long - up - down, volume, volume), VideoPlan.Ramp(long - down, down, volume, 0f)).filter { it.length > 0 })
    }
    companion object {
        /** Detrás de un vídeo que ya suena, la música empieza más baja: para que no tape lo que se dice. */
        const val BEHIND = 0.5f
    }
}
