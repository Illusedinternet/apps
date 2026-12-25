package com.liquid.gallery.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.liquid.gallery.Editor
import com.liquid.gallery.Settings
import com.liquid.gallery.ai.SmartIndex
import com.liquid.gallery.data.Media
import com.liquid.gallery.data.decodeImage
import com.liquid.gallery.glass.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun Viewer(
    list: List<Media>,
    startId: Long,
    active: Boolean,
    slideshow: Boolean,
    settings: Settings,
    onClose: () -> Unit,
    onEditor: (Editor) -> Unit,
) {
    val context = LocalContext.current
    val pager = rememberPagerState(list.indexOfFirst { it.id == startId }.coerceAtLeast(0)) { list.size }
    val current = list[pager.currentPage.coerceIn(0, list.lastIndex)]
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var chooser by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    val screen = rememberLayerBackdrop()
    val content = rememberLayerBackdrop()
    val video = rememberVideoState(current.takeIf { it.isVideo }, active && !chooser, settings)
    val inPip = rememberPipMode()

    val systemAction = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}
    val day = remember { SimpleDateFormat("d MMMM yyyy", Locale("ru")) }
    val time = remember { SimpleDateFormat("HH:mm", Locale("ru")) }
    // Как в айфоне: с панелями фон цвета темы, без них и под видео чёрный.
    val background by animateColorAsState(if (chrome && !current.isVideo) screenColor() else Color.Black, label = "bg")

    LaunchedEffect(slideshow, chooser) {
        if (slideshow && !chooser) {
            chrome = false
            while (pager.currentPage < list.lastIndex) {
                delay(settings.slideSeconds * 1000L)
                pager.animateScrollToPage(pager.currentPage + 1)
            }
        }
    }

    LaunchedEffect(pager.currentPage) { zoomed = false; if (!slideshow) chrome = true }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(screen)) {
            Box(Modifier.fillMaxSize().layerBackdrop(content).background(background)) {
                HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { list[it].id }) { page ->
                    val item = list[page]
                    if (item.isVideo) {
                        Box(
                            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { chrome = !chrome } },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (page == pager.currentPage) {
                                // TextureView, а не SurfaceView: иначе стекло не увидит кадры и не сможет их преломить.
                                AndroidView(
                                    factory = { TextureView(it).also { view -> video.player.setVideoTextureView(view) } },
                                    onRelease = { video.player.clearVideoTextureView(it) },
                                    modifier = Modifier.aspectRatio(video.aspect),
                                )
                            }
                            if (page != pager.currentPage || !video.firstFrame) {
                                Thumb(item, Modifier.fillMaxSize(), ContentScale.Fit)
                            }
                        }
                    } else {
                        ZoomPhoto(item, onZoom = { zoomed = it }, onTap = { chrome = !chrome })
                    }
                }
            }

            if (!inPip) {
                if (current.isVideo) VideoControls(content, video, chrome) { chrome = it }

                val ink = contentColor(current.isVideo)
                AnimatedVisibility(chrome && !video.scrubbing, Modifier.align(Alignment.TopCenter), fadeIn(), fadeOut()) {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(14.dp, 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassIcon(content, Icons.Back, "Назад", onMedia = current.isVideo, onClick = onClose)
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Column(
                                Modifier.glass(content, onMedia = current.isVideo).padding(22.dp, 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Label(day.format(Date(current.dateMs)), size = 14.sp, color = ink, weight = FontWeight.SemiBold)
                                Label(time.format(Date(current.dateMs)), size = 11.sp, color = ink.copy(alpha = 0.65f))
                            }
                        }
                        if (current.isVideo) {
                            val activity = context as Activity
                            GlassIcon(content, Icons.Pip, "Картинка в картинке", onMedia = true) { enterPip(activity, video.aspect) }
                        } else GlassIcon(content, Icons.More, "Сведения") { info = true }
                    }
                }

                AnimatedVisibility(
                    chrome && !video.scrubbing, Modifier.align(Alignment.BottomCenter),
                    fadeIn() + slideInVertically { it / 2 }, fadeOut() + slideOutVertically { it / 2 },
                ) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                        if (!current.isVideo && list.size > 1) Filmstrip(list, pager)
                        Row(
                            Modifier.fillMaxWidth().padding(20.dp, 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassIcon(content, Icons.Share, "Поделиться", size = 50.dp, onMedia = current.isVideo) {
                                share(context, listOf(current))
                            }
                            Row(
                                Modifier.glass(content, onMedia = current.isVideo, liquid = true).height(50.dp).padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BarKey(
                                    if (current.favorite) Icons.HeartFull else Icons.Heart, "В избранное",
                                    if (current.favorite) Color(0xFFFF375F) else ink,
                                ) {
                                    val request = MediaStore.createFavoriteRequest(context.contentResolver, listOf(current.uri), !current.favorite)
                                    systemAction.launch(IntentSenderRequest.Builder(request.intentSender).build())
                                }
                                BarKey(Icons.Info, "Сведения", ink) { info = true }
                                BarKey(Icons.Pencil, "Редактировать", ink) {
                                    video.player.pause()
                                    chooser = true
                                }
                            }
                            GlassIcon(content, Icons.Trash, "В корзину", size = 50.dp, onMedia = current.isVideo) {
                                val request = MediaStore.createTrashRequest(context.contentResolver, listOf(current.uri), true)
                                systemAction.launch(IntentSenderRequest.Builder(request.intentSender).build())
                            }
                        }
                    }
                }
            }
        }

        if (info) InfoSheet(screen, current, settings) { info = false }

        if (chooser) EditChooser(
            backdrop = screen,
            media = current,
            onDismiss = { chooser = false },
            onBuiltIn = {
                chooser = false
                onEditor(if (current.isVideo) Editor.Video(current) else Editor.Photo(current.uri))
            },
            onSystem = { chooser = false; systemEdit(context, current, null) },
            onAi = {
                chooser = false
                onEditor(Editor.Ai(current.uri, if (current.isVideo) video.player.currentPosition else null))
            },
            onGooglePhotos = { chooser = false; systemEdit(context, current, "com.google.android.apps.photos") },
        )
    }
}

