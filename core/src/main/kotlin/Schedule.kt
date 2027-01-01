package org.opengenesis.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

data class ClimatePreset(
    val id: String,
    val name: String,
    val climate: Climate,
    val delayMinutes: Int = 0
) {
    init {
        require(id.isNotBlank() && name.isNotBlank() && delayMinutes in 0..120)
    }

    companion object {
        fun defaults(): List<ClimatePreset> = listOf(
            ClimatePreset(
                id = "warmup",
                name = "Heat-Up",
                climate = Climate(
                    temperature = 82,
                    defrost = true,
                    seats = listOf(8, 8, 2, 2),
                    rearMirrorDefrost = true,
                    steeringWheelHeat = true,
                    extended = true
                ),
                delayMinutes = 0
            ),
            ClimatePreset(
                id = "cooldown",
                name = "Cool-Down",
                climate = Climate(temperature = 62),
                delayMinutes = 0
            ),
            ClimatePreset(
                id = "defrost",
                name = "Defrost",
                climate = Climate(
                    temperature = 78,
                    defrost = true,
                    seats = listOf(2, 2, 2, 2),
                    rearMirrorDefrost = true,
                    steeringWheelHeat = true
                ),
                delayMinutes = 0
            )
        )
    }
}

/**
 * Repeating or one-time local schedule.
 * [days] uses Sunday = 0 .. Saturday = 6. The rule determines whether this is a template or a one-time run.
 */
data class WeeklySchedule(
    val id: String,
    val hour24: Int,
    val minute: Int,
    val days: Set<Int>,
    val presetId: String,
    val enabled: Boolean = true,
    val rule: CalendarRule = CalendarRule()
) {
    init {
        require(id.isNotBlank() && hour24 in 0..23 && minute in 0..59 && days.all { it in 0..6 })
    }

    fun nextTrigger(now: ZonedDateTime): ZonedDateTime? {
        if (!enabled) return null
        val target = LocalTime.of(hour24, minute)
        val recurring = rule.repeats(days)
        if (!recurring && rule.added.isNotEmpty()) {
            return rule.added.asSequence().map {
                ZonedDateTime.of(java.time.LocalDate.ofEpochDay(it), target, now.zone)
            }.filter { it.isAfter(now) }.minOrNull()
        }
        // A fifth Sunday can be several months away. Each skip can defer one cycle.
        val horizon = when {
            !recurring -> 1L
            rule.frequency == Frequency.MONTHLY -> 120L
            rule.frequency == Frequency.ALTERNATE -> 14L
            else -> 7L
        }
        for (offset in 0L..horizon * (rule.skipped.size + 1)) {
            val candidateDate = now.toLocalDate().plusDays(offset)
            if (recurring && !rule.includes(candidateDate, days)) continue
            val candidate = ZonedDateTime.of(candidateDate, target, now.zone)
            if (candidate.isAfter(now)) return candidate
        }
        return null
    }

    /** A queued alarm may outlive an edit. Use the same zone and DST rules as scheduling. */
    fun matchesAlarm(expected: ZonedDateTime, requestedPreset: String): Boolean =
        requestedPreset == presetId && nextTrigger(expected.minusNanos(1)) == expected

    fun formattedTime(): String {
        val h12 = when (val m = hour24 % 12) { 0 -> 12; else -> m }
        val amPm = if (hour24 >= 12) "PM" else "AM"
        return "$h12:${minute.toString().padStart(2, '0')} $amPm"
    }

    fun formattedDays(): String = rule.summary(days)
}

data class CountdownTimer(
    val targetEpochMs: Long,
    val durationMinutes: Int,
    val presetId: String,
    val climate: Climate? = null
) {
    fun remainingMinutes(now: Instant): Int {
        val remaining = targetEpochMs - now.toEpochMilli()
        return if (remaining <= 0L) 0 else ((remaining + 59_999L) / 60_000L).toInt()
    }

    fun matchesAlarm(target: Long, preset: String): Boolean =
        target > 0 && targetEpochMs == target && presetId == preset

    fun isActiveAt(now: Instant): Boolean = targetEpochMs > now.toEpochMilli()
}

fun DayOfWeek.toSunZero(): Int = when (this) {
    DayOfWeek.SUNDAY -> 0
    DayOfWeek.MONDAY -> 1
    DayOfWeek.TUESDAY -> 2
    DayOfWeek.WEDNESDAY -> 3
    DayOfWeek.THURSDAY -> 4
    DayOfWeek.FRIDAY -> 5
    DayOfWeek.SATURDAY -> 6
}
