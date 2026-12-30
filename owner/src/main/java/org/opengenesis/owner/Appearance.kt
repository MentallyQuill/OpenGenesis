package org.opengenesis.owner

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class BackdropMode(val id: String, val label: String) {
    CARBON("carbon", "Carbon"),
    SOLID("solid", "Solid"),
    CUSTOM("custom", "Custom");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: CARBON
    }
}

internal enum class FillStyle(val id: String, val label: String) {
    GRADIENT("gradient", "Gradient"),
    GLASS("glass", "Smoked Glass"),
    FLAT("flat", "Flat");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: GRADIENT
    }
}

internal enum class GradFeel(val id: String, val label: String) {
    TOP("top", "Top-Lit"),
    DEEP("deep", "Deep"),
    REVERSE("reverse", "Reverse");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: TOP
    }
}

internal enum class CornerStyle(val id: String, val label: String, val buttonDp: Int, val cardDp: Int) {
    SHARP("sharp", "Sharp", 6, 7),
    TAILORED("tailored", "Tailored", 10, 11),
    SOFT("soft", "Soft", 14, 15);

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: TAILORED
    }
}

internal enum class MotionMode(val id: String, val label: String) {
    SMOOTH("smooth", "Smooth"),
    REDUCED("reduced", "Reduced"),
    OFF("off", "Off");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: SMOOTH
    }
}

internal data class AccentPreset(val name: String, val color: Color)
internal data class GradientPreset(
    val name: String,
    val topArgb: Int,
    val botArgb: Int,
    val angle: Int,
    val stop: Int
)

internal val ACCENT_PRESETS = listOf(
    AccentPreset("Champagne", Color(0xFFD4B483)),
    AccentPreset("Titanium", Color(0xFFC8CED6)),
    AccentPreset("Copper", Color(0xFFC9895E)),
    AccentPreset("Mint", Color(0xFF66C7B2)),
    AccentPreset("Glacier", Color(0xFF7FB6E6)),
    AccentPreset("Magma", Color(0xFFEE6A24))
)

internal val CUSTOM_BG_PRESETS = listOf(
    GradientPreset("Carbon Depth", 0xFF121417.toInt(), 0xFF040405.toInt(), 180, 68),
    GradientPreset("Champagne Warmth", 0xFF1C1814.toInt(), 0xFF050506.toInt(), 180, 58),
    GradientPreset("Midnight", 0xFF121A2B.toInt(), 0xFF050609.toInt(), 180, 60),
    GradientPreset("Espresso", 0xFF201712.toInt(), 0xFF060505.toInt(), 175, 58),
    GradientPreset("Storr Pine", 0xFF101E19.toInt(), 0xFF050706.toInt(), 180, 60)
)

internal val DARK_BG_SWATCHES = listOf(
    Color(0xFF000000),
    Color(0xFF040405),
    Color(0xFF0A0B0C),
    Color(0xFF121417),
    Color(0xFF1C1814),
    Color(0xFF121A2B),
    Color(0xFF101E19),
    Color(0xFF1E1420)
)

