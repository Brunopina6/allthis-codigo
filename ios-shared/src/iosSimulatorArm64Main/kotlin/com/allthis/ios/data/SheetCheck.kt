package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory

/**
 * Prueba de las hojas de iOS con un documento ficticio y la vista previa DE VERDAD. Solo entra en la app del iPhone simulado. El simulador no
 * tiene código, y sin él AllThis no bloquea nada: aquí se dice a mano que hay una sección protegida. Que la app lo diga cuando toca lo
 * comprueba HojasBloqueoTest en el PC. La usan SheetCheckView.swift y SheetLockTests.swift.
 */
@OptIn(ExperimentalForeignApi::class)
object SheetCheck {
    /** Como la app al abrirse (MainViewController), que aquí no se llega a crear. */
    fun start() { SharedTemp.sweep() }

    fun open(share: Boolean, guarded: Boolean) {
        val d = AppData(lockedNodes = if (guarded) listOf("files.documents") else emptyList())
        Biometrics.onBackground { SheetGuard.leave(d, readable = true, vaultOpen = false, canAuth = true) }
        Biometrics.onForeground { SheetGuard.back(locked = false) }
        val bytes = "DOCUMENTO FICTICIO DE PRUEBA".encodeToByteArray()
        if (share) FileIo.shareBytes(bytes, "Ficticio.txt") else FileIo.previewBytes(bytes, "Ficticio.txt")
    }

    /** Cuántas copias descifradas quedan en la carpeta temporal. */
    fun leftovers(): Int = NSFileManager.defaultManager.contentsOfDirectoryAtPath(NSTemporaryDirectory(), error = null).orEmpty().count { "$it".startsWith("boveda-") }
}
