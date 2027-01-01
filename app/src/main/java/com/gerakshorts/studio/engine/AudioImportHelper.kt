package com.gerakshorts.studio.engine

import android.content.Context
import com.gerakshorts.studio.data.SubtitleImportHelper
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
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
                try {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        FileOutputStream(outFile).use { out ->
                            val buf = ByteArray(16 * 1024)
                            var total = 0L
                            while (true) {
                                val n = inp.read(buf)
                                if (n <= 0) break
                                total += n
                                require(total <= MAX_AUDIO_BYTES) { "Ukuran file audio melebihi batas 25 MB." }
                                out.write(buf, 0, n)
                            }
                        }
                    } ?: error("Gagal membaca file audio yang dipilih.")
                } catch (e: Throwable) {
                    outFile.delete()
                    throw e
                }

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

    /** Decodes audio at a low sample rate and returns normalized RMS peaks for a waveform. */
    suspend fun computeWaveformPeaks(path: String?, buckets: Int = 48): FloatArray? =
        withContext(Dispatchers.IO) {
            if (path.isNullOrBlank()) return@withContext null
            val pcm = decodeToMonoPcm(path, targetSampleRate = 4_000) ?: return@withContext null
            if (pcm.isEmpty()) null else SubtitleImportHelper.computeWaveformPeaks(pcm, buckets)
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

    fun resolveExtension(context: Context, uri: Uri, fallback: String = "mp3"): String {
        val fromName = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.substringAfterLast('.', "") else null
            }
        }.getOrNull()
        if (!fromName.isNullOrBlank()) {
            val clean = fromName.lowercase().replace(Regex("[^a-z0-9]"), "")
            if (clean in SUPPORTED_EXTS) return clean
        }
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val fromMime = when (mime?.lowercase()) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
            "audio/aac", "audio/x-aac" -> "aac"
            "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/opus" -> "opus"
            else -> mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        }
        return sanitizeExt(fromMime ?: fallback)
    }

    /**
     * Decodes MP3, M4A/AAC, OGG, WAV, or FLAC into mono 16-bit PCM resampled to targetSampleRate.
     */
    fun decodeToMonoPcm(
        path: String,
        targetSampleRate: Int = TARGET_SAMPLE_RATE,
        isCancelled: () -> Boolean = { false }
    ): ShortArray? {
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
            var pcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }

            extractor.selectTrack(audioTrack)
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            val pcmOut = ByteArrayOutputStream()
            var inputDone = false
            var outputDone = false
            var lastProgressMs = SystemClock.elapsedRealtime()

            while (!outputDone && !isCancelled()) {
                var madeProgress = false
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(250_000L)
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
                            madeProgress = true
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 250_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = decoder.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        madeProgress = true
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
                        madeProgress = true
                    }
                }

                if (madeProgress) {
                    lastProgressMs = SystemClock.elapsedRealtime()
                } else if (SystemClock.elapsedRealtime() - lastProgressMs > 8_000L) {
                    break // ~8s stall guard against corrupt streams
                }
            }

            if (isCancelled()) return null

            val rawBytes = pcmOut.toByteArray()
            val bytesPerSample = when (pcmEncoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> 4
                AudioFormat.ENCODING_PCM_8BIT -> 1
                else -> 2
            }
            val frameSize = channels * bytesPerSample
            if (rawBytes.size < frameSize) return null
            val frameCount = rawBytes.size / frameSize
            if (frameCount <= 0) return null

            val bb = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
            val mono = ShortArray(frameCount)
            for (i in 0 until frameCount) {
                val pos = i * frameSize
                var sum = 0
                for (ch in 0 until channels) {
                    val sampleOffset = pos + ch * bytesPerSample
                    val sample = when (pcmEncoding) {
                        AudioFormat.ENCODING_PCM_FLOAT -> {
                            (bb.getFloat(sampleOffset).coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt()
                        }
                        AudioFormat.ENCODING_PCM_8BIT -> {
                            ((bb.get(sampleOffset).toInt() and 0xFF) - 128) shl 8
                        }
                        else -> bb.getShort(sampleOffset).toInt()
                    }
                    sum += sample
                }
                mono[i] = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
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

    private val SUPPORTED_EXTS = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "opus")

    private fun sanitizeExt(raw: String): String {
        val clean = raw.lowercase().replace(Regex("[^a-z0-9]"), "")
        return if (clean in SUPPORTED_EXTS) clean else "mp3"
    }
}
