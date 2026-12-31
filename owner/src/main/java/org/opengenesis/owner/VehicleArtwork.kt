package org.opengenesis.owner

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class GenesisPaint(
    val code: String,
    val name: String,
    val swatchColor: Int,
    val tintColor: Int,
    val finish: String
) {
    val composeColor: ComposeColor get() = ComposeColor(swatchColor)
}

internal val GENESIS_PAINTS: List<GenesisPaint> = listOf(
    GenesisPaint("WHT", "Alta White",           0xFFF2F2EE.toInt(), 0xFFFAFAFA.toInt(), "Solid"),
    GenesisPaint("UYH", "Uyuni White",          0xFFE8E7E2.toInt(), 0xFFECE5DB.toInt(), "Pearl"),
    GenesisPaint("FT7", "Matterhorn White",     0xFFDCDDD8.toInt(), 0xFFDAD7D1.toInt(), "Matte"),
    GenesisPaint("SSS", "Savile Silver",        0xFF9EA3A8.toInt(), 0xFFB2B6BD.toInt(), "Metallic"),
    GenesisPaint("ST7", "Melbourne Gray",       0xFF686C70.toInt(), 0xFF686C70.toInt(), "Matte"),
    GenesisPaint("NCM", "Makalu Gray",          0xFF5A5D62.toInt(), 0xFF67696F.toInt(), "Metallic"),
    GenesisPaint("MPE", "Makalu Gray Matte",    0xFF4E5156.toInt(), 0xFF56575A.toInt(), "Matte"),
    GenesisPaint("N5M", "Carbon Metal",         0xFF484C52.toInt(), 0xFF484C52.toInt(), "Metallic"),
    GenesisPaint("PH3", "Vik Black",            0xFF181A1E.toInt(), 0xFF24242B.toInt(), "Metallic"),
    GenesisPaint("NRB", "Capri Blue",           0xFF223A62.toInt(), 0xFF235CA5.toInt(), "Pearl"),
    GenesisPaint("RBY", "Royal Blue",           0xFF1C346B.toInt(), 0xFF1C346B.toInt(), "Pearl"),
    GenesisPaint("ASA", "Ceres Blue",           0xFF4A667C.toInt(), 0xFF4A667C.toInt(), "Metallic"),
    GenesisPaint("HT7", "Cardiff Green",        0xFF1D312B.toInt(), 0xFF20685E.toInt(), "Pearl"),
    GenesisPaint("KGN", "Storr Green",          0xFF34473E.toInt(), 0xFF34473E.toInt(), "Metallic"),
    GenesisPaint("MKG", "Storr Green Matte",    0xFF314039.toInt(), 0xFF314039.toInt(), "Matte"),
    GenesisPaint("PBG", "Tromsø Green",         0xFF2E5448.toInt(), 0xFF2E5448.toInt(), "Metallic"),
    GenesisPaint("EMT", "Hanauma Mint",         0xFF7EB2A6.toInt(), 0xFF7EB2A6.toInt(), "Metallic"),
    GenesisPaint("CPR", "Atacama Copper",       0xFF9E6848.toInt(), 0xFF9E6848.toInt(), "Metallic"),
    GenesisPaint("CMT", "Atacama Copper Matte", 0xFF926043.toInt(), 0xFF926043.toInt(), "Matte"),
    GenesisPaint("RJK", "Mauna Red",            0xFF8A1E26.toInt(), 0xFFC0293F.toInt(), "Metallic"),
    GenesisPaint("MGM", "Magma Orange",         0xFFEA6020.toInt(), 0xFFEA6020.toInt(), "Metallic"),
    GenesisPaint("ELM", "São Paulo Lime",       0xFFBCC836.toInt(), 0xFFBCC836.toInt(), "Solid")
)

private val GENESIS_PAINT_MAP: Map<String, GenesisPaint> = GENESIS_PAINTS.associateBy { it.code }
private val DEFAULT_SAMPLE_COLORS = listOf("WHT", "UYH", "FT7", "SSS", "NCM", "MPE", "PH3", "NRB", "HT7", "RJK")
private const val CUSTOM_PAINT_PREFIX = "CUSTOM:"

internal fun customGenesisPaint(argb: Int): GenesisPaint {
    val opaque = 0xFF000000.toInt() or (argb and 0xFFFFFF)
    return GenesisPaint(
        code = CUSTOM_PAINT_PREFIX + formatHexRgb(opaque),
        name = "Custom ${formatHexRgb(opaque)}",
        swatchColor = opaque,
        tintColor = opaque,
        finish = "Custom"
    )
}

