package com.kaajjo.libresudoku.core.generator.rating

/**
 * Persisted description of the rating assigned to a puzzle.
 *
 * @param version Evaluator and label-policy identifier; retained verbatim on restore.
 * @param tier Cumulative logical pass used for the assessment.
 * @param techniqueCounts Counts keyed by stable technique names during serialization.
 * @param logicallySolved Whether the assessment completed a logical solution.
 * @param effortScore Nonnegative weighted score, or null when not recorded.
 * @param scorePolicy Identifier defining the score interpretation, or null when not recorded.
 */
data class RatingMetadata(
    val version: String,
    val tier: LogicTier,
    val techniqueCounts: Map<Technique, Int>,
    val logicallySolved: Boolean = true,
    /** Absent for historical ratings; a score must come from an actual rating pass. */
    val effortScore: Int? = null,
    val scorePolicy: String? = null
) {
    init {
        require(effortScore == null || effortScore >= 0) { "Effort score must be nonnegative" }
    }
}
