package org.opengenesis.owner

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import org.opengenesis.core.OwnerAccess
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.*
import org.json.JSONObject
import org.opengenesis.core.*
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.math.abs

private class Failure(val reason: String) : Exception()

private class PhoneReads(private val api: PyObject) : UsReads {
    private var enrollment: ReadResponse? = null

    private fun response(value: PyObject): ReadResponse {
        val text = value.toString()
        if (!text.startsWith("{")) throw Failure(text)
        return ReadResponse(200, text)
    }

    fun login(creds: SavedCredentials): SavedCredentials {
        enrollment = response(api.callAttr("sign_in", creds.email, creds.password, creds.pin))
        val extra = JSONObject(api.callAttr("connection").toString())
        return creds.copy(device = extra.optString("device", ""), token = extra.optString("token", ""))
    }

    override fun enrollment() = checkNotNull(enrollment).also { enrollment = null }

    override fun cachedStatus(registration: String, vin: String, generation: Int) =
        response(api.callAttr("status", registration, vin, generation, false))

    override fun liveStatus(registration: String, vin: String, generation: Int) =
        response(api.callAttr("status", registration, vin, generation, true))

    fun alive(): Boolean = try {
        api.callAttr("alive").toBoolean()
    } catch (_: Exception) {
        false
    }

    fun capabilities(): Controls {
        val data = JSONObject(api.callAttr("controls").toString())
        val levels = data.getJSONArray("heat")
        val enrolled = data.optJSONArray("enrolled_heat") ?: levels
        val ventArr = data.optJSONArray("vent")
        val ev = data.getBoolean("ev")
        return Controls(
            supported = data.optBoolean("supported", ev),
            ev = ev,
            climate = data.getBoolean("climate"),
            charging = data.optBoolean("charging", ev),
            generation = data.getInt("generation"),
            heat = List(4) { seat ->
                val row = levels.getJSONArray(seat)
                List(row.length()) { row.getInt(it) }
            },
            enrolledHeat = List(4) { seat ->
                val row = enrolled.getJSONArray(seat)
                List(row.length()) { row.getInt(it) }
            },
            steeringWheel = data.optBoolean("steering_wheel", true),
            rearMirror = data.optBoolean("rear_mirror", true),
            vent = List(4) { idx -> ventArr?.optBoolean(idx, false) ?: false },
            modelCode = data.optString("model_code", ""),
            service = Service.valueOf(data.optString("provider", "GENESIS")),
            drive = Drive.valueOf(data.optString("powertrain", "UNKNOWN")),
            limits = data.optBoolean("limits", ev),
            lights = data.optBoolean("lights", false),
            hornLights = data.optBoolean("horn_lights", false),
            camera = data.optBoolean("camera", false),
            location = data.optBoolean("location", false),
            locks = data.optBoolean("locks", data.optBoolean("supported", ev))
        )
    }

    fun send(action: Remote, settings: Climate, authenticated: Boolean) =
        api.callAttr(
            "command",
            action.name,
            settings.temperature,
            settings.defrost,
            settings.seats.joinToString(""),
            authenticated,
            settings.rearMirrorDefrost,
            settings.steeringWheelHeat
        ).toString()

    fun setChargeLimits(acLimit: Int, dcLimit: Int): String =
        api.callAttr("set_charge_limits", acLimit, dcLimit).toString()

    fun locate(authenticated: Boolean): String = api.callAttr("locate", authenticated).toString()

    fun svmDetails(authenticated: Boolean): String = try {
        api.callAttr("svm_details", authenticated).toString()
    } catch (_: OutOfMemoryError) {
        """{"status":"UNAVAILABLE","message":"Not enough memory to load the full-resolution capture."}"""
    }

    fun svmCapture(authenticated: Boolean): String =
        api.callAttr("svm_capture", authenticated).toString()

    fun progress(actionName: String): String =
        api.callAttr("progress", actionName, true).toString()

    override fun close() {
        enrollment = null
        api.callAttr("close")
    }
}

private sealed interface Page {
    data object Preparing : Page
    data object Incompatible : Page
    data object BiometricLock : Page
    data object Login : Page
    data object Accounts : Page
    class Connect(val service: Service, val account: String? = null) : Page
    class Pending(val label: String) : Page
    class Select(val vehicles: List<Vehicle>, val restoreLogin: SavedCredentials? = null) : Page
    class Result(val dashboard: Dashboard) : Page
    class Error(val detail: String) : Page
}

class MainActivity : ComponentActivity() {
    companion object {
        // Activity and JobService callbacks both run on the main thread.
        private val instances = mutableSetOf<MainActivity>()
        internal fun hasVehicleWork() = instances.any {
            it.screenVisible || it.job?.isActive == true || it.currentDashboard()?.busy != null
        }
    }

    private lateinit var vault: Vault
    private lateinit var store: PreWarmStore
    private lateinit var appearanceStore: AppearanceStore
    private val book by lazy { GarageBook(this) }
    private var fleet by mutableStateOf<List<Vehicle>>(emptyList())
    private var carContext: android.content.Context = this
    private val parkedSessions = mutableMapOf<String, Pair<UsGarage, PhoneReads>>()
    private val dashboards = mutableMapOf<String, Dashboard>()
    private val logins = mutableMapOf<String, SavedCredentials>()
    private var beforeSwitch: Dashboard? = null
    private var accountMessage by mutableStateOf<String?>(null)
    private var accountsRevision by mutableIntStateOf(0)
    private var showAccountsOnUnlock = false
    private var destination by mutableStateOf<GarageDestination?>(null)

    private fun hasSavedAccess() = vault.hasCredentials() || book.cars().any {
        book.access(it.id).active && Vault(scoped(it)).hasCredentials()
    }

    private fun openDestination(): Boolean {
        val requested = destination ?: return false
        if (page == Page.Preparing || page == Page.BiometricLock) return false
        val current = currentDashboard()
        if (page != Page.Accounts && current == null) return false
        if (current?.busy != null || prompt != null) {
            android.widget.Toast.makeText(this, "Finish the current action before switching vehicles.",
                android.widget.Toast.LENGTH_SHORT).show()
            return true
        }
        destination = null
        val car = requested.resolve(savedCars(), book::access)
        when {
            car == null -> {
                if (current != null) returnToAccounts()
                accountMessage = "This vehicle link is no longer active. Choose a vehicle in My Garage."
            }
            current == null -> openSaved(car)
            current.car.id == car.id -> subScreen = SubScreen.HOME
            fleet.any { it.id == car.id } -> switchVehicle(car)
            else -> returnToAccounts()
        }
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        destination = intent.garageDestination()
    }

    override fun onResume() {
        super.onResume()
        refreshNotificationAccess()
        openDestination()
    }
    private var linkingGroup: String? = null
    private var verification by mutableStateOf<Verification?>(null)

    private fun reader(creds: SavedCredentials, interactive: Boolean = false): PhoneReads {
        val ticket = epoch
        val callback = if (interactive && creds.provider == Service.KIA) java.util.function.Function<String, String> { choices ->
            val request = Verification(choices)
            runOnUiThread { if (epoch == ticket) verification = request else request.reply("") }
            val code = request.waitForReply()
            runOnUiThread { if (verification === request) verification = null }
            code
        } else null
        return PhoneReads(Python.getInstance().getModule("owner_api").callAttr(
            "make_garage", creds.provider.name, creds.device, creds.token, callback
        ))
    }
    private var group = ""
    private fun scoped(car: Vehicle) = CarContext(this, car.id)
    private fun activate(car: Vehicle, controls: Controls) {
        val powertrainKey = "enrolledEv${car.id}"
        book.prefs.edit().putString("drive${car.id}", controls.drive.name)
            .putBoolean("locks${car.id}", controls.supported && controls.locks)
            .putBoolean("climate${car.id}", controls.climate).apply()
        if (controls.drive != Drive.UNKNOWN) book.prefs.edit().putBoolean(powertrainKey, controls.ev).apply()
        else book.prefs.edit().remove(powertrainKey).apply()
        carContext = scoped(car)
        store = PreWarmStore(carContext)
        presets = store.loadPresets()
        homePresetSlots = store.loadHomePresetSlots(presets)
        schedules = store.loadSchedules()
        timer = store.loadTimer()
        val effStore = EfficiencyStore(carContext)
        efficiencyCapacity = effStore.loadCapacity(book.appearance(car.id).capacityModel(controls), controls.ev)
        efficiencySamples = effStore.loadSamples()
        efficiencyOverrides = effStore.loadOverrides()
        val global = vault.loadPrefs()
        appPrefs = Vault(carContext).loadPrefs().copy(
            autoSelectVehicle = global.autoSelectVehicle,
            units = global.units,
            lastVehicleName = book.name(car)
        )
        hasSavedCreds = Vault(carContext).hasCredentials()
        book.prefs.edit().putString("active", car.id).apply()
    }

    private fun recordEfficiency(car: Vehicle, report: Report, controls: Controls) {
        val effStore = EfficiencyStore(scoped(car))
        val cap = effStore.loadCapacity(book.appearance(car.id).capacityModel(controls), controls.ev)
        val odo = report.odometerMiles ?: car.odometerMiles ?: book.odometer(car.id)
        if (odo != null) book.saveOdometer(car.id, odo)
        val pct = report.powertrainPercent(controls.ev).takeUnless { controls.drive == Drive.UNKNOWN || controls.drive == Drive.FCEV }
        val updatedSamples = if (odo != null && pct != null) {
            effStore.recordSample(
                EfficiencySample(
                    timestampMs = report.observed?.toEpochMilli() ?: System.currentTimeMillis(),
                    odometerMiles = odo,
                    energyPct = pct,
                    rangeMiles = report.efficiencyRange(controls.drive),
                    charging = report.charging == true,
                    pluggedIn = report.pluggedIn == true,
                    climateOn = report.climateOn == true
                )
            )
        } else effStore.loadSamples()
        if (car.id == carContext.carKey) {
            efficiencyCapacity = cap
            efficiencySamples = updatedSamples
            efficiencyOverrides = effStore.loadOverrides()
        }
    }

    private fun returnToAccounts() {
        val sessionOnly = logins.filterKeys { book.access(it).active }
        end(Page.Accounts)
        logins.putAll(sessionOnly)
        accountsRevision++
        if (savedCars().isEmpty()) page = Page.Login
    }

    private fun updateGarage() {
        val current = currentDashboard() ?: return
        if (book.hidden(current.car.id)) {
            replaceRetiredPrimary(book.account(current.car.id))
            returnToAccounts()
            return
        }
        for (id in parkedSessions.keys.filter { book.hidden(it) }) parkedSessions.remove(id)?.first?.close()
        dashboards.keys.removeAll { book.hidden(it) }
        val original = fleet.firstOrNull { it.id == current.car.id } ?: run {
            returnToAccounts()
            return
        }
        val updated = book.appearance(original.id)
        val adjusted = current.enrollment.restrict(updated.equipment)
        book.prefs.edit().putBoolean("climate${original.id}", adjusted.climate)
            .putBoolean("locks${original.id}", adjusted.locks).apply()
        WidgetUpdater.refreshAll(this)
        efficiencyCapacity = EfficiencyStore(carContext).loadCapacity(
            book.appearance(original.id).capacityModel(current.controls), current.controls.ev
        )
        page = Page.Result(current.copy(car = original.copy(name = book.name(original)), profile = book.appearance(original.id),
            climate = current.climate.sanitizeFor(adjusted)).applyServiceAccess(current.enrollment))
    }

