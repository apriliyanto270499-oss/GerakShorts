package com.gerakshorts.studio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.StarterTemplates
import com.gerakshorts.studio.data.UserPreset
import com.gerakshorts.studio.data.VideoProject
import com.gerakshorts.studio.ui.components.formatSec
import com.gerakshorts.studio.ui.theme.StudioBg
import com.gerakshorts.studio.ui.theme.StudioBorder
import com.gerakshorts.studio.ui.theme.StudioCyan
import com.gerakshorts.studio.ui.theme.StudioPurple
import com.gerakshorts.studio.ui.theme.StudioRed
import com.gerakshorts.studio.ui.theme.StudioSurface
import com.gerakshorts.studio.ui.theme.StudioSurfaceVariant
import com.gerakshorts.studio.ui.theme.StudioTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    projects: List<VideoProject>,
    presets: List<UserPreset> = emptyList(),
    onNewProject: () -> Unit,
    onOpenAiGenerator: () -> Unit,
    onOpenTemplate: (VideoProject) -> Unit,
    onOpenProject: (VideoProject) -> Unit,
    onDeleteProject: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onApplyPreset: (UserPreset) -> Unit = {},
    onDeletePreset: (String) -> Unit = {},
    onExportBackup: (VideoProject, Uri) -> Unit = { _, _ -> },
    onImportBackup: (Uri) -> Unit = {}
) {
    val templates = StarterTemplates.all()
    var backupTarget by remember { mutableStateOf<VideoProject?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) backupTarget?.let { onExportBackup(it, uri) }
        backupTarget = null
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportBackup(uri)
    }

    Scaffold(
        containerColor = StudioBg,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Brush.linearGradient(listOf(StudioCyan, StudioPurple))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.MovieCreation,
                                contentDescription = null,
                                tint = Color(0xFF07101C),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("GerakShorts", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Studio Animasi 9:16 Gratis",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) }
                    ) {
                        Icon(Icons.Rounded.Upload, contentDescription = "Impor Cadangan .gerakshorts")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Pengaturan")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioBg)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewProject,
                containerColor = StudioCyan,
                contentColor = Color(0xFF04131E)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Proyek baru")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Hero CTA card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF102A43), Color(0xFF28164F))
                            )
                        )
                        .border(1.dp, StudioBorder, RoundedCornerShape(22.dp))
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Buat Video YT Shorts & TikTok Langsung di HP",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            "Gabungkan cerita bergambar, motion graphics 9:16, subtitle karaoke & voiceover TTS gratis. Ekspor MP4 tanpa watermark & tanpa server berbayar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1)
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onOpenAiGenerator,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Skrip AI")
                            }
                            OutlinedButton(
                                onClick = onNewProject,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Manual")
                            }
                        }
                    }
                }
            }

            // Starter templates
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Template Siap Pakai (Gratis)", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(templates) { tpl ->
                            val accent = tpl.scenes.firstOrNull()?.palette?.primaryHex ?: 0xFF22D3EE
                            val bgTop = tpl.scenes.firstOrNull()?.palette?.bgTopHex ?: 0xFF0A1424
                            val bgBot = tpl.scenes.firstOrNull()?.palette?.bgBottomHex ?: 0xFF1A0F2E
                            Box(
                                modifier = Modifier
                                    .width(172.dp)
                                    .height(142.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Brush.verticalGradient(listOf(Color(bgTop), Color(bgBot))))
                                    .border(1.dp, Color(accent).copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                                    .clickable { onOpenTemplate(tpl) }
                                    .padding(14.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(accent).copy(alpha = 0.22f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.PlayCircle,
                                            contentDescription = null,
                                            tint = Color(accent),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            tpl.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            "${tpl.scenes.size} adegan • ${formatSec(tpl.totalDurationMs)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFFCBD5E1)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // User-saved presets
            if (presets.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Preset Saya", style = MaterialTheme.typography.titleMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(presets, key = { it.id }) { preset ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(StudioSurface)
                                        .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                                        .clickable { onApplyPreset(preset) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        preset.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1
                                    )
                                    IconButton(
                                        onClick = { onDeletePreset(preset.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Hapus preset",
                                            tint = StudioRed.copy(alpha = 0.85f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            "Ketuk preset untuk menerapkannya ke proyek yang sedang dibuka.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )
                    }
                }
            }

            // Saved projects header
            item {
                Text(
                    "Proyek Saya (${projects.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (projects.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = StudioSurface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Mulai di sini: pilih Template Siap Pakai, buat Skrip AI, atau ketuk tombol + untuk proyek kosong.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                            Text(
                                "Tips: Impor audio MP3/WAV untuk voiceover natural, atau masukkan API Key Groq di Pengaturan untuk transkrip otomatis & SRT.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                            Text(
                                "Cadangkan proyek dengan tombol unduh di sebelah setiap proyek, lalu pulihkan lewat ikon unggah di kanan atas.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                        }
                    }
                }
            } else {
                items(projects, key = { it.id }) { proj ->
                    val accent = proj.scenes.firstOrNull()?.palette?.primaryHex ?: 0xFF22D3EE
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(StudioSurface)
                            .border(1.dp, StudioBorder, RoundedCornerShape(16.dp))
                            .clickable { onOpenProject(proj) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(accent).copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.MovieCreation,
                                contentDescription = null,
                                tint = Color(accent)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                proj.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${proj.scenes.size} adegan • ${formatSec(proj.totalDurationMs)} • 9:16",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(
                            onClick = {
                                backupTarget = proj
                                exportLauncher.launch("${proj.title.filter { it.isLetterOrDigit() || it == '_' }.take(30).ifBlank { "gerakshorts" }}.gerakshorts")
                            }
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = "Cadangkan proyek (.gerakshorts)",
                                tint = StudioCyan
                            )
                        }
                        IconButton(onClick = { onDeleteProject(proj.id) }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Hapus proyek",
                                tint = StudioRed.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }
}
