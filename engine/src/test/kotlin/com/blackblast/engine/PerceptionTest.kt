package com.blackblast.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PerceptionTest {

    private fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun `vivid blocks are detected and dark background is not`() {
        // Block Blast-like colours.
        assertTrue(Perception.isVivid(argb(245, 158, 11)))   // orange
        assertTrue(Perception.isVivid(argb(255, 213, 79)))   // yellow
        assertTrue(Perception.isVivid(argb(96, 165, 250)))   // blue block
        // Board background (dark navy) and tray background.
        assertFalse(Perception.isVivid(argb(30, 38, 64)))
        assertFalse(Perception.isVivid(argb(35, 42, 70)))
        assertFalse(Perception.isVivid(argb(20, 20, 20)))
        assertFalse(Perception.isVivid(argb(255, 255, 255))) // white text has no saturation
    }

    @Test
    fun `board reading fills the bitboard from sampled cells`() {
        val orange = argb(245, 158, 11)
        val dark = argb(30, 38, 64)
        val filled = setOf(0 to 0, 0 to 1, 3 to 4, 7 to 7)
        val board = Perception.readBoard { r, c -> if (r to c in filled) orange else dark }
        assertNotNull(board)
        assertEquals(4, Bitboard.popcount(board))
        assertTrue(Bitboard.isSet(board, 0, 0))
        assertTrue(Bitboard.isSet(board, 3, 4))
        assertTrue(Bitboard.isSet(board, 7, 7))
        assertFalse(Bitboard.isSet(board, 1, 1))
    }

    @Test
    fun `board reading returns null when the sampler is unavailable`() {
        assertNull(Perception.readBoard { _, _ -> null })
    }

    @Test
    fun `tray pattern is matched to a known piece`() {
        // A horizontal 3-line: cells (0,-1),(0,0),(0,1) relative to slot centre.
        val cells = setOf(0 to -1, 0 to 0, 0 to 1)
        assertEquals(Pieces.byId("line3h"), Perception.matchPiece(cells))
        // A 2x2 square.
        assertEquals(Pieces.byId("sq2"), Perception.matchPiece(setOf(0 to 0, 0 to 1, 1 to 0, 1 to 1)))
        // A small corner.
        assertEquals(Pieces.byId("c2_nw"), Perception.matchPiece(setOf(0 to 0, 0 to 1, 1 to 0)))
        // Unknown pattern -> null.
        assertNull(Perception.matchPiece(setOf(0 to 0, 2 to 2)))
        assertNull(Perception.matchPiece(emptySet()))
    }

    @Test
    fun `tray cells sampling detects a vertical line`() {
        val orange = argb(245, 158, 11)
        val dark = argb(30, 38, 64)
        // Colored pixels only inside a vertical 3x1 strip at the slot centre.
        val cells = Perception.trayCells(
            centerX = 100f,
            centerY = 100f,
            cellPx = 40f,
            sampler = { x, y ->
                val inStrip = x in 80f..120f && y in 40f..160f
                if (inStrip) orange else dark
            },
        )
        assertEquals(Pieces.byId("line3v"), Perception.matchPiece(cells))
    }

    @Test
    fun `confidence reflects match quality`() {
        assertEquals(0f, Perception.trayConfidence(emptySet(), false), 0.01f)
        assertEquals(0.9f, Perception.trayConfidence(setOf(0 to 0), true), 0.01f)
        assertTrue(Perception.trayConfidence(setOf(0 to 0, 1 to 1), false) < 0.5f)
    }
}
