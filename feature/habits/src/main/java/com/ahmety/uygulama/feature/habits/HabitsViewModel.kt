package com.ahmety.uygulama.feature.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.database.repository.HabitRepository
import com.ahmety.uygulama.core.model.Habit
import com.ahmety.uygulama.core.model.HabitCheck
import com.ahmety.uygulama.core.model.HabitSchedule
import com.ahmety.uygulama.core.model.HabitStreaks
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.todayIn
import javax.inject.Inject

/**
 * Seri hesabı için geriye kaç güne bakıldığı; [HabitStreaks]'in kendi sınırıyla aynı. 400'ken
 * bir yılı aşan seri hiç büyümüyor, detaydaki en uzun seriden kısa kalıyordu.
 */
private const val STREAK_LOOKBACK_DAYS = 3650

/** Satırdaki 7 günlük şeridin bir hücresi. */
data class DayCell(
    val date: Int,
    val isDue: Boolean,
    val isComplete: Boolean,
    val isToday: Boolean,
    /** O günün sayacı; geri alınca eski değere dönebilmek için tutuluyor. */
    val count: Int = 0,
)

data class HabitUiItem(
    val habit: Habit,
    val todayCount: Int,
    val currentStreak: Int,
    /** Bugün hâlâ yapılması gerekiyor mu — "Bugün 3/5" başlığındaki payda. */
    val isDueToday: Boolean,
    /** Bugün işaretlenebilir mi. Haftalıkta hedef dolsa bile işaretlenebilir. */
    val canCheckToday: Boolean,
    /** Son 7 gün, eskiden bugüne. */
    val week: List<DayCell> = emptyList(),
    /** Bu hafta (pazartesiden beri) tamamlanan gün sayısı. */
    val doneThisWeek: Int = 0,
) {
    val isDoneToday: Boolean get() = todayCount >= habit.targetPerDay
}

data class HabitsUiState(
    val today: Int,
    val items: List<HabitUiItem> = emptyList(),
    val loaded: Boolean = false,
) {
    val dueToday: List<HabitUiItem> get() = items.filter { it.isDueToday }
    val doneCount: Int get() = dueToday.count { it.isDoneToday }
}

