package org.opengenesis.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class EfficiencyTest {
    private val nowMs = Instant.parse("2026-12-30T15:00:00Z").toEpochMilli()
    private val hour = 3_600_000L

    @Test fun coldStartAndShortTripsStayPendingUntilBucketThreshold() {
        val samples = listOf(
            EfficiencySample(nowMs - 4 * hour, 10_000.0, 80),
            EfficiencySample(nowMs - 2 * hour, 10_006.0, 78) // 6 mi, 2% -> below 10 mi & 5% bucket
        )
        val summary = EfficiencyAnalyzer.compute(samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC)
        assertTrue(summary.legs.isEmpty())
        assertNull(summary.avgBaseEff)
        assertEquals(6.0, summary.pendingMiles, 0.01)
        assertEquals(2, summary.pendingPct)
    }

    @Test fun bucketsSmallTripsIntoSmoothAccurateLegs() {
        val samples = listOf(
            EfficiencySample(nowMs - 10 * hour, 10_000.0, 80),
            EfficiencySample(nowMs - 8 * hour, 10_006.0, 78),
            EfficiencySample(nowMs - 6 * hour, 10_012.0, 76),
            EfficiencySample(nowMs - 4 * hour, 10_018.0, 74) // total: 18 mi, 6% -> 4.44 kWh -> 4.054 mi/kWh
        )
        val summary = EfficiencyAnalyzer.compute(samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC)
        assertEquals(1, summary.legs.size)
        val leg = summary.legs.single()
        assertEquals(18.0, leg.deltaMiles, 0.01)
        assertEquals(6, leg.deltaPct)
        assertEquals(74.0 * 0.06, leg.energyUsed, 0.01)
        assertEquals(18.0 / (74.0 * 0.06), leg.baseEff, 0.01)
        assertEquals(summary.avgBaseEff!!, leg.baseEff, 0.001)
    }

    @Test fun separatesParkedPreWarmDrainFromDrivingEfficiency() {
        val samples = listOf(
            EfficiencySample(nowMs - 12 * hour, 14_200.0, 80),
            EfficiencySample(nowMs - 11 * hour, 14_200.0, 77, climateOn = true), // 3% stationary pre-warm
            EfficiencySample(nowMs - 8 * hour, 14_222.2, 67) // 22.2 mi, 10% (7.4 kWh) -> exactly 3.0 mi/kWh
        )
        val summary = EfficiencyAnalyzer.compute(samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC)
        assertEquals(1, summary.legs.size)
        assertEquals(3.0, summary.avgBaseEff!!, 0.01)
        assertEquals(74.0 * 0.03, summary.parkedEnergy, 0.01)
        assertEquals(222, summary.realFullRangeMiles)
    }

    @Test fun tracksChargeEventAndFlushesPriorPartialLeg() {
        val samples = listOf(
            EfficiencySample(nowMs - 20 * hour, 5_000.0, 60),
            EfficiencySample(nowMs - 18 * hour, 5_009.0, 56), // 9 mi, 4% -> flushed when charge starts (>=6 mi & >=3%)
            EfficiencySample(nowMs - 12 * hour, 5_009.0, 80, charging = true, pluggedIn = true),
            EfficiencySample(nowMs - 4 * hour, 5_031.2, 70)   // 22.2 mi, 10% -> tagged with 56%->80% charge event
        )
        val summary = EfficiencyAnalyzer.compute(samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC)
        assertEquals(2, summary.legs.size)
        assertNull(summary.legs[0].chargeEvent)
        val charge = requireNotNull(summary.legs[1].chargeEvent)
        assertEquals(56, charge.fromPct)
        assertEquals(80, charge.toPct)
        assertEquals(74.0 * 0.24, charge.addedEnergy, 0.01)
    }

    @Test fun rejectsBackwardsOdometerAndUntrackedChargeJumps() {
        val samples = listOf(
            EfficiencySample(nowMs - 30 * hour, 20_000.0, 80),
            EfficiencySample(nowMs - 28 * hour, 19_995.0, 78), // corrupt backwards odo -> ignored
            EfficiencySample(nowMs - 20 * hour, 20_400.0, 75), // 400 mi on 5% -> impossible, untracked charge -> resets cleanly
            EfficiencySample(nowMs - 10 * hour, 20_422.2, 65)  // clean 22.2 mi / 10% -> 3.0 mi/kWh
        )
        val summary = EfficiencyAnalyzer.compute(samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC)
        assertEquals(1, summary.legs.size)
        assertEquals(22.2, summary.legs.single().deltaMiles, 0.01)
        assertEquals(3.0, summary.avgBaseEff!!, 0.01)
    }

    @Test fun capacityCalibrationRecalculatesHistoryImmediately() {
        val samples = listOf(
            EfficiencySample(nowMs - 8 * hour, 1_000.0, 80),
            EfficiencySample(nowMs - 2 * hour, 1_030.0, 70) // 30 mi on 10%
        )
        val at74 = EfficiencyAnalyzer.compute(samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC)
        val at80 = EfficiencyAnalyzer.compute(samples, isEv = true, capacity = 80.0, nowMs = nowMs, zone = ZoneOffset.UTC)
        assertEquals(30.0 / 7.4, at74.avgBaseEff!!, 0.01)
        assertEquals(30.0 / 8.0, at80.avgBaseEff!!, 0.01)
    }

    @Test fun defaultUsableCapacitiesCoverAllGenesisPowertrains() {
        assertEquals(74.0, defaultUsableCapacity("GV70 EV", isEv = true), 0.01)
        assertEquals(74.0, defaultUsableCapacity("GV60", isEv = true), 0.01)
        assertEquals(83.0, defaultUsableCapacity("G80 EV", isEv = true), 0.01)
        assertEquals(17.4, defaultUsableCapacity("GV70", isEv = false), 0.01)
        assertEquals(21.1, defaultUsableCapacity("GV80", isEv = false), 0.01)
        assertEquals(15.8, defaultUsableCapacity("G70", isEv = false), 0.01)
        assertEquals(17.2, defaultUsableCapacity("G80", isEv = false), 0.01)
        assertEquals(19.3, defaultUsableCapacity("G90", isEv = false), 0.01)
    }

    @Test fun editAndDeleteOverridesUpdateSingleLegWithoutDisturbingNeighbors() {
        val t1 = nowMs - 20 * hour
        val t2 = nowMs - 10 * hour
        val samples = listOf(
            EfficiencySample(nowMs - 30 * hour, 10_000.0, 90),
            EfficiencySample(t1, 10_022.2, 80), // leg 1: 22.2 mi, 10% -> 3.0 mi/kWh
            EfficiencySample(t2, 10_051.8, 70)  // leg 2: 29.6 mi, 10% -> 4.0 mi/kWh
        )
        val baseline = EfficiencyAnalyzer.compute(samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC)
        assertEquals(2, baseline.legs.size)

        // Delete leg 1 -> leg 2 stays completely intact at 4.0 mi/kWh
        val deleted = EfficiencyAnalyzer.compute(
            samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC,
            overrides = mapOf(t1 to LegOverride(t1, deleted = true))
        )
        assertEquals(1, deleted.legs.size)
        assertEquals(t2, deleted.legs.single().timestampMs)
        assertEquals(4.0, deleted.avgBaseEff!!, 0.01)

        // Edit leg 1 to 29.6 mi / 10% -> both legs now 4.0 mi/kWh and marked edited
        val edited = EfficiencyAnalyzer.compute(
            samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC,
            overrides = mapOf(t1 to LegOverride(t1, deltaMiles = 29.6, deltaPct = 10))
        )
        assertEquals(2, edited.legs.size)
        assertTrue(edited.legs[0].edited)
        assertFalse(edited.legs[1].edited)
        assertEquals(4.0, edited.avgBaseEff!!, 0.01)

        val oneKm = 1.0 / 1.60934
        val metric = EfficiencyAnalyzer.compute(
            samples, isEv = true, capacity = 74.0, nowMs = nowMs, zone = ZoneOffset.UTC,
            overrides = mapOf(t1 to LegOverride(t1, deltaMiles = oneKm, deltaPct = 1))
        )
        assertEquals(oneKm, metric.legs.first().deltaMiles, 0.00001)
    }
}
