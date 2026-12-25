package com.liquid.gallery

import com.liquid.gallery.ai.WordPiece
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Эталонные номера получены токенизатором transformers. Словарь скачивает сборка. */
class WordPieceTest {
    @Test
    fun matchesReference() {
        val file = File("build/vocab.txt")
        assertTrue("vocab.txt не скачан", file.exists())
        val tokenizer = WordPiece(file.readLines())
        fun check(text: String, vararg ids: Long) = assertArrayEquals(text, ids, tokenizer.encode(text))
        check("красный цвет", 101, 551, 56680, 11092, 63635, 102)
        check("синий цвет", 101, 21536, 11550, 63635, 102)
        check("закат над морем", 101, 10234, 47024, 12614, 27165, 10241, 102)
        check("кошка", 101, 59781, 21081, 102)
        check("Ёлка, снег и подарки!", 101, 495, 30699, 117, 558, 10695, 10823, 549, 11429, 12766, 10648, 106, 102)
        check("фото с iPhone 15 (копия).", 101, 561, 19517, 558, 37167, 10208, 113, 59781, 48152, 114, 119, 102)
    }
}
