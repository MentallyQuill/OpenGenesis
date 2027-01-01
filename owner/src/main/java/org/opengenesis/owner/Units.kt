package org.opengenesis.owner

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

internal enum class UnitRegion(val id: String, val label: String) {
    US("US", "US"),
    CA("CA", "Canada"),
    EU("EU", "Europe"),
    CUSTOM("CUSTOM", "Custom");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: US
    }
}

internal enum class DistUnit(val id: String, val symbol: String) {
    MI("mi", "mi"),
    KM("km", "km");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: MI
    }
}

internal enum class TempUnit(val id: String, val symbol: String) {
    F("F", "°F"),
    C("C", "°C");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: F
    }
}

internal enum class PressureUnit(val id: String, val symbol: String) {
    PSI("psi", "psi"),
    KPA("kpa", "kPa"),
    BAR("bar", "bar");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: PSI
    }
}

internal enum class EvEffUnit(val id: String, val symbol: String) {
    MI_KWH("mi_kwh", "mi/kWh"),
    WH_MI("wh_mi", "Wh/mi"),
    KWH_100KM("kwh_100km", "kWh/100km"),
    KM_KWH("km_kwh", "km/kWh");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: MI_KWH
    }
}

internal enum class IceEffUnit(val id: String, val symbol: String) {
    MPG("mpg", "MPG"),
    L_100KM("l_100km", "L/100km");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: MPG
    }
}

