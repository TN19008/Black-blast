package com.blackblast.engine

/** Result of placing one piece on the board. */
data class MoveResult(
    val board: ULong,
    val linesCleared: Int,
    val rowsCleared: Int,
    val colsCleared: Int,
    val placePoints: Int,
    val clearPoints: Int,
    val combo: Int,
) {
    val points: Int get() = placePoints + clearPoints
}

/**
 * Scoring model. The exact official formula of Block Blast is not public and
 * differs between versions, so the model is explicit, documented and swappable.
 *
 * Default model:
 *  - placing a piece earns one point per cell placed;
 *  - clearing n lines at once earns 10 * n * n points;
 *  - every consecutive placement that clears at least one line raises the combo
 *    counter and multiplies clear points by the combo value (combo starts at 1).
 */
interface ScoringModel {
    fun score(placedCells: Int, linesCleared: Int, previousCombo: Int): MoveResult

    object Default : ScoringModel {
        override fun score(placedCells: Int, linesCleared: Int, previousCombo: Int): MoveResult {
            val combo = if (linesCleared > 0) previousCombo + 1 else 0
            val clear = if (linesCleared > 0) 10 * linesCleared * linesCleared * combo else 0
            return MoveResult(
                board = 0uL,
                linesCleared = linesCleared,
                rowsCleared = 0,
                colsCleared = 0,
                placePoints = placedCells,
                clearPoints = clear,
                combo = combo,
            )
        }
    }
}

/**
 * The exact game rules of Block Blast: place a piece, then simultaneously clear
 * every full row and every full column. Cleared lines never cause blocks to fall.
 *
 * This object is the single source of truth for the rules; the search, the
 * benchmark and the built-in simulator all reuse it.
 */
object Rules {
    /**
     * Applies [pieceMask] to [board] and resolves line clears.
     * The caller must guarantee the placement is legal ((board & pieceMask) == 0
     * and the mask stays inside the board).
     */
    fun apply(
        board: ULong,
        pieceMask: ULong,
        placedCells: Int,
        combo: Int,
        scoring: ScoringModel = ScoringModel.Default,
    ): MoveResult {
        val filled = board or pieceMask
        var clearMask = 0uL
        var rows = 0
        var cols = 0
        for (r in 0 until Bitboard.SIZE) {
            val rowMask = Bitboard.ROW_MASKS[r]
            if (filled and rowMask == rowMask) {
                clearMask = clearMask or rowMask
                rows++
            }
        }
        for (c in 0 until Bitboard.SIZE) {
            val colMask = Bitboard.COL_MASKS[c]
            if (filled and colMask == colMask) {
                clearMask = clearMask or colMask
                cols++
            }
        }
        val lines = rows + cols
        val base = scoring.score(placedCells, lines, combo)
        return base.copy(
            board = filled and clearMask.inv(),
            rowsCleared = rows,
            colsCleared = cols,
        )
    }

    /** True when the piece can be placed with its origin at (row, col). */
    fun isLegal(board: ULong, mask: ULong): Boolean = (board and mask) == 0uL

    /** All legal anchors of [piece] on [board]. */
    fun legalPlacements(board: ULong, piece: Piece): List<PlacementTable.Placement> {
        val table = PlacementTable.of(piece)
        val out = ArrayList<PlacementTable.Placement>(table.placements.size)
        for (p in table.placements) if ((board and p.mask) == 0uL) out.add(p)
        return out
    }

    /** True when at least one of the [pieces] can still be placed. */
    fun anyMove(board: ULong, pieces: Collection<Piece>): Boolean =
        pieces.any { p -> PlacementTable.of(p).placements.any { (board and it.mask) == 0uL } }

    /** Count of legal placements across all [pieces] (mobility). */
    fun mobility(board: ULong, pieces: Collection<Piece>): Int {
        var total = 0
        for (p in pieces) {
            for (pl in PlacementTable.of(p).placements) if ((board and pl.mask) == 0uL) total++
        }
        return total
    }
}

/**
 * Mutable game state used by the simulator and the benchmark.
 * The AI search uses its own immutable lightweight state for speed.
 */
class GameState(
    var board: ULong = 0uL,
    var score: Long = 0L,
    var combo: Int = 0,
    var moves: Int = 0,
    var lines: Int = 0,
    val scoring: ScoringModel = ScoringModel.Default,
) {
    /** Applies the placement and returns the move result. */
    fun place(piece: Piece, row: Int, col: Int): MoveResult {
        val mask = piece.maskAt(row, col)
        require((board and mask) == 0uL) { "Illegal placement of ${piece.id} at ($row,$col)" }
        val result = Rules.apply(board, mask, piece.cellCount, combo, scoring)
        board = result.board
        score += result.points
        combo = result.combo
        moves++
        lines += result.linesCleared
        return result
    }

    fun isGameOver(tray: Collection<Piece>): Boolean = !Rules.anyMove(board, tray)

    fun copy(): GameState = GameState(board, score, combo, moves, lines, scoring)
}
