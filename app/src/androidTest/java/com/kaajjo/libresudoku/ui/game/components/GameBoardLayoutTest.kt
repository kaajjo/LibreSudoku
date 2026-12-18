package com.kaajjo.libresudoku.ui.game.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kaajjo.libresudoku.ui.game.TopBoardSection
import org.junit.Assert.assertEquals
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
}
