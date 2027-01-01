package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.Climate
import org.opengenesis.core.ClimatePreset
import org.opengenesis.core.WeeklySchedule
import java.time.LocalDate
import java.time.ZoneId

class ScheduleOverviewTest {
    private val now = LocalDate.of(2026, 1, 5).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant()
    private val preset = ClimatePreset("a", "Commute", Climate())
    private val morning = WeeklySchedule("morning", 7, 30, setOf(1, 2), preset.id)

    @Test fun ordersByNextRunAndKeepsPausedLast() {
        val paused = morning.copy(id = "paused", enabled = false)
        val evening = morning.copy(id = "evening", hour24 = 17)
        val result = scheduleOverview(listOf(paused, morning, evening), listOf(preset), now)
        assertEquals(listOf(evening, morning, paused), result.ordered)
        assertEquals("Next · Today at 5:30 PM", result.summary)
        assertEquals(preset, result.preset)
    }

    @Test fun ignoresMissingPresetWhenChoosingNextRun() {
        val missing = morning.copy(id = "missing", hour24 = 9, presetId = "gone")
        val result = scheduleOverview(listOf(missing, morning), listOf(preset), now)
        assertEquals("Next · Tomorrow at 7:30 AM", result.summary)
        assertEquals(morning, result.ordered.first())
    }

    @Test fun distinguishesEmptyAndPaused() {
        assertEquals("Tap to create a schedule", scheduleOverview(emptyList(), emptyList(), now).summary)
        val paused = scheduleOverview(listOf(morning.copy(enabled = false)), listOf(preset), now)
        assertEquals("1 schedule · Paused", paused.summary)
        assertNull(paused.preset)
    }
}
