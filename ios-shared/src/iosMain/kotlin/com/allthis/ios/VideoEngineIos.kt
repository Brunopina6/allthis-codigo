package com.allthis.ios.data

import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_queue_create
import platform.Foundation.CFBridgingRetain
import platform.CoreMedia.CMSampleBufferRef
import platform.CoreMedia.CMAudioFormatDescriptionGetStreamBasicDescription
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.AVFAudio.AVEncoderBitRateKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVLinearPCMBitDepthKey
import platform.AVFAudio.AVLinearPCMIsBigEndianKey
import platform.AVFAudio.AVLinearPCMIsFloatKey
import platform.AVFAudio.AVLinearPCMIsNonInterleaved
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreMedia.CMSampleBufferGetNumSamples
import platform.CoreMedia.CMSampleBufferGetPresentationTimeStamp
import platform.CoreVideo.kCVPixelBufferPixelFormatTypeKey
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.CoreVideo.kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSError
import platform.Foundation.NSPOSIXErrorDomain
import platform.Foundation.NSUnderlyingErrorKey
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationState
import platform.posix.ENOSPC
import kotlin.concurrent.Volatile
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.get
import kotlinx.cinterop.useContents
import platform.AVFAudio.AVAudioFile
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFoundation.*
import platform.CoreGraphics.CGAffineTransform
import platform.CoreGraphics.CGAffineTransformConcat
import platform.CoreGraphics.CGAffineTransformMake
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectApplyAffineTransform
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreGraphics.kCGColorSpaceSRGB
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
import kotlin.math.log10
import kotlin.math.roundToInt

private const val SCALE = VideoTime.SECOND.toInt()
@OptIn(ExperimentalForeignApi::class) private fun time(t: Long) = CMTimeMake(t, SCALE)
@OptIn(ExperimentalForeignApi::class) internal fun ticks(t: CValue<CMTime>): Long = CMTimeConvertScale(t, SCALE, kCMTimeRoundingMethod_RoundHalfAwayFromZero).useContents { value }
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

/** La misma composición para ver y para exportar. [spots]: en qué pista cae cada trozo, y su imagen ya derecha. [added]: las pistas de los sonidos añadidos, con los puestos de los que van en cada una: uno, o los que se siguen porque se dividió. [above]: lo mismo que [spots], para los vídeos de encima. [floors]: las pistas de sonido de unos y otros, con los puestos de los que suenan en cada una (los de encima, detrás de los trozos). */
@OptIn(ExperimentalForeignApi::class)
private class Built(val movie: AVMutableComposition, private val spots: List<Spot>, private val added: List<Pair<AVMutableCompositionTrack, List<Int>>>, private val above: List<Spot>, private val floors: List<Pair<AVMutableCompositionTrack, List<Int>>>) {
    /** Una pista para vídeos que no coinciden. [probe]: una composición aparte con el primero, para preguntar a iOS si otro cabe en la misma pista. */
    class Floor(val track: AVMutableCompositionTrack, val probe: AVMutableComposition) { var end = 0L }
    /** Una pista de sonido, hasta dónde está ocupada y quién suena en ella. [kind]: cómo es el sonido que lleva; otro va en otra pista. Con ecualizador, al pasar de uno a otro dentro de la misma, iOS se quedó esperando para siempre al exportar (52902505402). */
    class Voice(val track: AVMutableCompositionTrack, val kind: String) { var end = 0L; val heard = mutableListOf<Int>() }
    class Spot(val track: AVMutableCompositionTrack, val turn: CValue<CGAffineTransform>, val w: Double, val h: Double, val wide: Double, val tall: Double)

    /** Cómo se ve [plan], que tiene los mismos trozos que esta composición. [own]: con el compositor propio aunque no lleve color. [draw]: con las capas encima; sin él no se ponen, que en la vista previa las dibuja la pantalla. */
    fun look(plan: VideoPlan, own: Boolean = false, draw: VideoDraw? = null): AVMutableVideoComposition = AVMutableVideoComposition.videoComposition().apply {
        setRenderSize(CGSizeMake(plan.width.toDouble(), plan.height.toDouble())); setFrameDuration(time(plan.frame))
        // Con color o con capas, el compositor propio; sin nada, el de Apple.
        val stamps = draw?.takeIf { plan.over.isNotEmpty() }?.let { VideoStamps(it, plan.width, plan.height, plan.shots.map { s -> s.runs.size }.let { l -> l.indices.maxOfOrNull { n -> l[n] + (l.getOrNull(n + 1) ?: 0) } ?: 2 }) }; val moving = plan.over.filter { it.move != null }.associateBy { it.id }; val still = VideoStill()
        val painter = VideoPainterBridge.impl?.takeIf { own || stamps != null || plan.dressed }
        if (painter != null) {
            // Sin capas, un tramo por trozo.
            val shots = plan.shots(stamps != null); val high = plan.tops.zip(above) { t, s -> VideoTopJob(s.track.trackID, t, place(t.part, s), s.wide, s.tall) }
            setInstructions(shots.mapIndexed { n, t -> val p = plan.parts[t.part]; val s = spots[t.part]; val then = shots.getOrNull(n + 1)
                painter.instruction(VideoJob(s.track.trackID, p, plan.width, plan.height, place(p, s), s.wide, s.tall, p.color, (if (t.cross) emptyList() else listOfNotNull(plan.parts.getOrNull(t.part + 1)?.color?.let { VideoDye(it) })) + then?.tops.orEmpty().mapNotNull { plan.tops[it].dye }, passes, t, stamps, t.tops.map { high[it] }, if (t.cross) { val q = plan.parts[t.part - 1]; val z = spots[t.part - 1]; VideoBase(z.track.trackID, q, place(q, z), z.wide, z.tall) } else null, plan.frame, films, if (t.cross) null else plan.parts.getOrNull(t.part + 1), moving, then, still.takeIf { DesignMovie.still(plan, t) }, then?.tops.orEmpty().map { plan.tops[it] }.filter { it.mask != null })) }); painter.install(this)
        // Sin compositor propio no hay transiciones: corte seco, sin que dos tramos coincidan. Exportar así se niega antes.
        } else setInstructions(plan.parts.mapIndexed { n, p -> val s = spots[n]
            val at = time(p.start); val layer = AVMutableVideoCompositionLayerInstruction.videoCompositionLayerInstructionWithAssetTrack(s.track).apply { setTransform(place(p, s), atTime = at) }
            AVMutableVideoCompositionInstruction.videoCompositionInstruction().apply { setTimeRange(CMTimeRangeMake(at, time((plan.parts.getOrNull(n + 1)?.start ?: (p.start + p.length)) - p.start))); setLayerInstructions(listOf(layer)) }
        })
        // Color normal (Rec. 709): un vídeo HDR se convierte igual en la vista y en lo exportado.
        setColorPrimaries(AVVideoColorPrimaries_ITU_R_709_2); setColorTransferFunction(AVVideoTransferFunction_ITU_R_709_2); setColorYCbCrMatrix(AVVideoYCbCrMatrix_ITU_R_709_2)
    }

