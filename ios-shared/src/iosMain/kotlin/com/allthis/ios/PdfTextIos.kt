package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextRef
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGPDFDictionaryGetDictionary
import platform.CoreGraphics.CGPDFArrayGetCount
import platform.CoreGraphics.CGPDFArrayGetName
import platform.CoreGraphics.CGPDFArrayGetNumber
import platform.CoreGraphics.CGPDFArrayGetString
import platform.CoreGraphics.CGPDFArrayRefVar
import platform.CoreGraphics.CGPDFBooleanVar
import platform.CoreGraphics.CGPDFContentStreamCreateWithPage
import platform.CoreGraphics.CGPDFContentStreamCreateWithStream
import platform.CoreGraphics.CGPDFContentStreamGetResource
import platform.CoreGraphics.CGPDFContentStreamRef
import platform.CoreGraphics.CGPDFContentStreamRelease
import platform.CoreGraphics.CGPDFDictionaryGetArray
import platform.CoreGraphics.CGPDFDictionaryGetBoolean
import platform.CoreGraphics.CGPDFDictionaryGetName
import platform.CoreGraphics.CGPDFDictionaryGetNumber
import platform.CoreGraphics.CGPDFDictionaryGetObject
import platform.CoreGraphics.CGPDFObjectRefVar
import platform.CoreGraphics.CGPDFOperatorTableCreate
import platform.CoreGraphics.CGPDFOperatorTableRelease
import platform.CoreGraphics.CGPDFOperatorTableSetCallback
import platform.CoreGraphics.CGPDFRealVar
import platform.CoreGraphics.CGPDFScannerCreate
import platform.CoreGraphics.CGPDFScannerGetContentStream
import platform.CoreGraphics.CGPDFScannerPopArray
import platform.CoreGraphics.CGPDFScannerPopName
import platform.CoreGraphics.CGPDFScannerPopNumber
import platform.CoreGraphics.CGPDFScannerPopString
import platform.CoreGraphics.CGPDFScannerRef
import platform.CoreGraphics.CGPDFScannerRelease
import platform.CoreGraphics.CGPDFScannerScan
import platform.CoreGraphics.CGPDFStringGetLength
import platform.CoreGraphics.CGPDFStringRefVar
import platform.CoreGraphics.CGPDFDictionaryGetInteger
import platform.CoreGraphics.CGPDFDictionaryRefVar
import platform.CoreGraphics.CGPDFObjectGetValue
import platform.CoreGraphics.CGPDFStreamGetDictionary
import platform.CoreGraphics.CGPDFStreamRefVar
import platform.CoreGraphics.kCGPDFObjectTypeDictionary
import platform.CoreGraphics.kCGPDFObjectTypeStream
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectApplyAffineTransform
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSMakeRange
import platform.Foundation.NSURL
import platform.Foundation.NSValue
import platform.PDFKit.PDFAnnotation
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFPage
import platform.PDFKit.PDFSelection
import platform.PDFKit.buttonWidgetState
import platform.PDFKit.fieldName
import platform.PDFKit.kPDFDisplayBoxCropBox
import platform.PDFKit.kPDFWidgetOnState
import platform.PDFKit.quadrilateralPoints
import platform.PDFKit.widgetFieldType
import platform.PDFKit.widgetStringValue
import platform.UIKit.CGPointValue
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.Vision.VNRequestTextRecognitionLevelAccurate
import kotlin.math.abs
import kotlin.math.floor

@OptIn(ExperimentalForeignApi::class)
private inline fun COpaquePointer?.walk(use: PdfText.Walk.() -> Unit) { runCatching { this?.asStableRef<PdfText.Walk>()?.get()?.use() } }

