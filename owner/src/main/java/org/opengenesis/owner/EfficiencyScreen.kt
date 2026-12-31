package org.opengenesis.owner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.opengenesis.core.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compact Living Efficiency Card placed directly ABOVE the Start / Stop Charging button
 * on ChargingScreen (1:1 v097 mockup parity).
 * Tapping opens the full scrollable EfficiencyScreen.
 */
@Composable
internal fun CompactEfficiencyCard(
    d: Dashboard,
    summary: EfficiencySummary,
    odometerMiles: Double?,
    onClick: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val isEv = d.controls.ev
    val effUnitLabel = units.effUnitSymbol(isEv)
    val avgBase = summary.avgBaseEff

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .luxCardSurface(appearance, radiusDp = 11.dp)
            .tactileClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "EFFICIENCY",
                color = Titanium,
                fontSize = 10.5.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Medium
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    if (avgBase != null) "30-day avg" else "Details",
                    color = Titanium,
                    fontSize = 11.sp
                )
                ChevronGlyph(color = Titanium, size = 12.dp)
            }
        }

        if (avgBase != null && summary.legs.isNotEmpty()) {
            val avgDisplay = units.convertEff(avgBase, isEv)
            val latestDisplay = summary.latestBaseEff?.let { units.convertEff(it, isEv) }
            val deltaVal = if (latestDisplay != null) latestDisplay - avgDisplay else null
            val lowerBetter = units.isLowerBetterEff(isEv)
            val isGoodDelta = deltaVal != null && if (lowerBetter) deltaVal <= 0.0 else deltaVal >= 0.0
            val deltaText = deltaVal?.let {
                val sign = if (it >= 0) "+" else ""
                val num = units.formatEffNumber(it, isEv)
                "$sign$num recent"
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            units.formatEffNumber(avgDisplay, isEv),
                            color = Platinum,
                            fontSize = 24.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            effUnitLabel,
                            color = Titanium,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                    val metaParts = listOfNotNull(
                        deltaText,
                        odometerMiles?.let { units.formatOdometer(it) }
                    )
                    if (metaParts.isNotEmpty()) {
                        Text(
                            metaParts.joinToString(" · "),
                            color = if (isGoodDelta) accent else Titanium,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }

                // Mini smooth Catmull-Rom living sparkline
                val sparkValues = remember(summary.legs, units, isEv) {
                    summary.legs.takeLast(16).map { units.convertEff(it.baseEff, isEv).toFloat() }
                }
                SparklineCanvas(
                    values = sparkValues,
                    avgValue = avgDisplay.toFloat(),
                    accent = accent,
                    modifier = Modifier.width(114.dp).height(44.dp)
                )
            }
        } else {
            // Honest cold-start state: zero fabricated data
            val progressFrac = (summary.pendingMiles / EfficiencyAnalyzer.MIN_BUCKET_MILES).toFloat().coerceIn(0f, 1f)
            val drivenDisplay = units.distValue(summary.pendingMiles)
            val goalDisplay = units.distValue(EfficiencyAnalyzer.MIN_BUCKET_MILES)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Collecting baseline",
                        color = Platinum,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        odometerMiles?.let { units.formatOdometer(it) } ?: "Odometer —",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Hairline)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFrac.coerceAtLeast(0.06f))
                            .fillMaxHeight()
                            .background(accent, RoundedCornerShape(2.dp))
                    )
                }
                Text(
                    "$drivenDisplay / $goalDisplay ${units.dist.symbol} driven · Builds automatically as you sync",
                    color = Titanium,
                    fontSize = 11.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun SparklineCanvas(
    values: List<Float>,
    avgValue: Float,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (values.isEmpty()) return@Canvas
        val padX = 4.dp.toPx()
        val padY = 5.dp.toPx()
        val w = (size.width - padX * 2f).coerceAtLeast(1f)
        val h = (size.height - padY * 2f).coerceAtLeast(1f)
        val lo = minOf(values.min(), avgValue)
        val hi = maxOf(values.max(), avgValue)
        val span = (hi - lo).coerceAtLeast(0.25f)
        fun yFor(v: Float) = padY + h * (1f - ((v - lo) / span).coerceIn(0f, 1f))

        // Dashed average line
        val avgY = yFor(avgValue)
        drawLine(
            color = Color.White.copy(alpha = 0.14f),
            start = Offset(padX, avgY),
            end = Offset(size.width - padX, avgY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
        )

        val pts = if (values.size == 1) {
            listOf(Offset(padX, yFor(values[0])), Offset(size.width - padX, yFor(values[0])))
        } else {
            values.mapIndexed { i, v ->
                val x = padX + w * (i.toFloat() / (values.size - 1))
                Offset(x, yFor(v))
            }
        }

        val curve = buildCatmullRomPath(pts)
        val fill = Path().apply {
            addPath(curve)
            lineTo(pts.last().x, size.height)
            lineTo(pts.first().x, size.height)
            close()
        }
        drawPath(
            path = fill,
            brush = Brush.verticalGradient(
                0f to accent.copy(alpha = 0.24f),
                1f to Color.Transparent
            )
        )
        drawPath(
            path = curve,
            color = accent,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawCircle(color = Platinum, radius = 3.dp.toPx(), center = pts.last())
    }
}

/**
 * Full Living Efficiency (EV) / Fuel & Efficiency (Gas) Screen (1:1 v097 mockup parity).
 * - Scrollable smooth spline graph over time with NO scrollbar underneath
 * - Tapping any point or leg list row inspects that segment + charge/refuel baseline marker
 * - Tapping the hero unit pill quick-cycles EV/Gas efficiency units
 * - Local usable battery / fuel tank calibration updates the entire curve instantaneously
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EfficiencyScreen(
    d: Dashboard,
    samples: List<EfficiencySample>,
    overrides: Map<Long, LegOverride>,
    capacity: Double,
    odometerMiles: Double?,
    onUpdateCapacity: (Double) -> Unit,
    onEditLeg: (timestampMs: Long, deltaMiles: Double, deltaPct: Int) -> Unit,
    onDeleteLeg: (timestampMs: Long) -> Unit,
    onClearHistory: () -> Unit,
    onCycleEffUnit: () -> Unit,
    onOpenUnits: () -> Unit,
    onBack: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val units = LocalUnits.current
    val haptic = LocalHapticFeedback.current
    val isEv = d.controls.ev
    val effUnitLabel = units.effUnitSymbol(isEv)

    var range by remember { mutableStateOf(EfficiencyRange.D30) }
    var confirmClear by remember { mutableStateOf(false) }
    var editingLeg by remember { mutableStateOf<EfficiencyLeg?>(null) }
    var deletingLeg by remember { mutableStateOf<EfficiencyLeg?>(null) }
    val summary = remember(samples, overrides, isEv, capacity, range) {
        EfficiencyAnalyzer.compute(
            samples = samples,
            isEv = isEv,
            capacity = capacity,
            range = range,
            overrides = overrides
        )
    }
    var selectedLegIdx by remember(range, summary.legs.size) {
        mutableStateOf((summary.legs.lastIndex).takeIf { it >= 0 })
    }
    val selectedLeg = selectedLegIdx?.let { summary.legs.getOrNull(it) }
    val effOdometer = odometerMiles ?: samples.lastOrNull()?.odometerMiles

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader(
            title = if (isEv) "Efficiency" else "Fuel & Efficiency",
            onBack = onBack,
            trailing = {
                Box(
                    modifier = Modifier
                        .clip(TrackRadius)
                        .clickable(onClick = onOpenUnits)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        units.detectedRegion().label.take(3).uppercase(Locale.US),
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    )
                }
            }
        )

        // Gas / ICE vehicles enter here directly from Home's fuel bar -> show compact Fuel & Range card on top
        if (!isEv) {
            val r = d.report
            val pct = r.fuelLevel
            val tone = remember(r, d.controls.drive, accent) { energyEscalation(r, false, accent, d.controls.drive) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance, radiusDp = 12.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("FUEL & RANGE", color = Titanium, fontSize = 10.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Medium)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                r.efficiencyRange(d.controls.drive)?.let { units.distValue(it).toString() } ?: "—",
                                color = tone.numColor,
                                fontSize = 30.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                units.dist.symbol,
                                color = tone.unitColor,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            pct?.let { "$it%" } ?: "—%",
                            color = tone.numColor,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            units.formatCapacity(capacity, isEv = false) + " tank",
                            color = Titanium,
                            fontSize = 11.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                TwinParallelLines(
                    modifier = Modifier.fillMaxWidth(),
                    progress = pct?.let { it / 100f } ?: 0f,
                    targetProgress = null,
                    flow = EnergyFlow.IDLE,
                    lowEnergy = tone.isLow,
                    breathe = tone.isCritical,
                    fillColor = tone.barColor,
                    lineHeight = 3.dp,
                    gap = 4.dp
                )
            }
        }

        // Time Window Segmented Control: 7D | 30D | 90D | All
        LuxSegmentedControl(
            items = EfficiencyRange.entries.map { it to it.label },
            selected = range,
            onSelect = { range = it },
            modifier = Modifier.fillMaxWidth(),
            height = 32.dp
        )

        // Hero Efficiency Readout + Real Full Range + Odometer
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${range.label.uppercase(Locale.US)} AVERAGE",
                    color = Titanium,
                    fontSize = 10.5.sp,
                    letterSpacing = 1.3.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(TrackRadius)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCycleEffUnit()
                        }
                        .padding(end = 4.dp)
                ) {
                    Text(
                        summary.avgBaseEff?.let { units.formatBaseEff(it, isEv) } ?: "—",
                        color = Platinum,
                        fontSize = 40.sp,
                        lineHeight = 42.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Text(
                        effUnitLabel,
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Text(
                    effOdometer?.let { "Odometer · ${units.formatOdometer(it)}" } ?: "Odometer unavailable",
                    color = Titanium,
                    fontSize = 11.5.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }

            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("REAL FULL RANGE", color = Titanium, fontSize = 10.sp, letterSpacing = 1.1.sp)
                Text(
                    summary.realFullRangeMiles?.let { units.formatDist(it) } ?: "— ${units.dist.symbol}",
                    color = Platinum,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Text(
                    if (summary.legs.isNotEmpty()) "${summary.legs.size} legs logged" else "Tap unit to cycle",
                    color = Titanium,
                    fontSize = 10.5.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }

        // Scrollable Living Smooth Efficiency Curve Card (NO scrollbar underneath)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .luxCardSurface(appearance, radiusDp = 12.dp)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (summary.legs.isNotEmpty() && summary.avgBaseEff != null) {
                val avgDisplay = units.convertEff(summary.avgBaseEff!!, isEv).toFloat()
                // Live scrubbed leg header banner
                selectedLeg?.let { leg ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                leg.dateLabel,
                                color = Platinum,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "${units.formatDist(leg.deltaMiles)} · −${leg.deltaPct}%",
                                color = Titanium,
                                fontSize = 11.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Text(
                            "${units.formatBaseEff(leg.baseEff, isEv)} $effUnitLabel",
                            color = accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                    leg.chargeEvent?.let { ev ->
                        val verb = if (isEv) "Charged" else "Refueled"
                        Text(
                            "$verb ${ev.fromPct}% → ${ev.toPct}% (+${units.formatEnergyUsed(ev.addedEnergy, isEv)}) before leg",
                            color = Titanium,
                            fontSize = 10.5.sp,
                            modifier = Modifier.padding(horizontal = 2.dp),
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }

                // Horizontally scrollable spline (naturally scrollbar-free in Jetpack Compose)
                val scrollState = rememberScrollState()
                LaunchedEffect(summary.legs.size, range) {
                    scrollState.scrollTo(scrollState.maxValue)
                }
                val plotValues = remember(summary.legs, units, isEv) {
                    summary.legs.map { units.convertEff(it.baseEff, isEv).toFloat() }
                }
                val canvasWidthDp = maxOf(310, summary.legs.size * 54).dp

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState)
                ) {
                    LivingEfficiencyCurveCanvas(
                        legs = summary.legs,
                        values = plotValues,
                        avgValue = avgDisplay,
                        selectedIdx = selectedLegIdx ?: summary.legs.lastIndex,
                        accent = accent,
                        onSelectIdx = { idx ->
                            if (idx != selectedLegIdx) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedLegIdx = idx
                            }
                        },
                        modifier = Modifier.width(canvasWidthDp).height(176.dp)
                    )
                }
            } else {
                // Honest cold-start state inside the main graph card
                val progressFrac = (summary.pendingMiles / EfficiencyAnalyzer.MIN_BUCKET_MILES).toFloat().coerceIn(0f, 1f)
                val drivenDisplay = units.distValue(summary.pendingMiles)
                val goalDisplay = units.distValue(EfficiencyAnalyzer.MIN_BUCKET_MILES)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Living curve collecting baseline",
                        color = Platinum,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Each driving leg needs at least ${units.formatDist(EfficiencyAnalyzer.MIN_BUCKET_MILES)} and ${EfficiencyAnalyzer.MIN_BUCKET_PCT}% energy use to filter out integer rounding noise.",
                        color = Titanium,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Hairline)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFrac.coerceAtLeast(0.05f))
                                .fillMaxHeight()
                                .background(accent, RoundedCornerShape(2.dp))
                        )
                    }
                    Text(
                        "$drivenDisplay / $goalDisplay ${units.dist.symbol} · ${summary.pendingPct}% / ${EfficiencyAnalyzer.MIN_BUCKET_PCT}% energy · ${samples.size} syncs stored",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        // 3-Column Summary Strip (DRIVEN | ENERGY / FUEL USED | PRE-WARM / BEST LEG)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EfficiencyStatBox(
                label = "DRIVEN",
                value = if (summary.totalMiles > 0.5) units.formatDist(summary.totalMiles) else "—",
                sub = "${summary.legs.size} legs",
                modifier = Modifier.weight(1f)
            )
            EfficiencyStatBox(
                label = if (isEv) "ENERGY" else "FUEL USED",
                value = if (summary.totalEnergy > 0.05) units.formatEnergyUsed(summary.totalEnergy, isEv) else "—",
                sub = if (isEv) "Driving" else "Consumed",
                modifier = Modifier.weight(1f)
            )
            val showParked = isEv && summary.parkedEnergy >= 0.2
            EfficiencyStatBox(
                label = if (showParked) "PRE-WARM" else "BEST LEG",
                value = when {
                    showParked -> units.formatEnergyUsed(summary.parkedEnergy, isEv = true)
                    summary.bestLeg != null -> units.formatBaseEff(summary.bestLeg!!.baseEff, isEv)
                    else -> "—"
                },
                sub = when {
                    showParked -> "Parked drain"
                    summary.bestLeg != null -> effUnitLabel
                    else -> "Waiting"
                },
                valueColor = if (summary.bestLeg != null || showParked) accent else Platinum,
                modifier = Modifier.weight(1f)
            )
        }

        // Inspectable Recorded Legs List (fixed-height scrollable container so page height stays compact)
        if (summary.legs.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "RECORDED LEGS",
                        color = Titanium,
                        fontSize = 10.5.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "${summary.legs.size} ${if (summary.legs.size == 1) "segment" else "segments"} · Hold to edit",
                        color = Titanium,
                        fontSize = 10.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 228.dp)
                        .luxCardSurface(appearance, radiusDp = 12.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    val reversed = summary.legs.indices.reversed().toList()
                    reversed.forEachIndexed { rowPos, legIdx ->
                        val leg = summary.legs[legIdx]
                        val isSel = selectedLegIdx == legIdx
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSel) accent.copy(alpha = 0.09f) else Color.Transparent)
                                .combinedClickable(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedLegIdx = legIdx
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectedLegIdx = legIdx
                                        editingLeg = leg
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isSel) accent else if (leg.chargeEvent != null) Platinum else BrushedSteel)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        "${leg.dateLabel} · ${units.formatDist(leg.deltaMiles)}",
                                        color = if (isSel) Platinum else Silver,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Text(
                                        buildString {
                                            append("−${leg.deltaPct}% (${units.formatEnergyUsed(leg.energyUsed, isEv)})")
                                            leg.chargeEvent?.let {
                                                append(if (isEv) " · Post-charge" else " · Post-refuel")
                                            }
                                            if (leg.edited) append(" · Edited")
                                        },
                                        color = Titanium,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                            Text(
                                "${units.formatBaseEff(leg.baseEff, isEv)} $effUnitLabel",
                                color = if (isSel) accent else Platinum,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        if (rowPos < reversed.lastIndex) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.05f), modifier = Modifier.padding(horizontal = 14.dp))
                        }
                    }
                }
            }
        }

        // Usable Battery / Fuel Tank Capacity Calibration Row (recalculates full curve immediately)
        val step = if (isEv) 0.5 else 0.2
        val minCap = if (isEv) 40.0 else 10.0
        val maxCap = if (isEv) 120.0 else 30.0
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .luxCardSurface(appearance, radiusDp = 11.dp)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (isEv) "Usable battery" else "Fuel tank capacity",
                    color = Platinum,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "Stored on-device · Recalculates full curve",
                    color = Titanium,
                    fontSize = 11.sp
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .luxButtonSurface(appearance, active = false, radiusDp = 6.dp)
                        .clickable(enabled = capacity - step >= minCap) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateCapacity(((capacity - step) * 10.0).roundToInt() / 10.0)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("−", color = if (capacity - step >= minCap) Platinum else BrushedSteel, fontSize = 15.sp)
                }
                Text(
                    units.formatCapacity(capacity, isEv),
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.widthIn(min = 66.dp)
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .luxButtonSurface(appearance, active = false, radiusDp = 6.dp)
                        .clickable(enabled = capacity + step <= maxCap) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onUpdateCapacity(((capacity + step) * 10.0).roundToInt() / 10.0)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("+", color = if (capacity + step <= maxCap) Platinum else BrushedSteel, fontSize = 15.sp)
                }
            }
        }

        // Clear Efficiency History Button (history persists across sign-outs until explicitly cleared)
        val hasHistory = samples.isNotEmpty()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .luxButtonSurface(appearance, active = false, radiusDp = 10.dp)
                .tactileClickable(enabled = hasHistory) { confirmClear = true }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            TrashGlyph(
                color = if (hasHistory) Titanium else BrushedSteel,
                size = 14.dp
            )
            Text(
                text = if (hasHistory) "Clear efficiency history" else "Efficiency history empty",
                color = if (hasHistory) Silver else BrushedSteel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Color(0xFF131519),
            titleContentColor = Platinum,
            textContentColor = Silver,
            shape = PanelRadius,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .luxButtonSurface(appearance, active = false, radiusDp = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TrashGlyph(color = accent, size = 16.dp)
                    }
                    Text("Clear efficiency history?", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            text = {
                Text(
                    "This permanently deletes all recorded driving legs and efficiency samples for ${d.car.name} on this device. Your vehicle odometer and capacity setting stay intact.",
                    color = Titanium,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClear = false
                        selectedLegIdx = null
                        onClearHistory()
                    },
                    shape = appearance.buttonRadius,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = appearance.accentForeground
                    )
                ) {
                    Text("Clear History", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmClear = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = Silver)
                ) { Text("Cancel") }
            }
        )
    }

    // Edit Individual Data Point Dialog
    editingLeg?.let { leg ->
        val isKm = units.dist == DistUnit.KM
        val initialDist = if (isKm) (leg.deltaMiles * 1.60934) else leg.deltaMiles
        val originalText = String.format(Locale.US, "%.1f", initialDist).removeSuffix(".0")
        var distText by remember(leg.timestampMs, isKm) { mutableStateOf(originalText) }
        var pctVal by remember(leg.timestampMs) { mutableIntStateOf(leg.deltaPct.coerceIn(1, 100)) }
        val parsedDist = distText.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 1.0 && it <= 5000.0 }
        val editedMiles = if (distText == originalText) leg.deltaMiles
            else parsedDist?.let { if (isKm) it / 1.60934 else it }
        val previewEnergy = (pctVal / 100.0) * capacity
        val previewEff = if (editedMiles != null && previewEnergy > 0.05) editedMiles / previewEnergy else null

        AlertDialog(
            onDismissRequest = { editingLeg = null },
            containerColor = Color(0xFF131519),
            titleContentColor = Platinum,
            textContentColor = Silver,
            shape = PanelRadius,
            title = {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .luxButtonSurface(appearance, active = false, radiusDp = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            EditPencilGlyph(color = accent, size = 16.dp)
                        }
                        Column {
                            Text("Edit data point", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(leg.dateLabel, color = Titanium, fontSize = 11.5.sp)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .luxButtonSurface(appearance, active = false, radiusDp = 8.dp)
                            .clickable {
                                editingLeg = null
                                deletingLeg = leg
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        TrashGlyph(color = accent, size = 15.dp)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = distText,
                        onValueChange = { raw ->
                            if (raw.length <= 7 && raw.all { it.isDigit() || it == '.' }) distText = raw
                        },
                        singleLine = true,
                        label = { Text("Distance driven (${units.dist.symbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(9.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            unfocusedBorderColor = Hairline,
                            focusedLabelColor = accent,
                            unfocusedLabelColor = Titanium,
                            focusedTextColor = Platinum,
                            unfocusedTextColor = Platinum,
                            cursorColor = accent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                if (isEv) "Battery used (%)" else "Fuel used (%)",
                                color = Platinum,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                units.formatEnergyUsed(previewEnergy, isEv),
                                color = Titanium,
                                fontSize = 11.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .luxButtonSurface(appearance, active = false, radiusDp = 6.dp)
                                    .clickable(enabled = pctVal > 1) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        pctVal = (pctVal - 1).coerceAtLeast(1)
                                    },
                                contentAlignment = Alignment.Center
                            ) { Text("−", color = if (pctVal > 1) Platinum else BrushedSteel, fontSize = 15.sp) }
                            Text(
                                "$pctVal%",
                                color = accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                modifier = Modifier.width(42.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .luxButtonSurface(appearance, active = false, radiusDp = 6.dp)
                                    .clickable(enabled = pctVal < 100) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        pctVal = (pctVal + 1).coerceAtMost(100)
                                    },
                                contentAlignment = Alignment.Center
                            ) { Text("+", color = if (pctVal < 100) Platinum else BrushedSteel, fontSize = 15.sp) }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xB808090C))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Recalculated", color = Titanium, fontSize = 11.5.sp)
                        Text(
                            previewEff?.let { "${units.formatBaseEff(it, isEv)} $effUnitLabel" } ?: "—",
                            color = accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = editedMiles != null,
                    onClick = {
                        val miles = editedMiles ?: return@Button
                        editingLeg = null
                        onEditLeg(leg.timestampMs, miles, pctVal)
                    },
                    shape = appearance.buttonRadius,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = appearance.accentForeground
                    )
                ) { Text("Save", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingLeg = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = Silver)
                ) { Text("Cancel") }
            }
        )
    }

    // Delete Individual Data Point Confirmation Dialog
    deletingLeg?.let { leg ->
        AlertDialog(
            onDismissRequest = { deletingLeg = null },
            containerColor = Color(0xFF131519),
            titleContentColor = Platinum,
            textContentColor = Silver,
            shape = PanelRadius,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .luxButtonSurface(appearance, active = false, radiusDp = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TrashGlyph(color = accent, size = 16.dp)
                    }
                    Text("Delete data point?", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            text = {
                Text(
                    "Remove the ${leg.dateLabel} leg (${units.formatDist(leg.deltaMiles)} · ${units.formatBaseEff(leg.baseEff, isEv)} $effUnitLabel) from your efficiency curve? Neighboring legs won't be affected.",
                    color = Titanium,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingLeg = null
                        selectedLegIdx = null
                        onDeleteLeg(leg.timestampMs)
                    },
                    shape = appearance.buttonRadius,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = appearance.accentForeground
                    )
                ) { Text("Delete", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { deletingLeg = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = Silver)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EditPencilGlyph(color: Color, size: Dp = 14.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 2.0f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val pen = Path().apply {
            moveTo(16.5f * s, 3.5f * s)
            lineTo(20.5f * s, 7.5f * s)
            lineTo(8.5f * s, 19.5f * s)
            lineTo(3.5f * s, 20.5f * s)
            lineTo(4.5f * s, 15.5f * s)
            close()
        }
        drawPath(pen, color, style = stroke)
    }
}

@Composable
private fun EfficiencyStatBox(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Platinum
) {
    val appearance = LocalAppearance.current
    Column(
        modifier = modifier
            .luxCardSurface(appearance, radiusDp = 10.dp)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = Titanium, fontSize = 9.5.sp, letterSpacing = 1.1.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(
            value,
            color = valueColor,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
        Text(sub, color = Titanium, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LivingEfficiencyCurveCanvas(
    legs: List<EfficiencyLeg>,
    values: List<Float>,
    avgValue: Float,
    selectedIdx: Int,
    accent: Color,
    onSelectIdx: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectCb by rememberUpdatedState(onSelectIdx)
    val count = values.size

    Canvas(
        modifier = modifier.pointerInput(count) {
            if (count <= 0) return@pointerInput
            detectTapGestures { offset ->
                val padL = 18.dp.toPx()
                val padR = 18.dp.toPx()
                val usable = (size.width - padL - padR).coerceAtLeast(1f)
                val frac = ((offset.x - padL) / usable).coerceIn(0f, 1f)
                val idx = if (count == 1) 0 else (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)
                selectCb(idx)
            }
        }
    ) {
        if (values.isEmpty()) return@Canvas
        val padL = 18.dp.toPx()
        val padR = 18.dp.toPx()
        val padTop = 16.dp.toPx()
        val padBottom = 26.dp.toPx()
        val plotW = (size.width - padL - padR).coerceAtLeast(1f)
        val plotH = (size.height - padTop - padBottom).coerceAtLeast(1f)

        val minV = minOf(values.min(), avgValue)
        val maxV = maxOf(values.max(), avgValue)
        val margin = ((maxV - minV) * 0.18f).coerceAtLeast(0.3f)
        val lo = minV - margin
        val hi = maxV + margin
        val span = (hi - lo).coerceAtLeast(0.5f)
        fun yFor(v: Float) = padTop + plotH * (1f - ((v - lo) / span).coerceIn(0f, 1f))
        fun xFor(i: Int) = if (count == 1) padL + plotW / 2f else padL + plotW * (i.toFloat() / (count - 1))

        val pts = values.mapIndexed { i, v -> Offset(xFor(i), yFor(v)) }

        // Subtle horizontal grid lines
        listOf(0.2f, 0.5f, 0.8f).forEach { f ->
            val gy = padTop + plotH * f
            drawLine(
                color = Color.White.copy(alpha = 0.05f),
                start = Offset(padL, gy),
                end = Offset(size.width - padR, gy),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Dashed average baseline
        val avgY = yFor(avgValue)
        drawLine(
            color = Color.White.copy(alpha = 0.22f),
            start = Offset(padL, avgY),
            end = Offset(size.width - padR, avgY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
        )

        // Smooth Catmull-Rom living spline + vertical gradient fill
        if (pts.size >= 2) {
            val curve = buildCatmullRomPath(pts)
            val fill = Path().apply {
                addPath(curve)
                lineTo(pts.last().x, padTop + plotH)
                lineTo(pts.first().x, padTop + plotH)
                close()
            }
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    0f to accent.copy(alpha = 0.26f),
                    1f to Color.Transparent,
                    startY = padTop,
                    endY = padTop + plotH
                )
            )
            drawPath(
                path = curve,
                color = accent,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Charge / refuel baseline markers along bottom rail
        val baseRailY = padTop + plotH + 4.dp.toPx()
        legs.forEachIndexed { i, leg ->
            if (leg.chargeEvent != null) {
                drawCircle(
                    color = accent.copy(alpha = 0.72f),
                    radius = 2.5.dp.toPx(),
                    center = Offset(pts[i].x, baseRailY)
                )
            }
        }

        // Selected crosshair + luxury diamond marker
        val safeIdx = selectedIdx.coerceIn(0, pts.lastIndex)
        val selPt = pts[safeIdx]
        drawLine(
            color = accent.copy(alpha = 0.45f),
            start = Offset(selPt.x, padTop),
            end = Offset(selPt.x, padTop + plotH),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
        )
        drawCircle(color = accent.copy(alpha = 0.24f), radius = 9.dp.toPx(), center = selPt)
        val dR = 5.dp.toPx()
        val diamond = Path().apply {
            moveTo(selPt.x, selPt.y - dR)
            lineTo(selPt.x + dR, selPt.y)
            lineTo(selPt.x, selPt.y + dR)
            lineTo(selPt.x - dR, selPt.y)
            close()
        }
        drawPath(diamond, Platinum)
        drawPath(diamond, accent, style = Stroke(width = 1.5.dp.toPx()))

        // Crisp date axis ticks
        val labelPaint = android.graphics.Paint().apply {
            isAntiAlias = true
            textSize = 10.sp.toPx()
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT
        }
        val step = if (count <= 6) 1 else if (count <= 14) 2 else 3
        legs.forEachIndexed { i, leg ->
            if (i == safeIdx || i == 0 || i == legs.lastIndex || i % step == 0) {
                // Skip neighbors too close to the selected label
                if (i != safeIdx && abs(pts[i].x - selPt.x) < 38.dp.toPx()) return@forEachIndexed
                labelPaint.color = (if (i == safeIdx) accent else Titanium).toArgb()
                drawContext.canvas.nativeCanvas.drawText(
                    leg.dateLabel,
                    pts[i].x,
                    size.height - 4.dp.toPx(),
                    labelPaint
                )
            }
        }
    }
}

private fun buildCatmullRomPath(pts: List<Offset>): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts.first().x, pts.first().y)
    if (pts.size == 1) return path
    for (i in 0 until pts.lastIndex) {
        val p0 = pts.getOrElse(i - 1) { pts[i] }
        val p1 = pts[i]
        val p2 = pts[i + 1]
        val p3 = pts.getOrElse(i + 2) { p2 }
        val c1x = p1.x + (p2.x - p0.x) / 6f
        val c1y = p1.y + (p2.y - p0.y) / 6f
        val c2x = p2.x - (p3.x - p1.x) / 6f
        val c2y = p2.y - (p3.y - p1.y) / 6f
        path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
    }
    return path
}
