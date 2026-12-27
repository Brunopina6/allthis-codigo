package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSSortDescriptor
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.valueForKey
import platform.Foundation.writeToURL
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAsset
import platform.Photos.PHAssetBurstSelectionTypeAutoPick
import platform.Photos.PHAssetBurstSelectionTypeUserPick
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAssetCollection
import platform.Photos.PHAssetCollectionChangeRequest
import platform.Photos.PHAssetCollectionSubtypeAlbumRegular
import platform.Photos.PHAssetCollectionSubtypeSmartAlbumScreenshots
import platform.Photos.PHAssetCollectionTypeAlbum
import platform.Photos.PHAssetCollectionTypeSmartAlbum
import platform.Photos.PHAssetMediaSubtypePhotoScreenshot
import platform.Photos.PHAssetMediaTypeVideo
import platform.Photos.PHAssetResource
import platform.Photos.PHAssetResourceManager
import platform.Photos.PHAssetResourceRequestOptions
import platform.Photos.PHAssetResourceTypePhoto
import platform.Photos.PHAssetResourceTypeVideo
import platform.Photos.PHAuthorizationStatus
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusDenied
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHAuthorizationStatusRestricted
import platform.Photos.PHFetchOptions
import platform.Photos.PHFetchResult
import platform.Photos.PHImageContentModeAspectFill
import platform.Photos.PHImageContentModeAspectFit
import platform.Photos.PHImageManager
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHImageRequestOptionsDeliveryModeHighQualityFormat
import platform.Photos.PHImageRequestOptionsResizeModeFast
import platform.Photos.PHPhotoLibrary
import platform.Photos.PHPhotosErrorDomain
import platform.Photos.PHPhotosErrorUserCancelled
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.Vision.VNFeaturePrintObservation
import platform.Vision.VNGenerateImageFeaturePrintRequest
import platform.Vision.VNGenerateImageFeaturePrintRequestRevision2
import platform.Vision.VNImageRequestHandler
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_SEC
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time

/**
 * Fototeca con PhotoKit y Vision (plan 3.7: Limpiar Fotos y capturas nuevas al abrir). Solo lee metadatos, miniaturas y, para las
 * candidatas a duplicado, los bytes del original (sin descargar de iCloud). Borrar lo hace iOS con su propia alerta
 * (`deleteAssets` dentro de `performChanges`) y lo borrado va a «Eliminado».
 *
 * Fuentes: https://developer.apple.com/documentation/photokit/phassetchangerequest/deleteassets(_:) ,
 * https://developer.apple.com/documentation/photokit/phassetresourcemanager/requestdata(for:options:datareceivedhandler:completionhandler:) ,
 * https://developer.apple.com/documentation/vision/vngenerateimagefeatureprintrequest y
 * https://developer.apple.com/documentation/vision/vnfeatureprintobservation/computedistance(_:to:)
 */
