package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFoundation.*
import platform.CoreGraphics.CGAffineTransform
import platform.CoreGraphics.CGAffineTransformConcat
import platform.CoreGraphics.CGAffineTransformMake
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectApplyAffineTransform
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMTime
import platform.CoreMedia.CMTimeConvertScale
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.CMTimeRangeMake
import platform.CoreMedia.kCMPersistentTrackID_Invalid
import platform.CoreMedia.kCMTimeRoundingMethod_RoundHalfAwayFromZero
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileWriteOutOfSpaceError
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_MSEC
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import platform.posix.usleep
import kotlin.math.roundToInt

private const val SCALE = VideoTime.SECOND.toInt()
@OptIn(ExperimentalForeignApi::class) private fun time(t: Long) = CMTimeMake(t, SCALE)
@OptIn(ExperimentalForeignApi::class) private fun ticks(t: CValue<CMTime>): Long = CMTimeConvertScale(t, SCALE, kCMTimeRoundingMethod_RoundHalfAwayFromZero).useContents { value }
/** Sin contexto, el tiempo «no válido» o indefinido no se puede convertir. */
@OptIn(ExperimentalForeignApi::class) private fun known(t: CValue<CMTime>) = t.useContents { flags and 1u != 0u && flags and 28u == 0u }

@OptIn(ExperimentalForeignApi::class) private fun asset(path: String): AVURLAsset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), options = mapOf<Any?, Any?>(AVURLAssetPreferPreciseDurationAndTimingKey to true))
@OptIn(ExperimentalForeignApi::class) private fun AVAsset.first(type: String?): AVAssetTrack? = tracksWithMediaType(type).firstOrNull() as? AVAssetTrack

/** La pista, ya derecha y con su esquina en (0, 0): cómo se consigue y cuánto mide. */
@OptIn(ExperimentalForeignApi::class)
private fun upright(t: AVAssetTrack): Triple<CValue<CGAffineTransform>, Double, Double> {
    val (w, h) = t.naturalSize.useContents { width to height }; val turn = t.preferredTransform
    return CGRectApplyAffineTransform(CGRectMake(0.0, 0.0, w, h), turn).useContents { Triple(CGAffineTransformConcat(turn, CGAffineTransformMake(1.0, 0.0, 0.0, 1.0, -origin.x, -origin.y)), size.width, size.height) }
}

/** La misma composición para ver y para exportar. [spots]: en qué pista cae cada trozo, y su imagen ya derecha. [heard]: los que tienen sonido. [added]: una pista por cada sonido añadido. */
@OptIn(ExperimentalForeignApi::class)
private class Built(val movie: AVMutableComposition, private val spots: List<Spot>, private val sound: AVMutableCompositionTrack?, private val heard: Set<Int>, private val added: List<AVMutableCompositionTrack>) {
    class Spot(val track: AVMutableCompositionTrack, val turn: CValue<CGAffineTransform>, val w: Double, val h: Double, val wide: Double, val tall: Double)

    /** Cómo se ve [plan], que tiene los mismos trozos que esta composición. */
    fun look(plan: VideoPlan): AVMutableVideoComposition = AVMutableVideoComposition.videoComposition().apply {
        setRenderSize(CGSizeMake(plan.width.toDouble(), plan.height.toDouble())); setFrameDuration(time(plan.frame))
        // Con color, el compositor propio; sin él, el de Apple.
        val painter = VideoPainterBridge.impl?.takeIf { plan.parts.any { p -> p.color != null } }
        if (painter != null) {
            setInstructions(plan.parts.mapIndexed { i, p -> val s = spots[i]; painter.instruction(VideoJob(s.track.trackID, p, plan.width, plan.height, place(p, s), s.wide, s.tall, p.color, plan.parts.getOrNull(i + 1)?.color, passes)) }); painter.install(this)
        } else setInstructions(plan.parts.zip(spots) { p, s ->
            val at = time(p.start); val layer = AVMutableVideoCompositionLayerInstruction.videoCompositionLayerInstructionWithAssetTrack(s.track).apply { setTransform(place(p, s), atTime = at) }
            AVMutableVideoCompositionInstruction.videoCompositionInstruction().apply { setTimeRange(CMTimeRangeMake(at, time(p.length))); setLayerInstructions(listOf(layer)) }
        })
        // Color normal (Rec. 709): un vídeo HDR se convierte igual en la vista y en lo exportado.
        setColorPrimaries(AVVideoColorPrimaries_ITU_R_709_2); setColorTransferFunction(AVVideoTransferFunction_ITU_R_709_2); setColorYCbCrMatrix(AVVideoYCbCrMatrix_ITU_R_709_2)
    }

