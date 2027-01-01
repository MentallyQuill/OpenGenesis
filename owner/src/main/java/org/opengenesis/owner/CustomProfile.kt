package org.opengenesis.owner

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

internal data class CustomProfile(
    val make: String, val model: String, val year: Int,
    val drive: Drive, val seats: String, val climate: String, val color: String,
    val rearSeats: String = seats, val steering: String = "Unknown", val mirrors: String = "Unknown",
    val charging: String = "Unknown", val limits: String = "Unknown", val locks: String = "Unknown",
    val camera: String = "Unknown", val location: String = "Unknown"
) {
    val label get() = "$year $make $model".trim()
    fun appearance() = GarageAppearance(null, year, null, this)
    fun json() = JSONObject().put("make", make).put("model", model).put("year", year)
        .put("drive", drive.name).put("seats", seats)
        .put("climate", climate).put("color", color)
        .put("rearSeats", rearSeats).put("steering", steering).put("mirrors", mirrors)
        .put("charging", charging).put("limits", limits).put("locks", locks)
        .put("camera", camera).put("location", location).toString()

    companion object {
        fun parse(value: String?) = value?.let { runCatching {
            val obj = JSONObject(it)
            val drive = Drive.entries.firstOrNull { it.name == obj.optString("drive", Drive.UNKNOWN.name) }
                ?: Drive.UNKNOWN
            CustomProfile(obj.getString("make"), obj.getString("model"), obj.getInt("year"),
                drive,
                obj.optString("seats", "Unknown"), obj.optString("climate", "Unknown"), obj.optString("color"),
                obj.optString("rearSeats", obj.optString("seats", "Unknown")), obj.optString("steering", "Unknown"),
                obj.optString("mirrors", "Unknown"), obj.optString("charging", "Unknown"),
                obj.optString("limits", "Unknown"), obj.optString("locks", "Unknown"),
                obj.optString("camera", "Unknown"), obj.optString("location", "Unknown"))
        }.getOrNull() }
    }
}

internal fun equipmentLabel(value: String) =
    if (value == "Absent" || value == "Unequipped") "Unsupported" else "Supported"

internal fun equipmentValue(label: String) = if (label == "Unsupported" || label == "Unequipped") "Absent" else "Installed"

internal fun CustomProfile.normalizedEquipment() = copy(
    seats = equipmentValue(equipmentLabel(seats)),
    climate = equipmentValue(equipmentLabel(climate)),
    rearSeats = equipmentValue(equipmentLabel(rearSeats)),
    steering = equipmentValue(equipmentLabel(steering)),
    mirrors = equipmentValue(equipmentLabel(mirrors)),
    charging = equipmentValue(equipmentLabel(charging)),
    limits = equipmentValue(equipmentLabel(limits)),
    locks = equipmentValue(equipmentLabel(locks)),
    camera = equipmentValue(equipmentLabel(camera)),
    location = equipmentValue(equipmentLabel(location))
)

internal fun CustomProfile.allowsSeat(index: Int) = climate != "Absent" && (if (index < 2) seats else rearSeats) != "Absent"

internal fun CustomProfile.filterSeatCodes(codes: String) =
    codes.mapIndexed { i, code -> if (allowsSeat(i)) code else '2' }.joinToString("")

internal fun CustomProfile.sanitizeClimate(request: org.opengenesis.core.Climate) = request.copy(
    seats = request.seats.mapIndexed { index, code -> if (allowsSeat(index)) code else 2 },
    rearMirrorDefrost = request.rearMirrorDefrost && this.climate != "Absent" && mirrors != "Absent",
    steeringWheelHeat = request.steeringWheelHeat && this.climate != "Absent" && steering != "Absent"
)

