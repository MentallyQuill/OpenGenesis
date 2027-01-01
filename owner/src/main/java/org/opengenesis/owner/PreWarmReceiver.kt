package org.opengenesis.owner

import android.Manifest
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import org.opengenesis.core.Climate
import org.opengenesis.core.ClimatePreset
import org.opengenesis.core.OwnerAccess
import org.opengenesis.core.openWindowFlags
import org.opengenesis.core.OwnerAccess.Source

class PreWarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val book = GarageBook(context)

        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            ReleaseUpdates.schedule(context, replace = true)
            book.keys().forEach { PreWarmScheduler.syncAll(CarContext(context, it)) }
            WidgetUpdater.refreshAll(context)
            return
        }

        if (action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
            book.keys().forEach { handleBluetoothDisconnect(CarContext(context, it), intent) }
            return
        }

        if (action == BluetoothDevice.ACTION_ACL_CONNECTED) {
            book.keys().forEach { handleBluetoothConnect(CarContext(context, it), intent) }
            return
        }

        val supported = setOf(
            PreWarmScheduler.ACTION_TIMER,
            PreWarmScheduler.ACTION_SCHEDULE,
            PreWarmScheduler.ACTION_EXTEND_CLIMATE,
            PreWarmScheduler.ACTION_TRIP_BOOST_REVERT,
            PreWarmScheduler.ACTION_WALKAWAY_CHECK,
            PreWarmScheduler.ACTION_OPENINGS_CHECK,
            PreWarmScheduler.ACTION_PLUGIN_GUARD,
            PreWarmScheduler.ACTION_WIDGET_COMMAND,
            PreWarmScheduler.ACTION_NOTIFICATION_ACTION
        )
        if (action !in supported) return

        val key = intent.data?.host ?: return
        if (!book.access(key).active) return
        VehicleActionJob.enqueue(context, intent)
    }

    // VehicleActionJob creates a fresh receiver for each work item.
    private lateinit var stopped: AtomicBoolean

    private fun runBackground(context: Context, creds: SavedCredentials, name: String, vararg args: Any): String? {
        val book = GarageBook(context)
        val id = context.carKey
        if (id != args.getOrNull(3) || !book.access(id).accepts(creds) || book.conflict(id)) return null
        val settings = book.appearance(id).equipment
        val request = args.toMutableList()
        if (name == "run_scheduled_climate" || name == "run_extended_climate") {
            if (settings?.climate == "Absent") return null
            val climate = Climate(
                temperature = request[4] as Int,
                defrost = request[5] as Boolean,
                seats = (request[8] as String).map { it.digitToInt() },
                rearMirrorDefrost = request[6] as Boolean,
                steeringWheelHeat = request[7] as Boolean
            )
            val safe = settings?.sanitizeClimate(climate) ?: climate
            request[6] = safe.rearMirrorDefrost
            request[7] = safe.steeringWheelHeat
            request[8] = safe.seats.joinToString("")
        } else if (name == "run_quick_action") {
            when (request[4]) {
                "LOCK", "LOCK_NOW" -> if (settings?.locks == "Absent") return null
                "START", "CLIMATE_START" -> if (settings?.climate == "Absent") return null
                "CHARGE_START" -> if (settings?.charging == "Absent") return null
                "CHARGE_LIMIT" -> if (settings?.limits == "Absent" || settings?.charging == "Absent") return null
            }
        }
        if (stopped.get()) return null
        val result = Python.getInstance().getModule("owner_api").callAttr(name, *request.toTypedArray(), stopped, creds.provider.name, creds.device, creds.token)
        return if (stopped.get()) null else result.toString()
    }

    private fun backgroundClimate(context: Context, climate: Climate): Climate? {
        val settings = GarageBook(context).appearance(context.carKey).equipment ?: return climate
        if (settings.climate == "Absent") return null
        return settings.sanitizeClimate(climate)
    }

    internal fun execute(context: Context, intent: Intent, stopSignal: AtomicBoolean) {
        stopped = stopSignal
        val action = intent.action ?: return
        val key = intent.data?.host ?: return
        val book = GarageBook(context)
        if (!book.access(key).active) return
        val appCtx = CarContext(context, key)
        val source = when (action) {
            PreWarmScheduler.ACTION_WIDGET_COMMAND -> Source.WIDGET
            PreWarmScheduler.ACTION_NOTIFICATION_ACTION -> Source.NOTIFICATION
            else -> Source.AUTOMATION
        }
        try {
            val command = intent.getStringExtra(PreWarmScheduler.EXTRA_CMD)
            val approved = if (source == Source.WIDGET) {
                val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(widget)?.provider
                if (provider?.packageName != context.packageName || book.widget(widget) != key || book.conflict(key)) return
                widgetApprovals.consume(intent.getStringExtra(EXTRA_APPROVAL), key, widget,
                    command, android.os.SystemClock.elapsedRealtime())
            } else false
            if (source == Source.WIDGET && !approved) {
                PreWarmNotifications.post(appCtx, "Widget approval expired", "Tap the widget to try again.")
                return
            }
            val vault = Vault(appCtx)
            if (!OwnerAccess.allows(key in book.keys(), vault.backgroundReady,
                    context.securelyUnlocked(), source, command, approved)) return
            when (action) {
                PreWarmScheduler.ACTION_TIMER,
                PreWarmScheduler.ACTION_SCHEDULE -> handleClimateSchedule(appCtx, action, intent)
                PreWarmScheduler.ACTION_EXTEND_CLIMATE -> handleExtendClimate(appCtx, intent)
                PreWarmScheduler.ACTION_TRIP_BOOST_REVERT -> handleTripBoostRevert(appCtx)
                PreWarmScheduler.ACTION_WALKAWAY_CHECK -> handleSecurityCheck(appCtx, intent, checkDoors = true)
                PreWarmScheduler.ACTION_OPENINGS_CHECK -> handleSecurityCheck(appCtx, intent, checkDoors = false)
                PreWarmScheduler.ACTION_PLUGIN_GUARD -> handlePlugInGuard(appCtx)
                PreWarmScheduler.ACTION_WIDGET_COMMAND,
                PreWarmScheduler.ACTION_NOTIFICATION_ACTION -> handleQuickCommand(appCtx, intent)
            }
        } catch (error: Exception) {
            // Never log credentials, VINs, or server response bodies.
            android.util.Log.w("PreWarmReceiver", "Background action interrupted: ${error.javaClass.simpleName}")
            runCatching {
                PreWarmNotifications.post(appCtx, "Vehicle update interrupted", "Check vehicle status before trying again.")
            }
        } finally {
            try {
                WidgetUpdater.refreshAll(appCtx)
            } catch (error: Exception) {
                android.util.Log.w("PreWarmReceiver", "Widget refresh failed: ${error.javaClass.simpleName}")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun matchesCarBluetooth(context: Context, prefs: AppPrefs, intent: Intent): Boolean {
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) return false
        val device = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        } ?: return false
        val addr = try { device.address.orEmpty() } catch (_: SecurityException) { "" }
        val name = try { device.name.orEmpty().uppercase() } catch (_: SecurityException) { "" }
        return if (prefs.carBluetoothAddress.isNotBlank()) {
            addr.equals(prefs.carBluetoothAddress, ignoreCase = true)
        } else {
            GarageBook(context).service(context.carKey) == Service.GENESIS &&
                GarageBook(context).keys().size == 1 && (name.contains("GENESIS") || name.contains("GV70") || name.contains("GV60") || name.contains("GV80") || name.contains("G70") || name.contains("G80") || name.contains("G90"))
        }
    }

    private fun handleBluetoothDisconnect(context: Context, intent: Intent) {
        val prefs = Vault(context).loadPrefs()
        if (!prefs.anyWalkAwayEnabled) return
        if (matchesCarBluetooth(context, prefs, intent)) {
            PreWarmScheduler.scheduleWalkAwayChecks(context, prefs)
        }
    }

    private fun handleBluetoothConnect(context: Context, intent: Intent) {
        val prefs = Vault(context).loadPrefs()
        if (matchesCarBluetooth(context, prefs, intent)) {
            PreWarmScheduler.cancelAllSecurityChecks(context)
            PreWarmNotifications.dismiss(context, PreWarmNotifications.ID_WALKAWAY)
            PreWarmNotifications.dismiss(context, PreWarmNotifications.ID_WALKAWAY_OPENINGS)
        }
    }

    private fun ensurePython(context: Context) {
        if (!Python.isStarted()) Python.start(AndroidPlatform(context))
    }

    private fun isUnplugged(ev: JSONObject?) = when (val plug = ev?.opt("batteryPlugin")) {
        is Boolean -> !plug
        is Number -> plug.toDouble() == 0.0
        else -> false
    }

    private fun updateSnapshotFromStatus(context: Context, vs: JSONObject?, nameOverride: String? = null) {
        if (vs == null) return
        val store = PreWarmStore(context)
        val prev = store.loadWidgetSnapshot()
        val electric = GarageBook(context).enrolledEv(context.carKey)
        val plug = electric != false || GarageBook(context).drive(context.carKey) == Drive.PHEV
        val ev = vs.optJSONObject("evStatus")?.takeIf { plug }
        val bat = ev?.optInt("batteryStatus", -1)?.takeIf { electric != false && it in 0..100 }
            ?: vs.optInt("fuelLevel", -1).takeIf { electric != true && it in 0..100 }
            ?: prev.battery
        val ranges = vs.optJSONObject("evStatus")?.optJSONArray("drvDistance")?.optJSONObject(0)
            ?.optJSONObject("rangeByFuel")
        fun miles(value: JSONObject?) = value?.takeIf { it.optInt("unit", -1) == 3 }
            ?.optInt("value", -1)?.takeIf { it >= 0 }
        val range = if (GarageBook(context).drive(context.carKey).isHybrid) {
            miles(ranges?.optJSONObject("gasModeRange")) ?: miles(vs.optJSONObject("dte"))
                ?.takeIf { ranges?.has("evModeRange") != true && ranges?.has("totalAvailableRange") != true }
        } else {
            miles(ranges?.optJSONObject("evModeRange")).takeUnless { electric == false }
                ?: miles(vs.optJSONObject("dte")) ?: prev.rangeMiles
        }
        val charging = plug && (ev?.optBoolean("batteryCharge", prev.charging) ?: prev.charging)
        val unplugged = isUnplugged(ev)
        val climateOn = vs.optBoolean("airCtrlOn", prev.climateOn)
        val observed = runCatching { java.time.Instant.parse(vs.optString("dateTime")) }.getOrNull()
        val draining = plug && !charging && unplugged && vs.opt("airCtrlOn") == true &&
            org.opengenesis.core.isFreshObservation(observed, java.time.Instant.now())
        val locked = vs.opt("doorLock") as? Boolean ?: prev.locked
        val b12 = vs.optJSONObject("battery")?.optInt("batSoc", -1)?.takeIf { it in 0..100 } ?: prev.battery12v

        var acLimit = prev.acLimit.takeUnless { electric == false }
        val tList = ev?.optJSONObject("reservChargeInfos")?.optJSONArray("targetSOClist")
        if (tList != null) {
            for (i in 0 until tList.length()) {
                val item = tList.optJSONObject(i) ?: continue
                if (item.optInt("plugType", -1) == 1) {
                    val v = item.optInt("targetSOClevel", -1)
                    if (v in 50..100) acLimit = v
                }
            }
        }
        store.saveWidgetSnapshot(
            prev.copy(
                vehicleName = nameOverride ?: prev.vehicleName,
                rangeMiles = range,
                battery = bat,
                traction = if (electric == false) vs.optJSONObject("evStatus")?.optInt("batteryStatus", -1)
                    ?.takeIf { it in 0..100 } ?: prev.traction else null,
                acLimit = acLimit,
                charging = charging,
                draining = draining,
                locked = locked,
                climateOn = climateOn,
                observedMs = System.currentTimeMillis(),
                battery12v = b12
            )
        )

        // Passive Vehicle Health alerts (checked during normal syncs & existing guards — zero extra wakes)
        val prefs = Vault(context).loadPrefs()
        val nowMs = System.currentTimeMillis()

        // 1. 12V Battery Guard alert (at most once per 12h)
        if (prefs.guard12v && b12 != null && b12 < prefs.guard12vThreshold &&
            nowMs - store.last12vAlertMs() > 12 * 3600_000L
        ) {
            store.mark12vAlertNow()
            val body = if (prefs.guard12vAutoPause) {
                "Background guards paused to protect your vehicle's 12V battery."
            } else {
                "Auxiliary battery dropped below ${prefs.guard12vThreshold}%."
            }
            PreWarmNotifications.post(
                context,
                "12V auxiliary battery low ($b12%)",
                body,
                PreWarmNotifications.ID_GUARD_12V
            )
        }

        // 2. Low tire pressure warning (real tirePressureLamp flags · 24h cooldown)
        if (prefs.notifyTpms && nowMs - store.lastTpmsAlertMs() > 24 * 3600_000L) {
            val tl = vs.optJSONObject("tirePressureLamp")
            if (tl != null) {
                val anyWarn = listOf(
                    "tirePressureWarningLampAll", "tirePressureLampAll",
                    "tirePressureWarningLampFrontLeft", "tirePressureLampFL",
                    "tirePressureWarningLampFrontRight", "tirePressureLampFR",
                    "tirePressureWarningLampRearLeft", "tirePressureLampRL",
                    "tirePressureWarningLampRearRight", "tirePressureLampRR"
                ).any { key ->
                    val raw = tl.opt(key)
                    raw == true || (raw is Number && raw.toInt() > 0)
                }
                if (anyWarn) {
                    store.markTpmsAlertNow()
                    PreWarmNotifications.post(
                        context,
                        "Tire pressure warning",
                        "One or more tires reported a TPMS warning lamp.",
                        PreWarmNotifications.ID_HEALTH_TPMS
                    )
                }
            }
        }

        // 3. Key fob & fluids low (real washerFluidStatus, breakOilStatus, smartKeyBatteryWarning · 24h cooldown)
        if (prefs.notifyFluidsFob && nowMs - store.lastFluidsFobAlertMs() > 24 * 3600_000L) {
            val healthNotes = buildList {
                if (vs.optBoolean("washerFluidStatus", false) || vs.optInt("washerFluidStatus", 0) > 0) add("washer fluid low")
                if (vs.optBoolean("breakOilStatus", false) || vs.optInt("breakOilStatus", 0) > 0) add("brake fluid warning")
                if (vs.optBoolean("smartKeyBatteryWarning", false) || vs.optInt("smartKeyBatteryWarning", 0) > 0) add("key fob battery low")
            }
            if (healthNotes.isNotEmpty()) {
                store.markFluidsFobAlertNow()
                PreWarmNotifications.post(
                    context,
                    "Vehicle health reminder",
                    healthNotes.joinToString(" · ").replaceFirstChar { it.uppercase() },
                    PreWarmNotifications.ID_HEALTH_FLUIDS
                )
            }
        }
    }

    private fun is12vGuarded(context: Context, prefs: AppPrefs): Boolean {
        if (!prefs.guard12v || !prefs.guard12vAutoPause) return false
        val b12 = PreWarmStore(context).loadWidgetSnapshot().battery12v ?: return false
        return b12 < prefs.guard12vThreshold
    }

    private fun handleClimateSchedule(context: Context, action: String, intent: Intent) {
        val store = PreWarmStore(context)
        val vault = Vault(context)
        val prefs = vault.loadPrefs()
        val expectedMs = intent.getLongExtra(PreWarmScheduler.EXTRA_EXPECTED_MS, 0L)
        val presetId = intent.getStringExtra(PreWarmScheduler.EXTRA_PRESET_ID) ?: return
        val scheduleId = intent.getStringExtra(PreWarmScheduler.EXTRA_ID)
        if (expectedMs <= 0L || expectedMs > System.currentTimeMillis()) return

        val timer = if (action == PreWarmScheduler.ACTION_TIMER) {
            store.consumeTimer(expectedMs, presetId) ?: return
        } else {
            if (scheduleId == null) return
            val schedules = store.loadSchedules()
            val expected = java.time.Instant.ofEpochMilli(expectedMs).atZone(java.time.ZoneId.systemDefault())
            if (schedules.none { it.id == scheduleId && it.matchesAlarm(expected, presetId) }) return
            val updated = schedules.map { s ->
                if (s.id == scheduleId && !s.rule.repeats(s.days) &&
                    (s.rule.added.isEmpty() || s.nextTrigger(expected) == null)) s.copy(enabled = false) else s
            }
            store.saveSchedules(updated)
            null
        }

        if (System.currentTimeMillis() - expectedMs > 15 * 60_000L) {
            if (prefs.scheduleAlerts) {
                PreWarmNotifications.post(context, "Pre-Warm skipped", "Scheduled start window expired.")
            }
            return
        }

        val preset = if (timer != null && presetId == CURRENT_CLIMATE_TIMER_ID) {
            timer.climate?.let { ClimatePreset(presetId, "Current climate", it) }
        } else {
            store.loadPresets().firstOrNull { it.id == presetId }
        }
        if (preset == null) {
            if (prefs.scheduleAlerts) {
                PreWarmNotifications.post(context, "Pre-Warm skipped", "The selected preset no longer exists.")
            }
            return
        }
        val creds = vault.loadBackgroundCredentials()
        if (creds == null) {
            if (prefs.scheduleAlerts) {
                PreWarmNotifications.post(context, "Pre-Warm paused", "Save credentials to run schedules.")
            }
            return
        }

        val c = backgroundClimate(context, preset.climate) ?: return

        val resultJson = try {
            ensurePython(context)
            val raw = runBackground(context, creds,
                "run_scheduled_climate",
                creds.email, creds.password, creds.pin, context.carKey,
                c.temperature, c.defrost, c.rearMirrorDefrost, c.steeringWheelHeat,
                c.seats.joinToString("")
            ) ?: return
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject().put("status", "FAILED").put("message", "Could not reach vehicle service.")
        }

        updateSnapshotFromStatus(context, resultJson.optJSONObject("vehicleStatus"))
        val status = resultJson.optString("status", "FAILED")
        if (status == "CONFIRMED") {
            val nowMs = System.currentTimeMillis()
            val session = ClimateSessionState(
                confirmedAtMs = nowMs,
                temperature = c.temperature,
                defrost = c.defrost,
                rearMirrorDefrost = c.rearMirrorDefrost,
                steeringWheelHeat = c.steeringWheelHeat,
                seats = c.seats,
                extendedArmed = c.extended,
                extensionRunning = false,
                maxedOut = false
            )
            store.saveClimateSession(session)
            if (c.extended) {
                PreWarmScheduler.scheduleExtension(context, nowMs + 635_000L, isRetry = false)
            }
            PreWarmNotifications.updateLiveClimate(context, session)
        }

        if (prefs.scheduleAlerts) {
            val units = Vault(context.applicationContext).loadPrefs().units
            val message = resultJson.optString("message", "")
            val title = when (status) {
                "CONFIRMED" -> "${preset.name} active · ${units.formatTempWithUnit(c.temperature)}"
                "SUBMITTED" -> "${preset.name} sent · ${units.formatTempWithUnit(c.temperature)}"
                else -> "${preset.name} failed"
            }
            PreWarmNotifications.post(context, title, message)
        }
    }

    private fun handleExtendClimate(context: Context, intent: Intent) {
        val store = PreWarmStore(context)
        val vault = Vault(context)
        val creds = vault.loadBackgroundCredentials() ?: return
        val storedSession = store.loadClimateSession() ?: return
        val safeClimate = backgroundClimate(context, storedSession.toClimate()) ?: return
        val session = storedSession.copy(
            rearMirrorDefrost = safeClimate.rearMirrorDefrost,
            steeringWheelHeat = safeClimate.steeringWheelHeat,
            seats = safeClimate.seats
        )
        if (!session.extendedArmed || session.maxedOut) return
        val isRetry = intent.getBooleanExtra(PreWarmScheduler.EXTRA_RETRY, false)

        val resultJson = try {
            ensurePython(context)
            val raw = runBackground(context, creds,
                "run_extended_climate",
                creds.email, creds.password, creds.pin, context.carKey,
                session.temperature, session.defrost, session.rearMirrorDefrost,
                session.steeringWheelHeat, session.seats.joinToString("")
            ) ?: return
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject().put("status", "FAILED").put("message", "Could not extend climate.")
        }

        when (resultJson.optString("status", "FAILED")) {
            "STILL_RUNNING" -> {
                if (!isRetry) {
                    PreWarmScheduler.scheduleExtension(context, System.currentTimeMillis() + 45_000L, isRetry = true)
                }
            }
            "CONFIRMED" -> {
                val next = session.copy(
                    confirmedAtMs = System.currentTimeMillis(),
                    extendedArmed = false,
                    extensionRunning = true,
                    maxedOut = true
                )
                store.saveClimateSession(next)
            }
            "ABORTED_DRIVING", "ABORTED_LOW_BATTERY" -> {
                store.clearClimateSession()
            }
            else -> {
                store.saveClimateSession(session.copy(extendedArmed = false))
            }
        }
    }

    private fun handleTripBoostRevert(context: Context) {
        val store = PreWarmStore(context)
        val boost = store.loadTripBoost()
        if (!boost.active) return
        val confirmed = try {
            val creds = requireNotNull(Vault(context).loadBackgroundCredentials())
            ensurePython(context)
            val result = runBackground(context, creds,
                "run_quick_action",
                creds.email, creds.password, creds.pin, context.carKey,
                "CHARGE_LIMIT", boost.revertAcLimit, boost.revertDcLimit, false
            ) ?: return
            JSONObject(result).optString("status") == "CONFIRMED"
        } catch (_: Exception) {
            false
        }
        if (confirmed) {
            store.saveTripBoost(TripBoostState(active = false))
            PreWarmNotifications.post(context, "Trip Boost complete", "AC charge limit reverted to ${boost.revertAcLimit}%.")
        } else {
            PreWarmNotifications.post(context, "Trip Boost reset unconfirmed", "Check your charge limits in OpenGenesis.")
        }
    }

    private fun handleSecurityCheck(context: Context, intent: Intent, checkDoors: Boolean) {
        val vault = Vault(context)
        val prefs = vault.loadPrefs()
        if (is12vGuarded(context, prefs)) return
        val attempt = intent.getIntExtra(PreWarmScheduler.EXTRA_ATTEMPT, 1).coerceIn(1, 3)
        val includeOpenings = !checkDoors || intent.getBooleanExtra(PreWarmScheduler.EXTRA_INCLUDE_OPENINGS, false)
        val includeLowEnergy = intent.getBooleanExtra(PreWarmScheduler.EXTRA_INCLUDE_LOW_ENERGY, false)

        val wantDoors = checkDoors && prefs.doorUnlockAlert
        val wantOpenings = includeOpenings && prefs.windowOpenAlert && (prefs.alertWindows || prefs.alertTailgate)
        val wantLowEnergy = includeLowEnergy && prefs.walkAwayLowEnergy && attempt == 1
        if (!wantDoors && !wantOpenings && !wantLowEnergy) return

        val creds = vault.loadBackgroundCredentials() ?: return
        val resultJson = try {
            ensurePython(context)
            // live = false strictly reads Genesis cloud cache (0 vehicle wakes)
            val raw = runBackground(context, creds,
                "run_quick_action",
                creds.email, creds.password, creds.pin, context.carKey,
                "STATUS_CHECK", 80, 90, false
            ) ?: return
            JSONObject(raw)
        } catch (_: Exception) {
            return
        }
        val vs = resultJson.optJSONObject("vehicleStatus") ?: return
        updateSnapshotFromStatus(context, vs, resultJson.optString("vehicleName").takeIf { it.isNotBlank() })

        val unlocked = vs.has("doorLock") && !vs.optBoolean("doorLock", true)
        val win = vs.optJSONObject("windowOpen")
        val anyWindowOpen = openWindowFlags { key -> win?.opt(key)?.toString() }.any { it }
        val doorObj = vs.optJSONObject("doorOpen")
        val anyDoorAjar = doorObj != null && listOf("frontLeft", "frontRight", "backLeft", "backRight")
            .any { doorObj.optBoolean(it, false) || doorObj.optInt(it, 0) > 0 }
        val trunkOpen = vs.optBoolean("trunkOpen", false) || vs.optInt("trunkOpen", 0) > 0
        val hoodOpen = vs.optBoolean("hoodOpen", false) || vs.optInt("hoodOpen", 0) > 0

        val doorIssues = buildList {
            if (wantDoors && unlocked) add("doors unlocked")
        }
        val openingIssues = buildList {
            if (wantOpenings && prefs.alertWindows && anyWindowOpen) add("window open")
            if (wantOpenings && prefs.alertTailgate && anyDoorAjar) add("door ajar")
            if (wantOpenings && prefs.alertTailgate && trunkOpen) add("tailgate open")
            if (wantOpenings && prefs.alertTailgate && hoodOpen) add("hood open")
        }

        if (doorIssues.isNotEmpty() || openingIssues.isNotEmpty()) {
            val combined = doorIssues + openingIssues
            val canRepeatDoor = doorIssues.isNotEmpty() && prefs.doorUnlockRepeat && attempt < 3
            val canRepeatOpen = openingIssues.isNotEmpty() && prefs.windowOpenRepeat && attempt < 3
            val isFinal = (doorIssues.isNotEmpty() && prefs.doorUnlockRepeat && attempt >= 3) ||
                (openingIssues.isNotEmpty() && prefs.windowOpenRepeat && attempt >= 3)
            val detail = combined.joinToString(" · ").replaceFirstChar { it.uppercase() } +
                if (isFinal) " · Reminders paused" else ""
            val title = if (doorIssues.isNotEmpty() && openingIssues.isEmpty()) "Doors left unlocked"
            else if (openingIssues.isNotEmpty() && doorIssues.isEmpty()) "Check windows & openings"
            else "Check your Genesis"

            PreWarmNotifications.postWalkAwayAlert(
                context = context,
                title = title,
                body = detail,
                offerLock = unlocked,
                notificationId = if (checkDoors) PreWarmNotifications.ID_WALKAWAY else PreWarmNotifications.ID_WALKAWAY_OPENINGS,
                ignoreCmd = if (checkDoors) "IGNORE_DOORS" else "IGNORE_OPENINGS"
            )

            // Bounded repeat (max 3 cached cloud checks total)
            if (checkDoors && canRepeatDoor) {
                val delayMs = sanitizeReminderInterval(prefs.doorUnlockDelayMin) * 60_000L
                PreWarmScheduler.scheduleWalkAwayCheck(
                    context,
                    delayMs = delayMs,
                    attempt = attempt + 1,
                    includeOpenings = canRepeatOpen && prefs.doorUnlockDelayMin == prefs.windowOpenDelayMin,
                    includeLowEnergy = false
                )
            } else if (!checkDoors && canRepeatOpen) {
                val delayMs = sanitizeReminderInterval(prefs.windowOpenDelayMin) * 60_000L
                PreWarmScheduler.scheduleOpeningsCheck(
                    context,
                    delayMs = delayMs,
                    attempt = attempt + 1,
                    includeLowEnergy = false
                )
            } else if (checkDoors && canRepeatOpen && !canRepeatDoor) {
                val delayMs = sanitizeReminderInterval(prefs.windowOpenDelayMin) * 60_000L
                PreWarmScheduler.scheduleOpeningsCheck(
                    context,
                    delayMs = delayMs,
                    attempt = attempt + 1,
                    includeLowEnergy = false
                )
            }
        }

        if (wantLowEnergy) {
            val ev = vs.optJSONObject("evStatus")
            val drive = GarageBook(context).drive(context.carKey)
            val low = drive.lowEnergyLabels(vs.optInt("fuelLevel", -1), ev?.optInt("batteryStatus", -1))
            if (low.isNotEmpty()) {
                PreWarmNotifications.post(
                    context,
                    low.joinToString(" · "),
                    "Parked below 20%.",
                    PreWarmNotifications.ID_PLUGIN
                )
            }
        }
    }

    private fun handlePlugInGuard(context: Context) {
        val vault = Vault(context)
        val prefs = vault.loadPrefs()
        PreWarmScheduler.syncPlugInGuard(context, prefs)
        if (!prefs.plugInAlert || is12vGuarded(context, prefs)) return
        val book = GarageBook(context)
        if (book.drive(context.carKey) != Drive.PHEV && book.enrolledEv(context.carKey) != true) return
        val creds = vault.loadBackgroundCredentials() ?: return
        val resultJson = try {
            ensurePython(context)
            val raw = runBackground(context, creds,
                "run_quick_action",
                creds.email, creds.password, creds.pin, context.carKey,
                "STATUS_CHECK", 80, 90, false
            ) ?: return
            JSONObject(raw)
        } catch (_: Exception) {
            return
        }
        val vs = resultJson.optJSONObject("vehicleStatus") ?: return
        updateSnapshotFromStatus(context, vs, resultJson.optString("vehicleName").takeIf { it.isNotBlank() })
        val ev = vs.optJSONObject("evStatus") ?: return
        val bat = ev.optInt("batteryStatus", -1).takeIf { it in 0..100 } ?: return
        val unplugged = isUnplugged(ev)
        val anyThreshold = prefs.plugInThreshold > 90
        val belowThreshold = anyThreshold || bat in 0 until prefs.plugInThreshold
        if (unplugged && belowThreshold) {
            val body = if (anyThreshold) "Your vehicle is unplugged at $bat%."
            else "Your vehicle is unplugged below ${prefs.plugInThreshold}%."
            PreWarmNotifications.post(
                context,
                "Plug in reminder · $bat%",
                body,
                PreWarmNotifications.ID_PLUGIN
            )
        }
    }

    private fun handleQuickCommand(context: Context, intent: Intent) {
        val cmd = intent.getStringExtra(PreWarmScheduler.EXTRA_CMD) ?: return
        if (cmd == "IGNORE_DOORS") {
            PreWarmScheduler.cancelDoorCheck(context)
            PreWarmNotifications.dismiss(context, PreWarmNotifications.ID_WALKAWAY)
            return
        }
        if (cmd == "IGNORE_OPENINGS") {
            PreWarmScheduler.cancelOpeningsCheck(context)
            PreWarmNotifications.dismiss(context, PreWarmNotifications.ID_WALKAWAY_OPENINGS)
            return
        }
        val store = PreWarmStore(context)
        val vault = Vault(context)
        val prefs = vault.loadPrefs()
        val creds = vault.loadBackgroundCredentials()
        if (creds == null) {
            PreWarmNotifications.post(context, "Sign in required", "Open OpenGenesis and save credentials for widget actions.")
            return
        }
        ensurePython(context)
        // Python startup can take time. Recheck the device before dispatch.
        if (!context.securelyUnlocked()) return
        fun confirmed(result: JSONObject): Boolean {
            if (result.optString("status") == "CONFIRMED") return true
            PreWarmNotifications.post(context, "Command unconfirmed", "Check vehicle status before trying again.")
            return false
        }
        when (cmd) {
            "LOCK", "LOCK_NOW" -> {
                val res = JSONObject(runBackground(context, creds, "run_quick_action", creds.email, creds.password, creds.pin, context.carKey, "LOCK", 80, 90, false) ?: return)
                val snap = store.loadWidgetSnapshot()
                if (confirmed(res)) {
                    PreWarmScheduler.cancelDoorCheck(context)
                    PreWarmNotifications.dismiss(context, PreWarmNotifications.ID_WALKAWAY)
                    store.saveWidgetSnapshot(snap.copy(locked = true, observedMs = System.currentTimeMillis()))
                    if (cmd == "LOCK_NOW" || prefs.notifyWidgetConfirm) {
                        PreWarmNotifications.post(context, "Doors locked", res.optString("message", ""))
                    }
                }
            }
            "STOP_CLIMATE" -> {
                val res = JSONObject(runBackground(context, creds, "run_quick_action", creds.email, creds.password, creds.pin, context.carKey, "STOP", 80, 90, false) ?: return)
                if (confirmed(res)) {
                    store.clearClimateSession()
                    PreWarmNotifications.updateLiveClimate(context, null)
                    val snap = store.loadWidgetSnapshot()
                    store.saveWidgetSnapshot(snap.copy(climateOn = false, draining = false, observedMs = System.currentTimeMillis()))
                }
            }
            "STOP_CHARGE" -> {
                val res = JSONObject(runBackground(context, creds, "run_quick_action", creds.email, creds.password, creds.pin, context.carKey, "CHARGE_STOP", 80, 90, false) ?: return)
                if (confirmed(res)) {
                    PreWarmNotifications.updateLiveCharging(context, null)
                    val snap = store.loadWidgetSnapshot()
                    store.saveWidgetSnapshot(snap.copy(charging = false, observedMs = System.currentTimeMillis()))
                }
            }
            "EXTEND" -> {
                val session = store.loadClimateSession() ?: return
                if (!session.extendedArmed && !session.maxedOut) {
                    val armed = session.copy(extendedArmed = true)
                    store.saveClimateSession(armed)
                    val triggerAt = (session.confirmedAtMs + 635_000L).coerceAtLeast(System.currentTimeMillis() + 5_000L)
                    PreWarmScheduler.scheduleExtension(context, triggerAt, isRetry = false)
                    PreWarmNotifications.updateLiveClimate(context, armed)
                }
            }
            "CLIMATE_TOGGLE", "WARMUP_PRESET" -> {
                val snap = store.loadWidgetSnapshot()
                if (cmd == "CLIMATE_TOGGLE" && snap.climateOn) {
                    val res = JSONObject(runBackground(context, creds, "run_quick_action", creds.email, creds.password, creds.pin, context.carKey, "STOP", 80, 90, false) ?: return)
                    if (confirmed(res)) {
                        store.clearClimateSession()
                        PreWarmNotifications.updateLiveClimate(context, null)
                        store.saveWidgetSnapshot(snap.copy(climateOn = false, draining = false, observedMs = System.currentTimeMillis()))
                    }
                } else {
                    val preset = store.loadPresets().first()
                    val c = backgroundClimate(context, preset.climate) ?: return
                    val res = JSONObject(
                        runBackground(context, creds,
                            "run_scheduled_climate",
                            creds.email, creds.password, creds.pin, context.carKey,
                            c.temperature, c.defrost, c.rearMirrorDefrost, c.steeringWheelHeat,
                            c.seats.joinToString("")
                        ) ?: return
                    )
                    updateSnapshotFromStatus(context, res.optJSONObject("vehicleStatus"))
                    if (confirmed(res)) {
                        val nowMs = System.currentTimeMillis()
                        val session = ClimateSessionState(
                            confirmedAtMs = nowMs,
                            temperature = c.temperature,
                            defrost = c.defrost,
                            rearMirrorDefrost = c.rearMirrorDefrost,
                            steeringWheelHeat = c.steeringWheelHeat,
                            seats = c.seats,
                            extendedArmed = c.extended
                        )
                        store.saveClimateSession(session)
                        if (c.extended) PreWarmScheduler.scheduleExtension(context, nowMs + 635_000L, isRetry = false)
                        PreWarmNotifications.updateLiveClimate(context, session)
                        val latestSnap = store.loadWidgetSnapshot()
                        store.saveWidgetSnapshot(latestSnap.copy(climateOn = true, climateTempF = c.temperature, observedMs = nowMs))
                        if (prefs.notifyWidgetConfirm) {
                            val units = Vault(context.applicationContext).loadPrefs().units
                            PreWarmNotifications.post(context, "${preset.name} started · ${units.formatTempWithUnit(c.temperature)}", "Cabin conditioning active.")
                        }
                    }
                }
            }
        }
    }
}
