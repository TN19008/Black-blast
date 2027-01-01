package com.blackblast.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GesturePathTest {

    @Test
    fun `first sample is the start and last is the end`() {
        val s = GesturePath.samples(100f, 200f, 500f, 900f)
        assertEquals(0L, s.first().t)
        assertEquals(100f, s.first().x)
        assertEquals(200f, s.first().y)
        assertEquals(800L, s.last().t)
        assertEquals(500f, s.last().x)
        assertEquals(900f, s.last().y)
    }

    @Test
    fun `time is monotonically increasing with even steps`() {
        val s = GesturePath.samples(0f, 0f, 100f, 100f)
        for (i in 1 until s.size) {
            assertTrue(s[i].t > s[i - 1].t, "time must increase")
        }
        assertTrue(s.size >= 20, "dense path expected, got ${s.size}")
        // Steps of 40ms with the final sample clamped to the duration.
        s.zipWithNext().forEach { (a, b) ->
            assertTrue(b.t - a.t <= 41L, "step ${(b.t - a.t)}ms too large")
        }
    }

    @Test
    fun `pointer rests on the target during the hold phase`() {
        val s = GesturePath.samples(0f, 0f, 300f, 600f, durationMs = 800, holdMs = 150)
        val holdSamples = s.filter { it.t >= 650 }
        assertTrue(holdSamples.isNotEmpty())
        holdSamples.forEach {
            assertEquals(300f, it.x, 0.01f)
            assertEquals(600f, it.y, 0.01f)
        }
    }

    @Test
    fun `movement is continuous - no big jumps between samples`() {
        val s = GesturePath.samples(10f, 10f, 700f, 1400f, durationMs = 900, stepMs = 30)
        val maxJump = s.zipWithNext().maxOf { (a, b) ->
            kotlin.math.hypot(b.x - a.x, b.y - a.y)
        }
        // 900ms over ~1150px diagonal -> per 30ms step ~ 38px; allow slack.
        assertTrue(maxJump < 80f, "max jump was $maxJump")
    }

    @Test
    fun `identical start and end produces a stationary hold`() {
        val s = GesturePath.samples(250f, 800f, 250f, 800f)
        s.forEach {
            assertEquals(250f, it.x, 0.001f)
            assertEquals(800f, it.y, 0.001f)
        }
    }
}
