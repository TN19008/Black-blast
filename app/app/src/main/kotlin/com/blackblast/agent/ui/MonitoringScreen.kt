package com.blackblast.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.engine.EngineStatus

/** Live monitoring with real engine metrics and sparkline charts. */
@Composable
fun MonitoringScreen(onBack: () -> Unit) {
    val state by EngineSession.state.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("مانیتورینگ زنده", "همهٔ اعداد از موتور واقعی خوانده می‌شوند", onBack)

        if (state.status == EngineStatus.IDLE) {
            SectionCard {
                Text(
                    "موتور غیرفعال است. برای مشاهدهٔ دادهٔ زنده، موتور را از داشبورد یا پنل شناور فعال کنید.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCell("وضعیت", statusLabel(state.status), Modifier.weight(1f))
            MetricCell("تصمیم/دقیقه", "%.0f".format(state.decisionsPerMinute), Modifier.weight(1f))
            MetricCell("تأخیر تصمیم", "${state.lastLatencyMs}ms", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCell("گره بر ثانیه", "%.0f".format(state.stats.nodesPerSecond()), Modifier.weight(1f))
            MetricCell("Cache Hit", "%.1f%%".format(state.stats.cacheHitRate() * 100), Modifier.weight(1f))
            MetricCell("حافظه", "%.0fMB".format(state.memoryMb), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCell("حرکت‌ها", "${state.sessionMoves}", Modifier.weight(1f))
            MetricCell("امتیاز جلسه", "${state.sessionScore}", Modifier.weight(1f))
            MetricCell("خطاها", "${state.errors}", Modifier.weight(1f))
        }

        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("تغییرات تأخیر تصمیم (ms)", style = MaterialTheme.typography.titleMedium)
                Sparkline(state.latencyHistory.map { it.toFloat() }, Color(0xFFE8862E))
                Text("نرخ گره‌ها در ثانیه", style = MaterialTheme.typography.titleMedium)
                Sparkline(state.nodesHistory.map { it.toFloat() }, Color(0xFF2E7D32))
            }
        }

        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("رویدادهای موتور (جدیدترین در پایان)", style = MaterialTheme.typography.titleMedium)
                if (state.events.isEmpty()) {
                    Text(
                        "هنوز رویدادی ثبت نشده است.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.events.takeLast(12).forEach { event ->
                        Text(event, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun Sparkline(values: List<Float>, color: Color) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(90.dp),
    ) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val min = values.minOrNull() ?: 0f
        val range = (max - min).coerceAtLeast(1f)
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = index * stepX
            val y = size.height - ((value - min) / range) * (size.height - 8f) - 4f
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 3f))
        drawLine(
            color = color.copy(alpha = 0.3f),
            start = Offset(0f, size.height - 1f),
            end = Offset(size.width, size.height - 1f),
            strokeWidth = 2f,
        )
    }
}

private fun statusLabel(status: EngineStatus): String = when (status) {
    EngineStatus.IDLE -> "متوقف"
    EngineStatus.RUNNING -> "فعال"
    EngineStatus.PAUSED -> "مکث"
    EngineStatus.NEEDS_ATTENTION -> "بررسی"
}
