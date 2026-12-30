package org.opengenesis.owner

import android.graphics.PathMeasure
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.opengenesis.core.EnergyFlow
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// Strictly two-tone flat matte Genesis Satin Champagne & Carbon instrument palette (no red, no blue)
internal val Carbon = Color(0xFF0A0B0C)
internal val Graphite = Color(0xFF151719)
internal val Gunmetal = Color(0xFF222529)
internal val PendingSurface = Color(0xFF1A1C1F)
internal val Hairline = Color(0xFF2A2E33)
internal val BrushedSteel = Color(0xFF393D42)
internal val MutedIcon = Color(0xFF6B717A)
internal val Titanium = Color(0xFF858B92)
internal val Silver = Color(0xFFC2C7CD)
internal val Platinum = Color(0xFFF2F4F6)

// Genesis Satin Champagne Luxury Accent Family
internal val Champagne = Color(0xFFD4B483)
internal val ChampagneBright = Color(0xFFE5CFA4)
internal val ChampagneMuted = Color(0xFFA6865B)
internal val ChampagneDim = Color(0xFF3A3225)
internal val ChampagneTint = Color(0xFF1D1A15)
internal val AccentGold = Champagne

internal val TrackRadius = RoundedCornerShape(6.dp)
internal val ButtonRadius = RoundedCornerShape(8.dp)
internal val CardRadius = RoundedCornerShape(10.dp)
internal val PanelRadius = RoundedCornerShape(12.dp)

internal fun openGenesisColorScheme(accent: Color = Champagne) = darkColorScheme(
    primary = Platinum,
    onPrimary = Carbon,
    secondary = accent,
    onSecondary = Carbon,
    background = Carbon,
    onBackground = Platinum,
    surface = Graphite,
    onSurface = Platinum,
    surfaceVariant = Gunmetal,
    onSurfaceVariant = Silver,
    outline = Hairline,
    outlineVariant = BrushedSteel,
    error = accent,
    onError = Carbon
)

internal val OpenGenesisColors = openGenesisColorScheme(Champagne)

internal val clockTime: DateTimeFormatter =
    DateTimeFormatter.ofPattern("h:mm a").withZone(ZoneId.systemDefault())

internal fun formatCompactAge(observed: Instant?, now: Instant): String {
    observed ?: return "—"
    val seconds = Duration.between(observed, now).seconds
    return when {
        seconds < 45 -> "Now"
        seconds < 3600 -> "${seconds / 60}m"
        seconds < 86400 -> "${seconds / 3600}h"
        else -> "${seconds / 86400}d"
    }
}

internal fun formatDurationMin(minutes: Int?): String {
    if (minutes == null || minutes <= 0) return "—"
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

/** Gentle breathing caution dot matching v092 mockup (2.1s ease-in-out 1.0 -> 0.38). */
@Composable
internal fun BreathingDot(color: Color = LocalAppearance.current.accent, size: Dp = 6.dp) {
    val smooth = LocalAppearance.current.motionMode == MotionMode.SMOOTH
    val a = if (smooth) {
        val transition = rememberInfiniteTransition(label = "cautionBreathe")
        val anim by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.38f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breatheAlpha"
        )
        anim
    } else 1f
    Box(
        Modifier
            .size(size)
            .alpha(a)
            .clip(CircleShape)
            .background(color)
    )
}

/**
 * Signature Genesis twin parallel lines (1:1 v092 geometry):
 * - 3-layer track: #2A2E33 full track -> #393D42 up to target limit -> Platinum/Champagne up to SoC
 * - Crisp 2dp Satin Champagne vertical tick at targetLimit
 * - Synchronized identical height & speed directional flow:
 *   - CHARGING: left -> right
 *   - DRAINING: right -> left (reverse)
 *   - IDLE: static
 */
