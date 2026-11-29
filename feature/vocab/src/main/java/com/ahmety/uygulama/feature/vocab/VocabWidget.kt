package com.ahmety.uygulama.feature.vocab

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.color.ColorProviders
import androidx.glance.color.colorProviders
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.ahmety.uygulama.core.designsystem.MerkezDarkColors
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.MerkezLightColors
import com.ahmety.uygulama.core.model.VocabDecision
import com.ahmety.uygulama.core.model.VocabStatus
import com.ahmety.uygulama.core.model.startOfDay
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex

/**
 * Ana ekrandaki tekrar kartı.
 *
 * Tekrar uygulamayı açmayı bekliyordu; açılmayan gün tekrar da olmuyordu.
 * Kart sıradaki kelimeyi ana ekranda gösteriyor: düşün, kelimeye dokunup
 * anlamına bak, "Bildim" ya da "Bilemedim" de. Karar uygulamadakiyle aynı
 * yoldan kaydediliyor, tekrar programı tek.
 *
 * Kartın gösterdiği kelime ve anlamı widget'ın kendi durumunda tutuluyor;
 * her düğme kararı kaydedip sıradaki kelimeyi oraya yazıyor.
 */
class VocabWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        refresh(context, id)
        provideContent {
            // Sistemin dinamik renkleri yerine uygulamanın kendi renkleri:
            // widget uygulamanın bir parçası gibi görünsün, duvar kâğıdına
            // göre başka bir uygulamaya benzemesin.
            GlanceTheme(colors = WidgetColors) {
                Content(context, currentState())
            }
        }
    }

    @Composable
    private fun Content(context: Context, state: Preferences) {
        val word = state[WORD].orEmpty()
        val meaning = state[MEANING].orEmpty()
        val count = state[COUNT] ?: 0
        val revealed = state[REVEALED] == true
        val busy = state[BUSY] == true
        val openVocab = actionStartActivity(MerkezDeepLink.intent(context, MerkezDeepLink.Route.VOCAB))
        val colors = GlanceTheme.colors

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(colors.widgetBackground)
                .systemCorner()
                .padding(16.dp),
        ) {
            Text(
                text = if (count > 0) "Bugün $count kelime" else "Kelime tekrarı",
                style = TextStyle(
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    // Glance'te yarı kalın yok; orta kalınlık en yakını.
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                modifier = GlanceModifier.fillMaxWidth().clickable(openVocab),
            )

            if (word.isBlank()) {
                EmptyState(state, openVocab)
                return@Column
            }

            // Anlam açılmadan sözcüğün kendisi düğme: eskiden ayrı bir
            // 'Anlamı' düğmesi vardı ve üç düğme yan yana sığmıyordu.
            // Açıldıktan sonra aynı alan uygulamadaki desteyi açıyor.
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .clickable(if (revealed) openVocab else actionRunCallback<RevealAction>())
                    .padding(top = 8.dp, bottom = 8.dp),
            ) {
                Text(
                    text = word,
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 2,
                )
                Spacer(GlanceModifier.height(4.dp))
                if (revealed) {
                    Text(
                        text = meaning.ifBlank { "Anlamı henüz yok. Uygulamada kartını aç." },
                        style = TextStyle(color = colors.primary, fontSize = 15.sp),
                        maxLines = 3,
                    )
                } else {
                    Text(
                        text = "Anlamı için dokun",
                        style = TextStyle(
                            color = colors.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }

            if (revealed) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Kayıt sürerken iki düğme de kilitli: ikinci basış aynı
                    // kelimeye ikinci bir karar yazıyor, merdivende iki
                    // basamak oynatıyordu.
                    Button(
                        text = if (busy) "Kaydediliyor…" else "Bilemedim",
                        onClick = actionRunCallback<AnswerAction>(actionParametersOf(KNEW to false)),
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            backgroundColor = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    Button(
                        text = "Bildim",
                        onClick = actionRunCallback<AnswerAction>(actionParametersOf(KNEW to true)),
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            backgroundColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
            }
        }
    }

    /**
     * Gösterilecek kelime yokken iki ayrı durum: hiç kelime eklenmemiş
     * (yol göster) ya da bugünkü tekrar bitmiş (yarını söyle). Eskiden
     * ikisi de 'Bugünlük tekrar bitti' diyordu; yeni kullanıcı ne
     * yapacağını bilmiyordu.
     */
    @Composable
    private fun EmptyState(state: Preferences, openVocab: Action) {
        val colors = GlanceTheme.colors
        val hasWords = state[HAS_WORDS] ?: true
        val tomorrow = state[TOMORROW] ?: 0
        Spacer(GlanceModifier.height(8.dp))
        Text(
            text = if (hasWords) "Bugünlük tekrar bitti" else "Henüz kelime yok",
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 2,
        )
        if (hasWords) {
            if (tomorrow > 0) {
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = "Sıradaki: yarın $tomorrow kelime",
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 14.sp),
                    maxLines = 1,
                )
            }
        } else {
            Spacer(GlanceModifier.height(12.dp))
            Button(
                text = "Uygulamayı aç",
                onClick = openVocab,
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = colors.primary,
                    contentColor = colors.onPrimary,
                ),
                maxLines = 1,
            )
        }
    }

    companion object {
        internal val WORD = stringPreferencesKey("word")
        internal val MEANING = stringPreferencesKey("meaning")
        internal val COUNT = intPreferencesKey("count")
        internal val REVEALED = booleanPreferencesKey("revealed")

        /** Karar yazılırken doğru; düğmeleri kilitliyor. */
        internal val BUSY = booleanPreferencesKey("busy")

        /** Sözlükte hiç kelime var mı; boş durumun hangisi olduğunu seçiyor. */
        internal val HAS_WORDS = booleanPreferencesKey("has_words")

        /** Yarın vadesi gelecek kelime sayısı; tekrar bitince söyleniyor. */
        internal val TOMORROW = intPreferencesKey("tomorrow")
        internal val KNEW = ActionParameters.Key<Boolean>("knew")

        /**
         * Aynı süreçte iki kararın üst üste yazılmasını engelliyor. Durumdaki
         * [BUSY] ekranı kilitliyor ama iki hızlı basış onu okumadan önce
         * ikisi de geçebiliyor; kilit bu arayı kapatıyor.
         */
        internal val writeLock = Mutex()

        /** Sıradaki kelimeyi bulup kartın durumuna yazar. */
        internal suspend fun refresh(context: Context, id: GlanceId) {
            val repository = EntryPointAccessors
                .fromApplication(context.applicationContext, VocabWidgetEntryPoint::class.java)
                .repository()
            val schedule = schedule(repository)
            val next = schedule.today.firstOrNull()
            updateAppWidgetState(context, id) { prefs ->
                prefs[WORD] = next?.first.orEmpty()
                prefs[MEANING] = next?.second.orEmpty()
                prefs[COUNT] = schedule.today.size
                prefs[REVEALED] = false
                prefs[BUSY] = false
                prefs[HAS_WORDS] = schedule.hasWords
                prefs[TOMORROW] = schedule.tomorrow
            }
        }

        private class Schedule(
            val today: List<Pair<String, String>>,
            val tomorrow: Int,
            val hasWords: Boolean,
        )

        /**
         * Bugün vadesi gelen kelimeler, en çok bekleyenden başlayarak; ve
         * yarın gelecek olanların sayısı. Uygulamanın tekrar bölmesiyle aynı
         * kural: yalnız çalışılmış ve vadesi gelmiş kelimeler.
         */
        private suspend fun schedule(repository: VocabRepository): Schedule {
            val now = repository.nowMillis()
            val endOfToday = startOfDay(now, repository.zoneOffsetMillis(now)) + DAY_MILLIS
            val endOfTomorrow = endOfToday + DAY_MILLIS
            val meanings = repository.observeBookWords().first().associate { it.word to it.meaning }
            val studied = repository.observeProgress().first()
                .filter { entry ->
                    // Eski kayıtlarda "emin değilim" de var; o da öğreniliyor demek.
                    (entry.status == VocabStatus.LEARNING.name || entry.status == "UNSURE") &&
                        entry.lastReviewedAt != null &&
                        entry.word in meanings
                }
            val today = studied
                .filter { (it.dueAt ?: Long.MAX_VALUE) <= endOfToday }
                .sortedBy { it.dueAt }
                .map { it.word to meanings[it.word].orEmpty() }
            val tomorrow = studied.count {
                val due = it.dueAt ?: Long.MAX_VALUE
                due in (endOfToday + 1)..endOfTomorrow
            }
            return Schedule(today = today, tomorrow = tomorrow, hasWords = meanings.isNotEmpty())
        }

        private const val DAY_MILLIS = 86_400_000L
    }
}

