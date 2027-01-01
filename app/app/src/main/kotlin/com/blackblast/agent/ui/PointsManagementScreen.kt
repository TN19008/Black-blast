package com.blackblast.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.blackblast.agent.data.ControlPointEntity
import com.blackblast.agent.data.TrayPointsStore
import com.blackblast.agent.log.AppLogger
import com.blackblast.agent.log.LogCategory
import com.blackblast.agent.log.LogLevel
import com.blackblast.agent.services.FloatingWindowService
import com.blackblast.engine.TrayPoint
import com.blackblast.engine.TraySlotCenters
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-app points management: per-slot status table (registration, coordinates,
 * storage verification, last-registered time), "بررسی صحت نقاط" (fresh
 * re-read + validation), per-point delete, and re-registration guidance.
 * Registration itself happens through the floating overlay ON the game.
 */
@Composable
fun PointsManagementScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { TrayPointsStore(context) }
    var points by remember { mutableStateOf<List<ControlPointEntity?>>(listOf(null, null, null)) }
    var verdict by remember { mutableStateOf<String?>(null) }
    var showReRegister by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    suspend fun refresh() {
        points = store.rawPoints()
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("مدیریت نقاط", "محل سه قطعهٔ پایین بازی — ذخیرهٔ واقعی و تأییدشده", onBack)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        val metrics = context.resources.displayMetrics
                        @Suppress("DEPRECATION")
                        val rotation = (context.getSystemService(android.content.Context.WINDOW_SERVICE)
                            as android.view.WindowManager).defaultDisplay.rotation
                        val raw = store.rawPoints().filterNotNull()
                        if (raw.size != 3) {
                            verdict = "بررسی شکست خورد: ${raw.size} نقطه از ۳ ثبت شده است."
                            AppLogger.log(LogLevel.WARNING, LogCategory.STORAGE, "PointsManagement", "verify",
                                "INCOMPLETE", verdict!!)
                        } else {
                            val tray = store.loadValid(metrics.widthPixels, metrics.heightPixels, rotation)
                            val readBack = store.rawPoints()
                            val verified = com.blackblast.engine.PointsVerifier.verify(
                                raw.map { TrayPoint(it.x, it.y) },
                                readBack.map { it?.let { e -> TrayPoint(e.x, e.y) } },
                            )
                            verdict = if (tray != null && verified.all { it }) {
                                "✓ هر سه نقطه از حافظه خوانده و تأیید شدند. ${tray.describe()}"
                            } else {
                                "نقاط با وضعیت فعلی صفحه هماهنگ نیستند یا خواندن مجدد تأیید نشد؛ دوباره ثبت کنید."
                            }
                            AppLogger.log(
                                if (tray != null && verified.all { it }) LogLevel.INFO else LogLevel.ERROR,
                                LogCategory.STORAGE, "PointsManagement", "verify",
                                if (tray != null && verified.all { it }) "VERIFIED" else "FAILED",
                                verdict!!,
                            )
                        }
                        refresh()
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text("بررسی صحت نقاط") }
            OutlinedButton(
                onClick = { showReRegister = true },
                modifier = Modifier.weight(1f),
            ) { Text("ثبت مجدد روی بازی") }
        }
        verdict?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items((0..2).toList()) { slot ->
                val point = points.getOrNull(slot)
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("نقطهٔ ${slot + 1}", style = MaterialTheme.typography.titleMedium)
                        if (point == null) {
                            Text("وضعیت: ثبت نشده")
                            Text("مختصات: —")
                            Text("وضعیت ذخیره‌سازی: —")
                        } else {
                            Text("وضعیت: ذخیره شده (X=${point.x}, Y=${point.y})")
                            Text(
                                "وضعیت ذخیره‌سازی: " + if (point.updatedAt > 0) "ذخیره شده" else "نامشخص",
                            )
                            Text(
                                "زمان آخرین ثبت: " + if (point.updatedAt > 0) {
                                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                                        .format(Date(point.updatedAt))
                                } else "—",
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        store.deletePoint(slot + 1)
                                        AppLogger.log(LogLevel.INFO, LogCategory.STORAGE,
                                            "PointsManagement", "deletePoint", "SUCCESS",
                                            "نقطهٔ ${slot + 1} حذف شد.")
                                        refresh()
                                    }
                                },
                                enabled = point != null,
                            ) { Text("حذف") }
                            OutlinedButton(onClick = { showReRegister = true }) { Text("ثبت مجدد") }
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = { confirmDeleteAll = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = points.any { it != null },
        ) { Text("حذف همهٔ نقاط") }
    }

    if (showReRegister) {
        AlertDialog(
            onDismissRequest = { showReRegister = false },
            title = { Text("ثبت مجدد نقاط") },
            text = {
                Text(
                    "ثبت نقاط باید روی صفحهٔ بازی انجام شود:\n" +
                        "۱. «شروع پنل» را بزنید (پنل شناور باز می‌شود).\n" +
                        "۲. وارد بازی Block Blast شوید.\n" +
                        "۳. از پنل، «مدیریت نقاط» را بزنید و محل سه قطعهٔ پایین را لمس کنید.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    FloatingWindowService.ensureStarted(context)
                    showReRegister = false
                }) { Text("شروع پنل") }
            },
            dismissButton = { TextButton(onClick = { showReRegister = false }) { Text("بستن") } },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("حذف همهٔ نقاط") },
            text = { Text("هر سه نقطه از حافظه حذف می‌شوند و باید دوباره ثبت شوند.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        store.clear()
                        AppLogger.log(LogLevel.INFO, LogCategory.STORAGE, "PointsManagement",
                            "deleteAll", "SUCCESS", "هر سه نقطه حذف شد.")
                        refresh()
                    }
                    confirmDeleteAll = false
                }) { Text("حذف کن") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("انصراف") } },
        )
    }
}
