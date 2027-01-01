package org.opengenesis.owner

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.abs
import org.opengenesis.core.*
import java.time.*
import java.time.format.DateTimeFormatter

internal data class SchedulePattern(
    val days: Set<Int>,
    val rule: CalendarRule,
    val once: Boolean = false
) : java.io.Serializable {
    val empty get() = !once && !rule.repeats(days) && rule.added.isEmpty()
    fun preview(hour: Int, minute: Int) = WeeklySchedule("preview", hour, minute, days, "preview", rule = rule)
    fun hasFuture(hour: Int, minute: Int) = !empty && preview(hour, minute).nextTrigger(ZonedDateTime.now()) != null

    fun paint(indices: List<Int>, on: Boolean): SchedulePattern {
        val cells = indices.mapTo(mutableSetOf()) {
            when {
                rule.dateMode -> it + 1
                rule.frequency == Frequency.ALTERNATE -> it % 14
                else -> it
            }
        }
        val current = rule.cells(days)
        val next = if (on) current + cells else current - cells
        return when (rule.frequency) {
            Frequency.WEEKLY -> copy(days = next, once = false)
            Frequency.ALTERNATE -> copy(rule = rule.copy(alternating = next), once = false)
            Frequency.MONTHLY -> copy(rule = if (rule.byDate) rule.copy(dates = next)
                else rule.copy(monthly = next), once = false)
        }
    }

    fun frequency(next: Frequency): SchedulePattern {
        val anchor = if (next == Frequency.ALTERNATE && rule.anchor == 0L)
            LocalDate.now().sunday().toEpochDay() else rule.anchor
        return copy(rule = rule.copy(frequency = next, anchor = anchor), once = false)
    }
}

private val dateLabel = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
private val monthLabel = DateTimeFormatter.ofPattern("MMMM yyyy")
private val nextLabel = DateTimeFormatter.ofPattern("'Next run' EEE, MMM d 'at' h:mm a")
private val dayNames = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
private val LocalBeginStroke = compositionLocalOf<() -> Unit> { {} }

@Composable
internal fun ScheduleCalendar(value: SchedulePattern, hour: Int, minute: Int, change: (SchedulePattern) -> Unit) {
    val accent = LocalAppearance.current.accent
    val history = remember { mutableStateListOf<SchedulePattern>() }
    var showDates by rememberSaveable { mutableStateOf(false) }
    var showHint by rememberSaveable { mutableStateOf(true) }
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60000L - System.currentTimeMillis() % 60000L)
            now = ZonedDateTime.now()
        }
    }
    fun checkpoint() {
        if (history.lastOrNull() != value) history.add(value)
        if (history.size > 30) history.removeAt(0)
    }
    val frequency = value.rule.frequency
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Repeat", Modifier.weight(1f), color = Platinum, fontSize = 16.sp)
            if (history.isNotEmpty()) {
                TextButton(onClick = { change(history.removeAt(history.lastIndex)) }) { Text("↶  Undo", color = accent) }
            }
            if (!value.empty) {
                TextButton(onClick = {
                    checkpoint()
                    change(SchedulePattern(emptySet(), CalendarRule()))
                }) { Text("Clear", color = Silver) }
            }
        }
        FrequencyStrip(frequency) { next ->
            if (next != frequency) {
                checkpoint()
                showDates = false
                showHint = true
                change(value.frequency(next))
            }
        }
        if (frequency == Frequency.MONTHLY) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (value.rule.byDate) "By date" else "By week", Modifier.weight(1f), color = Platinum)
                TextButton(onClick = {
                    checkpoint()
                    showHint = true
                    change(value.copy(rule = value.rule.copy(byDate = !value.rule.byDate), once = false))
                }) { Text(if (value.rule.byDate) "Switch to weeks" else "Switch to dates", color = accent) }
            }
        }
        CompositionLocalProvider(LocalBeginStroke provides { checkpoint(); showHint = false }) {
            PatternGrid(value, now.toLocalDate(), change)
        }
        if (value.rule.dateMode) {
            Row(Modifier.fillMaxWidth().clickable {
                checkpoint()
                change(value.copy(rule = value.rule.copy(lastDay = !value.rule.lastDay), once = false))
            }, verticalAlignment = Alignment.CenterVertically) {
                Text("Last day of the month", Modifier.weight(1f), color = Platinum)
                Switch(checked = value.rule.lastDay, onCheckedChange = null,
                    colors = SwitchDefaults.colors(checkedTrackColor = accent))
            }
        }
        val preview = value.preview(hour, minute)
        val summary = when {
            value.empty && value.rule.dateMode -> "Choose dates to repeat each month"
            value.empty -> "Choose days to repeat"
            value.once -> "Run once at the next available time"
            else -> preview.formattedDays()
        }
        Crossfade(summary, animationSpec = tween(120), label = "Repeat summary") {
            Text(it, color = Platinum, fontSize = 14.sp)
        }
        if (value.empty) {
            TextButton(onClick = {
                checkpoint()
                showDates = false
                change(SchedulePattern(emptySet(), CalendarRule(), once = true))
            }) { Text("Run once at the selected time", color = accent) }
        }
        val next = if (value.empty) null else preview.nextTrigger(now)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { showDates = !showDates },
            verticalAlignment = Alignment.CenterVertically) {
            Text(next?.format(nextLabel) ?: if (value.empty) "Choose individual dates" else "Choose a future date",
                Modifier.weight(1f), color = Silver, fontSize = 14.sp)
            Text(if (showDates) "Hide  ⌃" else "Preview  ⌄", color = accent, fontSize = 13.sp)
        }
        AnimatedVisibility(showDates) {
            CompositionLocalProvider(LocalBeginStroke provides { checkpoint() }) {
                DatePreview(value, hour, minute, next, change)
            }
        }
        AnimatedVisibility(showHint && !showDates && frequency != Frequency.WEEKLY) {
            Text(when {
                value.rule.dateMode -> "Shorter months skip dates they don’t have."
                frequency == Frequency.MONTHLY -> "The first week begins on the first Sunday of each month."
                else -> "Matching rows repeat together, even across months."
            }, fontSize = 13.sp, color = Silver)
        }
    }
}

