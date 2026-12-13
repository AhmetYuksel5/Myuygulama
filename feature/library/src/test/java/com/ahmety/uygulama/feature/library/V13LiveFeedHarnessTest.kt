package com.ahmety.uygulama.feature.library

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

/**
 * V13 doğrulayıcısı: bugün indirilmiş canlı akışları uygulamanın kendi
 * ayrıştırıcı ve süzgecinden geçirip rapor yazar. Akış klasörü yoksa atlanır.
 */
class V13LiveFeedHarnessTest {

    private val dir = File("/tmp/claude-0/-home-user-Myuygulama/a9bd83f8-00e0-5551-9803-c8234296134a/scratchpad/v13feeds")

    @Test
    fun v13CanliAkislar() {
        assumeTrue(dir.isDirectory)
        val urls = File(dir, "urls.txt").readLines().filter { it.isNotBlank() }
        val now = System.currentTimeMillis()
        val out = StringBuilder()
        val perSource = ArrayList<Pair<FeedSource, List<RawFeedItem>>>()
        FeedSources.ALL.forEach { src ->
            val idx = urls.indexOf(src.url) + 1
            val f = File(dir, "feed_$idx.xml")
            val raws = runCatching { f.inputStream().use { FeedParser.parse(it, src.site) } }
            if (raws.isFailure) {
                out.append("PARSE FAIL ${src.name} ${src.url}: ${raws.exceptionOrNull()}\n"); return@forEach
            }
            val list = raws.getOrThrow()
            perSource += src to list
            val acc = list.mapNotNull { FeedFilter.accept(it, src) }
            val fresh = acc.filter { it.published <= 0 || now - it.published <= FeedFilter.MAX_AGE_DAYS * 86_400_000L }
            val newest = list.maxOfOrNull { it.published } ?: 0
            out.append("SRC ${src.name} [${src.category.id}] raw=${list.size} accepted=${acc.size} fresh=${fresh.size} newestDays=${if (newest > 0) (now - newest) / 86_400_000L else -1}\n")
            list.forEach { r ->
                val a = FeedFilter.accept(r, src)
                val why = when {
                    a != null -> "OK"
                    FeedFilter.titleBlocked(r.title) -> "title"
                    FeedFilter.urlBlocked(r.link) -> "url"
                    src.fullText && FeedFilter.isPaywallTeaser(r.bodyText) -> "paywall"
                    src.fullText && FeedText.wordCount(r.bodyText) < src.minWords -> "short(${FeedText.wordCount(r.bodyText)})"
                    else -> "topic/sponsor"
                }
                out.append("   $why | ${r.title} | ${r.link} | w=${FeedText.wordCount(r.bodyText)} | img=${r.imageUrl != null} | d=${if (r.published > 0) (now - r.published) / 86_400_000L else -1}\n")
                if (a != null) out.append("        EX: ${a.excerpt.take(160)}\n")
            }
        }
        val sel = FeedFilter.select(perSource, now)
        out.append("\nSELECTED ${sel.size}\n")
        sel.groupBy { it.source }.forEach { (s, l) -> out.append("  $s ${l.size}\n") }
        sel.forEach { out.append("  * [${it.category.id}] ${it.source} | ${it.title} | ${it.url}\n") }

        // Sağlamlık: HTML sayfası, boş gövde, yarım XML.
        listOf("<html><body>Not a feed</body></html>", "", "<rss><channel><item><title>x", "<!DOCTYPE html><html><head><meta charset=utf-8>").forEach { s ->
            val r = runCatching { FeedParser.parse(ByteArrayInputStream(s.toByteArray()), "https://x.com") }
            out.append("ROBUST '${s.take(20)}' -> ${r.map { "ok ${it.size}" }.getOrElse { "throws ${it.javaClass.simpleName}" }}\n")
        }
        File(dir, "v13_report.txt").writeText(out.toString())
    }
}
