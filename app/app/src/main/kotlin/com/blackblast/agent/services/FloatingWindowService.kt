package com.blackblast.agent.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.ProfileRepository
import com.blackblast.agent.data.SettingsRepository
import com.blackblast.agent.data.TrayPointsStore
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.engine.EngineStatus
import com.blackblast.agent.engine.InputMode
import com.blackblast.agent.engine.OperatingMode
import com.blackblast.agent.perception.CaptureConsentActivity
import com.blackblast.agent.perception.ScreenReaderService
import com.blackblast.engine.PowerLevel
import com.blackblast.agent.log.AppLogger
import com.blackblast.agent.log.LogCategory
import com.blackblast.agent.log.LogLevel
import com.blackblast.engine.TrayPoint
import com.blackblast.engine.TraySlotCenters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Floating control panel over the game.
 *
 * Design contract (v1.2.0):
 *  - a small draggable bubble; a clean tap expands the panel;
 *  - the panel has exactly three actions: Start/Stop engine, Points management,
 *    Close;
 *  - points are registered through a transparent full-screen overlay, so the
 *    user never leaves the game;
 *  - Close removes every window, stops the engine and stops the service.
 */
class FloatingWindowService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var windowManager: WindowManager
    private var bubble: View? = null
    private var panel: View? = null
    private var captureOverlay: FrameLayout? = null
    private var panelShown = false
    private var views: PanelViews? = null

    private data class PanelViews(
        val status: TextView,
        val hint: TextView,
        val toggle: Button,
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundWithNotification()
        showBubble()
        observeEngine()
        isRunning = true
        AppLogger.info(LogCategory.PANEL, "FloatingWindowService", "onCreate",
            "پنل شناور راه‌اندازی شد (حباب روی صفحه قرار گرفت).")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            closeEverything()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removeWindow(bubble); bubble = null
        removeWindow(panel); panel = null
        removeWindow(captureOverlay); captureOverlay = null
        views = null
        isRunning = false
        scope.cancel()
        super.onDestroy()
    }

    private fun removeWindow(view: View?) {
        view?.let { runCatching { windowManager.removeView(it) } }
    }

    /** Full close: stop engine, remove every window, stop the service. */
    private fun closeEverything() {
        EngineSession.stop()
        ScreenReaderService.stop(this)
        removeWindow(bubble); bubble = null
        removeWindow(panel); panel = null
        removeWindow(captureOverlay); captureOverlay = null
        views = null
        panelShown = false
        AppLogger.log(LogLevel.INFO, LogCategory.SERVICE, "FloatingWindowService", "closeEverything", "STOPPED",
            "بستن کامل: موتور متوقف شد، همهٔ پنجره‌های شناور حذف شدند و سرویس پایین می‌آید.")
        stopSelf()
    }

    private fun startForegroundWithNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(CHANNEL_ID, "پنل بازی", NotificationManager.IMPORTANCE_LOW)
        manager.createNotificationChannel(channel)
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingWindowService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Black Blast AI")
            .setContentText("پنل شناور فعال است")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .addAction(
                @Suppress("DEPRECATION")
                Notification.Action.Builder(android.R.drawable.ic_media_pause, "بستن پنل", stopIntent).build(),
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

    private fun overlayParams(w: Int, h: Int, x: Int, y: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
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

    // ---------------------------------------------------------------- bubble

    private fun showBubble() {
        val density = resources.displayMetrics.density
        val size = (52 * density).toInt()
        val view = TextView(this).apply {
            text = "◉"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedBackground(Color.parseColor("#E8862E"), 26f)
        }
        val params = overlayParams(size, size, dp(12), dp(110))
        setupDrag(view, params)
        view.setOnClickListener { togglePanel() }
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
                    if (!dragging) v.performClick()
                    true
                }
                else -> false
            }
        }
    }

    private fun togglePanel() {
        if (panelShown) hidePanel() else showPanel()
    }

    // ----------------------------------------------------------------- panel

    private fun showPanel() {
        panelShown = true
        val density = resources.displayMetrics.density
        val width = (210 * density).toInt()
        val padding = dp(12)

        val status = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#6B4F2E"))
            setPadding(0, 0, 0, dp(2))
        }
        val hint = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#8A6A45"))
            setMaxLines(3)
            setPadding(0, 0, 0, dp(8))
        }
        val toggle = button("شروع موتور") { toggleEngine() }
        val points = button("مدیریت نقاط") { startPointsCapture() }
        val close = button("بستن") { closeEverything() }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(Color.parseColor("#FDF3E3"), 18f)
            setPadding(padding, padding, padding, padding)
            addView(status)
            addView(hint)
            addView(toggle)
            addView(points)
            addView(close)
        }

        val params = overlayParams(width, WindowManager.LayoutParams.WRAP_CONTENT, dp(12), dp(180))
        setupDrag(layout, params)
        windowManager.addView(layout, params)
        panel = layout
        views = PanelViews(status, hint, toggle)
        refreshPanel(EngineSession.state.value)
        AppLogger.log(LogLevel.DEBUG, LogCategory.PANEL, "FloatingWindowService", "showPanel", "OPENED",
            "پنل اصلی باز شد (سه گزینه: شروع/توقف، مدیریت نقاط، بستن).")
    }

    private fun hidePanel() {
        panelShown = false
        removeWindow(panel)
        panel = null
        views = null
        AppLogger.log(LogLevel.DEBUG, LogCategory.PANEL, "FloatingWindowService", "hidePanel", "CLOSED",
            "پنل اصلی جمع شد (سرویس و حباب فعال می‌مانند).")
    }

    private fun button(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.parseColor("#E8862E"), 12f)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
            setOnClickListener { onClick() }
        }

    /** Start/Stop the real game engine. */
    private fun toggleEngine() {
        val s = EngineSession.state.value
        if (s.status != EngineStatus.IDLE) {
            EngineSession.stop()
            refreshPanel(EngineSession.state.value)
            return
        }
        scope.launch {
            val missing = missingPrerequisites()
            if (missing != null) {
                views?.hint?.text = missing
                AppLogger.log(LogLevel.WARNING, LogCategory.ENGINE, "FloatingWindowService", "startEngine",
                    "BLOCKED", "اجرای موتور اصلی انجام نشد — علت: $missing")
                // Screen capture consent is a transparent system dialog; the game
                // stays visible underneath.
                if (missing.contains("دید بازی")) {
                    startActivity(
                        Intent(this@FloatingWindowService, CaptureConsentActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                return@launch
            }
            val settings = SettingsRepository(applicationContext).current()
            val repo = ProfileRepository(DatabaseProvider.get(applicationContext))
            val profile = repo.byId(settings.activeProfileId)
            // The panel can only ever start the MAIN engine (LIVE). The lab
            // simulator is reachable exclusively from the in-app lab screen.
            EngineSession.start(
                power = profile?.let { runCatching { PowerLevel.valueOf(it.power) }.getOrNull() }
                    ?: PowerLevel.MEDIUM,
                speed = profile?.speed ?: 2,
                mode = OperatingMode.AUTOMATIC,
                inputMode = InputMode.LIVE,
            )
            hidePanel()
        }
    }

    /** Returns a Persian hint for the first missing prerequisite, or null. */
    private suspend fun missingPrerequisites(): String? {
        if (EngineSession.gestureDispatcher == null) {
            return "Accessibility فعال نیست. یک‌بار از تنظیمات گوشی، سرویس «ورودی Black Blast AI» را فعال کنید."
        }
        if (TrayPointsStore(applicationContext).rawPoints().size != 3) {
            return "نقاط ثبت نشده‌اند. از «مدیریت نقاط» محل سه قطعهٔ پایین بازی را ثبت کنید."
        }
        if (!ScreenReaderService.isRunning) {
            return "دید بازی فعال نیست. دکمهٔ شروع را دوباره بزنید تا اجازهٔ خواندن صفحه پرسیده شود."
        }
        return null
    }

    private fun observeEngine() {
        scope.launch {
            EngineSession.state.collectLatest { refreshPanel(it) }
        }
    }

    private fun refreshPanel(state: com.blackblast.agent.engine.EngineUiState) {
        val v = views ?: return
        v.status.text = when (state.status) {
            EngineStatus.IDLE -> "موتور: متوقف"
            EngineStatus.RUNNING -> "موتور: فعال — حرکت ${state.sessionMoves}، امتیاز ${state.sessionScore}"
            EngineStatus.PAUSED -> "موتور: مکث"
            EngineStatus.NEEDS_ATTENTION -> "موتور: نیازمند بررسی"
        }
        v.toggle.text = if (state.status == EngineStatus.IDLE) "شروع موتور" else "توقف موتور"
        state.liveHint?.let { v.hint.text = it }
    }

    // -------------------------------------------------------- points capture

    /** Transparent full-screen overlay: taps register the three tray slots. */
    private fun startPointsCapture() {
        hidePanel()
        val taps = ArrayList<Pair<Float, Float>>()
        val density = resources.displayMetrics.density

        val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFD54F")
            style = Paint.Style.STROKE
            strokeWidth = 5 * density
        }
        val markerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#66FFD54F")
            style = Paint.Style.FILL
        }

        val markers = object : View(this) {
            var points: List<Pair<Float, Float>> = emptyList()
            var ghosts: List<Pair<Float, Float>> = emptyList()
            override fun onDraw(canvas: Canvas) {
                ghosts.forEach { (x, y) ->
                    canvas.drawCircle(x, y, 16 * density, markerPaint)
                }
                points.forEachIndexed { index, (x, y) ->
                    canvas.drawCircle(x, y, 22 * density, markerFill)
                    canvas.drawCircle(x, y, 22 * density, markerPaint)
                }
            }
        }

        val title = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
        }
        val progress = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#FFE0B2"))
            setPadding(0, dp(4), 0, 0)
        }
        val topCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(Color.parseColor("#E24B0F0F"), 16f)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(title)
            addView(progress)
        }

        fun updateHint() {
            val step = taps.size + 1
            title.text = if (step <= 3) "ثبت نقاط — قطعهٔ $step از ۳" else "در حال ذخیره…"
            progress.text = when {
                taps.isEmpty() -> "محل دقیق قطعهٔ اول در پایین بازی را لمس کنید."
                taps.size == 1 -> "عالی! حالا قطعهٔ دوم را لمس کنید."
                taps.size == 2 -> "حالا قطعهٔ سوم را لمس کنید."
                else -> "در حال اعتبارسنجی و ذخیره…"
            }
        }

        val reset = Button(this).apply {
            text = "بازنشانی"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                taps.clear()
                markers.points = emptyList()
                markers.invalidate()
                updateHint()
            }
        }
        val cancel = Button(this).apply {
            text = "انصراف"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                removeWindow(captureOverlay)
                captureOverlay = null
                showPanel()
            }
        }
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(reset)
            addView(cancel)
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#33000000"))
            addView(markers, FrameLayout.LayoutParams(-1, -1))
            addView(topCard, FrameLayout.LayoutParams(-2, -2).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; topMargin = dp(40) })
            addView(bottomBar, FrameLayout.LayoutParams(-2, -2).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; bottomMargin = dp(40) })
        }
        // Touches anywhere on the overlay register a point (buttons consume their own clicks).
        root.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                if (taps.size < 3) {
                    taps.add(event.rawX to event.rawY)
                    markers.points = taps.toList()
                    markers.invalidate()
                    updateHint()
                    if (taps.size == 3) {
                        scope.launch {
                            delay(250)
                            finishCapture(taps)
                        }
                    }
                }
                true
            } else {
                false
            }
        }

        val metrics = resources.displayMetrics
        @Suppress("DEPRECATION")
        val rotation = (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        // Show already-registered points as ghosts for orientation.
        scope.launch {
            val existing = TrayPointsStore(applicationContext).loadValid(
                metrics.widthPixels, metrics.heightPixels, rotation,
            )
            existing?.let {
                markers.ghosts = it.points.map { p -> p.x to p.y }
                markers.invalidate()
            }
        }

        updateHint()
        windowManager.addView(
            root,
            overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                0, 0,
            ),
        )
        captureOverlay = root
        AppLogger.log(LogLevel.INFO, LogCategory.POINTS, "FloatingWindowService", "captureStart", "STARTED",
            "حالت ثبت نقاط روی همان صفحهٔ فعلی باز شد (بدون خروج از بازی).")
    }

    /**
     * Persists the captured points, re-reads them from storage and verifies.
     * "ثبت شد" is shown ONLY when the read-back matches; storage failures show
     * the real error per point.
     */
    private suspend fun finishCapture(taps: List<Pair<Float, Float>>) {
        val metrics = resources.displayMetrics
        @Suppress("DEPRECATION")
        val rotation = (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        val tray = TraySlotCenters(
            p1 = TrayPoint(taps[0].first, taps[0].second),
            p2 = TrayPoint(taps[1].first, taps[1].second),
            p3 = TrayPoint(taps[2].first, taps[2].second),
            screenW = metrics.widthPixels,
            screenH = metrics.heightPixels,
            rotation = rotation,
        )
        if (!tray.isValid()) {
            EngineSession.submitEvent("ثبت نقاط نامعتبر بود: سه نقطه باید جدا و روی صفحه باشند.")
            AppLogger.log(LogLevel.WARNING, LogCategory.POINTS, "FloatingWindowService", "captureValidate",
                "INVALID", "اعتبارسنجی هندسی ناموفق: ${tray.describe()}")
            showCaptureResult(null, emptyList(), "نامعتبر — سه نقطه باید جدا و روی صفحه باشند")
            return
        }
        val t0 = System.nanoTime()
        val results = TrayPointsStore(applicationContext)
            .saveAndVerify(tray.points, tray.screenW, tray.screenH, tray.rotation)
        val durationMs = (System.nanoTime() - t0) / 1_000_000
        val allVerified = results.all { it.verified }
        val lines = results.map { r ->
            val n = r.index + 1
            when {
                r.verified -> "نقطهٔ $n: ذخیره و تأیید شد"
                r.saved -> "نقطهٔ $n: ذخیره شد اما تأیید نشد — ${r.error}"
                else -> "نقطهٔ $n: خطای ذخیره‌سازی — ${r.error}"
            }
        }
        for (r in results) {
            AppLogger.log(
                if (r.verified) LogLevel.INFO else LogLevel.ERROR,
                LogCategory.STORAGE, "TrayPointsStore", "saveAndVerify",
                if (r.verified) "VERIFIED" else "FAILED",
                "نقطهٔ ${r.index + 1}: (${tray.points[r.index].x}, ${tray.points[r.index].y})",
                durationMs = durationMs, error = r.error,
            )
        }
        if (allVerified) {
            EngineSession.submitEvent("نقاط سه قطعه ذخیره و تأیید شد: ${tray.describe()}")
        } else {
            EngineSession.submitEvent("ذخیره‌سازی نقاط کامل تأیید نشد؛ جزئیات در گزارش‌ها.")
        }
        showCaptureResult(allVerified, lines, if (allVerified) "✓ هر سه نقطه ذخیره و تأیید شد" else "ذخیره‌سازی ناقص — دوباره تلاش کنید")
    }

    /** Shows the verification verdict on the overlay, then returns to the panel. */
    private suspend fun showCaptureResult(allVerified: Boolean?, lines: List<String>, headline: String) {
        captureOverlay?.let { overlay ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = roundedBackground(
                    when {
                        allVerified == true -> Color.parseColor("#CC1C6B3C")
                        allVerified == null -> Color.parseColor("#CC8A4B0F")
                        else -> Color.parseColor("#CCB3261E")
                    }, 16f,
                )
                TextView(this@FloatingWindowService).apply {
                    text = headline
                    textSize = 16f
                    setTextColor(Color.WHITE)
                }.also { addView(it) }
                lines.forEach { line ->
                    TextView(this@FloatingWindowService).apply {
                        text = line
                        textSize = 13f
                        setTextColor(Color.WHITE)
                        setPadding(0, dp(4), 0, 0)
                    }.also { addView(it) }
                }
            }
            overlay.addView(card, FrameLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER })
            delay(1600)
        }
        removeWindow(captureOverlay)
        captureOverlay = null
        showPanel()
    }

    companion object {
        private const val CHANNEL_ID = "engine_channel"
        private const val NOTIF_ID = 101
        private const val ACTION_STOP = "com.blackblast.agent.STOP"

        @Volatile
        private var isRunning: Boolean = false

        /** Starts the floating panel service exactly once. */
        fun ensureStarted(context: Context) {
            if (isRunning) return
            val intent = Intent(context, FloatingWindowService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
