package com.kaajjo.libresudoku.core.generator.rating

internal object SingleDigitPatterns {
    /**
     * Finds a short single-digit chain pattern.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     * @param kite Search Two-String Kite when true; search Skyscraper otherwise.
     */
    fun shortChain(s: LogicalState, kite: Boolean): LogicalStep? {
        val t = s.topology
        val n = s.n
        for (digit in 1..n) {
            s.control.check()
            for (u in 0 until 2 * n) {
                val first = s.positionMask(u, digit)
                if (population(first) != 2) continue
                val left = t.firstCell(u, first)
                val right = t.lastCell(u, first)
                for (v in u + 1 until 2 * n) {
                    s.control.tick()
                    val sameOrientation = u / n == v / n
                    if (kite == sameOrientation) continue
                    val second = s.positionMask(v, digit)
                    if (population(second) != 2) continue
                    val start = t.firstCell(v, second)
                    val end = t.lastCell(v, second)
                    if (left == start || left == end || right == start || right == end) continue
                    for (i in 0..1) {
                        for (j in 0..1) {
                            val a = if (i == 0) right else left
                            val p = if (i == 0) left else right
                            val q = if (j == 0) start else end
                            val b = if (j == 0) end else start
                            val connected = if (kite) {
                                t.box[p] == t.box[q]
                            } else if (u < n) {
                                t.col[p] == t.col[q]
                            } else {
                                t.row[p] == t.row[q]
                            }
                            if (!connected ||
                                (!kite && (if (u < n) t.col[a] == t.col[b] else t.row[a] == t.row[b]))
                            ) {
                                continue
                            }

                            val changes = s.commonEliminations(digit, a, b, p, q)
                            if (changes.isEmpty()) continue
                            return s.eliminate(
                                if (kite) Technique.TWO_STRING_KITE else Technique.SKYSCRAPER,
                                changes,
                                listOf(a, p, q, b),
                                listOf(digit),
                                listOf(u, v),
                                listOf(
                                    InferenceLink(Candidate(a, digit), Candidate(p, digit), LinkKind.STRONG, u),
                                    InferenceLink(
                                        Candidate(p, digit),
                                        Candidate(q, digit),
                                        LinkKind.WEAK,
                                        t.sharedUnit(p, q)
                                    ),
                                    InferenceLink(Candidate(q, digit), Candidate(b, digit), LinkKind.STRONG, v)
                                )
                            )
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * Standard box row/column ER with >=3 candidates, not the two-candidate turbot form.
     *
     * @param s Current candidate state and evaluation control; detection does not apply the returned move.
     */
    fun emptyRectangle(s: LogicalState): LogicalStep? {
        val t = s.topology
        val n = s.n
        val rows = s.scratch().pool
        val cols = s.scratch().masks
        for (box in 0 until n) {
            val unit = 2 * n + box
            for (digit in 1..n) {
                s.control.check()
                val positions = s.positionMask(unit, digit)
                if (population(positions) < 3) continue
                // Preserve first occurrence order, including columns first seen in a later row
                var rowCount = 0
                var colCount = 0
                var seenCols = 0
                var pending = positions
                while (pending != 0) {
                    val cell = t.firstCell(unit, pending)
                    val row = t.row[cell]
                    val col = t.col[cell]
                    if (rowCount == 0 || rows[rowCount - 1] != row) rows[rowCount++] = row
                    if (seenCols and (1 shl col) == 0) cols[colCount++] = col
                    seenCols = seenCols or (1 shl col)
                    pending = pending and (pending - 1)
                }
                if (rowCount < 2 || colCount < 2) {
                    s.control.tick(rowCount * colCount)
                    continue
                }
                for (i in 0 until rowCount) {
                    val row = rows[i]
                    for (j in 0 until colCount) {
                        val col = cols[j]
                        s.control.tick()
                        val arms = t.overlap[unit][row] or t.overlap[unit][n + col]
                        if (positions and arms != positions) continue
                        for (orientation in 0..1) {
                            for (line in 0 until n) {
                                val u = if (orientation == 0) n + line else line
                                val pair = s.positionMask(u, digit)
                                if (population(pair) != 2) continue
                                val left = t.firstCell(u, pair)
                                val right = t.lastCell(u, pair)
                                if (t.box[left] == box || t.box[right] == box) continue
                                for (o in 0..1) {
                                    val p = if (o == 0) left else right
                                    val q = if (o == 0) right else left
                                    if (orientation == 0 && t.row[p] != row ||
                                        orientation == 1 && t.col[p] != col
                                    ) {
                                        continue
                                    }
                                    val target = if (orientation == 0) t.row[q] * n + col else row * n + t.col[q]
                                    if (!s.has(target, digit) || t.box[target] == box || target == p || target == q) {
                                        continue
                                    }
                                    // If q is true it excludes the target. Otherwise p removes one arm, leaving
                                    // the other arm aligned with the target outside the box
                                    return s.eliminate(
                                        Technique.EMPTY_RECTANGLE,
                                        listOf(Candidate(target, digit)),
                                        s.positions(unit, digit).toList() + listOf(p, q),
                                        listOf(digit),
                                        listOf(2 * n + box, row, n + col, u),
                                        listOf(
                                            InferenceLink(Candidate(p, digit), Candidate(q, digit), LinkKind.STRONG, u)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * Finds eliminations supported by a two-color conjugate component.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     * @param wrapOnly True restricts to color wraps, false to color traps, null permits both.
     */
    fun coloring(s: LogicalState, wrapOnly: Boolean? = null): LogicalStep? {
        val t = s.topology
        // Each cell has at most three conjugate neighbors, one per unit. Visit
        // those units in row/column/box order to preserve the BFS witness
        val left = IntArray(t.units.size)
        val right = IntArray(t.units.size)
        val color = IntArray(t.cells)
        val queue = s.scratch().cells
        val visited = BooleanArray(t.cells)
        val parentUnit = IntArray(t.cells)
        val unitColors = IntArray(t.units.size)

        fun links(digit: Int, size: Int) = (1 until size).map { i ->
            val u = parentUnit[i]
            val cell = queue[i]
            val parent = if (left[u] == cell) right[u] else left[u]
            InferenceLink(Candidate(parent, digit), Candidate(cell, digit), LinkKind.STRONG, u)
        }

        for (digit in 1..s.n) {
            s.control.check()
            left.fill(-1)
            for (u in t.units.indices) {
                val mask = s.positionMask(u, digit)
                if (population(mask) != 2) continue
                left[u] = t.firstCell(u, mask)
                right[u] = t.lastCell(u, mask)
            }
            visited.fill(false)
            for (start in s.board.indices) {
                if (visited[start] || !s.has(start, digit) || t.cellUnits[start].none { left[it] >= 0 }) continue
                color.fill(-1)
                var head = 0
                var tail = 1
                queue[0] = start
                color[start] = 0
                visited[start] = true
                unitColors.fill(0)
                var bipartite = true
                while (head < tail) {
                    s.control.tick()
                    val c = queue[head++]
                    for (u in t.cellUnits[c]) {
                        unitColors[u] = unitColors[u] or (1 shl color[c])
                        if (left[u] < 0) continue
                        val other = if (c == left[u]) right[u] else left[u]
                        if (color[other] == -1) {
                            color[other] = color[c] xor 1
                            visited[other] = true
                            parentUnit[tail] = u
                            queue[tail++] = other
                        } else if (color[other] == color[c]) {
                            bipartite = false
                        }
                    }
                }

                // An odd conjugate cycle means inconsistent candidates. Do not invent a coloring.
                // The exact solver at the boundary diagnoses invalid puzzles; this detector skips it.
                if (!bipartite) continue
                if (wrapOnly != false) {
                    for (i in 0 until tail) {
                        for (j in i + 1 until tail) {
                            val a = queue[i]
                            val b = queue[j]
                            if (color[a] == color[b] && t.sees(a, b)) {
                                val members = queue.copyOf(tail)
                                val changes = members.filter { color[it] == color[a] }.map { Candidate(it, digit) }
                                return s.eliminate(
                                    Technique.COLOR_WRAP,
                                    changes,
                                    members.toList(),
                                    listOf(digit),
                                    listOf(t.sharedUnit(a, b)),
                                    links(digit, tail),
                                    members.map { ColoredCandidate(Candidate(it, digit), color[it]) }
                                )
                            }
                        }
                    }
                }

                if (wrapOnly != true) {
                    var changes: ArrayList<Candidate>? = null
                    for (c in s.board.indices) {
                        if (color[c] == -1 && s.has(c, digit)) {
                            val u = t.cellUnits[c]
                            if ((unitColors[u[0]] or unitColors[u[1]] or unitColors[u[2]]) == 3) {
                                if (changes == null) changes = ArrayList()
                                changes.add(Candidate(c, digit))
                            }
                        }
                    }
                    if (changes == null) continue
                    val members = queue.copyOf(tail)
                    return s.eliminate(
                        Technique.COLOR_TRAP,
                        changes,
                        members.toList(),
                        listOf(digit),
                        links = links(digit, tail),
                        colors = members.map { ColoredCandidate(Candidate(it, digit), color[it]) }
                    )
                }
            }
        }
        return null
    }
}
