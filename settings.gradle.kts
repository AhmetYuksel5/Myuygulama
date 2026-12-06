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
