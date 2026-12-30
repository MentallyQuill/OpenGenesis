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
    var artError by remember { mutableStateOf(false) }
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
                        painter = vehicleArtwork(item.id, 160, vehicleName = item.name),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(56.dp, 34.dp)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val odo = book.odometer(item.id) ?: item.odometerMiles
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
                        val summary = listOfNotNull(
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
                    "＋ Add Vehicle",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(TrackRadius).clickable { screen = "Add vehicle" }.padding(horizontal = 4.dp, vertical = 4.dp)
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
    AlertDialog(onDismissRequest = close, containerColor = Color(0xFF131519), titleContentColor = Platinum,
        textContentColor = Silver, shape = PanelRadius, title = { Text(screen, fontWeight = FontWeight.Medium) }, confirmButton = {
            TextButton(onClick = close) { Text("Done", color = accent) }
        }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                @Composable fun option(label: String, action: () -> Unit) {
                    Text(label, color = accent, modifier = Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = 10.dp))
                }
                when {
                    screen == "Remove vehicle?" && car != null -> {
                        Text("Remove ${book.name(car)} from this device? Local schedules, timers and widget links will be cleared. Genesis enrollment stays unchanged. Commands already sent may still complete.")
                        option("Remove from Garage") { book.remove(car.id); update(); close() }
                    }
                    screen == "Add vehicle" -> {
                        Text("Enrolled vehicles")
                        rows.forEach { item ->
                            if (book.hidden(item.id)) option("＋ Restore ${book.stripVin(item.name)}") {
                                book.register(item); update(); close(); switch(item)
                            } else Text("${book.name(item)}  ·  Added")
                        }
                        option("Refresh enrolled vehicles") { close(); refresh() }
                        option("Connect another account") { close(); connect() }
                    }
                    car != null -> {
                        var revealVin by remember(car.id) { mutableStateOf(false) }
                        val vinLast4 = remember(car.id) { book.vinLast4(car) }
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
                        if (vinLast4 != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .luxCardSurface(appearance, radiusDp = 9.dp)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("VIN", color = Titanium, fontSize = 11.sp)
                                    Text(
                                        if (revealVin) "•••••••••••••$vinLast4" else "•••••••••••••••••",
                                        color = if (revealVin) accent else Color(0xFF6B717A),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .height(30.dp)
                                        .luxButtonSurface(appearance, active = revealVin, radiusDp = 7.dp)
                                        .clickable { revealVin = !revealVin }
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    EyeGlyph(
                                        visible = revealVin,
                                        color = if (revealVin) accent else Silver,
                                        size = 15.dp
                                    )
                                    Text(
                                        if (revealVin) "Hide" else "Show",
                                        color = if (revealVin) accent else Silver,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                        OutlinedTextField(nickname, { nickname = it.take(32) }, singleLine = true,
                            label = { Text("Nickname") }, colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent, unfocusedBorderColor = Hairline,
                                focusedLabelColor = accent, unfocusedLabelColor = Titanium,
                                focusedTextColor = Platinum, unfocusedTextColor = Platinum))
                        Image(
                            painter = vehicleArtwork(car.id, vehicleName = car.name),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(104.dp)
                        )
                        val activeSil = remember(car.id, revision) {
                            prefs.getString("silhouette${car.id}", null)
                                ?.let { n -> GenesisModelSilhouette.entries.firstOrNull { it.name == n } }
                                ?: detectGenesisSilhouette(car.name)
                        }
                        val activeYear = remember(car.id, activeSil, revision) {
                            val savedYr = prefs.getInt("year${car.id}", -1)
                            if (savedYr in activeSil.years) savedYr else activeSil.years.last()
                        }
                        var showAllPaints by remember(car.id) { mutableStateOf(false) }
                        val activePaint = remember(car.id, activeSil, revision) {
                            findGenesisPaint(prefs.getString("paint${car.id}", null) ?: activeSil.defaultPaint)
                        }
                        val paintChoices = remember(activeSil, activeYear, showAllPaints) {
                            if (showAllPaints) GENESIS_PAINTS else activeSil.paintsForYear(activeYear)
                        }

                        Text("Genesis Model (All 9 GCS Models)", color = Titanium, fontSize = 11.sp)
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
                                                val nextYr = if (activeYear in model.years) activeYear else model.years.last()
                                                val nextYearPaints = model.paintsForYear(nextYr)
                                                val nextPaint = if (nextYearPaints.any { it.code == activePaint.code }) activePaint.code else model.defaultPaint
                                                prefs.edit()
                                                    .putString("silhouette${car.id}", model.name)
                                                    .putInt("year${car.id}", nextYr)
                                                    .putString("paint${car.id}", nextPaint)
                                                    .apply()
                                                update()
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

                        // Model Year chips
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
                                            val nextPaints = activeSil.paintsForYear(yr)
                                            val edit = prefs.edit().putInt("year${car.id}", yr)
                                            if (!showAllPaints && nextPaints.none { it.code == activePaint.code } && nextPaints.isNotEmpty()) {
                                                edit.putString("paint${car.id}", nextPaints.first().code)
                                            }
                                            edit.apply()
                                            update()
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

                        // Exterior Paint Swatches (all supported factory Genesis paints)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${activePaint.name} · ${activePaint.finish}",
                                color = Platinum,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                if (showAllPaints) "Year colors" else "All 22",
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
                                    val sel = paint.code == activePaint.code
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
                                            .clickable {
                                                prefs.edit().putString("paint${car.id}", paint.code).apply()
                                                update()
                                            }
                                    )
                                }
                            }
                        }
                        option("Choose vehicle image") { picker.launch(arrayOf("image/*")) }
                        if (artError) Text("Image unavailable. Try a local image.")
                        if (prefs.contains("art${car.id}")) option("Reset image") {
                            prefs.edit().remove("art${car.id}").apply(); update()
                        }
                        option("Save nickname") {
                            prefs.edit().putString("nick${car.id}", nickname.trim()).apply(); update(); close()
                        }
                        option("Use as default vehicle") {
                            prefs.edit().putString("default", car.id).apply()
                            Vault(CarContext(context, car.id)).loadCredentials()?.let { Vault(context).saveCredentials(it) }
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
                        if (car.id == active.id) Text("Removing the active vehicle returns you to sign-in.")
                        option("Remove from Garage") { screen = "Remove vehicle?" }
                    }
                    else -> {
                        rows.filterNot { book.hidden(it.id) }.forEach { item ->
                            val odoText = (book.odometer(item.id) ?: item.odometerMiles)?.let { " · ${units.formatOdometer(it)}" }.orEmpty()
                            val defaultTag = if (prefs.getString("default", null) == item.id) " · Default" else ""
                            option(book.name(item) + odoText + defaultTag) {
                                selected = item
                                nickname = prefs.getString("nick${item.id}", "").orEmpty()
                            }
                        }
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
}
