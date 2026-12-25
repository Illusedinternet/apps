package com.liquid.gallery.ui

import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.liquid.gallery.Settings
import com.liquid.gallery.ai.SmartIndex
import com.liquid.gallery.data.Media
import com.liquid.gallery.data.Thumbs
import com.liquid.gallery.glass.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

/** Раздел «Коллекций»: альбом или тип медиа. */
class Shelf(val key: String, val title: String, val icon: ImageVector, val items: List<Media>)

private fun typeShelves(media: List<Media>) = listOf(
    Shelf("fav", "Избранное", Icons.Heart, media.filter { it.favorite }),
    Shelf("video", "Видео", Icons.Play, media.filter { it.isVideo }),
    Shelf("shots", "Снимки экрана", Icons.Phone, media.filter { it.bucket.contains("screenshot", true) }),
)

private fun albumShelves(media: List<Media>) = media.groupBy { it.bucketId }.map { (id, list) ->
    Shelf("b:$id", list[0].bucket, Icons.Albums, list)
}

enum class ThemeMode(val title: String) { System("Как в системе"), Light("Светлая тема"), Dark("Тёмная тема") }

@Composable
fun LibraryScreen(
    media: List<Media>,
    allowed: Boolean,
    settings: Settings,
    onSettings: () -> Unit,
    onOpen: (list: List<Media>, id: Long, slideshow: Boolean) -> Unit,
    onAsk: () -> Unit,
    /** Просит белые значки статус-бара, когда под ним лежат фото. */
    onDarkStatus: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val backdrop = rememberLayerBackdrop()
    var tab by remember { mutableIntStateOf(0) }
    var shelfKey by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var review by remember { mutableStateOf(false) }
    var columns by settings::columns
    var anchor by remember { mutableStateOf(Rect.Zero) }
    var filter by remember { mutableIntStateOf(0) }
    var menu by remember { mutableIntStateOf(0) } // 1 фильтр, 2 ещё

    val shelves = remember(media) { typeShelves(media) + albumShelves(media) }
    val shelf = shelves.firstOrNull { it.key == shelfKey }
    // Как в айфоне: в медиатеке новые снизу.
    val atBottom = settings.newestAtBottom
    val library = remember(media, filter, atBottom) {
        (if (atBottom) media.asReversed() else media).filter {
            when (filter) { 1 -> !it.isVideo; 2 -> it.isVideo; 3 -> it.favorite; else -> true }
        }
    }
    LaunchedEffect(Unit) { SmartIndex.load(context) }
    // Умный поиск доиндексирует новые фото, пока открыто приложение.
    LaunchedEffect(settings.smartSearch, media.size) {
        if (settings.smartSearch && media.isNotEmpty()) SmartIndex.start(context, media)
    }
    // Сначала совпадения по словам, затем по смыслу.
    val byWords = remember(media, query, SmartIndex.version) {
        val month = SimpleDateFormat("LLLL MMMM yyyy", Locale("ru"))
        val words = query.trim().lowercase().split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) media else media.filter { m ->
            val text = "${m.name} ${m.bucket} ${month.format(Date(m.dateMs))} ${if (m.isVideo) "видео" else "фото"} ${SmartIndex.description(m.id).orEmpty()}".lowercase()
            words.all { it in text }
        }
    }
    var byMeaning by remember { mutableStateOf(emptyList<Media>()) }
    var thinking by remember { mutableStateOf(false) }
    LaunchedEffect(query, searching, settings.smartSearch, SmartIndex.version, media) {
        if (!searching || !settings.smartSearch || query.isBlank()) {
            byMeaning = emptyList()
            thinking = false
            return@LaunchedEffect
        }
        delay(450)
        thinking = true
        byMeaning = withContext(Dispatchers.Default) { runCatching { SmartIndex.search(context, query, media) }.getOrDefault(emptyList()) }
        thinking = false
    }
    val found = remember(byWords, byMeaning) { (byWords + byMeaning).distinctBy { it.id } }
    val grid: List<Media> = when {
        searching -> found
        tab == 0 -> library
        else -> shelf?.items.orEmpty()
    }
    val chosen = remember(media, selected) { media.filter { it.id in selected } }
    fun stopSelecting() { selecting = false; selected = emptySet(); review = false }
    fun open(item: Media) {
        if (selecting) selected = if (item.id in selected) selected - item.id else selected + item.id
        else onOpen(grid, item.id, false)
    }

    val overPhotos = !searching && grid.isNotEmpty() && (tab == 0 || shelf != null)
    LaunchedEffect(overPhotos, review) { onDarkStatus(overPhotos && !review) }

    BackHandler(shelfKey != null) { shelfKey = null }
    BackHandler(searching) { searching = false; query = "" }
    BackHandler(selecting) { stopSelecting() }
    BackHandler(review) { review = false }
    BackHandler(menu != 0) { menu = 0 }

    val systemAction = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) stopSelecting()
    }
    val bars = WindowInsets.systemBars.asPaddingValues()
    val libraryState = rememberLazyGridState()
    var jumped by remember(filter, atBottom) { mutableStateOf(false) }
    LaunchedEffect(library.size, filter, atBottom) {
        if (!jumped && library.isNotEmpty()) { libraryState.scrollToItem(if (atBottom) library.lastIndex else 0); jumped = true }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(screenColor())) {
            val pinch = Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var zoom = 1f
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.size > 1) {
                            zoom *= event.calculateZoom()
                            if (zoom > 1.25f && columns > 1) { columns--; zoom = 1f }
                            if (zoom < 0.8f && columns < 7) { columns++; zoom = 1f }
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            val cell: @Composable (Media) -> Unit = { item -> Cell(item, selecting, item.id in selected) { open(item) } }
            when {
                searching -> Column(Modifier.fillMaxSize().padding(top = bars.calculateTopPadding() + 56.dp)) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp, 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("закат", "море", "кошка", "собака", "еда", "машина", "люди", "документ", "снег").forEach { word ->
                            Box(
                                Modifier.liquid().background(contentColor().copy(alpha = 0.08f), RoundedCornerShape(50))
                                    .clickable { query = word }.padding(14.dp, 8.dp),
                            ) { Label(word, size = 14.sp) }
                        }
                    }
                    val hint = when {
                        !settings.smartSearch -> "Поиск по содержимому фото выключен. Нажмите, чтобы открыть настройки."
                        thinking -> "Ищу по смыслу…"
                        SmartIndex.status.isNotEmpty() && !SmartIndex.status.startsWith("Готово") -> SmartIndex.status
                        query.isNotBlank() && found.isEmpty() -> "Ничего не найдено"
                        else -> null
                    }
                    hint?.let {
                        Label(it, Modifier.clickable(enabled = !settings.smartSearch, onClick = onSettings).padding(16.dp, 6.dp), 13.sp, Color.Gray)
                    }
                    Box(Modifier.weight(1f)) {
                        PhotoGrid(found, columns, rememberLazyGridState(), pinch, PaddingValues(bottom = 110.dp), cell)
                    }
                }
                tab == 0 -> PhotoGrid(
                    library, columns, libraryState, pinch,
                    PaddingValues(
                        top = if (library.size <= columns * 6) bars.calculateTopPadding() + 110.dp else 0.dp,
                        bottom = bars.calculateBottomPadding() + 88.dp,
                    ),
                    cell,
                )
                shelf != null -> key(shelf.key) {
                    LazyVerticalGrid(
                        GridCells.Fixed(columns), Modifier.fillMaxSize().then(pinch),
                        contentPadding = PaddingValues(bottom = bars.calculateBottomPadding() + 100.dp),
                        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                        verticalArrangement = Arrangement.spacedBy(1.5.dp),
                    ) {
                        shelf.items.firstOrNull()?.let { cover ->
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Hero(cover, shelf, onPlay = { onOpen(shelf.items, cover.id, true) }) { open(cover) }
                            }
                        }
                        items(shelf.items, key = { it.id }) { cell(it) }
                    }
                }
                else -> CollectionsPage(media, shelves) { shelfKey = it }
            }
            // Затемнение под заголовком, чтобы белый текст читался на любых фото.
            if (overPhotos) Box(
                Modifier.fillMaxWidth().height(bars.calculateTopPadding() + 110.dp)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent))),
            )
            if (!allowed || (media.isEmpty())) {
                Label(
                    if (!allowed) "Нажмите, чтобы разрешить доступ к фото и видео" else "Здесь пока пусто",
                    Modifier.align(Alignment.Center).clickable(enabled = !allowed, onClick = onAsk).padding(32.dp),
                    align = TextAlign.Center,
                )
            }
        }

        // Верх: заголовок слева, стеклянные кнопки справа.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (overPhotos) Color.White else contentColor()
            if (shelf != null && !searching) {
                GlassIcon(backdrop, Icons.Back, "Назад", size = 38.dp) { stopSelecting(); shelfKey = null }
                Spacer(Modifier.weight(1f))
            } else {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Label(
                        when { searching -> "Поиск"; tab == 0 -> "Медиатека"; else -> "Коллекции" },
                        size = 26.sp, color = ink, weight = FontWeight.Bold, maxLines = 1,
                    )
                    if (tab == 0 && !searching && library.isNotEmpty()) {
                        val format = remember { SimpleDateFormat("d MMMM yyyy 'г.'", Locale("ru")) }
                        val top by remember(library) {
                            derivedStateOf { library[libraryState.firstVisibleItemIndex.coerceIn(0, library.lastIndex)] }
                        }
                        Label(format.format(Date(top.dateMs)), size = 13.sp, color = ink, weight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            if (tab == 0 || shelf != null || searching) {
                if (!selecting && !searching) {
                    Row(Modifier.glass(backdrop, liquid = true).height(38.dp).padding(horizontal = 3.dp)) {
                        if (tab == 0) PillKey(Icons.Filter, "Фильтр", if (filter != 0) Accent else contentColor(), { anchor = it }) {
                            menu = 1
                        }
                        PillKey(Icons.More, "Ещё", contentColor(), { anchor = it }) { menu = 2 }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (selecting) GlassIcon(backdrop, Icons.Close, "Отменить выбор", size = 38.dp) { stopSelecting() }
                else Box(
                    Modifier.glass(backdrop, liquid = true).height(38.dp).clickable { selecting = true; menu = 0 }
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center,
                ) { Label("Выбрать", size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1) }
            } else {
                GlassIcon(backdrop, Icons.Gear, "Настройки", size = 38.dp, onClick = onSettings)
            }
        }

        // Низ.
        val bottom = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()
            .padding(horizontal = 22.dp, vertical = 10.dp)
        when {
            selecting -> Row(bottom, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                GlassIcon(backdrop, Icons.Share, "Поделиться", size = 50.dp) { share(context, chosen) }
                Box(
                    Modifier.glass(backdrop, liquid = true).height(50.dp).clickable(enabled = chosen.isNotEmpty()) { review = true }
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Label(
                        if (chosen.isEmpty()) "Выберите объекты" else "Показать выбранные (${chosen.size})",
                        size = 15.sp, weight = FontWeight.SemiBold,
                    )
                }
                GlassIcon(backdrop, Icons.Trash, "В корзину", size = 50.dp) {
                    if (chosen.isNotEmpty()) {
                        val request = MediaStore.createTrashRequest(context.contentResolver, chosen.map { it.uri }, true)
                        systemAction.launch(IntentSenderRequest.Builder(request.intentSender).build())
                    }
                }
            }
            searching -> Row(bottom, verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).glass(backdrop).height(52.dp).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Search, null, contentColor(), 20.dp)
                    BasicTextField(
                        query, { query = it }, Modifier.weight(1f).padding(start = 10.dp), singleLine = true,
                        textStyle = TextStyle(color = contentColor(), fontSize = 17.sp),
                        cursorBrush = SolidColor(Accent),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) Label(if (settings.smartSearch) "Что на фото, месяц, альбом" else "Месяц, альбом, имя файла", size = 17.sp, color = Color.Gray)
                                inner()
                            }
                        },
                    )
                }
                Spacer(Modifier.width(10.dp))
                GlassIcon(backdrop, Icons.Close, "Закрыть поиск", size = 52.dp) { searching = false; query = "" }
            }
            else -> Row(bottom, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                LiquidBottomTabs(
                    selectedTabIndex = { tab }, onTabSelected = { tab = it; shelfKey = null; menu = 0 },
                    backdrop = backdrop, tabsCount = 2, modifier = Modifier.width(216.dp),
                ) {
                    listOf(Icons.Library to "Медиатека", Icons.Collections to "Коллекции").forEachIndexed { i, (icon, name) ->
                        LiquidBottomTab({ tab = i; shelfKey = null }) {
                            Icon(icon, name, contentColor(), 24.dp)
                            Label(name, size = 11.sp, weight = FontWeight.SemiBold)
                        }
                    }
                }
                GlassIcon(backdrop, Icons.Search, "Поиск", size = 60.dp) { searching = true; menu = 0 }
            }
        }

        // Последнее открытое меню помним, чтобы капля успела свернуться вместе с содержимым.
        var shownMenu by remember { mutableIntStateOf(1) }
        if (menu != 0) shownMenu = menu
        DropMenu(menu != 0, anchor, backdrop, onDismiss = { menu = 0 }) {
            if (shownMenu == 1) listOf("Все объекты", "Фото", "Видео", "Избранное").forEachIndexed { i, name ->
                MenuRow(name, filter == i) { filter = i; menu = 0 }
            } else {
                MenuRow("Крупнее", false) { columns = (columns - 1).coerceAtLeast(1) }
                MenuRow("Мельче", false) { columns = (columns + 1).coerceAtMost(7) }
                ThemeMode.entries.forEach { mode -> MenuRow(mode.title, settings.theme == mode) { settings.theme = mode; menu = 0 } }
                MenuRow("Настройки…", false) { menu = 0; onSettings() }
            }
        }

        if (review) SelectedSheet(chosen, onDone = { review = false }, onToggle = { selected = selected - it }) {
            selected = emptySet()
            review = false
        }
    }
}

