package com.kaajjo.libresudoku.ui.game

import com.kaajjo.libresudoku.core.history.HistoryUpdate
import com.kaajjo.libresudoku.domain.model.GameSnapshot
import com.kaajjo.libresudoku.domain.usecase.SaveGameUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Saves one game's snapshots in order and carries failed history writes into the next save
 *
 * @param scope lifetime of the game ViewModel
 * @param saveGame writer for the board and its history
 * @param onFailure reports a failed write to the game screen
 */
internal class GameSaveQueue(
    scope: CoroutineScope,
    saveGame: SaveGameUseCase,
    onFailure: () -> Unit
) {
    /**
     * A snapshot and the signal awaited before leaving the game
     *
     * @property snapshot position captured at enqueue time
     * @property completed completion of this attempt, including failures
     */
    private data class Request(
        val snapshot: GameSnapshot,
        val completed: CompletableDeferred<Unit> = CompletableDeferred()
    )

    private val requests = Channel<Request>(Channel.UNLIMITED)

    init {
        scope.launch {
            var pending: HistoryUpdate? = null
            for ((snapshot, completed) in requests) {
                val changes = pending?.followedBy(snapshot.history) ?: snapshot.history
                try {
                    saveGame(snapshot.copy(history = changes))
                    pending = null
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    pending = changes
                    onFailure()
                } finally {
                    completed.complete(Unit)
                }
            }
        }
    }

    /**
     * Adds a snapshot after all earlier requests from this game
     *
     * @param snapshot current board, counters and history changes
     * @return signal completed after the write attempt
     */
    fun enqueue(snapshot: GameSnapshot): Deferred<Unit> {
        val request = Request(snapshot)
        requests.trySend(request).getOrThrow()
        return request.completed
    }
}
