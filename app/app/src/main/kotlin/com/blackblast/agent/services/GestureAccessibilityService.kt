package com.blackblast.agent.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.ProfileRepository
import com.blackblast.agent.data.SettingsRepository
import com.blackblast.agent.engine.Calibration
import com.blackblast.agent.engine.DragRequest
import com.blackblast.agent.engine.EngineSession
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Accessibility-based input path. The user must enable this service in the
 * system settings. It translates an engine [DragRequest] into a real drag
 * gesture: press on the piece, travel across the screen and release exactly
 * on the target cell.
 */
class GestureAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        EngineSession.gestureDispatcher = { request -> dispatchDrag(request) }
        EngineSession.submitEvent("سرویس Accessibility متصل شد.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* not needed */ }

    override fun onInterrupt() { /* not needed */ }

    override fun onUnbind(intent: Intent?): Boolean {
        EngineSession.gestureDispatcher = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        EngineSession.gestureDispatcher = null
        super.onDestroy()
    }

    private suspend fun calibration(): Calibration? {
        val settings = SettingsRepository(applicationContext).current()
        if (settings.activeProfileId == 0L) return null
        val repo = ProfileRepository(DatabaseProvider.get(applicationContext))
        val pts = repo.pointsFor(settings.activeProfileId).associateBy { it.pointId }
        val a = pts["A"] ?: return null
        val b = pts["B"] ?: return null
        val c = pts["C"] ?: return null
        val metrics = resources.displayMetrics
        @Suppress("DEPRECATION")
        val rotation = (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.rotation
        val cal = Calibration(a.x, a.y, b.x, b.y, c.x, c.y, metrics.widthPixels, metrics.heightPixels, rotation)
        return if (cal.isValid()) cal else null
    }

    /**
     * Drags the piece from its slot to the target cell. When the screen reader
     * detected the actual block centroid it is used as the start point,
     * otherwise the calibrated slot centre is used.
     */
    private suspend fun dispatchDrag(request: DragRequest): Boolean {
        val cal = calibration() ?: return false
        val (sx, sy) = request.startOverride ?: cal.trayCenter(request.slot)
        val (ex, ey) = cal.cellCenter(request.row, request.col)

        val path = Path().apply {
            moveTo(sx, sy)
            // A slower, multi-point drag registers reliably as a drag in the game.
            lineTo(sx, sy - cal.cellSize * 0.35f)
            lineTo(sx + (ex - sx) * 0.35f, sy + (ey - sy) * 0.35f)
            lineTo(sx + (ex - sx) * 0.7f, sy + (ey - sy) * 0.7f)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 80, 650)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return suspendCancellableCoroutine { cont ->
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null,
            )
        }
    }
}
