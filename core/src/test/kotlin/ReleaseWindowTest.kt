package org.opengenesis.core

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class ReleaseWindowTest {
    @Test fun onlyLocalAfternoonsAllowDelivery() {
        val start = ZonedDateTime.parse("2026-04-01T14:00:00-04:00[America/New_York]")
        assertFalse(ReleaseWindow.open(start.minusSeconds(1)))
        assertTrue(ReleaseWindow.open(start))
        assertTrue(ReleaseWindow.open(start.plusHours(3).minusSeconds(1)))
        assertFalse(ReleaseWindow.open(start.plusHours(3)))
        assertFalse(ReleaseWindow.open(start.withZoneSameInstant(java.time.ZoneId.of("America/Los_Angeles"))))
        assertEquals(start, ReleaseWindow.next(start.minusHours(6), false))
        assertEquals(start.plusMinutes(20), ReleaseWindow.next(start, true))
        assertEquals(start.plusDays(1), ReleaseWindow.next(start.plusMinutes(160), true))
        assertEquals(start.plusDays(1), ReleaseWindow.next(start.plusHours(8), false))
    }

    @Test fun nextAfternoonFollowsDaylightSavingTime() {
        val now = ZonedDateTime.parse("2026-03-07T14:00:00-05:00[America/New_York]")
        val next = ReleaseWindow.next(now, false)
        assertEquals(14, next.hour)
        assertEquals(23L, java.time.Duration.between(now, next).toHours())
    }
}
