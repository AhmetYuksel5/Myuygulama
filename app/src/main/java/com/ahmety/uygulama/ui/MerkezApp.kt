package com.ahmety.uygulama.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.longPressHint
import com.ahmety.uygulama.feature.ebook.BookReaderRoute
import com.ahmety.uygulama.feature.ebook.BookShelfRoute
import com.ahmety.uygulama.feature.ebook.PdfReaderRoute
import com.ahmety.uygulama.feature.habits.HabitsRoute
import com.ahmety.uygulama.feature.library.PocketRoute
import com.ahmety.uygulama.feature.reader.ArticleRoute
import com.ahmety.uygulama.feature.reader.SaveArticleDialog
import com.ahmety.uygulama.feature.subtitles.SubtitleRoute
import com.ahmety.uygulama.feature.vocab.VocabRoute
import com.ahmety.uygulama.takvim.TakvimBildirimi
import com.ahmety.uygulama.ui.ai.AiSettingsScreen
import com.ahmety.uygulama.ui.gestures.GestureSettingsScreen
import com.ahmety.uygulama.ui.gestures.QuickCursorScreen
import com.ahmety.uygulama.ui.gestures.NotificationFilterScreen
import com.ahmety.uygulama.ui.permissions.PermissionsScreen
import com.ahmety.uygulama.ui.sync.SyncScreen
import com.ahmety.uygulama.ui.update.UpdateDialog
import com.ahmety.uygulama.ui.update.UpdateViewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.navArgument
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

/**
 * Alt çubuktaki sekmeler.
 *
 * Uygulama okuma ve kelime çalışma etrafında toplandı; görevler, notlar,
 * Pocket ve kendi ana ekranı çıkarıldı. Kayıtları veritabanında duruyor,
 * yalnızca ekranları ve kodları derlemeye girmiyor.
 */
private enum class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    BOOKS("books", "Kitaplık", MerkezIcons.Book),
    VOCAB("vocab", "Kelimeler", MerkezIcons.Translate),
    POCKET("pocket", "Pocket", MerkezIcons.Pocket),
    MORE("more", "Daha", MerkezIcons.MoreHoriz),
}

/**
 * Alt sayfaların hangi sekmeye ait olduğu.
 *
 * Gezinme grafiğinde hepsi düz duruyor (iç içe grafik kurmak, geri tuşunun
 * davranışını da değiştirirdi); ait oldukları sekme burada yazılı.
 */
private fun ownerTabOf(route: String?): TopLevelDestination? {
    val value = route ?: return null
    // Sekmelerin kendisi zaten eşleşiyor; burada yalnız alt sayfalar var.
    if (TopLevelDestination.entries.any { it.route == value }) return null
    return when {
        value.startsWith("$ARTICLE_ROUTE/") -> TopLevelDestination.POCKET
        value.startsWith("$BOOK_ROUTE/") ||
            value.startsWith("$PDF_ROUTE/") ||
            value == SUBTITLE_ROUTE -> TopLevelDestination.BOOKS
        else -> TopLevelDestination.MORE
    }
}

