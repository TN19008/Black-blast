package com.blackblast.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.blackblast.agent.engine.CheckResult
import com.blackblast.agent.engine.CheckStatus
import com.blackblast.agent.engine.Diagnostics

/** Engine diagnostics: nine real checks with pass/warn/fail/not-run states. */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var results by remember { mutableStateOf<List<CheckResult>>(emptyList()) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        running = true
        results = Diagnostics(context).runAll()
        running = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("آزمایش موتور", "بررسی سلامت اجزای برنامه با دادهٔ واقعی", onBack)

        Button(
            onClick = {
                running = true
            },
            enabled = !running,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (running) "در حال اجرا…" else "اجرای مجدد آزمایش‌ها") }

        if (running && results.isEmpty()) {
            Text("در حال بررسی اجزا…", style = MaterialTheme.typography.bodyMedium)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results, key = { it.id }) { result ->
                SectionCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(result.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                result.detail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val (label, ok) = when (result.status) {
                            CheckStatus.PASS -> "موفق" to true
                            CheckStatus.WARN -> "نیازمند بررسی" to false
                            CheckStatus.FAIL -> "ناموفق" to false
                            CheckStatus.NOT_RUN -> "اجرا نشده" to false
                        }
                        StatusChip(label, ok)
                    }
                }
            }
        }
    }
}
