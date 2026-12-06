# MyUygulama

Tek kişilik bir Android uygulaması: kitap ve film altyazısı okurken
bilinmeyen kelimeleri işaretleyip tekrar programıyla çalışmak.

**Uygulamanın adı "MyUygulama"** (bitişik; kullanıcı 2026-12-06: "hiçbir
şekilde Merkez geçmesin"). Kullanıcıya görünen hiçbir yerde (uygulama adı,
bildirimler, ekran yazıları, pano etiketi, erişilebilirlik servisi, sürüm
başlığı, web sürümü, Drive'daki klasör/dosya adları, Apps Script) "Merkez"
yazmaz. Kodda sınıf adları (`MerkezIcons`, `MerkezSettings`…) ve telefon
içindeki gizli kayıt adları (`merkez_*` SharedPreferences, `merkez.db`)
görünmediği ve değişirse veri silineceği için olduğu gibi kalıyor. Drive
köprüsü (`scripts/MyUygulamaAjan.gs`) eski `MerkezAjan` klasörünü ve
`Merkez_Ajan_*.md` dosyalarını ilk çağrıda yeni ada taşıyor.

- Paket: `com.ahmety.uygulama`
- Geliştirme dalı: `claude/android-personal-management-app-1icryt`
- Dağıtım: dala her gönderim GitHub Actions'ı çalıştırır; imzalı APK
  GitHub Releases'e düşer (`my-uygulama-<sürüm>.apk`; 296'ya kadar `merkez-`). Sürüm numarası çalıştırma
  numarasından gelir.
- Yerel derleme: 2026-11-24'te `dl.google.com` açıktı. SDK komut satırı
  araçları geçici klasöre kurulup `ANDROID_HOME` ile `./gradlew
  :ofis:assembleRelease` yerelde geçti. Kapalıysa doğrulama yalnızca CI'da.

## Değişikliği biriktirme

Bazı değişiklikler bir sürüm çıkarmaya değmeyecek kadar küçük: bir yazının
metnini düzeltmek, bir düğmenin adını değiştirmek, gereksiz bir satırı
kaldırmak. Bunlar için ayrı bir derleme başlatmak hem beş dakika hem de
telefona kurulacak yeni bir APK demek.

**Anahtar kelime: `biriktir`**

Kullanıcının iletisinde `biriktir` geçiyorsa (eş anlamlıları: `acelesi yok`,
`sonraki sürüme`) o değişiklik için sürüm çıkarılmaz:

1. Değişiklik normal şekilde yapılır.
2. Commit iletisinin **son satırına** `[skip ci]` eklenir. GitHub bu işareti
  gören gönderimde iş akışını hiç başlatmaz.
3. Gönderim yine de yapılır — iş kaybolmasın ve dal geride kalmasın diye.
4. Kullanıcıya "biriktirildi, bir sonraki sürümde gelecek" denir. Bağlantı
  verilmez, derleme beklenmez.

**Biriktirilenleri çıkarmak:** kullanıcı `yayınla` derse ya da anahtar kelime
taşımayan bir istek gelirse, o gönderim `[skip ci]` taşımaz ve tek bir
derleme o ana kadar biriken her şeyi birden yayınlar.

Önemli ayrıntı: GitHub yalnızca **en son commit'in** iletisine bakar. Bu
yüzden biriken commit'lerin hepsinde işaretin bulunması gerekmez; yeter ki
biriktirme sırasındaki son commit taşısın, yayınlama sırasındaki taşımasın.

**Tuzak:** GitHub işareti iletinin *herhangi bir yerinde* arıyor, yalnızca
son satırında değil. Bu yüzden işaretten söz eden bir cümle bile derlemeyi
iptal ediyor — bir kez oldu, "künye satırları (… ) nota ait değil" diye
yazan bir madde yüzünden sürüm çıkmadı. İşaretten bahsedilecekse adı
yazılmadan bahsedilmeli.

## Commit iletisi = sürüm notu

Sürüm notu doğrudan commit iletisinden geliyor ve uygulamanın içindeki
güncelleme penceresinde okunuyor. Bu yüzden ileti gövdesi **maddeli**
yazılıyor:

```
Kısa başlık

- Ne değişti, tek cümle.
- Bir şey neden öyle yapıldı.
```

