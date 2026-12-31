package org.opengenesis.owner

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.opengenesis.core.*
import java.time.Instant

internal fun Report.efficiencyRange(drive: Drive) =
    if (drive.isHybrid) fuelRangeMiles else rangeMiles

internal fun GarageAppearance.conflictsWith(enrolledEv: Boolean?): Boolean {
    if (enrolledEv == null) return false
    val drive = ownerProfile?.drive
    return when {
        drive != null && drive != Drive.UNKNOWN -> (drive == Drive.EV) != enrolledEv
        model != null -> model.isEvDefault != enrolledEv
        else -> false
    }
}

internal fun GarageAppearance.capacityModel(controls: Controls): String =
    if (controls.supported && complete && !conflictsWith(controls.ev))
        ownerProfile?.model?.takeIf { it.isNotBlank() } ?: model?.displayLabel ?: controls.modelCode
    else controls.modelCode

internal fun Controls.permits(action: Remote): Boolean = supported && when (action) {
    Remote.LOCK, Remote.UNLOCK -> locks
    Remote.START, Remote.STOP -> climate
    Remote.CHARGE_START, Remote.CHARGE_STOP -> charging && (ev || drive == Drive.PHEV)
    Remote.LIGHTS, Remote.HORN_LIGHTS -> service == Service.GENESIS
}

internal val Drive.isHybrid get() = this == Drive.HEV || this == Drive.PHEV

internal fun Drive.lowEnergyLabels(fuel: Int?, battery: Int?) = buildList {
    if ((isHybrid || this@lowEnergyLabels == Drive.GAS || this@lowEnergyLabels == Drive.DIESEL) &&
        fuel != null && fuel in 0..19) add("Low fuel · $fuel%")
    if ((this@lowEnergyLabels == Drive.EV || this@lowEnergyLabels == Drive.PHEV) &&
        battery != null && battery in 0..19) add("Low battery · $battery%")
}

internal fun Controls.rangeDestination() = when {
    drive.isHybrid -> SubScreen.HYBRID
    supported && ev && charging -> SubScreen.CHARGING
    else -> SubScreen.EFFICIENCY
}

internal fun Controls.efficiencyParent() =
    rangeDestination().takeUnless { it == SubScreen.EFFICIENCY } ?: SubScreen.HOME

internal fun Dashboard.canEditTargets(): Boolean {
    if (!controls.supported || !controls.charging || !controls.limits) return false
    if (controls.ev) return true
    // The current write API always sends both values, even when editing just one.
    return controls.drive == Drive.PHEV && listOf(report.acChargeLimit, report.dcChargeLimit)
        .all { it != null && it in 50..100 && it % 10 == 0 }
}

internal fun Report.powertrainPercent(ev: Boolean) = if (ev) battery else fuelLevel

internal val LocalPreviewProfile = compositionLocalOf<GarageAppearance?> { null }

@Composable
internal fun ProfileConflict(
    d: Dashboard, fleet: List<Vehicle>, switch: (Vehicle) -> Unit, reload: () -> Unit,
    connect: () -> Unit, changed: () -> Unit
) {
    val context = LocalContext.current
    val book = remember(context) { GarageBook(context) }
    val profile = requireNotNull(d.profile)
    var manage by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    if (manage) GarageMenu(d.car, fleet, "Manage garage", { manage = false }, switch, reload, connect, changed)
    if (preview) VehiclePreview(profile) { preview = false }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Review vehicle profile", color = Platinum, fontSize = 24.sp)
        Text(book.vinLabel(d.car), color = LocalAppearance.current.accent)
        val type = d.controls.drive.label
        Text("Connected Services reports $type. Your saved ${profile.ownerProfile?.label ?: profile.model?.displayLabel} uses a different powertrain. Review the profile before using live controls.", color = Silver)
        Button(onClick = { manage = true }) { Text("Manage garage") }
        if (profile.complete) TextButton(onClick = { preview = true }) { Text("Explore with sample data") }
        TextButton(onClick = {
            val id = d.car.id
            book.prefs.edit().remove("custom$id").remove("equipment$id").remove("silhouette$id").remove("year$id").remove("paint$id")
                .putBoolean("skipSetup$id", true).apply()
            changed()
        }) { Text("Clear model, year and paint") }
        Text("Clearing these choices keeps your VIN, nickname, schedules and widget links. Existing schedules continue to run.", color = Titanium)
    }
}

internal fun GarageAppearance.sampleDashboard(now: Instant): Dashboard {
    require(complete)
    val details = ownerProfile
    val drive = selectedDrive
    val ev = drive == Drive.EV
    val plug = ev || drive == Drive.PHEV
    val name = details?.label?.takeIf { it.isNotBlank() } ?: "$year ${requireNotNull(model).displayLabel}"
    val car = Vehicle("sample", name, 12480.0)
    return Dashboard(
        car = car,
        profile = this,
        controls = Controls(
            ev = ev, climate = true, generation = 3,
            modelCode = details?.model?.takeIf { it.isNotBlank() } ?: requireNotNull(model).displayLabel,
            drive = drive, charging = plug, limits = ev,
            service = Service.entries.find { it.make == details?.make } ?: Service.GENESIS,
            heat = List(4) { listOf(6, 7, 8) }, vent = listOf(true, true, false, false)
        ).restrict(equipment),
        report = Report(
            vehicleId = car.id, observed = now, battery = if (plug || drive == Drive.HEV) 68 else null,
            electricRangeMiles = if (plug) (if (ev) 171 else 26) else null,
            fuelRangeMiles = if (ev) null else 312,
            combinedRangeMiles = if (drive == Drive.PHEV) 334 else null,
            fuelLevel = if (ev) null else if (drive.isHybrid) 54 else 68, rangeMiles = if (ev) 171 else 312,
            locked = true, climateOn = false, charging = if (plug) false else null,
            pluggedIn = if (plug) true else null, acChargeLimit = if (plug) 80 else null,
            dcChargeLimit = if (ev) 90 else null, battery12v = 91,
            tirePsi = listOf(35, 35, 34, 34), odometerMiles = car.odometerMiles
        )
    )
}

