package org.opengenesis.core

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

// One instance per authorized session. The transport owns credentials and HTTP.
interface UsReads : AutoCloseable {
    fun enrollment(): ReadResponse
    fun cachedStatus(registration: String, vin: String, generation: Int): ReadResponse
    fun liveStatus(registration: String, vin: String, generation: Int): ReadResponse =
        throw UnsupportedOperationException()
}

class ReadResponse(val code: Int, val body: String)
enum class ReadFailure { AUTHORIZATION, THROTTLED, UNAVAILABLE, INVALID, CLOSED }
class ReadException(val reason: ReadFailure) : Exception(reason.name)

// Both dashboard and walk-away warnings require a positive per-window flag.
// OpenLevel can be nonzero even with closed flags and is not a reliable alarm signal.
fun openWindowFlags(read: (String) -> String?): List<Boolean> =
    listOf("frontLeft", "frontRight", "backLeft", "backRight").map { key ->
        val value = read(key)?.trim()
        value == "1" || value.equals("true", ignoreCase = true)
    }

private fun invalid(): Nothing = throw ReadException(ReadFailure.INVALID)
private fun JsonElement?.obj() = this?.takeIf { it.isJsonObject }?.asJsonObject
private fun JsonElement?.array() = this?.takeIf { it.isJsonArray }?.asJsonArray
private fun JsonElement?.scalar() = this?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
private fun JsonElement?.text() = scalar()?.takeIf { it.isString }?.asString?.takeIf { it.isNotBlank() }
private fun JsonElement?.flag() = scalar()?.takeIf { it.isBoolean }?.asBoolean
private fun JsonElement?.flagOrNum(): Boolean? = flag() ?: number()?.let { it > 0 }
private fun JsonElement?.number() = scalar()?.takeIf { it.isNumber || it.isString }?.asString
    ?.toDoubleOrNull()?.takeIf { it in 0.0..Int.MAX_VALUE.toDouble() && it % 1 == 0.0 }?.toInt()
private fun JsonElement?.real(): Double? = scalar()?.takeIf { it.isNumber || it.isString }?.asString
    ?.toDoubleOrNull()?.takeIf { it.isFinite() }

private fun parseTireReading(el: JsonElement?, blockUnit: Int?): Pair<Int?, Boolean> {
    if (el == null || el.isJsonNull) return null to false
    val obj = el.obj()
    val rawVal = (obj?.get("value") ?: el).real() ?: return null to false
    val unit = obj?.get("unit").number() ?: blockUnit
    val unitText = (obj?.get("unit") ?: el).text()?.lowercase()
    val isKpa = unitText == "kpa" || unit == 1
    val isBar = unitText == "bar" || unit == 2
    if (!isKpa && rawVal == 255.0) return null to true
    if (rawVal <= 0.0) return null to false
    val psi = when {
        isKpa || (unit == null && rawVal in 121.0..450.0) -> kotlin.math.round(rawVal * 0.1450377).toInt()
        isBar || (unit == null && rawVal in 0.5..6.0) -> kotlin.math.round(rawVal * 14.50377).toInt()
        rawVal in 10.0..120.0 -> kotlin.math.round(rawVal).toInt()
        else -> null
    }
    return psi?.takeIf { it in 10..120 } to false
}

private fun ReadResponse.payload(): JsonObject {
    when (code) {
        401, 403 -> throw ReadException(ReadFailure.AUTHORIZATION)
        429 -> throw ReadException(ReadFailure.THROTTLED)
        200 -> Unit
        else -> throw ReadException(ReadFailure.UNAVAILABLE)
    }
    val root = try {
        JsonParser.parseString(body).obj() ?: invalid()
    } catch (_: com.google.gson.JsonParseException) { invalid() }
    if (root.has("error") || (root.has("errorCode") &&
        root["errorCode"].scalar()?.asString !in setOf("0", "200"))) invalid()
    return root
}

fun vehicleKey(account: String, vin: String): String =
    java.security.MessageDigest.getInstance("SHA-256")
        .digest((account.trim().lowercase() + ":" + vin.uppercase()).toByteArray())
        .joinToString("") { "%02x".format(it) }