@Composable
internal fun TwinParallelLines(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    targetProgress: Float? = null,
    flow: EnergyFlow = EnergyFlow.IDLE,
    lowEnergy: Boolean = false,
    breathe: Boolean = false,
    fillColor: Color = if (lowEnergy) LocalAppearance.current.accent else Platinum,
    trackColor: Color = Hairline,
    targetTrackColor: Color = BrushedSteel,
    lineHeight: Dp = 3.dp,
    gap: Dp = 4.dp
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val isAnimating = appearance.motionMode == MotionMode.SMOOTH && flow != EnergyFlow.IDLE && progress != null && progress > 0.01f
    val isBreathing = appearance.motionMode == MotionMode.SMOOTH && breathe && flow == EnergyFlow.IDLE && progress != null && progress > 0.005f
    val phase = if (isAnimating) {
        val transition = rememberInfiniteTransition(label = "energyFlow")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (flow == EnergyFlow.CHARGING) 2100 else 2300,
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "flowPhase"
        )
        anim
    } else 0f
    val fillAlpha = if (isBreathing) {
        val transition = rememberInfiniteTransition(label = "criticalEnergyBreathe")
        val anim by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.42f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "criticalAlpha"
        )
        anim
    } else 1f

    val totalHeight = lineHeight * 2 + gap
    Canvas(modifier = modifier.height(totalHeight)) {
        val barH = lineHeight.toPx()
        val gapPx = gap.toPx()
        val corner = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        val w = size.width
        val clamped = (progress ?: 1f).coerceIn(0f, 1f)
        val fillW = w * clamped
        val limitW = targetProgress?.coerceIn(0f, 1f)?.let { w * it }

        for (barIdx in 0..1) {
            val y = barIdx * (barH + gapPx)
            if (progress == null) {
                drawRoundRect(fillColor, Offset(0f, y), Size(w, barH), corner)
            } else {
                val trackClip = Path().apply {
                    addRoundRect(RoundRect(0f, y, w, y + barH, corner))
                }
                clipPath(trackClip) {
                    drawRect(trackColor, Offset(0f, y), Size(w, barH))
                    if (limitW != null && limitW > 0.5f) {
                        drawRect(targetTrackColor, Offset(0f, y), Size(limitW, barH))
                    }
                    if (fillW > 0.5f) {
                        val fillClip = Path().apply {
                            addRect(Rect(0f, y, fillW, y + barH))
                        }
                        clipPath(fillClip) {
                            drawRect(fillColor.copy(alpha = fillColor.alpha * fillAlpha), Offset(0f, y), Size(fillW, barH))
                            if (isAnimating) {
                                val pulseW = (fillW * 0.34f).coerceAtLeast(24.dp.toPx())
                                val travel = fillW + pulseW
                                val startX = if (flow == EnergyFlow.CHARGING) {
                                    -pulseW + travel * phase
                                } else {
                                    fillW - travel * phase
                                }
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            accent.copy(alpha = 0.72f),
                                            Color.Transparent
                                        ),
                                        startX = startX,
                                        endX = startX + pulseW
                                    ),
                                    topLeft = Offset(startX, y),
                                    size = Size(pulseW, barH)
                                )
                            }
                        }
                    }
                    if (targetProgress != null && targetProgress in 0.45f..1.0f) {
                        val tx = (w * targetProgress).coerceIn(1f, w - 1f)
                        drawLine(
                            color = accent,
                            start = Offset(tx, y),
                            end = Offset(tx, y + barH),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Charging Screen Twin Parallel Energy Flow Strip (1:1 v092):
 * Two identical 3dp bars with 5dp gap:
 * - CHARGING: 34%-wide Satin Champagne glides left -> right in unison
 * - DRAINING: 34%-wide Satin Champagne glides right -> left (reverse!) in unison
 * - IDLE & plugged: static #393D42 bars
 * - IDLE & unplugged: static #262A30 empty tracks
 */
@Composable
internal fun TwinEnergyFlowStrip(
    flow: EnergyFlow,
    pluggedIn: Boolean,
    modifier: Modifier = Modifier
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val isAnimating = appearance.motionMode == MotionMode.SMOOTH && flow != EnergyFlow.IDLE
    val phase = if (isAnimating) {
        val transition = rememberInfiniteTransition(label = "chargeStripFlow")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "stripPhase"
        )
        anim
    } else 0f

    Canvas(modifier = modifier.fillMaxWidth().height(11.dp)) {
        val barH = 3.dp.toPx()
        val gapPx = 5.dp.toPx()
        val r = CornerRadius(barH / 2f, barH / 2f)
        val w = size.width

        for (i in 0..1) {
            val y = i * (barH + gapPx)
            val clip = Path().apply { addRoundRect(RoundRect(0f, y, w, y + barH, r)) }
            clipPath(clip) {
                drawRect(Color(0xFF262A30), Offset(0f, y), Size(w, barH))
                when {
                    isAnimating -> {
                        val glideW = w * 0.34f
                        val travel = w + glideW
                        val startX = if (flow == EnergyFlow.CHARGING) {
                            -glideW + travel * phase
                        } else {
                            w - travel * phase
                        }
                        val edgeFade = when {
                            phase < 0.15f -> phase / 0.15f
                            phase > 0.85f -> (1f - phase) / 0.15f
                            else -> 1f
                        }.coerceIn(0f, 1f)
                        drawRoundRect(
                            color = accent.copy(alpha = edgeFade),
                            topLeft = Offset(startX, y),
                            size = Size(glideW, barH),
                            cornerRadius = r
                        )
                    }
                    pluggedIn -> {
                        drawRect(BrushedSteel, Offset(0f, y), Size(w, barH))
                    }
                }
            }
        }
    }
}

/**
 * Satin Champagne perimeter snake animation wrapping around the outer border of an action button
 * while a remote command is actively in flight (flat matte, zero neon glow).
 */
internal fun Modifier.perimeterSnakeBorder(
    active: Boolean,
    cornerRadius: Dp = 8.dp,
    strokeWidth: Dp = 1.65.dp,
    color: Color? = null
): Modifier = composed {
    if (!active) return@composed this
    val appearance = LocalAppearance.current
    val resolvedColor = color ?: appearance.accent
    if (appearance.motionMode == MotionMode.OFF) {
        return@composed this.drawWithContent {
            drawContent()
            val sw = strokeWidth.toPx()
            val half = sw / 2f
            val r = cornerRadius.toPx()
            drawRoundRect(
                color = resolvedColor,
                topLeft = Offset(half, half),
                size = Size((size.width - sw).coerceAtLeast(1f), (size.height - sw).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = sw)
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "perimeterSnake")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "snakeProgress"
    )
    this.drawWithContent {
        drawContent()
        val sw = strokeWidth.toPx()
        val half = sw / 2f
        val r = cornerRadius.toPx()
        val nativePath = android.graphics.Path().apply {
            addRoundRect(
                half, half,
                (size.width - half).coerceAtLeast(half + 1f),
                (size.height - half).coerceAtLeast(half + 1f),
                r, r,
                android.graphics.Path.Direction.CW
            )
        }
        val pm = PathMeasure(nativePath, true)
        val totalLen = pm.length
        if (totalLen > 1f) {
            val segLen = totalLen * 0.28f
            val start = progress * totalLen
            val end = start + segLen
            val seg = android.graphics.Path()
            if (end <= totalLen) {
                pm.getSegment(start, end, seg, true)
            } else {
                pm.getSegment(start, totalLen, seg, true)
                pm.getSegment(0f, end - totalLen, seg, true)
            }
            drawRoundRect(
                color = resolvedColor.copy(alpha = 0.22f),
                topLeft = Offset(half, half),
                size = Size(size.width - sw, size.height - sw),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = 1.2.dp.toPx())
            )
            drawPath(
                path = seg.asComposePath(),
                color = resolvedColor,
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
    }
}

/** Flat Satin Champagne seat-heat level bars: 3 bars for front seats, 1 bar for rear (on/off). */
@Composable
internal fun SeatHeatBars(
    level: Int,
    maxBars: Int,
    barWidth: Dp = 12.dp,
    barHeight: Dp = 3.dp
) {
    val accent = LocalAppearance.current.accent
    if (maxBars <= 1) {
        Box(
            Modifier
                .width(barWidth * 2 + 4.dp)
                .height(barHeight)
                .background(if (level > 0) accent else Color(0xFF2C3036), RoundedCornerShape(1.dp))
        )
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (n in 1..maxBars) {
                Box(
                    Modifier
                        .width(barWidth)
                        .height(barHeight)
                        .background(if (level >= n) accent else Color(0xFF2C3036), RoundedCornerShape(1.dp))
                )
            }
        }
    }
}

/**
 * Exact 1:1 Compose port of the verified v092 3D Isometric Extruded Compass (78x58dp, viewBox 76x58):
 * - Stepped 3D dark rim base + dual concentric dial rings + dashed rim on approx/low GPS lock
 * - Dial-clipped cast shadow
 * - Exact screen-space backface-culled machined graphite vertical side walls
 * - 4 strictly planar brushed platinum-silver top triangles meeting at raised center apex
 * - Coplanar 20% Satin Champagne nose tip (#D4B483 / #A6865B)
 */
@Composable
internal fun IsometricCompass3D(
    bearingDeg: Float,
    quality: GpsQuality,
    modifier: Modifier = Modifier.width(78.dp).height(58.dp)
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val accentDeep = appearance.accentDeep
    Canvas(modifier = modifier) {
        val sx = size.width / 76f
        val sy = size.height / 58f
        val s = minOf(sx, sy)
        val cx = 38f * sx
        val cy = 29f * sy

        val rimStrokeColor = when (quality) {
            GpsQuality.LOW -> accent
            GpsQuality.APPROX -> Color(0xFF5C626B)
            GpsQuality.HIGH -> accent.copy(alpha = 0.28f)
        }
        val rimDash = if (quality == GpsQuality.HIGH) null else PathEffect.dashPathEffect(floatArrayOf(4f * s, 3f * s))

        // 1. Stepped 3D outer rim base (cy = 32.5)
        drawOval(
            color = Color(0xFF0B0C0E),
            topLeft = Offset(cx - 31f * sx, (32.5f - 17.5f) * sy),
            size = Size(62f * sx, 35f * sy)
        )
        drawOval(
            color = Gunmetal,
            topLeft = Offset(cx - 31f * sx, (32.5f - 17.5f) * sy),
            size = Size(62f * sx, 35f * sy),
            style = Stroke(width = 1.2f * s)
        )

        // 2. Recessed isometric dial face (cy = 29)
        drawOval(
            color = Color(0xFF101215),
            topLeft = Offset(cx - 31f * sx, cy - 17.5f * sy),
            size = Size(62f * sx, 35f * sy)
        )
        drawOval(
            color = rimStrokeColor,
            topLeft = Offset(cx - 31f * sx, cy - 17.5f * sy),
            size = Size(62f * sx, 35f * sy),
            style = Stroke(width = (if (quality == GpsQuality.LOW) 1.35f else 1.2f) * s, pathEffect = rimDash)
        )

        // 3. Inner concentric ring
        drawOval(
            color = Color(0xFF1E2126),
            topLeft = Offset(cx - 22f * sx, cy - 12.2f * sy),
            size = Size(44f * sx, 24.4f * sy),
            style = Stroke(width = 1f * s)
        )

        // 4. 4 Cardinal ticks (North in dynamic Accent)
        drawLine(accent, Offset(38f * sx, 12.5f * sy), Offset(38f * sx, 15.5f * sy), strokeWidth = 1.3f * s, cap = StrokeCap.Round)
        drawLine(BrushedSteel, Offset(38f * sx, 42.5f * sy), Offset(38f * sx, 45.5f * sy), strokeWidth = 1.0f * s, cap = StrokeCap.Round)
        drawLine(BrushedSteel, Offset(9f * sx, 29f * sy), Offset(13.5f * sx, 29f * sy), strokeWidth = 1.0f * s, cap = StrokeCap.Round)
        drawLine(BrushedSteel, Offset(62.5f * sx, 29f * sy), Offset(67f * sx, 29f * sy), strokeWidth = 1.0f * s, cap = StrokeCap.Round)

        // Exact 3D math ported 1:1 from v092 drawIsoCompass()
        val rad = Math.toRadians(bearingDeg.toDouble())
        val c = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        val tilt = 0.56f
        val liftZ = 4.6f
        val thick = 3.6f
        val apexZ = liftZ + thick + 3.0f

        fun rot(x: Float, y: Float, z: Float): Triple<Float, Float, Float> =
            Triple(x * c - y * sn, x * sn + y * c, z)

        fun proj(p: Triple<Float, Float, Float>): Offset =
            Offset((38f + p.first) * sx, (29f + p.second * tilt - p.third) * sy)

        val lX = -0.45f
        val lY = -0.35f
        val lZ = 0.82f

        fun shadeGray(dot: Float, lo: Float, hi: Float): Color {
            val t = ((dot + 0.35f) / 1.35f).coerceIn(0f, 1f)
            val v = (lo + t * (hi - lo)).roundToInt().coerceIn(0, 255)
            return Color(v, (v + 2).coerceAtMost(255), (v + 4).coerceAtMost(255))
        }

        fun triNormal(
            a: Triple<Float, Float, Float>,
            b: Triple<Float, Float, Float>,
            d: Triple<Float, Float, Float>
        ): Triple<Float, Float, Float> {
            val ux = b.first - a.first; val uy = b.second - a.second; val uz = b.third - a.third
            val vx = d.first - a.first; val vy = d.second - a.second; val vz = d.third - a.third
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            if (nz < 0f) { nx = -nx; ny = -ny; nz = -nz }
            val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
            return Triple(nx / len, ny / len, nz / len)
        }

        // Counter-clockwise perimeter in XY (y = -18.5 is nose pointing North at 0°)
        val pts2D = listOf(
            0f to -18.5f,
            -12f to 13f,
            0f to 6.8f,
            12f to 13f
        )
        val apexW = rot(0f, -1.5f, apexZ)
        val baseW = pts2D.map { (x, y) -> rot(x, y, liftZ) }
        val topW = pts2D.map { (x, y) -> rot(x, y, liftZ + thick) }
        val baseS = baseW.map(::proj)
        val topS = topW.map(::proj)
        val apexS = proj(apexW)

        // 5. Dial-clipped grounded shadow
        val dialClip = Path().apply {
            addOval(Rect(cx - 30f * sx, cy - 16.8f * sy, cx + 30f * sx, cy + 16.8f * sy))
        }
        clipPath(dialClip) {
            val shPath = Path().apply {
                pts2D.forEachIndexed { idx, (x, y) ->
                    val p = proj(rot(x, y, 0f))
                    val px = p.x + 1.2f * sx
                    val py = p.y + 2.2f * sy
                    if (idx == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(shPath, Color.Black.copy(alpha = 0.58f))
        }

        // 6. Front-facing vertical machined graphite side walls ONLY (exact backface culling ny > 0.02)
        data class DrawWall(val depthY: Float, val path: Path, val color: Color)
        val walls = mutableListOf<DrawWall>()
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val dx = baseW[j].first - baseW[i].first
            val dy = baseW[j].second - baseW[i].second
            val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.0001f)
            val nx = -dy / len
            val ny = dx / len
            if (ny > 0.02f) {
                val dot = nx * lX + ny * lY
                val col = shadeGray(dot, 36f, 98f)
                val p = Path().apply {
                    moveTo(baseS[i].x, baseS[i].y)
                    lineTo(baseS[j].x, baseS[j].y)
                    lineTo(topS[j].x, topS[j].y)
                    lineTo(topS[i].x, topS[i].y)
                    close()
                }
                walls += DrawWall((baseW[i].second + baseW[j].second) * 0.5f, p, col)
            }
        }
        walls.sortBy { it.depthY }
        for (w in walls) {
            drawPath(w.path, w.color)
            drawPath(w.path, w.color, style = Stroke(width = 0.35f * s))
        }

        // 7. Four strictly planar brushed platinum-silver top triangles meeting at apex A
        val isLow = quality == GpsQuality.LOW
        val lo = if (isLow) 105f else 122f
        val hi = if (isLow) 220f else 244f
        data class DrawTri(val depthY: Float, val path: Path, val color: Color)
        val triSpecs = listOf(
            Triple(topW[0], topW[1], apexW) to Triple(topS[0], topS[1], apexS),
            Triple(topW[0], apexW, topW[3]) to Triple(topS[0], apexS, topS[3]),
            Triple(topW[1], topW[2], apexW) to Triple(topS[1], topS[2], apexS),
            Triple(topW[2], topW[3], apexW) to Triple(topS[2], topS[3], apexS)
        )
        val topTris = triSpecs.map { (wTri, sTri) ->
            val n = triNormal(wTri.first, wTri.second, wTri.third)
            val dot = n.first * lX + n.second * lY + n.third * lZ
            val col = shadeGray(dot, lo, hi)
            val path = Path().apply {
                moveTo(sTri.first.x, sTri.first.y)
                lineTo(sTri.second.x, sTri.second.y)
                lineTo(sTri.third.x, sTri.third.y)
                close()
            }
            DrawTri((wTri.first.second + wTri.second.second + wTri.third.second) / 3f, path, col)
        }.sortedBy { it.depthY }

        for (tri in topTris) {
            drawPath(tri.path, tri.color)
            drawPath(tri.path, tri.color, style = Stroke(width = 0.3f * s))
        }

        // 8. Coplanar Satin Champagne nose cap (20% outer edges, 26% center spine)
        fun lerp3(p0: Triple<Float, Float, Float>, q0: Triple<Float, Float, Float>, t: Float) =
            Triple(
                p0.first + (q0.first - p0.first) * t,
                p0.second + (q0.second - p0.second) * t,
                p0.third + (q0.third - p0.third) * t
            )
        val nTip = topS[0]
        val nL = proj(lerp3(topW[0], topW[1], 0.20f))
        val nA = proj(lerp3(topW[0], apexW, 0.26f))
        val nR = proj(lerp3(topW[0], topW[3], 0.20f))

        val leftNose = Path().apply { moveTo(nTip.x, nTip.y); lineTo(nA.x, nA.y); lineTo(nL.x, nL.y); close() }
        val rightNose = Path().apply { moveTo(nTip.x, nTip.y); lineTo(nR.x, nR.y); lineTo(nA.x, nA.y); close() }
        drawPath(leftNose, accent.copy(alpha = 0.94f))
        drawPath(rightNose, accentDeep.copy(alpha = 0.94f))
    }
}

/** 3-bar dynamic accent GPS precision indicator matching v092 (5dp, 7.5dp, 10dp). */
@Composable
internal fun GpsBars(quality: GpsQuality, modifier: Modifier = Modifier) {
    val accent = LocalAppearance.current.accent
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val heights = listOf(5.dp, 7.5.dp, 10.dp)
        heights.forEachIndexed { i, h ->
            Box(
                Modifier
                    .width(2.5.dp)
                    .height(h)
                    .background(
                        if (i < quality.bars) accent else Color(0xFF2C3036),
                        RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

// --- Shared Sculpted 2025 GV70 Top-Down Silhouette Drawing Helper ---
internal fun DrawScope.drawGv70TopDownSilhouette(
    bodyColor: Color = Color(0xFF3A4049),
    windshieldColor: Color = Color(0xFF2F353D),
    creaseColor: Color = Color(0xFF23272E)
) {
    val sx = size.width / 260f
    val sy = size.height / 282f
    val bodyStroke = Stroke(width = 1.55.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val mirrorStroke = Stroke(width = 1.45.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val glassStroke = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val creaseStroke = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round)

    val leftMirror = Path().apply {
        moveTo(58f * sx, 84f * sy)
        cubicTo(47f * sx, 84f * sy, 38f * sx, 89f * sy, 36f * sx, 95f * sy)
        cubicTo(35f * sx, 98f * sy, 39f * sx, 100f * sy, 46f * sx, 98f * sy)
        lineTo(58f * sx, 94f * sy)
    }
    val rightMirror = Path().apply {
        moveTo(202f * sx, 84f * sy)
        cubicTo(213f * sx, 84f * sy, 222f * sx, 89f * sy, 224f * sx, 95f * sy)
        cubicTo(225f * sx, 98f * sy, 221f * sx, 100f * sy, 214f * sx, 98f * sy)
        lineTo(202f * sx, 94f * sy)
    }
    drawPath(leftMirror, bodyColor, style = mirrorStroke)
    drawPath(rightMirror, bodyColor, style = mirrorStroke)

    val body = Path().apply {
        moveTo(130f * sx, 8f * sy)
        cubicTo(152f * sx, 8f * sy, 174f * sx, 13f * sy, 188f * sx, 23f * sy)
        cubicTo(199f * sx, 31f * sy, 204f * sx, 45f * sy, 205f * sx, 64f * sy)
        cubicTo(206f * sx, 76f * sy, 204f * sx, 88f * sy, 202f * sx, 102f * sy)
        cubicTo(200f * sx, 120f * sy, 200f * sx, 146f * sy, 202f * sx, 168f * sy)
        cubicTo(204f * sx, 186f * sy, 207f * sx, 204f * sy, 205f * sx, 224f * sy)
        cubicTo(203f * sx, 245f * sy, 196f * sx, 260f * sy, 180f * sx, 267f * sy)
        cubicTo(164f * sx, 273f * sy, 148f * sx, 275f * sy, 130f * sx, 275f * sy)
        cubicTo(112f * sx, 275f * sy, 96f * sx, 273f * sy, 80f * sx, 267f * sy)
        cubicTo(64f * sx, 260f * sy, 57f * sx, 245f * sy, 55f * sx, 224f * sy)
        cubicTo(53f * sx, 204f * sy, 56f * sx, 186f * sy, 58f * sx, 168f * sy)
        cubicTo(60f * sx, 146f * sy, 60f * sx, 120f * sy, 58f * sx, 102f * sy)
        cubicTo(56f * sx, 88f * sy, 54f * sx, 76f * sy, 55f * sx, 64f * sy)
        cubicTo(56f * sx, 45f * sy, 61f * sx, 31f * sy, 72f * sx, 23f * sy)
        cubicTo(86f * sx, 13f * sy, 108f * sx, 8f * sy, 130f * sx, 8f * sy)
        close()
    }
    drawPath(body, bodyColor, style = bodyStroke)

    val leftHood = Path().apply {
        moveTo(108f * sx, 16f * sy)
        cubicTo(100f * sx, 32f * sy, 92f * sx, 52f * sy, 86f * sx, 72f * sy)
    }
    val rightHood = Path().apply {
        moveTo(152f * sx, 16f * sy)
        cubicTo(160f * sx, 32f * sy, 168f * sx, 52f * sy, 174f * sx, 72f * sy)
    }
    drawPath(leftHood, creaseColor, style = creaseStroke)
    drawPath(rightHood, creaseColor, style = creaseStroke)

    val windshield = Path().apply {
        moveTo(74f * sx, 84f * sy)
        quadraticTo(130f * sx, 70f * sy, 186f * sx, 84f * sy)
    }
    drawPath(windshield, windshieldColor, style = glassStroke)

    val greenhouse = Path().apply {
        moveTo(74f * sx, 84f * sy)
        cubicTo(68f * sx, 118f * sy, 68f * sx, 178f * sy, 76f * sx, 226f * sy)
        quadraticTo(130f * sx, 242f * sy, 184f * sx, 226f * sy)
        cubicTo(192f * sx, 178f * sy, 192f * sx, 118f * sy, 186f * sx, 84f * sy)
    }
    drawPath(greenhouse, creaseColor, style = creaseStroke)

    val spoiler = Path().apply {
        moveTo(84f * sx, 252f * sy)
        quadraticTo(130f * sx, 259f * sy, 176f * sx, 252f * sy)
    }
    drawPath(spoiler, Color(0xFF2A2F36), style = creaseStroke)
}

// --- ISO 7000 Automotive Vector Glyphs (24x24 grid, flat matte) ---

@Composable
internal fun LockGlyph(locked: Boolean, color: Color, size: Dp = 19.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.8f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        drawRoundRect(
            color = color,
            topLeft = Offset(5f * s, 11f * s),
            size = Size(14f * s, 9.5f * s),
            cornerRadius = CornerRadius(1.8f * s, 1.8f * s),
            style = stroke
        )
        val path = Path().apply {
            moveTo(8.5f * s, 11f * s)
            lineTo(8.5f * s, 7.5f * s)
            cubicTo(8.5f * s, 3.2f * s, 15.5f * s, 3.2f * s, 15.5f * s, 7.5f * s)
            if (locked) lineTo(15.5f * s, 11f * s)
        }
        drawPath(path, color, style = stroke)
        drawCircle(color, radius = 1.2f * s, center = Offset(12f * s, 15.8f * s))
    }
}

@Composable
internal fun FanGlyph(color: Color, size: Dp = 19.dp, spinning: Boolean = false) {
    val shouldSpin = spinning && LocalAppearance.current.motionMode == MotionMode.SMOOTH
    val rotation = if (shouldSpin) {
        val transition = rememberInfiniteTransition(label = "fanSpin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "fanAngle"
        )
        angle
    } else 0f

    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.75f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({ rotate(degrees = rotation, pivot = Offset(12f * s, 12f * s)) }) {
            drawCircle(color, radius = 2.1f * s, center = Offset(12f * s, 12f * s), style = stroke)
            for (angle in listOf(0f, 90f, 180f, 270f)) {
                withTransform({ rotate(degrees = angle, pivot = Offset(12f * s, 12f * s)) }) {
                    val blade = Path().apply {
                        moveTo(12f * s, 9.9f * s)
                        cubicTo(11.4f * s, 6.6f * s, 13.6f * s, 3.2f * s, 16.5f * s, 4.2f * s)
                        cubicTo(18.5f * s, 4.9f * s, 17.5f * s, 8.6f * s, 13.9f * s, 10.6f * s)
                    }
                    drawPath(blade, color, style = stroke)
                }
            }
        }
    }
}

@Composable
internal fun FrontDefrostGlyph(color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.65f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val glass = Path().apply {
            moveTo(3.2f * s, 15.5f * s)
            lineTo(6.8f * s, 6.4f * s)
            quadraticTo(12f * s, 4.6f * s, 17.2f * s, 6.4f * s)
            lineTo(20.8f * s, 15.5f * s)
            quadraticTo(12f * s, 13.3f * s, 3.2f * s, 15.5f * s)
            close()
        }
        drawPath(glass, color, style = stroke)
        for (x in listOf(8.5f, 12f, 15.5f)) {
            val wave = Path().apply {
                moveTo(x * s, 20.2f * s)
                cubicTo((x - 0.7f) * s, 17.6f * s, (x + 0.8f) * s, 15.2f * s, x * s, 12.2f * s)
                cubicTo((x - 0.3f) * s, 11.1f * s, x * s, 10.2f * s, (x + 0.3f) * s, 9.2f * s)
            }
            drawPath(wave, color, style = stroke)
            val head = Path().apply {
                moveTo((x - 1.0f) * s, 10.6f * s)
                lineTo((x + 0.3f) * s, 9.0f * s)
                lineTo((x + 1.4f) * s, 10.7f * s)
            }
            drawPath(head, color, style = stroke)
        }
    }
}

@Composable
internal fun RearDefrostGlyph(color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.65f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(3.5f * s, 6.8f * s),
            size = Size(17f * s, 9.4f * s),
            cornerRadius = CornerRadius(1.6f * s, 1.6f * s),
            style = stroke
        )
        for (x in listOf(8.5f, 12f, 15.5f)) {
            val wave = Path().apply {
                moveTo(x * s, 20.2f * s)
                cubicTo((x - 0.7f) * s, 17.6f * s, (x + 0.8f) * s, 15.2f * s, x * s, 12.2f * s)
                cubicTo((x - 0.3f) * s, 11.1f * s, x * s, 10.2f * s, (x + 0.3f) * s, 9.2f * s)
            }
            drawPath(wave, color, style = stroke)
            val head = Path().apply {
                moveTo((x - 1.0f) * s, 10.6f * s)
                lineTo((x + 0.3f) * s, 9.0f * s)
                lineTo((x + 1.4f) * s, 10.7f * s)
            }
            drawPath(head, color, style = stroke)
        }
    }
}

@Composable
internal fun SteeringWheelHeatGlyph(color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.65f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(color, radius = 7.0f * s, center = Offset(10.2f * s, 13.2f * s), style = stroke)
        drawCircle(color, radius = 1.7f * s, center = Offset(10.2f * s, 13.2f * s), style = stroke)
        drawLine(color, Offset(3.6f * s, 12.2f * s), Offset(8.5f * s, 12.2f * s), strokeWidth = 1.65f * s, cap = StrokeCap.Round)
        drawLine(color, Offset(11.9f * s, 12.2f * s), Offset(16.8f * s, 12.2f * s), strokeWidth = 1.65f * s, cap = StrokeCap.Round)
        drawLine(color, Offset(10.2f * s, 14.9f * s), Offset(10.2f * s, 20.0f * s), strokeWidth = 1.65f * s, cap = StrokeCap.Round)
        for (x in listOf(17.8f, 20.8f)) {
            val wave = Path().apply {
                moveTo(x * s, 9.4f * s)
                cubicTo((x - 0.7f) * s, 7.6f * s, (x + 0.7f) * s, 6.0f * s, x * s, 4.2f * s)
            }
            drawPath(wave, color, style = stroke)
        }
    }
}

@Composable
internal fun SteeringWheelCueGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.75f * s, cap = StrokeCap.Round)
        drawCircle(color, radius = 8f * s, center = Offset(12f * s, 12f * s), style = stroke)
        drawCircle(color, radius = 2f * s, center = Offset(12f * s, 12f * s), style = stroke)
        drawLine(color, Offset(4.2f * s, 10.8f * s), Offset(10f * s, 10.8f * s), strokeWidth = 1.75f * s, cap = StrokeCap.Round)
        drawLine(color, Offset(14f * s, 10.8f * s), Offset(19.8f * s, 10.8f * s), strokeWidth = 1.75f * s, cap = StrokeCap.Round)
        drawLine(color, Offset(12f * s, 14f * s), Offset(12f * s, 19.8f * s), strokeWidth = 1.75f * s, cap = StrokeCap.Round)
    }
}

