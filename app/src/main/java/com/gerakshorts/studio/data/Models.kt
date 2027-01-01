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
enum class SubtitleFont(val label: String, val family: String) {
    SYSTEM_BOLD("Tegas (Default)", "sans-serif"),
    SANS_MODERN("Modern", "sans-serif-light"),
    SERIF_CLASSIC("Klasik", "serif"),
    MONO_CODE("Mono", "monospace")
}

@Serializable
enum class SubtitlePosition(val label: String, val yFraction: Float) {
    UPPER("Atas", 0.30f),
    CENTER("Tengah", 0.56f),
    LOWER("Bawah Aman", 0.72f)
}

@Serializable
enum class PreviewQuality(val label: String, val renderScale: Float, val bitmapMaxEdge: Int) {
    LOW("Hemat (Cepat)", 0.6f, 480),
    BALANCED("Seimbang", 0.85f, 720),
    HIGH("Tajam", 1f, 1080)
}

@Serializable
enum class ExportFps(val label: String, val value: Int) {
    FPS_24("24 fps (Sinematik)", 24),
    FPS_30("30 fps (Standar)", 30),
    FPS_60("60 fps (Mulus)", 60)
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
    /** Trim window inside the imported audio file; 0 means start/end of file respectively. */
    val audioTrimStartMs: Long = 0L,
    val audioTrimEndMs: Long = 0L,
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
    val subtitleFont: SubtitleFont = SubtitleFont.SYSTEM_BOLD,
    val subtitlePosition: SubtitlePosition = SubtitlePosition.LOWER,
    val subtitleScale: Float = 1.0f,
    val subtitleTypewriter: Boolean = false,
    val showWatermark: Boolean = false,
    val watermarkText: String = "@gerakshorts",
    val includeVoiceover: Boolean = true,
    val speechRate: Float = 1.05f,
    val bgmPath: String? = null,
    val bgmVolume: Float = 0.22f,
    val bgmFadeInMs: Long = 600L,
    val bgmFadeOutMs: Long = 800L,
    val exportFps: ExportFps = ExportFps.FPS_30,
    val exportBitrateScale: Float = 1.0f,
    /** Project time (ms) used as the cover/thumbnail frame when exporting a cover image. */
    val coverTimeMs: Long = 0L,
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
    val defaultHighRes: Boolean = false,
    val previewQuality: PreviewQuality = PreviewQuality.BALANCED,
    val defaultExportFps: ExportFps = ExportFps.FPS_30,
    val defaultBitrateScale: Float = 1.0f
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

/** User-saved look & feel preset that can be applied to any project. */
@Serializable
data class UserPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Preset Baru",
    val createdAt: Long = System.currentTimeMillis(),
    val subtitleStyle: SubtitleStyle = SubtitleStyle.KARAOKE_YELLOW,
    val subtitleFont: SubtitleFont = SubtitleFont.SYSTEM_BOLD,
    val subtitlePosition: SubtitlePosition = SubtitlePosition.LOWER,
    val subtitleScale: Float = 1.0f,
    val subtitleTypewriter: Boolean = false,
    val showWatermark: Boolean = false,
    val watermarkText: String = "@gerakshorts",
    val palette: AccentPalette = AccentPalette.CYAN_VIOLET,
    val transition: TransitionType = TransitionType.FADE,
    val motionTemplate: MotionTemplate = MotionTemplate.GRADIENT_PARTICLES,
    val cameraMotion: CameraMotion = CameraMotion.ZOOM_IN,
    val colorFilter: ColorFilter = ColorFilter.CINEMATIC,
    val bgmFadeInMs: Long = 600L,
    val bgmFadeOutMs: Long = 800L,
    val exportFps: ExportFps = ExportFps.FPS_30,
    val exportBitrateScale: Float = 1.0f
) {
    fun applyTo(project: VideoProject): VideoProject = project.copy(
        subtitleStyle = subtitleStyle,
        subtitleFont = subtitleFont,
        subtitlePosition = subtitlePosition,
        subtitleScale = subtitleScale,
        subtitleTypewriter = subtitleTypewriter,
        showWatermark = showWatermark,
        watermarkText = watermarkText,
        bgmFadeInMs = bgmFadeInMs,
        bgmFadeOutMs = bgmFadeOutMs,
        exportFps = exportFps,
        exportBitrateScale = exportBitrateScale,
        scenes = project.scenes.map { sc ->
            sc.copy(
                palette = palette,
                transition = transition,
                motionTemplate = motionTemplate,
                cameraMotion = cameraMotion,
                colorFilter = colorFilter
            )
        }
    )

    companion object {
        fun fromProject(project: VideoProject, name: String): UserPreset {
            val first = project.scenes.firstOrNull()
            return UserPreset(
                name = name.trim().take(32).ifBlank { "Preset ${System.currentTimeMillis()}" },
                subtitleStyle = project.subtitleStyle,
                subtitleFont = project.subtitleFont,
                subtitlePosition = project.subtitlePosition,
                subtitleScale = project.subtitleScale,
                subtitleTypewriter = project.subtitleTypewriter,
                showWatermark = project.showWatermark,
                watermarkText = project.watermarkText,
                palette = first?.palette ?: AccentPalette.CYAN_VIOLET,
                transition = first?.transition ?: TransitionType.FADE,
                motionTemplate = first?.motionTemplate ?: MotionTemplate.GRADIENT_PARTICLES,
                cameraMotion = first?.cameraMotion ?: CameraMotion.ZOOM_IN,
                colorFilter = first?.colorFilter ?: ColorFilter.CINEMATIC,
                bgmFadeInMs = project.bgmFadeInMs,
                bgmFadeOutMs = project.bgmFadeOutMs,
                exportFps = project.exportFps,
                exportBitrateScale = project.exportBitrateScale
            )
        }
    }
}
