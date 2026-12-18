package com.kaajjo.libresudoku.core.generator.rating

/** A Killer move with the distinct digit sets that can actually fill its empty cells */
class CageStep internal constructor(
    override val boardSize: Int,
    val cells: List<Int>,
    val total: Int,
    val remaining: Int,
    val candidates: Set<Candidate>,
    val viable: Set<Candidate>,
    val combinations: List<List<Int>>,
    override val placements: List<Candidate>,
    override val eliminations: List<Candidate>
) : LogicalMove
