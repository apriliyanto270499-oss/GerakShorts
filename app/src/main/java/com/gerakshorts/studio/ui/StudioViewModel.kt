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
import com.gerakshorts.studio.data.ErrorLog
import com.gerakshorts.studio.data.ExportResolution
import com.gerakshorts.studio.data.FreeImageFetcher
import com.gerakshorts.studio.data.ProjectBackupManager
import com.gerakshorts.studio.data.ProjectRepository
import com.gerakshorts.studio.data.SceneItem
import com.gerakshorts.studio.data.StarterTemplates
import com.gerakshorts.studio.data.SubtitleImportHelper
import com.gerakshorts.studio.data.UserPreset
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

sealed interface CoverExportState {
    data object Idle : CoverExportState
    data class Success(val uri: Uri) : CoverExportState
    data class Error(val message: String) : CoverExportState
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val MAX_CACHED_BITMAPS = 6
        private const val MAX_HISTORY = 40
    }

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

    private val _coverState = MutableStateFlow<CoverExportState>(CoverExportState.Idle)
    val coverState: StateFlow<CoverExportState> = _coverState.asStateFlow()

    private val _presets = MutableStateFlow<List<UserPreset>>(repo.listPresets())
    val presets: StateFlow<List<UserPreset>> = _presets.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    /** Bounded decoded bitmap cache for smooth preview without unbounded heap growth. */
    val bitmapCache = mutableStateMapOf<String, Bitmap>()

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveMutex = Mutex()
    private var exportJob: Job? = null
    private var saveJob: Job? = null
    private var hasUnsavedChanges = false
    private val undoStack = ArrayDeque<VideoProject>()
    private val redoStack = ArrayDeque<VideoProject>()
    private var lastHistoryMs = 0L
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
        clearHistory()
        clearBitmapCache()
        _currentProject.value = project
        preloadProjectBitmaps(project)
    }

    private fun clearHistory() {
        undoStack.clear()
        redoStack.clear()
        lastHistoryMs = 0L
        _canUndo.value = false
        _canRedo.value = false
    }

    private fun clearBitmapCache() {
        synchronized(bitmapCache) {
            bitmapCache.values.forEach { if (!it.isRecycled) it.recycle() }
            bitmapCache.clear()
        }
    }

    fun undo() {
        val previous = if (undoStack.isNotEmpty()) undoStack.removeLast() else return
        val current = _currentProject.value ?: return
        redoStack.addLast(current)
        _currentProject.value = previous.copy(updatedAt = System.currentTimeMillis())
        refreshHistoryFlags()
        persistProjectAsync(_currentProject.value!!)
        preloadProjectBitmaps(previous)
    }

    fun redo() {
        val next = if (redoStack.isNotEmpty()) redoStack.removeLast() else return
        val current = _currentProject.value ?: return
        undoStack.addLast(current)
        _currentProject.value = next.copy(updatedAt = System.currentTimeMillis())
        refreshHistoryFlags()
        persistProjectAsync(_currentProject.value!!)
        preloadProjectBitmaps(next)
    }

    private fun refreshHistoryFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun applySettingsDefaults(project: VideoProject): VideoProject {
        val s = _settings.value
        return project.copy(
            speechRate = s.defaultSpeechRate,
            exportFps = s.defaultExportFps,
            exportBitrateScale = s.defaultBitrateScale
        )
    }

    fun createNewProject(): VideoProject {
        val created = repo.saveProject(applySettingsDefaults(StarterTemplates.emptyProject()))
        refreshProjects()
        openProject(created)
        return created
    }

    fun createFromTemplate(template: VideoProject): VideoProject {
        val cloned = applySettingsDefaults(template).copy(
            id = UUID.randomUUID().toString(),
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
            clearBitmapCache()
            clearHistory()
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
        if (updated != cur) {
            val now = System.currentTimeMillis()
            val textOnly = cur.copy(
                updatedAt = 0L,
                title = "",
                watermarkText = "",
                scenes = cur.scenes.map { it.copy(narration = "", visualPrompt = "") }
            ) == updated.copy(
                updatedAt = 0L,
                title = "",
                watermarkText = "",
                scenes = updated.scenes.map { it.copy(narration = "", visualPrompt = "") }
            )
            val coalesce = textOnly && now - lastHistoryMs < 650L &&
                cur.scenes.size == updated.scenes.size
            if (!coalesce) {
                undoStack.addLast(cur)
                if (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
                redoStack.clear()
            }
            lastHistoryMs = now
            refreshHistoryFlags()
        }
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
                val saved = repo.saveProject(applySettingsDefaults(project))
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
            ErrorLog.record("Export", "Start ${project.title} (${resolution.name}, ${project.exportFps.value}fps)")
            val result = VideoExporter.exportToGallery(
                context = getApplication(),
                project = project,
                resolution = resolution,
                includeAudio = includeAudio,
                fps = project.exportFps.value,
                bitrateScale = project.exportBitrateScale,
                onProgress = { prog ->
                    if (isActive) _exportState.value = ExportUiState.Running(prog)
                }
            )
            if (!isActive) return@launch
            result.onSuccess { info ->
                _exportState.value = ExportUiState.Success(info)
                ErrorLog.record("Export", "Success: ${info.displayName}")
            }.onFailure { err ->
                val msg = if (err is kotlinx.coroutines.CancellationException) {
                    "Ekspor dibatalkan."
                } else {
                    ErrorLog.error("Export", err)
                    err.message ?: "Terjadi kesalahan saat mengekspor video."
                }
                _exportState.value = ExportUiState.Error(msg)
            }
        }
    }

    fun exportCover(resolution: ExportResolution) {
        val project = _currentProject.value ?: return
        viewModelScope.launch {
            _coverState.value = CoverExportState.Idle
            VideoExporter.exportCoverImage(getApplication(), project, resolution)
                .onSuccess { uri -> _coverState.value = CoverExportState.Success(uri) }
                .onFailure { err ->
                    ErrorLog.error("Cover", err)
                    _coverState.value = CoverExportState.Error(err.message ?: "Gagal mengekspor sampul.")
                }
        }
    }

    fun resetCoverState() {
        _coverState.value = CoverExportState.Idle
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _exportState.value = ExportUiState.Idle
    }

    fun resetExportState() {
        _exportState.value = ExportUiState.Idle
    }

    fun savePreset(name: String) {
        val project = _currentProject.value ?: return
        val preset = UserPreset.fromProject(project, name)
        _presets.value = repo.savePreset(preset)
        showMessage("Preset \"${preset.name}\" tersimpan.")
    }

    fun applyPreset(preset: UserPreset) {
        updateProject { preset.applyTo(it) }
        showMessage("Preset \"${preset.name}\" diterapkan.")
    }

    fun applyPresetToProject(preset: UserPreset, project: VideoProject) {
        if (_currentProject.value?.id != project.id) openProject(project)
        applyPreset(preset)
    }

    fun deletePreset(presetId: String) {
        _presets.value = repo.deletePreset(presetId)
        showMessage("Preset dihapus.")
    }

    fun exportBackup(uri: Uri, project: VideoProject? = null) {
        val target = project ?: _currentProject.value ?: return
        if (target.id == _currentProject.value?.id) flushPendingSave()
        viewModelScope.launch {
            ErrorLog.record("Backup", "Export ${target.title}")
            ProjectBackupManager.exportProject(getApplication(), target, uri)
                .onSuccess { showMessage("Cadangan .gerakshorts berhasil dibuat.") }
                .onFailure { err ->
                    ErrorLog.error("Backup", err)
                    showMessage(err.message ?: "Gagal membuat cadangan.")
                }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            ErrorLog.record("Backup", "Import dari Uri")
            ProjectBackupManager.importProject(getApplication(), uri)
                .onSuccess { restored ->
                    val saved = repo.saveProject(restored)
                    refreshProjects()
                    openProject(saved)
                    showMessage("Proyek \"${saved.title}\" berhasil dipulihkan.")
                }
                .onFailure { err ->
                    ErrorLog.error("Backup", err)
                    showMessage(err.message ?: "Gagal memulihkan cadangan.")
                }
        }
    }

    /** Imports SRT/WebVTT cues and maps them onto the project's scene narrations. */
    fun importSubtitles(raw: String) {
        val cues = SubtitleImportHelper.parseSrtOrVtt(raw)
        if (cues.isEmpty()) {
            showMessage("Tidak ada subtitle SRT/VTT yang terbaca.")
            return
        }
        updateProject { SubtitleImportHelper.applyCuesToProject(it, cues) }
        showMessage("${cues.size} subtitle berhasil diterapkan ke adegan.")
    }

    /** Transcribes a scene's audio with Groq Whisper and distributes sentences across scenes. */
    fun transcribeSceneAudio(scene: SceneItem, onDone: (Boolean) -> Unit = {}) {
        val key = _settings.value.groqApiKey
        val path = scene.audioPath
        if (key.isBlank()) {
            showMessage("Isi API Key Groq di Pengaturan untuk transkrip audio.")
            onDone(false)
            return
        }
        if (path.isNullOrBlank()) {
            showMessage("Adegan ini belum memiliki file audio.")
            onDone(false)
            return
        }
        viewModelScope.launch {
            _isGeneratingAi.value = true
            ErrorLog.record("Whisper", "Transcribe scene ${scene.id}")
            val result = AiScriptGenerator.transcribeAudio(key, path)
            _isGeneratingAi.value = false
            result.onSuccess { text ->
                val sentences = SubtitleImportHelper.splitNarrationSentences(text)
                if (sentences.isEmpty()) {
                    showMessage("Transkrip kosong.")
                    onDone(false)
                    return@onSuccess
                }
                updateProject { project ->
                    val startIdx = project.scenes.indexOfFirst { it.id == scene.id }.coerceAtLeast(0)
                    project.copy(
                        scenes = project.scenes.mapIndexed { idx, sc ->
                            val sentence = sentences.getOrNull(idx - startIdx)
                            if (idx >= startIdx && !sentence.isNullOrBlank()) {
                                sc.copy(narration = sentence)
                            } else sc
                        }
                    )
                }
                showMessage("Transkrip berhasil diterapkan (${sentences.size} bagian).")
                onDone(true)
            }.onFailure { err ->
                ErrorLog.error("Whisper", err)
                showMessage(err.message ?: "Gagal mentranskripsi audio.")
                onDone(false)
            }
        }
    }

    fun errorReportText(): String = ErrorLog.formatReport(getApplication(), includeHistory = true)

    fun clearErrorLog() = ErrorLog.clear()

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
                val edge = _settings.value.previewQuality.bitmapMaxEdge
                val width = (edge * 9 / 16).coerceAtLeast(240)
                FreeImageFetcher.loadBitmap(path, width, edge)
            }
            if (bmp != null) {
                synchronized(bitmapCache) {
                    bitmapCache[path] = bmp
                    while (bitmapCache.size > MAX_CACHED_BITMAPS) {
                        val protected = _currentProject.value?.scenes
                            ?.mapNotNull { it.imagePath }?.toSet().orEmpty()
                        val victim = bitmapCache.keys.firstOrNull { it !in protected }
                            ?: bitmapCache.keys.first()
                        bitmapCache.remove(victim)?.takeIf { !it.isRecycled }?.recycle()
                    }
                }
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
        clearBitmapCache()
        clearHistory()
    }
}
