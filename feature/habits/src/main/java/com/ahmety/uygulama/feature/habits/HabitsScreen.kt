package com.ahmety.uygulama.feature.habits

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezCard
import com.ahmety.uygulama.core.designsystem.MerkezCelebration
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezPalette
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTokens
import com.ahmety.uygulama.core.designsystem.merkezColors
import com.ahmety.uygulama.core.model.Habit
import com.ahmety.uygulama.core.model.HabitSchedule
import com.ahmety.uygulama.core.model.HabitStreaks

/** Rozetin görünen çapı; 48'lik dokunma alanının içinde durur. */
private val BadgeSize = 44.dp

/** Hafta şeridinde bir sütunun en dar hâli: gün harfi ve nokta sığsın. */
private val DayColumnMin = 40.dp

/** Şeritteki gün noktası. Eskiden 14'tü; parmakla seçilemiyordu. */
private val DayDot = 20.dp

/** Alışkanlığın kendi rengi; seçilmemişse kimliğinden kalıcı bir renk. */
internal fun Habit.accentColor(): Color =
    colorArgb?.let { Color(it) } ?: MerkezPalette.colorFor(uuid)

/** Listede en az kullanılan renk; yeni alışkanlıklar hep aynı renkle başlamasın. */
internal fun leastUsedAccent(habits: List<Habit>): Color {
    val used = habits.map { it.accentColor() }
    return MerkezPalette.accentColors.minBy { color -> used.count { it == color } }
}

/**
 * Rengi, [background] üstünde seçilene kadar [toward]'a yaklaştırır. Hardal açık temada,
 * arduvaz koyu temada zeminle neredeyse birdi; 3:1, yazı olmayan işaretler için alt sınır.
 */
internal fun Color.readableOn(background: Color, toward: Color): Color {
    val back = background.luminance() + 0.05f
    for (step in 0..10) {
        val candidate = lerp(this, toward, step / 10f)
        val own = candidate.luminance() + 0.05f
        if (maxOf(own, back) / minOf(own, back) >= 3f) return candidate
    }
    return toward
}

/**
 * Vurgu renginin üstüne yazılacak işaret rengi.
 *
 * Eskiden hep beyazdı; hardal (#F9A825) üstünde beyaz onay 2:1 kontrastla
 * neredeyse görünmüyordu. Beyazla koyu mürekkep arasından kontrastı yüksek
 * olanı seçiyoruz (WCAG göreli parlaklık formülü).
 */
internal fun inkOn(accent: Color): Color {
    val l = accent.luminance()
    val ink = Color(MerkezTokens.Light.onSurface)
    val white = Color(MerkezTokens.Fixed.ON_FILL)
    val withWhite = (white.luminance() + 0.05f) / (l + 0.05f)
    val withInk = (l + 0.05f) / (ink.luminance() + 0.05f)
    return if (withInk > withWhite) ink else white
}

/**
 * Listedeki bir alışkanlık.
 *
 * Kalıp popüler alışkanlık uygulamalarından: ilerleme rozeti + ad + seri
 * + son yedi günün şeridi. Şeritteki geçmiş günlere dokunarak unutulan
 * işaretleme geriye dönük yapılabiliyor; seri kaybı bu kategorideki en
 * büyük kullanıcı acısı.
 *
 * Kartın gövdesi detayı açar, tamamlama rozetin kendisindedir: bütün kart
 * 'tamamla' olunca geçmişe bakmanın yolu kalmıyordu.
 */
