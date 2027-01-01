@file:OptIn(ExperimentalUnsignedTypes::class)

package com.blackblast.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RulesTest {

    private fun board(vararg rows: String): ULong {
        require(rows.size == 8)
        var b = 0uL
        for ((r, row) in rows.withIndex()) {
            require(row.length == 8)
            for (c in 0 until 8) if (row[c] == '#') b = b or Bitboard.bit(r, c)
        }
        return b
    }

    @Test
    fun `bitboard basics`() {
        val b = Bitboard.bit(2, 3)
        assertEquals(1, Bitboard.popcount(b))
        assertTrue(Bitboard.isSet(b, 2, 3))
        assertFalse(Bitboard.isSet(b, 3, 2))
        assertEquals(63, Bitboard.emptyCells(b))
    }

    @Test
    fun `piece mask stays inside board`() {
        val line5 = Pieces.byId("line5h")
        assertEquals(5, line5.cellCount)
        val mask = line5.maskAt(0, 3) // cols 3..7 -> legal
        assertEquals(5, Bitboard.popcount(mask))
        val sq3 = Pieces.byId("sq3")
        val corner = sq3.maskAt(5, 5)
        assertEquals(9, Bitboard.popcount(corner))
    }

    @Test
    fun `placement table covers every anchor`() {
        val dot = PlacementTable.of(Pieces.byId("dot"))
        assertEquals(64, dot.placements.size)
        val line5h = PlacementTable.of(Pieces.byId("line5h"))
        assertEquals(8 * 4, line5h.placements.size)
        val sq3 = PlacementTable.of(Pieces.byId("sq3"))
        assertEquals(36, sq3.placements.size)
    }

    @Test
    fun `legal placement requires empty cells`() {
        val b = board(
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
            "...#....",
        )
        val line4h = Pieces.byId("line4h")
        // Row 7 cols 3..6 overlaps the filled cell at (7,3)
        assertFalse(Rules.isLegal(b, line4h.maskAt(7, 3)))
        // Row 7 cols 0..3 also overlaps
        assertFalse(Rules.isLegal(b, line4h.maskAt(7, 0)))
        // Row 6 is fully free
        assertTrue(Rules.isLegal(b, line4h.maskAt(6, 0)))
    }

    @Test
    fun `full row is cleared without gravity`() {
        val b = board(
            "########",
            "#.......",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
        )
        val dot = Pieces.byId("dot")
        val result = Rules.apply(b, dot.maskAt(1, 1), 1, 0)
        // Row 0 was already full before the move; placing at (1,1) does not change it.
        // The row is only cleared when the *post-placement* board has a full line.
        // Here row 0 was full before the placement, so it must be cleared now.
        assertEquals(1, result.linesCleared)
        assertEquals(0, Bitboard.popcount(result.board and Bitboard.ROW_MASKS[0]))
        // The block at (1,1) stays in place: no gravity in Block Blast.
        assertTrue(Bitboard.isSet(result.board, 1, 1))
    }

    @Test
    fun `placement completes a row and clears only that row`() {
        val b = board(
            "#######.",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
        )
        val dot = Pieces.byId("dot")
        val result = Rules.apply(b, dot.maskAt(0, 7), 1, 0)
        assertEquals(1, result.linesCleared)
        assertEquals(0, Bitboard.popcount(result.board and Bitboard.ROW_MASKS[0]))
        assertEquals(1, result.placePoints)
        assertEquals(10, result.clearPoints) // 10 * 1 * 1 * combo(1)
        assertEquals(1, result.combo)
    }

    @Test
    fun `column clears when placement completes it`() {
        val b = board(
            ".......#",
            ".......#",
            ".......#",
            ".......#",
            ".......#",
            ".......#",
            ".......#",
            "........",
        )
        val dot = Pieces.byId("dot")
        val result = Rules.apply(b, dot.maskAt(7, 7), 1, 0)
        // Placing the last dot completes column 7 -> the whole column is cleared,
        // including the freshly placed dot.
        assertEquals(1, result.linesCleared)
        assertEquals(0, Bitboard.popcount(result.board and Bitboard.COL_MASKS[7]))
    }

    @Test
    fun `multi line clear scores more than single`() {
        val b = board(
            "#######.",
            "#######.",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
        )
        val line2v = Pieces.byId("line2v")
        val result = Rules.apply(b, line2v.maskAt(0, 7), 2, 0)
        assertEquals(2, result.linesCleared)
        // clear points: 10 * 2 * 2 * combo(1) = 40
        assertEquals(40, result.clearPoints)
        assertEquals(2, result.rowsCleared)
    }

    @Test
    fun `combo multiplies consecutive clears`() {
        val b = board(
            "#######.",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
        )
        val dot = Pieces.byId("dot")
        val first = Rules.apply(b, dot.maskAt(0, 7), 1, 0)
        assertEquals(1, first.combo)
        assertEquals(10, first.clearPoints)
        // Second consecutive clear with combo=1 -> combo becomes 2, multiplier 2.
        val b2 = board(
            "#######.",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
        )
        val second = Rules.apply(b2, dot.maskAt(0, 7), 1, first.combo)
        assertEquals(2, second.combo)
        assertEquals(20, second.clearPoints)
    }

    @Test
    fun `no legal move means game over`() {
        val b = board(
            "########",
            "########",
            "########",
            "########",
            "########",
            "########",
            "########",
            "###.#.##",
        )
        // Holes at (7,3) and (7,5) are not adjacent: only single dots fit.
        assertTrue(Rules.anyMove(b, listOf(Pieces.byId("dot"))))
        assertFalse(Rules.anyMove(b, listOf(Pieces.byId("line2h"))))
        val dotPlacements = Rules.legalPlacements(b, Pieces.byId("dot"))
        assertEquals(2, dotPlacements.size)
    }

    @Test
    fun `game state accumulates score and clears`() {
        val state = GameState()
        val dot = Pieces.byId("dot")
        state.place(dot, 0, 0)
        state.place(dot, 0, 1)
        assertEquals(2, state.score)
        assertEquals(2, state.moves)
        assertEquals(2, Bitboard.popcount(state.board))
    }
}
