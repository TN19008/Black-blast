package com.blackblast.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PointsVerifierTest {

    private val saved = listOf(
        TrayPoint(100f, 1400f),
        TrayPoint(360f, 1400f),
        TrayPoint(620f, 1400f),
    )

    @Test
    fun `exact read-back verifies every slot`() {
        val readBack = saved.map { it }
        assertEquals(listOf(true, true, true), PointsVerifier.verify(saved, readBack))
        assertTrue(PointsVerifier.allVerified(saved, readBack))
    }

    @Test
    fun `missing or changed values do not verify`() {
        assertFalse(PointsVerifier.allVerified(saved, saved.drop(1)))
        assertFalse(
            PointsVerifier.allVerified(
                saved,
                listOf(TrayPoint(101f, 1400f), saved[1], saved[2]),
            ),
        )
        assertFalse(PointsVerifier.allVerified(saved, listOf(null, null, null)))
    }

    @Test
    fun `partial verification reports per slot`() {
        val readBack = listOf(saved[0], null, TrayPoint(999f, 1f))
        assertEquals(listOf(true, false, false), PointsVerifier.verify(saved, readBack))
    }
}
