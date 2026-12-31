package org.opengenesis.owner

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import org.opengenesis.core.Vehicle

internal data class CustomProfile(
    val make: String, val model: String, val year: Int, val trim: String, val pack: String,
    val drive: Drive, val seats: String, val climate: String, val color: String
) {
    val label get() = "$year $make $model $trim".trim()
    fun appearance() = GarageAppearance(null, year, null, this)
    fun json() = JSONObject().put("make", make).put("model", model).put("year", year)
        .put("trim", trim).put("pack", pack).put("drive", drive.name).put("seats", seats)
        .put("climate", climate).put("color", color).toString()

    companion object {
        fun parse(value: String?) = value?.let { runCatching {
            val obj = JSONObject(it)
            CustomProfile(obj.getString("make"), obj.getString("model"), obj.getInt("year"),
                obj.optString("trim"), obj.optString("pack"), Drive.valueOf(obj.getString("drive")),
                obj.optString("seats", "Unknown"), obj.optString("climate", "Unknown"), obj.optString("color"))
        }.getOrNull() }
    }
}

internal fun Controls.restrict(profile: CustomProfile?): Controls {
    if (profile == null) return this
    val allowSeats = profile.seats != "Absent"
    // A local hybrid profile can select the readout but never grant remote commands.
    val displayDrive = if (drive == Drive.UNKNOWN && profile.drive.isHybrid) profile.drive else drive
    return copy(drive = displayDrive, climate = climate && profile.climate != "Absent",
        heat = if (allowSeats) heat else List(4) { emptyList() },
        vent = if (allowSeats) vent else List(4) { false })
}

@Composable
private fun Choice(label: String, value: String, choices: List<String>, select: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label · $value  ▾", color = Platinum)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(text = { Text(choice) }, onClick = { select(choice); expanded = false })
            }
        }
    }
}

