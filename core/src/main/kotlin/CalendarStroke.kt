package org.opengenesis.core

import kotlin.math.floor

/** Coordinates are in cells. Split at every grid line, ignoring corner-only contact. */
class CalendarStroke(private val columns: Int, private val rows: Int, val selecting: Boolean) {
    private val visited = BooleanArray(columns * rows)
    private val cuts = ArrayList<Float>(columns + rows + 4)

    fun trace(x: Float, y: Float, endX: Float, endY: Float, paint: (Int) -> Unit) {
        fun visit(t: Float) {
            val col = floor(x + (endX - x) * t).toInt()
            val row = floor(y + (endY - y) * t).toInt()
            if (col !in 0 until columns || row !in 0 until rows) return
            val cell = row * columns + col
            if (!visited[cell]) {
                visited[cell] = true
                paint(cell)
            }
        }
        fun crossings(start: Float, end: Float, count: Int) {
            if (start == end) return
            for (line in 0..count) {
                val t = (line - start) / (end - start)
                if (t > 0 && t < 1) cuts.add(t)
            }
        }
        cuts.clear()
        cuts.add(0f)
        crossings(x, endX, columns)
        crossings(y, endY, rows)
        cuts.add(1f)
        cuts.sort()
        visit(0f)
        for (i in 1 until cuts.size) {
            if (cuts[i] > cuts[i - 1]) visit((cuts[i] + cuts[i - 1]) / 2)
        }
        visit(1f)
    }
}
