package com.ahmety.uygulama.launcher

import java.util.Locale

/** Çekmece kategorileri. Sıra şeritteki sırayla aynı; ad kalıcı kayıtta anahtar olarak tutuluyor. */
enum class AppCategory(val title: String) {
    ALL("Tümü"),
    COMMUNICATION("İletişim"),
    SOCIAL("Sosyal"),
    MEDIA("Fotoğraf ve video"),
    TOOLS("Araçlar"),
    FINANCE("Finans"),
    GAME("Oyun"),
    SYSTEM("Ayarlar ve sistem"),
    OTHER("Diğer"),
}

/**
 * Uygulamanın telefondan okunan, kategoriye yarayan bilgisi. Platformdan ayrı tutuluyor ki
 * ayırma kuralları Android olmadan denenebilsin.
 */
data class AppTraits(val osCategory: Int = -1, val system: Boolean = false)

object AppCategories {
    // ApplicationInfo.CATEGORY_* değerleri; sabitleri buraya kopyalamak testin Android'e muhtaç olmamasını sağlıyor.
    const val OS_GAME = 0
    const val OS_AUDIO = 1
    const val OS_VIDEO = 2
    const val OS_IMAGE = 3
    const val OS_SOCIAL = 4
    const val OS_NEWS = 5
    const val OS_MAPS = 6
    const val OS_PRODUCTIVITY = 7

    // Önek eşleşmesi: bankalar birden çok paket (kurumsal, iş, kart) yayımlıyor, hepsi yakalansın.
    private val known: List<Pair<String, AppCategory>> = listOf(
        "com.whatsapp" to AppCategory.COMMUNICATION,
        "org.telegram" to AppCategory.COMMUNICATION,
        "org.thoughtcrime.securesms" to AppCategory.COMMUNICATION,
        "com.google.android.dialer" to AppCategory.COMMUNICATION,
        "com.android.dialer" to AppCategory.COMMUNICATION,
        "com.google.android.apps.messaging" to AppCategory.COMMUNICATION,
        "com.android.mms" to AppCategory.COMMUNICATION,
        "com.android.contacts" to AppCategory.COMMUNICATION,
        "com.google.android.contacts" to AppCategory.COMMUNICATION,
        "com.google.android.gm" to AppCategory.COMMUNICATION,
        "com.microsoft.office.outlook" to AppCategory.COMMUNICATION,
        "com.skype" to AppCategory.COMMUNICATION,
        "us.zoom" to AppCategory.COMMUNICATION,
        "com.discord" to AppCategory.COMMUNICATION,
        "com.instagram" to AppCategory.SOCIAL,
        "com.twitter" to AppCategory.SOCIAL,
        "com.x." to AppCategory.SOCIAL,
        "com.facebook" to AppCategory.SOCIAL,
        "com.zhiliaoapp.musically" to AppCategory.SOCIAL,
        "com.ss.android.ugc" to AppCategory.SOCIAL,
        "com.snapchat" to AppCategory.SOCIAL,
        "com.linkedin" to AppCategory.SOCIAL,
        "com.reddit" to AppCategory.SOCIAL,
        "com.pinterest" to AppCategory.SOCIAL,
        "com.google.android.youtube" to AppCategory.MEDIA,
        "com.google.android.apps.photos" to AppCategory.MEDIA,
        "com.android.camera" to AppCategory.MEDIA,
        "com.miui.gallery" to AppCategory.MEDIA,
        "com.netflix" to AppCategory.MEDIA,
        "com.spotify" to AppCategory.MEDIA,
        "com.akbank" to AppCategory.FINANCE,
        "com.garanti" to AppCategory.FINANCE,
        "com.ziraat" to AppCategory.FINANCE,
        "com.vakifbank" to AppCategory.FINANCE,
        "com.isbank" to AppCategory.FINANCE,
        "com.pozitron.iscep" to AppCategory.FINANCE,
        "com.ykb" to AppCategory.FINANCE,
        "com.qnb" to AppCategory.FINANCE,
        "finansbank" to AppCategory.FINANCE,
        "com.kuveytturk" to AppCategory.FINANCE,
        "com.denizbank" to AppCategory.FINANCE,
        "tr.com.sekerbilisim" to AppCategory.FINANCE,
        "com.enpara" to AppCategory.FINANCE,
        "com.teb" to AppCategory.FINANCE,
        "com.ingbank" to AppCategory.FINANCE,
        "com.halkbank" to AppCategory.FINANCE,
        "com.albarakaturk" to AppCategory.FINANCE,
        "com.midas" to AppCategory.FINANCE,
        "com.papara" to AppCategory.FINANCE,
        "com.iyzico" to AppCategory.FINANCE,
        "com.tradingview" to AppCategory.FINANCE,
        "com.investing" to AppCategory.FINANCE,
        "com.fintables" to AppCategory.FINANCE,
        "com.binance" to AppCategory.FINANCE,
        "com.paypal" to AppCategory.FINANCE,
        "juzdan" to AppCategory.FINANCE,
        "cuzdan" to AppCategory.FINANCE,
        "wallet" to AppCategory.FINANCE,
        "com.supercell" to AppCategory.GAME,
        "com.king." to AppCategory.GAME,
        "com.miniclip" to AppCategory.GAME,
        "com.mojang" to AppCategory.GAME,
        "com.rovio" to AppCategory.GAME,
        "com.tencent.ig" to AppCategory.GAME,
        "com.peakgames" to AppCategory.GAME,
        "com.android.settings" to AppCategory.SYSTEM,
        "com.google.android.calculator" to AppCategory.TOOLS,
        "com.google.android.calendar" to AppCategory.TOOLS,
        "com.google.android.deskclock" to AppCategory.TOOLS,
        "com.google.android.apps.maps" to AppCategory.TOOLS,
        "com.google.android.keep" to AppCategory.TOOLS,
        "com.google.android.apps.docs" to AppCategory.TOOLS,
    )

