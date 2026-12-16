package com.kaajjo.libresudoku.core.generator.rating

/**
 * Disjoint ALS-XZ, one selected restricted common candidate (RCC), ALS sizes <= configured cap
 */
internal object AlsTechniques {

    private class Als(val cells: IntArray, val symbols: Int, val unit: Int)

    /**
     * Finds eliminations from two disjoint almost-locked sets.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     */
    fun xz(s: LogicalState): LogicalStep? {
        val t = s.topology
        val sets = ArrayList<Als>()
        val scratch = s.scratch()
        val pool = scratch.pool
        val witnesses = scratch.cells
        for (u in t.units.indices) {
            s.control.check()
            for (k in 1..s.control.limits.maxAlsSize) {
                var count = 0
                for (cell in t.units[u]) {
                    if (population(s.masks[cell]) in 2..k + 1) pool[count++] = cell
                }
                // Every one-cell set has already appeared in its row
                if (k == 1 && u >= t.n) {
                    s.control.tick(count)
                    continue
                }
                combinations(count, k, s.control, scratch.combinations[k]) { indices ->
                    var union = 0
                    for (i in indices) {
                        union = union or s.masks[pool[i]]
                    }
                    if (population(union) != k + 1) return@combinations false
                    // A larger set belongs to two units only if a box repeats a row or column
                    if (u >= 2 * t.n) {
                        val first = pool[indices[0]]
                        if (indices.all { t.row[pool[it]] == t.row[first] } ||
                            indices.all { t.col[pool[it]] == t.col[first] }
                        ) {
                            return@combinations false
                        }
                    }
                    sets += Als(IntArray(k) { pool[indices[it]] }, union, u)
                    false
                }
            }
        }

        for (i in sets.indices) {
            val a = sets[i]
            for (j in i + 1 until sets.size) {
                s.control.tick()
                val b = sets[j]
                val common = a.symbols and b.symbols
                if (population(common) < 2 || a.cells.any { it in b.cells }) continue
                var restricted = common
                while (restricted != 0) {
                    val x = firstValue(restricted)
                    restricted = restricted and (restricted - 1)
                    val restrictedToPeers = a.cells.all { ac ->
                        !s.has(ac, x) || b.cells.all { bc -> !s.has(bc, x) || t.sees(ac, bc) }
                    }
                    if (!restrictedToPeers) continue
                    var others = common and bit(x).inv()
                    while (others != 0) {
                        val z = firstValue(others)
                        others = others and (others - 1)
                        var count = 0
                        for (c in a.cells) if (s.has(c, z)) witnesses[count++] = c
                        for (c in b.cells) if (s.has(c, z)) witnesses[count++] = c
                        // A support cell either lacks z or is itself a witness and cannot see itself
                        val changes = s.commonEliminations(z, witnesses, count)
                        if (changes.isEmpty()) continue
                        // If z were excluded from both ALS, both would become locked and require x.
                        // The RCC prevents both x occurrences being true, so z occurs in at least one ALS.
                        return s.eliminate(
                            Technique.ALS_XZ,
                            changes,
                            (a.cells + b.cells).toList(),
                            listOf(x, z),
                            listOf(a.unit, b.unit),
                            split = a.cells.size
                        )
                    }
                }
            }
        }

        return null
    }
}
