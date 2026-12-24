package com.liquid.gallery.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * ИИ-ластик на самом телефоне: модель LaMa (Apache-2.0) в упаковке OpenCV.
 * Скачивается один раз (~93 МБ), фото никуда не отправляются.
 */
object Lama {
    private const val URL_MODEL =
        "https://huggingface.co/opencv/inpainting_lama/resolve/aee6d22f0a13e5e35af1c9a1c3afd62841fc6f3f/inpainting_lama_2025jan.onnx"
    private const val SHA256 = "7df918ac3921d3daf0aae1d219776cf0dc4e4935f035af81841b40adcf74fdf2"
    private const val SIDE = 512

    private fun file(context: Context) = File(context.filesDir, "lama.onnx")
    fun isReady(context: Context) = file(context).exists()

    fun download(context: Context, progress: (Int) -> Unit) {
        val part = File(context.filesDir, "lama.part")
        val connection = URL(URL_MODEL).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        try {
            check(connection.responseCode == 200) { "Ошибка загрузки: HTTP ${connection.responseCode}" }
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: 92_591_623L
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        progress((done * 100 / total).toInt())
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            check(hash == SHA256) { "Модель скачалась с ошибкой, попробуйте ещё раз" }
            check(part.renameTo(file(context))) { "Не удалось сохранить модель" }
        } finally {
            part.delete()
            connection.disconnect()
        }
    }

    /** mask того же размера, что и image; всё непрозрачное в ней стирается. */
    fun erase(context: Context, image: Bitmap, mask: Bitmap): Bitmap {
        val w = image.width
        val h = image.height
        val pixels = IntArray(w * h).also { mask.getPixels(it, 0, w, 0, 0, w, h) }
        var left = w; var top = h; var right = -1; var bottom = -1
        for (y in 0 until h) for (x in 0 until w) if (pixels[y * w + x] ushr 24 > 0) {
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
        }
        check(right >= 0) { "Сначала закрасьте то, что нужно стереть" }

        // Берём квадрат вокруг закрашенного, а не всё фото: так результат заметно чётче.
        val side = (maxOf(right - left, bottom - top) * 2).coerceAtLeast(SIDE)
        val cw = minOf(side, w)
        val ch = minOf(side, h)
        val cx = ((left + right) / 2 - cw / 2).coerceIn(0, w - cw)
        val cy = ((top + bottom) / 2 - ch / 2).coerceIn(0, h - ch)

        val area = Rect(cx, cy, cx + cw, cy + ch)
        fun crop(source: Bitmap): Bitmap {
            val out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(source, area, Rect(0, 0, SIDE, SIDE), Paint(Paint.FILTER_BITMAP_FLAG))
            return out
        }
        val small = IntArray(SIDE * SIDE).also { crop(image).getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }
        val smallMask = IntArray(SIDE * SIDE).also { crop(mask).getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }

        fun floats(count: Int) = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val n = SIDE * SIDE
        val input = floats(3 * n)
        val hole = floats(n)
        for (i in 0 until n) {
            val c = small[i]
            input.put(i, Color.red(c) / 255f)
            input.put(n + i, Color.green(c) / 255f)
            input.put(2 * n + i, Color.blue(c) / 255f)
            hole.put(i, if (smallMask[i] ushr 24 > 0) 1f else 0f)
        }

        val env = OrtEnvironment.getEnvironment()
        val result = IntArray(n)
        OrtSession.SessionOptions().use { options ->
            env.createSession(file(context).absolutePath, options).use { session ->
                OnnxTensor.createTensor(env, input, longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong())).use { imageTensor ->
                    OnnxTensor.createTensor(env, hole, longArrayOf(1, 1, SIDE.toLong(), SIDE.toLong())).use { maskTensor ->
                        session.run(mapOf("image" to imageTensor, "mask" to maskTensor)).use { outputs ->
                            val out = (outputs[0] as OnnxTensor).floatBuffer
                            fun channel(i: Int) = out.get(i).toInt().coerceIn(0, 255)
                            for (i in 0 until n) result[i] = Color.rgb(channel(i), channel(n + i), channel(2 * n + i))
                        }
                    }
                }
            }
        }

        // Возвращаем на место только закрашенные пиксели, остальное остаётся как было.
        val filled = Bitmap.createBitmap(result, SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val patch = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        Canvas(patch).apply {
            drawBitmap(filled, null, Rect(0, 0, cw, ch), Paint(Paint.FILTER_BITMAP_FLAG))
            drawBitmap(mask, area, Rect(0, 0, cw, ch), Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        }
        val out = image.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawBitmap(patch, cx.toFloat(), cy.toFloat(), null)
        return out
    }
}
