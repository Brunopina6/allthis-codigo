package com.allthis.ios.data

import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import platform.CoreGraphics.*
import platform.Foundation.writeToFile
import platform.UIKit.*
import platform.darwin.*
import platform.posix.QOS_CLASS_USER_INITIATED
import platform.posix.usleep
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/**
 * Los casos de PhotoCases.kt con el motor DE VERDAD de iOS (Core Image y las capas de la pantalla). Este archivo solo entra en la app del iPhone
 * simulado: la IPA no lo lleva. La llama PhotoCheckView.swift y la mira PhotoLayersTests.swift.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object PhotoCheck {
    private val BGRA = CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little

    private fun canvas(w: Int, h: Int, solid: Boolean, draw: () -> Unit): UIImage {
        val f = UIGraphicsImageRendererFormat().apply { setScale(1.0); setOpaque(solid); setPreferredRange(UIGraphicsImageRendererFormatRangeStandard) }
        return UIGraphicsImageRenderer(size = CGSizeMake(w.toDouble(), h.toDouble()), format = f).imageWithActions { draw() }
    }
    private fun box(x: Double, y: Double, w: Double, h: Double, r: Int, g: Int, b: Int) { UIColor(red = r / 255.0, green = g / 255.0, blue = b / 255.0, alpha = 1.0).setFill(); UIRectFill(CGRectMake(x, y, w, h)) }

    /** 4 bytes por píxel (azul, verde, rojo, opacidad), con el color ya multiplicado; la primera fila, la de arriba. */
    private fun <T> bitmap(px: ByteArray, w: Int, h: Int, use: (CGContextRef?) -> T): T = px.usePinned { p ->
        val cs = CGColorSpaceCreateWithName(kCGColorSpaceSRGB); val c = CGBitmapContextCreate(p.addressOf(0), w.convert(), h.convert(), 8u, (w * 4).convert(), cs, BGRA)
        try { use(c) } finally { CGContextRelease(c); CGColorSpaceRelease(cs) }
    }

    private object Phone : CaseLab {
        private var n = 0
        override val ui = Dispatchers.Main
        override val turns = true
        private fun file(ext: String) = AppDisk.temp() + "/caso-${n++}.$ext"

        override fun photo(w: Int, h: Int, turned: Boolean, other: Boolean): String = autoreleasepool {
            val u = canvas(if (turned) h else w, if (turned) w else h, true) {
                // Guardada un cuarto a la izquierda, con «girar a la derecha para verla» apuntado (EXIF 6), como el iPhone en vertical.
                if (turned) CGContextConcatCTM(UIGraphicsGetCurrentContext(), CGAffineTransformMake(0.0, -1.0, 1.0, 0.0, 0.0, w.toDouble()))
                val a = w * 0.3; val b = h * 0.3
                val back = if (other) 40 else 110; box(0.0, 0.0, w.toDouble(), h.toDouble(), back, back, back)
                val four = listOf(Triple(200, 40, 40), Triple(40, 160, 40), Triple(40, 40, 200), Triple(200, 200, 40)).let { if (other) it.reversed() else it }
                four.forEachIndexed { k, (r, g, z) -> box(if (k % 2 == 0) 0.0 else w - a, if (k < 2) 0.0 else h - b, a, b, r, g, z) }
            }
            val out = if (turned) UIImage.imageWithCGImage(u.CGImage, 1.0, UIImageOrientation.UIImageOrientationRight) else u
            val path = file("jpg"); check(UIImageJPEGRepresentation(out, 0.95)?.writeToFile(path, atomically = true) == true) { "no se puede escribir la foto de prueba" }; path
        }

        override fun half(w: Int, h: Int): String = autoreleasepool {
            val u = canvas(w, h, false) { box(w / 2.0, 0.0, w / 2.0, h.toDouble(), 240, 130, 20) }
            val path = file("png"); check(UIImagePNGRepresentation(u)?.writeToFile(path, atomically = true) == true) { "no se puede escribir la imagen de prueba" }; path
        }

        /** Los píxeles tal como están guardados: si lo exportado dependiera de un giro apuntado, las esquinas lo dirían. */
        override fun read(path: String, side: Int): CasePic? = autoreleasepool {
            val c = UIImage.imageWithContentsOfFile(path)?.CGImage ?: return@autoreleasepool null
            val fullW = CGImageGetWidth(c).toInt(); val fullH = CGImageGetHeight(c).toInt(); val k = minOf(1.0, side.toDouble() / maxOf(fullW, fullH)); val w = (fullW * k).roundToInt(); val h = (fullH * k).roundToInt(); val raw = ByteArray(w * h * 4)
            bitmap(raw, w, h) { x -> CGContextSetInterpolationQuality(x, kCGInterpolationHigh); CGContextDrawImage(x, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), c) }
            CasePic(w, h, IntArray(w * h) { i ->
                val a = raw[i * 4 + 3].toInt() and 255; fun part(n: Int) = if (a == 0) 0 else minOf(255, ((raw[i * 4 + n].toInt() and 255) * 255 + a / 2) / a)
                (a shl 24) or (part(2) shl 16) or (part(1) shl 8) or part(0)
            }, fullW, fullH)
        }

        override fun memory(): Long = memScoped {
            val i = alloc<task_vm_info_data_t>(); val n = alloc<mach_msg_type_number_tVar>(); n.value = (sizeOf<task_vm_info_data_t>() / sizeOf<integer_tVar>()).convert()
            if (task_info(mach_task_self_, TASK_VM_INFO.convert(), i.ptr.reinterpret(), n.ptr) == KERN_SUCCESS) i.phys_footprint.toLong() else 0L
        }
    }

    private fun CasePic.picture(): UIImage? {
        val raw = ByteArray(w * h * 4); for (i in px.indices) { val c = px[i]; val a = c ushr 24; raw[i * 4] = ((c and 255) * a / 255).toByte(); raw[i * 4 + 1] = (((c shr 8) and 255) * a / 255).toByte(); raw[i * 4 + 2] = (((c shr 16) and 255) * a / 255).toByte(); raw[i * 4 + 3] = a.toByte() }
        return bitmap(raw, w, h) { x -> val i = CGBitmapContextCreateImage(x); val u = i?.let { UIImage.imageWithCGImage(it) }; CGImageRelease(i); u }
    }

    @Volatile private var watching = false
    @Volatile private var peak = 0L

    /** Lo más que se ha ocupado mientras se hace [what], y lo que se ocupaba antes. */
    internal inline fun peak(what: () -> Unit): Pair<Long, Long> { val from = watch(); val ended = dispatch_semaphore_create(0)
        dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED.convert(), 0u)) { look(); dispatch_semaphore_signal(ended) }
        try { what() } finally { watching = false; dispatch_semaphore_wait(ended, DISPATCH_TIME_FOREVER) }
        return peak to from }
    private fun watch(): Long { val from = Phone.memory(); peak = from; watching = true; return from }
    private fun look() { while (watching) { peak = maxOf(peak, Phone.memory()); usleep(5_000u) } }

    /** Fuera del hilo principal. Devuelve cuántos fallos hay. La memoria es la del simulador: orienta, no dice si cabe en un iPhone. */
    fun run(say: (String) -> Unit, show: (String, UIImage) -> Unit): Int = runBlocking {
        PhotoCases(Phone, say, { name, c -> c.picture()?.let { show(name, it) } }) { name, step ->
            val (peak, from) = peak { step() }
            say("DATO $name: memoria al exportar, de ${from / 1_000_000} a ${peak / 1_000_000} MB como mucho")
        }.run(listOf(4032 to 3024, 8064 to 6048))
    }
}
