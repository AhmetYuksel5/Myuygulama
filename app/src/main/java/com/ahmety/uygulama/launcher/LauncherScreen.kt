package com.ahmety.uygulama.launcher

import android.Manifest
import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalViewConfiguration
import com.ahmety.uygulama.core.designsystem.LowSlopConfig
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ahmety.uygulama.core.designsystem.AppPickerSheet
import com.ahmety.uygulama.core.designsystem.Choice
import com.ahmety.uygulama.core.designsystem.LocalMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.MerkezChoiceSheet
import com.ahmety.uygulama.core.designsystem.MerkezConfirmDialog
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSearchField
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezSnackbarHost
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import com.ahmety.uygulama.core.designsystem.PickerApp
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.rememberCloseSheet
import com.ahmety.uygulama.core.designsystem.rememberHostSnackbar
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.feature.gestures.FreePlacement
import com.ahmety.uygulama.ui.gestures.loadPickerApps
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Ana sayfada üstte açık kalan katman. */
/** Parmağın indiği simgenin sola/sağa işi var mı; aynı anda tek dokunuş izlendiği için tek yer yeter. */
internal object HorizontalSwipeOwner {
    var left = false
    var right = false

    /**
     * Parmak çekmecenin kendi yana kayan bir şeridine mi indi. Şerit basışta (Initial geçişte)
     * koyuyor; o dokunuşta yana çekiş çekmeceyi kapatmıyor, şeridi kaydırıyor.
     */
    var strip = false
}

/**
 * Sayfa ya da çekmece şu an parmakla kayıyor mu. Kayarken basılı tutma
 * (menü, simge kaldırma) devreye girmiyor: azıcık çekip parmağı tutunca
 * 0,4 sn sonra basılı tutma sayılıyor, sayfa elden kaçıp yerine dönüyordu
 * (kullanıcı 2026-12-14: "parmağımı tutuyorsam sayfa elimden kaçmamalı").
 */
internal object HomeMotion {
    @Volatile var moving = false
}

private enum class Layer { NONE, DRAWER, ADD, SEARCH, SETTINGS, WIDGETS, CONTACTS }

