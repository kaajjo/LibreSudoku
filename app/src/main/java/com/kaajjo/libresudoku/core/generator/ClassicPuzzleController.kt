package com.kaajjo.libresudoku.core.generator

import com.kaajjo.libresudoku.core.generator.dlx.DlxEngine
import com.kaajjo.libresudoku.core.generator.dlx.DlxGenerator
import com.kaajjo.libresudoku.core.generator.dlx.DlxSearchBudgetExceeded
import com.kaajjo.libresudoku.core.generator.rating.ClassicDifficultyAdapter
import com.kaajjo.libresudoku.core.generator.rating.EvaluationBudgetExceeded
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.generator.rating.LogicalRating
import com.kaajjo.libresudoku.core.generator.rating.RatingMetadata
import com.kaajjo.libresudoku.core.generator.rating.RatingPolicy
import com.kaajjo.libresudoku.core.qqwing.ClassicGameTypes
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlin.random.Random

class NoRatedPuzzleException(message: String) : RuntimeException(message)

class GenerationTimeBudgetExceeded : RuntimeException("Generation elapsed-time budget exhausted")

/**
 * Returns a fully rated, unique puzzle of the requested difficulty, or fails after a bounded search.
 * Unspecified requests accept any completed rating. Other difficulties are never substituted.
 * Each request owns its RNG. A seeded controller is repeatable for the same sequential call order,
 * but neither concurrent scheduling nor elapsed-time cutoffs are guaranteed replay-stable.
 *
 * @param random Source used to obtain one independent random seed per generation request.
 * @param maxGenerationAttempts Optional positive attempt cap overriding the size/difficulty profile.
 * @param exposeSimple Whether naked-single-only puzzles may use the separate Simple category.
 * @param evaluationLimits Per-candidate logical evaluation limits; an exhausted candidate is discarded.
 * @param maxSearchNodesPerCheck Positive node budget for each generation search or uniqueness check
 * @param maxGenerationMillis Positive elapsed-time budget in milliseconds for one generation call.
 * @param profileFor Supplies clue-removal ranges and attempt limits for a supported classical type.
 */