@Composable
internal fun SeatGlyph(color: Color, mirror: Boolean, heated: Boolean, size: Dp = 24.dp) {
    val accent = LocalAppearance.current.accent
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.7f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val waveColor = if (heated) accent else color.copy(alpha = 0.45f)
        withTransform({
            if (mirror) scale(scaleX = -1f, scaleY = 1f, pivot = Offset(12f * s, 12f * s))
        }) {
            val seatPath = Path().apply {
                moveTo(7.2f * s, 5.2f * s)
                lineTo(9.5f * s, 16f * s)
                lineTo(17.5f * s, 16f * s)
            }
            val basePath = Path().apply {
                moveTo(9.5f * s, 16f * s)
                lineTo(8.0f * s, 19.2f * s)
                lineTo(18.2f * s, 19.2f * s)
            }
            drawPath(seatPath, color, style = stroke)
            drawPath(basePath, color, style = stroke)
            for (x in listOf(13.6f, 16.8f)) {
                val wave = Path().apply {
                    moveTo(x * s, 12.4f * s)
                    cubicTo((x - 0.6f) * s, 10.8f * s, (x + 0.6f) * s, 9.4f * s, x * s, 7.8f * s)
                }
                drawPath(wave, waveColor, style = stroke)
            }
        }
    }
}

