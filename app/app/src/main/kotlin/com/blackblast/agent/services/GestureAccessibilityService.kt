package com.blackblast.agent.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import com.blackblast.agent.engine.DragRequest
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.log.AppLogger
import com.blackblast.agent.log.LogCategory
import com.blackblast.agent.log.LogLevel
import com.blackblast.engine.GesturePath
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
        AppLogger.info(LogCategory.INPUT, "GestureAccessibilityService", "onServiceConnected",
            "سرویس ورودی Accessibility متصل شد؛ مسیر ارسال ژستور پیوسته آماده است.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* not needed */ }

    override fun onInterrupt() { /* not needed */ }

    override fun onUnbind(intent: Intent?): Boolean {
        EngineSession.gestureDispatcher = null
        AppLogger.warning(LogCategory.INPUT, "GestureAccessibilityService", "onUnbind",
            "سرویس Accessibility از سیستم جدا شد (کاربر آن را خاموش کرده یا سیستم آن را بسته است).")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        EngineSession.gestureDispatcher = null
        super.onDestroy()
    }

    /**
     * Real continuous drag: press on the piece, travel along a dense
     * interpolated polyline (one point every ~40ms), hold briefly on the
     * target and release there. A single stroke = one input session:
     * ACTION_DOWN -> ACTION_MOVE... -> ACTION_UP, never two separate taps.
     */
    private suspend fun dispatchDrag(request: DragRequest): Boolean {
        val sx = request.startX
        val sy = request.startY
        val ex = request.endX
        val ey = request.endY
        val duration = 800L

        val samples = GesturePath.samples(sx, sy, ex, ey, durationMs = duration, stepMs = 40, holdMs = 160)
        val path = Path().apply {
            moveTo(samples.first().x, samples.first().y)
            for (i in 1 until samples.size) lineTo(samples[i].x, samples[i].y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        AppLogger.log(LogLevel.DEBUG, LogCategory.DRAG, "GestureAccessibilityService", "dispatch",
            "START", "ژستور پیوسته ارسال می‌شود: ${samples.size} نقطه، ${duration}ms، " +
            "مبدأ=(${"%.0f".format(sx)}, ${"%.0f".format(sy)}) مقصد=(${"%.0f".format(ex)}, ${"%.0f".format(ey)})")
        return suspendCancellableCoroutine { cont ->
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                        AppLogger.info(LogCategory.DRAG, "GestureAccessibilityService", "dispatch",
                            "سیستم ژستور را کامل اجرا کرد (لبهٔ DOWN→MOVE→UP در یک نشست).")
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                        AppLogger.log(LogLevel.ERROR, LogCategory.DRAG, "GestureAccessibilityService", "dispatch",
                            "CANCELLED", "سیستم ژستور را نیمه‌کاره قطع کرد (تداخل ورودی یا بسته‌شدن سرویس).")
                    }
                },
                null,
            )
        }
    }
}
