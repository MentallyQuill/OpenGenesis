package org.opengenesis.owner

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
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
    var revision by remember { mutableIntStateOf(0) }
    val rows = remember(fleet, revision) { fleet.sortedBy { prefs.getInt("order${it.id}", Int.MAX_VALUE) } }
    fun update() { revision++; changed() }
    val car = selected
    if (car != null) {
        VehicleEditor(car, book, { selected = null }) {
            update()
            close()
            if (car.id != active.id) switch(car)
        }
        return
    }
    if (screen == "Garage") {
        val available = rows.filterNot { book.hidden(it.id) || book.shelved(it.id) }
        val visibleRows = available.filter { book.appearance(it.id).complete }
        val pending = available.size - visibleRows.size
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
                    if (pending > 0) "Manage garage · $pending new" else "Manage garage",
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
    GarageDialog(onDismissRequest = ::dismiss) {
        Column(Modifier.fillMaxSize().appBackdrop(appearance).verticalScroll(rememberScrollState())
            .padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("My Garage", color = Platinum, fontSize = 24.sp)
                TextButton(onClick = ::dismiss) { Text(if (setup) "Skip for now" else "Close", color = accent) }
            }
            GarageRows(rows, book, active.id, ::update, open = {
                close()
                if (it.id != active.id) switch(it)
            }, edit = { selected = it })
            TextButton(onClick = { close(); connect() }) { Text("Accounts & Services  ›", color = accent) }
            TextButton(onClick = { close(); refresh() }) { Text("Refresh enrolled vehicles", color = Silver) }
        }
    }
}

internal fun GarageBook.identityLine(car: Vehicle, units: UnitPrefs) = listOfNotNull(
    vinLabel(car), (odometer(car.id) ?: car.odometerMiles)?.let(units::formatOdometer), accountLabel(car.id)
).joinToString(" · ")

