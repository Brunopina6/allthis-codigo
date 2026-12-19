package com.allthis.feature.mobility

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors

/**
 * Tarjetas de transporte (19-dic). AllThis no lee, escribe ni recarga tarjetas y no hay API pública para hacerlo: abre la app oficial
 * de la BAT, que es quien lee la tarjeta y cobra, o la página oficial con los puntos de recarga.
 */
object TransportCards {
    /** «BAT NFC», de la Autoridad de Movilidad de Álava (Google Play, comprobado el 19-dic-2026). */
    const val BAT_APP = "eus.ctb.batnfcapp"
    const val BAT_STORE = "https://play.google.com/store/apps/details?id=$BAT_APP"

    data class Card(val name: String, val where: String, val url: String, val note: String)

    /** Las mismas páginas oficiales que en el iPhone. */
    val pages = listOf(
        Card("BAT", "Araba", "https://www.vitoria-gasteiz.org/wb021/was/contenidoAction.do?idioma=es&uid=68c4dcac_123ef6ff96d__7fb5",
            "Máquinas de las paradas del tranvía y del BEI, y cajeros habilitados de Kutxabank (Ayuntamiento de Vitoria-Gasteiz)."),
        Card("Barik", "Bizkaia", "https://www.ctb.eus/sites/default/files/RELACION_RECARGA_BARIK.pdf", "Lista oficial de puntos de recarga (Consorcio de Transportes de Bizkaia)."),
        Card("Mugi", "Gipuzkoa", "https://www.mugi.eus/index.php/en/cards/purchase-and-reload-points", "Puntos de venta y recarga oficiales."),
    )

    fun batInstalled(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(BAT_APP) != null

    /** La app oficial si está instalada; si no, su ficha de Google Play. */
    fun batIntent(context: Context): Intent = (context.packageManager.getLaunchIntentForPackage(BAT_APP) ?: web(BAT_STORE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun web(url: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun hasNfc(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)
}

@Composable
internal fun TransportCardsTab() {
    val context = LocalContext.current
    val installed = TransportCards.batInstalled(context)
    var error by remember { mutableStateOf<String?>(null) }
    fun open(i: Intent) {
        error = try { context.startActivity(i); null } catch (_: ActivityNotFoundException) { "No hay ninguna app para abrirlo." } catch (_: SecurityException) { "Android no ha dejado abrirlo." }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Recargar la BAT con el móvil", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                Text("Se hace en «BAT NFC», la app oficial de la Autoridad de Movilidad de Álava: lee la tarjeta y cobra la recarga. AllThis solo la abre; no ve la tarjeta, el saldo ni el pago.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
                if (!TransportCards.hasNfc(context)) Text("Este móvil no tiene NFC: esa app no podrá leer la tarjeta. Usa un punto de recarga.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.padding(top = 6.dp))
                PrimaryButton(if (installed) "Abrir BAT NFC" else "Ver BAT NFC en Google Play", { open(TransportCards.batIntent(context)) }, Modifier.fillMaxWidth().padding(top = 10.dp), icon = AllThisIcons.OpenExternal)
            }
        }
        error?.let { item { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) } }
        item { Text("Puntos de recarga", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink) }
        items(TransportCards.pages, key = { it.name }) { c ->
            AllThisCard(Modifier.fillMaxWidth()) {
                SubtleButton("${c.name} (${c.where})", { open(TransportCards.web(c.url)) }, icon = AllThisIcons.Link)
                Text(c.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
    }
}
