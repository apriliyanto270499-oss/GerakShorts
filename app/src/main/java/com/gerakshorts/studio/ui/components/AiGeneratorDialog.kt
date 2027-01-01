package com.gerakshorts.studio.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.AiProvider
import com.gerakshorts.studio.data.AppSettings
import com.gerakshorts.studio.ui.theme.StudioRed

private val CONTENT_STYLES = listOf(
    "Fakta Unik",
    "Storytelling",
    "Edukasi Cepat",
    "Motivasi",
    "Kuis Interaktif"
)

@Composable
fun AiGeneratorDialog(
    settings: AppSettings,
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onGenerate: (topic: String, style: String, sceneCount: Int) -> Unit
) {
    var topic by remember { mutableStateOf("") }
    var selectedStyle by remember { mutableStateOf(CONTENT_STYLES.first()) }
    var sceneCount by remember { mutableFloatStateOf(4f) }

    val hasKey = when (settings.aiProvider) {
        AiProvider.GEMINI -> settings.geminiApiKey.isNotBlank()
        AiProvider.GROQ -> settings.groqApiKey.isNotBlank()
    }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
        title = { Text("Buat Skrip Shorts dengan AI") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Penyedia aktif: ${settings.aiProvider.label}",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!hasKey) {
                    Text(
                        "API key belum diatur. Kamu tetap bisa pakai template gratis di beranda, atau isi API key gratis di Pengaturan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    TextButton(onClick = onOpenSettings) {
                        Text("Buka Pengaturan API Key")
                    }
                }
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = { Text("Topik Video") },
                    placeholder = { Text("mis. 4 fakta unik kucing") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Gaya Konten", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CONTENT_STYLES.forEach { st ->
                        FilterChip(
                            selected = selectedStyle == st,
                            onClick = { selectedStyle = st },
                            label = { Text(st) }
                        )
                    }
                }
                Text("Jumlah Adegan: ${sceneCount.toInt()}", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = sceneCount,
                    onValueChange = { sceneCount = it },
                    valueRange = 3f..8f,
                    steps = 4
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = StudioRed,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = onOpenSettings) {
                        Text("Cek API Key & Model di Pengaturan")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onGenerate(topic, selectedStyle, sceneCount.toInt()) },
                enabled = !isLoading && topic.isNotBlank() && hasKey
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Membuat…")
                } else {
                    Text("Generate")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text("Batal")
            }
        }
    )
}
