package org.opengenesis.owner

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.opengenesis.core.Vehicle

@Composable
internal fun GarageMenu(
    active: Vehicle, fleet: List<Vehicle>, mode: String, close: () -> Unit,
    switch: (Vehicle) -> Unit, refresh: () -> Unit, connect: () -> Unit, changed: () -> Unit
) {
    val context = LocalContext.current
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val book = remember { GarageBook(context) }
    val prefs = book.prefs
    var screen by remember { mutableStateOf(mode) }
    var selected by remember { mutableStateOf<Vehicle?>(null) }
    var nickname by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    val rows = remember(fleet, revision) { fleet.sortedBy { prefs.getInt("order${it.id}", Int.MAX_VALUE) } }
    fun update() { revision++; changed() }
    val car = selected
    var custom by remember { mutableStateOf(false) }
    if (custom && car != null) {
        CustomProfileDialog(car, book, { custom = false }) { update(); close() }
        return
    }
    var artError by remember { mutableStateOf(false) }
    var paintPicker by remember(car?.id) { mutableStateOf<ColorPickerRequest?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && car != null) {
            artError = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prefs.edit().putString("art${car.id}", uri.toString()).apply()
            }.isFailure
        }
    }
    if (screen == "Garage") {
        val visibleRows = rows.filterNot { book.hidden(it.id) }
        DropdownMenu(
            expanded = true,
            onDismissRequest = close,
            containerColor = Color(0xFF121418),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.22f)),
            modifier = Modifier.width(326.dp).heightIn(max = 420.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("MY GARAGE", color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "${visibleRows.size} ${if (visibleRows.size == 1) "Vehicle" else "Vehicles"}",
                        color = Titanium,
                        fontSize = 11.sp
                    )
                    Text(
                        "Close",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(TrackRadius)
                            .clickable(onClick = close)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
            visibleRows.forEach { item ->
                val snap = remember(item.id) { PreWarmStore(CarContext(context, item.id)).loadWidgetSnapshot() }
                val isCurrent = item.id == active.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .then(
                            if (isCurrent) Modifier.luxButtonSurface(appearance, active = true, radiusDp = 10.dp)
                            else Modifier.clip(appearance.cardRadius)
                        )
                        .clickable { close(); if (!isCurrent) switch(item) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = vehicleArtwork(item.id, 160),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(56.dp, 34.dp)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val odo = book.odometer(item.id) ?: item.odometerMiles
                        Text("${book.vinLabel(item)} · ${book.service(item.id).make} · ${book.accountLabel(item.id)}", color = Titanium, fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                book.name(item),
                                color = Platinum,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (odo != null) {
                                Text(
                                    units.formatOdometer(odo),
                                    color = Titanium,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                        val summary = if (book.conflict(item.id)) listOf("Review vehicle profile") else listOfNotNull(
                            snap.rangeMiles?.let { units.formatDist(it) },
                            snap.battery?.let { "$it%" },
                            when {
                                snap.charging -> "Charging"
                                snap.climateOn -> "Climate"
                                snap.locked == true -> "Locked"
                                snap.locked == false -> "Unlocked"
                                else -> null
                            }
                        )
                        Text(
                            if (summary.isEmpty()) "No saved report" else summary.joinToString(" · "),
                            color = if (snap.charging || snap.climateOn) accent else Titanium,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isCurrent) {
                        CheckGlyph(color = accent, size = 14.dp)
                    }
                }
            }
            HorizontalDivider(color = accent.copy(alpha = 0.12f), modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Accounts",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(TrackRadius).clickable { close(); connect() }.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                Text(
                    "Manage",
                    color = Silver,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(TrackRadius).clickable { screen = "Manage garage" }.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
        return
    }
    val setup = mode == "Set up garage"
    fun dismiss() {
        if (setup) prefs.edit().putBoolean("skipSetup${active.id}", true).apply()
        close()
    }
    AlertDialog(onDismissRequest = ::dismiss, containerColor = Color(0xFF131519), titleContentColor = Platinum,
        textContentColor = Silver, shape = PanelRadius, title = { Text(if (car != null && screen != "Remove vehicle?") book.vinLabel(car) else screen, fontWeight = FontWeight.Medium) }, confirmButton = {
            if (car != null && screen != "Remove vehicle?") {
                TextButton(onClick = { selected = null }) { Text("Back", color = accent) }
            }
            TextButton(onClick = ::dismiss) { Text(if (setup) "Skip for now" else "Close", color = accent) }
        }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                @Composable fun option(label: String, action: () -> Unit) {
                    Text(label, color = accent, modifier = Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = 10.dp))
                }
                when {
                    screen == "Remove vehicle?" && car != null -> {
                        Text("Remove ${book.name(car)} from this device? Local schedules, timers and widget links will be cleared. Service enrollment stays unchanged. Commands already sent may still complete.")
                        option("Remove from Garage") { book.remove(car.id); update(); close() }
                    }
                    screen == "Add vehicle" -> {
                        Text("Enrolled vehicles")
                        rows.forEach { item ->
                            if (book.hidden(item.id)) option("＋ Restore ${book.vinLabel(item)}") {
                                book.register(item); update(); close(); switch(item)
                            } else Text("${book.name(item)}  ·  Added")
                        }
                        option("Refresh enrolled vehicles") { close(); refresh() }
                        option("Accounts & services") { close(); connect() }
                    }
                    car != null -> {
                        var draft by remember(car.id) { mutableStateOf(book.appearance(car.id)) }
                        val activeSil = draft.model
                        val activeYear = draft.year
                        val activePaint = draft.paint
                        val enrolledEv = book.enrolledEv(car.id)
                        val conflict = draft.conflictsWith(enrolledEv)
                        var preview by remember(car.id) { mutableStateOf<GarageAppearance?>(null) }
                        preview?.let { VehiclePreview(it) { preview = null } }
                        var showAllPaints by remember(car.id, activeYear) { mutableStateOf(false) }
                        val carOdo = remember(car.id, car.odometerMiles, revision) {
                            book.odometer(car.id) ?: car.odometerMiles
                        }
                        Text(book.name(car), color = Platinum, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .luxCardSurface(appearance, radiusDp = 9.dp)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("ODOMETER", color = Titanium, fontSize = 10.sp, letterSpacing = 1.1.sp)
                                Text(
                                    carOdo?.let { units.formatOdometer(it) } ?: "Not reported yet",
                                    color = if (carOdo != null) Platinum else Titanium,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                            if (carOdo != null) {
                                Text(
                                    "Live telemetry",
                                    color = Titanium,
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                        Text("${book.service(car.id).label} · ${book.accountLabel(car.id)}", color = Silver)
                        option("Make, model, trim & equipment") { custom = true }
                        if (book.service(car.id) == Service.GENESIS && draft.custom != null) {
                            option("Choose from the Genesis catalog") { draft = GarageAppearance(null, null, null) }
                        }
                        if (book.service(car.id) == Service.GENESIS && draft.custom == null) {
                        Text("Genesis artwork · Live controls follow this VIN.", fontSize = 12.sp)
                        OutlinedTextField(nickname, { nickname = it.take(32) }, singleLine = true,
                            label = { Text("Nickname") }, colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent, unfocusedBorderColor = Hairline,
                                focusedLabelColor = accent, unfocusedLabelColor = Titanium,
                                focusedTextColor = Platinum, unfocusedTextColor = Platinum))
                        Text("1   Model and variant", color = Platinum, fontSize = 13.sp)
                        GenesisModelSilhouette.entries.chunked(3).forEach { chunk ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunk.forEach { model ->
                                    val sel = model == activeSil
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (sel) accent else Color(0xFF1A1D22))
                                            .clickable {
                                                draft = draft.chooseModel(model)
                                            }
                                            .padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            model.shortLabel,
                                            color = if (sel) appearance.accentForeground else Silver,
                                            fontSize = 10.sp,
                                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        if (activeSil != null) {
                            if (enrolledEv == null) {
                                Text("Powertrain unverified. Open this VIN to check available features.", color = Silver, fontSize = 12.sp)
                            }
                            if (conflict) {
                                Text("Powertrain mismatch. This VIN reports ${if (enrolledEv == true) "an EV" else "a gasoline vehicle"}. You can explore this model in preview only.", color = accent)
                            }
                            Text("2   Model year", color = Platinum, fontSize = 13.sp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                activeSil.years.forEach { yr ->
                                    val sel = yr == activeYear
                                    Box(
                                        modifier = Modifier
                                            .height(26.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (sel) accent else Color(0xFF181B20))
                                            .clickable {
                                                draft = draft.chooseYear(yr)
                                            }
                                            .padding(horizontal = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            yr.toString(),
                                            color = if (sel) appearance.accentForeground else Silver,
                                            fontSize = 11.sp,
                                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            }

                            if (activeYear != null) {
                                val paintChoices = if (showAllPaints) GENESIS_PAINTS else activeSil.paintsForYear(activeYear)
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        activePaint?.let { "${it.name} · ${it.finish}" } ?: "3   Exterior paint",
                                        color = Platinum,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        if (showAllPaints) "Year colors" else "All ${GENESIS_PAINTS.size}",
                                        color = accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(TrackRadius)
                                            .clickable { showAllPaints = !showAllPaints }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                paintChoices.chunked(6).forEach { swatchRow ->
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        swatchRow.forEach { paint ->
                                            val sel = paint.code == activePaint?.code
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(paint.composeColor)
                                                    .border(
                                                        width = if (sel) 2.5.dp else 1.dp,
                                                        color = if (sel) accent else Color.White.copy(alpha = 0.24f),
                                                        shape = CircleShape
                                                    )
                                                    .semantics { contentDescription = paint.name }
                                                    .clickable { draft = draft.copy(paint = paint) }
                                            )
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        val originalPaint = activePaint
                                        val initialArgb = originalPaint?.swatchColor ?: 0xFF888F99.toInt()
                                        val request = ColorPickerRequest(
                                            title = "Custom Exterior Paint",
                                            role = ColorPickerRole.PAINT,
                                            initialArgb = initialArgb,
                                            swatches = paintChoices.map { it.composeColor },
                                            onPreview = { argb ->
                                                draft = draft.copy(paint = customGenesisPaint(argb))
                                            },
                                            onRevert = { draft = draft.copy(paint = originalPaint) }
                                        )
                                        paintPicker = request
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Custom color…", color = accent) }
                                Text("Pick any RGB color for a custom paint. It is saved with this vehicle.",
                                    color = Titanium, fontSize = 11.sp)
                                if (activePaint != null) {
                                    Image(
                                        painter = remember(activeSil, activePaint) {
                                            renderPaintedSilhouette(context.applicationContext, activeSil, activePaint)
                                        },
                                        contentDescription = "$activeYear ${activeSil.displayLabel} in ${activePaint.name}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxWidth().height(104.dp)
                                    )
                                    Text("$activeYear ${activeSil.displayLabel} · ${activePaint.name}", color = Platinum)
                                    if (prefs.contains("art${car.id}")) Text("Your custom image overrides this preview.")
                                    OutlinedButton(onClick = { preview = draft }, modifier = Modifier.fillMaxWidth()) {
                                        Text("Explore with sample data", color = accent)
                                    }
                                    Button(enabled = !conflict, onClick = {
                                        if (draft.conflictsWith(book.enrolledEv(car.id))) return@Button
                                        prefs.edit()
                                            .remove("custom${car.id}")
                                            .putString("silhouette${car.id}", activeSil.name)
                                            .putInt("year${car.id}", activeYear)
                                            .putString("paint${car.id}", activePaint.code)
                                            .putString("nick${car.id}", nickname.trim())
                                            .remove("skipSetup${car.id}")
                                            .apply()
                                        update()
                                        if (setup && rows.any { !book.hidden(it.id) && !book.appearance(it.id).complete })
                                            selected = null
                                        else close()
                                    }, modifier = Modifier.fillMaxWidth()) { Text("Save vehicle") }
                                }
                            }
                        }
                        }
                        HorizontalDivider()
                        Text("Garage options · changes apply immediately", color = Titanium, fontSize = 11.sp)
                        option("Choose vehicle image") { picker.launch(arrayOf("image/*")) }
                        if (artError) Text("Image unavailable. Try a local image.")
                        if (prefs.contains("art${car.id}")) option("Reset image") {
                            prefs.edit().remove("art${car.id}").apply(); update()
                        }
                        option("Use as default vehicle") {
                            prefs.edit().putString("default", car.id).apply()
                            update(); close()
                        }
                        val index = rows.indexOf(car)
                        if (index > 0) option("Move up") {
                            val ordered = rows.toMutableList()
                            ordered.add(index - 1, ordered.removeAt(index))
                            val edit = prefs.edit()
                            ordered.forEachIndexed { i, v -> edit.putInt("order${v.id}", i) }
                            edit.apply(); update(); selected = null
                        }
                        option("Move to top") {
                            val edit = prefs.edit()
                            (listOf(car) + rows.filterNot { it.id == car.id }).forEachIndexed { i, v -> edit.putInt("order${v.id}", i) }
                            edit.apply(); update(); selected = null
                        }
                        prefs.all.keys.filter { it.startsWith("widget:") }.sorted().forEach { key ->
                            option("Pin widget #${key.substringAfter(':')} to this vehicle") {
                                prefs.edit().putString(key, car.id).apply(); WidgetUpdater.refreshAll(context); close()
                            }
                        }
                        if (car.id == active.id) Text("Removing this vehicle returns you to My Garage.")
                        option("Remove from Garage") { screen = "Remove vehicle?" }
                    }
                    else -> {
                        Text("Choose a vehicle by the last four digits of its VIN.")
                        rows.filterNot { book.hidden(it.id) }.forEach { item ->
                            val odoText = (book.odometer(item.id) ?: item.odometerMiles)?.let { " · ${units.formatOdometer(it)}" }.orEmpty()
                            val defaultTag = if (prefs.getString("default", null) == item.id) " · Default" else ""
                            val action = if (book.appearance(item.id).complete) "Edit ${book.name(item)}" else "Set up vehicle"
                            option("${book.service(item.id).make} · ${book.accountLabel(item.id)}\n${book.vinLabel(item)} · $action" + odoText + defaultTag) {
                                selected = item
                                nickname = prefs.getString("nick${item.id}", "").orEmpty()
                            }
                        }
                        option("Accounts & services") { close(); connect() }
                        option("＋ Add vehicle") { screen = "Add vehicle" }
                        prefs.all.keys.filter { it.startsWith("widget:") }.sorted().forEach { key ->
                            option("Widget #${key.substringAfter(':')} · Follow active vehicle") {
                                prefs.edit().putString(key, "follow").apply(); WidgetUpdater.refreshAll(context); close()
                            }
                        }
                    }
                }
            }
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
