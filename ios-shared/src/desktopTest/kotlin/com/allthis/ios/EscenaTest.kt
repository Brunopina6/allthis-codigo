package com.allthis.ios

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Las capturas cambian las pantallas en un solo hilo, como el iPhone: si no, alguna falla de vez en cuando sin motivo. */
class EscenaTest {
    @Test fun loLeidoEnSegundoPlanoLlegaEnElHiloDeLaPrueba() {
        var hilo: Thread? = null; var fuera: Thread? = null; var visto = 0
        val s = Escena(20, 20, Density(1f)) { var n by remember { mutableStateOf(0) }; visto = n; LaunchedEffect(Unit) { val v = withContext(Dispatchers.Default) { fuera = Thread.currentThread(); Thread.sleep(30); 7 }; hilo = Thread.currentThread(); delay(10); n = v } }
        try { repeat(100) { if (visto != 7) { s.render(it * 50_000_000L).close(); Thread.sleep(10) } } } finally { s.close() }
        assertEquals(7, visto); assertEquals(Thread.currentThread(), hilo); assertTrue(fuera != hilo)
    }
}
