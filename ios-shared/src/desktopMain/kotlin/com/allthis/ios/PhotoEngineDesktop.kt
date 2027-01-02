package com.allthis.ios.data

import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/** Lo que nadie debería leer. */
private const val LOUD = 0xFFFF00FF.toInt()

/** Motor del ordenador (pruebas y escritorio): Java2D con interpolación bilineal y la misma matriz de color por píxel. Sin EXIF. */
actual object PhotoEngine {
    /** Para probar fallos: si no es null, render() falla con este motivo. */
    var failWith: String? = null
    /** Para probar cancelaciones: se llama antes de escribir cada archivo. */
    var wait: (String) -> Unit = {}
    /** Para probar lo que pasa mientras se exporta un diseño, que no va por [render]: se llama al comprobar cada archivo ya escrito. */
    @Volatile var written: (String) -> Unit = {}

    actual fun size(path: String): Pair<Int, Int>? = if (PhotoFormats.isRaw(path) && PhotoRaw.fake == null) null else runCatching {
        written(path)
        ImageIO.createImageInputStream(File(path)).use { s ->
            val r = ImageIO.getImageReaders(s).asSequence().firstOrNull() ?: return null
            try { r.input = s; r.getWidth(0) to r.getHeight(0) } finally { r.dispose() }
        }
    }.getOrNull()

    actual fun render(path: String, plan: RenderPlan, quality: Float, out: String): String? {
        wait(out)
        failWith?.let { return it }
        val src = open(path, plan) ?: return "No se puede leer la foto."; val dst = picture(src, plan)
        fun rows(im: BufferedImage) = object : PixelRows { override fun row(y: Int, out: IntArray) { im.getRGB(0, y, im.width, 1, out, 0, im.width) } }
        val pics = plan.photos.map { u -> u.plan(plan).let { q -> rows(picture(open(u.path, q) ?: return RenderPlan.NO_PHOTO, q)) } }
        // En el iPhone solo se dibuja el trozo que hace falta: fuera de él no se puede leer, y lo que se lea al lado se nota.
        val copies = plan.copies.map { c -> val all = rows(picture(c.path?.let { open(it, c.plan) ?: return RenderPlan.NO_PATCH } ?: src, c.plan)); object : PixelRows { override fun row(y: Int, out: IntArray) { check(y in c.top until c.bottom) { "fila $y fuera de ${c.top}..${c.bottom}" }; all.row(y, out); out.fill(LOUD, 0, c.left); out.fill(LOUD, c.right, c.plan.width) } } }
        val png = RenderPlan.png(out); val done = if (png) BufferedImage(plan.width, plan.height, BufferedImage.TYPE_INT_ARGB) else dst
        val passes = plan.passes(out, multiplied = false, pics, copies); val cut = plan.zones?.cut(png, multiplied = false) != null
        fun pass(p: PixelPass, to: BufferedImage, of: BufferedImage = dst) = p.run(plan.width, plan.height, { y, row -> of.getRGB(0, y, plan.width, 1, row, 0, plan.width) }) { y, row -> to.setRGB(0, y, plan.width, 1, row, 0, plan.width) }
        (if (cut) passes.dropLast(1) else passes).forEach { pass(it, dst) }
        if (png) done.createGraphics().apply { drawImage(dst, 0, 0, null); dispose() }
        if (cut) pass(passes.last(), done)
        plan.inked(multiplied = false)?.let { pass(it, done, done) }
        return write(done, png, quality, out)
    }

    /** Con perspectiva, que Java2D no hace: cada píxel se busca en la foto, mezclando los cuatro más cercanos. */
    private fun tilted(src: BufferedImage, plan: RenderPlan, dst: BufferedImage) {
        val w = src.width; val h = src.height; val im = if (src.type == BufferedImage.TYPE_INT_RGB) src else BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().apply { color = java.awt.Color.WHITE; fillRect(0, 0, w, h); drawImage(src, 0, 0, null); dispose() } }
        val px = (im.raster.dataBuffer as java.awt.image.DataBufferInt).data; val back = plan.lens.inverse(); val row = IntArray(plan.width)
        for (y in 0 until plan.height) {
            for (x in row.indices) {
                val (sx, sy) = back.map(x + 0.5, y + 0.5); val fx = (sx - 0.5).coerceIn(0.0, w - 1.0); val fy = (sy - 0.5).coerceIn(0.0, h - 1.0)
                val x0 = fx.toInt(); val y0 = fy.toInt(); val x1 = minOf(x0 + 1, w - 1); val y1 = minOf(y0 + 1, h - 1); val tx = fx - x0; val ty = fy - y0
                val a = px[y0 * w + x0]; val b = px[y0 * w + x1]; val c = px[y1 * w + x0]; val d = px[y1 * w + x1]
                fun mix(s: Int): Int { fun v(p: Int): Double { return ((p shr s) and 255).toDouble() }; return ((v(a) * (1 - tx) + v(b) * tx) * (1 - ty) + (v(c) * (1 - tx) + v(d) * tx) * ty + 0.5).toInt() shl s }
                row[x] = mix(16) or mix(8) or mix(0)
            }
            dst.setRGB(0, y, plan.width, 1, row, 0, plan.width)
        }
    }

    private fun open(path: String, plan: RenderPlan): BufferedImage? {
        if (PhotoFormats.isRaw(path) && PhotoRaw.fake == null) return null
        return (runCatching { ImageIO.read(File(path)) }.getOrNull() ?: return null).let { if (PhotoFormats.isRaw(path)) PhotoRaw.develop(it, plan.raw) else it }
    }

    /** La foto colocada y con el color de toda ella. */
    private fun picture(src: BufferedImage, plan: RenderPlan): BufferedImage {
        val dst = BufferedImage(plan.width, plan.height, BufferedImage.TYPE_INT_RGB)
        val g = dst.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            if (src.colorModel.hasAlpha()) { g.color = java.awt.Color.WHITE; g.fillRect(0, 0, plan.width, plan.height) }
            if (!plan.flat) tilted(src, plan, dst) else g.drawImage(src, AffineTransform(plan.a, plan.b, plan.c, plan.d, plan.tx, plan.ty), null)
        } finally { g.dispose() }
        val m = plan.color; val tone = plan.tone
        if (tone != null || !m.contentEquals(PhotoColor.identity)) {
            val row = IntArray(plan.width); val c = FloatArray(3)
            for (y in 0 until plan.height) {
                dst.getRGB(0, y, plan.width, 1, row, 0, plan.width)
                for (x in row.indices) {
                    val p = row[x]
                    val (r, gg, b) = PhotoColor.apply(m, ((p shr 16) and 255) / 255f, ((p shr 8) and 255) / 255f, (p and 255) / 255f)
                    c[0] = r; c[1] = gg; c[2] = b; tone?.look(r, gg, b, c)
                    row[x] = (0xFF shl 24) or ((c[0] * 255 + 0.5f).toInt() shl 16) or ((c[1] * 255 + 0.5f).toInt() shl 8) or (c[2] * 255 + 0.5f).toInt()
                }
                dst.setRGB(0, y, plan.width, 1, row, 0, plan.width)
            }
        }
        return dst
    }

    private fun write(done: BufferedImage, png: Boolean, quality: Float, out: String): String? {
        // Se escribe aparte y se cambia de golpe: un fallo no deja medio archivo.
        val target = File(out); target.parentFile?.mkdirs()
        val tmp = File(out + ".part")
        return runCatching {
            if (png) check(ImageIO.write(done, "png", tmp)) else ImageIO.getImageWritersByFormatName("jpg").next().let { w -> ImageIO.createImageOutputStream(tmp).use { os ->
                w.output = os
                val p = w.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = quality.coerceIn(0.1f, 1f) }
                w.write(null, IIOImage(done, null, null), p)
                w.dispose()
            } }
            target.delete()
            if (!tmp.renameTo(target)) error("rename")
            null
        }.getOrElse { tmp.delete(); "No se pudo escribir la imagen." }
    }
}
