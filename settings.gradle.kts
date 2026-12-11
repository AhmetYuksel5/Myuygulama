pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Kablosuz hata ayıklamaya bağlanan ADB istemcisi (libadb-android) ve
        // eşleştirme şifrelemesi (spake2) yalnız burada yayınlanıyor. Başka hiçbir
        // paket buradan inmesin diye depo yalnız bu yazarın gruplarına açık.
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.MuntashirAkon")
                includeGroup("com.github.MuntashirAkon.spake2-java")
            }
        }
    }
}

rootProject.name = "MyUygulama"

include(":app")
// Tarayıcı sürümünü kendi penceresinde açan ayrı uygulama; Merkez'in
// hiçbir modülüne bağlı değil.
include(":okuyucu")
include(":ofis")
// Yeşil Temizlik Panel: panel.yesiltemizlik.com'u adres çubuğu olmadan açan TWA kabuğu.
include(":panel")
include(":panelw")
include(":core:model")
include(":core:database")
include(":core:designsystem")
include(":core:ai")
include(":core:lookup")
include(":feature:habits")
include(":feature:gestures")
include(":feature:library")
include(":feature:reader")
include(":feature:vocab")
include(":feature:ebook")
include(":feature:subtitles")
