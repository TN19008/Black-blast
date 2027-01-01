package com.blackblast.engine

/**
 * Command-line benchmark: compares the random, greedy and predictive bots
 * over seeded self-play games and prints real measured numbers.
 *
 * Usage: gradle run --args "<games> <budgetMs>"
 */
fun main(args: Array<String>) {
    val games = args.getOrNull(0)?.toIntOrNull() ?: 5
    val budgetMs = args.getOrNull(1)?.toLongOrNull() ?: 250L

    println("Black Blast engine benchmark — $games seeded games per bot, budget ${budgetMs}ms/move")
    println("=".repeat(78))

    val bots = mapOf(
        "random" to Bots.random(seed = 11L),
        "greedy" to Bots.greedy(),
        "predictive(LOW)" to Bots.predictive(PowerLevel.LOW, seed = 11L, budgetMs = budgetMs),
        "predictive(MEDIUM)" to Bots.predictive(PowerLevel.MEDIUM, seed = 11L, budgetMs = budgetMs),
    )

    val startTime = System.nanoTime()
    val summaries = SelfPlay.benchmark(bots, games = games, baseSeed = 20261231L)
    val elapsedMs = (System.nanoTime() - startTime) / 1_000_000

    println("%-20s %10s %10s %10s".format("bot", "avg score", "avg moves", "avg lines"))
    for (s in summaries) {
        println("%-20s %10.0f %10.1f %10.1f".format(s.name, s.avgScore, s.avgMoves, s.avgLines))
    }
    println("-".repeat(78))
    println("total wall time: ${elapsedMs}ms")

    // Live search metrics for one representative position.
    val stats = SearchStats()
    val board = 0x0000000000000000uL
    val tray = listOf(Pieces.byId("line4h"), Pieces.byId("sq2"), Pieces.byId("t_up"))
    val agent = PredictiveAgent(PowerLevel.MEDIUM, seed = 3L)
    val t0 = System.nanoTime()
    val plan = agent.think(board, tray, 0, budgetMs = budgetMs, stats = stats)
    val thinkMs = (System.nanoTime() - t0) / 1_000_000
    println(
        "single decision (MEDIUM): value=%.1f nodes=%d evals=%d ttHits=%d depth=%d latency=%dms nodes/s=%.0f cache=%.1f%%"
            .format(
                plan?.value ?: Double.NaN, stats.nodes, stats.evals, stats.ttHits,
                stats.depthCompleted, thinkMs, stats.nodesPerSecond(), stats.cacheHitRate() * 100,
            ),
    )
}
