package com.gerakshorts.studio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.random.Random

object FreeImageFetcher {

    private const val MAX_DOWNLOAD_BYTES = 20 * 1024 * 1024 // 20 MB safety limit

    private fun imagesDir(context: Context): File =
        File(context.filesDir, "scene_images").apply { mkdirs() }

    /**
     * Copies a user-selected gallery image into internal app storage, resized cleanly for 9:16 rendering.
     */
    suspend fun importFromGallery(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = decodeScaledBitmapFromUri(context, uri, 1080, 1920)
                ?: error("Gagal membaca gambar dari galeri.")
            val bitmap = applyExifOrientation(context, uri, rawBitmap)
            val outFile = File(imagesDir(context), "img_${UUID.randomUUID()}.jpg")
            try {
                FileOutputStream(outFile).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                        error("Gagal menyimpan gambar yang dipilih.")
                    }
                }
            } catch (e: Throwable) {
                outFile.delete()
                throw e
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
                if (rawBitmap !== bitmap && !rawBitmap.isRecycled) rawBitmap.recycle()
            }
            outFile.absolutePath
        }
    }

    /**
     * Fetches a free AI-generated vertical image via Pollinations (no API key needed; subject to service limits).
     */
    suspend fun fetchFreeAiImage(context: Context, prompt: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = prompt.trim()
            require(clean.isNotEmpty()) { "Prompt gambar tidak boleh kosong." }
            val encoded = URLEncoder.encode(
                "$clean, vertical 9:16 composition, vibrant digital illustration, high contrast, no text, no watermark",
                "UTF-8"
            )
            val seed = Random.nextInt(1, 999999)
            val url = "https://image.pollinations.ai/prompt/$encoded?width=720&height=1280&nologo=true&seed=$seed"

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 45_000
                setRequestProperty("User-Agent", "GerakShortsAndroid/1.0")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Layanan gambar gratis sedang sibuk (HTTP $code). Coba lagi atau pilih gambar dari galeri.")
                }
                val bytes = conn.inputStream.use { inp ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        total += n
                        require(total <= MAX_DOWNLOAD_BYTES) { "Ukuran gambar melebihi batas 20 MB." }
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: error("Data gambar tidak valid.")
                val outFile = File(imagesDir(context), "ai_${UUID.randomUUID()}.jpg")
                try {
                    FileOutputStream(outFile).use { out ->
                        if (!bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                            error("Gagal menyimpan gambar AI.")
                        }
                    }
                } catch (e: Throwable) {
                    outFile.delete()
                    throw e
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
                outFile.absolutePath
            } finally {
                conn.disconnect()
            }
        }
    }

    fun loadBitmap(path: String?, maxWidth: Int = 1080, maxHeight: Int = 1920): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxWidth, maxHeight)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeFile(path, opts) }.getOrNull()
    }

    private fun decodeScaledBitmapFromUri(
        context: Context,
        uri: Uri,
        reqW: Int,
        reqH: Int
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
        }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }

        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun computeInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (height > reqH || width > reqW) {
            val halfH = height / 2
            val halfW = width / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
            while ((height / inSampleSize) > reqH * 2 || (width / inSampleSize) > reqW * 2) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
