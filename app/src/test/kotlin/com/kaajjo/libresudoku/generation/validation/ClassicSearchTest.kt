package com.kaajjo.libresudoku.generation.validation

import com.kaajjo.libresudoku.core.generator.ClassicGenerationProfiles
import com.kaajjo.libresudoku.core.generator.ClassicPuzzleController
import com.kaajjo.libresudoku.core.generator.GamePuzzleGenerator
import com.kaajjo.libresudoku.core.generator.GenerationProfile
import com.kaajjo.libresudoku.core.generator.NoRatedPuzzleException
import com.kaajjo.libresudoku.core.generator.rating.ClassicDifficultyAdapter
import com.kaajjo.libresudoku.core.generator.rating.LogicalRating
import com.kaajjo.libresudoku.core.generator.rating.RatingMetadata
import com.kaajjo.libresudoku.core.qqwing.ClassicGameTypes
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty.Challenge
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty.Hard
import com.kaajjo.libresudoku.core.qqwing.GameDifficulty.Moderate
import com.kaajjo.libresudoku.core.qqwing.GameType.Default6x6
import com.kaajjo.libresudoku.core.qqwing.GameType.Default9x9
import com.kaajjo.libresudoku.core.qqwing.GameType.Killer9x9
import kotlinx.coroutines.async
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class ClassicSearchTest {
    @Test
    fun seededSearchIsRepeatableUniqueAndMatchesFullRating() = runBlocking {
        val rater = ClassicDifficultyAdapter(captureSteps = true)
        val cases = listOf(
            Triple(Default6x6, Challenge, 310000),
            Triple(Default9x9, Moderate, 311000),
            Triple(Default9x9, Hard, 312011),
            Triple(Default9x9, Challenge, 313002)
        )
        for ((type, level, seed) in cases) {
            val first = ClassicPuzzleController(Random(seed)).generate(type, level)
            val replay = GamePuzzleGenerator(ClassicPuzzleController(Random(seed))).generate(type, level)
            assertArrayEquals(first.puzzle, replay.puzzle)
            assertArrayEquals(first.solution, replay.solution)
            assertEquals(first.ratingMetadata, replay.ratingMetadata)
            assertEquals(level, first.difficulty)
            assertEquals(level, replay.difficulty)
            assertEquals(1, first.solutionCount)

            val oracle = IndependentOracle(ClassicGameTypes.geometryOf(type))
            assertArrayEquals(first.solution, oracle.solve(first.puzzle, limit = 2).single())
            val checked = rater.evaluateKnownUnique(type, first.puzzle)
            val report = (checked.rating as LogicalRating.Rated).report
            assertEquals(level, checked.difficulty)
            assertArrayEquals(first.solution, report.solutionSnapshot())
            assertEquals(
                RatingMetadata(
                    checked.ratingVersion,
                    report.tier,
                    report.counts(),
                    effortScore = checked.effortScore,
                    scorePolicy = checked.scorePolicy
                ),
                first.ratingMetadata
            )
        }
    }

    @Test
    fun eachPassConsumesOneAttemptIncludingAcrossSolutions() = runBlocking {
        // The first match for this seed is the first pass on the second solution
        suspend fun search(cap: Int) = ClassicPuzzleController(Random(312011), maxGenerationAttempts = cap)
            .generate(Default9x9, Hard)
        try {
            search(6)
            fail("Six passes must exhaust the request")
        } catch (e: NoRatedPuzzleException) {
            assertTrue(e.message.orEmpty().contains("attempts=6,"))
        }
        assertEquals(Hard, search(7).difficulty)
    }

    @Test
    fun nodeBudgetFailureDiscardsTheAttempt() = runBlocking {
        val controller = ClassicPuzzleController(
            Random(310000),
            maxGenerationAttempts = 2,
            maxSearchNodesPerCheck = 1
        )
        try {
            controller.generate(Default6x6, Challenge)
            fail("An incomplete search cannot certify a puzzle")
        } catch (e: NoRatedPuzzleException) {
            assertTrue(e.message.orEmpty().contains("attempts=2,"))
            assertTrue(e.message.orEmpty().contains("budgeted=2"))
        }
    }

    @Test
    fun cancellationAfterRequestStartsPropagates() = runBlocking {
        val request = async {
            val job = coroutineContext.job
            val controller = ClassicPuzzleController(Random(311000), profileFor = { type ->
                job.cancel()
                ClassicGenerationProfiles.forType(type)
            })
            controller.generate(Default9x9, Moderate)
            fail("Cancelled generation returned a result")
        }
        request.join()
        assertTrue(request.isCancelled)
    }

    @Test
    fun killerKeepsTheOriginalWeightedClassicBase() = runBlocking {
        val weighted = GenerationProfile(mapOf(Hard to (46..56)), topK = 4)
        val original = ClassicPuzzleController(Random(141052), profileFor = { weighted })
            .generate(Default9x9, Hard)
        val killer = GamePuzzleGenerator(ClassicPuzzleController(Random(141052))).generate(Killer9x9, Hard)
        assertArrayEquals(original.puzzle, killer.puzzle)
        assertArrayEquals(original.solution, killer.solution)
        assertEquals(Hard, killer.difficulty)
        assertTrue(!killer.killerCages.isNullOrEmpty())
    }
}