@Composable
fun LauncherScreen(homeTick: Int) {
    val context = LocalContext.current
    val state by LauncherStore.state.collectAsStateWithLifecycle()
    var apps by remember { mutableStateOf<List<LauncherApp>?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var layer by rememberSaveable { mutableStateOf(Layer.NONE) }
    val homeContext = LocalContext.current
    LaunchedEffect(Unit) { HomeGestureStore.load(homeContext) }

    /** Ana ekran hareketinin işi ayarlardan; varsayılanlar eski davranış. */
    // Pager aşağıda kuruluyor; sonraki sayfa işi ona sonradan bağlanıyor.
    var nextPage: () -> Unit = {}
    // Yukarı çekişle açılan çekmece aşağıdan gelir (kullanıcı 2026-12-14); yana çekişte yandan.
    var drawerFromBottom by rememberSaveable { mutableStateOf(false) }
    fun runHome(g: HomeGesture) {
        when (HomeGestureStore.of(g)) {
            HomeAction.DRAWER -> {
                drawerFromBottom = g == HomeGesture.UP
                layer = Layer.DRAWER
            }
            HomeAction.SEARCH -> layer = Layer.SEARCH
            HomeAction.NOTIFICATIONS -> com.ahmety.uygulama.feature.gestures.QuickCursorService.globalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS,
            )
            HomeAction.QUICK_SETTINGS -> com.ahmety.uygulama.feature.gestures.QuickCursorService.globalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS,
            )
            HomeAction.RECENTS -> com.ahmety.uygulama.feature.gestures.QuickCursorService.globalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS,
            )
            HomeAction.LOCK -> LauncherPlatform.lockScreen()
            HomeAction.PAGES -> nextPage()
            HomeAction.NONE -> Unit
        }
    }
    // Çekmeceyi açan çekişin yönü: sağa çekilince çekmece "solda" sayılır, soldan gelir ve
    // sola itilerek kapanır. Düğmeden açılınca (Uygulama ekle) varsayılan sağ.
    var drawerFromLeft by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    // Açık klasörün kimliği; kartı ayrı yazılıyor, burada yalnız durum tutuluyor.
    var openFolder by rememberSaveable { mutableStateOf<String?>(null) }
    val snackHost = remember { SnackbarHostState() }
    val snackbar = rememberHostSnackbar(snackHost)

    // Durum çubuğu yazıları duvar kâğıdının üstünde beyaz kalsın; tema
    // kendi açık/koyu seçimine göre değiştiriyordu.
    val view = LocalView.current
    SideEffect {
        val window = (context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }

    var isHome by remember { mutableStateOf(false) }
    // Her öne gelişte liste tazeleniyor: arada kaldırılan uygulamanın
    // simgesi sessizce düşsün, yeni kurulan çekmecede görünsün.
    LifecycleResumeEffect(Unit) {
        refresh++
        isHome = isDefaultHome(context)
        ContactLinks.refreshPhotos(context)
        onPauseOrDispose { }
    }
    // Ekran açıkken kurulan, kaldırılan, güncellenen uygulama da hemen yansısın.
    var packageTick by remember { mutableStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val stop = LauncherPlatform.onPackagesChanged(context) {
            // Arka plandaysa öne gelişteki yenileme yetiyor.
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) packageTick++
        }
        onDispose { stop() }
    }
    LaunchedEffect(packageTick) {
        if (packageTick == 0) return@LaunchedEffect
        // Toplu güncellemede her uygulama için ayrı ayrı okunmasın.
        delay(300)
        val list = LauncherPlatform.apps(context)
        // Kayıttan simge silme burada yok: güncellenirken bir an görünmeyen uygulamanın simgesi
        // gitmesin. Kaldırılan zaten çizilmiyor, kaydı bir sonraki öne gelişte düşüyor.
        if (list.isNotEmpty()) {
            apps = list
            LauncherPlatform.prewarm(context, list.map { it.pkg })
        }
    }
    LaunchedEffect(refresh) {
        val list = LauncherPlatform.apps(context)
        apps = list
        LauncherStore.prune(list.mapTo(HashSet()) { it.pkg })
        LauncherWidgets.prune(context)
        LauncherPlatform.prewarm(context, list.map { it.pkg })
    }
    val activity = context as? Activity
    val bindWidget = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        activity?.let { LauncherWidgets.afterBind(it, r.resultCode == Activity.RESULT_OK) }
    }
    // Sayfa durumu burada: Ana tuşu ve çekmeceden ekleme açık sayfayı bilmeli.
    val pager = rememberPagerState { state.pages }
    // Tema eşiği zaten yarıya indirdi; simgeler sistemin kendi eşiğine dönüyor (basılı tutan
    // parmağın titremesi taşıma sayılmasın), sayfa kaydırma dörtte birde.
    val themeConfig = LocalViewConfiguration.current
    val normalConfig = (themeConfig as? LowSlopConfig)?.base ?: themeConfig
    val lowSlopConfig = remember(normalConfig) { LowSlopConfig(normalConfig, 0.25f) }
    // Bütün geri dinleyicilerinden önce kuruluyor: açık bir şey varsa geri onundur. Ana ekranken
    // geri etkinliği kapatıyor, sistem hemen yeniden açıyor ve duvar kâğıdı parlıyordu.
    val backToFirst by remember { derivedStateOf { isHome || pager.currentPage != 0 } }
    val scope = rememberCoroutineScope()
    BackHandler(enabled = backToFirst) { scope.launch { pager.animateScrollToPage(0) } }
    // Seçilen kişi; hem WhatsApp hem Business açabiliyorsa hangisi olacağı soruluyor.
    var pendingContact by remember { mutableStateOf<ContactShortcut?>(null) }
    var waChoices by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(homeTick) {
        if (homeTick > 0) {
            layer = Layer.NONE
            editing = null
            openFolder = null
            pendingContact = null
            waChoices = emptyList()
            // "Geri al" şeridi alttaki simge sırasını örtüyor; ana tuşuna basan işini bitirmiştir.
            snackHost.currentSnackbarData?.dismiss()
            pager.animateScrollToPage(0)
        }
    }
    BackHandler(enabled = layer != Layer.NONE) { layer = Layer.NONE }

    val alreadyThere = { Toast.makeText(context, "Zaten ana ekranda", Toast.LENGTH_SHORT).show() }
    nextPage = {
        // Son sayfada durur, kendiliğinden yeni sayfa açmıyor (kullanıcı 2026-12-14: "sonsuz
        // döngü olmamalı, sona geldiğini belli etsin, devam etmesin"). Sayfa menüden ekleniyor.
        val cur = pager.currentPage
        if (cur < pager.pageCount - 1) scope.launch { pager.animateScrollToPage(cur + 1) }
    }
    val askCall = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val addContact = { c: ContactShortcut ->
        if (!LauncherStore.addContact(c, pager.currentPage)) alreadyThere()
        pendingContact = null
        waChoices = emptyList()
        // Çift dokunuş aramayı doğrudan yapsın; izin yoksa arama ekranı açılır.
        if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runCatching { askCall.launch(Manifest.permission.CALL_PHONE) }
        }
    }

    val labels = remember(apps) { apps.orEmpty().associate { it.pkg to it.label } }
    val installed = remember(apps) { apps?.mapTo(HashSet()) { it.pkg } }
    // Liste yüklenene kadar kayıttakiler olduğu gibi; sonra yalnız kurulu olanlar.
    val visible = HomeFolders.visible(state.items, installed)
    val labelOfItem = { item: HomeItem ->
        if (item.isFolder) HomeFolders.title(item) else item.shownLabel(item.contact?.label ?: labels[item.pkg] ?: "")
    }

    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    CompositionLocalProvider(LocalMerkezSnackbar provides snackbar) {
        Box(Modifier.fillMaxSize()) {
            // Kenarda bekleyen sürükleme: yön değişince ya da bırakılınca eski sayaç iptal.
            var edgeDir by remember { mutableStateOf(0) }
            var dragging by remember { mutableStateOf(false) }
            val edgePx = with(density) { 24.dp.toPx() }
            val screenPx = with(density) { screenW.dp.toPx() }
            // Parmağın ekrandaki yeri pager'ın üstünde izleniyor: sayfa kayınca sayfa içi
            // koordinatlar da kayıyor, kenar ve bırakma yeri ancak böyle doğru çıkıyor.
            var finger by remember { mutableStateOf(Offset.Zero) }
            // Sürüklenen simgenin görüntüsü: sayfası kayıp gitse de parmakla birlikte görünsün.
            var ghost by remember { mutableStateOf<DragGhost?>(null) }
            // Widget boyutlandırılırken parmak çerçevede; sayfa da kaymasın.
            var resizingAny by remember { mutableStateOf(false) }
            // Widget taşınırken de Kaldır alanı çıksın; widget kenar geçişine katılmıyor, ayrı bayrak.
            var widgetMoving by remember { mutableStateOf(false) }
            // Taşınan widget'ın gölgesi: sayfa dönünce widget kaynak sayfayla kayıp gidiyor,
            // parmağın altında boyu kadar bir dikdörtgen kalsın.
            var widgetGhost by remember { mutableStateOf<WidgetGhost?>(null) }
            // Kenarda sayfa dönmesi ancak öğe gerçekten götürülünce: kenardaki simgenin menüsünü okurken
            // parmak kıpırdamadan yeni sayfa açılıyordu.
            var liftedAt by remember { mutableStateOf(Offset.Zero) }
            var edgeArmed by remember { mutableStateOf(false) }
            val armPx = with(density) { 16.dp.toPx() }
            // Pager'ın kökteki yeri: parmak pager'a göre okunuyor.
            var pagerOrigin by remember { mutableStateOf(Offset.Zero) }
            LaunchedEffect(edgeDir) {
                val dir = edgeDir
                if (dir == 0) return@LaunchedEffect
                delay(600)
                val cur = pager.currentPage
                // Sağ kenarda son sayfadaysak yeni sayfa açılıyor; solda ilk sayfanın ötesi yok.
                if (dir > 0 && cur >= state.pages - 1) LauncherStore.addPage()
                if (dir < 0 && cur == 0) return@LaunchedEffect
                // Yeni sayfanın sayfa sayısına yansıması bir kare sürebiliyor.
                snapshotFlow { pager.pageCount }.first { cur + dir < it }
                // Kenara her girişte tek sayfa: bir sayfadan fazla gidilirse sürüklemenin
                // başladığı sayfa bellekten atılıyor ve sürükleme yarıda kalıyor.
                pager.animateScrollToPage(cur + dir)
            }
            // Son sayfadan öteye sola, ilk sayfadan öteye sağa çekiş çekmeceyi açıyor (tek
            // sayfada iki yön de). Pager tek sayfada ya da sınırda kaydırma göndermediği için
            // iç içe kaydırma zinciri telefonda tetiklenmiyordu; parmak doğrudan izleniyor.
            // Yön kararı için kısa eşik; karar verilince çekmece parmağı izliyor (kullanıcı
            // 2026-12-14: "sola kaydırdıkça bulanıklaşma başlayacak"). Eşik kısa olmazsa ilk
            // santimetrede hiçbir şey kıpırdamıyor, çekmece sonradan zıplıyormuş gibi görünüyor.
            // 16 dp'lik karar eşiği çekmecede "tutulma" gibi hissediliyordu (kullanıcı 2026-12-14);
            // sayfa kaydırmasıyla aynı kısalıkta.
            val drawerPullPx = with(density) { 4.dp.toPx() }
            // Çekmece ile ana sayfa tek şerit gibi kayıyor (kullanıcı 2026-12-14: "film rulosu gibi");
            // şerit parmağın altında bire bir dursun diye yol ekran genişliği kadar.
            val drawerTravelPx = screenPx
            // Kısa ama hızlı bir fiske de yetsin (kullanıcı 2026-12-14: "azıcık çekince geçsin").
            val drawerFlingPx = with(density) { 300.dp.toPx() }
            var pullStart by remember { mutableStateOf<Offset?>(null) }
            val drawerShown = layer == Layer.DRAWER || layer == Layer.ADD
            // 0 kapalı, 1 açık. Çekişte parmak sürüyor, bırakınca ve düğme/geri tuşuyla animasyon.
            val drawerProgress = remember { androidx.compose.animation.core.Animatable(0f) }
            var drawerPulling by remember { mutableStateOf(false) }
            // Parmak sayfayı esnetiyor ya da çekmeceden dönüp sürüyor; bu ikisi pager'a kaydırma olarak görünmüyor.
            var pageHeld by remember { mutableStateOf(false) }
            // Şeridin ucu: çekmeceden ya da son sayfadan öteye çekilince o yüz biraz esneyip
            // geri dönüyor; kapanmıyor, başka yere geçmiyor (kullanıcı 2026-12-14: "sona geldiğini
            // belli etsin, devam etmesin").
            val stretch = remember { androidx.compose.animation.core.Animatable(0f) }
            val stretchMax = screenPx * 0.12f
            fun lastik(d: Float): Float {
                // Çekildikçe direnç artıyor, ekranın %12'sini geçmiyor.
                val r = stretchMax * (1f - 1f / (1f + abs(d) / (stretchMax * 3f)))
                return if (d < 0f) -r else r
            }
            val geriDon = {
                scope.launch {
                    stretch.animateTo(
                        0f,
                        androidx.compose.animation.core.spring(
                            dampingRatio = 0.6f,
                            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                        ),
                    )
                }
            }
            LaunchedEffect(drawerShown, drawerPulling) {
                if (!drawerPulling) drawerProgress.animateTo(if (drawerShown) 1f else 0f, androidx.compose.animation.core.tween(250))
            }
            // Çekiş sürerken ana tuşu ya da geri gelirse çekiş bırakılıyor: yoksa parmak kalkınca
            // çekmece yine açılıyordu, kapanış çekişinde de yarı açık takılı kalıyordu.
            LaunchedEffect(homeTick) { if (homeTick > 0) drawerPulling = false }
            LaunchedEffect(layer) { drawerPulling = false }
            LaunchedEffect(Unit) {
                snapshotFlow { pager.isScrollInProgress || drawerPulling || pageHeld }.collect { HomeMotion.moving = it }
            }
            // Döndürmede ekran genişliği değişiyor; pointerInput(Unit) eski yolu tutmasın.
            val drawerTravel by androidx.compose.runtime.rememberUpdatedState(drawerTravelPx)
            val searchProgress = androidx.compose.animation.core.animateFloatAsState(
                if (layer == Layer.SEARCH) 1f else 0f,
                androidx.compose.animation.core.tween(250),
                label = "searchProgress",
            )
            // Ana sayfa simgeleri çekmeceyle aynı oranda soluyor: arkada yalnız bulanık duvar kâğıdı
            // kalsın, kartlarla üst üste binmesin. Lambda: her karede değişiyor, yeniden oluşturmasın.
            val arkaOran = { maxOf(drawerProgress.value, searchProgress.value) }
            // Çekmece açılırken ana sayfa solmuyor, kenara itiliyor; yalnız arama soldurur.
            val homeAlpha = { 1f - searchProgress.value }
            val dotsAlpha = { 1f - arkaOran() }
            // Sağdaki sayfalara geçerken de duvar kâğıdı bulanıklaşıyor, parmağı izleyerek; ilk
            // sayfa net (kullanıcı 2026-12-14: "sağ sekmeye geçince de blurlanmalı").
            ArkaBulaniklik {
                val sayfa = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                maxOf(arkaOran(), sayfa * SAYFA_BULANIKLIK)
            }
            var drawerKind by remember { mutableStateOf(Layer.DRAWER) }
            // Sayfa parmağı ilk milimetreden izlesin (kullanıcı 2026-12-14: "azıcık oynatsan
            // tepki vermeli, tutulma olmasın"): sistemin kaydırma eşiği (~8 dp) beklenmeden
            // dörtte birinde kayma başlıyor.
            CompositionLocalProvider(LocalViewConfiguration provides lowSlopConfig) {
            HorizontalPager(
                state = pager,
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { pagerOrigin = it.positionInRoot() }
                    .pointerInput(Unit) {
                        // Initial geçişte yalnız okunuyor, tüketilmiyor: simge hareketleri bozulmasın.
                        awaitPointerEventScope {
                            val hiz = androidx.compose.ui.input.pointer.util.VelocityTracker()
                            var pullX = 0f
                            var pullDir = 0
                            var homeStretchX: Float? = null
                            // Çekmece çekişi başladığı yerin öbür yanına geçince sayfa kaydırmaya
                            // dönüyor (kullanıcı 2026-12-15: "çekmeceye geçer gibi yaptım, parmağı
                            // kaldırmadan sağ sekmeye geçeyim deyince engele takılıyor").
                            var pageDragX: Float? = null
                            var pageDragBase = 0
                            while (true) {
                                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                val c = e.changes.firstOrNull() ?: continue
                                finger = c.position
                                val px = pageDragX
                                if (px != null) {
                                    c.consume()
                                    if (c.pressed) {
                                        hiz.addPosition(c.uptimeMillis, c.position)
                                        pager.dispatchRawDelta(-(c.position.x - px))
                                        pageDragX = c.position.x
                                    } else {
                                        pageDragX = null
                                        pageHeld = false
                                        val v = hiz.calculateVelocity().x
                                        val moved = pager.currentPage + pager.currentPageOffsetFraction - pageDragBase
                                        val target = when {
                                            moved > 0.1f || v < -drawerFlingPx -> pageDragBase + 1
                                            moved < -0.1f || v > drawerFlingPx -> pageDragBase - 1
                                            else -> pageDragBase
                                        }.coerceIn(0, pager.pageCount - 1)
                                        scope.launch { pager.animateScrollToPage(target) }
                                    }
                                    continue
                                }
                                val hx = homeStretchX
                                if (hx != null) {
                                    // Ucun esnemesi parmak kalkana dek; sayfa bu sırada kaymıyor.
                                    c.consume()
                                    if (c.pressed) {
                                        scope.launch { stretch.snapTo(lastik(c.position.x - hx)) }
                                    } else {
                                        homeStretchX = null
                                        pageHeld = false
                                        geriDon()
                                    }
                                    continue
                                }
                                if (pullDir != 0) {
                                    // Çekiş bizim: sayfa ve simgeler (uzun basış) bu dokunuşu görmesin.
                                    c.consume()
                                    // Dışarıdan bırakıldıysa (ana tuşu) parmak kalkana dek yalnız yutuluyor.
                                    if (!drawerPulling) {
                                        if (!c.pressed) pullDir = 0
                                        continue
                                    }
                                    hiz.addPosition(c.uptimeMillis, c.position)
                                    // pullDir parmağın yönü (-1 sola, 1 sağa); yol o yönde pozitif.
                                    // İşaret tersti, oran hep sıfıra kırpılıyor ve çekmece yana çekişle
                                    // hiç açılmıyordu (kullanıcı 2026-12-14).
                                    val raw = (c.position.x - pullX) * pullDir
                                    if (c.pressed && raw < 0f) {
                                        // Başlangıcın öbür yanı: çekmece kapanıyor, parmak sayfayı sürüyor;
                                        // o yönde sayfa yoksa ucun esnemesi.
                                        scope.launch { drawerProgress.snapTo(0f) }
                                        drawerPulling = false
                                        pullDir = 0
                                        pageHeld = true
                                        val forward = c.position.x < pullX
                                        if (if (forward) pager.canScrollForward else pager.canScrollBackward) {
                                            pageDragBase = pager.currentPage
                                            pageDragX = pullX
                                            hiz.resetTracking()
                                            hiz.addPosition(c.uptimeMillis, c.position)
                                            pager.dispatchRawDelta(-(c.position.x - pullX))
                                            pageDragX = c.position.x
                                        } else {
                                            homeStretchX = pullX
                                        }
                                        continue
                                    }
                                    val p = (raw / drawerTravel).coerceIn(0f, 1f)
                                    if (c.pressed) {
                                        scope.launch { drawerProgress.snapTo(p) }
                                    } else {
                                        val v = hiz.calculateVelocity().x * pullDir
                                        val acilsin = v > drawerFlingPx || (p > 0.15f && v > -drawerFlingPx)
                                        pullDir = 0
                                        if (acilsin) layer = Layer.DRAWER
                                        // Açılmıyorsa geri dönüşü LaunchedEffect animasyonla yapıyor.
                                        drawerPulling = false
                                    }
                                    continue
                                }
                                if (c.pressed && !c.previousPressed) {
                                    // Yarıda kesilen bir çekişten kalmasın: uzun basış hiç çalışmaz olurdu.
                                    pageHeld = false
                                    // Simgeler kendi bayrağını bu geçişten sonra koyuyor.
                                    HorizontalSwipeOwner.left = false
                                    HorizontalSwipeOwner.right = false
                                    pullStart = c.position
                                } else if (!c.pressed) {
                                    pullStart = null
                                } else {
                                    val s0 = pullStart
                                    if (s0 != null && !dragging && !widgetMoving && !resizingAny && layer == Layer.NONE) {
                                        val d = c.position - s0
                                        if (kotlin.math.abs(d.x) > drawerPullPx && kotlin.math.abs(d.x) > kotlin.math.abs(d.y) * 1.5f) {
                                            val single = pager.pageCount <= 1
                                            val toLeft = d.x < 0
                                            val edgeOk = single ||
                                                (toLeft && pager.currentPage >= pager.pageCount - 1) ||
                                                (!toLeft && pager.currentPage == 0)
                                            // O yöne işi atanmış simgede simgenin hareketi çalışsın.
                                            val owned = if (toLeft) HorizontalSwipeOwner.left else HorizontalSwipeOwner.right
                                            pullStart = null
                                            val sideAction = HomeGestureStore.of(if (toLeft) HomeGesture.LEFT else HomeGesture.RIGHT)
                                            if (edgeOk && !owned && (sideAction == HomeAction.PAGES || sideAction == HomeAction.NONE)) {
                                                // Şeridin ucu: sayfa esneyip geri dönüyor, yeni sayfa açılmıyor.
                                                homeStretchX = s0.x
                                                pageHeld = true
                                                c.consume()
                                            } else if (edgeOk && !owned && sideAction != HomeAction.DRAWER) {
                                                // Çekmece dışındaki işler parmağı izlemiyor; eşik aşılınca bir kez.
                                                if (sideAction != HomeAction.NONE) {
                                                    c.consume()
                                                    runHome(if (toLeft) HomeGesture.LEFT else HomeGesture.RIGHT)
                                                }
                                            } else if (edgeOk && !owned) {
                                                drawerFromLeft = !toLeft
                                                drawerFromBottom = false
                                                drawerKind = Layer.DRAWER
                                                pullDir = if (toLeft) -1 else 1
                                                // Eşik yolu sayılmasın diye başlangıç şimdiki nokta değil, ilk dokunuş.
                                                pullX = s0.x
                                                hiz.resetTracking()
                                                hiz.addPosition(c.uptimeMillis, c.position)
                                                drawerPulling = true
                                                c.consume()
                                            }
                                        }
                                    }
                                }
                                if (dragging || widgetMoving) {
                                    if ((c.position - liftedAt).getDistance() > armPx) edgeArmed = true
                                    edgeDir = when {
                                        !edgeArmed -> 0
                                        c.position.x < edgePx -> -1
                                        c.position.x > screenPx - edgePx -> 1
                                        else -> 0
                                    }
                                }
                            }
                        }
                    }
                    // Öteleme dokunuş okuyucusunun içinde: sayfa parmakla kayarken okunan yer de kaymasın,
                    // çekiş oranı ekrana göre çıksın.
                    .graphicsLayer {
                        // Aşağıdan gelen çekmecede sayfa yerinde soluyor; yandan gelende kenara itiliyor.
                        alpha = homeAlpha() * (if (drawerFromBottom) 1f - drawerProgress.value else 1f)
                        // Çekmece hangi yandan geliyorsa sayfa öbür yana, çekmeceyle bitişik kayıyor.
                        translationX = (if (drawerFromBottom) 0f else drawerProgress.value * size.width * (if (drawerFromLeft) 1f else -1f)) +
                            (if (drawerProgress.value == 0f) stretch.value else 0f)
                    },
                // Sürüklemeyi başlatan sayfa bellekten atılırsa hareket yarıda kalıyor; sürükleme
                // boyunca bütün sayfalar tutuluyor.
                beyondViewportPageCount = if (dragging || widgetMoving) maxOf(1, state.pages) else 1,
                // Sayfanın %10'u kadar çekiş de sonraki sayfaya geçiriyor (kullanıcı 2026-12-14:
                // "azıcık çekince geçsin"); varsayılan yarı yoldu.
                flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                    state = pager,
                    snapPositionalThreshold = 0.1f,
                ),
                // Sürüklenen öğe sayfayı kendisi kaydırıyor; parmak sayfayı ayrıca sürüklemesin.
                userScrollEnabled = !dragging && !widgetMoving && !resizingAny,
                key = { it },
            ) { page ->
                // Sayfanın içi eski eşikte: simgede dokunma, basılı tutma, kaydırma ayrımı titreyen
                // parmakla bozulmasın; düşük eşik yalnız sayfa kaydırmasında.
                CompositionLocalProvider(LocalViewConfiguration provides normalConfig) {
                HomePage(
                    allItems = visible,
                    state = state,
                    labelOf = labelOfItem,
                    onOpenDrawer = {
                        drawerFromLeft = false
                        runHome(HomeGesture.UP)
                    },
                    onDoubleTapEmpty = { runHome(HomeGesture.DOUBLE) },
                    onOpenAdd = {
                        drawerFromLeft = false
                        drawerFromBottom = true
                        layer = Layer.ADD
                    },
                    onOpenContacts = { layer = Layer.CONTACTS },
                    onOpenSearch = { runHome(HomeGesture.DOWN) },
                    onOpenSettings = { layer = Layer.SETTINGS },
                    onOpenWidgets = { layer = Layer.WIDGETS },
                    onAddPage = {
                        val added = LauncherStore.state.value.pages
                        LauncherStore.addPage()
                        if (LauncherStore.state.value.pages > added) {
                            scope.launch {
                                // Yeni sayfanın sayfa sayısına yansıması bir kare sürebiliyor.
                                snapshotFlow { pager.pageCount }.first { it > added }
                                pager.animateScrollToPage(added)
                            }
                        }
                    },
                    homeTick = homeTick,
                    onEdit = { editing = it },
                    onOpenFolder = { openFolder = it },
                    page = page,
                    onDragX = { x ->
                        dragging = x != null
                        if (x == null) {
                            edgeDir = 0
                            ghost = null
                        }
                    },
                    shownPage = { pager.currentPage },
                    onLiftIcon = { item, label, iconTopLeft, area ->
                        ghost = DragGhost(item, label, finger - iconTopLeft, area)
                        liftedAt = finger
                        edgeArmed = false
                        // İlk kıpırdamayı beklemeden: parmak hızlı başlarsa sayfa/çekmece çekişi simgeyi elden alıyordu.
                        dragging = true
                    },
                    // Bırakılan simgenin sol üst köşesi, sayfa alanına göre (sayfalar aynı boyda).
                    // Köşe kalkıştaki: kaynak sayfa kaydıkça kendi köşesi de kayıyor.
                    ghostTopLeft = { ghost?.let { finger - it.grab - it.area } },
                    onResizing = { resizingAny = it },
                    onWidgetMoving = {
                        widgetMoving = it
                        if (!it) {
                            edgeDir = 0
                            widgetGhost = null
                        }
                    },
                    onLiftWidget = { from, topLeft, area, w, h ->
                        widgetGhost = WidgetGhost(from, finger - topLeft, area, w, h)
                        liftedAt = finger
                        edgeArmed = false
                        widgetMoving = true
                    },
                    // Kalkıştaki sayfa köşesine göre: kaynak sayfa kaydıkça kendi köşesi de kayıyor.
                    widgetGhostTopLeft = { widgetGhost?.let { finger - it.grab - it.area } },
                )
            }
            }
            }
            ghost?.let { g ->
                DragGhostView(g, state.iconDp, state.labels, labelOfItem) { finger - g.grab }
            }
            // Kaynak sayfada widget parmakla birlikte zaten görünüyor; gölge yalnız başka sayfada.
            widgetGhost?.takeIf {
                // Kaydırma başlar başlamaz göster: currentPage ancak yarı yolda değişiyor, arada widget kayboluyordu.
                widgetMoving && (pager.currentPage != it.page || abs(pager.currentPageOffsetFraction) > 0.01f)
            }?.let { g ->
                Box(
                    Modifier
                        .offset { (finger - g.grab).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
                        .size(g.wDp.dp, g.hDp.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.3f)),
                )
            }
            if (state.pages > 1) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer { alpha = dotsAlpha() }
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(bottom = MerkezSpacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    repeat(state.pages) { i ->
                        Box(
                            Modifier
                                .size(6.dp)
                                .background(
                                    androidx.compose.ui.graphics.Color.White.copy(alpha = if (i == pager.currentPage) 0.95f else 0.4f),
                                    androidx.compose.foundation.shape.CircleShape,
                                ),
                        )
                    }
                }
            }
            // Çekmece bir anda açılınca "başka bir uygulama açılıyor gibi" duruyordu (kullanıcı 2026-12-14):
            // çekişin geldiği taraftan kayarak gelir, kapanırken aynı yoldan döner. Hep sağdan
            // gelince sağa çekişte ters işliyordu (kullanıcı 2026-12-14: "sağ sol karışmış").
            if (drawerShown) drawerKind = layer
            val drawerVisible by remember { derivedStateOf { drawerProgress.value > 0f } }
            if (drawerShown || drawerVisible) Box(
                // Boş yerlere dokunuş alttaki sayfaya geçmesin; kapanış sırasında da kartlara
                // dokunulup yanlışlıkla uygulama açılmasın (Initial geçişte tüketiliyor).
                modifier = Modifier.fillMaxSize().pointerInput(drawerShown) {
                    if (!drawerShown) return@pointerInput
                    // Yana çekiş çekmeceyi kapatsın (kullanıcı 2026-12-14: "sağa çekince
                    // tekrar çıkılmıyor"). Initial geçişte yalnız okunuyor: dikey kaydırma, harf çubuğu,
                    // dokunma ve basılı tutma olduğu gibi çalışsın; eşik aşılınca kapanıyor.
                    awaitPointerEventScope {
                        var start: Offset? = null
                        val hiz = androidx.compose.ui.input.pointer.util.VelocityTracker()
                        var closeX = 0f
                        var closeDir = 0
                        var stretchX: Float? = null
                        while (true) {
                            val c = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                .changes.firstOrNull() ?: continue
                            val sx = stretchX
                            if (sx != null) {
                                c.consume()
                                if (c.pressed) {
                                    scope.launch { stretch.snapTo(lastik(c.position.x - sx)) }
                                } else {
                                    stretchX = null
                                    geriDon()
                                }
                                continue
                            }
                            if (closeDir != 0) {
                                // Kapanış da parmağı izliyor; liste kaymasın, karta dokunuş sayılmasın.
                                c.consume()
                                if (!drawerPulling) {
                                    if (!c.pressed) closeDir = 0
                                    continue
                                }
                                hiz.addPosition(c.uptimeMillis, c.position)
                                val p = (1f - (c.position.x - closeX) * closeDir / drawerTravel).coerceIn(0f, 1f)
                                if (c.pressed) {
                                    scope.launch { drawerProgress.snapTo(p) }
                                } else {
                                    val v = hiz.calculateVelocity().x * closeDir
                                    val kapansin = v > drawerFlingPx || (p < 0.85f && v > -drawerFlingPx)
                                    closeDir = 0
                                    if (kapansin) layer = Layer.NONE
                                    drawerPulling = false
                                }
                                continue
                            }
                            if (c.pressed && !c.previousPressed) {
                                start = c.position
                                HorizontalSwipeOwner.strip = false
                            } else if (!c.pressed) {
                                start = null
                            } else {
                                val s0 = start ?: continue
                                if (HorizontalSwipeOwner.strip) continue
                                val d = c.position - s0
                                // Yalnız ana sayfaya doğru çekiş kapatıyor: soldaki çekmece sola, sağdaki
                                // sağa itilerek. Öbür yön şeridin ucu, esneme (kullanıcı 2026-12-14:
                                // "sonsuz döngü olmamalı").
                                // Aşağıdan gelen çekmece iki yana da kapanıyor, parmağın gittiği yana kayarak.
                                val towardHome = drawerFromBottom || (if (drawerFromLeft) d.x < 0f else d.x > 0f)
                                if (abs(d.x) > drawerPullPx && abs(d.x) > abs(d.y) * 1.5f && !towardHome) {
                                    start = null
                                    stretchX = s0.x
                                    c.consume()
                                } else if (abs(d.x) > drawerPullPx && abs(d.x) > abs(d.y) * 1.5f) {
                                    start = null
                                    if (drawerFromBottom) {
                                        drawerFromBottom = false
                                        drawerFromLeft = d.x < 0f
                                    }
                                    closeDir = if (d.x < 0f) -1 else 1
                                    closeX = s0.x
                                    hiz.resetTracking()
                                    hiz.addPosition(c.uptimeMillis, c.position)
                                    drawerPulling = true
                                    // Kartın dokunuşu da iptal: çekmece kapanırken uygulama açılmasın.
                                    c.consume()
                                }
                            }
                        }
                    }
                }.pointerInput(drawerShown) {
                    // Açıkken hiçbir şey tüketilmiyor: üst katmanın tüketmesi ızgaranın kaydırma
                    // algılayıcısını iptal ediyordu, çekmece bazen hiç kaymıyordu (kullanıcı
                    // 2026-12-14, iki telefonda). Alttaki sayfaya dokunuş zaten geçmiyor: bu katman
                    // en üstte ve tam ekran. Yalnız kapanırken kartlara dokunuş engelleniyor.
                    if (drawerShown) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                .changes.forEach { it.consume() }
                        }
                    }
                }.graphicsLayer {
                    // Çekişin geldiği taraftan, açıklık oranı kadar içeri.
                    val p = drawerProgress.value
                    if (drawerFromBottom) {
                        translationY = (1f - p) * size.height * 0.35f
                        alpha = p
                        translationX = stretch.value
                    } else {
                        translationY = 0f
                        alpha = 1f
                        translationX = (1f - p) * size.width * (if (drawerFromLeft) -1f else 1f) + stretch.value
                    }
                },
            ) {
                if (drawerKind == Layer.ADD) {
                    AppDrawerCards(
                    apps = apps?.filterNot { it.pkg in state.hidden },
                    onClose = { layer = Layer.NONE },
                    onAdd = { pkg ->
                        if (!LauncherStore.add(pkg, pager.currentPage)) alreadyThere()
                        layer = Layer.NONE
                    },
                    onAddMany = { pkgs ->
                        val added = pkgs.count { LauncherStore.add(it, pager.currentPage) }
                        if (added == 0 && pkgs.isNotEmpty()) alreadyThere()
                        layer = Layer.NONE
                    },
                )
                } else {
                    AppDrawerCards(
                    // Gizlenenler yalnız çekmeceden ve aramadan düşüyor; ana ekrandaki simgesi yerinde kalır.
                    apps = apps?.filterNot { it.pkg in state.hidden },
                    onClose = { layer = Layer.NONE },
                    onAdd = { pkg ->
                        if (!LauncherStore.add(pkg, pager.currentPage)) alreadyThere()
                        layer = Layer.NONE
                    },
                )
                }
            }
            // Arama aşağı çekişle açılıyor; yukarıdan iner.
            androidx.compose.animation.AnimatedVisibility(
                visible = layer == Layer.SEARCH,
                modifier = Modifier.fillMaxSize(),
                enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(250)) { -it / 3 } +
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(250)),
                exit = androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(200)) { -it / 3 } +
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)),
            ) {
                SearchCards(
                    apps = apps.orEmpty().filterNot { it.pkg in state.hidden },
                    contactsAsked = state.contactsAsked,
                    onClose = { layer = Layer.NONE },
                )
            }
            when (layer) {
                Layer.DRAWER, Layer.ADD, Layer.SEARCH -> Unit
                Layer.WIDGETS -> WidgetPicker(
                    onClose = { layer = Layer.NONE },
                    onPick = { info ->
                        layer = Layer.NONE
                        val a = activity
                        if (a != null) {
                            val intent = LauncherWidgets.begin(a, info, pager.currentPage)
                            if (intent != null) {
                                runCatching { bindWidget.launch(intent) }.onFailure { LauncherWidgets.afterBind(a, false) }
                            }
                        }
                    },
                )
                Layer.CONTACTS -> ContactPickerCards(
                    onClose = { layer = Layer.NONE },
                    onPick = { c ->
                        layer = Layer.NONE
                        scope.launch {
                            val options = ContactLinks.choices(context, c)
                            if (options.size > 1) {
                                waChoices = options
                                pendingContact = c
                            } else {
                                addContact(c.copy(waPackage = options.firstOrNull().orEmpty()))
                            }
                        }
                    },
                )
                Layer.SETTINGS -> MerkezSheet(onDismiss = { layer = Layer.NONE }, title = "Başlatıcı", edgeToEdge = true) {
                    LauncherSettingsContent()
                }
                Layer.NONE -> Unit
            }
            val folderNow = openFolder?.let { id -> state.items.firstOrNull { it.pkg == id && it.isFolder } }
            // Kapanırken kart son haliyle küçülerek gitsin diye son açık klasör tutuluyor.
            var lastFolder by remember { mutableStateOf<HomeItem?>(null) }
            if (folderNow != null) lastFolder = folderNow
            val shownFolder = folderNow ?: lastFolder
            // Kart klasör simgesinin yerinden büyüyerek açılıyor, aynı yere küçülerek kapanıyor;
            // yay yumuşak ve sekmesiz (kullanıcı 2026-12-14: "aşırı yumuşak geçiş").
            val origin = shownFolder?.spot?.let { sp ->
                val cw = HomeLayout.cellWidth(state.iconDp)
                val ch = homeCellHeight(state.iconDp, state.labels)
                androidx.compose.ui.graphics.TransformOrigin(
                    ((screenW - sp.right - cw / 2f) / screenW.coerceAtLeast(1)).coerceIn(0f, 1f),
                    ((screenH - sp.bottom - ch / 2f) / screenH.coerceAtLeast(1)).coerceIn(0f, 1f),
                )
            } ?: androidx.compose.ui.graphics.TransformOrigin.Center
            val folderSpring = androidx.compose.animation.core.spring<Float>(
                dampingRatio = 0.9f,
                stiffness = androidx.compose.animation.core.Spring.StiffnessLow,
            )
            // Perde kartla birlikte büyümüyor, yerinde yavaşça koyulaşıyor (kullanıcı 2026-12-14:
            // "siyah perde merkezden genele değil, fade in olsun").
            androidx.compose.animation.AnimatedVisibility(
                visible = folderNow != null,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(350)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(250)),
            ) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = folderNow != null,
                enter = androidx.compose.animation.scaleIn(folderSpring, initialScale = 0.25f, transformOrigin = origin) +
                    androidx.compose.animation.fadeIn(folderSpring),
                exit = androidx.compose.animation.scaleOut(folderSpring, targetScale = 0.25f, transformOrigin = origin) +
                    androidx.compose.animation.fadeOut(folderSpring),
            ) {
            val folder = shownFolder
            if (folder != null) {
                val cellH = homeCellHeight(state.iconDp, state.labels)
                FolderCard(
                    folder = folder,
                    iconDp = state.iconDp,
                    labelOf = labelOfItem,
                    onClose = { openFolder = null },
                    onTakeOut = { id, xPx, yPx ->
                        // Ana sayfanın kenar boşlukları burada bilinmiyor; parmak hücrenin ortasına gelsin diye yarım hücre geri alınıyor.
                        val cellW = HomeLayout.cellWidth(state.iconDp)
                        val spot = HomeLayout.dropSpot(
                            screenW, screenH, cellW, cellH,
                            (xPx / density.density).roundToInt() - cellW / 2,
                            (yPx / density.density).roundToInt() - cellH / 2,
                        )
                        LauncherStore.edit { HomeFolders.takeOut(it, id, spot) }
                    },
                )
            }
            }
            if (folderNow == null && openFolder != null) {
                // Klasör dağıldıysa açık kalan kimlik temizleniyor.
                SideEffect { openFolder = null }
            }
            MerkezSnackbarHost(
                snackHost,
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }
        val target = editing?.let { pkg -> visible.firstOrNull { it.pkg == pkg } }
        if (target != null) {
            GestureEditorSheet(
                item = target,
                title = labelOfItem(target).ifBlank { target.pkg },
                appLabelOf = { labels[it] ?: it },
                onDismiss = { editing = null },
            )
        }
        val pending = pendingContact
        if (pending != null && waChoices.size > 1) {
            MerkezChoiceSheet(
                title = pending.label,
                choices = waChoices.map { Choice(it, if (it == WhatsAppRoute.BUSINESS) "WhatsApp Business" else "WhatsApp") },
                selected = null,
                onSelect = { pkg -> addContact(pending.copy(waPackage = pkg)) },
                // Kapanış haberi seçimden önce geliyor (düzenleyicideki gibi); bir tur sonra temizleniyor.
                onDismiss = {
                    scope.launch {
                        pendingContact = null
                        waChoices = emptyList()
                    }
                },
            )
        }
    }
}

