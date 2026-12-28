package com.example.data.simli

import android.content.Context

enum class SimliCallMode(val id: String, val label: String, val description: String) {
    COMPOSE(
        id = "compose",
        label = "سارة + أفاتار Simli (موصى به)",
        description = "مكالمة مرئية بصوت سارة ولهجتها الكويتية وذاكرتها المحلية مع تحريك شخصية Simli مباشرة."
    ),
    AUTO_AGENT(
        id = "auto",
        label = "Simli Auto Agent",
        description = "الاتصال المباشر بوكيل (Agent ID) مجهز مسبقاً داخل لوحة تحكم Simli."
    );

    companion object {
        fun fromId(id: String?): SimliCallMode =
            entries.firstOrNull { it.id == id } ?: COMPOSE
    }
}

data class SimliSettings(
    val apiKey: String = "",
    val faceId: String = "",
    val agentId: String = "",
    val mode: SimliCallMode = SimliCallMode.COMPOSE,
    val handsFreeAutoListen: Boolean = true
) {
    val isReadyForCurrentMode: Boolean
        get() = apiKey.isNotBlank() && when (mode) {
            SimliCallMode.COMPOSE -> faceId.isNotBlank()
            SimliCallMode.AUTO_AGENT -> agentId.isNotBlank()
        }
}

/**
 * Stores Simli credentials and call preferences strictly on-device in private SharedPreferences.
 * Never transmitted anywhere except directly to https://api.simli.ai when initiating a call.
 */
class SimliConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): SimliSettings {
        return SimliSettings(
            apiKey = prefs.getString(KEY_API_KEY, "").orEmpty().trim(),
            faceId = prefs.getString(KEY_FACE_ID, "").orEmpty().trim(),
            agentId = prefs.getString(KEY_AGENT_ID, "").orEmpty().trim(),
            mode = SimliCallMode.fromId(prefs.getString(KEY_MODE, SimliCallMode.COMPOSE.id)),
            handsFreeAutoListen = prefs.getBoolean(KEY_HANDS_FREE, true)
        )
    }

    fun save(settings: SimliSettings) {
        prefs.edit()
            .putString(KEY_API_KEY, settings.apiKey.trim())
            .putString(KEY_FACE_ID, settings.faceId.trim())
            .putString(KEY_AGENT_ID, settings.agentId.trim())
            .putString(KEY_MODE, settings.mode.id)
            .putBoolean(KEY_HANDS_FREE, settings.handsFreeAutoListen)
            .apply()
    }

    fun clearApiKey() {
        prefs.edit().remove(KEY_API_KEY).apply()
    }

    private companion object {
        const val PREFS_NAME = "sara_simli_config"
        const val KEY_API_KEY = "simli_api_key"
        const val KEY_FACE_ID = "simli_face_id"
        const val KEY_AGENT_ID = "simli_agent_id"
        const val KEY_MODE = "simli_call_mode"
        const val KEY_HANDS_FREE = "simli_hands_free"
    }
}
