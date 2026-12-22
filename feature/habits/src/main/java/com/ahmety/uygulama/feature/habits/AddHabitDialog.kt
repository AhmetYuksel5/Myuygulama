package com.ahmety.uygulama.feature.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.ColorSwatchRow
import com.ahmety.uygulama.core.designsystem.MerkezButton
import com.ahmety.uygulama.core.designsystem.MerkezPalette
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextButton
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.SettingsGroup
import com.ahmety.uygulama.core.designsystem.SettingsStepperRow
import com.ahmety.uygulama.core.designsystem.Swatch
import com.ahmety.uygulama.core.designsystem.rememberCloseSheet
import com.ahmety.uygulama.core.model.Habit
import com.ahmety.uygulama.core.model.HabitSchedule

private enum class ScheduleKind(val label: String) {
    DAILY("Her gün"),
    SPECIFIC_DAYS("Belirli günler"),

    // Eski adı 'Haftada N kez'. Kayıtta hâlâ TimesPerWeek; yalnız ad değişti.
    TIMES_PER_WEEK("Haftada birkaç gün"),
}

/** Pazartesi–Cuma: yeni bir 'Belirli günler' seçiminin başlangıcı. */
private const val WEEKDAYS_MASK = 0b0011111

/** Haftada kaç gün: depodaki aralık 1..7, aynen korunuyor. */
private val TimesPerWeekRange = 1..7

/** Günde kaç kez: depodaki aralık 1..20, aynen korunuyor. */
private val TargetPerDayRange = 1..20

/** Gün düğmesinin görünen çapı; dokunma alanı 48. */
private val DayButtonSize = 40.dp

/** [MerkezPalette.accentColors] sırasıyla; renk TalkBack'te adıyla okunsun. */
private val accentNames = listOf(
    "Çivit", "Çam yeşili", "Turuncu", "Fuşya", "Yeşil",
    "Okyanus mavisi", "Mor", "Hardal", "Kahve", "Arduvaz",
)

/**
 * Alışkanlık ekleme ve düzenleme alt penceresi.
 *
 * Eskiden yalnız ekleyen bir AlertDialog'du: üç sıklık çipi ve yedi gün
 * çipi dar ekranda taşıyordu, alışkanlık bir kez eklenince adı ya da
 * sıklığı değiştirilemiyordu. Şimdi [editing] verilirse aynı pencere
 * 'Alışkanlığı düzenle' olarak açılır ve alanları o kayıttan doldurur.
 *
 * @param suggestedColor yeni alışkanlıkta seçili gelen renk; seçimsiz açılınca hangi rengi
 *  alacağı eklenene kadar belli olmuyordu.
 * @param onConfirm ad, sıklık, günde kaç kez ve renk (null = kimliğe göre
 *  kendiliğinden atanan renk).
 */
