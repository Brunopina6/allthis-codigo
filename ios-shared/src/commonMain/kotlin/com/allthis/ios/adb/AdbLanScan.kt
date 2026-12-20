package com.allthis.ios.adb

import com.allthis.ios.data.AddrClass
import com.allthis.ios.data.LanInventory
import com.allthis.ios.data.LanPlan
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetPolicy
import com.allthis.ios.data.TcpOutcome
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Cómo acabó la búsqueda del puerto 5555. */
internal enum class ScanEnd { DONE, CANCELLED, TIMEOUT, DENIED, NO_LAN }

/** Progreso y final de la búsqueda del puerto 5555 en la Wi-Fi. */
internal data class LanScan(
    val subnet: String? = null,
    val done: Int = 0,
    val total: Int = 0,
    val found: Int = 0,
    val end: ScanEnd? = null,
    /** Por qué no se pudo buscar, o qué parte de la red se dejó fuera. */
    val note: String? = null,
) {
    val running: Boolean get() = end == null
}

/**
 * Búsqueda del ADB clásico (puerto 5555) en la propia Wi-Fi, para los TV que no se anuncian por Bonjour (Fire TV, muchos TV Box).
 * Solo abre y cierra una conexión TCP con cada IP privada de la subred real del iPhone (`en0`, con su máscara; si es mayor que /24,
 * solo la /24 del iPhone, y se dice). Nunca envía nada: ni órdenes ni autenticación. Un puerto abierto es solo un CANDIDATO: no
 * prueba que sea un TV ni que sea ADB; se confirma con el anuncio Bonjour o cuando la persona conecta.
 * Sockets: como mucho [CONCURRENCY] abiertos a la vez, contando también los de búsquedas anteriores aún sin cerrar: el permiso se
 * devuelve cuando el sistema contesta (cada intento termina solo en [timeoutMs]), no al cancelar.
 */
internal object AdbLanScan {
    const val PORT = 5555
    const val CONCURRENCY = 32
    /** Una TV en la misma Wi-Fi contesta en milisegundos; las IP vacías tardan esto. */
    internal var timeoutMs = 700
    /** Plazo de toda la búsqueda. */
    internal var totalMs = 15_000L

    /** Compartido entre búsquedas: así una nueva no suma sockets a los que aún siguen abiertos. */
    private val gate = Semaphore(CONCURRENCY)
    /** Sockets abiertos ahora mismo, de esta búsqueda o de anteriores. */
    val inFlight: Int get() = CONCURRENCY - gate.availablePermits

    fun plan(ifaces: List<NetInterface>): Pair<LanPlan?, String?> = LanInventory.plan(ifaces)

    /**
     * [tcp] abre y cierra una conexión y avisa una vez (en el hilo principal en iOS). [onUpdate] recibe el progreso; [onFound], cada
     * IP con el puerto abierto, en cuanto se sabe. Devuelve el estado final; al cancelar la corrutina, lanza la cancelación.
     */
    suspend fun run(
        ifaces: List<NetInterface>,
        tcp: (host: String, port: Int, timeoutMs: Int, onResult: (TcpOutcome) -> Unit) -> Unit,
        onUpdate: (LanScan) -> Unit,
        onFound: (String) -> Unit,
    ): LanScan {
        val (plan, why) = plan(ifaces)
        if (plan == null) return LanScan(end = ScanEnd.NO_LAN, note = why).also(onUpdate)
        val hosts = plan.hosts.filter { plan.contains(it) && NetPolicy.classify(it) == AddrClass.PRIVATE }.take(256)
        var s = LanScan(plan.subnet, 0, hosts.size, note = if (plan.narrowed) "Tu red es mayor: solo se ha buscado en ${plan.subnet}, la parte del iPhone." else null)
        onUpdate(s)
        var denied = 0
        val lock = kotlinx.coroutines.sync.Mutex()
        val finished = withTimeoutOrNull(totalMs) {
            coroutineScope {
                for (ip in hosts) {
                    gate.acquire()
                    var opened = false
                    // ATOMIC: el cuerpo se ejecuta aunque se cancele antes de empezar, para que el `finally` devuelva el permiso.
                    launch(start = CoroutineStart.ATOMIC) {
                        val r = try {
                            suspendCancellableCoroutine { c ->
                                if (!c.isActive) return@suspendCancellableCoroutine
                                opened = true
                                tcp(ip, PORT, timeoutMs) { o ->
                                    gate.release()
                                    if (c.isActive) c.resumeWith(Result.success(o))
                                }
                            }
                        } finally {
                            // Cancelada antes de abrir la conexión: el permiso no lo devolverá nadie más.
                            if (!opened) gate.release()
                        }
                        // Las respuestas pueden llegar desde varios hilos: el recuento, de una en una.
                        lock.withLock {
                            if (r.localDenied) denied++
                            s = s.copy(done = s.done + 1, found = s.found + if (r.ok) 1 else 0)
                            if (r.ok) onFound(ip)
                            onUpdate(s)
                        }
                    }
                }
            }
            true
        }
        val end = when {
            // iOS no deja enviar sin el permiso de Red local: casi todas las direcciones se rechazan al momento.
            s.found == 0 && denied > 0 && denied * 2 >= maxOf(s.done, 1) -> ScanEnd.DENIED
            finished == null -> ScanEnd.TIMEOUT
            else -> ScanEnd.DONE
        }
        return s.copy(end = end).also(onUpdate)
    }
}
