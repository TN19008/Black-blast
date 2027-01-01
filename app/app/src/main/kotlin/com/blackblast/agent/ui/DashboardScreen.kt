package com.blackblast.agent.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.ProfileRepository
import com.blackblast.agent.data.SettingsRepository
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.engine.EngineStatus
import com.blackblast.agent.engine.EngineUiState
import com.blackblast.agent.engine.InputMode
import com.blackblast.agent.engine.OperatingMode
import com.blackblast.agent.engine.SpeedLevels
import com.blackblast.engine.PowerLevel
import kotlinx.coroutines.launch

private val powerLabels = listOf("Low", "Medium", "Max", "Pro Max", "Ultra")

/** Main dashboard: engine toggle, power and speed selectors, quick links. */
@Composable
fun DashboardScreen(
    onOpenProfiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenMonitoring: () -> Unit,
    onOpenLab: () -> Unit,
) {
    val state by EngineSession.state.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("اسرم برنامه", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "ربات بازی هوشمند و حرفه‌ای",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusChip(
                when (state.status) {
                    EngineStatus.IDLE -> "آماده"
                    EngineStatus.RUNNING -> "فعال"
                    EngineStatus.PAUSED -> "متوقف"
                    EngineStatus.NEEDS_ATTENTION -> "نیازمند بررسی"
                },
                ok = state.status == EngineStatus.RUNNING,
            )
        }

        // Central engine control
        SectionCard {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "فعال‌سازی موتور",
                    style = MaterialTheme.typography.titleLarge,
                )
                VSpace(12)
                EnginePowerButton(state)
                VSpace(8)
                Text(
                    when (state.status) {
                        EngineStatus.IDLE -> "موتور غیرفعال است"
                        EngineStatus.RUNNING -> "در حال تحلیل و اجرا — حرکت ${state.sessionMoves}، امتیاز ${state.sessionScore}"
                        EngineStatus.PAUSED -> "موتور متوقف شده است"
                        EngineStatus.NEEDS_ATTENTION -> state.lastError ?: "نیازمند بررسی"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Power selector
        SectionCard {
            Column {
                Text("قدرت تحلیل", style = MaterialTheme.typography.titleMedium)
                VSpace(8)
                LevelSelector(
                    labels = powerLabels,
                    selected = PowerLevel.entries.indexOf(state.power),
                    onSelect = { EngineSession.updateRuntime(power = PowerLevel.entries[it]) },
                )
                Text(
                    "هر سطح بودجهٔ جست‌وجوی متفاوتی دارد؛ سطح بالاتر تحلیل عمیق‌تر و کندتر است.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Speed selector
        SectionCard {
            Column {
                Text("سرعت اجرا", style = MaterialTheme.typography.titleMedium)
                VSpace(8)
                LevelSelector(
                    labels = SpeedLevels.names,
                    selected = state.speed,
                    onSelect = { EngineSession.updateRuntime(speed = it) },
                )
                Text(
                    "فاصلهٔ زمانی بین حرکت‌ها: ${SpeedLevels.delay(state.speed)} میلی‌ثانیه",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Real game (LIVE) setup: three prerequisites with live status
        RealGameCard()

        // Quick actions
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction("پروفایل‌ها", Modifier.weight(1f), onOpenProfiles)
            QuickAction("تنظیمات", Modifier.weight(1f), onOpenSettings)
            QuickAction("آزمایش موتور", Modifier.weight(1f), onOpenDiagnostics)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction("آزمایشگاه", Modifier.weight(1f), onOpenLab)
            QuickAction("مانیتورینگ", Modifier.weight(1f), onOpenMonitoring)
        }

        OutlinedButton(
            onClick = { EngineSession.stop() },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("توقف اضطراری") }
    }
}

@Composable
private fun EnginePowerButton(state: EngineUiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val running = state.status != EngineStatus.IDLE
    Box(
        Modifier
            .size(148.dp)
            .background(
                if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                CircleShape,
            )
            .clickable {
                if (running) {
                    EngineSession.stop()
                } else {
                    scope.launch {
                        com.blackblast.agent.services.FloatingWindowService.ensureStarted(context)
                        val settings = SettingsRepository(context).current()
                        val repo = ProfileRepository(DatabaseProvider.get(context))
                        val profile = repo.byId(settings.activeProfileId)
                        EngineSession.start(
                            power = profile?.let { runCatching { PowerLevel.valueOf(it.power) }.getOrNull() }
                                ?: PowerLevel.MEDIUM,
                            speed = profile?.speed ?: 2,
                            mode = OperatingMode.AUTOMATIC,
                            inputMode = profile?.let { runCatching { InputMode.valueOf(it.inputMode) }.getOrNull() }
                                ?: InputMode.LAB,
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "⏻",
                style = MaterialTheme.typography.headlineMedium,
                color = if (running) Color.White else MaterialTheme.colorScheme.primary,
            )
            Text(
                if (running) "غیرفعال‌سازی" else "فعال‌سازی",
                style = MaterialTheme.typography.labelLarge,
                color = if (running) Color.White else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun QuickAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier) { Text(label, maxLines = 1) }
}

/** Real-game (LIVE) prerequisites: accessibility, screen reader and calibration. */
@Composable
private fun RealGameCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by EngineSession.state.collectAsState()

    SectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("بازی واقعی (Block Blast)", style = MaterialTheme.typography.titleMedium)
            Text(
                "برای اینکه موتور به‌جای شما در بازی واقعی بازی کند، سه پیش‌نیاز لازم است. " +
                    "موتور صفحه را می‌خواند، تصمیم می‌گیرد و قطعه را با کشیدن (Drag) جابه‌جا می‌کند.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.inputMode == InputMode.LAB,
                    onClick = {
                        EngineSession.updateRuntime(inputMode = InputMode.LAB)
                        scope.launch {
                            val settings = SettingsRepository(context).current()
                            val repo = ProfileRepository(DatabaseProvider.get(context))
                            repo.byId(settings.activeProfileId)?.let {
                                repo.save(it.copy(inputMode = InputMode.LAB.name))
                            }
                        }
                    },
                    label = { Text("آزمایشگاه داخلی") },
                )
                FilterChip(
                    selected = state.inputMode == InputMode.LIVE,
                    onClick = {
                        EngineSession.updateRuntime(inputMode = InputMode.LIVE)
                        scope.launch {
                            val settings = SettingsRepository(context).current()
                            val repo = ProfileRepository(DatabaseProvider.get(context))
                            repo.byId(settings.activeProfileId)?.let {
                                repo.save(it.copy(inputMode = InputMode.LIVE.name))
                            }
                        }
                    },
                    label = { Text("بازی واقعی") },
                )
            }

            PrerequisiteRow(
                title = "۱. سرویس Accessibility (برای کشیدن قطعه‌ها)",
                granted = EngineSession.gestureDispatcher != null,
                actionLabel = "فعال‌سازی",
            ) {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            PrerequisiteRow(
                title = "۲. دید بازی (خواندن صفحهٔ بازی با رضایت شما)",
                granted = com.blackblast.agent.perception.ScreenReaderService.isRunning,
                actionLabel = "فعال‌سازی",
            ) {
                context.startActivity(
                    android.content.Intent(context, com.blackblast.agent.perception.CaptureConsentActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            val hasPoints = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf<Boolean?>(null)
            }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                val settings = SettingsRepository(context).current()
                val repo = ProfileRepository(DatabaseProvider.get(context))
                hasPoints.value = repo.pointsFor(settings.activeProfileId).size == 3
            }
            PrerequisiteRow(
                title = "۳. کالیبراسیون سه نقطه (A، B، C روی صفحهٔ بازی)",
                granted = hasPoints.value == true,
                actionLabel = "ثبت نقاط",
            ) {
                context.startActivity(
                    android.content.Intent(context, com.blackblast.agent.ui.PointsCaptureActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }

            Text(
                "نکته: بعد از فعال‌کردن همهٔ موارد، بازی Block Blast را باز کنید و موتور را فعال کنید. " +
                    "پنل شناور روی بازی ظاهر می‌شود.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PrerequisiteRow(
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            StatusChip(if (granted) "آماده" else "نیازمند فعال‌سازی", granted)
        }
        OutlinedButton(onClick = onAction) { Text(actionLabel) }
    }
}