class ClassicPuzzleController(
    private val random: Random = Random.Default,
    /** Null uses the per-size/difficulty profile. An explicit cap always takes precedence. */
    private val maxGenerationAttempts: Int? = null,
    private val exposeSimple: Boolean = false,
    private val evaluationLimits: EvaluationLimits = EvaluationLimits(),
    private val maxSearchNodesPerCheck: Long = DlxEngine.DEFAULT_NODE_LIMIT,
    private val maxGenerationMillis: Long = 10_000L,
    private val profileFor: (GameType) -> GenerationProfile = ClassicGenerationProfiles::forType
) {
    init {
        require((maxGenerationAttempts == null || maxGenerationAttempts >= 1) && maxSearchNodesPerCheck > 0)
        require(maxGenerationMillis in 1..(Long.MAX_VALUE / 1_000_000L))
    }

    private val evaluator = ClassicDifficultyAdapter(exposeSimple = exposeSimple, limits = evaluationLimits)

    /**
     * Searches for a unique puzzle with a completed rating matching the request.
     *
     * @param type Explicit classical variant defining the grid and rectangular box dimensions.
     * @param targetDifficulty Required category; Unspecified accepts any completed rating. Simple requires exposeSimple.
     * @throws NoRatedPuzzleException if this call exhausts its time or attempt budget.
     * @throws IllegalArgumentException if the type or difficulty is unsupported.
     */
    suspend fun generate(type: GameType, targetDifficulty: GameDifficulty): GeneratedPuzzle =
        generateBase(type, targetDifficulty, killerBase = false)

    internal suspend fun generateBase(
        type: GameType,
        targetDifficulty: GameDifficulty,
        killerBase: Boolean
    ): GeneratedPuzzle {
        require(ClassicGameTypes.isSupported(type)) { "Concrete classical type required" }
        require(
            targetDifficulty in listOf(
                GameDifficulty.Unspecified,
                GameDifficulty.Easy,
                GameDifficulty.Moderate,
                GameDifficulty.Hard,
                GameDifficulty.Challenge
            ) || exposeSimple && targetDifficulty == GameDifficulty.Simple
        )
        // Serialize only seed acquisition, not the CPU work. Avoid a shared seeded RNG on Default.
        val requestSeed = synchronized(random) { random.nextLong() }
        return withContext(Dispatchers.Default) {
            val job = currentCoroutineContext().job
            job.ensureActive()
            val started = System.nanoTime()
            val allowedNanos = maxGenerationMillis * 1_000_000L
            fun checkBudget() {
                job.ensureActive()
                if (System.nanoTime() - started >= allowedNanos) throw GenerationTimeBudgetExceeded()
            }
            // Check cancellation on every poll and the deadline every 16 polls
            var polls = 0
            val checkpoint: () -> Unit = {
                if (++polls and 15 == 0) checkBudget() else job.ensureActive()
            }

            val rng = Random(requestSeed)
            val profile = profileFor(type)
            val plan = profile.plan(targetDifficulty, killerBase)
            val range = plan.range
            val attemptLimit = maxGenerationAttempts ?: profile.attemptLimit(targetDifficulty)
            require(range.first >= 1 && range.last <= type.size * type.size) {
                "Generation profile must request 1..boardSize holes for $type"
            }

            val skipSingles = RatingPolicy.canSkipSingles(
                ClassicGameTypes.geometryOf(type), range.last, targetDifficulty, exposeSimple
            )
            val search = DlxGenerator.Search(type, plan, profile.topK, rng, maxSearchNodesPerCheck, checkpoint)

            var attempted = 0
            var budgeted = 0
            var beyond = 0
            var mismatched = 0

            try {
                repeat(attemptLimit) {
                    checkBudget()
                    attempted++

                    try {
                        val generated = search.next(skipSingles)
                        if (generated == null) {
                            mismatched++
                            return@repeat
                        }

                        val board = generated.puzzle
                        val assessment = evaluator.evaluateCandidate(type, board, targetDifficulty, checkpoint)
                        checkBudget()
                        if (assessment == null) {
                            mismatched++
                            return@repeat
                        }
                        when (val rating = assessment.rating) {
                            is LogicalRating.BeyondSupported -> beyond++
                            is LogicalRating.Rated -> {
                                val actual = checkNotNull(assessment.difficulty)
                                if (targetDifficulty == GameDifficulty.Unspecified || actual == targetDifficulty) {
                                    return@withContext GeneratedPuzzle(
                                        board,
                                        generated.solution,
                                        actual,
                                        1,
                                        RatingMetadata(
                                            assessment.ratingVersion,
                                            rating.report.tier,
                                            rating.report.counts(),
                                            effortScore = assessment.effortScore,
                                            scorePolicy = assessment.scorePolicy
                                        )
                                    )
                                }
                                mismatched++
                            }
                            is LogicalRating.AlreadySolved -> error(
                                "Nonempty generation profile produced a solved board"
                            )
                            is LogicalRating.Contradiction, is LogicalRating.InvalidInput -> error(
                                "DLX/rater invariant violation: $rating"
                            )
                        }
                    } catch (_: EvaluationBudgetExceeded) {
                        search.discardSolution()
                        budgeted++ // discard this attempt; it is NOT a rated challenge
                    } catch (_: DlxSearchBudgetExceeded) {
                        search.discardSolution()
                        budgeted++ // discard whole trajectory, never cache this clue as impossible
                    }
                }
            } catch (_: GenerationTimeBudgetExceeded) {
                job.ensureActive()
                throw NoRatedPuzzleException(
                    "Time budget exhausted for $targetDifficulty; attempts=$attempted, mismatched=$mismatched, beyond=$beyond, budgeted=$budgeted"
                )
            }
            job.ensureActive()
            throw NoRatedPuzzleException(
                "No rated puzzle for $targetDifficulty; attempts=$attempted, mismatched=$mismatched, beyond=$beyond, budgeted=$budgeted"
            )
        }
    }
}
