plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

/**
 * Yeşil Temizlik Panel (kendi penceresi) — panel.yesiltemizlik.com'u Chrome'a
 * gitmeden uygulamanın KENDİ penceresinde (WebView) açar.
 *
 * Neden ikinci uygulama (kullanıcı 2026-12-04: "iki kere tıklama zorunluluğu devam
 * ediyor, önce logo gözüküyor sonra gidiyor, ekran titriyor … tertemiz açılış
 * sağlayamaz mıyız" → "ikisi ayrı ayrı olsun"): `panel/` (TWA) açılışı Chrome'a
 * devreder; logo → Chrome → sayfa geçişleri bizim elimizde değil. Burada tek
 * pencere, logo sayfa hazır olana kadar durur.
 *
 * Bedeli: Google ile giriş WebView'da yasak (yönetici "Kodla giriş" kullanır),
 * anlık bildirim yok, telefon rehberi seçici yok (panel Google rehberden arar).
 * Paylaş / dosya indir / dosya yükle / WhatsApp bağlantıları köprüyle çalışır.
 */
val buildNumber = (System.getenv("BUILD_NUMBER") ?: "0").toInt()

android {
    namespace = "com.yesiltemizlik.panelw"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yesiltemizlik.panelw"
        minSdk = 24
        targetSdk = 35
        versionCode = 1 + buildNumber
        versionName = "1.$buildNumber"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("SIGNING_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: "merkez"
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
                    ?: System.getenv("SIGNING_STORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // JS köprüsü (@JavascriptInterface) adlarıyla çağrılır; küçültme kapalı (kod küçük).
            isMinifyEnabled = false
            signingConfig = if (System.getenv("SIGNING_KEYSTORE_PATH").isNullOrBlank()) {
                signingConfigs.getByName("debug")
            } else {
                signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    lint {
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
}
