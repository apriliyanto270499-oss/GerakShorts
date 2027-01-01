package com.gerakshorts.studio.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.gerakshorts.studio.data.ExportResolution
import com.gerakshorts.studio.data.PreviewQuality
import com.gerakshorts.studio.data.FreeImageFetcher
import com.gerakshorts.studio.data.VideoProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class ExportProgress(
    val fraction: Float,
    val message: String
)

data class ExportResult(
    val uri: Uri,
    val displayName: String,
    val hasAudio: Boolean,
    val audioWarning: String? = null
)

/**
 * Pure-Android on-device 9:16 MP4 exporter (no FFmpeg binary, no paid cloud server).
 * Uses a deadlock-free 3-step pipeline:
 *   1. Video pass -> temp_video.mp4 (H.264 AVC, exact presentation timestamps via Image YUV420)
 *   2. Optional Audio pass -> temp_audio.m4a (AAC from Android TTS 44.1kHz mono PCM)
 *   3. Fast remux via MediaExtractor + MediaMuxer -> MediaStore (Movies/GerakShorts/)
 */
object VideoExporter {

    private const val VIDEO_MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val AUDIO_MIME = MediaFormat.MIMETYPE_AUDIO_AAC
    private const val MAX_CACHED_EXPORT_BITMAPS = 4

