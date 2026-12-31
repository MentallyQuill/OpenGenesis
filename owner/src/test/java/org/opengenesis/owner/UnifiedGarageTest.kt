package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.vehicleKey
import java.time.Instant

class UnifiedGarageTest {
    @Test fun existingGenesisKeysSurviveAndProvidersAreDistinct() {
        val email = "Test@example.invalid"
        val vin = "DEMO0000000001234"
        val keys = Service.entries.map { vehicleKey(it.identity(email), vin) }
        assertEquals(vehicleKey(email, vin), keys.first())
        assertEquals(3, keys.distinct().size)
        assertEquals("kia:us:test@example.invalid", Service.KIA.identity(" $email "))
        val creds = SavedCredentials(email, "secret", "1234", provider = Service.KIA)
        assertFalse(creds.toString().contains("secret"))
        assertNotEquals(creds.accountId, creds.copy(provider = Service.HYUNDAI).accountId)
    }

    private val sample = CustomProfile("Kia", "Niro", 2025, "", "", Drive.PHEV, "Installed", "Installed", "")

    @Test fun plugInAndRegularHybridsHaveDifferentControlSurfaces() {
        val plug = sample.appearance().sampleDashboard(Instant.EPOCH)
        assertTrue(plug.controls.charging)
        assertFalse(plug.controls.limits)
        assertEquals(SubScreen.HYBRID, plug.controls.rangeDestination())
        assertTrue(plug.report.fuelRangeMiles != null && plug.report.electricRangeMiles != null)
        val report = plug.report.copy(rangeMiles = 22, fuelRangeMiles = 240)
        assertEquals(240, report.efficiencyRange(Drive.PHEV))
        assertNull(report.copy(fuelRangeMiles = null).efficiencyRange(Drive.PHEV))
        val hev = sample.copy(drive = Drive.HEV).appearance().sampleDashboard(Instant.EPOCH)
        assertFalse(hev.controls.charging)
        assertEquals(SubScreen.HYBRID, hev.controls.rangeDestination())
        assertEquals(SubScreen.HYBRID, hev.controls.efficiencyParent())
        assertFalse(hev.canEditTargets())
        assertFalse(plug.canEditTargets())
        val capable = plug.copy(controls = plug.controls.copy(limits = true))
        assertFalse(capable.canEditTargets())
        assertTrue(capable.copy(report = capable.report.copy(dcChargeLimit = 90)).canEditTargets())
        assertNull(hev.report.pluggedIn)
        assertNull(hev.report.acChargeLimit)
    }

    @Test fun hybridFuelAndBatteryWarningsAreIndependent() {
        assertTrue(Drive.HEV.lowEnergyLabels(75, 9).isEmpty())
        assertEquals(listOf("Low fuel · 9%"), Drive.HEV.lowEnergyLabels(9, 80))
        assertEquals(listOf("Low battery · 8%"), Drive.PHEV.lowEnergyLabels(75, 8))
        assertEquals(2, Drive.PHEV.lowEnergyLabels(9, 8).size)
        val report = sample.appearance().sampleDashboard(Instant.EPOCH).report
            .copy(rangeMiles = 9, electricRangeMiles = 9, battery = 8, fuelRangeMiles = 230)
        assertFalse(energyEscalation(report, false, androidx.compose.ui.graphics.Color.White, Drive.PHEV).isLow)
    }

    @Test fun localEquipmentCanOnlyReduceAuthority() {
        val controls = Controls(ev = false, climate = false, generation = 2, heat = List(4) { emptyList() }, service = Service.KIA)
        assertEquals(controls, controls.restrict(sample))
        assertFalse(controls.restrict(sample).charging)
        val reduced = controls.copy(climate = true, heat = List(4) { listOf(6) })
            .restrict(sample.copy(seats = "Absent", climate = "Absent"))
        assertFalse(reduced.climate)
        assertTrue(reduced.heat.all { it.isEmpty() })
        assertEquals(listOf("lock"), effectiveHomeControls(listOf("lock", "horn", "lights", "charge"), reduced))
    }
}
