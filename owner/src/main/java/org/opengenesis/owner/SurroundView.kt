package org.opengenesis.owner

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.opengenesis.core.Report
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.tan

/**
 * In-memory only Surround View Monitor snapshot. Never persisted to disk automatically;
 * only written to Pictures/OpenGenesis on explicit opt-in Save, and wiped on onStop / sign-out.
 */
internal data class SvmSnapshot(
    val original: ByteArray,
    val composite: ImageBitmap,
    val views: Map<String, ImageBitmap>,
    val dewarpedViews: Map<String, ImageBitmap>,
    val rawBitmaps: Map<String, Bitmap>,
    val dewarpedBitmaps: Map<String, Bitmap>,
    val capturedAtRaw: String,
    val imageSizes: List<Int>,
    val validAngleOfView: List<Float>,
    val byteLen: Int,
    val compositeWidth: Int,
    val compositeHeight: Int,
    val sourceLabel: String,
    val isCached: Boolean = false
)

internal data class SvmUiState(
    val snapshot: SvmSnapshot? = null,
    val busyLabel: String? = null,
    val lastStatus: String = "360° exterior cameras",
    val diagnostic: DiagnosticMessage? = null
)

internal sealed interface SvmParseOutcome {
    data class Ready(val snapshot: SvmSnapshot) : SvmParseOutcome
    data class Timestamp(val raw: String) : SvmParseOutcome
    data class Empty(val message: String) : SvmParseOutcome
    data class Rejected(val diagnostic: DiagnosticMessage) : SvmParseOutcome
    data class Halted(val reason: String) : SvmParseOutcome
    data class Unavailable(val message: String) : SvmParseOutcome
}

private fun cameraFovDeg(fovs: List<Float>, order: Int): Float? {
    if (order !in 0..3 || fovs.size < 28) return null
    val fov = fovs[order * 7 + 1]
    return if (fov > 0f && fov <= 180f) fov else null
}

/**
 * Fast on-device equidistant fisheye -> rectilinear dewarp via Android's Skia drawBitmapMesh.
 * Mirrors the calibrated projection from validAngleofView (output FOV = clamp(fov * 0.78, 50..85)).
 */
private fun dewarpFisheyeBitmap(src: Bitmap, fisheyeFovDeg: Float): Bitmap {
    val w = src.width
    val h = src.height
    if (w <= 0 || h <= 0 || fisheyeFovDeg <= 0f || fisheyeFovDeg > 180f) return src
    val outFovDeg = (fisheyeFovDeg * 0.78f).coerceIn(50f, 85f)
    val fisheyeHalfRad = Math.toRadians(fisheyeFovDeg.toDouble()) / 2.0
    val outHalfRad = Math.toRadians(outFovDeg.toDouble()) / 2.0

    val fFish = (min(w, h) / 2.0) / fisheyeHalfRad
    val fRect = (w / 2.0) / tan(outHalfRad)
    val maxTheta = min(fisheyeHalfRad, 1.46) // keep tan(theta) well-behaved near extreme corners

    val meshW = (w / 8).coerceIn(32, 256)
    val meshH = (h / 8).coerceIn(24, 256)
    val verts = FloatArray((meshW + 1) * (meshH + 1) * 2)
    val cx = w / 2.0
    val cy = h / 2.0

    var idx = 0
    for (row in 0..meshH) {
        val sy = (row.toDouble() / meshH) * h
        val dy = sy - cy
        for (col in 0..meshW) {
            val sx = (col.toDouble() / meshW) * w
            val dx = sx - cx
            val rFish = hypot(dx, dy)
            val destX: Double
            val destY: Double
            if (rFish < 1e-4) {
                destX = cx
                destY = cy
            } else {
                val theta = (rFish / fFish).coerceAtMost(maxTheta)
                val rRect = fRect * tan(theta)
                val scale = rRect / rFish
                destX = cx + dx * scale
                destY = cy + dy * scale
            }
            verts[idx++] = destX.toFloat()
            verts[idx++] = destY.toFloat()
        }
    }

    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(out)
    canvas.drawColor(0xFF090B0E.toInt())
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
    canvas.drawBitmapMesh(src, meshW, meshH, verts, 0, null, 0, paint)
    return out
}

