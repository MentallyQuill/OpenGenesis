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
    fun account(id: String) = prefs.getString("account$id", null).orEmpty()
    fun service(id: String) = access(id).service ?: Service.GENESIS
    fun accountLabel(id: String): String {
        val key = account(id)
        if (key.isBlank()) return "Unassigned account"
        val label = prefs.getString("alias$key", null)?.takeIf { it.isNotBlank() }
            ?: prefs.getString("mask$key", null) ?: return "Account …${key.takeLast(4)}"
        val duplicate = keys().any { other ->
            val otherKey = account(other)
            otherKey != key && service(other) == service(id) &&
                (prefs.getString("alias$otherKey", null)?.takeIf { it.isNotBlank() }
                    ?: prefs.getString("mask$otherKey", null)) == label
        }
        return if (duplicate) "$label · …${key.takeLast(4)}" else label
    }
    fun shelved(id: String) = prefs.getBoolean("shelved$id", false)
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

    fun drive(id: String) = Drive.entries.firstOrNull { it.name == prefs.getString("drive$id", null) } ?: Drive.UNKNOWN

    fun appearance(id: String) = CustomProfile.parse(prefs.getString("custom$id", null))?.appearance()
        ?: GarageAppearance.fromSaved(
            prefs.getString("silhouette$id", null), prefs.getInt("year$id", -1), prefs.getString("paint$id", null)
        ).copy(equipment = CustomProfile.parse(prefs.getString("equipment$id", null)))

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
        profile.custom?.let { return it.label }
        profile.ownerProfile?.let { details ->
            if (profile.model == null || details.model != profile.model?.displayLabel) return details.label
        }
        val label = "${profile.year} ${profile.model?.displayLabel}".trim()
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
        if (!prefs.contains("generation${car.id}")) revokeWork(car.id)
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
    fun accountScopes(account: String, group: String) = prefs.all
        .filter { (key, value) -> key.startsWith("account") && value == account }
        .keys.map { it.removePrefix("account") }
        .filter { it.matches(Regex("[0-9a-f]{64}")) && prefs.getString("group$it", null) == group }
        .toSet()

    fun forgetScope(id: String) {
        require(id.matches(Regex("[0-9a-f]{64}")))
        remove(id)
        Vault(CarContext(context, id)).clearPreferences()
        val edit = prefs.edit()
        for (key in prefs.all.keys) if (key.endsWith(id) && key != "generation$id") edit.remove(key)
        edit.apply()
    }

    fun authorityLabel(car: Vehicle) =
        "${vinLabel(car)} · ${service(car.id).make} · ${accountLabel(car.id)}"

    fun commandLabel(id: String): String? {
        val name = label(id) ?: return null
        val vin = vinLabel(Vehicle(id, name))
        return listOf(name, vin, service(id).make, accountLabel(id)).distinct().joinToString(" · ")
    }

    fun remove(id: String) {
        revokeWork(id)
        val scoped = CarContext(context, id)
        val edit = prefs.edit().putStringSet("keys", keys() - id).putBoolean("hidden$id", true).remove("odo$id")
        for ((key, value) in prefs.all) if (value == id) {
            if (key.startsWith("widget:")) edit.putString(key, "removed") else edit.remove(key)
        }
        edit.apply()
        if (Vault(scoped).hasCredentials()) Vault(scoped).clearCredentials()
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
            .takeIf { access(it).active } ?: "removed"
    }
}

internal fun Context.openGarageIntent() = Intent(applicationContext, MainActivity::class.java).apply {
    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    val id = carKey
    if (id.isNotEmpty()) {
        // Intent extras don't distinguish PendingIntents for two different vehicles.
        data = Uri.Builder().scheme("opengenesis").authority("garage").appendPath(id)
            .appendPath(GarageBook(this@openGarageIntent).access(id).generation).build()
    }
}

internal fun Intent.garageDestination(): GarageDestination? {
    val uri = data ?: return null
    if (uri.scheme != "opengenesis" || uri.host != "garage" || uri.pathSegments.size != 2) return null
    return GarageDestination(uri.pathSegments[0], uri.pathSegments[1])
}

internal fun GarageBook.startupVehicle(cars: List<Vehicle>, autoSelect: Boolean): Vehicle? {
    val mode = prefs.getString("startupVehicle", if (autoSelect) "default" else "ask")
    if (mode == "ask") return null
    fun match(key: String) = cars.singleOrNull { it.id == prefs.getString(key, null) }
    return (if (mode == "active") match("active") else null)
        ?: match("default") ?: match("active") ?: cars.singleOrNull()
}
