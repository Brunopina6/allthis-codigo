package com.allthis.ios.data

/**
 * Duplicar un proyecto con todo lo que necesita. Los archivos se preparan antes en Caché, donde ninguna lista mira, y el proyecto se escribe
 * al final: si la app se cierra a mitad, como mucho queda una carpeta sin proyecto, que sale como «no se puede leer» y se puede borrar. El original no se toca.
 */
internal object ProjectCopy {
    private const val WORD = " (copia)"
    /** Lo que se deja libre además de lo que ocupa la copia. */
    private const val SPARE = 50L * 1024 * 1024

    fun name(n: String) = Designs.cut(n, 60 - WORD.length) + WORD

    /**
     * Copia [files] de [from] a [to] y después [write]. [locked]: con el iPhone bloqueado no se pueden leer. Null si ha ido bien, o el motivo;
     * entonces no queda nada en [to]. Fuera del hilo de la interfaz: un vídeo puede tardar.
     */
    fun make(from: String, to: String, files: Collection<String>, locked: Boolean, space: DiskSpace? = AppDisk.space(), write: () -> Boolean): String? {
        val half = AppDisk.caches() + "/proyecto-a-medias"; val all = files.distinct()
        fun clean(dir: String) { AppDisk.list(dir).forEach { AppDisk.delete(it.path) }; AppDisk.delete(dir) }
        val sizes = all.map { AppDisk.size("$from/$it") ?: return "Falta uno de sus archivos: no se puede copiar entero. El original no ha cambiado." }
        val need = sizes.sum() + SPARE; val left = space?.let { it.important ?: it.free }
        if (left != null && left < need) return "No hay espacio para otra copia: hacen falta ${SizeFormat.bytes(need)} y quedan ${SizeFormat.bytes(left)}. El original no ha cambiado."
        clean(half)
        val ok = all.withIndex().all { (i, f) -> AppDisk.copy("$from/$f", "$half/$f", locked) && AppDisk.size("$half/$f") == sizes[i] } && all.all { AppDisk.move("$half/$it", "$to/$it") } && write()
        clean(half); if (ok) return null
        clean(to); return "No se ha podido copiar: puede faltar espacio. El original no ha cambiado."
    }
}
