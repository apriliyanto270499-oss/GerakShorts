package com.gerakshorts.studio.ui

import android.app.Application
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gerakshorts.studio.data.AiScriptGenerator
import com.gerakshorts.studio.data.AppSettings
import com.gerakshorts.studio.data.ExportResolution
import com.gerakshorts.studio.data.FreeImageFetcher
import com.gerakshorts.studio.data.ProjectRepository
import com.gerakshorts.studio.data.SceneItem
import com.gerakshorts.studio.data.StarterTemplates
import com.gerakshorts.studio.data.VideoProject
import com.gerakshorts.studio.engine.AudioImportHelper
import com.gerakshorts.studio.engine.ExportProgress
import com.gerakshorts.studio.engine.ExportResult
import com.gerakshorts.studio.engine.ImportedAudio
import com.gerakshorts.studio.engine.TtsAudioSynthesizer
import com.gerakshorts.studio.engine.VideoExporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Running(val progress: ExportProgress) : ExportUiState
    data class Success(val result: ExportResult) : ExportUiState
    data class Error(val message: String) : ExportUiState
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ProjectRepository(application)

    private val _projects = MutableStateFlow<List<VideoProject>>(emptyList())
    val projects: StateFlow<List<VideoProject>> = _projects.asStateFlow()

    private val _currentProject = MutableStateFlow<VideoProject?>(null)
    val currentProject: StateFlow<VideoProject?> = _currentProject.asStateFlow()

    private val _settings = MutableStateFlow(repo.loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _isGeneratingAi = MutableStateFlow(false)
    val isGeneratingAi: StateFlow<Boolean> = _isGeneratingAi.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()

    private val _isFetchingImage = MutableStateFlow(false)
    val isFetchingImage: StateFlow<Boolean> = _isFetchingImage.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    // In-memory decoded bitmap cache for smooth 9:16 preview playback
    val bitmapCache = mutableStateMapOf<String, Bitmap>()

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveMutex = Mutex()
    private var exportJob: Job? = null
    private var saveJob: Job? = null
    private var hasUnsavedChanges = false
    private var previewTts: TextToSpeech? = null
    private var previewPlayer: MediaPlayer? = null
    private var ttsReady = false

    init {
        refreshProjects()
        initPreviewTts()
        scheduleOrphanCleanup()
    }

    private fun scheduleOrphanCleanup() {
        ioScope.launch {
            val currentKeep = buildSet {
                _currentProject.value?.let { proj ->
                    proj.bgmPath?.takeIf { it.isNotBlank() }?.let(::add)
                    proj.scenes.forEach { sc ->
                        sc.imagePath?.takeIf { it.isNotBlank() }?.let(::add)
                        sc.audioPath?.takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            }
            repo.cleanupOrphanMedia(extraKeepPaths = currentKeep)
        }
    }

    private fun initPreviewTts() {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(getApplication()) { status ->
            val active = previewTts
            if (status == TextToSpeech.SUCCESS && active != null && active === tts) {
                TtsAudioSynthesizer.applyBestLanguageAndVoice(active)
                ttsReady = true
            }
        }
        previewTts = tts
    }

    /** Synthesizes (or retrieves cached) WAV file for smooth MediaPlayer TTS preview. */
    suspend fun prepareTtsPreviewAudio(text: String, rate: Float): String? {
        return TtsAudioSynthesizer.getOrSynthesizePreviewWav(getApplication(), text, rate)
    }

    fun speakPreview(text: String, rate: Float) {
        if (!ttsReady || text.isBlank()) {
            showMessage("TTS perangkat belum siap atau teks kosong.")
            return
        }
        previewTts?.setSpeechRate(rate.coerceIn(0.75f, 1.5f))
        previewTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview_${System.currentTimeMillis()}")
    }

    /** Silent narration preview for timeline playback (no toast on missing TTS/text). */
    fun speakNarrationPreview(text: String, rate: Float) {
        if (!ttsReady || text.isBlank()) return
        previewTts?.setSpeechRate(rate.coerceIn(0.75f, 1.5f))
        previewTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "scene_${System.currentTimeMillis()}")
    }

    fun stopTtsPreview() {
        runCatching { previewTts?.stop() }
    }

    fun stopPreviewSpeech() {
        runCatching { previewTts?.stop() }
        runCatching {
            previewPlayer?.stop()
            previewPlayer?.release()
        }
        previewPlayer = null
    }

    fun playAudioPreview(path: String) {
        stopPreviewSpeech()
        runCatching {
            val player = MediaPlayer()
            // Assign before prepareAsync so the prepared callback never sees a stale reference.
            previewPlayer = player
            player.apply {
                setDataSource(path)
                setOnPreparedListener { mp ->
                    if (previewPlayer === mp) {
                        runCatching { mp.start() }
                    } else {
                        runCatching { mp.release() }
                    }
                }
                setOnCompletionListener { mp ->
                    runCatching { mp.release() }
                    if (previewPlayer === mp) previewPlayer = null
                }
                setOnErrorListener { mp, _, _ ->
                    runCatching { mp.release() }
                    if (previewPlayer === mp) previewPlayer = null
                    showMessage("Gagal memutar pratinjau audio.")
                    true
                }
                prepareAsync()
            }
        }.onFailure {
            runCatching { previewPlayer?.release() }
            previewPlayer = null
            showMessage("Gagal memutar pratinjau audio.")
        }
    }

    fun attachAudioToScene(sceneId: String, audio: ImportedAudio, fitDuration: Boolean) {
        updateProject { project ->
            project.copy(
                scenes = project.scenes.map { sc ->
                    if (sc.id == sceneId) {
                        val nextDur = if (fitDuration && audio.durationMs > 0L) {
                            (audio.durationMs + 350L).coerceIn(2000L, 15000L)
                        } else sc.durationMs
                        sc.copy(
                            audioPath = audio.path,
                            audioDurationMs = audio.durationMs,
                            durationMs = nextDur
                        )
                    } else sc
                }
            )
        }
        showMessage("Suara natural berhasil dipasang ke adegan!")
    }

    fun importAudioForScene(
        scene: SceneItem,
        uri: Uri,
        fitDuration: Boolean = true,
        onResult: (SceneItem) -> Unit
    ) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val ext = AudioImportHelper.resolveExtension(app, uri)
            val res = AudioImportHelper.importFromUri(app, uri, ext)
            res.onSuccess { audio ->
                val nextDur = if (fitDuration && audio.durationMs > 0L) {
                    (audio.durationMs + 350L).coerceIn(2000L, 15000L)
                } else scene.durationMs
                val updated = scene.copy(
                    audioPath = audio.path,
                    audioDurationMs = audio.durationMs,
                    durationMs = nextDur
                )
                onResult(updated)
                showMessage("Audio siap (${String.format("%.1fs", audio.durationMs / 1000.0)}). Ketuk Simpan untuk menerapkan.")
            }.onFailure { err ->
                showMessage(err.message ?: "Gagal memuat file audio.")
            }
        }
    }

    fun removeAudioFromScene(scene: SceneItem, onResult: (SceneItem) -> Unit) {
        stopPreviewSpeech()
        val updated = scene.copy(audioPath = null, audioDurationMs = 0L)
        onResult(updated)
        showMessage("Audio kustom dihapus dari draf. Ketuk Simpan untuk menerapkan.")
    }

    fun attachBgm(audio: ImportedAudio) {
        updateProject { it.copy(bgmPath = audio.path) }
        showMessage("Musik latar (BGM) terpasang!")
    }

    fun importBgmFromUri(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val ext = AudioImportHelper.resolveExtension(app, uri)
            val res = AudioImportHelper.importFromUri(app, uri, ext)
            res.onSuccess { attachBgm(it) }
                .onFailure { err -> showMessage(err.message ?: "Gagal memuat musik latar.") }
        }
    }

    fun removeBgm() {
        stopPreviewSpeech()
        updateProject { it.copy(bgmPath = null) }
        showMessage("Musik latar dihapus.")
    }

    fun refreshProjects() {
        _projects.value = repo.listProjects()
    }

    fun openProject(project: VideoProject) {
        _currentProject.value = project
        preloadProjectBitmaps(project)
    }

    fun createNewProject(): VideoProject {
        val created = repo.saveProject(StarterTemplates.emptyProject())
        refreshProjects()
        openProject(created)
        return created
    }

    fun createFromTemplate(template: VideoProject): VideoProject {
        val cloned = template.copy(
            id = UUID.randomUUID().toString(),
            speechRate = _settings.value.defaultSpeechRate,
            scenes = template.scenes.map { it.copy(id = UUID.randomUUID().toString()) }
        )
        val saved = repo.saveProject(cloned)
        refreshProjects()
        openProject(saved)
        return saved
    }

    fun deleteProject(projectId: String) {
        if (_currentProject.value?.id == projectId) {
            _currentProject.value = null
            hasUnsavedChanges = false
        }
        // Cancel any debounced save so a deleted project is not recreated moments later.
        saveJob?.cancel()
        saveJob = null
        ioScope.launch {
            saveMutex.withLock {
                repo.deleteProject(projectId)
            }
            val list = repo.listProjects()
            withContext(Dispatchers.Main) {
                _projects.value = list
            }
            scheduleOrphanCleanup()
        }
    }

    fun updateProject(
        saveImmediately: Boolean = true,
        transform: (VideoProject) -> VideoProject
    ) {
        val cur = _currentProject.value ?: return
        val updated = transform(cur).copy(updatedAt = System.currentTimeMillis())
        _currentProject.value = updated

        if (saveImmediately) {
            saveJob?.cancel()
            hasUnsavedChanges = false
            persistProjectAsync(updated)
        } else {
            hasUnsavedChanges = true
            saveJob?.cancel()
            saveJob = ioScope.launch {
                delay(350L)
                saveMutex.withLock {
                    // Re-read inside the lock so a newer immediate save cannot be overwritten.
                    val latest = _currentProject.value ?: return@launch
                    if (latest.id != updated.id) return@launch
                    repo.saveProject(latest)
                }
                hasUnsavedChanges = false
                val list = repo.listProjects()
                withContext(Dispatchers.Main) {
                    _projects.value = list
                }
            }
        }
    }

    private fun persistProjectAsync(project: VideoProject) {
        ioScope.launch {
            saveMutex.withLock {
                repo.saveProject(project)
            }
            val list = repo.listProjects()
            withContext(Dispatchers.Main) {
                _projects.value = list
            }
        }
    }

    fun flushPendingSave() {
        if (!hasUnsavedChanges) return
        saveJob?.cancel()
        val latest = _currentProject.value ?: return
        hasUnsavedChanges = false
        persistProjectAsync(latest)
    }

    fun updateScene(updated: SceneItem) {
        updateProject { project ->
            project.copy(scenes = project.scenes.map { if (it.id == updated.id) updated else it })
        }
        updated.imagePath?.let { ensureBitmapLoaded(it) }
    }

    fun addScene(scene: SceneItem = SceneItem()) {
        updateProject { project ->
            project.copy(scenes = project.scenes + scene)
        }
    }

    fun duplicateScene(scene: SceneItem) {
        updateProject { project ->
            val idx = project.scenes.indexOfFirst { it.id == scene.id }
            val copy = scene.copy(id = UUID.randomUUID().toString())
            val list = project.scenes.toMutableList()
            if (idx >= 0) list.add(idx + 1, copy) else list.add(copy)
            project.copy(scenes = list)
        }
    }

    fun deleteScene(sceneId: String) {
        updateProject { project ->
            if (project.scenes.size <= 1) {
                showMessage("Minimal harus ada 1 adegan.")
                project
            } else {
                project.copy(scenes = project.scenes.filterNot { it.id == sceneId })
            }
        }
    }

    fun moveScene(sceneId: String, direction: Int) {
        updateProject { project ->
            val list = project.scenes.toMutableList()
            val idx = list.indexOfFirst { it.id == sceneId }
            val target = idx + direction
            if (idx in list.indices && target in list.indices) {
                val item = list.removeAt(idx)
                list.add(target, item)
                project.copy(scenes = list)
            } else project
        }
    }

    fun importImageForScene(scene: SceneItem, uri: Uri, onResult: (SceneItem) -> Unit) {
        viewModelScope.launch {
            _isFetchingImage.value = true
            val res = FreeImageFetcher.importFromGallery(getApplication(), uri)
            _isFetchingImage.value = false
            res.onSuccess { path ->
                ensureBitmapLoaded(path)
                val updated = scene.copy(imagePath = path)
                onResult(updated)
                showMessage("Gambar siap! Ketuk Simpan untuk menerapkan ke adegan.")
            }.onFailure { err ->
                showMessage(err.message ?: "Gagal memuat gambar.")
            }
        }
    }

    fun fetchFreeAiImageForScene(scene: SceneItem, prompt: String, onResult: (SceneItem) -> Unit) {
        viewModelScope.launch {
            _isFetchingImage.value = true
            val res = FreeImageFetcher.fetchFreeAiImage(getApplication(), prompt)
            _isFetchingImage.value = false
            res.onSuccess { path ->
                ensureBitmapLoaded(path)
                val updated = scene.copy(imagePath = path, visualPrompt = prompt)
                onResult(updated)
                showMessage("Gambar AI siap! Ketuk Simpan untuk menerapkan ke adegan.")
            }.onFailure { err ->
                showMessage(err.message ?: "Gagal membuat gambar AI.")
            }
        }
    }

    fun generateWithAi(
        topic: String,
        style: String,
        sceneCount: Int,
        onCreated: (VideoProject) -> Unit
    ) {
        viewModelScope.launch {
            _isGeneratingAi.value = true
            _aiError.value = null
            val result = AiScriptGenerator.generateProject(
                settings = _settings.value,
                topic = topic,
                contentStyle = style,
                sceneCount = sceneCount
            )
            _isGeneratingAi.value = false
            result.onSuccess { project ->
                val saved = repo.saveProject(project)
                refreshProjects()
                openProject(saved)
                onCreated(saved)
                showMessage("Skrip & ${saved.scenes.size} adegan berhasil dibuat!")
            }.onFailure { err ->
                _aiError.value = err.message ?: "Gagal menghasilkan skrip AI."
            }
        }
    }

    fun clearAiError() {
        _aiError.value = null
    }

    fun saveSettings(newSettings: AppSettings) {
        repo.saveSettings(newSettings)
        _settings.value = repo.loadSettings()
        showMessage("Pengaturan tersimpan.")
    }

    fun startExport(resolution: ExportResolution, includeAudio: Boolean) {
        flushPendingSave()
        val project = _currentProject.value ?: return
        stopPreviewSpeech()
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _exportState.value = ExportUiState.Running(ExportProgress(0f, "Memulai ekspor video…"))
            val result = VideoExporter.exportToGallery(
                context = getApplication(),
                project = project,
                resolution = resolution,
                includeAudio = includeAudio,
                onProgress = { prog ->
                    if (isActive) _exportState.value = ExportUiState.Running(prog)
                }
            )
            if (!isActive) return@launch
            result.onSuccess { info ->
                _exportState.value = ExportUiState.Success(info)
            }.onFailure { err ->
                val msg = if (err is kotlinx.coroutines.CancellationException) {
                    "Ekspor dibatalkan."
                } else {
                    err.message ?: "Terjadi kesalahan saat mengekspor video."
                }
                _exportState.value = ExportUiState.Error(msg)
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _exportState.value = ExportUiState.Idle
    }

    fun resetExportState() {
        _exportState.value = ExportUiState.Idle
    }

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    fun consumeMessage() {
        _toastMessage.value = null
    }

    private fun preloadProjectBitmaps(project: VideoProject) {
        project.scenes.mapNotNull { it.imagePath }.distinct().forEach { path ->
            ensureBitmapLoaded(path)
        }
    }

    private fun ensureBitmapLoaded(path: String) {
        if (bitmapCache.containsKey(path)) return
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                FreeImageFetcher.loadBitmap(path, 720, 1280)
            }
            if (bmp != null) {
                bitmapCache[path] = bmp
            }
        }
    }

    override fun onCleared() {
        // Flush any debounced edit synchronously so it cannot be lost when the ViewModel dies.
        val unsaved = if (hasUnsavedChanges) _currentProject.value else null
        hasUnsavedChanges = false
        saveJob?.cancel()
        if (unsaved != null) {
            runCatching { repo.saveProject(unsaved) }
        }
        super.onCleared()
        exportJob?.cancel()
        stopPreviewSpeech()
        ttsReady = false
        val tts = previewTts
        previewTts = null
        runCatching { tts?.shutdown() }
        bitmapCache.values.forEach { if (!it.isRecycled) it.recycle() }
        bitmapCache.clear()
    }
}
