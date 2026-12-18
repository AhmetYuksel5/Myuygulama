@file:OptIn(ExperimentalFoundationApi::class)

package com.ahmety.uygulama.feature.vocab

import androidx.compose.foundation.ExperimentalFoundationApi
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ahmety.uygulama.core.designsystem.MerkezEmptyState
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezGlyphs
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezSearchField
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SectionHeader
import com.ahmety.uygulama.core.designsystem.StatusPill
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.model.VocabStatus
import com.ahmety.uygulama.core.model.VocabWord
import java.text.Collator

/**
 * Kapsamdaki bütün kelimeler, harf başlıklarıyla.
 *
 * Kart destesi tek tek çalışmak için; bu liste ne olduğunu bir bakışta
 * görmek ve aramak için. Satırlar kart değil düz satır: yüz kelimelik bir
 * listede her satırın kendi kutusu ekranı gürültüye boğuyordu.
 */
@Composable
internal fun WordList(
    state: VocabUiState,
    onSelect: (VocabWord) -> Unit,
    onMenu: (VocabWord) -> Unit,
    onResetFilter: () -> Unit,
    onShowBothPens: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Türkçe sıralama: 'ç', 'ş', 'ı' alfabenin sonuna düşmesin.
    val collator = remember { Collator.getInstance(MerkezFormat.TR) }
    val sections = remember(state.list, query) {
        val needle = query.trim().lowercase(MerkezFormat.TR)
        state.list
            .filter { item ->
                needle.isEmpty() ||
                    item.word.word.lowercase(MerkezFormat.TR).contains(needle) ||
                    item.word.meaning.lowercase(MerkezFormat.TR).contains(needle)
            }
            .sortedWith { a, b -> collator.compare(a.word.word, b.word.word) }
            .groupBy { initialOf(it.word.word) }
    }

    Column(Modifier.fillMaxSize()) {
        if (state.list.isNotEmpty()) {
            MerkezSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Kelime ara",
                modifier = Modifier.padding(
                    horizontal = MerkezSpacing.gutter,
                    vertical = MerkezSpacing.xs,
                ),
            )
        }
        when {
            state.list.isEmpty() -> EmptyList(state, onResetFilter, onShowBothPens)
            sections.isEmpty() -> MerkezEmptyState(
                title = "Sonuç yok",
                description = "“${query.trim()}” ile eşleşen kelime bulunamadı.",
                glyph = { MerkezGlyphs.NoResults() },
                actionLabel = "Aramayı temizle",
                onAction = { query = "" },
                modifier = Modifier.padding(horizontal = MerkezSpacing.gutter),
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = MerkezSpacing.xl),
            ) {
                sections.forEach { (letter, rows) ->
                    // Harf başlığı yapışık: uzun listede hangi harfte
                    // olduğun kaydırırken de görünüyor.
                    stickyHeader(key = "harf_$letter") {
                        SectionHeader(
                            text = letter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(start = MerkezSpacing.xxs),
                        )
                    }
                    // Kelime benzersiz: depo aynı kelimenin ikinci kaydını eliyor.
                    items(rows, key = { it.word.word }) { item ->
                        Column {
                            WordRow(
                                item = item,
                                onClick = { onSelect(item.word) },
                                onMenu = { onMenu(item.word) },
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = MerkezSpacing.gutter),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Harf başlığı; harfle başlamayanlar (sayı, tırnak) tek bir '#' altında. */
private fun initialOf(word: String): String {
    val first = word.trim().firstOrNull() ?: return "#"
    return if (first.isLetter()) first.toString().uppercase(MerkezFormat.TR) else "#"
}

@Composable
private fun WordRow(
    item: VocabListItem,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val word = item.word
    val pen = penLabel(word.isPassage)
    val meta = listOf(pen, word.sourceName.ifBlank { word.source.kindLabel() }).joinToString(" · ")
    MerkezListRow(
        headline = word.word,
        supporting = word.meaning.ifBlank { word.definition }.takeIf { it.isNotBlank() },
        meta = meta,
        // Soldaki çubuk kalem rengi; ekran okuyucu için türü söylüyor.
        accent = penColor(word.isPassage),
        headlineMaxLines = if (word.isPassage) 2 else 1,
        headlineStyle = MaterialTheme.typography.titleMedium,
        // Kartla aynı sözleşme: dokun bak, uzun bas menü.
        onClick = onClick,
        onLongClick = onMenu,
        // Tür ekran okuyucuya meta satırındaki yazıyla söyleniyor. Satıra
        // contentDescription koymak birleşik düğümde bütün metnin yerine
        // geçiyordu: TalkBack satırı yalnız "Kelime" diye okuyordu.
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
            ) {
                statusPill(item.status)?.let { (text, tone) -> StatusPill(text, tone) }
                MerkezIconButton(onClick = onMenu, tip = "Kelime seçenekleri") {
                    Icon(
                        MerkezIcons.MoreVert,
                        contentDescription = "Kelime seçenekleri",
                        modifier = Modifier.size(MerkezSizes.iconSmall),
                    )
                }
            }
        },
    )
}

/** Durum hapı: renk tek başına yetmez, simge ve kelime de var. */
private fun statusPill(status: VocabStatus?): Pair<String, StatusTone>? = when (status) {
    VocabStatus.KNOWN -> "Öğrendim" to StatusTone.Ok
    VocabStatus.LEARNING -> "Çalıştım" to StatusTone.Neutral
    VocabStatus.IGNORED -> "Önemsiz" to StatusTone.Neutral
    else -> null
}

@Composable
private fun EmptyList(
    state: VocabUiState,
    onResetFilter: () -> Unit,
    onShowBothPens: () -> Unit,
) {
    val modifier = Modifier.padding(horizontal = MerkezSpacing.gutter)
    val other = hiddenByPen(state)
    when {
        other != null -> MerkezEmptyState(
            title = "Bu türde kelime yok",
            description = "$other kelime öbür türde.",
            glyph = { MerkezGlyphs.NoResults() },
            actionLabel = "Süzgeci kaldır",
            onAction = onShowBothPens,
            modifier = modifier,
        )
        !state.filter.isDefault -> MerkezEmptyState(
            title = "Bu süzgeçte kelime yok",
            description = "Süzgeci kaldırınca bütün kelimeler görünür.",
            glyph = { MerkezGlyphs.NoResults() },
            actionLabel = "Süzgeci kaldır",
            onAction = onResetFilter,
            modifier = modifier,
        )
        else -> MerkezEmptyState(
            title = "Bu bölmede kelime yok",
            description = "Başka bir bölme seç ya da yeni kelime işaretle.",
            glyph = { MerkezGlyphs.NoResults() },
            modifier = modifier,
        )
    }
}
