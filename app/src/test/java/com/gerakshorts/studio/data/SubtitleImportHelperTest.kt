package com.gerakshorts.studio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleImportHelperTest {

    @Test
    fun parsesStandardSrtTimestamps() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            Halo dunia

            2
            00:00:04.200 --> 00:00:06.000
            Baris kedua
            dengan dua baris
        """.trimIndent()

        val cues = SubtitleImportHelper.parseSrtOrVtt(srt)

        assertEquals(2, cues.size)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(3500L, cues[0].endMs)
        assertEquals("Halo dunia", cues[0].text)
        assertEquals(4200L, cues[1].startMs)
        assertEquals("Baris kedua dengan dua baris", cues[1].text)
    }

    @Test
    fun parsesWebVttAndStripsTags() {
        val vtt = """
            WEBVTT

            00:00:00.500 --> 00:00:02.000
            <b>Tebal</b> &amp; <i>miring</i>
        """.trimIndent()

        val cues = SubtitleImportHelper.parseSrtOrVtt(vtt)

        assertEquals(1, cues.size)
        assertEquals(500L, cues[0].startMs)
        assertEquals("Tebal & miring", cues[0].text)
    }

    @Test
    fun ignoresMalformedBlocks() {
        val raw = """
            Ini bukan subtitle

            00:00:01,000 --> 00:00:02,000
            Valid
        """.trimIndent()

        val cues = SubtitleImportHelper.parseSrtOrVtt(raw)
        assertEquals(1, cues.size)
        assertEquals("Valid", cues[0].text)
    }

    @Test
    fun splitsNarrationIntoSentenceChunks() {
        val text = "Kalimat pertama. Kalimat kedua! Kalimat ketiga? Lalu lanjut lagi."
        val chunks = SubtitleImportHelper.splitNarrationSentences(text, maxChars = 40)

        assertTrue(chunks.size >= 2)
        chunks.forEach { assertTrue(it.length <= 40) }
        assertTrue(chunks.joinToString(" ").contains("Kalimat pertama"))
    }

    @Test
    fun waveformPeaksAreNormalized() {
        val pcm = ShortArray(1000) { (it % 200 - 100).toShort() }
        val peaks = SubtitleImportHelper.computeWaveformPeaks(pcm, buckets = 10)

        assertEquals(10, peaks.size)
        peaks.forEach { assertTrue(it in 0f..1f) }
        assertTrue(peaks.max() <= 1.0001f)
    }

    @Test
    fun emptyPcmProducesZeros() {
        val peaks = SubtitleImportHelper.computeWaveformPeaks(ShortArray(0), buckets = 16)
        assertEquals(16, peaks.size)
        assertTrue(peaks.all { it == 0f })
    }
}
