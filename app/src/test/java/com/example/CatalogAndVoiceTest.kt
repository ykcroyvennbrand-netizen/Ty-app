package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.content.CuratedQuizLibrary
import com.example.data.content.HadithCatalogRepository
import com.example.data.content.IslamicKnowledgeLibrary
import com.example.data.content.QuizCatalogRepository
import com.example.data.content.StoryCatalogRepository
import com.example.data.model.StoryCategory
import com.example.localization.AppLanguage
import com.example.localization.StringsBn
import com.example.localization.StringsEn
import com.example.voice.MuftiPlaybackStatus
import com.example.voice.MuftiSpeechPreprocessor
import com.example.voice.MuftiVoiceController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CatalogAndVoiceTest {

    @Test
    fun hadithCatalog_loadsExactly1000UniqueEntriesAndFiltersAndPaginates() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = HadithCatalogRepository(context)

        val catalog = repo.getCatalog()
        assertEquals(1000, catalog.size)

        // Verify unique IDs and unique EN/BN translations
        assertEquals(1000, catalog.map { it.id }.toSet().size)
        assertEquals(1000, catalog.map { it.textEn.trim().lowercase() }.toSet().size)
        assertEquals(1000, catalog.map { it.textBn.trim() }.toSet().size)
        assertTrue(catalog.all { it.narratorEn.isNotBlank() && it.narratorBn.isNotBlank() && it.referenceSource.isNotBlank() })

        val topics = repo.computeTopicsWithCounts(catalog)
        assertTrue(topics.size >= 15)
        assertEquals(1000, topics.sumOf { it.count })

        // Verify fast indexed search
        val imanMatches = repo.searchAndFilter(emptyList(), emptyList(), "Iman & Aqeedah", "")
        assertTrue(imanMatches.isNotEmpty())
        assertTrue(imanMatches.all { it.topic.equals("Iman & Aqeedah", ignoreCase = true) || it.textEn.contains("iman", true) })

        val keywordMatches = repo.searchAndFilter(emptyList(), emptyList(), "ALL", "intentions")
        assertTrue(keywordMatches.isNotEmpty())

        // Verify pagination slice size
        val firstPage = catalog.take(HadithCatalogRepository.PAGE_SIZE)
        assertEquals(25, firstPage.size)
    }

    @Test
    fun quizCatalog_loadsExactly1000UniqueQuestionsAcross8CategoriesAnd80Lessons() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = QuizCatalogRepository(context)

        val catalog = repo.getCatalog()
        assertEquals(1000, catalog.size)
        assertEquals(1000, catalog.map { it.id }.toSet().size)
        assertEquals(1000, catalog.map { it.questionEn.trim().lowercase() }.toSet().size)
        assertEquals(1000, catalog.map { it.questionBn.trim() }.toSet().size)
        assertTrue(catalog.all { it.questionEn.length <= 950 && it.referenceSource.isNotBlank() })

        val categories = repo.getCategories()
        assertEquals(8, categories.size)
        categories.forEach { cat ->
            val inCategory = catalog.count { it.categoryId == cat.id }
            assertEquals("Category ${cat.id} must have 125 questions", 125, inCategory)
        }

        val lessons = repo.getLessons()
        assertEquals(80, lessons.size)
        lessons.forEach { lesson ->
            val lessonQuestions = repo.getQuestionsForLesson(lesson.id)
            assertTrue("Lesson ${lesson.id} must have >= 12 questions", lessonQuestions.size >= 12)
        }

        val topicQuiz = repo.getQuestionsForTopic("Salah", requestedCount = 20)
        assertEquals(20, topicQuiz.size)
    }

    @Test
    fun islamicKnowledgeLibrary_afterAttachCatalogs_exposes1000Hadiths1000QuestionsAnd50Stories() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hadithRepo = HadithCatalogRepository(context).also { it.getCatalog() }
        val storyRepo = StoryCatalogRepository(context).also { it.getCatalog() }
        val quizRepo = QuizCatalogRepository(context).also { it.getCatalog() }

        IslamicKnowledgeLibrary.attachCatalogs(hadithRepo, storyRepo, quizRepo)

        assertEquals(1000, IslamicKnowledgeLibrary.getAllDailyHadiths().size)
        assertEquals(1000, IslamicKnowledgeLibrary.getAllQuizQuestions().size)
        assertEquals(8, IslamicKnowledgeLibrary.getCuratedCategories().size)
        assertEquals(80, IslamicKnowledgeLibrary.getCuratedLessons().size)
        assertEquals(50, IslamicKnowledgeLibrary.getAllProphetStories().size)
    }

    @Test
    fun storiesCatalog_loadsAll50StoriesAcross4CategoriesWithQuizTies() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = StoryCatalogRepository(context)

        val stories = repo.getCatalog()
        assertEquals(50, stories.size)

        val byCategory = stories.groupBy { it.resolvedCategory }
        assertEquals(25, byCategory[StoryCategory.PROPHETS]?.size ?: 0)
        assertEquals(10, byCategory[StoryCategory.SAHABA]?.size ?: 0)
        assertEquals(9, byCategory[StoryCategory.QURANIC_STORIES]?.size ?: 0)
        assertEquals(6, byCategory[StoryCategory.HISTORICAL_LESSONS]?.size ?: 0)

        // Ensure every story has EN + BN titles, summaries, chapters, and lessons
        assertTrue(stories.all {
            it.titleEn.isNotBlank() && it.titleBn.isNotBlank() &&
                it.summaryEn.isNotBlank() && it.summaryBn.isNotBlank() &&
                it.chapters.isNotEmpty()
        })

        // Category filtering & Bangla search
        val sahabaResults = repo.filterStories(emptyList(), StoryCategory.SAHABA, "")
        assertEquals(10, sahabaResults.size)

        val dhulQarnaynQuiz = CuratedQuizLibrary.getQuestionsForTopic("Story of Dhul-Qarnayn", 5)
        assertTrue(dhulQarnaynQuiz.isNotEmpty())

        val badrQuiz = CuratedQuizLibrary.getQuestionsForTopic("Battle of Badr", 5)
        assertTrue(badrQuiz.isNotEmpty())
    }

    @Test
    fun muftiSpeechPreprocessor_cleansMarkdownAndSplitsBilingualChunksSafely() {
        val rawEn = "### Direct Answer\n**Bismillah.** Actions are by *intentions* ﷺ. Keep striving!"
        val cleanedEn = MuftiSpeechPreprocessor.cleanForSpeech(rawEn)
        assertFalse(cleanedEn.contains("###"))
        assertFalse(cleanedEn.contains("**"))
        assertTrue(cleanedEn.contains("sallallahu alayhi wa sallam"))

        val longText = buildString {
            repeat(15) { idx ->
                append("Sentence number $idx teaches sincerity and patience in worship. ")
            }
        }
        val chunks = MuftiSpeechPreprocessor.splitIntoChunks(longText, maxChunkChars = 180)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 180 })

        val bnText = "নিয়ত অনুযায়ী প্রতিটি কাজের প্রতিফল নির্ধারিত হয়। সবর ও শোকরের সাথে চলুন।"
        assertTrue(MuftiSpeechPreprocessor.containsBanglaScript(bnText))
        assertEquals(AppLanguage.BANGLA, MuftiSpeechPreprocessor.resolveSpeechLanguage(bnText, AppLanguage.ENGLISH))
        val bnChunks = MuftiSpeechPreprocessor.splitIntoChunks(bnText, maxChunkChars = 70)
        assertTrue(bnChunks.isNotEmpty())
    }

    @Test
    fun muftiVoiceController_handlesPauseResumeStopSpeedAndReleaseSafely() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = MuftiVoiceController(context)

        assertEquals(MuftiPlaybackStatus.IDLE, controller.state.value.status)
        assertEquals(1.0f, controller.state.value.speechRate)

        controller.cycleSpeechRate()
        assertEquals(1.15f, controller.state.value.speechRate)
        controller.cycleSpeechRate()
        assertEquals(0.85f, controller.state.value.speechRate)
        controller.cycleSpeechRate()
        assertEquals(1.0f, controller.state.value.speechRate)

        controller.speak(
            itemId = "test_msg",
            title = "AI Mufti",
            rawText = "Assalamu alaikum. Patience is light.",
            appLanguage = AppLanguage.ENGLISH,
            banglaVoiceUnavailableHint = StringsEn.voiceBanglaFallbackMessage,
            ttsUnavailableHint = StringsEn.voiceUnavailableMessage
        )
        // Pause/stop/release must never throw even in Robolectric without native TTS audio service
        controller.pauseIfActive()
        controller.stop()
        assertEquals(MuftiPlaybackStatus.IDLE, controller.state.value.status)
        controller.release()
    }

    @Test
    fun quizViewModel_resolvesLevel5QuestionsFromQuizCatalogRepository() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val quizRepo = QuizCatalogRepository(context)
        val level5Lesson = quizRepo.getLessons().first { it.id == "cur_les_fiqh_5" }

        val vm = com.example.ui.viewmodel.QuizViewModel(
            currentUserId = "offline_learner",
            lesson = level5Lesson,
            initialHearts = 5L,
            learningRepository = null,
            quizCatalogRepository = quizRepo,
            preloadedQuestions = null,
            fallbackQuestions = emptyList()
        )
        // Wait briefly for flow emission while pumping Robolectric's main Looper
        var resolved = emptyList<com.example.data.model.QuizQuestion>()
        repeat(40) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            val st = vm.questionsState.value
            if (st is com.example.data.model.UiState.Success && st.data.isNotEmpty()) {
                resolved = st.data
                return@repeat
            }
            kotlinx.coroutines.delay(50L)
        }
        assertTrue("Level 5 lesson should load >= 12 questions from catalog", resolved.size >= 12)
        assertTrue(resolved.all { it.lessonId == "cur_les_fiqh_5" })
    }

    @Test
    fun offlineProgressPreferences_persistsXpDailyStreakAndBookmarks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = com.example.data.content.OfflineProgressPreferences(context)
        val today = "2026-12-19"
        val yesterday = "2026-12-18"

        // Same-day completions do not artificially inflate daily streak above 1
        assertEquals(1L, com.example.data.content.OfflineProgressPreferences.computeUpdatedStreak("", 0L, today, yesterday))
        assertEquals(1L, com.example.data.content.OfflineProgressPreferences.computeUpdatedStreak(today, 1L, today, yesterday))
        assertEquals(4L, com.example.data.content.OfflineProgressPreferences.computeUpdatedStreak(yesterday, 3L, today, yesterday))

        val bm = com.example.data.model.BookmarkItem(
            id = "bm_1",
            userId = "offline_learner",
            titleEn = "Test",
            referenceSource = "Bukhari #1"
        )
        val decoded = com.example.data.content.OfflineProgressPreferences.decodeBookmarks(
            com.example.data.content.OfflineProgressPreferences.encodeBookmarks(listOf(bm))
        )
        assertEquals(1, decoded.size)
        assertEquals("Bukhari #1", decoded.first().referenceSource)

        prefs.recordCompletion("cur_les_fiqh_5", earnedXp = 45L, heartsRemaining = 5L, today = today, yesterday = yesterday)
    }
}
