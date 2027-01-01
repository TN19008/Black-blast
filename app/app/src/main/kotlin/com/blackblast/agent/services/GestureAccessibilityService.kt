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
import com.blackblast.agent.engine.EngineSession
import com.blackblast.engine.Move
import com.blackblast.agent.engine.LabState
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Accessibility-based input path. The user must enable this service in the
 * system settings. It translates an engine [Move] into a real drag gesture
 * from the tray slot to the target cell using the saved calibration.
 */
class GestureAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        EngineSession.gestureDispatcher = { move, _ -> dispatchMove(move) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* not needed */ }

    override fun onInterrupt() { /* not needed */ }

    override fun onUnbind(intent: Intent?): Boolean {
        if (EngineSession.gestureDispatcher != null) {
            EngineSession.gestureDispatcher = null
        }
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
        return Calibration(
            a.x, a.y, b.x, b.y, c.x, c.y,
            metrics.widthPixels, metrics.heightPixels, rotation,
        )
    }

    /** Drags the piece from its tray slot to the target cell centre. */
    private suspend fun dispatchMove(move: Move): Boolean {
        val cal = calibration() ?: return false
        if (!cal.isValid()) return false
        val (sx, sy) = cal.trayCenter(move.pieceIndex)
        val (ex, ey) = cal.cellCenter(move.row, move.col)
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo((sx + ex) / 2, (sy + ey) / 2 - 40f)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 350)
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
