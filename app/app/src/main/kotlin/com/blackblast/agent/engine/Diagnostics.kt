package com.blackblast.agent.engine

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.ProfileRepository
import com.blackblast.engine.Evaluator
import com.blackblast.engine.Pieces
import com.blackblast.engine.PowerLevel
import com.blackblast.engine.PredictiveAgent
import com.blackblast.engine.Rules
import com.blackblast.engine.SearchStats
import java.io.File

enum class CheckStatus { PASS, WARN, FAIL, NOT_RUN }

data class CheckResult(
    val id: String,
    val title: String,
    val status: CheckStatus,
    val detail: String,
)

/**
 * The in-app diagnostics suite. Every check performs a real probe; no result
 * is fabricated. Checks that need hardware permissions report WARN/FAIL with
 * the exact reason.
 */
class Diagnostics(private val context: Context) {

    suspend fun runAll(): List<CheckResult> {
        val results = listOf(
        checkPermissions(),
        checkService(),
        checkPoints(),
        checkResources(),
        checkAnalysisEngine(),
        checkDecisionEngine(),
        checkInputInterface(),
        checkScreenReader(),
        checkStorageHealth(),
        checkDeviceCompat(),
        )
        results.forEach { r ->
            com.blackblast.agent.log.AppLogger.log(
                when (r.status) {
                    CheckStatus.PASS -> com.blackblast.agent.log.LogLevel.INFO
                    CheckStatus.WARN -> com.blackblast.agent.log.LogLevel.WARNING
                    CheckStatus.FAIL -> com.blackblast.agent.log.LogLevel.ERROR
                    CheckStatus.NOT_RUN -> com.blackblast.agent.log.LogLevel.DEBUG
                },
                com.blackblast.agent.log.LogCategory.DIAGNOSTICS,
                "Diagnostics", r.id, r.status.name, r.title + " — " + r.detail,
            )
        }
        return results
    }

