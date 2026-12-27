package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.BooleanVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.CFURLRef
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionComplete
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceGetCount
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImagePropertyOrientation
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIDocumentInteractionController
import platform.UIKit.UIDocumentInteractionControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.Vision.VNRequestTextRecognitionLevelAccurate
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

private val fileManager get() = NSFileManager.defaultManager
private fun docsDir(): String = (fileManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL).path!!
internal fun appPath(path: String) = if (path.startsWith("/")) path else docsDir() + "/" + path

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object FileIo {
    private var picker: AnyPickerDelegate? = null
    private var interaction: UIDocumentInteractionController? = null
    private var previewDelegate: PreviewDelegate? = null

    actual fun pickAny(onPicked: (List<String>) -> Unit) {
        // asCopy: iOS da una copia temporal; el archivo original no se toca.
        val p = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
        p.allowsMultipleSelection = true
        val d = AnyPickerDelegate { picker = null; onPicked(it) }
        picker = d
        p.delegate = d
        BackupFiles.top()?.presentViewController(p, animated = true, completion = null)
    }

    private class AnyPickerDelegate(val done: (List<String>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) =
            done(didPickDocumentsAtURLs.mapNotNull { (it as? NSURL)?.path })
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(emptyList())
    }

    actual fun readBytes(path: String): ByteArray? = NSData.create(contentsOfURL = NSURL.fileURLWithPath(appPath(path)))?.toByteArray()

    actual fun exists(path: String): Boolean = memScoped { val folder = alloc<BooleanVar>(); fileManager.fileExistsAtPath(appPath(path), isDirectory = folder.ptr) && !folder.value }

    actual fun preview(path: String) = show(NSURL.fileURLWithPath(appPath(path)), null)

    /** Carpeta temporal propia para un archivo descifrado; se borra al cerrar. */
    private fun tempFile(bytes: ByteArray, fileName: String): String? {
        val dir = NSTemporaryDirectory() + "boveda-" + NSUUID().UUIDString
        fileManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val p = dir + "/" + Docs.safeName(fileName)
        val ok = bytes.toNSData().writeToURL(NSURL.fileURLWithPath(p), options = NSDataWritingAtomic or NSDataWritingFileProtectionComplete, error = null)
        return if (ok) p else { fileManager.removeItemAtPath(dir, error = null); null }
    }

    private fun removeTemp(p: String) { fileManager.removeItemAtPath(p.substringBeforeLast('/'), error = null) }

    actual fun previewBytes(bytes: ByteArray, fileName: String) {
        val p = tempFile(bytes, fileName) ?: return
        show(NSURL.fileURLWithPath(p)) { removeTemp(p) }
    }

    actual fun shareBytes(bytes: ByteArray, fileName: String) {
        val p = tempFile(bytes, fileName) ?: return
        SystemSheets.share(listOf(NSURL.fileURLWithPath(p))) { removeTemp(p) }
    }

    actual fun shareBytesThen(bytes: ByteArray, fileName: String, onDone: (Boolean) -> Unit) {
        val p = tempFile(bytes, fileName) ?: return onDone(false)
        SystemSheets.share(listOf(NSURL.fileURLWithPath(p))) { completed -> removeTemp(p); onDone(completed) }
    }

    /** Vista previa de iOS (QuickLook) con UIDocumentInteractionController: PDF, imágenes, Office, texto… */
    private fun show(url: NSURL, onEnd: (() -> Unit)?) {
        val c = UIDocumentInteractionController.interactionControllerWithURL(url)
        // Una sola vez: al cerrarla nosotros, iOS puede avisar además por su cuenta, y para entonces puede haber otra abierta.
        var ended = false
        val d = PreviewDelegate { if (!ended) { ended = true; if (interaction === c) { interaction = null; previewDelegate = null }; onEnd?.invoke() } }
        c.delegate = d
        interaction = c; previewDelegate = d
        if (!c.presentPreviewAnimated(true)) d.end()
    }

    /** Cierra la vista previa abierta, con lo que tenga encima (su propia hoja de compartir), y borra su copia temporal. */
    internal fun closePreview() {
        val c = interaction ?: return; val d = previewDelegate; val under = d?.under
        c.dismissPreviewAnimated(false)
        if (under?.presentedViewController != null) under.dismissViewControllerAnimated(false, completion = null)
        d?.end?.invoke()
    }

    private class PreviewDelegate(val end: () -> Unit) : NSObject(), UIDocumentInteractionControllerDelegateProtocol {
        override fun documentInteractionControllerViewControllerForPreview(controller: UIDocumentInteractionController): UIViewController =
            (BackupFiles.top() ?: UIViewController()).also { under = it }
        /** La pantalla sobre la que se ha abierto. */
        var under: UIViewController? = null
        override fun documentInteractionControllerDidEndPreview(controller: UIDocumentInteractionController) = end()
    }
}

