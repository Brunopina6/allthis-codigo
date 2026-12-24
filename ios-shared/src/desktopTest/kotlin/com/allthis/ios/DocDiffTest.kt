package com.allthis.ios

import com.allthis.ios.data.ChangeGroup
import com.allthis.ios.data.DocChange
import com.allthis.ios.data.DocDiff
import com.allthis.ios.data.DocDiffResult
import com.allthis.ios.data.DocValues
import com.allthis.ios.data.PageLine
import com.allthis.ios.data.PageOrigin
import com.allthis.ios.data.PageText
import com.allthis.ios.data.PagedDoc
import com.allthis.ios.data.ValueKind
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Comparar dos versiones de un documento: solo cuentas, con textos inventados. */
class DocDiffTest {
    private fun doc(vararg paginas: String) = PagedDoc(paginas.mapIndexed { i, t -> PageText(i + 1, PageOrigin.PDF, t.trim('\n').lines().map { PageLine(it) }) })
    private fun sinLeer(d: PagedDoc, n: Int) = d.copy(pages = d.pages.map { if (it.number == n) PageText(n, PageOrigin.UNREAD, emptyList()) else it })
    /** Compara y comprueba siempre la regla: no se calla ninguna palabra. */
    private fun compara(a: PagedDoc, b: PagedDoc): DocDiffResult = DocDiff.compare(a, b).also { r -> assertTrue(r.seen.first.all { it } && r.seen.second.all { it }, "hay palabras sin pareja ni aviso") }
    private fun compara(a: String, b: String) = compara(doc(a), doc(b))
    private fun DocChange.corto() = "${group.name} ${old?.text ?: "·"} → ${new?.text ?: "·"}"
    private fun DocDiffResult.cortos() = changes.map { it.corto() }

    private val contrato = """
CONTRATO DE ARRENDAMIENTO FICTICIO
PRIMERA. Objeto. La parte arrendadora cede el uso de la vivienda situada en la calle Inventada, número 7, para su uso habitual.
SEGUNDA. Duración. El contrato dura 12 meses desde el 1 de marzo de 2027 y se renueva si nadie avisa con 30 días naturales.
TERCERA. Renta. La renta mensual será de 850,00 € y se paga en los primeros cinco días de cada mes en la cuenta indicada.
CUARTA. Fianza. Se entrega una fianza de 850,00 € que se devuelve al terminar, descontando los desperfectos que se demuestren.
QUINTA. Obras. La parte arrendataria podrá hacer obras menores comunicándolo antes por escrito a la otra parte."""

    // --- Valores ---
    private fun v(t: String) = DocValues.at(t.split(' '), 0)
    @Test fun losValores() {
        fun clave(t: String) = v(t)?.key
        for (l in listOf(listOf("850 €", "850,00 €", "850.00€", "€850", "€ 850", "850 euros", "850,0 EUR"), listOf("1.250 €", "1250 €", "1.250,00 €", "1,250.00 €", "1.250.- €"), listOf("21 %", "21%", "21,0 %", "21 por ciento"), listOf("1 de marzo de 2027", "1 de marzo del 2027", "01/03/2027", "1-3-2027", "2027-03-01", "1.3.2027"), listOf("30 días", "30 dias"), listOf("0,1234 €/kWh", "0,12340 €/kWh", "0,1234 € / kWh"))) assertEquals(1, l.map(::clave).toSet().size, "$l ${l.map(::clave)}")
        for ((a, b) in listOf("850 €" to "850,01 €", "850 €" to "850 $", "850 €" to "-850 €", "850 €/mes" to "850 €/año", "0,1234 €/kWh" to "0,1243 €/kWh", "21 %" to "10 %", "30 días naturales" to "30 días hábiles", "30 días" to "30 meses", "12 meses" to "1 año", "1/3/2027" to "3/1/2027", "1/3/2027" to "1/3/2028", "1/3/27" to "1/3/2027", "850" to "850 €", "3.2" to "3.2.1")) assertNotEquals(clave(a), clave(b), "$a y $b")
        assertEquals(listOf(ValueKind.MONEY, ValueKind.PERCENT, ValueKind.DATE, ValueKind.TERM, ValueKind.NUMBER, ValueKind.NUMBER, ValueKind.NUMBER), listOf("0 €", "0,5 %", "31/12/2026", "2 semanas", "3.2.10", "945123456", "12:30").map { v(it)!!.kind })
        assertNull(v("renta")); assertNull(v("€")); assertTrue(v("31/02/2027")!!.doubt != null); assertNull(v("29/02/2028")!!.doubt); assertTrue(v("29/02/2027")!!.doubt != null); assertEquals(1, v("12. meses")!!.runs, "la frase ya ha acabado")
        // Inventados: uno que cuadra y otro con una cifra cambiada.
        v("ES91 2100 0418 4502 0005 1332")!!.let { assertEquals(ValueKind.IBAN to 6, it.kind to it.runs); assertNull(it.doubt); assertEquals(it.key, v("ES9121000418450200051332")!!.key) }; assertTrue(v("ES91 2100 0418 4502 0005 1333")!!.doubt != null); assertTrue(v("ES91 2100 0418")!!.kind != ValueKind.IBAN)
        v("12345678Z")!!.let { assertEquals(ValueKind.TAX_ID, it.kind); assertNull(it.doubt) }; assertTrue(v("12345678A")!!.doubt != null); assertEquals(v("12345678-Z")!!.key, v("12.345.678-Z")!!.key); assertNull(v("X1234567L")!!.doubt)
        assertEquals(listOf("1200.5", "1200", "1200", "1.2", "0.123", null, null, "-5", "0"), listOf("1.200,50", "1.200", "1\u00A0200", "1,2", "0.123", "1.2.3", "12a", "−5", "-0").map(DocValues::number))
    }
    @Test fun ningunaEntradaRaraFalla() { val r = Random(5); val c = "0123456789.,-€$%/ESXa()ñº \u00A0"; repeat(40_000) { val w = List(r.nextInt(1, 5)) { (1..r.nextInt(1, 9)).map { c.random(r) }.joinToString("").replace(" ", "x") }; w.indices.forEach { i -> DocValues.at(w, i)?.let { assertTrue(it.runs in 1..w.size - i, "$w") } } } }
    @Test fun laResta() { assertEquals(listOf("+50", "−0,50", "+1.234.567", "+0,0009", "−1.000,01"), listOf("900" to "850", "0" to "0.5", "1234567" to "0", "0.1243" to "0.1234", "0" to "1000.01").map { DocDiff.minus(it.first, it.second) }); assertEquals(listOf("+50", "+0,01", "+0"), listOf("900.5" to "850.5", "1.469" to "1.459", "2" to "2").map { DocDiff.minus(it.first, it.second) }); assertNull(DocDiff.minus("9".repeat(30), "1")) }

