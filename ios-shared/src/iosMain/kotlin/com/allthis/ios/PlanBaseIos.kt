@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package com.allthis.ios.data

import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlin.native.ReportUnhandledExceptionHook
import kotlin.native.setUnhandledExceptionHook
import kotlin.native.terminateWithUnhandledException
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSDictionary
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.writeData
import platform.Foundation.NSLock
import platform.Foundation.NSLog
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dictionaryWithContentsOfFile
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecDuplicateItem
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIDevice
import platform.posix.getenv

// Base común en el iPhone (10-dic): modo de instalación, registro técnico, Llavero genérico y gancho de cierres.

/**
 * Dentro de LiveContainer: `LC_HOME_PATH` existe (LiveContainer, LCBootstrap.m, lo fija antes de abrir la app invitada) o la app
 * se carga desde una carpeta de datos y su anfitrión aparece entre los paquetes cargados ([HostApp]). Instalada directamente, la
 * app vive en «…/Bundle/Application/…».
 */
actual object HostEnv {
    actual fun info(): HostInfo {
        val own = NSBundle.mainBundle.bundlePath
        val lcHome = getenv("LC_HOME_PATH")?.toKString()
        val host = runCatching { HostApp.hostBundle() }.getOrNull()
        val mode = when {
            lcHome != null || host != null -> InstallMode.LIVECONTAINER
            own.contains("/Bundle/Application/") -> InstallMode.DIRECT
            else -> InstallMode.UNKNOWN
        }
        val hostPlist = host?.let { NSDictionary.dictionaryWithContentsOfFile("$it/Info.plist") }
        fun hostString(key: String): String? = (hostPlist?.get(key) as? String)?.takeIf { it.isNotBlank() }
        val home = getenv("HOME")?.toKString()?.trimEnd('/')
        // La carpeta de datos solo sirve si HOME es la del contenedor de AllThis (no la de LiveContainer).
        val folder = if (mode == InstallMode.LIVECONTAINER && home != null && home != lcHome?.trimEnd('/') && home.contains("/Data/Application/"))
            home.substringAfterLast('/').takeIf { it.isNotBlank() } else null
        val declared = InstallModes.keysOfInterest.filter { k ->
            if (mode == InstallMode.LIVECONTAINER) hostPlist?.get(k) != null else NSBundle.mainBundle.objectForInfoDictionaryKey(k) != null
        }.toSet()
        return HostInfo(
            mode = mode,
            hostName = if (mode == InstallMode.LIVECONTAINER) hostString("CFBundleDisplayName") ?: hostString("CFBundleName") ?: host?.substringAfterLast('/')?.removeSuffix(".app") ?: "LiveContainer" else null,
            hostVersion = hostString("CFBundleShortVersionString"),
            bundleName = if (mode == InstallMode.LIVECONTAINER) own.trimEnd('/').substringAfterLast('/').takeIf { it.endsWith(".app") } else null,
            containerFolder = folder,
            iosVersion = UIDevice.currentDevice.systemVersion,
            declared = declared,
            appVersion = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String).orEmpty(),
            // LiveContainer guarda los ajustes de cada app junto a ella; si la clave no está, es que no se ha tocado: apagado. Solo se lee.
            notifyFix = if (mode != InstallMode.LIVECONTAINER) null
                else NSDictionary.dictionaryWithContentsOfFile("${own.trimEnd('/')}/LCAppInfo.plist")?.let { (it["fixLocalNotification"] as? Boolean) ?: false },
        )
    }
}

/** `Documents/registro-tecnico.txt` y `Documents/ultimo-cierre.txt`, legibles desde el primer desbloqueo; copia en `NSLog` (go-ios syslog). */
actual object TechLogDisk {
    private val lock = NSLock()

    private fun dir(): String = (NSFileManager.defaultManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL).path!!
    private fun logPath() = dir() + "/registro-tecnico.txt"
    private fun crashPath() = dir() + "/ultimo-cierre.txt"

    private inline fun <T> locked(f: () -> T): T {
        lock.lock()
        try { return f() } finally { lock.unlock() }
    }

    private fun readFile(path: String): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)

    private fun writeFile(path: String, text: String): Boolean =
        text.encodeToByteArray().toNSData().writeToFile(path, NSDataWritingAtomic or NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication, null)

    /**
     * Añade al final con `NSFileHandle` (sin leer ni reescribir el archivo entero). Si aún no existe, o el iPhone no deja abrirlo,
     * se escribe entero como antes, con la protección de archivo.
     */
    actual fun append(line: String) {
        // 10-dic: NUNCA pasar argumentos variádicos a NSLog desde Kotlin/Native ("%@" con un String cerraba la app al arrancar:
        // EXC_BAD_ACCESS en _NSDescriptionWithStringProxyFunc). Se pasa solo el formato, con los % escapados.
        NSLog("AllThis " + line.replace("%", "%%"))
        val bytes = (line + "\n").encodeToByteArray().toNSData()
        locked {
            val handle = if (NSFileManager.defaultManager.fileExistsAtPath(logPath())) NSFileHandle.fileHandleForWritingAtPath(logPath()) else null
            val ok = handle != null && handle.seekToEndReturningOffset(null, null) && handle.writeData(bytes, null)
            handle?.closeAndReturnError(null)
            if (!ok) writeFile(logPath(), readFile(logPath()).orEmpty() + line + "\n")
        }
    }

    actual fun read(): String = locked { readFile(logPath()).orEmpty() }

    actual fun rewrite(change: (String) -> String) {
        locked { writeFile(logPath(), change(readFile(logPath()).orEmpty())) }
    }

    actual fun readCrash(): String? = locked { readFile(crashPath()) }

    actual fun writeCrash(text: String) {
        NSLog("AllThis cierre " + text.replace("%", "%%"))
        locked { writeFile(crashPath(), text) }
    }

    actual fun clearCrash() {
        locked { if (NSFileManager.defaultManager.fileExistsAtPath(crashPath())) NSFileManager.defaultManager.removeItemAtPath(crashPath(), null) }
    }
}

