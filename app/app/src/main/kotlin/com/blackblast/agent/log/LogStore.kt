package com.blackblast.agent.log

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel { DEBUG, INFO, WARNING, ERROR, CRITICAL }

enum class LogCategory {
    STARTUP, PERMISSIONS, PANEL, POINTS, STORAGE, ENGINE, TEST_ENGINE,
    DRAG, INPUT, SERVICE, RUNTIME, NETWORK, DIAGNOSTICS,
}

/** One immutable log record. All fields are real; nothing is synthesised. */
data class LogEntry(
    val id: Long,
    val timeMs: Long,
    val sessionId: String,
    val level: LogLevel,
    val category: LogCategory,
    val component: String,
    val operation: String,
    val status: String,
    val durationMs: Long?,
    val message: String,
    val error: String?,
    val stackTrace: String?,
)

/**
 * Pure in-memory log store: append, search, filter, format. No Android
 * dependencies so it is fully unit-testable.
 */
class LogStore(private val capacity: Int = 2000) {

    private val entries = ArrayList<LogEntry>(256)
    private var nextId = 1L
    /** Time of the last successful main-engine start, if any. */
    @Volatile
    var lastEngineStartMs: Long = -1
        private set

    @Synchronized
    fun add(configure: LogEntryBuilder.() -> Unit): LogEntry {
        val builder = LogEntryBuilder(nextId)
        builder.configure()
        val built = builder.entry()
        nextId++
        entries.add(built)
        if (entries.size > capacity) entries.removeAt(0)
        if (built.category == LogCategory.ENGINE &&
            built.operation == "start" && built.status == "SUCCESS"
        ) {
            lastEngineStartMs = built.timeMs
        }
        return built
    }

    @Synchronized
    fun all(): List<LogEntry> = ArrayList(entries)

    @Synchronized
    fun clear() = entries.clear()

    fun search(query: String, level: LogLevel?, category: LogCategory?): List<LogEntry> {
        val q = query.trim().lowercase()
        return all().filter { e ->
            (level == null || e.level == level) &&
                (category == null || e.category == category) &&
                (q.isEmpty() || e.message.contains(q, true) ||
                    e.component.contains(q, true) ||
                    e.operation.contains(q, true) ||
                    (e.error?.contains(q, true) == true))
        }
    }

    fun countByLevel(level: LogLevel): Int = all().count { it.level == level }

    companion object {
        private val lineFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

        fun timeString(timeMs: Long): String = lineFormat.format(Date(timeMs))

        /** Compact single line used in the file and the list UI. */
        fun formatLine(e: LogEntry): String =
            buildString {
                append(timeString(e.timeMs))
                append(" [").append(e.level).append(']')
                append(" [").append(e.category).append(']')
                append(' ').append(e.component).append(": ")
                append(e.operation).append(" — ").append(e.status)
                e.durationMs?.let { append(" (").append(it).append("ms)") }
                append(" — ").append(e.message)
                e.error?.let { append(" | خطا: ").append(it) }
                e.stackTrace?.let { append(" | stack: ").append(it.replace('\n', ' ')) }
            }

        /** Full multi-line block used in details and the copied report. */
        fun formatBlock(e: LogEntry): String = buildString {
            appendLine("--- رکورد ${e.id} ---")
            appendLine("زمان: ${timeString(e.timeMs)}")
            appendLine("سطح: ${e.level}")
            appendLine("دسته: ${e.category}")
            appendLine("مؤلفه: ${e.component}")
            appendLine("عملیات: ${e.operation}")
            appendLine("وضعیت: ${e.status}")
            e.durationMs?.let { appendLine("مدت: $it ms") }
            appendLine("پیام: ${e.message}")
            e.error?.let { appendLine("خطا: $it") }
            e.stackTrace?.let {
                appendLine("Stack Trace:")
                appendLine(it)
            }
        }

        /** The complete copyable report: header with session info + every entry. */
        fun formatReport(sessionId: String, appVersion: String, entries: List<LogEntry>): String =
            buildString {
                appendLine("Black Blast AI — گزارش کامل لاگ")
                appendLine("شناسه اجرا: $sessionId")
                appendLine("نسخه برنامه: $appVersion")
                appendLine("تعداد رکوردها: ${entries.size}")
                appendLine(
                    "خطاها (ERROR+CRITICAL): " +
                        entries.count { it.level == LogLevel.ERROR || it.level == LogLevel.CRITICAL },
                )
                appendLine("تاریخ تولید: ${timeString(System.currentTimeMillis())}")
                appendLine("========================================")
                entries.forEach { appendLine(formatLine(it)) }
            }
    }
}

/** Fluent builder so call sites stay one-liners while every field stays real. */
class LogEntryBuilder(private val id: Long) {
    var timeMs: Long = System.currentTimeMillis()
    var sessionId: String = ""
    var level: LogLevel = LogLevel.INFO
    var category: LogCategory = LogCategory.RUNTIME
    var component: String = ""
    var operation: String = ""
    var status: String = "SUCCESS"
    var durationMs: Long? = null
    var message: String = ""
    var error: String? = null
    var stackTrace: String? = null

    fun entry() = LogEntry(
        id, timeMs, sessionId, level, category, component, operation,
        status, durationMs, message, error, stackTrace,
    )
}
