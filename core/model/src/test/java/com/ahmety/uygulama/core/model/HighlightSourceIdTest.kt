package com.ahmety.uygulama.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class HighlightSourceIdTest {

    @Test
    fun `yalniz numara degisiyor`() {
        val source = "book:12;color=BLUE;yer=17:0.1,0.2,0.3,0.4@RED~0:1.0-1.5;konum=0:3.12-3.20|2:5.0-6.14"
        assertEquals(source.replace("book:12", "book:7"), HighlightRef.withSourceId(source, 7L))
        assertEquals("article:7", HighlightRef.withSourceId("article:12", 7L))
    }

    @Test
    fun `numarasi olmayan kaynak aynen kaliyor`() {
        listOf("film:/data/film_1.json", "liste", "", "book:;color=BLUE").forEach {
            assertEquals(it, HighlightRef.withSourceId(it, 7L))
        }
    }
}
