package com.ahmety.uygulama.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

class PhrasalVerbsTest {
    private fun pick(text: String, word: String): String {
        val at = text.indexOf(word)
        val range = wordRangeAt(text, at)!!
        val found = phrasalRangeAt(text, range) ?: range
        return text.substring(found.first, found.last + 1)
    }

    @Test fun fiileDokununca() {
        assertEquals("give up", pick("Don't give up now.", "give"))
        assertEquals("gave up", pick("She gave up smoking.", "gave"))
        assertEquals("running out of", pick("We are running out of time.", "running"))
        assertEquals("put up with", pick("I can't put up with it.", "put"))
        assertEquals("looking forward to", pick("I'm looking forward to it", "looking"))
        assertEquals("carried on", pick("He carried on walking", "carried"))
        assertEquals("Figure out", pick("Figure out why.", "Figure"))
    }

    @Test fun tamamlayicisinaDokununca() {
        assertEquals("gave up", pick("She gave up smoking.", "up"))
        assertEquals("put up with", pick("I can't put up with it.", "with"))
    }

    @Test fun arayaZamirGirince() {
        assertEquals("give it up", pick("You must give it up.", "give"))
        assertEquals("turned him down", pick("She turned him down.", "down"))
        assertEquals("him", pick("She turned him down.", "him"))
    }

    @Test fun obekDegilse() {
        assertEquals("give", pick("Please give me the book.", "give"))
        assertEquals("gave", pick("What he gave, up there, was love.", "gave"))
        assertEquals("up", pick("The balloon was up there.", "up"))
        assertEquals("book", pick("Please give me the book.", "book"))
        assertEquals("look", pick("Just look at the sky.", "look"))
        assertEquals("kitap", pick("Bu kitap güzel.", "kitap"))
    }

    @Test fun satirSonundaBolunmus() = assertEquals("gave\nup", pick("She gave\nup smoking.", "gave"))

    @Test fun taranmisSayfaninKelimeleri() {
        val words = listOf("She", "finally", "gave", "up", "smoking.", "He", "gave.", "Up", "there")
        assertEquals(2..3, phrasalWordsAt(words, 2))
        assertEquals(2..3, phrasalWordsAt(words, 3))
        assertEquals(null, phrasalWordsAt(words, 6))
        assertEquals(null, phrasalWordsAt(words, 4))
        assertEquals(0..1, phrasalWordsAt(listOf("“Give", "up!”"), 0))
    }
}