@Composable
private fun PhotoGrid(
    list: List<Media>,
    columns: Int,
    state: LazyGridState,
    modifier: Modifier,
    padding: PaddingValues,
    cell: @Composable (Media) -> Unit,
) {
    LazyVerticalGrid(
        GridCells.Fixed(columns), Modifier.fillMaxSize().then(modifier), state, padding,
        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
        verticalArrangement = Arrangement.spacedBy(1.5.dp),
    ) {
        items(list, key = { it.id }) { cell(it) }
    }
}

@Composable
private fun Cell(item: Media, selecting: Boolean, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.aspectRatio(1f).clickable(onClick = onClick)) {
        Thumb(item, Modifier.fillMaxSize())
        if (selected) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.18f)))
        if (item.isVideo) Label(
            clock(item.durationMs), Modifier.align(if (selecting) Alignment.BottomStart else Alignment.BottomEnd).padding(5.dp),
            12.sp, Color.White, FontWeight.SemiBold,
        )
        if (item.favorite && !selecting) Icon(
            Icons.HeartFull, null, Color.White, 14.dp, Modifier.align(Alignment.BottomStart).padding(5.dp),
        )
        if (selected) Box(
            Modifier.align(Alignment.BottomEnd).padding(5.dp).size(23.dp)
                .background(Color.White, RoundedCornerShape(50)).padding(1.5.dp)
                .background(Accent, RoundedCornerShape(50)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Check, "Выбрано", Color.White, 14.dp) }
    }
}