    private fun switchVehicle(car: Vehicle, reload: Boolean = false) {
        val old = currentDashboard() ?: return
        if (old.busy != null || prompt != null) {
            android.widget.Toast.makeText(this, "Finish the current action before switching vehicles.",
                android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (!book.access(car.id).active ||
            fleet.none { it.id == car.id } || book.prefs.getString("group${car.id}", null) != group) return
        val cleared = old.clearVehiclePosition().copy(svm = SvmUiState())
        beforeSwitch = cleared
        dashboards[old.car.id] = cleared
        val cached = dashboards[car.id]?.let { previous ->
            val profile = book.appearance(car.id)
            previous.copy(car = car.copy(name = book.name(car)), profile = profile,
                controls = previous.enrollment.restrict(profile.equipment))
        }
        val id = ++epoch
        subScreen = SubScreen.HOME
        page = Page.Result(cleared.copy(busy = "Opening ${book.name(car)}…"))
        job = scope.launch {
            var candidate: UsGarage? = null
            try {
                finishingCall?.join()
                val parked = parkedSessions.remove(car.id)
                candidate = parked?.first
                if (parked != null && !reload && withContext(Dispatchers.IO) { parked.second.alive() }) {
                    val result = openVehicle(parked.first, parked.second, car) as? Page.Result
                        ?: throw Failure("Report unavailable.")
                    installSession(old.car.id, car.id, parked.first, parked.second)
                    candidate = null
                    page = result
                    return@launch
                }
                parked?.first?.close()
                val creds = logins[car.id] ?: withContext(Dispatchers.IO) {
                    val access = book.access(car.id)
                    Vault(scoped(car)).loadCredentials() ?: fleet.firstNotNullOfOrNull { other ->
                        if (other.id != car.id && book.account(other.id) == access.account)
                            Vault(scoped(other)).loadCredentials()?.takeIf(access::accepts) else null
                    }
                }
                    ?: throw Failure("Sign in to this vehicle’s account.")
                if (!book.access(car.id).accepts(creds))
                    throw Failure("Reconnect this vehicle’s account.")
                val (session, reads, refreshed) = withContext(Dispatchers.IO) {
                    val reader = reader(creds)
                    val next = UsGarage(reader, creds.identity)
                    candidate = next
                    val updated = reader.login(creds)
                    Triple(next, reader, updated)
                }
                val vehicles = session.vehicles()
                val target = vehicles.singleOrNull { it.id == car.id }
                if (target == null) {
                    retireMissing(vehicles, creds.accountId)
                    if (!book.access(old.car.id).active) {
                        returnToAccounts()
                        accountMessage = "Vehicle no longer enrolled. Reconnect the account to refresh its vehicles."
                        return@launch
                    }
                    throw Failure("Vehicle no longer enrolled.")
                }
                registerFleet(vehicles, refreshed, car.id !in logins, session)
                val result = openVehicle(session, reads, target) as? Page.Result ?: throw Failure("Report unavailable.")
                installSession(old.car.id, car.id, session, reads)
                candidate = null
                page = result
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (epoch == id) {
                    if (!book.access(old.car.id).active) {
                        returnToAccounts()
                        accountMessage = "The previous vehicle is no longer enrolled."
                    } else if (cached != null && book.access(car.id).active && error is Failure && listOf("timed out", "interrupted", "Network unavailable", "service unavailable", "didn't wake").any { error.reason.contains(it, true) }) {
                        garage?.close()
                        garage = null
                        phone = null
                        activate(car, cached.controls)
                        page = Page.Result(cached.copy(notice = "Offline · Showing saved report."))
                    } else {
                        activate(old.car, old.controls)
                        page = Page.Result(old.copy(notice = (error as? Failure)?.reason ?: "Could not switch. Previous vehicle retained."))
                    }
                }
            } finally {
                if (epoch == id) beforeSwitch = null
                candidate?.close()
            }
        }
    }

    private fun installSession(previous: String, next: String, session: UsGarage, reads: PhoneReads) {
        val existing = garage
        val adapter = phone
        if (previous != next && existing != null && adapter != null &&
            book.access(previous).active && existing.isBoundTo(previous)) {
            parkedSessions.put(previous, existing to adapter)?.first?.close()
        } else existing?.close()
        garage = session
        phone = reads
    }

    private suspend fun registerFleet(vehicles: List<Vehicle>, creds: SavedCredentials, remember: Boolean, session: UsGarage) {
        val account = creds.accountId
        retireMissing(vehicles, account)
        storeFleet(vehicles, creds, remember, session)
    }

    private fun pauseAutomation(context: Context) {
        PreWarmScheduler.suspendAll(context)
        val local = PreWarmStore(context)
        val schedules = local.loadSchedules()
        if (schedules.any { it.enabled }) local.saveSchedules(schedules.map { it.copy(enabled = false) })
        local.saveTripBoost(TripBoostState())
    }

    private fun retireMissing(vehicles: List<Vehicle>, account: String) {
        val enrolled = vehicles.map { it.id }.toSet()
        for (id in book.keys()) {
            if (book.account(id) == account && id !in enrolled && !book.prefs.getBoolean("retired$id", false)) {
                parkedSessions.remove(id)?.first?.close()
                dashboards.remove(id)
                logins.remove(id)
                book.prefs.edit().putBoolean("retired$id", true).apply()
                book.revokeWork(id)
                val retired = CarContext(this, id)
                Vault(retired).clearCredentials()
                pauseAutomation(retired)
            }
        }
        fleet = fleet.filterNot { book.prefs.getBoolean("retired${it.id}", false) }
        accountsRevision++
    }

    private suspend fun storeFleet(vehicles: List<Vehicle>, creds: SavedCredentials, remember: Boolean, session: UsGarage) {
        val account = creds.accountId
        val visible = vehicles.filterNot { book.hidden(it.id) }
        val ids = visible.map { it.id }.toSet()
        val previouslySaved = visible.filter { Vault(scoped(it)).hasCredentials() }.map { it.id }.toSet()
        val saved = creds.takeIf { remember }
        val otherCars = savedCars().filter { book.account(it.id) != account }
        withContext(Dispatchers.IO) {
            val primary = vault.loadCredentials()
            val replacement = primaryForFleet(primary, account, saved) {
                otherCars.firstNotNullOfOrNull { other ->
                    Vault(scoped(other)).loadCredentials()?.takeIf(book.access(other.id)::accepts)
                }
            }
            val task = currentCoroutineContext()
            vault.saveFleet(ids, saved, replacement) { task.isActive }
        }
        val edit = book.prefs.edit()
        for (car in vehicles) {
            if (!remember && car.id in previouslySaved) {
                book.revokeWork(car.id)
                pauseAutomation(scoped(car))
            }
            edit.remove("retired${car.id}").putString("service${car.id}", creds.provider.name)
                .putString("physical${car.id}", session.physicalId(car.id))
                .putString("mask$account", creds.email.take(1) + "•••@" + creds.email.substringAfter('@'))
            edit.putString("group${car.id}", group).putString("account${car.id}", account)
            if (!book.hidden(car.id)) book.register(car)
            if (!remember) logins[car.id] = creds else logins.remove(car.id)
        }
        edit.apply()
        if (remember) visible.filter { it.id !in previouslySaved }.forEach { PreWarmScheduler.syncAll(scoped(it)) }
        WidgetUpdater.refreshAll(this)
        fleet = (vehicles + book.cars().filter {
            book.prefs.getString("group${it.id}", null) == group &&
                book.account(it.id) != account && (it.id in logins || Vault(scoped(it)).hasCredentials())
        }).distinctBy { it.id }
    }

    private var epoch by mutableIntStateOf(0)
    private class RouteReview(val dashboard: Dashboard, val session: Int, val deadline: Long)
    private var routeReview by mutableStateOf<RouteReview?>(null)
    private var page by mutableStateOf<Page>(Page.Preparing)
    private var subScreen by mutableStateOf(SubScreen.HOME)
    private var presets by mutableStateOf<List<ClimatePreset>>(emptyList())
    private var homePresetSlots by mutableStateOf<List<String?>>(List(4) { null })
    private var schedules by mutableStateOf<List<WeeklySchedule>>(emptyList())
    private var timer by mutableStateOf<CountdownTimer?>(null)
    private var appPrefs by mutableStateOf(AppPrefs())
    private var appearance by mutableStateOf(AppearanceSettings())
    private var efficiencySamples by mutableStateOf<List<EfficiencySample>>(emptyList())
    private var efficiencyOverrides by mutableStateOf<Map<Long, LegOverride>>(emptyMap())
    private var efficiencyCapacity by mutableDoubleStateOf(74.0)
    private var hasSavedCreds by mutableStateOf(false)
    private var locationPermTick by mutableIntStateOf(0)

    private var garage: UsGarage? = null
    private var phone: PhoneReads? = null
    private var prompt by mutableStateOf<CancellationSignal?>(null)
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val notifyPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshNotificationAccess() }

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            locationPermTick++
        }

    private val btPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* graceful */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instances.add(this)
        ReleaseUpdates.schedule(this)
        if (savedInstanceState == null) destination = intent.garageDestination()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        window.decorView.importantForAutofill =
            android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        vault = Vault(applicationContext)
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        store = PreWarmStore(applicationContext)
        appearanceStore = AppearanceStore(applicationContext)
        presets = store.loadPresets()
        homePresetSlots = store.loadHomePresetSlots(presets)
        schedules = store.loadSchedules()
        timer = store.loadTimer()
        appPrefs = vault.loadPrefs()
        appearance = appearanceStore.load()
        hasSavedCreds = vault.hasCredentials()
        PreWarmNotifications.ensureChannel(applicationContext)

        scope.launch {
            val ready = withContext(Dispatchers.IO) {
                try {
                    if (!Python.isStarted()) Python.start(AndroidPlatform(applicationContext))
                    Python.getInstance().getModule("owner_api").callAttr("preflight").toBoolean()
                } catch (_: Exception) {
                    false
                } catch (_: LinkageError) {
                    false
                }
            }
            if (!ready) {
                page = Page.Incompatible
            } else if (hasSavedAccess() && Build.VERSION.SDK_INT >= 30) {
                page = Page.BiometricLock
                if (screenVisible) promptBiometricSignIn()
            } else {
                page = Page.Login
            }
        }