@Composable
internal fun HabitRow(
    item: HabitUiItem,
    onOpen: () -> Unit,
    onAdvance: () -> Unit,
    onToggleDay: (DayCell) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val accent = item.habit.accentColor()

    MerkezCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onOpen,
        color = if (item.isDoneToday) {
            // Bugün biten kart hafifçe kendi renginde: listeye bakınca neyin
            // kaldığı tek tek okumadan görülsün.
            accent.copy(alpha = 0.10f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentPadding = PaddingValues(
            start = MerkezSpacing.sm,
            end = MerkezSpacing.xxs,
            top = MerkezSpacing.xs,
            bottom = MerkezSpacing.sm,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Seri bir kilometre taşına ulaştığı anda bir kez patlıyor;
            // her işaretlemede olsa birkaç günde bıkkınlık verirdi.
            var celebrate by remember(item.habit.uuid) { mutableStateOf(false) }
            var lastStreak by remember(item.habit.uuid) { mutableIntStateOf(item.currentStreak) }
            LaunchedEffect(item.currentStreak) {
                if (item.currentStreak > lastStreak && item.currentStreak in MILESTONES) {
                    celebrate = true
                }
                lastStreak = item.currentStreak
            }

            Box(contentAlignment = Alignment.Center) {
                ProgressBadge(
                    count = item.todayCount,
                    target = item.habit.targetPerDay,
                    done = item.isDoneToday,
                    enabled = item.canCheckToday,
                    accent = accent,
                    name = item.habit.name,
                    onClick = {
                        // Uzun basış titreşimi bir onay için fazla ağırdı.
                        haptics.performHapticFeedback(
                            if (item.isDoneToday) HapticFeedbackType.ContextClick else HapticFeedbackType.Confirm,
                        )
                        onAdvance()
                    },
                )
                // Kit kutlamayı kendi katmanında çiziyor; satır büyümüyor.
                MerkezCelebration(
                    play = celebrate,
                    accent = accent,
                    onFinished = { celebrate = false },
                    modifier = Modifier.size(160.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = MerkezSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
            ) {
                Text(
                    text = item.habit.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                HabitSummaryLine(item)
            }

            MerkezIconButton(onClick = onMore, tip = "${item.habit.name} için seçenekler") {
                Icon(
                    MerkezIcons.MoreVert,
                    contentDescription = "${item.habit.name} için seçenekler",
                )
            }
        }

        Spacer(Modifier.height(MerkezSpacing.xs))
        WeekStrip(
            week = item.week,
            accent = accent,
            target = item.habit.targetPerDay,
            onToggleDay = { cell ->
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onToggleDay(cell)
            },
            modifier = Modifier.padding(end = MerkezSpacing.xs),
        )
    }
}

/**
 * Özet satırı: sıklık ve seri. Sıklık eskiden menünün devre dışı ilk
 * öğesiydi; ancak menü açılınca görülüyordu.
 */
@Composable
private fun HabitSummaryLine(item: HabitUiItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val schedule = item.habit.schedule
        Text(
            // Haftalıkta payda zaten sıklık; "Haftada 3 gün" ayrıca yazılmıyor.
            text = if (schedule is HabitSchedule.TimesPerWeek) {
                weekProgressLabel(item.doneThisWeek, schedule)
            } else {
                scheduleLabel(schedule)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (item.currentStreak > 0) {
            val streak = MaterialTheme.merkezColors.streak
            val label = streakLabel(item.habit.schedule, item.currentStreak)
            Text(
                text = "  ·  ",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Emoji yerine kendi çizdiğimiz alev: emoji her markanın yazı
            // tipinde başka çiziliyor. Renk 'seri' anlamındaki amber; artık
            // alışkanlığın rengi değil, çünkü hardal ya da arduvaz üstünde
            // seri sayısı okunmuyordu.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = "Seri: $label"
                },
            ) {
                Icon(
                    imageVector = MerkezIcons.Flame,
                    contentDescription = null,
                    tint = streak,
                    modifier = Modifier.size(MerkezSizes.progressInline),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = streak,
                    maxLines = 1,
                    modifier = Modifier.padding(start = MerkezSpacing.xxs),
                )
            }
        }
    }
}

/**
 * Son yedi gün: her sütunda gün harfi ve bir nokta. Dolu nokta = yapıldı,
 * soluk = yapılmadı, halka = bugün.
 *
 * Gün harfi yokken yedi noktanın hangisinin dün olduğunu saymak
 * gerekiyordu. Sütunlar eşit genişlikte; nokta 20, dokunma alanı 48.
 */
@Composable
private fun WeekStrip(
    week: List<DayCell>,
    accent: Color,
    target: Int,
    onToggleDay: (DayCell) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = modifier.fillMaxWidth()) {
        week.forEach { cell ->
            val stateText = when {
                cell.isComplete -> "yapıldı"
                target > 1 && cell.count > 0 -> "${cell.count}/$target"
                cell.isDue -> "yapılmadı"
                else -> "planda yok"
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .widthIn(min = DayColumnMin)
                    .clip(MaterialTheme.shapes.small)
                    .let {
                        // Bugünü rozet işaretliyor; şerit geçmiş günleri
                        // düzeltmek için. Bugüne dokunmak iki ayrı yol olurdu.
                        if (cell.isToday) {
                            it.semantics(mergeDescendants = true) {
                                contentDescription = "Bugün, $stateText"
                            }
                        } else {
                            it
                                .toggleable(
                                    value = cell.isComplete,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggleDay(cell) },
                                )
                                .semantics {
                                    contentDescription = dayFullName(cell.date)
                                    stateDescription = stateText
                                }
                        }
                    }
                    .padding(vertical = MerkezSpacing.xxs),
            ) {
                Text(
                    text = dayNarrowNames[HabitStreaks.dayOfWeekIndex(cell.date)],
                    style = MaterialTheme.typography.labelSmall,
                    color = if (cell.isToday) colors.onSurface else colors.onSurfaceVariant,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(top = MerkezSpacing.xxs)
                        .size(DayDot)
                        .clip(CircleShape)
                        .background(
                            when {
                                cell.isComplete -> accent
                                // Çizgi rengi değil: Brütalizm'de çizgi siyah, boş gün dolu gibi duruyordu.
                                cell.isDue -> colors.onSurface.copy(alpha = 0.12f)
                                else -> colors.onSurface.copy(alpha = 0.05f)
                            },
                        )
                        .let {
                            if (cell.isToday && !cell.isComplete) {
                                it.border(2.dp, colors.onSurfaceVariant, CircleShape)
                            } else {
                                it
                            }
                        },
                ) {
                    if (cell.isComplete) {
                        Icon(
                            MerkezIcons.Check,
                            contentDescription = null,
                            tint = inkOn(accent),
                            modifier = Modifier.size(MerkezSizes.progressInline),
                        )
                    } else if (target > 1 && cell.count > 0) {
                        // Yarım gün: kaçta kaçının yapıldığı noktanın çevresinde halka.
                        CircularProgressIndicator(
                            progress = { (cell.count.toFloat() / target).coerceIn(0f, 1f) },
                            modifier = Modifier.size(DayDot),
                            color = accent,
                            strokeWidth = 3.dp,
                            trackColor = Color.Transparent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressBadge(
    count: Int,
    target: Int,
    done: Boolean,
    enabled: Boolean,
    accent: Color,
    name: String,
    onClick: () -> Unit,
) {
    // Tamamlanınca küçük bir "pop": bu kategorinin en sevilen hissi.
    val scale by animateFloatAsState(
        targetValue = if (done) 1f else 0.92f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "habitPop",
    )
    val progress by animateFloatAsState(
        targetValue = if (target <= 0) 0f else (count.toFloat() / target).coerceIn(0f, 1f),
        label = "habitProgress",
    )
    val state = when {
        done -> "tamamlandı"
        target > 1 -> "$count/$target"
        else -> "yapılmadı"
    }

    // Dokunma alanı 48; görünen rozet 44 ve içinde ölçekleniyor.
    Box(
        modifier = Modifier
            .size(MerkezSizes.touch)
            .clip(CircleShape)
            .toggleable(
                value = done,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { onClick() },
            )
            .semantics {
                contentDescription = name
                stateDescription = if (enabled) state else "bugün planda yok"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(BadgeSize)
                .scale(scale),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Box(
                    modifier = Modifier
                        .size(BadgeSize)
                        .background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MerkezIcons.Check,
                        contentDescription = null,
                        tint = inkOn(accent),
                    )
                }
            } else {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(BadgeSize),
                    color = if (enabled) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                if (target > 1) {
                    Text(
                        text = "$count/$target",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        // "10/12" büyük yazıda halkanın içinde ikiye bölünüyordu.
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible,
                    )
                }
            }
        }
    }
}

/**
 * Arşivdeki bir alışkanlık. İşaretleme ve seri yok, çünkü arşiv 'şimdilik
 * takip etmiyorum' demek; yalnız geri getirme ve silme var.
 */
@Composable
internal fun ArchivedHabitRow(
    habit: Habit,
    onUnarchive: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MerkezCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = MerkezSpacing.md,
            end = MerkezSpacing.xxs,
            top = MerkezSpacing.sm,
            bottom = MerkezSpacing.sm,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(MerkezSizes.progressInline)
                    .background(habit.accentColor(), CircleShape),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = MerkezSpacing.sm),
            ) {
                Text(
                    text = habit.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = scheduleLabel(habit.schedule),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MerkezIconButton(onClick = onUnarchive, tip = "Arşivden çıkar") {
                Icon(MerkezIcons.Undo, contentDescription = "${habit.name} arşivden çıkar")
            }
            MerkezIconButton(onClick = onDelete, tip = "${habit.name} sil") {
                Icon(
                    MerkezIcons.Trash,
                    contentDescription = "${habit.name} sil",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
