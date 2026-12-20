package com.allthis.ios.data

// Prototipo de recarga de la tarjeta BAT (20-dic, encargo de Bruno). NO recarga, NO cobra y NO lee el saldo: no hay API ni SDK del
// operador. Son dos cosas separadas:
//  1. Diagnóstico NFC de verdad ([CardNfc]): si este iPhone y esta firma dejan leer tarjetas y, si dejan, de qué tipo estándar es la
//     que se acerca. No se conecta a ella, no manda órdenes y no mira su identificador.
//  2. Una demostración de las pantallas ([BatDemo]), siempre con isDemo. No recibe el [Store]: no puede llegar a Finanzas ni guardarse.
// El día que haya acceso autorizado, el cobro y la acreditación irán solo por la API del operador, nunca por este archivo.

/** Lo que se sabe de este iPhone y de esta instalación antes de intentar leer nada. */
data class NfcEnv(
    /** `NFCReaderSession.readingAvailable`: el iPhone puede leer etiquetas. */
    val hardware: Boolean,
    /** La app que se ejecuta declara `NFCReaderUsageDescription`; sin ella iOS no deja abrir el lector. */
    val declared: Boolean,
    /** El perfil de la firma permite leer tarjetas (formato TAG). Null si no se ha podido leer el perfil. */
    val signature: Boolean?,
    val liveContainer: Boolean = false,
)

/** Tipo estándar de tarjeta, tal como lo da Core NFC. No dice si es una BAT. */
enum class CardKind(val label: String) {
    MIFARE_DESFIRE("MIFARE DESFire"), MIFARE_PLUS("MIFARE Plus"), MIFARE_ULTRALIGHT("MIFARE Ultralight"), MIFARE_OTHER("compatible con MIFARE o ISO 14443"),
    ISO7816("ISO 7816"), ISO15693("ISO 15693"), FELICA("FeliCa"), UNKNOWN("sin identificar"),
}

/** Cómo acaba un intento de detectar la tarjeta. */
sealed interface NfcOutcome {
    data class Detected(val kind: CardKind) : NfcOutcome
    data object Cancelled : NfcOutcome
    data object Timeout : NfcOutcome
    data object Removed : NfcOutcome
    data object Denied : NfcOutcome
    data object SignatureBlocked : NfcOutcome
    data object Unsupported : NfcOutcome
    data object RadioOff : NfcOutcome
    data object Busy : NfcOutcome
    data object Failed : NfcOutcome
}

object BatNfc {
    const val USAGE_KEY = "NFCReaderUsageDescription"
    private const val ENTITLEMENT = "com.apple.developer.nfc.readersession.formats"

    /**
     * Si el perfil de firma (`embedded.mobileprovision`, en texto) permite leer tarjetas. Solo se busca esa clave: el perfil trae datos
     * de la cuenta que ni se guardan ni se enseñan. Null si el texto no es un perfil.
     */
    fun profileAllows(profile: String?): Boolean? {
        val plist = profile?.substringAfter("<plist", "")?.substringBefore("</plist>", "").orEmpty()
        if ("<key>Entitlements</key>" !in plist) return null
        val value = plist.substringAfter("<key>Entitlements</key>").substringAfter("<key>$ENTITLEMENT</key>", "").trimStart()
        return value.startsWith("<array>") && "<string>TAG</string>" in value.substringBefore("</array>", "")
    }

    /** Solo se abre el lector si las tres cosas constan. */
    fun canScan(e: NfcEnv): Boolean = e.hardware && e.declared && e.signature == true

    /** Por qué no se puede leer (lo primero que lo impide), o null si se puede. */
    fun blocked(e: NfcEnv): String? {
        val who = if (e.liveContainer) "LiveContainer, que es quien da los permisos a AllThis," else "Esta instalación de AllThis"
        return when {
            !e.hardware -> "Este dispositivo no puede leer tarjetas NFC."
            e.signature == null -> "No se ha podido comprobar si la firma permite leer tarjetas. No se abre el lector."
            !e.signature -> "$who no tiene el permiso de Apple para leer tarjetas NFC. Apple solo lo da a cuentas de desarrollador de pago; con una cuenta gratuita no se puede activar."
            !e.declared -> "$who no declara para qué usa el NFC, y sin eso iOS no abre el lector."
            else -> null
        }
    }