internal fun Controls.restrict(profile: CustomProfile?): Controls {
    if (profile == null) return this
    val canCharge = charging && profile.charging != "Absent"
    // A local hybrid profile can select the readout but never grant remote commands.
    val displayDrive = if (drive == Drive.UNKNOWN && profile.drive.isHybrid) profile.drive else drive
    return copy(drive = displayDrive, climate = climate && profile.climate != "Absent",
        heat = heat.mapIndexed { i, codes -> if (profile.allowsSeat(i)) codes else emptyList() },
        vent = vent.mapIndexed { i, enabled -> enabled && profile.allowsSeat(i) },
        steeringWheel = steeringWheel && profile.climate != "Absent" && profile.steering != "Absent",
        rearMirror = rearMirror && profile.climate != "Absent" && profile.mirrors != "Absent",
        locks = locks && profile.locks != "Absent", charging = canCharge,
        limits = limits && canCharge && profile.limits != "Absent",
        camera = camera && profile.camera != "Absent",
        location = location && profile.location != "Absent")
}

internal fun hybridReading(report: org.opengenesis.core.Report, units: UnitPrefs): String {
    val battery = report.battery?.let { "$it%" } ?: "—"
    val range = report.electricRangeMiles?.let { " · ${units.formatDist(it)} electric" }.orEmpty()
    return "Traction battery $battery$range"
}

@Composable
internal fun HybridOverview(d: Dashboard, charging: Boolean, editable: Boolean) {
    val r = d.report
    val units = LocalUnits.current
    val appearance = LocalAppearance.current
    val plug = d.controls.drive == Drive.PHEV
    val accent = appearance.accent
    @Composable fun RowScope.meter(label: String, level: Int?, miles: Int?, tint: Color) {
        Column(Modifier.weight(1f).luxCardSurface(appearance, radiusDp = 12.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = tint, fontSize = 12.sp, letterSpacing = 1.sp)
            Text(level?.let { "$it%" } ?: "—", color = Platinum, fontSize = 30.sp)
            if (level != null) LinearProgressIndicator(progress = { level / 100f }, color = tint,
                trackColor = tint.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth())
            else Spacer(Modifier.height(4.dp))
            Text(miles?.let(units::formatDist) ?: if (level == null) "Not reported" else "Level only",
                color = Silver, fontSize = 14.sp)
        }
    }
    r.combinedRangeMiles?.let {
        Text("${units.formatDist(it)} combined range", color = Platinum, fontSize = 21.sp)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        meter("GASOLINE", r.fuelLevel, r.fuelRangeMiles, Silver)
        meter("BATTERY", r.battery, r.electricRangeMiles, accent)
    }
    if (plug) {
        Column(Modifier.fillMaxWidth().luxCardSurface(appearance, radiusDp = 12.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(when {
                charging -> r.chargeRemainMin?.let { "Charging · ${formatDurationMin(it)} remaining" } ?: "Charging"
                r.pluggedIn == true && r.isChargeLimitReached() -> "Charge limit reached"
                r.pluggedIn == true -> "Plugged in"
                r.pluggedIn == false -> "Unplugged"
                else -> "Plug status unavailable"
            }, color = if (charging) accent else Platinum, fontSize = 16.sp)
            if (!editable) {
                val targets = listOfNotNull(r.acChargeLimit?.let { "AC target $it%" },
                    r.dcChargeLimit?.let { "DC target $it%" })
                if (targets.isNotEmpty()) Text(targets.joinToString(" · "), color = Silver, fontSize = 13.sp)
            }
            val estimates = listOfNotNull(r.chargeEstL2Min?.let { "Level 2 · ${formatDurationMin(it)}" },
                r.chargeEstDcMin?.let { "DC fast · ${formatDurationMin(it)}" })
            if (estimates.isNotEmpty()) Text(estimates.joinToString("    "), color = Silver, fontSize = 13.sp)
            if (!d.controls.permits(org.opengenesis.core.Remote.CHARGE_START))
                Text("Remote charging unavailable for this connection.", color = Titanium, fontSize = 12.sp)
        }
    }
}
