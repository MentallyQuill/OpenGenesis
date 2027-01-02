package org.opengenesis.owner

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.opengenesis.core.*
import java.time.Instant
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class Controls(
    val supported: Boolean = true,
    val ev: Boolean,
    val climate: Boolean,
    val charging: Boolean = ev,
    val generation: Int,
    val heat: List<List<Int>>,
    val enrolledHeat: List<List<Int>> = heat,
    val steeringWheel: Boolean = true,
    val rearMirror: Boolean = true,
    val vent: List<Boolean> = List(4) { false },
    val modelCode: String = "",
    val service: Service = Service.GENESIS,
    val drive: Drive = if (ev) Drive.EV else Drive.GAS,
    val limits: Boolean = charging && ev,
    val locks: Boolean = supported,
    val lights: Boolean = supported && service == Service.GENESIS,
    val hornLights: Boolean = supported && service == Service.GENESIS,
    val camera: Boolean = supported && service == Service.GENESIS,
    val location: Boolean = supported
)

internal enum class SubScreen(val depth: Int, val order: Int) {
    HOME(0, 0),
    CHARGING(1, 1),
    HYBRID(1, 18),
    HEALTH(1, 2),
    CLIMATE(1, 3),
    PRESETS(1, 4),
    SCHEDULES(1, 5),
    SETTINGS(1, 6),
    SURROUND_VIEW(2, 7),
    EDIT_PRESET(2, 8),
    EDIT_SCHEDULE(2, 9),
    NOTIFICATIONS(2, 10),
    APPEARANCE(2, 11),
    HOME_CONTROLS(2, 12),
    ACTIVITY(2, 13),
    TELEMETRY(2, 14),
    ABOUT(2, 15),
    EFFICIENCY(2, 16),
    UNITS(2, 17)
}

internal const val OPENGENESIS_GITHUB_URL = "https://github.com/MentallyQuill/OpenGenesis"

internal fun appVersionName(context: android.content.Context): String = runCatching {
    val pm = context.packageManager
    val info = if (android.os.Build.VERSION.SDK_INT >= 33) {
        pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, 0)
    }
    info.versionName?.takeIf { it.isNotBlank() } ?: "0.9.1-alpha.2"
}.getOrDefault("0.9.1-alpha.2")

internal fun appVersionLabel(context: android.content.Context): String = "v${appVersionName(context)}"

internal data class DiagnosticMessage(
    val header: String,
    val rawMessage: String,
    val plainExplanation: String,
    val isError: Boolean,
    val options: List<String> = emptyList(),
    val checkSupport: Boolean = true
)

internal fun reviewRemoteSupport(http: Int, code: String, sub: String) =
    http < 500 && http !in listOf(401, 403, 429) && sub != "HT_533" &&
        code !in listOf("5091", "5001", "5002")

internal fun failedRemote(title: String) = DiagnosticMessage(
    title, "", "$title failed. Connected Services gave no specific reason.", true
)

internal fun DiagnosticMessage.forRequest(action: Remote, climate: Climate): DiagnosticMessage {
    if (action != Remote.START) return this
    return copy(options = buildList {
        if (climate.defrost) add("Windshield defrost")
        if (climate.rearMirrorDefrost) add("Rear defrost & mirrors")
        if (climate.steeringWheelHeat) add("Steering wheel heat")
        if (climate.seats.take(2).any { it != 2 }) add("Front seat heating")
        if (climate.seats.drop(2).any { it != 2 }) add("Rear seat heating")
    })
}

internal data class VehicleFix(
    val point: Pair<Double, Double>,
    val observed: Instant?,
    val hdop: Double?,
    val requested: Boolean
)

internal fun Report.vehicleFix(carId: String): VehicleFix? {
    if (vehicleId != carId) return null
    val latitude = lat ?: return null
    val longitude = lon ?: return null
    if (!validFix(latitude, longitude)) return null
    return VehicleFix(latitude to longitude, locationObserved, locationHdop, requested = false)
}

// A status sync may be newer than the GPS sample it contains.
internal fun selectVehicleFix(previous: VehicleFix?, incoming: VehicleFix?, now: Instant): VehicleFix? {
    if (incoming == null) return previous
    if (previous == null) return incoming
    val known = previous.observed?.takeIf { it <= now }
    val next = incoming.observed?.takeIf { it <= now }
    return when {
        known != null && next != null && next != known -> if (next > known) incoming else previous
        known == null && next != null -> incoming
        known != null && next == null && !incoming.requested -> previous
        previous.requested && !incoming.requested -> previous
        else -> incoming
    }
}

internal data class Dashboard(
    val car: Vehicle,
    val report: Report,
    val controls: Controls,
    val enrollment: Controls = controls,
    val profile: GarageAppearance? = null,
    val climate: Climate = Climate(),
    val activePresetId: String? = null,
    val history: List<Request> = emptyList(),
    val retrieved: Instant = Instant.now(),
    val lastSyncWasLive: Boolean = false,
    val busy: String? = null,
    val pendingAction: Remote? = null,
    val commandStarted: Instant? = null,
    val completedAt: Instant? = null,
    val confirmation: String? = null,
    val syncing: Boolean = false,
    val locating: Boolean = false,
    val notice: String? = null,
    val diagnostic: DiagnosticMessage? = null,
    val climateSession: ClimateSessionState? = null,
    val tripBoost: TripBoostState = TripBoostState(),
    val locationUntilMs: Long = 0L,
    val fix: VehicleFix? = report.vehicleFix(car.id)?.takeIf { controls.supported && controls.location },
    val svm: SvmUiState = SvmUiState()
) {
    fun blocked(now: Instant): Set<Remote> = history.blockedActions(report, now)
    val locationVisible get() = android.os.SystemClock.elapsedRealtime() < locationUntilMs
    fun effectiveCoords(): Pair<Double, Double>? =
        if (locationVisible && controls.supported && controls.location) fix?.point else null
}

internal fun Dashboard.clearVehiclePosition() = copy(
    locationUntilMs = 0L, fix = null, report = report.copy(lat = null, lon = null, locationObserved = null, locationHdop = null)
)

internal fun Dashboard.applyServiceAccess(updated: Controls): Dashboard {
    val allowed = updated.restrict(profile?.equipment)
    val next = copy(enrollment = updated, controls = allowed, svm = if (allowed.camera) svm else SvmUiState())
    return if (allowed.supported && allowed.location) next else next.clearVehiclePosition()
}

// Keep command buttons tappable for feedback. Execution still checks blocked() and busy.
internal fun Dashboard.disabledButtons(now: Instant) = if (busy == null) blocked(now) else emptySet()

// Confirmation polls use the submitted snapshot. Keep subsequent local edits.
internal fun Dashboard.applyProgress(next: Dashboard) = if (pendingAction == null) next else next.copy(
    climate = climate, activePresetId = activePresetId, locationUntilMs = locationUntilMs
)

internal fun Dashboard.progressMessage(): String? = when (pendingAction) {
    Remote.START -> "Climate activation in progress"
    Remote.STOP -> "Climate shutdown in progress"
    Remote.LOCK -> doorDelivery ?: "Locking doors…"
    Remote.UNLOCK -> doorDelivery ?: "Unlocking doors…"
    Remote.CHARGE_START -> "Starting charge…"
    Remote.CHARGE_STOP -> "Stopping charge…"
    Remote.LIGHTS -> "Flashing lights…"
    Remote.HORN_LIGHTS -> "Horn and lights in progress"
    null -> if (syncing) "Vehicle sync in progress" else busy
}



private fun seatLevelIndex(code: Int, choices: List<Int>): Int {
    if (code == 2) return 0
    val idx = choices.indexOf(code)
    return if (idx >= 0) idx + 1 else when (code) {
        6 -> 1; 7 -> 2; 8 -> 3; else -> 0
    }
}

internal fun nextSeatCode(current: Int, choices: List<Int>, isRear: Boolean): Int {
    if (choices.isEmpty()) return 2
    if (isRear) return if (current == 2) choices.last() else 2
    val cycle = listOf(2) + choices
    val nextIdx = (cycle.indexOf(current) + 1) % cycle.size
    return cycle[nextIdx]
}

private fun heatLabel(code: Int?) = when (code) {
    0, 2 -> "Off"
    6 -> "Low"
    7 -> "Med"
    8 -> "High"
    in 3..5 -> "Vent"
    else -> "—"
}

internal fun Climate.sanitizeFor(controls: Controls): Climate {
    val safeSeats = seats.mapIndexed { i, code ->
        val avail = controls.heat.getOrNull(i).orEmpty()
        when {
            code == 2 -> 2
            code in avail -> code
            avail.isNotEmpty() -> avail.last()
            else -> 2
        }
    }
    return copy(
        seats = safeSeats,
        rearMirrorDefrost = rearMirrorDefrost && controls.rearMirror,
        steeringWheelHeat = steeringWheelHeat && controls.steeringWheel
    )
}

internal data class EnergyEscalation(
    val isLow: Boolean,
    val isCritical: Boolean,
    val numColor: Color,
    val unitColor: Color,
    val barColor: Color,
    val tag: String?
)

internal fun energyEscalation(r: Report, isEv: Boolean, accent: Color, drive: Drive = Drive.UNKNOWN): EnergyEscalation {
    val pct = r.powertrainPercent(isEv)
    val range = r.efficiencyRange(drive)
    val isCritical = (pct != null && pct <= 10) || (range != null && range <= 25)
    if (isCritical) {
        return EnergyEscalation(
            isLow = true,
            isCritical = true,
            numColor = accent,
            unitColor = accent,
            barColor = accent,
            tag = if (isEv) "Charge soon" else "Refuel soon"
        )
    }
    val isLow = (pct != null && pct <= 20) || (range != null && range <= 45)
    if (isLow) {
        return EnergyEscalation(
            isLow = true,
            isCritical = false,
            numColor = Platinum,
            unitColor = Titanium,
            barColor = accent,
            tag = if (isEv) "Low battery" else "Low fuel"
        )
    }
    return EnergyEscalation(
        isLow = false,
        isCritical = false,
        numColor = Platinum,
        unitColor = Titanium,
        barColor = Platinum,
        tag = null
    )
}

internal fun buildHealthCautions(r: Report, units: UnitPrefs = UnitPrefs()): List<String> = buildList {
    val tireNames = listOf("Front left", "Front right", "Rear left", "Rear right")
    for (i in 0..3) {
        val warn = r.tireWarnings.getOrNull(i) == true
        val psi = r.tirePsi.getOrNull(i)
        if (warn) {
            add(
                if (psi != null) {
                    val (num, unit) = units.formatPressure(psi)
                    "${tireNames[i]} tire · $num $unit"
                } else "${tireNames[i]} tire low"
            )
        }
    }
    val winNames = listOf("Front left", "Front right", "Rear left", "Rear right")
    for (i in 0..3) {
        if (r.windowsOpen.getOrNull(i) == true) add("${winNames[i]} window open")
    }
    val doorNames = listOf("Front left", "Front right", "Rear left", "Rear right")
    for (i in 0..3) {
        if (r.doorsOpen.getOrNull(i) == true) add("${doorNames[i]} door open")
    }
    if (r.trunkOpen == true) add("Tailgate open")
    if (r.hoodOpen == true) add("Hood open")
    if (r.locked == false) add("Doors unlocked")
    if (r.battery12v != null && r.battery12v!! < 65) add("12V aux battery low · ${r.battery12v}%")
    if (r.washerFluidLow == true) add("Washer fluid low")
    if (r.brakeFluidWarning == true) add("Brake fluid check")
    if (r.keyFobLow == true) add("Key fob battery low")
}

