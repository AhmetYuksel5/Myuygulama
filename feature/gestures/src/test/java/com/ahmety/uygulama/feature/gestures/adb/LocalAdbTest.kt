package com.ahmety.uygulama.feature.gestures.adb

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalAdbTest {

    // Android 13 sanal telefonunun gerçek çıktısından kısaltıldı.
    private val dump = """
  * Recent #0: Task{4677d66 #6 type=home A=1000:com.android.settings.FallbackHome}
    intent={act=android.intent.action.MAIN cat=[android.intent.category.HOME] flg=0x10000100 cmp=com.android.settings/.FallbackHome}
  * Recent #1: Task{700b7e6 #2 type=standard A=1000:com.android.settings.root}
    affinity=1000:com.android.settings.root
    intent={flg=0x10000000 cmp=com.android.settings/.Settings}
    origActivity=com.android.settings/.Settings
    mActivityComponent=com.android.settings/.homepage.SettingsHomepageActivity
  * Recent #2: Task{1a2b3c #14 type=standard A=10110:com.google.android.gm}
    intent={act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER] flg=0x10200000 cmp=com.google.android.gm/.ConversationListActivityGmail}
  * Recent #3: Task{1a2b3d #15 type=standard A=10110:com.google.android.gm}
    realActivity={com.google.android.gm/com.google.android.gm.ComposeActivityGmail}
    """.trimIndent()

    @Test
    fun gorevNumaralari() {
        assertEquals(listOf(14, 15), LocalAdb.taskIdsOf(dump, "com.google.android.gm"))
        // Ana ekran görevi (type=home) silinmez.
        assertEquals(listOf(2), LocalAdb.taskIdsOf(dump, "com.android.settings"))
        assertEquals(emptyList<Int>(), LocalAdb.taskIdsOf(dump, "com.whatsapp"))
    }
}
