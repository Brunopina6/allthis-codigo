package com.allthis.ios

import com.allthis.ios.data.ChangeGroup
import com.allthis.ios.data.DocDiff
import com.allthis.ios.data.DocPages
import com.allthis.ios.data.DocPicture
import com.allthis.ios.data.PageBox
import com.allthis.ios.data.PageInk
import com.allthis.ios.data.PageLine
import com.allthis.ios.data.PageOrigin
import com.allthis.ios.data.PageText
import com.allthis.ios.data.PagedDoc
import com.allthis.ios.data.PdfPaint
import com.allthis.ios.data.SeenText
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** De lo que el lector ve en una imagen a líneas en orden y con sus dudas. Los trozos son inventados: Vision solo se prueba en un iPhone. */
class DocPictureTest {
    /** Un trozo en la fila [y] (de 0 a 1) desde [x]. */
    private fun s(t: String, y: Float, x: Float = 0.1f, w: Float = t.length * 0.011f, h: Float = 0.014f, sure: Float = 1f) = SeenText(t, PageBox(x, y, w, h), sure)
    private fun textos(l: List<SeenText>) = DocPicture.lines(l, l).map { it.text }
    private fun una(a: String, b: String?, sure: Float = 1f) = DocPicture.lines(listOf(s(a, 0.1f, sure = sure)), b?.let { listOf(s(it, 0.1f, w = a.length * 0.011f)) }.orEmpty()).single()

    @Test fun lasDosLecturas() {
        una("Total 850,00 €", "Total 850,00 €").let { assertNull(it.doubt); assertTrue(it.picture) }
        assertEquals("Total 350,00 €", una("Total 850,00 €", "Total 350,00 €").doubt); assertEquals("no podra hacerlo", una("podrá hacerlo", "no podra hacerlo").doubt)
        assertEquals("La vivenda esta", una("La vivienda está", "La vivenda esta").doubt); assertNull(una("La vivienda está", "la vivienda esta.").doubt, "tildes, mayúsculas y signos"); assertEquals("", una("La vivienda", "La vivienda", 0.3f).doubt); assertEquals("", una("La vivienda", null).doubt, "la segunda no lo ha visto")
        assertEquals("", DocPicture.lines(listOf(s("Total 5 €", 0.1f)), null).single().doubt, "sin segunda lectura no es seguro")
        // Lo que solo ve la segunda no se calla.
        DocPicture.lines(listOf(s("Uno", 0.1f)), listOf(s("Uno", 0.1f), s("Anexo 7", 0.2f))).let { l -> assertEquals(listOf("Uno", "Anexo 7"), l.map { it.text }); assertEquals(listOf(null, ""), l.map { it.doubt }) }
        // La segunda junta en uno lo que la primera separa, y al revés.
        val a = listOf(s("Base 4 u", 0.1f, 0.1f, 0.2f), s("4,00 €", 0.1f, 0.7f, 0.1f)); val b = listOf(s("Base 4 u 4,00 €", 0.1f, 0.1f, 0.7f)); assertNull(DocPicture.lines(a, b).single().doubt); assertNull(DocPicture.lines(b, a).single().doubt)
        assertTrue(DocPicture.lines(a, listOf(s("Base 4 u 9,00 €", 0.1f, 0.1f, 0.7f))).single().doubt != null)
        // Lo que la segunda lleva de más en el mismo trozo tampoco se calla.
        for ((x, y) in listOf("Concepto" to "Concepto 850 €", "Base 4 u" to "Base 4 u 850 €", "Se admiten animales" to "Se admiten animales domésticos pequeños", "850,00 €" to "(850,00 €)", "Saldo 20 €" to "Saldo -20 €", "Saldo 20 €" to "Saldo - 20 €", "Saldo 20 €" to "Saldo − 20 €")) { val d = DocPicture.lines(listOf(s(x, 0.1f, w = 0.1f)), listOf(s(y, 0.1f, w = 0.7f))).single(); assertEquals(x, d.text); assertEquals(y, d.doubt, x) }
        DocPicture.lines(listOf(s("3", 0.1f, 0.1f, 0.05f), s("3", 0.1f, 0.3f, 0.05f)), listOf(s("2 3", 0.1f, 0.1f, 0.25f))).single().let { assertEquals("3 3" to "2 3", it.text to it.doubt) }
        assertEquals("", DocPicture.lines(listOf(s("Base", 0.1f, 0.1f, 0.1f, sure = 0.3f), s("fija", 0.1f, 0.3f, 0.1f)), listOf(s("Base fija", 0.1f, 0.1f, 0.3f))).single().doubt)
        assertNull(una("Saldo - 20 €", "Saldo −20 €").doubt, "el mismo signo"); assertEquals(emptyList(), DocPicture.lines(emptyList(), emptyList()))
    }