    // --- Cambios ---
    @Test fun igualesEsNada() { compara(contrato, contrato).let { assertEquals(emptyList(), it.changes); assertTrue(it.complete); assertEquals(1f, it.alike) }; compara("", "").let { assertEquals(emptyList(), it.changes) } }

    @Test fun unImporte() = compara(contrato, contrato.replace("mensual será de 850,00", "mensual será de 900,00")).let { r ->
        val c = r.changes.single(); assertEquals("VALUES 850,00 € → 900,00 €", c.corto()); assertEquals(listOf("Diferencia: +50 €"), c.notes); assertEquals(setOf(ValueKind.MONEY), c.kinds); assertEquals("TERCERA. Renta", c.new!!.clause); assertEquals("La renta mensual será de", c.new!!.before); assertTrue(c.new!!.after.startsWith("y se paga")); assertEquals(3, c.new!!.spot.line); assertEquals(1, c.new!!.spot.page)
    }

    /** Dos importes intercambiados no se restan entre sí ni se quedan en uno. */
    @Test fun rentaYFianza() { val x = contrato.replace("fianza de 850,00", "fianza de 900,00"); val y = contrato.replace("mensual será de 850,00", "mensual será de 900,00"); compara(x, y).let { r -> assertEquals(listOf("VALUES 850,00 € → 900,00 €", "VALUES 900,00 € → 850,00 €"), r.cortos()) }
        compara("Pagará una renta de 850 € al mes.", "Pagará una fianza de 900 € al mes.").changes.single().let { assertEquals("VALUES renta de 850 € → fianza de 900 €", it.corto()); assertEquals(emptyList(), it.notes, "no es el mismo concepto: no se resta") } }

    @Test fun lasPalabrasQueCambianElSentido() {
        fun arriba(a: String, b: String) = compara("Se dice que $a y nada más que eso.", "Se dice que $b y nada más que eso.").changes.let { l -> assertTrue(l.isNotEmpty() && l.all { it.group == ChangeGroup.VALUES }, "$a / $b: ${l.map { it.corto() }}") }
        for ((a, b) in listOf("podrá hacerlo" to "no podrá hacerlo", "gastos incluidos" to "gastos excluidos", "sesenta días" to "setenta días", "pago mensual" to "pago bimestral", "es revocable" to "es irrevocable", "en junio" to "en julio", "30 días naturales" to "30 días hábiles", "850 €/mes" to "850 €/año", "IVA incluido" to "IVA no incluido", "No, se admite" to "No se admite", "850 €" to "850 $", "deberá pagar" to "debería pagar", "bruto" to "neto")) arriba(a, b)
        compara("la vivienda es amplia hoy", "la vivienda es grande hoy").changes.single().let { assertEquals("TEXT amplia → grande", it.corto()) }
    }

    /** Lo que solo cambia en tildes, mayúsculas o signos, o en cómo se escribe un importe, se dice; no se da por igual. */
    @Test fun nadaSeCalla() {
        for ((a, b) in listOf("él pagó ayer" to "él pago ayer", "el término dado" to "el terminó dado", "Casa grande" to "casa grande", "vino, pan" to "vino pan", "son 850 € justos" to "son 850,00 € justos", "exmarido suyo" to "ex-marido suyo")) compara(a, b).let { r -> assertEquals(listOf(ChangeGroup.MINOR), r.changes.map { it.group }, "$a / $b") }
        assertEquals("El mismo valor, escrito de otra forma.", compara("son 850 € justos", "son 850,00 € justos").changes.single().notes.single())
    }