class UsGarage(private val reads: UsReads, private val account: String = UUID.randomUUID().toString()) : StatusSource, AutoCloseable {
    private class Binding(val vehicle: Vehicle, val registration: String, val vin: String, val generation: Int)
    private var bindings: List<Binding>? = null
    private var closed = false
    private var reportedVehicle: String? = null

    /** Enrollment can contain several vehicles. Only a verified status binds a command session. */
    fun isBoundTo(id: String) = !closed && reportedVehicle == id
    fun physicalId(id: String): String? = bindings?.singleOrNull { it.vehicle.id == id }?.let {
        vehicleKey("physical-us", it.vin)
    }

    private fun <T> read(block: () -> T): T {
        if (closed) throw ReadException(ReadFailure.CLOSED)
        try {
            return block()
        } catch (failure: ReadException) {
            close()
            throw failure
        } catch (_: java.io.IOException) {
            close()
            throw ReadException(ReadFailure.UNAVAILABLE)
        }
    }

    override fun vehicles(): List<Vehicle> = read {
        val fleet = bindings ?: run {
            val rows = reads.enrollment().payload()["enrolledVehicleDetails"].array() ?: invalid()
            val registrations = mutableSetOf<String>()
            val vins = mutableSetOf<String>()
            rows.mapNotNull { row ->
                val details = row.obj()?.get("vehicleDetails").obj() ?: invalid()
                if (details["enrollmentStatus"].text()?.trim()?.uppercase() in setOf("CANCELED", "CANCELLED")) return@mapNotNull null
                val reg = details["regid"].text() ?: invalid()
                val vin = details["vin"].text()?.takeIf { it.matches(Regex("[A-Za-z0-9]{17}")) } ?: invalid()
                val generation = details["vehicleGeneration"].number()?.takeIf { it > 0 } ?: invalid()
                if (!registrations.add(reg) || !vins.add(vin.uppercase())) invalid()
                val label = details["modelCode"].text() ?: "Genesis"
                val odometer = details["odometer"].real()?.takeIf { it > 0.0 && it <= 2_000_000.0 }
                val vehicle = Vehicle(vehicleKey(account, vin), "$label · ••••${vin.takeLast(4)}", odometer)
                Binding(vehicle, reg, vin, generation)
            }.also { bindings = it }
        }
        fleet.map { it.vehicle }
    }

    override fun cachedStatus(id: String): Report? = status(id, false)

