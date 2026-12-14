package com.kaajjo.libresudoku.ui.sharing

import android.content.Intent
import com.kaajjo.libresudoku.core.sharing.PuzzleShareCodec

// Keep unrelated shared text out of navigation arguments and saved state
private const val INVALID_LINK = "invalid"
private val puzzleLink = Regex("""libresudoku://p/[a-zA-Z0-9_/-]+""")

internal fun Intent.sharedPuzzleLink(): String? = when {
    action == Intent.ACTION_VIEW && data?.scheme == "libresudoku" -> puzzleLinkFromText(dataString)
    action == Intent.ACTION_SEND && type == "text/plain" -> puzzleLinkFromText(getCharSequenceExtra(Intent.EXTRA_TEXT))
    else -> null
}

internal fun puzzleLinkFromText(text: CharSequence?): String {
    if (text == null || text.length > 2048) return INVALID_LINK
    val link = text.toString().trim()
    return link.takeIf { it.length <= PuzzleShareCodec.MAX_URI_LENGTH && puzzleLink.matches(it) } ?: INVALID_LINK
}
