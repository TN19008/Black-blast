package com.blackblast.agent.data

import android.content.Context
import com.blackblast.engine.PointsVerifier
import com.blackblast.engine.TrayPoint
import com.blackblast.engine.TraySlotCenters

/** Verdict for one registered slot after save + read-back. */
data class PointSaveResult(
    val index: Int,
    val saved: Boolean,
    val verified: Boolean,
    val error: String? = null,
)

/**
 * Persists the three registered tray-slot centres (ids "1","2","3") for the
 * active profile, together with the screen metrics they were captured with.
 *
 * The save path follows the required contract: persist, re-read from storage,
 * compare, and only report "verified" when the read-back matches. All errors
 * are surfaced to the caller — nothing is swallowed.
 */
class TrayPointsStore(context: Context) {
    private val appContext = context.applicationContext
    private val settings = SettingsRepository(appContext)
    private val repo = ProfileRepository(DatabaseProvider.get(appContext))

    /** Saves and verifies. A point is "verified" only when the fresh read-back matches. */
    suspend fun saveAndVerify(
        points: List<TrayPoint>,
        screenW: Int,
        screenH: Int,
        rotation: Int,
    ): List<PointSaveResult> {
        require(points.size == 3) { "three tray points required" }
        val profileId = settings.current().activeProfileId
        if (profileId == 0L) {
            return List(3) { PointSaveResult(it, saved = false, verified = false, error = "پروفایل فعالی وجود ندارد") }
        }
        return try {
            val now = System.currentTimeMillis()
            repo.savePoints(
                profileId,
                listOf(
                    ControlPointEntity(profileId, "1", points[0].x, points[0].y, now),
                    ControlPointEntity(profileId, "2", points[1].x, points[1].y, now),
                    ControlPointEntity(profileId, "3", points[2].x, points[2].y, now),
                ),
            )
            settings.setCalibrationMetrics(screenW, screenH, rotation)
            // Read back from storage and compare.
            val readBack = rawPoints().map { it?.let { e -> TrayPoint(e.x, e.y) } }
            val verdicts = PointsVerifier.verify(points, readBack.map { it })
            List(3) { i ->
                val present = readBack.getOrNull(i) != null
                PointSaveResult(
                    index = i,
                    saved = present,
                    verified = verdicts[i],
                    error = when {
                        !present -> "پس از ذخیره، نقطه در حافظه پیدا نشد"
                        !verdicts[i] -> "مختصات خوانده‌شده با مقدار ذخیره‌شده تفاوت دارد"
                        else -> null
                    },
                )
            }
        } catch (e: Exception) {
            List(3) { PointSaveResult(it, saved = false, verified = false, error = e.message ?: e.javaClass.simpleName) }
        }
    }

    suspend fun clear() {
        val profileId = settings.current().activeProfileId
        repo.savePoints(profileId, emptyList())
        settings.setCalibrationMetrics(0, 0, 0)
    }

    /** Deletes one point by its 1-based slot number. */
    suspend fun deletePoint(slot: Int) {
        val profileId = settings.current().activeProfileId
        DatabaseProvider.get(appContext).controlPointDao().deletePoint(profileId, slot.toString())
    }

    /** Raw stored points (for display), independent of validation. */
    suspend fun rawPoints(): List<ControlPointEntity?> {
        val profileId = settings.current().activeProfileId
        if (profileId == 0L) return listOf(null, null, null)
        val byId = repo.pointsFor(profileId).associateBy { it.pointId }
        return listOf(byId["1"], byId["2"], byId["3"])
    }

    /**
     * Loads the geometry and validates it against the current screen metrics.
     * Returns null when the points are missing, incomplete or stale.
     */
    suspend fun loadValid(
        screenW: Int,
        screenH: Int,
        rotation: Int,
    ): TraySlotCenters? {
        val pts = rawPoints().filterNotNull()
        if (pts.size != 3) return null
        val meta = settings.current()
        val tray = TraySlotCenters(
            p1 = TrayPoint(pts[0].x, pts[0].y),
            p2 = TrayPoint(pts[1].x, pts[1].y),
            p3 = TrayPoint(pts[2].x, pts[2].y),
            screenW = if (meta.calibScreenW > 0) meta.calibScreenW else screenW,
            screenH = if (meta.calibScreenH > 0) meta.calibScreenH else screenH,
            rotation = meta.calibRotation,
        )
        if (!tray.isValid()) return null
        if (meta.calibScreenW > 0 && !tray.matchesCurrent(screenW, screenH, rotation)) return null
        return tray
    }
}
