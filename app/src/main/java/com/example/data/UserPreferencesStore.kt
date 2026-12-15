package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import com.example.model.LearnerStats
import com.example.model.LearningSpeed
import com.example.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ai_super_learning_prefs")

data class LocalAppSettings(
    val language: AppLanguage = AppLanguage.BN,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val learningSpeed: LearningSpeed = LearningSpeed.NORMAL,
    val maxNestedZipDepth: Int = 3,
    val frameIntervalSec: Int = 30,
    val chunkDurationSec: Int = 240,
    val notificationsEnabled: Boolean = true,
    val autoStartOnUpload: Boolean = true,
    val autoRetryTransient: Boolean = true,
    val batteryAwareThrottling: Boolean = true
)

class UserPreferencesStore(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME = stringPreferencesKey("theme_mode")
        val LEARNING_SPEED = stringPreferencesKey("learning_speed")
        val MAX_NESTED_ZIP_DEPTH = intPreferencesKey("max_nested_zip_depth")
        val FRAME_INTERVAL_SEC = intPreferencesKey("frame_interval_sec")
        val CHUNK_DURATION_SEC = intPreferencesKey("chunk_duration_sec")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val AUTO_START_ON_UPLOAD = booleanPreferencesKey("auto_start_on_upload")
        val AUTO_RETRY_TRANSIENT = booleanPreferencesKey("auto_retry_transient")
        val BATTERY_AWARE_THROTTLING = booleanPreferencesKey("battery_aware_throttling")

        // Real learning gamification metrics
        val TOTAL_XP = intPreferencesKey("learner_total_xp")
        val STREAK_DAYS = intPreferencesKey("learner_streak_days")
        val LESSONS_MASTERED = intPreferencesKey("learner_lessons_mastered")
        val CARDS_REVIEWED = intPreferencesKey("learner_cards_reviewed")
        val QUIZZES_CORRECT = intPreferencesKey("learner_quizzes_correct")
        val LAST_ACTIVE_DATE = stringPreferencesKey("learner_last_active_date")
    }

    val settingsFlow: Flow<LocalAppSettings> = context.dataStore.data.map { prefs ->
        LocalAppSettings(
            language = if (prefs[Keys.LANGUAGE] == AppLanguage.EN.code) AppLanguage.EN else AppLanguage.BN,
            theme = ThemePreference.entries.firstOrNull { it.key == prefs[Keys.THEME] }
                ?: ThemePreference.SYSTEM,
            learningSpeed = LearningSpeed.entries.firstOrNull { it.name == prefs[Keys.LEARNING_SPEED] }
                ?: LearningSpeed.NORMAL,
            maxNestedZipDepth = (prefs[Keys.MAX_NESTED_ZIP_DEPTH] ?: 3).coerceIn(1, 5),
            frameIntervalSec = (prefs[Keys.FRAME_INTERVAL_SEC] ?: 30).coerceIn(5, 300),
            chunkDurationSec = (prefs[Keys.CHUNK_DURATION_SEC] ?: 240).coerceIn(60, 600),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            autoStartOnUpload = prefs[Keys.AUTO_START_ON_UPLOAD] ?: true,
            autoRetryTransient = prefs[Keys.AUTO_RETRY_TRANSIENT] ?: true,
            batteryAwareThrottling = prefs[Keys.BATTERY_AWARE_THROTTLING] ?: true
        )
    }

    val learnerStatsFlow: Flow<LearnerStats> = context.dataStore.data.map { prefs ->
        LearnerStats(
            totalXp = prefs[Keys.TOTAL_XP] ?: 0,
            streakDays = (prefs[Keys.STREAK_DAYS] ?: 0).coerceAtLeast(if ((prefs[Keys.TOTAL_XP] ?: 0) > 0) 1 else 0),
            lessonsMastered = prefs[Keys.LESSONS_MASTERED] ?: 0,
            cardsReviewed = prefs[Keys.CARDS_REVIEWED] ?: 0,
            quizzesCorrect = prefs[Keys.QUIZZES_CORRECT] ?: 0,
            lastActiveDateKey = prefs[Keys.LAST_ACTIVE_DATE].orEmpty()
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME] = theme.key }
    }

    suspend fun setLearningSpeed(speed: LearningSpeed) {
        context.dataStore.edit { it[Keys.LEARNING_SPEED] = speed.name }
    }

    suspend fun updateAutomationSettings(
        autoStartOnUpload: Boolean,
        autoRetryTransient: Boolean,
        batteryAwareThrottling: Boolean = true
    ) {
        context.dataStore.edit {
            it[Keys.AUTO_START_ON_UPLOAD] = autoStartOnUpload
            it[Keys.AUTO_RETRY_TRANSIENT] = autoRetryTransient
            it[Keys.BATTERY_AWARE_THROTTLING] = batteryAwareThrottling
        }
    }

    suspend fun updateProcessingSettings(
        maxNestedZipDepth: Int,
        frameIntervalSec: Int,
        chunkDurationSec: Int,
        notificationsEnabled: Boolean,
        batteryAwareThrottling: Boolean? = null
    ) {
        context.dataStore.edit {
            it[Keys.MAX_NESTED_ZIP_DEPTH] = maxNestedZipDepth.coerceIn(1, 5)
            it[Keys.FRAME_INTERVAL_SEC] = frameIntervalSec.coerceIn(5, 300)
            it[Keys.CHUNK_DURATION_SEC] = chunkDurationSec.coerceIn(60, 600)
            it[Keys.NOTIFICATIONS_ENABLED] = notificationsEnabled
            if (batteryAwareThrottling != null) {
                it[Keys.BATTERY_AWARE_THROTTLING] = batteryAwareThrottling
            }
        }
    }

    suspend fun recordLearningActivity(
        xpDelta: Int,
        lessonMasteredDelta: Int = 0,
        cardReviewedDelta: Int = 0,
        quizCorrectDelta: Int = 0
    ) {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val yesterday = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() - 86_400_000L))
        context.dataStore.edit { prefs ->
            val currentXp = prefs[Keys.TOTAL_XP] ?: 0
            val prevDate = prefs[Keys.LAST_ACTIVE_DATE].orEmpty()
            val prevStreak = prefs[Keys.STREAK_DAYS] ?: 0
            val nextStreak = when (prevDate) {
                today -> prevStreak.coerceAtLeast(1)
                yesterday -> prevStreak + 1
                else -> 1
            }
            prefs[Keys.TOTAL_XP] = (currentXp + xpDelta).coerceAtLeast(0)
            prefs[Keys.STREAK_DAYS] = nextStreak
            prefs[Keys.LAST_ACTIVE_DATE] = today
            if (lessonMasteredDelta != 0) {
                prefs[Keys.LESSONS_MASTERED] = ((prefs[Keys.LESSONS_MASTERED] ?: 0) + lessonMasteredDelta).coerceAtLeast(0)
            }
            if (cardReviewedDelta != 0) {
                prefs[Keys.CARDS_REVIEWED] = ((prefs[Keys.CARDS_REVIEWED] ?: 0) + cardReviewedDelta).coerceAtLeast(0)
            }
            if (quizCorrectDelta != 0) {
                prefs[Keys.QUIZZES_CORRECT] = ((prefs[Keys.QUIZZES_CORRECT] ?: 0) + quizCorrectDelta).coerceAtLeast(0)
            }
        }
    }
}
