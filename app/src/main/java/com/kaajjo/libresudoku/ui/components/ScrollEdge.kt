package com.kaajjo.libresudoku.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun transparentTopBarColors() = TopAppBarDefaults.topAppBarColors(
    containerColor = Color.Transparent,
    scrolledContainerColor = Color.Transparent
)

@Composable
internal fun Modifier.scrollUnderTopBar(
    padding: PaddingValues,
    state: ScrollState = rememberScrollState()
): Modifier {
    return softScrollEdge(state, padding)
        .verticalScroll(state)
        .padding(top = padding.calculateTopPadding())
}

@Composable
internal fun Modifier.softScrollEdge(state: ScrollableState, padding: PaddingValues): Modifier {
    val direction = LocalLayoutDirection.current
    val top = padding.calculateTopPadding()
    val background = MaterialTheme.colorScheme.background
    val blur = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ProgressiveBlur() else null
    }
    // Only the top inset scrolls with the content so it can slide under the app bar.
    return padding(
        start = padding.calculateStartPadding(direction),
        end = padding.calculateEndPadding(direction),
        bottom = padding.calculateBottomPadding()
    ).then(remember(state, top, background) { Modifier.drawScrollEdge(state, top, background, blur) })
}

private fun Modifier.drawScrollEdge(
    scroll: ScrollableState,
    height: Dp,
    surface: Color,
    effect: ProgressiveBlur?
) = drawWithCache {
    val strip = IntSize(
        width = size.width.roundToInt(),
        height = (height + 14.dp).roundToPx().coerceAtMost(size.height.roundToInt())
    )
    if (!scroll.canScrollBackward || height <= 0.dp || strip.width == 0 || strip.height == 0) {
        return@drawWithCache onDrawWithContent { drawContent() }
    }

    val blur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && effect != null) {
        obtainGraphicsLayer().apply {
            clip = true
            renderEffect = effect.create(strip, density).asComposeRenderEffect()
        }
    } else null
    val source = if (blur != null) obtainGraphicsLayer() else null
    val fade = Brush.verticalGradient(
        0f to surface.copy(alpha = if (blur != null) .84f else .98f),
        .55f to surface.copy(alpha = if (blur != null) .78f else .97f),
        .72f to surface.copy(alpha = if (blur != null) .7f else .94f),
        .82f to surface.copy(alpha = if (blur != null) .42f else .66f),
        .94f to surface.copy(alpha = .07f),
        1f to surface.copy(alpha = 0f),
        endY = strip.height.toFloat(),
    )

    onDrawWithContent {
        if (blur != null && source != null) {
            source.record { this@onDrawWithContent.drawContent() }
            blur.record(size = strip) { drawLayer(source) }
            clipRect(top = strip.height.toFloat()) { drawLayer(source) }
            drawLayer(blur)
        } else {
            drawContent()
        }
        drawRect(fade, size = strip.toSize())
    }
}

// TODO: Replace ProgressiveBlur and BlurShader with BlurRadiusSpec.verticalGradient after upgrading to Compose UI 1.13+.
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ProgressiveBlur {
    private val horizontal by lazy { RuntimeShader(BlurShader) }
    private val vertical by lazy { RuntimeShader(BlurShader) }

    fun create(strip: IntSize, density: Float): RenderEffect {
        fun RuntimeShader.pass(x: Float, y: Float): RenderEffect {
            setFloatUniform("bounds", strip.width.toFloat(), strip.height.toFloat())
            setFloatUniform("direction", x, y)
            return RenderEffect.createRuntimeShaderEffect(this, "content")
        }
        return RenderEffect.createChainEffect(vertical.pass(0f, density), horizontal.pass(density, 0f))
    }
}

private const val BlurShader = """
    uniform shader content;
    uniform float2 bounds;
    uniform float2 direction;

    float radius(float t) {
        if (t < 0.52) return mix(12.0, 10.0, t / 0.52);
        if (t < 0.72) return mix(10.0, 7.0, (t - 0.52) / 0.20);
        if (t < 0.86) return mix(7.0, 2.0, (t - 0.72) / 0.14);
        if (t < 0.96) return mix(2.0, 0.25, (t - 0.86) / 0.10);
        return mix(0.25, 0.0, (t - 0.96) / 0.04);
    }

    half4 main(float2 p) {
        float2 delta = direction * radius(p.y / bounds.y) / 8.0;
        half4 color = half4(0.0);
        float total = 0.0;
        for (int i = -8; i <= 8; ++i) {
            float weight = exp(-0.03125 * float(i * i));
            float2 samplePos = clamp(p + float(i) * delta, float2(0.5), bounds - 0.5);
            color += content.eval(samplePos) * weight;
            total += weight;
        }
        return color / total;
    }
"""
