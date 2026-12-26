package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.LostPhoneInfo
import com.allthis.ios.data.LostPhonePlan
import com.allthis.ios.data.PlanPdf
import com.allthis.ios.data.Store
import com.allthis.ios.data.markLostPhonePlan
import com.allthis.ios.data.saveLostPhoneInfo

/**
 * Plan «He perdido el iPhone» (9-dic): un PDF con contraseña para imprimir o dejar a alguien de confianza, con los pasos (Buscar,
 * bloquear la SIM, contraseñas, banco, denuncia) y tus datos: IMEI y número de serie (escritos a mano: iOS no deja leerlos), teléfonos
 * de la compañía y del banco, contactos de emergencia y dónde están tus copias. AllThis avisa cuando los datos cambian.
 */
@Composable
fun LostPhoneScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val i = data.lostPhone
    var carrier by rememberField(i.carrier, follow = true)
    var carrierPhone by rememberField(i.carrierPhone, follow = true)
    var bank by rememberField(i.bank, follow = true)
    var bankPhone by rememberField(i.bankPhone, follow = true)
    var imei by rememberField(i.imei, follow = true)
    var serial by rememberField(i.serial, follow = true)
    var note by rememberField(i.note, follow = true)
    // Las contraseñas no se recuerdan si se bloquea.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var msg by rememberField<String?>(null)
    var keyMsg by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf(false) }
    val edited = LostPhoneInfo(carrier, carrierPhone, bank, bankPhone, imei, serial, note)
    val changed = edited != i.copy(planHash = "", planAt = 0)
    fun save() {
        if (!changed) return
        store.saveLostPhoneInfo(edited)
        // Como queda guardado: con un espacio de más, el campo dejaría de seguir a lo guardado y lo pisaría después.
        carrier = carrier.trim(); carrierPhone = carrierPhone.trim(); bank = bank.trim(); bankPhone = bankPhone.trim(); imei = imei.trim(); serial = serial.trim(); note = note.trim()
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Si pierdes el iPhone", onBack, icon = AllThisIcons.Lock)
        LazyColumn(Modifier.testTag("plan-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Plan para cuando no tengas el iPhone", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Un PDF con los pasos y tus datos, para imprimirlo o dejárselo a alguien de confianza. Se hace aquí y se comparte con la hoja de iOS: AllThis no lo sube a ningún sitio.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(6.dp))
                    Text(LostPhonePlan.stateText(store.data.value, Store.now()), color = AllThisColors.Ink, modifier = Modifier.testTag("plan-estado"))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Tus datos", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    AllThisTextField(carrier, { carrier = it.take(60) }, "Compañía de teléfono", Modifier.fillMaxWidth().testTag("plan-compania"))
                    AllThisTextField(carrierPhone, { carrierPhone = it.take(30) }, "Teléfono de la compañía (desde otro móvil)", Modifier.fillMaxWidth().testTag("plan-compania-tel"))
                    AllThisTextField(bank, { bank = it.take(60) }, "Banco", Modifier.fillMaxWidth().testTag("plan-banco"))
                    AllThisTextField(bankPhone, { bankPhone = it.take(30) }, "Teléfono del banco para bloquear tarjetas", Modifier.fillMaxWidth().testTag("plan-banco-tel"))
                    val imeiOk = LostPhonePlan.imeiLooksRight(imei)
                    AllThisTextField(imei, { imei = it.take(20) }, "IMEI (15 cifras)", Modifier.fillMaxWidth().testTag("plan-imei"), isError = imeiOk == false,
                        supporting = if (imeiOk == false) "No parece un IMEI: son 15 cifras. Revísalo." else "Ajustes › General › Información, o marca *#06#. iOS no deja a las apps leerlo: cópialo tú.")
                    AllThisTextField(serial, { serial = it.take(20) }, "Número de serie", Modifier.fillMaxWidth().testTag("plan-serie"))
                    AllThisTextField(note, { note = it.take(500) }, "Nota (opcional: dónde guardas la factura…)", Modifier.fillMaxWidth().testTag("plan-nota"), singleLine = false, minLines = 2)
                    Text("Los contactos salen de Salud › Ficha de emergencia (solo nombre y teléfono, nunca datos de salud).",
                        style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                    SubtleButton("Guardar datos", { save(); keyMsg = null; msg = "Guardado." }, Modifier.testTag("plan-guardar"), icon = AllThisIcons.Check)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SubtleButton(if (preview) "Ocultar lo que lleva" else "Ver lo que lleva el PDF", { save(); preview = !preview }, Modifier.testTag("plan-ver"), icon = AllThisIcons.Visibility)
                    if (preview) Text(LostPhonePlan.text(LostPhonePlan.content(store.data.value, Store.now())), style = MaterialTheme.typography.bodySmall,
                        color = AllThisColors.Ink, modifier = Modifier.testTag("plan-vista"))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("PDF con contraseña", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Lleva tus teléfonos y los de tus contactos: ponle una contraseña y dísela a quien se lo des. No se guarda en ningún sitio.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    AllThisTextField(password, { password = it }, "Contraseña del PDF (mín. ${LostPhonePlan.MIN_PASSWORD})", Modifier.fillMaxWidth().testTag("plan-clave"), password = true)
                    AllThisTextField(repeat, { repeat = it }, "Repite la contraseña", Modifier.fillMaxWidth().testTag("plan-clave2"), password = true)
                    PrimaryButton("Crear el PDF y compartirlo", {
                        LostPhonePlan.passwordProblem(password, repeat)?.let { keyMsg = it; return@PrimaryButton }
                        keyMsg = null
                        save()
                        val now = Store.now()
                        val bytes = PlanPdf.build(LostPhonePlan.content(store.data.value, now), password)
                        if (bytes == null) { msg = "No se pudo crear el PDF."; return@PrimaryButton }
                        FileIo.shareBytes(bytes, "Plan iPhone perdido ${Format.today()}.pdf")
                        store.markLostPhonePlan(now)
                        password = ""; repeat = ""
                        msg = "PDF listo. Guárdalo o imprímelo desde la hoja de compartir. Te avisaré si cambian los datos que lleva."
                    }, Modifier.fillMaxWidth().testTag("plan-crear"), icon = AllThisIcons.Pdf)
                }
            }
            (keyMsg ?: msg)?.let { m -> item { Text(m, color = AllThisColors.InkSoft, modifier = Modifier.testTag("plan-mensaje")) } }
        }
    }
}
