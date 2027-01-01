package com.blackblast.engine

/**
 * Bitboard utilities for the 8x8 Block Blast board.
 *
 * Cell (row, col) maps to bit index row * 8 + col, where row 0 is the top row.
 * A set bit means the cell is occupied by a block.
 */
object Bitboard {
    const val SIZE: Int = 8
    const val CELLS: Int = 64
    const val FULL: ULong = 0xFFFFFFFFFFFFFFFFuL

    /** Mask covering every cell of a single row. */
    val ROW_MASKS: ULongArray = ULongArray(SIZE) { r -> 0xFFuL shl (r * 8) }

    /** Mask covering every cell of a single column. */
    val COL_MASKS: ULongArray = ULongArray(SIZE) { c ->
        var m = 0uL
        for (r in 0 until SIZE) m = m or (1uL shl (r * 8 + c))
        m
    }

    fun bit(row: Int, col: Int): ULong = 1uL shl (row * 8 + col)

    fun isSet(board: ULong, row: Int, col: Int): Boolean =
        (board and bit(row, col)) != 0uL

    fun rowOf(index: Int): Int = index shr 3
    fun colOf(index: Int): Int = index and 7

    /** Number of occupied cells. */
    fun popcount(board: ULong): Int = board.countOneBits()

    fun emptyCells(board: ULong): Int = CELLS - popcount(board)

    /** Returns the indices of all occupied cells (row-major). */
    fun occupiedIndices(board: ULong): List<Int> {
        val out = ArrayList<Int>(popcount(board))
        var b = board
        while (b != 0uL) {
            val idx = b.countTrailingZeroBits()
            out.add(idx)
            b = b and (b - 1uL)
        }
        return out
    }

    /** ASCII rendering used by tests and diagnostics. '#' filled, '.' empty. */
    fun render(board: ULong): String = buildString {
        for (r in 0 until SIZE) {
            for (c in 0 until SIZE) append(if (isSet(board, r, c)) '#' else '.')
            append('\n')
        }
    }
}