    private val passes = VideoPasses()
    private val films = VideoFilms()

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
        missed = false; taps.clear(); val every = plan.parts + plan.tops.map { it.part }
        if (floors.flatMap { f -> f.second.map { every[it] } }.all { it.volume == 1f && it.fadeIn == 0L && it.fadeOut == 0L && it.low.isEmpty() && it.level.isEmpty() && it.tone == null } && plan.heard.all { h -> h.tone == null && h.ramps.all { it.a == 1f && it.b == 1f } }) return null
        val all = added.map { (t, on) -> AVMutableAudioMixInputParameters.audioMixInputParametersWithTrack(t).apply { val l = on.map { plan.heard[it] }
            level(l.map { it.start to it.ramps }); tone(l.mapNotNull { h -> h.tone?.let { ToneLine.Span(h.start, h.start + h.length, it) } })
        } }.toMutableList()
        for ((t, on) in floors) { val q = AVMutableAudioMixInputParameters.audioMixInputParametersWithTrack(t); all += q; q.level(on.map { every[it] }.map { it.start to it.ramps }); q.tone(on.map { every[it] }.mapNotNull { p -> p.tone?.let { ToneLine.Span(p.start, p.start + p.length, it) } }) }
        return AVMutableAudioMix.audioMix().apply { setInputParameters(all) }
    }

    /** También lo que no cambia va como un tramo: con setVolume(_:at:) solo, iOS desliza el volumen de un punto al siguiente (medido en 52423345514). Y sin saltos entre tramos: [VideoPlan.joined]. */
    private fun AVMutableAudioMixInputParameters.level(l: List<Pair<Long, List<VideoPlan.Ramp>>>) { for (r in VideoPlan.joined(l)) setVolumeRampFromStartVolume(r.a, toEndVolume = r.b, timeRange = CMTimeRangeMake(time(r.at), time(r.length))) }

    /** Algún ecualizador no se ha podido poner: se oiría sin él. */
    val untoned: Boolean get() = missed || taps.any { it.odd }
    /** En algún momento iOS no ha dado el sonido para cambiarlo. */
    val lost: Boolean get() = taps.any { it.lost }
    private var missed = false; private val taps = mutableListOf<ToneTap>()
    private fun AVMutableAudioMixInputParameters.tone(l: List<ToneLine.Span>) { if (l.isEmpty()) return; val t = ToneTap(ToneLine(l)); val tap = ToneTap.make(t); if (tap == null) { missed = true; return }; taps += t; setAudioTapProcessor(tap); CFRelease(tap) }

    /** El sonido de un trozo: de [from] a [to] de su pista, desde [put] y durante [long] en el resultado. */
    class Cut(val asset: AVURLAsset, val track: AVAssetTrack, val from: Long, val to: Long, val put: Long, val long: Long)

    companion object {
        /** Menos de una centésima no se oye, y puede no llegar ni a una muestra. */
        private const val SHORT = VideoTime.SECOND / 100
        private fun zero(v: AVAssetTrack) = v.timeRange.useContents { CMTimeMake(start.value, start.timescale) }.let(::ticks)
        /** Puede empezar más tarde o acabar antes que la imagen. Null si ahí no hay sonido. */
        fun cut(a: AVURLAsset, p: VideoPlan.Part): Cut? {
            val zero = zero(a.first(AVMediaTypeVideo) ?: return null); val s = a.first(AVMediaTypeAudio) ?: return null
            val (b, e) = s.timeRange.useContents { ticks(CMTimeMake(start.value, start.timescale)) to ticks(CMTimeMake(duration.value, duration.timescale)) }.let { (b, d) -> b to b + d }
            val from = maxOf(zero + p.from, b); val to = minOf(zero + p.to, e); if (to - from < SHORT) return null
            val k = p.length.toDouble() / (p.to - p.from); val long = ((to - from) * k).toLong(); return if (long < SHORT) null else Cut(a, s, from, to, p.start + ((from - zero - p.from) * k).toLong(), long)
        }
        /** Muestras por segundo, canales y formato de un sonido. */
        private fun kind(t: AVAssetTrack): String {
            val d = CFBridgingRetain(t.formatDescriptions.firstOrNull()) ?: return ""
            return try { CMAudioFormatDescriptionGetStreamBasicDescription(d.reinterpret())?.pointed?.let { "${it.mSampleRate} ${it.mChannelsPerFrame} ${it.mFormatID}" } ?: "" } finally { CFRelease(d) }
        }
        /** Null si algún vídeo o la música no se pueden leer. [aside]: solo al exportar, el sonido ya preparado de lo que va a otra velocidad, por su puesto (los de encima, detrás de los trozos); el que falte va callado. */
        fun of(plan: VideoPlan, dir: String, aside: Map<Int, String>? = null): Built? {
            val movie = AVMutableComposition.composition(); val assets = mutableMapOf<String, AVURLAsset>(); val spots = mutableListOf<Spot>()
            fun put(p: VideoPlan.Part, v: AVAssetTrack, into: AVMutableCompositionTrack): Spot? {
                val at = time(p.start); if (!into.insertTimeRange(CMTimeRangeMake(time(zero(v) + p.from), time(p.to - p.from)), ofTrack = v, atTime = at, error = null)) return null
                if (p.to - p.from != p.length) into.scaleTimeRange(CMTimeRangeMake(at, time(p.to - p.from)), toDuration = time(p.length))
                val (turn, w, h) = upright(v); val (wide, tall) = v.naturalSize.useContents { width to height }; return Spot(into, turn, w, h, wide, tall)
            }
            /** El sonido del puesto [i], en la primera pista de [voices] que esté libre; un archivo sin sonido en medio no corre el de los demás. Falso si no se puede leer. */
            fun hear(i: Int, p: VideoPlan.Part, a: AVURLAsset, voices: MutableList<Voice>): Boolean {
                val c = cut(a, p) ?: return true; val own = if (aside != null && p.sped) asset(aside[i] ?: return true) else null; val made = own?.let { it.first(AVMediaTypeAudio) ?: return false }
                val kind = kind(made ?: c.track); val v = voices.firstOrNull { it.end <= p.start && it.kind == kind } ?: Voice(movie.addMutableTrackWithMediaType(AVMediaTypeAudio, kCMPersistentTrackID_Invalid) ?: return false, kind).also { voices += it }; val track = v.track
                if (!track.insertTimeRange(if (made != null) CMTimeRangeMake(time(0), time(c.long)) else CMTimeRangeMake(time(c.from), time(c.to - c.from)), ofTrack = made ?: c.track, atTime = time(c.put), error = null)) return false
                if (made == null && p.sped) track.scaleTimeRange(CMTimeRangeMake(time(c.put), time(c.to - c.from)), toDuration = time(c.long))
                v.end = p.start + p.length; v.heard += i; return true
            }
            /** Una pista de [floors] libre en [p] y del mismo tipo que [v], o una nueva: en una pista solo se añade detrás de lo que ya tiene. */
            fun room(floors: MutableList<Floor>, p: VideoPlan.Part, v: AVAssetTrack): AVMutableCompositionTrack? {
                val f = floors.firstOrNull { it.end <= p.start && it.probe.mutableTrackCompatibleWithTrack(v) != null } ?: run {
                    val probe = AVMutableComposition.composition(); probe.addMutableTrackWithMediaType(AVMediaTypeVideo, kCMPersistentTrackID_Invalid)?.insertTimeRange(v.timeRange, ofTrack = v, atTime = time(0), error = null)
                    Floor(movie.addMutableTrackWithMediaType(AVMediaTypeVideo, kCMPersistentTrackID_Invalid) ?: return null, probe).also { floors += it } }
                f.end = p.start + p.length; return f.track
            }
            // Con transiciones, un trozo empieza antes de que acabe el anterior: van en pistas distintas, y su sonido también.
            val under = mutableListOf<Floor>(); val voices = mutableListOf<Voice>()
            plan.parts.forEachIndexed { i, p ->
                val a = assets.getOrPut(p.file) { asset("$dir/${p.file}") }; val v = a.first(AVMediaTypeVideo) ?: return null
                spots += put(p, v, room(under, p, v) ?: return null) ?: return null; if (!hear(i, p, a, voices)) return null
            }
            // Por orden de entrada. Los que coinciden van en pistas distintas.
            val floors = mutableListOf<Floor>(); val more = mutableListOf<Voice>(); val above = arrayOfNulls<Spot>(plan.tops.size)
            for ((n, t) in plan.tops.withIndex().sortedBy { it.value.part.start }) { val p = t.part; val a = assets.getOrPut(p.file) { asset("$dir/${p.file}") }; val v = a.first(AVMediaTypeVideo) ?: return null
                above[n] = put(p, v, room(floors, p, v) ?: return null) ?: return null; if (!hear(plan.parts.size + n, p, a, more)) return null
            }
            val added = mutableListOf<Pair<AVMutableCompositionTrack, MutableList<Int>>>()
            plan.heard.forEachIndexed { n, h ->
                // Lo que sigue a otro donde se dividió va en su misma pista: así el ecualizador no vuelve a empezar en el corte.
                val first = h.laps.firstOrNull(); val past = added.firstOrNull { (_, on) -> val q = plan.heard[on.last()]; val end = q.laps.lastOrNull(); first != null && end != null && q.file == h.file && q.start + q.length == h.start && end.at + end.length == first.at && end.from + end.length == first.from }
                val s = asset("$dir/${h.file}").first(AVMediaTypeAudio) ?: return null; val track = past?.first ?: movie.addMutableTrackWithMediaType(AVMediaTypeAudio, kCMPersistentTrackID_Invalid) ?: return null
                val zero = s.timeRange.useContents { CMTimeMake(start.value, start.timescale) }.let(::ticks)
                for (l in h.laps) if (!track.insertTimeRange(CMTimeRangeMake(time(zero + l.from), time(l.length)), ofTrack = s, atTime = time(l.at), error = null)) return null
                if (past != null) past.second += n else added += track to mutableListOf(n)
            }
            return Built(movie, spots, added, above.map { it ?: return null }, (voices + more).map { it.track to it.heard })
        }
    }
}

