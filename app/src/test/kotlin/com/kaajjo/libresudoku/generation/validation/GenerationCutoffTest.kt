package com.kaajjo.libresudoku.generation.validation

import com.kaajjo.libresudoku.core.generator.ClassicGenerationProfiles
import com.kaajjo.libresudoku.core.generator.dlx.DlxGenerator
import com.kaajjo.libresudoku.core.generator.rating.ClassicDifficultyAdapter
import com.kaajjo.libresudoku.core.generator.rating.LogicalRating
import com.kaajjo.libresudoku.core.generator.rating.RatingPolicy
import com.kaajjo.libresudoku.core.qqwing.ClassicGameTypes
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty
import com.kaajjo.libresudoku.core.qqwing.GameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GenerationCutoffTest {
    private val levels = listOf(GameDifficulty.Easy, GameDifficulty.Moderate, GameDifficulty.Hard, GameDifficulty.Challenge)
    private val types = GameType.entries.filter(ClassicGameTypes::isSupported)

    @Test
    fun generationCutoffPreservesEveryMatchingRating() {
        for (exposeSimple in listOf(false, true)) {
            val evaluator = ClassicDifficultyAdapter(exposeSimple)
            val targets = if (exposeSimple) levels + GameDifficulty.Simple else levels
            for (case in corpusCases()) {
                val type = types.single { it.size == case.geometry.size }
                val full = evaluator.evaluateKnownUnique(type, case.puzzle)
                for (target in targets) {
                    val limited = evaluator.evaluateCandidate(type, case.puzzle, target) {}
                    if (limited == null) {
                        check(full.difficulty == null || RatingPolicy.rank(full.difficulty) > RatingPolicy.rank(target)) {
                            "Incorrect cutoff for $type/${case.seed}, $target, exposeSimple=$exposeSimple"
                        }
                        continue
                    }
                    assertEquals(full.difficulty, limited.difficulty)
                    assertEquals(full.effortScore, limited.effortScore)
                    val expected = checkNotNull(reportOf(full.rating))
                    val actual = checkNotNull(reportOf(limited.rating))
                    assertEquals(expected.tier, actual.tier)
                    assertEquals(expected.operations, actual.operations)
                    assertEquals(expected.counts(), actual.counts())
                }
            }
        }
    }

    @Test
    fun weightedRemovalsOnlySkipProvablyTooEasyPuzzles() {
        val evaluator = ClassicDifficultyAdapter(captureSteps = true)
        for (type in types) {
            val geometry = ClassicGameTypes.geometryOf(type)
            val profile = ClassicGenerationProfiles.forType(type)
            var skipped = 0
            for (target in levels) {
                val plan = profile.plan(target, killerBase = true)
                val skip = RatingPolicy.canSkipSingles(geometry, plan.range.last, target, false)
                fun search() = DlxGenerator.Search(type, plan, profile.topK, Random(9429), 2_000_000L) {}
                val reference = search()
                val filtered = search()
                repeat(24) {
                    val puzzle = checkNotNull(reference.next(false))
                    val candidate = filtered.next(skip)
                    if (candidate == null) {
                        skipped++
                        val assessment = evaluator.evaluateKnownUnique(type, puzzle.puzzle)
                        assertTrue(assessment.rating is LogicalRating.Rated)
                        val actual = checkNotNull(assessment.difficulty)
                        assertTrue(RatingPolicy.rank(actual) < RatingPolicy.rank(target))
                    } else {
                        assertTrue(puzzle.puzzle.contentEquals(candidate.puzzle))
                    }
                }
            }
            assertTrue("No weighted skips for $type", skipped > 0)
        }
    }

    @Test
    fun singlesBoundAccountsForScorePromotionsAndSixBySixLabels() {
        val nine = ClassicGameTypes.geometryOf(GameType.Default9x9)
        assertTrue(RatingPolicy.canSkipSingles(nine, 62, GameDifficulty.Moderate, false))
        assertFalse(RatingPolicy.canSkipSingles(nine, 63, GameDifficulty.Moderate, false))
        val six = ClassicGameTypes.geometryOf(GameType.Default6x6)
        assertFalse(RatingPolicy.canSkipSingles(six, 26, GameDifficulty.Moderate, false))
        assertTrue(RatingPolicy.canSkipSingles(six, 26, GameDifficulty.Moderate, true))
    }
}
