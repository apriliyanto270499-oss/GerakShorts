package com.gerakshorts.studio.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.ExportFps
import com.gerakshorts.studio.data.ExportResolution
import com.gerakshorts.studio.data.VideoProject
import com.gerakshorts.studio.ui.CoverExportState
import com.gerakshorts.studio.ui.ExportUiState
import com.gerakshorts.studio.ui.theme.StudioGreen
import com.gerakshorts.studio.ui.theme.StudioRed

@Composable
fun ExportDialog(
    defaultHighRes: Boolean,
    defaultIncludeAudio: Boolean,
    project: VideoProject,
    exportState: ExportUiState,
    coverState: CoverExportState,
    onDismiss: () -> Unit,
    onStartExport: (ExportResolution, Boolean) -> Unit,
    onCancelExport: () -> Unit,
    onUpdateProject: (Boolean, (VideoProject) -> VideoProject) -> Unit,
    onExportCover: (ExportResolution) -> Unit,
    onResetCoverState: () -> Unit
) {
    val context = LocalContext.current
    var resolution by remember {
        mutableStateOf(if (defaultHighRes) ExportResolution.FHD_1080 else ExportResolution.HD_720)
    }
    var includeAudio by remember { mutableStateOf(defaultIncludeAudio) }

    when (exportState) {
        ExportUiState.Idle -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                title = { Text("Ekspor Video 9:16 (MP4)") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Dirender langsung di HP memakai MediaCodec (gratis, tanpa watermark). Tersimpan di Galeri → Movies/GerakShorts.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("Resolusi", style = MaterialTheme.typography.titleMedium)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ExportResolution.entries.forEach { res ->
                                FilterChip(
                                    selected = resolution == res,
                                    onClick = { resolution = res },
                                    label = { Text(res.label) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "TTS cadangan (jika belum ada MP3)",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = includeAudio, onCheckedChange = { includeAudio = it })
                        }
                        Text("Kecepatan Frame (FPS)", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportFps.entries.forEach { option ->
                                FilterChip(
                                    selected = project.exportFps == option,
                                    onClick = { onUpdateProject(true) { it.copy(exportFps = option) } },
                                    label = { Text("${option.value} fps") }
                                )
                            }
                        }
                        Text(
                            "Kualitas Bitrate: ${"%.1f".format(project.exportBitrateScale)}x",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = project.exportBitrateScale,
                            onValueChange = { scale ->
                                onUpdateProject(false) {
                                    it.copy(exportBitrateScale = scale.coerceIn(0.5f, 1.5f))
                                }
                            },
                            valueRange = 0.5f..1.5f,
                            steps = 9
                        )
                        Spacer(Modifier.height(2.dp))
                        Text("Sampul / Thumbnail", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Ambil bingkai sampul dari ${"%.1f".format(project.coverTimeMs / 1000.0)} detik",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = project.coverTimeMs.toFloat(),
                            onValueChange = { ms ->
                                onUpdateProject(false) {
                                    it.copy(
                                        coverTimeMs = ms
                                            .coerceIn(0f, it.totalDurationMs.toFloat())
                                            .toLong()
                                    )
                                }
                            },
                            valueRange = 0f..project.totalDurationMs.coerceAtLeast(1000L).toFloat()
                        )
                        OutlinedButton(
                            onClick = {
                                onResetCoverState()
                                onExportCover(resolution)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Simpan Sampul ke Galeri")
                        }
                        when (coverState) {
                            is CoverExportState.Success -> Text(
                                "Sampul disimpan di Pictures/GerakShorts.",
                                color = StudioGreen,
                                style = MaterialTheme.typography.bodySmall
                            )
                            is CoverExportState.Error -> Text(
                                coverState.message,
                                color = StudioRed,
                                style = MaterialTheme.typography.bodySmall
                            )
                            CoverExportState.Idle -> Unit
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = { onStartExport(resolution, includeAudio) }) {
                        Text("Mulai Ekspor")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Batal")
                    }
                }
            )
        }

        is ExportUiState.Running -> {
            val pct = (exportState.progress.fraction * 100).toInt().coerceIn(0, 100)
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Mengekspor Video… ($pct%)") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LinearProgressIndicator(
                            progress = { exportState.progress.fraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            exportState.progress.message,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Tetap buka aplikasi sampai proses selesai.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onCancelExport) {
                        Text("Batalkan")
                    }
                }
            )
        }

        is ExportUiState.Success -> {
            val res = exportState.result
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = StudioGreen,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = { Text("Video Berhasil Disimpan!") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("File: ${res.displayName}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Lokasi: Movies/GerakShorts" +
                                if (res.hasAudio) " (dengan audio)" else " (video saja)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (!res.audioWarning.isNullOrBlank()) {
                            Text(
                                text = res.audioWarning,
                                color = StudioRed,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, res.uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Bagikan ke TikTok / YT Shorts")
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Bagikan ke TikTok / YT Shorts")
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = onDismiss) {
                        Text("Tutup")
                    }
                }
            )
        }

        is ExportUiState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = StudioRed) },
                title = { Text("Ekspor Gagal") },
                text = { Text(exportState.message, style = MaterialTheme.typography.bodySmall) },
                confirmButton = {
                    Button(onClick = { onStartExport(resolution, includeAudio) }) {
                        Text("Coba Lagi")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Tutup")
                    }
                }
            )
        }
    }
}
