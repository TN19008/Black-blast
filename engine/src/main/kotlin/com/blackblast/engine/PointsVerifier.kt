package com.blackblast.engine

/**
 * Verification of persisted tray points. "Saved" (the insert call returned)
 * and "verified" (the values were read back from storage and match) are two
 * different states — only the second one proves the storage worked.
 */
object PointsVerifier {

    /**
     * Compares what we intended to save with what storage gave back on a fresh
     * read. Returns one verdict per slot (true = verified).
     */
    fun verify(saved: List<TrayPoint>, readBack: List<TrayPoint?>): List<Boolean> {
        require(saved.size == 3) { "three points expected" }
        return List(3) { i ->
            val expected = saved.getOrNull(i)
            val actual = readBack.getOrNull(i)
            expected != null && actual != null &&
                expected.x == actual.x && expected.y == actual.y
        }
    }

    /** True only when every slot read back exactly. */
    fun allVerified(saved: List<TrayPoint>, readBack: List<TrayPoint?>): Boolean =
        verify(saved, readBack).all { it }
}