@Composable
internal fun BoltGlyph(color: Color, size: Dp = 14.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val p = Path().apply {
            moveTo(13.5f * s, 2.5f * s)
            lineTo(5.5f * s, 13.5f * s)
            lineTo(11.5f * s, 13.5f * s)
            lineTo(10.5f * s, 21.5f * s)
            lineTo(18.5f * s, 10.5f * s)
            lineTo(12.5f * s, 10.5f * s)
            close()
        }
        drawPath(p, color)
    }
}

@Composable
internal fun PlugGlyph(color: Color, size: Dp = 17.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.85f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(color, Offset(9f * s, 3f * s), Offset(9f * s, 8f * s), strokeWidth = 1.85f * s, cap = StrokeCap.Round)
        drawLine(color, Offset(15f * s, 3f * s), Offset(15f * s, 8f * s), strokeWidth = 1.85f * s, cap = StrokeCap.Round)
        val body = Path().apply {
            moveTo(6.5f * s, 8f * s)
            lineTo(17.5f * s, 8f * s)
            lineTo(17.5f * s, 12f * s)
            cubicTo(17.5f * s, 15.2f * s, 15.0f * s, 17.5f * s, 12f * s, 17.5f * s)
            cubicTo(9.0f * s, 17.5f * s, 6.5f * s, 15.2f * s, 6.5f * s, 12f * s)
            close()
        }
        drawPath(body, color, style = stroke)
        drawLine(color, Offset(12f * s, 17.5f * s), Offset(12f * s, 21.5f * s), strokeWidth = 1.85f * s, cap = StrokeCap.Round)
    }
}

