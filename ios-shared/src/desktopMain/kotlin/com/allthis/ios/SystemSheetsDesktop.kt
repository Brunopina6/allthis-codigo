package com.allthis.ios.data

/** En las pruebas: lo que estaría abierto encima de la app. Lo pone [FileIo] y se quita al cerrarlo. */
actual object SystemSheets {
    var preview: String? = null
    var share: String? = null
    actual fun closePreview() { preview = null }
    actual fun closeShare() { share = null }
}
