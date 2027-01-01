package com.allthis.ios.data

/** En el ordenador entrega [Device.photo]. Con [hold], la foto «está bajando» hasta que se llama a [deliver] o se cancela. */
internal actual object PhotoPicker {
    var hold = false
    private var waiting: ((String?, String?) -> Unit)? = null
    /** Si el último en elegir quería el RAW. */
    var raw = false
    actual fun pick(raw: Boolean, onStart: () -> Unit, onResult: (String?, String?) -> Unit) {
        this.raw = raw
        offer?.let { o ->
            val a = PhotoArrival(o.keys.toList(), raw) { t -> if ("raw" in t) o.getValue(t).first else null }
            if (a.now == null) return onResult(null, a.nothing)
            onStart(); while (true) { val f = o.getValue(a.now!!.first).second; if (a.take(f)) return onResult(f, if (f == null) a.missing else a.note) }
        }
        if (Device.photo == null) return onResult(null, null)
        onStart()
        if (hold) waiting = onResult else onResult(Device.photo, null)
    }
    /** Lo que ofrece la foto elegida: cada tipo, con su extensión y el archivo que se entrega (null: no se entrega). */
    var offer: Map<String, Pair<String, String?>>? = null
    actual fun pickFile(onResult: (String?, String?) -> Unit) { val f = Device.photo ?: return onResult(null, null); if (PhotoFormats.ofFile(f) == null) onResult(null, NOT_A_PHOTO) else onResult(f, null) }
    /** Lo que se «elige» de varias en varias, y lo que no llega. */
    var many: List<String> = emptyList(); var lost: List<String> = emptyList()
    private var waitingMany: ((List<String>, List<String>) -> Unit)? = null
    actual fun pickMany(limit: Int, onStart: (Int) -> Unit, onResult: (List<String>, List<String>) -> Unit) {
        val l = many.take(limit); if (l.isEmpty() && lost.isEmpty()) return onResult(emptyList(), emptyList())
        onStart(l.size); if (hold) waitingMany = onResult else onResult(l, lost)
    }
    fun deliverMany() { waitingMany?.invoke(many, lost); waitingMany = null }
    actual fun cancel() { waiting?.invoke(null, null); waiting = null; waitingMany?.invoke(emptyList(), emptyList()); waitingMany = null }
    fun deliver(error: String? = null) { waiting?.invoke(if (error == null) Device.photo else null, error); waiting = null }
}
