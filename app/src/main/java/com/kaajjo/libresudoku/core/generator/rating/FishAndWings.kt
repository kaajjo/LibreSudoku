package com.kaajjo.libresudoku.core.generator.rating

/** Classical row/column fish only; no mutant, Franken, endofin or grouped variants. */
internal object FishTechniques {
    /**
     * Finds a classical row/column fish elimination.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     * @param k Fish size: two for X-Wing, three for Swordfish, four for Jellyfish.
     */
    fun basic(s: LogicalState, k: Int): LogicalStep? {
        val n = s.n
        val scratch = s.scratch()
        val pos = scratch.masks
        val bases = scratch.pool
        for (orientation in 0..1) {
            for (digit in 1..n) {
                s.control.check()
                var count = 0
                for (base in 0 until n) {
                    pos[base] = s.positionMask(orientation * n + base, digit)
                    if (population(pos[base]) in 2..k) bases[count++] = base
                }
                combinations(count, k, s.control, scratch.combinations[k]) { combo ->
                    var covers = 0
                    var baseMask = 0
                    for (i in combo) {
                        covers = covers or pos[bases[i]]
                        baseMask = baseMask or (1 shl bases[i])
                    }
                    if (population(covers) != k) return@combinations false
                    var changes: ArrayList<Candidate>? = null
                    for (b in 0 until n) {
                        if (baseMask and (1 shl b) != 0) continue
                        var targets = pos[b] and covers
                        while (targets != 0) {
                            if (changes == null) changes = ArrayList()
                            val cell = s.topology.firstCell(orientation * n + b, targets)
                            changes.add(Candidate(cell, digit))
                            targets = targets and (targets - 1)
                        }
                    }
                    if (changes == null) return@combinations false
                    val support = ArrayList<Int>()
                    for (i in combo) {
                        for (c in 0 until n) {
                            if (pos[bases[i]] and (1 shl c) != 0) {
                                support += if (orientation == 0) bases[i] * n + c else c * n + bases[i]
                            }
                        }
                    }
                    val units = combo.map { orientation * n + bases[it] } +
                        (0 until n).filter { covers and (1 shl it) != 0 }.map { (1 - orientation) * n + it }
                    return s.eliminate(
                        when (k) {
                            2 -> Technique.X_WING
                            3 -> Technique.SWORDFISH
                            else -> Technique.JELLYFISH
                        },
                        changes,
                        support,
                        listOf(digit),
                        units
                    )
                }
            }
        }
        return null
    }

