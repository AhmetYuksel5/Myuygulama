package com.ahmety.uygulama.feature.habits

import androidx.activity.compose.BackHandler
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.ahmety.uygulama.core.designsystem.MerkezActionSheet
import com.ahmety.uygulama.core.designsystem.MerkezCard
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezEmptyState
import com.ahmety.uygulama.core.designsystem.MerkezGlyphs
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezProgressBar
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.SheetAction
import com.ahmety.uygulama.core.designsystem.SheetSection
import com.ahmety.uygulama.core.designsystem.rememberHostSnackbar
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.model.Habit
import kotlinx.coroutines.delay

/**
 * Alışkanlık: alt çubukta kendi sekmesi.
 *
 * Liste, detay ve arşiv aynı rotanın içinde açılıyor. Gezinme grafiğine
 * yeni rota koymadık: alışkanlıklar zaten Diğer'in altında bir alt sayfa
 * ve iki kat daha derinlik geri tuşunu karıştırıyordu. Her görünüm kendi
 * MerkezScreen'iyle geliyor, geri tuşu önce onu kapatıyor.
 *
 * Üstte tek özet kartı (bugün kaçta kaç ve ince bir çubuk). Puan, seviye,
 * rozet yok: ikinci bir sayaç, asıl sayaç olan seriyle yarışıyor.
 */