    private fun checkPermissions(): CheckResult {
        val issues = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            issues += "اعلان‌ها"
        }
        if (!android.provider.Settings.canDrawOverlays(context)) {
            issues += "نمایش روی سایر برنامه‌ها"
        }
        return when {
            issues.isEmpty() -> CheckResult("permissions", "بررسی مجوزها", CheckStatus.PASS, "همهٔ مجوزهای ضروری فعال است.")
            issues.size == 1 -> CheckResult("permissions", "بررسی مجوزها", CheckStatus.WARN, "نیازمند فعال‌سازی: ${issues.joinToString()}")
            else -> CheckResult("permissions", "بررسی مجوزها", CheckStatus.FAIL, "نیازمند فعال‌سازی: ${issues.joinToString()}")
        }
    }

    private suspend fun checkService(): CheckResult = try {
        val db = DatabaseProvider.get(context)
        val count = db.sessionReportDao().count()
        CheckResult("service", "بررسی وضعیت سرویس", CheckStatus.PASS, "پایگاه دادهٔ محلی پاسخ می‌دهد ($count گزارش ثبت‌شده).")
    } catch (e: Exception) {
        CheckResult("service", "بررسی وضعیت سرویس", CheckStatus.FAIL, "خطای پایگاه داده: ${e.message}")
    }

    private suspend fun checkPoints(): CheckResult = try {
        val store = com.blackblast.agent.data.TrayPointsStore(context)
        val metrics = context.resources.displayMetrics
        @Suppress("DEPRECATION")
        val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager)
            .defaultDisplay.rotation
        val raw = store.rawPoints()
        when {
            raw.size != 3 ->
                CheckResult("points", "بررسی نقاط سه قطعه", CheckStatus.NOT_RUN, "نقاط هنوز ثبت نشده‌اند (۳ از ۳ لازم است).")
            else -> {
                val tray = store.loadValid(metrics.widthPixels, metrics.heightPixels, rotation)
                if (tray != null) {
                    CheckResult(
                        "points", "بررسی نقاط سه قطعه", CheckStatus.PASS,
                        "نقاط معتبر و هماهنگ با صفحه هستند. ${tray.describe()}",
                    )
                } else {
                    CheckResult(
                        "points", "بررسی نقاط سه قطعه", CheckStatus.FAIL,
                        "نقاط ذخیره‌شده با وضعیت فعلی صفحه (اندازه/چرخش) هماهنگ نیستند؛ دوباره ثبت کنید.",
                    )
                }
            }
        }
    } catch (e: Exception) {
        CheckResult("points", "بررسی نقاط سه قطعه", CheckStatus.FAIL, "خطا: ${e.message}")
    }

    private fun checkResources(): CheckResult = try {
        val dir = File(context.filesDir, "diag").apply { mkdirs() }
        val probe = File(dir, "probe.txt")
        probe.writeText("ok")
        val ok = probe.readText() == "ok"
        probe.delete()
        if (ok) CheckResult("resources", "بررسی منابع محلی", CheckStatus.PASS, "خواندن/نوشتن فایل محلی برقرار است.")
        else CheckResult("resources", "بررسی منابع محلی", CheckStatus.FAIL, "نوشتن فایل محلی ممکن نیست.")
    } catch (e: Exception) {
        CheckResult("resources", "بررسی منابع محلی", CheckStatus.FAIL, "خطا: ${e.message}")
    }

    private fun checkAnalysisEngine(): CheckResult = try {
        val empty = 0uL
        val rect = Evaluator.largestEmptyRect(empty)
        val comps = Evaluator.emptyComponents(empty)
        if (rect == 64 && comps == 1) {
            CheckResult("analysis", "آزمایش موتور تحلیل", CheckStatus.PASS, "تحلیل صفحه درست عمل می‌کند (rect=64).")
        } else {
            CheckResult("analysis", "آزمایش موتور تحلیل", CheckStatus.FAIL, "نتیجهٔ تحلیل غیرمنتظره: rect=$rect comps=$comps")
        }
    } catch (e: Exception) {
        CheckResult("analysis", "آزمایش موتور تحلیل", CheckStatus.FAIL, "خطا: ${e.message}")
    }

    private fun checkDecisionEngine(): CheckResult = try {
        val agent = PredictiveAgent(PowerLevel.LOW, seed = 1L)
        val stats = SearchStats()
        val t0 = System.nanoTime()
        val plan = agent.think(0uL, listOf(Pieces.byId("sq2"), Pieces.byId("line3h"), Pieces.byId("dot")), 0, budgetMs = 400, stats = stats)
        val ms = (System.nanoTime() - t0) / 1_000_000
        if (plan?.firstMove != null) {
            CheckResult("decision", "آزمایش موتور تصمیم‌گیری", CheckStatus.PASS, "تصمیم در ${ms}ms با ${stats.nodes} گره تولید شد.")
        } else {
            CheckResult("decision", "آزمایش موتور تصمیم‌گیری", CheckStatus.FAIL, "موتور نتوانست تصمیم بگیرد.")
        }
    } catch (e: Exception) {
        CheckResult("decision", "آزمایش موتور تصمیم‌گیری", CheckStatus.FAIL, "خطا: ${e.message}")
    }

    private fun checkInputInterface(): CheckResult {
        val accessibilityReady = EngineSession.gestureDispatcher != null
        return if (accessibilityReady) {
            CheckResult("input", "آزمایش رابط ورودی", CheckStatus.PASS, "مسیر ورودی Accessibility متصل است.")
        } else {
            CheckResult(
                "input", "آزمایش رابط ورودی", CheckStatus.WARN,
                "Accessibility متصل نیست؛ مسیر آزمایشی داخلی (Lab) در دسترس است. برای بازی واقعی سرویس Accessibility را فعال کنید.",
            )
        }
    }

    private fun checkScreenReader(): CheckResult {
        val perception = EngineSession.state.value.perception
        val fresh = perception != null && System.currentTimeMillis() - perception.timestamp < 3000
        return when {
            !com.blackblast.agent.perception.ScreenReaderService.isRunning ->
                CheckResult(
                    "reader", "آزمایش دید بازی", CheckStatus.NOT_RUN,
                    "سرویس خواندن صفحه فعال نیست. برای بازی واقعی، «فعال‌سازی دید بازی» را بزنید.",
                )
            fresh && perception!!.board != null && perception.boardRect != null ->
                CheckResult(
                    "reader", "آزمایش دید بازی", CheckStatus.PASS,
                    "صفحهٔ بازی شناسایی و خوانده می‌شود (اطمینان: ${(perception!!.confidence * 100).toInt()}٪).",
                )
            else ->
                CheckResult(
                    "reader", "آزمایش دید بازی", CheckStatus.WARN,
                    "سرویس فعال است اما خوانش تازه‌ای از صفحه دریافت نشده است؛ کالیبراسیون را بررسی کنید.",
                )
        }
    }

    private fun checkStorageHealth(): CheckResult = try {
        val stat = StatFs(context.filesDir.absolutePath)
        val freeMb = stat.availableBytes / (1024 * 1024)
        when {
            freeMb < 50 -> CheckResult("storage", "بررسی سلامت ذخیره‌سازی", CheckStatus.FAIL, "فقط ${freeMb}MB فضا باقی مانده است.")
            freeMb < 500 -> CheckResult("storage", "بررسی سلامت ذخیره‌سازی", CheckStatus.WARN, "${freeMb}MB فضا باقی مانده است.")
            else -> CheckResult("storage", "بررسی سلامت ذخیره‌سازی", CheckStatus.PASS, "${freeMb}MB فضای آزاد موجود است.")
        }
    } catch (e: Exception) {
        CheckResult("storage", "بررسی سلامت ذخیره‌سازی", CheckStatus.FAIL, "خطا: ${e.message}")
    }

    private fun checkDeviceCompat(): CheckResult {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalGb = info.totalMem / (1024.0 * 1024 * 1024)
        return when {
            Build.VERSION.SDK_INT < 26 -> CheckResult("device", "بررسی سازگاری دستگاه", CheckStatus.FAIL, "نسخهٔ اندروید پایین‌تر از حداقل است.")
            totalGb < 2.0 -> CheckResult("device", "بررسی سازگاری دستگاه", CheckStatus.WARN, "حافظهٔ دستگاه کم است (${ "%.1f".format(totalGb) }GB).")
            else -> CheckResult(
                "device", "بررسی سازگاری دستگاه", CheckStatus.PASS,
                "Android ${Build.VERSION.RELEASE}، ${"%.1f".format(totalGb)}GB RAM، ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}",
            )
        }
    }
}
