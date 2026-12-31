package org.opengenesis.owner

import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.opengenesis.core.Remote
import org.opengenesis.core.chargingIlluminated
import org.opengenesis.core.climateIlluminated
import java.time.Instant

internal data class HomeControlSpec(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val evOnly: Boolean = false
)

internal val DEFAULT_HOME_CONTROLS = listOf("lock", "unlock", "climate")

internal val HOME_CONTROL_SPECS: List<HomeControlSpec> = listOf(
    HomeControlSpec("lock", "Lock", "Lock", "Lock all doors"),
    HomeControlSpec("unlock", "Unlock", "Unlock", "Unlock doors (biometric verified)"),
    HomeControlSpec("climate", "Climate", "Climate", "Start or stop cabin climate"),
    HomeControlSpec("lights", "Flash Lights", "Lights", "Flash exterior lights silently"),
    HomeControlSpec("horn", "Horn & Lights", "Horn", "Sound horn & flash lights (confirms first)"),
    HomeControlSpec("charge", "Charge", "Charge", "Start or stop EV charging", evOnly = true)
)

internal val HOME_CONTROL_SPEC_MAP = HOME_CONTROL_SPECS.associateBy { it.id }

internal data class HomeBarPreset(val id: String, val label: String, val items: List<String>)

internal val HOME_BAR_PRESETS = listOf(
    HomeBarPreset("classic", "3 Classic", listOf("lock", "unlock", "climate")),
    HomeBarPreset("four", "4 + Lights", listOf("lock", "unlock", "climate", "lights")),
    HomeBarPreset("five", "5 Compact", listOf("lock", "unlock", "climate", "lights", "horn"))
)

internal fun sanitizeHomeControls(raw: List<String>): List<String> {
    val clean = raw.map { it.trim().lowercase() }
        .filter { it in HOME_CONTROL_SPEC_MAP }
        .distinct()
        .take(5)
    return clean.ifEmpty { DEFAULT_HOME_CONTROLS }
}

internal fun effectiveHomeControls(saved: List<String>, controls: Controls): List<String> {
    val clean = sanitizeHomeControls(saved).filter { id ->
        val spec = HOME_CONTROL_SPEC_MAP[id] ?: return@filter false
        when {
            !controls.locks && id in listOf("lock", "unlock") -> false
            controls.service != Service.GENESIS && id in listOf("lights", "horn") -> false
            spec.evOnly && !controls.charging -> false
            id == "climate" && !controls.climate -> false
            else -> true
        }
    }
    return clean.ifEmpty { if (controls.locks) listOf("lock", "unlock") else emptyList() }
}

