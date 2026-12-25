package com.liquid.gallery.ai

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.liquid.gallery.data.Media
import com.liquid.gallery.data.Thumbs
import com.liquid.gallery.data.decodeImage
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Индекс для умного поиска: векторы CLIP и ИИ-описания. Живёт, пока открыто приложение. */
object SmartIndex {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val vectors = ConcurrentHashMap<Long, FloatArray>()
    private val descriptions = ConcurrentHashMap<Long, String>()
    private var job: Job? = null
    private var loaded = false

    var status by mutableStateOf("")
        private set
    var describing by mutableStateOf("")
        private set
    /** Растёт при изменениях, чтобы поиск и экраны обновлялись. */
    var version by mutableIntStateOf(0)
        private set

    private fun vectorFile(context: Context) = File(context.filesDir, "index.bin")
    private fun textFile(context: Context) = File(context.filesDir, "descriptions.json")

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            DataInputStream(vectorFile(context).inputStream().buffered()).use { input ->
                repeat(input.readInt()) {
                    val id = input.readLong()
                    vectors[id] = FloatArray(512) { input.readFloat() }
                }
            }
        }
        runCatching {
            val json = JSONObject(textFile(context).readText())
            json.keys().forEach { descriptions[it.toLong()] = json.getString(it) }
        }
        version++
    }

    @Synchronized
    private fun save(context: Context) {
        val temp = File(context.filesDir, "index.tmp")
        DataOutputStream(temp.outputStream().buffered()).use { out ->
            val snapshot = vectors.entries.toList()
            out.writeInt(snapshot.size)
            for ((id, vector) in snapshot) {
                out.writeLong(id)
                vector.forEach(out::writeFloat)
            }
        }
        temp.renameTo(vectorFile(context))
        textFile(context).writeText(JSONObject(descriptions.mapKeys { it.key.toString() } as Map<*, *>).toString())
    }

    val indexed get() = vectors.size
    val described get() = descriptions.size
    fun description(id: Long): String? = descriptions[id]

    /** Скачивает модели при необходимости и доиндексирует новые фото. */
    fun start(context: Context, media: List<Media>) {
        val app = context.applicationContext
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                load(app)
                if (!Clip.isReady(app)) {
                    withContext(Dispatchers.IO) { Clip.download(app) { status = "Скачиваю модели: $it%" } }
                }
                val todo = media.filter { !vectors.containsKey(it.id) }
                todo.forEachIndexed { i, item ->
                    ensureActive()
                    status = "Изучаю фото: ${i + 1} из ${todo.size}"
                    runCatching {
                        val bitmap = Thumbs.load(app, item.uri) ?: return@runCatching
                        vectors[item.id] = Clip.image(app, bitmap)
                    }
                    if (i % 25 == 24) { save(app); version++ }
                }
                save(app)
                status = "Готово: ${vectors.size}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Ошибка: ${e.message}"
            }
            version++
        }
    }

    fun stop() { job?.cancel(); status = "" }

    fun deleteAll(context: Context) {
        stop()
        vectors.clear()
        vectorFile(context).delete()
        Clip.delete(context)
        version++
    }

    fun clearDescriptions(context: Context) {
        descriptions.clear()
        textFile(context).delete()
        version++
    }

    suspend fun describe(context: Context, media: Media, key: String) = withContext(Dispatchers.IO) {
        load(context)
        val bitmap = (if (media.isVideo) Thumbs.load(context, media.uri) else decodeImage(context, media.uri, 768))
            ?: error("Не удалось открыть файл")
        descriptions[media.id] = Pollinations.describe(bitmap, key)
        save(context)
        version++
    }

    /** Описывает следующую порцию новых фото. Только по явному нажатию: фото уходят на сервер. */
    fun describeBatch(context: Context, media: List<Media>, key: String, count: Int = 20) {
        val app = context.applicationContext
        if (describing.isNotEmpty() && !describing.startsWith("Ошибка")) return
        describing = "Начинаю…"
        scope.launch {
            try {
                load(app)
                val todo = media.filter { !it.isVideo && !descriptions.containsKey(it.id) }.take(count)
                todo.forEachIndexed { i, item ->
                    describing = "Описываю: ${i + 1} из ${todo.size}"
                    describe(app, item, key)
                }
                describing = ""
            } catch (e: Exception) {
                describing = "Ошибка: ${e.message}"
            }
        }
    }

    /** Лучшие совпадения по смыслу, от самых похожих. */
    fun search(context: Context, query: String, media: List<Media>): List<Media> {
        if (query.isBlank() || vectors.isEmpty() || !Clip.isReady(context)) return emptyList()
        val wanted = Clip.text(context, query.trim())
        val scored = media.mapNotNull { item ->
            val v = vectors[item.id] ?: return@mapNotNull null
            var dot = 0f
            for (i in v.indices) dot += v[i] * wanted[i]
            item to dot
        }.sortedByDescending { it.second }
        val best = scored.firstOrNull()?.second ?: return emptyList()
        // Порог подобран под CLIP: несовпадения обычно ниже 0.23.
        return scored.takeWhile { it.second >= maxOf(0.232f, best - 0.035f) }.take(90).map { it.first }
    }
}
