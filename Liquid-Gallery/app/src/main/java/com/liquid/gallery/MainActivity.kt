package com.liquid.gallery

import android.Manifest
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.liquid.gallery.data.Media
import com.liquid.gallery.data.loadMedia
import com.liquid.gallery.glass.screenColor
import com.liquid.gallery.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}

sealed interface Editor {
    data class Photo(val uri: Uri) : Editor
    data class Ai(val uri: Uri, val videoFrameMs: Long? = null) : Editor
    data class Video(val media: Media) : Editor
}

private val permissions: Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
private fun App() {
    val context = LocalContext.current
    fun granted() = permissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var allowed by remember { mutableStateOf(granted()) }
    var version by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = granted()
        version++
    }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(permissions) }

    DisposableEffect(Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { version++ }
        }
        context.contentResolver.registerContentObserver(MediaStore.Files.getContentUri("external"), true, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }

    var media by remember { mutableStateOf(emptyList<Media>()) }
    LaunchedEffect(allowed, version) {
        if (allowed) media = withContext(Dispatchers.IO) { loadMedia(context) }
    }

    var openIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var openId by remember { mutableStateOf<Long?>(null) }
    var slideshow by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<Editor?>(null) }
    var photosUnderStatus by remember { mutableStateOf(false) }

    val settings = remember { Settings(context) }
    var showSettings by remember { mutableStateOf(false) }
    val theme = settings.theme
    // Подмена uiMode: isSystemInDarkTheme() во всех компонентах увидит выбранную тему.
    val system = LocalConfiguration.current
    val configuration = remember(system, theme) {
        Configuration(system).apply {
            if (theme != ThemeMode.System) {
                val night = if (theme == ThemeMode.Dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
            }
        }
    }

    CompositionLocalProvider(LocalConfiguration provides configuration) {
        val dark = isSystemInDarkTheme()
        val shown = remember(media, openIds) {
            val byId = media.associateBy { it.id }
            openIds.mapNotNull(byId::get)
        }
        val viewing = openId != null && shown.isNotEmpty()
        val activity = context as ComponentActivity
        SideEffect {
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                isAppearanceLightStatusBars = !dark && editor == null && (viewing || showSettings || !photosUnderStatus)
                isAppearanceLightNavigationBars = !dark && editor == null
            }
        }

        Box(Modifier.fillMaxSize().background(screenColor())) {
            LibraryScreen(
                media = media, allowed = allowed, settings = settings,
                onSettings = { showSettings = true },
                onOpen = { list, id, show -> openIds = list.map { it.id }; openId = id; slideshow = show },
                onAsk = { ask.launch(permissions) },
                onDarkStatus = { photosUnderStatus = it },
            )
            val id = openId
            if (id != null && shown.isNotEmpty()) {
                BackHandler(editor == null) { openId = null }
                Viewer(
                    list = shown, startId = id, slideshow = slideshow, settings = settings,
                    active = editor == null,
                    onClose = { openId = null },
                    onEditor = { editor = it },
                )
            }

            if (showSettings) SettingsScreen(settings, media) { showSettings = false }

            editor?.let { e ->
                val close = { editor = null }
                BackHandler(onBack = close)
                when (e) {
                    is Editor.Photo -> PhotoEditor(e.uri, close)
                    is Editor.Ai -> AiEditor(e.uri, e.videoFrameMs, close)
                    is Editor.Video -> VideoEditor(e.media, close)
                }
            }
        }
    }
}
