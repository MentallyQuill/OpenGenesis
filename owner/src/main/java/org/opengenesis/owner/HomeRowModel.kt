package org.opengenesis.owner

import org.opengenesis.core.Remote

internal data class HomeControlSpec(
    val id: String,
    val label: String,
    val shortLabel: String,
    val group: String,
    val command: Remote? = null
)

internal val DEFAULT_HOME_CONTROLS = listOf("lock", "unlock", "climate")
internal const val ROW_BREAK = "|"

internal val HOME_CONTROL_SPEC_MAP = listOf(
    HomeControlSpec("lock", "Lock", "Lock", "Vehicle", Remote.LOCK),
    HomeControlSpec("unlock", "Unlock", "Unlock", "Vehicle", Remote.UNLOCK),
    HomeControlSpec("lights", "Flash lights", "Lights", "Vehicle", Remote.LIGHTS),
    HomeControlSpec("horn", "Horn & lights", "Horn", "Vehicle", Remote.HORN_LIGHTS),
    HomeControlSpec("climate", "Climate", "Climate", "Climate"),
    HomeControlSpec("start", "Climate start", "Start", "Climate", Remote.START),
    HomeControlSpec("stop", "Climate stop", "Stop", "Climate", Remote.STOP),
    HomeControlSpec("locate", "Locate", "Locate", "Location & security"),
    HomeControlSpec("navigate", "Navigate", "Navigate", "Location & security"),
    HomeControlSpec("capture", "Capture 360°", "360°", "Location & security"),
    HomeControlSpec("charge", "Charge", "Charge", "Charging"),
    HomeControlSpec("charge_start", "Charge start", "Start", "Charging", Remote.CHARGE_START),
    HomeControlSpec("charge_stop", "Charge stop", "Stop", "Charging", Remote.CHARGE_STOP),
    HomeControlSpec("boost", "Trip Boost", "Boost", "Charging"),
    HomeControlSpec("efficiency", "Efficiency", "Efficiency", "Shortcuts"),
    HomeControlSpec("activity", "Activity", "Activity", "Shortcuts"),
    HomeControlSpec("telemetry", "Telemetry", "Telemetry", "Shortcuts")
).associateBy { it.id }

internal fun homeCatalog(controls: Controls) = HOME_CONTROL_SPEC_MAP.filterValues { spec ->
    when (spec.id) {
        "climate" -> controls.permits(Remote.START)
        "charge" -> controls.permits(Remote.CHARGE_START)
        "boost" -> controls.permits(Remote.CHARGE_START) && controls.limits
        "locate", "navigate" -> controls.supported && controls.service == Service.GENESIS && controls.location
        "capture" -> controls.supported && controls.service == Service.GENESIS && controls.camera
        "efficiency" -> controls.rangeDestination() != SubScreen.EFFICIENCY
        else -> spec.command?.let(controls::permits) ?: true
    }
}

// Retain the original comma-separated preferences. Only explicit row boundaries persist.
internal fun normalizeRows(raw: List<String>, allowed: Set<String> = HOME_CONTROL_SPEC_MAP.keys): List<String> {
    val seen = mutableSetOf<String>()
    return buildList {
        var split = false
        for (item in raw) {
            val id = item.trim().lowercase()
            if (id == ROW_BREAK) split = isNotEmpty()
            else if (id in allowed && seen.add(id)) {
                if (split) add(ROW_BREAK)
                split = false
                add(id)
            }
        }
    }
}

internal fun sanitizeHomeControls(raw: List<String>) = normalizeRows(raw).ifEmpty { DEFAULT_HOME_CONTROLS }

internal fun effectiveHomeControls(saved: List<String>, controls: Controls): List<String> {
    val allowed = homeCatalog(controls).keys
    return normalizeRows(saved, allowed).ifEmpty {
        DEFAULT_HOME_CONTROLS.filter { it in allowed }.ifEmpty { listOf("activity") }
    }
}

internal fun homeControlsSummary(saved: List<String>, controls: Controls): String {
    val ids = effectiveHomeControls(saved, controls).filterNot { it == ROW_BREAK }
    return if (ids.size > 3) "${ids.size} buttons" else ids.joinToString(" · ") { HOME_CONTROL_SPEC_MAP.getValue(it).label }
}