    @Test fun elOrden() {
        assertEquals(listOf("Concepto Importe", "Tornillo largo 3,00 €", "Tuerca ancha 1,00 €"), textos(listOf(s("1,00 €", 0.3f, 0.8f), s("Tuerca ancha", 0.3f), s("Importe", 0.1f, 0.8f), s("3,00 €", 0.201f, 0.8f), s("Concepto", 0.1f), s("Tornillo largo", 0.2f))))
        // Una factura no es un texto a dos columnas, aunque tenga un hueco en medio.
        val factura = List(12) { listOf(s("Un concepto bastante largo n$it", 0.1f + it * 0.03f), s("${it},50 €", 0.1f + it * 0.03f, 0.8f)) }.flatten(); assertEquals(12, textos(factura).size)
        // Quien emite y quien paga, uno al lado del otro, no hacen dos columnas de los conceptos y los importes de debajo.
        val cabeza = (0..4).flatMap { listOf(s("Datos de quien emite, línea $it", 0.1f + it * 0.03f, 0.05f), s("Datos de quien paga, línea $it", 0.1f + it * 0.03f, 0.55f)) }; val cuerpo = List(10) { listOf(s("Un concepto bastante largo n$it", 0.35f + it * 0.03f, 0.05f), s("$it,50 €", 0.35f + it * 0.03f, 0.8f)) }.flatten()
        textos(cabeza + cuerpo).let { l -> assertEquals(20, l.size, l.toString()); assertEquals(List(10) { "Un concepto bastante largo n$it $it,50 €" }, l.takeLast(10)) }
        // A dos columnas se lee primero una y después la otra; un título de lado a lado las corta.
        fun cols(y: Float, n: String) = (0..5).flatMap { listOf(s("izquierda $n con más texto $it", y + it * 0.03f), s("derecha $n con otro texto $it", y + it * 0.03f, 0.55f)) }
        val t = textos(listOf(s("CONDICIONES GENERALES DEL CONTRATO DE EJEMPLO QUE OCUPAN TODO", 0.05f, 0.1f, 0.8f)) + cols(0.1f, "A") + s("SEGUNDA PARTE DE LAS CONDICIONES GENERALES QUE TAMBIÉN OCUPA TODO", 0.4f, 0.1f, 0.8f) + cols(0.45f, "B"))
        assertEquals(26, t.size); assertTrue(t[0].startsWith("CONDICIONES") && (1..6).all { t[it].startsWith("izquierda A") } && (7..12).all { t[it].startsWith("derecha A") } && t[13].startsWith("SEGUNDA") && t[14].startsWith("izquierda B") && t[25].startsWith("derecha B"), t.toString())
    }

    /** Un renglón torcido, como lo da el lector: la caja recta que lo envuelve, su inclinación y el alto de la letra. */
    private fun t(t: String, y: Float, x: Float, g: Float, w: Float = t.length * 0.011f, h: Float = 0.010f) = SeenText(t, PageBox(x, y + minOf(g * x, g * (x + w)), w, h + kotlin.math.abs(g) * w), 1f, g, h)
    @Test fun torcida() {
        for (g in listOf(-0.05f, -0.02f, 0.02f, 0.043f)) {
            val tabla = List(12) { k -> listOf(t("Concepto de la línea $k", 0.2f + k * 0.03f, 0.1f, g), t("$k,50 €", 0.2f + k * 0.03f, 0.8f, g)) }.flatten().shuffled(Random(3)); assertEquals(List(12) { "Concepto de la línea $it $it,50 €" }, textos(tabla), "$g: cada importe, con su concepto")
            // Renglones muy juntos: las cajas se pisan, pero ni se mezclan ni se desordenan, y la dudosa es solo la suya.
            val texto = List(20) { k -> t(if (k % 4 == 3) "corta $k" else "renglón $k de lado a lado", 0.2f + k * 0.014f, 0.1f, g, if (k % 4 == 3) 0.2f else 0.8f) }; val l = DocPicture.lines(texto, texto.map { if ("ón 5 " in it.text) it.copy(text = it.text.replace("5", "6")) else it })
            assertEquals(texto.map { it.text }, l.map { it.text }, "$g"); assertEquals(listOf(5), l.indices.filter { l[it].doubt != null }, "$g"); assertEquals("renglón 6 de lado a lado", l[5].doubt)
            assertEquals(21, DocPicture.lines(texto, texto + t("solo la ve la segunda", 0.2f + 20 * 0.014f, 0.1f, g, 0.8f)).size)
        }
        // Derecha, con una nota suelta al lado: no se inclina para juntarla con otra línea.
        assertEquals(List(10) { "Línea de texto $it" }.toMutableList().apply { add(5, "nota al margen") }, textos(List(10) { s("Línea de texto $it", 0.1f + it * 0.03f) } + s("nota al margen", 0.236f, 0.8f, 0.1f))) }

