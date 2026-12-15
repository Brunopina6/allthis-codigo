package com.allthis.ios.data

import java.io.File

/** Solo para pruebas en el ordenador: una carpeta temporal (propiedad «allthis.ios.dir»). */
actual object LocalFiles {
    private val dir: File
        get() = File(System.getProperty("allthis.ios.dir") ?: (System.getProperty("java.io.tmpdir") + "/allthis-ios-preview")).apply { mkdirs() }

    /** Pruebas: como iOS con el iPhone bloqueado (los archivos están, pero no se pueden leer ni copiar). */
    var failReads = false
    /** Pruebas: como sin espacio libre. */
    var failWrites = false
    /** Pruebas: falla solo la escritura cuyo texto cumpla esto. */
    var failIf: ((String) -> Boolean)? = null

    actual fun read(name: String): String? = if (failReads && File(dir, name).exists()) throw java.io.IOException("bloqueado") else File(dir, name).takeIf { it.exists() }?.readText()

    actual fun write(name: String, text: String) {
        if (failWrites || failIf?.invoke(text) == true) throw java.io.IOException("sin espacio")
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(text)
        val target = File(dir, name)
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
    }

    actual fun keepCopy(name: String, copyName: String) { if (failReads) throw java.io.IOException("bloqueado"); File(dir, name).copyTo(File(dir, copyName), overwrite = false) }

    actual fun names(prefix: String): List<String> =
        dir.listFiles().orEmpty().filter { it.isFile && it.name.startsWith(prefix) && !it.name.endsWith(".tmp") }.map { it.name }.sorted()
}

/** En el ordenador no hay número de compilación (propiedad «allthis.ios.build» para las pruebas; si no, 0 = no se sabe). */
actual object AppBuild {
    actual fun number(): Int = System.getProperty("allthis.ios.build")?.toIntOrNull() ?: 0
}
