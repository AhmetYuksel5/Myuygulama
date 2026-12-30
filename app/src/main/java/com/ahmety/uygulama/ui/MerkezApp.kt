package com.ahmety.uygulama.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ahmety.uygulama.core.designsystem.LocalMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink.Route
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.launcher.DefaultHomePrompt
import com.ahmety.uygulama.core.designsystem.MerkezSnackbarHost
import com.ahmety.uygulama.core.designsystem.rememberHostSnackbar
import com.ahmety.uygulama.feature.ebook.BookReaderRoute
import com.ahmety.uygulama.feature.ebook.BookShelfRoute
import com.ahmety.uygulama.feature.ebook.PdfReaderRoute
import com.ahmety.uygulama.feature.habits.HabitsRoute
import com.ahmety.uygulama.feature.library.PocketRoute
import com.ahmety.uygulama.feature.reader.ArticleRoute
import com.ahmety.uygulama.feature.reader.SaveArticleDialog
import com.ahmety.uygulama.feature.subtitles.SubtitleRoute
import com.ahmety.uygulama.feature.vocab.VocabRoute
import com.ahmety.uygulama.ui.ai.AgentNotesScreen
import com.ahmety.uygulama.ui.ai.AgentSettingsScreen
import com.ahmety.uygulama.ui.ai.AiSettingsScreen
import com.ahmety.uygulama.ui.ai.ScreenAskSettingsScreen
import com.ahmety.uygulama.ui.appearance.AppearanceScreen
import com.ahmety.uygulama.ui.diagnostics.DiagnosticsScreen
import com.ahmety.uygulama.ui.gestures.AppSwitchScreen
import com.ahmety.uygulama.ui.gestures.CallsScreen
import com.ahmety.uygulama.ui.gestures.GestureSettingsScreen
import com.ahmety.uygulama.ui.gestures.NotificationFilterScreen
import com.ahmety.uygulama.ui.gestures.QuickCursorScreen
import com.ahmety.uygulama.ui.gestures.ShortcutsScreen
import com.ahmety.uygulama.ui.gestures.ClipboardScreen
import com.ahmety.uygulama.ui.gestures.VoiceTypingScreen
import com.ahmety.uygulama.ui.more.MoreScreen
import com.ahmety.uygulama.ui.more.readMoreAttention
import com.ahmety.uygulama.ui.permissions.PermissionsScreen
import com.ahmety.uygulama.ui.sync.SyncScreen
import com.ahmety.uygulama.ui.update.UpdateDialog
import com.ahmety.uygulama.ui.update.UpdateViewModel

/**
 * Alt çubuktaki sekmeler.
 *
 * Uygulama okuma ve kelime çalışma etrafında toplandı; görevler, notlar ve
 * kendi ana ekranı çıkarıldı (kayıtları veritabanında duruyor). Kaydedilen
 * makaleler ve önerilen okumalar 'Pocket' sekmesinde (kullanıcı bu adı
 * istedi). Alışkanlık her gün dokunulduğu için Ayarlar'ın içinden alt
 * çubuğa çıktı. Rota kimlikleri değişmedi.
 *
 * Her sekme kendi iç içe grafiği: [graph] sekmenin bütünü, [root] onun
 * başlangıç sayfası. Seçili sekme grafikten bulunduğu için alt sayfalarda
 * da doğru sekme yanıyor, ayrı bir "hangi sekmenin" tablosu gerekmiyor.
 */
private enum class TopLevelDestination(
    val graph: String,
    val root: String,
    val label: String,
    val icon: ImageVector,
) {
    BOOKS("g_books", Route.BOOKS, "Kitaplık", MerkezIcons.Book),
    VOCAB("g_vocab", Route.VOCAB, "Kelimeler", MerkezIcons.Translate),
    POCKET("g_pocket", Route.POCKET, "Pocket", MerkezIcons.Bookmark),
    HABITS("g_habits", Route.HABITS, "Alışkanlık", MerkezIcons.Flame),
    MORE("g_more", Route.MORE, "Araçlar", MerkezIcons.Settings),
}

private const val BOOK_ROUTE = "book"
private const val PDF_ROUTE = "pdf"
private const val ARTICLE_ROUTE = "article"

