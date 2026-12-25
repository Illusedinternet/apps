package com.liquid.gallery.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Жидкое нажатие по образцу LiquidButton из AndroidLiquidGlass: кнопка набухает,
 * тянется за пальцем и пружинит назад. Здесь она идёт за пальцем заметнее, чем в оригинале.
 */
fun GraphicsLayerScope.liquidTransform(highlight: InteractiveHighlight) {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) return
    val scale = lerp(1f, 1f + 5.dp.toPx() / height, highlight.pressProgress)
    val reach = size.minDimension.coerceAtMost(56.dp.toPx())
    val offset = highlight.offset
    translationX = reach * tanh(0.35f * offset.x / reach)
    translationY = reach * tanh(0.35f * offset.y / reach)
    val stretch = 10.dp.toPx() / height
    val angle = atan2(offset.y, offset.x)
    scaleX = scale + stretch * abs(cos(angle) * offset.x / size.maxDimension).coerceAtMost(1f) *
        (width / height).coerceAtMost(1f)
    scaleY = scale + stretch * abs(sin(angle) * offset.y / size.maxDimension).coerceAtMost(1f) *
        (height / width).coerceAtMost(1f)
}

@Composable
fun rememberHighlight(): InteractiveHighlight {
    val scope = rememberCoroutineScope()
    return remember(scope) { InteractiveHighlight(animationScope = scope) }
}

/** То же поведение для кнопок без стекла. */
@Composable
fun Modifier.liquid(): Modifier {
    val highlight = rememberHighlight()
    return graphicsLayer { liquidTransform(highlight) }.then(highlight.gestureModifier)
}
