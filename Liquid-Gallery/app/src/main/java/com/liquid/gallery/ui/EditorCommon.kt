package com.liquid.gallery.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.liquid.gallery.glass.*

@Composable
fun EditorScaffold(
    title: String,
    ambient: Bitmap?,
    busy: String?,
    canSave: Boolean,
    onClose: () -> Unit,
    onSave: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
    panel: @Composable ColumnScope.(Backdrop) -> Unit,
    dimBusy: Boolean = true,
) {
    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures {} }) {
        // Размытая копия кадра на фоне, чтобы стеклу было что преломлять.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            ambient?.let {
                Image(
                    it.asImageBitmap(), null, Modifier.fillMaxSize().blur(50.dp),
                    contentScale = ContentScale.Crop, alpha = 0.45f,
                )
            }
        }
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(14.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIcon(backdrop, Icons.Close, "Закрыть", onMedia = true, onClick = onClose)
                Label(
                    title, Modifier.weight(1f), 17.sp, Color.White, FontWeight.SemiBold,
                    androidx.compose.ui.text.style.TextAlign.Center,
                )
                GlassIcon(
                    backdrop, Icons.Check, "Сохранить копию", onMedia = true,
                    color = if (canSave) Color(0xFFFFD60A) else Color.Gray,
                ) { if (canSave && busy == null) onSave() }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center, content = content)
            Column(
                Modifier.padding(10.dp).fillMaxWidth()
                    .glass(backdrop, RoundedCornerShape(30.dp), onMedia = true).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { panel(backdrop) }
        }
        if (!dimBusy) busy?.let {
            Box(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(50)).padding(18.dp, 10.dp),
            ) { Label(it, size = 14.sp, color = Color.White, align = androidx.compose.ui.text.style.TextAlign.Center) }
        }
        if (dimBusy) busy?.let {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pointerInput(Unit) { detectTapGestures {} },
                contentAlignment = Alignment.Center,
            ) { Label(it, Modifier.padding(32.dp), color = Color.White, weight = FontWeight.SemiBold) }
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.liquid().background(
            if (selected) Accent else Color.White.copy(alpha = 0.14f), RoundedCornerShape(50),
        ).clickable(onClick = onClick).padding(16.dp, 10.dp),
    ) { Label(text, size = 14.sp, color = Color.White, weight = FontWeight.Medium) }
}
