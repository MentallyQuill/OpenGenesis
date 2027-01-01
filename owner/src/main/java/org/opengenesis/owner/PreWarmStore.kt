package org.opengenesis.owner

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.opengenesis.core.*
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

internal const val CURRENT_CLIMATE_TIMER_ID = "__current_climate__"

internal data class ClimateSessionState(
    val confirmedAtMs: Long,
    val temperature: Int = 72,
    val defrost: Boolean = false,
    val rearMirrorDefrost: Boolean = false,
    val steeringWheelHeat: Boolean = false,
    val seats: List<Int> = List(4) { 2 },
    val extendedArmed: Boolean = false,
    val extensionRunning: Boolean = false,
    val maxedOut: Boolean = false
) {
    fun durationSeconds(): Long = 600L

    fun remainingSeconds(nowMs: Long): Long {
        if (confirmedAtMs <= 0L) return 0L
        val elapsed = ((nowMs - confirmedAtMs) / 1000L).coerceAtLeast(0L)
        return (durationSeconds() - elapsed).coerceAtLeast(0L)
    }

    fun progressFraction(nowMs: Long): Float =
        (remainingSeconds(nowMs).toFloat() / durationSeconds().toFloat()).coerceIn(0f, 1f)

    fun toClimate(): Climate = Climate(
        temperature = temperature.coerceIn(62, 82),
        defrost = defrost,
        seats = if (seats.size == 4) seats.map { if (it == 2 || it == 6 || it == 7 || it == 8) it else 2 } else List(4) { 2 },
        rearMirrorDefrost = rearMirrorDefrost,
        steeringWheelHeat = steeringWheelHeat,
        extended = extendedArmed
    )
}

internal data class TripBoostState(
    val active: Boolean = false,
    val revertAcLimit: Int = 80,
    val revertDcLimit: Int = 90,
    val revertAtMs: Long = 0L
)

internal data class WidgetSnapshot(
    val vehicleName: String = "GV70 EV",
    val rangeMiles: Int? = null,
    val battery: Int? = null,
    val traction: Int? = null,
    val acLimit: Int? = null,
    val charging: Boolean = false,
    val draining: Boolean = false,
    val locked: Boolean? = null,
    val climateOn: Boolean = false,
    val climateTempF: Int? = null,
    val observedMs: Long = 0L,
    val battery12v: Int? = null
) {
    fun isLowEnergy(): Boolean =
        (battery != null && battery <= 20) || (rangeMiles != null && rangeMiles <= 45)
}

