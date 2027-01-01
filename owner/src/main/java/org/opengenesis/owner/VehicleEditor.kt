package org.opengenesis.owner

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opengenesis.core.Vehicle
import java.time.Year

private enum class ProfileStep(val title: String) {
    SUMMARY("Edit vehicle"), IDENTITY("Vehicle identity"), FEATURES("Remote features"), PAINT("Appearance")
}

internal fun blankProfile(make: String = "", equipmentState: String = "Absent") =
    CustomProfile(make, "", 0, Drive.UNKNOWN, equipmentState, equipmentState, "",
        rearSeats = equipmentState, steering = equipmentState, mirrors = equipmentState, charging = equipmentState,
        limits = equipmentState, locks = equipmentState, camera = equipmentState, location = equipmentState)

@Composable
private fun ProfileChoice(label: String, value: String, choices: List<String>, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).luxCardSurface(LocalAppearance.current)
            .clickable(enabled = choices.isNotEmpty()) { open = true }.padding(12.dp)) {
            Text(label, color = Titanium, fontSize = 12.sp)
            Crossfade(value, animationSpec = tween(160), label = "Selection") {
                Text(it.ifBlank { "Choose" } + "  ▾", color = Platinum, fontSize = 15.sp)
            }
        }
        DropdownMenu(open, { open = false }, modifier = Modifier.heightIn(max = 340.dp)) {
            choices.forEach { name ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; select(name) })
            }
        }
    }
}

