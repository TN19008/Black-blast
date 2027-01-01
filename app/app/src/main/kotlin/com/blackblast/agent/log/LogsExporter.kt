package com.blackblast.agent.log

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Exports a diagnostic ZIP: app.log, errors.log, system-info.txt and
 * session-info.txt. Contains no tokens, credentials or private identifiers.
 */
object LogsExporter {

    private val stampFormat = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)

    fun exportZip(context: Context): File {
        val dir = File(context.cacheDir, "logs").apply { mkdirs() }
        val zip = File(dir, "blackblast-report-${stampFormat.format(Date())}.zip")
        ZipOutputStream(zip.outputStream().buffered()).use { out ->
            fun put(name: String, text: String) {
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }

            val appLog = AppLogger.appLogFile()
            val errLog = AppLogger.errorsLogFile()
            put("app.log", if (appLog?.exists() == true) appLog.readText() else "(خالی)")
            put("errors.log", if (errLog?.exists() == true) errLog.readText() else "(خالی)")
            put("system-info.txt", systemInfo(context))
            put("session-info.txt", sessionInfo())
        }
        return zip
    }

    fun systemInfo(context: Context): String = buildString {
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("دستگاه: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}")
        val metrics = context.resources.displayMetrics
        appendLine("نمایشگر: ${metrics.widthPixels}x${metrics.heightPixels}px, density=${metrics.density}")
        appendLine("نسخه برنامه: ${AppLogger.appVersion}")
    }

    private fun sessionInfo(): String = buildString {
        appendLine("شناسه اجرا: ${AppLogger.sessionId}")
        val entries = AppLogger.store.all()
        appendLine("تعداد رکوردهای این اجرا: ${entries.size}")
        appendLine("خطاها: ${AppLogger.store.countByLevel(LogLevel.ERROR)} ERROR / ${AppLogger.store.countByLevel(LogLevel.CRITICAL)} CRITICAL")
        val lastEngine = AppLogger.store.lastEngineStartMs
        appendLine(
            if (lastEngine > 0) "آخرین اجرای موتور اصلی: ${LogStore.timeString(lastEngine)}"
            else "موتور اصلی در این اجرا فعال نشده است.",
        )
        val engineRuns = entries.count { it.category == LogCategory.ENGINE && it.operation == "start" && it.status == "SUCCESS" }
        appendLine("تعداد اجراهای موتور اصلی: $engineRuns")
    }
}
