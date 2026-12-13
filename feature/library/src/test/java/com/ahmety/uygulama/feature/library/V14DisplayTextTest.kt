package com.ahmety.uygulama.feature.library

import org.junit.Assert.assertFalse
import org.junit.Test

/** V14: listede görünen başlık ve giriş metninde HTML artığı kalmamalı. */
class V14DisplayTextTest {
    private val fixtures = mapOf(
        "atom_dynomight.xml" to "https://dynomight.net",
        "hbr.xml" to "https://hbr.org",
        "substack_experimental_history.xml" to "https://www.experimental-history.com",
        "substack_stulberg.xml" to "https://www.bradstulberg.org",
        "wordpress_calnewport.xml" to "https://calnewport.com",
        "wordpress_fs.xml" to "https://fs.blog",
        "wordpress_indigo.xml" to "https://indigodergisi.com",
    )

    @Test
    fun v14_gorunenMetinTemiz() {
        fixtures.forEach { (name, base) ->
            val raws = javaClass.getResourceAsStream("/feeds/$name")!!.use { FeedParser.parse(it, base) }
            raws.forEach { raw ->
                val excerpt = FeedText.excerpt(FeedFilter.leadText(raw))
                println("V14|$name|${raw.title}|img=${raw.imageUrl}|${excerpt}")
                listOf(raw.title, excerpt).forEach { t ->
                    assertFalse("$name: $t", Regex("""<[a-zA-Z/]|&[a-z]+;|&#\d+;""").containsMatchIn(t))
                }
            }
        }
    }
}