        setContent {
            if (Build.VERSION.SDK_INT >= 33) {
                val allowPreview = page !is Page.Connect && verification == null
                SideEffect { setRecentsScreenshotEnabled(allowPreview) }
            }
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalNotificationAccess provides notificationAccess,
                LocalUnits provides appPrefs.units
            ) {
                MaterialTheme(colorScheme = openGenesisColorScheme(appearance.accent)) {
                    LaunchedEffect(destination, page is Page.Accounts, currentDashboard()?.car?.id,
                        currentDashboard()?.busy, prompt) {
                        if (destination != null && prompt == null && currentDashboard()?.busy == null &&
                            (page == Page.Accounts || currentDashboard() != null)) openDestination()
                    }
                    key(epoch) { Screen() }
                }
            }
        }
    }

    private var notificationAccess by mutableStateOf(NotificationAccess())
    private val notificationPrefs by lazy { getSharedPreferences("notification_onboarding", MODE_PRIVATE) }

    private fun refreshNotificationAccess() {
        val allowed = getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val missing = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        val canAsk = !allowed && missing && (!notificationPrefs.getBoolean("requested", false) ||
            shouldShowRequestPermissionRationale(permission))
        if (allowed) dismissNotificationIntro()
        notificationAccess = NotificationAccess(
            allowed = allowed,
            updatesAllowed = ReleaseUpdates.notificationsAllowed(this),
            introduced = notificationPrefs.getBoolean("introduced", false),
            canAsk = canAsk,
            dismiss = ::dismissNotificationIntro,
            enable = {
                dismissNotificationIntro()
                if (canAsk) {
                    notificationPrefs.edit().putBoolean("requested", true).apply()
                    notifyPermissionLauncher.launch(permission)
                } else {
                    startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                }
            }
        )
    }

    private fun dismissNotificationIntro() {
        if (!notificationPrefs.getBoolean("introduced", false)) {
            notificationPrefs.edit().putBoolean("introduced", true).apply()
        }
        notificationAccess = notificationAccess.copy(introduced = true)
    }

    private fun requestLocationPermissionIfNeeded() {
        if (!hasLocationPermission(this)) {
            locationPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    private fun requestBluetoothPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) {
            btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    private fun end(next: Page = if (hasSavedAccess() && Build.VERSION.SDK_INT >= 30) Page.BiometricLock else Page.Login) {
        clearGrace()
        routeReview = null
        destination = null
        epoch++
        accountMessage = null
        verification?.reply("")
        verification = null
        beforeSwitch = null
        parkedSessions.values.forEach { it.first.close() }
        parkedSessions.clear()
        dashboards.clear()
        logins.clear()
        fleet = emptyList()
        linkingGroup = null
        val previous = prompt
        prompt = null
        previous?.cancel()
        phone = null
        job?.cancel()
        job = null
        garage?.close()
        garage = null
        subScreen = SubScreen.HOME
        page = next
    }

    private fun signOut() {
        book.keys().forEach(VehicleActionJob::stopForVehicle)
        end(Page.Login)
        try {
            vault.clearCredentials()
        } catch (_: Exception) {
            page = Page.Error("Could not finish clearing saved logins. Clear app storage in Android settings.")
            return
        }
        hasSavedCreds = false
        book.keys().forEach {
            val car = CarContext(this, it)
            PreWarmScheduler.forget(car)
            EfficiencyStore(car).clear()
            Vault(car).clearPreferences()
        }
        PreWarmScheduler.forget(applicationContext)
        efficiencySamples = emptyList()
        efficiencyOverrides = emptyMap()
        vault.clearPreferences()
        appPrefs = vault.loadPrefs()
        getSystemService(android.app.NotificationManager::class.java).cancelAll()
        book.prefs.edit().clear().apply()
        WidgetUpdater.refreshAll(this)
    }

    private var screenVisible by mutableStateOf(false)

    private val grace = SessionGrace()
    private var lockTimer: Job? = null
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF && page != Page.Preparing && page != Page.Incompatible) end()
        }
    }

    private fun clearGrace() {
        lockTimer?.cancel()
        lockTimer = null
        grace.clear()
    }

    override fun onStart() {
        super.onStart()
        // Android may suspend the timer while backgrounded. Check before showing the dashboard.
        if (grace.expired(SystemClock.elapsedRealtime())) {
            val requested = destination
            end()
            destination = requested
        } else clearGrace()
        screenVisible = true
    }

    override fun onStop() {
        screenVisible = false
        routeReview = null
        clearSensitiveView()
        val pendingPrompt = prompt
        prompt = null
        pendingPrompt?.cancel()
        when {
            page == Page.Preparing || page == Page.Incompatible -> Unit
            !getSystemService(android.os.PowerManager::class.java).isInteractive ||
                getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked -> end()
            page is Page.Result || page == Page.Accounts || page is Page.Connect || page is Page.Select || verification != null -> {
                grace.background(SystemClock.elapsedRealtime())
                if (lockTimer == null) lockTimer = scope.launch {
                    delay(SessionGrace.TIMEOUT_MS)
                    if (!screenVisible && grace.expired(SystemClock.elapsedRealtime())) end()
                }
            }
            else -> end()
        }
        super.onStop()
    }

    override fun onDestroy() {
        instances.remove(this)
        unregisterReceiver(screenOff)
        end(Page.Login)
        scope.cancel()
        super.onDestroy()
    }

    private fun publishVehicleSnapshot(car: Vehicle, report: Report, climateSession: ClimateSessionState?) {
        val previous = store.loadWidgetSnapshot()
        val climateActive = report.climateOn ?: previous.climateOn
        val electric = book.enrolledEv(car.id)
        val plug = electric == true || book.drive(car.id) == Drive.PHEV
        val charging = plug && (report.charging ?: previous.charging)
        val flow = report.energyFlowDirection(Instant.now())
        store.saveWidgetSnapshot(
            WidgetSnapshot(
                vehicleName = car.name,
                rangeMiles = report.efficiencyRange(book.drive(car.id)) ?: previous.rangeMiles.takeUnless { book.drive(car.id).isHybrid },
                battery = electric?.let { report.powertrainPercent(it) } ?: previous.battery,
                traction = if (book.drive(car.id) in listOf(Drive.PHEV, Drive.HEV)) report.battery ?: previous.traction else null,
                acLimit = if (electric == true) report.acChargeLimit ?: previous.acLimit else null,
                charging = charging,
                draining = !charging && flow == EnergyFlow.DRAINING,
                locked = report.locked ?: previous.locked,
                climateOn = climateActive,
                climateTempF = report.targetTempF ?: climateSession?.temperature,
                observedMs = report.observed?.toEpochMilli() ?: System.currentTimeMillis(),
                battery12v = report.battery12v ?: previous.battery12v
            )
        )
        WidgetUpdater.refreshAll(applicationContext)
        PreWarmNotifications.updateLiveCharging(carContext, report)
        PreWarmNotifications.updateLiveClimate(carContext, if (climateActive) climateSession else null)
    }

    private fun promptBiometricSignIn() {
        if (Build.VERSION.SDK_INT < 30 || prompt != null) return
        val methods = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val signal = CancellationSignal()
        prompt = signal
        try {
            BiometricPrompt.Builder(this)
                .setTitle("Open Genesis")
                .setSubtitle("Sign in")
                .setAllowedAuthenticators(methods)
                .build()
                .authenticate(signal, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (prompt !== signal) return
                        prompt = null
                        if (!screenVisible || page != Page.BiometricLock) return
                        val creds = vault.loadCredentials() ?: book.cars().firstNotNullOfOrNull { car ->
                            Vault(scoped(car)).loadCredentials()?.takeIf(book.access(car.id)::accepts)
                        }
                        if (creds == null) {
                            // A damaged credential should not require wiping every profile.
                            val recoverable = book.cars().firstOrNull {
                                book.access(it.id).active && Vault(scoped(it)).hasCredentials()
                            }
                            group = recoverable?.let { book.prefs.getString("group${it.id}", null) }.orEmpty()
                            destination = null
                            accountMessage = "Saved login unavailable. Reconnect your account in My Garage."
                            page = if (group.isEmpty()) Page.Login else Page.Accounts
                            return
                        }
                        group = book.prefs.getString("link${creds.accountId}", null) ?: creds.accountId
                        page = Page.Accounts
                        if (openDestination()) return
                        val cars = savedCars()
                        val active = book.startupVehicle(cars, appPrefs.autoSelectVehicle)
                        if (cars.isEmpty()) login(creds, true, true)
                        else if (active != null && !showAccountsOnUnlock) {
                            page = Page.Accounts
                            openSaved(active)
                        }
                        else { showAccountsOnUnlock = false; page = Page.Accounts }
                    }

                    override fun onAuthenticationError(code: Int, message: CharSequence) {
                        if (prompt !== signal) return
                        prompt = null
                    }
                })
        } catch (_: RuntimeException) {
            prompt = null
        }
    }

    private fun work(label: String, action: suspend () -> Page) {
        val id = epoch
        val returningToGarage = page == Page.Accounts || linkingGroup != null || page is Page.Select
        page = Page.Pending(label)
        job = scope.launch {
            val result = try {
                action()
            } catch (_: CancellationException) {
                return@launch
            } catch (e: Failure) {
                Page.Error(e.reason)
            } catch (_: ReadException) {
                Page.Error("Could not confirm the vehicle or read its report.")
            } catch (_: Exception) {
                Page.Error("Connection stopped. No retry sent.")
            }
            if (epoch != id) return@launch
            if (result is Page.Select || result is Page.Result) page = result
            else if (result is Page.Error && screenVisible && (linkingGroup != null || returningToGarage)) {
                garage?.close()
                garage = null
                phone = null
                linkingGroup = null
                accountMessage = result.detail
                page = Page.Accounts
            } else end(result)
        }
    }

    private fun currentDashboard(): Dashboard? = (page as? Page.Result)?.dashboard

    private fun setDashboard(id: Int, next: Dashboard) {
        if (epoch == id && page is Page.Result) {
            val current = currentDashboard() ?: return
            val result = current.applyProgress(next)
            page = Page.Result(if (current.pendingAction != null && next.pendingAction == null) {
                result.copy(commandStarted = null, completedAt = Instant.now())
            } else result)
        }
    }

    // Cancelling a coroutine cannot interrupt an in-flight blocking Python call.
    private var finishingCall: Job? = null

    private fun cancelActiveWork() {
        val current = currentDashboard() ?: return
        val active = job ?: return
        active.cancel()
        if (finishingCall?.isCompleted != false) finishingCall = active
        job = null
        beforeSwitch?.let { original ->
            beforeSwitch = null
            epoch++
            if (!book.access(original.car.id).active) {
                returnToAccounts()
                return
            }
            activate(original.car, original.controls)
            page = Page.Result(original)
            return
        }
        val notice = if (current.syncing || current.locating || current.svm.busyLabel != null) "Stopped waiting."
            else "Stopped waiting. The command may still complete. $VERIFY"
        page = Page.Result(
            current.copy(
                busy = null,
                pendingAction = null,
                syncing = false,
                locating = false,
                svm = current.svm.copy(busyLabel = null, lastStatus = if (current.svm.busyLabel != null) "Cancelled" else current.svm.lastStatus),
                notice = notice
            )
        )
    }

    private fun savedCars() = book.cars().filter {
        book.access(it.id).active && book.prefs.getString("group${it.id}", null) == group &&
            (it.id in logins || Vault(scoped(it)).hasCredentials())
    }

    private fun openSaved(car: Vehicle) {
        accountMessage = null
        val creds = logins[car.id] ?: Vault(scoped(car)).loadCredentials()
        if (creds == null || !book.access(car.id).accepts(creds)) {
            accountMessage = "Reconnect this vehicle’s account."
            return
        }
        login(creds, vault.loadSavedEmail().isNotBlank(), car.id !in logins, car.id)
    }

    private fun replaceRetiredPrimary(account: String) {
        val current = vault.loadCredentials() ?: return
        if (current.accountId != account) return
        val next = savedCars().firstNotNullOfOrNull { other ->
            Vault(scoped(other)).loadCredentials()?.takeIf(book.access(other.id)::accepts)
        }
        if (next == null) vault.clearPrimary() else vault.saveCredentials(next)
    }

    private fun disconnect(account: String) {
        if (page != Page.Accounts || account.isBlank() || group.isBlank()) return
        val affected = book.accountScopes(account, group)
        if (affected.isEmpty()) return
        val primary = vault.loadCredentials()
        val next = primaryForFleet(primary, account, null) {
            savedCars().filterNot { it.id in affected }.firstNotNullOfOrNull { other ->
                Vault(scoped(other)).loadCredentials()?.takeIf(book.access(other.id)::accepts)
            }
        }
        // Remove saved access before tearing down any UI, schedules or local profiles.
        try {
            vault.saveFleet(affected, null, next) { true }
        } catch (_: Exception) {
            accountMessage = "Could not remove the saved login. Try disconnecting again."
            return
        }
        for (id in affected) {
            logins.remove(id)
            parkedSessions.remove(id)?.first?.close()
            dashboards.remove(id)
            book.forgetScope(id)
        }
        val emailService = book.prefs.getString("emailService", "GENESIS")
        val hint = Service.entries.find { it.name == emailService }?.identity(vault.loadSavedEmail())
        if (hint != null && vehicleKey(hint, "account") == account) {
            vault.saveSavedEmail(null)
            book.prefs.edit().remove("emailService").apply()
        }
        accountMessage = null
        book.prefs.edit().remove("link$account").remove("alias$account").remove("mask$account").apply()
        accountsRevision++
        page = if (savedCars().isEmpty()) Page.Login else Page.Accounts
    }

    private fun login(
        input: SavedCredentials, saveEmail: Boolean, useBiometrics: Boolean, targetId: String? = null
    ) {
        work("Connecting your vehicle services…") {
            val reads = withContext(Dispatchers.IO) { reader(input, interactive = true) }
            val session = UsGarage(reads, input.identity)
            garage = session
            phone = reads
            val (creds, vehicles) = withContext(Dispatchers.IO) {
                reads.login(input) to session.vehicles()
            }
            if (!screenVisible) return@work if (hasSavedAccess() && Build.VERSION.SDK_INT >= 30) Page.BiometricLock else Page.Login
            if (vehicles.isEmpty()) {
                retireMissing(vehicles, creds.accountId)
                replaceRetiredPrimary(creds.accountId)
                return@work Page.Error("Vehicle no longer enrolled. Reconnect the account to refresh the garage.")
            }
            val prior = vault.loadCredentials()
            val savedVin = prior?.takeIf { it.accountId == creds.accountId }?.vinLast4.orEmpty()
            val account = creds.accountId
            group = linkingGroup ?: book.prefs.getString("link$account", null) ?: account
            linkingGroup = null
            book.prefs.edit().putString("link$account", group).apply()
            registerFleet(vehicles, creds, useBiometrics, session)
            if (creds.provider == Service.GENESIS && savedVin.length == 4 && !book.prefs.getBoolean("migrated", false)) {
                vehicles.singleOrNull { it.name.endsWith(savedVin) }?.let { owner ->
                    book.migrate(owner)
                }
            }
            book.prefs.edit().putString("emailService", creds.provider.name).apply()
            vault.saveSavedEmail(if (saveEmail || useBiometrics) creds.email else null)
            if (useBiometrics) {
                hasSavedCreds = true
                val nextPrefs = vault.loadPrefs()
                vault.savePrefs(nextPrefs)
                appPrefs = nextPrefs
            } else {
                hasSavedCreds = false
            }

            if (targetId != null && vehicles.none { it.id == targetId })
                return@work Page.Error("Vehicle no longer enrolled. The garage has been refreshed.")
            val visible = vehicles.filterNot { book.hidden(it.id) }
            val selectable = visible.filterNot { book.shelved(it.id) }
            val autoMatch = if (targetId != null) vehicles.single { it.id == targetId } else {
                book.startupVehicle(selectable, appPrefs.autoSelectVehicle)
            }

            if (autoMatch != null && (targetId != null || book.appearance(autoMatch.id).complete || book.prefs.getBoolean("skipSetup${autoMatch.id}", false))) {
                openVehicle(session, reads, autoMatch)
            } else {
                Page.Select(visible.ifEmpty { vehicles }, creds.takeIf { visible.isEmpty() && useBiometrics })
            }
        }
    }

    private suspend fun openVehicle(
        session: UsGarage, reads: PhoneReads, car: Vehicle, restoreLogin: SavedCredentials? = null
    ): Page {
        val report = withContext(Dispatchers.IO) { session.cachedStatus(car.id) }
            ?: return Page.Error("No report available.")
        val enrollment = withContext(Dispatchers.IO) { reads.capabilities() }
        val controls = enrollment.restrict(book.appearance(car.id).equipment)
        if (book.hidden(car.id)) {
            val creds = logins[car.id] ?: restoreLogin
            if (creds == null || creds.accountId != book.account(car.id) || creds.provider != book.service(car.id) ||
                enrollment.service != creds.provider || !session.isBoundTo(car.id))
                return Page.Error("Reconnect this vehicle’s account.")
            if (car.id !in logins) Vault(scoped(car)).saveCredentials(creds)
            book.register(car)
        }
        if (!book.access(car.id).active || !session.isBoundTo(car.id) || controls.service != book.service(car.id))
            return Page.Error("Vehicle account mismatch. Please reconnect.")
        activate(car, controls)
        val savedSession = store.loadClimateSession()?.takeIf { report.climateOn != false || it.extendedArmed }
        if (savedSession == null && report.climateOn == false) store.clearClimateSession()
        val tripBoost = store.loadTripBoost()

        publishVehicleSnapshot(car, report, savedSession)
        recordEfficiency(car, report, controls)
        val mergedOdo = report.odometerMiles ?: car.odometerMiles ?: book.odometer(car.id)
        subScreen = SubScreen.HOME
        return Page.Result(
            Dashboard(
                car = car.copy(name = book.name(car), odometerMiles = mergedOdo),
                history = dashboards[car.id]?.history.orEmpty(),
                report = report,
                controls = controls, enrollment = enrollment,
                profile = book.appearance(car.id),
                climate = store.loadManualClimate(controls),
                climateSession = savedSession,
                tripBoost = tripBoost
            )
        )
    }

    private fun select(car: Vehicle) {
        val selection = page as? Page.Select ?: return
        val selected = selection.vehicles.singleOrNull { it.id == car.id } ?: return
        val session = garage ?: return
        val reads = phone ?: return
        work("Reading vehicle…") { openVehicle(session, reads, selected, selection.restoreLogin) }
    }

    private data class ActiveSession(
        val session: UsGarage, val adapter: PhoneReads, val targetId: String, val initial: Report? = null
    )

    private suspend fun ensureAliveSession(car: Vehicle, live: Boolean = false): ActiveSession? {
        finishingCall?.join()
        finishingCall = null
        if (!book.access(car.id).active || book.prefs.getString("group${car.id}", null) != group ||
            carContext.carKey != car.id || currentDashboard()?.car?.id != car.id) return null
        val existingGarage = garage
        val existingPhone = phone
        if (existingGarage != null && existingPhone != null &&
            withContext(Dispatchers.IO) { existingPhone.alive() }
        ) {
            if (!existingGarage.isBoundTo(car.id)) throw Failure("Session does not match this vehicle.")
            return ActiveSession(existingGarage, existingPhone, car.id)
        }
        val creds = logins[car.id] ?: withContext(Dispatchers.IO) { Vault(scoped(car)).loadCredentials() } ?: return null
        if (!book.access(car.id).accepts(creds)) return null
        var candidate: UsGarage? = null
        try {
            val (renewed, updated) = withContext(Dispatchers.IO) {
                existingGarage?.close()
                val reads = reader(creds)
                val session = UsGarage(reads, creds.identity)
                candidate = session
                val updated = reads.login(creds)
                val target = session.vehicles().singleOrNull { it.id == car.id }
                val report = target?.let { session.status(it.id, live) }
                ActiveSession(session, reads, car.id, report) to updated
            }
            val vehicles = renewed.session.vehicles()
            if (renewed.initial == null || !renewed.session.isBoundTo(car.id)) {
                retireMissing(vehicles, creds.accountId)
                return null
            }
            if (updated != creds || vehicles.map { it.id }.toSet() != fleet.filter {
                    book.account(it.id) == creds.accountId
                }.map { it.id }.toSet()) {
                registerFleet(vehicles, updated, car.id !in logins, renewed.session)
            }
            // Publish only after dispatch back to the active UI job. Sign-out cancels this handoff.
            garage = renewed.session
            phone = renewed.adapter
            candidate = null
            return renewed
        } finally {
            candidate?.close()
        }
    }

    private fun refresh(d: Dashboard, live: Boolean) {
        if (currentDashboard() !== d || d.busy != null || prompt != null) return
        val id = epoch
        val label = if (live) "Syncing live…" else "Refreshing…"
        page = Page.Result(d.copy(busy = label, syncing = true, notice = null))
        job = scope.launch {
            try {
                val (session, adapter, targetId, initial) = ensureAliveSession(d.car, live) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                val latest = initial ?: withContext(Dispatchers.IO) { session.status(targetId, live) }
                if (epoch != id) return@launch
                if (latest == null) {
                    end(Page.Error("Report unavailable."))
                    return@launch
                }
                val updatedEnrollment = withContext(Dispatchers.IO) { adapter.capabilities() }
                if (epoch != id) return@launch
                val current = currentDashboard() ?: d
                val updatedSession = reconcileClimateSession(current.climateSession, latest)
                if (current.car.id != targetId || latest.vehicleId != targetId) throw Failure("Vehicle identity mismatch.")

                publishVehicleSnapshot(current.car, latest, updatedSession)
                recordEfficiency(current.car, latest, current.controls)
                val mergedOdo = latest.odometerMiles ?: current.car.odometerMiles ?: book.odometer(targetId)
                setDashboard(
                    id,
                    current.copy(
                        car = current.car.copy(id = targetId, odometerMiles = mergedOdo),
                        report = latest,
                        retrieved = Instant.now(),
                        lastSyncWasLive = live,
                        busy = null,
                        syncing = false,
                        notice = null,
                        climateSession = updatedSession,
                        fix = selectVehicleFix(current.fix, latest.vehicleFix(targetId), Instant.now())
                    ).applyServiceAccess(updatedEnrollment)
                )
            } catch (_: CancellationException) {
                return@launch
            } catch (e: Failure) {
                if (epoch != id) return@launch
                val adapter = phone
                val stillAlive = adapter != null && withContext(Dispatchers.IO) { adapter.alive() }
                if (stillAlive) {
                    val current = currentDashboard() ?: d
                    setDashboard(id, current.copy(busy = null, syncing = false, notice = e.reason))
                } else {
                    end(Page.Error(e.reason))
                }
            } catch (_: Exception) {
                if (epoch != id) return@launch
                val adapter = phone
                val stillAlive = adapter != null && withContext(Dispatchers.IO) { adapter.alive() }
                if (stillAlive) {
                    val current = currentDashboard() ?: d
                    setDashboard(id, current.copy(busy = null, syncing = false, notice = "Sync failed. Check your connection and try again."))
                } else {
                    end(Page.Error("Connection stopped."))
                }
            }
        }
    }

    private fun reconcileClimateSession(existing: ClimateSessionState?, report: Report): ClimateSessionState? {
        if (report.climateOn == false) {
            if (existing != null && !existing.extendedArmed) {
                store.clearClimateSession()
                return null
            }
            return existing
        }
        return existing ?: store.loadClimateSession()
    }

    private fun canSchedule(d: Dashboard): Boolean {
        if (currentDashboard()?.car?.id != d.car.id || carContext.carKey != d.car.id) return false
        val problem = when {
            !d.controls.permits(Remote.START) || book.conflict(d.car.id) -> "Climate is unavailable for this vehicle."
            !Vault(carContext).backgroundReady -> "Save this account securely to use timers and schedules."
            else -> return true
        }
        android.widget.Toast.makeText(this, problem, android.widget.Toast.LENGTH_LONG).show()
        return false
    }

    private fun runPreset(d: Dashboard, preset: ClimatePreset) {
        if (currentDashboard() !== d || d.car.id != carContext.carKey || !d.controls.permits(Remote.START) ||
            d.busy != null || prompt != null) return
        if (preset.delayMinutes > 0) {
            val activeTimer = timer?.takeIf { it.isActiveAt(Instant.now()) }
            if (activeTimer?.presetId == preset.id) {
                timer = null
                store.clearTimer()
                if (currentDashboard() === d) {
                    page = Page.Result(d.copy(notice = "${preset.name} timer cancelled."))
                }
                return
            }
            if (!hasSavedCreds) {
                if (currentDashboard() === d) {
                    page = Page.Result(d.copy(notice = "Delayed presets require a saved login."))
                }
                return
            }
            val next = CountdownTimer(
                targetEpochMs = System.currentTimeMillis() + preset.delayMinutes * 60_000L,
                durationMinutes = preset.delayMinutes,
                presetId = preset.id
            )
            timer = next
            store.saveTimer(next)
            if (currentDashboard() === d) {
                page = Page.Result(d.copy(notice = "${preset.name} armed · Starts in ${preset.delayMinutes}m"))
            }
            return
        }
        val safeClimate = preset.climate.sanitizeFor(d.controls)
        val updated = d.copy(climate = safeClimate, activePresetId = preset.id)
        if (currentDashboard() === d) {
            page = Page.Result(updated)
            confirm(updated, Remote.START)
        }
    }

    private fun extendClimate(d: Dashboard) {
        if (currentDashboard() !== d || d.car.id != carContext.carKey || !d.controls.permits(Remote.START)) return
        if (!hasSavedCreds) {
            page = Page.Result(d.copy(notice = "Extensions require a saved login."))
            return
        }
        if (currentDashboard() !== d || d.busy != null) return
        val existing = d.climateSession
        if (existing?.maxedOut == true) {
            page = Page.Result(d.copy(notice = "Remote climate limit reached. Start vehicle to reset."))
            return
        }
        val nowMs = System.currentTimeMillis()
        val anchorMs = existing?.confirmedAtMs ?: run {
            val obs = d.report.observed?.toEpochMilli()
            if (obs != null && abs(nowMs - obs) <= 10 * 60_000L) obs else nowMs
        }
        val armed = (existing ?: ClimateSessionState(
            confirmedAtMs = anchorMs,
            temperature = d.report.targetTempF ?: d.climate.temperature,
            defrost = d.climate.defrost,
            rearMirrorDefrost = d.climate.rearMirrorDefrost,
            steeringWheelHeat = d.climate.steeringWheelHeat,
            seats = d.climate.seats
        )).copy(extendedArmed = true)
        store.saveClimateSession(armed)
        val triggerAt = (armed.confirmedAtMs + 635_000L).coerceAtLeast(nowMs + 5_000L)
        PreWarmScheduler.scheduleExtension(carContext, triggerAt, isRetry = false)
        PreWarmNotifications.updateLiveClimate(carContext, armed)
        page = Page.Result(d.copy(climateSession = armed, notice = "Extended +10m armed."))
    }

    private suspend fun pollDelivery(
        adapter: PhoneReads,
        action: String,
        delaysMs: List<Long>,
        onPending: (attempt: Int, total: Int) -> Unit = { _, _ -> }
    ): String {
        var interruptedCount = 0
        val total = delaysMs.size
        for ((idx, waitMs) in delaysMs.withIndex()) {
            delay(waitMs)
            val state = withContext(Dispatchers.IO) { adapter.progress(action) }
            when (state) {
                "PENDING" -> {
                    interruptedCount = 0
                    onPending(idx + 1, total)
                }
                "INTERRUPTED" -> {
                    interruptedCount++
                    if (interruptedCount >= 3) return "UNKNOWN"
                    onPending(idx + 1, total)
                }
                else -> return state
            }
        }
        return "UNKNOWN"
    }

    private fun reportReflectsAction(action: Remote, report: Report): Boolean = when (action) {
        Remote.START -> report.climateOn == true
        Remote.STOP -> report.climateOn == false
        Remote.LOCK -> report.locked == true
        Remote.UNLOCK -> report.locked == false
        Remote.CHARGE_START -> report.charging == true
        Remote.CHARGE_STOP -> report.charging == false
        Remote.LIGHTS, Remote.HORN_LIGHTS -> true
    }

    private fun setChargeLimits(d: Dashboard, acLimit: Int, dcLimit: Int, boost: TripBoostState? = null) {
        if (!d.canEditTargets() || currentDashboard() !== d || d.busy != null || prompt != null) return
        val id = epoch
        page = Page.Result(d.copy(busy = "Saving charge limit…", notice = null))
        job = scope.launch {
            try {
                val (_, adapter, targetId) = ensureAliveSession(d.car) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                val outcome = withContext(Dispatchers.IO) { adapter.setChargeLimits(acLimit, dcLimit) }
                if (epoch != id) return@launch
                val cur = currentDashboard() ?: d
                when {
                    outcome.startsWith("REJECTED:") -> {
                        val diag = parseRejection("Charge limit", outcome.removePrefix("REJECTED:"))
                        setDashboard(id, afterRejection(cur, adapter).copy(busy = null, diagnostic = diag))
                        return@launch
                    }
                    outcome == "BLOCKED" -> {
                        setDashboard(id, cur.copy(busy = null, notice = "Charge limit unsupported on this vehicle."))
                        return@launch
                    }
                    outcome == "EXPIRED" || outcome == "HALTED" -> {
                        end(Page.Error("Session ended."))
                        return@launch
                    }
                }
                // 5 stepped polls (~46s total) — low API traffic while giving sleeping EVs time to confirm
                val delivery = if (outcome == "SUBMITTED") {
                    pollDelivery(adapter, "CHARGE_LIMIT", listOf(6_000L, 8_000L, 10_000L, 10_000L, 12_000L))
                } else "UNKNOWN"
                if (epoch != id) return@launch
                val current = currentDashboard() ?: return@launch
                when (delivery) {
                    "HALTED" -> end(Page.Error("Session interrupted. Check charge limits."))
                    "SUCCESS" -> {
                        boost?.let(store::saveTripBoost)
                        // Only the targets are fresh. Keep the timestamp of the vehicle report.
                        val report = current.report.copy(vehicleId = targetId, acChargeLimit = acLimit, dcChargeLimit = dcLimit)
                        publishVehicleSnapshot(current.car, report, current.climateSession)
                        setDashboard(id, current.copy(
                            car = current.car.copy(id = targetId), report = report, busy = null,
                            tripBoost = boost ?: current.tripBoost,
                            notice = "Limits saved · AC $acLimit% · DC $dcLimit%"
                        ))
                    }
                    "ERROR" -> setDashboard(id, current.copy(busy = null, diagnostic = failedRemote("Charge limit")))
                    else -> setDashboard(id, current.copy(busy = null,
                        notice = "Limits unconfirmed. $VERIFY"))
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Exception) {
                if (epoch == id) {
                    val cur = currentDashboard() ?: d
                    setDashboard(id, cur.copy(busy = null, notice = "Could not update charge limits."))
                }
            }
        }
    }

    private fun toggleTripBoost(d: Dashboard) {
        if (currentDashboard() !== d || d.car.id != carContext.carKey || !d.canEditTargets()) return
        if (!d.tripBoost.active && !hasSavedCreds) {
            page = Page.Result(d.copy(notice = "Trip Boost requires a saved login."))
            return
        }
        if (currentDashboard() !== d || d.busy != null) return
        val dc = d.report.dcChargeLimit ?: 90
        if (d.tripBoost.active) {
            val revertAc = d.tripBoost.revertAcLimit
            val cleared = TripBoostState(active = false)
            setChargeLimits(d, revertAc, dc, cleared)
        } else {
            val prevAc = (d.report.acChargeLimit ?: 80).coerceAtMost(90)
            val nextMorning = ZonedDateTime.now().plusDays(1).with(LocalTime.of(6, 0)).toInstant().toEpochMilli()
            val armed = TripBoostState(active = true, revertAcLimit = prevAc, revertDcLimit = dc, revertAtMs = nextMorning)
            setChargeLimits(d, 100, dc, armed)
        }
    }

    private fun navigateToFix(d: Dashboard, deadline: Long, confirmed: Boolean = false) {
        if (currentDashboard() !== d || !d.controls.location || !d.controls.supported ||
            !screenVisible || !securelyUnlocked() || subScreen != SubScreen.HEALTH ||
            SystemClock.elapsedRealtime() >= deadline) return
        val point = d.fix?.point ?: return
        if (!confirmed && needsRouteConfirmation(d.fix?.observed, Instant.now())) {
            routeReview = RouteReview(d, epoch, deadline)
        } else if (!openVehicleDirections(this, point.first, point.second, d.car.name)) {
            page = Page.Result(d.copy(notice = "No maps app installed."))
        }
    }

    private fun locateAndOpenMaps(d: Dashboard, deadline: Long, directions: Boolean, refresh: Boolean) {
        if (currentDashboard() !== d || d.locating || !d.controls.supported || !d.controls.location || !securelyUnlocked()) return
        if (subScreen != SubScreen.HEALTH || !screenVisible || !securelyUnlocked() || SystemClock.elapsedRealtime() >= deadline) return
        val existing = d.fix?.point
        if (!refresh && existing != null) {
            if (directions) {
                navigateToFix(d, deadline)
                return
            }
            if (!d.locationVisible) {
                page = Page.Result(d.copy(locationUntilMs = SystemClock.elapsedRealtime() + 60_000L, notice = "Compass unlocked. Tap again for Maps."))
                requestLocationPermissionIfNeeded()
                return
            }
            val opened = openRawLocationInMaps(this, existing.first, existing.second, d.car.name)
            if (!opened) {
                page = Page.Result(d.copy(notice = "No maps app installed."))
            }
            return
        }
        if (d.busy != null || prompt != null) return
        // One explicit request when a refresh is requested or cached coordinates are missing.
        val id = epoch
        page = Page.Result(d.copy(locating = true, busy = "Locating vehicle…", notice = null))
        job = scope.launch {
            try {
                val (_, adapter) = ensureAliveSession(d.car) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                if (!screenVisible || !securelyUnlocked() || subScreen != SubScreen.HEALTH || epoch != id ||
                    SystemClock.elapsedRealtime() >= deadline) {
                    setDashboard(id, d.copy(notice = "Location authorization expired."))
                    return@launch
                }
                val raw = withContext(Dispatchers.IO) { adapter.locate(true) }
                if (epoch != id) return@launch
                val obj = JSONObject(raw)
                val status = obj.optString("status", "UNAVAILABLE")
                if (status == "HALTED" || status == "EXPIRED") {
                    end(Page.Error(obj.optString("message", "Session stopped.")))
                    return@launch
                }
                val updated = withContext(Dispatchers.IO) { adapter.capabilities() }
                if (epoch != id || currentDashboard()?.car?.id != d.car.id) return@launch
                val active = d.applyServiceAccess(updated)
                if (!active.controls.location || !active.controls.supported) {
                    setDashboard(id, active.copy(notice = "Vehicle location is unavailable for this enrollment."))
                    return@launch
                }
                when (status) {
                    "OK" -> {
                        val lat = obj.getDouble("lat")
                        val lon = obj.getDouble("lon")
                        require(validFix(lat, lon))
                        val current = currentDashboard() ?: return@launch
                        if (epoch != id || current.car.id != d.car.id) return@launch
                        if (subScreen != SubScreen.HEALTH || !screenVisible || !securelyUnlocked() || SystemClock.elapsedRealtime() >= deadline) {
                            setDashboard(id, current.copy(busy = null, locating = false))
                            return@launch
                        }
                        val requested = VehicleFix(lat to lon,
                            runCatching { Instant.parse(obj.optString("observed")) }.getOrNull(),
                            obj.optDouble("hdop").takeIf { it.isFinite() && it > 0 }, requested = true)
                        val selected = selectVehicleFix(active.fix, requested, Instant.now())
                        val located = active.copy(busy = null, locating = false, fix = selected,
                            locationUntilMs = if (directions) 0L else SystemClock.elapsedRealtime() + 60_000L,
                            notice = when {
                                directions -> null
                                selected !== requested -> "The service returned an older position. Showing the newer fix."
                                else -> "Compass unlocked. Tap again for Maps."
                            })
                        setDashboard(id, located)
                        if (directions) {
                            navigateToFix(located, deadline)
                            return@launch
                        }
                        requestLocationPermissionIfNeeded()
                    }
                    "REJECTED" -> setDashboard(id, active.copy(busy = null, locating = false, notice = null,
                        diagnostic = parseRejection("Vehicle location", raw)))
                    else -> {
                        val msg = obj.optString("plain").ifBlank { obj.optString("message", "Vehicle GPS unavailable.") }
                        setDashboard(id, active.copy(busy = null, locating = false, notice = msg))
                    }
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Exception) {
                if (epoch == id) setDashboard(id, d.copy(busy = null, locating = false, notice = "Could not locate vehicle."))
            }
        }
    }

    private fun clearSensitiveView() {
        val d = currentDashboard() ?: return
        if (d.locating || d.svm.busyLabel != null) cancelActiveWork()
        val current = currentDashboard() ?: return
        if (current.locationUntilMs != 0L || current.svm != SvmUiState()) {
            page = Page.Result(current.copy(locationUntilMs = 0L, svm = SvmUiState()))
        }
    }

    private fun cameraAuthorized(id: Int, carId: String, deadline: Long): Boolean {
        val current = currentDashboard() ?: return false
        if (epoch != id || current.car.id != carId) return false
        if (screenVisible && securelyUnlocked() && subScreen == SubScreen.SURROUND_VIEW &&
            current.controls.camera && SystemClock.elapsedRealtime() < deadline) return true
        setDashboard(id, current.copy(busy = null, svm = SvmUiState(lastStatus = "Authorization expired. Tap Read Cached.")))
        return false
    }

    private suspend fun afterRejection(d: Dashboard, adapter: PhoneReads): Dashboard =
        d.applyServiceAccess(withContext(Dispatchers.IO) { adapter.capabilities() })

    private fun readSvmCached(d: Dashboard, deadline: Long) {
        if (currentDashboard() !== d || d.busy != null || d.svm.busyLabel != null || !d.controls.camera) return
        val id = epoch
        page = Page.Result(
            d.copy(
                busy = "Reading Surround View…",
                svm = d.svm.copy(busyLabel = "Reading cached Surround View…", diagnostic = null, lastStatus = "Checking saved images")
            )
        )
        job = scope.launch {
            try {
                val (_, adapter) = ensureAliveSession(d.car) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                if (!cameraAuthorized(id, d.car.id, deadline)) return@launch
                val raw = withContext(Dispatchers.IO) { adapter.svmDetails(true) }
                if (epoch != id) return@launch
                val outcome = parseSvmDetailsJson(raw, "Cached")
                if (!cameraAuthorized(id, d.car.id, deadline)) return@launch
                val cur = currentDashboard() ?: d
                when (outcome) {
                    is SvmParseOutcome.Timestamp -> error("Cached reads must decode the image")
                    is SvmParseOutcome.Ready -> setDashboard(
                        id,
                        cur.copy(
                            busy = null,
                            svm = cur.svm.copy(
                                snapshot = outcome.snapshot,
                                busyLabel = null,
                                lastStatus = "OK · Cached image received",
                                diagnostic = null
                            )
                        )
                    )
                    is SvmParseOutcome.Empty -> setDashboard(
                        id,
                        cur.copy(busy = null, svm = cur.svm.copy(busyLabel = null, lastStatus = outcome.message, diagnostic = null))
                    )
                    is SvmParseOutcome.Rejected -> setDashboard(
                        id,
                        afterRejection(cur, adapter).copy(busy = null, svm = SvmUiState(lastStatus = "Rejected", diagnostic = outcome.diagnostic))
                    )
                    is SvmParseOutcome.Halted -> end(Page.Error(outcome.reason))
                    is SvmParseOutcome.Unavailable -> setDashboard(
                        id,
                        cur.copy(busy = null, svm = cur.svm.copy(busyLabel = null, lastStatus = outcome.message, diagnostic = null))
                    )
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Exception) {
                if (epoch == id) {
                    val cur = currentDashboard() ?: d
                    setDashboard(id, cur.copy(busy = null, svm = cur.svm.copy(busyLabel = null, lastStatus = "Could not read Surround View.")))
                }
            }
        }
    }

    private fun captureSvmSnapshot(d: Dashboard, deadline: Long) {
        if (currentDashboard() !== d || d.busy != null || d.svm.busyLabel != null || !d.controls.camera) return
        val id = epoch
        val startMs = SystemClock.elapsedRealtime()
        page = Page.Result(
            d.copy(
                busy = "Capturing 360°…",
                svm = d.svm.copy(busyLabel = "Reading baseline timestamp…", diagnostic = null, lastStatus = "Preparing capture")
            )
        )
        job = scope.launch {
            try {
                val (_, adapter) = ensureAliveSession(d.car) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                if (!cameraAuthorized(id, d.car.id, deadline)) return@launch

                // 1. Read baseline timestamp silently (do not flash stale cached image on entry)
                val baseRaw = withContext(Dispatchers.IO) { adapter.svmDetails(true) }
                if (epoch != id) return@launch
                val baseOutcome = parseSvmDetailsJson(baseRaw, "Cached") { false }
                if (baseOutcome is SvmParseOutcome.Halted) {
                    end(Page.Error(baseOutcome.reason))
                    return@launch
                }
                if (!cameraAuthorized(id, d.car.id, deadline)) return@launch
                if (baseOutcome !is SvmParseOutcome.Timestamp && baseOutcome !is SvmParseOutcome.Empty) {
                    val cur = currentDashboard() ?: return@launch
                    setDashboard(id, afterRejection(cur, adapter).copy(busy = null, svm = SvmUiState(
                        lastStatus = "Could not check the camera roll. Capture was not sent.",
                        diagnostic = (baseOutcome as? SvmParseOutcome.Rejected)?.diagnostic)))
                    return@launch
                }
                val baselineTime = (baseOutcome as? SvmParseOutcome.Timestamp)?.raw
                val curBeforeTrigger = currentDashboard() ?: d
                setDashboard(id, curBeforeTrigger.copy(svm = curBeforeTrigger.svm.copy(busyLabel = "Waking vehicle cameras…")))

                val requestedAt = Instant.now()
                val capRaw = withContext(Dispatchers.IO) { adapter.svmCapture(true) }
                if (epoch != id) return@launch
                val capObj = JSONObject(capRaw)
                when (capObj.optString("status", "UNAVAILABLE")) {
                    "SUBMITTED" -> {
                        val tid = capObj.optString("tid", "")
                        var cur = currentDashboard() ?: d
                        setDashboard(
                            id,
                            cur.copy(
                                svm = cur.svm.copy(
                                    busyLabel = "Waiting for vehicle cameras (15s)…",
                                    lastStatus = if (tid.isNotBlank()) "Submitted (tid $tid)" else "Submitted"
                                )
                            )
                        )
                        // Poll only within this authorization. Never repeat the capture request.
                        delay(15_000L)
                        var received = false
                        for (attempt in 1..3) {
                            if (epoch != id) return@launch
                            cur = currentDashboard() ?: d
                            if (!cameraAuthorized(id, d.car.id, deadline)) return@launch
                            setDashboard(
                                id,
                                cur.copy(svm = cur.svm.copy(busyLabel = "Checking for fresh 360° image ($attempt/3)…"))
                            )
                            val pollRaw = withContext(Dispatchers.IO) { adapter.svmDetails(true) }
                            if (epoch != id) return@launch
                            val elapsedSec = ((SystemClock.elapsedRealtime() - startMs) / 1000L).toInt()
                            val pollOutcome = parseSvmDetailsJson(pollRaw, "Fresh · ${elapsedSec}s") {
                                isNewCapture(baselineTime, it, requestedAt)
                            }
                            if (!cameraAuthorized(id, d.car.id, deadline)) return@launch
                            when (pollOutcome) {
                                is SvmParseOutcome.Ready -> {
                                    val latestCur = currentDashboard() ?: d
                                    setDashboard(
                                        id,
                                        latestCur.copy(
                                            busy = null,
                                            svm = latestCur.svm.copy(
                                                snapshot = pollOutcome.snapshot,
                                                busyLabel = null,
                                                lastStatus = "Fresh capture received in ${elapsedSec}s",
                                                diagnostic = null
                                            )
                                        )
                                    )
                                    received = true
                                    break
                                }
                                is SvmParseOutcome.Halted -> {
                                    end(Page.Error(pollOutcome.reason))
                                    return@launch
                                }
                                is SvmParseOutcome.Rejected -> {
                                    val latestCur = currentDashboard() ?: d
                                    setDashboard(
                                        id,
                                        afterRejection(latestCur, adapter).copy(
                                            busy = null,
                                            svm = SvmUiState(busyLabel = null, lastStatus = "Poll rejected", diagnostic = pollOutcome.diagnostic)
                                        )
                                    )
                                    return@launch
                                }
                                else -> Unit
                            }
                            if (attempt < 3) delay(15_000L)
                        }
                        if (!received && epoch == id) {
                            val latestCur = currentDashboard() ?: d
                            setDashboard(
                                id,
                                latestCur.copy(
                                    busy = null,
                                    svm = latestCur.svm.copy(
                                        busyLabel = null,
                                        lastStatus = "New image unconfirmed. Tap Read Cached to check again."
                                    )
                                )
                            )
                        }
                    }
                    "PENDING_PREVIOUS", "REJECTED" -> {
                        val http = capObj.optInt("http", 0)
                        val code = capObj.optString("code", "ERR")
                        val sub = capObj.optString("subCode", "")
                        val msg = capObj.optString("message", "Rejected")
                        val plain = capObj.optString("plain", "The service rejected Surround View capture.")
                        val header = buildString {
                            append("SVM Capture · HTTP $http · Code $code")
                            if (sub.isNotBlank()) append(" ($sub)")
                        }
                        val latestCur = currentDashboard() ?: d
                        setDashboard(
                            id,
                            afterRejection(latestCur, adapter).copy(
                                busy = null,
                                svm = SvmUiState(
                                    busyLabel = null,
                                    lastStatus = if (sub == "HT_533") "Previous capture still pending (HT_533)" else "Capture rejected",
                                    diagnostic = DiagnosticMessage(header, msg, plain, isError = true, checkSupport = reviewRemoteSupport(http, code, sub))
                                )
                            )
                        )
                    }
                    "HALTED", "EXPIRED" -> end(Page.Error(capObj.optString("message", "Session stopped.")))
                    else -> {
                        val latestCur = currentDashboard() ?: d
                        setDashboard(
                            id,
                            latestCur.copy(
                                busy = null,
                                svm = latestCur.svm.copy(busyLabel = null, lastStatus = capObj.optString("message", "Surround View unavailable."))
                            )
                        )
                    }
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Exception) {
                if (epoch == id) {
                    val latestCur = currentDashboard() ?: d
                    setDashboard(id, latestCur.copy(busy = null, svm = latestCur.svm.copy(busyLabel = null, lastStatus = "Surround View capture failed.")))
                }
            }
        }
    }

    private fun confirm(d: Dashboard, action: Remote) {
        val now = Instant.now()
        if (currentDashboard() !== d || d.busy != null || prompt != null || action in d.blocked(now)) return
        if (action != Remote.UNLOCK) return send(d, action)
        authorize(d, "Unlock", biometricOnly = true) { send(d, action, it) }
    }

    private fun authorize(d: Dashboard, title: String, biometricOnly: Boolean = false, approved: (Long) -> Unit) {
        if (currentDashboard() !== d || d.busy != null || prompt != null || !screenVisible) return
        val unavailable = when (title) {
            "Vehicle location" -> !d.controls.location
            "Surround View", "Capture Surround View" -> !d.controls.camera
            else -> false
        }
        if (unavailable) {
            page = Page.Result(d.copy(notice = "$title is marked absent in this vehicle profile."))
            return
        }
        if (Build.VERSION.SDK_INT < 30) {
            page = Page.Result(d.copy(notice = "Device authentication requires Android 11 or later."))
            return
        }
        if (biometricOnly && (!securelyUnlocked() || !strongBiometricAvailable())) {
            page = Page.Result(d.copy(notice = "Unlock requires an unlocked phone and an enrolled strong biometric."))
            return
        }
        val signal = CancellationSignal()
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        prompt = signal
        val expiry = scope.launch {
            delay(60_000)
            if (prompt === signal) {
                prompt = null
                signal.cancel()
                if (currentDashboard() === d) page = Page.Result(d.copy(notice = "$title timed out."))
            }
        }
        fun finishAuth(success: Boolean) {
            if (prompt !== signal) return
            expiry.cancel()
            prompt = null
            if (currentDashboard() !== d) return
            if (success && screenVisible && SystemClock.elapsedRealtime() < deadline &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                approved(deadline)
            } else if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                page = Page.Result(d.copy(notice = "$title cancelled."))
            }
        }
        try {
            val builder = BiometricPrompt.Builder(this).setTitle(title).setSubtitle(book.commandLabel(d.car.id) ?: d.car.name)
                .setConfirmationRequired(true)
            if (biometricOnly) {
                builder.requireStrongBiometric(this) { finishAuth(false) }
            } else {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            }
            builder.build()
                .authenticate(signal, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) =
                        finishAuth(!biometricOnly || OwnerAccess.acceptsBiometric(
                            securelyUnlocked(),
                            result.authenticationType == BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC,
                            SystemClock.elapsedRealtime(), deadline))
                    override fun onAuthenticationError(code: Int, message: CharSequence) = finishAuth(false)
                })
        } catch (_: RuntimeException) {
            finishAuth(false)
        }
    }

    private fun parseRejection(prefix: String, jsonText: String): DiagnosticMessage {
        return try {
            val o = JSONObject(jsonText)
            val http = o.optInt("http", 0)
            val code = o.optString("code", "ERR")
            val sub = o.optString("subCode", "")
            val msg = o.optString("message", "Rejected")
            val plain = when (http) {
                429 -> "Too many requests. Wait a few minutes before trying again."
                502, 503, 504 -> "Vehicle service unavailable. Check status again in a few minutes."
                else -> o.optString("plain", "The vehicle service declined this request.")
            }
            val header = buildString {
                append("$prefix · HTTP $http · Code $code")
                if (sub.isNotBlank()) append(" ($sub)")
            }
            DiagnosticMessage(header, msg, plain, isError = true, checkSupport = reviewRemoteSupport(http, code, sub))
        } catch (_: Exception) {
            DiagnosticMessage("$prefix · Rejected", "", "Vehicle service rejected this request. Your session is still active.", isError = true)
        }
    }

    private fun send(d: Dashboard, action: Remote, deadline: Long? = null) {
        val authenticated = deadline != null && SystemClock.elapsedRealtime() < deadline
        val now = Instant.now()
        if (!d.controls.permits(action) || currentDashboard() !== d || d.busy != null || action in d.blocked(now) ||
            (action == Remote.UNLOCK && !authenticated)) return
        val id = epoch
        val started = Instant.now()
        val presetName = presets.firstOrNull { it.id == d.activePresetId && it.climate.sanitizeFor(d.controls) == d.climate }?.name
        val safeClimate = d.climate.sanitizeFor(d.controls)
        if (action == Remote.START && safeClimate.extended && !hasSavedCreds) {
            page = Page.Result(d.copy(notice = "Choose 10 minutes. Extensions require a saved login."))
            return
        }
        val pendingCopy = when (action) {
            Remote.START -> "Starting climate…"
            Remote.STOP -> "Stopping climate…"
            Remote.LOCK -> "Locking…"
            Remote.UNLOCK -> "Unlocking…"
            Remote.CHARGE_START -> "Starting charge…"
            Remote.CHARGE_STOP -> "Stopping charge…"
            Remote.LIGHTS -> "Flashing lights…"
            Remote.HORN_LIGHTS -> "Triggering horn & lights…"
        }
        page = Page.Result(d.copy(climate = safeClimate, busy = pendingCopy, pendingAction = action, notice = null, diagnostic = null, commandStarted = started, completedAt = null, confirmation = null))

        job = scope.launch {
            try {
                val (session, adapter, targetId) = ensureAliveSession(d.car) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                if (action == Remote.UNLOCK &&
                    (!screenVisible || !securelyUnlocked() || epoch != id || deadline == null || SystemClock.elapsedRealtime() >= deadline)) {
                    setDashboard(id, d.copy(notice = "Unlock authorization expired."))
                    return@launch
                }
                val outcome = withContext(Dispatchers.IO) {
                    adapter.send(action, safeClimate, authenticated)
                }
                if (epoch != id) return@launch
                when {
                    outcome.startsWith("REJECTED:") -> {
                        val diag = parseRejection(action.title, outcome.removePrefix("REJECTED:")).forRequest(action, safeClimate)
                        setDashboard(id, afterRejection(d, adapter).copy(busy = null, pendingAction = null, diagnostic = diag))
                        return@launch
                    }
                    outcome == "BLOCKED" -> {
                        setDashboard(id, d.copy(busy = null, pendingAction = null, notice = "Blocked by vehicle capabilities."))
                        return@launch
                    }
                    outcome == "EXPIRED" -> {
                        end(Page.Error("Session expired."))
                        return@launch
                    }
                    outcome == "HALTED" -> {
                        end(Page.Error("Service error. Check vehicle directly."))
                        return@launch
                    }
                    outcome == "UNKNOWN" -> {
                        val req = Request(action, safeClimate, d.report.copy(vehicleId = targetId), started, false, Delivery.UNKNOWN)
                        setDashboard(id, d.copy(busy = null, pendingAction = null, history = listOf(req) + d.history, notice = "Outcome unknown. $VERIFY"))
                        return@launch
                    }
                }

                val initialReq = Request(action, safeClimate, d.report.copy(vehicleId = targetId), started, true, Delivery.PENDING)
                var working = d.copy(
                    car = d.car.copy(id = targetId),
                    climate = safeClimate,
                    busy = "Confirming…",
                    pendingAction = action,
                    commandStarted = started,
                    completedAt = null,
                    confirmation = null,
                    diagnostic = null,
                    notice = null,
                    history = listOf(initialReq) + d.history
                )
                setDashboard(id, working)

                // 6 stepped polls (~70s total) — same request count as before, stretched for waking EVs
                val pollSchedule = listOf(8_000L, 8_000L, 10_000L, 12_000L, 15_000L, 17_000L)
                val delivery = pollDelivery(adapter, action.name, pollSchedule) { attempt, total ->
                    working = working.copy(busy = "Confirming… ($attempt/$total)")
                    setDashboard(id, working)
                }
                if (epoch != id) return@launch
                val finalDelivery = when (delivery) {
                    "SUCCESS" -> Delivery.SUCCESS
                    "ERROR" -> Delivery.ERROR
                    "HALTED" -> { end(Page.Error("Session interrupted.")); return@launch }
                    else -> Delivery.UNKNOWN
                }

                val updatedHistory = working.history.mapIndexed { idx, item ->
                    if (idx == 0) item.copy(delivery = finalDelivery) else item
                }
                working = working.copy(history = updatedHistory)

                if (finalDelivery == Delivery.ERROR) {
                    setDashboard(id, working.copy(busy = null, pendingAction = null, diagnostic = failedRemote(action.title).forRequest(action, safeClimate)))
                    return@launch
                }

                if (finalDelivery == Delivery.SUCCESS) {
                    if (action == Remote.LIGHTS || action == Remote.HORN_LIGHTS) {
                        val doneMsg = if (action == Remote.LIGHTS) "Exterior lights flashed." else "Horn & lights triggered."
                        setDashboard(id, working.copy(busy = null, pendingAction = null, confirmation = doneMsg))
                        return@launch
                    }
                    val confirmedAt = System.currentTimeMillis()
                    working = working.copy(
                        busy = "Updating status…",
                        confirmation = when (action) {
                            Remote.LOCK -> "Lock delivered · Checking status…"
                            Remote.UNLOCK -> "Unlock delivered · Checking status…"
                            else -> null
                        }
                    )
                    setDashboard(id, working)
                    // Wait briefly for Genesis cloud cache to absorb the confirmed state (0 extra vehicle wakes)
                    delay(2_000L)
                    if (epoch != id) return@launch
                    val cachedAfter = try {
                        withContext(Dispatchers.IO) { session.status(targetId, false) }
                    } catch (_: CancellationException) {
                        return@launch
                    } catch (_: Exception) {
                        null
                    }
                    if (epoch != id) return@launch
                    val usedLiveSync: Boolean
                    val fresh = if (cachedAfter != null && reportReflectsAction(action, cachedAfter)) {
                        usedLiveSync = false
                        cachedAfter
                    } else {
                        working = working.copy(busy = "Syncing live…")
                        setDashboard(id, working)
                        val liveAfter = try {
                            withContext(Dispatchers.IO) { session.status(targetId, true) }
                        } catch (_: CancellationException) {
                            return@launch
                        } catch (_: Exception) {
                            null
                        }
                        usedLiveSync = liveAfter != null
                        liveAfter ?: cachedAfter
                    }
                    if (epoch != id) return@launch
                    val stillAlive = withContext(Dispatchers.IO) { adapter.alive() }
                    if (!stillAlive && fresh == null) { end(Page.Error("Session ended.")); return@launch }

                    val nextReport = fresh ?: working.report
                    if (working.car.id != targetId || nextReport.vehicleId != targetId) throw Failure("Vehicle identity mismatch.")
                    val enrollment = if (fresh != null && stillAlive) withContext(Dispatchers.IO) {
                        adapter.capabilities()
                    } else working.enrollment
                    if (epoch != id) return@launch
                    val nextClimateSession = when (action) {
                        Remote.START -> {
                            val anchor = confirmedAt
                            val s = ClimateSessionState(
                                confirmedAtMs = anchor,
                                temperature = safeClimate.temperature,
                                defrost = safeClimate.defrost,
                                rearMirrorDefrost = safeClimate.rearMirrorDefrost,
                                steeringWheelHeat = safeClimate.steeringWheelHeat,
                                seats = safeClimate.seats,
                                extendedArmed = safeClimate.extended
                            )
                            store.saveClimateSession(s)
                            if (safeClimate.extended) {
                                PreWarmScheduler.scheduleExtension(carContext, anchor + 635_000L, isRetry = false)
                            }
                            s
                        }
                        Remote.STOP -> {
                            store.clearClimateSession()
                            null
                        }
                        else -> reconcileClimateSession(working.climateSession, nextReport)
                    }

                    if (action == Remote.UNLOCK) {
                        PreWarmScheduler.scheduleRemoteUnlockCheck(carContext, appPrefs)
                    } else if (action == Remote.LOCK) {
                        PreWarmScheduler.cancelDoorCheck(carContext)
                        PreWarmNotifications.dismiss(carContext, PreWarmNotifications.ID_WALKAWAY)
                    }

                    publishVehicleSnapshot(working.car, nextReport, nextClimateSession)
                    if (fresh != null) recordEfficiency(working.car, nextReport, working.controls)
                    val mergedOdo = nextReport.odometerMiles ?: working.car.odometerMiles ?: book.odometer(targetId)
                    val unverifiedDoor = working.doorDelivery != null &&
                        (fresh == null || !reportReflectsAction(action, fresh))
                    setDashboard(
                        id,
                        working.copy(
                            car = working.car.copy(odometerMiles = mergedOdo),
                            report = nextReport,
                            retrieved = if (fresh != null) Instant.now() else working.retrieved,
                            lastSyncWasLive = usedLiveSync || working.lastSyncWasLive,
                            busy = null,
                            pendingAction = null,
                            confirmation = if (unverifiedDoor) null else action.confirmation(presetName),
                            notice = if (unverifiedDoor) "Door status unconfirmed. $VERIFY" else null,
                            climateSession = nextClimateSession,
                            fix = selectVehicleFix(working.fix, fresh?.vehicleFix(targetId), Instant.now())
                        ).applyServiceAccess(enrollment)
                    )
                    return@launch
                }

                setDashboard(id, working.copy(busy = null, pendingAction = null, notice = "${action.title} unconfirmed. $VERIFY"))
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Exception) {
                if (epoch == id) setDashboard(id, d.copy(busy = null, pendingAction = null, notice = "Command unconfirmed. $VERIFY"))
            }
        }
    }

    @Composable
    private fun Screen() {
        val state = page
        verification?.let { VerificationDialog(it) }
        routeReview?.let { review ->
            val dashboard = review.dashboard
            fun valid() = routeReview === review && currentDashboard() === dashboard &&
                review.session == epoch && subScreen == SubScreen.HEALTH &&
                screenVisible && SystemClock.elapsedRealtime() < review.deadline
            LaunchedEffect(review, state, subScreen) {
                if (valid()) delay((review.deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                if (routeReview === review) routeReview = null
            }
            if (valid()) AlertDialog(
                onDismissRequest = { routeReview = null },
                title = { Text("Use last known position?") },
                text = { Text(locationAgeLabel(dashboard.fix?.observed, Instant.now()) +
                    "\n${dashboard.car.name} may have moved since this position was recorded.") },
                confirmButton = {
                    TextButton(onClick = {
                        if (valid()) {
                            routeReview = null
                            locateAndOpenMaps(dashboard, review.deadline, directions = true, refresh = true)
                        }
                    }) { Text("Refresh GPS") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        if (valid()) {
                            routeReview = null
                            navigateToFix(dashboard, review.deadline, confirmed = true)
                        }
                    }) { Text("Use last known") }
                }
            )
        }
        BackHandler(enabled = state is Page.Connect) {
            page = if (linkingGroup != null) Page.Accounts else Page.Login
        }
        var confirmSignOut by remember { mutableStateOf(false) }
        if (confirmSignOut) {
            AlertDialog(
                onDismissRequest = { confirmSignOut = false },
                containerColor = Color(0xFF131519),
                titleContentColor = Platinum,
                textContentColor = Silver,
                shape = PanelRadius,
                title = { Text("Sign out of all vehicles?", fontWeight = FontWeight.Medium) },
                text = {
                    Text("This removes saved logins, local vehicles, schedules and presets. Pending charge limit resets will stop. Check charge limits directly before continuing.")
                },
                confirmButton = {
                    TextButton(
                        onClick = { confirmSignOut = false; signOut() },
                        colors = ButtonDefaults.textButtonColors(contentColor = appearance.accent)
                    ) { Text("Sign out", fontWeight = FontWeight.SemiBold) }
                },
                dismissButton = {
                    TextButton(
                        onClick = { confirmSignOut = false },
                        colors = ButtonDefaults.textButtonColors(contentColor = Titanium)
                    ) { Text("Cancel") }
                }
            )
        }
        BackHandler(enabled = state is Page.Result && subScreen != SubScreen.HOME) {
            if (state is Page.Result) {
                when {
                    subScreen == SubScreen.EDIT_PRESET -> subScreen = SubScreen.PRESETS
                    subScreen == SubScreen.EDIT_SCHEDULE -> subScreen = SubScreen.SCHEDULES
                    subScreen == SubScreen.SURROUND_VIEW -> {
                        clearSensitiveView()
                        subScreen = SubScreen.HEALTH
                    }
                    subScreen == SubScreen.EFFICIENCY -> subScreen = state.dashboard.controls.efficiencyParent()
                    subScreen == SubScreen.NOTIFICATIONS || subScreen == SubScreen.APPEARANCE || subScreen == SubScreen.HOME_CONTROLS || subScreen == SubScreen.ACTIVITY || subScreen == SubScreen.TELEMETRY || subScreen == SubScreen.ABOUT || subScreen == SubScreen.UNITS -> subScreen = SubScreen.SETTINGS
                    subScreen != SubScreen.HOME -> {
                        if (subScreen == SubScreen.HEALTH) clearSensitiveView()
                        subScreen = SubScreen.HOME
                    }
                }
            }
        }

        Box(Modifier.fillMaxSize().appBackdrop(appearance)) {
            when (state) {
                Page.Preparing -> CenterMessage("Preparing…", showProgress = true)
                Page.Incompatible -> CenterMessage("Client unavailable.", showProgress = false)
                Page.BiometricLock -> BiometricLockScreen(
                    onUnlock = ::promptBiometricSignIn,
                    onUsePassword = { confirmSignOut = true }
                )
                Page.Login, Page.Accounts -> AccountHub(
                    cars = remember(state, accountsRevision) { if (state == Page.Accounts) savedCars() else emptyList() },
                    book = book, message = accountMessage, open = ::openSaved,
                    connect = { service, account ->
                        linkingGroup = group.takeIf { state == Page.Accounts }
                        page = Page.Connect(service, account)
                    },
                    disconnect = ::disconnect,
                    lock = { end() }
                )
                is Page.Connect -> LoginScreen(
                    service = state.service,
                    initialEmail = if (state.account == null) {
                        if (book.prefs.getString("emailService", "GENESIS") == state.service.name) vault.loadSavedEmail() else ""
                    } else savedCars()
                        .firstOrNull { book.account(it.id) == state.account }?.let {
                            (logins[it.id] ?: Vault(scoped(it)).loadCredentials())?.email
                        }.orEmpty(),
                    initiallySaved = state.account != null && savedCars().any {
                        book.account(it.id) == state.account && Vault(scoped(it)).hasCredentials()
                    },
                    canBiometric = Build.VERSION.SDK_INT >= 30 &&
                        getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure,
                    onSubmit = { email, password, pin, save, biometric ->
                        val creds = SavedCredentials(email, password, pin, provider = state.service)
                        if (state.account != null && state.account != creds.accountId) {
                            returnToAccounts()
                            accountMessage = "Reconnect using the same account."
                        } else login(creds, save, biometric)
                    }
                )
                is Page.Pending -> CenterMessage(state.label, showProgress = true, onCancel = { end() })
                is Page.Select -> VehicleSelectScreen(
                    vehicles = state.vehicles, book = book,
                    onSelect = ::select,
                    onSignOut = { confirmSignOut = true }
                )
                is Page.Result -> key(state.dashboard.car.id) { VehicleApp(
                    fleet = fleet,
                    onSwitch = { switchVehicle(it) },
                    onReload = { switchVehicle(fleet.single { it.id == state.dashboard.car.id }, true) },
                    onConnect = ::returnToAccounts,
                    onGarageChange = ::updateGarage,
                    d = state.dashboard,
                    visible = screenVisible,
                    presets = presets,
                    homePresetSlots = homePresetSlots,
                    schedules = schedules,
                    timer = timer,
                    prefs = appPrefs,
                    appearance = appearance,
                    onUpdateAppearance = { next ->
                        appearance = next
                        appearanceStore.save(next)
                    },
                    efficiencySamples = efficiencySamples,
                    efficiencyOverrides = efficiencyOverrides,
                    efficiencyCapacity = efficiencyCapacity,
                    onUpdateEfficiencyCapacity = { nextCap ->
                        efficiencyCapacity = EfficiencyStore(carContext).saveCapacity(nextCap, state.dashboard.controls.ev)
                    },
                    onEditEfficiencyLeg = { ts, miles, pct ->
                        efficiencyOverrides = EfficiencyStore(carContext).saveOverride(
                            LegOverride(timestampMs = ts, deleted = false, deltaMiles = miles, deltaPct = pct)
                        )
                    },
                    onDeleteEfficiencyLeg = { ts ->
                        efficiencyOverrides = EfficiencyStore(carContext).saveOverride(
                            LegOverride(timestampMs = ts, deleted = true)
                        )
                    },
                    onClearEfficiencyHistory = {
                        EfficiencyStore(carContext).clearSamples()
                        efficiencySamples = emptyList()
                        efficiencyOverrides = emptyMap()
                    },
                    hasSavedCreds = hasSavedCreds,
                    locationPermTick = locationPermTick,
                    subScreen = subScreen,
                    onNavigate = navigate@{
                        val current = currentDashboard() ?: return@navigate
                        if (it == SubScreen.SCHEDULES || it == SubScreen.EDIT_SCHEDULE) {
                            hasSavedCreds = Vault(scoped(current.car)).hasCredentials()
                            if (!hasSavedCreds) {
                                val canSave = Build.VERSION.SDK_INT >= 30 &&
                                    getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
                                val message = when {
                                    canSave -> "To use schedules, sign in again with “Use biometrics” turned on."
                                    Build.VERSION.SDK_INT < 30 -> "Schedules require a saved login on Android 11 or later."
                                    else -> "Set up a screen lock, then sign in with “Use biometrics” to use schedules."
                                }
                                android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
                                return@navigate
                            }
                        }
                        if (it == SubScreen.SURROUND_VIEW && !current.controls.camera) {
                            page = Page.Result(current.copy(notice = "Surround View is marked absent in this vehicle profile."))
                        } else {
                            if (it != subScreen && subScreen in listOf(SubScreen.HEALTH, SubScreen.SURROUND_VIEW)) {
                                clearSensitiveView()
                            }
                            subScreen = it
                        }
                    },
                    updateDashboard = {
                        if (page === state && prompt == null && (state.dashboard.busy == null || state.dashboard.pendingAction != null)) {
                            if (it.climate != state.dashboard.climate) store.saveManualClimate(it.climate)
                            page = Page.Result(it)
                        }
                    },
                    onSavePresets = { next ->
                        presets = next
                        store.savePresets(next)
                        val validIds = next.map { it.id }.toSet()
                        val savedSchedules = store.loadSchedules()
                        schedules = savedSchedules.map {
                            if (it.presetId in validIds) it else it.copy(enabled = false)
                        }
                        if (schedules != savedSchedules) store.saveSchedules(schedules)
                        val cleanedSlots = homePresetSlots.map { id -> if (id != null && id in validIds) id else null }
                        if (cleanedSlots != homePresetSlots) {
                            homePresetSlots = cleanedSlots
                            store.saveHomePresetSlots(cleanedSlots)
                        }
                        if (timer != null && timer!!.presetId != CURRENT_CLIMATE_TIMER_ID &&
                            timer!!.presetId !in validIds) {
                            timer = null
                            store.clearTimer()
                        }
                    },
                    onSaveHomePresetSlots = { nextSlots ->
                        val normalized = List(4) { idx -> nextSlots.getOrNull(idx) }
                        homePresetSlots = normalized
                        store.saveHomePresetSlots(normalized)
                    },
                    onSaveSchedules = save@{ next ->
                        if (currentDashboard()?.car?.id != state.dashboard.car.id || state.dashboard.car.id != carContext.carKey) return@save
                        if (next.any { it.enabled } && !canSchedule(state.dashboard)) return@save
                        schedules = next
                        store.saveSchedules(next)
                    },
                    onStartClimateTimer = start@{ mins, climate ->
                        if (currentDashboard() !== state.dashboard || !canSchedule(state.dashboard)) return@start
                        val next = CountdownTimer(
                            targetEpochMs = System.currentTimeMillis() + mins * 60_000L,
                            durationMinutes = mins,
                            presetId = CURRENT_CLIMATE_TIMER_ID,
                            climate = climate.sanitizeFor(state.dashboard.controls)
                        )
                        timer = next
                        store.saveTimer(next)
                        android.widget.Toast.makeText(this@MainActivity, "Climate starts in ${mins}m.",
                            android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onCancelTimer = cancel@{
                        if (currentDashboard()?.car?.id != state.dashboard.car.id ||
                            carContext.carKey != state.dashboard.car.id) return@cancel
                        timer = null
                        store.clearTimer()
                    },
                    onUpdatePrefs = { next ->
                        val unitsChanged = appPrefs.units != next.units
                        appPrefs = next
                        Vault(carContext).savePrefs(next)
                        vault.savePrefs(vault.loadPrefs().copy(autoSelectVehicle = next.autoSelectVehicle, units = next.units))
                        PreWarmScheduler.syncPlugInGuard(carContext, next)
                        if (!next.doorUnlockAlert) PreWarmScheduler.cancelDoorCheck(carContext)
                        if (!next.windowOpenAlert) PreWarmScheduler.cancelOpeningsCheck(carContext)
                        if (unitsChanged) WidgetUpdater.refreshAll(this@MainActivity)
                    },
                    onRequestLocationPermission = ::requestLocationPermissionIfNeeded,
                    onRequestBluetoothPermission = ::requestBluetoothPermissionIfNeeded,
                    onRefresh = ::refresh,
                    onConfirmCommand = ::confirm,
                    onRunPreset = ::runPreset,
                    onExtendClimate = ::extendClimate,
                    onSetChargeLimits = { dashboard, ac, dc -> setChargeLimits(dashboard, ac, dc) },
                    onToggleTripBoost = ::toggleTripBoost,
                    onLocateAndOpenMaps = { d, directions, refresh -> authorize(d, "Vehicle location") { locateAndOpenMaps(d, it, directions, refresh) } },
                    onSvmReadCached = { d -> authorize(d, "Surround View") { readSvmCached(d, it) } },
                    onSvmTriggerCapture = { d -> authorize(d, "Capture Surround View") { captureSvmSnapshot(d, it) } },
                    onCancelWork = ::cancelActiveWork,
                    onClearVault = { confirmSignOut = true }
                ) }
                is Page.Error -> ErrorScreen(
                    detail = state.detail,
                    onRetry = {
                        showAccountsOnUnlock = true
                        if (hasSavedAccess() && Build.VERSION.SDK_INT >= 30) {
                            page = Page.BiometricLock
                        } else {
                            page = Page.Login
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun BrandMark() {
    OpenGenesisWordmark(modifier = Modifier.width(184.dp))
}

@Composable
private fun CenterMessage(title: String, showProgress: Boolean, onCancel: (() -> Unit)? = null) {
    val accent = LocalAppearance.current.accent
    val context = androidx.compose.ui.platform.LocalContext.current
    val versionLabel = remember(context) { appVersionLabel(context) }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            OpenGenesisWordmark(modifier = Modifier.width(256.dp))
            Image(
                painter = gv70GraySilhouettePainter(),
                contentDescription = "GV70 stylized silhouette",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(156.dp)
            )
            if (title != "Preparing…") {
                Text(title, color = Silver, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showProgress) {
                LinearProgressIndicator(
                    modifier = Modifier.width(110.dp).height(2.dp),
                    color = accent,
                    trackColor = Color.White.copy(alpha = 0.08f)
                )
            }
            if (onCancel != null) {
                TextButton(onClick = onCancel, colors = ButtonDefaults.textButtonColors(contentColor = Silver)) {
                    Text("Cancel")
                }
            }
            Text(
                text = versionLabel,
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun BiometricLockScreen(
    onUnlock: () -> Unit,
    onUsePassword: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            OpenGenesisWordmark(modifier = Modifier.width(248.dp))
            Image(
                painter = gv70GraySilhouettePainter(),
                contentDescription = "GV70 stylized silhouette",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(156.dp)
            )
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .luxButtonSurface(appearance, active = true, radiusDp = 38.dp)
                    .tactileClickable(pressedScale = 0.91f, onClick = onUnlock),
                contentAlignment = Alignment.Center
            ) {
                FingerprintGlyph(color = accent, size = 34.dp)
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onUsePassword, colors = ButtonDefaults.textButtonColors(contentColor = Titanium)) {
                Text("Sign out", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun LoginScreen(
    service: Service,
    initialEmail: String,
    initiallySaved: Boolean,
    canBiometric: Boolean,
    onSubmit: (String, String, String, Boolean, Boolean) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    var email by remember(initialEmail) { mutableStateOf(initialEmail) }
    var password by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var saveLogin by remember(initialEmail) { mutableStateOf(true) }
    var useBiometrics by remember { mutableStateOf(canBiometric && initiallySaved) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
        focusedLabelColor = accent,
        unfocusedLabelColor = Titanium,
        cursorColor = accent,
        focusedTextColor = Platinum,
        unfocusedTextColor = Platinum,
        focusedContainerColor = Color(0xCC0D0E11),
        unfocusedContainerColor = Color(0xCC0D0E11)
    )

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OpenGenesisWordmark(modifier = Modifier.width(232.dp).padding(top = 6.dp))
            Text(service.label, color = accent, fontSize = 20.sp)
            Text("US accounts only", color = Silver)
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Email") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = fieldColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Password") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = fieldColors,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )
            if (service != Service.KIA) OutlinedTextField(
                value = pin,
                onValueChange = { if (it.length <= 4 && it.all { c -> c in '0'..'9' }) pin = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("4-digit PIN") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = fieldColors,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactCheck("Remember email", saveLogin) {
                    saveLogin = !saveLogin
                }
                if (canBiometric) {
                    CompactCheck("Use biometrics", useBiometrics) {
                        useBiometrics = !useBiometrics
                    }
                }
            }
        }

        if (initiallySaved && !useBiometrics) {
            Text("Signing in without biometrics removes the saved login, disables schedules and cancels pending charge resets. Check your charge limits first.",
                color = Titanium, fontSize = 12.sp)
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                val e = email.trim()
                val p = password
                val n = pin
                password = ""
                pin = ""
                onSubmit(e, p, n, saveLogin, useBiometrics)
            },
            enabled = email.isNotBlank() && password.isNotEmpty() && (service == Service.KIA || pin.length == 4),
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = appearance.buttonRadius,
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = appearance.accentForeground,
                disabledContainerColor = Color(0xFF141619),
                disabledContentColor = BrushedSteel
            )
        ) {
            Text("Sign in", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CompactCheck(label: String, checked: Boolean, onToggle: () -> Unit) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    Row(
        modifier = Modifier
            .clip(TrackRadius)
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (checked) accent else Color(0xFF151719))
                .border(1.dp, if (checked) accent else BrushedSteel, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) CheckGlyph(color = appearance.accentForeground)
        }
        Text(label, color = if (checked) Platinum else Titanium, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun VehicleSelectScreen(
    vehicles: List<Vehicle>, book: GarageBook, onSelect: (Vehicle) -> Unit, onSignOut: () -> Unit
) {
    var editing by remember { mutableStateOf<Vehicle?>(null) }
    val accent = LocalAppearance.current.accent
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BrandMark()
        Text("My Garage", color = Platinum, fontSize = 24.sp)
        GarageRows(vehicles, book, null, {}, onSelect, { editing = it })
        vehicles.filter { book.hidden(it.id) }.forEach { item ->
            TextButton(onClick = { onSelect(item) }) { Text("Restore ${book.vinLabel(item)}", color = accent) }
        }
        TextButton(onClick = onSignOut) { Text("Sign out", color = Silver) }
    }
    editing?.let { car -> VehicleEditor(car, book, { editing = null }) { editing = null; onSelect(car) } }
}

@Composable
private fun ErrorScreen(detail: String, onRetry: () -> Unit) {
    val appearance = LocalAppearance.current
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BrandMark()
            Text("Connection stopped", color = Platinum, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            Box(Modifier.fillMaxWidth().luxCardSurface(appearance, accentBorder = true).padding(16.dp)) {
                Text(detail, color = Silver, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        Button(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = appearance.buttonRadius,
            colors = ButtonDefaults.buttonColors(
                containerColor = appearance.accent,
                contentColor = appearance.accentForeground
            )
        ) {
            Text("Return", fontWeight = FontWeight.SemiBold)
        }
    }
}