@Composable
internal fun PlusClockGlyph(color: Color, size: Dp = 13.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 2.0f * s, cap = StrokeCap.Round)
        drawCircle(color, radius = 8.5f * s, center = Offset(12f * s, 12f * s), style = stroke)
        drawLine(color, Offset(12f * s, 8.2f * s), Offset(12f * s, 15.8f * s), strokeWidth = 2.0f * s, cap = StrokeCap.Round)
        drawLine(color, Offset(8.2f * s, 12f * s), Offset(15.8f * s, 12f * s), strokeWidth = 2.0f * s, cap = StrokeCap.Round)
    }
}

@Composable
internal fun DownChevronGlyph(color: Color = Titanium, size: Dp = 14.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply { moveTo(6f * s, 9.5f * s); lineTo(12f * s, 15.5f * s); lineTo(18f * s, 9.5f * s) }
        drawPath(p, color, style = stroke)
    }
}

@Composable
internal fun ExternalLinkGlyph(color: Color, size: Dp = 13.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.9f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(color, Offset(7f * s, 17f * s), Offset(17f * s, 7f * s), strokeWidth = 1.9f * s, cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(9f * s, 7f * s)
            lineTo(17f * s, 7f * s)
            lineTo(17f * s, 15f * s)
        }
        drawPath(head, color, style = stroke)
    }
}