internal data class AppearanceSettings(
    val accentArgb: Int = 0xFFD4B483.toInt(),
    val backdropMode: BackdropMode = BackdropMode.CARBON,
    val solidBgArgb: Int = 0xFF0A0B0C.toInt(),
    val customBgTopArgb: Int = 0xFF121417.toInt(),
    val customBgBotArgb: Int = 0xFF040405.toInt(),
    val customBgAngle: Int = 180,
    val customBgStop: Int = 68,
    val rimStrength: Int = 65,
    val fillStyle: FillStyle = FillStyle.GRADIENT,
    val gradFeel: GradFeel = GradFeel.TOP,
    val glassOpacity: Int = 64,
    val cornerStyle: CornerStyle = CornerStyle.TAILORED,
    val motionMode: MotionMode = MotionMode.SMOOTH
) {
    val accent: Color get() = Color(accentArgb)

    val accentBright: Color
        get() {
            val c = accent
            return Color(
                red = (c.red + (1f - c.red) * 0.36f).coerceIn(0f, 1f),
                green = (c.green + (1f - c.green) * 0.36f).coerceIn(0f, 1f),
                blue = (c.blue + (1f - c.blue) * 0.36f).coerceIn(0f, 1f),
                alpha = 1f
            )
        }

    val accentDeep: Color
        get() {
            val c = accent
            return Color(
                red = (c.red * 0.78f).coerceIn(0f, 1f),
                green = (c.green * 0.78f).coerceIn(0f, 1f),
                blue = (c.blue * 0.78f).coerceIn(0f, 1f),
                alpha = 1f
            )
        }

    val accentForeground: Color
        get() = if (accent.luminance() > 0.34f) Carbon else Platinum

    val rimFactor: Float get() = (rimStrength.coerceIn(0, 100)) / 100f
    val buttonRadius: RoundedCornerShape get() = RoundedCornerShape(cornerStyle.buttonDp.dp)
    val cardRadius: RoundedCornerShape get() = RoundedCornerShape(cornerStyle.cardDp.dp)
    val buttonRadiusDp: Dp get() = cornerStyle.buttonDp.dp
    val cardRadiusDp: Dp get() = cornerStyle.cardDp.dp

    val accentName: String
        get() = ACCENT_PRESETS.firstOrNull { it.color.toArgb() == accentArgb }?.name
            ?: formatHexRgb(accentArgb)

    val summaryLine: String
        get() {
            val bg = when (backdropMode) {
                BackdropMode.CARBON -> "Carbon"
                BackdropMode.SOLID -> "Solid"
                BackdropMode.CUSTOM -> "Custom gradient"
            }
            val rim = if (rimStrength == 0) "Rim off" else "Rim $rimStrength%"
            return "$bg · $accentName · $rim"
        }
}

internal val LocalAppearance = compositionLocalOf { AppearanceSettings() }

internal class AppearanceStore(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("open_genesis_appearance", Context.MODE_PRIVATE)

    private fun defaultMotionMode(): MotionMode {
        val scale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        return if (scale <= 0.01f) MotionMode.REDUCED else MotionMode.SMOOTH
    }

    fun load(): AppearanceSettings = AppearanceSettings(
        accentArgb = prefs.getInt("accent_argb", 0xFFD4B483.toInt()),
        backdropMode = BackdropMode.fromId(prefs.getString("backdrop_mode", null)),
        solidBgArgb = prefs.getInt("solid_bg_argb", 0xFF0A0B0C.toInt()),
        customBgTopArgb = prefs.getInt("custom_bg_top", 0xFF121417.toInt()),
        customBgBotArgb = prefs.getInt("custom_bg_bot", 0xFF040405.toInt()),
        customBgAngle = prefs.getInt("custom_bg_angle", 180).coerceIn(0, 360),
        customBgStop = prefs.getInt("custom_bg_stop", 68).coerceIn(20, 90),
        rimStrength = prefs.getInt("rim_strength", 65).coerceIn(0, 100),
        fillStyle = FillStyle.fromId(prefs.getString("fill_style", null)),
        gradFeel = GradFeel.fromId(prefs.getString("grad_feel", null)),
        glassOpacity = prefs.getInt("glass_opacity", 64).coerceIn(35, 88),
        cornerStyle = CornerStyle.fromId(prefs.getString("corner_style", null)),
        motionMode = prefs.getString("motion_mode", null)?.let(MotionMode::fromId) ?: defaultMotionMode()
    )

    fun save(next: AppearanceSettings) {
        prefs.edit()
            .putInt("accent_argb", next.accentArgb)
            .putString("backdrop_mode", next.backdropMode.id)
            .putInt("solid_bg_argb", next.solidBgArgb)
            .putInt("custom_bg_top", next.customBgTopArgb)
            .putInt("custom_bg_bot", next.customBgBotArgb)
            .putInt("custom_bg_angle", next.customBgAngle.coerceIn(0, 360))
            .putInt("custom_bg_stop", next.customBgStop.coerceIn(20, 90))
            .putInt("rim_strength", next.rimStrength.coerceIn(0, 100))
            .putString("fill_style", next.fillStyle.id)
            .putString("grad_feel", next.gradFeel.id)
            .putInt("glass_opacity", next.glassOpacity.coerceIn(35, 88))
            .putString("corner_style", next.cornerStyle.id)
            .putString("motion_mode", next.motionMode.id)
            .apply()
    }
}

