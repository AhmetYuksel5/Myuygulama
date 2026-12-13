plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.ahmety.uygulama.feature.ebook"
    compileSdk = 35

    defaultConfig {
        minSdk = 29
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
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:ai"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:lookup"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // EPUB, içinde XHTML bulunan bir ZIP; ayrı bir kitap kitaplığı yerine
    // java.util.zip + Jsoup ile ayrıştırıyoruz.
    implementation(libs.jsoup)

    implementation(libs.kotlinx.coroutines.core)

    // Open Library'den kapak indirmek için. Uygulamada zaten var, eklenen
    // kilobayt yok.
    implementation(libs.okhttp)

    // Taranmış PDF'te sayfa baştan sona resim; kelimeyi ancak görüntüden
    // tanıyarak bulabiliyoruz.
    implementation(libs.mlkit.text.recognition)

    // Android 15 öncesinde PDF'in metin katmanı. BouncyCastle yalnız sertifikayla
    // şifrelenmiş PDF ve imza için; o PDF'leri PdfRenderer zaten açamıyor.
    // Dışarıda bırakılıyor: uygulamada başka bir modülün getirdiği sürüm var,
    // iki sürüm yan yana girmesin.
    implementation(libs.pdfbox.android) {
        exclude(group = "org.bouncycastle")
    }

    testImplementation(libs.junit)
}