internal data class UnitPrefs(
    val dist: DistUnit = DistUnit.MI,
    val temp: TempUnit = TempUnit.F,
    val pressure: PressureUnit = PressureUnit.PSI,
    val evEff: EvEffUnit = EvEffUnit.MI_KWH,
    val iceEff: IceEffUnit = IceEffUnit.MPG
) {
    fun detectedRegion(): UnitRegion = when {
        this == forRegion(UnitRegion.US) -> UnitRegion.US
        this == forRegion(UnitRegion.CA) -> UnitRegion.CA
        this == forRegion(UnitRegion.EU) -> UnitRegion.EU
        else -> UnitRegion.CUSTOM
    }

    fun effUnitSymbol(isEv: Boolean): String = if (isEv) evEff.symbol else iceEff.symbol

    fun isLowerBetterEff(isEv: Boolean): Boolean =
        if (isEv) evEff == EvEffUnit.WH_MI || evEff == EvEffUnit.KWH_100KM
        else iceEff == IceEffUnit.L_100KM

    fun distValue(miles: Number): Int {
        val m = miles.toDouble()
        return if (dist == DistUnit.KM) (m * 1.60934).roundToInt() else m.roundToInt()
    }

    fun formatDist(miles: Number): String = "${distValue(miles)} ${dist.symbol}"

    fun formatOdometer(miles: Double): String {
        val value = distValue(miles)
        val formatted = NumberFormat.getIntegerInstance(Locale.US).format(value)
        return "$formatted ${dist.symbol}"
    }

    fun tempNumber(tempF: Int): String = if (temp == TempUnit.C) {
        val c = ((tempF - 32.0) * 5.0 / 9.0)
        val half = (c * 2.0).roundToInt() / 2.0
        if (half % 1.0 == 0.0) half.roundToInt().toString()
        else String.format(Locale.US, "%.1f", half)
    } else tempF.toString()

    private fun endpoint(tempF: Int) = when (tempF) {
        62 -> "LO"
        82 -> "HI"
        else -> null
    }

    fun formatTemp(tempF: Int): String = endpoint(tempF) ?: "${tempNumber(tempF)}°"

    fun formatTempWithUnit(tempF: Int): String = endpoint(tempF) ?: numericTemp(tempF)

    fun numericTemp(tempF: Int): String = "${tempNumber(tempF)}${temp.symbol}"

    fun formatPressure(psi: Int): Pair<String, String> = when (pressure) {
        PressureUnit.PSI -> psi.toString() to "psi"
        PressureUnit.KPA -> (psi * 6.89476).roundToInt().toString() to "kPa"
        PressureUnit.BAR -> String.format(Locale.US, "%.1f", psi * 0.0689476) to "bar"
    }

    fun convertEff(baseEff: Double, isEv: Boolean): Double {
        val safe = baseEff.coerceAtLeast(0.05)
        return if (isEv) {
            when (evEff) {
                EvEffUnit.MI_KWH -> safe
                EvEffUnit.WH_MI -> 1000.0 / safe
                EvEffUnit.KWH_100KM -> 62.1371 / safe
                EvEffUnit.KM_KWH -> safe * 1.60934
            }
        } else {
            when (iceEff) {
                IceEffUnit.MPG -> safe
                IceEffUnit.L_100KM -> 235.215 / safe
            }
        }
    }

    fun formatEffNumber(displayValue: Double, isEv: Boolean): String =
        if (isEv && evEff == EvEffUnit.WH_MI) displayValue.roundToInt().toString()
        else String.format(Locale.US, "%.1f", displayValue)

    fun formatBaseEff(baseEff: Double, isEv: Boolean): String =
        formatEffNumber(convertEff(baseEff, isEv), isEv)

    fun formatCapacity(capacity: Double, isEv: Boolean): String = when {
        isEv -> String.format(Locale.US, "%.1f kWh", capacity)
        dist == DistUnit.KM || iceEff == IceEffUnit.L_100KM ->
            String.format(Locale.US, "%.1f L", capacity * 3.78541)
        else -> String.format(Locale.US, "%.1f gal", capacity)
    }

    fun formatEnergyUsed(energyBase: Double, isEv: Boolean): String = when {
        isEv -> String.format(Locale.US, "%.1f kWh", energyBase)
        dist == DistUnit.KM || iceEff == IceEffUnit.L_100KM ->
            String.format(Locale.US, "%.1f L", energyBase * 3.78541)
        else -> String.format(Locale.US, "%.1f gal", energyBase)
    }

    fun cycleEfficiencyUnit(isEv: Boolean): UnitPrefs = if (isEv) {
        val list = EvEffUnit.entries
        val next = list[(list.indexOf(evEff) + 1) % list.size]
        copy(evEff = next)
    } else {
        copy(iceEff = if (iceEff == IceEffUnit.MPG) IceEffUnit.L_100KM else IceEffUnit.MPG)
    }

    fun summaryLine(isEv: Boolean): String {
        val regLabel = detectedRegion().label
        return "$regLabel · ${dist.symbol} · ${temp.symbol} · ${pressure.symbol} · ${effUnitSymbol(isEv)}"
    }

    companion object {
        fun forRegion(region: UnitRegion): UnitPrefs = when (region) {
            UnitRegion.US, UnitRegion.CUSTOM -> UnitPrefs(
                dist = DistUnit.MI,
                temp = TempUnit.F,
                pressure = PressureUnit.PSI,
                evEff = EvEffUnit.MI_KWH,
                iceEff = IceEffUnit.MPG
            )
            UnitRegion.CA -> UnitPrefs(
                dist = DistUnit.KM,
                temp = TempUnit.C,
                pressure = PressureUnit.KPA,
                evEff = EvEffUnit.KWH_100KM,
                iceEff = IceEffUnit.L_100KM
            )
            UnitRegion.EU -> UnitPrefs(
                dist = DistUnit.KM,
                temp = TempUnit.C,
                pressure = PressureUnit.BAR,
                evEff = EvEffUnit.KWH_100KM,
                iceEff = IceEffUnit.L_100KM
            )
        }
    }
}

internal val LocalUnits = compositionLocalOf { UnitPrefs() }