@Composable
private fun HomePage(
    allItems: List<HomeItem>,
    state: LauncherState,
    labelOf: (HomeItem) -> String,
    onOpenDrawer: () -> Unit,
    onOpenAdd: () -> Unit,
    onOpenContacts: () -> Unit,
    onOpenSearch: () -> Unit,
    onDoubleTapEmpty: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenWidgets: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenFolder: (String) -> Unit = {},
    /** Gösterilen ana ekran sayfası; sayfalar arası kaydırma her sayfa için bunu ayrı çağırıyor. */
    page: Int = 0,
    /** Sürüklenen öğenin parmak hizası (ekran pikseli); bırakınca null. Kenarda bekleyince sayfa döner. */
    onDragX: (Float?) -> Unit = {},
    /** Bırakma anında ekranda duran sayfa: sürükleme sırasında sayfa döndüyse öğe oraya taşınır. */
    shownPage: () -> Int = { page },
    /** Simge kalkınca: öğe, adı, ekrandaki sol üst köşesi ve sayfa alanının köşesi; görüntüsü sayfanın üstünde çiziliyor. */
    onLiftIcon: (HomeItem, String, Offset, Offset) -> Unit = { _, _, _, _ -> },
    /** Görüntünün sayfa alanına göre sol üst köşesi. */
    ghostTopLeft: () -> Offset? = { null },
    onResizing: (Boolean) -> Unit = {},
    /** Parmak şu an alttaki Kaldır alanında mı; bırakma anında sorulur. */
    onWidgetMoving: (Boolean) -> Unit = {},
    /** Widget kalkınca: sayfası, ekrandaki sol üst köşesi, sayfa alanının köşesi, boyu (dp). */
    onLiftWidget: (Int, Offset, Offset, Int, Int) -> Unit = { _, _, _, _, _ -> },
    /** Bırakılan widget'ın sol üst köşesi, sayfa alanına göre; gölge yoksa null. */
    widgetGhostTopLeft: () -> Offset? = { null },
    onAddPage: () -> Unit = {},
    /** Ana tuşu sayacı; artınca açık pencere, menü ve düzenleme kapanıyor. */
    homeTick: Int = 0,
) {
    // Yerleşim ve çakışma hesabı yalnız bu sayfanın öğeleriyle: öbür sayfadaki simge burada yer tutmasın.
    val items = remember(allItems, page) { HomePages.itemsOn(allItems, page) }
    val context = LocalContext.current
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    // "Ekle" penceresi açıksa basılan yer (klasör oraya kuruluyor).
    var addAt by remember { mutableStateOf<Offset?>(null) }
    var pickingShortcut by remember { mutableStateOf(false) }
    // Ok tuşlarıyla taşınan simge (kullanıcı 2026-12-15: "hassas taşıma ayarı, ok tuşları olsun").
    var nudging by remember { mutableStateOf<String?>(null) }
    // Boyutlandırılan widget ve parmak oynarken anlık çerçevesi.
    var resizing by remember { mutableStateOf<Int?>(null) }
    var live by remember { mutableStateOf<WidgetSizing.Frame?>(null) }
    // Sağlayıcıya en son bildirilen boy: parmak kalkınca içerik kayıt beklemeden yeni boya uysun.
    var reported by remember { mutableStateOf<WidgetSizing.Frame?>(null) }
    val finishResize = {
        resizing = null
        live = null
        reported = null
    }
    BackHandler(enabled = resizing != null) { finishResize() }
    LaunchedEffect(homeTick) {
        if (homeTick > 0) {
            finishResize()
            menuAt = null
            addAt = null
            pickingShortcut = false
            nudging = null
        }
    }
    // Hassas taşıma da sayfayı tutuyor: penceresi yana sürüklenirken çekmece açılıyordu. Sayfa
    // bellekten atılırsa da haber veriliyor, yoksa kaydırma kilitli kalıyor.
    val busy = resizing != null || nudging != null
    val reportBusy by rememberUpdatedState(onResizing)
    DisposableEffect(busy) {
        if (busy) reportBusy(true)
        onDispose { if (busy) reportBusy(false) }
    }
    // Sayfa alanının ekrandaki köşesi; kalkış anında sayfa yerinde durduğu için doğru.
    var area by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = MerkezSpacing.xs)
            .onGloballyPositioned { area = it.positionInRoot() },
    ) {
        val widthDp = maxWidth.value.toInt()
        val heightDp = maxHeight.value.toInt()
        val density = LocalDensity.current
        // Boş alan katmanı simgelerin altında kardeş: simgeye dokunuş ona ulaşmıyor.
        Box(
            Modifier
                .fillMaxSize()
                .emptyAreaGestures(
                    onPullDown = onOpenSearch,
                    onSwipeUp = onOpenDrawer,
                    onLongPress = { menuAt = it },
                    onDoubleTap = onDoubleTapEmpty,
                ),
        )
        LaunchedEffect(widthDp, heightDp) {
            LauncherWidgets.areaW = widthDp
            LauncherWidgets.areaH = heightDp
        }
        val cellW = HomeLayout.cellWidth(state.iconDp)
        val cellH = homeCellHeight(state.iconDp, state.labels)
        val widgets = HomePages.widgetsOn(state.widgets, page)
        val manager = remember { LauncherWidgets.manager(context) }
        val padPx = with(density) { MerkezSpacing.xs.toPx() }
        // Sağlayıcı bilgisi bir kez okunuyor (sisteme gidip gelme); liste
        // değişince ve her öne gelişte (arada uygulama güncellenmiş olabilir) tazeleniyor.
        var resumed by remember { mutableStateOf(0) }
        LifecycleResumeEffect(Unit) {
            resumed++
            onPauseOrDispose { }
        }
        val infos = remember(widgets.map { it.id }, resumed) {
            widgets.associate { it.id to runCatching { manager.getAppWidgetInfo(it.id) }.getOrNull() }
        }
        val widgetSizes = widgets.map { WidgetSizing.fit(it.widthDp, it.heightDp, widthDp, heightDp) }
        // Alttaki sıra sayfa noktalarının üstüne binmesin; kayıtlı yer değişmiyor.
        val floor = if (state.pages > 1) HomeLayout.DOTS_DP else 0
        val slack = cellH - HomeLayout.cellHeight(state.iconDp, state.labels)
        fun iconBox(item: HomeItem) = MixedLayout.Box(cellW, cellH, item.spot, floor, slack)
        val boxes = items.map(::iconBox) +
            widgets.mapIndexed { i, w -> MixedLayout.Box(widgetSizes[i].first, widgetSizes[i].second, w.spot) }
        val placed = MixedLayout.place(widthDp, heightDp, cellW, cellH, state.gapDp, boxes)
        val spots = placed.spots
        val n = items.size
        // Yeni eklenen widget bulduğu yere hemen sabitleniyor: sonra eklenen
        // simgeler onu yerinden kaydırmasın.
        LaunchedEffect(placed) {
            val pins = HashMap<Int, FreePlacement.Spot>()
            widgets.forEachIndexed { i, w ->
                if (w.spot == null && placed.fits.getOrElse(n + i) { false }) spots.getOrNull(n + i)?.let { pins[w.id] = it }
            }
            if (pins.isNotEmpty()) LauncherStore.placeAll(emptyMap(), pins)
        }
        /** Bırakılan kutunun yeni yeri; öbürleri durdukları yere sabitleniyor. */
        fun dropAll(iconPkg: String?, widgetId: Int?, mine: FreePlacement.Spot) {
            val icons = HashMap<String, FreePlacement.Spot>()
            val pins = HashMap<Int, FreePlacement.Spot>()
            // Sığmayıp geçici yere konanlar sabitlenmiyor: kayıtlı yerleri korunsun.
            items.forEachIndexed { i, other ->
                if (placed.fits.getOrElse(i) { false }) spots.getOrNull(i)?.let { icons[other.pkg] = it }
            }
            widgets.forEachIndexed { i, other ->
                if (placed.fits.getOrElse(n + i) { false }) spots.getOrNull(n + i)?.let { pins[other.id] = it }
            }
            if (iconPkg != null) icons[iconPkg] = mine
            if (widgetId != null) pins[widgetId] = mine
            LauncherStore.placeAll(icons, pins)
        }
        /** Simgelerin durdukları yerler; biri gidince öbürleri boşalan yere kaymasın diye sabitleniyor. */
        fun iconPins(): Map<String, FreePlacement.Spot> {
            val pins = HashMap<String, FreePlacement.Spot>()
            items.forEachIndexed { i, other ->
                if (placed.fits.getOrElse(i) { false }) spots.getOrNull(i)?.let { pins[other.pkg] = it }
            }
            return pins
        }
        // Sürüklenen simgenin altındaki bırakma hedefi: o simge büyüyüp halka alıyor.
        var hover by remember { mutableStateOf<String?>(null) }
        /** Sol üst köşesi px olarak verilen sürüklenen simgenin altındaki hedef; yoksa null. */
        fun targetUnder(
            draggedPkg: String,
            leftPx: Float,
            topPx: Float,
            among: List<HomeItem> = items,
            at: List<FreePlacement.Spot> = spots,
        ): String? {
            val dragged = items.firstOrNull { it.pkg == draggedPkg } ?: return null
            if (!HomeFolders.canEnter(dragged)) return null
            val half = with(density) { cellW.dp.toPx() / 2f to cellH.dp.toPx() / 2f }
            // Yalnız klasörler hedef: simge simgenin üstüne bırakılınca klasör kurulmuyor, iki simge
            // üst üste durabiliyor (kullanıcı 2026-12-14: "itme çekme etkisi hiçbir şekilde olmasın").
            val centers = among.mapIndexedNotNull { i, other ->
                if (other.pkg == draggedPkg || !other.isFolder) return@mapIndexedNotNull null
                val s = at.getOrNull(i) ?: return@mapIndexedNotNull null
                with(density) {
                    HomeFolders.Center(
                        other.pkg,
                        (widthDp - s.right - cellW).dp.toPx() + half.first,
                        (heightDp - s.bottom - cellH).dp.toPx() + half.second,
                    )
                }
            }
            val radius = with(density) { (cellW * HomeFolders.TARGET_FRACTION).dp.toPx() }
            return HomeFolders.dropTarget(leftPx + half.first, topPx + half.second, centers, radius)
        }
        /** Başka sayfaya götürülen simgenin orada altına denk gelen klasör. */
        fun folderOnPage(there: Int, draggedPkg: String, topLeft: Offset): String? {
            val others = HomePages.itemsOn(allItems, there)
            val otherWidgets = HomePages.widgetsOn(state.widgets, there).map { w ->
                val (ww, wh) = WidgetSizing.fit(w.widthDp, w.heightDp, widthDp, heightDp)
                MixedLayout.Box(ww, wh, w.spot)
            }
            val at = MixedLayout.place(widthDp, heightDp, cellW, cellH, state.gapDp, others.map(::iconBox) + otherWidgets).spots
            return targetUnder(draggedPkg, topLeft.x, topLeft.y, others, at)
        }
        items.forEachIndexed { index, item ->
            val spot = spots.getOrNull(index) ?: return@forEachIndexed
            androidx.compose.runtime.key(item.pkg) {
                HomeIcon(
                    item = item,
                    label = labelOf(item),
                    originalLabel = labelOf(item.copy(name = "")),
                    iconDp = state.iconDp,
                    labels = state.labels,
                    cellW = cellW,
                    cellH = cellH,
                    left = widthDp - spot.right - cellW,
                    top = heightDp - spot.bottom - cellH,
                    labelOf = labelOf,
                    highlighted = hover == item.pkg,
                    onRun = { gesture ->
                        val action = item.actionFor(gesture)
                        if (item.isFolder && gesture == IconGesture.TAP) {
                            onOpenFolder(item.pkg)
                        } else if (action == IconAction.None && gesture == IconGesture.DOWN) {
                            // Simgeye atanmamış dikey kaydırma boş alandaki gibi davranıyor.
                            onOpenSearch()
                        } else if (action == IconAction.None && gesture == IconGesture.UP) {
                            onOpenDrawer()
                        } else {
                            LauncherPlatform.run(context, item.actionFor(gesture), item.contact)
                        }
                    },
                    onDragAt = { leftPx, topPx ->
                        // Sayfa döndüyse bu sayfanın klasörleri parmağın altında değil.
                        hover = if (shownPage() == page) targetUnder(item.pkg, leftPx, topPx) else null
                        onDragX(leftPx + padPx + with(density) { (cellW / 2).dp.toPx() })
                    },
                    onLift = { leftPx, topPx -> onLiftIcon(item, labelOf(item), area + Offset(leftPx, topPx), area) },
                    // Yerinden oynamadan bırakılan simge (menü açık kalıyor): üstteki
                    // görüntü kalkmalı, sayfa kaydırma geri açılmalı. Yoksa simgenin
                    // ikinci bir kopyası ekranda asılı kalıyordu (kullanıcı 2026-12-14).
                    onStay = {
                        hover = null
                        onDragX(null)
                    },
                    onDropAt = { leftPx, topPx ->
                        hover = null
                        val there = shownPage()
                        // Görüntü kalkmadan okunuyor; sayfa dönmüşse yer parmaktan hesaplanıyor.
                        val ghostAt = ghostTopLeft()
                        onDragX(null)
                        if (there != page) {
                            val folder = ghostAt?.let { folderOnPage(there, item.pkg, it) }
                            if (folder != null) {
                                LauncherStore.edit(iconPins()) { HomeFolders.merge(it, item.pkg, folder) }
                                return@HomeIcon
                            }
                            LauncherStore.placeAll(iconPins())
                            if (ghostAt == null) {
                                LauncherStore.moveToPage(item.pkg, there)
                            } else {
                                // Sayfaların hepsi aynı boyda: bu sayfanın ölçüsüyle hedef sayfadaki yer bulunuyor.
                                val spot = with(density) {
                                    HomeLayout.dropSpot(
                                        widthDp, heightDp, cellW, cellH,
                                        ghostAt.x.toDp().value.roundToInt(), ghostAt.y.toDp().value.roundToInt(),
                                    )
                                }
                                LauncherStore.moveToPageAt(item.pkg, there, spot)
                            }
                            return@HomeIcon
                        }
                        val target = targetUnder(item.pkg, leftPx, topPx)
                        if (target != null) {
                            // Öbür simgeler durdukları yere sabitleniyor: klasör kurulunca boşalan yere kaymasınlar.
                            LauncherStore.edit(iconPins()) { HomeFolders.merge(it, item.pkg, target) }
                            return@HomeIcon
                        }
                        val mine = with(density) {
                            HomeLayout.dropSpot(
                                widthDp, heightDp, cellW, cellH,
                                leftPx.toDp().value.roundToInt(), topPx.toDp().value.roundToInt(),
                            )
                        }
                        dropAll(item.pkg, null, mine)
                    },
                    onEdit = { onEdit(item.pkg) },
                    onNudge = { nudging = item.pkg },
                    onRemove = { LauncherStore.remove(item.pkg, iconPins()) },
                    homeTick = homeTick,
                )
            }
        }
        widgets.forEachIndexed { i, widget ->
            val spot = spots.getOrNull(n + i) ?: return@forEachIndexed
            val (w0, h0) = widgetSizes[i]
            val frame = live?.takeIf { resizing == widget.id } ?: WidgetSizing.Frame(spot.right, spot.bottom, w0, h0)
            androidx.compose.runtime.key("w" + widget.id) {
                HomeWidgetBox(
                    widget = widget,
                    info = infos[widget.id],
                    frame = frame,
                    reportW = reported?.takeIf { resizing == widget.id }?.w ?: w0,
                    reportH = reported?.takeIf { resizing == widget.id }?.h ?: h0,
                    areaW = widthDp,
                    areaH = heightDp,
                    onMoving = onWidgetMoving,
                    onLift = {
                        val wl = with(density) { (widthDp - frame.right - frame.w).dp.toPx() }
                        val wt = with(density) { (heightDp - frame.bottom - frame.h).dp.toPx() }
                        onLiftWidget(page, area + Offset(wl, wt), area, frame.w, frame.h)
                    },
                    onDropAt = { leftPx, topPx ->
                        val there = shownPage()
                        if (there != page) {
                            // Kenarda sayfa döndü: widget yeni sayfada parmağın altındaki yere.
                            val at = widgetGhostTopLeft()
                            if (at == null) {
                                LauncherStore.moveWidgetToPage(widget.id, there)
                            } else {
                                val spot = with(density) {
                                    HomeLayout.dropSpot(
                                        widthDp, heightDp, frame.w, frame.h,
                                        at.x.toDp().value.roundToInt(), at.y.toDp().value.roundToInt(),
                                    )
                                }
                                LauncherStore.moveWidgetToPageAt(widget.id, there, spot)
                            }
                            return@HomeWidgetBox
                        }
                        val mine = with(density) {
                            HomeLayout.dropSpot(
                                widthDp, heightDp, frame.w, frame.h,
                                leftPx.toDp().value.roundToInt(), topPx.toDp().value.roundToInt(),
                            )
                        }
                        dropAll(null, widget.id, mine)
                    },
                    onResize = {
                        resizing = widget.id
                        live = frame
                        reported = null
                    },
                    onRemove = { LauncherWidgets.remove(context, widget.id) },
                )
            }
        }
        val resizingId = resizing
        val resizingInfo = resizingId?.let { infos[it] }
        val frameNow = live
        if (resizingId != null && resizingInfo != null && frameNow != null) {
            val limits = remember(resizingId) { LauncherWidgets.limits(context, resizingInfo) }
            ResizeFrame(
                frame = frameNow,
                limits = limits,
                areaW = widthDp,
                areaH = heightDp,
                onChange = { live = it },
                onCommit = { f ->
                    LauncherStore.setWidgetFrame(resizingId, FreePlacement.Spot(f.right, f.bottom), f.w, f.h)
                    reported = f
                },
                // Tam ekran katman dışarı dokunuşu da alıyor; alttaki hareketler bu sırada çalışmıyor.
                onDismiss = finishResize,
                onRemove = {
                    finishResize()
                    LauncherWidgets.remove(context, resizingId)
                },
                onConfigure = resizingInfo.configure?.let {
                    {
                        val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                            .filterIsInstance<android.app.Activity>().firstOrNull()
                        if (activity != null) LauncherWidgets.reconfigure(activity, resizingId)
                        finishResize()
                    }
                },
            )
        } else if (resizingId != null && resizingInfo == null) {
            LaunchedEffect(resizingId) { finishResize() }
        }
        // Boş alan menüsü iki satır: Ekle ve Ayarlar (kullanıcı 2026-12-15). Ekle'nin seçenekleri
        // ayrı pencerede, büyük kutucuklar: menüde yedi satır alt alta okunmuyordu.
        val at = menuAt
        if (at != null) {
            Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }) {
                DropdownMenu(expanded = true, onDismissRequest = { menuAt = null }) {
                    DropdownMenuItem(
                        text = { Text("Ekle") },
                        leadingIcon = { Icon(MerkezIcons.Add, null) },
                        onClick = {
                            menuAt = null
                            addAt = at
                        },
                    )
                    if (state.pages > 1 && HomePages.isEmpty(state, page)) {
                        DropdownMenuItem(
                            text = { Text("Sayfayı kaldır") },
                            leadingIcon = { Icon(MerkezIcons.Trash, null) },
                            onClick = {
                                menuAt = null
                                LauncherStore.removePage(page)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Ayarlar") },
                        leadingIcon = { Icon(MerkezIcons.Settings, null) },
                        onClick = {
                            menuAt = null
                            onOpenSettings()
                        },
                    )
                }
            }
        }
        val addPoint = addAt
        if (addPoint != null) {
            AddSheet(
                onDismiss = { addAt = null },
                onPick = { kind ->
                    addAt = null
                    when (kind) {
                        AddKind.APP -> onOpenAdd()
                        AddKind.SHORTCUT -> pickingShortcut = true
                        AddKind.FOLDER -> {
                            // Basılan yer klasörün ortası; öbürleri durdukları yere sabitleniyor ki
                            // yeni klasör yer kaplayınca kaymasınlar.
                            val spot = with(density) {
                                HomeLayout.dropSpot(
                                    widthDp, heightDp, cellW, cellH,
                                    (addPoint.x.toDp().value - cellW / 2f).roundToInt(),
                                    (addPoint.y.toDp().value - cellH / 2f).roundToInt(),
                                )
                            }
                            LauncherStore.edit(iconPins()) { HomeFolders.create(it, page, spot) }
                        }
                        AddKind.WIDGET -> onOpenWidgets()
                        AddKind.CONTACT -> onOpenContacts()
                        AddKind.PAGE -> onAddPage()
                    }
                },
            )
        }
        val nudged = nudging
        if (nudged != null) {
            val index = items.indexOfFirst { it.pkg == nudged }
            val spot = spots.getOrNull(index)
            if (index < 0 || spot == null) {
                SideEffect { nudging = null }
            } else {
                NudgePad(
                    // Simge alt yarıdaysa pencere üstte açılıyor: simgenin üstüne denk gelmesin.
                    modifier = Modifier.align(if (spot.bottom < heightDp / 2) Alignment.TopCenter else Alignment.BottomCenter),
                    onMove = { dx, dy ->
                        // Yer sağ alt köşeye göre: sağa gitmek sağ boşluğu azaltıyor, aşağı alt boşluğu.
                        val now = spots.getOrNull(items.indexOfFirst { it.pkg == nudged }) ?: return@NudgePad
                        val next = FreePlacement.Spot(
                            (now.right - dx).coerceIn(0, (widthDp - cellW).coerceAtLeast(0)),
                            (now.bottom - dy).coerceIn(0, (heightDp - cellH).coerceAtLeast(0)),
                        )
                        dropAll(nudged, null, next)
                    },
                    onDone = { nudging = null },
                )
            }
        }
        if (pickingShortcut) {
            ShortcutPickerSheet(
                onDismiss = { pickingShortcut = false },
                onPicked = { pickingShortcut = false },
                page = page,
            )
        }
    }
}

