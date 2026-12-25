package com.liquid.gallery.glass

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule

val Accent = Color(0xFF0A84FF)

@Composable
fun contentColor(onMedia: Boolean = false) =
    if (onMedia || isSystemInDarkTheme()) Color.White else Color(0xFF111114)

@Composable
fun screenColor() = if (isSystemInDarkTheme()) Color.Black else Color(0xFFF7F7FA)

/**
 * Жидкое стекло. clear = прозрачное, как у плеера: почти без размытия, только преломление.
 * Преломление работает с Android 13, на 11 и 12 остаётся матовое стекло или заливка.
 */
@Composable
fun Modifier.glass(
    backdrop: Backdrop,
    shape: Shape = Capsule(),
    clear: Boolean = false,
    onMedia: Boolean = false,
    tint: Color = Color.Unspecified,
    liquid: Boolean = false,
): Modifier {
    val highlight = rememberHighlight()
    val dark = onMedia || isSystemInDarkTheme()
    val surface = when {
        tint != Color.Unspecified -> tint
        clear -> Color.Black.copy(alpha = 0.18f)
        dark -> Color(0xFF1C1C1E).copy(alpha = if (Build.VERSION.SDK_INT >= 31) 0.36f else 0.85f)
        else -> Color.White.copy(alpha = if (Build.VERSION.SDK_INT >= 31) 0.50f else 0.92f)
    }
    val drawn = drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur((if (clear) 1.5f else 6f).dp.toPx())
            lens((if (clear) 18f else 16f).dp.toPx(), (if (clear) 36f else 28f).dp.toPx())
        },
        layerBlock = if (liquid) { { liquidTransform(highlight) } } else null,
        onDrawSurface = { drawRect(surface) },
    )
    return if (liquid) drawn.then(highlight.modifier).then(highlight.gestureModifier) else drawn
}

@Composable
fun GlassIcon(
    backdrop: Backdrop,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    clear: Boolean = false,
    onMedia: Boolean = false,
    color: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(size).glass(backdrop, clear = clear, onMedia = onMedia, liquid = true)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, if (color != Color.Unspecified) color else contentColor(onMedia), size * 0.5f)
    }
}

@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 16.sp,
    color: Color = contentColor(),
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(text, modifier, TextStyle(color = color, fontSize = size, fontWeight = weight, textAlign = align), overflow = TextOverflow.Ellipsis, maxLines = maxLines)
}
