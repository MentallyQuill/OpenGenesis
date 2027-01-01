package org.opengenesis.owner

import android.graphics.Rect
import android.view.ViewTreeObserver
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/** Full-screen garage flows share the same usable bounds, including when launched from a menu. */
@Composable
internal fun GarageDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    // Read the host bars before crossing into the dialog's separate window. Some devices
    // report smaller navigation insets there. Union takes the larger inset on each edge.
    val hostBars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val view = LocalView.current
        val window = (view.parent as DialogWindowProvider).window
        var obscuredBottom by remember(view) { mutableIntStateOf(0) }
        DisposableEffect(window, view) {
            window.setLayout(MATCH_PARENT, MATCH_PARENT)
            // Measure the outer edge before padding. The visible frame can also change
            // when the keyboard closes without resizing the dialog itself.
            val frame = Rect()
            val location = IntArray(2)
            val listener = ViewTreeObserver.OnGlobalLayoutListener {
                view.getWindowVisibleDisplayFrame(frame)
                view.getLocationOnScreen(location)
                obscuredBottom = garageBottomOverlap(location[1], view.height, frame.bottom)
            }
            view.viewTreeObserver.addOnGlobalLayoutListener(listener)
            onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
        }
        Box(
            Modifier.fillMaxSize()
                .appBackdrop(LocalAppearance.current)
                .windowInsetsPadding(
                    hostBars.union(WindowInsets.safeDrawing).union(WindowInsets(bottom = obscuredBottom))
                ),
            propagateMinConstraints = true
        ) {
            content()
        }
    }
}

internal fun garageBottomOverlap(top: Int, height: Int, visibleBottom: Int): Int =
    if (visibleBottom <= top) 0 else (top + height - visibleBottom).coerceAtLeast(0)