@Composable
private fun FrequencyStrip(current: Frequency, select: (Frequency) -> Unit) {
    val accent = LocalAppearance.current.accent
    val choices = Frequency.entries
    val names = listOf("Weekly", "Alternating", "Monthly")
    val latest by rememberUpdatedState(select)
    BoxWithConstraints(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .045f), RoundedCornerShape(16.dp))
        .padding(3.dp).pointerInput(Unit) {
            var position = 0f
            detectHorizontalDragGestures(
                onDragStart = { position = it.x },
                onDragEnd = { latest(choices[(position * choices.size / size.width).toInt().coerceIn(0, choices.lastIndex)]) }
            ) { event, _ -> position = event.position.x }
        }) {
        val width = maxWidth / choices.size
        val left by animateDpAsState(width * current.ordinal, tween(190), label = "Repeat interval")
        Box(Modifier.matchParentSize()) {
            Box(Modifier.offset(x = left).width(width).fillMaxHeight()
                .background(accent.copy(alpha = .16f), RoundedCornerShape(13.dp)))
        }
        Row(Modifier.height(IntrinsicSize.Min)) {
            choices.forEachIndexed { index, option ->
                Box(Modifier.weight(1f).heightIn(min = 46.dp).fillMaxHeight()
                    .clickable { select(option) }.semantics { selected = current == option },
                    contentAlignment = Alignment.Center) {
                    Text(names[index], color = if (option == current) accent else Silver, fontSize = 13.sp,
                        textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun PatternGrid(value: SchedulePattern, today: LocalDate, change: (SchedulePattern) -> Unit) {
    val rule = value.rule
    val selected = rule.cells(value.days)
    val alternating = rule.frequency == Frequency.ALTERNATE
    val rows = when (rule.frequency) {
        Frequency.WEEKLY -> 1
        Frequency.ALTERNATE -> 4
        Frequency.MONTHLY -> 5
    }
    val labels = if (alternating) listOf("A", "B", "A", "B") else listOf("1st", "2nd", "3rd", "4th", "5th")
    val accent = LocalAppearance.current.accent
    Column(Modifier.animateContentSize(tween(260), alignment = Alignment.TopStart)) {
        Row {
            if (rows > 1 && !rule.dateMode) {
                Column(Modifier.width(38.dp)) {
                    repeat(rows) { row ->
                        val current = alternating && row == rule.cycleWeek(today)
                        Box(Modifier.height(48.dp).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            Text(labels[row] + if (current) " •" else "", fontSize = 13.sp,
                                color = if (current) accent else Silver)
                        }
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                key(rule.frequency, rule.byDate) {
                    PaintGrid(7, rows,
                        selected = { when {
                            rule.dateMode -> it + 1 in selected
                            alternating -> it % 14 in selected
                            else -> it in selected
                        } },
                        enabled = { !rule.dateMode || it < 31 },
                        label = { when {
                            rule.dateMode -> "Day ${it + 1}"
                            rows == 1 -> dayNames[it]
                            else -> "Week ${labels[it / 7]}, ${dayNames[it % 7]}"
                        } },
                        text = { if (rule.dateMode) (it + 1).toString() else dayNames[it % 7].take(2) },
                        count = if (rule.dateMode) 31 else rows * 7,
                        paint = { cells, on -> change(value.paint(cells, on)) })
                }
            }
        }
        if (alternating) {
            val phase = rule.cycleWeek(today)
            Text("This week · ${labels[phase]}     Next week · ${labels[1 - phase]}", color = accent, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DatePreview(value: SchedulePattern, hour: Int, minute: Int, next: ZonedDateTime?,
                        change: (SchedulePattern) -> Unit) {
    val now = ZonedDateTime.now()
    val today = now.toLocalDate()
    var month by rememberSaveable { mutableStateOf(YearMonth.from(next ?: now)) }
    val rule = value.rule
    Column {
        CompositionLocalProvider(LocalContentColor provides Platinum) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = month > YearMonth.from(today), onClick = { month = month.minusMonths(1) }) {
                    Text("‹", Modifier.semantics { contentDescription = "Previous month" }, fontSize = 26.sp)
                }
                Box(Modifier.weight(1f).pointerInput(month) {
                    var dx = 0f
                    detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                        if (dx < -40.dp.toPx()) month = month.plusMonths(1)
                        if (dx > 40.dp.toPx() && month > YearMonth.from(today)) month = month.minusMonths(1)
                    }) { _, delta -> dx += delta }
                }.height(48.dp), contentAlignment = Alignment.Center) { Text(month.format(monthLabel)) }
                IconButton(onClick = { month = month.plusMonths(1) }) {
                    Text("›", Modifier.semantics { contentDescription = "Next month" }, fontSize = 26.sp)
                }
            }
        }
        Row {
            dayNames.forEach {
                Text(it.take(2), Modifier.weight(1f), color = Silver, textAlign = TextAlign.Center, fontSize = 13.sp)
            }
        }
        AnimatedContent(month, transitionSpec = {
            val direction = if (targetState > initialState) 1 else -1
            (slideInHorizontally(tween(230)) { direction * it } + fadeIn(tween(160))) togetherWith
                (slideOutHorizontally(tween(230)) { -direction * it } + fadeOut(tween(140)))
        }, label = "Calendar month") { page ->
            val first = page.atDay(1).sunday()
            val rows = (page.lengthOfMonth() + page.atDay(1).dayOfWeek.toSunZero() + 6) / 7
            fun date(i: Int) = first.plusDays(i.toLong())
            PaintGrid(7, rows,
                selected = { if (value.once) date(it) == next?.toLocalDate() else rule.includes(date(it), value.days) },
                enabled = { date(it).atTime(hour, minute).atZone(now.zone).isAfter(now) },
                label = { date(it).format(dateLabel) },
                text = { date(it).dayOfMonth.toString() },
                muted = { YearMonth.from(date(it)) != page },
                today = { date(it) == today },
                skipped = { date(it).toEpochDay() in rule.skipped },
                paint = { cells, on ->
                    val initial = if (value.once && next != null)
                        rule.paint(next.toLocalDate(), value.days, true) else rule
                    change(value.copy(once = false, rule = cells.fold(initial) { r, i -> r.paint(date(i), value.days, on) }))
                })
        }
        Text("Paint dates to add or skip individual runs.", color = Silver, fontSize = 13.sp)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PaintGrid(
    columns: Int, rows: Int,
    selected: (Int) -> Boolean,
    enabled: (Int) -> Boolean = { true },
    muted: (Int) -> Boolean = { false },
    today: (Int) -> Boolean = { false },
    skipped: (Int) -> Boolean = { false },
    label: (Int) -> String, text: (Int) -> String,
    count: Int = columns * rows,
    paint: (List<Int>, Boolean) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val haptic = LocalHapticFeedback.current
    val currentSelection by rememberUpdatedState(selected)
    val canPaint by rememberUpdatedState(enabled)
    val update by rememberUpdatedState(paint)
    val begin by rememberUpdatedState(LocalBeginStroke.current)
    val compact = rows == 1
    Column(Modifier.fillMaxWidth().pointerInput(columns, rows) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val width = size.width.toFloat() / columns
            val height = size.height.toFloat() / rows
            fun grid(p: Offset) = Offset(p.x / width, p.y / height)
            var previous = grid(down.position)
            if (previous.x < 0 || previous.x >= columns || previous.y < 0 || previous.y >= rows) return@awaitEachGesture
            val start = previous.y.toInt() * columns + previous.x.toInt()
            if (!canPaint(start)) return@awaitEachGesture
            // In the weekday strip, leave taps to clickable and vertical motion to the editor.
            var initial = down
            if (compact) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (finger.isConsumed) return@awaitEachGesture
                    val delta = finger.position - down.position
                    if (abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) >= abs(delta.x)) return@awaitEachGesture
                    if (abs(delta.x) > viewConfiguration.touchSlop) {
                        initial = finger
                        break
                    }
                    if (!finger.pressed) return@awaitEachGesture
                }
            }
            initial.consume()
            begin()
            val stroke = CalendarStroke(columns, rows, !currentSelection(start))
            // Reapply to the snapshot at touch-down, even when events outpace recomposition.
            val applyStroke = update
            val cells = mutableListOf<Int>()
            fun move(point: Offset) {
                stroke.trace(previous.x, previous.y, point.x, point.y) { if (canPaint(it)) cells.add(it) }
                previous = point
            }
            var lastTick = -100L
            fun publish(time: Long) {
                applyStroke(cells, stroke.selecting)
                if (time - lastTick >= 55) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    lastTick = time
                }
            }
            move(previous)
            move(grid(initial.position))
            publish(initial.uptimeMillis)
            while (initial.pressed) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                val before = cells.size
                finger.historical.forEach { move(grid(it.position)) }
                move(grid(finger.position))
                finger.consume()
                if (cells.size != before) publish(finger.uptimeMillis)
                if (!finger.pressed) break
            }
        }
    }) {
        repeat(rows) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(columns) cell@{ col ->
                    val i = row * columns + col
                    if (i >= count) {
                        Spacer(Modifier.weight(1f))
                        return@cell
                    }
                    val on = selected(i)
                    val active = enabled(i)
                    val left = on && col > 0 && selected(i - 1) && enabled(i - 1) == active
                    val right = on && col < columns - 1 && selected(i + 1) && enabled(i + 1) == active
                    val start = if (left) 0.dp else 20.dp
                    val end = if (right) 0.dp else 20.dp
                    val shape = RoundedCornerShape(start, end, end, start)
                    val fill by animateColorAsState(
                        when {
                            !on -> Color.Transparent
                            active -> accent
                            else -> accent.copy(alpha = .16f)
                        }, tween(if (on) 0 else 100), label = "Date fill"
                    )
                    Box(Modifier.weight(1f).height(48.dp)
                        .clickable(enabled = active) {
                            begin()
                            paint(listOf(i), !on)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        .padding(start = if (left) 0.dp else 2.dp, end = if (right) 0.dp else 2.dp,
                            top = 4.dp, bottom = 4.dp)
                        .background(fill, shape)
                        .then(if (today(i)) Modifier.border(1.dp, if (on && active) appearance.accentForeground else accent,
                            RoundedCornerShape(20.dp)) else Modifier)
                        .semantics {
                            contentDescription = label(i)
                            this.selected = on
                            if (skipped(i)) stateDescription = "Skipped"
                        }, contentAlignment = Alignment.Center) {
                        Text(text(i), fontSize = 14.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"), color = when {
                            !active -> Silver.copy(alpha = .35f)
                            on -> appearance.accentForeground
                            muted(i) -> Silver.copy(alpha = .55f)
                            else -> Platinum
                        }, textDecoration = if (skipped(i)) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                    }
                }
            }
        }
    }
}



