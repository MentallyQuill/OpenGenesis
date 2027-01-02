package org.opengenesis.core

import java.time.Duration
import java.time.Instant

fun isFreshObservation(observed: Instant?, now: Instant): Boolean {
    val age = Duration.between(observed ?: return false, now)
    return !age.isNegative && age < Duration.ofMinutes(5)
}

enum class EnergyFlow { CHARGING, DRAINING, IDLE }

data class Vehicle(
    val id: String,
    val name: String,
    val odometerMiles: Double? = null
)
data class Report(
    val vehicleId: String,
    val observed: Instant?,
    val battery: Int?,
    val rangeMiles: Int?,
    val locked: Boolean?,
    val climateOn: Boolean?,
    val seats: List<Int?> = List(4) { null },
    val targetTempF: Int? = null,
    val defrostOn: Boolean? = null,
    val steeringWheelHeatOn: Boolean? = null,
    val rearMirrorHeatOn: Boolean? = null,
    val charging: Boolean? = null,
    val pluggedIn: Boolean? = null,
    val chargePlugType: Int? = null,
    val acChargeLimit: Int? = null,
    val dcChargeLimit: Int? = null,
    val chargeRemainMin: Int? = null,
    val chargeEstL2Min: Int? = null,
    val chargeEstDcMin: Int? = null,
    val fuelLevel: Int? = null,
    val driving: Boolean? = null,
    val battery12v: Int? = null,
    val tirePsi: List<Int?> = List(4) { null },
    val tireWarnings: List<Boolean> = List(4) { false },
    val tireLampKnown: List<Boolean> = List(4) { false },
    val tpmsSummary: String? = null,
    val windowsOpen: List<Boolean> = List(4) { false },
    val doorsOpen: List<Boolean> = List(4) { false },
    val trunkOpen: Boolean? = null,
    val hoodOpen: Boolean? = null,
    val washerFluidLow: Boolean? = null,
    val brakeFluidWarning: Boolean? = null,
    val keyFobLow: Boolean? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val odometerMiles: Double? = null,
    val electricRangeMiles: Int? = null,
    val fuelRangeMiles: Int? = null,
    val combinedRangeMiles: Int? = null,
    val locationObserved: Instant? = null,
    val locationHdop: Double? = null
) {
    fun freshAt(now: Instant) = isFreshObservation(observed, now)

    /** Primary energy percentage (EV traction battery, or fuel tank % on ICE models). */
    fun energyPercent(): Int? = battery ?: fuelLevel

    /** True when traction battery (or fuel) is <= 20% or estimated range is <= 45 mi. */
    fun isLowEnergy(): Boolean {
        val pct = energyPercent()
        return (pct != null && pct <= 20) || (rangeMiles != null && rangeMiles <= 45)
    }

    /** True when Genesis reports a DC fast charger plug (batteryPlugin == 1). */
    fun isDcPlugged(): Boolean = pluggedIn == true && chargePlugType == 1

    /** Active target charge limit matching the connected plug type (DC if plug==1, otherwise AC). */
    fun activeChargeLimit(): Int? = if (isDcPlugged()) (dcChargeLimit ?: acChargeLimit) else acChargeLimit

    /**
     * True when the vehicle is plugged in, not actively charging, and its battery has reached
     * (or exceeded) the active charger's configured target limit.
     */
    fun isChargeLimitReached(chargingActiveOverride: Boolean? = null): Boolean {
        if (pluggedIn != true) return false
        val isCharging = chargingActiveOverride ?: (charging == true)
        if (isCharging) return false
        val pct = battery ?: return false
        val target = activeChargeLimit() ?: return false
        return pct >= target
    }

    /**
     * Real directional energy flow for UI bar animations:
     * - CHARGING (left -> right): actively charging
     * - DRAINING (right -> left): actively driving OR unplugged while climate is active
     * - IDLE (static): parked, idle, or plugged-in paused
     */
    fun energyFlowDirection(now: Instant, climateActiveOverride: Boolean? = null): EnergyFlow {
        if (charging == true) return EnergyFlow.CHARGING
        val climateRunning = climateActiveOverride ?: (climateOn == true)
        if (!freshAt(now) || pluggedIn != false) return EnergyFlow.IDLE
        if (driving == true) return EnergyFlow.DRAINING
        if (climateRunning) return EnergyFlow.DRAINING
        return EnergyFlow.IDLE
    }
}

interface StatusSource {
    fun vehicles(): List<Vehicle>
    fun cachedStatus(id: String): Report?
}

enum class Scenario(val label: String) {
    NORMAL("Normal"), STALE("Stale report"), PARTIAL("Missing fields"),
    OFFLINE("Offline"), EXPIRED("Session expired"), LIMITED("Rate limited"), EMPTY("No vehicles")
}

class DemoSource(private val scenario: Scenario, private val started: Instant) : StatusSource {
    private val fleet = listOf(
        Vehicle("demo-1", "2025 Electrified GV70 · Silver"),
        Vehicle("demo-2", "2025 Electrified GV70 · Black")
    )
    override fun vehicles() = when (scenario) {
        Scenario.EMPTY, Scenario.EXPIRED -> emptyList()
        else -> fleet
    }

    override fun cachedStatus(id: String): Report? {
        if (vehicles().none { it.id == id }) return null
        val time = if (scenario == Scenario.STALE) started.minusSeconds(3600) else started
        return when (scenario) {
            Scenario.OFFLINE, Scenario.LIMITED -> null
            Scenario.PARTIAL -> Report(id, null, 61, null, null, null)
            else -> if (id == fleet.first().id) Report(id, time, 76, 218, true, false)
                else Report(id, time, 43, 119, false, true)
        }
    }
}

data class Read(val vehicleId: String, val revision: Long)
data class Session(
    val selected: Vehicle? = null,
    val revision: Long = 0,
    val report: Report? = null,
    val retrieved: Instant? = null
) {
    fun select(vehicle: Vehicle?) = Session(vehicle, revision + 1)
    fun request() = selected?.let { Read(it.id, revision) }
    fun receive(read: Read, value: Report?, now: Instant): Session {
        if (read != request() || (value != null && value.vehicleId != read.vehicleId)) return this
        return copy(report = value, retrieved = now, revision = revision + 1)
    }
    fun refresh(source: StatusSource, now: Instant): Session {
        val read = request() ?: return this
        return receive(read, source.cachedStatus(read.vehicleId), now)
    }
}
