package com.blackblast.agent.data

import android.content.Context
import com.blackblast.engine.TrayPoint
import com.blackblast.engine.TraySlotCenters

/**
 * Persists the three registered tray-slot centres (point ids "1","2","3") for
 * the active profile, together with the screen metrics they were captured
 * with. Loading re-validates the geometry against the current screen so stale
 * points are never silently used.
 */
class TrayPointsStore(context: Context) {
    private val appContext = context.applicationContext
    private val settings = SettingsRepository(appContext)
    private val repo = ProfileRepository(DatabaseProvider.get(appContext))

    suspend fun save(points: List<TrayPoint>, screenW: Int, screenH: Int, rotation: Int) {
        require(points.size == 3) { "three tray points required" }
        val profileId = settings.current().activeProfileId
        repo.savePoints(
            profileId,
            listOf(
                ControlPointEntity(profileId, "1", points[0].x, points[0].y),
                ControlPointEntity(profileId, "2", points[1].x, points[1].y),
                ControlPointEntity(profileId, "3", points[2].x, points[2].y),
            ),
        )
        settings.setCalibrationMetrics(screenW, screenH, rotation)
    }

    suspend fun clear() {
        val profileId = settings.current().activeProfileId
        repo.savePoints(profileId, emptyList())
        settings.setCalibrationMetrics(0, 0, 0)
    }

    /** Raw stored points (for display), independent of validation. */
    suspend fun rawPoints(): List<ControlPointEntity> {
        val profileId = settings.current().activeProfileId
        if (profileId == 0L) return emptyList()
        return repo.pointsFor(profileId).filter { it.pointId in setOf("1", "2", "3") }
            .sortedBy { it.pointId }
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
        val pts = rawPoints()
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
