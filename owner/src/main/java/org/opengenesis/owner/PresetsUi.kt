package org.opengenesis.owner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.opengenesis.core.Climate
import org.opengenesis.core.ClimatePreset
import org.opengenesis.core.CountdownTimer
import org.opengenesis.core.climateIlluminated
import java.time.Instant

// --- HOME SCREEN 1-TO-4 MODULAR PRESETS GRID (AUTO 1 ROW -> 2 ROWS) ---

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomePresetsSection(
    presets: List<ClimatePreset>,
    homePresetSlots: List<String?>,
    controls: Controls,
    climateActive: Boolean,
    activePresetId: String?,
    timer: CountdownTimer?,
    now: Instant,
    isBusy: Boolean,
    onOpenPresets: () -> Unit,
    onEditPreset: (String) -> Unit,
    onRunPreset: (ClimatePreset) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val haptic = LocalHapticFeedback.current
    val activeTimer = timer?.takeIf { it.isActiveAt(now) }

    val homePresets = remember(presets, homePresetSlots) {
        val byId = presets.associateBy { it.id }
        val row1 = homePresetSlots.take(2).mapNotNull { it?.let(byId::get) }
        val row2 = homePresetSlots.drop(2).take(2).mapNotNull { it?.let(byId::get) }
        row1 + row2
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "PRESETS",
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier
                    .clip(TrackRadius)
                    .clickable(onClick = onOpenPresets)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text("All", color = Titanium, fontSize = 12.sp)
                ChevronGlyph(color = Titanium, size = 12.dp)
            }
        }

        if (homePresets.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .tactileClickable(onClick = onOpenPresets)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Tap to pin presets to Home", color = Titanium, fontSize = 12.sp)
            }
        } else {
            val rows = homePresets.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { pair ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { preset ->
                            val isRunning = climateActive && activePresetId == preset.id
                            val isArmed = activeTimer?.presetId == preset.id
                            val isDelayed = preset.delayMinutes > 0
                            val highlighted = isRunning || isArmed
                            val isWarm = preset.climate.temperature >= 73

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .luxCardSurface(appearance, accentBorder = highlighted)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .combinedClickable(
                                            onClick = { onEditPreset(preset.id) },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onOpenPresets()
                                            }
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(
                                            preset.name,
                                            color = if (highlighted) Platinum else Silver,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        when {
                                            isArmed -> {
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(accent.copy(alpha = 0.18f))
                                                        .padding(horizontal = 5.dp, vertical = 1.5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    ClockGlyph(color = accent, size = 9.dp)
                                                    Text(
                                                        "${activeTimer!!.remainingMinutes(now).coerceAtLeast(1)}m",
                                                        color = accent,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        style = TextStyle(fontFeatureSettings = "tnum")
                                                    )
                                                }
                                            }
                                            isDelayed -> {
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(accent.copy(alpha = 0.12f))
                                                        .padding(horizontal = 5.dp, vertical = 1.5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    ClockGlyph(color = accent, size = 9.dp)
                                                    Text(
                                                        "${preset.delayMinutes}m",
                                                        color = accent,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        style = TextStyle(fontFeatureSettings = "tnum")
                                                    )
                                                }
                                            }
                                            preset.climate.extended -> {
                                                Text(
                                                    "20m",
                                                    color = Silver,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(3.dp))
                                                        .background(Color.White.copy(alpha = 0.06f))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(
                                            units.formatTemp(preset.climate.temperature),
                                            color = Platinum,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                        if (isArmed) {
                                            Text(
                                                "Armed",
                                                color = accent,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        } else {
                                            ClimateMicroBadges(preset.climate, controls, showDuration = false)
                                        }
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .then(
                                            if (highlighted) Modifier.clip(RoundedCornerShape(7.dp)).background(accent)
                                            else Modifier.luxButtonSurface(appearance, active = false, radiusDp = 7.dp)
                                        )
                                        .tactileClickable(enabled = !isBusy) { onRunPreset(preset) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        isRunning -> StopGlyph(color = appearance.accentForeground, size = 10.dp)
                                        isArmed -> CloseGlyph(color = appearance.accentForeground, size = 12.dp)
                                        isDelayed -> ClockGlyph(color = accent, size = 13.dp)
                                        else -> PlayGlyph(color = if (isWarm) accent else Platinum, size = 11.dp)
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// --- PRESETS SCREEN WITH PURE DRAG-AND-DROP 4-SLOT HOME ARRANGING ---

private data class ActivePresetDrag(
    val preset: ClimatePreset,
    val fromSlot: Int?,
    val pointerRoot: Offset
)

@Composable
internal fun PresetsScreen(
    d: Dashboard,
    now: Instant,
    presets: List<ClimatePreset>,
    homePresetSlots: List<String?>,
    timer: CountdownTimer?,
    onBack: () -> Unit,
    onNewPreset: () -> Unit,
    onEditPreset: (String) -> Unit,
    onRunPreset: (ClimatePreset) -> Unit,
    onSaveHomePresetSlots: (List<String?>) -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val haptic = LocalHapticFeedback.current
    val isBusy = d.busy != null
    val climateActive = d.history.climateIlluminated(d.report, now)
    val activeTimer = timer?.takeIf { it.isActiveAt(now) }
    val presetsById = remember(presets) { presets.associateBy { it.id } }

    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val slotBounds = remember { mutableStateMapOf<Int, Rect>() }
    var libraryBounds by remember { mutableStateOf<Rect?>(null) }
    var activeDrag by remember { mutableStateOf<ActivePresetDrag?>(null) }
    var hoveredSlot by remember { mutableStateOf<Int?>(null) }
    var hoveredUnpin by remember { mutableStateOf(false) }

    val currentSlots by rememberUpdatedState(homePresetSlots)
    val saveSlotsCb by rememberUpdatedState(onSaveHomePresetSlots)

    fun updateHover(rootPos: Offset, fromSlot: Int?) {
        val hitSlot = slotBounds.entries.firstOrNull { it.value.contains(rootPos) }?.key
        val hitUnpin = hitSlot == null && fromSlot != null && (libraryBounds?.contains(rootPos) == true)
        if (hitSlot != hoveredSlot && hitSlot != null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        hoveredSlot = hitSlot
        hoveredUnpin = hitUnpin
    }

    fun finishDrop() {
        val drag = activeDrag
        activeDrag = null
        val targetSlot = hoveredSlot
        val unpin = hoveredUnpin
        hoveredSlot = null
        hoveredUnpin = false
        if (drag == null) return

        val next = MutableList(4) { idx -> currentSlots.getOrNull(idx) }
        if (targetSlot != null && targetSlot in 0..3) {
            val existingAtTarget = next[targetSlot]
            val prevIdx = drag.fromSlot ?: next.indexOf(drag.preset.id).takeIf { it >= 0 }
            next[targetSlot] = drag.preset.id
            if (prevIdx != null && prevIdx != targetSlot && prevIdx in 0..3) {
                next[prevIdx] = existingAtTarget
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            saveSlotsCb(next)
        } else if (drag.fromSlot != null && (unpin || slotBounds.values.none { it.contains(drag.pointerRoot) })) {
            if (drag.fromSlot in 0..3) {
                next[drag.fromSlot] = null
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                saveSlotsCb(next)
            }
        }
    }

    val filledCount = homePresetSlots.count { it != null && it in presetsById }
    val hasRow2 = homePresetSlots.drop(2).any { it != null && it in presetsById }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                rootOrigin = Offset(b.left, b.top)
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(), enabled = activeDrag == null)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ScreenHeader(
                title = "Presets",
                onBack = onBack,
                trailing = {
                    HeaderIconButton(enabled = true, onClick = onNewPreset, label = "New preset") {
                        PlusGlyph(color = accent)
                    }
                }
            )

            // Accented Home Screen Pinning Box (4 slots · Row 2 appears automatically when Slot 3 or 4 is filled)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance, accentBorder = true, radiusDp = 13.dp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "ON HOME SCREEN",
                        color = accent,
                        fontSize = 11.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "$filledCount of 4 · ${if (hasRow2) "2 rows" else "1 row"}",
                        color = Titanium,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to 1, 2 to 3).forEach { (leftIdx, rightIdx) ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(leftIdx, rightIdx).forEach { slotIdx ->
                                val pid = homePresetSlots.getOrNull(slotIdx)
                                val p = pid?.let(presetsById::get)
                                val isHovered = hoveredSlot == slotIdx
                                val isBeingDragged = activeDrag?.fromSlot == slotIdx

                                HomePresetSlotCard(
                                    slotIdx = slotIdx,
                                    preset = p,
                                    isHovered = isHovered,
                                    isBeingDragged = isBeingDragged,
                                    onMeasured = { rect -> slotBounds[slotIdx] = rect },
                                    onUnpin = {
                                        val next = MutableList(4) { i -> currentSlots.getOrNull(i) }
                                        next[slotIdx] = null
                                        saveSlotsCb(next)
                                    },
                                    onStartDrag = { preset, rootPt ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        activeDrag = ActivePresetDrag(preset, slotIdx, rootPt)
                                        updateHover(rootPt, slotIdx)
                                    },
                                    onMoveDrag = { delta ->
                                        activeDrag?.let { cur ->
                                            val nextPt = cur.pointerRoot + delta
                                            activeDrag = cur.copy(pointerRoot = nextPt)
                                            updateHover(nextPt, slotIdx)
                                        }
                                    },
                                    onEndDrag = ::finishDrop,
                                    onCancelDrag = {
                                        activeDrag = null
                                        hoveredSlot = null
                                        hoveredUnpin = false
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Text(
                    "Drag presets into slots 1–4 · Drag out or tap − to clear a slot",
                    color = Titanium,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            // All Presets Library (also acts as drop-to-unpin zone when dragging a slot out)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .then(
                        if (hoveredUnpin) Modifier
                            .background(accent.copy(alpha = 0.06f))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(6.dp)
                        else Modifier
                    )
                    .onGloballyPositioned { libraryBounds = it.boundsInRoot() },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (hoveredUnpin) "DROP HERE TO CLEAR SLOT" else "ALL PRESETS",
                        color = if (hoveredUnpin) accent else Titanium,
                        fontSize = 11.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "${presets.size} saved",
                        color = Titanium,
                        fontSize = 11.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { preset ->
                        val pinnedIdx = homePresetSlots.indexOf(preset.id)
                        val isDelayed = preset.delayMinutes > 0
                        val isRunning = climateActive && d.activePresetId == preset.id
                        val isArmed = activeTimer?.presetId == preset.id
                        val highlighted = isRunning || isArmed
                        val isWarm = preset.climate.temperature >= 73
                        val isBeingDragged = activeDrag?.fromSlot == null && activeDrag?.preset?.id == preset.id
                        var cardOrigin by remember { mutableStateOf(Offset.Zero) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (isBeingDragged) 0.35f else 1f)
                                .onGloballyPositioned {
                                    val b = it.boundsInRoot()
                                    cardOrigin = Offset(b.left, b.top)
                                }
                                .luxCardSurface(appearance, accentBorder = highlighted, radiusDp = 11.dp)
                                .pointerInput(preset.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { localOffset ->
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val rootPt = cardOrigin + localOffset
                                            activeDrag = ActivePresetDrag(preset, null, rootPt)
                                            updateHover(rootPt, null)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            activeDrag?.let { cur ->
                                                val nextPt = cur.pointerRoot + dragAmount
                                                activeDrag = cur.copy(pointerRoot = nextPt)
                                                updateHover(nextPt, null)
                                            }
                                        },
                                        onDragEnd = ::finishDrop,
                                        onDragCancel = {
                                            activeDrag = null
                                            hoveredSlot = null
                                            hoveredUnpin = false
                                        }
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Dedicated grip handle supports instant drag without long-press delay
                            var gripOrigin by remember { mutableStateOf(Offset.Zero) }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .onGloballyPositioned {
                                        val b = it.boundsInRoot()
                                        gripOrigin = Offset(b.left, b.top)
                                    }
                                    .pointerInput(preset.id) {
                                        detectDragGestures(
                                            onDragStart = { localOffset ->
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val rootPt = gripOrigin + localOffset
                                                activeDrag = ActivePresetDrag(preset, null, rootPt)
                                                updateHover(rootPt, null)
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                activeDrag?.let { cur ->
                                                    val nextPt = cur.pointerRoot + dragAmount
                                                    activeDrag = cur.copy(pointerRoot = nextPt)
                                                    updateHover(nextPt, null)
                                                }
                                            },
                                            onDragEnd = ::finishDrop,
                                            onDragCancel = {
                                                activeDrag = null
                                                hoveredSlot = null
                                                hoveredUnpin = false
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                GripGlyph(color = Color(0xFF5C626B), size = 14.dp)
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onEditPreset(preset.id) },
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        preset.name,
                                        color = Platinum,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (pinnedIdx >= 0) {
                                        Text(
                                            "Home #${pinnedIdx + 1}",
                                            color = accent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(accent.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        units.formatTemp(preset.climate.temperature),
                                        color = Color(0xFFE5E8EC),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Text("·", color = Color(0xFF454B53), fontSize = 12.sp)
                                    if (isDelayed) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            ClockGlyph(color = accent, size = 11.dp)
                                            Text(
                                                "In ${preset.delayMinutes}m",
                                                color = accent,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                style = TextStyle(fontFeatureSettings = "tnum")
                                            )
                                        }
                                    } else {
                                        Text("Now", color = Titanium, fontSize = 12.sp)
                                    }
                                    if (preset.climate.extended) {
                                        Text("·", color = Color(0xFF454B53), fontSize = 12.sp)
                                        Text("20m", color = Titanium, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                                    }
                                    Spacer(Modifier.width(2.dp))
                                    ClimateMicroBadges(preset.climate, d.controls, showDuration = false)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .then(
                                        if (highlighted) Modifier.clip(RoundedCornerShape(7.dp)).background(accent)
                                        else Modifier.luxButtonSurface(appearance, active = false, radiusDp = 7.dp)
                                    )
                                    .tactileClickable(enabled = !isBusy) { onRunPreset(preset) },
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isRunning -> StopGlyph(color = appearance.accentForeground, size = 10.dp)
                                    isArmed -> CloseGlyph(color = appearance.accentForeground, size = 12.dp)
                                    isDelayed -> ClockGlyph(color = accent, size = 13.dp)
                                    else -> PlayGlyph(color = if (isWarm) accent else Platinum, size = 11.dp)
                                }
                            }
                        }
                    }
                }
            }

            // Conformed Dark-Luxury New Preset Button (matches mockup 1:1)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .luxButtonSurface(appearance, active = false)
                    .tactileClickable(onClick = onNewPreset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                PlusGlyph(color = accent, size = 15.dp)
                Text("New Preset", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Lightweight floating ghost chip following pointer during drag
        activeDrag?.let { drag ->
            val rel = drag.pointerRoot - rootOrigin
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        translationX = (rel.x - 160f).coerceAtLeast(8f)
                        translationY = (rel.y - 68f).coerceAtLeast(8f)
                        scaleX = 1.03f
                        scaleY = 1.03f
                        shadowElevation = 14f
                    }
                    .luxCardSurface(appearance, accentBorder = true, radiusDp = 10.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GripGlyph(color = accent, size = 12.dp)
                Text(drag.preset.name, color = Platinum, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    units.formatTemp(drag.preset.climate.temperature),
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun HomePresetSlotCard(
    slotIdx: Int,
    preset: ClimatePreset?,
    isHovered: Boolean,
    isBeingDragged: Boolean,
    onMeasured: (Rect) -> Unit,
    onUnpin: () -> Unit,
    onStartDrag: (ClimatePreset, Offset) -> Unit,
    onMoveDrag: (Offset) -> Unit,
    onEndDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .heightIn(min = 66.dp)
            .alpha(if (isBeingDragged) 0.35f else 1f)
            .onGloballyPositioned { coords ->
                val rect = coords.boundsInRoot()
                origin = Offset(rect.left, rect.top)
                onMeasured(rect)
            }
    ) {
        if (preset == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 66.dp)
                    .clip(shape)
                    .background(if (isHovered) accent.copy(alpha = 0.12f) else Color(0x6608090B)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.matchParentSize()) {
                    val sw = if (isHovered) 1.5.dp.toPx() else 1.dp.toPx()
                    val half = sw / 2f
                    drawRoundRect(
                        color = if (isHovered) accent else Color.White.copy(alpha = 0.12f),
                        topLeft = Offset(half, half),
                        size = Size(size.width - sw, size.height - sw),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                        style = Stroke(
                            width = sw,
                            pathEffect = if (isHovered) null else PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                        )
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Text(
                        "SLOT ${slotIdx + 1}",
                        color = if (isHovered) accent else MutedIcon,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Text(
                        if (isHovered) "Release to place" else "Drop preset here",
                        color = if (isHovered) Platinum else MutedIcon,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val isDelayed = preset.delayMinutes > 0
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 66.dp)
                    .clip(shape)
                    .background(if (isHovered) accent.copy(alpha = 0.12f) else Color(0xB8111317))
                    .border(
                        width = if (isHovered) 1.5.dp else 1.dp,
                        color = if (isHovered) accent else accent.copy(alpha = 0.24f),
                        shape = shape
                    )
                    .pointerInput(preset.id, slotIdx) {
                        detectDragGestures(
                            onDragStart = { localOffset ->
                                onStartDrag(preset, origin + localOffset)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onMoveDrag(dragAmount)
                            },
                            onDragEnd = onEndDrag,
                            onDragCancel = onCancelDrag
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "#${slotIdx + 1}",
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            preset.name,
                            color = Platinum,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .clickable(onClick = onUnpin),
                        contentAlignment = Alignment.Center
                    ) {
                        MinusGlyph(color = Titanium, size = 11.dp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            units.formatTemp(preset.climate.temperature),
                            color = Platinum,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        if (isDelayed) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 5.dp, vertical = 1.5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                ClockGlyph(color = accent, size = 9.dp)
                                Text(
                                    "${preset.delayMinutes}m",
                                    color = accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        } else if (preset.climate.extended) {
                            Text(
                                "20m",
                                color = Silver,
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    GripGlyph(color = Color(0xFF5C626B), size = 11.dp)
                }
            }
        }
    }
}

// --- EDIT PRESET SCREEN (WITH START DELAY TIMER & CAPABILITY GATING) ---

@Composable
internal fun EditPresetScreen(
    preset: ClimatePreset,
    controls: Controls,
    canDelete: Boolean,
    onBack: () -> Unit,
    onSave: (ClimatePreset) -> Unit,
    onDelete: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    var name by remember(preset.id) { mutableStateOf(preset.name) }
    var climate by remember(preset.id) { mutableStateOf(preset.climate.sanitizeFor(controls)) }
    var delayMin by remember(preset.id) { mutableIntStateOf(preset.delayMinutes.coerceIn(0, 120)) }
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader(
            title = "Edit Preset",
            onBack = onBack,
            trailing = {
                if (canDelete) {
                    HeaderIconButton(enabled = true, onClick = onDelete, label = "Delete preset") {
                        TrashGlyph(color = Titanium)
                    }
                } else Spacer(Modifier.size(36.dp))
            }
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "PRESET NAME",
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 24) name = it },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                placeholder = { Text("Preset name", color = Titanium) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xCC0D0E11),
                    unfocusedContainerColor = Color(0xCC0D0E11),
                    focusedBorderColor = accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
                    focusedTextColor = Platinum,
                    unfocusedTextColor = Platinum,
                    cursorColor = accent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Temperature + Precision Ruler
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FlatStepButton("−", size = 40.dp, enabled = climate.temperature > 62) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    climate = climate.copy(temperature = climate.temperature - 1)
                }
                Text(
                    units.formatTemp(climate.temperature),
                    color = Platinum,
                    fontSize = 42.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                FlatStepButton("+", size = 40.dp, enabled = climate.temperature < 82) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    climate = climate.copy(temperature = climate.temperature + 1)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                TemperatureRuler(
                    temperature = climate.temperature,
                    enabled = true,
                    onTemperatureChange = { next ->
                        if (next != climate.temperature) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            climate = climate.copy(temperature = next)
                        }
                    }
                )
            }
        }

        // Start Delay Card (Timer-Combined Preset)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .luxCardSurface(appearance, radiusDp = 12.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "START DELAY",
                    color = Titanium,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    if (delayMin > 0) "Starts in ${delayMin}m" else "Immediate",
                    color = if (delayMin > 0) accent else Titanium,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0, 15, 30, 45, 60).forEach { m ->
                    val selected = delayMin == m
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .then(
                                if (selected) Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accent)
                                else Modifier.luxButtonSurface(appearance, active = false, radiusDp = 8.dp)
                            )
                            .tactileClickable { delayMin = m },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (m == 0) "Now" else "${m}m",
                            color = if (selected) appearance.accentForeground else Silver,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
            if (delayMin > 0) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Fine-tune delay", color = Titanium, fontSize = 12.sp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .luxButtonSurface(appearance, active = false, radiusDp = 6.dp)
                                .clickable(enabled = delayMin > 5) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    delayMin = (delayMin - 5).coerceAtLeast(5)
                                },
                            contentAlignment = Alignment.Center
                        ) { Text("−", color = if (delayMin > 5) Platinum else BrushedSteel, fontSize = 15.sp) }
                        Text(
                            "${delayMin}m",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.width(42.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .luxButtonSurface(appearance, active = false, radiusDp = 6.dp)
                                .clickable(enabled = delayMin < 120) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    delayMin = (delayMin + 5).coerceAtMost(120)
                                },
                            contentAlignment = Alignment.Center
                        ) { Text("+", color = if (delayMin < 120) Platinum else BrushedSteel, fontSize = 15.sp) }
                    }
                }
            }
            Text(
                if (delayMin > 0) "One tap arms a $delayMin-minute countdown timer before triggering climate."
                else "One tap starts climate immediately with these settings.",
                color = MutedIcon,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }

        // Defrost, Heated Mirrors & Wheel (gated by vehicle capabilities)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FlatControlTile(
                label = "Front",
                active = climate.defrost,
                enabled = true,
                accentActive = true,
                onClick = { climate = climate.copy(defrost = !climate.defrost) },
                modifier = Modifier.weight(1f).height(62.dp)
            ) { tint -> FrontDefrostGlyph(color = tint, size = 19.dp) }

            FlatControlTile(
                label = "Rear & Mirrors",
                active = climate.rearMirrorDefrost && controls.rearMirror,
                enabled = controls.rearMirror,
                accentActive = true,
                onClick = { climate = climate.copy(rearMirrorDefrost = !climate.rearMirrorDefrost) },
                modifier = Modifier.weight(1f).height(62.dp)
            ) { tint -> RearDefrostGlyph(color = tint, size = 19.dp) }

            FlatControlTile(
                label = "Wheel",
                active = climate.steeringWheelHeat && controls.steeringWheel,
                enabled = controls.steeringWheel,
                accentActive = true,
                onClick = { climate = climate.copy(steeringWheelHeat = !climate.steeringWheelHeat) },
                modifier = Modifier.weight(1f).height(62.dp)
            ) { tint -> SteeringWheelHeatGlyph(color = tint, size = 19.dp) }
        }

        DurationSegmentedSelector(
            extended = climate.extended,
            enabled = true,
            onSelect = { ext -> climate = climate.copy(extended = ext) }
        )

        if (controls.heat.any { it.isNotEmpty() }) {
            TopDownCabinSeats(
                seats = climate.seats,
                reported = List(4) { null },
                available = controls.heat,
                enabled = true,
                onTapSeat = { idx ->
                    val nextCode = nextSeatCode(climate.seats[idx], controls.heat[idx], isRear = idx >= 2)
                    if (nextCode != climate.seats[idx]) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        climate = climate.seat(idx, nextCode)
                    }
                }
            )
        }

        Button(
            onClick = {
                onSave(
                    preset.copy(
                        name = name.trim().ifBlank { "Preset" },
                        climate = climate.sanitizeFor(controls),
                        delayMinutes = delayMin
                    )
                )
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = appearance.buttonRadius,
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = appearance.accentForeground
            )
        ) {
            Text("Save Preset", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