@Composable
private fun HomeIcon(
    item: HomeItem,
    label: String,
    iconDp: Int,
    labels: Boolean,
    cellW: Int,
    cellH: Int,
    left: Int,
    top: Int,
    onRun: (IconGesture) -> Unit,
    onDropAt: (leftPx: Float, topPx: Float) -> Unit,
    onEdit: () -> Unit,
    labelOf: (HomeItem) -> String = { "" },
    highlighted: Boolean = false,
    onDragAt: (leftPx: Float, topPx: Float) -> Unit = { _, _ -> },
    originalLabel: String = label,
    onLift: (leftPx: Float, topPx: Float) -> Unit = { _, _ -> },
    onStay: () -> Unit = {},
    onNudge: () -> Unit = {},
    onRemove: () -> LauncherStore.Removed? = { null },
    homeTick: Int = 0,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var lifted by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    var menu by remember { mutableStateOf(false) }
    // Menü yukarı kaydırmayla mı açıldı: o zaman kısayollar ayardan bağımsız gösteriliyor.
    val shortcutsInMenu by LauncherStore.shortcutsInMenu.collectAsState()
    val customIconsOn by LauncherStore.customIconsOn.collectAsState()
    var renaming by remember { mutableStateOf(false) }
    var changingIcon by remember { mutableStateOf(false) }
    LaunchedEffect(homeTick) {
        if (homeTick > 0) {
            menu = false
            renaming = false
            changingIcon = false
        }
    }
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    val menuCancelPx = with(density) { 16.dp.toPx() }
    // Basılı tutan parmağın titremesi (birkaç piksel) taşıma sayılmasın.
    val nudgePx = with(density) { 2.dp.toPx() }
    // Hareket algılayıcısı yalnız simge değişince yeniden kuruluyor; arada
    // boy ya da öbür simgelerin yeri değişirse eski değerlerle bırakmasın.
    val run by rememberUpdatedState(onRun)
    val dropAt by rememberUpdatedState(onDropAt)
    val dragAt by rememberUpdatedState(onDragAt)
    val liftAt by rememberUpdatedState(onLift)
    val leftNow by rememberUpdatedState(left)
    val topNow by rememberUpdatedState(top)
    Box(
        Modifier
            .offset {
                IntOffset(left.dp.roundToPx() + drag.x.roundToInt(), top.dp.roundToPx() + drag.y.roundToInt())
            }
            .size(cellW.dp, cellH.dp)
            .graphicsLayer {
                val s = if (lifted || highlighted) 1.12f else 1f
                scaleX = s
                scaleY = s
                // Kalkan simge sayfanın üstündeki katmanda çiziliyor; burada görünmez kalıyor.
                alpha = if (lifted) 0f else 1f
            }
            .pointerInput(item) {
                // Kaydırma simgede başladıysa simgenin yana işi çekmeceden önce gelir;
                // ana ekran algılayıcısı bu bayrağa bakıyor.
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val c = e.changes.firstOrNull() ?: continue
                        if (c.pressed && !c.previousPressed) {
                            HorizontalSwipeOwner.left = item.actionFor(IconGesture.LEFT) != IconAction.None
                            HorizontalSwipeOwner.right = item.actionFor(IconGesture.RIGHT) != IconAction.None
                        }
                    }
                }
            }
            .homeIconGestures(
                key = item,
                hasDoubleTap = item.hasDoubleTap,
                ownsLeft = item.actionFor(IconGesture.LEFT) != IconAction.None,
                ownsRight = item.actionFor(IconGesture.RIGHT) != IconAction.None,
                onGesture = { g ->
                    // Uygulamaya yukarı kaydırma atanmamışsa kısayolları gösteriyor (kullanıcı
                    // 2026-12-14: "yukarı kaydırınca kısayolları görmek istiyorum"); menünün
                    // başında kısayollar var.
                    // Yalnız ayar açıksa: basılı tutarken parmak biraz yukarı kayınca da bu yol
                    // çalışıp istenmeyen öneriler çıkıyordu (kullanıcı 2026-12-20).
                    if (g == IconGesture.UP && item.isApp && item.actionFor(g) == IconAction.None && shortcutsInMenu) {
                        menu = true
                    } else {
                        run(g)
                    }
                },
                onLift = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    lifted = true
                    drag = Offset.Zero
                    // Menü kalkış anında açılıyor (kısayol panelindeki gibi); simge
                    // gerçekten götürülürse kapanıyor.
                    menu = true
                    with(density) { liftAt(leftNow.dp.toPx(), topNow.dp.toPx()) }
                },
                onDrag = {
                    drag += it
                    if (menu && drag.getDistance() > menuCancelPx) menu = false
                    with(density) { dragAt(leftNow.dp.toPx() + drag.x, topNow.dp.toPx() + drag.y) }
                },
                onDrop = { moved ->
                    if (!moved) onStay()
                    // Menüyü kapatmayan küçük oynatma da yer değiştiriyor: yoksa simgeyi komşusuna
                    // birkaç milim yaklaştırmak hiç tutmuyor, simge eski yerine dönüyordu
                    // (kullanıcı 2026-12-14: "yan yana getiremiyorum, biraz uzakta kalıyor").
                    if (!moved && drag.getDistance() > nudgePx) {
                        with(density) { dropAt(leftNow.dp.toPx() + drag.x, topNow.dp.toPx() + drag.y) }
                    }
                    if (moved) {
                        menu = false
                        with(density) { dropAt(leftNow.dp.toPx() + drag.x, topNow.dp.toPx() + drag.y) }
                    }
                    lifted = false
                    drag = Offset.Zero
                },
                // İptal bırakma değil: simge yerinde kalıyor, Kaldır alanının üstünde olsa da gitmiyor.
                onCancel = {
                    menu = false
                    onStay()
                    lifted = false
                    drag = Offset.Zero
                },
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        IconFace(item, label, iconDp, labels, cellW, highlighted, labelOf)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            // Uygulamanın önerdiği kısayollar basılı tutunca yalnız ayar açıksa; yukarı kaydırınca hep
            // (kullanıcı 2026-12-15: "saçma sapan öneriler, seçenekli olsun").
            if (item.isApp && shortcutsInMenu) AppShortcutMenuItems(item.pkg) { menu = false }
            run {
                DropdownMenuItem(
                    text = { Text("Hareketleri düzenle") },
                    leadingIcon = { Icon(MerkezIcons.Gestures, null) },
                    onClick = {
                        menu = false
                        onEdit()
                    },
                )
            }
            // Kişi: WhatsApp'ı rehber kaydı yerine numarayla açmak (kullanıcı 2026-12-22: Samsung'da
            // rehber satırı başka kişiye gidiyordu). Seçince hemen açılıyor ve bu kişi için
            // hatırlanıyor; dokunuş ve hareketler de numarayla açıyor. Geri almak aynı yerden.
            item.contact?.let { c ->
                val byNumber = remember(c.itemId, menu) { ContactLinks.byNumber(context, c.itemId) }
                DropdownMenuItem(
                    text = { Text(if (byNumber) "WhatsApp'ı rehberle aç" else "WhatsApp'ı numarayla aç") },
                    leadingIcon = { Icon(MerkezIcons.Chat, null) },
                    onClick = {
                        menu = false
                        ContactLinks.setByNumber(context, c.itemId, !byNumber)
                        if (!byNumber) LauncherPlatform.whatsApp(context, c.number, c)
                    },
                )
            }
            if (item.isFolder) {
                DropdownMenuItem(
                    text = { Text("Klasörü dağıt") },
                    leadingIcon = { Icon(MerkezIcons.Edit, null) },
                    onClick = {
                        menu = false
                        LauncherIconFiles.deleteUnused(context, LauncherStore.dissolve(item.pkg))
                    },
                )
            }
            run {
                DropdownMenuItem(
                    text = { Text("Adını değiştir") },
                    leadingIcon = { Icon(MerkezIcons.TextSize, null) },
                    onClick = {
                        menu = false
                        renaming = true
                    },
                )
            }
            // Özel simgeler kapalıyken seçilen simge çizilmiyor; kısayolda ise hep çiziliyor.
            if (customIconsOn || item.isShortcut) {
                DropdownMenuItem(
                    text = { Text("Simgeyi değiştir") },
                    leadingIcon = { Icon(MerkezIcons.Image, null) },
                    onClick = {
                        menu = false
                        changingIcon = true
                    },
                )
            }
            if (item.isApp) {
                DropdownMenuItem(
                    text = { Text("Uygulama bilgisi") },
                    leadingIcon = { Icon(MerkezIcons.Info, null) },
                    onClick = {
                        menu = false
                        LauncherPlatform.appInfo(context, item.pkg)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Hassas taşı") },
                leadingIcon = { Icon(MerkezIcons.DragHandle, null) },
                onClick = {
                    menu = false
                    onNudge()
                },
            )
            DropdownMenuItem(
                text = { Text("Kaldır") },
                leadingIcon = { Icon(MerkezIcons.Trash, null) },
                onClick = {
                    menu = false
                    onRemove()?.let { removed ->
                        snackbar.showUndo(
                            "$label kaldırıldı",
                            onUndo = { LauncherStore.restore(removed) },
                            onExpire = { LauncherIconFiles.deleteUnused(context, removed.icon) },
                        )
                    }
                },
            )
            // "Uygulamayı kaldır" ana sayfada yok, çekmecenin menüsünde (kullanıcı 2026-12-15:
            // "onun yeri burası değil"); burada yanlışlıkla basılıp uygulama silinmesin.
        }
        if (changingIcon) {
            ChangeIconSheet(item.pkg, onDismiss = { changingIcon = false })
        }
        if (renaming) {
            // Kutu verilen adla açılıyor; asıl ad yalnız yer tutucu, silince ona dönülsün diye.
            var text by remember { mutableStateOf(item.name) }
            MerkezConfirmDialog(
                title = "Adını değiştir",
                confirmLabel = "Kaydet",
                onDismiss = { renaming = false },
                onConfirm = {
                    LauncherStore.rename(item.pkg, text)
                    renaming = false
                },
            ) {
                MerkezTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = "Ad",
                    placeholder = originalLabel,
                )
            }
        }
    }
}

