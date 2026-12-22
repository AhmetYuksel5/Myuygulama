package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BankMoneyLockTest {

    @Test
    fun `para tasiyan dugmeler kilitli`() {
        listOf(
            "Aktar", "Para Yatır", "PARA YATIR", "Para Çek", "Al", "Sat", "Hemen Al", "Bağış Yap", "Transfer",
            "Confirm", "CONFIRM", "Send", "Pay", "Buy", "Sell", "Submit", "Approve", "OK", "Yes", "Continue",
        ).forEach { assertTrue(it, BankAccess.isMoneyButton(it)) }
    }

    @Test
    fun `menuler serbest`() {
        listOf(
            "Para Transferi", "Para Transferleri", "Transferler", "Hesap Hareketleri", "Ödemeler",
            "Kartlarım", "Yatırım", "Alacaklar", "Payments", "Transfers", "Dekont",
        ).forEach { assertFalse(it, BankAccess.isMoneyButton(it)) }
    }
}
