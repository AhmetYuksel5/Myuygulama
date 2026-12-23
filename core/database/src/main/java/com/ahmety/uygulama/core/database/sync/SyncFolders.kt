package com.ahmety.uygulama.core.database.sync

/**
 * Cihaz klasörlerinin adı: `<cihaz>`, `<cihaz>_<damga>`, `<cihaz>_<damga>-dosya`.
 *
 * Damga, geçmişin baştan gönderildiği anı gösteriyor. Anahtar değişince eski
 * dosyalar karşı tarafta hiç açılamıyor ve yazılmış bir dosyanın adı yeniden
 * kullanılamıyor; yeni bir klasör açmak ikisini de çözüyor. Karşı telefon yeni
 * klasörü yeni bir cihaz gibi baştan okuyor, eski sürüm de öyle.
 */
internal object SyncFolders {

    fun log(deviceId: String, stamp: Long): String =
        if (stamp <= 0L) deviceId else "$deviceId$MARK$stamp"

    fun files(deviceId: String, stamp: Long): String = log(deviceId, stamp) + AssetSync.ASSET_SUFFIX

    fun isFiles(folder: String): Boolean = folder.endsWith(AssetSync.ASSET_SUFFIX)

    fun owner(folder: String): String {
        val name = folder.removeSuffix(AssetSync.ASSET_SUFFIX)
        return if (stamp(folder) > 0L) name.substringBeforeLast(MARK) else name
    }

    /** Damgasız klasör 0: eski sürümün yazdığı. */
    fun stamp(folder: String): Long =
        folder.removeSuffix(AssetSync.ASSET_SUFFIX).substringAfterLast(MARK, "").toLongOrNull() ?: 0L

    /** Her cihazın yalnız son klasörü; öncekilerin içindekiler onda zaten var. */
    fun latest(folders: List<String>): List<String> =
        folders.distinct()
            .groupBy { owner(it) to isFiles(it) }
            .map { (_, same) -> same.maxBy { stamp(it) } }

    private const val MARK = "_"
}

/** Gönderimden önce geçmişin baştan yazılması gerekiyor mu. */
internal data class ExportPlan(
    /** Bütün günlük yeniden "gönderilmedi" sayılacak. */
    val resend: Boolean,
    /** Değişiklikler yeni bir klasöre yazılacak. */
    val newLog: Boolean,
    /** Kitap dosyaları da yeni bir klasöre yazılacak. */
    val newFiles: Boolean,
)

/**
 * "Gönderildi" işareti tek; hangi yola ve hangi anahtarla gönderildiğini
 * bilmiyor. Yol değişince geçmiş yeni yere hiç gitmiyordu.
 *
 * İlk çalışmada ([oldTarget] boş) nereye ne gönderildiği bilinmiyor; bir kez
 * hepsi yeniden gidiyor. Kitap dosyaları büyük olduğu için onlar yalnız
 * anahtar değişince yeniden yazılıyor.
 */
internal fun planExport(
    oldTarget: String?,
    oldKey: String?,
    target: String,
    key: String,
): ExportPlan = when {
    oldTarget == null || oldKey == null -> ExportPlan(resend = true, newLog = true, newFiles = false)
    oldKey != key -> ExportPlan(resend = true, newLog = true, newFiles = true)
    oldTarget != target -> ExportPlan(resend = true, newLog = false, newFiles = false)
    else -> ExportPlan(resend = false, newLog = false, newFiles = false)
}

/**
 * Bu aralığı başka bir dosya da taşıyor mu: yarım kalmış bir gönderimin
 * ardından aynı satırlar daha geniş bir dosyayla yeniden gidebiliyor.
 */
internal fun coveredByOther(range: Pair<Long, Long>, all: List<Pair<Long, Long>>): Boolean =
    all.any { it != range && it.first <= range.first && it.second >= range.second }

/**
 * Önceki dosya ([afterSeq] ile biten) daha gelmedi mi. Bir haftadır gelmeyen dosya artık
 * gelmeyecek (elle silinmiş) sayılıyor: eşitleme onun yüzünden temelli durmasın.
 */
internal fun waitsForEarlier(afterSeq: Long?, applied: Long, createdAt: Long, now: Long): Boolean =
    afterSeq != null && afterSeq > applied && now - createdAt < MISSING_FILE_WAIT_MS

private const val MISSING_FILE_WAIT_MS = 7L * 24 * 60 * 60 * 1000