/** Klasör simgesi: yarı saydam karede ilk dört öğe 2x2; içini açmadan ne olduğu görünsün. */
@Composable
private fun FolderIcon(folder: HomeItem, sizeDp: Int, labelOf: (HomeItem) -> String) {
    // %85 bu kez simgelerden küçük kaldı (kullanıcı 2026-12-14: "normal simgelere göre biraz
    // küçük"); uygulama simgesinin görünen gövdesine denk %95. Hücre aynı, kutu ortada.
    val box = (sizeDp * 0.95f).roundToInt().coerceAtLeast(1)
    val pad = (box * 0.1f).toInt()
    val gap = (box * 0.06f).toInt()
    val mini = ((box - 2 * pad - gap) / 2).coerceAtLeast(1)
    Box(Modifier.size(sizeDp.dp), contentAlignment = Alignment.Center) {
    Box(
        Modifier
            .size(box.dp)
            .clip(RoundedCornerShape(box.dp * 0.28f))
            .background(Color.White.copy(alpha = 0.28f))
            .padding(pad.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(gap.dp)) {
            folder.children.take(4).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                    row.forEach { child ->
                        ItemPicture(child, mini)
                    }
                }
            }
        }
    }
}
}

/** Duvar kâğıdı açık da olabilir; gölge yazıyı her zeminde okunur tutuyor. */
private val HomeLabelStyle = TextStyle(
    color = Color.White,
    fontSize = 11.sp,
    lineHeight = 13.sp,
    shadow = Shadow(color = Color.Black.copy(alpha = 0.7f), offset = Offset(0f, 1f), blurRadius = 4f),
)