@Composable
private fun ZoomPhoto(media: Media, onZoom: (Boolean) -> Unit, onTap: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, media.uri) {
        value = withContext(Dispatchers.IO) { decodeImage(context, media.uri) }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    fun apply(newScale: Float, pan: Offset, width: Int, height: Int) {
        scale = newScale.coerceIn(1f, 6f)
        val x = width * (scale - 1) / 2
        val y = height * (scale - 1) / 2
        offset = if (scale == 1f) Offset.Zero
        else Offset((offset.x + pan.x).coerceIn(-x, x), (offset.y + pan.y).coerceIn(-y, y))
        onZoom(scale > 1f)
    }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { apply(if (scale > 1f) 1f else 2.5f, Offset.Zero, size.width, size.height) },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // Один палец без увеличения отдаём пейджеру, чтобы листать.
                        if (event.changes.size > 1 || scale > 1f) {
                            apply(scale * event.calculateZoom(), event.calculatePan(), size.width, size.height)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        val modifier = Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
        }
        bitmap?.let { Image(it.asImageBitmap(), null, modifier, contentScale = ContentScale.Fit) }
    }
}

@Composable
private fun EditChooser(
    backdrop: Backdrop,
    media: Media,
    onDismiss: () -> Unit,
    onBuiltIn: () -> Unit,
    onSystem: () -> Unit,
    onAi: () -> Unit,
    onGooglePhotos: () -> Unit,
) {
    val context = LocalContext.current
    val hasPhotos = remember {
        runCatching { context.packageManager.getPackageInfo("com.google.android.apps.photos", 0) }.isSuccess
    }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth()
                .glass(backdrop, RoundedCornerShape(34.dp))
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Label("Открыть редактор", Modifier.fillMaxWidth(), 19.sp, contentColor(), FontWeight.Bold, TextAlign.Center)
            Label(
                "Каким редактором открыть ${if (media.isVideo) "это видео" else "это фото"}?",
                Modifier.fillMaxWidth(), 14.sp, contentColor().copy(alpha = 0.7f), align = TextAlign.Center,
            )
            EditRow(
                Icons.Sliders, "Встроенный редактор",
                if (media.isVideo) "Обрезка и звук" else "Кадрирование, фильтры, свет", onBuiltIn,
            )
            EditRow(
                Icons.Sparkles, "ИИ-редактор",
                if (media.isVideo) "Стереть объект на текущем кадре" else "ИИ-ластик и правки по описанию", onAi,
            )
            EditRow(Icons.Phone, "Системный редактор", "Выбрать из установленных приложений", onSystem)
            if (hasPhotos) EditRow(
                Icons.Sparkles, "Google Фото",
                "Там свои ИИ-инструменты, если телефон их поддерживает", onGooglePhotos,
            )
            EditRow(Icons.Close, "Отмена", null, onDismiss)
        }
    }
}

