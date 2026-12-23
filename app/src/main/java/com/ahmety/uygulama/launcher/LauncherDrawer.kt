package com.ahmety.uygulama.launcher

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmety.uygulama.core.designsystem.MerkezButton
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import java.text.Collator
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/*
 * Uygulama listesi ve arama (kullanıcı 2026-12-14): duvar kâğıdı üstünde
 * koyu zemin, açık yazı — tema açıkken yazılar siyah kalıp okunmuyordu.
 * Liste yerine kartlar, harf başlıkları ve başparmağa yakın, ekranın alt
 * yarısında duran harf çubuğu.
 */

// Duvar kâğıdı arkada görünsün diye opak değil (kullanıcı 2026-12-14: çekmece simsiyahtı);
// üst hafif, alt daha koyu ki kartlar ve harf çubuğu okunur kalsın.
internal val Zemin = Color(0x8C101114)
// Kişi seçici ana sayfanın üstüne geçişsiz açılıyor, arkası gizlenmiyor; okunurluk için opak kalıyor.
internal val ZeminOpak = Color(0xF2101114)
internal val Kart = Color(0x59202328)
internal val Yazi = Color.White
internal val SolukYazi = Color.White.copy(alpha = 0.62f)
internal val Vurgu = Color(0xFFFFB59A)

/** Son sayfadan öteye çekişin çekmeceyi açıp açmayacağı; eşik küçük tutuldu ki yarım çekiş sayfayı bırakmasın. */
object DrawerPull {
    fun reached(pulledPx: Float, thresholdPx: Float): Boolean = pulledPx >= thresholdPx
}

/** Harf başlıklarına bölme; Android'e bağlı değil, bilgisayarda sınanıyor. */
object AppIndex {
    private val TR = Locale.forLanguageTag("tr")

    /** Türkçe sıralı uygulamalar ve her harfin ilk uygulaması. */
    fun <T> sections(items: List<T>, label: (T) -> String): List<Pair<String, List<T>>> {
        val collator = Collator.getInstance(TR).apply { strength = Collator.SECONDARY }
        val sorted = items.sortedWith { a, b -> collator.compare(label(a).trim(), label(b).trim()) }
        val out = LinkedHashMap<String, MutableList<T>>()
        sorted.forEach { item -> out.getOrPut(letterOf(label(item))) { mutableListOf() }.add(item) }
        return out.map { (k, v) -> k to v }
    }

    /** Baş harf Türkçe büyütülüyor ("i" → "İ"); harf değilse "#". */
    fun letterOf(label: String): String {
        val c = label.trim().firstOrNull() ?: return "#"
        return if (c.isLetter()) c.toString().uppercase(TR) else "#"
    }

    /** Harf kutusuna basınca gösterilecekler: yalnız o baş harfin bölümü, Türkçe sıralı. */
    fun <T> startingWith(items: List<T>, letter: String, label: (T) -> String): List<T> =
        sections(items, label).firstOrNull { it.first == letter }?.second.orEmpty()
}

@Composable
private fun DrawerIcon(pkg: String, sizeDp: Int) {
    val icon = LauncherPlatform.rememberIcon(pkg)
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = Modifier.size(sizeDp.dp))
    } else {
        Box(Modifier.size(sizeDp.dp).clip(RoundedCornerShape(sizeDp.dp / 4)).background(Kart))
    }
}

/** Gölge, açık duvar kâğıdında beyaz yazı kaybolmasın diye. */
private val YaziGolgesi = Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 1.5f), 4f)