    @Test fun nadaSePierde() { val r = Random(9); repeat(400) { n -> val l = List(r.nextInt(0, 40)) { s("p$it", r.nextFloat() * 0.95f, r.nextFloat() * 0.8f, 0.02f + r.nextFloat() * 0.5f) }; assertEquals(l.map { it.text }.sorted(), textos(l).flatMap { it.split(' ') }.filter { it.isNotEmpty() }.sorted(), "$n") } }

    /** Con el sitio de cada palabra, la marca cae donde está la cifra; sin él, se dice que es aproximada. */
    @Test fun elSitioDeCadaPalabra() { val own = listOf(s("Renta", 0.3f, 0.1f, 0.06f)); val cajas = listOf(PageBox(0.1f, 0.3f, 0.06f, 0.014f), PageBox(0.72f, 0.301f, 0.05f, 0.012f), PageBox(0.78f, 0.3f, 0.01f, 0.013f)); val x = SeenText("Renta 850 €", PageBox(0.1f, 0.3f, 0.8f, 0.014f), words = cajas)
        DocPicture.extra(listOf(x), own).single().let { e -> assertEquals("850 €", e.text); assertEquals(0.72f, e.box.left, 0.001f); assertEquals(0.79f, e.box.left + e.box.width, 0.001f); assertTrue(!e.rough); assertTrue(DocPicture.lines(listOf(e), listOf(e)).single().let { l -> !l.rough && l.parts.first().left > 0.7f }) }
        val sin = DocPicture.extra(listOf(x.copy(words = cajas.take(2))), own).single(); assertTrue(sin.rough && sin.text == "850 €"); assertTrue(DocPicture.lines(listOf(sin), listOf(sin)).single().rough && DocPicture.lines(emptyList(), listOf(sin)).single().rough); assertTrue(!DocPicture.lines(listOf(x), listOf(x)).single().rough) }

    @Test fun soloLoQueFalta() { val own = listOf(s("Texto propio", 0.1f, w = 0.5f)); assertEquals(listOf("Tabla 850 €"), DocPicture.extra(listOf(s("Texto propio", 0.1f), s("Tabla 850 €", 0.5f)), own).map { it.text })
        // Un trozo que mezcla el texto de la página con un importe pegado como imagen: se queda el importe, y como dudoso.
        val x = s("Importe total del alquiler: 850 €", 0.3f, w = 0.33f); DocPicture.extra(listOf(x), listOf(s("Importe total del alquiler:", 0.3f, w = 0.265f))).single().let { e -> assertEquals("850 €", e.text); assertTrue(e.box.left > 0.36f && e.box.left + e.box.width <= 0.431f); assertEquals("", DocPicture.lines(listOf(e), listOf(e)).single().doubt) }
        assertEquals(emptyList(), DocPicture.extra(listOf(x), listOf(s("Importe total del alquiler: 850 €", 0.3f, 0.09f, 0.35f))))
        // Un campo ya leído tapa por su sitio, aunque no se sepa qué palabras lleva.
        assertEquals(emptyList(), DocPicture.extra(listOf(x), listOf(s("", 0.3f, 0.09f, 0.35f))))
        // Un hueco ancho entre las palabras de la página descoloca las demás: no se repiten como leídas de una imagen.
        val util = listOf(s("Superficie", 0.5f, 0.1f, 0.09f), s("útil:", 0.5f, 0.2f, 0.05f), s("85", 0.5f, 0.31f, 0.02f), s("m²", 0.5f, 0.335f, 0.025f))
        for (t in listOf("Superficie útil: 85 m2", "Superficie utll: 85 m2", "Superficieútil: 85 m2")) assertEquals(emptyList(), DocPicture.extra(listOf(s(t, 0.5f, w = 0.26f)), util).map { it.text }, t)
        // La misma palabra, una vez en la página y otra en la imagen de al lado: la segunda no se calla.
        assertEquals(listOf("850 €"), DocPicture.extra(listOf(s("Renta 850 € 850 €", 0.7f, w = 0.2f)), listOf(s("Renta", 0.7f, 0.1f, 0.06f), s("850", 0.7f, 0.17f, 0.03f), s("€", 0.7f, 0.21f, 0.1f))).map { it.text })
        // Una cifra distinta de la que pone la página no es una errata suya si está en otro sitio.
        assertEquals(listOf("350"), DocPicture.extra(listOf(s("Total 350", 0.8f, w = 0.3f)), listOf(s("Total", 0.8f, 0.1f, 0.05f), s("850", 0.8f, 0.42f, 0.03f))).map { it.text }) }
    @Test fun laPaginaLeida() { val l = listOf(PageLine("x", picture = true)); assertEquals(PageOrigin.UNREAD, DocPages.scanned(1, emptyList(), null).origin); DocPages.scanned(1, l, PageInk.Look(PageInk.Seen.LITTLE, 4)).let { assertTrue(it.drawn && it.small == null && it.missing == null && it.scan && !it.unlooked, "dos escaneos nunca dejan la misma huella") }; assertTrue(DocPages.failed(1).failed && !DocPages.scanned(1, emptyList(), null).failed); assertTrue(DocPages.scanned(1, l, PageInk.Look(PageInk.Seen.MUCH)).missing != null) }