/**
 * Köşe, ana ekrandaki öteki widget'larla aynı olsun diye sistemin
 * yarıçapı. O değer Android 12'de geldi; öncesinde Glance köşe
 * yuvarlamayı zaten desteklemiyor, o yüzden dokunmuyoruz.
 */
private fun GlanceModifier.systemCorner(): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        this
    }

/**
 * Uygulama renklerinden Glance renk takımı. glance-material3 bağımlılığı
 * yok; aynı eşlemeyi gündüz/gece renk sağlayıcılarıyla elle kuruyoruz.
 * Widget zemini kartların zemini (surfaceContainerLow).
 */
private val WidgetColors: ColorProviders = glanceColors(light = MerkezLightColors, dark = MerkezDarkColors)

private fun glanceColors(light: ColorScheme, dark: ColorScheme): ColorProviders {
    fun pick(role: ColorScheme.() -> androidx.compose.ui.graphics.Color) =
        ColorProvider(day = light.role(), night = dark.role())
    return colorProviders(
        primary = pick { primary },
        onPrimary = pick { onPrimary },
        primaryContainer = pick { primaryContainer },
        onPrimaryContainer = pick { onPrimaryContainer },
        secondary = pick { secondary },
        onSecondary = pick { onSecondary },
        secondaryContainer = pick { secondaryContainer },
        onSecondaryContainer = pick { onSecondaryContainer },
        tertiary = pick { tertiary },
        onTertiary = pick { onTertiary },
        tertiaryContainer = pick { tertiaryContainer },
        onTertiaryContainer = pick { onTertiaryContainer },
        error = pick { error },
        errorContainer = pick { errorContainer },
        onError = pick { onError },
        onErrorContainer = pick { onErrorContainer },
        background = pick { background },
        onBackground = pick { onBackground },
        surface = pick { surface },
        onSurface = pick { onSurface },
        surfaceVariant = pick { surfaceVariant },
        onSurfaceVariant = pick { onSurfaceVariant },
        outline = pick { outline },
        inverseOnSurface = pick { inverseOnSurface },
        inverseSurface = pick { inverseSurface },
        inversePrimary = pick { inversePrimary },
        widgetBackground = pick { surfaceContainerLow },
    )
}

class VocabWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VocabWidget()
}

class RevealAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { it[VocabWidget.REVEALED] = true }
        VocabWidget().update(context, glanceId)
    }
}

/**
 * Bildim / Bilemedim. Uygulamadaki kartla aynı anlam: bilemedim, anlamını
 * açıp hatırlayamamak demek (merdivende bir basamak geri).
 */
class AnswerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        // Önceki karar hâlâ yazılıyorsa bu basış yok sayılıyor.
        if (!VocabWidget.writeLock.tryLock()) return
        try {
            val state = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
            if (state[VocabWidget.BUSY] == true) return
            val knew = parameters[VocabWidget.KNEW] ?: true
            val word = state[VocabWidget.WORD].orEmpty()
            updateAppWidgetState(context, glanceId) { it[VocabWidget.BUSY] = true }
            VocabWidget().update(context, glanceId)
            try {
                if (word.isNotBlank()) {
                    EntryPointAccessors
                        .fromApplication(context.applicationContext, VocabWidgetEntryPoint::class.java)
                        .repository()
                        .applyDecision(word, VocabDecision.STUDIED, revealed = !knew)
                }
                VocabWidget.refresh(context, glanceId)
            } finally {
                // Yazma yarıda kalsa da düğmeler kilitli kalmasın.
                updateAppWidgetState(context, glanceId) { it[VocabWidget.BUSY] = false }
                VocabWidget().update(context, glanceId)
            }
        } finally {
            VocabWidget.writeLock.unlock()
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface VocabWidgetEntryPoint {
    fun repository(): VocabRepository
}
