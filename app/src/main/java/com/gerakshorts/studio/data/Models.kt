package com.gerakshorts.studio.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class SceneMode(val label: String, val subtitle: String) {
    MOTION_GRAPHIC("Motion Graphics", "Animasi visual, teks kinetik, partikel & timer"),
    IMAGE_STORY("Cerita Bergambar", "Gambar adegan + gerak kamera & filter sinematik")
}

@Serializable
enum class MotionTemplate(val label: String) {
    GRADIENT_PARTICLES("Partikel Bokeh"),
    NEON_GRID("Neon Grid Synth"),
    KINETIC_TYPO("Tipografi Kinetik"),
    STARFIELD("Bintang Warp"),
    WAVE_ENERGY("Gelombang Energi"),
    QUIZ_COUNTDOWN("Timer / Kuis")
}

@Serializable
enum class CameraMotion(val label: String) {
    ZOOM_IN("Zoom Masuk"),
    ZOOM_OUT("Zoom Keluar"),
    PAN_LEFT("Geser Kiri"),
    PAN_RIGHT("Geser Kanan"),
    PULSE("Denyut"),
    SHAKE("Goyang Halus")
}

@Serializable
enum class ColorFilter(val label: String) {
    NONE("Normal"),
    CINEMATIC("Sinematik"),
    WARM("Hangat"),
    COOL("Dingin"),
    NEON("Neon Ungu"),
    NOIR("Noir Kontras")
}

@Serializable
enum class TransitionType(val label: String) {
    FADE("Fade"),
    SLIDE_LEFT("Geser"),
    ZOOM_FADE("Zoom Fade"),
    CUT("Potong")
}

@Serializable
enum class SubtitleStyle(val label: String) {
    KARAOKE_YELLOW("Karaoke Viral"),
    PILL_BOX("Kotak Pil"),
    NEON_GLOW("Neon Glow"),
    MINIMAL("Minimal")
}

@Serializable
enum class SubtitlePosition(val label: String, val yFraction: Float) {
    UPPER("Atas", 0.30f),
    CENTER("Tengah", 0.56f),
    LOWER("Bawah Aman", 0.72f)
}

@Serializable
enum class AccentPalette(
    val label: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val bgTopHex: Long,
    val bgBottomHex: Long
) {
    CYAN_VIOLET("Cyan Neon", 0xFF22D3EE, 0xFFA855F7, 0xFF061326, 0xFF1A0F2E),
    SUNSET("Senja Api", 0xFFFB923C, 0xFFF43F5E, 0xFF240D19, 0xFF0F1021),
    EMERALD("Zamrud", 0xFF34D399, 0xFF38BDF8, 0xFF051C1B, 0xFF0A1424),
    GOLD("Emas Viral", 0xFFFACC15, 0xFFF97316, 0xFF1C1406, 0xFF0A0D18),
    CRIMSON("Merah Epik", 0xFFFB7185, 0xFFC084FC, 0xFF210812, 0xFF0D0A1C),
    ELECTRIC("Biru Elektrik", 0xFF60A5FA, 0xFF2DD4BF, 0xFF07112B, 0xFF061F24)
}

@Serializable
enum class AiProvider(val label: String, val defaultModel: String) {
    GEMINI("Gemini (Gratis Tier)", "gemini-3.5-flash-lite"),
    GROQ("Groq (Cepat & Gratis Tier)", "llama-3.3-70b-versatile")
}

@Serializable
data class SceneItem(
    val id: String = UUID.randomUUID().toString(),
    val mode: SceneMode = SceneMode.MOTION_GRAPHIC,
    val headline: String = "Judul Adegan",
    val narration: String = "Tulis narasi atau subtitle singkat di sini.",
    val badgeText: String = "",
    val imagePath: String? = null,
    val audioPath: String? = null,
    val audioDurationMs: Long = 0L,
    val visualPrompt: String = "",
    val motionTemplate: MotionTemplate = MotionTemplate.GRADIENT_PARTICLES,
    val cameraMotion: CameraMotion = CameraMotion.ZOOM_IN,
    val colorFilter: ColorFilter = ColorFilter.CINEMATIC,
    val transition: TransitionType = TransitionType.FADE,
    val palette: AccentPalette = AccentPalette.CYAN_VIOLET,
    val durationMs: Long = 4000L
)

@Serializable
data class VideoProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Proyek Shorts Baru",
    val subtitleStyle: SubtitleStyle = SubtitleStyle.KARAOKE_YELLOW,
    val subtitlePosition: SubtitlePosition = SubtitlePosition.LOWER,
    val subtitleScale: Float = 1.0f,
    val showWatermark: Boolean = false,
    val watermarkText: String = "@gerakshorts",
    val includeVoiceover: Boolean = true,
    val speechRate: Float = 1.05f,
    val bgmPath: String? = null,
    val bgmVolume: Float = 0.22f,
    val scenes: List<SceneItem> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val totalDurationMs: Long
        get() = scenes.sumOf { it.durationMs.coerceAtLeast(1000L) }

    fun sceneBounds(): List<Triple<SceneItem, Long, Long>> {
        var cursor = 0L
        return scenes.map { scene ->
            val dur = scene.durationMs.coerceAtLeast(1000L)
            val entry = Triple(scene, cursor, cursor + dur)
            cursor += dur
            entry
        }
    }
}

data class AppSettings(
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val geminiApiKey: String = "",
    val geminiModel: String = AiProvider.GEMINI.defaultModel,
    val groqApiKey: String = "",
    val groqModel: String = AiProvider.GROQ.defaultModel,
    val defaultSpeechRate: Float = 1.05f,
    val defaultHighRes: Boolean = false
) {
    /** Picks the configured provider if it has a key; otherwise falls back to whichever provider has a key. */
    fun effectiveProvider(): AiProvider = when (aiProvider) {
        AiProvider.GEMINI -> if (geminiApiKey.isBlank() && groqApiKey.isNotBlank()) AiProvider.GROQ else AiProvider.GEMINI
        AiProvider.GROQ -> if (groqApiKey.isBlank() && geminiApiKey.isNotBlank()) AiProvider.GEMINI else AiProvider.GROQ
    }

    fun hasKeyFor(provider: AiProvider = effectiveProvider()): Boolean = when (provider) {
        AiProvider.GEMINI -> geminiApiKey.isNotBlank()
        AiProvider.GROQ -> groqApiKey.isNotBlank()
    }
}

enum class ExportResolution(val label: String, val width: Int, val height: Int, val bitrate: Int) {
    HD_720("720×1280 (HD • Cepat)", 720, 1280, 4_500_000),
    FHD_1080("1080×1920 (Full HD • Tajam)", 1080, 1920, 8_000_000)
}
