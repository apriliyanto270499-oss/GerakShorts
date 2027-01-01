package com.gerakshorts.studio.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ProjectRepository(context: Context) {

    private val appContext = context.applicationContext
    private val projectsDir = File(appContext.filesDir, "projects").apply { mkdirs() }
    private val prefs = appContext.getSharedPreferences("gerakshorts_prefs", Context.MODE_PRIVATE)
    private val securePrefs: SharedPreferences? = createSecurePrefs(appContext, prefs)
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

    fun listPresets(): List<UserPreset> {
        val file = File(projectsDir, "presets.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<UserPreset>>(file.readText())
        }.getOrDefault(emptyList()).sortedByDescending { it.createdAt }
    }

    fun savePreset(preset: UserPreset): List<UserPreset> {
        val updated = (listPresets().filterNot { it.id == preset.id } + preset).take(30)
        synchronized(writeLock) {
            val tmp = File(projectsDir, "presets.json.tmp")
            tmp.writeText(json.encodeToString(updated))
            val target = File(projectsDir, "presets.json")
            if (!tmp.renameTo(target)) {
                target.writeText(json.encodeToString(updated))
                tmp.delete()
            }
        }
        return updated
    }

    fun deletePreset(presetId: String): List<UserPreset> {
        val updated = listPresets().filterNot { it.id == presetId }
        synchronized(writeLock) {
            File(projectsDir, "presets.json").writeText(json.encodeToString(updated))
        }
        return updated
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
        val geminiKey = readSecret("gemini_key")
        val groqKey = readSecret("groq_key")
        val effectiveProvider = when (provider) {
            AiProvider.GEMINI -> if (geminiKey.isBlank() && groqKey.isNotBlank()) AiProvider.GROQ else AiProvider.GEMINI
            AiProvider.GROQ -> if (groqKey.isBlank() && geminiKey.isNotBlank()) AiProvider.GEMINI else AiProvider.GROQ
        }
        val qualityName = prefs.getString("preview_quality", PreviewQuality.BALANCED.name) ?: PreviewQuality.BALANCED.name
        val previewQuality = runCatching { PreviewQuality.valueOf(qualityName) }
            .getOrDefault(PreviewQuality.BALANCED)
        val fpsName = prefs.getString("default_export_fps", ExportFps.FPS_30.name) ?: ExportFps.FPS_30.name
        val defaultExportFps = runCatching { ExportFps.valueOf(fpsName) }.getOrDefault(ExportFps.FPS_30)
        return AppSettings(
            aiProvider = effectiveProvider,
            geminiApiKey = geminiKey,
            geminiModel = geminiModel,
            groqApiKey = groqKey,
            groqModel = groqModel,
            defaultSpeechRate = prefs.getFloat("default_speech_rate", 1.05f),
            defaultHighRes = prefs.getBoolean("default_high_res", false),
            previewQuality = previewQuality,
            defaultExportFps = defaultExportFps,
            defaultBitrateScale = prefs.getFloat("default_bitrate_scale", 1.0f).coerceIn(0.5f, 1.5f)
        )
    }

    fun saveSettings(settings: AppSettings) {
        val normalizedGeminiModel = normalizeGeminiModel(settings.geminiModel)
        val normalizedGroqModel = settings.groqModel
            .trim()
            .ifEmpty { AiProvider.GROQ.defaultModel }
        prefs.edit()
            .putString("ai_provider", settings.aiProvider.name)
            .putString("gemini_model", normalizedGeminiModel)
            .putString("groq_model", normalizedGroqModel)
            .putFloat("default_speech_rate", settings.defaultSpeechRate.coerceIn(0.75f, 1.5f))
            .putBoolean("default_high_res", settings.defaultHighRes)
            .putString("preview_quality", settings.previewQuality.name)
            .putString("default_export_fps", settings.defaultExportFps.name)
            .putFloat("default_bitrate_scale", settings.defaultBitrateScale.coerceIn(0.5f, 1.5f))
            .apply()
        writeSecret("gemini_key", settings.geminiApiKey.trim())
        writeSecret("groq_key", settings.groqApiKey.trim())
    }

    /** Moves legacy plaintext API keys into encrypted storage and removes the plaintext copies. */
    private fun readSecret(key: String): String {
        val encrypted = securePrefs?.getString(key, null)
        val legacy = prefs.getString(key, null)
        return when {
            !encrypted.isNullOrBlank() -> {
                if (legacy != null) prefs.edit().remove(key).apply()
                encrypted
            }
            !legacy.isNullOrBlank() -> {
                writeSecret(key, legacy)
                prefs.edit().remove(key).apply()
                legacy
            }
            else -> ""
        }
    }

    private fun writeSecret(key: String, value: String) {
        if (value.isBlank()) {
            securePrefs?.edit()?.remove(key)?.apply()
            prefs.edit().remove(key).apply()
        } else {
            if (securePrefs != null) {
                securePrefs.edit().putString(key, value).apply()
                prefs.edit().remove(key).apply()
            } else {
                // Encrypted storage unavailable (e.g. hardware keystore locked); keep working.
                prefs.edit().putString(key, value).apply()
            }
        }
    }

    companion object {
        fun normalizeGeminiModel(raw: String): String {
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

        private fun createSecurePrefs(context: Context, fallback: SharedPreferences): SharedPreferences? {
            return runCatching {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    "gerakshorts_secure_prefs",
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }.onFailure {
                // Some devices/current sessions cannot access AndroidKeyStore; fall back safely.
                fallback
            }.getOrNull()
        }
    }
}
