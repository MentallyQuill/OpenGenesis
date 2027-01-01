package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.vehicleKey
import java.time.Instant

class UnifiedGarageTest {
    @Test fun remoteTroubleshootingUsesOnlyRequestedOptions() {
        val climate = org.opengenesis.core.Climate(seats = listOf(6, 2, 2, 2), steeringWheelHeat = true)
        val failure = failedRemote("Start climate")
        assertEquals(listOf("Steering wheel heat", "Front seat heating"),
            failure.forRequest(org.opengenesis.core.Remote.START, climate).options)
        assertTrue(failure.forRequest(org.opengenesis.core.Remote.LOCK, climate).options.isEmpty())
        assertFalse(reviewRemoteSupport(429, "", ""))
        assertFalse(reviewRemoteSupport(400, "", "HT_533"))
        assertFalse(reviewRemoteSupport(503, "", ""))
        assertTrue(reviewRemoteSupport(400, "5031", ""))
    }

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

    private val sample = CustomProfile("Kia", "Niro", 2025, Drive.PHEV, "Installed", "Installed", "")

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

    @Test fun separateSeatRowsAndDefrostRestrictionsApplyToQuickAndScheduledStarts() {
        val available = Controls(ev = true, climate = true, generation = 3, heat = List(4) { listOf(6,7,8) })
        val features = sample.copy(rearSeats = "Absent", steering = "Absent", mirrors = "Absent",
            locks = "Absent", limits = "Absent")
        val safe = available.restrict(features)
        assertTrue(safe.charging)
        assertFalse(safe.limits)
        assertFalse(safe.locks)
        assertEquals("6722", features.filterSeatCodes("6788"))
        val request = org.opengenesis.core.Climate(seats = listOf(6,7,8,8), rearMirrorDefrost = true, steeringWheelHeat = true)
        val result = request.sanitizeFor(safe)
        assertEquals(listOf(6,7,2,2), result.seats)
        assertEquals(2, request.presetSeatHeatLevel(safe))
        assertEquals(0, request.presetSeatHeatLevel(safe.copy(heat = List(4) { emptyList() })))
        assertEquals(3, request.presetSeatHeatLevel(available))
        assertFalse(result.rearMirrorDefrost)
        assertFalse(result.steeringWheelHeat)
        assertTrue(available.restrict(sample.copy(charging = "Absent")).let { !it.charging && !it.limits })
    }

    @Test fun manuallyInstalledFeaturesCannotGrantCommands() {
        val unavailable = Controls(ev = true, climate = false, charging = false, locks = false, limits = false,
            generation = 3, heat = List(4) { emptyList() }, steeringWheel = false, rearMirror = false)
        val profile = sample.copy(locks = "Installed", charging = "Installed", limits = "Installed",
            steering = "Installed", mirrors = "Installed", rearSeats = "Installed")
        assertEquals(unavailable, unavailable.restrict(profile))
    }

    @Test fun catalogEquipmentSuppliesPowertrainWithoutGrantingServiceAuthority() {
        val details = CustomProfile("Genesis", "GV60", 2026, Drive.GAS,
            "Installed", "Installed", "")
        val profile = GarageAppearance(GenesisModelSilhouette.GV60, 2026, GENESIS_PAINTS.first(), equipment = details)
        assertEquals(Drive.GAS, profile.selectedDrive)
        assertFalse(profile.conflictsWith(false))
        assertTrue(profile.conflictsWith(true))
        val dashboard = profile.sampleDashboard(Instant.EPOCH)
        assertEquals(Drive.GAS, dashboard.controls.drive)
        assertFalse(dashboard.controls.charging)
        assertEquals("GV60", dashboard.controls.modelCode)
    }

    @Test fun absentClimateLocationAndCameraReduceRequestsAndControls() {
        val available = Controls(ev = true, climate = true, generation = 3,
            heat = List(4) { listOf(6, 7, 8) }, camera = true, location = true)
        val features = sample.copy(climate = "Absent", camera = "Absent", location = "Absent")
        val restricted = available.restrict(features)
        assertFalse(restricted.climate)
        assertFalse(restricted.camera)
        assertFalse(restricted.location)
        assertTrue(restricted.heat.all { it.isEmpty() })
        val request = org.opengenesis.core.Climate(seats = listOf(6, 7, 8, 8),
            rearMirrorDefrost = true, steeringWheelHeat = true)
        val safe = features.sanitizeClimate(request)
        assertEquals(listOf(2, 2, 2, 2), safe.seats)
        assertFalse(safe.rearMirrorDefrost)
        assertFalse(safe.steeringWheelHeat)
        val unsupported = available.copy(camera = false, location = false, climate = false, charging = false,
            limits = false, locks = false, heat = List(4) { emptyList() }, steeringWheel = false, rearMirror = false)
        val installed = features.copy(climate = "Installed", camera = "Installed", location = "Installed",
            seats = "Installed", rearSeats = "Installed", steering = "Installed", mirrors = "Installed",
            charging = "Installed", limits = "Installed", locks = "Installed")
        assertEquals(unsupported, unsupported.restrict(installed))
    }

