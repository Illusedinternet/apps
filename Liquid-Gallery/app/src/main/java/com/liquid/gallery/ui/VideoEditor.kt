package com.liquid.gallery.ui

import android.view.TextureView
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.liquid.gallery.data.Media
import com.liquid.gallery.data.Thumbs
import com.liquid.gallery.data.saveVideo
import com.liquid.gallery.glass.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun VideoEditor(media: Media, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val video = rememberVideoState(media, active = true)
    var start by remember { mutableFloatStateOf(0f) }
    var end by remember { mutableFloatStateOf(1f) }
    var mute by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var transformer by remember { mutableStateOf<Transformer?>(null) }
    // Функция, а не значение: слайдер запоминает свои обработчики с первого кадра.
    fun length() = video.duration.coerceAtLeast(1)

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    // Превью крутится только внутри выбранного отрезка.
    LaunchedEffect(video.position, start, end) {
        val from = (start * length()).toLong()
        val to = (end * length()).toLong()
        if (video.playing && (video.position >= to || video.position < from - 500)) video.player.seekTo(from)
    }
    LaunchedEffect(mute) { video.player.volume = if (mute) 0f else 1f }
    DisposableEffect(Unit) { onDispose { transformer?.cancel() } }

    fun export() {
        video.player.pause()
        busy = "Сохраняю видео…"
        val temp = File(context.cacheDir, "trim.mp4").apply { delete() }
        val item = MediaItem.Builder().setUri(media.uri).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs((start * length()).toLong())
                .setEndPositionMs((end * length()).toLong())
                .build(),
        ).build()
        val job = Transformer.Builder(context).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                scope.launch {
                    val saved = runCatching { withContext(Dispatchers.IO) { saveVideo(context, temp) } }
                    temp.delete()
                    busy = null
                    toast(if (saved.isSuccess) "Копия сохранена" else "Не удалось сохранить")
                    if (saved.isSuccess) onClose()
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                temp.delete()
                busy = null
                toast("Ошибка обработки: ${exportException.errorCodeName}")
            }
        }).build()
        transformer = job
        job.start(EditedMediaItem.Builder(item).setRemoveAudio(mute).build(), temp.absolutePath)
    }

    EditorScaffold(
        title = "Видеоредактор", ambient = Thumbs.cache.get(media.uri), busy = busy,
        canSave = video.duration > 0, onClose = onClose, onSave = ::export,
        content = {
            AndroidView(
                factory = { TextureView(it).also { view -> video.player.setVideoTextureView(view) } },
                onRelease = { video.player.clearVideoTextureView(it) },
                modifier = Modifier.aspectRatio(video.aspect),
            )
        },
        panel = { backdrop ->
            Label("Начало: ${clock((start * length()).toLong())}", size = 13.sp, color = Color.White)
            LiquidSlider(
                { start },
                { start = it.coerceAtMost(end - 0.02f); video.player.seekTo((start * length()).toLong()) },
                0f..1f, 0.001f, backdrop,
            )
            Label("Конец: ${clock((end * length()).toLong())}", size = 13.sp, color = Color.White)
            LiquidSlider(
                { end },
                { end = it.coerceAtLeast(start + 0.02f); video.player.seekTo((end * length()).toLong()) },
                0f..1f, 0.001f, backdrop,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (video.playing) "Пауза" else "Смотреть отрезок") {
                    if (video.playing) video.player.pause()
                    else {
                        video.player.seekTo((start * length()).toLong())
                        video.player.play()
                    }
                }
                Chip(if (mute) "Без звука" else "Со звуком", mute) { mute = !mute }
            }
        },
    )
}