@Composable
internal fun GarageRows(
    cars: List<Vehicle>, book: GarageBook, activeId: String?, changed: () -> Unit,
    open: (Vehicle) -> Unit, edit: (Vehicle) -> Unit
) {
    val accent = LocalAppearance.current.accent
    val prefs = book.prefs
    val context = LocalContext.current
    val units = LocalUnits.current
    var revision by remember { mutableIntStateOf(0) }
    val visible = remember(cars, revision) { cars.filterNot { book.hidden(it.id) || book.shelved(it.id) }
        .sortedBy { prefs.getInt("order${it.id}", Int.MAX_VALUE) } }
    val (ready, pending) = visible.partition { book.appearance(it.id).complete }
    fun refresh() { revision++; changed() }
    fun move(from: Int, to: Int) {
        if (from !in ready.indices || to !in ready.indices || from == to) return
        val order = ready.toMutableList()
        order.add(to, order.removeAt(from))
        val editor = prefs.edit()
        order.forEachIndexed { index, item -> editor.putInt("order${item.id}", index) }
        editor.apply()
        refresh()
    }
    if (ready.size > 1) {
        Text("Open on startup", color = Platinum, fontSize = 14.sp)
        LuxSegmentedControl(
            items = listOf("default" to "Default", "active" to "Last used", "ask" to "Ask me"),
            selected = prefs.getString("startupVehicle", if (Vault(context).loadPrefs().autoSelectVehicle) "default" else "ask") ?: "default",
            onSelect = { prefs.edit().putString("startupVehicle", it).apply(); refresh() },
            modifier = Modifier.fillMaxWidth()
        )
    }
    if (ready.isNotEmpty()) Text("MY VEHICLES", color = Titanium, fontSize = 12.sp)
    ready.forEachIndexed { index, car ->
        key(car.id) {
            var menu by remember { mutableStateOf(false) }
            var widgets by remember { mutableStateOf(false) }
            var drag by remember { mutableFloatStateOf(0f) }
            var height by remember { mutableIntStateOf(1) }
            val id = car.id
            Row(Modifier.fillMaxWidth().onSizeChanged { height = it.height }.zIndex(if (drag == 0f) 0f else 1f)
                .offset { IntOffset(0, drag.roundToInt()) }.luxCardSurface(LocalAppearance.current).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (ready.size > 1) Text("⠿", color = Titanium, fontSize = 24.sp, modifier = Modifier
                    .semantics {
                        contentDescription = "Reorder ${book.name(car)}"
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction("Move up") { move(index, index - 1); true })
                            if (index < ready.lastIndex) add(CustomAccessibilityAction("Move down") { move(index, index + 1); true })
                        }
                    }.pointerInput(ready, index) {
                        detectVerticalDragGestures(onDragCancel = { drag = 0f }, onDragEnd = {
                            move(index, (index + (drag / height.coerceAtLeast(1)).roundToInt()).coerceIn(ready.indices))
                            drag = 0f
                        }) { change, dy -> change.consume(); drag += dy }
                    }.padding(10.dp))
                Column(Modifier.weight(1f).clickable { open(car) }.padding(6.dp)) {
                    Image(vehicleArtwork(id, 320), null, Modifier.fillMaxWidth().height(62.dp))
                    Text(book.name(car), color = Platinum, fontWeight = FontWeight.Medium)
                    Text(book.identityLine(car, units), color = Silver, fontSize = 12.sp)
                    if (prefs.getString("default", null) == id) Text("Default", color = accent, fontSize = 12.sp)
                }
                Box {
                    IconButton(onClick = { menu = true; widgets = false }, modifier = Modifier.semantics {
                        contentDescription = "Options for ${book.name(car)}"
                    }) { Text("•••", color = accent) }
                    DropdownMenu(menu, { menu = false }) {
                        @Composable fun action(label: String, run: () -> Unit) {
                            DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; run() })
                        }
                        val keys = prefs.all.keys.filter { it.startsWith("widget:") }.sorted()
                        if (widgets) keys.forEach { k ->
                            val pinned = prefs.getString(k, null) == id
                            action("Widget #${k.substringAfter(':')} · " + if (pinned) "Follow active vehicle" else "Pin here") {
                                prefs.edit().putString(k, if (pinned) "follow" else id).apply()
                                WidgetUpdater.refreshAll(context)
                            }
                        } else {
                            action("Edit vehicle") { edit(car) }
                            if (ready.size > 1 && prefs.getString("default", null) != id) action("Set as default") {
                                prefs.edit().putString("default", id).apply(); refresh()
                            }
                            if (keys.isNotEmpty()) DropdownMenuItem(text = { Text("Assign widgets") }, onClick = { widgets = true })
                            if (id != activeId) action("Hide from Garage") {
                                prefs.edit().putBoolean("shelved$id", true).apply(); refresh()
                            }
                        }
                    }
                }
            }
        }
    }
    if (pending.isNotEmpty()) {
        Text("AWAITING SETUP", color = Titanium, fontSize = 12.sp)
        Text("Match the last four digits of your VIN to your vehicle.", color = Silver, fontSize = 13.sp)
        pending.forEach { car ->
            val skipped = prefs.getBoolean("skipSetup${car.id}", false)
            Column(Modifier.fillMaxWidth().luxCardSurface(LocalAppearance.current).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(book.identityLine(car, units), color = Platinum)
                Text(if (skipped) "Setup optional · open when ready" else "Set up this VIN", color = Silver, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { edit(car) }) { Text("Configure", color = accent) }
                    if (skipped) TextButton(onClick = { open(car) }) { Text("Open vehicle", color = accent) }
                    else TextButton(onClick = {
                        prefs.edit().putBoolean("skipSetup${car.id}", true).apply()
                        refresh()
                        open(car)
                    }) { Text("Skip for now", color = Silver) }
                }
            }
        }
    }
    val hidden = cars.filter { book.shelved(it.id) && !book.hidden(it.id) }
    if (hidden.isNotEmpty()) {
        var show by remember { mutableStateOf(false) }
        TextButton(onClick = { show = !show }) { Text("Hidden vehicles (${hidden.size})", color = Silver) }
        if (show) {
            Text("Hiding keeps schedules and widget links active.", color = Silver)
            hidden.forEach { car ->
                TextButton(onClick = { prefs.edit().remove("shelved${car.id}").apply(); refresh() }) {
                    Text("Show ${book.identityLine(car, units)}", color = accent)
                }
            }
        }
    }
}