@Composable
internal fun CustomProfileDialog(car: Vehicle?, book: GarageBook, close: () -> Unit, saved: () -> Unit) {
    val id = car?.id
    val old = remember(id) { id?.let { book.appearance(it).custom } }
    val actual = id?.let(book::drive) ?: Drive.UNKNOWN
    var make by remember { mutableStateOf(old?.make ?: id?.let { book.service(it).make } ?: "Hyundai") }
    var model by remember { mutableStateOf(old?.model ?: if (car == null) "Sonata" else "") }
    var year by remember { mutableStateOf(old?.year?.toString() ?: if (car == null) "2023" else "") }
    var trim by remember { mutableStateOf(old?.trim.orEmpty()) }
    var pack by remember { mutableStateOf(old?.pack.orEmpty()) }
    var color by remember { mutableStateOf(old?.color.orEmpty()) }
    var drive by remember { mutableStateOf(old?.drive ?: if (car == null) Drive.HEV else actual) }
    var seats by remember { mutableStateOf(old?.seats ?: "Unknown") }
    var climate by remember { mutableStateOf(old?.climate ?: "Unknown") }
    var nickname by remember { mutableStateOf(if (id == null) "" else book.prefs.getString("nick$id", "").orEmpty()) }
    var demo by remember { mutableStateOf(false) }
    var paintPicker by remember(id) { mutableStateOf<ColorPickerRequest?>(null) }
    val draft = CustomProfile(make, model.trim(), year.toIntOrNull() ?: 0, trim.trim(), pack.trim(), drive, seats, climate, color.trim())
    val app = LocalContext.current.applicationContext
    val catalog = remember(app) { FleetCatalog.load(app) }
    val artwork = remember(make, model, year, drive) { catalog.model(draft) }
    val paints = remember(make, model, year, drive) { catalog.palette(draft) }
    val valid = draft.model.isNotEmpty() && draft.year in 1900..(java.time.Year.now().value + 2)
    val mismatch = actual != Drive.UNKNOWN && drive != Drive.UNKNOWN && actual != drive
    val accent = LocalAppearance.current.accent
    if (demo) VehiclePreview(draft.appearance()) { demo = false }
    AlertDialog(onDismissRequest = close, containerColor = Color(0xFF13191F), titleContentColor = Platinum,
        title = { Text(car?.let(book::vinLabel) ?: "Sample vehicle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                @Composable fun field(label: String, value: String, change: (String) -> Unit) {
                    OutlinedTextField(value, { change(it.take(36)) }, label = { Text(label) },
                        singleLine = true, colors = garageFieldColors(), modifier = Modifier.fillMaxWidth())
                }
                Text(if (car == null) "Explore with simulated readings. No account or commands." else
                    "${book.service(car.id).label} · ${book.accountLabel(car.id)}\nReported powertrain · ${actual.label}", color = Silver)
                Choice("Make", make, listOf("Genesis", "Hyundai", "Kia", "Other")) {
                    if (it != make) { make = it; model = ""; color = "" }
                }
                field("Model year", year) { input ->
                    val next = input.filter(Char::isDigit).take(4)
                    if (next != year) { year = next; color = "" }
                }
                val choicesByYear = catalog.choices(make, draft.year)
                if (year.length == 4 && choicesByYear.isNotEmpty()) {
                    Choice("Model", artwork?.name ?: "Choose artwork", choicesByYear.map { it.name }) {
                        if (model != it) { model = it; color = "" }
                    }
                }
                field(if (choicesByYear.isEmpty()) "Model" else "Model name or custom entry", model) {
                    if (model != it) { model = it; color = "" }
                }
                Choice("Powertrain", drive.label, Drive.entries.map { it.label }) { next ->
                    drive = Drive.entries.first { it.label == next }
                    if (catalog.colorArgb(draft.copy(drive = drive)) == null) color = ""
                }
                if (mismatch) Text("This differs from the service report. Preview only.", color = accent)
                field("Trim (optional)", trim) { trim = it }
                field("Package (optional)", pack) { pack = it }
                if (artwork != null) {
                    Image(fleetPainter(draft, 640), contentDescription = "${draft.label} preview",
                        modifier = Modifier.fillMaxWidth().aspectRatio(1280f / 480f))
                    FleetPaintPicker(
                        paints = paints,
                        value = color,
                        select = { color = it },
                        onCustom = { start ->
                            val original = color
                            val request = ColorPickerRequest(
                                title = "Custom Exterior Paint",
                                role = ColorPickerRole.PAINT,
                                initialArgb = start,
                                swatches = paints.map { Color(0xFF000000.toInt() or it.rgb) },
                                onPreview = { argb -> color = formatHexRgb(argb) },
                                onRevert = { color = original }
                            )
                            paintPicker = request
                            request.onPreview(start)
                        }
                    )
                    if (paints.isEmpty()) {
                        Text("No verified US paint list for this year. Choose a custom color or enter a paint note.",
                            color = Titanium, fontSize = 12.sp)
                    }
                }
                if ((paints.isEmpty() || color.isNotBlank()) && catalog.colorArgb(draft) == null)
                    field("Exterior paint (note only)", color) { color = it }
                if (id != null) field("Nickname", nickname) { nickname = it }
                Text("Equipment can hide controls. Only the connected service can enable them.", color = Silver, fontSize = 13.sp)
                val choices = listOf("Unknown", "Installed", "Absent")
                Choice("Seat heating", seats, choices) { seats = it }
                Choice("Auto climate", climate, choices) { climate = it }
                if (id != null) Text("Marking equipment absent restricts manual controls and background starts. Review existing schedules after editing.", color = Titanium, fontSize = 12.sp)
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel", color = Silver) } },
        confirmButton = {
            TextButton(enabled = valid, onClick = { demo = true }) { Text("Preview", color = if (valid) accent else Titanium) }
            if (id != null) Button(enabled = valid && !mismatch, onClick = {
                book.prefs.edit().putString("custom$id", draft.json()).putString("nick$id", nickname.trim())
                    .remove("silhouette$id").remove("paint$id").remove("year$id").remove("skipSetup$id").apply()
                saved()
            }) { Text("Save") }
        })
    paintPicker?.let { request ->
        MobileColorPickerSheet(
            request = request,
            accent = accent,
            onDismiss = { revert ->
                if (revert) request.onRevert(request.initialArgb)
                paintPicker = null
            }
        )
    }
}

internal fun hybridReading(report: org.opengenesis.core.Report, units: UnitPrefs): String {
    val battery = report.battery?.let { "$it%" } ?: "—"
    val range = report.electricRangeMiles?.let { " · ${units.formatDist(it)} electric" }.orEmpty()
    return "Traction battery $battery$range"
}

@Composable
internal fun HybridOverview(d: Dashboard, charging: Boolean, editable: Boolean) {
    val r = d.report
    val units = LocalUnits.current
    val appearance = LocalAppearance.current
    val plug = d.controls.drive == Drive.PHEV
    val accent = appearance.accent
    @Composable fun RowScope.meter(label: String, level: Int?, miles: Int?, tint: Color) {
        Column(Modifier.weight(1f).luxCardSurface(appearance, radiusDp = 12.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = tint, fontSize = 12.sp, letterSpacing = 1.sp)
            Text(level?.let { "$it%" } ?: "—", color = Platinum, fontSize = 30.sp)
            if (level != null) LinearProgressIndicator(progress = { level / 100f }, color = tint,
                trackColor = tint.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth())
            else Spacer(Modifier.height(4.dp))
            Text(miles?.let(units::formatDist) ?: if (level == null) "Not reported" else "Level only",
                color = Silver, fontSize = 14.sp)
        }
    }
    r.combinedRangeMiles?.let {
        Text("${units.formatDist(it)} combined range", color = Platinum, fontSize = 21.sp)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        meter("GASOLINE", r.fuelLevel, r.fuelRangeMiles, Silver)
        meter("BATTERY", r.battery, r.electricRangeMiles, accent)
    }
    if (plug) {
        Column(Modifier.fillMaxWidth().luxCardSurface(appearance, radiusDp = 12.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(when {
                charging -> r.chargeRemainMin?.let { "Charging · ${formatDurationMin(it)} remaining" } ?: "Charging"
                r.pluggedIn == true && r.isChargeLimitReached() -> "Charge limit reached"
                r.pluggedIn == true -> "Plugged in"
                r.pluggedIn == false -> "Unplugged"
                else -> "Plug status unavailable"
            }, color = if (charging) accent else Platinum, fontSize = 16.sp)
            if (!editable) {
                val targets = listOfNotNull(r.acChargeLimit?.let { "AC target $it%" },
                    r.dcChargeLimit?.let { "DC target $it%" })
                if (targets.isNotEmpty()) Text(targets.joinToString(" · "), color = Silver, fontSize = 13.sp)
            }
            val estimates = listOfNotNull(r.chargeEstL2Min?.let { "Level 2 · ${formatDurationMin(it)}" },
                r.chargeEstDcMin?.let { "DC fast · ${formatDurationMin(it)}" })
            if (estimates.isNotEmpty()) Text(estimates.joinToString("    "), color = Silver, fontSize = 13.sp)
            if (!d.controls.permits(org.opengenesis.core.Remote.CHARGE_START))
                Text("Remote charging unavailable for this connection.", color = Titanium, fontSize = 12.sp)
        }
    }
}

@Composable
private fun FleetPaintPicker(
    paints: List<FleetPaint>,
    value: String,
    select: (String) -> Unit,
    onCustom: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val customArgb = parseHexRgb(value)
    val selected = paints.firstOrNull { it.name.equals(value, true) } ?: customArgb?.let {
        FleetPaint(formatHexRgb(it), it and 0xFFFFFF, false)
    }
    val initialArgb = selected?.let { 0xFF000000.toInt() or it.rgb } ?: 0xFF888F99.toInt()
    @Composable fun swatch(paint: FleetPaint) {
        Box(Modifier.size(20.dp).background(Color(0xFF000000.toInt() or paint.rgb), CircleShape)
            .border(1.dp, Silver, CircleShape))
    }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            selected?.let { swatch(it); Spacer(Modifier.width(8.dp)) }
            Text(when {
                customArgb != null -> "Custom · ${formatHexRgb(customArgb)}"
                selected != null -> selected.name
                else -> "Choose exterior paint"
            })
        }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            DropdownMenuItem(text = { Text("Unspecified · Neutral") }, onClick = { select(""); expanded = false })
            DropdownMenuItem(text = { Text("Custom color…") }, onClick = {
                expanded = false
                onCustom(initialArgb)
            })
            paints.groupBy { it.manufacturerListed }.toSortedMap(reverseOrder()).forEach { (listed, group) ->
                Text(if (listed) "Manufacturer listing" else "US catalog · Check trim",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 12.sp)
                group.sortedBy { it.name }.forEach { paint ->
                    DropdownMenuItem(leadingIcon = { swatch(paint) }, text = { Text(paint.name) },
                        onClick = { select(paint.name); expanded = false })
                }
            }
        }
    }
    Text("Catalog colors vary by trim. Custom colors are saved with this vehicle.",
        color = Titanium, fontSize = 12.sp)
}
