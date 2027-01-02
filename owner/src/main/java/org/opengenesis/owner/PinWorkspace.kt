package org.opengenesis.owner

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

internal val PinGap = HOME_GAP_DP.dp
internal val PinInset = 4.dp
internal val PinHeight = 64.dp
internal val PinStride = PinHeight + PinInset * 2 + PinGap
internal const val PIN_SHIFT_MS = 145

// Paint the frame in the page gutter, preserving the full dashboard width for buttons.
@Composable
internal fun Modifier.pinWorkspace(rowInset: Dp = 0.dp): Modifier = this.layout { measurable, constraints ->
    val gutter = 10.dp.roundToPx() + rowInset.roundToPx()
    val child = measurable.measure(constraints.offset(horizontal = gutter * 2))
    layout(child.width - gutter * 2, child.height) { child.place(-gutter, 0) }
}.fillMaxWidth().luxCardSurface(LocalAppearance.current, radiusDp = 13.dp).padding(10.dp)

@Composable
internal fun Modifier.pinTarget(hover: Boolean, empty: Boolean = false): Modifier {
    val appearance = LocalAppearance.current
    val smooth = appearance.motionMode == MotionMode.SMOOTH
    val rim by animateColorAsState(
        if (hover) appearance.accent else if (empty) Titanium.copy(alpha = .62f) else BrushedSteel.copy(alpha = .38f),
        tween(if (!smooth) 0 else if (hover) 100 else 120), label = "Drop outline")
    val fill by animateColorAsState(if (hover) appearance.accent.copy(alpha = .12f) else Color.Black.copy(alpha = .14f),
        tween(if (smooth) 110 else 0), label = "Drop surface")
    return drawBehind {
        val radius = CornerRadius(10.dp.toPx())
        drawRoundRect(fill, cornerRadius = radius)
        drawRoundRect(rim, cornerRadius = radius, style = Stroke(2.dp.toPx(),
            pathEffect = if (empty && !hover) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null))
    }
}

@Composable
internal fun PinMinus(label: String, visible: Boolean, modifier: Modifier = Modifier, remove: () -> Unit) {
    val opacity by animateFloatAsState(if (visible) 1f else 0f,
        tween(if (LocalAppearance.current.motionMode == MotionMode.SMOOTH) 110 else 0), label = "Remove badge")
    Box(modifier.size(34.dp).graphicsLayer { alpha = opacity }
        .then(if (visible) Modifier.semantics { contentDescription = "Remove $label" }.clickable(onClick = remove)
            else Modifier), contentAlignment = Alignment.Center) {
        Box(Modifier.size(17.dp).background(Color(0xE9121417), CircleShape).border(1.dp, Titanium, CircleShape),
            contentAlignment = Alignment.Center) { MinusGlyph(Silver, 10.dp) }
    }
}

// The floating tile exists only while the finger is down. Release is immediate.
@Composable
internal fun Modifier.pinLift(pointer: Offset, origin: Offset): Modifier {
    val smooth = LocalAppearance.current.motionMode == MotionMode.SMOOTH
    val lift = remember { Animatable(0f) }
    LaunchedEffect(smooth) {
        if (smooth) lift.animateTo(1f, tween(100)) else lift.snapTo(0f)
    }
    return graphicsLayer {
        val from = pointer - origin
        translationX = from.x - size.width / 2
        translationY = (from.y - size.height - 12.dp.toPx()).coerceAtLeast(0f)
        scaleX = 1f + .05f * lift.value
        scaleY = scaleX
        shadowElevation = 7.dp.toPx() * lift.value
        shape = RoundedCornerShape(10.dp)
    }
}
