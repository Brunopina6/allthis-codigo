package com.allthis.ios

import com.allthis.ios.data.VideoRetry
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Cuando iOS no puede dibujar la vista previa: se prueba otra vez sin entrar en un bucle. El reproductor real se prueba en el iPhone simulado. */
class VideoReintentoTest {
    private var ahora = 1_000_000L
    private val r = VideoRetry { ahora }

    @Test fun pruebaTresVecesCadaVezMasTardeYLoDeja() {
        val esperas = List(3) { val e = assertNotNull(r.next()); ahora += e; e }
        assertEquals(esperas.sorted(), esperas); assertEquals(3, esperas.toSet().size)
        assertNull(r.next()); assertNull(r.next(), "sigue sin probar mientras falle seguido")
    }

    @Test fun trasUnRatoBienOUnCambioEmpiezaDeNuevo() {
        val primera = r.next(); repeat(3) { r.next() }; assertNull(r.next())
        ahora += 16_000; assertEquals(primera, r.next())
        repeat(3) { r.next() }; assertNull(r.next()); r.reset(); assertEquals(primera, r.next())
    }
}