/** OCR con Vision (en el propio iPhone; nada sale del teléfono). */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object Ocr {
    /** El texto y qué falta por leer. */
    private class Seen(val text: String, val gap: OcrGap? = null)

    actual fun recognize(path: String, languages: List<String>, onGap: (OcrGap) -> Unit, onResult: (String?, String?) -> Unit) {
        val abs = appPath(path)
        dispatch_async(dispatch_get_global_queue(0L, 0u)) {
            val r = runCatching { read(abs, languages) }
            dispatch_async(dispatch_get_main_queue()) {
                val seen = r.getOrNull(); val text = seen?.text; seen?.gap?.let(onGap)
                // PDF con contraseña: se dice tal cual para que la pantalla pueda pedirla (11-dic).
                if (r.exceptionOrNull() is LockedPdf) onResult(null, PdfPasswords.LOCKED)
                else if (text == null) onResult(null, "No se pudo leer el texto de este archivo.") else onResult(text, null)
            }
        }
    }

    /** El PDF pide contraseña (se avisa con [PdfPasswords.LOCKED]). */
    private class LockedPdf : Exception()

    /**
     * PDF con contraseña: prueba las variantes con `PDFDocument.unlockWithPassword` (PDFKit) y, con la que lo abra, lo lee como
     * [read]. La contraseña no sale de esta función salvo en el resultado (para recordarla si la persona lo pide).
     */
    internal fun readWithPasswords(abs: String, candidates: List<String>, languages: List<String>): PdfUnlockResult {
        val doc = PDFDocument(uRL = NSURL.fileURLWithPath(abs)) ?: return PdfUnlockResult.Failed("No se pudo abrir el PDF.")
        if (!doc.isLocked) return readPdf(doc, languages, true).let { PdfUnlockResult.Text(it.text, "", it.gap) }
        val ok = candidates.firstOrNull { doc.unlockWithPassword(it) } ?: return PdfUnlockResult.WrongPassword
        return readPdf(doc, languages, true).let { PdfUnlockResult.Text(it.text, ok, it.gap) }
    }

    actual fun recognizeExact(path: String, onResult: (String?, String?) -> Unit) {
        val abs = appPath(path)
        dispatch_async(dispatch_get_global_queue(0L, 0u)) {
            val r = runCatching { read(abs, listOf("en-US"), correct = false) }
            dispatch_async(dispatch_get_main_queue()) {
                val text = r.getOrNull()?.text
                if (text == null) onResult(null, "No se pudo leer el texto de este archivo.") else onResult(text, null)
            }
        }
    }

    private fun read(abs: String, languages: List<String>, correct: Boolean = true): Seen? {
        val url = NSURL.fileURLWithPath(abs)
        val ext = abs.lowercase().substringAfterLast('.'); if (ext == "tif" || ext == "tiff") sheets(url, languages, correct)?.let { return it }
        if (ext != "pdf") return vision(VNImageRequestHandler(uRL = url, options = emptyMap<Any?, Any?>()), languages, correct)?.let { Seen(it) }
        val doc = PDFDocument(uRL = url) ?: return null
        if (doc.isLocked) throw LockedPdf()
        return readPdf(doc, languages, correct)
    }

    /** Un TIFF de varias hojas (un fax): Vision solo mira la primera. Null si tiene una o no se puede abrir así. */
    private fun sheets(url: NSURL, languages: List<String>, correct: Boolean): Seen? {
        val src = memScoped { val u = CFBridgingRetain(url); try { @Suppress("UNCHECKED_CAST") CGImageSourceCreateWithURL(u as CFURLRef?, null) } finally { if (u != null) CFRelease(u) } } ?: return null
        try {
            val total = CGImageSourceGetCount(src).toInt(); if (total < 2) return null
            val pages = mutableListOf<String>(); val failed = mutableListOf<Int>()
            for (i in 0 until total.coerceAtMost(OcrGap.MAX)) autoreleasepool {
                val image = CGImageSourceCreateImageAtIndex(src, i.convert(), null)
                val read = if (image == null) null else try { vision(VNImageRequestHandler(cGImage = image, orientation = turn(src, i), options = emptyMap<Any?, Any?>()), languages, correct) } finally { CGImageRelease(image) }
                if (read == null) failed += i + 1 else if (read.isNotBlank()) pages += read
            }
            return Seen(pages.joinToString("\n\n"), OcrGap(total, failed).takeIf { it.text.isNotEmpty() })
        } finally { CFRelease(src) }
    }

    /** Cómo está girada la hoja, según el archivo: los puntos vienen sin girar. 1, derecha. */
    private fun turn(src: CGImageSourceRef, i: Int): UInt {
        val props = CGImageSourceCopyPropertiesAtIndex(src, i.convert(), null) ?: return 1u
        try { return memScoped { val n = alloc<IntVar>(); val v = CFDictionaryGetValue(props, kCGImagePropertyOrientation) ?: return@memScoped 1u
            @Suppress("UNCHECKED_CAST") if (CFNumberGetValue(v as CFNumberRef, kCFNumberIntType, n.ptr) && n.value in 1..8) n.value.toUInt() else 1u } } finally { CFRelease(props) }
    }

    private fun readPdf(doc: PDFDocument, languages: List<String>, correct: Boolean): Seen {
        val pages = mutableListOf<String>(); val failed = mutableListOf<Int>(); val partly = mutableListOf<Int>(); val unlooked = mutableListOf<Int>(); var slipped = false; val total = doc.pageCount.toInt()
        for (i in 0 until total.coerceAtMost(OcrGap.MAX)) autoreleasepool {
            val page = doc.pageAtIndex(i.toULong()); if (page == null) { failed += i + 1; return@autoreleasepool }
            // PDF con texto: se usa tal cual. PDF escaneado: la página se pinta como imagen y se pasa por Vision.
            // Lo escrito en los campos de un formulario y encima de la hoja no viene con el texto de la página.
            val own = (listOf(page.string?.trim().orEmpty()) + PdfText.written(page)).filter { it.isNotEmpty() }.joinToString("\n")
            if (own.length >= OcrGap.BARE) {
                // Con algo grande dibujado y poco texto, puede ser un escaneo con un sello encima: se lee también la imagen. Igual si no se ha podido mirar. Con mucho, se dice.
                val drawn = PdfText.drawn(page); if (own.length >= OcrGap.LITTLE) { if (drawn == null) unlooked += i + 1 else if (drawn) partly += i + 1 }
                if (drawn == false || own.length >= OcrGap.LITTLE) { pages += own; return@autoreleasepool }
            }
            val (w, h) = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents { this.size.width to this.size.height }
            val scale = (2200.0 / maxOf(w, h, 1.0)).coerceIn(1.0, 4.0)
            val img = page.thumbnailOfSize(CGSizeMake(w * scale, h * scale), forBox = kPDFDisplayBoxMediaBox)
            val read = UIImagePNGRepresentation(img)?.let { vision(VNImageRequestHandler(data = it, options = emptyMap<Any?, Any?>()), languages, correct) }
            if (read == null) { if (own.length >= OcrGap.BARE) { partly += i + 1; slipped = true } else failed += i + 1 }
            OcrGap.join(own, read).takeIf { it.isNotBlank() }?.let { pages += it }
        }
        return Seen(pages.joinToString("\n\n"), OcrGap(total, failed, partly, unlooked, slipped).takeIf { it.text.isNotEmpty() })
    }

    private class Line(val top: Double, val left: Double, val height: Double, val text: String)

    private fun vision(handler: VNImageRequestHandler, languages: List<String>, correct: Boolean = true): String? {
        val req = VNRecognizeTextRequest()
        req.recognitionLevel = VNRequestTextRecognitionLevelAccurate
        // Solo los idiomas que esta versión de iOS sabe leer (si no, Vision falla entera).
        val supported = req.supportedRecognitionLanguagesAndReturnError(null)?.mapNotNull { it as? String }.orEmpty()
        req.recognitionLanguages = languages.filter { it in supported }.ifEmpty { listOf("en-US") }
        req.usesLanguageCorrection = correct
        // De partida, Apple no lee letra de menos de 1/32 del alto de la imagen: en un folio, casi un centímetro. Igual que en PdfText.
        req.minimumTextHeight = 0.004f
        if (!handler.performRequests(listOf(req), error = null)) return null
        val lines = req.results.orEmpty().mapNotNull { it as? VNRecognizedTextObservation }.mapNotNull { o ->
            val text = (o.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string ?: return@mapNotNull null
            // Vision mide desde abajo a la izquierda (0–1): se pasa a «desde arriba» para leer en orden.
            o.boundingBox.useContents { Line(1.0 - (this.origin.y + this.size.height), this.origin.x, this.size.height, text) }
        }
        // Orden de lectura: de arriba abajo; trozos a la misma altura van en la misma línea, de izquierda a derecha.
        val rows = mutableListOf<MutableList<Line>>()
        for (l in lines.sortedBy { it.top }) {
            val row = rows.lastOrNull()
            if (row != null && kotlin.math.abs(row.first().top - l.top) < minOf(row.first().height, l.height) * 0.5) row += l else rows += mutableListOf(l)
        }
        return rows.joinToString("\n") { r -> r.sortedBy { it.left }.joinToString(" ") { it.text } }
    }
}

/**
 * Clave de la bóveda en el Llavero: solo este dispositivo y solo con el iPhone desbloqueado (no va a iCloud ni a copias). Desde el
 * 10-dic usa el Llavero genérico ([SecretStore]) con el mismo servicio, cuenta y protección: las claves ya guardadas siguen valiendo.
 */
actual object VaultKeys {
    private const val SERVICE = "com.allthis.ios.boveda"
    private const val ACCOUNT = "clave-boveda-1"

    actual fun load(): ByteArray? = SecretStore.load(SERVICE, ACCOUNT)

    /** Solo la primera vez: si ya hay una clave, no se cambia (se perdería la bóveda). */
    actual fun save(key: ByteArray): Boolean {
        if (load() != null) return false
        return SecretStore.save(SERVICE, ACCOUNT, key, SecretAccess.WHEN_UNLOCKED, overwrite = false) == null
    }
}
