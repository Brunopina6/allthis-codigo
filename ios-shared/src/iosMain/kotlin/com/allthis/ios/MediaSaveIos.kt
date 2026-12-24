package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.writeToURL
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetCreationRequest
import platform.Photos.PHAssetResourceTypePhoto
import platform.Photos.PHAssetResourceTypeVideo
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIPasteboard

/** Fotos con permiso solo para añadir (iOS 14) y portapapeles del iPhone. */
@OptIn(ExperimentalForeignApi::class)
internal actual object MediaSave {
    actual fun toPhotos(bytes: ByteArray, video: Boolean, done: (String?) -> Unit) = allowed(done) { save(bytes, video, done) }
    actual fun fileToPhotos(path: String, video: Boolean, done: (String?) -> Unit) = allowed(done) {
        PHPhotoLibrary.sharedPhotoLibrary().performChanges({ PHAssetCreationRequest.creationRequestForAsset().addResourceWithType(if (video) PHAssetResourceTypeVideo else PHAssetResourceTypePhoto, fileURL = NSURL.fileURLWithPath(path), options = null) }) { ok, _ -> done(if (ok) null else NO) }
    }

    private const val NO = "Fotos no ha podido guardarlo"

    private fun allowed(done: (String?) -> Unit, go: () -> Unit) {
        HostApp.missing(listOf("NSPhotoLibraryAddUsageDescription"), "Fotos")?.let { return done(it) }
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { st ->
            if (st != PHAuthorizationStatusAuthorized && st != PHAuthorizationStatusLimited) done("Sin permiso para guardar en Fotos. Se puede dar en Ajustes del iPhone, o usa «Compartir».")
            else go()
        }
    }

    private fun save(bytes: ByteArray, video: Boolean, done: (String?) -> Unit) {
        val data = bytes.toNSData()
        // El vídeo va por archivo: Fotos necesita su extensión. Se borra al terminar.
        val file = if (video) NSURL.fileURLWithPath(NSTemporaryDirectory() + NSUUID().UUIDString + ".mp4") else null
        if (file != null && !data.writeToURL(file, atomically = true)) return done("No hay sitio para preparar el vídeo")
        PHPhotoLibrary.sharedPhotoLibrary().performChanges({
            val r = PHAssetCreationRequest.creationRequestForAsset()
            if (file != null) r.addResourceWithType(PHAssetResourceTypeVideo, fileURL = file, options = null) else r.addResourceWithType(PHAssetResourceTypePhoto, data = data, options = null)
        }) { ok, _ ->
            if (file != null) NSFileManager.defaultManager.removeItemAtURL(file, error = null)
            done(if (ok) null else NO)
        }
    }

    actual fun copyImage(png: ByteArray) = UIPasteboard.generalPasteboard.setData(png.toNSData(), forPasteboardType = "public.png")
}
