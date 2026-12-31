package org.opengenesis.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleTest {
    private val zone = ZoneId.of("America/Denver")

    @Test fun defaultsCoverWarmCoolDefrost() {
        val presets = ClimatePreset.defaults()
        assertEquals(3, presets.size)
        val heatUp = presets.first { it.id == "warmup" }
        assertEquals("Heat-Up", heatUp.name)
        assertEquals(82, heatUp.climate.temperature)
        assertTrue(heatUp.climate.defrost)
        assertTrue(heatUp.climate.rearMirrorDefrost)
        assertTrue(heatUp.climate.steeringWheelHeat)
        assertTrue(heatUp.climate.extended)
        assertEquals(listOf(8, 8, 2, 2), heatUp.climate.seats)
        assertEquals(0, heatUp.delayMinutes)

        val coolDown = presets.first { it.id == "cooldown" }
        assertEquals("Cool-Down", coolDown.name)
        assertEquals(62, coolDown.climate.temperature)
        assertFalse(coolDown.climate.defrost)

        assertTrue(presets.first { it.id == "defrost" }.climate.defrost)
        assertEquals(30, ClimatePreset("delayed", "Morning", Climate(76), delayMinutes = 30).delayMinutes)
        assertThrows(IllegalArgumentException::class.java) {
            ClimatePreset("bad", "Bad", Climate(72), delayMinutes = 125)
        }
    }

    @Test fun weeklyScheduleNextTriggerHandlesSameDayAndNextWeek() {
        // 2026-12-29 is Tuesday (sunZero = 2)
        val tuesdayMorning = ZonedDateTime.of(2026, 12, 29, 8, 30, 0, 0, zone)
        val tuesdayNine = WeeklySchedule("s1", hour24 = 9, minute = 0, days = setOf(2), presetId = "warmup")
        assertEquals(ZonedDateTime.of(2026, 12, 29, 9, 0, 0, 0, zone), tuesdayNine.nextTrigger(tuesdayMorning))

        val tuesdayAfter = ZonedDateTime.of(2026, 12, 29, 9, 5, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2027, 1, 5, 9, 0, 0, 0, zone), tuesdayNine.nextTrigger(tuesdayAfter))
        assertNull(tuesdayNine.copy(enabled = false).nextTrigger(tuesdayMorning))
    }

    @Test fun queuedAlarmMustStillMatchTheCurrentSchedule() {
        val at = ZonedDateTime.of(2026, 12, 29, 9, 0, 0, 0, zone)
        val schedule = WeeklySchedule("a", 9, 0, setOf(2), "warmup")
        assertTrue(schedule.matchesAlarm(at, "warmup"))
        assertTrue(schedule.copy(days = emptySet()).matchesAlarm(at, "warmup"))
        assertFalse(schedule.copy(minute = 1).matchesAlarm(at, "warmup"))
        assertFalse(schedule.copy(days = setOf(3)).matchesAlarm(at, "warmup"))
        assertFalse(schedule.copy(enabled = false).matchesAlarm(at, "warmup"))
        assertFalse(schedule.matchesAlarm(at, "cooldown"))
        assertFalse(schedule.matchesAlarm(at.plusSeconds(1), "warmup"))
    }

    @Test fun alarmValidationUsesTheSameDaylightSavingRulesAsNextTrigger() {
        val spring = WeeklySchedule("spring", 2, 30, setOf(0), "warmup")
        val afterGap = ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0, zone)
        assertTrue(spring.matchesAlarm(afterGap, "warmup"))
        val fall = spring.copy(hour24 = 1)
        val repeated = ZonedDateTime.of(2026, 11, 1, 1, 30, 0, 0, zone)
        assertTrue(fall.matchesAlarm(repeated.withEarlierOffsetAtOverlap(), "warmup"))
        assertFalse(fall.matchesAlarm(repeated.withLaterOffsetAtOverlap(), "warmup"))
    }

    @Test fun delayedClimateKeepsItsSettingsAndRejectsReplacedAlarms() {
        val climate = Climate(76, true, listOf(6, 2, 7, 8), true, true, true)
        val timer = CountdownTimer(600_000L, 10, "quick", climate)
        assertEquals(climate, Climate.restore(timer.climate!!.encode(), List(4) { listOf(6, 7, 8) }))
        assertTrue(timer.matchesAlarm(600_000L, "quick"))
        assertFalse(timer.matchesAlarm(300_000L, "quick"))
        assertFalse(timer.matchesAlarm(600_000L, "warmup"))
        assertEquals(1, timer.remainingMinutes(Instant.ofEpochMilli(599_999L)))
        assertFalse(timer.isActiveAt(Instant.ofEpochMilli(600_000L)))
    }

    @Test fun formattingAndCountdown() {
        val weekdays = WeeklySchedule("s2", hour24 = 7, minute = 10, days = setOf(1, 2, 3, 4, 5), presetId = "warmup")
        assertEquals("7:10 AM", weekdays.formattedTime())
        assertEquals("Weekdays", weekdays.formattedDays())

        val now = Instant.parse("2026-12-29T18:00:00Z")
        val timer = CountdownTimer(now.plusSeconds(45 * 60).toEpochMilli(), 45, "warmup")
        assertTrue(timer.isActiveAt(now))
        assertEquals(45, timer.remainingMinutes(now))
        assertEquals(0, timer.remainingMinutes(now.plusSeconds(46 * 60)))
    }
}
