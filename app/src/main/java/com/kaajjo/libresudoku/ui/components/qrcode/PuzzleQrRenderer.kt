package com.kaajjo.libresudoku.ui.components.qrcode

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.nayuki.qrcodegen.QrCode

object PuzzleQrRenderer {
    private const val QUIET_ZONE = 4
    private const val TARGET_PIXELS = 1024

    fun render(uri: String, accent: Color): Bitmap {
        val qr = QrCode.encodeText(uri, QrCode.Ecc.MEDIUM)
        val modules = qr.size + QUIET_ZONE * 2
        val scale = TARGET_PIXELS / modules
        val pixels = modules * scale
        val bitmap = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.White.toArgb())
        canvas.scale(scale.toFloat(), scale.toFloat())
        canvas.translate(QUIET_ZONE.toFloat(), QUIET_ZONE.toFloat())

        val accentInk = darkAccent(accent)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = ColorUtils.blendARGB(accentInk, Color.Black.toArgb(), 0.4f)
        canvas.drawModules(qr, paint)

        paint.color = accentInk
        val farEdge = qr.size - 7f
        canvas.drawFinder(0f, 0f, paint)
        canvas.drawFinder(farEdge, 0f, paint)
        canvas.drawFinder(0f, farEdge, paint)
        return bitmap
    }

    // Keep the theme hue even when dark mode supplies a very pale primary color
    private fun darkAccent(accent: Color): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(accent.toArgb(), hsl)
        hsl[2] = hsl[2].coerceAtMost(0.42f)
        while (ColorUtils.calculateLuminance(ColorUtils.HSLToColor(hsl)) > 0.1) {
            hsl[2] -= 0.02f
        }
        return ColorUtils.HSLToColor(hsl)
    }

    private fun Canvas.drawFinder(x: Float, y: Float, paint: Paint) {
        val ink = paint.color
        // Larger outer radii shift the corners detected by some QR readers
        drawRoundRect(x, y, x + 7, y + 7, 0.8f, 0.8f, paint)
        paint.color = Color.White.toArgb()
        drawRoundRect(x + 1, y + 1, x + 6, y + 6, 0.65f, 0.65f, paint)
        paint.color = ink
        drawRoundRect(x + 2, y + 2, x + 5, y + 5, 1f, 1f, paint)
    }

    private fun Canvas.drawModules(qr: QrCode, paint: Paint) {
        val alignment = alignmentBands(qr)
        val path = Path()
        val radii = FloatArray(8)
        val far = qr.size - 7
        for (row in 0 until qr.size) {
            for (col in 0 until qr.size) {
                if (row < 7 && (col < 7 || col >= far) || col < 7 && row >= far) continue

                val x = col.toFloat()
                val y = row.toFloat()
                val dark = qr.getModule(col, row)
                // Leave timing, alignment, format and version information square
                if (col == 6 || row == 6 || alignment[col] && alignment[row] ||
                    col < 9 && row < 9 ||
                    col < 9 && row >= qr.size - 11 ||
                    row < 9 && col >= qr.size - 11
                ) {
                    if (dark) drawRect(x, y, x + 1, y + 1, paint)
                    continue
                }

                val top = qr.getModule(col, row - 1)
                val right = qr.getModule(col + 1, row)
                val bottom = qr.getModule(col, row + 1)
                val left = qr.getModule(col - 1, row)

                // Round exposed dark corners and soften the inside of a bend on the light side
                fun radius(a: Boolean, b: Boolean, dx: Int, dy: Int): Float = when {
                    dark && !a && !b -> 0.48f
                    !dark && a && b && qr.getModule(col + dx, row + dy) -> 0.28f
                    else -> 0f
                }

                radii[0] = radius(top, left, -1, -1)
                radii[2] = radius(top, right, 1, -1)
                radii[4] = radius(bottom, right, 1, 1)
                radii[6] = radius(bottom, left, -1, 1)
                if (radii[0] + radii[2] + radii[4] + radii[6] == 0f) {
                    if (dark) drawRect(x, y, x + 1, y + 1, paint)
                    continue
                }
                for (i in 0..6 step 2) radii[i + 1] = radii[i]

                path.rewind()
                if (!dark) path.addRect(x, y, x + 1, y + 1, Path.Direction.CCW)
                path.addRoundRect(x, y, x + 1, y + 1, radii, Path.Direction.CW)
                drawPath(path, paint)
            }
        }
    }

    // Alignment markers are 5x5 squares at intersections of these bands
    private fun alignmentBands(qr: QrCode): BooleanArray {
        val bands = BooleanArray(qr.size)
        if (qr.version == 1) return bands
        val intervals = qr.version / 7 + 1
        // Even spacing from the far edge, with the QR version 32 exception
        val step = if (qr.version == 32) 26 else 2 * ((qr.size - 13 + 2 * intervals - 1) / (2 * intervals))
        bands.fill(true, 4, 9)
        repeat(intervals) {
            val center = qr.size - 7 - it * step
            bands.fill(true, center - 2, center + 3)
        }
        return bands
    }
}
