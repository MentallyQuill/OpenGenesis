package org.opengenesis.owner

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleClockTest {
    @Test fun everyMinuteRoundTripsThroughTwelveHourWheels() {
        for (minutes in 0 until 1440) {
            val hour = minutes / 60
            val display = if (hour % 12 == 0) 12 else hour % 12
            assertEquals(minutes, scheduleMinutes(display, minutes % 60, hour >= 12))
        }
    }
}
