package com.gerakshorts.studio.data

import kotlin.math.sqrt

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

/** Parses SRT and WebVTT subtitle files and maps timed cues onto project scene narrations. */
object SubtitleImportHelper {

    private val TIME_LINE = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )

    fun parseSrtOrVtt(raw: String): List<SubtitleCue> {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = normalized.split(Regex("\\n\\s*\\n"))
        val cues = mutableListOf<SubtitleCue>()
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val timingIdx = lines.indexOfFirst { TIME_LINE.containsMatchIn(it) }
            if (timingIdx < 0) continue
            val match = TIME_LINE.find(lines[timingIdx]) ?: continue
            val startMs = parseTimestamp(
                match.groupValues[1], match.groupValues[2], match.groupValues[3], match.groupValues[4]
            )
            val endMs = parseTimestamp(
                match.groupValues[5], match.groupValues[6], match.groupValues[7], match.groupValues[8]
            )
            val text = lines.drop(timingIdx + 1)
                .joinToString(" ") { cleanCueText(it) }
                .trim()
            if (text.isEmpty() || endMs <= startMs) continue
            cues.add(SubtitleCue(startMs, endMs, text))
        }
        return cues.sortedBy { it.startMs }
    }

    /** Assigns the most relevant subtitle cue(s) to each scene's narration. */
    fun applyCuesToProject(project: VideoProject, cues: List<SubtitleCue>): VideoProject {
        if (cues.isEmpty() || project.scenes.isEmpty()) return project
        return project.copy(
            scenes = project.sceneBounds().map { (scene, start, end) ->
                val matched = cues.filter { cue ->
                    val overlap = minOf(cue.endMs, end) - maxOf(cue.startMs, start)
                    overlap >= 0L
                }.sortedBy { it.startMs }
                val narration = matched.joinToString(" ") { it.text }.take(240)
                if (narration.isBlank()) scene else scene.copy(narration = narration)
            }
        )
    }

    /** Splits plain transcribed speech into sentence-sized chunks suitable for scene narrations. */
    fun splitNarrationSentences(text: String, maxChars: Int = 160): List<String> {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return emptyList()
        val sentences = clean.split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val out = mutableListOf<String>()
        var buffer = ""
        for (sentence in sentences) {
            if (buffer.isEmpty()) {
                buffer = sentence
            } else if (buffer.length + 1 + sentence.length <= maxChars) {
                buffer = "$buffer $sentence"
            } else {
                out.add(buffer.take(maxChars))
                buffer = sentence
            }
            if (buffer.length >= maxChars) {
                out.add(buffer.take(maxChars))
                buffer = ""
            }
        }
        if (buffer.isNotEmpty()) out.add(buffer.take(maxChars))
        return out
    }

    /** Computes normalized peak amplitudes (0..1) for waveform visualization. */
    fun computeWaveformPeaks(pcm: ShortArray, buckets: Int = 64): FloatArray {
        val count = buckets.coerceIn(8, 256)
        val result = FloatArray(count)
        if (pcm.isEmpty()) return result
        val step = pcm.size.toDouble() / count
        for (b in 0 until count) {
            val from = (b * step).toInt().coerceIn(0, pcm.lastIndex)
            val to = ((b + 1) * step).toInt().coerceIn(from + 1, pcm.size)
            var sumSq = 0.0
            for (i in from until to) {
                val v = pcm[i].toDouble() / Short.MAX_VALUE
                sumSq += v * v
            }
            result[b] = sqrt(sumSq / (to - from)).toFloat().coerceIn(0f, 1f)
        }
        val max = result.maxOrNull()?.coerceAtLeast(0.01f) ?: 1f
        for (b in 0 until count) result[b] = (result[b] / max).coerceIn(0f, 1f)
        return result
    }

    private fun parseTimestamp(h: String, m: String, s: String, ms: String): Long {
        val millis = ms.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return (((h.toLongOrNull() ?: 0L) * 3600L) +
            ((m.toLongOrNull() ?: 0L) * 60L) +
            (s.toLongOrNull() ?: 0L)) * 1000L + millis
    }

    private fun cleanCueText(line: String): String {
        return line
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }
}
