package com.blackblast.engine

/** Weight set of the position evaluator. Tuned per power level. */
data class EvalWeights(
    val mobility: Double,
    val empty: Double,
    val largestRect: Double,
    val isolated: Double,
    val components: Double,
    val bigPiece: Double,
)

/**
 * Analysis power levels. Higher levels spend more search effort:
 * more chance samples, deeper rollouts and a larger node budget.
 */
enum class PowerLevel(
    val weights: EvalWeights,
    val chanceSamples: Int,
    val rolloutDepth: Int,
    val nodeBudget: Int,
) {
    LOW(
        EvalWeights(0.9, 1.0, 2.0, 6.0, 1.5, 8.0),
        chanceSamples = 2, rolloutDepth = 0, nodeBudget = 60_000,
    ),
    MEDIUM(
        EvalWeights(1.0, 1.0, 2.5, 6.0, 1.5, 10.0),
        chanceSamples = 4, rolloutDepth = 3, nodeBudget = 150_000,
    ),
    MAX(
        EvalWeights(1.1, 1.0, 3.0, 7.0, 2.0, 12.0),
        chanceSamples = 6, rolloutDepth = 6, nodeBudget = 300_000,
    ),
    PRO_MAX(
        EvalWeights(1.2, 1.0, 3.5, 8.0, 2.0, 14.0),
        chanceSamples = 8, rolloutDepth = 9, nodeBudget = 500_000,
    ),
    ULTRA(
        EvalWeights(1.3, 1.0, 4.0, 9.0, 2.5, 16.0),
        chanceSamples = 12, rolloutDepth = 12, nodeBudget = 800_000,
    ),
}

/**
 * Position evaluation: mobility, quality of the empty space, big-piece
 * readiness, isolated holes and fragmentation. Every feature is computed from
 * the board alone, so evaluation is cheap and cacheable.
 */
object Evaluator {
    /** Pieces used as a probe set for future flexibility. */
    private val SAMPLE_PIECES: List<Piece> = listOf(
        Pieces.byId("dot"), Pieces.byId("line2h"), Pieces.byId("line3h"),
        Pieces.byId("sq2"), Pieces.byId("sq3"), Pieces.byId("c3_nw"),
    )

    /** Largest rectangle of empty cells (histogram method). */
    fun largestEmptyRect(board: ULong): Int {
        val heights = IntArray(Bitboard.SIZE)
        var best = 0
        for (r in 0 until Bitboard.SIZE) {
            for (c in 0 until Bitboard.SIZE) {
                heights[c] = if (!Bitboard.isSet(board, r, c)) heights[c] + 1 else 0
            }
            // Largest rectangle in histogram for this row.
            val stack = IntArray(Bitboard.SIZE)
            var top = -1
            for (c in 0..Bitboard.SIZE) {
                val h = if (c < Bitboard.SIZE) heights[c] else 0
                while (top >= 0 && heights[stack[top]] >= h) {
                    val height = heights[stack[top]]
                    top--
                    val left = if (top >= 0) stack[top] + 1 else 0
                    val area = height * (c - left)
                    if (area > best) best = area
                }
                if (c < Bitboard.SIZE) stack[++top] = c
            }
        }
        return best
    }

    /** Empty cells whose every neighbour is a wall or a filled cell. */
    fun isolatedHoles(board: ULong): Int {
        var count = 0
        for (r in 0 until Bitboard.SIZE) {
            for (c in 0 until Bitboard.SIZE) {
                if (Bitboard.isSet(board, r, c)) continue
                val up = r == 0 || Bitboard.isSet(board, r - 1, c)
                val down = r == Bitboard.SIZE - 1 || Bitboard.isSet(board, r + 1, c)
                val left = c == 0 || Bitboard.isSet(board, r, c - 1)
                val right = c == Bitboard.SIZE - 1 || Bitboard.isSet(board, r, c + 1)
                if (up && down && left && right) count++
            }
        }
        return count
    }

    /** Number of 4-connected empty regions. */
    fun emptyComponents(board: ULong): Int {
        var visited = 0uL
        var components = 0
        for (r in 0 until Bitboard.SIZE) {
            for (c in 0 until Bitboard.SIZE) {
                val bit = Bitboard.bit(r, c)
                if ((board and bit) != 0uL || (visited and bit) != 0uL) continue
                components++
                // BFS flood fill
                var frontier = bit
                visited = visited or bit
                while (frontier != 0uL) {
                    var next = 0uL
                    var f = frontier
                    while (f != 0uL) {
                        val idx = f.countTrailingZeroBits()
                        f = f and (f - 1uL)
                        val rr = Bitboard.rowOf(idx)
                        val cc = Bitboard.colOf(idx)
                        if (rr > 0) next = next or Bitboard.bit(rr - 1, cc)
                        if (rr < Bitboard.SIZE - 1) next = next or Bitboard.bit(rr + 1, cc)
                        if (cc > 0) next = next or Bitboard.bit(rr, cc - 1)
                        if (cc < Bitboard.SIZE - 1) next = next or Bitboard.bit(rr, cc + 1)
                    }
                    frontier = next and board.inv() and visited.inv()
                    visited = visited or frontier
                }
            }
        }
        return components
    }

    /** True when a 3x3 square still fits somewhere. */
    fun hasBigPieceSpace(board: ULong): Boolean =
        Rules.legalPlacements(board, Pieces.byId("sq3")).isNotEmpty()

    /** Tray-independent board features, cached per board. */
    private data class BoardFeatures(
        val empty: Int,
        val rect: Int,
        val iso: Int,
        val comps: Int,
        val big: Double,
        val mobilityFuture: Int,
    ) {
        fun score(w: EvalWeights): Double =
            w.mobility * mobilityFuture +
                w.empty * empty +
                w.largestRect * rect +
                w.bigPiece * big -
                w.isolated * iso -
                w.components * (comps - 1).coerceAtLeast(0)
    }

    private val featureCache = HashMap<ULong, BoardFeatures>()

    private fun features(board: ULong): BoardFeatures {
        featureCache[board]?.let { return it }
        val f = BoardFeatures(
            empty = Bitboard.emptyCells(board),
            rect = largestEmptyRect(board),
            iso = isolatedHoles(board),
            comps = emptyComponents(board),
            big = if (hasBigPieceSpace(board)) 1.0 else 0.0,
            mobilityFuture = Rules.mobility(board, SAMPLE_PIECES),
        )
        if (featureCache.size > 120_000) featureCache.clear()
        featureCache[board] = f
        return f
    }

    /**
     * Static evaluation of a board. Higher is better. The tray is used for
     * mobility; when it is empty only the probe set is used.
     */
    fun evaluate(board: ULong, tray: Collection<Piece>, w: EvalWeights): Double {
        val mobilityTray = if (tray.isEmpty()) 0 else Rules.mobility(board, tray)
        return features(board).score(w) + w.mobility * mobilityTray
    }
}