Pencere tek satır sonlarını geri açıyor (sarma sayıyor), boş satırı
paragraf ayırıcı sayıyor ve `- ` ile başlayan satırı madde yapıyor.
Künye satırları (yardımcı yazar, oturum bağlantısı, `[skip ci]`)
gösterilmiyor.

## Çalışma biçimi

- Bir şey yapmadan önce ne yapacağını söyle; kullanıcı bunu açıkça istedi.
- Bir varsayımın yanlış çıkarsa üstünü örtme, düzelt ve söyle.
- Yorumlar Türkçe ve "neden" anlatır, "ne" değil.
- Dal konusu kullanıcıyı ilgilendirmez (kullanıcı 2026-11-26): değişiklik
  doğrudan yayına gider; oturum dalı / gönderilmemiş commit uyarılarından
  kullanıcıya hiç söz edilmez, yalnız sonuç (sürüm, bağlantı) söylenir.
- **Hiçbir yere açıklama konmaz** (kullanıcı 2026-12-06, genel kural):
  ayar ekranlarında ve uygulamanın başka hiçbir yerinde görünür açıklama,
  alt yazı (`summary`), dipnot (`footer` / `InfoFooter`), ipucu satırı ya da
  tanıtım paragrafı olmaz; yalnız başlık ve denetim. Görünür kalabilecek tek
  ikinci satır anlık durumdur (sürüm, "Yeni sürüm hazır", sayaç, hata).
  Gerçekten zor bir yer varsa açıklama yalnız istenince açılır (`InfoSpec`).

## Tarayıcı sürümü (`docs/`)

Abisinin iPhone'u için aynı uygulamanın tarayıcı sürümü. GitHub Pages
bu daldaki `docs/` klasöründen yayınlıyor; her gönderimde kendiliğinden
güncelleniyor, APK ile ilgisi yok. Yalnız `docs/` değişen bir gönderim
için Android derlemesi gereksiz — o gönderimler `[skip ci]` taşımalı.

- Çerçeve yok, derleme adımı yok: düz ES modülleri, IndexedDB, elle
  yazılmış ZIP okuyucu (`js/epub.js`), pdf.js `lib/` altında.
- Dosyalar: `js/app.js` (ekranlar, okuyucu, seçim kutusu, liste),
  `js/depo.js` (IndexedDB: kitap, dosya, kelime, ayar, sozluk),
  `js/yapayzeka.js` (OpenAI yönergeleri), `js/tekrar.js` (tekrar
  merdiveni), `app.css`, `index.html`, `sw.js`.
- `sw.js` içindeki `SURUM` her değişiklikte artırılmalı; yoksa telefon
  eski dosyaları önbellekten okumaya devam ediyor.
- Doğrulama: `node --input-type=module -e 'import("./docs/js/app.js")'`
  sözdizimini kontrol ediyor ("document is not defined" hatası normal,
  modül yüklenmiş demek). Saf fonksiyonlar Node'da ayrıca deneniyor.
- Kararlar: sistem seçimi kapalı, seçimi kendimiz yapıyoruz (iPhone'un
  menüsüne madde eklenemiyor); işaret anahtarı noktalamasız; yapay zekâ
  cevabında yalnız iki dil (Türkçe + metnin kendi dili); bir kez alınan
  çeviri/kart `sozluk` deposunda kalıyor.

## Merkez'in web sürümü (`web/` → `docs/merkez/`)

Merkez'in tarayıcı sürümü. Kaynak `web/` altında, derlenmiş çıktı
`docs/merkez/` altına yazılıyor ve depoya konuyor.

- Kaynak: React + TypeScript + Vite. `cd web && npm install` bir kez;
  sonra `npm run build` çıktıyı `docs/merkez/` içine üretiyor.
- Adres: `https://ahmetyuksel5.github.io/Myuygulama/merkez/`. Kökteki
  sayfa Arapça okuyucunun, Merkez onun altında ayrı klasörde.
- Çıktı neden depoda: GitHub sayfayı `docs/` klasöründen olduğu gibi
  sunuyor, derleme yapmıyor. Yayınlamayı iş akışına taşısaydık,
  biriktirme işareti taşıyan bir gönderim siteyi de yayınlamaz olurdu.
- **Derlemeden gönderme.** `docs/merkez/` elle düzenlenmez; kaynağı
  değiştirip yeniden derlemek gerekiyor, yoksa sayfa eski kalır.
- Tasarım dili tek dosyada: `web/src/tasarim.css`. Renk, punto, köşe
  yarıçapı ve aralık oradan geliyor; ekranlarda çıplak değer yok.
