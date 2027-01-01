package com.blackblast.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScreenGeometryTest {

    private fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    // Colors sampled from a real Block Blast screenshot:
    private val pageBg = argb(74, 90, 140)      // medium blue page background
    private val boardBg = argb(30, 38, 64)      // dark navy board background
    private val block = argb(245, 158, 11)      // orange piece

    @Test
    fun `tray points validation accepts three distinct on-screen points`() {
        val tp = TraySlotCenters(
            TrayPoint(180f, 1400f), TrayPoint(360f, 1400f), TrayPoint(540f, 1400f),
            screenW = 720, screenH = 1600, rotation = 0,
        )
        assertTrue(tp.isValid())
        assertEquals(180f, tp.averageSpacing(), 1f)
    }

    @Test
    fun `tray points validation rejects overlapping or off-screen points`() {
        val overlapping = TraySlotCenters(
            TrayPoint(100f, 1400f), TrayPoint(110f, 1400f), TrayPoint(540f, 1400f),
            screenW = 720, screenH = 1600, rotation = 0,
        )
        assertFalse(overlapping.isValid())
        val offScreen = TraySlotCenters(
            TrayPoint(-5f, 1400f), TrayPoint(360f, 1400f), TrayPoint(540f, 1400f),
            screenW = 720, screenH = 1600, rotation = 0,
        )
        assertFalse(offScreen.isValid())
    }

    @Test
    fun `stored geometry must match current rotation and roughly the screen size`() {
        val tp = TraySlotCenters(
            TrayPoint(180f, 1400f), TrayPoint(360f, 1400f), TrayPoint(540f, 1400f),
            screenW = 720, screenH = 1600, rotation = 0,
        )
        assertTrue(tp.matchesCurrent(720, 1600, 0))
        assertTrue(tp.matchesCurrent(730, 1620, 0))     // small drift tolerated
        assertFalse(tp.matchesCurrent(720, 1600, 1))    // rotation changed
        assertFalse(tp.matchesCurrent(1080, 2400, 0))   // very different screen
    }

    @Test
    fun `board locator finds the dark board rectangle`() {
        // Screen 720x1600: page blue everywhere except a dark board rect
        // (30,370)-(676,1020) that also contains bright pieces.
        val sampler: (Float, Float) -> Int? = { nx, ny ->
            val x = nx * 720f
            val y = ny * 1600f
            when {
                x in 30f..676f && y in 370f..1020f -> {
                    // A few bright pieces inside the board.
                    if ((x.toInt() / 80 + y.toInt() / 80) % 5 == 0) block else boardBg
                }
                else -> pageBg
            }
        }
        val rect = BoardLocator.detect(720, 1600, sampler)
        assertNotNull(rect, "board should be detected")
        // Allow a coarse tolerance (projection grid is downsampled).
        assertTrue(rect.left in 0f..70f, "left=${rect.left}")
        assertTrue(rect.right in 620f..720f, "right=${rect.right}")
        assertTrue(rect.top in 320f..420f, "top=${rect.top}")
        assertTrue(rect.bottom in 970f..1070f, "bottom=${rect.bottom}")
        assertTrue(rect.isPlausible(720, 1600))
        assertEquals(8, 8)
    }

    @Test
    fun `board locator returns null on a page without a board`() {
        val sampler: (Float, Float) -> Int? = { _, _ -> pageBg }
        assertNull(BoardLocator.detect(720, 1600, sampler))
    }

    @Test
    fun `board content classifier separates board and page colours`() {
        assertTrue(BoardLocator.isBoardContent(boardBg))
        assertTrue(BoardLocator.isBoardContent(block))
        assertFalse(BoardLocator.isBoardContent(pageBg))
    }

    @Test
    fun `board rect maps cells to pixel centres`() {
        val rect = BoardRect(30f, 370f, 674f, 1014f) // 644 x 644 -> 80.5 px cells
        assertEquals(80.5f, rect.cellSize, 0.01f)
        val (x, y) = rect.cellCenter(0, 0)
        assertEquals(30f + 40.25f, x, 0.01f)
        assertEquals(370f + 40.25f, y, 0.01f)
        val (x7, y7) = rect.cellCenter(7, 7)
        assertEquals(674f - 40.25f, x7, 0.01f)
        assertEquals(1014f - 40.25f, y7, 0.01f)
    }
}