    /** Una columna puede empezar o acabar con un renglón corto, o ser más larga que la otra. */
    @Test fun columnasConRenglonesCortos() {
        fun col(n: String, x: Float, t: List<String>, y: Float = 0.1f) = t.mapIndexed { i, l -> s(l, y + i * 0.02f, x) }
        fun larga(n: String, k: Int) = List(k) { "$n, renglón número $it de la columna" }
        val izq = larga("izquierda", 12)
        for (der in listOf(larga("derecha", 11) + "en su domicilio.", listOf("CUARTA. Fianza") + larga("derecha", 11), listOf("CUARTA. Fianza") + larga("derecha", 7) + "fin.", larga("derecha", 11) + listOf("850,00 €", "al mes."), listOf("CUARTA") + larga("derecha", 18)))
            for (junto in listOf(col("i", 0.05f, izq) + col("d", 0.52f, der), (col("i", 0.05f, izq) + col("d", 0.52f, der)).shuffled(Random(4)))) assertEquals(izq + der, textos(junto), der.toString())
        // Un título en el centro de su columna, o un final pegado a su borde derecho.
        val ancha = List(12) { "derecha, renglón número $it de la columna" }.let { it.take(11) }; val ed = 0.52f + ancha[0].length * 0.011f
        fun centro(t: String, y: Float, x: Float, e: Float) = s(t, y, (x + e) / 2 - t.length * 0.011f / 2)
        assertEquals(izq + "CLÁUSULAS" + ancha, textos(col("i", 0.05f, izq) + centro("CLÁUSULAS", 0.1f, 0.52f, ed) + col("d", 0.52f, ancha, 0.12f)))
        assertEquals(izq + "2. RENTA" + ancha, textos(col("i", 0.05f, izq) + centro("2. RENTA", 0.1f, 0.52f, ed) + col("d", 0.52f, ancha, 0.12f)))
        // Si no está claro de quién es un renglón del borde, no se calla; y el resto sigue siendo seguro.
        for (raro in listOf(s("La propiedad", 0.32f, ed - 12 * 0.011f), s("Incluido", 0.32f, ed - 8 * 0.011f))) { val l = (col("i", 0.05f, izq) + col("d", 0.52f, ancha) + raro).let { DocPicture.lines(it, it) }; assertEquals(listOf(true), l.filter { raro.text in it.text }.map { it.doubt != null }); assertEquals(1, l.count { it.doubt != null }) }
        (listOf(s("su domicilio.", 0.1f, 0.05f), centro("CLÁUSULAS", 0.1f, 0.52f, ed)) + col("i", 0.05f, izq.take(11), 0.12f) + col("d", 0.52f, ancha, 0.12f)).let { DocPicture.lines(it, it) }.let { l -> assertEquals("", l.single { "CLÁUSULAS" in it.text }.doubt); assertEquals(1, l.count { it.doubt != null }) }
        assertEquals(listOf("DERECHOS") + izq.take(11) + "DEBERES" + ancha, textos(listOf(centro("DERECHOS", 0.1f, 0.05f, 0.05f + izq[0].length * 0.011f), centro("DEBERES", 0.1f, 0.52f, ed)) + col("i", 0.05f, izq.take(11), 0.12f) + col("d", 0.52f, ancha, 0.12f)))
        // Debajo, al mismo paso, los conceptos con su importe siguen yendo juntos; y un título de lado a lado, en su sitio.
        val cabeza = (0..5).flatMap { listOf(s("Datos de quien emite, línea $it", 0.1f + it * 0.02f, 0.05f), s("Datos de quien paga, línea $it", 0.1f + it * 0.02f, 0.55f)) }; val cuerpo = List(4) { listOf(s("Concepto $it", 0.22f + it * 0.02f, 0.05f), s("$it,50 €", 0.22f + it * 0.02f, 0.8f)) }.flatten()
        DocPicture.lines(cabeza + cuerpo, cabeza + cuerpo).let { l -> assertEquals(List(4) { "Concepto $it $it,50 €" }, l.map { it.text }.takeLast(4)); assertTrue(l.all { it.doubt == null }, "una fila con su importe es una tabla") }
        val rotulo = listOf(s("Descripción de los trabajos", 0.22f, 0.05f), s("Importe", 0.22f, 0.8f)); textos(cabeza + rotulo + cuerpo.map { it.copy(box = it.box.copy(top = it.box.top + 0.02f)) }).let { l -> assertEquals("Descripción de los trabajos Importe", l[12]) }
        val pie = listOf(s("ESTE RENGLÓN VA DE LADO A LADO Y NO ES DE NINGUNA DE LAS DOS COLUMNAS", 0.34f, 0.05f, 0.9f), s("Firma", 0.36f, 0.05f)); assertEquals(listOf("Firma"), textos(col("i", 0.05f, izq) + col("d", 0.52f, larga("derecha", 12)) + pie).takeLast(1))
    }

