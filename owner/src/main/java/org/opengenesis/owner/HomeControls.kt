package org.opengenesis.owner

import android.os.Build
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.composed
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.opengenesis.core.Remote
import org.opengenesis.core.chargingIlluminated
import org.opengenesis.core.climateIlluminated
import java.time.Instant

private val gap = PinGap

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
}

@Composable
internal fun HomeSectionHeader(title: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        SectionLabel(title)
        Row(Modifier.clip(TrackRadius).clickable(onClick = onClick).padding(horizontal = 5.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(action, color = Titanium, fontSize = 12.sp)
            ChevronGlyph(color = Titanium, size = 12.dp)
        }
    }
}

@Composable
internal fun HomeControlGrid(
    d: Dashboard,
    now: Instant,
    saved: List<String>,
    onAction: (String) -> Unit,
    onEdit: () -> Unit,
    savedFlash: Boolean,
    onFlashShown: () -> Unit
) {
    val appearance = LocalAppearance.current
    val climate = d.history.climateIlluminated(d.report, now)
    val charging = d.history.chargingIlluminated(d.report, now)
    val blocked = d.disabledButtons(now)
    val flash = remember { Animatable(0f) }
    LaunchedEffect(savedFlash) {
        if (savedFlash) {
            if (appearance.motionMode == MotionMode.SMOOTH) {
                flash.snapTo(.20f)
                flash.animateTo(0f, tween(400))
            }
            onFlashShown()
        }
    }
    val pins = effectiveHomeControls(saved, d.controls)
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        HomeSectionHeader("Home Row", "Edit", onEdit)
        RowGrid(pins) { id, tile, width ->
            val spec = HOME_CONTROL_SPEC_MAP.getValue(id)
            val command = homeCommand(id, climate, charging)
            val pending = d.doorDelivery == null && when (id) {
                "climate" -> d.pendingAction == Remote.START || d.pendingAction == Remote.STOP
                "charge" -> d.pendingAction == Remote.CHARGE_START || d.pendingAction == Remote.CHARGE_STOP
                "capture" -> d.svm.busyLabel != null
                "locate", "navigate" -> d.locating
                else -> command != null && d.pendingAction == command
            }
            val active = when (id) {
                "lock" -> d.report.locked == true
                "unlock" -> d.report.locked == false
                "climate", "stop" -> climate
                "charge", "charge_stop" -> charging
                "boost" -> d.tripBoost.active
                else -> false
            }
            val enabled = !pending && when (id) {
                "locate", "navigate", "capture" -> Build.VERSION.SDK_INT >= 30
                "unlock" -> Build.VERSION.SDK_INT >= 30 && command !in blocked
                "charge" -> d.report.pluggedIn != true || command !in blocked
                "charge_start", "charge_stop" -> d.report.pluggedIn == true && command !in blocked
                "boost" -> d.canEditTargets()
                else -> command == null || command !in blocked
            }
            val icon = homeIcon(id, active, pins)
            val label = when {
                pending -> when (d.pendingAction) {
                    Remote.START, Remote.CHARGE_START -> "Starting…"
                    Remote.STOP, Remote.CHARGE_STOP -> "Stopping…"
                    Remote.LOCK -> "Locking…"
                    Remote.UNLOCK -> "Unlocking…"
                    Remote.LIGHTS -> "Flashing…"
                    Remote.HORN_LIGHTS -> "Honking…"
                    else -> spec.shortLabel
                }
                else -> homeTileLabel(icon, width)
            }
            val tint = when {
                pending -> appearance.accent
                !enabled -> BrushedSteel
                active -> if (id == "lock" || id == "unlock") Platinum else appearance.accent
                else -> MutedIcon
            }
            Tile(icon, label, width >= 66, tint, tile
                .semantics {
                    contentDescription = when {
                        id == "climate" && active -> "Climate running, tap to stop"
                        id == "charge" && active -> "Charging, tap to stop"
                        else -> spec.label
                    }
                }
                .luxButtonSurface(appearance, active = active || pending)
                .drawWithContent { drawContent(); if (flash.value > 0) drawRect(appearance.accent.copy(alpha = flash.value)) }
                .perimeterSnakeBorder(active = pending, cornerRadius = appearance.buttonRadiusDp)
                .clickable(enabled = enabled) { onAction(id) }, spinning = icon == "climate" && active && appearance.motionMode == MotionMode.SMOOTH)
        }
    }
}