    @Test fun equipmentChoicesHaveTwoLabelsAndNormalizeLegacyValues() {
        assertEquals("Supported", equipmentLabel("Unknown"))
        assertEquals("Supported", equipmentLabel("Installed"))
        assertEquals("Unsupported", equipmentLabel("Absent"))
        assertEquals("Unsupported", equipmentLabel("Unequipped"))
        assertEquals("Installed", equipmentValue("Supported"))
        assertEquals("Absent", equipmentValue("Unsupported"))
        val legacy = sample.copy(seats = "Unknown", climate = "Unknown", rearSeats = "Unknown",
            steering = "Unknown", mirrors = "Unknown", charging = "Unknown", limits = "Unknown",
            locks = "Unknown", camera = "Unknown", location = "Unknown")
        val normalized = legacy.normalizedEquipment()
        assertEquals("Installed", normalized.seats)
        assertEquals("Installed", normalized.climate)
        assertEquals("Installed", normalized.rearSeats)
        assertEquals("Installed", normalized.location)
    }

    @Test fun newAndLegacyProfilesHaveIntentionalEquipmentDefaults() {
        val legacy = blankProfile("Genesis", "Installed").normalizedEquipment()
        assertEquals("Installed", legacy.seats)
        assertEquals("Installed", legacy.climate)
        assertEquals("Installed", legacy.steering)
        assertEquals("Installed", legacy.charging)
        assertEquals("Installed", legacy.camera)
        val fresh = blankProfile().normalizedEquipment()
        assertEquals("Absent", fresh.seats)
        assertEquals("Absent", fresh.climate)
        assertEquals("Absent", fresh.steering)
        assertEquals("Absent", fresh.charging)
        assertEquals("Absent", fresh.camera)
    }

    @Test fun storedClimateSessionsSanitizeInvalidSeatCodes() {
        val session = ClimateSessionState(confirmedAtMs = 0L, seats = listOf(1, 6, 9, 8))
        assertEquals(listOf(2, 6, 2, 8), session.toClimate().seats)
        assertEquals(List(4) { 2 }, ClimateSessionState(confirmedAtMs = 0L, seats = listOf(6)).toClimate().seats)
    }

    @Test fun climateTimerRulerStartsAtNowAndUsesExpectedIntervals() {
        assertEquals(listOf(0, 10, 15, 20, 30, 45, 60), CLIMATE_TIMER_OPTIONS)
    }

    @Test fun timerGaugeMapsPositionsToNonuniformDetents() {
        assertEquals(0, timerOptionForPosition(CLIMATE_TIMER_OPTIONS, 0f))
        assertEquals(20, timerOptionForPosition(CLIMATE_TIMER_OPTIONS, 3f))
        assertEquals(20, timerOptionForPosition(CLIMATE_TIMER_OPTIONS, 3.49f))
        assertEquals(30, timerOptionForPosition(CLIMATE_TIMER_OPTIONS, 3.5f))
        assertEquals(60, timerOptionForPosition(CLIMATE_TIMER_OPTIONS, 6f))
        assertEquals(-1, timerOptionForPosition(emptyList(), 3f))
        assertEquals(3, timerIndexForValue(CLIMATE_TIMER_OPTIONS, 22))
        assertEquals(4, timerIndexForValue(CLIMATE_TIMER_OPTIONS, 35))
    }

    @Test fun climateRulerRoundTripsEveryDelayStop() {
        for (minutes in CLIMATE_TIMER_OPTIONS) {
            val index = timerIndexForValue(CLIMATE_TIMER_OPTIONS, minutes)
            assertEquals(minutes, timerOptionForPosition(CLIMATE_TIMER_OPTIONS, index.toFloat()))
        }
    }

    @Test fun updateNotificationsUseOneCombinedToggle() {
        assertFalse(updateNotificationsEnabled(false, false))
        assertFalse(updateNotificationsEnabled(true, false))
        assertFalse(updateNotificationsEnabled(false, true))
        assertTrue(updateNotificationsEnabled(true, true))
    }
}