internal fun formatHexRgb(argb: Int): String =
    String.format("#%06X", argb and 0xFFFFFF)

internal fun parseHexRgb(text: String): Int? {
    val clean = text.trim().removePrefix("#")
    if (clean.length != 6 || !clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    return (0xFF000000.toInt()) or clean.toInt(16)
}

internal fun rgbToHsvTriple(argb: Int): Triple<Float, Float, Float> {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    return Triple(hsv[0], hsv[1], hsv[2])
}

internal fun hsvToArgb(h: Float, s: Float, v: Float): Int =
    android.graphics.Color.HSVToColor(floatArrayOf(h.coerceIn(0f, 359.9f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))

/**
 * Lightweight GPU-native stationary 2-color gradient canvas.
 * Default Carbon theme: Carbon top (#121417 -> #0A0B0C at 38%) deepening into near-black (#040405).
 */
internal fun Modifier.appBackdrop(appearance: AppearanceSettings): Modifier = this.drawBehind {
    when (appearance.backdropMode) {
        BackdropMode.CARBON -> {
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0xFF121417),
                    0.38f to Color(0xFF0A0B0C),
                    1.0f to Color(0xFF040405)
                )
            )
        }
        BackdropMode.SOLID -> {
            drawRect(color = Color(appearance.solidBgArgb))
        }
        BackdropMode.CUSTOM -> {
            val top = Color(appearance.customBgTopArgb)
            val bot = Color(appearance.customBgBotArgb)
            val stopFrac = (appearance.customBgStop / 100f).coerceIn(0.2f, 0.9f)
            val rad = (appearance.customBgAngle - 90.0) * PI / 180.0
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val cx = size.width / 2f
            val cy = size.height / 2f
            val halfW = size.width / 2f
            val halfH = size.height / 2f
            val start = Offset(cx - dx * halfW, cy - dy * halfH)
            val end = Offset(cx + dx * halfW, cy + dy * halfH)
            drawRect(
                brush = Brush.linearGradient(
                    0.0f to top,
                    stopFrac to bot,
                    1.0f to bot,
                    start = start,
                    end = end
                )
            )
        }
    }
}

/**
 * Tightened Champagne Horizon Rim surface for interactive controls (buttons & tiles):
 * - Deep dark vertical gradient fill (never bright or muddy)
 * - Zero outer fuzzy glow
 * - Tight 1dp top-lit border tapering sharply by ~26% down the flanks
 * - Subtle top-bevel catch-light (9% height lip) + narrow 12%-inset 1dp top specular crest
 */