    /** Otros saltos de línea y de página, y palabras partidas con guion: nada ha cambiado. */
    @Test fun otroReparto() {
        val p = contrato.trim().split(Regex("\\s+")); val r = Random(3)
        repeat(60) { val s = StringBuilder(); for (w in p) { s.append(if (w.length > 6 && w.all { it.isLowerCase() } && r.nextInt(4) == 0) w.take(4) + "-\n" + w.drop(4) else w); s.append(if (r.nextInt(6) == 0) "\n" else " ") }
            val l = s.toString().lines(); val corte = r.nextInt(1, l.size); compara(doc(contrato), doc(l.take(corte).joinToString("\n"), l.drop(corte).joinToString("\n"))).let { d -> assertEquals(emptyList(), d.cortos()) } }
        assertEquals(emptyList(), compara("cuesta 1.200\n€ al año y dura 30\ndías", "cuesta 1.200 €\nal año y dura 30 días").cortos(), "un valor partido por el salto")
    }

    @Test fun unaClausulaNueva() {
        val nueva = "SEGUNDA. Mascotas. La parte arrendataria puede tener animales en casa siempre que lo comunique y responda de lo que rompan."
        val l = contrato.trim().lines(); val b = (l.take(2) + nueva + l.drop(2).map { it.replace("QUINTA", "SEXTA").replace("CUARTA", "QUINTA").replace("TERCERA", "CUARTA").replace("SEGUNDA", "TERCERA") }).joinToString("\n")
        compara(contrato, b).let { r -> val partes = r.changes.filter { it.group == ChangeGroup.PARTS }; assertEquals(1, partes.size, r.cortos().toString()); assertNull(partes[0].old); assertTrue("animales en casa" in partes[0].new!!.text); assertTrue(r.changes.all { it.group == ChangeGroup.PARTS || it.group == ChangeGroup.NUMBERING }, r.cortos().toString()) }
        // Quitada: lo mismo, al revés.
        compara(b, contrato).let { r -> assertEquals(1, r.changes.count { it.group == ChangeGroup.PARTS && it.new == null }) }
    }

    /** Una cláusula nueva justo detrás, o delante, de un dato que cambia: dos avisos, no uno. */
    @Test fun nuevaPegadaAUnCambio() { val x = "Se paga cada mes.\nEl total es de 850 €.\nFirmado en el sitio de siempre."; val n = "SEXTA. Mascotas. Se admiten animales pequeños siempre que se avise antes por escrito y se paguen los daños."
        for (y in listOf("Se paga cada mes.\nEl total es de 900 €.\n$n\nFirmado en el sitio de siempre.", "Se paga cada mes.\nEl total es de 900 €.\n$n")) { val v = if (y.endsWith(n)) x.lines().dropLast(1).joinToString("\n") else x; compara(v, y).let { r -> assertEquals(listOf(ChangeGroup.VALUES, ChangeGroup.PARTS), r.changes.map { it.group }, r.cortos().toString()); assertEquals("VALUES 850 €. → 900 €.", r.cortos()[0]); assertEquals(listOf("Diferencia: +50 €"), r.changes[0].notes); assertNull(r.changes[1].old) }; assertEquals(2, compara(y, v).changes.size) }
        compara("850 € al mes.", "$n\n900 € al mes.").let { r -> assertEquals(listOf("VALUES 850 € → 900 €", "PARTS · → $n"), r.cortos()) }
    }

    @Test fun movidaYConUnCambioDentro() {
        val l = contrato.trim().lines(); val b = listOf(l[0], l[1], l[4], l[2], l[3], l[5]); compara(contrato, b.joinToString("\n")).let { r -> assertEquals(listOf(ChangeGroup.MOVED), r.changes.map { it.group }.distinct(), r.cortos().toString()) }
        compara(contrato, b.joinToString("\n").replace("fianza de 850,00", "fianza de 1.700,00")).let { r -> assertEquals(1, r.changes.count { it.group == ChangeGroup.MOVED }, r.cortos().toString()); assertEquals("VALUES 850,00 € → 1.700,00 €", r.cortos()[0]) }
    }

    @Test fun repetidas() { val f = "El pago se hará por transferencia a la cuenta de siempre."; compara("$f\nOtra cosa distinta aquí.\n$f", "$f\nOtra cosa distinta aquí.").changes.single().let { assertNull(it.new); assertEquals("Este mismo texto aparece 2 veces en la anterior y 1 vez en la nueva.", it.notes.single()) } }

    // --- Páginas ---
    private fun larga(n: Int, pie: (Int) -> String, cab: (Int) -> String = { "Empresa Ficticia S.L." }, cuerpo: (Int) -> String = { "Texto propio de la hoja $it con palabras distintas como w${it}a w${it}b w${it}c.\nY otra línea w${it}d w${it}e w${it}f." }) = doc(*(1..n).map { "${cab(it)}\n${cuerpo(it)}\n${pie(it)}" }.toTypedArray())
    @Test fun encabezadosYPies() {
        val a = larga(10, { "Página $it de 10" }); assertEquals(emptyList(), compara(a, a).cortos())
        // Todo corrido media página: el encabezado y el número caen en medio de otro texto.
        val todo = a.pages.flatMap { it.lines.drop(1).dropLast(1) }; val corrido = PagedDoc(todo.chunked(3).mapIndexed { i, l -> PageText(i + 1, PageOrigin.PDF, listOf(PageLine("Empresa Ficticia S.L.")) + l + PageLine("Página ${i + 1} de 7")) }); assertEquals(emptyList(), compara(a, corrido).cortos())
        assertEquals(1, compara(a, larga(10, { "Página $it de 10" }, { "Empresa Ficticia S.A." })).changes.size.coerceAtMost(1)); assertTrue(compara(a, larga(10, { "Página $it de 10" }, { "Empresa Ficticia S.A." })).changes.isNotEmpty())
        // Una nota que desaparece de tres páginas se dice.
        val nota = larga(10, { "Página $it de 10" }, { "Borrador no vinculante" }); val menos = larga(10, { "Página $it de 10" }, { if (it > 7) "" else "Borrador no vinculante" }); assertEquals("Es una línea que se repite: está en 10 de 10 páginas de la anterior y en 7 de 10 de la nueva.", compara(nota, menos).changes.single().also { assertTrue(it.repeated) }.notes.single())
    }
    /** Un número suelto al pie es un número de página solo si sube de uno en uno: el total de una factura, no. */
    @Test fun elTotalNoEsUnNumeroDePagina() { assertEquals("VALUES 1200 → 1300", compara("FACTURA\nServicio de prueba\n1200", "FACTURA\nServicio de prueba\n1300").cortos().single()); val a = larga(5, { "$it" }); assertEquals(emptyList(), compara(a, a).changes); assertTrue(compara(larga(5, { "$it" }), larga(5, { if (it == 5) "900" else "$it" })).changes.isNotEmpty(), "un número que rompe la serie se dice") }