// This tree receives no session, VIN, vehicle store, alarm scheduler or live callbacks.
@Composable
internal fun VehiclePreview(profile: GarageAppearance, exit: () -> Unit) {
    var dashboard by remember(profile) { mutableStateOf(profile.sampleDashboard(Instant.now())) }
    var screen by remember { mutableStateOf(SubScreen.HOME) }
    val units = LocalUnits.current
    var prefs by remember { mutableStateOf(AppPrefs(units = units)) }
    val theme = LocalAppearance.current
    var appearance by remember { mutableStateOf(theme) }
    var presets by remember { mutableStateOf(ClimatePreset.defaults()) }
    var slots by remember { mutableStateOf<List<String?>>(presets.take(4).map { it.id }) }
    var schedules by remember { mutableStateOf(emptyList<WeeklySchedule>()) }
    var timer by remember { mutableStateOf<CountdownTimer?>(null) }
    var capacity by remember { mutableDoubleStateOf(defaultUsableCapacity(dashboard.controls.modelCode, dashboard.controls.ev)) }
    var samples by remember {
        val now = System.currentTimeMillis()
        mutableStateOf((6 downTo 0).map { day ->
            EfficiencySample(now - day * 86400000L, 12480.0 - day * (if (dashboard.controls.ev) 19 else 32), 68 + day * 5)
        })
    }
    var overrides by remember { mutableStateOf(emptyMap<Long, LegOverride>()) }
    var blocked by remember { mutableStateOf(false) }
    fun unavailable() { blocked = true }
    fun back() {
        if (screen == SubScreen.HOME) exit() else screen = SubScreen.HOME
    }
    Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalPreviewProfile provides profile, LocalAppearance provides appearance, LocalUnits provides prefs.units) {
            Column(Modifier.fillMaxSize().appBackdrop(appearance).safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("PREVIEW · SAMPLE DATA\nNo live commands", color = appearance.accent, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = exit) { Text("Exit preview", color = Platinum) }
                }
                Box(Modifier.weight(1f)) {
                    VehicleApp(
                        fleet = emptyList(), onSwitch = {}, onReload = ::unavailable, onConnect = ::unavailable,
                        onGarageChange = {}, visible = true, d = dashboard, presets = presets, homePresetSlots = slots,
                        schedules = schedules, timer = timer, prefs = prefs, appearance = appearance,
                        onUpdateAppearance = { appearance = it }, efficiencySamples = samples, efficiencyOverrides = overrides,
                        efficiencyCapacity = capacity, onUpdateEfficiencyCapacity = { capacity = it },
                        onEditEfficiencyLeg = { ts, miles, pct -> overrides = overrides + (ts to LegOverride(ts, false, miles, pct)) },
                        onDeleteEfficiencyLeg = { ts -> overrides = overrides + (ts to LegOverride(ts, true)) },
                        onClearEfficiencyHistory = { samples = emptyList(); overrides = emptyMap() },
                        hasSavedCreds = false, locationPermTick = 0, subScreen = screen,
                        onNavigate = { if (it == SubScreen.ABOUT) unavailable() else screen = it },
                        updateDashboard = { dashboard = it }, onSavePresets = { presets = it },
                        onSaveHomePresetSlots = { slots = it }, onSaveSchedules = { schedules = it },
                        onStartTimer = { minutes, id -> timer = CountdownTimer(System.currentTimeMillis() + minutes * 60000L, minutes, id) },
                        onStartClimateTimer = { minutes, climate ->
                            timer = CountdownTimer(
                                System.currentTimeMillis() + minutes * 60000L,
                                minutes,
                                CURRENT_CLIMATE_TIMER_ID,
                                climate
                            )
                        },
                        onCancelTimer = { timer = null }, onUpdatePrefs = { prefs = it },
                        onRequestLocationPermission = ::unavailable, onRequestBluetoothPermission = ::unavailable,
                        onRefresh = { _, _ -> unavailable() }, onConfirmCommand = { _, _ -> unavailable() },
                        onRunPreset = { _, _ -> unavailable() }, onExtendClimate = { unavailable() },
                        onSetChargeLimits = { _, _, _ -> unavailable() }, onToggleTripBoost = { unavailable() },
                        onLocateAndOpenMaps = { unavailable() }, onSvmReadCached = { unavailable() },
                        onSvmTriggerCapture = { unavailable() }, onCancelWork = {}, onSignOut = ::unavailable, onClearVault = ::unavailable
                    )
                }
            }
            if (blocked) PreviewBlockedDialog { blocked = false }
        }
    }
}

@Composable
internal fun PreviewBlockedDialog(dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("Preview only") },
        text = { Text("This action is disabled in preview. No request was sent.") },
        confirmButton = { TextButton(onClick = dismiss) { Text("OK") } }
    )
}
