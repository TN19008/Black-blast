package com.blackblast.agent.ui

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.blackblast.agent.data.ControlPointEntity
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.ProfileRepository
import com.blackblast.agent.data.SettingsRepository
import com.blackblast.agent.engine.Calibration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Full-screen transparent capture mode: the user taps three points in order
 * A (top-left cell centre), B (bottom-right cell centre), C (tray centre).
 * The result is validated and stored for the active profile.
 */
class PointsCaptureActivity : Activity() {

    private val taps = ArrayList<Pair<Float, Float>>()
    private lateinit var captureView: CaptureView
    private lateinit var hint: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#66000000")) }
        hint = TextView(this).apply {
            text = "نقطهٔ A: مرکز خانهٔ بالا-چپ صفحهٔ بازی را لمس کنید"
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(32, 64, 32, 24)
        }
        captureView = CaptureView(this)
        root.addView(captureView, FrameLayout.LayoutParams(-1, -1))
        root.addView(hint)
        setContentView(root)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            taps.add(event.x to event.y)
            captureView.taps = taps.toList()
            captureView.invalidate()
            when (taps.size) {
                1 -> hint.text = "نقطهٔ B: مرکز خانهٔ پایین-راست صفحهٔ بازی را لمس کنید"
                2 -> hint.text = "نقطهٔ C: مرکز محل قرارگیری قطعات (پایین صفحه) را لمس کنید"
                3 -> finishCapture()
            }
            return true
        }
        return super.onTouchEvent(event)
    }

    private fun finishCapture() {
        val metrics = resources.displayMetrics
        @Suppress("DEPRECATION")
        val rotation = (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.rotation
        val (ax, ay) = taps[0]
        val (bx, by) = taps[1]
        val (cx, cy) = taps[2]
        val cal = Calibration(ax, ay, bx, by, cx, cy, metrics.widthPixels, metrics.heightPixels, rotation)
        if (!cal.isValid()) {
            Toast.makeText(this, "کالیبراسیون نامعتبر بود؛ دوباره تلاش کنید. ${cal.describe()}", Toast.LENGTH_LONG).show()
            taps.clear()
            captureView.taps = emptyList()
            captureView.invalidate()
            hint.text = "نقطهٔ A: مرکز خانهٔ بالا-چپ صفحهٔ بازی را لمس کنید"
            return
        }
        CoroutineScope(Dispatchers.Main).launch {
            val settings = SettingsRepository(applicationContext).current()
            val repo = ProfileRepository(DatabaseProvider.get(applicationContext))
            repo.savePoints(
                settings.activeProfileId,
                listOf(
                    ControlPointEntity(settings.activeProfileId, "A", ax, ay),
                    ControlPointEntity(settings.activeProfileId, "B", bx, by),
                    ControlPointEntity(settings.activeProfileId, "C", cx, cy),
                ),
            )
            Toast.makeText(
                this@PointsCaptureActivity,
                "نقاط ثبت شد. ${cal.describe()}",
                Toast.LENGTH_LONG,
            ).show()
            setResult(RESULT_OK)
            finish()
        }
    }

    private class CaptureView(context: Context) : View(context) {
        var taps: List<Pair<Float, Float>> = emptyList()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8862E")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 40f
        }

        override fun onDraw(canvas: Canvas) {
            val labels = listOf("A", "B", "C")
            taps.forEachIndexed { index, (x, y) ->
                canvas.drawCircle(x, y, 34f, paint)
                canvas.drawText(labels.getOrElse(index) { "?" }, x - 12f, y + 14f, labelPaint)
            }
        }
    }
}
