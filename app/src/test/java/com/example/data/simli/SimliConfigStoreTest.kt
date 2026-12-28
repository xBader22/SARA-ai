package com.example.data.simli

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
class SimliConfigStoreTest {

    private lateinit var store: SimliConfigStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("sara_simli_config", Context.MODE_PRIVATE).edit().clear().commit()
        store = SimliConfigStore(context)
    }

    @Test
    fun defaultSettings_areNotReadyUntilConfigured() {
        val initial = store.load()
        assertFalse(initial.isReadyForCurrentMode)
        assertEquals(SimliCallMode.COMPOSE, initial.mode)
        assertTrue(initial.handsFreeAutoListen)
    }

    @Test
    fun saveAndLoad_persistsComposeAndAutoAgentModes() {
        store.save(
            SimliSettings(
                apiKey = "test-key-123",
                faceId = "face-abc",
                agentId = "",
                mode = SimliCallMode.COMPOSE,
                handsFreeAutoListen = false
            )
        )
        val composeLoaded = store.load()
        assertTrue(composeLoaded.isReadyForCurrentMode)
        assertEquals("face-abc", composeLoaded.faceId)
        assertFalse(composeLoaded.handsFreeAutoListen)

        store.save(composeLoaded.copy(mode = SimliCallMode.AUTO_AGENT, agentId = ""))
        assertFalse(store.load().isReadyForCurrentMode)

        store.save(composeLoaded.copy(mode = SimliCallMode.AUTO_AGENT, agentId = "agent-xyz"))
        assertTrue(store.load().isReadyForCurrentMode)

        store.clearApiKey()
        assertFalse(store.load().isReadyForCurrentMode)
    }
}
