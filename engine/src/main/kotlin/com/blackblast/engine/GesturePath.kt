package com.blackblast.engine

/**
 * Pure generator for continuous drag-gesture samples.
 *
 * Accessibility gestures interpolate the pointer linearly between consecutive
 * path points over the stroke duration, so a coarse path (a few long segments)
 * produces huge jumps between frames. Games that track the pointer (drag &
 * drop) need a dense, evenly-timed polyline plus a short hold on the target
 * before the pointer lifts.
 */
object GesturePath {

    data class Sample(val t: Long, val x: Float, val y: Float)

    /**
     * Builds the gesture timeline: [durationMs] total, one sample every
     * [stepMs] milliseconds, ending with [holdMs] of resting on the target.
     *
     * The first sample is exactly the start point at t=0 and the last sample is
     * exactly the end point at t=durationMs.
     */
    fun samples(
        sx: Float,
        sy: Float,
        ex: Float,
        ey: Float,
        durationMs: Long = 800,
        stepMs: Long = 40,
        holdMs: Long = 150,
    ): List<Sample> {
        require(durationMs > 0) { "duration must be positive" }
        require(stepMs in 1..durationMs) { "step must be within duration" }
        require(holdMs in 0..durationMs) { "hold must be within duration" }
        val travel = (durationMs - holdMs).coerceAtLeast(1)
        val out = ArrayList<Sample>((durationMs / stepMs).toInt() + 2)
        var t = 0L
        while (t < durationMs) {
            val progress = if (t >= travel) 1f else t.toFloat() / travel
            out += Sample(t, lerp(sx, ex, progress), lerp(sy, ey, progress))
            t += stepMs
        }
        out += Sample(durationMs, ex, ey)
        return out
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