@Composable
fun HabitsRoute(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: HabitsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val archived by viewModel.archivedHabits.collectAsStateWithLifecycle()
    val snackbar = rememberMerkezSnackbar()

    var showAdd by rememberSaveable { mutableStateOf(false) }
    var showArchive by rememberSaveable { mutableStateOf(false) }
    // Kimlikle tutuluyor ki işaretleme yapılınca açık görünümdeki sayılar
    // da tazelensin; kopyası tutulsa eski hâli gösterirdi.
    var detailUuid by rememberSaveable { mutableStateOf<String?>(null) }
    var editUuid by rememberSaveable { mutableStateOf<String?>(null) }
    var menuUuid by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<Habit?>(null) }

    // Gün dönmüş olabilir: her dönüşte ve ekran açıkken gece yarısında bugünü
    // tazeliyoruz. Yoksa gece yarısından sonraki işaret düne yazılıyordu.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                viewModel.refreshToday()
                delay(millisToNextDay())
            }
        }
    }

    fun findItem(uuid: String?): HabitUiItem? =
        uuid?.let { id -> state.items.firstOrNull { it.habit.uuid == id } }

    // Arşive kaldırmak geri alınabilir: kart hemen listeden düşer, yanlışlıkla
    // basıldıysa snackbar'dan geri gelir (silmenin aksine onay sormuyoruz).
    val archive: (HabitUiItem) -> Unit = { item ->
        // Detaydan arşivlenince detay kimliği de bırakılıyor. Kalsaydı,
        // sonradan Arşiv'den geri alınınca ekran kendiliğinden o detaya
        // atlıyordu (detay görünümü arşivden önce geliyor).
        if (detailUuid == item.habit.uuid) detailUuid = null
        viewModel.setArchived(item.habit.uuid, true)
        snackbar.showUndo(
            message = "${item.habit.name} arşive kaldırıldı",
            onUndo = { viewModel.setArchived(item.habit.uuid, false) },
        )
    }

    // Şeritteki geçmiş bir gün: hemen değişir, 'Geri al' eski sayaca döndürür.
    val toggleDay: (HabitUiItem, DayCell) -> Unit = { item, cell ->
        viewModel.toggleDay(item, cell.date)
        val day = dayFullName(cell.date)
        val target = item.habit.targetPerDay.coerceAtLeast(1)
        val next = if (cell.count >= target) 0 else cell.count + 1
        snackbar.showUndo(
            message = when {
                next == 0 -> "$day işareti kaldırıldı"
                target > 1 -> "$day $next/$target"
                else -> "$day işaretlendi"
            },
            onUndo = { viewModel.restoreDayCount(item.habit.uuid, cell.date, cell.count) },
        )
    }

    // Bugünün rozeti: günde birkaç kezde, biten güne bir dokunuş daha bütün sayacı
    // sıfırlıyor; o dokunuş çoğu zaman kaza, geri alınabilsin.
    val advance: (HabitUiItem) -> Unit = { item ->
        viewModel.advance(item)
        if (item.isDoneToday && item.habit.targetPerDay > 1) {
            val today = state.today
            snackbar.showUndo(
                message = "Bugünün sayacı sıfırlandı",
                onUndo = { viewModel.restoreDayCount(item.habit.uuid, today, item.todayCount) },
            )
        }
    }

    val detailItem = findItem(detailUuid)
    when {
        detailItem != null -> {
            BackHandler { detailUuid = null }
            val history by remember(detailItem.habit.uuid) {
                viewModel.historyOf(detailItem.habit.uuid)
            }.collectAsStateWithLifecycle(initialValue = null)
            // Ortak bildirim alttaki işaretleme düğmesinin üstüne düşüp on saniye basılmaz
            // yapıyordu; burada düğmenin üstünde kendi yeri var.
            val detailHost = remember { SnackbarHostState() }
            val detailSnackbar = rememberHostSnackbar(detailHost)
            HabitDetailScreen(
                item = detailItem,
                snackbarHost = detailHost,
                checks = history,
                today = state.today,
                onToggleDay = { date, done, count ->
                    viewModel.setDay(detailItem, date, done)
                    if (!done && detailItem.habit.targetPerDay > 1) {
                        detailSnackbar.showUndo(
                            message = "${dayFullName(date)} işareti kaldırıldı",
                            onUndo = { viewModel.restoreDayCount(detailItem.habit.uuid, date, count) },
                        )
                    }
                },
                onSetCount = { date, count -> viewModel.restoreDayCount(detailItem.habit.uuid, date, count) },
                onAdvanceDay = { date -> viewModel.advanceDay(detailItem, date) },
                onDismiss = { detailUuid = null },
                onMore = { menuUuid = detailItem.habit.uuid },
                modifier = modifier,
            )
        }

        showArchive -> {
            BackHandler { showArchive = false }
            ArchiveScreen(
                habits = archived,
                onBack = { showArchive = false },
                onUnarchive = { habit ->
                    viewModel.setArchived(habit.uuid, false)
                    snackbar.show("${habit.name} listeye döndü")
                },
                onDelete = { deleteTarget = it },
                modifier = modifier,
            )
        }

        else -> HabitsListScreen(
            state = state,
            onBack = onBack,
            onAdd = { showAdd = true },
            onOpenArchive = { showArchive = true },
            onOpen = { detailUuid = it.habit.uuid },
            onAdvance = advance,
            onToggleDay = toggleDay,
            onMore = { menuUuid = it.habit.uuid },
            modifier = modifier,
        )
    }

    // ⋮ menüsü: düzenle, arşive kaldır, sil. Yıkıcı eylem içerdiği için
    // açılır menü değil alt pencere (kit en sona ve kırmızıya alıyor).
    findItem(menuUuid)?.let { item ->
        MerkezActionSheet(
            onDismiss = { menuUuid = null },
            title = item.habit.name,
            subtitle = scheduleLabel(item.habit.schedule),
            sections = listOf(
                SheetSection(
                    actions = listOf(
                        SheetAction("Düzenle", MerkezIcons.Edit, onClick = { editUuid = item.habit.uuid }),
                        SheetAction("Arşive kaldır", MerkezIcons.Archive, onClick = { archive(item) }),
                        SheetAction("Sil", MerkezIcons.Trash, destructive = true, onClick = {
                            deleteTarget = item.habit
                        }),
                    ),
                ),
            ),
        )
    }

    deleteTarget?.let { habit ->
        MerkezConfirmDialog(
            title = "${habit.name} silinsin mi?",
            text = "Alışkanlık bütün geçmişiyle birlikte silinir.",
            confirmLabel = "Sil",
            destructive = true,
            onConfirm = {
                viewModel.deleteHabit(habit.uuid)
                if (detailUuid == habit.uuid) detailUuid = null
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }

    if (showAdd) {
        AddHabitDialog(
            suggestedColor = remember { leastUsedAccent(state.items.map { it.habit }) },
            onDismiss = { showAdd = false },
            onConfirm = { name, schedule, target, color ->
                viewModel.createHabit(name, schedule, target, color)
                showAdd = false
            },
        )
    }

    findItem(editUuid)?.let { item ->
        AddHabitDialog(
            editing = item.habit,
            onDismiss = { editUuid = null },
            onConfirm = { name, schedule, target, color ->
                viewModel.updateHabit(item.habit, name, schedule, target, color)
                editUuid = null
            },
        )
    }
}

@Composable
private fun HabitsListScreen(
    state: HabitsUiState,
    onBack: (() -> Unit)?,
    onAdd: () -> Unit,
    onOpenArchive: () -> Unit,
    onOpen: (HabitUiItem) -> Unit,
    onAdvance: (HabitUiItem) -> Unit,
    onToggleDay: (HabitUiItem, DayCell) -> Unit,
    onMore: (HabitUiItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var overflow by remember { mutableStateOf(false) }
    val empty = state.loaded && state.items.isEmpty()

    val actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Box {
            MerkezIconButton(onClick = { overflow = true }, tip = "Diğer seçenekler") {
                Icon(MerkezIcons.MoreVert, contentDescription = "Diğer seçenekler")
            }
            DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                DropdownMenuItem(
                    text = { Text("Arşiv") },
                    leadingIcon = { Icon(MerkezIcons.Archive, contentDescription = null) },
                    onClick = {
                        overflow = false
                        onOpenArchive()
                    },
                )
            }
        }
    }

    val content: LazyListScope.() -> Unit = {
        if (empty) {
            // Boşken tek mesaj ve tek düğme; FAB da gizli, aynı eylem iki
            // yerde durmasın.
            item(key = "bos") {
                MerkezEmptyState(
                    title = "Henüz alışkanlık yok",
                    glyph = { MerkezGlyphs.Habit() },
                    actionLabel = "Alışkanlık ekle",
                    onAction = onAdd,
                )
            }
        } else {
            val due = state.dueToday
            // Alışkanlık var ama bugün hiçbiri planda değilse de kart duruyor:
            // eski ekran bunu 'Bugün için bir şey yok' diye söylüyordu, boş
            // bırakınca listenin neden sakin olduğu anlaşılmıyordu.
            if (state.loaded) {
                item(key = "ozet") { TodaySummary(done = state.doneCount, due = due.size) }
            }
            // Bugün yapılması gerekenler üstte, diğerleri altta.
            val ordered = due + state.items.filterNot { it.isDueToday }
            items(ordered, key = { it.habit.uuid }) { item ->
                HabitRow(
                    item = item,
                    onOpen = { onOpen(item) },
                    onAdvance = { onAdvance(item) },
                    onToggleDay = { cell -> onToggleDay(item, cell) },
                    onMore = { onMore(item) },
                    modifier = Modifier
                        .animateItem()
                        .padding(top = MerkezSpacing.sm),
                )
            }
        }
    }

    if (empty) {
        MerkezScreen(
            title = "Alışkanlık",
            onBack = onBack,
            modifier = modifier,
            actions = actions,
            content = content,
        )
    } else {
        MerkezScreen(
            title = "Alışkanlık",
            onBack = onBack,
            modifier = modifier,
            actions = actions,
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    icon = { Icon(MerkezIcons.Add, contentDescription = null) },
                    text = { Text("Alışkanlık ekle") },
                )
            },
            content = content,
        )
    }
}

