package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherCategoriesTest {
    private val none = AppTraits()

    @Test fun elleVerilenOnce() {
        val manual = mapOf("com.whatsapp" to AppCategory.TOOLS)
        assertEquals(AppCategory.TOOLS, AppCategories.categorize("com.whatsapp", none, manual))
    }

    @Test fun bilinenPaketler() {
        assertEquals(AppCategory.COMMUNICATION, AppCategories.categorize("com.whatsapp.w4b", none, emptyMap()))
        assertEquals(AppCategory.FINANCE, AppCategories.categorize("com.akbank.android.apps.akbank_direkt", none, emptyMap()))
        assertEquals(AppCategory.FINANCE, AppCategories.categorize("com.vakifbank.mobile", AppTraits(AppCategories.OS_SOCIAL), emptyMap()))
        assertEquals(AppCategory.FINANCE, AppCategories.categorize("tr.com.garantibbva.juzdan", none, emptyMap()))
        assertEquals(AppCategory.SOCIAL, AppCategories.categorize("com.instagram.android", none, emptyMap()))
    }

    @Test fun androidKategorisiSonraSistemSonraDiger() {
        assertEquals(AppCategory.GAME, AppCategories.categorize("a.b", AppTraits(AppCategories.OS_GAME), emptyMap()))
        assertEquals(AppCategory.MEDIA, AppCategories.categorize("a.b", AppTraits(AppCategories.OS_VIDEO), emptyMap()))
        assertEquals(AppCategory.SYSTEM, AppCategories.categorize("a.b", AppTraits(system = true), emptyMap()))
        assertEquals(AppCategory.OTHER, AppCategories.categorize("a.b", none, emptyMap()))
    }

    @Test fun yalnizDoluKategoriler() {
        assertEquals(
            listOf(AppCategory.ALL, AppCategory.SOCIAL, AppCategory.OTHER),
            AppCategories.nonEmpty(listOf(AppCategory.OTHER, AppCategory.SOCIAL, AppCategory.OTHER)),
        )
    }

    @Test fun kayitGidipGelir() {
        val m = mapOf("a.b" to AppCategory.GAME, "c.d" to AppCategory.FINANCE)
        assertEquals(m, AppCategories.decode(AppCategories.encode(m) + "\nbozuk\nx=YOK"))
    }
}
