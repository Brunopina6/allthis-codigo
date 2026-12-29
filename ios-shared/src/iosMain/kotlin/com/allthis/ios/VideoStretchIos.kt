package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.usePinned
import platform.AVFAudio.*
import platform.AVFoundation.*
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreFoundation.CFRelease
import platform.CoreMedia.CMBlockBufferCopyDataBytes
import platform.CoreMedia.CMBlockBufferGetDataLength
import platform.CoreMedia.CMSampleBufferGetDataBuffer
import platform.CoreMedia.CMSampleBufferGetPresentationTimeStamp
import platform.CoreMedia.CMTimeConvertScale
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.CMTimeRangeMake
import platform.CoreMedia.kCMTimeRoundingMethod_RoundHalfAwayFromZero
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.posix.FILE
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fseek
import platform.posix.fwrite
import platform.posix.usleep
import kotlinx.cinterop.useContents
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * El sonido de un trozo a otra velocidad, con su tono, en un archivo aparte. Para exportar no vale dejárselo al montaje: con la velocidad cambiada, el
 * mezclador de iOS se adelanta a lo que le va llegando y escribe silencio («scheduling rate change at unscaled t=48000, but we previously did a
 * conversion for t=104959», 52423345514). AVAudioEngine a mano (iOS 11) no corre contra nadie: da cada tramo cuando se le pide.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal object VideoStretch {
    const val RATE = 48_000
    private const val BLOCK = 4096

    /** Un WAV de 16 bits en estéreo que se escribe a trozos: con vídeos largos no cabe en memoria. */
    private class Wav(path: String) {
        private val f: CPointer<FILE>? = fopen(path, "wb"); var frames = 0L; private set
        var ok = f != null; private set
        init { put(head(0)) }
        private fun put(b: ByteArray) { if (ok && b.isNotEmpty()) ok = b.usePinned { fwrite(it.addressOf(0), 1.convert(), b.size.convert(), f) }.toInt() == b.size }
        fun add(b: ByteArray) { put(b); frames += b.size / 4 }
        fun silence(n: Long) { var left = n; while (ok && left > 0) { val k = minOf(left, BLOCK.toLong()).toInt(); add(ByteArray(k * 4)); left -= k } }
        /** Con su duración escrita al principio. */
        fun close(): Boolean { if (f == null) return false; if (ok) ok = fseek(f, 0, SEEK_SET) == 0; put(head(frames)); return fclose(f) == 0 && ok }
        private fun head(n: Long): ByteArray { val o = ByteArray(44); var at = 0; val size = n * 4
            fun text(s: String) = s.forEach { o[at++] = it.code.toByte() }
            fun num(v: Long, k: Int) = repeat(k) { o[at++] = (v shr (8 * it)).toByte() }
            text("RIFF"); num(36 + size, 4); text("WAVEfmt "); num(16, 4); num(1, 2); num(2, 2); num(RATE.toLong(), 4); num(RATE * 4L, 4); num(4, 2); num(16, 2); text("data"); num(size, 4); return o }
    }

    /** De [from] a [to] del sonido [track] de [a], [speed] veces más rápido, en [out], para que dure [long]. Falso si no se puede o se cancela. */
    fun make(a: AVAsset, track: AVAssetTrack, from: Long, to: Long, long: Long, out: String, go: () -> Boolean, progress: (Float) -> Unit): Boolean {
        // Un WAV no puede decir que mide más de 4 GB.
        if (maxOf(samples(to - from), samples(long) + 1) * 4 + 36 > 0xFFFFFFFFL) return false
        val plain = "$out.original.wav"
        return try { copy(a, track, from, to, plain, go) { progress(it / 2) } && stretch(plain, (to - from).toDouble() / long, samples(long) + /* que nunca falte por redondear */ 1, out, go) { progress(0.5f + it / 2) } } finally { NSFileManager.defaultManager.removeItemAtPath(plain, error = null) }
    }
    private fun samples(t: Long) = (t.toDouble() * RATE / VideoTime.SECOND).roundToLong()
    private fun time(t: Long) = CMTimeMake(t, VideoTime.SECOND.toInt())

    /** Tal cual, pero a 48 000 muestras por segundo y en estéreo, con cada muestra a su hora. */
    private fun copy(a: AVAsset, track: AVAssetTrack, from: Long, to: Long, out: String, go: () -> Boolean, progress: (Float) -> Unit): Boolean = autoreleasepool {
        val r = AVAssetReader.assetReaderWithAsset(a, error = null) ?: return@autoreleasepool false
        val o = AVAssetReaderTrackOutput.assetReaderTrackOutputWithTrack(track, outputSettings = mapOf<Any?, Any?>(AVFormatIDKey to kAudioFormatLinearPCM.toInt(), AVSampleRateKey to RATE, AVNumberOfChannelsKey to 2, AVLinearPCMBitDepthKey to 16, AVLinearPCMIsFloatKey to false, AVLinearPCMIsBigEndianKey to false, AVLinearPCMIsNonInterleaved to false))
        if (!r.canAddOutput(o)) return@autoreleasepool false
        r.addOutput(o); r.setTimeRange(CMTimeRangeMake(time(from), time(to - from))); val w = Wav(out); val all = samples(to - from)
        if (!r.startReading()) { w.close(); return@autoreleasepool false }
        while (w.ok) { if (!go()) break
            val more = autoreleasepool { val s = o.copyNextSampleBuffer() ?: return@autoreleasepool false
                try {
                    val d = CMSampleBufferGetDataBuffer(s); val size = d?.let { CMBlockBufferGetDataLength(it).toInt() } ?: 0; val t = CMSampleBufferGetPresentationTimeStamp(s)
                    if (size >= 4 && t.useContents { flags and 1u != 0u && flags and 28u == 0u }) {
                        val b = ByteArray(size); if (b.usePinned { CMBlockBufferCopyDataBytes(d, 0u, size.convert(), it.addressOf(0)) } != 0) return@autoreleasepool false
                        val at = samples(CMTimeConvertScale(t, VideoTime.SECOND.toInt(), kCMTimeRoundingMethod_RoundHalfAwayFromZero).useContents { value } - from)
                        // Un par de muestras de redondeo no son un hueco.
                        if (at > w.frames + 2) w.silence(minOf(at, all) - w.frames)
                        val skip = (w.frames - at).takeIf { it > 2 }?.coerceAtMost(size / 4L)?.toInt() ?: 0; val keep = minOf(size / 4L - skip, all - w.frames).toInt()
                        if (keep > 0) w.add(if (skip == 0 && keep * 4 == size) b else b.copyOfRange(skip * 4, (skip + keep) * 4))
                    }
                } finally { CFRelease(s) }
                true }
            if (!more) break; progress((w.frames.toFloat() / all.coerceAtLeast(1)).coerceIn(0f, 1f)) }
        val whole = r.status == AVAssetReaderStatusCompleted; if (!whole) r.cancelReading(); w.silence(all - w.frames)
        w.close() && whole && go()
    }

    private fun stretch(from: String, speed: Double, frames: Long, out: String, go: () -> Boolean, progress: (Float) -> Unit): Boolean = autoreleasepool {
        // Kotlin no devuelve null si iOS no puede abrirlo: lanza una excepción.
        val file = try { AVAudioFile(forReading = NSURL.fileURLWithPath(from), error = null) } catch (_: NullPointerException) { return@autoreleasepool false }; val format = file.processingFormat
        val engine = AVAudioEngine(); val player = AVAudioPlayerNode(); val pitch = AVAudioUnitTimePitch(); pitch.rate = speed.toFloat()
        engine.attachNode(player); engine.attachNode(pitch)
        if (!engine.enableManualRenderingMode(AVAudioEngineManualRenderingModeOffline, format = format, maximumFrameCount = BLOCK.toUInt(), error = null)) return@autoreleasepool false
        engine.connect(player, to = pitch, format = format); engine.connect(pitch, to = engine.mainMixerNode, format = format)
        if (!engine.startAndReturnError(null)) return@autoreleasepool false
        val w = Wav(out)
        try {
            player.scheduleFile(file, atTime = null, completionHandler = null); player.play()
            val b = AVAudioPCMBuffer(pCMFormat = format, frameCapacity = BLOCK.toUInt())
            // Lo que el efecto tarda en empezar a sonar no es del vídeo.
            var skip = (pitch.AUAudioUnit.latency * RATE).roundToLong(); var idle = 0
            while (w.ok && w.frames < frames) { if (!go()) break
                val fine = autoreleasepool {
                    when (engine.renderOffline(BLOCK.toUInt(), toBuffer = b, error = null)) {
                        AVAudioEngineManualRenderingStatusSuccess -> { val n = b.frameLength.toInt(); val ch = b.floatChannelData ?: return@autoreleasepool false; val l = ch[0]; val r = ch[1]; if (n == 0 || l == null || r == null) return@autoreleasepool false
                            val start = minOf(skip, n.toLong()).toInt(); skip -= start; val keep = minOf((n - start).toLong(), frames - w.frames).toInt(); val o = ByteArray(keep * 4)
                            for (i in 0 until keep) for (c in 0..1) { val v = ((if (c == 0) l else r)[start + i] * 32767f).roundToInt().coerceIn(-32768, 32767); val k = i * 4 + c * 2; o[k] = v.toByte(); o[k + 1] = (v shr 8).toByte() }
                            w.add(o); idle = 0; true }
                        // Ahora no puede: se le vuelve a pedir lo mismo.
                        AVAudioEngineManualRenderingStatusCannotDoInCurrentContext -> { usleep(1_000u); ++idle < 2_000 }
                        else -> false
                    }
                }
                if (!fine) break; progress((w.frames.toFloat() / frames).coerceIn(0f, 1f)) }
        } finally { player.stop(); engine.stop() }
        w.close() && w.frames == frames
    }
}
