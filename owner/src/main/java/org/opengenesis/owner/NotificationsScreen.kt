package org.opengenesis.owner

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

internal fun formatMinutes12h(totalMins: Int): String {
    val m = ((totalMins % 1440) + 1440) % 1440
    val h24 = m / 60
    val min = m % 60
    val h12 = if (h24 % 12 == 0) 12 else h24 % 12
    val ampm = if (h24 >= 12) "PM" else "AM"
    return "$h12:${min.toString().padStart(2, '0')} $ampm"
}

internal fun notificationsSummaryText(prefs: AppPrefs, isEv: Boolean): String {
    val parts = buildList {
        if (prefs.doorUnlockAlert) add("Doors ${prefs.doorUnlockDelayMin}m")
        if (prefs.windowOpenAlert) add("Windows ${prefs.windowOpenDelayMin}m")
        if (isEv && prefs.plugInAlert) {
            val th = if (prefs.plugInThreshold > 90) "any" else "<${prefs.plugInThreshold}%"
            add("Plug-In ${formatMinutes12h(prefs.plugInMinutes)} ($th)")
        }
        if (prefs.guard12v) add("12V ${prefs.guard12vThreshold}%")
    }
    return if (parts.isEmpty()) "All guards off" else parts.take(3).joinToString(" · ")
}