    /**
     * Genuine 2x2 core + nonempty fins all in ONE box. Sashimi deliberately excluded.
     *
     * @param s Current candidate state and evaluation control; detection does not apply the returned move.
     */
    fun finnedXWing(s: LogicalState): LogicalStep? {
        val n = s.n
        val t = s.topology
        for (orientation in 0..1) {
            val rows = orientation == 0
            val baseSpan = if (rows) t.geometry.boxHeight else t.geometry.boxWidth
            val coverSpan = if (rows) t.geometry.boxWidth else t.geometry.boxHeight
            val pos = s.scratch().masks

            fun cell(b: Int, c: Int) = if (rows) b * n + c else c * n + b

            for (digit in 1..n) {
                for (b in 0 until n) {
                    pos[b] = s.positionMask(orientation * n + b, digit)
                }
                for (b1 in 0 until n) {
                    for (b2 in b1 + 1 until n) {
                        val common = pos[b1] and pos[b2]
                        val count = population(common)
                        if (count < 2) continue
                        val all = pos[b1] or pos[b2]
                        // The target shares a box with every fin and lies on one of two covers
                        // Thus at most one occupied cover coordinate lies outside that box
                        val bothHaveFins = population(pos[b1]) > 2 && population(pos[b2]) > 2
                        if (population(all) !in 3..(coverSpan + 1) ||
                            (bothHaveFins && b1 / baseSpan != b2 / baseSpan)
                        ) {
                            // Charge skipped pairs too, preserving budgets and checkpoint boundaries
                            s.control.tick(count * (count - 1) / 2)
                            continue
                        }

                        // Iterate cover pairs in the same lexicographic order as combinations()
                        var first = common
                        while (first != 0) {
                            val c1 = Integer.numberOfTrailingZeros(first)
                            first = first and (first - 1)
                            var second = first
                            while (second != 0) {
                                s.control.tick()
                                val c2 = Integer.numberOfTrailingZeros(second)
                                second = second and (second - 1)
                                val covers = (1 shl c1) or (1 shl c2)
                                val fins = all and covers.inv()
                                val start = Integer.numberOfTrailingZeros(fins) / coverSpan * coverSpan
                                val boxMask = ((1 shl coverSpan) - 1) shl start
                                if ((fins and boxMask.inv()) != 0 || (covers and boxMask) == 0) continue

                                // A target outside both bases cannot share a line with a fin:
                                // only their common box can make the elimination valid
                                val base = if ((pos[b1] and fins) != 0) b1 else b2
                                val baseStart = base / baseSpan * baseSpan
                                val changes = ArrayList<Candidate>()
                                for (b in baseStart until baseStart + baseSpan) {
                                    if (b == b1 || b == b2) continue
                                    var targets = pos[b] and covers and boxMask
                                    while (targets != 0) {
                                        val c = Integer.numberOfTrailingZeros(targets)
                                        changes += Candidate(cell(b, c), digit)
                                        targets = targets and (targets - 1)
                                    }
                                }
                                if (changes.isEmpty()) continue
                                val support = ArrayList<Int>()
                                for (b in intArrayOf(b1, b2)) {
                                    for (c in 0 until n) {
                                        if ((pos[b] and (1 shl c)) != 0) support += cell(b, c)
                                    }
                                }
                                val box = t.box[changes.first().cell]
                                return s.eliminate(
                                    Technique.FINNED_X_WING,
                                    changes,
                                    support,
                                    listOf(digit),
                                    listOf(
                                        orientation * n + b1,
                                        orientation * n + b2,
                                        (1 - orientation) * n + c1,
                                        (1 - orientation) * n + c2,
                                        2 * n + box
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
        return null
    }
}

internal object WingTechniques {
    /**
     * Finds a wing elimination with a bivalue or trivalue pivot.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     * @param xyz Use a trivalue XYZ-Wing pivot when true; use a bivalue XY-Wing pivot otherwise.
     */
    fun xyOrXyz(s: LogicalState, xyz: Boolean): LogicalStep? {
        val t = s.topology
        val wings = s.scratch().cells
        for (pivot in s.board.indices) {
            s.control.check()
            if (population(s.masks[pivot]) != if (xyz) 3 else 2) continue
            var count = 0
            for (c in t.peers[pivot]) {
                if (population(s.masks[c]) == 2) wings[count++] = c
            }
            for (i in 0 until count) {
                for (j in i + 1 until count) {
                    s.control.tick()
                    val a = wings[i]
                    val b = wings[j]
                    val pm = s.masks[pivot]
                    val am = s.masks[a]
                    val bm = s.masks[b]
                    val common = am and bm
                    if (population(common) != 1 || population(am or bm or pm) != 3) continue
                    if (xyz) {
                        if ((am or bm) != pm) continue
                    } else {
                        if (pm and common != 0 || population(pm and am) != 1 || population(pm and bm) != 1) continue
                    }
                    val digit = firstValue(common)
                    val changes = if (xyz) {
                        s.commonEliminations(digit, intArrayOf(pivot, a, b))
                    } else {
                        s.commonEliminations(digit, a, b, pivot)
                    }
                    if (changes.isEmpty()) continue
                    return s.eliminate(
                        if (xyz) Technique.XYZ_WING else Technique.XY_WING,
                        changes,
                        listOf(pivot, a, b),
                        values(pm or common)
                    )
                }
            }
        }
        return null
    }

    /**
     * Finds a W-Wing connected by a conjugate pair.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     */
    fun wWing(s: LogicalState): LogicalStep? {
        val t = s.topology
        val bivalue = s.scratch().cells
        var count = 0
        for (c in s.board.indices) {
            if (population(s.masks[c]) == 2) bivalue[count++] = c
        }
        for (i in 0 until count) {
            for (j in i + 1 until count) {
                s.control.check()
                val a = bivalue[i]
                val b = bivalue[j]
                if (s.masks[a] != s.masks[b] || t.sees(a, b)) continue
                var digits = s.masks[a]
                while (digits != 0) {
                    val x = firstValue(digits)
                    digits = digits and (digits - 1)
                    val z = firstValue(s.masks[a] and bit(x).inv())
                    for (u in t.units.indices) {
                        s.control.tick()
                        val pair = s.positionMask(u, x)
                        if (population(pair) != 2) continue
                        val left = t.firstCell(u, pair)
                        val right = t.lastCell(u, pair)
                        if (left == a || right == a || left == b || right == b) continue
                        for (o in 0..1) {
                            val p = if (o == 0) left else right
                            val q = if (o == 0) right else left
                            if (!t.sees(a, p) || !t.sees(b, q)) continue
                            val changes = s.commonEliminations(z, a, b, p, q)
                            if (changes.isEmpty()) continue
                            return s.eliminate(
                                Technique.W_WING,
                                changes,
                                listOf(a, p, q, b),
                                listOf(x, z),
                                listOf(u),
                                listOf(InferenceLink(Candidate(p, x), Candidate(q, x), LinkKind.STRONG, u))
                            )
                        }
                    }
                }
            }
        }
        return null
    }
}
