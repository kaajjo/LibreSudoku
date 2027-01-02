package com.kaajjo.libresudoku.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.core.hint.HintLevel
import com.kaajjo.libresudoku.core.hint.HintSettings
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Singleton

@Singleton
class AppSettingsManager(context: Context) {
    private val Context.createDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
    private val dataStore = context.createDataStore

    // first app launch
    private val firstLaunchKey = booleanPreferencesKey("first_launch")

    // input method (0 -> cell first, 1 -> digit first)
    private val inputMethodKey = intPreferencesKey("input_method")

    // mistakes limit
    private val mistakesLimitKey = booleanPreferencesKey("mistakes_limit")

    // disable hint button
    private val hintsDisabledKey = booleanPreferencesKey("hints_disabled")

    // show timer
    private val timerKey = booleanPreferencesKey("timer")

    // game reset resets timer
    private val resetTimerKey = booleanPreferencesKey("timer_reset")

    // highlight mistakes
    private val highlightMistakesKey = intPreferencesKey("mistakes_highlight")

    // highlight same numbers
    private val highlightIdenticalKey = booleanPreferencesKey("same_values_highlight")

    // count and show remaining uses for numbers
    private val remainingUseKey = booleanPreferencesKey("remaining_use")

    // highlight current position with horizontal and vertical lines
    private val positionLinesKey = booleanPreferencesKey("position_lines")

    // auto erase notes
    private val autoEraseNotesKey = booleanPreferencesKey("notes_auto_erase")

    // font size (0 automatic (default), 1 - small, 2 - medium, 3 - big)
    private val fontSizeKey = intPreferencesKey("board_font_size")

    // keep screen on
    private val keepScreenOnKey = booleanPreferencesKey("keep_screen_on")

    // first game
    private val firstGameKey = booleanPreferencesKey("first_game")

    // place function keyboard (undo, erase etc.) above the numbers keyboard
    private val funKeyboardOverNumKey = booleanPreferencesKey("fun_keyboard_over_numbers")

    // position of the keyboards relative to the board (0 - automatic, 1 - below, 2 - beside)
    private val controlPanelPositionKey = intPreferencesKey("control_panel_position")

    // size of the keyboards in percent
    private val controlPanelScaleKey = intPreferencesKey("control_panel_scale")

    // hide the difficulty, mistakes and timer row
    private val hideGameInfoKey = booleanPreferencesKey("hide_game_info_row")

    // show a button that hides the app bar during a game
    private val showAppBarToggleKey = booleanPreferencesKey("show_app_bar_toggle")

    // whether the app bar was hidden with that button
    private val hideAppBarKey = booleanPreferencesKey("hide_top_bar_in_game")

    // hide the system status bar
    private val fullScreenKey = booleanPreferencesKey("full_screen")

    // custom date format
    private val dateFormatKey = stringPreferencesKey("date_format")

    // whether to save the last selected type and difficulty in the HomeScreen
    private val saveSelectedGameDifficultyTypeKey =
        booleanPreferencesKey("save_last_selected_difficulty_type")

    // last selected difficulty and type
    private val lastSelectedGameDifficultyTypeKey =
        stringPreferencesKey("last_selected_difficulty_type")

    // URI for automatic backups
    private val backupUriKey = stringPreferencesKey("backup_persistent_uri")

    // Interval in hours between automatic backups
    private val autoBackupIntervalKey = longPreferencesKey("auto_backup_interval")

    // Max number of automatic backup files
    private val autoBackupsNumberKey = intPreferencesKey("auto_backups_max_number")

    private val lastBackupDateKey = longPreferencesKey("last_backup_date")

    private val advancedHintKey = booleanPreferencesKey("advanced_hint")

    private val hintLevelKey = stringPreferencesKey("hint_level")
    private val ahFullHouseKey = booleanPreferencesKey("ah_full_house")
    private val ahNakedSingle = booleanPreferencesKey("ah_naked_single")
    private val ahHiddenSingle = booleanPreferencesKey("ah_hidden_single")
    private val ahCheckWrongValue = booleanPreferencesKey("ah_check_wrong_value")

    suspend fun setFirstLaunch(value: Boolean) {
        dataStore.edit { settings ->
            settings[firstLaunchKey] = value
        }
    }

