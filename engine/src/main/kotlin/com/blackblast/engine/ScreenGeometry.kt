package com.blackblast.engine

import kotlin.math.abs
import kotlin.math.hypot

/** One registered tray-slot centre in screen pixels. */
data class TrayPoint(val x: Float, val y: Float)

/**
 * The three tray-slot centres the user registered on the real game screen,
 * together with the screen metrics and rotation they were captured with.
 *
 * Validation is deliberately tolerant: three distinct on-screen points in the
 * lower part of the screen are accepted. Nothing is rejected for reasons the
 * user cannot control (board geometry is detected automatically instead).
 */
data class TraySlotCenters(
    val p1: TrayPoint,
    val p2: TrayPoint,
    val p3: TrayPoint,
    val screenW: Int,
    val screenH: Int,
    val rotation: Int,
) {
    val points: List<TrayPoint> get() = listOf(p1, p2, p3)

    fun isValid(): Boolean {
        if (screenW <= 0 || screenH <= 0) return false
        for (p in points) {
            if (p.x < 0 || p.y < 0 || p.x > screenW || p.y > screenH) return false
        }
        // Points must be distinct enough to be three different slots.
        return hypot(p1.x - p2.x, p1.y - p2.y) > 30f &&
            hypot(p2.x - p3.x, p2.y - p3.y) > 30f &&
            hypot(p1.x - p3.x, p1.y - p3.y) > 30f
    }

    /** Average slot spacing in pixels (used for diagnostics only). */
    fun averageSpacing(): Float {
        val a = hypot(p1.x - p2.x, p1.y - p2.y)
        val b = hypot(p2.x - p3.x, p2.y - p3.y)
        return (a + b) / 2f
    }

    fun describe(): String =
        "S1=(%.0f,%.0f) S2=(%.0f,%.0f) S3=(%.0f,%.0f) rot=%d"
            .format(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y, rotation)

    /**
     * Validates the stored geometry against the current screen. A change of
     * rotation invalidates the points; a small size drift is tolerated.
     */
    fun matchesCurrent(currentW: Int, currentH: Int, currentRotation: Int): Boolean =
        currentRotation == rotation &&
            abs(currentW - screenW) <= screenW * 0.05 &&
            abs(currentH - screenH) <= screenH * 0.05
}

/** Axis-aligned board rectangle detected (or configured) in screen pixels. */
data class BoardRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val cellSize: Float get() = width / Bitboard.SIZE

    fun cellCenter(row: Int, col: Int): Pair<Float, Float> =
        left + (col + 0.5f) * cellSize to top + (row + 0.5f) * cellSize

    fun isPlausible(screenW: Int, screenH: Int): Boolean {
        if (width < screenW * 0.4f || width > screenW * 1.02f) return false
        if (height < screenH * 0.2f || height > screenH * 0.8f) return false
        val aspect = width / height
        return aspect in 0.8f..1.25f
    }
}

/**
 * Automatic board detection from a screenshot sampler.
 *
 * Block Blast renders the board as a large dark navy area (with bright pieces
 * inside) that is clearly darker than the page background. The detector uses
 * row/column projections of "board content" pixels:
 *   content = very dark (empty cells / board background) or very bright
 *   (piece blocks); the medium-bright page background is excluded.
 */
object BoardLocator {

    private const val MIN_ROW_COVER = 0.55f
    private const val MIN_COL_COVER = 0.60f

    /**
     * Detects the board rectangle. [sampler] returns an ARGB pixel for
     * normalised coordinates (0..1) or null outside the bitmap.
     */
    fun detect(screenW: Int, screenH: Int, sampler: (nx: Float, ny: Float) -> Int?): BoardRect? {
        if (screenW <= 0 || screenH <= 0) return null

        // Downsampled projection grid over the plausible board band.
        val cols = 72
        val rows = 96
        val yStart = 0.06f
        val yEnd = 0.80f

        val content = Array(rows) { BooleanArray(cols) }
        for (r in 0 until rows) {
            val ny = yStart + (yEnd - yStart) * r / (rows - 1)
            for (c in 0 until cols) {
                val nx = 0.02f + 0.96f * c / (cols - 1)
                val px = sampler(nx, ny)
                content[r][c] = px != null && isBoardContent(px)
            }
        }

        // Row projection: rows whose longest content run covers most of the width.
        val rowCover = FloatArray(rows)
        for (r in 0 until rows) {
            var best = 0
            var run = 0
            for (c in 0 until cols) {
                if (content[r][c]) {
                    run++
                    if (run > best) best = run
                } else {
                    run = 0
                }
            }
            rowCover[r] = best.toFloat() / cols
        }

        // Longest contiguous band of board rows.
        var bestTop = -1
        var bestBottom = -1
        var runStart = -1
        for (r in 0 until rows) {
            val covered = rowCover[r] >= MIN_ROW_COVER
            if (covered && runStart < 0) runStart = r
            if ((!covered || r == rows - 1) && runStart >= 0) {
                val end = if (covered) r else r - 1
                if (end - runStart > bestBottom - bestTop) {
                    bestTop = runStart
                    bestBottom = end
                }
                runStart = -1
            }
        }
        if (bestTop < 0) return null

        // Column projection inside the detected band.
        val colCover = FloatArray(cols)
        for (c in 0 until cols) {
            var coveredCount = 0
            for (r in bestTop..bestBottom) if (content[r][c]) coveredCount++
            colCover[c] = coveredCount.toFloat() / (bestBottom - bestTop + 1)
        }
        var left = -1
        var right = -1
        for (c in 0 until cols) {
            if (colCover[c] >= MIN_COL_COVER) {
                if (left < 0) left = c
                right = c
            }
        }
        if (left < 0 || right <= left) return null

        fun nxOf(c: Int) = 0.02f + 0.96f * c / (cols - 1)
        fun nyOf(r: Int) = yStart + (yEnd - yStart) * r / (rows - 1)

        val rect = BoardRect(
            left = nxOf(left) * screenW,
            top = nyOf(bestTop) * screenH,
            right = nxOf(right) * screenW,
            bottom = nyOf(bestBottom) * screenH,
        )
        return if (rect.isPlausible(screenW, screenH)) rect else null
    }

    /** Very dark (board background) or very bright (blocks) — but not the page blue. */
    fun isBoardContent(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val maxC = maxOf(r, g, b)
        val value = maxC / 255f
        return value <= 0.38f || value >= 0.78f
    }
}
