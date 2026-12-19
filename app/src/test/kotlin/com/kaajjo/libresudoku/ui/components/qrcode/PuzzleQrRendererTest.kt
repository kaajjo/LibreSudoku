package com.kaajjo.libresudoku.ui.components.qrcode

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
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
