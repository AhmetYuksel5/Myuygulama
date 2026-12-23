package com.ahmety.uygulama.feature.habits

import androidx.compose.animation.core.Spring
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezBottomActionBar
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSnackbarHost
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.model.HabitCheck
import com.ahmety.uygulama.core.model.HabitSchedule
import com.ahmety.uygulama.core.model.HabitStreaks
import kotlinx.datetime.LocalDate

/** Bir yıl kaç haftaya sığıyor: elli iki tam hafta artı içinde bulunulan. */
private const val WEEKS = 53

/**
 * Izgara hücresi ve aralığı. Eskiden 13 + 3'tü; parmakla tek bir günü
 * seçmek şanstı. 20 + 4 = 24'lük adım sık ızgaralar için en küçük aralık,
 * ve ikinci yol olarak alttaki çubuk var.
 */
private val Cell = 20.dp
private val Gap = 4.dp
private val Step = Cell + Gap

/** Seri halkasının çapı ve kalınlığı. */
private val RingSize = 116.dp
private val RingStroke = 10.dp

/**
 * Alışkanlığın detay ekranı: seri halkası, sayılar ve bir yıllık takvim.
 *
 * Satırdaki yedi günlük şerit "bu hafta ne oldu" sorusunu cevaplıyor ama
 * "geçen kış ne yapıyordum" sorusunu cevaplamıyor. Bir yıllık ızgara
 * mevsimliği gösteriyor; insanlar alışkanlıklarını hep aynı aylarda
 * bırakıyor ve bu ancak böyle görünüyor.
 *
 * İşaretleme iki adımlı: kareye dokununca gün seçilir, alttaki çubuk o
 * günün durumunu söyler ve düğmesi değiştirir. Eskiden dokunuş doğrudan
 * değiştiriyordu; 13'lük karelerde yanlış güne dokunmak sessizce seriyi
 * bozuyordu.
 */
@Composable
internal fun HabitDetailScreen(
    item: HabitUiItem,
    /** Bütün geçmiş; dosyadan okunana kadar null. */
    checks: List<HabitCheck>?,
    today: Int,
    snackbarHost: SnackbarHostState,
    /** [count] günün şimdiki sayacı; geri alınınca ona dönülüyor. */
    onToggleDay: (date: Int, done: Boolean, count: Int) -> Unit,
    onSetCount: (date: Int, count: Int) -> Unit,
    onAdvanceDay: (date: Int) -> Unit,
    onDismiss: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = item.habit.accentColor()
    val schedule = item.habit.schedule
    val target = item.habit.targetPerDay.coerceAtLeast(1)

    // Geçmiş gelene kadar satırdaki son yedi gün: ekran boş açılıp bir an sonra
    // sayıları ve düğmesi değişmesin.
    val counts = remember(checks, item.week) {
        checks?.associate { it.date to it.count } ?: item.week.associate { it.date to it.count }
    }
    val completed = remember(counts, target) { counts.filterValues { it >= target }.keys }
    val longest = remember(completed, schedule, today) {
        HabitStreaks.longestStreak(schedule, completed, today)
    }
    // Izgaranın kapsadığı aralık: bugünün haftasının sonundan geriye bir yıl.
    val gridEnd = remember(today) { HabitStreaks.weekStart(today) + 6 }
    val gridStart = remember(gridEnd) { gridEnd - WEEKS * 7 + 1 }
    // Izgara tam haftalarla bir yıldan biraz uzun; sayı "son bir yıl" dediği kadar.
    val inWindow = remember(completed, today) { completed.count { it in (today - 364)..today } }

    // Açılışta bugün seçili: alttaki çubuk hemen bugünün durumunu söylüyor
    // ve kareye dokunmanın ne yaptığı ayrıca anlatılmadan görülüyor.
    var selected by rememberSaveable(item.habit.uuid) { mutableIntStateOf(today) }
    // Ekran açıkken gün dönerse seçim de bugüne geçsin; elle seçilmiş gün yerinde kalıyor.
    var lastToday by rememberSaveable(item.habit.uuid) { mutableIntStateOf(today) }
    LaunchedEffect(today) {
        if (selected == lastToday) selected = today
        lastToday = today
    }
    val selectedDone = selected in completed
    val selectedCount = counts[selected] ?: 0
    val selectedState = when {
        selectedDone -> "Yapıldı"
        target > 1 && selectedCount > 0 -> "$selectedCount/$target"
        !HabitStreaks.isDue(schedule, selected) -> "Planda yok"
        else -> "Yapılmadı"
    }
    val selectedLabel = (if (selected == today) "Bugün, " else "") +
        "${dayLongLabel(selected, today)} · $selectedState"

    MerkezScreen(
        title = item.habit.name,
        onBack = onDismiss,
        modifier = modifier,
        actions = {
            MerkezIconButton(onClick = onMore, tip = "Seçenekler") {
                Icon(MerkezIcons.MoreVert, contentDescription = "Seçenekler")
            }
        },
        bottomBar = {
            Column {
                MerkezSnackbarHost(snackbarHost)
                MerkezBottomActionBar(
                    // Günde birkaç kezse her basış bir tane: "İşaretle (3/5)".
                    primaryLabel = when {
                        selectedDone -> "İşareti kaldır"
                        target > 1 -> "İşaretle (${selectedCount + 1}/$target)"
                        else -> "Yapıldı olarak işaretle"
                    },
                    onPrimary = {
                        if (selectedDone || target == 1) {
                            onToggleDay(selected, !selectedDone, selectedCount)
                        } else {
                            onAdvanceDay(selected)
                        }
                    },
                    // Yarım günde fazla basılanı geri almanın yolu hedefe varıp sıfırlamaktı.
                    secondaryLabel = "Azalt".takeIf { !selectedDone && selectedCount > 0 },
                    onSecondary = { onSetCount(selected, selectedCount - 1) },
                    status = {
                        Text(
                            text = selectedLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }
        },
    ) {
        item(key = "siklik") {
            Text(
                text = if (schedule is HabitSchedule.TimesPerWeek) {
                    "${scheduleLabel(schedule)} · ${weekProgressLabel(item.doneThisWeek, schedule)}"
                } else {
                    scheduleLabel(schedule)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Serinin kendisi: sayıyı bir halkanın içine koymak, aynı sayıyı
        // satır arasında yazmaktan bambaşka bir şey. Halka bir sonraki
        // kilometre taşına ne kadar kaldığını da gösteriyor.
        item(key = "seri") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.lg),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = MerkezSpacing.lg),
            ) {
                StreakRing(
                    streak = item.currentStreak,
                    unit = streakUnit(schedule),
                    accent = accent,
                )
                Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm)) {
                    Stat("En uzun seri", if (checks == null) "–" else streakLabel(schedule, longest))
                    Stat("Son bir yılda", if (checks == null) "–" else "$inWindow gün")
                }
            }
        }

        item(key = "izgara-baslik") { SectionHeader("Son bir yıl") }
        item(key = "izgara") {
            YearGrid(
                gridStart = gridStart,
                today = today,
                counts = counts,
                target = target,
                isDue = { HabitStreaks.isDue(schedule, it) },
                selected = selected,
                selectedLabel = selectedLabel,
                accent = accent,
                onSelect = { selected = it },
            )
        }
    }
}