internal fun genesisPaintFromCode(code: String?): GenesisPaint? =
    code?.let { GENESIS_PAINT_MAP[it.uppercase()] }
        ?: code?.takeIf { it.startsWith(CUSTOM_PAINT_PREFIX, ignoreCase = true) }?.let {
            parseHexRgb(it.substring(CUSTOM_PAINT_PREFIX.length))?.let(::customGenesisPaint)
        }

internal fun findGenesisPaint(code: String?): GenesisPaint =
    genesisPaintFromCode(code) ?: GENESIS_PAINT_MAP.getValue("NCM")

internal enum class GenesisModelSilhouette(
    val displayLabel: String,
    val shortLabel: String,
    val isEvDefault: Boolean,
    @DrawableRes val carRes: Int,
    @DrawableRes val maskRes: Int,
    val offsetX: Float,
    val offsetY: Float,
    val defaultPaint: String,
    val years: List<Int>
) {
    GV70_EV(
        displayLabel = "Electrified GV70",
        shortLabel = "GV70 EV",
        isEvDefault = true,
        carRes = R.drawable.veh_gv70_car,
        maskRes = R.drawable.veh_gv70_mask,
        offsetX = 0f,
        offsetY = -60f,
        defaultPaint = "NCM",
        years = listOf(2023, 2024, 2025, 2026)
    ),
    GV60(
        displayLabel = "GV60",
        shortLabel = "GV60",
        isEvDefault = true,
        carRes = R.drawable.veh_gv60_car,
        maskRes = R.drawable.veh_gv60_mask,
        offsetX = 7f,
        offsetY = 8f,
        defaultPaint = "MGM",
        years = listOf(2023, 2024, 2025, 2026)
    ),
    G80_EV(
        displayLabel = "Electrified G80",
        shortLabel = "G80 EV",
        isEvDefault = true,
        carRes = R.drawable.veh_g80_car,
        maskRes = R.drawable.veh_g80_mask,
        offsetX = 7f,
        offsetY = 8f,
        defaultPaint = "SSS",
        years = listOf(2023, 2024, 2025)
    ),
    GV70_SUV(
        displayLabel = "GV70",
        shortLabel = "GV70",
        isEvDefault = false,
        carRes = R.drawable.veh_gv70_car,
        maskRes = R.drawable.veh_gv70_mask,
        offsetX = 0f,
        offsetY = -60f,
        defaultPaint = "PH3",
        years = listOf(2022, 2023, 2024, 2025, 2026)
    ),
    GV80_SUV(
        displayLabel = "GV80",
        shortLabel = "GV80",
        isEvDefault = false,
        carRes = R.drawable.veh_gv80_car,
        maskRes = R.drawable.veh_gv80_mask,
        offsetX = 7f,
        offsetY = 8f,
        defaultPaint = "HT7",
        years = listOf(2021, 2022, 2023, 2024, 2025, 2026)
    ),
    GV80_COUPE(
        displayLabel = "GV80 Coupe",
        shortLabel = "GV80 Coupe",
        isEvDefault = false,
        carRes = R.drawable.veh_gv80_coupe_car,
        maskRes = R.drawable.veh_gv80_coupe_mask,
        offsetX = 7f,
        offsetY = 8f,
        defaultPaint = "RJK",
        years = listOf(2025, 2026)
    ),
    G70_SEDAN(
        displayLabel = "G70",
        shortLabel = "G70",
        isEvDefault = false,
        carRes = R.drawable.veh_g70_car,
        maskRes = R.drawable.veh_g70_mask,
        offsetX = 7f,
        offsetY = 8f,
        defaultPaint = "RJK",
        years = listOf(2019, 2020, 2021, 2022, 2023, 2024, 2025, 2026)
    ),
    G80_SEDAN(
        displayLabel = "G80",
        shortLabel = "G80",
        isEvDefault = false,
        carRes = R.drawable.veh_g80_car,
        maskRes = R.drawable.veh_g80_mask,
        offsetX = 7f,
        offsetY = 8f,
        defaultPaint = "NRB",
        years = listOf(2017, 2018, 2019, 2020, 2021, 2022, 2023, 2024, 2025, 2026)
    ),
    G90_SEDAN(
        displayLabel = "G90",
        shortLabel = "G90",
        isEvDefault = false,
        carRes = R.drawable.veh_g90_car,
        maskRes = R.drawable.veh_g90_mask,
        offsetX = 7f,
        offsetY = 8f,
        defaultPaint = "WHT",
        years = listOf(2017, 2018, 2019, 2020, 2021, 2022, 2023, 2024, 2025, 2026)
    );

    fun paintsForYear(year: Int): List<GenesisPaint> {
        val codes = when (this) {
            GV70_EV -> when (year) {
                2023, 2024 -> listOf("WHT", "UYH", "FT7", "SSS", "NCM", "PH3", "NRB", "HT7")
                2025 -> listOf("WHT", "UYH", "FT7", "SSS", "NCM", "MPE", "PH3", "NRB", "HT7", "KGN", "MKG")
                2026 -> listOf("WHT", "UYH", "FT7", "SSS", "NCM", "PH3", "ASA", "RJK", "MKG")
                else -> listOf("WHT", "UYH", "FT7", "SSS", "NCM", "MPE", "PH3", "NRB", "HT7", "KGN", "MKG")
            }
            GV60 -> when (year) {
                2023 -> listOf("WHT", "UYH", "FT7", "SSS", "ST7", "N5M", "PH3", "EMT", "CPR", "CMT", "RBY", "ELM")
                2024 -> listOf("WHT", "UYH", "FT7", "SSS", "NCM", "PH3", "EMT", "CPR", "RJK", "NRB")
                2025 -> listOf("WHT", "UYH", "FT7", "SSS", "NCM", "PH3", "EMT", "RJK", "NRB")
                2026 -> listOf("WHT", "UYH", "SSS", "NCM", "PH3", "NRB", "ASA", "RJK", "PBG", "MGM")
                else -> listOf("WHT", "UYH", "SSS", "NCM", "PH3", "NRB", "ASA", "RJK", "PBG", "MGM")
            }
            else -> DEFAULT_SAMPLE_COLORS
        }
        return codes.mapNotNull { GENESIS_PAINT_MAP[it] }
    }
}

