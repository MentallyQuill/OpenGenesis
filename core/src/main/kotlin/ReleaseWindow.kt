package org.opengenesis.core

import java.time.ZonedDateTime

object ReleaseWindow {
    fun open(now: ZonedDateTime) = now.hour in 14..16

    // Allow a missed or interrupted job to retry only within the local afternoon.
    fun next(now: ZonedDateTime, retry: Boolean): ZonedDateTime {
        val today = now.toLocalDate().atTime(14, 0).atZone(now.zone)
        if (now < today) return today
        val later = now.plusMinutes(20)
        if (retry && open(later) && later.toLocalDate() == now.toLocalDate()) return later
        return today.plusDays(1)
    }
}
