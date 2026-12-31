package com.gerakshorts.studio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.random.Random

object FreeImageFetcher {

    private fun imagesDir(context: Context): File =
        File(context.filesDir, "scene_images").apply { mkdirs() }

    /**
     * Copies a user-selected gallery image into internal app storage, resized cleanly for 9:16 rendering.
     */
    suspend fun importFromGallery(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeScaledBitmapFromUri(context, uri, 1080, 1920)
                ?: error("Gagal membaca gambar dari galeri.")
            val outFile = File(imagesDir(context), "img_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            bitmap.recycle()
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
                val bytes = conn.inputStream.use { it.readBytes() }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: error("Data gambar tidak valid.")
                val outFile = File(imagesDir(context), "ai_${UUID.randomUUID()}.jpg")
                FileOutputStream(outFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                bmp.recycle()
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

    private fun computeInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (height > reqH || width > reqW) {
            val halfH = height / 2
            val halfW = width / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
