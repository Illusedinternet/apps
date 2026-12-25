package com.liquid.gallery.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.liquid.gallery.glass.glass
import com.liquid.gallery.glass.screenColor
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Меню-капля по образцу menu.js из millkivey/liquid-glass: это один кусок стекла.
 * Капля выходит из кнопки, на миг провисает, разрастается в меню и так же уходит обратно.
 * Пружины взяты оттуда: наружу 21.6 рад/с с затуханием 0.8, обратно 12.75 и 0.83.
 */
@Composable
fun DropMenu(
    open: Boolean,
    anchor: Rect,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open) progress.animateTo(1f, spring(0.8f, 466f)) else progress.animateTo(0f, spring(0.9f, 260f))
    }
    if (!open && progress.value < 0.01f) return
    val density = LocalDensity.current
    var height by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } })
        val p = progress.value
        val q = p.coerceIn(0f, 1f)
        val menuWidth = with(density) { 260.dp.toPx() }
        val menuHeight = if (height > 0f) height else with(density) { 300.dp.toPx() }
        val small = anchor.height.takeIf { it > 0f } ?: with(density) { 38.dp.toPx() }
        // Ширина отстаёт от высоты: по дороге кусок вытянут как капля.
        val width = lerp(small, menuWidth, q.pow(1.5f)) + (p - q) * menuWidth * 0.5f
        val tall = lerp(small, menuHeight, q) + (p - q) * menuHeight * 0.5f
        val right = lerp(anchor.right, anchor.right.coerceAtLeast(menuWidth + with(density) { 12.dp.toPx() }), q)
        val hang = sin(PI.toFloat() * q) * with(density) { 34.dp.toPx() }
        val top = lerp(anchor.top, anchor.bottom + with(density) { 6.dp.toPx() }, q) + hang
        val corner = with(density) { lerp(small / 2, 28.dp.toPx(), q).toDp() }

        Box(
            Modifier
                .offset { IntOffset((right - width).roundToInt(), top.roundToInt()) }
                .size(with(density) { width.coerceAtLeast(1f).toDp() }, with(density) { tall.coerceAtLeast(1f).toDp() })
                .glass(backdrop, RoundedCornerShape(corner), tint = screenColor().copy(alpha = 0.66f))
                .clipToBounds(),
        ) {
            Column(
                Modifier.wrapContentSize(unbounded = true, align = androidx.compose.ui.Alignment.TopStart)
                    .width(260.dp)
                    .graphicsLayer { alpha = ((q - 0.45f) / 0.55f).coerceIn(0f, 1f) }
                    .onSizeChangedCompat { height = it.toFloat() }
                    .padding(vertical = 8.dp),
                content = content,
            )
        }
    }
}

private fun Modifier.onSizeChangedCompat(block: (Int) -> Unit) =
    this.then(Modifier.onSizeChanged { block(it.height) })