internal fun Modifier.luxButtonSurface(
    appearance: AppearanceSettings,
    active: Boolean = false,
    radiusDp: Dp = appearance.buttonRadiusDp
): Modifier = this
    .clip(RoundedCornerShape(radiusDp))
    .drawWithContent {
        val w = size.width
        val h = size.height
        val r = radiusDp.toPx()
        val cr = CornerRadius(r, r)
        val rim = appearance.rimFactor
        val acc = appearance.accent
        val accHi = appearance.accentBright

        // 1. Body fill according to fillStyle & gradFeel
        when (appearance.fillStyle) {
            FillStyle.FLAT -> {
                val flatColor = if (active) Color(0xFF1F2227) else Color(0xFF141619)
                drawRoundRect(color = flatColor, cornerRadius = cr)
            }
            FillStyle.GLASS -> {
                val aTop = (appearance.glassOpacity / 100f).coerceIn(0.35f, 0.88f)
                val aMid = (aTop + 0.08f).coerceAtMost(0.92f)
                val aBot = (aTop + 0.16f).coerceAtMost(0.96f)
                val topC = if (active) Color(0xFF1C1B19).copy(alpha = (aTop + 0.08f).coerceAtMost(0.94f))
                else Color(0xFF191B20).copy(alpha = aTop)
                val midC = Color(0xFF101216).copy(alpha = aMid)
                val botC = Color(0xFF08090C).copy(alpha = aBot)
                val stops = when (appearance.gradFeel) {
                    GradFeel.TOP -> arrayOf(0f to topC, 0.54f to midC, 1f to botC)
                    GradFeel.DEEP -> arrayOf(0f to topC, 0.42f to botC, 1f to Color(0xFF050608).copy(alpha = aBot))
                    GradFeel.REVERSE -> arrayOf(0f to botC, 0.5f to midC, 1f to topC)
                }
                drawRoundRect(brush = Brush.verticalGradient(*stops), cornerRadius = cr)
            }
            FillStyle.GRADIENT -> {
                val stops = if (active) {
                    when (appearance.gradFeel) {
                        GradFeel.TOP -> arrayOf(0f to Color(0xFF1A1816), 0.52f to Color(0xFF111112), 1f to Color(0xFF090A0C))
                        GradFeel.DEEP -> arrayOf(0f to Color(0xFF171614), 0.44f to Color(0xFF0D0E10), 1f to Color(0xFF07080A))
                        GradFeel.REVERSE -> arrayOf(0f to Color(0xFF0A0B0D), 0.52f to Color(0xFF121214), 1f to Color(0xFF1A1816))
                    }
                } else {
                    when (appearance.gradFeel) {
                        GradFeel.TOP -> arrayOf(0f to Color(0xFF16181C), 0.52f to Color(0xFF0F1013), 1f to Color(0xFF090A0D))
                        GradFeel.DEEP -> arrayOf(0f to Color(0xFF14161A), 0.44f to Color(0xFF0B0C0F), 1f to Color(0xFF060709))
                        GradFeel.REVERSE -> arrayOf(0f to Color(0xFF0A0B0E), 0.52f to Color(0xFF0F1115), 1f to Color(0xFF16181C))
                    }
                }
                drawRoundRect(brush = Brush.verticalGradient(*stops), cornerRadius = cr)
            }
        }

        // 2. Tight top-bevel catch-light lip (9% height — zero big messy bloom)
        if (rim > 0.01f) {
            val lipH = (h * 0.14f).coerceIn(4.dp.toPx(), 10.dp.toPx())
            val lipAlpha = (if (active) 0.18f else 0.09f) * rim
            drawRect(
                brush = Brush.verticalGradient(
                    0f to accHi.copy(alpha = lipAlpha),
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = lipH
                ),
                topLeft = Offset.Zero,
                size = Size(w, lipH)
            )
        }

        drawContent()

        // 3. Precision 1dp border tapering sharply from top bevel down to subtle graphite base
        val sw = 1.dp.toPx()
        val half = sw / 2f
        val borderTopAlpha = if (rim <= 0.01f) 0.10f else (if (active) 0.62f else 0.34f) * rim
        val borderMidAlpha = if (rim <= 0.01f) 0.07f else (if (active) 0.16f else 0.09f) * rim
        val borderBrush = Brush.verticalGradient(
            0.0f to (if (rim > 0.01f) accHi else Silver).copy(alpha = borderTopAlpha),
            0.28f to (if (rim > 0.01f) acc else Silver).copy(alpha = borderMidAlpha),
            1.0f to Color.White.copy(alpha = 0.05f)
        )
        drawRoundRect(
            brush = borderBrush,
            topLeft = Offset(half, half),
            size = Size((w - sw).coerceAtLeast(1f), (h - sw).coerceAtLeast(1f)),
            cornerRadius = cr,
            style = Stroke(width = sw)
        )

        // 4. Narrow 12%-inset 1dp top specular crest
        if (rim > 0.01f) {
            val inset = w * 0.12f
            val crestAlpha = (if (active) 0.72f else 0.34f) * rim
            drawLine(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to accHi.copy(alpha = crestAlpha),
                    1f to Color.Transparent,
                    startX = inset,
                    endX = w - inset
                ),
                start = Offset(inset, half),
                end = Offset(w - inset, half),
                strokeWidth = 1.1.dp.toPx()
            )
        }
    }

/**
 * Tailored luxury container card matching the active button material, corner radius, and rim strength.
 */
