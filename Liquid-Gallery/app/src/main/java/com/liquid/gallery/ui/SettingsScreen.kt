package com.liquid.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.liquid.gallery.Settings
import com.liquid.gallery.ai.Lama
import com.liquid.gallery.ai.SmartIndex
import com.liquid.gallery.data.Media
import com.liquid.gallery.glass.*

@Composable
fun SettingsScreen(settings: Settings, media: List<Media>, onClose: () -> Unit) {
    val context = LocalContext.current
    val backdrop = rememberLayerBackdrop()
    var lamaReady by remember { mutableStateOf(Lama.isReady(context)) }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { SmartIndex.load(context) }

    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures {} }) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(screenColor())) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
                    .navigationBarsPadding().imePadding().padding(16.dp).padding(top = 52.dp),
            ) {
                Label("Настройки", size = 28.sp, weight = FontWeight.Bold)

                Section("Оформление") {
                    Choice("Тема", listOf("Авто", "Светлая", "Тёмная"), settings.theme.ordinal) {
                        settings.theme = ThemeMode.entries[it]
                    }
                    Choice("Колонок в сетке", listOf("2", "3", "4", "5"), settings.columns - 2) { settings.columns = it + 2 }
                    Toggle("Новые фото снизу, как на айфоне", settings.newestAtBottom) { settings.newestAtBottom = it }
                }
                Section("Видео и слайд-шоу") {
                    Toggle("Запускать видео сразу", settings.autoplay) { settings.autoplay = it }
                    Toggle("Повторять видео", settings.loop) { settings.loop = it }
                    Toggle("Открывать без звука", settings.startMuted) { settings.startMuted = it }
                    val seconds = listOf(2, 3, 5, 8)
                    Choice("Кадр в слайд-шоу, секунд", seconds.map { "$it" }, seconds.indexOf(settings.slideSeconds)) {
                        settings.slideSeconds = seconds[it]
                    }
                }
                Section("Умный поиск") {
                    Toggle("Искать по тому, что на фото", settings.smartSearch) {
                        settings.smartSearch = it
                        if (it) SmartIndex.start(context, media) else SmartIndex.stop()
                    }
                    Note("Работает на телефоне, фото никуда не отправляются. Модели скачиваются один раз, около 227 МБ: лучше по Wi-Fi.")
                    val count = remember(SmartIndex.version) { SmartIndex.indexed }
                    if (SmartIndex.status.isNotEmpty()) Note(SmartIndex.status) else if (count > 0) Note("Изучено: $count")
                    if (count > 0 || SmartIndex.status.startsWith("Ошибка")) Action("Удалить модели и индекс") {
                        settings.smartSearch = false
                        SmartIndex.deleteAll(context)
                    }
                }
                Section("ИИ-описания") {
                    Toggle("Описывать фото словами", settings.descriptions) { settings.descriptions = it }
                    Note("Онлайн-сервис Pollinations: фото отправляются на сервер и расходуют баланс вашего ключа. Описания появляются в сведениях о фото и в поиске.")
                    if (settings.descriptions) {
                        KeyField(settings.apiKey) { settings.apiKey = it }
                        val count = remember(SmartIndex.version) { SmartIndex.described }
                        Note(SmartIndex.describing.ifEmpty { "Описано: $count" })
                        if (settings.apiKey.isNotBlank()) Action("Описать ещё 20 новых фото") {
                            SmartIndex.describeBatch(context, media, settings.apiKey)
                        }
                        if (count > 0) Action("Удалить описания") { SmartIndex.clearDescriptions(context) }
                    }
                }
                Section("ИИ-ластик") {
                    Note(if (lamaReady) "Модель скачана (93 МБ)." else "Модель скачается при первом стирании (93 МБ).")
                    if (lamaReady) Action("Удалить модель") { Lama.delete(context); lamaReady = false }
                }
                Section("О приложении") { Note("Liquid Галерея 1.1. Стекло: AndroidLiquidGlass, анимации: liquid-glass.") }
            }
        }
        GlassIcon(backdrop, Icons.Back, "Назад", Modifier.statusBarsPadding().padding(16.dp, 8.dp), size = 40.dp, onClick = onClose)
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Label(title, Modifier.padding(start = 12.dp, top = 22.dp, bottom = 8.dp), 14.sp, Color.Gray, FontWeight.SemiBold)
    Column(
        Modifier.fillMaxWidth().background(
            if (screenColor() == Color.Black) Color(0xFF1C1C1E) else Color.White, RoundedCornerShape(24.dp),
        ).padding(16.dp, 8.dp),
        content = content,
    )
}

@Composable
private fun Toggle(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(title, Modifier.weight(1f).padding(end = 12.dp))
        Box(
            Modifier.size(51.dp, 31.dp).liquid()
                .background(if (on) Color(0xFF34C759) else Color.Gray.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(2.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(27.dp).background(Color.White, RoundedCornerShape(50))) }
    }
}

@Composable
private fun Choice(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(title)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, name ->
                Box(
                    Modifier.liquid().background(
                        if (i == selected) Accent else Color.Gray.copy(alpha = 0.18f), RoundedCornerShape(50),
                    ).clickable { onSelect(i) }.padding(16.dp, 9.dp),
                ) { Label(name, size = 14.sp, color = if (i == selected) Color.White else contentColor()) }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Label(text, Modifier.padding(vertical = 6.dp), 13.sp, Color.Gray)

@Composable
private fun Action(text: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().liquid().clickable(onClick = onClick).padding(vertical = 11.dp)) {
        Label(text, color = Accent)
    }
}

@Composable
private fun KeyField(value: String, onChange: (String) -> Unit) {
    BasicTextField(
        value, onChange,
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .background(Color.Gray.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).padding(14.dp),
        singleLine = true,
        textStyle = TextStyle(color = contentColor(), fontSize = 15.sp),
        cursorBrush = SolidColor(Accent),
        visualTransformation = PasswordVisualTransformation(),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Label("Ключ с enter.pollinations.ai", size = 15.sp, color = Color.Gray)
                inner()
            }
        },
    )
}