@Composable
internal fun VehicleEditor(car: Vehicle?, book: GarageBook, close: () -> Unit, saved: () -> Unit) {
    val context = LocalContext.current
    val accent = LocalAppearance.current.accent
    val id = car?.id
    val original = remember(id) { id?.let(book::appearance) }
    val setup = original?.complete != true
    val catalog = remember { FleetCatalog.load(context.applicationContext) }
    val oldModel = original?.model
    val initial = (original?.equipment ?: if (oldModel != null) blankProfile("Genesis", "Installed").copy(
        model = oldModel.displayLabel, year = original.year ?: 0,
        drive = if (oldModel.isEvDefault) Drive.EV else Drive.GAS
    ) else blankProfile()).normalizedEquipment()
    var profile by remember(id) { mutableStateOf(initial) }
    var model by remember(id) { mutableStateOf(oldModel) }
    var paint by remember(id) { mutableStateOf(original?.paint) }
    var custom by remember(id) { mutableStateOf(original?.custom != null &&
        (initial.make == "Genesis" || catalog.model(initial) == null)) }
    var nickname by remember(id) { mutableStateOf(id?.let { book.prefs.getString("nick$it", "") }.orEmpty()) }
    var photo by remember(id) { mutableStateOf(id?.let { book.prefs.getString("art$it", null) }) }
    var photoError by remember(id) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) { photo = uri.toString(); photoError = false }
    }
    var step by remember(id) { mutableStateOf(if (setup) ProfileStep.IDENTITY else ProfileStep.SUMMARY) }
    var sheet by remember(id) { mutableStateOf<ColorPickerRequest?>(null) }
    var preview by remember(id) { mutableStateOf(false) }
    val sil = model
    val p = profile
    val genesisService = id?.let { book.service(it).make == "Genesis" } ?: (p.make == "Genesis")
    fun driveChoices(profile: CustomProfile): List<Drive> {
        if (custom) return Drive.entries.filter { it != Drive.UNKNOWN }
        if (profile.make == "Genesis") {
            val genesisModel = sil ?: GenesisModelSilhouette.entries.firstOrNull { it.displayLabel == profile.model }
            return listOf(if (genesisModel?.isEvDefault == true) Drive.EV else Drive.GAS)
        }
        val model = catalog.modelForNameYear(profile.make, profile.model, profile.year)
        return catalog.powertrains(model, profile.year).ifEmpty { Drive.entries.filter { it != Drive.UNKNOWN } }
    }
    val availableDrives = driveChoices(p)
    val selectedDrive = resolvePowertrain(availableDrives, p.drive)
    val valid = selectedDrive != Drive.UNKNOWN && p.make.isNotBlank() && p.model.isNotBlank() && p.year in 1900..Year.now().value + 2 &&
        (sil == null || p.year in sil.years)
    val neutral = customGenesisPaint(0xFF888F99.toInt())
    val draftProfile = p.copy(drive = selectedDrive)
    val draft = if (sil != null) GarageAppearance(sil, p.year, paint ?: neutral, equipment = draftProfile) else draftProfile.appearance()
    val reported = id?.let(book::drive) ?: Drive.UNKNOWN
    val conflict = valid && id != null && (draft.conflictsWith(book.enrolledEv(id)) ||
        (reported != Drive.UNKNOWN && draftProfile.drive != Drive.UNKNOWN && reported != draftProfile.drive))
    fun back() {
        when {
            step == ProfileStep.SUMMARY || (setup && step == ProfileStep.IDENTITY) -> close()
            !setup -> step = ProfileStep.SUMMARY
            step == ProfileStep.PAINT -> step = ProfileStep.FEATURES
            else -> step = ProfileStep.IDENTITY
        }
    }
    fun commit() {
        if (!valid || conflict) return
        if (id == null) { preview = true; return }
        val editor = book.prefs.edit().putString("nick$id", nickname.trim()).remove("skipSetup$id")
        val uri = photo
        if (uri == null) editor.remove("art$id")
        else if (uri != book.prefs.getString("art$id", null)) {
            try {
                context.contentResolver.takePersistableUriPermission(Uri.parse(uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                photoError = true; step = ProfileStep.PAINT; return
            }
            editor.putString("art$id", uri)
        }
        val details = p.copy(model = p.model.trim(), drive = selectedDrive).normalizedEquipment()
        if (sil == null) editor.putString("custom$id", details.json()).remove("equipment$id")
            .remove("silhouette$id").remove("year$id").remove("paint$id")
        else editor.remove("custom$id").putString("equipment$id", details.json())
            .putString("silhouette$id", sil.name).putInt("year$id", p.year).putString("paint$id", (paint ?: neutral).code)
        editor.apply()
        WidgetUpdater.refreshAll(context)
        saved()
    }
    if (preview) { VehiclePreview(draft) { preview = false }; return }
    GarageDialog(onDismissRequest = ::back) {
        Column(Modifier.fillMaxSize().appBackdrop(LocalAppearance.current).padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = ::back) { Text("‹ Back", color = accent) }
                Text(if (setup) "${step.ordinal} of 3" else "Edit vehicle", color = Platinum)
                TextButton(onClick = close) { Text("Cancel", color = Silver) }
            }
            if (setup) LinearProgressIndicator(progress = { step.ordinal / 3f }, color = accent, modifier = Modifier.fillMaxWidth())
            key(step) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(car?.let { book.identityLine(it, LocalUnits.current) } ?: "Vehicle profile · No live commands", color = Silver, fontSize = 13.sp)
                    Text(step.title, color = Platinum, fontSize = 23.sp)
                    if (step != ProfileStep.FEATURES) {
                        val previewProfile = if (p.model.isBlank() || p.year != 0 || sil != null || custom) p else {
                            val latest = catalog.profiles.filter { it.make == p.make && it.name == p.model && !it.undated }
                                .maxOfOrNull { it.last }
                            p.copy(year = latest ?: 0)
                        }
                        val fleet = if (sil == null && !custom && p.model.isNotBlank()) catalog.model(previewProfile) else null
                        // Keep the last frame until the replacement is ready. Several years share one image.
                        val art by produceState<Painter?>(null, sil, paint, fleet?.id, previewProfile.color) {
                            val app = context.applicationContext
                            value = when {
                                sil != null -> withContext(Dispatchers.Default) {
                                    renderPaintedSilhouette(app, sil, paint ?: neutral)
                                }
                                fleet != null -> withContext(Dispatchers.IO) {
                                    fleetBitmap(app, previewProfile, 640)?.let { BitmapPainter(it.asImageBitmap()) }
                                }
                                else -> null
                            }
                        }
                        Column(Modifier.fillMaxWidth().animateContentSize(tween(220))) {
                            Crossfade(art, animationSpec = tween(200), label = "Vehicle artwork") { painter ->
                                if (painter != null) Image(painter, null, Modifier.fillMaxWidth().height(116.dp))
                            }
                            Crossfade(if (valid) p.label else "", animationSpec = tween(160), label = "Vehicle identity") {
                                if (it.isNotEmpty()) Text(it, color = Platinum, fontSize = 17.sp)
                            }
                        }
                    }
                    @Composable fun field(label: String, value: String, change: (String) -> Unit) {
                        OutlinedTextField(value, { change(it.take(36)) }, label = { Text(label) }, singleLine = true,
                            colors = garageFieldColors(), modifier = Modifier.fillMaxWidth())
                    }
                    when (step) {
                        ProfileStep.SUMMARY -> {
                            listOf(ProfileStep.IDENTITY to p.label, ProfileStep.FEATURES to selectedDrive.label,
                                ProfileStep.PAINT to (paint?.name ?: p.color.ifBlank { "Neutral" })).forEach { (target, detail) ->
                                Column(Modifier.fillMaxWidth().luxCardSurface(LocalAppearance.current).clickable { step = target }.padding(14.dp)) {
                                    Text(target.title + "  ›", color = Platinum)
                                    Text(detail, color = Titanium, fontSize = 13.sp)
                                }
                            }
                            field("Nickname", nickname) { nickname = it }
                        }
                        ProfileStep.IDENTITY -> {
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                listOf("Genesis", "Hyundai", "Kia").forEach { brand ->
                                    val selected = p.make == brand
                                    Column(Modifier.widthIn(min = 76.dp).semantics { this.selected = selected }
                                        .clickable {
                                            if (!selected) {
                                                profile = p.copy(make = brand, model = "", year = 0, drive = Drive.UNKNOWN, color = "")
                                                model = null; paint = null; custom = false
                                            }
                                        }, horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(brand, color = if (selected) accent else Silver, modifier = Modifier.padding(vertical = 14.dp))
                                        HorizontalDivider(Modifier.width(72.dp), color = if (selected) accent else Titanium.copy(alpha = .25f))
                                    }
                                }
                            }
                            if (p.make.isNotEmpty()) {
                                val models = catalog.profiles.filter { it.make == p.make }
                                val choices = if (p.make == "Genesis") GenesisModelSilhouette.entries.map { it.displayLabel }
                                    else models.map { it.name }.distinct().sorted()
                                if (p.make.isNotBlank()) ProfileChoice("Model", if (custom) "Custom model" else p.model, choices + "Custom model") { name ->
                                    val next = GenesisModelSilhouette.entries.find { p.make == "Genesis" && it.displayLabel == name }
                                    if (name != p.model && !(custom && name == "Custom model")) {
                                        custom = name == "Custom model"; model = next; paint = null
                                        profile = p.copy(model = if (custom) "" else name, year = 0, color = "",
                                            drive = when { next == null -> Drive.UNKNOWN; next.isEvDefault -> Drive.EV; else -> Drive.GAS })
                                    }
                                }
                                if (custom) field("Model name", p.model) { profile = p.copy(model = it) }
                                if (p.model.isNotBlank() || custom) {
                                    val years = sil?.years ?: models.filter { !custom && it.name == p.model && !it.undated }
                                        .flatMap { it.first..it.last }.distinct().ifEmpty { (1900..Year.now().value+2).toList() }
                                    ProfileChoice("Model year", p.year.takeIf { it > 0 }?.toString().orEmpty(), years.sortedDescending().map { it.toString() }) {
                                        if (it.toInt() != p.year) {
                                            profile = p.copy(year = it.toInt(), color = "", drive = if (sil == null) Drive.UNKNOWN else p.drive)
                                            paint = null
                                        }
                                    }
                                    if (p.year > 0 && availableDrives.size > 1) ProfileChoice("Powertrain", selectedDrive.takeUnless { it == Drive.UNKNOWN }?.label.orEmpty(),
                                        availableDrives.map { it.label }) { label ->
                                        profile = p.copy(drive = Drive.entries.first { it.label == label })
                                    } else if (p.year > 0) Text("Powertrain · ${selectedDrive.label}", color = Silver, fontSize = 13.sp)
                                }
                            }
                        }
                        ProfileStep.FEATURES -> {
                            Text("Select Supported only if Connected Services can control the feature remotely. Your vehicle may have the hardware even if your model or model year doesn’t support remote use.", color = Silver)
                            @Composable fun feature(label: String, value: String, change: (String) -> CustomProfile) {
                                ProfileChoice(label, equipmentLabel(value), listOf("Supported", "Unsupported")) {
                                    profile = change(equipmentValue(it))
                                }
                            }
                            feature("Automatic climate", p.climate) { p.copy(climate = it) }
                            if (p.climate != "Absent") {
                                feature("Front seat heating", p.seats) { p.copy(seats = it) }
                                feature("Rear seat heating", p.rearSeats) { p.copy(rearSeats = it) }
                                feature("Heated steering wheel", p.steering) { p.copy(steering = it) }
                                feature("Rear defrost & mirrors", p.mirrors) { p.copy(mirrors = it) }
                            }
                            if (selectedDrive == Drive.EV || selectedDrive == Drive.PHEV) {
                                feature("Remote charging", p.charging) { p.copy(charging = it) }
                                if (p.charging != "Absent") feature("Charge limits", p.limits) { p.copy(limits = it) }
                            }
                            feature("Remote locks", p.locks) { p.copy(locks = it) }
                            if (genesisService) {
                                feature("Surround view", p.camera) { p.copy(camera = it) }
                                feature("Vehicle location", p.location) { p.copy(location = it) }
                            }
                            Text("Unsupported options are excluded from remote starts. Review saved schedules after changes.", color = Titanium, fontSize = 13.sp)
                        }
                        ProfileStep.PAINT -> {
                            val colors = sil?.paintsForYear(p.year)?.map { it.name to it.swatchColor }
                                ?: catalog.palette(p).map { it.name to (it.rgb or 0xFF000000.toInt()) }
                            val current = paint?.name ?: p.color
                            Text("Exterior paint · ${current.ifBlank { "Neutral" }}", color = Platinum)
                            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    val initialColor = paint?.swatchColor ?: catalog.colorArgb(p) ?: neutral.swatchColor
                                    val previous = paint
                                    sheet = ColorPickerRequest(title = "Custom exterior paint", role = ColorPickerRole.PAINT,
                                        initialArgb = initialColor, swatches = colors.map { Color(it.second) },
                                        onPreview = { if (sil != null) paint = customGenesisPaint(it) else profile = p.copy(color = formatHexRgb(it)) },
                                        onRevert = { paint = previous; profile = p })
                                }) { Text("Custom", color = accent) }
                                colors.forEach { (name, argb) ->
                                    Box(Modifier.size(48.dp).semantics { contentDescription = name; selected = current == name }
                                        .clickable {
                                            if (sil != null) paint = GENESIS_PAINTS.first { it.name == name } else profile = p.copy(color = name)
                                        }.padding(6.dp).border(if (current == name) 3.dp else 1.dp,
                                            if (current == name) accent else Titanium, CircleShape).padding(4.dp).background(Color(argb), CircleShape))
                                }
                            }
                            if (id != null) {
                                field("Nickname (optional)", nickname) { nickname = it }
                                TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text(if (photo == null) "Choose vehicle photo" else "Replace photo", color = accent) }
                                if (photo != null) TextButton(onClick = { photo = null; photoError = false }) { Text("Use vehicle artwork", color = Silver) }
                                if (photoError) Text("Photo access unavailable. Choose a local file or use vehicle artwork.", color = accent)
                            }
                        }
                    }
                }
            }
            if (conflict) Text("Powertrain differs from the connected service. Review vehicle identity.", color = accent)
            val next = setup && step != ProfileStep.PAINT
            val done = !setup && step != ProfileStep.SUMMARY
            Button(enabled = valid && (!conflict || done), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 48.dp),
                onClick = {
                    when {
                        next -> step = ProfileStep.entries[step.ordinal + 1]
                        done -> step = ProfileStep.SUMMARY
                        else -> commit()
                    }
                }) { Text(when { next -> "Continue"; done -> "Done"; id == null -> "Preview vehicle"; else -> "Save vehicle" }) }
        }
        sheet?.let { request -> MobileColorPickerSheet(request = request, accent = accent, onDismiss = { revert ->
            if (revert) request.onRevert(request.initialArgb)
            sheet = null
        }) }
    }
}