internal fun Modifier.luxCardSurface(
    appearance: AppearanceSettings,
    accentBorder: Boolean = false,
    radiusDp: Dp = appearance.cardRadiusDp
): Modifier = this
    .clip(RoundedCornerShape(radiusDp))
    .drawWithContent {
        val w = size.width
        val h = size.height
        val r = radiusDp.toPx()
        val cr = CornerRadius(r, r)
        val rim = appearance.rimFactor
        val acc = appearance.accent
        val accHi = appearance.accentBright

        when (appearance.fillStyle) {
            FillStyle.FLAT -> {
                drawRoundRect(color = Color(0xFF141619), cornerRadius = cr)
            }
            FillStyle.GLASS -> {
                val aTop = (appearance.glassOpacity / 100f).coerceIn(0.35f, 0.88f)
                val aBot = (aTop + 0.16f).coerceAtMost(0.95f)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFF17191E).copy(alpha = aTop),
                        1f to Color(0xFF0A0B0E).copy(alpha = aBot)
                    ),
                    cornerRadius = cr
                )
            }
            FillStyle.GRADIENT -> {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFF15171B),
                        0.55f to Color(0xFF101114),
                        1f to Color(0xFF0B0C0F)
                    ),
                    cornerRadius = cr
                )
            }
        }

        drawContent()

        val sw = 1.dp.toPx()
        val half = sw / 2f
        val topAlpha = when {
            accentBorder -> 0.56f
            rim <= 0.01f -> 0.08f
            else -> 0.20f * rim
        }
        val borderBrush = Brush.verticalGradient(
            0f to (if (accentBorder || rim > 0.01f) accHi else Silver).copy(alpha = topAlpha),
            0.35f to (if (accentBorder) acc.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.05f)),
            1f to Color.White.copy(alpha = 0.04f)
        )
        drawRoundRect(
            brush = borderBrush,
            topLeft = Offset(half, half),
            size = Size((w - sw).coerceAtLeast(1f), (h - sw).coerceAtLeast(1f)),
            cornerRadius = cr,
            style = Stroke(width = sw)
        )
    }

/**
 * Unified segmented control using the user's Accent Color (Satin Champagne default) on the selected item
 * instead of harsh bright white.
 */
@Composable
internal fun <T> LuxSegmentedControl(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 34.dp,
    enabled: Boolean = true
) {
    val appearance = LocalAppearance.current
    val outerShape = RoundedCornerShape(8.dp)
    val innerShape = RoundedCornerShape(6.dp)
    Row(
        modifier = modifier
            .clip(outerShape)
            .background(Color(0xB808090B))
            .drawWithContent {
                drawContent()
                val sw = 1.dp.toPx()
                val half = sw / 2f
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.07f),
                    topLeft = Offset(half, half),
                    size = Size(size.width - sw, size.height - sw),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    style = Stroke(sw)
                )
            }
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items.forEach { (value, label) ->
            val isSel = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .clip(innerShape)
                    .background(if (isSel) appearance.accent else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(value) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (isSel) appearance.accentForeground else Titanium,
                    fontSize = 12.sp,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Sleek dark-luxury sliding toggle switch (1:1 v097 mockup `.og-switch` — 38×22dp pill, 16dp sliding thumb).
 * Respects MotionMode so Reduced/Off transitions snap cleanly without animation overhead.
 */
@Composable
internal fun LuxToggleSwitch(
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalAppearance.current
    val smooth = appearance.motionMode == MotionMode.SMOOTH
    val isOn = checked && enabled
    val targetTrack = when {
        isOn -> appearance.accent
        !enabled -> Color(0xFF191B20)
        else -> Color(0xFF23262C)
    }
    val targetThumb = when {
        isOn -> appearance.accentForeground
        !enabled -> Color(0xFF4F555D)
        else -> Titanium
    }
    val trackColor by animateColorAsState(
        targetValue = targetTrack,
        animationSpec = tween(if (smooth) 160 else 0),
        label = "switchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = targetThumb,
        animationSpec = tween(if (smooth) 160 else 0),
        label = "switchThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 16.dp else 0.dp,
        animationSpec = tween(if (smooth) 180 else 0, easing = FastOutSlowInEasing),
        label = "switchSlide"
    )
    Box(
        modifier = modifier
            .width(38.dp)
            .height(22.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(enabled = enabled, onClick = onCheckedChange)
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(16.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}