@Composable
internal fun NotificationsScreen(
    d: Dashboard,
    prefs: AppPrefs,
    hasSavedCreds: Boolean,
    onBack: () -> Unit,
    onUpdatePrefs: (AppPrefs) -> Unit,
    onRequestBluetoothPermission: () -> Unit
) {
    val context = LocalContext.current
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val isEv = d.controls.charging
    var showBtPicker by remember { mutableStateOf(false) }

    val sliderColors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = Color(0xFF262A30),
        activeTickColor = Color.Transparent,
        inactiveTickColor = Color.Transparent
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(
            title = "Notifications & Guards",
            onBack = onBack,
            trailing = {
                Box(
                    modifier = Modifier
                        .clip(TrackRadius)
                        .clickable {
                            onUpdatePrefs(
                                prefs.copy(
                                    doorUnlockAlert = true,
                                    doorUnlockDelayMin = 10,
                                    doorUnlockRepeat = true,
                                    windowOpenAlert = true,
                                    windowOpenDelayMin = 10,
                                    windowOpenRepeat = true,
                                    alertWindows = true,
                                    alertTailgate = true,
                                    walkAwayLowEnergy = false,
                                    plugInAlert = false,
                                    plugInMinutes = 21 * 60,
                                    plugInThreshold = 50,
                                    scheduleAlerts = true,
                                    guard12v = true,
                                    guard12vThreshold = 65,
                                    guard12vAutoPause = true,
                                    notifyTpms = true,
                                    notifyFluidsFob = false,
                                    notifyWidgetConfirm = false
                                )
                            )
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Reset", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        )

        if (LocalPreviewProfile.current == null) {
            val access = LocalNotificationAccess.current
            if (!access.allowed) {
                Column(Modifier.fillMaxWidth().luxCardSurface(LocalAppearance.current).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Notifications blocked for this app", color = Color(0xFFFFBE65), fontWeight = FontWeight.Medium)
                    Text("Allow notifications to receive vehicle alerts, reminders and app updates. Automatic guards still work. You can turn off update notifications separately.", color = Silver, fontSize = 13.sp)
                    androidx.compose.material3.TextButton(onClick = access.enable) {
                        Text(if (access.canAsk) "Allow notifications" else "Open Android settings", color = accent)
                    }
                }
            }
            UpdatePreferences()
        }

        // 1. Security & Walk-Away (Cached · Zero wakes)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "SECURITY & WALK-AWAY",
                    color = Titanium,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Medium
                )
                Text("Cached · Zero wakes", color = MutedIcon, fontSize = 10.sp)
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
            ) {
                SettingsToggleRow(
                    title = "Doors left unlocked",
                    subtitle = "Alerts with Lock Now & Ignore after leaving or remote unlock",
                    checked = prefs.doorUnlockAlert,
                    enabled = hasSavedCreds,
                    onToggle = {
                        val nextOn = !prefs.doorUnlockAlert
                        if (nextOn) onRequestBluetoothPermission()
                        onUpdatePrefs(prefs.copy(doorUnlockAlert = nextOn))
                    }
                )
                if (prefs.doorUnlockAlert && hasSavedCreds) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val idx = SECURITY_REMINDER_INTERVALS.indexOf(prefs.doorUnlockDelayMin).coerceAtLeast(0)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Reminder interval", color = Silver, fontSize = 12.sp)
                            Text(
                                if (prefs.doorUnlockRepeat) "Every ${prefs.doorUnlockDelayMin} min · up to 3×"
                                else "After ${prefs.doorUnlockDelayMin} min · once",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Slider(
                            value = idx.toFloat(),
                            onValueChange = { v ->
                                val stop = SECURITY_REMINDER_INTERVALS[v.roundToInt().coerceIn(0, 3)]
                                if (stop != prefs.doorUnlockDelayMin) {
                                    onUpdatePrefs(prefs.copy(doorUnlockDelayMin = stop))
                                }
                            },
                            valueRange = 0f..3f,
                            steps = 2,
                            colors = sliderColors,
                            modifier = Modifier.fillMaxWidth().height(28.dp)
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            listOf("10m", "20m", "30m", "60m").forEach {
                                Text(it, color = MutedIcon, fontSize = 10.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                            }
                        }
                        LuxSegmentedControl(
                            items = listOf(false to "Notify once", true to "Repeat · up to 3×"),
                            selected = prefs.doorUnlockRepeat,
                            onSelect = { onUpdatePrefs(prefs.copy(doorUnlockRepeat = it)) },
                            height = 30.dp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                SettingsToggleRow(
                    title = "Windows & openings left open",
                    subtitle = "Alerts if windows, tailgate, hood, or doors stay open after leaving",
                    checked = prefs.windowOpenAlert,
                    enabled = hasSavedCreds,
                    onToggle = {
                        val nextOn = !prefs.windowOpenAlert
                        if (nextOn) onRequestBluetoothPermission()
                        onUpdatePrefs(prefs.copy(windowOpenAlert = nextOn))
                    }
                )
                if (prefs.windowOpenAlert && hasSavedCreds) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val idx = SECURITY_REMINDER_INTERVALS.indexOf(prefs.windowOpenDelayMin).coerceAtLeast(0)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Reminder interval", color = Silver, fontSize = 12.sp)
                            Text(
                                if (prefs.windowOpenRepeat) "Every ${prefs.windowOpenDelayMin} min · up to 3×"
                                else "After ${prefs.windowOpenDelayMin} min · once",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Slider(
                            value = idx.toFloat(),
                            onValueChange = { v ->
                                val stop = SECURITY_REMINDER_INTERVALS[v.roundToInt().coerceIn(0, 3)]
                                if (stop != prefs.windowOpenDelayMin) {
                                    onUpdatePrefs(prefs.copy(windowOpenDelayMin = stop))
                                }
                            },
                            valueRange = 0f..3f,
                            steps = 2,
                            colors = sliderColors,
                            modifier = Modifier.fillMaxWidth().height(28.dp)
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            listOf("10m", "20m", "30m", "60m").forEach {
                                Text(it, color = MutedIcon, fontSize = 10.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                            }
                        }
                        LuxSegmentedControl(
                            items = listOf(false to "Notify once", true to "Repeat · up to 3×"),
                            selected = prefs.windowOpenRepeat,
                            onSelect = { onUpdatePrefs(prefs.copy(windowOpenRepeat = it)) },
                            height = 30.dp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OpeningFilterTile(
                                title = "Windows open",
                                subtitle = "Incl. vented",
                                checked = prefs.alertWindows,
                                onToggle = { onUpdatePrefs(prefs.copy(alertWindows = !prefs.alertWindows)) },
                                modifier = Modifier.weight(1f)
                            )
                            OpeningFilterTile(
                                title = "Tailgate & hood",
                                subtitle = "Incl. ajar doors",
                                checked = prefs.alertTailgate,
                                onToggle = { onUpdatePrefs(prefs.copy(alertTailgate = !prefs.alertTailgate)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (prefs.anyWalkAwayEnabled && hasSavedCreds) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onRequestBluetoothPermission()
                                showBtPicker = true
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Paired car Bluetooth", color = Silver, fontSize = 13.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(prefs.carBluetoothName.ifBlank { "Auto (Genesis)" }, color = accent, fontSize = 12.sp)
                            ChevronGlyph(color = Titanium)
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                SettingsToggleRow(
                    title = if (isEv) "Low battery on park" else "Low fuel on park",
                    subtitle = "Reminder after leaving if parked below 20%",
                    checked = prefs.walkAwayLowEnergy,
                    enabled = hasSavedCreds,
                    onToggle = {
                        val nextOn = !prefs.walkAwayLowEnergy
                        if (nextOn) onRequestBluetoothPermission()
                        onUpdatePrefs(prefs.copy(walkAwayLowEnergy = nextOn))
                    }
                )
            }
        }

        // 2. Evening Plug-In (EV only)
        if (isEv) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "EVENING PLUG-IN",
                    color = Titanium,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .luxCardSurface(appearance)
                ) {
                    SettingsToggleRow(
                        title = "Evening Plug-In Guard",
                        subtitle = "Daily cached check if unplugged below threshold",
                        checked = prefs.plugInAlert,
                        enabled = hasSavedCreds,
                        onToggle = { onUpdatePrefs(prefs.copy(plugInAlert = !prefs.plugInAlert)) }
                    )
                    if (prefs.plugInAlert && hasSavedCreds) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Time slider: 5:00 PM (1020) -> 11:30 PM (1410) in 15m steps (26 steps)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Check time", color = Silver, fontSize = 12.sp)
                                    Text(
                                        formatMinutes12h(prefs.plugInMinutes),
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                                Slider(
                                    value = prefs.plugInMinutes.toFloat(),
                                    onValueChange = { v ->
                                        val snapped = ((v / 15f).roundToInt() * 15).coerceIn(17 * 60, 23 * 60 + 30)
                                        if (snapped != prefs.plugInMinutes) {
                                            onUpdatePrefs(prefs.copy(plugInMinutes = snapped))
                                        }
                                    },
                                    valueRange = (17 * 60).toFloat()..(23 * 60 + 30).toFloat(),
                                    steps = 25,
                                    colors = sliderColors,
                                    modifier = Modifier.fillMaxWidth().height(28.dp)
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    listOf("5:00 PM", "8:30 PM", "11:30 PM").forEach {
                                        Text(it, color = MutedIcon, fontSize = 10.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                                    }
                                }
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                            // Threshold slider: 20%..90% in 5% steps, 95 = Any unplugged
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Alert threshold", color = Silver, fontSize = 12.sp)
                                    Text(
                                        if (prefs.plugInThreshold > 90) "Any unplugged" else "Below ${prefs.plugInThreshold}%",
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                                Slider(
                                    value = prefs.plugInThreshold.toFloat(),
                                    onValueChange = { v ->
                                        val snapped = ((v / 5f).roundToInt() * 5).coerceIn(20, 95)
                                        if (snapped != prefs.plugInThreshold) {
                                            onUpdatePrefs(prefs.copy(plugInThreshold = snapped))
                                        }
                                    },
                                    valueRange = 20f..95f,
                                    steps = 14,
                                    colors = sliderColors,
                                    modifier = Modifier.fillMaxWidth().height(28.dp)
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    listOf("20%", "55%", "Any").forEach {
                                        Text(it, color = MutedIcon, fontSize = 10.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Climate & Schedules
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "CLIMATE & SCHEDULES",
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
            ) {
                SettingsToggleRow(
                    title = "Schedule & timer alerts",
                    subtitle = "Notify when weekly schedules or delayed timers trigger",
                    checked = prefs.scheduleAlerts,
                    enabled = true,
                    onToggle = { onUpdatePrefs(prefs.copy(scheduleAlerts = !prefs.scheduleAlerts)) }
                )
            }
        }

        // 4. Vehicle Health (Passive — zero extra wakes)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "VEHICLE HEALTH",
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
            ) {
                SettingsToggleRow(
                    title = "12V Auxiliary Battery Guard",
                    subtitle = "Alerts when 12V battery drops below threshold",
                    checked = prefs.guard12v,
                    enabled = true,
                    onToggle = { onUpdatePrefs(prefs.copy(guard12v = !prefs.guard12v)) }
                )
                if (prefs.guard12v) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Alert below", color = Silver, fontSize = 12.sp)
                            Text(
                                "Below ${prefs.guard12vThreshold}%",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Slider(
                            value = prefs.guard12vThreshold.toFloat(),
                            onValueChange = { v ->
                                val snapped = ((v / 5f).roundToInt() * 5).coerceIn(50, 75)
                                if (snapped != prefs.guard12vThreshold) {
                                    onUpdatePrefs(prefs.copy(guard12vThreshold = snapped))
                                }
                            },
                            valueRange = 50f..75f,
                            steps = 4,
                            colors = sliderColors,
                            modifier = Modifier.fillMaxWidth().height(28.dp)
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            listOf("50%", "65%", "75%").forEach {
                                Text(it, color = MutedIcon, fontSize = 10.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                            }
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                    SettingsToggleRow(
                        title = "Auto-pause background guards",
                        subtitle = "Protects 12V battery while below threshold",
                        checked = prefs.guard12vAutoPause,
                        enabled = true,
                        onToggle = { onUpdatePrefs(prefs.copy(guard12vAutoPause = !prefs.guard12vAutoPause)) }
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                SettingsToggleRow(
                    title = "Tire pressure warning",
                    subtitle = "Vehicle TPMS warning lamp · 24h cooldown",
                    checked = prefs.notifyTpms,
                    enabled = true,
                    onToggle = { onUpdatePrefs(prefs.copy(notifyTpms = !prefs.notifyTpms)) }
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                SettingsToggleRow(
                    title = "Key fob & fluids low",
                    subtitle = "Washer, brake & smart key · 24h cooldown",
                    checked = prefs.notifyFluidsFob,
                    enabled = true,
                    onToggle = { onUpdatePrefs(prefs.copy(notifyFluidsFob = !prefs.notifyFluidsFob)) }
                )
            }
        }

        // 5. Widgets
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "WIDGETS",
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
            ) {
                SettingsToggleRow(
                    title = "Widget confirmations",
                    subtitle = "Notify after widget lock or climate commands",
                    checked = prefs.notifyWidgetConfirm,
                    enabled = true,
                    onToggle = { onUpdatePrefs(prefs.copy(notifyWidgetConfirm = !prefs.notifyWidgetConfirm)) }
                )
            }
        }
    }

    if (showBtPicker) {
        val devices = remember {
            val hasPerm = Build.VERSION.SDK_INT < 31 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) emptyList()
            else try {
                val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                bm?.adapter?.bondedDevices?.map { (it.name ?: "Bluetooth Device") to it.address }
                    ?.sortedBy { it.first } ?: emptyList()
            } catch (_: SecurityException) {
                emptyList()
            }
        }
        AlertDialog(
            onDismissRequest = { showBtPicker = false },
            containerColor = Color(0xFF131519),
            titleContentColor = Platinum,
            textContentColor = Silver,
            shape = PanelRadius,
            title = { Text("Select car Bluetooth", fontWeight = FontWeight.Medium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .luxButtonSurface(appearance, active = prefs.carBluetoothAddress.isBlank(), radiusDp = 8.dp)
                            .clickable {
                                onUpdatePrefs(prefs.copy(carBluetoothAddress = "", carBluetoothName = ""))
                                showBtPicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text("Auto-match Genesis vehicle", color = Platinum, fontSize = 13.sp)
                    }
                    if (devices.isEmpty()) {
                        Text(
                            "No paired Bluetooth devices readable. Grant Nearby Devices permission if needed.",
                            color = Titanium,
                            fontSize = 12.sp
                        )
                    } else {
                        devices.take(8).forEach { (btName, btAddr) ->
                            val selected = prefs.carBluetoothAddress == btAddr
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .luxButtonSurface(appearance, active = selected, radiusDp = 8.dp)
                                    .clickable {
                                        onUpdatePrefs(prefs.copy(carBluetoothAddress = btAddr, carBluetoothName = btName))
                                        showBtPicker = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(btName, color = if (selected) accent else Platinum, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBtPicker = false }) { Text("Close", color = accent) }
            }
        )
    }
}

@Composable
private fun OpeningFilterTile(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    Row(
        modifier = modifier
            .luxButtonSurface(appearance, active = checked, radiusDp = 9.dp)
            .tactileClickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                title,
                color = if (checked) Platinum else Titanium,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                color = if (checked) accent else MutedIcon,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (checked) accent else Color.White.copy(alpha = 0.05f)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) CheckGlyph(color = appearance.accentForeground, size = 10.dp)
        }
    }
}

internal data class NotificationAccess(
    val allowed: Boolean = true,
    val updatesAllowed: Boolean = true,
    val introduced: Boolean = false,
    val canAsk: Boolean = false,
    val dismiss: () -> Unit = {},
    val enable: () -> Unit = {}
) {
    val showIntro get() = !allowed && canAsk && !introduced
    val updateChannelBlocked get() = allowed && !updatesAllowed
}

internal val LocalNotificationAccess = androidx.compose.runtime.compositionLocalOf { NotificationAccess() }
