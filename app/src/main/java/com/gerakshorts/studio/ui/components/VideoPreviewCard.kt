package com.gerakshorts.studio.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gerakshorts.studio.data.VideoProject
import com.gerakshorts.studio.engine.SceneRenderer
import com.gerakshorts.studio.ui.theme.StudioBorder
import com.gerakshorts.studio.ui.theme.StudioCyan
import com.gerakshorts.studio.ui.theme.StudioSurface
import com.gerakshorts.studio.ui.theme.StudioTextSecondary

@Composable
fun VideoPreviewCard(
    project: VideoProject,
    currentTimeMs: Long,
    isPlaying: Boolean,
    isMuted: Boolean,
    showSafeZone: Boolean,
    previewHeight: Dp,
    previewQuality: com.gerakshorts.studio.data.PreviewQuality = com.gerakshorts.studio.data.PreviewQuality.BALANCED,
    bitmapCache: Map<String, Bitmap>,
    onTogglePlay: () -> Unit,
    onRestart: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSafeZone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalMs = project.totalDurationMs.coerceAtLeast(1000L)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 9:16 vertical stage (responsive height)
        Box(
            modifier = Modifier
                .height(previewHeight)
                .aspectRatio(9f / 16f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF070A12))
                .border(1.5.dp, StudioBorder, RoundedCornerShape(16.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawIntoCanvas { canvas ->
                    SceneRenderer.renderFrame(
                        canvas = canvas.nativeCanvas,
                        width = size.width.toInt().coerceAtLeast(1),
                        height = size.height.toInt().coerceAtLeast(1),
                        project = project,
                        timeMs = currentTimeMs,
                        bitmapLookup = { path -> path?.let { bitmapCache[it] } },
                        showSafeZone = showSafeZone,
                        quality = previewQuality
                    )
                }
            }
        }

        // Controls bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(StudioSurface)
                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            IconButton(onClick = onTogglePlay, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Jeda" else "Putar",
                    tint = StudioCyan
                )
            }
            IconButton(onClick = onRestart, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Replay,
                    contentDescription = "Ulangi",
                    tint = StudioTextSecondary
                )
            }
            Slider(
                value = (currentTimeMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f),
                onValueChange = { frac -> onSeek((frac * totalMs).toLong()) },
                colors = SliderDefaults.colors(
                    thumbColor = StudioCyan,
                    activeTrackColor = StudioCyan
                ),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${formatSec(currentTimeMs)}/${formatSec(totalMs)}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            IconButton(onClick = onToggleMute, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                    contentDescription = if (isMuted) "Nyalakan suara" else "Bisukan",
                    tint = if (isMuted) StudioTextSecondary else StudioCyan
                )
            }
            IconButton(onClick = onToggleSafeZone, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.AspectRatio,
                    contentDescription = "Area aman",
                    tint = if (showSafeZone) Color(0xFFFACC15) else StudioTextSecondary
                )
            }
        }
    }
}

fun formatSec(ms: Long): String {
    val sec = (ms / 1000.0)
    return String.format("%.1fs", sec)
}
