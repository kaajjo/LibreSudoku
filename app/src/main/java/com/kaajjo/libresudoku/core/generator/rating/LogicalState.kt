package com.kaajjo.libresudoku.core.generator.rating

/**
 * Exclusively owned by one logical pass. Test injection never enters the public rating API.
 *
 * @param topology Immutable geometry, unit membership and peer relationships.
 * @param control Operation budget and cooperative cancellation checks shared by this evaluation.
 */
internal class LogicalState(val topology: Topology, val control: EvaluationControl) {
    val n = topology.n
    val board = IntArray(topology.cells)
    val masks = IntArray(topology.cells)

    // Transpose the cell masks once, then update only the three units containing each removal
    private val placed = IntArray(3 * n)
    private val positions = IntArray(3 * n * n)
    val emptyPositions = IntArray(3 * n)
    val hiddenSingles = IntArray(3 * n)
    var remaining = 0
        private set
    private var indexed = false
    private var nextNaked = 0
    private var noCandidates = false
    private var failedUnit = 3 * n
    private var buffers: ChainTechniques.Buffers? = null
    private var scratch: Scratch? = null

    class Scratch(n: Int) {
        val pool = IntArray(n)
        val masks = IntArray(n)
        val cells = IntArray(n * n)
        val combinations = Array(5) { IntArray(it) }
    }

    fun scratch(): Scratch = scratch ?: Scratch(n).also { scratch = it }

    fun chainBuffers(): ChainTechniques.Buffers = buffers ?: ChainTechniques.Buffers(n).also { buffers = it }

    /**
     * Initializes board values and legal candidates from givens.
     *
     * @param input Row-major givens, with zero for empty cells and 1..N for values. Length must match this topology.
     */
    fun initialize(input: IntArray): Boolean {
        if (input.size != board.size || input.any { it !in 0..n }) return false
        input.copyInto(board)
        indexed = false
        nextNaked = 0
        noCandidates = false
        failedUnit = 3 * n
        remaining = board.size
        placed.fill(0)
        for (cell in board.indices) {
            if (board[cell] == 0) continue
            remaining--
            val digit = bit(board[cell])
            for (unit in topology.cellUnits[cell]) {
                if (placed[unit] and digit != 0) return false
                placed[unit] = placed[unit] or digit
            }
        }
        for (cell in board.indices) {
            val u = topology.cellUnits[cell]
            val used = placed[u[0]] or placed[u[1]] or placed[u[2]]
            masks[cell] = if (board[cell] == 0) topology.fullMask and used.inv() else 0
        }
        return true
    }

    fun has(c: Int, v: Int): Boolean = masks[c] and bit(v) != 0

    // Fixtures can restrict masks after initialization, before the first deduction
    fun indexCandidates() {
        if (indexed) return
        positions.fill(0)
        for (u in topology.units.indices) {
            val unit = topology.units[u]
            var empty = 0
            var seen = 0
            var repeated = 0
            for (p in unit.indices) {
                val cell = unit[p]
                if (board[cell] != 0) continue
                empty = empty or (1 shl p)
                var mask = masks[cell]
                if (mask == 0) noCandidates = true
                repeated = repeated or (seen and mask)
                seen = seen or mask
                while (mask != 0) {
                    val i = u * n + Integer.numberOfTrailingZeros(mask)
                    positions[i] = positions[i] or (1 shl p)
                    mask = mask and (mask - 1)
                }
            }
            emptyPositions[u] = empty
            hiddenSingles[u] = seen and repeated.inv()
            if ((placed[u] or seen) != topology.fullMask) failedUnit = minOf(failedUnit, u)
        }
        indexed = true
    }

    fun firstNakedSingle(): Int {
        while (nextNaked < masks.size && population(masks[nextNaked]) != 1) nextNaked++
        return if (nextNaked < masks.size) nextNaked else -1
    }

    fun positionMask(unit: Int, value: Int): Int {
        if (!indexed) indexCandidates()
        return positions[unit * n + value - 1]
    }

    fun positions(unit: Int, value: Int): IntArray {
        var positions = positionMask(unit, value)
        return IntArray(population(positions)) {
            val p = Integer.numberOfTrailingZeros(positions)
            positions = positions and (positions - 1)
            topology.units[unit][p]
        }
    }

    fun contradiction(): Boolean {
        if (!indexed) indexCandidates()
        if (noCandidates) return true
        // A missing digit cannot reappear, since all techniques only remove candidates
        control.tick(minOf(3 * n, failedUnit + 1))
        return failedUnit < 3 * n
    }

    private fun clearPosition(unit: Int, position: Int, value: Int) {
        val index = unit * n + value - 1
        val left = positions[index] and (1 shl position).inv()
        positions[index] = left
        if (left == 0) {
            hiddenSingles[unit] = hiddenSingles[unit] and bit(value).inv()
            if (placed[unit] and bit(value) == 0) failedUnit = minOf(failedUnit, unit)
        } else if (population(left) == 1) {
            hiddenSingles[unit] = hiddenSingles[unit] or bit(value)
        }
    }