    fun message(o: NfcOutcome): String = when (o) {
        is NfcOutcome.Detected -> "Tarjeta detectada: tipo ${o.kind.label}. Es solo el tipo de chip: no confirma que sea una BAT ni dice su saldo."
        NfcOutcome.Cancelled -> "Lectura cancelada. No se ha leído nada."
        NfcOutcome.Timeout -> "No se ha acercado ninguna tarjeta a tiempo. Puedes volver a intentarlo."
        NfcOutcome.Removed -> "La tarjeta se ha retirado antes de tiempo. Vuelve a acercarla y mantenla quieta."
        NfcOutcome.Denied -> "iOS no ha dado permiso para leer. Puedes volver a intentarlo cuando quieras."
        NfcOutcome.SignatureBlocked -> "iOS ha rechazado la lectura: la firma de esta instalación no la permite."
        NfcOutcome.Unsupported -> "Este dispositivo no puede leer ese tipo de tarjeta."
        NfcOutcome.RadioOff -> "El NFC está apagado en este momento. Comprueba el modo avión y vuelve a intentarlo."
        NfcOutcome.Busy -> "El lector NFC está ocupado. Espera un momento y vuelve a intentarlo."
        NfcOutcome.Failed -> "No se ha podido leer la tarjeta. Vuelve a intentarlo."
    }

    /** Con la firma o el aparato incompatibles, repetir no sirve de nada. */
    fun canRetry(o: NfcOutcome): Boolean = o != NfcOutcome.SignatureBlocked && o != NfcOutcome.Unsupported
}

/** Lector de tarjetas del iPhone. Solo detecta el tipo: ni se conecta a la tarjeta ni guarda nada. */
expect object CardNfc {
    fun env(): NfcEnv
    /** Abre el lector de iOS. [onResult] llega una sola vez, en el hilo principal. No hace nada si [BatNfc.canScan] es falso. */
    fun detect(onResult: (NfcOutcome) -> Unit)
    fun cancel()
}

/** Demostración de las pantallas de recarga. Todo es inventado y está marcado con [Outcome.isDemo]; no se guarda en ningún sitio. */
object BatDemo {
    const val STEP = 5
    /** Tope de esta demostración, no del operador: el suyo lo dirá su API. */
    const val MAX = 100
    val quick = listOf(5, 10, 20, 50)

    enum class Case(val label: String) {
        OK("Sale bien"), CANCELLED("Cancelo"), REMOVED("Retiro la tarjeta"), DENIED("Permiso rechazado"), INCOMPATIBLE("Firma o NFC no compatibles"),
    }

    data class Outcome(val euros: Int, val done: Boolean, val title: String, val detail: String, val canRetry: Boolean, val isDemo: Boolean = true)

    /** El importe escrito, o null si no es un número entero de euros. */
    fun parse(text: String): Int? = text.trim().removeSuffix("€").trim().takeIf { t -> t.isNotEmpty() && t.all { it in '0'..'9' } }?.toIntOrNull()

    /** Null si el importe vale. */
    fun problem(text: String): String? {
        val e = parse(text) ?: return "Escribe un importe en euros, sin céntimos."
        return when {
            e < STEP -> "El mínimo es $STEP €."
            e % STEP != 0 -> "Tiene que ser múltiplo de $STEP: 5, 10, 15…"
            e > MAX -> "En esta prueba el máximo es $MAX €."
            else -> null
        }
    }

    /** Resultado inventado del intento número [attempt] (desde 1). Al retirar la tarjeta, el segundo intento sale bien. */
    fun run(euros: Int, case: Case, attempt: Int): Outcome {
        require(problem(euros.toString()) == null) { "importe no válido" }
        fun no(title: String, why: String, retry: Boolean) = Outcome(euros, false, title, "$why No se ha cobrado ni recargado nada.", retry)
        return when (case) {
            Case.CANCELLED -> no("Prueba cancelada", "Has cancelado antes de acercar la tarjeta.", true)
            Case.DENIED -> no("Permiso rechazado", "Sin permiso de NFC no se puede seguir.", true)
            Case.INCOMPATIBLE -> no("No disponible en este iPhone", "El aparato o la firma no permiten leer tarjetas.", false)
            Case.REMOVED -> if (attempt < 2) no("Tarjeta retirada", "La tarjeta se ha movido antes de terminar. Vuelve a acercarla: el importe sigue puesto.", true) else ok(euros)
            Case.OK -> ok(euros)
        }
    }

    private fun ok(euros: Int) = Outcome(euros, true, "Prueba terminada", "Así se vería una recarga de $euros €. Es una demostración: no se ha cobrado ni recargado nada.", false)
}
