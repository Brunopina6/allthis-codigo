package com.allthis.ios.data

/** En el ordenador entrega [Device.photo]. Con [hold], la foto «está bajando» hasta que se llama a [deliver] o se cancela. */
internal actual object PhotoPicker {
    var hold = false
    private var waiting: ((String?, String?) -> Unit)? = null
    actual fun pick(onStart: () -> Unit, onResult: (String?, String?) -> Unit) {
        if (Device.photo == null) return onResult(null, null)
        onStart()
        if (hold) waiting = onResult else onResult(Device.photo, null)
    }
    actual fun cancel() { waiting?.invoke(null, null); waiting = null }
    fun deliver(error: String? = null) { waiting?.invoke(if (error == null) Device.photo else null, error); waiting = null }
}
