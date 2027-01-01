package org.opengenesis.owner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal enum class ColorPickerRole { ACCENT, BACKGROUND, PAINT }

internal data class ColorPickerRequest(
    val title: String,
    val role: ColorPickerRole,
    val initialArgb: Int,
    val onPreview: (Int) -> Unit,
    val onRevert: (Int) -> Unit,
    val swatches: List<Color> = emptyList()
)

@Composable
internal fun AppearanceScreen(
    appearance: AppearanceSettings,
    onUpdate: (AppearanceSettings) -> Unit,
    onBack: () -> Unit
) {
    var pickerReq by remember { mutableStateOf<ColorPickerRequest?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header with Reset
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
            Text("Appearance", color = Platinum, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "Reset",
                color = appearance.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(TrackRadius)
                    .clickable {
                        onUpdate(AppearanceSettings(motionMode = appearance.motionMode))
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }

        // Live Resting / Active Preview Tiles
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .luxButtonSurface(appearance, active = false),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                LockGlyph(locked = true, color = MutedIcon, size = 17.dp)
                Spacer(Modifier.height(4.dp))
                Text("Resting", color = Titanium, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .luxButtonSurface(appearance, active = true),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                FanGlyph(color = appearance.accent, size = 17.dp, spinning = false)
                Spacer(Modifier.height(4.dp))
                Text("Active", color = appearance.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }

        // 1. Accent Color
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ACCENT COLOR", color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
                Text(appearance.accentName, color = appearance.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    ACCENT_PRESETS.forEach { preset ->
                        val sel = preset.color.toArgb() == appearance.accentArgb
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(preset.color)
                                .border(
                                    width = if (sel) 2.dp else 1.dp,
                                    color = if (sel) Platinum else Color.White.copy(alpha = 0.22f),
                                    shape = CircleShape
                                )
                                .clickable { onUpdate(appearance.copy(accentArgb = preset.color.toArgb())) }
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        formatHexRgb(appearance.accentArgb),
                        color = Titanium,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    ColorWell(
                        color = appearance.accent,
                        onClick = {
                            val start = appearance.accentArgb
                            pickerReq = ColorPickerRequest(
                                title = "Accent Color",
                                role = ColorPickerRole.ACCENT,
                                initialArgb = start,
                                onPreview = { argb -> onUpdate(appearance.copy(accentArgb = argb)) },
                                onRevert = { orig -> onUpdate(appearance.copy(accentArgb = orig)) }
                            )
                        }
                    )
                }
            }
        }

        // 2. Background Gradient Studio
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("BACKGROUND", color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
                if (appearance.backdropMode == BackdropMode.CARBON) {
                    Text("Carbon top · Deep black base", color = Titanium, fontSize = 11.sp)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LuxSegmentedControl(
                    items = BackdropMode.entries.map { it to it.label },
                    selected = appearance.backdropMode,
                    onSelect = { onUpdate(appearance.copy(backdropMode = it)) },
                    modifier = Modifier.fillMaxWidth()
                )

                if (appearance.backdropMode == BackdropMode.SOLID) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Solid canvas color", color = Silver, fontSize = 12.sp)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xB308090B))
                                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                                    .clickable { onUpdate(appearance.copy(solidBgArgb = 0xFF000000.toInt())) }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text("OLED Black", color = Silver, fontSize = 11.sp)
                            }
                            ColorWell(
                                color = Color(appearance.solidBgArgb),
                                onClick = {
                                    val start = appearance.solidBgArgb
                                    pickerReq = ColorPickerRequest(
                                        title = "Canvas Color",
                                        role = ColorPickerRole.BACKGROUND,
                                        initialArgb = start,
                                        onPreview = { argb -> onUpdate(appearance.copy(solidBgArgb = argb)) },
                                        onRevert = { orig -> onUpdate(appearance.copy(solidBgArgb = orig)) }
                                    )
                                }
                            )
                        }
                    }
                }

                if (appearance.backdropMode == BackdropMode.CUSTOM) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x8C08090B))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Top", color = Silver, fontSize = 12.sp)
                            ColorWell(
                                color = Color(appearance.customBgTopArgb),
                                onClick = {
                                    val start = appearance.customBgTopArgb
                                    pickerReq = ColorPickerRequest(
                                        title = "Top Gradient Color",
                                        role = ColorPickerRole.BACKGROUND,
                                        initialArgb = start,
                                        onPreview = { argb -> onUpdate(appearance.copy(customBgTopArgb = argb)) },
                                        onRevert = { orig -> onUpdate(appearance.copy(customBgTopArgb = orig)) }
                                    )
                                }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .luxButtonSurface(appearance, active = false, radiusDp = 7.dp)
                                .clickable {
                                    onUpdate(
                                        appearance.copy(
                                            customBgTopArgb = appearance.customBgBotArgb,
                                            customBgBotArgb = appearance.customBgTopArgb
                                        )
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("⇄", color = Silver, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x8C08090B))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Bottom", color = Silver, fontSize = 12.sp)
                            ColorWell(
                                color = Color(appearance.customBgBotArgb),
                                onClick = {
                                    val start = appearance.customBgBotArgb
                                    pickerReq = ColorPickerRequest(
                                        title = "Bottom Gradient Color",
                                        role = ColorPickerRole.BACKGROUND,
                                        initialArgb = start,
                                        onPreview = { argb -> onUpdate(appearance.copy(customBgBotArgb = argb)) },
                                        onRevert = { orig -> onUpdate(appearance.copy(customBgBotArgb = orig)) }
                                    )
                                }
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Angle", color = Titanium, fontSize = 11.sp)
                                Text(
                                    "${appearance.customBgAngle}°",
                                    color = Platinum,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                            Slider(
                                value = appearance.customBgAngle.toFloat(),
                                onValueChange = { onUpdate(appearance.copy(customBgAngle = (it / 5f).roundToInt() * 5)) },
                                valueRange = 0f..360f,
                                colors = SliderDefaults.colors(
                                    thumbColor = appearance.accent,
                                    activeTrackColor = appearance.accent,
                                    inactiveTrackColor = Color(0xFF282C33)
                                )
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Blend horizon", color = Titanium, fontSize = 11.sp)
                                Text(
                                    "${appearance.customBgStop}%",
                                    color = Platinum,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                            Slider(
                                value = appearance.customBgStop.toFloat(),
                                onValueChange = { onUpdate(appearance.copy(customBgStop = (it / 2f).roundToInt() * 2)) },
                                valueRange = 20f..90f,
                                colors = SliderDefaults.colors(
                                    thumbColor = appearance.accent,
                                    activeTrackColor = appearance.accent,
                                    inactiveTrackColor = Color(0xFF282C33)
                                )
                            )
                        }
                    }

                    // Gradient presets wrapped into rows
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CUSTOM_BG_PRESETS.chunked(3).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { gp ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xA608090B))
                                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                                            .clickable {
                                                onUpdate(
                                                    appearance.copy(
                                                        customBgTopArgb = gp.topArgb,
                                                        customBgBotArgb = gp.botArgb,
                                                        customBgAngle = gp.angle,
                                                        customBgStop = gp.stop
                                                    )
                                                )
                                            }
                                            .padding(horizontal = 7.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color(gp.topArgb), Color(gp.botArgb))
                                                    )
                                                )
                                                .border(0.8.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                        )
                                        Text(gp.name, color = Silver, fontSize = 10.sp, maxLines = 1)
                                    }
                                }
                                if (row.size < 3) {
                                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Rim Highlight & Button Surfaces
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "BUTTONS & SURFACES",
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Rim highlight", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (appearance.rimStrength == 0) "Off" else "${appearance.rimStrength}%",
                            color = appearance.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                    Slider(
                        value = appearance.rimStrength.toFloat(),
                        onValueChange = { onUpdate(appearance.copy(rimStrength = (it / 5f).roundToInt() * 5)) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = appearance.accent,
                            activeTrackColor = appearance.accent,
                            inactiveTrackColor = Color(0xFF282C33)
                        )
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Button fill", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    LuxSegmentedControl(
                        items = FillStyle.entries.map { it to it.label },
                        selected = appearance.fillStyle,
                        onSelect = { onUpdate(appearance.copy(fillStyle = it)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (appearance.fillStyle != FillStyle.FLAT) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Gradient style", color = Titanium, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        LuxSegmentedControl(
                            items = GradFeel.entries.map { it to it.label },
                            selected = appearance.gradFeel,
                            onSelect = { onUpdate(appearance.copy(gradFeel = it)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (appearance.fillStyle == FillStyle.GLASS) {
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Glass tint density", color = Titanium, fontSize = 11.sp)
                            Text(
                                "${appearance.glassOpacity}%",
                                color = Platinum,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        Slider(
                            value = appearance.glassOpacity.toFloat(),
                            onValueChange = { onUpdate(appearance.copy(glassOpacity = it.roundToInt())) },
                            valueRange = 35f..88f,
                            colors = SliderDefaults.colors(
                                thumbColor = appearance.accent,
                                activeTrackColor = appearance.accent,
                                inactiveTrackColor = Color(0xFF282C33)
                            )
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Corner geometry", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    LuxSegmentedControl(
                        items = CornerStyle.entries.map { it to it.label },
                        selected = appearance.cornerStyle,
                        onSelect = { onUpdate(appearance.copy(cornerStyle = it)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        // Motion & Interface
        Text("MOTION & INTERFACE", color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .luxCardSurface(appearance)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Screen transitions", color = Platinum, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    when (appearance.motionMode) {
                        MotionMode.SMOOTH -> "Subtle slide & crossfade · Interruptible"
                        MotionMode.REDUCED -> "Gentle crossfade · Pauses ambient loops"
                        MotionMode.OFF -> "Instant screen cuts · Zero motion"
                    },
                    color = Titanium,
                    fontSize = 12.sp
                )
            }
            LuxSegmentedControl(
                items = MotionMode.entries.map { it to it.label },
                selected = appearance.motionMode,
                onSelect = { onUpdate(appearance.copy(motionMode = it)) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    pickerReq?.let { req ->
        MobileColorPickerSheet(
            request = req,
            accent = appearance.accent,
            onDismiss = { revert ->
                if (revert) req.onRevert(req.initialArgb)
                pickerReq = null
            }
        )
    }
}

@Composable
private fun ColorWell(color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    )
}

/**
 * Native Android Compose bottom-sheet mobile color picker:
 * Touch-draggable 2D Saturation/Brightness pad + Hue rail + swatches + editable #HEX + dark-mode contrast guard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobileColorPickerSheet(
    request: ColorPickerRequest,
    accent: Color,
    onDismiss: (revert: Boolean) -> Unit
) {
    val initHsv = remember(request) { rgbToHsvTriple(request.initialArgb) }
    var hue by remember(request) { mutableFloatStateOf(initHsv.first) }
    var sat by remember(request) { mutableFloatStateOf(initHsv.second) }
    var value by remember(request) { mutableFloatStateOf(initHsv.third) }
    var hexText by remember(request) { mutableStateOf(formatHexRgb(request.initialArgb)) }

    val currentArgb = hsvToArgb(hue, sat, value)
    val currentColor = Color(currentArgb)
    val pureHueColor = Color(hsvToArgb(hue, 1f, 1f))
    val swatches = when (request.role) {
        ColorPickerRole.ACCENT -> ACCENT_PRESETS.map { it.color }
        ColorPickerRole.BACKGROUND -> DARK_BG_SWATCHES
        ColorPickerRole.PAINT -> request.swatches
    }

    fun applyHsv(nh: Float, ns: Float, nv: Float) {
        hue = nh.coerceIn(0f, 359.9f)
        sat = ns.coerceIn(0f, 1f)
        value = nv.coerceIn(0f, 1f)
        val next = hsvToArgb(hue, sat, value)
        hexText = formatHexRgb(next)
        request.onPreview(next)
    }

    ModalBottomSheet(
        onDismissRequest = { onDismiss(true) },
        containerColor = Color(0xFF121418),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF343840))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Cancel",
                    color = Titanium,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(TrackRadius)
                        .clickable { onDismiss(true) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
                Text(request.title, color = Platinum, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Done",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(TrackRadius)
                        .clickable { onDismiss(false) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }

            // 2D Saturation / Brightness Touch Pad
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            applyHsv(
                                hue,
                                (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                1f - (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            )
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            applyHsv(
                                hue,
                                (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                1f - (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            )
                        }
                    }
            ) {
                val r = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)),
                    cornerRadius = r
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
                    cornerRadius = r
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.12f),
                    cornerRadius = r,
                    style = Stroke(1.dp.toPx())
                )
                val cx = sat * size.width
                val cy = (1f - value) * size.height
                drawCircle(color = currentColor, radius = 9.dp.toPx(), center = Offset(cx, cy))
                drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(cx, cy), style = Stroke(2.2.dp.toPx()))
                drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = 10.5.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            }

            // Hue Spectrum Rail
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(CircleShape)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            applyHsv(frac * 359.9f, sat, value)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            applyHsv(frac * 359.9f, sat, value)
                        }
                    }
            ) {
                val spectrum = listOf(
                    Color(0xFFFF3B30), Color(0xFFFFCC00), Color(0xFF34C759),
                    Color(0xFF00C7BE), Color(0xFF007AFF), Color(0xFFAF52DE), Color(0xFFFF3B30)
                )
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(brush = Brush.horizontalGradient(spectrum), cornerRadius = r)
                val cx = ((hue / 360f) * size.width).coerceIn(size.height / 2f, size.width - size.height / 2f)
                drawCircle(color = pureHueColor, radius = 9.dp.toPx(), center = Offset(cx, size.height / 2f))
                drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(cx, size.height / 2f), style = Stroke(2.dp.toPx()))
            }

            // Swatches + Editable Hex
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    swatches.take(6).forEach { sw ->
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(sw)
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable {
                                    val (nh, ns, nv) = rgbToHsvTriple(sw.toArgb())
                                    applyHsv(nh, ns, nv)
                                }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC08090B))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(currentColor)
                            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    )
                    androidx.compose.foundation.text.BasicTextField(
                        value = hexText,
                        onValueChange = { next ->
                            if (next.length <= 7) {
                                hexText = next.uppercase()
                                parseHexRgb(next)?.let { parsed ->
                                    val (nh, ns, nv) = rgbToHsvTriple(parsed)
                                    hue = nh; sat = ns; value = nv
                                    request.onPreview(parsed)
                                }
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Platinum,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier.width(64.dp)
                    )
                }
            }

            // Smart dark-mode contrast guard
            val lum = currentColor.luminance()
            val lowAccent = request.role == ColorPickerRole.ACCENT && lum < 0.14f
            val brightBg = request.role == ColorPickerRole.BACKGROUND && lum > 0.18f
            if (lowAccent || brightBg) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.10f))
                        .border(1.dp, accent.copy(alpha = 0.26f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (lowAccent) "Low contrast on dark surfaces" else "Bright canvas may lower text legibility",
                        color = LocalAppearance.current.accentBright,
                        fontSize = 12.sp
                    )
                    Text(
                        if (lowAccent) "Lighten" else "Deepen",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            if (lowAccent) applyHsv(hue, sat.coerceAtMost(0.65f), value.coerceAtLeast(0.78f))
                            else applyHsv(hue, sat, value.coerceAtMost(0.14f))
                        }
                    )
                }
            }
        }
    }
}
