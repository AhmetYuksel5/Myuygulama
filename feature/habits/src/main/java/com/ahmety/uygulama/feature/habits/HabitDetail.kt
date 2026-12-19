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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezBottomActionBar
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.model.HabitCheck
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
    checks: List<HabitCheck>,
    today: Int,
    onToggleDay: (date: Int, done: Boolean) -> Unit,
    onAdvanceDay: (date: Int) -> Unit,
    onDismiss: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = item.habit.accentColor()
    val schedule = item.habit.schedule
    val target = item.habit.targetPerDay.coerceAtLeast(1)

    val completed = remember(checks, target) {
        checks.filter { it.count >= target }.map { it.date }.toSet()
    }
    val longest = remember(completed, schedule, today) {
        HabitStreaks.longestStreak(schedule, completed, today)
    }
    // Izgaranın kapsadığı aralık: bugünün haftasının sonundan geriye bir yıl.
    val gridEnd = remember(today) { HabitStreaks.weekStart(today) + 6 }
    val gridStart = remember(gridEnd) { gridEnd - WEEKS * 7 + 1 }
    val inWindow = remember(completed, gridStart, gridEnd) {
        completed.count { it in gridStart..gridEnd }
    }

    // Açılışta bugün seçili: alttaki çubuk hemen bugünün durumunu söylüyor
    // ve kareye dokunmanın ne yaptığı ayrıca anlatılmadan görülüyor.
    var selected by rememberSaveable(item.habit.uuid) { mutableIntStateOf(today) }
    val selectedDone = selected in completed
    val selectedCount = checks.firstOrNull { it.date == selected }?.count ?: 0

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
            MerkezBottomActionBar(
                // Günde birkaç kezse her basış bir tane: "İşaretle (3/5)".
                primaryLabel = when {
                    selectedDone -> "İşareti kaldır"
                    target > 1 -> "İşaretle (${selectedCount + 1}/$target)"
                    else -> "Yapıldı olarak işaretle"
                },
                onPrimary = {
                    if (selectedDone || target == 1) onToggleDay(selected, !selectedDone) else onAdvanceDay(selected)
                },
                status = {
                    val state = when {
                        selectedDone -> "Yapıldı"
                        target > 1 && selectedCount > 0 -> "$selectedCount/$target"
                        !HabitStreaks.isDue(schedule, selected) -> "Planda yok"
                        else -> "Yapılmadı"
                    }
                    val prefix = if (selected == today) "Bugün, " else ""
                    Text(
                        text = "$prefix${dayLongLabel(selected, today)} · $state",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        },
    ) {
        item(key = "siklik") {
            Text(
                text = scheduleLabel(schedule),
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
                    Stat("En uzun seri", streakLabel(schedule, longest))
                    Stat("Son bir yılda", "$inWindow gün")
                }
            }
        }

        item(key = "izgara-baslik") { SectionHeader("Son bir yıl") }
        item(key = "izgara") {
            YearGrid(
                gridStart = gridStart,
                today = today,
                completed = completed,
                selected = selected,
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
                color = accent,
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
                color = accent,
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
 * Bir yıllık ızgara: sütun hafta, satır haftanın günü.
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
    completed: Set<Int>,
    selected: Int,
    accent: Color,
    onSelect: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val empty = colors.surfaceVariant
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
                        contentDescription = "Son bir yılın takvimi. Bir gün seçince alttaki düğmeyle işaretlenir."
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
                        drawRoundRect(
                            color = if (date in completed) accent else empty,
                            topLeft = topLeft,
                            size = Size(cellPx, cellPx),
                            cornerRadius = radius,
                        )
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
                modifier = Modifier.width(step),
            )
        }
    }
}
