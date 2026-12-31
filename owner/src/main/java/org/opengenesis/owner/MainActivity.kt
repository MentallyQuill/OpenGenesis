package org.opengenesis.owner

import android.Manifest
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

    fun login(email: String, password: String, pin: String) {
        enrollment = response(api.callAttr("sign_in", email, password, pin))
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
            modelCode = data.optString("model_code", "")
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

    fun locate(): String = api.callAttr("locate").toString()

    fun svmDetails(authenticated: Boolean): String =
        api.callAttr("svm_details", authenticated).toString()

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
    class Pending(val label: String) : Page
    class Select(val vehicles: List<Vehicle>) : Page
    class Result(val dashboard: Dashboard) : Page
    class Error(val detail: String) : Page
}

class MainActivity : ComponentActivity() {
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
    private var linkingGroup: String? = null
    private var group = ""
    private fun scoped(car: Vehicle) = CarContext(this, car.id)
    private fun activate(car: Vehicle, controls: Controls) {
        val powertrainKey = "enrolledEv${car.id}"
        if (controls.supported) book.prefs.edit().putBoolean(powertrainKey, controls.ev).apply()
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
        val pct = report.powertrainPercent(controls.ev)
        val updatedSamples = if (odo != null && pct != null) {
            effStore.recordSample(
                EfficiencySample(
                    timestampMs = report.observed?.toEpochMilli() ?: System.currentTimeMillis(),
                    odometerMiles = odo,
                    energyPct = pct,
                    rangeMiles = report.rangeMiles,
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

    private fun updateGarage() {
        val current = currentDashboard() ?: return
        if (book.hidden(current.car.id)) {
            end(Page.Login)
            return
        }
        for (id in parkedSessions.keys.filter { book.hidden(it) }) parkedSessions.remove(id)?.first?.close()
        dashboards.keys.removeAll { book.hidden(it) }
        WidgetUpdater.refreshAll(this)
        val original = fleet.single { it.id == current.car.id }
        efficiencyCapacity = EfficiencyStore(carContext).loadCapacity(
            book.appearance(original.id).capacityModel(current.controls), current.controls.ev
        )
        page = Page.Result(current.copy(car = original.copy(name = book.name(original)), profile = book.appearance(original.id)))
    }

    private fun switchVehicle(car: Vehicle, reload: Boolean = false) {
        val old = currentDashboard() ?: return
        if (old.busy != null || prompt != null || book.hidden(car.id)) return
        beforeSwitch = old
        dashboards[old.car.id] = old.copy(locationUntilMs = 0L, svm = SvmUiState())
        val cached = dashboards[car.id]?.copy(car = car.copy(name = book.name(car)), profile = book.appearance(car.id))
        val id = ++epoch
        subScreen = SubScreen.HOME
        if (cached != null) activate(car, cached.controls)
        page = Page.Result((cached ?: old).copy(busy = "Opening ${book.name(car)}…"))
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
                    val local = Vault(scoped(car))
                    local.loadCredentials() ?: run {
                        val account = book.prefs.getString("account${car.id}", null)
                        val source = fleet.firstOrNull { it.id != car.id && account != null &&
                            book.prefs.getString("account${it.id}", null) == account && Vault(scoped(it)).hasCredentials() }
                        source?.let { Vault(scoped(it)).loadCredentials() }?.also { local.saveCredentials(it) }
                    }
                }
                    ?: throw Failure("Sign in to this vehicle’s account.")
                val (session, reads, vehicles) = withContext(Dispatchers.IO) {
                    val reader = PhoneReads(Python.getInstance().getModule("owner_api").callAttr("Garage"))
                    val next = UsGarage(reader, creds.email)
                    candidate = next
                    reader.login(creds.email, creds.password, creds.pin)
                    Triple(next, reader, next.vehicles())
                }
                val target = vehicles.singleOrNull { it.id == car.id } ?: throw Failure("Vehicle no longer enrolled.")
                if (reload) registerFleet(vehicles, creds, Vault(scoped(car)).hasCredentials())
                val result = openVehicle(session, reads, target) as? Page.Result ?: throw Failure("Report unavailable.")
                installSession(old.car.id, car.id, session, reads)
                candidate = null
                page = result
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (epoch == id) {
                    if (cached != null && error is Failure && listOf("timed out", "interrupted", "Network unavailable", "service unavailable", "didn't wake").any { error.reason.contains(it, true) }) {
                        garage?.close()
                        garage = null
                        phone = null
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
        if (previous != next && existing != null && adapter != null) {
            parkedSessions.put(previous, existing to adapter)?.first?.close()
        } else existing?.close()
        garage = session
        phone = reads
    }

    private suspend fun registerFleet(vehicles: List<Vehicle>, creds: SavedCredentials, remember: Boolean) {
        val account = vehicleKey(creds.email, "account")
        val enrolled = vehicles.map { it.id }.toSet()
        for (id in book.keys()) {
            if (book.prefs.getString("account$id", null) == account && id !in enrolled) {
                parkedSessions.remove(id)?.first?.close()
                dashboards.remove(id)
                logins.remove(id)
                Vault(CarContext(this, id)).clearCredentials()
            }
        }
        val edit = book.prefs.edit()
        for (car in vehicles) {
            edit.putString("group${car.id}", group).putString("account${car.id}", account)
            if (!book.hidden(car.id)) book.register(car)
            if (!remember) logins[car.id] = creds else logins.remove(car.id)
        }
        edit.apply()
        withContext(Dispatchers.IO) {
            for (car in vehicles) if (!book.hidden(car.id)) {
                val local = Vault(scoped(car))
                if (remember) local.saveCredentials(creds) else local.clearCredentials()
            }
        }
        fleet = (vehicles + book.cars().filter {
            book.prefs.getString("group${it.id}", null) == group &&
                book.prefs.getString("account${it.id}", null) != account && Vault(scoped(it)).hasCredentials()
        }).distinctBy { it.id }
    }

    private var epoch by mutableIntStateOf(0)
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
    private var prompt: CancellationSignal? = null
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val notifyPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* graceful */ }

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            locationPermTick++
        }

    private val btPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* graceful */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        window.decorView.importantForAutofill =
            android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        vault = Vault(applicationContext)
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
            } else if (vault.hasCredentials() && Build.VERSION.SDK_INT >= 30) {
                page = Page.BiometricLock
                if (screenVisible) promptBiometricSignIn()
            } else {
                page = Page.Login
            }
        }

        setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalUnits provides appPrefs.units
            ) {
                MaterialTheme(colorScheme = openGenesisColorScheme(appearance.accent)) {
                    key(epoch) { Screen() }
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifyPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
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

    private fun end(next: Page = if (vault.hasCredentials() && Build.VERSION.SDK_INT >= 30) Page.BiometricLock else Page.Login) {
        epoch++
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

    override fun onStart() {
        super.onStart()
        screenVisible = true
    }

    override fun onStop() {
        screenVisible = false
        if (page != Page.Preparing && page != Page.Incompatible) end()
        super.onStop()
    }

    override fun onDestroy() {
        end(Page.Login)
        scope.cancel()
        super.onDestroy()
    }

    private fun publishVehicleSnapshot(car: Vehicle, report: Report, climateSession: ClimateSessionState?) {
        val previous = store.loadWidgetSnapshot()
        val climateActive = report.climateOn ?: previous.climateOn
        val electric = book.enrolledEv(car.id)
        val charging = electric == true && (report.charging ?: previous.charging)
        val flow = report.energyFlowDirection(climateActiveOverride = climateActive)
        store.saveWidgetSnapshot(
            WidgetSnapshot(
                vehicleName = car.name,
                rangeMiles = report.rangeMiles ?: previous.rangeMiles,
                battery = electric?.let { report.powertrainPercent(it) } ?: previous.battery,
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
                        val creds = vault.loadCredentials()
                        if (creds == null) {
                            page = Page.Error("Saved login unavailable. Sign out to reset it.")
                            return
                        }
                        login(creds.email, creds.password, creds.pin, saveEmail = true, useBiometrics = true)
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
            if (result is Page.Select || result is Page.Result) page = result else end(result)
        }
    }

    private fun currentDashboard(): Dashboard? = (page as? Page.Result)?.dashboard

    private fun setDashboard(id: Int, next: Dashboard) {
        if (epoch == id && page is Page.Result) {
            page = Page.Result(next)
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
            activate(original.car, original.controls)
            page = Page.Result(original)
            return
        }
        val notice = if (current.syncing || current.locating || current.svm.busyLabel != null) "Stopped waiting."
            else "Stopped waiting. The command may still complete. Sync live to verify."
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

    private fun login(
        email: String,
        password: String,
        pin: String,
        saveEmail: Boolean,
        useBiometrics: Boolean
    ) {
        work("Signing in…") {
            val reads = withContext(Dispatchers.IO) {
                PhoneReads(Python.getInstance().getModule("owner_api").callAttr("Garage"))
            }
            val session = UsGarage(reads, email)
            garage = session
            phone = reads
            val vehicles = withContext(Dispatchers.IO) {
                reads.login(email, password, pin)
                session.vehicles()
            }
            if (vehicles.isEmpty()) return@work Page.Error("No active vehicles found.")

            val prior = vault.loadCredentials()
            val savedVin = prior?.takeIf { it.email.equals(email, true) }?.vinLast4.orEmpty()
            val account = vehicleKey(email, "account")
            group = linkingGroup ?: book.prefs.getString("link$account", null) ?: account
            linkingGroup = null
            book.prefs.edit().putString("link$account", group).apply()
            registerFleet(vehicles, SavedCredentials(email, password, pin), useBiometrics)
            if (savedVin.length == 4 && !book.prefs.getBoolean("migrated", false)) {
                vehicles.singleOrNull { it.name.endsWith(savedVin) }?.let { owner ->
                    book.migrate(owner)
                }
            }
            vault.saveSavedEmail(if (saveEmail || useBiometrics) email else null)
            if (useBiometrics) {
                vault.saveCredentials(SavedCredentials(email, password, pin, savedVin))
                hasSavedCreds = true
                val nextPrefs = vault.loadPrefs()
                vault.savePrefs(nextPrefs)
                appPrefs = nextPrefs
            } else {
                hasSavedCreds = false
            }

            val visible = vehicles.filterNot { book.hidden(it.id) }
            val autoMatch = if (appPrefs.autoSelectVehicle) {
                visible.singleOrNull { it.id == book.prefs.getString("default", null) }
                    ?: visible.singleOrNull { it.id == book.prefs.getString("active", null) }
                    ?: visible.singleOrNull()
                    ?: savedVin.takeIf { it.length == 4 }?.let { suffix -> visible.singleOrNull { it.name.endsWith(suffix) } }
            } else null

            if (autoMatch != null) {
                openVehicle(session, reads, autoMatch)
            } else {
                Page.Select(visible.ifEmpty { vehicles })
            }
        }
    }

    private suspend fun openVehicle(session: UsGarage, reads: PhoneReads, car: Vehicle): Page {
        val report = withContext(Dispatchers.IO) { session.cachedStatus(car.id) }
            ?: return Page.Error("No report available.")
        val controls = withContext(Dispatchers.IO) { reads.capabilities() }
        if (book.hidden(car.id)) {
            book.register(car)
            if (car.id !in logins) withContext(Dispatchers.IO) {
                vault.loadCredentials()?.takeIf { vehicleKey(it.email, "account") == book.prefs.getString("account${car.id}", null) }
                    ?.let { Vault(scoped(car)).saveCredentials(it) }
            }
        }
        activate(car, controls)
        val savedSession = store.loadClimateSession()?.takeIf { report.climateOn != false || it.extendedArmed }
        if (savedSession == null && report.climateOn == false) store.clearClimateSession()
        val tripBoost = store.loadTripBoost()
        val initialCoords = if (report.lat != null && report.lon != null) report.lat!! to report.lon!! else null

        publishVehicleSnapshot(car, report, savedSession)
        recordEfficiency(car, report, controls)
        val mergedOdo = report.odometerMiles ?: car.odometerMiles ?: book.odometer(car.id)
        subScreen = SubScreen.HOME
        return Page.Result(
            Dashboard(
                car = car.copy(name = book.name(car), odometerMiles = mergedOdo),
                history = dashboards[car.id]?.history.orEmpty(),
                report = report,
                controls = controls,
                profile = book.appearance(car.id),
                climateSession = savedSession,
                tripBoost = tripBoost,
                locatedCoord = initialCoords
            )
        )
    }

    private fun select(car: Vehicle) {
        if (page !is Page.Select) return
        val session = garage ?: return
        val reads = phone ?: return
        work("Reading vehicle…") { openVehicle(session, reads, fleet.single { it.id == car.id }) }
    }

    private data class ActiveSession(
        val session: UsGarage, val adapter: PhoneReads, val targetId: String, val initial: Report? = null
    )

    private suspend fun ensureAliveSession(car: Vehicle, live: Boolean = false): ActiveSession? {
        finishingCall?.join()
        finishingCall = null
        val existingGarage = garage
        val existingPhone = phone
        if (existingGarage != null && existingPhone != null &&
            withContext(Dispatchers.IO) { existingPhone.alive() }
        ) {
            val vehicles = existingGarage.vehicles()
            val target = vehicles.singleOrNull { it.id == car.id }
                ?: throw Failure("Vehicle unavailable.")
            return ActiveSession(existingGarage, existingPhone, target.id)
        }
        val creds = logins[car.id] ?: withContext(Dispatchers.IO) { Vault(scoped(car)).loadCredentials() } ?: return null
        var candidate: UsGarage? = null
        try {
            val renewed = withContext(Dispatchers.IO) {
                existingGarage?.close()
                val reads = PhoneReads(Python.getInstance().getModule("owner_api").callAttr("Garage"))
                val session = UsGarage(reads, creds.email)
                candidate = session
                reads.login(creds.email, creds.password, creds.pin)
                val target = session.vehicles().singleOrNull { it.id == car.id }
                    ?: throw Failure("Vehicle unavailable.")
                val report = session.status(target.id, live) ?: throw Failure("Status unavailable.")
                ActiveSession(session, reads, target.id, report)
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
                val (session, _, targetId, initial) = ensureAliveSession(d.car, live) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                val latest = initial ?: withContext(Dispatchers.IO) { session.status(targetId, live) }
                if (epoch != id) return@launch
                if (latest == null) {
                    end(Page.Error("Report unavailable."))
                    return@launch
                }
                val current = currentDashboard() ?: d
                val updatedSession = reconcileClimateSession(current.climateSession, latest)
                val updatedCoords = if (latest.lat != null && latest.lon != null) {
                    latest.lat!! to latest.lon!!
                } else current.locatedCoord

                publishVehicleSnapshot(current.car, latest, updatedSession)
                recordEfficiency(current.car, latest, current.controls)
                val mergedOdo = latest.odometerMiles ?: current.car.odometerMiles ?: book.odometer(targetId)
                setDashboard(
                    id,
                    current.copy(
                        car = current.car.copy(id = targetId, odometerMiles = mergedOdo),
                        report = latest.copy(vehicleId = targetId),
                        retrieved = Instant.now(),
                        lastSyncWasLive = live,
                        busy = null,
                        syncing = false,
                        notice = null,
                        climateSession = updatedSession,
                        locatedCoord = updatedCoords
                    )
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
                    setDashboard(id, current.copy(busy = null, syncing = false, notice = "Could not sync vehicle."))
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

    private fun runPreset(d: Dashboard, preset: ClimatePreset) {
        if (d.busy != null || prompt != null) return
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
            requestNotificationPermissionIfNeeded()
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
        requestNotificationPermissionIfNeeded()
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
        if (!d.controls.charging || currentDashboard() !== d || d.busy != null || prompt != null) return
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
                        setDashboard(id, cur.copy(busy = null, diagnostic = diag))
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
                    "ERROR" -> setDashboard(id, current.copy(busy = null, notice = "Vehicle rejected charge limits."))
                    else -> setDashboard(id, current.copy(busy = null,
                        notice = "Limits unconfirmed. Sync live before trying again."))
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
        if (!d.controls.charging) return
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
            requestNotificationPermissionIfNeeded()
            val prevAc = (d.report.acChargeLimit ?: 80).coerceAtMost(90)
            val nextMorning = ZonedDateTime.now().plusDays(1).with(LocalTime.of(6, 0)).toInstant().toEpochMilli()
            val armed = TripBoostState(active = true, revertAcLimit = prevAc, revertDcLimit = dc, revertAtMs = nextMorning)
            setChargeLimits(d, 100, dc, armed)
        }
    }

    private fun locateAndOpenMaps(d: Dashboard, deadline: Long) {
        if (currentDashboard() !== d || d.locating) return
        val existing = d.locatedCoord ?: d.report.lat?.let { lat -> d.report.lon?.let { lat to it } }
        if (existing != null) {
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
        // Passive vehicleStatus had no coordinates — perform ONE explicit user-triggered findMyCar call
        val id = epoch
        page = Page.Result(d.copy(locating = true, busy = "Locating vehicle…", notice = null))
        job = scope.launch {
            try {
                val (_, adapter) = ensureAliveSession(d.car) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                if (!screenVisible || epoch != id || SystemClock.elapsedRealtime() >= deadline) {
                    setDashboard(id, d.copy(notice = "Location authorization expired."))
                    return@launch
                }
                val raw = withContext(Dispatchers.IO) { adapter.locate() }
                if (epoch != id) return@launch
                val obj = JSONObject(raw)
                when (obj.optString("status", "UNAVAILABLE")) {
                    "OK" -> {
                        val lat = obj.getDouble("lat")
                        val lon = obj.getDouble("lon")
                        val current = currentDashboard() ?: d
                        if (subScreen != SubScreen.HEALTH || !screenVisible || SystemClock.elapsedRealtime() >= deadline) {
                            setDashboard(id, current.copy(busy = null, locating = false))
                            return@launch
                        }
                        setDashboard(id, current.copy(busy = null, locating = false, locatedCoord = lat to lon,
                            locationUntilMs = SystemClock.elapsedRealtime() + 60_000L,
                            notice = "Compass unlocked. Tap again for Maps."))
                        requestLocationPermissionIfNeeded()
                    }
                    "HALTED", "EXPIRED" -> end(Page.Error(obj.optString("message", "Session stopped.")))
                    else -> {
                        val msg = obj.optString("plain").ifBlank { obj.optString("message", "Vehicle GPS unavailable.") }
                        setDashboard(id, d.copy(busy = null, locating = false, notice = msg))
                    }
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Exception) {
                if (epoch == id) setDashboard(id, d.copy(busy = null, locating = false, notice = "Could not locate vehicle."))
            }
        }
    }

    private fun readSvmCached(d: Dashboard, deadline: Long) {
        if (currentDashboard() !== d || d.busy != null || d.svm.busyLabel != null) return
        val id = epoch
        page = Page.Result(
            d.copy(
                busy = "Reading Surround View…",
                svm = d.svm.copy(busyLabel = "Reading cached Surround View…", diagnostic = null, lastStatus = "GET /ac/v2/svm/getSVMDetails")
            )
        )
        job = scope.launch {
            try {
                val (_, adapter) = ensureAliveSession(d.car) ?: run {
                    end(Page.Error("Session expired."))
                    return@launch
                }
                if (!screenVisible || epoch != id || SystemClock.elapsedRealtime() >= deadline) {
                    val cur = currentDashboard() ?: d
                    setDashboard(id, cur.copy(busy = null, svm = cur.svm.copy(busyLabel = null, lastStatus = "Authorization expired")))
                    return@launch
                }
                val raw = withContext(Dispatchers.IO) { adapter.svmDetails(true) }
                if (epoch != id) return@launch
                val outcome = parseSvmDetailsJson(raw, "Cached")
                val cur = currentDashboard() ?: d
                when (outcome) {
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
                        cur.copy(busy = null, svm = cur.svm.copy(busyLabel = null, lastStatus = "Rejected", diagnostic = outcome.diagnostic))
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
        if (currentDashboard() !== d || d.busy != null || d.svm.busyLabel != null) return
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
                if (!screenVisible || epoch != id || SystemClock.elapsedRealtime() >= deadline) {
                    val cur = currentDashboard() ?: d
                    setDashboard(id, cur.copy(busy = null, svm = cur.svm.copy(busyLabel = null, lastStatus = "Authorization expired")))
                    return@launch
                }

                // 1. Read baseline timestamp silently (do not flash stale cached image on entry)
                val baseRaw = withContext(Dispatchers.IO) { adapter.svmDetails(true) }
                if (epoch != id) return@launch
                val baseOutcome = parseSvmDetailsJson(baseRaw, "Cached")
                if (baseOutcome is SvmParseOutcome.Halted) {
                    end(Page.Error(baseOutcome.reason))
                    return@launch
                }
                val baselineTime = (baseOutcome as? SvmParseOutcome.Ready)?.snapshot?.capturedAtRaw.orEmpty()
                val curBeforeTrigger = currentDashboard() ?: d
                setDashboard(id, curBeforeTrigger.copy(svm = curBeforeTrigger.svm.copy(busyLabel = "Waking vehicle cameras…")))

                // 2. Single-shot POST /ac/v2/svm/findMyCarSVM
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
                        // 3. Poll getSVMDetails every 15s up to 120s (cancellable on back/stop)
                        delay(15_000L)
                        var received = false
                        for (attempt in 1..8) {
                            if (epoch != id || !screenVisible) return@launch
                            cur = currentDashboard() ?: d
                            setDashboard(
                                id,
                                cur.copy(svm = cur.svm.copy(busyLabel = "Checking for fresh 360° image ($attempt/8)…"))
                            )
                            val pollRaw = withContext(Dispatchers.IO) { adapter.svmDetails(true) }
                            if (epoch != id) return@launch
                            val elapsedSec = ((SystemClock.elapsedRealtime() - startMs) / 1000L).toInt()
                            val pollOutcome = parseSvmDetailsJson(pollRaw, "Fresh · ${elapsedSec}s")
                            when (pollOutcome) {
                                is SvmParseOutcome.Ready -> {
                                    val isFresh = pollOutcome.snapshot.capturedAtRaw.isNotBlank() &&
                                        pollOutcome.snapshot.capturedAtRaw != baselineTime
                                    if (isFresh || baselineTime.isBlank()) {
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
                                }
                                is SvmParseOutcome.Halted -> {
                                    end(Page.Error(pollOutcome.reason))
                                    return@launch
                                }
                                is SvmParseOutcome.Rejected -> {
                                    val latestCur = currentDashboard() ?: d
                                    setDashboard(
                                        id,
                                        latestCur.copy(
                                            busy = null,
                                            svm = latestCur.svm.copy(busyLabel = null, lastStatus = "Poll rejected", diagnostic = pollOutcome.diagnostic)
                                        )
                                    )
                                    return@launch
                                }
                                else -> Unit
                            }
                            if (attempt < 8) delay(15_000L)
                        }
                        if (!received && epoch == id) {
                            val latestCur = currentDashboard() ?: d
                            setDashboard(
                                id,
                                latestCur.copy(
                                    busy = null,
                                    svm = latestCur.svm.copy(
                                        busyLabel = null,
                                        lastStatus = "Timed out after 120s — tap Read Cached to check again"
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
                        val plain = capObj.optString("plain", "Genesis rejected Surround View capture.")
                        val header = buildString {
                            append("SVM Capture · HTTP $http · Code $code")
                            if (sub.isNotBlank()) append(" ($sub)")
                        }
                        val latestCur = currentDashboard() ?: d
                        setDashboard(
                            id,
                            latestCur.copy(
                                busy = null,
                                svm = latestCur.svm.copy(
                                    busyLabel = null,
                                    lastStatus = if (sub == "HT_533") "Previous capture still pending (HT_533)" else "Capture rejected",
                                    diagnostic = DiagnosticMessage(header, msg, plain, isError = true)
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
            val builder = BiometricPrompt.Builder(this).setTitle(title).setSubtitle(d.car.name)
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
            val plain = o.optString("plain", "Command rejected by vehicle service.")
            val header = buildString {
                append("$prefix · HTTP $http · Code $code")
                if (sub.isNotBlank()) append(" ($sub)")
            }
            DiagnosticMessage(header, msg, plain, isError = true)
        } catch (_: Exception) {
            DiagnosticMessage("$prefix · Rejected", jsonText.take(120), "Vehicle service rejected this request. Your session is still active.", isError = true)
        }
    }

    private fun send(d: Dashboard, action: Remote, deadline: Long? = null) {
        val authenticated = deadline != null && SystemClock.elapsedRealtime() < deadline
        val now = Instant.now()
        if (currentDashboard() !== d || d.busy != null || action in d.blocked(now) ||
            (action == Remote.UNLOCK && !authenticated)) return
        val id = epoch
        val started = Instant.now()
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
        page = Page.Result(d.copy(climate = safeClimate, busy = pendingCopy, pendingAction = action, notice = null))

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
                        val diag = parseRejection(action.title, outcome.removePrefix("REJECTED:"))
                        setDashboard(id, d.copy(busy = null, pendingAction = null, diagnostic = diag))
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
                        setDashboard(id, d.copy(busy = null, pendingAction = null, history = listOf(req) + d.history, notice = "Outcome unknown. Sync live to verify."))
                        return@launch
                    }
                }

                val initialReq = Request(action, safeClimate, d.report.copy(vehicleId = targetId), started, true, Delivery.PENDING)
                var working = d.copy(
                    car = d.car.copy(id = targetId),
                    climate = safeClimate,
                    busy = "Confirming…",
                    pendingAction = action,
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
                    setDashboard(id, working.copy(busy = null, pendingAction = null, notice = "${action.title} failed."))
                    return@launch
                }

                if (finalDelivery == Delivery.SUCCESS) {
                    if (action == Remote.LIGHTS || action == Remote.HORN_LIGHTS) {
                        val doneMsg = if (action == Remote.LIGHTS) "Exterior lights flashed." else "Horn & lights triggered."
                        setDashboard(id, working.copy(busy = null, pendingAction = null, notice = doneMsg))
                        return@launch
                    }
                    val confirmedAt = System.currentTimeMillis()
                    working = working.copy(busy = "Updating status…")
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

                    val nextReport = (fresh ?: working.report).copy(vehicleId = targetId)
                    val nextClimateSession = when (action) {
                        Remote.START -> {
                            requestNotificationPermissionIfNeeded()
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

                    val nextCoords = if (nextReport.lat != null && nextReport.lon != null) {
                        nextReport.lat!! to nextReport.lon!!
                    } else working.locatedCoord

                    publishVehicleSnapshot(working.car, nextReport, nextClimateSession)
                    if (fresh != null) recordEfficiency(working.car, nextReport, working.controls)
                    val mergedOdo = nextReport.odometerMiles ?: working.car.odometerMiles ?: book.odometer(targetId)
                    setDashboard(
                        id,
                        working.copy(
                            car = working.car.copy(odometerMiles = mergedOdo),
                            report = nextReport,
                            retrieved = if (fresh != null) Instant.now() else working.retrieved,
                            lastSyncWasLive = usedLiveSync || working.lastSyncWasLive,
                            busy = null,
                            pendingAction = null,
                            notice = if (fresh != null) null else "${action.title} confirmed.",
                            climateSession = nextClimateSession,
                            locatedCoord = nextCoords
                        )
                    )
                    return@launch
                }

                setDashboard(id, working.copy(busy = null, pendingAction = null, notice = "${action.title} unconfirmed. Sync live to verify."))
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Exception) {
                if (epoch == id) setDashboard(id, d.copy(busy = null, pendingAction = null, notice = "Could not confirm command."))
            }
        }
    }

    @Composable
    private fun Screen() {
        val state = page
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
        BackHandler(enabled = state is Page.Result && (subScreen != SubScreen.HOME || state.dashboard.busy != null)) {
            if (state is Page.Result) {
                when {
                    state.dashboard.busy != null -> cancelActiveWork()
                    subScreen == SubScreen.EDIT_PRESET -> subScreen = SubScreen.PRESETS
                    subScreen == SubScreen.EDIT_SCHEDULE -> subScreen = SubScreen.PREWARM
                    subScreen == SubScreen.SURROUND_VIEW -> subScreen = SubScreen.HEALTH
                    subScreen == SubScreen.EFFICIENCY -> subScreen = if (state.dashboard.controls.charging) SubScreen.CHARGING else SubScreen.HOME
                    subScreen == SubScreen.NOTIFICATIONS || subScreen == SubScreen.APPEARANCE || subScreen == SubScreen.HOME_CONTROLS || subScreen == SubScreen.ACTIVITY || subScreen == SubScreen.TELEMETRY || subScreen == SubScreen.ABOUT || subScreen == SubScreen.UNITS -> subScreen = SubScreen.SETTINGS
                    subScreen != SubScreen.HOME -> {
                        if (subScreen == SubScreen.HEALTH) page = Page.Result(state.dashboard.copy(locationUntilMs = 0L))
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
                Page.Login -> LoginScreen(
                    initialEmail = vault.loadSavedEmail(),
                    canBiometric = Build.VERSION.SDK_INT >= 30 &&
                        getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure,
                    onSubmit = ::login
                )
                is Page.Pending -> CenterMessage(state.label, showProgress = true, onCancel = { end() })
                is Page.Select -> VehicleSelectScreen(
                    vehicles = state.vehicles.map { it.copy(name = if (book.hidden(it.id)) "Restore ${book.vinLabel(it)}" else book.name(it)) },
                    onSelect = ::select,
                    onSignOut = { confirmSignOut = true }
                )
                is Page.Result -> VehicleApp(
                    fleet = fleet,
                    onSwitch = { switchVehicle(it) },
                    onReload = { switchVehicle(fleet.single { it.id == state.dashboard.car.id }, true) },
                    onConnect = { end(Page.Login); linkingGroup = group },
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
                    onNavigate = {
                        if (it == SubScreen.PREWARM && !hasSavedCreds) {
                            page = Page.Result(state.dashboard.copy(notice = "Schedules require a saved login."))
                        } else {
                            if (it != SubScreen.HEALTH) page = Page.Result(state.dashboard.copy(locationUntilMs = 0L))
                            subScreen = it
                        }
                    },
                    updateDashboard = {
                        if (page === state && prompt == null && state.dashboard.busy == null) {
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
                        if (timer != null && timer!!.presetId !in validIds) {
                            timer = null
                            store.clearTimer()
                        }
                    },
                    onSaveHomePresetSlots = { nextSlots ->
                        val normalized = List(4) { idx -> nextSlots.getOrNull(idx) }
                        homePresetSlots = normalized
                        store.saveHomePresetSlots(normalized)
                    },
                    onSaveSchedules = { next ->
                        requestNotificationPermissionIfNeeded()
                        schedules = next
                        store.saveSchedules(next)
                    },
                    onStartTimer = { mins, presetId ->
                        requestNotificationPermissionIfNeeded()
                        val next = CountdownTimer(
                            targetEpochMs = System.currentTimeMillis() + mins * 60_000L,
                            durationMinutes = mins,
                            presetId = presetId
                        )
                        timer = next
                        store.saveTimer(next)
                    },
                    onCancelTimer = {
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
                    onLocateAndOpenMaps = { d -> authorize(d, "Vehicle location") { locateAndOpenMaps(d, it) } },
                    onSvmReadCached = { d -> authorize(d, "Surround View") { readSvmCached(d, it) } },
                    onSvmTriggerCapture = { d -> authorize(d, "Capture Surround View") { captureSvmSnapshot(d, it) } },
                    onCancelWork = ::cancelActiveWork,
                    onSignOut = { end() },
                    onClearVault = { confirmSignOut = true }
                )
                is Page.Error -> ErrorScreen(
                    detail = state.detail,
                    onRetry = {
                        if (vault.hasCredentials() && Build.VERSION.SDK_INT >= 30) {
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
    initialEmail: String,
    canBiometric: Boolean,
    onSubmit: (String, String, String, Boolean, Boolean) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    var email by remember(initialEmail) { mutableStateOf(initialEmail) }
    var password by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var saveLogin by remember(initialEmail) { mutableStateOf(true) }
    var useBiometrics by remember { mutableStateOf(false) }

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
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OpenGenesisWordmark(modifier = Modifier.width(232.dp).padding(top = 6.dp))
            Image(
                painter = gv70GraySilhouettePainter(),
                contentDescription = "GV70 stylized silhouette",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(132.dp)
            )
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
            OutlinedTextField(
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
                CompactCheck("Save Login", saveLogin) {
                    saveLogin = !saveLogin
                }
                if (canBiometric) {
                    CompactCheck("Use Biometrics", useBiometrics) {
                        useBiometrics = !useBiometrics
                    }
                }
            }
        }

        Button(
            onClick = {
                val e = email.trim()
                val p = password
                val n = pin
                password = ""
                pin = ""
                onSubmit(e, p, n, saveLogin, useBiometrics)
            },
            enabled = email.isNotBlank() && password.isNotEmpty() && pin.length == 4,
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
    vehicles: List<Vehicle>,
    onSelect: (Vehicle) -> Unit,
    onSignOut: () -> Unit
) {
    val appearance = LocalAppearance.current
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BrandMark()
            Text("Select vehicle", color = Platinum, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                vehicles.forEach { vehicle ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .luxCardSurface(appearance)
                            .tactileClickable { onSelect(vehicle) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(vehicle.name, color = Platinum, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        ChevronGlyph(color = appearance.accent)
                    }
                }
            }
        }
        TextButton(onClick = onSignOut, colors = ButtonDefaults.textButtonColors(contentColor = Silver)) {
            Text("Sign out")
        }
    }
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
