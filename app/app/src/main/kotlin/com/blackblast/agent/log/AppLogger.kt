package com.blackblast.agent.log

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Application-wide logger. Every record goes to:
 *  - the in-memory [LogStore] (UI + copy + export),
 *  - `logs/app.log` (all levels),
 *  - `logs/errors.log` (WARNING and above).
 *
 * Files are rotated (one `.old` generation kept) and sanitized — token-like
 * patterns are redacted before anything is written to disk.
 */
object AppLogger {

    @Volatile
    private var initialised = false
    val sessionId: String = UUID.randomUUID().toString().take(12)
    var appVersion: String = "unknown"
        private set

    val store = LogStore()
    private val _live = MutableStateFlow<List<LogEntry>>(emptyList())
    val live: StateFlow<List<LogEntry>> = _live

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var logsDir: File? = null

    fun init(context: Context, version: String) {
        if (initialised) return
        synchronisedInit(context, version)
    }

    @Synchronized
    private fun synchronisedInit(context: Context, version: String) {
        if (initialised) return
        appVersion = version
        logsDir = File(context.filesDir, "logs").apply { mkdirs() }
        initialised = true
    }

    /** Sanitizes secrets out of any text before it reaches disk. */
    fun sanitize(text: String): String = text
        .replace(Regex("github_pat_[A-Za-z0-9_]+"), "[REDACTED-TOKEN]")
        .replace(Regex("(?i)bearer\\s+\\S+"), "[REDACTED-AUTH]")
        .replace(Regex("https?://\\S+@\\S+"), "[REDACTED-URL]")

    fun log(
        level: LogLevel,
        category: LogCategory,
        component: String,
        operation: String,
        status: String = "SUCCESS",
        message: String = "",
        durationMs: Long? = null,
        error: String? = null,
        throwable: Throwable? = null,
    ) {
        val lv = level
        val cat = category
        val comp = component
        val op = operation
        val st = status
        val dur = durationMs
        val msg = sanitize(message)
        val err = error?.let(::sanitize)
        val trace = throwable?.let { t -> sanitize(t.stackTraceToString().take(4000)) }
        val entry = store.add {
            this.sessionId = this@AppLogger.sessionId
            this.level = lv
            this.category = cat
            this.component = comp
            this.operation = op
            this.status = st
            this.durationMs = dur
            this.message = msg
            this.error = err
            this.stackTrace = trace
        }
        _live.value = store.all().takeLast(500)
        persistAsync(entry)
    }

    fun info(category: LogCategory, component: String, operation: String, message: String, status: String = "SUCCESS") =
        log(LogLevel.INFO, category, component, operation, status, message)

    fun warning(category: LogCategory, component: String, operation: String, message: String, status: String = "WARNING") =
        log(LogLevel.WARNING, category, component, operation, status, message)

    fun error(
        category: LogCategory,
        component: String,
        operation: String,
        message: String,
        throwable: Throwable? = null,
        status: String = "FAILED",
    ) = log(LogLevel.ERROR, category, component, operation, status, message, error = throwable?.toString(), throwable = throwable)

    private fun persistAsync(entry: LogEntry) {
        val dir = logsDir ?: return
        ioScope.launch {
            runCatching {
                appendLine(File(dir, "app.log"), LogStore.formatLine(entry))
                if (entry.level >= LogLevel.WARNING) {
                    appendLine(File(dir, "errors.log"), LogStore.formatBlock(entry))
                }
            }
        }
    }

    private fun appendLine(file: File, line: String) {
        rotateIfNeeded(file)
        file.appendText(if (file.exists()) "\n$line" else line)
    }

    private fun rotateIfNeeded(file: File) {
        if (file.length() > 1_500_000) {
            val old = File(file.parentFile, file.name + ".old")
            old.delete()
            file.renameTo(old)
        }
    }

    fun appLogFile(): File? = logsDir?.let { File(it, "app.log") }
    fun errorsLogFile(): File? = logsDir?.let { File(it, "errors.log") }

    /** Clears memory + files. The clear action itself is logged afterwards. */
    fun clearAll() {
        store.clear()
        _live.value = emptyList()
        logsDir?.let { dir ->
            File(dir, "app.log").delete()
            File(dir, "app.log.old").delete()
            File(dir, "errors.log").delete()
            File(dir, "errors.log.old").delete()
        }
    }
}
