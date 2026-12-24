package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.convert
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectApplyAffineTransform
import platform.CoreGraphics.CGRectMake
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
import kotlin.math.abs

/** Todo en el propio iPhone, con PDFKit (iOS 11). El archivo solo se lee. */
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
            onPage(n, total); autoreleasepool { pages += doc.pageAtIndex(i.convert())?.let { page(it, n) } ?: PageText(n, PageOrigin.UNREAD, emptyList()) }
        }
        return PagedRead.Ok(PagedDoc(pages))
    }

    private fun page(p: PDFPage, n: Int): PageText {
        val (w, h) = p.boundsForBox(kPDFDisplayBoxCropBox).useContents { size.width to size.height }
        val turned = ((p.rotation.toInt() % 360) + 360) % 180 != 0; val pw = if (turned) h else w; val ph = if (turned) w else h
        // De las medidas del PDF, que empiezan abajo y no cuentan el giro, a las de lo que se ve.
        val t = p.transformForBox(kPDFDisplayBoxCropBox)
        fun box(r: CValue<CGRect>): PageBox? = if (pw <= 0.0 || ph <= 0.0) null else CGRectApplyAffineTransform(r, t).useContents {
            PageBox((origin.x / pw).toFloat(), (1 - (origin.y + size.height) / ph).toFloat(), (size.width / pw).toFloat(), (size.height / ph).toFloat()).takeIf { listOf(it.left, it.top, it.width, it.height).all { v -> v.isFinite() } } }
        val own = p.string.orEmpty(); val chars = p.numberOfCharacters.toInt()
        // Con un tramo vacío, PDFKit lanza una excepción.
        val cut = if (chars > 0) p.selectionForRange(NSMakeRange(0.convert(), chars.convert()))?.selectionsByLine()?.mapNotNull { it as? PDFSelection }.orEmpty().map { PageLine(it.string.orEmpty(), box(it.boundsForPage(p))) } else emptyList()
        fun bare(s: String) = s.filterNot { it.isWhitespace() }
        // Si las líneas no suman el texto de la página, manda el texto: mejor sin posición que sin una palabra.
        val lines = if (bare(cut.joinToString("") { it.text }) == bare(own)) cut else own.split('\n').map { PageLine(it.trimEnd('\r')) }
        val marks = p.annotations.mapNotNull { it as? PDFAnnotation }; val notes = marks.mapNotNull { a -> note(p, a)?.let { PageLine(it, box(a.bounds), note = true) } }
        // Solo tapan los campos y los textos escritos encima: una nota alrededor de una imagen no la ha leído.
        val written = marks.filter { kind(it) == "Widget" || kind(it) == "FreeText" }.filter { note(p, it) != null }.mapNotNull { box(it.bounds) }
        return DocPages.page(n, lines + notes, look(p, pw, ph, words(p, own, chars, cut.mapNotNull { it.box }, ::box) + written))
    }

    /** Dónde está cada palabra: con la caja de la línea entera, una imagen en medio parecería leída. Si las cajas no caen en sus líneas, valen las de las líneas. */
    private fun words(p: PDFPage, own: String, chars: Int, lines: List<PageBox>, box: (CValue<CGRect>) -> PageBox?): List<PageBox> {
        if (own.length != chars) return lines; val out = ArrayList<PageBox>(); var i = 0; var bad = 0
        while (i < own.length) {
            if (own[i].isWhitespace()) { i++; continue }; val s = i; while (i < own.length && !own[i].isWhitespace()) i++
            val a = box(p.characterBoundsAtIndex(s.convert())); val b = box(p.characterBoundsAtIndex((i - 1).convert())); if (a == null || b == null) { bad++; continue }
            val x = minOf(a.left, b.left); val y = minOf(a.top, b.top); val w = PageBox(x, y, maxOf(a.left + a.width, b.left + b.width) - x, maxOf(a.top + a.height, b.top + b.height) - y)
            val cx = w.left + w.width / 2; val cy = w.top + w.height / 2
            if (lines.any { l -> abs(cy - l.top - l.height / 2) <= l.height && cx >= l.left - 0.01f && cx <= l.left + l.width + 0.01f }) out += w else bad++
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
        val gray = ByteArray(w * h) { -1 }; val space = CGColorSpaceCreateDeviceGray()
        val done = gray.usePinned { m ->
            val c = CGBitmapContextCreate(m.addressOf(0), w.convert(), h.convert(), 8.convert(), w.convert(), space, CGImageAlphaInfo.kCGImageAlphaNone.value) ?: return@usePinned false
            CGContextScaleCTM(c, w / pw, h / ph); p.drawWithBox(kPDFDisplayBoxCropBox, toContext = c); CGContextRelease(c); true
        }
        CGColorSpaceRelease(space); return if (done) PageInk.look(gray, w, h, text) else null
    }
}
