package com.allthis.ios.data

/** En el ordenador no hay PDFKit: las páginas de cada archivo las fijan las pruebas. */
actual object PdfText {
    var answer: ((String) -> PagedRead?)? = null
    /** Con [hold], la lectura se queda en la primera página hasta que se suelta o se cancela. */
    @Volatile var hold = false
    @Volatile var reads = 0
    /** La imagen de cada página; sin ella, no se puede enseñar. */
    var pages: ((String, Int, List<String>) -> ByteArray?)? = null
    actual fun image(path: String, number: Int, photo: Boolean, passwords: List<String>): ByteArray? = pages?.invoke(path, number, passwords)
    fun reset() { pages = null; answer = null; hold = false; reads = 0 }
    actual fun picture(path: String, onPage: (Int, Int) -> Unit, check: () -> Unit): PagedRead = read(path, emptyList(), onPage, check).let { if (it is PagedRead.Failed) PagedRead.Failed("No se pudo abrir la imagen.") else it }
    actual fun read(path: String, passwords: List<String>, onPage: (Int, Int) -> Unit, check: () -> Unit): PagedRead {
        reads++; val r = answer?.invoke(path); val total = (r as? PagedRead.Ok)?.doc?.pages?.size ?: 1; onPage(1, total)
        while (hold) { check(); Thread.sleep(5) }
        check(); val need = PdfLock.passwordFor?.invoke(path)
        return if (need != null && need !in passwords) PagedRead.Locked else r ?: PagedRead.Failed("No se pudo abrir el PDF.")
    }
}
