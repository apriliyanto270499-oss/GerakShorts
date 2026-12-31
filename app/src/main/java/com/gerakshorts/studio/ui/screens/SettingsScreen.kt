package com.gerakshorts.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.AiProvider
import com.gerakshorts.studio.data.AppSettings
import com.gerakshorts.studio.ui.theme.StudioBg
import com.gerakshorts.studio.ui.theme.StudioTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onSave: (AppSettings) -> Unit
) {
    var draft by remember(settings) { mutableStateOf(settings) }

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
                "Aplikasi ini bisa dipakai 100% gratis tanpa API key. Jika ingin fitur pembuatan skrip otomatis dengan AI, kamu bisa mengisi API key gratis dari Google AI Studio (Gemini) atau Groq di bawah ini. Key disimpan lokal hanya di HP kamu.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary
            )

            Text("Penyedia AI Aktif", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = draft.aiProvider == provider,
                        onClick = { draft = draft.copy(aiProvider = provider) },
                        label = { Text(provider.name) }
                    )
                }
            }

            OutlinedTextField(
                value = draft.geminiApiKey,
                onValueChange = { draft = draft.copy(geminiApiKey = it) },
                label = { Text("Gemini API Key (Opsional)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = draft.geminiModel,
                onValueChange = { draft = draft.copy(geminiModel = it) },
                label = { Text("Model Gemini") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = draft.groqApiKey,
                onValueChange = { draft = draft.copy(groqApiKey = it) },
                label = { Text("Groq API Key (Opsional)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = draft.groqModel,
                onValueChange = { draft = draft.copy(groqModel = it) },
                label = { Text("Model Groq") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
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

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    onSave(draft)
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