    /** LRU bitmap cache with recycling so projects with many photos cannot exhaust heap. */
    private class BoundedBitmapCache(
        private val maxW: Int,
        private val maxH: Int,
        private val maxEntries: Int = MAX_CACHED_EXPORT_BITMAPS
    ) : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            if (size <= maxEntries) return false
            eldest?.value?.takeIf { !it.isRecycled }?.recycle()
            return true
        }

        fun getOrLoad(path: String?): Bitmap? {
            if (path.isNullOrBlank()) return null
            val cached = get(path)
            if (cached != null && !cached.isRecycled) return cached
            val loaded = FreeImageFetcher.loadBitmap(path, maxW, maxH) ?: return null
            put(path, loaded)
            return loaded
        }

        fun recycleAll() {
            values.forEach { if (!it.isRecycled) it.recycle() }
            clear()
        }
    }

    suspend fun exportToGallery(
        context: Context,
        project: VideoProject,
        resolution: ExportResolution,
        includeAudio: Boolean,
        fps: Int = project.exportFps.value,
        bitrateScale: Float = project.exportBitrateScale,
        onProgress: (ExportProgress) -> Unit
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "export_${System.currentTimeMillis()}").apply { mkdirs() }
        val videoFile = File(workDir, "temp_video.mp4")
        val audioFile = File(workDir, "temp_audio.m4a")
        val mergedFile = File(workDir, "final.mp4")
        val safeFps = fps.coerceIn(12, 60)
        val safeBitrate = (resolution.bitrate * bitrateScale.coerceIn(0.5f, 1.5f)).roundToInt()

        val bitmapCache = BoundedBitmapCache(resolution.width.coerceAtMost(1080), resolution.height.coerceAtMost(1920))
        try {
            require(project.scenes.isNotEmpty()) { "Tambahkan minimal 1 adegan sebelum ekspor." }

            // Step 1: Build mixed audio timeline (custom MP3/Speechma + TTS fallback + BGM)
            val exportJob = coroutineContext[Job]
            val checkCancelled: () -> Boolean = { exportJob?.isActive == false }
            var hasAudio = false
            var audioWarning: String? = null
            val hasCustomSceneAudio = project.scenes.any { !it.audioPath.isNullOrBlank() }
            val hasBgm = !project.bgmPath.isNullOrBlank()
            if (includeAudio || hasCustomSceneAudio || hasBgm) {
                val sampleRate = AudioImportHelper.TARGET_SAMPLE_RATE
                val totalSamples = ((project.totalDurationMs.coerceAtLeast(1000L) / 1000.0) * sampleRate)
                    .toInt()
                    .coerceAtLeast(sampleRate)
                val mixedVoice = ShortArray(totalSamples)
                val hasVoiceAt = BooleanArray(totalSamples)
                var hasAnyAudio = false
                val scenesWithCustomAudio = mutableSetOf<String>()

                val bounds = project.sceneBounds()
                bounds.forEachIndexed { idx, (scene, startMs, endMs) ->
                    coroutineContext.ensureActive()
                    val path = scene.audioPath ?: return@forEachIndexed
                    onProgress(ExportProgress(0.04f, "Memuat audio adegan ${idx + 1}/${bounds.size}…"))
                    val decoded = AudioImportHelper.decodeToMonoPcm(path, sampleRate, checkCancelled)
                    if (decoded != null && decoded.isNotEmpty()) {
                        val trimFrom = ((scene.audioTrimStartMs.coerceAtLeast(0L) / 1000.0) * sampleRate)
                            .toInt().coerceIn(0, decoded.size)
                        val trimTo = if (scene.audioTrimEndMs > scene.audioTrimStartMs) {
                            ((scene.audioTrimEndMs / 1000.0) * sampleRate).toInt()
                                .coerceIn(trimFrom, decoded.size)
                        } else decoded.size
                        val pcm = if (trimFrom == 0 && trimTo == decoded.size) {
                            decoded
                        } else {
                            decoded.copyOfRange(trimFrom, trimTo)
                        }
                        if (pcm.isNotEmpty()) {
                            scenesWithCustomAudio.add(scene.id)
                            hasAnyAudio = true
                            val startSample = ((startMs / 1000.0) * sampleRate).toInt().coerceIn(0, totalSamples)
                            val endSample = ((endMs / 1000.0) * sampleRate).toInt().coerceIn(startSample, totalSamples)
                            val count = minOf(pcm.size, endSample - startSample)
                            for (i in 0 until count) {
                                val dst = startSample + i
                                val sum = mixedVoice[dst].toInt() + pcm[i].toInt()
                                mixedVoice[dst] = sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                hasVoiceAt[dst] = true
                            }
                        }
                    }
                }
                coroutineContext.ensureActive()

                // Fallback Android TTS only for scenes without custom audio
                if (includeAudio && scenesWithCustomAudio.size < project.scenes.size) {
                    onProgress(ExportProgress(0.07f, "Menyiapkan suara TTS cadangan…"))
                    val ttsPcm = TtsAudioSynthesizer.synthesizeProjectAudio(
                        context = context,
                        project = project,
                        skipSceneIds = scenesWithCustomAudio
                    ) { msg ->
                        onProgress(ExportProgress(0.09f, msg))
                    }
                    if (ttsPcm != null && ttsPcm.isNotEmpty()) {
                        hasAnyAudio = true
                        val count = minOf(ttsPcm.size, totalSamples)
                        for (i in 0 until count) {
                            if (!hasVoiceAt[i]) {
                                val sum = mixedVoice[i].toInt() + ttsPcm[i].toInt()
                                mixedVoice[i] = sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                if (ttsPcm[i] != 0.toShort()) hasVoiceAt[i] = true
                            }
                        }
                    }
                }
                coroutineContext.ensureActive()

                // Optional looped background music (BGM) with gentle voice ducking
                val bgmPath = project.bgmPath
                if (!bgmPath.isNullOrBlank()) {
                    onProgress(ExportProgress(0.12f, "Mencampur musik latar (BGM)…"))
                    val bgmPcm = AudioImportHelper.decodeToMonoPcm(bgmPath, sampleRate, checkCancelled)
                    if (bgmPcm != null && bgmPcm.isNotEmpty()) {
                        hasAnyAudio = true
                        val baseVol = project.bgmVolume.coerceIn(0f, 1f)
                        val fadeInSec = project.bgmFadeInMs.coerceAtLeast(0L) / 1000.0
                        val fadeOutSec = project.bgmFadeOutMs.coerceAtLeast(0L) / 1000.0
                        val totalSec = totalSamples.toDouble() / sampleRate
                        for (i in 0 until totalSamples) {
                            val tSec = i.toDouble() / sampleRate
                            var fade = 1f
                            if (fadeInSec > 0.0 && tSec < fadeInSec) {
                                fade = (tSec / fadeInSec).toFloat().coerceIn(0f, 1f)
                            }
                            if (fadeOutSec > 0.0 && (totalSec - tSec) < fadeOutSec) {
                                fade = minOf(fade, ((totalSec - tSec) / fadeOutSec).toFloat().coerceIn(0f, 1f))
                            }
                            val vol = baseVol * fade * (if (hasVoiceAt[i]) 0.65f else 1f)
                            val bgSample = (bgmPcm[i % bgmPcm.size] * vol).toInt()
                            val sum = mixedVoice[i].toInt() + bgSample
                            mixedVoice[i] = sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        }
                    }
                }
                coroutineContext.ensureActive()

                if (hasAnyAudio) {
                    onProgress(ExportProgress(0.15f, "Mengodekan audio AAC…"))
                    val aacResult = runCatching {
                        encodePcmToAacM4a(mixedVoice, sampleRate, audioFile, checkCancelled)
                    }
                    if (aacResult.isSuccess && audioFile.exists() && audioFile.length() > 0L) {
                        hasAudio = true
                    } else {
                        val reason = aacResult.exceptionOrNull()?.message ?: "output kosong"
                        audioWarning = "Audio gagal dikodekan ($reason). Video disimpan tanpa suara."
                    }
                }
            }

            coroutineContext.ensureActive()

            // Step 2: Render frames & encode H.264 video
            val baseProgress = if (includeAudio || hasCustomSceneAudio || hasBgm) 0.18f else 0.04f
            val videoSpan = 0.72f
            encodeVideoMp4(
                project = project,
                resolution = resolution,
                outputFile = videoFile,
                bitmapCache = bitmapCache,
                fps = safeFps,
                bitrate = safeBitrate,
                onFrameProgress = { done, total ->
                    val ratio = done.toFloat() / total.coerceAtLeast(1)
                    onProgress(
                        ExportProgress(
                            baseProgress + ratio * videoSpan,
                            "Merender frame $done / $total…"
                        )
                    )
                }
            )

            coroutineContext.ensureActive()

            // Step 3: Remux video (+ optional audio)
            onProgress(ExportProgress(0.93f, "Menggabungkan video & audio…"))
            val finalSource = if (hasAudio) {
                remuxVideoAndAudio(videoFile, audioFile, mergedFile, checkCancelled)
                mergedFile
            } else {
                videoFile
            }

            // Step 4: Save to Movies/GerakShorts via MediaStore
            coroutineContext.ensureActive()
            onProgress(ExportProgress(0.97f, "Menyimpan ke Galeri…"))
            val safeName = project.title
                .replace(Regex("[^a-zA-Z0-9\\s_-]"), "")
                .trim()
                .replace(Regex("\\s+"), "_")
                .take(36)
                .ifBlank { "GerakShorts" }
            val fileName = "${safeName}_${System.currentTimeMillis()}.mp4"
            val savedUri = saveFileToMovies(context, finalSource, fileName, checkCancelled)

            onProgress(ExportProgress(1f, "Selesai! Video tersimpan di Galeri."))
            Result.success(ExportResult(savedUri, fileName, hasAudio, audioWarning))
        } catch (e: Throwable) {
            Result.failure(e)
        } finally {
            bitmapCache.recycleAll()
            workDir.deleteRecursively()
        }
    }

    private suspend fun encodeVideoMp4(
        project: VideoProject,
        resolution: ExportResolution,
        outputFile: File,
        bitmapCache: BoundedBitmapCache,
        fps: Int,
        bitrate: Int,
        onFrameProgress: (Int, Int) -> Unit
    ) {
        val width = resolution.width
        val height = resolution.height
        val totalDurationMs = project.totalDurationMs.coerceAtLeast(1000L)
        val totalFrames = ((totalDurationMs * fps) / 1000L).toInt().coerceAtLeast(fps)

        val format = MediaFormat.createVideoFormat(VIDEO_MIME, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(VIDEO_MIME)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pixels = IntArray(width * height)
        val bufferInfo = MediaCodec.BufferInfo()

        var trackIndex = -1
        var muxerStarted = false

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            var frameIndex = 0
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                coroutineContext.ensureActive()

                if (!inputDone) {
                    val inputIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inputIdx >= 0) {
                        if (frameIndex >= totalFrames) {
                            encoder.queueInputBuffer(
                                inputIdx,
                                0,
                                0,
                                (frameIndex * 1_000_000L) / fps,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val timeMs = (frameIndex * 1000L) / fps
                            val sceneIdx = project.sceneBounds().indexOfFirst { (_, s, e) -> timeMs in s until e }
                                .let { if (it == -1) project.scenes.lastIndex else it }
                            val sceneImage = project.scenes.getOrNull(sceneIdx)?.imagePath
                            bitmapCache.getOrLoad(sceneImage)
                            SceneRenderer.renderFrame(
                                canvas = canvas,
                                width = width,
                                height = height,
                                project = project,
                                timeMs = timeMs,
                                bitmapLookup = { path -> path?.let { bitmapCache[it] } },
                                showSafeZone = false,
                                quality = PreviewQuality.HIGH
                            )
                            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

                            val image = encoder.getInputImage(inputIdx)
                                ?: error("Encoder video perangkat tidak menyediakan input Image YUV420.")
                            try {
                                fillYuv420ImageFromArgb(image, pixels, width, height)
                            } finally {
                                image.close()
                            }
                            val size = width * height * 3 / 2
                            val ptsUs = (frameIndex * 1_000_000L) / fps
                            encoder.queueInputBuffer(inputIdx, 0, size, ptsUs, 0)

                            frameIndex++
                            if (frameIndex == 1 || frameIndex % 5 == 0 || frameIndex == totalFrames) {
                                onFrameProgress(frameIndex, totalFrames)
                            }
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        // Wait next iteration
                    }

                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }

                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            bitmap.recycle()
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    /**
     * Converts ARGB_8888 pixels into whatever planar (I420) or semi-planar (NV12/NV21)
     * YUV_420_888 layout the hardware encoder exposes via MediaCodec.getInputImage().
     */
    private fun fillYuv420ImageFromArgb(image: Image, argb: IntArray, width: Int, height: Int) {
        val planes = image.planes
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (y in 0 until height) {
            val yRowOffset = y * yRowStride
            val rowPixelOffset = y * width
            val isChromaRow = (y and 1) == 0
            val uvRow = y shr 1
            val uRowOffset = uvRow * uRowStride
            val vRowOffset = uvRow * vRowStride

            for (x in 0 until width) {
                val c = argb[rowPixelOffset + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val luma = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                yBuf.put(yRowOffset + x * yPixelStride, luma.toByte())

                if (isChromaRow && (x and 1) == 0) {
                    val uvCol = x shr 1
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val uIdx = uRowOffset + uvCol * uPixelStride
                    val vIdx = vRowOffset + uvCol * vPixelStride
                    if (uIdx < uBuf.capacity()) uBuf.put(uIdx, u.toByte())
                    if (vIdx < vBuf.capacity()) vBuf.put(vIdx, v.toByte())
                }
            }
        }
    }

    private fun encodePcmToAacM4a(
        pcm: ShortArray,
        sampleRate: Int,
        outputFile: File,
        isCancelled: () -> Boolean
    ) {
        val format = MediaFormat.createAudioFormat(AUDIO_MIME, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }

        val encoder = MediaCodec.createEncoderByType(AUDIO_MIME)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val bufferInfo = MediaCodec.BufferInfo()
        var trackIndex = -1
        var muxerStarted = false

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            var sampleOffset = 0
            var inputDone = false
            var outputDone = false
            var lastWrittenPtsUs = -1L
            val totalSamples = pcm.size
            val aacFrameSamples = 1024

            while (!outputDone) {
                if (isCancelled()) error("Ekspor dibatalkan.")
                if (!inputDone) {
                    val inputIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inputIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inputIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            if (sampleOffset >= totalSamples) {
                                val ptsUs = ((sampleOffset.toDouble() * 1_000_000.0) / sampleRate).roundToLong()
                                encoder.queueInputBuffer(
                                    inputIdx,
                                    0,
                                    0,
                                    ptsUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                // Feed exact 1024-sample AAC frames to prevent stutter on hardware encoders
                                val maxSamples = inBuf.remaining() / 2
                                val frameSize = minOf(aacFrameSamples, maxSamples)
                                val count = minOf(frameSize, totalSamples - sampleOffset)
                                inBuf.order(ByteOrder.LITTLE_ENDIAN)
                                for (i in 0 until count) {
                                    inBuf.putShort(pcm[sampleOffset + i])
                                }
                                val ptsUs = ((sampleOffset.toDouble() * 1_000_000.0) / sampleRate).roundToLong()
                                encoder.queueInputBuffer(inputIdx, 0, count * 2, ptsUs, 0)
                                sampleOffset += count
                            }
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }

                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            if (bufferInfo.presentationTimeUs <= lastWrittenPtsUs) {
                                bufferInfo.presentationTimeUs = lastWrittenPtsUs + 1L
                            }
                            lastWrittenPtsUs = bufferInfo.presentationTimeUs
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun remuxVideoAndAudio(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        isCancelled: () -> Boolean
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            val vTrackSrc = findTrack(videoExtractor, "video/")
            require(vTrackSrc >= 0) { "Track video tidak ditemukan." }
            videoExtractor.selectTrack(vTrackSrc)
            val vFmt = videoExtractor.getTrackFormat(vTrackSrc)
            val vTrackDst = muxer.addTrack(vFmt)
            var maxBufSize = 2 * 1024 * 1024
            if (vFmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxBufSize = maxOf(maxBufSize, vFmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
            }

            audioExtractor.setDataSource(audioFile.absolutePath)
            val aTrackSrc = findTrack(audioExtractor, "audio/")
            val aTrackDst = if (aTrackSrc >= 0) {
                audioExtractor.selectTrack(aTrackSrc)
                val aFmt = audioExtractor.getTrackFormat(aTrackSrc)
                if (aFmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxBufSize = maxOf(maxBufSize, aFmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
                muxer.addTrack(aFmt)
            } else -1

            muxer.start()

            val buffer = ByteBuffer.allocateDirect(maxBufSize)
            val info = MediaCodec.BufferInfo()

            var hasVideoSample = videoExtractor.sampleTrackIndex >= 0
            var hasAudioSample = aTrackDst >= 0 && audioExtractor.sampleTrackIndex >= 0

            // Interleave video & audio samples in ascending presentation timestamp order
            while (hasVideoSample || hasAudioSample) {
                if (isCancelled()) error("Ekspor dibatalkan.")
                val writeVideo = when {
                    hasVideoSample && !hasAudioSample -> true
                    !hasVideoSample && hasAudioSample -> false
                    else -> videoExtractor.sampleTime <= audioExtractor.sampleTime
                }

                if (writeVideo) {
                    val sampleSize = videoExtractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) {
                        hasVideoSample = false
                    } else {
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = videoExtractor.sampleTime.coerceAtLeast(0L)
                        info.flags = videoExtractor.sampleFlags
                        muxer.writeSampleData(vTrackDst, buffer, info)
                        hasVideoSample = videoExtractor.advance()
                    }
                } else {
                    val sampleSize = audioExtractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) {
                        hasAudioSample = false
                    } else {
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = audioExtractor.sampleTime.coerceAtLeast(0L)
                        info.flags = audioExtractor.sampleFlags
                        muxer.writeSampleData(aTrackDst, buffer, info)
                        hasAudioSample = audioExtractor.advance()
                    }
                }
            }
        } finally {
            runCatching { muxer.stop() }
            runCatching { muxer.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }

    /** Renders the project's chosen cover frame to a JPEG in Pictures/GerakShorts. */
    suspend fun exportCoverImage(
        context: Context,
        project: VideoProject,
        resolution: ExportResolution
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            require(project.scenes.isNotEmpty()) { "Tambahkan minimal 1 adegan terlebih dahulu." }
            val width = resolution.width
            val height = resolution.height
            val cache = BoundedBitmapCache(width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val timeMs = project.coverTimeMs.coerceIn(0L, project.totalDurationMs.coerceAtLeast(1L) - 1L)
                val sceneIdx = project.sceneBounds().indexOfFirst { (_, s, e) -> timeMs in s until e }
                    .let { if (it == -1) project.scenes.lastIndex else it }
                cache.getOrLoad(project.scenes.getOrNull(sceneIdx)?.imagePath)
                SceneRenderer.renderFrame(
                    canvas = Canvas(bitmap),
                    width = width,
                    height = height,
                    project = project,
                    timeMs = timeMs,
                    bitmapLookup = { path -> path?.let { cache[it] } },
                    showSafeZone = false,
                    quality = PreviewQuality.HIGH
                )
                val name = "GerakShorts_Cover_${System.currentTimeMillis()}.jpg"
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/GerakShorts")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Gagal membuat file gambar sampul di Galeri.")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        require(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                            "Gagal menyimpan gambar sampul."
                        }
                    } ?: error("Gagal membuka tujuan sampul.")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    }
                    uri
                } catch (e: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            } finally {
                bitmap.recycle()
                cache.recycleAll()
            }
        }
    }

    private fun saveFileToMovies(
        context: Context,
        source: File,
        displayName: String,
        isCancelled: () -> Boolean
    ): Uri {
        if (isCancelled()) error("Ekspor dibatalkan.")
        val resolver = context.contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/GerakShorts")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Gagal membuat file di Galeri.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    copyWithCancellationCheck(source, out, isCancelled)
                } ?: error("Gagal menulis video ke Galeri.")

                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "GerakShorts"
            ).apply { mkdirs() }
            val dst = File(dir, displayName)
            FileOutputStream(dst).use { out ->
                copyWithCancellationCheck(source, out, isCancelled)
            }
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.DATA, dst.absolutePath)
            }
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: Uri.fromFile(dst)
        }
    }

    private fun copyWithCancellationCheck(
        source: File,
        out: OutputStream,
        isCancelled: () -> Boolean
    ) {
        val buf = ByteArray(64 * 1024)
        FileInputStream(source).use { inp ->
            while (true) {
                if (isCancelled()) error("Ekspor dibatalkan.")
                val n = inp.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
        }
    }
}