/** Se escribe en un hilo y se lee en otro. */
private class Flag { @Volatile var on = false }
private enum class Step { MOVED, WAIT, READ, WRITE }

/** Un lector con una sola salida, y la pista del archivo a la que va. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class Lane(private val writer: AVAssetWriter, val reader: AVAssetReader, private val from: AVAssetReaderOutput, private val into: AVAssetWriterInput, sound: Boolean) {
    /** El sonido se pide en otro hilo: si iOS no contesta, quien exporta sigue pudiendo cancelar o rendirse. */
    private val queue = if (sound) dispatch_queue_create("allthis.sonido", null) else null
    private val came = dispatch_semaphore_create(0); private var asked = false
    @Volatile private var got: CMSampleBufferRef? = null
    /** La muestra siguiente, o nada si ya no hay; falso si aún no ha llegado. */
    private fun next(each: (CMSampleBufferRef?) -> Unit): Boolean {
        if (queue == null) { each(from.copyNextSampleBuffer()); return true }
        if (!asked) { asked = true; dispatch_async(queue) { autoreleasepool { got = from.copyNextSampleBuffer() }; dispatch_semaphore_signal(came) } }
        if (dispatch_semaphore_wait(came, dispatch_time(DISPATCH_TIME_NOW, 5 * NSEC_PER_MSEC.toLong())) != 0L) return false
        asked = false; val s = got; got = null; each(s); return true
    }
    /** Deja de leer. Si iOS sigue sin contestar, ese lector se abandona: cortarlo desde otro hilo mientras lee puede cerrar la app. Si contesta más tarde, su propio hilo suelta la muestra y lo cierra. */
    fun stop() {
        if (asked && dispatch_semaphore_wait(came, dispatch_time(DISPATCH_TIME_NOW, 2_000 * NSEC_PER_MSEC.toLong())) != 0L) { dispatch_async(queue) { shut() }; return }
        asked = false; shut()
    }
    private fun shut() {
        got?.let { CFRelease(it) }; got = null
        if (reader.status == AVAssetReaderStatusReading) reader.cancelReading()
    }

    var open = true; private set
    /** La hora de lo último entregado. */
    var at = 0L; private set
    /** Con el escritor parado, pedirle algo cerraría la app. */
    private val broken get() = writer.status != AVAssetWriterStatusWriting

    /** Pasa una muestra. READ y WRITE: ha fallado leer o escribir. */
    fun step(): Step {
        if (!open || broken || !into.readyForMoreMediaData) return if (open && broken) Step.WRITE else Step.WAIT
        var out = Step.WAIT
        // La muestra es nuestra y hay que soltarla ya: si espera al recolector, el lector se queda sin sitio y se para. Mientras se lee, el escritor puede haber fallado.
        autoreleasepool { next { s ->
            out = if (s == null) {
                // Nada puede ser el final o un error: lo dice el estado.
                if (reader.status != AVAssetReaderStatusCompleted) Step.READ else if (broken) Step.WRITE
                // Sin decir que esta pista ha acabado, la otra se quedaría esperándola.
                else { into.markAsFinished(); open = false; Step.MOVED }
            } else try {
                if (broken) Step.WRITE else if (CMSampleBufferGetNumSamples(s) == 0L) Step.MOVED else if (!into.appendSampleBuffer(s)) Step.WRITE
                else { val t = CMSampleBufferGetPresentationTimeStamp(s); if (known(t)) at = maxOf(at, ticks(t)); Step.MOVED }
            } finally { CFRelease(s) }
        } }
        return out
    }

    companion object {
        /** Un lector para cada pista: así ninguna puede esperar a la otra. */
        fun of(writer: AVAssetWriter, movie: AVAsset, from: AVAssetReaderOutput, into: AVAssetWriterInput, long: Long, sound: Boolean): Pair<Lane?, String?> = memScoped {
            into.setExpectsMediaDataInRealTime(false); if (!writer.canAddInput(into)) return@memScoped null to CANNOT
            val e = alloc<ObjCObjectVar<NSError?>>(); val r = AVAssetReader.assetReaderWithAsset(movie, error = e.ptr) ?: return@memScoped null to why(e.value, false)
            from.setAlwaysCopiesSampleData(false); if (!r.canAddOutput(from)) return@memScoped null to "Este iPhone no puede leer ese montaje."
            r.addOutput(from); r.setTimeRange(CMTimeRangeMake(time(0), time(long))); writer.addInput(into)
            Lane(writer, r, from, into, sound) to null
        }
    }
}

