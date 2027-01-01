package org.opengenesis.core

import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class CalendarRuleTest {
    private val monday = LocalDate.parse("2027-03-01")
    private val now = ZonedDateTime.parse("2027-03-01T08:00Z")

    @Test fun fastZigzagAndBacktrackOnlyPaintCrossedCellsOnce() {
        val stroke = CalendarStroke(7, 5, true)
        val cells = mutableListOf<Int>()
        stroke.trace(.5f, .5f, 4.5f, .5f) { cells.add(it) }
        stroke.trace(4.5f, .5f, .5f, 4.5f) { cells.add(it) }
        stroke.trace(.5f, 4.5f, 4.5f, 4.5f) { cells.add(it) }
        stroke.trace(4.5f, 4.5f, .5f, 4.5f) { cells.add(it) }
        assertEquals(listOf(0,1,2,3,4,10,16,22,28,29,30,31,32), cells)
    }

    @Test fun eraserClipsAtGridEdges() {
        val stroke = CalendarStroke(7, 1, false)
        val cells = mutableListOf<Int>()
        stroke.trace(6.5f, .5f, -4f, .5f) { cells.add(it) }
        assertFalse(stroke.selecting)
        assertEquals((6 downTo 0).toList(), cells)
    }

    @Test fun paintedDatesExpireWithoutCreatingAnotherRun() {
        val rule = CalendarRule().paint(monday, emptySet(), true).paint(monday.plusDays(201), emptySet(), true)
        val s = WeeklySchedule("a", 9, 0, emptySet(), "warmup", rule = rule)
        val first = now.plusHours(1)
        assertEquals(first, s.nextTrigger(now))
        assertEquals(first.plusDays(201), s.nextTrigger(first))
        assertNull(s.nextTrigger(first.plusDays(201)))
    }

    @Test fun skipsAndExtrasDoNotAlterOtherWeeks() {
        val days = setOf(1)
        val rule = CalendarRule().paint(monday, days, false).paint(monday.plusDays(1), days, true)
        val s = WeeklySchedule("a", 9, 0, days, "warmup", rule = rule)
        assertFalse(s.matchesAlarm(now.plusHours(1), "warmup"))
        assertEquals(now.plusDays(1).plusHours(1), s.nextTrigger(now))
        assertEquals(now.plusDays(7).plusHours(1), s.nextTrigger(now.plusDays(2)))
        assertEquals(CalendarRule(), rule.paint(monday, days, true).paint(monday.plusDays(1), days, false))
    }

    @Test fun fifthSundayCarriesIntoFebruaryAndAlternationDoesNotReset() {
        val fifth = CalendarRule(Frequency.MONTHLY, weeks = setOf(5))
        assertTrue(fifth.includes(LocalDate.parse("2027-02-05"), setOf(5)))
        assertFalse(fifth.includes(LocalDate.parse("2027-02-12"), setOf(5)))
        val alternate = CalendarRule(Frequency.ALTERNATE, monday.toEpochDay())
        assertEquals(1, alternate.cycleWeek(monday.plusWeeks(5)))
        assertEquals(0, alternate.cycleWeek(monday.plusWeeks(6)))
    }
    @Test fun alternatingSundayBoundarySurvivesMonthAndYearChange() {
        val start = LocalDate.parse("2026-12-27")
        val rule = CalendarRule(Frequency.ALTERNATE, start.toEpochDay(), alternating = setOf(0, 6, 8))
        for (i in 0..27) assertEquals(i % 14 in setOf(0, 6, 8), rule.includes(start.plusDays(i.toLong()), emptySet()))
    }

    @Test fun monthByDateSkipsMissingDatesAndHandlesLeapYearEnd() {
        val rule = CalendarRule(Frequency.MONTHLY, byDate = true, dates = setOf(31))
        val s = WeeklySchedule("dates", 9, 0, emptySet(), "warmup", rule = rule)
        val feb = ZonedDateTime.parse("2028-02-01T08:00Z")
        assertEquals(ZonedDateTime.parse("2028-03-31T09:00Z"), s.nextTrigger(feb))
        val end = s.copy(rule = rule.copy(dates = emptySet(), lastDay = true))
        assertEquals(ZonedDateTime.parse("2028-02-29T09:00Z"), end.nextTrigger(feb))
        assertEquals(ZonedDateTime.parse("2027-02-28T09:00Z"), end.nextTrigger(feb.minusYears(1)))
    }

    @Test fun monthlySundayRowsAreIndependentAndExceptionsAreLocal() {
        val rule = CalendarRule(Frequency.MONTHLY, monthly = setOf(0, 9))
        val first = LocalDate.parse("2027-03-07")
        assertTrue(rule.includes(first, emptySet()))
        assertFalse(rule.includes(first.plusWeeks(1), emptySet()))
        assertTrue(rule.includes(first.plusDays(9), emptySet()))
        val skip = rule.paint(first, emptySet(), false)
        assertFalse(skip.includes(first, emptySet()))
        assertTrue(skip.includes(LocalDate.parse("2027-04-04"), emptySet()))
    }
}
