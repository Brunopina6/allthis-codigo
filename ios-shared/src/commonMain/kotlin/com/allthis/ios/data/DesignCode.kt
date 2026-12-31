package com.allthis.ios.data

import kotlin.concurrent.Volatile

/** Códigos QR en un diseño, una foto o un vídeo: el objeto guarda lo que dice y se dibuja con [QrCode], sin internet. */
object DesignCode {
    /** Con más, los cuadros salen tan pequeños que cuesta leerlo. */
    const val MAX = 300
    /** Margen claro que pide la norma, en cuadros. Va dentro del objeto. */
    const val QUIET = 4
    /** Contraste mínimo entre los cuadros y su fondo. */
    private const val LEAST = 4.0

    /** Los últimos ya calculados. Se cambia la tabla entera, nunca por dentro: se pinta en la pantalla y, a la vez, al exportar. */
    @Volatile private var ready = emptyMap<String, Array<BooleanArray>>()
    /** Los cuadros [y][x], sin margen; null si no se puede hacer. */
    fun matrix(text: String): Array<BooleanArray>? = ready[text] ?: (if (text.isBlank() || text.length > MAX) null else QrCode.encode(text))?.also { ready = (if (ready.size < 40) ready else emptyMap()) + (text to it) }

    /** Lo escrito como irá en el código: una dirección web se completa con https://; lo demás (un correo, «tel:», «geo:», «3.14») va tal cual. */
    fun written(t: String): String { val s = t.trim(); val host = s.substringBefore('/').substringBefore('?').substringBefore('#'); val name = host.substringBefore(':')
        val web = "://" in s || '@' !in host && '.' in name && (name.substringAfterLast('.').firstOrNull()?.isLetter() == true || name.split('.').let { l -> l.size == 4 && l.all { it.toIntOrNull() in 0..255 } })
        return (if (web) QrMake.url(s) else null) ?: s }
    /** Qué pasará al leerlo. */
    fun says(code: String): String = QrPayload.parse(code).let { p -> when (p.kind) { "Web" -> "Abrirá ${p.title}"; "Wi-Fi" -> "Conectará a la red «${p.title}»"; "Texto" -> "Enseñará el texto"; else -> "Llevará: ${p.kind.lowercase()}" } }

    fun item(p: DesignPage, code: String): DesignItem { val m = minOf(p.width, p.height) * 0.3f; return DesignItem(0, DesignKind.SHAPE, p.width / 2f, p.height / 2f, m, m, code = code, color = 0xFF000000) }

    /** Por qué puede costar leer [i] con la cámara; null si no se ve nada raro. No sustituye a probarlo. */
    fun doubt(i: DesignItem): String? {
        val n = matrix(i.code ?: return null)?.size ?: return "Este código no se puede dibujar."; val back = i.ink ?: KitColors.WHITE
        return when {
            DesignTones.contrast(i.color, back) < LEAST -> "Los dos colores se parecen demasiado: puede que no se lea."
            !Designs.dark(i.color) || Designs.dark(back) -> "Con los cuadros claros sobre fondo oscuro, algunas cámaras no lo leen."
            i.soft > 0 || i.opacity < 0.9f || i.mix != TopMix.NORMAL -> "Desenfocado, transparente o mezclado puede que no se lea."
            i.w / (n + 2 * QUIET) < 4 -> "Es muy pequeño para lo que lleva escrito: agrándalo o acorta el texto."
            else -> null
        }
    }
}
