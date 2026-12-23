package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpExtractorTest {

    @Test
    fun extractsRealBankAndServiceOtpCodes() {
        assertEquals(
            "735446",
            OtpExtractor.extract("735446 Guzel Hosting dogrulama kodu ile musteri paneline giris yapabilirsiniz. Kimseyle paylasmayin. B021"),
        )
        assertEquals(
            "663191",
            OtpExtractor.extract("GuzelHsting\n663191 Guzel Hosting dogrulama kodu ile musteri paneline giris yapabilirsiniz. Kimseyle paylasmayin. B021"),
        )
        assertEquals(
            "685566",
            OtpExtractor.extract("Play Console doğrulama kodunuz: 685566 B040"),
        )
        assertEquals(
            "764580",
            OtpExtractor.extract("Dijital Vergi Dairesi mobil cihaz kaydetme işlemi için onay kodunuz 764580 B003"),
        )
        assertEquals(
            "7649",
            OtpExtractor.extract("7649 tek kullanimlik dogrulama kodu ile islemine devam edebilirsin.Your OTP is: 7649 @www.sigortam.net #7649 B016"),
        )
        assertEquals(
            "383054",
            OtpExtractor.extract("Lutfen sifreyi kimseyle paylasmayin. SIGORTAM NET A.S. firmasinda 07/12/2026-21:12 tarihli 20.794,03 TL harcamaniz icin sifreniz:383054 Referans: FGECNCSE B002"),
        )
        assertEquals(
            "250135",
            OtpExtractor.extract("VakifBank Acik Bankaciliga giris islemi icin dogrulama kodunuz: 250135 B002"),
        )
        assertEquals(
            "437365",
            OtpExtractor.extract("17,00 QAR harcama sifreniz: 437365 talabat.com icin gecerli sifrenizi paylasmayin! @gbemv3dsecure.garanti.com.tr #437365 B002"),
        )
        assertEquals(
            "323218",
            OtpExtractor.extract("323218 BonusFlas tek kullanimlik dogrulama kodunuz ile giris yapabilirsiniz. Sifreniz size ozeldir, kimse ile paylasmayiniz. B002"),
        )
        assertEquals(
            "530433",
            OtpExtractor.extract("Internet ve Mobil Bankaciligina gecici giris sifreniz 530433. Guvenliginiz icin sifrenizi banka personeli dahil kimse ile paylasmayiniz B002"),
        )
        assertEquals(
            "465058",
            OtpExtractor.extract("Islem bilginiz disinda ise 08502205000 arayiniz.GUVENLIK KODUNUZ: 465058 - Lutfen Dikkat - Guvenlik Kodunuz 3 dakika icin gecerlidir. Ziraat Katilim. B002"),
        )
        assertEquals(
            "763798",
            OtpExtractor.extract("763798 doğrulama kodunuz. B305"),
        )
        assertEquals(
            "119960",
            OtpExtractor.extract("Ticket Online giris icin tek kullanimlik sifreniz:119960 B016"),
        )
        assertEquals(
            "971028",
            OtpExtractor.extract("Tum muayene randevulari UCRETSIZDIR! 34DT0732 plakali arac randevunuzun onaylanmasi icin SMS sifreniz: 971028 Randevu icin kimseye ucret odemeyiniz. B016"),
        )
        assertEquals(
            "279013",
            OtpExtractor.extract("279013 doğrulama kodu ile Armut uygulamasına giriş yapabilirsin."),
        )
    }

    @Test
    fun ignoresNonOtpBankAndPromoSms() {
        assertNull(
            OtpExtractor.extract("Değerli Müşterimiz,13.12.2026 tarihinde MH**** SA**** tarafından 1-****-1 nolu hesabınıza, FAST (Anlık Transfer) ile 12.000,00 TRY tutarında para girişi gerçekleştirilmiştir. B001"),
        )
        assertNull(
            OtpExtractor.extract("Yesil Tesis Temizlik Hizm adli firmaya ait Gunluk hesaba 10/12/2026 tarihinde yapilan para transferi sonucunda 3.640,00 TL giris oldu. Islem sonrasi hesap bakiyesi: 11.145,00 TL B002"),
        )
        assertNull(
            OtpExtractor.extract("Sayın Müşterimiz, HONOR ALI-NX1 model cihaz ile Katılım Mobil uygulamanızda tek şifre ile giriş ve cihaz eşleştirmeniz yapılmıştır.Yapılan bu işlem size ait değil ise Müşteri İletişim Merkezimiz ile iletişime geçebilirsiniz. 0850 220 50 00 B001"),
        )
        assertNull(
            OtpExtractor.extract("Tebrikler! Payfour ile CarrefourSA larda yapacagin 1.500 TL ve uzeri alisverislerde gecerli 200 TL Puan kodunu hemen kullan: 473631405435 Son kullanim tarihi 31.12.2026 Bilgi 4442400 B001"),
        )
    }

    @Test
    fun teslimatVeIndirimKoduDogrulamaKoduDegil() {
        assertNull(OtpExtractor.extract("Teslimat kodunuz: 4821. Kurye 14:00-18:00 arası gelecek."))
        assertNull(OtpExtractor.extract("İndirim kodunuz: 50505"))
        assertNull(OtpExtractor.extract("INDIRIM KODUNUZ: 50505"))
        assertNull(OtpExtractor.extract("Randevu kodunuz 123456"))
        assertNull(OtpExtractor.extract("MÜŞTERİ KODUNUZ: 445566"))
        assertEquals("123456", OtpExtractor.extract("Kodunuz: 123456"))
        assertEquals("778899", OtpExtractor.extract("Müşteri kodunuz: 445566, doğrulama kodunuz: 778899"))
    }

    private fun code(title: String, text: String, messages: List<String> = emptyList(), lines: List<String> = emptyList(), ticker: String = "") =
        OtpExtractor.newestTexts(title, text, messages, lines, ticker).firstNotNullOfOrNull(OtpExtractor::extract)

    @Test
    fun kodYalnizEnYeniMesajdaAraniyor() {
        val otp = "763798 doğrulama kodunuz. B305"
        val spent = "Kartınızla 250,00 TL harcama yapıldı."
        // Gönderici kısa numara: kod sanılmamalı.
        assertEquals("763798", code("3422", otp))
        assertEquals("763798", code("3422", "", ticker = "3422: $otp"))
        // Bildirimde duran eski kod yeni mesajı gizletmemeli.
        assertNull(code("BANKA", spent, messages = listOf(otp, spent)))
        assertNull(code("BANKA", spent, lines = listOf(spent, otp)))
        // Asıl mesaj yalnız listede.
        assertEquals("763798", code("BANKA", "2 yeni mesaj", messages = listOf(spent, otp)))
        assertEquals("763798", code("BANKA", "", lines = listOf(spent, otp)))
    }
}
