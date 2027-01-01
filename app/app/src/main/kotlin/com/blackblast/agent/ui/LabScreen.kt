package com.blackblast.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.engine.EngineStatus
import com.blackblast.agent.engine.EngineUiState
import com.blackblast.agent.engine.OperatingMode
import com.blackblast.engine.Bitboard
import com.blackblast.engine.Piece
import com.blackblast.engine.Reason

/**
 * Built-in simulator ("آزمایشگاه"): the agent plays a real Block Blast board
 * rendered on screen. In Test mode it only displays its suggestion.
 */
@Composable
fun LabScreen(onBack: () -> Unit) {
    val state by EngineSession.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("آزمایشگاه موتور (موتور آزمایشی)", "فقط برای توسعه — شبیه‌ساز داخلی؛ در بازی واقعی استفاده نمی‌شود", onBack)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.mode == OperatingMode.AUTOMATIC,
                onClick = { EngineSession.updateRuntime(mode = OperatingMode.AUTOMATIC) },
                label = { Text("اجرای خودکار") },
            )
            FilterChip(
                selected = state.mode == OperatingMode.ADAPTIVE,
                onClick = { EngineSession.updateRuntime(mode = OperatingMode.ADAPTIVE) },
                label = { Text("تطبیقی") },
            )
            FilterChip(
                selected = state.mode == OperatingMode.TEST,
                onClick = { EngineSession.updateRuntime(mode = OperatingMode.TEST) },
                label = { Text("فقط پیشنهاد") },
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (state.status == EngineStatus.IDLE) {
                        // The lab screen can only run the TEST engine (LAB).
                        // The main engine is started exclusively from the panel.
                        EngineSession.start(
                            power = state.power,
                            speed = state.speed,
                            mode = state.mode,
                            inputMode = com.blackblast.agent.engine.InputMode.LAB,
                        )
                    } else {
                        EngineSession.stop()
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text(if (state.status == EngineStatus.IDLE) "شروع موتور" else "توقف") }
            OutlinedButton(
                onClick = {
                    if (state.status == EngineStatus.RUNNING) EngineSession.pause() else EngineSession.resume()
                },
                modifier = Modifier.weight(1f),
            ) { Text(if (state.status == EngineStatus.PAUSED) "ادامه" else "مکث") }
        }

        BoardView(state)
        TrayView(state)
        DecisionPanel(state)
    }
}

@Composable
private fun BoardView(state: EngineUiState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("امتیاز: ${state.lab.score}", style = MaterialTheme.typography.titleMedium)
            Text("خط‌ها: ${state.lab.lines}", style = MaterialTheme.typography.titleMedium)
            Text("حرکت: ${state.lab.moves}", style = MaterialTheme.typography.titleMedium)
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp)),
        ) {
            val cell = size.minDimension / 8f
            drawRect(Color(0xFF26314F))
            for (r in 0 until 8) {
                for (c in 0 until 8) {
                    val filled = Bitboard.isSet(state.lab.board, r, c)
                    val topLeft = Offset(c * cell + 2f, r * cell + 2f)
                    val blockSize = Size(cell - 4f, cell - 4f)
                    if (filled) {
                        drawRoundRect(
                            color = Color(0xFFF59E0B),
                            topLeft = topLeft,
                            size = blockSize,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                        )
                    } else {
                        drawRoundRect(
                            color = Color(0xFF1B2440),
                            topLeft = topLeft,
                            size = blockSize,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrayView(state: EngineUiState) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        state.lab.tray.forEach { piece ->
            MiniPiece(piece)
        }
        if (state.lab.tray.isEmpty()) {
            Text("— قطعه‌ای در صف نیست —", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MiniPiece(piece: Piece) {
    Canvas(Modifier.size(56.dp)) {
        val cell = 12f
        val originX = (size.width - piece.width * cell) / 2f
        val originY = (size.height - piece.height * cell) / 2f
        for ((r, c) in piece.cells) {
            drawRoundRect(
                color = Color(0xFFF2A65A),
                topLeft = Offset(originX + c * cell, originY + r * cell),
                size = Size(cell - 2f, cell - 2f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f),
            )
        }
    }
}

@Composable
private fun DecisionPanel(state: EngineUiState) {
    SectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("تصمیم موتور", style = MaterialTheme.typography.titleMedium)
            val plan = state.lastPlan
            if (plan?.firstMove == null) {
                Text(
                    "هنوز تصمیمی ثبت نشده است. موتور را شروع کنید.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "قطعه: ${plan.firstMove!!.piece.id} در خانهٔ (${plan.firstMove!!.row}, ${plan.firstMove!!.col})",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    "ارزش پیش‌بینی: %.1f".format(plan.value),
                    style = MaterialTheme.typography.bodyMedium,
                )
                plan.reasons.forEach { reason ->
                    Text("• ${describeReason(reason)}", style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    "عمق تکمیل‌شده: ${state.stats.depthCompleted} | گره‌ها: ${state.stats.nodes} | " +
                        "تأخیر: ${state.lastLatencyMs}ms",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Persian description of an engine reason entry. */
private fun describeReason(reason: Reason): String = when (reason.code) {
    "clear_lines" -> "پاک‌سازی ${reason.value} خط"
    "points" -> "${reason.value} امتیاز فوری"
    "position" -> "بهبود کیفیت صفحه"
    "big_space" -> "حفظ فضای کافی برای قطعهٔ بزرگ"
    "holes_reduced" -> "کاهش خانه‌های تک‌افتاده"
    else -> reason.code
}