/** Aramada hiçbir şey bulunmayınca; boş alan "hâlâ arıyor" sanılıyordu. */
@Composable
internal fun NoResult() {
    Text(
        "Sonuç yok",
        color = Yazi,
        style = TextStyle(shadow = YaziGolgesi),
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppCard(app: LauncherApp, onOpen: () -> Unit, onLong: (() -> Unit)?, selected: Boolean = false, iconDp: Int = LauncherStore.DEFAULT_DRAWER_ICON) {
    val haptic = LocalHapticFeedback.current
    // Kutu arka planı yok, simge doğrudan duvar kâğıdında; kırpma yalnız basınca çıkan dalga köşeli taşmasın diye.
    Column(
        Modifier
            .padding(horizontal = 2.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(if (selected) Modifier.border(2.dp, Vurgu, RoundedCornerShape(16.dp)) else Modifier)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onLong?.let { long ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        long()
                    }
                },
            )
            // Simgeler arası sık (kullanıcı 2026-12-15: "arasını kısalt").
            .padding(top = 6.dp, bottom = 4.dp, start = 2.dp, end = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DrawerIcon(app.pkg, iconDp)
        // Ad tek satır: her hücre aynı boyda kalsın, satırdaki simgeler kaymasın.
        // Taşan ad baştan başlayıp sığdığı yerde kesiliyor, üç nokta yok (kullanıcı 2026-12-14:
        // "ne kadar sığıyorsa o kadar"); ortalı kalsaydı iki ucundan kırpılırdı.
        var tasti by remember(app.label) { mutableStateOf(false) }
        Text(
            app.label,
            color = Yazi,
            style = TextStyle(shadow = YaziGolgesi),
            fontSize = 12.sp,
            lineHeight = 15.sp,
            // Tek satır: ikinci satıra taşan ad hizayı ve görünümü bozuyordu (kullanıcı 2026-12-14).
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            onTextLayout = { if (it.hasVisualOverflow) tasti = true },
            textAlign = if (tasti) TextAlign.Start else TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

@Composable
internal fun SearchBox(
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    focus: FocusRequester? = null,
    /** Klavyenin "Git" tuşu; verilmezse tuş yalnız klavyeyi kapatıyor. */
    onGo: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(Kart)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MerkezIcons.Search, contentDescription = null, tint = SolukYazi, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(color = Yazi, fontSize = 17.sp),
                cursorBrush = SolidColor(Vurgu),
                keyboardOptions = if (onGo != null) KeyboardOptions(imeAction = ImeAction.Go) else KeyboardOptions.Default,
                keyboardActions = KeyboardActions(onGo = { onGo?.invoke() }),
                modifier = Modifier
                    .weight(1f)
                    .let { if (focus != null) it.focusRequester(focus) else it },
            )
        }
        MerkezIconButton(onClick = onClose, modifier = Modifier.size(40.dp), tip = "Kapat") { Icon(MerkezIcons.Close, contentDescription = "Kapat", tint = Yazi) }
    }
}

@Composable
private fun DrawerTopBar(
    title: String,
    searching: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onGo: () -> Unit,
    onSearch: () -> Unit,
    onLetters: () -> Unit,
    onStore: (() -> Unit)?,
    onMenu: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(searching) {
        if (searching) {
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        if (searching) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Kart)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(MerkezIcons.Search, contentDescription = null, tint = SolukYazi, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = Yazi, fontSize = 17.sp),
                    cursorBrush = SolidColor(Vurgu),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onGo() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
            }
        } else {
            Text(
                title,
                color = Yazi,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            MerkezIconButton(onClick = onSearch, modifier = Modifier.size(40.dp), tip = "Ara") {
                Icon(MerkezIcons.Search, contentDescription = "Ara", tint = Yazi)
            }
        }
        MerkezIconButton(onClick = onLetters, modifier = Modifier.size(40.dp), tip = "Harfle ara") {
            Text("A–Z", color = Yazi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        if (onStore != null) {
            MerkezIconButton(onClick = onStore, modifier = Modifier.size(40.dp), tip = "Play Store") {
                Icon(StoreIcon, contentDescription = "Play Store", tint = Yazi)
            }
        }
        MerkezIconButton(onClick = onMenu, modifier = Modifier.size(40.dp), tip = "Çekmece menüsü") {
            Icon(MerkezIcons.MoreVert, contentDescription = "Çekmece menüsü", tint = Yazi)
        }
    }
}

/** Alışveriş çantası: Play Store'u açan düğme; çizgi simge dilinde (24 kutu, 1,8 çizgi). */
private val StoreIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "CekmeceMagaza",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = androidx.compose.ui.graphics.vector.PathParser()
            .parsePathString("M6 8H18L17.2 19.2A1.5 1.5 0 0 1 15.7 20.5H8.3A1.5 1.5 0 0 1 6.8 19.2Z M9 10V7A3 3 0 0 1 15 7V10")
            .toNodes(),
        stroke = androidx.compose.ui.graphics.SolidColor(Color.White),
        strokeLineWidth = 1.8f,
        strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
        strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    ).build()
}

/** Play Store'un açılış niyeti; telefonda yoksa null (düğme çıkmıyor). */
private fun storeIntent(context: android.content.Context): android.content.Intent? =
    context.packageManager.getLaunchIntentForPackage("com.android.vending")
        ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)

