package com.allthis.ios.data

import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGBitmapContextCreate
import platform.AVFoundation.AVAssetImageGenerator
import kotlinx.coroutines.runBlocking
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignFormat
import com.allthis.ios.ui.DesignMovieExport
import com.allthis.ios.ui.VideoLayerInk
import androidx.compose.ui.text.font.createFontFamilyResolver
import kotlinx.cinterop.*
import kotlinx.cinterop.ByteVar
import platform.AVFAudio.*
import platform.AVFoundation.*
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreFoundation.*
import platform.CoreMedia.*
import platform.CoreVideo.*
import platform.Foundation.*
import platform.darwin.*
import platform.posix.usleep
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Los casos de VideoCases.kt con AVFoundation: vídeos de varios trozos con sonido y música, en el montaje que lleva puesto el reproductor del editor y en el
 * archivo exportado. Solo entra en la app del iPhone simulado: la IPA no lo lleva. La llama VideoCheckView.swift y la mira VideoCutsTests.swift.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object VideoCutsCheck {
    private const val SCALE = VideoTime.SECOND.toInt()
    private val dir by lazy { NSTemporaryDirectory().trimEnd('/') + "/prueba-trozos" }
    private fun time(t: Long) = CMTimeMake(t, SCALE)
    private fun ticks(t: CValue<CMTime>): Long = CMTimeConvertScale(t, SCALE, kCMTimeRoundingMethod_RoundHalfAwayFromZero).useContents { value }
    private fun known(t: CValue<CMTime>) = t.useContents { flags and 1u != 0u && flags and 28u == 0u }
    private fun asset(file: String) = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath("$dir/$file"), options = mapOf<Any?, Any?>(AVURLAssetPreferPreciseDurationAndTimingKey to true))
    private fun AVAsset.track(type: String?) = tracksWithMediaType(type).firstOrNull() as? AVAssetTrack
    private fun onMain(what: () -> Unit) = dispatch_sync(dispatch_get_main_queue()) { what() }
    private fun said(e: NSError?) = e?.let { "${it.domain} ${it.code}" } ?: "sin motivo"

    private fun pcm(rate: Int, ch: Int): Map<Any?, Any?> = mapOf(AVFormatIDKey to kAudioFormatLinearPCM.toInt(), AVSampleRateKey to rate, AVNumberOfChannelsKey to ch, AVLinearPCMBitDepthKey to 16, AVLinearPCMIsFloatKey to false, AVLinearPCMIsBigEndianKey to false, AVLinearPCMIsNonInterleaved to false)
    private fun bgra(): Map<Any?, Any?> = mapOf(CFBridgingRelease(CFRetain(kCVPixelBufferPixelFormatTypeKey)) to kCVPixelFormatType_32BGRA.toInt())

    /** Un WAV de 16 bits con un tono. */
    private fun tone(file: String, hz: Int, seconds: Int, rate: Int, ch: Int, left: Boolean = false, from: Double = 0.0) {
        val n = seconds * rate; val size = n * ch * 2; val out = ByteArray(44 + size); var at = 0
        fun text(s: String) = s.forEach { out[at++] = it.code.toByte() }
        fun num(v: Int, bytes: Int) = repeat(bytes) { out[at++] = (v shr (8 * it)).toByte() }
        text("RIFF"); num(36 + size, 4); text("WAVEfmt "); num(16, 4); num(1, 2); num(ch, 2); num(rate, 4); num(rate * ch * 2, 4); num(ch * 2, 2); num(16, 2); text("data"); num(size, 4)
        for (i in 0 until n) { val v = if (i < from * rate) 0 else (CaseSound.LOUD * sin(2 * PI * hz * i / rate)).roundToInt(); for (k in 0 until ch) num(if (left && k > 0) 0 else v, 2) }
        check(AppDisk.writeBytes("$dir/$file", out)) { "no se puede escribir $file" }
    }

    private fun buffer(px: ByteArray): CVPixelBufferRef = memScoped {
        val out = alloc<CVPixelBufferRefVar>(); val how = CFBridgingRetain(mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCVPixelBufferIOSurfacePropertiesKey)) to emptyMap<Any?, Any?>()))
        val e = CVPixelBufferCreate(null, CaseFrame.W.convert(), CaseFrame.H.convert(), kCVPixelFormatType_32BGRA, how?.reinterpret(), out.ptr); CFRelease(how); check(e == 0) { "CVPixelBufferCreate $e" }
        val b = out.value!!; CVPixelBufferLockBaseAddress(b, 0u); val to = CVPixelBufferGetBaseAddress(b)!!.reinterpret<ByteVar>(); val line = CVPixelBufferGetBytesPerRow(b).toInt()
        px.usePinned { p -> for (y in 0 until CaseFrame.H) platform.posix.memcpy(to + y.toLong() * line, p.addressOf(y * CaseFrame.W * 4), (CaseFrame.W * 4).convert()) }
        CVPixelBufferUnlockBaseAddress(b, 0u); b
    }

    private class Phone(val say: (String) -> Unit) : VideoLab {
        private var n = 0

        override fun lift(l: VideoLift): Pair<VideoAudio, Long> { val file = "sacado-${n++}.m4a"; val (lead, no) = VideoEngine.lift("$dir/${l.file}", l.from, l.to, l.long, "$dir/$file") { true }; if (lead == null) error("$file: $no"); val (long, bad) = VideoEngine.sound("$dir/$file"); return VideoAudio(file, long ?: error("$file: $bad")) to lead }
        override fun levels(a: VideoAudio) = VideoEngine.levels("$dir/${a.file}", Ducking.STEP)
        override fun wav(file: String, hz: Int, seconds: Int, from: Double): VideoAudio { tone(file, hz, seconds, 48_000, 2, from = from); val (long, no) = VideoEngine.sound("$dir/$file"); return VideoAudio(file, long ?: error("$file: $no")) }

        /** Imagen en H.264 y, si suena, el tono sin comprimir: así el archivo de prueba no añade retrasos suyos. */
        override fun film(f: CaseFilm): VideoSource = film(f, CaseFrame.W, CaseFrame.H)
        /** iOS estira cada fotograma a [w] por [h]. */
        private fun film(f: CaseFilm, w: Int, h: Int): VideoSource = autoreleasepool {
            val path = "$dir/${f.file}"; NSFileManager.defaultManager.removeItemAtPath(path, error = null)
            val writer = AVAssetWriter.assetWriterWithURL(NSURL.fileURLWithPath(path), fileType = AVFileTypeQuickTimeMovie, error = null)!!
            val video = AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeVideo, outputSettings = mapOf<Any?, Any?>(AVVideoCodecKey to AVVideoCodecTypeH264, AVVideoWidthKey to w, AVVideoHeightKey to h) + if (f.tagged) mapOf<Any?, Any?>(AVVideoColorPropertiesKey to mapOf<Any?, Any?>(AVVideoColorPrimariesKey to AVVideoColorPrimaries_ITU_R_709_2, AVVideoTransferFunctionKey to AVVideoTransferFunction_ITU_R_709_2, AVVideoYCbCrMatrixKey to AVVideoYCbCrMatrix_ITU_R_709_2)) else emptyMap()).apply { setExpectsMediaDataInRealTime(false) }
            val feed = AVAssetWriterInputPixelBufferAdaptor.assetWriterInputPixelBufferAdaptorWithAssetWriterInput(video, sourcePixelBufferAttributes = null); writer.addInput(video)
            var reader: AVAssetReader? = null; var from: AVAssetReaderTrackOutput? = null; var sound: AVAssetWriterInput? = null
            if (f.hz != null) {
                val wav = f.file.substringBefore('.') + "-tono.wav"; tone(wav, f.hz, f.seconds, f.rate, f.ch, f.left); val a = asset(wav); val t = a.track(AVMediaTypeAudio) ?: error("$wav no se lee")
                from = AVAssetReaderTrackOutput.assetReaderTrackOutputWithTrack(t, outputSettings = pcm(f.rate, f.ch)); reader = AVAssetReader.assetReaderWithAsset(a, error = null)!!; reader.addOutput(from)
                val b = (f.from * VideoTime.SECOND).toLong(); reader.setTimeRange(CMTimeRangeMake(time(b), time((f.to * VideoTime.SECOND).toLong() - b)))
                sound = AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeAudio, outputSettings = pcm(f.rate, f.ch)).apply { setExpectsMediaDataInRealTime(false) }; check(writer.canAddInput(sound)) { "el grabador no admite el tono" }; writer.addInput(sound)
                check(reader.startReading()) { "$wav: ${said(reader.error)}" }
            }
            check(writer.startWriting()) { "no se crea ${f.file}: ${said(writer.error)}" }; writer.startSessionAtSourceTime(time(0)); val all = f.seconds * 30; var i = 0; var idle = 0; var open = sound != null
            // Añadir algo sin sitio cierra la app: cada pista avanza solo cuando puede.
            while (i < all || open) {
                check(writer.status == AVAssetWriterStatusWriting) { "${f.file}: ${said(writer.error)}" }; var moved = false
                if (i < all && video.readyForMoreMediaData) { val b = buffer(CaseFrame.paint(f.corners, i)); val ok = feed.appendPixelBuffer(b, withPresentationTime = CMTimeMake(i.toLong(), 30)); CVPixelBufferRelease(b); check(ok) { "${f.file}, fotograma $i: ${said(writer.error)}" }; if (++i == all) video.markAsFinished(); moved = true }
                if (open && sound!!.readyForMoreMediaData) { val s = from!!.copyNextSampleBuffer(); if (s == null) { check(reader!!.status == AVAssetReaderStatusCompleted) { "tono: ${said(reader.error)}" }; sound.markAsFinished(); open = false } else { val ok = sound.appendSampleBuffer(s); CFRelease(s); check(ok) { "${f.file}, tono: ${said(writer.error)}" } }; moved = true }
                if (moved) idle = 0 else { check(++idle < 12_000) { "el grabador se ha parado" }; usleep(5_000u) }
            }
            writer.endSessionAtSourceTime(CMTimeMake(all.toLong(), 30)); writer.finishWritingWithCompletionHandler { }
            var tries = 0; while (writer.status == AVAssetWriterStatusWriting && tries++ < 4000) usleep(5_000u); check(writer.status == AVAssetWriterStatusCompleted) { "${f.file} no se termina: ${said(writer.error)}" }
            asset(f.file).track(AVMediaTypeAudio)?.let { t -> if (f.from > 0) t.timeRange.useContents { say("DATO ${f.file}: iOS dice que su sonido empieza en ${start.value.toDouble() / start.timescale} s y dura ${duration.value.toDouble() / duration.timescale} s") } }
            val (src, no) = VideoEngine.info(path); src ?: error("${f.file}: $no")
        }

        /** Leer entero un montaje a otra velocidad pasa por el mezclador que se adelanta (52423345514); el reproductor va a la hora del reloj y no usa ese. */
        override val hearsSpeed get() = false
        override fun source(f: CaseFilm) = read(asset(f.file), null, null, null)
        override fun picked(f: CaseFilm, t: Long, x: Float, y: Float) = com.allthis.ios.ui.shoot("$dir/${f.file}", t) { true }.at(x, y)

        override fun still(f: CaseFilm, t: Long): Int { val m = VideoEngine.frameAt("$dir/${f.file}", t, CaseFrame.W) { true }?.decodeToImageBitmap()?.toPixelMap() ?: return -1
            return CaseFrame.of(t) { x, y -> m[(x * m.width).toInt(), (y * m.height).toInt()].let { c -> listOf(c.red, c.green, c.blue).map { (it * 255).roundToInt() } } }.number }
        override fun exportOver(plan: VideoPlan, page: DesignPage, said: CaptionSheet?): CaseTake { val (draw, no) = runBlocking { VideoLayerInk(createFontFamilyResolver()).ready("prueba", page, plan.width, plan.height, plan.shots.map { it.ids }.distinct(), said, plan.shots.map { it.moving }) }; return out(plan, draw ?: error("no se dibuja: $no")) }
        override fun photo(name: String, png: ByteArray) { val to = PhotoProjects.dir("prueba"); NSFileManager.defaultManager.createDirectoryAtPath(to, withIntermediateDirectories = true, attributes = null, error = null); check(AppDisk.writeBytes("$to/$name", png)) { "no se puede escribir $name" } }
        /** Solo datos: lo que ocupa exportar en 4K, sin nada encima y con dos vídeos 4K, una foto y una forma a la vez. Es la memoria del simulador: orienta, no dice si cabe en un iPhone. */
        fun heavy() = autoreleasepool {
            val w = 3840; val h = 2160; val s = VideoTime.SECOND; val l = listOf("RGBY", "RYBG", "RYGB").mapIndexed { i, c -> film(CaseFilm("grande-$i.mov", c, null, 1), w, h) }
            fun whole(i: Int) = VideoClip(i + 1, l[i].file, 0, l[i].duration)
            val under = VideoEdit(listOf(whole(0))); val base = PhotoLayers.page(w, h); photo("fondo-1-1.png", CasePng.of(CaseFrame.W, CaseFrame.H, CaseFrame.paint("YBGR", 77)))
            val shape = DesignItem(1, DesignKind.SHAPE, base.width / 2f, base.height / 2f, base.width.toFloat(), base.height.toFloat(), color = 0xFF406080, opacity = 0.5f); val pic = Designs.image(base, "fondo-1-1.png", CaseFrame.W, CaseFrame.H).copy(id = 2)
            val full = under.copy(tops = listOf(VideoTop(whole(1).copy(id = 1), 1, 0, 0.3f, 0.3f), VideoTop(whole(2).copy(id = 2), 1, 0, 0.7f, 0.7f, mix = TopMix.SCREEN, border = 0.05f, corner = 0.3f))).paged(base.copy(items = listOf(shape, pic)), 0).wholeLayer(1).wholeLayer(2)
            // Dos trozos que se cruzan durante casi todo el vídeo, para separar lo que cuesta la transición, lo que cuestan los efectos y las dos cosas a la vez.
            val pair = VideoEdit(listOf(whole(0), whole(1)))
            fun VideoEdit.worn() = copy(clips = clips.mapIndexed { i, c -> c.copy(fx = if (i == 0) VideoFx(FxKind.OLD, 1f, grain = 1f, vignette = 1f) else VideoFx(FxKind.DREAM, 1f)) })
            fun VideoEdit.crossed() = passed(1, VideoPass(PassKind.BLUR, s / 2))
            for ((name, e) in listOf("solo" to under, "con dos vídeos, una foto y una forma encima" to full, "de dos trozos" to pair, "de dos trozos con transición" to pair.crossed(), "de dos trozos con efectos" to pair.worn(), "de dos trozos con efectos y transición" to pair.worn().crossed())) {
                val plan = VideoPlan.of(e, l, exact = 2160)!!; val draw = e.layers?.let { x -> val (d, no) = runBlocking { VideoLayerInk(createFontFamilyResolver()).ready("prueba", x.page) }; d ?: error("$no") }
                val file = "$dir/grande.mp4"; val began = kotlin.time.TimeSource.Monotonic.markNow(); val (peak, from) = PhotoCheck.peak { VideoEngine.export(plan, dir, file, 40_000_000, draw, { true }) { }?.let { error("no se exporta: $it") } }; AppDisk.delete(file)
                say("DATO vídeo de ${plan.width} por ${plan.height} $name: memoria al exportar, de ${from / 1_000_000} a ${peak / 1_000_000} MB como mucho, en ${began.elapsedNow().inWholeMilliseconds} ms para ${plan.duration * 1000 / s} ms de vídeo") }
        }
        /** Con la memoria agotada a mitad (de mentira), se para, se dice y no queda un archivo a medias. Con ella de sobra, el mismo vídeo sale. Devuelve cuántos fallos hay. */
        fun short(): Int {
            val l = listOf(film(CaseFilm("justo.mov", "RGBY", null, 1))); val plan = VideoPlan.of(VideoEdit(listOf(VideoClip(1, l[0].file, 0, l[0].duration))), l)!!; val file = "$dir/justo.mp4"; val real = LocalLlmBridge.memory
            var far = 0f; var there = false
            fun out(left: () -> Long): String? { far = 0f; LocalLlmBridge.memory = object : MemoryProbe { override fun availableBytes() = left(); override fun physicalBytes() = 0L }
                return try { VideoEngine.export(plan, dir, file, 2_000_000, null, { true }) { far = it; if (it > 0.3f && AppDisk.exists(file)) there = true } } finally { LocalLlmBridge.memory = real } }
            var bad = 0; fun see(ok: Boolean, what: String) { say("${if (ok) "OK" else "FALLO"} memoria: $what"); if (!ok) bad++ }
            val no = out { if (far < 0.4f) 1_000_000_000L else 1_000_000L }; see(no == VideoRoom.FULL && far >= 0.4f && far < 1f, "sin sitio se para y se dice, al ${(far * 100).toInt()} % ($no)"); see(!AppDisk.exists(file), "no queda un archivo a medias")
            say("DATO memoria: antes de parar, el archivo ${if (there) "ya estaba en su sitio" else "todavía no estaba en su sitio"}")
            val yes = out { 1_000_000_000L }; see(yes == null && AppDisk.exists(file), "con sitio se exporta ($yes)"); AppDisk.delete(file); return bad
        }
        /** Solo datos: cómo enseña iOS, en los colores de la pantalla, un gris puesto encima de un vídeo. Tiene que salir como se eligió. */
        fun greys() = autoreleasepool {
            val f = VideoSource("a.mov", CaseFrame.W, CaseFrame.H, VideoTime.SECOND); val e = VideoEdit(listOf(VideoClip(1, "a.mov", 0, VideoTime.SECOND)))
            for (v in listOf(32, 64, 128, 192, 230)) { val c = 0xFF000000 or (v * 0x10101L); val base = PhotoLayers.page(CaseFrame.W, CaseFrame.H); val x = e.paged(base.copy(items = listOf(DesignItem(1, DesignKind.SHAPE, base.width / 2f, base.height / 2f, base.width.toFloat(), base.height.toFloat(), color = c))), 0).wholeLayer(1)
                val plan = VideoPlan.of(x, listOf(f))!!; val (draw, no) = runBlocking { VideoLayerInk(createFontFamilyResolver()).ready("prueba", x.layers!!.page) }; val file = "$dir/gris-$v.mp4"; VideoEngine.export(plan, dir, file, 2_000_000, draw ?: error("$no"), { true }) { }?.let { error(it) }
                val g = AVAssetImageGenerator.assetImageGeneratorWithAsset(asset("gris-$v.mp4")); val img = g.copyCGImageAtTime(time(VideoTime.SECOND / 2), actualTime = null, error = null) ?: error("sin imagen"); val px = ByteArray(4); val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB)
                px.usePinned { p -> val ctx = CGBitmapContextCreate(p.addressOf(0), 1u, 1u, 8u, 4u, space, CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value); CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, 1.0, 1.0), img); CGContextRelease(ctx) }; CGColorSpaceRelease(space); CGImageRelease(img); AppDisk.delete(file)
                say("DATO gris $v puesto encima: iOS lo enseña como ${px[0].toInt() and 255}, ${px[1].toInt() and 255}, ${px[2].toInt() and 255}; en el archivo se escribe ${VideoTone.table[v]}") }
        }
        /** Un diseño de varias páginas como vídeo, por el mismo camino que en la app. Devuelve cuántos fallos hay. */
        fun movie(): Int = autoreleasepool {
            val s = VideoTime.SECOND; var bad = 0; fun see(ok: Boolean, what: String) { say("${if (ok) "OK" else "FALLO"} diseño: $what"); if (!ok) bad++ }
            fun sheet(n: Int, back: Long?, time: Long, w: Int = 1080, h: Int = 1350) = DesignPage(w, h, back, pid = n, time = time)
            val red = 0xFFC82828L; val blue = 0xFF2828C8L; val made = DesignProjects.create("Prueba", listOf(sheet(0, red, s), sheet(1, null, s * 3 / 2, 1000, 500), sheet(2, blue, 2 * s), sheet(3, 0xFF000000, s)), 1).getOrThrow()
            try {
                AppDisk.writeBytes("$dir/foto-diseno.png", CasePng.of(CaseFrame.W, CaseFrame.H, CaseFrame.paint("YYYY", 0))); val img = DesignProjects.addImage(made.id, "$dir/foto-diseno.png").getOrThrow()
                val p = made.copy(history = made.history.photo(img, DesignSpot(null, null, 3)).first)
                fun make(q: DesignProject, short: Int): ExportResult = runBlocking { DesignMovieExport.make(q, DesignExportRequest(format = DesignFormat.VIDEO, short = short), createFontFamilyResolver(), { false }) { } }
                val t0 = kotlin.time.TimeSource.Monotonic.markNow(); val r = make(p, 720); say("DATO diseño: 5,5 s a 720p con corte seco, ${t0.elapsedNow().inWholeMilliseconds} ms"); see(r.error == null, "se exporta (${r.error})"); val path = r.path ?: return@autoreleasepool bad
                val a = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), options = mapOf<Any?, Any?>(AVURLAssetPreferPreciseDurationAndTimingKey to true)); val take = read(a, null, null, null); val f = take.frames
                see(r.width == 720 && r.height == 900 && VideoEngine.info(path).first?.let { it.width == 720 && it.height == 900 } == true, "mide ${r.width} por ${r.height}")
                see(abs(take.duration - s * 11 / 2) <= s / 30 && take.sound == null, "dura ${take.duration.toDouble() / s} s y no lleva sonido"); see(f.size == 165 && f.indices.all { abs(f[it].at - it * s / 30) <= 8 }, "${f.size} fotogramas, uno cada treintavo")
                // En qué fotograma empieza cada página.
                val starts = f.indices.filter { it == 0 || f[it].corners != f[it - 1].corners }; see(starts == listOf(0, 30, 75, 135), "las páginas cambian en $starts")
                fun near(i: Int, dot: Int, c: Long): Boolean { val v = f.getOrNull(i)?.dots?.get(dot) ?: return false; return listOf(16, 8, 0).all { d -> abs(((v shr d) and 255) - VideoTone.table[((c shr d) and 255).toInt()]) <= 6 } }
                val mid = 3 * CaseFrame.COLS + 3; for ((i, c, what) in listOf(Triple(0, red, "la primera"), Triple(29, red, "la primera, al final"), Triple(30, 0xFFFFFFFFL, "la transparente, en blanco"), Triple(74, 0xFFFFFFFFL, "la transparente, al final"), Triple(75, blue, "la tercera"), Triple(134, blue, "la tercera, al final"))) see(near(i, mid, c), "$what, fotograma $i: ${f.getOrNull(i)?.dots?.get(mid)?.toString(16)}")
                see(f.getOrNull(50)?.corners == "kkkk", "la de otra forma lleva negro alrededor: ${f.getOrNull(50)?.corners}"); see(f.getOrNull(150)?.let { !near(150, mid, 0xFF000000L) && it.corners == "kkkk" } == true, "la foto se ve en la cuarta: ${f.getOrNull(150)?.dots?.get(mid)?.toString(16)}"); PhotoExport.discard(path)
                // Con transiciones: cada fotograma, las dos páginas a la vez como dice su descripción; la de otra forma, con su negro alrededor.
                val l = listOf(sheet(0, red, s), sheet(1, null, s * 3 / 2, 1000, 500), sheet(2, blue, s * 3 / 2), sheet(3, red, s)).zip(listOf(null, PassKind.DISSOLVE, PassKind.PUSH, PassKind.CIRCLE)) { q, k -> q.copy(pass = k?.let { VideoPass(it, s / 2) }) }
                val t1 = kotlin.time.TimeSource.Monotonic.markNow(); val z = make(made.copy(history = DesignHistory(l, steps = listOf(DesignStep(l.map { it.pid })))), 720); say("DATO diseño: 3,5 s a 720p con transiciones, ${t1.elapsedNow().inWholeMilliseconds} ms"); see(z.error == null, "con transiciones se exporta (${z.error})")
                z.path?.let { out -> val g = read(AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(out), options = mapOf<Any?, Any?>(AVURLAssetPreferPreciseDurationAndTimingKey to true)), null, null, null).frames; see(g.size == 105 && DesignMovie.laps(l) == listOf(0L, s / 2, s / 2, s / 2), "con transiciones, ${g.size} fotogramas de 105")
                    fun ink(c: Long) = listOf(16, 8, 0).fold(0) { a, d -> (a shl 8) or VideoTone.table[((c shr d) and 255).toInt()] }
                    fun of(n: Int): (Float, Float) -> Int { val b = DesignMovie.box(l[n], 720, 900); return { u, v -> if (u * 720 >= b.x && u * 720 < b.x + b.w && v * 900 >= b.y && v * 900 < b.y + b.h) ink(l[n].background ?: 0xFFFFFFFFL) else 0 } }
                    val good = IntArray(4); val all = IntArray(4); var still = 0
                    for ((i, k) in g.withIndex()) { val t = i * s / 30; val n = DesignMovie.at(l, t); val step = DesignMovie.crossing(l, n, t, 0.8f); val want: (Float, Float) -> Int = if (step == null) of(n) else PassPaint(step, 0.8f, of(n - 1), of(n))::at
                        k.dots.forEachIndexed { d, c -> val (u, v) = CaseFrame.spot(d); val w = want(u.toFloat(), v.toFloat()); val ok = listOf(16, 8, 0).all { abs(((c shr it) and 255) - ((w shr it) and 255)) <= 12 }; if (step == null) { if (!ok) still++ } else { all[n]++; if (ok) good[n]++ } } }
                    see(still == 0, "entre una transición y otra, cada página quieta y entera ($still puntos mal)")
                    for (n in 1..3) see(all[n] == 15 * CaseFrame.COLS * CaseFrame.ROWS && good[n] >= all[n] * 95 / 100, "transición ${l[n].pass!!.kind.label}: coinciden ${good[n]} de ${all[n]} puntos"); PhotoExport.discard(out) }
            } finally { DesignProjects.delete(made.id) }
            bad
        }
        /** Una página de medio minuto a 1080p: la más larga que se puede pedir. En la primera parte, que tiene más tiempo. */
        fun long(): Int = autoreleasepool {
            val s = VideoTime.SECOND; var bad = 0; fun see(ok: Boolean, what: String) { say("${if (ok) "OK" else "FALLO"} diseño: $what"); if (!ok) bad++ }
            val p = DesignProjects.create("Larga", listOf(DesignPage(1080, 1920, 0xFFC82828L, pid = 0, time = DesignMovie.MOST), DesignPage(1080, 1920, 0xFF2828C8L, pid = 1, time = s)), 1).getOrThrow()
            try {
                // El negro de debajo se hace una vez: aparte, para saber lo que tarda cada cosa.
                val first = kotlin.time.TimeSource.Monotonic.markNow(); val no = DesignMovie.carrier { true }; say("DATO diseño: el vídeo negro, ${first.elapsedNow().inWholeMilliseconds} ms ($no)")
                val began = kotlin.time.TimeSource.Monotonic.markNow(); var big: ExportResult? = null; val (peak, from) = PhotoCheck.peak { big = runBlocking { DesignMovieExport.make(p, DesignExportRequest(format = DesignFormat.VIDEO, short = 1080), createFontFamilyResolver(), { false }) { } } }
                say("DATO diseño: 31 s a 1080p: memoria de ${from / 1_000_000} a ${peak / 1_000_000} MB, en ${began.elapsedNow().inWholeMilliseconds} ms; pesa ${big?.bytes} bytes")
                see(big?.error == null && big?.width == 1080, "una página de 30 s y otra de 1 s a 1080p (${big?.error})"); big?.path?.let { see(abs((VideoEngine.info(it).first?.duration ?: 0) - 31 * s) <= s / 30, "dura 31 s"); PhotoExport.discard(it) }
            } finally { DesignProjects.delete(p.id) }
            bad
        }
        override fun export(plan: VideoPlan): CaseTake = out(plan, null)
        private fun out(plan: VideoPlan, draw: VideoDraw?): CaseTake { val file = "salida-${n++}.mp4"; VideoEngine.export(plan, dir, "$dir/$file", 2_000_000, draw, { true }) { }?.let { error("no se exporta: $it") }; return read(asset(file), null, null, null).also { AppDisk.delete("$dir/$file") } }

        /** El montaje, la mezcla y el compositor que lleva puestos el reproductor del editor, leídos enteros. */
        override fun preview(plans: List<VideoPlan>): List<CaseTake> {
            var problem: String? = null; var p: VideoPlayerIos? = null; onMain { p = VideoPlayerIos({}, {}, { problem = it }).also { it.load(plans[0], dir, 0) } }; val player = p!!
            try {
                var first: AVPlayerItem? = null; var redone = 0
                return plans.mapIndexed { i, plan ->
                    if (i > 0) onMain { player.look(plan) }
                    var item: AVPlayerItem? = null; var w = 0; while (item == null && problem == null && w++ < 400) { onMain { item = player.player.currentItem?.takeIf { it.status == AVPlayerItemStatusReadyToPlay } }; if (item == null) usleep(50_000u) }
                    val ready = item ?: error("la vista previa no está lista: ${problem ?: "sin respuesta"}"); var now = 0; onMain { now = player.redone }
                    // Cambiar el aspecto no la prepara otra vez; recuperarse de un fallo de iOS, sí. Con «==»: Kotlin envuelve de nuevo cada objeto de iOS.
                    check(i == 0 || now != redone || ready == first) { "la vista previa se ha preparado otra vez sin motivo" }; first = ready; redone = now
                    var mix: AVAudioMix? = null; var look: AVVideoComposition? = null; onMain { mix = player.apart() ?: ready.audioMix; look = ready.videoComposition }
                    read(ready.asset, look, mix, ready.audioTimePitchAlgorithm)
                }
            } finally { onMain { if (player.redone > 0) say("DATO la vista previa se ha recuperado ${player.redone} veces de un fallo de iOS"); player.release() } }
        }

        /** Solo datos, no aprueba ni suspende: qué hace iOS con un volumen que baja a la mitad en el segundo 1, según lo que dure el salto o el hueco. */
        fun jumps() = autoreleasepool {
            tone("salto.wav", 1000, 2, 48_000, 2); val from = asset("salto.wav").track(AVMediaTypeAudio) ?: error("salto.wav no se lee"); val s = VideoTime.SECOND; val ms = s / 1000
            fun ramp(at: Long, to: Long, a: Float, b: Float) = VideoPlan.Ramp(at, to - at, a, b)
            val ways = listOf(0L, 1L, 5L, 20L, 50L, 100L).map { n -> "salto de $n ms" to listOfNotNull(ramp(0, s, 1f, 1f), if (n > 0) ramp(s, s + n * ms, 1f, 0.5f) else null, ramp(s + n * ms, 2 * s, 0.5f, 0.5f)) } +
                listOf(1L, 5L, 20L).map { n -> "hueco de $n ms" to listOf(ramp(0, s - n * ms, 1f, 1f), ramp(s, 2 * s, 0.5f, 0.5f)) }
            for ((name, l) in ways) {
                val movie = AVMutableComposition.composition(); val track = movie.addMutableTrackWithMediaType(AVMediaTypeAudio, kCMPersistentTrackID_Invalid) ?: error("no hay pista"); check(track.insertTimeRange(CMTimeRangeMake(time(0), time(2 * s)), ofTrack = from, atTime = time(0), error = null)) { "no se monta" }
                val how = AVMutableAudioMixInputParameters.audioMixInputParametersWithTrack(track); for (r in l) how.setVolumeRampFromStartVolume(r.a, toEndVolume = r.b, timeRange = CMTimeRangeMake(time(r.at), time(r.length)))
                val out = AVAssetReaderAudioMixOutput.assetReaderAudioMixOutputWithAudioTracks(listOf(track), audioSettings = pcm(48_000, 2)).apply { setAudioMix(AVMutableAudioMix.audioMix().apply { setInputParameters(listOf(how)) }) }
                val x = hear(movie, out, 2 * s); val at = listOf(-50, 5, 10, 20, 30, 50, 100, 200, 500, 900)
                val kept = memScoped { val a = alloc<FloatVar>(); val b = alloc<FloatVar>(); val r = alloc<CMTimeRange>(); listOf(2L, 500L).joinToString { t -> if (how.getVolumeRampForTime(time(s + t * ms), a.ptr, b.ptr, r.ptr)) "${a.value} a ${b.value} desde ${r.start.value * 1000 / r.start.timescale} ms durante ${r.duration.value * 1000 / r.duration.timescale} ms" else "nada" } }
                say("DATO $name, de 0 a -6 dB: " + at.joinToString { t -> "a $t ms ${(x.level(1000, s + t * ms, 0.01) * 10).roundToInt() / 10.0}" } + "; iOS guarda: $kept")
            }
        }

        /** Todos los fotogramas y todo el sonido. Con [look], compuesto como en la vista previa. */
        private fun read(a: AVAsset, look: AVVideoComposition?, mix: AVAudioMix?, pitch: String?): CaseTake = autoreleasepool {
            val long = ticks(a.duration); val frames = mutableListOf<CaseFrame>(); val v = a.tracksWithMediaType(AVMediaTypeVideo); val s = a.tracksWithMediaType(AVMediaTypeAudio)
            val seen: AVAssetReaderOutput = if (look != null) AVAssetReaderVideoCompositionOutput.assetReaderVideoCompositionOutputWithVideoTracks(v, videoSettings = bgra()).apply { setVideoComposition(look) } else AVAssetReaderTrackOutput.assetReaderTrackOutputWithTrack(v.first() as AVAssetTrack, outputSettings = bgra())
            drain(a, seen) { b, at -> val i = CMSampleBufferGetImageBuffer(b) ?: return@drain; frames += frame(i, at) }
            if (s.isEmpty()) return@autoreleasepool CaseTake(long, frames, null)
            val rate = 48_000
            val heard: AVAssetReaderOutput = if (look != null) AVAssetReaderAudioMixOutput.assetReaderAudioMixOutputWithAudioTracks(s, audioSettings = pcm(rate, 2)).apply { setAudioMix(mix); setAudioTimePitchAlgorithm(pitch) } else AVAssetReaderTrackOutput.assetReaderTrackOutputWithTrack(s.first() as AVAssetTrack, outputSettings = pcm(rate, 2))
            CaseTake(long, frames, hear(a, heard, long))
        }

        /** Todo lo que da [heard], en dos canales a 48.000 muestras por segundo. */
        private fun hear(a: AVAsset, heard: AVAssetReaderOutput, long: Long): CaseSound {
            val rate = 48_000; val px = ShortArray((long.toDouble() / VideoTime.SECOND * rate).roundToInt() * 2)
            drain(a, heard) { b, at ->
                val data = CMSampleBufferGetDataBuffer(b) ?: return@drain; val size = CMBlockBufferGetDataLength(data).toInt(); if (size == 0) return@drain; val raw = ByteArray(size); raw.usePinned { p -> check(CMBlockBufferCopyDataBytes(data, 0u, size.convert(), p.addressOf(0)) == 0) { "no se copia el sonido" } }
                // Cada muestra, a su hora: no se supone que empiece en 0 ni que no haya huecos.
                val from = (at.toDouble() / VideoTime.SECOND * rate).roundToInt() * 2; for (k in 0 until size / 2) { val i = from + k; if (i in px.indices) px[i] = ((raw[k * 2].toInt() and 255) or (raw[k * 2 + 1].toInt() shl 8)).toShort() }
            }
            return CaseSound(rate, 2, px)
        }

        private fun drain(a: AVAsset, from: AVAssetReaderOutput, each: (CMSampleBufferRef, Long) -> Unit) {
            val r = AVAssetReader.assetReaderWithAsset(a, error = null) ?: error("no hay lector"); check(r.canAddOutput(from)) { "el lector no admite esa salida" }; r.addOutput(from); check(r.startReading()) { "no se lee: ${said(r.error)}" }
            while (true) { val more = autoreleasepool { val s = from.copyNextSampleBuffer() ?: return@autoreleasepool false; try { val t = CMSampleBufferGetPresentationTimeStamp(s); if (known(t) && CMSampleBufferGetNumSamples(s) > 0) each(s, ticks(t)) } finally { CFRelease(s) }; true }; if (!more) break }
            check(r.status == AVAssetReaderStatusCompleted) { "se corta al leer: ${said(r.error)}" }
        }

        private fun frame(b: CVImageBufferRef, at: Long): CaseFrame {
            CVPixelBufferLockBaseAddress(b, kCVPixelBufferLock_ReadOnly)
            try {
                val w = CVPixelBufferGetWidth(b).toInt(); val h = CVPixelBufferGetHeight(b).toInt(); val line = CVPixelBufferGetBytesPerRow(b).toLong(); val p = CVPixelBufferGetBaseAddress(b)!!.reinterpret<ByteVar>()
                return CaseFrame.of(at) { x, y -> val i = (y * h).toLong() * line + (x * w).toLong() * 4; listOf(2, 1, 0).map { p[i + it].toInt() and 255 } }
            } finally { CVPixelBufferUnlockBaseAddress(b, kCVPixelBufferLock_ReadOnly) }
        }
    }

    /** Lo que va en la segunda parte: todo junto no cabe en el tiempo de una sola prueba. */
    private val late = setOf("transiciones", "efectos", "efecto y transición", "animaciones")
    /** Y en la tercera. */
    private const val WHOLE = "plantillas"
    /** Fuera del hilo principal. [part]: 1, montaje y sonido; 2, lo que se mueve y la memoria en 4K; 3, las plantillas de vídeo. Devuelve cuántos fallos hay. */
    fun run(part: Int, say: (String) -> Unit): Int {
        val fm = NSFileManager.defaultManager; fm.removeItemAtPath(dir, error = null); fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        // Lo que iOS dice que tarda el efecto, para poder juzgar los bordes medidos.
        say("DATO retraso del cambio de velocidad: " + listOf(0.25f, 0.5f, 2f, 4f).joinToString { r -> "$r: ${AVAudioUnitTimePitch().apply { rate = r }.AUAudioUnit.latency * 1000} ms" })
        if (part == 1) try { Phone(say).jumps() } catch (e: Throwable) { say("DATO los saltos de volumen no se han podido medir: ${e.message}") }
        return try { val lab = Phone(say); if (part == 3) VideoCases(lab, say).run { it == WHOLE } else if (part == 1) VideoCases(lab, say).run { it !in late && it != WHOLE } + lab.short() + try { lab.long() } catch (e: Throwable) { say("FALLO diseño: ${e.message}"); 1 } else (VideoCases(lab, say).run { it in late } + try { lab.movie() } catch (e: Throwable) { say("FALLO diseño: ${e.message}"); 1 }).also { try { lab.greys() } catch (e: Throwable) { say("DATO los grises no se han podido medir: ${e.message}") }; try { lab.heavy() } catch (e: Throwable) { say("DATO la memoria en 4K no se ha podido medir: ${e.message}") } } } finally { fm.removeItemAtPath(dir, error = null); fm.removeItemAtPath(PhotoProjects.dir("prueba"), error = null) }
    }
}
