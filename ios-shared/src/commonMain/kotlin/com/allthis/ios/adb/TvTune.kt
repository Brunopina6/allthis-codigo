package com.allthis.ios.adb

import kotlinx.serialization.Serializable

// =====================================================================================================
// «Optimizar mi TV» (16-dic, 0.16.0). Implementación propia. Se estudió cómo trabaja cleanyourtv (licencia MIT) y no se ha
// copiado código ni listas: aquí se mira qué usa ESE televisor en este momento y solo se ofrece lo demás.
// Reglas: lo que no se ha podido comprobar no se toca; antes de cambiar un ajuste se guarda cómo estaba; después de cada
// cambio se comprueba que el TV sigue teniendo pantalla de inicio, y si no, se deshace y se para.
// =====================================================================================================

/** Cómo estaba un ajuste del TV antes del primer cambio. [before] null = no tenía valor. Se borra al restaurarlo. */
@Serializable
data class TvSettingBackup(val deviceId: String, val key: String, val before: String? = null, val time: Long = 0)

/** Lo que el TV está usando ahora. [checked] false = no se ha podido comprobar todo y solo vale el catálogo. */
internal data class TvFacts(
    val home: String? = null,
    /** Paquete → por qué no se puede desactivar. */
    val inUse: Map<String, String> = emptyMap(),
    /** Con icono propio en la pantalla de inicio: la persona sabe si la usa. */
    val icons: Set<String> = emptySet(),
    val checked: Boolean = false,
)

internal object TvFactsReader {
    private suspend fun AdbExecutor.read(c: ShellCommand): String? = shell(c).takeIf { it.ok }?.output

    suspend fun home(adb: AdbExecutor): String? = adb.read(TvCommands.currentHome())?.let { TvParsers.components(it).lastOrNull() }

    suspend fun read(adb: AdbExecutor): TvFacts {
        val inUse = LinkedHashMap<String, String>()
        val home = home(adb)
        home?.let { inUse[it] = "Es la pantalla de inicio del TV" }
        // Cada una de estas listas tiene que haberse podido leer: si falta una, no se sabe qué romperíamos.
        val required = listOf(
            TvCommands.homes() to "Puede ser la pantalla de inicio",
            TvCommands.tvInputs() to "Lleva los canales o las entradas HDMI",
            TvCommands.keyboards() to "Es un teclado del TV",
            TvCommands.settingsScreens() to "Abre los ajustes del TV",
            TvCommands.channelViewers() to "Abre los canales de televisión",
        ) + TvCommands.inUseSettings.map { (key, why) -> TvCommands.secure(key) to why }
        var complete = home != null
        for ((c, why) in required) {
            val out = adb.read(c)
            if (out == null) complete = false else TvParsers.components(out).forEach { if (it !in inUse) inUse[it] = why }
        }
        val icons = adb.read(TvCommands.icons())
        return TvFacts(home, inUse, icons?.let { TvParsers.components(it).toSet() }.orEmpty(), complete && icons != null)
    }
}

/** Qué se puede hacer en este modelo, dicho antes de tocar nada. */
internal data class TvCompat(val level: Level, val notes: List<String>) {
    enum class Level(val label: String) { Full("Compatible"), Limited("Compatible con límites"), None("No compatible") }

    companion object {
        const val untested = "AllThis no se ha probado en este modelo concreto: empieza con un solo cambio y comprueba el TV."

        fun of(info: DeviceInfo?, props: Map<String, String>, features: String?, user: String?, facts: TvFacts): TvCompat {
            val sdk = info?.sdk ?: return TvCompat(Level.None, listOf("No se ha podido leer la versión de Android."))
            if (sdk < 21) return TvCompat(Level.None, listOf("Android es demasiado antiguo: no permite desactivar aplicaciones de forma reversible."))
            if (user?.trim()?.toIntOrNull()?.let { it != 0 } == true) return TvCompat(Level.None, listOf("El TV está en otro perfil de usuario. Cambia al perfil principal."))
            val notes = ArrayList<String>()
            val tv = features != null && ("android.software.leanback" in features || "android.hardware.type.television" in features)
            if (!tv) notes += "No se presenta como un televisor."
            if (!facts.checked) notes += "El TV no deja comprobar todo lo que está usando. Solo se ofrece lo del catálogo, no las aplicaciones preinstaladas."
            if (info.manufacturer?.contains("amazon", true) == true) notes += "Fire TV: Amazon puede rechazar cambios o deshacerlos al actualizar."
            val level = if (notes.isEmpty()) Level.Full else Level.Limited
            if (props["ro.adb.secure"] == "0") notes += "Seguridad: este TV acepta órdenes de cualquier equipo de tu red sin preguntar. Apaga la depuración cuando termines."
            return TvCompat(level, notes + untested)
        }
    }
}

