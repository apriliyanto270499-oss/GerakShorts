package com.gerakshorts.studio.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Portable .gerakshorts backup: a ZIP archive containing the serialized project and
 * all referenced local images/audio so a project can be moved to another phone.
 */
object ProjectBackupManager {

    private const val MAX_ARCHIVE_BYTES = 120L * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class Manifest(
        val formatVersion: Int = 1,
        val exportedAt: Long = System.currentTimeMillis(),
        val project: VideoProject,
        /** Original absolute path inside app storage -> ZIP entry name. */
        val assetMap: Map<String, String> = emptyMap(),
        /** ZIP entry name -> media category ("image" or "audio"). */
        val assetKind: Map<String, String> = emptyMap()
    )

    suspend fun exportProject(
        context: Context,
        project: VideoProject,
        targetUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val appFiles = context.applicationContext.filesDir.canonicalPath
            val assets = linkedMapOf<String, String>()
            val kinds = linkedMapOf<String, String>()
            var totalBytes = 0L

            fun register(path: String?, kind: String) {
                if (path.isNullOrBlank()) return
                val file = File(path)
                if (!file.isFile) return
                require(file.canonicalPath.startsWith(appFiles + File.separator)) {
                    "File media di luar penyimpanan aplikasi tidak dapat dicadangkan."
                }
                if (assets.containsKey(path)) return
                val ext = file.extension.ifBlank { "bin" }.lowercase().replace(Regex("[^a-z0-9]"), "")
                val entry = "assets/${assets.size}_${UUID.randomUUID()}.$ext"
                assets[path] = entry
                kinds[entry] = kind
                totalBytes += file.length()
            }

            register(project.bgmPath, "audio")
            project.scenes.forEach { sc ->
                register(sc.imagePath, "image")
                register(sc.audioPath, "audio")
            }
            require(totalBytes <= MAX_ARCHIVE_BYTES) { "Total media proyek melebihi batas cadangan 120 MB." }

            val manifest = Manifest(project = project, assetMap = assets, assetKind = kinds)
            val out = context.contentResolver.openOutputStream(targetUri)
                ?: error("Gagal membuka tujuan file cadangan.")
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                assets.forEach { (src, entry) ->
                    val file = File(src)
                    if (!file.isFile) return@forEach
                    zip.putNextEntry(ZipEntry(entry))
                    file.inputStream().use { inp -> inp.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    suspend fun importProject(
        context: Context,
        sourceUri: Uri
    ): Result<VideoProject> = withContext(Dispatchers.IO) {
        runCatching {
            val app = context.applicationContext
            val imageDir = File(app.filesDir, "scene_images").apply { mkdirs() }
            val audioDir = File(app.filesDir, "scene_audio").apply { mkdirs() }
            val inp = app.contentResolver.openInputStream(sourceUri)
                ?: error("Gagal membaca file cadangan.")
            var manifest: Manifest? = null
            val stagingDir = File(app.cacheDir, "backup_import_${System.currentTimeMillis()}").apply { mkdirs() }
            val staged = mutableMapOf<String, File>()
            var totalBytes = 0L

            try {
                ZipInputStream(inp).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        require(!entry.name.contains("..") && !entry.name.startsWith("/")) {
                            "Arsip cadangan tidak valid."
                        }
                        if (entry.name == "manifest.json") {
                            manifest = json.decodeFromString<Manifest>(
                                zip.readBytes().toString(Charsets.UTF_8)
                            )
                        } else if (entry.name.startsWith("assets/") && entry.name.count { it == '/' } == 1) {
                            val tmp = File(stagingDir, "asset_${staged.size}.bin")
                            val buf = ByteArray(32 * 1024)
                            FileOutputStream(tmp).use { out ->
                                while (true) {
                                    val n = zip.read(buf)
                                    if (n <= 0) break
                                    totalBytes += n
                                    require(totalBytes <= MAX_ARCHIVE_BYTES) { "Isi cadangan terlalu besar." }
                                    out.write(buf, 0, n)
                                }
                            }
                            staged[entry.name] = tmp
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }

                val m = manifest ?: error("File .gerakshorts tidak memiliki manifest proyek.")
                val extracted = mutableMapOf<String, String>()
                staged.forEach { (entryName, tmp) ->
                    val kind = m.assetKind[entryName] ?: return@forEach
                    if (kind != "image" && kind != "audio") return@forEach
                    val ext = entryName.substringAfterLast('.', "").lowercase()
                        .replace(Regex("[^a-z0-9]"), "")
                        .ifBlank { "bin" }
                    val prefix = if (kind == "image") "img_" else "aud_"
                    val dest = File(if (kind == "image") imageDir else audioDir, "${prefix}${UUID.randomUUID()}.$ext")
                    tmp.copyTo(dest, overwrite = true)
                    extracted[entryName] = dest.absolutePath
                }

                val pathMap = m.assetMap.mapValues { (_, entry) -> extracted[entry] }
                m.project.copy(
                    id = UUID.randomUUID().toString(),
                    title = "${m.project.title.take(50)} (Impor)",
                    updatedAt = System.currentTimeMillis(),
                    bgmPath = m.project.bgmPath?.let { pathMap[it] },
                    scenes = m.project.scenes.map { sc ->
                        sc.copy(
                            id = UUID.randomUUID().toString(),
                            imagePath = sc.imagePath?.let { pathMap[it] },
                            audioPath = sc.audioPath?.let { pathMap[it] }
                        )
                    }
                )
            } finally {
                stagingDir.deleteRecursively()
            }
        }
    }
}
