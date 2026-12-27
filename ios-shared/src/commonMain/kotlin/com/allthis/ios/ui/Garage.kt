package com.allthis.ios.ui

import com.allthis.core.designsystem.component.perRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Badge
import com.allthis.ios.data.Days
import com.allthis.ios.data.Format
import com.allthis.ios.data.FuelTicket
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.GarageMore
import com.allthis.ios.data.ItvRules
import com.allthis.ios.data.KmPace
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.VehicleKind
import com.allthis.ios.data.addVehicleCost
import com.allthis.ios.data.deleteVehicleCost
import com.allthis.ios.data.itvPassed
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.MaintInput
import com.allthis.ios.data.NumInput
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.Tone
import com.allthis.ios.data.deleteMaintenance
import com.allthis.ios.data.editMaintenance
import com.allthis.ios.data.RefuelPrice
import com.allthis.ios.data.maintenanceDone
import com.allthis.ios.data.movementFor
import com.allthis.ios.data.saveMaintenance
import com.allthis.ios.data.saveRefuel
import com.allthis.ios.data.setGarageStages
import com.allthis.ios.data.setVehicleArchived

// Revisión 9-dic: «6.5» ya no se lee como 65 ni se aceptan negativos (GarageNum).
private fun num(t: String): Double? = com.allthis.ios.data.GarageNum.parse(t)
private fun numText(d: Double?): String = com.allthis.ios.data.GarageNum.text(d)
private fun x10(v: Long): String = "${v / 10},${v % 10}"