private const val CANNOT = "Este iPhone no puede crear el vídeo con esos ajustes."

/** Los píxeles que se piden: los del pintor propio si hay color, y si no, los que gasta el codificador, que ocupan menos. La clave es de CoreFoundation y hay que pasarla. */
@OptIn(ExperimentalForeignApi::class)
private fun pixels(painted: Boolean): Map<Any?, Any?> = mapOf(CFBridgingRelease(CFRetain(kCVPixelBufferPixelFormatTypeKey)) to (if (painted) kCVPixelFormatType_32BGRA else kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange).toInt())

private const val HERTZ = 48_000
private const val CHANNELS = 2

/** El sonido ya mezclado, en estéreo y sin comprimir. */
private fun raw(): Map<Any?, Any?> = mapOf(AVFormatIDKey to kAudioFormatLinearPCM.toInt(), AVSampleRateKey to HERTZ, AVNumberOfChannelsKey to CHANNELS, AVLinearPCMBitDepthKey to 16, AVLinearPCMIsFloatKey to false, AVLinearPCMIsBigEndianKey to false, AVLinearPCMIsNonInterleaved to false)
private fun tone(): Map<Any?, Any?> = mapOf(AVFormatIDKey to kAudioFormatMPEG4AAC.toInt(), AVSampleRateKey to HERTZ, AVNumberOfChannelsKey to CHANNELS, AVEncoderBitRateKey to VideoSizes.SOUND)

/** HEVC con color normal (Rec. 709). Los bits por segundo son la media que se pide, no un límite. */
private fun picture(plan: VideoPlan, bits: Int): Map<Any?, Any?> = mapOf(
    AVVideoCodecKey to AVVideoCodecTypeHEVC, AVVideoWidthKey to plan.width, AVVideoHeightKey to plan.height,
    AVVideoColorPropertiesKey to mapOf<Any?, Any?>(AVVideoColorPrimariesKey to AVVideoColorPrimaries_ITU_R_709_2, AVVideoTransferFunctionKey to AVVideoTransferFunction_ITU_R_709_2, AVVideoYCbCrMatrixKey to AVVideoYCbCrMatrix_ITU_R_709_2),
    AVVideoCompressionPropertiesKey to mapOf<Any?, Any?>(AVVideoAverageBitRateKey to bits, AVVideoExpectedSourceFrameRateKey to (VideoTime.SECOND.toDouble() / plan.frame).roundToInt()),
)

/** El error, con los que lleva dentro. */
private fun chain(e: NSError?) = generateSequence(e) { it.userInfo[NSUnderlyingErrorKey] as? NSError }.take(5).toList()
/** No queda sitio. */
private fun full(e: NSError?) = chain(e).any { it.domain == AVFoundationErrorDomain && it.code == AVErrorDiskFull || it.code == NSFileWriteOutOfSpaceError && it.domain == platform.Foundation.NSCocoaErrorDomain || it.domain == NSPOSIXErrorDomain && it.code == ENOSPC.toLong() }

