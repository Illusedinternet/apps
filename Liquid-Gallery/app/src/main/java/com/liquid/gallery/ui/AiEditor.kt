package com.liquid.gallery.ui

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquid.gallery.ai.Lama
import com.liquid.gallery.ai.Pollinations
import com.liquid.gallery.data.decodeImage
import com.liquid.gallery.data.saveImage
import com.liquid.gallery.glass.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Мазок в координатах фото: ширина и точки. */
private class Brush(val width: Float, val points: List<Offset>)

private fun videoFrame(context: Context, uri: Uri, ms: Long): Bitmap? = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        retriever.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
            ?.copy(Bitmap.Config.ARGB_8888, false)
    } finally {
        retriever.release()
    }
}.getOrNull()

private fun maskOf(image: Bitmap, strokes: List<Brush>): Bitmap {
    val mask = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(mask)
    val paint = Paint().apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (s in strokes) {
        paint.strokeWidth = s.width
        val path = Path().apply {
            moveTo(s.points[0].x, s.points[0].y)
            lineTo(s.points[0].x + 0.1f, s.points[0].y)
            s.points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        canvas.drawPath(path, paint)
    }
    return mask
}

@Composable
fun AiEditor(uri: Uri, videoFrameMs: Long?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("ai", Context.MODE_PRIVATE) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var history by remember { mutableStateOf(emptyList<Bitmap>()) }
    var busy by remember { mutableStateOf<String?>("Открываю…") }
    var mode by remember { mutableIntStateOf(0) }
    var strokes by remember { mutableStateOf(emptyList<Brush>()) }
    var current by remember { mutableStateOf<Brush?>(null) }
    var brush by remember { mutableFloatStateOf(0.05f) }
    var prompt by remember { mutableStateOf("") }
    var key by remember { mutableStateOf(prefs.getString("pollinations", "").orEmpty()) }

    var time by remember { mutableFloatStateOf(0f) }
    var erasing by remember { mutableStateOf(false) }
    var burstDots by remember { mutableStateOf(emptyList<Dot>()) }
    var burst by remember { mutableFloatStateOf(1f) }
    val liveDots = remember(strokes) { strokes.flatMap { dotsAlong(it.points, it.width) } }
    val alive = strokes.isNotEmpty() || current != null || burstDots.isNotEmpty()
    LaunchedEffect(alive) {
        while (alive) withFrameNanos { time = (it % 1_000_000_000_000L) / 1e9f }
    }
    LaunchedEffect(burstDots) {
        if (burstDots.isNotEmpty()) {
            val start = withFrameNanos { it }
            while (burst < 1f) withFrameNanos { burst = ((it - start) / 9e8f).coerceAtMost(1f) }
            burstDots = emptyList()
        }
    }

    LaunchedEffect(uri) {
        image = withContext(Dispatchers.IO) {
            if (videoFrameMs != null) videoFrame(context, uri, videoFrameMs) else decodeImage(context, uri)
        }
        busy = null
        if (image == null) { Toast.makeText(context, "Не удалось открыть", Toast.LENGTH_LONG).show(); onClose() }
    }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun run(label: String, work: suspend (Bitmap) -> Bitmap) {
        val source = image ?: return
        busy = label
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { work(source) } }
                .onSuccess {
                    history = (history + source).takeLast(3)
                    image = it
                    // Точки разлетаются с того места, где стирали.
                    if (erasing) { burst = 0f; burstDots = liveDots }
                    strokes = emptyList()
                }
                .onFailure { toast(it.message ?: "Не получилось") }
            busy = null
            erasing = false
        }
    }

    EditorScaffold(
        title = "ИИ-редактор", ambient = image, busy = busy, canSave = history.isNotEmpty(), onClose = onClose,
        onSave = {
            val result = image ?: return@EditorScaffold
            busy = "Сохраняю копию…"
            scope.launch {
                val saved = runCatching { withContext(Dispatchers.IO) { saveImage(context, result) } }
                busy = null
                toast(if (saved.isSuccess) "Копия сохранена" else "Не удалось сохранить")
                if (saved.isSuccess) onClose()
            }
        },
        content = {
            image?.let { bitmap ->
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val k = minOf(constraints.maxWidth.toFloat() / bitmap.width, constraints.maxHeight.toFloat() / bitmap.height)
                    val w = bitmap.width * k
                    val h = bitmap.height * k
                    val origin = Offset((constraints.maxWidth - w) / 2, (constraints.maxHeight - h) / 2)
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(bitmap, mode, w, h) {
                            if (mode != 0) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val width = brush * maxOf(bitmap.width, bitmap.height)
                                var points = listOf((down.position - origin) / k)
                                current = Brush(width, points)
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    points = points + (change.position - origin) / k
                                    current = Brush(width, points)
                                    change.consume()
                                }
                                strokes = strokes + Brush(width, points)
                                current = null
                            }
                        },
                    ) {
                        drawImage(
                            bitmap.asImageBitmap(),
                            dstOffset = IntOffset(origin.x.toInt(), origin.y.toInt()),
                            dstSize = IntSize(w.toInt(), h.toInt()),
                        )
                        if (mode == 0) (strokes + listOfNotNull(current)).forEach { s ->
                            val path = androidx.compose.ui.graphics.Path().apply {
                                val first = origin + s.points[0] * k
                                moveTo(first.x, first.y)
                                lineTo(first.x + 0.1f, first.y)
                                s.points.drop(1).forEach { val p = origin + it * k; lineTo(p.x, p.y) }
                            }
                            drawPath(
                                path, Accent.copy(alpha = if (erasing) 0.30f + 0.12f * kotlin.math.sin(time * 5f) else 0.36f),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    s.width * k, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round,
                                ),
                            )
                        }
                        val unit = 1.dp.toPx()
                        if (mode == 0) {
                            drawDots(liveDots, origin, k, time, if (erasing) 1f else 0f, null, unit)
                            current?.let { drawDots(dotsAlong(it.points, it.width), origin, k, time, 0f, null, unit) }
                        }
                        if (burstDots.isNotEmpty()) drawDots(burstDots, origin, k, time, 1f, burst, unit)
                    }
                }
            }
        },
        panel = { backdrop ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("ИИ-ластик", mode == 0) { mode = 0 }
                Chip("По описанию", mode == 1) { mode = 1 }
                if (history.isNotEmpty()) Chip("Отменить") {
                    image = history.last()
                    history = history.dropLast(1)
                    strokes = emptyList()
                }
            }
            if (mode == 0) {
                Label("Закрасьте лишнее. Размер кисти:", size = 12.sp, color = Color.White)
                LiquidSlider({ brush }, { brush = it }, 0.01f..0.12f, 0.001f, backdrop)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (strokes.isNotEmpty()) Chip("Убрать мазок") { strokes = strokes.dropLast(1) }
                    Chip("Стереть", true) {
                        if (busy != null) return@Chip
                        if (strokes.isEmpty()) toast("Сначала закрасьте объект")
                        else {
                            val mask = strokes
                            erasing = true
                            run("Стираю на телефоне…\nЭто может занять до минуты") { source ->
                                if (!Lama.isReady(context)) {
                                    Lama.download(context) { busy = "Скачиваю модель ИИ (93 МБ, один раз): $it%" }
                                    busy = "Стираю на телефоне…"
                                }
                                Lama.erase(context, source, maskOf(source, mask))
                            }
                        }
                    }
                }
            } else {
                Field(prompt, "Например: сделай небо закатным") { prompt = it }
                Field(key, "Ключ API с enter.pollinations.ai", secret = true) {
                    key = it.trim()
                    prefs.edit().putString("pollinations", key).apply()
                }
                Label("Фото уйдёт на сервер Pollinations.", size = 12.sp, color = Color.White.copy(alpha = 0.6f))
                Chip("Изменить", true) {
                    if (prompt.isBlank() || key.isBlank()) toast("Нужны описание и ключ")
                    else run("ИИ рисует…") { Pollinations.edit(it, prompt, key) }
                }
            }
        },
        dimBusy = !erasing,
    )
}

@Composable
private fun Field(value: String, hint: String, secret: Boolean = false, onChange: (String) -> Unit) {
    BasicTextField(
        value, onChange,
        Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)).padding(14.dp),
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
        cursorBrush = SolidColor(Color.White),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Label(hint, size = 15.sp, color = Color.White.copy(alpha = 0.45f))
                inner()
            }
        },
    )
}
