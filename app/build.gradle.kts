plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

/**
 * Sürüm numarası CI çalışma numarasından geliyor; her yayın bir öncekinden
 * büyük olmak zorunda, yoksa Android güncellemeyi reddeder.
 */
val buildNumber = (System.getenv("BUILD_NUMBER") ?: "0").toInt()

android {
    namespace = "com.ahmety.uygulama"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ahmety.uygulama"
        minSdk = 29
        targetSdk = 35
        versionCode = 1 + buildNumber
        versionName = "0.$buildNumber"
    }

    /**
     * Sabit imzalama anahtarı olmadan her derleme farklı imzalanır ve Android
     * yeni APK'yı güncelleme olarak kabul etmez — kullanıcı her seferinde
     * uygulamayı silip izinleri yeniden vermek zorunda kalır. Anahtar
     * GitHub Secrets'tan geliyor; yerel derlemelerde debug imzasına düşüyoruz.
     */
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
        debug {
            isMinifyEnabled = false
        }
        release {
            // Kod küçültme açık: kullanılmayan sınıflar ve kaynaklar atılıyor.
            // Kurallar ve adların neden karıştırılmadığı proguard-rules.pro'da.
            isMinifyEnabled = true
            isShrinkResources = true
            // Yalnız 64 bit ARM: telefonlar bu. ADB'nin şifreleme kitaplığı
            // (conscrypt) dört işlemci türü için ayrı ayrı geliyor, 8 MB
            // tutuyordu; sanal telefon (x86) hata ayıklama sürümünü kullanıyor.
            ndk { abiFilters += listOf("arm64-v8a") }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    /**
     * Sürüm derlemesinde lint çalışmıyor.
     *
     * AGP 8.7'nin içindeki lint motoru, yeni Compose'un getirdiği lifecycle
     * denetçileriyle uyuşmuyor: denetçi yeni Kotlin çözümleme API'siyle
     * derlenmiş, motor eskisini taşıyor ve analiz
     * "Found class KaCallableMemberCall, but interface was expected" diye
     * çöküyor. Kodla ilgisi yok, APK üretimini durduruyor. Zaten lint
     * çıktısına bakmıyoruz; derleme ve birim testleri her gönderide
     * çalışıyor.
     */
    lint {
        checkReleaseBuilds = false
    }

    // PDF metin kitaplığının Çince/Japonca/Korece karakter tabloları (~4 MB):
    // bu dillerde PDF okunmuyor; tabloyu isteyen PDF'te metin, yazı tanımaya
    // düşüyor. Identity-H/V (Unicode yazı tipli PDF'ler) kalıyor.
    androidResources {
        ignoreAssetsPattern = listOf(
            "!.svn", "!.git", "!.ds_store", "!*.scc", "!CVS", "!thumbs.db", "!picasa.ini", "!*~",
            // Kalıpta joker yalnız başta ya da sonda olabiliyor.
            "!Uni*", "!Adobe-*", "!GB*", "!CNS-*", "!KSC*", "!ETen*", "!HKscs*", "!B5pc*",
            "!EUC-*", "!Add-*", "!Ext-*", "!83pv*", "!90m*", "!90p*", "!H", "!V",
        ).joinToString(":")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // BouncyCastle'ın kuantum sonrası imza tabloları (1,2 MB): yalnız
            // ADB eşleştirme sertifikası üretiliyor, bunlar hiç kullanılmıyor.
            excludes += "org/bouncycastle/pqc/**"
            excludes += "org/bouncycastle/x509/**"
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ai"))
    implementation(project(":feature:habits"))
    implementation(project(":feature:gestures"))
    implementation(project(":feature:library"))
    implementation(project(":feature:reader"))
    implementation(project(":feature:vocab"))
    implementation(project(":feature:ebook"))
    implementation(project(":feature:subtitles"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.kotlinx.datetime)

    testImplementation(libs.junit)
}