/** Hücre boyu, adların o anki yazı ölçeğindeki iki satırına göre. */
@Composable
private fun homeCellHeight(iconDp: Int, labels: Boolean): Int {
    val line = with(LocalDensity.current) { HomeLabelStyle.lineHeight.toDp().value }
    return HomeLayout.cellHeight(iconDp, labels, HomeLayout.labelDp(line))
}

/** Klasör dışındaki öğenin resmi: özel simge verilmiş kişide o, yoksa kişinin fotoğrafı. Klasörün içinde de aynısı. */
@Composable
internal fun ItemPicture(item: HomeItem, sizeDp: Int) {
    val customs by LauncherStore.customIcons.collectAsState()
    val customOn by LauncherStore.customIconsOn.collectAsState()
    val contact = item.contact
    if (contact != null && !(customOn && customs.containsKey(item.pkg))) ContactAvatar(contact, sizeDp) else AppIcon(item.pkg, sizeDp)
}

@Composable
internal fun AppIcon(pkg: String, sizeDp: Int) {
    val icon = LauncherPlatform.rememberIcon(pkg)
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = Modifier.size(sizeDp.dp))
    } else {
        Box(
            Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(sizeDp.dp / 4))
                .background(Color.White.copy(alpha = 0.25f)),
        )
    }
}