/** 'Bugün 2/5' ve altında ince çubuk. Ad üst çubukta, burada yalnız günün durumu. */
@Composable
private fun TodaySummary(done: Int, due: Int) {
    MerkezCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs)) {
            Text(
                text = if (due == 0) "Bugün için bir şey yok" else "Bugün $done/$due",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            )
            if (due > 0) {
                MerkezProgressBar(progress = done.toFloat() / due, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * Arşive kaldırılan alışkanlıklar. Önceden 'Arşivle' vardı ama arşivi
 * gösteren bir yer yoktu; kaldırılan alışkanlık bir daha bulunamıyordu.
 */
@Composable
private fun ArchiveScreen(
    habits: List<Habit>,
    onBack: () -> Unit,
    onUnarchive: (Habit) -> Unit,
    onDelete: (Habit) -> Unit,
    modifier: Modifier = Modifier,
) {
    MerkezScreen(title = "Arşiv", onBack = onBack, modifier = modifier) {
        if (habits.isEmpty()) {
            item(key = "bos") {
                MerkezEmptyState(
                    title = "Arşiv boş",
                    glyph = { MerkezGlyphs.Inbox() },
                )
            }
        } else {
            items(habits, key = { it.uuid }) { habit ->
                ArchivedHabitRow(
                    habit = habit,
                    onUnarchive = { onUnarchive(habit) },
                    onDelete = { onDelete(habit) },
                    modifier = Modifier
                        .animateItem()
                        .padding(top = MerkezSpacing.sm),
                )
            }
        }
    }
}
