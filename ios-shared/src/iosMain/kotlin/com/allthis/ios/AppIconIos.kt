package com.allthis.ios.data

import platform.UIKit.UIApplication
import platform.UIKit.alternateIconName
import platform.UIKit.setAlternateIconName
import platform.UIKit.supportsAlternateIcons
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Icono del sistema con la API oficial de UIKit (setAlternateIconName, iOS 10.3+). */
actual object AppIconSystem {
    actual fun supported(): Boolean = UIApplication.sharedApplication.supportsAlternateIcons

    actual fun current(): String? = UIApplication.sharedApplication.alternateIconName

    actual fun set(name: String?, done: (IconChange) -> Unit) {
        val app = UIApplication.sharedApplication
        if (!app.supportsAlternateIcons) { done(IconChange.Unsupported); return }
        // El aviso de iOS llega en una cola suya: se vuelve al hilo principal antes de tocar la interfaz.
        app.setAlternateIconName(name) { error ->
            val result = if (error == null) IconChange.Done else IconChange.Failed(error.localizedDescription)
            dispatch_async(dispatch_get_main_queue()) { done(result) }
        }
    }
}
