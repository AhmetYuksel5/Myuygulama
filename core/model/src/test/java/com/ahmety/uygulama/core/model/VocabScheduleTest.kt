package com.ahmety.uygulama.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VocabScheduleTest {

    private val day = 86_400_000L
    private val now = 1_700_000_000_000L
    private val today = startOfDay(now)

    private fun schedule(word: String = "abundant") = VocabSchedule(word = word)

    private fun daysUntilDue(state: VocabSchedule, dayStart: Long) =
        ((state.dueAt!! - dayStart) / day).toInt()

    @Test
    fun `ogrenme gunundan 1 3 7 30 120 gunlerde gelir`() {
        var state = nextSchedule(schedule(), VocabDecision.STUDIED, now, dayStart = today)
        val learnDay = today
        val reviewDays = mutableListOf<Int>()
        while (state.status == VocabStatus.LEARNING) {
            val due = state.dueAt!!
            reviewDays += ((due - learnDay) / day).toInt()
            state = nextSchedule(state, VocabDecision.STUDIED, due + 3_600_000L, dayStart = due)
        }
        assertEquals(listOf(1, 3, 7, 30, 120), reviewDays)
        // 120. gün tekrarı da bilindi: programdan çıktı.
        assertEquals(VocabStatus.KNOWN, state.status)
        assertNull(state.dueAt)
    }

    @Test
    fun `bilemeyince bir basamak geri ve yarin`() {
        var state = nextSchedule(schedule(), VocabDecision.STUDIED, now, dayStart = today)
        // 1. ve 3. gün tekrarları bilindi; şimdi 7. gün basamağında (3).
        repeat(2) {
            val due = state.dueAt!!
            state = nextSchedule(state, VocabDecision.STUDIED, due, dayStart = due)
        }
        assertEquals(3, state.box)
        val due = state.dueAt!!
        state = nextSchedule(state, VocabDecision.STUDIED, due, revealed = true, dayStart = due)
        assertEquals(2, state.box)
        assertEquals(1, state.lapseCount)
        assertEquals(1, daysUntilDue(state, due))
        // Ertesi gün bilinince yeniden 7. gün basamağına: 4 gün bekleme.
        val tomorrow = state.dueAt!!
        state = nextSchedule(state, VocabDecision.STUDIED, tomorrow, dayStart = tomorrow)
        assertEquals(3, state.box)
        assertEquals(4, daysUntilDue(state, tomorrow))
    }

    @Test
    fun `ilk basamakta bilemeyen ilk basamakta kalir`() {
        var state = nextSchedule(schedule(), VocabDecision.STUDIED, now, dayStart = today)
        val due = state.dueAt!!
        state = nextSchedule(state, VocabDecision.STUDIED, due, revealed = true, dayStart = due)
        assertEquals(1, state.box)
        assertEquals(1, daysUntilDue(state, due))
    }

    @Test
    fun `vadesi gelmeden bilmek basamak atlatmaz`() {
        val first = nextSchedule(schedule(), VocabDecision.STUDIED, now, dayStart = today)
        val again = nextSchedule(first, VocabDecision.STUDIED, now + 60_000L, dayStart = today)
        assertEquals(first.box, again.box)
        assertEquals(first.dueAt, again.dueAt)
    }

    @Test
    fun `geciken tekrar cezasiz devam eder`() {
        var state = nextSchedule(schedule(), VocabDecision.STUDIED, now, dayStart = today)
        // 1. gün tekrarı on gün gecikti; kelime yine 3. gün basamağına geçiyor.
        val late = state.dueAt!! + 10 * day
        state = nextSchedule(state, VocabDecision.STUDIED, late, dayStart = late)
        assertEquals(2, state.box)
        assertEquals(2, daysUntilDue(state, late))
    }

    @Test
    fun `fsrs doneminden gelen kelime en yakin basamaga oturur`() {
        // Eski merdivende 30 günlük basamak (5. kutu) → yenide 30. gün basamağı.
        val old = schedule().copy(
            status = VocabStatus.LEARNING,
            box = 5,
            lastReviewedAt = now - 30 * day,
            dueAt = today,
            reviewCount = 5,
            stability = 31.0,
            difficulty = 5.2,
        )
        assertEquals(4, ladderStage(old))
        val next = nextSchedule(old, VocabDecision.STUDIED, now, dayStart = today)
        assertEquals(5, next.box)
        assertEquals(90, daysUntilDue(next, today))
        assertNull(next.stability)
        // Yeni satır artık yeni merdivende: kademesi bir daha çevrilmiyor.
        assertEquals(5, ladderStage(next))
    }

    @Test
    fun `ogrenme gunu ilk calismanin gunu`() {
        val postponed = nextSchedule(schedule(), VocabDecision.POSTPONE, now - 3 * day, dayStart = today - 3 * day)
        val studied = nextSchedule(postponed, VocabDecision.STUDIED, now, dayStart = today)
        assertEquals(now, studied.introducedAt)
    }

    @Test
    fun `ogrendim programdan cikarir`() {
        val state = nextSchedule(schedule(), VocabDecision.LEARNED, now, dayStart = today)
        assertEquals(VocabStatus.KNOWN, state.status)
        assertNull(state.dueAt)
    }

    @Test
    fun `onemsiz programdan cikarir ama silmez`() {
        val state = nextSchedule(schedule(), VocabDecision.IGNORE, now, dayStart = today)
        assertEquals(VocabStatus.IGNORED, state.status)
        assertNull(state.dueAt)
    }

    @Test
    fun `gec kademeyi tuketmez ama ucuncude dusurur`() {
        var state = nextSchedule(schedule(), VocabDecision.STUDIED, now, dayStart = today)
        state = nextSchedule(state, VocabDecision.STUDIED, now, dayStart = today)
        val box = state.box

        state = nextSchedule(state, VocabDecision.POSTPONE, now, dayStart = today)
        assertEquals(box, state.box)
        assertEquals(today + day, state.dueAt)

        state = nextSchedule(state, VocabDecision.POSTPONE, now, dayStart = today)
        assertEquals(box, state.box)

        state = nextSchedule(state, VocabDecision.POSTPONE, now, dayStart = today)
        assertEquals(1, state.box)
        assertEquals(1, state.lapseCount)
        assertEquals(0, state.postponeCount)
    }

    @Test
    fun `hic calisilmamis kelime gecilince programa girmiyor`() {
        // "Bakmadığım kelimenin tekrarı olmaz": sağa atmak kelimeyi yeni
        // bırakıyor, ertesi güne tekrar diye yazmıyor.
        val state = nextSchedule(schedule(), VocabDecision.POSTPONE, now, dayStart = today)
        assertEquals(VocabStatus.NEW, state.status)
        assertNull(state.dueAt)
        assertEquals(0, state.box)
    }

    @Test
    fun `calisilmis kelime gecilince yarina kaliyor`() {
        var state = nextSchedule(schedule(), VocabDecision.STUDIED, now, dayStart = today)
        state = nextSchedule(state, VocabDecision.POSTPONE, now, dayStart = today)
        assertEquals(VocabStatus.LEARNING, state.status)
        assertEquals(today + day, state.dueAt)
    }

    @Test
    fun `calismak gec sayacini sifirlar`() {
        var state = nextSchedule(schedule(), VocabDecision.POSTPONE, now, dayStart = today)
        assertEquals(1, state.postponeCount)
        state = nextSchedule(state, VocabDecision.STUDIED, now, dayStart = today)
        assertEquals(0, state.postponeCount)
    }

    private fun at(utc: String) = java.time.Instant.parse(utc).toEpochMilli()

    private fun istanbulDay(time: Long) =
        startOfDay(time, java.util.TimeZone.getTimeZone("Europe/Istanbul").getOffset(time).toLong())

    @Test
    fun `istanbulda gun yerel dortte donuyor`() {
        // Yerel 04:00 = UTC 01:00.
        val boundary = at("2026-03-10T01:00:00Z")
        assertEquals(boundary, istanbulDay(at("2026-03-10T01:01:00Z")))
        assertEquals(boundary - day, istanbulDay(at("2026-03-10T00:59:00Z")))
        // Yerel 09:00 ile 11:00 aynı gün; eskiden arada gün dönüyordu.
        assertEquals(istanbulDay(at("2026-03-10T06:00:00Z")), istanbulDay(at("2026-03-10T08:00:00Z")))
        assertEquals(boundary, istanbulDay(at("2026-03-10T23:00:00Z")))
    }

    @Test
    fun `calisilan kelime ayni gun yeniden gelmez yarin gelir`() {
        val evening = at("2026-03-10T20:00:00Z")
        val start = istanbulDay(evening)
        val studied = nextSchedule(schedule(), VocabDecision.STUDIED, evening, dayStart = start)
        assertFalse(studied.isDueOn(start))
        // Gece 03:59'da hâlâ aynı gün, 04:01'de yeni gün.
        assertFalse(studied.isDueOn(istanbulDay(at("2026-03-11T00:59:00Z"))))
        assertTrue(studied.isDueOn(istanbulDay(at("2026-03-11T01:01:00Z"))))
        // Bilmeden geçilen tekrar da yarına kalıyor.
        val tomorrow = start + day
        val failed = nextSchedule(studied, VocabDecision.STUDIED, tomorrow, revealed = true, dayStart = tomorrow)
        assertFalse(failed.isDueOn(tomorrow))
    }

    @Test
    fun `eski gun siniriyla yazilmis vade kendi gununde geliyor ve basamak ilerliyor`() {
        // Eski hesapta gün yerel 10:00'da (UTC 07:00) dönüyordu; satırlarda o saat yazılı.
        val old = schedule().copy(
            status = VocabStatus.LEARNING,
            box = 2,
            difficulty = -1.0,
            lastReviewedAt = at("2026-03-08T12:00:00Z"),
            dueAt = at("2026-03-10T07:00:00Z"),
        )
        val morning = at("2026-03-10T05:00:00Z")
        assertFalse(old.isDueOn(istanbulDay(morning) - day))
        assertTrue(old.isDueOn(istanbulDay(morning)))
        val next = nextSchedule(old, VocabDecision.STUDIED, morning, dayStart = istanbulDay(morning))
        assertTrue(next.box > ladderStage(old))
    }

    @Test
    fun `sonra demek ogrenileni ve uzak tekrari degistirmiyor`() {
        val known = nextSchedule(schedule(), VocabDecision.LEARNED, now, dayStart = today)
        assertEquals(known, nextSchedule(known, VocabDecision.POSTPONE, now, dayStart = today))
        val ignored = nextSchedule(schedule(), VocabDecision.IGNORE, now, dayStart = today)
        assertEquals(ignored, nextSchedule(ignored, VocabDecision.POSTPONE, now, dayStart = today))
        val far = schedule().copy(
            status = VocabStatus.LEARNING,
            box = 5,
            lastReviewedAt = now - 30 * day,
            dueAt = today + 60 * day,
        )
        assertEquals(far, nextSchedule(far, VocabDecision.POSTPONE, now, dayStart = today))
    }

    @Test
    fun `ogrendim denen kelime merdivenin sonunda`() {
        val old = schedule().copy(status = VocabStatus.KNOWN, box = 5, lastReviewedAt = now)
        assertEquals(VOCAB_LADDER.size, ladderStage(old))
        val known = nextSchedule(schedule(), VocabDecision.LEARNED, now, dayStart = today)
        assertEquals(VOCAB_LADDER.size, ladderStage(known))
        assertEquals(
            VocabStatus.KNOWN,
            nextSchedule(known, VocabDecision.STUDIED, now + day, dayStart = today + day).status,
        )
    }

    @Test
    fun `gun sabah dortte basliyor`() {
        val zone = 3 * 3_600_000L
        val threeAm = startOfDay(now, zone) + 23 * 3_600_000L
        // 03:00 hâlâ dünkü gün: gece çalışmak yeni gün saymamalı.
        assertEquals(startOfDay(now, zone), startOfDay(threeAm, zone))
        val fiveAm = startOfDay(now, zone) + 25 * 3_600_000L
        assertEquals(startOfDay(now, zone) + day, startOfDay(fiveAm, zone))
    }
}