    @Test fun paginaSinLeer() {
        val a = larga(5, { "" }); val b = sinLeer(a, 3); compara(a, b).let { r -> assertTrue(!r.complete); assertEquals(listOf(3), r.new.unread); assertTrue(r.changes.isNotEmpty() && r.changes.all { it.uncertain }, r.cortos().toString()); assertTrue(r.changes.any { "La página 3 de la nueva no se ha leído" in it.notes.joinToString() }) }
        compara(b, b).let { assertEquals(emptyList(), it.changes); assertTrue(!it.complete, "sin leer no es igual") }; val c = a.copy(pages = a.pages.map { if (it.number == 2) it.copy(missing = "una imagen") else it }); assertTrue(!compara(a, c).complete)
        compara(a, a.copy(pages = a.pages.map { if (it.number == 4) it.copy(lines = it.lines.map { l -> PageLine(l.text.replace("w4b", "cambiada")) }) else it })).changes.single().let { assertEquals(4, it.new!!.spot.page); assertEquals(4, it.old!!.spot.page) }
    }

    /** Lo que solo está en la nueva no puede estar en una página sin leer de la nueva. */
    @Test fun laDudaVaEnSuLado() { val a = doc(contrato); val b = PagedDoc(doc("$contrato\nSEXTA. Animales. Se admiten en casa siempre que se avise antes por escrito y se paguen los daños que hagan.").pages + PageText(2, PageOrigin.UNREAD, emptyList()))
        compara(a, b).changes.single().let { assertTrue(!it.uncertain && it.old == null) }; compara(PagedDoc(b.pages), a).changes.single().let { assertTrue(!it.uncertain && it.new == null) }; compara(doc(contrato + "\nOtra frase más."), PagedDoc(a.pages + b.pages[1])).changes.single().let { assertTrue(it.uncertain && it.new == null) }
        compara(doc("El total es de 850 €."), PagedDoc(doc("El total es de 900 €.").pages + b.pages[1])).let { assertTrue(it.changes.single().uncertain && !it.complete) } }

    @Test fun factura() {
        val a = "Concepto Cantidad Precio Total\nTornillo largo 2 1,50 € 3,00 €\nTuerca ancha 4 0,25 € 1,00 €\nBase 4,00 €\nIVA 21 % 0,84 €\nTotal 4,84 €"
        assertEquals(listOf("VALUES 2 → 3", "VALUES 3,00 € → 4,50 €"), compara(a, a.replace("largo 2 1,50 € 3,00", "largo 3 1,50 € 4,50")).cortos()); compara(a, a.replace("\nBase", "\nArandela fina 10 0,10 € 1,00 €\nBase")).let { r -> assertEquals("VALUES · → Arandela fina 10 0,10 € 1,00 €", r.cortos().single()) }
        compara("Pague en ES91 2100 0418 4502 0005 1332 antes del día 5.", "Pague en ES66 2100 0418 4012 3456 7891 antes del día 5.").changes.single().let { assertTrue("cuenta bancaria" in it.notes.joinToString()); assertEquals(setOf(ValueKind.IBAN), it.kinds) }
    }

