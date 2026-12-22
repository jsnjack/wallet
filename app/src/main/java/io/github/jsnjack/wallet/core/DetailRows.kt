package io.github.jsnjack.wallet.core

/** Lays out a ticket's labelled values in rows, so that a long value gets the room it needs. */
object DetailRows {
    /** The most values in one row. */
    const val COLUMNS = 4

    /**
     * Splits values with these [widths] into rows of at most [COLUMNS] that
     * fit in [total], keeping their order. Returns the width of each cell,
     * row by row: at least one column, so short values line up, and at most
     * the whole row.
     */
    fun pack(widths: List<Int>, total: Int): List<List<Int>> {
        val rows = mutableListOf<MutableList<Int>>()
        widths.forEach { width ->
            val cell = width.coerceAtLeast(total / COLUMNS).coerceAtMost(total)
            val row = rows.lastOrNull()?.takeIf { it.size < COLUMNS && it.sum() + cell <= total }
            if (row != null) row += cell else rows += mutableListOf(cell)
        }
        return rows
    }
}
