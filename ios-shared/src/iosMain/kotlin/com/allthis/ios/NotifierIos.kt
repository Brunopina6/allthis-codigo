package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDateComponents
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataTaskWithURL
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.HTTPMethod
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.isLowPowerModeEnabled
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.stringWithContentsOfURL
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalForeignApi::class)
actual object Notifier {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    actual fun requestPermission(onResult: (Boolean) -> Unit) = requestPermissionDetailed { ok, _ -> onResult(ok) }

    /** Antes se descartaba el `NSError` (plan 3.2 a): ahora se devuelve su dominio y código (nada personal) y queda en el registro técnico. */
    actual fun requestPermissionDetailed(onResult: (granted: Boolean, error: String?) -> Unit) {
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge) { granted, error ->
            val e = error?.let { "${it.domain} ${it.code}" }
            dispatch_async(dispatch_get_main_queue()) {
                if (e != null) runCatching { TechLog.event("avisos", "permiso-error", e) }
                onResult(granted, e)
            }
        }
    }

    actual fun pendingIds(onResult: (Set<String>?) -> Unit) {
        center.getPendingNotificationRequestsWithCompletionHandler { p ->
            val ids = p?.mapNotNull { (it as? UNNotificationRequest)?.identifier }?.filter(NotifyCheck::managed)?.toSet()
            dispatch_async(dispatch_get_main_queue()) { onResult(ids) }
        }
    }

    actual fun otherPending(onResult: (Int?) -> Unit) {
        center.getPendingNotificationRequestsWithCompletionHandler { p ->
            val n = p?.count { (it as? UNNotificationRequest)?.identifier?.startsWith(ReminderPlan.PREFIX) == false }
            dispatch_async(dispatch_get_main_queue()) { onResult(n) }
        }
    }

    /**
     * Aviso de prueba a +[seconds] s y, en cuanto iOS contesta, si lo tiene pendiente (`getPendingNotificationRequests`). Dentro de
     * LiveContainer sin «Fix Local Notification», iOS lo rechaza o no lo guarda (plan 3.2 a).
     */
    actual fun sendTest(seconds: Int, onResult: (NotifyProbe) -> Unit) {
        installNotificationActions()
        center.getNotificationSettingsWithCompletionHandler { settings ->
            val perm: Boolean? = when (settings?.authorizationStatus) {
                platform.UserNotifications.UNAuthorizationStatusNotDetermined, null -> null
                platform.UserNotifications.UNAuthorizationStatusDenied -> false
                else -> true
            }
            val content = UNMutableNotificationContent().apply {
                setTitle("Prueba de AllThis")
                setBody("Si ves esto, los avisos de AllThis llegan.")
                setSound(UNNotificationSound.defaultSound())
            }
            // La de un minuto va por hora de calendario, como las cuentas atrás y las tareas ([scheduleAll]).
            val trigger = if (seconds >= NotifyCheck.MINUTE) {
                val at = Time.local(Store.now() + seconds * 1000L)
                UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(NSDateComponents().apply {
                    year = at.year.toLong(); month = at.month.ordinal.toLong() + 1; day = at.day.toLong()
                    hour = at.hour.toLong(); minute = at.minute.toLong(); second = at.second.toLong()
                }, repeats = false)
            } else platform.UserNotifications.UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds.coerceAtLeast(1).toDouble(), false)
            val request = UNNotificationRequest.requestWithIdentifier(NotifyCheck.TEST_ID, content, trigger)
            center.addNotificationRequest(request, withCompletionHandler = { err: platform.Foundation.NSError? ->
                val e = err?.let { "${it.domain} ${it.code}" }
                center.getPendingNotificationRequestsWithCompletionHandler { p ->
                    val ids = p.orEmpty().mapNotNull { (it as? UNNotificationRequest)?.identifier }
                    val probe = NotifyProbe(perm, e, NotifyCheck.TEST_ID in ids, ids.count { NotifyCheck.managed(it) }, ids.count { !it.startsWith(ReminderPlan.PREFIX) })
                    dispatch_async(dispatch_get_main_queue()) {
                        runCatching { TechLog.event("avisos", "prueba", if (probe.pending) "pendiente" else "no-pendiente" + (e?.let { " error=$it" } ?: "")) }
                        onResult(probe)
                    }
                }
            })
        }
    }

    actual fun environment(onResult: (NotifyEnvironment) -> Unit) {
        fun on(s: platform.UserNotifications.UNNotificationSetting?): Boolean? = when (s) {
            platform.UserNotifications.UNNotificationSettingEnabled -> true
            platform.UserNotifications.UNNotificationSettingDisabled -> false
            else -> null
        }
        center.getNotificationSettingsWithCompletionHandler { s ->
            val perm: Boolean? = when (s?.authorizationStatus) {
                platform.UserNotifications.UNAuthorizationStatusNotDetermined, null -> null
                platform.UserNotifications.UNAuthorizationStatusDenied -> false
                else -> true
            }
            center.getDeliveredNotificationsWithCompletionHandler { l ->
                val ids = l.orEmpty().mapNotNull { (it as? platform.UserNotifications.UNNotification)?.let(::occurrence) }.filter { it.first.startsWith(ReminderPlan.PREFIX) }.toMap()
                val e = NotifyEnvironment(perm, on(s?.alertSetting), on(s?.soundSetting), on(s?.lockScreenSetting), on(s?.notificationCenterSetting),
                    on(s?.scheduledDeliverySetting), platform.Foundation.NSProcessInfo.processInfo.isLowPowerModeEnabled(), ids)
                dispatch_async(dispatch_get_main_queue()) { onResult(e) }
            }
        }
    }

    actual fun removeDelivered(ids: List<String>) {
        if (ids.isNotEmpty()) center.removeDeliveredNotificationsWithIdentifiers(ids)
    }

    actual fun refreshCategories() {
        actionsMinutes = null
        installNotificationActions()
    }

    /** Cambio de hora importante (medianoche, cambio de horario de verano) o de zona horaria. */
    actual fun onTimeChange(f: () -> Unit): () -> Unit {
        val nc = platform.Foundation.NSNotificationCenter.defaultCenter
        val queue = platform.Foundation.NSOperationQueue.mainQueue
        val a = nc.addObserverForName(platform.UIKit.UIApplicationSignificantTimeChangeNotification, `object` = null, queue = queue) { _ -> f() }
        val b = nc.addObserverForName(platform.Foundation.NSSystemTimeZoneDidChangeNotification, `object` = null, queue = queue) { _ -> f() }
        return { nc.removeObserver(a); nc.removeObserver(b) }
    }

    actual fun permission(onResult: (Boolean?) -> Unit) {
        center.getNotificationSettingsWithCompletionHandler { settings ->
            val r: Boolean? = when (settings?.authorizationStatus) {
                platform.UserNotifications.UNAuthorizationStatusNotDetermined -> null
                platform.UserNotifications.UNAuthorizationStatusDenied -> false
                null -> null
                // Permitido, provisional (llegan en silencio al centro de notificaciones) o efímero (App Clips).
                else -> true
            }
            dispatch_async(dispatch_get_main_queue()) { onResult(r) }
        }
    }

    actual fun schedule(list: List<PlannedReminder>) = scheduleAll(list, null)

    actual fun scheduleChecked(list: List<PlannedReminder>, onResult: (accepted: Int, rejected: Int) -> Unit) = scheduleAll(list, onResult)

    /** Avisos de AllThis que iOS tiene pendientes ahora mismo (en el hilo principal). */
    private fun countPending(onResult: (Int) -> Unit) = center.getPendingNotificationRequestsWithCompletionHandler { p ->
        val n = p.orEmpty().count { (it as? UNNotificationRequest)?.identifier?.let(NotifyCheck::managed) == true }
        dispatch_async(dispatch_get_main_queue()) { onResult(n) }
    }

    /**
     * Cada programación tiene su número. Si empieza otra antes de que acabe la anterior, el recuento de la anterior ya no vale (la
     * nueva quita sus avisos) y no se apunta como fallo ([ScheduleFailures]).
     */
    private var generation = 0

    private fun scheduleAll(list: List<PlannedReminder>, onResult: ((Int, Int) -> Unit)?) {
        installNotificationActions()
        val gen = ++generation
        center.getPendingNotificationRequestsWithCompletionHandler { pending ->
            // Solo los que gestiona el plan: el aviso de prueba sigue hasta que llegue (10-dic).
            val ours = pending.orEmpty().mapNotNull { (it as? UNNotificationRequest)?.identifier }.filter(NotifyCheck::managed)
            if (ours.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(ours)
            if (list.isEmpty()) {
                if (onResult != null) countPending { n -> onResult(n, 0) }
                dispatch_async(dispatch_get_main_queue()) { if (gen == generation) runCatching { ScheduleFailures.markOk() } }
            }
            // El recuento solo se toca en el hilo principal.
            var left = list.size
            var failed = 0
            // 11-dic (hoja de ruta 0.14, punto 4): antes, sin [onResult], los errores de iOS se perdían sin apuntarse en ningún sitio.
            var firstError: String? = null
            list.forEach { r ->
                val content = UNMutableNotificationContent().apply {
                    setTitle(r.title)
                    setBody(r.body)
                    // Si ya suena como alarma de AlarmKit (confirmada), el aviso va en silencio: no suenan dos veces.
                    setSound(if (r.alarm) null else UNNotificationSound.defaultSound())
                    r.category?.let { setCategoryIdentifier(it) }
                    // Para saber después qué programación se entregó ([DeliveryLog]). Los que se repiten no tienen una sola hora.
                    if (r.place == null && r.repeat == null) setUserInfo(mapOf<Any?, Any?>(DeliveryLog.AT_KEY to Time.millis(r.at).toString()))
                    // «Alarma» de Android: aviso urgente de iOS (una sola vez, sin repetir el sonido). iOS solo lo trata como
                    // urgente si la app tiene ese permiso; si no, llega como un aviso normal.
                    if (r.urgent) setInterruptionLevel(platform.UserNotifications.UNNotificationInterruptionLevel.UNNotificationInterruptionLevelTimeSensitive)
                }
                val place = r.place
                val trigger = if (place != null) {
                    val region = platform.CoreLocation.CLCircularRegion(center = platform.CoreLocation.CLLocationCoordinate2DMake(place.lat, place.lon), radius = place.radius.toDouble(), identifier = r.id)
                    region.notifyOnEntry = place.onEntry; region.notifyOnExit = !place.onEntry
                    platform.UserNotifications.UNLocationNotificationTrigger.triggerWithRegion(@Suppress("CAST_NEVER_SUCCEEDS") (region as objcnames.classes.CLRegion), repeats = true)
                } else if (r.repeat != null) {
                    // Aviso que iOS repite solo (tomas sin fecha de fin y rutinas): hora y minuto y, si es semanal, el día.
                    // `weekday` de Apple: 1 = domingo … 7 = sábado; el nuestro es ISO (1 = lunes … 7 = domingo).
                    val rule = r.repeat
                    val comps = NSDateComponents().apply {
                        hour = rule.hour.toLong(); minute = rule.minute.toLong()
                        rule.weekday?.let { weekday = (it % 7 + 1).toLong() }
                    }
                    UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(comps, repeats = true)
                } else {
                    val when_ = NSDateComponents().apply {
                    year = r.at.year.toLong(); month = r.at.month.ordinal.toLong() + 1; day = r.at.day.toLong()
                    hour = r.at.hour.toLong(); minute = r.at.minute.toLong(); second = r.at.second.toLong()
                    }
                    UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(when_, repeats = false)
                }
                val done: (platform.Foundation.NSError?) -> Unit = { err ->
                    // Solo dominio y código del error (nada del aviso).
                    val e = err?.let { "${it.domain} ${it.code}" }
                    dispatch_async(dispatch_get_main_queue()) {
                        if (e != null) { failed++; if (firstError == null) firstError = e }
                        left--
                        // Lo que cuenta es lo que iOS tiene pendiente de verdad (sin permiso, iOS los rechaza).
                        if (left == 0) countPending { n ->
                            if (gen == generation) runCatching { ScheduleFailures.afterSchedule(list.size, failed, firstError, n) }
                            onResult?.invoke(minOf(n, list.size), maxOf(failed, list.size - n))
                        }
                    }
                }
                center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(r.id, content, trigger), withCompletionHandler = done)
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
actual object BackupFiles {
    /** El selector de archivos no guarda su delegado: se mantiene aquí mientras está abierto. */
    private var delegate: PickerDelegate? = null

    internal fun top(): UIViewController? {
        @Suppress("DEPRECATION")
        val window = UIApplication.sharedApplication.windows.mapNotNull { it as? UIWindow }.firstOrNull { it.isKeyWindow() }
            ?: UIApplication.sharedApplication.windows.firstOrNull() as? UIWindow
        var vc = window?.rootViewController
        while (vc?.presentedViewController != null) vc = vc.presentedViewController
        return vc
    }

    /**
     * 11-dic (hoja de ruta 0.14, punto 6): el archivo va en una carpeta propia de tmp, con la protección «solo con el iPhone
     * desbloqueado», y se borra al cerrar la hoja de compartir (antes se quedaba en tmp con todo lo exportado, también la copia sin
     * cifrar). Si la app se cierra con la hoja abierta, [SharedTemp.sweep] lo quita al volver a abrirla.
     */
    actual fun share(fileName: String, text: String) {
        val fm = platform.Foundation.NSFileManager.defaultManager
        val dir = NSTemporaryDirectory().trimEnd('/') + "/" + SharedTemp.folderPrefix + platform.Foundation.NSUUID().UUIDString
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        val path = dir + "/" + ShareNames.safe(fileName) // 9-dic: una «/» en el nombre impedía escribirlo
        val url = NSURL.fileURLWithPath(path)
        val ok = text.encodeToByteArray().toNSData()
            .writeToURL(url, options = platform.Foundation.NSDataWritingAtomic or platform.Foundation.NSDataWritingFileProtectionComplete, error = null)
        if (!ok) { fm.removeItemAtPath(dir, error = null); throw IllegalStateException("No se pudo preparar la copia") }
        val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
        sheet.completionWithItemsHandler = { _, _, _, _ -> fm.removeItemAtPath(dir, error = null) }
        val top = top()
        if (top == null) fm.removeItemAtPath(dir, error = null) else top.presentViewController(sheet, animated = true, completion = null)
    }

    actual fun shareText(text: String) {
        top()?.presentViewController(UIActivityViewController(activityItems = listOf(text), applicationActivities = null), animated = true, completion = null)
    }

    actual fun pickText(onPicked: (String?) -> Unit) = present(listOf(platform.UniformTypeIdentifiers.UTTypePlainText, platform.UniformTypeIdentifiers.UTTypeData), onPicked)

    actual fun pick(onPicked: (String?) -> Unit) = present(listOf(UTTypeJSON), onPicked)

    actual fun pickBytes(onPicked: (ByteArray?) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(platform.UniformTypeIdentifiers.UTTypeData), asCopy = true)
        val d = BytesDelegate { b -> bytesDelegate = null; onPicked(b) }
        bytesDelegate = d
        picker.delegate = d
        top()?.presentViewController(picker, animated = true, completion = null)
    }
    private var bytesDelegate: BytesDelegate? = null

    private class BytesDelegate(private val done: (ByteArray?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
            val scoped = url?.startAccessingSecurityScopedResource() == true
            val data = url?.let { platform.Foundation.NSData.create(contentsOfURL = it) }
            if (scoped) url?.stopAccessingSecurityScopedResource()
            done(data?.toByteArray())
        }

        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(null)
    }

    private fun present(types: List<*>, onPicked: (String?) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        val d = PickerDelegate { text -> delegate = null; onPicked(text) }
        delegate = d
        picker.delegate = d
        top()?.presentViewController(picker, animated = true, completion = null)
    }

    private class PickerDelegate(private val done: (String?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
            val scoped = url?.startAccessingSecurityScopedResource() == true
            val text = url?.let { NSString.stringWithContentsOfURL(it, NSUTF8StringEncoding, null) ?: NSString.stringWithContentsOfURL(it, platform.Foundation.NSISOLatin1StringEncoding, null) }
            if (scoped) url?.stopAccessingSecurityScopedResource()
            done(text)
        }

        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(null)
    }
}

actual object Net {
    actual fun get(url: String, onResult: (String?) -> Unit) {
        val u = NSURL.URLWithString(url) ?: return onResult(null)
        val task = platform.Foundation.NSURLSession.sharedSession.dataTaskWithURL(url = u, completionHandler = { data: platform.Foundation.NSData?, response: platform.Foundation.NSURLResponse?, error: platform.Foundation.NSError? ->
            val code = (response as? platform.Foundation.NSHTTPURLResponse)?.statusCode ?: 0L
            val text = if (error == null && data != null && code in 200L..299L) NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString() else null
            dispatch_async(dispatch_get_main_queue()) { onResult(text) }
        })
        task.resume()
    }

    actual fun request(url: String, timeoutSeconds: Int, onResult: (NetReply) -> Unit): () -> Unit {
        val u = NSURL.URLWithString(url) ?: run { onResult(NetReply(null, null, NetFail.OTHER)); return {} }
        val req = platform.Foundation.NSMutableURLRequest(uRL = u, cachePolicy = platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData, timeoutInterval = timeoutSeconds.toDouble())
        val task = platform.Foundation.NSURLSession.sharedSession.dataTaskWithRequest(req, completionHandler = { data: platform.Foundation.NSData?, response: platform.Foundation.NSURLResponse?, error: platform.Foundation.NSError? ->
            val code = (response as? platform.Foundation.NSHTTPURLResponse)?.statusCode?.toInt()
            val r = if (error != null) NetReply(null, null, netFail(error))
            else NetReply(if (code in 200..299 && data != null) NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString() else null, code)
            dispatch_async(dispatch_get_main_queue()) { onResult(r) }
        })
        task.resume()
        return { task.cancel() }
    }

    actual fun probe(url: String, onResult: (Int?, String?) -> Unit) = netProbe(url, onResult)
}

/** Solo los motivos de NSURLError que significan «plazo agotado» o «sin conexión»; el resto no se adivina. */
internal fun netFail(e: platform.Foundation.NSError): NetFail = when {
    e.domain != platform.Foundation.NSURLErrorDomain -> NetFail.OTHER
    e.code == platform.Foundation.NSURLErrorTimedOut -> NetFail.TIMEOUT
    e.code in setOf(
        platform.Foundation.NSURLErrorNotConnectedToInternet, platform.Foundation.NSURLErrorNetworkConnectionLost, platform.Foundation.NSURLErrorDataNotAllowed,
        platform.Foundation.NSURLErrorCannotFindHost, platform.Foundation.NSURLErrorCannotConnectToHost, platform.Foundation.NSURLErrorDNSLookupFailed,
    ) -> NetFail.OFFLINE
    else -> NetFail.OTHER
}

internal fun netProbe(url: String, onResult: (Int?, String?) -> Unit) {
    val u = NSURL.URLWithString(url) ?: return onResult(null, null)
    val req = platform.Foundation.NSMutableURLRequest(uRL = u, cachePolicy = platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData, timeoutInterval = 8.0).apply { HTTPMethod = "HEAD" }
    val task = platform.Foundation.NSURLSession.sharedSession.dataTaskWithRequest(req, completionHandler = { _: platform.Foundation.NSData?, response: platform.Foundation.NSURLResponse?, _: platform.Foundation.NSError? ->
        val http = response as? platform.Foundation.NSHTTPURLResponse
        dispatch_async(dispatch_get_main_queue()) { onResult(http?.statusCode?.toInt(), http?.MIMEType) }
    })
    task.resume()
}

/** Con la app abierta, iOS no muestra los avisos salvo que se le pida: banner, sonido y lista. */
// La delegada es débil en iOS: se guarda aquí para que no se libere. Una clase (no un object) porque Kotlin/Native no admite objects que heredan de NSObject.
private val foreground = Foreground()

/** Minutos del «Posponer» corto con los que se registraron los botones (null = aún no se han registrado). */
private var actionsMinutes: Int? = null

/**
 * Pone el delegado de avisos y registra los botones de las tareas («Posponer 10 min», «Posponer 1 h», «Hecho»).
 * Swift lo llama al arrancar (`AllThisApp.init`): iOS pide el delegado antes de terminar de abrir la app para entregar
 * el botón pulsado aunque la app estuviera cerrada. También se llama al programar avisos: solo vuelve a registrar los
 * botones si ha cambiado la duración de «Posponer» en Ajustes.
 */
@Suppress("unused")
fun installNotificationActions() {
    val center = UNUserNotificationCenter.currentNotificationCenter()
    // Siempre el nuestro: sin él, iOS no enseña ni hace sonar los avisos con la app abierta. Nadie más lo pone en este proceso.
    if (center.delegate !== foreground) center.delegate = foreground
    // 10-dic: se llama en AllThisApp.init, también cuando iOS arranca la app en segundo plano con el iPhone bloqueado. No se crea
    // el almacén aquí (quedaría vacío): si aún no existe, se usan 10 min y se vuelve a registrar al programar avisos desde la app.
    val store = AppStore.peek()
    val minutes = store?.let { s -> runCatching { s.data.value.snoozeMinutes }.getOrNull() } ?: 10
    if (store != null && actionsMinutes == minutes) return
    actionsMinutes = if (store != null) minutes else null
    // Sin la opción «foreground»: posponer o marcar hecho no abre la app. Con «pedir desbloqueo» (10-dic): los datos están
    // cifrados mientras el iPhone está bloqueado, así que iOS pide desbloquear antes de entregar el botón.
    val actions = NotificationActions.taskButtons(minutes).map { (id, title) -> platform.UserNotifications.UNNotificationAction.actionWithIdentifier(id, title, platform.UserNotifications.UNNotificationActionOptionAuthenticationRequired) }
    val task = platform.UserNotifications.UNNotificationCategory.categoryWithIdentifier(NotificationActions.taskCategory, actions, emptyList<String>(), 0uL)
    // Tareas que insisten: los mismos botones y «Dejar de insistir» (plan 3.2 c, 10-dic).
    val nagActions = NotificationActions.nagButtons(minutes).map { (id, title) -> platform.UserNotifications.UNNotificationAction.actionWithIdentifier(id, title, platform.UserNotifications.UNNotificationActionOptionAuthenticationRequired) }
    val nag = platform.UserNotifications.UNNotificationCategory.categoryWithIdentifier(NotificationActions.taskNagCategory, nagActions, emptyList<String>(), 0uL)
    center.setNotificationCategories(setOf(task, nag))
}

/** Identificador del aviso y para cuándo se programó; si no lo lleva (se repite, o es de una versión anterior), cuándo llegó. */
private fun occurrence(n: platform.UserNotifications.UNNotification): Pair<String, ShownNotice> = n.request.identifier to
    ((n.request.content.userInfo[DeliveryLog.AT_KEY] as? String)?.toLongOrNull()?.let { ShownNotice(it, exact = true) }
        ?: ShownNotice((n.date.timeIntervalSince1970 * 1000).toLong(), exact = false))

private class Foreground : NSObject(), platform.UserNotifications.UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(center: UNUserNotificationCenter, willPresentNotification: platform.UserNotifications.UNNotification, withCompletionHandler: (platform.UserNotifications.UNNotificationPresentationOptions) -> Unit) {
        val shown = occurrence(willPresentNotification)
        dispatch_async(dispatch_get_main_queue()) { runCatching { DeliveryLog.onDelivered(mapOf(shown)) } }
        withCompletionHandler(platform.UserNotifications.UNNotificationPresentationOptionBanner or platform.UserNotifications.UNNotificationPresentationOptionSound or platform.UserNotifications.UNNotificationPresentationOptionList)
    }

    /** Botón pulsado en un aviso: se aplica en el hilo principal sobre los datos compartidos con la pantalla. */
    override fun userNotificationCenter(center: UNUserNotificationCenter, didReceiveNotificationResponse: platform.UserNotifications.UNNotificationResponse, withCompletionHandler: () -> Unit) {
        val action = didReceiveNotificationResponse.actionIdentifier
        val id = didReceiveNotificationResponse.notification.request.identifier
        val shown = occurrence(didReceiveNotificationResponse.notification)
        dispatch_async(dispatch_get_main_queue()) {
            runCatching { DeliveryLog.onDelivered(mapOf(shown)) }
            runCatching { NotificationActions.handle(AppStore.shared, id, action) }
            // Tocar el aviso (no un botón): el del repaso semanal abre su pantalla con el mismo enlace allthis:// de siempre.
            if (action == platform.UserNotifications.UNNotificationDefaultActionIdentifier) NotificationActions.linkFor(id)?.let { link -> runCatching { IncomingLinks.handle(link) } }
            withCompletionHandler()
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
actual object Biometrics {
    actual fun kind(): String? {
        val ctx = platform.LocalAuthentication.LAContext()
        if (!ctx.canEvaluatePolicy(platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication, error = null)) return null
        return when (ctx.biometryType) {
            platform.LocalAuthentication.LABiometryTypeFaceID -> "Face ID"
            platform.LocalAuthentication.LABiometryTypeTouchID -> "Touch ID"
            else -> "el código del iPhone"
        }
    }

    actual fun authenticate(reason: String, onResult: (Boolean) -> Unit) {
        val ctx = platform.LocalAuthentication.LAContext()
        ctx.evaluatePolicy(platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication, localizedReason = reason) { ok, _ ->
            dispatch_async(dispatch_get_main_queue()) { onResult(ok) }
        }
    }

    actual fun onBackground(f: () -> Unit): () -> Unit {
        val nc = platform.Foundation.NSNotificationCenter.defaultCenter
        val token = nc.addObserverForName(platform.UIKit.UIApplicationDidEnterBackgroundNotification, `object` = null, queue = platform.Foundation.NSOperationQueue.mainQueue) { _ -> f() }
        return { nc.removeObserver(token) }
    }

    actual fun onForeground(f: () -> Unit): () -> Unit {
        val nc = platform.Foundation.NSNotificationCenter.defaultCenter
        val token = nc.addObserverForName(platform.UIKit.UIApplicationWillEnterForegroundNotification, `object` = null, queue = platform.Foundation.NSOperationQueue.mainQueue) { _ -> f() }
        return { nc.removeObserver(token) }
    }

    actual fun onActive(f: () -> Unit): () -> Unit {
        val nc = platform.Foundation.NSNotificationCenter.defaultCenter
        val token = nc.addObserverForName(platform.UIKit.UIApplicationDidBecomeActiveNotification, `object` = null, queue = platform.Foundation.NSOperationQueue.mainQueue) { _ -> f() }
        return { nc.removeObserver(token) }
    }

    // Al abrirse delante, iOS dice «inactiva» hasta que termina de abrir; arrancada en segundo plano (Atajos, Wallet, BGTask), «background».
    actual fun inForeground(): Boolean =
        UIApplication.sharedApplication.applicationState != platform.UIKit.UIApplicationState.UIApplicationStateBackground
}

/**
 * Tapa la app con un desenfoque cuando deja de estar activa (selector de apps, Centro de control, Centro de notificaciones),
 * si la persona lo activó en Ajustes. iOS hace la miniatura del selector justo después: así no se ve el contenido.
 * iOS no deja impedir las capturas de pantalla (no hay equivalente a FLAG_SECURE de Android).
 */
@OptIn(ExperimentalForeignApi::class)
actual object PrivacyCover {
    private var enabled = false
    private var installed = false
    private var cover: platform.UIKit.UIView? = null

    actual fun set(on: Boolean) {
        enabled = on
        if (!on) hide()
        if (installed) return
        installed = true
        val nc = platform.Foundation.NSNotificationCenter.defaultCenter
        val queue = platform.Foundation.NSOperationQueue.mainQueue
        nc.addObserverForName(platform.UIKit.UIApplicationWillResignActiveNotification, `object` = null, queue = queue) { _ -> if (enabled) show() }
        nc.addObserverForName(platform.UIKit.UIApplicationDidBecomeActiveNotification, `object` = null, queue = queue) { _ -> hide() }
    }

    private fun show() {
        if (cover != null) return
        val window = UIApplication.sharedApplication.keyWindow ?: return
        val blur = platform.UIKit.UIVisualEffectView(effect = platform.UIKit.UIBlurEffect.effectWithStyle(platform.UIKit.UIBlurEffectStyle.UIBlurEffectStyleSystemMaterial))
        blur.setFrame(window.bounds)
        blur.autoresizingMask = platform.UIKit.UIViewAutoresizingFlexibleWidth or platform.UIKit.UIViewAutoresizingFlexibleHeight
        window.addSubview(blur)
        cover = blur
    }

    private fun hide() {
        cover?.removeFromSuperview()
        cover = null
    }
}
