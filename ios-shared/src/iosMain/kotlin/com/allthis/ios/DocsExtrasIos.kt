package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSFileManager
import platform.Foundation.NSMutableData
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFDocumentOwnerPasswordOption
import platform.PDFKit.PDFDocumentUserPasswordOption
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.NSParagraphStyleAttributeName
import platform.UIKit.NSMutableParagraphStyle
import platform.UIKit.NSLineBreakByWordWrapping
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIScreen
import platform.UIKit.boundingRectWithSize
import platform.UIKit.drawInRect
import platform.UIKit.NSStringDrawingUsesLineFragmentOrigin
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/**
 * Modo «Enseñar» en el iPhone: `UIScreen.brightness` al máximo e `idleTimerDisabled` mientras dura. Al dejar de estar activa la
 * app (segundo plano, Centro de control) se devuelve el brillo de antes; al volver, se pone otra vez al máximo si sigue enseñando.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object ScreenShow {
    private var saved: Double? = null
    private var active = false
    private var observers: List<Any> = emptyList()

    private fun apply() {
        if (saved == null) saved = UIScreen.mainScreen.brightness
        UIScreen.mainScreen.brightness = 1.0
        com.allthis.ios.data.Awake.hold(this)
    }

    private fun restore() {
        saved?.let { UIScreen.mainScreen.brightness = it }
        saved = null
        com.allthis.ios.data.Awake.drop(this)
    }

    actual fun start() {
        active = true
        apply()
        if (observers.isEmpty()) {
            val nc = NSNotificationCenter.defaultCenter
            val q = NSOperationQueue.mainQueue
            observers = listOf(
                nc.addObserverForName(UIApplicationWillResignActiveNotification, `object` = null, queue = q) { _ -> restore() },
                nc.addObserverForName(UIApplicationDidBecomeActiveNotification, `object` = null, queue = q) { _ -> if (active) apply() },
            )
        }
    }

    actual fun stop() {
        active = false
        restore()
        val nc = NSNotificationCenter.defaultCenter
        observers.forEach { nc.removeObserver(it) }
        observers = emptyList()
    }

    actual fun pages(bytes: ByteArray, mime: String, onResult: (List<ByteArray>?, String?) -> Unit) {
        // La escala de la pantalla se lee aquí, en el hilo principal (UIKit), antes de pasar al de fondo.
        val screen = UIScreen.mainScreen.scale
        dispatch_async(dispatch_get_global_queue(0L, 0u)) {
            val r = runCatching { if (mime == "application/pdf") pdfPages(bytes, screen) else imagePage(bytes) }.getOrNull()
            dispatch_async(dispatch_get_main_queue()) {
                if (r.isNullOrEmpty()) onResult(null, if (mime == "application/pdf") "No se pudo abrir el PDF (¿tiene contraseña?)." else "No se pudo abrir la imagen.")
                else onResult(r, null)
            }
        }
    }

    /**
     * Cada página como PNG de unos [ShowMode.PAGE_PIXELS] px de lado largo **en píxeles** (9-dic, revisión). `thumbnailOfSize`
     * devuelve la imagen a la escala de la pantalla (×3): por eso se pide el tamaño dividido por [screen] ([ShowMode.pageRequest]).
     * Si una versión de iOS la diera a escala 1 y quedara pequeña, se vuelve a pedir a tamaño completo (nunca por encima del objetivo).
     */
    private fun pdfPages(bytes: ByteArray, screen: Double): List<ByteArray>? {
        val doc = PDFDocument(data = bytes.toNSData()) ?: return null
        if (doc.isLocked) return null
        val out = mutableListOf<ByteArray>()
        for (i in 0 until doc.pageCount.toInt().coerceAtMost(ShowMode.MAX_PAGES)) autoreleasepool {
            val page = doc.pageAtIndex(i.toULong()) ?: return@autoreleasepool
            val (w, h) = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents { this.size.width to this.size.height }
            val (rw, rh) = ShowMode.pageRequest(w, h, screen)
            var img = page.thumbnailOfSize(CGSizeMake(rw, rh), forBox = kPDFDisplayBoxMediaBox)
            val px = img.size.useContents { maxOf(this.width, this.height) } * img.scale
            if (screen > 1.0 && px < ShowMode.PAGE_PIXELS * 0.6)
                img = page.thumbnailOfSize(CGSizeMake(rw * screen, rh * screen), forBox = kPDFDisplayBoxMediaBox)
            UIImagePNGRepresentation(img)?.toByteArray()?.let { out += it }
        }
        return out
    }

    /** Una imagen (JPEG, PNG, HEIC…) pasada a PNG, que Compose sabe dibujar. */
    private fun imagePage(bytes: ByteArray): List<ByteArray>? {
        val img = UIImage(data = bytes.toNSData()) ?: return null
        return listOfNotNull(UIImagePNGRepresentation(img)?.toByteArray())
    }
}

