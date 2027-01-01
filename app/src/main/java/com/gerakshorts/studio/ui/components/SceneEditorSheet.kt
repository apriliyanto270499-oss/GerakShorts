package com.gerakshorts.studio.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.AccentPalette
import com.gerakshorts.studio.data.CameraMotion
import com.gerakshorts.studio.data.ColorFilter
import com.gerakshorts.studio.data.MotionTemplate
import com.gerakshorts.studio.data.SceneItem
import com.gerakshorts.studio.data.SceneMode
import com.gerakshorts.studio.data.TransitionType
import com.gerakshorts.studio.ui.theme.StudioCyan
import com.gerakshorts.studio.ui.theme.StudioGreen
import com.gerakshorts.studio.ui.theme.StudioRed
import com.gerakshorts.studio.ui.theme.StudioSurface
import com.gerakshorts.studio.ui.theme.StudioTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SceneEditorSheet(
    scene: SceneItem,
    isFetchingImage: Boolean,
    onDismiss: () -> Unit,
    onSave: (SceneItem) -> Unit,
    onPickGalleryImage: (SceneItem, android.net.Uri, (SceneItem) -> Unit) -> Unit,
    onGenerateFreeImage: (SceneItem, String, (SceneItem) -> Unit) -> Unit,
    onPickAudioFile: (SceneItem, android.net.Uri, (SceneItem) -> Unit) -> Unit,
    onOpenSpeechmaBrowser: (SceneItem) -> Unit,
    onRemoveAudio: (SceneItem, (SceneItem) -> Unit) -> Unit,
    onPreviewAudio: (String) -> Unit,
    onTestVoice: (String) -> Unit,
    onLoadWaveform: suspend (String?) -> FloatArray? = { null }
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(scene.id) { mutableStateOf(scene) }
    var waveform by remember(scene.id) { mutableStateOf<FloatArray?>(null) }

    LaunchedEffect(draft.audioPath) {
        waveform = onLoadWaveform(draft.audioPath)
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickGalleryImage(draft, uri) { updated -> draft = updated }
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onPickAudioFile(draft, uri) { updated -> draft = updated }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Edit Adegan", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                }
            }

            // Mode selector
            Text("Mode Visual", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SceneMode.entries.forEach { mode ->
                    FilterChip(
                        selected = draft.mode == mode,
                        onClick = { draft = draft.copy(mode = mode) },
                        label = { Text(mode.label) }
                    )
                }
            }

            // Text content
            OutlinedTextField(
                value = draft.badgeText,
                onValueChange = { draft = draft.copy(badgeText = it.take(20)) },
                label = { Text("Badge Kecil (opsional, mis. HOOK / FAKTA 1)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = draft.headline,
                onValueChange = { draft = draft.copy(headline = it.take(60)) },
                label = { Text("Judul Besar di Layar") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = draft.narration,
                onValueChange = { draft = draft.copy(narration = it.take(240)) },
                label = { Text("Narasi Voiceover & Subtitle Karaoke") },
                minLines = 2,
                maxLines = 4,
                trailingIcon = {
                    IconButton(onClick = { onTestVoice(draft.narration) }) {
                        Icon(Icons.Rounded.VolumeUp, contentDescription = "Tes suara TTS")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            // Natural voiceover (Speechma browser / MP3 import)
            Text("Suara Voiceover (Speechma / MP3)", style = MaterialTheme.typography.titleMedium)
            if (!draft.audioPath.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Audio natural terpasang (${formatSec(draft.audioDurationMs)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioGreen,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { draft.audioPath?.let(onPreviewAudio) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Putar audio", tint = StudioGreen)
                    }
                    IconButton(
                        onClick = { onRemoveAudio(draft) { updated -> draft = updated } },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Hapus audio", tint = StudioRed)
                    }
                }
            } else {
                Text(
                    "Belum ada MP3 kustom (sementara memakai TTS bawaan HP).",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onSave(draft)
                        onDismiss()
                        onOpenSpeechmaBrowser(draft)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Buka Speechma", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pilih MP3", maxLines = 1)
                }
            }

            // Audio waveform & trim controls
            if (!draft.audioPath.isNullOrBlank()) {
                val audioTotalMs = draft.audioDurationMs.coerceAtLeast(1000L)
                val trimStart = draft.audioTrimStartMs.coerceIn(0L, audioTotalMs)
                val trimEnd = if (draft.audioTrimEndMs > trimStart) {
                    draft.audioTrimEndMs.coerceIn(trimStart, audioTotalMs)
                } else audioTotalMs
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioSurface.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Potong Audio (Trim)", style = MaterialTheme.typography.titleMedium)
                    val peaks = waveform
                    if (peaks != null && peaks.isNotEmpty()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0C1322))
                        ) {
                            val barW = size.width / peaks.size
                            val startFrac = trimStart.toFloat() / audioTotalMs
                            val endFrac = trimEnd.toFloat() / audioTotalMs
                            peaks.forEachIndexed { idx, amp ->
                                val frac = (idx + 0.5f) / peaks.size
                                val active = frac in startFrac..endFrac
                                val h = (amp * size.height * 0.86f).coerceAtLeast(2f)
                                drawRect(
                                    color = if (active) StudioCyan else Color(0xFF475569),
                                    topLeft = androidx.compose.ui.geometry.Offset(idx * barW, (size.height - h) / 2f),
                                    size = androidx.compose.ui.geometry.Size((barW - 1f).coerceAtLeast(1f), h)
                                )
                            }
                        }
                    } else {
                        Text(
                            "Gelombang audio sedang dimuat…",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )
                    }
                    Text(
                        "Mulai: ${String.format("%.1f", trimStart / 1000.0)}s • Akhir: ${String.format("%.1f", trimEnd / 1000.0)}s",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = trimStart.toFloat(),
                        onValueChange = { ms ->
                            draft = draft.copy(audioTrimStartMs = ms.toLong().coerceAtMost(trimEnd - 200L).coerceAtLeast(0L))
                        },
                        valueRange = 0f..audioTotalMs.toFloat()
                    )
                    Slider(
                        value = trimEnd.toFloat(),
                        onValueChange = { ms ->
                            draft = draft.copy(audioTrimEndMs = ms.toLong().coerceIn(trimStart + 200L, audioTotalMs))
                        },
                        valueRange = 0f..audioTotalMs.toFloat()
                    )
                    OutlinedButton(
                        onClick = { draft = draft.copy(audioTrimStartMs = 0L, audioTrimEndMs = 0L) }
                    ) {
                        Text("Atur Ulang Trim")
                    }
                }
            }

            // Mode-specific controls
            if (draft.mode == SceneMode.IMAGE_STORY) {
                Text("Gambar Adegan", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isFetchingImage,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Galeri HP")
                    }
                    OutlinedButton(
                        onClick = {
                            val prompt = draft.visualPrompt.ifBlank { draft.headline.ifBlank { draft.narration } }
                            onGenerateFreeImage(draft, prompt) { updated -> draft = updated }
                        },
                        enabled = !isFetchingImage,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isFetchingImage) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Gambar AI")
                    }
                }
                OutlinedTextField(
                    value = draft.visualPrompt,
                    onValueChange = { draft = draft.copy(visualPrompt = it) },
                    label = { Text("Prompt Gambar AI (Inggris lebih akurat)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!draft.imagePath.isNullOrBlank()) {
                    Text(
                        "Gambar terpasang. Pilih ulang kapan saja atau gunakan efek kamera di bawah.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary
                    )
                }

                Text("Gerak Kamera (Ken Burns)", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CameraMotion.entries.forEach { cam ->
                        FilterChip(
                            selected = draft.cameraMotion == cam,
                            onClick = { draft = draft.copy(cameraMotion = cam) },
                            label = { Text(cam.label) }
                        )
                    }
                }

                Text("Filter Warna", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ColorFilter.entries.forEach { flt ->
                        FilterChip(
                            selected = draft.colorFilter == flt,
                            onClick = { draft = draft.copy(colorFilter = flt) },
                            label = { Text(flt.label) }
                        )
                    }
                }
            } else {
                Text("Template Motion Graphics", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MotionTemplate.entries.forEach { tpl ->
                        FilterChip(
                            selected = draft.motionTemplate == tpl,
                            onClick = { draft = draft.copy(motionTemplate = tpl) },
                            label = { Text(tpl.label) }
                        )
                    }
                }
            }

            // Palette colors
            Text("Palet Warna Aksen", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AccentPalette.entries.forEach { palette ->
                    val selected = draft.palette == palette
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(palette.primaryHex))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) Color.White else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { draft = draft.copy(palette = palette) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = palette.label,
                                tint = Color(0xFF0A0D16),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Transition
            Text("Transisi Masuk", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TransitionType.entries.forEach { tr ->
                    FilterChip(
                        selected = draft.transition == tr,
                        onClick = { draft = draft.copy(transition = tr) },
                        label = { Text(tr.label) }
                    )
                }
            }

            // Duration slider (matches 2s..15s auto-fit audio range)
            val seconds = draft.durationMs / 1000f
            Text(
                "Durasi Adegan: ${String.format("%.1f", seconds)} detik",
                style = MaterialTheme.typography.titleMedium
            )
            Slider(
                value = seconds.coerceIn(2f, 15f),
                onValueChange = { draft = draft.copy(durationMs = (it * 1000f).toLong()) },
                valueRange = 2f..15f,
                steps = 25
            )

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    onSave(draft)
                    onDismiss()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Simpan Perubahan Adegan")
            }
        }
    }
}
