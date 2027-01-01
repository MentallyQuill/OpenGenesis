package org.opengenesis.owner

import android.widget.NumberPicker
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

internal fun scheduleMinutes(hour: Int, minute: Int, pm: Boolean) =
    (hour % 12 + if (pm) 12 else 0) * 60 + minute

@Composable
internal fun ScheduleClock(hour24: Int, minute: Int, change: (Int) -> Unit) {
    val hour = (hour24 + 11) % 12 + 1
    val pm = hour24 >= 12
    Row(Modifier.fillMaxWidth().luxCardSurface(LocalAppearance.current).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ClockWheel("Hour", (1..12).map { it.toString() }, hour - 1) {
            change(scheduleMinutes(it + 1, minute, pm))
        }
        Text(":", color = Platinum, fontSize = 32.sp)
        ClockWheel("Minute", (0..59).map { it.toString().padStart(2, '0') }, minute) {
            change(scheduleMinutes(hour, it, pm))
        }
        ClockWheel("Period", listOf("AM", "PM"), if (pm) 1 else 0) {
            change(scheduleMinutes(hour, minute, it == 1))
        }
    }
}

@Composable
private fun RowScope.ClockWheel(label: String, labels: List<String>, index: Int, select: (Int) -> Unit) {
    val latest by rememberUpdatedState(select)
    AndroidView(
        modifier = Modifier.weight(1f).height(180.dp),
        factory = { context ->
            NumberPicker(android.view.ContextThemeWrapper(context, android.R.style.Theme_Material_NoActionBar)).apply {
                setOnTouchListener { view, event ->
                    if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                        view.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    false
                }
                contentDescription = label
                minValue = 0
                maxValue = labels.lastIndex
                displayedValues = labels.toTypedArray()
                wrapSelectorWheel = labels.size > 2
                descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    textSize = 30f * resources.displayMetrics.scaledDensity
                    textColor = android.graphics.Color.WHITE
                }
                setOnValueChangedListener { _, _, next -> latest(next) }
            }
        },
        update = { if (it.value != index) it.value = index }
    )
}
