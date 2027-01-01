package com.blackblast.agent.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.ProfileRepository
import com.blackblast.agent.data.SettingsRepository
import com.blackblast.engine.Pieces
import com.blackblast.engine.PowerLevel
import com.blackblast.engine.PredictiveAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Three-step first-run wizard: permissions (with real status and per-permission
 * explanations), resources, environment. On later launches the wizard is
 * skipped entirely; permission status is re-checked only when the user opens it.
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsRepo = remember { SettingsRepository(context) }
    var step by remember { mutableIntStateOf(1) }
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var notifGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    var resourceStatus by remember { mutableStateOf("بررسی نشده است.") }
    var resourceOk by remember { mutableStateOf(false) }
    var envStatus by remember { mutableStateOf("آماده‌سازی نشده") }
    var envOk by remember { mutableStateOf(false) }

    // Skip the wizard entirely on later launches.
    LaunchedEffect(Unit) {
        if (settingsRepo.current().onboardingDone) onDone()
    }

    // Re-check the overlay permission whenever the user returns from system settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayGranted = Settings.canDrawOverlays(context)
                if (Build.VERSION.SDK_INT >= 33) {
                    notifGranted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notifGranted = granted }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("اسرم برنامه", style = MaterialTheme.typography.headlineMedium)
        Text(
            "راه‌اندازی هوشمند و حرفه‌ای",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(progress = { step / 3f }, modifier = Modifier.fillMaxWidth())
        Text("مرحله $step از ۳", style = MaterialTheme.typography.labelMedium)

        when (step) {
            1 -> {
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("مجوزهای موردنیاز", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "فقط مجوزهایی درخواست می‌شوند که برنامه واقعاً لازم دارد. " +
                                "مجوزهای قبلاً تأییدشده دوباره پرسیده نمی‌شوند.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        PermissionCard(
                            title = "نمایش روی سایر برنامه‌ها",
                            reason = "برای نمایش پنل شناور روی صفحهٔ بازی — بدون این مجوز پنل کار نمی‌کند.",
                            required = true,
                            granted = overlayGranted,
                            action = {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            },
                        )
                        if (Build.VERSION.SDK_INT >= 33) {
                            PermissionCard(
                                title = "اعلان‌ها",
                                reason = "برای نمایش وضعیت سرویس در نوار اعلان — اختیاری است.",
                                required = false,
                                granted = notifGranted,
                                action = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            )
                        }
                        Text(
                            "دسترسی Accessibility و اجازهٔ خواندن صفحه بعداً و فقط هنگام استفادهٔ واقعی " +
                                "از بازی پرسیده می‌شوند.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    onClick = { step = 2 },
                    enabled = overlayGranted,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("مرحله بعد") }
                if (!overlayGranted) {
                    Text(
                        "برای ادامه، مجوز «نمایش روی سایر برنامه‌ها» را از تنظیمات فعال کنید و برگردید.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            2 -> {
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("دریافت اطلاعات موردنیاز", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "برنامه کاملاً آفلاین است؛ موتور تحلیل و الگوریتم‌ها همراه بستهٔ نصب ارائه می‌شوند. " +
                                "صحت منابع با یک آزمایش واقعی بررسی می‌شود.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(resourceStatus, style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = {
                            scope.launch {
                                resourceStatus = "در حال اجرای آزمایش موتور…"
                                val ok = withContext(Dispatchers.Default) {
                                    runCatching {
                                        val agent = PredictiveAgent(PowerLevel.LOW, seed = 1L)
                                        agent.think(
                                            0uL,
                                            listOf(Pieces.byId("sq2"), Pieces.byId("line3h"), Pieces.byId("dot")),
                                            0,
                                            budgetMs = 600,
                                        )?.firstMove != null
                                    }.getOrDefault(false)
                                }
                                resourceOk = ok
                                resourceStatus = if (ok) "موتور تحلیل و تصمیم‌گیری سالم است."
                                else "آزمایش موتور ناموفق بود. دوباره تلاش کنید."
                            }
                        }) { Text("شروع بررسی") }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { step = 1 }) { Text("بازگشت") }
                    Button(onClick = { step = 3 }, enabled = resourceOk) { Text("مرحله بعد") }
                }
            }

            else -> {
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("آماده‌سازی محیط برنامه", style = MaterialTheme.typography.titleLarge)
                        Text(envStatus, style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = {
                            scope.launch {
                                envStatus = "در حال ایجاد ساختار…"
                                val ok = runCatching {
                                    val db = DatabaseProvider.get(context)
                                    ProfileRepository(db).ensureDefault()
                                    true
                                }.getOrDefault(false)
                                envOk = ok
                                envStatus = if (ok) {
                                    "پایگاه داده، پروفایل پیش‌فرض و ساختار ذخیره‌سازی آماده شد."
                                } else {
                                    "خطا در آماده‌سازی محیط."
                                }
                            }
                        }) { Text("آماده‌سازی محیط") }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { step = 2 }) { Text("بازگشت") }
                    Button(
                        onClick = {
                            scope.launch {
                                settingsRepo.setOnboardingDone(true)
                                onDone()
                            }
                        },
                        enabled = envOk,
                    ) { Text("ورود به برنامه") }
                }
            }
        }
    }
}

/** One permission card: explanation, live status and an activation path. */
@Composable
private fun PermissionCard(
    title: String,
    reason: String,
    required: Boolean,
    granted: Boolean,
    action: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusChip(
                if (granted) "دریافت‌شده" else if (required) "الزامی" else "اختیاری",
                granted,
            )
        }
        if (!granted) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = action) {
                    Text(if (required) "فعال‌سازی از تنظیمات" else "اجازه می‌دهم")
                }
                if (!required) {
                    Text(
                        "بدون این مجوز هم برنامه کار می‌کند.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
        }
    }
}
