package com.blackblast.agent.log

import android.content.Context
import com.blackblast.agent.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Status of a report-upload attempt. Every state is produced by real code paths. */
sealed class SendStatus {
    data object Preparing : SendStatus()
    data class NotConfigured(val reason: String) : SendStatus()
    data class Sending(val endpoint: String) : SendStatus()
    data class Success(val httpCode: Int, val trackingId: String?, val durationMs: Long) : SendStatus()
    data class ConnectionError(val message: String, val willRetry: Boolean) : SendStatus()
}

/**
 * Uploads the diagnostic ZIP to the project's report endpoint.
 *
 * IMPORTANT (honest limitation): this project has NO server infrastructure.
 * The endpoint must be configured by the user in settings; until a real
 * endpoint exists, the uploader reports [SendStatus.NotConfigured] instead of
 * pretending a server answered. Credentials are never stored in code; only
 * HTTPS endpoints are accepted; sending happens only on explicit user action.
 */
class ReportUploader(private val context: Context) {

    suspend fun send(onStatus: (SendStatus) -> Unit) {
        onStatus(SendStatus.Preparing)
        val settings = SettingsRepository(context).current()
        val endpoint = settings.reportEndpoint.trim()
        if (endpoint.isEmpty()) {
            onStatus(SendStatus.NotConfigured("هیچ سروری برای ارسال گزارش پیکربندی نشده است."))
            AppLogger.log(
                LogLevel.WARNING, LogCategory.NETWORK, "ReportUploader", "send", "NOT_CONFIGURED",
                "ارسال گزارش انجام نشد: سرور پیکربندی نشده است.",
            )
            return
        }
        if (!endpoint.startsWith("https://")) {
            onStatus(SendStatus.NotConfigured("آدرس سرور باید با https:// شروع شود."))
            return
        }

        val zip = LogsExporter.exportZip(context)
        onStatus(SendStatus.Sending(endpoint))
        AppLogger.log(
            LogLevel.INFO, LogCategory.NETWORK, "ReportUploader", "prepare", "SUCCESS",
            "گزارش آماده شد (${zip.length()} بایت).",
        )

        var lastError: IOException? = null
        for (attempt in 1..2) {
            try {
                val t0 = System.nanoTime()
                val (code, trackingId) = upload(zip, endpoint)
                val durationMs = (System.nanoTime() - t0) / 1_000_000
                if (code in 200..299) {
                    AppLogger.log(
                        LogLevel.INFO, LogCategory.NETWORK, "ReportUploader", "send", "SUCCESS",
                        "ارسال موفق (کد $code)" + (trackingId?.let { " — شناسه پیگیری: $it" } ?: ""),
                        durationMs = durationMs,
                    )
                    onStatus(SendStatus.Success(code, trackingId, durationMs))
                    return
                }
                lastError = IOException("HTTP $code")
                AppLogger.log(
                    LogLevel.ERROR, LogCategory.NETWORK, "ReportUploader", "send", "HTTP_ERROR",
                    "سرور پاسخ $code داد.", durationMs = durationMs,
                    error = "HTTP $code",
                )
            } catch (e: IOException) {
                lastError = e
                AppLogger.log(
                    LogLevel.ERROR, LogCategory.NETWORK, "ReportUploader", "send", "CONNECTION_ERROR",
                    "خطای ارتباط: ${e.message}", error = e.toString(),
                )
            }
            if (attempt == 1) {
                onStatus(SendStatus.ConnectionError(lastError?.message ?: "خطای ارتباط", willRetry = true))
                kotlinx.coroutines.delay(2000)
            }
        }
        onStatus(SendStatus.ConnectionError(lastError?.message ?: "خطای ارتباط", willRetry = false))
    }

    private suspend fun upload(zip: File, endpoint: String): Pair<Int, String?> =
        withContext(Dispatchers.IO) {
            val connection = URL(endpoint).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("Content-Type", "application/zip")
                connection.setRequestProperty("X-Report-Session", AppLogger.sessionId)
                connection.outputStream.use { os -> zip.inputStream().use { it.copyTo(os) } }
                val code = connection.responseCode
                val body = connection.inputStream?.bufferedReader()?.use { it.readText() } ?: ""
                val trackingId: String? = runCatching {
                    val json = JSONObject(body)
                    json.optString("tracking_id", json.optString("trackingId", json.optString("id", null)))
                }.getOrNull()
                code to trackingId
            } finally {
                connection.disconnect()
            }
        }
}
