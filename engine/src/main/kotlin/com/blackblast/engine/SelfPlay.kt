package com.blackblast.engine

import kotlin.random.Random

/** Immutable agent input. */
data class AgentState(
    val board: ULong,
    val tray: List<Piece>,
    val combo: Int,
)

/** A policy that picks the next move for a state, or null when stuck. */
fun interface Bot {
    fun move(state: AgentState): Move?
}

object Bots {
    /** Uniformly random legal move. Baseline for the benchmark. */
    fun random(seed: Long? = null): Bot {
        val rng = if (seed != null) Random(seed) else Random.Default
        return Bot { state ->
            val moves = ArrayList<Move>()
            for (i in state.tray.indices) {
                val piece = state.tray[i]
                for (p in PlacementTable.of(piece).placements) {
                    if ((state.board and p.mask) == 0uL) {
                        moves += Move(i, p.row, p.col, p.mask, piece)
                    }
                }
            }
            if (moves.isEmpty()) null else moves[rng.nextInt(moves.size)]
        }
    }

    /** Greedy: maximises the immediate score of the current placement. */
    fun greedy(): Bot = Bot { state ->
        var best: Move? = null
        var bestPoints = -1
        for (i in state.tray.indices) {
            val piece = state.tray[i]
            for (p in PlacementTable.of(piece).placements) {
                if ((state.board and p.mask) != 0uL) continue
                val result = Rules.apply(state.board, p.mask, piece.cellCount, state.combo)
                if (result.points > bestPoints) {
                    bestPoints = result.points
                    best = Move(i, p.row, p.col, p.mask, piece)
                }
            }
        }
        best
    }

    /** Wraps the predictive agent as a benchmark bot. */
    fun predictive(power: PowerLevel, seed: Long? = null, budgetMs: Long = 800): Bot {
        val agent = PredictiveAgent(power = power, seed = seed)
        return Bot { state ->
            agent.think(state.board, state.tray, state.combo, budgetMs)?.firstMove
        }
    }
}

/** Result of one simulated game. */
data class GameResult(
    val score: Long,
    val moves: Int,
    val lines: Int,
    val dead: Boolean,
)

/**
 * Self-play laboratory: plays full games with a seeded generator so results
 * are reproducible. Used by tests, the benchmark and the in-app diagnostics.
 */
object SelfPlay {
    fun playGame(
        bot: Bot,
        seed: Long,
        generator: PieceGenerator = PieceGenerator.Uniform,
        maxMoves: Int = 2000,
    ): GameResult {
        val rng = Random(seed)
        var board = 0uL
        var score = 0L
        var combo = 0
        var moves = 0
        var lines = 0
        var tray: List<Piece> = generator.nextTray(rng)
        while (moves < maxMoves) {
            val move = bot.move(AgentState(board, tray, combo))
            if (move == null) break
            val result = Rules.apply(board, move.mask, move.piece.cellCount, combo)
            board = result.board
            score += result.points
            combo = result.combo
            moves++
            lines += result.linesCleared
            tray = tray.filterIndexed { i, _ -> i != move.pieceIndex }
            if (tray.isEmpty()) tray = generator.nextTray(rng)
        }
        return GameResult(score, moves, lines, dead = moves < maxMoves)
    }

    data class Summary(
        val name: String,
        val games: Int,
        val avgScore: Double,
        val avgMoves: Double,
        val avgLines: Double,
    )

    /** Benchmarks several bots over the same seeds and returns summaries. */
    fun benchmark(
        bots: Map<String, Bot>,
        games: Int,
        baseSeed: Long = 20261231L,
        onGame: ((name: String, result: GameResult) -> Unit)? = null,
    ): List<Summary> {
        val out = ArrayList<Summary>()
        for ((name, bot) in bots) {
            var score = 0L
            var moves = 0
            var lines = 0
            for (g in 0 until games) {
                val result = playGame(bot, baseSeed + g)
                score += result.score
                moves += result.moves
                lines += result.lines
                onGame?.invoke(name, result)
            }
            out += Summary(
                name = name,
                games = games,
                avgScore = score.toDouble() / games,
                avgMoves = moves.toDouble() / games,
                avgLines = lines.toDouble() / games,
            )
        }
        return out
    }
}
