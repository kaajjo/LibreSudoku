package com.kaajjo.libresudoku.ui.sharing

import android.content.Intent
import com.kaajjo.libresudoku.core.sharing.PuzzleShareCodec

// Keep unrelated clipboard text out of saved state
private const val INVALID_LINK = "invalid"
private val puzzleLink = Regex("""libresudoku://p/[a-zA-Z0-9_/-]+""")

internal fun Intent.sharedPuzzleLink(): String? {
    if (action != Intent.ACTION_VIEW || data?.scheme != "libresudoku") return null
    return puzzleLinkFromText(dataString)
}

internal fun puzzleLinkFromText(text: CharSequence?): String {
    if (text == null || text.length > 2048) return INVALID_LINK
    val link = text.toString().trim()
    return link.takeIf { it.length <= PuzzleShareCodec.MAX_URI_LENGTH && puzzleLink.matches(it) } ?: INVALID_LINK
}
