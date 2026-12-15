@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.allthis.ios.data

import kotlinx.cinterop.BooleanVar
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.AVFAudio.AVAudioApplication
import platform.AVFAudio.AVAudioApplicationRecordPermissionDenied
import platform.AVFAudio.AVAudioApplicationRecordPermissionGranted
import platform.AVFAudio.AVAudioApplicationRecordPermissionUndetermined
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusDenied
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVAuthorizationStatusRestricted
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.CoreGraphics.CGRectInset
import platform.CoreLocation.CLAccuracyAuthorization
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.URLByAppendingPathComponent
import platform.Foundation.base64EncodedStringWithOptions
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.writeToURL
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFSpeechRecognizerAuthorizationStatus
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIColor
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIFont
import platform.UIKit.UILabel
import platform.UIKit.UISceneCaptureStateActive
import platform.UIKit.UIScreenCapturedDidChangeNotification
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowLevelAlert
import platform.UIKit.UIWindowScene
import platform.UIKit.endEditing
import platform.UIKit.secondaryLabelColor
import platform.UIKit.systemBackgroundColor
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNNotificationSettingDisabled
import platform.UserNotifications.UNNotificationSettingEnabled
import platform.UserNotifications.UNNotificationSettings
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_SEC
import platform.darwin.NSObject
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

// Inicio y ajustes en el iPhone (plan 3.6, 10-dic): centro de permisos, pantalla privada, carpeta del widget y BGAppRefreshTask.

private fun onMain(f: () -> Unit) = dispatch_async(dispatch_get_main_queue()) { f() }

// ───────────────────────────── Centro de permisos ─────────────────────────────

/** Solo lee estados (ninguna de estas llamadas enseña un aviso de iOS) salvo [requestLocation] y [requestCamera]. */
actual object PermissionProbe {
    private var locManager: CLLocationManager? = null
    private var locDelegate: LocDelegate? = null

    private fun locationState(m: CLLocationManager): PermState = when (m.authorizationStatus) {
        kCLAuthorizationStatusAuthorizedWhenInUse, kCLAuthorizationStatusAuthorizedAlways -> PermState.GRANTED
        kCLAuthorizationStatusDenied -> PermState.DENIED
        kCLAuthorizationStatusRestricted -> PermState.RESTRICTED
        kCLAuthorizationStatusNotDetermined -> PermState.NOT_ASKED
        else -> PermState.UNKNOWN
    }

    private fun cameraState(): PermState = when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
        AVAuthorizationStatusAuthorized -> PermState.GRANTED
        AVAuthorizationStatusDenied -> PermState.DENIED
        AVAuthorizationStatusRestricted -> PermState.RESTRICTED
        AVAuthorizationStatusNotDetermined -> PermState.NOT_ASKED
        else -> PermState.UNKNOWN
    }

    /** iOS 17: `AVAudioApplication.recordPermission` (el de `AVAudioSession` está obsoleto). */
    private fun microphoneState(): PermState = when (AVAudioApplication.sharedInstance.recordPermission) {
        AVAudioApplicationRecordPermissionGranted -> PermState.GRANTED
        AVAudioApplicationRecordPermissionDenied -> PermState.DENIED
        AVAudioApplicationRecordPermissionUndetermined -> PermState.NOT_ASKED
        else -> PermState.UNKNOWN
    }

    private fun speechState(): PermState = when (SFSpeechRecognizer.authorizationStatus()) {
        SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized -> PermState.GRANTED
        SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusDenied -> PermState.DENIED
        SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusRestricted -> PermState.RESTRICTED
        SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusNotDetermined -> PermState.NOT_ASKED
        else -> PermState.UNKNOWN
    }

    actual fun read(onResult: (PermSnapshot) -> Unit) {
        val m = CLLocationManager()
        val loc = locationState(m)
        val precise = if (loc == PermState.GRANTED) m.accuracyAuthorization == CLAccuracyAuthorization.CLAccuracyAuthorizationFullAccuracy else null
        val camera = runCatching { cameraState() }.getOrDefault(PermState.UNKNOWN)
        val mic = runCatching { microphoneState() }.getOrDefault(PermState.UNKNOWN)
        val speech = runCatching { speechState() }.getOrDefault(PermState.UNKNOWN)
        // `getNotificationSettings` no pregunta nada: dice lo que hay (también si los avisos urgentes están activados).
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { s: UNNotificationSettings? ->
            val notify = when (s?.authorizationStatus) {
                UNAuthorizationStatusAuthorized -> PermState.GRANTED
                UNAuthorizationStatusProvisional, UNAuthorizationStatusEphemeral -> PermState.LIMITED
                UNAuthorizationStatusDenied -> PermState.DENIED
                UNAuthorizationStatusNotDetermined -> PermState.NOT_ASKED
                else -> PermState.UNKNOWN
            }
            val ts = when (s?.timeSensitiveSetting) { UNNotificationSettingEnabled -> true; UNNotificationSettingDisabled -> false; else -> null }
            onMain { onResult(PermSnapshot(notify, ts, loc, precise, camera, mic, speech)) }
        }
    }

    actual fun requestLocation(onResult: (PermState) -> Unit) {
        val m = CLLocationManager()
        if (locationState(m) != PermState.NOT_ASKED) return onResult(locationState(m))
        val d = LocDelegate { s -> locManager = null; locDelegate = null; onResult(s) }
        locManager = m; locDelegate = d
        m.delegate = d
        m.requestWhenInUseAuthorization()
    }

    actual fun requestCamera(onResult: (PermState) -> Unit) {
        if (cameraState() != PermState.NOT_ASKED) return onResult(cameraState())
        AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { _ -> onMain { onResult(cameraState()) } }
    }

    actual fun requestMicrophone(onResult: (PermState) -> Unit) {
        if (microphoneState() != PermState.NOT_ASKED) return onResult(microphoneState())
        AVAudioApplication.requestRecordPermissionWithCompletionHandler { _ -> onMain { onResult(microphoneState()) } }
    }

    actual fun requestSpeech(onResult: (PermState) -> Unit) {
        if (speechState() != PermState.NOT_ASKED) return onResult(speechState())
        SFSpeechRecognizer.requestAuthorization { _ -> onMain { onResult(speechState()) } }
    }

    private class LocDelegate(val done: (PermState) -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {
        private var finished = false
        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            val s = locationState(manager)
            // iOS llama también al poner el delegado, con «sin decidir»: se espera a la respuesta de la persona.
            if (s == PermState.NOT_ASKED || finished) return
            finished = true
            done(s)
        }
    }
}