/** Por qué ha fallado. [left]: se ha salido de AllThis mientras tanto. */
private fun why(e: NSError?, left: Boolean): String {
    val all = chain(e)
    fun av(vararg c: Long) = all.any { it.domain == AVFoundationErrorDomain && it.code in c }
    return when {
        full(e) -> "No queda espacio en el iPhone para el vídeo."
        av(AVErrorOutOfMemory) -> "No hay memoria suficiente para ese tamaño. Prueba con uno menor."
        av(AVErrorEncoderNotFound, AVErrorEncoderTemporarilyUnavailable, AVErrorUnsupportedOutputSettings) -> "Este iPhone no puede crear ahora un vídeo de ese tamaño. Prueba con uno menor."
        av(AVErrorDecodeFailed, AVErrorDecoderNotFound, AVErrorDecoderTemporarilyUnavailable) -> "El iPhone no ha podido leer uno de los vídeos."
        left || av(AVErrorOperationInterrupted, AVErrorMediaServicesWereReset) -> "La exportación se ha cortado. Puede ser por salir de AllThis: déjala abierta mientras exporta."
        else -> "El iPhone no ha podido terminar la exportación. Deja AllThis abierta mientras exporta."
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

    private const val UNLIFTED = "No se ha podido sacar el sonido de ese vídeo."
    /** Igual que al exportar, pero solo el sonido: leer lo ya compuesto y escribirlo en AAC. Empieza siempre en el primer instante que suena, sin silencio delante. */
    actual fun lift(path: String, from: Long, to: Long, long: Long, out: String, go: () -> Boolean): Pair<Long?, String?> = autoreleasepool {
        val a = asset(path); if (a.hasProtectedContent()) return@autoreleasepool null to "Ese vídeo está protegido y no se puede usar."
        val c = Built.cut(a, VideoPlan.Part(path.substringAfterLast('/'), 0, long, from, to, 0f, 0f, 1f, 1f, 1f)) ?: return@autoreleasepool null to "En esa parte el vídeo no tiene sonido."
        val fm = NSFileManager.defaultManager; fm.createDirectoryAtPath(out.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null); fm.removeItemAtPath(out, error = null)
        val wav = "$out.wav"; val lanes = mutableListOf<Lane>(); var made: AVAssetWriter? = null
        try {
            val sped = c.to - c.from != c.long
            if (sped && !VideoStretch.make(a, c.track, c.from, c.to, c.long, wav, go) { }) return@autoreleasepool null to UNLIFTED
            val own = if (sped) asset(wav).first(AVMediaTypeAudio) ?: return@autoreleasepool null to UNLIFTED else c.track
            val movie = AVMutableComposition.composition(); val track = movie.addMutableTrackWithMediaType(AVMediaTypeAudio, kCMPersistentTrackID_Invalid)
            if (track == null || !track.insertTimeRange(CMTimeRangeMake(time(if (sped) 0 else c.from), time(c.long)), ofTrack = own, atTime = time(0), error = null)) return@autoreleasepool null to UNLIFTED
            val writer = AVAssetWriter.assetWriterWithURL(NSURL.fileURLWithPath(out), fileType = AVFileTypeAppleM4A, error = null) ?: return@autoreleasepool null to UNLIFTED; made = writer
            fun no(e: NSError?) = null to if (full(e)) "No queda espacio en el iPhone para el sonido." else UNLIFTED
            if (!writer.canApplyOutputSettings(tone(), forMediaType = AVMediaTypeAudio)) return@autoreleasepool null to UNLIFTED
            val (lane, _) = Lane.of(writer, movie, AVAssetReaderAudioMixOutput.assetReaderAudioMixOutputWithAudioTracks(listOf(track), audioSettings = raw()), AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeAudio, outputSettings = tone()), c.long, true)
            if (lane == null) return@autoreleasepool null to UNLIFTED; lanes += lane
            if (!writer.startWriting()) return@autoreleasepool no(writer.error)
            writer.startSessionAtSourceTime(time(0)); if (!lane.reader.startReading()) return@autoreleasepool no(lane.reader.error)
            var idle = 0
            while (lane.open) {
                if (!go()) return@autoreleasepool null to null
                when (lane.step()) { Step.MOVED -> idle = 0; Step.WAIT -> { if (++idle > STUCK) return@autoreleasepool null to UNLIFTED; usleep(5_000u) }; Step.READ -> return@autoreleasepool no(lane.reader.error); Step.WRITE -> return@autoreleasepool no(writer.error) }
            }
            if (writer.status != AVAssetWriterStatusWriting) return@autoreleasepool no(writer.error)
            writer.endSessionAtSourceTime(time(c.long)); val done = Flag(); writer.finishWritingWithCompletionHandler { done.on = true }
            while (!done.on) { if (!go()) return@autoreleasepool null to null; usleep(20_000u) }
            if (writer.status != AVAssetWriterStatusCompleted) no(writer.error) else c.put to null
        } finally {
            lanes.forEach { it.stop() }
            made?.let { if (it.status == AVAssetWriterStatusWriting) it.cancelWriting() }; fm.removeItemAtPath(wav, error = null)
        }
    }

    actual fun levels(path: String, step: Long): List<Float>? = autoreleasepool {
        val f = runCatching { AVAudioFile(forReading = NSURL.fileURLWithPath(path), error = null) }.getOrNull() ?: return@autoreleasepool null
        val form = f.processingFormat; val each = form.sampleRate * step / VideoTime.SECOND; val ch = form.channelCount.toInt(); if (ch < 1) return@autoreleasepool null
        val b = AVAudioPCMBuffer(pCMFormat = form, frameCapacity = (each.toInt() + 2).toUInt()); val out = mutableListOf<Float>(); var at = 0L; var more = each >= 1
        while (more && at < f.length) {
            // Hasta dónde llega cada medida se cuenta desde el principio: con 22 050 muestras por segundo no salen enteras, y redondeando cada una se iría corriendo.
            val end = minOf(((out.size + 1) * each).toLong(), f.length); var sum = 0.0; val first = at
            while (at < end) {
                if (!f.readIntoBuffer(b, frameCount = (end - at).toUInt(), error = null)) { more = false; break }; val got = b.frameLength.toInt(); if (got == 0) { more = false; break }; val data = b.floatChannelData ?: return@autoreleasepool null
                for (c in 0 until ch) { val p = data[c] ?: continue; for (i in 0 until got) { val v = p[i * b.stride.toInt()].toDouble(); sum += v * v } }; at += got
            }
            if (at > first) out += (10 * log10((sum / ((at - first).toDouble() * ch)).coerceAtLeast(1e-10))).toFloat()
        }
        out.ifEmpty { null }
    }

    /** [c] con los colores de la pantalla (sRGB): iOS da el fotograma en los del vídeo, y quien lea sus puntos no tiene por qué pasarlos. Hay que soltarla. */
    private fun screen(c: CGImageRef): CGImageRef? { val w = CGImageGetWidth(c); val h = CGImageGetHeight(c); val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB); val to = CGBitmapContextCreate(null, w, h, 8u, 0u, space, CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value); CGColorSpaceRelease(space)
        if (to == null) return null; CGContextDrawImage(to, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), c); return CGBitmapContextCreateImage(to).also { CGContextRelease(to) } }
    actual fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) = grab(path, times, side, NEAR, go, each)
    actual fun frameAt(path: String, t: Long, side: Int, go: () -> Boolean): ByteArray? { var b: ByteArray? = null; grab(path, listOf(t), side, 0, go) { _, x -> b = x }; return b }
    private fun grab(path: String, times: List<Long>, side: Int, near: Long, go: () -> Boolean, each: (Long, ByteArray) -> Unit) = autoreleasepool {
        val a = asset(path); val zero = a.first(AVMediaTypeVideo)?.timeRange?.useContents { CMTimeMake(start.value, start.timescale) }?.let(::ticks) ?: return@autoreleasepool
        val g = AVAssetImageGenerator.assetImageGeneratorWithAsset(a).apply { setAppliesPreferredTrackTransform(true); setMaximumSize(CGSizeMake(side.toDouble(), side.toDouble())); setRequestedTimeToleranceBefore(time(near)); setRequestedTimeToleranceAfter(time(near)) }
        for (t in times) { if (!go()) return@autoreleasepool; autoreleasepool { val c = g.copyCGImageAtTime(time(zero + t), actualTime = null, error = null); if (c != null) { val q = screen(c); UIImageJPEGRepresentation(UIImage.imageWithCGImage(q ?: c), 0.7)?.let { each(t, it.toByteArray()) }; CGImageRelease(q); CGImageRelease(c) } } }
    }

    /** Vueltas de 5 ms sin avanzar antes de rendirse: un minuto, o dos si lo que no llega es el sonido. */
    private const val STUCK = 12_000

    /** Se lee el montaje ya compuesto y se escribe con el peso pedido: AVAssetExportSession no deja elegirlo. */
    actual fun blank(path: String, long: Long, go: () -> Boolean): String? = blankVideo(path, long, go) { e -> why(e, false) }

    actual fun export(plan: VideoPlan, dir: String, out: String, bits: Int, draw: VideoDraw?, go: () -> Boolean, progress: (Float) -> Unit): String? = autoreleasepool {
        // Antes que sacarlo sin su color, no se exporta.
        val over = plan.over.isNotEmpty(); if (over && draw == null) return@autoreleasepool VideoInk.NONE
        val painted = over || plan.dressed; if (!paints && painted) return@autoreleasepool "En este iPhone no se puede poner el color al vídeo ni nada encima."
        val aside = mutableMapOf<Int, String>()
        val left = Flag(); val owner = Any(); val center = NSNotificationCenter.defaultCenter; val watch = center.addObserverForName(UIApplicationDidEnterBackgroundNotification, `object` = null, queue = null) { left.on = true }
        // Con la pantalla apagada iOS corta la exportación, también mientras se prepara el sonido.
        dispatch_async(dispatch_get_main_queue()) { Awake.hold(owner) }
        try { write(plan, dir, out, bits, painted, draw, aside, left, go, progress) } finally {
            aside.values.forEach { NSFileManager.defaultManager.removeItemAtPath(it, error = null) }
            center.removeObserver(watch); dispatch_async(dispatch_get_main_queue()) { Awake.drop(owner) }
        }
    }

    @OptIn(NativeRuntimeApi::class)
    private fun write(plan: VideoPlan, dir: String, out: String, bits: Int, painted: Boolean, draw: VideoDraw?, aside: MutableMap<Int, String>, left: Flag, go: () -> Boolean, progress: (Float) -> Unit): String? = autoreleasepool {
        val fm = NSFileManager.defaultManager; fm.createDirectoryAtPath(out.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null); fm.removeItemAtPath(out, error = null)
        val cuts = (plan.parts + plan.tops.map { it.part }).mapIndexedNotNull { i, p -> if (!p.sped || p.volume <= 0f) null else Built.cut(asset("$dir/${p.file}"), p)?.let { i to it } }
        // Preparar ese sonido es una décima parte de la barra.
        val ready = if (cuts.isEmpty()) 0f else 0.1f
        cuts.forEachIndexed { n, (i, c) -> val file = "${out.substringBeforeLast('/')}/sonido-$i.wav"; aside[i] = file
            if (!VideoStretch.make(c.asset, c.track, c.from, c.to, c.long, file, go) { progress(ready * (n + it) / cuts.size) }) return@autoreleasepool if (!go()) PhotoExport.CANCELLED else if (left.on) why(null, true) else "No se ha podido preparar el sonido de un trozo a otra velocidad. Puede que falte espacio en el iPhone o que el trozo sea demasiado largo." }
        val b = Built.of(plan, dir, aside) ?: return@autoreleasepool "No se puede leer uno de los vídeos o la música."
        val (made, bad) = memScoped { val e = alloc<ObjCObjectVar<NSError?>>(); val w = AVAssetWriter.assetWriterWithURL(NSURL.fileURLWithPath(out), fileType = AVFileTypeMPEG4, error = e.ptr); w to e.value }
        val writer = made ?: return@autoreleasepool why(bad, false)
        // En una web se empieza a ver sin descargarlo entero.
        writer.setShouldOptimizeForNetworkUse(true)
        // Se pregunta antes: unos ajustes que no valen cerrarían la app.
        val look = picture(plan, bits); val loud = b.movie.tracksWithMediaType(AVMediaTypeAudio)
        if (!writer.canApplyOutputSettings(look, forMediaType = AVMediaTypeVideo) || loud.isNotEmpty() && !writer.canApplyOutputSettings(tone(), forMediaType = AVMediaTypeAudio)) return@autoreleasepool CANNOT
        val lanes = mutableListOf<Lane>()
        fun add(from: AVAssetReaderOutput, into: AVAssetWriterInput, sound: Boolean = false): String? { val (l, no) = Lane.of(writer, b.movie, from, into, plan.duration, sound); if (l != null) lanes += l; return no }
        // Con la escala del montaje, 29,97 y 23,976 salen exactos.
        add(AVAssetReaderVideoCompositionOutput.assetReaderVideoCompositionOutputWithVideoTracks(b.movie.tracksWithMediaType(AVMediaTypeVideo), videoSettings = pixels(painted)).apply { setVideoComposition(b.look(plan, draw = draw)) },
            AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeVideo, outputSettings = look).apply { setMediaTimeScale(SCALE) })?.let { return@autoreleasepool it }
        // Sin sonido no hay pista: pedir una mezcla vacía no vale.
        if (loud.isNotEmpty()) add(AVAssetReaderAudioMixOutput.assetReaderAudioMixOutputWithAudioTracks(loud, audioSettings = raw()).apply { b.mix(plan)?.let { setAudioMix(it) }; setAudioTimePitchAlgorithm(AVAudioTimePitchAlgorithmSpectral) },
            AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeAudio, outputSettings = tone()), sound = true)?.let { return@autoreleasepool it }
        try {
            if (!writer.startWriting()) return@autoreleasepool why(writer.error, left.on)
            writer.startSessionAtSourceTime(time(0))
            for (l in lanes) if (!l.reader.startReading()) return@autoreleasepool why(l.reader.error, left.on)
            fun deaf() = if (b.untoned) "Este iPhone no puede aplicar el ecualizador a ese sonido. Quítalo para exportar." else if (b.lost) "No se ha podido leer parte del sonido para aplicar el ecualizador. Prueba otra vez, o quítalo." else null
            // Mientras se espera no se lee, y sin leer no se pinta nada nuevo.
            val room = VideoRoom(VideoRoom.need(plan.width, plan.height), { LocalLlmBridge.memory?.availableBytes() ?: 0 }, { GC.collect() }) { usleep(100_000u); go() }
            var idle = 0
            // Un solo hilo reparte: avanza la que puede y no se espera a ninguna.
            while (lanes.any { it.open }) {
                if (!go()) return@autoreleasepool PhotoExport.CANCELLED
                if (!room.enough()) return@autoreleasepool VideoRoom.FULL
                deaf()?.let { return@autoreleasepool it }
                var moved = false
                for (l in lanes) when (l.step()) { Step.MOVED -> moved = true; Step.WAIT -> Unit; Step.READ -> return@autoreleasepool why(l.reader.error, left.on); Step.WRITE -> return@autoreleasepool why(writer.error, left.on) }
                if (moved) { idle = 0; progress((ready + (1 - ready) * lanes[0].at.toFloat() / plan.duration.coerceAtLeast(1)).coerceIn(0f, 0.99f)) }
                else { if (++idle > STUCK) return@autoreleasepool "La exportación se ha quedado parada. Prueba otra vez o con un tamaño menor."; usleep(5_000u) }
            }
            if (writer.status != AVAssetWriterStatusWriting) return@autoreleasepool why(writer.error, left.on)
            // Sin decir dónde acaba, acabaría donde empieza el último fotograma.
            writer.endSessionAtSourceTime(time(plan.duration))
            val done = Flag(); writer.finishWritingWithCompletionHandler { done.on = true }
            while (!done.on) { if (!go()) return@autoreleasepool PhotoExport.CANCELLED; usleep(20_000u) }
            if (writer.status != AVAssetWriterStatusCompleted) return@autoreleasepool why(writer.error, left.on)
            deaf()?.let { return@autoreleasepool it }
            progress(1f); null
        } finally {
            // Primero los lectores; el escritor borra lo que llevara.
            lanes.forEach { it.stop() }
            if (writer.status == AVAssetWriterStatusWriting) writer.cancelWriting()
        }
    }

    /** Las miniaturas no necesitan el fotograma exacto. */
    private const val NEAR = VideoTime.SECOND / 4
}

