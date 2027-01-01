package com.blackblast.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchTest {

    private fun board(vararg rows: String): ULong {
        var b = 0uL
        for ((r, row) in rows.withIndex()) {
            for (c in 0 until 8) if (row[c] == '#') b = b or Bitboard.bit(r, c)
        }
        return b
    }

    @Test
    fun `evaluator measures empty space quality`() {
        val empty = 0uL
        assertEquals(64, Evaluator.largestEmptyRect(empty))
        assertEquals(0, Evaluator.isolatedHoles(empty))
        assertEquals(1, Evaluator.emptyComponents(empty))

        val b = board(
            "########",
            "########",
            "########",
            "########",
            "########",
            "########",
            "########",
            "###.#.##",
        )
        assertEquals(2, Evaluator.isolatedHoles(b))
        assertEquals(2, Evaluator.emptyComponents(b))
    }

    @Test
    fun `agent completes an almost full row`() {
        val b = board(
            "#######.",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
            "........",
        )
        val agent = PredictiveAgent(PowerLevel.LOW, seed = 1L)
        val plan = agent.think(b, listOf(Pieces.byId("dot"), Pieces.byId("sq2"), Pieces.byId("line3h")), 0)
        assertNotNull(plan)
        assertNotNull(plan.firstMove)
        // The only sensible first move is the dot completing row 0.
        assertEquals("dot", plan.firstMove!!.piece.id)
        assertEquals(0, plan.firstMove!!.row)
        assertEquals(7, plan.firstMove!!.col)
        assertEquals(1, plan.linesCleared)
        assertTrue(plan.reasons.any { it.code == "clear_lines" })
    }

    @Test
    fun `agent returns null when game is over`() {
        val b = board(
            "########",
            "########",
            "########",
            "########",
            "########",
            "########",
            "########",
            "########",
        )
        val agent = PredictiveAgent(PowerLevel.LOW, seed = 1L)
        assertNull(agent.think(b, listOf(Pieces.byId("line2h")), 0))
    }

    @Test
    fun `search is deterministic for a fixed seed`() {
        val b = board(
            "..##....",
            "..##....",
            "........",
            "....##..",
            "....##..",
            "........",
            "##......",
            "##......",
        )
        val tray = listOf(Pieces.byId("line3h"), Pieces.byId("sq2"), Pieces.byId("c2_nw"))
        val a1 = PredictiveAgent(PowerLevel.MEDIUM, seed = 42L).think(b, tray, 0, budgetMs = 2000)
        val a2 = PredictiveAgent(PowerLevel.MEDIUM, seed = 42L).think(b, tray, 0, budgetMs = 2000)
        assertNotNull(a1); assertNotNull(a2)
        assertEquals(a1.firstMove, a2.firstMove)
    }

    @Test
    fun `search finishes within a generous budget`() {
        // A mid-game board: enough free space to keep the exact search busy.
        val b = board(
            "##..##..",
            "..##....",
            "...##...",
            "##....##",
            "..###...",
            "....##..",
            ".##...#.",
            "#....##.",
        )
        val tray = listOf(Pieces.byId("line4h"), Pieces.byId("sq2"), Pieces.byId("t_up"))
        val stats = SearchStats()
        val start = System.nanoTime()
        val plan = PredictiveAgent(PowerLevel.MAX, seed = 7L)
            .think(b, tray, 0, budgetMs = 1500, stats = stats)
        val wallMs = (System.nanoTime() - start) / 1_000_000
        assertNotNull(plan)
        assertTrue(wallMs < 10_000, "search took ${wallMs}ms")
        assertTrue(stats.nodes > 0)
        assertTrue(stats.depthCompleted >= 1)
    }

    @Test
    fun `self play games terminate and produce sane results`() {
        val result = SelfPlay.playGame(Bots.greedy(), seed = 99L, maxMoves = 500)
        assertTrue(result.score >= 0)
        assertTrue(result.moves in 1..500)
        // A greedy bot always clears at least one line over a full game.
        assertTrue(result.lines >= 1)
    }

    @Test
    fun `benchmark is reproducible`() {
        fun bots() = mapOf(
            "random" to Bots.random(seed = 5L),
            "greedy" to Bots.greedy(),
        )
        val s1 = SelfPlay.benchmark(bots(), games = 2, baseSeed = 123L)
        val s2 = SelfPlay.benchmark(bots(), games = 2, baseSeed = 123L)
        assertEquals(s1, s2)
    }

    @Test
    fun `predictive agent beats random play`() {
        val bots = mapOf(
            "random" to Bots.random(seed = 3L),
            "predictive" to Bots.predictive(PowerLevel.LOW, seed = 3L, budgetMs = 60),
        )
        val summary = SelfPlay.benchmark(bots, games = 2, baseSeed = 77L)
        val random = summary.first { it.name == "random" }
        val predictive = summary.first { it.name == "predictive" }
        assertTrue(
            predictive.avgScore > random.avgScore,
            "predictive ${predictive.avgScore} vs random ${random.avgScore}",
        )
    }
}