    /** Lo que parece dos columnas y no lo es. */
    @Test fun dondeAcabanLasColumnas() {
        val cols = List(12) { listOf(s("izquierda, renglón número $it de la columna", 0.1f + it * 0.02f, 0.05f), s("derecha, renglón número $it de la columna", 0.1f + it * 0.02f, 0.52f)) }.flatten()
        fun fila(a: String, b: String, y: Float) = listOf(s(a, y, 0.05f), s(b, y, 0.52f))
        assertEquals("Fdo.: Ana Fdo.: Luis", textos(cols + fila("Fdo.: Ana", "Fdo.: Luis", 0.5f)).last(), "las firmas, lejos de las columnas, son una fila")
        assertEquals(listOf("Fecha: Lugar:", "Firma: Sello:"), textos(cols + s("ESTE RENGLÓN VA DE LADO A LADO Y NO ES DE NINGUNA DE LAS DOS COLUMNAS", 0.34f, 0.05f, 0.9f) + fila("Fecha:", "Lugar:", 0.36f) + fila("Firma:", "Sello:", 0.38f)).takeLast(2))
        val precios = List(12) { fila("Un concepto bastante largo n$it", if (it % 3 == 0 || it == 7) "a convenir con el cliente $it" else "$it,50 €", 0.1f + it * 0.03f) }.flatten(); textos(precios).let { l -> assertEquals(12, l.size, l.toString()); assertTrue(l[1].endsWith("1,50 €")) }
    }

    /** Una caja más alta que su letra roza las líneas de al lado, pero no las junta. */
    @Test fun lasCajasAltasNoSeJuntan() { val l = List(15) { s("Renglón $it de la hoja", 0.2f + it * 0.014f, w = 0.8f, h = 0.010f) }; val altas = l.mapIndexed { i, it -> it.copy(box = it.box.copy(left = 0.1f + i % 3 * 0.002f, top = it.box.top - 0.010f, height = 0.030f), tall = 0.030f) }
        DocPicture.lines(altas, l).let { r -> assertEquals(l.map { it.text }, r.map { it.text }); assertTrue(r.all { it.doubt == null }, "$r") } }

    @Test fun unaPalabraDistintaSeDice() {
        val c = "Los gastos de comunidad y el impuesto de bienes inmuebles serán a cargo del"
        for ((a, b) in listOf("$c arrendador" to "$c arrendatario", "$c arrendador" to "$c arrendador terceros", "$c arrendador" to "$c arrendadora", "$c legal" to "$c ilegal", "se permite" to "se permita", "D. Pedro Martín" to "D. Pedro Marín", "el precio" to "el previo", "plazo vencido" to "plazo vendido")) { assertEquals(b, una(a, b).doubt); assertEquals(a, una(b, a).doubt) }
        for (b in listOf("Los gastos de comunidad y el impuesto de bienes inmuebles serán a cargodel", "los gastos de comunidad y el impuesto de bienes inmuebles seran a cargo del", "Los gastos de comunidad y el im puesto de bienes inmuebles serán a cargo del,")) assertNull(una(c, b).doubt, b)
    }