/** Большая обложка альбома с названием поверх, как в «Фото» на айфоне. */
@Composable
private fun Hero(cover: Media, shelf: Shelf, onPlay: () -> Unit, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(0.82f).clickable(onClick = onClick)) {
        Thumb(cover, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f)),
            ),
        )
        Row(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Label(shelf.title, size = 32.sp, color = Color.White, weight = FontWeight.Bold)
                Label("Объектов: ${shelf.items.size}", size = 14.sp, color = Color.White, weight = FontWeight.Medium)
            }
            Box(
                Modifier.size(46.dp).liquid().background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(50))
                    .clickable(onClickLabel = "Слайд-шоу", onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Play, "Слайд-шоу", Color.White, 22.dp) }
        }
    }
}

@Composable
private fun CollectionsPage(media: List<Media>, shelves: List<Shelf>, onOpen: (String) -> Unit) {
    val bars = WindowInsets.systemBars.asPaddingValues()
    val albums = shelves.filter { it.key.startsWith("b:") }
    val types = shelves.filterNot { it.key.startsWith("b:") }
    val card = if (screenColor() == Color.Black) Color(0xFF1C1C1E) else Color.White
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = bars.calculateTopPadding() + 70.dp, bottom = bars.calculateBottomPadding() + 100.dp),
    ) {
        if (media.isNotEmpty()) {
            item { SectionTitle("Недавние дни") }
            item {
                val format = SimpleDateFormat("d MMMM", Locale("ru"))
                val days = media.groupBy { format.format(Date(it.dateMs)) }.entries.take(10).toList()
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(days) { (day, list) ->
                        Box(
                            Modifier.size(230.dp, 290.dp).clip(RoundedCornerShape(22.dp))
                                .clickable { onOpen("b:${list[0].bucketId}") },
                        ) {
                            Thumb(list[0], Modifier.fillMaxSize())
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.65f)),
                                ),
                            )
                            Label(day, Modifier.align(Alignment.BottomStart).padding(16.dp), 20.sp, Color.White, FontWeight.Bold)
                        }
                    }
                }
            }
            item { SectionTitle("Альбомы") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(albums.chunked(2), key = { it[0].key }) { pair ->
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            pair.forEach { album ->
                                Column(Modifier.width(166.dp).clickable { onOpen(album.key) }) {
                                    Thumb(album.items[0], Modifier.size(166.dp).clip(RoundedCornerShape(18.dp)))
                                    Label(album.title, Modifier.padding(top = 6.dp), 15.sp, weight = FontWeight.Medium)
                                    Label("${album.items.size}", size = 13.sp, color = Color.Gray)
                                }
                            }
                        }
                    }
                }
            }
            item { SectionTitle("Типы медиафайлов") }
            item {
                Column(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(24.dp)).background(card)) {
                    types.forEach { type ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpen(type.key) }.padding(18.dp, 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(type.icon, null, Accent, 22.dp)
                            Label(type.title, Modifier.weight(1f).padding(start = 14.dp), 17.sp)
                            Label("${type.items.size}", Modifier.padding(end = 6.dp), color = Color.Gray)
                            Icon(Icons.Chevron, null, Color.Gray, 16.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Label(text, Modifier.padding(start = 16.dp, top = 22.dp, bottom = 10.dp), 22.sp, weight = FontWeight.Bold)
}

@Composable
private fun PillKey(icon: ImageVector, label: String, tint: Color, onPlaced: (Rect) -> Unit, onClick: () -> Unit) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier.size(38.dp).onGloballyPositioned { bounds = it.boundsInRoot() }
            .clickable(onClickLabel = label) { onPlaced(bounds); onClick() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint, 20.dp) }
}