// ───────────────────────────── Pantalla privada ─────────────────────────────

/**
 * Tapa opaca en una ventana propia (nivel de alerta + 1, por encima de los diálogos de Compose) mientras la escena se graba o se
 * duplica: `UITraitCollection.sceneCaptureState == .active` (iOS 17). Se mira al activarse la app, con
 * `UIScreenCapturedDidChangeNotification` y cuando Swift avisa del cambio de rasgo (`registerForTraitChanges` en Shake.swift →
 * [screenCaptureChanged]). Al tapar se cierra el teclado (va en otra ventana, por encima).
 */
actual object ScreenGuard {
    private var enabled = false
    private var installed = false
    private var cover: UIWindow? = null

    actual fun set(on: Boolean) {
        enabled = on
        if (!installed) {
            installed = true
            val nc = NSNotificationCenter.defaultCenter
            val q = NSOperationQueue.mainQueue
            nc.addObserverForName(UIApplicationDidBecomeActiveNotification, `object` = null, queue = q) { _ -> refresh() }
            nc.addObserverForName(UIScreenCapturedDidChangeNotification, `object` = null, queue = q) { _ -> refresh() }
        }
        refresh()
    }

    private fun scene(): UIWindowScene? = UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene } as? UIWindowScene

    internal fun refresh() {
        val captured = scene()?.traitCollection?.sceneCaptureState == UISceneCaptureStateActive
        ScreenCaptureState._captured.value = captured
        if (PrivacyCoverLogic.mode(enabled, false, false, captured) == CoverMode.OPAQUE) show() else hide()
    }

    private fun show() {
        if (cover != null) return
        val s = scene() ?: return
        runCatching { TechLog.event("pantalla", "tapa", "grabacion") }
        UIApplication.sharedApplication.keyWindow?.endEditing(true)
        val w = UIWindow(windowScene = s)
        w.windowLevel = UIWindowLevelAlert + 1.0
        val vc = UIViewController()
        vc.view.backgroundColor = UIColor.systemBackgroundColor
        val label = UILabel()
        label.text = PrivacyCoverLogic.COVER_TEXT
        label.numberOfLines = 0
        label.textAlignment = NSTextAlignmentCenter
        label.textColor = UIColor.secondaryLabelColor
        label.font = UIFont.systemFontOfSize(17.0)
        label.setFrame(CGRectInset(vc.view.bounds, 32.0, 32.0))
        label.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        vc.view.addSubview(label)
        w.rootViewController = vc
        w.setHidden(false)
        cover = w
    }

    private fun hide() {
        cover?.setHidden(true)
        cover = null
    }
}

