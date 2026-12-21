package com.allthis.ios.data

// Dobles deterministas de la base común (10-dic) para las pruebas de escritorio: el modo de instalación se fija a mano, el
// registro técnico y el Llavero van en memoria.

actual object HostEnv {
    /** En las pruebas: la instalación que «detecta» la app. */
    var current = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())
    /** En las pruebas: cuántas lecturas seguidas fallan (como si iOS no dejara leer el entorno en ese instante). */
    var failures = 0
    actual fun info(): HostInfo {
        if (failures > 0) { failures--; error("entorno no disponible") }
        return current
    }
    fun reset() { current = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet()); failures = 0 }
}

actual object TechLogDisk {
    private val lock = Any()
    private val log = StringBuilder()
    private var crash: String? = null
    actual fun append(line: String) { synchronized(lock) { log.append(line).append('\n') } }
    actual fun read(): String = synchronized(lock) { log.toString() }
    actual fun rewrite(change: (String) -> String) { synchronized(lock) { val next = change(log.toString()); log.setLength(0); log.append(next) } }
    actual fun readCrash(): String? = synchronized(lock) { crash }
    actual fun writeCrash(text: String) { synchronized(lock) { crash = text } }
    actual fun clearCrash() { synchronized(lock) { crash = null } }
    fun reset() { synchronized(lock) { log.setLength(0); crash = null } }
}

actual object SecretStore {
    private val items = mutableMapOf<Pair<String, String>, Pair<ByteArray, SecretAccess>>()
    /** En las pruebas: simula que el Llavero no deja guardar. */
    var refuse = false
    actual fun save(service: String, account: String, value: ByteArray, access: SecretAccess, overwrite: Boolean): String? {
        if (refuse) return "El Llavero de iOS no ha dejado guardar la clave."
        val k = service to account
        if (k in items && !overwrite) return "Ya hay una clave guardada."
        items[k] = value.copyOf() to access
        return null
    }
    actual fun load(service: String, account: String): ByteArray? = items[service to account]?.first?.copyOf()
    actual fun exists(service: String, account: String): Boolean = (service to account) in items
    actual fun delete(service: String, account: String): String? { items.remove(service to account); return null }
    fun accessOf(service: String, account: String): SecretAccess? = items[service to account]?.second
    fun reset() { items.clear(); refuse = false }
}
