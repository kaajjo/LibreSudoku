package com.kaajjo.libresudoku.core.qqwing.advanced_hint

enum class HintLevel { SINGLES, BASIC, ADVANCED, CHAINS }

data class AdvancedHintSettings(
    val fullHouse: Boolean = true,
    val nakedSingle: Boolean = true,
    val hiddenSingle: Boolean = true,
    val checkWrongValue: Boolean = true,
    val level: HintLevel = HintLevel.CHAINS
)
