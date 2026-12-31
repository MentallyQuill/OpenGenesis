package org.opengenesis.owner

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import org.opengenesis.core.Vehicle

internal class CarContext(base: Context, val key: String) : ContextWrapper(base.applicationContext)
internal val Context.carKey get() = (this as? CarContext)?.key.orEmpty()
internal fun Intent.bindCar(context: Context) {
    data = Uri.parse("opengenesis://${context.carKey}/action")
}

internal class GarageBook(private val context: Context) {
    val prefs = context.getSharedPreferences("garage_index", 0)
    fun keys() = prefs.getStringSet("keys", emptySet()).orEmpty().toSet()
    fun hidden(id: String) = prefs.getBoolean("hidden$id", false)
    fun stripVin(rawName: String): String = rawName.substringBefore(" · ••••").trim().ifBlank { rawName }

    fun vinLast4(car: Vehicle): String? {
        val raw = prefs.getString("model${car.id}", null) ?: car.name
        val marker = "••••"
        val idx = raw.indexOf(marker)
        if (idx >= 0) {
            val tail = raw.substring(idx + marker.length).take(4).trim()
            if (tail.isNotEmpty()) return tail
        }
        return null
    }

    fun appearance(id: String) = GarageAppearance.fromSaved(
        prefs.getString("silhouette$id", null), prefs.getInt("year$id", -1), prefs.getString("paint$id", null)
    )

    // Cached for offline widgets and inactive vehicles. Never authorizes a command.
    fun enrolledEv(id: String): Boolean? =
        if (prefs.contains("enrolledEv$id")) prefs.getBoolean("enrolledEv$id", false) else null

    fun conflict(id: String) = appearance(id).conflictsWith(enrolledEv(id))

    fun vinLabel(car: Vehicle) = vinLast4(car)?.let { "VIN ••••$it" } ?: "Vehicle"

    fun name(car: Vehicle): String {
        if (conflict(car.id)) return vinLabel(car)
        prefs.getString("nick${car.id}", null)?.takeIf { it.isNotBlank() }?.let { return it }
        val profile = appearance(car.id)
        if (!profile.complete) return vinLabel(car)
        val label = "${profile.year} ${profile.model?.displayLabel}"
        val duplicate = keys().any { id ->
            id != car.id && appearance(id).let { it.model == profile.model && it.year == profile.year }
        }
        return if (duplicate) "$label · ${vinLabel(car)}" else label
    }
    fun odometer(id: String): Double? {
        val raw = prefs.getString("odo$id", null)?.toDoubleOrNull() ?: return null
        return raw.takeIf { it.isFinite() && it > 0.0 && it <= 2_000_000.0 }
    }
    fun saveOdometer(id: String, miles: Double?) {
        val valid = miles?.takeIf { it.isFinite() && it > 0.0 && it <= 2_000_000.0 } ?: return
        val existing = odometer(id)
        // Guard against stale cached/partial responses moving odometer backwards slightly
        if (existing != null && valid + 1.0 < existing) return
        prefs.edit().putString("odo$id", String.format(java.util.Locale.US, "%.1f", valid)).apply()
    }
    fun label(id: String) = prefs.getString("model$id", null)?.let { name(Vehicle(id, it, odometer(id))) }
    fun cars() = keys().mapNotNull { id -> prefs.getString("model$id", null)?.let { Vehicle(id, it, odometer(id)) } }
    fun register(car: Vehicle) {
        prefs.edit().putStringSet("keys", keys() + car.id).putString("model${car.id}", car.name)
            .remove("hidden${car.id}").apply()
        saveOdometer(car.id, car.odometerMiles)
    }
    fun migrate(car: Vehicle) {
        val scoped = CarContext(context, car.id)
        val source = context.getSharedPreferences("open_genesis_prewarm", 0)
        val target = context.getSharedPreferences("open_genesis_prewarm" + car.id, 0)
        val edit = target.edit()
        for ((key, value) in source.all) if (!target.contains(key)) when (value) {
            is String -> edit.putString(key, value)
            is Boolean -> edit.putBoolean(key, value)
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
        }
        edit.apply()
        Vault(scoped).savePrefs(Vault(context).loadPrefs())
        prefs.edit().putBoolean("migrated", true).apply()
        PreWarmScheduler.syncAll(scoped)
    }
    fun remove(id: String) {
        VehicleActionJob.stopForVehicle(id)
        val scoped = CarContext(context, id)
        val edit = prefs.edit().putStringSet("keys", keys() - id).putBoolean("hidden$id", true).remove("odo$id")
        for ((key, value) in prefs.all) if (value == id) {
            if (key.startsWith("widget:")) edit.putString(key, "removed") else edit.remove(key)
        }
        edit.apply()
        Vault(scoped).clearCredentials()
        EfficiencyStore(scoped).clear()
        PreWarmScheduler.forget(scoped)
        WidgetUpdater.refreshAll(context)
    }
    fun widget(id: Int): String {
        val key = "widget:$id"
        val active = prefs.getString("active", null).orEmpty()
        val binding = prefs.getString(key, null)
        if (binding == null && active in keys()) prefs.edit().putString(key, active).apply()
        return (if (binding == null || binding == "follow") active else binding)
            .takeIf { it in keys() } ?: "removed"
    }
}