/**
 * Seri halkası.
 *
 * Yay bir sonraki kilometre taşına (7, 30, 100, 365) göre doluyor: "kaç
 * oldu" sorusunun yanına "hedefe ne kadar kaldı" sorusunun cevabını da
 * koyuyor. Birim alışkanlığa göre gün ya da hafta.
 */
@Composable
private fun StreakRing(streak: Int, unit: String, accent: Color) {
    val milestone = MILESTONES.firstOrNull { it > streak } ?: MILESTONES.last()
    val fraction by animateFloatAsState(
        targetValue = (streak.toFloat() / milestone).coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "seriHalkasi",
    )
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val arc = accent.readableOn(track, MaterialTheme.colorScheme.onSurface)
    val caption = if (streak >= MILESTONES.last()) unit else "/ $milestone $unit"

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = "Şu anki seri: $streak $unit"
        },
    ) {
        Canvas(modifier = Modifier.size(RingSize)) {
            val stroke = RingStroke.toPx()
            val inset = stroke / 2f
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = arc,
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$streak",
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                // Sayı alışkanlığın renginde değil: hardal ve arduvazda okunmuyordu.
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Kutlamaya değer seriler. */
internal val MILESTONES = listOf(7, 30, 100, 365)

@Composable
private fun Stat(label: String, value: String) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
        )
    }
}

/**
 * Bir yıllık ızgara: sütun hafta, satır haftanın günü. Yarım gün alttan sayacı kadar
 * dolu, planda olmayan gün hafta şeridindeki gibi soluk.
 *
 * Tek bir [Canvas]; üç yüz yetmiş bir ayrı bileşen kurmak ekranı
 * yavaşlatırdı. Dokunma noktası aynı hesapla güne çevriliyor. Gün harfleri
 * kaymayan sol sütunda: ızgara sağa kaydırılınca da hangi satırın hangi gün
 * olduğu görünsün.
 */