@OptIn(ExperimentalForeignApi::class)
actual object PhotoLibrary {
    private val keys = listOf("NSPhotoLibraryUsageDescription")
    private fun main(f: () -> Unit) = dispatch_async(dispatch_get_main_queue(), f)
    private var exported = 0

    private fun map(s: PHAuthorizationStatus): PhotoAccess = when (s) {
        PHAuthorizationStatusAuthorized -> PhotoAccess.FULL
        PHAuthorizationStatusLimited -> PhotoAccess.LIMITED
        PHAuthorizationStatusDenied -> PhotoAccess.DENIED
        PHAuthorizationStatusRestricted -> PhotoAccess.RESTRICTED
        else -> PhotoAccess.NOT_ASKED
    }

    actual fun status(): PhotoAccess = map(PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite))

    actual fun blocked(): String? = if (status() != PhotoAccess.NOT_ASKED) null else HostApp.missing(keys, "Fotos")

    actual fun requestAccess(onResult: (PhotoAccess) -> Unit) {
        if (blocked() != null) return onResult(status())
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelReadWrite) { s -> main { onResult(map(s)) } }
    }

    private fun granted() = status().let { it == PhotoAccess.FULL || it == PhotoAccess.LIMITED }

    /**
     * [allBursts] (revisión 10-dic): con `includeAllBurstAssets` = true salen TODAS las fotos de cada ráfaga. Por defecto (false) iOS
     * solo devuelve la representativa y las que eligió la persona, así que «Ráfagas» agruparía justo las que hay que conservar.
     * Fuente: https://developer.apple.com/documentation/photos/phfetchoptions/includeallburstassets
     */
    private fun newestFirst(limit: Int, allBursts: Boolean = false): PHFetchOptions = PHFetchOptions().apply {
        sortDescriptors = listOf(NSSortDescriptor(key = "creationDate", ascending = false))
        if (limit > 0) fetchLimit = limit.toULong()
        if (allBursts) includeAllBurstAssets = true
    }

    private fun assetsOf(r: PHFetchResult): List<PHAsset> = (0 until r.count.toInt()).mapNotNull { r.objectAtIndex(it.toULong()) as? PHAsset }

    /** Tamaño del original: `fileSize` no es API pública documentada; solo se lee si el recurso lo tiene (si no, 0 = no se sabe). */
    private fun bytesOf(a: PHAsset): Long {
        val res = original(a) ?: return 0
        if (!res.respondsToSelector(NSSelectorFromString("fileSize"))) return 0
        return (runCatching { res.valueForKey("fileSize") }.getOrNull() as? NSNumber)?.longLongValue ?: 0
    }

    private fun original(a: PHAsset): PHAssetResource? {
        val list = PHAssetResource.assetResourcesForAsset(a).mapNotNull { it as? PHAssetResource }
        val want = if (a.mediaType == PHAssetMediaTypeVideo) PHAssetResourceTypeVideo else PHAssetResourceTypePhoto
        return list.firstOrNull { it.type == want } ?: list.firstOrNull()
    }

    private fun meta(a: PHAsset, withBytes: Boolean): PhotoMeta {
        val sel = a.burstSelectionTypes
        return PhotoMeta(
            id = a.localIdentifier,
            video = a.mediaType == PHAssetMediaTypeVideo,
            created = a.creationDate?.let { (it.timeIntervalSince1970 * 1000).toLong() } ?: 0,
            width = a.pixelWidth.toInt(),
            height = a.pixelHeight.toInt(),
            bytes = if (withBytes) bytesOf(a) else 0,
            seconds = a.duration,
            screenshot = (a.mediaSubtypes and PHAssetMediaSubtypePhotoScreenshot) != 0uL,
            burstId = a.burstIdentifier,
            burstPick = (sel and (PHAssetBurstSelectionTypeUserPick or PHAssetBurstSelectionTypeAutoPick)) != 0uL,
            favorite = a.isFavorite(),
            burstUserPick = (sel and PHAssetBurstSelectionTypeUserPick) != 0uL,
            burstRepresentative = a.representsBurst,
        )
    }

    actual fun assets(max: Int): List<PhotoMeta> {
        if (!granted()) return emptyList()
        val out = ArrayList<PhotoMeta>()
        val r = PHAsset.fetchAssetsWithOptions(newestFirst(max, allBursts = true))
        for (i in 0 until r.count.toInt()) autoreleasepool {
            (r.objectAtIndex(i.toULong()) as? PHAsset)?.let { out += meta(it, withBytes = true) }
        }
        return out
    }

    actual fun screenshotsSince(sinceMs: Long, max: Int): List<PhotoMeta> {
        if (!granted()) return emptyList()
        val album = PHAssetCollection.fetchAssetCollectionsWithType(PHAssetCollectionTypeSmartAlbum, subtype = PHAssetCollectionSubtypeSmartAlbumScreenshots, options = null)
            .firstObject as? PHAssetCollection ?: return emptyList()
        val r = PHAsset.fetchAssetsInAssetCollection(album, options = newestFirst(max.coerceAtLeast(1) * 4))
        val out = ArrayList<PhotoMeta>()
        for (a in assetsOf(r)) {
            val m = meta(a, withBytes = false)
            if (m.created <= sinceMs) break
            out += m
            if (out.size >= max) break
        }
        return out.reversed()
    }

    actual fun sha256(id: String): String? {
        val a = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(id), options = null).firstObject as? PHAsset ?: return null
        val res = original(a) ?: return null
        val digest = Sha256Stream()
        val opts = PHAssetResourceRequestOptions().apply { networkAccessAllowed = false }
        val sem = dispatch_semaphore_create(0)
        var ok = false
        PHAssetResourceManager.defaultManager().requestDataForAssetResource(res, options = opts, dataReceivedHandler = { chunk: NSData? ->
            chunk?.let { digest.update(it.toByteArray()) }
        }, completionHandler = { err: NSError? -> ok = err == null; dispatch_semaphore_signal(sem) })
        // Un original grande tarda; si en 2 minutos no ha terminado, se da por ilegible.
        dispatch_semaphore_wait(sem, dispatch_time(DISPATCH_TIME_NOW, 120L * NSEC_PER_SEC.toLong()))
        return if (ok) digest.hex() else null
    }

    /** Imagen reducida, en el hilo que llama (síncrona), sin descargar de iCloud. */
    private fun image(a: PHAsset, side: Double, fill: Boolean): UIImage? {
        val opts = PHImageRequestOptions().apply {
            synchronous = true; networkAccessAllowed = false
            deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat; resizeMode = PHImageRequestOptionsResizeModeFast
        }
        var out: UIImage? = null
        PHImageManager.defaultManager().requestImageForAsset(a, targetSize = CGSizeMake(side, side),
            contentMode = if (fill) PHImageContentModeAspectFill else PHImageContentModeAspectFit, options = opts) { img, _ -> out = img }
        return out
    }

    private fun featurePrint(a: PHAsset): VNFeaturePrintObservation? {
        val cg = image(a, 512.0, fill = false)?.CGImage ?: return null
        val req = VNGenerateImageFeaturePrintRequest()
        // Revisión fija: las distancias de revisiones distintas no se pueden comparar.
        req.revision = VNGenerateImageFeaturePrintRequestRevision2
        val handler = VNImageRequestHandler(cGImage = cg, options = emptyMap<Any?, Any?>())
        if (!handler.performRequests(listOf(req), error = null)) return null
        return req.results?.firstOrNull() as? VNFeaturePrintObservation
    }

    actual fun distances(ids: List<String>, cancelled: () -> Boolean, progress: (Int) -> Unit): List<Double?> {
        if (ids.size < 2) return emptyList()
        val byId = assetsOf(PHAsset.fetchAssetsWithLocalIdentifiers(ids, options = null)).associateBy { it.localIdentifier }
        val out = ArrayList<Double?>(ids.size - 1)
        var prev: VNFeaturePrintObservation? = null
        for ((i, id) in ids.withIndex()) {
            if (cancelled()) return out + List(ids.size - 1 - out.size) { null }
            autoreleasepool {
                val cur = byId[id]?.let { runCatching { featurePrint(it) }.getOrNull() }
                if (i > 0) {
                    val p = prev
                    out += if (p == null || cur == null) null else memScoped {
                        val d = alloc<FloatVar>()
                        if (p.computeDistance(d.ptr, toFeaturePrintObservation = cur, error = null)) d.value.toDouble() else null
                    }
                }
                prev = cur
            }
            progress(i + 1)
        }
        return out
    }

    actual fun thumbnail(id: String, onResult: (ByteArray?) -> Unit) {
        val a = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(id), options = null).firstObject as? PHAsset ?: return onResult(null)
        val opts = PHImageRequestOptions().apply {
            networkAccessAllowed = false; deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat; resizeMode = PHImageRequestOptionsResizeModeFast
        }
        PHImageManager.defaultManager().requestImageForAsset(a, targetSize = CGSizeMake(240.0, 240.0), contentMode = PHImageContentModeAspectFill, options = opts) { img, _ ->
            val bytes = img?.let { UIImageJPEGRepresentation(it, 0.7) }?.toByteArray()
            main { onResult(bytes) }
        }
    }

    actual fun exportImage(id: String, onResult: (String?, String?) -> Unit) {
        val a = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(id), options = null).firstObject as? PHAsset
            ?: return onResult(null, "La captura ya no está en Fotos.")
        val opts = PHImageRequestOptions().apply {
            networkAccessAllowed = false; deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat; resizeMode = PHImageRequestOptionsResizeModeFast
        }
        val n = ++exported
        PHImageManager.defaultManager().requestImageForAsset(a, targetSize = CGSizeMake(2400.0, 2400.0), contentMode = PHImageContentModeAspectFit, options = opts) { img, _ ->
            // Se vuelve a codificar: el JPEG nuevo no lleva ubicación ni datos de la cámara.
            val jpg = img?.let { UIImageJPEGRepresentation(it, 0.92) }
            val path = Device.tempFolder() + "/captura-$n.jpg"
            val ok = jpg?.writeToURL(NSURL.fileURLWithPath(path), atomically = true) == true; if (ok) lockAway(path)
            main { if (ok) onResult(path, null) else onResult(null, "No se pudo copiar la captura (¿está solo en iCloud?).") }
        }
    }

    actual fun delete(ids: List<String>, onResult: (Boolean, String?) -> Unit) {
        if (ids.isEmpty()) return onResult(true, null)
        if (status() != PhotoAccess.FULL && status() != PhotoAccess.LIMITED) return onResult(false, "Sin permiso de Fotos.")
        val assets = PHAsset.fetchAssetsWithLocalIdentifiers(ids, options = null)
        PHPhotoLibrary.sharedPhotoLibrary().performChanges({ PHAssetChangeRequest.deleteAssets(assets) }) { ok, err ->
            val msg = when {
                ok -> null
                err?.domain == PHPhotosErrorDomain && err?.code == PHPhotosErrorUserCancelled -> PhotoSweep.CANCELLED
                else -> "iOS no ha dejado borrarlas."
            }
            main { onResult(ok, msg) }
        }
    }

    actual fun addToAlbum(ids: List<String>, title: String, onResult: (Boolean, String?) -> Unit) {
        if (ids.isEmpty()) return onResult(true, null)
        val assets = PHAsset.fetchAssetsWithLocalIdentifiers(ids, options = null)
        val albums = PHAssetCollection.fetchAssetCollectionsWithType(PHAssetCollectionTypeAlbum, subtype = PHAssetCollectionSubtypeAlbumRegular, options = null)
        val existing = (0 until albums.count.toInt()).mapNotNull { albums.objectAtIndex(it.toULong()) as? PHAssetCollection }.firstOrNull { it.localizedTitle == title }
        PHPhotoLibrary.sharedPhotoLibrary().performChanges({
            val req = if (existing != null) PHAssetCollectionChangeRequest.changeRequestForAssetCollection(existing)
            else PHAssetCollectionChangeRequest.creationRequestForAssetCollectionWithTitle(title)
            req?.addAssets(assets)
        }) { ok, _ -> main { onResult(ok, if (ok) null else "No se pudo crear o usar el álbum «$title».") } }
    }
}