    private val passes = VideoPasses()

    /** Derecho, girado, en espejo, a su tamaño y a su sitio, en ese orden. */
    private fun place(p: VideoPlan.Part, s: Spot): CValue<CGAffineTransform> {
        var m = s.turn; var w = s.w; var h = s.h
        // Un cuarto a la derecha, contando hacia abajo: (x, y) va a (alto − y, x).
        repeat(p.turns) { m = CGAffineTransformConcat(m, CGAffineTransformMake(0.0, 1.0, -1.0, 0.0, h, 0.0)); val o = w; w = h; h = o }
        if (p.flip) m = CGAffineTransformConcat(m, CGAffineTransformMake(-1.0, 0.0, 0.0, 1.0, w, 0.0))
        return CGAffineTransformConcat(m, CGAffineTransformMake(p.w / w, 0.0, 0.0, p.h / h, p.x.toDouble(), p.y.toDouble()))
    }

    /** Null si todo suena tal cual. */
    fun mix(plan: VideoPlan): AVMutableAudioMix? {
        val l = plan.parts.filterIndexed { i, _ -> i in heard }
        if (l.all { it.volume == 1f && it.fadeIn == 0L && it.fadeOut == 0L } && plan.heard.all { h -> h.ramps.all { it.a == 1f && it.b == 1f } }) return null
        val all = plan.heard.zip(added) { h, t -> AVMutableAudioMixInputParameters.audioMixInputParametersWithTrack(t).apply {
            for (r in h.ramps) if (r.a == r.b) setVolume(r.a, atTime = time(h.start + r.at)) else setVolumeRampFromStartVolume(r.a, toEndVolume = r.b, timeRange = CMTimeRangeMake(time(h.start + r.at), time(r.length)))
        } }.toMutableList()
        if (sound != null) { val q = AVMutableAudioMixInputParameters.audioMixInputParametersWithTrack(sound); all += q; for (p in l) { val v = p.volume; val s = p.slope ?: VideoSlope()
            if (p.fadeIn > 0) q.setVolumeRampFromStartVolume(v * s.a, toEndVolume = v * s.b, timeRange = CMTimeRangeMake(time(p.start), time(p.fadeIn))) else if (p.fadeOut < p.length) q.setVolume(v, atTime = time(p.start))
            if (p.fadeOut > 0) q.setVolumeRampFromStartVolume(v * s.c, toEndVolume = v * s.d, timeRange = CMTimeRangeMake(time(p.start + p.length - p.fadeOut), time(p.fadeOut)))
        } }
        return AVMutableAudioMix.audioMix().apply { setInputParameters(all) }
    }

