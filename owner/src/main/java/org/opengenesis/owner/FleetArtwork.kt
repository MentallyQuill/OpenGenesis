package org.opengenesis.owner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class FleetModel(val id: String, val name: String, val first: Int, val last: Int) {
    val make = if (id.startsWith("H")) "Hyundai" else "Kia"
    val undated get() = first == 0
    fun matchesYear(year: Int) = year in first..last || undated
}

internal fun resolvePowertrain(options: List<Drive>, choice: Drive): Drive =
    options.singleOrNull() ?: choice.takeIf { it in options } ?: Drive.UNKNOWN

internal data class FleetPaint(val name: String, val rgb: Int, val manufacturerListed: Boolean)

internal class FleetCatalog(models: List<String>, colors: List<String>, powertrains: List<String> = emptyList()) {
    val profiles = models.map {
        val (id, name, first, last) = it.split('\t')
        FleetModel(id, name, first.toInt(), last.toInt())
    }
    private val paints = colors.map { it.split('\t') }
        .groupBy({ Triple(it[0], it[1].toInt(), it[2]) },
            { FleetPaint(it[3], it[4].toInt(16), it[5] == "1") })
    private val powertrainChoices = powertrains.mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size != 3) return@mapNotNull null
        val year = parts[1].toIntOrNull() ?: return@mapNotNull null
        val drives = parts[2].split(',').mapNotNull { drive ->
            Drive.entries.firstOrNull { it.name == drive }
        }
        if (drives.isEmpty()) return@mapNotNull null
        (parts[0] to year) to drives
    }.toMap()

    fun choices(make: String, year: Int) = profiles.filter {
        it.make.equals(make, true) && it.matchesYear(year)
    }.sortedBy { it.name }

    fun modelForNameYear(make: String, name: String, year: Int): FleetModel? =
        profiles.filter { it.make.equals(make, true) && it.name == name && it.matchesYear(year) }
            .minByOrNull { if (it.undated) 1 else 0 }

    fun powertrains(model: FleetModel?, year: Int): List<Drive> = model?.let {
        powertrainChoices[it.id to year] ?: powertrainChoices[it.id to 0].orEmpty()
    }.orEmpty()

    private fun token(value: String) = value.lowercase().filter { it.isLetterOrDigit() }

    fun model(profile: CustomProfile): FleetModel? {
        val year = profile.year
        val make = token(profile.make)
        val raw = token(profile.model).removePrefix(make)
        val options = choices(profile.make.trim(), year)
        fun exact(text: String): FleetModel? {
            val matches = options.filter { candidate ->
                token(candidate.name) == text ||
                    token(candidate.name.substringBefore('(')) == text
            }
            // Undated profiles are planning entries, not a reason to hide the
            // production generation that is known for this model year.
            val dated = matches.filterNot { it.undated }
            return (dated.ifEmpty { matches }).singleOrNull()
        }
        exact(raw)?.let { return it }
        val trimmed = raw.replace(Regex("(sx|ex|gt|touring|limited)$"), "")
        if (trimmed != raw) exact(trimmed)?.let { return it }
        val base = trimmed.replace(Regex("(pluginhybrid|electric|phev|hybrid|hev|ev|nline|sedan|gtline|awd|fwd)$"), "")
        val bodyStyles = when (base) {
            "k4" -> options.filter { token(it.name).startsWith("k4") }
            "rio" -> options.filter { token(it.name).startsWith("rio") }
            "santafe" -> options.filter { token(it.name).startsWith("santafe") }
            else -> emptyList()
        }
        // A bare name is ambiguous when a generation has more than one body
        // style. The picker can still select the explicit sedan or hatchback.
        if (bodyStyles.size > 1) return null
        val alias = when (base) {
            "k4" -> "k4sedan"
            "rio" -> "riosedan"
            "riohatchback", "rio5" -> "rio5door"
            "santafe" -> if (year in 2017..2018) "santafexl" else base
            "elantragthatchback" -> "elantragt"
            "ioniq5n", "ioniq6n", "konan", "elantran", "velostern" -> base.dropLast(1)
            "ev6gt", "ev9gt" -> base.dropLast(2)
            "soul" -> if (profile.drive == Drive.EV) "soulev" else base
            else -> base
        }
        return exact(alias)
    }

    fun palette(profile: CustomProfile): List<FleetPaint> {
        val model = model(profile) ?: return emptyList()
        return paints[Triple(model.id, profile.year, profile.drive.name)]
            ?: paints[Triple(model.id, profile.year, "ALL")].orEmpty()
    }

    fun selected(profile: CustomProfile) =
        palette(profile).firstOrNull { it.name.equals(profile.color.trim(), true) }

    fun colorArgb(profile: CustomProfile): Int? =
        selected(profile)?.rgb?.let { 0xFF000000.toInt() or it } ?: parseHexRgb(profile.color)

    companion object {
        @Volatile private var instance: FleetCatalog? = null
        fun load(context: Context): FleetCatalog = instance ?: synchronized(this) {
            fun rows(name: String) = context.assets.open("fleet/$name.tsv").bufferedReader().use { it.readLines() }
            val powerRows = runCatching { rows("powertrains") }.getOrElse { emptyList() }
            instance ?: FleetCatalog(rows("models"), rows("paints"), powerRows).also { instance = it }
        }
    }
}

private val fleetBitmaps = object : LruCache<String, Bitmap>(10 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

// Use the same alpha coverage and paint strength as the Genesis silhouettes.
internal fun fleetBitmap(context: Context, profile: CustomProfile, width: Int): Bitmap? {
    val catalog = FleetCatalog.load(context)
    val model = catalog.model(profile) ?: return null
    val rgb = catalog.colorArgb(profile)?.and(0xFFFFFF) ?: 0x888F99
    val sample = when {
        width <= 160 -> 4
        width <= 640 -> 2
        else -> 1
    }
    val key = "${model.id}:$rgb:$sample"
    fleetBitmaps.get(key)?.let { return it }
    val options = BitmapFactory.Options().apply { inSampleSize = sample; inScaled = false }
    fun layer(name: String) = context.assets.open("fleet/${model.id}_$name.png").use {
        BitmapFactory.decodeStream(it, null, options)
    }
    val mask = layer("illumination") ?: return null
    val ink = layer("highlights") ?: return null
    val output = Bitmap.createBitmap(mask.width, mask.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val bounds = Rect(0, 0, output.width, output.height)
    val tint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter((PAINT_INTENSITY_ALPHA shl 24) or rgb, PorterDuff.Mode.SRC_IN)
    }
    canvas.drawBitmap(mask, null, bounds, tint)
    canvas.drawBitmap(ink, null, bounds, null)
    mask.recycle()
    ink.recycle()
    fleetBitmaps.put(key, output)
    return output
}

@Composable
internal fun fleetPainter(profile: CustomProfile, width: Int): Painter {
    val app = LocalContext.current.applicationContext
    val placeholder = remember { BitmapPainter(garagePlaceholder().asImageBitmap()) }
    return key(profile.make, profile.model, profile.year, profile.drive, profile.color, width) {
        val painter by produceState<Painter>(placeholder) {
            val result = withContext(Dispatchers.IO) { fleetBitmap(app, profile, width) }
            if (result != null) value = BitmapPainter(result.asImageBitmap())
        }
        painter
    }
}