    val firstLaunch = dataStore.data.map { preferences ->
        preferences[firstLaunchKey] ?: true
    }

    suspend fun setMistakesLimit(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[mistakesLimitKey] = enabled
        }
    }

    val mistakesLimit = dataStore.data.map { preferences ->
        preferences[mistakesLimitKey] ?: PreferencesConstants.DEFAULT_MISTAKES_LIMIT
    }

    suspend fun setHintsDisabled(disabled: Boolean) {
        dataStore.edit { settings ->
            settings[hintsDisabledKey] = disabled
        }
    }

    val hintsDisabled = dataStore.data.map { preferences ->
        preferences[hintsDisabledKey] ?: PreferencesConstants.DEFAULT_HINTS_DISABLED
    }

    suspend fun setTimer(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[timerKey] = enabled
        }
    }

    val timerEnabled = dataStore.data.map { preferences ->
        preferences[timerKey] ?: PreferencesConstants.DEFAULT_SHOW_TIMER
    }

    suspend fun setResetTimer(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[resetTimerKey] = enabled
        }
    }

    val resetTimerEnabled = dataStore.data.map { preferences ->
        preferences[resetTimerKey] ?: PreferencesConstants.DEFAULT_GAME_RESET_TIMER
    }

    suspend fun setHighlightMistakes(value: Int) {
        dataStore.edit { settings ->
            settings[highlightMistakesKey] = value
        }
    }

    val highlightMistakes = dataStore.data.map { preferences ->
        preferences[highlightMistakesKey] ?: PreferencesConstants.DEFAULT_HIGHLIGHT_MISTAKES
    }

    suspend fun setSameValuesHighlight(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[highlightIdenticalKey] = enabled
        }
    }

    val highlightIdentical = dataStore.data.map { preferences ->
        preferences[highlightIdenticalKey] ?: PreferencesConstants.DEFAULT_HIGHLIGHT_IDENTICAL
    }

    suspend fun setRemainingUse(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[remainingUseKey] = enabled
        }
    }

    val remainingUse = dataStore.data.map { preferences ->
        preferences[remainingUseKey] ?: PreferencesConstants.DEFAULT_REMAINING_USES
    }

    suspend fun setPositionLines(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[positionLinesKey] = enabled
        }
    }

    val positionLines = dataStore.data.map { preferences ->
        preferences[positionLinesKey] ?: PreferencesConstants.DEFAULT_POSITION_LINES
    }

    suspend fun setAutoEraseNotes(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[autoEraseNotesKey] = enabled
        }
    }

    val autoEraseNotes = dataStore.data.map { preferences ->
        preferences[autoEraseNotesKey] ?: PreferencesConstants.DEFAULT_AUTO_ERASE_NOTES
    }

    suspend fun setInputMethod(value: Int) {
        dataStore.edit { settings ->
            settings[inputMethodKey] = value
        }
    }

    val inputMethod = dataStore.data.map { preferences ->
        preferences[inputMethodKey] ?: PreferencesConstants.DEFAULT_INPUT_METHOD
    }

    suspend fun setFontSize(value: Int) {
        dataStore.edit { settings ->
            settings[fontSizeKey] = value
        }
    }

    val fontSize = dataStore.data.map { preferences ->
        preferences[fontSizeKey] ?: PreferencesConstants.DEFAULT_FONT_SIZE_FACTOR
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[keepScreenOnKey] = enabled
        }
    }

    val keepScreenOn = dataStore.data.map { preferences ->
        preferences[keepScreenOnKey] ?: PreferencesConstants.DEFAULT_KEEP_SCREEN_ON
    }

    suspend fun setFirstGame(value: Boolean) {
        dataStore.edit { settings ->
            settings[firstGameKey] = value
        }
    }

    val firstGame = dataStore.data.map { preferences ->
        preferences[firstGameKey] ?: true
    }

    suspend fun setFunKeyboardOverNum(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[funKeyboardOverNumKey] = enabled
        }
    }

    val funKeyboardOverNumbers = dataStore.data.map { prefs ->
        prefs[funKeyboardOverNumKey] ?: PreferencesConstants.DEFAULT_FUN_KEYBOARD_OVER_NUM
    }

    suspend fun setControlPanelPosition(value: Int) {
        dataStore.edit { settings ->
            settings[controlPanelPositionKey] = value
        }
    }

    val controlPanelPosition = dataStore.data.map { prefs ->
        prefs[controlPanelPositionKey] ?: PreferencesConstants.DEFAULT_CONTROL_PANEL_POSITION
    }

    suspend fun setControlPanelScale(value: Int) {
        dataStore.edit { settings ->
            settings[controlPanelScaleKey] = value
        }
    }

    val controlPanelScale = dataStore.data.map { prefs ->
        (prefs[controlPanelScaleKey] ?: PreferencesConstants.DEFAULT_CONTROL_PANEL_SCALE)
            .coerceIn(PreferencesConstants.CONTROL_PANEL_SCALES.first(), PreferencesConstants.CONTROL_PANEL_SCALES.last())
    }

    suspend fun setHideGameInfo(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[hideGameInfoKey] = enabled
        }
    }

    val hideGameInfo = dataStore.data.map { prefs ->
        prefs[hideGameInfoKey] ?: PreferencesConstants.DEFAULT_HIDE_GAME_INFO
    }

    suspend fun setShowAppBarToggle(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[showAppBarToggleKey] = enabled
        }
    }

    val showAppBarToggle = dataStore.data.map { prefs ->
        prefs[showAppBarToggleKey] ?: PreferencesConstants.DEFAULT_SHOW_APP_BAR_TOGGLE
    }

    suspend fun setHideAppBar(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[hideAppBarKey] = enabled
        }
    }

    val hideAppBar = dataStore.data.map { prefs ->
        prefs[hideAppBarKey] ?: PreferencesConstants.DEFAULT_HIDE_APP_BAR
    }

    suspend fun setFullScreen(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[fullScreenKey] = enabled
        }
    }

    val fullScreen = dataStore.data.map { prefs ->
        prefs[fullScreenKey] ?: PreferencesConstants.DEFAULT_FULL_SCREEN
    }

    suspend fun setDateFormat(format: String) {
        dataStore.edit { settings ->
            settings[dateFormatKey] = format
        }
    }

    val dateFormat = dataStore.data.map { prefs ->
        prefs[dateFormatKey] ?: ""
    }

    suspend fun setSaveSelectedGameDifficultyType(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[saveSelectedGameDifficultyTypeKey] = enabled
        }
    }

    /**
     * Whether to save the last selected type and difficulty in the HomeScreen
     */
    val saveSelectedGameDifficultyType = dataStore.data.map { prefs ->
        prefs[saveSelectedGameDifficultyTypeKey]
            ?: PreferencesConstants.DEFAULT_SAVE_LAST_SELECTED_DIFF_TYPE
    }

    suspend fun setLastSelectedGameDifficultyType(
        difficulty: GameDifficulty,
        type: GameType
    ) {
        dataStore.edit { settings ->
            var difficultyAndType = when (difficulty) {
                GameDifficulty.Unspecified -> "0"
                GameDifficulty.Simple -> "1"
                GameDifficulty.Easy -> "2"
                GameDifficulty.Moderate -> "3"
                GameDifficulty.Hard -> "4"
                GameDifficulty.Challenge -> "5"
                GameDifficulty.Custom -> "6"
            }
            difficultyAndType += ";"
            difficultyAndType += when (type) {
                GameType.Unspecified -> "0"
                GameType.Default9x9 -> "1"
                GameType.Default12x12 -> "2"
                GameType.Default6x6 -> "3"
                GameType.Killer9x9 -> "4"
                GameType.Killer12x12 -> "5"
                GameType.Killer6x6 -> "6"
            }
            settings[lastSelectedGameDifficultyTypeKey] = difficultyAndType
        }
    }

    /**
     * Last selected difficulty and type. Returns Pair<GameDifficulty, GameType>
     */
    val lastSelectedGameDifficultyType = dataStore.data.map { prefs ->
        var gameDifficulty = GameDifficulty.Easy
        var gameType = GameType.Default9x9

        val key = prefs[lastSelectedGameDifficultyTypeKey] ?: ""
        if (key.isNotEmpty() && key.contains(";")) {
            gameDifficulty = when (key.substring(0, key.indexOf(";"))) {
                "0" -> GameDifficulty.Unspecified
                "1" -> GameDifficulty.Simple
                "2" -> GameDifficulty.Easy
                "3" -> GameDifficulty.Moderate
                "4" -> GameDifficulty.Hard
                "5" -> GameDifficulty.Challenge
                "6" -> GameDifficulty.Custom
                else -> GameDifficulty.Easy
            }
            gameType = when (key.substring(key.indexOf(";") + 1)) {
                "0" -> GameType.Unspecified
                "1" -> GameType.Default9x9
                "2" -> GameType.Default12x12
                "3" -> GameType.Default6x6
                "4" -> GameType.Killer9x9
                "5" -> GameType.Killer12x12
                "6" -> GameType.Killer6x6
                else -> GameType.Default9x9
            }
        }
        Pair(gameDifficulty, gameType)
    }

    suspend fun setBackupUri(uri: String) {
        dataStore.edit { settings ->
            settings[backupUriKey] = uri
        }
    }

    val backupUri = dataStore.data.map { prefs -> prefs[backupUriKey] ?: "" }

    suspend fun setAutoBackupInterval(hours: Long) {
        dataStore.edit { settings ->
            settings[autoBackupIntervalKey] = hours
        }
    }

    val autoBackupInterval = dataStore.data.map { prefs ->
        prefs[autoBackupIntervalKey] ?: PreferencesConstants.DEFAULT_AUTOBACKUP_INTERVAL
    }

    suspend fun setAutoBackupsNumber(value: Int) {
        dataStore.edit { settings ->
            settings[autoBackupsNumberKey] = value
        }
    }

    val autoBackupsNumber = dataStore.data.map { prefs ->
        prefs[autoBackupsNumberKey] ?: PreferencesConstants.DEFAULT_AUTO_BACKUPS_NUMBER
    }

    suspend fun setLastBackupDate(date: ZonedDateTime) {
        dataStore.edit {  settings ->
            settings[lastBackupDateKey] = date.toInstant().epochSecond
        }
    }

    val lastBackupDate = dataStore.data.map { prefs ->
        val date = prefs[lastBackupDateKey]
        if (date != null) {
            ZonedDateTime.ofInstant(
                Instant.ofEpochSecond(date),
                ZoneId.systemDefault()
            )
        } else {
            null
        }



    }

    val advancedHintEnabled = dataStore.data.map { settings ->
        settings[advancedHintKey] ?: PreferencesConstants.DEFAULT_ADVANCED_HINT
    }

    suspend fun setAdvancedHint(enabled: Boolean) {
        dataStore.edit { settings ->
            settings[advancedHintKey] = enabled
        }
    }

    val advancedHintSettings = dataStore.data.map { settings ->
        val fullHouse = settings[ahFullHouseKey] ?: true
        val nakedSingle = settings[ahNakedSingle] ?: true
        val hiddenSingle = settings[ahHiddenSingle] ?: true
        val checkWrongValue = settings[ahCheckWrongValue] ?: true

        HintSettings(
            fullHouse = fullHouse,
            nakedSingle = nakedSingle,
            hiddenSingle = hiddenSingle,
            checkWrongValue = checkWrongValue,
            level = HintLevel.entries.firstOrNull { it.name == settings[hintLevelKey] } ?: HintLevel.CHAINS
        )
    }

    suspend fun updateAdvancedHintSettings(ahSettings: HintSettings) {
        dataStore.edit { settings ->
            settings[hintLevelKey] = ahSettings.level.name
            settings[ahFullHouseKey] = ahSettings.fullHouse
            settings[ahNakedSingle] = ahSettings.nakedSingle
            settings[ahHiddenSingle] = ahSettings.hiddenSingle
            settings[ahCheckWrongValue] = ahSettings.checkWrongValue
        }
    }

    companion object {
        fun dateFormat(format: String): DateTimeFormatter = when (format) {
            "" -> {
                DateTimeFormatter.ofPattern(
                    DateTimeFormatterBuilder.getLocalizedDateTimePattern(
                        FormatStyle.SHORT,
                        null,
                        IsoChronology.INSTANCE,
                        Locale.getDefault()
                    )
                )
            }

            else -> {
                DateTimeFormatter.ofPattern(format, Locale.getDefault())
            }
        }
    }
}
