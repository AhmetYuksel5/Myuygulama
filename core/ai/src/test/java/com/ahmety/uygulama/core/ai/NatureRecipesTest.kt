package com.ahmety.uygulama.core.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tarif gösterme kuralı: şüphede kalınan hiçbir durumda tarif çıkmamalı. */
class NatureRecipesTest {

    @Test
    fun zehirliBitkideTarifYok() {
        assertFalse(allowsRecipes("zehirli", 100, fromPlantNet = true))
    }

    @Test
    fun zehriBilinmeyendeTarifYok() {
        assertFalse(allowsRecipes("bilinmiyor", 100, fromPlantNet = true))
        assertFalse(allowsRecipes("", 100, fromPlantNet = true))
    }

    @Test
    fun turKesinDegilseTarifYok() {
        assertFalse(allowsRecipes("yok", 59, fromPlantNet = true))
        assertFalse(allowsRecipes("yok", 84, fromPlantNet = false))
    }

    @Test
    fun kesinVeZararsizsaTarifVar() {
        assertTrue(allowsRecipes("yok", 60, fromPlantNet = true))
        assertTrue(allowsRecipes("dikkat", 90, fromPlantNet = false))
    }
}
