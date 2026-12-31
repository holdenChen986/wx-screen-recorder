package com.chenbc.wxscreenrec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingUtilsTest {

    @Test
    fun `portrait 1080x2400 scaled to max 1920`() {
        assertEquals(864 to 1920, RecordingUtils.scaledSize(1080, 2400))
    }

    @Test
    fun `landscape 2400x1080 scaled to max 1920`() {
        assertEquals(1920 to 864, RecordingUtils.scaledSize(2400, 1080))
    }

    @Test
    fun `small screen keeps resolution aligned to 16`() {
        assertEquals(720 to 1600, RecordingUtils.scaledSize(720, 1600))
        val (w, h) = RecordingUtils.scaledSize(1080, 2340)
        assertEquals(0, w % 16)
        assertEquals(0, h % 16)
        assertTrue(maxOf(w, h) <= 1920)
    }

    @Test
    fun `video bitrate is clamped between 2Mbps and 10Mbps`() {
        assertEquals(2_000_000, RecordingUtils.videoBitrate(320, 240))
        assertEquals(10_000_000, RecordingUtils.videoBitrate(3840, 2160))
        val mid = RecordingUtils.videoBitrate(864, 1920)
        assertTrue(mid in 2_000_000..10_000_000)
    }

    @Test
    fun `file name follows pattern`() {
        val name = RecordingUtils.fileName(0L)
        assertTrue(Regex("WxRec_\\d{8}_\\d{6}\\.mp4").matches(name))
    }

    @Test
    fun `duration formatting`() {
        assertEquals("00:00", RecordingUtils.formatDuration(0))
        assertEquals("01:05", RecordingUtils.formatDuration(65_000))
        assertEquals("1:01:05", RecordingUtils.formatDuration(3_665_000))
        assertEquals("00:00", RecordingUtils.formatDuration(-100))
    }

    @Test
    fun `size formatting`() {
        assertEquals("512 B", RecordingUtils.formatSize(512))
        assertEquals("1 KB", RecordingUtils.formatSize(1024))
        assertEquals("1.5 MB", RecordingUtils.formatSize(1024L * 1024 * 3 / 2))
        assertEquals("1.00 GB", RecordingUtils.formatSize(1024L * 1024 * 1024))
    }
}