- Görünüm yönü "kartlı": her bölüm kendi kartı ve kendi rengi, alt
  çubukta açık sekmenin simgesi renkli bir hapın içinde.
- Yalnız `web/` ve `docs/` değişen gönderimlerde Android derlemesi
  gereksiz; o gönderimler iş akışını atlatan işareti taşımalı.
- Servis işçisi henüz yok. Sebebi bilinçli: kökteki okuyucunun servis
  işçisi etkinleşirken kendi sürümü dışındaki bütün önbellekleri
  siliyor ve aynı alan adında olduğumuz için Merkez'inkini de silerdi.
  Çevrimdışı desteği, o dosya kendi önbelleklerini ayırt eder hâle
  geldiğinde eklenecek.

## My Asistan (`ofis/`)

Yeşil Temizlik'in ofis asistanı; ilk kullanıcı ofis telefonu (Esra Hanım,
Redmi Note 12S / MIUI 14). İleride başka iş özellikleri de buraya eklenecek.
Ad yalnız görünen addır; paket `com.yesiltemizlik.ofis`, kişisel modüllerin hiçbirini
taşımaz, değiştirilmez (kurulu sürüm güncellenemez olur). CI onu
`ofis-v0.N` etiketiyle, yalnız `ofis/` değişince yayınlar;
yalnız `ofis/` değişen gönderim Merkez sürümü çıkarmaz.

- **My Asistan işi Merkez'e dokunmaz** (kullanıcı 2026-11-26: "My Asistan ile
  My uygulamayı karıştırma"). `git add -A` KULLANMA; yalnız `ofis/`, ilgili
  belge ve iş akışı dosyalarını ekle. 2026-11-25/26'da Kotlin derleyicisinin
  `.kotlin/errors/*.log` kayıtları `-A` ile depoya girdi, CI kök dizindeki
  değişikliği Merkez sayıp My Asistan notlu iki boş Merkez sürümü çıkardı
  (v0.265, v0.280). `.kotlin/` artık `.gitignore`'da ve Merkez süzgecinde.
- Sürüm geçmişi: Ayarlar › Sürüm geçmişi (`SurumGecmisiEkrani`). GitHub'daki
  `ofis-v0.*` sürümlerinin notları (commit iletisi; künye satırları atılır),
  kurulu sürüm etiketli. Sürüm listesi 100'erli en çok 4 sayfa okunur
  (`Guncelleme.ofisSurumleri`): Merkez sürümleri sık, ilk sayfada My Asistan
  kalmayabilir — güncelleme denetimi de aynı listeyi kullanır.

- **Sürüm numarası Merkez'den bağımsız** (kullanıcı 2026-11-24: "1.0'dan
  başlasın"): görünen ad 1.0, 1.1… = 258. derlemeden sonraki `ofis-v0.*`
  etiketi sayısı (CI `OFIS_SURUM`; sürüm başlığı "My Asistan 1.x", dosya
  `my-asistan-1.x.apk`). Etiketteki N ve gizli sürüm kodu derleme numarası
  olarak kalıyor: güncelleme karşılaştırması onunla, eski kurulumlar da
  güncellemeyi buluyor. Uygulama görünen adı sürüm başlığından okur.

- Görüşme bitince kart: `AramaAlicisi` (PHONE_STATE, OFFHOOK → IDLE) →
  `KartAcici` (pencere + yedek bildirim) → `KartActivity`. Numara/süre/yön
  arama kaydından okunur.
  Bu görüşmenin satırı: OFFHOOK'ta kayıttaki son satırın zamanı
  (`Depo.oncekiSonArama`) not edilir, IDLE'dan sonra ondan YENİ ilk satır
  alınır (kullanıcı 2026-11-26: kart bazen numarasız/pasif). Saat tahmini
  (bitiş > açılış) uzun çalıp kısa konuşulan gelen aramada tutmuyordu:
  kayıt çalma başlangıcını tutar. Kart 14 sn'ye kadar bekler.