internal data class GarageAppearance(
    val model: GenesisModelSilhouette?,
    val year: Int?,
    val paint: GenesisPaint?,
    val custom: CustomProfile? = null,
    val equipment: CustomProfile? = custom
) {
    val complete get() = custom?.let {
        it.make in setOf("Genesis", "Hyundai", "Kia") && it.model.isNotBlank() &&
            it.year in 1900..(java.time.Year.now().value + 2)
    } == true || model != null && year != null && year in model.years && paint != null

    fun chooseModel(next: GenesisModelSilhouette) =
        if (model == next) this else GarageAppearance(next, null, null)

    fun chooseYear(next: Int) = if (year == next) this else copy(year = next, paint = null)

    companion object {
        fun fromSaved(modelName: String?, year: Int, paintCode: String?): GarageAppearance {
            val model = GenesisModelSilhouette.entries.find { it.name == modelName }
            return GarageAppearance(model, year.takeIf { model != null && it in model.years },
                genesisPaintFromCode(paintCode))
        }
    }
}

internal val GarageAppearance.ownerProfile: CustomProfile?
    get() = equipment ?: custom

internal val GarageAppearance.selectedDrive: Drive
    get() = ownerProfile?.drive?.takeIf { it != Drive.UNKNOWN }
        ?: model?.let { if (it.isEvDefault) Drive.EV else Drive.GAS }
        ?: Drive.UNKNOWN

// Shared neutral artwork for the dashboard and Android widgets.
internal fun garagePlaceholder(): Bitmap {
    val image = Bitmap.createBitmap(420, 152, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF929AA4.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeJoin = Paint.Join.ROUND
    }
    canvas.drawPath(Path().apply {
        moveTo(142f, 124f)
        lineTo(142f, 56f)
        lineTo(210f, 22f)
        lineTo(278f, 56f)
        lineTo(278f, 124f)
        lineTo(252f, 124f)
        lineTo(252f, 68f)
        lineTo(168f, 68f)
        lineTo(168f, 124f)
        close()
    }, pen)
    canvas.drawLine(168f, 86f, 252f, 86f, pen)
    return image
}

private const val STUDIO_CANVAS_W = 1774f
private const val STUDIO_CANVAS_H = 640f
private const val RENDER_SCALE = 0.66f // 1170 x 422 px — crisp on high-DPI phones, light on RAM
internal const val PAINT_INTENSITY_ALPHA = 128 // 0.50f exact match to Codex preview renderer

private val paintedSilhouetteCache = object : LruCache<String, Painter>(16) {}