    /** Entre dos trozos leídos de una fila puede quedar algo escrito a mano: se tapa cada trozo, no la fila. */
    @Test fun loQueQuedaEnMedio() {
        val a = listOf(s("Renta mensual", 0.5f, 0.1f, 0.2f), s("euros al mes", 0.5f, 0.75f, 0.15f)); val l = DocPicture.lines(a, a).single(); assertEquals(a.map { it.box }, l.parts)
        val w = PageInk.WIDTH; val h = 1100; val g = ByteArray(w * h) { -1 }; for (y in 550..564) for (x in 400..480) if ((x + y) % 5 < 2) g[y * w + x] = 0
        assertEquals(PageInk.Seen.LITTLE, PageInk.look(g, w, h, l.parts).seen); assertEquals(PageInk.Seen.NOTHING, PageInk.look(g, w, h, listOf(l.box!!)).seen)
        // Si la otra lectura ve algo más y se dice, su sitio también está leído.
        assertTrue(PageBox(0.1f, 0.6f, 0.7f, 0.014f) in DocPicture.lines(listOf(s("Base", 0.6f, w = 0.1f)), listOf(s("Base 850 €", 0.6f, w = 0.7f))).single().parts)
    }

    /** La capa de un escáner en una hoja torcida: su caja envuelve el renglón entero y pisa a los de al lado. */
    @Test fun laCapaTorcida() {
        for (g in listOf(-0.025f, 0.025f)) { fun caja(y: Float, x: Float, w: Float) = PageBox(x, y + minOf(g * x, g * (x + w)), w, 0.010f + kotlin.math.abs(g) * w)
            val vision = List(20) { t("Renglón $it de la hoja torcida", 0.2f + it * 0.014f, 0.1f, g, 0.8f) }
            val capa = List(20) { val y = 0.2f + it * 0.014f; DocPicture.leaning(vision[it].text, caja(y, 0.1f, 0.8f), caja(y, 0.1f, 0.01f), caja(y, 0.89f, 0.01f)) }
            for (s in capa) { assertEquals(g, s.tilt, 0.001f); assertEquals(0.010f, s.tall, 0.001f) }
            DocPicture.lines(capa, vision).let { l -> assertEquals(vision.map { it.text }, l.map { it.text }); assertTrue(l.all { it.doubt == null }, "$g $l") }
            // Sin saber dónde caen sus letras, tampoco se encadenan: a lo sumo, cada uno queda en duda por sí solo.
            DocPicture.lines(capa.map { SeenText(it.text, it.box) }, vision).let { l -> assertTrue(l.all { it.doubt == null || it.doubt!!.length < 40 }, "$l") } }
        assertEquals(SeenText("x", PageBox(0f, 0f, 1f, 1f)), DocPicture.leaning("x", PageBox(0f, 0f, 1f, 1f), null, null))
    }

    /** La foto de una hoja con la capa de texto de un escáner, y lo que se le parece sin serlo. */
    @Test fun laCapaDeUnEscaner() {
        val hoja = listOf(595.0, 0.0, 0.0, 842.0, 0.0, 0.0)
        fun p(pinta: PdfPaint.() -> Unit) = PdfPaint(0.0, 0.0, 595.0, 842.0).apply(pinta).layer
        fun PdfPaint.foto(m: List<Double> = hoja, w: Long = 1240, h: Long = 1754, solid: Boolean = true) { save(); move(m); image(w, h, solid); restore() }
        assertTrue(p { foto(); mode(3); text(900) }, "invisible"); assertTrue(p { text(900); foto() }, "debajo de la foto"); assertTrue(p { save(); mode(3); text(900); restore(); foto(); text(40) }, "con un sello digital encima")
        assertTrue(!p { foto(); text(900) }, "un membrete a toda página"); assertTrue(!p { foto(); text(40) }, "un escaneo sin capa y con un sello"); assertTrue(!p { mode(3); text(900) }, "sin foto"); assertTrue(!p { foto(); save(); mode(3); restore(); text(900) }); assertTrue(!p { foto() })
        assertTrue(!p { text(900); foto(solid = false) }, "una imagen transparente no tapa"); assertTrue(!p { foto(listOf(200.0, 0.0, 0.0, 200.0, 0.0, 0.0)); mode(3); text(900) }, "un logotipo"); assertTrue(!p { foto(w = 100, h = 100); mode(3); text(900) }, "un fondo liso")
        assertTrue(!p { foto(); save(); mode(3); text(5); restore(); text(900) }, "casi todo se ve"); assertTrue(!p { group(listOf(0.5, 0.0, 0.0, 1.0, 0.0, 0.0)) { foto() }; mode(3); text(900) }, "encogida, solo llena media hoja")
        // Una marca de agua que se transparenta no tapa el texto; un texto transparente es como uno invisible.
        assertTrue(!p { text(900); save(); fade(0.3, null); foto(); restore() }); assertTrue(!p { text(900); fade(null, true); foto() }); assertTrue(p { text(900); save(); fade(0.3, true); restore(); foto() }); assertTrue(p { fade(0.3, true); fade(1.0, false); text(900); foto() }); assertTrue(p { foto(); fade(0.0, null); text(900) })
        assertTrue(!p { text(900); fade(0.3, null); group(emptyList()) { fade(1.0, null); foto() } }, "lo de fuera también cuenta"); assertTrue(!p { text(900); fade(null, true); group(emptyList()) { fade(1.0, false); foto() } }); assertTrue(p { text(900); group(emptyList()) { fade(0.3, true) }; foto() }); assertTrue(!p { text(900); fade(0.3, null); fade(Double.NaN, null); foto() })
        // A tiras, girada, dentro de un formulario y con otras medidas.
        assertTrue(p { text(900); for (k in 0..3) foto(listOf(595.0, 0.0, 0.0, 210.5, 0.0, k * 210.5), h = 440) }); assertTrue(p { foto(listOf(0.0, 842.0, -595.0, 0.0, 595.0, 0.0)); mode(3); text(9) })
        assertTrue(p { group(listOf(0.5, 0.0, 0.0, 0.5, 0.0, 0.0)) { save(); foto(hoja.map { it * 2 }); mode(3); text(900) } }); assertTrue(!p { group(emptyList()) { mode(3); save() }; foto(); text(900) }, "lo de dentro no sale"); assertTrue(p { restore(); restore(); foto(); mode(3); text(5) })
        assertTrue(!PdfPaint(0.0, 0.0, 0.0, 0.0).apply { image(2000, 2000, true); mode(3); text(3) }.layer); assertTrue(!p { move(listOf(Double.NaN, 0.0, 0.0, 1.0, 0.0, 0.0)); mode(3); text(3) })
    }