/** Hareket türleri; numara/adres isteyenler ayrıca yazdırılıyor. */
private enum class ActionKind(val label: String) {
    NONE("Hiçbiri"),
    APP("Uygulama aç"),
    CALL("Ara"),
    WHATSAPP("WhatsApp"),
    // WhatsApp grubu ve öteki uygulama kısayolları (kullanıcı 2026-12-20).
    SHORTCUT("Kısayol (WhatsApp grubu)"),
    WEB("Bağlantı"),
}

private fun describe(action: IconAction, labelOf: (String) -> String): String = when (action) {
    IconAction.None -> "Hiçbiri"
    is IconAction.App -> labelOf(action.pkg)
    is IconAction.Call -> "Ara · " + action.number
    is IconAction.WhatsApp -> "WhatsApp · " + action.number
    is IconAction.Web -> action.url
}

@Composable
private fun GestureEditorSheet(item: HomeItem, title: String, appLabelOf: (String) -> String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // Harekete atanan kısayolun ana sayfada simgesi yok; adı sabitlenirken saklanan.
    val labelOf = { id: String ->
        if (id.startsWith(PinnedShortcuts.PREFIX)) PinnedShortcuts.label(context, id) ?: "Kısayol" else appLabelOf(id)
    }
    var shortcuts by remember { mutableStateOf<List<GestureShortcut>?>(null) }
    var gesture by remember { mutableStateOf<IconGesture?>(null) }
    var kind by remember { mutableStateOf<ActionKind?>(null) }
    var pickerApps by remember { mutableStateOf<List<PickerApp>?>(null) }
    val scope = rememberCoroutineScope()
    MerkezSheet(onDismiss = onDismiss, title = title, edgeToEdge = true) {
        // Klasörün tek dokunuşu klasörü açıyor; değiştirilemiyor.
        IconGesture.entries.filter { !(item.isFolder && it == IconGesture.TAP) }.forEach { g ->
            SettingsNavRow(
                title = g.label,
                value = describe(item.actionFor(g), labelOf),
                onClick = { gesture = g },
            )
        }
        Spacer(Modifier.size(MerkezSpacing.sm))
    }
    val g = gesture
    if (g != null && kind == null) {
        MerkezChoiceSheet(
            title = g.label,
            choices = ActionKind.entries.map { Choice(it, it.label) },
            selected = when (item.actionFor(g)) {
                IconAction.None -> ActionKind.NONE
                is IconAction.App -> if ((item.actionFor(g) as IconAction.App).pkg.startsWith(PinnedShortcuts.PREFIX)) ActionKind.SHORTCUT else ActionKind.APP
                is IconAction.Call -> ActionKind.CALL
                is IconAction.WhatsApp -> ActionKind.WHATSAPP
                is IconAction.Web -> ActionKind.WEB
            },
            onSelect = { chosen ->
                if (chosen == ActionKind.NONE) {
                    LauncherStore.setAction(item.pkg, g, IconAction.None)
                    gesture = null
                } else {
                    kind = chosen
                    if (chosen == ActionKind.APP) scope.launch { pickerApps = loadPickerApps(context) }
                    if (chosen == ActionKind.SHORTCUT) {
                        shortcuts = null
                        scope.launch {
                            val apps = LauncherPlatform.apps(context)
                            shortcuts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching { gestureShortcuts(context, apps) }.getOrDefault(emptyList())
                            }
                        }
                    }
                }
            },
            // Pencere kapanış haberi seçimden ÖNCE geliyor (MerkezSheet önce
            // kapatıp sonra seçimi bildiriyor). Hemen temizlenince seçilen tür
            // kayboluyor, uygulama seçici / numara kutusu hiç açılmıyordu.
            // Bir sonraki tura bırakılıyor: o zamana kadar seçim yerleşmiş oluyor.
            onDismiss = { scope.launch { if (kind == null) gesture = null } },
        )
    }
    val k = kind
    if (g != null && k == ActionKind.SHORTCUT) {
        val list = shortcuts
        val close = {
            kind = null
            gesture = null
        }
        if (list != null && list.isEmpty()) {
            // Kısayolları yalnız varsayılan ana ekran okuyabiliyor.
            LaunchedEffect(Unit) {
                android.widget.Toast.makeText(context, "Kısayol bulunamadı; MyUygulama varsayılan ana ekran olmalı", android.widget.Toast.LENGTH_LONG).show()
                close()
            }
        } else {
            GestureShortcutSheet(
                title = g.label,
                shortcuts = list,
                onPick = { chosen ->
                    pinForGesture(context, chosen.shortcut)?.let { id -> LauncherStore.setAction(item.pkg, g, IconAction.App(id)) }
                },
                onDismiss = close,
            )
        }
    } else if (g != null && k == ActionKind.APP) {
        AppPickerSheet(
            title = g.label,
            apps = pickerApps,
            onDismiss = {
                kind = null
                gesture = null
            },
            onPick = { app -> LauncherStore.setAction(item.pkg, g, IconAction.App(app.id)) },
        )
    } else if (g != null && k != null && k != ActionKind.NONE) {
        val current = item.actionFor(g)
        var text by remember(g, k) {
            mutableStateOf(
                when (current) {
                    is IconAction.Call -> if (k == ActionKind.CALL) current.number else ""
                    is IconAction.WhatsApp -> if (k == ActionKind.WHATSAPP) current.number else ""
                    is IconAction.Web -> if (k == ActionKind.WEB) current.url else ""
                    else -> ""
                }.ifEmpty {
                    // Kişi kısayolunda arama/WhatsApp kutusu kişinin numarasıyla dolu gelsin.
                    if (k == ActionKind.WEB) "" else item.contact?.number.orEmpty()
                },
            )
        }
        val close = {
            kind = null
            gesture = null
        }
        MerkezConfirmDialog(
            title = g.label + " · " + k.label,
            confirmLabel = "Kaydet",
            confirmEnabled = text.isNotBlank(),
            onDismiss = close,
            onConfirm = {
                val value = text.trim()
                LauncherStore.setAction(
                    item.pkg,
                    g,
                    when (k) {
                        ActionKind.CALL -> IconAction.Call(value)
                        ActionKind.WHATSAPP -> IconAction.WhatsApp(value)
                        else -> IconAction.Web(value)
                    },
                )
                close()
            },
        ) {
            MerkezTextField(
                value = text,
                onValueChange = { text = it },
                label = if (k == ActionKind.WEB) "Adres" else "Numara",
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (k == ActionKind.WEB) KeyboardType.Uri else KeyboardType.Phone,
                ),
            )
        }
    }
}

