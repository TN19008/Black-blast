package com.blackblast.agent.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import com.blackblast.agent.engine.DragRequest
import com.blackblast.agent.engine.EngineSession
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Accessibility-based input path. The user must enable this service in the
 * system settings. It executes a real drag gesture: press on the piece,
 * travel across the screen and release exactly on the target cell.
 *
 * All coordinates arrive already resolved in screen pixels, so this service
 * does no geometry itself and cannot mis-map the board.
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

    /** Real drag: start on the piece, end on the target cell centre. */
    private suspend fun dispatchDrag(request: DragRequest): Boolean {
        val sx = request.startX
        val sy = request.startY
        val ex = request.endX
        val ey = request.endY

        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(sx, sy - 24f)
            lineTo(sx + (ex - sx) * 0.35f, sy + (ey - sy) * 0.35f)
            lineTo(sx + (ex - sx) * 0.7f, sy + (ey - sy) * 0.7f)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 90, 650)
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
