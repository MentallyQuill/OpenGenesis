package org.opengenesis.owner

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.opengenesis.core.EfficiencySample
import org.opengenesis.core.LegOverride
import org.opengenesis.core.MIN_EDITED_MILES
import org.opengenesis.core.defaultUsableCapacity
import kotlin.math.abs

internal fun resolveCapacity(saved: Double?, modelCode: String, isEv: Boolean): Double {
    val range = if (isEv) 30.0..150.0 else 8.0..35.0
    return saved?.takeIf { it in range } ?: defaultUsableCapacity(modelCode, isEv)
}

/**
 * Lightweight per-vehicle on-device ring buffer for raw EfficiencySample points + capacity calibration.
 * Bounded to 400 samples (~30 KB), zero cloud sync, fast on low-end phones, cleared on sign-out / vehicle removal.
 */
internal class EfficiencyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "open_genesis_efficiency_" + context.carKey,
        Context.MODE_PRIVATE
    )

    fun loadSamples(): List<EfficiencySample> {
        val raw = prefs.getString(KEY_SAMPLES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ts = o.optLong("t", 0L)
                    val odo = o.optDouble("o", Double.NaN)
                    val pct = o.optInt("p", -1)
                    if (ts <= 0L || !odo.isFinite() || odo <= 0.0 || pct !in 0..100) continue
                    add(
                        EfficiencySample(
                            timestampMs = ts,
                            odometerMiles = odo,
                            energyPct = pct,
                            rangeMiles = if (o.has("r") && !o.isNull("r")) o.optInt("r") else null,
                            charging = o.optBoolean("c", false),
                            pluggedIn = o.optBoolean("g", false),
                            climateOn = o.optBoolean("k", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Records a new telemetry sample only if it adds new signal (odometer changed, energy % changed,
     * charging state changed, or >= 6 hours elapsed) so repeated refreshes don't bloat the ring buffer.
     */
    fun recordSample(sample: EfficiencySample): List<EfficiencySample> {
        if (!sample.odometerMiles.isFinite() || sample.odometerMiles <= 0.0 || sample.energyPct !in 0..100) {
            return loadSamples()
        }
        val current = loadSamples().toMutableList()
        val last = current.lastOrNull()
        if (last != null) {
            // Reject stale/older cached report timestamps or backwards odometer glitches
            if (sample.timestampMs < last.timestampMs - 60_000L) return current
            if (sample.odometerMiles + 0.5 < last.odometerMiles) return current
            val sameOdo = abs(sample.odometerMiles - last.odometerMiles) < 0.1
            val samePct = sample.energyPct == last.energyPct
            val sameCharge = sample.charging == last.charging
            val recent = (sample.timestampMs - last.timestampMs) < 6 * 3_600_000L
            if (sameOdo && samePct && sameCharge && recent) return current
        }
        current += sample
        val trimmed = if (current.size > MAX_SAMPLES) current.takeLast(MAX_SAMPLES) else current
        saveSamples(trimmed)
        return trimmed
    }

    private fun saveSamples(list: List<EfficiencySample>) {
        val arr = JSONArray()
        for (s in list) {
            val o = JSONObject()
                .put("t", s.timestampMs)
                .put("o", s.odometerMiles)
                .put("p", s.energyPct)
                .put("c", s.charging)
                .put("g", s.pluggedIn)
                .put("k", s.climateOn)
            if (s.rangeMiles != null) o.put("r", s.rangeMiles)
            arr.put(o)
        }
        prefs.edit().putString(KEY_SAMPLES, arr.toString()).apply()
    }

    fun loadCapacity(modelCode: String, isEv: Boolean): Double {
        val saved = prefs.getString(KEY_CAPACITY, null)?.toDoubleOrNull()
        return resolveCapacity(saved, modelCode, isEv)
    }

    fun saveCapacity(value: Double, isEv: Boolean): Double {
        val lo = if (isEv) 30.0 else 8.0
        val hi = if (isEv) 150.0 else 35.0
        val clamped = value.coerceIn(lo, hi)
        prefs.edit().putString(KEY_CAPACITY, String.format(java.util.Locale.US, "%.1f", clamped)).apply()
        return clamped
    }

    fun loadOverrides(): Map<Long, LegOverride> {
        val raw = prefs.getString(KEY_OVERRIDES, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ts = o.optLong("t", 0L)
                    if (ts <= 0L) continue
                    val del = o.optBoolean("d", false)
                    val mi = if (o.has("m") && !o.isNull("m")) o.optDouble("m").takeIf { it.isFinite() && it >= MIN_EDITED_MILES } else null
                    val pct = if (o.has("p") && !o.isNull("p")) o.optInt("p").takeIf { it in 1..100 } else null
                    put(ts, LegOverride(timestampMs = ts, deleted = del, deltaMiles = mi, deltaPct = pct))
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveOverride(override: LegOverride): Map<Long, LegOverride> {
        val map = loadOverrides().toMutableMap()
        map[override.timestampMs] = override
        // Bound overrides to match the ring buffer size
        val bounded = if (map.size > MAX_SAMPLES) {
            map.entries.sortedBy { it.key }.takeLast(MAX_SAMPLES).associate { it.key to it.value }
        } else map
        val arr = JSONArray()
        for (ov in bounded.values) {
            val o = JSONObject()
                .put("t", ov.timestampMs)
                .put("d", ov.deleted)
            if (ov.deltaMiles != null) o.put("m", ov.deltaMiles)
            if (ov.deltaPct != null) o.put("p", ov.deltaPct)
            arr.put(o)
        }
        prefs.edit().putString(KEY_OVERRIDES, arr.toString()).apply()
        return bounded
    }

    fun clearSamples() {
        prefs.edit().remove(KEY_SAMPLES).remove(KEY_OVERRIDES).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_SAMPLES = "samples_v1"
        private const val KEY_OVERRIDES = "leg_overrides_v1"
        private const val KEY_CAPACITY = "capacity_v1"
        private const val MAX_SAMPLES = 400
    }
}
