package com.allthis.ios.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.SignSize
import com.allthis.ios.data.SignSpot
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile

private val StrokeDp = 3.dp

/** Firmar un PDF como en Android: dibujar la firma, elegir página, sitio y tamaño, y guardar un PDF nuevo. */
@Composable
fun SignPdfCard(store: Store, onMessage: (String) -> Unit) {
    var source by rememberField<String?>(null)
    var pages by rememberField(0)
    var page by rememberField("")
    var spot by rememberField(SignSpot.BOTTOM_RIGHT)
    var size by rememberField(SignSize.MEDIUM)
    var addDate by rememberField(true)
    val strokes = rememberField(mutableStateListOf<List<Offset>>()).value
    val strokePx = with(LocalDensity.current) { StrokeDp.toPx() }.toDouble()
    val today = Format.today().let { "${it.day.toString().padStart(2, '0')}/${(it.month.ordinal + 1).toString().padStart(2, '0')}/${it.year}" }
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Firmar un PDF", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Text("Dibuja tu firma y colócala en una página. El texto del PDF se mantiene y el original no cambia.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        val src = source
        if (src != null) Text("${src.substringAfterLast('/')} · $pages ${if (pages == 1) "página" else "páginas"}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        SubtleButton(if (src == null) "Elegir PDF" else "Cambiar", {
            Device.pickPdfs(false) { l -> l.firstOrNull()?.let { source = it; pages = Device.pdfPageCount(it); page = if (pages == 1) "1" else "" } }
        }, Modifier.testTag("elegir-firmar"), icon = AllThisIcons.Add)
        if (src != null && pages > 0) {
            SignaturePad(strokes, StrokeDp, Modifier.testTag("recuadro-firma"))
            if (strokes.isNotEmpty()) SubtleButton("Borrar la firma", { strokes.clear() }, icon = AllThisIcons.Close)
            AllThisTextField(page, { page = it.filter(Char::isDigit).take(5) }, "Página", Modifier.fillMaxWidth().testTag("pagina-firma"), number = true, supporting = "De 1 a $pages")
            ChoiceChips(SignSpot.entries.toList(), spot, { it.label }, { spot = it })
            ChoiceChips(SignSize.entries.toList(), size, { it.label }, { size = it })
            SwitchRow("Añadir la fecha debajo", addDate, { addDate = it }, subtitle = "«Firmado el $today»")
            PrimaryButton("Firmar", {
                val n = page.toIntOrNull()
                if (n == null || n !in 1..pages) { onMessage("Elige una página entre 1 y $pages."); return@PrimaryButton }
                val out = store.newFileName("PDF", "pdf")
                val err = Device.signPdf(src, n - 1, strokes.map { s -> s.map { it.x.toDouble() to it.y.toDouble() } }, strokePx, spot, size, if (addDate) "Firmado el $today" else null, out)
                if (err != null) onMessage(err)
                else {
                    val name = src.substringAfterLast('/').substringBeforeLast('.') + "-firmado"
                    store.addFile(StoredFile("", FileKind.PDF, name, out, Store.now(), pages = pages))
                    onMessage("Firma colocada en la página $n: «$name». Está abajo, lista para compartir.")
                }
            }, Modifier.fillMaxWidth().testTag("firmar"), enabled = strokes.isNotEmpty())
            Text("Es una firma de imagen, como firmar a mano un papel. No es una firma electrónica con certificado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
}
