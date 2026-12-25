package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.BalanceState
import com.allthis.ios.data.Cert10T
import com.allthis.ios.data.Cert10TBalancer
import com.allthis.ios.data.Cert10TLogic
import com.allthis.ios.data.Cert10TParser
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.PayslipParser
import com.allthis.ios.data.PdfCrypt
import com.allthis.ios.data.PdfLock
import com.allthis.ios.data.PdfPasswords
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.SecretStore
import com.allthis.ios.data.SharedHandoff
import com.allthis.ios.data.SharedIntake
import com.allthis.ios.data.Store
import com.allthis.ios.data.setDocOcr
import com.allthis.ios.data.addDoc
import com.allthis.ios.data.saveCert10T
import com.allthis.ios.ui.readDocText
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Nóminas desde el correo (parte sin contraseñas de correo) y certificado 10-T (11-dic). Todos los textos son INVENTADOS para las
 * pruebas: ni las empresas, ni los NIF, ni los importes son de nadie.
 */
internal object FicticiosDiezT {
    /** Nómina con bases antes de los descuentos, cotización de horas extra y MEI desglosadas y el cuadro de la empresa debajo. */
    val nominaDesglosada = """
        RECIBO DE SALARIOS (FICTICIO)
        EMPRESA: TALLERES INVENTADOS S.L.
        CIF: B11111111
        PERIODO: del 01/03/2027 al 31/03/2027
        SALARIO BASE                  1.600,00
        HORAS EXTRAORDINARIAS           150,00
        TOTAL DEVENGADO               1.750,00
        BASE IRPF                     1.750,00
        BASE DE COTIZACIÓN            1.800,00
        BASE CONTINGENCIAS COMUNES    1.800,00
        CONTINGENCIAS COMUNES 4,70%      84,60
        DESEMPLEO 1,55%                  27,90
        FORMACIÓN PROFESIONAL 0,10%       1,80
        MEI 0,13%                         2,34
        COTIZACIÓN HORAS EXTRA FUERZA MAYOR 2,00%   1,00
        HORAS EXTRA ESTRUCTURALES 4,70%   4,70
        IRPF 11,00%                     192,50
        TOTAL A DEDUCIR                 314,84
        LÍQUIDO A PERCIBIR            1.435,16
        DETERMINACIÓN DE LAS BASES DE COTIZACIÓN A LA SEGURIDAD SOCIAL Y APORTACIÓN DE LA EMPRESA
        CONTINGENCIAS COMUNES   1.800,00   23,60   424,80
        DESEMPLEO               1.800,00    5,50    99,00
        MEI                     1.800,00    0,58    10,44
    """.trimIndent()

    /** Certificado de la Agencia Tributaria (territorio común) con los importes debajo de sus rótulos, como una tabla. */
    val aeat = """
        CERTIFICADO DE RETENCIONES E INGRESOS A CUENTA DEL IMPUESTO SOBRE LA RENTA DE LAS PERSONAS FÍSICAS
        Agencia Tributaria
        Ejercicio 2026
        Datos del perceptor
        NIF: 00000000T
        Apellidos y nombre: PERSONA DE PRUEBA
        Datos del retenedor o pagador
        NIF: B22222222
        Apellidos y nombre o razón social: SERVICIOS FICTICIOS DEL NORTE, S.L.
        Rendimientos del trabajo (excepto incapacidad laboral)
        Dinerarios
        Importe íntegro satisfecho     Retenciones practicadas
        24.000,00                      3.360,00
        En especie
        Valoración     Ingresos a cuenta efectuados     Ingresos a cuenta repercutidos
        600,00         84,00                            0,00
        Rendimientos derivados de incapacidad laboral
        Dinerarios
        Importe íntegro satisfecho     Retenciones practicadas
        1.000,00                       140,00
        Reducciones (art. 18.2 y 18.3)   0,00
        Gastos fiscalmente deducibles (cotizaciones a la Seguridad Social)   1.587,50
        Atrasos que corresponde imputar a ejercicios anteriores
        Importe íntegro     Retenciones
        300,00              42,00
        Aportaciones a planes de pensiones   0,00
        Dietas y asignaciones para gastos de viaje exceptuadas de gravamen   250,00
        Rentas exentas   0,00
        Fecha: 20 de enero de 2027
    """.trimIndent()

    /** 10-T foral de Gipuzkoa con etiqueta e importe en la misma línea (en otro orden que el de la AEAT). */
    val gipuzkoa = """
        GIPUZKOAKO FORU ALDUNDIA - DIPUTACIÓN FORAL DE GIPUZKOA
        10-T CERTIFICADO DE RETENCIONES Y DE INGRESOS A CUENTA
        Ejercicio: 2026
        Pagador
        Razón social: COOPERATIVA INVENTADA S.COOP.
        NIF: F33333333
        Perceptor
        Nombre: PERSONA FICTICIA
        Dietas exentas 340,00
        Retribuciones dinerarias: Íntegro 30.500,00 Retención 5.185,00
        Retribuciones en especie: Valoración 1.200,00 Ingreso a cuenta 228,00
        Importe no integrable 0,00
        Cotizaciones a la Seguridad Social (gastos deducibles) 1.936,75
        Aportaciones a EPSV 1.000,00
    """.trimIndent()
}

class NominasDiezTTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-diez-t").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        FileIo.picked = emptyList(); FileIo.fake.clear()
        Ocr.answer = null; Ocr.calls.clear()
        PdfLock.reset(); SecretStore.reset()
        SharedHandoff.takePayslipDoc(); SharedHandoff.takeCertDoc()
    }

    @After fun recoger() {
        rule.waitForIdle()
        Ocr.answer = null; FileIo.picked = emptyList(); FileIo.fake.clear()
        PdfLock.reset(); SecretStore.reset()
    }

    // ───────────── Arreglos del lector de nóminas ─────────────

    @Test fun nominaNoConfundeLasBasesConLaRetencion() {
        val p = PayslipParser.parse(FicticiosDiezT.nominaDesglosada)
        assertEquals(3, p.month); assertEquals(2027, p.year)
        // «BASE IRPF 1.750,00» va antes que la retención: antes se leía como IRPF.
        assertEquals(19_250L, p.irpfCents)
        assertEquals(175_000L, p.grossCents); assertEquals(143_516L, p.netCents); assertEquals(31_484L, p.deductionsCents)
        // La línea del devengo, no la de su cotización.
        assertEquals(15_000L, p.overtimeCents)
        // «Base sujeta a retención» y un tipo en % sin importe: la retención está en la línea siguiente.
        val q = PayslipParser.parse("BASE SUJETA A RETENCIÓN 2.000,00\nRETENCIÓN IRPF 12,00 %\n240,00\nLÍQUIDO A PERCIBIR 1.650,00")
        assertEquals(24_000L, q.irpfCents)
    }

    @Test fun seguridadSocialSumaHorasExtraYMeiPeroNoLaEmpresa() {
        val p = PayslipParser.parse(FicticiosDiezT.nominaDesglosada)
        // 84,60 + 27,90 + 1,80 + 2,34 (MEI) + 1,00 (h. extra fuerza mayor) + 4,70 (h. extra estructurales). Ni las bases ni lo de la empresa.
        assertEquals(8460L + 2790 + 180 + 234 + 100 + 470, p.socialSecurityCents)
        // Las de horas extra solo cuando van aparte; la nómina de siempre sigue igual.
        assertEquals(8084L + 2666 + 172, PayslipParser.parse(Ficticios.nomina).socialSecurityCents)
        assertEquals(20_640L, PayslipParser.parse(Ficticios.nomina).irpfCents)
        assertEquals(12_000L, PayslipParser.parse(Ficticios.nomina).overtimeCents)
        // «MEI» como palabra entera.
        assertNull(PayslipParser.parse("COMPLEMEIS 5,00").socialSecurityCents)
    }

    // ───────────── PDF con contraseña ─────────────

    @Test fun variantesDeContrasenaYCifradoDetectado() {
        assertEquals(listOf(" prueba-1234 ", "prueba-1234", "PRUEBA-1234"), PdfPasswords.candidates(" prueba-1234 "))
        assertEquals(listOf("Ab1"), PdfPasswords.candidates("Ab1").take(1))
        assertTrue(PdfPasswords.candidates("   ").all { it.isNotEmpty() })
        assertTrue(PdfCrypt.looksEncrypted("%PDF-1.7\n1 0 obj\ntrailer << /Root 1 0 R /Encrypt 5 0 R >>".encodeToByteArray()))
        assertFalse(PdfCrypt.looksEncrypted("%PDF-1.7\ntrailer << /Root 1 0 R >>".encodeToByteArray()))
        // Sin [PdfLock.passwordFor], el ordenador mira si el archivo tiene diccionario de cifrado.
        FileIo.fake["/tmp/cifrado-ficticio.pdf"] = "%PDF-1.7 /Encrypt".encodeToByteArray()
        assertTrue(PdfLock.isLocked("/tmp/cifrado-ficticio.pdf"))
        assertFalse(PdfLock.isLocked("/tmp/cifrado-ficticio.jpg"))
    }

    private fun docGuardado(store: Store, name: String, ocr: String = "", state: String = OcrState.PENDING): String =
        store.addDoc(DocItem(id = "", title = name, fileName = name, path = "${Docs.DIR}/abc-$name", mime = Docs.mime(name), ocr = ocr, ocrState = state))

    @Test fun abrirPdfConContrasenaSoloLaRecuerdaSiSePide() {
        val store = Store()
        val id = docGuardado(store, "nomina-protegida.pdf")
        PdfLock.passwordFor = { p -> if (p.endsWith("nomina-protegida.pdf")) "PRUEBA-1234" else null }
        Ocr.answer = { Ficticios.nomina }
        var result: Pair<Boolean, String?>? = null
        PdfPasswords.read(store, id, "otra", rememberIt = true) { ok, m -> result = ok to m }
        assertEquals(false to PdfPasswords.WRONG, result)
        assertNull(PdfPasswords.remembered())
        // La letra en minúscula también vale (se prueba en mayúsculas), y por defecto no se guarda en el Llavero.
        PdfPasswords.read(store, id, "prueba-1234", rememberIt = false) { ok, m -> result = ok to m }
        assertEquals(true to null, result)
        assertNull(PdfPasswords.remembered())
        Ocr.gap = { com.allthis.ios.data.OcrGap(3, listOf(2)) }; PdfPasswords.read(store, id, "prueba-1234", rememberIt = false) { _, _ -> }; Ocr.gap = null
        assertEquals("No se ha podido leer la página 2.", com.allthis.ios.ui.missingPages(store, id))
        assertEquals(OcrState.DONE, store.data.value.docs.single().ocrState)
        assertTrue(store.data.value.docs.single().ocr.contains("LÍQUIDO TOTAL A PERCIBIR"))
        // Con «Recordar en el Llavero»: se guarda la que valió y la próxima vez se abre sola.
        PdfPasswords.read(store, id, "prueba-1234", rememberIt = true) { ok, _ -> result = ok to null }
        assertEquals("PRUEBA-1234", PdfPasswords.remembered())
        val otro = docGuardado(store, "nomina-protegida-2.pdf")
        PdfLock.passwordFor = { p -> if (p.endsWith(".pdf")) "PRUEBA-1234" else null }
        var read: Triple<String?, String, String?>? = null
        readDocText(store, otro) { d, t, p -> read = Triple(d, t, p) }
        assertEquals(otro, read!!.first); assertNull(read!!.third); assertTrue(read!!.second.contains("TOTAL DEVENGADO"))
        // Olvidarla: el siguiente pide la contraseña.
        assertNull(PdfPasswords.forget())
        val tercero = docGuardado(store, "nomina-protegida-3.pdf")
        readDocText(store, tercero) { d, t, p -> read = Triple(d, t, p) }
        assertEquals(PdfPasswords.LOCKED, read!!.third); assertEquals("", read!!.second)
    }

    private fun scrollTo(tag: String) {
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag))
    }

    private fun text(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""

    private fun editText(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text ?: ""

    @Test fun nominaEnPdfConContrasenaPideLaClaveYLuegoSeRevisa() {
        val path = "/tmp/nomina-protegida.pdf"
        FileIo.picked = listOf(path); FileIo.fake[path] = "%PDF-1.7 ficticio /Encrypt".encodeToByteArray()
        PdfLock.passwordFor = { p -> if (p.endsWith("nomina-protegida.pdf")) "PRUEBA-1234" else null }
        Ocr.answer = { Ficticios.nomina }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Payslip) }
        rule.onNodeWithTag("nomina-archivo").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("nomina-clave").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(store.data.value.records.isEmpty())
        rule.onNodeWithTag("nomina-clave").performTextInput("mala")
        rule.onNodeWithTag("nomina-abrir").performScrollTo().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("no es correcta", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("nomina-clave").performTextReplacement("prueba-1234")
        rule.onNodeWithTag("nomina-abrir").performScrollTo().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("nomina-titulo").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Julio 2027", editText("nomina-titulo"))
        // Revisión: nada guardado todavía, y la contraseña no se ha recordado (venía apagado).
        assertTrue(store.data.value.records.isEmpty())
        assertNull(PdfPasswords.remembered())
        rule.onNodeWithTag("nomina-guardar").performClick()
        rule.waitForIdle()
        assertEquals(140_438L, store.data.value.records.single { it.kind == "payslip" }.amountCents)
    }

    // ───────────── «Leer como nómina» ─────────────

    @Test fun leerComoNominaDesdeLaFichaDelDocumento() {
        val store = Store()
        val id = docGuardado(store, "nomina-marzo.pdf", FicticiosDiezT.nominaDesglosada, OcrState.DONE)
        store.setDocOcr(id, FicticiosDiezT.nominaDesglosada, OcrState.DONE, "No se ha podido leer la página 2.")
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        scrollTo("documento-leer-nomina")
        rule.onNodeWithTag("documento-leer-nomina").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("nomina-titulo").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithText("No se ha podido leer la página 2.", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals("Marzo 2027", editText("nomina-titulo"))
        assertTrue(editText("nomina-irpf").startsWith("192,50"))
        assertTrue(editText("nomina-ss").startsWith("122,34"))
        assertTrue(store.data.value.records.isEmpty())
        rule.onNodeWithTag("nomina-guardar").performClick()
        rule.waitForIdle()
        assertEquals(id, store.data.value.records.single().extra["doc"])
    }

    @Test fun leerComoNominaDesdeRecibido() {
        val src = File(dir.parentFile, dir.name + "-fuera/nomina-correo.pdf").apply { parentFile.mkdirs(); writeBytes("%PDF-1.4 nomina ficticia".toByteArray()) }
        var item: Incoming? = null
        assertTrue(SharedIntake.receive(src.toURI().toString()) { item = it })
        Ocr.answer = { Ficticios.nomina }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Incoming(item!!)) }
        rule.onNodeWithTag("recibido-nomina").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("nomina-titulo").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Julio 2027", editText("nomina-titulo"))
        // El PDF ya está en Documentos; la nómina, todavía no.
        assertEquals(1, store.data.value.docs.size)
        assertTrue(store.data.value.records.isEmpty())
        // El original sigue donde estaba.
        assertTrue(src.exists())
    }

    // ───────────── Lector del 10-T ─────────────

    @Test fun lectorDiezTModeloComun() {
        val c = Cert10TParser.parse(FicticiosDiezT.aeat)
        assertEquals(2026, c.year)
        assertEquals("SERVICIOS FICTICIOS DEL NORTE, S.L.", c.company)
        // El NIF de la empresa, no el de la persona.
        assertEquals("B22222222", c.payerNif)
        assertEquals("Común", c.territory)
        assertEquals(2_400_000L, c.grossCents); assertEquals(336_000L, c.withholdingCents)
        assertEquals(60_000L, c.inKindCents); assertEquals(8_400L, c.inKindPrepaidCents)
        assertEquals(100_000L, c.sickPayCents); assertEquals(14_000L, c.sickWithholdingCents)
        assertEquals(158_750L, c.socialSecurityCents); assertEquals(0L, c.reductionsCents)
        assertEquals(30_000L, c.arrearsCents); assertEquals(0L, c.pensionCents)
        assertEquals(25_000L, c.dietsCents); assertEquals(0L, c.exemptCents)
        assertTrue(Cert10TParser.looksLikeCertificate(FicticiosDiezT.aeat))
    }

    @Test fun lectorDiezTForalEnOtroOrden() {
        val c = Cert10TParser.parse(FicticiosDiezT.gipuzkoa)
        assertEquals(2026, c.year); assertEquals("Gipuzkoa", c.territory)
        assertEquals("COOPERATIVA INVENTADA S.COOP.", c.company); assertEquals("F33333333", c.payerNif)
        assertEquals(3_050_000L, c.grossCents); assertEquals(518_500L, c.withholdingCents)
        assertEquals(120_000L, c.inKindCents); assertEquals(22_800L, c.inKindPrepaidCents)
        assertEquals(0L, c.reductionsCents); assertEquals(193_675L, c.socialSecurityCents)
        assertEquals(100_000L, c.pensionCents); assertEquals(34_000L, c.dietsCents)
        // Lo que no aparece queda vacío.
        assertNull(c.sickPayCents); assertNull(c.arrearsCents); assertNull(c.exemptCents)
        val bizkaia = Cert10TParser.parse("Bizkaiko Foru Aldundia\nModelo 10-T\nEjercicio 2026\nRendimientos íntegros 18.000,00\nRetenciones 2.340,00")
        assertEquals("Bizkaia", bizkaia.territory); assertEquals(1_800_000L, bizkaia.grossCents); assertEquals(234_000L, bizkaia.withholdingCents)
        // Un texto que no es un 10-T: nada inventado.
        val nada = Cert10TParser.parse("Lista de la compra\nleche\npan")
        assertFalse(nada.foundAnything); assertFalse(Cert10TParser.looksLikeCertificate("Lista de la compra"))
        assertEquals("", Cert10TParser.territory("Preparaba la cena"))
    }

    // ───────────── Cuadre ─────────────

    private fun nomina(id: String, year: Int, month: Int, gross: Long, irpf: Long?, ss: Long?, nif: String = "B22222222", extraPay: Boolean = false, company: String = "") =
        Rec(id, "payslip", "${PayslipParser.monthName(month)} $year", amountCents = gross - (irpf ?: 0) - (ss ?: 0), target = gross / 100.0,
            date = "$year-${month.toString().padStart(2, '0')}-01", extra = buildMap {
                put("gross", gross.toString()); irpf?.let { put("irpf", it.toString()) }; ss?.let { put("ss", it.toString()) }
                if (nif.isNotBlank()) put("nif", nif); if (company.isNotBlank()) put("company", company); if (extraPay) put("extraPay", "1")
            })

    private val doce = (1..12).map { nomina("n$it", 2026, it, 200_000, 28_000, 12_700) }
    private val cert = Cert10T(year = 2026, company = "Servicios Ficticios del Norte SL", payerNif = "B22222222",
        grossCents = 2_400_000, withholdingCents = 336_000, socialSecurityCents = 152_400)

    @Test fun cuadraSoloSiTodoCoincideConUnEuroComoMucho() {
        val b = Cert10TBalancer.balance(cert, doce)
        assertTrue(b.ok); assertEquals(12, b.payslips.size); assertTrue(b.monthsMissing.isEmpty())
        assertTrue(b.lines.all { it.state == BalanceState.Ok && it.diffCents == 0L })
        assertTrue(Cert10TBalancer.balance(cert.copy(grossCents = 2_400_100), doce).ok)
        val off = Cert10TBalancer.balance(cert.copy(grossCents = 2_400_101), doce)
        assertFalse(off.ok); assertEquals(BalanceState.Different, off.lines[0].state); assertEquals(101L, off.lines[0].diffCents)
        // Una nómina sin Seguridad Social: no se da por bueno aunque la suma coincidiera.
        val sinSs = doce.map { if (it.id == "n5") nomina("n5", 2026, 5, 200_000, 28_000, null) else it }
        val inc = Cert10TBalancer.balance(cert.copy(socialSecurityCents = 139_700), sinSs)
        assertFalse(inc.ok); assertEquals(BalanceState.Incomplete, inc.lines[2].state); assertEquals(1, inc.lines[2].missing)
        // Sin nóminas ni datos del certificado: nunca «cuadra».
        assertFalse(Cert10TBalancer.balance(cert, emptyList()).ok)
        assertFalse(Cert10TBalancer.balance(cert.copy(socialSecurityCents = null), doce).ok)
        // Otra empresa (otro NIF) no cuenta.
        assertEquals(0, Cert10TBalancer.balance(cert, doce.map { it.copy(extra = it.extra + ("nif" to "B99999999")) }).payslips.size)
    }

    @Test fun cuadreConBajaYEspecieSumaLoQueToca() {
        val conBaja = cert.copy(grossCents = 2_300_000, sickPayCents = 100_000, withholdingCents = 322_000, sickWithholdingCents = 14_000)
        val b = Cert10TBalancer.balance(conBaja, doce)
        assertTrue(b.ok)
        assertTrue(b.causes.none { it.likely })
        // Especie que coincide con la diferencia: sale como lo más probable.
        val especie = Cert10TBalancer.balance(cert.copy(grossCents = 2_340_000, inKindCents = 60_000), doce)
        assertFalse(especie.ok)
        assertTrue(especie.causes.first().likely); assertTrue(especie.causes.first().text.contains("especie"))
    }

    @Test fun causasFaltaUnaNominaYDiciembreCobradaEnEnero() {
        val sinMarzo = doce.filterNot { it.id == "n3" }
        val b = Cert10TBalancer.balance(cert, sinMarzo)
        assertFalse(b.ok); assertEquals(listOf(3), b.monthsMissing); assertEquals(200_000L, b.lines[0].diffCents)
        assertTrue(b.causes.any { it.likely && it.text.contains("marzo") })
        // La de diciembre de 2025 (pagada en enero) coincide con la diferencia.
        val conDic = doce.filterNot { it.id == "n12" } + nomina("d25", 2025, 12, 200_000, 28_000, 12_700)
        val d = Cert10TBalancer.balance(cert, conDic)
        assertTrue(d.causes.any { it.likely && it.text.contains("Diciembre 2025") })
        // Nóminas sin empresa: no se suman salvo que la persona lo pida.
        val sinEmpresa = doce.map { if (it.id == "n1") it.copy(extra = it.extra - "nif") else it }
        val u = Cert10TBalancer.balance(cert, sinEmpresa)
        assertEquals(1, u.unassigned); assertEquals(11, u.payslips.size); assertFalse(u.ok)
        assertTrue(Cert10TBalancer.balance(cert, sinEmpresa, includeUnassigned = true).ok)
        // Por nombre, sin NIF en la nómina: «Servicios Ficticios del Norte, S.L.» es la misma empresa.
        val porNombre = doce.map { it.copy(extra = it.extra - "nif" + ("company" to "SERVICIOS FICTICIOS DEL NORTE, S.L.")) }
        assertTrue(Cert10TBalancer.balance(cert, porNombre).ok)
    }

    // ───────────── Guardar ─────────────

    @Test fun guardarDiezTConElPdfEnNominas() {
        val store = Store()
        val docId = docGuardado(store, "10t-2026.pdf", FicticiosDiezT.aeat, OcrState.DONE)
        val c = Cert10TParser.parse(FicticiosDiezT.aeat)
        val id = store.saveCert10T(c, docId)
        val r = store.data.value.records.single()
        assertEquals(Cert10TLogic.KIND, r.kind); assertEquals("10-T 2026 · SERVICIOS FICTICIOS DEL NORTE, S.L.", r.title)
        assertEquals("2026", r.extra["year"]); assertEquals("B22222222", r.extra["nif"]); assertEquals(docId, r.extra["doc"])
        assertEquals(c, Cert10TLogic.fromRec(r))
        val doc = store.data.value.docs.single()
        assertEquals("Nóminas", doc.category); assertTrue("10-T" in doc.tags)
        // Corregir: el mismo registro (no se crea otro ni se pierde el PDF enlazado).
        assertEquals(id, store.saveCert10T(c.copy(grossCents = 2_400_050), null, id))
        val again = store.data.value.records.single()
        assertEquals("2400050", again.extra["gross"]); assertEquals(docId, again.extra["doc"])
        // Otro del mismo año y empresa: se avisa antes de guardar.
        assertNotNull(Cert10TLogic.sameYearCompany(store.data.value.records, c, null))
        assertNull(Cert10TLogic.sameYearCompany(store.data.value.records, c, id))
        // Es un tipo de Trabajo: si se protege «Turnos, horas y nóminas», también se protege.
        assertTrue(RecordSpecs.byNode["work.main"]!!.kinds.any { it.kind == Cert10TLogic.KIND })
    }

    @Test fun diezTAManoYCuadreEnPantalla() {
        val store = Store()
        doce.forEach { store.saveRec(it.copy(id = "")) }
        rule.setContent { AllThisIosApp(store, Screen.Cert10T) }
        rule.onNodeWithTag("diez-t-mano").performClick()
        rule.onNodeWithTag("diez-t-guardar").assertIsDisplayed()
        rule.onNodeWithTag("diez-t-anio").performScrollTo().performTextInput("2026")
        rule.onNodeWithTag("diez-t-nif").performScrollTo().performTextInput("B22222222")
        rule.onNodeWithTag("diez-t-gross").performScrollTo().performTextInput("24.000")
        rule.onNodeWithTag("diez-t-withholding").performScrollTo().performTextInput("3.360")
        rule.onNodeWithTag("diez-t-ss").performScrollTo().performTextInput("1.524")
        assertTrue(store.data.value.records.none { it.kind == Cert10TLogic.KIND })
        rule.onNodeWithTag("diez-t-guardar").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("diez-t-resultado").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(text("diez-t-resultado").startsWith("Cuadra"))
        assertEquals(1, store.data.value.records.count { it.kind == Cert10TLogic.KIND })
    }

    @Test fun leerComoDiezTDesdeDocumentosYRevisar() {
        val store = Store()
        val id = docGuardado(store, "certificado.pdf", FicticiosDiezT.gipuzkoa, OcrState.DONE)
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        scrollTo("documento-leer-10t")
        rule.onNodeWithTag("documento-leer-10t").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("diez-t-anio").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("2026", editText("diez-t-anio"))
        assertEquals("F33333333", editText("diez-t-nif"))
        assertTrue(editText("diez-t-gross").startsWith("30.500,00"))
        assertTrue(store.data.value.records.isEmpty())
        rule.onNodeWithTag("diez-t-guardar").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("diez-t-resultado").fetchSemanticsNodes().isNotEmpty() }
        // Sin nóminas de esa empresa: no se da por bueno.
        assertTrue(text("diez-t-resultado").startsWith("No se puede dar por bueno"))
        assertEquals("Nóminas", store.data.value.docs.single().category)
    }

    // ───────────── Revisión del 11-dic: casos que el lector leía mal ─────────────

    @Test fun importesSinCentimosConSignoYEspacioDuro() {
        // Sin céntimos: 24.000 € y 1.600 €, no 24,00 € ni 1,60 €.
        val c = Cert10TParser.parse("Ejercicio 2026\nImporte íntegro satisfecho 24.000\nRetenciones practicadas 3.360,00")
        assertEquals(2_400_000L, c.grossCents); assertEquals(336_000L, c.withholdingCents)
        assertEquals(160_000L, PayslipParser.parse("SALARIO BASE 1.600\nLÍQUIDO A PERCIBIR 1.400,00").baseCents)
        // Miles con espacio duro.
        assertEquals(2_400_000L, Cert10TParser.parse("Importe íntegro 24 000,00").grossCents)
        assertEquals(2_400_000L, Cert10TParser.parse("Importe íntegro 24 000,00").grossCents)
        // Un negativo nunca se guarda en el 10-T (antes salía en positivo).
        assertNull(Cert10TParser.parse("Reducciones -150,00").reductionsCents)
        assertNull(Cert10TParser.parse("Reducciones 150,00-").reductionsCents)
        assertNull(Cert10TParser.parse("Reducciones (150,00)").reductionsCents)
        // En la nómina, la regularización negativa se resta del IRPF del mes.
        val reg = PayslipParser.parse("CONTINGENCIAS COMUNES 4,70% 84,60\nIRPF 11,00% 192,50\nREGULARIZACIÓN IRPF -150,00\nLÍQUIDO A PERCIBIR 1.000,00")
        assertEquals(4_250L, reg.irpfCents)
        // Un espacio normal no separa miles: «22 100,00» son 100 €.
        assertEquals(10_000L, PayslipParser.parse("PLUS TRANSPORTE 22 100,00").complementsCents)
    }

    @Test fun diezTRetencionesEIngresosACuentaYTipo() {
        val c = Cert10TParser.parse("Importe íntegro satisfecho 24.000,00 Retenciones e ingresos a cuenta 3.360,00")
        assertEquals(2_400_000L, c.grossCents); assertEquals(336_000L, c.withholdingCents); assertNull(c.inKindPrepaidCents)
        val t = Cert10TParser.parse("Importe íntegro satisfecho   Retenciones e ingresos a cuenta\n24.000,00   3.360,00")
        assertEquals(2_400_000L, t.grossCents); assertEquals(336_000L, t.withholdingCents)
        // Un tipo sin «%» no es un importe.
        assertNull(Cert10TParser.parse("Tipo de retención 14,00").withholdingCents)
        assertEquals(336_000L, Cert10TParser.parse("Retenciones 3.360,00 Tipo de retención 14,00").withholdingCents)
        assertEquals(19_250L, PayslipParser.parse("% IRPF 11,00\nCONTINGENCIAS COMUNES 4,70% 84,60\nIRPF 192,50").irpfCents)
        assertEquals(19_250L, PayslipParser.parse("Tipo IRPF 11,00\nCONTINGENCIAS COMUNES 4,70% 84,60\nIRPF 192,50").irpfCents)
    }

    @Test fun diezTTablasConRotulosRepetidosYBloques() {
        assertEquals(158_750L, Cert10TParser.parse("Gastos fiscalmente deducibles (cotizaciones a la Seguridad Social)\n1.587,50").socialSecurityCents)
        assertEquals(193_675L, Cert10TParser.parse("Cotizaciones a la Seguridad Social (gastos deducibles)\n1.936,75").socialSecurityCents)
        val g = Cert10TParser.parse("Retribuciones dinerarias: Íntegro   Retención\n30.500,00   5.185,00")
        assertEquals(3_050_000L, g.grossCents); assertEquals(518_500L, g.withholdingCents)
        val a = Cert10TParser.parse("Atrasos (importe íntegro)   Retenciones\n300,00   42,00")
        assertEquals(30_000L, a.arrearsCents); assertNull(a.grossCents); assertNull(a.withholdingCents)
        // Etiquetas en un bloque y los importes en otro (PDFKit u OCR de un formulario): en orden, solo si hay tantos como etiquetas.
        val b = Cert10TParser.parse("Importe íntegro satisfecho\nRetenciones practicadas\n24.000,00\n3.360,00")
        assertEquals(2_400_000L, b.grossCents); assertEquals(336_000L, b.withholdingCents)
        val faltan = Cert10TParser.parse("Importe íntegro satisfecho\nRetenciones practicadas\n24.000,00")
        assertNull(faltan.grossCents); assertNull(faltan.withholdingCents)
        // Rótulo partido en dos líneas.
        assertEquals(158_750L, Cert10TParser.parse("Gastos fiscalmente\ndeducibles 1.587,50").socialSecurityCents)
        // Año escrito de otra forma.
        assertEquals(2026, Cert10TParser.parse("Certificado correspondiente al ejercicio de 2026").year)
    }

    @Test fun nominaBloquesAbreviaturasYClavesDelIrpf() {
        assertEquals(8460L + 2790 + 180, PayslipParser.parse("CONTINGENCIAS COMUNES\nDESEMPLEO\nFORMACIÓN PROFESIONAL\n84,60\n27,90\n1,80").socialSecurityCents)
        // Un rótulo sin importe seguido de una línea con palabras no toma el importe de esa línea.
        assertNull(PayslipParser.parse("RETENCIONES Y APORTACIONES\nCONTINGENCIAS COMUNES 4,70% 84,60").irpfCents)
        // Abreviaturas de programas de nóminas.
        assertEquals(8460L + 2790 + 180, PayslipParser.parse("CONT.COMUNES 4,70% 84,60\nDESEMPLEO 1,55% 27,90\nFORM.PROFESIONAL 0,10% 1,80").socialSecurityCents)
        assertEquals(8460L + 180, PayslipParser.parse("COTIZACION CONT.COMU 4,70% 84,60\nCOTIZACION FORMACION 0,10% 1,80").socialSecurityCents)
        // «base» detrás del concepto no lo descarta; sin contingencias comunes no hay suma (sería parcial).
        assertEquals(8460L + 2790, PayslipParser.parse("Contingencias comunes (base 1.800,00) 4,70% 84,60\nDesempleo 1,55% 27,90").socialSecurityCents)
        assertNull(PayslipParser.parse("DESEMPLEO 1,55% 27,90\nMEI 0,13% 2,34").socialSecurityCents)
        // Un «plus de formación» es un devengo, no la cotización de formación profesional.
        assertEquals(8460L, PayslipParser.parse("PLUS FORMACIÓN 50,00\nCONTINGENCIAS COMUNES 4,70% 84,60").socialSecurityCents)
        // Horas extra con recargo: es lo cobrado, no la cotización.
        val h = PayslipParser.parse("HORAS EXTRA (RECARGO 75%) 150,00\nCONTINGENCIAS COMUNES 4,70% 84,60")
        assertEquals(15_000L, h.overtimeCents); assertEquals(8460L, h.socialSecurityCents)
        // El cuadro de la empresa también se corta con «Aportaciones de la empresa».
        assertEquals(8460L, PayslipParser.parse("CONTINGENCIAS COMUNES 4,70% 84,60\nAPORTACIONES DE LA EMPRESA\nHORAS EXTRA FUERZA MAYOR 12,00% 18,00").socialSecurityCents)
        // El «código de cuenta de cotización» de la cabecera no corta nada.
        assertEquals(8460L, PayslipParser.parse("EMPRESA: X SL  CÓDIGO CUENTA COTIZACIÓN 48/1234567/89\nCONTINGENCIAS COMUNES 4,70% 84,60").socialSecurityCents)
        // Modelo oficial: «Impuesto sobre la renta» sin decir IRPF; una retención judicial no es el IRPF.
        assertEquals(19_250L, PayslipParser.parse("2. Impuesto sobre la renta de las personas físicas 11,00% 192,50").irpfCents)
        assertEquals(19_250L, PayslipParser.parse("Retención judicial 100,00\nIRPF 11,00% 192,50").irpfCents)
        assertEquals(15_000L, PayslipParser.parse("Retención judicial 100,00\nRetenciones 150,00").irpfCents)
    }

    @Test fun diezTApartadosDeBajaYAtrasosSeCierran() {
        val c = Cert10TParser.parse("Rendimientos derivados de incapacidad laboral\nImporte íntegro 1.000,00\nRetenciones 140,00\n" +
            "Rendimientos del trabajo\nImporte íntegro 24.000,00\nRetenciones 3.360,00")
        assertEquals(100_000L, c.sickPayCents); assertEquals(14_000L, c.sickWithholdingCents)
        assertEquals(2_400_000L, c.grossCents); assertEquals(336_000L, c.withholdingCents)
        val inc = Cert10TParser.parse("Importe íntegro (incluidos atrasos) 24.000,00\nRetenciones 3.360,00")
        assertEquals(2_400_000L, inc.grossCents); assertEquals(336_000L, inc.withholdingCents); assertNull(inc.arrearsCents)
        val esp = Cert10TParser.parse("Atrasos\nImporte íntegro 300,00\nEn especie\nValoración 600,00")
        assertEquals(30_000L, esp.arrearsCents); assertEquals(60_000L, esp.inKindCents)
    }

    @Test fun diezTEmpresaNifYTerritorio() {
        val dos = Cert10TParser.parse("Perceptor   Retenedor\nNombre: PERSONA FICTICIA   Razón social: EMPRESA INVENTADA S.L.\nNIF: 00000000T   NIF: B44444444")
        assertEquals("EMPRESA INVENTADA S.L.", dos.company); assertEquals("B44444444", dos.payerNif)
        // El NIF de una Administración en la cabecera no es el del pagador.
        val adm = Cert10TParser.parse("AGENCIA ESTATAL DE ADMINISTRACIÓN TRIBUTARIA Q2826000H\nDatos del retenedor\nNIF: B22222222\nRazón social: EMPRESA FICTICIA S.L.")
        assertEquals("B22222222", adm.payerNif); assertEquals("Común", adm.territory)
        // Domicilio en Bizkaia con el modelo de la Agencia Tributaria: territorio común.
        assertEquals("Común", Cert10TParser.territory("Agencia Tributaria\nDomicilio: Bilbao (Bizkaia)"))
    }

    @Test fun cuadreNoMezclaEmpresas() {
        val n = nomina("n1", 2026, 1, 200_000, 28_000, 12_700)
        // Un certificado sin empresa ni NIF ya no suma las nóminas de todas las empresas: quedan «sin asignar».
        assertNull(Cert10TBalancer.sameCompany(Cert10T(year = 2026), n))
        assertEquals(0, Cert10TBalancer.balance(Cert10T(year = 2026, grossCents = 200_000), listOf(n)).payslips.size)
        // Por palabras: «NORTE SL» no es «TRANSPORTES NORTE SUR SL», ni «ALTA» es «ALTAMIRA».
        val sinNif = { company: String -> n.copy(extra = n.extra - "nif" + ("company" to company)) }
        assertEquals(false, Cert10TBalancer.sameCompany(Cert10T(year = 2026, company = "NORTE SL"), sinNif("TRANSPORTES NORTE SUR SL")))
        assertEquals(false, Cert10TBalancer.sameCompany(Cert10T(year = 2026, company = "ALTA SL"), sinNif("ALTAMIRA SL")))
        assertEquals(true, Cert10TBalancer.sameCompany(Cert10T(year = 2026, company = "Servicios Ficticios del Norte, S.L."), sinNif("SERVICIOS FICTICIOS NORTE SL")))
        assertEquals(true, Cert10TBalancer.sameCompany(Cert10T(year = 2026, company = "Talleres Inventados"), sinNif("TALLERES INVENTADOS DEL SUR S.L.")))
    }

    // ───────────── Revisión del 11-dic: contraseñas, nota y pantallas ─────────────

    @Test fun contrasenaVaciaNoPisaLaGuardadaYNoSeBorraElTexto() {
        val store = Store()
        assertNull(PdfPasswords.remember("CLAVE-BUENA"))
        assertTrue(PdfPasswords.hasRemembered())
        // El PDF resulta no estar bloqueado: se «abre» con la contraseña vacía, que nunca se guarda.
        val id = docGuardado(store, "sin-clave.pdf")
        Ocr.answer = { Ficticios.nomina }
        var r: Pair<Boolean, String?>? = null
        PdfPasswords.read(store, id, "otra", rememberIt = true) { ok, m -> r = ok to m }
        assertEquals(true to null, r)
        assertEquals("CLAVE-BUENA", PdfPasswords.remembered())
        // Volver a leer un PDF con contraseña sin texto nuevo: se conserva el que había.
        val conTexto = docGuardado(store, "con-texto.pdf", "TEXTO ANTERIOR DE PRUEBA", OcrState.DONE)
        PdfLock.passwordFor = { p -> if (p.endsWith("con-texto.pdf")) "CLAVE" else null }
        Ocr.answer = { "" }
        PdfPasswords.read(store, conTexto, "CLAVE", rememberIt = false) { ok, m -> r = ok to m }
        assertTrue(r!!.first); assertTrue(r!!.second!!.contains("se conserva"))
        assertEquals("TEXTO ANTERIOR DE PRUEBA", store.data.value.docs.single { it.id == conTexto }.ocr)
        assertNull(PdfPasswords.forget()); assertFalse(PdfPasswords.hasRemembered())
    }

    @Test fun contrasenaGuardadaQueNoSirveOAbreSinTexto() {
        val store = Store()
        val id = docGuardado(store, "protegido.pdf")
        PdfLock.passwordFor = { p -> if (p.endsWith("protegido.pdf")) "CLAVE" else null }
        Ocr.answer = { Ficticios.nomina }
        var read: Triple<String?, String, String?>? = null
        // Sin contraseña guardada: se pide, sin decir que la guardada no sirve.
        readDocText(store, id) { d, t, p -> read = Triple(d, t, p) }
        assertTrue(PdfPasswords.isLockedProblem(read!!.third)); assertFalse(PdfPasswords.triedSaved(read!!.third))
        // Con otra guardada: se probó y no sirvió.
        PdfPasswords.remember("OTRA")
        readDocText(store, id) { d, t, p -> read = Triple(d, t, p) }
        assertTrue(PdfPasswords.isLockedProblem(read!!.third)); assertTrue(PdfPasswords.triedSaved(read!!.third))
        // La buena, pero el PDF no tiene texto: se dice eso y no se vuelve a pedir la contraseña.
        PdfPasswords.remember("CLAVE")
        Ocr.answer = { "" }
        readDocText(store, id) { d, t, p -> read = Triple(d, t, p) }
        assertFalse(PdfPasswords.isLockedProblem(read!!.third)); assertTrue(read!!.third!!.contains("no tiene texto"))
    }

    @Test fun laNotaDelCertificadoNoSePierde() {
        val store = Store()
        val c = Cert10TParser.parse(FicticiosDiezT.aeat)
        val id = store.saveCert10T(c, null, note = "Pedir el duplicado a la gestoría")
        assertEquals("Pedir el duplicado a la gestoría", store.data.value.records.single().note)
        // Corregir un importe sin tocar la nota: se conserva (antes se sustituía por la lista de importes).
        store.saveCert10T(c.copy(grossCents = 2_400_050), null, id)
        assertEquals("Pedir el duplicado a la gestoría", store.data.value.records.single().note)
    }

    @Test fun elEditorGenericoDeUnDiezTAbreSuPantalla() {
        val store = Store()
        doce.forEach { store.saveRec(it.copy(id = "")) }
        val id = store.saveCert10T(cert, null)
        val screen = androidx.compose.runtime.mutableStateOf<Screen>(Screen.RecordEdit(Cert10TLogic.KIND, id))
        rule.setContent { androidx.compose.runtime.key(screen.value) { AllThisIosApp(store, screen.value) } }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("diez-t-resultado").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(text("diez-t-resultado").startsWith("Cuadra"))
        // «Añadir certificado 10-T» lleva al lector, no a un formulario sin año ni importes.
        screen.value = Screen.RecordEdit(Cert10TLogic.KIND, null)
        rule.waitUntil(5000) { rule.onAllNodesWithTag("diez-t-mano").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun leerComoMientrasSeLeeEsperaALaLectura() {
        val store = Store()
        val id = docGuardado(store, "certificado-lento.pdf")
        Ocr.answer = { FicticiosDiezT.aeat }
        Ocr.hold = true
        try {
            Docs.runOcr(store, id)
            SharedHandoff.putCertDoc(id)
            rule.setContent { AllThisIosApp(store, Screen.Cert10T) }
            rule.waitForIdle()
            assertTrue(rule.onAllNodesWithTag("diez-t-anio").fetchSemanticsNodes().isEmpty())
            Ocr.hold = false; Ocr.release()
            rule.waitUntil(5000) { rule.onAllNodesWithTag("diez-t-anio").fetchSemanticsNodes().isNotEmpty() }
            assertEquals("2026", editText("diez-t-anio"))
            assertTrue(editText("diez-t-gross").startsWith("24.000,00"))
        } finally { Ocr.hold = false; Ocr.release() }
    }

    @Test fun laFichaPruebaLaContrasenaGuardada() {
        val store = Store()
        val id = docGuardado(store, "nomina-ficha.pdf")
        PdfLock.passwordFor = { p -> if (p.endsWith("nomina-ficha.pdf")) "CLAVE" else null }
        PdfPasswords.remember("CLAVE")
        Ocr.answer = { Ficticios.nomina }
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        scrollTo("leer-texto")
        rule.onNodeWithTag("leer-texto").performClick()
        rule.waitUntil(5000) { store.data.value.docs.single().ocr.isNotBlank() }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("documento-clave").fetchSemanticsNodes().isEmpty())
        assertEquals(OcrState.DONE, store.data.value.docs.single().ocrState)
    }
}