@Composable
internal fun VehicleApp(
    fleet: List<Vehicle>,
    onSwitch: (Vehicle) -> Unit,
    onReload: () -> Unit,
    onConnect: () -> Unit,
    onGarageChange: () -> Unit,
    visible: Boolean,
    d: Dashboard,
    presets: List<ClimatePreset>,
    homePresetSlots: List<String?>,
    schedules: List<WeeklySchedule>,
    timer: CountdownTimer?,
    prefs: AppPrefs,
    appearance: AppearanceSettings,
    onUpdateAppearance: (AppearanceSettings) -> Unit,
    efficiencySamples: List<EfficiencySample>,
    efficiencyOverrides: Map<Long, LegOverride>,
    efficiencyCapacity: Double,
    onUpdateEfficiencyCapacity: (Double) -> Unit,
    onEditEfficiencyLeg: (Long, Double, Int) -> Unit,
    onDeleteEfficiencyLeg: (Long) -> Unit,
    onClearEfficiencyHistory: () -> Unit,
    hasSavedCreds: Boolean,
    locationPermTick: Int,
    subScreen: SubScreen,
    onNavigate: (SubScreen) -> Unit,
    updateDashboard: (Dashboard) -> Unit,
    onSavePresets: (List<ClimatePreset>) -> Unit,
    onSaveHomePresetSlots: (List<String?>) -> Unit,
    onSaveSchedules: (List<WeeklySchedule>) -> Unit,
    onStartClimateTimer: (Int, Climate) -> Unit,
    onCancelTimer: () -> Unit,
    onUpdatePrefs: (AppPrefs) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestBluetoothPermission: () -> Unit,
    onRefresh: (Dashboard, Boolean) -> Unit,
    onConfirmCommand: (Dashboard, Remote) -> Unit,
    onRunPreset: (Dashboard, ClimatePreset) -> Unit,
    onExtendClimate: (Dashboard) -> Unit,
    onSetChargeLimits: (Dashboard, Int, Int) -> Unit,
    onToggleTripBoost: (Dashboard) -> Unit,
    onLocateAndOpenMaps: (Dashboard, Boolean, Boolean) -> Unit,
    onSvmReadCached: (Dashboard) -> Unit,
    onSvmTriggerCapture: (Dashboard) -> Unit,
    onCancelWork: () -> Unit,
    onClearVault: () -> Unit
) {
    val garageContext = androidx.compose.ui.platform.LocalContext.current
    val preview = LocalPreviewProfile.current != null
    if (!preview && d.controls.drive != Drive.UNKNOWN && d.busy == null && d.profile?.conflictsWith(d.controls.ev) == true) {
        ProfileConflict(d, fleet, onSwitch, onReload, onConnect, onGarageChange)
        return
    }
    var garageMode by remember(d.car.id) {
        if (preview) return@remember mutableStateOf<String?>(null)
        val book = GarageBook(garageContext)
        val setup = !book.appearance(d.car.id).complete && !book.prefs.getBoolean("skipSetup${d.car.id}", false)
        mutableStateOf(if (setup) "Set up garage" else null)
    }
    val access = LocalNotificationAccess.current
    if (!preview && visible && subScreen == SubScreen.HOME && garageMode == null &&
        d.busy == null && access.showIntro) {
        AlertDialog(
            onDismissRequest = access.dismiss,
            containerColor = Color(0xFF131519),
            shape = PanelRadius,
            title = { Text("Stay informed about your vehicle", color = Platinum) },
            text = { Text("Allow notifications for unlocked doors, open windows, battery warnings, climate updates and scheduled activity. You can choose which alerts to receive in Notifications & Guards.", color = Silver) },
            confirmButton = {
                TextButton(onClick = access.enable) {
                    Text("Enable notifications", color = LocalAppearance.current.accent)
                }
            },
            dismissButton = { TextButton(onClick = access.dismiss) { Text("Maybe later", color = Titanium) } }
        )
    }
    var editingPresetId by remember { mutableStateOf<String?>(null) }
    var presetOrigin by remember { mutableStateOf(SubScreen.PRESETS) }
    val scheduleState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var draftKey by remember { mutableIntStateOf(0) }
    fun startDraft() {
        scheduleState.removeState(draftKey)
        draftKey++
    }
    var editingScheduleId by remember { mutableStateOf<String?>(null) }
    var scheduleOrigin by remember { mutableStateOf(SubScreen.SCHEDULES) }
    androidx.activity.compose.BackHandler(enabled = subScreen == SubScreen.EDIT_SCHEDULE) {
        onNavigate(scheduleOrigin)
    }
    val newSchedule = {
        startDraft()
        scheduleOrigin = subScreen
        editingScheduleId = null
        onNavigate(SubScreen.EDIT_SCHEDULE)
    }
    var shortcut by remember(d.car.id) { mutableStateOf<SubScreen?>(null) }
    var pendingShortcut by remember(d.car.id) { mutableStateOf<String?>(null) }
    fun backFromShortcut(parent: SubScreen) {
        onNavigate(if (shortcut == subScreen) SubScreen.HOME else parent)
        shortcut = null
    }
    androidx.activity.compose.BackHandler(enabled = shortcut == subScreen) {
        shortcut = null
        onNavigate(SubScreen.HOME)
    }
    LaunchedEffect(subScreen, pendingShortcut) {
        if (subScreen == SubScreen.HOME) {
            if (pendingShortcut == null) shortcut = null
            return@LaunchedEffect
        }
        val action = pendingShortcut
        pendingShortcut = null
        if (subScreen != shortcut) {
            shortcut = null
            return@LaunchedEffect
        }
        when (action) {
            "capture" -> onSvmTriggerCapture(d)
            "locate", "navigate" -> onLocateAndOpenMaps(d, action == "navigate", false)
        }
    }
    var homeRowSaved by remember(d.car.id) { mutableStateOf(false) }
    var homeControlsOrigin by remember { mutableStateOf(SubScreen.SETTINGS) }
    androidx.activity.compose.BackHandler(enabled = subScreen == SubScreen.EDIT_PRESET) { onNavigate(presetOrigin) }
    androidx.activity.compose.BackHandler(enabled = subScreen == SubScreen.HOME_CONTROLS) { onNavigate(homeControlsOrigin) }
    var dialogAction by remember { mutableStateOf<Remote?>(null) }
    // Polling changes the busy label. Only a new tap should restart the timeout.
    var attempts by remember(d.car.id, d.busy != null, subScreen) { mutableIntStateOf(0) }
    LaunchedEffect(attempts) {
        if (attempts > 0) {
            kotlinx.coroutines.delay(3000)
            attempts = 0
        }
    }
    val offline = !preview && rememberOffline()
    val scrollStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    fun occupied(): Boolean {
        if (!offline && d.busy == null) return false
        attempts++
        return true
    }
    val feedback = when {
        attempts == 0 -> null
        d.busy != null -> d.progressMessage()
        offline -> "Offline · Reconnect to send commands"
        else -> null
    }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        while (true) {
            now = Instant.now()
            kotlinx.coroutines.delay(1000)
        }
    }

    if (subScreen != SubScreen.HOME && d.diagnostic != null) {
        val clear = { updateDashboard(d.copy(diagnostic = null)) }
        AlertDialog(
            onDismissRequest = clear,
            containerColor = Color(0xFF131519),
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                DiagnosticCard(d.diagnostic, clear)
            } },
            confirmButton = {}
        )
    }

    val recent = d.completedAt?.let { now.isBefore(it.plusSeconds(5)) } == true
    val result = if (recent && d.busy == null) d.notice ?: d.diagnostic?.plainExplanation ?: d.confirmation else null
    val waiting = d.doorDelivery ?: if (d.waiting(now)) "Waiting for vehicle…" else null
    val banner = feedback ?: result ?: waiting
    val homeFeedback = feedback ?: result?.takeIf { it == d.confirmation } ?: waiting
    val liveLocation = rememberLiveLocationState(
        active = visible && subScreen == SubScreen.HEALTH && d.controls.location && d.effectiveCoords() != null,
        permissionTick = locationPermTick
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .appBackdrop(appearance)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        // Subtle horizontal slide + crossfade with native Compose mid-flight interruptibility.
        // Stationary gradient canvas remains still beneath gliding screens.
        AnimatedContent(
            targetState = if (subScreen == SubScreen.CHARGING || subScreen == SubScreen.HYBRID) d.controls.rangeDestination() else subScreen,
            transitionSpec = {
                val forward = if (targetState.depth != initialState.depth) {
                    targetState.depth > initialState.depth
                } else {
                    targetState.order >= initialState.order
                }
                when (appearance.motionMode) {
                    MotionMode.OFF -> EnterTransition.None togetherWith ExitTransition.None
                    MotionMode.REDUCED -> {
                        fadeIn(tween(130, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(130, easing = FastOutSlowInEasing))
                    }
                    MotionMode.SMOOTH -> {
                        val enterShift = if (forward) 1 else -1
                        val exitShift = if (forward) -1 else 1
                        (fadeIn(tween(265, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(265, easing = FastOutSlowInEasing)) { w -> (w * 0.085f).roundToInt() * enterShift }) togetherWith
                            (fadeOut(tween(165, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(tween(165, easing = FastOutSlowInEasing)) { w -> (w * 0.06f).roundToInt() * exitShift })
                    }
                }
            },
            label = "screenTransition"
        ) { targetScreen ->
            scrollStates.SaveableStateProvider("${d.car.id}/${targetScreen.name}") {
                when (targetScreen) {
                SubScreen.HOME -> HomeScreen(
                    feedback = homeFeedback,
                    offline = offline,
                    garageMenu = {
                        if (garageMode == "Finish setup") {
                            VehicleEditor(d.car, remember(garageContext) { GarageBook(garageContext) },
                                close = { garageMode = null },
                                saved = { garageMode = null; onGarageChange() })
                        } else garageMode?.let { GarageMenu(d.car, fleet, it, { garageMode = null }, onSwitch, onReload, onConnect, onGarageChange) }
                    },
                    garageOpen = garageMode == "Garage",
                    finishSetup = if (!preview && d.profile?.complete == false) {
                        { if (d.busy == null || !occupied()) garageMode = "Finish setup" }
                    } else null,
                    onGarage = {
                        if (!preview && d.busy == null) {
                            garageMode = if (garageMode == "Garage") null else "Garage"
                        }
                    },
                    d = d,
                    now = now,
                    prefs = prefs,
                    presets = presets,
                    homePresetSlots = homePresetSlots,
                    schedules = schedules,
                    scheduleLoginSaved = preview || hasSavedCreds,
                    timer = timer,
                    onSync = { if (!occupied()) onRefresh(d, true) },
                    onSettings = { onNavigate(SubScreen.SETTINGS) },
                    onOpenCharging = { onNavigate(d.controls.rangeDestination()) },
                    onOpenHealth = { onNavigate(SubScreen.HEALTH) },
                    onHomeAction = action@{ id ->
                        if (id !in homeCatalog(d.controls)) return@action
                        val destination = when (id) {
                            "capture" -> SubScreen.SURROUND_VIEW
                            "locate", "navigate" -> SubScreen.HEALTH
                            "activity" -> SubScreen.ACTIVITY
                            "telemetry" -> SubScreen.TELEMETRY
                            "efficiency" -> SubScreen.EFFICIENCY
                            else -> null
                        }
                        if (destination != null) {
                            if (id in listOf("capture", "locate", "navigate") && occupied()) return@action
                            shortcut = destination
                            pendingShortcut = id
                            onNavigate(destination)
                        } else if (!occupied()) {
                            when {
                                id == "boost" -> onToggleTripBoost(d)
                                id == "lights" -> onConfirmCommand(d, Remote.LIGHTS)
                                id == "charge" && d.report.pluggedIn != true -> onNavigate(d.controls.rangeDestination())
                                else -> dialogAction = homeCommand(id,
                                    d.history.climateIlluminated(d.report, now),
                                    d.history.chargingIlluminated(d.report, now))
                            }
                        }
                    },
                    homeRowSaved = homeRowSaved,
                    onFlashShown = { homeRowSaved = false },
                    onCustomizeHomeControls = {
                        homeControlsOrigin = SubScreen.HOME
                        onNavigate(SubScreen.HOME_CONTROLS)
                    },
                    onTempStep = { delta ->
                        val next = (d.climate.temperature + delta).coerceIn(62, 82)
                        updateDashboard(d.copy(climate = d.climate.copy(temperature = next), activePresetId = null))
                    },
                    onExtendClimate = { if (!occupied()) onExtendClimate(d) },
                    onOpenClimate = { onNavigate(SubScreen.CLIMATE) },
                    onOpenPresets = { onNavigate(SubScreen.PRESETS) },
                    onEditPreset = { id ->
                        presetOrigin = SubScreen.HOME
                        editingPresetId = id
                        onNavigate(SubScreen.EDIT_PRESET)
                    },
                    onRunPreset = runPreset@{ preset ->
                        if (occupied()) return@runPreset
                        if (preset.delayMinutes > 0) {
                            onRunPreset(d, preset)
                        } else {
                            val active = d.history.climateIlluminated(d.report, now) && d.activePresetId == preset.id
                            if (active) dialogAction = Remote.STOP else onRunPreset(d, preset)
                        }
                    },
                    onNewSchedule = newSchedule,
                    onOpenSchedules = { onNavigate(SubScreen.SCHEDULES) },
                    onClearDiagnostic = {
                        if (d.notice?.endsWith(VERIFY) == true) {
                            if (!occupied()) onRefresh(d, true)
                        } else updateDashboard(d.copy(diagnostic = null, notice = null))
                    },
                    onCancelWork = onCancelWork
                )

                SubScreen.SURROUND_VIEW -> SurroundViewScreen(
                    carName = d.car.name,
                    report = d.report,
                    svm = d.svm,
                    onBack = { backFromShortcut(SubScreen.HEALTH) },
                    onReadCached = { if (!occupied()) onSvmReadCached(d) },
                    onTriggerCapture = { if (!occupied()) onSvmTriggerCapture(d) },
                    onCancel = onCancelWork,
                    onClearSnapshot = { updateDashboard(d.copy(svm = SvmUiState())) },
                    onClearDiagnostic = { updateDashboard(d.copy(svm = d.svm.copy(diagnostic = null))) }
                )

                SubScreen.CHARGING, SubScreen.HYBRID -> {
                    val effSummary = remember(efficiencySamples, efficiencyOverrides, d.controls.ev, efficiencyCapacity) {
                        EfficiencyAnalyzer.compute(
                            samples = efficiencySamples,
                            isEv = d.controls.ev,
                            capacity = efficiencyCapacity,
                            range = EfficiencyRange.D30,
                            overrides = efficiencyOverrides
                        )
                    }
                    val odoMiles = d.report.odometerMiles ?: d.car.odometerMiles ?: efficiencySamples.lastOrNull()?.odometerMiles
                    ChargingScreen(
                        d = d,
                        now = now,
                        efficiencySummary = effSummary,
                        odometerMiles = odoMiles,
                        onBack = { onNavigate(SubScreen.HOME) },
                        onSync = { if (!occupied()) onRefresh(d, true) },
                        onSetLimits = { ac, dc -> if (!occupied()) onSetChargeLimits(d, ac, dc) },
                        onToggleTripBoost = { if (!occupied()) onToggleTripBoost(d) },
                        onOpenEfficiency = { onNavigate(SubScreen.EFFICIENCY) },
                        onStartCharge = { if (!occupied()) dialogAction = Remote.CHARGE_START },
                        onStopCharge = { if (!occupied()) dialogAction = Remote.CHARGE_STOP }
                    )
                }

                SubScreen.EFFICIENCY -> EfficiencyScreen(
                    d = d,
                    samples = efficiencySamples,
                    overrides = efficiencyOverrides,
                    capacity = efficiencyCapacity,
                    odometerMiles = d.report.odometerMiles ?: d.car.odometerMiles,
                    onUpdateCapacity = onUpdateEfficiencyCapacity,
                    onEditLeg = onEditEfficiencyLeg,
                    onDeleteLeg = onDeleteEfficiencyLeg,
                    onClearHistory = onClearEfficiencyHistory,
                    onCycleEffUnit = {
                        onUpdatePrefs(prefs.copy(units = prefs.units.cycleEfficiencyUnit(d.controls.ev)))
                    },
                    onOpenUnits = { onNavigate(SubScreen.UNITS) },
                    onBack = { backFromShortcut(d.controls.efficiencyParent()) }
                )

                SubScreen.HEALTH -> VehicleHealthScreen(
                    d = d,
                    now = now,
                    liveLocation = liveLocation,
                    showLocation = shortcut == SubScreen.HEALTH,
                    onBack = { onNavigate(SubScreen.HOME) },
                    onSync = { if (!occupied()) onRefresh(d, true) },
                    onLights = { if (!occupied()) onConfirmCommand(d, Remote.LIGHTS) },
                    onHorn = { if (!occupied()) dialogAction = Remote.HORN_LIGHTS },
                    onLocationClick = { if (!occupied()) onLocateAndOpenMaps(d, false, false) },
                    onLocationRefresh = { if (!occupied()) onLocateAndOpenMaps(d, false, true) },
                    onOpenSurroundView = { onNavigate(SubScreen.SURROUND_VIEW) }
                )

                SubScreen.CLIMATE -> ClimateScreen(
                    d = d,
                    now = now,
                    timer = timer,
                    onBack = { onNavigate(SubScreen.HOME) },
                    onSaveAsPreset = {
                        val id = "p_" + UUID.randomUUID().toString().take(8)
                        val next = presets + ClimatePreset(id, "Custom", d.climate)
                        onSavePresets(next)
                        presetOrigin = SubScreen.CLIMATE
                        editingPresetId = id
                        onNavigate(SubScreen.EDIT_PRESET)
                    },
                    onUpdateClimate = { nextClimate ->
                        updateDashboard(d.copy(climate = nextClimate, activePresetId = null))
                    },
                    onStartTimer = onStartClimateTimer,
                    onCancelTimer = onCancelTimer,
                    onStart = { if (!occupied()) dialogAction = Remote.START },
                    onStop = { if (!occupied()) dialogAction = Remote.STOP }
                )

                SubScreen.PRESETS -> PresetsScreen(
                    d = d,
                    now = now,
                    presets = presets,
                    homePresetSlots = homePresetSlots,
                    timer = timer,
                    onBack = { onNavigate(SubScreen.HOME) },
                    onNewPreset = {
                        val id = "p_" + UUID.randomUUID().toString().take(8)
                        onSavePresets(presets + ClimatePreset(id, "Custom", Climate()))
                        presetOrigin = SubScreen.PRESETS
                        editingPresetId = id
                        onNavigate(SubScreen.EDIT_PRESET)
                    },
                    onEditPreset = { id ->
                        presetOrigin = SubScreen.PRESETS
                        editingPresetId = id
                        onNavigate(SubScreen.EDIT_PRESET)
                    },
                    onRunPreset = runPreset@{ preset ->
                        if (occupied()) return@runPreset
                        if (preset.delayMinutes > 0) {
                            onRunPreset(d, preset)
                        } else {
                            val active = d.history.climateIlluminated(d.report, now) && d.activePresetId == preset.id
                            if (active) dialogAction = Remote.STOP else onRunPreset(d, preset)
                        }
                    },
                    onSaveHomePresetSlots = onSaveHomePresetSlots
                )

                SubScreen.EDIT_PRESET -> {
                    val target = presets.firstOrNull { it.id == editingPresetId }
                        ?: presets.firstOrNull()
                        ?: ClimatePreset.defaults().first()
                    EditPresetScreen(
                        preset = target,
                        controls = d.controls,
                        canDelete = presets.size > 1 && presetOrigin != SubScreen.EDIT_SCHEDULE,
                        onBack = { onNavigate(presetOrigin) },
                        onSave = { updated ->
                            onSavePresets(presets.map { if (it.id == updated.id) updated else it })
                            onNavigate(presetOrigin)
                        },
                        onDelete = {
                            onSavePresets(presets.filterNot { it.id == target.id })
                            onNavigate(presetOrigin)
                        }
                    )
                }

                SubScreen.SCHEDULES -> SchedulesScreen(
                    presets = presets,
                    schedules = schedules,
                    now = now,
                    onBack = { onNavigate(SubScreen.HOME) },
                    onNewSchedule = newSchedule,
                    onEditSchedule = { id ->
                        startDraft()
                        scheduleOrigin = SubScreen.SCHEDULES
                        editingScheduleId = id
                        onNavigate(SubScreen.EDIT_SCHEDULE)
                    },
                    onToggleSchedule = { id ->
                        onSaveSchedules(schedules.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
                    }
                )

                SubScreen.EDIT_SCHEDULE -> {
                    val existing = schedules.firstOrNull { it.id == editingScheduleId }
                    scheduleState.SaveableStateProvider(draftKey) {
                        EditScheduleScreen(
                            d = d,
                            homePresetSlots = homePresetSlots,
                            existing = existing,
                            presets = presets,
                            onEditPreset = { id ->
                                presetOrigin = SubScreen.EDIT_SCHEDULE
                                editingPresetId = id
                                onNavigate(SubScreen.EDIT_PRESET)
                            },
                            onBack = { onNavigate(scheduleOrigin) },
                            onSave = { sched ->
                                val next = if (existing == null) schedules + sched
                                else schedules.map { if (it.id == sched.id) sched else it }
                                onSaveSchedules(next)
                                onNavigate(scheduleOrigin)
                            },
                            onDelete = existing?.let { target ->
                                {
                                    onSaveSchedules(schedules.filterNot { it.id == target.id })
                                    onNavigate(scheduleOrigin)
                                }
                            }
                        )
                    }
                }

                SubScreen.SETTINGS -> SettingsScreen(
                    d = d,
                    prefs = prefs,
                    appearance = appearance,
                    onOpenAppearance = { onNavigate(SubScreen.APPEARANCE) },
                    onOpenHomeControls = {
                        homeControlsOrigin = SubScreen.SETTINGS
                        onNavigate(SubScreen.HOME_CONTROLS)
                    },
                    onOpenNotifications = { onNavigate(SubScreen.NOTIFICATIONS) },
                    onOpenUnits = { onNavigate(SubScreen.UNITS) },
                    hasLocationPermission = liveLocation.value.hasPermission,
                    onBack = { onNavigate(SubScreen.HOME) },
                    onRequestLocationPermission = onRequestLocationPermission,
                    onOpenActivity = { onNavigate(SubScreen.ACTIVITY) },
                    onOpenTelemetry = { onNavigate(SubScreen.TELEMETRY) },
                    onOpenAbout = { onNavigate(SubScreen.ABOUT) },
                    onClearVault = onClearVault
                )

                SubScreen.NOTIFICATIONS -> NotificationsScreen(
                    d = d,
                    prefs = prefs,
                    hasSavedCreds = hasSavedCreds,
                    onBack = { onNavigate(SubScreen.SETTINGS) },
                    onUpdatePrefs = onUpdatePrefs,
                    onRequestBluetoothPermission = onRequestBluetoothPermission
                )

                SubScreen.APPEARANCE -> AppearanceScreen(
                    appearance = appearance,
                    onUpdate = onUpdateAppearance,
                    onBack = { onNavigate(SubScreen.SETTINGS) }
                )

                SubScreen.HOME_CONTROLS -> HomeControlsScreen(
                    d = d,
                    prefs = prefs,
                    onUpdateControls = { next ->
                        homeRowSaved = homeControlsOrigin == SubScreen.HOME
                        onUpdatePrefs(prefs.copy(homeControls = sanitizeHomeControls(next)))
                    },
                    onBack = { onNavigate(homeControlsOrigin) }
                )

                SubScreen.ACTIVITY -> ActivityScreen(
                    d = d,
                    now = now,
                    onBack = { backFromShortcut(SubScreen.SETTINGS) }
                )

                SubScreen.TELEMETRY -> TelemetryScreen(
                    d = d,
                    odometerMiles = d.report.odometerMiles ?: d.car.odometerMiles,
                    efficiencyCapacity = efficiencyCapacity,
                    onBack = { backFromShortcut(SubScreen.SETTINGS) },
                    onCachedRefresh = { if (!occupied()) { onRefresh(d, false); onNavigate(SubScreen.HOME) } },
                    onLiveRefresh = { if (!occupied()) { onRefresh(d, true); onNavigate(SubScreen.HOME) } }
                )

                SubScreen.UNITS -> UnitsScreen(
                    d = d,
                    units = prefs.units,
                    onUpdateUnits = { nextUnits -> onUpdatePrefs(prefs.copy(units = nextUnits)) },
                    onBack = { onNavigate(SubScreen.SETTINGS) }
                )

                SubScreen.ABOUT -> AboutScreen(
                    onBack = { onNavigate(SubScreen.SETTINGS) }
                )
                }
            }
        }
        if (subScreen != SubScreen.HOME && banner != null) {
            Text(
                banner, color = appearance.accent, fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp)
                    .background(Carbon, TrackRadius)
                    .then(if (banner.endsWith(VERIFY)) Modifier.clickable(onClickLabel = "Sync live") {
                        if (!occupied()) onRefresh(d, true)
                    } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }

    dialogAction?.let { action ->
        if (preview) {
            PreviewBlockedDialog { dialogAction = null }
            return@let
        }
        AlertDialog(
            onDismissRequest = { dialogAction = null },
            containerColor = Color(0xFF131519),
            titleContentColor = Platinum,
            textContentColor = Silver,
            shape = PanelRadius,
            title = {
                Text(
                    if (action == Remote.HORN_LIGHTS) "Sound horn & flash lights?" else action.title,
                    fontWeight = FontWeight.Medium
                )
            },
            text = {
                val detail = when (action) {
                    Remote.START -> {
                        val safe = d.climate.sanitizeFor(d.controls)
                        buildString {
                            append(prefs.units.formatTempWithUnit(safe.temperature))
                            if (safe.extended) append(" · 20 min extended")
                            if (safe.defrost) append(" · Front")
                            if (safe.rearMirrorDefrost) append(" · Rear & Mirrors")
                            if (safe.steeringWheelHeat) append(" · Wheel")
                            if (safe.seats.any { it != 2 }) append(" · Heated seats")
                        }
                    }
                    Remote.STOP -> "Stop cabin climate on ${d.car.name}."
                    Remote.UNLOCK -> "Unlock ${d.car.name}."
                    Remote.LOCK -> "Lock ${d.car.name}."
                    Remote.CHARGE_START -> "Start EV charging on ${d.car.name}."
                    Remote.CHARGE_STOP -> "Stop EV charging on ${d.car.name}."
                    Remote.LIGHTS -> "Flash exterior lights on ${d.car.name}."
                    Remote.HORN_LIGHTS -> "Triggers an audible horn and exterior lights on ${d.car.name}."
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(GarageBook(garageContext).authorityLabel(d.car), color = Platinum, fontSize = 13.sp)
                    Text(detail, color = Silver, fontSize = 14.sp)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { dialogAction = null; onConfirmCommand(d, action) },
                    colors = ButtonDefaults.textButtonColors(contentColor = appearance.accent)
                ) { Text(if (action == Remote.HORN_LIGHTS) "Honk & Flash" else "Confirm", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { dialogAction = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = Titanium)
                ) { Text("Cancel") }
            }
        )
    }
}

// --- 1. HOME SCREEN (ZERO-SHIFT, TWO-TONE SATIN CHAMPAGNE & CARBON) ---

@Composable
private fun HomeScreen(
    feedback: String?,
    offline: Boolean,
    garageMenu: @Composable () -> Unit,
    garageOpen: Boolean,
    finishSetup: (() -> Unit)?,
    onGarage: () -> Unit,
    d: Dashboard,
    now: Instant,
    prefs: AppPrefs,
    presets: List<ClimatePreset>,
    homePresetSlots: List<String?>,
    schedules: List<WeeklySchedule>,
    scheduleLoginSaved: Boolean,
    timer: CountdownTimer?,
    onSync: () -> Unit,
    onSettings: () -> Unit,
    onOpenCharging: () -> Unit,
    onOpenHealth: () -> Unit,
    onHomeAction: (String) -> Unit,
    homeRowSaved: Boolean,
    onFlashShown: () -> Unit,
    onCustomizeHomeControls: () -> Unit,
    onTempStep: (Int) -> Unit,
    onExtendClimate: () -> Unit,
    onOpenClimate: () -> Unit,
    onOpenPresets: () -> Unit,
    onEditPreset: (String) -> Unit,
    onRunPreset: (ClimatePreset) -> Unit,
    onNewSchedule: () -> Unit,
    onOpenSchedules: () -> Unit,
    onClearDiagnostic: () -> Unit,
    onCancelWork: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val r = d.report
    val isBusy = d.busy != null && d.pendingAction == null
    val climateActive = d.history.climateIlluminated(r, now)
    val chargingActive = d.history.chargingIlluminated(r, now)
    val limitReached = d.controls.charging && r.isChargeLimitReached(chargingActive)
    val doorText = if (d.doorDelivery != null) "Checking doors…" else when (r.locked) {
        true -> "Locked"
        false -> "Unlocked"
        null -> "Lock —"
    }
    val energyPct = r.powertrainPercent(d.controls.ev)
    val animateReadings = appearance.motionMode == MotionMode.SMOOTH
    val rangeValue = r.efficiencyRange(d.controls.drive)?.let { units.distValue(it) }
    val shownRange by androidx.compose.animation.core.animateIntAsState(
        rangeValue ?: 0, tween(if (animateReadings) 300 else 0), label = "range")
    val shownEnergy by androidx.compose.animation.core.animateIntAsState(
        energyPct ?: 0, tween(if (animateReadings) 300 else 0), label = "energy")
    val tone = remember(r, d.controls, accent) { energyEscalation(r, d.controls.ev, accent, d.controls.drive) }
    val energyFlow = r.energyFlowDirection(now, climateActiveOverride = climateActive)
    val cautions = remember(r, units) { buildHealthCautions(r, units) }

    // Confirmed climate countdown (never ticks before vehicle confirmation!)
    val session = d.climateSession
    val remSec = if (climateActive && session != null) session.remainingSeconds(now.toEpochMilli()) else 0L
    val remFrac = if (climateActive && session != null) session.progressFraction(now.toEpochMilli()) else 0f
    val showTimer = climateActive && session != null && remSec > 0L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f).clickable(enabled = d.busy == null, onClick = onGarage)) {
                garageMenu()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        d.car.name,
                        color = Platinum,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val chevronRot by animateFloatAsState(
                        targetValue = if (garageOpen) 180f else 0f,
                        animationSpec = tween(if (appearance.motionMode == MotionMode.SMOOTH) 160 else 0),
                        label = "garageChevron"
                    )
                    Box(Modifier.graphicsLayer { rotationZ = chevronRot }) {
                        DownChevronGlyph(color = if (garageOpen) accent else Titanium, size = 14.dp)
                    }
                }
                Text(
                    if (offline) "Offline · Saved status" else d.freshness(now),
                    modifier = Modifier.clickable(onClickLabel = "Sync live", onClick = onSync),
                    color = if (offline || d.stale(now)) accent else Titanium,
                    fontSize = 12.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                HeaderIconButton(enabled = true, onClick = onSync, label = "Live sync") {
                    SyncGlyph(
                        color = if (d.syncing) accent else Titanium,
                        spinning = d.syncing
                    )
                }
                val update = availableRelease()
                HeaderIconButton(enabled = true, onClick = onSettings,
                    label = if (update == null) "Settings" else "Settings, update available") {
                    Box {
                        GearGlyph(color = Titanium)
                        if (update != null) Box(Modifier.align(Alignment.TopEnd).size(7.dp)
                            .background(accent, CircleShape))
                    }
                }
            }
        }

        val context = androidx.compose.ui.platform.LocalContext.current
        val authority = remember(d.car.id, context) {
            val book = GarageBook(context)
            if (book.keys().size > 1 && d.car.id in book.keys()) book.authorityLabel(d.car) else null
        }
        if (authority != null) Text(authority, color = Silver, fontSize = 12.sp)
        if (d.controls.service != Service.GENESIS || d.controls.drive != Drive.GAS && !d.controls.ev) {
            Text("${d.controls.service.label} · ${d.controls.drive.label}" +
                if (!d.controls.supported) " · Status only" else "", color = Silver, fontSize = 12.sp)
        }
        if (!d.controls.climate && d.controls.service != Service.GENESIS) {
            Text("Remote climate unavailable · Check equipment and service enrollment", color = Titanium, fontSize = 12.sp)
        }
        if (d.controls.drive == Drive.PHEV || d.controls.drive == Drive.HEV) {
            Text(hybridReading(d.report, units), color = accent, fontSize = 13.sp,
                modifier = Modifier.clickable(onClick = onOpenCharging).padding(vertical = 4.dp))
        }
        // Telemetry + Twin Parallel Energy Lines (Progressive Accent Escalation)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TrackRadius)
                .clickable(onClick = onOpenCharging)
                .padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        if (rangeValue != null) shownRange.toString() else "—",
                        color = tone.numColor,
                        fontSize = 38.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Text(units.dist.symbol, color = tone.unitColor, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 2.dp)
                ) {
                    if (d.controls.drive.isHybrid) {
                        Text(tone.tag ?: "Gasoline", color = if (tone.isLow) accent else Titanium, fontSize = 12.sp)
                    } else if (d.controls.charging && chargingActive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            BoltGlyph(color = accent, size = 12.dp)
                            val meta = buildString {
                                r.activeChargeLimit()?.let { append("$it%") }
                                r.chargeRemainMin?.let {
                                    if (isNotEmpty()) append(" · ")
                                    append(formatDurationMin(it))
                                }
                            }
                            if (meta.isNotEmpty()) {
                                Text(
                                    meta,
                                    color = accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    } else if (limitReached) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            CheckGlyph(color = accent, size = 11.dp)
                            Text(
                                "Limit",
                                color = Titanium,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else if (tone.isCritical && tone.tag != null) {
                        Text(
                            tone.tag,
                            color = appearance.accentForeground,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(accent)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    } else if (tone.tag != null) {
                        Text(tone.tag, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    } else if (!d.controls.ev) {
                        Text("Fuel", color = Titanium, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    Text(
                        if (energyPct != null) "$shownEnergy%" else "—%",
                        color = tone.numColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    ChevronGlyph(color = Titanium, size = 13.dp)
                }
            }
            TwinParallelLines(
                modifier = Modifier.fillMaxWidth(),
                progress = energyPct?.let { it / 100f } ?: 0f,
                targetProgress = if (d.controls.ev && d.controls.charging) r.acChargeLimit?.let { it / 100f } else null,
                flow = if (d.controls.ev && d.controls.charging) energyFlow else EnergyFlow.IDLE,
                lowEnergy = tone.isLow,
                breathe = tone.isCritical && !(d.controls.charging && r.charging == true),
                fillColor = tone.barColor,
                lineHeight = 3.dp,
                gap = 4.dp
            )
        }

        // Vehicle Illuminated Studio Silhouette Hero (tapping car opens Vehicle Status & Details, NOT Garage)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (finishSetup != null) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 146.dp).clickable(onClick = finishSetup),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Image(vehicleArtwork(d.car.id), contentDescription = null, modifier = Modifier.height(82.dp))
                    Text("Finish vehicle setup", color = accent, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                    Text("Choose your vehicle and paint color", color = Silver, fontSize = 13.sp)
                }
            } else Image(
                painter = vehicleArtwork(d.car.id),
                contentDescription = "Open vehicle status for ${d.car.name}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(146.dp)
                    .clickable(onClick = onOpenHealth)
            )

            // Zero-layout-shift inline status + edge-to-edge depleting Satin Champagne underline countdown bar
            // Unified TextStyle + explicit lineHeight keeps door lock & climate text locked on the exact same horizontal line.
            val statusTextStyle = LocalTextStyle.current.copy(
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum"
            )
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp)
            ) {
                Text(
                    text = doorText,
                    modifier = Modifier.clickable(onClickLabel = "Vehicle health", onClick = onOpenHealth),
                    color = if (r.locked == false) accent else Platinum,
                    style = statusTextStyle
                )
                Text(
                    text = "·",
                    color = Color(0xFF4F555D),
                    style = statusTextStyle
                )
                Column(
                    modifier = Modifier.width(IntrinsicSize.Max).clickable(enabled = d.controls.climate, onClick = onOpenClimate),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val tempShow = r.targetTempF ?: session?.temperature ?: d.climate.temperature
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val climateLabel = when {
                            d.pendingAction == Remote.START -> "Climate starting…"
                            d.pendingAction == Remote.STOP -> "Climate stopping…"
                            climateActive -> "Climate ${units.formatTemp(tempShow)}"
                            else -> "Climate off"
                        }
                        Text(
                            text = climateLabel,
                            color = if (climateActive) accent else Silver,
                            style = statusTextStyle
                        )
                        if (showTimer && d.pendingAction == null) {
                            val m = remSec / 60L
                            val s = remSec % 60L
                            Text("·", color = Color(0xFF4F555D), style = statusTextStyle)
                            Text(
                                text = "${m}m ${s.toString().padStart(2, '0')}s",
                                color = accent,
                                style = statusTextStyle
                            )
                        }
                    }
                    if (showTimer && d.pendingAction == null) {
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(accent.copy(alpha = 0.20f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(remFrac)
                                    .fillMaxHeight()
                                    .background(accent, RoundedCornerShape(1.dp))
                            )
                        }
                    }
                }
            }

            // Quiet single-line feedback / health entry cue (always tappable into Vehicle Health!)
            if (d.diagnostic != null) {
                DiagnosticCard(d.diagnostic, onClear = onClearDiagnostic)
            } else if (feedback != null && (
                d.notice != null || d.pendingAction == null || cautions.isNotEmpty() || session?.maxedOut == true
            )) {
                Text(feedback, color = accent, fontSize = 12.sp, maxLines = 1, modifier = Modifier.clickable(onClick = onOpenHealth))
            } else if (d.notice != null) {
                Text(
                    if (d.notice.endsWith(VERIFY)) "Unconfirmed · Tap to sync live" else d.notice,
                    color = accent,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clickable(onClickLabel = if (d.notice.endsWith(VERIFY)) "Sync live" else "Dismiss", onClick = onClearDiagnostic)
                )
            } else if (d.busy != null && d.pendingAction == null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(d.busy, color = Titanium, fontSize = 12.sp)
                    Text("Cancel", color = Silver, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onCancelWork))
                }
            } else if (session?.maxedOut == true && climateActive) {
                Text(
                    "Max extended · Start vehicle to reset",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            } else if (cautions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(TrackRadius)
                        .clickable(onClick = onOpenHealth)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BreathingDot(color = accent, size = 6.dp)
                    Text(
                        if (cautions.size == 1) cautions.first() else "${cautions.first()} · +${cautions.size - 1}",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    ChevronGlyph(color = Titanium, size = 12.dp)
                }
            } else {
                Row(
                    modifier = Modifier
                        .clip(TrackRadius)
                        .clickable(onClick = onOpenHealth)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val healthLine = r.battery12v?.let { "All systems normal · 12V $it%" } ?: "All systems normal"
                    androidx.compose.animation.Crossfade(
                        targetState = feedback,
                        animationSpec = tween(if (appearance.motionMode == MotionMode.OFF) 0 else 170),
                        label = "commandFeedback"
                    ) { message ->
                        Text(message ?: healthLine, color = if (message == null) Titanium else accent,
                            fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    ChevronGlyph(color = Titanium, size = 12.dp)
                }
            }
        }

        HomeControlGrid(d, now, prefs.homeControls, onHomeAction, onCustomizeHomeControls, homeRowSaved, onFlashShown)

        // Upfront Compact Temperature Strip (- 78° + · inline +10m · feature icons ›)
        if (d.controls.climate) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlatStepButton("−", enabled = !isBusy && d.climate.temperature > 62) {
                        onTempStep(-1)
                    }
                    Text(
                        units.formatTemp(d.climate.temperature),
                        color = Platinum,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        modifier = Modifier
                            .widthIn(min = 48.dp)
                            .clip(TrackRadius)
                            .clickable(onClick = onOpenClimate)
                            .padding(vertical = 2.dp)
                    )
                    FlatStepButton("+", enabled = !isBusy && d.climate.temperature < 82) {
                        onTempStep(1)
                    }
                }

                // Inline +10m Extend control in the open center (1:1 v097 luxury pill)
                if (climateActive) {
                    val isMax = session?.maxedOut == true
                    val isArmed = session?.extendedArmed == true
                    when {
                        isMax -> Text(
                            text = "Max",
                            color = Titanium,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(TrackRadius)
                                .clickable(onClick = onExtendClimate)
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                        isArmed -> Text(
                            text = "Extended",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                        else -> Row(
                            modifier = Modifier
                                .height(28.dp)
                                .luxButtonSurface(appearance, active = false, radiusDp = 7.dp)
                                .tactileClickable(onClick = onExtendClimate)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PlusClockGlyph(color = accent, size = 13.dp)
                            Text(
                                text = "+10m",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(ButtonRadius)
                        .clickable(onClick = onOpenClimate)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val dim = Color(0xFF454B53)
                    if (d.climate.defrost) FrontDefrostGlyph(color = accent, size = 15.dp)
                    if (d.controls.rearMirror) RearDefrostGlyph(color = if (d.climate.rearMirrorDefrost) accent else dim, size = 15.dp)
                    if (d.controls.steeringWheel) SteeringWheelHeatGlyph(color = if (d.climate.steeringWheelHeat) accent else dim, size = 15.dp)
                    if (d.controls.heat.any { it.isNotEmpty() }) {
                        val anySeat = d.climate.seats.any { it != 2 }
                        SeatGlyph(color = if (anySeat) accent else dim, mirror = false, heated = anySeat, size = 15.dp)
                    }
                    ChevronGlyph(color = Titanium, size = 13.dp)
                }
            }
        }

        // Modular 1-to-4 Home Presets Grid (1 row default -> 2 rows automatically when Slot 3 or 4 is filled)
        if (d.controls.climate) {
            HomePresetsSection(
                presets = presets,
                homePresetSlots = homePresetSlots,
                controls = d.controls,
                climateActive = climateActive,
                activePresetId = d.activePresetId,
                timer = timer,
                now = now,
                onOpenPresets = onOpenPresets,
                onEditPreset = onEditPreset,
                onRunPreset = onRunPreset
            )
        }

        if (d.controls.climate) {
            val upcoming = scheduleOverview(schedules, presets, now)
            val preset = upcoming.preset
            Row(
                modifier = Modifier.fillMaxWidth().luxCardSurface(appearance)
                    .tactileClickable(pressedScale = 0.985f, onClick = if (schedules.isEmpty()) onNewSchedule else onOpenSchedules)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ScheduleGlyph(if (preset != null) accent else Silver)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Schedules", color = Platinum, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (upcoming.summary.isNotEmpty()) {
                        Text(
                            if (scheduleLoginSaved) upcoming.summary else "Saved login required",
                            color = if (preset != null) accent else Silver, fontSize = 13.sp
                        )
                    }
                    if (scheduleLoginSaved && preset != null) {
                        Text(
                            "${preset.name} · ${units.formatTemp(preset.climate.temperature)}",
                            color = Silver, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HeaderIconButton(enabled = true, onClick = onNewSchedule, label = "New schedule") {
                    PlusGlyph(color = accent)
                }
            }
        }
    }
}

// Read sensor updates here so turning the phone only recomposes this card.
@Composable
private fun LocationCard(
    d: Dashboard,
    location: State<LiveLocationState>,
    now: Instant,
    onLights: () -> Unit,
    onHorn: () -> Unit,
    onLocationClick: () -> Unit,
    onLocationRefresh: () -> Unit,
    onOpenSurroundView: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val liveLocation by location
    val coords = d.effectiveCoords()
    val bearing = computeVehicleBearing(liveLocation, coords?.first, coords?.second, d.fix?.observed, now, units.dist)
    val blocked = d.disabledButtons(now)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "LOCATION",
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Medium
            )
            if (d.notice != null) {
                Text(
                    d.notice,
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (d.controls.supported && d.controls.location) Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .luxCardSurface(appearance, radiusDp = 12.dp)
                .perimeterSnakeBorder(active = d.locating, cornerRadius = 12.dp)
                .tactileClickable(enabled = !d.locating, onClick = onLocationClick)
                .padding(start = 14.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "GPS",
                        color = Titanium,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Medium
                    )
                    val quality = bearing?.quality ?: if (liveLocation.hasPermission) GpsQuality.APPROX else GpsQuality.LOW
                    GpsBars(quality = quality)
                    if (bearing?.quality == GpsQuality.LOW) {
                        Text("Est.", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (bearing != null && !d.locating) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = bearing.distanceLabel,
                            color = if (bearing.quality == GpsQuality.LOW) Silver else Platinum,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = when {
                                bearing.arrowRotationDeg != null -> bearing.cardinal
                                liveLocation.phoneHeadingDeg == null -> "No heading"
                                else -> "GPS uncertain"
                            },
                            color = Titanium,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(bottom = 1.dp)
                        )
                    }
                } else {
                    val fallback = when {
                        d.locating -> "Locating vehicle…"
                        coords != null && !liveLocation.hasPermission -> "Open map · Enable compass"
                        coords != null -> "Waiting for phone GPS…"
                        else -> "Authenticate to locate"
                    }
                    Text(
                        text = fallback,
                        color = Platinum,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (bearing?.arrowRotationDeg != null && !d.locating) IsometricCompass3D(
                    bearingDeg = bearing.arrowRotationDeg,
                    quality = bearing?.quality ?: GpsQuality.LOW,
                    modifier = Modifier.width(78.dp).height(58.dp)
                )
                ExternalLinkGlyph(color = Titanium, size = 13.dp)
            }
        }

        if (coords != null && d.controls.supported && d.controls.location) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val source = when {
                    d.fix?.requested != true -> "Vehicle status"
                    d.controls.service == Service.KIA -> "Kia sync"
                    else -> "Find My Car"
                }
                val accuracy = d.fix?.hdop?.let { " · HDOP $it" }.orEmpty()
                Text(locationAgeLabel(d.fix?.observed, now) + "\n" + source + accuracy, modifier = Modifier.weight(1f),
                    color = Silver, fontSize = 12.sp)
                Text("Refresh GPS", color = accent, fontSize = 13.sp,
                    modifier = Modifier.tactileClickable(enabled = !d.locating, onClick = onLocationRefresh)
                        .padding(12.dp))
            }
        }
        if (d.controls.supported && d.controls.camera) Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp)
                .luxCardSurface(appearance)
                .tactileClickable(onClick = onOpenSurroundView)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Camera360Glyph(color = if (d.svm.snapshot != null || d.svm.busyLabel != null) accent else Silver, size = 16.dp)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        "Surround View",
                        color = Platinum,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        when {
                            d.svm.busyLabel != null -> d.svm.busyLabel
                            d.svm.snapshot != null -> "${d.svm.snapshot.sourceLabel} · 360° ready"
                            else -> "360° exterior cameras"
                        },
                        color = if (d.svm.busyLabel != null) accent else Titanium,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            ChevronGlyph(color = Titanium, size = 13.dp)
        }

        // Dedicated Find-My-Car Controls (always accessible even when not pinned to Home)
        if (d.controls.permits(Remote.LIGHTS) || d.controls.permits(Remote.HORN_LIGHTS)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val lightsPending = d.pendingAction == Remote.LIGHTS
                val lightsEnabled = Remote.LIGHTS !in blocked
                if (d.controls.permits(Remote.LIGHTS)) Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .luxButtonSurface(appearance, active = lightsPending, radiusDp = 10.dp)
                        .perimeterSnakeBorder(active = lightsPending, cornerRadius = 10.dp)
                        .tactileClickable(enabled = lightsEnabled, onClick = onLights)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    LightsGlyph(
                        color = if (lightsPending) accent else if (lightsEnabled) Platinum else BrushedSteel,
                        size = 15.dp
                    )
                    Text(
                        text = if (lightsPending) "Flashing…" else "Flash Lights",
                        color = if (lightsPending) accent else if (lightsEnabled) Platinum else BrushedSteel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val hornPending = d.pendingAction == Remote.HORN_LIGHTS
                val hornEnabled = Remote.HORN_LIGHTS !in blocked
                if (d.controls.permits(Remote.HORN_LIGHTS)) Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .luxButtonSurface(appearance, active = hornPending, radiusDp = 10.dp)
                        .perimeterSnakeBorder(active = hornPending, cornerRadius = 10.dp)
                        .tactileClickable(enabled = hornEnabled, onClick = onHorn)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    HornGlyph(
                        color = if (hornPending) accent else if (hornEnabled) Platinum else BrushedSteel,
                        size = 15.dp
                    )
                    Text(
                        text = if (hornPending) "Honking…" else "Horn & Lights",
                        color = if (hornPending) accent else if (hornEnabled) Platinum else BrushedSteel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// --- 2. SMART CHARGING HUB (UNIFIED ANIMATED MIRRORED TWIN-LINE GAUGE + CONFIRMATION MODAL) ---

private data class PendingLimitChange(
    val mode: String, // "AC" or "DC"
    val from: Int,
    val to: Int
)

@Composable
private fun ChargingScreen(
    d: Dashboard,
    now: Instant,
    efficiencySummary: EfficiencySummary,
    odometerMiles: Double?,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onSetLimits: (Int, Int) -> Unit,
    onToggleTripBoost: () -> Unit,
    onOpenEfficiency: () -> Unit,
    onStartCharge: () -> Unit,
    onStopCharge: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val r = d.report
    val isBusy = d.busy != null && d.pendingAction == null
    val blocked = d.disabledButtons(now)
    val climateActive = d.history.climateIlluminated(r, now)
    val chargingActive = d.history.chargingIlluminated(r, now)
    val limitReached = d.controls.charging && r.isChargeLimitReached(chargingActive)
    val flow = r.energyFlowDirection(now, climateActiveOverride = climateActive)
    val tone = remember(r, accent) { energyEscalation(r, isEv = true, accent = accent) }
    val isActivelyCharging = r.pluggedIn == true && chargingActive

    val hybrid = d.controls.drive.isHybrid
    val editable = d.canEditTargets()
    val savedAc = (r.acChargeLimit ?: 80).coerceIn(50, 100)
    val savedDc = (r.dcChargeLimit ?: 90).coerceIn(50, 100)
    val isDcPlug = r.isDcPlugged()
    val activeTarget = if (isDcPlug) savedDc else savedAc
    val activeModeTag = if (isDcPlug) "DC" else "AC"
    var pendingChange by remember(r.acChargeLimit, r.dcChargeLimit) { mutableStateOf<PendingLimitChange?>(null) }

    val displayAc = if (pendingChange?.mode == "AC") pendingChange!!.to else savedAc
    val displayDc = if (pendingChange?.mode == "DC") pendingChange!!.to else savedDc
    val currentSoc = r.battery ?: 0
    val projectedRange = remember(r.rangeMiles, r.battery, activeTarget) {
        if (r.rangeMiles != null && r.battery != null && r.battery!! > 0) {
            ((r.rangeMiles!!.toFloat() / r.battery!!) * activeTarget).roundToInt()
        } else null
    }
    val formattedRange = r.rangeMiles?.let { units.formatDist(it) } ?: "— ${units.dist.symbol}"
    val subStatus = when {
        r.pluggedIn != true && flow == EnergyFlow.DRAINING ->
            if (r.driving == true) "Draining · Driving" else "Draining · Climate active"
        r.pluggedIn != true ->
            if (tone.tag != null && !tone.isCritical) "${tone.tag} · $formattedRange left"
            else "Unplugged · $formattedRange available"
        chargingActive ->
            r.chargeRemainMin?.let { "Charging · ${formatDurationMin(it)} left" } ?: "Charging active · Target $activeTarget%"
        limitReached ->
            "Charged to $activeTarget% limit · $formattedRange"
        else -> "Plugged in · Paused · $formattedRange"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(
            title = if (hybrid) d.controls.drive.label else "Charging",
            onBack = onBack,
            trailing = {
                HeaderIconButton(enabled = true, onClick = onSync, label = "Live sync") {
                    SyncGlyph(color = if (d.syncing) accent else Titanium, spinning = d.syncing)
                }
            }
        )

        val age = r.observed?.takeUnless { it.isAfter(now) }?.let {
            val seconds = java.time.Duration.between(it, now).seconds
            if (seconds < 60) "just now" else "${formatCompactAge(it, now)} ago"
        }
        Text(
            when {
                d.syncing -> "Updating vehicle status…"
                age == null -> "Vehicle report time unknown"
                else -> "Vehicle report · $age"
            },
            color = if (r.freshAt(now)) Titanium else Silver,
            fontSize = 12.sp
        )

        if (hybrid) {
            HybridOverview(d, chargingActive, editable)
        } else {
            // Hero SoC + At Target (Progressive Accent Escalation + Limit Reached)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            r.battery?.let { "$it%" } ?: "—%",
                            color = tone.numColor,
                            fontSize = 46.sp,
                            lineHeight = 48.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        if (limitReached) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(bottom = 6.dp)
                            ) {
                                CheckGlyph(color = accent, size = 13.dp)
                                Text(
                                    "$activeTarget% $activeModeTag",
                                    color = accent,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        } else {
                            Text(
                                "→ $activeTarget% $activeModeTag",
                                color = accent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(bottom = 6.dp),
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (r.pluggedIn != true && tone.isCritical && tone.tag != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                tone.tag,
                                color = appearance.accentForeground,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(accent)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                            Text(
                                "$formattedRange left",
                                color = accent,
                                fontSize = 12.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    } else {
                        Text(
                            subStatus,
                            color = if (tone.isLow && !chargingActive) accent else Silver,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("AT $activeModeTag TARGET", color = Titanium, fontSize = 11.sp, letterSpacing = 1.2.sp)
                    Text(
                        projectedRange?.let { units.formatDist(it) } ?: "— ${units.dist.symbol}",
                        color = Platinum,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp),
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        if (editable) {
            // Unified Charging & Mirrored Twin-Line Vernier Target Gauge (Upper = AC, Lower = DC)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "CHARGING & LIMITS",
                        color = Titanium,
                        fontSize = 11.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val statusTint = when {
                            isActivelyCharging -> accent
                            limitReached -> accent
                            flow == EnergyFlow.DRAINING -> accent
                            tone.isLow && r.pluggedIn != true -> accent
                            else -> Titanium
                        }
                        if (limitReached) CheckGlyph(color = statusTint, size = 12.dp)
                        else BoltGlyph(color = statusTint, size = 11.dp)
                        Text(
                            text = when {
                                isActivelyCharging -> "Active · $activeModeTag"
                                limitReached -> "Limit reached"
                                flow == EnergyFlow.DRAINING -> "Draining"
                                r.pluggedIn == true -> "Paused · Ready"
                                else -> "Unplugged"
                            },
                            color = statusTint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }

                MirroredChargeLimitGauge(
                    soc = currentSoc,
                    acLimit = displayAc,
                    dcLimit = displayDc,
                    isCharging = isActivelyCharging,
                    tone = tone,
                    enabled = !isBusy,
                    onRequestChange = { mode, fromVal, toVal ->
                        if (toVal != fromVal) {
                            pendingChange = PendingLimitChange(mode = mode, from = fromVal, to = toVal)
                        }
                    }
                )
            }

            // One-Tap Trip Boost · 100%
            val boostOn = d.tripBoost.active
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance, accentBorder = boostOn, radiusDp = 11.dp)
                    .tactileClickable(enabled = !isBusy, onClick = onToggleTripBoost)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BoltGlyph(color = accent, size = 12.dp)
                        Text(
                            "Trip Boost · 100%",
                            color = if (boostOn) accent else Platinum,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        if (boostOn) "AC set to 100% · Reverts to ${d.tripBoost.revertAcLimit}% at 6:00 AM"
                        else "One-time 100% top-off · Auto-reverts",
                        color = Titanium,
                        fontSize = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .then(
                            if (boostOn) Modifier.clip(RoundedCornerShape(6.dp)).background(accent)
                            else Modifier.luxButtonSurface(appearance, active = false, radiusDp = 6.dp)
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (boostOn) "Active" else "Boost",
                        color = if (boostOn) appearance.accentForeground else Silver,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (!hybrid) {
            // 3 Separate Passive Estimate Cards
            val acDone = r.battery != null && r.battery!! >= savedAc
            val dcDone = r.battery != null && r.battery!! >= savedDc
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChargeEstimateCard(
                    "LEVEL 2",
                    if (acDone) "Done" else formatDurationMin(r.chargeEstL2Min),
                    Modifier.weight(1f),
                    valueColor = if (acDone) accent else Platinum
                )
                ChargeEstimateCard(
                    "DC FAST",
                    if (dcDone) "Done" else formatDurationMin(r.chargeEstDcMin),
                    Modifier.weight(1f),
                    valueColor = if (dcDone) accent else Platinum
                )
                ChargeEstimateCard(
                    "PLUG",
                    if (r.pluggedIn == true) "Connected" else "Unplugged",
                    Modifier.weight(1f),
                    valueColor = if (r.pluggedIn == true) accent else Silver
                )
            }
        }

        // Compact Living Efficiency Card (placed directly above Start / Stop Charging CTA per v097 mockup)
        CompactEfficiencyCard(
            d = d,
            summary = efficiencySummary,
            odometerMiles = odometerMiles,
            onClick = onOpenEfficiency
        )

        if (hybrid) Text("Fuel efficiency includes distance driven on battery power.",
            color = Titanium, fontSize = 12.sp)
        if (d.controls.permits(Remote.CHARGE_START)) {
            // Start / Stop Charging Primary Button (calm matte disabled state when charge limit is reached)
            val chargePending = d.pendingAction == Remote.CHARGE_START || d.pendingAction == Remote.CHARGE_STOP
            val canToggleCharge = (!hybrid || chargingActive || r.charging == false) && (
                (chargingActive && Remote.CHARGE_STOP !in blocked) ||
                    (!chargingActive && r.pluggedIn == true && !limitReached && Remote.CHARGE_START !in blocked)
                )
            val ctaAccentFill = !chargePending && !chargingActive && r.pluggedIn == true && !limitReached && canToggleCharge
            val ctaTextColor = when {
                chargePending -> accent
                chargingActive -> Platinum
                ctaAccentFill -> appearance.accentForeground
                limitReached -> Titanium
                else -> Color(0xFF5C626B)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .then(
                        when {
                            chargePending -> Modifier.clip(appearance.buttonRadius).background(PendingSurface)
                            ctaAccentFill -> Modifier.clip(appearance.buttonRadius).background(accent)
                            chargingActive -> Modifier.luxButtonSurface(appearance, active = true)
                            else -> Modifier.luxCardSurface(appearance, radiusDp = appearance.buttonRadiusDp)
                        }
                    )
                    .perimeterSnakeBorder(active = chargePending, cornerRadius = appearance.buttonRadiusDp)
                    .tactileClickable(enabled = canToggleCharge) {
                        if (chargingActive) onStopCharge() else onStartCharge()
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                if (limitReached && !chargePending) {
                    CheckGlyph(color = accent, size = 14.dp)
                } else {
                    BoltGlyph(color = ctaTextColor, size = 14.dp)
                }
                Text(
                    when {
                        d.pendingAction == Remote.CHARGE_START -> "Starting…"
                        d.pendingAction == Remote.CHARGE_STOP -> "Stopping…"
                        chargingActive -> "Stop Charging"
                        limitReached -> "Charge limit reached"
                        hybrid && (r.pluggedIn == null || r.charging == null) -> "Charging status unavailable"
                        r.pluggedIn == true -> "Start Charging"
                        else -> "Plug in to charge"
                    },
                    color = ctaTextColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

    }

    // Confirmation Modal before saving AC / DC charge limit change
    pendingChange?.takeIf { editable }?.let { pend ->
        val electricMiles = if (hybrid) r.electricRangeMiles else r.rangeMiles
        val pendEstRange = if (electricMiles != null && r.battery != null && r.battery!! > 0) {
            ((electricMiles.toFloat() / r.battery!!) * pend.to).roundToInt()
        } else null
        AlertDialog(
            onDismissRequest = { pendingChange = null },
            containerColor = Color(0xFF131519),
            titleContentColor = Platinum,
            textContentColor = Silver,
            shape = PanelRadius,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .luxButtonSurface(appearance, active = false, radiusDp = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BoltGlyph(color = accent, size = 16.dp)
                    }
                    Text(
                        "Change ${pend.mode} charge limit?",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Update ${if (pend.mode == "AC") "AC (Home / Level 2)" else "DC Fast Charge"} limit on ${d.car.name}.",
                        color = Titanium,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xB808090C))
                            .border(1.dp, accent.copy(alpha = 0.24f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "${pend.from}%",
                                color = Titanium,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text("→", color = accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${pend.to}%",
                                color = accent,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        if (pendEstRange != null) {
                            Text(
                                "~${units.formatDist(pendEstRange)}",
                                color = Silver,
                                fontSize = 12.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nextAc = if (pend.mode == "AC") pend.to else savedAc
                        val nextDc = if (pend.mode == "DC") pend.to else savedDc
                        pendingChange = null
                        onSetLimits(nextAc, nextDc)
                    },
                    shape = appearance.buttonRadius,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = appearance.accentForeground
                    )
                ) {
                    Text("Accept", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingChange = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = Silver)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ChargeEstimateCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Platinum
) {
    val appearance = LocalAppearance.current
    Column(
        modifier = modifier
            .luxCardSurface(appearance, radiusDp = 9.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = Titanium, fontSize = 10.sp, letterSpacing = 1.0.sp)
        Text(value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(fontFeatureSettings = "tnum"))
    }
}

/**
 * Unified Animated Mirrored Twin-Line Vernier Charge Limit Gauge (1:1 v097 mockup):
 * - Upper half = AC LIMIT + upper diamond (stem y=30..46, diamond y=17..33)
 * - Lower half = DC LIMIT + mirrored lower diamond (stem y=50..66, diamond y=63..79)
 * - Tight 4px separation between AC (y=41) and DC (y=50) bars — two halves of the same coin
 * - Option 1 active charging wave: translucent accent base (0.44) + bright Platinum-white gliding wave + crisp white frontier bead
 * - Split-hemisphere drag dims the opposite half (0.34) and snaps in Genesis API 10% increments (50..100%)
 */
@Composable
private fun MirroredChargeLimitGauge(
    soc: Int,
    acLimit: Int,
    dcLimit: Int,
    isCharging: Boolean,
    tone: EnergyEscalation,
    enabled: Boolean,
    onRequestChange: (mode: String, from: Int, to: Int) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val accentBright = appearance.accentBright
    val smooth = appearance.motionMode == MotionMode.SMOOTH

    var widthPx by remember { mutableFloatStateOf(1f) }
    var heightPx by remember { mutableFloatStateOf(1f) }
    var dragMode by remember { mutableStateOf<String?>(null) }
    var dragValue by remember { mutableStateOf<Int?>(null) }

    val displayAc = if (dragMode == "AC" && dragValue != null) dragValue!! else acLimit
    val displayDc = if (dragMode == "DC" && dragValue != null) dragValue!! else dcLimit

    val savedAcState by rememberUpdatedState(acLimit)
    val savedDcState by rememberUpdatedState(dcLimit)
    val requestCb by rememberUpdatedState(onRequestChange)

    val wavePhase = if (isCharging && smooth) {
        val transition = rememberInfiniteTransition(label = "mirroredChargeWave")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "waveProgress"
        )
        anim
    } else 0f

    val breatheAlpha = if (tone.isCritical && !isCharging && smooth) {
        val transition = rememberInfiniteTransition(label = "mirroredCriticalBreathe")
        val anim by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.42f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "criticalAlpha"
        )
        anim
    } else 1f

    fun valueForX(x: Float): Int {
        val pad = widthPx * (14f / 330f)
        val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
        val rawPct = (((x - pad) / usable) * 100f).coerceIn(50f, 100f)
        return ((rawPct / 10f).roundToInt() * 10).coerceIn(50, 100)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .luxCardSurface(appearance, accentBorder = isCharging, radiusDp = 12.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .onSizeChanged {
                    widthPx = it.width.toFloat().coerceAtLeast(1f)
                    heightPx = it.height.toFloat().coerceAtLeast(1f)
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val mode = if (offset.y < heightPx / 2f) "AC" else "DC"
                        val next = valueForX(offset.x)
                        val fromVal = if (mode == "AC") savedAcState else savedDcState
                        if (next != fromVal) {
                            requestCb(mode, fromVal, next)
                        }
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val mode = if (offset.y < heightPx / 2f) "AC" else "DC"
                            val next = valueForX(offset.x)
                            dragMode = mode
                            dragValue = next
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val next = valueForX(change.position.x)
                            if (next != dragValue) {
                                dragValue = next
                            }
                        },
                        onDragEnd = {
                            val mode = dragMode
                            val finalVal = dragValue
                            dragMode = null
                            dragValue = null
                            if (mode != null && finalVal != null) {
                                val fromVal = if (mode == "AC") savedAcState else savedDcState
                                if (finalVal != fromVal) {
                                    requestCb(mode, fromVal, finalVal)
                                }
                            }
                        },
                        onDragCancel = {
                            dragMode = null
                            dragValue = null
                        }
                    )
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val sx = size.width / 330f
                val sy = size.height / 96f
                val pad = 14f * sx
                val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                fun xFor(pct: Int) = pad + usable * (pct.coerceIn(0, 100) / 100f)

                val socX = xFor(soc)
                val acX = xFor(displayAc)
                val dcX = xFor(displayDc)
                val barH = 5f * sy
                val corner = CornerRadius(2.5f * sx, 2.5f * sy)

                val acAlpha = if (dragMode == "DC") 0.34f else 1f
                val dcAlpha = if (dragMode == "AC") 0.34f else 1f
                val idleBarColor = tone.barColor.copy(alpha = tone.barColor.alpha * breatheAlpha)

                // Helper paints for crisp native canvas text labels
                fun makePaint(color: Color, sizeSp: Float, bold: Boolean, align: android.graphics.Paint.Align): android.graphics.Paint =
                    android.graphics.Paint().apply {
                        isAntiAlias = true
                        this.color = color.toArgb()
                        textSize = sizeSp * sy
                        textAlign = align
                        letterSpacing = if (sizeSp <= 11.2f) 0.12f else 0f
                        typeface = android.graphics.Typeface.create(
                            android.graphics.Typeface.DEFAULT,
                            if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
                        )
                    }

                // === UPPER HALF: AC ===
                val acAccent = accent.copy(alpha = acAlpha)
                val acMuted = Titanium.copy(alpha = acAlpha)
                val acTickInactive = Color(0xFF464C54).copy(alpha = acAlpha)

                // "AC LIMIT" label (top-left)
                val acPrefixPaint = makePaint(acAccent, 11f, true, android.graphics.Paint.Align.LEFT)
                val acSuffixPaint = makePaint(acMuted, 11f, false, android.graphics.Paint.Align.LEFT)
                drawContext.canvas.nativeCanvas.drawText("AC ", pad, 28f * sy, acPrefixPaint)
                val acPrefixW = acPrefixPaint.measureText("AC ")
                drawContext.canvas.nativeCanvas.drawText("LIMIT", pad + acPrefixW, 28f * sy, acSuffixPaint)

                // Upper 10% snapping ticks (50..100%)
                for (pt in 50..100 step 10) {
                    val tx = xFor(pt)
                    val isAct = pt == displayAc
                    drawLine(
                        color = if (isAct) acAccent else acTickInactive,
                        start = Offset(tx, 35f * sy),
                        end = Offset(tx, 39f * sy),
                        strokeWidth = (if (isAct) 2.0f else 1.15f) * sx
                    )
                }

                // Upper AC bar (y = 41..46)
                val acY = 41f * sy
                drawRoundRect(Color(0xFF23272D).copy(alpha = acAlpha), Offset(pad, acY), Size(usable, barH), corner)
                drawRoundRect(
                    (if (isCharging) Color(0xFF343840) else Color(0xFF4A5059)).copy(alpha = acAlpha),
                    Offset(pad, acY),
                    Size((acX - pad).coerceAtLeast(0f), barH),
                    corner
                )
                if (isCharging) {
                    // Option 1: Deep translucent accent fill + high-contrast white gliding wave + crisp white frontier bead
                    drawRoundRect(
                        accent.copy(alpha = 0.44f * acAlpha),
                        Offset(pad, acY),
                        Size((socX - pad).coerceAtLeast(0f), barH),
                        corner
                    )
                    val targetW = (acX - pad).coerceAtLeast(0f)
                    if (targetW > 2f && smooth) {
                        val acClip = Path().apply {
                            addRoundRect(RoundRect(pad, acY, pad + targetW, acY + barH, corner))
                        }
                        clipPath(acClip) {
                            val waveW = 92f * sx
                            val travel = usable + waveW
                            val startX = pad - waveW + travel * wavePhase
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0.00f to Color.Transparent,
                                    0.32f to accentBright.copy(alpha = 0.72f * acAlpha),
                                    0.56f to Color.White.copy(alpha = 0.98f * acAlpha),
                                    0.78f to accentBright.copy(alpha = 0.65f * acAlpha),
                                    1.00f to Color.Transparent,
                                    startX = startX,
                                    endX = startX + waveW
                                ),
                                topLeft = Offset(startX, acY),
                                size = Size(waveW, barH)
                            )
                        }
                    }
                    // Crisp white frontier bead marking exact live SoC
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.95f * acAlpha),
                        topLeft = Offset((socX - 3f * sx).coerceAtLeast(pad), 40.5f * sy),
                        size = Size(4f * sx, 6f * sy),
                        cornerRadius = CornerRadius(2f * sx, 2f * sy)
                    )
                } else {
                    drawRoundRect(
                        idleBarColor.copy(alpha = idleBarColor.alpha * acAlpha),
                        Offset(pad, acY),
                        Size((socX - pad).coerceAtLeast(0f), barH),
                        corner
                    )
                }

                // Upper AC stem + tight upper diamond
                drawLine(acAccent, Offset(acX, 30f * sy), Offset(acX, 46f * sy), strokeWidth = 2.2f * sx)
                val acDiamond = Path().apply {
                    moveTo(acX, 17f * sy)
                    lineTo(acX + 7f * sx, 25f * sy)
                    lineTo(acX, 33f * sy)
                    lineTo(acX - 7f * sx, 25f * sy)
                    close()
                }
                drawPath(acDiamond, acAccent)
                val acValPaint = makePaint(acAccent, 12f, true, android.graphics.Paint.Align.RIGHT)
                val acLabelX = (acX - 13f * sx).coerceAtLeast(92f * sx)
                drawContext.canvas.nativeCanvas.drawText("$displayAc%", acLabelX, 29f * sy, acValPaint)

                // === LOWER HALF: DC (Mirrored) ===
                val dcAccent = accent.copy(alpha = dcAlpha)
                val dcMuted = Titanium.copy(alpha = dcAlpha)
                val dcTickInactive = Color(0xFF464C54).copy(alpha = dcAlpha)

                val dcY = 50f * sy
                drawRoundRect(Color(0xFF23272D).copy(alpha = dcAlpha), Offset(pad, dcY), Size(usable, barH), corner)
                drawRoundRect(
                    Color(0xFF4A5059).copy(alpha = dcAlpha),
                    Offset(pad, dcY),
                    Size((dcX - pad).coerceAtLeast(0f), barH),
                    corner
                )
                drawRoundRect(
                    (if (isCharging) Platinum else idleBarColor).copy(alpha = (if (isCharging) 1f else idleBarColor.alpha) * dcAlpha),
                    Offset(pad, dcY),
                    Size((socX - pad).coerceAtLeast(0f), barH),
                    corner
                )

                // Lower 10% snapping ticks (50..100%)
                for (pt in 50..100 step 10) {
                    val tx = xFor(pt)
                    val isAct = pt == displayDc
                    drawLine(
                        color = if (isAct) dcAccent else dcTickInactive,
                        start = Offset(tx, 57f * sy),
                        end = Offset(tx, 61f * sy),
                        strokeWidth = (if (isAct) 2.0f else 1.15f) * sx
                    )
                }

                // Lower DC stem + mirrored tight lower diamond
                drawLine(dcAccent, Offset(dcX, 50f * sy), Offset(dcX, 66f * sy), strokeWidth = 2.2f * sx)
                val dcDiamond = Path().apply {
                    moveTo(dcX, 63f * sy)
                    lineTo(dcX + 7f * sx, 71f * sy)
                    lineTo(dcX, 79f * sy)
                    lineTo(dcX - 7f * sx, 71f * sy)
                    close()
                }
                drawPath(dcDiamond, dcAccent)
                val dcValPaint = makePaint(dcAccent, 12f, true, android.graphics.Paint.Align.RIGHT)
                val dcLabelX = (dcX - 13f * sx).coerceAtLeast(92f * sx)
                drawContext.canvas.nativeCanvas.drawText("$displayDc%", dcLabelX, 75f * sy, dcValPaint)

                // "DC LIMIT" label (bottom-left)
                val dcPrefixPaint = makePaint(dcAccent, 11f, true, android.graphics.Paint.Align.LEFT)
                val dcSuffixPaint = makePaint(dcMuted, 11f, false, android.graphics.Paint.Align.LEFT)
                drawContext.canvas.nativeCanvas.drawText("DC ", pad, 75f * sy, dcPrefixPaint)
                val dcPrefixW = dcPrefixPaint.measureText("DC ")
                drawContext.canvas.nativeCanvas.drawText("LIMIT", pad + dcPrefixW, 75f * sy, dcSuffixPaint)
            }
        }
    }
}

// --- 3. PASSIVE TOP-DOWN VEHICLE HEALTH SCREEN (1:1 v092 — EXACT-ANCHORED 45° LEADERS, 4 TIRES, TWIN HEADLIGHTS, 3 CARDS) ---

@Composable
private fun VehicleHealthScreen(
    d: Dashboard,
    now: Instant,
    liveLocation: State<LiveLocationState>,
    showLocation: Boolean,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onLights: () -> Unit,
    onHorn: () -> Unit,
    onLocationClick: () -> Unit,
    onLocationRefresh: () -> Unit,
    onOpenSurroundView: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val accentDeep = appearance.accentDeep
    val units = LocalUnits.current
    val r = d.report
    val cautions = remember(r, units) { buildHealthCautions(r, units) }

    // Location is the last card. Keep its initial position separate from normal Health visits.
    val scroll = if (showLocation) remember { androidx.compose.foundation.ScrollState(Int.MAX_VALUE) }
        else rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ScreenHeader(
            title = "Vehicle Status",
            onBack = onBack,
            trailing = {
                HeaderIconButton(enabled = true, onClick = onSync, label = "Live sync") {
                    SyncGlyph(color = if (d.syncing) accent else Titanium, spinning = d.syncing)
                }
            }
        )

        // Compact Top-Down Blueprint sized so Status + Auxiliary Cards + Location fit on one screen without scrolling
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(242.dp),
            contentAlignment = Alignment.Center
        ) {
            val canvasW = maxWidth
            val canvasH = maxHeight
            val flWarn = r.tireWarnings.getOrNull(0) == true
            val frWarn = r.tireWarnings.getOrNull(1) == true
            val rlWarn = r.tireWarnings.getOrNull(2) == true
            val rrWarn = r.tireWarnings.getOrNull(3) == true
            val flWin = r.windowsOpen.getOrNull(0) == true
            val frWin = r.windowsOpen.getOrNull(1) == true
            val rlWin = r.windowsOpen.getOrNull(2) == true
            val rrWin = r.windowsOpen.getOrNull(3) == true
            val anyRightWin = frWin || rrWin
            val anyLeftWin = flWin || rlWin

            Canvas(Modifier.fillMaxSize()) {
                val scale = minOf(size.width / 350f, size.height / 364f)
                val ox = (size.width - 350f * scale) / 2f
                val oy = (size.height - 364f * scale) / 2f
                fun px(x: Float) = ox + x * scale
                fun py(y: Float) = oy + y * scale

                val leaderStroke = Stroke(width = 1.35f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
                fun drawTireLeader(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, warn: Boolean) {
                    val c = if (warn) accent else BrushedSteel
                    val dotC = if (warn) accent else Color(0xFF5C626B)
                    val path = Path().apply {
                        moveTo(px(x1), py(y1))
                        lineTo(px(x2), py(y2))
                        lineTo(px(x3), py(y2))
                    }
                    drawPath(path, c, style = leaderStroke)
                    drawCircle(dotC, radius = 2.6f * scale, center = Offset(px(x1), py(y1)))
                }

                // 45° Tire Leader Lines (exact v092 coordinates)
                drawTireLeader(118f, 92f, 98f, 72f, 85f, flWarn)
                drawTireLeader(232f, 92f, 252f, 72f, 265f, frWarn)
                drawTireLeader(118f, 260f, 98f, 280f, 85f, rlWarn)
                drawTireLeader(232f, 260f, 252f, 280f, 265f, rrWarn)

                // Window-open leader lines (only when a window is open)
                if (anyRightWin) {
                    val wy = if (frWin) 168f else 222f
                    val path = Path().apply {
                        moveTo(px(223f), py(wy))
                        lineTo(px(244f), py(wy - 21f))
                        lineTo(px(256f), py(wy - 21f))
                    }
                    drawPath(path, accent, style = leaderStroke)
                    drawCircle(accent, radius = 2.8f * scale, center = Offset(px(223f), py(wy)))
                }
                if (anyLeftWin) {
                    val wy = if (flWin) 168f else 222f
                    val path = Path().apply {
                        moveTo(px(127f), py(wy))
                        lineTo(px(106f), py(wy - 21f))
                        lineTo(px(94f), py(wy - 21f))
                    }
                    drawPath(path, accent, style = leaderStroke)
                    drawCircle(accent, radius = 2.8f * scale, center = Offset(px(127f), py(wy)))
                }

                // Tailgate open drop line
                if (r.trunkOpen == true) {
                    drawLine(accent, Offset(px(175f), py(332f)), Offset(px(175f), py(346f)), strokeWidth = 1.4f * scale)
                }

                // 4 Rounded Tires
                val tireCorner = CornerRadius(3f * scale, 3f * scale)
                drawRoundRect(if (flWarn) accent else Color(0xFF262A30), Offset(px(118f), py(70f)), Size(9f * scale, 44f * scale), tireCorner)
                drawRoundRect(if (frWarn) accent else Color(0xFF262A30), Offset(px(223f), py(70f)), Size(9f * scale, 44f * scale), tireCorner)
                drawRoundRect(if (rlWarn) accent else Color(0xFF262A30), Offset(px(118f), py(238f)), Size(9f * scale, 44f * scale), tireCorner)
                drawRoundRect(if (rrWarn) accent else Color(0xFF262A30), Offset(px(223f), py(238f)), Size(9f * scale, 44f * scale), tireCorner)

                // Side Mirrors (filled #121416, stroked #393D42)
                val leftMirror = Path().apply {
                    moveTo(px(126f), py(112f))
                    cubicTo(px(117f), py(112f), px(110f), py(117f), px(109f), py(122f))
                    cubicTo(px(108f), py(125f), px(112f), py(127f), px(118f), py(125f))
                    lineTo(px(126f), py(121f))
                }
                val rightMirror = Path().apply {
                    moveTo(px(224f), py(112f))
                    cubicTo(px(233f), py(112f), px(240f), py(117f), px(241f), py(122f))
                    cubicTo(px(242f), py(125f), px(238f), py(127f), px(232f), py(125f))
                    lineTo(px(224f), py(121f))
                }
                drawPath(leftMirror, Color(0xFF121416))
                drawPath(leftMirror, BrushedSteel, style = Stroke(width = 1.4f * scale, cap = StrokeCap.Round))
                drawPath(rightMirror, Color(0xFF121416))
                drawPath(rightMirror, BrushedSteel, style = Stroke(width = 1.4f * scale, cap = StrokeCap.Round))

                // Sculpted Top-Down GV70 Chassis (filled #111316, stroked #393D42)
                val chassis = Path().apply {
                    moveTo(px(175f), py(18f))
                    cubicTo(px(195f), py(18f), px(212f), py(24f), px(222f), py(35f))
                    cubicTo(px(229f), py(45f), px(231f), py(60f), px(231f), py(82f))
                    lineTo(px(230f), py(268f))
                    cubicTo(px(230f), py(296f), px(223f), py(315f), px(211f), py(324f))
                    cubicTo(px(199f), py(331f), px(187f), py(334f), px(175f), py(334f))
                    cubicTo(px(163f), py(334f), px(151f), py(331f), px(139f), py(324f))
                    cubicTo(px(127f), py(315f), px(120f), py(296f), px(120f), py(268f))
                    lineTo(px(119f), py(82f))
                    cubicTo(px(119f), py(60f), px(121f), py(45f), px(128f), py(35f))
                    cubicTo(px(138f), py(24f), px(155f), py(18f), px(175f), py(18f))
                    close()
                }
                drawPath(chassis, Color(0xFF111316))
                drawPath(chassis, BrushedSteel, style = Stroke(width = 1.5f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round))

                // Signature Genesis Dynamic Accent Front Headlight Motifs
                drawLine(accent, Offset(px(130f), py(33f)), Offset(px(147f), py(27f)), strokeWidth = 1.5f * scale, cap = StrokeCap.Round)
                drawLine(accent, Offset(px(220f), py(33f)), Offset(px(203f), py(27f)), strokeWidth = 1.5f * scale, cap = StrokeCap.Round)

                // Hood & Panoramic Glass Roof
                val hood = Path().apply {
                    moveTo(px(134f), py(106f))
                    quadraticTo(px(175f), py(91f), px(216f), py(106f))
                }
                drawPath(hood, Hairline, style = Stroke(width = 1.3f * scale, cap = StrokeCap.Round))
                val roof = Path().apply {
                    moveTo(px(139f), py(114f))
                    quadraticTo(px(175f), py(103f), px(211f), py(114f))
                    lineTo(px(208f), py(268f))
                    quadraticTo(px(175f), py(280f), px(142f), py(268f))
                    close()
                }
                drawPath(roof, Color(0xFF131518))
                drawPath(roof, Color(0xFF24282E), style = Stroke(width = 1.15f * scale))

                // 4 Window Edge Strips (accented when open)
                drawLine(if (flWin) accent else BrushedSteel, Offset(px(128f), py(126f)), Offset(px(128f), py(186f)), strokeWidth = (if (flWin) 3.6f else 2f) * scale, cap = StrokeCap.Round)
                drawLine(if (frWin) accent else BrushedSteel, Offset(px(222f), py(126f)), Offset(px(222f), py(186f)), strokeWidth = (if (frWin) 3.6f else 2f) * scale, cap = StrokeCap.Round)
                drawLine(if (rlWin) accent else BrushedSteel, Offset(px(128f), py(196f)), Offset(px(128f), py(250f)), strokeWidth = (if (rlWin) 3.6f else 2f) * scale, cap = StrokeCap.Round)
                drawLine(if (rrWin) accent else BrushedSteel, Offset(px(222f), py(196f)), Offset(px(222f), py(250f)), strokeWidth = (if (rrWin) 3.6f else 2f) * scale, cap = StrokeCap.Round)

                // Tailgate Seam
                val tailSeam = Path().apply {
                    moveTo(px(140f), py(323f))
                    quadraticTo(px(175f), py(335f), px(210f), py(323f))
                }
                drawPath(tailSeam, if (r.trunkOpen == true) accent else BrushedSteel, style = Stroke(width = (if (r.trunkOpen == true) 3.6f else 1.8f) * scale, cap = StrokeCap.Round))
            }

            // Compute exact DP anchors matching the 350x364 canvas scaling so text NEVER drifts from leader tips
            val scaleDp = minOf(canvasW.value / 350f, canvasH.value / 364f)
            val oxDp = (canvasW.value - 350f * scaleDp) / 2f
            val oyDp = (canvasH.value - 364f * scaleDp) / 2f

            // FL & RL right-aligned to x=78
            val leftColWidth = (oxDp + 78f * scaleDp).coerceAtLeast(64f).dp
            val rightColStart = (oxDp + 272f * scaleDp).dp

            TireCallout(
                code = "FL",
                psi = r.tirePsi.getOrNull(0),
                warning = flWarn,
                lampKnown = r.tireLampKnown.getOrNull(0) == true,
                alignEnd = true,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .width(leftColWidth)
                    .offset(y = (oyDp + 52f * scaleDp).dp)
            )
            TireCallout(
                code = "FR",
                psi = r.tirePsi.getOrNull(1),
                warning = frWarn,
                lampKnown = r.tireLampKnown.getOrNull(1) == true,
                alignEnd = false,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = rightColStart, y = (oyDp + 52f * scaleDp).dp)
            )
            TireCallout(
                code = "RL",
                psi = r.tirePsi.getOrNull(2),
                warning = rlWarn,
                lampKnown = r.tireLampKnown.getOrNull(2) == true,
                alignEnd = true,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .width(leftColWidth)
                    .offset(y = (oyDp + 260f * scaleDp).dp)
            )
            TireCallout(
                code = "RR",
                psi = r.tirePsi.getOrNull(3),
                warning = rrWarn,
                lampKnown = r.tireLampKnown.getOrNull(3) == true,
                alignEnd = false,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = rightColStart, y = (oyDp + 260f * scaleDp).dp)
            )

            if (anyRightWin) {
                val wy = if (frWin) 136f else 190f
                Text(
                    "Window\nopen",
                    color = accent,
                    fontSize = 13.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (oxDp + 263f * scaleDp).dp, y = (oyDp + wy * scaleDp).dp)
                )
            }
            if (anyLeftWin) {
                val wy = if (flWin) 136f else 190f
                Text(
                    "Window\nopen",
                    color = accent,
                    fontSize = 13.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .width((oxDp + 87f * scaleDp).coerceAtLeast(60f).dp)
                        .offset(y = (oyDp + wy * scaleDp).dp)
                )
            }
            if (r.trunkOpen == true) {
                Text(
                    "Tailgate open",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (oyDp + 346f * scaleDp).dp)
                )
            }
        }

        // Centered, Tight, Text-Only Stacked Caution List (kept tight under the car schematic)
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            if (cautions.isEmpty()) {
                Text(
                    r.battery12v?.let { "All systems normal · 12V $it%" } ?: "All systems normal",
                    color = Titanium,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            } else {
                cautions.forEach { issue ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(accent))
                        Text(
                            text = issue,
                            color = accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // 3 Equal-Height Passive Auxiliary Health Cards (12V Aux w/ aligned micro bar · Key Fob · Fluids)
        val auxLabelStyle = LocalTextStyle.current.copy(fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 1.0.sp)
        val auxValueStyle = LocalTextStyle.current.copy(
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum"
        )
        val auxSubStyle = LocalTextStyle.current.copy(fontSize = 10.sp, lineHeight = 14.sp)
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max)
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val auxPct = r.battery12v
            val auxLow = auxPct != null && auxPct < 65
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text("12V AUX", color = Titanium, style = auxLabelStyle)
                Spacer(Modifier.height(3.dp))
                Text(
                    auxPct?.let { "$it%" } ?: "—",
                    color = if (auxLow) accent else Platinum,
                    style = auxValueStyle
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Hairline)
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(((auxPct ?: 0) / 100f).coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(if (auxLow) accent else accentDeep)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text("KEY FOB", color = Titanium, style = auxLabelStyle)
                Spacer(Modifier.height(3.dp))
                Text(
                    when (r.keyFobLow) {
                        true -> "Low"
                        false -> "OK"
                        null -> "—"
                    },
                    color = if (r.keyFobLow == true) accent else Platinum,
                    style = auxValueStyle
                )
                Spacer(Modifier.height(3.dp))
                Text("Smart key", color = Titanium, style = auxSubStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            val fluidWarn = r.washerFluidLow == true || r.brakeFluidWarning == true
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text("FLUIDS", color = Titanium, style = auxLabelStyle)
                Spacer(Modifier.height(3.dp))
                Text(
                    when {
                        fluidWarn -> "Check"
                        r.washerFluidLow == false || r.brakeFluidWarning == false -> "OK"
                        else -> "—"
                    },
                    color = if (fluidWarn) accent else Platinum,
                    style = auxValueStyle
                )
                Spacer(Modifier.height(3.dp))
                Text("Washer · Brake", color = Titanium, style = auxSubStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // Relocated Location Section (GPS Compass + Surround View + Dedicated Flash Lights / Horn & Lights)
        Spacer(Modifier.height(2.dp))
        LocationCard(
            d = d,
            location = liveLocation,
            now = now,
            onLights = onLights,
            onHorn = onHorn,
            onLocationClick = onLocationClick,
            onLocationRefresh = onLocationRefresh,
            onOpenSurroundView = onOpenSurroundView
        )
    }
}

@Composable
private fun TireCallout(
    code: String,
    psi: Int?,
    warning: Boolean,
    lampKnown: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppearance.current.accent
    val units = LocalUnits.current
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start
    ) {
        Text(
            text = code,
            color = if (warning) accent else Titanium,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp
        )
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            when {
                psi != null -> {
                    val (pNum, pUnit) = units.formatPressure(psi)
                    Text(
                        text = pNum,
                        color = if (warning) accent else Platinum,
                        fontSize = 19.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = pUnit,
                        color = if (warning) accent else Titanium,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(bottom = 1.dp)
                    )
                }
                warning -> {
                    Text(
                        text = "Low",
                        color = accent,
                        fontSize = 16.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                lampKnown -> {
                    Text(
                        text = "OK",
                        color = Platinum,
                        fontSize = 16.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                else -> {
                    Text(
                        text = "—",
                        color = Titanium,
                        fontSize = 19.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun PassiveStatColumn(label: String, value: String, accent: Boolean = false) {
    val accentColor = LocalAppearance.current.accent
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = Titanium, fontSize = 10.sp, letterSpacing = 1.2.sp, fontFamily = FontFamily.Monospace)
        Text(
            value,
            color = if (accent) accentColor else Platinum,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

// --- 4. CABIN CLIMATE & EXTENDED RUNTIME (CAPABILITY-DRIVEN SEATS) ---

@Composable
private fun ClimateScreen(
    d: Dashboard,
    now: Instant,
    timer: CountdownTimer?,
    onBack: () -> Unit,
    onSaveAsPreset: () -> Unit,
    onUpdateClimate: (Climate) -> Unit,
    onStartTimer: (Int, Climate) -> Unit,
    onCancelTimer: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val c = d.climate
    val isBusy = d.busy != null && d.pendingAction == null
    val blocked = d.disabledButtons(now)
    val climateActive = d.history.climateIlluminated(d.report, now)
    val activeTimer = timer?.takeIf { it.isActiveAt(now) }
    val clock = android.text.format.DateFormat.getTimeFormat(androidx.compose.ui.platform.LocalContext.current)
    fun localTime(ms: Long) = clock.format(java.util.Date(ms))
    var selectedDelay by remember { mutableIntStateOf(0) }
    LaunchedEffect(activeTimer?.targetEpochMs) { selectedDelay = 0 }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(
            title = if (d.controls.ev) "EV cabin climate" else "Remote start climate",
            onBack = onBack,
            trailing = {
                HeaderIconButton(enabled = true, onClick = onSaveAsPreset, label = "Save preset") {
                    BookmarkGlyph(color = Silver)
                }
            }
        )

        // Temperature Readout + 62-82°F Precision Ruler in luxury card
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FlatStepButton("−", size = 44.dp, enabled = !isBusy && c.temperature > 62) {
                    onUpdateClimate(c.copy(temperature = c.temperature - 1))
                }
                Text(
                    units.formatTemp(c.temperature),
                    color = Platinum,
                    fontSize = 46.sp,
                    lineHeight = 48.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                FlatStepButton("+", size = 44.dp, enabled = !isBusy && c.temperature < 82) {
                    onUpdateClimate(c.copy(temperature = c.temperature + 1))
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                TemperatureRuler(
                    temperature = c.temperature,
                    enabled = !isBusy,
                    onTemperatureChange = { next ->
                        if (next != c.temperature) {
                            onUpdateClimate(c.copy(temperature = next))
                        }
                    }
                )
            }
        }

        // 3 Flat Matte ISO Climate Controls (capability-gated)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FlatControlTile(
                label = "Front",
                active = c.defrost,
                enabled = !isBusy,
                accentActive = true,
                onClick = { onUpdateClimate(c.copy(defrost = !c.defrost)) },
                modifier = Modifier.weight(1f).height(66.dp)
            ) { tint -> FrontDefrostGlyph(color = tint) }

            if (d.controls.rearMirror) FlatControlTile(
                label = "Rear & Mirrors",
                active = c.rearMirrorDefrost && d.controls.rearMirror,
                enabled = !isBusy && d.controls.rearMirror,
                accentActive = true,
                onClick = { onUpdateClimate(c.copy(rearMirrorDefrost = !c.rearMirrorDefrost)) },
                modifier = Modifier.weight(1f).height(66.dp)
            ) { tint -> RearDefrostGlyph(color = tint) }

            if (d.controls.steeringWheel) FlatControlTile(
                label = "Wheel",
                active = c.steeringWheelHeat && d.controls.steeringWheel,
                enabled = !isBusy && d.controls.steeringWheel,
                accentActive = true,
                onClick = { onUpdateClimate(c.copy(steeringWheelHeat = !c.steeringWheelHeat)) },
                modifier = Modifier.weight(1f).height(66.dp)
            ) { tint -> SteeringWheelHeatGlyph(color = tint) }
        }

        // Runtime is separate from the start-delay timer below.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "CLIMATE DURATION",
                color = Titanium,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            DurationSegmentedSelector(
                extended = c.extended,
                enabled = !isBusy,
                onSelect = { ext -> onUpdateClimate(c.copy(extended = ext)) }
            )
        }

        // Show top-down seat map ONLY on vehicles whose enrollment & generation support remote seat heat
        if (d.controls.heat.any { it.isNotEmpty() }) {
            TopDownCabinSeats(
                seats = c.seats,
                reported = d.report.seats,
                available = d.controls.heat,
                enabled = !isBusy,
                onTapSeat = { idx ->
                    val nextCode = nextSeatCode(c.seats[idx], d.controls.heat[idx], isRear = idx >= 2)
                    if (nextCode != c.seats[idx]) {
                        onUpdateClimate(c.seat(idx, nextCode))
                    }
                }
            )
        }

        // Start delay chips sit above the action row so they do not compete with Start/Stop.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "START DELAY",
                color = Titanium,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            if (activeTimer != null) {
                Row(
                    Modifier.fillMaxWidth().height(38.dp).luxButtonSurface(appearance, active = true)
                        .tactileClickable(onClick = {
                            onCancelTimer()
                            selectedDelay = 0
                        })
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ClockGlyph(color = accent, size = 14.dp)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "Starts in ${activeTimer.remainingMinutes(now).coerceAtLeast(1)}m",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text("Cancel", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                ClimateTimerRuler(
                    selectedMinutes = selectedDelay,
                    enabled = !isBusy && d.controls.climate,
                    onSelect = { selectedDelay = it }
                )
            }
        }

        val remaining = d.climateSession?.remainingSeconds(now.toEpochMilli()) ?: 0L
        if (climateActive && remaining > 0) {
            Text("Running · Estimated end ${localTime(now.plusSeconds(remaining).toEpochMilli())}",
                color = Platinum, fontSize = 13.sp)
        }

        // Start / Stop Action Row
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val startPending = d.pendingAction == Remote.START
            val stopPending = d.pendingAction == Remote.STOP
            val startEnabled = d.controls.climate && Remote.START !in blocked && activeTimer == null
            val stopEnabled = d.controls.climate && Remote.STOP !in blocked
            Button(
                onClick = {
                    if (selectedDelay > 0) onStartTimer(selectedDelay, c) else onStart()
                },
                enabled = startEnabled,
                modifier = Modifier
                    .weight(3f)
                    .height(48.dp)
                    .perimeterSnakeBorder(active = startPending, cornerRadius = appearance.buttonRadiusDp),
                shape = appearance.buttonRadius,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (startPending) PendingSurface else Platinum,
                    contentColor = if (startPending) accent else Carbon,
                    disabledContainerColor = if (startPending) PendingSurface else Color(0xFF141619),
                    disabledContentColor = if (startPending) accent else BrushedSteel
                )
            ) {
                FanGlyph(
                    color = when {
                        startPending -> accent
                        startEnabled -> Carbon
                        else -> BrushedSteel
                    },
                    size = 16.dp,
                    spinning = climateActive || startPending
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        startPending -> "Starting…"
                        activeTimer != null -> "Timer armed"
                        selectedDelay > 0 -> "Start in ${selectedDelay}m"
                        c.extended -> "Start · ${units.formatTempWithUnit(c.temperature)} · 20m"
                        else -> "Start · ${units.formatTempWithUnit(c.temperature)}"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .then(
                        if (stopPending) Modifier.clip(appearance.buttonRadius).background(PendingSurface)
                        else Modifier.luxButtonSurface(appearance, active = climateActive)
                    )
                    .perimeterSnakeBorder(active = stopPending, cornerRadius = appearance.buttonRadiusDp)
                    .tactileClickable(enabled = stopEnabled, onClick = onStop),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (stopPending) "Stopping…" else "Stop",
                    color = when {
                        stopPending -> accent
                        !stopEnabled -> BrushedSteel
                        climateActive -> Platinum
                        else -> MutedIcon
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
internal fun DurationSegmentedSelector(
    extended: Boolean,
    enabled: Boolean,
    onSelect: (Boolean) -> Unit
) {
    LuxSegmentedControl(
        items = listOf(false to "10 min", true to "20 min · Extended"),
        selected = extended,
        onSelect = onSelect,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        height = 34.dp
    )
}

// --- 5. PRESETS & EDIT PRESET (implemented in PresetsUi.kt) ---

// --- 6. SCHEDULES ---

@Composable
private fun ScheduleGlyph(tint: Color, size: androidx.compose.ui.unit.Dp = 19.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 20f
        drawRoundRect(tint, Offset(2*u, 4*u), Size(16*u, 14*u), CornerRadius(3*u), style = Stroke(1.4f*u))
        drawLine(tint, Offset(2*u, 8*u), Offset(18*u, 8*u), 1.4f*u)
        for (x in listOf(6f, 14f)) {
            drawLine(tint, Offset(x*u, 2*u), Offset(x*u, 6*u), 1.5f*u, StrokeCap.Round)
        }
        drawCircle(tint, 1.5f*u, Offset(7*u, 13*u))
    }
}

internal data class ScheduleOverview(
    val ordered: List<WeeklySchedule>,
    val summary: String,
    val preset: ClimatePreset?
)

internal fun scheduleOverview(
    schedules: List<WeeklySchedule>,
    presets: List<ClimatePreset>,
    now: Instant
): ScheduleOverview {
    if (schedules.isEmpty()) return ScheduleOverview(emptyList(), "", null)
    val local = now.atZone(java.time.ZoneId.systemDefault())
    val byId = presets.associateBy { it.id }
    val ordered = schedules.map { schedule ->
        schedule to if (schedule.presetId in byId) schedule.nextTrigger(local) else null
    }.sortedBy { it.second?.toInstant() ?: Instant.MAX }
    val next = ordered.firstOrNull { it.second != null }
    val trigger = next?.second
    val summary = if (trigger != null) {
        val day = when (trigger.toLocalDate()) {
            local.toLocalDate() -> "Today"
            local.toLocalDate().plusDays(1) -> "Tomorrow"
            else -> trigger.format(java.time.format.DateTimeFormatter.ofPattern("EEEE"))
        }
        "Next · $day at ${trigger.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US))}"
    } else if (schedules.any { it.enabled }) {
        "Choose a preset"
    } else if (schedules.size == 1) {
        "1 schedule · Paused"
    } else {
        "${schedules.size} schedules · All paused"
    }
    return ScheduleOverview(ordered.map { it.first }, summary, next?.let { byId[it.first.presetId] })
}

@Composable
private fun SchedulesScreen(
    presets: List<ClimatePreset>,
    schedules: List<WeeklySchedule>,
    now: Instant,
    onBack: () -> Unit,
    onNewSchedule: () -> Unit,
    onEditSchedule: (String) -> Unit,
    onToggleSchedule: (String) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(
            title = "Schedules",
            onBack = onBack,
            trailing = {
                HeaderIconButton(enabled = true, onClick = onNewSchedule, label = "New schedule") {
                    PlusGlyph(color = accent)
                }
            }
        )
        if (schedules.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().luxCardSurface(appearance)
                    .tactileClickable(onClick = onNewSchedule).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ScheduleGlyph(accent, 26.dp)
                Text("No schedules yet", color = Platinum, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Schedule your cabin climate before you leave.", color = Silver, fontSize = 13.sp)
                Text("+ Create schedule", color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            val overview = scheduleOverview(schedules, presets, now)
            Text(overview.summary, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            overview.ordered.forEachIndexed { index, sched ->
                key(sched.id) {
                    ScheduleRow(sched, presets.firstOrNull { it.id == sched.presetId },
                        isNext = index == 0 && overview.preset != null,
                        onEdit = { onEditSchedule(sched.id) }, onToggle = { onToggleSchedule(sched.id) })
                }
            }
            Button(
                onClick = onNewSchedule,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = appearance.buttonRadius,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = appearance.accentForeground)
            ) {
                Text("+ Add schedule", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ScheduleRow(
    schedule: WeeklySchedule,
    preset: ClimatePreset?,
    isNext: Boolean,
    onEdit: () -> Unit,
    onToggle: () -> Unit
) {
    val appearance = LocalAppearance.current
    val active = schedule.enabled && preset != null
    val time = schedule.formattedTime()
    val repeat = schedule.formattedDays()
    Row(
        Modifier.fillMaxWidth().luxCardSurface(appearance, accentBorder = isNext)
            .tactileClickable(pressedScale = 0.985f, onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(time, color = if (active) Platinum else Silver, fontSize = 21.sp,
                fontWeight = FontWeight.Medium, style = TextStyle(fontFeatureSettings = "tnum"))
            Text(repeat, color = if (isNext) appearance.accent else Silver, fontSize = 13.sp)
            Text(
                if (preset == null) "Choose a preset"
                else "${preset.name} · ${LocalUnits.current.formatTempWithUnit(preset.climate.temperature)}",
                color = if (active) Silver else Titanium, fontSize = 13.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        LuxToggleSwitch(
            checked = active, enabled = preset != null, onCheckedChange = onToggle,
            modifier = Modifier.semantics {
                contentDescription = "$time, $repeat, ${preset?.name ?: "No preset"}"
                stateDescription = if (active) "Enabled" else "Paused"
            }
        )
    }
}

@Composable
private fun EditScheduleScreen(
    d: Dashboard,
    homePresetSlots: List<String?>,
    existing: WeeklySchedule?,
    presets: List<ClimatePreset>,
    onBack: () -> Unit,
    onEditPreset: (String) -> Unit,
    onSave: (WeeklySchedule) -> Unit,
    onDelete: (() -> Unit)?
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    var totalMinutes by androidx.compose.runtime.saveable.rememberSaveable(existing?.id) {
        mutableIntStateOf((existing?.hour24 ?: 9) * 60 + (existing?.minute ?: 0))
    }
    var pattern by androidx.compose.runtime.saveable.rememberSaveable(existing?.id) {
        mutableStateOf(SchedulePattern(existing?.days.orEmpty(), existing?.rule ?: CalendarRule(),
            once = existing != null && !existing.rule.repeats(existing.days) && existing.rule.added.isEmpty()))
    }
    var presetId by androidx.compose.runtime.saveable.rememberSaveable(existing?.id) {
        mutableStateOf(existing?.presetId ?: presets.firstOrNull()?.id ?: "warmup")
    }

    var confirmDelete by remember(existing?.id) { mutableStateOf(false) }
    if (confirmDelete && onDelete != null && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Color(0xFF131519), shape = PanelRadius,
            title = { Text("Delete schedule?", color = Platinum) },
            text = { Text("${existing.formattedTime()} \u00B7 ${existing.formattedDays()}", color = Silver) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete", color = accent) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = Silver) } }
        )
    }

    val hour24 = (totalMinutes / 60) % 24
    val minute = totalMinutes % 60

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
            ScreenHeader(
                title = if (existing == null) "New schedule" else "Edit schedule",
                onBack = onBack,
                trailing = {
                    if (onDelete != null) {
                        HeaderIconButton(enabled = true, onClick = { confirmDelete = true }, label = "Delete schedule") {
                            TrashGlyph(color = Titanium)
                        }
                    } else Spacer(Modifier.size(36.dp))
                }
            )

            ScheduleClock(hour24, minute) { totalMinutes = it }

            ScheduleCalendar(pattern, hour24, minute) { pattern = it }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Climate preset", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                if (presets.isEmpty()) {
                    Text("Create a preset in Presets before scheduling climate.", color = Silver, fontSize = 13.sp)
                }
                presets.forEach { preset ->
                    val selected = presetId == preset.id
                    PresetCard(
                        preset = preset,
                        d = d,
                        pinnedIdx = homePresetSlots.indexOf(preset.id),
                        modifier = Modifier.fillMaxWidth()
                            .luxCardSurface(appearance, radiusDp = 11.dp)
                            .selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton) {
                                presetId = preset.id
                            },
                        leading = {
                            androidx.compose.material3.RadioButton(
                                selected = selected,
                                onClick = null,
                                modifier = Modifier.size(28.dp),
                                colors = androidx.compose.material3.RadioButtonDefaults.colors(
                                    selectedColor = accent, unselectedColor = Titanium
                                )
                            )
                        },
                        actionModifier = Modifier.semantics { contentDescription = "Edit ${preset.name}" },
                        onAction = { onEditPreset(preset.id) }
                    ) {
                        EditPencilGlyph(color = accent, size = 16.dp)
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
        }

        Button(
            enabled = presets.any { it.id == presetId } && pattern.hasFuture(hour24, minute),
            onClick = {
                if (!pattern.hasFuture(hour24, minute)) return@Button
                onSave(
                    WeeklySchedule(
                        id = existing?.id ?: ("s_" + UUID.randomUUID().toString().take(8)),
                        hour24 = hour24,
                        minute = minute,
                        days = pattern.days,
                        rule = pattern.rule,
                        presetId = presetId,
                        enabled = existing?.enabled ?: true
                    )
                )
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = appearance.buttonRadius,
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = appearance.accentForeground
            )
        ) {
            Text(if (existing == null) "Create schedule" else "Save changes", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// --- 7. SETTINGS, GUARDS, ACTIVITY & TELEMETRY ---

@Composable
private fun SettingsScreen(
    d: Dashboard,
    prefs: AppPrefs,
    appearance: AppearanceSettings,
    onOpenAppearance: () -> Unit,
    onOpenHomeControls: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenUnits: () -> Unit,
    hasLocationPermission: Boolean,
    onBack: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenTelemetry: () -> Unit,
    onOpenAbout: () -> Unit,
    onClearVault: () -> Unit
) {
    val accent = appearance.accent
    val context = androidx.compose.ui.platform.LocalContext.current
    val versionLabel = remember(context) { appVersionLabel(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(title = "Settings", onBack = onBack)

        // Appearance + Home Row + Notifications & Guards
        Column(
            Modifier
                .fillMaxWidth()
                .luxCardSurface(appearance)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAppearance)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Appearance", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(appearance.summaryLine, color = Titanium, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(accent)
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                    )
                    ChevronGlyph(color = accent)
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenHomeControls)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Home Row", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        homeControlsSummary(prefs.homeControls, d.controls),
                        color = Titanium,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ChevronGlyph(color = accent)
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenNotifications)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Notifications & Guards", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    if (LocalPreviewProfile.current == null && !LocalNotificationAccess.current.allowed) {
                        Text("Permission required", color = Color(0xFFFFBE65), fontSize = 12.sp)
                    } else Text(
                        notificationsSummaryText(prefs, d.controls.charging),
                        color = Titanium,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ChevronGlyph(color = accent)
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenUnits)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Units & Region", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        prefs.units.summaryLine(d.controls.ev),
                        color = Titanium,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ChevronGlyph(color = accent)
            }
        }

        var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().luxCardSurface(appearance)) {
            Row(Modifier.fillMaxWidth().tactileClickable { expanded = !expanded }.padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Location & vehicle data", color = Platinum, fontSize = 14.sp)
                Text(if (expanded) "Hide" else "Show", color = accent, fontSize = 13.sp)
            }
            if (expanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !hasLocationPermission, onClick = onRequestLocationPermission)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Live GPS Compass", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (hasLocationPermission) "Permission granted" else "Tap to enable phone GPS & compass",
                            color = Titanium,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        if (hasLocationPermission) "On" else "Enable",
                        color = if (hasLocationPermission) accent else Silver,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenActivity)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Activity", color = Platinum, fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${d.history.size}", color = Titanium, fontSize = 13.sp)
                        ChevronGlyph(color = Titanium)
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenTelemetry)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Telemetry", color = Platinum, fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Gen ${d.controls.generation}", color = Titanium, fontSize = 13.sp)
                        ChevronGlyph(color = Titanium)
                    }
                }
            }

        }

        val update = availableRelease()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .luxCardSurface(appearance)
                .tactileClickable(onClick = onOpenAbout)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text("About OpenGenesis", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(update?.let { "Version ${it.versionName} is available" } ?: "Version & open-source repository",
                    color = if (update == null) Titanium else accent, fontSize = 12.sp)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    versionLabel,
                    color = Titanium,
                    fontSize = 12.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                ChevronGlyph(color = accent)
            }
        }
        TextButton(onClick = onClearVault, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Sign out", color = accent)
        }

        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            OpenGenesisWordmark(modifier = Modifier.width(136.dp))
        }
    }
}

@Composable
private fun AboutScreen(onBack: () -> Unit) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val context = androidx.compose.ui.platform.LocalContext.current
    val versionName = remember(context) { appVersionName(context) }
    val uiScope = rememberCoroutineScope()
    val preview = LocalPreviewProfile.current != null
    var updateState by remember {
        mutableStateOf<UpdateCheckState>(
            if (preview) UpdateCheckState.Idle else ReleaseUpdates.cached(context)
                ?.let { UpdateCheckState.Available(it) } ?: UpdateCheckState.Idle
        )
    }

    fun openExternalUrl(url: String) {
        runCatching {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(url)
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun triggerUpdateCheck() {
        if (updateState is UpdateCheckState.Checking) return
        updateState = UpdateCheckState.Checking
        uiScope.launch {
            updateState = UpdateChecker.checkLatest(versionName)
            if (!preview) ReleaseUpdates.record(context, updateState)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(title = "About", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .luxCardSurface(appearance)
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OpenGenesisWordmark(modifier = Modifier.width(204.dp))
            Image(
                painter = gv70GraySilhouettePainter(),
                contentDescription = "GV70 stylized silhouette",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(98.dp)
            )
            Text(
                text = "v$versionName",
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
            Text(
                text = "Open-source Android companion for US Genesis Connected Services. Communicates directly with your vehicle with on-device encrypted storage and no third-party servers.",
                color = Silver,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .luxCardSurface(appearance)
        ) {
            AboutInfoRow("Version", "v$versionName", accentValue = true)
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
            AboutInfoRow("License", "Open Source · AGPLv3")
        }

        // Downloads always open in the browser.
        when (val st = updateState) {
            is UpdateCheckState.Available -> {
                val rel = st.release
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .luxCardSurface(appearance, accentBorder = true, radiusDp = 12.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                            Text("Update available", color = Platinum, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            rel.tagName,
                            color = accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(accent.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        rel.releaseNotes,
                        color = Silver,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(appearance.buttonRadius)
                                .background(accent)
                                .tactileClickable { openExternalUrl(rel.downloadUrl) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                        ) {
                            Text(
                                "Download ${rel.tagName}",
                                color = appearance.accentForeground,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            ExternalLinkGlyph(color = appearance.accentForeground, size = 13.dp)
                        }
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .luxButtonSurface(appearance, active = false)
                                .tactileClickable(onClick = ::triggerUpdateCheck)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Recheck", color = Silver, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            else -> {
                val isChecking = st is UpdateCheckState.Checking
                val isUpToDate = st is UpdateCheckState.UpToDate
                val isError = st is UpdateCheckState.Error
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .luxCardSurface(appearance, radiusDp = 11.dp)
                        .tactileClickable(enabled = !isChecking, onClick = ::triggerUpdateCheck)
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when (st) {
                                UpdateCheckState.Checking -> "Checking GitHub Releases…"
                                is UpdateCheckState.UpToDate -> "Up to date · v${st.currentVersion}"
                                is UpdateCheckState.Error -> "Couldn't check for updates"
                                else -> "Check for Updates"
                            },
                            color = Platinum,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = when (st) {
                                UpdateCheckState.Checking -> "api.github.com/repos/MentallyQuill/OpenGenesis"
                                is UpdateCheckState.UpToDate -> "Tap to check again"
                                is UpdateCheckState.Error -> st.message
                                else -> "Checks GitHub Releases · Opens in browser"
                            },
                            color = if (isError) accent else Titanium,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isUpToDate) {
                        CheckGlyph(color = accent, size = 16.dp)
                    } else {
                        SyncGlyph(
                            color = if (isChecking || isError) accent else Titanium,
                            spinning = isChecking
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .luxButtonSurface(appearance, active = true)
                .tactileClickable { openExternalUrl(OPENGENESIS_GITHUB_URL) }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            Text(
                "View on GitHub",
                color = accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            ExternalLinkGlyph(color = accent, size = 14.dp)
        }

        Text(
            text = "github.com/MentallyQuill/OpenGenesis",
            color = Titanium,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
        )
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String, accentValue: Boolean = false) {
    val accent = LocalAppearance.current.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Titanium, fontSize = 13.sp)
        Text(
            value,
            color = if (accentValue) accent else Platinum,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun ActivityScreen(d: Dashboard, now: Instant, onBack: () -> Unit) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(title = "Activity", onBack = onBack)
        if (d.history.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().luxCardSurface(appearance).padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Commands you send during this session will appear here.", color = Titanium, fontSize = 13.sp)
            }
        } else {
            Column(
                Modifier.fillMaxWidth().luxCardSurface(appearance).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                d.history.forEachIndexed { idx, item ->
                    val observed = item.matches(d.report, now)
                    val status = when {
                        observed -> "State observed"
                        item.delivery == Delivery.SUCCESS -> "Confirmed"
                        item.delivery == Delivery.ERROR -> "Failed"
                        item.delivery == Delivery.PENDING -> "Pending"
                        item.acknowledged -> "Sent"
                        else -> "Unknown"
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 5.dp)) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            item.delivery == Delivery.ERROR -> accent
                                            idx == 0 -> accent
                                            else -> BrushedSteel
                                        }
                                    )
                            )
                            if (idx < d.history.lastIndex) {
                                Box(Modifier.width(1.5.dp).height(28.dp).background(Color.White.copy(alpha = 0.08f)))
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.action.title, color = if (idx == 0) Platinum else Silver, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(clockTime.format(item.sent), color = Titanium, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                            }
                            Text(
                                status,
                                color = if (observed || item.delivery == Delivery.SUCCESS || item.delivery == Delivery.ERROR) accent else Titanium,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryScreen(
    d: Dashboard,
    odometerMiles: Double?,
    efficiencyCapacity: Double,
    onBack: () -> Unit,
    onCachedRefresh: () -> Unit,
    onLiveRefresh: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val r = d.report
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ScreenHeader(title = "Telemetry", onBack = onBack)
            Column(
                Modifier.fillMaxWidth().luxCardSurface(appearance).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TelemetryPair("MODEL", d.controls.modelCode.ifBlank { "Genesis" }, "POWERTRAIN", d.controls.drive.label)
                TelemetryPair("ODOMETER", odometerMiles?.let(units::formatOdometer) ?: "—", "CAPACITY", units.formatCapacity(efficiencyCapacity, d.controls.ev))
                TelemetryPair("OBSERVED", r.observed?.let(clockTime::format) ?: "—", "SYNC", if (d.lastSyncWasLive) "Live" else "Cached")
                TelemetryPair("TARGET TEMP", r.targetTempF?.let(units::formatTempWithUnit) ?: "—", "DEFROST", r.defrostOn?.let { if (it) "On" else "Off" } ?: "—")
                TelemetryPair("WHEEL HEAT", r.steeringWheelHeatOn?.let { if (it) "On" else "Off" } ?: "—", "REAR / MIRRORS", r.rearMirrorHeatOn?.let { if (it) "On" else "Off" } ?: "—")
                if (d.controls.charging) {
                    TelemetryPair("AC / DC LIMIT", "${r.acChargeLimit ?: "—"}% / ${r.dcChargeLimit ?: "—"}%", "12V AUX", r.battery12v?.let { "$it%" } ?: "—")
                } else {
                    TelemetryPair("FUEL LEVEL", r.fuelLevel?.let { "$it%" } ?: "—", "12V AUX", r.battery12v?.let { "$it%" } ?: "—")
                }
                TelemetryPair(
                    "GPS COORDS",
                    if (d.locationVisible) "Available" else "Protected",
                    "UNITS",
                    "${units.detectedRegion().label} · ${units.effUnitSymbol(d.controls.ev)}"
                )
                TelemetryPair(
                    "TPMS",
                    r.tpmsSummary ?: "—",
                    "TIRES (${units.pressure.symbol.uppercase(java.util.Locale.US)})",
                    if (r.tirePsi.any { it != null }) r.tirePsi.joinToString("/") { it?.let { p -> units.formatPressure(p).first } ?: "—" }
                    else if (r.tireLampKnown.any { it }) {
                        if (r.tireWarnings.any { it }) "Warning" else "All OK"
                    } else "—"
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .luxButtonSurface(appearance, active = false)
                    .tactileClickable(onClick = onCachedRefresh),
                contentAlignment = Alignment.Center
            ) { Text("Cached refresh", color = Silver, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .luxButtonSurface(appearance, active = true)
                    .tactileClickable(onClick = onLiveRefresh),
                contentAlignment = Alignment.Center
            ) { Text("Live sync", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

// --- SHARED FLAT MATTE BUILDING BLOCKS ---

@Composable
internal fun DiagnosticCard(diag: DiagnosticMessage, onClear: () -> Unit) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    var details by remember(diag) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .luxCardSurface(appearance, accentBorder = diag.isError)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                diag.plainExplanation,
                color = if (diag.isError) accent else Platinum,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                "Clear",
                color = Titanium,
                fontSize = 11.sp,
                modifier = Modifier.clickable(onClick = onClear).padding(start = 8.dp)
            )
        }
        val toggle = when {
            details -> "Hide details"
            diag.checkSupport -> "Troubleshoot"
            else -> "Show details"
        }
        Text(toggle, color = Platinum, fontSize = 12.sp,
            modifier = Modifier.clickable { details = !details }.padding(vertical = 6.dp))
        if (details) {
            if (diag.checkSupport) {
                Text("Check whether the official Genesis app offers this remote action for your vehicle and subscription. Review Remote features in Edit vehicle.", color = Silver, fontSize = 13.sp)
                if (diag.options.isNotEmpty()) {
                    Text("Requested options: " + diag.options.joinToString(), color = Platinum, fontSize = 13.sp)
                    Text("Try temperature alone. If that works, add one option at a time to isolate the problem.", color = Silver, fontSize = 13.sp)
                }
            }
            Text("Technical details", color = Platinum, fontSize = 12.sp)
            Text(listOf(diag.header, diag.rawMessage).filter { it.isNotBlank() }.joinToString("\n"),
                color = Silver, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
internal fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        HeaderIconButton(enabled = true, onClick = onBack, label = "Back") {
            BackGlyph(color = Silver)
        }
        Text(title, color = Platinum, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp), textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (trailing != null) trailing() else Spacer(Modifier.size(48.dp))
    }
}

@Composable
internal fun HeaderIconButton(
    enabled: Boolean,
    onClick: () -> Unit,
    label: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(TrackRadius)
            .semantics { contentDescription = label }
            .tactileClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
internal fun FlatControlTile(
    label: String,
    active: Boolean,
    enabled: Boolean,
    pending: Boolean = false,
    accentActive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val iconTint = when {
        pending -> accent
        active && accentActive -> accent
        !enabled -> BrushedSteel
        active -> Platinum
        else -> MutedIcon
    }
    val labelTint = when {
        pending -> accent
        !enabled -> BrushedSteel
        active -> Platinum
        else -> Titanium
    }
    Column(
        modifier = modifier
            .luxButtonSurface(appearance, active = active && !pending)
            .perimeterSnakeBorder(active = pending, cornerRadius = appearance.buttonRadiusDp)
            .tactileClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon(iconTint)
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            color = labelTint,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun FlatStepButton(
    symbol: String,
    enabled: Boolean,
    size: androidx.compose.ui.unit.Dp = 36.dp,
    onClick: () -> Unit
) {
    val appearance = LocalAppearance.current
    val step by rememberUpdatedState(onClick)
    Box(
        modifier = Modifier
            .size(size)
            .luxButtonSurface(appearance, active = false, radiusDp = 7.dp)
            .tactileClickable(enabled = enabled, onClick = onClick)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    var steps = 0
                    while (true) {
                        val interval = when (steps) {
                            0 -> 400L
                            in 1..3 -> 200L
                            in 4..8 -> 120L
                            else -> 75L
                        }
                        val finished = withTimeoutOrNull(interval) {
                            val up = waitForUpOrCancellation()
                            // Leave taps to clickable, but suppress the extra click after a hold.
                            if (steps > 0) up?.consume()
                            true
                        }
                        if (finished == true) break
                        step()
                        steps++
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = if (enabled) Platinum else BrushedSteel, fontSize = 19.sp)
    }
}

@Composable
internal fun ClimateMicroBadges(climate: Climate, controls: Controls, showDuration: Boolean = true) {
    val accent = LocalAppearance.current.accent
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (showDuration && climate.extended) {
            Text("20m", color = accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
        if (climate.defrost) FrontDefrostGlyph(color = accent, size = 12.dp)
        if (climate.rearMirrorDefrost && controls.rearMirror) RearDefrostGlyph(color = accent, size = 12.dp)
        if (climate.steeringWheelHeat && controls.steeringWheel) SteeringWheelHeatGlyph(color = accent, size = 12.dp)
        val maxLvl = climate.presetSeatHeatLevel(controls)
        if (maxLvl > 0) SeatHeatBars(level = maxLvl, maxBars = 3, barWidth = 5.dp, barHeight = 2.5.dp)
    }
}

internal fun Climate.presetSeatHeatLevel(controls: Controls): Int =
    sanitizeFor(controls).seats.mapIndexed { i, code ->
        seatLevelIndex(code, controls.heat.getOrNull(i).orEmpty())
    }.maxOrNull() ?: 0

@Composable
private fun PresetChipGrid(
    presets: List<ClimatePreset>,
    selectedId: String,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { preset ->
                    val on = preset.id == selectedId
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .luxButtonSurface(appearance, active = on)
                            .tactileClickable(enabled = enabled) { onSelect(preset.id) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            preset.name,
                            color = if (on) Platinum else Titanium,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            units.formatTemp(preset.climate.temperature),
                            color = if (on) accent else Titanium,
                            fontSize = 13.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun SettingsToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = if (enabled) Platinum else MutedIcon, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = Titanium, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        LuxToggleSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onToggle
        )
    }
}

@Composable
private fun TelemetryPair(lLabel: String, lVal: String, rLabel: String, rVal: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(lLabel, color = Titanium, fontSize = 10.sp, letterSpacing = 1.2.sp, fontFamily = FontFamily.Monospace)
            Text(lVal, color = Platinum, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(rLabel, color = Titanium, fontSize = 10.sp, letterSpacing = 1.2.sp, fontFamily = FontFamily.Monospace)
            Text(rVal, color = Platinum, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

/** Interactive 62-82°F precision tick ruler with Satin Champagne diamond index marker. */
@Composable
internal fun TemperatureRuler(
    temperature: Int,
    enabled: Boolean,
    onTemperatureChange: (Int) -> Unit
) {
    val accent = LocalAppearance.current.accent
    val units = LocalUnits.current
    val minTemp = 62
    val maxTemp = 82
    val steps = maxTemp - minTemp
    var widthPx by remember { mutableFloatStateOf(1f) }
    val current by rememberUpdatedState(temperature)
    val callback by rememberUpdatedState(onTemperatureChange)

    fun tempForX(x: Float): Int {
        val pad = 16f
        val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
        val frac = ((x - pad) / usable).coerceIn(0f, 1f)
        return (minTemp + frac * steps).roundToInt().coerceIn(minTemp, maxTemp)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics { contentDescription = "Temperature ruler, ${units.numericTemp(temperature)}" }
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset -> callback(tempForX(offset.x)) }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val next = tempForX(change.position.x)
                        if (next != current) callback(next)
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val pad = 16f
                val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                val baseY = size.height * 0.78f
                val subSteps = steps * 2
                for (i in 0..subSteps) {
                    val x = pad + usable * (i.toFloat() / subSteps)
                    val whole = i % 2 == 0
                    val value = minTemp + i / 2
                    val major = whole && value in setOf(62, 67, 72, 77, 82)
                    val h = when {
                        major -> size.height * 0.42f
                        whole -> size.height * 0.25f
                        else -> size.height * 0.14f
                    }
                    drawLine(
                        color = if (major) Silver else Color(0xFF32363B),
                        start = Offset(x, baseY - h),
                        end = Offset(x, baseY),
                        strokeWidth = if (major) 2.0f else 1.2f
                    )
                }
                val activeX = pad + usable * ((temperature - minTemp).toFloat() / steps)
                drawLine(Platinum, Offset(activeX, size.height * 0.24f), Offset(activeX, baseY + 4f), strokeWidth = 2.8f)
                val d = 5.2f
                val diamond = Path().apply {
                    moveTo(activeX, size.height * 0.05f)
                    lineTo(activeX + d, size.height * 0.05f + d)
                    lineTo(activeX, size.height * 0.05f + d * 2f)
                    lineTo(activeX - d, size.height * 0.05f + d)
                    close()
                }
                drawPath(diamond, accent)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf(62, 67, 72, 77, 82).forEach { tempF ->
                Text(units.formatTemp(tempF), color = Titanium, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

internal val CLIMATE_TIMER_OPTIONS = listOf(0, 10, 15, 20, 30, 45, 60)

internal fun timerIndexForValue(options: List<Int>, selectedMinutes: Int): Int {
    if (options.isEmpty()) return -1
    val exact = options.indexOf(selectedMinutes)
    if (exact >= 0) return exact
    return options.indices.minByOrNull { abs(options[it] - selectedMinutes) } ?: 0
}

internal fun timerOptionForPosition(options: List<Int>, position: Float): Int {
    if (options.isEmpty()) return -1
    return options[position.roundToInt().coerceIn(0, options.lastIndex)]
}

/** Horizontal start-delay slider with discrete minute detents. */
@Composable
internal fun TimerRuler(
    options: List<Int>,
    selectedMinutes: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit
) {
    if (options.isEmpty()) return
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    var widthPx by remember { mutableFloatStateOf(1f) }
    val savedState by rememberUpdatedState(selectedMinutes)
    val callback by rememberUpdatedState(onSelect)


    fun valueForX(x: Float): Int {
        val pad = widthPx * (16f / 330f)
        val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
        val fraction = ((x - pad) / usable).coerceIn(0f, 1f)
        return timerOptionForPosition(options, fraction * (options.size - 1))
    }

    Box(
        modifier = Modifier.fillMaxWidth().luxCardSurface(appearance)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics {
                contentDescription = "Start delay"
                stateDescription = if (selectedMinutes == 0) "Now" else "$selectedMinutes minutes"
                val index = timerIndexForValue(options, selectedMinutes)
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..options.lastIndex.toFloat(),
                    (options.size - 2).coerceAtLeast(0))
                if (!enabled) disabled() else setProgress { position ->
                    val next = timerOptionForPosition(options, position)
                    if (next == selectedMinutes) false else {
                        callback(next)
                        true
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(68.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled, options) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val next = valueForX(offset.x)
                        if (next != savedState) {
                            callback(next)
                        }
                    }
                }
                .pointerInput(enabled, options) {
                    if (!enabled) return@pointerInput
                    var original = savedState
                    var last = original
                    fun selectAt(x: Float) {
                        val next = valueForX(x)
                        if (next != last) {
                            last = next
                            callback(next)
                        }
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            original = savedState
                            last = original
                            selectAt(offset.x)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            selectAt(change.position.x)
                        },
                        onDragCancel = { if (last != original) callback(original) }
                    )
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val sx = size.width / 330f
                val sy = size.height / 70f
                drawContext.canvas.save()
                drawContext.canvas.translate(0f, -9f * sy)
                val pad = 16f * sx
                val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                val denominator = (options.size - 1).coerceAtLeast(1)
                val activeIndex = timerIndexForValue(options, selectedMinutes).coerceIn(0, options.lastIndex)
                val activeX = pad + usable * activeIndex.toFloat() / denominator

                fun makePaint(color: Color, sizeSp: Float, bold: Boolean, align: android.graphics.Paint.Align) =
                    android.graphics.Paint().apply {
                        isAntiAlias = true
                        this.color = color.toArgb()
                        textSize = sizeSp * sy
                        textAlign = align
                        typeface = android.graphics.Typeface.create(
                            android.graphics.Typeface.DEFAULT,
                            if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
                        )
                    }

                drawLine(Color(0xFF2C3036), Offset(pad, 44f * sy), Offset(size.width - pad, 44f * sy), strokeWidth = 2f * sx)
                drawLine(accent.copy(alpha = 0.55f), Offset(pad, 44f * sy), Offset(activeX, 44f * sy), strokeWidth = 2f * sx)
                options.forEachIndexed { index, minutes ->
                    val x = pad + usable * index.toFloat() / denominator
                    val active = index == activeIndex
                    val major = options.size <= 7 || minutes % 30 == 0
                    if (!major && !active) return@forEachIndexed
                    drawLine(
                        color = if (active) accent else Color(0xFF5C626B),
                        start = Offset(x, (if (major) 31f else 38f) * sy),
                        end = Offset(x, (if (active) 51 else 45).toFloat() * sy),
                        strokeWidth = (if (active) 2.2f else 1.2f) * sx
                    )
                    if (!active && (!major || options.size > 7 && abs(index - activeIndex) < 4)) return@forEachIndexed
                    val align = when (index) {
                        0 -> android.graphics.Paint.Align.LEFT
                        options.lastIndex -> android.graphics.Paint.Align.RIGHT
                        else -> android.graphics.Paint.Align.CENTER
                    }
                    val paint = makePaint(if (active) accent else Titanium, 11f, active, align)
                    drawContext.canvas.nativeCanvas.drawText(if (minutes == 0) "Now" else "${minutes}m", x, 69f * sy, paint)
                }

                drawLine(accent, Offset(activeX, 25f * sy), Offset(activeX, 51f * sy), strokeWidth = 2.4f * sx)
                val diamond = Path().apply {
                    moveTo(activeX, 17f * sy)
                    lineTo(activeX + 7f * sx, 25f * sy)
                    lineTo(activeX, 33f * sy)
                    lineTo(activeX - 7f * sx, 25f * sy)
                    close()
                }
                drawPath(diamond, accent)
                drawContext.canvas.restore()
            }
        }
    }
}

@Composable
internal fun ClimateTimerRuler(
    selectedMinutes: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit
) = TimerRuler(CLIMATE_TIMER_OPTIONS, selectedMinutes, enabled, onSelect)

/** Sculpted top-down 2025 GV70 outline directly on Carbon with borderless seat buttons (for capable trims). */
@Composable
internal fun TopDownCabinSeats(
    seats: List<Int>,
    reported: List<Int?>,
    available: List<List<Int>>,
    enabled: Boolean,
    onTapSeat: (Int) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(276.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.width(254.dp).height(276.dp)) {
            drawGv70TopDownSilhouette()
        }

        Column(
            modifier = Modifier.width(120.dp).padding(top = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    SteeringWheelCueGlyph(color = Titanium, size = 16.dp)
                }
                Spacer(Modifier.weight(1f))
            }
            if (available.take(2).any { it.isNotEmpty() }) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SeatZone(0, seats[0], reported.getOrNull(0), available[0], mirror = false, isRear = false, enabled = enabled, onTap = onTapSeat, modifier = Modifier.weight(1f))
                SeatZone(1, seats[1], reported.getOrNull(1), available[1], mirror = true, isRear = false, enabled = enabled, onTap = onTapSeat, modifier = Modifier.weight(1f))
            }
            if (available.drop(2).any { it.isNotEmpty() }) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SeatZone(2, seats[2], reported.getOrNull(2), available[2], mirror = false, isRear = true, enabled = enabled, onTap = onTapSeat, modifier = Modifier.weight(1f))
                SeatZone(3, seats[3], reported.getOrNull(3), available[3], mirror = true, isRear = true, enabled = enabled, onTap = onTapSeat, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SeatZone(
    index: Int,
    code: Int,
    reportedCode: Int?,
    choices: List<Int>,
    mirror: Boolean,
    isRear: Boolean,
    enabled: Boolean,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val supported = choices.isNotEmpty()
    val lvl = if (isRear) (if (code != 2) 1 else 0) else seatLevelIndex(code, choices)
    val maxBars = if (isRear) 1 else choices.size.coerceIn(1, 3)
    val on = lvl > 0
    val reportedOn = reportedCode in 6..8
    val seatDesc = listOf("Driver seat", "Passenger seat", "Rear left seat", "Rear right seat")[index]

    Box(
        modifier = modifier
            .height(56.dp)
            .then(
                if (on) Modifier.luxButtonSurface(appearance, active = true)
                else Modifier.clip(appearance.buttonRadius)
            )
            .semantics { contentDescription = "$seatDesc heat level $lvl" }
            .clickable(enabled = enabled && supported) { onTap(index) },
        contentAlignment = Alignment.Center
    ) {
        if (reportedOn) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 7.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SeatGlyph(
                color = when {
                    !supported -> Color(0xFF343940)
                    on -> Platinum
                    else -> Color(0xFF5C626B)
                },
                mirror = mirror,
                heated = on,
                size = 23.dp
            )
            if (supported) {
                SeatHeatBars(level = lvl, maxBars = maxBars, barWidth = 11.dp, barHeight = 3.dp)
            }
        }
    }
}

@Composable
private fun availableRelease(): org.opengenesis.core.ReleaseInfo? {
    if (LocalPreviewProfile.current != null) return null
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context, ReleaseUpdates.revision) {
        if (ReleaseUpdates.enabled(context)) ReleaseUpdates.cached(context) else null
    }
}

@Composable
internal fun UpdatePreferences() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appearance = LocalAppearance.current
    val automatic = remember(ReleaseUpdates.revision) { ReleaseUpdates.automatic(context) }
    val alerts = remember(ReleaseUpdates.revision) { ReleaseUpdates.alerts(context) }
    val access = LocalNotificationAccess.current
    Column(Modifier.fillMaxWidth().luxCardSurface(appearance)) {
        SettingsToggleRow(
            title = "Update notifications",
            subtitle = "Check for official releases each afternoon and send one silent notification per release.",
            checked = updateNotificationsEnabled(automatic, alerts),
            enabled = true
        ) {
            val enable = !updateNotificationsEnabled(automatic, alerts)
            ReleaseUpdates.configure(context, enable)
        }
        if (automatic && alerts && access.updateChannelBlocked) {
            TextButton(onClick = {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, ReleaseUpdates.CHANNEL))
            }) {
                Text("Update notifications blocked · Open Android settings", color = appearance.accent)
            }
        }
    }
}
