package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIActivityViewController

/** Todas las hojas de compartir de la app salen de aquí: así se sabe cuál está abierta y se puede cerrar al bloquearse. */
@OptIn(ExperimentalForeignApi::class)
actual object SystemSheets {
    private var sheet: UIActivityViewController? = null
    private var finish: ((Boolean) -> Unit)? = null

    /** [onEnd], una sola vez: true si la persona eligió qué hacer y iOS dice que terminó. Falso si no hay dónde enseñarla. */
    internal fun share(items: List<Any>, onEnd: (Boolean) -> Unit = {}): Boolean {
        val vc = UIActivityViewController(activityItems = items, applicationActivities = null)
        var ended = false
        val end: (Boolean) -> Unit = { ok -> if (!ended) { ended = true; onEnd(ok) } }
        // iOS llama a este bloque en el hilo principal: «completed» es false si se cierra la hoja sin elegir nada o se cancela.
        vc.completionWithItemsHandler = { _, completed, _, _ -> end(completed) }
        val top = BackupFiles.top() ?: run { end(false); return false }
        sheet = vc; finish = end
        top.presentViewController(vc, animated = true, completion = null)
        return true
    }

    actual fun closePreview() = FileIo.closePreview()

    actual fun closeShare() {
        val vc = sheet ?: return; val end = finish
        sheet = null; finish = null
        // Desde quien la abrió: así se cierra también lo que haya encima (Mail, Mensajes).
        vc.presentingViewController?.dismissViewControllerAnimated(false, completion = null)
        end?.invoke(false)
    }
}