/**
 * PDF del plan «He perdido el iPhone»: se dibuja con UIKit (texto real, A4) y se guarda con contraseña con PDFKit
 * (`PDFDocumentUserPasswordOption` y `PDFDocumentOwnerPasswordOption`). El archivo temporal se borra enseguida.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object PlanPdf {
    private const val W = 595.0
    private const val H = 842.0
    private const val MARGIN = 48.0

    actual fun build(doc: PlanDoc, password: String): ByteArray? {
        val data = NSMutableData()
        val bounds = CGRectMake(0.0, 0.0, W, H)
        UIGraphicsBeginPDFContextToData(data, bounds, null)
        var y = MARGIN
        fun newPage() { UIGraphicsBeginPDFPageWithInfo(bounds, null); y = MARGIN }
        val para = NSMutableParagraphStyle().apply { setLineBreakMode(NSLineBreakByWordWrapping) }
        val ink = UIColor(red = 0.1, green = 0.12, blue = 0.2, alpha = 1.0)
        val soft = UIColor(red = 0.35, green = 0.37, blue = 0.45, alpha = 1.0)
        fun draw(text: String, font: UIFont, color: UIColor, gapAfter: Double, indent: Double = 0.0) {
            val attrs = mapOf<Any?, Any?>(NSFontAttributeName to font, NSForegroundColorAttributeName to color, NSParagraphStyleAttributeName to para)
            val s = NSString.create(string = text)
            val width = W - 2 * MARGIN - indent
            val h = s.boundingRectWithSize(CGSizeMake(width, 10_000.0), options = NSStringDrawingUsesLineFragmentOrigin, attributes = attrs, context = null)
                .useContents { this.size.height }
            if (y + h > H - MARGIN) newPage()
            s.drawInRect(CGRectMake(MARGIN + indent, y, width, h + 2), withAttributes = attrs)
            y += h + gapAfter
        }
        newPage()
        draw(doc.title, UIFont.boldSystemFontOfSize(22.0), ink, 6.0)
        draw(doc.subtitle, UIFont.systemFontOfSize(11.0), soft, 16.0)
        for (s in doc.sections) {
            if (y > H - MARGIN - 60) newPage()
            draw(s.heading, UIFont.boldSystemFontOfSize(14.0), ink, 6.0)
            s.lines.forEach { draw("•  $it", UIFont.systemFontOfSize(11.5), ink, 4.0, indent = 8.0) }
            y += 10.0
        }
        draw(doc.footer, UIFont.italicSystemFontOfSize(9.5), soft, 0.0)
        UIGraphicsEndPDFContext()

        val pdf = PDFDocument(data = data) ?: return null
        val tmp = NSTemporaryDirectory() + "plan-" + NSUUID().UUIDString + ".pdf"
        val url = NSURL.fileURLWithPath(tmp)
        val ok = pdf.writeToURL(url, withOptions = mapOf<Any?, Any?>(PDFDocumentUserPasswordOption to password, PDFDocumentOwnerPasswordOption to password))
        val out = if (ok) NSData.dataWithContentsOfURL(url)?.toByteArray() else null
        NSFileManager.defaultManager.removeItemAtPath(tmp, error = null)
        return out
    }
}
