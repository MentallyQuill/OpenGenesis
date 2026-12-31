package org.opengenesis.owner

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class WidgetSetup : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(this)
        if (intent.action != AppWidgetManager.ACTION_APPWIDGET_CONFIGURE ||
            getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked ||
            id == AppWidgetManager.INVALID_APPWIDGET_ID || manager.getAppWidgetInfo(id)?.provider?.packageName != packageName) {
            finish()
            return
        }
        val book = GarageBook(this)
        fun assign(key: String) {
            if (manager.getAppWidgetInfo(id)?.provider?.packageName != packageName ||
                getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked ||
                (key != "follow" && !book.access(key).active)) {
                finish()
                return
            }
            book.prefs.edit().putString("widget:$id", key).apply()
            WidgetUpdater.refreshAll(this)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        }
        val appearance = AppearanceStore(applicationContext).load()
        setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val accent = appearance.accent
                Column(
                    Modifier
                        .fillMaxSize()
                        .appBackdrop(appearance)
                        .safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OpenGenesisWordmark(modifier = Modifier.width(184.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("Widget vehicle", color = Platinum, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                    Text("Choose which vehicle this widget controls.", color = Titanium, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    val cars = book.cars().filter { book.access(it.id).active }
                    if (cars.isEmpty()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .luxCardSurface(appearance)
                                .padding(16.dp)
                        ) {
                            Text("Sign in to OpenGenesis before adding a widget.", color = Silver, fontSize = 13.sp)
                        }
                    }
                    for (car in cars) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .luxCardSurface(appearance)
                                .tactileClickable { assign(car.id) }
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(book.name(car), color = Platinum, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text("${book.vinLabel(car)} · ${book.service(car.id).make} · ${book.accountLabel(car.id)}",
                                    color = Silver, fontSize = 12.sp)
                            }
                            ChevronGlyph(color = Titanium)
                        }
                    }
                    if (cars.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .luxCardSurface(appearance, accentBorder = true)
                                .tactileClickable { assign("follow") }
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Follow active vehicle", color = accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            ChevronGlyph(color = accent)
                        }
                    }
                }
            }
        }
    }
}
