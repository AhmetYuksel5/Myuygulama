package com.ahmety.uygulama.feature.vocab

import com.ahmety.uygulama.core.ai.WordInfo
import com.ahmety.uygulama.core.database.entity.VocabProgressEntity
import com.ahmety.uygulama.core.model.VocabSource
import com.ahmety.uygulama.core.model.VocabStatus
import com.ahmety.uygulama.core.model.VocabWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kartın bilgisi, tekrar satırı ve arama için saf kurallar. */
class VocabCardRulesTest {

    private fun row(word: String, status: VocabStatus, updatedAt: Long, reviewed: Long? = null) =
        VocabProgressEntity(word = word, status = status.name, updatedAt = updatedAt, lastReviewedAt = reviewed)

    @Test
    fun `yazimi farkli satirlar tek kart`() {
        val byCard = schedulesByCard(
            listOf(
                row("however", VocabStatus.KNOWN, updatedAt = 10, reviewed = 10),
                // Sonradan yalnız geçilmiş boş satır, öğrenilmiş olanın önüne geçmiyor.
                row("However", VocabStatus.NEW, updatedAt = 20),
            ),
        )
        assertEquals(1, byCard.size)
        assertEquals(VocabStatus.KNOWN, byCard.values.single().status)
    }

    @Test
    fun `iki kararli satirdan yenisi gecerli`() {
        val byCard = schedulesByCard(
            listOf(
                row("However", VocabStatus.LEARNING, updatedAt = 20, reviewed = 20),
                row("however", VocabStatus.KNOWN, updatedAt = 10, reviewed = 10),
            ),
        )
        assertEquals(VocabStatus.LEARNING, byCard.values.single().status)
    }

    @Test
    fun `duzenleme yalniz degisen alani yaziyor`() {
        val original = VocabWord(word = "plump", meaning = "", root = "eski")
        val edited = original.copy(meaning = "dolgun", root = "")
        // Pencere açıkken örnekler ve başka bir anlam geldi.
        val current = original.copy(meaning = "tombul", examples = listOf("a plump cat"))
        val merged = mergeEdit(current, original, edited)
        assertEquals("dolgun", merged.meaning)
        assertEquals(listOf("a plump cat"), merged.examples)
        // Bilerek boşaltılan alan boş kalıyor.
        assertEquals("", merged.root)
    }

    @Test
    fun `gec gelen bilgi elle yazilani ezmiyor`() {
        val card = VocabWord(word = "plump", meaning = "dolgun")
        val info = WordInfo(
            word = "plump", meaning = "tombul", definition = "round", examples = listOf("a plump cat"),
            related = emptyList(), synonyms = emptyList(), antonyms = emptyList(), root = "",
            family = emptyList(), confusions = emptyList(), collocations = emptyList(),
        )
        val filled = fillBlanks(card, info)
        assertEquals("dolgun", filled.meaning)
        assertEquals("round", filled.definition)
        assertEquals(listOf("a plump cat"), filled.examples)
    }

    @Test
    fun `elle eklenen kelime kaynagi silinmis sayilmiyor`() {
        fun word(source: VocabSource, name: String = "") =
            VocabWord(word = "a", meaning = "", source = source, sourceName = name)
        assertTrue(word(VocabSource.BOOK).isOrphan())
        assertFalse(word(VocabSource.BOOK, "Kitap").isOrphan())
        assertFalse(word(VocabSource.MANUAL).isOrphan())
        assertFalse(word(VocabSource.SELECTION).isOrphan())
    }

    @Test
    fun `arama turkce harf farkina takilmiyor`() {
        val items = listOf("In time", "şirin", "kapı").map {
            VocabListItem(VocabWord(word = it, meaning = ""), status = null)
        }
        fun found(query: String) = matching(items, query).map { it.word.word }
        assertEquals(listOf("In time"), found("in t"))
        assertEquals(listOf("şirin"), found("SIRIN"))
        assertEquals(listOf("kapı"), found("kapi"))
        assertEquals(3, found("  ").size)
    }

    @Test
    fun `bildirimde uzun ifade kelime sinirindan kisaliyor`() {
        assertEquals("plump", shortCard(" plump "))
        val short = shortCard("the truth is, probably, an inconvenience to everyone")
        assertTrue(short, short.length <= 31 && short.endsWith("…"))
        assertEquals("the truth is, probably, an…", short)
    }

    @Test
    fun `icinde latin harfi olan anlam elle yazilmis sayiliyor`() {
        assertTrue(isForeignMeaning("سمين"))
        assertFalse(isForeignMeaning("dolgun (سمين)"))
        assertFalse(isForeignMeaning("dolgun"))
    }
}
