package com.gerakshorts.studio.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.SceneItem
import com.gerakshorts.studio.data.SceneMode
import com.gerakshorts.studio.data.SubtitlePosition
import com.gerakshorts.studio.data.SubtitleStyle
import com.gerakshorts.studio.data.VideoProject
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    project: VideoProject,
    bitmapCache: Map<String, Bitmap>,
    isFetchingImage: Boolean,
    onBack: () -> Unit,
    onOpenExport: () -> Unit,
    onUpdateProject: ((VideoProject) -> VideoProject) -> Unit,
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
    onTestVoice: (String, Float) -> Unit
) {
    var currentTimeMs by remember(project.id) { mutableLongStateOf(0L) }
    var isPlaying by remember(project.id) { mutableStateOf(true) }
    var showSafeZone by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingScene by remember { mutableStateOf<SceneItem?>(null) }

    val bgmPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickBgmUri(uri)
    }

    val totalMs = project.totalDurationMs.coerceAtLeast(1000L)

    LaunchedEffect(isPlaying, totalMs) {
        if (!isPlaying) return@LaunchedEffect
        var lastNanos = 0L
        while (isPlaying) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaMs = ((frameNanos - lastNanos) / 1_000_000L).coerceIn(0L, 120L)
                    currentTimeMs = (currentTimeMs + deltaMs) % totalMs
                }
                lastNanos = frameNanos
            }
        }
    }

    val bounds = project.sceneBounds()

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
                    Button(
                        onClick = onOpenExport,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ekspor MP4")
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
            // Live 9:16 Canvas preview
            VideoPreviewCard(
                project = project,
                currentTimeMs = currentTimeMs,
                isPlaying = isPlaying,
                showSafeZone = showSafeZone,
                bitmapCache = bitmapCache,
                onTogglePlay = { isPlaying = !isPlaying },
                onRestart = { currentTimeMs = 0L },
                onSeek = { ms -> currentTimeMs = ms.coerceIn(0L, totalMs) },
                onToggleSafeZone = { showSafeZone = !showSafeZone },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            // Tabs: Adegan / Gaya & Suara
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = StudioBg,
                modifier = Modifier.padding(top = 6.dp)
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
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(project.scenes, key = { _, s -> s.id }) { index, scene ->
                        val startMs = bounds.getOrNull(index)?.second ?: 0L
                        val endMs = bounds.getOrNull(index)?.third ?: 0L
                        val isActive = currentTimeMs in startMs until endMs
                        val accent = Color(scene.palette.primaryHex)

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
                                    currentTimeMs = startMs
                                    editingScene = scene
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
                                    Text(
                                        "${scene.mode.label} • ${formatSec(scene.durationMs)} • ${scene.transition.label}" +
                                            if (!scene.audioPath.isNullOrBlank()) " • MP3" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (!scene.audioPath.isNullOrBlank()) StudioGreen else StudioTextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { editingScene = scene },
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
                                horizontalArrangement = Arrangement.End
                            ) {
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
                                    onClick = { onDeleteScene(scene.id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Hapus",
                                        tint = StudioRed,
                                        modifier = Modifier.size(17.dp)
                                    )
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
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = project.title,
                            onValueChange = { txt -> onUpdateProject { it.copy(title = txt.take(60)) } },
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
                                        onClick = { onUpdateProject { it.copy(subtitleStyle = st) } },
                                        label = { Text(st.label) }
                                    )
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
                                        onClick = { onUpdateProject { it.copy(subtitlePosition = pos) } },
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
                                onValueChange = { v -> onUpdateProject { it.copy(subtitleScale = v) } },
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
                                        onClick = { project.bgmPath?.let(onPreviewAudio) },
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
                                    onValueChange = { v -> onUpdateProject { it.copy(bgmVolume = v) } },
                                    valueRange = 0.05f..0.8f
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
                                    onClick = {
                                        val firstScene = project.scenes.firstOrNull()
                                        onOpenSpeechmaBrowser(firstScene)
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Speechma", maxLines = 1)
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
                                onCheckedChange = { v -> onUpdateProject { it.copy(includeVoiceover = v) } }
                            )
                        }
                    }
                    item {
                        Column {
                            Text(
                                "Kecepatan Suara: ${String.format("%.2fx", project.speechRate)}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Slider(
                                value = project.speechRate,
                                onValueChange = { v -> onUpdateProject { it.copy(speechRate = v) } },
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
                                onCheckedChange = { v -> onUpdateProject { it.copy(showWatermark = v) } }
                            )
                        }
                    }
                    if (project.showWatermark) {
                        item {
                            OutlinedTextField(
                                value = project.watermarkText,
                                onValueChange = { txt -> onUpdateProject { it.copy(watermarkText = txt.take(30)) } },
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

    editingScene?.let { target ->
        SceneEditorSheet(
            scene = target,
            isFetchingImage = isFetchingImage,
            onDismiss = { editingScene = null },
            onSave = { updated -> onUpdateScene(updated) },
            onPickGalleryImage = onPickGalleryImage,
            onGenerateFreeImage = onGenerateFreeImage,
            onPickAudioFile = onPickSceneAudio,
            onOpenSpeechmaBrowser = { sc -> onOpenSpeechmaBrowser(sc) },
            onRemoveAudio = onRemoveSceneAudio,
            onPreviewAudio = onPreviewAudio,
            onTestVoice = { text -> onTestVoice(text, project.speechRate) }
        )
    }
}
