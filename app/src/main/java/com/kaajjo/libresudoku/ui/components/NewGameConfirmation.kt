package com.kaajjo.libresudoku.ui.components

import android.content.res.Configuration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.domain.usecase.WinStreak
import com.kaajjo.libresudoku.ui.theme.LibreSudokuTheme
import kotlinx.coroutines.flow.Flow

@Composable
internal fun NewGameConfirmation(
    streak: Flow<WinStreak>,
    onStart: () -> Unit,
    onDismiss: () -> Unit
) {
    val state by streak.collectAsStateWithLifecycle(initialValue = null)
    val history = state ?: return
    if (history.hasActiveGame) {
        NewGameDialog(history.current, onStart, onDismiss)
    } else {
        LaunchedEffect(Unit) { onStart() }
    }
}

@Composable
private fun NewGameDialog(wins: Int, onStart: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        title = { Text(stringResource(R.string.dialog_new_game_title)) },
        text = {
            Text(
                if (wins > 0) pluralStringResource(R.plurals.dialog_new_game_streak, wins, wins)
                else stringResource(R.string.dialog_new_game_text)
            )
        },
        confirmButton = {
            TextButton(onClick = onStart) { Text(stringResource(R.string.dialog_new_game_positive)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        onDismissRequest = onDismiss
    )
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NewGameDialogPreview() {
    LibreSudokuTheme { NewGameDialog(wins = 0, onStart = {}, onDismiss = {}) }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StreakWarningPreview() {
    LibreSudokuTheme { NewGameDialog(wins = 10, onStart = {}, onDismiss = {}) }
}