/** Lo más urgente de un vehículo: ITV, seguro, impuesto o un mantenimiento. */
internal fun vehicleBadge(v: Rec, ms: List<Maintenance>, today: kotlinx.datetime.LocalDate): Badge? {
    val b = listOfNotNull(Days.dueBadge(v.date, today, "ITV", 30), Days.dueBadge(v.endDate, today, "Seguro", 30), Days.dueBadge(v.extra["tax"], today, "Impuesto", 30)) +
        ms.filter { it.vehicleId == v.id }.mapNotNull { m -> GarageCalc.badge(m, v.number, today)?.let { Badge("${GarageMore.maintLabel(m.type)}: ${it.text}", it.tone) } }
    return b.minByOrNull { when (it.tone) { Tone.BAD -> 0; Tone.WARN -> 1; Tone.GOOD -> 2; Tone.INFO -> 3 } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GarageScreen(data: AppData, store: Store, onBack: () -> Unit, go: (Screen) -> Unit) {
    val today = Format.today()
    var adding by rememberField(false)
    // Cada alta es un formulario nuevo: lo que se cerró sin guardar no reaparece.
    var times by rememberField(0)
    val cards = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var showArchived by rememberField(false)
    val all = data.records.filter { it.kind == "vehicle" }.sortedBy { it.title.lowercase() }
    // Como Android (`ORDER BY archived`): los archivados van aparte, al final, y no avisan.
    val vehicles = all.filterNot(GarageMore::archived)
    val archived = all.filter(GarageMore::archived)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Mi garaje", onBack, icon = AllThisIcons.Garage) {
            IconButton({ if (vehicles.isNotEmpty()) { adding = !adding; times++ } }) { Icon(AllThisIcons.Add, "Añadir vehículo", tint = AllThisColors.SageDark) }
        }
        CardSaveArea { LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Como Android: con el garaje vacío se explica para qué sirve (antes solo salía el formulario).
            if (all.isEmpty()) item {
                EmptyState(AllThisIcons.Car, "Tu garaje está vacío", "Añade tu coche o moto para llevar repostajes, consumo real, ITV, seguro y mantenimiento.",
                    Modifier.testTag("garaje-vacio"))
            }
            if (adding || vehicles.isEmpty()) card(cards, "alta-$times") { VehicleForm(null, store) { id -> adding = false; times++; go(Screen.Vehicle(id)) } }
            items(vehicles, key = { it.id }) { v ->
                AllThisCard(Modifier.fillMaxWidth().testTag("vehiculo-${v.title}"), onClick = { go(Screen.Vehicle(v.id)) }) {
                    Text(v.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Text(listOf(v.place, v.extra["fuel"].orEmpty(), v.number?.let { "${GarageCalc.fmtKm(it)} km" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    vehicleBadge(v, data.maintenance, today)?.let { Spacer(Modifier.height(6.dp)); BadgePill(it) }
                }
            }
            // 9-dic: multas pendientes con su plazo (solo si hay alguna).
            if (data.records.any(com.allthis.ios.data.Fines::isOpen)) item { PendingFinesCard(data, go) }
            if (archived.isNotEmpty()) item {
                SubtleButton((if (showArchived) "▾ " else "▸ ") + "Archivados (${archived.size})", { showArchived = !showArchived }, Modifier.testTag("vehiculos-archivados"),
                    color = AllThisColors.InkSoft)
            }
            if (showArchived) items(archived, key = { it.id }) { v ->
                AllThisCard(Modifier.fillMaxWidth().testTag("archivado-${v.title}"), onClick = { go(Screen.Vehicle(v.id)) }) {
                    Text(v.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.InkMuted)
                    Text(listOf(v.place, "Archivado: sin avisos").filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("etapas")) {
                    Text("Avisos de ITV, seguro, impuesto y mantenimiento", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(180 to "6 meses antes", 30 to "1 mes antes", 7 to "1 semana antes", 1 to "El día antes", 0 to "El mismo día").forEach { (d, t) ->
                            val on = d in data.garageStages
                            SubtleButton((if (on) "✓ " else "") + t, { store.setGarageStages(if (on) data.garageStages - d else data.garageStages + d) },
                                color = if (on) ThemeState.current.accent else AllThisColors.InkMuted)
                        }
                    }
                    RemindersOffNote(data, store)
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Aparcamiento ›", { go(Screen.Records("garage.parking")) })
                    SubtleButton("Trayectos ›", { go(Screen.Records("garage.trips")) })
                    SubtleButton("Resumen de trayectos ›", { go(Screen.GarageTrips) }, Modifier.testTag("resumen-trayectos-ir"))
                    SubtleButton("Gasolineras ›", { go(Screen.Fuel) })
                    SubtleButton("Aparcar y trayectos automáticos ›", { go(Screen.CarAuto) }, Modifier.testTag("garaje-coche-automatico"))
                }
            }
        } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VehicleForm(v: Rec?, store: Store, onSaved: (String) -> Unit) {
    // Al guardar vuelve a partir de lo guardado («50.000» queda como 50000): así sigue a lo que cambie después.
    var saves by rememberField(0, false, v?.id)
    var name by rememberField(v?.title.orEmpty(), v != null, v?.id, saves)
    var plate by rememberField(v?.place.orEmpty(), v != null, v?.id, saves)
    var fuel by rememberField(v?.extra?.get("fuel") ?: GarageCalc.fuels.first(), v != null, v?.id, saves)
    var km by rememberField(numText(v?.number), v != null, v?.id, saves)
    var itv by rememberField(v?.date, v != null, v?.id, saves)
    var insurance by rememberField(v?.endDate, v != null, v?.id, saves)
    var insurer by rememberField(v?.extra?.get("insurer").orEmpty(), v != null, v?.id, saves)
    var policy by rememberField(v?.extra?.get("policy").orEmpty(), v != null, v?.id, saves)
    var insCost by rememberField(v?.extra?.get("insuranceCents")?.toLongOrNull()?.let { Format.money(it).removeSuffix(" €") }.orEmpty(), v != null, v?.id, saves)
    var tax by rememberField(v?.extra?.get("tax"), v != null, v?.id, saves)
    var taxCost by rememberField(v?.extra?.get("taxCents")?.toLongOrNull()?.let { Format.money(it).removeSuffix(" €") }.orEmpty(), v != null, v?.id, saves)
    var model by rememberField(v?.extra?.get("model").orEmpty(), v != null, v?.id, saves)
    var note by rememberField(v?.note.orEmpty(), v != null, v?.id, saves)
    // Revisión del garaje (8-dic): los datos de la ficha de Android (tipo, matriculación, carburante, consumos, depósito y batería).
    var kind by rememberField(VehicleKind.of(v?.extra?.get(GarageMore.KEY_KIND)), v != null, v?.id, saves)
    var registered by rememberField(v?.extra?.get(GarageMore.KEY_REGISTERED), v != null, v?.id, saves)
    var product by rememberField(v?.extra?.get(GarageMore.KEY_PRODUCT).orEmpty(), v != null, v?.id, saves)
    fun extraNum(key: String) = v?.let { GarageMore.numText(GarageMore.number(it, key)) }.orEmpty().replace('.', ',')
    var cons by rememberField(extraNum(GarageMore.KEY_CONS), v != null, v?.id, saves)
    var econs by rememberField(extraNum(GarageMore.KEY_ECONS), v != null, v?.id, saves)
    var tank by rememberField(extraNum(GarageMore.KEY_TANK), v != null, v?.id, saves)
    var battery by rememberField(extraNum(GarageMore.KEY_BATTERY), v != null, v?.id, saves)
    val electric = fuel == GarageMore.electric
    val plugIn = fuel == GarageMore.plugIn
    val products = GarageMore.productsFor(fuel)
    // Solo cuentan los campos que se ven con ese combustible.
    val numbersOk = NumInput.number(km) == null && NumInput.money(insCost) == null && NumInput.money(taxCost) == null &&
        (electric || (NumInput.number(cons) == null && NumInput.number(tank) == null)) &&
        (!(electric || plugIn) || (NumInput.number(econs) == null && NumInput.number(battery) == null))
    val estimate = registered?.let(Days::parse)?.let { ItvRules.next(kind, it, null) }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("ficha")) {
        Text(if (v == null) "Nuevo vehículo" else "Ficha", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        AllThisTextField(name, { name = it }, "Nombre (p. ej. «Coche»)", Modifier.fillMaxWidth().testTag("vehiculo-nombre"))
        ChoiceChips(VehicleKind.entries, kind, { it.label }, { kind = it }, Modifier.testTag("vehiculo-tipo"))
        AllThisTextField(plate, { plate = it.uppercase() }, "Matrícula", Modifier.fillMaxWidth().testTag("vehiculo-matricula"))
        AllThisTextField(model, { model = it }, "Marca y modelo", Modifier.fillMaxWidth())
        Text("Combustible", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        ChoiceChips(GarageCalc.fuels, fuel, { it }, { fuel = it })
        if (products.size > 1) {
            Text("Carburante de la gasolinera", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            ChoiceChips(products, products.firstOrNull { it.name == product } ?: products.first(), { it.label }, { product = it.name }, Modifier.testTag("vehiculo-carburante"))
        }
        AllThisTextField(km, { km = it }, "Kilómetros", Modifier.fillMaxWidth().testTag("vehiculo-km"), number = true, isError = NumInput.number(km) != null, supporting = NumInput.number(km))
        if (!electric) FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(cons, { cons = it }, "Consumo (L/100 km)", Modifier.weight(1f).testTag("vehiculo-consumo"), number = true, isError = NumInput.number(cons) != null, supporting = NumInput.number(cons))
            AllThisTextField(tank, { tank = it }, "Depósito (L)", Modifier.weight(1f).testTag("vehiculo-deposito"), number = true, isError = NumInput.number(tank) != null, supporting = NumInput.number(tank))
        }
        if (electric || plugIn) FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(econs, { econs = it }, "Consumo (kWh/100 km)", Modifier.weight(1f).testTag("vehiculo-econsumo"), number = true, isError = NumInput.number(econs) != null, supporting = NumInput.number(econs))
            AllThisTextField(battery, { battery = it }, "Batería (kWh)", Modifier.weight(1f).testTag("vehiculo-bateria"), number = true, isError = NumInput.number(battery) != null, supporting = NumInput.number(battery))
        }
        DateField("Primera matriculación", registered, { registered = it }, allowClear = true)
        DateField("Próxima ITV", itv, { itv = it }, allowClear = true)
        if (estimate != null && estimate.toString() != itv) {
            Text("Por antigüedad (${kind.label.lowercase()}), la próxima ITV sería el ${Format.date(estimate.toString())}. Comprueba la fecha en tu tarjeta ITV.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("itv-estimacion"))
            SubtleButton("Usar estimación", { itv = estimate.toString() }, Modifier.testTag("itv-usar-estimacion"))
        }
        DateField("Vence el seguro", insurance, { insurance = it }, allowClear = true)
        AllThisTextField(insurer, { insurer = it }, "Aseguradora", Modifier.fillMaxWidth())
        AllThisTextField(policy, { policy = it }, "N.º de póliza", Modifier.fillMaxWidth())
        AllThisTextField(insCost, { insCost = it }, "Seguro al año (€)", Modifier.fillMaxWidth().testTag("vehiculo-seguro"), number = true, isError = NumInput.money(insCost) != null, supporting = NumInput.money(insCost))
        DateField("Impuesto de circulación (fecha de pago)", tax, { tax = it }, allowClear = true)
        AllThisTextField(taxCost, { taxCost = it }, "Impuesto al año (€)", Modifier.fillMaxWidth().testTag("vehiculo-impuesto"), number = true, isError = NumInput.money(taxCost) != null, supporting = NumInput.money(taxCost))
        AllThisTextField(note, { note = it }, "Nota", Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
        CardSaveButton(form, "Guardar", {
            val extra = (v?.extra ?: emptyMap()) + mapOf("fuel" to fuel, "insurer" to insurer.trim(), "policy" to policy.trim(), "model" to model.trim()) +
                listOfNotNull(Format.parseMoney(insCost)?.let { "insuranceCents" to it.toString() }, Format.parseMoney(taxCost)?.let { "taxCents" to it.toString() }, tax?.let { "tax" to it })
            val cleaned = extra.filterValues { it.isNotBlank() }.let { m -> if (tax == null) m - "tax" else m }.let { m -> if (Format.parseMoney(insCost) == null) m - "insuranceCents" else m }
                .let { m -> if (Format.parseMoney(taxCost) == null) m - "taxCents" else m }
            // Los datos nuevos van en `extra`; un campo vacío se quita (no se guarda «0»).
            fun put(m: Map<String, String>, key: String, value: String?) = if (value.isNullOrBlank()) m - key else m + (key to value)
            var more = put(cleaned, GarageMore.KEY_KIND, if (kind == VehicleKind.CAR && v?.extra?.get(GarageMore.KEY_KIND) == null) null else kind.name)
            more = put(more, GarageMore.KEY_REGISTERED, registered)
            more = put(more, GarageMore.KEY_PRODUCT, product.takeIf { p -> products.any { it.name == p } })
            more = put(more, GarageMore.KEY_CONS, if (electric) null else num(cons)?.takeIf { it > 0 }?.toString())
            more = put(more, GarageMore.KEY_TANK, if (electric) null else num(tank)?.takeIf { it > 0 }?.toString())
            more = put(more, GarageMore.KEY_ECONS, if (electric || plugIn) num(econs)?.takeIf { it > 0 }?.toString() else null)
            more = put(more, GarageMore.KEY_BATTERY, if (electric || plugIn) num(battery)?.takeIf { it > 0 }?.toString() else null)
            val id = store.saveRec((v ?: Rec("", "vehicle", "")).copy(title = name.trim(), place = plate.trim(), number = num(km), date = itv, endDate = insurance, note = note, extra = more))
            saves++; onSaved(id)
        }, Modifier.fillMaxWidth().testTag("vehiculo-guardar"), enabled = name.isNotBlank() && numbersOk,
            hint = if (numbersOk) null else "Corrige los números marcados para poder guardar.")
        if (!numbersOk) FieldError("Corrige los números marcados para poder guardar.", Modifier.testTag("vehiculo-error-numeros"))
        if (v != null) {
            SubtleButton("ITV pasada hoy", { store.itvPassed(v.id)?.let { itv = it.toString() } }, Modifier.testTag("itv-pasada"))
            v.entries.filter { it.note == GarageMore.ITV_ENTRY }.maxByOrNull { it.date }?.let {
                Text("Última ITV: ${Format.date(it.date)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("itv-ultima"))
            }
        }
    }
}

@Composable
fun VehicleScreen(id: String, data: AppData, store: Store, onBack: () -> Unit, startTab: Int = 0) {
    val v = data.records.firstOrNull { it.id == id && it.kind == "vehicle" }
    var tab by rememberField(startTab.coerceIn(0, VEHICLE_TAB_FINES), false, id, startTab)
    val cards = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(v?.title ?: "Vehículo", onBack, icon = AllThisIcons.Car) {
            if (v != null) {
                val archived = GarageMore.archived(v)
                IconButton({ store.setVehicleArchived(v.id, !archived) }, Modifier.testTag("vehiculo-archivar")) {
                    Icon(if (archived) AllThisIcons.Unarchive else AllThisIcons.Archive, if (archived) "Desarchivar vehículo" else "Archivar vehículo", tint = AllThisColors.InkSoft)
                }
                IconButton({ confirm = true }) { Icon(AllThisIcons.Delete, "Borrar vehículo", tint = AllThisColors.Danger) }
            }
        }
        if (v == null) { EmptyState(AllThisIcons.Car, "Este vehículo ya no existe", "Vuelve a Mi garaje."); return@Column }
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        CardSaveArea(list = list) { LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (GarageMore.archived(v)) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("vehiculo-archivado")) {
                    Text("Archivado", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    Text("No avisa de ITV, seguro, impuesto ni mantenimientos y no se propone para trayectos. Sus datos se conservan.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    SubtleButton("Desarchivar", { store.setVehicleArchived(v.id, false) }, Modifier.testTag("vehiculo-desarchivar"), icon = AllThisIcons.Unarchive)
                }
            }
            // 9-dic: pestaña «Multas» (plazo del 50 % y de alegaciones, lectura de la notificación y pago a Finanzas).
            item { ChoiceChips(listOf(0, 1, 2, 3, VEHICLE_TAB_FINES), tab, { listOf("Ficha", "Mantenimiento", "Repostajes", "Costes", "Multas")[it] }, { tab = it }, Modifier.testTag("vehiculo-pestanas")) }
            when (tab) {
                0 -> card(cards, "ficha") { VehicleForm(v, store) {} }
                1 -> maintenanceItems(this, v, data, store, cards)
                VEHICLE_TAB_REFUEL -> card(cards, "repostajes") { RefuelPanel(v, data, store) }
                VEHICLE_TAB_FINES -> card(cards, "multas") { FinesPanel(v, data, store) }
                else -> card(cards, "costes") { CostsPanel(v, data, store) }
            }
        } }
    }
    if (confirm && v != null) ConfirmDelete("¿Borrar «${v.title}»? Sus repostajes y mantenimientos se quedan guardados.", { confirm = false; store.deleteRec(v.id); onBack() }, { confirm = false })
}

private fun maintenanceItems(scope: androidx.compose.foundation.lazy.LazyListScope, v: Rec, data: AppData, store: Store, cards: androidx.compose.runtime.saveable.SaveableStateHolder) = with(scope) {
    val mine = data.maintenance.filter { it.vehicleId == v.id }
    // 9-dic: ritmo de km al mes con repostajes, trayectos y gastos con km; convierte los mantenimientos por km en una fecha.
    val today = Format.today()
    val pace = if (mine.any { GarageCalc.nextKm(it) != null }) KmPace.of(v, data.records, data.maintenance, today) else null
    card(cards, "mant-nuevo") { MaintenanceForm(v, store) }
    mine.forEach { m -> card(cards, m.id) { MaintenanceCard(m, v, store, pace, data) } }
}

@Composable
private fun MaintenanceForm(v: Rec, store: Store) {
    // Como Android: en un eléctrico no se ofrecen aceite, filtros ni distribución.
    val types = GarageMore.maintenanceTypesFor(v)
    var type by rememberField(types.first(), false, types)
    // Con algo escrito, el día ya no cambia solo.
    var started by rememberField(false, false, types)
    var last by rememberField<String?>(Format.today().toString(), !started)
    var lastKm by rememberField(numText(v.number), true)
    var months by rememberField("12", false, types)
    var everyKm by rememberField("15000", false, types)
    // Como «Qué se hizo» de Android: con «Otro» se escribe el nombre (antes todos se llamaban «Otro»).
    var custom by rememberField("")
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form)) {
        Text("Añadir mantenimiento", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        ChoiceChips(types, type, { it }, { t ->
            type = t; started = true
            GarageCalc.suggested[t]?.let { (m, k) -> months = m.toString(); everyKm = k?.toLong()?.toString().orEmpty() }
        })
        if (type == "Otro") AllThisTextField(custom, { custom = it.take(60); started = true }, "¿Qué mantenimiento? (p. ej. «Bujías»)", Modifier.fillMaxWidth().testTag("mant-otro-nombre"))
        DateField("Última vez", last, { last = it }, allowClear = true)
        AllThisTextField(lastKm, { lastKm = it; started = true }, "Km la última vez", Modifier.fillMaxWidth().testTag("mant-ultima-km"), number = true, isError = !MaintInput.kmOk(lastKm))
        FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(months, { months = it; started = true }, "Cada (meses)", Modifier.weight(1f).testTag("mant-meses"), number = true, isError = !MaintInput.monthsOk(months))
            AllThisTextField(everyKm, { everyKm = it; started = true }, "Cada (km)", Modifier.weight(1f).testTag("mant-km"), number = true, isError = !MaintInput.kmOk(everyKm))
        }
        Text("Intervalos orientativos: mira el libro de mantenimiento de tu vehículo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        // 9-dic (segunda ronda): un dato que no se entiende ya no se guarda como vacío; se dice qué corregir.
        val problem = MaintInput.problem(lastKm, months, everyKm)
        if (problem != null && (lastKm.isNotBlank() || months.isNotBlank() || everyKm.isNotBlank()))
            Text(problem, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("mant-error"))
        CardSaveButton(form, "Añadir", {
            val name = if (type == "Otro") custom.trim().ifBlank { type } else type
            store.saveMaintenance(Maintenance("", v.id, name, last, num(lastKm), months.trim().toIntOrNull()?.takeIf { it > 0 }, num(everyKm)?.takeIf { it > 0 }))
            started = false; custom = ""; lastKm = numText(v.number); last = Format.today().toString()
        }, Modifier.fillMaxWidth().testTag("mant-anadir"), enabled = problem == null)
    }
}

@Composable
private fun MaintenanceCard(m: Maintenance, v: Rec, store: Store, pace: KmPace.Pace? = null, data: AppData? = null) {
    val today = Format.today()
    var doing by rememberField(false, false, m.id)
    var km by rememberField(numText(v.number), true, m.id, doing)
    var cost by rememberField("", false, m.id, doing)
    var toFin by rememberField(true, false, m.id, doing)
    var confirm by remember(m.id) { mutableStateOf(false) }
    // Revisión 9-dic: editar el mantenimiento sin perder su historial (antes había que borrarlo y crearlo otra vez).
    var editing by rememberField(false, false, m.id)
    var eName by rememberField(GarageMore.maintLabel(m.type), true, m.id, editing)
    var eLast by rememberField(m.lastDate, true, m.id, editing)
    var eLastKm by rememberField(numText(m.lastKm), true, m.id, editing)
    var eMonths by rememberField(m.everyMonths?.toString().orEmpty(), true, m.id, editing)
    var eKm by rememberField(numText(m.everyKm), true, m.id, editing)
    val label = GarageMore.maintLabel(m.type)
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("mant-${m.type}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                Text(listOfNotNull(m.everyMonths?.let { "cada $it meses" }, m.everyKm?.let { "cada ${GarageCalc.fmtKm(it)} km" },
                    GarageCalc.nextDate(m)?.let { "próximo ${Format.date(it)}" }, GarageCalc.nextKm(m)?.let { "a los ${GarageCalc.fmtKm(it)} km" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                GarageCalc.badge(m, v.number, today)?.let { BadgePill(it) }
                // Aviso de los 500 km ya enviado con el «próximo» actual (hueco 15, 10-dic).
                com.allthis.ios.data.KmDue.line(m)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp).testTag("aviso-km-${m.type}")) }
                // Con pocos datos o viejos no hay previsión: solo la insignia.
                pace?.let { p -> KmPace.text(m, p, today)?.let { t -> p to t } }?.let { (p, t) ->
                    // Revisión 9-dic: solo promete el aviso si se va a programar (sin archivar, avisos activados y alguna etapa).
                    Text(t + KmPace.reminderNote(data ?: store.data.value, v, m, p, today), style = MaterialTheme.typography.bodySmall,
                        color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp).testTag("mant-prevision-${m.type}"))
                }
            }
            IconButton({ editing = !editing }, Modifier.testTag("mant-editar-${m.type}")) {
                Icon(AllThisIcons.Edit, "Editar $label", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp))
            }
            // VoiceOver leía la clave interna de Android («Borrar oil»): ahora el nombre en español.
            IconButton({ confirm = true }) { Icon(AllThisIcons.Delete, "Borrar $label", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
        }
        if (m.history.isNotEmpty()) Text("Hecho: " + m.history.sortedByDescending { it.date }.take(5).joinToString(" · ") { e ->
            listOfNotNull(Format.date(e.date), e.number?.let { "${GarageCalc.fmtKm(it)} km" }, e.cents?.let(Format::money)).joinToString(" ")
        }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (editing) {
            val em = eMonths.trim().toIntOrNull(); val ek = num(eKm)
            AllThisTextField(eName, { eName = it.take(60) }, "Nombre", Modifier.fillMaxWidth().testTag("mant-editar-nombre"))
            DateField("Última vez", eLast, { eLast = it }, allowClear = true)
            AllThisTextField(eLastKm, { eLastKm = it }, "Km la última vez", Modifier.fillMaxWidth().testTag("mant-editar-ultima-km"), number = true, isError = !MaintInput.kmOk(eLastKm))
            FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(eMonths, { eMonths = it }, "Cada (meses)", Modifier.weight(1f).testTag("mant-editar-meses"), number = true, isError = !MaintInput.monthsOk(eMonths))
                AllThisTextField(eKm, { eKm = it }, "Cada (km)", Modifier.weight(1f).testTag("mant-editar-km"), number = true, isError = !MaintInput.kmOk(eKm))
            }
            Text("Las veces hechas se conservan.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            // 9-dic (segunda ronda): antes «45000a» o «12 meses» se guardaban como vacío y se perdía el dato sin avisar.
            val problem = MaintInput.problem(eLastKm, eMonths, eKm)
            if (problem != null) Text(problem, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("mant-editar-error"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardSaveButton(form, "Guardar cambios", {
                    // Si el nombre no cambia se guarda la clave de siempre (las de Android, como «oil», siguen siéndolo).
                    val type = if (eName.trim() == label) m.type else eName
                    if (store.editMaintenance(m.id, type, eLast, num(eLastKm), em, ek)) editing = false
                }, Modifier.weight(1f).testTag("mant-editar-guardar"), closes = true, enabled = problem == null && ((em ?: 0) > 0 || (ek ?: 0.0) > 0))
                SubtleButton("Cancelar", { editing = false })
            }
        } else if (!doing) SubtleButton("Hecho hoy", { doing = true }, Modifier.testTag("mant-hecho"))
        else {
            AllThisTextField(km, { km = it }, "Km del coche", Modifier.fillMaxWidth().testTag("mant-km"), number = true, isError = NumInput.number(km) != null, supporting = NumInput.number(km))
            AllThisTextField(cost, { cost = it }, "Coste (€, opcional)", Modifier.fillMaxWidth().testTag("mant-coste"), number = true, isError = NumInput.money(cost) != null, supporting = NumInput.money(cost))
            SwitchRow("Apuntar el coste en Finanzas", toFin, { toFin = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardSaveButton(form, "Guardar", { store.maintenanceDone(m.id, today.toString(), num(km), Format.parseMoney(cost), toFin); doing = false },
                    Modifier.weight(1f).testTag("mant-guardar"), closes = true, enabled = NumInput.number(km) == null && NumInput.money(cost) == null)
                SubtleButton("Cancelar", { doing = false }, Modifier.testTag("mant-cancelar"))
            }
        }
    }
    if (confirm) ConfirmDelete("¿Borrar el mantenimiento «${GarageMore.maintLabel(m.type)}» y su historial?", { store.deleteMaintenance(m.id); confirm = false }, { confirm = false })
}

@Composable
private fun RefuelPanel(v: Rec, data: AppData, store: Store) {
    val list = GarageCalc.refuels(data.records, v).sortedWith(compareByDescending<Rec> { it.date ?: "" }.thenByDescending { it.target ?: 0.0 })
    // Revisión del garaje (8-dic): en un híbrido enchufable, repostajes (L) y recargas (kWh) van aparte, como en Android.
    val electric = GarageMore.isElectric(v)
    val plugIn = GarageMore.isPlugIn(v)
    val stats = GarageCalc.fuel(if (plugIn) GarageMore.fuelRefuels(data.records, v) else list)
    val chargeStats = if (plugIn) GarageCalc.fuel(GarageMore.chargeRefuels(data.records, v)) else null
    val unit = if (electric) "kWh" else "L"
    val monthly = GarageMore.monthlyAverageCents(list, Format.today())
    var charge by rememberField(false)
    var editing by rememberField<Rec?>(null)
    var litres by rememberField("")
    var amount by rememberField("")
    var km by rememberField("")
    var full by rememberField(true)
    var station by rememberField("")
    var toFin by rememberField(true)
    var confirm by remember { mutableStateOf<Rec?>(null) }
    // Revisión 9-dic: precio por litro o kWh como Android; sin importe escrito, el importe es cantidad × precio.
    var price by rememberField("")
    // 9-dic: producto leído del tique («Gasóleo A»…); solo se enseña.
    var product by rememberField("")
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var day by rememberField<String?>(Format.today().toString(), editing == null && listOf(litres, amount, price, km, station).all { it.isBlank() })
    fun clear() { editing = null; litres = ""; amount = ""; price = ""; km = ""; full = true; station = ""; product = ""; day = Format.today().toString() }
    // Si el que se está cambiando se borra, al guardar no se vuelve a crear.
    LaunchedEffect(list) { if (editing != null && list.none { it.id == editing?.id }) clear() }
    val l = num(litres); val p = RefuelPrice.parse(price); val k = num(km)
    val auto = RefuelPrice.amountCents(l, p)
    val c = Format.parseMoney(amount) ?: auto.takeIf { amount.isBlank() }
    val qtyUnit = if (electric || (plugIn && charge)) "kWh" else "L"
    val badLitres = litres.isNotBlank() && (l == null || l <= 0.0)
    val badPrice = price.isNotBlank() && p == null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AllThisCard(Modifier.fillMaxWidth().testTag("consumo")) {
            Text("Consumo", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            Text(stats.per100x10?.let { "Media: ${x10(it)} $unit/100 km" } ?: "Con dos llenados completos (con los km) verás el consumo real.", color = AllThisColors.Ink, modifier = Modifier.testTag("consumo-medio"))
            stats.centsPerKmX100?.let { Text("${if (electric) "Energía" else "Combustible"} por km: ${it / 100},${(it % 100).toString().padStart(2, '0')} céntimos", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
            Text("Total: ${Format.money(stats.totalCents)} en ${numText(kotlin.math.round(stats.totalLitres * 10) / 10)} $unit", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            stats.spans.takeLast(3).reversed().forEach { s -> Text("${GarageCalc.fmtKm(s.km)} km · ${x10(s.per100x10)} $unit/100 km", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
            chargeStats?.let { cs ->
                Text(cs.per100x10?.let { "Recargas: ${x10(it)} kWh/100 km" } ?: "Recargas: ${numText(kotlin.math.round(cs.totalLitres * 10) / 10)} kWh · ${Format.money(cs.totalCents)}",
                    color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp).testTag("consumo-recargas"))
            }
            if (monthly > 0) Text("Gasto medio mensual: ${Format.money(monthly)} (últimos 12 meses)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                modifier = Modifier.testTag("gasto-mensual"))
        }
        FuelCharts(v, data)
        val form = rememberCardForm()
        AllThisCard(Modifier.fillMaxWidth().cardForm(form)) {
            Text(if (editing != null) "Editar repostaje" else "Añadir repostaje", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            if (plugIn) ChoiceChips(listOf(false, true), charge, { if (it) "Recarga (kWh)" else "Repostaje (L)" }, { charge = it }, Modifier.testTag("repostaje-tipo"))
            // 9-dic: rellenar desde la foto del tique y del cuentakilómetros (se revisa antes de guardar).
            if (!electric && !(plugIn && charge)) RefuelCapture(v, data, editing?.id, onTicket = { t ->
                t.litres?.let { litres = numText(it) }
                t.priceMilli?.let { price = RefuelPrice.input(it) }
                // Si el importe sale de litros × precio, se deja vacío para que se vea el cálculo; si viene del tique, se escribe.
                if (t.totalCents != null && "total" !in t.derived) amount = Format.money(t.totalCents).removeSuffix(" €") else if (t.priceMilli != null && t.litres != null) amount = ""
                t.station?.let { station = it }
                t.product?.let { product = it }
                t.date?.let { d -> if (Days.parse(d)?.let { it <= Format.today() } == true) day = d }
            }, onKm = { km = numText(it) })
            DateField("Día", day, { day = it })
            FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(litres, { litres = it }, if (qtyUnit == "kWh") "kWh" else "Litros", Modifier.weight(1f).testTag("repostaje-litros"), number = true, isError = badLitres)
                AllThisTextField(price, { price = it }, "Precio (€/$qtyUnit)", Modifier.weight(1f).testTag("repostaje-precio"), number = true, isError = badPrice)
            }
            AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("repostaje-importe"), number = true,
                isError = NumInput.money(amount) != null, supporting = NumInput.money(amount))
            if (amount.isBlank() && auto != null) Text("Importe: ${Format.money(auto)} (${if (qtyUnit == "kWh") "kWh" else "litros"} × precio)",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("repostaje-importe-auto"))
            if (badLitres) Text("Escribe una cantidad mayor que cero (p. ej. 40,5).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
            AllThisTextField(km, { km = it }, "Km del cuentakilómetros", Modifier.fillMaxWidth().testTag("repostaje-km"), number = true, isError = NumInput.number(km) != null, supporting = NumInput.number(km))
            AllThisTextField(station, { station = it }, "Gasolinera", Modifier.fillMaxWidth().testTag("repostaje-gasolinera"))
            if (product.isNotBlank() || editing?.extra?.get(FuelTicket.KEY_PRODUCT) != null) AllThisTextField(product, { product = it.take(40) }, "Producto", Modifier.fillMaxWidth().testTag("repostaje-producto"))
            SwitchRow("Depósito lleno", full, { full = it }, subtitle = "Para calcular el consumo real entre llenos")
            SwitchRow("Apuntar el gasto en Finanzas", toFin, { toFin = it }, subtitle = "Siempre el mismo movimiento: editarlo no lo duplica")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardSaveButton(form, if (editing != null) "Guardar cambios" else "Añadir", {
                    val base = editing?.let { was -> list.firstOrNull { it.id == was.id } ?: was } ?: Rec("", "refuel", v.title)
                    store.saveRefuel(base.copy(title = v.title, date = day, number = l, amountCents = c, target = k, place = station.trim(),
                        extra = (base.extra + mapOf("vehicle" to v.id, "full" to if (full) "1" else "0")).let { e ->
                            if (plugIn && charge) e + (GarageMore.KEY_CHARGE to "1") else e - GarageMore.KEY_CHARGE }
                            .let { e -> if (p != null) e + (RefuelPrice.KEY to p.toString()) else e - RefuelPrice.KEY }
                            .let { e -> if (product.isNotBlank()) e + (FuelTicket.KEY_PRODUCT to product.trim()) else e - FuelTicket.KEY_PRODUCT }), toFin, v.title)
                    clear()
                }, Modifier.weight(1f).testTag("repostaje-guardar"), enabled = day != null && (l != null || c != null) && !badLitres && !badPrice && NumInput.money(amount) == null && NumInput.number(km) == null)
                if (editing != null) SubtleButton("Cancelar", { clear() })
            }
        }
        list.forEach { r ->
            val linked = store.movementFor("rec:${r.id}", r.extra["movement"]) != null
            AllThisCard(Modifier.fillMaxWidth(), onClick = {
                editing = r; day = r.date; litres = numText(r.number); amount = r.amountCents?.let { Format.money(it).removeSuffix(" €") }.orEmpty()
                km = numText(r.target); full = r.extra["full"] != "0"; station = r.place; toFin = linked || r.extra["movement"] == null
                charge = r.extra[GarageMore.KEY_CHARGE] == "1"; price = RefuelPrice.input(RefuelPrice.of(r)); product = r.extra[FuelTicket.KEY_PRODUCT].orEmpty()
            }) {
                val u = if (electric || r.extra[GarageMore.KEY_CHARGE] == "1") "kWh" else "L"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(listOfNotNull(r.date?.let(Format::date), r.number?.let { "${numText(it)} $u" }, r.amountCents?.let(Format::money)).joinToString(" · "), color = AllThisColors.Ink)
                        Text(listOfNotNull(r.target?.let { "${GarageCalc.fmtKm(it)} km" }, if (r.extra["full"] == "0") "no lleno" else "lleno", r.place.takeIf { it.isNotBlank() },
                            r.extra[FuelTicket.KEY_PRODUCT],
                            if (linked) "en Finanzas" else null, RefuelPrice.text(r, u)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    // VoiceOver: cada papelera dice de qué día es (antes todas decían solo «Borrar repostaje»).
                    IconButton({ confirm = r }) { Icon(AllThisIcons.Delete, "Borrar repostaje" + (r.date?.let { " del ${Format.date(it)}" } ?: ""), tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
    confirm?.let { r -> ConfirmDelete("¿Borrar este repostaje? Si estaba en Finanzas, el gasto se queda allí (bórralo allí si quieres).", { store.deleteRec(r.id); confirm = null }, { confirm = null }) }
}

@Composable
private fun CostsPanel(v: Rec, data: AppData, store: Store) {
    var year by rememberField(Format.today().year)
    val refuels = GarageCalc.refuels(data.records, v)
    // Revisión del garaje (8-dic): suma también «Otros gastos» (peajes, lavados, reparaciones, ITV…), como los registros de Android.
    val rows = GarageMore.yearCosts(v, refuels, data.maintenance, year)
    val total = rows.sumOf { it.second }
    val kms = refuels.filter { it.date?.startsWith("$year-") == true }.mapNotNull { it.target }
    val km = if (kms.size >= 2) kms.max() - kms.min() else null
    AllThisCard(Modifier.fillMaxWidth().testTag("costes")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SubtleButton("‹", { year-- })
            Text("Costes de $year", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            SubtleButton("›", { year++ })
        }
        if (rows.isEmpty()) Text("Sin gastos apuntados este año.", color = AllThisColors.InkSoft)
        rows.forEach { (n, c) -> Row { Text(n, color = AllThisColors.Ink, modifier = Modifier.weight(1f)); Text(Format.money(c), color = AllThisColors.Ink) } }
        if (rows.isNotEmpty()) Text("Total: ${Format.money(total)} · al mes ${Format.money(total / 12)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("costes-total"))
        if (km != null && km > 0) Text("${GarageCalc.fmtKm(km)} km según los repostajes · ${Format.money(kotlin.math.round(total / km).toLong())} por km",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text("Seguro e impuesto cuentan con su importe anual de la ficha.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
    OtherCosts(v, year, store)
}

/** Otros gastos del vehículo (Android: ITV, seguro, reparación u otro en el registro del coche), guardados en [Rec.entries]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OtherCosts(v: Rec, year: Int, store: Store) {
    val kinds = listOf("Reparación", "ITV", "Peaje", "Lavado", "Multa", "Otro")
    var kind by rememberField(kinds.first(), false, v.id)
    var concept by rememberField("", false, v.id)
    var amount by rememberField("", false, v.id)
    var km by rememberField("", false, v.id)
    var day by rememberField<String?>(Format.today().toString(), listOf(concept, amount, km).all { it.isBlank() }, v.id)
    var toFin by rememberField(true, false, v.id)
    var confirm by remember(v.id) { mutableStateOf<RecEntry?>(null) }
    val cents = Format.parseMoney(amount)
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val form = rememberCardForm()
        AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("otro-gasto")) {
            Text("Añadir otro gasto", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            ChoiceChips(kinds, kind, { it }, { kind = it })
            AllThisTextField(concept, { concept = it }, "Concepto (opcional)", Modifier.fillMaxWidth().testTag("otro-gasto-concepto"))
            DateField("Día", day, { day = it })
            FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.weight(1f).testTag("otro-gasto-importe"), number = true, isError = amount.isNotBlank() && cents == null)
                AllThisTextField(km, { km = it }, "Km (opcional)", Modifier.weight(1f).testTag("otro-gasto-km"), number = true)
            }
            SwitchRow("Apuntar el gasto en Finanzas", toFin, { toFin = it })
            CardSaveButton(form, "Añadir gasto", {
                val note = if (concept.isBlank()) kind else "$kind: ${concept.trim()}"
                store.addVehicleCost(v.id, RecEntry(day ?: Format.today().toString(), cents, num(km), note), toFin)
                concept = ""; amount = ""; km = ""; day = Format.today().toString()
            }, Modifier.fillMaxWidth().testTag("otro-gasto-guardar"), enabled = day != null && cents != null && cents > 0)
        }
        val list = GarageMore.otherCosts(v, year).sortedByDescending { it.date }
        if (list.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("otros-gastos")) {
            Text("Otros gastos de $year", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            list.forEach { e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.note.ifBlank { "Gasto" }, color = AllThisColors.Ink)
                        Text(listOfNotNull(Format.date(e.date), e.number?.let { "${GarageCalc.fmtKm(it)} km" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Text(Format.money(e.cents ?: 0), color = AllThisColors.Ink)
                    IconButton({ confirm = e }) { Icon(AllThisIcons.Delete, "Borrar gasto", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
    confirm?.let { e -> ConfirmDelete("¿Borrar «${e.note}»? Si estaba en Finanzas, el gasto se queda allí.", { store.deleteVehicleCost(v.id, e); confirm = null }, { confirm = null }) }
}
