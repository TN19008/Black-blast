package com.blackblast.agent.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.blackblast.agent.MainActivity
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.ProfileRepository
import com.blackblast.agent.data.SettingsRepository
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.engine.EngineStatus
import com.blackblast.agent.engine.InputMode
import com.blackblast.agent.engine.OperatingMode
import com.blackblast.agent.perception.CaptureConsentActivity
import com.blackblast.agent.perception.ScreenReaderService
import com.blackblast.agent.ui.PointsCaptureActivity
import com.blackblast.engine.PowerLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service hosting the floating control panel over the game.
 * The bubble can be dragged; a clean tap expands the quick-control panel.
 * The service is started automatically whenever the engine starts.
 */
class FloatingWindowService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var windowManager: WindowManager
    private var bubble: View? = null
    private var panel: View? = null
    private var panelShown = false
    private var views: PanelViews? = null

    private data class PanelViews(
        val status: TextView,
        val metrics: TextView,
        val event: TextView,
        val inputState: TextView,
        val toggle: Button,
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundWithNotification()
        showBubble()
        observeEngine()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            EngineSession.stop()
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        bubble?.let { windowManager.removeView(it) }
        panel?.let { windowManager.removeView(it) }
        bubble = null
        panel = null
        views = null
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundWithNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(CHANNEL_ID, "موتور بازی", NotificationManager.IMPORTANCE_LOW)
        manager.createNotificationChannel(channel)
        val contentIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingWindowService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Black Blast AI")
            .setContentText("پنل شناور فعال است")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(contentIntent)
            .addAction(
                @Suppress("DEPRECATION")
                Notification.Action.Builder(android.R.drawable.ic_media_pause, "توقف", stopIntent).build(),
            )
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIF_ID, notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun overlayParams(x: Int, y: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }

    private fun roundedBackground(color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * resources.displayMetrics.density
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showBubble() {
        val view = TextView(this).apply {
            text = "◉"
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedBackground(Color.parseColor("#E8862E"), 28f)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val params = overlayParams(dp(16), dp(120))
        setupDrag(view, params)
        windowManager.addView(view, params)
        bubble = view
    }

    private fun setupDrag(view: View, params: WindowManager.LayoutParams) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (dx * dx + dy * dy > 120) dragging = true
                    if (dragging) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        windowManager.updateViewLayout(v, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        v.performClick()
                    }
                    true
                }
                else -> false
            }
        }
        view.setOnClickListener { togglePanel() }
    }

    private fun togglePanel() {
        if (panelShown) hidePanel() else showPanel()
    }

    private fun showPanel() {
        panelShown = true
        val padding = dp(14)

        val title = TextView(this).apply {
            text = "Black Blast AI"
            textSize = 15f
            setTextColor(Color.parseColor("#3B2A1A"))
            setPadding(0, 0, 0, dp(6))
        }
        val status = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#6B4F2E"))
        }
        val metrics = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#8A6A45"))
            setPadding(0, dp(4), 0, dp(4))
        }
        val inputState = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#8A6A45"))
            setPadding(0, 0, 0, dp(6))
        }
        val event = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#8A6A45"))
            setMaxLines(2)
            setPadding(0, 0, 0, dp(8))
        }
        val toggle = button(if (EngineSession.state.value.status == EngineStatus.IDLE) "فعال‌سازی موتور" else "توقف موتور") {
            toggleEngine()
        }
        val accessibility = button("فعال‌سازی Accessibility (بازی واقعی)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        val capture = button("فعال‌سازی دید بازی (خواندن صفحه)") {
            startActivity(
                Intent(this, CaptureConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        val points = button("مدیریت نقاط (کالیبراسیون)") {
            startActivity(
                Intent(this, PointsCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        val emergency = button("توقف اضطراری") {
            EngineSession.stop()
        }
        val hide = button("جمع‌کردن پنل") { hidePanel() }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(Color.parseColor("#FDF3E3"), 18f)
            setPadding(padding, padding, padding, padding)
            addView(title)
            addView(status)
            addView(metrics)
            addView(inputState)
            addView(event)
            addView(toggle)
            addView(accessibility)
            addView(capture)
            addView(points)
            addView(emergency)
            addView(hide)
        }

        val params = overlayParams(dp(24), dp(160))
        setupDrag(layout, params)
        windowManager.addView(layout, params)
        panel = layout
        views = PanelViews(status, metrics, event, inputState, toggle)
        refreshPanel(EngineSession.state.value)
    }

    private fun hidePanel() {
        panelShown = false
        panel?.let { windowManager.removeView(it) }
        panel = null
        views = null
    }

    private fun button(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.parseColor("#E8862E"), 12f)
            setPadding(dp(6), dp(8), dp(6), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
            setOnClickListener { onClick() }
        }

    private fun toggleEngine() {
        val s = EngineSession.state.value
        if (s.status == EngineStatus.IDLE) {
            scope.launch {
                val settings = SettingsRepository(applicationContext).current()
                val repo = ProfileRepository(DatabaseProvider.get(applicationContext))
                val profile = repo.byId(settings.activeProfileId)
                EngineSession.start(
                    power = profile?.let { runCatching { PowerLevel.valueOf(it.power) }.getOrNull() }
                        ?: PowerLevel.MEDIUM,
                    speed = profile?.speed ?: 2,
                    mode = OperatingMode.AUTOMATIC,
                    inputMode = profile?.let { runCatching { InputMode.valueOf(it.inputMode) }.getOrNull() }
                        ?: InputMode.LAB,
                )
            }
        } else {
            EngineSession.stop()
        }
    }

    private fun observeEngine() {
        scope.launch {
            EngineSession.state.collectLatest { refreshPanel(it) }
        }
    }

    private fun refreshPanel(state: com.blackblast.agent.engine.EngineUiState) {
        val v = views ?: return
        v.status.text = when (state.status) {
            EngineStatus.IDLE -> "وضعیت: متوقف"
            EngineStatus.RUNNING -> "وضعیت: فعال (${state.power.name})"
            EngineStatus.PAUSED -> "وضعیت: متوقف‌شده (مکث)"
            EngineStatus.NEEDS_ATTENTION -> "وضعیت: نیازمند بررسی — ${state.lastError ?: ""}"
        }
        v.metrics.text = "سرعت: ${com.blackblast.agent.engine.SpeedLevels.names[state.speed]}  |  " +
            "تصمیم/دقیقه: %.0f".format(state.decisionsPerMinute) + "  |  تأخیر: ${state.lastLatencyMs}ms"
        v.inputState.text = when {
            state.inputMode == InputMode.LIVE && !ScreenReaderService.isRunning ->
                "بازی واقعی: نیاز به «فعال‌سازی دید بازی»"
            state.inputMode == InputMode.LIVE && EngineSession.gestureDispatcher == null ->
                "بازی واقعی: نیاز به «فعال‌سازی Accessibility»"
            state.inputMode == InputMode.LIVE -> "بازی واقعی: مسیر ورودی آماده است"
            else -> "حالت: آزمایشگاه داخلی"
        }
        v.event.text = state.events.lastOrNull()?.let { "آخرین رویداد: $it" } ?: ""
        v.toggle.text = if (state.status == EngineStatus.IDLE) "فعال‌سازی موتور" else "توقف موتور"
    }

    companion object {
        private const val CHANNEL_ID = "engine_channel"
        private const val NOTIF_ID = 101
        private const val ACTION_STOP = "com.blackblast.agent.STOP"

        /** Starts the floating panel service (idempotent). */
        fun ensureStarted(context: Context) {
            val intent = Intent(context, FloatingWindowService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
