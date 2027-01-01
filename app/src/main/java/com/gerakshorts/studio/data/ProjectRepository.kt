package com.gerakshorts.studio.data

import android.content.Context
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ProjectRepository(context: Context) {

    private val appContext = context.applicationContext
    private val projectsDir = File(appContext.filesDir, "projects").apply { mkdirs() }
    private val prefs = appContext.getSharedPreferences("gerakshorts_prefs", Context.MODE_PRIVATE)
    private val writeLock = Any()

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
        val target = File(projectsDir, "${updated.id}.json")
        val tmp = File(projectsDir, "${updated.id}.json.tmp")
        val encoded = json.encodeToString(updated)
        synchronized(writeLock) {
            tmp.writeText(encoded)
            if (!tmp.renameTo(target)) {
                target.writeText(encoded)
                tmp.delete()
            }
        }
        return updated
    }

    fun deleteProject(projectId: String) {
        synchronized(writeLock) {
            File(projectsDir, "$projectId.json").delete()
            File(projectsDir, "$projectId.json.tmp").delete()
        }
    }

    /**
     * Deletes orphan image/audio files not referenced by any saved project or [extraKeepPaths].
     * Skips files modified within [minAgeMs] so in-progress drafts/imports are never removed.
     */
    fun cleanupOrphanMedia(
        extraKeepPaths: Set<String> = emptySet(),
        minAgeMs: Long = 5 * 60 * 1000L
    ) {
        val referenced = mutableSetOf<String>()
        referenced.addAll(extraKeepPaths)
        listProjects().forEach { proj ->
            proj.bgmPath?.takeIf { it.isNotBlank() }?.let { referenced.add(it) }
            proj.scenes.forEach { sc ->
                sc.imagePath?.takeIf { it.isNotBlank() }?.let { referenced.add(it) }
                sc.audioPath?.takeIf { it.isNotBlank() }?.let { referenced.add(it) }
            }
        }

        val cutoff = System.currentTimeMillis() - minAgeMs
        listOf("scene_images", "scene_audio").forEach { dirName ->
            val dir = File(appContext.filesDir, dirName)
            if (!dir.exists() || !dir.isDirectory) return@forEach
            dir.listFiles()?.forEach { file ->
                if (file.isFile &&
                    file.lastModified() < cutoff &&
                    file.absolutePath !in referenced
                ) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    fun loadSettings(): AppSettings {
        val providerName = prefs.getString("ai_provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
        val provider = runCatching { AiProvider.valueOf(providerName) }.getOrDefault(AiProvider.GEMINI)
        val rawGeminiModel = prefs.getString("gemini_model", AiProvider.GEMINI.defaultModel)
            ?.trim()
            ?.removePrefix("models/")
            ?: AiProvider.GEMINI.defaultModel
        val geminiModel = normalizeGeminiModel(rawGeminiModel)
        if (geminiModel != rawGeminiModel) {
            prefs.edit().putString("gemini_model", geminiModel).apply()
        }
        val groqModel = (prefs.getString("groq_model", AiProvider.GROQ.defaultModel) ?: AiProvider.GROQ.defaultModel)
            .trim()
            .ifEmpty { AiProvider.GROQ.defaultModel }
        val geminiKey = prefs.getString("gemini_key", "") ?: ""
        val groqKey = prefs.getString("groq_key", "") ?: ""
        val effectiveProvider = when (provider) {
            AiProvider.GEMINI -> if (geminiKey.isBlank() && groqKey.isNotBlank()) AiProvider.GROQ else AiProvider.GEMINI
            AiProvider.GROQ -> if (groqKey.isBlank() && geminiKey.isNotBlank()) AiProvider.GEMINI else AiProvider.GROQ
        }
        return AppSettings(
            aiProvider = effectiveProvider,
            geminiApiKey = geminiKey,
            geminiModel = geminiModel,
            groqApiKey = groqKey,
            groqModel = groqModel,
            defaultSpeechRate = prefs.getFloat("default_speech_rate", 1.05f),
            defaultHighRes = prefs.getBoolean("default_high_res", false)
        )
    }

    fun saveSettings(settings: AppSettings) {
        val normalizedGeminiModel = normalizeGeminiModel(settings.geminiModel)
        val normalizedGroqModel = settings.groqModel
            .trim()
            .ifEmpty { AiProvider.GROQ.defaultModel }
        prefs.edit()
            .putString("ai_provider", settings.aiProvider.name)
            .putString("gemini_key", settings.geminiApiKey.trim())
            .putString("gemini_model", normalizedGeminiModel)
            .putString("groq_key", settings.groqApiKey.trim())
            .putString("groq_model", normalizedGroqModel)
            .putFloat("default_speech_rate", settings.defaultSpeechRate.coerceIn(0.75f, 1.5f))
            .putBoolean("default_high_res", settings.defaultHighRes)
            .apply()
    }

    companion object {
        private fun normalizeGeminiModel(raw: String): String {
            val clean = raw.trim().removePrefix("models/")
            return if (clean.isBlank() || clean in DEPRECATED_GEMINI_MODELS) {
                AiProvider.GEMINI.defaultModel
            } else clean
        }

        private val DEPRECATED_GEMINI_MODELS = setOf(
            "gemini-1.0-pro",
            "gemini-1.5-flash",
            "gemini-1.5-flash-8b",
            "gemini-1.5-pro",
            "gemini-2.0-flash",
            "gemini-2.5-flash"
        )
    }
}
