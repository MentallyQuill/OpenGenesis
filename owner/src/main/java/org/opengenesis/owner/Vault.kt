package org.opengenesis.owner

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

internal data class SavedCredentials(
    val email: String,
    val password: String,
    val pin: String,
    val vinLast4: String = "",
    val provider: Service = Service.GENESIS,
    val device: String = "",
    val token: String = ""
) {
    val identity get() = provider.identity(email)
    val accountId get() = org.opengenesis.core.vehicleKey(identity, "account")
    override fun toString() = "SavedCredentials($provider)"
}

internal val SECURITY_REMINDER_INTERVALS = listOf(10, 20, 30, 60)

internal fun sanitizeReminderInterval(minutes: Int): Int =
    SECURITY_REMINDER_INTERVALS.minByOrNull { kotlin.math.abs(it - minutes) } ?: 10

internal data class AppPrefs(
    val autoSelectVehicle: Boolean = true,
    val scheduleAlerts: Boolean = true,
    // Security & Walk-Away (independent cached checks, 0 vehicle wakes)
    val doorUnlockAlert: Boolean = true,
    val doorUnlockDelayMin: Int = 10,
    val doorUnlockRepeat: Boolean = true,
    val windowOpenAlert: Boolean = true,
    val windowOpenDelayMin: Int = 10,
    val windowOpenRepeat: Boolean = true,
    val alertWindows: Boolean = true,
    val alertTailgate: Boolean = true,
    val walkAwayLowEnergy: Boolean = false,
    // Evening Plug-In Guard (EV)
    val plugInAlert: Boolean = false,
    val plugInMinutes: Int = 21 * 60,     // 1020..1410 (5:00 PM..11:30 PM)
    val plugInThreshold: Int = 50,        // 20..90 in 5% steps, 95 = Any unplugged
    // Vehicle Health (passive on guards & syncs)
    val guard12v: Boolean = true,
    val guard12vThreshold: Int = 65,      // 50..75 in 5% steps
    val guard12vAutoPause: Boolean = true,
    val notifyTpms: Boolean = true,
    val notifyFluidsFob: Boolean = false,
    // Widgets
    val notifyWidgetConfirm: Boolean = false,
    // Car Bluetooth & Garage metadata
    val carBluetoothAddress: String = "",
    val carBluetoothName: String = "",
    val lastVehicleName: String? = null,
    val homeControls: List<String> = DEFAULT_HOME_CONTROLS,
    val units: UnitPrefs = UnitPrefs()
) {
    val anyWalkAwayEnabled: Boolean
        get() = doorUnlockAlert || windowOpenAlert || walkAwayLowEnergy
}

/**
 * Android Keystore (AES-256-GCM) vault for saved owner credentials.
 * Credentials are never written to disk in plaintext and are excluded from backups.
 */
