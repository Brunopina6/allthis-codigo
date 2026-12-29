package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.AVFAudio.AVAudioQualityHigh
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetoothA2DP
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionPortBuiltInReceiver
import platform.AVFAudio.AVAudioSessionPortBuiltInSpeaker
import platform.AVFAudio.AVAudioSessionPortDescription
import platform.AVFAudio.currentRoute
import platform.AVFAudio.inputLatency
import platform.AVFAudio.AVEncoderAudioQualityKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.AVFAudio.outputVolume
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.kCGPDFCropBox
import platform.CoreGraphics.CGLineCap
import platform.CoreGraphics.CGLineJoin
import platform.CoreGraphics.CGPDFPageGetBoxRect
import platform.CoreGraphics.CGPDFPageGetRotationAngle
import platform.CoreGraphics.CGPDFPageGetDrawingTransform
import platform.CoreGraphics.CGContextDrawPDFPage
import platform.CoreGraphics.CGContextSaveGState
import platform.CoreGraphics.CGContextRestoreGState
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextConcatCTM
import platform.CoreGraphics.CGContextSetRGBStrokeColor
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGContextSetLineWidth
import platform.CoreGraphics.CGContextSetLineCap
import platform.CoreGraphics.CGContextSetLineJoin
import platform.CoreGraphics.CGContextFillEllipseInRect
import platform.CoreGraphics.CGContextMoveToPoint
import platform.CoreGraphics.CGContextAddQuadCurveToPoint
import platform.CoreGraphics.CGContextAddLineToPoint
import platform.CoreGraphics.CGContextStrokePath
import platform.Foundation.NSMutableData
import platform.Foundation.NSString
import platform.Foundation.create
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.drawAtPoint
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.writeToURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFPage
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFSpeechRecognizerAuthorizationStatus
import platform.Speech.SFSpeechURLRecognitionRequest
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.VisionKit.VNDocumentCameraScan
import platform.VisionKit.VNDocumentCameraViewController
import platform.VisionKit.VNDocumentCameraViewControllerDelegateProtocol
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object Device {
    private val fm get() = NSFileManager.defaultManager
    private fun docs(): String = (fm.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL).path!!
    private fun abs(path: String) = if (path.startsWith("/")) path else docs() + "/" + path
    private fun url(path: String): NSURL {
        val p = abs(path)
        val dir = p.substringBeforeLast('/')
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        return NSURL.fileURLWithPath(p)
    }
    private fun main(f: () -> Unit) = dispatch_async(dispatch_get_main_queue(), f)

    // ── Grabadora ──
    private var recorder: AVAudioRecorder? = null
    private var player: AVAudioPlayer? = null
    private var playerDelegate: PlayerDelegate? = null

    actual fun requestMic(onResult: (Boolean) -> Unit) {
        AVAudioSession.sharedInstance().requestRecordPermission { ok -> main { onResult(ok) } }
    }

    actual fun startRecording(path: String, listening: Boolean): Boolean {
        val s = AVAudioSession.sharedInstance()
        s.setCategory(AVAudioSessionCategoryPlayAndRecord, withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker or (if (listening) AVAudioSessionCategoryOptionAllowBluetoothA2DP else 0uL), error = null)
        s.setActive(true, error = null)
        val settings = mapOf<Any?, Any>(
            AVFormatIDKey to NSNumber(unsignedInt = kAudioFormatMPEG4AAC), AVSampleRateKey to NSNumber(double = 44100.0),
            AVNumberOfChannelsKey to NSNumber(int = 1), AVEncoderAudioQualityKey to NSNumber(long = AVAudioQualityHigh),
        )
        val r = runCatching { AVAudioRecorder(uRL = url(path), settings = settings, error = null) }.getOrNull() ?: return false
        r.meteringEnabled = true
        if (!r.record()) return false
        recorder = r
        return true
    }

    actual fun stopRecording(): Double? {
        val r = recorder ?: return null
        val secs = r.currentTime
        r.stop()
        recorder = null
        // Con el grabador ya parado por iOS (una llamada), currentTime vale 0 aunque haya audio: manda lo que dura el archivo.
        return (secs.takeIf { it > 0.3 } ?: r.url.path?.let(AudioProbe::duration))?.takeIf { it > 0.3 }
    }

    actual fun isRecording(): Boolean = recorder?.isRecording() == true

    actual fun recordingTime(): Double? { val r = recorder ?: return null; return if (r.isRecording()) r.currentTime + AVAudioSession.sharedInstance().inputLatency else null }

    actual fun headphones(): Boolean = AVAudioSession.sharedInstance().currentRoute.outputs.let { l -> l.isNotEmpty() && l.none { val p = (it as? AVAudioSessionPortDescription)?.portType; p == null || p == AVAudioSessionPortBuiltInSpeaker || p == AVAudioSessionPortBuiltInReceiver } }

    actual fun recordingLevel(): Float {
        val r = recorder ?: return 0f
        r.updateMeters()
        val db = r.averagePowerForChannel(0u)
        return ((db + 50f) / 50f).coerceIn(0f, 1f)
    }

    actual fun play(path: String, onEnd: () -> Unit): Boolean {
        stopPlaying()
        val s = AVAudioSession.sharedInstance()
        s.setCategory(AVAudioSessionCategoryPlayAndRecord, withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker, error = null)
        s.setActive(true, error = null)
        val p = runCatching { AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(abs(path)), error = null) }.getOrNull() ?: return false
        val d = PlayerDelegate { player = null; playerDelegate = null; onEnd() }
        p.delegate = d
        if (!p.play()) return false
        player = p; playerDelegate = d
        return true
    }

    actual fun stopPlaying() { player?.stop(); player = null; playerDelegate = null }

    actual fun playbackProgress(): Float? {
        val p = player ?: return null
        val d = p.duration
        return if (d <= 0.0) 0f else (p.currentTime / d).toFloat().coerceIn(0f, 1f)
    }

    /** Volumen del iPhone (botones laterales): AVAudioSession.outputVolume, con la sesión ya activa al reproducir. */
    actual fun outputVolume(): Float? = AVAudioSession.sharedInstance().outputVolume

    private class PlayerDelegate(val end: () -> Unit) : NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) = end()
    }

    actual fun transcribe(path: String, onResult: (String?, String?) -> Unit) {
        SFSpeechRecognizer.requestAuthorization { status ->
            main {
                if (status != SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized) {
                    onResult(null, "Sin permiso de reconocimiento de voz. Actívalo en Ajustes del iPhone.")
                    return@main
                }
                val rec = SFSpeechRecognizer(locale = NSLocale(localeIdentifier = "es-ES"))
                if (!rec.isAvailable()) { onResult(null, "El reconocimiento de voz no está disponible ahora."); return@main }
                val req = SFSpeechURLRecognitionRequest(uRL = NSURL.fileURLWithPath(abs(path)))
                // Si el iPhone puede, se hace sin enviar el audio a ningún sitio.
                if (rec.supportsOnDeviceRecognition) req.requiresOnDeviceRecognition = true
                var done = false
                rec.recognitionTaskWithRequest(req) { result, error ->
                    if (done) return@recognitionTaskWithRequest
                    if (result?.isFinal() == true) { done = true; val t = result.bestTranscription.formattedString; main { onResult(t, null) } }
                    else if (error != null) { done = true; main { onResult(null, "No se pudo transcribir esta grabación.") } }
                }
            }
        }
    }

    // ── Escáner ──
    private var scanDelegate: ScanDelegate? = null

    actual fun scanDocument(path: String, onResult: (Int?, String?) -> Unit) {
        if (!VNDocumentCameraViewController.isSupported()) { onResult(null, "Este iPhone no tiene el escáner de documentos."); return }
        val vc = VNDocumentCameraViewController()
        val d = ScanDelegate { scan, err ->
            scanDelegate = null
            vc.dismissViewControllerAnimated(true, completion = null)
            if (scan == null) { onResult(null, err); return@ScanDelegate }
            val doc = PDFDocument()
            for (i in 0 until scan.pageCount.toInt()) {
                val img = scan.imageOfPageAtIndex(i.toULong())
                PDFPage(image = img)?.let { doc.insertPage(it, atIndex = doc.pageCount) }
            }
            val ok = doc.pageCount > 0uL && doc.writeToURL(url(path)); if (ok) lockAway(abs(path))
            onResult(if (ok) doc.pageCount.toInt() else null, if (ok) null else "No se pudo guardar el PDF.")
        }
        scanDelegate = d
        vc.delegate = d
        BackupFiles.top()?.presentViewController(vc, animated = true, completion = null)
    }

    private class ScanDelegate(val done: (VNDocumentCameraScan?, String?) -> Unit) : NSObject(), VNDocumentCameraViewControllerDelegateProtocol {
        override fun documentCameraViewController(controller: VNDocumentCameraViewController, didFinishWithScan: VNDocumentCameraScan) = done(didFinishWithScan, null)
        override fun documentCameraViewControllerDidCancel(controller: VNDocumentCameraViewController) = done(null, null)
        override fun documentCameraViewController(controller: VNDocumentCameraViewController, didFailWithError: NSError) = done(null, "No se pudo usar la cámara para escanear.")
    }

    // ── PDF ──
    private var pdfPicker: PdfPickerDelegate? = null

    actual fun pickPdfs(multiple: Boolean, onPicked: (List<String>) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypePDF), asCopy = true)
        picker.allowsMultipleSelection = multiple
        val d = PdfPickerDelegate { pdfPicker = null; onPicked(it) }
        pdfPicker = d
        picker.delegate = d
        BackupFiles.top()?.presentViewController(picker, animated = true, completion = null)
    }

    private class PdfPickerDelegate(val done: (List<String>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) =
            done(didPickDocumentsAtURLs.mapNotNull { (it as? NSURL)?.path })
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(emptyList())
    }

    actual fun pdfPageCount(absPath: String): Int = PDFDocument(uRL = NSURL.fileURLWithPath(absPath))?.pageCount?.toInt() ?: 0

    actual fun mergePdfs(absPaths: List<String>, outPath: String): Int? {
        val out = PDFDocument()
        for (p in absPaths) {
            val d = PDFDocument(uRL = NSURL.fileURLWithPath(p)) ?: return null
            for (i in 0 until d.pageCount.toInt()) d.pageAtIndex(i.toULong())?.let { out.insertPage(it, atIndex = out.pageCount) }
        }
        return if (out.pageCount > 0uL && out.writeToURL(url(outPath))) out.pageCount.toInt().also { lockAway(abs(outPath)) } else null
    }

    actual fun extractPages(absPath: String, pages: List<Int>, outPath: String): Int? {
        val d = PDFDocument(uRL = NSURL.fileURLWithPath(absPath)) ?: return null
        val out = PDFDocument()
        for (p in pages) d.pageAtIndex((p - 1).toULong())?.let { out.insertPage(it, atIndex = out.pageCount) }
        return if (out.pageCount > 0uL && out.writeToURL(url(outPath))) out.pageCount.toInt().also { lockAway(abs(outPath)) } else null
    }

    actual fun signPdf(absPath: String, pageIndex: Int, strokes: List<Stroke>, strokeWidth: Double, spot: SignSpot, size: SignSize, text: String?, outPath: String): String? {
        val d = PDFDocument(uRL = NSURL.fileURLWithPath(absPath)) ?: return "No parece un PDF válido."
        if (d.isLocked || d.isEncrypted) return "Ese PDF está protegido y no se puede firmar."
        if (pageIndex !in 0 until d.pageCount.toInt()) return "Ese PDF no tiene la página ${pageIndex + 1}."
        val page = d.pageAtIndex(pageIndex.toULong()) ?: return "No se pudo leer la página."
        val ref = page.pageRef ?: return "No se pudo leer la página."
        // Tamaño de la página tal como se ve (con el giro aplicado).
        val (cw, ch) = CGPDFPageGetBoxRect(ref, kCGPDFCropBox).useContents { this.size.width to this.size.height }
        val rot = ((CGPDFPageGetRotationAngle(ref) % 360) + 360) % 360
        val turned = rot == 90 || rot == 270
        val w = if (turned) ch else cw
        val h = if (turned) cw else ch
        val placed = PdfSign.place(strokes, strokeWidth, w, h, spot, size, !text.isNullOrBlank()) ?: return "Dibuja primero tu firma."
        // Se rehace solo esa página (el contenido sigue siendo vectorial: el texto se puede seleccionar) y se cambia en el documento.
        val bounds = CGRectMake(0.0, 0.0, w, h)
        val data = NSMutableData()
        UIGraphicsBeginPDFContextToData(data, bounds, null)
        UIGraphicsBeginPDFPageWithInfo(bounds, null)
        val ctx = UIGraphicsGetCurrentContext() ?: run { UIGraphicsEndPDFContext(); return "No se pudo preparar la página." }
        CGContextSaveGState(ctx)
        CGContextTranslateCTM(ctx, 0.0, h)
        CGContextScaleCTM(ctx, 1.0, -1.0)
        CGContextConcatCTM(ctx, CGPDFPageGetDrawingTransform(ref, kCGPDFCropBox, bounds, 0, true))
        CGContextDrawPDFPage(ctx, ref)
        CGContextRestoreGState(ctx)
        CGContextSetRGBStrokeColor(ctx, 0x1A / 255.0, 0x1F / 255.0, 0x33 / 255.0, 1.0)
        CGContextSetRGBFillColor(ctx, 0x1A / 255.0, 0x1F / 255.0, 0x33 / 255.0, 1.0)
        CGContextSetLineWidth(ctx, placed.width)
        CGContextSetLineCap(ctx, CGLineCap.kCGLineCapRound)
        CGContextSetLineJoin(ctx, CGLineJoin.kCGLineJoinRound)
        for (s in placed.strokes) {
            if (s.size == 1) {
                val r = placed.width / 2
                CGContextFillEllipseInRect(ctx, CGRectMake(s[0].first - r, s[0].second - r, r * 2, r * 2))
                continue
            }
            CGContextMoveToPoint(ctx, s[0].first, s[0].second)
            for (i in 1 until s.size) {
                val a = s[i - 1]; val b = s[i]
                CGContextAddQuadCurveToPoint(ctx, a.first, a.second, (a.first + b.first) / 2, (a.second + b.second) / 2)
            }
            CGContextAddLineToPoint(ctx, s.last().first, s.last().second)
            CGContextStrokePath(ctx)
        }
        if (!text.isNullOrBlank()) {
            val attrs = mapOf<Any?, Any?>(
                NSFontAttributeName to UIFont.systemFontOfSize(PdfSign.FONT_SIZE),
                NSForegroundColorAttributeName to UIColor(red = 0.1, green = 0.12, blue = 0.2, alpha = 1.0),
            )
            NSString.create(string = text).drawAtPoint(CGPointMake(placed.rect.x, placed.rect.y + placed.rect.h + 2), withAttributes = attrs)
        }
        UIGraphicsEndPDFContext()
        val signedPage = PDFDocument(data = data)?.pageAtIndex(0uL) ?: return "No se pudo preparar la página."
        d.removePageAtIndex(pageIndex.toULong())
        d.insertPage(signedPage, atIndex = pageIndex.toULong())
        if (!d.writeToURL(url(outPath))) return "No se pudo guardar el PDF firmado."
        lockAway(abs(outPath)); return null
    }

    actual fun compressPdf(absPath: String, outPath: String, quality: PdfQuality): Long? {
        val d = PDFDocument(uRL = NSURL.fileURLWithPath(absPath)) ?: return null
        val out = PDFDocument()
        for (i in 0 until d.pageCount.toInt()) {
            val page = d.pageAtIndex(i.toULong()) ?: continue
            val (w, h) = page.boundsForBox(platform.PDFKit.kPDFDisplayBoxMediaBox).useContents { this.size.width to this.size.height }
            // Píxeles = puntos × ppp / 72 (como Android), con un tope de lado para no agotar la memoria.
            val scale = PdfQuality.scale(quality, w, h)
            val thumb = page.thumbnailOfSize(platform.CoreGraphics.CGSizeMake(w * scale, h * scale), forBox = platform.PDFKit.kPDFDisplayBoxMediaBox)
            // Si la miniatura sale a escala de pantalla (×2 o ×3), se redibuja a escala 1: así los píxeles son los de [quality].
            val img = if (thumb.scale == 1.0) thumb else {
                val (tw, th) = thumb.size.useContents { this.width to this.height }
                platform.UIKit.UIGraphicsBeginImageContextWithOptions(platform.CoreGraphics.CGSizeMake(tw, th), true, 1.0)
                thumb.drawInRect(CGRectMake(0.0, 0.0, tw, th))
                val flat = platform.UIKit.UIGraphicsGetImageFromCurrentImageContext()
                platform.UIKit.UIGraphicsEndImageContext()
                flat ?: thumb
            }
            val jpg = UIImageJPEGRepresentation(img, quality.jpeg) ?: continue
            val small = UIImage(data = jpg)
            PDFPage(image = small)?.let { out.insertPage(it, atIndex = out.pageCount) }
        }
        if (out.pageCount == 0uL || !out.writeToURL(url(outPath))) return null
        lockAway(abs(outPath))
        return fileSize(outPath)
    }

    private var photoDelegate: PhotoDelegate? = null

    actual fun photoWithoutLocation(onWait: () -> Unit, onResult: (String?, String?) -> Unit) {
        val config = PHPickerConfiguration().apply { filter = PHPickerFilter.imagesFilter; selectionLimit = 1 }
        val picker = PHPickerViewController(configuration = config)
        // El selector no lo retiene. Si mientras llega esta foto se abre otro, el suyo no se suelta.
        var mine: PhotoDelegate? = null
        val d = PhotoDelegate(onWait) { p, e -> if (photoDelegate === mine) photoDelegate = null; mine = null; onResult(p, e) }
        mine = d; photoDelegate = d
        picker.delegate = d
        BackupFiles.top()?.presentViewController(picker, animated = true, completion = null)
    }

    private class PhotoDelegate(val wait: () -> Unit, val done: (String?, String?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val r = didFinishPicking.firstOrNull() as? PHPickerResult ?: return done(null, null); wait()
            r.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data: NSData?, _: NSError? ->
                // Volver a codificar la imagen deja fuera los metadatos (EXIF con GPS, modelo de cámara…).
                val img = data?.let { UIImage(data = it) }
                val jpg = img?.let { UIImageJPEGRepresentation(it, 0.92) }
                // Cada foto en su carpeta: con dos a la vez, borrar la copia de una no toca la otra.
                val path = tempFolder() + "/foto-sin-ubicacion.jpg"
                val ok = jpg?.writeToURL(NSURL.fileURLWithPath(path), atomically = true) == true; if (ok) lockAway(path)
                dispatch_async(dispatch_get_main_queue()) { done(if (ok) path else null, if (ok) null else "No se pudo preparar la foto.") }
            }
        }
    }

    /** Una carpeta temporal de las que [SharedTemp.sweep] vacía al abrir la app: si iOS la cierra antes, las copias no se quedan. */
    internal fun tempFolder(): String {
        val dir = NSTemporaryDirectory().trimEnd('/') + "/" + PHOTOS_FOLDER + platform.Foundation.NSUUID().UUIDString
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        return dir
    }

    private const val PHOTOS_FOLDER = SharedTemp.folderPrefix + "fotos-"

    private var photosDelegate: PhotosDelegate? = null

    actual fun photosWithoutLocation(max: Int, onResult: (List<String>, String?) -> Unit) {
        val config = PHPickerConfiguration().apply { filter = PHPickerFilter.imagesFilter; selectionLimit = max.coerceIn(1, 50).toLong() }
        val picker = PHPickerViewController(configuration = config)
        // Como en [photoWithoutLocation]: si mientras llegan estas se abre otro selector, el suyo no se suelta.
        var mine: PhotosDelegate? = null
        val d = PhotosDelegate { l, e -> if (photosDelegate === mine) photosDelegate = null; mine = null; onResult(l, e) }
        mine = d; photosDelegate = d
        picker.delegate = d
        BackupFiles.top()?.presentViewController(picker, animated = true, completion = null)
    }

    /** Varias fotos: cada una se vuelve a codificar (sin EXIF ni GPS) en su archivo temporal; se entregan todas juntas en el hilo principal. */
    private class PhotosDelegate(val done: (List<String>, String?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val results = didFinishPicking.mapNotNull { it as? PHPickerResult }
            if (results.isEmpty()) return done(emptyList(), null)
            val paths = arrayOfNulls<String>(results.size)
            var pending = results.size
            val folder = tempFolder()
            results.forEachIndexed { i, r ->
                r.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data: NSData?, _: NSError? ->
                    val img = data?.let { UIImage(data = it) }
                    val jpg = img?.let { UIImageJPEGRepresentation(it, 0.92) }
                    val path = "$folder/captura-$i.jpg"
                    val ok = jpg?.writeToURL(NSURL.fileURLWithPath(path), atomically = true) == true; if (ok) lockAway(path)
                    // El recuento se lleva solo en el hilo principal.
                    dispatch_async(dispatch_get_main_queue()) {
                        if (ok) paths[i] = path
                        pending--
                        if (pending == 0) {
                            val list = paths.filterNotNull()
                            done(list, if (list.size < results.size) "No se pudieron preparar ${results.size - list.size} de las fotos." else null)
                        }
                    }
                }
            }
        }
    }

    // ── Archivos ──
    actual fun fileSize(path: String): Long? = (fm.attributesOfItemAtPath(abs(path), error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue

    actual fun share(path: String) {
        val u = NSURL.fileURLWithPath(abs(path))
        SystemSheets.share(listOf(u))
    }

    actual fun shareMany(paths: List<String>) {
        if (paths.isEmpty()) return
        val urls = paths.map { NSURL.fileURLWithPath(abs(it)) }
        SystemSheets.share(urls)
    }

    actual fun delete(path: String): Boolean {
        val p = abs(path); fm.removeItemAtPath(p, error = null); if (fm.fileExistsAtPath(p)) return false
        // La carpeta de [tempFolder] se va con su última foto; con más dentro, se queda.
        val dir = p.substringBeforeLast('/')
        if (dir.substringAfterLast('/').startsWith(PHOTOS_FOLDER) && fm.contentsOfDirectoryAtPath(dir, error = null)?.isEmpty() == true) fm.removeItemAtPath(dir, error = null)
        return true
    }

    actual fun writeBytes(path: String, bytes: ByteArray): Boolean =
        bytes.toNSData().writeToURL(url(path), options = platform.Foundation.NSDataWritingAtomic or platform.Foundation.NSDataWritingFileProtectionComplete, error = null)
}