internal fun homeControlsSummary(saved: List<String>, controls: Controls): String {
    val list = effectiveHomeControls(saved, controls)
    if (list.size >= 5) return "${list.size} buttons · Compact icons"
    val names = list.mapNotNull { HOME_CONTROL_SPEC_MAP[it]?.shortLabel }
    return "${list.size} ${if (list.size == 1) "button" else "buttons"} · ${names.joinToString(", ")}"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ModularHomeControlRow(
    controlIds: List<String>,
    d: Dashboard,
    now: Instant,
    previewOnly: Boolean = false,
    onLock: () -> Unit = {},
    onUnlock: () -> Unit = {},
    onToggleClimate: () -> Unit = {},
    onLights: () -> Unit = {},
    onHorn: () -> Unit = {},
    onToggleCharge: () -> Unit = {},
    onLongPressCustomize: () -> Unit = {}
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val haptic = LocalHapticFeedback.current
    val r = d.report
    val isBusy = d.busy != null
    val blocked = d.blocked(now)
    val climateActive = d.history.climateIlluminated(r, now)
    val chargeActive = d.history.chargingIlluminated(r, now)

    val count = controlIds.size.coerceIn(1, 5)
    val iconOnly = count >= 5
    val compactLabel = count == 4
    val gap = when {
        count >= 5 -> 6.dp
        count == 4 -> 8.dp
        else -> 10.dp
    }
    val tileHeight = if (count >= 5) 62.dp else 64.dp
    val iconSize = when {
        count >= 5 -> 21.dp
        count == 4 -> 18.dp
        else -> 19.dp
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        controlIds.forEach { id ->
            val spec = HOME_CONTROL_SPEC_MAP[id] ?: return@forEach
            val pending = !previewOnly && when (id) {
                "lock" -> d.pendingAction == Remote.LOCK
                "unlock" -> d.pendingAction == Remote.UNLOCK
                "climate" -> d.pendingAction == Remote.START || d.pendingAction == Remote.STOP
                "lights" -> d.pendingAction == Remote.LIGHTS
                "horn" -> d.pendingAction == Remote.HORN_LIGHTS
                "charge" -> d.pendingAction == Remote.CHARGE_START || d.pendingAction == Remote.CHARGE_STOP
                else -> false
            }
            val active = when (id) {
                "lock" -> r.locked == true || pending
                "unlock" -> r.locked == false || pending
                "climate" -> climateActive || pending
                "lights" -> pending
                "horn" -> pending
                "charge" -> chargeActive || pending
                else -> false
            }
            val accentActive = pending || (id == "climate" && climateActive) || (id == "charge" && chargeActive)
            val enabled = previewOnly || when (id) {
                "lock" -> d.controls.locks && d.controls.supported && !isBusy && Remote.LOCK !in blocked
                "unlock" -> d.controls.locks && d.controls.supported && !isBusy && Remote.UNLOCK !in blocked && Build.VERSION.SDK_INT >= 30
                "climate" -> d.controls.climate && !isBusy &&
                    ((!climateActive && Remote.START !in blocked) || (climateActive && Remote.STOP !in blocked))
                "lights" -> d.controls.supported && !isBusy && Remote.LIGHTS !in blocked
                "horn" -> d.controls.supported && !isBusy && Remote.HORN_LIGHTS !in blocked
                "charge" -> d.controls.charging && !isBusy &&
                    (r.pluggedIn != true || (!chargeActive && Remote.CHARGE_START !in blocked) || (chargeActive && Remote.CHARGE_STOP !in blocked))
                else -> false
            }
            val labelText = when (id) {
                "lock" -> if (pending) "Locking…" else "Lock"
                "unlock" -> if (pending) "Unlocking…" else "Unlock"
                "climate" -> when {
                    !previewOnly && d.pendingAction == Remote.START -> "Starting…"
                    !previewOnly && d.pendingAction == Remote.STOP -> "Stopping…"
                    else -> "Climate"
                }
                "lights" -> if (pending) "Flashing…" else "Lights"
                "horn" -> if (pending) "Honking…" else "Horn"
                "charge" -> when {
                    !previewOnly && d.pendingAction == Remote.CHARGE_START -> "Starting…"
                    !previewOnly && d.pendingAction == Remote.CHARGE_STOP -> "Stopping…"
                    else -> "Charge"
                }
                else -> spec.shortLabel
            }

            val iconTint = when {
                pending -> accent
                !enabled -> BrushedSteel
                accentActive -> accent
                active -> Platinum
                else -> MutedIcon
            }
            val labelTint = when {
                pending -> accent
                !enabled -> BrushedSteel
                active -> Platinum
                else -> Silver
            }

            val clickMod = if (previewOnly) {
                Modifier
            } else {
                Modifier.combinedClickable(
                    enabled = enabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        when (id) {
                            "lock" -> onLock()
                            "unlock" -> onUnlock()
                            "climate" -> onToggleClimate()
                            "lights" -> onLights()
                            "horn" -> onHorn()
                            "charge" -> onToggleCharge()
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPressCustomize()
                    }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(tileHeight)
                    .semantics { contentDescription = spec.label }
                    .then(
                        if (pending) Modifier.clip(appearance.buttonRadius).background(Color(0xFF141518))
                        else Modifier.luxButtonSurface(appearance, active = active)
                    )
                    .perimeterSnakeBorder(active = pending, cornerRadius = appearance.buttonRadiusDp)
                    .then(clickMod)
                    .padding(horizontal = if (iconOnly) 2.dp else 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                HomeControlIcon(
                    id = id,
                    tint = iconTint,
                    size = iconSize,
                    spinning = id == "climate" && (climateActive || (!previewOnly && d.pendingAction == Remote.START))
                )
                if (!iconOnly) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = labelText,
                        color = labelTint,
                        fontSize = if (compactLabel) 11.sp else 12.sp,
                        fontWeight = if (active || pending) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
internal fun HomeControlIcon(id: String, tint: Color, size: Dp = 19.dp, spinning: Boolean = false) {
    when (id) {
        "lock" -> LockGlyph(locked = true, color = tint, size = size)
        "unlock" -> LockGlyph(locked = false, color = tint, size = size)
        "climate" -> FanGlyph(color = tint, size = size, spinning = spinning)
        "lights" -> LightsGlyph(color = tint, size = size)
        "horn" -> HornGlyph(color = tint, size = size)
        "charge" -> BoltGlyph(color = tint, size = size)
        else -> LockGlyph(locked = true, color = tint, size = size)
    }
}

@Composable
internal fun HomeControlsScreen(
    d: Dashboard,
    now: Instant,
    prefs: AppPrefs,
    onUpdateControls: (List<String>) -> Unit,
    onBack: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val pinned = remember(prefs.homeControls) { sanitizeHomeControls(prefs.homeControls) }
    val effective = remember(pinned, d.controls) { effectiveHomeControls(pinned, d.controls) }
    val available = remember(pinned) { HOME_CONTROL_SPECS.map { it.id }.filterNot { it in pinned } }
    val activePresetId = HOME_BAR_PRESETS.firstOrNull { it.items == pinned }?.id
    val densityLabel = when {
        effective.size >= 5 -> "5 of 5 · Compact icon-only"
        effective.size == 4 -> "4 of 5 · Tight labeled"
        else -> "${effective.size} of 5 · Spacious labeled"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(TrackRadius)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { BackGlyph(color = Silver) }
            Text("Home Controls", color = Platinum, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "Reset",
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(TrackRadius)
                    .clickable { onUpdateControls(DEFAULT_HOME_CONTROLS) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }

        // Live Auto-Resizing Row Preview + Presets
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("LIVE ROW PREVIEW", color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
                Text(densityLabel, color = accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ModularHomeControlRow(
                    controlIds = effective,
                    d = d,
                    now = now,
                    previewOnly = true
                )
                LuxSegmentedControl(
                    items = HOME_BAR_PRESETS.map { it.id to it.label },
                    selected = activePresetId ?: "",
                    onSelect = { pid ->
                        HOME_BAR_PRESETS.firstOrNull { it.id == pid }?.let { onUpdateControls(it.items) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 32.dp
                )
            }
        }

        // Pinned on Home (Ordered 1..5)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("PINNED ON HOME", color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
                Text("${pinned.size} / 5 max", color = Titanium, fontSize = 11.sp)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
            ) {
                pinned.forEachIndexed { idx, id ->
                    val spec = HOME_CONTROL_SPEC_MAP[id] ?: return@forEachIndexed
                    val canRemove = pinned.size > 1
                    val evHidden = spec.evOnly && !d.controls.charging
                    if (idx > 0) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 14.dp))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .luxButtonSurface(appearance, active = true, radiusDp = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            HomeControlIcon(id = id, tint = accent, size = 16.dp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (evHidden) "${spec.label} (EV only)" else spec.label,
                                color = Platinum,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                spec.description,
                                color = Titanium,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            SmallReorderPill(
                                enabled = idx > 0,
                                onClick = {
                                    val next = pinned.toMutableList()
                                    val item = next.removeAt(idx)
                                    next.add(idx - 1, item)
                                    onUpdateControls(next)
                                }
                            ) { UpArrowGlyph(color = if (idx > 0) Silver else BrushedSteel, size = 12.dp) }

                            SmallReorderPill(
                                enabled = idx < pinned.lastIndex,
                                onClick = {
                                    val next = pinned.toMutableList()
                                    val item = next.removeAt(idx)
                                    next.add(idx + 1, item)
                                    onUpdateControls(next)
                                }
                            ) { DownArrowGlyph(color = if (idx < pinned.lastIndex) Silver else BrushedSteel, size = 12.dp) }

                            SmallReorderPill(
                                enabled = canRemove,
                                onClick = { onUpdateControls(pinned.filterNot { it == id }) }
                            ) { CloseGlyph(color = if (canRemove) Titanium else BrushedSteel, size = 11.dp) }
                        }
                    }
                }
            }
        }

        // Available Commands
        if (available.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AVAILABLE COMMANDS", color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
                    if (pinned.size >= 5) {
                        Text("Row full · remove one to add", color = accent, fontSize = 11.sp)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .luxCardSurface(appearance)
                ) {
                    available.forEachIndexed { idx, id ->
                        val spec = HOME_CONTROL_SPEC_MAP[id] ?: return@forEachIndexed
                        val canAdd = pinned.size < 5
                        if (idx > 0) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 14.dp))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .luxButtonSurface(appearance, active = false, radiusDp = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                HomeControlIcon(id = id, tint = Titanium, size = 16.dp)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (spec.evOnly) "${spec.label} · EV" else spec.label,
                                    color = Platinum,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    spec.description,
                                    color = Titanium,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .height(30.dp)
                                    .luxButtonSurface(appearance, active = canAdd, radiusDp = 7.dp)
                                    .tactileClickable(enabled = canAdd) {
                                        onUpdateControls(pinned + id)
                                    }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "+ Add",
                                    color = if (canAdd) accent else BrushedSteel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        Text(
            "Flash Lights & Horn are always reachable under Vehicle Status → Location. Long-press any Home button to jump straight here.",
            color = Titanium,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SmallReorderPill(
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val appearance = LocalAppearance.current
    Box(
        modifier = Modifier
            .size(28.dp)
            .luxButtonSurface(appearance, active = false, radiusDp = 6.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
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
internal fun UpArrowGlyph(color: Color, size: Dp = 12.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.14f
        val w = this.size.width
        val h = this.size.height
        drawLine(color, Offset(w * 0.5f, h * 0.80f), Offset(w * 0.5f, h * 0.22f), sw, StrokeCap.Round)
        val head = Path().apply {
            moveTo(w * 0.24f, h * 0.46f)
            lineTo(w * 0.50f, h * 0.20f)
            lineTo(w * 0.76f, h * 0.46f)
        }
        drawPath(head, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun DownArrowGlyph(color: Color, size: Dp = 12.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.14f
        val w = this.size.width
        val h = this.size.height
        drawLine(color, Offset(w * 0.5f, h * 0.20f), Offset(w * 0.5f, h * 0.78f), sw, StrokeCap.Round)
        val head = Path().apply {
            moveTo(w * 0.24f, h * 0.54f)
            lineTo(w * 0.50f, h * 0.80f)
            lineTo(w * 0.76f, h * 0.54f)
        }
        drawPath(head, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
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