@Composable
private fun YearGrid(
    gridStart: Int,
    today: Int,
    counts: Map<Int, Int>,
    target: Int,
    isDue: (Int) -> Boolean,
    selected: Int,
    selectedLabel: String,
    accent: Color,
    onSelect: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val empty = colors.surfaceVariant
    val fill = accent.readableOn(empty, colors.onSurface)
    val todayRing = colors.onSurfaceVariant
    val selectionRing = colors.onSurface

    val scroll = rememberScrollState()
    // En yeni hafta sağda; açılınca bu ay görünsün diye sona kaydırıyoruz.
    LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }

    Row(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(end = MerkezSpacing.xxs)) {
            Box(Modifier.height(MonthRowHeight))
            dayNarrowNames.forEach { label ->
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.height(Step),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scroll),
        ) {
            MonthLabels(gridStart = gridStart, step = Step)
            Canvas(
                modifier = Modifier
                    .width(Step * WEEKS)
                    .height(Step * 7)
                    .semantics {
                        // Kareler tek bir çizim; ekran okuyucuyla gün gün gezmenin yolu eylemler.
                        contentDescription = "Son bir yılın takvimi"
                        stateDescription = selectedLabel
                        customActions = listOfNotNull(
                            CustomAccessibilityAction("Önceki gün") { onSelect(selected - 1); true }
                                .takeIf { selected > gridStart },
                            CustomAccessibilityAction("Sonraki gün") { onSelect(selected + 1); true }
                                .takeIf { selected < today },
                        )
                    }
                    .pointerInput(gridStart, today) {
                        detectTapGestures { offset ->
                            val stepPx = with(density) { Step.toPx() }
                            val week = (offset.x / stepPx).toInt()
                            val day = (offset.y / stepPx).toInt()
                            if (week in 0 until WEEKS && day in 0..6) {
                                val date = gridStart + week * 7 + day
                                if (date <= today) onSelect(date)
                            }
                        }
                    },
            ) {
                val cellPx = Cell.toPx()
                val stepPx = Step.toPx()
                val radius = CornerRadius(cellPx * 0.25f)
                val ring = 2.dp.toPx()
                for (week in 0 until WEEKS) {
                    for (day in 0..6) {
                        val date = gridStart + week * 7 + day
                        if (date > today) continue
                        val topLeft = Offset(week * stepPx, day * stepPx)
                        val part = ((counts[date] ?: 0).toFloat() / target).coerceIn(0f, 1f)
                        if (part < 1f) {
                            drawRoundRect(
                                color = if (isDue(date)) empty else empty.copy(alpha = 0.35f),
                                topLeft = topLeft,
                                size = Size(cellPx, cellPx),
                                cornerRadius = radius,
                            )
                        }
                        if (part > 0f) {
                            clipRect(top = topLeft.y + cellPx * (1f - part)) {
                                drawRoundRect(
                                    color = fill,
                                    topLeft = topLeft,
                                    size = Size(cellPx, cellPx),
                                    cornerRadius = radius,
                                )
                            }
                        }
                        if (date == selected) {
                            // Seçim çerçevesi hücrenin dışında, aralığın içinde:
                            // hücrenin rengi (yapıldı/yapılmadı) örtülmesin.
                            val out = ring * 1.5f
                            drawRoundRect(
                                color = selectionRing,
                                topLeft = Offset(topLeft.x - out / 2f, topLeft.y - out / 2f),
                                size = Size(cellPx + out, cellPx + out),
                                cornerRadius = CornerRadius(radius.x + out / 2f),
                                style = Stroke(width = ring),
                            )
                        } else if (date == today) {
                            drawRoundRect(
                                color = todayRing,
                                topLeft = Offset(topLeft.x + ring / 2f, topLeft.y + ring / 2f),
                                size = Size(cellPx - ring, cellPx - ring),
                                cornerRadius = radius,
                                style = Stroke(width = ring),
                            )
                        }
                    }
                }
            }
        }
    }
}

private val MonthRowHeight = 20.dp

/** Ay adları: ızgarada nerede olduğunu anlamanın tek yolu. */
@Composable
private fun MonthLabels(gridStart: Int, step: Dp) {
    Row(modifier = Modifier.height(MonthRowHeight), verticalAlignment = Alignment.Top) {
        var previousMonth = -1
        for (week in 0 until WEEKS) {
            val date = LocalDate.fromEpochDays(gridStart + week * 7)
            val label = if (date.monthNumber != previousMonth) {
                previousMonth = date.monthNumber
                monthShortNames[date.monthNumber - 1]
            } else {
                ""
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                // Ad 24'lük sütundan taşabilir: yanındaki hafta zaten boş.
                overflow = TextOverflow.Visible,
                modifier = Modifier.width(step),
            )
        }
    }
}