internal const val HOME_GAP_DP = 6
private const val MIN_BUTTON_DP = 52
internal fun homeCapacity(width: Float) =
    ((width + HOME_GAP_DP) / (MIN_BUTTON_DP + HOME_GAP_DP)).toInt().coerceAtLeast(1)

internal fun homeRows(items: List<String>, capacity: Int): List<List<String>> {
    val rows = mutableListOf<MutableList<String>>()
    var newRow = true
    for (id in items) {
        if (id == ROW_BREAK) newRow = true
        else {
            if (newRow || rows.last().size == capacity) rows.add(mutableListOf())
            rows.last().add(id)
            newRow = false
        }
    }
    return rows
}

// Insert at a boundary in the original layout. Normalize only after moving to preserve row intent.
internal fun moveHomeControl(items: List<String>, id: String, boundary: Int): List<String> {
    val before = items.take(boundary).filterNot { it == id }
    val after = items.drop(boundary).filterNot { it == id }
    return normalizeRows(before + id + after)
}

internal fun homeCommand(id: String, climateActive: Boolean, charging: Boolean) = when (id) {
    "climate" -> if (climateActive) Remote.STOP else Remote.START
    "charge" -> if (charging) Remote.CHARGE_STOP else Remote.CHARGE_START
    else -> HOME_CONTROL_SPEC_MAP[id]?.command
}


internal fun homeLibraryColumns(width: Float, scale: Float) =
    ((width + 6) / (94 * scale.coerceAtLeast(1f) + 6)).toInt().coerceIn(2, 6)

internal fun homeIcon(id: String, active: Boolean, pins: List<String>) = when {
    id == "climate" && active && "stop" !in pins -> "stop"
    id == "charge" && active && "charge_stop" !in pins -> "charge_stop"
    else -> id
}

internal fun homeTileLabel(id: String, widthSp: Float): String {
    val spec = HOME_CONTROL_SPEC_MAP.getValue(id)
    val required = when (id) {
        "start", "stop", "charge_start", "charge_stop" -> 84
        else -> 100
    }
    return if (widthSp >= required) spec.label else spec.shortLabel
}

// Resolve against the unchanged draft, even while its preview is moving.
internal fun homeBoundary(items: List<String>, row: List<String>, fraction: Float): Int {
    val index = (fraction.coerceIn(0f, 1f) * row.size + .5f).toInt()
    return items.indexOf(row.first()) + index
}

internal fun appendHomeControl(items: List<String>, id: String, newRow: Boolean) =
    normalizeRows((items - id) + (if (newRow) listOf(ROW_BREAK) else emptyList()) + id)

// A drop refers to a position in the unchanged draft. Null means release outside the workspace.
internal sealed interface HomeDrop {
    data class Slot(val row: Int, val boundary: Int) : HomeDrop
    data object NewRow : HomeDrop
}

internal fun applyHomeDrop(items: List<String>, id: String, drop: HomeDrop?): List<String> =
    when (drop) {
        null -> items
        HomeDrop.NewRow -> appendHomeControl(items, id, true)
        is HomeDrop.Slot -> moveHomeControl(items, id, drop.boundary)
    }

// Only the hovered row changes visually. The source remains mounted for the entire gesture.
internal fun previewHomeRow(
    items: List<String>, row: List<String>, moving: String?, target: HomeDrop.Slot?
): List<String> {
    if (moving == null || target == null) return row
    val slot = (target.boundary - items.indexOf(row.first())).coerceIn(0, row.size)
    val source = row.indexOf(moving)
    return (row - moving).toMutableList().apply {
        add(if (source in 0 until slot) slot - 1 else slot, moving)
    }
}

// Signed rows per second, with a gentle start at the inner edge of the scroll zone.
internal fun homeEdgeSpeed(y: Float, height: Float, stride: Float): Float {
    if (height <= 0 || stride <= 0 || y !in 0f..height) return 0f
    val edge = minOf(stride * .4f, height / 3)
    val depth = (1f - minOf(y, height - y) / edge).coerceIn(0f, 1f)
    return (if (y < height / 2) -4f else 4f) * depth * depth
}
