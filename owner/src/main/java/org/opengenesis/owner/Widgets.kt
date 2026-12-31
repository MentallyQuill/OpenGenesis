package org.opengenesis.owner

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.View
import android.widget.RemoteViews

internal object WidgetUpdater {
    private const val COLOR_PLATINUM = 0xFFF2F4F6.toInt()
    private const val COLOR_SILVER = 0xFFC2C7CD.toInt()
    private const val COLOR_TITANIUM = 0xFF858B92.toInt()
    private const val COLOR_CHAMPAGNE = 0xFFD4B483.toInt()

    private fun energyLabel(context: Context, snap: WidgetSnapshot): String {
        val label = when (GarageBook(context).enrolledEv(context.carKey)) {
            true -> "EV "
            false -> "Fuel "
            null -> ""
        }
        return label + (snap.battery?.let { "$it%" } ?: "—%")
    }

    private fun widgetProfileTitle(context: Context): String {
        val book = GarageBook(context)
        val id = context.carKey
        if (book.conflict(id)) return "Review garage"
        return book.label(id) ?: "Assign vehicle"
    }

    private fun openAppPendingIntent(context: Context): PendingIntent {
        val intent = context.openGarageIntent()
        return PendingIntent.getActivity(
            context.applicationContext, 7001, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun commandPendingIntent(context: Context, cmd: String, widgetId: Int): PendingIntent {
        val book = GarageBook(context)
        val key = context.carKey
        val equipment = book.appearance(key).equipment
        val allowed = when (cmd) {
            "LOCK", "LOCK_NOW" -> equipment?.locks != "Absent" &&
                book.prefs.getBoolean("locks$key", book.service(key) == Service.GENESIS)
            "CLIMATE_TOGGLE", "WARMUP_PRESET", "EXTEND" ->
                book.prefs.getBoolean("climate$key", book.service(key) == Service.GENESIS) &&
                    equipment?.climate != "Absent"
            "CHARGE_START", "CHARGE_STOP", "STOP_CHARGE" -> equipment?.charging != "Absent" &&
                (book.drive(key) == Drive.PHEV || book.enrolledEv(key) == true)
            else -> false
        }
        if (!book.access(key).active || !allowed || book.conflict(key) || !Vault(context).backgroundReady) return openAppPendingIntent(context)
        val intent = Intent(context.applicationContext, WidgetCommandActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            bindCar(context)
            data = data?.buildUpon()?.appendPath(widgetId.toString())?.appendPath(cmd)?.build()
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            action = PreWarmScheduler.ACTION_WIDGET_COMMAND
            putExtra(PreWarmScheduler.EXTRA_CMD, cmd)
        }
        return PendingIntent.getActivity(
            context.applicationContext, widgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun loadWidgetArtwork(context: Context): Bitmap? {
        val key = context.carKey.takeIf { it.isNotBlank() } ?: return null
        if (GarageBook(context).conflict(key)) return null
        val uriText = GarageBook(context).prefs.getString("art$key", null) ?: return null
        return runCatching {
            val uri = Uri.parse(uriText)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 320) inSampleSize *= 2
            }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

    private fun applyTwinLines(views: RemoteViews, low: Boolean, pct: Int) {
        views.setViewVisibility(R.id.w_twin_normal, if (low) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.w_twin_low, if (low) View.VISIBLE else View.GONE)
        views.setProgressBar(R.id.w_bar1_normal, 100, pct, false)
        views.setProgressBar(R.id.w_bar2_normal, 100, pct, false)
        views.setProgressBar(R.id.w_bar1_low, 100, pct, false)
        views.setProgressBar(R.id.w_bar2_low, 100, pct, false)
    }

    private fun applyVehicleImage(context: Context, views: RemoteViews, customArt: Bitmap?) {
        if (customArt != null) {
            views.setImageViewBitmap(R.id.w_vehicle_img, customArt)
        } else {
            views.setImageViewBitmap(R.id.w_vehicle_img, renderWidgetSilhouetteBitmap(context))
        }
    }

    fun refreshAll(context: Context) {
        val appCtx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appCtx)
        val book = GarageBook(appCtx)

        val ids4x2 = mgr.getAppWidgetIds(ComponentName(appCtx, OpenGenesisWidget4x2::class.java))
        for (id in ids4x2) {
            val scoped = CarContext(appCtx, book.widget(id))
            update4x2(scoped, mgr, intArrayOf(id), PreWarmStore(scoped).loadWidgetSnapshot())
        }

        val ids2x2 = mgr.getAppWidgetIds(ComponentName(appCtx, OpenGenesisWidget2x2::class.java))
        for (id in ids2x2) {
            val scoped = CarContext(appCtx, book.widget(id))
            update2x2(scoped, mgr, intArrayOf(id), PreWarmStore(scoped).loadWidgetSnapshot())
        }

        val ids2x1 = mgr.getAppWidgetIds(ComponentName(appCtx, OpenGenesisWidget2x1::class.java))
        for (id in ids2x1) {
            val scoped = CarContext(appCtx, book.widget(id))
            update2x1(scoped, mgr, intArrayOf(id), PreWarmStore(scoped).loadWidgetSnapshot())
        }
    }

    fun update4x2(context: Context, mgr: AppWidgetManager, ids: IntArray, snap: WidgetSnapshot) {
        val units = Vault(context.applicationContext).loadPrefs().units
        val low = snap.isLowEnergy()
        val pct = (snap.battery ?: 0).coerceIn(0, 100)
        val rangeNum = snap.rangeMiles?.let { units.distValue(it).toString() } ?: "—"
        val batMeta = "${units.dist.symbol} · ${energyLabel(context, snap)}"
        val statusStr = buildString {
            snap.traction?.let { append("Battery $it% · ") }
            append(when (snap.locked) { true -> "Locked"; false -> "Unlocked"; null -> "Genesis" })
            append(" · ")
            append(
                when {
                    snap.charging -> "Charging"
                    snap.climateOn -> snap.climateTempF?.let { "Climate ${units.formatTemp(it)}" } ?: "Climate on"
                    else -> "Climate off"
                }
            )
        }
        val title = widgetProfileTitle(context)
        val customArt = loadWidgetArtwork(context)
        val lockedActive = snap.locked == true

        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_4x2)
            views.setTextViewText(R.id.w_title, title)
            views.setTextViewText(R.id.w_range, rangeNum)
            views.setTextViewText(R.id.w_battery, batMeta)
            views.setTextViewText(R.id.w_status, statusStr)

            views.setTextColor(R.id.w_range, if (low) COLOR_CHAMPAGNE else COLOR_PLATINUM)
            views.setTextColor(R.id.w_battery, if (low) COLOR_CHAMPAGNE else COLOR_SILVER)
            views.setTextColor(
                R.id.w_status,
                if (snap.climateOn || snap.charging || snap.locked == false) COLOR_CHAMPAGNE else COLOR_TITANIUM
            )

            applyVehicleImage(context, views, customArt)
            applyTwinLines(views, low, pct)

            views.setInt(R.id.w_btn_lock, "setBackgroundResource", if (lockedActive) R.drawable.widget_btn_active_bg else R.drawable.widget_btn_bg)
            views.setInt(R.id.w_ico_lock, "setColorFilter", if (lockedActive) COLOR_PLATINUM else COLOR_TITANIUM)
            views.setTextColor(R.id.w_lbl_lock, if (lockedActive) COLOR_PLATINUM else COLOR_TITANIUM)

            views.setInt(R.id.w_btn_climate, "setBackgroundResource", if (snap.climateOn) R.drawable.widget_btn_active_bg else R.drawable.widget_btn_bg)
            views.setInt(R.id.w_ico_climate, "setColorFilter", if (snap.climateOn) COLOR_CHAMPAGNE else COLOR_TITANIUM)
            views.setTextColor(R.id.w_lbl_climate, if (snap.climateOn) COLOR_CHAMPAGNE else COLOR_TITANIUM)
            views.setTextViewText(R.id.w_lbl_climate, if (snap.climateOn) "Stop" else "Climate")

            views.setInt(R.id.w_ico_warmup, "setColorFilter", COLOR_CHAMPAGNE)
            views.setTextColor(R.id.w_lbl_warmup, COLOR_SILVER)

            views.setOnClickPendingIntent(R.id.w_root, openAppPendingIntent(context))
            views.setOnClickPendingIntent(R.id.w_btn_lock, commandPendingIntent(context, "LOCK", id))
            views.setOnClickPendingIntent(R.id.w_btn_climate, commandPendingIntent(context, "CLIMATE_TOGGLE", id))
            views.setOnClickPendingIntent(R.id.w_btn_warmup, commandPendingIntent(context, "WARMUP_PRESET", id))
            mgr.updateAppWidget(id, views)
        }
    }

    fun update2x2(context: Context, mgr: AppWidgetManager, ids: IntArray, snap: WidgetSnapshot) {
        val units = Vault(context.applicationContext).loadPrefs().units
        val low = snap.isLowEnergy()
        val pct = (snap.battery ?: 0).coerceIn(0, 100)
        val rangeStr = snap.rangeMiles?.let { units.formatDist(it) } ?: "— ${units.dist.symbol}"
        val batStr = energyLabel(context, snap)
        val title = widgetProfileTitle(context)
        val customArt = loadWidgetArtwork(context)
        val lockedActive = snap.locked == true

        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_2x2)
            views.setTextViewText(R.id.w_title, title)
            views.setTextViewText(R.id.w_range, rangeStr)
            views.setTextViewText(R.id.w_battery, batStr)
            views.setTextColor(R.id.w_range, if (low) COLOR_CHAMPAGNE else COLOR_PLATINUM)
            views.setTextColor(R.id.w_battery, if (low) COLOR_CHAMPAGNE else COLOR_SILVER)

            applyVehicleImage(context, views, customArt)
            applyTwinLines(views, low, pct)

            views.setInt(R.id.w_btn_lock, "setBackgroundResource", if (lockedActive) R.drawable.widget_btn_active_bg else R.drawable.widget_btn_bg)
            views.setInt(R.id.w_ico_lock, "setColorFilter", if (lockedActive) COLOR_PLATINUM else COLOR_TITANIUM)

            views.setInt(R.id.w_btn_climate, "setBackgroundResource", if (snap.climateOn) R.drawable.widget_btn_active_bg else R.drawable.widget_btn_bg)
            views.setInt(R.id.w_ico_climate, "setColorFilter", if (snap.climateOn) COLOR_CHAMPAGNE else COLOR_TITANIUM)

            views.setOnClickPendingIntent(R.id.w_root, openAppPendingIntent(context))
            views.setOnClickPendingIntent(R.id.w_btn_lock, commandPendingIntent(context, "LOCK", id))
            views.setOnClickPendingIntent(R.id.w_btn_climate, commandPendingIntent(context, "CLIMATE_TOGGLE", id))
            mgr.updateAppWidget(id, views)
        }
    }

    fun update2x1(context: Context, mgr: AppWidgetManager, ids: IntArray, snap: WidgetSnapshot) {
        val units = Vault(context.applicationContext).loadPrefs().units
        val low = snap.isLowEnergy()
        val pct = (snap.battery ?: 0).coerceIn(0, 100)
        val rangeStr = snap.rangeMiles?.let { units.formatDist(it) } ?: "— ${units.dist.symbol}"
        val lockWord = when (snap.locked) {
            true -> "Locked"
            false -> "Open"
            null -> "—"
        }
        val metaStr = "${energyLabel(context, snap)} · $lockWord"
        val title = widgetProfileTitle(context)
        val lockedActive = snap.locked == true

        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.widget_2x1)
            views.setTextViewText(R.id.w_title, title)
            views.setTextViewText(R.id.w_range, rangeStr)
            views.setTextViewText(R.id.w_battery, metaStr)
            views.setTextColor(R.id.w_range, if (low) COLOR_CHAMPAGNE else COLOR_PLATINUM)
            views.setTextColor(R.id.w_battery, if (low) COLOR_CHAMPAGNE else COLOR_TITANIUM)

            applyTwinLines(views, low, pct)

            views.setInt(R.id.w_btn_lock, "setBackgroundResource", if (lockedActive) R.drawable.widget_btn_active_bg else R.drawable.widget_btn_bg)
            views.setInt(R.id.w_ico_lock, "setColorFilter", if (lockedActive) COLOR_PLATINUM else COLOR_TITANIUM)

            views.setInt(R.id.w_btn_climate, "setBackgroundResource", if (snap.climateOn) R.drawable.widget_btn_active_bg else R.drawable.widget_btn_bg)
            views.setInt(R.id.w_ico_climate, "setColorFilter", if (snap.climateOn) COLOR_CHAMPAGNE else COLOR_TITANIUM)

            views.setOnClickPendingIntent(R.id.w_root, openAppPendingIntent(context))
            views.setOnClickPendingIntent(R.id.w_btn_lock, commandPendingIntent(context, "LOCK", id))
            views.setOnClickPendingIntent(R.id.w_btn_climate, commandPendingIntent(context, "CLIMATE_TOGGLE", id))
            mgr.updateAppWidget(id, views)
        }
    }
}

abstract class GarageWidget : AppWidgetProvider() {
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val edit = GarageBook(context).prefs.edit()
        appWidgetIds.forEach { edit.remove("widget:$it") }
        edit.apply()
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.refreshAll(context)
    }
}

class OpenGenesisWidget4x2 : GarageWidget()
class OpenGenesisWidget2x2 : GarageWidget()
class OpenGenesisWidget2x1 : GarageWidget()
