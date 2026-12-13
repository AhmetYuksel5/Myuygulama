package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class AppIndexTest {
    @Test
    fun turkceSiraVeHarfler() {
        val apps = listOf("Zoom", "instagram", "Çiçek", "Claude", "ışık", "İyzico", "4G", "Şok", "Satranç")
        val sections = AppIndex.sections(apps) { it }
        assertEquals(listOf("#", "C", "Ç", "I", "İ", "S", "Ş", "Z"), sections.map { it.first })
        assertEquals(listOf("instagram", "İyzico"), sections.first { it.first == "İ" }.second)
        assertEquals(listOf("ışık"), sections.first { it.first == "I" }.second)
    }
}