private fun decodeNativeCapture(bytes: ByteArray): Bitmap? {
    if (bytes.isEmpty()) return null
    if (Build.VERSION.SDK_INT >= 28) {
        val source = android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))
        return try {
            android.graphics.ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setOnPartialImageListener { false }
            }
        } catch (_: android.graphics.ImageDecoder.DecodeException) {
            null
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    options.inScaled = false
    options.inSampleSize = 1
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

internal suspend fun parseSvmDetailsJson(
    rawJson: String, sourceLabel: String, decodeIf: (String) -> Boolean = { true }
): SvmParseOutcome =
    withContext(Dispatchers.Default) {
        try {
            val obj = JSONObject(rawJson)
            when (obj.optString("status", "UNAVAILABLE")) {
                "OK" -> {
                    val b64 = obj.optString("imageBase64", "")
                    if (b64.isBlank()) return@withContext SvmParseOutcome.Empty("The service returned no image bytes.")
                    // Baseline and unchanged polls need no full-size bitmaps.
                    val stamp = obj.optString("capturedAt", "")
                    if (!decodeIf(stamp)) return@withContext SvmParseOutcome.Timestamp(stamp)
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    val bmp = decodeNativeCapture(bytes)
                        ?: return@withContext SvmParseOutcome.Unavailable("Invalid or incomplete camera image.")
                    val sizesArr = obj.optJSONArray("imageSizes")
                    val sizes = if (sizesArr != null) {
                        List(sizesArr.length()) { sizesArr.optInt(it, 0) }
                    } else emptyList()
                    val fovArr = obj.optJSONArray("validAngleOfView")
                    val fovs = if (fovArr != null) {
                        List(fovArr.length()) { fovArr.optDouble(it, 0.0).toFloat() }
                    } else emptyList()

                    val views = linkedMapOf<String, ImageBitmap>()
                    val dewarpedViews = linkedMapOf<String, ImageBitmap>()
                    val rawBitmaps = linkedMapOf<String, Bitmap>()
                    val dewarpedBitmaps = linkedMapOf<String, Bitmap>()
                    val fallbackFovs = listOf(76f, 78f, 87f, 81f)

                    if (sizes.size >= 5) {
                        val segH = sizes[1].coerceAtMost(bmp.height)
                        val camW = sizes[2]
                        val topW = sizes[4]
                        if (segH > 0 && camW > 0 && camW <= bmp.width / 4) {
                            val names = listOf("front", "rear", "left", "right")
                            names.forEachIndexed { idx, key ->
                                val x = idx * camW
                                if (x + camW <= bmp.width) {
                                    val slice = Bitmap.createBitmap(bmp, x, 0, camW, segH)
                                    rawBitmaps[key] = slice
                                    views[key] = slice.asImageBitmap()
                                    val fov = cameraFovDeg(fovs, idx) ?: fallbackFovs[idx]
                                    val flat = dewarpFisheyeBitmap(slice, fov)
                                    dewarpedBitmaps[key] = flat
                                    dewarpedViews[key] = flat.asImageBitmap()
                                }
                            }
                            val topX = camW * 4
                            if (topW > 0 && topW <= bmp.width - topX) {
                                val topSlice = Bitmap.createBitmap(bmp, topX, 0, topW, segH)
                                rawBitmaps["top"] = topSlice
                                views["top"] = topSlice.asImageBitmap()
                            }
                        }
                    }

                    SvmParseOutcome.Ready(
                        SvmSnapshot(
                            original = bytes,
                            composite = bmp.asImageBitmap(),
                            views = views,
                            dewarpedViews = dewarpedViews,
                            rawBitmaps = rawBitmaps,
                            dewarpedBitmaps = dewarpedBitmaps,
                            capturedAtRaw = stamp,
                            imageSizes = sizes,
                            validAngleOfView = fovs,
                            byteLen = bytes.size,
                            compositeWidth = bmp.width,
                            compositeHeight = bmp.height,
                            sourceLabel = sourceLabel,
                            isCached = sourceLabel.contains("Cached", ignoreCase = true)
                        )
                    )
                }
                "EMPTY" -> SvmParseOutcome.Empty(obj.optString("message", "No cached Surround View image available."))
                "REJECTED", "PENDING_PREVIOUS" -> {
                    val http = obj.optInt("http", 0)
                    val code = obj.optString("code", "ERR")
                    val sub = obj.optString("subCode", "")
                    val msg = obj.optString("message", "Rejected")
                    val plain = obj.optString("plain", "The service rejected this Surround View request.")
                    val header = buildString {
                        append("SVM · HTTP $http · Code $code")
                        if (sub.isNotBlank()) append(" ($sub)")
                    }
                    SvmParseOutcome.Rejected(DiagnosticMessage(header, msg, plain, isError = true, checkSupport = reviewRemoteSupport(http, code, sub)))
                }
                "HALTED", "EXPIRED" -> SvmParseOutcome.Halted(obj.optString("message", "Session stopped."))
                else -> SvmParseOutcome.Unavailable(obj.optString("message", "Surround View unavailable."))
            }
        } catch (_: OutOfMemoryError) {
            SvmParseOutcome.Unavailable("Not enough memory to open this capture at full resolution.")
        } catch (_: Exception) {
            SvmParseOutcome.Unavailable("Could not parse Surround View response.")
        }
    }

internal fun originalImageFormat(bytes: ByteArray): Pair<String, String>? = when {
    bytes.size >= 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() &&
        bytes[2] == 0xff.toByte() -> "jpg" to "image/jpeg"
    bytes.size >= 8 && bytes[0] == 0x89.toByte() && String(bytes, 1, 3, Charsets.US_ASCII) == "PNG" -> "png" to "image/png"
    bytes.size >= 12 && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp" to "image/webp"
    else -> null
}

private suspend fun saveSvmBitmapToPhotos(
    context: Context,
    snap: SvmSnapshot,
    angle: String,
    dewarp: Boolean
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val bitmapToSave: Bitmap? = when (angle) {
            "full" -> null
            "grid" -> {
                val map = if (dewarp && snap.dewarpedBitmaps.isNotEmpty()) snap.dewarpedBitmaps else snap.rawBitmaps
                val f = map["front"]
                val r = map["rear"]
                val l = map["left"]
                val ri = map["right"]
                if (f != null && r != null && l != null && ri != null) {
                    val cellW = f.width
                    val cellH = f.height
                    val gap = 4
                    val grid = Bitmap.createBitmap(cellW * 2 + gap, cellH * 2 + gap, Bitmap.Config.ARGB_8888)
                    val c = AndroidCanvas(grid)
                    c.drawColor(0xFF08090C.toInt())
                    c.drawBitmap(f, 0f, 0f, null)
                    c.drawBitmap(r, (cellW + gap).toFloat(), 0f, null)
                    c.drawBitmap(l, 0f, (cellH + gap).toFloat(), null)
                    c.drawBitmap(ri, (cellW + gap).toFloat(), (cellH + gap).toFloat(), null)
                    grid
                } else return@runCatching false
            }
            "top" -> snap.rawBitmaps["top"] ?: return@runCatching false
            else -> (if (dewarp) snap.dewarpedBitmaps[angle] else snap.rawBitmaps[angle])
                ?: return@runCatching false
        }

        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneId.systemDefault())
            .format(Instant.now())
        val modeSuffix = if (angle == "top" || angle == "full") "" else if (dewarp) "_straight" else "_wide"
        val format = if (bitmapToSave == null) originalImageFormat(snap.original) ?: return@runCatching false
            else "png" to "image/png"
        val fileName = "OpenGenesis_360_${angle}${modeSuffix}_$stamp.${format.first}"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, format.second)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/OpenGenesis")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
        try {
            resolver.openOutputStream(uri)?.use { out ->
                if (bitmapToSave == null) out.write(snap.original)
                else if (!bitmapToSave.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("PNG export failed")
                }
            } ?: throw IllegalStateException("Output stream unavailable")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                check(resolver.update(uri, values, null, null) == 1)
            }
            true
        } catch (err: Throwable) {
            resolver.delete(uri, null, null)
            throw err
        }
    }.getOrDefault(false)
}

