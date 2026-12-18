package com.kaajjo.libresudoku.core.hint

import kotlinx.serialization.Serializable

@Serializable
enum class HintLevel { SINGLES, BASIC, ADVANCED, CHAINS }

@Serializable
data class HintSettings(
    val fullHouse: Boolean = true,
    val nakedSingle: Boolean = true,
    val hiddenSingle: Boolean = true,
    val checkWrongValue: Boolean = true,
    val level: HintLevel = HintLevel.CHAINS
) {
    internal val allowForcingChains: Boolean
        get() = level == HintLevel.CHAINS && fullHouse && nakedSingle && hiddenSingle
}
