package com.blackblast.agent.engine

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure calibration math for the three control points:
 *  A = centre of the top-left board cell,
 *  B = centre of the bottom-right board cell,
 *  C = centre of the piece tray.
 *
 * The mapping is screen-rotation aware because the caller stores the rotation
 * the points were captured with.
 */
data class Calibration(
    val ax: Float,
    val ay: Float,
    val bx: Float,
    val by: Float,
    val cx: Float,
    val cy: Float,
    val screenWidth: Int,
    val screenHeight: Int,
    val rotation: Int,
) {
    /** Cell size in pixels derived from the A/B distance over 7 cell gaps. */
    val cellSize: Float
        get() {
            val dx = abs(bx - ax) / 7f
            val dy = abs(by - ay) / 7f
            return (dx + dy) / 2f
        }

    /** Centre of the cell at (row, col). */
    fun cellCenter(row: Int, col: Int): Pair<Float, Float> =
        ax + col * cellSize to ay + row * cellSize

    /** Centre of tray slot [slot] (0..2). */
    fun trayCenter(slot: Int): Pair<Float, Float> =
        cx + (slot - 1) * cellSize * 3.4f to cy

    fun isValid(): Boolean {
        if (screenWidth <= 0 || screenHeight <= 0) return false
        val cell = cellSize
        if (cell < 20f || cell > 400f) return false
        if (ax < 0 || ay < 0 || bx > screenWidth || by > screenHeight) return false
        if (ax >= bx || ay >= by) return false
        if (cx < 0 || cy < 0 || cx > screenWidth || cy > screenHeight) return false
        // Tray must sit below the board.
        if (cy <= by) return false
        return true
    }

    fun describe(): String =
        "cell=%.1fpx A=(%.0f,%.0f) B=(%.0f,%.0f) C=(%.0f,%.0f)"
            .format(cellSize, ax, ay, bx, by, cx, cy)

    companion object {
        fun distance(x1: Float, y1: Float, x2: Float, y2: Float): Float =
            hypot(x2 - x1, y2 - y1)
    }
}