    // --- En la comparación ---
    private fun foto(vararg l: Pair<String, String?>) = PagedDoc(listOf(PageText(1, PageOrigin.PDF, l.map { (t, d) -> PageLine(t, picture = true, doubt = d) })))
    private fun pdf(vararg l: String) = PagedDoc(listOf(PageText(1, PageOrigin.PDF, l.map { PageLine(it) })))
    @Test fun lasDudasSeDicen() {
        val a = pdf("La renta es de 850 € al mes.", "Se admiten animales pequeños en casa.", "Fin del papel.")
        DocDiff.compare(a, foto("La renta es de 350 € al mes." to "La renta es de 850 € al mes.", "Se admiten animales pequeños en casa." to null, "Fin del papel." to null)).let { r -> val c = r.changes.single(); assertEquals(ChangeGroup.VALUES, c.group); assertTrue(c.uncertain); assertEquals("Otra lectura de esa línea de la nueva: «La renta es de 850 € al mes.»", c.notes.last()); assertTrue(r.pictured && r.complete); assertEquals(emptyList(), r.warnings) }
        // Leída bien las dos veces: se dice como cambio, y que viene de una imagen.
        DocDiff.compare(a, foto("La renta es de 900 € al mes." to null, "Se admiten animales pequeños en casa." to null, "Fin del papel." to null)).changes.single().let { assertTrue(!it.uncertain); assertEquals(listOf("Diferencia: +50 €", "Leído de una imagen: compruébalo en el original."), it.notes) }
        // Una línea que el lector se come no está «quitada».
        DocDiff.compare(a, foto("La renta es de 850 € al mes." to null, "Fin del papel." to null)).changes.single().let { assertTrue(it.uncertain && it.new == null); assertTrue("leído de una imagen y puede faltar texto" in it.notes.last(), it.notes.toString()) }
        DocDiff.compare(foto("La renta es de 850 € al mes." to null, "Fin del papel." to null), a).changes.single().let { assertTrue(it.uncertain && it.old == null && "de la anterior" in it.notes.last()) }
        // Igual que en la otra, pero sin seguridad: no se calla.
        DocDiff.compare(a, foto("La renta es de 850 € al mes." to "", "Se admiten animales pequeños en casa." to null, "Fin del papel." to null)).let { r -> assertEquals(emptyList(), r.changes); assertEquals(listOf("En la página 1 de la nueva hay líneas que no se han leído con seguridad y no salen como cambio. Míralas en el original."), r.warnings) }
        assertEquals(listOf("Esa línea de la nueva no se ha leído con seguridad."), DocDiff.compare(a, foto("La renta es de 900 € al mes." to "", "Se admiten animales pequeños en casa." to null, "Fin del papel." to null)).changes.single().notes.drop(1))
        // Una cláusula que cambia de sitio con una línea dudosa dentro.
        val c = "Se alquila la vivienda de la calle inventada por un precio de 850 € cada mes del año entero."; val q = "Otra cosa distinta que se queda siempre donde estaba y que ocupa bastante más que la anterior, para que no se mueva."
        DocDiff.compare(pdf("Inicio.", c, q, "Fin."), foto("Inicio." to null, q to null, c to c.replace("850", "350"), "Fin." to null)).changes.single().let { assertEquals(ChangeGroup.MOVED, it.group); assertTrue(it.uncertain && "350 €" in it.notes.single()) }
    }

