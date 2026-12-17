package com.kaajjo.libresudoku.data.backup

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kaajjo.libresudoku.core.hint.HintLevel
import com.kaajjo.libresudoku.core.hint.HintSettings
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.data.datastore.ThemeSettingsManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HintSettingsBackupTest {
    @Test
    fun restoresTheTechniqueLimitAndPreservesChoicesMissingFromLegacyBackups() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val app = AppSettingsManager(context)
        val theme = ThemeSettingsManager(context)
        assertTrue(app.advancedHintEnabled.first())
        val options = HintSettings(fullHouse = false, checkWrongValue = false, level = HintLevel.BASIC)
        app.updateAdvancedHintSettings(options)
        val json = Json.encodeToString(SettingsBackup.getSettings(app, theme))
        app.updateAdvancedHintSettings(HintSettings())
        Json.decodeFromString<SettingsBackup>(json).setSettings(app, theme)
        assertEquals(options, app.advancedHintSettings.first())
        Json.decodeFromString<SettingsBackup>("""{"advancedHint":false}""").setSettings(app, theme)
        assertFalse(app.advancedHintEnabled.first())
        assertEquals(options, app.advancedHintSettings.first())
    }
}
