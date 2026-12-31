package com.gerakshorts.studio.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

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
            val rawText = when (settings.aiProvider) {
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

    private fun callGemini(apiKey: String, model: String, prompt: String): String {
        val safeModel = model.ifBlank { AiProvider.GEMINI.defaultModel }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent?key=$apiKey"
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
                put("responseMimeType", "application/json")
            })
        }

        val response = postJson(endpoint, body.toString(), emptyMap())
        val root = json.parseToJsonElement(response).jsonObject
        val candidates = root["candidates"] as? JsonArray
            ?: error("Respons Gemini tidak berisi kandidat: ${response.take(200)}")
        val text = candidates.firstOrNull()
            ?.jsonObject?.get("content")
            ?.jsonObject?.get("parts")
            ?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("text")
            ?.jsonPrimitive?.contentOrNull
        return text ?: error("Teks respons Gemini kosong.")
    }

    private fun callGroq(apiKey: String, model: String, prompt: String): String {
        val safeModel = model.ifBlank { AiProvider.GROQ.defaultModel }
        val endpoint = "https://api.groq.com/openai/v1/chat/completions"
        val body = buildJsonObject {
            put("model", safeModel)
            put("temperature", 0.7)
            put("response_format", buildJsonObject { put("type", "json_object") })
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
                val msg = runCatching {
                    val obj = json.parseToJsonElement(text) as? JsonObject
                    val err = obj?.get("error")
                    when (err) {
                        is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull
                        is JsonPrimitive -> err.contentOrNull
                        else -> null
                    }
                }.getOrNull()
                error(msg ?: "HTTP $code: ${text.take(200)}")
            }
            text
        } finally {
            conn.disconnect()
        }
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
