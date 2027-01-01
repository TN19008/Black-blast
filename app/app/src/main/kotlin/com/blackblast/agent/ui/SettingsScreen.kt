package com.blackblast.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.blackblast.agent.data.AppSettings
import com.blackblast.agent.data.SettingsRepository
import com.blackblast.agent.data.ThemeMode
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.engine.SpeedLevels
import com.blackblast.engine.PowerLevel
import kotlinx.coroutines.launch

/** Advanced settings in five categories, all backed by real storage. */
@Composable
fun SettingsScreen(
    onOpenMonitoring: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { SettingsRepository(context) }
    val settings by repo.settings.collectAsState(initial = AppSettings())
    val engine by EngineSession.state.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("تنظیمات پیشرفته", "عملکرد، تحلیل، پنجره شناور، نقاط و سیستم")

        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("عملکرد", style = MaterialTheme.typography.titleMedium)
                Text("قدرت پیش‌فرض موتور", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PowerLevel.entries.forEach { level ->
                        FilterChip(
                            selected = engine.power == level,
                            onClick = { EngineSession.updateRuntime(power = level) },
                            label = { Text(level.name, style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
                Text("سرعت اجرا", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SpeedLevels.names.forEachIndexed { index, label ->
                        FilterChip(
                            selected = engine.speed == index,
                            onClick = { EngineSession.updateRuntime(speed = index) },
                            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("تنظیم خودکار عملکرد", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.autoPerformance,
                        onCheckedChange = { value ->
                            scope.launch { repo.setAutoPerformance(value) }
                            if (value) EngineSession.updateRuntime(mode = com.blackblast.agent.engine.OperatingMode.ADAPTIVE)
                        },
                    )
                }
                Text(
                    "در حالت تطبیقی، قدرت موتور متناسب با میزان پر بودن صفحه به‌صورت خودکار تغییر می‌کند.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("پنجره شناور", style = MaterialTheme.typography.titleMedium)
                Text("شفافیت پنل: ${(settings.overlayAlpha * 100).toInt()}٪", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = settings.overlayAlpha,
                    onValueChange = { value -> scope.launch { repo.setOverlayAlpha(value) } },
                    valueRange = 0.4f..1f,
                )
                Text("اندازهٔ پنل", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("کوچک", "متوسط", "بزرگ").forEachIndexed { index, label ->
                        FilterChip(
                            selected = settings.overlaySize == index,
                            onClick = { scope.launch { repo.setOverlaySize(index) } },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }

        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("سیستم", style = MaterialTheme.typography.titleMedium)
                Text("تم برنامه", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(ThemeMode.SYSTEM to "سیستم", ThemeMode.LIGHT to "روشن", ThemeMode.DARK to "تاریک")
                        .forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.theme == mode,
                                onClick = { scope.launch { repo.setTheme(mode) } },
                                label = { Text(label) },
                            )
                        }
                }
                Text("زبان: فارسی", style = MaterialTheme.typography.bodyMedium)
                Text("نسخهٔ برنامه: 1.0.0", style = MaterialTheme.typography.bodyMedium)
            }
        }

        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ارسال گزارش به سرور", style = MaterialTheme.typography.titleMedium)
                Text(
                    "آدرس HTTPS سرور گزارش‌ها. تا وقتی سروری پیکربندی نشده، ارسال انجام نمی‌شود " +
                        "و گزارش‌ها فقط محلی ذخیره می‌مانند.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                var endpoint by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(settings.reportEndpoint)
                }
                androidx.compose.material3.OutlinedTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = { Text("https://…") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    scope.launch { repo.setReportEndpoint(endpoint.trim()) }
                }) { Text("ذخیرهٔ آدرس سرور") }
            }
        }

        OutlinedButton(onClick = onOpenMonitoring, modifier = Modifier.fillMaxWidth()) { Text("مانیتورینگ زنده") }
        OutlinedButton(onClick = onOpenDiagnostics, modifier = Modifier.fillMaxWidth()) { Text("آزمایش موتور") }
        OutlinedButton(onClick = onOpenReports, modifier = Modifier.fillMaxWidth()) { Text("گزارش عملکرد") }
        OutlinedButton(onClick = onOpenAbout, modifier = Modifier.fillMaxWidth()) { Text("دربارهٔ برنامه") }
    }
}
