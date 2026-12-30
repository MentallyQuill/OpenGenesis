package org.opengenesis.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// The metric editor accepts trips as short as one kilometre.
const val MIN_EDITED_MILES = 1.0 / 1.60934

enum class EfficiencyRange(val id: String, val label: String, val days: Int?) {
    D7("7D", "7D", 7),
    D30("30D", "30D", 30),
    D90("90D", "90D", 90),
    ALL("ALL", "All", null)
}

/**
 * Single raw vehicle telemetry point stored on-device.
 * Keeping raw odometer + % deltas lets capacity calibration recalculate the entire curve instantly.
 */
data class EfficiencySample(
    val timestampMs: Long,
    val odometerMiles: Double,
    val energyPct: Int,
    val rangeMiles: Int? = null,
    val charging: Boolean = false,
    val pluggedIn: Boolean = false,
    val climateOn: Boolean = false
)

data class ChargeRefuelEvent(
    val fromPct: Int,
    val toPct: Int,
    val addedEnergy: Double // kWh for EV, US gallons for ICE
)

data class EfficiencyLeg(
    val timestampMs: Long,
    val dateLabel: String,
    val deltaMiles: Double,
    val deltaPct: Int,
    val energyUsed: Double, // kWh for EV, US gallons for ICE
    val baseEff: Double,    // mi/kWh for EV, US MPG for ICE
    val chargeEvent: ChargeRefuelEvent? = null,
    val edited: Boolean = false
)

/**
 * Per-leg user override keyed by the leg's timestampMs.
 * Deleting or editing a single leg never disturbs neighboring raw telemetry samples,
 * and edited legs still recalculate automatically if capacity or units change.
 */
data class LegOverride(
    val timestampMs: Long,
    val deleted: Boolean = false,
    val deltaMiles: Double? = null,
    val deltaPct: Int? = null
)

data class EfficiencySummary(
    val isEv: Boolean,
    val capacity: Double,
    val legs: List<EfficiencyLeg>,
    val totalMiles: Double,
    val totalEnergy: Double,
    val avgBaseEff: Double?,       // mi/kWh or MPG
    val latestBaseEff: Double?,
    val deltaBaseEff: Double?,     // latest - avg (positive = better in mi/kWh or MPG)
    val realFullRangeMiles: Int?,
    val bestLeg: EfficiencyLeg?,
    val parkedEnergy: Double,      // stationary pre-warm / parked kWh or gal
    val pendingMiles: Double,      // progress toward next full bucketed segment
    val pendingPct: Int
)

/**
 * Factory usable battery (kWh) or fuel tank (US gal) defaults across all 9 US Genesis Connected Services models.
 */
fun defaultUsableCapacity(modelCode: String, isEv: Boolean): Double {
    val u = modelCode.uppercase(Locale.US)
    return if (isEv) {
        when {
            "G80" in u -> 83.0   // Electrified G80 (87.2 kWh gross -> ~83.0 usable)
            "GV60" in u -> 74.0  // GV60 (77.4 kWh gross -> ~74.0 usable; 2026+ editable to 80.0)
            else -> 74.0         // Electrified GV70 (77.4 kWh gross -> ~74.0 usable)
        }
    } else {
        when {
            "GV80" in u -> 21.1  // GV80 / GV80 Coupe
            "G90" in u -> 19.3   // G90
            "G70" in u -> 15.8   // G70
            "G80" in u -> 17.2   // G80
            else -> 17.4         // GV70 ICE
        }
    }
}

object EfficiencyAnalyzer {
    const val MIN_BUCKET_MILES = 10.0
    const val MIN_BUCKET_PCT = 5
    private const val MIN_FLUSH_MILES = 6.0
    private const val MIN_FLUSH_PCT = 3

    private val shortDateFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    private fun formatLegDate(timestampMs: Long, nowMs: Long, zone: ZoneId): String {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val legDate = Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate()
        return when {
            legDate == today -> "Today"
            legDate == today.minusDays(1) -> "Yesterday"
            else -> shortDateFmt.format(legDate)
        }
    }

    private fun isPlausibleEfficiency(baseEff: Double, isEv: Boolean): Boolean =
        if (isEv) baseEff in 0.6..10.0 else baseEff in 5.0..85.0

