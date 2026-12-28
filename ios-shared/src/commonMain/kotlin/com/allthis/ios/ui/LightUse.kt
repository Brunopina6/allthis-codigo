package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Electricity
import com.allthis.ios.data.Format
import com.allthis.ios.data.LightUse
import com.allthis.ios.data.LightUse.Period
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetReply
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Lo leído y lo descargado mientras la pantalla está abierta: al salir se olvida. */
internal class LightUseState(private val scope: CoroutineScope) {
    var read by mutableStateOf<LightUse.Read?>(null); private set
    var cost by mutableStateOf<LightUse.Cost?>(null); private set
    /** Lo que está haciendo; null si nada. */
    var busy by mutableStateOf<String?>(null); private set
    var failed by mutableStateOf(false); private set
    var three by mutableStateOf(false)
    var price by mutableStateOf(mapOf<Period, String>())
    private var prices = mapOf<String, List<Electricity.Hour>>()
    private var done = setOf<String>()
    private var job: Job? = null

    fun pick() = BackupFiles.pickBytes { b -> if (b != null) open(b) }

    fun open(b: ByteArray) {
        job?.cancel(); read = null; cost = null; failed = false; busy = "Leyendo el archivo…"
        job = scope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { LightUse.read(b) }.getOrElse { LightUse.Read(error = "No se ha podido leer el archivo.") } }
            read = r
            if (r.error == null) load(r) else busy = null
        }
    }

    fun retry() { val r = read ?: return; job?.cancel(); job = scope.launch { load(r) } }
    fun cancel() { job?.cancel(); busy = null; failed = true }
    fun clear() { job?.cancel(); read = null; cost = null; busy = null; failed = false }

    /** Pide a REE los tramos de uno en uno. Lo ya descargado no se vuelve a pedir. */
    private suspend fun load(r: LightUse.Read) {
        failed = false
        val urls = LightUse.blocks(r).map(LightUse::url)
        for ((i, u) in urls.withIndex()) {
            if (u in done) continue
            busy = "Descargando precios de Red Eléctrica: ${i + 1} de ${urls.size}"
            val reply = suspendCancellableCoroutine<NetReply> { c ->
                val stop = Net.request(u, 30) { if (c.isActive) c.resumeWith(Result.success(it)) }
                c.invokeOnCancellation { stop() }
            }
            val days = reply.text?.let { t -> withContext(Dispatchers.Default) { Electricity.parseDays(t) } }
            if (days == null) failed = true else { prices = prices + days; done = done + u }
            // Sin conexión no se insiste con todos los demás.
            if (days == null) break
        }
        busy = "Calculando…"
        val got = prices
        cost = withContext(Dispatchers.Default) { LightUse.cost(r, got) }
        busy = null
    }
}