/** Un cambio de ajustes que se ofrece, con su efecto contado antes de aceptarlo. */
internal enum class TvTweak(val label: String, val effect: String, val value: String) {
    FastAnimations("Animaciones el doble de rápidas", "Los menús del TV responden antes. No libera memoria ni cambia la imagen.", "0.5"),
    NoAnimations("Sin animaciones", "Los menús cambian de golpe. Alguna aplicación puede verse brusca.", "0"),
    ;
    val settings: List<TvSetting> get() = TvSetting.entries
}

internal data class TuneResult(val restored: List<TvSettingBackup>, val error: String?)

/** Cambia ajustes guardando antes cómo estaban, y comprueba que el TV los ha aceptado. */
internal class TvTuner(private val adb: AdbExecutor, private val deviceId: String, private val clock: () -> Long) {
    /** (se ha podido leer, valor). Un valor raro cuenta como no leído: no se podría volver a escribir. */
    private suspend fun current(s: TvSetting): Pair<Boolean, String?> {
        val r = adb.shell(TvCommands.getSetting(s))
        val v = r.output.trim()
        return when {
            !r.ok -> false to null
            v == "null" || v.isEmpty() -> true to null
            TvSetting.validValue(v) -> true to v
            else -> false to null
        }
    }

    /**
     * [saved]: copias que ya había (la primera manda: es el estado original). [save] guarda la copia ANTES de cambiar nada, para
     * que se pueda deshacer aunque se corte la conexión a mitad; si dice false, no se toca nada. @return null si fue bien, o el motivo.
     */
    suspend fun apply(t: TvTweak, saved: List<TvSettingBackup>, save: (List<TvSettingBackup>) -> Boolean): String? {
        val before = t.settings.map { s ->
            val (ok, v) = current(s)
            if (!ok) return "El TV no deja leer «${s.key}». No se ha cambiado nada."
            TvSettingBackup(deviceId, s.key, v, clock())
        }
        val known = saved.filter { it.deviceId == deviceId }.map { it.key }.toSet()
        if (!save(before.filter { it.key !in known })) return "No se ha cambiado nada: el iPhone no ha podido guardar cómo estaba."
        for (s in t.settings) {
            val sent = adb.shell(TvCommands.putSetting(s, t.value)).ok
            if (!sent || current(s).second?.toDoubleOrNull() != t.value.toDouble()) return "El TV no ha aceptado el cambio. Pulsa «Dejarlo como estaba»."
        }
        return null
    }

    /** Devuelve cada ajuste a su valor. Da los restaurados y comprobados (ya no hace falta guardarlos) y el primer error. */
    suspend fun restore(saved: List<TvSettingBackup>): TuneResult {
        val done = ArrayList<TvSettingBackup>()
        var error: String? = null
        for (b in saved.filter { it.deviceId == deviceId }) {
            val s = TvSetting.of(b.key) ?: continue
            val v = b.before
            val sent = adb.shell(if (v == null) TvCommands.deleteSetting(s) else TvCommands.putSetting(s, v)).ok
            val (read, now) = current(s)
            if (sent && read && (now == v || now != null && v != null && now.toDouble() == v.toDouble())) done += b
            else if (error == null) error = "El TV no ha aceptado devolver «${b.key}» a su valor. Sigue guardado para volver a intentarlo."
        }
        return TuneResult(done, error)
    }
}