    companion object {
        /** Null si algún vídeo o la música no se pueden leer. */
        fun of(plan: VideoPlan, dir: String): Built? {
            val movie = AVMutableComposition.composition(); val assets = mutableMapOf<String, AVURLAsset>(); val spots = mutableListOf<Spot>(); val heard = mutableSetOf<Int>()
            // Un archivo sin sonido en medio no corre el sonido de los demás: cada trozo se pone en su sitio.
            var sound: AVMutableCompositionTrack? = null
            plan.parts.forEachIndexed { i, p ->
                val a = assets.getOrPut(p.file) { asset("$dir/${p.file}") }; val v = a.first(AVMediaTypeVideo) ?: return null; val zero = v.timeRange.useContents { CMTimeMake(start.value, start.timescale) }.let(::ticks)
                // Vídeos de distinto tipo van en pistas distintas: la propia composición dice en cuál cabe.
                val into = movie.mutableTrackCompatibleWithTrack(v) ?: movie.addMutableTrackWithMediaType(AVMediaTypeVideo, kCMPersistentTrackID_Invalid) ?: return null
                val at = time(p.start); val cut = CMTimeRangeMake(time(zero + p.from), time(p.to - p.from))
                if (!into.insertTimeRange(cut, ofTrack = v, atTime = at, error = null)) return null
                if (p.to - p.from != p.length) into.scaleTimeRange(CMTimeRangeMake(at, time(p.to - p.from)), toDuration = time(p.length))
                val (turn, w, h) = upright(v); val (wide, tall) = v.naturalSize.useContents { width to height }; spots += Spot(into, turn, w, h, wide, tall)
                a.first(AVMediaTypeAudio)?.let { s ->
                    val (b, e) = s.timeRange.useContents { ticks(CMTimeMake(start.value, start.timescale)) to ticks(CMTimeMake(duration.value, duration.timescale)) }.let { (b, d) -> b to b + d }
                    // El sonido puede empezar más tarde o acabar antes que la imagen.
                    val from = maxOf(zero + p.from, b); val to = minOf(zero + p.to, e); if (to <= from) return@let
                    val track = sound ?: movie.addMutableTrackWithMediaType(AVMediaTypeAudio, kCMPersistentTrackID_Invalid)?.also { sound = it } ?: return null
                    val k = p.length.toDouble() / (p.to - p.from); val put = p.start + ((from - zero - p.from) * k).toLong(); val long = ((to - from) * k).toLong()
                    if (!track.insertTimeRange(CMTimeRangeMake(time(from), time(to - from)), ofTrack = s, atTime = time(put), error = null)) return null
                    if (k != 1.0) track.scaleTimeRange(CMTimeRangeMake(time(put), time(to - from)), toDuration = time(long))
                    heard += i
                }
            }
            val added = plan.heard.map { h ->
                val s = asset("$dir/${h.file}").first(AVMediaTypeAudio) ?: return null; val track = movie.addMutableTrackWithMediaType(AVMediaTypeAudio, kCMPersistentTrackID_Invalid) ?: return null
                val zero = s.timeRange.useContents { CMTimeMake(start.value, start.timescale) }.let(::ticks)
                if (!track.insertTimeRange(CMTimeRangeMake(time(zero + h.from), time(h.to - h.from)), ofTrack = s, atTime = time(h.start), error = null)) return null
                track
            }
            return Built(movie, spots, sound, heard, added)
        }
    }
}

