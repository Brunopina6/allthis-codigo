package com.allthis.ios.ui

import com.allthis.core.designsystem.component.perRow
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.Calc
import com.allthis.ios.data.CarMath
import com.allthis.ios.data.Format
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.GarageMore
import com.allthis.ios.data.Rec
import com.allthis.ios.data.TripCost

/**
 * Calculadora de trayecto y de carga (nodo garage.calculator), como `CalculatorTab` de Android: coste de un viaje (con
 * personas, peajes e ida y vuelta, que ya tenía el iPhone), por cada 100 km, llenar el depósito, ¿compensa ir a una más
 * barata? y recarga eléctrica (energía con pérdidas, coste y tiempo). Elegir un vehículo rellena su consumo, depósito y
 * batería; el precio, con el último repostaje de ese vehículo o la gasolinera más barata ya descargada cerca.
 */
@Composable
fun CarCalcScreen(data: AppData, onBack: () -> Unit) {
    val vehicles = remember(data.records) { GarageMore.active(data.records).filter { !it.done }.sortedBy { it.title.lowercase() } }
    var vehicleId by rememberField<String?>(null)
    var km by rememberField("")
    var per100 by rememberField("6,5")
    var price by rememberField("1,55")
    var priceHint by rememberField<String?>(null)
    var people by rememberField("1")
    var tolls by rememberField("")
    var round by rememberField(false)
    var tank by rememberField("50")
    var level by rememberField("25")
    var liters by rememberField("40")
    var nearPrice by rememberField("")
    var farPrice by rememberField("")
    var extraKm by rememberField("6")
    var battery by rememberField("60")
    var from by rememberField("20")
    var to by rememberField("80")
    var kwhPrice by rememberField("")
    var chargerKw by rememberField("50")
    var carKw by rememberField("")

    fun pick(v: Rec?) {
        vehicleId = v?.id
        if (v == null) { priceHint = null; return }
        val electric = GarageMore.isElectric(v)
        // Consumo: el de la ficha o, si no hay, el real de sus repostajes (lleno a lleno).
        val real = GarageCalc.fuel(if (electric) GarageMore.chargeRefuels(data.records, v) else GarageMore.fuelRefuels(data.records, v)).per100x10?.let { it / 10.0 }
        (GarageMore.number(v, if (electric) GarageMore.KEY_ECONS else GarageMore.KEY_CONS) ?: real)?.let { per100 = Calc.show(it, 2) }
        GarageMore.number(v, GarageMore.KEY_TANK)?.let { tank = Calc.show(it, 1) }
        GarageMore.number(v, GarageMore.KEY_BATTERY)?.let { battery = Calc.show(it, 1) }
        // Precio: la gasolinera más barata del listado ya descargado cerca; si no, el del último repostaje de ese vehículo.
        val product = GarageMore.product(v)
        val here = MobilityCache.here
        val snap = MobilityCache.fuel
        val cheapest = if (product != null && here != null && snap != null)
            Fuel.search(snap.stations, product, here, data.fuelRadiusKm.toDouble(), "", Fuel.Sort.PRICE, null).firstOrNull()?.price else null
        val last = (if (electric) GarageMore.chargeRefuels(data.records, v) else GarageMore.fuelRefuels(data.records, v))
            .filter { (it.number ?: 0.0) > 0 && (it.amountCents ?: 0) > 0 }.maxByOrNull { it.date.orEmpty() }
        when {
            cheapest != null -> { price = Calc.show(cheapest / 1000.0, 3); nearPrice = price; priceHint = "Precio más barato cerca (${product!!.label})" }
            last != null -> { price = Calc.show(last.amountCents!! / 100.0 / last.number!!, 3); priceHint = "Precio del último ${if (electric) "recarga" else "repostaje"} (${Format.date(last.date.orEmpty())})" }
            else -> priceHint = null
        }
    }

    val trip = TripCost.calc(Calc.parse(km) ?: 0.0, Calc.parse(per100) ?: 0.0, Calc.parse(price) ?: 0.0, people.toIntOrNull() ?: 0, round, Calc.parse(tolls) ?: 0.0)
    val priceMilli = CarMath.parsePriceMilli(price)
    val cons = Calc.parse(per100)?.takeIf { it > 0 }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Calculadora de trayecto", onBack, icon = nodeStyle("garage.calculator").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (vehicles.isNotEmpty()) item(key = "vehiculo") {
                Column {
                    Text("Con los datos de", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                    ChoiceChips(listOf<String?>(null) + vehicles.map { it.id }, vehicleId, { id -> vehicles.firstOrNull { it.id == id }?.title ?: "Sin vehículo" },
                        { id -> pick(vehicles.firstOrNull { it.id == id }) }, Modifier.testTag("calc-vehiculo"))
                }
            }
            item { Title("Coste de un viaje") }
            item { AllThisTextField(km, { km = it }, "Distancia (km, solo ida)", Modifier.fillMaxWidth().testTag("km"), number = true) }
            item { AllThisTextField(per100, { per100 = it }, "Consumo (l/100 km o kWh/100 km)", Modifier.fillMaxWidth().testTag("consumo"), number = true) }
            item { AllThisTextField(price, { price = it; priceHint = null }, "Precio (€/l o €/kWh)", Modifier.fillMaxWidth().testTag("precio"), number = true, supporting = priceHint) }
            item { AllThisTextField(people, { people = it.filter(Char::isDigit) }, "Personas que pagan", Modifier.fillMaxWidth().testTag("trayecto-personas"), number = true) }
            item { AllThisTextField(tolls, { tolls = it }, "Peajes y aparcamiento (€)", Modifier.fillMaxWidth().testTag("trayecto-peajes"), number = true) }
            item { SwitchRow("Ida y vuelta", round, { round = it }, Modifier.testTag("ida-vuelta")) }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("coste")) {
                    if (trip == null) Text("Escribe la distancia, el consumo y el precio.", color = AllThisColors.InkSoft)
                    else {
                        Text("${Calc.show(trip.total, 2)} €", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                        Text("${Calc.show(trip.liters, 2)} l o kWh · ${Calc.show(trip.perKm * 100, 1)} céntimos por km", color = AllThisColors.InkSoft)
                        if ((people.toIntOrNull() ?: 1) > 1) Text("Por persona: ${Calc.show(trip.perPerson, 2)} €", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                    }
                    if (cons != null && priceMilli != null) Result("Por cada 100 km", Format.money(CarMath.per100Cents(cons, priceMilli)), "por-100")
                }
            }

            item { Title("Llenar el depósito") }
            item {
                FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(tank, { tank = it }, "Capacidad (l)", Modifier.weight(1f).testTag("deposito"), number = true)
                    AllThisTextField(level, { level = it }, "Nivel actual (%)", Modifier.weight(1f).testTag("nivel"), number = true)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("llenar")) {
                    val t = Calc.parse(tank); val l = Calc.parse(level)
                    if (t != null && t > 0 && l != null && priceMilli != null) Result("Llenarlo cuesta", Format.money(CarMath.fillCostCents(t, (l / 100.0).coerceIn(0.0, 1.0), priceMilli)), "llenar-coste")
                    else Text("Indica la capacidad, el nivel y el precio de arriba.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }

            item { Title("¿Compensa ir a una más barata?") }
            item { AllThisTextField(liters, { liters = it }, "Litros que vas a echar", Modifier.fillMaxWidth().testTag("desvio-litros"), number = true) }
            item {
                FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(nearPrice, { nearPrice = it }, "Cercana (€/l)", Modifier.weight(1f).testTag("desvio-cerca"), number = true)
                    AllThisTextField(farPrice, { farPrice = it }, "Barata (€/l)", Modifier.weight(1f).testTag("desvio-lejos"), number = true)
                }
            }
            item { AllThisTextField(extraKm, { extraKm = it }, "Kilómetros de más (ida y vuelta)", Modifier.fillMaxWidth().testTag("desvio-km"), number = true) }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("desvio")) {
                    val li = Calc.parse(liters); val n = CarMath.parsePriceMilli(nearPrice); val f = CarMath.parsePriceMilli(farPrice); val e = Calc.parse(extraKm)
                    if (li != null && n != null && f != null && e != null && cons != null) {
                        val s = CarMath.detourSavingCents(li, n, f, e, cons)
                        Result(if (s > 0) "Compensa: ahorras" else "No compensa: pierdes", Format.money(kotlin.math.abs(s)), "desvio-resultado")
                        Text("Ya resta lo que gastas en el desvío con tu consumo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    } else Text("Escribe los dos precios, los km de más y el consumo de arriba.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }

            item { Title("Recarga eléctrica") }
            item { AllThisTextField(battery, { battery = it }, "Batería útil (kWh)", Modifier.fillMaxWidth().testTag("bateria"), number = true) }
            item {
                FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(from, { from = it }, "Desde (%)", Modifier.weight(1f).testTag("carga-desde"), number = true)
                    AllThisTextField(to, { to = it }, "Hasta (%)", Modifier.weight(1f).testTag("carga-hasta"), number = true)
                }
            }
            item { AllThisTextField(kwhPrice, { kwhPrice = it }, "Precio (€/kWh, opcional)", Modifier.fillMaxWidth().testTag("precio-kwh"), number = true) }
            item {
                FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(chargerKw, { chargerKw = it }, "Cargador (kW)", Modifier.weight(1f).testTag("cargador-kw"), number = true)
                    AllThisTextField(carKw, { carKw = it }, "Máx. del coche (kW)", Modifier.weight(1f).testTag("coche-kw"), number = true, placeholder = "Opcional")
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("recarga")) {
                    val b = Calc.parse(battery); val fr = Calc.parse(from)?.toInt(); val tt = Calc.parse(to)?.toInt()
                    if (b != null && b > 0 && fr != null && tt != null) {
                        val r = CarMath.charge(b, fr, tt, CarMath.parsePriceMilli(kwhPrice), Calc.parse(chargerKw), Calc.parse(carKw))
                        Result("Energía (con pérdidas)", "${Calc.show(r.kwh, 1)} kWh", "recarga-kwh")
                        r.costCents?.let { Result("Coste", Format.money(it), "recarga-coste") }
                        r.minutes?.let { Result("Tiempo estimado", CarMath.minutesText(it.toLong()), "recarga-tiempo") }
                        Text("Estimación: incluye un 10 % de pérdidas y carga más lenta por encima del 80 % en carga rápida.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    } else Text("Escribe la batería y los porcentajes.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
            item { Text("Los resultados son aproximados: dependen de los datos que escribes.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
        }
    }
}

@Composable
private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)

@Composable
private fun Result(label: String, value: String, tag: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep, modifier = Modifier.testTag(tag))
    }
}
