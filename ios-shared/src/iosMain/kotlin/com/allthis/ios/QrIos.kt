package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeCode128Code
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.Vision.VNBarcodeObservation
import platform.Vision.VNBarcodeSymbologyEAN13
import platform.Vision.VNBarcodeSymbologyEAN8
import platform.Vision.VNBarcodeSymbologyUPCE
import platform.Vision.VNDetectBarcodesRequest
import platform.Vision.VNImageRequestHandler
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreImage.CIDetector
import platform.CoreImage.CIDetectorAccuracy
import platform.CoreImage.CIDetectorAccuracyHigh
import platform.CoreImage.CIDetectorTypeQRCode
import platform.CoreImage.CIImage
import platform.CoreImage.CIQRCodeFeature
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.writeToURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UIPasteboard
import platform.UIKit.UIRectFill
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.Foundation.NSSelectorFromString

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object QrDevice {
    private var scanner: ScannerController? = null
    private var photoDelegate: PhotoDelegate? = null

    actual fun scan(onResult: (String?, String?) -> Unit) {
        when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
            AVAuthorizationStatusAuthorized -> present(onResult)
            AVAuthorizationStatusNotDetermined -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { ok ->
                dispatch_async(dispatch_get_main_queue()) { if (ok) present(onResult) else onResult(null, "Sin permiso de cámara.") }
            }
            else -> onResult(null, "Sin permiso de cámara. Actívalo en Ajustes del iPhone (en LiveContainer, si usas LiveContainer). También puedes leer el código desde una foto.")
        }
    }

    private fun present(onResult: (String?, String?) -> Unit) {
        val c = ScannerController { text, err -> scanner = null; onResult(text, err) }
        if (!c.ready) { onResult(null, "No se pudo abrir la cámara."); return }
        scanner = c
        c.modalPresentationStyle = UIModalPresentationFullScreen
        BackupFiles.top()?.presentViewController(c, animated = true, completion = null)
    }

    actual fun fromPhoto(onResult: (String?, String?) -> Unit) {
        val config = PHPickerConfiguration().apply { filter = PHPickerFilter.imagesFilter; selectionLimit = 1 }
        val picker = PHPickerViewController(configuration = config)
        val d = PhotoDelegate { text, err -> photoDelegate = null; onResult(text, err) }
        photoDelegate = d
        picker.delegate = d
        BackupFiles.top()?.presentViewController(picker, animated = true, completion = null)
    }

    actual fun shareImage(matrix: Array<BooleanArray>, fileName: String) {
        val scale = 12.0; val margin = 4
        val n = matrix.size + margin * 2
        val renderer = UIGraphicsImageRenderer(size = CGSizeMake(n * scale, n * scale))
        val image = renderer.imageWithActions { _ ->
            UIColor.whiteColor.setFill(); UIRectFill(CGRectMake(0.0, 0.0, n * scale, n * scale))
            UIColor.blackColor.setFill()
            for (y in matrix.indices) for (x in matrix.indices) if (matrix[y][x]) UIRectFill(CGRectMake((x + margin) * scale, (y + margin) * scale, scale, scale))
        }
        val data = UIImagePNGRepresentation(image) ?: return
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + ShareNames.safe(fileName)) // 9-dic: una «/» en el nombre impedía escribirlo
        if (!data.writeToURL(url, atomically = true)) return
        BackupFiles.top()?.presentViewController(UIActivityViewController(activityItems = listOf(url), applicationActivities = null), animated = true, completion = null)
    }

    /** Busca un QR en una imagen con el detector de Core Image. */
    fun detect(data: NSData): String? {
        val ci = CIImage.imageWithData(data) ?: return null
        val det = CIDetector.detectorOfType(CIDetectorTypeQRCode, context = null, options = mapOf(CIDetectorAccuracy to CIDetectorAccuracyHigh)) ?: return null
        return det.featuresInImage(ci).firstNotNullOfOrNull { (it as? CIQRCodeFeature)?.messageString }
    }

    /** Comparador (17-dic): si no hay QR, busca un código de barras de producto (EAN-13, EAN-8, UPC) con Vision (iOS 11+). */
    fun detectBarcode(data: NSData): String? = runCatching {
        val req = VNDetectBarcodesRequest()
        req.symbologies = listOf(VNBarcodeSymbologyEAN13, VNBarcodeSymbologyEAN8, VNBarcodeSymbologyUPCE)
        val handler = VNImageRequestHandler(data = data, options = emptyMap<Any?, Any?>())
        if (!handler.performRequests(listOf(req), error = null)) return@runCatching null
        req.results?.firstNotNullOfOrNull { (it as? VNBarcodeObservation)?.payloadStringValue }
    }.getOrNull()

    private class PhotoDelegate(val done: (String?, String?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val r = didFinishPicking.firstOrNull() as? PHPickerResult ?: return done(null, null)
            r.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data: NSData?, _: NSError? ->
                val text = data?.let { detect(it) ?: detectBarcode(it) }
                dispatch_async(dispatch_get_main_queue()) { done(text, if (text == null) "No se encontró ningún código QR ni de barras en la foto." else null) }
            }
        }
    }

    private class ScannerController(val done: (String?, String?) -> Unit) : UIViewController(nibName = null, bundle = null), AVCaptureMetadataOutputObjectsDelegateProtocol {
        private val session = AVCaptureSession()
        private var finished = false
        val ready: Boolean

        init {
            val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
            val input = device?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, error = null) }
            ready = input != null && session.canAddInput(input)
            if (ready) {
                session.addInput(input!!)
                val out = AVCaptureMetadataOutput()
                if (session.canAddOutput(out)) {
                    session.addOutput(out)
                    out.setMetadataObjectsDelegate(this, queue = dispatch_get_main_queue())
                    val wanted = listOf(AVMetadataObjectTypeQRCode, AVMetadataObjectTypeEAN13Code, AVMetadataObjectTypeEAN8Code, AVMetadataObjectTypeUPCECode, AVMetadataObjectTypeCode128Code)
                    out.metadataObjectTypes = wanted.filter { it in out.availableMetadataObjectTypes }
                }
            }
        }

        override fun viewDidLoad() {
            super.viewDidLoad()
            view.backgroundColor = UIColor.blackColor
            val preview = AVCaptureVideoPreviewLayer(session = session).apply { videoGravity = AVLayerVideoGravityResizeAspectFill; frame = view.bounds }
            view.layer.addSublayer(preview)
            val b = UIButton.buttonWithType(UIButtonTypeSystem)
            b.setTitle("Cancelar", forState = UIControlStateNormal)
            b.setTitleColor(UIColor.whiteColor, forState = UIControlStateNormal)
            b.titleLabel?.font = UIFont.boldSystemFontOfSize(20.0)
            b.backgroundColor = UIColor.blackColor.colorWithAlphaComponent(0.55)
            b.layer.cornerRadius = 22.0
            val h = view.bounds.useContents { size.height }
            b.setFrame(CGRectMake(24.0, h - 110.0, 160.0, 48.0))
            b.addTarget(this, action = NSSelectorFromString("cancel"), forControlEvents = UIControlEventTouchUpInside)
            view.addSubview(b)
            dispatch_async(dispatch_get_global_queue(0, 0u)) { session.startRunning() }
        }

        override fun viewDidLayoutSubviews() {
            super.viewDidLayoutSubviews()
            view.layer.sublayers?.firstOrNull()?.let { (it as? AVCaptureVideoPreviewLayer)?.frame = view.bounds }
        }

        @ObjCAction fun cancel() = finish(null, null)

        private fun finish(text: String?, err: String?) {
            if (finished) return
            finished = true
            session.stopRunning()
            dismissViewControllerAnimated(true) { done(text, err) }
        }

        override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
            val code = didOutputMetadataObjects.firstNotNullOfOrNull { (it as? AVMetadataMachineReadableCodeObject)?.stringValue } ?: return
            finish(code, null)
        }
    }
}


actual object Clipboard {
    actual fun copy(text: String) { UIPasteboard.generalPasteboard.string = text }

    // UIPasteboard con caducidad y «solo local»: iOS lo borra solo y no lo pasa a otros dispositivos.
    actual fun copySensitive(text: String, seconds: Int) {
        val expires = NSDate.dateWithTimeIntervalSinceNow(seconds.toDouble())
        UIPasteboard.generalPasteboard.setItems(
            listOf(mapOf<Any?, Any?>("public.utf8-plain-text" to text)),
            options = mapOf<Any?, Any?>(platform.UIKit.UIPasteboardOptionExpirationDate to expires, platform.UIKit.UIPasteboardOptionLocalOnly to true),
        )
    }
}
