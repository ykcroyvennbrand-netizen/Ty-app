package com.example

import com.example.data.content.CuratedMuftiKnowledgeEngine
import com.example.data.model.AiMuftiContext
import com.example.localization.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CuratedMuftiKnowledgeEngineTest {

    @Test
    fun detectsBanglaAndBanglishLanguage() {
        assertEquals(
            AppLanguage.BANGLA,
            CuratedMuftiKnowledgeEngine.detectResponseLanguage("নামাজ কিভাবে পড়ব?", AppLanguage.ENGLISH)
        )
        assertEquals(
            AppLanguage.BANGLA,
            CuratedMuftiKnowledgeEngine.detectResponseLanguage("oju kivabe korbo?", AppLanguage.ENGLISH)
        )
        assertEquals(
            AppLanguage.ENGLISH,
            CuratedMuftiKnowledgeEngine.detectResponseLanguage("How do I perform Wudu?", AppLanguage.ENGLISH)
        )
    }

    @Test
    fun answersGreetingWarmlyInBothLanguages() {
        val en = CuratedMuftiKnowledgeEngine.generateAnswer("Assalamu Alaikum", AppLanguage.ENGLISH, null)
        assertTrue(en.replyText.contains("Wa Alaikum Assalam"))
        assertTrue(en.followUpSuggestions.isNotEmpty())

        val bn = CuratedMuftiKnowledgeEngine.generateAnswer("আসসালামু আলাইকুম", AppLanguage.BANGLA, null)
        assertTrue(bn.replyText.contains("আলাইকুমুস সালাম"))
        assertTrue(bn.followUpSuggestions.isNotEmpty())
    }

    @Test
    fun answersFiqhQuestionsWithScholarlyStructureAndReferences() {
        val wudu = CuratedMuftiKnowledgeEngine.generateAnswer("How to make wudu and what breaks it?", AppLanguage.ENGLISH, null)
        assertTrue(wudu.replyText.contains("###"))
        assertTrue(wudu.replyText.contains("Wallahu A'lam") || wudu.replyText.contains("Allah knows best"))
        assertTrue(wudu.followUpSuggestions.size >= 2)

        val zakatBn = CuratedMuftiKnowledgeEngine.generateAnswer("যাকাত কার উপর ফরজ এবং নিসাব কত?", AppLanguage.BANGLA, null)
        assertTrue(zakatBn.replyText.contains("২.৫%") || zakatBn.replyText.contains("2.5%"))
        assertTrue(zakatBn.replyText.contains("###"))
    }

    @Test
    fun answersAttachedContextQuestions() {
        val ctx = AiMuftiContext(
            questionText = "Actions are judged by intentions",
            arabicText = "إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ",
            explanation = "Every deed depends on sincere intention for Allah.",
            referenceSource = "Sahih al-Bukhari 1"
        )
        val res = CuratedMuftiKnowledgeEngine.generateAnswer("Please explain this hadith", AppLanguage.ENGLISH, ctx)
        assertTrue(res.replyText.contains("Sahih al-Bukhari 1"))
        assertTrue(res.replyText.contains("إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ"))
    }

    @Test
    fun answersProphetStoryQueries() {
        val story = CuratedMuftiKnowledgeEngine.generateAnswer("Tell me the story of Prophet Yusuf", AppLanguage.ENGLISH, null)
        assertTrue(story.replyText.contains("Yusuf"))
        assertTrue(story.replyText.contains("###"))
    }

    @Test
    fun greetingFollowedByQuestionStillAnswersTheQuestion() {
        val resEn = CuratedMuftiKnowledgeEngine.generateAnswer("Salam how to do wudu", AppLanguage.ENGLISH, null)
        assertTrue(resEn.replyText.contains("Surah Al-Ma'idah (5:6)"))

        val resBn = CuratedMuftiKnowledgeEngine.generateAnswer("হ্যালো যাকাত কত শতাংশ?", AppLanguage.BANGLA, null)
        assertTrue(resBn.replyText.contains("২.৫%") || resBn.replyText.contains("যাকাত"))
    }

    @Test
    fun supportsTwoCharBanglaTermsAndExtraFiqhTopics() {
        val hajjBn = CuratedMuftiKnowledgeEngine.generateAnswer("হজ কখন ফরজ?", AppLanguage.BANGLA, null)
        assertTrue(hajjBn.replyText.contains("৩:৯৭") || hajjBn.replyText.contains("হজ"))

        val qasrEn = CuratedMuftiKnowledgeEngine.generateAnswer("How does traveler Qasr prayer work?", AppLanguage.ENGLISH, null)
        assertTrue(qasrEn.replyText.contains("Qasr") && qasrEn.replyText.contains("4:101"))

        val sleepEn = CuratedMuftiKnowledgeEngine.generateAnswer("What should I recite before sleep or after a nightmare?", AppLanguage.ENGLISH, null)
        assertTrue(sleepEn.replyText.contains("Ayat al-Kursi") && sleepEn.replyText.contains("5010"))
    }
}
