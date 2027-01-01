package com.blackblast.agent.engine

import com.blackblast.engine.Bitboard
import com.blackblast.engine.Piece
import com.blackblast.engine.PieceGenerator
import com.blackblast.engine.Plan
import com.blackblast.engine.PowerLevel
import com.blackblast.engine.PredictiveAgent
import com.blackblast.engine.SearchStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.blackblast.agent.log.AppLogger
import com.blackblast.agent.log.LogCategory
import com.blackblast.agent.log.LogLevel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

enum class EngineStatus { IDLE, RUNNING, PAUSED, NEEDS_ATTENTION }

enum class OperatingMode { MANUAL, AUTOMATIC, ADAPTIVE, TEST }

enum class InputMode { LAB, LIVE }

/** State of the built-in simulator game. */
data class LabState(
    val board: ULong = 0uL,
    val tray: List<Piece> = emptyList(),
    val combo: Int = 0,
    val score: Long = 0,
    val moves: Int = 0,
    val lines: Int = 0,
)

/** A drag the input path must perform on the real game, in screen pixels. */
data class DragRequest(
    val slot: Int,
    val row: Int,
    val col: Int,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
)

/** Latest reading of the real game screen. */
data class PerceptionState(
    val board: ULong? = null,
    /** Pieces by tray slot index (null = not recognised). */
    val pieces: List<Piece?> = listOf(null, null, null),
    /** Detected pixel centroid of each slot's blocks, for reliable dragging. */
    val centroids: List<Pair<Float, Float>?> = listOf(null, null, null),
    /** Auto-detected board rectangle (screen pixels). */
    val boardRect: com.blackblast.engine.BoardRect? = null,
    /** Registered tray slot centres (screen pixels). */
    val slots: List<Pair<Float, Float>> = emptyList(),
    val confidence: Float = 0f,
    val timestamp: Long = 0,
)

/** Everything the UI needs to render the engine. All numbers are real. */
data class EngineUiState(
    val status: EngineStatus = EngineStatus.IDLE,
    val mode: OperatingMode = OperatingMode.AUTOMATIC,
    val inputMode: InputMode = InputMode.LAB,
    val power: PowerLevel = PowerLevel.MEDIUM,
    val speed: Int = 2,
    val lab: LabState = LabState(),
    val perception: PerceptionState? = null,
    val lastPlan: Plan? = null,
    val lastLatencyMs: Long = 0,
    val stats: SearchStats = SearchStats(),
    val sessionMoves: Int = 0,
    val sessionScore: Long = 0,
    val sessionLines: Int = 0,
    val latencyHistory: List<Long> = emptyList(),
    val nodesHistory: List<Double> = emptyList(),
    val memoryMb: Float = 0f,
    val errors: Int = 0,
    val lastError: String? = null,
    val runningSince: Long = 0,
    val decisionsPerMinute: Double = 0.0,
    /** Timestamped human-readable engine events (newest last), shown in the UI. */
    val events: List<String> = emptyList(),
    /** Honest LIVE-mode status hint shown in the panel while waiting. */
    val liveHint: String? = null,
)

/** Speed levels: index 0 (slowest) .. 4 (fastest). */
object SpeedLevels {
    val delaysMs = longArrayOf(1400, 900, 550, 300, 140)
    val names = listOf("آرام", "ملایم", "سریع", "خیلی سریع", "فوق‌سریع")
    fun delay(index: Int): Long = delaysMs[index.coerceIn(0, 4)]
}

/** Maps a power level to a think-time budget in milliseconds. */
object PowerBudgets {
    fun budgetMs(power: PowerLevel): Long = when (power) {
        PowerLevel.LOW -> 200
        PowerLevel.MEDIUM -> 500
        PowerLevel.MAX -> 900
        PowerLevel.PRO_MAX -> 1400
        PowerLevel.ULTRA -> 2000
    }
}

/**
 * The runtime bridge between the AI engine and the app. It owns the engine
 * loop, exposes an immutable [EngineUiState] stream, records a small event log
 * and persists session reports through [reportSink].
 */
object EngineSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(EngineUiState())
    val state: StateFlow<EngineUiState> = _state

    private var loopJob: Job? = null
    private var agent: PredictiveAgent? = null
    private var agentPower: PowerLevel? = null
    private var waitingLogged = false
    private var consecutiveDragFailures = 0

    /** Honest engine name: the LIVE path is the main engine, LAB is the test engine. */
    fun engineName(input: InputMode = _state.value.inputMode): String =
        if (input == InputMode.LIVE) "موتور اصلی (LIVE)" else "موتور آزمایشی (LAB)"
    private val rng = Random(System.currentTimeMillis())
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    /** Called with a finished session report; set by the Application layer. */
    var reportSink: (suspend (com.blackblast.agent.data.SessionReportEntity) -> Unit)? = null

    /** Executes a real drag on the game; set by the Accessibility service. */
    var gestureDispatcher: (suspend (DragRequest) -> Boolean)? = null

    private fun logEvent(message: String) {
        val s = _state.value
        val stamp = timeFormat.format(Date())
        _state.value = s.copy(events = (s.events + "$stamp  $message").takeLast(60))
    }

    /** Pushes a fresh screen reading into the session (LIVE mode). */
    fun submitPerception(perception: PerceptionState) {
        _state.value = _state.value.copy(perception = perception)
    }

    /** Appends an external event (e.g. from the screen reader) to the log. */
    fun submitEvent(message: String) {
        logEvent(message)
    }

    fun updateRuntime(
        power: PowerLevel? = null,
        speed: Int? = null,
        mode: OperatingMode? = null,
        inputMode: InputMode? = null,
    ) {
        _state.value = _state.value.copy(
            power = power ?: _state.value.power,
            speed = speed ?: _state.value.speed,
            mode = mode ?: _state.value.mode,
            inputMode = inputMode ?: _state.value.inputMode,
        )
    }

    fun start(
        power: PowerLevel,
        speed: Int,
        mode: OperatingMode,
        inputMode: InputMode,
        seed: Long? = null,
    ) {
        if (loopJob?.isActive == true) {
            logEvent("موتور از قبل فعال است.")
            return
        }
        agent = PredictiveAgent(
            power = power,
            generator = PieceGenerator.Uniform,
            seed = seed ?: System.currentTimeMillis(),
        )
        agentPower = power
        val tray = PieceGenerator.Uniform.nextTray(rng)
        _state.value = _state.value.copy(
            status = EngineStatus.RUNNING,
            mode = mode,
            inputMode = inputMode,
            power = power,
            speed = speed,
            lab = LabState(tray = tray),
            perception = null,
            sessionMoves = 0,
            sessionScore = 0,
            sessionLines = 0,
            latencyHistory = emptyList(),
            nodesHistory = emptyList(),
            errors = 0,
            lastError = null,
            runningSince = System.currentTimeMillis(),
            decisionsPerMinute = 0.0,
        )
        logEvent(
            if (inputMode == InputMode.LIVE) {
                "موتور در حالت بازی واقعی فعال شد (قدرت $power)."
            } else {
                "موتور در حالت آزمایشگاه فعال شد (قدرت $power)."
            },
        )
        AppLogger.log(
            LogLevel.INFO,
            if (inputMode == InputMode.LIVE) LogCategory.ENGINE else LogCategory.TEST_ENGINE,
            "EngineSession", "start", "SUCCESS",
            "${engineName(inputMode)} فعال شد — قدرت=$power سرعت=$speed حالت=$mode",
        )
        waitingLogged = false
        consecutiveDragFailures = 0
        loopJob = scope.launch { loop() }
    }

    fun pause() {
        if (_state.value.status == EngineStatus.RUNNING) {
            _state.value = _state.value.copy(status = EngineStatus.PAUSED)
            logEvent("موتور متوقف (مکث) شد.")
        }
    }

    fun resume() {
        if (_state.value.status == EngineStatus.PAUSED) {
            _state.value = _state.value.copy(status = EngineStatus.RUNNING)
            logEvent("موتور ادامه یافت.")
        }
    }

    fun stop() {
        val s = _state.value
        if (s.status != EngineStatus.IDLE) {
            logEvent("موتور متوقف شد.")
            scope.launch {
                reportSink?.invoke(
                    com.blackblast.agent.data.SessionReportEntity(
                        startedAt = s.runningSince,
                        endedAt = System.currentTimeMillis(),
                        moves = s.sessionMoves,
                        score = s.sessionScore,
                        lines = s.sessionLines,
                        avgLatencyMs = if (s.latencyHistory.isEmpty()) 0 else s.latencyHistory.average().toLong(),
                        nodesPerSec = s.stats.nodesPerSecond(),
                        mode = "${s.mode}/${s.inputMode}",
                    ),
                )
            }
        }
        loopJob?.cancel()
        loopJob = null
        _state.value = _state.value.copy(status = EngineStatus.IDLE, liveHint = null)
        AppLogger.log(
            LogLevel.INFO,
            if (s.inputMode == InputMode.LIVE) LogCategory.ENGINE else LogCategory.TEST_ENGINE,
            "EngineSession", "stop", "SUCCESS",
            "${engineName(s.inputMode)} متوقف شد (حرکت=${s.sessionMoves} امتیاز=${s.sessionScore}).",
        )
    }

    fun updateRuntime(power: PowerLevel? = null, speed: Int? = null, mode: OperatingMode? = null) {
        _state.value = _state.value.copy(
            power = power ?: _state.value.power,
            speed = speed ?: _state.value.speed,
            mode = mode ?: _state.value.mode,
        )
    }

    fun recordError(message: String) {
        val s = _state.value
        _state.value = s.copy(errors = s.errors + 1, lastError = message)
        logEvent("خطا: $message")
        AppLogger.log(LogLevel.ERROR, LogCategory.RUNTIME, "EngineSession", "recordError", "FAILED", message)
    }

    private suspend fun loop() {
        var consecutiveErrors = 0
        while (scope.isActive && loopJob?.isActive == true) {
            val s = _state.value
            if (s.status != EngineStatus.RUNNING) {
                delay(150)
                continue
            }
            try {
                val power = when (s.mode) {
                    OperatingMode.ADAPTIVE -> adaptivePower(s)
                    else -> s.power
                }
                if (agentPower != power) {
                    agent = PredictiveAgent(power = power, seed = System.nanoTime())
                    agentPower = power
                }
                val agentRef = agent ?: PredictiveAgent(power)

                when (s.inputMode) {
                    InputMode.LAB -> runLabStep(s, agentRef, power)
                    InputMode.LIVE -> runLiveStep(s, agentRef, power)
                }
                consecutiveErrors = 0
            } catch (e: Exception) {
                consecutiveErrors++
                recordError("خطای موتور: ${e.message}")
                if (consecutiveErrors >= 3) {
                    _state.value = _state.value.copy(
                        status = EngineStatus.NEEDS_ATTENTION,
                        lastError = "سه خطای متوالی — موتور متوقف شد. گزارش را ببینید.",
                    )
                    logEvent("سه خطای متوالی؛ موتور به حالت نیازمند بررسی رفت.")
                    return
                }
                delay(1000)
            }
        }
    }

    /** One step of the built-in simulator: analyse, apply, publish. */
    private suspend fun runLabStep(s: EngineUiState, agentRef: PredictiveAgent, power: PowerLevel) {
        val stats = SearchStats()
        val t0 = System.nanoTime()
        val plan = agentRef.think(
            board = s.lab.board,
            tray = s.lab.tray,
            combo = s.lab.combo,
            budgetMs = PowerBudgets.budgetMs(power),
            stats = stats,
        )
        val latencyMs = (System.nanoTime() - t0) / 1_000_000

        if (plan?.firstMove == null) {
            // Game over in the simulator: start a fresh game automatically so
            // the engine never dies silently.
            logEvent("بازی آزمایشگاهی تمام شد (امتیاز ${s.lab.score})؛ بازی جدید شروع شد.")
            _state.value = _state.value.copy(
                lab = LabState(tray = PieceGenerator.Uniform.nextTray(rng)),
            )
            delay(1200)
            return
        }

        if (s.mode == OperatingMode.TEST) {
            publish(plan, stats, latencyMs)
            delay(SpeedLevels.delay(s.speed))
            return
        }

        applyToLab(plan.firstMove!!)
        publish(plan, stats, latencyMs)
        delay(SpeedLevels.delay(s.speed))
    }

    /** One step of the real game: perceive, decide, drag, verify. */
    private suspend fun runLiveStep(s: EngineUiState, agentRef: PredictiveAgent, power: PowerLevel) {
        val now = System.currentTimeMillis()
        val perception = s.perception
        if (perception == null || now - perception.timestamp > 2500 || perception.board == null) {
            // No fresh screen reading yet: wait honestly and say so.
            if (!waitingLogged) {
                waitingLogged = true
                val reason = when {
                    perception == null -> "هنوز هیچ خوانشی از صفحه دریافت نشده است."
                    now - perception.timestamp > 2500 -> "خوانش صفحه تازه نیست (سرویس دید بازی متوقف شده است)."
                    else -> "صفحهٔ بازی هنوز شناسایی نشده است."
                }
                _state.value = _state.value.copy(liveHint = "در انتظار دید بازی: $reason")
                AppLogger.log(LogLevel.WARNING, LogCategory.ENGINE, "EngineSession", "liveWait", "WAITING",
                    "موتور اصلی در انتظار خوانش صفحه است — $reason")
            }
            delay(250)
            return
        }
        if (waitingLogged) {
            waitingLogged = false
            _state.value = _state.value.copy(liveHint = null)
        }

        val slots = perception.pieces.mapIndexed { index, piece -> index to piece }
            .filter { it.second != null }
        if (slots.isEmpty()) {
            delay(400)
            return
        }
        val pieces = slots.map { it.second!! }

        val stats = SearchStats()
        val t0 = System.nanoTime()
        val plan = agentRef.think(
            board = perception.board,
            tray = pieces,
            combo = 0,
            budgetMs = PowerBudgets.budgetMs(power),
            stats = stats,
        )
        val latencyMs = (System.nanoTime() - t0) / 1_000_000

        if (plan?.firstMove == null) {
            logEvent("هیچ حرکت قانونی روی صفحهٔ بازی دیده نشد؛ صبر برای تغییر وضعیت…")
            delay(1500)
            return
        }

        if (s.mode == OperatingMode.TEST) {
            publish(plan, stats, latencyMs)
            delay(SpeedLevels.delay(s.speed))
            return
        }

        val move = plan.firstMove!!
        val slot = slots[move.pieceIndex].first
        val rect = perception.boardRect ?: run {
            logEvent("صفحهٔ بازی هنوز شناسایی نشده است؛ در حال انتظار…")
            delay(700)
            return
        }
        val (endX, endY) = rect.cellCenter(move.row, move.col)
        val start = perception.centroids.getOrNull(slot)
            ?: perception.slots.getOrNull(slot)
            ?: run {
                logEvent("مختصات جایگاه قطعه در دسترس نیست.")
                delay(500)
                return
            }
        val request = DragRequest(
            slot = slot,
            row = move.row,
            col = move.col,
            startX = start.first,
            startY = start.second,
            endX = endX,
            endY = endY,
        )
        val dispatcher = gestureDispatcher
        val applied = if (dispatcher == null) {
            recordError("سرویس Accessibility فعال نیست؛ از تنظیمات سیستم فعالش کنید.")
            false
        } else {
            try {
                dispatcher(request)
            } catch (e: Exception) {
                recordError("خطای ارسال ژستور: ${e.message}")
                false
            }
        }
        publish(plan, stats, latencyMs)
        val beforeBoard = perception.board
        if (applied) {
            logEvent("حرکت اجرا شد: قطعهٔ جایگاه ${slot + 1} به خانهٔ (${move.row}, ${move.col}).")
            AppLogger.log(LogLevel.INFO, LogCategory.DRAG, "EngineSession", "dragDispatch", "DISPATCHED",
                "ژستور کشیدن اجرا شد: جایگاه ${slot + 1} از (${"%.0f".format(start.first)}, ${"%.0f".format(start.second)}) " +
                    "به خانهٔ (${move.row}, ${move.col}) در (${"%.0f".format(endX)}, ${"%.0f".format(endY)})")
        } else {
            logEvent("اجرای ژستور ممکن نشد؛ بررسی Accessibility و کالیبراسیون لازم است.")
            AppLogger.log(LogLevel.ERROR, LogCategory.DRAG, "EngineSession", "dragDispatch", "FAILED",
                "اجرای ژستور ناموفق بود — Accessibility یا کالیبراسیون.")
        }
        // Give the game time to animate and the screen reader time to refresh,
        // then verify the move actually changed the board.
        delay((SpeedLevels.delay(s.speed)).coerceAtLeast(1000))
        val after = _state.value.perception
        val afterBoard = after?.board
        if (applied && beforeBoard != null) {
            val changed = afterBoard != null && afterBoard != beforeBoard &&
                System.currentTimeMillis() - after.timestamp < 3000
            if (changed) {
                consecutiveDragFailures = 0
                AppLogger.log(LogLevel.INFO, LogCategory.DRAG, "EngineSession", "dragVerify", "SUCCESS",
                    "حرکت روی صفحهٔ بازی تأیید شد (وضعیت صفحه تغییر کرد).")
            } else {
                consecutiveDragFailures++
                AppLogger.log(LogLevel.WARNING, LogCategory.DRAG, "EngineSession", "dragVerify", "NOT_CONFIRMED",
                    "پس از ژستور، تغییر صفحه تأیید نشد ($consecutiveDragFailures از ۳).",
                    error = if (afterBoard == null) "خوانش تازه‌ای از صفحه در دسترس نیست" else null)
                if (consecutiveDragFailures >= 3) {
                    AppLogger.log(LogLevel.ERROR, LogCategory.DRAG, "EngineSession", "dragVerify", "FAILED",
                        "سه حرکت متوالی بدون تغییر صفحه — موتور متوقف می‌شود.")
                    _state.value = _state.value.copy(
                        status = EngineStatus.NEEDS_ATTENTION,
                        lastError = "حرکت‌ها روی بازی اعمال نمی‌شود — کالیبراسیون یا Accessibility را بررسی کنید.",
                    )
                    return
                }
            }
        }
    }

    private fun applyToLab(move: com.blackblast.engine.Move) {
        val s = _state.value
        val result = com.blackblast.engine.Rules.apply(s.lab.board, move.mask, move.piece.cellCount, s.lab.combo)
        val newTray = s.lab.tray.filterIndexed { i, _ -> i != move.pieceIndex }
            .ifEmpty { PieceGenerator.Uniform.nextTray(rng) }
        _state.value = s.copy(
            lab = s.lab.copy(
                board = result.board,
                tray = newTray,
                combo = result.combo,
                score = s.lab.score + result.points,
                moves = s.lab.moves + 1,
                lines = s.lab.lines + result.linesCleared,
            ),
            sessionMoves = s.sessionMoves + 1,
            sessionScore = s.sessionScore + result.points,
            sessionLines = s.sessionLines + result.linesCleared,
        )
    }

    private fun publish(plan: Plan, stats: SearchStats, latencyMs: Long) {
        val s = _state.value
        val runtime = Runtime.getRuntime()
        val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024f * 1024f)
        val elapsedMin = (System.currentTimeMillis() - s.runningSince).coerceAtLeast(1) / 60000.0
        val decisions = if (elapsedMin > 0) (s.sessionMoves + 1) / elapsedMin else 0.0
        _state.value = s.copy(
            lastPlan = plan,
            lastLatencyMs = latencyMs,
            stats = stats,
            latencyHistory = (s.latencyHistory + latencyMs).takeLast(60),
            nodesHistory = (s.nodesHistory + stats.nodesPerSecond()).takeLast(60),
            memoryMb = usedMb,
            decisionsPerMinute = decisions,
        )
    }

    private fun adaptivePower(s: EngineUiState): PowerLevel {
        val board = s.perception?.board ?: s.lab.board
        val fill = Bitboard.popcount(board) / 64.0
        return when {
            fill < 0.2 -> PowerLevel.LOW
            fill < 0.45 -> PowerLevel.MEDIUM
            fill < 0.7 -> PowerLevel.MAX
            else -> PowerLevel.PRO_MAX
        }
    }
}
