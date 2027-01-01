package com.blackblast.agent.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationTest {

    @Test
    fun `cell size derives from A and B distance`() {
        val cal = Calibration(
            ax = 100f, ay = 200f, bx = 800f, by = 900f, cx = 450f, cy = 1400f,
            screenWidth = 1080, screenHeight = 1920, rotation = 0,
        )
        assertEquals(100f, cal.cellSize, 0.01f)
    }

    @Test
    fun `cell centres map the grid`() {
        val cal = Calibration(
            ax = 10f, ay = 20f, bx = 80f, by = 90f, cx = 45f, cy = 200f,
            screenWidth = 100, screenHeight = 300, rotation = 0,
        )
        assertEquals(10f, cal.cellSize, 0.01f)
        assertEquals(10f, cal.cellCenter(0, 0).first, 0.01f)
        assertEquals(20f, cal.cellCenter(0, 0).second, 0.01f)
        assertEquals(80f, cal.cellCenter(7, 7).first, 0.01f)
        assertEquals(90f, cal.cellCenter(7, 7).second, 0.01f)
    }

    @Test
    fun `tray centre sits below the board`() {
        val cal = Calibration(
            ax = 100f, ay = 200f, bx = 800f, by = 900f, cx = 450f, cy = 1400f,
            screenWidth = 1080, screenHeight = 1920, rotation = 0,
        )
        assertTrue(cal.isValid())
        val (x, y) = cal.trayCenter(0)
        assertTrue(x < 450f)
        assertEquals(1400f, y, 0.01f)
    }

    @Test
    fun `invalid calibration is rejected`() {
        val bad = Calibration(
            ax = 500f, ay = 900f, bx = 100f, by = 100f, cx = 300f, cy = 100f,
            screenWidth = 1080, screenHeight = 1920, rotation = 0,
        )
        assertFalse(bad.isValid())
    }
}