- Kart: üç düğme, aynı çizgi simge dili (`res/drawable/s_*.xml`, 24 birim,
  2 kalınlık). İş arayan → yaka → ilçe → o ilçedeki işler (+ diğer işler,
  aynı yaka önce) → ad, not → Kaydet. Müşteri → ad, not → Kaydet. WhatsApp →
  numarayla sohbet (önce Business, sonra WhatsApp). Pencerenin dışına
  dokununca kapanır (kullanıcı 2026-11-24). Sağ üstte küçük ×: dokununca
  kapatır, uzun basınca "bu numarada kart çıkmasın mı" (kullanıcı
  2026-11-25). Liste `Depo.engelliler` (son 10 hane); Ayarlar'da numaraya dokununca
  "yeniden çıksın mı" penceresi (satırda düğme yok).
  Alıcı kartı açmadan önce arama kaydına en çok 3 sn bakar (`goAsync`);
  listedeki numarada kart da bildirim de çıkmaz.
- Kart sürüklenir (kullanıcı 2026-11-25): üstteki tutamak ya da isim
  satırı, ham ekran koordinatıyla (`pointerInteropFilter`). Aşağı ve iki
  yana ekran dışına taşabilir (`FLAG_LAYOUT_NO_LIMITS`), kenarda 96 dp hep
  görünür; yukarı taşmaz (tutamak kaybolur). Dikey yer `Depo.kartY`'de
  hatırlanır, yana kaydırma her kartta ortaya döner. Görüşme sonu
  kendiliğinden açılan kart (`EK_OTOMATIK`) `Depo.kartSure` sn (varsayılan 5;
  Ayarlar'da 3/5/10/Kapanmasın) dokunulmazsa kapanır, süre çizgisi gösterir;
  herhangi bir dokunuş sayacı durdurur. Listeden/bildirimden açılan kart
  kapanmaz; "Kartı dene" kapanmayı da gösterir. Ana ekranın sağ üstünde
  dişli (`s_ayarlar`) Ayarlar'ı açar.
- Kartta 2×2 düğme: İş arayan, Müşteri / WhatsApp, **Tanıtım** (kullanıcı
  2026-11-25). Tanıtım (`Tanitim.kt`) İKİ AŞAMALI (kullanıcı 2026-11-26):
  WhatsApp dosyayla gelen yazıyı ayrı mesaj yapmıyor (ilk dosyanın açıklaması
  oluyor ya da PDF'te düşüyor). "Tanıtım 1/2" → `wa.me?text=` selam yazısı;
  düğme "Dosyalar 2/2" olur (vurgulu) → `ACTION_SEND(_MULTIPLE)` + resmî
  olmayan `jid` eki, yazısız (tanımazsa kişi seçme ekranı). Dosya yoksa tek
  aşama. Adlar (kullanıcı 2026-11-26): kart düğmesi **İlk mesaj** (yana
  bakan gönder oku `s_ilk_mesaj`), ikinci adım **Referanslar**. İkinci adım
  WhatsApp'ın üstünde balon (`TanitimBalonu`, düz View +
  `TYPE_APPLICATION_OVERLAY`; "geri gelip tekrar basmak zorunda kalıyoruz"):
  boyu yazıya göre (sabit kutuda yazı kayıyordu), köşede küçük × kapatır,
  basınca dosyalar gider, sürüklenir, uzun basış da kapatır, 3 dk sonra
  kendiliğinden gider. Üstte gösterme izni yoksa ikinci adım kartta
  "Referanslar" olarak kalır. Gönder'e kullanıcı basar: WhatsApp başka uygulamanın onun adına
  göndermesine izin vermiyor. Dosyalar `filesDir/tanitim/<eklenme anı>/<ad>`a
  kopyalanır (her dosya kendi klasöründe: WhatsApp belgeyi dosya adıyla
  gösterir, ad önekli olmasın; eski önekli dosyalar `dosyalar()` içinde
  taşınır). FileProvider `tanitim/`. Ayarlar'da dosyaya dokununca pencere:
  ad kutusu (uzantı korunur) + Kaydet / Kaldır / Vazgeç (kullanıcı 2026-11-26).
  Paneldeki WhatsApp botu bu işe karışmaz (kullanıcı: "onu karıştırma").
- Kataloglar (kullanıcı 2026-11-26): tanıtım dosyaları gruplu —
  `Tanitim.GRUPLAR`: tanitim "Tanıtım kataloğu" (genel: hakkımızda, sekiz
  hizmet, referanslar), ofis "Ofis tanıtım", bos "Boş daire temizliği", insaat
  "İnşaat sonrası", referans "Referanslar" (yalnız referanslar, A4 2 sayfa, 57
  kurum; kullanıcı 2026-11-27), genel "Diğer" (eski düzende eklenenler; boşsa gizli).
  Klasör `tanitim/k_<anahtar>/<sıra>/<ad>`, genel kökte. Uygulamayla gelen
  katalog `assets/katalog/<anahtar>.pdf` ilk açılışta bir kez kopyalanır
  (`gomuluSurum_<anahtar>`; katalog PDF'i yenilenince `Tanitim.KATALOG_SURUM`
  artırılır, telefondaki eski katalog yenisiyle değişir — ad korunur, silinmişse
  geri gelmez). Referanslar balonu
  orta-alt (`Gravity.BOTTOM|CENTER_HORIZONTAL`, alttan ekranın %22'si);
  birden çok dolu katalog varsa basınca seçeneklere açılır, tek katalogda
  doğrudan gönderir. Balon izni yoksa kartta "Referanslar" → "Hangi
  katalog?" penceresi. Katalog PDF'leri `ofis/katalog-kaynak/uret.py` ile
  üretilir (HTML → Chromium PDF). TELEFONDA OKUNUR (kullanıcı 2026-11-26:
  "mobil görünüme uygun olsun, çok bilgi yığıntısı var"): 1. sayfa 9:16
  (120×213 mm): logo, #92D050 şerit başlık, tek büyük saha fotoğrafı, tek
  cümle giriş, 4 öne çıkan, 4 satır "yapılan işler", altta "kısa video
  gönderin" çağrısı. 2. sayfa REFERANSLAR A4, DETAYLI KALIR (kullanıcı
  2026-11-26: "referanslardaki şirket ve iş detayı gitmiş, değişmesini
  istemiyorum, bu kadar abartılmasın"): 30 kart, logo + ad + yapılan iş +
  dönem · semt, kataloğa uyan iş türleri önde. Sadeleştirme yalnız 1. sayfada.
  Üretim adımları `ofis/katalog-kaynak/BENIOKU.md`. Metin, fotoğraf ve referanslar yesiltemizlik.com'dan (hizmet
  sayfaları, /assets/gallery/, /referanslar/). A4, madde yığını, adres
  bloğu yok. Önce A4 teklif tasarımıyla yapılmıştı (renk ve şerit oradan).
- Ana ekran = son aramalar (arama kaydından); dokununca o aramanın kartı
  açılır, kartı doldurulan arama etiketlenir (`Depo.siniflar`, anahtar arama
  başlangıcı). Eşleşme, iş listesi, izinler, kartı dene Ayarlar'da; ana
  ekranda yalnız "Kurulum eksik" satırı.
- İşler panelden: PersonelTakip deposundaki `Ofis.gs`. Anahtar yok; panelde
  Log › Cihazlar › My Asistan › Eşleştirme kodu (6 hane, 10 dk) bir kez
  girilir, cihaz jetonu alınır. Kayıt panelde `aday_gorusme`e düşer.
- Kayıt önce telefona (`Depo.kuyruk`) yazılır, sonra gönderilir; kimlik
  telefonda üretildiği için tekrar gönderim ikinci kayıt açmaz.
- MIUI: otomatik başlatma, "arka planda açılır pencere", kilit ekranı
  izinleri izin ekranında; durumları AppOps 10008/10021/10020'den okunur.
  Erişilebilirlik servisi bilerek boş: açık durması MIUI'nin süreci
  öldürmesini engelliyor.
- Güncelleme uygulama içinde (`Guncelleme.kt`, `GuncellemeArayuz.kt`):
  açılışta yeni sürüm varsa "Yeni güncelleme var" penceresi (Güncelle/Sonra),
  görüşme kartının üstünde şerit (saatlik önbellek, GitHub'ın girişsiz
  60/saat sınırı), Ayarlar'da Denetle/Güncelle satırı. Kurulum
  PackageInstaller oturumuyla: uygulama kendi kurucusu olunca Android 12+
  sonraki güncellemeleri sormadan kurar (`USER_ACTION_NOT_REQUIRED`). İlk
  güncelleme (dosya yöneticisinden kurulmuş) bir kez onay ister. Sessiz
  güncelleme kart kapanınca / uygulamadan çıkınca tetiklenir, görüşme
  sırasında değil (kurulum süreci öldürür). Onay gerekirse `KurulumAlicisi`
  bildirim düşer. Oturum açılamazsa eski yol: FileProvider + kurulum ekranı.
