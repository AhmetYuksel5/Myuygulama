# MyUygulama — Tasarım Dili ve Bütün Uygulamanın Elden Geçirilmesi (DESIGN.md)

Depo kökü: `/home/user/Myuygulama`. Bu belge depo köküne `DESIGN.md` olarak konur. Bütün paketler buna göre çalışır. UI metinleri bu belgede tek tırnakla ('Kaydet') gösterilir.

---

## 0. Karar özeti

**Kullanıcının şikâyeti** ("menüler çok dağınık, hiç göze hitap etmiyor") ölçüldü ve beş kök nedene bağlandı:

1. **Yazı tipi karışıklığı:** `typography.bodyLarge` Literata (kitap serifi). Material 3 bunu varsayılan metin stili, ListItem başlığı ve TextField girişi olarak kullandığı için ayar satırları serif, bölüm başlıkları sans çıkıyor.
2. **Çerçeve:** Üst çubuk kaydırılan sütunun içinde. İç Scaffold durum çubuğu boşluğunu ikinci kez ekliyor. Sayfa kenarı sayfadan sayfaya 12/16/20/24 dp arasında değişiyor. Tokenlar (MerkezSpacing, shapes) hiç kullanılmıyor.
3. **Ortak bileşen yok:** Anahtar satırı, sayaç, durum kartı, uygulama seçici ve onay penceresi 2–4 yerel kopyada var ve her biri başka görünüyor.
4. **Bilgi mimarisi:** "Daha" menüsü gruplanmamış. Tanı malzemesi (ADB, çökme, ham kayıt) günlük ayarların arasında, açıklamalar yalnız uzun basınca görünüyor, birimler ham (dp, %, ms, ×10).
5. **Overlay'ler ve bildirimler:** Ayrı bir aile gibi duruyor: Roboto, üç ayrı mavi, dört ayrı kırmızı, 31–44 dp hedefler, sistem simgeleri.

**Kazanan öneri: Öneri 1 (platform kuralları ve sezgisel ilkeler).** Üstüne şunlar eklendi:
- **Öneri 2'den (bilişsel yük, tek el):**
  - ± ince adımlı kaydırıcı satırı
  - Kelime destesinde görünür karar çubuğu
  - Diğer sayfasında grup başına simge tonu
  - Her satırda durumu gösteren özet
  - Kelime ve altyazı ayarlarının sayfa yerine aynı özellik içinde alt pencere olması
- **Öneri 3'ten (görsel zanaat):**
  - Doğrulanmış kontrast değerleri
  - Geri okunun 20 dp çizgisine hizalandığı üst çubuk
  - WhatsApp yeşili #075E54
  - Kaydırıcılarda saklanan hassasiyetin korunması
  - Yeni modül açmadan token paylaşımı

**Öneri 1'den bilerek alınmayanlar:**
- Yeni `:core:tokens` modülü alınmadı. `core:designsystem` zaten Android kütüphanesi; `feature:gestures` ona bağlanır.
- `manrope_700` alınmadı. Türkçe alt kümesi elde yok, yalnız 400/600/800 kullanılır.
- Kenar boşluğunu 4 dilime indirmek alınmadı, çünkü hassasiyet kaybettirir.
- Kelime ve altyazı ayarlarının ayrı sayfa olması alınmadı. Gezinti bağı yaratırdı; alt pencere yeterli.

**Değişmeyen kurallar:**
- Hiçbir özellik ya da ayar silinmez. Saklanan değer, aralık, adım ve anahtar (pref key) aynı kalır. Değişen yalnız gösterim, yer, ad ve gruplamadır.
- Kapsam dışı: `ofis/`, `okuyucu/`, `panel/`, `web/`, `docs/`.
- `NotesRoute`, `NoteEditorRoute` ve `SearchRoute` hiçbir rotada değil. Yeniden tasarlanmaz, yalnız ortak alıntı-açma hatası düzeltilir. Silinip silinmeyeceği kullanıcıya sorulur.
- Görünen ad her yerde 'MyUygulama'. Kodda, sınıf ve dosya adlarında 'Merkez' kalır.

---

## 1. Tasarım ilkeleri

