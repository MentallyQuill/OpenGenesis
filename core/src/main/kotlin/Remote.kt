package org.opengenesis.core

import java.time.Instant

enum class Remote(val title: String) {
    START("Start climate"),
    STOP("Stop climate"),
    LOCK("Lock doors"),
    UNLOCK("Unlock doors"),
    CHARGE_START("Start charging"),
    CHARGE_STOP("Stop charging"),
    LIGHTS("Flash lights"),
    HORN_LIGHTS("Horn & lights")
}

data class Climate(
    val temperature: Int = 72,
    val defrost: Boolean = false,
    val seats: List<Int> = List(4) { 2 },
    val rearMirrorDefrost: Boolean = false,
    val steeringWheelHeat: Boolean = false,
    val extended: Boolean = false
) {
    init {
        require(temperature in 62..82 && seats.size == 4 && seats.all { it in listOf(2, 6, 7, 8) })
    }

    fun seat(index: Int, code: Int) = copy(seats = seats.mapIndexed { i, old -> if (index == i) code else old })

    fun heating1Code(): Int = when {
        steeringWheelHeat && rearMirrorDefrost -> 4
        steeringWheelHeat -> 3
        rearMirrorDefrost -> 2
        else -> 0
    }

    fun encode() = "$temperature,$defrost,${seats.joinToString("")},$rearMirrorDefrost,$steeringWheelHeat,$extended"

    companion object {
        fun restore(value: String, available: List<List<Int>>): Climate? {
            val parts = value.split(',')
            if ((parts.size != 3 && parts.size != 5 && parts.size != 6) || parts[2].length != 4 || available.size != 4) return null
            val temp = parts[0].toIntOrNull()?.takeIf { it in 62..82 } ?: return null
            val defrost = parts[1].toBooleanStrictOrNull() ?: return null
            val heat = parts[2].mapIndexed { i, digit ->
                val code = digit.digitToIntOrNull() ?: return null
                if (code != 2 && (code !in 6..8 || code !in available[i])) return null
                code
            }
            val rearMirror = if (parts.size >= 5) parts[3].toBooleanStrictOrNull() ?: return null else false
            val steeringWheel = if (parts.size >= 5) parts[4].toBooleanStrictOrNull() ?: return null else false
            val extended = if (parts.size == 6) parts[5].toBooleanStrictOrNull() ?: return null else false
            return Climate(temp, defrost, heat, rearMirror, steeringWheel, extended)
        }
    }
}

enum class Delivery { UNKNOWN, PENDING, SUCCESS, ERROR }

data class Request(
    val action: Remote,
    val climate: Climate,
    val before: Report,
    val sent: Instant,
    val acknowledged: Boolean,
    val delivery: Delivery = Delivery.UNKNOWN
) {
    fun hasNewReport(report: Report, now: Instant): Boolean {
        val observed = report.observed ?: return false
        return report.vehicleId == before.vehicleId && observed > sent && observed <= now &&
            before.observed?.let { observed <= it } != true
    }

    fun matches(report: Report, now: Instant): Boolean {
        if (!hasNewReport(report, now)) return false
        return when (action) {
            Remote.START -> report.climateOn == true
            Remote.STOP -> report.climateOn == false
            Remote.LOCK -> report.locked == true
            Remote.UNLOCK -> report.locked == false
            Remote.CHARGE_START -> report.charging == true
            Remote.CHARGE_STOP -> report.charging == false
            Remote.LIGHTS, Remote.HORN_LIGHTS -> false
        }
    }

    fun heatMatches(report: Report, now: Instant) = action == Remote.START &&
        climate.seats.any { it != 2 } && matches(report, now) &&
        climate.seats.indices.all { climate.seats[it] == 2 || climate.seats[it] == report.seats.getOrNull(it) }
}