/** «Tu consumo con el PVPC»: el archivo de la distribuidora contra el precio regulado de esas mismas horas. */
@Composable
internal fun LightUseCard(s: LightUseState) {
    val small = MaterialTheme.typography.bodySmall; val body = MaterialTheme.typography.bodyMedium
    AllThisCard(Modifier.fillMaxWidth().testTag("luz-consumo")) {
        Text("Tu consumo con el PVPC", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
        val r = s.read; val c = s.cost
        if (r == null && s.busy == null) Text("Abre el CSV de consumo por horas de tu distribuidora o de Datadis y verás cuánto habría costado esa energía con el precio regulado.", style = body, color = AllThisColors.InkSoft)
        s.busy?.let { Text(it, style = body, color = AllThisColors.InkSoft, modifier = Modifier.padding(vertical = 6.dp).testTag("luz-consumo-espera").semantics { liveRegion = LiveRegionMode.Polite }) }
        r?.error?.let { Text(it, style = body, color = AllThisColors.Danger, modifier = Modifier.testTag("luz-consumo-error").semantics { liveRegion = LiveRegionMode.Polite }) }
        if (r != null && r.error == null) {
            Text("Del ${Format.date(r.from!!)} al ${Format.date(r.to!!)}: ${LightUse.kwhText(r.kwh)} en ${count(r.slots.size)}.", style = body, color = AllThisColors.Ink, modifier = Modifier.testTag("luz-consumo-leido"))
            if (c != null && s.busy == null) Result(s, r, c)
        }
        if (s.busy != null) { if (r != null) SubtleButton("Cancelar", s::cancel, Modifier.testTag("luz-consumo-cancelar")) }
        else {
            if (r != null && r.error == null && (s.failed || c == null)) {
                Text("Faltan precios por descargar.", style = small, color = AllThisColors.Danger, modifier = Modifier.padding(top = 6.dp))
                PrimaryButton("Descargar los que faltan", s::retry, Modifier.fillMaxWidth().testTag("luz-consumo-reintentar"), icon = AllThisIcons.Refresh)
            }
            if (r == null) PrimaryButton("Abrir archivo", s::pick, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("luz-consumo-abrir"), icon = AllThisIcons.FolderOpen)
            else { SubtleButton("Abrir otro archivo", s::pick, Modifier.testTag("luz-consumo-abrir"), icon = AllThisIcons.FolderOpen); SubtleButton("Quitar", s::clear, Modifier.testTag("luz-consumo-quitar")) }
        }
        Text("El archivo no se guarda ni se envía. A Red Eléctrica solo se le piden los precios de esas fechas.", style = small, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Result(s: LightUseState, r: LightUse.Read, c: LightUse.Cost) {
    val small = MaterialTheme.typography.bodySmall; val body = MaterialTheme.typography.bodyMedium
    if (c.hours > 0) {
        val pvpc = LightUse.cents(c.pvpc)
        Text("Con el PVPC: ${Format.money(pvpc)}", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).testTag("luz-consumo-pvpc"))
        if (c.total > 0) Text("De media, ${Electricity.price(c.pvpc / c.total)} con tus horas.", style = body, color = AllThisColors.InkSoft)
        c.kwh.forEach { (p, k) ->
            val part = if (c.total > 0) kotlin.math.round(k / c.total * 100).toInt() else 0
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) {}) {
                Text("${p.label}: ${LightUse.kwhText(k)} ($part\u00A0%)", style = body, color = AllThisColors.Ink)
                Text(p.hours, style = small, color = AllThisColors.InkMuted)
            }
        }
        Text("Compara con tu tarifa", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
        ChoiceChips(listOf(false, true), s.three, { if (it) "Tres precios" else "Un precio" }, { s.three = it }, Modifier.testTag("luz-consumo-modo"))
        val asked = if (s.three) Period.entries else listOf(Period.PEAK)
        asked.forEach { p ->
            val t = s.price[p].orEmpty()
            AllThisTextField(t, { v -> s.price = s.price + (p to v) }, if (s.three) "${p.label} (€/kWh)" else "Precio (€/kWh)", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("luz-precio-${p.name}"), number = true, isError = t.isNotBlank() && euros(t) == null)
        }
        val mine = Period.entries.mapNotNull { p -> euros(s.price[if (s.three) p else Period.PEAK].orEmpty())?.let { p to it } }.toMap()
        if (mine.size == Period.entries.size) {
            val own = LightUse.cents(c.at(mine)); val gap = own - pvpc
            Text("Con tu precio: ${Format.money(own)}. " + when { gap > 0 -> "El PVPC habría costado ${Format.money(gap)} menos."; gap < 0 -> "El PVPC habría costado ${Format.money(-gap)} más."; else -> "Cuesta lo mismo." },
                style = body.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).testTag("luz-consumo-diferencia").semantics { liveRegion = LiveRegionMode.Polite })
        } else Text("Copia de tu factura el precio de la energía, sin impuestos y con los peajes incluidos.", style = small, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp))
    }
    val notes = buildList {
        if (c.unpriced > 0) add("Sin precio y fuera de la cuenta: ${count(c.unpriced)}." + if (!s.failed) " Se miran como mucho los últimos dos años." else "")
        if (r.skipped > 0) add("Filas que no se entienden y no cuentan: ${r.skipped}.")
        if (r.repeated > 0) add("Repetidas en el archivo, contadas una vez: ${count(r.repeated)}.")
        if (r.estimated > 0) add("Estimadas por la distribuidora, no medidas: ${count(r.estimated)}.")
        if (r.unitGuessed) add("El archivo no dice la unidad: se ha leído como kWh. Comprueba el total con tu factura.")
    }
    notes.forEach { Text(it, style = small, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp)) }
    if (c.hours > 0) Text("Solo la energía: no lleva la potencia, el alquiler del contador, los impuestos ni descuentos como el bono social. Los precios son los de la península; en Ceuta y Melilla los periodos son otros. Lo pasado no dice lo que costará después.",
        style = small, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp))
}

/** Un precio por kWh creíble: hasta 5 €. «12» casi seguro son céntimos. */
private fun euros(t: String): Double? = LightUse.number(t)?.takeIf { it > 0 && it <= 5 }

private fun count(n: Int) = if (n == 1) "1 hora" else "$n horas"