internal class PreWarmStore(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("open_genesis_prewarm" + context.carKey, Context.MODE_PRIVATE)

    fun saveManualClimate(climate: Climate) {
        prefs.edit().putString("manualClimate", climate.encode()).apply()
    }

    fun loadManualClimate(controls: Controls): Climate {
        val saved = prefs.getString("manualClimate", null) ?: return Climate()
        return Climate.restore(saved, List(4) { listOf(6, 7, 8) })?.sanitizeFor(controls) ?: Climate()
    }

    fun loadPresets(): List<ClimatePreset> {
        val raw = prefs.getString(KEY_PRESETS, null) ?: return ClimatePreset.defaults().also { savePresets(it) }
        return try {
            val arr = JSONArray(raw)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val seatsArr = o.optJSONArray("seats")
                    val seats = List(4) { idx ->
                        val v = seatsArr?.optInt(idx, 2) ?: 2
                        if (v in listOf(2, 6, 7, 8)) v else 2
                    }
                    add(
                        ClimatePreset(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            climate = Climate(
                                temperature = o.optInt("temp", 72).coerceIn(62, 82),
                                defrost = o.optBoolean("defrost", false),
                                seats = seats,
                                rearMirrorDefrost = o.optBoolean("rear", false),
                                steeringWheelHeat = o.optBoolean("wheel", false),
                                extended = o.optBoolean("extended", false)
                            ),
                            delayMinutes = o.optInt("delayMin", 0).coerceIn(0, 120)
                        )
                    )
                }
            }
            list.ifEmpty { ClimatePreset.defaults() }
        } catch (_: Exception) {
            ClimatePreset.defaults()
        }
    }

    fun savePresets(presets: List<ClimatePreset>) {
        val arr = JSONArray()
        for (p in presets) {
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("temp", p.climate.temperature)
                put("defrost", p.climate.defrost)
                put("rear", p.climate.rearMirrorDefrost)
                put("wheel", p.climate.steeringWheelHeat)
                put("extended", p.climate.extended)
                put("seats", JSONArray(p.climate.seats))
                put("delayMin", p.delayMinutes.coerceIn(0, 120))
            })
        }
        prefs.edit().putString(KEY_PRESETS, arr.toString()).apply()
    }

    fun loadHomePresetSlots(presets: List<ClimatePreset>): List<String?> {
        val validIds = presets.map { it.id }.toSet()
        val raw = prefs.getString(KEY_HOME_PRESET_SLOTS, null)
            ?: return List(4) { idx -> if (idx < 2) presets.getOrNull(idx)?.id else null }
        return try {
            val arr = JSONArray(raw)
            val seen = mutableSetOf<String>()
            List(4) { idx ->
                val id = if (idx < arr.length() && !arr.isNull(idx)) arr.optString(idx, "").takeIf { it.isNotBlank() } else null
                if (id != null && id in validIds && seen.add(id)) id else null
            }
        } catch (_: Exception) {
            List(4) { idx -> if (idx < 2) presets.getOrNull(idx)?.id else null }
        }
    }

    fun saveHomePresetSlots(slots: List<String?>) {
        val arr = JSONArray()
        for (i in 0 until 4) {
            val id = slots.getOrNull(i)
            if (id.isNullOrBlank()) arr.put(JSONObject.NULL) else arr.put(id)
        }
        prefs.edit().putString(KEY_HOME_PRESET_SLOTS, arr.toString()).apply()
    }

    fun loadSchedules(): List<WeeklySchedule> {
        val raw = prefs.getString(KEY_SCHEDULES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val daysArr = o.optJSONArray("days")
                    val days = buildSet {
                        if (daysArr != null) {
                            for (j in 0 until daysArr.length()) {
                                val d = daysArr.optInt(j, -1)
                                if (d in 0..6) add(d)
                            }
                        }
                    }
                    add(
                        WeeklySchedule(
                            id = o.getString("id"),
                            hour24 = o.optInt("hour", 7).coerceIn(0, 23),
                            minute = o.optInt("minute", 0).coerceIn(0, 59),
                            days = days,
                            presetId = o.optString("presetId", "warmup"),
                            enabled = o.optBoolean("enabled", true),
                            rule = o.readCalendarRule()
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveSchedules(schedules: List<WeeklySchedule>) {
        val retainedIds = schedules.mapTo(mutableSetOf()) { it.id }
        val removed = loadSchedules().filterNot { it.id in retainedIds }
        val arr = JSONArray()
        for (s in schedules) {
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("hour", s.hour24)
                put("minute", s.minute)
                put("days", JSONArray(s.days.sorted()))
                put("frequency", s.rule.frequency.name)
                put("anchor", s.rule.anchor)
                put("weeks", JSONArray(s.rule.weeks.sorted()))
                s.rule.alternating?.let { put("alternating", JSONArray(it.sorted())) }
                s.rule.monthly?.let { put("monthly", JSONArray(it.sorted())) }
                put("byDate", s.rule.byDate)
                put("monthDates", JSONArray(s.rule.dates.sorted()))
                put("lastDay", s.rule.lastDay)
                put("added", JSONArray(s.rule.added.sorted()))
                put("skipped", JSONArray(s.rule.skipped.sorted()))
                put("presetId", s.presetId)
                put("enabled", s.enabled)
            })
        }
        prefs.edit().putString(KEY_SCHEDULES, arr.toString()).apply()
        removed.forEach { PreWarmScheduler.cancelSchedule(context, it) }
        PreWarmScheduler.syncAll(context)
    }

    // UI reads must not consume a due timer while its broadcast is in flight.
    fun loadTimer(includeExpired: Boolean = false): CountdownTimer? = synchronized(timerLock) {
        val target = prefs.getLong(KEY_TIMER_TARGET, 0L)
        if (target <= 0L) return null
        val climate = prefs.getString(KEY_TIMER_CLIMATE, null)?.let {
            Climate.restore(it, List(4) { listOf(6, 7, 8) })
        }
        val timer = CountdownTimer(
            targetEpochMs = target,
            durationMinutes = prefs.getInt(KEY_TIMER_MINS, 30),
            presetId = prefs.getString(KEY_TIMER_PRESET, "warmup") ?: "warmup",
            climate = climate
        )
        timer.takeIf { includeExpired || it.isActiveAt(Instant.now()) }
    }

    fun consumeTimer(target: Long, preset: String): CountdownTimer? = synchronized(timerLock) {
        val timer = loadTimer(includeExpired = true) ?: return null
        if (!timer.matchesAlarm(target, preset)) return null
        clearTimer()
        timer
    }

    fun saveTimer(timer: CountdownTimer) = synchronized(timerLock) {
        val editor = prefs.edit()
            .putLong(KEY_TIMER_TARGET, timer.targetEpochMs)
            .putInt(KEY_TIMER_MINS, timer.durationMinutes)
            .putString(KEY_TIMER_PRESET, timer.presetId)
        val climate = timer.climate
        if (climate != null) editor.putString(KEY_TIMER_CLIMATE, climate.encode())
        else editor.remove(KEY_TIMER_CLIMATE)
        editor.apply()
        PreWarmScheduler.syncAll(context)
    }

    fun clearTimer() = synchronized(timerLock) {
        prefs.edit()
            .remove(KEY_TIMER_TARGET)
            .remove(KEY_TIMER_MINS)
            .remove(KEY_TIMER_PRESET)
            .remove(KEY_TIMER_CLIMATE)
            .apply()
        PreWarmScheduler.cancelTimer(context)
    }

    fun loadClimateSession(): ClimateSessionState? {
        val raw = prefs.getString(KEY_CLIMATE_SESSION, null) ?: return null
        return try {
            val o = JSONObject(raw)
            val confirmedAt = o.optLong("confirmedAtMs", 0L)
            if (confirmedAt <= 0L) return null
            val ageMs = System.currentTimeMillis() - confirmedAt
            // Keep session for up to 25 minutes so extension transition & maxed banner survive smoothly
            if (ageMs > 25 * 60_000L) {
                clearClimateSession()
                return null
            }
            val seatsArr = o.optJSONArray("seats")
            val seats = List(4) { idx -> seatsArr?.optInt(idx, 2) ?: 2 }
            ClimateSessionState(
                confirmedAtMs = confirmedAt,
                temperature = o.optInt("temp", 72).coerceIn(62, 82),
                defrost = o.optBoolean("defrost", false),
                rearMirrorDefrost = o.optBoolean("rear", false),
                steeringWheelHeat = o.optBoolean("wheel", false),
                seats = seats,
                extendedArmed = o.optBoolean("extendedArmed", false),
                extensionRunning = o.optBoolean("extensionRunning", false),
                maxedOut = o.optBoolean("maxedOut", false)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveClimateSession(session: ClimateSessionState) {
        val obj = JSONObject().apply {
            put("confirmedAtMs", session.confirmedAtMs)
            put("temp", session.temperature)
            put("defrost", session.defrost)
            put("rear", session.rearMirrorDefrost)
            put("wheel", session.steeringWheelHeat)
            put("seats", JSONArray(session.seats))
            put("extendedArmed", session.extendedArmed)
            put("extensionRunning", session.extensionRunning)
            put("maxedOut", session.maxedOut)
        }
        prefs.edit().putString(KEY_CLIMATE_SESSION, obj.toString()).apply()
    }

    fun clearClimateSession() {
        prefs.edit().remove(KEY_CLIMATE_SESSION).apply()
        PreWarmScheduler.cancelExtension(context)
    }

    fun loadTripBoost(): TripBoostState {
        val active = prefs.getBoolean(KEY_BOOST_ACTIVE, false)
        val revertAt = prefs.getLong(KEY_BOOST_REVERT_AT, 0L)
        if (!active || (revertAt > 0L && System.currentTimeMillis() > revertAt + 12 * 3600_000L)) {
            return TripBoostState()
        }
        return TripBoostState(
            active = true,
            revertAcLimit = prefs.getInt(KEY_BOOST_AC, 80),
            revertDcLimit = prefs.getInt(KEY_BOOST_DC, 90),
            revertAtMs = revertAt
        )
    }

    fun saveTripBoost(state: TripBoostState) {
        prefs.edit()
            .putBoolean(KEY_BOOST_ACTIVE, state.active)
            .putInt(KEY_BOOST_AC, state.revertAcLimit)
            .putInt(KEY_BOOST_DC, state.revertDcLimit)
            .putLong(KEY_BOOST_REVERT_AT, state.revertAtMs)
            .apply()
        if (state.active && state.revertAtMs > System.currentTimeMillis()) {
            PreWarmScheduler.scheduleTripBoostRevert(context, state.revertAtMs)
        } else {
            PreWarmScheduler.cancelTripBoostRevert(context)
        }
    }

    fun loadWidgetSnapshot(): WidgetSnapshot {
        val raw = prefs.getString(KEY_WIDGET_SNAP, null) ?: return WidgetSnapshot()
        return try {
            val o = JSONObject(raw)
            WidgetSnapshot(
                vehicleName = o.optString("name", "GV70 EV"),
                rangeMiles = if (o.has("range") && !o.isNull("range")) o.optInt("range") else null,
                battery = if (o.has("bat") && !o.isNull("bat")) o.optInt("bat") else null,
                traction = o.optInt("traction", -1).takeIf { it in 0..100 },
                acLimit = if (o.has("ac") && !o.isNull("ac")) o.optInt("ac") else null,
                charging = o.optBoolean("charging", false),
                draining = o.optBoolean("draining", false),
                locked = if (o.has("locked") && !o.isNull("locked")) o.optBoolean("locked") else null,
                climateOn = o.optBoolean("climate", false),
                climateTempF = if (o.has("temp") && !o.isNull("temp")) o.optInt("temp") else null,
                observedMs = o.optLong("obs", 0L),
                battery12v = if (o.has("b12") && !o.isNull("b12")) o.optInt("b12") else null
            )
        } catch (_: Exception) {
            WidgetSnapshot()
        }
    }

    fun saveWidgetSnapshot(snap: WidgetSnapshot) {
        val o = JSONObject().apply {
            put("name", snap.vehicleName)
            if (snap.rangeMiles != null) put("range", snap.rangeMiles)
            if (snap.battery != null) put("bat", snap.battery)
            if (snap.traction != null) put("traction", snap.traction)
            if (snap.acLimit != null) put("ac", snap.acLimit)
            put("charging", snap.charging)
            put("draining", snap.draining)
            if (snap.locked != null) put("locked", snap.locked)
            put("climate", snap.climateOn)
            if (snap.climateTempF != null) put("temp", snap.climateTempF)
            put("obs", snap.observedMs)
            if (snap.battery12v != null) put("b12", snap.battery12v)
        }
        prefs.edit().putString(KEY_WIDGET_SNAP, o.toString()).apply()
    }

    fun last12vAlertMs(): Long = prefs.getLong(KEY_LAST_12V_ALERT, 0L)
    fun mark12vAlertNow() { prefs.edit().putLong(KEY_LAST_12V_ALERT, System.currentTimeMillis()).apply() }

    fun lastTpmsAlertMs(): Long = prefs.getLong(KEY_LAST_TPMS_ALERT, 0L)
    fun markTpmsAlertNow() { prefs.edit().putLong(KEY_LAST_TPMS_ALERT, System.currentTimeMillis()).apply() }

    fun lastFluidsFobAlertMs(): Long = prefs.getLong(KEY_LAST_FLUIDS_FOB_ALERT, 0L)
    fun markFluidsFobAlertNow() { prefs.edit().putLong(KEY_LAST_FLUIDS_FOB_ALERT, System.currentTimeMillis()).apply() }

    companion object {
        private val timerLock = Any()
        private const val KEY_PRESETS = "presets_v1"
        private const val KEY_HOME_PRESET_SLOTS = "home_preset_slots_v1"
        private const val KEY_SCHEDULES = "schedules_v1"
        private const val KEY_TIMER_TARGET = "timer_target"
        private const val KEY_TIMER_MINS = "timer_mins"
        private const val KEY_TIMER_PRESET = "timer_preset"
        private const val KEY_TIMER_CLIMATE = "timer_climate"
        private const val KEY_CLIMATE_SESSION = "climate_session_v1"
        private const val KEY_BOOST_ACTIVE = "boost_active"
        private const val KEY_BOOST_AC = "boost_ac"
        private const val KEY_BOOST_DC = "boost_dc"
        private const val KEY_BOOST_REVERT_AT = "boost_revert_at"
        private const val KEY_WIDGET_SNAP = "widget_snap_v1"
        private const val KEY_LAST_12V_ALERT = "last_12v_alert"
        private const val KEY_LAST_TPMS_ALERT = "last_tpms_alert"
        private const val KEY_LAST_FLUIDS_FOB_ALERT = "last_fluids_fob_alert"
    }
}

internal object PreWarmScheduler {
    const val ACTION_TIMER = "org.opengenesis.owner.ACTION_PREWARM_TIMER"
    const val ACTION_SCHEDULE = "org.opengenesis.owner.ACTION_PREWARM_SCHEDULE"
    const val ACTION_EXTEND_CLIMATE = "org.opengenesis.owner.ACTION_EXTEND_CLIMATE"
    const val ACTION_TRIP_BOOST_REVERT = "org.opengenesis.owner.ACTION_TRIP_BOOST_REVERT"
    const val ACTION_WALKAWAY_CHECK = "org.opengenesis.owner.ACTION_WALKAWAY_CHECK"
    const val ACTION_OPENINGS_CHECK = "org.opengenesis.owner.ACTION_OPENINGS_CHECK"
    const val ACTION_PLUGIN_GUARD = "org.opengenesis.owner.ACTION_PLUGIN_GUARD"
    const val ACTION_WIDGET_COMMAND = "org.opengenesis.owner.ACTION_WIDGET_COMMAND"
    const val ACTION_NOTIFICATION_ACTION = "org.opengenesis.owner.ACTION_NOTIFICATION_ACTION"

    const val EXTRA_ID = "id"
    const val EXTRA_PRESET_ID = "preset_id"
    const val EXTRA_EXPECTED_MS = "expected_ms"
    const val EXTRA_RETRY = "retry"
    const val EXTRA_CMD = "cmd"
    const val EXTRA_ATTEMPT = "attempt"
    const val EXTRA_INCLUDE_OPENINGS = "include_openings"
    const val EXTRA_INCLUDE_LOW_ENERGY = "include_low_energy"

    private const val TIMER_REQ_CODE = 1001
    private const val EXTEND_REQ_CODE = 1002
    private const val BOOST_REQ_CODE = 1003
    private const val WALKAWAY_REQ_CODE = 1004
    private const val PLUGIN_REQ_CODE = 1005
    private const val OPENINGS_REQ_CODE = 1006

    private fun alarmManager(context: Context): AlarmManager =
        context.applicationContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun timerIntent(context: Context, presetId: String, expectedMs: Long): PendingIntent {
        val intent = Intent(context.applicationContext, PreWarmReceiver::class.java).apply {
            bindCar(context)
            action = ACTION_TIMER
            putExtra(EXTRA_PRESET_ID, presetId)
            putExtra(EXTRA_EXPECTED_MS, expectedMs)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext, TIMER_REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleIntent(context: Context, schedule: WeeklySchedule, expectedMs: Long): PendingIntent {
        val intent = Intent(context.applicationContext, PreWarmReceiver::class.java).apply {
            bindCar(context)
            data = data?.buildUpon()?.appendPath(schedule.id)?.build()
            action = ACTION_SCHEDULE
            putExtra(EXTRA_ID, schedule.id)
            putExtra(EXTRA_PRESET_ID, schedule.presetId)
            putExtra(EXTRA_EXPECTED_MS, expectedMs)
        }
        val reqCode = 2000 + (schedule.id.hashCode() and 0x7FFF)
        return PendingIntent.getBroadcast(
            context.applicationContext, reqCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun extendIntent(context: Context, isRetry: Boolean): PendingIntent {
        val intent = Intent(context.applicationContext, PreWarmReceiver::class.java).apply {
            bindCar(context)
            action = ACTION_EXTEND_CLIMATE
            putExtra(EXTRA_RETRY, isRetry)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext, EXTEND_REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun boostRevertIntent(context: Context): PendingIntent {
        val intent = Intent(context.applicationContext, PreWarmReceiver::class.java).apply {
            bindCar(context)
            action = ACTION_TRIP_BOOST_REVERT
        }
        return PendingIntent.getBroadcast(
            context.applicationContext, BOOST_REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun walkAwayIntent(
        context: Context,
        attempt: Int = 1,
        includeOpenings: Boolean = false,
        includeLowEnergy: Boolean = false
    ): PendingIntent {
        val intent = Intent(context.applicationContext, PreWarmReceiver::class.java).apply {
            bindCar(context)
            action = ACTION_WALKAWAY_CHECK
            putExtra(EXTRA_ATTEMPT, attempt)
            putExtra(EXTRA_INCLUDE_OPENINGS, includeOpenings)
            putExtra(EXTRA_INCLUDE_LOW_ENERGY, includeLowEnergy)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext, WALKAWAY_REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openingsIntent(
        context: Context,
        attempt: Int = 1,
        includeLowEnergy: Boolean = false
    ): PendingIntent {
        val intent = Intent(context.applicationContext, PreWarmReceiver::class.java).apply {
            bindCar(context)
            action = ACTION_OPENINGS_CHECK
            putExtra(EXTRA_ATTEMPT, attempt)
            putExtra(EXTRA_INCLUDE_LOW_ENERGY, includeLowEnergy)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext, OPENINGS_REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun plugInGuardIntent(context: Context): PendingIntent {
        val intent = Intent(context.applicationContext, PreWarmReceiver::class.java).apply {
            bindCar(context)
            action = ACTION_PLUGIN_GUARD
        }
        return PendingIntent.getBroadcast(
            context.applicationContext, PLUGIN_REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun armAlarm(am: AlarmManager, triggerAtMs: Long, pi: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= 31 && am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }
    }

    fun cancelSchedule(context: Context, schedule: WeeklySchedule) {
        alarmManager(context).cancel(scheduleIntent(context, schedule, 0L))
    }

    fun cancelTimer(context: Context) {
        alarmManager(context).cancel(timerIntent(context, "", 0L))
    }

    fun scheduleExtension(context: Context, triggerAtMs: Long, isRetry: Boolean = false) {
        armAlarm(alarmManager(context), triggerAtMs, extendIntent(context, isRetry))
    }

    fun cancelExtension(context: Context) {
        alarmManager(context).cancel(extendIntent(context, false))
    }

    fun scheduleTripBoostRevert(context: Context, triggerAtMs: Long) {
        armAlarm(alarmManager(context), triggerAtMs, boostRevertIntent(context))
    }

    fun cancelTripBoostRevert(context: Context) {
        alarmManager(context).cancel(boostRevertIntent(context))
    }

    fun scheduleWalkAwayCheck(
        context: Context,
        delayMs: Long = 10 * 60_000L,
        attempt: Int = 1,
        includeOpenings: Boolean = false,
        includeLowEnergy: Boolean = false
    ) {
        armAlarm(
            alarmManager(context),
            System.currentTimeMillis() + delayMs,
            walkAwayIntent(context, attempt, includeOpenings, includeLowEnergy)
        )
    }

    fun scheduleOpeningsCheck(
        context: Context,
        delayMs: Long = 10 * 60_000L,
        attempt: Int = 1,
        includeLowEnergy: Boolean = false
    ) {
        armAlarm(
            alarmManager(context),
            System.currentTimeMillis() + delayMs,
            openingsIntent(context, attempt, includeLowEnergy)
        )
    }

    fun scheduleWalkAwayChecks(context: Context, prefs: AppPrefs) {
        if (!Vault(context).backgroundReady) return
        val doorsOn = prefs.doorUnlockAlert
        val openingsOn = prefs.windowOpenAlert && (prefs.alertWindows || prefs.alertTailgate)
        val lowOn = prefs.walkAwayLowEnergy
        if (!doorsOn && !openingsOn && !lowOn) return

        val doorDelayMs = sanitizeReminderInterval(prefs.doorUnlockDelayMin) * 60_000L
        val openDelayMs = sanitizeReminderInterval(prefs.windowOpenDelayMin) * 60_000L

        if (doorsOn && openingsOn && doorDelayMs == openDelayMs) {
            // Coalesce into a single cached check when both share the same interval
            cancelOpeningsCheck(context)
            scheduleWalkAwayCheck(context, delayMs = doorDelayMs, attempt = 1, includeOpenings = true, includeLowEnergy = lowOn)
        } else {
            if (doorsOn) {
                scheduleWalkAwayCheck(context, delayMs = doorDelayMs, attempt = 1, includeOpenings = false, includeLowEnergy = lowOn && !openingsOn)
            }
            if (openingsOn) {
                scheduleOpeningsCheck(context, delayMs = openDelayMs, attempt = 1, includeLowEnergy = lowOn)
            } else if (!doorsOn && lowOn) {
                scheduleOpeningsCheck(context, delayMs = 10 * 60_000L, attempt = 1, includeLowEnergy = true)
            }
        }
    }

    fun scheduleRemoteUnlockCheck(context: Context, prefs: AppPrefs) {
        if (!prefs.doorUnlockAlert || !Vault(context).backgroundReady) return
        val doorDelayMs = sanitizeReminderInterval(prefs.doorUnlockDelayMin) * 60_000L
        scheduleWalkAwayCheck(context, delayMs = doorDelayMs, attempt = 1, includeOpenings = false, includeLowEnergy = false)
    }

    fun cancelDoorCheck(context: Context) {
        alarmManager(context).cancel(walkAwayIntent(context))
    }

    fun cancelOpeningsCheck(context: Context) {
        alarmManager(context).cancel(openingsIntent(context))
    }

    fun cancelAllSecurityChecks(context: Context) {
        cancelDoorCheck(context)
        cancelOpeningsCheck(context)
    }

    fun syncPlugInGuard(context: Context, prefs: AppPrefs) {
        val am = alarmManager(context)
        if (!prefs.plugInAlert || !Vault(context).backgroundReady) {
            am.cancel(plugInGuardIntent(context))
            return
        }
        val clampedMins = prefs.plugInMinutes.coerceIn(17 * 60, 23 * 60 + 30)
        val now = ZonedDateTime.now()
        var target = now.with(LocalTime.of(clampedMins / 60, clampedMins % 60))
        if (!target.isAfter(now)) target = target.plusDays(1)
        armAlarm(am, target.toInstant().toEpochMilli(), plugInGuardIntent(context))
    }

    fun forget(context: Context) {
        suspendAll(context)
        context.getSharedPreferences("open_genesis_prewarm" + context.carKey, 0).edit().clear().apply()
    }

    fun suspendAll(context: Context) {
        val am = alarmManager(context)
        for (schedule in PreWarmStore(context).loadSchedules()) am.cancel(scheduleIntent(context, schedule, 0L))
        cancelTimer(context)
        cancelExtension(context)
        cancelTripBoostRevert(context)
        cancelAllSecurityChecks(context)
        am.cancel(plugInGuardIntent(context))
        val nm = context.getSystemService(NotificationManager::class.java)
        for (id in 4101..4108) nm?.cancel(context.carKey, id)
        PreWarmStore(context).clearTimer()
        PreWarmStore(context).clearClimateSession()
    }

    fun syncAll(context: Context) {
        val store = PreWarmStore(context)
        val vault = Vault(context)
        if (!vault.backgroundReady) return suspendAll(context)
        val am = alarmManager(context)
        val now = ZonedDateTime.now()

        val timer = store.loadTimer(includeExpired = true)
        when {
            timer == null -> cancelTimer(context)
            timer.isActiveAt(now.toInstant()) ->
                armAlarm(am, timer.targetEpochMs, timerIntent(context, timer.presetId, timer.targetEpochMs))
            // Leave a due alarm intact until the receiver validates and consumes it.
        }

        for (sched in store.loadSchedules()) {
            val next = sched.nextTrigger(now)
            if (next != null) {
                val ms = next.toInstant().toEpochMilli()
                armAlarm(am, ms, scheduleIntent(context, sched, ms))
            } else {
                am.cancel(scheduleIntent(context, sched, 0L))
            }
        }

        val boost = store.loadTripBoost()
        if (boost.active && boost.revertAtMs > System.currentTimeMillis()) {
            scheduleTripBoostRevert(context, boost.revertAtMs)
        }

        syncPlugInGuard(context, vault.loadPrefs())
    }
}

internal object PreWarmNotifications {
    private const val CHANNEL_ALERTS = "open_genesis_prewarm"
    private const val CHANNEL_LIVE = "open_genesis_live"

    const val ID_LIVE_CLIMATE = 4101
    const val ID_LIVE_CHARGE = 4102
    const val ID_WALKAWAY = 4103
    const val ID_GUARD_12V = 4104
    const val ID_PLUGIN = 4105
    const val ID_WALKAWAY_OPENINGS = 4106
    const val ID_HEALTH_TPMS = 4107
    const val ID_HEALTH_FLUIDS = 4108

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context.applicationContext,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

    fun ensureChannel(context: Context) {
        val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Pre-Warm & Guards", NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LIVE, "Live Climate & Charging", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = context.openGarageIntent()
        return PendingIntent.getActivity(
            context.applicationContext, 9001, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIntent(context: Context, cmd: String, reqCode: Int): PendingIntent {
        if (!Vault(context).backgroundReady) return openAppIntent(context)
        val intent = Intent(context.applicationContext, PreWarmReceiver::class.java).apply {
            bindCar(context)
            action = PreWarmScheduler.ACTION_NOTIFICATION_ACTION
            putExtra(PreWarmScheduler.EXTRA_CMD, cmd)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext, reqCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun post(context: Context, title: String, body: String, id: Int = (System.currentTimeMillis() % 100000).toInt()) {
        val appCtx = context
        if (!canNotify(appCtx)) return
        ensureChannel(appCtx)
        val notification = NotificationCompat.Builder(appCtx, CHANNEL_ALERTS)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setSmallIcon(R.drawable.ic_stat_opengenesis)
            .setSubText(GarageBook(context).commandLabel(context.carKey))
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openAppIntent(appCtx))
            .setAutoCancel(true)
            .build()
        (appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(context.carKey, id, notification)
    }

    fun postWalkAwayAlert(
        context: Context,
        title: String,
        body: String,
        offerLock: Boolean,
        notificationId: Int = ID_WALKAWAY,
        ignoreCmd: String = "IGNORE_DOORS"
    ) {
        val appCtx = context
        if (!canNotify(appCtx)) return
        ensureChannel(appCtx)
        val builder = NotificationCompat.Builder(appCtx, CHANNEL_ALERTS)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setSmallIcon(R.drawable.ic_stat_opengenesis)
            .setSubText(GarageBook(context).commandLabel(context.carKey))
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openAppIntent(appCtx))
            .setAutoCancel(true)
        if (offerLock) {
            builder.addAction(0, "Lock Now", actionIntent(appCtx, "LOCK_NOW", 9101))
        }
        builder.addAction(0, "Ignore", actionIntent(appCtx, ignoreCmd, if (ignoreCmd == "IGNORE_OPENINGS") 9106 else 9105))
        (appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(context.carKey, notificationId, builder.build())
    }

    fun dismiss(context: Context, id: Int) {
        val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(context.carKey, id)
    }

    fun updateLiveClimate(context: Context, session: ClimateSessionState?) {
        // Ongoing live climate notifications were intentionally removed; clear any legacy bar.
        dismiss(context, ID_LIVE_CLIMATE)
    }

    fun updateLiveCharging(context: Context, report: Report?) {
        // Ongoing live charging notifications were intentionally removed; clear any legacy bar.
        dismiss(context, ID_LIVE_CHARGE)
    }
}

private fun JSONObject.readCalendarRule(): CalendarRule {
    fun dates(name: String): Set<Long> {
        val array = optJSONArray(name) ?: return emptySet()
        return (0 until array.length()).map { array.getLong(it) }.toSet()
    }
    return CalendarRule(
        Frequency.entries.find { it.name == optString("frequency") } ?: Frequency.WEEKLY,
        optLong("anchor"),
        dates("weeks").map { it.toInt() }.filter { it in 1..5 }.toSet().ifEmpty { setOf(1) },
        dates("added"), dates("skipped"),
        alternating = if (has("alternating")) dates("alternating").map { it.toInt() }.filter { it in 0..13 }.toSet() else null,
        monthly = if (has("monthly")) dates("monthly").map { it.toInt() }.filter { it in 0..34 }.toSet() else null,
        byDate = optBoolean("byDate"),
        dates = dates("monthDates").map { it.toInt() }.filter { it in 1..31 }.toSet(),
        lastDay = optBoolean("lastDay")
    )
}
