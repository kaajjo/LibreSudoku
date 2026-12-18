package com.kaajjo.libresudoku.core.generator.rating

internal object BasicTechniques {

    /**
     * Finds a Full House or single-candidate placement.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     * @param hidden Whether hidden singles are allowed after Full House and naked singles.
     * @param focus When present, only return a deduction for this cell
     */
    fun singles(
        s: LogicalState,
        hidden: Boolean,
        fullHouse: Boolean = true,
        naked: Boolean = true,
        focus: Int? = null
    ): LogicalStep? =
        findSingle(s, hidden, fullHouse, naked, focus) { technique, cell, value, unit ->
            s.place(technique, cell, value, if (unit < 0) emptyList() else listOf(unit))
        }

    /**
     * Same selection order as singles(), without materializing unused evidence
     */
    fun applySingle(s: LogicalState, hidden: Boolean): Technique? =
        findSingle(s, hidden) { technique, cell, value, _ ->
            s.applySingle(cell, value)
            technique
        }

    private inline fun <T> findSingle(
        s: LogicalState,
        hidden: Boolean,
        fullHouse: Boolean = true,
        naked: Boolean = true,
        focus: Int? = null,
        found: (technique: Technique, cell: Int, value: Int, unit: Int) -> T
    ): T? {
        // Classify a last empty cell in a unit before generic singles. This matches the
        // scoring convention of Full House and keeps the witness replayable.
        s.indexCandidates()
        if (fullHouse) {
            for (u in s.emptyPositions.indices) {
                val positions = s.emptyPositions[u]
                if (population(positions) != 1) continue
                val cell = s.topology.firstCell(u, positions)
                if (focus != null && cell != focus) continue
                if (population(s.masks[cell]) != 1) continue
                s.control.tick(u + 1)
                return found(Technique.FULL_HOUSE, cell, firstValue(s.masks[cell]), u)
            }
            s.control.tick(s.emptyPositions.size)
        }
        if (naked) {
            val cell = when {
                focus == null -> s.firstNakedSingle()
                population(s.masks[focus]) == 1 -> focus
                else -> -1
            }
            if (cell >= 0) return found(Technique.SINGLE, cell, firstValue(s.masks[cell]), -1)
        }
        if (!hidden) return null
        val n = s.n
        for (i in s.topology.boxesFirst.indices) {
            val u = s.topology.boxesFirst[i]
            if (focus != null && u !in s.topology.cellUnits[focus]) continue
            val unique = if (focus == null) s.hiddenSingles[u] else s.hiddenSingles[u] and s.masks[focus]
            if (unique == 0) continue
            s.control.tick(i + 1)
            val v = firstValue(unique)
            val cell = s.topology.firstCell(u, s.positionMask(u, v))
            val tech = when {
                u < n -> Technique.HIDDEN_SINGLE_ROW
                u < 2 * n -> Technique.HIDDEN_SINGLE_COLUMN
                else -> Technique.HIDDEN_SINGLE_SECTION
            }
            return found(tech, cell, v, u)
        }
        s.control.tick(s.topology.boxesFirst.size)
        return null
    }

    /**
     * Finds a naked or hidden subset elimination in one unit.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     * @param k Subset size: two for pairs, three for triples, four for quads.
     * @param hidden Search symbol-to-cell subsets when true, cell-to-symbol subsets otherwise.
     */
    fun subset(s: LogicalState, k: Int, hidden: Boolean): LogicalStep? {
        val n = s.n
        // A naked subset maps positions to symbols, a hidden subset maps symbols to
        // positions. Keep both in unit order and reuse storage across units
        val minSize = if (hidden) 1 else 2
        val scratch = s.scratch()
        val pool = scratch.pool
        val masks = scratch.masks
        for (u in s.topology.units.indices) {
            s.control.check()
            val unit = s.topology.units[u]
            var count = 0
            for (p in unit.indices) {
                val mask = if (hidden) s.positionMask(u, p + 1) else s.masks[unit[p]]
                val size = population(mask)
                if (size !in minSize..k) continue
                pool[count] = 1 shl p
                masks[count] = mask
                count++
            }
            combinations(count, k, s.control, scratch.combinations[k]) { combo ->
                var union = 0
                var selected = 0
                for (i in combo) {
                    union = union or masks[i]
                    selected = selected or pool[i]
                }
                if (population(union) != k) return@combinations false
                val cells = if (hidden) union else selected
                val symbols = if (hidden) selected else union
                val affected = if (hidden) cells else cells.inv()
                val removals = if (hidden) symbols.inv() else symbols
                var changes: ArrayList<Candidate>? = null
                for (p in unit.indices) {
                    if (affected and (1 shl p) == 0) continue
                    val c = unit[p]
                    var remove = s.masks[c] and removals
                    while (remove != 0) {
                        if (changes == null) changes = ArrayList()
                        changes.add(Candidate(c, firstValue(remove)))
                        remove = remove and (remove - 1)
                    }
                }
                if (changes == null) return@combinations false
                val chosenCells = unit.indices.filter { cells and (1 shl it) != 0 }.map { unit[it] }
                val tech = when (k) {
                    2 -> if (hidden) {
                        when {
                            u < n -> Technique.HIDDEN_PAIR_ROW
                            u < 2 * n -> Technique.HIDDEN_PAIR_COLUMN
                            else -> Technique.HIDDEN_PAIR_SECTION
                        }
                    } else {
                        when {
                            u < n -> Technique.NAKED_PAIR_ROW
                            u < 2 * n -> Technique.NAKED_PAIR_COLUMN
                            else -> Technique.NAKED_PAIR_SECTION
                        }
                    }

                    3 -> if (hidden) Technique.HIDDEN_TRIPLE else Technique.NAKED_TRIPLE
                    else -> if (hidden) Technique.HIDDEN_QUAD else Technique.NAKED_QUAD
                }
                return s.eliminate(tech, changes, chosenCells, values(symbols), listOf(u))
            }
        }
        return null
    }

    /**
     * Finds a pointing or claiming elimination across intersecting units.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     */
    fun locked(s: LogicalState): LogicalStep? {
        val t = s.topology
        val n = s.n
        // A digit confined to U intersect V cannot occur in V outside U.
        for (u in t.boxesFirst) {
            s.control.check()
            for (digit in 1..n) {
                val mask = s.positionMask(u, digit)
                if (population(mask) < 2) continue
                val first = t.firstCell(u, mask)
                for (v in t.cellUnits[first]) {
                    if (v == u || (u < 2 * n && v < 2 * n)) continue
                    if (mask and t.overlap[u][v] != mask) continue
                    val targets = s.positionMask(v, digit) and t.overlap[v][u].inv()
                    if (targets == 0) continue
                    val changes = t.units[v].indices.filter { targets and (1 shl it) != 0 }
                        .map { Candidate(t.units[v][it], digit) }
                    val cells = s.positions(u, digit)
                    val technique = when {
                        u >= 2 * n && v < n -> Technique.POINTING_PAIR_TRIPLE_ROW
                        u >= 2 * n -> Technique.POINTING_PAIR_TRIPLE_COLUMN
                        u < n -> Technique.ROW_BOX
                        else -> Technique.COLUMN_BOX
                    }
                    return s.eliminate(technique, changes, cells.toList(), listOf(digit), listOf(u, v))
                }
            }
        }
        return null
    }
}
