package com.blackblast.engine

import kotlin.math.max
import kotlin.math.min

/**
 * Pure perception logic for reading the real game from a screenshot.
 *
 * The screen is sampled through a normalised sampler (0..1 coordinates) so the
 * logic is resolution independent and unit-testable without Android classes.
 */
object Perception {

    /**
     * A pixel is considered "coloured" (a block) when it is vivid enough.
     * Block Blast blocks are saturated (orange/yellow/red/green/blue) while the
     * board background is a dark navy with low saturation.
     */
    fun isVivid(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val value = maxC / 255f
        val saturation = if (maxC == 0) 0f else (maxC - minC) / maxC.toFloat()
        return saturation >= 0.30f && value >= 0.40f
    }

    /** Reads the 8x8 board. Returns null when the sampler cannot provide pixels. */
    fun readBoard(sampler: (row: Int, col: Int) -> Int?): ULong? {
        var board = 0uL
        for (r in 0 until Bitboard.SIZE) {
            for (c in 0 until Bitboard.SIZE) {
                val px = sampler(r, c) ?: return null
                if (isVivid(px)) board = board or Bitboard.bit(r, c)
            }
        }
        return board
    }

    /**
     * Samples a cell-resolution grid around a tray slot centre and returns the
     * set of occupied cells (in cell units relative to the slot centre).
     * [cellPx] is the cell size in pixels, [sampler] returns an ARGB pixel for
     * pixel coordinates or null when out of bounds.
     */
    fun trayCells(
        centerX: Float,
        centerY: Float,
        cellPx: Float,
        sampler: (x: Float, y: Float) -> Int?,
    ): Set<Pair<Int, Int>> {
        val cells = HashSet<Pair<Int, Int>>()
        val reach = 2 // sample a 5x5 cell area around the slot centre
        for (cr in -reach..reach) {
            for (cc in -reach..reach) {
                var vivid = 0
                var total = 0
                // Sample a 3x3 lattice inside each cell.
                for (sy in -1..1) {
                    for (sx in -1..1) {
                        val px = centerX + (cc + sx * 0.28f) * cellPx
                        val py = centerY + (cr + sy * 0.28f) * cellPx
                        val color = sampler(px, py) ?: continue
                        total++
                        if (isVivid(color)) vivid++
                    }
                }
                if (total > 0 && vivid >= total * 0.5) {
                    cells += cr to cc
                }
            }
        }
        return cells
    }

    /** Matches an occupied-cell pattern to one of the 29 known pieces. */
    fun matchPiece(cells: Set<Pair<Int, Int>>): Piece? {
        if (cells.isEmpty()) return null
        val minR = cells.minOf { it.first }
        val minC = cells.minOf { it.second }
        val normalized = cells.map { (it.first - minR) to (it.second - minC) }.toSet()
        return Pieces.ALL.firstOrNull { piece ->
            val pMinR = piece.cells.minOf { it.first }
            val pMinC = piece.cells.minOf { it.second }
            val pNorm = piece.cells.map { (it.first - pMinR) to (it.second - pMinC) }.toSet()
            pNorm == normalized
        }
    }

    /** Detection confidence for a tray slot: 0..1 based on pattern quality. */
    fun trayConfidence(cells: Set<Pair<Int, Int>>, matched: Boolean): Float = when {
        cells.isEmpty() -> 0f
        matched -> 0.9f
        cells.size <= 2 -> 0.4f
        else -> 0.2f
    }
}