| # | İlke | Kural | Kaynak |
|---|---|---|---|
| 1 | **Arayüz Manrope, okunan metin Literata** | Her denetim, satır, menü, alan, pencere, overlay ve bildirim yerleşimi Manrope ile dizilir. Literata yalnız okunan içerikte kullanılır: kitap, film ve makale gövdesi, makale başlığı, kelime kartının yüzü, bölüm adları, seçilen sözcük. Bu kök düzeyde `bodyLarge = Manrope 16/24` ile çözülür; okuma yüzeyleri `MerkezReadingType`'ı açıkça adlandırır. İtalik dosyası yok, bu yüzden sahte italik kullanılmaz. | M3 Typography (type roles); Nielsen #4 Tutarlılık |
| 2 | **Hiyerarşiye göre büyüyen ölçek** | Kesirli sp yok. `FontWeight.Bold` kullanılmaz (dosya yok, 800'e düşüyor); 400/600/800 kullanılır. Bölüm başlığı satırdan renk ve boşlukla ayrılır (primary, üstte 20 dp). Cümle 12 sp altına inmez; `labelSmall` yalnız sayaçtadır. | M3 type scale; AndroidX Preference kategori stili; WCAG 1.4.4 |
| 3 | **Tek satır anatomisi** | Bir ayar satırında sırasıyla: isteğe bağlı simge, başlık, **güncel değeri ya da durumu söyleyen** özet, ve tek bir sağ öğe (Switch / › / değer ›). Satırın tamamı dokunma alanıdır. En küçük yükseklik 56 dp, iki satırlıysa 72 dp. | AndroidX Preference SummaryProvider; M3 Lists; Nielsen #1, #6 |
| 4 | **Grup kartta ve adlı** | Ayarlar `SettingsGroup` kartında durur: shapes.medium (18), surfaceContainerLow, ince ayırıcı, cümle düzeninde başlık. Bir grupta en çok 7 satır olur; kart dışında başıboş denetim bulunmaz. Bağımlı denetim 16 dp içeri itilir ve ana anahtar kapalıyken soluk (devre dışı) görünür. | Gestalt ortak bölge ve yakınlık; One UI / Android 16 Settings |
| 5 | **Sık kullanılan önce** | Sayfa düzeni: ana anahtar, günlük, ara sıra, bir kez kurulan, kapalı 'Gelişmiş'. Tanı malzemesi (ADB, çökme, ham döküm, token sayacı) yalnız **Diğer › Sorun giderme** sayfasındadır. | NN/g Progressive Disclosure; Hick–Hyman |
| 6 | **Birim değil anlam** | Arayüzde dp, px, ms, ×10, token, model kimliği, dosya adı ya da İngilizce enum görünmez. Kaydırıcı uçlarında kelime, değerde insan birimi kullanılır. Türkçe yazımla: '%6', '0,35 sn', '1,5×', '3.000'. | Nielsen #2; TDK Yazım Kılavuzu |
| 7 | **Açıklama yok** | Kullanıcı kuralı (2026-12-06): görünür açıklama, özet satırı (`summary`) ya da dipnot (`footer`) yok; ikinci satır yalnız anlık durum için. Zor bir yer varsa açıklama ⓘ düğmesiyle (`InfoButton` → alt pencere) istenince açılır. | Nielsen #6, #10; WCAG 3.3.2 |
| 8 | **Tek sayfa çerçevesi** | Okuyucular dışındaki her ekran `MerkezScreen` içindedir. Üst çubuk kaydırmanın dışında durur, kaydırınca renklenir. Sayfa kenarı 20 dp'dir. Pencere boşluğunu (inset) yalnız dış Scaffold verir, iç çubuklar `WindowInsets(0)` kullanır. | M3 Top app bar; Android edge-to-edge |
| 9 | **Ana eylem başparmak bölgesinde** | Listenin ana eylemi sağ altta FAB, akışın ana eylemi altta yapışık düğmedir. Menü, seçici ve süzgeç alt pencerede açılır. Sağ üst köşeye sık ya da birincil eylem konmaz. Yazı girilen overlay kartları altta, klavyenin üstünde durur. | Hoober 2013 (UXmatters); Bergstrom-Lehtovirta & Oulasvirta, CHI 2014 |
| 10 | **48 dp dokunma** | Her hedef en az 48×48 dp'dir (görünen şekil daha küçük olabilir), komşularla arası en az 8 dp. Yıllık takvim gibi sık ızgaralarda en az 24 dp aralık ve ikinci bir yol bulunur. | M3 Accessibility; WCAG 2.5.8 |
| 11 | **Ekranda tek dolu düğme** | Bir ekranda, kartta ya da pencerede bir dolu (Primary) düğme olur. İkincil eylemler Tonal/Outlined, metin düğmeleri yalnız pencerede ve satır içinde kullanılır. Silme her zaman hata renginde, en sonda ve ayrıktır. Düğme sıraları sarar (FlowRow), yatay kaymaz. | M3 Buttons |
| 12 | **İşe göre seçim denetimi** | Aç/kapa → Switch. 2–5 kısa seçenekten biri → SegmentedButton. Az seçenekten birkaçı → çoklu segment ya da FilterChip. Uzun liste ya da simgeli seçenek → değer satırı + seçim alt penceresi. Sürekli aralık → ±'lı Slider. Küçük tamsayı → Stepper. Renkli nokta asla tek başına denetim olmaz. | M3 Segmented buttons, Chips, Sliders |
| 13 | **Pencere kuralı** | AlertDialog yalnız onay ya da kısa bilgi içindir, en çok iki düğmesi olur. Solda 'Vazgeç' (seçimi iptal) ya da 'Kapat' (bilgi), sağda belirli bir fiil durur; yıkıcıysa hata renginde. Üçten çok alanlı formlar tam ekran ya da alt pencere olur. | M3 Dialogs; Nielsen #5 |
| 14 | **Geri alınabilir silme** | Tek öğe silme hemen uygulanır ve 'Geri al' içeren snackbar gelir. Toplu ya da geri dönülmez işlem sayıyla birlikte onay ister, fiili hata rengindedir. Compose ekranlarında Toast kullanılmaz. | Raskin, "Never Use a Warning When You Mean Undo"; Nielsen #3 |
| 15 | **Durum renk + şekil + söz** | Durum her zaman simge, kelime ve renkle birlikte gösterilir: servis, izin, anahtar, eşitleme, seçili renk. Zıt ve eş anlamlılar etiket taşır. | WCAG 1.4.1, 1.4.3, 1.4.11 |
| 16 | **Hata insan diliyle** | Kalıp: 'Ne oldu. Ne yapmalı.' + düğme. Ham istisna, sınıf adı, HTTP kodu ve İngilizce API metni yalnız 'Ayrıntı' açılırında ya da Sorun giderme'de görünür. İnternet yokken 'güncel' denmez. Başarı/hata ayrımı tipli durumla yapılır, `startsWith("Hata")` ile yapılmaz. | Nielsen #9 |
| 17 | **Token disiplini** | Boşluk yalnız `MerkezSpacing`, köşe yalnız `MaterialTheme.shapes`'ten gelir; iç yarıçap = dış − dolgu. Renk yalnız `colorScheme`, `MaterialTheme.merkezColors` ya da `MerkezTokens`'tan gelir. Özellik kodunda `Color(0x…)`, `RoundedCornerShape(n.dp)` ve kesirli sp yazılmaz. | M3 Design tokens |
| 18 | **Seçili = marka rengi** | `secondary` ailesi düşük doygunluklu çivite çekilir. Böylece alt çubuk göstergesi, seçili çip/segment ve tonlu düğmeler amber yerine markanın rengini taşır. Amber yalnız 'uyarı' ve 'seri' anlamında kalır. | M3 Color roles |
| 19 | **Okuyucu kendi temasını giyer** | Üç okuyucu (EPUB/film, PDF, makale) tek bir `ReaderChrome` kullanır: üstte geri + başlık, altta ilerleme, konum, İçindekiler/Sayfaya git ve Görünüm. Hepsi sürükleyicidir (alt çubuk gizli). Durum çubuğu şeridi, pencereleri ve düğmeleri okuma temasının renklerini alır; Gece ve Mürekkep temalarında kontrast en az 4,5:1'dir. | WCAG 1.4.3; Play Books/Kindle kalıbı |
| 20 | **Overlay'ler aynı aileden** | View overlay'leri `OverlayStyle` kullanır: aynı tokenlar, Manrope, tek köşe ölçeği, 48 dp hedef, her dokunulurda dalga ve contentDescription. Kartlar ✕ (kapat), geri ve dışarı dokunuşla kapanır. Hareketler sistemin animasyon ölçeğine uyar. | Nielsen #4; Android erişilebilirlik |
| 21 | **Bildirim anatomisi** | Tek renkli marka simgesi + marka rengi kullanılır. Başlık uygulama adını tekrarlamaz, metin tek cümledir ve noktayla biter. Dokununca ilgili ekran açılır. Her tür için kimlik sabittir. | Android Notifications design |
| 22 | **Bir kavram, bir kelime** | Sözlük (§7) bağlayıcıdır. Cümle düzeni kullanılır, BÜYÜK HARF kullanılmaz. Uygulama 'sen' diye hitap eder. Yol tarifi yerine derin bağlantılı 'Ayarları aç' düğmesi konur. | WCAG 3.2.4; Nielsen #4 |
| 23 | **Erişilebilir anlam** | Özel her denetim role, stateDescription ve contentDescription taşır (açı çizimi, renk noktası, sayaç, döşeme, gün düğmesi). Anahtar satırı `Modifier.toggleable(role = Role.Switch)` ile yapılır. TalkBack'e işe yaramayan bir eylem duyurulmaz. | WCAG 4.1.2 |
| 24 | **Ölçülü hareket** | Süre 150–250 ms. Geri dönen öğe yay (spring) ile gelir, anında sıçramaz. Animasyon ölçeği 0 ise hareket yok. Yükleme ve durum için yer ayrılır, düzen zıplamaz. Liste parmağın altında yeniden sıralanmaz. | M3 Motion; WCAG 2.3.3 |

---

## 2. Bilgi mimarisi

### 2.1 Alt çubuk (4 sekme)

| Sıra | Etiket | Simge | Grafik / kök rota | İçerik |
|---|---|---|---|---|
| 1 | Kitaplık | `MerkezIcons.Book` | `g_books` / `books` (başlangıç) | Raf, EPUB/film/PDF okuyucu, Altyazı arama |
| 2 | Kelimeler | `MerkezIcons.Translate` + rozet (bugünkü tekrar, 99'dan sonra '99+') | `g_vocab` / `vocab` | Deste, liste, kelime alt pencereleri |
| 3 | **Okuma listesi** (eski adı 'Pocket') | `MerkezIcons.Bookmark` | `g_pocket` / `pocket` | Makaleler · Alıntılar · Öneriler, makale okuyucu |
| 4 | **Diğer** (eski adı 'Daha') | `MerkezIcons.MoreHoriz` + nokta rozeti (güncelleme var, izin eksik ya da kenar ve imleç hizmeti kapalı) | `g_more` / `more` | Araçlar, ayarlar, Sorun giderme |

Yalnız görünen ad değişir; rota kimlikleri aynı kalır. 'Pocket' kapanmış bir yabancı markanın adı ve sekmenin içeriğini anlatmıyor. Bu ad değişikliği sürüm notunda söylenir, geri almak tek satırdır. Gösterge rengi `secondaryContainer` olur; yeni çivit tonu §3.2'de.

### 2.2 Gezinti mekaniği

- **İç içe grafikler:**
  - `g_books { books, book/{bookId}, pdf/{bookId}, altyazi }`
  - `g_vocab { vocab }`
  - `g_pocket { pocket, article/{articleId} }`
  - `g_more { more, aliskanliklar, permissions, sync, ai, ekran_ajani, ajan_notlari, gestures, cursor, kisayollar, uygulama_gecisi, sesli_yazma, aramalar, bildirim_suzgeci, sorun_giderme }`
- **Sekmeye basınca:** `navigate(graph) { popUpTo(graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }`. Kaydırma konumu, süzgeçler ve segmentler korunur.
- **Açık sekmeye yeniden basınca:** `popBackStack(tabRoot, inclusive = false)`, yani sekmenin köküne döner. `ownerTabOf` silinir; seçili sekme `destination.hierarchy` içindeki grafik rotasından bulunur.
- **Sürükleyici rotalar:** `book/`, `pdf/`, `article/`. Bunlarda alt çubuk gizlenir ve dış Scaffold'un `contentWindowInsets` değeri `WindowInsets(0)` olur. Durum çubuğu şeridini okuyucu kendi temasında boyar (`ReaderThemeProvider`).
- **NavHost:** `Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)`.
- **Açılıştaki güncelleme penceresi** okuyucu rotalarında açılmaz; okuyucudan çıkılınca açılır.
- **Tek SnackbarHost** dış Scaffold'da durur ve `LocalMerkezSnackbar` ile sağlanır.
- **Derin bağlantı:** `MainActivity` (singleTask), `MerkezDeepLink.EXTRA_ROUTE` ekini `onCreate` ve `onNewIntent`'te okur; `MerkezApp` o rotaya gider. `guncelleme` hedefi Diğer'i açıp güncelleme penceresini gösterir. Kullananlar: overlay'ler, bildirimler, widget ve TextAction.

### 2.3 Diğer sayfası

Ekran: `MerkezScreen("Diğer")`, köşede simge yok. Satırlar `SettingsNavRow`, `iconCircle` ile ve her satırda farklı simgeyle yapılır.

| Grup (IconTone) | Satır | Simge | Bileşen | Özet / değer | Hedef |
|---|---|---|---|---|---|
| — | **Durum kartı** | — | `StatusCard` | Yalnız dikkat isteyen satırlar: 'Yeni sürüm var: 0.301' [Güncelle] · '3 izin eksik' [Gör] · 'Kenar ve imleç hizmeti kapalı' [Aç]. Hiçbiri yoksa tek sakin satır: 'Her şey yolunda · Sürüm 0.297' | — |
| Günlük (Daily) | Alışkanlıklar | Flame | NavRow | 'Günlük işaretle, seriyi koru' | `aliskanliklar` |
| | Takvim bildirimi | Calendar | SwitchRow | 'Bildirim çubuğunda ay takvimi' | `TakvimBildirimi.ayarla` (açarken POST_NOTIFICATIONS ister) |
| Telefon (Phone) | Aramalar | Phone | NavRow | 'Görüşme sonu kartı, Cevapla ve Reddet' | `aramalar` |
| | Bildirim süzgeci | Bell | NavRow | 'İstemediğin bildirimleri gizle' | `bildirim_suzgeci` |
| Kenar ve imleç (Primary) | Kenar hareketleri | EdgeSwipe | NavRow | 'Ekran kenarından kaydırma kısayolları' | `gestures` |
| | Tek elle imleç | Cursor | NavRow | 'Dipteki tutamaktan ekranı yönet' | `cursor` |
| | Kısayol çubuğu | Apps | NavRow | 'Tutamağa iki kez dokununca açılır' | `kisayollar` |
| | Uygulama geçişi | Swap | NavRow | 'Son uygulamalar paneli, önceki uygulama' | `uygulama_gecisi` |
| | Sesli yazma | Mic | NavRow | 'Klavyenin üstünde mikrofon' | `sesli_yazma` |
| Yapay zekâ (Primary) | Anahtarlar ve modeller | Key | NavRow | 'Sözlük, ekrana sor, sesli yazma' | `ai` |
| | Ekran ajanı | Agent | NavRow | 'Görevler, bankalar, harcama' | `ekran_ajani` |
| Uygulama (Neutral) | İzinler | Shield | NavRow, değer 'Tamam' ya da '3 eksik' (Warning) | 'Hangi izin ne işe yarıyor' | `permissions` |
| | Eşitleme | Sync | NavRow | 'Telefonlar arasında kitap ve kelime' | `sync` |
| | Güncelleme | Download | NavRow, değer 'Sürüm 0.297', güncelleme varsa rozet 'Yeni' | 'Güncel' / 'Yeni sürüm hazır' | Güncelleme penceresi |
| Gelişmiş (Neutral) | Sorun giderme | Wrench | NavRow | 'Çökme kaydı, kapanma geçmişi, ADB' | `sorun_giderme` |

Kenar ve imleç hizmeti kapalıyken o grubun altında bir dipnot görünür: 'Hizmet kapalı; bu araçlar çalışmaz. Durum kartından aç.'

### 2.4 Ne nereye taşındı (hiçbir şey silinmez)

| Eski yer | Yeni yer |
|---|---|
| Daha sağ üstteki etiketsiz indirme simgesi | Durum kartı + Diğer › Uygulama › Güncelleme satırı + Diğer sekmesinde nokta rozeti |
| Daha › Altyazı arama | Kitaplık › 'Ekle' alt penceresi › 'Film altyazısı ara' + Kitaplık boş durumunda ikinci düğme |
| Altyazı ekranındaki 'Ayar' metin düğmesi | Altyazı üst çubuğunda dişli simgesi → 'Altyazı ayarları' alt penceresi |
| Kelimeler başlığındaki 'Ayar' | Kelimeler ⋮ › 'Kelime ayarları' alt penceresi |
| Tek elle imleç › GuardSection: 'Uyar ya da geri aç' anahtarı | İzinler › Kenar ve imleç satırının altında bağımlı anahtar: 'Kapanırsa uyar ve yeniden açmayı dene' |
| Tek elle imleç › GuardSection: ADB, ADB komutu, Kapanma geçmişi, Son çökme | Diğer › Sorun giderme |
| Tek elle imleç › Kısayollar bölümü | Yeni sayfa 'Kısayol çubuğu' (`kisayollar`) |
| Tek elle imleç › Sesli yazma bloğu + etiketsiz mikrofon rengi | Yeni sayfa 'Sesli yazma' (`sesli_yazma`) |
| Kenar hareketleri: son uygulamalar paneli anahtarı + gizlenen uygulamalar; Kenar hareketleri ve Tek elle imleç: iki ayrı adla 'kaç uygulama arasında'; Tek elle imleç: 'sistemin hızlı geçişi' | Yeni sayfa 'Uygulama geçişi' (`uygulama_gecisi`). Ayar tek yerde, tek adla. |
| Aramalar › 'Son arama bildirimi (tanı için)' | Sorun giderme |
| Yapay zekâ sayfası (≈60 denetim) | 'Anahtarlar ve modeller' (`ai`): anahtarlar, modeller, Google köprüleri. 'Ekran ajanı' (`ekran_ajani`): sağlayıcı, zamanlanmış görevler, bankalar, harcama, Gelişmiş. 'Ajan notları' (`ajan_notlari`). Ajan günlüğü ve ham token sayacı Sorun giderme'ye gider. |
| İzinler dışında dağınık istekler (ANSWER_PHONE_CALLS, bildirim erişimi, tam saat alarmı, bilinmeyen uygulama yükleme, WRITE_SECURE_SETTINGS) | Hepsi İzinler'de gruplu listelenir. Özellik sayfalarında aynı isteği çağıran satır içi `StatusLine` kalır. |
| Ajan sonuç kartındaki model, adım ve $ satırı | Ekran ajanı › Harcama (yalnız $). Tokenlar Sorun giderme'de. |
| Ajan istem kartındaki sağlayıcı ve 'Görüntü' çipleri | Kartta tek 'Seçenekler' çipinin içinde açılır |

### 2.5 Sorun giderme sayfası (`sorun_giderme`, Diğer'in en altı)

- **Üst satır:** 'Bir sorun bildirirken bu kayıtları kopyalayıp gönder.'
- **Grup 'Kenar ve imleç':**
  - 'Kapanma geçmişi': `AccessibilityGuard.exitHistory`, `CopyableText` ile gösterilir, 'Kopyala' düğmesi var.
  - 'Son çökme raporu': `lastCrash`, `CopyableText` + 'Kopyala', ve onay penceresiyle 'Sil'.
- **`ExpandableSettingsGroup` 'Kablosuz hata ayıklama (ADB)':**
  - `canRestore` doğruysa iki anahtar: 'ADB yetkisi süresiz kalsın' ve 'Kablosuz hata ayıklama açık kalsın'.
  - Değilse: `StatusCard(Neutral, 'Bu ayarlar için bilgisayardan bir kez izin vermek gerekiyor')` + `CopyableText` içinde adb komutu.
- **Grup 'Aramalar':** 'Son arama bildirimi' (`CallButtons.lastSeen`), `CopyableText`.
- **Grup 'Ekran ajanı':**
  - 'Ajan günlüğü': `AgentLog.saved` + 'Kopyala' + onaylı 'Sil'.
  - 'Ayrıntılı harcama': `AgentUsage` özeti, token ayrıntısıyla.
- **Altta yapışık `MerkezBottomActionBar`:** 'Tüm kayıtları kopyala'.

### 2.6 Rotalar ve composable imzaları (sözleşme)

Rota sabitleri `MerkezDeepLink.Route` içindedir. NavHost ve overlay'ler aynı dizeleri kullanır.

| Rota | Composable (son imza) | Sahibi |
|---|---|---|
| `books` | `BookShelfRoute(onOpenBook: (id: Long, pdf: Boolean) -> Unit, modifier: Modifier = Modifier, onOpenSubtitles: () -> Unit = {}, …)` | kitaplik-epub |
| `book/{bookId}` | `BookReaderRoute(bookId: Long, onBack: () -> Unit = {}, …)` | kitaplik-epub |
| `pdf/{bookId}` | `PdfReaderRoute(bookId: Long, onBack: () -> Unit = {}, …)` | pdf-makale-secim |
| `altyazi` | `SubtitleRoute(onBack: (() -> Unit)? = null, …)` | altyazi |
| `vocab` | `VocabRoute(modifier: Modifier = Modifier, onOpenAiKeys: () -> Unit = {}, …)` | kelimeler |
| `pocket` | `PocketRoute(onOpenArticle, onAddArticle, …)` (değişmez) | okuma-listesi-textaction-takvim |
| `article/{articleId}` | `ArticleRoute(entryId: Long, onBack: () -> Unit = {}, …)` | pdf-makale-secim |
| `more` | `MoreScreen(…)`, `app/ui/more/MoreScreen.kt` | nav |
| `aliskanliklar` | `HabitsRoute(onBack: (() -> Unit)? = null, …)` (değişmez) | aliskanliklar |
| `permissions` | `PermissionsScreen(onBack: (() -> Unit)? = null, modifier: Modifier = Modifier)` | ayarlar |
| `sync` | `SyncScreen(onBack, …)` (değişmez) | ayarlar |
| `ai` | `AiSettingsScreen(onBack, …)` → başlığı 'Anahtarlar ve modeller' | ai |
| `ekran_ajani` | `AgentSettingsScreen(onBack: () -> Unit, onOpenKeys: () -> Unit, onOpenNotes: () -> Unit, modifier: Modifier = Modifier)` | ai |
| `ajan_notlari` | `AgentNotesScreen(onBack: () -> Unit, modifier: Modifier = Modifier)` | ai |
| `gestures` | `GestureSettingsScreen(onBack: (() -> Unit)? = null, modifier: Modifier = Modifier, onOpenAppSwitch: () -> Unit = {})` | araclar-kenar |
| `uygulama_gecisi` | `AppSwitchScreen(onBack: () -> Unit, modifier: Modifier = Modifier)` | araclar-kenar |
| `cursor` | `QuickCursorScreen(onBack: (() -> Unit)? = null, modifier: Modifier = Modifier, onOpenShortcuts: () -> Unit = {}, onOpenVoice: () -> Unit = {}, onOpenAppSwitch: () -> Unit = {})` | araclar-imlec |
| `kisayollar` | `ShortcutsScreen(onBack: () -> Unit, modifier: Modifier = Modifier)` | araclar-imlec |
| `sesli_yazma` | `VoiceTypingScreen(onBack: () -> Unit, onOpenAiKeys: () -> Unit, modifier: Modifier = Modifier)` | araclar-imlec |
| `aramalar` | `CallsScreen(onBack: (() -> Unit)? = null)` (değişmez) | araclar-imlec |
| `bildirim_suzgeci` | `NotificationFilterScreen(onBack: (() -> Unit)? = null)` (değişmez) | araclar-imlec |
| `doga` | `NatureScreen(onBack: () -> Unit, onOpenKeys: () -> Unit)`, `app/ui/nature/NatureScreen.kt` | deneme |
| `sorun_giderme` | `DiagnosticsScreen(onBack: () -> Unit)`, `app/ui/diagnostics/DiagnosticsScreen.kt` | nav |

Yeni ekranların yer tutucularını ve yeni parametreleri (varsayılan değerleriyle) **kit paketi** kurar. Böylece paketler paralel çalışırken her an derlenir.

---

## 3. Tokenlar

### 3.1 Tipografi (Theme.kt, `MerkezTypography`)

| Rol | Boyut/satır (sp) | Kalınlık | Harf aralığı | Kullanım |
|---|---|---|---|---|
| displayLarge | 44/48 | 800 | −1.2 | — |
| displayMedium | 36/40 | 800 | −1.0 | — |
| displaySmall | 30/36 | 800 | −0.8 | Büyük sayı (%96, seri) |
| headlineLarge | 28/34 | 800 | −0.6 | Seyrek |
| headlineMedium | 24/30 | 800 | −0.4 | **Sekme kökü başlığı** |
| headlineSmall | 20/26 | 800 | −0.3 | **Alt sayfa, pencere ve alt pencere başlığı** |
| titleLarge | 18/24 | 600 | −0.1 | Boş durum başlığı, öne çıkan kart |
| titleMedium | 16/22 | 600 | 0 | Kart başlığı, içerik listesi başlığı |
| titleSmall | 14/20 | 600 | +0.1 | **Bölüm başlığı (primary)** |
| bodyLarge | **Manrope** 16/24 | 400 | 0 | **Satır başlığı, varsayılan metin, giriş alanı** |
| bodyMedium | 14/20 | 400 | +0.1 | Özet satırı, pencere gövdesi |
| bodySmall | 12/16 | 400 | +0.2 | Dipnot, meta (cümle için en küçük boy) |
| labelLarge | 14/20 | 600 | +0.1 | Düğme, çip, segment |
| labelMedium | 12/16 | 600 | +0.3 | Alt çubuk etiketi, rozet, hap |
| labelSmall | 11/16 | 600 | +0.4 | Yalnız sayaç, asla cümle |

Bütün roller Manrope'tur. `FontWeight.Bold` hiçbir yerde kullanılmaz; sayılarda `fontFeatureSettings = "tnum"`.

**Okuma tipi:** `MerkezReadingType`, tamamı Literata. Başka bir yerde Literata kullanılmaz.

| Üye | Değer | Kullanım |
|---|---|---|
| `body(fontSize = 17.sp)` | 400, satır = boy × 1,6 | Kitap, film ve makale paragrafı |
| `bodyStrong(fontSize)` | 600 | |
| `title` | 26/34, 600, −0.3 | Makale başlığı |
| `headword` | 22/28, 600 | Seçim kutusu ve TextAction'daki sözcük |
| `cardWord` | 40/48, 600 | Kelime kartı yüzü; `TextAutoSize.StepBased(18.sp, 40.sp)`, satır = 1,2× |
| `cardBody` | 17/26, 400 | Kart tanımı, örnekleri, cevaplar |
| `quote` | 16/25, 400 | İtalik yok; onSurfaceVariant renk ve 3 dp sol çizgiyle ayrılır |
| `chapter` | 16/22, 400 | İçindekiler satırı |

**Geçiş sırası (önemli):** Önce okuma yüzeyleri `MerkezReadingType`'a geçirilir (ReadingText, WordCardView, bölüm listesi, altyazı seçim satırı), sonra `bodyLarge` Manrope yapılır.

### 3.2 Renk

**Şema:** Mevcut değerler korunur, yalnız `secondary` ailesi değişir.

| Rol | Açık tema | Koyu tema |
|---|---|---|
| secondary | #5C5878 | #C8C4E4 |
| onSecondary | #FFFFFF | #2F2C46 |
| secondaryContainer | #E6E3F5 | #3F3C58 |
| onSecondaryContainer | #1D1A33 | #E6E3F5 |

Amber (#FFE1BE ailesi) `warningContainer`'a taşınır. `LightColors`/`DarkColors` public olur: `MerkezLightColors` / `MerkezDarkColors` (Glance widget'ı için). Bütün hex değerleri `MerkezTokens` içinde tek yerde tutulur; Theme ve overlay'ler oradan okur.

**Genişletilmiş renkler:** `MerkezColors`, `MaterialTheme.merkezColors` ile okunur.

| Ad | Açık | Koyu |
|---|---|---|
| success / onSuccess | #2E7D32 / #FFFFFF | #81C995 / #0F3D14 |
| successContainer / onSuccessContainer | #DCEFD9 / #0F3D14 | #1F3B26 / #DCEFD9 |
| warning / onWarning | #8A5A00 / #FFFFFF | #F2B65C / #3A1F00 |
| warningContainer / onWarningContainer | #FFE1BE / #3A1F00 | #4A3000 / #FFE1BE |
| penWord (mavi kalem) | #1565C0 | #90CAF9 |
| penPhrase (kırmızı kalem; hata renginden ayrı) | #C62828 | #FF8A80 |
| decisionLearned | #1565C0 | #90CAF9 |
| decisionStudied | #2E7D32 | #81C995 |
| decisionLater | #8A5A00 | #F2B65C |
| decisionIgnored | #6F6B65 | #A8A49D |
| streak | = warning | = warning |
| call | #2E7D32 | #2E7D32 |
| whatsapp | #075E54 | #075E54 |
| onFill | #FFFFFF | #FFFFFF |

**Vurgu paleti:** `MerkezHighlight`, tek kaynak.
- `dot(c)` ve `mark(c, darkPage)` aynı tondan gelir: seçicideki nokta = sayfadaki iz.
- Açık sayfada: SARI #FFE082, MAVİ #90CAF9, YEŞİL #A5D6A7, KIRMIZI #EF9A9A.
- Koyu sayfa değerleri bugünkü `ReadingText.paintOf` koyu değerlerinden alınır.
- Bunu ReadingText, PdfReader (`markPaint`) ve TextAction kullanır.

**Doğrulanmış kontrast oranları:**

| Çift | Oran |
|---|---|
| #4B3FD6 / #FBF9F5 | 6,7 |
| #86827B (outline) / kâğıt | 3,6 → outline asla yazı rengi olmaz |
| beyaz / #128C7E | 4,1 → kullanılmaz; #075E54 = 7,7 |
| beyaz / #F9A825 (hardal) | 2,0 → üstüne mürekkep #1C1B1A (8,7) |
| #616161 / #232630 | 2,4 → #A8A49D kullanılır |
| beyaz / #B3261E | 6,5 |
| #B9B2FF / #232630 | 7,6 |

### 3.3 Boşluk, şekil, boyut, hareket

- **`MerkezSpacing`:** xxs 4 · xs 8 · sm 12 · md 16 · lg 20 · xl 28 · xxl 40 · huge 64. Yeni üye `gutter = lg` (20).
- **Ritim:**
  - Grup başlığının üstü 20, altı 8.
  - Kart içi satırlar arasında boşluk yok; dolgu 16 yatay / 12 dikey.
  - Başlıksız iki kart arası 12.
  - Kaydırma sonu boşluğu 28; FAB varsa 96.
  - Pencere içi aralık 12; simge–yazı arası 8.
- **Şekil (`MaterialTheme.shapes`):**

  | Token | Değer | Kullanım |
  |---|---|---|
  | extraSmall | 6 | Kapak küçük resmi, renk karesi, ilerleme |
  | small | 12 | İç panel, küçük resim, snackbar |
  | medium | 18 | SettingsGroup, içerik kartı |
  | large | 24 | Kelime kartı, alt pencere üst köşeleri |
  | extraLarge | 32 | Pencereler |

- **`MerkezSizes` (yeni):**

  | Üye | Değer |
  |---|---|
  | touch | 48 |
  | rowOneLine | 56 |
  | rowTwoLine | 72 |
  | icon | 24 |
  | iconSmall | 20 |
  | iconCircle | 40 |
  | swatch | 36 |
  | thumb | 48 |
  | progressInline | 16 |
  | progressScreen | 32 |
  | topBar | 64 |
  | readerBar | 64 |

- **Hareket:**
  - Giriş 180 ms (decelerate), çıkış 120 ms. Okuyucu çubukları 200 ms kayma + solma.
  - Geri dönüş `spring(dampingRatio = 0.75f)`.
  - `rememberReducedMotion()` doğruysa hareket yok.

---

## 4. Compose kiti (core/designsystem) — tam API

Bütün dosyalar `com.ahmety.uygulama.core.designsystem` paketindedir. Kiti kit paketi yazar, diğerleri yalnız kullanır.

### 4.1 Sayfa çerçevesi — `MerkezScaffold.kt`
```kotlin
@Composable fun MerkezScreen(
    title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null,
    subtitle: String? = null, onTitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    gutter: Boolean = true,
    content: LazyListScope.() -> Unit,
)
@Composable fun MerkezScreenColumn(
    title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null,
    subtitle: String? = null, onTitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    scrollable: Boolean = true, gutter: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
)
@Composable fun MerkezTopBar(
    title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    subtitle: String? = null, onTitleClick: (() -> Unit)? = null, elevated: Boolean = false,
)
@Composable fun MerkezEmptyState(
    title: String, description: String, modifier: Modifier = Modifier,
    glyph: @Composable (() -> Unit)? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null, onSecondary: (() -> Unit)? = null,
)
@Composable fun LoadingState(modifier: Modifier = Modifier, text: String? = null)
@Composable fun InlineProgress(text: String, modifier: Modifier = Modifier, progress: Float? = null)
@Composable fun ErrorState(message: String, modifier: Modifier = Modifier, detail: String? = null,
    actionLabel: String? = null, onAction: (() -> Unit)? = null, inline: Boolean = false)
@Composable fun InlineEmpty(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null)
@Composable fun CopyableText(text: String, modifier: Modifier = Modifier, label: String = "Kayıt", maxLines: Int = 12)
```

**MerkezScreen**
- İçte `Scaffold(containerColor = background, contentWindowInsets = WindowInsets(0))`.
- `topBar` olarak `MerkezTopBar(elevated = listState.canScrollBackward)`; çubuk kaydırmanın dışında durur.
- İçerik `LazyColumn(Modifier.imePadding())`. `contentPadding`: yatay 20 (gutter=false ise 0), üst 8, alt 28 (FAB varsa 96).

**MerkezTopBar** (özel Row, TopAppBar değil, kendi inset'i yok)
- Yükseklik 64, alt başlık varsa 72.
- Geri varsa: `IconButton` başlangıçta 8 dp dolguyla durur, glif 20 dp'ye düşer; başlık `headlineSmall` ile x=60'ta.
- Geri yoksa: başlık `headlineMedium` ile x=20'de.
- `subtitle`: bodyMedium onSurfaceVariant, 1 satır.
- `onTitleClick`: başlık + ChevronDown 20 dp tek tıklanabilir alan olur (Role.Button, 'değiştir').
- `elevated` olunca zemin surfaceContainer'a döner ve altta 1 dp outlineVariant çizgi çıkar (150 ms).
- `actions`: 48 dp IconButton'lar, en çok 2 + ⋮. Metin düğmesi konmaz.

**Durum bileşenleri**
- `LoadingState`: ortada 32 dp gösterge.
- `InlineProgress`: 16 dp gösterge + bodyMedium. Belirli ilerlemede '%42'. 24 dp yer ayırır, düzen zıplamaz.
- `ErrorState`: hata tonlu Warning simgesi + bodyLarge + 'Ayrıntı' açılırı (`CopyableText`). `inline` sürümü kart içi satırdır.
- `CopyableText`: monospace bodySmall, surfaceContainerHighest zemin, shapes.small. Kopyala düğmesi 'Kopyalandı' snackbar'ı verir.

### 4.2 Ayar kiti — `MerkezSettings.kt`
```kotlin
data class InfoSpec(val title: String, val text: String, val actionLabel: String? = null, val onAction: (() -> Unit)? = null)
enum class IconTone { Neutral, Primary, Daily, Phone, Success, Warning, Error }
enum class StatusTone { Ok, Warning, Error, Neutral }

@Composable fun SectionHeader(text: String, modifier: Modifier = Modifier, info: InfoSpec? = null, action: (@Composable () -> Unit)? = null)
@Composable fun SettingsGroup(title: String? = null, modifier: Modifier = Modifier, footer: String? = null,
    info: InfoSpec? = null, dividerInset: Dp = Dp.Unspecified, content: @Composable () -> Unit)
fun LazyListScope.settingsGroup(key: Any, title: String? = null, footer: String? = null, info: InfoSpec? = null, content: @Composable () -> Unit)
@Composable fun InfoFooter(text: String, modifier: Modifier = Modifier)

@Composable fun SettingsNavRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    summary: String? = null, icon: ImageVector? = null, iconTone: IconTone? = null, value: String? = null,
    status: StatusTone? = null, badge: String? = null, enabled: Boolean = true, external: Boolean = false, dependent: Boolean = false)
@Composable fun SettingsActionRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    summary: String? = null, icon: ImageVector? = null, destructive: Boolean = false, enabled: Boolean = true)
@Composable fun SettingsSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
    summary: String? = null, icon: ImageVector? = null, iconTone: IconTone? = null, badge: String? = null,
    info: InfoSpec? = null, enabled: Boolean = true, dependent: Boolean = false)
@Composable fun SettingsSliderRow(title: String, value: Float, onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>, valueLabel: (Float) -> String, startLabel: String, endLabel: String,
    modifier: Modifier = Modifier, step: Float = 0f, summary: String? = null, info: InfoSpec? = null,
    enabled: Boolean = true, dependent: Boolean = false, onValueChangeFinished: (() -> Unit)? = null,
    preview: (@Composable () -> Unit)? = null)
@Composable fun MerkezStepper(value: Int, onValueChange: (Int) -> Unit, range: IntRange, modifier: Modifier = Modifier,
    step: Int = 1, valueLabel: (Int) -> String = { it.toString() }, enabled: Boolean = true)
@Composable fun SettingsStepperRow(title: String, value: Int, onValueChange: (Int) -> Unit, range: IntRange,
    valueLabel: (Int) -> String, modifier: Modifier = Modifier, step: Int = 1, summary: String? = null,
    enabled: Boolean = true, dependent: Boolean = false)
@Composable fun <T> MerkezSegmented(options: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String,
    modifier: Modifier = Modifier, icon: ((T) -> ImageVector?)? = null, count: ((T) -> Int?)? = null, enabled: Boolean = true)
@Composable fun <T> SettingsSegmentedRow(title: String, options: List<T>, selected: T, onSelect: (T) -> Unit,
    label: (T) -> String, modifier: Modifier = Modifier, summary: String? = null, enabled: Boolean = true, dependent: Boolean = false)
@Composable fun <T> SettingsMultiChoiceRow(title: String, options: List<T>, selected: Set<T>, onToggle: (T) -> Unit,
    label: (T) -> String, modifier: Modifier = Modifier, minSelected: Int = 0, summary: String? = null, enabled: Boolean = true)
data class Choice<T>(val value: T, val label: String, val summary: String? = null, val icon: ImageVector? = null,
    val group: String? = null, val enabled: Boolean = true)
@Composable fun <T> SettingsChoiceRow(title: String, choices: List<Choice<T>>, selected: T, onSelect: (T) -> Unit,
    modifier: Modifier = Modifier, summary: String? = null, icon: ImageVector? = null, sheetTitle: String = title,
    valueOverride: String? = null, enabled: Boolean = true, dependent: Boolean = false)
@Composable fun <T> MerkezChoiceSheet(title: String, choices: List<Choice<T>>, selected: T?, onSelect: (T) -> Unit,
    onDismiss: () -> Unit, modifier: Modifier = Modifier, searchable: Boolean = choices.size > 12)
enum class ActionEmphasis { Primary, Tonal, Outlined, Text, Destructive }
data class RowAction(val label: String, val onClick: () -> Unit, val emphasis: ActionEmphasis = ActionEmphasis.Tonal,
    val icon: ImageVector? = null, val enabled: Boolean = true, val busy: Boolean = false)
@Composable fun SettingsButtonRow(actions: List<RowAction>, modifier: Modifier = Modifier, alignEnd: Boolean = false)
@Composable fun InfoButton(spec: InfoSpec, modifier: Modifier = Modifier)
@Composable fun InfoSheet(spec: InfoSpec, onDismiss: () -> Unit)
data class StatusLineSpec(val text: String, val tone: StatusTone, val actionLabel: String? = null, val onAction: (() -> Unit)? = null)
@Composable fun StatusCard(title: String, tone: StatusTone, modifier: Modifier = Modifier, summary: String? = null,
    actionLabel: String? = null, onAction: (() -> Unit)? = null, secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null, lines: List<StatusLineSpec> = emptyList(), info: InfoSpec? = null)
@Composable fun StatusLine(text: String, tone: StatusTone, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null)
@Composable fun ServiceBanner(name: String, enabled: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier,
    consequence: String = "Bu sayfadaki ayarlar çalışmaz", restrictedHint: Boolean = false)
@Composable fun ExpandableSettingsGroup(title: String, modifier: Modifier = Modifier, summary: String? = null,
    initiallyExpanded: Boolean = false, content: @Composable () -> Unit)
data class CredentialField(val key: String, val label: String, val secret: Boolean = true, val optional: Boolean = false,
    val placeholder: String? = null, val keyboardType: KeyboardType = KeyboardType.Password, val supporting: String? = null,
    val initial: String = "")
sealed interface CheckState { data object Idle : CheckState; data object Running : CheckState
    data class Ok(val message: String) : CheckState; data class Failed(val message: String, val detail: String? = null) : CheckState }
@Composable fun CredentialCard(title: String, purpose: String, savedHint: String?, fields: List<CredentialField>,
    onSave: (Map<String, String>) -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier, account: String? = null,
    onCheck: ((Map<String, String>) -> Unit)? = null, checkState: CheckState = CheckState.Idle, help: InfoSpec? = null,
    removeConfirmText: String = "Kayıtlı bilgiler bu telefondan silinir.", extra: (@Composable () -> Unit)? = null)
@Composable fun IconCircle(icon: ImageVector, modifier: Modifier = Modifier, tone: IconTone = IconTone.Neutral, size: Dp = 40.dp)
data class Swatch(val color: Color, val name: String, val caption: String? = null)
@Composable fun ColorSwatchRow(swatches: List<Swatch>, selectedIndex: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, showCaptions: Boolean = false, swatchSize: Dp = 36.dp)
@Composable fun ChoiceTile(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    preview: @Composable BoxScope.() -> Unit)
```

**Davranış ve görünüm kuralları**

- **SectionHeader:** titleSmall, primary, cümle düzeni. Dolgu: başlangıç 16, üst 20, alt 8. İsteğe bağlı ⓘ ya da 48 dp eylem.
- **SettingsGroup:**
  - İsteğe bağlı SectionHeader, ardından `Surface(shapes.medium, surfaceContainerLow; koyu temada surfaceContainer)`.
  - Çocuklar özel bir `Layout` ile alt alta dizilir. Görünür ardışık iki çocuk arasına 1 dp outlineVariant çizgi çizilir.
  - Çizgi başlangıcı 16 dp; satırlarda simge varsa 72 dp (`dividerInset` verilmezse ilk çocuktan çıkarılır).
  - `dependent = true` olan satırın üstüne çizgi çizilmez (parentData `SettingsDependent`).
  - Sıfır yükseklikli çocuk sayılmaz. İlk ve son satır dalgası köşeye kırpılır.
  - Altta dipnot: bodySmall onSurfaceVariant, 16/8.
- **Satırlar (Nav / Action / Switch / Stepper / Segmented / Choice):**
  - En küçük yükseklik 56, özet varsa 72. Dolgu 16 yatay / 12 dikey, öğeler arası 16.
  - Başlık bodyLarge onSurface (en çok 2 satır). Özet bodyMedium onSurfaceVariant (en çok 2 satır).
  - Değer bodyMedium onSurfaceVariant, genişliğin en çok %40'ı. `status` verilirse değer o tonda renklenir.
  - Rozet: labelMedium, shapes.extraSmall; Warning tonu warningContainer.
  - NavRow'un sonunda ChevronRight 20 dp; `external` ise OpenExternal.
  - `dependent`: başlangıç dolgusu +16; ana anahtar kapalıyken `enabled = false`, %38 saydamlık.
- **SettingsSwitchRow:** Bütün satır `Modifier.toggleable(value, enabled, role = Role.Switch)`. Switch'in kendi `onCheckedChange` değeri `null`'dır. Açıkken başparmakta Check simgesi. `info` varsa Switch'ten önce ayrı bir 48 dp ⓘ hedefi.
- **SettingsSliderRow:**
  - 1. satır: başlık + sağda `valueLabel` (labelLarge primary tnum, en az 72 dp sağa yaslı).
  - 2. satır: özet.
  - 3. satır: `[−] Slider [+]`. − ve + 48 dp IconButton (Minus/Add 20 dp); `step` kadar oynatır. `step = 0` ise aralık/20. Basılı tutunca hızlanır (380 → 110 → 30 ms).
  - 4. satır: `startLabel` / `endLabel`, bodySmall onSurfaceVariant, iz uçlarına hizalı.
  - Slider'da `steps = 0` (çentik yok). Değer `onValueChange` içinde `step`'e yuvarlanır. 0'ı ortalayan simetrik aralıkta ±%2 içinde 0'a yapışır.
  - Saklama `onValueChangeFinished` içinde yapılır; `onValueChange` canlı önizleme içindir.
  - `semantics { stateDescription = valueLabel(value) }`. `preview` kaydırıcının üstünde gösterilir.
- **MerkezStepper:**
  - İki `FilledTonalIconButton`, 48 dp, Minus/Add simgeli. Sınırda devre dışı, basılı tutunca tekrarlar, haptik tık verir.
  - Değer kutusu en az 72 dp, titleMedium tnum, ortalı. Düğmeler hiç kaymaz.
  - `semantics`: `progressBarRangeInfo`, `setProgress`, `stateDescription`.
- **MerkezSegmented** (`MerkezControls.kt`): kendi çizimimiz, Material'ın çerçeveli seçicisi değil. Açık renkli oluk (onSurface %7), seçili bölme dolu vurgu rengi (primary / onPrimary), köşe temanın düğme köşesi. 2–5 kısa seçenek, tek satır. Bir ad payına sığmıyorsa payı komşudan alır; yazı büyümesi 1,15'te durur.
- **SettingsMultiChoiceRow:** aynı oluk, seçili olanlar onay işaretli. Seçili sayısı `minSelected`'e eşitken o seçenek kaldırılamaz; dokununca snackbar 'En az biri seçili kalmalı' der, satırda açıklama durmaz.
- **MerkezChoiceSheet:**
  - `ModalBottomSheet` + sürükleme tutamağı. Başlık headlineSmall, 20 dp dolgu.
  - Satırlar 56/72 dp: ikon 24 + bodyLarge + özet + sağda RadioButton. `Modifier.selectable(role = RadioButton)`.
  - `group` değerine göre SectionHeader araya girer. `searchable` ise üstte `MerkezSearchField`.
  - Seçince `onSelect` + kapanır. Açılışta seçili satıra kaydırılır.
- **SettingsButtonRow:**
  - FlowRow, aralık 8. Primary → Button, Tonal → FilledTonalButton, Outlined → OutlinedButton, Text → TextButton, Destructive → TextButton (hata rengi).
  - `busy` olunca 16 dp gösterge. En çok bir Primary.
- **InfoButton:** 48 dp, Info 20 dp onSurfaceVariant, contentDescription 'Bilgi: …'. **InfoSheet:** başlık headlineSmall, gövde bodyLarge, isteğe bağlı tonlu eylem, 'Kapat'.
- **StatusCard:**
  - shapes.medium. Zemin: Ok/Neutral → surfaceContainerLow, Warning → warningContainer, Error → errorContainer.
  - Sol simge: CheckCircle / Warning / Warning / Info. Başlık titleMedium, özet bodyMedium.
  - Eylem: Error → Button (dolu; sayfanın tek birincil eylemi), Warning → FilledTonalButton, Ok/Neutral → TextButton.
  - Her `lines` öğesi 48 dp: 16 dp ton simgesi (✓ / ! / ×), onSurface metin, sağda TextButton.
- **StatusLine:** aynı satırın tek başına hâli.
- **ServiceBanner:**
  - Açık: `StatusLine(Ok, '<ad> açık')`.
  - Kapalı: `StatusCard(Error, '<ad> kapalı', consequence, [Aç])`.
  - `restrictedHint` görünür ek satır verir: 'Soluk görünüyorsa: Uygulama bilgisi › ⋮ › Kısıtlı ayarlara izin ver'.
- **ExpandableSettingsGroup:** İlk satır başlık + özet ('4 ayar') + 180° dönen ChevronDown. Gövde `AnimatedVisibility(expandVertically + fadeIn, 200 ms)`. Durum `rememberSaveable`.
- **CredentialCard:**
  - **Kapalı hâl** (`savedHint != null`): başlık titleMedium, amaç bodyMedium, hesap bodySmall. `StatusLine(Ok, 'Bağlı · …wxyz')` + 'Değiştir'.
  - **Kayıt yoksa:** `StatusLine(Neutral, 'Kurulmadı')`, kart açık gelir.
  - **Alanlar:** `MerkezTextField` (gizli olanlarda `PasswordVisualTransformation` + 48 dp Eye/EyeOff 'Göster'/'Gizle'). imeAction Next, son alanda Done. İsteğe bağlı alanın etiketine '(isteğe bağlı)' eklenir.
  - **Düğmeler** (FlowRow):
    - 'Kaydet' (Primary): yalnız zorunlu alanlar değişip doluysa etkin.
    - 'Bağlantıyı dene' (Tonal): **yazılan** değerleri, yoksa kayıtlıları dener.
    - 'Kaldır' (Destructive): `MerkezConfirmDialog` açar.
  - **Sonuç:** `CheckState` → Running iken `InlineProgress('Deneniyor…')`; Ok/Failed iken StatusLine + 'Ayrıntı' (`CopyableText`).
  - Kaydet sonrası 'Kaydedildi' snackbar'ı ve kart kapanır. `extra` yuvası model satırı içindir.
- **IconCircle:** 40 dp daire, 20 dp ikon.

  | Ton | Zemin / ikon rengi |
  |---|---|
  | Neutral | surfaceContainerHighest / onSurfaceVariant |
  | Primary | primaryContainer / onPrimaryContainer |
  | Daily | secondaryContainer / onSecondaryContainer |
  | Phone | tertiaryContainer / onTertiaryContainer |
  | Success, Warning, Error | Kendi kapsayıcıları |

- **ColorSwatchRow:**
  - FlowRow, aralık 8; yatay kaydırma yok. Disk 36 dp, dokunma alanı 48.
  - Her zaman 1 dp, %40 outline halka (açık renkler kâğıtta kaybolmaz).
  - Seçili: 2 dp boşluk + 2 dp onSurface halka + parlaklığa göre siyah ya da beyaz 18 dp Check.
  - Role.RadioButton, `contentDescription = name`; isteğe bağlı labelMedium alt yazı.
- **ChoiceTile:** 72×72 önizleme kutusu (shapes.small, 1 dp outlineVariant) + labelMedium ad (2 satır, ortalı). Seçili: 2 dp primary çerçeve + köşede 20 dp Check rozeti. Role.RadioButton.

### 4.2b Düğmeler, ilerleme ve dar yerler — `MerkezControls.kt`
- **Düğme ailesi:** `MerkezButton` (sayfanın tek birincil eylemi), `MerkezTonalButton` (ikincil ama görünür), `MerkezOutlinedButton` (yan yana ikinci seçenek), `MerkezTextButton` (pencere altı, satır içi). İmzaları Material'ınkiyle aynı. Ham `Button`, `OutlinedButton`, `TextButton` kullanılmaz: Material köşeyi temadan almıyor, köşeli temalarda (İsviçre, Brütalizm, Bauhaus) düğmeler hap kalıyordu. Köşe: `LocalDesignStyle.current.buttonShape`. İstisna: Glance (ana ekran kartı) kendi `Button`'ını kullanır.
- **MerkezProgressBar:** ince belirli ilerleme; uçta nokta yok.
- **groupBorder():** kartın temaya uyan ince kenarı; `MerkezCard` ve `SettingsGroup` kendisi çizer.
- **CappedFontScale(max):** yeri dar olan kısa adlar (alt çubuk, yan yana düğmeler) telefonun yazısı büyütülünce kesilmesin diye büyümeyi sınırlar. Sayfa metninde kullanılmaz.
- **MerkezFormat.fold(metin):** aramada iki tarafa da uygulanır; büyük/küçük ve Türkçe harf farkı yok sayılır.
- **Üst pencereler:** köşeler `p.cardRadius`, `p.panelRadius`, `p.bubbleRadius`, `p.corner(yükseklik)`; sabit dp yazılmaz.
- **Görünümü değiştiren iş**, sürüm çıkmadan görüntü alınıp bakılarak kontrol edilir: açık + koyu tema, köşeli + yuvarlak tema, yazı boyu 1,0 + 1,3.

### 4.3 Geri bildirim ve pencereler — `MerkezFeedback.kt`
```kotlin
interface MerkezSnackbar {
    fun show(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null, long: Boolean = false)
    fun showUndo(message: String, onUndo: () -> Unit)
}
val LocalMerkezSnackbar: ProvidableCompositionLocal<MerkezSnackbar?>   // varsayılan null
@Composable fun rememberMerkezSnackbar(): MerkezSnackbar                 // Local yoksa Toast yedeği
@Composable fun rememberHostSnackbar(host: SnackbarHostState): MerkezSnackbar
@Composable fun MerkezSnackbarHost(host: SnackbarHostState, modifier: Modifier = Modifier)
@Composable fun MerkezSheet(onDismiss: () -> Unit, modifier: Modifier = Modifier, title: String? = null,
    subtitle: String? = null, skipPartiallyExpanded: Boolean = true, lightScrim: Boolean = false,
    content: @Composable ColumnScope.() -> Unit)
@Composable fun MerkezConfirmDialog(title: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    modifier: Modifier = Modifier, text: String? = null, destructive: Boolean = false, dismissLabel: String = "Vazgeç",
    confirmEnabled: Boolean = true, content: (@Composable ColumnScope.() -> Unit)? = null)
@Composable fun MerkezInfoDialog(title: String, text: String, onDismiss: () -> Unit, closeLabel: String = "Kapat")
data class SheetAction(val label: String, val icon: ImageVector, val onClick: () -> Unit, val supporting: String? = null,
    val destructive: Boolean = false, val enabled: Boolean = true)
data class SheetSection(val title: String? = null, val actions: List<SheetAction>)
@Composable fun MerkezActionSheet(onDismiss: () -> Unit, sections: List<SheetSection>, modifier: Modifier = Modifier,
    title: String? = null, subtitle: String? = null)
@Composable fun MerkezBottomActionBar(primaryLabel: String, onPrimary: () -> Unit, modifier: Modifier = Modifier,
    primaryEnabled: Boolean = true, busy: Boolean = false, secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null, status: (@Composable () -> Unit)? = null)
@Composable fun rememberReducedMotion(): Boolean
```

- **Snackbar:** inverseSurface, shapes.small, bodyMedium; eylem labelLarge inversePrimary.
  - `showUndo`: 'Geri al', yaklaşık 6–10 sn.
  - Silme kalıbı: öğe hemen gizlenir, snackbar eylemsiz kapanınca kesin silinir.
- **MerkezSheet:** `ModalBottomSheet` + `imePadding`, başlık headlineSmall, 20 dp kenar. `lightScrim`: perde %10 siyah (okuyucu Görünüm için).
- **MerkezConfirmDialog:** shapes.extraLarge, surfaceContainerHigh. Başlık bir sorudur ('124 kelime silinsin mi?'). Sol 'Vazgeç', sağda fiil; `destructive` ise başlıkta Warning ve fiil hata renginde.
- **MerkezActionSheet:** Satırlar 56 dp: 24 dp ikon + bodyLarge. Bölümler arası ayırıcı; yıkıcı eylemler daima en son bölümde, hata renginde. Dokununca önce kapanır, sonra eylemi çalıştırır.
- **Menü kuralı:**
  - 1 eylem → görünür IconButton.
  - 2–4 eylem → simgeli DropdownMenu.
  - 5 ve üstü ya da yıkıcı eylem → ActionSheet.
- **MerkezBottomActionBar:** surfaceContainer zemin + üstte 1 dp çizgi, dolgu 20/12. İkincil OutlinedButton (48), birincil Button (56, tam genişlik, busy iken 20 dp gösterge).

### 4.4 İçerik bileşenleri — `MerkezContent.kt`
```kotlin
@Composable fun MerkezListRow(headline: String, modifier: Modifier = Modifier, supporting: String? = null,
    overline: String? = null, meta: String? = null, leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null, accent: Color? = null, onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null, headlineMaxLines: Int = 2, headlineStyle: TextStyle? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = MerkezSpacing.gutter, vertical = MerkezSpacing.sm))
@Composable fun MerkezCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow, content: @Composable ColumnScope.() -> Unit)
@Composable fun MerkezSearchField(query: String, onQueryChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier)
@Composable fun MerkezTextField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    placeholder: String? = null, supporting: String? = null, isError: Boolean = false, secret: Boolean = false,
    singleLine: Boolean = true, minLines: Int = 1, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onImeAction: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, pasteButton: Boolean = false)
@Composable fun <T> MerkezFilterChips(options: List<T>, selected: Set<T>, onToggle: (T) -> Unit, label: (T) -> String,
    modifier: Modifier = Modifier, count: ((T) -> Int?)? = null, wrap: Boolean = true)
enum class WordChipKind { Synonym, Antonym, Related }
@Composable fun WordChip(text: String, kind: WordChipKind, modifier: Modifier = Modifier)
@Composable fun WordChipGroup(label: String, words: List<String>, kind: WordChipKind, modifier: Modifier = Modifier)
@Composable fun StatusPill(text: String, tone: StatusTone, modifier: Modifier = Modifier)
```

- **MerkezListRow:**
  - Dalga kırpılmış, `combinedClickable`, Role.Button.
  - `accent`: başta tam yükseklikte 4 dp çubuk (IntrinsicSize.Min).
  - Başlık titleMedium, destek bodyMedium onSurfaceVariant, overline labelMedium primary, meta bodySmall onSurfaceVariant.
  - En az 56/72 dp.
- **MerkezCard:** shapes.medium; önce clip, sonra tıklama. `Modifier.pressable` kullanılmaz; uygulamada tek basış dili dalgadır.
- **MerkezTextField:** OutlinedTextField, shapes.small. Etiket her zaman gerçek bir addır; URL etiket olarak kullanılmaz. `pasteButton`: sağda 'Yapıştır' simgesi.
- **MerkezFilterChips:** FlowRow (`wrap = false` ise sonu solgun LazyRow). Seçilide Check, secondaryContainer; görünen boy 32, dokunma 48.
- **WordChip:**

  | Tür | Zemin | Yazı |
  |---|---|---|
  | Synonym | penWord %12 | penWord |
  | Antonym | penPhrase %12 | penPhrase |
  | Related | surfaceContainerHighest | onSurfaceVariant |

  Anlamı `WordChipGroup` etiketi taşır ('Eş anlamlı', 'Zıt anlamlı'); renk tek işaret değildir.

### 4.5 Uygulama seçici — `AppPickerSheet.kt`
```kotlin
@Immutable data class PickerApp(val id: String, val label: String, val icon: ImageBitmap?)
@Composable fun AppPickerSheet(title: String, apps: List<PickerApp>?, onDismiss: () -> Unit, modifier: Modifier = Modifier,
    onPick: ((PickerApp) -> Unit)? = null, selected: Set<String> = emptySet(), onConfirm: ((Set<String>) -> Unit)? = null,
    allAppsLabel: String? = null)
```
- Tam boy alt pencere. `apps == null` iken `LoadingState('Uygulamalar yükleniyor…')`.
- Üstte yapışık `MerkezSearchField('Uygulama ara')`; Türkçe yerel ayarla büyük-küçük harf duyarsız.
- Satırlar 56 dp: 40 dp ikon (shapes.small) + bodyLarge.
- `onPick` verilirse tek seçim: dokununca seçer, kapanır.
- `onConfirm` verilirse çoklu seçim: bütün satır Checkbox'ı değiştirir. Sıra **açılışta bir kez** hesaplanır (seçililer önce) ve açıkken değişmez. Altta 'Kaydet (3)' + 'Vazgeç'.
- `allAppsLabel` ilk satırı ekler: `PickerApp(id = "", …)`.
- Yükleyici app tarafındadır: `suspend fun loadPickerApps(context: Context): List<PickerApp>` (LaunchableApps.kt; IO dispatcher, `Collator(tr)`, ikonlar için LruCache).

### 4.6 Okuyucu çerçevesi — `ReaderChrome.kt`
```kotlin
fun readerColorScheme(theme: ReaderTheme, base: ColorScheme): ColorScheme
@Composable fun ReaderThemeProvider(theme: ReaderTheme, content: @Composable () -> Unit)
@Composable fun ReaderChrome(visible: Boolean, top: @Composable () -> Unit, bottom: @Composable () -> Unit,
    modifier: Modifier = Modifier, content: @Composable () -> Unit)
@Composable fun ReaderTopBar(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {})
@Composable fun ReaderBottomBar(progress: Float, positionText: String, modifier: Modifier = Modifier,
    onPositionClick: (() -> Unit)? = null, startActions: @Composable RowScope.() -> Unit = {}, endActions: @Composable RowScope.() -> Unit = {})
@Composable fun ReaderBarButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, checked: Boolean? = null)
```
- **readerColorScheme:**
  - Kâğıt ve Krem açık şemadır: background = surface = sayfa, onSurface = yazı, primary uygulamanın vurgu rengi (sayfada 3:1 tutana kadar koyulaşır), surfaceContainer seviyeleri sayfanın %3/%5/%7 koyusu, error #B3261E.
  - Gece ve Mürekkep koyu şemadır: primary aynı görünümün koyu vurgusu, error #FFB4AB, kapsayıcılar sayfanın %4/%7/%10 açığı.
- **ReaderThemeProvider:**
  - İçeriği bu şemayla `MaterialTheme`'e sarar; zemini sayfa rengine boyar.
  - `WindowInsets.statusBars` kadar üst boşluğu sayfa rengiyle doldurur. Durum çubuğu simge rengini `WindowInsetsControllerCompat` ile ayarlar ve çıkışta geri alır.
  - İçerik alttan `navigationBars` boşluğunu kendisi alır.
- **ReaderChrome:** Üst ve alt çubuklar birlikte `AnimatedVisibility(slideIn/OutVertically + fade, 200 ms)` ile açılıp kapanır; animasyon ölçeği 0 ise anında.
- **ReaderTopBar:** 56 dp, %96 sayfa rengi, 48 dp geri ('Geri'), başlık titleMedium tek satır.
- **ReaderBottomBar:** Üstte 2 dp belirli ilerleme çizgisi, ardından 64 dp satır: başta eylemler, ortada `positionText` (labelLarge; `onPositionClick` varsa tıklanır), sonda eylemler.
- **ReaderBarButton:** 64×56: 24 dp ikon üstte, labelMedium etiket altta. `checked == true` ise ikonun arkasında secondaryContainer hap; stateDescription 'Açık' / 'Kapalı'.
- **ReaderPrefs.kt:** `ReaderDisplayDialog(theme, fontSizeSp, marginDp, onTheme, onFontSize, onMargin, onDismiss, …, themeOnly: Boolean = false)`. İmza korunur, sona `themeOnly` eklenir; içi alt pencere olur:
  - `MerkezSheet(lightScrim = true)`, okuma şemasıyla.
  - 'Tema': dört `ChoiceTile`; her biri kendi zemin ve yazı rengiyle 'Aa' gösterir.
  - 'Yazı boyutu': `SettingsSliderRow` 14..28, adım 1. Değer etiketleri Küçük (14–15) / Orta (16–19) / Büyük (20–23) / Çok büyük (24–28). Önizleme `MerkezReadingType.body(size)` ile 'Örnek metin'.
  - 'Kenar boşluğu': `SettingsSliderRow` 12..48, adım 4, Dar ↔ Geniş (değer: Dar / Orta / Geniş / Çok geniş).
  - 36 dp özel Stepper silinir.

### 4.7 Simgeler ve glifler

**`MerkezIcons` ekleri** (24 kutu, 1,8 çizgi, yuvarlak uç):
- Gezinti: ChevronRight, ChevronLeft, ArrowUp, ArrowDown, ArrowLeft, ArrowRight, OpenExternal
- Denetim: Minus, Info, Settings, Search, Refresh, Undo, Filter, DragHandle
- Veri ve düzen: Trash, Edit, Copy, Paste, Share, Pin, Archive, Image, Quote
- Cihaz ve medya: Phone, CallEnd, Bell, Mic, Volume, Vibrate, Eye, EyeOff
- Hesap ve alanlar: Key, Warning, Agent (imleç + kıvılcım), Wrench, Apps (2×2), Swap, Cards, Send, Stop, Chat, Sms, Home, Recents, Folder, Wifi, Bank, Clock

`Bookmark` Okuma listesi sekmesinin simgesi olur. KDoc'taki sayı düzeltilir.

**`MerkezGlyphs` ekleri:** Quote (Alıntılar), Done (deste bitti), NoResults (arama ya da süzgeç boş), Inbox (boş ayar listesi), Alert (hata, internet yok), Habit (alışkanlık). Çizgiler dp cinsinden (`toPx`).

**Bir anlam, bir simge:** Calendar yalnız Takvim, Shield yalnız İzinler.

**Drawable ikizleri** (`core/designsystem/src/main/res/drawable`, overlay ve RemoteViews için):
- Çizgi simgeleri: `mz_ic_close, mz_ic_drag, mz_ic_send, mz_ic_copy, mz_ic_check, mz_ic_warning, mz_ic_info, mz_ic_mic, mz_ic_phone, mz_ic_call_end, mz_ic_chat, mz_ic_sms, mz_ic_settings, mz_ic_edit, mz_ic_chevron_left, mz_ic_chevron_right, mz_ic_back, mz_ic_home, mz_ic_recents, mz_ic_bell, mz_ic_lock, mz_ic_screenshot, mz_ic_power, mz_ic_sparkle, mz_ic_agent, mz_ic_tune, mz_ic_stop, mz_ic_apps, mz_ic_text`
- Durum çubuğu için tek renkli (yalnız alfa): `mz_stat_app, mz_stat_update, mz_stat_calendar, mz_stat_warning, mz_stat_agent, mz_stat_mic`

### 4.8 Biçimlendirme, derin bağlantı, bildirim (Compose'suz)

**`MerkezFormat.kt`**
```kotlin
object MerkezFormat {
    val TR: Locale
    fun percent(value: Int): String              // "%6"
    fun seconds(ms: Int): String                 // 350 → "0,35 sn", 3000 → "3 sn"
    fun multiplier(tenths: Int): String          // 15 → "1,5×"
    fun thousands(n: Long): String               // 3000 → "3.000"
    fun count(n: Int, noun: String): String      // "12 kelime"
    fun bytes(n: Long): String                   // "12 MB"
    fun money(usd: Double): String               // "≈ 0,05 $"
    fun degrees(v: Int): String                  // "45°"
    fun date(epochMs: Long, now: Long = System.currentTimeMillis()): String  // "bugün 14:20" / "dün 09:05" / "28 Kasım" / "28 Kasım 2025"
    fun word(value: Int, range: IntRange, words: List<String>): String       // aralığı eşit dilimlere böler
    fun position(value: Int, negative: String, positive: String, center: String = "Ortada"): String  // "Ortada" / "Biraz yukarıda" / "Yukarıda"
    fun screenShare(dp: Int, screenDp: Int): String  // "%35"
}
```

**`MerkezDeepLink.kt`**
```kotlin
object MerkezDeepLink {
    const val EXTRA_ROUTE = "com.ahmety.uygulama.ROUTE"
    object Route { const val BOOKS = "books"; const val VOCAB = "vocab"; const val POCKET = "pocket"; const val MORE = "more"
        const val HABITS = "aliskanliklar"; const val PERMISSIONS = "permissions"; const val SYNC = "sync"; const val AI_KEYS = "ai"
        const val AGENT = "ekran_ajani"; const val AGENT_NOTES = "ajan_notlari"; const val GESTURES = "gestures"; const val CURSOR = "cursor"
        const val SHORTCUTS = "kisayollar"; const val APP_SWITCH = "uygulama_gecisi"; const val VOICE = "sesli_yazma"; const val CALLS = "aramalar"
        const val FILTER = "bildirim_suzgeci"; const val TROUBLESHOOT = "sorun_giderme"; const val SUBTITLES = "altyazi"; const val UPDATE = "guncelleme" }
    fun intent(context: Context, route: String): Intent      // paketin başlatma niyeti + ek + NEW_TASK|CLEAR_TOP|SINGLE_TOP
    fun pendingIntent(context: Context, route: String, requestCode: Int = route.hashCode()): PendingIntent  // IMMUTABLE
    fun open(context: Context, route: String)
}
```

**`MerkezNotifier.kt`**
```kotlin
object MerkezNotifier {
    enum class Kind(val channelId: String, val channelName: String, val importance: Int, @DrawableRes val smallIcon: Int)
    // UPDATE("guncelleme","Güncellemeler",DEFAULT,mz_stat_update), CALENDAR(<TakvimBildirimi.CHANNEL_ID>,"Takvim",MIN,mz_stat_calendar),
    // EDGE("erisilebilirlik_bekcisi","Kenar ve imleç uyarıları",HIGH,mz_stat_warning),
    // AGENT("ajan_zamanlayici","Zamanlanmış görevler",DEFAULT,mz_stat_agent), VOICE("sesli_yazma","Sesli yazma",LOW,mz_stat_mic)
    fun ensureChannel(context: Context, kind: Kind)
    fun builder(context: Context, kind: Kind): NotificationCompat.Builder   // smallIcon, setColor(#4B3FD6), kanal, autoCancel
    fun post(context: Context, kind: Kind, id: Int, title: String, text: String, route: String?,
        bigText: String? = null, ongoing: Boolean = false, tag: String? = null,
        actions: List<NotificationCompat.Action> = emptyList(), contentIntent: PendingIntent? = null)
    fun cancel(context: Context, id: Int, tag: String? = null)
}
```
Kanal kimlikleri **mevcutlarıyla aynıdır**; yalnız görünen ad güncellenir. Bildirim kimlikleri de çağıranın bugünkü kimlikleridir, yoksa eski bildirimler ikilenir.

---

## 5. Overlay kiti — `feature/gestures/.../overlay/OverlayStyle.kt`

`feature:gestures` → `implementation(project(":core:designsystem"))` ekler. Manrope (`R.font.manrope_*`), `mz_ic_*` simgeleri ve `MerkezTokens` oradan gelir. Compose eklentisi gerekmez.

```kotlin
object OverlayStyle {
    data class Palette(val surface: Int, val surfaceInner: Int, val field: Int, val stroke: Int, val onSurface: Int,
        val muted: Int, val hint: Int, val accent: Int, val onAccent: Int, val accentContainer: Int, val onAccentContainer: Int,
        val success: Int, val warning: Int, val danger: Int, val scrim: Int, val ripple: Int)
    fun palette(context: Context, hud: Boolean = false): Palette     // sistem gece modu; hud=true hep koyu
    object Fixed { val CALL: Int; val WHATSAPP: Int; val SMS: Int; val DANGER: Int; val ON_FILL: Int }
    object Radius { const val CARD = 24; const val PANEL = 8; const val BUBBLE = 16; const val BADGE = 8 }   // dp; hap = yükseklik/2
    object Space { const val XXS = 4; const val XS = 8; const val SM = 12; const val MD = 16; const val LG = 20 }
    object Size { const val TOUCH = 48; const val CHIP = 40; const val BUTTON = 48; const val BIG_BUTTON = 64; const val ICON = 20
        const val ICON_LARGE = 24; const val CARD_MAX_WIDTH = 560; const val CARD_SIDE_MARGIN = 12; const val ELEVATION_CARD = 12; const val ELEVATION_HUD = 8 }
    enum class TextRole(val sp: Float, val weight: Int, val lineMultiplier: Float) {
        TITLE(17f, 600, 1.2f), BODY_LARGE(16f, 400, 1.4f), BODY(15f, 400, 1.3f), LABEL(14f, 600, 1.2f), CAPTION(13f, 400, 1.3f), MICRO(12f, 600, 1.2f) }
    enum class Tone { PRIMARY, NEUTRAL, TEXT, CALL, WHATSAPP, SMS, DANGER }
    enum class Status { OK, WARNING, ERROR, INFO }
    enum class Position { TOP, BOTTOM, CENTER }
    enum class Width { CARD, FULL }

    fun dp(context: Context, value: Number): Int
    fun font(context: Context, weight: Int): Typeface          // 400/600/800 Manrope, önbellekli; hata olursa sans-serif-medium
    fun animationScale(context: Context): Float
    fun text(context: Context, p: Palette, role: TextRole, value: CharSequence = "", color: Int = p.onSurface, maxLines: Int = Int.MAX_VALUE): TextView
    fun card(context: Context, p: Palette, radiusDp: Int = Radius.CARD): LinearLayout
    fun panel(context: Context, p: Palette): LinearLayout
    fun header(context: Context, p: Palette, title: String, onClose: (() -> Unit)?, dragHandle: Boolean = false,
        leading: View? = null, subtitle: String? = null): LinearLayout
    fun closeButton(context: Context, p: Palette, onClick: () -> Unit): ImageButton
    fun iconButton(context: Context, p: Palette, @DrawableRes icon: Int, description: String, onClick: () -> Unit, tint: Int = p.muted): ImageButton
    fun chip(context: Context, p: Palette, label: String, selected: Boolean = false, @DrawableRes icon: Int? = null, onClick: () -> Unit): TextView
    fun button(context: Context, p: Palette, label: String, tone: Tone, @DrawableRes icon: Int? = null, heightDp: Int = Size.BUTTON, onClick: () -> Unit): TextView
    fun wrapRow(context: Context, spacingDp: Int = Space.XS): WrapLayout
    fun inputRow(context: Context, p: Palette, hint: String, sendDescription: String, onSubmit: (String) -> Unit): InputRow
    class InputRow(val root: LinearLayout, val field: EditText, val send: ImageButton)
    fun statusLine(context: Context, p: Palette, status: Status, text: String): LinearLayout
    fun loadingDots(context: Context, p: Palette): View
    fun countdownBar(context: Context, p: Palette, durationMs: Long, onDone: () -> Unit): CountdownBar
    fun dismissibleWindow(context: Context, onDismiss: () -> Unit, closeOnOutside: Boolean = true): FrameLayout
    fun layoutParams(context: Context, position: Position, focusable: Boolean, width: Width = Width.CARD,
        type: Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY): WindowManager.LayoutParams
    fun liftAboveKeyboard(root: View)
    fun dragHandler(wm: WindowManager, root: View, lp: WindowManager.LayoutParams): View.OnTouchListener
    fun statusBarHeight(context: Context): Int   // yedek 24 dp
    fun navBarHeight(context: Context): Int
    fun animateIn(view: View, from: Position)
    fun animateOut(view: View, to: Position, end: () -> Unit)
    fun ripple(p: Palette, radiusPx: Float?): RippleDrawable
    fun toast(context: Context, text: String)    // her zaman LENGTH_SHORT
    fun openApp(context: Context, route: String) // MerkezDeepLink.open
}
class WrapLayout(context: Context) : ViewGroup   // sararak dizer; yatay kaydırma yok
class CountdownBar(context: Context) : View { fun cancel() }
```

**Paletler (ARGB)**

| Ad | Koyu | Açık |
|---|---|---|
| surface | 0xF7232630 | 0xFAFBF9F5 |
| surfaceInner | 0x0FFFFFFF | 0xFFF1EDE6 |
| field | 0x14FFFFFF | 0xFFEBE7DF |
| stroke | 0x1FFFFFFF | 0x1F1C1B1A |
| onSurface | 0xFFE6E3DE | 0xFF1C1B1A |
| muted | 0xB8E6E3DE | 0xFF55524D |
| hint | 0x99E6E3DE | 0xFF6F6B65 |
| accent | 0xFFB9B2FF | 0xFF4B3FD6 |
| onAccent | 0xFF251C86 | 0xFFFFFFFF |
| accentContainer | 0x33B9B2FF | 0xFFE4E0FF |
| onAccentContainer | 0xFFE4E0FF | 0xFF171067 |
| success | 0xFF81C995 | 0xFF2E7D32 |
| warning | 0xFFF2B65C | 0xFF8A5A00 |
| danger | 0xFFFFB4AB | 0xFFB3261E |
| scrim | 0x99000000 | 0x66000000 |
| ripple | 0x33FFFFFF | 0x1F000000 |

Sabit renkler (iki modda da): CALL 0xFF2E7D32, WHATSAPP 0xFF075E54, SMS 0xFF3C4043, DANGER 0xFFB3261E (Durdur, Reddet, kayıt), ON_FILL beyaz.

**Hangi overlay hangi paleti kullanır**
- Etkileşimli kartlar sistem temasını izler: Ekrana sor, ajan kartları, Ekrandaki numaralar, Görüşme sonu, Kısayollar paneli.
- HUD'lar her iki temada koyudur: durdurma hapı, Son uygulamalar, karusel, ses balonu.
- Kullanıcının seçtiği mikrofon renkleri ve imleç biçimleri olduğu gibi kalır.

**Ölçüler**
- Kart: köşe 24, dolgu 16 yatay / 16 üst / 12 alt. İç panel köşesi 8 (24 − 16).
- Çip: görünen 40, dokunma 48. Düğme 48, büyük düğme 64.
- Kart genişliği `min(ekran − 24 dp, 560 dp)`.
- Gölge: kart 12, HUD 8.
- Yazı en küçük 12 sp; `includeFontPadding = false`.
- Giriş animasyonu 180 ms (bağlandığı kenardan 12 dp + saydamlık), çıkış 120 ms; ölçek 0 ise yok.

**Yerleşim (tek el)**

| Konum | Overlay'ler |
|---|---|
| BOTTOM, klavyenin üstünde | Ekrana sor, ajan istem ve sonuç kartları, Ekrandaki numaralar, Kısayollar paneli |
| TOP | Ajan durdurma hapı (ajan uygulamanın alt çubuğuna dokunuyor), Görüşme sonu kartı |
| CENTER | Karusel |
| Altta %18 bant | Gelen arama düğmeleri |

**Kurallar**
- Her dokunulabilir View dalga, contentDescription ve (gerekiyorsa) stateDescription taşır.
- Glif yerine drawable kullanılır: ⠿ ✕ ⚙ ⚠ ve harf avatarları drawable olur.
- Çip sıraları `wrapRow` ile sarar; HorizontalScrollView kullanılmaz.
- Kartta en çok bir PRIMARY. Fazlası kart içinde açılan bir 'Diğer' çipine girer.
- Ham istisna, HTTP ya da İngilizce API metni, model adı ve $ overlay'de görünmez.
- Kart açıkken mesaj kart içinde `statusLine` olur; Toast yalnız kart yokken. Ayar gerektiren mesajın yanında 'Ayarları aç' (`openApp(route)`) düğmesi olur.

---

## 6. Bildirimler

Hepsi `MerkezNotifier` üzerinden gönderilir: `mz_stat_*` simge, marka rengi, dokununca ilgili ekran, türe göre sabit kimlik. Başlıkta 'MyUygulama' yazılmaz.

| Tür | Başlık | Metin | Dokununca |
|---|---|---|---|
| Güncelleme hazır | 'Güncelleme hazır: 0.301' | 'Kurmak için dokun.' | kurulum (bugünkü) |
| Yeni sürüm | 'Yeni sürüm var: 0.301' | 'Kurmak için dokun.' | kurulum |
| Güncellendi | 'Güncellendi: 0.301' | sürüm notunun ilk maddesi, yoksa 'Yeni sürüm kuruldu.' | `guncelleme` |
| Kurulum hatası (Toast yerine) | 'Güncelleme kurulamadı' | 'Yeniden denemek için dokun.' | `guncelleme` |
| Kenar ve imleç durdu | 'Kenar ve imleç durdu' | 'Yeniden açmak için dokun.' Uzun metin: 'Kenar hareketleri, tek elle imleç ve sesli yazma şu an çalışmıyor.' **İstisna metni yok.** 'Ayrıntı' eylemi `sorun_giderme`'ye götürür. | sistem erişilebilirlik ayarı |
| Zamanlanmış görev | 'Zamanlanmış görev tamamlandı' / '… bilgi bekliyor' / '… durduruldu' / '… yapılamadı' / '… başlatılamadı' | '<görev>: <tek satır sonuç>.' (kimlik = görev kimliği) | `ekran_ajani` |
| Sesli yazma | 'Dinleniyor' | 'Bitirmek için mikrofona dokun.' + 'Bitir' eylemi | — |
| Takvim | görünümde 'Kasım 2026' | '28 Kasım Cumartesi' | — |

Kanal adları: Güncellemeler · Takvim · Kenar ve imleç uyarıları · Zamanlanmış görevler · Sesli yazma.

---

## 7. Yazı, birim ve sözlük

### 7.1 Ses ve noktalama
- 'Sen' diye hitap edilir; kısa ve sade.
- Cümle düzeni; BÜYÜK HARF yok ('Öneriler', 'Eserler'). Türkçe büyük/küçük dönüşümü `Locale("tr")` ile yapılır, sıralama `Collator(tr)` ile.
- **Nokta konmaz:** başlık, düğme, satır başlığı, tek cümlecik özet, snackbar.
- **Nokta konur:** çok cümleli yardım, pencere gövdesi, bildirim metni.
- '…' yalnız süren iş ('Kaydediliyor…') ve ardından seçim açılan etiket ('Başka model…') içindir.
- Yol tarifinde '›' kullanılır, '→' kullanılmaz. Yol tarifinden çok 'Ayarları aç' düğmesi tercih edilir.
- '(adsız kitap)' ve '(başlıksız)' yerine soluk renkte 'Adsız'.

### 7.2 Sayılar
- Yüzde işareti başta: '%6'. Ondalık virgül: '0,35 sn', '1,5×'. Binlik nokta: '3.000'.
- Saat 24'lük: '14:20'. Tarih: '28 Kasım', başka yıl ise '28 Kasım 2025'; 'bugün 14:20', 'dün 09:05'.
- Kısa gün adı: Pzt Sal Çar Per Cum Cmt Paz; dar ızgarada Pt Sa Ça Pe Cu Ct Pz.
- Sayıdan sonra ad tekildir: '12 kelime', '3 izin eksik'.
- Sürüm: 'Sürüm 0.297'; güncellemede '0.297 → 0.301 · 12 MB'.
- Para birimi yalnız Ekran ajanı › Harcama'da: '≈ 0,05 $'.

### 7.3 Birim eşlemesi (saklanan değer, aralık ve adım aynı)

**Kenar hareketleri**

| Eski | Yeni ad | Denetim | Uçlar | Gösterilen değer |
|---|---|---|---|---|
| Kalınlık 2–16 dp | Şerit genişliği | Slider | İnce ↔ Kalın | Çok ince / İnce / Orta / Kalın / Çok kalın |
| Uzunluk 60–500 / 20 | Şerit boyu | Slider + ⓘ (geri hareketiyle çakışma) | Kısa ↔ Uzun | '%35' (ekran yüksekliğinin) |
| Dikey konum −300..300 / 20 | Şeridin yeri | Slider | Aşağıda ↔ Yukarıda (işaret yönü kodda doğrulanır) | 0'da 'Ortada' |
| Saydamlık 0–100 (aslında opaklık) | Görünürlük | Slider | Görünmez ↔ Belirgin | '%6'; özet 'Görünmezken de dokunuşu algılar' |
| Uzun basma süresi 100–800 / 10 ms | Basılı tutma süresi | Slider, 'Uzun basınca' altında bağımlı | Kısa ↔ Uzun | '0,35 sn' |
| Yön ayrımı | Yön ayrımı | Slider + açı çizimi önizleme | — | '45°' |
| Ses yüksekliği 5–100 / 5 | Bip sesi düzeyi | Slider | Kısık ↔ Yüksek | '%15' |
| Titreşim çipleri | Titreşim gücü | Segment Hafif \| Orta \| Güçlü | — | — |

**Tek elle imleç**

| Eski | Yeni ad | Denetim | Uçlar | Gösterilen değer |
|---|---|---|---|---|
| En 60–320 | Tutamak genişliği | Slider | Dar ↔ Geniş | kelime |
| Kalınlık 8–56 | Tutamak kalınlığı | Slider | İnce ↔ Kalın | kelime |
| Alttan yukarı 0–1200 / 10 | Alttan uzaklık | Slider | Dipte ↔ Yukarıda | 0'da 'Dipte', yoksa '%12' |
| Yatay kayma −300..300 | Yatay yer | Slider | Solda ↔ Sağda | 'Ortada' |
| Saydamlık | Görünürlük | Slider | Görünmez ↔ Belirgin | '%40' |
| Hassasiyet 10–40 / 2 ('×10') | İmleç hızı | Slider | Yavaş ↔ Hızlı | '1,5×' |
| İzin rengi | İz rengi | ColorSwatchRow | — | — |

**Uygulama geçişi**
- İki sayfadaki iki etiket tek ayar olur: 'Kaç uygulama arasında geçilsin', segment 2 | 3 | 4.

**Kelimeler**
- Fırlatma eşiği 'N dp' → 'Kaydırma mesafesi': Slider, Kısa ↔ Uzun, kelime değer.
- Yazı boyutu → 'Kart yazı boyutu': '%110'.
- Günlük yeni kelime → Stepper '10 kelime'; 0 ise 'Yok'.
- 'Tekrar günleri: 1, 3, 7, 30, 120' → ⓘ 'Tekrar nasıl işler?'.

**Okuyucu Görünüm**
- Yazı boyutu → Slider + 'Aa' örneği; kelime değer.
- Kenar boşluğu → Slider, Dar ↔ Geniş.

**Altyazı**
- 'Zorluk eşiği: 60' → 'Zorluk': Slider (sürekli korunur), Kolay ↔ Zor. Değer kova kelimesi; aramadan sonra '· 42 kelime'.
- Satırdaki ham puan → rozet 'Zor' / 'Çok zor'.

**Diğerleri**
- Kapsam '− 500 / + 500' → Stepper 'Bildiğini varsaydığım: 3.000 kelime'.
- Alışkanlık 'Haftada N kez' → 'Haftada birkaç gün' + Stepper '3 gün'. Seri birimi `streakLabel`'dan ('5 gün' / '3 hafta').
- Aramalar kart süresi → segment 3 sn | 5 sn | 10 sn | Kapanmasın.
- Ajan 'N bin token · ~x $' → Harcama alt penceresinde '≈ x $'; tokenlar yalnız Sorun giderme'de.
- Hap metni '3 · Haiku düşünüyor…' → 'Adım 3 · düşünüyor…'.

### 7.4 Sözlük — bir kavram, bir kelime

| Alan | Terimler |
|---|---|
| Bölümler | Kitaplık · Kelimeler · Okuma listesi · Diğer · Eşitleme · Anahtarlar ve modeller · Ekran ajanı · Sorun giderme · Kenar ve imleç (erişilebilirlik hizmetinin bütünü; 'Servis' kullanılmaz) · Bildirim erişimi · Kısayol çubuğu · Uygulama geçişi · Sesli yazma |
| Kalemler | Mavi = **Kelime**, kırmızı = **İfade** ('cümle' ve 'madde' kullanılmaz). Süzgeç adı 'Tür'. |
| Kararlar | Öğrendim · Çalıştım · **Sonra** (eski 'Geç') · Önemsiz |
| Okuma | makale, alıntı, eser (kitap ya da film), bölüm (kitap), kısım (altyazı), kapak, **eser bilgisi** ('künye' değil), **İçindekiler** ('indeks' değil) |
| Hesaplar | anahtar (API key), jeton (token), 'Bağlı' / 'Kurulmadı', '(isteğe bağlı)' ('opsiyonel' kullanılmaz) |

**Fiiller — bir eylem, bir fiil:**
- Ekle: ekleme.
- Kaydet: kalıcılaştırma; sayfa kaydetme.
- Sil: veriyi yok etme.
- Kaldır: listeden çıkarma ya da bağlantıyı kesme (kısayol, işaret, anahtar, kapak, gizli uygulama).
- Geri al · Vazgeç (form iptali, solda) · Kapat (bilgi) · Yenile · Yeniden dene · Bağlantıyı dene ('sına' değil) · İzin ver · Aç (sistem sayfası) · Güncelle · Kopyala ('Kopyalandı') · Devam et · Oluştur ('Çıkar' değil).
- 'Tamam' yalnız bilgi alt penceresinde.

### 7.5 Yeniden adlandırma tablosu

**Gezinti ve sayfalar**
- Daha → Diğer
- Pocket → Okuma listesi
- Senkronizasyon → Eşitleme
- '1. Yol' → 'Nasıl eşitlensin?'
- 'Şimdi senkronla' → 'Şimdi eşitle'
- '3. Kurtarma anahtarı' → 'Eşitleme anahtarı'
- Yapay zekâ → 'Anahtarlar ve modeller' + 'Ekran ajanı'

**İzinler**
- 'Myuygulama (kenar hareketleri ve imleç)' → 'Kenar ve imleç (erişilebilirlik)'
- 'Kullanılmayınca izinleri kaldırma' → 'İzinler geri alınmasın'
- 'Pil kısıtlamasından muaf tut' → 'Arka planda kapanmasın'
- 'Tam zamanlı alarm' → 'Tam saatinde hatırlatma'
- 'Kullanım erişimi' → 'Son uygulamaları görme'
- 'Merkez/' klasörü → 'MyUygulama klasörü'

**Servis ve bekçi**
- 'Servis açık/kapalı' → 'Kenar ve imleç açık/kapalı' ya da 'Bildirim erişimi açık/kapalı'
- 'Uyar ya da geri aç' → 'Kapanırsa uyar ve yeniden açmayı dene'
- 'ADB yetki zaman aşımını kapat' → 'ADB yetkisi süresiz kalsın'
- 'Son çökme' → 'Son çökme raporu'
- Kanal 'Erişilebilirlik bekçisi' → 'Kenar ve imleç uyarıları'

**Kenar, imleç, uygulama geçişi**
- 'Son uygulamalar için MyUygulama'nın panelini kullan' → 'Kendi son uygulamalar panelini kullan'
- 'Gösterilmeyecek uygulamalar' → 'Panelde gösterilmeyecekler'
- 'Bir öncekine sistemin hızlı geçişiyle dön' → 'Sistemin hızlı geçişini kullan' (rozet 'Deneysel')
- '⚙  Ayarlar' (panel) → 'Uygulama bilgisi'
- 'Temizle' (panel) → 'Tümünü temizle'

**Aramalar ve süzgeç**
- 'Görüşme bitince WhatsApp / SMS kartı' → 'Görüşme sonu mesaj kartı'
- 'Gelen aramada Cevapla / Reddet aşağıda' → 'Cevapla ve Reddet aşağıda dursun'
- 'Business' → 'WA Business'
- 'Gizlenenler' → 'Kurallar'
- 'Elle kural ekle' → 'Kural ekle'

**Yapay zekâ ve ajan**
- 'Opus planlasın' → 'Zor işte önce plan yapılsın'
- 'Takılınca güçlü model devralsın' → 'Takılırsa güçlü modele geç'
- 'MERKEZ_TOKEN' → 'Erişim jetonu'
- 'Web uygulaması URL'si' → 'Köprü adresi'
- 'Merkez_Ajan_Hafiza.md' / 'Ajan hafızası' → 'Ajan notları'
- 'Hafızayı kaydet' → 'Kaydet'
- 'Ajanın çalışabileceği bankalar' → 'Bankalar'
- 'Ekran ajanı harcaması' → 'Harcama'
- 'Ekran ajanı günlüğü' → 'Ajan günlüğü'
- 'Seçim / bilgi gerekiyor' → 'Senden bilgi bekliyor'
- 'Hata oluştu' → 'Yapılamadı'
- 'Güvenlik için durduruldu' → 'Güvenlik için durdu'
- 'Daha akıllı dene' → 'Daha güçlü modelle dene'
- 'Görüntü: Akıllı / Her adım' → 'Ekran görüntüsü: Gerektiğinde / Her adımda'
- Model kimlikleri → Hızlı / Dengeli / Güçlü (+ 'Başka model…')

**Altyazı**
- 'Ayar' → dişli 'Altyazı ayarları'
- 'N maddeyi ekle' → 'Seçilenleri ekle (N)'
- 'Altyazıyı ekle' → 'Kitaplığa ekle'
- 'Bağlantıyı sına' → 'Bağlantıyı dene'

**Kitaplık ve okuyucular**
- 'EPUB yükle' → 'Ekle' (Dosyadan kitap / Film altyazısı ara)
- 'Kapağı internetten getir' → 'Kapağı otomatik bul'
- 'İnternette kapak ara' → 'Kapağı tarayıcıda ara'
- 'Kapak seç' → 'Galeriden kapak seç'
- 'Künye' → 'Eser bilgisi'
- 'Çıkar' → 'Oluştur'
- 'Yeniden tara' → 'Dosyayı yeniden oku'
- 'İndeks' → 'İçindekiler'
- Film için 'Bölüm' → 'Kısım'

**Okuma listesi ve TextAction**
- 'Sayfa kaydet' / 'Pocket'a kaydet' → 'Makale kaydet' / 'Okuma listesine kaydet'
- TextAction 'Ekle' → 'Kelimelere ekle'
- Seçim menüsü etiketi → 'Anlamına bak'

**Kelimeler**
- 'Ayar' → 'Kelime ayarları'
- 'Sil (N)' → 'Listedekileri sil…'
- 'Fırlatma eşiği' → 'Kaydırma mesafesi'
- 'Kendim' → 'Elle eklediklerim'
- 'Listeden' → 'Yüklenen listeler'
- 'Seçtiklerim' → 'Başka uygulamalardan'
- 'Mavi yap (kelime)' / 'Kırmızı yap (cümle)' → 'Kelime olarak işaretle' / 'İfade olarak işaretle'
- 'Bilgiyi yenile' → 'Anlamı yeniden getir'
- 'Örnek çoğalt' → 'Daha çok örnek'
- 'Eser künyesini yenile' → 'Eser bilgisini yenile'
- 'Karıştırma' → 'Sık karıştırılan'
- 'Kökendaş' → 'Aynı kökten'
- 'Eşdizim' → 'Birlikte kullanılanlar'
- 'Sorun' (alan) → 'Soru', yer tutucu 'Bu kelimeyle ilgili ne sormak istersin?'
- '+ örnek' → 'Örnek ekle'
- 'ÖĞRENDİM' vb. → 'Öğrendim' vb.

**Alışkanlıklar ve güncelleme**
- 'Haftada N kez' → 'Haftada birkaç gün'
- 'Arşivle' → 'Arşive kaldır'
- 'Arka planda sürsün' → 'Arka planda devam et'
- 'İndir ve kur' → 'Güncelle'

### 7.6 Hata kalıpları

| Durum | Metin | Düğme |
|---|---|---|
| İnternet yok | 'İnternet bağlantısı yok. Bağlanınca yeniden dene.' | 'Yeniden dene' |
| Anahtar yok | 'OpenAI anahtarı eklenmemiş.' | 'Anahtar ekle' (derin bağlantı) |
| Sunucu cevap vermiyor | 'Yapay zekâ şu an cevap vermiyor. Biraz sonra yeniden dene.' | — |
| Makale | 'Bu sayfa okunamadı. Bazı siteler yazıyı yalnız tarayıcıda gösteriyor.' | — |
| Güncelleme | 'Denetlenemedi. İnternet bağlantını kontrol et.' / 'İndirme yarıda kaldı.' / 'Kurmak için ‘Bilinmeyen uygulamaları yükle’ izni gerekiyor.' | — |
| Altyazı | 'OpenSubtitles hesabı bağlı değil.' / 'Bu film için altyazı bulunamadı.' | 'Bağla' (ilki için) |
| Sesli yazma | 'Ses yazıya çevrilemedi. Biraz sonra yeniden dene.' / 'Mikrofon izni yok.' | — |

**Boş durum kalıbı:** 3–5 kelimelik başlık, tek cümle ve sonraki adım varsa tek düğme. Örnek: 'Henüz kelime yok' / 'Kitapta ya da makalede bir kelimeye dokunup işaretle.' [Kelime ekle].

---

## 8. Ekran planları (özet; ayrıntı iş paketlerinde)

### Diğer
§2.3'teki tablo.

### İzinler
- `MerkezScreen('İzinler', onBack)`.
- Üstte StatusCard: 'Bütün izinler verildi' ya da '3 izin eksik'.
- Gruplar: Temel · Kenar, imleç ve ekran · Telefon · Takvim ve hatırlatma · Dosyalar ve güncelleme · Geliştirici.
- Satırda gerekçe görünür özet olur.
- Sağ öğe: eksikse tonlu 'İzin ver' / 'Aç', verildiyse Check + 'Verildi'. Genişlik sabit, başlık kaymaz.
- 'Kenar ve imleç' satırının altında bağımlı bekçi anahtarı.

### Eşitleme
- StatusCard 'Son eşitleme: bugün 14:20'.
- Segment 'Nasıl eşitlensin?': Aynı Wi-Fi | Klasör | GitHub.
- Seçilen yolun grubu (GitHub = `CredentialCard`, jeton maskeli).
- 'Eşitleme anahtarı': gösterme alt penceresi; başka anahtarı kullanmak onay ister.
- Altta yapışık 'Şimdi eşitle'.

### Güncelleme penceresi
- Tipli durumlar: Denetleniyor · Güncel · İnternet yok · Var · İniyor (%) · Kuruluyor · Hata.
- '0.297 → 0.301 · 12 MB'.
- Sürüm notunun başlığı titleSmall, gövdesi bodyMedium onSurface.
- İki düğme: sol 'Sonra' / 'Arka planda devam et' / 'Kapat'; sağ 'Güncelle' / 'İzin ver' / 'Yeniden dene' / 'Denetle'.

### Kenar hareketleri
- ServiceBanner.
- 'Şerit': ana anahtar, kenarlar (en az biri), genişlik, boy, yer, görünürlük.
- 'Hareketler': beş ChoiceRow; 14 eylem simgeli ChoiceSheet'te, 'Uygulama aç' AppPickerSheet'e geçer. 'Basılı tutma süresi' bağımlı satır; 'Yön ayrımı'.
- 'Geri bildirim': titreşim + güç, bip + düzey.
- 'İlgili': Uygulama geçişi ›.

### Tek elle imleç
- ServiceBanner.
- 'İmleç': ana anahtar en üstte.
- 'Tutamak': 5 kaydırıcı.
- 'Görünüm': biçim döşemeleri, İz rengi, İmleç hızı.
- 'Üst köşeler': perde + bağımlı satır.
- 'İlgili': Kısayol çubuğu ›, Sesli yazma ›, Uygulama geçişi ›.

### Kısayol çubuğu, Uygulama geçişi, Sesli yazma
Yeni sayfalar; §2.4'teki içerikleri taşır.

### Aramalar
- 'Görüşme sonu' (anahtar + bağımlı süre segmenti).
- 'Gelen arama' (anahtar + üç izin StatusLine'ı, her zaman görünür).
- 'Kısayol' (Numaralar kısayolu anahtarı; kaldırılabilir).

### Bildirim süzgeci
- ServiceBanner('Bildirim erişimi', restrictedHint).
- 'Kurallar': uygulama ikonlu satırlar, çöp kutusu + geri al, 'Kural ekle'.
- 'Son bildirimler' (Yenile).
- Kural alt penceresinde uygulama seçimi.

### Anahtarlar ve modeller
- 'Yapay zekâ': OpenAI / Gemini / Claude `CredentialCard` + Model ChoiceRow.
- 'Google köprüleri': İş hesabı, Kişisel hesap; e-posta özet satırında.

### Ekran ajanı
- 'Ajan' (Gemini | Claude + anahtar uyarısı).
- 'Zamanlanmış görevler'.
- 'Bankalar' (güvenlik cümlesi görünür dipnot).
- 'Harcama' ›.
- Gelişmiş (plan, devralma, Ajan notları ›).

### Altyazı arama
- Kurulmamışsa StatusCard + 'Bağla'.
- Dil segmenti; film adı (Ara klavye) + yıl (sayı klavyesi).
- Zorluk kaydırıcısı; eş kartı (StatusLine).
- Seçim satırları (bütün satır işaretlenir) ve 'Tümünü seç'.
- Altta yapışık 'Seçilenleri ekle (30)' + 'Kitaplığa ekle'.

### Kitaplık
- FAB 'Ekle' → alt pencere (Dosyadan kitap / Film altyazısı ara).
- Tümü | Kitaplar | Filmler segmenti, 'Okumaya devam et' kartı.
- Sabit yükseklikli kart; ⋮ → gruplu ActionSheet.
- Okuyucu: ReaderChrome (geri, başlık, İçindekiler alt penceresi, Görünüm).

### PDF ve makale
- Aynı ReaderChrome. PDF'de 'Kenar' ve 'Kilit' geçiş düğmeleri, 'Sayfaya git', yalnız tema Görünüm'ü.
- Makale sürükleyicidir; kaydırma konumu saklanır.
- Seçim kutusu okuyucu temasında alt pencere olur.

### Kelimeler
- MerkezScreenColumn, başlık 'Kelimeler', alt başlık '<kapsam> · Bugün 12 tekrar'.
- Çubukta Süzgeç, Kart/Liste, Ekle ve ⋮.
- Mod çipleri: Tekrar, Yeni, Tümü, Öğrendiklerim, Önemsiz.
- Destede alt karar çubuğu: ← Çalıştım · ↓ Önemsiz · ↑ Öğrendim · Sonra →. Karar snackbar'la geri alınabilir.
- Arama ve harf başlıklı liste; alt pencere menüler.

### Kelime kartı
- Kapalı yüz: kelime Literata.
- Açık yüz: anlam önce, sonra tanım, alıntı, örnekler, etiketli bloklar, görsel en sonda.
- Yapay zekâ eylemleri altta tek sıra; anahtar yoksa 'Anahtar ekle'.

### Widget
- Merkez renkleri.
- Sözcüğe dokununca anlam açılır; 'Bilemedim' / 'Bildim'.
- Kayıt sürerken düğmeler kilitlenir.

### Alışkanlıklar
- Tek özet kartı 'Bugün 2/5'.
- Gün harfli hafta şeridi; ⋮ ActionSheet; 'Arşiv' görünümü.
- Detayda iki adımlı işaretleme.
- Ekleme alt penceresi (radyo sıklık, yuvarlak gün düğmeleri, renk).

### Okuma listesi
- Segment 'Makaleler | Alıntılar 12'; düz satırlar; Öneriler; FAB 'Makale kaydet'.
- Alıntı açma hatası ve tür süzgeci düzeltilir.

### TextAction
- Pencere kabuğu, yapışık alt düğmeler, 'Tür' segmenti.
- Ortak WordChipGroup.
- 'Kelimelere ekle' başarıyla 'Eklendi'ye döner.
- Anahtar yoksa 'Ayarları aç'.

### Takvim bildirimi
- Ay başlığı, gün adları satırı, 48 dp oklar.
- Bugün rengi marka rengi.
- 'Bugün' düğmesi yalnız başka aydayken görünür.

### Overlay'ler
§5'e göre.

---

## 9. Paketler arası sözleşme ve ortak kurallar

1. **Sıra:** Önce `kit` tek başına çalışır. Sonra diğer bütün paketler paralel çalışır; dosya listeleri ayrıktır.
2. **Dosya sınırı:** Paket yalnız kendi dosya listesindekileri değiştirir. Okumak serbesttir.
3. **Kit API'si sabittir.** Eksik görülürse paket kendi dosyasında `private` yardımcı yazar; kit dosyasına dokunmaz.
4. **Korunacak public API'ler (imza değişmez, yalnız isteğe bağlı parametre eklenebilir):**
   - `permissionSpecs()`, `PermissionSpec.isGranted`, `Context.isAccessibilityServiceOn`, `Context.hasPermission`
   - `TakvimBildirimi.acikMi/ayarla`
   - `UpdateViewModel.uiState`: `currentVersion`, `available: UpdateInfo?` (`versionName`), `promptOnLaunch`, `checkOnLaunch()`, `dismissLaunchPrompt()`, `check()`
   - `UpdateDialog(onDismiss, viewModel, fromLaunch)`
   - `AccessibilityGuard`'ın bütün public fonksiyonları
   - `CallButtons.lastSeen`, `AgentLog.saved/clear`, `AgentUsage` public API'si (dosyaya dokunulmaz)
   - `AgentScheduler`'ın iş listesi API'si, `BankAccess` API'si
   - `VoiceTyping.COLORS` (liste aynen kalır)
   - `QuickCursorSettings` ve `GestureSettings` anahtarları
   - `WordCard(...)` imzası (+ kitin eklediği `onOpenAiSettings`)
   - `HighlightableParagraph`, `SelectionPreview`, `SelectionDialogs` ve `ColorPickerDialog` public imzaları
   - `ReaderDisplayDialog` imzası (+ `themeOnly`)
   - §2.6'daki bütün composable imzaları
5. **Yasaklar** (yeni ve değişen kodda):
   - `typography.bodyLarge` ile okuma içeriği
   - `FontWeight.Bold`, kesirli sp
   - `Color(0x…)` (özellik kodunda), `RoundedCornerShape(n.dp)`, `MerkezSpacing` dışı boşluk (sabit ölçüler `MerkezSizes`'ten)
   - Compose ekranında `Toast`
   - Bilginin tek yolu `longPressHint`
   - Görünür metinde 'Merkez', 'dp', 'ms', '×10'
   - `horizontalScroll` ile düğme ya da çip sırası
   - `Modifier.pressable`
6. **Yorumlar** Türkçedir ve 'neden'i anlatır.
7. **Commit ve gönderim yok;** orkestra birleştirir. `git add -A` kullanılmaz.
8. **Entegrasyon sonu:** `LegacySettingsControls.kt` ve `MerkezPress.kt` artık hiçbir yerde kullanılmıyorsa silinir. `LongPressHint.kt` kullanılmıyorsa silinir. `DESIGN.md` köke konur.

## 10. Doğrulama

- **Derleme:** `./gradlew :app:compileDebugKotlin` (SDK yoksa atlanır; CI doğrular).
- **Paket başına grep:** Kendi dosyalarında aşağıdakiler sıfır sonuç vermeli:
  - `typography.bodyLarge` (okuma dışı)
  - `FontWeight.Bold`
  - `RoundedCornerShape(`
  - `Color(0x` (feature kodunda)
  - `Toast.makeText` (Compose dosyalarında)
  - `longPressHint(`
  - ' dp"' / ' ms"' gibi birim ekleri
- **Elle bakılacaklar** (Honor X9b, açık ve koyu tema):
  - Diğer'de tek yazı tipi var.
  - Alt sayfalarda üst boşluk tek kat.
  - Ayar değerlerinde birim yok.
  - Overlay kartları Manrope ile ve alttan açılıyor.
