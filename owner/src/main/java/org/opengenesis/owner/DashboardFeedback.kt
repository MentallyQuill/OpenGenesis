package org.opengenesis.owner

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import org.opengenesis.core.Remote
import java.time.Duration
import java.time.Instant

internal fun Remote.confirmation(preset: String?) = when (this) {
    Remote.START -> preset?.let { "$it preset started" } ?: "Climate started"
    Remote.STOP -> "Climate stopped"
    Remote.LOCK -> "Doors locked"
    Remote.UNLOCK -> "Doors unlocked"
    Remote.CHARGE_START -> "Charging started"
    Remote.CHARGE_STOP -> "Charging stopped"
    Remote.LIGHTS -> "Exterior lights flashed"
    Remote.HORN_LIGHTS -> "Horn and lights triggered"
}

// Keep the command guard until status verification finishes.
internal val Dashboard.doorDelivery: String?
    get() = if (pendingAction == Remote.LOCK || pendingAction == Remote.UNLOCK) confirmation else null

internal fun Dashboard.waiting(now: Instant) = pendingAction != null &&
    commandStarted?.let { Duration.between(it, now).seconds >= 15 } == true

internal fun Dashboard.stale(now: Instant) =
    report.observed?.let { Duration.between(it, now).seconds >= 3600 } == true

internal fun Dashboard.freshness(now: Instant): String {
    val observed = report.observed ?: return "Status unavailable"
    if (observed.isAfter(now.plusSeconds(60))) return "Check vehicle time"
    val age = formatCompactAge(observed, now)
    val source = when {
        stale(now) -> "Stale"
        lastSyncWasLive -> "Live"
        else -> "Cached"
    }
    return (if (age == "Just now") age else "$age ago") + " · $source"
}

internal const val VERIFY = "Sync live to verify."

@Composable
internal fun rememberOffline(): Boolean {
    val manager = LocalContext.current.getSystemService(ConnectivityManager::class.java) ?: return false
    fun offline() = manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) != true
    var disconnected by remember(manager) { mutableStateOf(offline()) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) { disconnected = offline() }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                disconnected = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return disconnected
}