/** Llavero (`kSecClassGenericPassword`), siempre «ThisDeviceOnly»: no va a iCloud ni a las copias. Generaliza lo de [VaultKeys]. */
actual object SecretStore {
    private fun dict(pairs: List<Pair<CFStringRef?, CFTypeRef?>>): CFDictionaryRef? {
        val d = CFDictionaryCreateMutable(null, pairs.size.convert(), kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        pairs.forEach { CFDictionaryAddValue(d, it.first, it.second) }
        return d
    }

    private fun <T> withQuery(service: String, account: String, pairs: List<Pair<CFStringRef?, CFTypeRef?>>, block: (CFDictionaryRef?) -> T): T {
        val s = CFBridgingRetain(service)
        val a = CFBridgingRetain(account)
        val q = dict(listOf<Pair<CFStringRef?, CFTypeRef?>>(kSecClass to kSecClassGenericPassword, kSecAttrService to s, kSecAttrAccount to a) + pairs)
        try { return block(q) } finally { CFRelease(q); CFRelease(s); CFRelease(a) }
    }

    actual fun load(service: String, account: String): ByteArray? =
        withQuery(service, account, listOf(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)) { q ->
            memScoped {
                val out = alloc<CFTypeRefVar>()
                if (SecItemCopyMatching(q, out.ptr) != errSecSuccess) null
                else (CFBridgingRelease(out.value) as? NSData)?.toByteArray()
            }
        }

    /** Sin `kSecReturnData`: se pregunta si está, sin descifrarlo ni traerlo a la memoria de la app. */
    actual fun exists(service: String, account: String): Boolean =
        withQuery(service, account, listOf<Pair<CFStringRef?, CFTypeRef?>>(kSecMatchLimit to kSecMatchLimitOne)) { q -> SecItemCopyMatching(q, null) == errSecSuccess }

    actual fun save(service: String, account: String, value: ByteArray, access: SecretAccess, overwrite: Boolean): String? {
        val data = CFBridgingRetain(value.toNSData())
        val acc = if (access == SecretAccess.WHEN_UNLOCKED) kSecAttrAccessibleWhenUnlockedThisDeviceOnly else kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        try {
            val added = withQuery(service, account, listOf(kSecValueData to data, kSecAttrAccessible to acc)) { q -> SecItemAdd(q, null) }
            if (added == errSecSuccess) return null
            if (added != errSecDuplicateItem) return "El Llavero de iOS no ha dejado guardar la clave (código $added)."
            if (!overwrite) return "Ya hay una clave guardada."
            val changes = dict(listOf(kSecValueData to data, kSecAttrAccessible to acc))
            try {
                val updated = withQuery(service, account, emptyList()) { q -> SecItemUpdate(q, changes) }
                return if (updated == errSecSuccess) null else "El Llavero de iOS no ha dejado cambiar la clave (código $updated)."
            } finally { CFRelease(changes) }
        } finally { CFRelease(data) }
    }

    actual fun delete(service: String, account: String): String? {
        val st = withQuery(service, account, emptyList()) { q -> SecItemDelete(q) }
        return if (st == errSecSuccess || st == errSecItemNotFound) null else "El Llavero de iOS no ha dejado quitar la clave (código $st)."
    }
}

// ── Gancho de cierres de Kotlin (plan 3.0 B5) ──
// No se usa NSSetUncaughtExceptionHandler: LiveContainer lo anula y guarda él las excepciones de Objective-C (LCBootstrap.m).

private var previousHook: ReportUnhandledExceptionHook? = null
private var hookInstalled = false

/** Guarda el tipo y la pila del cierre en `ultimo-cierre.txt` (sin el mensaje) y deja seguir al gancho anterior o a Kotlin. */
internal fun installCrashHook() {
    if (hookInstalled) return
    hookInstalled = true
    previousHook = setUnhandledExceptionHook { t ->
        runCatching { TechLog.crashNow("kotlin", t) }
        previousHook?.invoke(t) ?: terminateWithUnhandledException(t)
    }
}
