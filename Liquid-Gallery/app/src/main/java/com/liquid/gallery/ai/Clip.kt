package com.liquid.gallery.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.sqrt

/**
 * Поиск по содержимому на самом телефоне: CLIP ViT-B/32 для картинок и его многоязычный
 * текстовый энкодер (понимает русский). Фото никуда не отправляются.
 */
object Clip {
    private class Part(val name: String, val url: String, val sha256: String, val size: Long)

    private const val TEXT = "https://huggingface.co/sentence-transformers/clip-ViT-B-32-multilingual-v1/resolve/58edf8cada9e398793dca955574a48cbb7f18be2"
    private const val VISION = "https://huggingface.co/Xenova/clip-vit-base-patch32/resolve/6b7c523703ae26e39be4b03774966f8571c7f523"

    private val parts = listOf(
        Part("clip_text.onnx", "$TEXT/onnx/model_quint8_avx2.onnx", "fbc8fbeaa5237d96bd1bf430057c70d34de8334a463e933a5faa305f6caeed9c", 135_377_779),
        Part("clip_dense.safetensors", "$TEXT/2_Dense/model.safetensors", "d12568dc7300970a4d3dbb49068ad16cd89b99840b74b026f8e48071e9414f74", 1_572_984),
        Part("clip_vocab.txt", "$TEXT/vocab.txt", "fe0fda7c425b48c516fc8f160d594c8022a0808447475c1a7c6d6479763f310c", 995_526),
        Part("clip_vision.onnx", "$VISION/onnx/vision_model_quantized.onnx", "583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299", 89_117_001),
    )

    private val env by lazy { OrtEnvironment.getEnvironment() }
    private var vision: OrtSession? = null
    private var text: OrtSession? = null
    private var tokenizer: WordPiece? = null
    private var dense: FloatArray? = null

    private fun file(context: Context, name: String) = File(context.filesDir, name)
    fun isReady(context: Context) = parts.all { file(context, it.name).exists() }

    fun download(context: Context, progress: (Int) -> Unit) {
        val total = parts.sumOf { it.size }
        var before = 0L
        for (part in parts) {
            download(part.url, part.sha256, file(context, part.name)) { progress(((before + it) * 100 / total).toInt()) }
            before += part.size
        }
    }

    @Synchronized
    fun delete(context: Context) {
        vision?.close(); text?.close(); vision = null; text = null
        parts.forEach { file(context, it.name).delete() }
    }

    private fun session(context: Context, name: String) =
        OrtSession.SessionOptions().use { env.createSession(file(context, name).absolutePath, it) }

    private fun normalized(v: FloatArray): FloatArray {
        var sum = 0f
        for (x in v) sum += x * x
        val length = sqrt(sum).coerceAtLeast(1e-6f)
        for (i in v.indices) v[i] /= length
        return v
    }

    @Synchronized
    fun image(context: Context, source: Bitmap): FloatArray {
        val session = vision ?: session(context, "clip_vision.onnx").also { vision = it }
        // Короткая сторона до 224, затем обрезка по центру.
        val k = 224f / minOf(source.width, source.height)
        val scaled = Bitmap.createScaledBitmap(
            source, maxOf(224, (source.width * k).toInt()), maxOf(224, (source.height * k).toInt()), true,
        )
        val pixels = IntArray(224 * 224)
        scaled.getPixels(pixels, 0, 224, (scaled.width - 224) / 2, (scaled.height - 224) / 2, 224, 224)
        val mean = floatArrayOf(0.48145466f, 0.4578275f, 0.40821073f)
        val std = floatArrayOf(0.26862954f, 0.26130258f, 0.27577711f)
        val input = FloatArray(3 * pixels.size)
        pixels.forEachIndexed { i, c ->
            for (ch in 0..2) input[ch * pixels.size + i] = ((c shr (16 - 8 * ch) and 0xFF) / 255f - mean[ch]) / std[ch]
        }
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, 224, 224)).use { tensor ->
            session.run(mapOf("pixel_values" to tensor)).use { out ->
                val vector = FloatArray(512)
                (out.get("image_embeds").get() as OnnxTensor).floatBuffer.get(vector)
                return normalized(vector)
            }
        }
    }

    @Synchronized
    fun text(context: Context, query: String): FloatArray {
        val session = text ?: session(context, "clip_text.onnx").also { text = it }
        val tokens = tokenizer
            ?: WordPiece(file(context, "clip_vocab.txt").readLines()).also { tokenizer = it }
        val weights = dense ?: weights(file(context, "clip_dense.safetensors")).also { dense = it }
        val ids = tokens.encode(query)
        val shape = longArrayOf(1, ids.size.toLong())
        OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape).use { input ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(ids.size) { 1 }), shape).use { mask ->
                session.run(mapOf("input_ids" to input, "attention_mask" to mask)).use { out ->
                    val hidden = (out.get(0) as OnnxTensor).floatBuffer
                    val mean = FloatArray(768)
                    for (t in ids.indices) for (j in 0 until 768) mean[j] += hidden.get(t * 768 + j) / ids.size
                    val result = FloatArray(512) { row ->
                        var sum = 0f
                        for (j in 0 until 768) sum += weights[row * 768 + j] * mean[j]
                        sum
                    }
                    return normalized(result)
                }
            }
        }
    }

    private fun weights(file: File): FloatArray {
        val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val headerLength = bytes.long.toInt()
        val header = JSONObject(String(bytes.array(), 8, headerLength))
        val start = header.getJSONObject("linear.weight").getJSONArray("data_offsets").getInt(0)
        bytes.position(8 + headerLength + start)
        return FloatArray(512 * 768).also { bytes.asFloatBuffer().get(it) }
    }
}
