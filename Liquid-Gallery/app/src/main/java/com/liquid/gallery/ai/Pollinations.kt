package com.liquid.gallery.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Правка фото по тексту через открытый API Pollinations. Нужен свой ключ с enter.pollinations.ai. */
object Pollinations {
    private const val ENDPOINT = "https://gen.pollinations.ai/v1/images/edits"
    private const val MODEL = "klein"

    fun edit(image: Bitmap, prompt: String, key: String): Bitmap {
        val k = minOf(1f, 1536f / maxOf(image.width, image.height))
        val scaled = Bitmap.createScaledBitmap(image, (image.width * k).toInt(), (image.height * k).toInt(), true)
        val jpeg = ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()

        val boundary = "lg${System.nanoTime()}"
        val body = ByteArrayOutputStream()
        fun text(s: String) = body.write(s.toByteArray())
        fun field(name: String, value: String) =
            text("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
        field("prompt", prompt)
        field("model", MODEL)
        text("--$boundary\r\nContent-Disposition: form-data; name=\"image\"; filename=\"photo.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
        body.write(jpeg)
        text("\r\n--$boundary--\r\n")

        val connection = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 20_000
            connection.readTimeout = 180_000
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.outputStream.use { it.write(body.toByteArray()) }

            val code = connection.responseCode
            if (code != 200) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                error(
                    when (code) {
                        401, 403 -> "Ключ не подошёл (HTTP $code)"
                        402 -> "На ключе закончился баланс"
                        429 -> "Слишком часто, подождите немного"
                        else -> "Сервис ответил HTTP $code: ${detail.take(200)}"
                    },
                )
            }
            val item = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                .getJSONArray("data").getJSONObject(0)
            val bytes = item.optString("b64_json").takeIf { it.isNotEmpty() }
                ?.let { Base64.decode(it, Base64.DEFAULT) }
                ?: URL(item.getString("url")).openStream().use { it.readBytes() }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("Сервис прислал не картинку")
        } finally {
            connection.disconnect()
        }
    }
}
