package com.kaajjo.libresudoku.ui.components.qrcode

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.kaajjo.libresudoku.core.sharing.PuzzleShareCodec
import com.kaajjo.libresudoku.core.utils.GameState
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.core.utils.SudokuUtils
import com.kaajjo.libresudoku.ui.sharing.puzzleLinkFromText
import io.nayuki.qrcodegen.QrCode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PuzzleQrRendererTest {
    @Test
    fun killerWith102AnnotatedCellsSurvivesScanningAndImport() {
        // 12x12 seed 11 from the rating corpus, with pairs of horizontal cells as cages
        val original = "libresudoku://p/1/k12/qACkCQCAOAGACACsCEKACASAaACAOwCACACACAWMCACACAeACACACAmASAWACACYKAuc" +
            "CACACICACAWACACACACACACgCMCYGoaACACACICwCAqAyACACACMmECACACAeACACACAGoCMCACIRs4dTQ"
        val board = PuzzleShareCodec.decode(original).board
        val cells = SudokuParser().parseBoard(board.initialBoard, board.type)
        val notes = SudokuUtils().computeNotes(cells, board.type)
        val link = PuzzleShareCodec.encode(board, GameState(cells, notes))
        assertEquals(376, link.length)
        val bitmap = PuzzleQrRenderer.render(link, Color(0xFF6750A4))
        assertEquals(link, decode(bitmap))
        val scanned = decode(Bitmap.createScaledBitmap(bitmap, 360, 360, true))
        val imported = PuzzleShareCodec.decode(puzzleLinkFromText(scanned))
        assertEquals(board, imported.board)
        assertEquals(notes, imported.progress?.notes)
    }

    @Test
    fun styledCodesScanAtExportAndDisplaySizes() {
        val samples = listOf(
            Triple("c6", 30, Color(0xFF6750A4)),
            Triple("c9", 60, Color.White),
            Triple("c12", 102, Color.Black),
            Triple("k6", 64, Color(0xFFD0BCFF)),
            Triple("k9", 127, Color.Yellow),
            Triple("k12", 211, Color(0xFF90F1CC))
        )
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val random = Random(148)
        for ((type, length, accent) in samples) {
            val uri = buildString {
                append("libresudoku://p/1/$type/")
                repeat(length) { append(alphabet.random(random)) }
            }
            val bitmap = PuzzleQrRenderer.render(uri, accent)
            assertEquals(type, uri, decode(bitmap))
            val scaled = Bitmap.createScaledBitmap(bitmap, 360, 360, true)
            assertEquals(type, uri, decode(scaled))
        }
    }

    @Test
    fun everyModuleCenterAndQuietZoneMatchTheEncodedGrid() {
        val uri = "libresudoku://p/1/c6/YQAgAAFjAAUxNRAAQFMGEwAA1SYr8w"
        val qr = QrCode.encodeText(uri, QrCode.Ecc.MEDIUM)
        val bitmap = PuzzleQrRenderer.render(uri, Color(0xFFFFEB3B))
        val scale = bitmap.width / (qr.size + 8)
        for (row in -4 until qr.size + 4) {
            for (col in -4 until qr.size + 4) {
                val color = bitmap.getPixel((col + 4) * scale + scale / 2, (row + 4) * scale + scale / 2)
                assertEquals("($col,$row)", qr.getModule(col, row), color != Color.White.toArgb())
            }
        }
    }

    private fun decode(bitmap: Bitmap): String {
        val width = bitmap.width
        val pixels = IntArray(width * bitmap.height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, bitmap.height)
        val source = RGBLuminanceSource(width, bitmap.height, pixels)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }
}