@Composable
internal fun UnitsScreen(
    d: Dashboard,
    units: UnitPrefs,
    onUpdateUnits: (UnitPrefs) -> Unit,
    onBack: () -> Unit
) {
    val appearance = LocalAppearance.current
    val accent = appearance.accent
    val isEv = d.controls.ev
    val detected = units.detectedRegion()
    val sampleRange = d.report.rangeMiles ?: 178
    val sampleTemp = d.climate.temperature
    val sampleTire = units.formatPressure(d.report.tirePsi.firstOrNull { it != null } ?: 36)
    val sampleEff = units.formatBaseEff(if (isEv) 3.2 else 24.8, isEv)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(
            title = "Units & Region",
            onBack = onBack,
            trailing = {
                Box(
                    modifier = Modifier
                        .clip(TrackRadius)
                        .clickable { onUpdateUnits(UnitPrefs.forRegion(UnitRegion.US)) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("US", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        )

        // Regional Preset Card (US | Canada | Europe) + Live Preview Strip
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("REGION PRESET", color = Titanium, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (detected == UnitRegion.CUSTOM) "Custom mix" else detected.label,
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LuxSegmentedControl(
                    items = listOf(
                        UnitRegion.US to "US",
                        UnitRegion.CA to "Canada",
                        UnitRegion.EU to "Europe"
                    ),
                    selected = detected,
                    onSelect = { onUpdateUnits(UnitPrefs.forRegion(it)) },
                    modifier = Modifier.fillMaxWidth(),
                    height = 34.dp
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UnitPreviewPill("Range", units.formatDist(sampleRange), Platinum, Modifier.weight(1f))
                    UnitPreviewPill("Cabin", units.formatTempWithUnit(sampleTemp), Platinum, Modifier.weight(1f))
                    UnitPreviewPill("Tires", "${sampleTire.first} ${sampleTire.second}", Platinum, Modifier.weight(1f))
                    UnitPreviewPill("Eff.", sampleEff, accent, Modifier.weight(1f))
                }
            }
        }

        // Individual Unit Overrides
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "INDIVIDUAL UNITS",
                color = Titanium,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luxCardSurface(appearance)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Distance & Odometer", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    LuxSegmentedControl(
                        items = listOf(DistUnit.MI to "Miles (mi)", DistUnit.KM to "Kilometers (km)"),
                        selected = units.dist,
                        onSelect = { onUpdateUnits(units.copy(dist = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 32.dp
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Temperature", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    LuxSegmentedControl(
                        items = listOf(TempUnit.F to "Fahrenheit (°F)", TempUnit.C to "Celsius (°C)"),
                        selected = units.temp,
                        onSelect = { onUpdateUnits(units.copy(temp = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 32.dp
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tire Pressure", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    LuxSegmentedControl(
                        items = listOf(
                            PressureUnit.PSI to "psi",
                            PressureUnit.KPA to "kPa",
                            PressureUnit.BAR to "bar"
                        ),
                        selected = units.pressure,
                        onSelect = { onUpdateUnits(units.copy(pressure = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 32.dp
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("EV Efficiency", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xB808090B))
                            .padding(3.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf(
                            listOf(EvEffUnit.MI_KWH, EvEffUnit.WH_MI),
                            listOf(EvEffUnit.KWH_100KM, EvEffUnit.KM_KWH)
                        ).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                pair.forEach { opt ->
                                    val sel = units.evEff == opt
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (sel) accent else Color.Transparent)
                                            .clickable { onUpdateUnits(units.copy(evEff = opt)) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            opt.symbol,
                                            color = if (sel) appearance.accentForeground else Titanium,
                                            fontSize = 12.sp,
                                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Gas Fuel Economy", color = Platinum, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    LuxSegmentedControl(
                        items = listOf(IceEffUnit.MPG to "MPG (US)", IceEffUnit.L_100KM to "L/100km"),
                        selected = units.iceEff,
                        onSelect = { onUpdateUnits(units.copy(iceEff = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 32.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun UnitPreviewPill(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0x9E08090C))
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = Titanium, fontSize = 10.sp, maxLines = 1)
        Text(
            value,
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}