    private fun varias(n: Int, l: (Int) -> List<PageLine>) = PagedDoc((1..n).map { PageText(it, PageOrigin.PDF, l(it)) })
    private fun cuerpo(p: Int, pic: Boolean) = List(4) { PageLine("Texto propio de la hoja $p con la palabra w$p$it", picture = pic) }
    /** Encabezados, pies y números de página leídos de una imagen. */
    @Test fun losBordes() {
        fun d(pic: Boolean, n: Int = 5, cab: (Int) -> PageLine) = varias(n) { p -> listOf(cab(p)) + cuerpo(p, pic) + PageLine("Página $p de $n", picture = pic) }
        val a = d(false) { PageLine("Contrato 123") }
        DocDiff.compare(a, d(true) { if (it == 4) PageLine("Contrato 128", picture = true, doubt = "Contrato 123") else PageLine("Contrato 123", picture = true) }).let { r -> assertTrue(r.changes.isNotEmpty() && r.changes.all { it.uncertain }, "${r.changes}"); assertTrue(r.changes.any { "puede que esa línea no se haya visto" in it.notes.joinToString() }) }
        assertTrue(DocDiff.compare(a, d(false) { PageLine(if (it == 4) "Contrato 128" else "Contrato 123") }).changes.none { it.uncertain })
        fun num(q: Int, duda: String?) = varias(9) { p -> cuerpo(p, true) + PageLine("Página $p de ${if (p <= q) 8 else 9}", picture = true, doubt = if (p <= q) duda else null) }
        for ((q, duda, n) in listOf(Triple(1, null, 0), Triple(1, "Página 1 de 9", 0), Triple(3, null, 1))) DocDiff.compare(num(0, null), num(q, duda)).warnings.let { w -> assertEquals(n, w.count { "se lee «Página" in it }, "$q $duda"); assertEquals(1 - n, w.count { "se ha leído «Página 1 de 8», pero el archivo tiene 9 páginas. Puede ser un error de lectura" in it }, "$q $duda") }
        // El único número que se ve dice que faltan páginas: no se quita sin decirlo.
        fun corto(ver: Boolean) = varias(2) { p -> cuerpo(p, true) + if (ver && p == 2) listOf(PageLine("Página 2 de 5", picture = true)) else emptyList() }
        assertEquals(listOf("En la página 2 de la nueva se ha leído «Página 2 de 5», pero el archivo tiene 2 páginas. Puede ser un error de lectura: míralo en el original."), DocDiff.compare(corto(false), corto(true)).warnings)
        // La imagen de una página con su texto no le quita el pie.
        fun pie(con: Boolean) = varias(4) { p -> cuerpo(p, false) + PageLine("Inmobiliaria Inventada") + PageLine("Página $p de 4") + if (con && p == 2) List(4) { PageLine("Tabla pegada $it", picture = true) } else emptyList() }
        DocDiff.compare(pie(false), pie(true)).changes.single().let { assertTrue(it.old == null && it.new!!.text.startsWith("Tabla pegada 0") && it.new!!.text.endsWith("Tabla pegada 3"), it.toString()) }
    }
    @Test fun losDibujos() { fun d(small: Long?, pic: Boolean, drawn: Boolean = false) = varias(1) { cuerpo(1, pic) }.let { it.copy(pages = it.pages.map { p -> p.copy(small = small, drawn = drawn) }) }
        assertEquals(listOf("En la página 1 de la anterior hay algo dibujado (un logotipo, una firma, un sello) que no se ha podido comparar. Míralo en el original."), DocDiff.compare(d(7, false), d(null, true)).warnings); assertTrue("la nueva" in DocDiff.compare(d(null, false), d(null, true, true)).warnings.single())
        // En una foto no se mira lo que queda sin leer: se dice.
        val f = DocPages.scanned(1, cuerpo(1, true), null); assertEquals(listOf("En la nueva no se ha comprobado si queda algo sin leer, como una firma, un sello o algo escrito a mano. Míralo en el original."), DocDiff.compare(d(null, false), PagedDoc(listOf(f))).warnings); assertTrue(DocDiff.compare(d(null, false), PagedDoc(listOf(f, f.copy(number = 2)))).warnings.any { it.startsWith("En las páginas 1 y 2 de la nueva no se ha comprobado") }) }
}
