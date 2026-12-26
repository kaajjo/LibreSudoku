package com.kaajjo.libresudoku.core.generator

import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType

internal enum class RemovalOrder { TOP_K, SHUFFLED, CHOICE_TWO }

internal data class RemovalPlan(val range: IntRange, val order: RemovalOrder = RemovalOrder.TOP_K)

/**
 * Clue-removal search hints, not definitions of difficulty or guaranteed generation times.
 *
 * @param ranges Target empty-cell ranges by requested difficulty; these guide search, not rating.
 * @param topK Positive number of highest-weight removal candidates considered at each step.
 * @param attemptLimits Positive candidate limits by difficulty; omitted entries use 250 attempts.
 */
class GenerationProfile internal constructor(
    ranges: Map<GameDifficulty, IntRange>,
    val topK: Int,
    attemptLimits: Map<GameDifficulty, Int>,
    private val classicSearch: Map<GameDifficulty, RemovalPlan>
) {
    // Caller-supplied profiles keep their own ranges and weighted top-K traversal
    constructor(
        ranges: Map<GameDifficulty, IntRange>,
        topK: Int = 4,
        attemptLimits: Map<GameDifficulty, Int> = emptyMap()
    ) : this(ranges, topK, attemptLimits, emptyMap())

    private val ranges = ranges.toMap()
    private val attemptLimits = attemptLimits.toMap()

    init {
        require(topK > 0)
        require(ranges.values.all { !it.isEmpty() && it.first >= 0 && it.last < Int.MAX_VALUE })
        require(attemptLimits.values.all { it > 0 })
    }

    /**
     * Returns the clue-removal target range for a requested category.
     *
     * @param difficulty Category with an explicitly registered range.
     */
    fun range(difficulty: GameDifficulty): IntRange = plan(difficulty, killerBase = false).range

    internal fun plan(difficulty: GameDifficulty, killerBase: Boolean): RemovalPlan {
        if (!killerBase) classicSearch[difficulty]?.let { return it }
        return RemovalPlan(ranges[difficulty] ?: error("No generation profile for difficulty $difficulty"))
    }

    /**
     * Returns the candidate limit for a requested category.
     *
     * @param difficulty Category whose override is used; the default limit is 250.
     */
    fun attemptLimit(difficulty: GameDifficulty): Int = attemptLimits[difficulty] ?: 250
}

object ClassicGenerationProfiles {
    /**
     * Returns the production clue-removal profile for a classical variant.
     *
     * @param type Explicit classical variant defining the grid and rectangular box dimensions.
     */
    fun forType(type: GameType): GenerationProfile {
        val ranges = when (type) {
            // Hard/Challenge remove clues until no further unique removal is possible.
            // A target of 36 is best-effort; it never permits a nonunique empty board.
            GameType.Default6x6 -> listOf(8..14, 12..16, 23..26, 36..36, 36..36, 18..18)
            // BASIC techniques need a denser removal search; holes remain a search hint.
            GameType.Default9x9 -> listOf(20..34, 34..43, 48..56, 46..56, 52..62, 45..45)
            GameType.Default12x12 -> listOf(40..60, 55..75, 72..94, 88..108, 100..120, 85..85)
            else -> error("An explicit classical generation profile is required for $type")
        }
        return GenerationProfile(
            listOf(
                GameDifficulty.Simple,
                GameDifficulty.Easy,
                GameDifficulty.Moderate,
                GameDifficulty.Hard,
                GameDifficulty.Challenge,
                GameDifficulty.Unspecified
            ).zip(ranges).toMap(),
            topK = if (type == GameType.Default6x6) 36 else 4,
            attemptLimits = if (type == GameType.Default6x6) mapOf(GameDifficulty.Challenge to 1000) else emptyMap(),
            // Removal orders and targets come from fixed-seed JVM benchmarks on classic puzzles
            classicSearch = when (type) {
                GameType.Default6x6 -> mapOf(
                    // Sampling two cells was faster than a uniform shuffle and produced
                    // fewer repeats under symmetry than choosing the global maximum
                    GameDifficulty.Challenge to RemovalPlan(36..36, RemovalOrder.CHOICE_TWO)
                )
                GameType.Default9x9 -> mapOf(
                    // With a target of 56, Pointing was less often the only technique beyond singles
                    GameDifficulty.Moderate to RemovalPlan(56..56, RemovalOrder.SHUFFLED),
                    // Varying the target gave Hard puzzles a wider spread of clue counts
                    GameDifficulty.Hard to RemovalPlan(53..57, RemovalOrder.SHUFFLED),
                    // On Challenge, varying the target barely changed the clue distribution
                    GameDifficulty.Challenge to RemovalPlan(57..57, RemovalOrder.SHUFFLED)
                )
                else -> emptyMap()
            }
        )
    }
}
