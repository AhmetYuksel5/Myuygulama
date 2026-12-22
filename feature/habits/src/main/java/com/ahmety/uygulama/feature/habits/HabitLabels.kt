package com.ahmety.uygulama.feature.habits

import com.ahmety.uygulama.core.model.HabitSchedule
import com.ahmety.uygulama.core.model.HabitStreaks
import kotlinx.datetime.LocalDate

/** Kısa gün adları (Pazartesi başlar); sıklık özetinde kullanılır. */
internal val dayShortNames = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")

/**
 * Dar ızgara gün harfleri. Hafta şeridinde ve yıllık takvimde sütun
 * 40'lık bir dilime sığmalı; üç harf orada taşıyordu.
 */
internal val dayNarrowNames = listOf("Pt", "Sa", "Ça", "Pe", "Cu", "Ct", "Pz")

/** TalkBack ve geri al iletisi tam adı okusun; "Sa" bir şey anlatmıyor. */
internal val dayFullNames = listOf("Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar")

internal val monthNames = listOf(
    "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran",
    "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık",
)

/** Yıllık ızgaranın üstündeki ay etiketleri; 24'lük sütuna sığsın diye kısa. */
internal val monthShortNames = listOf(
    "Oca", "Şub", "Mar", "Nis", "May", "Haz",
    "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara",
)

private const val ALL_DAYS_MASK = 0b1111111

/**
 * Sıklık özeti: 'Her gün', 'Pzt, Çar, Cum' ya da 'Haftada 3 gün'.
 * Eskiden 'Haftada 3 kez' yazıyordu; aynı ayar ekleme penceresinde
 * 'Haftada birkaç gün' adını aldığı için birim de gün oldu.
 */
internal fun scheduleLabel(schedule: HabitSchedule): String = when (schedule) {
    HabitSchedule.Daily -> "Her gün"
    is HabitSchedule.TimesPerWeek -> "Haftada ${schedule.times} gün"
    is HabitSchedule.SpecificDays -> {
        if (schedule.daysMask and ALL_DAYS_MASK == ALL_DAYS_MASK) {
            "Her gün"
        } else {
            val days = dayShortNames.filterIndexed { index, _ ->
                (schedule.daysMask shr index) and 1 == 1
            }
            if (days.isEmpty()) "Gün seçilmedi" else days.joinToString(", ")
        }
    }
}

/** 'Bu hafta 2/3': haftalık hedefin neresinde olduğun. */
internal fun weekProgressLabel(done: Int, schedule: HabitSchedule.TimesPerWeek): String =
    "Bu hafta $done/${schedule.times}"

/**
 * Seri birimi programa göre değişiyor: haftada birkaç gün yapılan
 * alışkanlıklarda seri gün değil hafta cinsinden sayılıyor.
 */
internal fun streakUnit(schedule: HabitSchedule): String = when (schedule) {
    is HabitSchedule.TimesPerWeek -> "hafta"
    else -> "gün"
}

/** '5 gün' / '3 hafta'. Sayıdan sonra ad tekil kalır (Türkçe kuralı). */
internal fun streakLabel(schedule: HabitSchedule, streak: Int): String =
    "$streak ${streakUnit(schedule)}"

/** Haftanın günü, tam adıyla: 'Salı'. */
internal fun dayFullName(epochDay: Int): String =
    dayFullNames[HabitStreaks.dayOfWeekIndex(epochDay)]

/**
 * '12 Kasım Salı'; başka yıldaysa '12 Kasım 2025 Salı'. Yıllık ızgarada
 * seçilen kareyi alttaki çubuk böyle adlandırır.
 */
internal fun dayLongLabel(epochDay: Int, today: Int): String {
    val date = LocalDate.fromEpochDays(epochDay)
    val thisYear = LocalDate.fromEpochDays(today).year
    val year = if (date.year != thisYear) " ${date.year}" else ""
    return "${date.dayOfMonth} ${monthNames[date.monthNumber - 1]}$year ${dayFullName(epochDay)}"
}
