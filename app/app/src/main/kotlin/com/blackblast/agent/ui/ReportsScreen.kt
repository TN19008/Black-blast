package com.blackblast.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.data.SessionReportEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Session performance reports stored locally. */
@Composable
fun ReportsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var reports by remember { mutableStateOf<List<SessionReportEntity>>(emptyList()) }

    LaunchedEffect(Unit) {
        reports = DatabaseProvider.get(context).sessionReportDao().latest(50)
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("گزارش عملکرد", "جلسات ثبت‌شدهٔ موتور", onBack)

        if (reports.isEmpty()) {
            SectionCard {
                Text(
                    "هنوز گزارشی ثبت نشده است. هر بار که موتور را متوقف کنید، یک گزارش از همان جلسه ذخیره می‌شود.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(reports, key = { it.id }) { report ->
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(report.startedAt)),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "امتیاز: ${report.score} | حرکت: ${report.moves} | خط: ${report.lines}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "تأخیر میانگین: ${report.avgLatencyMs}ms | گره/ثانیه: %.0f".format(report.nodesPerSec) +
                                " | حالت: ${report.mode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
