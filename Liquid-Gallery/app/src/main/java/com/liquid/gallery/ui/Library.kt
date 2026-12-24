package com.liquid.gallery.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.liquid.gallery.data.Media
import com.liquid.gallery.data.Thumbs
import com.liquid.gallery.glass.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun Thumb(media: Media, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(Thumbs.cache.get(media.uri), media.uri) {
        value = withContext(Dispatchers.IO) { Thumbs.load(context, media.uri) }
    }
    Box(modifier.background(Color.Gray.copy(alpha = 0.15f))) {
        bitmap?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = scale)
        }
    }
}

@Composable
fun LibraryScreen(
    media: List<Media>,
    shown: List<Media>,
    allowed: Boolean,
    tab: () -> Int,
    onTab: (Int) -> Unit,
    album: Long?,
    onAlbum: (Long?) -> Unit,
    onOpen: (Media) -> Unit,
    onAsk: () -> Unit,
) {
    val background = screenColor()
    val backdrop = rememberLayerBackdrop()
    var columns by remember { mutableIntStateOf(3) }
    val month = remember { SimpleDateFormat("LLLL yyyy", Locale("ru")) }
    val groups = remember(shown) {
        shown.groupBy { month.format(Date(it.dateMs)).replaceFirstChar(Char::uppercase) }
    }
    val albums = remember(media) { media.groupBy { it.bucketId }.values.toList() }
    val albumsPage = tab() == 1 && album == null
    val title = when {
        tab() == 2 -> "Избранное"
        albumsPage -> "Альбомы"
        album != null -> shown.firstOrNull()?.bucket ?: "Альбом"
        else -> "Медиатека"
    }
    val bars = WindowInsets.systemBars.asPaddingValues()

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(background)) {
            val padding = PaddingValues(
                top = bars.calculateTopPadding() + 72.dp,
                bottom = bars.calculateBottomPadding() + 100.dp,
            )
            key(tab(), album) {
                if (albumsPage) {
                    LazyVerticalGrid(
                        GridCells.Fixed(2), Modifier.fillMaxSize(),
                        contentPadding = padding,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(albums, key = { it[0].bucketId }) { list ->
                            Column(Modifier.padding(horizontal = 8.dp).clickable { onAlbum(list[0].bucketId) }) {
                                Thumb(list[0], Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)))
                                Label(list[0].bucket, Modifier.padding(top = 6.dp))
                                Label("${list.size}", size = 13.sp, color = Color.Gray)
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        GridCells.Fixed(columns), Modifier.fillMaxSize(),
                        contentPadding = padding,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        groups.forEach { (name, list) ->
                            item(key = name, span = { GridItemSpan(maxLineSpan) }) {
                                Label(name, Modifier.padding(16.dp, 14.dp, 16.dp, 8.dp), 18.sp, weight = FontWeight.SemiBold)
                            }
                            items(list, key = { it.id }) { item ->
                                Box(Modifier.aspectRatio(1f).clickable { onOpen(item) }) {
                                    Thumb(item, Modifier.fillMaxSize())
                                    if (item.isVideo) Label(
                                        clock(item.durationMs), Modifier.align(Alignment.BottomEnd).padding(5.dp),
                                        12.sp, Color.White, FontWeight.SemiBold,
                                    )
                                    if (item.favorite) Icon(
                                        Icons.HeartFull, null, Color.White, 14.dp,
                                        Modifier.align(Alignment.BottomStart).padding(5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!allowed || shown.isEmpty()) {
                Label(
                    if (!allowed) "Нажмите, чтобы разрешить доступ к фото и видео" else "Здесь пока пусто",
                    Modifier.align(Alignment.Center).clickable(enabled = !allowed, onClick = onAsk).padding(32.dp),
                    align = TextAlign.Center,
                )
            }
        }

        // Стекло лежит рядом со слоем, который оно преломляет, а не внутри него.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (album != null) {
                GlassIcon(backdrop, Icons.Back, "Назад") { onAlbum(null) }
                Spacer(Modifier.width(10.dp))
            }
            Box(Modifier.weight(1f)) {
                Box(Modifier.glass(backdrop).padding(horizontal = 18.dp, vertical = 8.dp)) {
                    Label(title, size = 24.sp, weight = FontWeight.Bold)
                }
            }
            if (!albumsPage) GlassIcon(backdrop, Icons.Grid, "Размер сетки") {
                columns = if (columns == 5) 3 else columns + 1
            }
        }

        LiquidBottomTabs(
            selectedTabIndex = tab, onTabSelected = onTab, backdrop = backdrop, tabsCount = 3,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(horizontal = 36.dp, vertical = 12.dp),
        ) {
            listOf(
                Icons.Photos to "Фото", Icons.Albums to "Альбомы", Icons.Heart to "Избранное",
            ).forEachIndexed { index, (icon, name) ->
                LiquidBottomTab({ onTab(index) }) {
                    Icon(icon, name, contentColor(), 24.dp)
                    Label(name, size = 11.sp)
                }
            }
        }
    }
}