@OptIn(ExperimentalForeignApi::class)
internal class VideoPlayerIos(private val onTime: (Long) -> Unit, private val onEnd: () -> Unit, private val onError: (String) -> Unit) : VideoPlayer {
    val player = AVPlayer()
    private var token = 0; private var playing = false; private var gone = false
    private var wanted: Long? = null; private var seeking = false
    /** A dónde va ahora mismo: hasta que llega, el reproductor puede decir todavía el sitio de antes. */
    private var goal: Long? = null
    /**
     * Sin color dibuja el compositor de Apple. Si falla, la vez siguiente se prueba con el propio, y al revés: repetir lo mismo no sirve. En el
     * iPhone simulado de iOS 26.5, un vídeo que no hay que girar ni ajustar no se ha visto nunca con el de Apple (-19230 en 52172047365 y
     * 52183399716) y sí con el propio.
     */
    private var own = false
    /** Cuántas veces ha hecho falta preparar la vista otra vez. */
    internal var redone = 0
        private set
    /** Preparando otro montaje: lo que se pida mientras tanto se hace al terminar. */
    private var loading = false; private var start = false
    /** Lo que se está viendo, para cambiarle el aspecto sin prepararlo otra vez, y el aspecto pedido mientras se preparaba. */
    private var built: Built? = null; private var dress: VideoPlan? = null
    /** El aspecto puesto, por si hay que preparar la vista otra vez, y el último fallo. */
    private var worn: VideoPlan? = null; private val retry = VideoRetry(); private var trouble: String? = null
    private val watch = player.addPeriodicTimeObserverForInterval(time(VideoTime.SECOND / 30), queue = dispatch_get_main_queue()) { t ->
        if (gone || !playing) Unit
        // Una llamada u otra app lo han parado.
        else if (player.timeControlStatus == AVPlayerTimeControlStatusPaused) { playing = false; onEnd() }
        else if (!seeking && known(t)) { goal = null; onTime(ticks(t)) }
    }
    private var ends = emptyList<Any>()
    override val now: Long? get() = if (gone || loading || seeking || !playing) null else player.currentTime().takeIf { known(it) }?.let(::ticks)

