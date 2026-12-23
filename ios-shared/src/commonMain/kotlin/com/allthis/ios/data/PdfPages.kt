package com.allthis.ios.data

/**
 * PDF mínimo (1.4) con una imagen JPEG por página. Propio, porque la versión de Skia que usa Compose aquí no sabe hacer PDF. El texto
 * del diseño va dibujado en la imagen: se ve igual, pero no se puede seleccionar ni buscar, y se dice al exportar.
 */
object PdfPages {
    /** [jpeg] en RGB, de [w]×[h] píxeles, y la medida del papel en puntos (1/72 de pulgada). */
    class Page(val jpeg: ByteArray, val w: Int, val h: Int, val ptW: Double, val ptH: Double)

    /** Puntos con dos decimales y siempre con punto: el formato no admite comas ni exponentes. */
    internal fun num(v: Double): String { val n = kotlin.math.round(v * 100).toLong(); return "${n / 100}.${(n % 100).toString().padStart(2, '0')}" }

    /** El PDF entero en memoria: para pocas páginas. */
    fun build(pages: List<Page>): ByteArray {
        val parts = mutableListOf<ByteArray>()
        val w = Writer(pages.size) { parts += it; true }
        pages.forEach { w.page(it) }; w.end()
        val out = ByteArray(parts.sumOf { it.size }); var at = 0
        parts.forEach { it.copyInto(out, at); at += it.size }
        return out
    }

    /** Escribe el PDF página a página: solo hay una en memoria. [sink] recibe cada trozo y dice si se ha podido escribir. */
    class Writer(private val count: Int, private val sink: (ByteArray) -> Boolean) {
        /** Falso en cuanto un trozo no se ha podido escribir. */
        var good = true; private set
        var size = 0L; private set
        private val offsets = mutableListOf<Long>()
        private var done = 0
        private fun add(b: ByteArray) { if (good) good = sink(b); size += b.size }
        private fun add(s: String) = add(s.encodeToByteArray())
        private fun obj(n: Int, body: () -> Unit) { offsets += size; add("$n 0 obj\n"); body(); add("\nendobj\n") }

        init {
            require(count > 0)
            add("%PDF-1.4\n"); add(byteArrayOf('%'.code.toByte(), -30, -29, -49, -45, 10))
            obj(1) { add("<< /Type /Catalog /Pages 2 0 R >>") }
            obj(2) { add("<< /Type /Pages /Count $count /Kids [${(0 until count).joinToString(" ") { "${3 + it * 3} 0 R" }}] >>") }
        }

        fun page(p: Page): Boolean {
            val n = 3 + done * 3; val w = num(p.ptW); val h = num(p.ptH); done++
            obj(n) { add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $w $h] /Resources << /XObject << /Im ${n + 2} 0 R >> >> /Contents ${n + 1} 0 R >>") }
            val draw = "q $w 0 0 $h 0 0 cm /Im Do Q"
            obj(n + 1) { add("<< /Length ${draw.length} >>\nstream\n$draw\nendstream") }
            obj(n + 2) { add("<< /Type /XObject /Subtype /Image /Width ${p.w} /Height ${p.h} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${p.jpeg.size} >>\nstream\n"); add(p.jpeg); add("\nendstream") }
            return good
        }

        fun end(): Boolean {
            check(done == count)
            val xref = size
            add("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n" + offsets.joinToString("") { it.toString().padStart(10, '0') + " 00000 n \n" })
            add("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
            return good
        }
    }
}
