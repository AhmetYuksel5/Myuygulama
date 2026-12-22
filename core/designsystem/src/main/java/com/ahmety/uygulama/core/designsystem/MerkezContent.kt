@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * İçerik listesinin satırı (kitap, makale, alıntı, kelime).
 *
 * Ayar satırından ayrı: başlık titleMedium, çünkü burada başlık içeriğin
 * kendisi ve göz onu taramalı. [accent] satırın başına tam boy ince bir
 * renk çubuğu koyar (kayda atanmış renk); çubuk yüksekliği satıra uysun
 * diye yalnız o durumda içsel yükseklik ölçülür.
 */
@Composable
fun MerkezListRow(
    headline: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    overline: String? = null,
    meta: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    accent: Color? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    headlineMaxLines: Int = 2,
    headlineStyle: TextStyle? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.sm),
) {
    val clickable = onClick != null || onLongClick != null
    val twoLine = supporting != null || meta != null || overline != null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .let { if (accent != null) it.height(IntrinsicSize.Min) else it }
            .heightIn(min = if (twoLine) MerkezSizes.rowTwoLine else MerkezSizes.rowOneLine)
            .let {
                if (clickable) {
                    it.combinedClickable(
                        role = Role.Button,
                        onClick = onClick ?: {},
                        onLongClick = onLongClick,
                    )
                } else {
                    it
                }
            },
    ) {
        if (accent != null) {
            Box(
                Modifier
                    .width(MerkezSpacing.xxs)
                    .fillMaxHeight()
                    .background(accent),
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                if (overline != null) {
                    Text(
                        overline,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    headline,
                    style = headlineStyle ?: MaterialTheme.typography.titleMedium,
                    maxLines = headlineMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (supporting != null) {
                    Text(
                        supporting,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (meta != null) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            trailing?.invoke()
        }
    }
}

/**
 * İçerik kartı.
 *
 * Önce kırpılıyor, sonra tıklanıyor: dalga köşelerden taşmasın. Basınca
 * küçülme yok; uygulamada tek basış dili dalga.
 *
 * @param contentPadding kartın iç boşluğu; kenara dayalı içerik (kapak
 *  resmi, satır listesi) için PaddingValues(0) verilir.
 */
@Composable
fun MerkezCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(MerkezSpacing.md),
    content: @Composable ColumnScope.() -> Unit,
) {
    val border = groupBorder()
    CompositionLocalProvider(LocalContentColor provides contentColorFor(color).takeOrElse(MaterialTheme.colorScheme.onSurface)) {
        Column(
            modifier = modifier
                .clip(MaterialTheme.shapes.medium)
                .background(color)
                // Ayar gruplarıyla aynı çerçeve: yan yana iki kartın biri çizgili biri çizgisizdi.
                .then(if (border != null) Modifier.border(border, MaterialTheme.shapes.medium) else Modifier)
                .let {
                    if (onClick != null || onLongClick != null) {
                        it.combinedClickable(role = Role.Button, onClick = onClick ?: {}, onLongClick = onLongClick)
                    } else {
                        it
                    }
                }
                .padding(contentPadding),
            content = content,
        )
    }
}

/** contentColorFor, şemada eşi olmayan bir zeminde Unspecified döndürüyor. */
private fun Color.takeOrElse(fallback: Color): Color = if (this == Color.Unspecified) fallback else this

/**
 * Arama alanı: hap biçimli, solda büyüteç, yazı varken sağda temizle.
 * Klavyedeki ara tuşu yalnız klavyeyi kapatır; süzme zaten yazarken oluyor.
 */
@Composable
fun MerkezSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(placeholder, maxLines = 1) },
        leadingIcon = { Icon(MerkezIcons.Search, contentDescription = null, modifier = Modifier.size(MerkezSizes.iconSmall)) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                MerkezIconButton(onClick = { onQueryChange("") }, tip = "Temizle") {
                    Icon(MerkezIcons.Close, contentDescription = "Temizle", modifier = Modifier.size(MerkezSizes.iconSmall))
                }
            }
        } else {
            null
        },
        shape = MaterialTheme.shapes.extraLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

/**
 * Uygulamanın yazı alanı.
 *
 * [label] her zaman gerçek bir ad olmalı; adres ya da örnek değer etiket
 * olunca alan doldurulduktan sonra neyin alanı olduğu anlaşılmıyordu.
 * [secret] gizli alanlarda göster/gizle düğmesi ekler. [onImeAction]
 * verilmezse klavyenin Next/Done davranışı varsayılan kalır (odak sonraki
 * alana geçer).
 */
@Composable
fun MerkezTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supporting: String? = null,
    isError: Boolean = false,
    secret: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onImeAction: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    pasteButton: Boolean = false,
    enabled: Boolean = true,
) {
    var revealed by rememberSaveable { mutableStateOf(false) }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val options = if (secret && keyboardOptions.keyboardType == KeyboardType.Unspecified) {
        keyboardOptions.copy(keyboardType = KeyboardType.Password)
    } else {
        keyboardOptions
    }
    val hasTrailing = secret || pasteButton || trailing != null
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        supportingText = supporting?.let { { Text(it) } },
        isError = isError,
        singleLine = singleLine,
        minLines = minLines,
        shape = MaterialTheme.shapes.small,
        visualTransformation = if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = options,
        keyboardActions = if (onImeAction != null) {
            KeyboardActions(
                onDone = { onImeAction() },
                onGo = { onImeAction() },
                onNext = { onImeAction() },
                onSearch = { onImeAction() },
                onSend = { onImeAction() },
            )
        } else {
            KeyboardActions.Default
        },
        trailingIcon = if (hasTrailing) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (pasteButton) {
                        MerkezIconButton(onClick = { clipboard.getText()?.text?.let { onValueChange(it.trim()) } }, tip = "Yapıştır") {
                            Icon(MerkezIcons.Paste, contentDescription = "Yapıştır", modifier = Modifier.size(MerkezSizes.iconSmall))
                        }
                    }
                    if (secret) {
                        MerkezIconButton(onClick = { revealed = !revealed }, tip = if (revealed) "Gizle" else "Göster") {
                            Icon(
                                if (revealed) MerkezIcons.EyeOff else MerkezIcons.Eye,
                                contentDescription = if (revealed) "Gizle" else "Göster",
                                modifier = Modifier.size(MerkezSizes.iconSmall),
                            )
                        }
                    }
                    trailing?.invoke()
                }
            }
        } else {
            null
        },
    )
}

