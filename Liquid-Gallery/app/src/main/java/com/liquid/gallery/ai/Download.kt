package com.liquid.gallery.ai

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Скачивает файл модели один раз и проверяет контрольную сумму. */
fun download(url: String, sha256: String, target: File, progress: (Long) -> Unit) {
    if (target.exists()) return
    val part = File(target.path + ".part")
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 20_000
    connection.readTimeout = 60_000
    try {
        check(connection.responseCode == 200) { "Ошибка загрузки: HTTP ${connection.responseCode}" }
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
                    progress(done)
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        check(hash == sha256) { "Файл скачался с ошибкой, попробуйте ещё раз" }
        check(part.renameTo(target)) { "Не удалось сохранить файл" }
    } finally {
        part.delete()
        connection.disconnect()
    }
}
