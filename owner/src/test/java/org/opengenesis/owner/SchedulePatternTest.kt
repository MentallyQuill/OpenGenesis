package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.*

class SchedulePatternTest {
    @Test fun clearingLastDayNeverCreatesAnImplicitRun() {
        val one = SchedulePattern(emptySet(), CalendarRule(), once = true)
        assertTrue(one.hasFuture(8, 0))
        val erased = one.paint(listOf(1), true).paint(listOf(1), false)
        assertTrue(erased.empty)
        assertFalse(erased.hasFuture(8, 0))
    }

    @Test fun noSelectedMonthlyWeeksBlocksSavingUntilResolved() {
        val value = SchedulePattern(setOf(1), CalendarRule(Frequency.MONTHLY, weeks = emptySet()))
        assertFalse(value.hasFuture(8, 0))
        assertTrue(value.frequency(Frequency.WEEKLY).hasFuture(8, 0))
    }

    @Test fun switchingFrequencyKeepsPatternAndDates() {
        val value = SchedulePattern((1..5).toSet(), CalendarRule(Frequency.MONTHLY,
            weeks = setOf(1, 3), added = setOf(20458L), skipped = setOf(20459L)))
        assertEquals(value, value.frequency(Frequency.WEEKLY).frequency(Frequency.MONTHLY))
        assertEquals("Weekdays during the first and third weeks of each month\n1 extra date · 1 skipped",
            value.preview(9, 0).formattedDays())
    }
    @Test fun alternatingStrokesMirrorBothWaysWithoutChangingOtherPhase() {
        val start = SchedulePattern(emptySet(), CalendarRule()).frequency(Frequency.ALTERNATE)
        val result = start.paint(listOf(14, 15, 10, 24), true)
        assertEquals(setOf(0, 1, 10), result.rule.cells(result.days))
        val erased = result.paint(listOf(0, 24), false)
        assertEquals(setOf(1), erased.rule.cells(erased.days))
        assertTrue(erased.hasFuture(7, 0))
    }

    @Test fun monthlyRowsAndDateModeAreIndependent() {
        val weeks = SchedulePattern(emptySet(), CalendarRule(Frequency.MONTHLY)).paint(listOf(0, 9, 34), true)
        val dates = weeks.copy(rule = weeks.rule.copy(byDate = true)).paint(listOf(0, 30), true)
        assertEquals(setOf(1, 31), dates.rule.cells(dates.days))
        assertEquals(setOf(0, 9, 34), dates.rule.copy(byDate = false).cells(dates.days))
    }
}