internal fun renderPaintedSilhouetteBitmap(
    context: Context,
    model: GenesisModelSilhouette,
    paint: GenesisPaint,
    scale: Float = RENDER_SCALE
): Bitmap {
    val res = context.resources
    val opts = BitmapFactory.Options().apply {
        inScaled = false
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val maskBmp = BitmapFactory.decodeResource(res, model.maskRes, opts)
    val carBmp = BitmapFactory.decodeResource(res, model.carRes, opts)

    val outW = (STUDIO_CANVAS_W * scale).toInt().coerceAtLeast(1)
    val outH = (STUDIO_CANVAS_H * scale).toInt().coerceAtLeast(1)
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.scale(scale, scale)

    val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    if (maskBmp != null) {
        // Offscreen layer for SRC_IN paint mask tinting at 50% intensity (exact 1:1 with Codex renderer)
        val saveId = canvas.saveLayer(0f, 0f, STUDIO_CANVAS_W, STUDIO_CANVAS_H, null)
        canvas.drawBitmap(maskBmp, model.offsetX, model.offsetY, filterPaint)
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            color = (paint.tintColor and 0x00FFFFFF) or (PAINT_INTENSITY_ALPHA shl 24)
        }
        canvas.drawRect(0f, 0f, STUDIO_CANVAS_W, STUDIO_CANVAS_H, tintPaint)
        canvas.restoreToCount(saveId)
        maskBmp.recycle()
    }

    if (carBmp != null) {
        canvas.drawBitmap(carBmp, model.offsetX, model.offsetY, filterPaint)
        carBmp.recycle()
    }
    return out
}

internal fun renderWidgetSilhouetteBitmap(context: Context): Bitmap {
    val book = GarageBook(context)
    val id = context.carKey
    val profile = book.appearance(id)
    if (!profile.complete || book.conflict(id)) return garagePlaceholder()
    profile.custom?.let { return fleetBitmap(context, it, 320) ?: garagePlaceholder() }
    val model = requireNotNull(profile.model)
    val paint = requireNotNull(profile.paint)
    return renderPaintedSilhouetteBitmap(context.applicationContext, model, paint, scale = 0.24f)
}

internal fun renderPaintedSilhouette(
    context: Context,
    model: GenesisModelSilhouette,
    paint: GenesisPaint
): Painter {
    val cacheKey = "${model.name}:${paint.code}"
    paintedSilhouetteCache.get(cacheKey)?.let { return it }
    val out = renderPaintedSilhouetteBitmap(context, model, paint, scale = RENDER_SCALE)
    val painter = BitmapPainter(out.asImageBitmap())
    paintedSilhouetteCache.put(cacheKey, painter)
    return painter
}

@Composable
internal fun gv70GraySilhouettePainter(): Painter {
    val context = LocalContext.current
    return remember {
        renderPaintedSilhouette(
            context.applicationContext,
            GenesisModelSilhouette.GV70_EV,
            findGenesisPaint("NCM")
        )
    }
}

internal suspend fun readArtwork(context: Context, uri: Uri, width: Int) = withContext(Dispatchers.IO) {
    runCatching {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0)
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > width) options.inSampleSize *= 2
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?.let { BitmapPainter(it.asImageBitmap()) }
    }.getOrNull()
}

@Composable
internal fun vehicleArtwork(
    id: String,
    width: Int = 1024
): Painter {
    val context = LocalContext.current
    val preview = LocalPreviewProfile.current
    if (preview != null) {
        preview.custom?.let { return fleetPainter(it, width) }
        return remember(preview) {
            renderPaintedSilhouette(context.applicationContext, requireNotNull(preview.model), requireNotNull(preview.paint))
        }
    }
    val prefs = remember { GarageBook(context).prefs }
    val key = "art$id"
    val book = remember(context) { GarageBook(context) }
    var path by remember(key) { mutableStateOf(prefs.getString(key, null)) }
    var profile by remember(id) { mutableStateOf(book.appearance(id)) }
    DisposableEffect(id) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, field ->
            if (field == key) path = prefs.getString(key, null)
            if (field == "custom$id" || field == "silhouette$id" || field == "year$id" || field == "paint$id")
                profile = book.appearance(id)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val customImage by key(key, path) {
        produceState<Painter?>(null) { path?.let { value = readArtwork(context, Uri.parse(it), width) } }
    }
    if (customImage != null) return customImage!!
    profile.custom?.let { return fleetPainter(it, width) }

    return remember(profile) {
        if (profile.complete && profile.custom == null) renderPaintedSilhouette(context.applicationContext,
            requireNotNull(profile.model), requireNotNull(profile.paint))
        else BitmapPainter(garagePlaceholder().asImageBitmap())
    }
}
