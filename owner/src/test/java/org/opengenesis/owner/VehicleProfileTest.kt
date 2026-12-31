package org.opengenesis.owner

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.defaultUsableCapacity

class VehicleProfileTest {
    private val electric = Controls(ev = true, climate = true, generation = 3, heat = emptyList(), modelCode = "GV60")
    private val gas = electric.copy(ev = false, charging = false, modelCode = "G70")

    @Test fun sampleProfilesRouteRangeAndUseOnlyTheirOwnEnergySource() {
        for (model in GenesisModelSilhouette.entries) for (year in model.years) {
            val profile = GarageAppearance(model, year, GENESIS_PAINTS.first())
            val sample = profile.sampleDashboard(Instant.EPOCH)
            val ev = model.isEvDefault
            assertEquals("sample", sample.report.vehicleId)
            assertTrue(sample.car.name.contains(year.toString()))
            assertEquals(if (ev) SubScreen.CHARGING else SubScreen.EFFICIENCY, sample.controls.rangeDestination())
            assertEquals(68, sample.report.powertrainPercent(ev))
            assertNull(sample.report.powertrainPercent(!ev))
            assertEquals(ev, sample.report.acChargeLimit != null)
            assertEquals(ev, sample.report.pluggedIn != null)
            assertEquals(ev, sample.controls.charging)
            assertFalse(profile.conflictsWith(ev))
            assertTrue(profile.conflictsWith(!ev))
            assertFalse(profile.conflictsWith(null))
        }
    }

    @Test fun gv80CannotTurnBatteryTelemetryIntoFuelOrOverrideAnEvCapacity() {
        val gv80 = GarageAppearance.fromSaved("GV80_SUV", 2026, "NRB")
        assertTrue(gv80.conflictsWith(electric.ev))
        assertEquals("GV60", gv80.capacityModel(electric))
        assertEquals(21.1, defaultUsableCapacity(gv80.capacityModel(gas), false), 0.01)
        val report = gv80.sampleDashboard(Instant.EPOCH).report.copy(battery = 12)
        assertEquals(68, report.powertrainPercent(false))
        assertEquals(12, report.powertrainPercent(true))
    }

    @Test fun overridesTakePriorityAndInvalidValuesUseTheProfile() {
        assertEquals(19.0, resolveCapacity(19.0, "GV80", false), 0.01)
        assertEquals(21.1, resolveCapacity(74.0, "GV80", false), 0.01)
        assertEquals(81.0, resolveCapacity(81.0, "GV60", true), 0.01)
        assertEquals(74.0, resolveCapacity(Double.NaN, "GV60", true), 0.01)
    }

    @Test fun savedControlsCannotExposeUnavailableFeatures() {
        val pinned = listOf("charge", "climate", "lock")
        assertEquals(listOf("climate", "lock"), effectiveHomeControls(pinned, gas))
        assertEquals(listOf("lock"), effectiveHomeControls(pinned, gas.copy(climate = false)))
        assertEquals(pinned, effectiveHomeControls(pinned, electric))
    }

    @Test fun chargingRequiresBothElectricPowertrainAndChargingSupport() {
        assertEquals(SubScreen.EFFICIENCY, gas.copy(charging = true).rangeDestination())
        assertEquals(SubScreen.EFFICIENCY, electric.copy(charging = false).rangeDestination())
        assertEquals(SubScreen.CHARGING, electric.rangeDestination())
        assertEquals(SubScreen.EFFICIENCY, electric.copy(supported = false).rangeDestination())
        assertEquals(gas.modelCode, GarageAppearance.fromSaved(null, -1, null).capacityModel(gas))
    }
}
