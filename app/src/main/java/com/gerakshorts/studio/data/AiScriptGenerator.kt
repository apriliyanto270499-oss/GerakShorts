package com.gerakshorts.studio.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object AiScriptGenerator {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class AiDraft(
        val title: String = "Video Shorts Baru",
        val scenes: List<AiSceneDraft> = emptyList()
    )

    @Serializable
    private data class AiSceneDraft(
        val badgeText: String = "",
        val headline: String = "",
        val narration: String = "",
        val mode: String = "MOTION_GRAPHIC",
        val motionTemplate: String = "GRADIENT_PARTICLES",
        val cameraMotion: String = "ZOOM_IN",
        val colorFilter: String = "CINEMATIC",
        val transition: String = "FADE",
        val palette: String = "CYAN_VIOLET",
        val visualPrompt: String = "",
        val durationSec: Double = 4.0
    )

    suspend fun generateProject(
        settings: AppSettings,
        topic: String,
        contentStyle: String,
        sceneCount: Int
    ): Result<VideoProject> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTopic = topic.trim()
            require(cleanTopic.isNotEmpty()) { "Topik tidak boleh kosong." }

            val prompt = buildPrompt(cleanTopic, contentStyle, sceneCount.coerceIn(3, 8))
            val activeProvider = settings.effectiveProvider()
            val rawText = when (activeProvider) {
                AiProvider.GEMINI -> {
                    require(settings.geminiApiKey.isNotBlank()) {
                        "API Key Gemini belum diisi. Buka Pengaturan terlebih dahulu."
                    }
                    callGemini(settings.geminiApiKey.trim(), settings.geminiModel.trim(), prompt)
                }

                AiProvider.GROQ -> {
                    require(settings.groqApiKey.isNotBlank()) {
                        "API Key Groq belum diisi. Buka Pengaturan terlebih dahulu."
                    }
                    callGroq(settings.groqApiKey.trim(), settings.groqModel.trim(), prompt)
                }
            }

            val draft = parseDraftJson(rawText)
            require(draft.scenes.isNotEmpty()) { "AI tidak mengembalikan adegan yang valid." }

            val scenes = draft.scenes.map { s ->
                val mode = runCatching { SceneMode.valueOf(s.mode.uppercase()) }
                    .getOrDefault(SceneMode.MOTION_GRAPHIC)
                val template = runCatching { MotionTemplate.valueOf(s.motionTemplate.uppercase()) }
                    .getOrDefault(MotionTemplate.GRADIENT_PARTICLES)
                val cam = runCatching { CameraMotion.valueOf(s.cameraMotion.uppercase()) }
                    .getOrDefault(CameraMotion.ZOOM_IN)
                val filter = runCatching { ColorFilter.valueOf(s.colorFilter.uppercase()) }
                    .getOrDefault(ColorFilter.CINEMATIC)
                val trans = runCatching { TransitionType.valueOf(s.transition.uppercase()) }
                    .getOrDefault(TransitionType.FADE)
                val palette = runCatching { AccentPalette.valueOf(s.palette.uppercase()) }
                    .getOrDefault(AccentPalette.CYAN_VIOLET)
                val durMs = (s.durationSec * 1000.0).toLong().coerceIn(2500L, 9000L)

                SceneItem(
                    mode = mode,
                    badgeText = s.badgeText.take(18),
                    headline = s.headline.ifBlank { "Adegan" }.take(44),
                    narration = s.narration.ifBlank { s.headline }.take(160),
                    motionTemplate = template,
                    cameraMotion = cam,
                    colorFilter = filter,
                    transition = trans,
                    palette = palette,
                    visualPrompt = s.visualPrompt,
                    durationMs = durMs
                )
            }

            VideoProject(
                title = draft.title.ifBlank { cleanTopic }.take(60),
                speechRate = settings.defaultSpeechRate,
                scenes = scenes
            )
        }
    }

    private fun buildPrompt(topic: String, style: String, count: Int): String = """
        Kamu adalah penulis skrip viral untuk YouTube Shorts dan TikTok berbahasa Indonesia.
        Buat skrip video vertikal 9:16 untuk topik: "$topic".
        Gaya konten: "$style".
        Jumlah adegan tepat: $count adegan.

        Kembalikan HANYA JSON valid (tanpa markdown codeblock, tanpa penjelasan tambahan) dengan skema berikut:
        {
          "title": "Judul singkat menarik",
          "scenes": [
            {
              "badgeText": "HOOK / FAKTA 1 / dll (maks 2 kata)",
              "headline": "Teks utama besar di layar (maks 5 kata)",
              "narration": "Kalimat voiceover/subtitle natural Bahasa Indonesia (10-18 kata)",
              "mode": "MOTION_GRAPHIC atau IMAGE_STORY",
              "motionTemplate": "GRADIENT_PARTICLES | NEON_GRID | KINETIC_TYPO | STARFIELD | WAVE_ENERGY | QUIZ_COUNTDOWN",
              "cameraMotion": "ZOOM_IN | ZOOM_OUT | PAN_LEFT | PAN_RIGHT | PULSE | SHAKE",
              "colorFilter": "NONE | CINEMATIC | WARM | COOL | NEON | NOIR",
              "transition": "FADE | SLIDE_LEFT | ZOOM_FADE | CUT",
              "palette": "CYAN_VIOLET | SUNSET | EMERALD | GOLD | CRIMSON | ELECTRIC",
              "visualPrompt": "English illustration prompt for vertical 9:16 AI image",
              "durationSec": 4.2
            }
          ]
        }

        Variasikan mode, motionTemplate, dan palette antar adegan agar dinamis. Adegan pertama harus menjadi hook kuat.
    """.trimIndent()

    /**
     * Verifies the API key by fetching available text-generation models from the provider.
     * Returns a sorted list of usable model IDs on success.
     */
    suspend fun fetchAvailableModels(
        provider: AiProvider,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotEmpty()) { "API Key belum diisi." }

            when (provider) {
                AiProvider.GEMINI -> {
                    val response = getJson(
                        "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100",
                        mapOf("x-goog-api-key" to cleanKey)
                    )
                    val root = json.parseToJsonElement(response).jsonObject
                    val models = root["models"] as? JsonArray
                        ?: error("Daftar model Gemini tidak ditemukan.")
                    val ids = models.mapNotNull { elem ->
                        val obj = elem as? JsonObject ?: return@mapNotNull null
                        val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                            .orEmpty()
                        if ("generateContent" !in methods) return@mapNotNull null
                        val id = obj["name"]?.jsonPrimitive?.contentOrNull
                            ?.removePrefix("models/")
                            ?.trim()
                            ?: return@mapNotNull null
                        val lower = id.lowercase()
                        if (!lower.startsWith("gemini-")) return@mapNotNull null
                        if (lower.contains("embedding") || lower.contains("imagen") ||
                            lower.contains("tts") || lower.contains("audio") || lower.contains("live")
                        ) return@mapNotNull null
                        id
                    }.distinct()
                    if (ids.isEmpty()) error("API Key valid, tetapi tidak ada model generateContent tersedia.")
                    ids.sortedByDescending { id ->
                        when {
                            id == AiProvider.GEMINI.defaultModel -> 100
                            id.contains("flash-lite") -> 80
                            id.contains("flash") -> 70
                            else -> 50
                        }
                    }
                }

                AiProvider.GROQ -> fetchGroqModelsSync(cleanKey)
            }
        }
    }

    private fun fetchGroqModelsSync(cleanKey: String): List<String> {
        val response = getJson(
            "https://api.groq.com/openai/v1/models",
            mapOf("Authorization" to "Bearer $cleanKey")
        )
        val root = json.parseToJsonElement(response).jsonObject
        val data = root["data"] as? JsonArray
            ?: error("Daftar model Groq tidak ditemukan.")
        val ids = data.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val active = obj["active"]?.jsonPrimitive?.booleanOrNull ?: true
            if (!active) return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
            val lower = id.lowercase()
            if (lower.contains("whisper") || lower.contains("tts") ||
                lower.contains("guard") || lower.contains("playai") ||
                lower.contains("orpheus") || lower.contains("prompt-guard") ||
                lower.contains("safeguard") || lower.contains("embed")
            ) return@mapNotNull null
            id
        }.distinct()
        if (ids.isEmpty()) error("API Key valid, tetapi tidak ada model teks aktif di Groq.")
        return ids.sortedByDescending { id ->
            val lower = id.lowercase()
            when {
                lower.contains("gpt-oss-120b") -> 100
                lower.contains("llama-3.3-70b") -> 95
                lower.contains("gpt-oss-20b") -> 90
                lower.contains("llama-4") -> 85
                lower.contains("qwen") -> 80
                lower.contains("llama-3") -> 75
                lower.contains("gemma") -> 70
                else -> 50
            }
        }
    }

    private fun callGemini(apiKey: String, model: String, prompt: String): String {
        val initialModel = model
            .trim()
            .removePrefix("models/")
            .ifBlank { AiProvider.GEMINI.defaultModel }
        val tried = mutableSetOf<String>()
        var currentModel = initialModel
        var useJsonMime = true
        var lastError: Throwable? = null

        repeat(3) { attempt ->
            tried.add(currentModel)
            val body = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("text", prompt)
                            })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.7)
                    if (useJsonMime) {
                        put("responseMimeType", "application/json")
                    }
                })
            }
            val encodedModel = URLEncoder.encode(currentModel, "UTF-8")
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"
            try {
                val response = postJson(
                    endpoint,
                    body.toString(),
                    mapOf("x-goog-api-key" to apiKey)
                )
                val root = json.parseToJsonElement(response).jsonObject
                val candidates = root["candidates"] as? JsonArray
                    ?: error("Respons Gemini tidak berisi kandidat: ${response.take(200)}")
                val parts = candidates.firstOrNull()
                    ?.jsonObject?.get("content")
                    ?.jsonObject?.get("parts")
                    ?.jsonArray
                // Skip internal "thought" parts emitted by reasoning/thinking Gemini models
                val text = parts
                    ?.firstOrNull { part ->
                        val obj = part as? JsonObject ?: return@firstOrNull false
                        val isThought = obj["thought"]?.jsonPrimitive?.booleanOrNull == true
                        !isThought && !obj["text"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                    }
                    ?.jsonObject?.get("text")
                    ?.jsonPrimitive?.contentOrNull
                    ?: parts?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
                return text ?: error("Teks respons Gemini kosong.")
            } catch (e: Throwable) {
                lastError = e
                val msg = e.message.orEmpty()
                val jsonMimeRejected = useJsonMime && (
                    msg.contains("responseMimeType", ignoreCase = true) ||
                        msg.contains("response_mime_type", ignoreCase = true) ||
                        (msg.contains("json", ignoreCase = true) &&
                            msg.contains("not supported", ignoreCase = true)) ||
                        (msg.contains("mime type", ignoreCase = true) &&
                            msg.contains("unsupported", ignoreCase = true))
                    )
                if (jsonMimeRejected) {
                    useJsonMime = false
                    return@repeat
                }
                val modelUnavailable = msg.contains("no longer available", ignoreCase = true) ||
                    msg.contains("not found", ignoreCase = true) ||
                    msg.contains("not_found", ignoreCase = true) ||
                    msg.contains("deprecated", ignoreCase = true) ||
                    msg.contains("invalid model", ignoreCase = true) ||
                    msg.contains("not supported for generateContent", ignoreCase = true)
                if (attempt < 2 && modelUnavailable) {
                    val suggested = Regex("use models/([a-zA-Z0-9._-]+)", RegexOption.IGNORE_CASE)
                        .find(msg)?.groupValues?.getOrNull(1)
                    val fallback = listOfNotNull(suggested, AiProvider.GEMINI.defaultModel)
                        .firstOrNull { it !in tried }
                    if (fallback != null) {
                        currentModel = fallback
                        return@repeat
                    }
                }
                throw e
            }
        }
        throw (lastError ?: IllegalStateException("Gagal menghubungi Gemini."))
    }

    private fun callGroq(apiKey: String, model: String, prompt: String): String {
        val endpoint = "https://api.groq.com/openai/v1/chat/completions"
        val tried = mutableSetOf<String>()
        var currentModel = model.trim().ifBlank { AiProvider.GROQ.defaultModel }
        var useJsonObjectFormat = true
        var lastError: Throwable? = null

        repeat(3) { attempt ->
            tried.add(currentModel)
            val body = buildJsonObject {
                put("model", currentModel)
                put("temperature", 0.7)
                if (useJsonObjectFormat) {
                    put("response_format", buildJsonObject { put("type", "json_object") })
                }
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", "Balas hanya JSON valid tanpa teks tambahan.")
                    })
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", prompt)
                    })
                })
            }

            try {
                val response = postJson(
                    endpoint,
                    body.toString(),
                    mapOf("Authorization" to "Bearer $apiKey")
                )
                val root = json.parseToJsonElement(response).jsonObject
                val content = root["choices"]
                    ?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("message")
                    ?.jsonObject?.get("content")
                    ?.jsonPrimitive?.contentOrNull
                return content ?: error("Respons Groq kosong.")
            } catch (e: Throwable) {
                lastError = e
                val msg = e.message.orEmpty()
                val jsonFormatRejected = useJsonObjectFormat && (
                    msg.contains("response_format", ignoreCase = true) ||
                        msg.contains("json_object", ignoreCase = true) ||
                        msg.contains("json mode", ignoreCase = true) ||
                        msg.contains("failed to generate json", ignoreCase = true)
                    )
                if (jsonFormatRejected && attempt < 2) {
                    useJsonObjectFormat = false
                    return@repeat
                }

                val modelUnavailable = msg.contains("decommissioned", ignoreCase = true) ||
                    msg.contains("does not exist", ignoreCase = true) ||
                    msg.contains("not found", ignoreCase = true) ||
                    msg.contains("model_not_found", ignoreCase = true) ||
                    msg.contains("no longer supported", ignoreCase = true) ||
                    msg.contains("access", ignoreCase = true) && msg.contains("model", ignoreCase = true)
                if (modelUnavailable && attempt < 2) {
                    val liveFallback = runCatching { fetchGroqModelsSync(apiKey) }
                        .getOrNull()
                        ?.firstOrNull { it !in tried }
                    if (liveFallback != null) {
                        currentModel = liveFallback
                        useJsonObjectFormat = true
                        return@repeat
                    }
                }
                throw e
            }
        }
        throw (lastError ?: IllegalStateException("Gagal menghubungi Groq."))
    }

    /**
     * Transcribes an audio file into Indonesian text using Groq Whisper (free tier).
     * Falls back to whisper-large-v3 if the turbo model is unavailable.
     */
    suspend fun transcribeAudio(
        apiKey: String,
        filePath: String,
        language: String = "id"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotEmpty()) { "API Key Groq belum diisi. Buka Pengaturan terlebih dahulu." }
            val file = File(filePath)
            require(file.isFile && file.length() > 0L) { "File audio untuk transkrip tidak ditemukan." }
            require(file.length() <= 24L * 1024 * 1024) { "Audio terlalu besar untuk transkrip (maks 24 MB)." }

            val models = listOf("whisper-large-v3-turbo", "whisper-large-v3")
            var lastError: Throwable? = null
            for (model in models) {
                try {
                    val response = postMultipart(
                        urlStr = "https://api.groq.com/openai/v1/audio/transcriptions",
                        headers = mapOf("Authorization" to "Bearer $cleanKey"),
                        fields = mapOf("model" to model, "language" to language, "response_format" to "json"),
                        fileField = "file",
                        fileName = file.name.ifBlank { "audio.mp3" },
                        fileBytes = file.readBytes()
                    )
                    val text = json.parseToJsonElement(response).jsonObject["text"]?.jsonPrimitive?.contentOrNull
                    require(!text.isNullOrBlank()) { "Transkrip kosong dari Groq Whisper." }
                    return@runCatching text.trim()
                } catch (e: Throwable) {
                    lastError = e
                    val msg = e.message.orEmpty()
                    val unavailable = msg.contains("model", ignoreCase = true) &&
                        (msg.contains("not found", ignoreCase = true) ||
                            msg.contains("decommissioned", ignoreCase = true) ||
                            msg.contains("does not exist", ignoreCase = true))
                    if (!unavailable) throw e
                }
            }
            throw (lastError ?: IllegalStateException("Gagal mentranskripsi audio."))
        }
    }

    private fun postMultipart(
        urlStr: String,
        headers: Map<String, String>,
        fields: Map<String, String>,
        fileField: String,
        fileName: String,
        fileBytes: ByteArray
    ): String {
        val boundary = "----GerakShortsBoundary${System.currentTimeMillis()}"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { out: OutputStream ->
                fields.forEach { (key, value) ->
                    out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$key\"\r\n\r\n$value\r\n".toByteArray(Charsets.UTF_8))
                }
                out.write(
                    ("--$boundary\r\nContent-Disposition: form-data; name=\"$fileField\"; filename=\"$fileName\"\r\n" +
                        "Content-Type: application/octet-stream\r\n\r\n").toByteArray(Charsets.UTF_8)
                )
                out.write(fileBytes)
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()
            if (code !in 200..299) error(parseErrorMessage(code, text))
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun getJson(urlStr: String, headers: Map<String, String>): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 25_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()
            if (code !in 200..299) {
                error(parseErrorMessage(code, text))
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(urlStr: String, body: String, headers: Map<String, String>): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it)).readText() }.orEmpty()
            if (code !in 200..299) {
                error(parseErrorMessage(code, text))
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun parseErrorMessage(code: Int, text: String): String {
        val msg = runCatching {
            val obj = json.parseToJsonElement(text) as? JsonObject
            val err = obj?.get("error")
            when (err) {
                is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> err.contentOrNull
                else -> null
            }
        }.getOrNull()
        return msg ?: "HTTP $code: ${text.take(200)}"
    }

    private fun parseDraftJson(raw: String): AiDraft {
        val stripped = raw
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = stripped.indexOf('{')
        val end = stripped.lastIndexOf('}')
        val slice = if (start >= 0 && end > start) stripped.substring(start, end + 1) else stripped
        return json.decodeFromString(slice)
    }
}
