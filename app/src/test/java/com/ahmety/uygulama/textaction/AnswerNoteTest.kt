package com.ahmety.uygulama.textaction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnswerNoteTest {

    @Test
    fun `soru ve cevap alt alta`() {
        assertEquals("Neden böyle?\nÇünkü öyle.", answerNote(" Neden böyle? ", "Çünkü öyle.\n"))
    }

    @Test
    fun `cevap yoksa not yok`() {
        assertNull(answerNote("Neden?", "  "))
    }

    @Test
    fun `soru bilinmiyorsa yalniz cevap`() {
        assertEquals("Çünkü öyle.", answerNote("", "Çünkü öyle."))
    }
}