/**
 * Süzgeç çipleri. Varsayılan olarak sarar: yatay kayan çip sırasında
 * ekran dışındaki seçenek görünmüyordu. [wrap] = false yalnız tek satırın
 * şart olduğu yerler için; o zaman sağ kenar solarak devamı ima eder.
 */
@Composable
fun <T> MerkezFilterChips(
    options: List<T>,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    count: ((T) -> Int?)? = null,
    wrap: Boolean = true,
) {
    val chip: @Composable (T) -> Unit = { option ->
        val isSelected = option in selected
        FilterChip(
            selected = isSelected,
            onClick = { onToggle(option) },
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label(option), maxLines = 1)
                    val n = count?.invoke(option)
                    if (n != null) {
                        Text(
                            " $n",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            leadingIcon = if (isSelected) {
                { Icon(MerkezIcons.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
            } else {
                null
            },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        )
    }
    if (wrap) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        ) {
            options.forEach { chip(it) }
        }
    } else {
        val fade = MerkezSpacing.xl
        // Seçili çip sağda kalınca adı solan kenarın altında kesiliyordu.
        val listState = rememberLazyListState()
        val chosen = options.indexOfFirst { it in selected }
        LaunchedEffect(chosen) {
            if (chosen < 0) return@LaunchedEffect
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == chosen }
            val fits = item != null && item.offset >= 0 && item.offset + item.size <= info.viewportEndOffset - info.afterContentPadding
            if (!fits) listState.animateScrollToItem(chosen)
        }
        LazyRow(
            state = listState,
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val w = fade.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startX = size.width - w,
                            endX = size.width,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            contentPadding = PaddingValues(end = fade),
        ) {
            items(options) { chip(it) }
        }
    }
}

enum class WordChipKind { Synonym, Antonym, Related }

/** Eş/zıt/ilgili sözcük. Renk tek işaret değil; anlamı grubun etiketi taşır. */
@Composable
fun WordChip(text: String, kind: WordChipKind, modifier: Modifier = Modifier) {
    val m = MaterialTheme.merkezColors
    val (bg, fg) = when (kind) {
        WordChipKind.Synonym -> m.penWord.copy(alpha = 0.12f) to m.penWord
        WordChipKind.Antonym -> m.penPhrase.copy(alpha = 0.12f) to m.penPhrase
        WordChipKind.Related -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(bg)
            .padding(horizontal = MerkezSpacing.sm, vertical = MerkezSpacing.xxs),
    )
}

@Composable
fun WordChipGroup(label: String, words: List<String>, kind: WordChipKind, modifier: Modifier = Modifier) {
    if (words.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        ) {
            words.forEach { WordChip(it, kind) }
        }
    }
}

/** Küçük durum hapı: simge + kelime + renk, üçü birlikte (renk tek başına yetmez). */
@Composable
fun StatusPill(text: String, tone: StatusTone, modifier: Modifier = Modifier) {
    val (bg, fg) = tone.containerColors()
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = MerkezSpacing.xs, vertical = MerkezSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xxs),
    ) {
        Icon(tone.icon(), contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}