    override fun load(plan: VideoPlan, dir: String, at: Long) {
        val me = ++token; pause(); loading = true; dress = null; built = null; seeking = false; goal = null; wanted = at; retry.reset(); trouble = null
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            val b = Built.of(plan, dir)
            dispatch_async(dispatch_get_main_queue()) main@{
                if (gone || me != token) return@main
                if (b == null) { loading = false; return@main onError("No se puede leer uno de los vídeos o la música.") }
                val shown = dress ?: plan; dress = null; built = b
                worn = shown; show(b, me)
            }
        }
    }

    private fun show(b: Built, me: Int) {
        val plan = worn ?: return
        val item = AVPlayerItem.playerItemWithAsset(b.movie).apply { setVideoComposition(b.look(plan, own)); b.mix(plan)?.let { setAudioMix(it) }; setAudioTimePitchAlgorithm(AVAudioTimePitchAlgorithmSpectral) }
        val c = NSNotificationCenter.defaultCenter; ends.forEach { c.removeObserver(it) }
        ends = listOf(
            c.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, `object` = item, queue = NSOperationQueue.mainQueue) { if (!gone && me == token) { playing = false; onEnd() } },
            // No es el final: iOS no ha podido dibujar y la vista se quedaría en blanco. El reproductor sigue diciendo que está listo.
            c.addObserverForName(AVPlayerItemFailedToPlayToEndTimeNotification, `object` = item, queue = NSOperationQueue.mainQueue) { n -> if (!gone && me == token) again(n?.userInfo?.get(AVPlayerItemFailedToPlayToEndTimeErrorKey) as? NSError ?: item.error) },
        )
        player.replaceCurrentItemWithPlayerItem(item); check(item, me, 0)
    }

    /** Prepara la vista otra vez donde estaba, o dice que no se puede. */
    private fun again(e: NSError?) {
        val b = built ?: return; val resume = playing || start; val at = wanted ?: goal ?: player.currentTime().takeIf { known(it) }?.let(::ticks) ?: 0
        // Lo pendiente del montaje anterior ya no cuenta.
        val me = ++token; redone++; pause(); seeking = false; goal = null; wanted = at; trouble = said(e) ?: "sin motivo"
        if (worn?.let { w -> !w.dressed } == true) own = !own
        val wait = retry.next(); TechLog.event("video", if (wait == null) "vista-no-lista" else "vista-otra-vez", trouble.orEmpty())
        if (wait == null) { loading = false; return onError("No se puede ver el montaje ahora.") }
        loading = true; start = resume; later(wait, b, me)
    }

    /** En segundo plano iOS no deja dibujar: se espera a volver, sin gastar intentos. */
    private fun later(ms: Long, b: Built, me: Int) {
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, ms * NSEC_PER_MSEC.toLong()), dispatch_get_main_queue()) {
            if (gone || me != token) Unit
            else if (UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateBackground) later(1000, b, me)
            else show(b, me)
        }
    }

    /** Hasta que está listo no se le puede pedir que vaya a ningún sitio: AVFoundation cerraría la app. Tampoco avisa si no puede, así que se mira. */
    private fun check(item: AVPlayerItem, me: Int, n: Int) {
        if (gone || me != token) return
        if (item.status == AVPlayerItemStatusReadyToPlay) { loading = false; go(); if (start) play(); return }
        if (item.status == AVPlayerItemStatusFailed) return again(item.error)
        if (n > 375) {
            loading = false; TechLog.event("video", "vista-no-lista", fault() ?: "sin respuesta")
            return onError("No se puede ver el montaje ahora.")
        }
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (40 * NSEC_PER_MSEC.toLong())), dispatch_get_main_queue()) { check(item, me, n + 1) }
    }

    /** Por qué no se puede ver, para el registro técnico: solo dominios y números, sin nombres de archivo. */
    internal fun fault(): String? = said(player.currentItem?.error) ?: trouble
    private fun said(error: NSError?): String? = error?.let { e ->
        val under = e.userInfo[NSUnderlyingErrorKey] as? NSError; "${e.domain} ${e.code}" + (under?.let { " / ${it.domain} ${it.code}" }.orEmpty())
    }

    override fun look(plan: VideoPlan) {
        val b = built; val item = player.currentItem; if (b == null || item == null) { dress = plan; return }
        worn = plan; retry.reset()
        item.setVideoComposition(b.look(plan, own)); item.setAudioMix(b.mix(plan))
    }

    override val untoned: Boolean get() = built?.untoned == true
    /** La mezcla que lleva puesta, hecha otra vez para leerla aparte: un ecualizador no se comparte entre dos que leen. Null si no lleva ninguno. */
    internal fun apart(): AVAudioMix? = worn?.takeIf { p -> (p.parts + p.tops.map { it.part }).any { it.tone != null } || p.heard.any { it.tone != null } }?.let { built?.mix(it) }
    /** Mientras se graba, la sesión de audio es de la grabadora: cambiarla la cortaría. */
    private var voice = false
    override fun record(on: Boolean, quiet: Boolean) { voice = on; player.muted = on && quiet }
    override fun play() { start = loading; if (loading) return; if (!voice) AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, error = null); playing = true; player.play() }
    override fun pause() { start = false; playing = false; player.pause() }

    /** Uno cada vez: mientras va a un sitio, solo se recuerda el último pedido (consejo de Apple, QA1820). */
    override fun seek(t: Long) { wanted = t; if (!seeking && !loading) go() }
    private fun go() {
        val t = wanted ?: return; if (player.currentItem?.status != AVPlayerItemStatusReadyToPlay) return
        wanted = null; goal = t; seeking = true; val me = token
        player.seekToTime(time(t), toleranceBefore = time(0), toleranceAfter = time(0)) { done -> dispatch_async(dispatch_get_main_queue()) { if (!gone && me == token) { seeking = false; if (done) goal = null; go() } } }
    }

    override fun release() { gone = true; player.pause(); player.removeTimeObserver(watch); ends.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }; ends = emptyList(); player.replaceCurrentItemWithPlayerItem(null); built = null }
}

internal actual fun keepAwake(who: Any, on: Boolean) = if (on) Awake.hold(who) else Awake.drop(who)

internal actual fun videoPlayer(onTime: (Long) -> Unit, onEnd: () -> Unit, onError: (String) -> Unit): VideoPlayer = VideoPlayerIos(onTime, onEnd, onError)
