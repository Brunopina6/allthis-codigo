package com.allthis.ios.data

/** Un archivo dentro de la carpeta de AllThis. [path] es absoluta; [modified] en milisegundos. */
data class DiskEntry(val path: String, val size: Long, val modified: Long)

/** Espacio del teléfono en bytes. [important]: lo que iOS liberaría para algo importante (puede ser mayor que [free]). */
data class DiskSpace(val total: Long, val free: Long, val important: Long?)

/**
 * Archivos de la propia app (iPhone: su contenedor; iOS no deja ver los de otras apps). Rutas absolutas.
 * Nada de aquí ejecuta archivos: solo lee, mueve y borra lo que la app pide de forma expresa.
 */
expect object AppDisk {
    /** Carpeta Documentos de AllThis (datos, grabaciones, descargas…). */
    fun documents(): String
    /** Library/Caches: caché que iOS y la app pueden regenerar. */
    fun caches(): String
    /** tmp/: temporales de la app. */
    fun temp(): String
    /** Todos los archivos bajo [dir] (recursivo; sin carpetas ni enlaces). */
    fun list(dir: String): List<DiskEntry>
    /** Hasta [max] bytes desde [offset]; vacío al final; null si no se puede leer. */
    fun read(path: String, offset: Long, max: Int): ByteArray?
    fun size(path: String): Long?
    fun exists(path: String): Boolean
    /** Mueve (crea la carpeta de destino). No sobrescribe: falla si [to] ya existe. */
    fun move(from: String, to: String): Boolean
    /** Copia exacta sin abrirla en memoria. Tampoco sobrescribe. [locked]: con la protección de [writeText]; sin ella, la copia queda con la del original. */
    fun copy(from: String, to: String, locked: Boolean = true): Boolean
    /** Borra un archivo o una carpeta vacía. */
    fun delete(path: String): Boolean
    fun readText(path: String): String?
    /** Escritura atómica y protegida por iOS. */
    fun writeText(path: String, text: String): Boolean
    /** Igual que [writeText], con los bytes tal cual. */
    fun writeBytes(path: String, bytes: ByteArray): Boolean
    /** Añade al final de un archivo que ya existe (temporales grandes que se escriben a trozos). No es atómico. */
    fun append(path: String, bytes: ByteArray): Boolean
    /** Si [path] está marcado para que iOS no lo meta en la copia del iPhone (iCloud u ordenador). Null si no se sabe. */
    fun leftOut(path: String): Boolean?
    /** Pone o quita esa marca a una carpeta, con todo lo que tenga dentro. Falso si iOS no la acepta. */
    fun leaveOut(path: String, out: Boolean): Boolean
    /** Pone a un archivo que ya existe la protección de [writeText]: con el iPhone bloqueado no se puede leer. Falso si iOS no la aplica. */
    fun protect(path: String): Boolean
    /** Para un archivo ya terminado que se va a compartir: si otra app lo estaba leyendo al bloquear el iPhone, puede acabar. */
    fun handOver(path: String)
    fun space(): DiskSpace?
    /** [name] con sus tildes escritas siempre igual: iOS puede devolver «ó» como una letra o como dos, y se ven idénticas. Solo para comparar. */
    fun composed(name: String): String
}
