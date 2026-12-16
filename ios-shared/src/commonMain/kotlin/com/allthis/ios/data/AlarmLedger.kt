package com.allthis.ios.data

// Qué se hace con cada alarma de AlarmKit (16-dic). Antes lo decidía Swift (iosApp/AllThis/AppleAlarms.swift) y aquí no se podía probar;
// ahora Swift solo hace las llamadas a iOS ([AlarmDoor]) y las decisiones están en este archivo, con sus pruebas (AlarmasRegistroTest).
// Dos reglas mandan sobre las demás:
//   - una alarma que suena, o que PUEDE estar sonando porque iOS no deja mirarlo, no se cancela nunca: la para la persona;
//   - ninguna alarma queda puesta sin estar apuntada, y nunca hay dos del mismo aviso a la misma hora.

/** Una alarma que iOS tiene ahora. [ringing]: está sonando. */
data class LiveAlarm(val id: String, val ringing: Boolean)

/** Las llamadas a iOS que necesita [AlarmLedger]. En el iPhone las hace Swift; en las pruebas, un doble. */
interface AlarmDoor {
    /** Las alarmas que tiene iOS (pueden incluir ajenas, dentro de LiveContainer), o null si ahora no lo dice. */
    fun current(): List<LiveAlarm>?
    fun allowed(): Boolean
    /** True si iOS la ha quitado. */
    fun cancel(id: String): Boolean
    fun schedule(id: String, title: String, epochSeconds: Long, done: (String?) -> Unit)
    fun freshId(): String
    /** Segundos desde 1970. */
    fun now(): Long
    /** El registro propio: clave del aviso → «id|segundos|título». */
    fun readRegistry(): Map<String, String>
    fun writeRegistry(registry: Map<String, String>)
}

object AlarmLedger {
    /** Alarmas que ya no son de ningún aviso pero aún no se han podido quitar (o están sonando): se reintenta en cada sincronización. */
    internal const val WAITING = "pendiente."
    /** Recién llegada su hora, iOS puede tardar un momento en decir que suena. */
    internal const val JUST_NOW = 60L

    private class Entry(val id: String, val at: Long, val title: String)
    private enum class Removal { GONE, MAYBE_RINGING, STUCK }

    private fun entry(value: String?): Entry? {
        val p = value?.split('|', limit = 3) ?: return null
        if (p.size < 3 || p[0].isBlank()) return null
        return Entry(p[0], p[1].toLongOrNull() ?: return null, p[2])
    }

    /** Quita una alarma solo si se sabe que no está sonando. Se vuelve a preguntar a iOS justo antes. */
    private fun remove(door: AlarmDoor, e: Entry): Removal {
        val live = door.current()
        val one = live?.firstOrNull { it.id == e.id }
        if (live != null && one == null) return Removal.GONE
        val late = door.now() - e.at
        // Sin la lista de iOS, una que aún no ha llegado a su hora no puede estar sonando; una que ya llegó, sí.
        if (one?.ringing == true || (late >= 0 && (one == null || late < JUST_NOW))) return Removal.MAYBE_RINGING
        return if (door.cancel(e.id)) Removal.GONE else Removal.STUCK
    }

    /**
     * Deja puestas exactamente [wanted]: conserva las que no han cambiado, quita las que sobran y pone las nuevas. [done]: las claves que
     * quedaron puestas (las demás van como aviso normal con sonido). El registro se guarda a cada paso, por si iOS cierra AllThis a mitad.
     */
    fun sync(door: AlarmDoor, wanted: List<AlarmSpec>, done: (List<String>) -> Unit) {
        val reg = LinkedHashMap(door.readRegistry())
        fun save() = door.writeRegistry(LinkedHashMap(reg))
        val list = wanted.distinctBy { it.key }
        fun same(e: Entry?, w: AlarmSpec) = e != null && e.at == w.epochSeconds && e.title == w.title

        // Una que no se pudo quitar y ahora vuelve a hacer falta tal cual: se recupera, en vez de poner otra igual.
        for (w in list) {
            val mine = reg[w.key]
            if (same(entry(mine), w)) continue
            val k = reg.keys.firstOrNull { it.startsWith(WAITING) && same(entry(reg[it]), w) } ?: continue
            val back = reg.remove(k) ?: continue
            entry(mine)?.let { reg[WAITING + it.id] = mine!! }
            reg[w.key] = back
        }
        val keys = list.map { it.key }.toSet()
        for (k in reg.keys.filter { it !in keys }) {
            val e = entry(reg[k])
            if (e == null || remove(door, e) == Removal.GONE) reg.remove(k)
        }
        save()
        if (!door.allowed()) return done(emptyList())

        val confirmed = ArrayList<String>()
        fun next(i: Int) {
            if (i >= list.size) return done(confirmed)
            val w = list[i]
            val raw = reg[w.key]
            val old = entry(raw)
            if (old != null) {
                val live = door.current()
                // Si iOS no dice cuáles tiene, se confía en el registro: ponerla otra vez podría dejar dos.
                if (same(old, w) && (live == null || live.any { it.id == old.id })) { confirmed += w.key; return next(i + 1) }
                val r = remove(door, old)
                // Solo ha cambiado el texto y la de antes sigue ahí: sonará a su hora. Otra más sería un duplicado.
                if (r != Removal.GONE && old.at == w.epochSeconds) { confirmed += w.key; return next(i + 1) }
                if (r != Removal.GONE) reg[WAITING + old.id] = raw!!
                reg.remove(w.key)
                save()
            } else if (raw != null) { reg.remove(w.key); save() }
            if (w.epochSeconds <= door.now()) return next(i + 1)
            val id = door.freshId()
            reg[w.key] = "$id|${w.epochSeconds}|${w.title}"
            save()
            door.schedule(id, w.title, w.epochSeconds) { error ->
                // Si dio error pero iOS la tiene, está puesta.
                if (error == null || door.current()?.any { it.id == id } == true) confirmed += w.key
                else { reg.remove(w.key); save() }
                next(i + 1)
            }
        }
        next(0)
    }
}
