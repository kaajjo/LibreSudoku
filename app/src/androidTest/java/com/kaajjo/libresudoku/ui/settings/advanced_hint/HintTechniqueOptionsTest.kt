package com.kaajjo.libresudoku.ui.settings.advanced_hint

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.hint.HintLevel
import com.kaajjo.libresudoku.core.hint.HintSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HintTechniqueOptionsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var options by mutableStateOf(HintSettings())

    private fun show() = compose.setContent {
        MaterialTheme {
            HintTechniqueOptions(options) { options = it }
        }
    }

    private fun label(id: Int) = compose.onNodeWithText(compose.activity.getString(id))

    @Test
    fun eachSingleDisablesForcingChainsWithoutChangingTheSelectedLevel() {
        show()
        label(R.string.hint_checks).assertIsDisplayed()
        label(R.string.hint_forcing_requires).assertIsDisplayed()
        val singles = listOf(R.string.hint_last, R.string.hint_naked_single_title, R.string.hint_hidden_single_title)
        for (id in singles) {
            label(id).assertIsOn().performClick()
            label(id).assertIsOff()
            label(R.string.hint_forcing_disabled).assertIsDisplayed()
            label(R.string.hint_forcing_requires).assertDoesNotExist()
            compose.runOnIdle { assertEquals(HintLevel.CHAINS, options.level) }
            label(id).performClick()
            label(R.string.hint_forcing_requires).assertIsDisplayed()
            compose.runOnIdle { assertEquals(HintSettings(), options) }
        }
        compose.runOnIdle { options = options.copy(checkWrongValue = false) }
        label(R.string.hint_forcing_requires).assertIsDisplayed()
    }

    @Test
    fun onlyShowAdviceThatAppliesAtTheCurrentLevel() {
        options = HintSettings(fullHouse = false, nakedSingle = false, hiddenSingle = false)
        show()
        label(R.string.hint_forcing_disabled).assertIsDisplayed()
        label(R.string.hint_none).assertDoesNotExist()
        for (level in listOf(HintLevel.BASIC, HintLevel.ADVANCED)) {
            compose.runOnIdle { options = options.copy(level = level) }
            label(R.string.hint_forcing_requires).assertDoesNotExist()
            label(R.string.hint_forcing_disabled).assertDoesNotExist()
            label(R.string.hint_none).assertDoesNotExist()
        }
        compose.runOnIdle { options = options.copy(level = HintLevel.SINGLES) }
        label(R.string.hint_none).assertIsDisplayed()
        label(R.string.hint_last).performClick()
        label(R.string.hint_none).assertDoesNotExist()
    }
}
