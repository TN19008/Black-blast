package com.blackblast.agent.perception

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import com.blackblast.agent.MainActivity
import com.blackblast.agent.data.TrayPointsStore
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.log.AppLogger
import com.blackblast.agent.log.LogCategory
import com.blackblast.agent.log.LogLevel
import com.blackblast.agent.engine.PerceptionState
import com.blackblast.engine.BoardLocator
import com.blackblast.engine.BoardRect
import com.blackblast.engine.Perception
import com.blackblast.engine.Piece
import com.blackblast.engine.TraySlotCenters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reads the real game screen through MediaProjection (user consent required)
 * and publishes board + tray readings to the engine session.
 *
 * Geometry model:
 *  - the three tray-slot centres come from the points the user registered
 *    (stored in Room and validated against the current screen);
 *  - the board rectangle is auto-detected from the captured frame with
 *    [BoardLocator] and cached between frames.
 */
class ScreenReaderService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var loopJob: Job? = null
    private var bitmapW = 0
    private var bitmapH = 0
    private var scaleX = 1f
    private var scaleY = 1f
    private var screenW = 0
    private var screenH = 0

    @Volatile
    private var cachedBoard: BoardRect? = null
    private var frameCounter = 0
    private var boardSeenLogged = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotification()
        val data = pendingData
        pendingData = null
        if (data == null) {
            stopSelf()
            return
        }
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, data)
        val metrics: DisplayMetrics = resources.displayMetrics
        screenW = metrics.widthPixels
        screenH = metrics.heightPixels
        bitmapW = (screenW / 2).coerceAtLeast(320)
        bitmapH = (screenH / 2).coerceAtLeast(320)
        scaleX = bitmapW.toFloat() / screenW
        scaleY = bitmapH.toFloat() / screenH
        imageReader = ImageReader.newInstance(bitmapW, bitmapH, PixelFormat.RGBA_8888, 2)
        virtualDisplay = projection?.createVirtualDisplay(
            "blackblast-reader",
            bitmapW, bitmapH, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, null,
        )
        isRunning = true
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, null)
        loopJob = scope.launch { readLoop() }
        EngineSession.submitEvent("دید بازی فعال شد.")
        AppLogger.log(LogLevel.INFO, LogCategory.INPUT, "ScreenReaderService", "onCreate", "SUCCESS",
            "دید بازی (MediaProjection) فعال شد — خواندن صفحه آغاز می‌شود.")
    }

    private suspend fun readLoop() {
        while (scope.isActive && loopJob?.isActive == true) {
            val image = imageReader?.acquireLatestImage()
            if (image != null) {
                try {
                    val bitmap = toBitmap(image)
                    if (bitmap != null) {
                        analyze(bitmap)
                    }
                } finally {
                    image.close()
                }
            }
            delay(350)
        }
    }

    private fun toBitmap(image: Image): Bitmap? = runCatching {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val bitmap = Bitmap.createBitmap(bitmapW, bitmapH, Bitmap.Config.ARGB_8888)
        if (pixelStride == 4 && rowStride == bitmapW * 4) {
            buffer.rewind()
            bitmap.copyPixelsFromBuffer(buffer)
        } else {
            val pixels = IntArray(bitmapW * bitmapH)
            for (y in 0 until bitmapH) {
                buffer.position(y * rowStride)
                for (x in 0 until bitmapW) {
                    pixels[y * bitmapW + x] = buffer.int
                }
            }
            bitmap.setPixels(pixels, 0, bitmapW, 0, 0, bitmapW, bitmapH)
        }
        bitmap
    }.getOrNull()

    private suspend fun analyze(bitmap: Bitmap) = withContext(Dispatchers.Default) {
        val tray = TrayPointsStore(applicationContext)
            .loadValid(screenW, screenH, currentRotation())
        if (tray == null) {
            EngineSession.submitPerception(
                PerceptionState(
                    board = null,
                    confidence = 0f,
                    timestamp = System.currentTimeMillis(),
                ),
            )
            return@withContext
        }

        val sampler: (Float, Float) -> Int? = { x, y ->
            val px = (x * scaleX).toInt()
            val py = (y * scaleY).toInt()
            if (px in 0 until bitmapW && py in 0 until bitmapH) bitmap.getPixel(px, py) else null
        }

        // Board detection: cached, re-detected periodically or when missing.
        frameCounter++
        if (cachedBoard == null || frameCounter % 20 == 0) {
            cachedBoard = BoardLocator.detect(screenW, screenH) { nx, ny ->
                val px = (nx * bitmapW).toInt()
                val py = (ny * bitmapH).toInt()
                if (px in 0 until bitmapW && py in 0 until bitmapH) bitmap.getPixel(px, py) else null
            }
        }
        val rect = cachedBoard

        val board = if (rect != null) {
            Perception.readBoard { r, c ->
                val (cx, cy) = rect.cellCenter(r, c)
                sampler(cx, cy)
            }
        } else {
            null
        }

        val pieces = ArrayList<Piece?>(3)
        val centroids = ArrayList<Pair<Float, Float>?>(3)
        var matched = 0
        for (slot in 0 until 3) {
            val (cx, cy) = tray.points[slot].let { it.x to it.y }
            val cell = rect?.cellSize ?: tray.averageSpacing() / 2.6f
            val cells = Perception.trayCells(cx, cy, cell, sampler)
            val piece = Perception.matchPiece(cells)
            pieces += piece
            if (piece != null) matched++
            centroids += centroidOf(cx, cy, cell, sampler)
        }
        if (rect != null && !boardSeenLogged) {
            boardSeenLogged = true
            AppLogger.log(LogLevel.INFO, LogCategory.INPUT, "ScreenReaderService", "boardDetect", "DETECTED",
                "صفحهٔ بازی شناسایی شد: چپ=${"%.0f".format(rect.left)} بالا=${"%.0f".format(rect.top)} " +
                    "خانه=${"%.1f".format(rect.cellSize)}px — قطعات شناسایی‌شده: $matched از ۳")
        } else if (rect == null && boardSeenLogged) {
            boardSeenLogged = false
            AppLogger.log(LogLevel.WARNING, LogCategory.INPUT, "ScreenReaderService", "boardDetect", "LOST",
                "صفحهٔ بازی دیگر شناسایی نمی‌شود (بازی بسته یا صفحه عوض شده است).")
        }
        val confidence = (matched / 3f) * 0.5f + (if (rect != null) 0.5f else 0f)
        EngineSession.submitPerception(
            PerceptionState(
                board = board,
                pieces = pieces,
                centroids = centroids,
                boardRect = rect,
                slots = tray.points.map { it.x to it.y },
                confidence = confidence,
                timestamp = System.currentTimeMillis(),
            ),
        )
    }

    /** Pixel centroid of the vivid (block) pixels around a tray slot. */
    private fun centroidOf(
        cx: Float,
        cy: Float,
        cell: Float,
        sampler: (Float, Float) -> Int?,
    ): Pair<Float, Float>? {
        var sumX = 0f
        var sumY = 0f
        var count = 0
        val reach = 2.6f * cell
        val steps = 26
        for (i in 0..steps) {
            for (j in 0..steps) {
                val x = cx - reach + (2 * reach) * i / steps
                val y = cy - reach + (2 * reach) * j / steps
                val color = sampler(x, y) ?: continue
                if (Perception.isVivid(color)) {
                    sumX += x; sumY += y; count++
                }
            }
        }
        return if (count > 12) (sumX / count) to (sumY / count) else null
    }

    private fun currentRotation(): Int {
        @Suppress("DEPRECATION")
        return (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.rotation
    }

    private fun startForegroundWithNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(CHANNEL_ID, "دید بازی", NotificationManager.IMPORTANCE_LOW)
        manager.createNotificationChannel(channel)
        val contentIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this, 2,
            Intent(this, ScreenReaderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Black Blast AI — دید بازی")
            .setContentText("در حال خواندن صفحهٔ بازی (با رضایت شما)")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(contentIntent)
            .addAction(
                @Suppress("DEPRECATION")
                Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "توقف", stopIntent).build(),
            )
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIF_ID, notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        AppLogger.log(LogLevel.INFO, LogCategory.INPUT, "ScreenReaderService", "onDestroy", "STOPPED",
            "دید بازی متوقف شد.")
        isRunning = false
        loopJob?.cancel()
        virtualDisplay?.release()
        projection?.stop()
        imageReader?.close()
        scope.cancel()
        EngineSession.submitEvent("دید بازی غیرفعال شد.")
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "reader_channel"
        private const val NOTIF_ID = 102
        private const val ACTION_STOP = "com.blackblast.agent.STOP_READER"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        private var pendingData: Intent? = null

        fun start(context: Context, consentData: Intent) {
            pendingData = consentData
            val intent = Intent(context, ScreenReaderService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ScreenReaderService::class.java).setAction(ACTION_STOP),
            )
        }
    }
}