@HiltViewModel
class HabitsViewModel @Inject constructor(
    private val repository: HabitRepository,
) : ViewModel() {

    private val todayFlow = MutableStateFlow(currentEpochDay())

    /**
     * Bir kez hesaplanıyor, gün değişince akışı yeniden kurmak gerekmiyor. Üst sınır yok:
     * uygulama günlerce bellekte kalınca sabit bitiş geride kalıyor, yeni işaretler görünmüyordu.
     */
    private val windowStart = currentEpochDay() - STREAK_LOOKBACK_DAYS

    val uiState: StateFlow<HabitsUiState> = combine(
        repository.observeHabits(),
        repository.observeChecksBetween(windowStart, Int.MAX_VALUE),
        todayFlow,
    ) { habits, checks, today ->
        buildState(today, habits, checks)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HabitsUiState(today = currentEpochDay()),
    )

    /**
     * Arşive kaldırılan alışkanlıklar. Depo bu akışı hep sunuyordu ama
     * ekranda hiçbir yerde gösterilmiyordu; arşive kaldırılan bir şey geri
     * getirilemiyordu. Artık listenin ⋮ › Arşiv görünümü bunu okuyor.
     */
    val archivedHabits: StateFlow<List<Habit>> = repository.observeArchivedHabits()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /** Uygulama gece yarısını geçerek ön plana döndüğünde çağrılır. */
    fun refreshToday() {
        todayFlow.value = currentEpochDay()
    }

    fun advance(item: HabitUiItem) {
        viewModelScope.launch {
            repository.advanceCheck(
                habitUuid = item.habit.uuid,
                date = uiState.value.today,
                targetPerDay = item.habit.targetPerDay,
            )
        }
    }

    /**
     * Şeritteki geçmiş bir güne dokununca o günü tamamlandı/tamamlanmadı yapar.
     * Loop kullanıcılarının en sevdiği özellik: dünü unutmuşsan seri kaybolmasın.
     */
    fun toggleDay(item: HabitUiItem, date: Int) {
        // Günde birkaç kez yapılan alışkanlıkta her dokunuş bir tane sayıyor (kullanıcı
        // 2026-12-19: "günde 5 kez diyorsun ama her güne bir tane işaretliyorsun");
        // hedefe varınca bir dokunuş daha sıfırlıyor. Günde bir kezde eskisi gibi aç/kapa.
        advanceDay(item, date)
    }

    /** O günün sayacını bir artırır; hedefteyse sıfırlar. */
    fun advanceDay(item: HabitUiItem, date: Int) {
        viewModelScope.launch {
            repository.advanceCheck(item.habit.uuid, date, item.habit.targetPerDay)
        }
    }

    /**
     * Bir günün sayacını olduğu gibi geri yazar. Şeritteki dokunuşun
     * 'Geri al'ı bunu kullanıyor: günde üç kez yapılan bir alışkanlıkta
     * 2/3'lük gün tamamlanıp geri alınınca 0'a değil 2'ye dönmeli.
     */
    fun restoreDayCount(uuid: String, date: Int, count: Int) {
        viewModelScope.launch { repository.setCheckCount(uuid, date, count) }
    }

    /** Tek bir alışkanlığın bütün geçmişi; detaydaki yıllık ızgara için. */
    fun historyOf(uuid: String): Flow<List<HabitCheck>> =
        repository.observeChecksForHabit(uuid)

    /**
     * Geçmiş bir günü işaretler ya da işareti kaldırır.
     *
     * Satırdaki şerit yalnız son yedi günü kapsıyor; detaydaki ızgarada
     * bir yıl geriye gidebildiğimiz için ayrı bir yol gerekiyor.
     */
    fun setDay(item: HabitUiItem, date: Int, done: Boolean) {
        viewModelScope.launch {
            val target = item.habit.targetPerDay.coerceAtLeast(1)
            repository.setCheckCount(item.habit.uuid, date, if (done) target else 0)
        }
    }

    fun createHabit(
        name: String,
        schedule: HabitSchedule,
        targetPerDay: Int,
        colorArgb: Int? = null,
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createHabit(
                name = name,
                schedule = schedule,
                targetPerDay = targetPerDay,
                colorArgb = colorArgb,
            )
        }
    }

    /**
     * Düzenleme penceresinden gelen değişiklikleri yazar. Depodaki
     * updateHabit bütün alanı birden aldığı için mevcut kaydı kopyalayıp
     * yalnız penceredeki alanları değiştiriyoruz; açıklama, hatırlatıcı ve
     * arşiv durumu olduğu gibi kalır.
     */
    fun updateHabit(
        habit: Habit,
        name: String,
        schedule: HabitSchedule,
        targetPerDay: Int,
        colorArgb: Int?,
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateHabit(
                habit.copy(
                    name = name,
                    schedule = schedule,
                    targetPerDay = targetPerDay,
                    colorArgb = colorArgb,
                ),
            )
        }
    }

    fun deleteHabit(uuid: String) {
        viewModelScope.launch { repository.deleteHabit(uuid) }
    }

    fun setArchived(uuid: String, archived: Boolean) {
        viewModelScope.launch { repository.setArchived(uuid, archived) }
    }
}

private fun buildState(
    today: Int,
    habits: List<Habit>,
    checks: List<HabitCheck>,
): HabitsUiState {
    val checksByHabit: Map<String, List<HabitCheck>> = checks.groupBy { it.habitUuid }
    val items = habits.map { habit ->
        val habitChecks = checksByHabit[habit.uuid].orEmpty()
        val completed = habitChecks
            .filter { it.count >= habit.targetPerDay }
            .mapTo(mutableSetOf()) { it.date }
        HabitUiItem(
            habit = habit,
            todayCount = habitChecks.firstOrNull { it.date == today }?.count ?: 0,
            currentStreak = HabitStreaks.currentStreak(habit.schedule, completed, today),
            isDueToday = HabitStreaks.needsToday(habit.schedule, completed, today),
            canCheckToday = HabitStreaks.isDue(habit.schedule, today),
            doneThisWeek = HabitStreaks.doneInWeekOf(completed, today),
            week = (6 downTo 0).map { offset ->
                val date = today - offset
                DayCell(
                    date = date,
                    isDue = HabitStreaks.isDue(habit.schedule, date),
                    isComplete = date in completed,
                    isToday = date == today,
                    count = habitChecks.firstOrNull { it.date == date }?.count ?: 0,
                )
            },
        )
    }
    return HabitsUiState(today = today, items = items, loaded = true)
}

internal fun currentEpochDay(): Int =
    Clock.System.todayIn(TimeZone.currentSystemDefault()).toEpochDays()

/** Yerel gece yarısına kalan süre; saat tam dönerken eski güne düşmemek için yarım saniye payla. */
internal fun millisToNextDay(): Long {
    val zone = TimeZone.currentSystemDefault()
    val midnight = LocalDate.fromEpochDays(currentEpochDay() + 1).atStartOfDayIn(zone)
    return ((midnight - Clock.System.now()).inWholeMilliseconds + 500).coerceAtLeast(1_000)
}