@Composable
internal fun SyncGlyph(color: Color, size: Dp = 18.dp, spinning: Boolean = false) {
    val shouldSpin = spinning && LocalAppearance.current.motionMode != MotionMode.OFF
    val rotation = if (shouldSpin) {
        val transition = rememberInfiniteTransition(label = "syncSpin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "syncAngle"
        )
        angle
    } else 0f

    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({ rotate(degrees = rotation, pivot = Offset(12f * s, 12f * s)) }) {
            drawArc(color, startAngle = -150f, sweepAngle = 140f, useCenter = false, topLeft = Offset(4f * s, 4f * s), size = Size(16f * s, 16f * s), style = stroke)
            drawArc(color, startAngle = 30f, sweepAngle = 140f, useCenter = false, topLeft = Offset(4f * s, 4f * s), size = Size(16f * s, 16f * s), style = stroke)
            val a1 = Path().apply { moveTo(5f * s, 3f * s); lineTo(5.5f * s, 7f * s); lineTo(9.5f * s, 6.5f * s) }
            val a2 = Path().apply { moveTo(19f * s, 21f * s); lineTo(18.5f * s, 17f * s); lineTo(14.5f * s, 17.5f * s) }
            drawPath(a1, color, style = stroke)
            drawPath(a2, color, style = stroke)
        }
    }
}

