package com.example.tools

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "AiAssistantRepo"

enum class AiProviderMode(val label: String) {
    FIREBASE_GEMINI("Built-in Gemini (Firebase AI Logic)"),
    CUSTOM_OPENAI("Custom API Key (OpenAI-Compatible)"),
    DISABLED("Offline / AI Disabled")
}

data class AiCompatibilityReport(
    val detectedStack: String,
    val requiresPhpBackend: Boolean,
    val recommendedMode: String,
    val apiEndpoints: List<String>,
    val unsupportedFeatures: List<String>,
    val readinessSummary: String
)

class AiAssistantRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    private val flashModel by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "detectedStack" to Schema.string(description = "Detected languages and frameworks"),
            "requiresPhpBackend" to Schema.boolean(description = "True if PHP backend execution is required"),
            "recommendedMode" to Schema.enumeration(
                values = listOf("WEBVIEW", "HYBRID", "NATIVE_COMPOSE", "CUSTOM"),
                description = "Recommended Android packaging mode"
            ),
            "apiEndpoints" to Schema.array(Schema.string(), description = "Detected API or form endpoints"),
            "unsupportedFeatures" to Schema.array(Schema.string(), description = "Browser features needing Android adaptation"),
            "readinessSummary" to Schema.string(description = "Concise engineering summary")
        )
    )

    private val structuredAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = analysisSchema
            }
        )
    }

    fun streamPrompt(
        prompt: String,
        projectContext: String,
        providerMode: AiProviderMode,
        customEndpoint: String,
        customModel: String,
        customApiKey: String?
    ): Flow<String> = flow {
        when (providerMode) {
            AiProviderMode.DISABLED -> {
                throw IllegalStateException("AI Assistant is disabled in Settings. Enable Built-in Gemini or configure a custom API key.")
            }
            AiProviderMode.CUSTOM_OPENAI -> {
                val key = customApiKey?.trim()
                if (key.isNullOrBlank()) {
                    throw IllegalStateException("Custom AI API key is missing. Add it in Settings > Encrypted Vault.")
                }
                val result = callCustomOpenAi(prompt, projectContext, customEndpoint, customModel, key)
                emit(result)
            }
            AiProviderMode.FIREBASE_GEMINI -> {
                val fullPrompt = buildString {
                    append("You are an expert mobile web & Android IDE engineer inside NEXA CODE STUDIO.\n")
                    if (projectContext.isNotBlank()) {
                        append("Active project context:\n").append(projectContext.take(6000)).append("\n\n")
                    }
                    append("Task:\n").append(prompt)
                }
                val accumulated = StringBuilder()
                try {
                    withTimeout(60_000L) {
                        flashModel.generateContentStream(fullPrompt).collect { chunk ->
                            val delta = chunk.text.orEmpty()
                            if (delta.isNotEmpty()) {
                                accumulated.append(delta)
                                emit(accumulated.toString())
                            }
                        }
                    }
                    if (accumulated.isBlank()) {
                        throw IllegalStateException("Model returned an empty response.")
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.e(TAG, "Firebase AI timed out", e)
                    throw IllegalStateException("AI request timed out after 60 seconds. Please try again.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Firebase AI failed", e)
                    throw e
                }
            }
        }
    }

    suspend fun analyzeProjectWithAi(
        projectSummary: String,
        providerMode: AiProviderMode
    ): Result<AiCompatibilityReport> {
        if (providerMode != AiProviderMode.FIREBASE_GEMINI) {
            return Result.failure(IllegalStateException("AI structured analysis requires Built-in Gemini mode"))
        }
        return try {
            val response = withTimeout(60_000L) {
                structuredAnalysisModel.generateContent(
                    "Analyze this web project for packaging into an Android APK/AAB:\n$projectSummary"
                )
            }
            val jsonText = response.text ?: throw IllegalStateException("Empty AI analysis response")
            val json = JSONObject(jsonText)
            val endpointsArr = json.optJSONArray("apiEndpoints") ?: JSONArray()
            val unsupportedArr = json.optJSONArray("unsupportedFeatures") ?: JSONArray()
            Result.success(
                AiCompatibilityReport(
                    detectedStack = json.optString("detectedStack", "HTML/CSS/JS"),
                    requiresPhpBackend = json.optBoolean("requiresPhpBackend", false),
                    recommendedMode = json.optString("recommendedMode", "WEBVIEW"),
                    apiEndpoints = (0 until endpointsArr.length()).map { endpointsArr.getString(it) },
                    unsupportedFeatures = (0 until unsupportedArr.length()).map { unsupportedArr.getString(it) },
                    readinessSummary = json.optString("readinessSummary", "Ready for packaging.")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI project analysis failed", e)
            Result.failure(e)
        }
    }

    private suspend fun callCustomOpenAi(
        prompt: String,
        context: String,
        endpoint: String,
        model: String,
        apiKey: String
    ): String = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("model", model.ifBlank { "gpt-4o-mini" })
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "You are a senior full-stack PHP/Web/Android engineer. Context:\n${context.take(4000)}")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    })
                }
            )
        }.toString()
        val req = Request.Builder()
            .url(endpoint.ifBlank { "https://api.openai.com/v1/chat/completions" })
            .header("Authorization", "Bearer $apiKey")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Custom AI provider HTTP ${resp.code}")
            }
            val json = JSONObject(raw)
            json.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
        }
    }
}
