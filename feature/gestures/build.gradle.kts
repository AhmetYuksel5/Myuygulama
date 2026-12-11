plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.ahmety.uygulama.feature.gestures"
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
}

dependencies {
    // Overlay'ler uygulamayla aynı aileden görünsün diye renk tokenları,
    // Manrope ve mz_ic_* simgeleri tek kaynaktan, tasarım modülünden geliyor.
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.core.ktx)
    // Sesli yazma: kaydı OpenAI'ye göndermek için.
    implementation(libs.okhttp)
    // Son uygulamalar panelinde yana kaydırılan uygulamaları gerçekten kapatmak (force-stop).
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    // Shizuku'suz aynı iş: telefonun kablosuz hata ayıklamasına uygulamanın
    // kendisi bağlanıyor. TLS 1.3 anahtar dışa aktarımı Conscrypt'ten,
    // eşleştirme sertifikası BouncyCastle'dan.
    implementation(libs.libadb.android)
    implementation(libs.conscrypt.android)
    implementation(libs.bouncycastle.pkix)
    testImplementation(libs.junit)
}
