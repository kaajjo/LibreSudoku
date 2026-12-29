package com.kaajjo.libresudoku.ui.movehistory.graph

import com.kaajjo.libresudoku.core.history.HistoryTree
import com.kaajjo.libresudoku.core.history.MoveKind
import com.kaajjo.libresudoku.core.history.MoveNode

/**
 * Tree coordinates in lanes and rows, independent of pixel density and camera position
 *
 * @property rows visible points grouped by depth for drawing
 * @property points mapping from every move ID to its visible point
 * @property columns number of leaf lanes
 */
internal class TreeLayout private constructor(
    val rows: List<List<TreePoint>>,
    val points: Map<Int, TreePoint>,
    val columns: Int
) {
    companion object {
        /**
         * Groups linear runs and centres each fork over its children
         *
         * @param tree history to arrange
         * @param detail rules for collapsing moves
         * @return layout with a lookup for every move, including hidden ones
         */
        fun build(tree: HistoryTree, detail: TreeDetail): TreeLayout {
            fun collapsible(node: MoveNode): Boolean {
                if (detail == TreeDetail.ALL || node.parent == null || node.id == tree.currentId ||
                    node.bookmark != null || tree.children[node.id]?.size != 1
                ) return false
                if (detail == TreeDetail.OVERVIEW) return true
                if (node.kind != MoveKind.INPUT) return false
                val before = tree.nodes.getValue(node.parent).position
                return before.indices.all { before.value(it) == node.position.value(it) }
            }

            val representatives = mutableMapOf<Int, Int>()
            val groups = linkedMapOf<Int, TreePoint>()
            for (head in tree.nodes.values) {
                if (head.id in representatives) continue
                var tail = head
                val run = mutableListOf(head.id)
                while (collapsible(tail)) {
                    val child = tree.nodes.getValue(tree.children.getValue(tail.id).single())
                    if (!collapsible(child)) break
                    tail = child
                    run += child.id
                }
                val parent = head.parent?.let(representatives::getValue)
                val row = if (parent == null) 0 else groups.getValue(parent).row + 1
                groups[tail.id] = TreePoint(tail.id, parent, 0f, row, run.size)
                for (id in run) representatives[id] = tail.id
            }

            // Give each leaf a lane in depth-first order, then centre each parent over
            // its children. Iterative passes keep very long sessions off the call stack
            val children = groups.values.groupBy({ it.parent }, { it.id })
            val stack = ArrayDeque<Int>()
            stack.addLast(0)
            var columns = 0
            while (stack.isNotEmpty()) {
                val id = stack.removeLast()
                val branches = children[id]
                if (branches == null) {
                    groups[id] = groups.getValue(id).copy(column = columns.toFloat())
                    columns++
                } else {
                    stack.addAll(branches.asReversed())
                }
            }
            for (id in groups.keys.toList().asReversed()) {
                val branches = children[id] ?: continue
                val left = groups.getValue(branches.first()).column
                val right = groups.getValue(branches.last()).column
                groups[id] = groups.getValue(id).copy(column = (left + right) / 2)
            }
            val rows = List(groups.values.maxOf { it.row } + 1) { mutableListOf<TreePoint>() }
            for (point in groups.values) rows[point.row].add(point)
            return TreeLayout(rows, representatives.mapValues { groups.getValue(it.value) }, columns)
        }
    }
}
