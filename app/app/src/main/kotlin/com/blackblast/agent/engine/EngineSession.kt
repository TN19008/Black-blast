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

/** Everything the UI needs to render the engine. All numbers are real. */
data class EngineUiState(
    val status: EngineStatus = EngineStatus.IDLE,
    val mode: OperatingMode = OperatingMode.AUTOMATIC,
    val inputMode: InputMode = InputMode.LAB,
    val power: PowerLevel = PowerLevel.MEDIUM,
    val speed: Int = 2,
    val lab: LabState = LabState(),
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
 * loop, exposes an immutable [EngineUiState] stream and persists session
 * reports through [reportSink].
 */
object EngineSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(EngineUiState())
    val state: StateFlow<EngineUiState> = _state

    private var loopJob: Job? = null
    private var agent: PredictiveAgent? = null
    private var agentPower: PowerLevel? = null
    private val rng = Random(System.currentTimeMillis())

    /** Called with a finished session report; set by the Application layer. */
    var reportSink: (suspend (com.blackblast.agent.data.SessionReportEntity) -> Unit)? = null

    /** Executes a drag for LIVE mode; returns false when input is unavailable. */
    var gestureDispatcher: (suspend (com.blackblast.engine.Move, LabState) -> Boolean)? = null

    fun start(
        power: PowerLevel,
        speed: Int,
        mode: OperatingMode,
        inputMode: InputMode,
        seed: Long? = null,
    ) {
        if (loopJob?.isActive == true) return
        agent = PredictiveAgent(
            power = power,
            generator = PieceGenerator.Uniform,
            seed = seed ?: System.currentTimeMillis(),
        )
        agentPower = power
        val generator = PieceGenerator.Uniform
        val tray = generator.nextTray(rng)
        _state.value = _state.value.copy(
            status = EngineStatus.RUNNING,
            mode = mode,
            inputMode = inputMode,
            power = power,
            speed = speed,
            lab = LabState(tray = tray),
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
        loopJob = scope.launch { loop(generator) }
    }

    fun pause() {
        if (_state.value.status == EngineStatus.RUNNING) {
            _state.value = _state.value.copy(status = EngineStatus.PAUSED)
        }
    }

    fun resume() {
        if (_state.value.status == EngineStatus.PAUSED) {
            _state.value = _state.value.copy(status = EngineStatus.RUNNING)
        }
    }

    fun stop() {
        val s = _state.value
        if (s.status != EngineStatus.IDLE) {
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
        _state.value = _state.value.copy(status = EngineStatus.IDLE)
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
    }

    private suspend fun loop(generator: PieceGenerator) {
        while (scope.isActive && loopJob?.isActive == true) {
            val s = _state.value
            if (s.status != EngineStatus.RUNNING) {
                delay(150)
                continue
            }
            val power = when (s.mode) {
                OperatingMode.ADAPTIVE -> adaptivePower(s)
                else -> s.power
            }
            if (agentPower != power) {
                agent = PredictiveAgent(power = power, seed = System.nanoTime())
                agentPower = power
            }
            val agentRef = agent ?: PredictiveAgent(power)
            val stats = SearchStats()
            val t0 = System.nanoTime()
            val plan = try {
                agentRef.think(
                    board = s.lab.board,
                    tray = s.lab.tray,
                    combo = s.lab.combo,
                    budgetMs = PowerBudgets.budgetMs(power),
                    stats = stats,
                )
            } catch (e: Exception) {
                recordError("خطای موتور: ${e.message}")
                null
            }
            val latencyMs = (System.nanoTime() - t0) / 1_000_000

            if (plan?.firstMove == null) {
                _state.value = _state.value.copy(
                    status = EngineStatus.NEEDS_ATTENTION,
                    lastError = "هیچ حرکت قانونی باقی نمانده است — پایان بازی.",
                )
                return
            }

            if (s.mode == OperatingMode.TEST) {
                // Test mode: analyse and display the suggestion without executing it.
                publish(plan, stats, latencyMs, applied = false)
            } else {
                val move = plan.firstMove ?: return
                val applied = if (s.inputMode == InputMode.LIVE) {
                    val dispatcher = gestureDispatcher
                    if (dispatcher == null) {
                        recordError("مسیر ورودی در دسترس نیست (Accessibility غیرفعال است).")
                        false
                    } else {
                        try {
                            dispatcher(move, s.lab)
                        } catch (e: Exception) {
                            recordError("خطای ارسال ورودی: ${e.message}")
                            false
                        }
                    }
                } else {
                    applyToLab(move)
                    true
                }
                if (!applied && s.inputMode == InputMode.LIVE) {
                    // Live input failed twice in a row -> pause instead of looping forever.
                    delay(1000)
                    if (_state.value.errors >= 2) {
                        _state.value = _state.value.copy(status = EngineStatus.PAUSED)
                    }
                }
                publish(plan, stats, latencyMs, applied = applied)
            }

            val delayMs = SpeedLevels.delay(_state.value.speed)
            delay(delayMs)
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

    private fun publish(plan: Plan, stats: SearchStats, latencyMs: Long, applied: Boolean) {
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
        val fill = Bitboard.popcount(s.lab.board) / 64.0
        return when {
            fill < 0.2 -> PowerLevel.LOW
            fill < 0.45 -> PowerLevel.MEDIUM
            fill < 0.7 -> PowerLevel.MAX
            else -> PowerLevel.PRO_MAX
        }
    }
}