@Composable
fun MerkezApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val badgeViewModel: DeckBadgeViewModel = hiltViewModel()
    val dueToday by badgeViewModel.dueToday.collectAsStateWithLifecycle()

    var showUpdate by remember { mutableStateOf(false) }
    var showSaveArticle by remember { mutableStateOf(false) }

    // Açılışta yeni sürüm varsa pencere kendiliğinden açılıyor (My Asistan'daki gibi).
    val updateViewModel: UpdateViewModel = hiltViewModel()
    val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()
    val updateLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(updateLifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) updateViewModel.checkOnLaunch()
        }
        updateLifecycle.lifecycle.addObserver(observer)
        onDispose { updateLifecycle.lifecycle.removeObserver(observer) }
    }

    if (showUpdate) {
        UpdateDialog(onDismiss = { showUpdate = false }, viewModel = updateViewModel)
    } else if (updateState.promptOnLaunch) {
        UpdateDialog(
            onDismiss = { updateViewModel.dismissLaunchPrompt() },
            viewModel = updateViewModel,
            fromLaunch = true,
        )
    }

    if (showSaveArticle) {
        SaveArticleDialog(
            onDismiss = { showSaveArticle = false },
            onSaved = { id ->
                showSaveArticle = false
                navController.navigate("$ARTICLE_ROUTE/$id")
            },
        )
    }

    // Okuma ekranında alt sekme çubuğu metni sıkıştırıyor ve sağ alt köşedeki
    // "ileri" dokunma bölgesini kapatıyor; o rotada gizliyoruz.
    val immersive = currentDestination?.route?.startsWith("$BOOK_ROUTE/") == true ||
        currentDestination?.route?.startsWith("$PDF_ROUTE/") == true

    Scaffold(
        // Okuma ekranında alt inset'i Scaffold'a bırakmıyoruz: bıraksaydık
        // sayfanın krem/siyah zemini gezinme çubuğunun hizasına kadar
        // uzanmaz, orada uygulama zemini renginde bir bant kalırdı.
        // Okuyucu kendi alt boşluğunu kendisi veriyor.
        contentWindowInsets = if (immersive) {
            WindowInsets.statusBars
        } else {
            ScaffoldDefaults.contentWindowInsets
        },
        bottomBar = {
            if (immersive) return@Scaffold
            NavigationBar {
                TopLevelDestination.entries.forEach { destination ->
                    // Alt sayfalar (senkron, izinler, alışkanlıklar…) üst
                    // sekmelerin kardeşi olarak açılıyor; yalnız rotaya
                    // bakarsak o ekranlarda dört sekme de sönük kalıyor ve
                    // çubuk ölü bir şeride dönüyordu.
                    val current = currentDestination?.route
                    val selected = currentDestination?.hierarchy?.any {
                        it.route == destination.route
                    } == true || ownerTabOf(current) == destination

                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(destination.route) {
                                // restoreState kullanmıyoruz: kaydedilen yığın alt
                                // sayfayı da içerdiği için sekmeye basınca o alt
                                // sayfaya dönüyor, sekmenin kendisi açılmıyordu.
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = false
                                }
                                launchSingleTop = true
                            }
                        },
                        icon = {
                            // Vadesi gelen kelime sayısı: uygulamanın seni
                            // çağırdığı tek yer. Sayı kodda zaten vardı ama
                            // hiçbir ekranda görünmüyordu.
                            if (destination == TopLevelDestination.VOCAB && dueToday > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge {
                                            Text(if (dueToday > 99) "99+" else "$dueToday")
                                        }
                                    },
                                ) {
                                    Icon(destination.icon, contentDescription = destination.label)
                                }
                            } else {
                                Icon(destination.icon, contentDescription = destination.label)
                            }
                        },
                        label = { Text(destination.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.BOOKS.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(HABITS_ROUTE) {
                HabitsRoute(onBack = { navController.popBackStack() })
            }
            composable(TopLevelDestination.MORE.route) {
                MoreScreen(
                    onCheckUpdate = { showUpdate = true },
                    onOpenHabits = { navController.navigate(HABITS_ROUTE) },
                    onOpenPermissions = { navController.navigate(PERMISSIONS_ROUTE) },
                    onOpenSync = { navController.navigate(SYNC_ROUTE) },
                    onOpenAi = { navController.navigate(AI_ROUTE) },
                    onOpenGestures = { navController.navigate(GESTURES_ROUTE) },
                    onOpenCursor = { navController.navigate(CURSOR_ROUTE) },
                    onOpenNotificationFilter = { navController.navigate(NOTIFICATION_FILTER_ROUTE) },
                    onOpenCalls = { navController.navigate(CALLS_ROUTE) },
                    onOpenSubtitles = { navController.navigate(SUBTITLE_ROUTE) },
                )
            }
            composable(TopLevelDestination.VOCAB.route) {
                VocabRoute()
            }
            composable(TopLevelDestination.POCKET.route) {
                PocketRoute(
                    onOpenArticle = { navController.navigate("$ARTICLE_ROUTE/$it") },
                    onAddArticle = { showSaveArticle = true },
                )
            }
            composable(
                route = "$ARTICLE_ROUTE/{articleId}",
                arguments = listOf(navArgument("articleId") { type = NavType.LongType }),
            ) { backStackEntry ->
                ArticleRoute(entryId = backStackEntry.arguments?.getLong("articleId") ?: 0L)
            }
            composable(TopLevelDestination.BOOKS.route) {
                BookShelfRoute(
                    onOpenBook = { id, pdf ->
                        val route = if (pdf) PDF_ROUTE else BOOK_ROUTE
                        navController.navigate("$route/$id")
                    },
                )
            }
            composable(
                route = "$BOOK_ROUTE/{bookId}",
                arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
            ) { backStackEntry ->
                BookReaderRoute(bookId = backStackEntry.arguments?.getLong("bookId") ?: 0L)
            }
            composable(
                route = "$PDF_ROUTE/{bookId}",
                arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
            ) { backStackEntry ->
                // Geri düğmesi yok: okurken üstte çubuk istemiyoruz, çıkış
                // sistemin geri hareketiyle.
                PdfReaderRoute(bookId = backStackEntry.arguments?.getLong("bookId") ?: 0L)
            }
            composable(PERMISSIONS_ROUTE) {
                PermissionsScreen(onContinue = { navController.popBackStack() })
            }
            composable(SYNC_ROUTE) {
                SyncScreen(onBack = { navController.popBackStack() })
            }
            composable(AI_ROUTE) {
                AiSettingsScreen(onBack = { navController.popBackStack() })
            }
            composable(GESTURES_ROUTE) {
                GestureSettingsScreen(onBack = { navController.popBackStack() })
            }
            composable(CURSOR_ROUTE) {
                QuickCursorScreen(onBack = { navController.popBackStack() })
            }
            composable(CALLS_ROUTE) {
                com.ahmety.uygulama.ui.gestures.CallsScreen(onBack = { navController.popBackStack() })
            }
            composable(NOTIFICATION_FILTER_ROUTE) {
                NotificationFilterScreen(onBack = { navController.popBackStack() })
            }
            composable(SUBTITLE_ROUTE) {
                SubtitleRoute(onBack = { navController.popBackStack() })
            }
        }
    }
}

