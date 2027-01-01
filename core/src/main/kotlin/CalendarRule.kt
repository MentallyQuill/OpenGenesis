package org.opengenesis.core

import java.time.LocalDate

enum class Frequency { WEEKLY, ALTERNATE, MONTHLY }

fun LocalDate.sunday(): LocalDate = minusDays(dayOfWeek.toSunZero().toLong())

data class CalendarRule(
    val frequency: Frequency = Frequency.WEEKLY,
    val anchor: Long = 0,
    val weeks: Set<Int> = setOf(1),
    val added: Set<Long> = emptySet(),
    val skipped: Set<Long> = emptySet(),
    // Null means the original shared weekday selection. An empty template is intentional.
    val alternating: Set<Int>? = null,
    val monthly: Set<Int>? = null,
    val byDate: Boolean = false,
    val dates: Set<Int> = emptySet(),
    val lastDay: Boolean = false
) : java.io.Serializable {
    val dateMode get() = frequency == Frequency.MONTHLY && byDate

    // Cells are Sunday-first, numbered from zero. Alternating rows share a 14-day cycle.
    fun cells(days: Set<Int>): Set<Int> = when (frequency) {
        Frequency.WEEKLY -> days
        Frequency.ALTERNATE -> alternating ?: days
        Frequency.MONTHLY -> if (byDate) dates else monthly ?: weeks.flatMapTo(mutableSetOf()) { week ->
            days.map { (week - 1) * 7 + it }
        }
    }

    fun repeats(days: Set<Int>) = (dateMode && lastDay) || cells(days).isNotEmpty()

    fun cycleWeek(date: LocalDate): Int {
        // Normalize anchors saved by the earlier Monday-based editor.
        val origin = LocalDate.ofEpochDay(anchor).sunday()
        return Math.floorMod(date.sunday().toEpochDay() - origin.toEpochDay(), 14L).toInt() / 7
    }

    private fun regular(date: LocalDate, days: Set<Int>): Boolean {
        val day = date.dayOfWeek.toSunZero()
        return when (frequency) {
            Frequency.WEEKLY -> day in days
            Frequency.ALTERNATE -> cycleWeek(date) * 7 + day in (alternating ?: days)
            Frequency.MONTHLY -> if (byDate) {
                date.dayOfMonth in dates || (lastDay && date.dayOfMonth == date.lengthOfMonth())
            } else {
                // A week belongs to the month containing its Sunday, including across New Year.
                val row = (date.sunday().dayOfMonth - 1) / 7
                monthly?.contains(row * 7 + day) ?: (row + 1 in weeks && day in days)
            }
        }
    }

    fun includes(date: LocalDate, days: Set<Int>): Boolean {
        val key = date.toEpochDay()
        return key in added || (key !in skipped && regular(date, days))
    }

    fun paint(date: LocalDate, days: Set<Int>, on: Boolean): CalendarRule {
        val key = date.toEpochDay()
        val regular = regular(date, days)
        return copy(
            added = if (on && !regular) added + key else added - key,
            skipped = if (!on && regular) skipped + key else skipped - key
        )
    }

    fun summary(days: Set<Int>): String {
        if (!repeats(days)) return when (added.size) {
            0 -> "Once"
            1 -> "Once on " + LocalDate.ofEpochDay(added.first())
                .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy"))
            else -> "${added.size} individual dates"
        }
        val cells = cells(days)
        fun row(i: Int) = (0..6).filter { i * 7 + it in cells }.toSet()
        val pattern = when (frequency) {
            Frequency.WEEKLY -> weekdayLabel(days)
            Frequency.ALTERNATE -> when {
                row(0) == row(1) -> "${weekdayLabel(row(0))} every week"
                row(0).isEmpty() || row(1).isEmpty() -> "${weekdayLabel(row(0) + row(1))} every other week"
                else -> "Week A · ${weekdayLabel(row(0))}\nWeek B · ${weekdayLabel(row(1))}"
            }
            Frequency.MONTHLY -> if (byDate) {
                val labels = dates.sorted().map { it.toString() } + if (lastDay) listOf("last day") else emptyList()
                "Every month · " + labels.joinToString()
            } else {
                val names = listOf("first", "second", "third", "fourth", "fifth")
                (0..4).filter { row(it).isNotEmpty() }.groupBy { row(it) }.entries.joinToString("\n") { (set, indices) ->
                    val words = indices.map { names[it] }
                    val weeks = if (words.size == 1) words.first() + " week"
                        else words.dropLast(1).joinToString() + " and " + words.last() + " weeks"
                    "${weekdayLabel(set)} during the $weeks of each month"
                }
            }
        }
        val changes = buildList {
            if (added.isNotEmpty()) add(if (added.size == 1) "1 extra date" else "${added.size} extra dates")
            if (skipped.isNotEmpty()) add("${skipped.size} skipped")
        }
        return if (changes.isEmpty()) pattern else pattern + "\n" + changes.joinToString(" · ")
    }
}

private fun weekdayLabel(days: Set<Int>): String {
    if (days.size == 7) return "Daily"
    if (days == setOf(1, 2, 3, 4, 5)) return "Weekdays"
    if (days == setOf(0, 6)) return "Weekends"
    val labels = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    return days.sorted().joinToString(" · ") { labels[it] }
}
