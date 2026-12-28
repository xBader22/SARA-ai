package com.example.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SaraRepositoryTest {

    private lateinit var repository: SaraRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("sara_local.db")
        context.getSharedPreferences("sara_profile", Context.MODE_PRIVATE).edit().clear().commit()
        repository = SaraRepository(context)
    }

    @Test
    fun memoryCrud_persistsAndUpdatesLocally() = runBlocking {
        val memoryId = withTimeout(TIMEOUT_MS) {
            repository.addMemory("قهوة الصباح", "يفضل قهوة فلات وايت بدون سكر", "preference", 5).getOrThrow()
        }
        assertTrue(memoryId.isNotEmpty())

        val memoriesAfterAdd = withTimeout(TIMEOUT_MS) {
            repository.observeMemories().first()
        }
        assertEquals(1, memoriesAfterAdd.size)
        assertEquals("قهوة الصباح", memoriesAfterAdd.first().title)
        assertEquals("preference", memoriesAfterAdd.first().category)
        assertEquals(5, memoriesAfterAdd.first().importance)

        repository.updateMemory(memoryId, "قهوة الصباح", "يفضل أمريكانو بارد", "preference", 4).getOrThrow()
        val memoriesAfterUpdate = withTimeout(TIMEOUT_MS) {
            repository.observeMemories().first()
        }
        assertEquals("يفضل أمريكانو بارد", memoriesAfterUpdate.first().content)
        assertEquals(4, memoriesAfterUpdate.first().importance)

        repository.deleteMemory(memoryId).getOrThrow()
        val memoriesAfterDelete = withTimeout(TIMEOUT_MS) {
            repository.observeMemories().first()
        }
        assertTrue(memoriesAfterDelete.isEmpty())
    }

    @Test
    fun conversationAndMessages_createAddAndCascadeDelete() = runBlocking {
        val convId = repository.createConversation("خطة اليوم").getOrThrow()
        repository.addMessage(convId, "user", "هلا سارة").getOrThrow()
        repository.addMessage(convId, "model", "يا هلا وغلا!").getOrThrow()

        val conversations = withTimeout(TIMEOUT_MS) { repository.observeConversations().first() }
        assertEquals(1, conversations.size)
        assertEquals(2, conversations.first().messageCount)
        assertEquals("يا هلا وغلا!", conversations.first().lastMessage)

        val messages = withTimeout(TIMEOUT_MS) { repository.observeMessages(convId).first() }
        assertEquals(2, messages.size)
        assertEquals("user", messages[0].role)
        assertEquals("model", messages[1].role)

        repository.deleteConversation(convId).getOrThrow()
        assertTrue(withTimeout(TIMEOUT_MS) { repository.observeConversations().first() }.isEmpty())
        assertTrue(withTimeout(TIMEOUT_MS) { repository.observeMessages(convId).first() }.isEmpty())
    }

    @Test
    fun documentsAndProfilePreferences_persistLocally() = runBlocking {
        val docId = repository.addDocument(
            title = "تقرير.pdf",
            summary = "ملخص التقرير",
            extractedContent = "نقطة 1",
            fileType = "pdf",
            fileSizeBytes = 2048L,
            pageCount = 3
        ).getOrThrow()

        val docs = withTimeout(TIMEOUT_MS) { repository.observeDocuments().first() }
        assertEquals(1, docs.size)
        assertEquals(docId, docs.first().id)
        assertEquals("pdf", docs.first().fileType)

        repository.deleteDocument(docId).getOrThrow()
        assertTrue(withTimeout(TIMEOUT_MS) { repository.observeDocuments().first() }.isEmpty())

        repository.updateDialect("modern_standard").getOrThrow()
        repository.updateVoiceMode("calm_assistant").getOrThrow()
        repository.updateMemoryPrivacy(false).getOrThrow()

        val profile = repository.getOrCreateProfile("صديق سارة", null).getOrThrow()
        assertEquals("modern_standard", profile.preferredDialect)
        assertEquals("calm_assistant", profile.voiceMode)
        assertFalse(profile.memoryPrivacyEnabled)
    }

    private companion object {
        const val TIMEOUT_MS = 5000L
    }
}
