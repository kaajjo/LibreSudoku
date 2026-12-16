package com.kaajjo.libresudoku.ui.components.board

import androidx.compose.ui.unit.Density
import com.kaajjo.libresudoku.MainActivityViewModel
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.data.datastore.ThemeSettingsManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardSettingsTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun updatesFromBothStoresReachTheSameCollector() = runTest {
        val font = MutableStateFlow(2)
        val cross = MutableStateFlow(false)
        val lines = MutableStateFlow(true)
        val app = mockk<AppSettingsManager>(relaxed = true) {
            every { fontSize } returns font
            every { positionLines } returns lines
        }
        val theme = mockk<ThemeSettingsManager>(relaxed = true) {
            every { boardCrossHighlight } returns cross
        }
        val viewModel = MainActivityViewModel(theme, app)
        var current: BoardSettings? = null
        viewModel.boardSettings.onEach { current = it }.launchIn(backgroundScope)
        runCurrent()
        assertEquals(BoardSettings(fontSizeFactor = 2, crossHighlight = false, positionLines = true), current)

        cross.value = true
        runCurrent()
        assertEquals(BoardSettings(fontSizeFactor = 2, crossHighlight = true, positionLines = true), current)

        lines.value = false
        font.value = 0
        runCurrent()
        assertEquals(BoardSettings(fontSizeFactor = 0, crossHighlight = true, positionLines = false), current)
    }

    @Test
    fun automaticFontSizeFollowsCellWidthInPixels() {
        val density = Density(2f)
        assertEquals(90f, density.boardFontSizePx(9, 100f, 0), 0.001f)
        assertEquals(54f, density.boardFontSizePx(9, 60f, 0), 0.001f)
    }

    @Test
    fun manualFontSizesUseBoardSizeAndDensity() {
        val density = Density(2f)
        fun presets(size: Int) = (1..3).map { density.boardFontSizePx(size, 100f, it) }

        assertEquals(listOf(48f, 68f, 80f), presets(6))
        assertEquals(listOf(44f, 56f, 72f), presets(9))
        assertEquals(listOf(36f, 48f, 64f), presets(12))
    }
}
