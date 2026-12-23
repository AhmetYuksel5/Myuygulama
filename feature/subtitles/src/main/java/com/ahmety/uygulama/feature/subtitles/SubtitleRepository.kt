package com.ahmety.uygulama.feature.subtitles

import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.feature.ebook.BookRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Bir film için bulunan altyazı çifti; metni yalnız öğrenilen dildeki iniyor. */
data class SubtitlePair(
    val movie: String,
    val year: Int,
    val english: SubtitleHit,
    val turkish: SubtitleHit?,
    val englishText: String,
)

@Singleton
class SubtitleRepository @Inject constructor(
    private val client: OpenSubtitlesClient,
    private val entryRepository: EntryRepository,
    private val bookRepository: BookRepository,
) {

    /**
     * Filmi arayıp öğrenilen dildeki altyazıyı indirir, aynı sürümün Türkçesini
     * eşleştirir.
     *
     * Önce en çok indirilen altyazı seçiliyor; Türkçesi ona göre,
     * [ReleaseMatch] puanıyla eşleştiriliyor. Türkçesi yalnız var mı diye
     * gösteriliyor, inmiyor: her indirme günlük sınırdan yiyor.
     */
    suspend fun prepare(
        query: String,
        year: Int?,
        language: SubtitleLanguage,
    ): SubtitleResult<SubtitlePair> {
        val hits = when (val result = client.search(query, year, language.search)) {
            is SubtitleResult.Failed -> return result
            is SubtitleResult.Ok -> result.value
        }
        if (hits.isEmpty()) return SubtitleResult.Failed("Bu isimle altyazı bulunamadı.")

        val english = hits.filter { it.language.startsWith(language.code) }
            .maxByOrNull { it.downloads + if (it.fromHash) 100_000 else 0 }
            ?: return SubtitleResult.Failed("${language.label} altyazı bulunamadı.")

        val turkish = ReleaseMatch.turkishFor(english, hits)

        val englishText = when (val result = client.download(english.fileId)) {
            is SubtitleResult.Failed -> return result
            is SubtitleResult.Ok -> result.value
        }
        // İndirme "başarılı" dönüp elimize altyazı yerine boş gövde ya da bir
        // hata sayfası geçebiliyor. Bunu burada yakalamazsak akış sessizce
        // boş bir filmle biter ve sebep görünmez.
        if (SubtitleText.lines(englishText).size < MIN_LINES) {
            return SubtitleResult.Failed(
                "Altyazı indirildi ama içi okunamadı. Günlük indirme hakkın " +
                    "dolmuş olabilir; Ayar'dan kullanıcı adı ve parolanı gir.",
            )
        }

        return SubtitleResult.Ok(
            SubtitlePair(
                movie = english.movieName.ifBlank { query },
                year = english.year.takeIf { it > 0 } ?: (year ?: 0),
                english = english,
                turkish = turkish,
                englishText = englishText,
            ),
        )
    }

    /**
     * Filmi okunmak üzere kitaplığa koyar.
     *
     * Okuma ekranına replikler gidiyor, birleştirilmiş cümleler değil: filmi
     * izlerken ekranda gördüğün parça replik.
     */
    suspend fun saveFilm(pair: SubtitlePair): Long = bookRepository.importFilm(
        title = titleOf(pair),
        release = pair.english.release,
        sentences = SubtitleText.cues(pair.englishText),
    )

    /**
     * Bu altyazı kitaplıkta zaten varsa kaydının kimliği; aynı filmi yeniden
     * aratınca ikinci kez eklenebiliyordu. Metin dosyası kayıpsa yok sayılıyor:
     * açılmayan kaydın yerine film yeniden eklenebilsin.
     */
    suspend fun findSaved(pair: SubtitlePair): Long? = withContext(Dispatchers.IO) {
        val title = titleOf(pair).trim()
        entryRepository.listByType(EntryType.DOCUMENT).firstOrNull { entry ->
            val source = entry.source.orEmpty()
            HighlightRef.isFilmDocument(source) && entry.title == title && entry.body == pair.english.release &&
                File(source.substringAfter(':', "")).isFile
        }?.id
    }

    private fun titleOf(pair: SubtitlePair): String = buildString {
        append(pair.movie)
        if (pair.year > 0) append(" (").append(pair.year).append(")")
    }

    private companion object {
        /** Bu kadar replik yoksa elimizdeki şey altyazı değildir. */
        const val MIN_LINES = 20
    }
}
