package com.blackblast.engine

import kotlin.random.Random

/** A concrete placement chosen for a tray piece. */
data class Move(
    val pieceIndex: Int,
    val row: Int,
    val col: Int,
    val mask: ULong,
    val piece: Piece,
)

/** Structured explanation entry for the "why this move" panel. */
data class Reason(val code: String, val value: Int)

/** Result of a completed search. */
data class Plan(
    val firstMove: Move?,
    val value: Double,
    val pointsGained: Int,
    val linesCleared: Int,
    val reasons: List<Reason>,
)

/** Live search counters exposed to the monitoring UI. */
class SearchStats {
    var nodes: Long = 0
    var evals: Long = 0
    var ttHits: Long = 0
    var rollouts: Long = 0
    var rolloutNodes: Long = 0
    var depthCompleted: Int = 0
    var aborted: Boolean = false
    var latencyMs: Long = 0

    fun nodesPerSecond(): Double =
        if (latencyMs > 0) nodes * 1000.0 / latencyMs else 0.0

    fun cacheHitRate(): Double {
        val total = nodes + ttHits
        return if (total > 0) ttHits.toDouble() / total else 0.0
    }

    fun reset() {
        nodes = 0; evals = 0; ttHits = 0; rollouts = 0; rolloutNodes = 0
        depthCompleted = 0; aborted = false; latencyMs = 0
    }
}

/**
 * The predictive search engine.
 *
 *  1. Exact search over the pieces currently in the tray (all orders, all
 *     anchors) with a transposition table — deterministic planning.
 *  2. Chance sampling of future trays with greedy rollouts — probabilistic
 *     prediction of unknown pieces.
 *  3. Iterative deepening (tray depth 1..N) under a node/time budget — anytime
 *     behaviour: the best fully completed depth is always used.
 */
