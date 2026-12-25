package com.liquid.gallery.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.kyant.backdrop.Backdrop
import com.liquid.gallery.Settings
import com.liquid.gallery.data.Media
import com.liquid.gallery.glass.*
import com.kyant.shapes.Capsule
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class VideoState(val player: ExoPlayer) {
    var playing by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var aspect by mutableFloatStateOf(16f / 9f)
    var firstFrame by mutableStateOf(false)
    var scrubbing by mutableStateOf(false)
    var muted by mutableStateOf(false)
}

@Composable
fun rememberVideoState(media: Media?, active: Boolean, settings: Settings? = null): VideoState {
    val context = LocalContext.current
    val state = remember {
        VideoState(
            ExoPlayer.Builder(context).build().apply {
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                    true,
                )
                repeatMode = if (settings?.loop != false) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            },
        )
    }
    DisposableEffect(state) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { state.playing = isPlaying }
            override fun onRenderedFirstFrame() { state.firstFrame = true }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    state.aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        }
        state.player.addListener(listener)
        val activity = context as ComponentActivity
        val lifecycle = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) state.player.pause()
        }
        activity.lifecycle.addObserver(lifecycle)
        onDispose {
            activity.lifecycle.removeObserver(lifecycle)
            state.player.removeListener(listener)
            state.player.release()
            fullscreen(activity, false)
        }
    }
    LaunchedEffect(media?.id) {
        state.firstFrame = false
        state.position = 0
        state.duration = media?.durationMs ?: 0
        if (media != null) {
            state.player.setMediaItem(MediaItem.fromUri(media.uri))
            state.player.prepare()
            state.muted = settings?.startMuted == true
            state.player.volume = if (state.muted) 0f else 1f
            state.player.playWhenReady = settings?.autoplay != false
        } else {
            state.player.stop()
            state.player.clearMediaItems()
        }
    }
    LaunchedEffect(active) { if (!active) state.player.pause() }
    LaunchedEffect(media?.id, state.playing) {
        while (media != null) {
            withFrameMillis { }
            if (!state.scrubbing) state.position = state.player.currentPosition
            if (state.player.duration > 0) state.duration = state.player.duration
            if (!state.playing) delay(200)
        }
    }
    return state
}

@Composable
fun rememberPipMode(): Boolean {
    val activity = LocalContext.current as ComponentActivity
    var pip by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { pip = it.isInPictureInPictureMode }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return pip
}

private fun fullscreen(activity: Activity, on: Boolean) {
    activity.requestedOrientation =
        if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (on) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
    }
}

/**
 * Плеер по образцу millkivey/liquid-glass (docs/player.js): клавиши лежат на фильме прозрачным стеклом,
 * тают во время воспроизведения и собираются по касанию. Полосу можно взять в любом месте,
 * и пока её тянут, всё остальное уступает место картинке.
 */
@Composable
fun BoxScope.VideoControls(backdrop: Backdrop, state: VideoState, visible: Boolean, onVisible: (Boolean) -> Unit) {
    val activity = LocalContext.current as Activity
    var full by remember { mutableStateOf(false) }
    var touched by remember { mutableIntStateOf(0) }
    LaunchedEffect(visible, state.playing, state.scrubbing, touched) {
        if (visible && state.playing && !state.scrubbing) {
            delay(2400)
            onVisible(false)
        }
    }
    val gather = fadeIn(tween(260)) + scaleIn(spring(0.6f, 350f), 0.8f)
    val melt = fadeOut(tween(220)) + scaleOut(tween(220), 0.9f)

    AnimatedVisibility(visible && !state.scrubbing, Modifier.align(Alignment.Center), gather, melt) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            SkipKey(backdrop, false) { touched++; state.player.seekTo((state.player.currentPosition - 5000).coerceAtLeast(0)) }
            GlassIcon(
                backdrop, if (state.playing) Icons.Pause else Icons.Play,
                if (state.playing) "Пауза" else "Пуск", size = 76.dp, clear = true, onMedia = true,
            ) {
                touched++
                if (state.playing) state.player.pause() else {
                    if (state.player.playbackState == Player.STATE_ENDED) state.player.seekTo(0)
                    state.player.play()
                }
            }
            SkipKey(backdrop, true) { touched++; state.player.seekTo((state.player.currentPosition + 5000).coerceAtMost(state.duration)) }
        }
    }

    // Полоса остаётся на экране, пока её тянут.
    AnimatedVisibility(
        visible || state.scrubbing,
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 82.dp),
        gather, melt,
    ) {
        Scrubber(backdrop, state, onTouch = { touched++ }) {
            touched++; full = !full; fullscreen(activity, full)
        }
    }
}