/** Harekete atanacak kısayol; [shortcuts] null iken (okunuyor) halka dönüyor, pencere beklemeden açılıyor. */
@Composable
private fun GestureShortcutSheet(
    title: String,
    shortcuts: List<GestureShortcut>?,
    onPick: (GestureShortcut) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    MerkezSheet(onDismiss = onDismiss, title = title, edgeToEdge = true, scrollable = false) {
        val close = rememberCloseSheet()
        if (shortcuts == null) {
            Box(Modifier.fillMaxWidth().padding(MerkezSpacing.xl), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            if (shortcuts.size > 12) {
                MerkezSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "Ara",
                    modifier = Modifier.padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs),
                )
            }
            val needle = MerkezFormat.fold(query.trim())
            val shown = remember(shortcuts, needle) {
                shortcuts.filter { needle.isEmpty() || MerkezFormat.fold(it.label + " · " + it.appLabel).contains(needle) }
            }
            LazyColumn(Modifier.fillMaxWidth()) {
                items(shown) { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = MerkezSizes.rowOneLine)
                            .clickable(role = Role.Button) { close { onPick(s) } }
                            .padding(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
                    ) {
                        val icon = s.shortcut.icon
                        if (icon != null) Image(icon, null, Modifier.size(32.dp)) else Spacer(Modifier.size(32.dp))
                        Text(s.label + " · " + s.appLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Sürüklenen simge ve kalkıştaki parmak payı (ekran pikseli): parmak simgenin neresinden tuttuysa orada kalsın. */
/** Taşınan widget: kalktığı sayfa, parmağın köşeye uzaklığı, o anki sayfa köşesi, boy (dp). */
private data class WidgetGhost(val page: Int, val grab: Offset, val area: Offset, val wDp: Int, val hDp: Int)

private data class DragGhost(val item: HomeItem, val label: String, val grab: Offset, val area: Offset)

/** Sayfa ile görüntü aynı çizimi kullanıyor; kalkınca simge değişmiş gibi görünmesin. */
@Composable
private fun IconFace(
    item: HomeItem,
    label: String,
    iconDp: Int,
    labels: Boolean,
    cellW: Int,
    highlighted: Boolean,
    labelOf: (HomeItem) -> String,
) {
        Column(
            Modifier.padding(top = HomeLayout.CELL_PAD.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                if (highlighted) {
                    Modifier.border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(iconDp.dp * 0.28f))
                } else {
                    Modifier
                },
            ) {
                // Kişi ve klasöre de özel simge verilebiliyor (kullanıcı 2026-12-14); varsa önce o.
                val customs by LauncherStore.customIcons.collectAsState()
                val customOn by LauncherStore.customIconsOn.collectAsState()
                if (item.isFolder && !(customOn && customs.containsKey(item.pkg))) {
                    FolderIcon(item, iconDp, labelOf)
                } else {
                    ItemPicture(item, iconDp)
                }
                val badge = DoubleTapBadge.of(item)
                if (badge != DoubleTapBadge.None) {
                    BadgeView(badge, iconDp, Modifier.align(Alignment.BottomStart))
                }
            }
            if (labels) {
                Text(
                    label,
                    modifier = Modifier.width(cellW.dp).padding(top = 2.dp, start = 2.dp, end = 2.dp),
                    style = HomeLabelStyle,
                    maxLines = 2,
                    // Üç nokta yok, sığdığı kadar (kullanıcı 2026-12-14).
                    overflow = TextOverflow.Clip,
                    textAlign = TextAlign.Center,
                )
            }
        }
}

@Composable
private fun DragGhostView(
    ghost: DragGhost,
    iconDp: Int,
    labels: Boolean,
    labelOf: (HomeItem) -> String,
    topLeft: () -> Offset,
) {
    val cellW = HomeLayout.cellWidth(iconDp)
    val cellH = homeCellHeight(iconDp, labels)
    Box(
        Modifier
            .offset { topLeft().let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
            .size(cellW.dp, cellH.dp)
            .graphicsLayer {
                scaleX = 1.12f
                scaleY = 1.12f
                alpha = 0.9f
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        IconFace(ghost.item, ghost.label, iconDp, labels, cellW, false, labelOf)
    }
}

/** Sağdaki sayfaların bulanıklığı, çekmecenin tam bulanıklığına göre oran. */
private const val SAYFA_BULANIKLIK = 0.6f

/**
 * Hassas taşıma tuşları: her basış 1 dp, basılı tutunca hızlanarak sürüyor.
 * Parmakla taşımada simge parmağın altında kalıyor, son milimetre tutmuyordu.
 */
@Composable
private fun NudgePad(modifier: Modifier, onMove: (dx: Int, dy: Int) -> Unit, onDone: () -> Unit) {
    BackHandler { onDone() }
    val move by rememberUpdatedState(onMove)
    @Composable
    fun Key(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, dx: Int, dy: Int) {
        Box(
            Modifier
                .size(56.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color.White.copy(alpha = 0.18f))
                // Basılı tutmayı kendisi dinlediği için ekran okuyucuya düğme olduğu ayrıca söyleniyor.
                .semantics {
                    role = Role.Button
                    contentDescription = label
                    onClick {
                        move(dx, dy)
                        true
                    }
                }
                .pointerInput(dx, dy) {
                    awaitEachGesture {
                        awaitFirstDown()
                        move(dx, dy)
                        // Basılı tutunca önce kısa bekleme, sonra gittikçe hızlanan tekrar.
                        var wait = 350L
                        var held = true
                        while (held) {
                            held = withTimeoutOrNull(wait) {
                                while (true) {
                                    val e = awaitPointerEvent()
                                    if (e.changes.none { it.pressed }) return@withTimeoutOrNull false
                                }
                                @Suppress("UNREACHABLE_CODE")
                                false
                            } ?: true
                            if (held) {
                                move(dx, dy)
                                wait = (wait * 0.7f).toLong().coerceAtLeast(40L)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
    // Pencere tutamağından sürükleniyor (kullanıcı 2026-12-15: "taşıyacağım simgenin üzerine
    // denk geldi, göremiyorum").
    var shift by remember { mutableStateOf(Offset.Zero) }
    Column(
        modifier
            .offset { IntOffset(shift.x.roundToInt(), shift.y.roundToInt()) }
            .padding(vertical = 24.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xE626282D))
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(width = 120.dp, height = 28.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, amount ->
                        change.consume()
                        shift += amount
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.5f)))
        }
        Key(MerkezIcons.ArrowUp, "Yukarı", 0, -1)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Key(MerkezIcons.ArrowLeft, "Sola", -1, 0)
            Box(
                Modifier
                    .size(56.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Color.White)
                    .clickable { onDone() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(MerkezIcons.Check, "Tamam", tint = Color.Black, modifier = Modifier.size(28.dp))
            }
            Key(MerkezIcons.ArrowRight, "Sağa", 1, 0)
        }
        Key(MerkezIcons.ArrowDown, "Aşağı", 0, 1)
    }
}