@Composable
internal fun GearGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.75f * s, cap = StrokeCap.Round)
        drawCircle(color, radius = 3.2f * s, center = Offset(12f * s, 12f * s), style = stroke)
        drawCircle(color, radius = 7.4f * s, center = Offset(12f * s, 12f * s), style = stroke)
        for (angle in 0 until 360 step 45) {
            withTransform({ rotate(degrees = angle.toFloat(), pivot = Offset(12f * s, 12f * s)) }) {
                drawLine(color, Offset(12f * s, 2.5f * s), Offset(12f * s, 4.6f * s), strokeWidth = 1.8f * s, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun PowerGlyph(color: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.9f * s, cap = StrokeCap.Round)
        drawLine(color, Offset(12f * s, 3.5f * s), Offset(12f * s, 11f * s), strokeWidth = 1.9f * s, cap = StrokeCap.Round)
        drawArc(color, startAngle = -52f, sweepAngle = 284f, useCenter = false, topLeft = Offset(4.5f * s, 4.5f * s), size = Size(15f * s, 15f * s), style = stroke)
    }
}

@Composable
internal fun ClockGlyph(color: Color, size: Dp = 15.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(color, radius = 8.5f * s, center = Offset(12f * s, 12f * s), style = stroke)
        val hands = Path().apply {
            moveTo(12f * s, 7.5f * s)
            lineTo(12f * s, 12f * s)
            lineTo(15.5f * s, 14f * s)
        }
        drawPath(hands, color, style = stroke)
    }
}

@Composable
internal fun PlayGlyph(color: Color, size: Dp = 11.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val p = Path().apply {
            moveTo(6f * s, 4f * s)
            lineTo(20f * s, 12f * s)
            lineTo(6f * s, 20f * s)
            close()
        }
        drawPath(p, color)
    }
}

@Composable
internal fun StopGlyph(color: Color, size: Dp = 11.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        drawRoundRect(color, Offset(5f * s, 5f * s), Size(14f * s, 14f * s), CornerRadius(2f * s, 2f * s))
    }
}

@Composable
internal fun PlusGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        drawLine(color, Offset(12f * s, 5f * s), Offset(12f * s, 19f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
        drawLine(color, Offset(5f * s, 12f * s), Offset(19f * s, 12f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
    }
}

@Composable
internal fun MinusGlyph(color: Color, size: Dp = 12.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        drawLine(color, Offset(5f * s, 12f * s), Offset(19f * s, 12f * s), strokeWidth = 2.1f * s, cap = StrokeCap.Round)
    }
}

@Composable
internal fun GripGlyph(color: Color, size: Dp = 13.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val r = 1.55f * s
        for (cy in listOf(6f, 12f, 18f)) {
            drawCircle(color, radius = r, center = Offset(9f * s, cy * s))
            drawCircle(color, radius = r, center = Offset(15f * s, cy * s))
        }
    }
}

@Composable
internal fun BookmarkGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(6f * s, 4f * s)
            lineTo(18f * s, 4f * s)
            lineTo(18f * s, 21f * s)
            lineTo(12f * s, 17f * s)
            lineTo(6f * s, 21f * s)
            close()
        }
        drawPath(p, color, style = stroke)
    }
}

@Composable
internal fun TrashGlyph(color: Color, size: Dp = 17.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(color, Offset(4f * s, 7f * s), Offset(20f * s, 7f * s), strokeWidth = 1.8f * s, cap = StrokeCap.Round)
        val lid = Path().apply { moveTo(9f * s, 7f * s); lineTo(9f * s, 4f * s); lineTo(15f * s, 4f * s); lineTo(15f * s, 7f * s) }
        val bin = Path().apply { moveTo(6.5f * s, 7f * s); lineTo(7.5f * s, 20f * s); lineTo(16.5f * s, 20f * s); lineTo(17.5f * s, 7f * s) }
        drawPath(lid, color, style = stroke)
        drawPath(bin, color, style = stroke)
    }
}

