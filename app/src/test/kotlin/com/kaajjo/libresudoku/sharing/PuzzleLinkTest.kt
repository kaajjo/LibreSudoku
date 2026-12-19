package com.kaajjo.libresudoku.sharing

import android.app.Application
import android.content.Intent
import android.net.Uri
import com.kaajjo.libresudoku.ui.sharing.puzzleLinkFromText
import com.kaajjo.libresudoku.ui.sharing.sharedPuzzleLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PuzzleLinkTest {
    private val link = "libresudoku://p/1/c6/AjRWQGEjIwVhVhA0NFYCYSNAQoVj1A"

    @Test
    fun acceptsDeepLinksAndPastedTextWithoutChangingPayloadCase() {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(link))
        assertEquals(link, view.sharedPuzzleLink())
        assertEquals(link, puzzleLinkFromText("  $link\n"))
    }

    @Test
    fun ignoresFileImportsAndOtherIntents() {
        val file = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://test/puzzles.sdm"), "text/plain")
        assertNull(file.sharedPuzzleLink())
        assertNull(Intent(Intent.ACTION_MAIN).sharedPuzzleLink())
        assertNull(share(link).sharedPuzzleLink())
        assertNull(share(link).setType("image/png").sharedPuzzleLink())
    }

    @Test
    fun rejectsUnrelatedOrOversizedPastedText() {
        for (text in listOf("private message", link + "?debug=true", link.repeat(80), "$link\n$link")) {
            assertEquals("invalid", puzzleLinkFromText(text))
        }
    }

    private fun share(text: String) = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
}
