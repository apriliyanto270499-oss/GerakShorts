package com.gerakshorts.studio.data

import android.content.Context
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ProjectRepository(context: Context) {

    private val projectsDir = File(context.filesDir, "projects").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("gerakshorts_prefs", Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun listProjects(): List<VideoProject> {
        val files = projectsDir.listFiles { f -> f.isFile && f.extension == "json" } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching {
                json.decodeFromString<VideoProject>(file.readText())
            }.getOrNull()
        }.sortedByDescending { it.updatedAt }
    }

    fun saveProject(project: VideoProject): VideoProject {
        val updated = project.copy(updatedAt = System.currentTimeMillis())
        val file = File(projectsDir, "${updated.id}.json")
        file.writeText(json.encodeToString(updated))
        return updated
    }

    fun deleteProject(projectId: String) {
        File(projectsDir, "$projectId.json").delete()
    }

    fun loadSettings(): AppSettings {
        val providerName = prefs.getString("ai_provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
        val provider = runCatching { AiProvider.valueOf(providerName) }.getOrDefault(AiProvider.GEMINI)
        return AppSettings(
            aiProvider = provider,
            geminiApiKey = prefs.getString("gemini_key", "") ?: "",
            geminiModel = prefs.getString("gemini_model", AiProvider.GEMINI.defaultModel)
                ?: AiProvider.GEMINI.defaultModel,
            groqApiKey = prefs.getString("groq_key", "") ?: "",
            groqModel = prefs.getString("groq_model", AiProvider.GROQ.defaultModel)
                ?: AiProvider.GROQ.defaultModel,
            defaultSpeechRate = prefs.getFloat("default_speech_rate", 1.05f),
            defaultHighRes = prefs.getBoolean("default_high_res", false)
        )
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString("ai_provider", settings.aiProvider.name)
            .putString("gemini_key", settings.geminiApiKey.trim())
            .putString("gemini_model", settings.geminiModel.trim().ifEmpty { AiProvider.GEMINI.defaultModel })
            .putString("groq_key", settings.groqApiKey.trim())
            .putString("groq_model", settings.groqModel.trim().ifEmpty { AiProvider.GROQ.defaultModel })
            .putFloat("default_speech_rate", settings.defaultSpeechRate.coerceIn(0.75f, 1.5f))
            .putBoolean("default_high_res", settings.defaultHighRes)
            .apply()
    }
}
