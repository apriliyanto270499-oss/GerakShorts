package com.gerakshorts.studio.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.roundToInt

data class ImportedAudio(
    val path: String,
    val durationMs: Long
)

object AudioImportHelper {

    const val TARGET_SAMPLE_RATE = 44100
    private const val MAX_AUDIO_BYTES = 25 * 1024 * 1024 // 25 MB safety limit

    private fun audioDir(context: Context): File =
        File(context.filesDir, "scene_audio").apply { mkdirs() }

    suspend fun importFromUri(context: Context, uri: Uri, extensionHint: String = "mp3"): Result<ImportedAudio> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeExt = sanitizeExt(extensionHint)
                val outFile = File(audioDir(context), "aud_${UUID.randomUUID()}.$safeExt")
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    FileOutputStream(outFile).use { out ->
                        inp.copyTo(out)
                    }
                } ?: error("Gagal membaca file audio yang dipilih.")

                if (!outFile.exists() || outFile.length() == 0L) {
                    outFile.delete()
                    error("File audio kosong.")
                }
                val durationMs = probeDurationMs(outFile.absolutePath)
                if (durationMs <= 0L) {
                    outFile.delete()
                    error("Format audio tidak didukung atau file rusak.")
                }
                ImportedAudio(outFile.absolutePath, durationMs)
            }
        }

    suspend fun saveBytes(
        context: Context,
        bytes: ByteArray,
        fileName: String = "voice.mp3"
    ): Result<ImportedAudio> = withContext(Dispatchers.IO) {
        runCatching {
            require(bytes.isNotEmpty()) { "File audio kosong." }
            require(bytes.size <= MAX_AUDIO_BYTES) { "Ukuran file audio terlalu besar (maks 25 MB)." }
            val ext = sanitizeExt(fileName.substringAfterLast('.', "mp3"))
            val outFile = File(audioDir(context), "dl_${UUID.randomUUID()}.$ext")
            FileOutputStream(outFile).use { it.write(bytes) }

            val durationMs = probeDurationMs(outFile.absolutePath)
            if (durationMs <= 0L) {
                outFile.delete()
                error("File unduhan bukan audio yang valid.")
            }
            ImportedAudio(outFile.absolutePath, durationMs)
        }
    }

    suspend fun saveFromDataUrl(
        context: Context,
        dataUrl: String,
        fileName: String = "speechma.mp3"
    ): Result<ImportedAudio> = withContext(Dispatchers.IO) {
        runCatching {
            val comma = dataUrl.indexOf(',')
            val base64Part = if (comma >= 0) dataUrl.substring(comma + 1) else dataUrl
            val clean = base64Part.replace("\\s".toRegex(), "")
            require(clean.length <= (MAX_AUDIO_BYTES * 4L) / 3L + 64L) {
                "Ukuran audio terlalu besar (maks 25 MB)."
            }
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            saveBytes(context, bytes, fileName).getOrThrow()
        }
    }

    suspend fun downloadHttpAudio(
        context: Context,
        urlStr: String,
        userAgent: String? = null,
        fileName: String = "speechma.mp3"
    ): Result<ImportedAudio> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 45_000
                val cookie = runCatching { CookieManager.getInstance().getCookie(urlStr) }.getOrNull()
                if (!cookie.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookie)
                }
                if (!userAgent.isNullOrBlank()) {
                    setRequestProperty("User-Agent", userAgent)
                }
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Gagal mengunduh audio (HTTP $code).")
                }
                val bytes = conn.inputStream.use { inp ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        total += n
                        require(total <= MAX_AUDIO_BYTES) { "Ukuran audio melebihi batas 25 MB." }
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                saveBytes(context, bytes, fileName).getOrThrow()
            } finally {
                conn.disconnect()
            }
        }
    }

    fun probeDurationMs(path: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Decodes MP3, M4A/AAC, OGG, WAV, or FLAC into mono 16-bit PCM resampled to targetSampleRate.
     */
    fun decodeToMonoPcm(path: String, targetSampleRate: Int = TARGET_SAMPLE_RATE): ShortArray? {
        val file = File(path)
        if (!file.exists() || file.length() == 0L) return null

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        return try {
            extractor.setDataSource(path)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = f
                    break
                }
            }
            if (audioTrack < 0 || format == null) return null

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var srcSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            extractor.selectTrack(audioTrack)
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            val pcmOut = ByteArrayOutputStream()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(
                                    inIdx, 0, sampleSize, extractor.sampleTime.coerceAtLeast(0L), 0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = decoder.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }

                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawBytes = pcmOut.toByteArray()
            if (rawBytes.size < 2) return null

            val frameSize = channels * 2
            val frameCount = rawBytes.size / frameSize
            if (frameCount <= 0) return null

            val bb = java.nio.ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
            val mono = ShortArray(frameCount)
            for (i in 0 until frameCount) {
                val pos = i * frameSize
                var sum = 0
                for (ch in 0 until channels) {
                    sum += bb.getShort(pos + ch * 2).toInt()
                }
                mono[i] = (sum / channels).toShort()
            }

            resampleMono(mono, srcSampleRate, targetSampleRate)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun resampleMono(mono: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
        if (srcRate == dstRate || mono.isEmpty()) return mono
        val outCount = ((mono.size.toLong() * dstRate) / srcRate).toInt().coerceAtLeast(1)
        val out = ShortArray(outCount)
        val ratio = (mono.size - 1).toDouble() / (outCount - 1).coerceAtLeast(1).toDouble()
        for (i in 0 until outCount) {
            val pos = i * ratio
            val i0 = pos.toInt().coerceIn(0, mono.lastIndex)
            val i1 = (i0 + 1).coerceIn(0, mono.lastIndex)
            val frac = pos - i0
            val v = mono[i0] + (mono[i1] - mono[i0]) * frac
            out[i] = v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun sanitizeExt(raw: String): String {
        val clean = raw.lowercase().replace(Regex("[^a-z0-9]"), "")
        return when (clean) {
            "mp3", "m4a", "aac", "wav", "ogg", "flac", "opus" -> clean
            else -> "mp3"
        }
    }
}
