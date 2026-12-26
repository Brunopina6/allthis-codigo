package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.CoreLocation.kCLLocationAccuracyHundredMeters
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.darwin.NSObject

actual object Location {
    /** iOS no retiene al delegado: cada petición se guarda aparte hasta que responde (dos a la vez no se pisan). */
    private val waiting = mutableSetOf<Pair<CLLocationManager, Delegate>>()

    actual fun current(onResult: (LatLon?, String?) -> Unit) {
        val m = CLLocationManager()
        var done = false
        var mine: Pair<CLLocationManager, Delegate>? = null
        val d = Delegate { p, err ->
            if (done) return@Delegate
            done = true
            mine?.let { waiting -= it }; mine = null
            onResult(p, err)
        }
        mine = (m to d).also { waiting += it }
        m.delegate = d
        m.desiredAccuracy = kCLLocationAccuracyHundredMeters
        when (m.authorizationStatus) {
            kCLAuthorizationStatusNotDetermined -> m.requestWhenInUseAuthorization()
            kCLAuthorizationStatusDenied, kCLAuthorizationStatusRestricted -> d.finish(null, "Sin permiso de ubicación. Actívalo en Ajustes del iPhone › Privacidad › Localización (o búscalo por municipio).")
            else -> m.requestLocation()
        }
    }

    private class Delegate(val onDone: (LatLon?, String?) -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {
        fun finish(p: LatLon?, err: String?) = onDone(p, err)

        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            when (manager.authorizationStatus) {
                kCLAuthorizationStatusAuthorizedWhenInUse, kCLAuthorizationStatusAuthorizedAlways -> manager.requestLocation()
                kCLAuthorizationStatusDenied, kCLAuthorizationStatusRestricted -> finish(null, "Sin permiso de ubicación. Puedes buscar por municipio o código postal.")
                else -> {}
            }
        }

        @OptIn(ExperimentalForeignApi::class)
        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            val loc = didUpdateLocations.lastOrNull() as? CLLocation ?: return
            val p = loc.coordinate.useContents { LatLon(latitude, longitude) }
            finish(p, null)
        }

        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
            finish(null, "No se pudo saber dónde estás. Prueba de nuevo o busca por municipio.")
        }
    }
}

actual object Links {
    actual fun open(url: String) {
        val u = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(u, emptyMap<Any?, Any>(), null)
    }
}