/**
 * AVFoundation. La composición es la documentada por Apple: AVMutableComposition y las instrucciones de capa de su propio compositor (iOS 4).
 * PENDIENTE de comprobar en un iPhone: en Windows solo se compila.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal actual object VideoEngine {
    actual val available: Boolean get() = true
    actual val paints: Boolean get() = VideoPainterBridge.impl != null

    actual fun info(path: String): Pair<VideoSource?, String?> = autoreleasepool {
        val a = asset(path); if (a.hasProtectedContent()) return@autoreleasepool null to "Ese vídeo está protegido y no se puede usar."
        val v = a.first(AVMediaTypeVideo) ?: return@autoreleasepool null to "Ese archivo no lleva imagen, o este iPhone no lo puede leer."
        val long = v.timeRange.useContents { CMTimeMake(duration.value, duration.timescale) }; if (!known(long)) return@autoreleasepool null to "No se sabe cuánto dura ese vídeo."
        val (_, w, h) = upright(v); if (w < 2 || h < 2 || !a.isPlayable()) return@autoreleasepool null to "Este iPhone no puede leer ese vídeo."
        VideoSource(path.substringAfterLast('/'), w.roundToInt(), h.roundToInt(), ticks(long), v.nominalFrameRate.takeIf { it > 0 } ?: 30f, a.first(AVMediaTypeAudio) != null) to null
    }

    actual fun sound(path: String): Pair<Long?, String?> = autoreleasepool {
        val a = asset(path); if (a.hasProtectedContent()) return@autoreleasepool null to "Ese audio está protegido y no se puede usar."
        val s = a.first(AVMediaTypeAudio); if (s == null || !a.isPlayable() || !a.isComposable()) return@autoreleasepool null to "Este iPhone no puede leer ese audio."
        val long = s.timeRange.useContents { CMTimeMake(duration.value, duration.timescale) }; if (!known(long)) null to "No se sabe cuánto dura ese audio." else ticks(long) to null
    }

    actual fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) = autoreleasepool {
        val a = asset(path); val zero = a.first(AVMediaTypeVideo)?.timeRange?.useContents { CMTimeMake(start.value, start.timescale) }?.let(::ticks) ?: return@autoreleasepool
        val g = AVAssetImageGenerator.assetImageGeneratorWithAsset(a).apply { setAppliesPreferredTrackTransform(true); setMaximumSize(CGSizeMake(side.toDouble(), side.toDouble())); setRequestedTimeToleranceBefore(time(NEAR)); setRequestedTimeToleranceAfter(time(NEAR)) }
        for (t in times) { if (!go()) return@autoreleasepool; autoreleasepool { val c = g.copyCGImageAtTime(time(zero + t), actualTime = null, error = null); if (c != null) { UIImageJPEGRepresentation(UIImage.imageWithCGImage(c), 0.7)?.let { each(t, it.toByteArray()) }; CGImageRelease(c) } } }
    }

    actual fun export(plan: VideoPlan, dir: String, out: String, go: () -> Boolean, progress: (Float) -> Unit): String? = autoreleasepool {
        // Antes que sacarlo sin su color, no se exporta.
        if (!paints && plan.parts.any { it.color != null }) return@autoreleasepool "En este iPhone no se puede poner el color al vídeo."
        val b = Built.of(plan, dir) ?: return@autoreleasepool "No se puede leer uno de los vídeos o la música."
        val fit = AVAssetExportSession.exportPresetsCompatibleWithAsset(b.movie)
        val s = listOfNotNull(AVAssetExportPresetHEVCHighestQuality, AVAssetExportPresetHighestQuality).firstOrNull { it in fit }?.let { AVAssetExportSession.exportSessionWithAsset(b.movie, presetName = it) } ?: return@autoreleasepool "Este iPhone no puede exportar ese vídeo."
        val fm = NSFileManager.defaultManager; fm.createDirectoryAtPath(out.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null); fm.removeItemAtPath(out, error = null)
        s.setOutputURL(NSURL.fileURLWithPath(out)); s.setOutputFileType(AVFileTypeMPEG4); s.setShouldOptimizeForNetworkUse(true)
        s.setVideoComposition(b.look(plan)); b.mix(plan)?.let { s.setAudioMix(it) }; s.setAudioTimePitchAlgorithm(AVAudioTimePitchAlgorithmSpectral)
        // Con la pantalla apagada iOS corta la exportación.
        dispatch_async(dispatch_get_main_queue()) { Awake.hold(s) }
        try {
            s.exportAsynchronouslyWithCompletionHandler { }
            while (s.status < AVAssetExportSessionStatusCompleted) { if (!go()) s.cancelExport(); progress(s.progress); usleep(100_000u) }
        } finally { dispatch_async(dispatch_get_main_queue()) { Awake.drop(s) } }
        when (s.status) { AVAssetExportSessionStatusCompleted -> null; AVAssetExportSessionStatusCancelled -> PhotoExport.CANCELLED; else -> if (s.error?.code.let { it == AVErrorDiskFull || it == NSFileWriteOutOfSpaceError }) "No queda espacio en el iPhone para el vídeo." else "El iPhone no ha podido terminar la exportación. Deja AllThis abierta mientras exporta." }
    }

    /** Las miniaturas no necesitan el fotograma exacto. */
    private const val NEAR = VideoTime.SECOND / 4
}

