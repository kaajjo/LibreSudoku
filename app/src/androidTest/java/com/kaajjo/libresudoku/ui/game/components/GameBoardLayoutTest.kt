package com.kaajjo.libresudoku.ui.game.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.ui.game.TopBoardSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GameBoardLayoutTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private enum class Header { GAME, SEARCHING, HINT }

    @Test
    fun replacingTheTimerWithHintProgressKeepsTheGridInPlace() {
        var scale by mutableFloatStateOf(1f)
        var stage by mutableStateOf(Header.GAME)
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale = scale)
            CompositionLocalProvider(LocalDensity provides density) {
                MaterialTheme {
                    GameBoardLayout(
                        boardSize = 6,
                        modifier = Modifier.sizeIn(maxWidth = 360.dp, maxHeight = 640.dp),
                        header = {
                            when (stage) {
                                Header.GAME -> TopBoardSection("00:46")
                                Header.SEARCHING -> Unit
                                Header.HINT -> Text("2 / 3", style = MaterialTheme.typography.labelLarge)
                            }
                        },
                        board = { Box(Modifier.fillMaxSize().testTag("grid")) },
                        panel = {}
                    )
                }
            }
        }

        fun gridBounds() = compose.onNodeWithTag("grid").fetchSemanticsNode().boundsInRoot
        for (fontScale in listOf(1f, 1.3f, 2f)) {
            compose.runOnIdle {
                scale = fontScale
                stage = Header.GAME
            }
            val game = gridBounds()
            for (header in listOf(Header.SEARCHING, Header.HINT)) {
                compose.runOnIdle { stage = header }
                assertEquals("$fontScale $header", game, gridBounds())
            }
        }
    }

    @Test
    fun boardAndControlsFitTheWindow() {
        var window by mutableStateOf(DpSize(360.dp, 640.dp))
        var boardSize by mutableIntStateOf(9)
        var position by mutableIntStateOf(PreferencesConstants.CONTROL_PANEL_POSITION_AUTO)
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            // A lower density lets every window fit the test device
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    Box(Modifier.requiredSize(window).testTag("window")) {
                        GameBoardLayout(
                            boardSize = boardSize,
                            panelPosition = position,
                            panelScale = scale,
                            header = { TopBoardSection("00:46") },
                            board = { Box(Modifier.fillMaxSize().testTag("grid")) },
                            panel = { beside ->
                                Column(Modifier.testTag("panel")) {
                                    DefaultGameKeyboard(
                                        size = boardSize,
                                        remainingUses = List(boardSize) { boardSize },
                                        onClick = {},
                                        onLongClick = {},
                                        scale = scale,
                                        allowGrid = beside
                                    )
                                    ControlToolbar(beside) {
                                        repeat(5) {
                                            ToolbarItem(
                                                modifier = Modifier.weight(1f).testTag("tool"),
                                                painter = ColorPainter(Color.Black),
                                                scale = scale
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val windows = listOf(
            DpSize(320.dp, 480.dp), DpSize(360.dp, 640.dp), DpSize(570.dp, 700.dp),
            DpSize(700.dp, 500.dp), DpSize(640.dp, 300.dp), DpSize(673.dp, 720.dp)
        )
        for (size in windows) for (cells in listOf(6, 9, 12)) for (panel in 0..2) for (factor in listOf(.6f, 1f, 1.2f)) {
            compose.runOnIdle {
                window = size
                boardSize = cells
                position = panel
                scale = factor
            }
            compose.waitForIdle()
            val case = "$size $cells position=$panel scale=$factor"
            val grid = bounds("grid")
            val controls = bounds("panel")
            val root = bounds("window")
            assertEquals(case, grid.width, grid.height, 1f)
            assertTrue("$case grid=$grid", grid.width >= 100f)
            assertTrue("$case grid=$grid", grid.right <= root.right && grid.bottom <= root.bottom)
            assertTrue("$case panel=$controls", controls.right <= root.right + 1 && controls.bottom <= root.bottom + 1)
            assertTrue("$case overlap", controls.left >= grid.right || controls.top >= grid.bottom)
            val tools = compose.onAllNodesWithTag("tool").fetchSemanticsNodes()
            assertEquals(case, 5, tools.size)
            for (tool in tools) {
                assertTrue("$case tool=${tool.boundsInRoot}", tool.size.width >= 24 * factor)
                assertTrue("$case clipped tool", tool.boundsInRoot.height >= tool.size.height - 1)
            }
        }
    }
}
