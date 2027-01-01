package com.blackblast.engine

/**
 * A game piece defined by the set of cells it occupies, normalized so that
 * its bounding box starts at (0, 0). Pieces never rotate in Block Blast.
 */
data class Piece(
    val id: String,
    val cells: List<Pair<Int, Int>>,
) {
    val width: Int = cells.maxOf { it.second } + 1
    val height: Int = cells.maxOf { it.first } + 1
    val cellCount: Int = cells.size

    /** Mask of the piece placed with its bounding box origin at (row, col). */
    fun maskAt(row: Int, col: Int): ULong {
        var m = 0uL
        for ((r, c) in cells) m = m or Bitboard.bit(row + r, col + c)
        return m
    }

    /** Mask of the piece at origin (0, 0). */
    val originMask: ULong = maskAt(0, 0)

    override fun toString(): String = "$id(${cellCount})"
}

/**
 * The standard Block Blast piece catalogue: 29 fixed shapes covering dots,
 * lines, squares, rectangles, corners, T and S/Z families.
 */
object Pieces {
    private fun p(id: String, vararg cells: Pair<Int, Int>) = Piece(id, cells.toList())

    val ALL: List<Piece> = listOf(
        p("dot", 0 to 0),
        p("line2h", 0 to 0, 0 to 1),
        p("line2v", 0 to 0, 1 to 0),
        p("line3h", 0 to 0, 0 to 1, 0 to 2),
        p("line3v", 0 to 0, 1 to 0, 2 to 0),
        p("line4h", 0 to 0, 0 to 1, 0 to 2, 0 to 3),
        p("line4v", 0 to 0, 1 to 0, 2 to 0, 3 to 0),
        p("line5h", 0 to 0, 0 to 1, 0 to 2, 0 to 3, 0 to 4),
        p("line5v", 0 to 0, 1 to 0, 2 to 0, 3 to 0, 4 to 0),
        p("sq2", 0 to 0, 0 to 1, 1 to 0, 1 to 1),
        p("sq3", 0 to 0, 0 to 1, 0 to 2, 1 to 0, 1 to 1, 1 to 2, 2 to 0, 2 to 1, 2 to 2),
        p("rect2x3", 0 to 0, 0 to 1, 0 to 2, 1 to 0, 1 to 1, 1 to 2),
        p("rect3x2", 0 to 0, 0 to 1, 1 to 0, 1 to 1, 2 to 0, 2 to 1),
        // Small corners (3 cells in a 2x2 box)
        p("c2_nw", 0 to 0, 0 to 1, 1 to 0),
        p("c2_ne", 0 to 0, 0 to 1, 1 to 1),
        p("c2_sw", 0 to 0, 1 to 0, 1 to 1),
        p("c2_se", 0 to 1, 1 to 0, 1 to 1),
        // Big corners (5 cells in a 3x3 box)
        p("c3_nw", 0 to 0, 0 to 1, 0 to 2, 1 to 0, 2 to 0),
        p("c3_ne", 0 to 0, 0 to 1, 0 to 2, 1 to 2, 2 to 2),
        p("c3_sw", 0 to 0, 1 to 0, 2 to 0, 2 to 1, 2 to 2),
        p("c3_se", 0 to 2, 1 to 2, 2 to 0, 2 to 1, 2 to 2),
        // T shapes (4 cells)
        p("t_up", 0 to 0, 0 to 1, 0 to 2, 1 to 1),
        p("t_down", 1 to 0, 1 to 1, 1 to 2, 0 to 1),
        p("t_left", 0 to 0, 1 to 0, 2 to 0, 1 to 1),
        p("t_right", 0 to 1, 1 to 0, 1 to 1, 2 to 1),
        // S / Z shapes
        p("s_h", 0 to 1, 0 to 2, 1 to 0, 1 to 1),
        p("z_h", 0 to 0, 0 to 1, 1 to 1, 1 to 2),
        p("s_v", 0 to 0, 1 to 0, 1 to 1, 2 to 1),
        p("z_v", 0 to 1, 1 to 0, 1 to 1, 2 to 0),
    )

    private val byId: Map<String, Piece> = ALL.associateBy { it.id }

    fun byId(id: String): Piece = requireNotNull(byId[id]) { "Unknown piece id: $id" }
}

/**
 * Precomputed placement masks for every anchor of a piece.
 * Anchors are limited to positions where the piece stays fully on the board,
 * so a placement is legal exactly when (board & mask) == 0.
 */
class PlacementTable(piece: Piece) {
    data class Placement(val row: Int, val col: Int, val mask: ULong)

    val placements: List<Placement> = buildList {
        for (r in 0..(Bitboard.SIZE - piece.height)) {
            for (c in 0..(Bitboard.SIZE - piece.width)) {
                add(Placement(r, c, piece.maskAt(r, c)))
            }
        }
    }

    companion object {
        private val cache = HashMap<Piece, PlacementTable>()

        fun of(piece: Piece): PlacementTable = cache.getOrPut(piece) { PlacementTable(piece) }
    }
}
