package com.kaajjo.libresudoku.core.generator.rating

/**
 * Bounded, STATIC, ungrouped implication graph. No hypothetical board mutation, no recursive
 * solver, no branch merging. Strong links exist only in a bivalue cell or conjugate house pair.
 * false -> true uses a strong link; true -> false uses a weak link.
 */
internal object ChainTechniques {
    private enum class Mode { X, XY, AIC }

    /**
     * Scratch space owned by one pass. Only entries stamped for this BFS are read
     */
    class Buffers(n: Int) {
        private val literals = 2 * n * n * n
        val stamp = IntArray(literals)
        val parent = IntArray(literals)
        val parentUnit = IntArray(literals)
        val depth = IntArray(literals)
        val queue = IntArray(literals)
        // A cell has 3n - boxHeight - boxWidth - 1 peers, at most 64 for n <= 25
        val weakPeers = LongArray(literals / 2)
    }

    /**
     * Searches a bounded static implication graph for a chain deduction.
     *
     * @param s Current candidate state and evaluation control; the returned move is not applied.
     * @param technique Chain family to search: X_CHAIN, XY_CHAIN or AIC.
     */
    fun find(s: LogicalState, technique: Technique): LogicalStep? {
        val mode = when (technique) {
            Technique.X_CHAIN -> Mode.X
            Technique.XY_CHAIN -> Mode.XY
            else -> Mode.AIC
        }
        val t = s.topology
        val n = s.n
        val buffers = s.chainBuffers()
        val weakPeers = buffers.weakPeers
        weakPeers.fill(0L)

        val stamp = buffers.stamp
        stamp.fill(0)
        val parent = buffers.parent
        val parentUnit = buffers.parentUnit
        val depth = buffers.depth
        val queue = buffers.queue
        var iteration = 0

        fun cand(id: Int) = Candidate(id / n, id % n + 1)

        fun path(end: Int): List<InferenceLink> {
            val links = ArrayList<InferenceLink>()
            var c = end
            while (parent[c] != -1) {
                val p = parent[c]
                val from = cand(p / 2)
                val to = cand(c / 2)
                val strong = p and 1 == 0
                links += InferenceLink(
                    from,
                    to,
                    if (strong) LinkKind.STRONG else LinkKind.WEAK,
                    if (strong || from.cell == to.cell) parentUnit[c] else t.sharedUnit(from.cell, to.cell)
                )
                c = p
            }
            links.reverse()
            return links
        }

        for (cell in s.board.indices) {
            if (mode == Mode.XY && population(s.masks[cell]) != 2) continue
            var digits = s.masks[cell]
            while (digits != 0) {
                val digit = firstValue(digits)
                digits = digits and (digits - 1)
                for (truth in 0..if (mode == Mode.AIC) 1 else 0) {
                    s.control.check()
                    iteration++
                    val startId = cell * n + digit - 1
                    val root = startId * 2 + truth
                    var head = 0
                    var tail = 1
                    queue[0] = root
                    stamp[root] = iteration
                    parent[root] = -1
                    depth[root] = 0

                    fun enqueue(from: Int, next: Int, unit: Int) {
                        s.control.tick()
                        if (stamp[next] == iteration) return
                        stamp[next] = iteration
                        parent[next] = from
                        parentUnit[next] = unit
                        depth[next] = depth[from] + 1
                        queue[tail++] = next
                    }

                    while (head < tail) {
                        val lit = queue[head++]
                        val id = lit / 2
                        val c = id / n
                        val v = id % n + 1
                        val isTrue = lit and 1 != 0
                        val length = depth[lit]
                        if (length >= 3) {
                            // Discontinuous AIC: premise implies its negation.
                            if (mode == Mode.AIC && lit == (root xor 1)) {
                                val links = path(lit)
                                val support = links.flatMap { listOf(it.from.cell, it.to.cell) }.distinct()
                                if (truth == 1) {
                                    return s.eliminate(
                                        technique,
                                        listOf(Candidate(cell, digit)),
                                        support,
                                        links.flatMap { listOf(it.from.value, it.to.value) }.distinct(),
                                        links = links
                                    )
                                }
                                val place = s.place(technique, cell, digit)
                                return LogicalStep(
                                    technique,
                                    n,
                                    place.placements,
                                    place.eliminations,
                                    support,
                                    links.flatMap { listOf(it.from.value, it.to.value) }.distinct(),
                                    links = links
                                )
                            }
                            // If A is false then B is true: A or B. Same-digit endpoints eliminate
                            // that digit from all cells seeing both. This is Type-1 endpoint logic.
                            if (truth == 0 && isTrue && v == digit && c != cell) {
                                val changes = s.commonEliminations(digit, cell, c)
                                if (changes.isNotEmpty()) {
                                    val links = path(lit)
                                    return s.eliminate(
                                        technique,
                                        changes,
                                        links.flatMap { listOf(it.from.cell, it.to.cell) }.distinct(),
                                        links.flatMap { listOf(it.from.value, it.to.value) }.distinct(),
                                        links = links
                                    )
                                }
                            }
                        }

                        if (length >= s.control.limits.maxChainLinks) continue
                        if (!isTrue) {
                            // Strong link inside a bivalue cell.
                            if (mode != Mode.X && population(s.masks[c]) == 2) {
                                val other = firstValue(s.masks[c] and bit(v).inv())
                                enqueue(lit, (c * n + other - 1) * 2 + 1, -1)
                            }
                            // Strong link in a house containing exactly two positions for v.
                            if (mode != Mode.XY) {
                                for (u in t.cellUnits[c]) {
                                    val pMask = s.positionMask(u, v)
                                    if (population(pMask) != 2) continue
                                    val first = t.firstCell(u, pMask)
                                    val other = if (first == c) t.lastCell(u, pMask) else first
                                    enqueue(lit, (other * n + v - 1) * 2 + 1, u)
                                }
                            }
                        } else {
                            if (mode == Mode.AIC) {
                                var others = s.masks[c] and bit(v).inv()
                                while (others != 0) {
                                    val other = firstValue(others)
                                    enqueue(lit, (c * n + other - 1) * 2, -1)
                                    others = others and (others - 1)
                                }
                            }
                            // Search roots share a static graph. Cache each literal's weak links
                            // in peer order so that equal-length paths retain the same witness
                            val peers = t.peers[c]
                            var neighbors = weakPeers[id]
                            if (neighbors == 0L) {
                                for (i in peers.indices) {
                                    val mask = s.masks[peers[i]]
                                    if (mask and bit(v) != 0 && (mode != Mode.XY || population(mask) == 2)) {
                                        neighbors = neighbors or (1L shl i)
                                    }
                                }
                                weakPeers[id] = neighbors
                            }
                            while (neighbors != 0L) {
                                val p = peers[java.lang.Long.numberOfTrailingZeros(neighbors)]
                                neighbors = neighbors and (neighbors - 1)
                                enqueue(lit, (p * n + v - 1) * 2, -1)
                            }
                        }
                    }
                }
            }
        }
        return null
    }
}
