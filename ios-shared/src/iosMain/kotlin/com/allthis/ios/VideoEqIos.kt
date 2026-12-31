package com.allthis.ios.data

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.free
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import platform.CoreAudioTypes.AudioBufferList
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.kAudioFormatFlagIsFloat
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreMedia.CMItemCountVar
import platform.CoreMedia.CMTimeRange
import platform.MediaToolbox.MTAudioProcessingTapCallbacks
import platform.MediaToolbox.MTAudioProcessingTapCreate
import platform.MediaToolbox.MTAudioProcessingTapFlagsVar
import platform.MediaToolbox.MTAudioProcessingTapGetSourceAudio
import platform.MediaToolbox.MTAudioProcessingTapGetStorage
import platform.MediaToolbox.MTAudioProcessingTapRef
import platform.MediaToolbox.MTAudioProcessingTapRefVar
import platform.MediaToolbox.kMTAudioProcessingTapCallbacksVersion_0
import platform.MediaToolbox.kMTAudioProcessingTapCreationFlag_PreEffects
import platform.MediaToolbox.kMTAudioProcessingTapFlag_StartOfStream
import kotlin.concurrent.Volatile
import kotlin.math.abs

/**
 * El ecualizador de una pista: iOS da el sonido antes de reproducirlo o exportarlo (MTAudioProcessingTap, iOS 6), y aquí se cambia. Va antes del volumen: primero el tono, y luego a cuánto
 * suena. [work] se llama desde el hilo del sonido: ni reserva memoria ni espera a nadie.
 */
@OptIn(ExperimentalForeignApi::class)
internal class ToneTap(private val line: ToneLine) {
    /** El sonido llega de una manera que no se sabe cambiar: ha pasado tal cual. */
    @Volatile var odd = false; private set
    /** A mitad, iOS no ha dado el sonido: ahí ha quedado un silencio. */
    @Volatile var lost = false; private set
    private var rate = 0.0; private var fit = false
    /** Por dónde va, por si iOS no lo dice. */
    private var next = 0.0
    private val span = nativeHeap.alloc<CMTimeRange>(); private val flags = nativeHeap.alloc<MTAudioProcessingTapFlagsVar>()

    private fun ready(f: AudioStreamBasicDescription) {
        fit = f.mFormatID == kAudioFormatLinearPCM && f.mFormatFlags and kAudioFormatFlagIsFloat != 0u && f.mBitsPerChannel == 32u && f.mSampleRate > 0 && f.mChannelsPerFrame > 0u
        if (!fit) odd = true else { rate = f.mSampleRate; line.ready(rate, f.mChannelsPerFrame.toInt()) }
    }
    private fun work(tap: MTAudioProcessingTapRef?, n: Long, list: CPointer<AudioBufferList>?, got: CPointer<CMItemCountVar>?, out: CPointer<MTAudioProcessingTapFlagsVar>?) {
        flags.value = 0u; if (MTAudioProcessingTapGetSourceAudio(tap, n, list, flags.ptr, span.ptr, got) != 0) { got?.pointed?.value = 0; if (next < line.end.toDouble() / VideoTime.SECOND - 0.05) lost = true; return }
        out?.pointed?.value = flags.value; val many = got?.pointed?.value?.toInt() ?: 0; if (!fit || many <= 0 || list == null) return
        val s = span.start; val d = span.duration; val known = s.flags and 1u != 0u && s.flags and 28u == 0u && s.timescale > 0; val at = if (known) s.value.toDouble() / s.timescale else next
        // Tras un salto, lo que viene no sigue a lo de antes.
        if (flags.value and kMTAudioProcessingTapFlag_StartOfStream != 0u || abs(at - next) > 0.02) line.clear()
        // A otra velocidad, lo que dura en la pista no es lo que duran las muestras.
        val step = if (known && d.flags and 1u != 0u && d.flags and 28u == 0u && d.timescale > 0 && d.value > 0) d.value.toDouble() / d.timescale / many else 1 / rate
        next = at + step * many
        line.over(at, step, many) { a, b -> var ch = 0
            for (i in 0 until list.pointed.mNumberBuffers.toInt()) { val q = list.pointed.mBuffers[i]; val wide = q.mNumberChannels.toInt(); val px = q.mData?.reinterpret<FloatVar>()
                if (px != null) for (c in 0 until wide) for (k in a until b) { val x = k * wide + c; px[x] = line.next(ch + c, k, px[x]) }
                ch += wide } }
    }
    private fun free() { nativeHeap.free(span); nativeHeap.free(flags) }

    companion object {
        private fun of(tap: MTAudioProcessingTapRef?) = MTAudioProcessingTapGetStorage(tap)?.asStableRef<ToneTap>()
        /** Lo que se le pone a una pista, y hay que soltar; null si iOS no lo da. */
        fun make(t: ToneTap): MTAudioProcessingTapRef? = memScoped {
            val ref = StableRef.create(t); val c = alloc<MTAudioProcessingTapCallbacks>()
            c.version = kMTAudioProcessingTapCallbacksVersion_0; c.clientInfo = ref.asCPointer()
            c.init = staticCFunction { _, info, storage -> storage?.pointed?.value = info }
            c.finalize = staticCFunction { tap -> of(tap)?.let { it.get().free(); it.dispose() } }
            c.prepare = staticCFunction { tap, _, format -> if (format != null) of(tap)?.get()?.ready(format.pointed) }
            c.unprepare = staticCFunction { _ -> }
            c.process = staticCFunction { tap, n, _, list, got, out -> of(tap)?.get()?.work(tap, n, list, got, out) }
            val out = alloc<MTAudioProcessingTapRefVar>()
            // Si no lo crea, no se sabe si ya ha soltado lo suyo: se dejan unos bytes sin soltar antes que soltarlos dos veces, que cerraría la app.
            if (MTAudioProcessingTapCreate(null, c.ptr, kMTAudioProcessingTapCreationFlag_PreEffects, out.ptr) != 0) null else out.value
        }
    }
}
