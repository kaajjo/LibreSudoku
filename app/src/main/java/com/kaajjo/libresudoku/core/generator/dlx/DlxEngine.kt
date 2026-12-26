package com.kaajjo.libresudoku.core.generator.dlx

import com.kaajjo.libresudoku.core.generator.rating.SudokuGeometry
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Algorithm X with one candidate mask per constraint. Each column has at most 25 rows,
 * so an Int replaces the vertical linked list. The four nodes of a row are contiguous
 *
 * Engines share the layout for a geometry. Each engine runs one search at a time
 *
 * @param geometry Grid and box dimensions
 * @param random Source of row priorities, or null to reuse the deterministic solve order
 * @param buildCheckpoint Cancellation and deadline check during construction
 */
internal class DlxEngine private constructor(
    geometry: SudokuGeometry,
    random: Random?,
    buildCheckpoint: () -> Unit
) {
    constructor(
        boardSize: Int,
        gridSizeRow: Int,
        gridSizeCol: Int,
        random: Random = Random.Default,
        buildCheckpoint: () -> Unit = {}
    ) : this(SudokuGeometry(boardSize, gridSizeRow, gridSizeCol), random, buildCheckpoint)

    private val boardSize = geometry.size
    private val cells = geometry.cellCount
    private val fullMask = (1 shl boardSize) - 1
    private val remaining = IntArray(4 * cells) { fullMask }
    private val order: IntArray

    /**
     * Read-only after construction. Row id = cell * size + zero-based value.
     * Each node maps to a column and one bit in it, and nodes[column * size + bitIndex]
     * gives the inverse. The bits in a cell column are in ascending value order
     *
     * @param geometry Grid and box dimensions
     * @param checkpoint Cancellation and deadline check while indexing rows
     */
    internal class Layout(geometry: SudokuGeometry, checkpoint: () -> Unit) {
        private val n = geometry.size
        private val cells = geometry.cellCount
        val columns = IntArray(cells * n * 4)
        val bits = IntArray(columns.size)
        val nodes = IntArray(columns.size)
        val solveOrder by lazy { shuffledOrder(n * cells, Random(0)) }

        init {
            val position = IntArray(4 * cells)
            for (cell in 0 until cells) {
                val row = cell / n
                val col = cell % n
                val box = row / geometry.boxHeight * (n / geometry.boxWidth) + col / geometry.boxWidth
                for (value in 0 until n) {
                    val rowId = cell * n + value
                    if (rowId and 127 == 0) checkpoint()
                    val first = rowId * 4
                    columns[first] = cell
                    columns[first + 1] = cells + row * n + value
                    columns[first + 2] = 2 * cells + col * n + value
                    columns[first + 3] = 3 * cells + box * n + value

                    for (node in first..first + 3) {
                        val column = columns[node]
                        val index = position[column]++
                        nodes[column * n + index] = node
                        bits[node] = 1 shl index
                    }
                }
            }
        }
    }

    companion object {
        const val DEFAULT_NODE_LIMIT = 2_000_000L
        private const val COVERED = -1
        private val layouts = ConcurrentHashMap<SudokuGeometry, Layout>()

        /**
         * Reuses the row order produced by Random(0)
         *
         * @param boardSize Number of cells per side
         * @param gridSizeRow Box height in cells
         * @param gridSizeCol Box width in cells
         * @param buildCheckpoint Cancellation and deadline check during construction
         * @return A new engine with deterministic search order
         */
        fun forSolving(
            boardSize: Int,
            gridSizeRow: Int,
            gridSizeCol: Int,
            buildCheckpoint: () -> Unit = {}
        ): DlxEngine = DlxEngine(SudokuGeometry(boardSize, gridSizeRow, gridSizeCol), null, buildCheckpoint)

        private fun shuffledOrder(
            choices: Int,
            random: Random,
            checkpoint: (() -> Unit)? = null
        ): IntArray {
            val shuffled = IntArray(choices) { it }
            shuffled.shuffle(random)
            val order = IntArray(choices)
            for (i in shuffled.indices) {
                if (i and 127 == 0) checkpoint?.invoke()
                order[shuffled[i]] = i
            }
            return order
        }
    }

    internal val layout: Layout

    init {
        buildCheckpoint()
        val cached = layouts[geometry]
        val shuffled = random?.let {
            // On a cache miss the layout construction checks cancellation for each batch
            shuffledOrder(cells * boardSize, it, if (cached == null) null else buildCheckpoint)
        }
        layout = cached ?: Layout(geometry, buildCheckpoint).let { layouts.putIfAbsent(geometry, it) ?: it }
        order = shuffled ?: layout.solveOrder
        buildCheckpoint()
    }

    private val columns = layout.columns
    private val bits = layout.bits
    private val nodes = layout.nodes

    private val currentSolution = IntArray(cells)
    private val solvedBoardBuffer = IntArray(cells)

    /** Snapshot of the first solution, or zeros if missing, aborted or counting only */
    val solvedBoard: IntArray get() = solvedBoardBuffer.clone()

    var solutionCount = 0
        private set
    var searchNodes = 0L
        private set

    private var checkpointAction: () -> Unit = {}
    private var searchNodeLimit = Long.MAX_VALUE
    private var captureSolution = true
    private var busy = false

    /**
     * Counts up to [maxSolutions] completions and optionally saves the first in [solvedBoard].
     * Aborting a search leaves the engine reusable
     *
     * @param initialBoard Row-major givens with zero for empty cells
     * @param maxSolutions Stop counting after this many solutions
     * @param checkpoint Cancellation and deadline check
     * @param maxSearchNodes Maximum nodes to visit before aborting
     * @param saveFirstSolution Whether to store the first completion in [solvedBoard]
     * @return Number of solutions found, capped at [maxSolutions]
     * @throws IllegalArgumentException For conflicting or malformed givens or nonpositive limits
     * @throws DlxSearchBudgetExceeded If the node budget runs out
     */
    fun solve(
        initialBoard: IntArray,
        maxSolutions: Int = 2,
        checkpoint: () -> Unit = {},
        maxSearchNodes: Long = DEFAULT_NODE_LIMIT,
        saveFirstSolution: Boolean = true
    ): Int {
        resetForRequest()
        return execute(initialBoard, maxSolutions, -1, checkpoint, maxSearchNodes, saveFirstSolution)
    }

    /**
     * Any alternative to the original unique solution must change the removed clue
     *
     * @param board Previously unique puzzle with the clue at [removedCell] cleared
     * @param removedCell Row-major index of the cleared cell
     * @param removedValue Original digit at [removedCell]
     * @param checkpoint Cancellation and deadline check
     * @param maxSearchNodes Maximum nodes to visit before aborting
     * @return True if a completion uses a different digit at [removedCell]
     * @throws DlxSearchBudgetExceeded If the node budget runs out
     */
    fun hasAlternativeAfterRemoval(
        board: IntArray,
        removedCell: Int,
        removedValue: Int,
        checkpoint: () -> Unit = {},
        maxSearchNodes: Long = DEFAULT_NODE_LIMIT
    ): Boolean {
        resetForRequest()
        require(board.size == cells)
        require(removedCell in board.indices && board[removedCell] == 0)
        require(removedValue in 1..boardSize)
        val rowId = removedCell * boardSize + removedValue - 1
        return execute(board, 1, rowId, checkpoint, maxSearchNodes, false) != 0
    }

    private fun resetForRequest() {
        check(!busy) { "DLX is not concurrent or reentrant; own one instance per request" }
        solutionCount = 0
        searchNodes = 0L
        solvedBoardBuffer.fill(0)
    }

    private fun execute(
        initialBoard: IntArray,
        maxSolutions: Int,
        excludedRowId: Int,
        checkpoint: () -> Unit,
        maxSearchNodes: Long,
        saveFirstSolution: Boolean
    ): Int {
        require(maxSolutions >= 1)
        require(maxSearchNodes > 0L)
        require(initialBoard.size == cells)
        busy = true
        checkpointAction = checkpoint
        searchNodeLimit = maxSearchNodes
        captureSolution = saveFirstSolution
        var depth = 0
        try {
            checkpointAction()
            if (excludedRowId >= 0) {
                val first = excludedRowId * 4
                for (node in first..first + 3) {
                    val col = columns[node]
                    remaining[col] = remaining[col] xor bits[node]
                }
            }
            for (cell in initialBoard.indices) {
                checkpointAction()
                val value = initialBoard[cell]
                if (value == 0) continue
                require(value in 1..boardSize) { "Value $value at cell $cell outside 1..$boardSize" }
                val rowId = cell * boardSize + value - 1
                val first = rowId * 4
                require(remaining[cell] and bits[first] != 0) { "Conflicting clue $value at cell $cell" }
                cover(cell)
                cover(columns[first + 1])
                cover(columns[first + 2])
                cover(columns[first + 3])
                currentSolution[depth++] = rowId
            }
            search(depth, maxSolutions)
            checkpointAction()
            return solutionCount
        } catch (failure: Throwable) {
            solutionCount = 0
            solvedBoardBuffer.fill(0)
            throw failure
        } finally {
            remaining.fill(fullMask)
            checkpointAction = {}
            busy = false
        }
    }

    /**
     * @param depth Number of selected rows, including givens
     * @param maxSolutions Solution count at which to stop
     * @return True when the count limit has been reached and backtracking can stop
     */
    private fun search(depth: Int, maxSolutions: Int): Boolean {
        if (searchNodes >= searchNodeLimit) throw DlxSearchBudgetExceeded(searchNodes)
        searchNodes++
        if (searchNodes and 127L == 1L) checkpointAction()

        if (depth == cells) {
            solutionCount++
            if (solutionCount == 1 && captureSolution) saveSolution()
            return solutionCount >= maxSolutions
        }

        // Preserve the DLX tie break, including stopping at the first forced or empty column.
        // COVERED has all 32 bits set and can never win
        var minSize = Int.SIZE_BITS
        var col = -1
        for (c in remaining.indices) {
            val size = remaining[c].countOneBits()
            if (size < minSize) {
                minSize = size
                col = c
                if (size <= 1) break
            }
        }
        if (minSize == 0) return false

        val mask = cover(col)
        var choices = mask
        while (choices != 0) {
            val node = firstNode(col * boardSize, choices)
            currentSolution[depth] = node ushr 2
            val a = columns[node xor 1]
            val b = columns[node xor 2]
            val c = columns[node xor 3]
            val ma = cover(a)
            val mb = cover(b)
            val mc = cover(c)
            if (search(depth + 1, maxSolutions)) return true
            uncover(c, mc)
            uncover(b, mb)
            uncover(a, ma)
            choices = choices xor bits[node]
        }
        uncover(col, mask)
        return false
    }

    // Visit eligible rows in the same order as inserting the original shuffled permutation
    private fun firstNode(base: Int, mask: Int): Int {
        var node = nodes[base + mask.countTrailingZeroBits()]
        var rest = mask and (mask - 1)
        while (rest != 0) {
            val next = nodes[base + rest.countTrailingZeroBits()]
            if (order[next ushr 2] < order[node ushr 2]) node = next
            rest = rest and (rest - 1)
        }
        return node
    }

    private fun cover(col: Int): Int {
        val mask = remaining[col]
        remaining[col] = COVERED
        toggleOthers(col, mask)
        return mask
    }

    private fun uncover(col: Int, mask: Int) {
        toggleOthers(col, mask)
        remaining[col] = mask
    }

    // Each live row is present in all four columns. XOR removes its other three bits
    // and restores them on backtracking. The low two bits select a node within the row
    private fun toggleOthers(col: Int, mask: Int) {
        val base = col * boardSize
        var rows = mask
        while (rows != 0) {
            val node = nodes[base + rows.countTrailingZeroBits()]
            val a = node xor 1
            val b = node xor 2
            val c = node xor 3
            val ca = columns[a]
            val cb = columns[b]
            val cc = columns[c]
            remaining[ca] = remaining[ca] xor bits[a]
            remaining[cb] = remaining[cb] xor bits[b]
            remaining[cc] = remaining[cc] xor bits[c]
            rows = rows and (rows - 1)
        }
    }

    private fun saveSolution() {
        for (rowId in currentSolution) {
            solvedBoardBuffer[rowId / boardSize] = rowId % boardSize + 1
        }
    }
}

/**
 * Thrown when the search exhausts its node budget
 *
 * @param nodes Number of nodes visited before the search stopped
 */
class DlxSearchBudgetExceeded(val nodes: Long) : RuntimeException("DLX search node budget exhausted at $nodes")