@Composable
fun AddHabitDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, schedule: HabitSchedule, targetPerDay: Int, colorArgb: Int?) -> Unit,
    editing: Habit? = null,
    suggestedColor: Color? = null,
) {
    val initial = editing?.schedule
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    var kind by rememberSaveable {
        mutableStateOf(
            when (initial) {
                is HabitSchedule.SpecificDays -> ScheduleKind.SPECIFIC_DAYS
                is HabitSchedule.TimesPerWeek -> ScheduleKind.TIMES_PER_WEEK
                else -> ScheduleKind.DAILY
            },
        )
    }
    var daysMask by rememberSaveable {
        mutableIntStateOf((initial as? HabitSchedule.SpecificDays)?.daysMask ?: WEEKDAYS_MASK)
    }
    var timesPerWeek by rememberSaveable {
        mutableIntStateOf(((initial as? HabitSchedule.TimesPerWeek)?.times ?: 3).coerceIn(TimesPerWeekRange))
    }
    var targetPerDay by rememberSaveable {
        mutableIntStateOf((editing?.targetPerDay ?: 1).coerceIn(TargetPerDayRange))
    }
    // null: alışkanlık kimliğinden kalıcı bir renk alır (eski kayıtlar).
    // Düzenlemede kayıttaki değer olduğu gibi başlar.
    var colorArgb by rememberSaveable {
        mutableStateOf(if (editing == null) suggestedColor?.toArgb() else editing.colorArgb)
    }

    val schedule = when (kind) {
        ScheduleKind.DAILY -> HabitSchedule.Daily
        ScheduleKind.SPECIFIC_DAYS -> HabitSchedule.SpecificDays(daysMask)
        ScheduleKind.TIMES_PER_WEEK -> HabitSchedule.TimesPerWeek(timesPerWeek)
    }
    val noDays = kind == ScheduleKind.SPECIFIC_DAYS && daysMask == 0
    val valid = name.isNotBlank() && !noDays

    val focus = remember { FocusRequester() }
    // Yeni alışkanlıkta ilk iş ad yazmak; klavye kendiliğinden açılsın.
    // Düzenlemede açılmıyor: çoğu zaman yalnız sıklık ya da renk değişiyor.
    LaunchedEffect(Unit) { if (editing == null) runCatching { focus.requestFocus() } }

    MerkezSheet(
        onDismiss = onDismiss,
        title = if (editing == null) "Yeni alışkanlık" else "Alışkanlığı düzenle",
        // Düğmeler altta yapışık kalsın diye kaydırmayı kendimiz yapıyoruz.
        scrollable = false,
    ) {
        // Pencere önce aşağı kayıp kapansın, sonra sonuç işlensin; doğrudan
        // onDismiss çağrılınca alt pencere animasyonsuz kayboluyordu.
        val close = rememberCloseSheet()
        val submit = {
            if (valid) {
                val result = name.trim()
                val chosen = schedule
                close { onConfirm(result, chosen, targetPerDay, colorArgb) }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(MerkezSpacing.sm),
        ) {
            MerkezTextField(
                value = name,
                onValueChange = { name = it },
                label = "Ad",
                modifier = Modifier.focusRequester(focus),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                // Klavyedeki 'Bitti' ad yazılınca doğrudan kaydetsin.
                onImeAction = { submit() },
            )

            FieldLabel("Sıklık")
            Column(Modifier.selectableGroup()) {
                ScheduleKind.entries.forEach { option ->
                    RadioRow(
                        label = option.label,
                        selected = kind == option,
                        onSelect = { kind = option },
                    )
                    if (option == ScheduleKind.SPECIFIC_DAYS && kind == option) {
                        DayPicker(
                            mask = daysMask,
                            onToggle = { index -> daysMask = daysMask xor (1 shl index) },
                        )
                        if (noDays) {
                            Text(
                                text = "En az bir gün seç",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = MerkezSpacing.xxs),
                            )
                        }
                    }
                }
            }

            SettingsGroup {
                if (kind == ScheduleKind.TIMES_PER_WEEK) {
                    SettingsStepperRow(
                        title = "Haftada kaç gün",
                        value = timesPerWeek,
                        onValueChange = { timesPerWeek = it.coerceIn(TimesPerWeekRange) },
                        range = TimesPerWeekRange,
                        valueLabel = { "$it gün" },
                    )
                }
                SettingsStepperRow(
                    title = "Günde kaç kez",
                    value = targetPerDay,
                    onValueChange = { targetPerDay = it.coerceIn(TargetPerDayRange) },
                    range = TargetPerDayRange,
                    valueLabel = { "$it kez" },
                )
            }

            FieldLabel("Renk")
            val palette = MerkezPalette.accentColors
            ColorSwatchRow(
                swatches = palette.mapIndexed { index, color ->
                    Swatch(color = color, name = accentNames.getOrElse(index) { "Renk ${index + 1}" })
                },
                selectedIndex = colorArgb?.let { argb -> palette.indexOfFirst { it.toArgb() == argb } }
                    ?: editing?.let { habit -> palette.indexOf(MerkezPalette.colorFor(habit.uuid)) }
                    ?: -1,
                onSelect = { colorArgb = palette[it].toArgb() },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MerkezSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MerkezTextButton(onClick = { close {} }) { Text("Vazgeç") }
            MerkezButton(
                onClick = submit,
                enabled = valid,
                modifier = Modifier.heightIn(min = MerkezSizes.touch),
            ) {
                Text(if (editing == null) "Ekle" else "Kaydet")
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = MerkezSpacing.xs),
    )
}

/** Bütün satır seçilir; küçük radyo düğmesine nişan almak gerekmesin. */
@Composable
private fun RadioRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MerkezSizes.rowOneLine)
            .clip(MaterialTheme.shapes.small)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        // Varsayılan metin stili zaten satır başlığı stili (Manrope 16).
        Text(
            text = label,
            modifier = Modifier.padding(start = MerkezSpacing.md),
        )
    }
}

/**
 * Yedi yuvarlak gün düğmesi. Çip sırası dar ekranda taşıyordu; yuvarlaklar
 * 40'lık görünür; dokunma alanı 48 yüksek, eni satırın yedide biri. Sabit 48 en dar
 * ekranda yedi güne yetmiyor, pazar kesiliyordu.
 */
@Composable
private fun DayPicker(mask: Int, onToggle: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth()) {
        dayNarrowNames.forEachIndexed { index, label ->
            val selected = (mask shr index) and 1 == 1
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(MerkezSizes.touch)
                    .clip(CircleShape)
                    .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle(index) })
                    .semantics { contentDescription = dayFullNames[index] },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(DayButtonSize)
                        .clip(CircleShape)
                        .background(if (selected) colors.primary else colors.surfaceContainerHigh)
                        .border(1.dp, if (selected) colors.primary else colors.outlineVariant, CircleShape),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) colors.onPrimary else colors.onSurface,
                    )
                }
            }
        }
    }
}