@Composable
private fun MenuRow(text: String, checked: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(18.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(30.dp)) { if (checked) Icon(Icons.Check, null, contentColor(), 18.dp) }
        Label(text, size = 17.sp)
    }
}

@Composable
private fun SelectedSheet(list: List<Media>, onDone: () -> Unit, onToggle: (Long) -> Unit, onClear: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures {} }.statusBarsPadding().padding(top = 8.dp)
            .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)).background(screenColor()).navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Icon(Icons.Grid, null, contentColor()) }
            Label("Выбрано: ${list.size}", Modifier.weight(1f), weight = FontWeight.SemiBold, align = TextAlign.Center)
            Box(
                Modifier.size(44.dp).liquid().background(Accent, RoundedCornerShape(50)).clickable(onClick = onDone),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Check, "Готово", Color.White) }
        }
        Box(Modifier.weight(1f)) {
            PhotoGrid(list, 3, rememberLazyGridState(), Modifier, PaddingValues()) { item ->
                Cell(item, selecting = true, selected = true) { onToggle(item.id) }
            }
        }
        Box(
            Modifier.align(Alignment.CenterHorizontally).padding(12.dp).liquid()
                .background(contentColor().copy(alpha = 0.08f), RoundedCornerShape(50))
                .clickable(onClick = onClear).padding(22.dp, 13.dp),
        ) { Label("Снять выбор", weight = FontWeight.SemiBold) }
    }
}