@Composable
private fun EditRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .liquid().background(contentColor().copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, contentColor())
        Column(Modifier.padding(start = 14.dp)) {
            Label(title, weight = FontWeight.SemiBold)
            subtitle?.let { Label(it, size = 12.sp, color = contentColor().copy(alpha = 0.65f)) }
        }
    }
}

fun share(context: Context, items: List<Media>) {
    if (items.isEmpty()) return
    val send = if (items.size == 1) {
        Intent(Intent.ACTION_SEND).setType(items[0].mime).putExtra(Intent.EXTRA_STREAM, items[0].uri)
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(items.map { it.uri }))
    }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Поделиться"))
}

@Composable
private fun BarKey(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(50.dp).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint, 23.dp)
    }
}

/** Лента миниатюр над нижней панелью: текущий кадр шире остальных. */
@Composable
private fun Filmstrip(list: List<Media>, pager: PagerState) {
    val state = rememberLazyListState(pager.currentPage)
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val side = (maxWidth - 40.dp) / 2
        LaunchedEffect(pager.currentPage) { state.animateScrollToItem(pager.currentPage) }
        LazyRow(
            state = state, contentPadding = PaddingValues(horizontal = side),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(list, key = { _, m -> m.id }) { i, m ->
                Thumb(
                    m,
                    Modifier.width(if (i == pager.currentPage) 40.dp else 24.dp).height(40.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .clickable { scope.launch { pager.scrollToPage(i) } },
                )
            }
        }
    }
}

@Composable
private fun InfoSheet(backdrop: Backdrop, media: Media, settings: Settings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(media.id) { mutableStateOf(false) }
    LaunchedEffect(Unit) { SmartIndex.load(context) }
    val description = remember(media.id, SmartIndex.version) { SmartIndex.description(media.id) }
    val date = remember { SimpleDateFormat("EEEE, d MMMM yyyy, HH:mm", Locale("ru")) }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth()
                .glass(backdrop, RoundedCornerShape(34.dp))
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Label(date.format(Date(media.dateMs)).replaceFirstChar(Char::uppercase), weight = FontWeight.SemiBold)
            Label(media.name, size = 14.sp)
            Label("${media.width} × ${media.height} · ${"%.1f".format(media.size / 1_048_576.0)} МБ", size = 14.sp)
            Label("Альбом: ${media.bucket}", size = 14.sp)
            description?.let { Label(it, size = 15.sp) }
            if (settings.descriptions && description == null) {
                if (settings.apiKey.isBlank()) Label("Для описания добавьте ключ в настройках", size = 13.sp)
                else Box(
                    Modifier.liquid().background(Accent, RoundedCornerShape(50)).clickable(enabled = !busy) {
                        busy = true
                        scope.launch {
                            runCatching { SmartIndex.describe(context, media, settings.apiKey) }
                                .onFailure { Toast.makeText(context, it.message ?: "Не получилось", Toast.LENGTH_LONG).show() }
                            busy = false
                        }
                    }.padding(18.dp, 10.dp),
                ) { Label(if (busy) "Описываю…" else "Описать фото (уйдёт на сервер)", size = 14.sp, color = Color.White) }
            }
        }
    }
}

private fun systemEdit(context: Context, media: Media, packageName: String?) {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    val edit = Intent(Intent.ACTION_EDIT).setDataAndType(media.uri, media.mime).addFlags(flags)
    try {
        if (packageName != null) context.startActivity(edit.setPackage(packageName))
        else context.startActivity(Intent.createChooser(edit, "Редактировать в…").addFlags(flags))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Подходящий редактор не найден", Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, "Редактор не получил доступ к файлу", Toast.LENGTH_LONG).show()
    }
}
