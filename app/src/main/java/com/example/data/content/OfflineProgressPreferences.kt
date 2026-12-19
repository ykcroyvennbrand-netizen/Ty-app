package com.example.data.content

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.BookmarkItem
import com.example.data.model.MAX_HEARTS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Context.offlineProgressDataStore by preferencesDataStore(
    name = "offline_progress_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

data class OfflineProgressSnapshot(
    val xp: Long = 0L,
    val streakCount: Long = 0L,
    val hearts: Long = MAX_HEARTS,
    val completedLessons: List<String> = emptyList(),
    val lastStudyDate: String = "",
    val bookmarks: List<BookmarkItem> = emptyList()
)

class OfflineProgressPreferences(private val context: Context) {

    private object Keys {
        val XP: Preferences.Key<Long> = longPreferencesKey("offline_xp")
        val STREAK: Preferences.Key<Long> = longPreferencesKey("offline_streak")
        val HEARTS: Preferences.Key<Long> = longPreferencesKey("offline_hearts")
        val COMPLETED_LESSONS: Preferences.Key<Set<String>> = stringSetPreferencesKey("offline_completed_lessons")
        val LAST_STUDY_DATE: Preferences.Key<String> = stringPreferencesKey("offline_last_study_date")
        val BOOKMARKS_JSON: Preferences.Key<String> = stringPreferencesKey("offline_bookmarks_json")
    }

    val progressFlow: Flow<OfflineProgressSnapshot> = context.offlineProgressDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            OfflineProgressSnapshot(
                xp = (prefs[Keys.XP] ?: 0L).coerceAtLeast(0L),
                streakCount = (prefs[Keys.STREAK] ?: 0L).coerceAtLeast(0L),
                hearts = (prefs[Keys.HEARTS] ?: MAX_HEARTS).coerceIn(1L, MAX_HEARTS),
                completedLessons = prefs[Keys.COMPLETED_LESSONS].orEmpty().sorted(),
                lastStudyDate = prefs[Keys.LAST_STUDY_DATE].orEmpty(),
                bookmarks = decodeBookmarks(prefs[Keys.BOOKMARKS_JSON].orEmpty())
            )
        }

    suspend fun recordCompletion(
        lessonId: String,
        earnedXp: Long,
        heartsRemaining: Long,
        today: String = currentDateString(),
        yesterday: String = yesterdayDateString()
    ) {
        runCatching {
            context.offlineProgressDataStore.edit { prefs ->
                val currentXp = (prefs[Keys.XP] ?: 0L).coerceAtLeast(0L)
                val currentStreak = (prefs[Keys.STREAK] ?: 0L).coerceAtLeast(0L)
                val lastDate = prefs[Keys.LAST_STUDY_DATE].orEmpty()
                val newStreak = computeUpdatedStreak(
                    previousLastStudyDate = lastDate,
                    currentStreak = currentStreak,
                    today = today,
                    yesterday = yesterday
                )
                prefs[Keys.XP] = currentXp + earnedXp.coerceAtLeast(0L)
                prefs[Keys.STREAK] = newStreak
                prefs[Keys.HEARTS] = heartsRemaining.coerceIn(1L, MAX_HEARTS)
                prefs[Keys.LAST_STUDY_DATE] = today
                if (lessonId.isNotBlank() && !lessonId.startsWith("ai_mufti_")) {
                    val existingCompleted = prefs[Keys.COMPLETED_LESSONS].orEmpty()
                    prefs[Keys.COMPLETED_LESSONS] = existingCompleted + lessonId
                }
            }
        }
    }

    suspend fun saveBookmarks(bookmarks: List<BookmarkItem>) {
        runCatching {
            context.offlineProgressDataStore.edit { prefs ->
                prefs[Keys.BOOKMARKS_JSON] = encodeBookmarks(bookmarks)
            }
        }
    }

    companion object {
        fun computeUpdatedStreak(
            previousLastStudyDate: String,
            currentStreak: Long,
            today: String = currentDateString(),
            yesterday: String = yesterdayDateString()
        ): Long = when (previousLastStudyDate) {
            today -> currentStreak.coerceAtLeast(1L)
            yesterday -> currentStreak + 1L
            else -> 1L
        }

        fun currentDateString(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        fun yesterdayDateString(): String {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -1)
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
        }

        internal fun encodeBookmarks(bookmarks: List<BookmarkItem>): String {
            val array = JSONArray()
            bookmarks.forEach { item ->
                array.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("userId", item.userId)
                        put("titleEn", item.titleEn)
                        put("titleBn", item.titleBn)
                        put("arabicText", item.arabicText)
                        put("contentEn", item.contentEn)
                        put("contentBn", item.contentBn)
                        put("referenceSource", item.referenceSource)
                        put("sourceType", item.sourceType)
                        put("note", item.note)
                    }
                )
            }
            return array.toString()
        }

        internal fun decodeBookmarks(raw: String): List<BookmarkItem> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                val out = ArrayList<BookmarkItem>(array.length())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    out.add(
                        BookmarkItem(
                            id = obj.optString("id"),
                            userId = obj.optString("userId", "offline_learner"),
                            titleEn = obj.optString("titleEn"),
                            titleBn = obj.optString("titleBn"),
                            arabicText = obj.optString("arabicText"),
                            contentEn = obj.optString("contentEn"),
                            contentBn = obj.optString("contentBn"),
                            referenceSource = obj.optString("referenceSource"),
                            sourceType = obj.optString("sourceType", "HADITH"),
                            note = obj.optString("note")
                        )
                    )
                }
                out
            }.getOrDefault(emptyList())
        }
    }
}