    fun compute(
        samples: List<EfficiencySample>,
        isEv: Boolean,
        capacity: Double,
        range: EfficiencyRange = EfficiencyRange.D30,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        overrides: Map<Long, LegOverride> = emptyMap()
    ): EfficiencySummary {
        val safeCap = capacity.coerceIn(if (isEv) 30.0 else 8.0, if (isEv) 150.0 else 35.0)
        val clean = samples
            .filter { it.odometerMiles.isFinite() && it.odometerMiles > 0.0 && it.energyPct in 0..100 && it.timestampMs > 0L }
            .sortedBy { it.timestampMs }

        if (clean.size < 2) {
            return EfficiencySummary(
                isEv = isEv,
                capacity = safeCap,
                legs = emptyList(),
                totalMiles = 0.0,
                totalEnergy = 0.0,
                avgBaseEff = null,
                latestBaseEff = null,
                deltaBaseEff = null,
                realFullRangeMiles = null,
                bestLeg = null,
                parkedEnergy = 0.0,
                pendingMiles = 0.0,
                pendingPct = 0
            )
        }

        val allLegs = mutableListOf<EfficiencyLeg>()
        val parkedEntries = mutableListOf<Pair<Long, Double>>() // timestampMs -> parked energy

        var prev = clean.first()
        var accMiles = 0.0
        var accPct = 0
        var pendingChargeEvent: ChargeRefuelEvent? = null
        var chargeStartPct: Int? = null

        fun emitLeg(timestampMs: Long, dMi: Double, dPct: Int, ev: ChargeRefuelEvent?) {
            val ov = overrides[timestampMs]
            if (ov?.deleted == true) return
            val finalMi = ov?.deltaMiles?.takeIf { it.isFinite() && it >= MIN_EDITED_MILES } ?: dMi
            val finalPct = ov?.deltaPct?.coerceIn(1, 100) ?: dPct
            val energy = (finalPct / 100.0) * safeCap
            if (energy <= 0.05 || finalMi <= 0.5) return
            val eff = finalMi / energy
            if (ov == null && !isPlausibleEfficiency(eff, isEv)) return
            allLegs += EfficiencyLeg(
                timestampMs = timestampMs,
                dateLabel = formatLegDate(timestampMs, nowMs, zone),
                deltaMiles = finalMi,
                deltaPct = finalPct,
                energyUsed = energy,
                baseEff = eff,
                chargeEvent = ev,
                edited = ov != null && (ov.deltaMiles != null || ov.deltaPct != null)
            )
        }

        for (i in 1 until clean.size) {
            val cur = clean[i]
            val dMi = cur.odometerMiles - prev.odometerMiles
            val dPct = prev.energyPct - cur.energyPct // positive means energy consumed

            // Ignore out-of-order/corrupt backwards odometer readings (> 0.5 mi backwards)
            if (dMi < -0.5) {
                continue
            }

            // 1. Detect Charge / Refuel increase or active charging session
            if (cur.energyPct > prev.energyPct || cur.charging) {
                if (chargeStartPct == null) {
                    chargeStartPct = prev.energyPct
                }
                // Flush any accumulated driving segment before the charge started
                if (accMiles >= MIN_FLUSH_MILES && accPct >= MIN_FLUSH_PCT) {
                    emitLeg(prev.timestampMs, accMiles, accPct, pendingChargeEvent)
                    accMiles = 0.0
                    accPct = 0
                    pendingChargeEvent = null
                }
                val fromP = chargeStartPct!!
                if (cur.energyPct > fromP) {
                    val added = ((cur.energyPct - fromP) / 100.0) * safeCap
                    pendingChargeEvent = ChargeRefuelEvent(fromPct = fromP, toPct = cur.energyPct, addedEnergy = added)
                }
                prev = cur
                continue
            }

            // Close any completed charge/refuel tracking once discharging resumes
            if (chargeStartPct != null && cur.energyPct < prev.energyPct) {
                chargeStartPct = null
            }

            // 2. Separate stationary pre-warm / parked drain (odometer didn't move while % dropped)
            if (dMi < 0.25 && dPct > 0) {
                // Only record plausible parked drain (<= 15% per parked jump)
                if (dPct <= 15) {
                    parkedEntries += cur.timestampMs to ((dPct / 100.0) * safeCap)
                }
                prev = cur
                continue
            }

            // 3. Normal driving consumption
            if (dMi >= 0.25 && dPct >= 0) {
                // Guard against massive unlogged odometer jumps where an untracked charge/refuel happened in between
                val maxPlausibleMilesForDelta = if (dPct == 0) 25.0 else (dPct / 100.0) * safeCap * (if (isEv) 12.0 else 95.0) + 15.0
                if (dMi > maxPlausibleMilesForDelta) {
                    // Untracked charge/fill-up occurred while app wasn't opened — reset cleanly instead of polluting curve!
                    accMiles = 0.0
                    accPct = 0
                    pendingChargeEvent = null
                    prev = cur
                    continue
                }

                accMiles += dMi
                accPct += dPct

                if (accMiles >= MIN_BUCKET_MILES && accPct >= MIN_BUCKET_PCT) {
                    emitLeg(cur.timestampMs, accMiles, accPct, pendingChargeEvent)
                    accMiles = 0.0
                    accPct = 0
                    pendingChargeEvent = null
                }
            }

            prev = cur
        }

        // Filter to requested time window
        val cutoffMs = range.days?.let { nowMs - it.toLong() * 86_400_000L } ?: Long.MIN_VALUE
        val windowLegs = allLegs.filter { it.timestampMs >= cutoffMs }
        val parkedWindow = parkedEntries.filter { it.first >= cutoffMs }.sumOf { it.second }

        val totalMi = windowLegs.sumOf { it.deltaMiles }
        val totalEnergy = windowLegs.sumOf { it.energyUsed }
        val avgEff = if (totalEnergy > 0.05 && totalMi > 0.5) totalMi / totalEnergy else null
        val latest = windowLegs.lastOrNull()?.baseEff
        val delta = if (avgEff != null && latest != null) latest - avgEff else null
        val fullRange = avgEff?.let { (it * safeCap).roundToInt() }
        val best = windowLegs.maxByOrNull { it.baseEff }

        return EfficiencySummary(
            isEv = isEv,
            capacity = safeCap,
            legs = windowLegs,
            totalMiles = totalMi,
            totalEnergy = totalEnergy,
            avgBaseEff = avgEff,
            latestBaseEff = latest,
            deltaBaseEff = delta,
            realFullRangeMiles = fullRange,
            bestLeg = best,
            parkedEnergy = parkedWindow,
            pendingMiles = accMiles,
            pendingPct = accPct
        )
    }
}