    // --- Lo que encontró la revisión ---
    private fun hojas(vararg t: String?) = PagedDoc(t.mapIndexed { i, x -> if (x == null) PageText(i + 1, PageOrigin.UNREAD, emptyList()) else doc(x).pages[0].copy(number = i + 1) })
    private val c1 = "Uno a uno se revisan los recibos de luz del local."; private val c2 = "Dos veces al año vendrá una persona a mirar la caldera, los radiadores y también las tuberías."; private val c3 = "Tres llaves quedan en manos del portero de la finca."
    @Test fun loQuePuedeEstarEnUnaPaginaSinLeer() {
        val fin = "Al final firman las dos partes en prueba de que están conformes con lo escrito, sin nada más que añadir ni que quitar por ninguna de ellas en este día."; compara(hojas("Texto del principio que no cambia.", "$c1\n$c2\n$c3", fin), hojas("Texto del principio que no cambia.", null, "$fin\n$c2")).let { r -> assertTrue(r.changes.any { it.group == ChangeGroup.MOVED }, r.cortos().toString()); r.changes.filter { it.new == null }.let { l -> assertTrue(l.size == 2 && l.all { it.uncertain && "La página 2 de la nueva no se ha leído" in it.notes.last() }, r.cortos().toString()) } }
        // Lejos: un párrafo entero queda en duda; una palabra suelta, no.
        compara(hojas("$c1\n$c2\n$c3", "Otra hoja que sigue.", "La última."), hojas("$c1\n$c3", "Otra hoja que sigue.", null)).changes.first { it.old != null && "caldera" in it.old!!.text }.let { assertTrue(it.uncertain && it.new == null) }
        compara(hojas("La renta no incluye la luz del local.", "Otra hoja que sigue igual."), hojas("La renta incluye la luz del local.", "Otra hoja que sigue igual.", null)).changes.first { it.old?.text == "no" }.let { assertTrue(!it.uncertain) }
        // Corto pero entero: un importe con su nombre, o una frase, también puede estar en la página sin leer o dentro de una imagen.
        for (t in listOf("Fianza: 1.200 €.", "Se admiten animales.")) { val x = hojas("$c1\n$t\n$c3", "Otra hoja que sigue igual."); val y = hojas("$c1\n$c3", "Otra hoja que sigue igual.", null); compara(x, y).changes.first { it.old != null }.let { assertTrue(it.uncertain && it.new == null && "La página 3 de la nueva" in it.notes.last(), t) }
            val z = hojas("$c1\n$c3", "Otra hoja que sigue igual."); compara(x, z.copy(pages = z.pages.map { if (it.number == 1) it.copy(missing = "una imagen") else it })).changes.single().let { assertTrue(it.uncertain && it.new == null, t) }; compara(x, z).changes.single().let { assertTrue(!it.uncertain, t) } }
        // Aunque lo que falta caiga a caballo de dos frases o de dos líneas que empiezan igual.
        for ((x, y) in listOf("Es la casa. Se admiten perros. Se admiten gatos. Fin." to "Es la casa. Se admiten gatos. Fin.", "Extras\nPlaza de garaje 40 €\nPlaza de trastero 20 €" to "Extras\nPlaza de trastero 20 €")) compara(hojas(x), hojas(y, null)).changes.single { it.old != null }.let { assertTrue(it.uncertain, x) }
        hojas("La renta incluye la luz del local.").let { y -> compara(hojas("La renta no incluye la luz del local."), y.copy(pages = listOf(y.pages[0].copy(missing = "una imagen")))).changes.single().let { assertTrue(it.uncertain) } }
        val a = hojas("$c1\n$c2\n$c3"); compara(a, a.copy(pages = listOf(hojas("$c1\n$c3").pages[0].copy(missing = "una imagen")))).changes.single().let { assertTrue(it.uncertain && "no se ha leído entera" in it.notes.last()) }
    }
    @Test fun faltanHojas() { compara("Texto igual.\nPágina 1 de 5", "Texto igual.\nPágina 1 de 8").let { r -> assertEquals(emptyList(), r.changes); assertEquals(2, r.warnings.size); assertTrue("Página 1 de 8" in r.warnings[1] && "tiene 1 página." in r.warnings[1]) }; larga(5, { "Página $it de 5" }).let { assertEquals(emptyList(), compara(it, it).warnings) } }
    @Test fun unaLineaRepetidaEnOtrasHojas() { fun d(sin: Int) = larga(10, { if (it == sin) "" else "El firmante acepta esta hoja" })
        compara(d(10), d(1)).changes.single().let { assertTrue("1 y 10" in it.notes.single(), it.notes.toString()) }; assertEquals(emptyList(), compara(d(1), d(1)).changes)
        fun e(n: Int, vararg sin: Int) = larga(n, { if (it in sin) "" else "El firmante acepta esta hoja" })
        fun avisos(a: PagedDoc, b: PagedDoc) = compara(a, b).changes.flatMap { it.notes }.filter { "se repite" in it }
        assertEquals(listOf("Es una línea que se repite en varias páginas. No está en la página 10 de la anterior ni en la página 1 de la nueva."), avisos(e(10, 10), e(11, 1))); assertEquals(emptyList(), avisos(e(10, 1), e(11, 1)), "la portada de las dos"); assertEquals(emptyList(), avisos(e(10, 10), e(11, 11)), "la última de las dos"); assertEquals(emptyList(), avisos(e(10, 1, 10), e(11, 1, 11)), "las dos puntas"); assertEquals(listOf("Es una línea que se repite en varias páginas. No está en la página 5 de la anterior ni en la página 8 de la nueva."), avisos(e(10, 1, 5), e(11, 1, 8)))
        compara(larga(5, { "Cuota mensual 12,00 €" }), larga(5, { "Cuota mensual 1.200 €" })).let { r -> assertTrue(r.changes.isNotEmpty() && r.changes.all { it.group == ChangeGroup.VALUES }, r.cortos().toString()) } }
    @Test fun losDibujosPequenos() { val a = doc(contrato); fun con(n: Long?) = a.copy(pages = a.pages.map { it.copy(small = n) })
        assertEquals(emptyList(), compara(con(5), con(5)).warnings); assertEquals(2, compara(con(5), con(6)).warnings.size); assertTrue("la nueva" in compara(con(null), con(5)).warnings.single())
        // El mismo sello en varias páginas que desaparece de una, o dos que se cambian de sitio.
        fun s(vararg n: Long?) = PagedDoc(n.mapIndexed { i, x -> doc("Hoja con texto propio q$i").pages[0].copy(number = i + 1, small = x) })
        fun w(a: PagedDoc, b: PagedDoc) = compara(a, b).warnings.map { it.substringBefore(" hay algo") }
        assertEquals(listOf("En la página 2 de la anterior"), w(s(7, 7), s(7, null))); assertEquals(listOf("En las páginas 1 y 2 de la anterior", "En las páginas 1 y 2 de la nueva"), w(s(7, 8), s(8, 7))); assertEquals(emptyList(), w(s(7, 7), s(7, 7, 7)), "un logotipo en todas"); assertEquals(listOf("En las páginas 1 y 2 de la anterior", "En la página 1 de la nueva"), w(s(7, 7), s(7, null, null))); assertEquals(emptyList(), w(s(7, null), s(null, 7, null))); assertEquals(emptyList(), w(s(7, 7, 7), sinLeer(s(7, 7, 7), 3)), "de la que no se ha leído no se sabe"); assertEquals(emptyList(), w(s(7, null, 7), sinLeer(s(7, null, 7, null), 3))) }
    @Test fun valoresQueSeParecen() {
        fun v2(a: String, b: String) = compara("Ajuste $a en esta hoja.", "Ajuste $b en esta hoja.").changes.single()
        for ((a, b) in listOf("850,00 €" to "(850,00 €)", "850,00 €" to "850,00- €", "850,00 €" to "(850,00) €", "850,00 €" to "850,00 €-", "850,00 €" to "850,00€-", "€ 850" to "€ (850)", "2 %/mes" to "2 %/año", "2%/mes" to "2%/año", "5 %-10 %" to "5 %-15 %", "3 €/m²" to "3 €/m³", "3 €/m²" to "3 €/m", "$ 1,200" to "$ 1.20", "$1,200" to "$1,200-", "1,200" to "1,200-", "$ 1,200 / mes" to "$ 1.20 / mes", "$1,200/mes" to "$1,200/año", "$850/mes" to "$850/año", "1,200 horas" to "1,250 horas", "1,200 horas" to "1.2 horas", "850,00" to "850,00-", "cláusula 4.1" to "cláusula 4.10", "pedido 00123" to "pedido 123", "$1,200" to "$1.20")) v2(a, b).let { assertEquals(ChangeGroup.VALUES, it.group, "$a / $b"); assertTrue(it.notes.none { n -> "mismo valor" in n }, "$a / $b ${it.notes}") }
        assertEquals(emptyList(), v2("$1,200", "$1,250").notes, "se lee de dos maneras: no se resta"); assertEquals(listOf("Diferencia: +0,01 €/l"), v2("1,459 €/l", "1,469 €/l").notes); assertEquals(listOf("Diferencia: −1.700 €"), v2("850 €", "-850 €").notes); assertEquals(v("1.250.- €")!!.key, v("1250 €")!!.key)
        assertEquals(emptyList(), v2("$ 1,200", "$ 1,250").notes); assertEquals(emptyList(), v2("-1,200 $", "-1,250 $").notes); assertEquals(emptyList(), v2("900,00 €", "(850,00) €").notes); assertEquals(v("2%/mes")!!.key, v("2 %/mes")!!.key); assertEquals(v("-1,200 $")!!.key, v("1,200- $")!!.key); assertEquals(listOf("Diferencia: +0,01 $/l"), v2("$ 1,459 / l", "$ 1,469 / l").notes)
        for ((a, b) in listOf("850 €-900 €" to "850 €-950 €", "850 € -900 €" to "850 € -950 €", "5 % -10 %" to "5 % -15 %", "1,200 $/mes" to "1,250 $/mes", "$ 1,200 / mes" to "$ 1,250 / mes", "1,200 horas" to "1,250 horas")) assertEquals(emptyList(), v2(a, b).notes, a)
        for ((a, b) in listOf("2 %/mes" to "2 % / mes", "2%/mes" to "2 % /mes", "$850/mes" to "850 $ / mes", "$1,200/mes" to "1,200 $ / mes", "€ 850 / mes" to "850 €/mes")) { assertEquals(DocValues.at(a.split(' '), 0)!!.key, DocValues.at(b.split(' '), 0)!!.key, "$a / $b"); assertEquals(ChangeGroup.MINOR, v2(a, b).group, a) }
        assertEquals("TEXT m² → m³", compara("la terraza en m² que se mide", "la terraza en m³ que se mide").cortos().single())
        // Una cabecera de tabla no es la moneda de lo que viene debajo.
        compara("Concepto Importe (€)\n2 Tornillos muy largos y finos 3,00", "Concepto Importe (€)\n3 Tornillos muy largos y finos 3,00").changes.single().let { assertEquals("VALUES 2 → 3", it.corto()); assertEquals(emptyList(), it.notes) }; compara("Importe €\n2 Tornillos", "Importe €\n3 Tornillos").let { assertEquals("VALUES 2 → 3", it.cortos().single()) }
        for ((a, b) in listOf("F2026-0012" to "F2026-0013", "FV2026000001234" to "FV2026000001235", "F20260012" to "F20260013")) v2(a, b).let { assertEquals(setOf(ValueKind.NUMBER), it.kinds, a); assertEquals(emptyList(), it.notes, a) }
        assertTrue(DocValues.at("NIF B12345678".split(' '), 1)!!.doubt != null)
    }
    @Test fun loMismoGuardadoDeOtraForma() {
        assertEquals(emptyList(), compara("El IVA es 21 % y no podrá pagar en 30 días; son 1 200 € en la oficina.", "El IVA es 21\u00A0% y no\u00A0podra\u0301 pagar en 30\u00A0di\u0301as; son 1 200\u202F€ en la oﬁcina.").cortos().filter { "200" !in it }); assertEquals("1200", DocValues.number("1\u00A0200")); assertEquals("ñáüç", DocValues.tidy("n\u0303a\u0301u\u0308c\u0327"))
        assertEquals(emptyList(), compara("la renta -gastos no incluidos- que se paga", "la renta -gastos no incluidos-\nque se paga").cortos())
        for ((a, b) in listOf("3º Izquierda" to "5º Izquierda", "1.5 Kg de cemento" to "2.5 Kg de cemento", "3º B" to "5º B", "3º B, 28001 Madrid" to "5º B, 28001 Madrid", "3º Exterior" to "4º Exterior", "3º B de la calle Mayor." to "5º B de la calle Mayor.", "3º A de la calle Mayor." to "5º A de la calle Mayor.", "3º Bajo derecha" to "4º Bajo derecha", "1.80 Metros" to "1.90 Metros")) assertEquals(ChangeGroup.VALUES, compara("Situada en:\n$a", "Situada en:\n$b").changes.single().group, a)
        assertEquals(ChangeGroup.NUMBERING, compara("Así:\n1º A efectos de este papel, vale.", "Así:\n2º A efectos de este papel, vale.").changes.single().group)
        for (t in listOf("2º Bajo ningún concepto", "3. Centro de trabajo, donde", "2º Centro de trabajo, donde", "2º Interior y fachada donde")) compara("1º Renta mensual fijada.\n$t se pagarán más de 850 €.", "1º Renta mensual fijada.\n$t se pagarán más de 900 €.").changes.single().let { assertTrue(it.new!!.clause!!.startsWith(t.take(8)), "${it.new!!.clause}") }
        // Partidas en mayúsculas, en una lista sin puntos o dentro de un inciso: la otra versión tiene la palabra entera.
        for ((a, b) in listOf("Obligaciones:\n-Pagar la luz\n-El inquilino entregará las llaves" to "Obligaciones:\n-Pagar la luz\n-El inquilino entre-\ngará las llaves", "CONTRATO DE ALQUILER" to "CONTRA-\nTO DE ALQUILER", "CONTRATO DE ALQUILER" to "CONTRA\u00AD\nTO DE ALQUILER", "la renta -gastos no incluidos- que se paga" to "la renta -gastos no inclui\u00AD\ndos- que se paga")) { assertEquals(emptyList(), compara(a, b).cortos(), b); assertEquals(emptyList(), compara(b, a).cortos(), b) }
        for ((a, b) in listOf("Ajuste 850,00 €" to "Ajuste \u00AD850,00 €", "Pedido 1 F20260012" to "Pedido 1 F2026\u00AD0012", "Anexo A12" to "Anexo A\u00AD12", "Piso 2B" to "Piso 2\u00ADB")) assertTrue(compara(a, b).changes.isNotEmpty(), "un guion junto a cifras se dice"); assertEquals("TEXT ACUERDO → CONTRATO", compara("ACUERDO DE ALQUILER", "CONTRA\u00AD\nTO DE ALQUILER").cortos().single())
        // Una lista con guion no es un inciso, y el guion que solo sirve para partir no se ve.
        for (antes in listOf("", "Obligaciones:\n")) assertEquals(emptyList(), compara("$antes-El inquilino entregará las llaves al salir.", "$antes-El inquilino entre-\ngará las llaves al salir.").cortos()); assertEquals(emptyList(), compara("Es un contrato indefinido y firme.", "Es un contrato inde\u00ADfinido y fir\u00AD\nme.").cortos())
    }
    @Test fun cadaCosaEnSuAviso() {
        assertEquals(listOf("TEXT Renta → Alquiler", "NUMBERING 3. → 4."), compara("Fin.\n3. Renta mensual.", "Fin.\n4. Alquiler mensual.").cortos(), "el número va aparte")
        // Junto a una página sin leer no se parte: no se sabe qué es de qué.
        val largo = "Sirve.\nSe admiten animales pequeños siempre que se avise antes por escrito y se paguen los daños que hagan."
        compara(hojas(c1, null, c3), hojas(c1, largo, c3)).changes.single().let { assertTrue(it.uncertain && it.old == null && it.new!!.text.startsWith("Sirve. Se admiten")) }
        // Seis palabras que cambian de sitio son un quitado y un añadido, no un párrafo movido.
        val medio = "Una línea bastante más larga que se queda siempre en su sitio entre las otras dos."; val corta = "La caldera nueva se revisa pronto."
        compara("Arriba del todo.\n$corta\n$medio\nAbajo del todo.", "Arriba del todo.\n$medio\n$corta\nAbajo del todo.").let { r -> assertEquals(2, r.changes.size, r.cortos().toString()); assertTrue(r.changes.none { it.group == ChangeGroup.MOVED }) }
        // Las notas de la página no tapan el número del pie.
        fun con(n: Int) = larga(5, { "Página $it de $n" }).let { d -> d.copy(pages = d.pages.map { p -> p.copy(lines = p.lines + List(4) { PageLine("Nota: una$it x${p.number}", note = true) }) }) }
        assertEquals(emptyList(), compara(con(5), con(6)).cortos())
        assertNull(v("(€) 850"), "una cabecera no es la moneda de la columna de al lado"); assertTrue(v("AB12 3456 7890 1234 5678 9012 3456 7890 12")!!.kind != ValueKind.IBAN, "no hay cuentas de ese país")
    }
    /** Muchos trozos sin parecido entre anclas: se deja de afinar y se dice. */
    @Test fun elTrabajoTieneTope() { val r = Random(4); fun l() = (0 until 400).flatMap { k -> listOf(1000 + k) + List(1200) { r.nextInt(3) } }.toIntArray()
        val x = com.allthis.ios.data.Aligner(l(), l()) {}; val t = System.nanoTime(); x.run(0, x.match.size, 0, x.match.size, 5); println("con tope: ${(System.nanoTime() - t) / 1_000_000} ms"); assertTrue(x.coarse) }
    /** Una lista larguísima en la que cambia todo: ni se eterniza ni deja de poderse cancelar. */
    @Test fun muchosCambios() { fun t(p: Int) = List(20_000) { "Ref_A$it Tornillo ${10 + p},50 €" }.joinToString("\n")
        val t0 = System.nanoTime(); val r = compara(t(0), t(1)); val ms = (System.nanoTime() - t0) / 1_000_000; println("20.000 cambios: $ms ms"); assertEquals(20_000, r.changes.size); assertTrue(ms < 10_000, "$ms ms"); var n = 0; assertFailsWith<IllegalStateException> { DocDiff.compare(doc(t(0)), doc(t(1))) { if (++n > 100) error("cancelado") } } }

