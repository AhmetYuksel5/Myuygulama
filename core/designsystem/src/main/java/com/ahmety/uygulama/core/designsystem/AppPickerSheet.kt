package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow

/**
 * Seçicideki bir uygulama. [id] paket adı; "tüm uygulamalar" satırında boş.
 * İkon önceden 40'lık bit eşleme olarak çözülmüş gelir ki liste kayarken
 * Drawable çizilmesin.
 */
@Immutable
data class PickerApp(val id: String, val label: String, val icon: ImageBitmap?)

/**
 * Uygulamanın tek uygulama seçicisi.
 *
 * Eskiden dört ayrı kopya vardı (kenar hareketi, kısayol, gizlenen
 * uygulamalar, bildirim süzgeci); her biri başka sıralıyor, kimi ikon
 * gösteriyor, kimi aramıyordu.
 *
 * - [onPick] verilirse tek seçim: dokununca seçer ve kapanır.
 * - [onConfirm] verilirse çoklu seçim: seçililer en üstte, sıra açılışta
 *   bir kez kurulur ve açıkken değişmez (işaretlenen satır parmağın
 *   altından kaçmasın).
 *
 * Liste app tarafında `loadPickerApps(context)` ile yüklenir; yüklenene
 * kadar [apps] null.
 */
@Composable
fun AppPickerSheet(
    title: String,
    apps: List<PickerApp>?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onPick: ((PickerApp) -> Unit)? = null,
    selected: Set<String> = emptySet(),
    onConfirm: ((Set<String>) -> Unit)? = null,
    allAppsLabel: String? = null,
) {
    val multi = onConfirm != null
    var query by rememberSaveable { mutableStateOf("") }
    // Telefon yan çevrilince işaretler gitmesin.
    var checked by rememberSaveable(stateSaver = CheckedSaver) { mutableStateOf(selected) }
    MerkezSheet(onDismiss = onDismiss, modifier = modifier, title = title, edgeToEdge = true, scrollable = false) {
        val close = rememberCloseSheet()
        if (apps == null) {
            LoadingState(text = "Uygulamalar yükleniyor…")
        } else {
            val ordered = remember(apps) {
                val all = buildList {
                    if (allAppsLabel != null) add(PickerApp(id = "", label = allAppsLabel, icon = null))
                    addAll(apps)
                }
                if (multi) all.sortedByDescending { it.id in selected } else all
            }
            MerkezSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Uygulama ara",
                modifier = Modifier.padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs),
            )
            val needle = MerkezFormat.fold(query.trim())
            val visible = if (needle.isEmpty()) {
                ordered
            } else {
                ordered.filter { MerkezFormat.fold(it.label).contains(needle) }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                items(visible, key = { it.id }) { app ->
                    val isChecked = app.id in checked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MerkezSizes.rowOneLine)
                            .let {
                                if (multi) {
                                    it.toggleable(value = isChecked, role = Role.Checkbox) { on ->
                                        checked = if (on) checked + app.id else checked - app.id
                                    }
                                } else {
                                    it.clickable(role = Role.Button) { close { onPick?.invoke(app) } }
                                }
                            }
                            .padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
                    ) {
                        AppIcon(app)
                        Text(
                            app.label,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (multi) Checkbox(checked = isChecked, onCheckedChange = null)
                    }
                }
                if (visible.isEmpty()) item { InlineEmpty("Bu adla bir uygulama yok") }
            }
            if (multi) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MerkezTextButton(onClick = { close {} }) { Text("Vazgeç") }
                    MerkezButton(onClick = { close { onConfirm?.invoke(checked) } }) { Text("Kaydet (${checked.size})") }
                }
            }
        }
    }
}

private val CheckedSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

@Composable
private fun AppIcon(app: PickerApp) {
    val icon = app.icon
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            modifier = Modifier
                .size(MerkezSizes.iconCircle)
                .clip(MaterialTheme.shapes.small),
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(MerkezSizes.iconCircle)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Icon(
                MerkezIcons.Apps,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(MerkezSizes.iconSmall),
            )
        }
    }
}
