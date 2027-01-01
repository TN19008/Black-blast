package com.blackblast.agent.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.blackblast.agent.log.AppLogger
import com.blackblast.agent.log.LogCategory
import com.blackblast.agent.log.LogEntry
import com.blackblast.agent.log.LogLevel
import com.blackblast.agent.log.LogStore
import com.blackblast.agent.log.LogsExporter
import com.blackblast.agent.log.ReportUploader
import com.blackblast.agent.log.SendStatus
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "گزارش‌ها و لاگ‌ها": live view of the real log store with search, level and
 * category filters, error details with stack traces, copy-all, ZIP export and
 * explicit report upload. No fake success — every status comes from the real
 * operation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val live by AppLogger.live.collectAsState()

    var query by remember { mutableStateOf("") }
    var level by remember { mutableStateOf<LogLevel?>(null) }
    var category by remember { mutableStateOf<LogCategory?>(null) }
    var detail by remember { mutableStateOf<LogEntry?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var sendStatus by remember { mutableStateOf<String?>(null) }
    var copyMessage by remember { mutableStateOf<String?>(null) }

    val filtered = remember(live, query, level, category) {
        AppLogger.store.search(query, level, category).asReversed() // newest first
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("گزارش‌ها و لاگ‌ها", "ثبت واقعی همهٔ رخدادهای برنامه", onBack)

        // Header stats
        SectionCard {
            Column {
                Text("شناسه اجرا: ${AppLogger.sessionId}  |  نسخه: ${AppLogger.appVersion}")
                val errors = AppLogger.store.countByLevel(LogLevel.ERROR) +
                    AppLogger.store.countByLevel(LogLevel.CRITICAL)
                Text("تعداد خطاها: $errors  |  کل رکوردها: ${AppLogger.store.all().size}")
                val lastEngine = AppLogger.store.lastEngineStartMs
                Text(
                    if (lastEngine > 0) "آخرین اجرای موتور اصلی: ${LogStore.timeString(lastEngine)}"
                    else "موتور اصلی هنوز در این اجرا فعال نشده است.",
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("جست‌وجو در پیام، مؤلفه، عملیات و خطا") },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = level == null, onClick = { level = null }, label = { Text("همه") })
            listOf(LogLevel.ERROR, LogLevel.WARNING, LogLevel.INFO, LogLevel.DEBUG).forEach { lv ->
                FilterChip(
                    selected = level == lv,
                    onClick = { level = if (level == lv) null else lv },
                    label = { Text(lv.name) },
                )
            }
        }

        var catExpanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(
            expanded = catExpanded,
            onExpandedChange = { catExpanded = it },
        ) {
            OutlinedTextField(
                value = category?.name ?: "همهٔ بخش‌ها",
                onValueChange = {},
                readOnly = true,
                label = { Text("بخش برنامه") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(),
            )
            ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("همهٔ بخش‌ها") },
                    onClick = { category = null; catExpanded = false },
                )
                LogCategory.entries.forEach { cat ->
                    DropdownMenuItem(
                        text = { Text(cat.name) },
                        onClick = { category = cat; catExpanded = false },
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = {
                    val text = LogStore.formatReport(
                        AppLogger.sessionId, AppLogger.appVersion, AppLogger.store.all(),
                    )
                    clipboardManager.setText(AnnotatedString(text))
                    copyMessage = "کپی شد: ${AppLogger.store.all().size} رکورد"
                    AppLogger.info(LogCategory.RUNTIME, "LogsScreen", "copyAll", "SUCCESS",
                        "کل گزارش‌ها به کلیپ‌بورد کپی شد (${AppLogger.store.all().size} رکورد).")
                },
                modifier = Modifier.weight(1f),
            ) { Text("کپی تمام گزارش‌ها", maxLines = 1) }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        runCatching {
                            val zip = LogsExporter.exportZip(context)
                            val uri = FileProvider.getUriForFile(
                                context, context.packageName + ".fileprovider", zip,
                            )
                            context.startActivity(
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                },
                            )
                            AppLogger.info(LogCategory.RUNTIME, "LogsScreen", "exportZip", "SUCCESS",
                                "خروجی ZIP گزارش ساخته و برای اشتراک‌گذاری ارسال شد.")
                        }.onFailure { e ->
                            AppLogger.error(LogCategory.RUNTIME, "LogsScreen", "exportZip",
                                "ساخت خروجی ناموفق بود.", e)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text("خروجی ZIP", maxLines = 1) }
        }
        copyMessage?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = {
                    sendStatus = "آماده‌سازی گزارش…"
                    scope.launch {
                        ReportUploader(context).send { status ->
                            sendStatus = when (status) {
                                is SendStatus.Preparing -> "آماده‌سازی گزارش…"
                                is SendStatus.NotConfigured -> status.reason
                                is SendStatus.Sending -> "در حال ارسال…"
                                is SendStatus.Success ->
                                    "ارسال موفق (کد ${status.httpCode}" +
                                        (status.trackingId?.let { " — شناسه پیگیری: $it" } ?: "") +
                                        " در ${status.durationMs}ms)"
                                is SendStatus.ConnectionError ->
                                    if (status.willRetry) "خطای ارتباط: ${status.message} — تلاش مجدد…"
                                    else "خطای ارتباط: ${status.message} — گزارش محلی حفظ شد"
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text("ارسال گزارش به سرور", maxLines = 1) }
            OutlinedButton(
                onClick = { confirmClear = true },
                modifier = Modifier.weight(1f),
            ) { Text("پاک‌سازی", maxLines = 1) }
        }
        sendStatus?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Text("${filtered.size} رکورد", style = MaterialTheme.typography.labelMedium)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            items(filtered, key = { it.id }) { entry ->
                LogRow(entry) { detail = entry }
            }
        }
    }

    if (detail != null) {
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text("جزئیات رکورد ${detail!!.id}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(LogStore.formatBlock(detail!!), style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text("بستن") } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("پاک‌سازی همهٔ لاگ‌ها") },
            text = { Text("همهٔ رکوردهای حافظه و فایل‌های لاگ حذف می‌شوند. این عمل بازگشت‌پذیر نیست.") },
            confirmButton = {
                TextButton(onClick = {
                    AppLogger.clearAll()
                    AppLogger.info(LogCategory.RUNTIME, "LogsScreen", "clear", "SUCCESS",
                        "لاگ‌ها توسط کاربر پاک‌سازی شد.")
                    confirmClear = false
                }) { Text("پاک کن") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("انصراف") } },
        )
    }
}

@Composable
private fun LogRow(entry: LogEntry, onClick: () -> Unit) {
    val levelColor = when (entry.level) {
        LogLevel.DEBUG -> Color(0xFF6B6B6B)
        LogLevel.INFO -> Color(0xFF1C6B3C)
        LogLevel.WARNING -> Color(0xFF8A6A00)
        LogLevel.ERROR -> Color(0xFFB3261E)
        LogLevel.CRITICAL -> Color(0xFF7B0000)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .background(levelColor, CircleShape),
        )
        Column(Modifier.weight(1f)) {
            Text(
                "${LogStore.timeString(entry.timeMs)}  ${entry.category}  ${entry.component}",
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
            )
            Text(entry.message, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
        }
    }
}