/** Lo llama Swift (Shake.swift) cuando cambia el rasgo de grabación de la escena. */
@Suppress("unused")
fun screenCaptureChanged() { onMain { ScreenGuard.refresh() } }

// ───────────────────────────── Carpeta del widget ─────────────────────────────

/** Selector de carpetas de iOS y escritura con marcador (bookmark) y acceso con ámbito de seguridad. */
actual object WidgetFolder {
    private var delegate: FolderDelegate? = null

    actual fun pick(onResult: (FolderPick?, String?) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder))
        val d = FolderDelegate { url ->
            delegate = null
            if (url == null) return@FolderDelegate onResult(null, null)
            val ok = url.startAccessingSecurityScopedResource()
            val bookmark = memScoped {
                val err = alloc<ObjCObjectVar<NSError?>>()
                url.bookmarkDataWithOptions(0u, includingResourceValuesForKeys = null, relativeToURL = null, error = err.ptr)
            }
            if (ok) url.stopAccessingSecurityScopedResource()
            if (bookmark == null) onResult(null, "iOS no ha dejado guardar el acceso a esa carpeta. Prueba con otra (por ejemplo, la de Scriptable en iCloud Drive).")
            else onResult(FolderPick(bookmark.base64EncodedStringWithOptions(0u), url.lastPathComponent ?: "Carpeta"), null)
        }
        delegate = d
        picker.delegate = d
        BackupFiles.top()?.presentViewController(picker, animated = true, completion = null)
            ?: run { delegate = null; onResult(null, "No se pudo abrir el selector de carpetas.") }
    }

    actual fun write(bookmark: String, fileName: String, text: String): FolderWrite = memScoped {
        val data = NSData.create(base64EncodedString = bookmark, options = 0u) ?: return@memScoped FolderWrite(false, error = "El acceso a la carpeta se ha perdido. Elígela otra vez.")
        val stale = alloc<BooleanVar>()
        val err = alloc<ObjCObjectVar<NSError?>>()
        val url = NSURL.URLByResolvingBookmarkData(data, options = 0u, relativeToURL = null, bookmarkDataIsStale = stale.ptr, error = err.ptr)
            ?: return@memScoped FolderWrite(false, error = "No se encuentra la carpeta elegida (¿se ha borrado o movido?). Elígela otra vez.")
        val ok = url.startAccessingSecurityScopedResource()
        try {
            val renewed = if (stale.value) url.bookmarkDataWithOptions(0u, includingResourceValuesForKeys = null, relativeToURL = null, error = null)
                ?.base64EncodedStringWithOptions(0u) else null
            val file = url.URLByAppendingPathComponent(fileName) ?: return@memScoped FolderWrite(false, error = "No se pudo preparar el archivo.")
            val bytes = NSString.create(string = text).dataUsingEncoding(NSUTF8StringEncoding) ?: return@memScoped FolderWrite(false, error = "No se pudo preparar el archivo.")
            if (bytes.writeToURL(file, atomically = true)) FolderWrite(true, renewed)
            else FolderWrite(false, renewed, "iOS no ha dejado escribir en esa carpeta. Si usas LiveContainer, revisa «Fix File Picker» (y deja apagado «(Legacy) Fix File Picker»).")
        } finally {
            if (ok) url.stopAccessingSecurityScopedResource()
        }
    }

    private class FolderDelegate(val done: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = done(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(null)
    }
}

