package com.liquid.gallery.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import java.io.File
import kotlin.math.max

data class Media(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val mime: String,
    val dateMs: Long,
    val durationMs: Long,
    val bucketId: Long,
    val bucket: String,
    val favorite: Boolean,
    val name: String,
    val size: Long,
    val width: Int,
    val height: Int,
)

fun loadMedia(context: Context): List<Media> {
    val columns = arrayOf(
        "_id", "media_type", "date_added", "datetaken", "duration",
        "bucket_id", "bucket_display_name", "is_favorite", "mime_type", "_display_name", "_size", "width", "height",
    )
    val result = ArrayList<Media>()
    context.contentResolver.query(
        MediaStore.Files.getContentUri("external"), columns,
        "media_type IN (1, 3)", null, "date_added DESC",
    )?.use { c ->
        while (c.moveToNext()) {
            val id = c.getLong(0)
            val video = c.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
            val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val taken = c.getLong(3)
            result += Media(
                id = id,
                uri = ContentUris.withAppendedId(base, id),
                isVideo = video,
                mime = c.getString(8) ?: if (video) "video/*" else "image/*",
                dateMs = if (taken > 0) taken else c.getLong(2) * 1000,
                durationMs = c.getLong(4),
                bucketId = c.getLong(5),
                bucket = c.getString(6) ?: "Без названия",
                favorite = c.getInt(7) == 1,
                name = c.getString(9) ?: "",
                size = c.getLong(10),
                width = c.getInt(11),
                height = c.getInt(12),
            )
        }
    }
    return result.sortedByDescending { it.dateMs }
}

object Thumbs {
    val cache = object : LruCache<Uri, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: Uri, value: Bitmap) = value.byteCount
    }

    fun load(context: Context, uri: Uri): Bitmap? = cache.get(uri) ?: runCatching {
        context.contentResolver.loadThumbnail(uri, Size(384, 384), null)
    }.getOrNull()?.also { cache.put(uri, it) }
}

fun decodeImage(context: Context, uri: Uri, maxSide: Int = 2560): Bitmap? = runCatching {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val side = max(info.size.width, info.size.height)
        if (side > maxSide) {
            val k = maxSide.toFloat() / side
            decoder.setTargetSize(
                (info.size.width * k).toInt().coerceAtLeast(1),
                (info.size.height * k).toInt().coerceAtLeast(1),
            )
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}.getOrNull()

/** Всегда создаёт новый файл, оригинал не трогается. */
private fun publish(context: Context, collection: Uri, values: ContentValues, write: (java.io.OutputStream) -> Unit): Uri {
    val resolver = context.contentResolver
    values.put(MediaStore.MediaColumns.IS_PENDING, 1)
    val uri = resolver.insert(collection, values) ?: error("Не удалось создать файл")
    try {
        resolver.openOutputStream(uri)!!.use(write)
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
    return uri
}

fun saveImage(context: Context, bitmap: Bitmap): Uri = publish(
    context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
    ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "LG_${System.currentTimeMillis()}.jpg")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/LiquidGallery")
    },
) { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }

fun saveVideo(context: Context, file: File): Uri = publish(
    context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
    ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "LG_${System.currentTimeMillis()}.mp4")
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/LiquidGallery")
    },
) { out -> file.inputStream().use { it.copyTo(out) } }
