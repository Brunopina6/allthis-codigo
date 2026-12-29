package com.allthis.ios.data

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Cuándo hay que pedir a Kotlin que suelte lo que ya no se usa al pintar un vídeo. Cada fotograma pasa por objetos de iOS que Kotlin no suelta hasta
 * que recoge, y no sabe lo que pesan: para él son unos bytes, y en 4K sujetan decenas de MB. Aquí se cuentan. Vale desde varios hilos a la vez.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class VideoWaste(private val most: Long) {
    private val held = AtomicLong(0)
    /** Se han dejado de usar [bytes]. True si con ellos se pasa otra vez de [most], y toca recoger: lo dice uno solo de los hilos. */
    fun add(bytes: Long): Boolean { val n = held.addAndFetch(bytes); return n / most > (n - bytes) / most }

    companion object {
        /** Lo que se deja juntar: unos tres fotogramas de 4K o quince de 1080p. Con menos se recogería a cada momento y la vista previa iría a tirones. */
        const val MOST = 192_000_000L
        /** Lo que sujeta un fotograma ya pintado de [w] × [h]: el resultado (4 bytes por píxel) y los [sources] vídeos de donde sale, que se cuentan a su tamaño (1,5 bytes por píxel). */
        fun frame(w: Long, h: Long, sources: Long): Long = w * h * 4 + sources * 3 / 2
    }
}

/**
 * Que exportar no llegue a dejar a la app sin memoria: iOS la cerraría sin avisar y se perdería lo que se estuviera haciendo. Con menos de [need] bytes
 * libres se recoge ([clean]) y se espera un poco sin pedir más fotogramas; si ni así hay sitio, se para y se dice. No quita nada del vídeo ni cambia su tamaño.
 * [free]: lo que le queda a la app; 0 al empezar es que no se sabe, y entonces no se para nunca. [rest]: esperar un momento; false si ya no hay que seguir.
 */
internal class VideoRoom(private val need: Long, private val free: () -> Long, private val clean: () -> Unit, private val rest: () -> Boolean) {
    private val known = free() > 0
    /** False si no queda sitio para seguir. */
    fun enough(): Boolean {
        if (!known || free() >= need) return true
        repeat(TRIES) { clean(); if (!rest()) return true; if (free() >= need) return true }
        return false
    }

    companion object {
        /** Esperas antes de rendirse; con las de 100 ms de la exportación, unos dos segundos. */
        const val TRIES = 20
        /** El límite es el de esta app: cerrar otras no lo sube. Abrirla de nuevo sí suelta lo que tuviera ocupado. */
        const val FULL = "AllThis se ha quedado sin memoria para un vídeo de este tamaño con todo lo que lleva. Elige un tamaño menor, o cierra AllThis del todo, ábrela y vuelve a probar. El proyecto está igual."
        /** Lo que tiene que quedar libre para seguir: seis fotogramas del resultado, que es lo que puede estar a medias a la vez, y nunca menos de 150 MB. */
        fun need(w: Int, h: Int): Long = maxOf(150_000_000L, w.toLong() * h * 4 * 6)
    }
}
