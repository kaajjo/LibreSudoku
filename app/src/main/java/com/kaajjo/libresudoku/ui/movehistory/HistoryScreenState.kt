package com.kaajjo.libresudoku.ui.movehistory

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.setValue
import com.kaajjo.libresudoku.core.history.HistoryTree
import kotlinx.coroutines.delay

/**
 * Browsing state shared by active games and read-only replays
 *
 * @param initialId move to preview on entry
 * @property selectedId move shown in the inspector
 * @property pinnedId first move in a comparison, or null outside comparison mode
 * @property zoomedId board initially enlarged in the preview dialog
 * @property overlay visible menu or dialog
 * @property playing whether playback controls the selection
 */
@Stable
internal class HistoryScreenState(initialId: Int) {
    /**
     * Mutually exclusive overlays that leave the played position unchanged
     */
    enum class Overlay {
        /**
         * Actions for the selected branch
         */
        MENU,

        /**
         * Browse moves by branch, bookmark or applied hint
         */
        LIST,

        /**
         * Name, rename or remove a bookmark
         */
        BOOKMARK,

        /**
         * Confirm deletion of an inactive branch
         */
        DELETE,

        /**
         * Inspect a larger board and individual cell changes
         */
        PREVIEW
    }

    var selectedId by mutableIntStateOf(initialId)
        private set
    var pinnedId by mutableStateOf<Int?>(null)
        private set
    var zoomedId by mutableIntStateOf(initialId)
        private set
    var overlay by mutableStateOf<Overlay?>(null)
        private set
    var playing by mutableStateOf(false)
        private set

    /**
     * Stops playback and previews a move without resuming the game there
     *
     * @param id move to inspect
     */
    fun select(id: Int) {
        playing = false
        selectedId = id
    }

    /**
     * Pins the selected move or returns to the single-board inspector
     */
    fun toggleComparison() {
        playing = false
        pinnedId = if (pinnedId == null) selectedId else null
    }

    /**
     * Pauses playback before opening a menu or dialog
     *
     * @param target overlay to display
     * @param boardId move to enlarge when comparing two positions
     */
    fun show(target: Overlay, boardId: Int = selectedId) {
        playing = false
        if (target == Overlay.PREVIEW) zoomedId = boardId
        overlay = target
    }

    /**
     * Closes the current overlay while retaining the preview
     */
    fun dismiss() {
        overlay = null
    }

    /**
     * Stops playback or comparison before leaving the move viewer
     *
     * @param onClose called when no local interaction remains active
     */
    fun back(onClose: () -> Unit) {
        when {
            overlay != null -> dismiss()
            playing -> playing = false
            pinnedId != null -> pinnedId = null
            else -> onClose()
        }
    }

    /**
     * Requests playback or pauses at the current preview
     */
    fun togglePlayback() {
        playing = !playing
    }

    /**
     * Follows redo choices from the selection or replays the path to a selected leaf
     *
     * @param tree snapshot to traverse without changing the played position
     */
    suspend fun replay(tree: HistoryTree) {
        if (!playing) return
        val node = tree.nodes.getValue(selectedId)
        val path = if (node.preferredChild == null) {
            tree.pathTo(selectedId).asSequence()
        } else {
            generateSequence(selectedId) { tree.nodes.getValue(it).preferredChild }
        }
        for (id in path) {
            if (!playing) return
            selectedId = id
            delay(700)
        }
        playing = false
    }

    companion object {
        /**
         * Restores the selection and dialogs without restarting playback or reopening the menu
         */
        val Saver = mapSaver(
            save = { state: HistoryScreenState ->
                mapOf(
                    "selected" to state.selectedId,
                    "pinned" to state.pinnedId,
                    "zoomed" to state.zoomedId,
                    "overlay" to state.overlay?.takeUnless { it == Overlay.MENU }?.name
                )
            },
            restore = { saved ->
                HistoryScreenState(saved.getValue("selected") as Int).apply {
                    pinnedId = saved["pinned"] as Int?
                    zoomedId = saved.getValue("zoomed") as Int
                    overlay = (saved["overlay"] as String?)?.let(Overlay::valueOf)
                }
            }
        )
    }
}