fun List<Request>.statusLabel(report: Report, now: Instant, climate: Boolean): String {
    val request = firstOrNull {
        if (climate) (it.action == Remote.START || it.action == Remote.STOP)
        else (it.action == Remote.LOCK || it.action == Remote.UNLOCK)
    }
    if (request != null && !request.hasNewReport(report, now)) {
        val name = if (climate) "Climate" else "Doors"
        if (request.delivery == Delivery.ERROR) return "$name · command failed"
        if (request.delivery == Delivery.SUCCESS) return when (request.action) {
            Remote.START -> "Climate start confirmed"
            Remote.STOP -> "Climate stop confirmed"
            Remote.LOCK -> "Lock confirmed"
            Remote.UNLOCK -> "Unlock confirmed"
            Remote.CHARGE_START -> "Charging confirmed"
            Remote.CHARGE_STOP -> "Charge stop confirmed"
            Remote.LIGHTS -> "Lights flashed"
            Remote.HORN_LIGHTS -> "Horn & lights confirmed"
        }
        return "$name · awaiting update"
    }
    return if (climate) when (report.climateOn) {
        true -> "Climate on"; false -> "Climate off"; null -> "Climate unknown"
    } else when (report.locked) {
        true -> "Locked"; false -> "Unlocked"; null -> "Lock unknown"
    }
}

fun List<Request>.climateIlluminated(report: Report, now: Instant): Boolean {
    val latest = firstOrNull { it.action == Remote.START || it.action == Remote.STOP }
    if (latest != null && !latest.hasNewReport(report, now)) {
        return when (latest.delivery) {
            Delivery.SUCCESS -> latest.action == Remote.START
            else -> report.climateOn == true
        }
    }
    return report.climateOn == true
}

fun List<Request>.chargingIlluminated(report: Report, now: Instant): Boolean {
    val latest = firstOrNull { it.action == Remote.CHARGE_START || it.action == Remote.CHARGE_STOP }
    if (latest != null && !latest.hasNewReport(report, now)) {
        return when (latest.delivery) {
            Delivery.SUCCESS -> latest.action == Remote.CHARGE_START
            else -> report.charging == true
        }
    }
    return report.charging == true
}

fun List<Request>.blockedActions(report: Report, now: Instant): Set<Remote> {
    val blocked = mutableSetOf<Remote>()
    val climate = firstOrNull { it.action == Remote.START || it.action == Remote.STOP }
    if (climate != null) {
        if (!climate.acknowledged) {
            blocked += climate.action
        } else if (climate.delivery != Delivery.ERROR) {
            val freshOpposite = climate.hasNewReport(report, now) && when (climate.action) {
                Remote.START -> report.climateOn == false
                Remote.STOP -> report.climateOn == true
                else -> false
            }
            if (!freshOpposite) blocked += climate.action
        }
    }
    val door = firstOrNull { it.action == Remote.LOCK || it.action == Remote.UNLOCK }
    if (door != null) {
        if (!door.acknowledged) {
            blocked += door.action
        } else if (door.delivery != Delivery.ERROR) {
            val freshOpposite = door.hasNewReport(report, now) && when (door.action) {
                Remote.LOCK -> report.locked == false
                Remote.UNLOCK -> report.locked == true
                else -> false
            }
            if (!freshOpposite) blocked += door.action
        }
    }
    val charge = firstOrNull { it.action == Remote.CHARGE_START || it.action == Remote.CHARGE_STOP }
    if (charge != null) {
        if (!charge.acknowledged) {
            blocked += charge.action
        } else if (charge.delivery != Delivery.ERROR) {
            val freshOpposite = charge.hasNewReport(report, now) && when (charge.action) {
                Remote.CHARGE_START -> report.charging == false
                Remote.CHARGE_STOP -> report.charging == true
                else -> false
            }
            if (!freshOpposite) blocked += charge.action
        }
    }
    for (pulse in listOf(Remote.LIGHTS, Remote.HORN_LIGHTS)) {
        val latest = firstOrNull { it.action == pulse }
        if (latest != null && (!latest.acknowledged || latest.delivery == Delivery.PENDING)) {
            blocked += pulse
        }
    }
    return blocked
}
