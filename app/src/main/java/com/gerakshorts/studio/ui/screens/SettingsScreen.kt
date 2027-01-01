package com.gerakshorts.studio.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.AiProvider
import com.gerakshorts.studio.data.AiScriptGenerator
import com.gerakshorts.studio.data.AppSettings
import com.gerakshorts.studio.data.ExportFps
import com.gerakshorts.studio.data.PreviewQuality
import com.gerakshorts.studio.ui.theme.StudioBg
import com.gerakshorts.studio.ui.theme.StudioBorder
import com.gerakshorts.studio.ui.theme.StudioCyan
import com.gerakshorts.studio.ui.theme.StudioGreen
import com.gerakshorts.studio.ui.theme.StudioRed
import com.gerakshorts.studio.ui.theme.StudioSurface
import com.gerakshorts.studio.ui.theme.StudioTextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onSave: (AppSettings) -> Unit,
    errorReportText: () -> String = { "" },
    onClearErrorLog: () -> Unit = {}
) {
    var draft by remember(settings) { mutableStateOf(settings) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var showGroqKey by remember { mutableStateOf(false) }

    var geminiTesting by remember { mutableStateOf(false) }
    var geminiTestStatus by remember { mutableStateOf<String?>(null) }
    var geminiTestOk by remember { mutableStateOf(false) }
    var geminiModels by remember { mutableStateOf<List<String>>(emptyList()) }

    var groqTesting by remember { mutableStateOf(false) }
    var groqTestStatus by remember { mutableStateOf<String?>(null) }
    var groqTestOk by remember { mutableStateOf(false) }
    var groqModels by remember { mutableStateOf<List<String>>(emptyList()) }

    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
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
                title = { Text("Pengaturan & API Gratis") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioBg)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Aplikasi ini bisa dipakai 100% gratis tanpa API key. Jika ingin fitur pembuatan skrip otomatis dengan AI, ambil key gratis lalu tempel di sini. Key disimpan terenkripsi lokal hanya di HP kamu.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary
            )

            Text("Penyedia AI Aktif", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = draft.aiProvider == provider,
                        onClick = { draft = draft.copy(aiProvider = provider) },
                        label = { Text(provider.label, maxLines = 1) }
                    )
                }
            }

            ApiKeySection(
                title = "Gemini (Google AI Studio)",
                isActive = draft.aiProvider == AiProvider.GEMINI,
                hasKey = draft.geminiApiKey.isNotBlank(),
                keyValue = draft.geminiApiKey,
                onKeyChange = {
                    val nextProvider = if (it.isNotBlank() && draft.groqApiKey.isBlank()) {
                        AiProvider.GEMINI
                    } else draft.aiProvider
                    draft = draft.copy(geminiApiKey = it, aiProvider = nextProvider)
                    geminiTestStatus = null
                },
                keyLabel = "Gemini API Key",
                keyPlaceholder = "Tempel key Gemini (AIza...)",
                keyVisible = showGeminiKey,
                onToggleVisible = { showGeminiKey = !showGeminiKey },
                onPaste = {
                    clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        val nextProvider = if (draft.groqApiKey.isBlank()) AiProvider.GEMINI else draft.aiProvider
                        draft = draft.copy(geminiApiKey = it, aiProvider = nextProvider)
                        geminiTestStatus = null
                    }
                },
                helpText = "Gratis. Login akun Google → klik \"Create API key\" → salin key.",
                getKeyLabel = "Dapatkan Key",
                onGetKey = { openUrl("https://aistudio.google.com/app/apikey") },
                isTesting = geminiTesting,
                testStatus = geminiTestStatus,
                testOk = geminiTestOk,
                onTestKey = {
                    scope.launch {
                        geminiTesting = true
                        geminiTestStatus = null
                        val res = AiScriptGenerator.fetchAvailableModels(AiProvider.GEMINI, draft.geminiApiKey)
                        geminiTesting = false
                        res.onSuccess { list ->
                            geminiModels = list.take(8)
                            geminiTestOk = true
                            val current = draft.geminiModel.trim().removePrefix("models/")
                            if (current !in list && list.isNotEmpty()) {
                                draft = draft.copy(geminiModel = list.first())
                                geminiTestStatus = "Key valid! Model diubah otomatis ke ${list.first()}."
                            } else {
                                geminiTestStatus = "Key valid! ${list.size} model tersedia."
                            }
                        }.onFailure { err ->
                            geminiTestOk = false
                            geminiModels = emptyList()
                            geminiTestStatus = err.message ?: "Gagal memeriksa API key."
                        }
                    }
                },
                availableModels = geminiModels,
                modelValue = draft.geminiModel,
                onModelChange = { draft = draft.copy(geminiModel = it) },
                modelLabel = "Model Gemini",
                modelHint = "Contoh: gemini-3.5-flash-lite"
            )

            ApiKeySection(
                title = "Groq (Groq Console)",
                isActive = draft.aiProvider == AiProvider.GROQ,
                hasKey = draft.groqApiKey.isNotBlank(),
                keyValue = draft.groqApiKey,
                onKeyChange = {
                    val nextProvider = if (it.isNotBlank() && draft.geminiApiKey.isBlank()) {
                        AiProvider.GROQ
                    } else draft.aiProvider
                    draft = draft.copy(groqApiKey = it, aiProvider = nextProvider)
                    groqTestStatus = null
                },
                keyLabel = "Groq API Key",
                keyPlaceholder = "Tempel key Groq (gsk_...)",
                keyVisible = showGroqKey,
                onToggleVisible = { showGroqKey = !showGroqKey },
                onPaste = {
                    clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        val nextProvider = if (draft.geminiApiKey.isBlank()) AiProvider.GROQ else draft.aiProvider
                        draft = draft.copy(groqApiKey = it, aiProvider = nextProvider)
                        groqTestStatus = null
                    }
                },
                helpText = "Gratis & cepat. Buat akun → API Keys → Create API Key → salin.",
                getKeyLabel = "Dapatkan Key",
                onGetKey = { openUrl("https://console.groq.com/keys") },
                isTesting = groqTesting,
                testStatus = groqTestStatus,
                testOk = groqTestOk,
                onTestKey = {
                    scope.launch {
                        groqTesting = true
                        groqTestStatus = null
                        val res = AiScriptGenerator.fetchAvailableModels(AiProvider.GROQ, draft.groqApiKey)
                        groqTesting = false
                        res.onSuccess { list ->
                            groqModels = list.take(8)
                            groqTestOk = true
                            val current = draft.groqModel.trim()
                            if (current !in list && list.isNotEmpty()) {
                                draft = draft.copy(groqModel = list.first())
                                groqTestStatus = "Key valid! Model diubah otomatis ke ${list.first()}."
                            } else {
                                groqTestStatus = "Key valid! ${list.size} model tersedia."
                            }
                        }.onFailure { err ->
                            groqTestOk = false
                            groqModels = emptyList()
                            groqTestStatus = err.message ?: "Gagal memeriksa API key."
                        }
                    }
                },
                availableModels = groqModels,
                modelValue = draft.groqModel,
                onModelChange = { draft = draft.copy(groqModel = it) },
                modelLabel = "Model Groq",
                modelHint = "Contoh: llama-3.3-70b-versatile"
            )

            Column {
                Text(
                    "Kecepatan Suara Default: ${String.format("%.2fx", draft.defaultSpeechRate)}",
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = draft.defaultSpeechRate,
                    onValueChange = { draft = draft.copy(defaultSpeechRate = it) },
                    valueRange = 0.8f..1.4f
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Default Ekspor Full HD (1080×1920)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Matikan untuk 720×1280 yang lebih cepat dirender",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = draft.defaultHighRes,
                    onCheckedChange = { draft = draft.copy(defaultHighRes = it) }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kualitas Pratinjau", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pilih \"Hemat\" jika HP terasa panas atau pratinjau tersendat. Ekspor tetap mengikuti resolusi pilihan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PreviewQuality.entries.forEach { q ->
                        FilterChip(
                            selected = draft.previewQuality == q,
                            onClick = { draft = draft.copy(previewQuality = q) },
                            label = { Text(q.label) }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Default FPS Ekspor", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExportFps.entries.forEach { option ->
                        FilterChip(
                            selected = draft.defaultExportFps == option,
                            onClick = { draft = draft.copy(defaultExportFps = option) },
                            label = { Text(option.label) }
                        )
                    }
                }
                Text(
                    "Default Bitrate: ${"%.1f".format(draft.defaultBitrateScale)}x",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = draft.defaultBitrateScale,
                    onValueChange = { draft = draft.copy(defaultBitrateScale = it) },
                    valueRange = 0.5f..1.5f,
                    steps = 9
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(StudioSurface)
                    .border(1.dp, StudioBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Panduan TTS Offline (Tanpa Internet)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Voiceover memakai mesin Text-to-Speech bawaan Android yang bekerja offline setelah data suara diunduh sekali:\n" +
                        "1. Buka Pengaturan HP → Sistem → Bahasa & input → Text-to-Speech.\n" +
                        "2. Pilih mesin Google TTS (atau mesin lain yang mendukung Bahasa Indonesia).\n" +
                        "3. Tekan ikon unduh pada Bahasa Indonesia (Indonesia / id-ID) dan tunggu selesai.\n" +
                        "4. Kembali ke GerakShorts → Pengaturan → tes dengan tombol \"Uji Suara\" di editor.\n" +
                        "Jika paket suara belum terpasang, aplikasi tetap menampilkan subtitle & video tanpa voiceover.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
                OutlinedButton(
                    onClick = { openUrl("android.settings.TTS_SETTINGS") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Buka Pengaturan TTS HP")
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(StudioSurface)
                    .border(1.dp, StudioBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = StudioCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Log Error & Laporan Masalah", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Jika terjadi error, bagikan log diagnostik (tanpa API key) agar masalah lebih mudah dilacak.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "GerakShorts Diagnostic Log")
                                putExtra(Intent.EXTRA_TEXT, errorReportText())
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(share, "Bagikan Log Error"))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bagikan Log", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onClearErrorLog,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Bersihkan", maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val cleaned = draft.copy(
                        geminiApiKey = draft.geminiApiKey.trim(),
                        groqApiKey = draft.groqApiKey.trim(),
                        geminiModel = draft.geminiModel.trim().removePrefix("models/").ifBlank { AiProvider.GEMINI.defaultModel },
                        groqModel = draft.groqModel.trim().ifBlank { AiProvider.GROQ.defaultModel }
                    )
                    onSave(cleaned.copy(aiProvider = cleaned.effectiveProvider()))
                    onBack()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Simpan Pengaturan")
            }
        }
    }
}

@Composable
private fun ApiKeySection(
    title: String,
    isActive: Boolean,
    hasKey: Boolean,
    keyValue: String,
    onKeyChange: (String) -> Unit,
    keyLabel: String,
    keyPlaceholder: String,
    keyVisible: Boolean,
    onToggleVisible: () -> Unit,
    onPaste: () -> Unit,
    helpText: String,
    getKeyLabel: String,
    onGetKey: () -> Unit,
    isTesting: Boolean,
    testStatus: String?,
    testOk: Boolean,
    onTestKey: () -> Unit,
    availableModels: List<String>,
    modelValue: String,
    onModelChange: (String) -> Unit,
    modelLabel: String,
    modelHint: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurface)
            .border(1.dp, if (isActive) StudioCyan.copy(alpha = 0.7f) else StudioBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            val statusLabel = when {
                isActive && hasKey -> "Aktif"
                isActive -> "Aktif (belum ada key)"
                hasKey -> "Tersimpan"
                else -> "Opsional"
            }
            val statusColor = when {
                hasKey && isActive -> StudioGreen
                isActive -> StudioCyan
                else -> StudioTextSecondary
            }
            Surface(
                color = statusColor.copy(alpha = 0.12f),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Text(helpText, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onGetKey,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(getKeyLabel, maxLines = 1)
            }
            OutlinedButton(
                onClick = onTestKey,
                enabled = hasKey && !isTesting,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (isTesting) {
                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Mengecek…", maxLines = 1)
                } else {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tes Key", maxLines = 1)
                }
            }
        }

        if (!testStatus.isNullOrBlank()) {
            Text(
                text = testStatus,
                style = MaterialTheme.typography.bodySmall,
                color = if (testOk) StudioGreen else StudioRed
            )
        }

        OutlinedTextField(
            value = keyValue,
            onValueChange = onKeyChange,
            label = { Text(keyLabel) },
            placeholder = { Text(keyPlaceholder) },
            visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            trailingIcon = {
                Row {
                    IconButton(onClick = onPaste) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = "Tempel key")
                    }
                    IconButton(onClick = onToggleVisible) {
                        Icon(
                            if (keyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (keyVisible) "Sembunyikan key" else "Tampilkan key"
                        )
                    }
                }
            },
            supportingText = {
                Text(if (hasKey) "Key tersimpan lokal di perangkat ini." else "Kosongkan jika tidak dipakai.")
            },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = modelValue,
            onValueChange = onModelChange,
            label = { Text(modelLabel) },
            placeholder = { Text(modelHint) },
            singleLine = true,
            supportingText = { Text("Tekan \"Tes Key\" untuk memilih model aktif secara otomatis.") },
            modifier = Modifier.fillMaxWidth()
        )

        if (availableModels.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                availableModels.forEach { m ->
                    FilterChip(
                        selected = modelValue.trim().removePrefix("models/") == m,
                        onClick = { onModelChange(m) },
                        label = { Text(m) }
                    )
                }
            }
        }
    }
}
