package com.liquid.gallery.ui

import android.graphics.*
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquid.gallery.data.decodeImage
import com.liquid.gallery.data.saveImage
import com.liquid.gallery.glass.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Filter(val name: String, val saturation: Float, val warm: Float, val contrast: Float)

private val filters = listOf(
    Filter("Оригинал", 1f, 0f, 1f),
    Filter("Яркий", 1.4f, 0f, 1.08f),
    Filter("Тёплый", 1.1f, 18f, 1f),
    Filter("Холодный", 1f, -18f, 1f),
    Filter("Плёнка", 0.8f, 10f, 0.9f),
    Filter("Ч/Б", 0f, 0f, 1.05f),
    Filter("Нуар", 0f, 0f, 1.4f),
)

/** Матрица 4×5, общая для превью и для сохранения. */
private fun matrix(filter: Filter, brightness: Float, contrast: Float, saturation: Float): FloatArray {
    val m = android.graphics.ColorMatrix().apply { setSaturation(filter.saturation * saturation) }
    val c = filter.contrast * contrast
    val t = 128f * (1 - c) + brightness * 255f
    m.postConcat(
        android.graphics.ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t + filter.warm,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t - filter.warm,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
    return m.array.copyOf()
}

private fun Bitmap.transformed(m: Matrix) = Bitmap.createBitmap(this, 0, 0, width, height, m, true)

@Composable
fun PhotoEditor(uri: Uri, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf<String?>("Открываю…") }
    var mode by remember { mutableIntStateOf(0) }
    var filter by remember { mutableIntStateOf(0) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    // Рамка кадрирования в долях от фото.
    var crop by remember { mutableStateOf(RectF(0f, 0f, 1f, 1f)) }

    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) { decodeImage(context, uri, 4096) }
        busy = null
        if (bitmap == null) { Toast.makeText(context, "Не удалось открыть фото", Toast.LENGTH_LONG).show(); onClose() }
    }

    val values = matrix(filters[filter], brightness, contrast, saturation)

    EditorScaffold(
        title = "Редактор", ambient = bitmap, busy = busy, canSave = bitmap != null, onClose = onClose,
        onSave = {
            val source = bitmap ?: return@EditorScaffold
            busy = "Сохраняю копию…"
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.Default) {
                        val x = (crop.left * source.width).toInt().coerceIn(0, source.width - 1)
                        val y = (crop.top * source.height).toInt().coerceIn(0, source.height - 1)
                        val w = (crop.width() * source.width).toInt().coerceIn(1, source.width - x)
                        val h = (crop.height() * source.height).toInt().coerceIn(1, source.height - y)
                        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        android.graphics.Canvas(out).drawBitmap(
                            source, Rect(x, y, x + w, y + h), Rect(0, 0, w, h),
                            Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(values) },
                        )
                        saveImage(context, out)
                    }
                }
                busy = null
                Toast.makeText(context, result.fold({ "Копия сохранена" }, { "Ошибка: ${it.message}" }), Toast.LENGTH_LONG).show()
                if (result.isSuccess) onClose()
            }
        },
        content = {
            bitmap?.let { image ->
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val bw = constraints.maxWidth.toFloat()
                    val bh = constraints.maxHeight.toFloat()
                    val pad = with(density) { 14.dp.toPx() }
                    val k = minOf((bw - 2 * pad) / image.width, (bh - 2 * pad) / image.height)
                    val w = image.width * k
                    val h = image.height * k
                    val origin = Offset((bw - w) / 2, (bh - h) / 2)
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(image, mode, w, h) {
                            if (mode != 0) return@pointerInput
                            var corner = 0
                            detectDragGestures(
                                onDragStart = { p ->
                                    val u = (p.x - origin.x) / w
                                    val v = (p.y - origin.y) / h
                                    corner = (if (u > crop.centerX()) 1 else 0) + (if (v > crop.centerY()) 2 else 0)
                                },
                            ) { change, drag ->
                                change.consume()
                                val r = RectF(crop)
                                val dx = drag.x / w
                                val dy = drag.y / h
                                if (corner % 2 == 0) r.left = (r.left + dx).coerceIn(0f, r.right - 0.1f)
                                else r.right = (r.right + dx).coerceIn(r.left + 0.1f, 1f)
                                if (corner < 2) r.top = (r.top + dy).coerceIn(0f, r.bottom - 0.1f)
                                else r.bottom = (r.bottom + dy).coerceIn(r.top + 0.1f, 1f)
                                crop = r
                            }
                        },
                    ) {
                        drawImage(
                            image.asImageBitmap(),
                            dstOffset = IntOffset(origin.x.toInt(), origin.y.toInt()),
                            dstSize = IntSize(w.toInt(), h.toInt()),
                            colorFilter = ColorFilter.colorMatrix(ColorMatrix(values)),
                        )
                        val tl = origin + Offset(crop.left * w, crop.top * h)
                        val size = Size(crop.width() * w, crop.height() * h)
                        val dim = Color.Black.copy(alpha = 0.6f)
                        drawRect(dim, origin, Size(w, tl.y - origin.y))
                        drawRect(dim, Offset(origin.x, tl.y + size.height), Size(w, origin.y + h - tl.y - size.height))
                        drawRect(dim, Offset(origin.x, tl.y), Size(tl.x - origin.x, size.height))
                        drawRect(dim, Offset(tl.x + size.width, tl.y), Size(origin.x + w - tl.x - size.width, size.height))
                        if (mode == 0) {
                            drawRect(Color.White, tl, size, style = Stroke(1.5.dp.toPx()))
                            for (x in 0..1) for (y in 0..1) {
                                drawCircle(Color.White, 8.dp.toPx(), tl + Offset(x * size.width, y * size.height))
                            }
                        }
                    }
                }
            }
        },
        panel = { backdrop ->
            when (mode) {
                0 -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassIcon(backdrop, Icons.Rotate, "Повернуть", onMedia = true) {
                        bitmap = bitmap?.transformed(Matrix().apply { postRotate(90f) })
                        crop = RectF(0f, 0f, 1f, 1f)
                    }
                    GlassIcon(backdrop, Icons.Flip, "Отразить", onMedia = true) {
                        bitmap = bitmap?.transformed(Matrix().apply { postScale(-1f, 1f) })
                        crop = RectF(1f - crop.right, crop.top, 1f - crop.left, crop.bottom)
                    }
                    GlassIcon(backdrop, Icons.Undo, "Сбросить рамку", onMedia = true) { crop = RectF(0f, 0f, 1f, 1f) }
                }
                1 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    filters.forEachIndexed { i, f -> Chip(f.name, filter == i) { filter = i } }
                }
                else -> {
                    Label("Яркость", size = 12.sp, color = Color.White)
                    LiquidSlider({ brightness }, { brightness = it }, -0.3f..0.3f, 0.001f, backdrop)
                    Label("Контраст", size = 12.sp, color = Color.White)
                    LiquidSlider({ contrast }, { contrast = it }, 0.6f..1.5f, 0.001f, backdrop)
                    Label("Насыщенность", size = 12.sp, color = Color.White)
                    LiquidSlider({ saturation }, { saturation = it }, 0f..2f, 0.001f, backdrop)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Кадр", "Фильтры", "Свет").forEachIndexed { i, name -> Chip(name, mode == i) { mode = i } }
            }
        },
    )
}
