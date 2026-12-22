package com.ahmety.uygulama.ui.ai

import org.junit.Assert.assertEquals
import org.junit.Test

/** Not sayfası açıkken ajanın eklediği satırlar kayıtta kaybolmamalı. */
class AgentNotesMergeTest {

    private val base = "# Notlar\n- birinci\n- ikinci\n"

    @Test
    fun `araya girmeyen kayit oldugu gibi kalir`() {
        val edited = "# Notlar\n- birinci düzeltildi\n- ikinci\n"
        assertEquals(edited, mergeAddedNotes(base, edited, base))
    }

    @Test
    fun `ajanin ekledigi satir sona eklenir`() {
        val edited = "# Notlar\n- birinci düzeltildi\n- ikinci\n"
        val disk = base + "- üçüncü\n"
        assertEquals(edited + "- üçüncü\n", mergeAddedNotes(base, edited, disk))
    }

    @Test
    fun `kullanicinin sildigi satir geri gelmez`() {
        val edited = "# Notlar\n- ikinci\n"
        val disk = base + "- üçüncü\n"
        assertEquals("# Notlar\n- ikinci\n- üçüncü\n", mergeAddedNotes(base, edited, disk))
    }

    @Test
    fun `kullanicinin da yazdigi satir iki kez eklenmez`() {
        val edited = base + "- üçüncü"
        assertEquals(edited, mergeAddedNotes(base, edited, base + "- üçüncü\n"))
    }

    @Test
    fun `bosaltilan nota yalniz yeni satir kalir`() {
        assertEquals("- üçüncü\n", mergeAddedNotes(base, "", base + "- üçüncü\n"))
    }
}