@Composable
internal fun BackGlyph(color: Color, size: Dp = 19.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply { moveTo(15f * s, 6f * s); lineTo(9f * s, 12f * s); lineTo(15f * s, 18f * s) }
        drawPath(p, color, style = stroke)
    }
}

@Composable
internal fun ChevronGlyph(color: Color = Titanium, size: Dp = 13.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply { moveTo(9f * s, 6f * s); lineTo(15f * s, 12f * s); lineTo(9f * s, 18f * s) }
        drawPath(p, color, style = stroke)
    }
}

@Composable
internal fun CheckGlyph(color: Color, size: Dp = 12.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val stroke = Stroke(width = 2.6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply { moveTo(4f * s, 12.5f * s); lineTo(9.5f * s, 18f * s); lineTo(20f * s, 6.5f * s) }
        drawPath(p, color, style = stroke)
    }
}

/** Tactile push-in animation + gentle haptic feedback for flat matte controls. */
internal fun Modifier.tactileClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = tween(durationMillis = 85),
        label = "tactileScale"
    )
    val haptic = LocalHapticFeedback.current
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
        )
}

private const val MATERIAL_FINGERPRINT_PATH =
    "M17.81,4.47c-0.08,0 -0.16,-0.02 -0.23,-0.06C15.66,3.42 14,3 12.01,3c-1.98,0 -3.86,0.47 -5.57,1.41 -0.24,0.13 -0.54,0.04 -0.68,-0.2 -0.13,-0.24 -0.04,-0.55 0.2,-0.68C7.82,2.52 9.86,2 12.01,2c2.13,0 3.99,0.47 6.03,1.52 0.25,0.13 0.34,0.43 0.21,0.67 -0.09,0.18 -0.26,0.28 -0.44,0.28z" +
        "M3.5,9.72c-0.1,0 -0.2,-0.03 -0.29,-0.09 -0.23,-0.16 -0.28,-0.47 -0.12,-0.7 0.99,-1.4 2.25,-2.5 3.75,-3.27C9.98,4.04 14,4.03 17.15,5.65c1.5,0.77 2.76,1.86 3.75,3.25 0.16,0.22 0.11,0.54 -0.12,0.7 -0.23,0.16 -0.54,0.11 -0.7,-0.12 -0.9,-1.26 -2.04,-2.25 -3.39,-2.94 -2.87,-1.47 -6.54,-1.47 -9.4,0.01 -1.36,0.7 -2.5,1.7 -3.4,2.96 -0.08,0.14 -0.23,0.21 -0.39,0.21z" +
        "M9.75,21.79c-0.13,0 -0.26,-0.05 -0.35,-0.15 -0.87,-0.87 -1.34,-1.43 -2.01,-2.64 -0.69,-1.23 -1.05,-2.73 -1.05,-4.34 0,-2.97 2.54,-5.39 5.66,-5.39s5.66,2.42 5.66,5.39c0,0.28 -0.22,0.5 -0.5,0.5s-0.5,-0.22 -0.5,-0.5c0,-2.42 -2.09,-4.39 -4.66,-4.39 -2.57,0 -4.66,1.97 -4.66,4.39 0,1.44 0.32,2.77 0.93,3.85 0.64,1.15 1.08,1.64 1.85,2.42 0.19,0.2 0.19,0.51 0,0.71 -0.11,0.1 -0.24,0.15 -0.37,0.15z" +
        "M16.92,19.94c-1.19,0 -2.24,-0.3 -3.1,-0.89 -1.49,-1.01 -2.38,-2.65 -2.38,-4.39 0,-0.28 0.22,-0.5 0.5,-0.5s0.5,0.22 0.5,0.5c0,1.41 0.72,2.74 1.94,3.56 0.71,0.48 1.54,0.71 2.54,0.71 0.24,0 0.64,-0.03 1.04,-0.1 0.27,-0.05 0.53,0.13 0.58,0.41 0.05,0.27 -0.13,0.53 -0.41,0.58 -0.57,0.11 -1.07,0.12 -1.21,0.12z" +
        "M14.91,22c-0.04,0 -0.09,-0.01 -0.13,-0.02 -1.59,-0.44 -2.63,-1.03 -3.72,-2.1 -1.4,-1.39 -2.17,-3.24 -2.17,-5.22 0,-1.62 1.38,-2.94 3.08,-2.94 1.7,0 3.08,1.32 3.08,2.94 0,1.07 0.93,1.94 2.08,1.94s2.08,-0.87 2.08,-1.94c0,-3.77 -3.25,-6.83 -7.25,-6.83 -2.84,0 -5.44,1.58 -6.61,4.03 -0.39,0.81 -0.59,1.76 -0.59,2.8 0,0.78 0.07,2.01 0.67,3.61 0.1,0.26 -0.03,0.55 -0.29,0.64 -0.26,0.1 -0.55,-0.04 -0.64,-0.29 -0.49,-1.31 -0.73,-2.61 -0.73,-3.96 0,-1.2 0.23,-2.29 0.68,-3.24 1.33,-2.79 4.28,-4.6 7.51,-4.6 4.55,0 8.25,3.51 8.25,7.83 0,1.62 -1.38,2.94 -3.08,2.94s-3.08,-1.32 -3.08,-2.94c0,-1.07 -0.93,-1.94 -2.08,-1.94s-2.08,0.87 -2.08,1.94c0,1.71 0.66,3.31 1.87,4.51 0.95,0.94 1.86,1.46 3.27,1.85 0.27,0.07 0.42,0.35 0.35,0.61 -0.05,0.23 -0.26,0.38 -0.47,0.38z"

@Composable
internal fun FingerprintGlyph(color: Color, size: Dp = 34.dp) {
    val basePath = remember { PathParser().parsePathString(MATERIAL_FINGERPRINT_PATH).toPath() }
    Canvas(Modifier.size(size)) {
        val scale = this.size.width / 24f
        withTransform({ scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero) }) {
            drawPath(path = basePath, color = color)
        }
    }
}
