package com.gerakshorts.studio.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.gerakshorts.studio.engine.AudioImportHelper
import com.gerakshorts.studio.engine.ImportedAudio
import com.gerakshorts.studio.ui.components.formatSec
import com.gerakshorts.studio.ui.theme.StudioBg
import com.gerakshorts.studio.ui.theme.StudioBorder
import com.gerakshorts.studio.ui.theme.StudioCyan
import com.gerakshorts.studio.ui.theme.StudioGreen
import com.gerakshorts.studio.ui.theme.StudioSurface
import com.gerakshorts.studio.ui.theme.StudioTextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicReference

private const val SPEECHMA_URL = "https://speechma.com"
private const val SPEECHMA_HOST = "speechma.com"

private fun isAllowedBridgeUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
    return host == SPEECHMA_HOST || host.endsWith(".$SPEECHMA_HOST")
}

private class BlobDownloadBridge(
    private val currentUrlRef: AtomicReference<String>,
    private val onBlobData: (dataUrl: String, fileName: String) -> Unit,
    private val onBlobError: (String) -> Unit
) {
    @JavascriptInterface
    fun onBlobDownloaded(dataUrl: String, fileName: String) {
        if (!isAllowedBridgeUrl(currentUrlRef.get())) {
            onBlobError("Sumber unduhan tidak diizinkan")
            return
        }
        onBlobData(dataUrl, fileName)
    }

    @JavascriptInterface
    fun onDownloadFailed(message: String) {
        if (!isAllowedBridgeUrl(currentUrlRef.get())) return
        onBlobError(message)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioBrowserScreen(
    targetLabel: String,
    narrationText: String,
    fullScriptText: String,
    isForBgm: Boolean,
    onBack: () -> Unit,
    onAudioReady: (audio: ImportedAudio, fitDuration: Boolean) -> Unit,
    onPreviewAudio: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(SPEECHMA_URL) }
    val currentUrlRef = remember { AtomicReference(SPEECHMA_URL) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isSavingDownload by remember { mutableStateOf(false) }
    var blobTimeoutJob by remember { mutableStateOf<Job?>(null) }
    var downloadedAudio by remember { mutableStateOf<ImportedAudio?>(null) }
    var autoFitDuration by remember { mutableStateOf(!isForBgm) }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                blobTimeoutJob?.cancel()
                isSavingDownload = true
                val ext = AudioImportHelper.resolveExtension(context, uri)
                val res = AudioImportHelper.importFromUri(context, uri, ext)
                isSavingDownload = false
                res.onSuccess { audio ->
                    downloadedAudio = audio
                }.onFailure { err ->
                    onShowMessage(err.message ?: "Gagal membaca file audio.")
                }
            }
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            blobTimeoutJob?.cancel()
            blobTimeoutJob = null
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("GerakShortsBlobBridge")
                destroy()
            }
            webViewRef = null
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
                        Text("Browser Suara", style = MaterialTheme.typography.titleMedium)
                        Text(
                            currentUrl.removePrefix("https://").removePrefix("http://").take(36),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Muat ulang")
                    }
                    IconButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                            }.onFailure {
                                onShowMessage("Tidak bisa membuka browser eksternal.")
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Buka di Chrome")
                    }
                    IconButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = "Pilih file audio")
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
            // Compact narration copy helper bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioSurface)
                    .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Target: $targetLabel",
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSavingDownload) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Menyimpan…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (narrationText.isNotBlank() && !isForBgm) {
                    Text(
                        narrationText,
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        "Tempel teks di web Speechma, pilih suara, lalu tekan Download MP3 — atau pilih file audio dari HP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!isForBgm && narrationText.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                copyToClipboard(context, "Narasi Adegan", narrationText)
                                onShowMessage("Narasi adegan disalin! Tempel di Speechma.")
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Salin Adegan", maxLines = 1)
                        }
                    }
                    if (!isForBgm && fullScriptText.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                copyToClipboard(context, "Skrip Lengkap", fullScriptText)
                                onShowMessage("Seluruh naskah disalin!")
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Salin Semua", maxLines = 1)
                        }
                    }
                    if (isForBgm) {
                        OutlinedButton(
                            onClick = { audioPicker.launch(arrayOf("audio/*")) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pilih File Musik (MP3/M4A/WAV)")
                        }
                    }
                }
            }

            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }

            // Built-in normal WebView browser
            Box(modifier = Modifier.weight(1f)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                                mediaPlaybackRequiresUserGesture = false
                            }

                            addJavascriptInterface(
                                BlobDownloadBridge(
                                    currentUrlRef = currentUrlRef,
                                    onBlobData = { dataUrl, fileName ->
                                        scope.launch {
                                            blobTimeoutJob?.cancel()
                                            isSavingDownload = true
                                            val res = AudioImportHelper.saveFromDataUrl(
                                                context = ctx,
                                                dataUrl = dataUrl,
                                                fileName = fileName
                                            )
                                            isSavingDownload = false
                                            res.onSuccess { audio ->
                                                downloadedAudio = audio
                                            }.onFailure { err ->
                                                onShowMessage(err.message ?: "Gagal menyimpan unduhan audio.")
                                            }
                                        }
                                    },
                                    onBlobError = { errMsg ->
                                        scope.launch {
                                            blobTimeoutJob?.cancel()
                                            isSavingDownload = false
                                            onShowMessage("Unduhan gagal: $errMsg. Coba Buka di Chrome lalu Import MP3.")
                                        }
                                    }
                                ),
                                "GerakShortsBlobBridge"
                            )

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val uri = request?.url ?: return false
                                    val scheme = uri.scheme?.lowercase() ?: return false
                                    return if (scheme == "http" || scheme == "https") {
                                        false
                                    } else {
                                        runCatching {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                        }.onFailure {
                                            onShowMessage("Tidak ada aplikasi yang bisa membuka tautan ini.")
                                        }
                                        true
                                    }
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        currentUrlRef.set(url)
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        currentUrlRef.set(url)
                                    }
                                }
                            }

                            // Handles user-initiated file downloads (https, data:, and blob:)
                            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                                    .ifBlank { "speechma.mp3" }
                                when {
                                    url.startsWith("data:", ignoreCase = true) -> {
                                        scope.launch {
                                            blobTimeoutJob?.cancel()
                                            isSavingDownload = true
                                            val res = AudioImportHelper.saveFromDataUrl(ctx, url, guessedName)
                                            isSavingDownload = false
                                            res.onSuccess { downloadedAudio = it }
                                                .onFailure { onShowMessage(it.message ?: "Gagal menyimpan audio.") }
                                        }
                                    }

                                    url.startsWith("blob:", ignoreCase = true) -> {
                                        if (!isAllowedBridgeUrl(currentUrlRef.get())) {
                                            onShowMessage("Unduhan blob hanya didukung dari speechma.com. Gunakan ikon Pilih Audio.")
                                            return@setDownloadListener
                                        }
                                        isSavingDownload = true
                                        blobTimeoutJob?.cancel()
                                        blobTimeoutJob = scope.launch {
                                            delay(30_000L)
                                            if (isSavingDownload) {
                                                isSavingDownload = false
                                                onShowMessage("Unduhan audio terlalu lama. Coba Buka di Chrome lalu Pilih Audio.")
                                            }
                                        }
                                        val safeUrl = JSONObject.quote(url)
                                        val safeName = JSONObject.quote(guessedName)
                                        val js = """
                                            (function(){
                                              try {
                                                fetch($safeUrl)
                                                  .then(function(r){ return r.blob(); })
                                                  .then(function(b){
                                                    var reader = new FileReader();
                                                    reader.onloadend = function(){
                                                      GerakShortsBlobBridge.onBlobDownloaded(reader.result, $safeName);
                                                    };
                                                    reader.onerror = function(){
                                                      GerakShortsBlobBridge.onDownloadFailed('Gagal membaca blob audio');
                                                    };
                                                    reader.readAsDataURL(b);
                                                  })
                                                  .catch(function(e){
                                                    GerakShortsBlobBridge.onDownloadFailed(String(e));
                                                  });
                                              } catch (e) {
                                                GerakShortsBlobBridge.onDownloadFailed(String(e));
                                              }
                                            })();
                                        """.trimIndent()
                                        evaluateJavascript(js, null)
                                    }

                                    url.startsWith("http://", ignoreCase = true) ||
                                        url.startsWith("https://", ignoreCase = true) -> {
                                        scope.launch {
                                            blobTimeoutJob?.cancel()
                                            isSavingDownload = true
                                            val res = AudioImportHelper.downloadHttpAudio(
                                                context = ctx,
                                                urlStr = url,
                                                userAgent = userAgent,
                                                fileName = guessedName
                                            )
                                            isSavingDownload = false
                                            res.onSuccess { downloadedAudio = it }
                                                .onFailure { onShowMessage(it.message ?: "Gagal mengunduh audio.") }
                                        }
                                    }

                                    else -> {
                                        onShowMessage("Format unduhan tidak didukung. Gunakan ikon Pilih Audio di atas.")
                                    }
                                }
                            }

                            loadUrl(SPEECHMA_URL)
                        }
                    }
                )
            }
        }
    }

    // Confirmation dialog once audio is downloaded or picked
    downloadedAudio?.let { audio ->
        AlertDialog(
            onDismissRequest = { downloadedAudio = null },
            icon = {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = StudioGreen,
                    modifier = Modifier.size(30.dp)
                )
            },
            title = { Text("Audio Siap Dipasang!") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Durasi terdeteksi: ${formatSec(audio.durationMs)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(
                        onClick = { onPreviewAudio(audio.path) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Dengarkan Pratinjau")
                    }
                    if (!isForBgm) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Sesuaikan durasi adegan otomatis",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = autoFitDuration,
                                onCheckedChange = { autoFitDuration = it }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAudioReady(audio, !isForBgm && autoFitDuration)
                        downloadedAudio = null
                    }
                ) {
                    Text(if (isForBgm) "Pasang BGM" else "Pasang ke Adegan")
                }
            },
            dismissButton = {
                TextButton(onClick = { downloadedAudio = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
