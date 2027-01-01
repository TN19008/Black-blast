package com.blackblast.engine

import kotlin.random.Random

/**
 * Model of the tray generator. The real distribution of Block Blast is not
 * public, so the model is pluggable:
 *  - [Uniform] assumes every shape is equally likely (safe default);
 *  - [Weighted] uses observed frequencies with Laplace smoothing, which the
 *    benchmark can estimate from recorded games.
 */
interface PieceGenerator {
    /** Draws the next tray of [size] pieces using [rng]. */
    fun nextTray(rng: Random, size: Int = 3): List<Piece>

    object Uniform : PieceGenerator {
        override fun nextTray(rng: Random, size: Int): List<Piece> =
            List(size) { Pieces.ALL[rng.nextInt(Pieces.ALL.size)] }
    }

    class Weighted(
        private val frequencies: Map<Piece, Int>,
        private val smoothing: Int = 1,
    ) : PieceGenerator {
        private val entries: List<Pair<Piece, Int>> =
            Pieces.ALL.map { it to (frequencies[it] ?: 0) + smoothing }

        private val total: Int = entries.sumOf { it.second }

        override fun nextTray(rng: Random, size: Int): List<Piece> =
            List(size) {
                var roll = rng.nextInt(total)
                for ((piece, weight) in entries) {
                    roll -= weight
                    if (roll < 0) return@List piece
                }
                entries.last().first
            }
    }
}

/** Records observed piece frequencies to build a weighted generator. */
class FrequencyTracker {
    private val counts = HashMap<Piece, Int>()

    fun record(piece: Piece) {
        counts[piece] = (counts[piece] ?: 0) + 1
    }

    fun recordAll(pieces: Collection<Piece>) = pieces.forEach(::record)

    fun toGenerator(): PieceGenerator = PieceGenerator.Weighted(counts)

    fun countsSnapshot(): Map<Piece, Int> = HashMap(counts)
}