    fun status(id: String, live: Boolean): Report? = read {
        val selected = bindings?.singleOrNull { it.vehicle.id == id } ?: return@read null
        val root = if (live) reads.liveStatus(selected.registration, selected.vin, selected.generation).payload()
            else reads.cachedStatus(selected.registration, selected.vin, selected.generation).payload()
        val status = root["vehicleStatus"].obj() ?: invalid()
        for (part in listOf(root, status)) {
            if (part.has("vin") && part["vin"].text() != selected.vin) invalid()
            if (part.has("regid") && part["regid"].text() != selected.registration) invalid()
        }
        val ev = status["evStatus"].obj()
        val ranges = ev?.get("drvDistance").array()?.firstOrNull().obj()?.get("rangeByFuel").obj()
        fun milesOf(field: JsonElement?) = field.obj()?.takeIf { it["unit"].number() == 3 }?.get("value").number()
        val evMiles = milesOf(ranges?.get("evModeRange"))
        val gasMiles = milesOf(ranges?.get("gasModeRange"))
        val totalMiles = milesOf(ranges?.get("totalAvailableRange"))
        val dte = milesOf(status["dte"])
        val iceMiles = gasMiles ?: dte?.takeIf { evMiles == null && totalMiles == null }
        val miles = evMiles ?: dte ?: totalMiles ?: gasMiles

        val time = try { status["dateTime"].text()?.let(Instant::parse) }
            catch (_: DateTimeParseException) { null }
        val airTemp = status["airTemp"].obj()?.takeIf { it["unit"].number() == 1 }
            ?.get("value").number()?.takeIf { it in 60..85 }
        val steerHeat = status["steerWheelHeat"].flagOrNum()
        val mirrorHeat = status["sideMirrorHeat"].flagOrNum()
        val rearHeat = status["sideBackWindowHeat"].flagOrNum()
        val combinedRear = when {
            mirrorHeat == true || rearHeat == true -> true
            mirrorHeat == false && rearHeat == false -> false
            else -> mirrorHeat ?: rearHeat
        }

        // EV Charging telemetry
        val charging = ev?.get("batteryCharge").flag()
        val pluginRaw = ev?.get("batteryPlugin").number()
        val pluggedIn = pluginRaw?.let { it > 0 } ?: ev?.get("batteryPlugin").flag()
        val chargePlugType = pluginRaw?.takeIf { it > 0 }
        var acLimit: Int? = null
        var dcLimit: Int? = null
        ev?.get("reservChargeInfos").obj()?.get("targetSOClist").array()?.forEach { el ->
            val item = el.obj() ?: return@forEach
            val plug = item["plugType"].number()
            val soc = item["targetSOClevel"].number()?.takeIf { it in 50..100 }
            if (plug == 1 && soc != null) acLimit = soc
            if (plug == 0 && soc != null) dcLimit = soc
        }
        val rt2 = ev?.get("remainTime2").obj()
        val remainMin = rt2?.get("atc").obj()?.get("value").number()?.takeIf { it > 0 }
        val estDcMin = rt2?.get("etc1").obj()?.get("value").number()?.takeIf { it > 0 }
        val estL2Min = (rt2?.get("etc3").obj()?.get("value").number()
            ?: rt2?.get("etc2").obj()?.get("value").number())?.takeIf { it > 0 }

        // Tires (255 = Genesis sentinel for no reading; supports PSI ints/floats, kPa, bar & lamp-only models)
        val tp = status["tirePressure"].obj()
        val tpUnit = tp?.get("unit").number() ?: tp?.get("tirePressureUnit").number()
        val tireKeyGroups = listOf(
            listOf("tirePressureFrontLeft", "frontLeft", "tirePressureFL"),
            listOf("tirePressureFrontRight", "frontRight", "tirePressureFR"),
            listOf("tirePressureRearLeft", "rearLeft", "tirePressureRL"),
            listOf("tirePressureRearRight", "rearRight", "tirePressureRR")
        )
        var sawSentinel255 = false
        val tirePsi = tireKeyGroups.map { keys ->
            val raw = keys.firstNotNullOfOrNull { k -> tp?.get(k)?.takeUnless { it.isJsonNull } }
            val (psi, is255) = parseTireReading(raw, tpUnit)
            if (is255) sawSentinel255 = true
            psi
        }

        val tl = status["tirePressureLamp"].obj()
        val lampAll = (tl?.get("tirePressureWarningLampAll") ?: tl?.get("tirePressureLampAll")).flagOrNum()
        val lampKeyGroups = listOf(
            listOf("tirePressureWarningLampFrontLeft", "tirePressureLampFL", "frontLeft"),
            listOf("tirePressureWarningLampFrontRight", "tirePressureLampFR", "frontRight"),
            listOf("tirePressureWarningLampRearLeft", "tirePressureLampRL", "rearLeft"),
            listOf("tirePressureWarningLampRearRight", "tirePressureLampRR", "rearRight")
        )
        val individualLamps = lampKeyGroups.map { keys ->
            keys.firstNotNullOfOrNull { k -> tl?.get(k)?.flagOrNum() }
        }
        val tireLampKnown = individualLamps.map { lamp -> lamp != null || lampAll != null }
        val anyIndividualLamp = individualLamps.any { it != null }
        val tireWarnings = individualLamps.mapIndexed { i, lamp ->
            val warnFlag = lamp == true || (!anyIndividualLamp && lampAll == true)
            val lowPsi = tirePsi[i]?.let { it < 33 } == true
            warnFlag || lowPsi
        }
        val extraTpmsKeys = status["tpmsMeta"].obj()?.get("keys").array()
            ?.mapNotNull { it.text() }
            ?.filter { it !in setOf("tirePressure", "tirePressureLamp") }
            .orEmpty()
        val tpmsSummary = when {
            tirePsi.all { it != null } -> "PSI"
            tirePsi.any { it != null } -> "PSI (partial)"
            sawSentinel255 -> "Parked (255)"
            tireLampKnown.any { it } -> if (extraTpmsKeys.isNotEmpty()) "Lamps + ${extraTpmsKeys.first()}" else "Lamps only"
            extraTpmsKeys.isNotEmpty() -> "Keys: ${extraTpmsKeys.joinToString(",")}"
            else -> null
        }

        // Windows & Openings
        val win = status["windowOpen"].obj()
        val windowsOpen = openWindowFlags { key -> win?.get(key).scalar()?.asString }
        val doors = status["doorOpen"].obj()
        val doorsOpen = listOf("frontLeft", "frontRight", "backLeft", "backRight").map { key ->
            doors?.get(key).flagOrNum() == true
        }

        // Passive vehicle location coordinates
        val coord = status["vehicleLocation"].obj()?.get("coord").obj()
        val lat = coord?.get("lat").real()?.takeIf { it in -90.0..90.0 }
        val lon = coord?.get("lon").real()?.takeIf { it in -180.0..180.0 }
        val validCoords = lat != null && lon != null && !(lat == 0.0 && lon == 0.0)

        Report(
            vehicleId = id,
            observed = time,
            battery = ev?.get("batteryStatus").number()?.takeIf { it <= 100 },
            rangeMiles = miles, electricRangeMiles = evMiles, fuelRangeMiles = iceMiles,
            combinedRangeMiles = totalMiles,
            locked = status["doorLock"].flag(),
            climateOn = status["airCtrlOn"].flag(),
            seats = listOf("drv", "ast", "rl", "rr").map { position ->
                status["seatHeaterVentInfo"].obj()?.get("${position}SeatHeatState").number()
            },
            targetTempF = airTemp,
            defrostOn = status["defrost"].flag(),
            steeringWheelHeatOn = steerHeat,
            rearMirrorHeatOn = combinedRear,
            charging = charging,
            pluggedIn = pluggedIn,
            chargePlugType = chargePlugType,
            acChargeLimit = acLimit,
            dcChargeLimit = dcLimit,
            chargeRemainMin = remainMin,
            chargeEstL2Min = estL2Min,
            chargeEstDcMin = estDcMin,
            fuelLevel = status["fuelLevel"].number()?.takeIf { it <= 100 },
            // Neither transmission condition nor ignition establishes motion.
            driving = null,
            battery12v = status["battery"].obj()?.get("batSoc").number()?.takeIf { it <= 100 },
            tirePsi = tirePsi,
            tireWarnings = tireWarnings,
            tireLampKnown = tireLampKnown,
            tpmsSummary = tpmsSummary,
            windowsOpen = windowsOpen,
            doorsOpen = doorsOpen,
            trunkOpen = status["trunkOpen"].flagOrNum(),
            hoodOpen = status["hoodOpen"].flagOrNum(),
            washerFluidLow = status["washerFluidStatus"].flagOrNum(),
            brakeFluidWarning = status["breakOilStatus"].flagOrNum(),
            keyFobLow = status["smartKeyBatteryWarning"].flagOrNum(),
            locationHdop = if (validCoords) status["vehicleLocation"].obj()?.get("hdop").real()
                ?.takeIf { it.isFinite() && it > 0.0 } else null,
            locationObserved = if (validCoords) runCatching {
                status["vehicleLocation"].obj()?.get("observed").text()?.let(Instant::parse)
            }.getOrNull() else null,
            lat = if (validCoords) lat else null,
            lon = if (validCoords) lon else null,
            odometerMiles = status["odometer"].real()?.takeIf { it > 0.0 && it <= 2_000_000.0 }
                ?: selected.vehicle.odometerMiles
        ).also { reportedVehicle = id }
    }

    override fun close() {
        if (!closed) {
            closed = true
            reportedVehicle = null
            bindings = null
            reads.close()
        }
    }
}