/** Ayarlar sekmesinin alt sayfaları; derin bağlantı bunlara önce sekmeyi açıp gidiyor. */
private val MORE_ROUTES = setOf(
    Route.PERMISSIONS, Route.SYNC, Route.AI_KEYS, Route.AGENT, Route.AGENT_NOTES,
    Route.SCREEN_ASK, Route.APPEARANCE,
    Route.GESTURES, Route.CURSOR, Route.SHORTCUTS, Route.SHORTCUTS_ADD, Route.APP_SWITCH, Route.RECENTS, Route.VOICE, Route.CLIPBOARD, Route.WA_CEVIRMEN,
    Route.CALLS, Route.FILTER, Route.TROUBLESHOOT, Route.LAUNCHER, Route.ADBLOCK, Route.CALL_FILTER, Route.NATURE,
)

/**
 * Sekmeye geçiş. saveState/restoreState: sekmeler arası gidip gelince
 * kaydırma konumu, süzgeçler ve açık alt sayfa yerinde kalıyor.
 */
private fun NavHostController.openTab(tab: TopLevelDestination) {
    navigate(tab.graph) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Başka sekmenin alt sayfasını açmak (örn. Kelimeler'den Anahtarlar).
 * Doğrudan navigate etseydik alt sayfa Kelimeler'in yığınına girerdi;
 * sekmeye dönünce saveState o yığını birlikte saklayıp geri getirdiği için
 * Kelimeler sekmesi Anahtarlar sayfasında takılı kalıyordu. Önce sahibi
 * olan sekme açılıyor, geri tuşu da o sekmenin köküne dönüyor.
 */
private fun NavHostController.openInTab(tab: TopLevelDestination, route: String) {
    openTab(tab)
    navigate(route) { launchSingleTop = true }
}

@Composable
fun MerkezApp(
    deepLinkRoute: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val context = LocalContext.current

    var showUpdate by remember { mutableStateOf(false) }
    var showSaveArticle by remember { mutableStateOf(false) }

    val updateViewModel: UpdateViewModel = hiltViewModel()
    val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()

    // Diğer sekmesindeki nokta rozeti: Diğer sayfasının durum kartıyla aynı
    // hesap. İzin ve hizmet sistem ayarlarında değiştiği için uygulamaya her
    // dönüşte ve sayfa değişince yeniden okunuyor.
    var attention by remember { mutableStateOf(readMoreAttention(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Açılışta yeni sürüm varsa pencere kendiliğinden açılıyor (My Asistan'daki gibi).
                updateViewModel.checkOnLaunch()
                attention = readMoreAttention(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(currentDestination?.route) { attention = readMoreAttention(context) }
    val moreDot = attention.needsAttention(updateAvailable = updateState.available != null)

    // Okurken alt çubuk metni sıkıştırıyor ve sağ alt köşedeki "ileri"
    // dokunma bölgesini kapatıyordu; okuyucu rotalarında gizli.
    val route = currentDestination?.route
    val immersive = route != null && (
        route.startsWith("$BOOK_ROUTE/") ||
            route.startsWith("$PDF_ROUTE/") ||
            route.startsWith("$ARTICLE_ROUTE/")
        )

    if (showUpdate) {
        UpdateDialog(
            onDismiss = {
                showUpdate = false
                // "Sonra" dendi: açılış penceresi aynı sürüm için hemen ardından çıkmasın.
                // Yeni sürüm görülmediyse (internet yoktu) açılıştaki haber susmuyor.
                if (updateState.available != null) updateViewModel.dismissLaunchPrompt()
            },
            viewModel = updateViewModel,
        )
    } else if (updateState.promptOnLaunch && !immersive) {
        // Okurken araya pencere girmesin; okuyucudan çıkılınca açılıyor.
        UpdateDialog(
            onDismiss = { updateViewModel.dismissLaunchPrompt() },
            viewModel = updateViewModel,
            fromLaunch = true,
        )
    } else if (!immersive && deepLinkRoute == null) {
        DefaultHomePrompt()
    }

    // Eski sayfa geçiş sürerken dokunuşu almaya devam ediyor; çift dokunuş aynı
    // kitabı iki kez açıp geri tuşunu yine kitaba götürüyordu.
    val openPage: (String) -> Unit = { target ->
        navController.navigate(target) { launchSingleTop = true }
    }

    if (showSaveArticle) {
        SaveArticleDialog(
            onDismiss = { showSaveArticle = false },
            onSaved = { id ->
                showSaveArticle = false
                openPage("$ARTICLE_ROUTE/$id")
            },
        )
    }

    // Overlay, bildirim, widget ve TextAction'dan gelen rota. Grafik
    // kurulmadan gidilemediği için ilk sayfa yığına girince çalışıyor.
    // Diğer'in alt sayfasına önce sekme açılıp gidiliyor: geri basınca
    // Diğer'e dönülsün, Kitaplık'a değil.
    val graphReady = backStackEntry != null
    LaunchedEffect(deepLinkRoute, graphReady) {
        val target = deepLinkRoute ?: return@LaunchedEffect
        if (!graphReady) return@LaunchedEffect
        runCatching {
            when (target) {
                Route.UPDATE -> {
                    navController.openTab(TopLevelDestination.MORE)
                    showUpdate = true
                }
                else -> {
                    val tab = TopLevelDestination.entries.firstOrNull { it.root == target }
                    when {
                        tab != null -> navController.openTab(tab)
                        target in MORE_ROUTES -> navController.openInTab(TopLevelDestination.MORE, target)
                        target == Route.SUBTITLES ||
                            target.startsWith("$BOOK_ROUTE/") ||
                            target.startsWith("$PDF_ROUTE/") -> navController.openInTab(TopLevelDestination.BOOKS, target)
                        target.startsWith("$ARTICLE_ROUTE/") -> navController.openInTab(TopLevelDestination.POCKET, target)
                        else -> navController.navigate(target) { launchSingleTop = true }
                    }
                }
            }
        }
        onDeepLinkConsumed()
    }

    // Uygulamanın tek SnackbarHost'u: alt çubuğun üstünde, her sayfa aynı
    // yerde konuşsun. Sayfalar rememberMerkezSnackbar() ile buna ulaşıyor.
    val snackbarHost = remember { SnackbarHostState() }
    val snackbar = rememberHostSnackbar(snackbarHost)

    CompositionLocalProvider(LocalMerkezSnackbar provides snackbar) {
        Scaffold(
            // Okuyucuda pencere boşluğunu dış Scaffold vermiyor: verseydi
            // sayfanın krem/siyah zemini durum ve gezinme çubuklarına kadar
            // uzanmaz, oralarda uygulama zemini renginde bant kalırdı.
            // Okuyucu durum çubuğu şeridini kendi temasında boyuyor.
            contentWindowInsets = if (immersive) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
            snackbarHost = { MerkezSnackbarHost(snackbarHost) },
            bottomBar = {
                if (immersive) return@Scaffold
                NavigationBar {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any { it.route == destination.graph } == true
                        TabItem(
                            selected = selected,
                            onClick = {
                                // Açık sekmeye yeniden basınca sekmenin köküne dön. Kök
                                // yığında yoksa (başka sekmeden doğrudan açılan bir alt
                                // sayfa, örn. Kelimeler'den Anahtarlar) sekmeyi baştan aç.
                                // Zaten kökteyse bir şey yapma: openTab aynı sekmeyi
                                // kaydedip yeniden kurar, sayfa boşuna baştan çizilir.
                                val atRoot = selected && currentDestination?.route == destination.root
                                if (!atRoot) {
                                    val popped = selected && navController.popBackStack(destination.root, inclusive = false)
                                    if (!popped) navController.openTab(destination)
                                }
                            },
                            icon = {
                                // Kelimeler'deki sayı baloncuğu kullanıcı isteğiyle kalktı.
                                when {
                                    destination == TopLevelDestination.MORE && moreDot -> BadgedBox(
                                        badge = {
                                            Badge(Modifier.semantics { contentDescription = "Dikkat isteyen bir şey var" })
                                        },
                                    ) { Icon(destination.icon, contentDescription = null) }
                                    else -> Icon(destination.icon, contentDescription = null)
                                }
                            },
                            label = destination.label,
                        )
                    }
                }
            },
        ) { innerPadding ->
            // Geri yalnız düğmenin durduğu sayfa açıkken işliyor: sayfa kaybolurken
            // gelen ikinci basış bir önceki sayfayı da atıyor, Araçlar yerine
            // Kitaplık'a (dipte ise boş ekrana) düşülüyordu.
            fun backFrom(entry: NavBackStackEntry): () -> Unit = {
                if (navController.currentBackStackEntry?.id == entry.id && navController.previousBackStackEntry != null) {
                    navController.popBackStack()
                }
            }
            NavHost(
                navController = navController,
                startDestination = TopLevelDestination.BOOKS.graph,
                modifier = Modifier
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                navigation(route = TopLevelDestination.BOOKS.graph, startDestination = Route.BOOKS) {
                    composable(Route.BOOKS) {
                        BookShelfRoute(
                            onOpenBook = { id, pdf ->
                                val prefix = if (pdf) PDF_ROUTE else BOOK_ROUTE
                                openPage("$prefix/$id")
                            },
                            onOpenSubtitles = { openPage(Route.SUBTITLES) },
                        )
                    }
                    composable(
                        route = "$BOOK_ROUTE/{bookId}",
                        arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
                    ) { entry ->
                        BookReaderRoute(bookId = entry.arguments?.getLong("bookId") ?: 0L, onBack = backFrom(entry))
                    }
                    composable(
                        route = "$PDF_ROUTE/{bookId}",
                        arguments = listOf(navArgument("bookId") { type = NavType.LongType }),
                    ) { entry ->
                        PdfReaderRoute(bookId = entry.arguments?.getLong("bookId") ?: 0L, onBack = backFrom(entry))
                    }
                    composable(Route.SUBTITLES) { entry ->
                        SubtitleRoute(onBack = backFrom(entry))
                    }
                }

                navigation(route = TopLevelDestination.VOCAB.graph, startDestination = Route.VOCAB) {
                    composable(Route.VOCAB) {
                        VocabRoute(onOpenAiKeys = { navController.openInTab(TopLevelDestination.MORE, Route.AI_KEYS) })
                    }
                }

                navigation(route = TopLevelDestination.POCKET.graph, startDestination = Route.POCKET) {
                    composable(Route.POCKET) {
                        PocketRoute(
                            onOpenArticle = { openPage("$ARTICLE_ROUTE/$it") },
                            onAddArticle = { showSaveArticle = true },
                        )
                    }
                    composable(
                        route = "$ARTICLE_ROUTE/{articleId}",
                        arguments = listOf(navArgument("articleId") { type = NavType.LongType }),
                    ) { entry ->
                        ArticleRoute(entryId = entry.arguments?.getLong("articleId") ?: 0L, onBack = backFrom(entry))
                    }
                }

                navigation(route = TopLevelDestination.HABITS.graph, startDestination = Route.HABITS) {
                    composable(Route.HABITS) { HabitsRoute() }
                }

                navigation(route = TopLevelDestination.MORE.graph, startDestination = Route.MORE) {
                    composable(Route.MORE) {
                        MoreScreen(
                            updateState = updateState,
                            onOpenUpdate = { showUpdate = true },
                            onNavigate = openPage,
                        )
                    }
                    composable(Route.PERMISSIONS) { entry -> PermissionsScreen(onBack = backFrom(entry)) }
                    composable(Route.SYNC) { entry -> SyncScreen(onBack = backFrom(entry)) }
                    composable(Route.AI_KEYS) { entry -> AiSettingsScreen(onBack = backFrom(entry)) }
                    composable(Route.SCREEN_ASK) { entry -> ScreenAskSettingsScreen(onBack = backFrom(entry)) }
                    composable(Route.APPEARANCE) { entry -> AppearanceScreen(onBack = backFrom(entry)) }
                    composable(Route.AGENT) { entry ->
                        AgentSettingsScreen(
                            onBack = backFrom(entry),
                            onOpenKeys = { openPage(Route.AI_KEYS) },
                            onOpenNotes = { openPage(Route.AGENT_NOTES) },
                        )
                    }
                    composable(Route.AGENT_NOTES) { entry -> AgentNotesScreen(onBack = backFrom(entry)) }
                    composable(Route.GESTURES) { entry ->
                        GestureSettingsScreen(
                            onBack = backFrom(entry),
                            onOpenAppSwitch = { openPage(Route.APP_SWITCH) },
                        )
                    }
                    composable(Route.CURSOR) { entry ->
                        QuickCursorScreen(
                            onBack = backFrom(entry),
                            onOpenShortcuts = { openPage(Route.SHORTCUTS) },
                            onOpenVoice = { openPage(Route.VOICE) },
                            onOpenAppSwitch = { openPage(Route.APP_SWITCH) },
                        )
                    }
                    composable(Route.SHORTCUTS) { entry -> ShortcutsScreen(onBack = backFrom(entry)) }
                    composable(Route.SHORTCUTS_ADD) { entry -> ShortcutsScreen(onBack = backFrom(entry), startAdding = true) }
                    composable(Route.APP_SWITCH) { entry -> AppSwitchScreen(onBack = backFrom(entry)) }
                    composable(Route.RECENTS) { entry -> AppSwitchScreen(onBack = backFrom(entry), recentsOnly = true) }
                    composable(Route.WA_CEVIRMEN) { entry -> com.ahmety.uygulama.ui.gestures.WaCevirmenScreen(onBack = backFrom(entry), onOpenKeys = { openPage(Route.AI_KEYS) }) }
                    composable(Route.VOICE) { entry ->
                        VoiceTypingScreen(
                            onBack = backFrom(entry),
                            onOpenAiKeys = { openPage(Route.AI_KEYS) },
                        )
                    }
                    composable(Route.CLIPBOARD) { entry -> ClipboardScreen(onBack = backFrom(entry)) }
                    composable(Route.CALLS) { entry -> CallsScreen(onBack = backFrom(entry)) }
                    composable(Route.CALL_FILTER) { entry -> com.ahmety.uygulama.ui.gestures.CallFilterScreen(onBack = backFrom(entry)) }
                    composable(Route.ADBLOCK) { entry -> com.ahmety.uygulama.ui.more.AdBlockScreen(onBack = backFrom(entry)) }
                    composable(Route.NATURE) { entry -> com.ahmety.uygulama.ui.nature.NatureScreen(onBack = backFrom(entry), onOpenKeys = { openPage(Route.AI_KEYS) }) }
                    composable(Route.FILTER) { entry -> NotificationFilterScreen(onBack = backFrom(entry)) }
                    composable(Route.TROUBLESHOOT) { entry -> DiagnosticsScreen(onBack = backFrom(entry)) }
                    composable(Route.LAUNCHER) { entry -> com.ahmety.uygulama.launcher.LauncherSettingsScreen(onBack = backFrom(entry)) }
                }
            }
        }
    }
}

/**
 * Alt çubuğun sekmesi (kullanıcı 2026-12-22: "basınca yalnız simge değil yazı da dahil olsun,
 * karemsi bir basma efekti, şık olsun"). Seçili sekmede simge ve yazı birlikte yumuşak köşeli
 * bir karenin içinde; basınca dalga bu kareyle sınırlı kalıyor ve kare hafifçe içe göçüyor.
 * Kare hücreyi dolduruyor: beş sekmenin vurgusu aynı boyda, yazının uzunluğuna göre oynamıyor.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: String,
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    // Temanın düğme köşesi; hap kullanan temalarda yumuşak kare.
    val themed = com.ahmety.uygulama.core.designsystem.LocalDesignStyle.current.buttonShape
    val shape = if (themed == androidx.compose.foundation.shape.CircleShape) androidx.compose.foundation.shape.RoundedCornerShape(18.dp) else themed
    val fill by androidx.compose.animation.animateColorAsState(
        // "Makale kaydet" düğmesiyle aynı renk; ikincil renk bazı temalarda mat gri kalıyordu.
        if (selected) colors.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        label = "sekmeZemin",
    )
    val tint by androidx.compose.animation.animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        label = "sekmeRenk",
    )
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.93f else 1f, label = "sekmeBasis")
    androidx.compose.foundation.layout.Box(
        // Boy sabit: alt çubuğun yüksekliği yalnız "en az" diye tanımlı, "olabildiğince uzun"
        // denince çubuk bütün ekranı kaplıyordu (kullanıcı 2026-12-22).
        Modifier
            .weight(1f)
            .height(80.dp)
            .padding(horizontal = 3.dp, vertical = 8.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(fill)
                .selectable(
                    selected = selected,
                    onClick = onClick,
                    role = androidx.compose.ui.semantics.Role.Tab,
                    interactionSource = interaction,
                    indication = androidx.compose.material3.ripple(),
                ),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides tint) {
                icon()
            }
            com.ahmety.uygulama.core.designsystem.CappedFontScale {
                Text(
                    label,
                    maxLines = 1,
                    color = tint,
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

