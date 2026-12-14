package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

// V17: bağımsız doğrulama, numaraya göre satır sırası.
class V17RouteFixCheckTest {
    private val both = listOf(WhatsAppRoute.WHATSAPP, WhatsAppRoute.BUSINESS)
    private val W = WhatsAppRoute.WHATSAPP
    private val B = WhatsAppRoute.BUSINESS
    private val MW = WhatsAppRoute.MIME_WHATSAPP
    private val MB = WhatsAppRoute.MIME_BUSINESS

    @Test fun ownRowFirstThenSchemeOtherRowLast() {
        val rows = listOf(
            WhatsAppRoute.DataRow(9, MW, "905559998877@s.whatsapp.net"),
            WhatsAppRoute.DataRow(3, MW, "905321112233@s.whatsapp.net"),
        )
        val p = WhatsAppRoute.plan(rows, "+90 532 111 22 33", null, both)
        assertEquals(
            listOf(
                WhatsAppRoute.Step.Scheme("905321112233", W),
                WhatsAppRoute.Step.Row(3, MW, W),
                WhatsAppRoute.Step.Scheme("905321112233", B),
                WhatsAppRoute.Step.Row(9, MW, W),
            ), p,
        )
    }

    @Test fun ownBusinessRowLeadsWhenNoPreference() {
        val rows = listOf(
            WhatsAppRoute.DataRow(9, MW, "905559998877@s.whatsapp.net"),
            WhatsAppRoute.DataRow(4, MB, "905321112233@s.whatsapp.net"),
        )
        val p = WhatsAppRoute.plan(rows, "05321112233", null, both)
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", B), p[0])
        assertEquals(WhatsAppRoute.Step.Row(4, MB, B), p[1])
    }

    @Test fun matchingRowBeatsJidlessRow() {
        val rows = listOf(
            WhatsAppRoute.DataRow(1, MW, null),
            WhatsAppRoute.DataRow(2, MW, "905321112233@s.whatsapp.net"),
        )
        val p = WhatsAppRoute.plan(rows, "5321112233", null, listOf(W))
        assertEquals(listOf(WhatsAppRoute.Step.Scheme("905321112233", W), WhatsAppRoute.Step.Row(2, MW, W)), p)
    }

    @Test fun preferredRespectedOverOwnRowOfOtherApp() {
        val rows = listOf(WhatsAppRoute.DataRow(4, MB, "905321112233@s.whatsapp.net"))
        val p = WhatsAppRoute.plan(rows, "05321112233", W, both)
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", W), p[0])
        assertEquals(WhatsAppRoute.Step.Scheme("905321112233", B), p[1])
        assertEquals(WhatsAppRoute.Step.Row(4, MB, B), p[2])
    }

    @Test fun nothingInstalled() {
        assertEquals(emptyList<WhatsAppRoute.Step>(), WhatsAppRoute.plan(emptyList(), "05321112233", W, emptyList()))
    }
}
