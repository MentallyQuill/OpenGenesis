package org.opengenesis.core

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class RemoteTest {
    private val sent = Instant.parse("2026-01-01T00:00:00Z")
    private val now = sent.plusSeconds(60)
    private val prior = Report("a", sent.minusSeconds(15), 80, 220, true, false)
    private val active = prior.copy(observed = sent.plusSeconds(10), climateOn = true)
    private val request = Request(Remote.START, Climate().seat(0, 8), prior, sent, true)

    @Test fun requireNewMatchingReport() {
        assertTrue(request.matches(active, now))
        assertFalse(request.matches(active.copy(vehicleId = "other"), now))
        assertFalse(request.matches(active.copy(observed = sent), now))
        assertFalse(request.matches(active.copy(observed = null), now))
        assertFalse(request.matches(active.copy(observed = now.plusSeconds(1)), now))
        assertFalse(request.matches(active.copy(climateOn = null), now))
    }

    @Test fun separateCabinAndSeats() {
        assertFalse(request.heatMatches(active, now))
        assertFalse(request.heatMatches(active.copy(seats = listOf(6)), now))
        assertTrue(request.heatMatches(active.copy(seats = listOf(8)), now))
        assertFalse(request.copy(climate = Climate()).heatMatches(active, now))
    }

    @Test fun lockAndStopRequireExplicitValues() {
        assertTrue(request.copy(action = Remote.LOCK).matches(active, now))
        assertFalse(request.copy(action = Remote.UNLOCK).matches(active.copy(locked = null), now))
        assertTrue(request.copy(action = Remote.UNLOCK).matches(active.copy(locked = false), now))
        assertTrue(request.copy(action = Remote.STOP).matches(active.copy(climateOn = false), now))
    }

    @Test fun favoriteChecksSeatSupportBeforeLoading() {
        val value = Climate(75, true, rearMirrorDefrost = true, steeringWheelHeat = true).seat(0, 7)
        val levels = listOf(listOf(7), emptyList(), emptyList(), emptyList())
        assertEquals(value, Climate.restore(value.encode(), levels))
        assertEquals(Climate(75, true).seat(0, 7), Climate.restore("75,true,7222", levels))
        assertNull(Climate.restore(value.encode(), List(4) { emptyList() }))
        assertNull(Climate.restore("75,true,9722", levels))
        assertNull(Climate.restore("corrupt", levels))
    }

    @Test fun rejectInvalidTemperatureAndSeatCodes() {
        assertEquals(62, Climate(62).temperature)
        assertEquals(82, Climate(82).temperature)
        assertThrows(IllegalArgumentException::class.java) { Climate(61) }
        assertThrows(IllegalArgumentException::class.java) { Climate(83) }
        assertThrows(IllegalArgumentException::class.java) { Climate().seat(1, 3) }
    }

    @Test fun heating1BitmaskMatchesUsBluelink() {
        assertEquals(0, Climate(rearMirrorDefrost = false, steeringWheelHeat = false).heating1Code())
        assertEquals(2, Climate(rearMirrorDefrost = true, steeringWheelHeat = false).heating1Code())
        assertEquals(3, Climate(rearMirrorDefrost = false, steeringWheelHeat = true).heating1Code())
        assertEquals(4, Climate(rearMirrorDefrost = true, steeringWheelHeat = true).heating1Code())
    }

    @Test fun statusLabelTracksDeliveryUntilNewReport() {
        val pending = listOf(request.copy(delivery = Delivery.PENDING))
        assertEquals("Climate · awaiting update", pending.statusLabel(prior, now, climate = true))
        assertEquals("Locked", pending.statusLabel(prior, now, climate = false))

        val confirmed = listOf(request.copy(delivery = Delivery.SUCCESS))
        assertEquals("Climate start confirmed", confirmed.statusLabel(prior, now, climate = true))
        assertEquals("Climate on", confirmed.statusLabel(active, now, climate = true))

        val failed = listOf(request.copy(delivery = Delivery.ERROR))
        assertEquals("Climate · command failed", failed.statusLabel(prior, now, climate = true))

        val unlocked = listOf(request.copy(action = Remote.UNLOCK, delivery = Delivery.SUCCESS))
        assertEquals("Unlock confirmed", unlocked.statusLabel(prior, now, climate = false))
    }

    @Test fun illuminationRequiresConfirmation() {
        assertFalse(listOf(request.copy(delivery = Delivery.PENDING)).climateIlluminated(prior, now))
        assertFalse(listOf(request.copy(delivery = Delivery.UNKNOWN)).climateIlluminated(prior, now))
        assertTrue(listOf(request.copy(delivery = Delivery.SUCCESS)).climateIlluminated(prior, now))
        assertTrue(emptyList<Request>().climateIlluminated(active, now))
        assertFalse(listOf(request.copy(action = Remote.STOP, before = active, sent = sent.plusSeconds(20), delivery = Delivery.SUCCESS)).climateIlluminated(active, now))
    }

    @Test fun blockedActionsAllowAlternatingAndBlockAmbiguousReplays() {
        val started = listOf(request.copy(delivery = Delivery.SUCCESS))
        assertTrue(Remote.START in started.blockedActions(prior, now))
        assertFalse(Remote.STOP in started.blockedActions(prior, now))
        val stoppedReport = active.copy(climateOn = false)
        assertFalse(Remote.START in started.blockedActions(stoppedReport, now))

        val ambiguous = listOf(request.copy(acknowledged = false, delivery = Delivery.UNKNOWN))
        assertTrue(Remote.START in ambiguous.blockedActions(stoppedReport, now))
        assertFalse(Remote.STOP in ambiguous.blockedActions(stoppedReport, now))

        val failed = listOf(request.copy(delivery = Delivery.ERROR))
        assertFalse(Remote.START in failed.blockedActions(prior, now))
    }

    @Test fun energyFlowAndLowEnergyRules() {
        val parked = prior.copy(battery = 74, rangeMiles = 178, charging = false, pluggedIn = false, driving = false, climateOn = false)
        assertEquals(EnergyFlow.IDLE, parked.energyFlowDirection(now))
        assertFalse(parked.isLowEnergy())

        val charging = parked.copy(charging = true, pluggedIn = true)
        assertEquals(EnergyFlow.CHARGING, charging.energyFlowDirection(now))

        val driving = parked.copy(driving = true)
        assertEquals(EnergyFlow.DRAINING, driving.energyFlowDirection(now))

        val unpluggedClimate = parked.copy(pluggedIn = false, climateOn = true)
        assertEquals(EnergyFlow.DRAINING, unpluggedClimate.energyFlowDirection(now))

        assertEquals(EnergyFlow.IDLE, driving.energyFlowDirection(sent.plusSeconds(285)))
        assertEquals(EnergyFlow.IDLE, unpluggedClimate.energyFlowDirection(sent.plusSeconds(285)))
        assertEquals(EnergyFlow.IDLE, driving.copy(observed = null).energyFlowDirection(now))
        assertEquals(EnergyFlow.IDLE, driving.copy(pluggedIn = true).energyFlowDirection(now))
        assertEquals(EnergyFlow.IDLE, driving.copy(observed = now.plusSeconds(30)).energyFlowDirection(now))

        val pluggedClimate = parked.copy(pluggedIn = true, climateOn = true)
        assertEquals(EnergyFlow.IDLE, pluggedClimate.energyFlowDirection(now))

        assertTrue(parked.copy(battery = 20).isLowEnergy())
        assertTrue(parked.copy(rangeMiles = 45).isLowEnergy())

        // Charge limit reached respects AC vs DC plug type
        val atAcLimit = parked.copy(battery = 80, pluggedIn = true, chargePlugType = 2, charging = false, acChargeLimit = 80, dcChargeLimit = 100)
        assertTrue(atAcLimit.isChargeLimitReached())
        assertFalse(atAcLimit.copy(charging = true).isChargeLimitReached())
        assertFalse(atAcLimit.copy(battery = 74).isChargeLimitReached())
        assertFalse(atAcLimit.copy(chargePlugType = 1).isChargeLimitReached()) // DC plug checks 100% DC limit
        assertTrue(atAcLimit.copy(chargePlugType = 1, battery = 100).isChargeLimitReached())
    }

    @Test fun extendedClimateRoundTrip() {
        val ext = Climate(78, true, rearMirrorDefrost = true, steeringWheelHeat = true, extended = true)
        val restored = Climate.restore(ext.encode(), List(4) { emptyList() })
        assertEquals(ext, restored)
    }
}