class Search(
    private val weights: EvalWeights,
    private val generator: PieceGenerator = PieceGenerator.Uniform,
    private val rng: Random = Random.Default,
) {
    private data class TTKey(val board: ULong, val meta: Int)

/** Weight of the expected future score per placement relative to static eval. */
private val ROLLOUT_WEIGHT = 2.0

    private val tt = HashMap<TTKey, Double>()

    private fun metaOf(remaining: List<Piece>, combo: Int): Int {
        var code = 0
        for (i in remaining.indices) {
            val idx = Pieces.ALL.indexOf(remaining[i])
            code = code or ((idx + 1) shl (i * 5))
        }
        return (code shl 4) or (combo and 0xF)
    }

    /**
     * Finds the best first move for the current tray. [rolloutDepth] is the
     * number of future placements considered probabilistically at the leaves.
     */
    fun bestPlan(
        board: ULong,
        tray: List<Piece>,
        combo: Int,
        rolloutDepth: Int,
        chanceSamples: Int,
        nodeBudget: Long,
        deadlineNs: Long = Long.MAX_VALUE,
        rolloutBudget: Long = 400_000,
        stats: SearchStats = SearchStats(),
    ): Plan {
        val start = System.nanoTime()
        stats.reset()
        var best: Plan? = null
        val maxDepth = tray.size
        for (depth in 1..maxDepth) {
            val iteration = solveDepth(board, tray, combo, depth, rolloutDepth, chanceSamples, nodeBudget, rolloutBudget, deadlineNs, stats)
            if (iteration == null) break // budget or deadline exhausted
            best = iteration
            stats.depthCompleted = depth
            if (stats.aborted || System.nanoTime() > deadlineNs) break
        }
        stats.latencyMs = (System.nanoTime() - start) / 1_000_000
        return best ?: Plan(
            firstMove = null,
            value = Double.NEGATIVE_INFINITY,
            pointsGained = 0,
            linesCleared = 0,
            reasons = emptyList(),
        )
    }

    /** Runs one iterative-deepening iteration over exactly [depth] placements. */
    private fun solveDepth(
        board: ULong,
        tray: List<Piece>,
        combo: Int,
        depth: Int,
        rolloutDepth: Int,
        chanceSamples: Int,
        nodeBudget: Long,
        rolloutBudget: Long,
        deadlineNs: Long,
        stats: SearchStats,
    ): Plan? {
        var bestMove: Move? = null
        var bestValue = Double.NEGATIVE_INFINITY
        var bestLines = 0
        var bestPoints = 0
        val seen = HashSet<Int>() // dedupe identical pieces at the root
        for (i in tray.indices) {
            if (!seen.add(Pieces.ALL.indexOf(tray[i]))) continue
            val piece = tray[i]
            for (p in PlacementTable.of(piece).placements) {
                if ((board and p.mask) != 0uL) continue
                stats.nodes++
                if (stats.nodes > nodeBudget || (stats.nodes and 1023L == 0L && System.nanoTime() > deadlineNs)) {
                    stats.aborted = true
                    return null
                }
                val result = Rules.apply(board, p.mask, piece.cellCount, combo)
                val remaining = tray.filterIndexed { idx, _ -> idx != i }
                val future = if (depth > 1) {
                    solve(result.board, remaining, result.combo, depth - 1, rolloutDepth, chanceSamples, nodeBudget, rolloutBudget, deadlineNs, stats)
                } else {
                    leafValue(result.board, remaining, result.combo, rolloutDepth, chanceSamples, rolloutBudget, stats)
                }
                if (stats.aborted) return null
                val value = result.points + future
                if (value > bestValue) {
                    bestValue = value
                    bestMove = Move(i, p.row, p.col, p.mask, piece)
                    bestLines = result.linesCleared
                    bestPoints = result.points
                }
            }
        }
        if (bestMove == null) return null
        return Plan(
            firstMove = bestMove,
            value = bestValue,
            pointsGained = bestPoints,
            linesCleared = bestLines,
            reasons = reasonsFor(board, tray, combo, bestMove, bestLines),
        )
    }

    /** Max search over the remaining tray pieces, memoised in the TT. */
    private fun solve(
        board: ULong,
        remaining: List<Piece>,
        combo: Int,
        depth: Int,
        rolloutDepth: Int,
        chanceSamples: Int,
        nodeBudget: Long,
        rolloutBudget: Long,
        deadlineNs: Long,
        stats: SearchStats,
    ): Double {
        if (remaining.isEmpty()) {
            return leafValue(board, emptyList(), combo, rolloutDepth, chanceSamples, rolloutBudget, stats)
        }
        if (!Rules.anyMove(board, remaining)) {
            stats.evals++
            return -1_000_000.0 + Evaluator.evaluate(board, remaining, weights)
        }
        val key = TTKey(board, metaOf(remaining, combo) or (depth shl 20))
        tt[key]?.let { stats.ttHits++; return it }
        var best = Double.NEGATIVE_INFINITY
        val seen = HashSet<Int>()
        for (i in remaining.indices) {
            if (!seen.add(Pieces.ALL.indexOf(remaining[i]))) continue
            val piece = remaining[i]
            for (p in PlacementTable.of(piece).placements) {
                if ((board and p.mask) != 0uL) continue
                stats.nodes++
                if (stats.nodes > nodeBudget || (stats.nodes and 1023L == 0L && System.nanoTime() > deadlineNs)) {
                    stats.aborted = true
                    return best
                }
                val result = Rules.apply(board, p.mask, piece.cellCount, combo)
                val rest = remaining.filterIndexed { idx, _ -> idx != i }
                val future = if (depth > 1) {
                    solve(result.board, rest, result.combo, depth - 1, rolloutDepth, chanceSamples, nodeBudget, rolloutBudget, deadlineNs, stats)
                } else {
                    leafValue(result.board, rest, result.combo, rolloutDepth, chanceSamples, rolloutBudget, stats)
                }
                if (stats.aborted) return best
                val value = result.points + future
                if (value > best) best = value
            }
        }
        if (best == Double.NEGATIVE_INFINITY) best = -1_000_000.0
        tt[key] = best
        return best
    }

    /** Static evaluation plus the expected score of sampled future trays. */
    private fun leafValue(
        board: ULong,
        remaining: List<Piece>,
        combo: Int,
        rolloutDepth: Int,
        chanceSamples: Int,
        rolloutBudget: Long,
        stats: SearchStats,
    ): Double {
        stats.evals++
        val static = Evaluator.evaluate(board, remaining, weights)
        if (rolloutDepth <= 0 || chanceSamples <= 0 || stats.rolloutNodes >= rolloutBudget) {
            return static
        }
        var total = 0.0
        repeat(chanceSamples) {
            total += rollout(board, combo, rolloutDepth, rolloutBudget, stats)
            stats.rollouts++
        }
        val perStep = total / (chanceSamples * rolloutDepth)
        return static + ROLLOUT_WEIGHT * perStep
    }

    /** Greedy rollout over unknown future trays; an approximation of chance value. */
    private fun rollout(
        board0: ULong,
        combo0: Int,
        depth: Int,
        rolloutBudget: Long,
        stats: SearchStats,
    ): Double {
        var board = board0
        var combo = combo0
        var points = 0.0
        var tray: List<Piece> = generator.nextTray(rng)
        var steps = 0
        while (steps < depth) {
            var bestPoints = -1
            var bestMask = 0uL
            var bestIdx = -1
            var bestLines = 0
            for (i in tray.indices) {
                for (p in PlacementTable.of(tray[i]).placements) {
                    if ((board and p.mask) != 0uL) continue
                    stats.rolloutNodes++
                    if (stats.rolloutNodes > rolloutBudget) break
                    val result = Rules.apply(board, p.mask, tray[i].cellCount, combo)
                    if (result.points > bestPoints) {
                        bestPoints = result.points
                        bestMask = p.mask
                        bestIdx = i
                        bestLines = result.linesCleared
                    }
                }
            }
            if (bestIdx < 0) break // dead end stops the rollout
            val result = Rules.apply(board, bestMask, tray[bestIdx].cellCount, combo)
            board = result.board
            combo = result.combo
            points += result.points
            tray = tray.filterIndexed { idx, _ -> idx != bestIdx }
            if (tray.isEmpty()) tray = generator.nextTray(rng)
            steps++
        }
        return points
    }

    /** Builds the structured explanation of the chosen move. */
    private fun reasonsFor(
        board: ULong,
        tray: List<Piece>,
        combo: Int,
        move: Move,
        lines: Int,
    ): List<Reason> {
        val before = Evaluator.evaluate(board, tray, weights)
        val result = Rules.apply(board, move.mask, move.piece.cellCount, combo)
        val after = Evaluator.evaluate(result.board, tray.filterIndexed { i, _ -> i != move.pieceIndex }, weights)
        val reasons = ArrayList<Reason>()
        if (lines > 0) reasons += Reason("clear_lines", lines)
        if (result.points > 0) reasons += Reason("points", result.points)
        val delta = (after - before).toInt()
        if (delta >= 0) reasons += Reason("position", delta)
        if (Evaluator.hasBigPieceSpace(result.board)) reasons += Reason("big_space", 1)
        if (Evaluator.isolatedHoles(result.board) < Evaluator.isolatedHoles(board)) {
            reasons += Reason("holes_reduced", 1)
        }
        return reasons
    }
}

/**
 * The decision agent exposed to the app. Stateless between calls; the caller
 * provides the board, tray, combo and a time budget.
 */
class PredictiveAgent(
    val power: PowerLevel = PowerLevel.MEDIUM,
    generator: PieceGenerator = PieceGenerator.Uniform,
    seed: Long? = null,
) {
    private val search = Search(
        weights = power.weights,
        generator = generator,
        rng = if (seed != null) Random(seed) else Random.Default,
    )

    /**Chooses the next move, or null when no legal move exists. */
    fun think(
        board: ULong,
        tray: List<Piece>,
        combo: Int,
        budgetMs: Long = 1200,
        stats: SearchStats = SearchStats(),
    ): Plan? {
        if (tray.isEmpty() || !Rules.anyMove(board, tray)) return null
        val deadline = System.nanoTime() + budgetMs * 1_000_000
        return search.bestPlan(
            board = board,
            tray = tray,
            combo = combo,
            rolloutDepth = power.rolloutDepth,
            chanceSamples = power.chanceSamples,
            nodeBudget = power.nodeBudget.toLong(),
            rolloutBudget = power.nodeBudget.toLong() * 4,
            deadlineNs = deadline,
            stats = stats,
        )
    }
}