@Composable
private fun SkipKey(backdrop: Backdrop, forward: Boolean, onClick: () -> Unit) {
    val turn = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    GlassIcon(
        backdrop, if (forward) Icons.Fwd5 else Icons.Back5, if (forward) "Вперёд на 5 секунд" else "Назад на 5 секунд",
        Modifier.graphicsLayer { rotationZ = turn.value }, size = 58.dp, clear = true, onMedia = true,
    ) {
        onClick()
        scope.launch {
            turn.animateTo(if (forward) 42f else -42f, tween(160))
            turn.animateTo(0f, spring(0.55f, 300f))
        }
    }
}

@Composable
private fun Scrubber(backdrop: Backdrop, state: VideoState, onTouch: () -> Unit, onFullscreen: () -> Unit) {
    val thickness by animateDpAsState(if (state.scrubbing) 14.dp else 6.dp, label = "track")
    val progress = if (state.duration > 0) (state.position.toFloat() / state.duration).coerceIn(0f, 1f) else 0f
    Row(
        Modifier.fillMaxWidth().glass(backdrop, Capsule(), clear = true, onMedia = true).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScrubKey(if (state.muted) Icons.Mute else Icons.Sound, "Звук") {
            onTouch(); state.muted = !state.muted; state.player.volume = if (state.muted) 0f else 1f
        }
        Label(clock(state.position), size = 12.sp, color = Color.White)
        Box(
            Modifier.weight(1f).height(48.dp).padding(horizontal = 12.dp)
                .pointerInput(state) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val resume = state.player.playWhenReady
                        val from = state.position
                        var last = down.position.x
                        var moved = 0f
                        state.scrubbing = true
                        state.player.pause()
                        state.player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                        // Как на айфоне: движение считается от текущего места, а не от точки касания.
                        var target = from
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val dx = change.position.x - last
                                last = change.position.x
                                moved += kotlin.math.abs(dx)
                                target = (target + (dx / size.width * state.duration).toLong()).coerceIn(0, state.duration)
                                state.position = target
                                state.player.seekTo(target)
                                change.consume()
                            }
                            // Короткий тап без движения переносит в это место.
                            if (moved < viewConfiguration.touchSlop) {
                                target = (down.position.x / size.width * state.duration).toLong().coerceIn(0, state.duration)
                                state.position = target
                            }
                        } finally {
                            state.player.setSeekParameters(SeekParameters.EXACT)
                            state.player.seekTo(target)
                            state.player.playWhenReady = resume
                            state.scrubbing = false
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(thickness).clip(Capsule()).background(Color.White.copy(alpha = 0.28f))) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color.White))
            }
        }
        Label("−" + clock(state.duration - state.position), size = 12.sp, color = Color.White)
        ScrubKey(Icons.Full, "Во весь экран", onFullscreen)
    }
}

@Composable
private fun ScrubKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).liquid().clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Color.White, 21.dp) }
}

fun enterPip(activity: Activity, aspect: Float) {
    val ratio = aspect.coerceIn(0.42f, 2.39f)
    activity.enterPictureInPictureMode(
        PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 1000).toInt(), 1000)).build(),
    )
}