// ───────────────────────────── BGAppRefreshTask (modo B) ─────────────────────────────

actual object BgScheduler {
    internal var ok = false
    internal var why: String? = "sin-registrar"

    actual fun registered(): Boolean = ok
    actual fun reason(): String? = if (ok) null else why

    actual fun schedule(earliestMs: Long): String? {
        if (!ok) return why
        val req = BGAppRefreshTaskRequest(identifier = BackgroundRefresh.ID)
        req.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(((earliestMs - Store.now()).coerceAtLeast(0) / 1000).toDouble())
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (BGTaskScheduler.sharedScheduler.submitTaskRequest(req, err.ptr)) null
            else err.value?.let { "${it.domain} ${it.code}" } ?: "rechazada"
        }
    }
}

/**
 * Lo llama Swift (AppDelegate, `didFinishLaunchingWithOptions`): Apple pide registrar las tareas antes de que termine de abrirse
 * la app. Solo instalada directamente y si el Info.plist declara el identificador y el modo «fetch»; dentro de LiveContainer nunca
 * (LiveContainer no las registra y registrarla sin declararla cerraría la app).
 */
@Suppress("unused")
fun registerBackgroundTasks() {
    val h = runCatching { HostEnv.info() }.getOrNull() ?: return
    fun list(key: String) = (NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
    val reason = BackgroundRefresh.canRegister(h, list("BGTaskSchedulerPermittedIdentifiers"), list("UIBackgroundModes"))
    if (reason != null) { BgScheduler.why = reason; runCatching { TechLog.event("fondo", "no-registrado", reason) }; return }
    val ok = BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(BackgroundRefresh.ID, usingQueue = null) { task -> task?.let(::runRefresh) }
    BgScheduler.ok = ok
    BgScheduler.why = if (ok) null else "registro-rechazado"
    runCatching { TechLog.event("fondo", if (ok) "registrado" else "no-registrado") }
    if (ok) {
        BgScheduler.schedule(Store.now() + BackgroundRefresh.GAP_MS)
        // Al salir de la app se vuelve a pedir (Apple lo recomienda así); el widget lo pone al día App.kt al salir.
        Biometrics.onBackground { BgScheduler.schedule(Store.now() + BackgroundRefresh.GAP_MS) }
    }
}

private fun afterSeconds(s: Int, f: () -> Unit) =
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (s.toULong() * NSEC_PER_SEC).toLong()), dispatch_get_main_queue()) { f() }

/**
 * Un rato en segundo plano (revisión del 10-dic). La siguiente vez se pide ya y el trabajo va en el hilo principal:
 * - Con el iPhone bloqueado (`isProtectedDataAvailable` falso) no se hace nada y no se toca [AppStore.shared]: el archivo de datos
 *   (`NSFileProtectionComplete`) no se puede leer y el almacén empezaría vacío ([BackgroundRefresh.start]).
 * - Los buzones contestan de forma asíncrona: los avisos y el widget se calculan cuando terminan. Si Recordatorios no contesta en
 *   15 s, se sigue con lo que hay. Se avisa a iOS 3 s después (para que lleguen las respuestas de los avisos y AlarmKit) o, como
 *   mucho, a los 25 s (iOS da unos 30).
 */
private fun runRefresh(task: BGTask) {
    var finished = false
    fun finish(success: Boolean) { if (!finished) { finished = true; task.setTaskCompletedWithSuccess(success) } }
    task.expirationHandler = { onMain { runCatching { TechLog.event("fondo", "agotado") }; finish(false) } }
    onMain {
        BgScheduler.schedule(Store.now() + BackgroundRefresh.GAP_MS)
        val readable = UIApplication.sharedApplication.protectedDataAvailable
        val goOn = runCatching {
            BackgroundRefresh.start(readable, { AppStore.shared }) { _ -> afterSeconds(3) { finish(true) } }
        }.getOrElse { runCatching { TechLog.event("fondo", "fallo") }; finish(false); null }
        afterSeconds(15) { goOn?.invoke() }
        afterSeconds(25) { finish(true) }
    }
}