internal fun cameraTimestamp(raw: String): Instant? = runCatching {
    if (raw.length == 14 && raw.all(Char::isDigit)) {
        java.time.LocalDateTime.parse(raw, DateTimeFormatter.ofPattern("uuuuMMddHHmmss")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT)).toInstant(java.time.ZoneOffset.UTC)
    } else Instant.parse(raw)
}.getOrNull()

internal fun isNewCapture(previous: String?, candidate: String, requestedAt: Instant): Boolean {
    val capturedAt = cameraTimestamp(candidate) ?: return false
    // null denotes a successfully read empty camera roll. A malformed baseline proves nothing.
    val requestSecond = requestedAt.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
    if (previous == null) return capturedAt >= requestSecond
    return capturedAt > (cameraTimestamp(previous) ?: return false) && capturedAt >= requestSecond.minusSeconds(5)
}

private fun formatSvmTimestampCompact(raw: String): String {
    if (raw.isBlank()) return "Captured"
    if (raw.length >= 14 && raw.take(14).all { it.isDigit() }) {
        val m = raw.substring(4, 6)
        val d = raw.substring(6, 8)
        val hh = raw.substring(8, 10)
        val mm = raw.substring(10, 12)
        return "$m/$d $hh:$mm UTC"
    }
    return raw
}