    // --- Al azar y grande ---
    /** Cambios al azar: nunca se pierde una palabra, y al revés salen los mismos con los lados cambiados. */
    @Test fun alAzar() {
        val r = Random(11); val voc = List(60) { "p$it".map { c -> if (c.isDigit()) 'a' + (c - '0') else c }.joinToString("") } + listOf("no", "850 €", "21 %", "3 días", "1/2/2027", "Casa.", "casa,", "3.")
        repeat(1500) { n -> val a = List(r.nextInt(0, 90)) { voc.random(r) }.toMutableList(); val b = a.toMutableList()
            repeat(r.nextInt(0, 6)) { when (r.nextInt(4)) { 0 -> b.add(r.nextInt(b.size + 1), voc.random(r)); 1 -> if (b.isNotEmpty()) b.removeAt(r.nextInt(b.size)); 2 -> if (b.isNotEmpty()) b[r.nextInt(b.size)] = voc.random(r); else -> if (b.size > 30) { val s = r.nextInt(b.size - 20); val t = b.subList(s, s + 18).toList(); repeat(18) { b.removeAt(s) }; b.addAll(r.nextInt(b.size + 1), t) } } }
            fun t(l: List<String>) = l.chunked(9).joinToString("\n") { it.joinToString(" ") }
            val x = compara(t(a), t(b)); val y = compara(t(b), t(a)); if (t(a).split(Regex("\\s+")) == t(b).split(Regex("\\s+"))) assertEquals(emptyList(), x.changes) else assertTrue(x.changes.isNotEmpty() && y.changes.isNotEmpty(), "$n") }
    }
    @Test fun cienPaginas() {
        fun p(n: Int, igual: Boolean) = List(45) { l -> if (igual) "Una línea que es siempre la misma en todas las hojas del documento" else "Cláusula de la hoja $n línea $l con palabras propias x${n * 45 + l} y otras corrientes de relleno" }.joinToString("\n")
        for (igual in listOf(false, true)) { val a = doc(*Array(100) { p(it, igual) }); val b = a.copy(pages = a.pages.map { q -> if (q.number % 10 == 0) q.copy(lines = q.lines.mapIndexed { i, l -> if (i == 20) PageLine(l.text + " por 850 €") else l }) else q }); val t = System.nanoTime(); val r = compara(a, b); val ms = (System.nanoTime() - t) / 1_000_000; println("100 páginas, iguales=$igual: $ms ms"); assertTrue(ms < 8000, "$ms ms"); assertTrue(!r.coarse); assertEquals(10, r.changes.size); assertTrue(r.changes.all { it.new!!.spot.page % 10 == 0 && it.group == ChangeGroup.VALUES }) }
    }
    /** Dos textos enormes que no se parecen en nada no se quedan pensando, y se dice. */
    @Test fun distintosDelTodo() { val r = Random(2); val v = listOf("uno", "dos", "tres"); fun d() = doc(*Array(60) { List(40) { List(12) { v.random(r) }.joinToString(" ") }.joinToString("\n") })
        val t = System.nanoTime(); val x = compara(d(), d()); val ms = (System.nanoTime() - t) / 1_000_000; println("sin parecido: $ms ms"); assertTrue(ms < 20_000)
        assertTrue(x.coarse, "no lo dice"); assertTrue(x.changes.isNotEmpty())
        assertTrue(compara("uno dos tres cuatro cinco seis", "rojo verde azul negro blanco gris").alike < 0.1f) }
    @Test fun seCancela() { var n = 0; assertFailsWith<IllegalStateException> { DocDiff.compare(doc(contrato), doc(contrato.replace("850", "900"))) { if (++n > 2) error("cancelado") } } }
}