@Composable
private fun RowGrid(items: List<String>, content: @Composable (String, Modifier, Float) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = maxWidth.value
        val scale = LocalDensity.current.fontScale
        Column(verticalArrangement = Arrangement.spacedBy(PinGap)) {
            homeRows(items, homeCapacity(available)).forEach { row ->
                val width = (available + PinGap.value) / row.size - PinGap.value
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PinGap)) {
                    row.forEach { id -> content(id, Modifier.weight(1f).height(PinHeight), width / scale) }
                }
            }
        }
    }
}

@Composable
private fun Tile(id: String, label: String, labels: Boolean, tint: Color, modifier: Modifier, spinning: Boolean = false) {
    Column(modifier.padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        HomeControlIcon(id, tint, if (labels) 21.dp else 24.dp, spinning)
        if (labels) {
            Spacer(Modifier.height(4.dp))
            Text(label, color = if (tint == MutedIcon) Silver else tint, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun HomeControlIcon(id: String, tint: Color, size: Dp = 19.dp, spinning: Boolean = false) {
    when (id) {
        "lock", "unlock" -> LockGlyph(id == "lock", tint, size)
        "climate" -> FanGlyph(color = tint, size = size, spinning = spinning)
        "lights" -> LightsGlyph(tint, size)
        "horn" -> HornGlyph(tint, size)
        "charge" -> BoltGlyph(tint, size)
        "capture" -> Camera360Glyph(tint, size)
        "activity" -> ClockGlyph(tint, size)
        "start", "stop", "charge_start", "charge_stop" -> Row(
            Modifier.height(size), verticalAlignment = Alignment.CenterVertically
        ) {
            if (id.startsWith("charge")) BoltGlyph(tint, size * .83f)
            else FanGlyph(color = tint, size = size * .83f)
            if (id.endsWith("stop")) StopGlyph(tint, size * .78f) else PlayGlyph(tint, size * .78f)
        }
        else -> Canvas(Modifier.size(size)) {
            val w = this.size.width
            val stroke = w * .085f
            fun pt(x: Float, y: Float) = Offset(w * x, w * y)
            fun line(x: Float, y: Float, x2: Float, y2: Float) =
                drawLine(tint, pt(x, y), pt(x2, y2), stroke, StrokeCap.Round)
            when (id) {
                "locate" -> {
                    drawCircle(tint, w * .34f, style = Stroke(stroke))
                    drawCircle(tint, w * .1f)
                    line(.5f,.02f,.5f,.19f); line(.5f,.81f,.5f,.98f)
                    line(.02f,.5f,.19f,.5f); line(.81f,.5f,.98f,.5f)
                }
                "navigate" -> drawPath(Path().apply {
                    moveTo(w * .91f, w * .09f)
                    lineTo(w * .58f, w * .94f)
                    lineTo(w * .45f, w * .55f)
                    lineTo(w * .06f, w * .42f)
                    close()
                }, tint, style = Stroke(stroke, join = StrokeJoin.Round))
                "efficiency" -> {
                    drawArc(tint, 150f, 240f, false, pt(.08f,.13f),
                        androidx.compose.ui.geometry.Size(w * .84f, w * .84f), style = Stroke(stroke, cap = StrokeCap.Round))
                    line(.5f,.59f,.72f,.34f)
                    drawCircle(tint, w * .08f, pt(.5f,.59f))
                }
                "boost" -> for (y in listOf(.15f, .53f)) {
                    line(.17f,y+.28f,.5f,y); line(.5f,y,.83f,y+.28f)
                }
                "telemetry" -> listOf(.4f,.12f,.58f,.29f).forEachIndexed { index, top ->
                    val x = .14f + .24f * index
                    line(x,top,x,.86f)
                }
            }
        }
    }
}

@Composable
private fun EditorRows(
    items: List<String>,
    rows: List<List<String>>,
    moving: String?,
    target: HomeDrop.Slot?,
    tile: @Composable (String, Modifier, Float) -> Unit
) {
    val appearance = LocalAppearance.current
    val duration = if (appearance.motionMode == MotionMode.SMOOTH) PIN_SHIFT_MS else 0
    val scale = LocalDensity.current.fontScale
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEachIndexed { index, row ->
            val hover = target?.takeIf { it.row == index }
            val slots = previewHomeRow(items, row, moving, hover)
            BoxWithConstraints(Modifier.fillMaxWidth().height(PinStride - PinGap)
                .pinTarget(hover != null).padding(PinInset)) {
                val available = maxWidth.value
                val full = slots.size > homeCapacity(available)
                val positions = if (full) row else slots
                val width = (available + PinGap.value) / positions.size - PinGap.value
                // Never transfer the pointer handler to a different parent during a drag.
                row.forEach { id ->
                    key(id) {
                        val x by animateDpAsState(((width + PinGap.value) * positions.indexOf(id)).dp, tween(duration), label = "Slot")
                        val size by animateDpAsState(width.dp, tween(duration), label = "Slot width")
                        tile(id, Modifier.offset(x = x).size(size, PinHeight), width / scale)
                    }
                }
                if (hover != null && moving != null && moving !in row) {
                    val x = slots.indexOf(moving) * (width + PinGap.value)
                    if (full) {
                        Box(Modifier.offset(x = (x - 5).coerceIn(0f, available - 4).dp)
                            .width(4.dp).fillMaxHeight().background(appearance.accent, TrackRadius))
                    } else {
                        Box(Modifier.offset(x = x.dp).size(width.dp, PinHeight)
                            .pinTarget(true),
                            contentAlignment = Alignment.Center) { HomeControlIcon(moving, appearance.accent) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeControlsScreen(
    d: Dashboard,
    prefs: AppPrefs,
    onUpdateControls: (List<String>) -> Unit,
    onBack: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val catalog = homeCatalog(d.controls)
    val original = effectiveHomeControls(prefs.homeControls, d.controls)
    var items by remember(d.car.id, original) { mutableStateOf(original) }
    var addRow by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val haptic = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf<String?>(null) }
    var point by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    var extraRow by remember { mutableStateOf(Rect.Zero) }
    val insetPx = with(LocalDensity.current) { PinInset.toPx() }
    val rowPx = with(LocalDensity.current) { PinStride.toPx() }
    val history = remember(d.car.id, original) { mutableStateListOf<List<String>>() }
    var highlighted by remember { mutableStateOf<String?>(null) }
    var revealJob by remember { mutableStateOf<Job?>(null) }
    val smooth = appearance.motionMode == MotionMode.SMOOTH

    var retiring by remember { mutableStateOf<String?>(null) }

    fun undo() {
        retiring = null
        revealJob?.cancel()
        highlighted = null
        snack.currentSnackbarData?.dismiss()
        if (history.isNotEmpty()) items = history.removeAt(history.lastIndex)
        addRow = false
    }
    fun change(next: List<String>, message: String? = null) {
        revealJob?.cancel()
        highlighted = null
        retiring = null
        val clean = normalizeRows(next)
        addRow = false
        if (clean == items || clean.isEmpty()) return
        history.add(items)
        items = clean
        snack.currentSnackbarData?.dismiss()
        if (message != null) scope.launch {
            if (snack.showSnackbar(message, actionLabel = "Undo") == SnackbarResult.ActionPerformed) undo()
        }
    }
    fun removePin(id: String) {
        if (smooth) retiring = id
        else change(items - id, "${catalog.getValue(id).label} removed")
    }
    LaunchedEffect(retiring) {
        val id = retiring ?: return@LaunchedEffect
        delay(140)
        retiring = null
        change(items - id, "${catalog.getValue(id).label} removed")
    }

    fun revealEnd() {
        scope.launch {
            withFrameNanos { }
            if (appearance.motionMode == MotionMode.SMOOTH) scroll.animateScrollTo(scroll.maxValue)
            else scroll.scrollTo(scroll.maxValue)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val columns = homeLibraryColumns(maxWidth.value, LocalDensity.current.fontScale)
        val rows = remember(items, maxWidth) { homeRows(items, homeCapacity(maxWidth.value)) }
        val gridLimit = (maxHeight * .38f).coerceAtLeast(72.dp)
        val moving = dragging
        fun destination(): HomeDrop? {
            if (point in extraRow) return HomeDrop.NewRow
            if (point !in viewport || viewport.width <= 0f) return null
            val index = ((point.y - viewport.top + scroll.value) / rowPx).toInt().coerceIn(rows.indices)
            val fraction = (point.x - viewport.left - insetPx) / (viewport.width - 2 * insetPx).coerceAtLeast(1f)
            return HomeDrop.Slot(index, homeBoundary(items, rows[index], fraction))
        }
        val target = if (moving != null) destination() else null
        LaunchedEffect(moving, target) {
            if (moving != null && target != null)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        LaunchedEffect(moving) {
            if (moving == null) return@LaunchedEffect
            var direction = 0
            var entered = 0L
            var previous = 0L
            while (true) {
                val time = withFrameMillis { it }
                val speed = if (point in viewport)
                    homeEdgeSpeed(point.y - viewport.top, viewport.height, rowPx) else 0f
                val next = speed.compareTo(0f)
                if (next != direction) {
                    entered = time
                    direction = next
                }
                if (next != 0 && time - entered >= 175) {
                    scroll.scrollBy(speed * rowPx * (time - previous).coerceAtMost(40) / 1000f)
                }
                previous = time
            }
        }

        fun finishDrag(id: String, release: HomeDrop?) {
            if (release != null) {
                change(applyHomeDrop(items, id, release))
                if (release == HomeDrop.NewRow) revealEnd()
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            dragging = null
        }

        fun drag(id: String): Modifier = Modifier.composed {
            var start by remember { mutableStateOf(Offset.Zero) }
            Modifier.onGloballyPositioned { start = it.positionInRoot() }.pointerInput(id, rows) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        snack.currentSnackbarData?.dismiss()
                        revealJob?.cancel()
                        highlighted = null
                        retiring = null
                        point = start + it
                        dragging = id
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDragCancel = { finishDrag(id, null) },
                    onDragEnd = { finishDrag(id, destination()) }
                ) { event, delta -> event.consume(); point += delta }
            }
        }

        // Shorten pickup only for placed buttons. Keep normal scrolling in the library.
        val systemConfig = LocalViewConfiguration.current
        val reorderConfig = remember(systemConfig) {
            object : ViewConfiguration by systemConfig {
                override val longPressTimeoutMillis = systemConfig.longPressTimeoutMillis / 2
            }
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("Cancel", color = Silver, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 12.dp))
                Text("Home Row", color = Platinum, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text("Done", color = accent, fontWeight = FontWeight.Medium, modifier = Modifier.clickable {
                    val final = retiring?.let { normalizeRows(items - it) } ?: items
                    if (final.isNotEmpty() && final != original) onUpdateControls(final)
                    onBack()
                }.padding(vertical = 12.dp))
            }
            Column(Modifier.pinWorkspace(rowInset = PinInset),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(max = gridLimit)
                    .onGloballyPositioned { viewport = it.boundsInRoot() }) {
                    Column(Modifier.verticalScroll(scroll, enabled = moving == null)) {
                        CompositionLocalProvider(LocalViewConfiguration provides reorderConfig) {
                            EditorRows(items, rows, moving, target as? HomeDrop.Slot) { id, tile, width ->
                                val spec = catalog.getValue(id)
                                val placeholder = moving == id
                                val opacity by animateFloatAsState(if (retiring == id) 0f else 1f,
                                    tween(if (smooth) 140 else 0), label = "Remove tile")
                                Box(tile
                                    .graphicsLayer {
                                        alpha = opacity
                                        scaleX = .90f + .10f * opacity
                                        scaleY = scaleX
                                    }.luxButtonSurface(appearance, active = placeholder || highlighted == id)
                                    .then(drag(id))
                                    .semantics { contentDescription = spec.label }) {
                                    if (placeholder) {
                                        val sameRow = target is HomeDrop.Slot && id in rows[target.row]
                                        val ghost = if (sameRow) accent else Titanium.copy(alpha = .48f)
                                        Box(Modifier.fillMaxSize().background(ghost.copy(alpha = .1f))
                                            .border(1.dp, ghost, appearance.buttonRadius), contentAlignment = Alignment.Center) {
                                            HomeControlIcon(id, ghost)
                                        }
                                    } else {
                                        Tile(id, homeTileLabel(id, width), width >= 66, Silver, Modifier.fillMaxSize())
                                    }
                                    if (items.size > 1) PinMinus(spec.label, moving == null,
                                        Modifier.align(Alignment.TopEnd)) { removePin(id) }
                                }
                            }
                        }
                    }
                }
                val rowLit = addRow || target == HomeDrop.NewRow
                Box(Modifier.fillMaxWidth().height(52.dp)
                    .onGloballyPositioned { extraRow = it.boundsInRoot() }
                    .pinTarget(rowLit, empty = true)
                    .clickable { addRow = !addRow },
                    contentAlignment = Alignment.Center) {
                    Text(when {
                        target == HomeDrop.NewRow -> "Release to create a row"
                        addRow -> "Choose a button below · Cancel"
                        moving != null -> "Drop here to create a row"
                        else -> "+ Add another row"
                    }, color = if (rowLit) accent else Silver, fontSize = 13.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Button library", color = Platinum, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                if (history.isNotEmpty()) Text("Undo", color = accent, fontSize = 13.sp,
                    modifier = Modifier.clickable { undo() }.padding(12.dp))
                Box {
                    Box(Modifier.size(44.dp).semantics { contentDescription = "Home Row options" }
                        .clickable { menu = true }, contentAlignment = Alignment.Center) {
                        Text("•••", color = Silver, letterSpacing = 2.sp)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Reset to default") }, onClick = {
                            menu = false
                            change(effectiveHomeControls(DEFAULT_HOME_CONTROLS, d.controls), "Home Row reset")
                        })
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState(), enabled = moving == null),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tap to add. Hold and drag to reorder. Tap − to remove.", color = Titanium, fontSize = 12.sp)
                val missing = prefs.homeControls.filter { it != ROW_BREAK && it !in catalog }
                if (missing.isNotEmpty()) Text("Unavailable on this vehicle: " +
                    missing.joinToString { HOME_CONTROL_SPEC_MAP[it]?.label ?: it } +
                    ". Saving changes replaces these pins.", color = Titanium, fontSize = 12.sp)
                catalog.values.groupBy { it.group }.forEach { (group, specs) ->
                    SectionLabel(group)
                    specs.chunked(columns).forEach { chunk ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            chunk.forEach { spec ->
                                val id = spec.id
                                val pinned = id in items
                                Box(Modifier.weight(1f).height(70.dp).luxCardSurface(appearance)
                                    .then(drag(id)).clickable {
                                        if (pinned && !addRow) {
                                            highlighted = null
                                            val row = rows.indexOfFirst { id in it }
                                            revealJob?.cancel()
                                            revealJob = scope.launch {
                                                if (smooth) scroll.animateScrollTo((rowPx * row).toInt())
                                                else scroll.scrollTo((rowPx * row).toInt())
                                                highlighted = id
                                                if (smooth) delay(240)
                                                highlighted = null
                                            }
                                        } else {
                                            change(appendHomeControl(items, id, addRow))
                                            revealEnd()
                                        }
                                    }.semantics { contentDescription = if (pinned) "Pinned: ${spec.label}" else "Add ${spec.label}" }) {
                                    Tile(id, spec.label, true, when {
                                        highlighted == id -> accent
                                        pinned -> Titanium
                                        else -> Silver
                                    }, Modifier.fillMaxSize())
                                    if (pinned) Box(Modifier.align(Alignment.TopEnd).padding(7.dp)) { CheckGlyph(accent, 11.dp) }
                                }
                            }
                            repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                Spacer(Modifier.height(64.dp))
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
        moving?.let { id ->
            Tile(id, catalog.getValue(id).shortLabel, true, accent,
                Modifier.pinLift(point, origin)
                    .size(80.dp, PinHeight).luxCardSurface(appearance, accentBorder = true))
        }
    }
}

@Composable
internal fun LightsGlyph(color: Color, size: Dp = 19.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.082f
        val w = this.size.width
        val h = this.size.height
        val dome = Path().apply {
            moveTo(w * 0.56f, h * 0.25f)
            lineTo(w * 0.46f, h * 0.25f)
            cubicTo(w * 0.16f, h * 0.25f, w * 0.16f, h * 0.75f, w * 0.46f, h * 0.75f)
            lineTo(w * 0.56f, h * 0.75f)
            close()
        }
        drawPath(dome, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.70f, h * 0.34f), Offset(w * 0.88f, h * 0.27f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.70f, h * 0.50f), Offset(w * 0.90f, h * 0.50f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.70f, h * 0.66f), Offset(w * 0.88f, h * 0.73f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun HornGlyph(color: Color, size: Dp = 19.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.082f
        val w = this.size.width
        val h = this.size.height
        val body = Path().apply {
            moveTo(w * 0.14f, h * 0.42f)
            lineTo(w * 0.31f, h * 0.42f)
            lineTo(w * 0.58f, h * 0.24f)
            lineTo(w * 0.58f, h * 0.76f)
            lineTo(w * 0.31f, h * 0.58f)
            lineTo(w * 0.14f, h * 0.58f)
            close()
        }
        drawPath(body, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawArc(
            color = color,
            startAngle = -45f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(w * 0.52f, h * 0.32f),
            size = androidx.compose.ui.geometry.Size(w * 0.24f, h * 0.36f),
            style = Stroke(sw, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = -48f,
            sweepAngle = 96f,
            useCenter = false,
            topLeft = Offset(w * 0.58f, h * 0.20f),
            size = androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.60f),
            style = Stroke(sw, cap = StrokeCap.Round)
        )
    }
}

@Composable
internal fun CloseGlyph(color: Color, size: Dp = 11.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.15f
        val w = this.size.width
        val h = this.size.height
        drawLine(color, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), sw, StrokeCap.Round)
    }
}
