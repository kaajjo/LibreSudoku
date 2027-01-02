package com.kaajjo.libresudoku.data.backup

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.data.datastore.ThemeSettingsManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LayoutSettingsBackupTest {
    @Test
    fun restoresLayoutSettingsAndLimitsThePanelScale() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val app = AppSettingsManager(context)
        val theme = ThemeSettingsManager(context)
        app.setControlPanelPosition(PreferencesConstants.CONTROL_PANEL_POSITION_BESIDE)
        app.setControlPanelScale(70)
        app.setHideGameInfo(true)
        app.setHideAppBar(true)
        app.setFullScreen(true)
        val json = Json.encodeToString(SettingsBackup.getSettings(app, theme))

        Json.decodeFromString<SettingsBackup>("{}").setSettings(app, theme)
        assertEquals(PreferencesConstants.DEFAULT_CONTROL_PANEL_SCALE, app.controlPanelScale.first())

        Json.decodeFromString<SettingsBackup>(json).setSettings(app, theme)
        assertEquals(PreferencesConstants.CONTROL_PANEL_POSITION_BESIDE, app.controlPanelPosition.first())
        assertEquals(70, app.controlPanelScale.first())
        assertTrue(app.hideGameInfo.first())
        assertTrue(app.hideAppBar.first())
        assertTrue(app.fullScreen.first())

        Json.decodeFromString<SettingsBackup>("""{"controlPanelScale":0}""").setSettings(app, theme)
        assertEquals(PreferencesConstants.CONTROL_PANEL_SCALES.first(), app.controlPanelScale.first())
    }
}