internal class Vault(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME + context.carKey, Context.MODE_PRIVATE)

    // All scopes share one transaction for migration. Legacy per-car records are
    // read only until the first successful migration or explicit sign-out.
    private val records = context.getSharedPreferences("owner_credentials_v2", Context.MODE_PRIVATE)
    private val scope = context.carKey
    // Previous preview builds used a separate authentication-bound key. Only
    // foreground sign-in can migrate those records. Never create that key again.
    private val needsAuthentication get() = records.getBoolean("maximum", false)
    private val migrated get() = records.contains("format") || records.contains("maximum")
    val backgroundReady get() = !needsAuthentication && hasCredentials() &&
        (scope.isEmpty() || GarageBook(context).access(scope).active)

    private fun key(alias: String, create: Boolean): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        val spec = KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).run {
            init(spec.build())
            generateKey()
        }
    }

    private fun encrypt(creds: SavedCredentials): String {
        val plain = JSONObject().put("email", creds.email).put("password", creds.password)
            .put("pin", creds.pin).put("vinLast4", creds.vinLast4)
            .put("provider", creds.provider.name).put("device", creds.device).put("token", creds.token).toString().toByteArray()
        return try {
            CredentialEnvelope.seal(key(CURRENT_KEY, true), scope, plain)
        } finally { plain.fill(0) }
    }

    fun hasCredentials(): Boolean = if (migrated) records.contains("entry:$scope")
        else prefs.contains(KEY_CIPHER) && prefs.contains(KEY_IV)

    fun loadBackgroundCredentials(): SavedCredentials? = synchronized(lock) {
        if (!backgroundReady) return@synchronized null
        val access = GarageBook(context).access(scope)
        loadCredentials()?.takeIf(access::accepts)
    }

    fun loadCredentials(): SavedCredentials? = synchronized(lock) {
        if (!hasCredentials()) return@synchronized null
        runCatching {
            val legacy = !migrated
            val record = if (legacy) prefs.getString(KEY_IV, null)!! + "." + prefs.getString(KEY_CIPHER, null)!!
                else records.getString("entry:$scope", null)!!
            val plain = CredentialEnvelope.open(key(if (legacy) KEY_ALIAS else if (needsAuthentication) OLD_AUTH_KEY else CURRENT_KEY, false),
                scope, record, legacy)
            try {
                val obj = JSONObject(String(plain, Charsets.UTF_8))
                SavedCredentials(obj.getString("email"), obj.getString("password"),
                    obj.getString("pin"), obj.optString("vinLast4", ""),
                    Service.valueOf(obj.optString("provider", "GENESIS")), obj.optString("device"), obj.optString("token"))
            } finally { plain.fill(0) }
        }.getOrNull()
    }

    private fun scopes() = (GarageBook(context).keys() + "").map { Vault(CarContext(context, it)) }

    private fun migrateIfNeeded() {
        if (migrated && !needsAuthentication) return
        val previous = if (needsAuthentication) OLD_AUTH_KEY else KEY_ALIAS
        val all = scopes().associateBy { it.scope }
        val current = records.all
        migrateRecords(
            scopes = all.filterValues { it.hasCredentials() }.keys,
            rewrap = { id ->
                val local = all.getValue(id)
                local.encrypt(checkNotNull(local.loadCredentials()))
            },
            publish = { replacement ->
                // Do not reactivate operations paused by the previous build.
                if (needsAuthentication) for ((id, local) in all) {
                    if (id.isEmpty()) continue
                    val store = PreWarmStore(local.context)
                    store.saveSchedules(store.loadSchedules().map { it.copy(enabled = false) })
                    local.savePrefs(local.loadPrefs().copy(
                        doorUnlockAlert = false,
                        windowOpenAlert = false,
                        walkAwayLowEnergy = false,
                        plugInAlert = false
                    ))
                }
                val edit = records.edit().clear().putInt("format", 3)
                replacement.forEach { (id, value) -> edit.putString("entry:$id", value) }
                // A failed SharedPreferences commit still changes the in-memory map.
                if (edit.commit()) true else {
                    val rollback = records.edit().clear()
                    current.forEach { (name, value) ->
                        when (value) {
                            is String -> rollback.putString(name, value)
                            is Boolean -> rollback.putBoolean(name, value)
                        }
                    }
                    rollback.commit()
                    false
                }
            },
            retire = {
                retire(previous)
                all.values.forEach { it.clearLegacy() }
            }
        )
    }

    private fun retire(name: String) {
        KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }.deleteEntry(name)
    }

    private fun clearLegacy() {
        prefs.edit().remove(KEY_CIPHER).remove(KEY_IV).remove(KEY_EMAIL_HINT).apply()
    }

    fun saveCredentials(creds: SavedCredentials) = synchronized(lock) {
        migrateIfNeeded()
        check(records.edit().putString("entry:$scope", encrypt(creds)).commit())
    }

    // Stage all encrypted entries before one commit. Never publish only part of a fleet.
    fun saveFleet(ids: Set<String>, creds: SavedCredentials?, primary: SavedCredentials?, stillActive: () -> Boolean) = synchronized(lock) {
        check(scope.isEmpty() && ids.none { it.isBlank() })
        if (!stillActive()) return@synchronized
        migrateIfNeeded()
        val edit = records.edit()
        for (id in ids) {
            if (creds == null) edit.remove("entry:$id")
            else edit.putString("entry:$id", Vault(CarContext(context, id)).encrypt(creds))
        }
        if (primary == null) edit.remove("entry:") else edit.putString("entry:", encrypt(primary))
        if (stillActive()) {
            val before = records.all
            if (!edit.commit()) {
                // SharedPreferences can already have changed its in-memory map on disk failure.
                val restore = records.edit()
                for (id in ids + "") {
                    val key = "entry:$id"
                    val previous = before[key] as? String
                    if (previous == null) restore.remove(key) else restore.putString(key, previous)
                }
                restore.commit()
                error("Credential update failed")
            }
        }
    }

    fun clearPrimary() = synchronized(lock) {
        check(scope.isEmpty())
        check(records.edit().remove("entry:").commit())
        clearLegacy()
    }

    fun clearCredentials() = synchronized(lock) {
        if (scope.isEmpty()) {
            check(records.edit().clear().putInt("format", 3).commit())
            scopes().forEach { it.clearLegacy() }
            listOf(KEY_ALIAS, CURRENT_KEY, OLD_AUTH_KEY).forEach { retire(it) }
        } else {
            check(records.edit().remove("entry:$scope").commit())
            clearLegacy()
        }
    }

    fun loadSavedEmail(): String = prefs.getString(KEY_SAVED_EMAIL, "") ?: ""

    fun saveSavedEmail(email: String?) {
        val clean = email?.trim().orEmpty()
        if (clean.isBlank()) prefs.edit().remove(KEY_SAVED_EMAIL).apply()
        else prefs.edit().putString(KEY_SAVED_EMAIL, clean).apply()
    }

    fun clearPreferences() {
        prefs.edit().clear().apply()
    }

    fun loadPrefs(): AppPrefs {
        val legacyWalkAway = if (prefs.contains(KEY_WALKAWAY_GUARD)) prefs.getBoolean(KEY_WALKAWAY_GUARD, false) else null
        val legacyHour = prefs.getInt(KEY_PLUGIN_HOUR, 21).coerceIn(17, 23)
        val plugMins = if (prefs.contains(KEY_PLUGIN_MINUTES)) {
            prefs.getInt(KEY_PLUGIN_MINUTES, 21 * 60)
        } else {
            legacyHour * 60
        }.coerceIn(17 * 60, 23 * 60 + 30)

        return AppPrefs(
            autoSelectVehicle = prefs.getBoolean(KEY_AUTO_SELECT, true),
            scheduleAlerts = prefs.getBoolean(KEY_SCHED_ALERTS, true),
            doorUnlockAlert = prefs.getBoolean(KEY_DOOR_UNLOCK_ALERT, legacyWalkAway ?: true),
            doorUnlockDelayMin = sanitizeReminderInterval(prefs.getInt(KEY_DOOR_UNLOCK_DELAY, 10)),
            doorUnlockRepeat = prefs.getBoolean(KEY_DOOR_UNLOCK_REPEAT, true),
            windowOpenAlert = prefs.getBoolean(KEY_WINDOW_OPEN_ALERT, legacyWalkAway ?: true),
            windowOpenDelayMin = sanitizeReminderInterval(prefs.getInt(KEY_WINDOW_OPEN_DELAY, 10)),
            windowOpenRepeat = prefs.getBoolean(KEY_WINDOW_OPEN_REPEAT, true),
            alertWindows = prefs.getBoolean(KEY_ALERT_WINDOWS, true),
            alertTailgate = prefs.getBoolean(KEY_ALERT_TAILGATE, true),
            walkAwayLowEnergy = prefs.getBoolean(KEY_WALKAWAY_LOW_ENERGY, false),
            plugInAlert = prefs.getBoolean(KEY_PLUGIN_ALERT, false),
            plugInMinutes = plugMins,
            plugInThreshold = prefs.getInt(KEY_PLUGIN_THRESHOLD, 50).coerceIn(20, 95),
            guard12v = prefs.getBoolean(KEY_GUARD_12V, true),
            guard12vThreshold = prefs.getInt(KEY_GUARD_12V_THRESHOLD, 65).coerceIn(50, 75),
            guard12vAutoPause = prefs.getBoolean(KEY_GUARD_12V_AUTOPAUSE, true),
            notifyTpms = prefs.getBoolean(KEY_NOTIFY_TPMS, true),
            notifyFluidsFob = prefs.getBoolean(KEY_NOTIFY_FLUIDS_FOB, false),
            notifyWidgetConfirm = prefs.getBoolean(KEY_NOTIFY_WIDGET_CONFIRM, false),
            carBluetoothAddress = prefs.getString(KEY_BT_ADDR, "") ?: "",
            carBluetoothName = prefs.getString(KEY_BT_NAME, "") ?: "",
            lastVehicleName = prefs.getString(KEY_LAST_VEHICLE, null),
            homeControls = prefs.getString(KEY_HOME_CONTROLS, null)
                ?.split(",")
                ?.let(::sanitizeHomeControls)
                ?: DEFAULT_HOME_CONTROLS,
            units = UnitPrefs(
                dist = DistUnit.fromId(prefs.getString(KEY_UNIT_DIST, null)),
                temp = TempUnit.fromId(prefs.getString(KEY_UNIT_TEMP, null)),
                pressure = PressureUnit.fromId(prefs.getString(KEY_UNIT_PRESSURE, null)),
                evEff = EvEffUnit.fromId(prefs.getString(KEY_UNIT_EV_EFF, null)),
                iceEff = IceEffUnit.fromId(prefs.getString(KEY_UNIT_ICE_EFF, null))
            )
        )
    }

    fun savePrefs(next: AppPrefs) {
        val mins = next.plugInMinutes.coerceIn(17 * 60, 23 * 60 + 30)
        prefs.edit()
            .putBoolean(KEY_AUTO_SELECT, next.autoSelectVehicle)
            .putBoolean(KEY_SCHED_ALERTS, next.scheduleAlerts)
            .putBoolean(KEY_DOOR_UNLOCK_ALERT, next.doorUnlockAlert)
            .putInt(KEY_DOOR_UNLOCK_DELAY, sanitizeReminderInterval(next.doorUnlockDelayMin))
            .putBoolean(KEY_DOOR_UNLOCK_REPEAT, next.doorUnlockRepeat)
            .putBoolean(KEY_WINDOW_OPEN_ALERT, next.windowOpenAlert)
            .putInt(KEY_WINDOW_OPEN_DELAY, sanitizeReminderInterval(next.windowOpenDelayMin))
            .putBoolean(KEY_WINDOW_OPEN_REPEAT, next.windowOpenRepeat)
            .putBoolean(KEY_ALERT_WINDOWS, next.alertWindows)
            .putBoolean(KEY_ALERT_TAILGATE, next.alertTailgate)
            .putBoolean(KEY_WALKAWAY_LOW_ENERGY, next.walkAwayLowEnergy)
            .putBoolean(KEY_WALKAWAY_GUARD, next.anyWalkAwayEnabled)
            .putBoolean(KEY_PLUGIN_ALERT, next.plugInAlert)
            .putInt(KEY_PLUGIN_HOUR, (mins / 60).coerceIn(17, 23))
            .putInt(KEY_PLUGIN_MINUTES, mins)
            .putInt(KEY_PLUGIN_THRESHOLD, next.plugInThreshold.coerceIn(20, 95))
            .putBoolean(KEY_GUARD_12V, next.guard12v)
            .putInt(KEY_GUARD_12V_THRESHOLD, next.guard12vThreshold.coerceIn(50, 75))
            .putBoolean(KEY_GUARD_12V_AUTOPAUSE, next.guard12vAutoPause)
            .putBoolean(KEY_NOTIFY_TPMS, next.notifyTpms)
            .putBoolean(KEY_NOTIFY_FLUIDS_FOB, next.notifyFluidsFob)
            .putBoolean(KEY_NOTIFY_WIDGET_CONFIRM, next.notifyWidgetConfirm)
            .putString(KEY_BT_ADDR, next.carBluetoothAddress)
            .putString(KEY_BT_NAME, next.carBluetoothName)
            .putString(KEY_HOME_CONTROLS, sanitizeHomeControls(next.homeControls).joinToString(","))
            .putString(KEY_UNIT_DIST, next.units.dist.id)
            .putString(KEY_UNIT_TEMP, next.units.temp.id)
            .putString(KEY_UNIT_PRESSURE, next.units.pressure.id)
            .putString(KEY_UNIT_EV_EFF, next.units.evEff.id)
            .putString(KEY_UNIT_ICE_EFF, next.units.iceEff.id)
            .apply()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "open_genesis_vault_v1"
        private const val PREFS_NAME = "open_genesis_vault"
        private const val KEY_CIPHER = "c"
        private const val KEY_IV = "iv"
        private const val KEY_EMAIL_HINT = "hint"
        private val lock = Any()
        private const val CURRENT_KEY = "open_genesis_standard_v2"
        private const val OLD_AUTH_KEY = "open_genesis_maximum_v2"
        private const val KEY_SAVED_EMAIL = "saved_email"
        private const val KEY_AUTO_SELECT = "auto_select"
        private const val KEY_SCHED_ALERTS = "sched_alerts"
        private const val KEY_WALKAWAY_GUARD = "walkaway_guard"
        private const val KEY_DOOR_UNLOCK_ALERT = "door_unlock_alert"
        private const val KEY_DOOR_UNLOCK_DELAY = "door_unlock_delay"
        private const val KEY_DOOR_UNLOCK_REPEAT = "door_unlock_repeat"
        private const val KEY_WINDOW_OPEN_ALERT = "window_open_alert"
        private const val KEY_WINDOW_OPEN_DELAY = "window_open_delay"
        private const val KEY_WINDOW_OPEN_REPEAT = "window_open_repeat"
        private const val KEY_ALERT_WINDOWS = "alert_windows"
        private const val KEY_ALERT_TAILGATE = "alert_tailgate"
        private const val KEY_WALKAWAY_LOW_ENERGY = "walkaway_low_energy"
        private const val KEY_GUARD_12V = "guard_12v"
        private const val KEY_GUARD_12V_THRESHOLD = "guard_12v_threshold"
        private const val KEY_GUARD_12V_AUTOPAUSE = "guard_12v_autopause"
        private const val KEY_NOTIFY_TPMS = "notify_tpms"
        private const val KEY_NOTIFY_FLUIDS_FOB = "notify_fluids_fob"
        private const val KEY_NOTIFY_WIDGET_CONFIRM = "notify_widget_confirm"
        private const val KEY_PLUGIN_ALERT = "plugin_alert"
        private const val KEY_PLUGIN_HOUR = "plugin_hour"
        private const val KEY_PLUGIN_MINUTES = "plugin_minutes"
        private const val KEY_PLUGIN_THRESHOLD = "plugin_threshold"
        private const val KEY_BT_ADDR = "bt_addr"
        private const val KEY_BT_NAME = "bt_name"
        private const val KEY_LAST_VEHICLE = "last_vehicle"
        private const val KEY_HOME_CONTROLS = "home_controls"
        private const val KEY_UNIT_DIST = "unit_dist"
        private const val KEY_UNIT_TEMP = "unit_temp"
        private const val KEY_UNIT_PRESSURE = "unit_pressure"
        private const val KEY_UNIT_EV_EFF = "unit_ev_eff"
        private const val KEY_UNIT_ICE_EFF = "unit_ice_eff"
    }
}
