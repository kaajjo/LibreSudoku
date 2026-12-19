package com.kaajjo.libresudoku.data.database.model

data class PuzzleMatch(
    val uid: Long,
    val folderId: Long?,
    val killerCages: String?,
    val canContinue: Boolean
)
