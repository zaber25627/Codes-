package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.nexaDataStore by preferencesDataStore(name = "nexa_studio_settings")

data class IdeSettings(
    val darkTheme: Boolean = true,
    val editorFontSize: Int = 13,
    val tabSize: Int = 2,
    val autoSave: Boolean = true,
    val autoRefreshPreview: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val phpMode: String = "HYBRID", // LOCAL_FIRST, REMOTE_ONLY, HYBRID
    val phpRemoteEndpoint: String = "",
    val aiProviderMode: String = "FIREBASE_GEMINI", // FIREBASE_GEMINI, CUSTOM_OPENAI, CUSTOM_GEMINI, DISABLED
    val customAiEndpoint: String = "https://api.openai.com/v1/chat/completions",
    val customAiModel: String = "gpt-4o-mini",
    val cloudBuildWorkerUrl: String = "",
    val activeProjectId: String = ""
)

class SettingsPreferencesStore(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val FONT_SIZE = intPreferencesKey("editor_font_size")
        val TAB_SIZE = intPreferencesKey("tab_size")
        val AUTO_SAVE = booleanPreferencesKey("auto_save")
        val AUTO_REFRESH_PREVIEW = booleanPreferencesKey("auto_refresh_preview")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden_files")
        val PHP_MODE = stringPreferencesKey("php_mode")
        val PHP_REMOTE_URL = stringPreferencesKey("php_remote_url")
        val AI_PROVIDER_MODE = stringPreferencesKey("ai_provider_mode")
        val CUSTOM_AI_ENDPOINT = stringPreferencesKey("custom_ai_endpoint")
        val CUSTOM_AI_MODEL = stringPreferencesKey("custom_ai_model")
        val CLOUD_BUILD_URL = stringPreferencesKey("cloud_build_url")
        val ACTIVE_PROJECT_ID = stringPreferencesKey("active_project_id")
    }

    val settingsFlow: Flow<IdeSettings> = context.nexaDataStore.data.map { prefs ->
        IdeSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            editorFontSize = prefs[Keys.FONT_SIZE] ?: 13,
            tabSize = prefs[Keys.TAB_SIZE] ?: 2,
            autoSave = prefs[Keys.AUTO_SAVE] ?: true,
            autoRefreshPreview = prefs[Keys.AUTO_REFRESH_PREVIEW] ?: true,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
            phpMode = prefs[Keys.PHP_MODE] ?: "HYBRID",
            phpRemoteEndpoint = prefs[Keys.PHP_REMOTE_URL] ?: "",
            aiProviderMode = prefs[Keys.AI_PROVIDER_MODE] ?: "FIREBASE_GEMINI",
            customAiEndpoint = prefs[Keys.CUSTOM_AI_ENDPOINT] ?: "https://api.openai.com/v1/chat/completions",
            customAiModel = prefs[Keys.CUSTOM_AI_MODEL] ?: "gpt-4o-mini",
            cloudBuildWorkerUrl = prefs[Keys.CLOUD_BUILD_URL] ?: "",
            activeProjectId = prefs[Keys.ACTIVE_PROJECT_ID] ?: ""
        )
    }

    suspend fun update(transform: (IdeSettings) -> IdeSettings) {
        context.nexaDataStore.edit { prefs ->
            val current = IdeSettings(
                darkTheme = prefs[Keys.DARK_THEME] ?: true,
                editorFontSize = prefs[Keys.FONT_SIZE] ?: 13,
                tabSize = prefs[Keys.TAB_SIZE] ?: 2,
                autoSave = prefs[Keys.AUTO_SAVE] ?: true,
                autoRefreshPreview = prefs[Keys.AUTO_REFRESH_PREVIEW] ?: true,
                showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
                phpMode = prefs[Keys.PHP_MODE] ?: "HYBRID",
                phpRemoteEndpoint = prefs[Keys.PHP_REMOTE_URL] ?: "",
                aiProviderMode = prefs[Keys.AI_PROVIDER_MODE] ?: "FIREBASE_GEMINI",
                customAiEndpoint = prefs[Keys.CUSTOM_AI_ENDPOINT] ?: "https://api.openai.com/v1/chat/completions",
                customAiModel = prefs[Keys.CUSTOM_AI_MODEL] ?: "gpt-4o-mini",
                cloudBuildWorkerUrl = prefs[Keys.CLOUD_BUILD_URL] ?: "",
                activeProjectId = prefs[Keys.ACTIVE_PROJECT_ID] ?: ""
            )
            val next = transform(current)
            prefs[Keys.DARK_THEME] = next.darkTheme
            prefs[Keys.FONT_SIZE] = next.editorFontSize.coerceIn(10, 24)
            prefs[Keys.TAB_SIZE] = next.tabSize.coerceIn(2, 8)
            prefs[Keys.AUTO_SAVE] = next.autoSave
            prefs[Keys.AUTO_REFRESH_PREVIEW] = next.autoRefreshPreview
            prefs[Keys.SHOW_HIDDEN] = next.showHiddenFiles
            prefs[Keys.PHP_MODE] = next.phpMode
            prefs[Keys.PHP_REMOTE_URL] = next.phpRemoteEndpoint
            prefs[Keys.AI_PROVIDER_MODE] = next.aiProviderMode
            prefs[Keys.CUSTOM_AI_ENDPOINT] = next.customAiEndpoint
            prefs[Keys.CUSTOM_AI_MODEL] = next.customAiModel
            prefs[Keys.CLOUD_BUILD_URL] = next.cloudBuildWorkerUrl
            prefs[Keys.ACTIVE_PROJECT_ID] = next.activeProjectId
        }
    }
}