/** Todo en el propio iPhone, con PDFKit (iOS 11) y Vision (iOS 13). El archivo solo se lee. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object PdfText {
    actual fun read(path: String, passwords: List<String>, onPage: (Int, Int) -> Unit, check: () -> Unit): PagedRead {
        val doc = PDFDocument(uRL = NSURL.fileURLWithPath(appPath(path))) ?: return PagedRead.Failed("No se pudo abrir el PDF.")
        if (doc.isLocked && passwords.none { doc.unlockWithPassword(it) }) return PagedRead.Locked
        val total = doc.pageCount.toInt(); if (total == 0) return PagedRead.Failed("El PDF no tiene páginas.")
        val pages = ArrayList<PageText>(total)
        for (i in 0 until total) {
            check(); val n = i + 1
            if (i >= DocPages.MAX) { pages += PageText(n, PageOrigin.UNREAD, emptyList()); continue }
            onPage(n, total); autoreleasepool { pages += doc.pageAtIndex(i.convert())?.let { page(it, n, check) } ?: DocPages.failed(n) }
        }
        return PagedRead.Ok(PagedDoc(pages))
    }

    actual fun picture(path: String, onPage: (Int, Int) -> Unit, check: () -> Unit): PagedRead {
        onPage(1, 1); return autoreleasepool {
            val straight = straight(path, SIDE) ?: return@autoreleasepool PagedRead.Failed("No se pudo abrir la imagen.")
            val lines = straight.CGImage?.let { twice(it, false, check) }?.let { (a, b) -> DocPicture.lines(a, b) } ?: return@autoreleasepool PagedRead.Failed("No se pudo leer la imagen.")
            PagedRead.Ok(PagedDoc(listOf(DocPages.scanned(1, lines, null))))
        }
    }

    /** La foto derecha y sobre blanco, con su lado largo en [side] como mucho. */
    private fun straight(path: String, side: Double): UIImage? {
        val whole = UIImage.imageWithContentsOfFile(appPath(path)) ?: return null
        val (w, h) = whole.size.useContents { width * whole.scale to height * whole.scale }; if (w < 1 || h < 1) return null
        val k = minOf(1.0, side / maxOf(w, h)); val rw = maxOf(1.0, w * k); val rh = maxOf(1.0, h * k); val size = CGSizeMake(rw, rh)
        // Primero en pequeño, para no abrir 48 megapíxeles en la memoria (iOS 15); después, derecha según dice la propia foto.
        val small = whole.imageByPreparingThumbnailOfSize(size) ?: whole; return canvas(rw, rh) { small.drawInRect(CGRectMake(0.0, 0.0, rw, rh)) }
    }
    private fun canvas(w: Double, h: Double, draw: (CGContextRef?) -> Unit): UIImage = UIGraphicsImageRenderer(size = CGSizeMake(w, h), format = UIGraphicsImageRendererFormat().apply { scale = 1.0; opaque = true }).imageWithActions { c ->
        platform.UIKit.UIColor.whiteColor.setFill(); platform.UIKit.UIRectFill(CGRectMake(0.0, 0.0, w, h)); draw(c?.CGContext) }

    actual fun image(path: String, number: Int, photo: Boolean, passwords: List<String>): ByteArray? = autoreleasepool {
        val image = if (photo) straight(path, SHOWN) else {
            val doc = PDFDocument(uRL = NSURL.fileURLWithPath(appPath(path))) ?: return@autoreleasepool null; if (doc.isLocked && passwords.none { doc.unlockWithPassword(it) }) return@autoreleasepool null
            if (number !in 1..doc.pageCount.toInt()) return@autoreleasepool null; val p = doc.pageAtIndex((number - 1).convert()) ?: return@autoreleasepool null; val (pw, ph) = seenSize(p); if (pw <= 0.0 || ph <= 0.0) return@autoreleasepool null
            // Igual que se pinta para leerla: así las cajas caen en su sitio también en una página girada.
            val k = SHOWN / maxOf(pw, ph); val w = maxOf(1.0, floor(pw * k)); val h = maxOf(1.0, floor(ph * k)); canvas(w, h) { c -> CGContextTranslateCTM(c, 0.0, h); CGContextScaleCTM(c, w / pw, -h / ph); p.drawWithBox(kPDFDisplayBoxCropBox, toContext = c) }
        }
        image?.let { UIImageJPEGRepresentation(it, 0.9) }?.toByteArray()
    }
    /** El ancho y el alto con los que se ve, ya girada. */
    private fun seenSize(p: PDFPage): Pair<Double, Double> { val (w, h) = p.boundsForBox(kPDFDisplayBoxCropBox).useContents { size.width to size.height }; return if (((p.rotation.toInt() % 360) + 360) % 180 != 0) h to w else w to h }
    /** El lado largo de la que se enseña: da para ampliar la letra pequeña. */
    private const val SHOWN = 2600.0

    /** El lado largo de lo que se da a leer. Un folio queda a unos 300 puntos por pulgada; sin medir todavía en un iPhone. */
    private const val SIDE = 3500.0

    /** Con corrección de idioma y sin ella. [words]: hace falta el sitio de cada palabra. Null si ni la primera ha podido hacerse. */
    private fun twice(image: CGImageRef, words: Boolean, check: () -> Unit): Pair<List<SeenText>, List<SeenText>?>? { check(); val a = seen(image, true, words) ?: return null; check(); if (a.isEmpty()) return a to null; val b = seen(image, false, words); check(); return a to b }

    private fun seen(image: CGImageRef, correct: Boolean, words: Boolean = false): List<SeenText>? {
        val req = VNRecognizeTextRequest(); req.recognitionLevel = VNRequestTextRecognitionLevelAccurate; req.usesLanguageCorrection = correct
        // Apple da 1/32 del alto como mínimo de partida: en un folio, casi un centímetro. La letra pequeña de un contrato mide unos 2 mm.
        req.minimumTextHeight = 0.004f
        val supported = req.supportedRecognitionLanguagesAndReturnError(null)?.mapNotNull { it as? String }.orEmpty(); req.recognitionLanguages = Docs.ocrLanguages.filter { it in supported }.ifEmpty { listOf("en-US") }
        if (!VNImageRequestHandler(cGImage = image, options = emptyMap<Any?, Any?>()).performRequests(listOf(req), error = null)) return null
        return req.results.orEmpty().mapNotNull { it as? VNRecognizedTextObservation }.mapNotNull { o -> val t = o.topCandidates(1u).firstOrNull() as? VNRecognizedText ?: return@mapNotNull null
            // Vision cuenta desde abajo a la izquierda.
            val b = o.boundingBox.useContents { PageBox(origin.x.toFloat(), (1 - origin.y - size.height).toFloat(), size.width.toFloat(), size.height.toFloat()) }
            // Las esquinas siguen al renglón si la foto está torcida; la caja, no.
            val (ax, ay) = o.topLeft.useContents { x to y }; val (bx, by) = o.topRight.useContents { x to y }; val low = o.bottomLeft.useContents { y }; val tilt = if (bx - ax > 0.02) ((ay - by) / (bx - ax)).toFloat() else 0f
            val each = if (words) places(t) else emptyList()
            if (abs(tilt) > 0.25f) SeenText(t.string, b, t.confidence, words = each) else SeenText(t.string, b, t.confidence, tilt, (ay - low).toFloat().takeIf { it > 0 && it <= b.height } ?: b.height, each) }
    }
    /** La caja de cada palabra (iOS 13; con la lectura precisa, Vision la da por palabras). Vacía si falta alguna. */
    private fun places(t: VNRecognizedText): List<PageBox> { val at = Regex("\\S+").findAll(t.string).toList()
        return at.mapNotNull { w -> t.boundingBoxForRange(NSMakeRange(w.range.first.convert(), w.value.length.convert()), error = null)?.boundingBox?.useContents { PageBox(origin.x.toFloat(), (1 - origin.y - size.height).toFloat(), size.width.toFloat(), size.height.toFloat()) } }.takeIf { it.size == at.size }.orEmpty() }

    /** Si su texto es la capa que un escáner deja sobre la foto de la hoja. Sigue lo que pinta la página, también dentro de sus formularios (iOS 2). */
    private fun layered(p: PDFPage): Boolean {
        val page = p.pageRef ?: return false; val paint = p.boundsForBox(kPDFDisplayBoxCropBox).useContents { PdfPaint(origin.x, origin.y, size.width, size.height) }
        val cs = CGPDFContentStreamCreateWithPage(page) ?: return false; try { Walk(paint).over(cs) } finally { CGPDFContentStreamRelease(cs) }; return paint.layer
    }

    /** Recorre las órdenes de pintar. Desde C no puede salir ninguna excepción. */
    internal class Walk(val paint: PdfPaint) {
        private var depth = 0
        fun over(cs: CGPDFContentStreamRef) {
            val table = CGPDFOperatorTableCreate() ?: return; val me = StableRef.create(this)
            try {
                CGPDFOperatorTableSetCallback(table, "q", staticCFunction { _, i -> i.walk { paint.save() } })
                CGPDFOperatorTableSetCallback(table, "Q", staticCFunction { _, i -> i.walk { paint.restore() } })
                CGPDFOperatorTableSetCallback(table, "cm", staticCFunction { s, i -> i.walk { paint.move(List(6) { number(s) }.reversed()) } })
                CGPDFOperatorTableSetCallback(table, "Tr", staticCFunction { s, i -> i.walk { number(s).takeIf { it.isFinite() }?.let { paint.mode(it.toInt()) } } })
                for (o in listOf("Tj", "'", "\"")) CGPDFOperatorTableSetCallback(table, o, staticCFunction { s, i -> i.walk { memScoped { val v = alloc<CGPDFStringRefVar>(); if (CGPDFScannerPopString(s, v.ptr)) paint.text(CGPDFStringGetLength(v.value).toInt()) } } })
                CGPDFOperatorTableSetCallback(table, "TJ", staticCFunction { s, i -> i.walk { memScoped { val v = alloc<CGPDFArrayRefVar>(); val t = alloc<CGPDFStringRefVar>(); if (CGPDFScannerPopArray(s, v.ptr)) for (k in 0 until CGPDFArrayGetCount(v.value).toInt()) if (CGPDFArrayGetString(v.value, k.convert(), t.ptr)) paint.text(CGPDFStringGetLength(t.value).toInt()) } } })
                CGPDFOperatorTableSetCallback(table, "gs", staticCFunction { s, i -> i.walk { fade(s) } })
                CGPDFOperatorTableSetCallback(table, "Do", staticCFunction { s, i -> i.walk { draw(s) } })
                val scan = CGPDFScannerCreate(cs, table, me.asCPointer()) ?: return; try { CGPDFScannerScan(scan) } finally { CGPDFScannerRelease(scan) }
            } finally { me.dispose(); CGPDFOperatorTableRelease(table) }
        }
        fun number(s: CGPDFScannerRef?): Double = memScoped { val v = alloc<CGPDFRealVar>(); if (CGPDFScannerPopNumber(s, v.ptr)) v.value else Double.NaN }
        fun fade(s: CGPDFScannerRef?) = memScoped {
            val name = alloc<CPointerVar<ByteVar>>(); if (!CGPDFScannerPopName(s, name.ptr)) return@memScoped; val cs = CGPDFScannerGetContentStream(s) ?: return@memScoped
            val found = CGPDFContentStreamGetResource(cs, "ExtGState", name.value?.toKString() ?: return@memScoped) ?: return@memScoped; val dv = alloc<CGPDFDictionaryRefVar>()
            if (!CGPDFObjectGetValue(found, kCGPDFObjectTypeDictionary, dv.ptr)) return@memScoped; val d = dv.value ?: return@memScoped
            val ca = alloc<CGPDFRealVar>(); val list = alloc<CGPDFArrayRefVar>(); val mask = alloc<CGPDFDictionaryRefVar>()
            val alpha = if (CGPDFDictionaryGetNumber(d, "ca", ca.ptr)) ca.value else null
            val mode = if (CGPDFDictionaryGetName(d, "BM", name.ptr)) name.value?.toKString() else if (CGPDFDictionaryGetArray(d, "BM", list.ptr) && CGPDFArrayGetName(list.value, 0.convert(), name.ptr)) name.value?.toKString() else null
            // Una máscara tapa a trozos: como si no tapara.
            val masked = CGPDFDictionaryGetDictionary(d, "SMask", mask.ptr); paint.fade(alpha, if (masked) true else mode?.let { it != "Normal" && it != "Compatible" })
        }
        fun draw(s: CGPDFScannerRef?) = memScoped {
            val name = alloc<CPointerVar<ByteVar>>(); if (!CGPDFScannerPopName(s, name.ptr)) return@memScoped; val cs = CGPDFScannerGetContentStream(s) ?: return@memScoped
            // Busca también en los recursos heredados.
            val found = CGPDFContentStreamGetResource(cs, "XObject", name.value?.toKString() ?: return@memScoped) ?: return@memScoped
            val st = alloc<CGPDFStreamRefVar>(); if (!CGPDFObjectGetValue(found, kCGPDFObjectTypeStream, st.ptr)) return@memScoped; val d = CGPDFStreamGetDictionary(st.value) ?: return@memScoped
            if (!CGPDFDictionaryGetName(d, "Subtype", name.ptr)) return@memScoped
            when (name.value?.toKString()) {
                "Image" -> { val w = alloc<LongVar>(); val h = alloc<LongVar>(); val mask = alloc<CGPDFBooleanVar>(); val any = alloc<CGPDFObjectRefVar>(); if (!CGPDFDictionaryGetInteger(d, "Width", w.ptr) || !CGPDFDictionaryGetInteger(d, "Height", h.ptr)) return@memScoped
                    val clear = CGPDFDictionaryGetObject(d, "SMask", any.ptr) || CGPDFDictionaryGetObject(d, "Mask", any.ptr) || CGPDFDictionaryGetBoolean(d, "ImageMask", mask.ptr) && mask.value.toInt() != 0; paint.image(w.value, h.value, !clear) }
                "Form" -> if (depth < 8) { val m = alloc<CGPDFArrayRefVar>(); val n = alloc<CGPDFRealVar>(); val own = alloc<CGPDFDictionaryRefVar>()
                    val matrix = if (CGPDFDictionaryGetArray(d, "Matrix", m.ptr)) List(6) { if (CGPDFArrayGetNumber(m.value, it.convert(), n.ptr)) n.value else Double.NaN } else emptyList()
                    // Sin recursos propios valen los de la página: con su propio diccionario no encuentra nada y sigue por ella.
                    val inner = CGPDFContentStreamCreateWithStream(st.value, if (CGPDFDictionaryGetDictionary(d, "Resources", own.ptr)) own.value else d, cs) ?: return@memScoped
                    depth++; try { paint.group(matrix) { over(inner) } } finally { depth--; CGPDFContentStreamRelease(inner) } }
            }
        }
    }

    /** La página, pintada en grande, a leer. Null si no se ha podido. */
    private fun <T> read(p: PDFPage, pw: Double, ph: Double, use: (CGImageRef) -> T?): T? {
        if (pw <= 0.0 || ph <= 0.0) return null; val k = SIDE / maxOf(pw, ph)
        return paint(p, pw, ph, maxOf(1, (pw * k).toInt()), maxOf(1, (ph * k).toInt())) { c, _ -> val image = CGBitmapContextCreateImage(c) ?: return@paint null; try { use(image) } finally { CGImageRelease(image) } }
    }

    /** De las medidas del PDF, que empiezan abajo y no cuentan el giro, a las de lo que se ve. */
    private fun placer(p: PDFPage, pw: Double, ph: Double): (CValue<CGRect>) -> PageBox? { val t = p.transformForBox(kPDFDisplayBoxCropBox)
        return { r -> if (pw <= 0.0 || ph <= 0.0) null else CGRectApplyAffineTransform(r, t).useContents {
            PageBox((origin.x / pw).toFloat(), (1 - (origin.y + size.height) / ph).toFloat(), (size.width / pw).toFloat(), (size.height / ph).toFloat()).takeIf { listOf(it.left, it.top, it.width, it.height).all { v -> v.isFinite() } } } } }

    /** Si fuera de su texto y de sus campos hay algo grande dibujado: una imagen, una tabla pegada, la foto de la hoja. Null si no se ha podido mirar. */
    internal fun drawn(p: PDFPage): Boolean? { val own = p.string.orEmpty(); val (pw, ph) = seenSize(p); val box = placer(p, pw, ph); val chars = p.numberOfCharacters.toInt()
        val text = if (chars > 0) p.selectionForRange(NSMakeRange(0.convert(), chars.convert()))?.selectionsByLine()?.mapNotNull { l -> (l as? PDFSelection)?.let { s -> box(s.boundsForPage(p))?.let { SeenText(s.string.orEmpty(), it) } } }.orEmpty() else emptyList()
        // Por palabras: el renglón de una marca de agua en diagonal taparía media hoja.
        val look = look(p, pw, ph, words(p, own, chars, text, box).map { it.box } + p.annotations.mapNotNull { (it as? PDFAnnotation)?.takeIf { a -> said(a) != null }?.bounds?.let(box) }); return look?.let { it.seen == PageInk.Seen.MUCH } }

    /** Lo que alguien ha escrito en los campos y encima de la hoja. */
    internal fun written(p: PDFPage): List<String> = p.annotations.mapNotNull { (it as? PDFAnnotation)?.let(::said) }
    private fun said(a: PDFAnnotation): String? = when (kind(a)) { "Widget" -> if (a.widgetFieldType?.toString().orEmpty().endsWith("Btn")) null else a.widgetStringValue; "FreeText" -> a.contents; else -> null }?.trim()?.takeIf { it.isNotEmpty() }

    private fun page(p: PDFPage, n: Int, check: () -> Unit): PageText {
        val (pw, ph) = seenSize(p)
        val box = placer(p, pw, ph)
        val own = p.string.orEmpty(); val chars = p.numberOfCharacters.toInt()
        // Con un tramo vacío, PDFKit lanza una excepción.
        val parts = if (chars > 0) p.selectionForRange(NSMakeRange(0.convert(), chars.convert()))?.selectionsByLine()?.mapNotNull { it as? PDFSelection }.orEmpty() else emptyList()
        val cut = parts.map { PageLine(it.string.orEmpty(), box(it.boundsForPage(p))) }
        fun bare(s: String) = s.filterNot { it.isWhitespace() }
        // Si las líneas no suman el texto de la página, manda el texto: mejor sin posición que sin una palabra.
        val lines = if (bare(cut.joinToString("") { it.text }) == bare(own)) cut else own.split('\n').map { PageLine(it.trimEnd('\r')) }
        val marks = p.annotations.mapNotNull { it as? PDFAnnotation }; val notes = marks.mapNotNull { a -> note(p, a)?.let { PageLine(it, box(a.bounds), note = true) } }
        // Solo tapan los campos y los textos escritos encima: una nota alrededor de una imagen no la ha leído.
        val written = marks.filter { kind(it) == "Widget" || kind(it) == "FreeText" }.filter { note(p, it) != null }.mapNotNull { box(it.bounds) }.map { SeenText("", it) }
        // Un escáner puede dejar bajo la foto de la hoja lo que él leyó: eso también es una lectura, y se comprueba con otra.
        val scanned = own.isNotBlank() && layered(p); val lone = cut.mapNotNull { l -> l.box?.let { SeenText(l.text, it) } }; val placed = words(p, own, chars, lone, box); val have = placed + written; val boxes = have.map { it.box }; var again: List<SeenText>? = null
        if (scanned) { check(); val seen = read(p, pw, ph) { seen(it, false) }; check(); again = seen
            fun edge(i: Int) = if (i in 0 until chars && own.length == chars) box(p.characterBoundsAtIndex(i.convert())) else null
            val layer = if (lines === cut) parts.mapIndexedNotNull { i, sel -> val l = lines[i]; val at = if (sel.numberOfTextRangesOnPage(p).toInt() > 0) sel.rangeAtIndex(0.convert(), onPage = p).useContents { location.toLong().toInt() } else -1; l.box?.let { DocPicture.leaning(l.text, it, edge(at), edge(at + l.text.trimEnd().length - 1)) } } else emptyList()
            // Si solo trae un trozo de la hoja, el resto se lee dos veces, como cualquier imagen.
            fun size(l: List<SeenText>) = l.sumOf { bare(it.text).length }
            if (seen == null || bare(own).length * 2 >= size(seen)) { val all = if (layer.size == lines.size) DocPicture.lines(layer, seen) else lines.map { it.copy(picture = true, doubt = "") }
                // Tapa cada palabra y cada trozo, no el renglón: en medio puede haber algo a mano.
                return DocPages.scanned(n, all + notes, look(p, pw, ph, (if (placed === lone && seen != null) written.map { it.box } else boxes) + seen.orEmpty().map { it.box })) } }
        val mine = if (scanned) lines.map { it.copy(picture = true, doubt = "") } else lines
        val plain = DocPages.page(n, mine + notes, look(p, pw, ph, boxes))
        // Sin nada fuera de su texto no hace falta mirar más: leer una imagen tarda.
        if (!scanned && plain.origin != PageOrigin.UNREAD && plain.missing == null) return plain
        val whole = plain.origin == PageOrigin.UNREAD; val got = read(p, pw, ph) { twice(it, !whole, check) } ?: again?.let { it to null } ?: return if (whole) DocPages.failed(n) else plain
        val a = if (whole) got.first else DocPicture.extra(got.first, have); val more = DocPicture.lines(a, got.second?.let { if (whole) it else DocPicture.extra(it, have) }); if (more.isEmpty()) return plain
        val left = look(p, pw, ph, boxes + covered(more)); return if (whole) DocPages.scanned(n, more, left) else DocPages.page(n, mine + more + notes, left)
    }
    /** Lo leído, trozo a trozo: con la fila entera se taparía lo que queda sin leer en medio. */
    private fun covered(l: List<PageLine>) = l.flatMap { x -> x.parts.ifEmpty { listOfNotNull(x.box) } }

    /** Dónde está cada palabra: con la caja de la línea entera, una imagen en medio parecería leída. Si las cajas no caen en sus líneas, valen las de las líneas. */
    private fun words(p: PDFPage, own: String, chars: Int, lines: List<SeenText>, box: (CValue<CGRect>) -> PageBox?): List<SeenText> {
        if (own.length != chars) return lines; val out = ArrayList<SeenText>(); var i = 0; var bad = 0
        while (i < own.length) {
            if (own[i].isWhitespace()) { i++; continue }; val s = i; while (i < own.length && !own[i].isWhitespace()) i++
            val a = box(p.characterBoundsAtIndex(s.convert())); val b = box(p.characterBoundsAtIndex((i - 1).convert())); if (a == null || b == null) { bad++; continue }
            val x = minOf(a.left, b.left); val y = minOf(a.top, b.top); val w = PageBox(x, y, maxOf(a.left + a.width, b.left + b.width) - x, maxOf(a.top + a.height, b.top + b.height) - y)
            val cx = w.left + w.width / 2; val cy = w.top + w.height / 2
            if (lines.map { it.box }.any { l -> abs(cy - l.top - l.height / 2) <= l.height && cx >= l.left - 0.01f && cx <= l.left + l.width + 0.01f }) out += SeenText(own.substring(s, i), w) else bad++
        }
        return if (bad * 10 > out.size) lines else out
    }

    private fun kind(a: PDFAnnotation) = a.type.orEmpty().removePrefix("/")
    private val drawn = mapOf("StrikeOut" to "Tachado", "Redact" to "Marcado para tapar", "Highlight" to "Resaltado", "Underline" to "Subrayado", "Squiggly" to "Subrayado", "Ink" to "Trazo a mano", "Stamp" to "Sello", "Square" to "Recuadro", "Circle" to "Círculo", "Line" to "Línea", "Polygon" to "Dibujo", "PolyLine" to "Dibujo", "FileAttachment" to "Archivo adjunto", "Caret" to "Marca de inserción")

    /** Lo escrito en un campo rellenable y en las notas, y las marcas puestas encima: un tachado no cambia el texto del PDF. */
    private fun note(p: PDFPage, a: PDFAnnotation): String? {
        val type = kind(a); val name = a.fieldName?.takeIf { it.isNotBlank() }
        if (type == "Widget") return if (a.widgetFieldType?.toString().orEmpty().endsWith("Btn")) "Casilla${name?.let { " «$it»" }.orEmpty()}: ${if (a.buttonWidgetState == kPDFWidgetOnState) "marcada" else "sin marcar"}"
            else a.widgetStringValue?.takeIf { it.isNotBlank() }?.let { "Campo${name?.let { n -> " «$n»" }.orEmpty()}: $it" }
        if (type == "Link" || type == "Popup") return null
        val what = drawn[type]; val over = if (what == null || type == "FileAttachment" || type == "Caret") null else under(p, a)
        // Hay programas que copian en el comentario lo mismo que está marcado.
        val said = a.contents?.trim()?.takeIf { it.isNotEmpty() && over?.startsWith("«$it»") != true }; if (what == null && said == null) return null
        return (what ?: "Nota") + over?.let { " $it" }.orEmpty() + said?.let { ": $it" }.orEmpty()
    }

    /**
     * El texto que tapa o toca una marca, entero: con un trozo, tachar más o menos palabras parecería lo mismo. Un tachado de varias líneas
     * tiene una zona por línea. Si es corto, con lo que va delante: el mismo «850 €» puede estar tachado en dos sitios distintos.
     */
    private fun under(p: PDFPage, a: PDFAnnotation): String? {
        val turned = ((p.rotation.toInt() % 360) + 360) % 180 != 0
        val (x0, y0) = a.bounds.useContents { origin.x to origin.y }
        // Cuatro puntos por zona, contados desde la esquina de la marca (iOS 11).
        val zones = a.quadrilateralPoints?.mapNotNull { (it as? NSValue)?.CGPointValue?.useContents { x to y } }.orEmpty().chunked(4).filter { it.size == 4 }.map { q ->
            val l = q.minOf { it.first }; val b = q.minOf { it.second }; val w = q.maxOf { it.first } - l; val h = q.maxOf { it.second } - b
            // La franja del medio, a lo largo de lo escrito: la zona entera puede rozar la línea de al lado. En una página girada, las líneas van de abajo arriba.
            if (if (h > w * 3) true else if (w > h * 3) false else turned) listOf(x0 + l + w / 4, y0 + b, w / 2, h) else listOf(x0 + l, y0 + b + h / 4, w, h / 2)
        }.ifEmpty { listOf(a.bounds.useContents { listOf(origin.x, origin.y, size.width, size.height) }) }
        val found = zones.mapNotNull { (x, y, w, h) -> p.selectionForRect(CGRectMake(x, y, w, h)) }; val own = p.string.orEmpty()
        val text = found.mapNotNull { it.string }.joinToString(" ").split(' ', '\n', '\r', '\t').filter { it.isNotEmpty() }.joinToString(" "); if (text.isEmpty()) return null
        // Un sello que ocupa la página no repite la página entera.
        if (a.quadrilateralPoints.isNullOrEmpty() && text.length > 200 && text.length * 2 > own.length) return "sobre gran parte de la página"
        if (text.length > 60) return "«$text»"
        val first = found.firstOrNull { !it.string.isNullOrBlank() && it.numberOfTextRangesOnPage(p).toInt() > 0 }; val at = first?.rangeAtIndex(0.convert(), onPage = p)?.useContents { location.toLong() }?.takeIf { it in 0..own.length.toLong() }?.toInt() ?: 0
        val before = if (own.length == p.numberOfCharacters.toInt() && at in 1 until own.length) own.substring(maxOf(0, at - 120), at).split(' ', '\n', '\r', '\t').filter { it.isNotEmpty() }.takeLast(4).joinToString(" ") else ""
        return "«$text»" + if (before.isEmpty()) "" else " después de «$before»"
    }

    /** Pinta la página pequeña y en gris, y mira lo que hay fuera de su texto. Null si no se ha podido pintar. */
    private fun look(p: PDFPage, pw: Double, ph: Double, text: List<PageBox>): PageInk.Look? {
        if (pw <= 0.0 || ph <= 0.0) return null
        val w = PageInk.WIDTH; val h = (ph / pw * w).toInt(); if (h !in 8..w * 6) return null
        return paint(p, pw, ph, w, h) { _, gray -> PageInk.look(gray, w, h, text) }
    }
    /** Pinta la página en gris sobre blanco. */
    private fun <T> paint(p: PDFPage, pw: Double, ph: Double, w: Int, h: Int, use: (CGContextRef, ByteArray) -> T?): T? {
        val gray = ByteArray(w * h) { -1 }; val space = CGColorSpaceCreateDeviceGray()
        try { return gray.usePinned { m ->
            val c = CGBitmapContextCreate(m.addressOf(0), w.convert(), h.convert(), 8.convert(), w.convert(), space, CGImageAlphaInfo.kCGImageAlphaNone.value) ?: return@usePinned null
            try { CGContextScaleCTM(c, w / pw, h / ph); p.drawWithBox(kPDFDisplayBoxCropBox, toContext = c); use(c, gray) } finally { CGContextRelease(c) }
        } } finally { CGColorSpaceRelease(space) }
    }
}
