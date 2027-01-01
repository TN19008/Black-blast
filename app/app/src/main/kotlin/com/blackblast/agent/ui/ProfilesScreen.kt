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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.ProfileEntity
import com.blackblast.agent.data.ProfileRepository
import com.blackblast.agent.data.SettingsRepository
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.engine.InputMode
import com.blackblast.agent.engine.SpeedLevels
import com.blackblast.engine.PowerLevel
import kotlinx.coroutines.launch

/** Game profiles: independent power, speed, input mode and control points. */
@Composable
fun ProfilesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { ProfileRepository(DatabaseProvider.get(context)) }
    val settingsRepo = remember { SettingsRepository(context) }
    var profiles by remember { mutableStateOf<List<ProfileEntity>>(emptyList()) }
    var activeId by remember { mutableStateOf(0L) }
    var showDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        profiles = repo.profiles()
        activeId = settingsRepo.current().activeProfileId
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("پروفایل‌های بازی", "هر محیط آزمایشی تنظیمات مستقل خود را دارد", onBack)

        Button(onClick = { showDialog = true }, modifier = Modifier.fillMaxWidth()) {
            Text("+ پروفایل جدید")
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(profiles, key = { it.id }) { profile ->
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(profile.name, style = MaterialTheme.typography.titleMedium)
                            if (profile.id == activeId) StatusChip("فعال", ok = true)
                        }
                        Text(
                            "قدرت: ${profile.power} | سرعت: ${SpeedLevels.names[profile.speed.coerceIn(0, 4)]} | " +
                                "مسیر: ${if (profile.inputMode == "LAB") "آزمایشگاه" else "بازی واقعی"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    settingsRepo.setActiveProfile(profile.id)
                                    repo.touch(profile.id)
                                    EngineSession.updateRuntime(
                                        power = runCatching { PowerLevel.valueOf(profile.power) }.getOrNull(),
                                        speed = profile.speed,
                                    )
                                    activeId = profile.id
                                }
                            }) { Text("انتخاب") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    repo.delete(profile.id)
                                    profiles = repo.profiles()
                                }
                            }) { Text("حذف") }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        ProfileDialog(
            onDismiss = { showDialog = false },
            onSave = { name, power, speed, mode ->
                scope.launch {
                    val id = repo.save(
                        ProfileEntity(
                            name = name,
                            power = power,
                            speed = speed,
                            inputMode = mode,
                            analysisLevel = 0,
                            lastUsed = System.currentTimeMillis(),
                        ),
                    )
                    settingsRepo.setActiveProfile(id)
                    activeId = id
                    profiles = repo.profiles()
                    showDialog = false
                }
            },
        )
    }
}

@Composable
private fun ProfileDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, Int, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var power by remember { mutableStateOf(PowerLevel.MEDIUM.name) }
    var speed by remember { mutableStateOf(2) }
    var mode by remember { mutableStateOf(InputMode.LAB.name) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("پروفایل جدید") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام پروفایل") },
                )
                Text("قدرت تحلیل", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PowerLevel.entries.forEach { level ->
                        FilterChip(
                            selected = power == level.name,
                            onClick = { power = level.name },
                            label = { Text(level.name, style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
                Text("سرعت اجرا", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SpeedLevels.names.forEachIndexed { index, label ->
                        FilterChip(
                            selected = speed == index,
                            onClick = { speed = index },
                            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
                Text("مسیر ورودی", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == InputMode.LAB.name,
                        onClick = { mode = InputMode.LAB.name },
                        label = { Text("آزمایشگاه داخلی") },
                    )
                    FilterChip(
                        selected = mode == InputMode.LIVE.name,
                        onClick = { mode = InputMode.LIVE.name },
                        label = { Text("بازی واقعی (Accessibility)") },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onSave(name.trim(), power, speed, mode) },
            ) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}