private const val HABITS_ROUTE = "aliskanliklar"
private const val BOOK_ROUTE = "book"
private const val PDF_ROUTE = "pdf"
private const val ARTICLE_ROUTE = "article"
private const val AI_ROUTE = "ai"
private const val SUBTITLE_ROUTE = "altyazi"
private const val PERMISSIONS_ROUTE = "permissions"
private const val SYNC_ROUTE = "sync"
private const val GESTURES_ROUTE = "gestures"
private const val CURSOR_ROUTE = "cursor"
private const val NOTIFICATION_FILTER_ROUTE = "bildirim_suzgeci"
private const val CALLS_ROUTE = "aramalar"

/**
 * Liste satırının simgesi: tonlu bir dairenin içinde.
 *
 * Yazının yanında duran çıplak gri simge, "tasarlanmamış" görüntüsünün
 * en tipik işareti. Daire simgeyi bir nesne yapıyor.
 */
@Composable
private fun MoreIcon(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Bölüm başlığı: seyreltilmiş büyük harf. Sayfayı bölümlere ayırıyor. */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        letterSpacing = 1.5.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
    )
}

@Composable
private fun MoreScreen(
    onCheckUpdate: () -> Unit,
    onOpenHabits: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenGestures: () -> Unit,
    onOpenCursor: () -> Unit,
    onOpenNotificationFilter: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenSubtitles: () -> Unit,
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Başlık satırının sağında güncelleme: bir liste satırı olarak
        // durduğunda öbür ayarların arasında kayboluyordu, oysa en sık
        // dokunulan şey o.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Daha",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onCheckUpdate) {
                Icon(MerkezIcons.Download, contentDescription = "Güncellemeyi kontrol et")
            }
        }

        // Takvim bildirimi: açık kalınca bildirim çubuğunda duruyor.
        var takvimAcik by remember { mutableStateOf(TakvimBildirimi.acikMi(context)) }
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Calendar) },
            headlineContent = { Text("Takvim bildirimi") },
            trailingContent = {
                Switch(
                    checked = takvimAcik,
                    onCheckedChange = { acik ->
                        takvimAcik = acik
                        TakvimBildirimi.ayarla(context, acik)
                    },
                )
            },
            modifier = Modifier.longPressHint(
                title = "Takvim bildirimi",
                hint = "Bildirim çubuğunda duran ay takvimi.",
                onClick = {
                    takvimAcik = !takvimAcik
                    TakvimBildirimi.ayarla(context, takvimAcik)
                },
            ),
        )
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Flame) },
            headlineContent = { Text("Alışkanlıklar") },
            modifier = Modifier.clickable(onClick = onOpenHabits),
        )
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Subtitle) },
            headlineContent = { Text("Altyazı arama") },
            modifier = Modifier.clickable(onClick = onOpenSubtitles),
        )

        // Araçlar: ekranın üstüne binen, uygulamadan bağımsız çalışan şeyler.
        SectionLabel("ARAÇLAR")
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.EdgeSwipe) },
            headlineContent = { Text("Kenar hareketleri") },
            modifier = Modifier.longPressHint(
                title = "Kenar hareketleri",
                hint = "Son uygulamalar, bildirim paneli ve kısayollar için kenar şeridi.",
                onClick = onOpenGestures,
            ),
        )
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Cursor) },
            headlineContent = { Text("Tek elle imleç") },
            modifier = Modifier.longPressHint(
                title = "Tek elle imleç",
                hint = "Ulaşılamayan köşelere basmak için sanal trackpad imleci.",
                onClick = onOpenCursor,
            ),
        )
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Calendar) },
            headlineContent = { Text("Aramalar") },
            modifier = Modifier.longPressHint(
                title = "Aramalar",
                hint = "Görüşme sonu WhatsApp / SMS kartı, gelen aramada alttaki düğmeler, Numaralar kısayolu.",
                onClick = onOpenCalls,
            ),
        )
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Shield) },
            headlineContent = { Text("Bildirim süzgeci") },
            modifier = Modifier.longPressHint(
                title = "Bildirim süzgeci",
                hint = "Kapatılamayan sistem bildirimlerini geldiği anda gizler.",
                onClick = onOpenNotificationFilter,
            ),
        )

        SectionLabel("AYARLAR")
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Shield) },
            headlineContent = { Text("İzinler") },
            modifier = Modifier.clickable(onClick = onOpenPermissions),
        )
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Sync) },
            headlineContent = { Text("Senkronizasyon") },
            modifier = Modifier.clickable(onClick = onOpenSync),
        )
        ListItem(
            leadingContent = { MoreIcon(MerkezIcons.Sparkle) },
            headlineContent = { Text("Yapay zekâ") },
            modifier = Modifier.clickable(onClick = onOpenAi),
        )
    }
}