/** Bütün uygulamalar: kartlar, harf başlıkları, altta harf çubuğu. */
@Composable
internal fun AppDrawerCards(
    apps: List<LauncherApp>?,
    onClose: () -> Unit,
    onAdd: (String) -> Unit,
    onAddMany: ((List<String>) -> Unit)? = null,
) {
    val context = LocalContext.current
    // Seçim kipi ("Uygulama ekle"den gelindi): dokunuş açmıyor, işaretliyor; seçim sırası korunuyor ki simgeler o sırayla dizilsin.
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var lettersOpen by rememberSaveable { mutableStateOf(false) }
    var railLetter by remember { mutableStateOf<String?>(null) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    // İlk geri harfin listesini kapatıp ızgaraya döner, ikincisi ızgarayı kapatır;
    // çekmecenin kendi geri işleyicisinden sonra kurulduğu için önce bu çalışıyor.
    BackHandler(enabled = lettersOpen) { if (picked != null) picked = null else lettersOpen = false }
    // Arama açıkken ilk geri aramayı kapatıyor, çekmeceyi değil.
    BackHandler(enabled = searching && !lettersOpen) {
        query = ""
        searching = false
    }
    val categories = rememberAppCategories(apps)
    val selectedCategory by CategoryStore.selected.collectAsState()
    var categoryFor by remember { mutableStateOf<String?>(null) }
    val railOn by CategoryStore.railOn.collectAsState()
    val customs by CategoryStore.customs.collectAsState()
    val customOf by CategoryStore.customOf.collectAsState()
    val hiddenCats by CategoryStore.hidden.collectAsState()
    val selectedCustom by CategoryStore.selectedCustom.collectAsState()
    // Elle kategoriye alınan uygulama hazır kategorisinde sayılmıyor.
    val railCategories = remember(categories, railOn, customs, customOf, hiddenCats) {
        if (!railOn) {
            emptyList()
        } else {
            val builtin = categories.filterKeys { it !in customOf }.values
            CustomCategories.railKeys(builtin, hiddenCats, customs).mapNotNull { railEntry(it, customs) }
        }
    }
    var newCategoryFor by rememberSaveable { mutableStateOf<String?>(null) }
    var askNewCategory by rememberSaveable { mutableStateOf(false) }
    var removingCategory by remember { mutableStateOf<CustomCategory?>(null) }
    // Kaydedilen kategori boşaldıysa (uygulama kaldırıldı) Tümü'ne düşülsün, boş ekran kalmasın.
    val selectedKey = selectedCustom?.let { CustomCategories.KEY_PREFIX + it } ?: selectedCategory.name
    val categoryKey = if (railCategories.any { it.key == selectedKey }) selectedKey else AppCategory.ALL.name
    val category = AppCategory.entries.firstOrNull { it.name == categoryKey }
    val categoryTitle = railCategories.firstOrNull { it.key == categoryKey }?.title.orEmpty()
    // Boş yere basılı tutunca açılan menü (kullanıcı 2026-12-14: "sağ tuşa basmış gibi").
    var drawerMenuAt by remember { mutableStateOf<Offset?>(null) }
    var gridSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var drawerSettings by remember { mutableStateOf(false) }
    if (drawerSettings) DrawerSettingsSheet(onDismiss = { drawerSettings = false })
    val sections = remember(apps, query, categoryKey, categories, customOf) {
        val all = apps.orEmpty()
        when {
            query.isNotBlank() -> listOf("" to LauncherSearch.rank(all, query) { it.label })
            category == AppCategory.ALL -> AppIndex.sections(all) { it.label }
            // Kategoride harf başlığı yok: liste zaten kısa, başlıklar yalnız yer kaplıyor.
            // Gelen liste zaten Türkçe sırada; burada yeniden sıralamak Ç, Ö, Ş'yi sona atıyordu.
            category == null -> {
                val id = categoryKey.removePrefix(CustomCategories.KEY_PREFIX)
                listOf("" to all.filter { customOf[it.pkg] == id })
            }
            else -> listOf("" to all.filter { categories[it.pkg] == category && it.pkg !in customOf })
        }
    }
    // Her harfin ızgaradaki başlık sırası: harf çubuğu oraya atlıyor.
    val headerIndex = remember(sections) {
        var i = 0
        sections.associate { (letter, list) -> (letter to i).also { i += 1 + list.size } }
    }
    val grid = rememberLazyGridState()
    // Izgara tek durum tutuyor: kaydırılmışken arama yazılınca ya da kategori değişince
    // yeni liste ortasından açılıyor, en iyi sonuçlar yukarıda gizli kalıyordu.
    val gridContent = query to categoryKey
    val shownContent = remember { arrayOf(gridContent) }
    LaunchedEffect(gridContent) {
        if (shownContent[0] != gridContent) {
            shownContent[0] = gridContent
            grid.requestScrollToItem(0)
        }
    }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val look by LauncherStore.state.collectAsState()
    val open = { pkg: String ->
        LauncherPlatform.run(context, IconAction.App(pkg))
        onClose()
    }
    // Seçim kipinde her yerde (ızgara, harf listesi, klavyenin Git'i) dokunuş işaretliyor.
    val tap = if (onAddMany != null) {
        { pkg: String -> chosen = if (pkg in chosen) chosen - pkg else chosen + pkg }
    } else {
        open
    }
    // Zemin şeffaf: arkada siyah perde değil, pencere bulanıklığı var (ArkaBulaniklik); yazı gölgesi okunurluğu taşıyor.
    Box(Modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        // Simgeler alttan diziliyor, en çok ekranın ortasının biraz üstüne kadar çıkıyor; üst
        // çubuk simgelerin hemen üstünde, fazlası bu alanın içinde kayıyor (kullanıcı 2026-12-19).
        // Ararken klavye alanı zaten küçültüyor, yarısı iki satıra iniyordu: o sırada %85.
        val gridMax = maxHeight * if (query.isNotBlank()) 0.85f else 0.5f
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
            // Smart Launcher'daki gibi üst çubuk (kullanıcı 2026-12-18): solda kategori adı,
            // sağda arama, A–Z, Play Store, üç nokta. Alttaki arama kutusu ve × kalktı;
            // çekmece geri hareketiyle ya da aşağı çekilerek kapanıyor.
            val store = remember { storeIntent(context) }
            DrawerTopBar(
                title = if (category != AppCategory.ALL) categoryTitle else "",
                searching = searching,
                query = query,
                onQuery = { query = it },
                onGo = {
                    val first = if (query.isBlank()) null else sections.firstOrNull()?.second?.firstOrNull()
                    // Açılacak bir şey yoksa tuş boşa gitmesin, eskisi gibi klavyeyi kapatsın.
                    if (first != null) tap(first.pkg) else keyboard?.hide()
                },
                onSearch = { searching = true },
                onLetters = { lettersOpen = true; picked = null },
                onStore = store?.let { intent -> { runCatching { context.startActivity(intent) }; onClose() } },
                // Menü ızgaranın sağ üstünde, düğmenin hemen altında açılıyor.
                onMenu = { drawerMenuAt = Offset(gridSize.width.toFloat(), 0f) },
            )
            // Ağırlık: alttaki şerit ve "Ekle" düğmesi yerini önce alsın, ızgara kalanla yetinsin.
            Box(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = gridMax).onSizeChanged { gridSize = it }) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(look.drawerColumns),
                state = grid,
                // Liste ekrandan kısaysa (kategoride çoğu zaman) uygulamalar alta, başparmağın
                // yetiştiği yere diziliyor (kullanıcı 2026-12-14: "tek elle kullanım").
                verticalArrangement = Arrangement.Bottom,
                // Kartın kendi basılı tutuşu dokunuşu üstleniyor; bu yalnız kartların dışında
                // (boşluk, başlık, listenin altı) çalışıyor. Kaydırma bozulmasın diye ızgaranın
                // dışında, kaydırma kendi işini bitirdikten sonra okunuyor.
                modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
                    detectTapGestures(onLongPress = { drawerMenuAt = it })
                },
                // Sağda harf çubuğuna yer.
                contentPadding = PaddingValues(start = 10.dp, end = 34.dp, bottom = 24.dp),
            ) {
                if (query.isNotBlank() && apps != null && sections.all { it.second.isEmpty() }) {
                    item(key = "yok", span = { GridItemSpan(maxLineSpan) }) { NoResult() }
                }
                sections.forEach { (letter, list) ->
                    item(key = "h$letter", span = { GridItemSpan(maxLineSpan) }) {
                        if (letter.isNotEmpty()) {
                            Text(
                                letter,
                                color = Vurgu,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp),
                            )
                        }
                    }
                    list.forEach { app ->
                        item(key = app.pkg) {
                            // Menü kartın kendi kutusunda: açıldığı yer basılan kartın hemen altı olsun.
                            Box {
                                if (onAddMany != null) {
                                    AppCard(
                                        app,
                                        onOpen = { tap(app.pkg) },
                                        onLong = null,
                                        selected = app.pkg in chosen,
                                        iconDp = look.drawerIconDp,
                                    )
                                } else {
                                    AppCard(app, onOpen = { open(app.pkg) }, onLong = { menuFor = app.pkg }, iconDp = look.drawerIconDp)
                                }
                                DropdownMenu(expanded = menuFor == app.pkg, onDismissRequest = { menuFor = null }) {
                                    DropdownMenuItem(text = { Text("Ana ekrana ekle") }, onClick = {
                                        menuFor = null
                                        onAdd(app.pkg)
                                    })
                                    DropdownMenuItem(text = { Text("Gizle") }, onClick = {
                                        menuFor = null
                                        LauncherStore.setHidden(app.pkg, true)
                                    })
                                    DropdownMenuItem(text = { Text("Uygulama bilgisi") }, onClick = {
                                        menuFor = null
                                        LauncherPlatform.appInfo(context, app.pkg)
                                    })
                                    DropdownMenuItem(text = { Text("Kategoriyi değiştir") }, onClick = {
                                        menuFor = null
                                        categoryFor = app.pkg
                                    })
                                    // Kaldırma çekmecede (kullanıcı 2026-12-15), ana sayfada değil.
                                    DropdownMenuItem(text = { Text("Uygulamayı kaldır") }, onClick = {
                                        menuFor = null
                                        LauncherPlatform.uninstall(context, app.pkg)
                                    })
                                }
                            }
                        }
                    }
                }
            }
                drawerMenuAt?.let { at ->
                    Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }) {
                        DropdownMenu(expanded = true, onDismissRequest = { drawerMenuAt = null }) {
                            DropdownMenuItem(
                                text = { Text("Çekmece ayarları") },
                                leadingIcon = { Icon(MerkezIcons.Settings, null) },
                                onClick = {
                                    drawerMenuAt = null
                                    drawerSettings = true
                                },
                            )
                            if (railOn && category != AppCategory.ALL) {
                                DropdownMenuItem(
                                    text = { Text("Bütün uygulamalar") },
                                    leadingIcon = { Icon(MerkezIcons.Apps, null) },
                                    onClick = {
                                        drawerMenuAt = null
                                        CategoryStore.select(AppCategory.ALL)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Kategori ekle") },
                                leadingIcon = { Icon(MerkezIcons.Add, null) },
                                onClick = {
                                    drawerMenuAt = null
                                    askNewCategory = true
                                },
                            )
                            // Seçili elle açılmış kategori buradan da kaldırılabiliyor.
                            if (category == null) {
                                DropdownMenuItem(
                                    text = { Text("\"$categoryTitle\" kategorisini kaldır") },
                                    leadingIcon = { Icon(MerkezIcons.Trash, null) },
                                    onClick = {
                                        drawerMenuAt = null
                                        val id = categoryKey.removePrefix(CustomCategories.KEY_PREFIX)
                                        removingCategory = customs.firstOrNull { it.id == id }
                                    },
                                )
                            } else if (category != AppCategory.ALL) {
                                DropdownMenuItem(
                                    text = { Text("\"$categoryTitle\" şeritten kaldır") },
                                    leadingIcon = { Icon(MerkezIcons.EyeOff, null) },
                                    onClick = {
                                        drawerMenuAt = null
                                        CategoryStore.setHidden(category, true)
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (query.isBlank() && railCategories.size >= 2) {
                CategoryRail(railCategories, categoryKey) { e ->
                    if (e.key.startsWith(CustomCategories.KEY_PREFIX)) {
                        CategoryStore.selectCustom(e.key.removePrefix(CustomCategories.KEY_PREFIX))
                    } else {
                        AppCategory.entries.firstOrNull { it.name == e.key }?.let { CategoryStore.select(it) }
                    }
                }
            }
            if (onAddMany != null && chosen.isNotEmpty()) {
                MerkezButton(
                    onClick = { onAddMany(chosen) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) { Text("Ekle (${chosen.size})") }
            }
        }
        }
        categoryFor?.let { pkg ->
            CategoryPickerDialog(
                current = categories[pkg],
                onPick = { CategoryStore.assign(pkg, it); categoryFor = null },
                onDismiss = { categoryFor = null },
                customs = customs,
                currentCustom = customOf[pkg],
                onPickCustom = { CategoryStore.assignCustom(pkg, it); categoryFor = null },
                onNew = {
                    newCategoryFor = pkg
                    categoryFor = null
                    askNewCategory = true
                },
            )
        }
        if (askNewCategory) {
            CategoryNameDialog(
                onDone = { name ->
                    val id = CategoryStore.addCustom(name)
                    // Uygulamanın menüsünden açıldıysa uygulama yeni kategoriye geçiyor.
                    val pkg = newCategoryFor
                    if (id != null && pkg != null) CategoryStore.assignCustom(pkg, id)
                    // Menüden eklendiyse şerit açılıyor: kapalıyken yeni kategori hiçbir yerde görünmüyordu.
                    if (id != null && pkg == null && !railOn) CategoryStore.setRail(true)
                    if (id != null) CategoryStore.selectCustom(id)
                    askNewCategory = false
                    newCategoryFor = null
                },
                onDismiss = {
                    askNewCategory = false
                    newCategoryFor = null
                },
            )
        }
        removingCategory?.let { c -> RemoveCategoryDialog(c, onDismiss = { removingCategory = null }) }
        // Harf çubuğu açılışta yok, liste kaydırılmaya başlayınca beliriyor ve çekmece açık
        // kaldıkça duruyor (kullanıcı 2026-12-14: "ilk etapta göstermesin").
        var railShown by remember { mutableStateOf(false) }
        // Kategori şeridi alttayken harf çubuğu onun üstüne binmesin.
        val railBottom = if (railCategories.size >= 2) 72.dp else 16.dp
        LaunchedEffect(grid.isScrollInProgress) { if (grid.isScrollInProgress) railShown = true }
        androidx.compose.animation.AnimatedVisibility(
            visible = railShown && query.isBlank() && sections.size > 1,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                // Boy harf sayısına göre: harf başına 18 dp, ekranın %80'ini geçmiyor; az harfte
                // boşluk kalmasın (kullanıcı 2026-12-14: "durduk yere fazla boşluk var").
                .fillMaxHeight(0.5f)
                .wrapContentHeight(Alignment.Bottom)
                // Alttaki boşluk harflerin payından düşmesin diye ayrıca ekleniyor.
                .heightIn(max = (sections.size * 18).dp + railBottom)
                .padding(end = 2.dp, bottom = railBottom),
            enter = androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.fadeOut(),
        ) {
            LetterRail(
                letters = sections.map { it.first },
                onLetter = { letter -> headerIndex[letter]?.let { scope.launch { grid.scrollToItem(it) } } },
                onActive = { railLetter = it },
                modifier = Modifier.fillMaxHeight(),
            )
        }
        // Başparmak sağdaki çubuktayken harf yanda parmağın altında kalıyordu (kullanıcı 2026-12-14):
        // yatayda tam ortada, dikeyde ekranın ~%40'ında duruyor.
        railLetter?.let { shown ->
            Box(
                Modifier
                    .align(BiasAlignment(0f, -0.2f))
                    .size(80.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xE626282D)),
                contentAlignment = Alignment.Center,
            ) {
                Text(shown, color = Vurgu, fontSize = 38.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (lettersOpen) {
            LetterPad(
                apps = apps.orEmpty(),
                picked = picked,
                onPick = { picked = if (picked == it) null else it },
                onEmpty = { if (picked != null) picked = null else lettersOpen = false },
                onOpen = tap,
                chosen = chosen,
            )
        }
    }
}

/**
 * Harfle arama: ekranın altında klavye yerinde harf kutuları; yalnız uygulaması
 * olan harfler var, boş kutuya basıp hiçbir şey çıkmaması olmasın diye.
 * Seçilen harfin uygulamaları ızgaranın hemen üstünde, başparmağın yetiştiği yerde.
 */
@Composable
private fun LetterPad(
    apps: List<LauncherApp>,
    picked: String?,
    onPick: (String) -> Unit,
    onEmpty: () -> Unit,
    onOpen: (String) -> Unit,
    /** Seçim kipinde işaretlenenler; öbür kipte boş. */
    chosen: List<String> = emptyList(),
) {
    val letters = remember(apps) { AppIndex.sections(apps) { it.label }.map { it.first } }
    val shown = remember(apps, picked) { picked?.let { AppIndex.startingWith(apps, it) { a -> a.label } }.orEmpty() }
    val none = remember { MutableInteractionSource() }
    val look by LauncherStore.state.collectAsState()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Düz tek renk zemin: arkadaki simgeler harflerin arasından görünüp karışıyordu
            // (kullanıcı 2026-12-15: "arka plan tamamen tek renk gözüksün").
            .background(Color(0xFF14161A))
            // Boş yere dokunuş alttaki çekmeceye geçmesin; listeyi ya da ızgarayı kapatsın.
            .clickable(interactionSource = none, indication = null, onClick = onEmpty),
    ) {
        // Ekranın yarısını geçmiyor (kullanıcı 2026-12-18, Smart Launcher örneği): harf kutuları
        // altıda bir sütun, boyları satır sayısına göre; seçilen harfin uygulamaları üstünde.
        val padHeight = maxHeight * 0.5f
        val listMax = maxHeight * 0.35f
        val cols = 6
        val rows = ((letters.size + cols - 1) / cols).coerceAtLeast(1)
        val gap = 8.dp
        val keyH = minOf(56.dp, (padHeight - gap * (rows + 1)) / rows)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            if (shown.isNotEmpty()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(look.drawerColumns),
                    modifier = Modifier.fillMaxWidth().heightIn(max = listMax),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    shown.forEach { app ->
                        item(key = app.pkg) {
                            AppCard(app, onOpen = { onOpen(app.pkg) }, onLong = null, selected = app.pkg in chosen, iconDp = look.drawerIconDp)
                        }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                letters.chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { letter ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(keyH)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (letter == picked) Vurgu.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f))
                                    .clickable { onPick(letter) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(letter, color = Yazi, fontSize = 20.sp)
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/**
 * Harf çubuğu: ekranın alt yarısında, sağda — sağ elin başparmağı tepeye
 * uzanmadan bütün harflere yetişiyor. Parmak üstünde gezdikçe o harfe atlıyor,
 * solunda büyük harf baloncuğu görünüyor.
 */
@Composable
private fun LetterRail(
    letters: List<String>,
    onLetter: (String) -> Unit,
    onActive: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var active by remember { mutableStateOf<String?>(null) }
    // Büyük harf göstergesi çubuğun yanında değil ekranın ortasında çiziliyor; durum oraya bildiriliyor.
    LaunchedEffect(active) { onActive(active) }
    // Parmak çubuktayken çubuk ekrandan kalkarsa (liste değişti, arama doldu) son null hiç gitmiyordu.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onActive(null) } }
    BoxWithConstraints(modifier.width(30.dp)) {
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        fun pick(y: Float) {
            val i = ((y / heightPx) * letters.size).toInt().coerceIn(0, letters.lastIndex)
            val letter = letters[i]
            if (letter != active) {
                active = letter
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onLetter(letter)
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(15.dp))
                .background(if (active != null) Kart else Color.Transparent)
                .pointerInput(letters) {
                    // Sürükleme dokunuşu tükettiğinde (false) silinmiyor: gösterge sürüklemenin başında yanıp sönmesin.
                    detectTapGestures(onPress = { pick(it.y); if (tryAwaitRelease()) active = null })
                }
                .pointerInput(letters) {
                    detectDragGestures(
                        onDragStart = { pick(it.y) },
                        onDragEnd = { active = null },
                        onDragCancel = { active = null },
                        onDrag = { change, _ -> pick(change.position.y) },
                    )
                },
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Harfler çubuğa sığacak boyda: sabit 11 sp'de 0.55 boyunda K'den sonrası kesiliyordu.
            val perLetter = with(LocalDensity.current) { (heightPx / letters.size.coerceAtLeast(1)).toSp() }
            val size = minOf(12f, perLetter.value * 0.75f).sp
            letters.forEach { letter ->
                Text(
                    letter,
                    color = if (letter == active) Vurgu else SolukYazi,
                    fontSize = size,
                    lineHeight = size,
                    fontWeight = if (letter == active) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

/** Aşağı çekince açılan arama: uygulamalar kart, kişiler kart satırı. */
@Composable
internal fun SearchCards(apps: List<LauncherApp>, contactsAsked: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    // null: rehber henüz okunmadı.
    var contacts by remember { mutableStateOf<List<LauncherContact>?>(null) }
    var granted by remember { mutableStateOf(LauncherPlatform.hasContacts(context)) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val look by LauncherStore.state.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        keyboard?.show()
        // İzin yalnız ilk aramada bir kez soruluyor; reddedilirse yalnız uygulamalar.
        if (!granted && !contactsAsked) {
            LauncherStore.markContactsAsked()
            ask.launch(Manifest.permission.READ_CONTACTS)
        }
    }
    LaunchedEffect(granted) {
        if (granted) contacts = LauncherPlatform.contacts(context)
    }
    // Dört tam satır: sütun sayısı değişince son satır yarım kalmasın.
    val appHits = remember(apps, query, look.drawerColumns) {
        if (query.isBlank()) emptyList() else LauncherSearch.rank(apps, query) { it.label }.take(look.drawerColumns * 4)
    }
    val contactHits = remember(contacts, query) {
        val all = contacts.orEmpty()
        if (query.isBlank()) {
            emptyList()
        } else {
            val digits = LauncherSearch.digits(query)
            val byName = LauncherSearch.rank(all, query) { it.name }
            val byNumber = if (digits.length >= 3) all.filter { LauncherSearch.digits(it.number).contains(digits) } else emptyList()
            (byName + byNumber).distinct().take(30)
        }
    }
    val open = { action: IconAction ->
        LauncherPlatform.run(context, action)
        onClose()
    }
    val dismiss = {
        keyboard?.hide()
        onClose()
    }
    // Sonuç kartları kendi dokunuşlarını tüketiyor; buraya yalnız boş alana dokunuş ulaşır.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { dismiss() } }) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            SearchBox(
                query,
                { query = it },
                dismiss,
                focus,
                // Yalnız kişi çıktıysa klavye kapanıyor, liste görünüyor: kişiye dokunmak doğrudan
                // arıyor, klavye tuşu kendiliğinden telefon etmesin.
                onGo = {
                    val first = appHits.firstOrNull()
                    if (first != null) open(IconAction.App(first.pkg)) else keyboard?.hide()
                },
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(look.drawerColumns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                if (query.isNotBlank() && apps.isNotEmpty() && appHits.isEmpty() && contactHits.isEmpty() && (!granted || contacts != null)) {
                    item(key = "yok", span = { GridItemSpan(maxLineSpan) }) { NoResult() }
                }
                appHits.forEach { app ->
                    item(key = "a" + app.pkg) { AppCard(app, onOpen = { open(IconAction.App(app.pkg)) }, onLong = null, iconDp = look.drawerIconDp) }
                }
                contactHits.forEachIndexed { i, person ->
                    item(key = "k$i|${person.name}|${person.number}", span = { GridItemSpan(maxLineSpan) }) {
                        // Kullanıcı tek kişinin fazla yer kapladığını söyledi: satır 52 dp'ye
                        // sabit; düğmeler 48 dp, yan yana ikisinden yanlışına basılmasın.
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 3.dp, vertical = 2.dp)
                                .height(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Kart)
                                .clickable { open(IconAction.Call(person.number)) }
                                .padding(start = 8.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ContactAvatar(ContactShortcut(person.contactId, person.lookupKey, person.name, person.number), 36)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(person.name, color = Yazi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (person.number.isNotBlank()) {
                                    Text(person.number, color = SolukYazi, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            MerkezIconButton(onClick = { open(IconAction.Call(person.number)) }, modifier = Modifier.size(48.dp), tip = "Ara") {
                                Icon(MerkezIcons.Phone, contentDescription = "Ara", tint = Yazi)
                            }
                            MerkezIconButton(onClick = { open(IconAction.WhatsApp(person.number)) }, modifier = Modifier.size(48.dp), tip = "WhatsApp") {
                                WhatsAppGlyph(tint = Yazi)
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/**
 * WhatsApp düğmesinin simgesi: telefondaki WhatsApp'ın kendi simgesi (yoksa
 * Business'ınki). Düz konuşma balonu SMS sanılıyordu (kullanıcı 2026-12-14).
 * İkisi de kurulu değilse balon kalıyor.
 */
@Composable
internal fun WhatsAppGlyph(tint: Color = Color.Unspecified) {
    val wa = LauncherPlatform.rememberIcon("com.whatsapp", original = true)
    val biz = LauncherPlatform.rememberIcon("com.whatsapp.w4b", original = true)
    val icon = wa ?: biz
    if (icon != null) {
        Image(icon, contentDescription = "WhatsApp", modifier = Modifier.size(26.dp))
    } else {
        Icon(MerkezIcons.Chat, contentDescription = "WhatsApp", tint = tint)
    }
}

/**
 * Çekmece ve arama açıkken duvar kâğıdını bulanıklaştırır (kullanıcı 2026-12-14: "arka plan
 * değişmeyecek, sadece biraz bulanıklaşacak"). Pencere bulanıklığı Android 12'den beri var;
 * öncesinde ya da cihaz pencereler arası bulanıklığı kapattıysa (pil tasarrufu, geliştirici
 * ayarı) hiçbir şey yapılmaz, zemin şeffaf kalır. Oran lambda ile okunuyor: her karede
 * değişiyor, bütün ekranı yeniden oluşturmasın.
 */
@Composable
internal fun ArkaBulaniklik(oran: () -> Float) {
    val window = (LocalContext.current as? android.app.Activity)?.window
    if (android.os.Build.VERSION.SDK_INT < 31 || window == null) {
        KoyuPerde(oran)
        return
    }
    val wm = window.windowManager
    var acik by remember { mutableStateOf(wm.isCrossWindowBlurEnabled) }
    // Üretici bulanıklığı kapattıysa (pil tasarrufu, ayar) aynı yerde koyulaşma.
    if (!acik) KoyuPerde(oran)
    androidx.compose.runtime.DisposableEffect(wm) {
        val dinle = java.util.function.Consumer<Boolean> { acik = it }
        wm.addCrossWindowBlurEnabledListener(dinle)
        onDispose { wm.removeCrossWindowBlurEnabledListener(dinle) }
    }
    LaunchedEffect(window, acik) {
        androidx.compose.runtime.snapshotFlow {
            // 6 px'lik basamaklar: her karede pencere yeniden yerleşmesin (WindowManager çağrısı
            // pahalı), çekiş boyunca en çok on güncelleme.
            if (acik) (oran().coerceIn(0f, 1f) * 10f).toInt() * 6 else 0
        }.collect { r ->
            val f = android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            if (r > 0) window.addFlags(f) else window.clearFlags(f)
            window.attributes = window.attributes.also { it.blurBehindRadius = r }
        }
    }
}

/**
 * Bulanıklık olmayan telefonda (Android 12 öncesi; Samsung Note 8 Android 9)
 * duvar kâğıdı aynı oranda koyulaşıyor (kullanıcı 2026-12-14: "Samsung'da
 * çekmeceye geçince arka planda blurlama olmuyor"). Pencere bulanıklığı
 * Android 12 ile geldi, eskisinde yapılabilecek en yakın şey bu.
 */
@Composable
private fun KoyuPerde(oran: () -> Float) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = oran().coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.55f)),
    )
}