    private fun removeCandidate(cell: Int, value: Int) {
        val left = masks[cell] and bit(value).inv()
        masks[cell] = left
        if (left == 0 && board[cell] == 0) noCandidates = true
        if (cell < nextNaked && population(left) == 1) nextNaked = cell
        val u = topology.cellUnits[cell]
        clearPosition(u[0], topology.col[cell], value)
        clearPosition(u[1], topology.row[cell], value)
        clearPosition(u[2], topology.boxPosition[cell], value)
    }

    private fun setValue(cell: Int, value: Int) {
        board[cell] = value
        remaining--
        val u = topology.cellUnits[cell]
        for (unit in u) {
            placed[unit] = placed[unit] or bit(value)
        }
        emptyPositions[u[0]] = emptyPositions[u[0]] and (1 shl topology.col[cell]).inv()
        emptyPositions[u[1]] = emptyPositions[u[1]] and (1 shl topology.row[cell]).inv()
        emptyPositions[u[2]] = emptyPositions[u[2]] and (1 shl topology.boxPosition[cell]).inv()
        while (masks[cell] != 0) removeCandidate(cell, firstValue(masks[cell]))
    }

    /**
     * Apply a trusted single and exactly the peer removals that place() would record
     */
    fun applySingle(cell: Int, value: Int) {
        check(board[cell] == 0 && has(cell, value))
        if (!indexed) indexCandidates()
        setValue(cell, value)
        for (peer in topology.peers[cell]) {
            if (has(peer, value)) removeCandidate(peer, value)
        }
    }

    /**
     * Builds a placement and its direct peer eliminations without applying them.
     *
     * @param technique Technique supporting the placement.
     * @param c Zero-based target cell index.
     * @param v One-based value currently present in the target candidate mask.
     * @param units Unit indices supporting the witness: rows, then columns, then boxes.
     */
    fun place(technique: Technique, c: Int, v: Int, units: List<Int> = emptyList()): LogicalStep {
        check(has(c, v))
        return LogicalStep(
            technique,
            n,
            placements = listOf(Candidate(c, v)),
            eliminations = topology.peers[c].filter { has(it, v) }.map { Candidate(it, v) },
            supportCells = listOf(c),
            symbols = listOf(v),
            units = units
        )
    }

    /**
     * Builds an elimination witness, or returns null for an empty change set.
     *
     * @param technique Technique supporting the eliminations.
     * @param changes Candidates to remove; each must exist in the current state.
     * @param support Ordered witness cell indices.
     * @param symbols One-based symbols participating in the deduction.
     * @param units Witness unit indices: rows, then columns, then boxes.
     * @param links Ordered inference links for a chain witness.
     * @param colors Candidate color assignments for a coloring witness.
     * @param split Number of cells in the first ALS; zero for other techniques.
     */
    fun eliminate(
        technique: Technique,
        changes: Collection<Candidate>,
        support: Collection<Int>,
        symbols: Collection<Int>,
        units: Collection<Int> = emptyList(),
        links: Collection<InferenceLink> = emptyList(),
        colors: Collection<ColoredCandidate> = emptyList(),
        split: Int = 0
    ): LogicalStep? {
        if (changes.isEmpty()) return null
        check(changes.all { has(it.cell, it.value) })
        return LogicalStep(
            technique,
            n,
            eliminations = changes,
            supportCells = support,
            symbols = symbols,
            units = units,
            links = links,
            colors = colors,
            supportSplit = split
        )
    }

    /**
     * Effects are validated before any mutation. No public API accepts an untrusted LogicalStep.
     *
     * @param step Trusted logical move whose effects are validated before the state is mutated.
     */
    fun apply(step: LogicalStep) {
        check(step.placements.isNotEmpty() || step.eliminations.isNotEmpty())
        check(step.placements.all { board[it.cell] == 0 && has(it.cell, it.value) })
        check(step.eliminations.all { has(it.cell, it.value) })
        if (!indexed) indexCandidates()
        for (p in step.placements) {
            setValue(p.cell, p.value)
        }
        for (e in step.eliminations) {
            removeCandidate(e.cell, e.value)
        }
    }

    /**
     * Lists candidate removals in cells that see every witness cell.
     *
     * @param value One-based symbol to remove.
     * @param seenBy Witness cells that every target must see.
     * @param count Number of active witnesses at the start of the buffer
     * @return Candidates for [value] visible to every active witness
     */
    fun commonEliminations(value: Int, seenBy: IntArray, count: Int = seenBy.size): List<Candidate> {
        if (count == 0) return emptyList()
        var out: ArrayList<Candidate>? = null
        target@ for (c in topology.peers[seenBy[0]]) {
            if (!has(c, value)) continue
            for (i in 1 until count) {
                if (!topology.sees(c, seenBy[i])) continue@target
            }
            if (out == null) out = ArrayList()
            out.add(Candidate(c, value))
        }
        return out ?: emptyList()
    }

    // Two chain endpoints already exclude themselves from the intersection of their peers
    fun commonEliminations(value: Int, a: Int, b: Int, exceptA: Int = -1, exceptB: Int = -1): List<Candidate> {
        var out: ArrayList<Candidate>? = null
        for (c in topology.peers[a]) {
            if (has(c, value) && c != exceptA && c != exceptB && topology.sees(c, b)) {
                if (out == null) out = ArrayList()
                out.add(Candidate(c, value))
            }
        }
        return out ?: emptyList()
    }
}
