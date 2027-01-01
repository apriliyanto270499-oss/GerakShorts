package com.gerakshorts.studio.ui.screens

import android.graphics.Bitmap
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.PreviewQuality
import com.gerakshorts.studio.data.SceneItem
import com.gerakshorts.studio.data.SceneMode
import com.gerakshorts.studio.data.SubtitleFont
import com.gerakshorts.studio.data.SubtitlePosition
import com.gerakshorts.studio.data.SubtitleStyle
import com.gerakshorts.studio.data.UserPreset
import com.gerakshorts.studio.data.VideoProject
import com.gerakshorts.studio.engine.AudioImportHelper
import com.gerakshorts.studio.ui.components.SceneEditorSheet
import com.gerakshorts.studio.ui.components.VideoPreviewCard
import com.gerakshorts.studio.ui.components.formatSec
import com.gerakshorts.studio.ui.theme.StudioBg
import com.gerakshorts.studio.ui.theme.StudioBorder
import com.gerakshorts.studio.ui.theme.StudioCyan
import com.gerakshorts.studio.ui.theme.StudioGreen
import com.gerakshorts.studio.ui.theme.StudioRed
import com.gerakshorts.studio.ui.theme.StudioSurface
import com.gerakshorts.studio.ui.theme.StudioTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    project: VideoProject,
    bitmapCache: Map<String, Bitmap>,
    previewQuality: PreviewQuality,
    canUndo: Boolean,
    canRedo: Boolean,
    presets: List<UserPreset>,
    isFetchingImage: Boolean,
    isPausedExternally: Boolean,
    onBack: () -> Unit,
    onOpenExport: () -> Unit,
    onUpdateProject: (saveImmediately: Boolean, transform: (VideoProject) -> VideoProject) -> Unit,
    onUpdateScene: (SceneItem) -> Unit,
    onAddScene: (SceneItem) -> Unit,
    onDuplicateScene: (SceneItem) -> Unit,
    onDeleteScene: (String) -> Unit,
    onMoveScene: (String, Int) -> Unit,
    onPickGalleryImage: (SceneItem, android.net.Uri, (SceneItem) -> Unit) -> Unit,
    onGenerateFreeImage: (SceneItem, String, (SceneItem) -> Unit) -> Unit,
    onPickSceneAudio: (SceneItem, android.net.Uri, (SceneItem) -> Unit) -> Unit,
    onOpenSpeechmaBrowser: (SceneItem?) -> Unit,
    onRemoveSceneAudio: (SceneItem, (SceneItem) -> Unit) -> Unit,
    onPickBgmUri: (android.net.Uri) -> Unit,
    onRemoveBgm: () -> Unit,
    onPreviewAudio: (String) -> Unit,
    onPrepareTtsPreview: suspend (String, Float) -> String?,
    onStopSpeech: () -> Unit,
    onTestVoice: (String, Float) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (UserPreset) -> Unit,
    onImportSubtitles: (String) -> Unit,
    onTranscribeAudio: (SceneItem, (Boolean) -> Unit) -> Unit
) {
    var currentTimeMs by remember(project.id) { mutableLongStateOf(0L) }
    var loopEpoch by remember(project.id) { mutableIntStateOf(0) }
    var isPlaying by remember(project.id) { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var showSafeZone by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingSceneId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteSceneId by remember { mutableStateOf<String?>(null) }
    var presetName by remember { mutableStateOf("") }
    var showOnboarding by remember(project.id) {
        mutableStateOf(project.scenes.all { it.imagePath.isNullOrBlank() && it.audioPath.isNullOrBlank() } &&
            project.subtitleStyle == SubtitleStyle.KARAOKE_YELLOW && project.title == "Shorts Baru")
    }

    val listState = rememberLazyListState()
    val context = LocalContext.current
    var showImportError by remember { mutableStateOf<String?>(null) }

    val bgmPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickBgmUri(uri)
    }
    val srtPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()
            if (raw != null) onImportSubtitles(raw) else showImportError = "Gagal membaca file subtitle."
        }
    }

    val totalMs = project.totalDurationMs.coerceAtLeast(1000L)
    val bounds = project.sceneBounds()
    val activeSceneIndex = bounds.indexOfFirst { (_, start, end) ->
        currentTimeMs in start until end
    }.let { if (it == -1) bounds.lastIndex.coerceAtLeast(0) else it }
    val activeBound = bounds.getOrNull(activeSceneIndex)
    val activeScene = activeBound?.first
    val activeSceneLocalMs = activeBound?.let { (currentTimeMs - it.second).coerceAtLeast(0L) } ?: 0L

    val editingScene = editingSceneId?.let { id -> project.scenes.firstOrNull { it.id == id } }
    val pendingDeleteScene = pendingDeleteSceneId?.let { id -> project.scenes.firstOrNull { it.id == id } }

    // Automatically pause playback when a sheet/dialog is open or screen is paused externally
    val effectivePlaying = isPlaying && !isPausedExternally && editingScene == null && pendingDeleteScene == null

    // Responsive preview height (adapts to compact phones & IME keyboard)
    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val isKeyboardOpen = WindowInsets.ime.getBottom(density) > 0
    val targetPreviewHeight = when {
        isKeyboardOpen -> 136.dp
        screenHeightDp < 700 -> 218.dp
        screenHeightDp < 800 -> 252.dp
        else -> 286.dp
    }
    val animatedPreviewHeight by animateDpAsState(targetValue = targetPreviewHeight, label = "previewHeight")

    // Frame animation loop
    LaunchedEffect(effectivePlaying, totalMs) {
        if (!effectivePlaying) return@LaunchedEffect
        var lastNanos = 0L
        while (effectivePlaying) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaMs = ((frameNanos - lastNanos) / 1_000_000L).coerceIn(0L, 120L)
                    val next = currentTimeMs + deltaMs
                    if (next >= totalMs) {
                        currentTimeMs = next % totalMs
                        loopEpoch++
                    } else {
                        currentTimeMs = next
                    }
                }
                lastNanos = frameNanos
            }
        }
    }

    // --- Synchronized Preview Audio (Scene MP3 OR cached TTS WAV + Looped BGM) ---
    var scenePlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var loadedSceneAudioPath by remember { mutableStateOf<String?>(null) }
    var cachedTtsPath by remember { mutableStateOf<String?>(null) }
    var cachedTtsKey by remember { mutableStateOf<String?>(null) }
    var bgmPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var loadedBgmPath by remember { mutableStateOf<String?>(null) }

    val activeAudioPath = activeScene?.audioPath
    val activeNarration = activeScene?.narration.orEmpty()
    val wantsTtsForScene = project.includeVoiceover &&
        activeAudioPath.isNullOrBlank() &&
        activeNarration.isNotBlank()
    val desiredTtsKey = if (wantsTtsForScene) {
        "${"%.2f".format(project.speechRate)}|${activeNarration.trim()}"
    } else null

    // Pre-synthesize scene TTS into a cached WAV so playback uses MediaPlayer without stuttering
    LaunchedEffect(desiredTtsKey, isMuted) {
        if (desiredTtsKey == null) {
            cachedTtsPath = null
            cachedTtsKey = null
            return@LaunchedEffect
        }
        if (cachedTtsKey == desiredTtsKey && !cachedTtsPath.isNullOrBlank()) return@LaunchedEffect
        if (isMuted) return@LaunchedEffect
        cachedTtsPath = null
        cachedTtsKey = desiredTtsKey
        val wavPath = onPrepareTtsPreview(activeNarration, project.speechRate)
        if (isActive && cachedTtsKey == desiredTtsKey) {
            cachedTtsPath = wavPath
        }
    }

    // Active playback file: custom MP3/Speechma takes priority, otherwise cached TTS WAV
    val resolvedSceneAudioPath = activeAudioPath?.takeIf { it.isNotBlank() } ?: cachedTtsPath

    // Load/switch active scene audio off the main thread
    LaunchedEffect(resolvedSceneAudioPath) {
        if (loadedSceneAudioPath == resolvedSceneAudioPath) return@LaunchedEffect
        runCatching {
            scenePlayer?.stop()
            scenePlayer?.release()
        }
        scenePlayer = null
        loadedSceneAudioPath = resolvedSceneAudioPath

        if (!resolvedSceneAudioPath.isNullOrBlank()) {
            val mp = withContext(Dispatchers.IO) {
                runCatching {
                    MediaPlayer().apply {
                        setDataSource(resolvedSceneAudioPath)
                        prepare()
                    }
                }.getOrNull()
            }
            if (!isActive) {
                runCatching { mp?.release() }
                return@LaunchedEffect
            }
            scenePlayer = mp
            if (mp != null) {
                runCatching {
                    val targetPos = activeSceneLocalMs.toInt().coerceIn(0, (mp.duration - 50).coerceAtLeast(0))
                    mp.seekTo(targetPos)
                    mp.setVolume(if (isMuted) 0f else 1f, if (isMuted) 0f else 1f)
                    if (effectivePlaying && !isMuted && targetPos < mp.duration - 50) {
                        mp.start()
                    }
                }
            }
        }
    }

    // Restart audio cleanly ONLY on timeline loop or consecutive scenes sharing the same audio path
    LaunchedEffect(activeSceneIndex, loopEpoch) {
        val mp = scenePlayer ?: return@LaunchedEffect
        if (loadedSceneAudioPath != resolvedSceneAudioPath) return@LaunchedEffect
        if (!effectivePlaying || isMuted) return@LaunchedEffect
        runCatching {
            val targetPos = activeSceneLocalMs.toInt().coerceIn(0, (mp.duration - 50).coerceAtLeast(0))
            mp.seekTo(targetPos)
            if (targetPos < mp.duration - 80 && !mp.isPlaying) {
                mp.start()
            }
        }
    }

    // Sync scene audio play/pause & mute
    LaunchedEffect(effectivePlaying, isMuted, scenePlayer) {
        val mp = scenePlayer ?: return@LaunchedEffect
        runCatching {
            mp.setVolume(if (isMuted) 0f else 1f, if (isMuted) 0f else 1f)
            if (effectivePlaying && !isMuted) {
                val targetPos = activeSceneLocalMs.toInt().coerceIn(0, (mp.duration - 50).coerceAtLeast(0))
                if (abs(mp.currentPosition - targetPos) > 450) {
                    mp.seekTo(targetPos)
                }
                if (!mp.isPlaying && targetPos < mp.duration - 80) mp.start()
            } else if (mp.isPlaying) {
                mp.pause()
            }
        }
    }

    // Load/switch looped BGM off the main thread
    LaunchedEffect(project.bgmPath) {
        if (loadedBgmPath == project.bgmPath) return@LaunchedEffect
        runCatching {
            bgmPlayer?.stop()
            bgmPlayer?.release()
        }
        bgmPlayer = null
        loadedBgmPath = project.bgmPath

        val path = project.bgmPath
        if (!path.isNullOrBlank()) {
            val mp = withContext(Dispatchers.IO) {
                runCatching {
                    MediaPlayer().apply {
                        setDataSource(path)
                        isLooping = true
                        prepare()
                    }
                }.getOrNull()
            }
            if (!isActive) {
                runCatching { mp?.release() }
                return@LaunchedEffect
            }
            bgmPlayer = mp
            if (mp != null && effectivePlaying && !isMuted) {
                runCatching {
                    val hasVoice = !activeAudioPath.isNullOrBlank() || (project.includeVoiceover && activeNarration.isNotBlank())
                    val ducked = if (hasVoice) 0.65f else 1f
                    val vol = project.bgmVolume.coerceIn(0f, 1f) * ducked
                    mp.setVolume(vol, vol)
                    mp.start()
                }
            }
        }
    }

    // Sync BGM play/pause, mute & voice ducking volume
    val hasNarrationVoice = !activeAudioPath.isNullOrBlank() || (project.includeVoiceover && activeNarration.isNotBlank())
    LaunchedEffect(effectivePlaying, isMuted, project.bgmVolume, hasNarrationVoice, bgmPlayer) {
        val mp = bgmPlayer ?: return@LaunchedEffect
        runCatching {
            val ducked = if (hasNarrationVoice) 0.65f else 1f
            val vol = if (isMuted) 0f else (project.bgmVolume.coerceIn(0f, 1f) * ducked)
            mp.setVolume(vol, vol)
            if (effectivePlaying && !isMuted) {
                if (!mp.isPlaying) mp.start()
            } else if (mp.isPlaying) {
                mp.pause()
            }
        }
    }

    // Stop any one-off TTS/audio preview when starting timeline playback or muting,
    // so a test utterance cannot overlap with the synchronized scene audio.
    LaunchedEffect(effectivePlaying, isMuted) {
        if (effectivePlaying || isMuted) {
            onStopSpeech()
        }
    }

    // Release preview players when leaving EditorScreen
    DisposableEffect(Unit) {
        onDispose {
            onStopSpeech()
            runCatching {
                scenePlayer?.stop()
                scenePlayer?.release()
            }
            scenePlayer = null
            runCatching {
                bgmPlayer?.stop()
                bgmPlayer?.release()
            }
            bgmPlayer = null
        }
    }

    val seekTo: (Long) -> Unit = { targetMs ->
        val clamped = targetMs.coerceIn(0L, totalMs)
        currentTimeMs = clamped
        val targetBound = bounds.firstOrNull { clamped in it.second until it.third } ?: bounds.lastOrNull()
        val local = targetBound?.let { (clamped - it.second).coerceAtLeast(0L) } ?: 0L
        // TTS has no seek support; scene-change is handled by LaunchedEffect.
        // Avoid restarting TTS on every slider tick.
        scenePlayer?.let { mp ->
            val targetPath = targetBound?.first?.audioPath?.takeIf { it.isNotBlank() } ?: cachedTtsPath
            if (targetPath != null && targetPath == loadedSceneAudioPath) {
                runCatching { mp.seekTo(local.toInt().coerceIn(0, (mp.duration - 50).coerceAtLeast(0))) }
            }
        }
        bgmPlayer?.let { mp ->
            runCatching {
                if (mp.duration > 0) mp.seekTo((clamped % mp.duration).toInt())
            }
        }
    }

    Scaffold(
        containerColor = StudioBg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                    }
                },
                title = {
                    Column {
                        Text(
                            project.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${project.scenes.size} adegan • ${formatSec(totalMs)} • 9:16",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onUndo, enabled = canUndo) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Urungkan (Undo)")
                    }
                    IconButton(onClick = onRedo, enabled = canRedo) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Ulangi (Redo)")
                    }
                    Button(
                        onClick = onOpenExport,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ekspor")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioBg)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Live 9:16 Canvas preview (responsive height + mute toggle)
            VideoPreviewCard(
                project = project,
                currentTimeMs = currentTimeMs,
                isPlaying = effectivePlaying,
                isMuted = isMuted,
                showSafeZone = showSafeZone,
                previewHeight = animatedPreviewHeight,
                previewQuality = previewQuality,
                bitmapCache = bitmapCache,
                onTogglePlay = { isPlaying = !isPlaying },
                onRestart = {
                    seekTo(0L)
                    loopEpoch++
                },
                onSeek = seekTo,
                onToggleMute = { isMuted = !isMuted },
                onToggleSafeZone = { showSafeZone = !showSafeZone },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )

            // First-time / empty-project onboarding
            if (showOnboarding) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioSurface)
                        .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Panduan Cepat Membuat Shorts", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "1. Ketuk kartu adegan untuk mengisi teks, memilih foto/gambar AI, atau memasang MP3.\n" +
                            "2. Tab \"Subtitle & Suara\": atur font, karaoke/typewriter, BGM, SRT & transkrip Groq Whisper.\n" +
                            "3. Tekan Undo/Redo di kanan atas bila salah, lalu Ekspor MP4 ke Galeri.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary
                    )
                    TextButton(onClick = { showOnboarding = false }) {
                        Text("Mengerti, sembunyikan")
                    }
                }
            }

            // Tabs: Timeline Adegan / Subtitle & Suara
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = StudioBg,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Timeline Adegan") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Subtitle & Suara") }
                )
            }

            if (selectedTab == 0) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(project.scenes, key = { _, s -> s.id }) { index, scene ->
                        val startMs = bounds.getOrNull(index)?.second ?: 0L
                        val endMs = bounds.getOrNull(index)?.third ?: 0L
                        val isActive = index == activeSceneIndex
                        val accent = Color(scene.palette.primaryHex)
                        val hasAudio = !scene.audioPath.isNullOrBlank()

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(StudioSurface)
                                .border(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) accent else StudioBorder,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    seekTo(startMs)
                                    editingSceneId = scene.id
                                }
                                .padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (scene.mode == SceneMode.IMAGE_STORY)
                                            Icons.Rounded.Image else Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${index + 1}. ${scene.headline}",
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            "${formatSec(startMs)}–${formatSec(endMs)} • ${scene.transition.label}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StudioTextSecondary
                                        )
                                        if (hasAudio) {
                                            Text(
                                                "MP3",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = StudioGreen
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { editingSceneId = scene.id },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Edit,
                                        contentDescription = "Edit",
                                        tint = StudioCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (scene.narration.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    scene.narration,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Quick audio actions directly on card
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (hasAudio) {
                                        IconButton(
                                            onClick = {
                                                isPlaying = false
                                                scene.audioPath?.let(onPreviewAudio)
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.PlayArrow,
                                                contentDescription = "Putar audio adegan",
                                                tint = StudioGreen,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onOpenSpeechmaBrowser(scene) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Language,
                                            contentDescription = "Ambil suara di Speechma",
                                            tint = StudioCyan,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                // Reorder / duplicate / delete
                                Row {
                                    IconButton(
                                        onClick = { onMoveScene(scene.id, -1) },
                                        enabled = index > 0,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Naikkan", modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(
                                        onClick = { onMoveScene(scene.id, 1) },
                                        enabled = index < project.scenes.lastIndex,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Turunkan", modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(
                                        onClick = { onDuplicateScene(scene) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplikat", modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteSceneId = scene.id },
                                        enabled = project.scenes.size > 1,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Hapus",
                                            tint = if (project.scenes.size > 1) StudioRed else StudioTextSecondary.copy(alpha = 0.4f),
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onAddScene(
                                        SceneItem(
                                            mode = SceneMode.MOTION_GRAPHIC,
                                            headline = "Poin Baru",
                                            narration = "Tambahkan narasi singkat untuk adegan motion graphics ini."
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Motion")
                            }
                            OutlinedButton(
                                onClick = {
                                    onAddScene(
                                        SceneItem(
                                            mode = SceneMode.IMAGE_STORY,
                                            headline = "Adegan Gambar",
                                            narration = "Pilih foto atau buat gambar AI untuk menghidupkan cerita."
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Gambar")
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            } else {
                // Subtitle, Watermark & Voiceover settings tab
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = project.title,
                            onValueChange = { txt ->
                                onUpdateProject(false) { it.copy(title = txt.take(60)) }
                            },
                            label = { Text("Judul Proyek / Nama File") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Gaya Subtitle Dinamis", style = MaterialTheme.typography.titleMedium)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SubtitleStyle.entries.forEach { st ->
                                    FilterChip(
                                        selected = project.subtitleStyle == st,
                                        onClick = { onUpdateProject(true) { it.copy(subtitleStyle = st) } },
                                        label = { Text(st.label) }
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Font Subtitle", style = MaterialTheme.typography.titleMedium)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SubtitleFont.entries.forEach { font ->
                                    FilterChip(
                                        selected = project.subtitleFont == font,
                                        onClick = { onUpdateProject(true) { it.copy(subtitleFont = font) } },
                                        label = { Text(font.label) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Efek Ketik (Typewriter)", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Subtitle muncul kata demi kata mengikuti durasi adegan",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Switch(
                                    checked = project.subtitleTypewriter,
                                    onCheckedChange = { v -> onUpdateProject(true) { it.copy(subtitleTypewriter = v) } }
                                )
                            }
                        }
                    }
                    item {
                        if (showImportError != null) {
                            Text(showImportError!!, color = StudioRed, style = MaterialTheme.typography.bodySmall)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(StudioSurface)
                                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.TextFields, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Impor Subtitle & Transkrip", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "Impor file .srt / .vtt untuk mengisi narasi tiap adegan, atau transkrip audio adegan dengan Groq Whisper (butuh API Key Groq).",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { srtPicker.launch(arrayOf("text/plain", "application/x-subrip", "*/*")) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Impor SRT", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val target = activeScene ?: project.scenes.firstOrNull()
                                        if (target != null) onTranscribeAudio(target) {}
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Whisper AI", maxLines = 1)
                                }
                            }
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(StudioSurface)
                                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Preset Tampilan Saya", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = presetName,
                                    onValueChange = { presetName = it.take(32) },
                                    label = { Text("Nama preset") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        onSavePreset(presetName)
                                        presetName = ""
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Simpan")
                                }
                            }
                            if (presets.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    presets.forEach { p ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { onApplyPreset(p) },
                                            label = { Text(p.name) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Posisi Subtitle", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SubtitlePosition.entries.forEach { pos ->
                                    FilterChip(
                                        selected = project.subtitlePosition == pos,
                                        onClick = { onUpdateProject(true) { it.copy(subtitlePosition = pos) } },
                                        label = { Text(pos.label) }
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Column {
                            Text(
                                "Ukuran Subtitle: ${(project.subtitleScale * 100).toInt()}%",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Slider(
                                value = project.subtitleScale,
                                onValueChange = { v ->
                                    onUpdateProject(false) { it.copy(subtitleScale = v) }
                                },
                                valueRange = 0.8f..1.3f
                            )
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(StudioSurface)
                                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Musik Latar (BGM) & Speechma", style = MaterialTheme.typography.titleMedium)
                            }
                            if (!project.bgmPath.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "BGM terpasang (volume ${(project.bgmVolume * 100).toInt()}%)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioGreen,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            isPlaying = false
                                            project.bgmPath?.let(onPreviewAudio)
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Putar BGM", tint = StudioGreen)
                                    }
                                    IconButton(
                                        onClick = onRemoveBgm,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Hapus BGM", tint = StudioRed)
                                    }
                                }
                                Slider(
                                    value = project.bgmVolume,
                                    onValueChange = { v ->
                                        onUpdateProject(false) { it.copy(bgmVolume = v) }
                                    },
                                    valueRange = 0.05f..0.8f
                                )
                                Text(
                                    "Fade In: ${(project.bgmFadeInMs / 100).toInt() / 10.0}s • Fade Out: ${(project.bgmFadeOutMs / 100).toInt() / 10.0}s",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Slider(
                                    value = project.bgmFadeInMs.toFloat(),
                                    onValueChange = { v ->
                                        onUpdateProject(false) { it.copy(bgmFadeInMs = v.toLong()) }
                                    },
                                    valueRange = 0f..4000f
                                )
                                Slider(
                                    value = project.bgmFadeOutMs.toFloat(),
                                    onValueChange = { v ->
                                        onUpdateProject(false) { it.copy(bgmFadeOutMs = v.toLong()) }
                                    },
                                    valueRange = 0f..4000f
                                )
                            } else {
                                Text(
                                    "Opsional: tambahkan musik latar MP3/M4A/WAV agar video makin hidup.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { bgmPicker.launch(arrayOf("audio/*")) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pilih BGM", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onOpenSpeechmaBrowser(activeScene) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (activeScene != null) "Speechma #${activeSceneIndex + 1}" else "Speechma",
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("TTS Cadangan (Bawaan HP)", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Dipakai hanya untuk adegan yang belum punya MP3/Speechma",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = project.includeVoiceover,
                                onCheckedChange = { v -> onUpdateProject(true) { it.copy(includeVoiceover = v) } }
                            )
                        }
                    }
                    item {
                        Column {
                            Text(
                                "Kecepatan Suara TTS: ${String.format("%.2fx", project.speechRate)}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Slider(
                                value = project.speechRate,
                                onValueChange = { v ->
                                    onUpdateProject(false) { it.copy(speechRate = v) }
                                },
                                valueRange = 0.8f..1.4f
                            )
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Watermark Akun (Opsional)", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Tampilkan nama channel TikTok/YT kamu",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = project.showWatermark,
                                onCheckedChange = { v -> onUpdateProject(true) { it.copy(showWatermark = v) } }
                            )
                        }
                    }
                    if (project.showWatermark) {
                        item {
                            OutlinedTextField(
                                value = project.watermarkText,
                                onValueChange = { txt ->
                                    onUpdateProject(false) { it.copy(watermarkText = txt.take(30)) }
                                },
                                label = { Text("Teks Watermark (mis. @namakamu)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }

    // Delete confirmation dialog
    pendingDeleteScene?.let { sc ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSceneId = null },
            title = { Text("Hapus Adegan?") },
            text = {
                Text(
                    "Adegan \"${sc.headline}\" akan dihapus dari timeline.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteScene(sc.id)
                        pendingDeleteSceneId = null
                    }
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSceneId = null }) {
                    Text("Batal")
                }
            }
        )
    }

    editingScene?.let { target ->
        SceneEditorSheet(
            scene = target,
            isFetchingImage = isFetchingImage,
            onDismiss = { editingSceneId = null },
            onSave = { updated -> onUpdateScene(updated) },
            onPickGalleryImage = onPickGalleryImage,
            onGenerateFreeImage = onGenerateFreeImage,
            onPickAudioFile = onPickSceneAudio,
            onOpenSpeechmaBrowser = { sc -> onOpenSpeechmaBrowser(sc) },
            onRemoveAudio = onRemoveSceneAudio,
            onPreviewAudio = onPreviewAudio,
            onTestVoice = { text -> onTestVoice(text, project.speechRate) },
            onLoadWaveform = { path -> AudioImportHelper.computeWaveformPeaks(path) }
        )
    }
}
