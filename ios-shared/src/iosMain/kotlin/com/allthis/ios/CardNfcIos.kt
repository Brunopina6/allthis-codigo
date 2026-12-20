@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.allthis.ios.data

import platform.CoreNFC.NFCMiFareDESFire
import platform.CoreNFC.NFCMiFarePlus
import platform.CoreNFC.NFCMiFareUltralight
import platform.CoreNFC.NFCPollingISO14443
import platform.CoreNFC.NFCPollingISO15693
import platform.CoreNFC.NFCReaderErrorRadioDisabled
import platform.CoreNFC.NFCReaderErrorSecurityViolation
import platform.CoreNFC.NFCReaderErrorUnsupportedFeature
import platform.CoreNFC.NFCReaderSession
import platform.CoreNFC.NFCReaderSessionInvalidationErrorSessionTimeout
import platform.CoreNFC.NFCReaderSessionInvalidationErrorSystemIsBusy
import platform.CoreNFC.NFCReaderSessionInvalidationErrorUserCanceled
import platform.CoreNFC.NFCReaderTransceiveErrorTagConnectionLost
import platform.CoreNFC.NFCTagProtocol
import platform.CoreNFC.NFCTagReaderSession
import platform.CoreNFC.NFCTagReaderSessionDelegateProtocol
import platform.CoreNFC.NFCTagTypeFeliCa
import platform.CoreNFC.NFCTagTypeISO15693
import platform.CoreNFC.NFCTagTypeISO7816Compatible
import platform.CoreNFC.NFCTagTypeMiFare
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSISOLatin1StringEncoding
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.darwin.NSObject
import platform.darwin.dispatch_get_main_queue

/**
 * Core NFC (iOS 13+). El lector solo se abre si el aparato, la explicación y el perfil de firma lo permiten ([BatNfc.canScan]).
 * En cuanto iOS dice el tipo de tarjeta se cierra: no se conecta a ella, no se le manda ninguna orden y no se lee su identificador.
 */
actual object CardNfc {
    private var session: NFCTagReaderSession? = null
    private var reader: Reader? = null // la sesión no retiene a su delegado

    actual fun env(): NfcEnv {
        val h = HostEnv.info()
        val inside = h.mode == InstallMode.LIVECONTAINER
        // Dentro de LiveContainer valen su firma y su Info, no los de AllThis.
        val app = if (inside) HostApp.hostBundle() else NSBundle.mainBundle.bundlePath
        val profile = app?.let { NSData.dataWithContentsOfFile("$it/embedded.mobileprovision") }
            ?.let { NSString.create(data = it, encoding = NSISOLatin1StringEncoding) as String? }
        return NfcEnv(NFCReaderSession.readingAvailable, BatNfc.USAGE_KEY in h.declared, BatNfc.profileAllows(profile), inside)
    }

    actual fun detect(onResult: (NfcOutcome) -> Unit) {
        if (session != null || !BatNfc.canScan(env())) return
        val r = Reader { session = null; reader = null; onResult(it) }
        // Sin FeliCa a propósito: iOS exige declarar sus códigos de sistema en el Info.
        val s = NFCTagReaderSession(pollingOption = NFCPollingISO14443 or NFCPollingISO15693, delegate = r, queue = dispatch_get_main_queue())
        s.alertMessage = "Acerca la tarjeta a la parte de arriba del iPhone. Solo se mira qué tipo de tarjeta es."
        reader = r; session = s
        s.beginSession()
    }

    actual fun cancel() { session?.invalidateSession() }

    private class Reader(private val finish: (NfcOutcome) -> Unit) : NSObject(), NFCTagReaderSessionDelegateProtocol {
        private var done = false
        private fun end(o: NfcOutcome) { if (!done) { done = true; finish(o) } }

        override fun tagReaderSessionDidBecomeActive(session: NFCTagReaderSession) {}

        override fun tagReaderSession(session: NFCTagReaderSession, didDetectTags: List<*>) {
            val tag = didDetectTags.firstOrNull() as? NFCTagProtocol ?: return
            val kind = when (tag.type) {
                NFCTagTypeMiFare -> when (tag.asNFCMiFareTag()?.mifareFamily) {
                    NFCMiFareDESFire -> CardKind.MIFARE_DESFIRE
                    NFCMiFarePlus -> CardKind.MIFARE_PLUS
                    NFCMiFareUltralight -> CardKind.MIFARE_ULTRALIGHT
                    else -> CardKind.MIFARE_OTHER
                }
                NFCTagTypeISO7816Compatible -> CardKind.ISO7816
                NFCTagTypeISO15693 -> CardKind.ISO15693
                NFCTagTypeFeliCa -> CardKind.FELICA
                else -> CardKind.UNKNOWN
            }
            session.alertMessage = "Tarjeta detectada. Ya puedes retirarla."
            session.invalidateSession()
            end(NfcOutcome.Detected(kind))
        }

        override fun tagReaderSession(session: NFCTagReaderSession, didInvalidateWithError: NSError) = end(
            when (didInvalidateWithError.code) {
                NFCReaderSessionInvalidationErrorUserCanceled -> NfcOutcome.Cancelled
                NFCReaderSessionInvalidationErrorSessionTimeout -> NfcOutcome.Timeout
                NFCReaderSessionInvalidationErrorSystemIsBusy -> NfcOutcome.Busy
                NFCReaderTransceiveErrorTagConnectionLost -> NfcOutcome.Removed
                NFCReaderErrorSecurityViolation -> NfcOutcome.SignatureBlocked
                NFCReaderErrorUnsupportedFeature -> NfcOutcome.Unsupported
                NFCReaderErrorRadioDisabled -> NfcOutcome.RadioOff
                else -> NfcOutcome.Failed
            },
        )
    }
}
