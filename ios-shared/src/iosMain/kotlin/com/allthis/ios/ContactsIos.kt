package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Contacts.CNContact
import platform.Contacts.CNContactBirthdayKey
import platform.Contacts.CNContactFamilyNameKey
import platform.Contacts.CNContactGivenNameKey
import platform.Contacts.CNContactNicknameKey
import platform.Contacts.CNContactPhoneNumbersKey
import platform.Contacts.CNContactThumbnailImageDataKey
import platform.Contacts.CNLabeledValue
import platform.Contacts.CNPhoneNumber
import platform.ContactsUI.CNContactPickerDelegateProtocol
import platform.ContactsUI.CNContactPickerViewController
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.writeToURL
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.darwin.NSObject

/**
 * Selector de Contactos de iOS ([CNContactPickerViewController]). No pide permiso: según Apple, «la app no necesita acceso a los
 * contactos y no se pide permiso; solo recibe lo que la persona elige». Por eso no hace falta ninguna clave en el Info de la app (ni en
 * el de LiveContainer) y no puede cerrar la app por falta de ella.
 *
 * El contacto que llega puede traer solo algunas propiedades: cada una se lee después de comprobar `isKeyAvailable` (leer una que no
 * llegó lanza una excepción de Objective-C que cerraría la app). El selector se cierra solo al elegir o al cancelar.
 */
@OptIn(ExperimentalForeignApi::class)
actual object ContactPicker {
    // El delegado se guarda mientras el selector está abierto (UIKit lo tiene con referencia débil).
    private var delegate: Delegate? = null

    actual fun pick(onResult: (PickedContact?, String?) -> Unit) {
        val top = BackupFiles.top() ?: return onResult(null, "No se pudo abrir Contactos.")
        val picker = CNContactPickerViewController()
        // Lo que se enseña en la ficha del contacto (y lo que se pide que llegue).
        picker.displayedPropertyKeys = listOf(CNContactBirthdayKey, CNContactPhoneNumbersKey)
        val d = Delegate { c, err -> delegate = null; onResult(c, err) }
        delegate = d
        picker.delegate = d
        top.presentViewController(picker, animated = true, completion = null)
    }

    private class Delegate(val done: (PickedContact?, String?) -> Unit) : NSObject(), CNContactPickerDelegateProtocol {
        override fun contactPicker(picker: CNContactPickerViewController, didSelectContact: CNContact) {
            val c = runCatching { read(didSelectContact) }.getOrNull()
            if (c == null) done(null, "No se pudo leer ese contacto.") else done(c, null)
        }

        override fun contactPickerDidCancel(picker: CNContactPickerViewController) = done(null, null)
    }

    private fun read(c: CNContact): PickedContact {
        val name = listOfNotNull(
            if (c.isKeyAvailable(CNContactGivenNameKey)) c.givenName else null,
            if (c.isKeyAvailable(CNContactFamilyNameKey)) c.familyName else null,
        ).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { if (c.isKeyAvailable(CNContactNicknameKey)) c.nickname else "" }
        // Cumpleaños: NSDateComponents; sin año, `year` vale NSDateComponentUndefined (por eso se comprueba el intervalo).
        val b = if (c.isKeyAvailable(CNContactBirthdayKey)) c.birthday else null
        val month = b?.month?.takeIf { it in 1L..12L }?.toInt()
        val day = b?.day?.takeIf { it in 1L..31L }?.toInt()
        val year = b?.year?.takeIf { it in 1L..9999L }?.toInt()
        val phone = if (c.isKeyAvailable(CNContactPhoneNumbersKey)) c.phoneNumbers.firstOrNull()
            ?.let { (it as? CNLabeledValue)?.value as? CNPhoneNumber }?.stringValue.orEmpty() else ""
        // Foto: la miniatura del contacto, vuelta a codificar en JPEG (sin metadatos), en un archivo temporal.
        val thumb = if (c.isKeyAvailable(CNContactThumbnailImageDataKey)) c.thumbnailImageData else null
        val photo = thumb?.let { UIImage(data = it) }?.let { UIImageJPEGRepresentation(it, 0.9) }?.let { jpg ->
            val path = NSTemporaryDirectory() + "contacto-foto.jpg"
            if (jpg.writeToURL(NSURL.fileURLWithPath(path), atomically = true)) path.also(::lockAway) else null
        }
        return PickedContact(name, if (day != null) month else null, if (month != null) day else null, if (month != null && day != null) year else null, phone, photo)
    }
}
