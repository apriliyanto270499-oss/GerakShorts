package com.gerakshorts.studio.engine

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.gerakshorts.studio.data.VideoProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Uses Android's built-in TextToSpeech (100% free, offline-capable) to synthesize
 * Indonesian voiceover narration into clean 44.1 kHz mono 16-bit PCM or cached WAV files.
 */
object TtsAudioSynthesizer {

    const val TARGET_SAMPLE_RATE = 44100
    private val previewCacheMutex = Mutex()
    private const val MAX_CACHED_WAVS = 24

    /**
     * Prefers an installed offline voice for [locale] to avoid network-streaming stutter.
     */
    fun applyBestLanguageAndVoice(tts: TextToSpeech, locale: Locale = Locale.forLanguageTag("id-ID")) {
        val langResult = tts.setLanguage(locale)
        val targetLang = if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.getDefault())
            Locale.getDefault()
        } else {
            locale
        }
        runCatching {
            val voices = tts.voices ?: return@runCatching
            val matching = voices.filter { v ->
                v.locale.language.equals(targetLang.language, ignoreCase = true) &&
                    !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) ?: false)
            }
            val best = matching
                .filter { it.locale.country.equals(targetLang.country, ignoreCase = true) }
                .ifEmpty { matching }
                .minByOrNull { v ->
                    val netPenalty = if (v.isNetworkConnectionRequired) 100 else 0
                    val qualityBonus = -v.quality // higher quality is better
                    netPenalty + qualityBonus
                }
            if (best != null) {
                tts.voice = best
            }
        }
    }

    /**
     * Synthesizes a single narration line into a cached WAV file for stutter-free MediaPlayer preview.
     */
    suspend fun getOrSynthesizePreviewWav(
        context: Context,
        text: String,
        speechRate: Float
    ): String? = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext null
        val rate = speechRate.coerceIn(0.75f, 1.5f)
        val cacheDir = File(context.cacheDir, "tts_preview").apply { mkdirs() }
        val key = sha1("${"%.2f".format(Locale.US, rate)}|$clean")
        val target = File(cacheDir, "tts_$key.wav")
        if (target.exists() && target.length() > 44L) {
            target.setLastModified(System.currentTimeMillis())
            return@withContext target.absolutePath
        }

        previewCacheMutex.withLock {
            if (target.exists() && target.length() > 44L) {
                target.setLastModified(System.currentTimeMillis())
                return@withLock target.absolutePath
            }
            val tts = withTimeoutOrNull(10_000L) { initTts(context) } ?: return@withLock null
            val tmp = File(cacheDir, "tts_$key.tmp.wav")
            if (tmp.exists()) tmp.delete()
            try {
                applyBestLanguageAndVoice(tts)
                tts.setSpeechRate(rate)
                tts.setPitch(1.0f)
                val ok = withTimeoutOrNull(20_000L) { synthesizeToFile(tts, clean, tmp) } ?: false
                if (ok && tmp.exists() && tmp.length() > 44L) {
                    if (tmp.renameTo(target)) {
                        prunePreviewCache(cacheDir)
                        target.absolutePath
                    } else {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                        prunePreviewCache(cacheDir)
                        target.absolutePath
                    }
                } else {
                    tmp.delete()
                    null
                }
            } finally {
                runCatching { tts.stop() }
                runCatching { tts.shutdown() }
            }
        }
    }

    private fun prunePreviewCache(cacheDir: File) {
        val files = cacheDir.listFiles { f -> f.isFile && f.extension == "wav" } ?: return
        if (files.size <= MAX_CACHED_WAVS) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHED_WAVS)
            .forEach { runCatching { it.delete() } }
    }

    private fun sha1(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    suspend fun synthesizeProjectAudio(
        context: Context,
        project: VideoProject,
        skipSceneIds: Set<String> = emptySet(),
        onStatus: (String) -> Unit
    ): ShortArray? = withContext(Dispatchers.IO) {
        val bounds = project.sceneBounds()
        val hasText = bounds.any { (scene, _, _) ->
            scene.id !in skipSceneIds && scene.narration.isNotBlank()
        }
        if (!hasText) return@withContext null

        val tts = withTimeoutOrNull(10_000L) { initTts(context) } ?: return@withContext null
        val tempDir = File(context.cacheDir, "tts_tmp").apply { mkdirs() }
        try {
            applyBestLanguageAndVoice(tts)
            tts.setSpeechRate(project.speechRate.coerceIn(0.75f, 1.5f))
            tts.setPitch(1.0f)

            val totalSamples = ((project.totalDurationMs.coerceAtLeast(1000L) / 1000.0) * TARGET_SAMPLE_RATE)
                .roundToInt()
                .coerceAtLeast(TARGET_SAMPLE_RATE)
            val mixed = ShortArray(totalSamples)
            var synthesizedAny = false

            bounds.forEachIndexed { index, (scene, startMs, endMs) ->
                if (scene.id in skipSceneIds) return@forEachIndexed
                val text = scene.narration.trim()
                if (text.isEmpty()) return@forEachIndexed
                onStatus("Menyiapkan suara TTS adegan ${index + 1}/${bounds.size}…")

                val wavFile = File(tempDir, "scene_${index}_${UUID.randomUUID()}.wav")
                val ok = withTimeoutOrNull(20_000L) { synthesizeToFile(tts, text, wavFile) } ?: false
                if (ok && wavFile.exists() && wavFile.length() > 44L) {
                    val decoded = decodeWavToMonoPcm(wavFile, TARGET_SAMPLE_RATE)
                    if (decoded != null && decoded.isNotEmpty()) {
                        synthesizedAny = true
                        val trimmed = trimSilence(decoded, TARGET_SAMPLE_RATE)
                        val startSample = ((startMs / 1000.0) * TARGET_SAMPLE_RATE).roundToInt()
                        val endSample = ((endMs / 1000.0) * TARGET_SAMPLE_RATE).roundToInt()
                            .coerceAtMost(totalSamples)
                        val maxCopy = (endSample - startSample).coerceAtLeast(0)
                        val count = minOf(trimmed.size, maxCopy)
                        val fadeInSamples = minOf(count / 4, (TARGET_SAMPLE_RATE * 0.015).roundToInt())
                        val fadeOutSamples = minOf(count / 3, (TARGET_SAMPLE_RATE * 0.045).roundToInt())
                        for (i in 0 until count) {
                            val gain = when {
                                fadeInSamples > 0 && i < fadeInSamples -> i.toFloat() / fadeInSamples
                                fadeOutSamples > 0 && i >= count - fadeOutSamples ->
                                    (count - 1 - i).toFloat() / fadeOutSamples
                                else -> 1f
                            }
                            val idx = startSample + i
                            val sample = (trimmed[i] * gain).roundToInt()
                            val sum = mixed[idx].toInt() + sample
                            mixed[idx] = sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        }
                    }
                }
                wavFile.delete()
            }

            if (synthesizedAny) mixed else null
        } finally {
            runCatching { tts.stop() }
            runCatching { tts.shutdown() }
            tempDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun trimSilence(pcm: ShortArray, sampleRate: Int): ShortArray {
        val threshold = 220 // ~ -43 dBFS
        var first = 0
        while (first < pcm.size && abs(pcm[first].toInt()) < threshold) first++
        if (first >= pcm.size) return pcm
        var last = pcm.lastIndex
        while (last > first && abs(pcm[last].toInt()) < threshold) last--
        val pad = (sampleRate * 0.04).roundToInt()
        val start = (first - pad).coerceAtLeast(0)
        val end = (last + pad).coerceAtMost(pcm.lastIndex)
        return pcm.copyOfRange(start, end + 1)
    }

    private suspend fun initTts(context: Context): TextToSpeech? = suspendCancellableCoroutine { cont ->
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (!cont.isActive) {
                runCatching { instance?.shutdown() }
                return@TextToSpeech
            }
            if (status == TextToSpeech.SUCCESS) {
                cont.resume(instance)
            } else {
                runCatching { instance?.shutdown() }
                cont.resume(null)
            }
        }
        cont.invokeOnCancellation {
            runCatching { instance?.shutdown() }
        }
    }

    private suspend fun synthesizeToFile(
        tts: TextToSpeech,
        text: String,
        file: File
    ): Boolean = suspendCancellableCoroutine { cont ->
        val utteranceId = "utt_${UUID.randomUUID()}"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == utteranceId && cont.isActive) cont.resume(true)
            }

            @Deprecated("Deprecated in API 21")
            override fun onError(id: String?) {
                if (id == utteranceId && cont.isActive) cont.resume(false)
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && cont.isActive) cont.resume(false)
            }
        })
        val params = Bundle()
        val result = tts.synthesizeToFile(text, params, file, utteranceId)
        if (result != TextToSpeech.SUCCESS && cont.isActive) {
            cont.resume(false)
        }
        cont.invokeOnCancellation {
            runCatching { tts.stop() }
        }
    }

    /**
     * Parses a standard RIFF/WAVE file (16-bit PCM, mono or stereo) and resamples to targetRate.
     */
    private fun decodeWavToMonoPcm(file: File, targetRate: Int): ShortArray? = runCatching {
        val bytes = file.readBytes()
        if (bytes.size < 44) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val riff = String(bytes, 0, 4)
        val wave = String(bytes, 8, 4)
        if (riff != "RIFF" || wave != "WAVE") return null

        var offset = 12
        var audioFormat = 1
        var channels = 1
        var sampleRate = targetRate
        var bitsPerSample = 16
        var dataStart = -1
        var dataSize = 0

        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4)
            val chunkSize = buf.getInt(offset + 4)
            val chunkDataStart = offset + 8
            val remaining = bytes.size - chunkDataStart
            if (remaining <= 0) break

            when (chunkId) {
                "fmt " -> {
                    if (chunkSize >= 16 && chunkSize <= remaining) {
                        audioFormat = buf.getShort(chunkDataStart).toInt() and 0xFFFF
                        channels = buf.getShort(chunkDataStart + 2).toInt().coerceAtLeast(1)
                        sampleRate = buf.getInt(chunkDataStart + 4).coerceAtLeast(8000)
                        bitsPerSample = buf.getShort(chunkDataStart + 14).toInt()
                    }
                }

                "data" -> {
                    dataStart = chunkDataStart
                    dataSize = if (chunkSize <= 0 || chunkSize > remaining) remaining else chunkSize
                    break
                }
            }
            if (chunkSize < 0 || chunkSize > remaining) break
            offset = chunkDataStart + chunkSize + (chunkSize and 1)
        }

        val isPcm16 = audioFormat == 1 && bitsPerSample == 16
        val isFloat32 = audioFormat == 3 && bitsPerSample == 32
        if (dataStart < 0 || (!isPcm16 && !isFloat32) || dataSize <= 0) return null

        val bytesPerSample = bitsPerSample / 8
        val frameSize = channels * bytesPerSample
        val frameCount = dataSize / frameSize
        if (frameCount <= 0) return null

        val mono = ShortArray(frameCount)
        for (i in 0 until frameCount) {
            val pos = dataStart + i * frameSize
            var sum = 0
            for (ch in 0 until channels) {
                val sampleOffset = pos + ch * bytesPerSample
                val sample = if (isFloat32) {
                    (buf.getFloat(sampleOffset).coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt()
                } else {
                    buf.getShort(sampleOffset).toInt()
                }
                sum += sample
            }
            mono[i] = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        if (sampleRate == targetRate) return mono

        val outCount = ((frameCount.toLong() * targetRate) / sampleRate).toInt().coerceAtLeast(1)
        val resampled = ShortArray(outCount)
        val ratio = (frameCount - 1).toDouble() / (outCount - 1).coerceAtLeast(1).toDouble()
        for (i in 0 until outCount) {
            val srcPos = i * ratio
            val i0 = srcPos.toInt().coerceIn(0, frameCount - 1)
            val i1 = (i0 + 1).coerceIn(0, frameCount - 1)
            val frac = srcPos - i0
            val v = mono[i0] + (mono[i1] - mono[i0]) * frac
            resampled[i] = v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        resampled
    }.getOrNull()
}