private fun formatCameraFovs(fovs: List<Float>): String {
    if (fovs.size < 28) return "Default calibration"
    val labels = listOf("F", "R", "L", "Ri")
    return labels.mapIndexed { idx, lbl ->
        val h = fovs[idx * 7 + 1]
        "$lbl ${h.toInt()}°"
    }.joinToString(" · ")
}

private val SVM_ANGLE_ITEMS = listOf(
    "top" to "360°",
    "front" to "Front",
    "rear" to "Rear",
    "left" to "Left",
    "right" to "Right",
    "grid" to "Grid",
    "full" to "Full"
)

@Composable
internal fun SurroundViewScreen(
    carName: String,
    report: Report,
    svm: SvmUiState,
    onBack: () -> Unit,
    onReadCached: () -> Unit,
    onTriggerCapture: () -> Unit,
    onCancel: () -> Unit,
    onClearSnapshot: () -> Unit,
    onClearDiagnostic: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val isRunning = svm.busyLabel != null
    val canTrigger = !isRunning
    val snap = svm.snapshot

    var angle by remember(snap) { mutableStateOf(when {
        snap?.views?.containsKey("top") == true -> "top"
        snap?.views?.containsKey("front") == true -> "front"
        else -> "full"
    }) }
    var dewarp by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var infoOpen by remember { mutableStateOf(false) }
    var saveToast by remember(snap) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(snap) {
        if (snap != null) {
            zoomed = false
        }
    }

    val headerSubtitle = when {
        svm.busyLabel != null -> svm.busyLabel
        snap != null -> "${formatSvmTimestampCompact(snap.capturedAtRaw)} · ${if (snap.isCached) "Cached" else "Live"}"
        else -> carName
    }

    val anyDoorOpen = report.doorsOpen.any { it == true }
    val anyWindowOpen = report.windowsOpen.any { it == true }
    val enclosureStatus = when {
        report.trunkOpen == true -> "Tailgate open · In-memory only" to true
        anyDoorOpen -> "Door open · In-memory only" to true
        anyWindowOpen -> "Window open · In-memory only" to true
        else -> "All doors & tailgate closed · In-memory only" to false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Minimal Luxury Header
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

            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Surround View", color = Platinum, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    headerSubtitle,
                    color = if (isRunning) accent else Titanium,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(TrackRadius)
                    .clickable { infoOpen = !infoOpen },
                contentAlignment = Alignment.Center
            ) { InfoCircleGlyph(color = if (infoOpen) accent else Titanium, size = 18.dp) }
        }

        // Collapsible API Calibration & Privacy Drawer
        if (infoOpen) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SvmInfoRow(
                    "Composite",
                    if (snap != null) "${snap.compositeWidth} × ${snap.compositeHeight} · ${snap.views.size} views" else "Ready on demand"
                )
                SvmInfoRow(
                    "Lens FOV",
                    if (snap != null) formatCameraFovs(snap.validAngleOfView) else "Calibrated from vehicle"
                )
                SvmInfoRow(
                    "Dewarp",
                    if (dewarp) "Straight · Rectilinear" else "Wide · Native Fisheye",
                    accentValue = true
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Privacy", color = Titanium, fontSize = 11.sp)
                    if (snap != null) {
                        Text(
                            "Clear from memory",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(TrackRadius)
                                .clickable {
                                    onClearSnapshot()
                                    infoOpen = false
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    } else {
                        Text("RAM-only until saved", color = Silver, fontSize = 11.sp)
                    }
                }
            }
        }

        // Diagnostic Rejection / Error Card if any
        svm.diagnostic?.let { DiagnosticCard(it, onClearDiagnostic) }

        if (snap == null) {
            // CALM READY-TO-CAPTURE ENTRY STATE (does NOT auto-load stale cached image)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance, radiusDp = 14.dp)
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SurroundReadyRadar(accent = accent, active = isRunning, modifier = Modifier.size(216.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        if (isRunning) svm.busyLabel ?: "Capturing 360°…" else "360° Exterior Cameras",
                        color = Platinum,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        if (isRunning) "Waking vehicle cameras for a fresh surround composite. Usually takes 15–30 seconds."
                        else "Capture a fresh bird’s-eye and 4-camera view around your vehicle. Images stay in memory unless saved.",
                        color = Titanium,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 276.dp)
                    )
                }
            }

            if (isRunning) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(3f)
                            .height(50.dp)
                            .luxButtonSurface(appearance, active = false)
                            .perimeterSnakeBorder(active = true, cornerRadius = appearance.buttonRadiusDp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Camera360Glyph(color = accent, size = 16.dp)
                            Text(
                                svm.busyLabel ?: "Capturing…",
                                color = accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .luxButtonSurface(appearance, active = false)
                            .tactileClickable(onClick = onCancel),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Cancel", color = Silver, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            } else {
                Button(
                    onClick = onTriggerCapture,
                    enabled = canTrigger,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = appearance.buttonRadius,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = appearance.accentForeground,
                        disabledContainerColor = Color(0xFF141619),
                        disabledContentColor = BrushedSteel
                    )
                ) {
                    Camera360Glyph(color = if (canTrigger) appearance.accentForeground else BrushedSteel, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Capture New 360°", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TrackRadius)
                        .clickable(enabled = canTrigger, onClick = onReadCached)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "View last cached snapshot",
                        color = if (canTrigger) Titanium else BrushedSteel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            // CAPTURED VIEWER STAGE
            val showDewarp = angle != "top" && angle != "full"
            val canZoom = angle != "grid"
            val activeLabel = when (angle) {
                "full" -> "Original capture"
                "top" -> "360° Top-Down"
                "grid" -> "4-Cam · ${if (dewarp) "Straight" else "Wide"}"
                else -> "${angle.replaceFirstChar { it.uppercase() }} · ${if (dewarp) "Straight" else "Wide"}"
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (infoOpen) 272.dp else 334.dp)
                    .luxCardSurface(appearance, radiusDp = 13.dp)
                    .background(Color(0xFF090B0E))
            ) {
                if (angle == "grid") {
                    val activeMap = if (dewarp && snap.dewarpedViews.isNotEmpty()) snap.dewarpedViews else snap.views
                    Column(
                        Modifier.fillMaxSize().background(Color(0xFF08090C)),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf("front" to "Front", "rear" to "Rear", "left" to "Left", "right" to "Right")
                            .chunked(2)
                            .forEach { row ->
                                Row(
                                    Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    row.forEach { (key, title) ->
                                        val bmp = activeMap[key] ?: snap.views[key]
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .background(Color(0xFF0B0D10))
                                                .clickable {
                                                    angle = key
                                                    zoomed = false
                                                }
                                        ) {
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp,
                                                    contentDescription = title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            SvmOverlayPill(
                                                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                            ) {
                                                Text(title, color = Platinum, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }
                    }
                } else {
                    val bmp = when {
                        angle == "full" -> snap.composite
                        angle == "top" -> snap.views["top"] ?: snap.composite
                        dewarp -> snap.dewarpedViews[angle] ?: snap.views[angle] ?: snap.composite
                        else -> snap.views[angle] ?: snap.composite
                    }
                    ZoomableSvmStage(
                        bitmap = bmp,
                        zoomed = zoomed,
                        onToggleZoom = { zoomed = !zoomed },
                        showDirectionalHotspots = angle == "top" && !zoomed,
                        onSelectAngle = { next ->
                            if (snap.views.containsKey(next)) {
                                angle = next
                                zoomed = false
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Top-left: Angle & Cached Badge
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SvmOverlayPill {
                        Text(activeLabel, color = Platinum, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                    if (snap.isCached) {
                        SvmOverlayPill {
                            Text("Cached", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                // Top-right: Opt-In Manual Save Button
                SvmOverlayPill(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clickable(enabled = !saving) {
                            saving = true
                            val targetAngle = angle
                            val targetDewarp = dewarp
                            scope.launch {
                                val ok = saveSvmBitmapToPhotos(context, snap, targetAngle, targetDewarp)
                                saving = false
                                val modeTag = if (targetAngle == "top" || targetAngle == "full") "" else if (targetDewarp) " (Straight)" else " (Wide)"
                                val label = targetAngle.replaceFirstChar { it.uppercase() }
                                saveToast = if (ok) "Saved $label$modeTag to Photos" else "Could not save photo"
                                delay(2400)
                                saveToast = null
                            }
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val saved = saveToast?.startsWith("Saved ") == true
                        if (saved) CheckGlyph(color = accent, size = 12.dp)
                        else DownloadGlyph(color = Platinum, size = 12.dp)
                        Text(
                            if (saving) "Saving…" else if (saved) "Saved" else "Save",
                            color = if (saved) accent else Platinum,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Bottom-left: Wide | Straight Fisheye Dewarp Toggle
                if (showDewarp) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xBF090A0D))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf(false to "Wide", true to "Straight").forEach { (isStraight, lbl) ->
                            val sel = dewarp == isStraight
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (sel) accent else Color.Transparent)
                                    .clickable { dewarp = isStraight }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    lbl,
                                    color = if (sel) appearance.accentForeground else Silver,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                } else {
                    SvmOverlayPill(
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                    ) {
                        Text("Tap edges or select below", color = Silver, fontSize = 10.sp)
                    }
                }

                // Bottom-right: 1x / 2x Zoom Pill
                if (canZoom) {
                    SvmOverlayPill(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .clickable { zoomed = !zoomed }
                    ) {
                        Text(
                            if (zoomed) "2×" else "1×",
                            color = if (zoomed) accent else Platinum,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Inline Save Confirmation Toast
                saveToast?.let { toastText ->
                    SvmOverlayPill(
                        borderColor = accent.copy(alpha = 0.45f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 46.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CheckGlyph(color = accent, size = 12.dp)
                            Text(toastText, color = accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            // One-Thumb Unified Accent Camera Selector (360° | Front | Rear | Left | Right | Grid)
            val availableTabs = SVM_ANGLE_ITEMS.filter { (key, _) ->
                key == "full" || (key == "grid" && "front" in snap.views) || snap.views.containsKey(key)
            }.ifEmpty { listOf("top" to "360°") }
            LuxSegmentedControl(
                items = availableTabs,
                selected = angle,
                onSelect = { next ->
                    angle = next
                    zoomed = false
                },
                modifier = Modifier.fillMaxWidth(),
                height = 34.dp
            )

            // Single-Line Door/Tailgate & Privacy Strip
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (enclosureStatus.second) {
                    BreathingDot(color = accent, size = 6.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    enclosureStatus.first,
                    color = if (enclosureStatus.second) accent else Titanium,
                    fontSize = 12.sp
                )
            }

            // Bottom Primary Capture CTA (keeps existing snapshot visible while capturing fresh one)
            if (isRunning) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(3f)
                            .height(48.dp)
                            .luxButtonSurface(appearance, active = false)
                            .perimeterSnakeBorder(active = true, cornerRadius = appearance.buttonRadiusDp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Camera360Glyph(color = accent, size = 15.dp)
                            Text(
                                svm.busyLabel ?: "Capturing…",
                                color = accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .luxButtonSurface(appearance, active = false)
                            .tactileClickable(onClick = onCancel),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Cancel", color = Silver, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .luxButtonSurface(appearance, active = true)
                        .tactileClickable(enabled = canTrigger, onClick = onTriggerCapture),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Camera360Glyph(color = if (canTrigger) accent else BrushedSteel, size = 16.dp)
                        Text(
                            "Capture New 360°",
                            color = if (canTrigger) accent else BrushedSteel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SvmOverlayPill(
    modifier: Modifier = Modifier,
    borderColor: Color = Color.White.copy(alpha = 0.14f),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0xBD090A0D))
            .border(1.dp, borderColor, RoundedCornerShape(7.dp))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun SvmInfoRow(label: String, value: String, accentValue: Boolean = false) {
    val accent = LocalAppearance.current.accent
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Titanium, fontSize = 11.sp)
        Text(
            value,
            color = if (accentValue) accent else Platinum,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ZoomableSvmStage(
    bitmap: ImageBitmap,
    zoomed: Boolean,
    onToggleZoom: () -> Unit,
    showDirectionalHotspots: Boolean,
    onSelectAngle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var gestureScale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(zoomed) {
        gestureScale = if (zoomed) 2f else 1f
        if (!zoomed) offset = Offset.Zero
    }
    Box(
        modifier = modifier
            .background(Color(0xFF090B0E))
            .pointerInput(bitmap) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val fit = min(size.width.toFloat() / bitmap.width, size.height.toFloat() / bitmap.height)
                    if (fit <= 0f) return@detectTransformGestures
                    val nextScale = (gestureScale * zoom).coerceIn(1f, maxOf(4f, 2f / fit))
                    val maxX = ((bitmap.width * fit * nextScale - size.width) / 2f).coerceAtLeast(0f)
                    val maxY = ((bitmap.height * fit * nextScale - size.height) / 2f).coerceAtLeast(0f)
                    gestureScale = nextScale
                    offset = if (nextScale <= 1.02f) Offset.Zero else Offset(
                        (offset.x + pan.x).coerceIn(-maxX, maxX),
                        (offset.y + pan.y).coerceIn(-maxY, maxY)
                    )
                }
            }
            .clickable(enabled = !showDirectionalHotspots, onClick = onToggleZoom),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = "Surround View camera image",
            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = gestureScale
                    scaleY = gestureScale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
        if (showDirectionalHotspots && gestureScale <= 1.05f) {
            // Subtle clickable directional edge zones around 360° Bird's-Eye
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 42.dp).size(110.dp, 46.dp)
                    .clickable { onSelectAngle("front") }
            )
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 42.dp).size(110.dp, 46.dp)
                    .clickable { onSelectAngle("rear") }
            )
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 10.dp).size(58.dp, 120.dp)
                    .clickable { onSelectAngle("left") }
            )
            Box(
                Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(58.dp, 120.dp)
                    .clickable { onSelectAngle("right") }
            )
        }
    }
}

@Composable
private fun SurroundReadyRadar(accent: Color, active: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val rOuter = min(w, h) * 0.45f
        val rInner = min(w, h) * 0.32f

        // Concentric radar rings
        drawCircle(
            color = Color.White.copy(alpha = 0.06f),
            radius = rOuter,
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.08f),
            radius = rInner,
            center = Offset(cx, cy),
            style = Stroke(
                width = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f))
            )
        )

        // 4 subtle camera field-of-view cones + outer arc accents
        val coneBrush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = if (active) 0.30f else 0.18f), Color.Transparent),
            center = Offset(cx, cy),
            radius = rOuter
        )
        val arcTopLeft = Offset(cx - rOuter * 0.9f, cy - rOuter * 0.9f)
        val arcSize = Size(rOuter * 1.8f, rOuter * 1.8f)
        listOf(-112f, 68f, 158f, -22f).forEach { startDeg ->
            drawArc(
                brush = coneBrush,
                startAngle = startDeg,
                sweepAngle = 44f,
                useCenter = true,
                topLeft = Offset(cx - rOuter, cy - rOuter),
                size = Size(rOuter * 2f, rOuter * 2f)
            )
            drawArc(
                color = accent.copy(alpha = if (active) 0.92f else 0.46f),
                startAngle = startDeg + 5f,
                sweepAngle = 34f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Top-down Genesis outline in center
        val carW = w * 0.27f
        val carH = h * 0.52f
        val carLeft = cx - carW / 2f
        val carTop = cy - carH / 2f
        drawRoundRect(
            color = Color(0xFF13161B),
            topLeft = Offset(carLeft, carTop),
            size = Size(carW, carH),
            cornerRadius = CornerRadius(carW * 0.42f, carW * 0.42f)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            topLeft = Offset(carLeft, carTop),
            size = Size(carW, carH),
            cornerRadius = CornerRadius(carW * 0.42f, carW * 0.42f),
            style = Stroke(width = 1.2.dp.toPx())
        )
        // Panoramic cabin glass
        val gPadX = carW * 0.16f
        val gPadTop = carH * 0.24f
        val gPadBot = carH * 0.20f
        drawRoundRect(
            color = Color(0xFF0A0C10),
            topLeft = Offset(carLeft + gPadX, carTop + gPadTop),
            size = Size(carW - gPadX * 2f, carH - gPadTop - gPadBot),
            cornerRadius = CornerRadius(carW * 0.22f, carW * 0.22f)
        )
        // Subtle Genesis Two-Line headlamp accents
        drawLine(
            color = accent,
            start = Offset(carLeft + carW * 0.12f, carTop + carH * 0.08f),
            end = Offset(carLeft + carW * 0.30f, carTop + carH * 0.05f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = accent,
            start = Offset(carLeft + carW * 0.88f, carTop + carH * 0.08f),
            end = Offset(carLeft + carW * 0.70f, carTop + carH * 0.05f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun Camera360Glyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.082f
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.13f, h * 0.28f),
            size = Size(w * 0.74f, h * 0.50f),
            cornerRadius = CornerRadius(w * 0.11f, w * 0.11f),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        drawCircle(
            color = color,
            radius = w * 0.145f,
            center = Offset(w * 0.50f, h * 0.53f),
            style = Stroke(width = sw)
        )
        drawLine(
            color = color,
            start = Offset(w * 0.34f, h * 0.28f),
            end = Offset(w * 0.41f, h * 0.18f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.41f, h * 0.18f),
            end = Offset(w * 0.59f, h * 0.18f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.59f, h * 0.18f),
            end = Offset(w * 0.66f, h * 0.28f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun DownloadGlyph(color: Color, size: Dp = 14.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.10f
        val w = this.size.width
        val h = this.size.height
        drawLine(color, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.64f), sw, StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.28f, h * 0.46f)
            lineTo(w * 0.50f, h * 0.68f)
            lineTo(w * 0.72f, h * 0.46f)
        }
        drawPath(arrow, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.20f, h * 0.84f), Offset(w * 0.80f, h * 0.84f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun InfoCircleGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val sw = this.size.minDimension * 0.085f
        val w = this.size.width
        val h = this.size.height
        drawCircle(color, radius = w * 0.38f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(sw))
        drawLine(color, Offset(w * 0.50f, h * 0.46f), Offset(w * 0.50f, h * 0.70f), sw, StrokeCap.Round)
        drawCircle(color, radius = sw * 0.65f, center = Offset(w * 0.50f, h * 0.33f))
    }
}
