# R8 kuralları.
#
# Amaç yalnızca küçültme: kullanılmayan sınıf ve yöntemler atılıyor.
# Adlar karıştırılmıyor (-dontobfuscate). İki sebebi var: uygulama bir hata
# aldığında sınıfın adını ekranda gösteriyoruz ("Beklenmedik hata: …") ve
# karıştırılmış bir ad orada hiçbir işe yaramıyor; ayrıca ada göre çalışan
# her şey (enum valueOf, serileştirme, Room) karıştırma olmadan kendiliğinden
# güvende. Boyut kazancının büyük kısmı zaten atılan koddan geliyor,
# adların kısalmasından değil.
-dontobfuscate

# Kaynak satır numaraları hata ayıklamada işe yarıyor, yer kaplamıyorlar.
-keepattributes SourceFile,LineNumberTable

# kotlinx.serialization: üretilen serileştiriciler koda ada göre bağlanıyor.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class **$$serializer { *; }
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp ve Okio: yalnızca derleme zamanı uyarıları, sınıflar çalışma
# zamanında aranmıyor.
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# jsoup: EPUB ayrıştırma. Kendi kuralları yok.
-dontwarn org.jsoup.**

# PDFBox (PDF'in metin katmanı): JPEG 2000 resimlerini açan kitaplık isteğe
# bağlı ve eklenmedi; metin okurken resim açılmıyor. Şifre çözücülerin
# yansımayla kurulması için gereken kural kitaplığın kendi kurallarında.
-dontwarn com.gemalto.jp2.**

# slf4j: readability4j (makale okuyucu) günlükleme için slf4j arayüzünü
# kullanıyor ama yanında bir bağlayıcı getirmiyor. StaticLoggerBinder
# yalnızca LoggerFactory'nin bağlayıcı arama koduyla anılıyor; çalışma
# zamanında bulunamayınca slf4j sessizce devre dışı kalıyor, ki bizim
# için doğrusu bu. Uyarı olmasa R8 eksik sınıfı hata sayıp duruyor.
-dontwarn org.slf4j.**

# Compose ve Hilt kendi kurallarını kütüphaneleriyle birlikte getiriyor;
# burada tekrar etmeye gerek yok.

# Shizuku UserService: Shizuku sunucusu bu sınıfı adıyla yansıma üzerinden oluşturuyor.
-keep class com.ahmety.uygulama.feature.gestures.ShizukuCloserService { *; }

# Kablosuz hata ayıklama istemcisi. Conscrypt ve SPAKE2 yerel (JNI) kod
# taşıyor; yerel taraf Java sınıflarını ve alanlarını adıyla arıyor, R8 onları
# atarsa eşleşme çökerek düşüyor. libadb Conscrypt'i yansımayla buluyor.
-keep class io.github.muntashirakon.** { *; }
-keep class org.conscrypt.** { *; }
-keep class com.android.org.conscrypt.** { *; }
# BouncyCastle yalnız eşleştirme sertifikasını üretiyor ve imzayı telefonun
# kendi şifreleme sağlayıcısına bırakıyor (BC sağlayıcısı kayıtlı değil):
# kitaplığın tamamını tutmak 7 MB kod demekti. R8 yalnız ulaşılan sınıfları
# bırakıyor; algoritma adlarını eşleyen tablolar adla aranmadığı için güvenli.
