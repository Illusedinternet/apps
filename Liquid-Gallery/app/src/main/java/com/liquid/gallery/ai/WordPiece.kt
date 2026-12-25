package com.liquid.gallery.ai

/** Токенизатор DistilBERT multilingual cased: без понижения регистра и без снятия диакритики. */
class WordPiece(vocabulary: List<String>) {
    private val ids = HashMap<String, Int>(vocabulary.size * 2).apply { vocabulary.forEachIndexed { i, w -> put(w, i) } }
    private val unknown = ids.getValue("[UNK]")

    fun encode(text: String, maxLength: Int = 128): LongArray {
        val words = ArrayList<String>()
        val word = StringBuilder()
        fun flush() { if (word.isNotEmpty()) { words += word.toString(); word.clear() } }
        for (c in text) when {
            c.isWhitespace() -> flush()
            isPunctuation(c) || Character.isIdeographic(c.code) -> { flush(); words += c.toString() }
            !c.isISOControl() -> word.append(c)
        }
        flush()

        val result = ArrayList<Long>()
        result += ids.getValue("[CLS]").toLong()
        for (w in words) result += pieces(w).map(Int::toLong)
        val cut = result.take(maxLength - 1) + ids.getValue("[SEP]").toLong()
        return cut.toLongArray()
    }

    private fun pieces(word: String): List<Int> {
        if (word.length > 100) return listOf(unknown)
        val out = ArrayList<Int>()
        var start = 0
        while (start < word.length) {
            var end = word.length
            var id: Int? = null
            while (end > start) {
                id = ids[(if (start > 0) "##" else "") + word.substring(start, end)]
                if (id != null) break
                end--
            }
            out += id ?: return listOf(unknown)
            start = end
        }
        return out
    }

    private fun isPunctuation(c: Char): Boolean {
        val code = c.code
        if (code in 33..47 || code in 58..64 || code in 91..96 || code in 123..126) return true
        return when (Character.getType(c).toByte()) {
            Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
            Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
            Character.OTHER_PUNCTUATION,
            -> true
            else -> false
        }
    }
}