@OptIn(ExperimentalForeignApi::class)
internal class VideoPlayerIos(private val onTime: (Long) -> Unit, private val onEnd: () -> Unit, private val onError: (String) -> Unit) : VideoPlayer {
    val player = AVPlayer()
    private var token = 0; private var playing = false; private var gone = false
    private var wanted: Long? = null; private var seeking = false
    /** Preparando otro montaje: lo que se pida mientras tanto se hace al terminar. */
    private var loading = false; private var start = false
    /** Lo que se está viendo, para cambiarle el aspecto sin prepararlo otra vez, y el aspecto pedido mientras se preparaba. */
    private var built: Built? = null; private var dress: VideoPlan? = null
    private val watch = player.addPeriodicTimeObserverForInterval(time(VideoTime.SECOND / 30), queue = dispatch_get_main_queue()) { t ->
        if (gone || !playing) Unit
        // Una llamada u otra app lo han parado.
        else if (player.timeControlStatus == AVPlayerTimeControlStatusPaused) { playing = false; onEnd() }
        else if (!seeking && known(t)) onTime(ticks(t))
    }
    private var ends = emptyList<Any>()

    override fun load(plan: VideoPlan, dir: String, at: Long) {
        val me = ++token; pause(); loading = true; dress = null; built = null; seeking = false; wanted = at
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            val b = Built.of(plan, dir)
            dispatch_async(dispatch_get_main_queue()) main@{
                if (gone || me != token) return@main
                if (b == null) { loading = false; return@main onError("No se puede leer uno de los vídeos o la música.") }
                val shown = dress ?: plan; dress = null; built = b
                val item = AVPlayerItem.playerItemWithAsset(b.movie).apply { setVideoComposition(b.look(shown)); b.mix(shown)?.let { setAudioMix(it) }; setAudioTimePitchAlgorithm(AVAudioTimePitchAlgorithmSpectral) }
                val c = NSNotificationCenter.defaultCenter; ends.forEach { c.removeObserver(it) }
                ends = listOf(AVPlayerItemDidPlayToEndTimeNotification, AVPlayerItemFailedToPlayToEndTimeNotification).map { n -> c.addObserverForName(n, `object` = item, queue = NSOperationQueue.mainQueue) { if (!gone && me == token) { playing = false; onEnd() } } }
                player.replaceCurrentItemWithPlayerItem(item); check(item, me, 0)
            }
        }
    }

    /** Hasta que está listo no se le puede pedir que vaya a ningún sitio: AVFoundation cerraría la app. Tampoco avisa si no puede, así que se mira. */
    private fun check(item: AVPlayerItem, me: Int, n: Int) {
        if (gone || me != token) return
        if (item.status == AVPlayerItemStatusReadyToPlay) { loading = false; go(); if (start) play(); return }
        if (item.status == AVPlayerItemStatusFailed || n > 375) { loading = false; return onError("No se puede ver el montaje ahora.") }
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (40 * NSEC_PER_MSEC.toLong())), dispatch_get_main_queue()) { check(item, me, n + 1) }
    }

    override fun look(plan: VideoPlan) {
        val b = built; val item = player.currentItem; if (b == null || item == null) { dress = plan; return }
        item.setVideoComposition(b.look(plan)); item.setAudioMix(b.mix(plan))
    }

    override fun play() { start = loading; if (loading) return; AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, error = null); playing = true; player.play() }
    override fun pause() { start = false; playing = false; player.pause() }

    /** Uno cada vez: mientras va a un sitio, solo se recuerda el último pedido (consejo de Apple, QA1820). */
    override fun seek(t: Long) { wanted = t; if (!seeking && !loading) go() }
    private fun go() {
        val t = wanted ?: return; if (player.currentItem?.status != AVPlayerItemStatusReadyToPlay) return
        wanted = null; seeking = true; val me = token
        player.seekToTime(time(t), toleranceBefore = time(0), toleranceAfter = time(0)) { _ -> dispatch_async(dispatch_get_main_queue()) { if (!gone && me == token) { seeking = false; go() } } }
    }

    override fun release() { gone = true; player.pause(); player.removeTimeObserver(watch); ends.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }; ends = emptyList(); player.replaceCurrentItemWithPlayerItem(null); built = null }
}

internal actual fun videoPlayer(onTime: (Long) -> Unit, onEnd: () -> Unit, onError: (String) -> Unit): VideoPlayer = VideoPlayerIos(onTime, onEnd, onError)
