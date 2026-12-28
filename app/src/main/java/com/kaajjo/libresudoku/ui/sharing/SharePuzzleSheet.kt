package com.kaajjo.libresudoku.ui.sharing

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.sharing.PuzzleCheckLimitException
import com.kaajjo.libresudoku.core.sharing.PuzzleShareCodec
import com.kaajjo.libresudoku.core.utils.GameState
import com.kaajjo.libresudoku.data.database.model.SudokuBoard
import com.kaajjo.libresudoku.ui.components.AnimatedIconFilterChip
import com.kaajjo.libresudoku.ui.components.qrcode.PuzzleQrRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private data class SharedQr(val link: String, val bitmap: Bitmap)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharePuzzleSheet(board: SudokuBoard, current: GameState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val clipboard = LocalClipboardManager.current
    var shareCurrent by rememberSaveable(board.uid) { mutableStateOf(false) }
    val progress = current.takeIf { shareCurrent }
    var qr by remember(board, progress, accent) { mutableStateOf<SharedQr?>(null) }
    var error by remember(board, progress, accent) { mutableStateOf<Int?>(null) }
    var output by rememberSaveable { mutableStateOf<Uri?>(null) }
    val savePng = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { output = it }

    LaunchedEffect(board, progress, accent) {
        try {
            qr = withContext(Dispatchers.Default) {
                val link = PuzzleShareCodec.encode(board, progress) { ensureActive() }
                SharedQr(link, PuzzleQrRenderer.render(link, accent))
            }
        } catch (e: PuzzleCheckLimitException) {
            error = R.string.puzzle_check_limit
        } catch (e: IllegalArgumentException) {
            error = R.string.qr_export_failed
        }
    }

    LaunchedEffect(output, qr) {
        val uri = output ?: return@LaunchedEffect
        val bitmap = qr?.bitmap ?: return@LaunchedEffect
        val saved = saveQr(context, uri, bitmap)
        output = null
        Toast.makeText(context, if (saved) R.string.qr_saved else R.string.qr_save_failed, Toast.LENGTH_SHORT).show()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.share_qr_code), style = MaterialTheme.typography.headlineSmall)
            PuzzleDetails(board)
            val shared = qr
            val failure = error
            Surface(
                modifier = Modifier
                    .padding(vertical = 16.dp)
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = MaterialTheme.shapes.extraLarge,
                color = if (failure == null) Color.White else MaterialTheme.colorScheme.errorContainer
            ) {
                if (failure != null) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(failure),
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            textAlign = TextAlign.Center
                        )
                    }
                } else if (shared == null) {
                    Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    Image(
                        bitmap = shared.bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.share_qr_code),
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedIconFilterChip(
                    selected = !shareCurrent,
                    label = stringResource(R.string.qr_original),
                    onClick = { if (output == null) shareCurrent = false }
                )
                AnimatedIconFilterChip(
                    selected = shareCurrent,
                    label = stringResource(R.string.saved_game_current),
                    onClick = { if (output == null) shareCurrent = true }
                )
            }
            Text(
                text = stringResource(
                    if (shareCurrent) R.string.qr_current_description else R.string.qr_original_description
                ),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                QrAction(Modifier.weight(1f), Icons.Rounded.Share, R.string.qr_share_link, shared != null) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shared?.link)
                    }
                    context.startActivity(Intent.createChooser(intent, null))
                }
                QrAction(Modifier.weight(1f), Icons.Rounded.ContentCopy, R.string.qr_copy_link, shared != null) {
                    clipboard.setText(AnnotatedString(shared?.link ?: return@QrAction))
                    if (Build.VERSION.SDK_INT < 33) {
                        Toast.makeText(context, R.string.export_string_state_copied, Toast.LENGTH_SHORT).show()
                    }
                }
                QrAction(Modifier.weight(1f), Icons.Rounded.Download, R.string.qr_save_png, shared != null && output == null) {
                    val suffix = if (shareCurrent) "-current" else ""
                    savePng.launch("LibreSudoku-${board.type.size}x${board.type.size}$suffix.png")
                }
            }
        }
    }
}

@Composable
internal fun PuzzleDetails(board: SudokuBoard) {
    Text(
        text = stringResource(board.type.resName) + "  ·  " + stringResource(board.difficulty.resName),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun QrAction(modifier: Modifier, icon: ImageVector, label: Int, enabled: Boolean, onClick: () -> Unit) {
    val title = stringResource(label)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(icon, contentDescription = title)
        }
        Text(
            text = title,
            modifier = Modifier.clearAndSetSemantics {},
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center
        )
    }
}

private suspend fun saveQr(context: Context, uri: Uri, bitmap: Bitmap): Boolean = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        } == true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