    /** Bilinen paket listesinden kategori; yoksa null. Önek ya da (cüzdan gibi) paketin içinde geçen sözcük. */
    fun knownCategory(pkg: String): AppCategory? {
        val p = pkg.lowercase()
        known.firstOrNull { (key, _) -> p.startsWith(key) }?.let { return it.second }
        // Önek tutmayan cüzdan/banka sözcükleri: paket adının herhangi bir parçasında geçebiliyor.
        return known.firstOrNull { (key, _) -> !key.contains('.') && p.contains(key) }?.second
    }

    fun fromOs(osCategory: Int): AppCategory? = when (osCategory) {
        OS_GAME -> AppCategory.GAME
        OS_SOCIAL -> AppCategory.SOCIAL
        OS_IMAGE, OS_VIDEO, OS_AUDIO -> AppCategory.MEDIA
        OS_PRODUCTIVITY, OS_MAPS, OS_NEWS -> AppCategory.TOOLS
        else -> null
    }

    /** Sıra: elle verilen > bilinen paket > Android'in bildirdiği > sistem uygulaması > Diğer. */
    fun categorize(pkg: String, traits: AppTraits, manual: Map<String, AppCategory>): AppCategory =
        manual[pkg]?.takeIf { it != AppCategory.ALL }
            ?: knownCategory(pkg)
            ?: fromOs(traits.osCategory)
            ?: if (traits.system) AppCategory.SYSTEM else AppCategory.OTHER

    /** Şeritte yalnız dolu kategoriler görünsün; Tümü hep başta. */
    fun nonEmpty(categories: Collection<AppCategory>): List<AppCategory> {
        val present = categories.toSet()
        return listOf(AppCategory.ALL) + AppCategory.entries.filter { it != AppCategory.ALL && it in present }
    }

    /** Elle verilen kategorilerin kaydı: satır başına "paket=KATEGORİ"; bozuk satır atlanır. */
    fun encode(map: Map<String, AppCategory>): String =
        map.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}=${it.value.name}" }

    fun decode(text: String?): Map<String, AppCategory> =
        text.orEmpty().split('\n').mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) return@mapNotNull null
            val cat = AppCategory.entries.firstOrNull { it.name == line.substring(i + 1) } ?: return@mapNotNull null
            line.substring(0, i) to cat
        }.toMap()
}

/** Kullanıcının açtığı kategori (kullanıcı 2026-12-15: "kategori ekle çıkar mümkün olmalı"). */
data class CustomCategory(val id: String, val name: String)

/**
 * Elle açılan kategorilerin kaydı. Hazır kategoriler sabit (enum); elle
 * açılanlar ayrı listede, uygulamanın ona atanması da ayrı haritada. Elle
 * kategoriye atanan uygulama hazır kategorisinden çıkıyor, Tümü'de kalıyor.
 */
object CustomCategories {
    const val KEY_PREFIX = "c:"

    /** Satır başına "kimlik<TAB>ad"; adında sekme/satır sonu olmuyor (girişte temizleniyor). */
    fun encode(list: List<CustomCategory>): String = list.joinToString("\n") { it.id + "\t" + it.name }

    fun decode(text: String?): List<CustomCategory> = text.orEmpty().split('\n').mapNotNull { line ->
        val i = line.indexOf('\t')
        if (i <= 0 || i == line.length - 1) null else CustomCategory(line.substring(0, i), line.substring(i + 1))
    }.distinctBy { it.id }

    fun encodeMap(map: Map<String, String>): String = map.entries.sortedBy { it.key }.joinToString("\n") { it.key + "=" + it.value }

    fun decodeMap(text: String?): Map<String, String> = text.orEmpty().split('\n').mapNotNull { line ->
        val i = line.indexOf('=')
        if (i <= 0 || i == line.length - 1) null else line.substring(0, i) to line.substring(i + 1)
    }.toMap()

    /** En büyük numaranın bir fazlası: silinen kategorinin kimliği yeniye geçip eski atamaları almasın. */
    fun newId(list: List<CustomCategory>): String =
        "o" + ((list.mapNotNull { it.id.removePrefix("o").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    fun cleanName(raw: String): String = raw.replace(Regex("[\\t\\n\\r]"), " ").trim().take(30)

    /** Şeritteki harf: Türkçe büyütülüyor ("i" → "İ"); tam karakter alınıyor ki emojiyle başlayan ad bozulmasın. */
    fun initial(name: String): String =
        if (name.isEmpty()) "" else String(Character.toChars(name.codePointAt(0))).uppercase(Locale.forLanguageTag("tr"))

    /** Şeridin sırası: Tümü, gizlenmemiş dolu hazır kategoriler, sonra elle açılanlar (boş da olsa). */
    fun railKeys(builtinPresent: Collection<AppCategory>, hidden: Set<AppCategory>, customs: List<CustomCategory>): List<String> =
        AppCategories.nonEmpty(builtinPresent).filter { it == AppCategory.ALL || it !in hidden }.map { it.name } +
            customs.map { KEY_PREFIX + it.id }
}

/** Kategori şeridinin kayması: seçili kategori görünür alanın dışındaysa nereye kayılacağı. */
object RailScroll {
    /** [start]..[end] seçilinin şeritteki yeri (px); zaten bütünüyle görünüyorsa null. */
    fun target(start: Int, end: Int, scroll: Int, viewport: Int, margin: Int): Int? = when {
        viewport <= 0 -> null
        start < scroll -> (start - margin).coerceAtLeast(0)
        end > scroll + viewport -> end - viewport + margin
        else -> null
    }
}
